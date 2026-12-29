package com.auramusic.wiki.classic

import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min

/**
 * 年度作品墙独立分享模块布局与分页引擎（纯 JVM 可测，供 Compose 预览与 Canvas 导出 100% 同源共用）。
 *
 * 设计要点：
 * 1. 稳定 ID 去重：以 `work.key` 严格保证每件选中作品在全部页面中恰好出现一次，绝不同页/跨页重复或静默丢弃；
 * 2. 均衡分页 + 尾页独立重算：按画幅比例、主题密度与作品总数动态分页，最后一页按实际剩余数量重新构图；
 * 3. 三套艺术主题具备鲜明构图差异：
 *    - `ARCHIVE`（胶片档案）：高密度规整网格 + 编号 + 档案索引 + 紧凑间距；
 *    - `COLLAGE`（极简拼贴）：动态主视觉（综合贡献权重/封面视觉特征/顺序/空间，不固定第 1 项）+ 不对称有序伴随块；
 *    - `VINYL`（黑胶陈列）：按数量自适应陈列密度、唱片露出比例与货架层次；
 * 4. 全画幅适配：完整适配 9:16、1:1、4:5、3:2、16:9 及与其它模块同页联合排版。
 */
object AnnualWorkWallEngine {

    enum class WallTheme(val wireId: String, val label: String, val subtitle: String) {
        ARCHIVE("archive", "胶片档案", "高密度典藏编号画册，清晰呈现曲名与次数"),
        COLLAGE("collage", "极简拼贴", "动态主视觉焦点与不对称杂志拼贴"),
        VINYL("vinyl", "黑胶陈列", "黑胶封套、露边唱片与多层陈列架");

        companion object {
            fun fromWireId(raw: String?): WallTheme =
                entries.firstOrNull { it.wireId == raw } ?: ARCHIVE
        }
    }

    enum class WallMode(val wireId: String, val label: String) {
        CURATED("curated", "精选单卡"),
        FULL("full", "完整多卡");

        companion object {
            fun fromWireId(raw: String?): WallMode =
                entries.firstOrNull { it.wireId == raw } ?: CURATED
        }
    }

    data class WallConfig(
        val theme: WallTheme = WallTheme.ARCHIVE,
        val mode: WallMode = WallMode.CURATED,
        val isSquare: Boolean = false,
        val denseStoryGrid: Boolean = false,
        val excludedKeys: Set<String> = emptySet(),
    )

    data class CellPlacement(
        val work: AnnualWorkStat,
        val row: Int,
        val col: Int,
        val leftPx: Float,
        val topPx: Float,
        val sizePx: Float,
        val captionHeightPx: Float,
        val showCaption: Boolean,
        val isHero: Boolean = false,
        val indexNumber: Int = 0,
        val widthPx: Float = sizePx,
        val heightPx: Float = sizePx,
        val discPeekRatio: Float = 0.36f,
    ) {
        val rightPx: Float get() = leftPx + widthPx
        val bottomPx: Float get() = topPx + heightPx + captionHeightPx
    }

    enum class WallDensity(val wireId: String) {
        /** 混排紧凑模式（横向封面带 / 双行紧凑网格），与其它年度模块共页时不抢空间。 */
        COMPACT("compact"),

        /** 完整作品陈列模式（动态候选行列求解，16 件作品在 5 种画幅下单页完整呈现）。 */
        GALLERY("gallery"),
    }

    data class WallCardPlan(
        val pageIndex: Int,
        val totalPages: Int,
        val columns: Int,
        val rows: Int,
        val cells: List<CellPlacement>,
        val overflowCount: Int,
        val totalIncludedWorks: Int,
        val theme: WallTheme,
        val isSquare: Boolean,
        val layoutStyleTag: String = "",
        val density: WallDensity = WallDensity.GALLERY,
    )

    /**
     * 过滤掉用户手动隐藏的作品并按稳定 ID (`key`) 去重，按真实数据规划单张或多张作品墙布局。
     */
    fun planWall(
        works: List<AnnualWorkStat>,
        config: WallConfig,
        contentLeftPx: Float = 72f,
        contentTopPx: Float = 260f,
        contentWidthPx: Float = 936f,
        contentHeightPx: Float = if (config.isSquare) 660f else 1440f,
    ): List<WallCardPlan> {
        val seenKeys = LinkedHashSet<String>(works.size)
        val visible = ArrayList<AnnualWorkStat>(works.size)
        for (w in works) {
            if (w.key in config.excludedKeys) continue
            if (seenKeys.add(w.key)) {
                visible.add(w)
            }
        }
        if (visible.isEmpty()) {
            return listOf(
                WallCardPlan(
                    pageIndex = 0,
                    totalPages = 1,
                    columns = 0,
                    rows = 0,
                    cells = emptyList(),
                    overflowCount = 0,
                    totalIncludedWorks = 0,
                    theme = config.theme,
                    isSquare = config.isSquare,
                    layoutStyleTag = "empty",
                ),
            )
        }

        val isWideBox = contentWidthPx > contentHeightPx * 1.22f
        val isCompactBox = contentHeightPx < 460f || contentWidthPx < 520f
        val density = if (isCompactBox || (config.mode == WallMode.CURATED && contentHeightPx < 620f)) {
            WallDensity.COMPACT
        } else {
            WallDensity.GALLERY
        }
        val maxPerCard = resolveMaxPerCard(
            config = config,
            contentWidthPx = contentWidthPx,
            contentHeightPx = contentHeightPx,
            isWideBox = isWideBox,
            isCompactBox = isCompactBox,
            totalCount = visible.size,
        )

        val pages: List<List<AnnualWorkStat>> = when {
            config.mode == WallMode.CURATED -> listOf(visible.take(maxPerCard))
            else -> paginateBalanced(visible, maxPerCard)
        }
        val totalPages = pages.size

        var globalOffset = 0
        return pages.mapIndexed { pageIdx, pageWorks ->
            val startIndex = globalOffset
            globalOffset += pageWorks.size
            val overflow = if (pageIdx == totalPages - 1) {
                (visible.size - pages.sumOf { it.size }).coerceAtLeast(0)
            } else {
                0
            }
            layoutSingleCard(
                pageWorks = pageWorks,
                pageIndex = pageIdx,
                totalPages = totalPages,
                startIndex = startIndex,
                overflowCount = overflow,
                totalIncludedWorks = visible.size,
                config = config,
                density = density,
                contentLeftPx = contentLeftPx,
                contentTopPx = contentTopPx,
                contentWidthPx = contentWidthPx,
                contentHeightPx = contentHeightPx,
            )
        }
    }

