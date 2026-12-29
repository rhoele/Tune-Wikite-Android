package com.auramusic.wiki.classic

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Typeface
import kotlin.math.max
import kotlin.math.min

/**
 * 年度作品墙（WORK_WALL）与年度审核观察（ANNUAL_REJECTION_INSIGHTS）统一 Canvas 渲染器。
 *
 * 屏幕实时预览与离线 PNG 导出 100% 共用此渲染器，确保所见即所得：
 * - 作品墙完整支持 3 套视觉风格（胶片档案 / 极简拼贴 / 黑胶陈列）、无封面/加载失败兜底、
 *   长标题截断、多卡分页标注与 1:1 `+N` 溢出提示；
 * - 年度审核观察严格隔离数据源口径，强制展示样本与时间口径提示，严禁输出任何私信原文、昵称、UID 或 `@` 提及。
 */
internal object AnnualShareExtensionsRenderer {

    const val REJECTION_DISCLAIMER = "依据本机已归档通知 · 非全年完整统计"
    const val REJECTION_DETAIL_DISCLAIMER = "本地已归档样本 · 按通知时间统计 · 数据可能不完整"

    fun drawWorkWallBlock(
        canvas: Canvas,
        rect: RectF,
        subPageIndex: Int,
        snapshot: AnnualReportSnapshot,
        palette: AnnualShareCardPalette,
        options: AnnualShareOptions,
        imageMap: Map<String, Bitmap>,
    ) {
        val isCompactZone = rect.height() < 460f || rect.width() < 520f
        val padX = if (isCompactZone) 24f else 30f
        val innerL = rect.left + padX
        val innerR = rect.right - padX
        val innerW = max(120f, innerR - innerL)
        val isSquare = options.format == AnnualShareCardFormat.SQUARE_1_1
        val effectiveConfig = options.workWallConfig.copy(isSquare = isSquare)

        val titlePaint = paintText(palette.onBackgroundArgb, if (isCompactZone) 24f else 27f, bold = true)
        val mutedPaint = paintText(palette.onSurfaceMutedArgb, if (isCompactZone) 17.5f else 19f, bold = false)
        val badgePaint = paintText(palette.primaryArgb, if (isCompactZone) 16.5f else 18f, bold = true)

        val headerY = rect.top + if (isCompactZone) 40f else 46f
        canvas.drawText(ellipsize("年度作品墙", titlePaint, innerW * 0.56f), innerL, headerY, titlePaint)

        // 右上角极简风格标识
        val themeTag = effectiveConfig.theme.label
        val tagW = badgePaint.measureText(themeTag) + 22f
        val tagTop = rect.top + if (isCompactZone) 16f else 20f
        val tagRect = RectF(innerR - tagW, tagTop, innerR, tagTop + 30f)
        val tagBg = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = withAlpha(palette.primaryArgb, if (palette.isDark) 36 else 22)
        }
        canvas.drawRoundRect(tagRect, 15f, 15f, tagBg)
        canvas.drawText(themeTag, tagRect.left + 11f, tagRect.top + 21f, badgePaint)

        val gridTop = rect.top + if (isCompactZone) 58f else 76f
        val footerReserve = if (isCompactZone) 18f else 24f
        val gridH = max(96f, rect.bottom - gridTop - footerReserve)

        val plans = AnnualWorkWallEngine.planWall(
            works = snapshot.works.worksWall,
            config = effectiveConfig,
            contentLeftPx = innerL,
            contentTopPx = gridTop,
            contentWidthPx = innerW,
            contentHeightPx = gridH,
        )
        val plan = plans.getOrElse(subPageIndex) { plans.first() }

        // 精简副标：紧凑态不重复堆字，画廊态只留数量或页码
        if (!isCompactZone) {
            val subText = when {
                plan.totalIncludedWorks == 0 -> "未选中作品"
                plan.totalPages > 1 -> "${plan.totalIncludedWorks} 部作品 · 第 ${plan.pageIndex + 1}/${plan.totalPages} 页"
                else -> "${plan.totalIncludedWorks} 部真实共建作品"
            }
            canvas.drawText(ellipsize(subText, mutedPaint, innerW), innerL, rect.top + 68f, mutedPaint)
        } else if (plan.overflowCount > 0) {
            val countNote = "${plan.cells.size}/${plan.totalIncludedWorks}"
            val cPaint = paintText(palette.onSurfaceMutedArgb, 16.5f, bold = true).apply { textAlign = Paint.Align.RIGHT }
            canvas.drawText(countNote, tagRect.left - 10f, headerY - 2f, cPaint)
        }

        if (plan.cells.isEmpty()) {
            val emptyPaint = paintText(palette.onSurfaceMutedArgb, 22f, bold = false).apply {
                textAlign = Paint.Align.CENTER
            }
            canvas.drawText(
                "暂无可展示的作品封面",
                rect.centerX(),
                gridTop + gridH * 0.5f,
                emptyPaint,
            )
            return
        }

        val captionPaint = paintText(palette.onBackgroundArgb, if (plan.columns >= 4) 17f else 19f, bold = true)
        val subCaptionPaint = paintText(palette.onSurfaceMutedArgb, if (plan.columns >= 4) 15f else 16f, bold = false)

