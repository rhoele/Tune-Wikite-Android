package com.auramusic.wiki.classic

import org.json.JSONArray
import org.json.JSONObject

/**
 * 云小编年度共建报告（Cloud Editor Wrapped）数据模型（Phase 2 / schemaVersion = 2）。
 *
 * 所有统计结果均在 UI 层之外由 [AnnualReportAggregator] 统一计算，本文件只包含
 * 不可变快照模型、轻量钻取索引模型与零第三方依赖的 JSON 序列化/反序列化，用于账号隔离缓存。
 */

/** 年度统计的左闭右开时间区间：[startMillis, endMillis)，绑定显式时区 [zoneId]。 */
data class AnnualTimeRange(
    val year: Int,
    val zoneId: String,
    val startMillis: Long,
    val endMillis: Long,
) {
    fun contains(timestampMillis: Long): Boolean =
        timestampMillis in startMillis until endMillis

    fun isYearCompleted(atMillis: Long): Boolean = atMillis >= endMillis
}

/** 某一类贡献在年度内的聚合统计。 */
data class AnnualContributionTypeStat(
    val type: Int,
    val count: Int,
    val approvedCount: Int,
    val share: Float,
)

/** 某一个自然月（1..12）的年度活动统计。 */
data class AnnualMonthStat(
    val month: Int,
    val totalCount: Int,
    val approvedCount: Int,
    val activeDays: Int,
)

/**
 * 年度活动热力图与 7×24 节奏分布（基于提交时间 createTime 与锁定 ZoneId）。
 */
data class AnnualActivityHeatmap(
    val yearLengthDays: Int,
    val firstDayOfWeekIso: Int,
    val dailyCounts: List<Int>,
    val maxDailyCount: Int,
    val peakDayOfYear: Int,
    val longestStreakStartDayOfYear: Int,
    val longestStreakEndDayOfYear: Int,
    val weekdayCounts: List<Int>,
    val hourCounts: List<Int>,
    val weekHourMatrix: List<Int>,
    val peakWeekday: Int,
    val peakHour: Int,
    val peakTimeSlotLabel: String,
) {
    companion object {
        val EMPTY = AnnualActivityHeatmap(
            yearLengthDays = 365,
            firstDayOfWeekIso = 1,
            dailyCounts = emptyList(),
            maxDailyCount = 0,
            peakDayOfYear = 0,
            longestStreakStartDayOfYear = 0,
            longestStreakEndDayOfYear = 0,
            weekdayCounts = List(7) { 0 },
            hourCounts = List(24) { 0 },
            weekHourMatrix = List(168) { 0 },
            peakWeekday = 0,
            peakHour = -1,
            peakTimeSlotLabel = "",
        )
    }
}

/**
 * 四季共建画像（显式自然年口径，避免跨年冬季混乱）：
 * - 春：3–5 月；夏：6–8 月；秋：9–11 月；冬：当年 1–2 月 + 当年 12 月。
 */
data class AnnualSeasonStat(
    val seasonId: Int,
    val label: String,
    val monthsDesc: String,
    val totalCount: Int,
    val topType: Int,
    val peakDayLabel: String,
    val peakDayCount: Int,
)

/** 年度共建高频艺人摘要（严格标注共建次数，非听歌/最爱统计）。 */
data class AnnualEntityStat(
    val key: String,
    val name: String,
    val artistId: Long,
    val count: Int,
    val approvedCount: Int,
    val avatarUrl: String = "",
)

/**
 * 年度重复共建/代表作品摘要（纯客户端安全子集）。
 *
 * 歌曲(3)/歌词(5)/翻译(6) 按 songId 合并同曲多维贡献；补充专辑(101) 未解析出新专辑 ID 时
 * 不把 artistId 当作 albumId。
 */
data class AnnualWorkStat(
    val key: String,
    val name: String,
    val artistName: String,
    val primaryType: Int,
    val targetId: Long,
    val artistId: Long,
    val resolvedAlbumId: Long,
    val count: Int,
    val approvedCount: Int,
    val typesCovered: List<Int>,
    val coverUrl: String = "",
)

/** 年度代表作品与艺人汇总（区分直接专辑共建、歌曲共建与作品墙图谱）。 */
data class AnnualWorksSummary(
    val topArtists: List<AnnualEntityStat>,
    val topWorks: List<AnnualWorkStat>,
    val repeatedWorkCount: Int,
    val topAlbums: List<AnnualWorkStat> = emptyList(),
    val topSongs: List<AnnualWorkStat> = emptyList(),
    val worksWall: List<AnnualWorkStat> = emptyList(),
) {
    val hasNotableWorks: Boolean
        get() = topArtists.isNotEmpty() || topWorks.isNotEmpty() || topAlbums.isNotEmpty() || topSongs.isNotEmpty()

    /** 优先用于封面主色提取的代表封面地址（确定性顺序：直接专辑 → 热门作品 → 歌曲 → 作品墙）。 */
    val primaryCoverUrl: String
        get() = topAlbums.firstOrNull { it.coverUrl.isNotBlank() }?.coverUrl
            ?: topWorks.firstOrNull { it.coverUrl.isNotBlank() }?.coverUrl
            ?: topSongs.firstOrNull { it.coverUrl.isNotBlank() }?.coverUrl
            ?: worksWall.firstOrNull { it.coverUrl.isNotBlank() }?.coverUrl
            ?: ""

    companion object {
        val EMPTY = AnnualWorksSummary(
            topArtists = emptyList(),
            topWorks = emptyList(),
            repeatedWorkCount = 0,
            topAlbums = emptyList(),
            topSongs = emptyList(),
            worksWall = emptyList(),
        )
    }
}

/** 共建人格的透明统计依据条目（允许用户核查标签生成规则）。 */
data class AnnualPersonaEvidence(
    val label: String,
    val actualText: String,
    val ruleText: String,
    val matched: Boolean,
)