    private const val MIN_GALLERY_COVER_PX = 50f
    private const val MIN_CURATED_COVER_PX = 56f

    /**
     * Round 6：基于真实容器尺寸、主题特征与最小可读封面尺寸动态计算单页容量：
     * - 无论是精选混排（CURATED）还是完整陈列（FULL），只要当前容器在最小可读尺寸内能够放下全部真实作品（≤ 16 部），
     *   就优先完整呈现全部 16 张封面（绝不人为截断到 10 张并折叠为「+6 部更多作品」）；
     * - 仅当容器本身极窄/极矮（如 1/3 窄列或超矮混排条）导致 16 张低于可读阈值时，动态向下求最大可读数量；
     * - 超过 16 件且 FULL 模式无法单页保证可读性时自动均衡分页。
     */
    private fun resolveMaxPerCard(
        config: WallConfig,
        contentWidthPx: Float,
        contentHeightPx: Float,
        isWideBox: Boolean,
        isCompactBox: Boolean,
        totalCount: Int,
    ): Int {
        val aspectW = if (config.theme == WallTheme.VINYL) 1.20f else 1.0f
        val candidateN = totalCount.coerceAtMost(16)
        if (config.mode == WallMode.CURATED) {
            if (candidateN > 0) {
                val minCover = if (isCompactBox) 64f else MIN_CURATED_COVER_PX
                val fullFit = pickOptimalGrid(
                    count = candidateN,
                    availW = contentWidthPx,
                    availH = contentHeightPx,
                    gapX = 10f,
                    gapY = 10f,
                    cellAspectWOverH = aspectW,
                    captionH = 0f,
                )
                if (fullFit.cellH >= minCover) {
                    return candidateN
                }
                // 容器确实过小时，动态找到满足可读阈值的最大封面数量，避免无意义截断
                for (k in (candidateN - 1) downTo 4) {
                    val tryFit = pickOptimalGrid(
                        count = k,
                        availW = contentWidthPx,
                        availH = contentHeightPx,
                        gapX = 10f,
                        gapY = 10f,
                        cellAspectWOverH = aspectW,
                        captionH = 0f,
                    )
                    if (tryFit.cellH >= minCover) {
                        return k
                    }
                }
                return candidateN.coerceAtMost(4)
            }
            return 4
        }
        // FULL 模式：优先保证 <= 16 件在全 5 种画幅下单页呈现，通过候选行列求最优边长验证可读性
        if (candidateN > 0) {
            val best = pickOptimalGrid(
                count = candidateN,
                availW = contentWidthPx,
                availH = contentHeightPx,
                gapX = 12f,
                gapY = 12f,
                cellAspectWOverH = aspectW,
                captionH = 0f,
            )
            if (best.cellH >= MIN_GALLERY_COVER_PX) {
                return 16
            }
        }
        return when {
            config.isSquare -> 12
            isCompactBox -> 8
            isWideBox -> 12
            else -> 16
        }
    }

    internal data class GridChoice(
        val columns: Int,
        val rows: Int,
        val cellW: Float,
        val cellH: Float,
        val score: Float,
    )

    /**
     * 枚举候选列数（1..8），综合封面面积、画布利用率与末行均衡度选出最优网格。
     */
    internal fun pickOptimalGrid(
        count: Int,
        availW: Float,
        availH: Float,
        gapX: Float,
        gapY: Float,
        cellAspectWOverH: Float = 1f,
        captionH: Float = 0f,
    ): GridChoice {
        val safeW = max(120f, availW)
        val safeH = max(90f, availH)
        if (count <= 1) {
            val h = floor(min(safeH - captionH, safeW / cellAspectWOverH).coerceAtLeast(48f))
            val w = floor(min(safeW, h * cellAspectWOverH))
            return GridChoice(1, 1, w, h, w * h)
        }
        val maxCols = min(count, 8)
        var best: GridChoice? = null
        val canvasArea = safeW * safeH
        for (cols in 1..maxCols) {
            val rows = ceil(count.toDouble() / cols.toDouble()).toInt().coerceAtLeast(1)
            val maxCellW = (safeW - gapX * (cols - 1)) / cols.toFloat()
            val maxCellH = ((safeH - gapY * (rows - 1)) / rows.toFloat()) - captionH
            if (maxCellW <= 12f || maxCellH <= 12f) continue
            val cellH = floor(min(maxCellH, maxCellW / cellAspectWOverH)).coerceAtLeast(12f)
            val cellW = floor(min(maxCellW, cellH * cellAspectWOverH)).coerceAtLeast(12f)
            val totalCoverArea = count * cellW * cellH
            val utilization = (totalCoverArea / canvasArea).coerceIn(0f, 1f)
            val emptySlots = cols * rows - count
            val balancePenalty = 1f - (emptySlots.toFloat() / (cols * rows).toFloat()) * 0.28f
            val gridAspect = (cols * cellW + (cols - 1) * gapX) / max(1f, rows * (cellH + captionH) + (rows - 1) * gapY)
            val boxAspect = safeW / safeH
            val aspectHarmony = 1f - (abs(gridAspect - boxAspect) / max(gridAspect, boxAspect)).coerceIn(0f, 0.7f) * 0.22f
            val score = cellH * cellW * (0.55f + utilization * 0.45f) * balancePenalty * aspectHarmony
            if (best == null || score > best.score) {
                best = GridChoice(cols, rows, cellW, cellH, score)
            }
        }
        if (best != null) return best
        val fallbackCols = min(count, 2).coerceAtLeast(1)
        val fallbackRows = ceil(count.toDouble() / fallbackCols.toDouble()).toInt().coerceAtLeast(1)
        val fbMaxW = ((safeW - gapX * (fallbackCols - 1)) / fallbackCols.toFloat()).coerceAtLeast(8f)
        val fbMaxH = (((safeH - gapY * (fallbackRows - 1)) / fallbackRows.toFloat()) - captionH).coerceAtLeast(8f)
        val fbH = floor(min(fbMaxH, fbMaxW / cellAspectWOverH)).coerceAtLeast(8f)
        val fbW = floor(min(fbMaxW, fbH * cellAspectWOverH)).coerceAtLeast(8f)
        return GridChoice(fallbackCols, fallbackRows, fbW, fbH, 1f)
    }

