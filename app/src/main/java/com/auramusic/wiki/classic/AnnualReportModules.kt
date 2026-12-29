package com.auramusic.wiki.classic

import org.json.JSONArray
import org.json.JSONObject

/**
 * 云小编年度共建报告 — 用户可选模块编排与注册表系统。
 *
 * 架构原则：
 * 1. 轻量静态注册表，不做过度抽象的插件框架；
 * 2. 严格区分四种数据状态：AVAILABLE（可用）/ EMPTY（确实为空）/ UNAVAILABLE（接口不支持）/ ERROR（加载失败）；
 * 3. 必备主线（封面、年度总览、分享与结束）锁定开启，保证故事起承转合完整；
 * 4. 故事层将同主题细粒度开关智能合并成页（防空洞），分享层映射为独立积木块供自由搭配；
 * 5. 配置按 `(userId, year)` 严格隔离，支持 JSON Schema 向前/向后兼容升级。
 */

/** 模块所属分组（用于 COUI 分组卡片编排面板）。 */
enum class AnnualModuleGroup(val title: String, val subtitle: String) {
    CORE("必备主线", "维持年度故事的开场、核心与收藏收尾，不可全部关闭"),
    CONTRIBUTION("共建故事模块", "自由勾选你想回顾的曲库足迹、时间节奏与代表作品"),
    POINTS_COMMUNITY("积分与权益模块", "基于年度带时间戳积分流水生成的获得、消耗与流向回顾"),
}

/** 严格四态可用性：绝不把 ERROR 或 UNAVAILABLE 伪装成 EMPTY。 */
enum class AnnualModuleAvailability(val badgeLabel: String) {
    AVAILABLE("可用"),
    EMPTY("本年暂无"),
    UNAVAILABLE("暂不支持"),
    ERROR("加载失败"),
}

/** 三种报告编排预设。 */
enum class AnnualReportPreset(val wireId: String, val label: String, val desc: String) {
    FULL("full", "完整回顾", "展示全部有真实数据的故事模块"),
    COMPACT("compact", "精简分享", "聚焦最有记忆点的核心篇章"),
    CUSTOM("custom", "自定义", "按你的偏好自由组合展示模块");

    companion object {
        fun fromWireId(raw: String?): AnnualReportPreset =
            entries.firstOrNull { it.wireId == raw } ?: FULL
    }
}

/** 分享卡片可选积木块（与故事模块联动，支持在分享工坊自由增删组合）。 */
enum class AnnualShareBlockId(
    val wireId: String,
    val label: String,
) {
    HERO_SUMMARY("hero_summary", "核心数字"),
    MONTHLY_WAVEFORM("monthly_waveform", "12月波形"),
    HEATMAP_365("heatmap_365", "365热力图"),
    FOUR_SEASONS("four_seasons", "四季画像"),
    DOMAIN_VINYL("domain_vinyl", "贡献领域"),
    FEATURED_WORKS("featured_works", "代表作品"),
    WORK_WALL("work_wall", "年度作品墙"),
    AUDIT_SUMMARY("audit_summary", "审核成果"),
    ANNUAL_REJECTION_INSIGHTS("annual_rejection_insights", "已归档审核通知"),
    MILESTONES("milestones", "里程碑"),
    POINTS_JOURNEY("points_journey", "积分流水");

    companion object {
        fun fromWireId(raw: String?): AnnualShareBlockId? =
            entries.firstOrNull { it.wireId == raw }
    }
}

