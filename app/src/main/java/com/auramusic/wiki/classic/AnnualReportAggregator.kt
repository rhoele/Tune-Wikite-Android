package com.auramusic.wiki.classic

import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.Year
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * 云小编年度共建报告纯逻辑聚合器（Phase 2，无 Android 依赖，可直接在 JVM 单元测试）。
 *
 * 严格遵循以下统计契约：
 * 1. 年度时间窗口统一为左闭右开 `[year-01-01T00:00:00, (year+1)-01-01T00:00:00)`，显式绑定 [ZoneId]；
 * 2. 贡献归属仅按提交时间 `createTime` 判定，与当前审核状态解耦；
 * 3. 待审核（0）与审核中（1）绝不计入已完成/已审核计数，也不纳入通过率分母；
 * 4. 任何非 {0,1,4,5,-5} 的状态归入 `unknownStatusCount` 并记录原始状态码，确保总提交严格守恒；
 * 5. 全报告通过率统一走 [formatRatePercent]（1 位小数四舍五入），消除截断与四舍五入冲突；
 * 6. 积分与权益统计严格来源于带时间戳的积分流水，流入/流出拆解严格守恒，不反推全年；
 * 7. 四季采用明确的自然年口径（冬 = 当年 1–2 月 + 当年 12 月），绝不跨年混算；
 * 8. 年度代表作品严格区分「共建次数」与播放/最爱统计，不把未解析补充专辑的 artistId 当作 albumId。
 */
object AnnualReportAggregator {

    const val DEFAULT_REPORT_YEAR = 2026

    /** 年度代表音乐人最低有效共建次数门槛（避免单条提交被包装成“年度高频音乐人”）。 */
    const val MIN_FEATURED_ARTIST_COUNT = 2

    /** 一次聚合的完整输出：不可变快照 + 可选轻量钻取明细。 */
    data class AggregateBundle(
        val snapshot: AnnualReportSnapshot,
        val details: AnnualReportDetails,
    )

    private val FALLBACK_TIME_FORMATS = listOf(
        DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss", Locale.ROOT),
        DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm", Locale.ROOT),
        DateTimeFormatter.ofPattern("yyyy/MM/dd HH:mm:ss", Locale.ROOT),
        DateTimeFormatter.ofPattern("yyyy/MM/dd HH:mm", Locale.ROOT),
    )

    private val DAY_LABEL_FORMAT: DateTimeFormatter =
        DateTimeFormatter.ofPattern("M 月 d 日", Locale.CHINA)

    private val WEEKDAY_LABELS = arrayOf("周一", "周二", "周三", "周四", "周五", "周六", "周日")

    /** 构造指定年份与时区的左闭右开时间区间 `[startMillis, endMillis)`。 */
    fun yearRange(year: Int, zoneId: ZoneId = ZoneId.systemDefault()): AnnualTimeRange {
        val start = LocalDate.of(year, 1, 1).atStartOfDay(zoneId).toInstant().toEpochMilli()
        val end = LocalDate.of(year + 1, 1, 1).atStartOfDay(zoneId).toInstant().toEpochMilli()
        return AnnualTimeRange(
            year = year,
            zoneId = zoneId.id,
            startMillis = start,
            endMillis = end,
        )
    }

    /**
     * 统一通过率格式化（默认保留 1 位小数四舍五入，例如 90.6% / 90.9%），
     * 消除 Phase 1 中 `.toInt()` 截断（90%）与 `.roundToInt()`（91%）同报告打架的问题。
     */
    fun formatRatePercent(rate: Float?, decimals: Int = 1, emptyText: String = "暂无"): String {
        if (rate == null || rate.isNaN() || rate.isInfinite()) return emptyText
        val clamped = rate.coerceIn(0f, 1f) * 100.0
        return if (decimals <= 0) {
            "${clamped.roundToInt()}%"
        } else {
            val formatted = String.format(Locale.ROOT, "%.${decimals}f", clamped)
            val clean = if (formatted.endsWith(".0")) formatted.dropLast(2) else formatted
            "$clean%"
        }
    }

    /** 统一占比格式化：当条数 > 0 但占比 < 0.5% 时显示 `<1%`，避免出现“9 条 · 0%”的视觉矛盾。 */
    fun formatSharePercent(share: Float, count: Int): String {
        if (count <= 0) return "0%"
        val pct = share.coerceIn(0f, 1f) * 100f
        if (pct > 0f && pct < 0.5f) return "<1%"
        return "${pct.roundToInt()}%"
    }

    /** 星期序号（1=周一..7=周日）转中文。 */
    fun weekdayLabel(isoDayOfWeek: Int): String =
        WEEKDAY_LABELS.getOrElse(isoDayOfWeek - 1) { "—" }

    /** 审核状态中文名。 */
    fun statusDisplayName(status: Int): String = when (status) {
        Contribution.STATUS_APPROVED -> "审核通过"
        Contribution.STATUS_PARTIAL -> "部分通过"
        Contribution.STATUS_REJECTED -> "未采纳"
        Contribution.STATUS_PENDING -> "待审核"
        Contribution.STATUS_AUDITING -> "审核中"
        else -> "其他状态"
    }

    /** 执行年度聚合（兼容旧调用签名，仅返回快照）。 */
    fun aggregate(
        year: Int = DEFAULT_REPORT_YEAR,
        userId: Long,
        fallbackNickname: String = "",
        profile: CloudEditorClient.Profile? = null,
        contributions: List<Contribution> = emptyList(),
        pointRecords: List<CloudEditorClient.PointRecord> = emptyList(),
        completeness: AnnualDataCompleteness = AnnualDataCompleteness.COMPLETE,
        generatedAtMillis: Long = System.currentTimeMillis(),
        zoneId: ZoneId = ZoneId.systemDefault(),
    ): AnnualReportSnapshot = aggregateWithDetails(
        year = year,
        userId = userId,
        fallbackNickname = fallbackNickname,
        profile = profile,
        contributions = contributions,
        pointRecords = pointRecords,
        completeness = completeness,
        generatedAtMillis = generatedAtMillis,
        zoneId = zoneId,
    ).snapshot

