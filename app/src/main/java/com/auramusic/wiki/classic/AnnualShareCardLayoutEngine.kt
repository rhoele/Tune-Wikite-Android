package com.auramusic.wiki.classic

import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min

/**
 * 纯 Kotlin 分享卡片动态布局引擎（无 Android 依赖，供 Compose 屏幕预览、离屏 PNG 导出与 JVM 单元测试 100% 共用）。
 *
 * 解决三大问题：
 * 1. 彻底废除旧版固定 Y 坐标堆叠，消除 9:16 / 1:1 / 4:5 / 作品卡的底部大面积留白；
 * 2. 按用户勾选的分享积木块实测高度动态分配空间——内容少时黄金比例垂直居中，适中时均匀贴近底栏，
 *    9:16/4:5 超出单页容量时自动拆分为多张连续故事卡（绝不无限压缩字号）；
 * 3. 被关闭或无数据的模块完全不进入布局，零空占位框。
 */
object AnnualShareCardLayoutEngine {

    /**
     * 积木块横向宽度档位（Round 5.1 明确语义）：
     * - THIRD（窄幅 · 约 1/3 可用宽）
     * - HALF（半幅 · 约 1/2 可用宽）
     * - WIDE（宽幅 · 约 2/3 可用宽）
     * - FULL（通栏 · 100% 可用宽）
     * QUARTER / HERO / AUTO 仅保留用于旧配置与测试兼容，主交互统一使用上述明确比例档位与连续自定义比例。
     */
    enum class BlockSpan(val fraction: Float, val shortLabel: String, val ratioHint: String = "") {
        FULL(1.0f, "通栏", "100%"),
        WIDE(2f / 3f, "宽幅", "2/3"),
        HALF(0.5f, "半幅", "1/2"),
        THIRD(1f / 3f, "窄幅", "1/3"),
        QUARTER(0.25f, "四分", "1/4"),
        HERO(1.0f, "通栏", "100%"),
        AUTO(1.0f, "自动", ""),
    }

    /** 每个模块的最小合法宽度占比（扣除安全边距后的画布可用宽）。 */
    fun minWidthFractionFor(blockId: AnnualShareBlockId): Float = when (blockId) {
        AnnualShareBlockId.HEATMAP_365 -> 0.46f
        AnnualShareBlockId.ANNUAL_REJECTION_INSIGHTS -> 0.32f
        else -> 0.30f
    }

    /** 若某模块不支持目标宽度占比，返回面向用户的真实约束原因；支持则返回 null。 */
    fun widthConstraintReason(blockId: AnnualShareBlockId, targetFraction: Float): String? {
        val minF = minWidthFractionFor(blockId)
        if (targetFraction + 0.005f < minF) {
            val minDesc = if (minF >= 0.45f) "半幅 (1/2)" else "窄幅 (1/3)"
            return "${blockId.label} 内容结构最小宽度为 $minDesc"
        }
        return null
    }

    /** 返回用户在交互式海报画布中可为该模块切换的明确宽度档位（绝不暴露无效模糊名称）。 */
    fun interactiveSpansFor(blockId: AnnualShareBlockId): List<BlockSpan> {
        val minF = minWidthFractionFor(blockId)
        return buildList(4) {
            if (BlockSpan.THIRD.fraction + 0.005f >= minF) add(BlockSpan.THIRD)
            if (BlockSpan.HALF.fraction + 0.005f >= minF) add(BlockSpan.HALF)
            if (BlockSpan.WIDE.fraction + 0.005f >= minF) add(BlockSpan.WIDE)
            add(BlockSpan.FULL)
        }
    }

    /** 将实际连续宽度占比格式化为清晰的语义标签（标准档位或「自定义 XX%」）。 */
    fun describeWidthFraction(fraction: Float): String {
        val f = fraction.coerceIn(0.20f, 1.0f)
        return when {
            kotlin.math.abs(f - 1.0f) <= 0.03f -> "通栏 100%"
            kotlin.math.abs(f - (2f / 3f)) <= 0.03f -> "宽幅 2/3"
            kotlin.math.abs(f - 0.5f) <= 0.03f -> "半幅 1/2"
            kotlin.math.abs(f - (1f / 3f)) <= 0.03f -> "窄幅 1/3"
            else -> "自定义 ${(f * 100f).toInt()}%"
        }
    }

    /** 匹配当前实际宽度占比对应的标准档位；若为用户自定义连续比例则返回 null。 */
    fun matchStandardSpan(fraction: Float): BlockSpan? = when {
        kotlin.math.abs(fraction - 1.0f) <= 0.025f -> BlockSpan.FULL
        kotlin.math.abs(fraction - (2f / 3f)) <= 0.025f -> BlockSpan.WIDE
        kotlin.math.abs(fraction - 0.5f) <= 0.025f -> BlockSpan.HALF
        kotlin.math.abs(fraction - (1f / 3f)) <= 0.025f -> BlockSpan.THIRD
        else -> null
    }

    /** 分享卡版式预设：屏幕实时预览与离线 PNG 导出 100% 共用。 */
    enum class LayoutPreset(val wireId: String, val label: String, val subtitle: String) {
        EDITORIAL("editorial", "杂志混排", "主次分明的宽窄混排节奏"),
        MOSAIC("mosaic", "拼贴画册", "数据卡与视觉作品紧凑并置"),
        DENSE_OVERVIEW("dense_overview", "全览密排", "11模块全览一页，铺满画布空间"),
        ARCHIVE("archive", "典藏清单", "工整单列档案，适合深度阅读");

        companion object {
            fun fromWireId(raw: String?): LayoutPreset =
                entries.firstOrNull { it.wireId == raw } ?: EDITORIAL
        }
    }

    /** 积木排版约束元数据（供引擎决策宽窄配对、测高与降级）。 */
    data class BlockSpec(
        val blockId: AnnualShareBlockId,
        val supportedSpans: Set<BlockSpan>,
        val minHeight: Float,
        val preferredHeight: Float,
        val maxHeight: Float,
        val minWidth: Float,
        val preferredAspectRatio: Float? = null,
        val overflowStrategy: String = "paginate",
        val visualPriority: Int = 50,
    )

    data class LayoutRect(
        val left: Float,
        val top: Float,
        val right: Float,
        val bottom: Float,
    ) {
        val width: Float get() = (right - left).coerceAtLeast(0f)
        val height: Float get() = (bottom - top).coerceAtLeast(0f)

        fun intersects(other: LayoutRect, tolerance: Float = 0.5f): Boolean =
            left < other.right - tolerance &&
                right > other.left + tolerance &&
                top < other.bottom - tolerance &&
                bottom > other.top + tolerance
    }

    data class BlockPlacement(
        val blockId: AnnualShareBlockId,
        val rect: LayoutRect,
        val subPageIndex: Int = 0,
        val span: BlockSpan = BlockSpan.FULL,
        val rowId: Int = 0,
        val widthFraction: Float = span.fraction,
    )

    /** 共享分隔边与模块外边缘方向：VERTICAL 调宽度，HORIZONTAL 调高度。 */
    enum class DividerAxis {
        VERTICAL,
        HORIZONTAL,
    }

    /** 边缘调节类型：同行共享边 / 独行右边缘 / 独行左边缘（右缘锚定）/ 多列行尾模块右边缘 / 末行下边缘。 */
    enum class EdgeRole {
        SHARED_BETWEEN_BLOCKS,
        SOLO_RIGHT_EDGE,
        SOLO_LEFT_EDGE,
        ROW_TAIL_RIGHT_EDGE,
        LAST_ROW_BOTTOM_EDGE,
    }

    /**
     * 连续比例与显式行拓扑状态（Round 5.2 单一权威布局模型）：
     * - `moduleWidthFractions`：每模块独立宽度占比（扣除安全边距后的画布可用宽 ∈ [minWidthFraction, 1.0f]）；
     * - `moduleStartFractions`：独行模块左缘起始偏移占比 ∈ [0, 1 - width]，确保拖左边缘仅移动左边缘、右边缘严格不动；
     * - `explicitRows`：显式行分组拓扑，缩放非通栏宽度时严禁在独行与合并行间来回跳变，支持跨页与左右并排吸附；
     * - `colSplitRatios`：同行相邻两列共享分隔边比例；
     * - `rowSplitRatios`：相邻两行共享水平分隔边比例；
     * - `rowHeightFractions`：单行独立高度占当前页可用高度比例（用于末行下边缘连续拉高/收窄）；
     * - `pageBreakBeforeBlockIds`：跨页拖拽锁定分页边界（仅在指定块所在行前分页，防相邻页模块串页）。
     */
    data class LayoutProportions(
        val colSplitRatios: Map<String, Float> = emptyMap(),
        val rowSplitRatios: Map<String, Float> = emptyMap(),
        val moduleWidthFractions: Map<AnnualShareBlockId, Float> = emptyMap(),
        val moduleStartFractions: Map<AnnualShareBlockId, Float> = emptyMap(),
        val explicitRows: List<List<AnnualShareBlockId>> = emptyList(),
        val rowHeightFractions: Map<String, Float> = emptyMap(),
        val pageBreakBeforeBlockIds: Set<AnnualShareBlockId> = emptySet(),
    ) {
        val isEmpty: Boolean
            get() = colSplitRatios.isEmpty() &&
                rowSplitRatios.isEmpty() &&
                moduleWidthFractions.isEmpty() &&
                moduleStartFractions.isEmpty() &&
                explicitRows.isEmpty() &&
                rowHeightFractions.isEmpty() &&
                pageBreakBeforeBlockIds.isEmpty()

        fun normalized(): LayoutProportions {
            val normWidths = moduleWidthFractions.mapValues { (id, v) ->
                v.coerceIn(minWidthFractionFor(id), 1.0f)
            }
            val normStarts = moduleStartFractions.mapValues { (id, s) ->
                val w = normWidths[id] ?: minWidthFractionFor(id)
                s.coerceIn(0f, (1.0f - w).coerceAtLeast(0f))
            }.filterValues { it > 0.002f }
            val seen = HashSet<AnnualShareBlockId>()
            val normRows = explicitRows.mapNotNull { row ->
                val cleaned = row.filter { seen.add(it) }
                cleaned.takeIf { it.isNotEmpty() }
            }
            return LayoutProportions(
                colSplitRatios = colSplitRatios.mapValues { (_, v) -> v.coerceIn(0.15f, 0.85f) },
                rowSplitRatios = rowSplitRatios.mapValues { (_, v) -> v.coerceIn(0.15f, 0.85f) },
                moduleWidthFractions = normWidths,
                moduleStartFractions = normStarts,
                explicitRows = normRows,
                rowHeightFractions = rowHeightFractions.mapValues { (_, v) -> v.coerceIn(0.10f, 0.98f) },
                pageBreakBeforeBlockIds = pageBreakBeforeBlockIds,
            )
        }

        fun cacheSignature(): String {
            if (isEmpty) return ""
            val wPart = moduleWidthFractions.entries.sortedBy { it.key.wireId }.joinToString(",") { "${it.key.wireId}=${(it.value * 1000).toInt()}" }
            val sPart = moduleStartFractions.entries.sortedBy { it.key.wireId }.joinToString(",") { "${it.key.wireId}=${(it.value * 1000).toInt()}" }
            val ePart = explicitRows.joinToString("/") { r -> r.joinToString("+") { it.wireId } }
            val cPart = colSplitRatios.entries.sortedBy { it.key }.joinToString(",") { "${it.key}=${(it.value * 1000).toInt()}" }
            val rPart = rowSplitRatios.entries.sortedBy { it.key }.joinToString(",") { "${it.key}=${(it.value * 1000).toInt()}" }
            val hPart = rowHeightFractions.entries.sortedBy { it.key }.joinToString(",") { "${it.key}=${(it.value * 1000).toInt()}" }
            val pPart = pageBreakBeforeBlockIds.map { it.wireId }.sorted().joinToString(",")
            return "w:$wPart;s:$sPart;e:$ePart;c:$cPart;r:$rPart;h:$hPart;p:$pPart"
        }
    }