/** 全部年度报告故事模块标识（保持推荐叙事顺序）。 */
enum class AnnualModuleId(
    val wireId: String,
    val group: AnnualModuleGroup,
    val required: Boolean,
    val title: String,
    val description: String,
    val linkedShareBlock: AnnualShareBlockId? = null,
) {
    // 必备主线
    COVER(
        wireId = "cover",
        group = AnnualModuleGroup.CORE,
        required = true,
        title = "年度封面",
        description = "数据驱动星轨年轮、年份主标题与时区口径",
    ),
    OVERVIEW(
        wireId = "overview",
        group = AnnualModuleGroup.CORE,
        required = true,
        title = "年度总览",
        description = "年度共建总量、活跃天数、最长连续与首笔足迹",
        linkedShareBlock = AnnualShareBlockId.HERO_SUMMARY,
    ),
    SHARE_FINALE(
        wireId = "share_finale",
        group = AnnualModuleGroup.CORE,
        required = true,
        title = "分享与结束",
        description = "同源高清纪念卡生成、画幅主题切换与 CSV 明细导出",
    ),

    // 共建故事模块
    PERSONA_IDENTITY(
        wireId = "persona_identity",
        group = AnnualModuleGroup.CONTRIBUTION,
        required = false,
        title = "个人共建身份",
        description = "基于公开规则生成的双维度共建人格与判定依据",
    ),
    HEATMAP_365(
        wireId = "heatmap_365",
        group = AnnualModuleGroup.CONTRIBUTION,
        required = false,
        title = "365 天贡献日历",
        description = "全年每日贡献热力图、最长连续区间与最高产日标记",
        linkedShareBlock = AnnualShareBlockId.HEATMAP_365,
    ),
    DOMAIN_DISTRIBUTION(
        wireId = "domain_distribution",
        group = AnnualModuleGroup.CONTRIBUTION,
        required = false,
        title = "贡献领域分布",
        description = "黑胶同心唱片环与各官方曲库共建方向占比",
        linkedShareBlock = AnnualShareBlockId.DOMAIN_VINYL,
    ),
    MONTHLY_TRAJECTORY(
        wireId = "monthly_trajectory",
        group = AnnualModuleGroup.CONTRIBUTION,
        required = false,
        title = "12 个月活动轨迹",
        description = "全年 12 个月共建波形趋势与峰值月份钻取",
        linkedShareBlock = AnnualShareBlockId.MONTHLY_WAVEFORM,
    ),
    FOUR_SEASONS(
        wireId = "four_seasons",
        group = AnnualModuleGroup.CONTRIBUTION,
        required = false,
        title = "四季共建画像",
        description = "自然年春夏秋冬四季度产出节奏与主打领域",
        linkedShareBlock = AnnualShareBlockId.FOUR_SEASONS,
    ),
    WEEK_HOUR_RHYTHM(
        wireId = "week_hour_rhythm",
        group = AnnualModuleGroup.CONTRIBUTION,
        required = false,
        title = "星期与 24 小时分布",
        description = "7×24 时段热力矩阵与最活跃星期/时间段",
    ),
    FEATURED_ARTISTS(
        wireId = "featured_artists",
        group = AnnualModuleGroup.CONTRIBUTION,
        required = false,
        title = "年度共建音乐人",
        description = "年度共建次数最多的音乐人（非听歌播放榜单）",
        linkedShareBlock = AnnualShareBlockId.FEATURED_WORKS,
    ),
    FEATURED_WORKS(
        wireId = "featured_works",
        group = AnnualModuleGroup.CONTRIBUTION,
        required = false,
        title = "年度代表作品",
        description = "年度反复修缮的代表歌曲与专辑（按真实共建次数）",
        linkedShareBlock = AnnualShareBlockId.FEATURED_WORKS,
    ),
    WORKS_WALL(
        wireId = "works_wall",
        group = AnnualModuleGroup.CONTRIBUTION,
        required = false,
        title = "年度作品墙",
        description = "以真实作品封面呈现年度共建图谱，点击直达贡献明细",
        linkedShareBlock = AnnualShareBlockId.WORK_WALL,
    ),
    AUDIT_OUTCOMES(
        wireId = "audit_outcomes",
        group = AnnualModuleGroup.CONTRIBUTION,
        required = false,
        title = "审核成果",
        description = "220° 采纳率仪表盘、完整闭合状态统计与云贝汇总",
        linkedShareBlock = AnnualShareBlockId.AUDIT_SUMMARY,
    ),
    MILESTONES(
        wireId = "milestones",
        group = AnnualModuleGroup.CONTRIBUTION,
        required = false,
        title = "个人共建里程碑",
        description = "沿年度真实足迹串联的星标成就路线图",
        linkedShareBlock = AnnualShareBlockId.MILESTONES,
    ),

    // 积分与权益模块
    POINTS_JOURNEY(
        wireId = "points_journey",
        group = AnnualModuleGroup.POINTS_COMMUNITY,
        required = false,
        title = "年度积分旅程",
        description = "年度真实带时间戳积分流水的获得、消耗与 Sankey 流向",
        linkedShareBlock = AnnualShareBlockId.POINTS_JOURNEY,
    );

    companion object {
        val CORE_IDS: Set<AnnualModuleId> = entries.filter { it.required }.toSet()

        val COMPACT_PRESET_IDS: Set<AnnualModuleId> = setOf(
            COVER,
            PERSONA_IDENTITY,
            OVERVIEW,
            DOMAIN_DISTRIBUTION,
            MONTHLY_TRAJECTORY,
            MILESTONES,
            SHARE_FINALE,
        )

        val FULL_DEFAULT_IDS: Set<AnnualModuleId> = entries.toSet()

        fun fromWireId(raw: String?): AnnualModuleId? =
            entries.firstOrNull { it.wireId == raw }
    }
}

