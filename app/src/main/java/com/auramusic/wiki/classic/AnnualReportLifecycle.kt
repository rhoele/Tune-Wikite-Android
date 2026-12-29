package com.auramusic.wiki.classic

import android.content.Context
import java.io.File
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.Month
import java.time.ZoneId

/**
 * 年度共建报告生命周期、统计时间口径、活动引导策略与历史年度索引（Stage E / F / G）。
 *
 * 设计纪律：
 * - 所有时间边界严格采用左闭右开 `[year-01-01 00:00:00, (year+1)-01-01 00:00:00)`；
 * - 默认业务统计时区固定为 [DEFAULT_REPORT_ZONE_ID] (`Asia/Shanghai`)，报告生成后写入快照锁定，
 *   不随设备跨时区自动重算历史年度数据；
 * - 所有日期判断均支持注入 [Clock]，严禁散落调用 `LocalDate.now()` 或硬编码 2026。
 */
object AnnualReportLifecycle {

    /** 网易云曲库默认统计时区（与服务端日常业务口径一致）。 */
    val DEFAULT_REPORT_ZONE_ID: ZoneId = ZoneId.of("Asia/Shanghai")

    /** 年度结束后默认数据整理观察期（产品策略，非服务端到达保证）。 */
    const val DEFAULT_SETTLE_DAYS: Int = 7

    /** 统一左闭右开年度时间区间 `[year-01-01 00:00:00, (year+1)-01-01 00:00:00)`。 */
    fun yearRange(year: Int, zoneId: ZoneId = DEFAULT_REPORT_ZONE_ID): AnnualTimeRange =
        AnnualReportAggregator.yearRange(year, zoneId)

    /** 年度报告生命周期状态。 */
    enum class EditionState(val wireId: String, val label: String) {
        /** 当前年度尚未结束，仅展示截至生成时间的阶段实时预览。 */
        PREVIEW("preview", "实时预览"),

        /** 年度已结束，处于次年数据整理与补全观察期（默认 1 月 1 日–1 月 7 日）。 */
        CLOSED_PENDING("closed_pending", "数据整理中"),

        /** 已过整理期且通过数据完整性检查，可作为正式年度报告展示。 */
        PUBLISHED("published", "正式版"),

        /** 往年历史档案状态。 */
        ARCHIVED("archived", "历史档案"),
    }

    /** 数据模块/年份覆盖状态（区分确认空、部分覆盖、接口不支持与请求错误）。 */
    enum class CoverageState(val wireId: String, val label: String) {
        AVAILABLE("available", "完整可用"),
        EMPTY("empty", "确认无记录"),
        PARTIAL("partial", "部分覆盖"),
        UNAVAILABLE("unavailable", "暂不支持"),
        ERROR("error", "读取失败"),
    }

    /** 年份级多维度数据覆盖摘要。 */
    data class YearCoverage(
        val contributionsCoverage: CoverageState,
        val pointsCoverage: CoverageState,
        val auditCoverage: CoverageState,
        val artworkCoverage: CoverageState,
        val completenessState: CoverageState,
        val note: String = "",
    ) {
        val isCoreComplete: Boolean
            get() = contributionsCoverage == CoverageState.AVAILABLE || contributionsCoverage == CoverageState.EMPTY
    }

    /**
     * 计算指定年份报告在给定时刻 [nowMillis] 与锁定 [zoneId] 下的生命周期状态。
     *
     * 规则：
     * - 年度未结束（`nowMillis < range.endMillis`）→ [EditionState.PREVIEW]；
     * - 次年 `[Jan 1, Jan 1 + settleDays)` → [EditionState.CLOSED_PENDING]；
     * - 若核心数据不完整（`!isComplete`），即使超过整理期也不能强制标为正式版，保持 [EditionState.CLOSED_PENDING]；
     * - 次年 4 月 1 日及以后，或更早往年（`nowDate.year > reportYear + 1`）→ [EditionState.ARCHIVED]；
     * - 其余（次年 1 月 8 日–3 月 31 日且数据完整）→ [EditionState.PUBLISHED]。
     */
    fun computeEditionState(
        reportYear: Int,
        nowMillis: Long,
        zoneId: ZoneId = DEFAULT_REPORT_ZONE_ID,
        isComplete: Boolean = true,
        settleDays: Int = DEFAULT_SETTLE_DAYS,
    ): EditionState {
        val range = AnnualReportAggregator.yearRange(reportYear, zoneId)
        if (nowMillis < range.endMillis) {
            return EditionState.PREVIEW
        }
        val nowDate = Instant.ofEpochMilli(nowMillis).atZone(zoneId).toLocalDate()
        val publishStartDate = LocalDate.of(reportYear + 1, Month.JANUARY, 1)
            .plusDays(settleDays.coerceAtLeast(0).toLong())
        if (nowDate.isBefore(publishStartDate)) {
            return EditionState.CLOSED_PENDING
        }
        if (!isComplete) {
            return EditionState.CLOSED_PENDING
        }
        val archiveStartDate = LocalDate.of(reportYear + 1, Month.APRIL, 1)
        return if (!nowDate.isBefore(archiveStartDate)) {
            EditionState.ARCHIVED
        } else {
            EditionState.PUBLISHED
        }
    }