    /** 执行完整年度聚合，一次遍历同步产出不可变快照与轻量钻取明细索引。 */
    fun aggregateWithDetails(
        year: Int = DEFAULT_REPORT_YEAR,
        userId: Long,
        fallbackNickname: String = "",
        profile: CloudEditorClient.Profile? = null,
        contributions: List<Contribution> = emptyList(),
        pointRecords: List<CloudEditorClient.PointRecord> = emptyList(),
        completeness: AnnualDataCompleteness = AnnualDataCompleteness.COMPLETE,
        generatedAtMillis: Long = System.currentTimeMillis(),
        zoneId: ZoneId = ZoneId.systemDefault(),
    ): AggregateBundle {
        val range = yearRange(year, zoneId)
        val yearLengthDays = Year.of(year).length()
        val firstDayOfWeekIso = LocalDate.of(year, 1, 1).dayOfWeek.value

        // 1. 去重并严格按 [startMillis, endMillis) 过滤年度贡献记录
        val deduped = LinkedHashMap<String, Contribution>()
        for (item in contributions) {
            if (item.createTime <= 0L || !range.contains(item.createTime)) continue
            val key = item.stableKey()
            val existing = deduped[key]
            if (existing == null || shouldReplaceContribution(existing, item)) {
                deduped[key] = item
            }
        }
        val yearContributions = deduped.values.sortedBy { it.createTime }

        // 2. 审核、类型、月度、365 热力图、7×24、四季、代表作品、钻取明细一次归集
        var approved = 0
        var partial = 0
        var rejected = 0
        var pending = 0
        var unknown = 0
        val unknownCodes = LinkedHashMap<Int, Int>()
        var totalYunbei = 0

        val typeCount = HashMap<Int, Int>()
        val typeApproved = HashMap<Int, Int>()
        val monthTotal = IntArray(13)
        val monthApproved = IntArray(13)
        val monthActiveDays = Array(13) { HashSet<LocalDate>() }
        val dayCounts = HashMap<LocalDate, Int>()

        val dailyCountsArr = IntArray(yearLengthDays)
        val weekdayCountsArr = IntArray(7)
        val hourCountsArr = IntArray(24)
        val weekHourMatrixArr = IntArray(168)

        // 四季累加器（1=春 3-5, 2=夏 6-8, 3=秋 9-11, 4=冬 1-2 & 12）
        val seasonTotals = IntArray(5)
        val seasonTypeCounts = Array(5) { HashMap<Int, Int>() }
        val seasonDayCounts = Array(5) { HashMap<LocalDate, Int>() }

        // 代表作品 & 艺人累加器
        val artistBuckets = HashMap<String, ArtistAcc>()
        val workBuckets = HashMap<String, WorkAcc>()
        val contribLites = ArrayList<AnnualContributionLite>(yearContributions.size)

        for (c in yearContributions) {
            when (c.status) {
                Contribution.STATUS_APPROVED -> approved++
                Contribution.STATUS_PARTIAL -> partial++
                Contribution.STATUS_REJECTED -> rejected++
                Contribution.STATUS_PENDING, Contribution.STATUS_AUDITING -> pending++
                else -> {
                    unknown++
                    unknownCodes[c.status] = (unknownCodes[c.status] ?: 0) + 1
                }
            }
            if (c.yunbeiNum > 0) {
                totalYunbei += c.yunbeiNum
            }

            val resolvedType = normalizeContributionType(c.routeType())
            typeCount[resolvedType] = (typeCount[resolvedType] ?: 0) + 1
            if (c.status == Contribution.STATUS_APPROVED) {
                typeApproved[resolvedType] = (typeApproved[resolvedType] ?: 0) + 1
            }

            val zdt = Instant.ofEpochMilli(c.createTime).atZone(zoneId)
            val localDate = zdt.toLocalDate()
            val month = localDate.monthValue
            val dayOfYear = localDate.dayOfYear.coerceIn(1, yearLengthDays)
            val dayIdx = localDate.dayOfWeek.value - 1 // 0..6
            val hour = zdt.hour.coerceIn(0, 23)

            monthTotal[month]++
            if (c.status == Contribution.STATUS_APPROVED) {
                monthApproved[month]++
            }
            monthActiveDays[month].add(localDate)
            dayCounts[localDate] = (dayCounts[localDate] ?: 0) + 1

            dailyCountsArr[dayOfYear - 1]++
            weekdayCountsArr[dayIdx]++
            hourCountsArr[hour]++
            weekHourMatrixArr[dayIdx * 24 + hour]++

            val seasonId = monthToSeasonId(month)
            seasonTotals[seasonId]++
            if (resolvedType != 0) {
                seasonTypeCounts[seasonId][resolvedType] =
                    (seasonTypeCounts[seasonId][resolvedType] ?: 0) + 1
            }
            seasonDayCounts[seasonId][localDate] = (seasonDayCounts[seasonId][localDate] ?: 0) + 1

            val parsedTargetId = parsePositiveLong(c.targetId)
            accumulateArtists(c, resolvedType, parsedTargetId, artistBuckets)
            accumulateWorks(c, resolvedType, parsedTargetId, workBuckets)

            contribLites.add(
                AnnualContributionLite(
                    stableKey = c.stableKey(),
                    createTime = c.createTime,
                    month = month,
                    dayOfYear = dayOfYear,
                    type = resolvedType,
                    status = c.status,
                    name = c.displayName(),
                    artistName = c.displayArtist(),
                    targetId = parsedTargetId,
                    artistId = c.artistId,
                    resolvedAlbumId = c.resolvedAlbumId,
                    yunbeiNum = c.yunbeiNum,
                )
            )
        }

        val totalContributions = yearContributions.size
        val auditedCount = approved + partial + rejected
        val strictRate = if (auditedCount > 0) approved.toFloat() / auditedCount else null
        val effectiveRate = if (auditedCount > 0) (approved + partial).toFloat() / auditedCount else null

        val audit = AnnualAuditSummary(
            totalSubmitted = totalContributions,
            approvedCount = approved,
            partialCount = partial,
            rejectedCount = rejected,
            pendingCount = pending,
            unknownStatusCount = unknown,
            unknownStatusCodes = unknownCodes,
            auditedCount = auditedCount,
            strictApprovalRate = strictRate,
            effectiveApprovalRate = effectiveRate,
            totalYunbei = totalYunbei,
        )

        val typeDistribution = typeCount.entries
            .sortedWith(compareByDescending<Map.Entry<Int, Int>> { it.value }.thenBy { it.key })
            .map { (type, count) ->
                AnnualContributionTypeStat(
                    type = type,
                    count = count,
                    approvedCount = typeApproved[type] ?: 0,
                    share = if (totalContributions > 0) count.toFloat() / totalContributions else 0f,
                )
            }

        val monthlyStats = (1..12).map { m ->
            AnnualMonthStat(
                month = m,
                totalCount = monthTotal[m],
                approvedCount = monthApproved[m],
                activeDays = monthActiveDays[m].size,
            )
        }

        val activeDaysSorted = dayCounts.keys.sorted()
        val activeDaysCount = activeDaysSorted.size
        val streakSpan = computeLongestStreakSpan(activeDaysSorted)
        val longestStreakDays = streakSpan.length

        var peakDate: LocalDate? = null
        var peakDayCount = 0
        for (date in activeDaysSorted) {
            val count = dayCounts[date] ?: 0
            if (count > peakDayCount) {
                peakDayCount = count
                peakDate = date
            }
        }
        val peakDayLabel = peakDate?.format(DAY_LABEL_FORMAT) ?: ""
        val peakDayOfYear = peakDate?.dayOfYear ?: 0

        var peakMonth = 0
        var peakMonthCount = 0
        for (m in 1..12) {
            if (monthTotal[m] > peakMonthCount) {
                peakMonthCount = monthTotal[m]
                peakMonth = m
            }
        }

        val heatmap = buildHeatmap(
            yearLengthDays = yearLengthDays,
            firstDayOfWeekIso = firstDayOfWeekIso,
            dailyCounts = dailyCountsArr,
            maxDailyCount = peakDayCount,
            peakDayOfYear = peakDayOfYear,
            streakSpan = streakSpan,
            weekdayCounts = weekdayCountsArr,
            hourCounts = hourCountsArr,
            weekHourMatrix = weekHourMatrixArr,
        )

        val seasons = buildSeasons(seasonTotals, seasonTypeCounts, seasonDayCounts)
        val works = buildWorksSummary(artistBuckets, workBuckets)

        val firstHighlight = yearContributions.firstOrNull()?.toHighlight()
        val latestHighlight = yearContributions.lastOrNull()?.toHighlight()

        // 3. 积分与权益流水统计（含精确流向拆解与轻量钻取列表）
        val (pointsSummary, pointLites) = aggregatePointsWithDetails(
            records = pointRecords,
            range = range,
            zoneId = zoneId,
            pointsOk = completeness.pointsOk,
            pointsTruncated = completeness.pointsTruncated,
        )

        // 4. 里程碑生成（全部锚定真实数据与精确达成日期，避免复读前页概览数字）
        val milestones = buildMilestones(
            year = year,
            yearContributions = yearContributions,
            totalContributions = totalContributions,
            audit = audit,
            typeDistribution = typeDistribution,
            monthTotal = monthTotal,
            activeDaysCount = activeDaysCount,
            streakSpan = streakSpan,
            peakDate = peakDate,
            peakDayLabel = peakDayLabel,
            peakDayCount = peakDayCount,
            peakMonth = peakMonth,
            peakMonthCount = peakMonthCount,
            firstContribution = firstHighlight,
            points = pointsSummary,
            zoneId = zoneId,
        )

        // 5. 透明共建人格（规则可查、最低样本量保护、主攻 + 节奏双标签）
        val persona = buildPersonaProfile(
            year = year,
            totalContributions = totalContributions,
            activeDaysCount = activeDaysCount,
            longestStreakDays = longestStreakDays,
            dayCounts = dayCounts.values.toList(),
            peakDayCount = peakDayCount,
            audit = audit,
            typeDistribution = typeDistribution,
            points = pointsSummary,
        )

        val resolvedNickname = profile?.nickname?.trim().orEmpty()
            .ifEmpty { fallbackNickname.trim() }

        val snapshot = AnnualReportSnapshot(
            year = year,
            userId = userId,
            nickname = resolvedNickname,
            currentLevel = profile?.level ?: 0,
            currentLevelDesc = profile?.levelDesc?.trim().orEmpty(),
            zoneId = range.zoneId,
            rangeStartMillis = range.startMillis,
            rangeEndMillis = range.endMillis,
            generatedAtMillis = generatedAtMillis,
            isFinalEdition = range.isYearCompleted(generatedAtMillis),
            totalContributions = totalContributions,
            audit = audit,
            typeDistribution = typeDistribution,
            monthlyStats = monthlyStats,
            activeDaysCount = activeDaysCount,
            longestStreakDays = longestStreakDays,
            peakDayLabel = peakDayLabel,
            peakDayCount = peakDayCount,
            peakMonth = peakMonth,
            peakMonthCount = peakMonthCount,
            firstContribution = firstHighlight,
            latestContribution = latestHighlight,
            milestones = milestones,
            points = pointsSummary,
            completeness = completeness,
            personaTitle = persona.primaryTitle,
            personaSummary = persona.summary,
            heatmap = heatmap,
            seasons = seasons,
            works = works,
            persona = persona,
        )

        val details = AnnualReportDetails(
            year = year,
            userId = userId,
            zoneId = range.zoneId,
            generatedAtMillis = generatedAtMillis,
            contributions = contribLites,
            points = pointLites,
        )

        return AggregateBundle(snapshot = snapshot, details = details)
    }