    /**
     * 均衡分页算法：当作品总数超过单页上限时，避免产生“12 + 1”或“12 + 4”的极端失衡尾页，
     * 优先按总页数均分（例如 16 件上限 12 时拆为 8 + 8，20 件拆为 10 + 10）。
     */
    private fun paginateBalanced(
        visible: List<AnnualWorkStat>,
        maxPerCard: Int,
    ): List<List<AnnualWorkStat>> {
        val total = visible.size
        if (total <= maxPerCard) return listOf(visible)
        val pageCount = ceil(total.toDouble() / maxPerCard.toDouble()).toInt().coerceAtLeast(1)
        val baseSize = total / pageCount
        val extra = total % pageCount
        val pages = ArrayList<List<AnnualWorkStat>>(pageCount)
        var cursor = 0
        for (p in 0 until pageCount) {
            val size = baseSize + if (p < extra) 1 else 0
            pages.add(visible.subList(cursor, cursor + size))
            cursor += size
        }
        return pages
    }

    /**
     * COLLAGE 动态主视觉选取：
     * 综合贡献频次、封面可用性、封面键稳定视觉权重、用户顺序与页码，绝不固定锁定第 1 项，也不凭曲名推断重要性。
     */
    internal fun selectCollageHeroIndex(
        pageWorks: List<AnnualWorkStat>,
        pageIndex: Int,
        aspectRatio: Float,
    ): Int {
        if (pageWorks.size <= 1) return 0
        val maxCount = pageWorks.maxOf { it.count }.coerceAtLeast(1).toFloat()
        var bestIdx = 0
        var bestScore = Float.NEGATIVE_INFINITY
        val preferAltOffset = if (pageIndex % 2 == 1 && pageWorks.size >= 3) 1 else 0
        pageWorks.forEachIndexed { idx, work ->
            val countRatio = work.count.toFloat() / maxCount
            val hasCoverBonus = if (work.coverUrl.isNotBlank()) 0.35f else -0.40f
            // 基于稳定 key 的视觉对比权重（模拟封面色相/对比度多样性，非作品名）
            val keyHash = abs(work.key.hashCode() * 31 + pageIndex * 17) % 100
            val visualBalanceScore = (keyHash / 100f) * 0.28f
            // 温和保留用户排序前列权重，但在第 2 页起适当错开首项避免每页雷同
            val orderDist = abs(idx - preferAltOffset).toFloat()
            val orderScore = (1f - (orderDist / pageWorks.size.toFloat())) * 0.25f
            val wideBonus = if (aspectRatio > 1.2f && work.key.startsWith("album:")) 0.08f else 0f
            val score = countRatio * 0.52f + hasCoverBonus + visualBalanceScore + orderScore + wideBonus
            if (score > bestScore) {
                bestScore = score
                bestIdx = idx
            }
        }
        return bestIdx
    }

    private fun layoutSingleCard(
        pageWorks: List<AnnualWorkStat>,
        pageIndex: Int,
        totalPages: Int,
        startIndex: Int,
        overflowCount: Int,
        totalIncludedWorks: Int,
        config: WallConfig,
        density: WallDensity,
        contentLeftPx: Float,
        contentTopPx: Float,
        contentWidthPx: Float,
        contentHeightPx: Float,
    ): WallCardPlan {
        // 紧凑混排模式（与其它模块共页或被拖拽缩小时）：无论 4–16 件均走紧凑网格，零臃肿文字卡并标记 WallDensity.COMPACT
        val rawPlan = if (density == WallDensity.COMPACT && (contentHeightPx < 460f || contentWidthPx < 520f)) {
            layoutCompactStripOrGrid(
                pageWorks = pageWorks,
                pageIndex = pageIndex,
                totalPages = totalPages,
                startIndex = startIndex,
                overflowCount = overflowCount,
                totalIncludedWorks = totalIncludedWorks,
                config = config,
                contentLeftPx = contentLeftPx,
                contentTopPx = contentTopPx,
                contentWidthPx = contentWidthPx,
                contentHeightPx = contentHeightPx,
            )
        } else {
            when (config.theme) {
                WallTheme.COLLAGE -> layoutCollageAdaptive(
                    pageWorks = pageWorks,
                    pageIndex = pageIndex,
                    totalPages = totalPages,
                    startIndex = startIndex,
                    overflowCount = overflowCount,
                    totalIncludedWorks = totalIncludedWorks,
                    config = config,
                    contentLeftPx = contentLeftPx,
                    contentTopPx = contentTopPx,
                    contentWidthPx = contentWidthPx,
                    contentHeightPx = contentHeightPx,
                )
                WallTheme.VINYL -> layoutVinylAdaptive(
                    pageWorks = pageWorks,
                    pageIndex = pageIndex,
                    totalPages = totalPages,
                    startIndex = startIndex,
                    overflowCount = overflowCount,
                    totalIncludedWorks = totalIncludedWorks,
                    config = config,
                    contentLeftPx = contentLeftPx,
                    contentTopPx = contentTopPx,
                    contentWidthPx = contentWidthPx,
                    contentHeightPx = contentHeightPx,
                )
                WallTheme.ARCHIVE -> layoutArchiveAdaptive(
                    pageWorks = pageWorks,
                    pageIndex = pageIndex,
                    totalPages = totalPages,
                    startIndex = startIndex,
                    overflowCount = overflowCount,
                    totalIncludedWorks = totalIncludedWorks,
                    config = config,
                    contentLeftPx = contentLeftPx,
                    contentTopPx = contentTopPx,
                    contentWidthPx = contentWidthPx,
                    contentHeightPx = contentHeightPx,
                )
            }
        }
        return clampPlanToBounds(rawPlan, contentLeftPx, contentTopPx, contentWidthPx, contentHeightPx)
    }