/** 规则透明的双维度共建人格（主攻身份 + 节奏标签 + 统计依据）。 */
data class AnnualPersonaProfile(
    val primaryTitle: String,
    val rhythmTag: String,
    val summary: String,
    val meetsThreshold: Boolean,
    val sampleCount: Int,
    val minSampleThreshold: Int,
    val evidences: List<AnnualPersonaEvidence>,
) {
    val combinedTitle: String
        get() = if (rhythmTag.isNotEmpty()) "$primaryTitle · $rhythmTag" else primaryTitle

    companion object {
        const val DEFAULT_MIN_SAMPLE = 20
        val EMPTY = AnnualPersonaProfile(
            primaryTitle = "启程前的记录者",
            rhythmTag = "",
            summary = "",
            meetsThreshold = false,
            sampleCount = 0,
            minSampleThreshold = DEFAULT_MIN_SAMPLE,
            evidences = emptyList(),
        )
    }
}

/**
 * 年度审核成果汇总。
 *
 * 口径约定：
 * - 所有计数基于在目标年度内**提交（createTime）**的记录之**当前审核状态**；
 * - [pendingCount] 包含待审核（0）与审核中（1），**绝不计入** [auditedCount]；
 * - [unknownStatusCount] 归集任何非 {0,1,4,5,-5} 的状态，保证 5 项合计严格等于 [totalSubmitted]；
 * - [strictApprovalRate] = `approvedCount / auditedCount`（仅完全通过）；
 * - [effectiveApprovalRate] = `(approvedCount + partialCount) / auditedCount`（含部分通过）；
 * - 当 `auditedCount == 0` 时两项通过率均为 `null`，不伪造 0% 或 100%。
 */
data class AnnualAuditSummary(
    val totalSubmitted: Int,
    val approvedCount: Int,
    val partialCount: Int,
    val rejectedCount: Int,
    val pendingCount: Int,
    val unknownStatusCount: Int,
    val unknownStatusCodes: Map<Int, Int> = emptyMap(),
    val auditedCount: Int,
    val strictApprovalRate: Float?,
    val effectiveApprovalRate: Float?,
    val totalYunbei: Int,
) {
    companion object {
        val EMPTY = AnnualAuditSummary(
            totalSubmitted = 0,
            approvedCount = 0,
            partialCount = 0,
            rejectedCount = 0,
            pendingCount = 0,
            unknownStatusCount = 0,
            unknownStatusCodes = emptyMap(),
            auditedCount = 0,
            strictApprovalRate = null,
            effectiveApprovalRate = null,
            totalYunbei = 0,
        )
    }
}

/** 积分流水分类枚举（用于 Sankey 流向图与明细钻取）。 */
enum class AnnualPointCategory(val displayName: String, val isIncome: Boolean) {
    CONTRIBUTION_REWARD("曲库共建奖励", true),
    SIGN_IN("每日签到", true),
    ACTIVITY_GRANT("活动与权益发放", true),
    OTHER_EARNED("其他获得", true),
    LOTTERY_OR_DEDUCT("抽奖与权益扣减", false),
    EXCHANGE("商品与权益兑换", false),
    OTHER_SPENT("其他消耗", false),
    NEUTRAL_EVENT("零积分事件", true),
}

/**
 * 积分流向结构拆解（严格守恒）：
 * - `contributionEarned + signInEarned + activityEarned + otherEarned == earnedPoints`
 * - `lotteryAndDeductSpent + exchangeSpent + otherSpent == spentPoints`
 */
data class AnnualPointsBreakdown(
    val contributionEarned: Int = 0,
    val signInEarned: Int = 0,
    val activityEarned: Int = 0,
    val otherEarned: Int = 0,
    val lotteryAndDeductSpent: Int = 0,
    val exchangeSpent: Int = 0,
    val otherSpent: Int = 0,
) {
    val totalEarned: Int
        get() = contributionEarned + signInEarned + activityEarned + otherEarned

    val totalSpent: Int
        get() = lotteryAndDeductSpent + exchangeSpent + otherSpent

    /** 至少存在一项可可靠识别的来源或消耗分类，否则展示层减少细分、不强行制造分类。 */
    val hasReliableBreakdown: Boolean
        get() = contributionEarned > 0 ||
            signInEarned > 0 ||
            activityEarned > 0 ||
            lotteryAndDeductSpent > 0 ||
            exchangeSpent > 0

    companion object {
        val EMPTY = AnnualPointsBreakdown()
    }
}

/**
 * 年度积分流水与权益事件统计。
 *
 * 严格约束：仅当目标年度内拉取到真实时间戳流水（`/api/rep/ugc/user/integration/records`）时
 * [available] 才为 true；绝不从当前总积分/余额/连续签到天数反推全年，且与贡献云贝奖励完全独立。
 */
data class AnnualPointsSummary(
    val available: Boolean,
    val recordCount: Int,
    val earnedPoints: Int,
    val spentPoints: Int,
    val netPoints: Int,
    val signInCount: Int,
    val signInPoints: Int,
    val lotteryDrawCount: Int,
    val lotterySpendPoints: Int,
    val lotteryWinPoints: Int,
    val benefitEventCount: Int,
    val benefitHighlights: List<String>,
    val truncated: Boolean,
    val breakdown: AnnualPointsBreakdown = AnnualPointsBreakdown.EMPTY,
    val peakMonth: Int = 0,
    val peakMonthEarned: Int = 0,
    val monthlyEarned: List<Int> = emptyList(),
    val monthlySpent: List<Int> = emptyList(),
) {
    companion object {
        val EMPTY = AnnualPointsSummary(
            available = false,
            recordCount = 0,
            earnedPoints = 0,
            spentPoints = 0,
            netPoints = 0,
            signInCount = 0,
            signInPoints = 0,
            lotteryDrawCount = 0,
            lotterySpendPoints = 0,
            lotteryWinPoints = 0,
            benefitEventCount = 0,
            benefitHighlights = emptyList(),
            truncated = false,
            breakdown = AnnualPointsBreakdown.EMPTY,
            peakMonth = 0,
            peakMonthEarned = 0,
            monthlyEarned = emptyList(),
            monthlySpent = emptyList(),
        )
    }
}