    /** 根据快照真实数据条件化编排故事页顺序，跳过没有数据的页面。 */
    fun storyPages(snapshot: AnnualReportSnapshot): List<AnnualStoryPage> {
        val pages = ArrayList<AnnualStoryPage>(9)
        pages.add(AnnualStoryPage.COVER)
        if (snapshot.totalContributions > 0) {
            pages.add(AnnualStoryPage.OVERVIEW)
            if (snapshot.typeDistribution.isNotEmpty()) {
                pages.add(AnnualStoryPage.DOMAIN_DISTRIBUTION)
            }
            pages.add(AnnualStoryPage.MONTHLY_TRAJECTORY)
            if (snapshot.works.hasNotableWorks) {
                pages.add(AnnualStoryPage.FEATURED_WORKS)
            }
            pages.add(AnnualStoryPage.AUDIT_OUTCOMES)
        }
        if (snapshot.milestones.isNotEmpty()) {
            pages.add(AnnualStoryPage.MILESTONES)
        }
        if (snapshot.points.available) {
            pages.add(AnnualStoryPage.POINTS_AND_BENEFITS)
        }
        pages.add(AnnualStoryPage.SHARE_FINALE)
        return pages
    }

    /** 依据用户模块编排配置动态生成故事页序列。 */
    fun storyPages(
        snapshot: AnnualReportSnapshot,
        config: AnnualReportModuleConfig,
    ): List<AnnualStoryPage> = AnnualReportModuleRegistry.buildStoryPages(snapshot, config)

    /** 解析积分流水记录的时间戳（毫秒），优先 `createTime`，缺失时尝试解析格式化日期串。 */
    fun resolvePointRecordMillis(
        record: CloudEditorClient.PointRecord,
        zoneId: ZoneId,
    ): Long {
        if (record.createTime > 0L) {
            return if (record.createTime < 100_000_000_000L) {
                record.createTime * 1000L
            } else {
                record.createTime
            }
        }
        val raw = record.time?.trim().orEmpty()
        if (raw.isEmpty()) return 0L
        if (raw.all { it.isDigit() } && raw.length in 10..13) {
            val parsed = raw.toLongOrNull() ?: return 0L
            return if (parsed < 100_000_000_000L) parsed * 1000L else parsed
        }
        for (fmt in FALLBACK_TIME_FORMATS) {
            try {
                val ldt = LocalDateTime.parse(raw, fmt)
                return ldt.atZone(zoneId).toInstant().toEpochMilli()
            } catch (_: Exception) {
                // 尝试下一种格式
            }
        }
        return 0L
    }

    /** 贡献类型中文展示名（用于非 Compose 纯逻辑与分享图渲染）。 */
    fun typeDisplayName(type: Int): String = when (type) {
        NetEaseWikiClient.TYPE_ALBUM_SUPPLEMENT -> "补充专辑"
        NetEaseWikiClient.TYPE_SONG -> "歌曲"
        NetEaseWikiClient.TYPE_ALBUM -> "专辑"
        NetEaseWikiClient.TYPE_ARTIST -> "艺人"
        NetEaseWikiClient.TYPE_LYRIC -> "歌词"
        NetEaseWikiClient.TYPE_LYRIC_TRANSLATION -> "翻译歌词"
        else -> "其他共建"
    }

    /** 确定性积分流水分类（严格按方向 + 真实标题关键词，不臆造归属）。 */
    fun classifyPointRecord(titleRaw: String?, points: Int): AnnualPointCategory {
        val title = titleRaw?.trim().orEmpty()
        if (points == 0) return AnnualPointCategory.NEUTRAL_EVENT
        return if (points > 0) {
            when {
                title.contains("签到") -> AnnualPointCategory.SIGN_IN
                title.contains("百科") ||
                    title.contains("编辑") ||
                    title.contains("审核") ||
                    title.contains("共建") ||
                    title.contains("贡献") ||
                    title.contains("歌词") ||
                    title.contains("专辑") ||
                    title.contains("歌曲") ||
                    title.contains("艺人") ||
                    title.contains("词条") -> AnnualPointCategory.CONTRIBUTION_REWARD
                title.contains("活动") ||
                    title.contains("抽奖") ||
                    title.contains("权益") ||
                    title.contains("发放") ||
                    title.contains("任务") ||
                    title.contains("会员") ||
                    title.contains("新人") -> AnnualPointCategory.ACTIVITY_GRANT
                else -> AnnualPointCategory.OTHER_EARNED
            }
        } else {
            when {
                title.contains("兑换") ||
                    title.contains("商品") ||
                    title.contains("礼盒") ||
                    title.contains("周边") ||
                    title.contains("商城") -> AnnualPointCategory.EXCHANGE
                title.contains("抽奖") ||
                    title.contains("扣减") ||
                    title.contains("扣除") ||
                    title.contains("权益") -> AnnualPointCategory.LOTTERY_OR_DEDUCT
                else -> AnnualPointCategory.OTHER_SPENT
            }
        }
    }

    // ------------------------------------------------------------------
    // 热力图、7×24、四季、代表作品与人格内部聚合
    // ------------------------------------------------------------------

    private data class StreakSpan(
        val length: Int,
        val startDayOfYear: Int,
        val endDayOfYear: Int,
    )

    private fun computeLongestStreakSpan(sortedDates: List<LocalDate>): StreakSpan {
        if (sortedDates.isEmpty()) return StreakSpan(0, 0, 0)
        var bestLen = 1
        var bestStart = sortedDates[0]
        var bestEnd = sortedDates[0]
        var curLen = 1
        var curStart = sortedDates[0]
        for (i in 1 until sortedDates.size) {
            if (sortedDates[i] == sortedDates[i - 1].plusDays(1)) {
                curLen++
                if (curLen > bestLen) {
                    bestLen = curLen
                    bestStart = curStart
                    bestEnd = sortedDates[i]
                }
            } else {
                curLen = 1
                curStart = sortedDates[i]
            }
        }
        return StreakSpan(bestLen, bestStart.dayOfYear, bestEnd.dayOfYear)
    }

