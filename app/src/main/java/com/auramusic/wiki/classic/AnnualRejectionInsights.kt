package com.auramusic.wiki.classic

import android.content.Context
import java.time.Instant
import java.time.ZoneId
import java.util.Locale

/**
 * 年度审核未采纳原因复盘引擎（纯逻辑 + 本地只读归档接入，不发网络写请求）。
 *
 * 数据边界与口径纪律：
 * 1. 贡献流（`NetEaseWikiClient`）仅返回审核状态，不含具体未采纳理由；
 * 2. 具体未采纳理由仅来自本地 [RejectArchive]（解析自「曲库小学妹」历史私信，上限 2000 条，
 *    无 `contributionId` 映射，时间戳为私信通知时间而非贡献提交时间）；
 * 3. 因此严格区分 `contributionRejectedCount`（贡献流年度未通过数）与
 *    `archivedNoticeCount`（本年归档私信通知数），绝不将有限私信归档冒充全年提交全量；
 * 4. 分享图仅输出聚合分类、脱敏原因标签与频次，绝不泄露私信原文（`raw`）或个人敏感信息。
 */
object AnnualRejectionInsights {

    const val ARCHIVE_CAP = 2000

    /** 7 大标准化未采纳原因分类（保留原始 reason 供 App 内明细复盘）。 */
    enum class ReasonCategory(
        val wireId: String,
        val label: String,
        val shortLabel: String,
        val suggestion: String,
    ) {
        METADATA_INFO(
            wireId = "metadata_info",
            label = "曲目与专辑信息不符",
            shortLabel = "曲目/元数据",
            suggestion = "提交前可核对官方发行页的曲目顺序、发行日期、语种与版本标注。",
        ),
        COVER_IMAGE(
            wireId = "cover_image",
            label = "封面规格或画质问题",
            shortLabel = "封面规范",
            suggestion = "优先使用高分辨率、无水印且与该发行版本一致的官方正方形封面。",
        ),
        LYRIC_TRANSLATION(
            wireId = "lyric_translation",
            label = "歌词与翻译规范问题",
            shortLabel = "歌词/翻译",
            suggestion = "检查时间轴对齐、分段空行与译文准确性，避免机翻直出或遗漏署名。",
        ),
        DUPLICATE_EXISTING(
            wireId = "duplicate_existing",
            label = "已有收录或同类提交",
            shortLabel = "重复/已有收录",
            suggestion = "补充或纠错前可先检索曲库现有条目与历史版本，减少重复提交。",
        ),
        PROOF_SOURCE(
            wireId = "proof_source",
            label = "来源依据或证明不足",
            shortLabel = "证明/来源",
            suggestion = "涉及冷门发行或信息更正时，附带官方发行链接或权威资料来源更有帮助。",
        ),
        ARTIST_CREDIT(
            wireId = "artist_credit",
            label = "艺人署名与关联偏差",
            shortLabel = "艺人关联",
            suggestion = "区分主艺人、合作艺人、混音与作词作曲角色，核对同名艺人主页。",
        ),
        OTHER_UNCLASSIFIED(
            wireId = "other_unclassified",
            label = "其他说明（未细分）",
            shortLabel = "其他说明",
            suggestion = "可回看对应审核通知原文，按具体条目要求针对性调整后再提交。",
        ),
    }

    /** 纯 JVM 可测试的未采纳条目输入模型（剥离 Android Context 依赖）。 */
    data class RawRejectRecord(
        val reason: String,
        val timeMillis: Long,
        val rejectArchiveCategory: Int = RejectArchive.CAT_OTHER,
    )

    /** 单个标准化分类的聚合统计。 */
    data class CategoryStat(
        val category: ReasonCategory,
        val count: Int,
        /** 占全部已归档通知样本的比例（分母 = archivedNoticeCount）。 */
        val sharePercent: Float,
        /** 脱敏后的高频原始原因标签（不含私信原文，不含个人昵称/UID）。 */
        val topRawReasons: List<ReasonCount>,
        /** 占明确原因样本的比例（分母 = explicitCount；非明确类别为 0f）。 */
        val shareOfExplicitPercent: Float = 0f,
    )

    data class ReasonCount(
        val reasonLabel: String,
        val count: Int,
    )