        // 主题级艺术舞台装饰：仅当上下安全留白充裕时才绘制 35mm 胶片齿孔轨道，彻底杜绝遮挡封面或底部文字
        if (plan.theme == AnnualWorkWallEngine.WallTheme.ARCHIVE && plan.cells.isNotEmpty()) {
            val minCellTop = plan.cells.minOf { it.topPx }
            val maxCellBot = plan.cells.maxOf { it.bottomPx }
            val hasTopRailRoom = minCellTop - gridTop >= 18f
            val hasBotRailRoom = (rect.bottom - footerReserve) - maxCellBot >= 14f
            if (hasTopRailRoom || hasBotRailRoom) {
                val topSprocketY = minCellTop - 13f
                val botSprocketY = maxCellBot + 6f
                val holePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = withAlpha(palette.onBackgroundArgb, if (palette.isDark) 34 else 28)
                }
                var hx = innerL + 6f
                while (hx + 10f < innerR - 6f) {
                    if (hasTopRailRoom) canvas.drawRoundRect(RectF(hx, topSprocketY, hx + 10f, topSprocketY + 6f), 2f, 2f, holePaint)
                    if (hasBotRailRoom) canvas.drawRoundRect(RectF(hx, botSprocketY, hx + 10f, botSprocketY + 6f), 2f, 2f, holePaint)
                    hx += 22f
                }
            }
        } else if (plan.theme == AnnualWorkWallEngine.WallTheme.VINYL && plan.cells.isNotEmpty()) {
            val rowGroups = plan.cells.groupBy { it.row }
            val shelfPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = withAlpha(palette.primaryArgb, if (palette.isDark) 58 else 42)
            }
            val shelfShadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.argb(if (palette.isDark) 80 else 36, 0, 0, 0)
            }
            for ((_, rowCells) in rowGroups) {
                val shelfY = rowCells.maxOf { it.topPx + it.heightPx } + 3f
                val shelfL = rowCells.minOf { it.leftPx } - 8f
                val shelfR = rowCells.maxOf { it.rightPx } + 8f
                canvas.drawRoundRect(RectF(shelfL, shelfY + 3f, shelfR, shelfY + 9f), 3f, 3f, shelfShadowPaint)
                canvas.drawRoundRect(RectF(shelfL, shelfY, shelfR, shelfY + 5f), 2.5f, 2.5f, shelfPaint)
            }
        }

        for (cell in plan.cells) {
            val bmp = if (cell.work.coverUrl.isNotBlank()) imageMap[cell.work.coverUrl] else null
            when (plan.theme) {
                AnnualWorkWallEngine.WallTheme.ARCHIVE -> {
                    // 典藏档案卡：外框 + 底部档案索引栏 + 编号 #01 + 分类 + 标题 + 共建次数
                    val cardOuter = RectF(
                        cell.leftPx - 4f,
                        cell.topPx - 4f,
                        cell.leftPx + cell.widthPx + 4f,
                        cell.topPx + cell.heightPx + (if (cell.showCaption) cell.captionHeightPx else 4f),
                    )
                    val cardBg = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        color = withAlpha(palette.surfaceElevatedArgb, if (palette.isDark) 190 else 220)
                    }
                    val framePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        style = Paint.Style.STROKE
                        strokeWidth = 1.5f
                        color = withAlpha(palette.onBackgroundArgb, if (palette.isDark) 46 else 32)
                    }
                    canvas.drawRoundRect(cardOuter, 14f, 14f, cardBg)
                    canvas.drawRoundRect(cardOuter, 14f, 14f, framePaint)

                    val coverRect = RectF(
                        cell.leftPx,
                        cell.topPx,
                        cell.leftPx + cell.widthPx,
                        cell.topPx + cell.heightPx,
                    )
                    drawRoundedCover(canvas, coverRect, 11f, bmp, cell.work, palette)
                    // 左上角等宽档案编号 #01（紧凑小格缩减尺寸，避免压盖封面）
                    val isSmallCell = cell.widthPx < 175f
                    val idxLabel = "#${cell.indexNumber.toString().padStart(2, '0')}"
                    val idxPaint = paintText(Color.WHITE, if (isSmallCell) 11f else 13.5f, bold = true).apply {
                        typeface = Typeface.MONOSPACE
                    }
                    val idxPad = if (isSmallCell) 5f else 7f
                    val idxH = if (isSmallCell) 18f else 21f
                    val idxW = idxPaint.measureText(idxLabel) + idxPad * 2f
                    val idxRect = RectF(coverRect.left + idxPad, coverRect.top + idxPad, coverRect.left + idxPad + idxW, coverRect.top + idxPad + idxH)
                    val idxBg = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(184, 10, 14, 22) }
                    canvas.drawRoundRect(idxRect, 5f, 5f, idxBg)
                    canvas.drawText(idxLabel, idxRect.left + idxPad, idxRect.bottom - if (isSmallCell) 4.5f else 5.5f, idxPaint)

                    // 右上角主分类微标（仅宽格展示，小格避免左右撞车）
                    if (!isSmallCell) {
                        val kindTag = if (cell.work.key.startsWith("album:")) "ALB" else "TRK"
                        val kindPaint = paintText(palette.primaryArgb, 11.5f, bold = true).apply {
                            typeface = Typeface.MONOSPACE
                        }
                        val kindW = kindPaint.measureText(kindTag) + 12f
                        val kindRect = RectF(coverRect.right - kindW - 7f, coverRect.top + 7f, coverRect.right - 7f, coverRect.top + 26f)
                        val kindBg = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(180, 12, 18, 28) }
                        canvas.drawRoundRect(kindRect, 5f, 5f, kindBg)
                        canvas.drawText(kindTag, kindRect.left + 6f, kindRect.bottom - 5f, kindPaint)
                    }

                    if (cell.showCaption) {
                        val lineH = if (plan.columns >= 4) 18f else 20f
                        val nameY = coverRect.bottom + 21f
                        val drawnNameLines = drawWrappedCaption(
                            canvas = canvas,
                            text = cell.work.name,
                            x = coverRect.left + 2f,
                            firstBaselineY = nameY,
                            maxWidth = cell.widthPx - 4f,
                            paint = captionPaint,
                            lineHeight = lineH,
                            maxLines = 2,
                        )
                        val countY = (nameY + drawnNameLines * lineH + 2f).coerceAtMost(cell.bottomPx - 4f)
                        canvas.drawText(
                            ellipsize("共建 ${cell.work.count} 次", subCaptionPaint, cell.widthPx - 4f),
                            coverRect.left + 2f,
                            countY,
                            subCaptionPaint,
                        )
                    }
                }

                AnnualWorkWallEngine.WallTheme.COLLAGE -> {
                    val coverRect = RectF(
                        cell.leftPx,
                        cell.topPx,
                        cell.leftPx + cell.widthPx,
                        cell.topPx + cell.heightPx,
                    )
                    drawRoundedCover(canvas, coverRect, if (cell.isHero) 20f else 14f, bmp, cell.work, palette)
                    if (cell.isHero) {
                        // 主视觉大图底部渐变标题条：严格裁切在 20f 圆角封面路径内，彻底杜绝底角露出直角/小圆角毛刺
                        val scrimH = max(84f, min(112f, coverRect.height() * 0.46f))
                        val scTop = coverRect.bottom - scrimH
                        val heroClipSave = canvas.save()
                        canvas.clipPath(Path().apply { addRoundRect(coverRect, 20f, 20f, Path.Direction.CW) })
                        val scrim = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                            shader = android.graphics.LinearGradient(
                                0f,
                                scTop,
                                0f,
                                coverRect.bottom,
                                Color.argb(0, 8, 12, 18),
                                Color.argb(212, 8, 12, 18),
                                android.graphics.Shader.TileMode.CLAMP,
                            )
                        }
                        canvas.drawRect(coverRect.left, scTop, coverRect.right, coverRect.bottom, scrim)
                        val compactHero = coverRect.width() < 280f || scrimH < 90f
                        val heroTitle = paintText(Color.WHITE, if (compactHero) 17.5f else 21f, bold = true)
                        val heroMeta = paintText(Color.argb(225, 235, 240, 248), if (compactHero) 14.5f else 15.5f, bold = false)
                        val heroLineH = if (compactHero) 21f else 23f
                        val maxHeroLines = if (scrimH >= 88f) 2 else 1
                        drawWrappedCaption(
                            canvas = canvas,
                            text = cell.work.name,
                            x = coverRect.left + 16f,
                            firstBaselineY = coverRect.bottom - scrimH + 34f,
                            maxWidth = coverRect.width() - 32f,
                            paint = heroTitle,
                            lineHeight = heroLineH,
                            maxLines = maxHeroLines,
                        )
                        canvas.drawText(
                            ellipsize("焦点共建 · ${cell.work.count} 次", heroMeta, coverRect.width() - 32f),
                            coverRect.left + 16f,
                            coverRect.bottom - 13f,
                            heroMeta,
                        )
                        canvas.restoreToCount(heroClipSave)
                        // 细描边视觉锚点框（精准贴合 20f 圆角）
                        val heroStroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                            style = Paint.Style.STROKE
                            strokeWidth = 2f
                            color = withAlpha(palette.primaryArgb, 130)
                        }
                        canvas.drawRoundRect(coverRect, 20f, 20f, heroStroke)
                    } else {
                        val pillText = "×${cell.work.count}"
                        val pillPaint = paintText(Color.WHITE, 15.5f, bold = true)
                        val pw = pillPaint.measureText(pillText) + 16f
                        val ph = 24f
                        val pillRect = RectF(
                            coverRect.right - pw - 8f,
                            coverRect.bottom - ph - 8f,
                            coverRect.right - 8f,
                            coverRect.bottom - 8f,
                        )
                        val pillBg = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(170, 14, 18, 26) }
                        canvas.drawRoundRect(pillRect, 12f, 12f, pillBg)
                        canvas.drawText(pillText, pillRect.left + 8f, pillRect.bottom - 6f, pillPaint)
                    }
                }

                AnnualWorkWallEngine.WallTheme.VINYL -> {
                    // 黑胶陈列：左侧正方形封套 + 右侧按数量自适应露出比例（28%–42%）的黑胶唱片 + 唱心 + 收藏编号
                    val sleeveSize = min(cell.heightPx, cell.widthPx / (1f + cell.discPeekRatio * 0.72f))
                    val sleeveTop = cell.topPx + (cell.heightPx - sleeveSize)
                    val sleeveRect = RectF(
                        cell.leftPx,
                        sleeveTop,
                        cell.leftPx + sleeveSize,
                        sleeveTop + sleeveSize,
                    )
                    val discRadius = sleeveSize * 0.47f
                    val discExposePx = sleeveSize * cell.discPeekRatio * 0.72f
                    val discCx = (sleeveRect.right + discExposePx - discRadius).coerceAtMost(cell.rightPx - discRadius)
                    val discCy = sleeveRect.centerY()

                    // 唱片外盘与微投影
                    val discShadow = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(95, 0, 0, 0) }
                    canvas.drawCircle(discCx + 2.5f, discCy + 3.5f, discRadius, discShadow)
                    val discPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF11141A.toInt() }
                    canvas.drawCircle(discCx, discCy, discRadius, discPaint)
                    val sheenPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        style = Paint.Style.STROKE
                        strokeWidth = discRadius * 0.26f
                        color = withAlpha(Color.WHITE, 24)
                    }
                    val arcRect = RectF(
                        discCx - discRadius * 0.68f,
                        discCy - discRadius * 0.68f,
                        discCx + discRadius * 0.68f,
                        discCy + discRadius * 0.68f,
                    )
                    canvas.drawArc(arcRect, -58f, 44f, false, sheenPaint)
                    canvas.drawArc(arcRect, 122f, 44f, false, sheenPaint)

                    val groovePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        style = Paint.Style.STROKE
                        strokeWidth = 1.2f
                        color = withAlpha(Color.WHITE, 44)
                    }
                    canvas.drawCircle(discCx, discCy, discRadius * 0.90f, groovePaint)
                    canvas.drawCircle(discCx, discCy, discRadius * 0.78f, groovePaint)
                    canvas.drawCircle(discCx, discCy, discRadius * 0.66f, groovePaint)
                    canvas.drawCircle(discCx, discCy, discRadius * 0.54f, groovePaint)

                    // 作品专属主题唱心色（从稳定 key 派生，呈现黑胶收藏层次）
                    val vinylAccent = deriveVinylLabelColor(cell.work.key, palette)
                    val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = vinylAccent }
                    canvas.drawCircle(discCx, discCy, discRadius * 0.34f, labelPaint)
                    val labelRing = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        style = Paint.Style.STROKE
                        strokeWidth = 1.4f
                        color = withAlpha(Color.WHITE, 125)
                    }
                    canvas.drawCircle(discCx, discCy, discRadius * 0.26f, labelRing)
                    val spindlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF0A0D12.toInt() }
                    canvas.drawCircle(discCx, discCy, discRadius * 0.08f, spindlePaint)

                    // 封套投影与真实封面
                    val sleeveShadow = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(115, 0, 0, 0) }
                    val shadowRect = RectF(sleeveRect.left + 4f, sleeveRect.top + 3f, sleeveRect.right + 4f, sleeveRect.bottom + 3f)
                    canvas.drawRoundRect(shadowRect, 10f, 10f, sleeveShadow)

                    // 封套封面 + 顶部轻脊线高光
                    drawRoundedCover(canvas, sleeveRect, 10f, bmp, cell.work, palette)
                    val catLabel = "LP-${(snapshot.year % 100).toString().padStart(2, '0')}-${cell.indexNumber.toString().padStart(2, '0')}"
                    if (cell.showCaption) {
                        // 搁架位于 cell.topPx + cell.heightPx + 3f..12f，标题基线从 +30f 起算（上沿 +14f），彻底杜绝与木质搁架重叠
                        val lineH = if (plan.columns >= 3) 18f else 20f
                        val nameY = cell.topPx + cell.heightPx + 30f
                        val drawnNameLines = drawWrappedCaption(
                            canvas = canvas,
                            text = cell.work.name,
                            x = cell.leftPx,
                            firstBaselineY = nameY,
                            maxWidth = cell.widthPx,
                            paint = captionPaint,
                            lineHeight = lineH,
                            maxLines = 2,
                        )
                        val countY = (nameY + drawnNameLines * lineH + 2f).coerceAtMost(cell.bottomPx - 4f)
                        canvas.drawText(
                            ellipsize("$catLabel · ${cell.work.count} 次", subCaptionPaint, cell.widthPx),
                            cell.leftPx,
                            countY,
                            subCaptionPaint,
                        )
                    }
                }
            }
        }

        // 仅在非紧凑态且存在溢出作品时显示精简 +N 提示，彻底移除冗余解释文案并避免遮挡紧凑封面
        if (!isCompactZone && plan.overflowCount > 0) {
            val footerY = rect.bottom - 12f
            val overflowText = "+${plan.overflowCount} 部更多作品"
            val ovPaint = paintText(palette.primaryArgb, 18f, bold = true)
            canvas.drawText(ellipsize(overflowText, ovPaint, innerW), innerL, footerY, ovPaint)
        }
    }

    internal data class RejectionTopRenderPlan(
        val items: List<AnnualRejectionInsights.CategoryStat>,
        val rowStep: Float,
        val compactRow: Boolean,
        val twoColumn: Boolean,
        val sectionTitle: String,
    )

    /**
     * 统一计算「主要原因分布」可绘制项目与行高预算，确保标题声明的 Top N 与实际绘制行数严格一致，
     * 禁止因固定最小行高（原 62f）触发静默截断。
     */
    internal fun resolveRejectionTopRenderPlan(
        insights: AnnualRejectionInsights.InsightsSummary,
        rectWidth: Float,
        rectHeight: Float,
        availListH: Float,
        isSquare: Boolean,
        isTallStandalone: Boolean,
        isCompactW: Boolean,
        isUltraNarrow: Boolean,
    ): RejectionTopRenderPlan {
        val limit = if (isSquare && rectHeight < 430f) 3 else 5
        val explicitCats = insights.explicitCategories.take(limit)
        val secTitleStr = when {
            isUltraNarrow -> "主要原因 Top ${explicitCats.size}（${insights.explicitCount} 条明确）"
            isCompactW -> "主要原因分布（Top ${explicitCats.size} · ${insights.explicitCount} 条明确）"
            else -> "主要原因分布（Top ${explicitCats.size} · 分母：${insights.explicitCount} 条明确原因）"
        }
        if (explicitCats.isEmpty()) {
            return RejectionTopRenderPlan(
                items = emptyList(),
                rowStep = 64f,
                compactRow = false,
                twoColumn = false,
                sectionTitle = secTitleStr,
            )
        }
        val safeAvailH = max(100f, availListH)
        // 宽幅卡片（如 16:9 第 3 页）在纵向空间不足以 5 行舒展排布时，切换双列 3 行网格（左 3 右 2），保证 Top 5 全部完整可读
        val useTwoColumn = !isTallStandalone && explicitCats.size >= 4 && rectWidth >= 780f && safeAvailH < explicitCats.size * 50f
        if (useTwoColumn) {
            val rows = (explicitCats.size + 1) / 2
            val step = (safeAvailH / rows.toFloat()).coerceIn(46f, 76f)
            return RejectionTopRenderPlan(
                items = explicitCats,
                rowStep = step,
                compactRow = step < 56f,
                twoColumn = true,
                sectionTitle = secTitleStr,
            )
        }
        val minStep = if (isTallStandalone) 62f else 34f
        val maxStep = if (isTallStandalone) 142f else 84f
        val step = (safeAvailH / explicitCats.size.toFloat()).coerceIn(minStep, maxStep)
        return RejectionTopRenderPlan(
            items = explicitCats,
            rowStep = step,
            compactRow = !isTallStandalone && step < 54f,
            twoColumn = false,
            sectionTitle = secTitleStr,
        )
    }

    fun drawRejectionInsightsBlock(
        canvas: Canvas,
        rect: RectF,
        snapshot: AnnualReportSnapshot,
        palette: AnnualShareCardPalette,
        options: AnnualShareOptions,
        resolvedBlocks: List<AnnualShareBlockId>,
    ) {
        val isCompactW = rect.width() < 580f
        val isUltraNarrow = rect.width() < 430f
        val isHorizontalCompact = rect.width() >= 520f && rect.height() < 360f
        val padX = if (isUltraNarrow) 18f else if (isCompactW || isHorizontalCompact) 24f else 36f
        val innerL = rect.left + padX
        val innerR = rect.right - padX
        val innerW = max(120f, innerR - innerL)
        val isSquare = options.format == AnnualShareCardFormat.SQUARE_1_1
        val isTallStandalone = !isSquare && !isCompactW && rect.height() >= 760f
        val insights = options.rejectionInsights

        // 横向双栏紧凑模式（适用 9:16 11模块全览密排通栏/宽幅、3:2、16:9 等宽矮卡片）：
        // 左栏：标题 + 核心样本数 + 构成比例条 + 明确/其他统计；右栏：Top 5 排行条，信息零遗漏、零截断
        if (isHorizontalCompact && insights != null && insights.hasRenderableData) {
            val leftW = (innerW * 0.34f).coerceIn(190f, 300f)
            val gapX = 24f
            val rightL = innerL + leftW + gapX
            val rightW = max(160f, innerR - rightL)

            val hTitlePaint = paintText(palette.onBackgroundArgb, 22f, bold = true)
            val hBadgePaint = paintText(palette.warningArgb, 13f, bold = true)
            val topY = rect.top + 36f
            canvas.drawText(ellipsize("已归档审核通知", hTitlePaint, leftW), innerL, topY, hTitlePaint)

            val numPaint = paintText(palette.onBackgroundArgb, 42f, bold = true)
            val unitPaint = paintText(palette.onSurfaceMutedArgb, 15f, bold = false)
            val numStr = insights.archivedNoticeCount.toString()
            val numW = numPaint.measureText(numStr)
            val numY = topY + 48f
            canvas.drawText(numStr, innerL, numY, numPaint)
            canvas.drawText("条样本", innerL + numW + 8f, numY - 4f, unitPaint)

            val segY = numY + 14f
            val segH = 8f
            val totalF = insights.archivedNoticeCount.coerceAtLeast(1).toFloat()
            val trackP = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = withAlpha(palette.onBackgroundArgb, if (palette.isDark) 26 else 18)
            }
            canvas.drawRoundRect(RectF(innerL, segY, innerL + leftW, segY + segH), 4f, 4f, trackP)
            val expW = leftW * (insights.explicitCount / totalF).coerceIn(0f, 1f)
            val unspecW = leftW * (insights.unspecifiedCount / totalF).coerceIn(0f, 1f)
            if (expW > 2f) {
                canvas.drawRoundRect(
                    RectF(innerL, segY, innerL + expW, segY + segH),
                    4f,
                    4f,
                    Paint(Paint.ANTI_ALIAS_FLAG).apply { color = palette.primaryArgb },
                )
            }
            if (unspecW > 2f) {
                val sx = (innerL + expW + 2f).coerceAtMost(innerL + leftW)
                val ex = (sx + unspecW).coerceAtMost(innerL + leftW)
                if (ex - sx > 2f) {
                    canvas.drawRoundRect(
                        RectF(sx, segY, ex, segY + segH),
                        4f,
                        4f,
                        Paint(Paint.ANTI_ALIAS_FLAG).apply { color = withAlpha(palette.warningArgb, 195) },
                    )
                }
            }

            val breakdownPaint = paintText(palette.onSurfaceMutedArgb, 14f, bold = false)
            val breakdownStr = buildString {
                append("明确 ${insights.explicitCount}")
                if (insights.unspecifiedCount > 0) append(" · 其他 ${insights.unspecifiedCount}")
                if (insights.unrecognizedCount > 0) append(" · 未识别 ${insights.unrecognizedCount}")
            }
            canvas.drawText(ellipsize(breakdownStr, breakdownPaint, leftW), innerL, segY + 28f, breakdownPaint)
            canvas.drawText(ellipsize("本机样本 · 非全年统计", hBadgePaint, leftW), innerL, min(rect.bottom - 14f, segY + 50f), hBadgePaint)

            // 分隔线
            val vDiv = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = withAlpha(palette.onBackgroundArgb, if (palette.isDark) 26 else 18)
                strokeWidth = 1.5f
            }
            canvas.drawLine(rightL - gapX * 0.5f, rect.top + 22f, rightL - gapX * 0.5f, rect.bottom - 18f, vDiv)

            // 右栏：Top 5 主要原因紧凑列表
            if (insights.canGenerateStandaloneShare && insights.explicitCategories.isNotEmpty()) {
                val cats = insights.explicitCategories.take(5)
                val maxCnt = cats.maxOfOrNull { it.count }?.coerceAtLeast(1) ?: 1
                val listTop = rect.top + 22f
                val listBot = rect.bottom - 14f
                val step = ((listBot - listTop) / cats.size.toFloat()).coerceAtLeast(28f)
                val rRankP = paintText(palette.primaryArgb, 14.5f, bold = true)
                val rLblP = paintText(palette.onBackgroundArgb, 15.5f, bold = true)
                val rCntP = paintText(palette.onSurfaceMutedArgb, 14.5f, bold = true).apply { textAlign = Paint.Align.RIGHT }
                val rFillP = Paint(Paint.ANTI_ALIAS_FLAG)
                val rBarH = 6f
                cats.forEachIndexed { idx, cat ->
                    val ry = listTop + idx * step
                    val textY = ry + 15f
                    val rankStr = String.format(java.util.Locale.ROOT, "%02d", idx + 1)
                    val pctStr = String.format(java.util.Locale.ROOT, "%.1f%%", cat.shareOfExplicitPercent)
                    val metricStr = "${cat.count} · $pctStr"
                    val metricW = rCntP.measureText(metricStr) + 10f
                    val rankW = rRankP.measureText(rankStr) + 8f
                    val lblText = if (rightW < 340f) cat.category.shortLabel else cat.category.label
                    canvas.drawText(rankStr, rightL, textY, rRankP)
                    canvas.drawText(ellipsize(lblText, rLblP, max(60f, rightW - rankW - metricW)), rightL + rankW, textY, rLblP)
                    canvas.drawText(metricStr, innerR, textY, rCntP)
                    val bTop = ry + 21f
                    canvas.drawRoundRect(RectF(rightL, bTop, innerR, bTop + rBarH), 3f, 3f, trackP)
                    val ratio = (cat.count.toFloat() / maxCnt.toFloat()).coerceIn(0.06f, 1f)
                    rFillP.color = if (idx == 0) palette.primaryArgb else withAlpha(palette.primaryArgb, 200 - idx * 20)
                    canvas.drawRoundRect(RectF(rightL, bTop, rightL + rightW * ratio, bTop + rBarH), 3f, 3f, rFillP)
                }
            } else {
                val warnP = paintText(palette.warningArgb, 17f, bold = true)
                canvas.drawText("明确原因样本不足 3 条（当前 ${insights.explicitCount} 条）", rightL, rect.centerY(), warnP)
            }
            return
        }

        val titlePaint = paintText(
            palette.onBackgroundArgb,
            when {
                isTallStandalone -> 34f
                isUltraNarrow -> 20.5f
                isCompactW -> 23.5f
                else -> 28f
            },
            bold = true,
        )
        val subPaint = paintText(
            palette.onSurfaceMutedArgb,
            when {
                isTallStandalone -> 22f
                isUltraNarrow -> 14.5f
                isCompactW -> 16f
                else -> 19f
            },
            bold = false,
        )
        val badgePaint = paintText(
            palette.warningArgb,
            when {
                isUltraNarrow -> 13.5f
                isCompactW -> 15f
                else -> 18f
            },
            bold = true,
        )

        // 1. 顶部档案标题：已归档审核通知 / 本机通知样本 · 按收到时间统计
        val headerY = rect.top + if (isTallStandalone) 56f else if (isUltraNarrow) 40f else 46f
        val coverageBadge = when (insights?.coverageState) {
            AnnualReportLifecycle.CoverageState.PARTIAL -> "部分覆盖"
            AnnualReportLifecycle.CoverageState.AVAILABLE -> "本机样本"
            else -> "样本不足"
        }
        val bw = badgePaint.measureText(coverageBadge) + if (isUltraNarrow) 18f else 26f
        val badgeH = if (isUltraNarrow) 28f else 34f
        val badgeRect = RectF(innerR - bw, rect.top + 20f, innerR, rect.top + 20f + badgeH)
        val badgeBg = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = withAlpha(palette.warningArgb, if (palette.isDark) 40 else 26)
        }
        canvas.drawRoundRect(badgeRect, badgeH * 0.5f, badgeH * 0.5f, badgeBg)
        canvas.drawText(
            coverageBadge,
            badgeRect.left + if (isUltraNarrow) 9f else 13f,
            badgeRect.top + badgeH * 0.70f,
            badgePaint,
        )

        val titleText = if (isUltraNarrow && innerW - bw < 165f) "审核通知" else "已归档审核通知"
        canvas.drawText(ellipsize(titleText, titlePaint, max(80f, innerW - bw - 8f)), innerL, headerY, titlePaint)
        var curY = headerY + if (isTallStandalone) 24f else if (isUltraNarrow) 14f else 18f

        if (insights == null || !insights.hasRenderableData) {
            val emptyPaint = paintText(palette.onSurfaceMutedArgb, if (isUltraNarrow) 17f else 22f, bold = false)
            drawWrappedLines(
                canvas = canvas,
                text = "本机暂无可展示的 ${snapshot.year} 年已归档审核通知",
                x = innerL,
                startY = curY + 24f,
                maxWidth = innerW,
                paint = emptyPaint,
                lineHeight = if (isUltraNarrow) 23f else 28f,
                maxLines = 2,
            )
            return
        }

        // 2. 核心样本指标带（大号数字 + 样本构成比例条）
        val heroNumSize = when {
            isTallStandalone -> 76f
            isUltraNarrow -> 40f
            isSquare -> 46f
            isCompactW -> 48f
            else -> 54f
        }
        val heroNumPaint = paintText(palette.onBackgroundArgb, heroNumSize, bold = true)
        val heroUnitPaint = paintText(
            palette.onSurfaceMutedArgb,
            when {
                isTallStandalone -> 22f
                isUltraNarrow -> 14.5f
                isCompactW -> 16.5f
                else -> 19f
            },
            bold = false,
        )
        val numStr = insights.archivedNoticeCount.toString()
        val numW = heroNumPaint.measureText(numStr)
        val heroBaseline = curY + heroNumSize * 0.86f
        canvas.drawText(numStr, innerL, heroBaseline, heroNumPaint)
        val heroUnitText = when {
            isUltraNarrow -> "条样本"
            isCompactW -> "条本机样本"
            else -> "条本机样本 · 非全年统计"
        }
        canvas.drawText(
            ellipsize(heroUnitText, heroUnitPaint, max(60f, innerW - numW - 10f)),
            innerL + numW + 10f,
            heroBaseline - if (isTallStandalone) 10f else 5f,
            heroUnitPaint,
        )
        curY = heroBaseline + if (isTallStandalone) 24f else 14f

        // 样本构成三段式比例条（明确原因 / 其他说明未细分 / 未识别）
        val totalF = insights.archivedNoticeCount.coerceAtLeast(1).toFloat()
        val segH = if (isTallStandalone) 14f else if (isUltraNarrow) 8f else 10f
        val segRect = RectF(innerL, curY, innerR, curY + segH)
        val segTrack = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = withAlpha(palette.onBackgroundArgb, if (palette.isDark) 26 else 18)
        }
        canvas.drawRoundRect(segRect, segH / 2f, segH / 2f, segTrack)
        val explicitW = innerW * (insights.explicitCount / totalF).coerceIn(0f, 1f)
        val unspecW = innerW * (insights.unspecifiedCount / totalF).coerceIn(0f, 1f)
        if (explicitW > 2f) {
            val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = palette.primaryArgb }
            canvas.drawRoundRect(RectF(innerL, curY, innerL + explicitW, curY + segH), segH / 2f, segH / 2f, p)
        }
        if (unspecW > 2f) {
            val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = withAlpha(palette.warningArgb, 190) }
            val startX = (innerL + explicitW + 3f).coerceAtMost(innerR)
            val endX = (startX + unspecW).coerceAtMost(innerR)
            if (endX - startX > 2f) {
                canvas.drawRoundRect(RectF(startX, curY, endX, curY + segH), segH / 2f, segH / 2f, p)
            }
        }
        curY += segH + if (isTallStandalone) 28f else 16f

        // 底部独立区预留高度（精简为其他/未识别 + 简短口径提示，腾出空间给 Top 5 原因列表）
        val footerAreaH = when {
            isTallStandalone -> 108f
            isUltraNarrow -> 74f
            isCompactW -> 72f
            else -> 68f
        }
        val footerTop = (rect.bottom - footerAreaH).coerceAtLeast(curY + 80f)

        // 3. 中部：主要原因分布（严格仅使用 explicitCategories，绝不让「其他说明」参与 Top 排名）
        if (!insights.canGenerateStandaloneShare) {
            val warnPaint = paintText(palette.warningArgb, if (isUltraNarrow) 17f else 22f, bold = true)
            val hintPaint = paintText(palette.onSurfaceMutedArgb, if (isUltraNarrow) 15f else 19f, bold = false)
            val wEnd = drawWrappedLines(
                canvas = canvas,
                text = "明确原因样本不足 3 条（当前 ${insights.explicitCount} 条）",
                x = innerL,
                startY = curY + 14f,
                maxWidth = innerW,
                paint = warnPaint,
                lineHeight = if (isUltraNarrow) 22f else 28f,
                maxLines = 2,
            )
            drawWrappedLines(
                canvas = canvas,
                text = "暂不展示百分比排行，避免小样本造成统计误导。",
                x = innerL,
                startY = wEnd + 10f,
                maxWidth = innerW,
                paint = hintPaint,
                lineHeight = if (isUltraNarrow) 20f else 25f,
                maxLines = 2,
            )
        } else {
            val secPaint = paintText(
                palette.onSurfaceMutedArgb,
                when {
                    isTallStandalone -> 20f
                    isUltraNarrow -> 14f
                    isCompactW -> 15.5f
                    else -> 17f
                },
                bold = true,
            )
            val titleAdvance = if (isTallStandalone) 40f else if (isUltraNarrow) 24f else 28f
            val availListH = max(100f, footerTop - (curY + titleAdvance) - 8f)
            val renderPlan = resolveRejectionTopRenderPlan(
                insights = insights,
                rectWidth = rect.width(),
                rectHeight = rect.height(),
                availListH = availListH,
                isSquare = isSquare,
                isTallStandalone = isTallStandalone,
                isCompactW = isCompactW,
                isUltraNarrow = isUltraNarrow,
            )
            val explicitCats = renderPlan.items
            val maxCount = explicitCats.maxOfOrNull { it.count }?.coerceAtLeast(1) ?: 1

            canvas.drawText(ellipsize(renderPlan.sectionTitle, secPaint, innerW), innerL, curY + 15f, secPaint)
            curY += titleAdvance

            val rowStep = renderPlan.rowStep
            val isCompactRow = renderPlan.compactRow

            val rankPaint = paintText(
                palette.primaryArgb,
                when {
                    isTallStandalone -> 24f
                    isUltraNarrow -> 16f
                    isCompactRow -> 17.5f
                    isCompactW -> 18f
                    else -> 20f
                },
                bold = true,
            )
            val labelPaint = paintText(
                palette.onBackgroundArgb,
                when {
                    isTallStandalone -> 25f
                    isUltraNarrow -> 16.5f
                    isCompactRow -> 18.5f
                    isCompactW -> 18.5f
                    else -> 21f
                },
                bold = true,
            )
            val countPaint = paintText(
                palette.onSurfaceMutedArgb,
                when {
                    isTallStandalone -> 22f
                    isUltraNarrow -> 15f
                    isCompactRow -> 17f
                    isCompactW -> 17f
                    else -> 19f
                },
                bold = true,
            ).apply {
                textAlign = Paint.Align.RIGHT
            }
            val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = withAlpha(palette.onBackgroundArgb, if (palette.isDark) 24 else 16)
            }
            val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG)
            val rowCardPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = withAlpha(palette.onBackgroundArgb, if (palette.isDark) 14 else 10)
            }

            val barH = when {
                isTallStandalone -> 14f
                isUltraNarrow || isCompactRow -> 7.5f
                else -> 10f
            }
            if (renderPlan.twoColumn) {
                val colGap = 32f
                val colW = (innerW - colGap) * 0.5f
                val leftCount = (explicitCats.size + 1) / 2
                for ((index, cat) in explicitCats.withIndex()) {
                    val col = if (index < leftCount) 0 else 1
                    val row = if (index < leftCount) index else index - leftCount
                    val cellL = innerL + col * (colW + colGap)
                    val cellR = cellL + colW
                    val cellY = curY + row * rowStep
                    val rankStr = String.format(java.util.Locale.ROOT, "%02d", index + 1)
                    val pctStr = String.format(java.util.Locale.ROOT, "%.1f%%", cat.shareOfExplicitPercent)
                    val rightMetric = "${cat.count} 条 · $pctStr"
                    val rightW = countPaint.measureText(rightMetric) + 12f
                    val rankW = rankPaint.measureText(rankStr) + 10f
                    val labelText = if (colW < 340f) cat.category.shortLabel else cat.category.label
                    val textY = cellY + if (isCompactRow) 18f else 21f
                    canvas.drawText(rankStr, cellL, textY, rankPaint)
                    canvas.drawText(
                        ellipsize(labelText, labelPaint, max(60f, colW - rankW - rightW)),
                        cellL + rankW,
                        textY,
                        labelPaint,
                    )
                    canvas.drawText(rightMetric, cellR, textY, countPaint)

                    val barTop = cellY + if (isCompactRow) 27f else 32f
                    canvas.drawRoundRect(RectF(cellL, barTop, cellR, barTop + barH), barH / 2f, barH / 2f, trackPaint)
                    val ratio = (cat.count.toFloat() / maxCount.toFloat()).coerceIn(0.06f, 1f)
                    fillPaint.color = if (index == 0) palette.primaryArgb else withAlpha(palette.primaryArgb, 200 - index * 20)
                    canvas.drawRoundRect(RectF(cellL, barTop, cellL + colW * ratio, barTop + barH), barH / 2f, barH / 2f, fillPaint)
                }
            } else {
                for ((index, cat) in explicitCats.withIndex()) {
                    val rankStr = String.format(java.util.Locale.ROOT, "%02d", index + 1)
                    val pctStr = String.format(java.util.Locale.ROOT, "%.1f%%", cat.shareOfExplicitPercent)
                    val rightMetric = if (isUltraNarrow) "${cat.count}·$pctStr" else "${cat.count} 条 · $pctStr"
                    val rightW = countPaint.measureText(rightMetric) + if (isUltraNarrow) 10f else 14f
                    val labelText = if (isSquare || isUltraNarrow || innerW < 380f) cat.category.shortLabel else cat.category.label

                    if (isTallStandalone) {
                        val cardH = min(rowStep - 16f, 114f)
                        val cardRect = RectF(innerL, curY, innerR, curY + cardH)
                        canvas.drawRoundRect(cardRect, 20f, 20f, rowCardPaint)
                        val cL = innerL + 22f
                        val cR = innerR - 22f
                        val textY = curY + cardH * 0.42f
                        canvas.drawText(rankStr, cL, textY, rankPaint)
                        val rankW = rankPaint.measureText(rankStr) + 16f
                        canvas.drawText(
                            ellipsize(labelText, labelPaint, max(80f, (cR - cL) - rankW - rightW)),
                            cL + rankW,
                            textY,
                            labelPaint,
                        )
                        canvas.drawText(rightMetric, cR, textY, countPaint)

                        val barTop = curY + cardH * 0.66f
                        val barW = max(60f, cR - cL)
                        canvas.drawRoundRect(RectF(cL, barTop, cR, barTop + barH), barH / 2f, barH / 2f, trackPaint)
                        val ratio = (cat.count.toFloat() / maxCount.toFloat()).coerceIn(0.06f, 1f)
                        fillPaint.color = if (index == 0) palette.primaryArgb else withAlpha(palette.primaryArgb, 210 - index * 22)
                        canvas.drawRoundRect(RectF(cL, barTop, cL + barW * ratio, barTop + barH), barH / 2f, barH / 2f, fillPaint)
                    } else {
                        val textY = curY + when {
                            isUltraNarrow -> 18f
                            isCompactRow -> 17f
                            else -> 22f
                        }
                        canvas.drawText(rankStr, innerL, textY, rankPaint)
                        val rankW = rankPaint.measureText(rankStr) + if (isUltraNarrow) 8f else 12f
                        canvas.drawText(
                            ellipsize(labelText, labelPaint, max(60f, innerW - rankW - rightW)),
                            innerL + rankW,
                            textY,
                            labelPaint,
                        )
                        canvas.drawText(rightMetric, innerR, textY, countPaint)

                        val barTop = curY + when {
                            isUltraNarrow -> 26f
                            isCompactRow -> 25f
                            else -> 34f
                        }
                        canvas.drawRoundRect(RectF(innerL, barTop, innerR, barTop + barH), barH / 2f, barH / 2f, trackPaint)
                        val ratio = (cat.count.toFloat() / maxCount.toFloat()).coerceIn(0.06f, 1f)
                        fillPaint.color = if (index == 0) palette.primaryArgb else withAlpha(palette.primaryArgb, 200 - index * 20)
                        canvas.drawRoundRect(RectF(innerL, barTop, innerL + innerW * ratio, barTop + barH), barH / 2f, barH / 2f, fillPaint)
                    }
                    curY += rowStep
                }
            }
        }

        // 4. 底部独立区：其他说明（未细分）+ 未识别通知 + 简短来源提示（窄幅自动换行，零省略号截断）
        val divPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = withAlpha(palette.onBackgroundArgb, if (palette.isDark) 30 else 22)
            strokeWidth = 1.5f
        }
        canvas.drawLine(innerL, footerTop, innerR, footerTop, divPaint)

        var fy = footerTop + if (isTallStandalone) 14f else 10f
        val auxFontSize = when {
            isTallStandalone -> 20f
            isUltraNarrow -> 14f
            isCompactW -> 15.5f
            else -> 18f
        }
        val auxPaint = paintText(palette.onBackgroundArgb, auxFontSize, bold = false)
        val auxParts = buildList {
            if (insights.unspecifiedCount > 0) add("其他未细分 ${insights.unspecifiedCount} 条")
            if (insights.unrecognizedCount > 0) add("未识别 ${insights.unrecognizedCount} 条")
        }
        val auxLine = if (auxParts.isNotEmpty()) {
            auxParts.joinToString(" · ")
        } else {
            "全部样本已归入明确原因"
        }
        fy = drawWrappedLines(
            canvas = canvas,
            text = auxLine,
            x = innerL,
            startY = fy,
            maxWidth = innerW,
            paint = auxPaint,
            lineHeight = auxFontSize * 1.24f,
            maxLines = 2,
        ) + 4f

        val footSize = when {
            isTallStandalone -> 18f
            isUltraNarrow -> 13f
            isCompactW -> 14.5f
            else -> 16f
        }
        val footPaint = paintText(palette.warningArgb, footSize, bold = true)
        drawWrappedLines(
            canvas = canvas,
            text = REJECTION_DISCLAIMER,
            x = innerL,
            startY = fy,
            maxWidth = innerW,
            paint = footPaint,
            lineHeight = footSize * 1.24f,
            maxLines = 2,
        )
    }

    private fun drawWrappedLines(
        canvas: Canvas,
        text: String,
        x: Float,
        startY: Float,
        maxWidth: Float,
        paint: Paint,
        lineHeight: Float,
        maxLines: Int = 2,
    ): Float {
        if (text.isEmpty()) return startY
        var y = startY + paint.textSize * 0.85f
        var start = 0
        var line = 0
        while (start < text.length && line < maxLines) {
            val count = paint.breakText(text, start, text.length, true, maxWidth, null)
            if (count <= 0) break
            val isLast = line == maxLines - 1 && start + count < text.length
            val slice = if (isLast && count > 1) {
                text.substring(start, start + count - 1) + "…"
            } else {
                text.substring(start, start + count)
            }
            canvas.drawText(slice, x, y, paint)
            start += count
            line++
            if (start < text.length && line < maxLines) {
                y += lineHeight
            }
        }
        return y
    }

    private fun drawRoundedCover(
        canvas: Canvas,
        dest: RectF,
        corner: Float,
        bitmap: Bitmap?,
        work: AnnualWorkStat,
        palette: AnnualShareCardPalette,
    ) {
        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = blendArgb(palette.surfaceElevatedArgb, palette.primaryArgb, 0.18f)
        }
        canvas.drawRoundRect(dest, corner, corner, bgPaint)
        if (bitmap != null && !bitmap.isRecycled && bitmap.width > 0 && bitmap.height > 0) {
            val clipPath = Path().apply { addRoundRect(dest, corner, corner, Path.Direction.CW) }
            val src = centerCropRect(bitmap.width, bitmap.height, dest.width(), dest.height())
            val bmpPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
            val save = canvas.save()
            canvas.clipPath(clipPath)
            canvas.drawBitmap(bitmap, src, dest, bmpPaint)
            canvas.restoreToCount(save)
        } else {
            // 无封面或下载失败时的优雅黑胶占位符
            val cx = dest.centerX()
            val cy = dest.centerY()
            val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = 2.6f
                color = withAlpha(palette.primaryArgb, 170)
            }
            canvas.drawCircle(cx, cy, dest.width() * 0.28f, ringPaint)
            val glyph = work.name.trim().firstOrNull()?.toString() ?: "♪"
            val glyphPaint = paintText(palette.primaryArgb, max(22f, dest.width() * 0.24f), bold = true).apply {
                textAlign = Paint.Align.CENTER
            }
            val fm = glyphPaint.fontMetrics
            canvas.drawText(glyph, cx, cy - (fm.ascent + fm.descent) * 0.5f, glyphPaint)
        }
        val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 1.5f
            color = withAlpha(palette.onBackgroundArgb, if (palette.isDark) 36 else 24)
        }
        canvas.drawRoundRect(dest, corner, corner, borderPaint)
    }

    private fun centerCropRect(srcW: Int, srcH: Int, dstW: Float, dstH: Float): Rect {
        val srcRatio = srcW.toFloat() / srcH.toFloat()
        val dstRatio = dstW / dstH
        return if (srcRatio > dstRatio) {
            val targetW = (srcH * dstRatio).toInt().coerceIn(1, srcW)
            val left = (srcW - targetW) / 2
            Rect(left, 0, left + targetW, srcH)
        } else {
            val targetH = (srcW / dstRatio).toInt().coerceIn(1, srcH)
            val top = (srcH - targetH) / 2
            Rect(0, top, srcW, top + targetH)
        }
    }

    private fun paintText(colorArgb: Int, sizePx: Float, bold: Boolean): Paint =
        Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG or Paint.LINEAR_TEXT_FLAG).apply {
            color = colorArgb
            textSize = sizePx
            typeface = if (bold) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
            hinting = Paint.HINTING_OFF
        }

    /** 支持中英混排与 Emoji 代理对的多行自适应换行绘制，返回实际绘制行数。 */
    private fun drawWrappedCaption(
        canvas: Canvas,
        text: String,
        x: Float,
        firstBaselineY: Float,
        maxWidth: Float,
        paint: Paint,
        lineHeight: Float,
        maxLines: Int = 2,
    ): Int {
        if (text.isEmpty() || maxWidth <= 8f) return 0
        var start = 0
        var line = 0
        while (start < text.length && line < maxLines) {
            var count = paint.breakText(text, start, text.length, true, maxWidth, null)
            if (count <= 0) break
            // 避免截断 UTF-16 Emoji 代理对
            if (start + count < text.length && Character.isHighSurrogate(text[start + count - 1])) {
                count = (count - 1).coerceAtLeast(1)
            }
            val isLast = line == maxLines - 1 && start + count < text.length
            val slice = if (isLast) {
                ellipsize(text.substring(start), paint, maxWidth)
            } else {
                text.substring(start, start + count)
            }
            canvas.drawText(slice, x, firstBaselineY + line * lineHeight, paint)
            start += count
            line++
        }
        return line.coerceAtLeast(1)
    }

    private fun ellipsize(text: String, paint: Paint, maxW: Float): String {
        if (text.isEmpty() || maxW <= 4f) return ""
        if (paint.measureText(text) <= maxW) return text
        val ellipsis = "…"
        val ellW = paint.measureText(ellipsis)
        var lo = 0
        var hi = text.length
        while (lo < hi) {
            val mid = (lo + hi + 1) ushr 1
            if (paint.measureText(text, 0, mid) + ellW <= maxW) {
                lo = mid
            } else {
                hi = mid - 1
            }
        }
        return if (lo <= 0) ellipsis else text.substring(0, lo) + ellipsis
    }

    private fun deriveVinylLabelColor(workKey: String, palette: AnnualShareCardPalette): Int {
        val swatches = intArrayOf(
            palette.primaryArgb,
            palette.secondaryArgb,
            palette.tertiaryArgb,
            0xFFE07A5F.toInt(),
            0xFF3D9970.toInt(),
            0xFFD9A441.toInt(),
        )
        val idx = (workKey.hashCode() and 0x7fffffff) % swatches.size
        return swatches[idx]
    }

    private fun withAlpha(argb: Int, alpha: Int): Int =
        Color.argb(alpha.coerceIn(0, 255), Color.red(argb), Color.green(argb), Color.blue(argb))

    private fun blendArgb(c1: Int, c2: Int, ratio: Float): Int {
        val t = ratio.coerceIn(0f, 1f)
        val inv = 1f - t
        val r = (Color.red(c1) * inv + Color.red(c2) * t).toInt().coerceIn(0, 255)
        val g = (Color.green(c1) * inv + Color.green(c2) * t).toInt().coerceIn(0, 255)
        val b = (Color.blue(c1) * inv + Color.blue(c2) * t).toInt().coerceIn(0, 255)
        return Color.argb(255, r, g, b)
    }
}