    /**
     * 判断报告年度中某一天（1-based [dayOfYear]）在 [cutoffMillis] 时是否尚未发生（FUTURE）。
     * 用于热力图将未来日期与「已发生但无贡献（NO_ACTIVITY）」严格区分。
     */
    fun isFutureDayOfYear(
        reportYear: Int,
        dayOfYear: Int,
        cutoffMillis: Long,
        zoneId: ZoneId = DEFAULT_REPORT_ZONE_ID,
    ): Boolean {
        val range = AnnualReportAggregator.yearRange(reportYear, zoneId)
        if (cutoffMillis >= range.endMillis) return false
        if (cutoffMillis < range.startMillis) return true
        val cutoffDate = Instant.ofEpochMilli(cutoffMillis).atZone(zoneId).toLocalDate()
        if (cutoffDate.year > reportYear) return false
        if (cutoffDate.year < reportYear) return true
        return dayOfYear > cutoffDate.dayOfYear
    }

    /** 返回截至 [cutoffMillis] 在 [reportYear] 内已实际发生的最大自然月（1..12；若尚未进入该年则为 0）。 */
    fun elapsedMonthCount(
        reportYear: Int,
        cutoffMillis: Long,
        zoneId: ZoneId = DEFAULT_REPORT_ZONE_ID,
    ): Int {
        val range = AnnualReportAggregator.yearRange(reportYear, zoneId)
        if (cutoffMillis >= range.endMillis) return 12
        if (cutoffMillis < range.startMillis) return 0
        val cutoffDate = Instant.ofEpochMilli(cutoffMillis).atZone(zoneId).toLocalDate()
        return if (cutoffDate.year == reportYear) cutoffDate.monthValue else 0
    }

    /** 从现有 [AnnualReportSnapshot] 推导年份级数据覆盖状态。 */
    fun evaluateCoverage(snapshot: AnnualReportSnapshot): YearCoverage {
        val c = snapshot.completeness
        val contribState = when {
            c.contributionsTruncated || c.missingContributionStreams.isNotEmpty() -> CoverageState.PARTIAL
            snapshot.totalContributions == 0 -> CoverageState.EMPTY
            else -> CoverageState.AVAILABLE
        }
        val pointsState = when {
            !snapshot.points.available && !c.pointsOk -> CoverageState.ERROR
            !snapshot.points.available -> CoverageState.UNAVAILABLE
            c.pointsTruncated -> CoverageState.PARTIAL
            snapshot.points.earnedPoints == 0 && snapshot.points.recordCount == 0 -> CoverageState.EMPTY
            else -> CoverageState.AVAILABLE
        }
        val auditState = when {
            contribState == CoverageState.PARTIAL -> CoverageState.PARTIAL
            snapshot.audit.totalSubmitted == 0 -> CoverageState.EMPTY
            snapshot.audit.unknownStatusCount > 0 -> CoverageState.PARTIAL
            else -> CoverageState.AVAILABLE
        }
        val totalWorks = snapshot.works.worksWall.size
        val withCover = snapshot.works.worksWall.count { it.coverUrl.isNotBlank() }
        val artworkState = when {
            totalWorks == 0 -> CoverageState.EMPTY
            withCover == totalWorks -> CoverageState.AVAILABLE
            withCover > 0 -> CoverageState.PARTIAL
            else -> CoverageState.UNAVAILABLE
        }
        val overall = when {
            contribState == CoverageState.PARTIAL || pointsState == CoverageState.PARTIAL -> CoverageState.PARTIAL
            contribState == CoverageState.EMPTY && pointsState == CoverageState.EMPTY -> CoverageState.EMPTY
            contribState == CoverageState.AVAILABLE -> CoverageState.AVAILABLE
            else -> CoverageState.PARTIAL
        }
        val notes = buildList {
            if (c.contributionsTruncated) add("贡献流触及分页上限")
            if (c.missingContributionStreams.isNotEmpty()) add("部分贡献通道未返回")
            if (c.pointsTruncated) add("积分流水触及分页上限")
            if (!c.pointsOk) add("积分流水拉取失败")
            if (snapshot.audit.unknownStatusCount > 0) add("含未知审核状态")
        }
        return YearCoverage(
            contributionsCoverage = contribState,
            pointsCoverage = pointsState,
            auditCoverage = auditState,
            artworkCoverage = artworkState,
            completenessState = overall,
            note = notes.joinToString(" · "),
        )
    }
}