    /** 从当前布局规格中提取完整跨页有序行分组，供缩放锁行与拖拽重排使用。 */
    fun extractAllRowGroups(spec: MultiCardLayoutSpec): List<List<AnnualShareBlockId>> {
        val result = ArrayList<List<AnnualShareBlockId>>()
        val seen = HashSet<AnnualShareBlockId>()
        for (page in spec.pages) {
            val byRow = page.blocks.groupBy { it.rowId }.toSortedMap()
            for ((_, rowBlocks) in byRow) {
                val ids = rowBlocks
                    .sortedBy { it.rect.left }
                    .map { it.blockId }
                    .filter { seen.add(it) }
                if (ids.isNotEmpty()) {
                    result.add(ids)
                }
            }
        }
        return result
    }

    fun colSplitKey(leftId: AnnualShareBlockId, rightId: AnnualShareBlockId): String =
        "col:${leftId.wireId}|${rightId.wireId}"

    fun rowSplitKey(
        topBlocks: List<AnnualShareBlockId>,
        bottomBlocks: List<AnnualShareBlockId>,
    ): String {
        val topSig = topBlocks.joinToString("+") { it.wireId }
        val botSig = bottomBlocks.joinToString("+") { it.wireId }
        return "row:$topSig|$botSig"
    }

    fun rowHeightKey(blocks: List<AnnualShareBlockId>): String =
        "rowh:${blocks.joinToString("+") { it.wireId }}"

    /**
     * 边缘调节手柄描述符（由布局引擎直接产出，涵盖同行共享分隔边、通栏/独立模块左右边缘及行间水平分隔边）。
     */
    data class SharedDividerEdge(
        val id: String,
        val axis: DividerAxis,
        val pairKey: String,
        val firstBlocks: List<AnnualShareBlockId>,
        val secondBlocks: List<AnnualShareBlockId>,
        val lineRect: LayoutRect,
        val spanStartPx: Float,
        val spanEndPx: Float,
        val currentRatio: Float,
        val minRatio: Float,
        val maxRatio: Float,
        val role: EdgeRole = EdgeRole.SHARED_BETWEEN_BLOCKS,
        val ownerBlockId: AnnualShareBlockId? = null,
        val anchorStartFrac: Float = 0f,
        val anchorRightFrac: Float = 1f,
    ) {
        val combinedSpanPx: Float get() = (spanEndPx - spanStartPx).coerceAtLeast(1f)
    }

    data class CardPageLayout(
        val pageIndex: Int,
        val pageCount: Int,
        val designWidth: Float,
        val designHeight: Float,
        val margin: Float,
        val headerRect: LayoutRect,
        val usableTop: Float,
        val usableBottom: Float,
        val footerLineY: Float,
        val blocks: List<BlockPlacement>,
        val isCenteredSparse: Boolean,
        val bottomBlankRatio: Float,
        val layoutPreset: LayoutPreset = LayoutPreset.EDITORIAL,
        val pageKey: String = blocks.joinToString("+") { "${it.blockId.wireId}:${it.subPageIndex}" },
        val dividers: List<SharedDividerEdge> = emptyList(),
    )

    /**
     * 基于稳定 pageKey 与主模块锚点解析新布局中的目标页码：
     * 1. 若存在完全相同的 pageKey，直接定位该页；
     * 2. 否则优先匹配包含原页面主锚点模块（或重叠模块最多）的页面；
     * 3. 若原卡片所有模块均已消失，则选择最接近原索引的有效页面，避免无故跳回第一页。
     */
    fun resolvePageIndex(
        previousPageKey: String?,
        previousAnchorBlocks: List<AnnualShareBlockId>,
        newPages: List<CardPageLayout>,
        fallbackIndex: Int,
    ): Int {
        if (newPages.isEmpty()) return 0
        if (!previousPageKey.isNullOrBlank()) {
            val exact = newPages.indexOfFirst { it.pageKey == previousPageKey }
            if (exact >= 0) return exact
        }
        if (previousAnchorBlocks.isNotEmpty()) {
            val anchorSet = previousAnchorBlocks.toSet()
            var bestIdx = -1
            var bestScore = -1
            var bestDist = Int.MAX_VALUE
            for (idx in newPages.indices) {
                val pageBlocks = newPages[idx].blocks.map { it.blockId }.toSet()
                val overlap = pageBlocks.count { it in anchorSet }
                if (overlap <= 0) continue
                // 结合绝对重叠数与页面专注度（避免前一页仅吸走 1 个边界积木就把用户拉回第 1 页）
                val purity = (overlap * 100) / pageBlocks.size.coerceAtLeast(1)
                val score = overlap * 100 + purity
                val dist = kotlin.math.abs(idx - fallbackIndex)
                if (score > bestScore || (score == bestScore && dist < bestDist)) {
                    bestScore = score
                    bestDist = dist
                    bestIdx = idx
                }
            }
            if (bestIdx >= 0) return bestIdx
        }
        return fallbackIndex.coerceIn(0, newPages.lastIndex)
    }

    data class MultiCardLayoutSpec(
        val format: AnnualShareCardFormat,
        val pages: List<CardPageLayout>,
        val resolvedBlocks: List<AnnualShareBlockId>,
        val truncatedBlockCount: Int,
        val layoutPreset: LayoutPreset = LayoutPreset.EDITORIAL,
    ) {
        fun pageAt(index: Int): CardPageLayout =
            pages[index.coerceIn(0, pages.lastIndex)]
    }

    private data class BlockMeasure(
        val blockId: AnnualShareBlockId,
        val minH: Float,
        val prefH: Float,
        val maxExpandH: Float,
        val expandWeight: Float,
        val subPageIndex: Int = 0,
        val span: BlockSpan = BlockSpan.FULL,
        val isExplicitSpan: Boolean = false,
        val desiredWidthFraction: Float = span.fraction,
    )

    /** 返回每个积木的排版约束与视觉优先级（Round 5.1 全模块扩大可用宽度比例范围）。 */
    fun specFor(blockId: AnnualShareBlockId): BlockSpec {
        val allFour = setOf(BlockSpan.THIRD, BlockSpan.HALF, BlockSpan.WIDE, BlockSpan.FULL)
        val halfAndUp = setOf(BlockSpan.HALF, BlockSpan.WIDE, BlockSpan.FULL)
        return when (blockId) {
            AnnualShareBlockId.HERO_SUMMARY -> BlockSpec(
                blockId = blockId,
                supportedSpans = allFour,
                minHeight = 224f,
                preferredHeight = 310f,
                maxHeight = 390f,
                minWidth = 280f,
                overflowStrategy = "shrink_to_min",
                visualPriority = 100,
            )
            AnnualShareBlockId.MONTHLY_WAVEFORM -> BlockSpec(
                blockId = blockId,
                supportedSpans = allFour,
                minHeight = 236f,
                preferredHeight = 326f,
                maxHeight = 430f,
                minWidth = 280f,
                visualPriority = 85,
            )
            AnnualShareBlockId.HEATMAP_365 -> BlockSpec(
                blockId = blockId,
                supportedSpans = halfAndUp,
                minHeight = 240f,
                preferredHeight = 354f,
                maxHeight = 450f,
                minWidth = 420f,
                visualPriority = 90,
            )
            AnnualShareBlockId.FOUR_SEASONS -> BlockSpec(
                blockId = blockId,
                supportedSpans = allFour,
                minHeight = 226f,
                preferredHeight = 274f,
                maxHeight = 340f,
                minWidth = 280f,
                visualPriority = 65,
            )
            AnnualShareBlockId.DOMAIN_VINYL -> BlockSpec(
                blockId = blockId,
                supportedSpans = allFour,
                minHeight = 246f,
                preferredHeight = 320f,
                maxHeight = 410f,
                minWidth = 280f,
                visualPriority = 80,
            )
            AnnualShareBlockId.FEATURED_WORKS -> BlockSpec(
                blockId = blockId,
                supportedSpans = allFour,
                minHeight = 320f,
                preferredHeight = 420f,
                maxHeight = 600f,
                minWidth = 280f,
                visualPriority = 88,
            )
            AnnualShareBlockId.WORK_WALL -> BlockSpec(
                blockId = blockId,
                supportedSpans = allFour,
                minHeight = 300f,
                preferredHeight = 700f,
                maxHeight = 1380f,
                minWidth = 280f,
                overflowStrategy = "paginate",
                visualPriority = 95,
            )
            AnnualShareBlockId.AUDIT_SUMMARY -> BlockSpec(
                blockId = blockId,
                supportedSpans = allFour,
                minHeight = 232f,
                preferredHeight = 272f,
                maxHeight = 340f,
                minWidth = 280f,
                visualPriority = 75,
            )
            AnnualShareBlockId.ANNUAL_REJECTION_INSIGHTS -> BlockSpec(
                blockId = blockId,
                supportedSpans = halfAndUp,
                minHeight = 290f,
                preferredHeight = 520f,
                maxHeight = 1320f,
                minWidth = 420f,
                visualPriority = 78,
            )
            AnnualShareBlockId.MILESTONES -> BlockSpec(
                blockId = blockId,
                supportedSpans = allFour,
                minHeight = 190f,
                preferredHeight = 236f,
                maxHeight = 320f,
                minWidth = 280f,
                visualPriority = 60,
            )
            AnnualShareBlockId.POINTS_JOURNEY -> BlockSpec(
                blockId = blockId,
                supportedSpans = allFour,
                minHeight = 234f,
                preferredHeight = 276f,
                maxHeight = 350f,
                minWidth = 280f,
                visualPriority = 62,
            )
        }
    }