    private fun buildHeatmap(
        yearLengthDays: Int,
        firstDayOfWeekIso: Int,
        dailyCounts: IntArray,
        maxDailyCount: Int,
        peakDayOfYear: Int,
        streakSpan: StreakSpan,
        weekdayCounts: IntArray,
        hourCounts: IntArray,
        weekHourMatrix: IntArray,
    ): AnnualActivityHeatmap {
        var peakWeekday = 0
        var peakWeekdayVal = 0
        for (i in 0 until 7) {
            if (weekdayCounts[i] > peakWeekdayVal) {
                peakWeekdayVal = weekdayCounts[i]
                peakWeekday = i + 1
            }
        }
        var peakHour = -1
        var peakHourVal = 0
        for (h in 0 until 24) {
            if (hourCounts[h] > peakHourVal) {
                peakHourVal = hourCounts[h]
                peakHour = h
            }
        }
        val slotLabel = if (peakHour < 0) {
            ""
        } else {
            val slotTotals = intArrayOf(
                // 0: 凌晨 02-05, 1: 上午 06-11, 2: 午后 12-17, 3: 晚间 18-21, 4: 深夜 22-01
                (2..5).sumOf { hourCounts[it] },
                (6..11).sumOf { hourCounts[it] },
                (12..17).sumOf { hourCounts[it] },
                (18..21).sumOf { hourCounts[it] },
                hourCounts[22] + hourCounts[23] + hourCounts[0] + hourCounts[1],
            )
            val labels = arrayOf(
                "凌晨 (02–06 时)",
                "上午 (06–12 时)",
                "午后 (12–18 时)",
                "晚间 (18–22 时)",
                "深夜 (22–02 时)",
            )
            var bestIdx = 0
            for (i in 1 until slotTotals.size) {
                if (slotTotals[i] > slotTotals[bestIdx]) bestIdx = i
            }
            labels[bestIdx]
        }

        return AnnualActivityHeatmap(
            yearLengthDays = yearLengthDays,
            firstDayOfWeekIso = firstDayOfWeekIso,
            dailyCounts = dailyCounts.toList(),
            maxDailyCount = maxDailyCount,
            peakDayOfYear = peakDayOfYear,
            longestStreakStartDayOfYear = streakSpan.startDayOfYear,
            longestStreakEndDayOfYear = streakSpan.endDayOfYear,
            weekdayCounts = weekdayCounts.toList(),
            hourCounts = hourCounts.toList(),
            weekHourMatrix = weekHourMatrix.toList(),
            peakWeekday = peakWeekday,
            peakHour = peakHour,
            peakTimeSlotLabel = slotLabel,
        )
    }

    private fun monthToSeasonId(month: Int): Int = when (month) {
        3, 4, 5 -> 1
        6, 7, 8 -> 2
        9, 10, 11 -> 3
        else -> 4 // 1, 2, 12（同年自然月冬季）
    }

    private fun buildSeasons(
        seasonTotals: IntArray,
        seasonTypeCounts: Array<HashMap<Int, Int>>,
        seasonDayCounts: Array<HashMap<LocalDate, Int>>,
    ): List<AnnualSeasonStat> {
        val meta = arrayOf(
            Triple(1, "春", "3–5 月"),
            Triple(2, "夏", "6–8 月"),
            Triple(3, "秋", "9–11 月"),
            Triple(4, "冬", "1–2 · 12 月"),
        )
        return meta.map { (id, label, desc) ->
            val topType = seasonTypeCounts[id].entries
                .sortedWith(compareByDescending<Map.Entry<Int, Int>> { it.value }.thenBy { it.key })
                .firstOrNull()?.key ?: 0
            var peakDate: LocalDate? = null
            var peakCnt = 0
            for ((date, cnt) in seasonDayCounts[id].entries.sortedBy { it.key }) {
                if (cnt > peakCnt) {
                    peakCnt = cnt
                    peakDate = date
                }
            }
            AnnualSeasonStat(
                seasonId = id,
                label = label,
                monthsDesc = desc,
                totalCount = seasonTotals[id],
                topType = topType,
                peakDayLabel = peakDate?.format(DAY_LABEL_FORMAT) ?: "",
                peakDayCount = peakCnt,
            )
        }
    }

    private class ArtistAcc(
        val key: String,
        var name: String,
        var artistId: Long,
        var count: Int = 0,
        var approvedCount: Int = 0,
    )

    private class WorkAcc(
        val key: String,
        var name: String,
        var artistName: String,
        var primaryType: Int,
        var targetId: Long,
        var artistId: Long,
        var resolvedAlbumId: Long,
        var count: Int = 0,
        var approvedCount: Int = 0,
        val typesCovered: LinkedHashSet<Int> = LinkedHashSet(),
        var coverUrl: String = "",
    )

    private fun accumulateArtists(
        c: Contribution,
        resolvedType: Int,
        parsedTargetId: Long,
        buckets: HashMap<String, ArtistAcc>,
    ) {
        val approved = c.status == Contribution.STATUS_APPROVED
        if (resolvedType == NetEaseWikiClient.TYPE_ARTIST) {
            val rawName = c.displayName().trim()
            if (rawName.isEmpty()) return
            // 与作品关联艺人统一走规范化名称键，避免同一音乐人因直接词条(带 targetId)与作品关联拆成两条
            val normKey = "aname:${normalizeNameKey(rawName)}"
            val acc = buckets.getOrPut(normKey) { ArtistAcc(normKey, rawName, parsedTargetId) }
            acc.count++
            if (approved) acc.approvedCount++
            if (acc.artistId <= 0L && parsedTargetId > 0L) acc.artistId = parsedTargetId
            return
        }
        val artistStr = c.displayArtist().trim()
        if (artistStr.isEmpty()) return
        val parts = artistStr.split(" / ").map { it.trim() }.filter { it.isNotEmpty() }.distinct()
        parts.forEachIndexed { idx, partName ->
            val knownId = if (idx == 0 && parts.size == 1 && c.artistId > 0L) c.artistId else 0L
            // 同名艺人归并优先用规范化名称，避免单人带 ID 与合作不带 ID 拆成两条
            val normKey = "aname:${normalizeNameKey(partName)}"
            val acc = buckets.getOrPut(normKey) { ArtistAcc(normKey, partName, knownId) }
            acc.count++
            if (approved) acc.approvedCount++
            if (acc.artistId <= 0L && knownId > 0L) acc.artistId = knownId
        }
    }

    /**
     * 统一的作品归桶键规则（同时供聚合器与明细钻取弹窗 1:1 复用）：
     * - 歌曲/歌词/翻译统一按规范化 `(作品名, 艺人)` 归并，消除单曲版/专辑版因 targetId 不同导致的同名重复卡片，
     *   同时保留不同艺人的同名作品相互独立；
     * - 补充专辑未解析出新专辑 ID 时绝不把 artistId 当作 albumId 误合并。
     */
    internal fun resolveWorkBucketKey(
        resolvedType: Int,
        name: String,
        artist: String,
        parsedTargetId: Long,
        artistId: Long,
        resolvedAlbumId: Long,
        status: Int,
    ): Pair<String, Long>? {
        if (resolvedType == NetEaseWikiClient.TYPE_ARTIST || resolvedType == 0) return null
        val trimmedName = name.trim()
        if (trimmedName.isEmpty()) return null
        val normName = normalizeNameKey(trimmedName)
        val normArtist = normalizeNameKey(artist)
        return when (resolvedType) {
            NetEaseWikiClient.TYPE_SONG,
            NetEaseWikiClient.TYPE_LYRIC,
            NetEaseWikiClient.TYPE_LYRIC_TRANSLATION -> {
                "song_name:$normName|$normArtist" to parsedTargetId
            }

            NetEaseWikiClient.TYPE_ALBUM -> {
                val k = if (normArtist.isNotEmpty()) {
                    "album_name:$normName|$normArtist"
                } else if (parsedTargetId > 0L) {
                    "album:$parsedTargetId"
                } else {
                    "album_name:$normName|"
                }
                k to parsedTargetId
            }

            NetEaseWikiClient.TYPE_ALBUM_SUPPLEMENT -> {
                // 补充专辑未解析出新专辑 ID 时，targetId 可能是 artistId，绝不能当作 albumId 合并
                val explicitAlbumId = when {
                    resolvedAlbumId > 0L -> resolvedAlbumId
                    parsedTargetId > 0L && artistId > 0L && parsedTargetId != artistId &&
                        status == Contribution.STATUS_APPROVED -> parsedTargetId
                    else -> 0L
                }
                if (explicitAlbumId > 0L) {
                    val k = if (normArtist.isNotEmpty()) "album_name:$normName|$normArtist" else "album:$explicitAlbumId"
                    k to explicitAlbumId
                } else {
                    val artistAnchor = if (artistId > 0L) artistId.toString() else normArtist
                    "supp:$normName|$artistAnchor" to parsedTargetId
                }
            }

            else -> null
        }
    }