    /** 年度未采纳原因复盘快照（严格区分三类语义：明确可行动原因 / 其他说明未细分 / 未识别通知）。 */
    data class InsightsSummary(
        val year: Int,
        val zoneId: String,
        val coverageState: AnnualReportLifecycle.CoverageState,
        val contributionRejectedCount: Int,
        val archivedNoticeCount: Int,
        val totalArchivePoolSize: Int,
        val categories: List<CategoryStat>,
        val topRawReasons: List<ReasonCount>,
        val topSuggestion: String,
        val coverageNotice: String,
        /** 仅包含明确且可行动的原因类别（不含「其他说明」与「未识别通知」），用于主排行。 */
        val explicitCategories: List<CategoryStat> = categories.filter { it.category != ReasonCategory.OTHER_UNCLASSIFIED },
        /** 明确原因通知总数（主排行百分比分母）。 */
        val explicitCount: Int = explicitCategories.sumOf { it.count },
        /** 通知仅提供通用说明、无法细分具体原因的数量（独立展示，不参与 Top 排名）。 */
        val unspecifiedCount: Int = categories.firstOrNull { it.category == ReasonCategory.OTHER_UNCLASSIFIED }?.count ?: 0,
        /** 解析失败或原因为空的未识别通知数量（独立展示，不静默丢弃，不混入百分比分母）。 */
        val unrecognizedCount: Int = 0,
    ) {
        val hasRenderableData: Boolean
            get() = archivedNoticeCount > 0 && (explicitCategories.isNotEmpty() || unspecifiedCount > 0 || unrecognizedCount > 0)

        /** 是否具备足够明确原因样本（>= 3 条）以生成独立统计分享卡。 */
        val canGenerateStandaloneShare: Boolean
            get() = explicitCount >= 3 && explicitCategories.isNotEmpty()

        /** 9:16 分享卡投影：最多展示 TOP 8 分类/原因。 */
        fun forStoryShare(limit: Int = 8): List<ReasonCount> =
            topRawReasons.take(limit.coerceIn(1, 10))

        /** 1:1 分享卡投影：最多展示 TOP 3 分类/原因，保证版面清爽不挤占。 */
        fun forSquareShare(limit: Int = 3): List<ReasonCount> =
            topRawReasons.take(limit.coerceIn(1, 5))
    }

    /**
     * 将单条原始原因归入 7 大标准分类，同时绝不丢弃原始文案。
     */
    fun classifyReason(rawReason: String, rejectArchiveCategory: Int = RejectArchive.CAT_OTHER): ReasonCategory {
        val norm = rawReason.trim().lowercase(Locale.ROOT)
        if (norm.isEmpty()) return ReasonCategory.OTHER_UNCLASSIFIED

        // 1. 封面类
        if (containsAny(norm, "封面", "图片", "水印", "模糊", "清晰度", "尺寸", "裁剪", "白边", "画质", "cover")) {
            return ReasonCategory.COVER_IMAGE
        }
        // 2. 歌词/翻译类
        if (rejectArchiveCategory == RejectArchive.CAT_LYRIC ||
            rejectArchiveCategory == RejectArchive.CAT_TRANSLATION ||
            rejectArchiveCategory == RejectArchive.CAT_FIX_LYRIC ||
            rejectArchiveCategory == RejectArchive.CAT_FIX_TRANSLATION ||
            containsAny(norm, "歌词", "翻译", "译文", "时间轴", "逐字", "错别字", "空行", "lyric", "lrc")
        ) {
            return ReasonCategory.LYRIC_TRANSLATION
        }
        // 3. 重复/已有收录/落选类
        if (containsAny(norm, "重复", "已存在", "已有", "已收录", "没有被选用", "未被选用", "更优", "相同", "已提交", "无需")) {
            return ReasonCategory.DUPLICATE_EXISTING
        }
        // 4. 证明/来源依据类
        if (containsAny(norm, "证明", "凭证", "依据", "来源", "核实", "无法确认", "无法查证", "官网", "截图", "参考链接", "资料不足")) {
            return ReasonCategory.PROOF_SOURCE
        }
        // 5. 艺人署名/关联类
        if (rejectArchiveCategory == RejectArchive.CAT_FIX_ARTIST ||
            containsAny(norm, "艺人", "歌手", "音乐人", "同名", "署名", "作词", "作曲", "编曲", "混音", "feat", "artist")
        ) {
            return ReasonCategory.ARTIST_CREDIT
        }
        // 6. 曲目/专辑元数据类
        if (containsAny(
                norm,
                "曲目", "歌名", "歌曲名", "歌曲列表", "专辑名", "发行时间", "发行日期", "唱片公司",
                "语种", "流派", "版本", "信息不符", "信息有误", "信息不全", "缺少", "格式", "标题", "简介",
            )
        ) {
            return ReasonCategory.METADATA_INFO
        }
        return ReasonCategory.OTHER_UNCLASSIFIED
    }