    /** 决定指定积木在当前版式预设与画幅下是否允许参与宽窄混排（支持 3:2 / 16:9 横版 Bento 网格）。 */
    internal fun preferredSpan(
        blockId: AnnualShareBlockId,
        preset: LayoutPreset,
        format: AnnualShareCardFormat,
    ): BlockSpan {
        if (format.isLandscape) {
            return when (preset) {
                LayoutPreset.ARCHIVE -> BlockSpan.HALF
                LayoutPreset.EDITORIAL -> when (blockId) {
                    AnnualShareBlockId.HERO_SUMMARY -> BlockSpan.HERO
                    AnnualShareBlockId.WORK_WALL,
                    AnnualShareBlockId.ANNUAL_REJECTION_INSIGHTS -> BlockSpan.FULL
                    AnnualShareBlockId.FOUR_SEASONS,
                    AnnualShareBlockId.AUDIT_SUMMARY,
                    AnnualShareBlockId.POINTS_JOURNEY,
                    AnnualShareBlockId.MILESTONES -> BlockSpan.THIRD
                    else -> BlockSpan.HALF
                }
                LayoutPreset.MOSAIC -> when (blockId) {
                    AnnualShareBlockId.HERO_SUMMARY -> BlockSpan.HALF
                    AnnualShareBlockId.FOUR_SEASONS,
                    AnnualShareBlockId.AUDIT_SUMMARY,
                    AnnualShareBlockId.POINTS_JOURNEY,
                    AnnualShareBlockId.MILESTONES -> if (format == AnnualShareCardFormat.LANDSCAPE_16_9) {
                        BlockSpan.QUARTER
                    } else {
                        BlockSpan.THIRD
                    }
                    AnnualShareBlockId.DOMAIN_VINYL -> BlockSpan.THIRD
                    else -> BlockSpan.HALF
                }
                LayoutPreset.DENSE_OVERVIEW -> when (blockId) {
                    AnnualShareBlockId.HERO_SUMMARY,
                    AnnualShareBlockId.MONTHLY_WAVEFORM,
                    AnnualShareBlockId.DOMAIN_VINYL,
                    AnnualShareBlockId.FOUR_SEASONS,
                    AnnualShareBlockId.AUDIT_SUMMARY,
                    AnnualShareBlockId.POINTS_JOURNEY,
                    AnnualShareBlockId.MILESTONES -> if (format == AnnualShareCardFormat.LANDSCAPE_16_9) {
                        BlockSpan.QUARTER
                    } else {
                        BlockSpan.THIRD
                    }
                    else -> BlockSpan.HALF
                }
            }
        }
        if (preset == LayoutPreset.ARCHIVE) return BlockSpan.FULL
        if (preset == LayoutPreset.DENSE_OVERVIEW) {
            return when (blockId) {
                AnnualShareBlockId.HEATMAP_365 -> BlockSpan.WIDE
                AnnualShareBlockId.ANNUAL_REJECTION_INSIGHTS -> BlockSpan.FULL
                AnnualShareBlockId.FEATURED_WORKS,
                AnnualShareBlockId.WORK_WALL -> BlockSpan.HALF
                else -> BlockSpan.THIRD
            }
        }
        val spec = specFor(blockId)
        if (BlockSpan.HALF !in spec.supportedSpans) {
            return if (BlockSpan.HERO in spec.supportedSpans) BlockSpan.HERO else BlockSpan.FULL
        }
        return when (preset) {
            LayoutPreset.EDITORIAL -> when (blockId) {
                AnnualShareBlockId.AUDIT_SUMMARY,
                AnnualShareBlockId.POINTS_JOURNEY,
                AnnualShareBlockId.MILESTONES,
                AnnualShareBlockId.FOUR_SEASONS -> BlockSpan.HALF
                else -> BlockSpan.FULL
            }
            LayoutPreset.MOSAIC -> when (blockId) {
                AnnualShareBlockId.AUDIT_SUMMARY,
                AnnualShareBlockId.POINTS_JOURNEY,
                AnnualShareBlockId.MILESTONES,
                AnnualShareBlockId.FOUR_SEASONS,
                AnnualShareBlockId.DOMAIN_VINYL,
                AnnualShareBlockId.MONTHLY_WAVEFORM -> BlockSpan.HALF
                else -> BlockSpan.FULL
            }
            LayoutPreset.DENSE_OVERVIEW -> BlockSpan.THIRD
            LayoutPreset.ARCHIVE -> BlockSpan.FULL
        }
    }

    data class PageAuditMetrics(
        val pageIndex: Int,
        val pageCount: Int,
        val canvasWidth: Float,
        val canvasHeight: Float,
        val safeRect: LayoutRect,
        val contentHeight: Float,
        val usableHeight: Float,
        val utilizationRatio: Float,
        val topGap: Float,
        val bottomGapToFooter: Float,
        val maxEmptyVerticalGap: Float,
        val overlapCount: Int,
        val outOfBoundsCount: Int,
        val blockCount: Int,
    )

    /** 统一计算「代表作品」积木在不同画幅下展示的音乐人/作品行数上限，保证测高与绘制 100% 同源。 */
    internal fun featuredWorkRowLimits(
        format: AnnualShareCardFormat,
        snapshot: AnnualReportSnapshot,
    ): Pair<Int, Int> {
        val compact = format == AnnualShareCardFormat.SQUARE_1_1
        val hasArtists = snapshot.works.topArtists.isNotEmpty()
        val hasWorks = snapshot.works.topWorks.isNotEmpty()
        val maxArtists = when {
            !hasArtists -> 0
            compact && hasWorks -> 2
            else -> 3
        }
        val maxWorks = when {
            !hasWorks -> 0
            compact -> 2
            else -> 4
        }
        return maxArtists to maxWorks
    }

    /** 量化审计单页分享卡布局指标（安全区、利用率、最大纵向空白、重叠数、越界数）。 */
    fun auditPage(page: CardPageLayout): PageAuditMetrics {
        val safeRect = LayoutRect(page.margin, page.usableTop, page.designWidth - page.margin, page.usableBottom)
        val usableH = max(1f, page.usableBottom - page.usableTop)
        var contentH = 0f
        var overlapCount = 0
        var outOfBoundsCount = 0

        if (page.headerRect.bottom > page.usableTop + 0.5f) {
            overlapCount++
        }

        val sorted = page.blocks.sortedWith(compareBy({ it.rect.top }, { it.rect.left }))
        var maxEmptyGap = 0f
        var topGap = usableH
        var bottomGapToFooter = (page.footerLineY - page.usableTop).coerceAtLeast(0f)

        // 2D 矩形重叠检查（支持 Bento 宽窄混排同行并置）
        for (i in sorted.indices) {
            val r = sorted[i].rect
            if (r.left < safeRect.left - 0.5f ||
                r.right > safeRect.right + 0.5f ||
                r.top < safeRect.top - 0.5f ||
                r.bottom > safeRect.bottom + 0.5f
            ) {
                outOfBoundsCount++
            }
            for (j in i + 1 until sorted.size) {
                if (r.intersects(sorted[j].rect, tolerance = 0.5f)) {
                    overlapCount++
                }
            }
        }

        // 将同一横行的积木聚合为行带，计算纵向利用率与最大空隙
        val rowBands = ArrayList<Pair<Float, Float>>()
        for (b in sorted) {
            val r = b.rect
            val last = rowBands.lastOrNull()
            if (last != null && r.top < last.second - 2f) {
                rowBands[rowBands.lastIndex] = min(last.first, r.top) to max(last.second, r.bottom)
            } else {
                rowBands.add(r.top to r.bottom)
            }
        }

        if (rowBands.isNotEmpty()) {
            topGap = (rowBands.first().first - page.usableTop).coerceAtLeast(0f)
            bottomGapToFooter = (page.footerLineY - rowBands.last().second).coerceAtLeast(0f)
            maxEmptyGap = max(topGap, (page.usableBottom - rowBands.last().second).coerceAtLeast(0f))
            for (i in rowBands.indices) {
                contentH += (rowBands[i].second - rowBands[i].first).coerceAtLeast(0f)
                if (i > 0) {
                    val gap = rowBands[i].first - rowBands[i - 1].second
                    if (gap > maxEmptyGap) {
                        maxEmptyGap = gap
                    }
                }
            }
        }

        return PageAuditMetrics(
            pageIndex = page.pageIndex,
            pageCount = page.pageCount,
            canvasWidth = page.designWidth,
            canvasHeight = page.designHeight,
            safeRect = safeRect,
            contentHeight = contentH,
            usableHeight = usableH,
            utilizationRatio = (contentH / usableH).coerceIn(0f, 1.5f),
            topGap = topGap,
            bottomGapToFooter = bottomGapToFooter,
            maxEmptyVerticalGap = maxEmptyGap,
            overlapCount = overlapCount,
            outOfBoundsCount = outOfBoundsCount,
            blockCount = page.blocks.size,
        )
    }

    /** 估算单段中文/英文/Emoji 混排文本在指定宽度与字号下的换行行数（纯数学模型，与 Paint 测宽高度吻合）。 */
    internal fun estimateWrappedLines(
        text: String,
        maxWidthPx: Float,
        textSizePx: Float,
        maxLines: Int,
    ): Int {
        if (text.isBlank() || maxWidthPx <= 1f || textSizePx <= 1f) return 1
        var lines = 1
        var lineWidth = 0f
        var i = 0
        while (i < text.length) {
            val ch = text[i]
            if (ch == '\n') {
                lines++
                lineWidth = 0f
                if (lines >= maxLines) return maxLines
                i++
                continue
            }
            // 零宽连接符与变体选择符不占宽度
            if (ch == '\u200D' || ch == '\uFE0F' || ch == '\uFE0E') {
                i++
                continue
            }
            val charW = when {
                Character.isHighSurrogate(ch) && i + 1 < text.length -> {
                    i++ // 跳过低代理项，按单个 Emoji 宽度计量
                    textSizePx * 1.15f
                }
                ch.code >= 0x2E80 -> textSizePx * 1.02f // CJK / 全角
                ch == ' ' -> textSizePx * 0.34f
                ch.isUpperCase() -> textSizePx * 0.68f
                else -> textSizePx * 0.56f
            }
            if (lineWidth + charW > maxWidthPx && lineWidth > 0f) {
                lines++
                lineWidth = charW
                if (lines >= maxLines) return maxLines
            } else {
                lineWidth += charW
            }
            i++
        }
        return lines.coerceIn(1, maxLines)
    }

    /**
     * Round 6 单一几何计算入口（ModuleLayoutGeometry）：
     * 供布局引擎、命中测试、浮动预览、目标占位框与离屏 PNG 导出 100% 共用，
     * 彻底消除不同层各自推算边距、可用宽度、归一化比例与屏幕坐标转换的偏差。
     */
    object ModuleLayoutGeometry {
        fun marginFor(format: AnnualShareCardFormat): Float = when (format) {
            AnnualShareCardFormat.SQUARE_1_1 -> 58f
            AnnualShareCardFormat.HEATMAP_4_5 -> 62f
            AnnualShareCardFormat.LANDSCAPE_3_2 -> 64f
            AnnualShareCardFormat.LANDSCAPE_16_9 -> 72f
            else -> 66f
        }

        fun usableContentWidth(format: AnnualShareCardFormat): Float =
            (format.widthPx.toFloat() - marginFor(format) * 2f).coerceAtLeast(120f)

        fun widthFractionOf(rect: LayoutRect, page: CardPageLayout): Float {
            val fullW = (page.designWidth - page.margin * 2f).coerceAtLeast(1f)
            return (rect.width / fullW).coerceIn(0.15f, 1.0f)
        }

        fun designToScreenX(designX: Float, format: AnnualShareCardFormat, screenWidthPx: Float): Float =
            designX * (screenWidthPx / format.widthPx.toFloat())

        fun designToScreenY(designY: Float, format: AnnualShareCardFormat, screenHeightPx: Float): Float =
            designY * (screenHeightPx / format.heightPx.toFloat())

        fun screenToDesignX(screenX: Float, format: AnnualShareCardFormat, screenWidthPx: Float): Float =
            if (screenWidthPx > 0f) screenX * (format.widthPx.toFloat() / screenWidthPx) else 0f

        fun screenToDesignY(screenY: Float, format: AnnualShareCardFormat, screenHeightPx: Float): Float =
            if (screenHeightPx > 0f) screenY * (format.heightPx.toFloat() / screenHeightPx) else 0f
    }