    /** 钻取弹窗精确匹配艺人条目（与 [accumulateArtists] 100% 同源，保证条数严格一致）。 */
    internal fun matchesArtistDrillDown(item: AnnualContributionLite, artistName: String): Boolean {
        val targetKey = normalizeNameKey(artistName)
        if (targetKey.isEmpty()) return false
        if (item.type == NetEaseWikiClient.TYPE_ARTIST) {
            return normalizeNameKey(item.name) == targetKey
        }
        val artistStr = item.artistName.trim()
        if (artistStr.isEmpty()) return false
        return artistStr.split(" / ").any { normalizeNameKey(it) == targetKey }
    }

    /** 钻取弹窗精确匹配代表作品条目（与 [accumulateWorks] 100% 同源，杜绝 Remix/Live 子串误匹配）。 */
    internal fun matchesWorkDrillDown(item: AnnualContributionLite, work: AnnualWorkStat): Boolean {
        val bucket = resolveWorkBucketKey(
            resolvedType = item.type,
            name = item.name,
            artist = item.artistName,
            parsedTargetId = item.targetId,
            artistId = item.artistId,
            resolvedAlbumId = item.resolvedAlbumId,
            status = item.status,
        ) ?: return false
        return bucket.first == work.key
    }

    private fun accumulateWorks(
        c: Contribution,
        resolvedType: Int,
        parsedTargetId: Long,
        buckets: HashMap<String, WorkAcc>,
    ) {
        val name = c.displayName().trim()
        val artist = c.displayArtist().trim()
        val bucket = resolveWorkBucketKey(
            resolvedType = resolvedType,
            name = name,
            artist = artist,
            parsedTargetId = parsedTargetId,
            artistId = c.artistId,
            resolvedAlbumId = c.resolvedAlbumId,
            status = c.status,
        ) ?: return
        val (key, safeTargetId) = bucket
        val approved = c.status == Contribution.STATUS_APPROVED
        val primaryType = when (resolvedType) {
            NetEaseWikiClient.TYPE_SONG,
            NetEaseWikiClient.TYPE_LYRIC,
            NetEaseWikiClient.TYPE_LYRIC_TRANSLATION -> NetEaseWikiClient.TYPE_SONG
            else -> resolvedType
        }

        val acc = buckets.getOrPut(key) {
            WorkAcc(
                key = key,
                name = name,
                artistName = artist,
                primaryType = primaryType,
                targetId = safeTargetId,
                artistId = c.artistId,
                resolvedAlbumId = c.resolvedAlbumId,
            )
        }
        acc.count++
        if (approved) acc.approvedCount++
        acc.typesCovered.add(resolvedType)
        if (acc.targetId <= 0L && safeTargetId > 0L) acc.targetId = safeTargetId
        if (acc.artistName.isEmpty() && artist.isNotEmpty()) acc.artistName = artist
        if (acc.resolvedAlbumId <= 0L && c.resolvedAlbumId > 0L) acc.resolvedAlbumId = c.resolvedAlbumId
        if (acc.artistId <= 0L && c.artistId > 0L) acc.artistId = c.artistId
        val rawCover = c.coverUrl?.trim().orEmpty()
        if (rawCover.isNotEmpty() && CoverLoader.canLoad(rawCover)) {
            // 补充专辑的 nosKey 是用户上传的真实专辑封面，优先保留；其余类型作为初始兜底，后续由 CoverResolver 按 ID 补齐
            if (resolvedType == NetEaseWikiClient.TYPE_ALBUM_SUPPLEMENT || acc.coverUrl.isEmpty()) {
                acc.coverUrl = rawCover
            }
        }
    }

    private fun WorkAcc.toWorkStat(): AnnualWorkStat = AnnualWorkStat(
        key = key,
        name = name,
        artistName = artistName,
        primaryType = primaryType,
        targetId = targetId,
        artistId = artistId,
        resolvedAlbumId = resolvedAlbumId,
        count = count,
        approvedCount = approvedCount,
        typesCovered = typesCovered.toList(),
        coverUrl = coverUrl,
    )

    private fun buildWorksSummary(
        artistBuckets: HashMap<String, ArtistAcc>,
        workBuckets: HashMap<String, WorkAcc>,
    ): AnnualWorksSummary {
        val topArtists = artistBuckets.values
            .filter { it.count >= MIN_FEATURED_ARTIST_COUNT }
            .sortedWith(
                compareByDescending<ArtistAcc> { it.count }
                    .thenByDescending { it.approvedCount }
                    .thenBy { it.name },
            )
            .take(6)
            .map {
                AnnualEntityStat(
                    key = it.key,
                    name = it.name,
                    artistId = it.artistId,
                    count = it.count,
                    approvedCount = it.approvedCount,
                )
            }

        val repeatedWorkCount = workBuckets.values.count { it.count >= 2 }
        val workComparator = compareByDescending<WorkAcc> { it.count }
            .thenByDescending { it.typesCovered.size }
            .thenByDescending { it.approvedCount }
            .thenBy { it.name }

        val allSorted = workBuckets.values.sortedWith(workComparator)
        val topWorks = allSorted.take(6).map { it.toWorkStat() }
        val topAlbums = allSorted
            .filter {
                it.primaryType == NetEaseWikiClient.TYPE_ALBUM ||
                    it.primaryType == NetEaseWikiClient.TYPE_ALBUM_SUPPLEMENT
            }
            .take(6)
            .map { it.toWorkStat() }
        val topSongs = allSorted
            .filter { it.primaryType == NetEaseWikiClient.TYPE_SONG }
            .take(6)
            .map { it.toWorkStat() }
        val worksWall = allSorted.take(16).map { it.toWorkStat() }

        return AnnualWorksSummary(
            topArtists = topArtists,
            topWorks = topWorks,
            repeatedWorkCount = repeatedWorkCount,
            topAlbums = topAlbums,
            topSongs = topSongs,
            worksWall = worksWall,
        )
    }

