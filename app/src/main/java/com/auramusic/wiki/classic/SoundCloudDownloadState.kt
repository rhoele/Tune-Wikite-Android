package com.auramusic.wiki.classic

import android.app.Activity
import android.content.ClipboardManager
import android.content.Context
import android.graphics.BitmapFactory
import android.os.Handler
import android.os.Looper
import androidx.compose.runtime.Stable
import androidx.compose.runtime.mutableStateOf
import java.io.File
import java.util.Locale
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong

/**
 * 声云资源下载页的共享状态机（COUI 侧使用）。
 *
 * 网络与落盘全部复用既有业务类：[SoundCloudApiClient] / [SoundCloudSetClient] /
 * [SoundCloudCoverClient] / [SoundCloudDownloader] / [DownloadStore] / [TransferStash]，
 * 不复制任何请求或解析实现；本类只负责把原版页面的操作编排抽成可观察状态。
 */
@Stable
internal class SoundCloudDownloadState(
    private val context: Context,
    private val activity: Activity?,
) {

    /** 资源解析阶段（与封面下载、音频下载独立追踪，互不覆盖）。 */
    enum class ResolvePhase { IDLE, PARSING, RESOLVED, FAILED, CANCELLED }

    /**
     * 声云真实任务管线阶段（r34 严格对齐真实业务回调，绝不虚构不存在的阶段）：
     * - 未勾选转 WAV 时绝不进入 DECODING / TRANSCODING；
     * - 仅在真实收到对应回调时切换阶段并驱动多态动态图标。
     */
    enum class TaskPhase {
        IDLE,
        CONNECTING,
        PARSING,
        RESOLVING,
        READY,
        DOWNLOADING_COVER,
        VERIFYING_CF,
        DOWNLOADING_AUDIO,
        DECODING,
        TRANSCODING,
        TAGGING_SAVING,
        COMPLETED,
        PARTIAL,
        FAILED,
        CANCELLED,
    }

    /** 已下载的一首音频，保留完整溯源与曲序元数据用于交接给上传页。 */
    data class Downloaded(
        val file: File,
        val title: String,
        val artist: String,
        val trackNo: Int = 0,
        val trackUrl: String = "",
        val trackId: Long = 0L,
        val genre: String = "",
        val releaseDate: String = "",
        val album: String = "",
        val directFallback: Boolean = false,
    )

    /** 批量下载失败条目：附带简短失败原因，便于针对性重试。 */
    data class FailedItem(
        val track: SoundCloudSetClient.Track,
        val reason: String,
    )

    /** 本次或本地缓存中回落到声云公开直连（低码率）的曲目条目，提醒用户用 lucida 重下。 */
    data class DirectFallbackItem(
        val track: SoundCloudSetClient.Track,
        val trackNo: Int,
        val file: File?,
    )

    private val main = Handler(Looper.getMainLooper())
    /** 解析、封面抓取与音频下载分池执行（解析/封面使用多槽并发池，取消慢连接后新任务立刻启动不排队）。 */
    private val resolveExecutor = Executors.newFixedThreadPool(3) { r ->
        Thread(r, "sc-resolve").apply { isDaemon = true }
    }
    private val coverExecutor = Executors.newFixedThreadPool(2) { r ->
        Thread(r, "sc-cover").apply { isDaemon = true }
    }
    private val audioExecutor = Executors.newSingleThreadExecutor { r ->
        Thread(r, "sc-audio").apply { isDaemon = true }
    }
    private val cancelRequested = AtomicBoolean(false)

    @Volatile
    private var stopRequested = false

    /** 解析代次：换链接或手动停止后丢弃迟到的旧结果 */
    private var resolveSeq = 0
    private var resolveFuture: java.util.concurrent.Future<*>? = null
    /** 封面与音频各自独立任务代次 */
    private var coverSeq = 0
    private var coverFuture: java.util.concurrent.Future<*>? = null
    private var taskSeq = 0
    private var cacheScanSeq = 0
    private var retryAction: (() -> Unit)? = null
    private var resolvedUrl = ""

    /** 状态变更回调（始终在主线程触发）。 */
    var listener: (() -> Unit)? = null

    /**
     * 输入框绑定 Compose 状态：COUI 的 TextField 是受控组件，
     * 只有读 Compose 状态才能在打字时刷新显示。
     */
    private val queryState = mutableStateOf("")

    var query: String
        get() = queryState.value
        set(value) {
            if (queryState.value == value) return
            queryState.value = value
            if (!busy && SoundCloudCoverClient.extractUrl(value) != resolvedUrl) {
                taskPhase = TaskPhase.IDLE
                hideRetry()
            }
            updateHandoff()
            notifyChanged()
        }

    var resolvePhase: ResolvePhase = ResolvePhase.IDLE
        private set

    var taskPhase: TaskPhase = TaskPhase.IDLE
        private set

    var resolveError: String = ""
        private set

    val resolving: Boolean
        get() = resolvePhase == ResolvePhase.PARSING

    var coverDownloading = false
        private set

    var audioDownloading = false
        private set

    /** 真实音频下载进度（0..100），不确定阶段为 null，绝不使用假进度。 */
    var audioPercent: Int? = null
        private set

    val busy: Boolean
        get() = resolving || coverDownloading || audioDownloading

    var status = ""
        private set

    internal var track: SoundCloudApiClient.Track? = null
        private set

    internal var playlist: SoundCloudSetClient.Set? = null
        private set

    var coverFile: File? = null
        private set

    /** 封面结构化元数据（独立于长文件名存储，杜绝封面加载后分辨率信息被省略号截断）。 */
    var coverWidth: Int = 0
        private set

    var coverHeight: Int = 0
        private set

    var coverVariant: String = ""
        private set

    var coverFileName: String = ""
        private set

    var coverFailed: Boolean = false
        private set

    /** 预览图异步解码得到的尺寸（尚未下载封面原图前即展示真实分辨率，不留空白）。 */
    var previewWidth: Int = 0
        private set

    var previewHeight: Int = 0
        private set

    var previewFailed: Boolean = false
        private set

    private var previewReportedUrl: String = ""

    var coverInfo = ""
        private set

    var format = LucidaClient.FORMATS[0]
        private set

    var convertToWav = false
        private set

    var downloaded: List<Downloaded> = emptyList()
        private set

    internal var failed: List<FailedItem> = emptyList()
        private set

    /** 本批或本地已存在但走了声云直连（非所选音质）的曲目清单。 */
    internal var directFallbackItems: List<DirectFallbackItem> = emptyList()
        private set

    /** 多曲目展开选曲状态（以曲目规范 URL 为键；默认全选全部可下载曲目）。 */
    var trackListExpanded: Boolean = false
        private set

    var selectedTrackUrls: Set<String> = emptySet()
        private set

    /** 本地已精准匹配缓存的曲目 URL 集合（按当前格式与 WAV 开关实时刷新）。 */
    var cachedTrackUrls: Set<String> = emptySet()
        private set

    /** 本地缓存中标记为「声云直连低码率」的曲目 URL 集合。 */
    var directTrackUrls: Set<String> = emptySet()
        private set

    /** 当前链接在本地目录中已精准匹配的音频数（按曲目 ID/URL + 格式/WAV 校验）。 */
    var localAudioCount: Int = 0
        private set

    /** 当前链接的封面在本地目录中是否已精准匹配。 */
    var localCoverCached: Boolean = false
        private set

    var wantAudio = false
        private set

    var wantCover = false
        private set

    var wantSource = false
        private set

    var wantAlbumTitle = false
        private set

    var wantReleaseDate = false
        private set

    var wantDescription = false
        private set

    private var userUncheckedAudio = false

    val hasRetry: Boolean get() = retryAction != null
    val isMultiTrackSet: Boolean get() = SoundCloudDownloadStatus.isMultiTrackSet(playlist)
    val hasAudio: Boolean get() = handoffTracksSnapshot().isNotEmpty()
    val handoffAudioCount: Int get() = handoffTracksSnapshot().size
    val hasCover: Boolean get() = coverFile?.isFile == true
    val hasSource: Boolean get() = currentUrl().isNotEmpty()
    val handoffAlbumTitle: String
        get() = playlist?.title?.trim().orEmpty().ifEmpty { track?.title?.trim().orEmpty() }
    val handoffReleaseDate: String
        get() {
            val raw = playlist?.let { set ->
                set.releaseDate.ifBlank {
                    set.tracks.firstOrNull { it.releaseDate.isNotBlank() }?.releaseDate.orEmpty()
                }
            } ?: track?.releaseDate.orEmpty()
            return SoundCloudDownloadStatus.normalizeDateOnly(raw)
        }
    val isMultiTrackIntro: Boolean
        get() = (playlist?.tracks?.size ?: 0) > 1
    val handoffDescription: String
        get() {
            val set = playlist
            return if (set != null) {
                if (set.tracks.size <= 1) {
                    set.description.ifBlank { set.tracks.firstOrNull()?.description.orEmpty() }
                } else {
                    set.description
                }
            } else {
                track?.description.orEmpty()
            }
        }
    val hasAlbumTitle: Boolean get() = handoffAlbumTitle.isNotEmpty()
    val hasReleaseDate: Boolean get() = handoffReleaseDate.isNotEmpty()
    val hasDescription: Boolean get() = handoffDescription.isNotEmpty()
    val canHandoff: Boolean
        get() = !busy && (
            (hasAudio && wantAudio) ||
                (hasCover && wantCover) ||
                (hasSource && wantSource) ||
                (hasAlbumTitle && wantAlbumTitle) ||
                (hasReleaseDate && wantReleaseDate) ||
                (hasDescription && wantDescription)
            )

    fun toggleTrackListExpanded() {
        trackListExpanded = !trackListExpanded
        notifyChanged()
    }

    private fun onTrackSelectionUpdated() {
        if (hasAudio && !userUncheckedAudio) {
            wantAudio = true
        }
        updateHandoff()
        notifyChanged()
    }

    fun toggleTrackSelected(trackUrl: String) {
        if (busy || trackUrl.isEmpty()) return
        val next = LinkedHashSet(selectedTrackUrls)
        if (!next.add(trackUrl)) {
            next.remove(trackUrl)
        }
        selectedTrackUrls = next
        onTrackSelectionUpdated()
    }

    fun selectAllTracks() {
        val set = playlist ?: return
        if (busy) return
        selectedTrackUrls = set.tracks.filter { !it.previewOnly }.map { it.url }.toCollection(LinkedHashSet())
        onTrackSelectionUpdated()
    }

    fun selectDirectFallbackTracks() {
        val set = playlist ?: return
        if (busy) return
        selectedTrackUrls = set.tracks
            .filter { !it.previewOnly && it.url in directTrackUrls }
            .map { it.url }
            .toCollection(LinkedHashSet())
        onTrackSelectionUpdated()
    }

    fun invertTrackSelection() {
        val set = playlist ?: return
        if (busy) return
        val next = LinkedHashSet<String>()
        for (t in set.tracks) {
            if (!t.previewOnly && t.url !in selectedTrackUrls) {
                next.add(t.url)
            }
        }
        selectedTrackUrls = next
        onTrackSelectionUpdated()
    }

    fun clearTrackSelection() {
        if (busy) return
        selectedTrackUrls = emptySet()
        onTrackSelectionUpdated()
    }

    private fun initDefaultSelectionForSet(set: SoundCloudSetClient.Set, reset: Boolean) {
        val valid = set.tracks.filter { !it.previewOnly }.map { it.url }.toCollection(LinkedHashSet())
        selectedTrackUrls = if (reset || selectedTrackUrls.isEmpty()) {
            valid
        } else {
            val kept = selectedTrackUrls.filterTo(LinkedHashSet()) { it in valid }
            if (kept.isEmpty()) valid else kept
        }
    }

    private fun handoffTracksSnapshot(): List<Downloaded> =
        SoundCloudDownloadStatus.filterSelectedHandoff(
            downloaded,
            isMultiTrackSet,
            selectedTrackUrls,
        ) { it.trackUrl }

    fun currentUrl(): String = SoundCloudCoverClient.extractUrl(query)

    fun setFormat(value: String) {
        if (value !in LucidaClient.FORMATS || format == value) return
        format = value
        notifyChanged()
        if (!busy) {
            refreshLocalCacheAsync()
        }
    }

    fun setConvertToWav(value: Boolean) {
        if (convertToWav == value) return
        convertToWav = value
        notifyChanged()
        if (!busy) {
            refreshLocalCacheAsync()
        }
    }

    fun setWantAudio(value: Boolean) {
        userUncheckedAudio = !value
        wantAudio = value && hasAudio && !busy
        notifyChanged()
    }

    /** 曲目列表内联快捷入口：确保已选就绪音频参与传入并直接交接给专辑上传页。 */
    fun transferSelectedToAlbum(): Boolean {
        if (busy || !hasAudio) return false
        userUncheckedAudio = false
        wantAudio = true
        updateHandoff()
        notifyChanged()
        return transferToAlbum()
    }

    fun setWantCover(value: Boolean) {
        wantCover = value && hasCover && !busy
        notifyChanged()
    }

    fun setWantSource(value: Boolean) {
        wantSource = value && hasSource && !busy
        notifyChanged()
    }

    fun setWantAlbumTitle(value: Boolean) {
        wantAlbumTitle = value && hasAlbumTitle && !busy
        notifyChanged()
    }

    fun setWantReleaseDate(value: Boolean) {
        wantReleaseDate = value && hasReleaseDate && !busy
        notifyChanged()
    }

    fun setWantDescription(value: Boolean) {
        wantDescription = value && hasDescription && !busy
        notifyChanged()
    }

    /** 读取剪贴板并归一化为链接；返回是否读到了内容。 */
    fun pasteFromClipboard(): Boolean {
        val manager = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
            ?: return false
        if (!manager.hasPrimaryClip()) return false
        val clip = manager.primaryClip ?: return false
        if (clip.itemCount == 0) return false
        val text = clip.getItemAt(0).coerceToText(context)?.toString().orEmpty()
        if (text.isEmpty()) return false
        query = SoundCloudCoverClient.extractUrl(text)
        return true
    }

    /** 预览图加载回调：记录真实像素分辨率或失败状态，保证封面加载前后分辨率字段独立完整显示。 */
    fun reportPreviewResult(url: String, width: Int, height: Int, failed: Boolean) {
        if (url.isEmpty()) return
        if (url == previewReportedUrl && width == previewWidth && height == previewHeight && failed == previewFailed) {
            return
        }
        previewReportedUrl = url
        previewWidth = width.coerceAtLeast(0)
        previewHeight = height.coerceAtLeast(0)
        previewFailed = failed
        notifyChanged()
    }

    fun resolve() {
        val url = currentUrl()
        if (url.isEmpty()) {
            resolvePhase = ResolvePhase.FAILED
            taskPhase = TaskPhase.FAILED
            resolveError = context.getString(R.string.sc_error_no_url)
            setStatus(resolveError)
            return
        }
        val seq = ++resolveSeq
        resolveFuture?.cancel(true)
        resolvePhase = ResolvePhase.PARSING
        taskPhase = TaskPhase.PARSING
        resolveError = ""
        hideRetry()
        status = context.getString(R.string.sc_status_resolving)
        updateHandoff()
        notifyChanged()
        resolveFuture = resolveExecutor.submit {
            try {
                // set 链接先按播放列表解析；拿不到曲目清单时回退单曲解析
                if (SoundCloudSetClient.looksLikeSet(url)) {
                    post {
                        if (seq == resolveSeq && resolvePhase == ResolvePhase.PARSING) {
                            taskPhase = TaskPhase.RESOLVING
                        }
                    }
                    var parsed: SoundCloudSetClient.Set? = null
                    try {
                        parsed = SoundCloudSetClient.fetch(url)
                    } catch (ignored: Exception) {
                        // 短链失效或页面被风控，交给单曲通道或报错
                    }
                    if (parsed != null) {
                        val result = parsed
                        post {
                            if (seq != resolveSeq) return@post
                            val urlChanged = url != resolvedUrl
                            resetDownloadsIfUrlChanged(url)
                            playlist = result
                            track = null
                            initDefaultSelectionForSet(result, urlChanged)
                            resolvePhase = ResolvePhase.RESOLVED
                            taskPhase = if (result.previewCount > 0 || result.unavailableCount > 0) {
                                TaskPhase.PARTIAL
                            } else {
                                TaskPhase.READY
                            }
                            resolveError = ""
                            hideRetry()
                            status = "已解析：" + result.title + " · " + result.totalCount + " 首" +
                                if (result.unavailableCount > 0) {
                                    "（" + result.unavailableCount + " 首不可用）"
                                } else {
                                    ""
                                }
                            updateHandoff()
                            refreshLocalCacheAsync()
                        }
                        return@submit
                    }
                    // 仅当路径明确包含 /sets/ 或 /playlists/ 时才禁止回退单曲；on.soundcloud.com 短链允许回退单曲解析
                    if (SoundCloudSetClient.isExplicitSet(url)) {
                        throw Exception(context.getString(R.string.sc_set_parse_failed))
                    }
                }
                post {
                    if (seq == resolveSeq && resolvePhase == ResolvePhase.PARSING) {
                        taskPhase = TaskPhase.RESOLVING
                    }
                }
                val resolved = SoundCloudApiClient.resolve(url)
                post {
                    if (seq != resolveSeq) return@post
                    resetDownloadsIfUrlChanged(url)
                    playlist = null
                    track = resolved
                    resolvePhase = ResolvePhase.RESOLVED
                    taskPhase = if (resolved.previewOnly) TaskPhase.PARTIAL else TaskPhase.READY
                    resolveError = ""
                    hideRetry()
                    status = "已解析：" + resolved.title
                    updateHandoff()
                    refreshLocalCacheAsync()
                }
            } catch (e: Exception) {
                post {
                    if (seq != resolveSeq) return@post
                    val msg = context.getString(R.string.sc_resolve_failed, messageOf(e))
                    resolvePhase = ResolvePhase.FAILED
                    taskPhase = TaskPhase.FAILED
                    resolveError = msg
                    status = msg
                    showRetry { resolve() }
                }
            }
        }
    }

    fun downloadCover() {
        val url = currentUrl()
        if (url.isEmpty()) {
            setStatus(context.getString(R.string.sc_error_no_url))
            return
        }
        if (coverDownloading || audioDownloading) return
        val fallback = track?.coverUrl ?: playlist?.artworkUrl.orEmpty()
        val fallbackTitle = track?.title ?: playlist?.title.orEmpty()
        val seq = ++coverSeq
        coverFuture?.cancel(true)
        coverDownloading = true
        coverFailed = false
        taskPhase = TaskPhase.DOWNLOADING_COVER
        coverInfo = context.getString(R.string.sc_progress_cover)
        hideRetry()
        status = context.getString(R.string.sc_progress_cover)
        updateHandoff()
        notifyChanged()
        coverFuture = coverExecutor.submit {
            try {
                val dir = DownloadStore.dir(context, DownloadStore.KIND_COVER)
                val result = SoundCloudCoverClient.fetch(url, fallback, dir, fallbackTitle)
                SoundCloudDownloadIndex.get(context).recordCover(
                    result.file, url, fallback, result.variant, result.width, result.height, result.title,
                )
                DownloadStore.exportAsync(context, DownloadStore.KIND_COVER, result.file)
                post {
                    if (seq != coverSeq) return@post
                    coverDownloading = false
                    coverFailed = false
                    localCoverCached = true
                    coverFile = result.file
                    coverWidth = result.width
                    coverHeight = result.height
                    coverVariant = if (result.isOriginal()) "original" else result.variant.orEmpty()
                    coverFileName = result.file.name
                    coverInfo = context.getString(R.string.sc_status_cover_ok, result.file.name) +
                        " · " + result.width + "×" + result.height +
                        if (result.isOriginal()) " · original" else " · " + result.variant
                    if (!audioDownloading) {
                        taskPhase = TaskPhase.COMPLETED
                    }
                    hideRetry()
                    status = context.getString(R.string.sc_status_cover_ok, result.file.name)
                    wantCover = true
                    updateHandoff()
                }
            } catch (e: Exception) {
                post {
                    if (seq != coverSeq) return@post
                    coverDownloading = false
                    coverFailed = true
                    coverInfo = context.getString(R.string.sc_no_cover)
                    if (!audioDownloading) {
                        taskPhase = TaskPhase.FAILED
                    }
                    status = context.getString(R.string.sc_cover_failed, messageOf(e))
                    showRetry { downloadCover() }
                }
            }
        }
    }

    fun downloadAudio() {
        val url = currentUrl()
        if (url.isEmpty()) {
            setStatus(context.getString(R.string.sc_error_no_url))
            return
        }
        if (audioDownloading || coverDownloading) return
        val current = playlist
        if (current != null) {
            downloadSetAudio(current)
            return
        }
        val convert = convertToWav
        // 转换 WAV 需要可解码的容器，统一让 lucida 产出 m4a-aac-320
        val lucidaFormat = if (convert) "m4a-aac-320" else format
        // 若已解析出曲目规范链接，优先传规范链接（避免 on.soundcloud.com 短链或追踪参数触发 lucida 后端 undefined 异常）
        val resolvedTrack = track
        val resolvedUrl = resolvedTrack?.url?.takeIf { it.isNotBlank() } ?: url
        val title = titleOf(resolvedTrack?.title, resolvedUrl)
        val artist = resolvedTrack?.artist.orEmpty()
        val trackId = resolvedTrack?.id ?: 0L
        val tags = tagsFor(title, artist, resolvedTrack, null, null, 0, resolvedUrl)
        val seq = ++taskSeq
        cancelRequested.set(false)
        stopRequested = false
        audioDownloading = true
        audioPercent = null
        taskPhase = TaskPhase.CONNECTING
        hideRetry()
        status = "正在连接音源服务…"
        updateHandoff()
        notifyChanged()
        SoundCloudDownloader.resetPrompt()
        audioExecutor.execute {
            try {
                val dir = DownloadStore.dir(context, DownloadStore.KIND_AUDIO)
                val index = SoundCloudDownloadIndex.get(context)
                val safeBase = index.resolveNonCollidingBaseName(dir, title, trackId, resolvedUrl, convert)
                val lastPct = AtomicInteger(-1)
                val lastDone = AtomicLong(0L)
                val lastTotal = AtomicLong(-1L)
                val lastSpeed = AtomicLong(0L)
                val dlResult = SoundCloudDownloader.downloadWithResult(
                    activity, resolvedUrl, lucidaFormat, dir, safeBase, tags,
                    object : SoundCloudDownloader.Progress {
                        override fun onStatus(text: String) {
                            post {
                                if (seq != taskSeq || cancelRequested.get()) return@post
                                taskPhase = phaseFromStatusText(text, TaskPhase.CONNECTING)
                                status = text
                            }
                        }

                        override fun onPercent(percent: Int) {
                            lastPct.set(percent.coerceIn(0, 100))
                            post {
                                if (seq != taskSeq || cancelRequested.get()) return@post
                                taskPhase = TaskPhase.DOWNLOADING_AUDIO
                                audioPercent = lastPct.get()
                                status = SoundCloudDownloadStatus.formatSingleTransfer(
                                    lastPct.get(), lastDone.get(), lastTotal.get(), lastSpeed.get(),
                                )
                            }
                        }

                        override fun onTransfer(done: Long, total: Long, bytesPerSec: Long) {
                            lastDone.set(done)
                            lastTotal.set(total)
                            lastSpeed.set(bytesPerSec)
                            val pct = if (total > 0L) ((done * 100L) / total).toInt().coerceIn(0, 100) else lastPct.get()
                            post {
                                if (seq != taskSeq || cancelRequested.get()) return@post
                                taskPhase = TaskPhase.DOWNLOADING_AUDIO
                                if (pct >= 0) audioPercent = pct
                                status = SoundCloudDownloadStatus.formatSingleTransfer(pct, done, total, bytesPerSec)
                            }
                        }
                    },
                    cancelRequested,
                    null,
                )
                val usedDirect = dlResult.directFallback
                val downloadedFile = dlResult.file
                var result = downloadedFile
                if (convert) {
                    post {
                        if (seq == taskSeq && !cancelRequested.get()) {
                            audioPercent = null
                            taskPhase = TaskPhase.DECODING
                            status = context.getString(R.string.sc_progress_convert)
                        }
                    }
                    val wav = File(downloadedFile.parentFile, stripExt(downloadedFile.name) + "-32bit.wav")
                    result = PcmWavConverter.toWav32(
                        downloadedFile, wav,
                        PcmWavConverter.Progress { text ->
                            post {
                                if (seq == taskSeq && !cancelRequested.get()) {
                                    taskPhase = phaseFromStatusText(text, TaskPhase.DECODING)
                                    status = text
                                }
                            }
                        },
                        cancelRequested,
                    )
                    if (!cancelRequested.get()) {
                        post {
                            if (seq == taskSeq && !cancelRequested.get()) {
                                taskPhase = TaskPhase.TAGGING_SAVING
                                status = "正在写入 WAV 元数据…"
                            }
                        }
                        AudioTagger.write(result, tags)
                    }
                }
                val finalFile = result
                post {
                    if (seq == taskSeq && !cancelRequested.get()) {
                        taskPhase = TaskPhase.TAGGING_SAVING
                    }
                }
                index.recordTrack(finalFile, trackId, resolvedUrl, "", lucidaFormat, convert, tags, usedDirect)
                DownloadStore.exportAsync(context, DownloadStore.KIND_AUDIO, finalFile)
                post {
                    if (seq != taskSeq) return@post
                    audioDownloading = false
                    audioPercent = null
                    taskPhase = if (usedDirect) TaskPhase.PARTIAL else TaskPhase.COMPLETED
                    downloaded = listOf(
                        Downloaded(
                            file = finalFile,
                            title = title,
                            artist = artist,
                            trackNo = 1,
                            trackUrl = resolvedUrl,
                            trackId = trackId,
                            genre = resolvedTrack?.genre.orEmpty(),
                            releaseDate = resolvedTrack?.releaseDate.orEmpty(),
                            directFallback = usedDirect,
                        ),
                    )
                    localAudioCount = 1
                    cachedTrackUrls = setOf(resolvedUrl)
                    directTrackUrls = if (usedDirect) setOf(resolvedUrl) else emptySet()
                    hideRetry()
                    val baseStatus = context.getString(
                        if (convert) R.string.sc_status_convert_ok else R.string.sc_status_audio_ok,
                        finalFile.name,
                    )
                    status = if (usedDirect) {
                        "$baseStatus（本次走了声云直连低码率，可点「重下音频」再试 lucida）"
                    } else {
                        baseStatus
                    }
                    wantAudio = true
                    updateHandoff()
                }
            } catch (e: Exception) {
                val cancelled = cancelRequested.get()
                post {
                    if (seq != taskSeq) return@post
                    audioDownloading = false
                    audioPercent = null
                    if (cancelled) {
                        taskPhase = TaskPhase.CANCELLED
                        status = context.getString(R.string.sc_status_stopped)
                        hideRetry()
                        updateHandoff()
                        return@post
                    }
                    taskPhase = TaskPhase.FAILED
                    status = context.getString(R.string.sc_audio_failed, messageOf(e))
                    showRetry { downloadAudio() }
                }
            }
        }
    }

    /** 批量下载 set 里用户勾选的曲目：自动精准复用本地已下载曲目（所选全部已下载时执行重下），单首失败不中断并标记直连降级。 */
    private fun downloadSetAudio(current: SoundCloudSetClient.Set) {
        if (current.tracks.isEmpty()) {
            setStatus(context.getString(R.string.sc_set_empty))
            return
        }
        val convert = convertToWav
        val lucidaFormat = if (convert) "m4a-aac-320" else format
        val total = current.tracks.size
        val downloadable = maxOf(0, total - current.previewCount)
        if (downloadable == 0) {
            setStatus(context.getString(R.string.sc_status_set_all_preview, current.previewCount))
            return
        }
        val multiTrack = SoundCloudDownloadStatus.isMultiTrackSet(current)
        val selectedUrls = selectedTrackUrls
        val targetTracks = ArrayList<Pair<Int, SoundCloudSetClient.Track>>()
        var orderCursor = 0
        for (item in current.tracks) {
            if (item.previewOnly) continue
            orderCursor++
            if (!multiTrack || item.url in selectedUrls) {
                targetTracks.add(orderCursor to item)
            }
        }
        if (targetTracks.isEmpty()) {
            setStatus("请先在「曲目选择与元数据」中勾选至少一首曲目")
            return
        }
        val targetCount = targetTracks.size
        val isFullSet = targetCount == downloadable
        val seq = ++taskSeq
        cancelRequested.set(false)
        stopRequested = false
        audioDownloading = true
        audioPercent = 0
        taskPhase = TaskPhase.CONNECTING
        failed = emptyList()
        hideRetry()
        status = context.getString(R.string.sc_progress_set, 0, targetCount, 0)
        updateHandoff()
        notifyChanged()
        SoundCloudDownloader.resetPrompt()
        audioExecutor.execute {
            val dir = DownloadStore.dir(context, DownloadStore.KIND_AUDIO)
            val index = SoundCloudDownloadIndex.get(context)
            // 先扫描全专辑本地缓存，便于未选中的已有曲目仍保留在本地缓存视图中
            val cachedByUrl = HashMap<String, SoundCloudDownloadIndex.TrackEntry>()
            for (item in current.tracks) {
                if (item.previewOnly) continue
                val hit = index.findTrack(item.id, item.url, lucidaFormat, convert, dir)
                if (hit != null && hit.file().isFile) {
                    cachedByUrl[item.url] = hit
                }
            }
            val cachedInTargets = targetTracks.count { cachedByUrl.containsKey(it.second.url) }
            // 所选曲目中部分已在本地时自动续下跳过已有；所选全部已在本地时按用户点击执行重下
            val reuseCached = cachedInTargets in 1 until targetCount

            val out = ArrayList<Downloaded>()
            val failedItems = ArrayList<FailedItem>()
            var newlyDownloaded = 0
            var reusedLocal = 0
            var stopped = false

            SoundCloudDownloader.BatchSession().use { batchSession ->
                for (i in targetTracks.indices) {
                    if (stopRequested || cancelRequested.get()) {
                        stopped = true
                        break
                    }
                    val (albumTrackNo, item) = targetTracks[i]
                    val stepIdx = i + 1
                    val trackTitle = titleOf(item.title, item.url)

                    val cachedHit = if (reuseCached) cachedByUrl[item.url] else null
                    if (cachedHit != null && cachedHit.file().isFile) {
                        reusedLocal++
                        out.add(
                            Downloaded(
                                file = cachedHit.file(),
                                title = item.title.ifBlank { trackTitle },
                                artist = item.artist,
                                trackNo = albumTrackNo,
                                trackUrl = item.url,
                                trackId = item.id,
                                genre = item.genre.ifBlank { current.genre },
                                releaseDate = item.releaseDate.ifBlank { current.releaseDate },
                                album = current.title,
                                directFallback = cachedHit.directFallback,
                            ),
                        )
                        val doneTotal = newlyDownloaded + reusedLocal
                        val failedNow = failedItems.size
                        val reusedNow = reusedLocal
                        post {
                            if (seq != taskSeq || cancelRequested.get()) return@post
                            audioPercent = (stepIdx * 100 / targetCount).coerceIn(0, 100)
                            taskPhase = TaskPhase.CONNECTING
                            status = SoundCloudDownloadStatus.formatSetProgress(
                                trackTitle, stepIdx, targetCount, "已存在本地，自动跳过",
                                doneTotal, reusedNow, failedNow,
                            )
                        }
                        continue
                    }

                    // 每开始新一首曲目：显式复位 taskPhase = CONNECTING，彻底修复上一首 WAV 转码态滞留 Bug
                    val doneBefore = newlyDownloaded + reusedLocal
                    val reusedBefore = reusedLocal
                    val failedBefore = failedItems.size
                    post {
                        if (seq != taskSeq || cancelRequested.get()) return@post
                        audioPercent = ((stepIdx - 1) * 100 / targetCount).coerceIn(0, 99)
                        taskPhase = TaskPhase.CONNECTING
                        status = SoundCloudDownloadStatus.formatSetProgress(
                            trackTitle, stepIdx, targetCount, "准备下载…",
                            doneBefore, reusedBefore, failedBefore,
                        )
                    }
                    try {
                        val desiredBase = String.format(Locale.CHINA, "%02d - %s", albumTrackNo, trackTitle)
                        val safeBase = index.resolveNonCollidingBaseName(
                            dir, desiredBase, item.id, item.url, convert,
                        )
                        val tags = tagsFor(trackTitle, item.artist, null, current, item, albumTrackNo, item.url)
                        val lastPct = AtomicInteger(-1)
                        val lastDone = AtomicLong(0L)
                        val lastTotal = AtomicLong(-1L)
                        val lastSpeed = AtomicLong(0L)
                        val dlRes = SoundCloudDownloader.downloadWithResult(
                            activity, item.url, lucidaFormat, dir, safeBase, tags,
                            object : SoundCloudDownloader.Progress {
                                override fun onStatus(text: String) {
                                    post {
                                        if (seq != taskSeq || cancelRequested.get()) return@post
                                        taskPhase = phaseFromStatusText(text, TaskPhase.CONNECTING)
                                        status = SoundCloudDownloadStatus.formatSetProgress(
                                            trackTitle, stepIdx, targetCount, text,
                                            doneBefore, reusedBefore, failedBefore,
                                        )
                                    }
                                }

                                override fun onPercent(percent: Int) {
                                    val p = percent.coerceIn(0, 100)
                                    lastPct.set(p)
                                    post {
                                        if (seq != taskSeq || cancelRequested.get()) return@post
                                        taskPhase = TaskPhase.DOWNLOADING_AUDIO
                                        audioPercent = (((stepIdx - 1) * 100 + p) / targetCount)
                                            .coerceIn(0, 100)
                                        val detail = SoundCloudDownloadStatus.formatTransferDetail(
                                            p, lastDone.get(), lastTotal.get(), lastSpeed.get(),
                                        )
                                        status = SoundCloudDownloadStatus.formatSetProgress(
                                            trackTitle, stepIdx, targetCount, "下载中 $detail",
                                            doneBefore, reusedBefore, failedBefore,
                                        )
                                    }
                                }

                                override fun onTransfer(done: Long, totalBytes: Long, bytesPerSec: Long) {
                                    lastDone.set(done)
                                    lastTotal.set(totalBytes)
                                    lastSpeed.set(bytesPerSec)
                                    val p = if (totalBytes > 0L) {
                                        ((done * 100L) / totalBytes).toInt().coerceIn(0, 100)
                                    } else {
                                        lastPct.get()
                                    }
                                    post {
                                        if (seq != taskSeq || cancelRequested.get()) return@post
                                        taskPhase = TaskPhase.DOWNLOADING_AUDIO
                                        if (p >= 0) {
                                            audioPercent = (((stepIdx - 1) * 100 + p) / targetCount)
                                                .coerceIn(0, 100)
                                        }
                                        val detail = SoundCloudDownloadStatus.formatTransferDetail(
                                            p, done, totalBytes, bytesPerSec,
                                        )
                                        status = SoundCloudDownloadStatus.formatSetProgress(
                                            trackTitle, stepIdx, targetCount, "下载中 $detail",
                                            doneBefore, reusedBefore, failedBefore,
                                        )
                                    }
                                }
                            },
                            cancelRequested,
                            batchSession,
                        )
                        val usedDirect = dlRes.directFallback
                        var result = dlRes.file
                        if (convert) {
                            post {
                                if (seq == taskSeq && !cancelRequested.get()) {
                                    taskPhase = TaskPhase.DECODING
                                    status = SoundCloudDownloadStatus.formatSetProgress(
                                        trackTitle, stepIdx, targetCount, "正在解码音频…",
                                        doneBefore, reusedBefore, failedBefore,
                                    )
                                }
                            }
                            val wav = File(result.parentFile, stripExt(result.name) + "-32bit.wav")
                            result = PcmWavConverter.toWav32(
                                result, wav,
                                PcmWavConverter.Progress { text ->
                                    post {
                                        if (seq == taskSeq && !cancelRequested.get()) {
                                            taskPhase = phaseFromStatusText(text, TaskPhase.DECODING)
                                            status = SoundCloudDownloadStatus.formatSetProgress(
                                                trackTitle, stepIdx, targetCount, text,
                                                doneBefore, reusedBefore, failedBefore,
                                            )
                                        }
                                    }
                                },
                                cancelRequested,
                            )
                            if (!cancelRequested.get()) {
                                post {
                                    if (seq == taskSeq && !cancelRequested.get()) {
                                        taskPhase = TaskPhase.TAGGING_SAVING
                                        status = SoundCloudDownloadStatus.formatSetProgress(
                                            trackTitle, stepIdx, targetCount, "正在写入 WAV 元数据…",
                                            doneBefore, reusedBefore, failedBefore,
                                        )
                                    }
                                }
                                AudioTagger.write(result, tags)
                            }
                        }
                        if (cancelRequested.get() || stopRequested) {
                            stopped = true
                            break
                        }
                        index.recordTrack(
                            result, item.id, item.url, current.url, lucidaFormat, convert, tags, usedDirect,
                        )
                        newlyDownloaded++
                        out.add(
                            Downloaded(
                                file = result,
                                title = item.title.ifBlank { trackTitle },
                                artist = item.artist,
                                trackNo = albumTrackNo,
                                trackUrl = item.url,
                                trackId = item.id,
                                genre = item.genre.ifBlank { current.genre },
                                releaseDate = item.releaseDate.ifBlank { current.releaseDate },
                                album = current.title,
                                directFallback = usedDirect,
                            ),
                        )
                        DownloadStore.exportAsync(context, DownloadStore.KIND_AUDIO, result)
                    } catch (e: Exception) {
                        if (stopRequested || cancelRequested.get()) {
                            stopped = true
                            break
                        }
                        failedItems.add(FailedItem(item, compactError(e)))
                    }
                }
            }
            val failedCount = failedItems.size
            val previewSkipped = if (isFullSet) current.previewCount else 0
            val newlyCount = newlyDownloaded
            val reusedCount = reusedLocal
            val remaining = maxOf(0, targetCount - (newlyCount + reusedCount + failedCount))
            val wasStopped = stopped
            // 把本次下载与同一 Set 内其他本地已存在曲目合并，确保缓存视图与交接清单完整一致
            val mergedByUrl = LinkedHashMap<String, Downloaded>()
            var posAll = 0
            for (item in current.tracks) {
                if (item.previewOnly) continue
                posAll++
                val hit = cachedByUrl[item.url]
                if (hit != null && hit.file().isFile) {
                    mergedByUrl[item.url] = Downloaded(
                        file = hit.file(),
                        title = item.title.ifBlank { titleOf(item.title, item.url) },
                        artist = item.artist,
                        trackNo = posAll,
                        trackUrl = item.url,
                        trackId = item.id,
                        genre = item.genre.ifBlank { current.genre },
                        releaseDate = item.releaseDate.ifBlank { current.releaseDate },
                        album = current.title,
                        directFallback = hit.directFallback,
                    )
                }
            }
            for (d in out) {
                mergedByUrl[d.trackUrl] = d
            }
            val allReady = mergedByUrl.values.sortedBy { it.trackNo }
            val batchDirectCount = out.count { it.directFallback }
            val directItems = buildDirectFallbackItems(current, allReady)
            post {
                if (seq != taskSeq) return@post
                audioDownloading = false
                audioPercent = null
                downloaded = allReady
                localAudioCount = allReady.size
                cachedTrackUrls = allReady.map { it.trackUrl }.toSet()
                directTrackUrls = allReady.filter { it.directFallback }.map { it.trackUrl }.toSet()
                directFallbackItems = directItems
                failed = failedItems.toList()
                hideRetry()
                taskPhase = when {
                    wasStopped -> TaskPhase.CANCELLED
                    out.isEmpty() && failedCount > 0 -> TaskPhase.FAILED
                    out.isEmpty() && previewSkipped > 0 -> TaskPhase.PARTIAL
                    failedCount == 0 && previewSkipped == 0 && batchDirectCount == 0 -> TaskPhase.COMPLETED
                    else -> TaskPhase.PARTIAL
                }
                status = SoundCloudDownloadStatus.formatSetSummary(
                    out.size, newlyCount, reusedCount, failedCount, previewSkipped,
                    wasStopped, remaining, batchDirectCount,
                )
                if (!wasStopped && out.isEmpty() && failedCount > 0) {
                    showRetry { thisOrNullSet()?.let { downloadSetAudio(it) } }
                }
                if (hasAudio) userUncheckedAudio = false
                wantAudio = hasAudio
                updateHandoff()
            }
        }
    }

    private fun buildDirectFallbackItems(
        set: SoundCloudSetClient.Set?,
        ready: List<Downloaded>,
    ): List<DirectFallbackItem> {
        if (set == null || ready.isEmpty()) return emptyList()
        val byUrl = ready.associateBy { it.trackUrl }
        val list = ArrayList<DirectFallbackItem>()
        var order = 0
        for (item in set.tracks) {
            if (item.previewOnly) continue
            order++
            val d = byUrl[item.url]
            if (d != null && d.directFallback) {
                list.add(DirectFallbackItem(item, order, d.file))
            }
        }
        return list
    }

    private fun thisOrNullSet(): SoundCloudSetClient.Set? = playlist

    /** 单首重下（失败重下 / 展开曲目单首重下 / 直连曲目单独用 lucida 重下均走此入口）。 */
    internal fun retryFailedTrack(item: SoundCloudSetClient.Track) {
        retryFailedTracks(listOf(item))
    }

    /** 一键用 lucida 重下所有降级为声云直连的曲目。 */
    internal fun redownloadDirectFallbackTracks() {
        val list = directFallbackItems.map { it.track }
        if (list.isEmpty()) return
        retryFailedTracks(list)
    }

    /** 批量重试全部失败曲目（复用 BatchSession）。 */
    internal fun retryAllFailedTracks() {
        val list = failed.map { it.track }
        if (list.isEmpty()) return
        retryFailedTracks(list)
    }

    private fun retryFailedTracks(targets: List<SoundCloudSetClient.Track>) {
        if (audioDownloading || coverDownloading || targets.isEmpty()) return
        val convert = convertToWav
        val lucidaFormat = if (convert) "m4a-aac-320" else format
        val current = playlist
        val total = targets.size
        val seq = ++taskSeq
        cancelRequested.set(false)
        stopRequested = false
        audioDownloading = true
        audioPercent = 0
        taskPhase = TaskPhase.CONNECTING
        hideRetry()
        status = SoundCloudDownloadStatus.formatSetProgress(
            titleOf(targets[0].title, targets[0].url), 1, total, "准备重试…", 0, 0, 0,
        )
        updateHandoff()
        notifyChanged()
        SoundCloudDownloader.resetPrompt()
        audioExecutor.execute {
            val dir = DownloadStore.dir(context, DownloadStore.KIND_AUDIO)
            val index = SoundCloudDownloadIndex.get(context)
            val succeeded = ArrayList<Downloaded>()
            val stillFailed = LinkedHashMap<SoundCloudSetClient.Track, String>()
            var stopped = false

            SoundCloudDownloader.BatchSession().use { batchSession ->
                for (i in targets.indices) {
                    if (stopRequested || cancelRequested.get()) {
                        stopped = true
                        break
                    }
                    val item = targets[i]
                    val idx = i + 1
                    val trackTitle = titleOf(item.title, item.url)
                    val trackNo = trackOrderInSet(current, item)
                    val doneBefore = succeeded.size
                    val failedBefore = stillFailed.size
                    post {
                        if (seq != taskSeq || cancelRequested.get()) return@post
                        taskPhase = TaskPhase.CONNECTING
                        audioPercent = ((idx - 1) * 100 / total).coerceIn(0, 99)
                        status = SoundCloudDownloadStatus.formatSetProgress(
                            trackTitle, idx, total, "准备重试…", doneBefore, 0, failedBefore,
                        )
                    }
                    try {
                        val desiredBase = if (trackNo > 0) {
                            String.format(Locale.CHINA, "%02d - %s", trackNo, trackTitle)
                        } else {
                            trackTitle
                        }
                        val safeBase = index.resolveNonCollidingBaseName(
                            dir, desiredBase, item.id, item.url, convert,
                        )
                        val tags = tagsFor(trackTitle, item.artist, null, current, item, trackNo, item.url)
                        val lastPct = AtomicInteger(-1)
                        val lastDone = AtomicLong(0L)
                        val lastTotal = AtomicLong(-1L)
                        val lastSpeed = AtomicLong(0L)
                        val dlRes = SoundCloudDownloader.downloadWithResult(
                            activity, item.url, lucidaFormat, dir, safeBase, tags,
                            object : SoundCloudDownloader.Progress {
                                override fun onStatus(text: String) {
                                    post {
                                        if (seq != taskSeq || cancelRequested.get()) return@post
                                        taskPhase = phaseFromStatusText(text, TaskPhase.CONNECTING)
                                        status = SoundCloudDownloadStatus.formatSetProgress(
                                            trackTitle, idx, total, text, doneBefore, 0, failedBefore,
                                        )
                                    }
                                }

                                override fun onPercent(percent: Int) {
                                    val p = percent.coerceIn(0, 100)
                                    lastPct.set(p)
                                    post {
                                        if (seq != taskSeq || cancelRequested.get()) return@post
                                        taskPhase = TaskPhase.DOWNLOADING_AUDIO
                                        audioPercent = (((idx - 1) * 100 + p) / total).coerceIn(0, 100)
                                        val detail = SoundCloudDownloadStatus.formatTransferDetail(
                                            p, lastDone.get(), lastTotal.get(), lastSpeed.get(),
                                        )
                                        status = SoundCloudDownloadStatus.formatSetProgress(
                                            trackTitle, idx, total, "下载中 $detail",
                                            doneBefore, 0, failedBefore,
                                        )
                                    }
                                }

                                override fun onTransfer(done: Long, totalBytes: Long, bytesPerSec: Long) {
                                    lastDone.set(done)
                                    lastTotal.set(totalBytes)
                                    lastSpeed.set(bytesPerSec)
                                    val p = if (totalBytes > 0L) {
                                        ((done * 100L) / totalBytes).toInt().coerceIn(0, 100)
                                    } else {
                                        lastPct.get()
                                    }
                                    post {
                                        if (seq != taskSeq || cancelRequested.get()) return@post
                                        taskPhase = TaskPhase.DOWNLOADING_AUDIO
                                        if (p >= 0) {
                                            audioPercent = (((idx - 1) * 100 + p) / total).coerceIn(0, 100)
                                        }
                                        val detail = SoundCloudDownloadStatus.formatTransferDetail(
                                            p, done, totalBytes, bytesPerSec,
                                        )
                                        status = SoundCloudDownloadStatus.formatSetProgress(
                                            trackTitle, idx, total, "下载中 $detail",
                                            doneBefore, 0, failedBefore,
                                        )
                                    }
                                }
                            },
                            cancelRequested,
                            batchSession,
                        )
                        val usedDirect = dlRes.directFallback
                        var result = dlRes.file
                        if (convert) {
                            post {
                                if (seq == taskSeq && !cancelRequested.get()) {
                                    taskPhase = TaskPhase.DECODING
                                    status = SoundCloudDownloadStatus.formatSetProgress(
                                        trackTitle, idx, total, "正在解码音频…",
                                        doneBefore, 0, failedBefore,
                                    )
                                }
                            }
                            val wav = File(result.parentFile, stripExt(result.name) + "-32bit.wav")
                            result = PcmWavConverter.toWav32(
                                result, wav,
                                PcmWavConverter.Progress { text ->
                                    post {
                                        if (seq == taskSeq && !cancelRequested.get()) {
                                            taskPhase = phaseFromStatusText(text, TaskPhase.DECODING)
                                            status = SoundCloudDownloadStatus.formatSetProgress(
                                                trackTitle, idx, total, text,
                                                doneBefore, 0, failedBefore,
                                            )
                                        }
                                    }
                                },
                                cancelRequested,
                            )
                            if (!cancelRequested.get()) {
                                post {
                                    if (seq == taskSeq && !cancelRequested.get()) {
                                        taskPhase = TaskPhase.TAGGING_SAVING
                                        status = SoundCloudDownloadStatus.formatSetProgress(
                                            trackTitle, idx, total, "正在写入 WAV 元数据…",
                                            doneBefore, 0, failedBefore,
                                        )
                                    }
                                }
                                AudioTagger.write(result, tags)
                            }
                        }
                        if (cancelRequested.get() || stopRequested) {
                            stopped = true
                            break
                        }
                        index.recordTrack(
                            result, item.id, item.url, current?.url.orEmpty(), lucidaFormat, convert, tags, usedDirect,
                        )
                        succeeded.add(
                            Downloaded(
                                file = result,
                                title = item.title.ifBlank { trackTitle },
                                artist = item.artist,
                                trackNo = trackNo,
                                trackUrl = item.url,
                                trackId = item.id,
                                genre = item.genre.ifBlank { current?.genre.orEmpty() },
                                releaseDate = item.releaseDate.ifBlank { current?.releaseDate.orEmpty() },
                                album = current?.title.orEmpty(),
                                directFallback = usedDirect,
                            ),
                        )
                        DownloadStore.exportAsync(context, DownloadStore.KIND_AUDIO, result)
                    } catch (e: Exception) {
                        if (stopRequested || cancelRequested.get()) {
                            stopped = true
                            break
                        }
                        stillFailed[item] = compactError(e)
                    }
                }
            }
            val wasStopped = stopped
            post {
                if (seq != taskSeq) return@post
                audioDownloading = false
                audioPercent = null
                if (succeeded.isNotEmpty()) {
                    val merged = LinkedHashMap<String, Downloaded>()
                    for (existing in downloaded) {
                        val key = existing.trackUrl.ifBlank { existing.file.absolutePath }
                        merged[key] = existing
                    }
                    for (added in succeeded) {
                        val key = added.trackUrl.ifBlank { added.file.absolutePath }
                        merged[key] = added
                    }
                    downloaded = merged.values.sortedBy { if (it.trackNo > 0) it.trackNo else Int.MAX_VALUE }
                    localAudioCount = downloaded.size
                    cachedTrackUrls = downloaded.map { it.trackUrl }.toSet()
                    directTrackUrls = downloaded.filter { it.directFallback }.map { it.trackUrl }.toSet()
                    directFallbackItems = buildDirectFallbackItems(current, downloaded)
                }
                val succeededTracks = succeeded.map { it.trackUrl }.toSet()
                val mergedFailed = SoundCloudDownloadStatus.mergeFailedRecords(
                    failed.map { SoundCloudDownloadStatus.FailedRecord(it.track, it.reason) },
                    succeededTracks,
                    stillFailed,
                )
                failed = mergedFailed.map { FailedItem(it.track, it.reason) }
                val directCountNow = succeeded.count { it.directFallback }
                hideRetry()
                taskPhase = when {
                    wasStopped -> TaskPhase.CANCELLED
                    failed.isEmpty() && succeeded.isNotEmpty() && directCountNow == 0 -> TaskPhase.COMPLETED
                    succeeded.isNotEmpty() -> TaskPhase.PARTIAL
                    else -> TaskPhase.FAILED
                }
                status = when {
                    wasStopped -> context.getString(R.string.sc_status_stopped)
                    total == 1 && succeeded.size == 1 -> {
                        val base = context.getString(
                            if (convert) R.string.sc_status_convert_ok else R.string.sc_status_audio_ok,
                            succeeded[0].file.name,
                        )
                        if (succeeded[0].directFallback) "$base（仍为声云直连低码率）" else base
                    }
                    total == 1 && stillFailed.isNotEmpty() -> context.getString(
                        R.string.sc_audio_failed,
                        stillFailed.values.first(),
                    )
                    failed.isEmpty() && directCountNow > 0 ->
                        "重下完成 ${succeeded.size} 首，其中 $directCountNow 首仍为声云直连（非所选音质）"
                    failed.isEmpty() -> "重试全部成功（共 ${succeeded.size} 首）"
                    else -> "重试完成：成功 ${succeeded.size} 首，仍有 ${failed.size} 首失败"
                }
                if (!wasStopped && succeeded.isEmpty() && targets.size == 1) {
                    showRetry { retryFailedTrack(targets[0]) }
                } else if (!wasStopped && failed.isNotEmpty()) {
                    showRetry { retryAllFailedTracks() }
                }
                wantAudio = hasAudio
                updateHandoff()
            }
        }
    }

    private fun trackOrderInSet(set: SoundCloudSetClient.Set?, target: SoundCloudSetClient.Track): Int {
        if (set == null) return 0
        var order = 0
        for (item in set.tracks) {
            if (item.previewOnly) continue
            order++
            if (item === target || item.url == target.url) return order
        }
        val idx = set.tracks.indexOf(target)
        return if (idx >= 0) idx + 1 else 0
    }

    /** 后台精准扫描本地已下载音频与封面（仅按曲目 ID/URL 与封面基名匹配，绝不靠文件名猜测）。 */
    private fun refreshLocalCacheAsync() {
        val currentTrack = track
        val currentSet = playlist
        val pageUrl = currentUrl()
        if (currentTrack == null && currentSet == null) return
        val convert = convertToWav
        val lucidaFormat = if (convert) "m4a-aac-320" else format
        val scanSeq = ++cacheScanSeq
        resolveExecutor.submit {
            val index = SoundCloudDownloadIndex.get(context)
            val audioDir = DownloadStore.dir(context, DownloadStore.KIND_AUDIO)
            val coverDir = DownloadStore.dir(context, DownloadStore.KIND_COVER)
            val artworkUrl = currentTrack?.coverUrl ?: currentSet?.artworkUrl.orEmpty()
            val coverHit = index.findCover(pageUrl, artworkUrl, coverDir)
            var coverW = coverHit?.width ?: 0
            var coverH = coverHit?.height ?: 0
            if (coverHit != null && (coverW <= 0 || coverH <= 0)) {
                val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeFile(coverHit.file().absolutePath, opts)
                coverW = opts.outWidth.coerceAtLeast(0)
                coverH = opts.outHeight.coerceAtLeast(0)
            }
            val matchedAudio = ArrayList<Downloaded>()
            if (currentSet != null) {
                var pos = 0
                for (item in currentSet.tracks) {
                    if (item.previewOnly) continue
                    pos++
                    val hit = index.findTrack(item.id, item.url, lucidaFormat, convert, audioDir)
                    if (hit != null && hit.file().isFile) {
                        matchedAudio.add(
                            Downloaded(
                                file = hit.file(),
                                title = item.title.ifBlank { titleOf(item.title, item.url) },
                                artist = item.artist,
                                trackNo = pos,
                                trackUrl = item.url,
                                trackId = item.id,
                                genre = item.genre.ifBlank { currentSet.genre },
                                releaseDate = item.releaseDate.ifBlank { currentSet.releaseDate },
                                album = currentSet.title,
                                directFallback = hit.directFallback,
                            ),
                        )
                    }
                }
            } else if (currentTrack != null) {
                val resolvedUrl = currentTrack.url.ifBlank { pageUrl }
                val hit = index.findTrack(currentTrack.id, resolvedUrl, lucidaFormat, convert, audioDir)
                if (hit != null && hit.file().isFile) {
                    matchedAudio.add(
                        Downloaded(
                            file = hit.file(),
                            title = titleOf(currentTrack.title, resolvedUrl),
                            artist = currentTrack.artist,
                            trackNo = 1,
                            trackUrl = resolvedUrl,
                            trackId = currentTrack.id,
                            genre = currentTrack.genre,
                            releaseDate = currentTrack.releaseDate,
                            directFallback = hit.directFallback,
                        ),
                    )
                }
            }
            val directItems = buildDirectFallbackItems(currentSet, matchedAudio)
            post {
                if (scanSeq != cacheScanSeq || busy) return@post
                if (currentTrack !== track || currentSet !== playlist) return@post
                downloaded = matchedAudio
                localAudioCount = matchedAudio.size
                cachedTrackUrls = matchedAudio.map { it.trackUrl }.toSet()
                directTrackUrls = matchedAudio.filter { it.directFallback }.map { it.trackUrl }.toSet()
                directFallbackItems = directItems
                if (hasAudio && !userUncheckedAudio) {
                    wantAudio = true
                }
                if (coverHit != null && coverHit.file().isFile) {
                    coverFile = coverHit.file()
                    coverFileName = coverHit.file().name
                    if (coverW > 0 && coverH > 0) {
                        coverWidth = coverW
                        coverHeight = coverH
                    }
                    if (coverHit.variant.isNotEmpty()) {
                        coverVariant = coverHit.variant
                    }
                    localCoverCached = true
                    wantCover = true
                } else {
                    localCoverCached = false
                }
                updateHandoff()
            }
        }
    }

    /** 传入专辑上传；音频、封面、资料来源及专辑名/发行日期/介绍均严格按勾选控制。 */
    fun transferToAlbum(): Boolean {
        val wantA = wantAudio && hasAudio
        val wantC = wantCover && hasCover
        val wantS = wantSource && hasSource
        val wantTitle = wantAlbumTitle && hasAlbumTitle
        val wantDate = wantReleaseDate && hasReleaseDate
        val wantDesc = wantDescription && hasDescription
        if (!wantA && !wantC && !wantS && !wantTitle && !wantDate && !wantDesc) {
            setStatus(context.getString(R.string.sc_handoff_none))
            return false
        }
        val tracks = if (wantA) {
            handoffTracksSnapshot().map {
                TransferStash.Track(
                    it.file, it.title, it.artist, it.album, it.genre,
                    it.releaseDate, it.trackNo, it.trackUrl, it.trackId,
                )
            }
        } else {
            emptyList()
        }
        val currentSet = playlist
        val currentTrack = track
        val albumArtist = currentSet?.artist ?: currentTrack?.artist.orEmpty()
        val genre = currentSet?.genre ?: currentTrack?.genre.orEmpty()
        TransferStash.put(
            tracks,
            if (wantC) coverFile else null,
            if (wantS) currentUrl() else "",
            if (wantTitle) handoffAlbumTitle else "",
            albumArtist,
            if (wantDate) handoffReleaseDate else "",
            genre,
            if (wantDesc) handoffDescription else "",
        )
        return true
    }

    /** 用户点按「停止」：立刻取消当前解析/封面/音频任务，复位卡死状态。 */
    fun requestStop() {
        stopRequested = true
        cancelRequested.set(true)
        if (resolving) {
            resolveSeq++
            resolveFuture?.cancel(true)
            resolveFuture = null
            resolvePhase = ResolvePhase.CANCELLED
        }
        if (coverDownloading) {
            coverSeq++
            coverFuture?.cancel(true)
            coverFuture = null
            coverDownloading = false
        }
        taskPhase = TaskPhase.CANCELLED
        hideRetry()
        status = if (audioDownloading) {
            context.getString(R.string.sc_status_stopping)
        } else {
            context.getString(R.string.sc_status_stopped)
        }
        updateHandoff()
        notifyChanged()
    }

    /** 页面销毁时释放通道（切换目的地不销毁，下载任务继续）。 */
    fun cancel() {
        resolveSeq++
        coverSeq++
        taskSeq++
        resolveFuture?.cancel(true)
        coverFuture?.cancel(true)
        cancelRequested.set(true)
        stopRequested = true
        listener = null
        try {
            LucidaBrowser.closeAll()
        } catch (ignored: Exception) {
        }
        resolveExecutor.shutdownNow()
        coverExecutor.shutdownNow()
        audioExecutor.shutdownNow()
    }

    // ------------------------------------------------------------------
    // 内部工具
    // ------------------------------------------------------------------

    private fun post(block: () -> Unit) {
        main.post {
            block()
            notifyChanged()
        }
    }

    private fun notifyChanged() {
        listener?.invoke()
    }

    private fun setStatus(text: String) {
        status = text
        notifyChanged()
    }

    private fun showRetry(action: () -> Unit) {
        retryAction = action
        updateHandoff()
    }

    private fun hideRetry() {
        retryAction = null
    }

    fun runRetry() {
        val action = retryAction ?: return
        hideRetry()
        action()
    }

    /** 勾选项与已下载文件/已解析元数据联动：内容不存在时取消勾选。 */
    private fun updateHandoff() {
        if (!hasAudio) wantAudio = false
        if (!hasCover) wantCover = false
        if (!hasSource) wantSource = false
        if (!hasAlbumTitle) wantAlbumTitle = false
        if (!hasReleaseDate) wantReleaseDate = false
        if (!hasDescription) wantDescription = false
    }

    /** 换链接后清掉上一批下载结果，避免把旧文件传给新专辑。 */
    private fun resetDownloadsIfUrlChanged(url: String) {
        if (url == resolvedUrl) return
        resolvedUrl = url
        downloaded = emptyList()
        localAudioCount = 0
        cachedTrackUrls = emptySet()
        directTrackUrls = emptySet()
        directFallbackItems = emptyList()
        selectedTrackUrls = emptySet()
        trackListExpanded = false
        userUncheckedAudio = false
        localCoverCached = false
        coverFile = null
        coverWidth = 0
        coverHeight = 0
        coverVariant = ""
        coverFileName = ""
        coverFailed = false
        previewWidth = 0
        previewHeight = 0
        previewFailed = false
        previewReportedUrl = ""
        coverInfo = ""
        failed = emptyList()
        userUncheckedAudio = false
        wantAudio = false
        wantCover = false
        wantAlbumTitle = false
        wantReleaseDate = false
        wantDescription = false
        updateHandoff()
    }

    /** 根据真实下载/解码/转码/写标签回调文案推导阶段，不虚构任何步骤。 */
    private fun phaseFromStatusText(text: String, fallback: TaskPhase): TaskPhase {
        val key = SoundCloudDownloadStatus.inferPhaseKey(text, "")
        return phaseFromKey(key, fallback)
    }

    companion object {
        @JvmStatic
        fun phaseFromKey(key: String, fallback: TaskPhase): TaskPhase = when (key) {
            "IDLE" -> TaskPhase.IDLE
            "CONNECTING" -> TaskPhase.CONNECTING
            "PARSING" -> TaskPhase.PARSING
            "RESOLVING" -> TaskPhase.RESOLVING
            "READY" -> TaskPhase.READY
            "DOWNLOADING_COVER" -> TaskPhase.DOWNLOADING_COVER
            "VERIFYING_CF" -> TaskPhase.VERIFYING_CF
            "DOWNLOADING_AUDIO" -> TaskPhase.DOWNLOADING_AUDIO
            "DECODING" -> TaskPhase.DECODING
            "TRANSCODING" -> TaskPhase.TRANSCODING
            "TAGGING_SAVING" -> TaskPhase.TAGGING_SAVING
            "COMPLETED" -> TaskPhase.COMPLETED
            "PARTIAL" -> TaskPhase.PARTIAL
            "FAILED" -> TaskPhase.FAILED
            "CANCELLED" -> TaskPhase.CANCELLED
            else -> fallback
        }
    }

    private fun compactError(e: Exception): String {
        val msg = messageOf(e).replace('\n', ' ').trim()
        return if (msg.length > 72) msg.substring(0, 71) + "…" else msg
    }

    private fun messageOf(e: Exception): String {
        val message = e.message
        return if (message.isNullOrEmpty()) e.javaClass.simpleName else message
    }

    /** 组装落盘后要写入的标签：含 SoundCloud 曲目 ID / 规范 URL / 专辑 URL / 发行日期溯源字段。 */
    private fun tagsFor(
        title: String,
        artist: String,
        track: SoundCloudApiClient.Track?,
        set: SoundCloudSetClient.Set?,
        setTrack: SoundCloudSetClient.Track?,
        trackNo: Int,
        sourceUrl: String,
    ): AudioTagger.Tags {
        val tags = AudioTagger.Tags()
        tags.title = title
        val preferredArtist = setTrack?.mainArtist?.ifBlank { "" }
            ?: track?.mainArtist?.ifBlank { "" }
            ?: ""
        tags.artist = preferredArtist.ifBlank { artist }
        tags.sourceUrl = sourceUrl
        if (set != null) {
            tags.album = set.title
            tags.albumArtist = set.artist
            tags.coverUrl = setTrack?.artworkUrl?.ifBlank { set.artworkUrl } ?: set.artworkUrl
            tags.trackNo = trackNo
            tags.setUrl = set.url
            val genre = setTrack?.genre?.ifBlank { set.genre } ?: set.genre
            val release = setTrack?.releaseDate?.ifBlank { set.releaseDate } ?: set.releaseDate
            tags.genre = genre
            tags.releaseDate = release
            tags.year = yearOf(release)
            if (setTrack != null && setTrack.id > 0L) {
                tags.trackId = setTrack.id.toString()
            }
            tags.durationMs = setTrack?.durationMs ?: 0L
        } else if (track != null) {
            tags.genre = track.genre
            tags.releaseDate = track.releaseDate
            tags.year = yearOf(track.releaseDate)
            tags.coverUrl = track.coverUrl
            if (track.id > 0L) {
                tags.trackId = track.id.toString()
            }
            tags.durationMs = track.durationMs
        }
        return tags
    }

    private fun yearOf(date: String?): String {
        return if (!date.isNullOrEmpty() && date.length >= 4 && date[0].isDigit()) {
            date.substring(0, 4)
        } else {
            ""
        }
    }

    /** 下载文件名用的标题；解析失败时退到链接末尾的 slug。 */
    private fun titleOf(title: String?, url: String): String {
        if (!title.isNullOrEmpty()) return title.trim()
        var path = url.trim()
        val cut = path.indexOf('?')
        if (cut >= 0) path = path.substring(0, cut)
        while (path.endsWith("/")) path = path.substring(0, path.length - 1)
        val slash = path.lastIndexOf('/')
        if (slash < 0) return "soundcloud-audio"
        val slug = path.substring(slash + 1).replace('-', ' ').replace('_', ' ').trim()
        return slug.ifEmpty { "soundcloud-audio" }
    }

    private fun stripExt(name: String): String {
        val dot = name.lastIndexOf('.')
        return if (dot > 0) name.substring(0, dot) else name
    }

    // ------------------------------------------------------------------
    // 跨 UI 切换草稿快照与安全恢复（F-06）
    // ------------------------------------------------------------------

    fun hasActiveDownload(): Boolean = busy

    fun hasUnsavedDraft(): Boolean = captureDraft().hasContent()

    fun captureDraft(): UiSwitchDraftStore.SoundCloudFormDraft {
        val d = UiSwitchDraftStore.SoundCloudFormDraft()
        d.query = query.trim()
        d.resolvedUrl = resolvedUrl
        d.format = format.ifBlank { LucidaClient.FORMATS[0] }
        d.convertToWav = convertToWav
        d.trackListExpanded = trackListExpanded
        d.userUncheckedAudio = userUncheckedAudio
        d.wantAudio = wantAudio
        d.wantCover = wantCover
        d.wantSource = wantSource
        d.wantAlbumTitle = wantAlbumTitle
        d.wantReleaseDate = wantReleaseDate
        d.wantDescription = wantDescription
        d.selectedTrackUrls.addAll(selectedTrackUrls)
        d.track = track
        d.playlist = playlist
        d.coverFilePath = coverFile?.absolutePath.orEmpty()
        d.coverWidth = coverWidth
        d.coverHeight = coverHeight
        d.coverVariant = coverVariant
        d.coverFileName = coverFileName
        for (dt in downloaded) {
            val dd = UiSwitchDraftStore.DownloadedDraft()
            dd.filePath = dt.file.absolutePath
            dd.title = dt.title
            dd.artist = dt.artist
            dd.trackNo = dt.trackNo
            dd.trackUrl = dt.trackUrl
            dd.trackId = dt.trackId
            dd.genre = dt.genre
            dd.releaseDate = dt.releaseDate
            dd.album = dt.album
            dd.directFallback = dt.directFallback
            d.downloaded.add(dd)
        }
        return d
    }

    fun restoreDraft(
        d: UiSwitchDraftStore.SoundCloudFormDraft?,
        stats: UiSwitchDraftStore.RestoreStats,
    ): Boolean {
        if (d == null || !d.hasContent()) return false
        queryState.value = d.query
        resolvedUrl = d.resolvedUrl
        format = d.format.ifBlank { LucidaClient.FORMATS[0] }
        convertToWav = d.convertToWav
        track = d.track
        playlist = d.playlist
        resolvePhase = if (track != null || playlist != null) ResolvePhase.RESOLVED else ResolvePhase.IDLE
        taskPhase = if (track != null || playlist != null) TaskPhase.READY else TaskPhase.IDLE
        resolveError = ""
        selectedTrackUrls = LinkedHashSet(d.selectedTrackUrls)
        trackListExpanded = d.trackListExpanded
        userUncheckedAudio = d.userUncheckedAudio

        val restoredDl = ArrayList<Downloaded>(d.downloaded.size)
        for (dd in d.downloaded) {
            val f = dd.filePath.takeIf { it.isNotEmpty() }?.let { File(it) }
            if (f != null && f.isFile) {
                restoredDl.add(
                    Downloaded(
                        file = f,
                        title = dd.title,
                        artist = dd.artist,
                        trackNo = dd.trackNo,
                        trackUrl = dd.trackUrl,
                        trackId = dd.trackId,
                        genre = dd.genre,
                        releaseDate = dd.releaseDate,
                        album = dd.album,
                        directFallback = dd.directFallback,
                    ),
                )
            } else if (dd.filePath.isNotEmpty()) {
                stats.missingSoundCloudFiles++
            }
        }
        downloaded = restoredDl
        localAudioCount = restoredDl.size
        cachedTrackUrls = restoredDl.map { it.trackUrl }.filter { it.isNotEmpty() }.toSet()
        directTrackUrls = restoredDl.filter { it.directFallback }.map { it.trackUrl }.filter { it.isNotEmpty() }.toSet()
        directFallbackItems = buildDirectFallbackItems(playlist, restoredDl)

        val cf = d.coverFilePath.takeIf { it.isNotEmpty() }?.let { File(it) }
        if (cf != null && cf.isFile) {
            coverFile = cf
            coverWidth = d.coverWidth
            coverHeight = d.coverHeight
            coverVariant = d.coverVariant
            coverFileName = d.coverFileName.ifEmpty { cf.name }
            localCoverCached = true
        } else {
            if (d.coverFilePath.isNotEmpty()) {
                stats.missingSoundCloudFiles++
            }
            coverFile = null
            coverWidth = 0
            coverHeight = 0
            coverVariant = ""
            coverFileName = ""
            localCoverCached = false
        }

        wantAudio = d.wantAudio
        wantCover = d.wantCover
        wantSource = d.wantSource
        wantAlbumTitle = d.wantAlbumTitle
        wantReleaseDate = d.wantReleaseDate
        wantDescription = d.wantDescription

        updateHandoff()
        notifyChanged()
        if ((playlist != null || track != null) && !busy) {
            refreshLocalCacheAsync()
        }
        stats.soundCloudRestored = true
        return true
    }

    fun discardLocalDraft() {
        requestStop()
        queryState.value = ""
        resolvedUrl = ""
        track = null
        playlist = null
        resolvePhase = ResolvePhase.IDLE
        taskPhase = TaskPhase.IDLE
        resolveError = ""
        downloaded = emptyList()
        selectedTrackUrls = emptySet()
        cachedTrackUrls = emptySet()
        directTrackUrls = emptySet()
        directFallbackItems = emptyList()
        failed = emptyList()
        coverFile = null
        coverWidth = 0
        coverHeight = 0
        coverVariant = ""
        coverFileName = ""
        localAudioCount = 0
        localCoverCached = false
        trackListExpanded = false
        userUncheckedAudio = false
        wantAudio = false
        wantCover = false
        wantSource = false
        wantAlbumTitle = false
        wantReleaseDate = false
        wantDescription = false
        updateHandoff()
        notifyChanged()
    }
}