    /** 根据快照与分享选项计算完整单卡或多卡布局规格。 */
    fun layout(
        snapshot: AnnualReportSnapshot,
        options: AnnualShareOptions,
    ): MultiCardLayoutSpec {
        val format = options.format
        val w = format.widthPx.toFloat()
        val h = format.heightPx.toFloat()
        val margin = ModuleLayoutGeometry.marginFor(format)
        val contentW = w - margin * 2f
        val footerLineY = if (format.isLandscape) h - 92f else h - 116f

        val resolvedBlocks = AnnualReportModuleRegistry.resolveShareBlocks(
            format = format,
            snapshot = snapshot,
            selectedBlocks = options.selectedBlocks,
            rejectionInsights = options.rejectionInsights,
        )
        val preset = options.layoutPreset
        // 支持用户在海报中直接拖拽/移动模块顺序（保留新增模块在末尾）；
        // 在「全览密排」预设且未自定义顺序时，采用 3+2+3+2 黄金行序确保 10 核心模块 1 页铺满
        val blocks = if (options.blockOrder.isEmpty()) {
            if (preset == LayoutPreset.DENSE_OVERVIEW) {
                val denseOrder = listOf(
                    AnnualShareBlockId.HERO_SUMMARY,
                    AnnualShareBlockId.MONTHLY_WAVEFORM,
                    AnnualShareBlockId.DOMAIN_VINYL,
                    AnnualShareBlockId.HEATMAP_365,
                    AnnualShareBlockId.FOUR_SEASONS,
                    AnnualShareBlockId.AUDIT_SUMMARY,
                    AnnualShareBlockId.POINTS_JOURNEY,
                    AnnualShareBlockId.MILESTONES,
                    AnnualShareBlockId.ANNUAL_REJECTION_INSIGHTS,
                    AnnualShareBlockId.FEATURED_WORKS,
                    AnnualShareBlockId.WORK_WALL,
                )
                val activeSet = resolvedBlocks.toSet()
                val ordered = ArrayList<AnnualShareBlockId>(resolvedBlocks.size)
                for (id in denseOrder) {
                    if (id in activeSet && id !in ordered) ordered.add(id)
                }
                for (id in resolvedBlocks) {
                    if (id !in ordered) ordered.add(id)
                }
                ordered
            } else {
                resolvedBlocks
            }
        } else {
            val activeSet = resolvedBlocks.toSet()
            val ordered = ArrayList<AnnualShareBlockId>(resolvedBlocks.size)
            for (id in options.blockOrder) {
                if (id in activeSet && id !in ordered) ordered.add(id)
            }
            for (id in resolvedBlocks) {
                if (id !in ordered) ordered.add(id)
            }
            ordered
        }

        val measures = ArrayList<BlockMeasure>(blocks.size + 2)
        val hasSiblingModules = blocks.size >= 2
        val wallProbeW = if (format.isLandscape) contentW else 936f
        val wallProbeH = if (format.isLandscape) 480f else if (format == AnnualShareCardFormat.SQUARE_1_1) 660f else 1120f
        for (blockId in blocks) {
            val baseSpan = preferredSpan(blockId, preset, format)
            val rawOverride = options.blockSpanOverrides[blockId]
            val userWidthFrac = options.layoutProportions.moduleWidthFractions[blockId]
            val minF = minWidthFractionFor(blockId)
            val userOverride = rawOverride?.takeIf {
                it != BlockSpan.AUTO && (it == BlockSpan.HERO || it in interactiveSpansFor(blockId))
            }
            val span = when {
                userWidthFrac != null -> matchStandardSpan(userWidthFrac) ?: when {
                    userWidthFrac >= 0.85f -> BlockSpan.FULL
                    userWidthFrac >= 0.60f -> BlockSpan.WIDE
                    userWidthFrac >= 0.42f -> BlockSpan.HALF
                    else -> BlockSpan.THIRD
                }
                userOverride != null -> userOverride
                blockId == AnnualShareBlockId.WORK_WALL &&
                    hasSiblingModules &&
                    options.workWallConfig.mode == AnnualWorkWallEngine.WallMode.CURATED -> {
                    if (format.isLandscape || preset == LayoutPreset.MOSAIC || preset == LayoutPreset.DENSE_OVERVIEW) BlockSpan.HALF else BlockSpan.FULL
                }
                else -> baseSpan
            }
            val desiredFrac = when {
                userWidthFrac != null -> userWidthFrac.coerceIn(minF, 1.0f)
                userOverride != null -> userOverride.fraction.coerceIn(minF, 1.0f)
                format == AnnualShareCardFormat.LANDSCAPE_16_9 && span == BlockSpan.QUARTER -> 0.25f
                else -> span.fraction.coerceIn(minF, 1.0f)
            }
            val isUserExplicit = userWidthFrac != null || userOverride != null
            if (blockId == AnnualShareBlockId.WORK_WALL &&
                options.workWallConfig.mode == AnnualWorkWallEngine.WallMode.FULL &&
                !isUserExplicit
            ) {
                val wallPlans = AnnualWorkWallEngine.planWall(
                    works = snapshot.works.worksWall,
                    config = options.workWallConfig.copy(isSquare = format == AnnualShareCardFormat.SQUARE_1_1),
                    contentWidthPx = wallProbeW,
                    contentHeightPx = wallProbeH,
                )
                for (pageIdx in wallPlans.indices) {
                    measures.add(
                        measureBlock(blockId, snapshot, format, contentW, options, subPageIndex = pageIdx, spanHint = BlockSpan.HERO)
                            .copy(span = BlockSpan.FULL, desiredWidthFraction = 1.0f),
                    )
                }
            } else {
                val measured = measureBlock(blockId, snapshot, format, contentW, options, spanHint = span, desiredWidthFraction = desiredFrac)
                val adjusted = when {
                    userOverride == BlockSpan.HERO && blockId != AnnualShareBlockId.WORK_WALL -> measured.copy(
                        minH = measured.minH * 1.12f,
                        prefH = measured.prefH * 1.20f,
                        maxExpandH = measured.maxExpandH * 1.24f,
                        span = BlockSpan.FULL,
                        isExplicitSpan = true,
                        desiredWidthFraction = 1.0f,
                    )
                    else -> measured.copy(
                        span = span,
                        isExplicitSpan = isUserExplicit,
                        desiredWidthFraction = desiredFrac,
                    )
                }
                measures.add(adjusted)
            }
        }
        val baseGap = when (format) {
            AnnualShareCardFormat.SQUARE_1_1 -> 20f
            AnnualShareCardFormat.HEATMAP_4_5 -> 24f
            AnnualShareCardFormat.LANDSCAPE_3_2,
            AnnualShareCardFormat.LANDSCAPE_16_9 -> 22f
            else -> 28f
        }

        // 首页页头较高（含主标题 + 副标题），续页页头紧凑（仅角标 + 页码 + 精简标题）
        val firstHeaderH = measureHeaderHeight(snapshot, format, contentW, isContinuation = false)
        val contHeaderH = measureHeaderHeight(snapshot, format, contentW, isContinuation = true)
        val topMargin = when {
            format.isLandscape -> 48f
            format == AnnualShareCardFormat.SQUARE_1_1 -> 58f
            else -> 84f
        }
        val firstUsableTop = topMargin + firstHeaderH + (if (format.isLandscape) 18f else 24f)
        val contUsableTop = topMargin + contHeaderH + (if (format.isLandscape) 16f else 20f)
        val usableBottom = footerLineY - 24f

        val firstUsableH = max(240f, usableBottom - firstUsableTop)
        val contUsableH = max(240f, usableBottom - contUsableTop)

        // 全画幅统一智能分页（含 9:16 / 1:1 / 4:5 / 3:2 / 16:9）：超过单页可读容量自动拆页，绝不静默丢弃用户选中的模块
        val hasExplicitRows = options.layoutProportions.explicitRows.isNotEmpty()
        val maxBlocksPerCard = when {
            format == AnnualShareCardFormat.SQUARE_1_1 -> if (preset == LayoutPreset.DENSE_OVERVIEW || hasExplicitRows) 10 else 6
            format.isLandscape -> if (preset == LayoutPreset.DENSE_OVERVIEW || hasExplicitRows) 11 else 8
            else -> Int.MAX_VALUE
        }
        val rows = groupIntoRows(measures, preset, format, options.layoutProportions.explicitRows)
        val explicitBreaks = options.layoutProportions.pageBreakBeforeBlockIds
        val hasExplicitPageBreaks = explicitBreaks.isNotEmpty()
        val allowElasticPack = hasExplicitPageBreaks ||
            preset == LayoutPreset.DENSE_OVERVIEW ||
            hasExplicitRows
        val pageBuckets = ArrayList<MutableList<BlockMeasure>>()
        var current = ArrayList<BlockMeasure>()
        var usedMin = 0f
        var limit = firstUsableH
        for (row in rows) {
            val rowMinH = row.maxOf { it.minH }
            val need = if (current.isEmpty()) rowMinH else baseGap + rowMinH
            val forceBreakHere = current.isNotEmpty() && row.any { it.blockId in explicitBreaks }
            // 全画幅支持用户显式行编排（如 16:9 / 3:2 / 1:1 添加第 3 行或更多）与「全览密排」11 模块单页装入
            val elasticFactor = when {
                !allowElasticPack -> 1.0f
                format.isLandscape -> 1.62f
                format == AnnualShareCardFormat.SQUARE_1_1 ->
                    if (hasExplicitPageBreaks || preset == LayoutPreset.DENSE_OVERVIEW) 1.44f else 1.0f
                else -> 1.32f
            }
            val effectiveLimit = limit * elasticFactor
            val exceedsDensity = current.isNotEmpty() && (current.size + row.size > maxBlocksPerCard)
            if (current.isNotEmpty() && (forceBreakHere || usedMin + need > effectiveLimit || exceedsDensity)) {
                pageBuckets.add(current)
                current = ArrayList()
                usedMin = 0f
                limit = contUsableH
            }
            current.addAll(row)
            usedMin += if (current.size == row.size) rowMinH else baseGap + rowMinH
        }
        if (current.isNotEmpty()) {
            pageBuckets.add(current)
        }
        if (pageBuckets.isEmpty()) {
            pageBuckets.add(mutableListOf(measureBlock(AnnualShareBlockId.HERO_SUMMARY, snapshot, format, contentW, options)))
        }

        // 多页均衡再分配：仅在未显式自定义行拓扑时启用，避免用户手动跨页拖拽后被均衡器拉回上一页
        if (options.layoutProportions.explicitRows.isEmpty() && pageBuckets.size >= 2) {
            val last = pageBuckets.last()
            val prev = pageBuckets[pageBuckets.lastIndex - 1]
            if (last.size == 1 && prev.size >= 3) {
                val prevRows = groupIntoRows(prev, preset, format, emptyList())
                val prevLastRow = prevRows.lastOrNull()
                if (prevRows.size >= 2 && prevLastRow != null && prevLastRow.size == 1) {
                    val candidate = prev.last()
                    val lastWithCandidateMin = last.sumOf { it.minH.toDouble() }.toFloat() + candidate.minH + baseGap
                    if (lastWithCandidateMin <= contUsableH) {
                        prev.removeAt(prev.lastIndex)
                        last.add(0, candidate)
                    }
                }
            }
        }

        val totalPages = pageBuckets.size
        val pages = pageBuckets.mapIndexed { idx, bucket ->
            val headerH = if (idx == 0) firstHeaderH else contHeaderH
            val uTop = if (idx == 0) firstUsableTop else contUsableTop
            layoutSinglePage(
                pageIndex = idx,
                pageCount = totalPages,
                w = w,
                h = h,
                margin = margin,
                topMargin = topMargin,
                headerH = headerH,
                usableTop = uTop,
                usableBottom = usableBottom,
                footerLineY = footerLineY,
                baseGap = baseGap,
                items = bucket,
                preset = preset,
                format = format,
                proportions = options.layoutProportions,
            )
        }

        return MultiCardLayoutSpec(
            format = format,
            pages = pages,
            resolvedBlocks = blocks,
            truncatedBlockCount = 0,
            layoutPreset = preset,
        )
    }