    /**
     * 使用严格按数字 ID 解析得到的真实图片地址补齐年度代表作品与艺人：
     * - 仅当艺人 `artistId > 0L` 时才写入头像，绝不按艺人名称模糊匹配；
     * - 补充专辑优先保留用户真实上传的 `nosKey`，其余专辑与歌曲按真实 ID 覆盖为公开详情封面；
     * - 作品墙自动将有真实封面的作品前置，保持同频次下确定性排序。
     */
    fun enrichWorksMedia(
        snapshot: AnnualReportSnapshot,
        songCovers: Map<Long, String>,
        albumCovers: Map<Long, String>,
        artistAvatars: Map<Long, String>,
    ): AnnualReportSnapshot {
        fun enrichWork(w: AnnualWorkStat): AnnualWorkStat {
            val resolved = when (w.primaryType) {
                NetEaseWikiClient.TYPE_ALBUM_SUPPLEMENT -> {
                    val existing = w.coverUrl.takeIf { it.isNotBlank() && CoverLoader.canLoad(it) }
                    if (existing != null) {
                        existing
                    } else {
                        val safeAlbumId = when {
                            w.resolvedAlbumId > 0L -> w.resolvedAlbumId
                            w.targetId > 0L && w.targetId != w.artistId -> w.targetId
                            else -> 0L
                        }
                        if (safeAlbumId > 0L) albumCovers[safeAlbumId].orEmpty() else ""
                    }
                }
                NetEaseWikiClient.TYPE_ALBUM -> {
                    val fetched = if (w.targetId > 0L) albumCovers[w.targetId].orEmpty() else ""
                    fetched.ifEmpty { w.coverUrl }
                }
                NetEaseWikiClient.TYPE_SONG -> {
                    val fetched = if (w.targetId > 0L) songCovers[w.targetId].orEmpty() else ""
                    fetched.ifEmpty { w.coverUrl }
                }
                else -> w.coverUrl
            }
            val cleanUrl = if (resolved.isNotBlank() && CoverLoader.canLoad(resolved)) resolved else ""
            return if (cleanUrl == w.coverUrl) w else w.copy(coverUrl = cleanUrl)
        }

        val enrichedArtists = snapshot.works.topArtists.map { artist ->
            val avatar = if (artist.artistId > 0L) {
                artistAvatars[artist.artistId]?.takeIf { it.isNotBlank() && CoverLoader.canLoad(it) }.orEmpty()
            } else {
                // 无可靠 artistId 时绝不按名称猜测头像，优雅降级为文字徽章
                ""
            }
            if (avatar == artist.avatarUrl) artist else artist.copy(avatarUrl = avatar)
        }
        val enrichedWorks = snapshot.works.topWorks.map(::enrichWork)
        val enrichedAlbums = snapshot.works.topAlbums.map(::enrichWork)
        val enrichedSongs = snapshot.works.topSongs.map(::enrichWork)
        val enrichedWall = snapshot.works.worksWall
            .map(::enrichWork)
            .sortedWith(
                compareByDescending<AnnualWorkStat> { it.coverUrl.isNotBlank() }
                    .thenByDescending { it.count }
                    .thenByDescending { it.approvedCount }
                    .thenBy { it.name },
            )

        return snapshot.copy(
            works = snapshot.works.copy(
                topArtists = enrichedArtists,
                topWorks = enrichedWorks,
                topAlbums = enrichedAlbums,
                topSongs = enrichedSongs,
                worksWall = enrichedWall,
            ),
        )
    }

    private fun aggregatePointsWithDetails(
        records: List<CloudEditorClient.PointRecord>,
        range: AnnualTimeRange,
        zoneId: ZoneId,
        pointsOk: Boolean,
        pointsTruncated: Boolean,
    ): Pair<AnnualPointsSummary, List<AnnualPointLite>> {
        if (!pointsOk) return AnnualPointsSummary.EMPTY to emptyList()
        val inYear = ArrayList<Pair<Long, CloudEditorClient.PointRecord>>()
        for (record in records) {
            val ts = resolvePointRecordMillis(record, zoneId)
            if (ts > 0L && range.contains(ts)) {
                inYear.add(ts to record)
            }
        }
        if (inYear.isEmpty()) {
            return AnnualPointsSummary.EMPTY.copy(truncated = pointsTruncated) to emptyList()
        }
        inYear.sortBy { it.first }

        var earned = 0
        var spent = 0
        var signInCount = 0
        var signInPoints = 0
        var lotteryDrawCount = 0
        var lotterySpend = 0
        var lotteryWin = 0
        var benefitEventCount = 0
        val benefitTitles = LinkedHashSet<String>()

        var contributionEarned = 0
        var signInEarned = 0
        var activityEarned = 0
        var otherEarned = 0
        var lotteryAndDeductSpent = 0
        var exchangeSpent = 0
        var otherSpent = 0
        val monthEarned = IntArray(12)
        val monthSpent = IntArray(12)

        val lites = ArrayList<AnnualPointLite>(inYear.size)

        for ((ts, r) in inYear) {
            val pts = r.points
            val title = r.title?.trim().orEmpty()
            val cat = classifyPointRecord(title, pts)
            val month = Instant.ofEpochMilli(ts).atZone(zoneId).monthValue

            lites.add(
                AnnualPointLite(
                    createTime = ts,
                    month = month,
                    title = title,
                    points = pts,
                    category = cat,
                )
            )

            if (pts > 0) {
                earned += pts
                if (month in 1..12) {
                    monthEarned[month - 1] += pts
                }
                when (cat) {
                    AnnualPointCategory.CONTRIBUTION_REWARD -> contributionEarned += pts
                    AnnualPointCategory.SIGN_IN -> signInEarned += pts
                    AnnualPointCategory.ACTIVITY_GRANT -> activityEarned += pts
                    else -> otherEarned += pts
                }
            } else if (pts < 0) {
                val absPts = -pts
                spent += absPts
                if (month in 1..12) {
                    monthSpent[month - 1] += absPts
                }
                when (cat) {
                    AnnualPointCategory.LOTTERY_OR_DEDUCT -> lotteryAndDeductSpent += absPts
                    AnnualPointCategory.EXCHANGE -> exchangeSpent += absPts
                    else -> otherSpent += absPts
                }
            }

            if (cat == AnnualPointCategory.SIGN_IN) {
                signInCount++
                signInPoints += pts
            }
            if (title.contains("抽奖")) {
                if (pts < 0) {
                    lotteryDrawCount++
                    lotterySpend += -pts
                } else if (pts > 0) {
                    lotteryWin += pts
                }
            }
            val isBenefit = title.contains("会员") ||
                title.contains("黑胶") ||
                title.contains("兑换") ||
                title.contains("权益") ||
                title.contains("活动") ||
                title.contains("礼盒") ||
                title.contains("周边")
            if (isBenefit) {
                benefitEventCount++
                if (title.isNotEmpty() && benefitTitles.size < 4) {
                    benefitTitles.add(title)
                }
            }
        }

        val breakdown = AnnualPointsBreakdown(
            contributionEarned = contributionEarned,
            signInEarned = signInEarned,
            activityEarned = activityEarned,
            otherEarned = otherEarned,
            lotteryAndDeductSpent = lotteryAndDeductSpent,
            exchangeSpent = exchangeSpent,
            otherSpent = otherSpent,
        )

        var peakPtsMonth = 0
        var peakPtsEarned = 0
        for (m in 1..12) {
            val me = monthEarned[m - 1]
            if (me > peakPtsEarned) {
                peakPtsEarned = me
                peakPtsMonth = m
            }
        }

        val summary = AnnualPointsSummary(
            available = true,
            recordCount = inYear.size,
            earnedPoints = earned,
            spentPoints = spent,
            netPoints = earned - spent,
            signInCount = signInCount,
            signInPoints = signInPoints,
            lotteryDrawCount = lotteryDrawCount,
            lotterySpendPoints = lotterySpend,
            lotteryWinPoints = lotteryWin,
            benefitEventCount = benefitEventCount,
            benefitHighlights = benefitTitles.toList(),
            truncated = pointsTruncated,
            breakdown = breakdown,
            peakMonth = peakPtsMonth,
            peakMonthEarned = peakPtsEarned,
            monthlyEarned = monthEarned.toList(),
            monthlySpent = monthSpent.toList(),
        )
        return summary to lites
    }