/** 单个模块经真实数据评估后的运行时描述符（驱动编排 UI、动态故事与无障碍描述）。 */
data class AnnualReportStoryModule(
    val id: AnnualModuleId,
    val availability: AnnualModuleAvailability,
    val selected: Boolean,
    val dataSummary: String,
    val unavailableReason: String = "",
    val supportsYear: Boolean = true,
) {
    val canToggle: Boolean
        get() = !id.required && availability == AnnualModuleAvailability.AVAILABLE

    val isEffectivelyEnabled: Boolean
        get() = when {
            id.required -> true
            availability != AnnualModuleAvailability.AVAILABLE -> false
            else -> selected
        }

    val accessibilityDescription: String
        get() = buildString {
            append(id.title)
            append("，")
            append(availability.badgeLabel)
            if (dataSummary.isNotEmpty()) {
                append("，")
                append(dataSummary)
            }
            if (unavailableReason.isNotEmpty()) {
                append("，")
                append(unavailableReason)
            }
            append("，")
            append(if (isEffectivelyEnabled) "已启用" else "未启用")
        }
}

/**
 * 账号与年份隔离的年报编排配置模型（支持 JSON 持久化与 Schema 升级迁移）。
 */
data class AnnualReportModuleConfig(
    val schemaVersion: Int = CURRENT_SCHEMA_VERSION,
    val userId: Long,
    val year: Int,
    val preset: AnnualReportPreset = AnnualReportPreset.FULL,
    val selectedModuleIds: Set<AnnualModuleId> = AnnualModuleId.FULL_DEFAULT_IDS,
    val shareBlockIds: Set<AnnualShareBlockId> = emptySet(),
    val moduleOrder: List<AnnualModuleId> = emptyList(),
    val lastUpdatedAt: Long = System.currentTimeMillis(),
) {
    /** 校验并保证必备主线恒定开启。 */
    fun normalized(): AnnualReportModuleConfig {
        val safeModules = selectedModuleIds + AnnualModuleId.CORE_IDS
        return copy(
            schemaVersion = CURRENT_SCHEMA_VERSION,
            selectedModuleIds = safeModules,
        )
    }

    fun isModuleSelected(id: AnnualModuleId): Boolean =
        id.required || id in selectedModuleIds

    fun toJson(): JSONObject = JSONObject().apply {
        put("schemaVersion", CURRENT_SCHEMA_VERSION)
        put("userId", userId)
        put("year", year)
        put("preset", preset.wireId)
        put("selectedModuleIds", JSONArray().apply {
            for (id in (selectedModuleIds + AnnualModuleId.CORE_IDS)) {
                put(id.wireId)
            }
        })
        put("shareBlockIds", JSONArray().apply {
            for (b in shareBlockIds) {
                put(b.wireId)
            }
        })
        if (moduleOrder.isNotEmpty()) {
            put("moduleOrder", JSONArray().apply {
                for (id in moduleOrder) {
                    put(id.wireId)
                }
            })
        }
        put("lastUpdatedAt", lastUpdatedAt)
    }

    companion object {
        const val CURRENT_SCHEMA_VERSION = 1

        fun defaultFor(
            userId: Long,
            year: Int,
            preset: AnnualReportPreset = AnnualReportPreset.FULL,
            nowMillis: Long = System.currentTimeMillis(),
        ): AnnualReportModuleConfig {
            val baseModules = when (preset) {
                AnnualReportPreset.FULL -> AnnualModuleId.FULL_DEFAULT_IDS
                AnnualReportPreset.COMPACT -> AnnualModuleId.COMPACT_PRESET_IDS
                AnnualReportPreset.CUSTOM -> AnnualModuleId.FULL_DEFAULT_IDS
            }
            return AnnualReportModuleConfig(
                schemaVersion = CURRENT_SCHEMA_VERSION,
                userId = userId,
                year = year,
                preset = preset,
                selectedModuleIds = baseModules,
                shareBlockIds = emptySet(),
                moduleOrder = emptyList(),
                lastUpdatedAt = nowMillis,
            ).normalized()
        }

        fun fromJson(root: JSONObject?): AnnualReportModuleConfig? {
            if (root == null) return null
            val schema = root.optInt("schemaVersion", 0)
            if (schema <= 0) return null
            val userId = root.optLong("userId", 0L)
            val year = root.optInt("year", 0)
            if (year <= 0) return null

            val preset = AnnualReportPreset.fromWireId(root.optString("preset", AnnualReportPreset.FULL.wireId))
            val modules = LinkedHashSet<AnnualModuleId>()
            val mArr = root.optJSONArray("selectedModuleIds")
            if (mArr != null) {
                for (i in 0 until mArr.length()) {
                    AnnualModuleId.fromWireId(mArr.optString(i, ""))?.let { modules.add(it) }
                }
            }
            if (modules.isEmpty()) {
                modules.addAll(AnnualModuleId.FULL_DEFAULT_IDS)
            }

            val shareBlocks = LinkedHashSet<AnnualShareBlockId>()
            val sArr = root.optJSONArray("shareBlockIds")
            if (sArr != null) {
                for (i in 0 until sArr.length()) {
                    AnnualShareBlockId.fromWireId(sArr.optString(i, ""))?.let { shareBlocks.add(it) }
                }
            }

            val order = ArrayList<AnnualModuleId>()
            val oArr = root.optJSONArray("moduleOrder")
            if (oArr != null) {
                for (i in 0 until oArr.length()) {
                    AnnualModuleId.fromWireId(oArr.optString(i, ""))?.let { order.add(it) }
                }
            }

            return AnnualReportModuleConfig(
                schemaVersion = CURRENT_SCHEMA_VERSION,
                userId = userId,
                year = year,
                preset = preset,
                selectedModuleIds = modules,
                shareBlockIds = shareBlocks,
                moduleOrder = order,
                lastUpdatedAt = root.optLong("lastUpdatedAt", 0L),
            ).normalized()
        }
    }
}