    /**
     * Round 6 拖拽事务专用：在冻结正式分页总数与页码的前提下，仅针对当前预览页计算候选几何布局。
     *
     * 特性：
     * 1. 与 `layout(...)` 100% 共用 `measureBlock`、`groupIntoRows`、`layoutSinglePage` 与 `ModuleLayoutGeometry`；
     * 2. 严格锁定 `pageIndex = targetPageIndex`、`pageCount = frozenPageCount`，拖动期间页面总数与页眉页码绝不跳变；
     * 3. 仅测算当前预览页的积木，大幅降低拖拽期计算耗时。
     */
    fun layoutSinglePageCandidate(
        snapshot: AnnualReportSnapshot,
        options: AnnualShareOptions,
        targetPageIndex: Int,
        frozenPageCount: Int,
        pageBlockIds: List<AnnualShareBlockId>,
        pageExplicitRows: List<List<AnnualShareBlockId>>,
        stablePageKey: String? = null,
    ): CardPageLayout {
        val format = options.format
        val w = format.widthPx.toFloat()
        val h = format.heightPx.toFloat()
        val margin = ModuleLayoutGeometry.marginFor(format)
        val contentW = w - margin * 2f
        val footerLineY = if (format.isLandscape) h - 92f else h - 116f
        val preset = options.layoutPreset

        val uniqueIds = pageBlockIds.distinct()
        val measures = ArrayList<BlockMeasure>(uniqueIds.size)
        val hasSiblingModules = uniqueIds.size >= 2
        for (blockId in uniqueIds) {
            val baseSpan = preferredSpan(blockId, preset, format)
            val rawOverride = options.blockSpanOverrides[blockId]
            val userWidthFrac = options.layoutProportions.moduleWidthFractions[blockId]
            val minF = minWidthFractionFor(blockId)
            val userOverride = rawOverride?.takeIf {
                it != BlockSpan.AUTO && (it == BlockSpan.HERO || it in interactiveSpansFor(blockId))
            }
            val span = when {
                userWidthFrac != null -> matchStandardSpan(userWidthFrac) ?: when {
                    userWidthFrac >= 0.85f -> BlockSpan.FULL
                    userWidthFrac >= 0.60f -> BlockSpan.WIDE
                    userWidthFrac >= 0.42f -> BlockSpan.HALF
                    else -> BlockSpan.THIRD
                }
                userOverride != null -> userOverride
                blockId == AnnualShareBlockId.WORK_WALL &&
                    hasSiblingModules &&
                    options.workWallConfig.mode == AnnualWorkWallEngine.WallMode.CURATED -> {
                    if (format.isLandscape || preset == LayoutPreset.MOSAIC || preset == LayoutPreset.DENSE_OVERVIEW) BlockSpan.HALF else BlockSpan.FULL
                }
                else -> baseSpan
            }
            val desiredFrac = when {
                userWidthFrac != null -> userWidthFrac.coerceIn(minF, 1.0f)
                userOverride != null -> userOverride.fraction.coerceIn(minF, 1.0f)
                format == AnnualShareCardFormat.LANDSCAPE_16_9 && span == BlockSpan.QUARTER -> 0.25f
                else -> span.fraction.coerceIn(minF, 1.0f)
            }
            val isUserExplicit = userWidthFrac != null || userOverride != null
            val measured = measureBlock(blockId, snapshot, format, contentW, options, spanHint = span, desiredWidthFraction = desiredFrac)
            measures.add(
                measured.copy(
                    span = span,
                    isExplicitSpan = isUserExplicit,
                    desiredWidthFraction = desiredFrac,
                ),
            )
        }

        val baseGap = when (format) {
            AnnualShareCardFormat.SQUARE_1_1 -> 20f
            AnnualShareCardFormat.HEATMAP_4_5 -> 24f
            AnnualShareCardFormat.LANDSCAPE_3_2,
            AnnualShareCardFormat.LANDSCAPE_16_9 -> 22f
            else -> 28f
        }
        val isFirstPage = targetPageIndex == 0
        val headerH = measureHeaderHeight(snapshot, format, contentW, isContinuation = !isFirstPage)
        val topMargin = when {
            format.isLandscape -> 48f
            format == AnnualShareCardFormat.SQUARE_1_1 -> 58f
            else -> 84f
        }
        val usableTop = topMargin + headerH + if (isFirstPage) {
            if (format.isLandscape) 18f else 24f
        } else {
            if (format.isLandscape) 16f else 20f
        }
        val usableBottom = footerLineY - 24f

        val pageScopedProportions = options.layoutProportions.copy(explicitRows = pageExplicitRows)
        val layout = layoutSinglePage(
            pageIndex = targetPageIndex.coerceAtLeast(0),
            pageCount = frozenPageCount.coerceAtLeast(1),
            w = w,
            h = h,
            margin = margin,
            topMargin = topMargin,
            headerH = headerH,
            usableTop = usableTop,
            usableBottom = usableBottom,
            footerLineY = footerLineY,
            baseGap = baseGap,
            items = measures,
            preset = preset,
            format = format,
            proportions = pageScopedProportions,
        )
        return if (!stablePageKey.isNullOrBlank()) layout.copy(pageKey = stablePageKey) else layout
    }

    private fun measureHeaderHeight(
        snapshot: AnnualReportSnapshot,
        format: AnnualShareCardFormat,
        contentW: Float,
        isContinuation: Boolean,
    ): Float {
        val tagH = 54f
        if (isContinuation) {
            return tagH + 22f + 48f
        }
        val titleSize = when (format) {
            AnnualShareCardFormat.SQUARE_1_1 -> 44f
            AnnualShareCardFormat.HEATMAP_4_5 -> 48f
            else -> 54f
        }
        val titleLineH = titleSize * 1.22f
        val headline = headlineForFormat(snapshot, format)
        val titleLines = estimateWrappedLines(headline, contentW, titleSize, maxLines = 2)
        val gapAfterTag = if (format == AnnualShareCardFormat.SQUARE_1_1) 24f else 34f
        val titleBlock = titleLines * titleLineH

        val showSub = format != AnnualShareCardFormat.SQUARE_1_1
        val subBlock = if (showSub) {
            val subText = subtitleForFormat(snapshot, format)
            val subLines = estimateWrappedLines(subText, contentW, 26f, maxLines = 2)
            12f + subLines * 36f
        } else {
            0f
        }
        return tagH + gapAfterTag + titleBlock + subBlock
    }

    internal fun headlineForFormat(
        snapshot: AnnualReportSnapshot,
        format: AnnualShareCardFormat,
    ): String = when (format) {
        AnnualShareCardFormat.HEATMAP_4_5 -> "${snapshot.year} 全年贡献日历"
        AnnualShareCardFormat.WORKS_9_16 -> "${snapshot.year} 年度共建代表作品"
        else -> snapshot.persona.combinedTitle.ifEmpty {
            snapshot.personaTitle.ifEmpty { "云小编年度共建" }
        }
    }

    internal fun subtitleForFormat(
        snapshot: AnnualReportSnapshot,
        format: AnnualShareCardFormat,
    ): String = when (format) {
        AnnualShareCardFormat.HEATMAP_4_5 ->
            "全年活跃 ${snapshot.activeDaysCount} 天 · 最长连续 ${snapshot.longestStreakDays} 天 · 峰值 ${snapshot.peakDayLabel.ifEmpty { "—" }} (${snapshot.peakDayCount} 条)"
        AnnualShareCardFormat.WORKS_9_16 ->
            "${snapshot.year} 真实曲库共建作品档案"
        else -> snapshot.personaSummary.ifEmpty {
            "${snapshot.year} 年网易云曲库共建记忆"
        }
    }