    private fun buildMilestones(
        year: Int,
        yearContributions: List<Contribution>,
        totalContributions: Int,
        audit: AnnualAuditSummary,
        typeDistribution: List<AnnualContributionTypeStat>,
        monthTotal: IntArray,
        activeDaysCount: Int,
        streakSpan: StreakSpan,
        peakDate: LocalDate?,
        peakDayLabel: String,
        peakDayCount: Int,
        peakMonth: Int,
        peakMonthCount: Int,
        firstContribution: AnnualHighlightItem?,
        points: AnnualPointsSummary,
        zoneId: ZoneId,
    ): List<AnnualMilestone> {
        val list = ArrayList<AnnualMilestone>()
        val longestStreakDays = streakSpan.length

        if (firstContribution != null) {
            val firstDate = Instant.ofEpochMilli(firstContribution.createTime)
                .atZone(zoneId).toLocalDate().format(DAY_LABEL_FORMAT)
            val label = firstContribution.name.ifEmpty { typeDisplayName(firstContribution.type) }
            list.add(
                AnnualMilestone(
                    id = "first_contribution",
                    kind = AnnualMilestoneKind.FIRST_CONTRIBUTION,
                    title = "${year} 年的第一笔共建",
                    subtitle = "以「$label」（${typeDisplayName(firstContribution.type)}）拉开全年序幕",
                    metricText = firstDate,
                    dateMillis = firstContribution.createTime,
                )
            )
        }

        val tier = when {
            totalContributions >= 5000 -> 5000
            totalContributions >= 3000 -> 3000
            totalContributions >= 2000 -> 2000
            totalContributions >= 1000 -> 1000
            totalContributions >= 500 -> 500
            totalContributions >= 200 -> 200
            totalContributions >= 100 -> 100
            totalContributions >= 50 -> 50
            totalContributions >= 10 -> 10
            else -> 0
        }
        if (tier > 0) {
            val crossed = yearContributions.getOrNull(tier - 1)
            val crossedDate = crossed?.let {
                Instant.ofEpochMilli(it.createTime).atZone(zoneId).toLocalDate().format(DAY_LABEL_FORMAT)
            }
            val crossedName = crossed?.displayName()?.trim().orEmpty()
            val sub = if (crossedDate != null && crossedName.isNotEmpty()) {
                "$crossedDate 达成第 $tier 笔提交「$crossedName」，全年累计 $totalContributions 条"
            } else if (crossedDate != null) {
                "$crossedDate 跨过 $tier 条里程碑，全年累计 $totalContributions 条"
            } else {
                "全年累计提交 $totalContributions 条曲库共建记录"
            }
            list.add(
                AnnualMilestone(
                    id = "volume_$tier",
                    kind = AnnualMilestoneKind.VOLUME_TIER,
                    title = "年度共建突破 $tier 条",
                    subtitle = sub,
                    metricText = crossedDate ?: "${totalContributions} 条",
                    dateMillis = crossed?.createTime,
                )
            )
        }

        if (peakDayCount >= 2 && peakDate != null) {
            val mTotal = monthTotal.getOrElse(peakDate.monthValue) { 0 }.coerceAtLeast(peakDayCount)
            val sharePct = String.format(Locale.US, "%.1f%%", peakDayCount * 100f / mTotal)
            list.add(
                AnnualMilestone(
                    id = "peak_day",
                    kind = AnnualMilestoneKind.PEAK_DAY,
                    title = "单日最高产爆发",
                    subtitle = "单日提交 $peakDayCount 条，贡献了 ${peakDate.monthValue} 月全月 $sharePct 的产出",
                    metricText = "$peakDayLabel · ${peakDayCount} 条",
                    dateMillis = peakDate.atStartOfDay(zoneId).toInstant().toEpochMilli(),
                )
            )
        }

        if (longestStreakDays >= 2) {
            val streakStartDate = if (streakSpan.startDayOfYear > 0) {
                runCatching { LocalDate.ofYearDay(year, streakSpan.startDayOfYear) }.getOrNull()
            } else null
            val streakEndDate = if (streakSpan.endDayOfYear > 0) {
                runCatching { LocalDate.ofYearDay(year, streakSpan.endDayOfYear) }.getOrNull()
            } else null
            val sub = if (streakStartDate != null && streakEndDate != null) {
                "${streakStartDate.format(DAY_LABEL_FORMAT)} 至 ${streakEndDate.format(DAY_LABEL_FORMAT)} 持续不断更（全年活跃 $activeDaysCount 天）"
            } else {
                "全年共有 $activeDaysCount 个活跃日，节奏稳健"
            }
            list.add(
                AnnualMilestone(
                    id = "longest_streak",
                    kind = AnnualMilestoneKind.LONGEST_STREAK,
                    title = "最长连续冲刺区间",
                    subtitle = sub,
                    metricText = "连续 $longestStreakDays 天",
                    dateMillis = streakStartDate?.atStartOfDay(zoneId)?.toInstant()?.toEpochMilli(),
                )
            )
        }

        // 仅统计已识别的官方领域（排除 type == 0 兜底桶，避免误称“7 类领域”）
        val knownDomainCount = typeDistribution.count { it.type != 0 }
        if (knownDomainCount >= 3) {
            val seenTypes = HashSet<Int>()
            var unlockContribution: Contribution? = null
            var unlockType = 0
            for (c in yearContributions) {
                val t = normalizeContributionType(c.routeType())
                if (t != 0 && seenTypes.add(t) && seenTypes.size == knownDomainCount) {
                    unlockContribution = c
                    unlockType = t
                    break
                }
            }
            val unlockDate = unlockContribution?.let {
                Instant.ofEpochMilli(it.createTime).atZone(zoneId).toLocalDate().format(DAY_LABEL_FORMAT)
            }
            val sub = if (unlockDate != null && unlockType != 0) {
                "$unlockDate 首次涉足「${typeDisplayName(unlockType)}」，集齐全部 $knownDomainCount 类共建领域"
            } else {
                "涉足 $knownDomainCount 个官方曲库共建领域"
            }
            list.add(
                AnnualMilestone(
                    id = "multi_domain",
                    kind = AnnualMilestoneKind.MULTI_DOMAIN,
                    title = "全能曲库修缮师",
                    subtitle = sub,
                    metricText = unlockDate ?: "$knownDomainCount 类领域",
                    dateMillis = unlockContribution?.createTime,
                )
            )
        }

        if (audit.auditedCount >= 5 && (audit.effectiveApprovalRate ?: 0f) >= 0.85f) {
            val pctText = formatRatePercent(audit.effectiveApprovalRate)
            list.add(
                AnnualMilestone(
                    id = "high_approval",
                    kind = AnnualMilestoneKind.HIGH_APPROVAL,
                    title = "高质量审核口碑",
                    subtitle = "在 ${audit.auditedCount} 条已出结果贡献中，综合采纳率达 $pctText",
                    metricText = pctText,
                    dateMillis = null,
                )
            )
        }

        if (peakMonth > 0 && peakMonthCount >= 3 && list.size < 5) {
            list.add(
                AnnualMilestone(
                    id = "peak_month",
                    kind = AnnualMilestoneKind.PEAK_MONTH,
                    title = "年度灵感爆发月",
                    subtitle = "${peakMonth} 月是你在 ${year} 年最活跃的月份",
                    metricText = "${peakMonth} 月 · ${peakMonthCount} 条",
                    dateMillis = null,
                )
            )
        }

        if (points.available && points.earnedPoints > 0 && list.size < 6) {
            list.add(
                AnnualMilestone(
                    id = "points_earner",
                    kind = AnnualMilestoneKind.POINTS_EARNER,
                    title = "年度积分收获",
                    subtitle = "流水记录累计获得 +${points.earnedPoints} 积分",
                    metricText = "+${points.earnedPoints}",
                    dateMillis = null,
                )
            )
        }

        return list.take(6)
    }