/**
 * 纯逻辑模块评估器与动态故事编排器（无 Android 依赖，可直接在 JVM 单元测试）。
 */
object AnnualReportModuleRegistry {

    /**
     * 结合真实快照数据与当前配置，逐项判定全部模块的四态可用性与展示摘要。
     */
    fun evaluateModules(
        snapshot: AnnualReportSnapshot,
        config: AnnualReportModuleConfig,
    ): List<AnnualReportStoryModule> {
        val safeConfig = config.normalized()
        val hasContrib = snapshot.totalContributions > 0

        return AnnualModuleId.entries.map { id ->
            val selected = safeConfig.isModuleSelected(id)
            when (id) {
                AnnualModuleId.COVER -> AnnualReportStoryModule(
                    id = id,
                    availability = AnnualModuleAvailability.AVAILABLE,
                    selected = true,
                    dataSummary = "${snapshot.year} 年度封面",
                )

                AnnualModuleId.OVERVIEW -> AnnualReportStoryModule(
                    id = id,
                    availability = AnnualModuleAvailability.AVAILABLE,
                    selected = true,
                    dataSummary = if (hasContrib) {
                        "${snapshot.totalContributions} 条共建 · ${snapshot.activeDaysCount} 个活跃日"
                    } else {
                        "本年暂无曲库贡献记录"
                    },
                )

                AnnualModuleId.SHARE_FINALE -> AnnualReportStoryModule(
                    id = id,
                    availability = AnnualModuleAvailability.AVAILABLE,
                    selected = true,
                    dataSummary = "高清 PNG 分享卡与 CSV 导出",
                )

                AnnualModuleId.PERSONA_IDENTITY -> if (hasContrib) {
                    AnnualReportStoryModule(
                        id = id,
                        availability = AnnualModuleAvailability.AVAILABLE,
                        selected = selected,
                        dataSummary = snapshot.persona.combinedTitle.ifEmpty { snapshot.personaTitle },
                    )
                } else {
                    AnnualReportStoryModule(
                        id = id,
                        availability = AnnualModuleAvailability.EMPTY,
                        selected = false,
                        dataSummary = "",
                        unavailableReason = "本年暂无共建记录，不生成共建人格标签",
                    )
                }

                AnnualModuleId.HEATMAP_365 -> if (hasContrib) {
                    AnnualReportStoryModule(
                        id = id,
                        availability = AnnualModuleAvailability.AVAILABLE,
                        selected = selected,
                        dataSummary = "活跃 ${snapshot.activeDaysCount} 天 · 最长连续 ${snapshot.longestStreakDays} 天",
                    )
                } else {
                    AnnualReportStoryModule(
                        id = id,
                        availability = AnnualModuleAvailability.EMPTY,
                        selected = false,
                        dataSummary = "",
                        unavailableReason = "本年暂无每日提交记录",
                    )
                }

                AnnualModuleId.DOMAIN_DISTRIBUTION -> if (hasContrib && snapshot.typeDistribution.isNotEmpty()) {
                    val top = snapshot.typeDistribution.firstOrNull { it.type != 0 }
                    val topLabel = top?.let { AnnualReportAggregator.typeDisplayName(it.type) } ?: "曲库共建"
                    AnnualReportStoryModule(
                        id = id,
                        availability = AnnualModuleAvailability.AVAILABLE,
                        selected = selected,
                        dataSummary = "主攻「$topLabel」· ${snapshot.knownDomainCount} 类领域",
                    )
                } else {
                    AnnualReportStoryModule(
                        id = id,
                        availability = AnnualModuleAvailability.EMPTY,
                        selected = false,
                        dataSummary = "",
                        unavailableReason = "本年暂无领域分类数据",
                    )
                }

                AnnualModuleId.MONTHLY_TRAJECTORY -> if (hasContrib) {
                    val activeMonths = snapshot.monthlyStats.count { it.totalCount > 0 }
                    AnnualReportStoryModule(
                        id = id,
                        availability = AnnualModuleAvailability.AVAILABLE,
                        selected = selected,
                        dataSummary = "活跃 $activeMonths 个月 · 峰值 ${snapshot.peakMonth} 月",
                    )
                } else {
                    AnnualReportStoryModule(
                        id = id,
                        availability = AnnualModuleAvailability.EMPTY,
                        selected = false,
                        dataSummary = "",
                        unavailableReason = "本年暂无月度贡献记录",
                    )
                }

                AnnualModuleId.FOUR_SEASONS -> if (hasContrib && snapshot.seasons.size == 4) {
                    val topSeason = snapshot.seasons.maxByOrNull { it.totalCount }
                    AnnualReportStoryModule(
                        id = id,
                        availability = AnnualModuleAvailability.AVAILABLE,
                        selected = selected,
                        dataSummary = topSeason?.let { "${it.label}季最高产（${it.totalCount} 条）" } ?: "四季分布",
                    )
                } else {
                    AnnualReportStoryModule(
                        id = id,
                        availability = AnnualModuleAvailability.EMPTY,
                        selected = false,
                        dataSummary = "",
                        unavailableReason = "本年暂无四季产出数据",
                    )
                }

                AnnualModuleId.WEEK_HOUR_RHYTHM -> if (hasContrib && snapshot.heatmap.peakWeekday > 0) {
                    AnnualReportStoryModule(
                        id = id,
                        availability = AnnualModuleAvailability.AVAILABLE,
                        selected = selected,
                        dataSummary = "${AnnualReportAggregator.weekdayLabel(snapshot.heatmap.peakWeekday)} · ${snapshot.heatmap.peakTimeSlotLabel}",
                    )
                } else {
                    AnnualReportStoryModule(
                        id = id,
                        availability = AnnualModuleAvailability.EMPTY,
                        selected = false,
                        dataSummary = "",
                        unavailableReason = "本年暂无时段分布数据",
                    )
                }

                AnnualModuleId.FEATURED_ARTISTS -> if (snapshot.works.topArtists.isNotEmpty()) {
                    val top = snapshot.works.topArtists.first()
                    AnnualReportStoryModule(
                        id = id,
                        availability = AnnualModuleAvailability.AVAILABLE,
                        selected = selected,
                        dataSummary = "「${top.name}」共建 ${top.count} 次",
                    )
                } else {
                    AnnualReportStoryModule(
                        id = id,
                        availability = AnnualModuleAvailability.EMPTY,
                        selected = false,
                        dataSummary = "",
                        unavailableReason = "本年暂无共建达 ${AnnualReportAggregator.MIN_FEATURED_ARTIST_COUNT} 次以上的代表音乐人记录",
                    )
                }

                AnnualModuleId.FEATURED_WORKS -> if (snapshot.works.topWorks.isNotEmpty()) {
                    val top = snapshot.works.topWorks.first()
                    AnnualReportStoryModule(
                        id = id,
                        availability = AnnualModuleAvailability.AVAILABLE,
                        selected = selected,
                        dataSummary = "「${top.name}」等 ${snapshot.works.topWorks.size} 项作品",
                    )
                } else {
                    AnnualReportStoryModule(
                        id = id,
                        availability = AnnualModuleAvailability.EMPTY,
                        selected = false,
                        dataSummary = "",
                        unavailableReason = "本年暂无可归类的代表性作品记录",
                    )
                }

                AnnualModuleId.WORKS_WALL -> if (snapshot.works.worksWall.size >= 2) {
                    val coverCount = snapshot.works.worksWall.count { it.coverUrl.isNotBlank() }
                    val summaryText = if (coverCount > 0) {
                        "共 ${snapshot.works.worksWall.size} 项作品 · $coverCount 张真实封面"
                    } else {
                        "共 ${snapshot.works.worksWall.size} 项作品（无封面时自动降级展示）"
                    }
                    AnnualReportStoryModule(
                        id = id,
                        availability = AnnualModuleAvailability.AVAILABLE,
                        selected = selected,
                        dataSummary = summaryText,
                    )
                } else {
                    AnnualReportStoryModule(
                        id = id,
                        availability = AnnualModuleAvailability.EMPTY,
                        selected = false,
                        dataSummary = "",
                        unavailableReason = "本年可展示作品少于 2 项，暂不生成作品墙",
                    )
                }

                AnnualModuleId.AUDIT_OUTCOMES -> if (hasContrib) {
                    val rate = AnnualReportAggregator.formatRatePercent(snapshot.audit.effectiveApprovalRate)
                    AnnualReportStoryModule(
                        id = id,
                        availability = AnnualModuleAvailability.AVAILABLE,
                        selected = selected,
                        dataSummary = "已审 ${snapshot.audit.auditedCount} 条 · 采纳率 $rate",
                    )
                } else {
                    AnnualReportStoryModule(
                        id = id,
                        availability = AnnualModuleAvailability.EMPTY,
                        selected = false,
                        dataSummary = "",
                        unavailableReason = "本年暂无审核记录",
                    )
                }

                AnnualModuleId.MILESTONES -> if (snapshot.milestones.isNotEmpty()) {
                    AnnualReportStoryModule(
                        id = id,
                        availability = AnnualModuleAvailability.AVAILABLE,
                        selected = selected,
                        dataSummary = "已点亮 ${snapshot.milestones.size} 枚真实成就",
                    )
                } else {
                    AnnualReportStoryModule(
                        id = id,
                        availability = AnnualModuleAvailability.EMPTY,
                        selected = false,
                        dataSummary = "",
                        unavailableReason = "本年尚未达成可记录的里程碑",
                    )
                }

                AnnualModuleId.POINTS_JOURNEY -> when {
                    !snapshot.completeness.pointsOk -> AnnualReportStoryModule(
                        id = id,
                        availability = AnnualModuleAvailability.ERROR,
                        selected = false,
                        dataSummary = "",
                        unavailableReason = "积分流水接口本次加载失败，可刷新重试",
                    )

                    !snapshot.points.available || snapshot.points.recordCount <= 0 -> AnnualReportStoryModule(
                        id = id,
                        availability = AnnualModuleAvailability.EMPTY,
                        selected = false,
                        dataSummary = "",
                        unavailableReason = "本年暂无带时间戳的积分流水记录",
                    )

                    else -> AnnualReportStoryModule(
                        id = id,
                        availability = AnnualModuleAvailability.AVAILABLE,
                        selected = selected,
                        dataSummary = "+${snapshot.points.earnedPoints} / -${snapshot.points.spentPoints}（${snapshot.points.recordCount} 条）",
                    )
                }
            }
        }
    }