/** 里程碑类别（用于图标与色彩语义映射，不依赖展示文案做逻辑判断）。 */
enum class AnnualMilestoneKind {
    FIRST_CONTRIBUTION,
    VOLUME_TIER,
    LONGEST_STREAK,
    PEAK_DAY,
    PEAK_MONTH,
    MULTI_DOMAIN,
    HIGH_APPROVAL,
    POINTS_EARNER,
}

/** 年度个人里程碑条目。 */
data class AnnualMilestone(
    val id: String,
    val kind: AnnualMilestoneKind,
    val title: String,
    val subtitle: String,
    val metricText: String,
    val dateMillis: Long?,
)

/** 代表性贡献摘要（如年度首条贡献 / 最新一条贡献）。 */
data class AnnualHighlightItem(
    val name: String,
    val artistName: String,
    val type: Int,
    val status: Int,
    val createTime: Long,
)

/** 数据完整度与降级标记，用于在报告内如实告知用户。 */
data class AnnualDataCompleteness(
    val contributionsOk: Boolean,
    val contributionsTruncated: Boolean,
    val missingContributionStreams: List<Int>,
    val pointsOk: Boolean,
    val pointsTruncated: Boolean,
    val profileOk: Boolean,
) {
    val hasPartialGap: Boolean
        get() = contributionsTruncated || missingContributionStreams.isNotEmpty() || !pointsOk || pointsTruncated

    companion object {
        val COMPLETE = AnnualDataCompleteness(
            contributionsOk = true,
            contributionsTruncated = false,
            missingContributionStreams = emptyList(),
            pointsOk = true,
            pointsTruncated = false,
            profileOk = true,
        )
    }
}

/** 故事化报告页面类型（按数据条件化编排，无数据的页面自动跳过）。 */
enum class AnnualStoryPage {
    COVER,
    OVERVIEW,
    DOMAIN_DISTRIBUTION,
    MONTHLY_TRAJECTORY,
    FEATURED_WORKS,
    AUDIT_OUTCOMES,
    MILESTONES,
    POINTS_AND_BENEFITS,
    SHARE_FINALE,
}

/** 轻量钻取贡献条目（仅存必要展示与跳转字段，不含 Cookie/敏感凭据）。 */
data class AnnualContributionLite(
    val stableKey: String,
    val createTime: Long,
    val month: Int,
    val dayOfYear: Int,
    val type: Int,
    val status: Int,
    val name: String,
    val artistName: String,
    val targetId: Long,
    val artistId: Long,
    val resolvedAlbumId: Long,
    val yunbeiNum: Int,
) {
    /** 构造轻量 Contribution 以便复用 [WikiLinks.urlFor] 打开外链。 */
    fun toLinkContribution(): Contribution = Contribution().apply {
        serverId = stableKey
        createTime = this@AnnualContributionLite.createTime
        type = this@AnnualContributionLite.type
        sourceType = this@AnnualContributionLite.type
        status = this@AnnualContributionLite.status
        name = this@AnnualContributionLite.name
        artistName = this@AnnualContributionLite.artistName
        targetId = this@AnnualContributionLite.targetId.toString()
        artistId = this@AnnualContributionLite.artistId
        resolvedAlbumId = this@AnnualContributionLite.resolvedAlbumId
        yunbeiNum = this@AnnualContributionLite.yunbeiNum
    }
}

/** 轻量钻取积分流水条目。 */
data class AnnualPointLite(
    val createTime: Long,
    val month: Int,
    val title: String,
    val points: Int,
    val category: AnnualPointCategory,
)

/**
 * 账号隔离的轻量年度明细索引（独立 GZIP 落盘，打开 Story 首屏不加载，钻取/导出按需异步读取）。
 */