    /**
     * 透明规则型共建人格：
     * - 设定最低样本量 `N >= 20`，不足时如实展示探索者与解锁差距，绝不强行贴标签；
     * - 拆分为「领域主攻身份」+「时间节奏标签」，并产出完整可查的 [AnnualPersonaEvidence] 列表。
     */
    private fun buildPersonaProfile(
        year: Int,
        totalContributions: Int,
        activeDaysCount: Int,
        longestStreakDays: Int,
        dayCounts: List<Int>,
        peakDayCount: Int,
        audit: AnnualAuditSummary,
        typeDistribution: List<AnnualContributionTypeStat>,
        points: AnnualPointsSummary,
    ): AnnualPersonaProfile {
        val minThreshold = AnnualPersonaProfile.DEFAULT_MIN_SAMPLE
        if (totalContributions == 0) {
            val title = if (points.available) "静待花开的观察者" else "启程前的记录者"
            val summary = if (points.available) {
                "在 $year 年里你持续关注着云小编中心，新的一年期待你的第一条曲库共建。"
            } else {
                "$year 年还没有记录到曲库共建足迹，随时可以从一首歌或一张专辑开始。"
            }
            return AnnualPersonaProfile(
                primaryTitle = title,
                rhythmTag = "",
                summary = summary,
                meetsThreshold = false,
                sampleCount = 0,
                minSampleThreshold = minThreshold,
                evidences = listOf(
                    AnnualPersonaEvidence(
                        label = "年度共建样本量",
                        actualText = "0 条",
                        ruleText = "达到 $minThreshold 条解锁深度人格标签",
                        matched = false,
                    ),
                ),
            )
        }

        val knownStats = typeDistribution.filter { it.type != 0 }
        val knownTotal = max(1, knownStats.sumOf { it.count })
        val countOf = { t: Int -> knownStats.firstOrNull { it.type == t }?.count ?: 0 }

        val albumCount = countOf(NetEaseWikiClient.TYPE_ALBUM_SUPPLEMENT) + countOf(NetEaseWikiClient.TYPE_ALBUM)
        val lyricCount = countOf(NetEaseWikiClient.TYPE_LYRIC) + countOf(NetEaseWikiClient.TYPE_LYRIC_TRANSLATION)
        val artistCount = countOf(NetEaseWikiClient.TYPE_ARTIST)
        val albumShare = albumCount.toFloat() / knownTotal
        val lyricShare = lyricCount.toFloat() / knownTotal
        val artistShare = artistCount.toFloat() / knownTotal
        val knownDomainCount = knownStats.size

        // 集中爆发度：产出最高的 10% 活跃日贡献占比
        val top10Days = max(1, ceil(activeDaysCount * 0.10).toInt())
        val top10Sum = dayCounts.sortedDescending().take(top10Days).sum()
        val burstShare = top10Sum.toFloat() / totalContributions

        val adoptedText = if (audit.auditedCount >= 3 && audit.effectiveApprovalRate != null) {
            formatRatePercent(audit.effectiveApprovalRate)
        } else {
            null
        }
        val summary = buildString {
            append("${year} 年你在 $activeDaysCount 天里留下了 $totalContributions 次共建足迹")
            if (adoptedText != null) {
                append("，已审核采纳率达 $adoptedText")
            }
            append("。")
        }

        val evidences = ArrayList<AnnualPersonaEvidence>()
        val meetsThreshold = totalContributions >= minThreshold
        evidences.add(
            AnnualPersonaEvidence(
                label = "年度样本门槛",
                actualText = "$totalContributions 条",
                ruleText = ">= $minThreshold 条启用深度分类",
                matched = meetsThreshold,
            )
        )
        evidences.add(
            AnnualPersonaEvidence(
                label = "专辑类占比（补充专辑 + 专辑）",
                actualText = "$albumCount 条（${formatRatePercent(albumShare)}）",
                ruleText = ">= 55% → 专辑档案师",
                matched = meetsThreshold && albumShare >= 0.55f,
            )
        )
        evidences.add(
            AnnualPersonaEvidence(
                label = "歌词类占比（歌词 + 翻译）",
                actualText = "$lyricCount 条（${formatRatePercent(lyricShare)}）",
                ruleText = ">= 45% → 歌词守望者",
                matched = meetsThreshold && lyricShare >= 0.45f,
            )
        )
        evidences.add(
            AnnualPersonaEvidence(
                label = "艺人词条占比",
                actualText = "$artistCount 条（${formatRatePercent(artistShare)}）",
                ruleText = ">= 30% → 艺人考据者",
                matched = meetsThreshold && artistShare >= 0.30f,
            )
        )
        evidences.add(
            AnnualPersonaEvidence(
                label = "持续活跃度",
                actualText = "活跃 $activeDaysCount 天 · 最长连续 $longestStreakDays 天",
                ruleText = "活跃 >= 120 天或连续 >= 30 天 → 持续共建者",
                matched = meetsThreshold && (activeDaysCount >= 120 || longestStreakDays >= 30),
            )
        )
        evidences.add(
            AnnualPersonaEvidence(
                label = "集中爆发度（Top 10% 活跃日占比）",
                actualText = "${formatRatePercent(burstShare)}（峰值单日 $peakDayCount 条）",
                ruleText = "活跃 >= 5 天且占比 >= 55% → 集中爆发型编辑",
                matched = meetsThreshold && activeDaysCount >= 5 && burstShare >= 0.55f,
            )
        )

        if (!meetsThreshold) {
            return AnnualPersonaProfile(
                primaryTitle = "曲库新芽探索者",
                rhythmTag = "样本积累中",
                summary = summary,
                meetsThreshold = false,
                sampleCount = totalContributions,
                minSampleThreshold = minThreshold,
                evidences = evidences,
            )
        }

        val primaryTitle = when {
            albumShare >= 0.55f -> "专辑档案师"
            lyricShare >= 0.45f -> "歌词守望者"
            artistShare >= 0.30f -> "艺人考据者"
            knownDomainCount >= 4 -> "曲库拓荒者"
            else -> "曲库拓荒者"
        }

        val rhythmTag = when {
            activeDaysCount >= 120 || longestStreakDays >= 30 -> "持续共建者"
            activeDaysCount >= 5 && burstShare >= 0.55f -> "集中爆发型编辑"
            else -> ""
        }

        return AnnualPersonaProfile(
            primaryTitle = primaryTitle,
            rhythmTag = rhythmTag,
            summary = summary,
            meetsThreshold = true,
            sampleCount = totalContributions,
            minSampleThreshold = minThreshold,
            evidences = evidences,
        )
    }

    private fun normalizeContributionType(raw: Int): Int = when (raw) {
        NetEaseWikiClient.TYPE_ALBUM_SUPPLEMENT,
        NetEaseWikiClient.TYPE_SONG,
        NetEaseWikiClient.TYPE_ALBUM,
        NetEaseWikiClient.TYPE_ARTIST,
        NetEaseWikiClient.TYPE_LYRIC,
        NetEaseWikiClient.TYPE_LYRIC_TRANSLATION -> raw
        else -> 0
    }

    internal fun normalizeNameKey(raw: String): String =
        raw.trim().lowercase(Locale.ROOT).replace(Regex("\\s+"), " ")

    private fun parsePositiveLong(raw: String?): Long {
        if (raw.isNullOrBlank()) return 0L
        val v = raw.trim().toLongOrNull() ?: 0L
        return if (v > 0L) v else 0L
    }

    private fun shouldReplaceContribution(old: Contribution, candidate: Contribution): Boolean {
        val oldTypeKnown = normalizeContributionType(old.routeType()) != 0
        val newTypeKnown = normalizeContributionType(candidate.routeType()) != 0
        if (!oldTypeKnown && newTypeKnown) return true
        val oldFinal = isFinalAuditStatus(old.status)
        val newFinal = isFinalAuditStatus(candidate.status)
        return !oldFinal && newFinal
    }

    private fun isFinalAuditStatus(status: Int): Boolean =
        status == Contribution.STATUS_APPROVED ||
            status == Contribution.STATUS_PARTIAL ||
            status == Contribution.STATUS_REJECTED

    private fun Contribution.toHighlight(): AnnualHighlightItem = AnnualHighlightItem(
        name = displayName(),
        artistName = displayArtist(),
        type = normalizeContributionType(routeType()),
        status = status,
        createTime = createTime,
    )
}