    /**
     * 数学级零溢出安全网：在极窄列（如 1/3 自定义列宽）或极矮容器下，
     * 保证每张封面的右缘/下缘严格处于容器内部，杜绝半张封面被圆角裁切。
     */
    private fun clampPlanToBounds(
        plan: WallCardPlan,
        contentLeftPx: Float,
        contentTopPx: Float,
        contentWidthPx: Float,
        contentHeightPx: Float,
    ): WallCardPlan {
        if (plan.cells.isEmpty() || contentWidthPx <= 4f || contentHeightPx <= 4f) return plan
        val minL = plan.cells.minOf { it.leftPx }
        val minT = plan.cells.minOf { it.topPx }
        val maxR = plan.cells.maxOf { it.rightPx }
        val maxB = plan.cells.maxOf { it.bottomPx }
        val curW = (maxR - minL).coerceAtLeast(1f)
        val curH = (maxB - minT).coerceAtLeast(1f)
        val boundR = contentLeftPx + contentWidthPx
        val boundB = contentTopPx + contentHeightPx
        val overflows = minL < contentLeftPx - 0.5f || minT < contentTopPx - 0.5f || maxR > boundR + 0.5f || maxB > boundB + 0.5f
        if (!overflows) return plan
        val scale = min(1f, min(contentWidthPx / curW, contentHeightPx / curH))
        val scaledW = curW * scale
        val scaledH = curH * scale
        val dstL = contentLeftPx + ((contentWidthPx - scaledW) * 0.5f).coerceAtLeast(0f)
        val dstT = contentTopPx + ((contentHeightPx - scaledH) * 0.5f).coerceAtLeast(0f)
        val fitted = plan.cells.map { c ->
            val nl = dstL + (c.leftPx - minL) * scale
            val nt = dstT + (c.topPx - minT) * scale
            val nw = (c.widthPx * scale).coerceAtLeast(4f)
            val nh = (c.heightPx * scale).coerceAtLeast(4f)
            c.copy(
                leftPx = nl,
                topPx = nt,
                sizePx = (c.sizePx * scale).coerceAtLeast(4f),
                captionHeightPx = c.captionHeightPx * scale,
                widthPx = nw,
                heightPx = nh,
            )
        }
        return plan.copy(cells = fitted)
    }

    /**
     * Compact 混排紧凑模式：自动按容器宽高重排为单行封面带或双行封面网格，保持 1:1 封面比例且不加臃肿文字卡。
     */
    private fun layoutCompactStripOrGrid(
        pageWorks: List<AnnualWorkStat>,
        pageIndex: Int,
        totalPages: Int,
        startIndex: Int,
        overflowCount: Int,
        totalIncludedWorks: Int,
        config: WallConfig,
        contentLeftPx: Float,
        contentTopPx: Float,
        contentWidthPx: Float,
        contentHeightPx: Float,
    ): WallCardPlan {
        val count = pageWorks.size
        val gap = 10f
        val aspectW = if (config.theme == WallTheme.VINYL) 1.24f else 1.0f
        val choice = pickOptimalGrid(
            count = count,
            availW = contentWidthPx,
            availH = contentHeightPx,
            gapX = gap,
            gapY = gap,
            cellAspectWOverH = aspectW,
            captionH = 0f,
        )
        val totalGridH = choice.rows * choice.cellH + (choice.rows - 1) * gap
        val startY = contentTopPx + ((contentHeightPx - totalGridH) / 2f).coerceAtLeast(0f)
        val cells = ArrayList<CellPlacement>(count)
        for (r in 0 until choice.rows) {
            val rowStart = r * choice.columns
            val rowEnd = min(count, rowStart + choice.columns)
            val rowCount = rowEnd - rowStart
            val rowW = rowCount * choice.cellW + (rowCount - 1) * gap
            val rowStartX = contentLeftPx + ((contentWidthPx - rowW) / 2f).coerceAtLeast(0f)
            val top = startY + r * (choice.cellH + gap)
            for (c in 0 until rowCount) {
                val idx = rowStart + c
                val left = rowStartX + c * (choice.cellW + gap)
                cells.add(
                    CellPlacement(
                        work = pageWorks[idx],
                        row = r,
                        col = c,
                        leftPx = left,
                        topPx = top,
                        sizePx = choice.cellH,
                        captionHeightPx = 0f,
                        showCaption = false,
                        isHero = false,
                        indexNumber = startIndex + idx + 1,
                        widthPx = choice.cellW,
                        heightPx = choice.cellH,
                        discPeekRatio = if (config.theme == WallTheme.VINYL) 0.30f else 0f,
                    ),
                )
            }
        }
        return WallCardPlan(
            pageIndex = pageIndex,
            totalPages = totalPages,
            columns = choice.columns,
            rows = choice.rows,
            cells = cells,
            overflowCount = overflowCount,
            totalIncludedWorks = totalIncludedWorks,
            theme = config.theme,
            isSquare = config.isSquare,
            layoutStyleTag = "compact_${config.theme.wireId}_${choice.columns}x${choice.rows}_n$count",
            density = WallDensity.COMPACT,
        )
    }