/**
 * 特定时段年报活动引导策略（Stage F）。
 *
 * 集中管理全部活动起止窗口，支持通过 [Clock] 注入做跨年边界测试，
 * 避免在多个 UI 组件中散落调用 `LocalDate.now()`。
 */
object AnnualReportCampaignPolicy {

    enum class CampaignPhase(val wireId: String) {
        /** 每年 12 月 15 日 – 12 月 31 日：当年收官实时预览。 */
        PREVIEW_CAMPAIGN("preview_campaign"),

        /** 次年 1 月 1 日 – 1 月 7 日：年度已结束，数据整理中。 */
        PENDING_CAMPAIGN("pending_campaign"),

        /** 次年 1 月 8 日 – 3 月 31 日：正式年度共建报告开放期。 */
        RELEASE_CAMPAIGN("release_campaign"),

        /** 4 月 1 日 – 12 月 14 日：隐藏活动横幅，仅保留永久「年度共建档案」入口。 */
        ARCHIVE_ONLY("archive_only"),
    }

    data class CampaignState(
        val phase: CampaignPhase,
        val targetReportYear: Int,
        val campaignId: String,
        val title: String,
        val subtitle: String,
        val ctaLabel: String,
        val showBanner: Boolean,
    )

    /** 基于可注入 [clock] 与 [zoneId] 计算当前活动横幅状态。 */
    fun evaluate(
        clock: Clock = Clock.system(AnnualReportLifecycle.DEFAULT_REPORT_ZONE_ID),
        zoneId: ZoneId = AnnualReportLifecycle.DEFAULT_REPORT_ZONE_ID,
        settleDays: Int = AnnualReportLifecycle.DEFAULT_SETTLE_DAYS,
    ): CampaignState {
        val today = Instant.now(clock).atZone(zoneId).toLocalDate()
        val year = today.year
        val previewStart = LocalDate.of(year, Month.DECEMBER, 15)
        val jan1 = LocalDate.of(year, Month.JANUARY, 1)
        val releaseStart = jan1.plusDays(settleDays.coerceAtLeast(0).toLong())
        val archiveStart = LocalDate.of(year, Month.APRIL, 1)

        return when {
            !today.isBefore(previewStart) -> CampaignState(
                phase = CampaignPhase.PREVIEW_CAMPAIGN,
                targetReportYear = year,
                campaignId = "wrapped_${year}_preview",
                title = "${year} 年度共建即将收官",
                subtitle = "查看截至当前的阶段实时预览（非终版）",
                ctaLabel = "查看阶段预览",
                showBanner = true,
            )

            today.isBefore(releaseStart) -> {
                val prevYear = year - 1
                CampaignState(
                    phase = CampaignPhase.PENDING_CAMPAIGN,
                    targetReportYear = prevYear,
                    campaignId = "wrapped_${prevYear}_pending",
                    title = "${prevYear} 年度回顾已开启",
                    subtitle = "年度数据整理中，可先查看当前统计快照",
                    ctaLabel = "查看年度回顾",
                    showBanner = true,
                )
            }

            today.isBefore(archiveStart) -> {
                val prevYear = year - 1
                CampaignState(
                    phase = CampaignPhase.RELEASE_CAMPAIGN,
                    targetReportYear = prevYear,
                    campaignId = "wrapped_${prevYear}_release",
                    title = "${prevYear} 年度共建报告",
                    subtitle = "回顾这一年的曲库贡献、审核成果与代表作品墙",
                    ctaLabel = "开启年度报告",
                    showBanner = true,
                )
            }

            else -> CampaignState(
                phase = CampaignPhase.ARCHIVE_ONLY,
                targetReportYear = year,
                campaignId = "wrapped_${year}_archive",
                title = "年度共建档案",
                subtitle = "随时回顾当前年度与往年已存档报告",
                ctaLabel = "打开年度档案",
                showBanner = false,
            )
        }
    }

    /** 账号 + 活动周期 + 年份隔离的活动横幅关闭键（不干扰永久档案入口）。 */
    fun dismissalKey(userId: Long, campaignId: String, reportYear: Int): String =
        "annual_campaign_dismiss_${userId}_${campaignId}_$reportYear"

    fun isDismissed(context: Context, userId: Long, state: CampaignState): Boolean {
        if (userId == 0L || !state.showBanner) return false
        return WikiPrefs.get(context).getBoolean(
            dismissalKey(userId, state.campaignId, state.targetReportYear),
            false,
        )
    }

    fun markDismissed(context: Context, userId: Long, state: CampaignState) {
        if (userId == 0L) return
        WikiPrefs.get(context).edit()
            .putBoolean(dismissalKey(userId, state.campaignId, state.targetReportYear), true)
            .apply()
    }
}