    private fun measureBlock(
        id: AnnualShareBlockId,
        snapshot: AnnualReportSnapshot,
        format: AnnualShareCardFormat,
        contentW: Float,
        options: AnnualShareOptions = AnnualShareOptions(format = format),
        subPageIndex: Int = 0,
        spanHint: BlockSpan = BlockSpan.FULL,
        desiredWidthFraction: Float = spanHint.fraction,
    ): BlockMeasure {
        val compact = format == AnnualShareCardFormat.SQUARE_1_1 || format.isLandscape
        return when (id) {
            AnnualShareBlockId.HERO_SUMMARY -> if (compact) {
                BlockMeasure(id, minH = 216f, prefH = 252f, maxExpandH = 310f, expandWeight = 1.0f)
            } else {
                BlockMeasure(id, minH = 286f, prefH = 342f, maxExpandH = 396f, expandWeight = 1.1f)
            }

            AnnualShareBlockId.MONTHLY_WAVEFORM -> if (compact) {
                BlockMeasure(id, minH = 224f, prefH = 286f, maxExpandH = 372f, expandWeight = 1.6f)
            } else {
                BlockMeasure(id, minH = 290f, prefH = 354f, maxExpandH = 440f, expandWeight = 1.8f)
            }

            AnnualShareBlockId.HEATMAP_365 -> if (compact) {
                BlockMeasure(id, minH = 230f, prefH = 284f, maxExpandH = 350f, expandWeight = 1.5f)
            } else {
                BlockMeasure(id, minH = 300f, prefH = 368f, maxExpandH = 456f, expandWeight = 2.0f)
            }

            AnnualShareBlockId.FOUR_SEASONS -> if (compact) {
                BlockMeasure(id, minH = 210f, prefH = 246f, maxExpandH = 290f, expandWeight = 1.0f)
            } else {
                BlockMeasure(id, minH = 240f, prefH = 278f, maxExpandH = 330f, expandWeight = 1.1f)
            }

            AnnualShareBlockId.DOMAIN_VINYL -> if (compact) {
                BlockMeasure(id, minH = 224f, prefH = 272f, maxExpandH = 330f, expandWeight = 1.4f)
            } else {
                BlockMeasure(id, minH = 280f, prefH = 336f, maxExpandH = 408f, expandWeight = 1.5f)
            }

            AnnualShareBlockId.FEATURED_WORKS -> {
                val (maxArtists, maxWorks) = featuredWorkRowLimits(format, snapshot)
                val artistsCount = snapshot.works.topArtists.take(maxArtists).size
                val worksCount = snapshot.works.topWorks.take(maxWorks).size
                val artistSectionH = if (artistsCount > 0) 20f + artistsCount * 58f + 16f else 0f
                val worksSectionH = if (worksCount > 0) 18f + worksCount * 74f else 0f
                val fullWidthMin = max(210f, 96f + artistSectionH + worksSectionH + 20f)
                val exactMin = when {
                    format.isLandscape -> min(fullWidthMin, 240f)
                    desiredWidthFraction <= 0.72f -> min(fullWidthMin, 396f)
                    else -> fullWidthMin
                }
                BlockMeasure(
                    blockId = id,
                    minH = exactMin,
                    prefH = exactMin + if (compact || desiredWidthFraction <= 0.72f) 20f else 28f,
                    maxExpandH = exactMin + if (compact || desiredWidthFraction <= 0.72f) 68f else 78f,
                    expandWeight = 1.3f,
                )
            }

            AnnualShareBlockId.WORK_WALL -> {
                val wallConfig = options.workWallConfig.copy(isSquare = compact)
                val isNonFullWidth = spanHint != BlockSpan.HERO && desiredWidthFraction < 0.85f
                val sharingPage = (options.selectedBlocks.size >= 2 || isNonFullWidth) &&
                    wallConfig.mode == AnnualWorkWallEngine.WallMode.CURATED &&
                    spanHint != BlockSpan.HERO
                val probeW = if (isNonFullWidth) (contentW * desiredWidthFraction.coerceIn(0.30f, 0.84f)) else if (format.isLandscape) contentW else 936f
                val probeH = when {
                    isNonFullWidth -> 360f
                    sharingPage -> 400f
                    format.isLandscape -> 480f
                    compact -> 660f
                    else -> 1120f
                }
                val plans = AnnualWorkWallEngine.planWall(
                    works = snapshot.works.worksWall,
                    config = wallConfig,
                    contentWidthPx = probeW,
                    contentHeightPx = probeH,
                )
                val plan = plans.getOrElse(subPageIndex) { plans.first() }
                // 非通栏（含 1/3 窄幅、1/2 半幅、2/3 宽幅及任意连续宽度）统一使用平滑稳定高度，
                // 彻底消除拖过 42% / 60% 阈值时的高度断崖与跨页抖动！
                if (isNonFullWidth) {
                    BlockMeasure(id, minH = 300f, prefH = 350f, maxExpandH = 440f, expandWeight = 1.3f, subPageIndex = subPageIndex)
                } else if (format.isLandscape) {
                    val base = when {
                        sharingPage -> 310f
                        plan.rows <= 1 -> 290f
                        plan.rows == 2 -> 420f
                        else -> 500f
                    }
                    BlockMeasure(id, minH = base, prefH = base + 36f, maxExpandH = 620f, expandWeight = 1.7f, subPageIndex = subPageIndex)
                } else if (compact) {
                    val base = when {
                        sharingPage -> 320f
                        plan.rows <= 1 -> 310f
                        plan.rows == 2 -> 450f
                        else -> 550f
                    }
                    BlockMeasure(id, minH = base, prefH = base + 32f, maxExpandH = 650f, expandWeight = 1.7f, subPageIndex = subPageIndex)
                } else {
                    val isFullMulti = wallConfig.mode == AnnualWorkWallEngine.WallMode.FULL && plans.size > 1
                    val base = when {
                        isFullMulti || spanHint == BlockSpan.HERO -> 960f
                        sharingPage -> 380f
                        plan.rows <= 1 -> 360f
                        plan.rows == 2 -> 540f
                        plan.rows == 3 -> 740f
                        else -> 920f
                    }
                    BlockMeasure(
                        blockId = id,
                        minH = base,
                        prefH = base + if (sharingPage) 42f else 70f,
                        maxExpandH = min(1340f, base + if (sharingPage) 96f else 220f),
                        expandWeight = if (sharingPage) 1.4f else 2.2f,
                        subPageIndex = subPageIndex,
                    )
                }
            }

            AnnualShareBlockId.AUDIT_SUMMARY -> {
                val hasYunbei = snapshot.audit.totalYunbei > 0
                val base = if (hasYunbei) 248f else 214f
                BlockMeasure(id, minH = base - 14f, prefH = base + 14f, maxExpandH = base + 56f, expandWeight = 0.9f)
            }

            AnnualShareBlockId.ANNUAL_REJECTION_INSIGHTS -> {
                val insights = options.rejectionInsights
                val explicitCount = (insights?.explicitCategories?.size ?: 0).coerceAtMost(if (compact) 3 else 5)
                val isStandalone = options.selectedBlocks.size == 1 && !compact
                val isHorizontalWide = !isStandalone &&
                    desiredWidthFraction >= 0.62f &&
                    (options.layoutPreset == LayoutPreset.DENSE_OVERVIEW || format.isLandscape || options.selectedBlocks.size >= 8)
                if (isStandalone) {
                    BlockMeasure(
                        blockId = id,
                        minH = 820f,
                        prefH = 1140f,
                        maxExpandH = 1320f,
                        expandWeight = 2.0f,
                    )
                } else if (isHorizontalWide) {
                    // 横向双栏紧凑模式（左：总样本+构成条，右：Top 5 排行），212px 即可完整无截断呈现全部信息
                    BlockMeasure(
                        blockId = id,
                        minH = 212f,
                        prefH = 232f,
                        maxExpandH = 310f,
                        expandWeight = 1.1f,
                    )
                } else {
                    val headerAndHero = if (compact) 156f else 188f
                    val rowsH = if (explicitCount > 0) explicitCount * (if (compact) 52f else 62f) else 88f
                    val footerBand = 52f
                    val exactMin = max(250f, headerAndHero + rowsH + footerBand)
                    BlockMeasure(
                        blockId = id,
                        minH = exactMin,
                        prefH = exactMin + if (compact) 24f else 44f,
                        maxExpandH = exactMin + if (compact) 80f else 180f,
                        expandWeight = 1.3f,
                    )
                }
            }

            AnnualShareBlockId.MILESTONES -> {
                val count = snapshot.milestones.take(3).size.coerceAtLeast(1)
                val exactMin = max(176f, 108f + (count - 1) * 58f + 34f)
                BlockMeasure(id, minH = exactMin, prefH = exactMin + 24f, maxExpandH = exactMin + 68f, expandWeight = 1.0f)
            }

            AnnualShareBlockId.POINTS_JOURNEY -> {
                val pts = snapshot.points
                val hasPeak = pts.peakMonth > 0 && pts.peakMonthEarned > 0
                val isHuge = pts.earnedPoints >= 1_000_000 || pts.spentPoints >= 1_000_000 || kotlin.math.abs(pts.netPoints) >= 1_000_000
                val metaParts = buildList {
                    add("共 ${pts.recordCount} 笔流水")
                    if (hasPeak) add("峰值 ${pts.peakMonth}月 +${pts.peakMonthEarned}")
                    if (pts.benefitEventCount > 0) add("权益记录 ${pts.benefitEventCount} 次")
                    if (snapshot.audit.totalYunbei > 0) add("贡献自带云贝 +${snapshot.audit.totalYunbei}（独立统计）")
                }
                val metaText = metaParts.joinToString(" · ")
                val estLines = estimateWrappedLines(metaText, maxWidthPx = (contentW - 72f).coerceAtLeast(320f), textSizePx = 20f, maxLines = 4)
                val metricBandH = if (isHuge) 156f else 98f
                val base = max(if (compact) 216f else 232f, 86f + metricBandH + estLines * 26f + 22f)
                BlockMeasure(id, minH = base, prefH = base + 18f, maxExpandH = base + 68f, expandWeight = 1.0f)
            }
        }
    }

    /**
     * Round 5.2 行装箱引擎：
     * - 当 `explicitRows` 非空时，严格遵守显式行拓扑：调整任意模块比例时绝不发生独行 ↔ 合并行跳变；
     * - 当 `explicitRows` 为空时，沿用顺序流式行装箱，保持默认版式和现有测试 100% 稳定。
     */
    private fun groupIntoRows(
        items: List<BlockMeasure>,
        preset: LayoutPreset,
        format: AnnualShareCardFormat,
        explicitRows: List<List<AnnualShareBlockId>> = emptyList(),
    ): List<List<BlockMeasure>> {
        if (items.isEmpty()) return emptyList()
        if (explicitRows.isNotEmpty()) {
            val byId = LinkedHashMap<AnnualShareBlockId, MutableList<BlockMeasure>>()
            for (item in items) {
                byId.getOrPut(item.blockId) { ArrayList() }.add(item)
            }
            val result = ArrayList<List<BlockMeasure>>()
            for (rowIds in explicitRows) {
                val rowItems = ArrayList<BlockMeasure>(rowIds.size)
                for (id in rowIds) {
                    val list = byId.remove(id) ?: continue
                    if (list.size == 1) {
                        rowItems.add(list[0])
                    } else {
                        // 多子页作品墙各自独占一行
                        if (rowItems.isNotEmpty()) {
                            result.add(rowItems.toList())
                            rowItems.clear()
                        }
                        for (sub in list) result.add(listOf(sub))
                    }
                }
                if (rowItems.isNotEmpty()) {
                    // 与 groupIntoRowsAuto 保持一致：未显式锁定宽度的独行孤儿块（如默认 HALF 的积分流水）保持通栏铺满，
                    // 防止拖动其他行分隔边写入 explicitRows 后导致无关独行模块意外缩成半宽。
                    if (rowItems.size == 1 && !rowItems[0].isExplicitSpan && rowItems[0].desiredWidthFraction < 0.97f) {
                        result.add(listOf(rowItems[0].copy(span = BlockSpan.FULL, desiredWidthFraction = 1.0f)))
                    } else {
                        result.add(rowItems)
                    }
                }
            }
            // 未在显式行拓扑中出现的活跃模块（如新开启的模块）顺延追加
            val leftovers = byId.values.flatten()
            if (leftovers.isNotEmpty()) {
                result.addAll(groupIntoRowsAuto(leftovers, preset, format))
            }
            return result
        }
        return groupIntoRowsAuto(items, preset, format)
    }

    private fun groupIntoRowsAuto(
        items: List<BlockMeasure>,
        preset: LayoutPreset,
        format: AnnualShareCardFormat,
    ): List<List<BlockMeasure>> {
        if (items.isEmpty()) return emptyList()
        if (items.size == 1) {
            val only = items[0]
            return if (only.isExplicitSpan) {
                listOf(listOf(only))
            } else {
                listOf(listOf(only.copy(span = BlockSpan.FULL, desiredWidthFraction = 1.0f)))
            }
        }

        val maxCols = if (format.isLandscape) 4 else 3
        val rows = ArrayList<List<BlockMeasure>>()
        var curRow = ArrayList<BlockMeasure>()
        var curUsedFrac = 0f

        for (item in items) {
            val minFloor = if (format == AnnualShareCardFormat.LANDSCAPE_16_9 && !item.isExplicitSpan) 0.24f else minWidthFractionFor(item.blockId)
            val f = item.desiredWidthFraction.coerceIn(minFloor, 1.0f)
            if (curRow.isEmpty()) {
                curRow.add(item.copy(desiredWidthFraction = f))
                curUsedFrac = f
                if (curUsedFrac >= 0.97f) {
                    rows.add(curRow)
                    curRow = ArrayList()
                    curUsedFrac = 0f
                }
                continue
            }

            val remaining = (1.0f - curUsedFrac).coerceAtLeast(0f)
            val minNext = minWidthFractionFor(item.blockId)
            val fitsAsIs = curRow.size < maxCols && (curUsedFrac + f <= 1.03f)
            // 当用户主动缩小前一个模块后，若紧邻的下一个模块未被用户锁定为通栏且剩余空间满足其最小宽度，自动平滑填入空位
            val canAutoFillRemaining = !fitsAsIs &&
                curRow.size < maxCols &&
                !item.isExplicitSpan &&
                curRow.any { it.isExplicitSpan } &&
                remaining >= minNext + 0.01f

            when {
                fitsAsIs -> {
                    curRow.add(item.copy(desiredWidthFraction = f))
                    curUsedFrac += f
                    if (curUsedFrac >= 0.97f || curRow.size >= maxCols) {
                        rows.add(curRow)
                        curRow = ArrayList()
                        curUsedFrac = 0f
                    }
                }
                canAutoFillRemaining -> {
                    val fittedSpan = matchStandardSpan(remaining) ?: when {
                        remaining >= 0.60f -> BlockSpan.WIDE
                        remaining >= 0.42f -> BlockSpan.HALF
                        else -> BlockSpan.THIRD
                    }
                    curRow.add(item.copy(span = fittedSpan, desiredWidthFraction = remaining))
                    rows.add(curRow)
                    curRow = ArrayList()
                    curUsedFrac = 0f
                }
                else -> {
                    rows.add(curRow)
                    curRow = ArrayList()
                    curRow.add(item.copy(desiredWidthFraction = f))
                    curUsedFrac = f
                    if (curUsedFrac >= 0.97f) {
                        rows.add(curRow)
                        curRow = ArrayList()
                        curUsedFrac = 0f
                    }
                }
            }
        }
        if (curRow.isNotEmpty()) {
            rows.add(curRow)
        }

        // 若某行仅 1 个未显式锁定的自动半宽孤儿块（如默认预设产生奇数个半宽块），平滑展满避免无意留白；
        // 但凡用户显式指定了窄幅/半幅/宽幅或自定义宽度，严格尊重用户宽度立即生效，绝不偷偷拉回通栏！
        return rows.map { row ->
            if (row.size == 1 && !row[0].isExplicitSpan && row[0].desiredWidthFraction < 0.97f) {
                listOf(row[0].copy(span = BlockSpan.FULL, desiredWidthFraction = 1.0f))
            } else {
                row
            }
        }
    }