    /**
     * ARCHIVE（胶片档案）：基于候选行列优化器动态布局，封面优先，仅在宽松数量（<= 8 且高度充足）下附带底部简洁索引文字。
     */
    private fun layoutArchiveAdaptive(
        pageWorks: List<AnnualWorkStat>,
        pageIndex: Int,
        totalPages: Int,
        startIndex: Int,
        overflowCount: Int,
        totalIncludedWorks: Int,
        config: WallConfig,
        contentLeftPx: Float,
        contentTopPx: Float,
        contentWidthPx: Float,
        contentHeightPx: Float,
    ): WallCardPlan {
        val count = pageWorks.size
        val gapPx = if (count >= 12) 11f else 14f
        // 封面优先：当作品数 >= 9 或画布紧凑时采用紧凑封面叠加编号/短标，不再为每张封面消耗 74px 文字卡片
        val showCaption = count <= 8 && !config.isSquare && contentHeightPx >= 560f
        val captionHeightPx = if (showCaption) 56f else 0f

        val choice = pickOptimalGrid(
            count = count,
            availW = contentWidthPx,
            availH = contentHeightPx,
            gapX = gapPx,
            gapY = gapPx,
            cellAspectWOverH = 1f,
            captionH = captionHeightPx,
        )
        val columns = choice.columns
        val rows = choice.rows
        val cellSize = choice.cellH

        val totalGridH = rows * (cellSize + captionHeightPx) + (rows - 1) * gapPx
        val startY = contentTopPx + ((contentHeightPx - totalGridH) / 2f).coerceAtLeast(0f)

        val cells = ArrayList<CellPlacement>(count)
        for (r in 0 until rows) {
            val rowStart = r * columns
            val rowEnd = min(count, rowStart + columns)
            val rowCount = rowEnd - rowStart
            val rowW = rowCount * cellSize + (rowCount - 1) * gapPx
            val rowStartX = contentLeftPx + ((contentWidthPx - rowW) / 2f).coerceAtLeast(0f)
            val top = startY + r * (cellSize + captionHeightPx + gapPx)
            for (c in 0 until rowCount) {
                val idx = rowStart + c
                val left = rowStartX + c * (cellSize + gapPx)
                cells.add(
                    CellPlacement(
                        work = pageWorks[idx],
                        row = r,
                        col = c,
                        leftPx = left,
                        topPx = top,
                        sizePx = cellSize,
                        captionHeightPx = captionHeightPx,
                        showCaption = showCaption,
                        isHero = count == 1,
                        indexNumber = startIndex + idx + 1,
                    ),
                )
            }
        }

        return WallCardPlan(
            pageIndex = pageIndex,
            totalPages = totalPages,
            columns = columns,
            rows = rows,
            cells = cells,
            overflowCount = overflowCount,
            totalIncludedWorks = totalIncludedWorks,
            theme = config.theme,
            isSquare = config.isSquare,
            layoutStyleTag = "archive_${columns}x${rows}_n$count",
            density = WallDensity.GALLERY,
        )
    }

    /**
     * VINYL（黑胶陈列）：按候选行列优化器自适应 1–16 件陈列密度、唱片露出比例与陈列架，确保 16 件单页清晰展示且零重叠。
     */
    private fun layoutVinylAdaptive(
        pageWorks: List<AnnualWorkStat>,
        pageIndex: Int,
        totalPages: Int,
        startIndex: Int,
        overflowCount: Int,
        totalIncludedWorks: Int,
        config: WallConfig,
        contentLeftPx: Float,
        contentTopPx: Float,
        contentWidthPx: Float,
        contentHeightPx: Float,
    ): WallCardPlan {
        val count = pageWorks.size
        val discPeek = when {
            count <= 2 -> 0.42f
            count <= 6 -> 0.36f
            count <= 10 -> 0.30f
            else -> 0.26f
        }
        val gapX = if (count >= 12) 14f else 20f
        val gapY = if (count >= 12) 14f else 20f
        val showCaption = count <= 6 && !config.isSquare && contentHeightPx >= 580f
        val captionHeightPx = if (showCaption) 62f else 0f

        val cellAspectWOverH = 1f + discPeek * 0.72f
        val choice = pickOptimalGrid(
            count = count,
            availW = contentWidthPx,
            availH = contentHeightPx,
            gapX = gapX,
            gapY = gapY,
            cellAspectWOverH = cellAspectWOverH,
            captionH = captionHeightPx,
        )
        val columns = choice.columns
        val rows = choice.rows
        val cellW = choice.cellW
        val cellH = choice.cellH

        val totalGridH = rows * (cellH + captionHeightPx) + (rows - 1) * gapY
        val startY = contentTopPx + ((contentHeightPx - totalGridH) / 2f).coerceAtLeast(0f)

        val cells = ArrayList<CellPlacement>(count)
        for (r in 0 until rows) {
            val rowStart = r * columns
            val rowEnd = min(count, rowStart + columns)
            val rowCount = rowEnd - rowStart
            val rowW = rowCount * cellW + (rowCount - 1) * gapX
            val rowStartX = contentLeftPx + ((contentWidthPx - rowW) / 2f).coerceAtLeast(0f)
            val top = startY + r * (cellH + captionHeightPx + gapY)
            for (c in 0 until rowCount) {
                val idx = rowStart + c
                val left = rowStartX + c * (cellW + gapX)
                cells.add(
                    CellPlacement(
                        work = pageWorks[idx],
                        row = r,
                        col = c,
                        leftPx = left,
                        topPx = top,
                        sizePx = cellH,
                        captionHeightPx = captionHeightPx,
                        showCaption = showCaption,
                        isHero = count <= 2 && idx == 0,
                        indexNumber = startIndex + idx + 1,
                        widthPx = cellW,
                        heightPx = cellH,
                        discPeekRatio = discPeek,
                    ),
                )
            }
        }

        return WallCardPlan(
            pageIndex = pageIndex,
            totalPages = totalPages,
            columns = columns,
            rows = rows,
            cells = cells,
            overflowCount = overflowCount,
            totalIncludedWorks = totalIncludedWorks,
            theme = config.theme,
            isSquare = config.isSquare,
            layoutStyleTag = "vinyl_${columns}x${rows}_n$count",
            density = WallDensity.GALLERY,
        )
    }