/**
 * 账号隔离的年度报告索引（Stage G）。
 *
 * 只展示有真实证据支持（本地已有快照或当前活动年度）的年份，绝不硬编码 2024/2025/2026。
 */
object AnnualReportYearIndex {

    enum class YearStatus(val wireId: String, val label: String) {
        AVAILABLE("available", "完整可用"),
        PARTIAL("partial", "部分数据"),
        CACHED("cached", "本机已存档"),
        EMPTY("empty", "无贡献记录"),
        UNAVAILABLE("unavailable", "暂不支持"),
        ERROR("error", "读取失败"),
    }

    data class Entry(
        val year: Int,
        val status: YearStatus,
        val editionState: AnnualReportLifecycle.EditionState,
        val totalContributions: Int,
        val activeDays: Int,
        val primaryCoverUrl: String,
        val generatedAtMillis: Long,
        val auditStatusAsOfMillis: Long,
        val coverageNote: String,
        val hasLocalSnapshot: Boolean,
    )

    private val SNAPSHOT_NAME_REGEX = Regex("""^snapshot_(\d+)_(\d{4})\.json$""")

    /** 扫描指定账号在 `cacheDir/annual_report/` 中实际落盘的年份列表（按年份倒序）。 */
    fun discoverCachedYears(cacheDir: File, userId: Long): List<Int> {
        if (userId == 0L || !cacheDir.exists()) return emptyList()
        val years = LinkedHashSet<Int>()
        cacheDir.listFiles()?.forEach { file ->
            val match = SNAPSHOT_NAME_REGEX.matchEntire(file.name) ?: return@forEach
            val fileUid = match.groupValues[1].toLongOrNull() ?: return@forEach
            val fileYear = match.groupValues[2].toIntOrNull() ?: return@forEach
            if (fileUid == userId && fileYear in 2015..2100) {
                years.add(fileYear)
            }
        }
        return years.sortedDescending()
    }

    /** 将真实快照与活动目标年份合并为倒序年度档案条目。 */
    fun buildEntries(
        snapshots: List<AnnualReportSnapshot>,
        campaignState: AnnualReportCampaignPolicy.CampaignState,
        nowMillis: Long,
        zoneId: ZoneId = AnnualReportLifecycle.DEFAULT_REPORT_ZONE_ID,
    ): List<Entry> {
        val byYear = snapshots.associateBy { it.year }
        val years = LinkedHashSet<Int>()
        years.add(campaignState.targetReportYear)
        byYear.keys.forEach { years.add(it) }

        return years.sortedDescending().map { year ->
            val snap = byYear[year]
            if (snap == null) {
                val edition = AnnualReportLifecycle.computeEditionState(
                    reportYear = year,
                    nowMillis = nowMillis,
                    zoneId = zoneId,
                    isComplete = false,
                )
                Entry(
                    year = year,
                    status = YearStatus.UNAVAILABLE,
                    editionState = edition,
                    totalContributions = 0,
                    activeDays = 0,
                    primaryCoverUrl = "",
                    generatedAtMillis = 0L,
                    auditStatusAsOfMillis = 0L,
                    coverageNote = "尚未生成本机快照，点击按真实贡献流拉取",
                    hasLocalSnapshot = false,
                )
            } else {
                val coverage = AnnualReportLifecycle.evaluateCoverage(snap)
                val edition = AnnualReportLifecycle.computeEditionState(
                    reportYear = year,
                    nowMillis = nowMillis,
                    zoneId = runCatching { ZoneId.of(snap.zoneId) }.getOrDefault(zoneId),
                    isComplete = coverage.isCoreComplete,
                )
                val status = when (coverage.completenessState) {
                    AnnualReportLifecycle.CoverageState.AVAILABLE -> YearStatus.AVAILABLE
                    AnnualReportLifecycle.CoverageState.EMPTY -> YearStatus.EMPTY
                    AnnualReportLifecycle.CoverageState.PARTIAL -> YearStatus.PARTIAL
                    AnnualReportLifecycle.CoverageState.ERROR -> YearStatus.ERROR
                    AnnualReportLifecycle.CoverageState.UNAVAILABLE -> YearStatus.CACHED
                }
                Entry(
                    year = year,
                    status = status,
                    editionState = edition,
                    totalContributions = snap.totalContributions,
                    activeDays = snap.activeDaysCount,
                    primaryCoverUrl = snap.works.primaryCoverUrl,
                    generatedAtMillis = snap.generatedAtMillis,
                    auditStatusAsOfMillis = snap.generatedAtMillis,
                    coverageNote = coverage.note,
                    hasLocalSnapshot = true,
                )
            }
        }
    }
}