    /**
     * 依据用户模块配置与真实可用性，动态生成当前应该渲染的故事页面序列。
     * 隐藏或不可用的模块完全不占位；必备主线（封面、总览、分享）保持结构完整。
     */
    fun buildStoryPages(
        snapshot: AnnualReportSnapshot,
        config: AnnualReportModuleConfig,
    ): List<AnnualStoryPage> {
        val evaluated = evaluateModules(snapshot, config).associateBy { it.id }
        fun on(id: AnnualModuleId): Boolean = evaluated[id]?.isEffectivelyEnabled == true

        val pages = ArrayList<AnnualStoryPage>(9)
        pages.add(AnnualStoryPage.COVER)

        // 年度总览为必备主线（0 贡献时仍展示优雅空态引导，避免主线缺失）
        pages.add(AnnualStoryPage.OVERVIEW)

        if (on(AnnualModuleId.DOMAIN_DISTRIBUTION)) {
            pages.add(AnnualStoryPage.DOMAIN_DISTRIBUTION)
        }
        if (on(AnnualModuleId.MONTHLY_TRAJECTORY) || on(AnnualModuleId.FOUR_SEASONS) || on(AnnualModuleId.WEEK_HOUR_RHYTHM)) {
            pages.add(AnnualStoryPage.MONTHLY_TRAJECTORY)
        }
        if (on(AnnualModuleId.FEATURED_ARTISTS) || on(AnnualModuleId.FEATURED_WORKS) || on(AnnualModuleId.WORKS_WALL)) {
            pages.add(AnnualStoryPage.FEATURED_WORKS)
        }
        if (on(AnnualModuleId.AUDIT_OUTCOMES)) {
            pages.add(AnnualStoryPage.AUDIT_OUTCOMES)
        }
        if (on(AnnualModuleId.MILESTONES)) {
            pages.add(AnnualStoryPage.MILESTONES)
        }
        if (on(AnnualModuleId.POINTS_JOURNEY)) {
            pages.add(AnnualStoryPage.POINTS_AND_BENEFITS)
        }

        pages.add(AnnualStoryPage.SHARE_FINALE)
        return pages
    }