    /** 清洗用于展示和分享的简短原因标签（去首尾标点、截断过长文本、剔除潜在 @ 提及）。 */
    fun sanitizeReasonLabel(rawReason: String): String {
        val cleaned = rawReason
            .replace(Regex("""@[\S]+"""), "")
            .replace(Regex("""\s+"""), " ")
            .trim(' ', '，', ',', '。', '.', '；', ';', '：', ':')
        if (cleaned.isEmpty()) return "其他审核说明"
        return if (cleaned.length > 26) cleaned.substring(0, 25) + "…" else cleaned
    }

    /**
     * 纯 JVM 聚合入口：严格按 `[year-01-01, (year+1)-01-01)` 与固定 [zoneId] 过滤归档通知。
     */
    fun analyze(
        year: Int,
        records: List<RawRejectRecord>,
        contributionRejectedCount: Int,
        zoneId: ZoneId = AnnualReportLifecycle.DEFAULT_REPORT_ZONE_ID,
        archiveSynced: Boolean = true,
        fullBackfillDone: Boolean = true,
    ): InsightsSummary {
        val range = AnnualReportLifecycle.yearRange(year, zoneId)
        val inYear = records.filter { rec ->
            rec.timeMillis > 0L && range.contains(rec.timeMillis)
        }
        val hitCap = records.size >= ARCHIVE_CAP

        if (inYear.isEmpty()) {
            val state = when {
                contributionRejectedCount <= 0 -> AnnualReportLifecycle.CoverageState.EMPTY
                !archiveSynced -> AnnualReportLifecycle.CoverageState.UNAVAILABLE
                else -> AnnualReportLifecycle.CoverageState.PARTIAL
            }
            val notice = when (state) {
                AnnualReportLifecycle.CoverageState.EMPTY ->
                    "${year} 年暂无未采纳记录，继续保持高质量共建。"
                AnnualReportLifecycle.CoverageState.UNAVAILABLE ->
                    "本机尚未同步「曲库小学妹」未通过原因归档，无法生成原因分布（贡献流记录 ${contributionRejectedCount} 条未通过）。"
                else ->
                    "贡献流统计到 ${contributionRejectedCount} 条未通过，但本机归档中暂无 ${year} 年私信通知（可能早于归档窗口或尚未回填）。"
            }
            return InsightsSummary(
                year = year,
                zoneId = zoneId.id,
                coverageState = state,
                contributionRejectedCount = contributionRejectedCount.coerceAtLeast(0),
                archivedNoticeCount = 0,
                totalArchivePoolSize = records.size,
                categories = emptyList(),
                topRawReasons = emptyList(),
                topSuggestion = "",
                coverageNotice = notice,
            )
        }

        val catBuckets = LinkedHashMap<ReasonCategory, MutableMap<String, Int>>()
        val globalRawCounts = LinkedHashMap<String, Int>()
        var unrecognizedCount = 0
        for (rec in inYear) {
            val trimmedRaw = rec.reason.trim()
            if (trimmedRaw.isEmpty() || trimmedRaw == "未知" || trimmedRaw == "无") {
                unrecognizedCount++
                continue
            }
            val cat = classifyReason(trimmedRaw, rec.rejectArchiveCategory)
            val label = sanitizeReasonLabel(trimmedRaw)
            val bucket = catBuckets.getOrPut(cat) { LinkedHashMap() }
            bucket[label] = (bucket[label] ?: 0) + 1
            globalRawCounts[label] = (globalRawCounts[label] ?: 0) + 1
        }

        val total = inYear.size
        val explicitTotal = catBuckets.entries
            .filter { it.key != ReasonCategory.OTHER_UNCLASSIFIED }
            .sumOf { it.value.values.sum() }
        val unspecifiedCount = catBuckets[ReasonCategory.OTHER_UNCLASSIFIED]?.values?.sum() ?: 0

        val categories = catBuckets.entries
            .map { (cat, reasonMap) ->
                val count = reasonMap.values.sum()
                val topReasons = reasonMap.entries
                    .sortedWith(compareByDescending<Map.Entry<String, Int>> { it.value }.thenBy { it.key })
                    .take(3)
                    .map { ReasonCount(it.key, it.value) }
                val explicitShare = if (cat != ReasonCategory.OTHER_UNCLASSIFIED && explicitTotal > 0) {
                    count * 100f / explicitTotal.toFloat()
                } else {
                    0f
                }
                CategoryStat(
                    category = cat,
                    count = count,
                    sharePercent = count * 100f / total.toFloat(),
                    topRawReasons = topReasons,
                    shareOfExplicitPercent = explicitShare,
                )
            }
            .sortedWith(compareByDescending<CategoryStat> { it.count }.thenBy { it.category.ordinal })

        val explicitCategories = categories.filter { it.category != ReasonCategory.OTHER_UNCLASSIFIED }

        val topRawReasons = globalRawCounts.entries
            .sortedWith(compareByDescending<Map.Entry<String, Int>> { it.value }.thenBy { it.key })
            .take(10)
            .map { ReasonCount(it.key, it.value) }

        val isPartial = hitCap || !fullBackfillDone || (contributionRejectedCount > total)
        val coverageState = if (isPartial) {
            AnnualReportLifecycle.CoverageState.PARTIAL
        } else {
            AnnualReportLifecycle.CoverageState.AVAILABLE
        }
        val coverageNotice = if (isPartial) {
            "统计基于本机已同步的 ${total} 条「曲库小学妹」年度私信归档（非全年提交全量；按通知时间归属 ${year} 年）。"
        } else {
            "统计基于本机 ${total} 条「曲库小学妹」年度私信归档（按通知时间归属 ${year} 年）。"
        }
        val topSuggestion = explicitCategories.firstOrNull()?.category?.suggestion
            ?: categories.firstOrNull()?.category?.suggestion.orEmpty()

        return InsightsSummary(
            year = year,
            zoneId = zoneId.id,
            coverageState = coverageState,
            contributionRejectedCount = contributionRejectedCount.coerceAtLeast(0),
            archivedNoticeCount = total,
            totalArchivePoolSize = records.size,
            categories = categories,
            topRawReasons = topRawReasons,
            topSuggestion = topSuggestion,
            coverageNotice = coverageNotice,
            explicitCategories = explicitCategories,
            explicitCount = explicitTotal,
            unspecifiedCount = unspecifiedCount,
            unrecognizedCount = unrecognizedCount,
        )
    }

    /** 从本机 [RejectArchive] 只读读取并生成年度未采纳原因复盘（不触发网络请求）。 */
    fun loadFromLocalArchive(
        context: Context,
        year: Int,
        contributionRejectedCount: Int,
        zoneId: ZoneId = AnnualReportLifecycle.DEFAULT_REPORT_ZONE_ID,
    ): InsightsSummary {
        val prefs = WikiPrefs.get(context)
        val syncAt = prefs.getLong("reject_archive_sync_at_v1", 0L)
        val fullDone = prefs.getBoolean("reject_archive_full_done_v1", false)
        val entries = RejectArchive.entries(context)
        val rawRecords = entries.map { e ->
            RawRejectRecord(
                reason = e.reason.orEmpty(),
                timeMillis = e.time,
                rejectArchiveCategory = e.category,
            )
        }
        return analyze(
            year = year,
            records = rawRecords,
            contributionRejectedCount = contributionRejectedCount,
            zoneId = zoneId,
            archiveSynced = syncAt > 0L || entries.isNotEmpty(),
            fullBackfillDone = fullDone,
        )
    }

    private fun containsAny(text: String, vararg keywords: String): Boolean {
        for (kw in keywords) {
            if (text.contains(kw)) return true
        }
        return false
    }
}