data class AnnualReportDetails(
    val schemaVersion: Int = AnnualReportSnapshot.CURRENT_SCHEMA_VERSION,
    val year: Int,
    val userId: Long,
    val zoneId: String,
    val generatedAtMillis: Long,
    val contributions: List<AnnualContributionLite>,
    val points: List<AnnualPointLite>,
) {
    fun toJson(): JSONObject {
        val root = JSONObject()
        root.put("schemaVersion", schemaVersion)
        root.put("year", year)
        root.put("userId", userId)
        root.put("zoneId", zoneId)
        root.put("generatedAtMillis", generatedAtMillis)
        root.put("contributions", JSONArray().apply {
            for (c in contributions) {
                put(JSONObject().apply {
                    put("k", c.stableKey)
                    put("ct", c.createTime)
                    put("m", c.month)
                    put("d", c.dayOfYear)
                    put("t", c.type)
                    put("s", c.status)
                    put("n", c.name)
                    if (c.artistName.isNotEmpty()) put("a", c.artistName)
                    if (c.targetId > 0L) put("tid", c.targetId)
                    if (c.artistId > 0L) put("aid", c.artistId)
                    if (c.resolvedAlbumId > 0L) put("raid", c.resolvedAlbumId)
                    if (c.yunbeiNum > 0) put("yb", c.yunbeiNum)
                })
            }
        })
        root.put("points", JSONArray().apply {
            for (p in points) {
                put(JSONObject().apply {
                    put("ct", p.createTime)
                    put("m", p.month)
                    put("ti", p.title)
                    put("p", p.points)
                    put("cat", p.category.name)
                })
            }
        })
        return root
    }

    companion object {
        fun fromJson(root: JSONObject?): AnnualReportDetails? {
            if (root == null) return null
            val schema = root.optInt("schemaVersion", 0)
            if (schema != AnnualReportSnapshot.CURRENT_SCHEMA_VERSION) return null
            val year = root.optInt("year", 0)
            val zoneId = root.optString("zoneId", "")
            if (year <= 0 || zoneId.isEmpty()) return null

            val contribs = ArrayList<AnnualContributionLite>()
            val cArr = root.optJSONArray("contributions")
            if (cArr != null) {
                for (i in 0 until cArr.length()) {
                    val o = cArr.optJSONObject(i) ?: continue
                    contribs.add(
                        AnnualContributionLite(
                            stableKey = o.optString("k", ""),
                            createTime = o.optLong("ct", 0L),
                            month = o.optInt("m", 1),
                            dayOfYear = o.optInt("d", 1),
                            type = o.optInt("t", 0),
                            status = o.optInt("s", Integer.MIN_VALUE),
                            name = o.optString("n", ""),
                            artistName = o.optString("a", ""),
                            targetId = o.optLong("tid", 0L),
                            artistId = o.optLong("aid", 0L),
                            resolvedAlbumId = o.optLong("raid", 0L),
                            yunbeiNum = o.optInt("yb", 0),
                        )
                    )
                }
            }

            val pts = ArrayList<AnnualPointLite>()
            val pArr = root.optJSONArray("points")
            if (pArr != null) {
                for (i in 0 until pArr.length()) {
                    val o = pArr.optJSONObject(i) ?: continue
                    val catName = o.optString("cat", "")
                    val cat = runCatching { AnnualPointCategory.valueOf(catName) }
                        .getOrDefault(AnnualPointCategory.NEUTRAL_EVENT)
                    pts.add(
                        AnnualPointLite(
                            createTime = o.optLong("ct", 0L),
                            month = o.optInt("m", 1),
                            title = o.optString("ti", ""),
                            points = o.optInt("p", 0),
                            category = cat,
                        )
                    )
                }
            }

            return AnnualReportDetails(
                schemaVersion = schema,
                year = year,
                userId = root.optLong("userId", 0L),
                zoneId = zoneId,
                generatedAtMillis = root.optLong("generatedAtMillis", 0L),
                contributions = contribs,
                points = pts,
            )
        }
    }
}

/**
 * 年度报告不可变聚合快照（schemaVersion = 2）。
 *
 * 绑定 [userId] 以实现严格的账号隔离；支持完整 JSON 持久化与恢复。
 */