    /** 返回当前数据下可用于分享工坊勾选的全部积木块列表（不含空/不可用项）。 */
    fun availableShareBlocks(
        snapshot: AnnualReportSnapshot,
        rejectionInsights: AnnualRejectionInsights.InsightsSummary? = null,
    ): List<AnnualShareBlockId> = buildList {
        add(AnnualShareBlockId.HERO_SUMMARY)
        if (snapshot.totalContributions > 0) {
            add(AnnualShareBlockId.MONTHLY_WAVEFORM)
            add(AnnualShareBlockId.HEATMAP_365)
            if (snapshot.seasons.size == 4) add(AnnualShareBlockId.FOUR_SEASONS)
            if (snapshot.typeDistribution.any { it.type != 0 }) add(AnnualShareBlockId.DOMAIN_VINYL)
            if (snapshot.works.hasNotableWorks) add(AnnualShareBlockId.FEATURED_WORKS)
            if (snapshot.works.worksWall.isNotEmpty()) add(AnnualShareBlockId.WORK_WALL)
            add(AnnualShareBlockId.AUDIT_SUMMARY)
        }
        if (rejectionInsights?.hasRenderableData == true) {
            add(AnnualShareBlockId.ANNUAL_REJECTION_INSIGHTS)
        }
        if (snapshot.milestones.isNotEmpty()) {
            add(AnnualShareBlockId.MILESTONES)
        }
        if (snapshot.points.available && snapshot.points.recordCount > 0) {
            add(AnnualShareBlockId.POINTS_JOURNEY)
        }
    }

