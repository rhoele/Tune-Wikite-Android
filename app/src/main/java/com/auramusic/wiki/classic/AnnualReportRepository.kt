package com.auramusic.wiki.classic

import android.content.Context
import android.util.Log
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.nio.charset.StandardCharsets
import java.time.ZoneId
import java.util.concurrent.ConcurrentHashMap
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream

/**
 * 云小编年度共建报告数据仓库。
 *
 * 职责：
 * 1. 复用既有 [NetEaseWikiClient] 与 [CloudEditorClient] 接口，不新增独立网络栈或服务端库；
 * 2. 对按时间倒序分页的贡献列表与积分流水实施「早停扫描」（越过年度起点即止），减少网络请求；
 * 3. 复用调用方已加载的 [CloudEditorClient.Profile] 与积分流水种子，避免重复请求；
 * 4. 以 `(userId, year)` 为维度做内存 + 磁盘双层快照缓存，严格账号隔离并在退登时清空；
 * 5. 对可抽象的 [AnnualDataSource] 与 [AnnualSnapshotStore] 开放注入，便于纯 JVM 单元测试。
 */
class AnnualReportRepository internal constructor(
    private val dataSource: AnnualDataSource,
    private val store: AnnualSnapshotStore,
    private val clockMillis: () -> Long = { System.currentTimeMillis() },
) {

    /** 报告加载进度阶段（供加载态细腻反馈）。 */
    data class LoadProgress(
        val stage: Stage,
        val scannedItems: Int = 0,
    ) {
        enum class Stage {
            CHECKING_CACHE,
            FETCHING_CONTRIBUTIONS,
            FETCHING_POINTS,
            AGGREGATING,
        }
    }

    /** 报告加载结果。 */
    sealed interface LoadResult {
        data class Success(
            val snapshot: AnnualReportSnapshot,
            val fromCache: Boolean,
        ) : LoadResult

        data class Failure(
            val message: String,
            val fallbackCache: AnnualReportSnapshot? = null,
        ) : LoadResult

        data object Cancelled : LoadResult
    }

    /** 供聚合器读取的单次拉取结果（携带截断与缺失标记）。 */
    data class ContributionsFetchResult(
        val items: List<Contribution>,
        val truncated: Boolean = false,
        val missingStreams: List<Int> = emptyList(),
    )

    data class PointsFetchResult(
        val items: List<CloudEditorClient.PointRecord>,
        val ok: Boolean = true,
        val truncated: Boolean = false,
    )

    /** 网络数据源抽象（生产复用 NetEaseWikiClient / CloudEditorClient，单测可注入假实现）。 */
    internal interface AnnualDataSource {
        @Throws(WikiException::class)
        fun fetchProfile(token: Http.CancelToken): CloudEditorClient.Profile?

        @Throws(WikiException::class)
        fun fetchContributionsForYear(
            range: AnnualTimeRange,
            token: Http.CancelToken,
            onProgress: (Int) -> Unit,
        ): ContributionsFetchResult

        @Throws(WikiException::class)
        fun fetchPointsForYear(
            range: AnnualTimeRange,
            zoneId: ZoneId,
            seedFlow: List<CloudEditorClient.PointRecord>,
            token: Http.CancelToken,
        ): PointsFetchResult

        /** 按已验证数字 ID 补齐代表作品封面与艺人头像（失败或超时优雅降级，不阻断报告）。 */
        fun resolveWorksMedia(
            snapshot: AnnualReportSnapshot,
            token: Http.CancelToken,
        ): AnnualReportSnapshot = snapshot
    }

    /** 账号隔离的本地快照、轻量钻取索引与模块编排配置缓存抽象。 */
    interface AnnualSnapshotStore {
        fun read(userId: Long, year: Int): AnnualReportSnapshot?
        fun write(snapshot: AnnualReportSnapshot)
        fun readDetails(userId: Long, year: Int): AnnualReportDetails? = null
        fun writeDetails(details: AnnualReportDetails) {}
        fun readConfig(userId: Long, year: Int): AnnualReportModuleConfig? = null
        fun writeConfig(config: AnnualReportModuleConfig) {}
        fun clearAll()
    }

    /**
     * 加载指定账号与年份的年度共建报告。
     *
     * @param forceRefresh 为 false 时优先命中同账号、同年份、同时区的有效缓存；
     *                     为 true 时强制重新拉取并覆盖缓存（含年底后重新生成最终版）。
     */
    internal fun loadReport(
        userId: Long,
        fallbackNickname: String,
        year: Int = AnnualReportAggregator.DEFAULT_REPORT_YEAR,
        zoneId: ZoneId = AnnualReportLifecycle.DEFAULT_REPORT_ZONE_ID,
        forceRefresh: Boolean = false,
        seedProfile: CloudEditorClient.Profile? = null,
        seedPointFlow: List<CloudEditorClient.PointRecord> = emptyList(),
        token: Http.CancelToken = Http.CancelToken(),
        onProgress: (LoadProgress) -> Unit = {},
    ): LoadResult {
        val now = clockMillis()
        val range = AnnualReportAggregator.yearRange(year, zoneId)
        val cacheKey = cacheKey(userId, year)

        onProgress(LoadProgress(LoadProgress.Stage.CHECKING_CACHE))
        val cached = readValidCache(userId, year, zoneId, cacheKey)
        if (!forceRefresh && cached != null && isCacheFresh(cached, range, now)) {
            return LoadResult.Success(cached, fromCache = true)
        }

        if (token.isCancelled) return LoadResult.Cancelled

        // 1. 拉取个人贡献（核心必需数据；若主通道失败且有旧缓存，返回 Failure 并附带 fallbackCache）
        onProgress(LoadProgress(LoadProgress.Stage.FETCHING_CONTRIBUTIONS, 0))
        val contribResult = try {
            dataSource.fetchContributionsForYear(range, token) { count ->
                onProgress(LoadProgress(LoadProgress.Stage.FETCHING_CONTRIBUTIONS, count))
            }
        } catch (e: WikiException) {
            if (e.kind == WikiException.Kind.CANCELLED) return LoadResult.Cancelled
            return LoadResult.Failure(
                message = e.message ?: "读取年度贡献记录失败",
                fallbackCache = cached,
            )
        } catch (t: Throwable) {
            return LoadResult.Failure(
                message = t.message ?: "读取年度贡献记录失败",
                fallbackCache = cached,
            )
        }

        if (token.isCancelled) return LoadResult.Cancelled

        // 2. 拉取积分流水（附加数据；失败时降级跳过积分页，不阻断整份报告）
        onProgress(LoadProgress(LoadProgress.Stage.FETCHING_POINTS))
        val pointsResult = try {
            dataSource.fetchPointsForYear(range, zoneId, seedPointFlow, token)
        } catch (e: WikiException) {
            if (e.kind == WikiException.Kind.CANCELLED) return LoadResult.Cancelled
            PointsFetchResult(items = emptyList(), ok = false, truncated = false)
        } catch (_: Throwable) {
            PointsFetchResult(items = emptyList(), ok = false, truncated = false)
        }

        if (token.isCancelled) return LoadResult.Cancelled

        // 3. 资料：优先复用已加载的 seedProfile，缺失时尝试拉取一次
        val profile = seedProfile ?: try {
            dataSource.fetchProfile(token)
        } catch (e: WikiException) {
            if (e.kind == WikiException.Kind.CANCELLED) return LoadResult.Cancelled
            null
        } catch (_: Throwable) {
            null
        }

        if (token.isCancelled) return LoadResult.Cancelled

        onProgress(LoadProgress(LoadProgress.Stage.AGGREGATING))
        val completeness = AnnualDataCompleteness(
            contributionsOk = true,
            contributionsTruncated = contribResult.truncated,
            missingContributionStreams = contribResult.missingStreams,
            pointsOk = pointsResult.ok,
            pointsTruncated = pointsResult.truncated,
            profileOk = profile != null,
        )
        val bundle = AnnualReportAggregator.aggregateWithDetails(
            year = year,
            userId = userId,
            fallbackNickname = fallbackNickname,
            profile = profile,
            contributions = contribResult.items,
            pointRecords = pointsResult.items,
            completeness = completeness,
            generatedAtMillis = clockMillis(),
            zoneId = zoneId,
        )
        val snapshot = runCatching {
            if (!token.isCancelled && bundle.snapshot.works.hasNotableWorks) {
                dataSource.resolveWorksMedia(bundle.snapshot, token)
            } else {
                bundle.snapshot
            }
        }.getOrDefault(bundle.snapshot)

        memoryCache[cacheKey] = snapshot
        detailsMemoryCache[cacheKey] = bundle.details
        runCatching { store.write(snapshot) }
        runCatching { store.writeDetails(bundle.details) }
        return LoadResult.Success(snapshot, fromCache = false)
    }

    /** 仅读取本地已缓存的快照（用于秒开或离线预览，不发网络请求）。 */
    fun peekCached(
        userId: Long,
        year: Int = AnnualReportAggregator.DEFAULT_REPORT_YEAR,
        zoneId: ZoneId = AnnualReportLifecycle.DEFAULT_REPORT_ZONE_ID,
    ): AnnualReportSnapshot? = readValidCache(userId, year, zoneId, cacheKey(userId, year))

    /**
     * 读取该账号该年份已锁定的报告时区；跨时区旅行时默认沿用首次生成时的时区，
     * 避免历史贡献在设备漫游后发生跨日/跨年漂移。
     */
    fun resolveLockedZone(
        userId: Long,
        year: Int = AnnualReportAggregator.DEFAULT_REPORT_YEAR,
        fallback: ZoneId = AnnualReportLifecycle.DEFAULT_REPORT_ZONE_ID,
    ): ZoneId {
        val key = cacheKey(userId, year)
        val existing = memoryCache[key] ?: runCatching { store.read(userId, year) }.getOrNull()
        val savedId = existing?.takeIf { it.userId == userId && it.year == year }?.zoneId
        return if (!savedId.isNullOrBlank()) {
            runCatching { ZoneId.of(savedId) }.getOrDefault(fallback)
        } else {
            fallback
        }
    }

    /**
     * 按需读取账号隔离的轻量明细索引（供图表钻取、Data Detail 模式与 CSV 导出，零额外网络请求）。
     * 建议在后台 IO 线程调用。
     */
    fun loadDetails(
        userId: Long,
        year: Int = AnnualReportAggregator.DEFAULT_REPORT_YEAR,
        zoneId: ZoneId = AnnualReportLifecycle.DEFAULT_REPORT_ZONE_ID,
    ): AnnualReportDetails? {
        val key = cacheKey(userId, year)
        val fromMem = detailsMemoryCache[key]
        if (fromMem != null && fromMem.userId == userId && fromMem.year == year && fromMem.zoneId == zoneId.id) {
            return fromMem
        }
        val fromDisk = runCatching { store.readDetails(userId, year) }.getOrNull()
        if (fromDisk != null && fromDisk.userId == userId && fromDisk.year == year && fromDisk.zoneId == zoneId.id) {
            detailsMemoryCache[key] = fromDisk
            return fromDisk
        }
        return null
    }

    /** 读取指定账号与年份的模块编排配置；缺失时返回默认「完整回顾」配置。 */
    fun loadModuleConfig(
        userId: Long,
        year: Int = AnnualReportAggregator.DEFAULT_REPORT_YEAR,
    ): AnnualReportModuleConfig {
        val key = cacheKey(userId, year)
        val fromMem = configMemoryCache[key]
        if (fromMem != null && fromMem.userId == userId && fromMem.year == year) {
            return fromMem
        }
        val fromDisk = runCatching { store.readConfig(userId, year) }.getOrNull()
        if (fromDisk != null && fromDisk.userId == userId && fromDisk.year == year) {
            val normalized = fromDisk.normalized()
            configMemoryCache[key] = normalized
            return normalized
        }
        val def = AnnualReportModuleConfig.defaultFor(userId, year, nowMillis = clockMillis())
        configMemoryCache[key] = def
        return def
    }

    /** 持久化指定账号与年份的模块编排配置（按 `(userId, year)` 隔离）。 */
    fun saveModuleConfig(config: AnnualReportModuleConfig): AnnualReportModuleConfig {
        val normalized = config.copy(lastUpdatedAt = clockMillis()).normalized()
        val key = cacheKey(normalized.userId, normalized.year)
        configMemoryCache[key] = normalized
        runCatching { store.writeConfig(normalized) }
        return normalized
    }

    private fun readValidCache(
        userId: Long,
        year: Int,
        zoneId: ZoneId,
        key: String,
    ): AnnualReportSnapshot? {
        val fromMem = memoryCache[key]
        if (fromMem != null && matchesScope(fromMem, userId, year, zoneId)) {
            return fromMem
        }
        val fromDisk = runCatching { store.read(userId, year) }.getOrNull()
        if (fromDisk != null && matchesScope(fromDisk, userId, year, zoneId)) {
            memoryCache[key] = fromDisk
            return fromDisk
        }
        return null
    }

    private fun matchesScope(
        snapshot: AnnualReportSnapshot,
        userId: Long,
        year: Int,
        zoneId: ZoneId,
    ): Boolean = snapshot.userId == userId &&
        snapshot.year == year &&
        snapshot.zoneId == zoneId.id

    private fun isCacheFresh(
        snapshot: AnnualReportSnapshot,
        range: AnnualTimeRange,
        nowMillis: Long,
    ): Boolean {
        // 已是最终版（年度结束后生成）则长期有效，除非用户显式强制刷新
        if (snapshot.isFinalEdition) return true
        // 年度已经结束但缓存还是年中快照：提示/自动升级为最终版
        if (range.isYearCompleted(nowMillis)) return false
        val age = nowMillis - snapshot.generatedAtMillis
        return age in 0L..CACHE_TTL_MS
    }

    private val memoryCache = ConcurrentHashMap<String, AnnualReportSnapshot>()
    private val detailsMemoryCache = ConcurrentHashMap<String, AnnualReportDetails>()
    private val configMemoryCache = ConcurrentHashMap<String, AnnualReportModuleConfig>()

    fun clearMemory() {
        memoryCache.clear()
        detailsMemoryCache.clear()
        configMemoryCache.clear()
    }

    companion object {
        private const val TAG = "AnnualReportRepo"
        private const val CACHE_DIR_NAME = "annual_report"

        /** 年中快照缓存有效期：30 分钟内重复进入不重复拉取全量年度记录。 */
        const val CACHE_TTL_MS = 30L * 60L * 1000L

        /** 每条贡献流的单页拉取条数与页数上限（400 × 60 = 24,000 条/流）。 */
        const val CONTRIB_PAGE_SIZE = 400
        const val CONTRIB_MAX_PAGES = 60

        /** 积分流水最大翻页数（200 × 80 = 16,000 条）。 */
        const val POINT_FLOW_MAX_PAGES = 80

        private val PROCESS_CACHE = ConcurrentHashMap<String, AnnualReportSnapshot>()
        private val PROCESS_DETAILS_CACHE = ConcurrentHashMap<String, AnnualReportDetails>()
        private val PROCESS_CONFIG_CACHE = ConcurrentHashMap<String, AnnualReportModuleConfig>()

        private fun cacheKey(userId: Long, year: Int): String = "${userId}_$year"

        /** 构造绑定当前应用上下文的生产级仓库实例。 */
        fun create(context: Context): AnnualReportRepository {
            val appContext = context.applicationContext
            return AnnualReportRepository(
                dataSource = NetworkAnnualDataSource(appContext),
                store = DiskAnnualSnapshotStore(appContext),
            )
        }

        /**
         * 清空全部年度报告缓存（内存 + 磁盘快照 + 轻量明细索引 + 渲染分享卡）。
         * 在 [SessionManager.clearAccountData] 退出登录或切换账号时调用。
         */
        @JvmStatic
        fun clearAll(context: Context) {
            PROCESS_CACHE.clear()
            PROCESS_DETAILS_CACHE.clear()
            PROCESS_CONFIG_CACHE.clear()
            try {
                val dir = cacheDir(context)
                if (dir.exists()) {
                    dir.listFiles()?.forEach { runCatching { it.delete() } }
                }
            } catch (e: Exception) {
                Log.w(TAG, "清理年度报告缓存失败", e)
            }
        }

        fun cacheDir(context: Context): File = File(context.applicationContext.cacheDir, CACHE_DIR_NAME)
    }

    /** 磁盘快照存储（按 userId + year 隔离文件名，原子写入防损坏）。 */
    class DiskAnnualSnapshotStore(context: Context) : AnnualSnapshotStore {
        private val appContext = context.applicationContext

        override fun read(userId: Long, year: Int): AnnualReportSnapshot? {
            val mem = PROCESS_CACHE[cacheKey(userId, year)]
            if (mem != null && mem.userId == userId && mem.year == year) {
                return mem
            }
            val file = snapshotFile(userId, year)
            if (!file.exists()) return null
            return try {
                val text = file.readText(StandardCharsets.UTF_8)
                val parsed = AnnualReportSnapshot.fromJson(JSONObject(text))
                if (parsed != null && parsed.userId == userId && parsed.year == year) {
                    PROCESS_CACHE[cacheKey(userId, year)] = parsed
                    parsed
                } else {
                    null
                }
            } catch (e: Exception) {
                Log.w(TAG, "读取年度快照失败，忽略损坏缓存", e)
                null
            }
        }

        override fun write(snapshot: AnnualReportSnapshot) {
            PROCESS_CACHE[cacheKey(snapshot.userId, snapshot.year)] = snapshot
            try {
                val dir = cacheDir(appContext)
                if (!dir.exists()) dir.mkdirs()
                val target = snapshotFile(snapshot.userId, snapshot.year)
                val temp = File(dir, target.name + ".tmp")
                temp.writeText(snapshot.toJson().toString(), StandardCharsets.UTF_8)
                if (!temp.renameTo(target)) {
                    target.writeText(snapshot.toJson().toString(), StandardCharsets.UTF_8)
                    temp.delete()
                }
            } catch (e: Exception) {
                Log.w(TAG, "写入年度快照失败", e)
            }
        }

        override fun readDetails(userId: Long, year: Int): AnnualReportDetails? {
            val key = cacheKey(userId, year)
            val mem = PROCESS_DETAILS_CACHE[key]
            if (mem != null && mem.userId == userId && mem.year == year) {
                return mem
            }
            val file = detailsFile(userId, year)
            if (!file.exists()) return null
            return try {
                val text = GZIPInputStream(BufferedInputStream(FileInputStream(file)))
                    .bufferedReader(StandardCharsets.UTF_8)
                    .use { it.readText() }
                val parsed = AnnualReportDetails.fromJson(JSONObject(text))
                if (parsed != null && parsed.userId == userId && parsed.year == year) {
                    PROCESS_DETAILS_CACHE[key] = parsed
                    parsed
                } else {
                    null
                }
            } catch (e: Exception) {
                Log.w(TAG, "读取年度明细索引失败，忽略损坏缓存", e)
                null
            }
        }

        override fun writeDetails(details: AnnualReportDetails) {
            PROCESS_DETAILS_CACHE[cacheKey(details.userId, details.year)] = details
            try {
                val dir = cacheDir(appContext)
                if (!dir.exists()) dir.mkdirs()
                val target = detailsFile(details.userId, details.year)
                val temp = File(dir, target.name + ".tmp")
                GZIPOutputStream(BufferedOutputStream(FileOutputStream(temp)))
                    .bufferedWriter(StandardCharsets.UTF_8)
                    .use { it.write(details.toJson().toString()) }
                if (!temp.renameTo(target)) {
                    temp.copyTo(target, overwrite = true)
                    temp.delete()
                }
            } catch (e: Exception) {
                Log.w(TAG, "写入年度明细索引失败", e)
            }
        }

        override fun readConfig(userId: Long, year: Int): AnnualReportModuleConfig? {
            val key = cacheKey(userId, year)
            val mem = PROCESS_CONFIG_CACHE[key]
            if (mem != null && mem.userId == userId && mem.year == year) {
                return mem
            }
            val file = configFile(userId, year)
            if (!file.exists()) return null
            return try {
                val text = file.readText(StandardCharsets.UTF_8)
                val parsed = AnnualReportModuleConfig.fromJson(JSONObject(text))
                if (parsed != null && parsed.userId == userId && parsed.year == year) {
                    PROCESS_CONFIG_CACHE[key] = parsed
                    parsed
                } else {
                    null
                }
            } catch (e: Exception) {
                Log.w(TAG, "读取年度模块编排配置失败，回落默认配置", e)
                null
            }
        }

        override fun writeConfig(config: AnnualReportModuleConfig) {
            val normalized = config.normalized()
            PROCESS_CONFIG_CACHE[cacheKey(normalized.userId, normalized.year)] = normalized
            try {
                val dir = cacheDir(appContext)
                if (!dir.exists()) dir.mkdirs()
                val target = configFile(normalized.userId, normalized.year)
                val temp = File(dir, target.name + ".tmp")
                temp.writeText(normalized.toJson().toString(), StandardCharsets.UTF_8)
                if (!temp.renameTo(target)) {
                    target.writeText(normalized.toJson().toString(), StandardCharsets.UTF_8)
                    temp.delete()
                }
            } catch (e: Exception) {
                Log.w(TAG, "写入年度模块编排配置失败", e)
            }
        }

        override fun clearAll() {
            Companion.clearAll(appContext)
        }

        private fun snapshotFile(userId: Long, year: Int): File =
            File(cacheDir(appContext), "snapshot_u${userId}_$year.json")

        private fun detailsFile(userId: Long, year: Int): File =
            File(cacheDir(appContext), "details_u${userId}_$year.json.gz")

        private fun configFile(userId: Long, year: Int): File =
            File(cacheDir(appContext), "config_u${userId}_$year.json")
    }

    /** 复用既有 [NetEaseWikiClient] 与 [CloudEditorClient] 的生产数据源（支持早停分页）。 */
    private class NetworkAnnualDataSource(context: Context) : AnnualDataSource {
        private val appContext = context.applicationContext

        override fun fetchProfile(token: Http.CancelToken): CloudEditorClient.Profile? =
            CloudEditorClient.fetchProfile(appContext, token)

        override fun resolveWorksMedia(
            snapshot: AnnualReportSnapshot,
            token: Http.CancelToken,
        ): AnnualReportSnapshot {
            if (token.isCancelled) return snapshot
            val works = snapshot.works
            val allWorks = (works.topAlbums + works.topSongs + works.topWorks + works.worksWall)
                .distinctBy { it.key }
            val songIds = LinkedHashSet<Long>()
            val albumIds = LinkedHashSet<Long>()
            for (w in allWorks) {
                when (w.primaryType) {
                    NetEaseWikiClient.TYPE_SONG -> if (w.targetId > 0L) songIds.add(w.targetId)
                    NetEaseWikiClient.TYPE_ALBUM -> if (w.targetId > 0L) albumIds.add(w.targetId)
                    NetEaseWikiClient.TYPE_ALBUM_SUPPLEMENT -> {
                        if (w.coverUrl.isBlank()) {
                            val safeAlbumId = when {
                                w.resolvedAlbumId > 0L -> w.resolvedAlbumId
                                w.targetId > 0L && w.targetId != w.artistId -> w.targetId
                                else -> 0L
                            }
                            if (safeAlbumId > 0L) albumIds.add(safeAlbumId)
                        }
                    }
                }
            }
            val artistIds = works.topArtists
                .mapNotNull { it.artistId.takeIf { id -> id > 0L } }
                .toCollection(LinkedHashSet())
            if (songIds.isEmpty() && albumIds.isEmpty() && artistIds.isEmpty()) {
                return snapshot
            }
            val media = CoverResolver.get().resolveAnnualMediaBlocking(
                songIds,
                albumIds,
                artistIds,
                4_500L,
            )
            return AnnualReportAggregator.enrichWorksMedia(
                snapshot = snapshot,
                songCovers = media.songCovers,
                albumCovers = media.albumCovers,
                artistAvatars = media.artistAvatars,
            )
        }

        override fun fetchContributionsForYear(
            range: AnnualTimeRange,
            token: Http.CancelToken,
            onProgress: (Int) -> Unit,
        ): ContributionsFetchResult {
            val collected = ArrayList<Contribution>()
            val missingStreams = ArrayList<Int>()
            var anyTruncated = false

            // 主来源（含歌曲/专辑/艺人/补充专辑）必须成功；歌词(5)与翻译(6)为补齐流，失败记录缺口但不阻断报告
            val streams = intArrayOf(
                NetEaseWikiClient.TYPE_ALL,
                NetEaseWikiClient.TYPE_LYRIC,
                NetEaseWikiClient.TYPE_LYRIC_TRANSLATION,
            )

            for (streamType in streams) {
                if (token.isCancelled) {
                    throw WikiException(WikiException.Kind.CANCELLED, "已取消")
                }
                val isPrimary = streamType == NetEaseWikiClient.TYPE_ALL
                try {
                    val streamTruncated = fetchSingleContributionStream(
                        type = streamType,
                        range = range,
                        token = token,
                        out = collected,
                        onProgress = { onProgress(collected.size) },
                    )
                    if (streamTruncated) anyTruncated = true
                } catch (e: WikiException) {
                    if (e.kind == WikiException.Kind.CANCELLED) throw e
                    if (isPrimary) throw e
                    Log.w(TAG, "年度扫描补齐流 type=$streamType 失败，已记入缺失标记：${e.message}")
                    missingStreams.add(streamType)
                }
            }

            return ContributionsFetchResult(
                items = collected,
                truncated = anyTruncated,
                missingStreams = missingStreams,
            )
        }

        private fun fetchSingleContributionStream(
            type: Int,
            range: AnnualTimeRange,
            token: Http.CancelToken,
            out: MutableList<Contribution>,
            onProgress: () -> Unit,
        ): Boolean {
            var offset = 0
            for (pageIndex in 0 until CONTRIB_MAX_PAGES) {
                if (token.isCancelled) {
                    throw WikiException(WikiException.Kind.CANCELLED, "已取消")
                }
                val page = NetEaseWikiClient.fetchPage(
                    appContext,
                    type,
                    null,
                    offset,
                    CONTRIB_PAGE_SIZE,
                    token,
                )
                val items = page.items ?: emptyList()
                if (items.isEmpty()) {
                    return false
                }

                var hasPositiveTs = false
                var allOlderThanYearStart = true
                for (item in items) {
                    val ts = item.createTime
                    if (ts > 0L) {
                        hasPositiveTs = true
                        if (ts >= range.startMillis) {
                            allOlderThanYearStart = false
                        }
                    }
                    if (range.contains(ts)) {
                        out.add(item)
                    }
                }
                onProgress()

                // 接口按 createTime 降序返回：整页有效时间均早于年度起点即可安全早停
                if (hasPositiveTs && allOlderThanYearStart) {
                    return false
                }

                offset += items.size
                val reachedEnd = (page.total > 0 && offset >= page.total) ||
                    items.size < CONTRIB_PAGE_SIZE
                if (reachedEnd) {
                    return false
                }
            }
            return true
        }

        override fun fetchPointsForYear(
            range: AnnualTimeRange,
            zoneId: ZoneId,
            seedFlow: List<CloudEditorClient.PointRecord>,
            token: Http.CancelToken,
        ): PointsFetchResult {
            // 若 CloudEditorActivity 已加载流水且最早记录已越过目标年度起点，直接复用，不再重复请求网络
            if (seedFlow.isNotEmpty()) {
                val oldestSeedTs = seedFlow
                    .map { AnnualReportAggregator.resolvePointRecordMillis(it, zoneId) }
                    .filter { it > 0L }
                    .minOrNull()
                if (oldestSeedTs != null && oldestSeedTs < range.startMillis) {
                    return PointsFetchResult(items = seedFlow, ok = true, truncated = false)
                }
                if (seedFlow.size < CloudEditorClient.FLOW_PAGE_SIZE) {
                    return PointsFetchResult(items = seedFlow, ok = true, truncated = false)
                }
            }

            val all = ArrayList<CloudEditorClient.PointRecord>(seedFlow.size)
            all.addAll(seedFlow)
            var offset = seedFlow.size

            val startPage = offset / CloudEditorClient.FLOW_PAGE_SIZE
            for (pageIndex in startPage until POINT_FLOW_MAX_PAGES) {
                if (token.isCancelled) {
                    throw WikiException(WikiException.Kind.CANCELLED, "已取消")
                }
                val batch = try {
                    CloudEditorClient.fetchPointFlowPage(
                        appContext,
                        offset,
                        CloudEditorClient.FLOW_PAGE_SIZE,
                        token,
                    )
                } catch (e: WikiException) {
                    if (e.kind == WikiException.Kind.CANCELLED) throw e
                    if (all.isEmpty()) {
                        return PointsFetchResult(items = emptyList(), ok = false, truncated = false)
                    }
                    return PointsFetchResult(items = all, ok = true, truncated = true)
                }
                if (batch.isEmpty()) {
                    return PointsFetchResult(items = all, ok = true, truncated = false)
                }
                all.addAll(batch)

                var hasPositiveTs = false
                var allOlderThanYearStart = true
                for (r in batch) {
                    val ts = AnnualReportAggregator.resolvePointRecordMillis(r, zoneId)
                    if (ts > 0L) {
                        hasPositiveTs = true
                        if (ts >= range.startMillis) {
                            allOlderThanYearStart = false
                        }
                    }
                }
                if (hasPositiveTs && allOlderThanYearStart) {
                    return PointsFetchResult(items = all, ok = true, truncated = false)
                }
                if (batch.size < CloudEditorClient.FLOW_PAGE_SIZE) {
                    return PointsFetchResult(items = all, ok = true, truncated = false)
                }
                offset += batch.size
            }
            return PointsFetchResult(items = all, ok = true, truncated = true)
        }
    }
}