data class AnnualReportSnapshot(
    val schemaVersion: Int = CURRENT_SCHEMA_VERSION,
    val year: Int,
    val userId: Long,
    val nickname: String,
    val currentLevel: Int,
    val currentLevelDesc: String,
    val zoneId: String,
    val rangeStartMillis: Long,
    val rangeEndMillis: Long,
    val generatedAtMillis: Long,
    val isFinalEdition: Boolean,
    val totalContributions: Int,
    val audit: AnnualAuditSummary,
    val typeDistribution: List<AnnualContributionTypeStat>,
    val monthlyStats: List<AnnualMonthStat>,
    val activeDaysCount: Int,
    val longestStreakDays: Int,
    val peakDayLabel: String,
    val peakDayCount: Int,
    val peakMonth: Int,
    val peakMonthCount: Int,
    val firstContribution: AnnualHighlightItem?,
    val latestContribution: AnnualHighlightItem?,
    val milestones: List<AnnualMilestone>,
    val points: AnnualPointsSummary,
    val completeness: AnnualDataCompleteness,
    val personaTitle: String,
    val personaSummary: String,
    val heatmap: AnnualActivityHeatmap = AnnualActivityHeatmap.EMPTY,
    val seasons: List<AnnualSeasonStat> = emptyList(),
    val works: AnnualWorksSummary = AnnualWorksSummary.EMPTY,
    val persona: AnnualPersonaProfile = AnnualPersonaProfile.EMPTY,
) {
    val hasAnyActivity: Boolean
        get() = totalContributions > 0 || points.available

    /** 已识别的官方贡献领域数（严格剔除 type == 0 的兜底「其他共建」桶）。 */
    val knownDomainCount: Int
        get() = typeDistribution.count { it.type != 0 }

    fun toJson(): JSONObject {
        val root = JSONObject()
        root.put("schemaVersion", schemaVersion)
        root.put("year", year)
        root.put("userId", userId)
        root.put("nickname", nickname)
        root.put("currentLevel", currentLevel)
        root.put("currentLevelDesc", currentLevelDesc)
        root.put("zoneId", zoneId)
        root.put("rangeStartMillis", rangeStartMillis)
        root.put("rangeEndMillis", rangeEndMillis)
        root.put("generatedAtMillis", generatedAtMillis)
        root.put("isFinalEdition", isFinalEdition)
        root.put("totalContributions", totalContributions)
        root.put("activeDaysCount", activeDaysCount)
        root.put("longestStreakDays", longestStreakDays)
        root.put("peakDayLabel", peakDayLabel)
        root.put("peakDayCount", peakDayCount)
        root.put("peakMonth", peakMonth)
        root.put("peakMonthCount", peakMonthCount)
        root.put("personaTitle", personaTitle)
        root.put("personaSummary", personaSummary)

        root.put("audit", JSONObject().apply {
            put("totalSubmitted", audit.totalSubmitted)
            put("approvedCount", audit.approvedCount)
            put("partialCount", audit.partialCount)
            put("rejectedCount", audit.rejectedCount)
            put("pendingCount", audit.pendingCount)
            put("unknownStatusCount", audit.unknownStatusCount)
            if (audit.unknownStatusCodes.isNotEmpty()) {
                val codeObj = JSONObject()
                for ((code, cnt) in audit.unknownStatusCodes) {
                    codeObj.put(code.toString(), cnt)
                }
                put("unknownStatusCodes", codeObj)
            }
            put("auditedCount", audit.auditedCount)
            if (audit.strictApprovalRate != null) {
                put("strictApprovalRate", audit.strictApprovalRate.toDouble())
            }
            if (audit.effectiveApprovalRate != null) {
                put("effectiveApprovalRate", audit.effectiveApprovalRate.toDouble())
            }
            put("totalYunbei", audit.totalYunbei)
        })

        root.put("typeDistribution", JSONArray().apply {
            for (stat in typeDistribution) {
                put(JSONObject().apply {
                    put("type", stat.type)
                    put("count", stat.count)
                    put("approvedCount", stat.approvedCount)
                    put("share", stat.share.toDouble())
                })
            }
        })

        root.put("monthlyStats", JSONArray().apply {
            for (m in monthlyStats) {
                put(JSONObject().apply {
                    put("month", m.month)
                    put("totalCount", m.totalCount)
                    put("approvedCount", m.approvedCount)
                    put("activeDays", m.activeDays)
                })
            }
        })

        firstContribution?.let { root.put("firstContribution", highlightToJson(it)) }
        latestContribution?.let { root.put("latestContribution", highlightToJson(it)) }

        root.put("milestones", JSONArray().apply {
            for (ms in milestones) {
                put(JSONObject().apply {
                    put("id", ms.id)
                    put("kind", ms.kind.name)
                    put("title", ms.title)
                    put("subtitle", ms.subtitle)
                    put("metricText", ms.metricText)
                    if (ms.dateMillis != null) {
                        put("dateMillis", ms.dateMillis)
                    }
                })
            }
        })

        root.put("points", JSONObject().apply {
            put("available", points.available)
            put("recordCount", points.recordCount)
            put("earnedPoints", points.earnedPoints)
            put("spentPoints", points.spentPoints)
            put("netPoints", points.netPoints)
            put("signInCount", points.signInCount)
            put("signInPoints", points.signInPoints)
            put("lotteryDrawCount", points.lotteryDrawCount)
            put("lotterySpendPoints", points.lotterySpendPoints)
            put("lotteryWinPoints", points.lotteryWinPoints)
            put("benefitEventCount", points.benefitEventCount)
            put("benefitHighlights", JSONArray(points.benefitHighlights))
            put("truncated", points.truncated)
            put("peakMonth", points.peakMonth)
            put("peakMonthEarned", points.peakMonthEarned)
            if (points.monthlyEarned.size == 12) {
                put("monthlyEarned", JSONArray(points.monthlyEarned))
            }
            if (points.monthlySpent.size == 12) {
                put("monthlySpent", JSONArray(points.monthlySpent))
            }
            put("breakdown", JSONObject().apply {
                put("contributionEarned", points.breakdown.contributionEarned)
                put("signInEarned", points.breakdown.signInEarned)
                put("activityEarned", points.breakdown.activityEarned)
                put("otherEarned", points.breakdown.otherEarned)
                put("lotteryAndDeductSpent", points.breakdown.lotteryAndDeductSpent)
                put("exchangeSpent", points.breakdown.exchangeSpent)
                put("otherSpent", points.breakdown.otherSpent)
            })
        })

        root.put("completeness", JSONObject().apply {
            put("contributionsOk", completeness.contributionsOk)
            put("contributionsTruncated", completeness.contributionsTruncated)
            put("missingContributionStreams", JSONArray(completeness.missingContributionStreams))
            put("pointsOk", completeness.pointsOk)
            put("pointsTruncated", completeness.pointsTruncated)
            put("profileOk", completeness.profileOk)
        })

        root.put("heatmap", JSONObject().apply {
            put("yearLengthDays", heatmap.yearLengthDays)
            put("firstDayOfWeekIso", heatmap.firstDayOfWeekIso)
            put("dailyCounts", JSONArray(heatmap.dailyCounts))
            put("maxDailyCount", heatmap.maxDailyCount)
            put("peakDayOfYear", heatmap.peakDayOfYear)
            put("longestStreakStartDayOfYear", heatmap.longestStreakStartDayOfYear)
            put("longestStreakEndDayOfYear", heatmap.longestStreakEndDayOfYear)
            put("weekdayCounts", JSONArray(heatmap.weekdayCounts))
            put("hourCounts", JSONArray(heatmap.hourCounts))
            put("weekHourMatrix", JSONArray(heatmap.weekHourMatrix))
            put("peakWeekday", heatmap.peakWeekday)
            put("peakHour", heatmap.peakHour)
            put("peakTimeSlotLabel", heatmap.peakTimeSlotLabel)
        })

        root.put("seasons", JSONArray().apply {
            for (s in seasons) {
                put(JSONObject().apply {
                    put("seasonId", s.seasonId)
                    put("label", s.label)
                    put("monthsDesc", s.monthsDesc)
                    put("totalCount", s.totalCount)
                    put("topType", s.topType)
                    put("peakDayLabel", s.peakDayLabel)
                    put("peakDayCount", s.peakDayCount)
                })
            }
        })

        root.put("works", JSONObject().apply {
            put("repeatedWorkCount", works.repeatedWorkCount)
            put("topArtists", JSONArray().apply {
                for (a in works.topArtists) {
                    put(JSONObject().apply {
                        put("key", a.key)
                        put("name", a.name)
                        put("artistId", a.artistId)
                        put("count", a.count)
                        put("approvedCount", a.approvedCount)
                        if (a.avatarUrl.isNotEmpty()) put("avatarUrl", a.avatarUrl)
                    })
                }
            })
            put("topWorks", workListToJson(works.topWorks))
            if (works.topAlbums.isNotEmpty()) put("topAlbums", workListToJson(works.topAlbums))
            if (works.topSongs.isNotEmpty()) put("topSongs", workListToJson(works.topSongs))
            if (works.worksWall.isNotEmpty()) put("worksWall", workListToJson(works.worksWall))
        })

        root.put("persona", JSONObject().apply {
            put("primaryTitle", persona.primaryTitle)
            put("rhythmTag", persona.rhythmTag)
            put("summary", persona.summary)
            put("meetsThreshold", persona.meetsThreshold)
            put("sampleCount", persona.sampleCount)
            put("minSampleThreshold", persona.minSampleThreshold)
            put("evidences", JSONArray().apply {
                for (ev in persona.evidences) {
                    put(JSONObject().apply {
                        put("label", ev.label)
                        put("actualText", ev.actualText)
                        put("ruleText", ev.ruleText)
                        put("matched", ev.matched)
                    })
                }
            })
        })

        return root
    }

    companion object {
        const val CURRENT_SCHEMA_VERSION = 3

        private fun highlightToJson(item: AnnualHighlightItem): JSONObject = JSONObject().apply {
            put("name", item.name)
            put("artistName", item.artistName)
            put("type", item.type)
            put("status", item.status)
            put("createTime", item.createTime)
        }

        private fun workListToJson(list: List<AnnualWorkStat>): JSONArray = JSONArray().apply {
            for (w in list) {
                put(JSONObject().apply {
                    put("key", w.key)
                    put("name", w.name)
                    put("artistName", w.artistName)
                    put("primaryType", w.primaryType)
                    put("targetId", w.targetId)
                    put("artistId", w.artistId)
                    put("resolvedAlbumId", w.resolvedAlbumId)
                    put("count", w.count)
                    put("approvedCount", w.approvedCount)
                    put("typesCovered", JSONArray(w.typesCovered))
                    if (w.coverUrl.isNotEmpty()) put("coverUrl", w.coverUrl)
                })
            }
        }

        private fun workListFromJson(arr: JSONArray?): List<AnnualWorkStat> {
            if (arr == null) return emptyList()
            val out = ArrayList<AnnualWorkStat>(arr.length())
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                out.add(
                    AnnualWorkStat(
                        key = o.optString("key", ""),
                        name = o.optString("name", ""),
                        artistName = o.optString("artistName", ""),
                        primaryType = o.optInt("primaryType", 0),
                        targetId = o.optLong("targetId", 0L),
                        artistId = o.optLong("artistId", 0L),
                        resolvedAlbumId = o.optLong("resolvedAlbumId", 0L),
                        count = o.optInt("count", 0),
                        approvedCount = o.optInt("approvedCount", 0),
                        typesCovered = intListFrom(o.optJSONArray("typesCovered")),
                        coverUrl = o.optString("coverUrl", ""),
                    )
                )
            }
            return out
        }

        private fun highlightFromJson(o: JSONObject?): AnnualHighlightItem? {
            if (o == null) return null
            return AnnualHighlightItem(
                name = o.optString("name", ""),
                artistName = o.optString("artistName", ""),
                type = o.optInt("type", 0),
                status = o.optInt("status", Integer.MIN_VALUE),
                createTime = o.optLong("createTime", 0L),
            )
        }

        private fun intListFrom(arr: JSONArray?): List<Int> {
            if (arr == null) return emptyList()
            val out = ArrayList<Int>(arr.length())
            for (i in 0 until arr.length()) {
                out.add(arr.optInt(i, 0))
            }
            return out
        }

        fun fromJson(root: JSONObject?): AnnualReportSnapshot? {
            if (root == null) return null
            val schema = root.optInt("schemaVersion", 0)
            if (schema !in 2..CURRENT_SCHEMA_VERSION) return null
            val year = root.optInt("year", 0)
            val zoneId = root.optString("zoneId", "")
            if (year <= 0 || zoneId.isEmpty()) return null

            val auditObj = root.optJSONObject("audit")
            val audit = if (auditObj == null) {
                AnnualAuditSummary.EMPTY
            } else {
                val unknownCodes = LinkedHashMap<Int, Int>()
                val codeObj = auditObj.optJSONObject("unknownStatusCodes")
                if (codeObj != null) {
                    val keys = codeObj.keys()
                    while (keys.hasNext()) {
                        val k = keys.next()
                        val parsed = k.toIntOrNull() ?: continue
                        unknownCodes[parsed] = codeObj.optInt(k, 0)
                    }
                }
                AnnualAuditSummary(
                    totalSubmitted = auditObj.optInt("totalSubmitted", 0),
                    approvedCount = auditObj.optInt("approvedCount", 0),
                    partialCount = auditObj.optInt("partialCount", 0),
                    rejectedCount = auditObj.optInt("rejectedCount", 0),
                    pendingCount = auditObj.optInt("pendingCount", 0),
                    unknownStatusCount = auditObj.optInt("unknownStatusCount", 0),
                    unknownStatusCodes = unknownCodes,
                    auditedCount = auditObj.optInt("auditedCount", 0),
                    strictApprovalRate = if (auditObj.has("strictApprovalRate") && !auditObj.isNull("strictApprovalRate")) {
                        auditObj.optDouble("strictApprovalRate", 0.0).toFloat()
                    } else {
                        null
                    },
                    effectiveApprovalRate = if (auditObj.has("effectiveApprovalRate") && !auditObj.isNull("effectiveApprovalRate")) {
                        auditObj.optDouble("effectiveApprovalRate", 0.0).toFloat()
                    } else {
                        null
                    },
                    totalYunbei = auditObj.optInt("totalYunbei", 0),
                )
            }

            val typeDist = ArrayList<AnnualContributionTypeStat>()
            val typeArr = root.optJSONArray("typeDistribution")
            if (typeArr != null) {
                for (i in 0 until typeArr.length()) {
                    val o = typeArr.optJSONObject(i) ?: continue
                    typeDist.add(
                        AnnualContributionTypeStat(
                            type = o.optInt("type", 0),
                            count = o.optInt("count", 0),
                            approvedCount = o.optInt("approvedCount", 0),
                            share = o.optDouble("share", 0.0).toFloat(),
                        )
                    )
                }
            }

            val monthly = ArrayList<AnnualMonthStat>()
            val monthArr = root.optJSONArray("monthlyStats")
            if (monthArr != null) {
                for (i in 0 until monthArr.length()) {
                    val o = monthArr.optJSONObject(i) ?: continue
                    monthly.add(
                        AnnualMonthStat(
                            month = o.optInt("month", i + 1),
                            totalCount = o.optInt("totalCount", 0),
                            approvedCount = o.optInt("approvedCount", 0),
                            activeDays = o.optInt("activeDays", 0),
                        )
                    )
                }
            }
            if (monthly.size != 12) {
                val map = monthly.associateBy { it.month }
                monthly.clear()
                for (m in 1..12) {
                    monthly.add(map[m] ?: AnnualMonthStat(m, 0, 0, 0))
                }
            }

            val milestones = ArrayList<AnnualMilestone>()
            val msArr = root.optJSONArray("milestones")
            if (msArr != null) {
                for (i in 0 until msArr.length()) {
                    val o = msArr.optJSONObject(i) ?: continue
                    val kindName = o.optString("kind", "")
                    val kind = runCatching { AnnualMilestoneKind.valueOf(kindName) }.getOrNull() ?: continue
                    milestones.add(
                        AnnualMilestone(
                            id = o.optString("id", ""),
                            kind = kind,
                            title = o.optString("title", ""),
                            subtitle = o.optString("subtitle", ""),
                            metricText = o.optString("metricText", ""),
                            dateMillis = if (o.has("dateMillis") && !o.isNull("dateMillis")) {
                                o.optLong("dateMillis")
                            } else {
                                null
                            },
                        )
                    )
                }
            }

            val ptsObj = root.optJSONObject("points")
            val points = if (ptsObj == null) {
                AnnualPointsSummary.EMPTY
            } else {
                val highlights = ArrayList<String>()
                val hArr = ptsObj.optJSONArray("benefitHighlights")
                if (hArr != null) {
                    for (i in 0 until hArr.length()) {
                        val s = hArr.optString(i, "").trim()
                        if (s.isNotEmpty()) highlights.add(s)
                    }
                }
                val bdObj = ptsObj.optJSONObject("breakdown")
                val breakdown = if (bdObj == null) {
                    AnnualPointsBreakdown.EMPTY
                } else {
                    AnnualPointsBreakdown(
                        contributionEarned = bdObj.optInt("contributionEarned", 0),
                        signInEarned = bdObj.optInt("signInEarned", 0),
                        activityEarned = bdObj.optInt("activityEarned", 0),
                        otherEarned = bdObj.optInt("otherEarned", 0),
                        lotteryAndDeductSpent = bdObj.optInt("lotteryAndDeductSpent", 0),
                        exchangeSpent = bdObj.optInt("exchangeSpent", 0),
                        otherSpent = bdObj.optInt("otherSpent", 0),
                    )
                }
                AnnualPointsSummary(
                    available = ptsObj.optBoolean("available", false),
                    recordCount = ptsObj.optInt("recordCount", 0),
                    earnedPoints = ptsObj.optInt("earnedPoints", 0),
                    spentPoints = ptsObj.optInt("spentPoints", 0),
                    netPoints = ptsObj.optInt("netPoints", 0),
                    signInCount = ptsObj.optInt("signInCount", 0),
                    signInPoints = ptsObj.optInt("signInPoints", 0),
                    lotteryDrawCount = ptsObj.optInt("lotteryDrawCount", 0),
                    lotterySpendPoints = ptsObj.optInt("lotterySpendPoints", 0),
                    lotteryWinPoints = ptsObj.optInt("lotteryWinPoints", 0),
                    benefitEventCount = ptsObj.optInt("benefitEventCount", 0),
                    benefitHighlights = highlights,
                    truncated = ptsObj.optBoolean("truncated", false),
                    breakdown = breakdown,
                    peakMonth = ptsObj.optInt("peakMonth", 0),
                    peakMonthEarned = ptsObj.optInt("peakMonthEarned", 0),
                    monthlyEarned = intListFrom(ptsObj.optJSONArray("monthlyEarned")).takeIf { it.size == 12 }.orEmpty(),
                    monthlySpent = intListFrom(ptsObj.optJSONArray("monthlySpent")).takeIf { it.size == 12 }.orEmpty(),
                )
            }

            val compObj = root.optJSONObject("completeness")
            val completeness = if (compObj == null) {
                AnnualDataCompleteness.COMPLETE
            } else {
                AnnualDataCompleteness(
                    contributionsOk = compObj.optBoolean("contributionsOk", true),
                    contributionsTruncated = compObj.optBoolean("contributionsTruncated", false),
                    missingContributionStreams = intListFrom(compObj.optJSONArray("missingContributionStreams")),
                    pointsOk = compObj.optBoolean("pointsOk", false),
                    pointsTruncated = compObj.optBoolean("pointsTruncated", false),
                    profileOk = compObj.optBoolean("profileOk", false),
                )
            }

            val hmObj = root.optJSONObject("heatmap")
            val heatmap = if (hmObj == null) {
                AnnualActivityHeatmap.EMPTY
            } else {
                val wd = intListFrom(hmObj.optJSONArray("weekdayCounts"))
                val hr = intListFrom(hmObj.optJSONArray("hourCounts"))
                val mat = intListFrom(hmObj.optJSONArray("weekHourMatrix"))
                AnnualActivityHeatmap(
                    yearLengthDays = hmObj.optInt("yearLengthDays", 365),
                    firstDayOfWeekIso = hmObj.optInt("firstDayOfWeekIso", 1),
                    dailyCounts = intListFrom(hmObj.optJSONArray("dailyCounts")),
                    maxDailyCount = hmObj.optInt("maxDailyCount", 0),
                    peakDayOfYear = hmObj.optInt("peakDayOfYear", 0),
                    longestStreakStartDayOfYear = hmObj.optInt("longestStreakStartDayOfYear", 0),
                    longestStreakEndDayOfYear = hmObj.optInt("longestStreakEndDayOfYear", 0),
                    weekdayCounts = if (wd.size == 7) wd else List(7) { 0 },
                    hourCounts = if (hr.size == 24) hr else List(24) { 0 },
                    weekHourMatrix = if (mat.size == 168) mat else List(168) { 0 },
                    peakWeekday = hmObj.optInt("peakWeekday", 0),
                    peakHour = hmObj.optInt("peakHour", -1),
                    peakTimeSlotLabel = hmObj.optString("peakTimeSlotLabel", ""),
                )
            }

            val seasons = ArrayList<AnnualSeasonStat>()
            val sArr = root.optJSONArray("seasons")
            if (sArr != null) {
                for (i in 0 until sArr.length()) {
                    val o = sArr.optJSONObject(i) ?: continue
                    seasons.add(
                        AnnualSeasonStat(
                            seasonId = o.optInt("seasonId", i + 1),
                            label = o.optString("label", ""),
                            monthsDesc = o.optString("monthsDesc", ""),
                            totalCount = o.optInt("totalCount", 0),
                            topType = o.optInt("topType", 0),
                            peakDayLabel = o.optString("peakDayLabel", ""),
                            peakDayCount = o.optInt("peakDayCount", 0),
                        )
                    )
                }
            }

            val wObj = root.optJSONObject("works")
            val works = if (wObj == null) {
                AnnualWorksSummary.EMPTY
            } else {
                val artists = ArrayList<AnnualEntityStat>()
                val aArr = wObj.optJSONArray("topArtists")
                if (aArr != null) {
                    for (i in 0 until aArr.length()) {
                        val o = aArr.optJSONObject(i) ?: continue
                        artists.add(
                            AnnualEntityStat(
                                key = o.optString("key", ""),
                                name = o.optString("name", ""),
                                artistId = o.optLong("artistId", 0L),
                                count = o.optInt("count", 0),
                                approvedCount = o.optInt("approvedCount", 0),
                                avatarUrl = o.optString("avatarUrl", ""),
                            )
                        )
                    }
                }
                val topWorks = workListFromJson(wObj.optJSONArray("topWorks"))
                val topAlbums = workListFromJson(wObj.optJSONArray("topAlbums")).ifEmpty {
                    topWorks.filter {
                        it.primaryType == NetEaseWikiClient.TYPE_ALBUM ||
                            it.primaryType == NetEaseWikiClient.TYPE_ALBUM_SUPPLEMENT
                    }
                }
                val topSongs = workListFromJson(wObj.optJSONArray("topSongs")).ifEmpty {
                    topWorks.filter { it.primaryType == NetEaseWikiClient.TYPE_SONG }
                }
                val worksWall = workListFromJson(wObj.optJSONArray("worksWall")).ifEmpty { topWorks }
                AnnualWorksSummary(
                    topArtists = artists,
                    topWorks = topWorks,
                    repeatedWorkCount = wObj.optInt("repeatedWorkCount", 0),
                    topAlbums = topAlbums,
                    topSongs = topSongs,
                    worksWall = worksWall,
                )
            }

            val pObj = root.optJSONObject("persona")
            val persona = if (pObj == null) {
                AnnualPersonaProfile.EMPTY
            } else {
                val evs = ArrayList<AnnualPersonaEvidence>()
                val eArr = pObj.optJSONArray("evidences")
                if (eArr != null) {
                    for (i in 0 until eArr.length()) {
                        val o = eArr.optJSONObject(i) ?: continue
                        evs.add(
                            AnnualPersonaEvidence(
                                label = o.optString("label", ""),
                                actualText = o.optString("actualText", ""),
                                ruleText = o.optString("ruleText", ""),
                                matched = o.optBoolean("matched", false),
                            )
                        )
                    }
                }
                AnnualPersonaProfile(
                    primaryTitle = pObj.optString("primaryTitle", ""),
                    rhythmTag = pObj.optString("rhythmTag", ""),
                    summary = pObj.optString("summary", ""),
                    meetsThreshold = pObj.optBoolean("meetsThreshold", false),
                    sampleCount = pObj.optInt("sampleCount", 0),
                    minSampleThreshold = pObj.optInt("minSampleThreshold", AnnualPersonaProfile.DEFAULT_MIN_SAMPLE),
                    evidences = evs,
                )
            }

            return AnnualReportSnapshot(
                schemaVersion = schema,
                year = year,
                userId = root.optLong("userId", 0L),
                nickname = root.optString("nickname", ""),
                currentLevel = root.optInt("currentLevel", 0),
                currentLevelDesc = root.optString("currentLevelDesc", ""),
                zoneId = zoneId,
                rangeStartMillis = root.optLong("rangeStartMillis", 0L),
                rangeEndMillis = root.optLong("rangeEndMillis", 0L),
                generatedAtMillis = root.optLong("generatedAtMillis", 0L),
                isFinalEdition = root.optBoolean("isFinalEdition", false),
                totalContributions = root.optInt("totalContributions", 0),
                audit = audit,
                typeDistribution = typeDist,
                monthlyStats = monthly,
                activeDaysCount = root.optInt("activeDaysCount", 0),
                longestStreakDays = root.optInt("longestStreakDays", 0),
                peakDayLabel = root.optString("peakDayLabel", ""),
                peakDayCount = root.optInt("peakDayCount", 0),
                peakMonth = root.optInt("peakMonth", 0),
                peakMonthCount = root.optInt("peakMonthCount", 0),
                firstContribution = highlightFromJson(root.optJSONObject("firstContribution")),
                latestContribution = highlightFromJson(root.optJSONObject("latestContribution")),
                milestones = milestones,
                points = points,
                completeness = completeness,
                personaTitle = root.optString("personaTitle", ""),
                personaSummary = root.optString("personaSummary", ""),
                heatmap = heatmap,
                seasons = seasons,
                works = works,
                persona = persona,
            )
        }
    }
}