    /** 分享工坊内容模块分类（供视觉目录分层展示）。 */
    enum class ShareBlockCategory(val label: String) {
        OVERVIEW("年度概览"),
        ARCHIVE("音乐档案"),
        GROWTH("成长记录"),
        OTHER("其他记录"),
    }

    /** 模块数据可用状态（明确展示，避免用户误以为切换失败）。 */
    enum class ShareBlockStatus(val badge: String) {
        AVAILABLE("可用"),
        PARTIAL("部分数据"),
        EMPTY("暂无数据"),
        UNAVAILABLE("不可用"),
    }

    fun categoryOf(block: AnnualShareBlockId): ShareBlockCategory = when (block) {
        AnnualShareBlockId.HERO_SUMMARY,
        AnnualShareBlockId.MONTHLY_WAVEFORM,
        AnnualShareBlockId.HEATMAP_365,
        AnnualShareBlockId.FOUR_SEASONS -> ShareBlockCategory.OVERVIEW

        AnnualShareBlockId.DOMAIN_VINYL,
        AnnualShareBlockId.FEATURED_WORKS,
        AnnualShareBlockId.WORK_WALL -> ShareBlockCategory.ARCHIVE

        AnnualShareBlockId.AUDIT_SUMMARY,
        AnnualShareBlockId.POINTS_JOURNEY,
        AnnualShareBlockId.MILESTONES -> ShareBlockCategory.GROWTH

        AnnualShareBlockId.ANNUAL_REJECTION_INSIGHTS -> ShareBlockCategory.OTHER
    }

    fun shareBlockStatus(
        block: AnnualShareBlockId,
        snapshot: AnnualReportSnapshot,
        rejectionInsights: AnnualRejectionInsights.InsightsSummary? = null,
    ): ShareBlockStatus = when (block) {
        AnnualShareBlockId.HERO_SUMMARY ->
            if (snapshot.totalContributions > 0) ShareBlockStatus.AVAILABLE else ShareBlockStatus.EMPTY
        AnnualShareBlockId.MONTHLY_WAVEFORM ->
            if (snapshot.totalContributions > 0) ShareBlockStatus.AVAILABLE else ShareBlockStatus.EMPTY
        AnnualShareBlockId.HEATMAP_365 ->
            if (snapshot.totalContributions > 0) ShareBlockStatus.AVAILABLE else ShareBlockStatus.EMPTY
        AnnualShareBlockId.FOUR_SEASONS ->
            if (snapshot.totalContributions > 0 && snapshot.seasons.size == 4) ShareBlockStatus.AVAILABLE else ShareBlockStatus.EMPTY
        AnnualShareBlockId.DOMAIN_VINYL ->
            if (snapshot.typeDistribution.any { it.type != 0 }) ShareBlockStatus.AVAILABLE else ShareBlockStatus.EMPTY
        AnnualShareBlockId.FEATURED_WORKS ->
            if (snapshot.works.hasNotableWorks) ShareBlockStatus.AVAILABLE else ShareBlockStatus.EMPTY
        AnnualShareBlockId.WORK_WALL ->
            if (snapshot.works.worksWall.isNotEmpty()) ShareBlockStatus.AVAILABLE else ShareBlockStatus.EMPTY
        AnnualShareBlockId.AUDIT_SUMMARY ->
            if (snapshot.totalContributions > 0) ShareBlockStatus.AVAILABLE else ShareBlockStatus.EMPTY
        AnnualShareBlockId.MILESTONES ->
            if (snapshot.milestones.isNotEmpty()) ShareBlockStatus.AVAILABLE else ShareBlockStatus.EMPTY
        AnnualShareBlockId.POINTS_JOURNEY -> when {
            !snapshot.points.available -> ShareBlockStatus.UNAVAILABLE
            snapshot.points.recordCount <= 0 -> ShareBlockStatus.EMPTY
            snapshot.points.truncated -> ShareBlockStatus.PARTIAL
            else -> ShareBlockStatus.AVAILABLE
        }
        AnnualShareBlockId.ANNUAL_REJECTION_INSIGHTS -> when {
            rejectionInsights == null -> ShareBlockStatus.UNAVAILABLE
            !rejectionInsights.hasRenderableData -> ShareBlockStatus.EMPTY
            else -> ShareBlockStatus.PARTIAL
        }
    }