    /**
     * COLLAGE（极简拼贴）：彻底按当页实际剩余数量（1, 2, 3, 4, 5–6, 7–9, 10–16）与画幅比例动态构图，
     * 绝不把固定“2×2 HERO + 2 侧图”套用在稀疏尾页上，杜绝大面积孤立空白。
     */
    private fun layoutCollageAdaptive(
        pageWorks: List<AnnualWorkStat>,
        pageIndex: Int,
        totalPages: Int,
        startIndex: Int,
        overflowCount: Int,
        totalIncludedWorks: Int,
        config: WallConfig,
        contentLeftPx: Float,
        contentTopPx: Float,
        contentWidthPx: Float,
        contentHeightPx: Float,
    ): WallCardPlan {
        val count = pageWorks.size
        val aspect = contentWidthPx / contentHeightPx.coerceAtLeast(1f)
        val isWideBox = aspect > 1.22f
        val gap = if (config.isSquare) 10f else 12f

        // 动态选定主视觉并重排：保证所有作品恰好出现一次
        val heroIdx = selectCollageHeroIndex(pageWorks, pageIndex, aspect)
        val heroWork = pageWorks[heroIdx]
        val others = pageWorks.filterIndexed { i, _ -> i != heroIdx }
        val heroGlobalNum = startIndex + heroIdx + 1
        val otherGlobalNums = pageWorks.indices.filter { it != heroIdx }.map { startIndex + it + 1 }

        val cells = ArrayList<CellPlacement>(count)

        // 1 件：单张居中铺满主视觉
        if (count == 1) {
            val size = floor(min(contentWidthPx, contentHeightPx)).coerceAtLeast(16f)
            val left = contentLeftPx + (contentWidthPx - size) / 2f
            val top = contentTopPx + (contentHeightPx - size) / 2f
            cells.add(
                CellPlacement(
                    work = heroWork,
                    row = 0,
                    col = 0,
                    leftPx = left,
                    topPx = top,
                    sizePx = size,
                    captionHeightPx = 0f,
                    showCaption = false,
                    isHero = true,
                    indexNumber = heroGlobalNum,
                ),
            )
            return WallCardPlan(pageIndex, totalPages, 1, 1, cells, overflowCount, totalIncludedWorks, config.theme, config.isSquare, "collage_solo_1")
        }

        // 2 件：60/40 非对称双拼（严格保持 1:1 专辑封面比例，绝不裁成 16:9 长条）
        if (count == 2) {
            if (isWideBox || config.isSquare) {
                val heroSize = floor(min(contentHeightPx, (contentWidthPx - gap) * 0.58f)).coerceAtLeast(16f)
                val secSize = floor(min(heroSize * 0.80f, contentWidthPx - gap - heroSize)).coerceAtLeast(16f)
                val totalW = heroSize + gap + secSize
                val sx = contentLeftPx + (contentWidthPx - totalW) / 2f
                val sy = contentTopPx + (contentHeightPx - heroSize) / 2f
                cells.add(CellPlacement(heroWork, 0, 0, sx, sy, heroSize, 0f, false, true, heroGlobalNum, heroSize, heroSize))
                cells.add(CellPlacement(others[0], 0, 1, sx + heroSize + gap, sy + (heroSize - secSize) / 2f, secSize, 0f, false, false, otherGlobalNums[0], secSize, secSize))
                return WallCardPlan(pageIndex, totalPages, 2, 1, cells, overflowCount, totalIncludedWorks, config.theme, config.isSquare, "collage_duo_wide")
            } else {
                val availH = contentHeightPx - gap
                val heroH = floor(min(contentWidthPx, availH * 0.60f)).coerceAtLeast(16f)
                val secH = floor(min(contentWidthPx * 0.78f, availH - heroH)).coerceAtLeast(16f)
                val totalH = heroH + gap + secH
                val sy = contentTopPx + (contentHeightPx - totalH) / 2f
                val heroX = contentLeftPx + (contentWidthPx - heroH) / 2f
                val secX = contentLeftPx + (contentWidthPx - secH) / 2f
                cells.add(CellPlacement(heroWork, 0, 0, heroX, sy, heroH, 0f, false, true, heroGlobalNum, heroH, heroH))
                cells.add(CellPlacement(others[0], 1, 0, secX, sy + heroH + gap, secH, 0f, false, false, otherGlobalNums[0], secH, secH))
                return WallCardPlan(pageIndex, totalPages, 1, 2, cells, overflowCount, totalIncludedWorks, config.theme, config.isSquare, "collage_duo_tall")
            }
        }

        // 3 件：横幅/方图采用左主图 + 右 2 竖排；竖幅采用上主图 + 下 2 并排（全部严格 1:1 正方形，零裁切）
        if (count == 3) {
            if (isWideBox || config.isSquare) {
                val unit = floor(min((contentWidthPx - gap * 2) / 3f, (contentHeightPx - gap) / 2f)).coerceAtLeast(16f)
                val heroSize = unit * 2f + gap
                val totalW = heroSize + gap + unit
                val totalH = heroSize
                val sx = contentLeftPx + (contentWidthPx - totalW) / 2f
                val sy = contentTopPx + (contentHeightPx - totalH) / 2f
                cells.add(CellPlacement(heroWork, 0, 0, sx, sy, heroSize, 0f, false, true, heroGlobalNum))
                cells.add(CellPlacement(others[0], 0, 1, sx + heroSize + gap, sy, unit, 0f, false, false, otherGlobalNums[0]))
                cells.add(CellPlacement(others[1], 1, 1, sx + heroSize + gap, sy + unit + gap, unit, 0f, false, false, otherGlobalNums[1]))
                return WallCardPlan(pageIndex, totalPages, 3, 2, cells, overflowCount, totalIncludedWorks, config.theme, config.isSquare, "collage_trio_wide")
            } else {
                val unit = floor(min((contentWidthPx - gap) / 2f, (contentHeightPx - gap * 2) / 3f)).coerceAtLeast(16f)
                val heroSize = unit * 2f + gap
                val totalW = heroSize
                val totalH = heroSize + gap + unit
                val sx = contentLeftPx + (contentWidthPx - totalW) / 2f
                val sy = contentTopPx + (contentHeightPx - totalH) / 2f
                cells.add(CellPlacement(heroWork, 0, 0, sx, sy, heroSize, 0f, false, true, heroGlobalNum))
                cells.add(CellPlacement(others[0], 1, 0, sx, sy + heroSize + gap, unit, 0f, false, false, otherGlobalNums[0]))
                cells.add(CellPlacement(others[1], 1, 1, sx + unit + gap, sy + heroSize + gap, unit, 0f, false, false, otherGlobalNums[1]))
                return WallCardPlan(pageIndex, totalPages, 2, 3, cells, overflowCount, totalIncludedWorks, config.theme, config.isSquare, "collage_trio_tall")
            }
        }

        // 4 件：全部严格保持 1:1 正方形封面，彻底杜绝将正方形封面强行拉宽成 16:9 截断画面的问题！
        if (count == 4) {
            if (isWideBox) {
                // 宽幅 4 件：1 行 4 格大尺寸 1:1 正方形（首张主视觉略大 1.25× 突出焦点，其余 3 张等比方图）
                val unit = floor(min((contentWidthPx - gap * 3) / 4.28f, contentHeightPx / 1.25f)).coerceAtLeast(16f)
                val heroSize = floor(min(contentHeightPx, unit * 1.25f)).coerceAtLeast(16f)
                val totalW = heroSize + gap * 3f + unit * 3f
                val sx = contentLeftPx + (contentWidthPx - totalW) / 2f
                val syHero = contentTopPx + (contentHeightPx - heroSize) / 2f
                val syTile = contentTopPx + (contentHeightPx - unit) / 2f
                cells.add(CellPlacement(heroWork, 0, 0, sx, syHero, heroSize, 0f, false, true, heroGlobalNum, heroSize, heroSize))
                for (i in 0 until 3) {
                    cells.add(CellPlacement(others[i], 0, i + 1, sx + heroSize + gap + i * (unit + gap), syTile, unit, 0f, false, false, otherGlobalNums[i], unit, unit))
                }
                return WallCardPlan(pageIndex, totalPages, 4, 1, cells, overflowCount, totalIncludedWorks, config.theme, config.isSquare, "collage_quad_wide")
            } else if (config.isSquare) {
                val unit = floor((min(contentWidthPx, contentHeightPx) - gap) / 2f).coerceAtLeast(16f)
                val total = unit * 2f + gap
                val sx = contentLeftPx + (contentWidthPx - total) / 2f
                val sy = contentTopPx + (contentHeightPx - total) / 2f
                val ordered = listOf(heroWork to heroGlobalNum) + others.zip(otherGlobalNums)
                ordered.forEachIndexed { idx, (w, num) ->
                    val r = idx / 2
                    val c = idx % 2
                    cells.add(CellPlacement(w, r, c, sx + c * (unit + gap), sy + r * (unit + gap), unit, 0f, false, idx == 0, num))
                }
                return WallCardPlan(pageIndex, totalPages, 2, 2, cells, overflowCount, totalIncludedWorks, config.theme, config.isSquare, "collage_quad_square")
            } else {
                // 竖幅 4 件：顶部 1:1 大主图（居左或居中）+ 底部 3 格等宽 1:1 正方形（全部 1:1 零裁切）
                val unit = floor(min((contentWidthPx - gap * 2) / 3f, (contentHeightPx - gap) / 3.2f)).coerceAtLeast(16f)
                val heroSize = floor(min(contentWidthPx, min(unit * 2.18f, contentHeightPx - gap - unit))).coerceAtLeast(16f)
                val rowW = unit * 3f + gap * 2f
                val totalH = heroSize + gap + unit
                val sxHero = contentLeftPx + (contentWidthPx - heroSize) / 2f
                val sxRow = contentLeftPx + (contentWidthPx - rowW) / 2f
                val sy = contentTopPx + (contentHeightPx - totalH) / 2f
                cells.add(CellPlacement(heroWork, 0, 0, sxHero, sy, heroSize, 0f, false, true, heroGlobalNum, heroSize, heroSize))
                for (i in 0 until 3) {
                    cells.add(CellPlacement(others[i], 1, i, sxRow + i * (unit + gap), sy + heroSize + gap, unit, 0f, false, false, otherGlobalNums[i], unit, unit))
                }
                return WallCardPlan(pageIndex, totalPages, 3, 2, cells, overflowCount, totalIncludedWorks, config.theme, config.isSquare, "collage_quad_tall")
            }
        }

        // 5+ 件：全部严格保持 1:1 正方形封面！绝不拉宽成 16:9 截断画面，支持 16 件单页在 5 种画幅下均衡铺满
        if (isWideBox) {
            val totalRows = if (others.size >= 11 && contentHeightPx >= 420f) 3 else 2
            val rightCols = ceil(others.size.toDouble() / totalRows.toDouble()).toInt().coerceAtLeast(1)
            val totalCols = 2 + rightCols
            val maxUnitW = (contentWidthPx - gap * (totalCols - 1)) / totalCols.toFloat()
            val maxUnitH = (contentHeightPx - gap * (totalRows - 1)) / totalRows.toFloat()
            val unit = floor(min(maxUnitW, maxUnitH)).coerceAtLeast(16f)
            val heroSize = unit * 2f + gap

            val totalGridW = totalCols * unit + (totalCols - 1) * gap
            val totalGridH = totalRows * unit + (totalRows - 1) * gap
            val sx = contentLeftPx + ((contentWidthPx - totalGridW) / 2f).coerceAtLeast(0f)
            val sy = contentTopPx + ((contentHeightPx - totalGridH) / 2f).coerceAtLeast(0f)

            val heroOnRight = pageIndex % 2 == 1
            val heroLeft = if (heroOnRight) sx + rightCols * (unit + gap) else sx
            val sideBaseX = if (heroOnRight) sx else sx + heroSize + gap
            val heroTop = sy + ((totalGridH - heroSize) / 2f).coerceAtLeast(0f)

            cells.add(CellPlacement(heroWork, 0, if (heroOnRight) rightCols else 0, heroLeft, heroTop, heroSize, 0f, false, true, heroGlobalNum))
            val sideTotalW = rightCols * unit + (rightCols - 1) * gap
            var cursor = 0
            for (r in 0 until totalRows) {
                val remain = others.size - cursor
                val rowsLeft = totalRows - r
                val rowCount = ceil(remain.toDouble() / rowsLeft.toDouble()).toInt().coerceAtLeast(0)
                if (rowCount <= 0) break
                val rowW = rowCount * unit + (rowCount - 1) * gap
                val rowStartX = sideBaseX + ((sideTotalW - rowW) / 2f).coerceAtLeast(0f)
                val top = sy + r * (unit + gap)
                for (c in 0 until rowCount) {
                    val idx = cursor + c
                    cells.add(CellPlacement(others[idx], r, c, rowStartX + c * (unit + gap), top, unit, 0f, false, false, otherGlobalNums[idx], unit, unit))
                }
                cursor += rowCount
            }
            return WallCardPlan(pageIndex, totalPages, totalCols, totalRows, cells, overflowCount, totalIncludedWorks, config.theme, config.isSquare, "collage_mosaic_wide_n$count", WallDensity.GALLERY)
        }

        // 竖幅 / 方图 5+ 件：顶部 2×2 主图 + 右侧伴随方图 + 下方严格 1:1 等宽方图行（16 件自动取 4–5 列单页铺满）
        val cols = when {
            count >= 13 && config.isSquare -> 5
            count >= 13 -> 4
            else -> 3
        }
        val sideCols = cols - 2
        val sideCapacity = sideCols * 2
        val sideCount = min(sideCapacity, others.size)
        val lowerOthers = others.drop(sideCount)
        val lowerNums = otherGlobalNums.drop(sideCount)
        val lowerRows = ceil(lowerOthers.size.toDouble() / cols.toDouble()).toInt()
        val totalRows = 2 + lowerRows

        val maxUnitW = (contentWidthPx - gap * (cols - 1)) / cols.toFloat()
        val maxUnitH = (contentHeightPx - gap * (totalRows - 1)) / totalRows.toFloat()
        val unit = floor(min(maxUnitW, maxUnitH)).coerceAtLeast(16f)
        val heroSize = unit * 2f + gap

        val totalGridW = cols * unit + (cols - 1) * gap
        val totalGridH = totalRows * unit + (totalRows - 1) * gap
        val sx = contentLeftPx + ((contentWidthPx - totalGridW) / 2f).coerceAtLeast(0f)
        val sy = contentTopPx + ((contentHeightPx - totalGridH) / 2f).coerceAtLeast(0f)

        val heroOnRight = pageIndex % 2 == 1
        val heroLeft = if (heroOnRight) sx + sideCols * (unit + gap) else sx
        val sideStartX = if (heroOnRight) sx else sx + heroSize + gap

        cells.add(CellPlacement(heroWork, 0, if (heroOnRight) sideCols else 0, heroLeft, sy, heroSize, 0f, false, true, heroGlobalNum))
        for (i in 0 until sideCount) {
            val sr = i / sideCols
            val sc = i % sideCols
            cells.add(
                CellPlacement(
                    work = others[i],
                    row = sr,
                    col = if (heroOnRight) sc else 2 + sc,
                    leftPx = sideStartX + sc * (unit + gap),
                    topPx = sy + sr * (unit + gap),
                    sizePx = unit,
                    captionHeightPx = 0f,
                    showCaption = false,
                    isHero = false,
                    indexNumber = otherGlobalNums[i],
                ),
            )
        }
        // 下方网格：每张封面严格 1:1 正方形，末行不足时居中排布，彻底杜绝封面变形或 16:9 裁切！
        for (lr in 0 until lowerRows) {
            val rowStart = lr * cols
            val rowEnd = min(lowerOthers.size, rowStart + cols)
            val rowCount = rowEnd - rowStart
            val rowW = rowCount * unit + (rowCount - 1) * gap
            val rowStartX = sx + ((totalGridW - rowW) / 2f).coerceAtLeast(0f)
            val top = sy + (2 + lr) * (unit + gap)
            for (c in 0 until rowCount) {
                val idx = rowStart + c
                cells.add(
                    CellPlacement(
                        work = lowerOthers[idx],
                        row = 2 + lr,
                        col = c,
                        leftPx = rowStartX + c * (unit + gap),
                        topPx = top,
                        sizePx = unit,
                        captionHeightPx = 0f,
                        showCaption = false,
                        isHero = false,
                        indexNumber = lowerNums[idx],
                        widthPx = unit,
                        heightPx = unit,
                    ),
                )
            }
        }

        return WallCardPlan(
            pageIndex = pageIndex,
            totalPages = totalPages,
            columns = cols,
            rows = totalRows,
            cells = cells,
            overflowCount = overflowCount,
            totalIncludedWorks = totalIncludedWorks,
            theme = config.theme,
            isSquare = config.isSquare,
            layoutStyleTag = "collage_mosaic_${cols}c_n$count",
        )
    }
}