    private fun layoutSinglePage(
        pageIndex: Int,
        pageCount: Int,
        w: Float,
        h: Float,
        margin: Float,
        topMargin: Float,
        headerH: Float,
        usableTop: Float,
        usableBottom: Float,
        footerLineY: Float,
        baseGap: Float,
        items: List<BlockMeasure>,
        preset: LayoutPreset = LayoutPreset.EDITORIAL,
        format: AnnualShareCardFormat = AnnualShareCardFormat.STORY_9_16,
        proportions: LayoutProportions = LayoutProportions(),
    ): CardPageLayout {
        val headerRect = LayoutRect(margin, topMargin, w - margin, topMargin + headerH)
        val usableH = max(120f, usableBottom - usableTop)
        val rows = groupIntoRows(items, preset, format, proportions.explicitRows)
        val rCount = rows.size
        val gapsTotal = baseGap * max(0, rCount - 1)

        val rowMin = FloatArray(rCount) { rows[it].maxOf { m -> m.minH } }
        val rowPref = FloatArray(rCount) { rows[it].maxOf { m -> m.prefH } }
        val rowMax = FloatArray(rCount) { rows[it].maxOf { m -> m.maxExpandH } }
        val rowWeight = FloatArray(rCount) { rows[it].maxOf { m -> m.expandWeight } }

        val sumMin = rowMin.sum()
        val sumPref = rowPref.sum()

        val heights = FloatArray(rCount) { rowPref[it] }
        var effectiveGap = baseGap

        if (sumPref + gapsTotal > usableH) {
            val targetSum = (usableH - gapsTotal).coerceAtLeast(min(sumMin, usableH))
            val elastic = max(1f, sumPref - sumMin)
            val ratio = ((targetSum - sumMin) / elastic).coerceIn(0f, 1f)
            for (i in 0 until rCount) {
                heights[i] = rowMin[i] + (rowPref[i] - rowMin[i]) * ratio
            }
            if (heights.sum() + gapsTotal > usableH && rCount > 1) {
                effectiveGap = max(14f, (usableH - heights.sum()) / (rCount - 1))
            }
            val maxAllowedSum = max(80f, usableH - effectiveGap * max(0, rCount - 1))
            val actualSum = heights.sum()
            if (actualSum > maxAllowedSum && actualSum > 1f) {
                val shrink = maxAllowedSum / actualSum
                for (i in 0 until rCount) {
                    heights[i] *= shrink
                }
            }
        } else {
            var spare = usableH - (sumPref + gapsTotal)
            val totalWeight = rowWeight.sum().coerceAtLeast(0.1f)
            val isUserEditedRows = proportions.explicitRows.isNotEmpty() && preset != LayoutPreset.DENSE_OVERVIEW
            for (i in 0 until rCount) {
                val rawRoom = if (preset == LayoutPreset.DENSE_OVERVIEW) {
                    (rowMax[i] * 1.18f - heights[i]).coerceAtLeast(0f)
                } else {
                    (rowMax[i] - heights[i]).coerceAtLeast(0f)
                }
                // 用户拖拽合并/重排行拓扑时限制其余未触碰行的自动膨胀幅度，避免把模块并入同行后整页其它模块突然拉高
                val room = if (isUserEditedRows) min(rawRoom, rowPref[i] * 0.14f) else rawRoom
                val add = min(room, spare * (rowWeight[i] / totalWeight))
                heights[i] += add
            }
            spare = (usableH - (heights.sum() + gapsTotal)).coerceAtLeast(0f)

            val coverage = (heights.sum() + gapsTotal) / usableH
            if (spare > 0f && rCount >= 2 && coverage >= 0.58f) {
                // 保持行间隙稳定克制（最多在 baseGap 基础上微调 4px），杜绝调宽/拆行后行距突然拉大无法复原
                val maxGap = if (preset == LayoutPreset.DENSE_OVERVIEW) baseGap + 8f else baseGap + 4f
                val maxExtraGaps = (maxGap - baseGap) * (rCount - 1)
                val addGaps = min(spare, maxExtraGaps)
                effectiveGap = baseGap + addGaps / (rCount - 1)
            }
        }

        // Round 5：连续纵向共享分隔边比例调整（保持相邻两行总高度恒定，严格遵守双方最小/最大高度）
        if (rCount >= 2 && proportions.rowSplitRatios.isNotEmpty()) {
            for (i in 0 until rCount - 1) {
                val key = rowSplitKey(rows[i].map { it.blockId }, rows[i + 1].map { it.blockId })
                val userRatio = proportions.rowSplitRatios[key] ?: continue
                val combined = heights[i] + heights[i + 1]
                if (combined <= 1f) continue
                val minFirst = min(rowMin[i] * 0.88f, combined * 0.45f)
                val minSecond = min(rowMin[i + 1] * 0.88f, combined * 0.45f)
                val maxFirst = max(minFirst, min(rowMax[i] * 1.18f, combined - minSecond))
                val minR = (minFirst / combined).coerceIn(0.18f, 0.82f)
                val maxR = (maxFirst / combined).coerceIn(minR, 0.82f)
                val clampedRatio = userRatio.coerceIn(minR, maxR)
                heights[i] = combined * clampedRatio
                heights[i + 1] = combined - heights[i]
            }
        }

        // Round 6.1/6.2：显式单行高度比例调整（优先覆盖对应行高，总高度严格不超过 usableH）
        if (rCount >= 1 && proportions.rowHeightFractions.isNotEmpty()) {
            for (i in 0 until rCount) {
                val rKey = rowHeightKey(rows[i].map { it.blockId })
                val userHFrac = proportions.rowHeightFractions[rKey] ?: continue
                val otherUsed = (0 until rCount)
                    .filter { it != i }
                    .sumOf { heights[it].toDouble() }
                    .toFloat() + effectiveGap * max(0, rCount - 1)
                val maxAvailH = (usableH - otherUsed).coerceAtLeast(110f)
                val minRowH = min(max(110f, rowMin[i] * 0.72f), maxAvailH)
                heights[i] = (usableH * userHFrac).coerceIn(minRowH, maxAvailH)
            }
        }

        val totalContentH = heights.sum() + effectiveGap * max(0, rCount - 1)
        val leftover = (usableH - totalContentH).coerceAtLeast(0f)

        val isCenteredSparse = leftover > usableH * 0.14f
        var cursorY = if (isCenteredSparse) {
            usableTop + leftover * 0.44f
        } else {
            usableTop + leftover * 0.42f
        }

        val colGap = 20f
        val fullW = w - margin * 2f
        val placements = ArrayList<BlockPlacement>(items.size)
        val dividers = ArrayList<SharedDividerEdge>()
        val rowTops = FloatArray(rCount)
        val rowBottoms = FloatArray(rCount)

        for (i in 0 until rCount) {
            val row = rows[i]
            val top = cursorY
            val bottom = min(usableBottom, top + heights[i])
            rowTops[i] = top
            rowBottoms[i] = bottom
            if (row.size >= 2) {
                val colCount = row.size
                val availRowW = (fullW - colGap * (colCount - 1)).coerceAtLeast(80f)
                val sumDesired = row.sumOf { it.desiredWidthFraction.toDouble() }.toFloat().coerceAtLeast(0.01f)
                // 仅当本行存在显式宽度覆盖时才按 desiredWidthFraction 覆盖默认 54/46 杂志比例，
                // 避免仅因纵向调高或别行锁定 explicitRows 导致未触碰的双列行横向跳变
                val hasExplicitWidthInRow = row.any { it.isExplicitSpan }
                val isPartialRow = hasExplicitWidthInRow && sumDesired < 0.985f
                val rowTargetTotalW = if (isPartialRow) {
                    (availRowW * sumDesired).coerceIn(availRowW * 0.45f, availRowW)
                } else {
                    availRowW
                }
                val colWidths = FloatArray(colCount)
                if (colCount == 2 && !hasExplicitWidthInRow && proportions.colSplitRatios.isEmpty()) {
                    val leftRatio = when {
                        format.isLandscape && preset == LayoutPreset.EDITORIAL && row[0].span == BlockSpan.HERO -> 0.58f
                        format.isLandscape && preset == LayoutPreset.MOSAIC && row[0].blockId == AnnualShareBlockId.WORK_WALL -> 0.62f
                        preset == LayoutPreset.EDITORIAL -> 0.54f
                        else -> 0.50f
                    }
                    colWidths[0] = availRowW * leftRatio
                    colWidths[1] = availRowW - colWidths[0]
                } else {
                    for (c in 0 until colCount) {
                        colWidths[c] = rowTargetTotalW * (row[c].desiredWidthFraction / sumDesired)
                    }
                }
                // 对同一行内任意相邻两列应用连续横向共享分隔边比例（两侧宽度之和恒定，遵守最小宽度）
                if (proportions.colSplitRatios.isNotEmpty()) {
                    for (c in 0 until colCount - 1) {
                        val key = colSplitKey(row[c].blockId, row[c + 1].blockId)
                        val userRatio = proportions.colSplitRatios[key] ?: continue
                        val pairW = colWidths[c] + colWidths[c + 1]
                        if (pairW <= 1f) continue
                        val minLeftW = min(max(200f, fullW * minWidthFractionFor(row[c].blockId)), pairW * 0.46f)
                        val minRightW = min(max(200f, fullW * minWidthFractionFor(row[c + 1].blockId)), pairW * 0.46f)
                        val minR = (minLeftW / pairW).coerceIn(0.20f, 0.78f)
                        val maxR = ((pairW - minRightW) / pairW).coerceIn(minR, 0.80f)
                        val clampedRatio = userRatio.coerceIn(minR, maxR)
                        colWidths[c] = pairW * clampedRatio
                        colWidths[c + 1] = pairW - colWidths[c]
                    }
                }
                var curX = margin
                for (c in 0 until colCount) {
                    val isLastFullFlush = c == colCount - 1 && !isPartialRow
                    val rightX = if (isLastFullFlush) w - margin else min(w - margin, curX + colWidths[c])
                    // 多列行严格以 availRowW（扣除列间距后的行净宽）归一化 widthFraction，
                    // 确保满行各列 widthFraction 之和恒为 1.0f，彻底消除多次调整右缘复合缩水与无法贴齐问题！
                    val actualFrac = ((rightX - curX) / availRowW).coerceIn(0.20f, 1.0f)
                    val resolvedSpan = if (actualFrac <= 0.28f) {
                        BlockSpan.QUARTER
                    } else {
                        matchStandardSpan(actualFrac) ?: when {
                            actualFrac >= 0.85f -> BlockSpan.FULL
                            actualFrac >= 0.60f -> BlockSpan.WIDE
                            actualFrac >= 0.42f -> BlockSpan.HALF
                            else -> BlockSpan.THIRD
                        }
                    }
                    placements.add(
                        BlockPlacement(
                            blockId = row[c].blockId,
                            rect = LayoutRect(curX, top, rightX, bottom),
                            subPageIndex = row[c].subPageIndex,
                            span = resolvedSpan,
                            rowId = i,
                            widthFraction = actualFrac,
                        ),
                    )
                    // 产出该行相邻两列间的竖直共享分隔边
                    if (c < colCount - 1) {
                        val nextRightX = if (c + 1 == colCount - 1 && !isPartialRow) {
                            w - margin
                        } else {
                            min(w - margin, rightX + colGap + colWidths[c + 1])
                        }
                        val pairW = colWidths[c] + colWidths[c + 1]
                        val minLeftW = min(max(200f, fullW * minWidthFractionFor(row[c].blockId)), pairW * 0.46f)
                        val minRightW = min(max(200f, fullW * minWidthFractionFor(row[c + 1].blockId)), pairW * 0.46f)
                        val minR = (minLeftW / pairW).coerceIn(0.20f, 0.78f)
                        val maxR = ((pairW - minRightW) / pairW).coerceIn(minR, 0.80f)
                        val pairKey = colSplitKey(row[c].blockId, row[c + 1].blockId)
                        val dividerCenterX = rightX + colGap * 0.5f
                        dividers.add(
                            SharedDividerEdge(
                                id = "v_${pageIndex}_$pairKey",
                                axis = DividerAxis.VERTICAL,
                                pairKey = pairKey,
                                firstBlocks = listOf(row[c].blockId),
                                secondBlocks = listOf(row[c + 1].blockId),
                                lineRect = LayoutRect(dividerCenterX - 3f, top + 12f, dividerCenterX + 3f, bottom - 12f),
                                spanStartPx = curX,
                                spanEndPx = nextRightX,
                                currentRatio = (colWidths[c] / pairW.coerceAtLeast(1f)).coerceIn(minR, maxR),
                                minRatio = minR,
                                maxRatio = maxR,
                                role = EdgeRole.SHARED_BETWEEN_BLOCKS,
                                ownerBlockId = row[c].blockId,
                            ),
                        )
                    } else {
                        // 多列行尾右边缘手柄：以 availRowW 为统一比例分母，maxF 精确等于 1.0 - 前序各列占比之和，
                        // 拉到最右时 sumDesired == 1.0f 触发 isLastFullFlush，100% 像素级精准对齐右侧！
                        val blockId = row[c].blockId
                        val minF = minWidthFractionFor(blockId)
                        val usedBeforeTailFrac = (0 until c)
                            .sumOf { colWidths[it].toDouble() }
                            .toFloat() / availRowW
                        val maxF = (1.0f - usedBeforeTailFrac).coerceIn(minF, 1.0f)
                        val startF = usedBeforeTailFrac.coerceIn(0f, (1.0f - minF).coerceAtLeast(0f))
                        dividers.add(
                            SharedDividerEdge(
                                id = "vr_${pageIndex}_${blockId.wireId}",
                                axis = DividerAxis.VERTICAL,
                                pairKey = "width:${blockId.wireId}",
                                firstBlocks = listOf(blockId),
                                secondBlocks = emptyList(),
                                lineRect = LayoutRect(rightX - 3f, top + 12f, rightX + 3f, bottom - 12f),
                                spanStartPx = curX,
                                spanEndPx = curX + availRowW,
                                currentRatio = actualFrac.coerceIn(minF, maxF),
                                minRatio = minF,
                                maxRatio = maxF,
                                role = EdgeRole.ROW_TAIL_RIGHT_EDGE,
                                ownerBlockId = blockId,
                                anchorStartFrac = startF,
                                anchorRightFrac = (startF + actualFrac).coerceIn(minF, 1.0f),
                            ),
                        )
                    }
                    curX = rightX + colGap
                }
            } else {
                // 单模块行：支持独立起始偏移 moduleStartFractions，确保拖右边缘仅改右边缘、拖左边缘仅改左边缘（右缘严格锚定）！
                val m = row[0]
                val minF = minWidthFractionFor(m.blockId)
                val startFrac = (proportions.moduleStartFractions[m.blockId] ?: 0f).coerceIn(0f, (1.0f - minF).coerceAtLeast(0f))
                val maxAvailW = (1.0f - startFrac).coerceAtLeast(minF)
                val frac = m.desiredWidthFraction.coerceIn(minF, maxAvailW)
                val leftX = margin + fullW * startFrac
                val rightX = if (startFrac + frac >= 0.985f) w - margin else min(w - margin, leftX + fullW * frac)
                val actualStartFrac = ((leftX - margin) / fullW).coerceIn(0f, (1.0f - minF).coerceAtLeast(0f))
                val actualFrac = ((rightX - leftX) / fullW).coerceIn(minF, 1.0f)
                val actualRightFrac = (actualStartFrac + actualFrac).coerceIn(minF, 1.0f)
                val resolvedSpan = matchStandardSpan(actualFrac) ?: when {
                    actualFrac >= 0.85f -> BlockSpan.FULL
                    actualFrac >= 0.60f -> BlockSpan.WIDE
                    actualFrac >= 0.42f -> BlockSpan.HALF
                    else -> BlockSpan.THIRD
                }
                placements.add(
                    BlockPlacement(
                        blockId = m.blockId,
                        rect = LayoutRect(leftX, top, rightX, bottom),
                        subPageIndex = m.subPageIndex,
                        span = resolvedSpan,
                        rowId = i,
                        widthFraction = actualFrac,
                    ),
                )
                // 右边缘手柄：左缘严格锚定在 actualStartFrac，拖右边缘仅改变右边缘
                dividers.add(
                    SharedDividerEdge(
                        id = "sr_${pageIndex}_${m.blockId.wireId}",
                        axis = DividerAxis.VERTICAL,
                        pairKey = "width:${m.blockId.wireId}",
                        firstBlocks = listOf(m.blockId),
                        secondBlocks = emptyList(),
                        lineRect = LayoutRect(rightX - 3f, top + 12f, rightX + 3f, bottom - 12f),
                        spanStartPx = margin,
                        spanEndPx = w - margin,
                        currentRatio = actualFrac,
                        minRatio = minF,
                        maxRatio = (1.0f - actualStartFrac).coerceAtLeast(minF),
                        role = EdgeRole.SOLO_RIGHT_EDGE,
                        ownerBlockId = m.blockId,
                        anchorStartFrac = actualStartFrac,
                        anchorRightFrac = actualRightFrac,
                    ),
                )
                // 左边缘手柄：右缘严格锚定在 actualRightFrac，拖左边缘仅移动左边缘（彻底修复 Issue 6）
                if (actualFrac > minF + 0.02f || actualStartFrac > 0.01f) {
                    dividers.add(
                        SharedDividerEdge(
                            id = "sl_${pageIndex}_${m.blockId.wireId}",
                            axis = DividerAxis.VERTICAL,
                            pairKey = "width_left:${m.blockId.wireId}",
                            firstBlocks = listOf(m.blockId),
                            secondBlocks = emptyList(),
                            lineRect = LayoutRect(leftX - 3f, top + 12f, leftX + 3f, bottom - 12f),
                            spanStartPx = margin,
                            spanEndPx = w - margin,
                            currentRatio = actualFrac,
                            minRatio = minF,
                            maxRatio = actualRightFrac.coerceAtLeast(minF),
                            role = EdgeRole.SOLO_LEFT_EDGE,
                            ownerBlockId = m.blockId,
                            anchorStartFrac = actualStartFrac,
                            anchorRightFrac = actualRightFrac,
                        ),
                    )
                }
            }
            cursorY = bottom + effectiveGap
        }

        // 产出相邻两行间的水平共享分隔边
        for (i in 0 until rCount - 1) {
            val h1 = (rowBottoms[i] - rowTops[i]).coerceAtLeast(1f)
            val h2 = (rowBottoms[i + 1] - rowTops[i + 1]).coerceAtLeast(1f)
            val combined = h1 + h2
            val minFirst = min(rowMin[i] * 0.88f, combined * 0.45f)
            val minSecond = min(rowMin[i + 1] * 0.88f, combined * 0.45f)
            val maxFirst = max(minFirst, min(rowMax[i] * 1.18f, combined - minSecond))
            val minR = (minFirst / combined).coerceIn(0.18f, 0.82f)
            val maxR = (maxFirst / combined).coerceIn(minR, 0.82f)
            val topIds = rows[i].map { it.blockId }
            val botIds = rows[i + 1].map { it.blockId }
            val pairKey = rowSplitKey(topIds, botIds)
            val dividerCenterY = (rowBottoms[i] + rowTops[i + 1]) * 0.5f
            dividers.add(
                SharedDividerEdge(
                    id = "h_${pageIndex}_$pairKey",
                    axis = DividerAxis.HORIZONTAL,
                    pairKey = pairKey,
                    firstBlocks = topIds,
                    secondBlocks = botIds,
                    lineRect = LayoutRect(margin + 12f, dividerCenterY - 3f, w - margin - 12f, dividerCenterY + 3f),
                    spanStartPx = rowTops[i],
                    spanEndPx = rowBottoms[i + 1],
                    currentRatio = (h1 / combined).coerceIn(minR, maxR),
                    minRatio = minR,
                    maxRatio = maxR,
                ),
            )
        }

        // 产出末行下边缘水平调节手柄，确保处于最后一行的任意模块均可拖动下边缘调整高度
        if (rCount >= 1) {
            val lastIdx = rCount - 1
            val lastIds = rows[lastIdx].map { it.blockId }
            val lastRowLeft = placements.filter { it.rowId == lastIdx }.minOfOrNull { it.rect.left } ?: (margin + 12f)
            val lastRowRight = placements.filter { it.rowId == lastIdx }.maxOfOrNull { it.rect.right } ?: (w - margin - 12f)
            val lastTop = rowTops[lastIdx]
            val lastBot = rowBottoms[lastIdx]
            val lastH = (lastBot - lastTop).coerceAtLeast(1f)
            val aboveUsed = (0 until lastIdx).sumOf { heights[it].toDouble() }.toFloat() +
                effectiveGap * max(0, rCount - 1)
            val maxAvailLastH = (usableH - aboveUsed).coerceAtLeast(lastH)
            val minLastH = min(max(110f, rowMin[lastIdx] * 0.72f), maxAvailLastH)
            val minR = (minLastH / usableH).coerceIn(0.10f, 0.90f)
            val maxR = (maxAvailLastH / usableH).coerceIn(minR, 0.98f)
            val curR = (lastH / usableH).coerceIn(minR, maxR)
            val pairKey = rowHeightKey(lastIds)
            dividers.add(
                SharedDividerEdge(
                    id = "hb_${pageIndex}_$pairKey",
                    axis = DividerAxis.HORIZONTAL,
                    pairKey = pairKey,
                    firstBlocks = lastIds,
                    secondBlocks = emptyList(),
                    lineRect = LayoutRect(lastRowLeft + 12f, lastBot - 3f, lastRowRight - 12f, lastBot + 3f),
                    spanStartPx = lastTop,
                    spanEndPx = lastTop + usableH,
                    currentRatio = curR,
                    minRatio = minR,
                    maxRatio = maxR,
                    role = EdgeRole.LAST_ROW_BOTTOM_EDGE,
                    ownerBlockId = lastIds.firstOrNull(),
                ),
            )
        }

        val lastBottom = placements.maxOfOrNull { it.rect.bottom } ?: usableTop
        val blankBelow = (footerLineY - lastBottom).coerceAtLeast(0f)
        val bottomBlankRatio = (blankBelow / h).coerceIn(0f, 1f)

        return CardPageLayout(
            pageIndex = pageIndex,
            pageCount = pageCount,
            designWidth = w,
            designHeight = h,
            margin = margin,
            headerRect = headerRect,
            usableTop = usableTop,
            usableBottom = usableBottom,
            footerLineY = footerLineY,
            blocks = placements,
            isCenteredSparse = isCenteredSparse,
            bottomBlankRatio = bottomBlankRatio,
            layoutPreset = preset,
            dividers = dividers,
        )
    }
}