    /** 各分享画幅的推荐默认积木组合（自动跳过无数据项）。 */
    fun defaultShareBlocksForFormat(
        format: AnnualShareCardFormat,
        snapshot: AnnualReportSnapshot,
    ): List<AnnualShareBlockId> {
        val avail = availableShareBlocks(snapshot).toSet()
        val desired = when (format) {
            AnnualShareCardFormat.STORY_9_16 -> listOf(
                AnnualShareBlockId.HERO_SUMMARY,
                AnnualShareBlockId.MONTHLY_WAVEFORM,
                AnnualShareBlockId.MILESTONES,
                AnnualShareBlockId.POINTS_JOURNEY,
            )

            AnnualShareCardFormat.SQUARE_1_1 -> listOf(
                AnnualShareBlockId.HERO_SUMMARY,
                AnnualShareBlockId.MONTHLY_WAVEFORM,
            )

            AnnualShareCardFormat.HEATMAP_4_5 -> listOf(
                AnnualShareBlockId.HEATMAP_365,
                AnnualShareBlockId.FOUR_SEASONS,
                AnnualShareBlockId.HERO_SUMMARY,
            )

            AnnualShareCardFormat.LANDSCAPE_3_2 -> listOf(
                AnnualShareBlockId.HERO_SUMMARY,
                AnnualShareBlockId.MONTHLY_WAVEFORM,
                AnnualShareBlockId.DOMAIN_VINYL,
                AnnualShareBlockId.AUDIT_SUMMARY,
                AnnualShareBlockId.POINTS_JOURNEY,
            )

            AnnualShareCardFormat.LANDSCAPE_16_9 -> listOf(
                AnnualShareBlockId.HERO_SUMMARY,
                AnnualShareBlockId.MONTHLY_WAVEFORM,
                AnnualShareBlockId.HEATMAP_365,
                AnnualShareBlockId.DOMAIN_VINYL,
                AnnualShareBlockId.AUDIT_SUMMARY,
                AnnualShareBlockId.POINTS_JOURNEY,
            )

            AnnualShareCardFormat.WORKS_9_16 -> listOf(
                AnnualShareBlockId.FEATURED_WORKS,
                AnnualShareBlockId.DOMAIN_VINYL,
                AnnualShareBlockId.HERO_SUMMARY,
            )
        }
        val filtered = desired.filter { it in avail }
        return if (filtered.isNotEmpty()) filtered else listOf(AnnualShareBlockId.HERO_SUMMARY)
    }

    /**
     * 解析最终生效的分享积木列表：
     * - 当用户显式选择了 `selectedBlocks` 时，保留有效且数据可用的交集；
     * - 未自定义时回落至画幅推荐默认组合。
     */
    fun resolveShareBlocks(
        format: AnnualShareCardFormat,
        snapshot: AnnualReportSnapshot,
        selectedBlocks: Set<AnnualShareBlockId>,
        rejectionInsights: AnnualRejectionInsights.InsightsSummary? = null,
    ): List<AnnualShareBlockId> {
        if (selectedBlocks.isEmpty()) {
            return defaultShareBlocksForFormat(format, snapshot)
        }
        val avail = availableShareBlocks(snapshot, rejectionInsights).toSet()
        val ordered = AnnualShareBlockId.entries.filter { block ->
            block in selectedBlocks && block in avail
        }
        return if (ordered.isNotEmpty()) ordered else listOf(AnnualShareBlockId.HERO_SUMMARY)
    }

    /** 切换预设时更新配置，保留当前账号与年份作用域。 */
    fun applyPreset(
        current: AnnualReportModuleConfig,
        preset: AnnualReportPreset,
    ): AnnualReportModuleConfig = when (preset) {
        AnnualReportPreset.FULL -> current.copy(
            preset = AnnualReportPreset.FULL,
            selectedModuleIds = AnnualModuleId.FULL_DEFAULT_IDS,
            lastUpdatedAt = System.currentTimeMillis(),
        ).normalized()

        AnnualReportPreset.COMPACT -> current.copy(
            preset = AnnualReportPreset.COMPACT,
            selectedModuleIds = AnnualModuleId.COMPACT_PRESET_IDS,
            lastUpdatedAt = System.currentTimeMillis(),
        ).normalized()

        AnnualReportPreset.CUSTOM -> current.copy(
            preset = AnnualReportPreset.CUSTOM,
            lastUpdatedAt = System.currentTimeMillis(),
        ).normalized()
    }

    /** 切换单个模块开关并自动切入自定义预设（必备主线不可关闭）。 */
    fun toggleModule(
        current: AnnualReportModuleConfig,
        id: AnnualModuleId,
        enabled: Boolean,
    ): AnnualReportModuleConfig {
        if (id.required) return current
        val next = LinkedHashSet(current.selectedModuleIds)
        if (enabled) next.add(id) else next.remove(id)
        return current.copy(
            preset = AnnualReportPreset.CUSTOM,
            selectedModuleIds = next,
            lastUpdatedAt = System.currentTimeMillis(),
        ).normalized()
    }
}
