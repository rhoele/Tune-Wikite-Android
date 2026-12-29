package com.auramusic.wiki.classic

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PathMeasure
import android.graphics.RadialGradient
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin

/** 分享卡片画幅与内容规格（Round 3：支持 9:16、1:1、4:5、3:2 横版、16:9 宽屏与代表作品卡）。 */
enum class AnnualShareCardFormat(
    val widthPx: Int,
    val heightPx: Int,
    val fileSuffix: String,
    val label: String,
) {
    STORY_9_16(1080, 1920, "story_9x16", "9:16 故事卡"),
    SQUARE_1_1(1080, 1080, "summary_1x1", "1:1 总结卡"),
    HEATMAP_4_5(1080, 1350, "heatmap_4x5", "4:5 热力图卡"),
    LANDSCAPE_3_2(1620, 1080, "landscape_3x2", "3:2 横版"),
    LANDSCAPE_16_9(1920, 1080, "landscape_16x9", "16:9 宽屏"),
    WORKS_9_16(1080, 1920, "works_9x16", "代表作品卡");

    val isLandscape: Boolean get() = widthPx > heightPx
}

/** 分享卡片视觉主题（自研 4 套主题，不抄袭第三方版权配色）。 */
enum class AnnualShareTheme(
    val id: String,
    val label: String,
) {
    FOLLOW_APP("follow", "随应用主题"),
    WARM_GOLD_VINYL("gold", "暖金唱片"),
    SPECTRUM_CYAN("cyan", "青蓝频谱"),
    DAYLIGHT_PAPER("paper", "晨光纸感"),
}

/** 分享与数据艺术渲染调色板（纯 ARGB，供 Compose 屏幕与离线 PNG 同源复用）。 */
data class AnnualShareCardPalette(
    val isDark: Boolean,
    val backgroundArgb: Int,
    val surfaceArgb: Int,
    val surfaceElevatedArgb: Int,
    val primaryArgb: Int,
    val secondaryArgb: Int,
    val tertiaryArgb: Int,
    val onBackgroundArgb: Int,
    val onSurfaceMutedArgb: Int,
    val successArgb: Int = if (isDark) 0xFF4CD97B.toInt() else 0xFF1B8E4B.toInt(),
    val warningArgb: Int = if (isDark) 0xFFFFB74D.toInt() else 0xFFC77700.toInt(),
    val dangerArgb: Int = if (isDark) 0xFFFF7A85.toInt() else 0xFFD93848.toInt(),
    val themeTag: String = AnnualShareTheme.FOLLOW_APP.id,
) {
    fun cacheHash(): String {
        val parts = intArrayOf(
            if (isDark) 1 else 0,
            backgroundArgb,
            surfaceArgb,
            primaryArgb,
            secondaryArgb,
            tertiaryArgb,
            onBackgroundArgb,
            themeTag.hashCode(),
        )
        return Integer.toHexString(parts.contentHashCode())
    }

    companion object {
        fun resolve(theme: AnnualShareTheme, appBase: AnnualShareCardPalette): AnnualShareCardPalette =
            when (theme) {
                AnnualShareTheme.FOLLOW_APP -> appBase.copy(themeTag = theme.id)
                AnnualShareTheme.WARM_GOLD_VINYL -> AnnualShareCardPalette(
                    isDark = true,
                    backgroundArgb = 0xFF12100E.toInt(),
                    surfaceArgb = 0xFF1D1916.toInt(),
                    surfaceElevatedArgb = 0xFF29231E.toInt(),
                    primaryArgb = 0xFFF2B65A.toInt(),
                    secondaryArgb = 0xFFD98A4E.toInt(),
                    tertiaryArgb = 0xFF9C6B43.toInt(),
                    onBackgroundArgb = 0xFFF6EFE6.toInt(),
                    onSurfaceMutedArgb = 0xFFB8A99A.toInt(),
                    successArgb = 0xFF66D18D.toInt(),
                    warningArgb = 0xFFFFB84D.toInt(),
                    dangerArgb = 0xFFEC6E6E.toInt(),
                    themeTag = theme.id,
                )

                AnnualShareTheme.SPECTRUM_CYAN -> AnnualShareCardPalette(
                    isDark = true,
                    backgroundArgb = 0xFF0A131A.toInt(),
                    surfaceArgb = 0xFF12212C.toInt(),
                    surfaceElevatedArgb = 0xFF192E3D.toInt(),
                    primaryArgb = 0xFF3CE0C8.toInt(),
                    secondaryArgb = 0xFF4CA4FF.toInt(),
                    tertiaryArgb = 0xFF6A7BFF.toInt(),
                    onBackgroundArgb = 0xFFEAF6F9.toInt(),
                    onSurfaceMutedArgb = 0xFF95B0BE.toInt(),
                    successArgb = 0xFF4CE09B.toInt(),
                    warningArgb = 0xFFFFC15E.toInt(),
                    dangerArgb = 0xFFFF7686.toInt(),
                    themeTag = theme.id,
                )

                AnnualShareTheme.DAYLIGHT_PAPER -> AnnualShareCardPalette(
                    isDark = false,
                    backgroundArgb = 0xFFF6F3EC.toInt(),
                    surfaceArgb = 0xFFFFFFFF.toInt(),
                    surfaceElevatedArgb = 0xFFECE7DC.toInt(),
                    primaryArgb = 0xFF285FD0.toInt(),
                    secondaryArgb = 0xFF1E8E7A.toInt(),
                    tertiaryArgb = 0xFFD47B2A.toInt(),
                    onBackgroundArgb = 0xFF171D26.toInt(),
                    onSurfaceMutedArgb = 0xFF5D6777.toInt(),
                    successArgb = 0xFF1B8E4B.toInt(),
                    warningArgb = 0xFFC77700.toInt(),
                    dangerArgb = 0xFFD33B4A.toInt(),
                    themeTag = theme.id,
                )
            }
    }
}

/** 隐私与分享配置：默认隐藏昵称，支持画幅、主题、布局预设、自定义积木与多卡分页。 */
data class AnnualShareOptions(
    val format: AnnualShareCardFormat = AnnualShareCardFormat.STORY_9_16,
    val theme: AnnualShareTheme = AnnualShareTheme.FOLLOW_APP,
    val includeNickname: Boolean = false,
    val selectedBlocks: Set<AnnualShareBlockId> = emptySet(),
    val pageIndex: Int = 0,
    val debugBounds: Boolean = false,
    val workWallConfig: AnnualWorkWallEngine.WallConfig = AnnualWorkWallEngine.WallConfig(),
    val rejectionInsights: AnnualRejectionInsights.InsightsSummary? = null,
    val layoutPreset: AnnualShareCardLayoutEngine.LayoutPreset = AnnualShareCardLayoutEngine.LayoutPreset.EDITORIAL,
    val blockOrder: List<AnnualShareBlockId> = emptyList(),
    val blockSpanOverrides: Map<AnnualShareBlockId, AnnualShareCardLayoutEngine.BlockSpan> = emptyMap(),
    val layoutProportions: AnnualShareCardLayoutEngine.LayoutProportions = AnnualShareCardLayoutEngine.LayoutProportions(),
)

/**
 * 纯 Kotlin 数据驱动几何规格构建器（无 Android 依赖，可直接在 JVM 单元测试边界与归一化精度）。
 */
object AnnualArtSpecBuilder {

    data class StarPoint(val nx: Float, val ny: Float, val radiusNorm: Float, val alpha: Float)
    data class RingArcSpec(val type: Int, val label: String, val sweepDeg: Float, val share: Float, val count: Int)
    data class WavePoint(val month: Int, val nx: Float, val ny: Float, val count: Int, val isPeak: Boolean)

    /** 统计图坐标轴友好刻度规格（全整数、严格升序、无重复、无除零）。 */
    data class ChartAxisScale(
        val minValue: Int,
        val ceiling: Int,
        val ticks: List<Int>,
    )

    /**
     * 生成友好的整数参考刻度（默认 2 段即 0 / 中位 / 上限），兼容 0 条、极小值(1~4)到大跨度(上千条)。
     */
    fun buildNiceScale(maxValue: Int, desiredIntervals: Int = 2): ChartAxisScale {
        val safeMax = maxValue.coerceAtLeast(0)
        val intervals = desiredIntervals.coerceIn(1, 5)
        if (safeMax <= 1) {
            return ChartAxisScale(minValue = 0, ceiling = 1, ticks = listOf(0, 1))
        }
        if (safeMax == 2 && intervals == 2) {
            return ChartAxisScale(minValue = 0, ceiling = 2, ticks = listOf(0, 1, 2))
        }
        val rawStep = safeMax.toDouble() / intervals.toDouble()
        val exp = floor(log10(rawStep)).toInt()
        val pow10 = 10.0.pow(exp)
        val candidates = doubleArrayOf(1.0, 1.5, 2.0, 2.5, 3.0, 4.0, 5.0, 6.0, 8.0, 10.0)
        var step = ceil(rawStep).toInt().coerceAtLeast(1)
        for (c in candidates) {
            val cand = c * pow10
            val rounded = cand.roundToInt()
            if (rounded >= 1 && abs(cand - rounded) < 1e-6 && rounded.toLong() * intervals >= safeMax.toLong()) {
                step = rounded
                break
            }
        }
        val ceiling = (step.toLong() * intervals).coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
        val ticks = (0..intervals).map { it * step }
        return ChartAxisScale(minValue = 0, ceiling = ceiling, ticks = ticks)
    }

    /** 紧凑整数格式化（用于坐标轴刻度标签，不出现冗余小数）。 */
    fun formatCompactCount(value: Int, unit: String = ""): String {
        val safe = value.coerceAtLeast(0)
        val num = when {
            safe >= 10_000 -> {
                val w = safe / 10_000.0
                if (safe % 10_000 == 0) "${safe / 10_000}w" else String.format(Locale.ROOT, "%.1fw", w)
            }
            safe >= 1_000 -> {
                val k = safe / 1_000.0
                if (safe % 1_000 == 0) "${safe / 1_000}k" else String.format(Locale.ROOT, "%.1fk", k)
            }
            else -> safe.toString()
        }
        return if (unit.isEmpty()) num else "$num$unit"
    }

    /** 计算目标年份 1..12 月每月 1 日在 53×7 日历网格中对应的精确周列索引（自动兼容平年与闰年）。 */
    fun buildHeatmapMonthColumns(year: Int, firstDayOfWeekIso: Int): List<Pair<Int, Int>> {
        val offset = (firstDayOfWeekIso - 1).coerceIn(0, 6)
        val safeYear = year.coerceIn(1970, 2100)
        return (1..12).map { month ->
            val dayOfYear = LocalDate.of(safeYear, month, 1).dayOfYear
            val col = (offset + dayOfYear - 1) / 7
            month to col
        }
    }

    /** 依据全年每日/月度数据生成确定性星轨光点（上限 64 颗，全部归一化于 [0, 1]）。 */
    fun buildCoverStars(snapshot: AnnualReportSnapshot): List<StarPoint> {
        val daily = snapshot.heatmap.dailyCounts
        val maxDay = max(1, snapshot.heatmap.maxDailyCount)
        val out = ArrayList<StarPoint>(64)
        if (daily.isEmpty() || snapshot.totalContributions == 0) {
            for (i in 0 until 24) {
                val angle = (i / 24.0) * 2.0 * PI
                val r = 0.28 + (i % 4) * 0.09
                val nx = (0.5 + cos(angle) * r).toFloat().coerceIn(0.04f, 0.96f)
                val ny = (0.5 + sin(angle) * r).toFloat().coerceIn(0.04f, 0.96f)
                out.add(StarPoint(nx, ny, 0.35f, 0.22f + (i % 3) * 0.12f))
            }
            return out
        }
        val activeIndices = ArrayList<Int>()
        for (i in daily.indices) {
            if (daily[i] > 0) activeIndices.add(i)
        }
        val step = max(1, activeIndices.size / 64)
        var picked = 0
        var idx = 0
        while (idx < activeIndices.size && picked < 64) {
            val dayIdx = activeIndices[idx]
            val cnt = daily[dayIdx]
            val intensity = (cnt.toFloat() / maxDay).coerceIn(0.15f, 1f)
            val angle = (dayIdx.toDouble() / max(1, daily.size)) * 2.0 * PI - PI / 2.0
            val ringRadius = 0.24 + (0.20 * (1.0 - intensity * 0.45)) + ((dayIdx % 5) - 2) * 0.018
            val nx = (0.5 + cos(angle) * ringRadius).toFloat().coerceIn(0.04f, 0.96f)
            val ny = (0.5 + sin(angle) * ringRadius).toFloat().coerceIn(0.04f, 0.96f)
            out.add(StarPoint(nx, ny, 0.35f + intensity * 0.65f, 0.30f + intensity * 0.65f))
            picked++
            idx += step
        }
        return out
    }

    /** 依据已知领域分布生成黑胶同心唱片环角度（排除 type=0 兜底项）。 */
    fun buildDomainRings(snapshot: AnnualReportSnapshot): List<RingArcSpec> {
        val known = snapshot.typeDistribution.filter { it.type != 0 && it.count > 0 }.take(6)
        val knownTotal = max(1, known.sumOf { it.count })
        return known.map { stat ->
            val ratio = (stat.count.toFloat() / knownTotal).coerceIn(0f, 1f)
            val sweep = (ratio * 320f).coerceIn(18f, 336f)
            RingArcSpec(
                type = stat.type,
                label = AnnualReportAggregator.typeDisplayName(stat.type),
                sweepDeg = sweep,
                share = stat.share,
                count = stat.count,
            )
        }
    }

    /** 生成 12 个月波形归一化坐标（nx ∈ [0,1], ny ∈ [0,1]，0 严格对齐 Y 轴上限、1 严格对齐 0 基线）。 */
    fun buildMonthlyWave(snapshot: AnnualReportSnapshot): List<WavePoint> {
        val rawMax = snapshot.monthlyStats.maxOfOrNull { it.totalCount } ?: 0
        val scale = buildNiceScale(rawMax)
        val ceiling = max(1, scale.ceiling)
        return (0 until 12).map { i ->
            val stat = snapshot.monthlyStats.getOrNull(i) ?: AnnualMonthStat(i + 1, 0, 0, 0)
            val nx = i / 11f
            val ratio = (stat.totalCount.toFloat() / ceiling).coerceIn(0f, 1f)
            val ny = (1f - ratio).coerceIn(0f, 1f)
            WavePoint(
                month = stat.month,
                nx = nx,
                ny = ny,
                count = stat.totalCount,
                isPeak = stat.month == snapshot.peakMonth && stat.totalCount > 0,
            )
        }
    }
}

/**
 * 同源 Android Canvas 渲染引擎（Screen & PNG Single Source of Truth）。
 *
 * 设计核心：
 * - Compose 屏幕端通过 `Modifier.drawWithCache { ... drawIntoCanvas { it.nativeCanvas } }` 调用；
 * - 离线 PNG 导出端在后台 IO 线程直接把 `Bitmap` 包装为 `Canvas` 调用同一份绘制函数；
 * - 彻底消灭 Phase 1 中「预览简版 9:14 与导出 9:16 两套实现不一致」的割裂问题。
 */
object AnnualCanvasRenderer {

    /**
     * 渲染器缓存版本号：纳入 [AnnualReportShareExporter.buildCacheKey]，
     * 确保跨版本调整标题文案、排版或图表渲染后，离线导出不会命中旧版 APK 遗留的磁盘 PNG 缓存。
     */
    internal const val RENDERER_CACHE_VERSION = "r7.2.2_domain_header_v2"

    internal data class DomainHeaderCopyPlan(
        val title: String,
        val subtitle: String,
        val isNarrowMode: Boolean,
        val displayPlan: DomainDisplayPlan,
    )

    // ------------------------------------------------------------------
    // 1. 数据驱动艺术图表（供屏幕 Story 页 + 分享卡复用）
    // ------------------------------------------------------------------

    /** 封面数据星轨与 12 月密度年轮（对应 Page 1 Cover）。 */
    fun drawCoverArtwork(
        canvas: Canvas,
        w: Float,
        h: Float,
        snapshot: AnnualReportSnapshot,
        palette: AnnualShareCardPalette,
        progress: Float = 1f,
    ) {
        val t = progress.coerceIn(0f, 1f)
        val cx = w * 0.5f
        val cy = h * 0.5f
        val minDim = min(w, h)
        val maxR = minDim * 0.46f

        // 中心柔和光晕
        val glow = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = RadialGradient(
                cx,
                cy,
                maxR * 1.08f,
                withAlpha(palette.primaryArgb, if (palette.isDark) 86 else 52),
                Color.TRANSPARENT,
                Shader.TileMode.CLAMP,
            )
        }
        canvas.drawCircle(cx, cy, maxR * 1.08f, glow)

        // 同心黑胶年轮细线
        val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = max(1.5f, minDim * 0.004f)
        }
        val ringRadii = floatArrayOf(0.46f, 0.37f, 0.28f)
        val ringAlphas = intArrayOf(38, 64, 42)
        for (i in ringRadii.indices) {
            ringPaint.color = withAlpha(palette.primaryArgb, ringAlphas[i])
            canvas.drawCircle(cx, cy, minDim * ringRadii[i] * (0.92f + 0.08f * t), ringPaint)
        }

        // 12 个月密度径向脉冲刻度（绕外环一周）
        val maxMonth = max(1, snapshot.monthlyStats.maxOfOrNull { it.totalCount } ?: 1)
        val tickPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            strokeCap = Paint.Cap.ROUND
            strokeWidth = max(3f, minDim * 0.011f)
        }
        for (m in 0 until 12) {
            val stat = snapshot.monthlyStats.getOrNull(m) ?: continue
            val ratio = (stat.totalCount.toFloat() / maxMonth).coerceIn(0f, 1f)
            val angle = (m / 12.0) * 2.0 * PI - PI / 2.0
            val rInner = minDim * 0.37f
            val rOuter = rInner + minDim * (0.025f + 0.085f * ratio) * t
            val isPeak = stat.month == snapshot.peakMonth && stat.totalCount > 0
            tickPaint.color = when {
                isPeak -> palette.primaryArgb
                stat.totalCount > 0 -> withAlpha(palette.primaryArgb, 130)
                else -> withAlpha(palette.onBackgroundArgb, 28)
            }
            canvas.drawLine(
                (cx + cos(angle) * rInner).toFloat(),
                (cy + sin(angle) * rInner).toFloat(),
                (cx + cos(angle) * rOuter).toFloat(),
                (cy + sin(angle) * rOuter).toFloat(),
                tickPaint,
            )
        }

        // 确定性活跃星点与轨迹连线（入场时由外缘汇聚至真实数据星轨坐标）
        val stars = AnnualArtSpecBuilder.buildCoverStars(snapshot)
        val starPaint = Paint(Paint.ANTI_ALIAS_FLAG)
        val trailPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = max(1.2f, minDim * 0.003f)
            color = withAlpha(palette.tertiaryArgb, ((if (palette.isDark) 58 else 36) * t).roundToInt())
        }
        val spread = 1f + 0.28f * (1f - t)
        val trailPath = Path()
        stars.forEachIndexed { idx, s ->
            val sx = cx + (s.nx * w - cx) * spread
            val sy = cy + (s.ny * h - cy) * spread
            if (idx == 0) trailPath.moveTo(sx, sy) else trailPath.lineTo(sx, sy)
        }
        if (stars.size >= 3) {
            canvas.drawPath(trailPath, trailPaint)
        }
        for (s in stars) {
            val sx = cx + (s.nx * w - cx) * spread
            val sy = cy + (s.ny * h - cy) * spread
            val r = max(2f, minDim * 0.014f * s.radiusNorm) * (0.45f + 0.55f * t)
            starPaint.color = withAlpha(palette.primaryArgb, (s.alpha * 255 * t).roundToInt())
            canvas.drawCircle(sx, sy, r, starPaint)
        }
    }

    /**
     * 365/366 天贡献日历热力图（53×7 矩阵 + 精确闰年月份刻度线 + 星期左轴 + 最长连续标带 + 峰值星标）。
     *
     * 修复横轴对齐：月份标签不再固定悬浮于 bounds 顶边，而是直接紧贴网格实际 `originY` 上方，
     * 并为每月初周列绘制 1px 淡色引导刻度线，消除横轴错位感与无意义垂直断层。
     */
    fun drawHeatmap365(
        canvas: Canvas,
        bounds: RectF,
        snapshot: AnnualReportSnapshot,
        palette: AnnualShareCardPalette,
        progress: Float = 1f,
        showMonthLabels: Boolean = true,
    ) {
        val hm = snapshot.heatmap
        val daysCount = hm.yearLengthDays.coerceIn(365, 366)
        val firstDowOffset = (hm.firstDayOfWeekIso - 1).coerceIn(0, 6) // 0=Mon..6=Sun
        val totalSlots = firstDowOffset + daysCount
        val cols = (totalSlots + 6) / 7

        val leftAxisW = if (showMonthLabels) max(20f, bounds.width() * 0.036f) else 0f
        val monthBandH = if (showMonthLabels) max(20f, min(bounds.height() * 0.17f, 28f)) else 0f
        val legendBandH = if (showMonthLabels && bounds.height() >= 96f) max(22f, min(bounds.height() * 0.16f, 28f)) else 0f

        val availW = max(60f, bounds.width() - leftAxisW)
        val availH = max(28f, bounds.height() - monthBandH - legendBandH)

        val gap = max(1.4f, min(availW / (cols * 5.4f), availH / 32f))
        val cellW = (availW - gap * (cols - 1)) / cols
        val cellH = (availH - gap * 6) / 7f
        val cellSize = min(cellW, cellH)
        val actualW = cellSize * cols + gap * (cols - 1)
        val actualH = cellSize * 7 + gap * 6

        val totalBlockH = monthBandH + actualH + legendBandH
        val blockTop = bounds.top + max(0f, (bounds.height() - totalBlockH) * 0.5f)
        val originX = bounds.left + leftAxisW + (availW - actualW) * 0.5f
        val originY = blockTop + monthBandH
        val corner = cellSize * 0.28f

        // 1. 精确月界垂直引导线 + 紧贴网格上沿的月份刻度（自动适配闰年）
        if (showMonthLabels) {
            val monthCols = AnnualArtSpecBuilder.buildHeatmapMonthColumns(snapshot.year, hm.firstDayOfWeekIso)
            val labelTextSize = max(10f, min(monthBandH * 0.62f, cellSize * 1.55f))
            val monthPaint = paintText(palette.onSurfaceMutedArgb, labelTextSize, bold = false)
            val tickPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = withAlpha(palette.onBackgroundArgb, if (palette.isDark) 44 else 36)
                strokeWidth = max(1f, cellSize * 0.10f)
            }
            val labelBaseline = originY - max(5f, monthBandH * 0.28f)
            val tickTop = originY - max(4f, monthBandH * 0.18f)
            val tickBottom = originY + actualH
            var lastLabelRight = -1f
            for ((month, col) in monthCols) {
                val colX = originX + col * (cellSize + gap)
                // 每月起始周列左侧细微引导刻度
                if (month > 1) {
                    val lineX = colX - gap * 0.5f
                    canvas.drawLine(lineX, tickTop, lineX, tickBottom, tickPaint)
                }
                val text = "${month}月"
                val tw = monthPaint.measureText(text)
                val maxRight = originX + actualW
                val drawX = min(colX, maxRight - tw)
                if (drawX >= lastLabelRight + 4f) {
                    canvas.drawText(text, drawX, labelBaseline, monthPaint)
                    lastLabelRight = drawX + tw
                }
            }

            // 左侧星期锚点（一 / 四 / 日 精准对齐第 0 / 3 / 6 行）
            val dowPaint = paintText(palette.onSurfaceMutedArgb, max(9f, min(cellSize * 1.05f, 16f)), bold = false)
            val dowRows = arrayOf(0 to "一", 3 to "四", 6 to "日")
            for ((rowIdx, label) in dowRows) {
                val rowCenterY = originY + rowIdx * (cellSize + gap) + cellSize * 0.78f
                canvas.drawText(label, bounds.left + 1f, rowCenterY, dowPaint)
            }
        }

        // 2. 绘制 365/366 天热力网格
        val maxCnt = max(1, hm.maxDailyCount)
        val cellPaint = Paint(Paint.ANTI_ALIAS_FLAG)
        val streakOutline = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = max(1.2f, cellSize * 0.14f)
            color = withAlpha(palette.secondaryArgb, 215)
        }
        val peakRing = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = max(1.8f, cellSize * 0.22f)
            color = palette.warningArgb
        }

        val visibleLimit = (daysCount * progress.coerceIn(0.05f, 1f)).roundToInt()
        val rect = RectF()
        for (dayIndex in 0 until daysCount) {
            if (dayIndex > visibleLimit) break
            val slot = firstDowOffset + dayIndex
            val col = slot / 7
            val row = slot % 7
            val left = originX + col * (cellSize + gap)
            val top = originY + row * (cellSize + gap)
            rect.set(left, top, left + cellSize, top + cellSize)

            val cnt = hm.dailyCounts.getOrElse(dayIndex) { 0 }
            val dayOfYear = dayIndex + 1
            cellPaint.color = heatLevelColor(cnt, maxCnt, palette)
            canvas.drawRoundRect(rect, corner, corner, cellPaint)

            val inStreak = hm.longestStreakStartDayOfYear > 0 &&
                dayOfYear in hm.longestStreakStartDayOfYear..hm.longestStreakEndDayOfYear &&
                (hm.longestStreakEndDayOfYear - hm.longestStreakStartDayOfYear) >= 2
            if (inStreak) {
                canvas.drawRoundRect(rect, corner, corner, streakOutline)
            }
            if (dayOfYear == hm.peakDayOfYear && cnt > 0) {
                canvas.drawRoundRect(
                    RectF(left - 1f, top - 1f, left + cellSize + 1f, top + cellSize + 1f),
                    corner + 1f,
                    corner + 1f,
                    peakRing,
                )
            }
        }

        // 3. 底部真实量级色阶标尺（0 □□□□□ 最高单日 N 条），紧贴网格下沿并随动画平滑显现
        if (legendBandH > 0f) {
            val legendAlpha = ((progress - 0.12f) / 0.35f).coerceIn(0f, 1f)
            val legSize = max(8.5f, min(cellSize * 0.96f, 13.5f))
            val legGap = max(3f, legSize * 0.36f)
            val textSize = max(11.5f, min(legendBandH * 0.56f, 16f))
            val legPaint = paintText(
                withAlpha(palette.onSurfaceMutedArgb, (255 * legendAlpha).roundToInt()),
                textSize,
                bold = false,
            )
            val maxText = if (hm.maxDailyCount > 0) "${AnnualArtSpecBuilder.formatCompactCount(hm.maxDailyCount)} 条" else "0 条"
            val minText = "0"
            val prefixText = "单日"
            val levels = intArrayOf(0, 1, 2, 3, 4)
            val maxW = legPaint.measureText(maxText)
            val minW = legPaint.measureText(minText)
            val prefixW = legPaint.measureText(prefixText)
            val totalSwatchesW = levels.size * legSize + (levels.size - 1) * legGap
            val rightEdge = originX + actualW
            val groupW = minW + legGap + totalSwatchesW + legGap + maxW
            var lx = rightEdge - groupW
            val ly = originY + actualH + legendBandH * 0.78f
            if (lx - prefixW - legGap * 2f >= originX) {
                canvas.drawText(prefixText, originX, ly, legPaint)
            }
            canvas.drawText(minText, lx, ly, legPaint)
            lx += minW + legGap
            val swTop = ly - legSize * 0.84f
            for (lv in levels) {
                val baseCol = heatLevelColor(lv, 4, palette)
                cellPaint.color = withAlpha(baseCol, (Color.alpha(baseCol) * legendAlpha).roundToInt())
                canvas.drawRoundRect(RectF(lx, swTop, lx + legSize, swTop + legSize), legSize * 0.25f, legSize * 0.25f, cellPaint)
                lx += legSize + legGap
            }
            canvas.drawText(maxText, lx, ly, legPaint)
        }
    }

    /** 贡献领域黑胶同心唱片环（外圈到内圈依次展示各官方领域，支持选中环高亮聚焦）。 */
    fun drawDomainVinylRings(
        canvas: Canvas,
        bounds: RectF,
        snapshot: AnnualReportSnapshot,
        palette: AnnualShareCardPalette,
        progress: Float = 1f,
        highlightedIndex: Int = -1,
    ) {
        val rings = AnnualArtSpecBuilder.buildDomainRings(snapshot)
        val cx = bounds.centerX()
        val cy = bounds.centerY()
        val maxR = min(bounds.width(), bounds.height()) * 0.46f
        val minR = maxR * 0.34f
        val count = max(1, rings.size)
        val step = (maxR - minR) / max(1, count)
        val strokeW = (step * 0.62f).coerceIn(maxR * 0.06f, maxR * 0.14f)

        // 黑胶唱片底盘与微弱沟槽
        val discPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = withAlpha(palette.onBackgroundArgb, if (palette.isDark) 14 else 10)
        }
        canvas.drawCircle(cx, cy, maxR + strokeW * 0.55f, discPaint)

        val groovePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 1.2f
            color = withAlpha(palette.onBackgroundArgb, if (palette.isDark) 22 else 18)
            pathEffect = DashPathEffect(floatArrayOf(4f, 6f), 0f)
        }
        canvas.drawCircle(cx, cy, maxR + strokeW * 0.3f, groovePaint)

        // 12 点钟方向起点基准短刻度，清晰指示各环顺时针比例起点
        val startTickPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = withAlpha(palette.onSurfaceMutedArgb, if (palette.isDark) 110 else 90)
            strokeWidth = max(1.5f, strokeW * 0.14f)
            strokeCap = Paint.Cap.ROUND
        }
        canvas.drawLine(cx, cy - maxR - strokeW * 0.65f, cx, cy - maxR - strokeW * 0.22f, startTickPaint)

        val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = strokeW
            strokeCap = Paint.Cap.ROUND
            color = withAlpha(palette.onBackgroundArgb, if (palette.isDark) 20 else 16)
        }
        val arcPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = strokeW
            strokeCap = Paint.Cap.ROUND
        }

        val ringColors = domainPaletteColors(palette)
        val t = progress.coerceIn(0f, 1f)
        val oval = RectF()
        rings.forEachIndexed { idx, spec ->
            val r = maxR - idx * step
            oval.set(cx - r, cy - r, cx + r, cy + r)
            canvas.drawCircle(cx, cy, r, trackPaint)
            val baseColor = ringColors[idx % ringColors.size]
            val isFocused = highlightedIndex == idx
            val dimmed = highlightedIndex >= 0 && !isFocused
            arcPaint.strokeWidth = if (isFocused) strokeW * 1.24f else strokeW
            arcPaint.color = if (dimmed) withAlpha(baseColor, 95) else baseColor
            canvas.drawArc(oval, -90f, spec.sweepDeg * t, false, arcPaint)
        }

        // 中心唱片标（主攻/聚焦领域百分比 + 名称 + 真实条数/总量锚点）
        val centerBg = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = palette.surfaceElevatedArgb
        }
        canvas.drawCircle(cx, cy, minR * 0.82f, centerBg)
        val centerRing = rings.getOrNull(highlightedIndex) ?: rings.firstOrNull()
        val knownTotal = rings.sumOf { it.count }.coerceAtLeast(snapshot.totalContributions)
        if (centerRing != null) {
            val pctText = AnnualReportAggregator.formatSharePercent(centerRing.share, centerRing.count)
            val accentColor = if (highlightedIndex in rings.indices) {
                ringColors[highlightedIndex % ringColors.size]
            } else {
                palette.primaryArgb
            }
            val pctPaint = paintText(accentColor, minR * 0.40f, bold = true).apply {
                textAlign = Paint.Align.CENTER
            }
            val labelPaint = paintText(palette.onBackgroundArgb, minR * 0.21f, bold = true).apply {
                textAlign = Paint.Align.CENTER
            }
            val anchorPaint = paintText(palette.onSurfaceMutedArgb, max(9f, minR * 0.17f), bold = false).apply {
                textAlign = Paint.Align.CENTER
            }
            val anchorText = "${AnnualArtSpecBuilder.formatCompactCount(centerRing.count)}/${AnnualArtSpecBuilder.formatCompactCount(knownTotal)}条"
            if (minR >= 36f) {
                canvas.drawText(pctText, cx, cy - minR * 0.02f, pctPaint)
                canvas.drawText(ellipsize(centerRing.label, labelPaint, minR * 1.38f), cx, cy + minR * 0.25f, labelPaint)
                canvas.drawText(ellipsize(anchorText, anchorPaint, minR * 1.38f), cx, cy + minR * 0.48f, anchorPaint)
            } else {
                canvas.drawText(pctText, cx, cy + minR * 0.08f, pctPaint)
                canvas.drawText(ellipsize(centerRing.label, labelPaint, minR * 1.32f), cx, cy + minR * 0.36f, labelPaint)
            }
        }
    }

    /** 12 个月连续音频波形 + 四季色带 + 轻量 Y 轴友好参考刻度（对应 Page 4 上半区 & 分享卡）。 */
    fun drawMonthlyWaveform(
        canvas: Canvas,
        bounds: RectF,
        snapshot: AnnualReportSnapshot,
        palette: AnnualShareCardPalette,
        progress: Float = 1f,
        showMonthLabels: Boolean = true,
    ) {
        val labelH = if (showMonthLabels) max(20f, bounds.height() * 0.14f) else 4f
        val topY = bounds.top + max(12f, bounds.height() * 0.08f)
        val bottomY = bounds.bottom - labelH
        val chartH = max(24f, bottomY - topY)
        val t = progress.coerceIn(0.05f, 1f)
        val axisFade = (t / 0.35f).coerceIn(0f, 1f)

        val rawMax = snapshot.monthlyStats.maxOfOrNull { it.totalCount } ?: 0
        val scale = AnnualArtSpecBuilder.buildNiceScale(rawMax)
        val yTickTextSize = max(10.5f, min(bounds.height() * 0.082f, 20f))
        val yTickPaint = paintText(
            withAlpha(palette.onSurfaceMutedArgb, (220 * axisFade).roundToInt()),
            yTickTextSize,
            bold = false,
        ).apply { textAlign = Paint.Align.RIGHT }

        val topLabel = AnnualArtSpecBuilder.formatCompactCount(scale.ceiling, unit = "条")
        val maxTickLabelW = scale.ticks.maxOfOrNull { tick ->
            val text = if (tick == scale.ceiling) topLabel else AnnualArtSpecBuilder.formatCompactCount(tick)
            yTickPaint.measureText(text)
        } ?: 24f
        val leftAxisW = if (bounds.width() >= 180f) max(30f, maxTickLabelW + 10f) else 0f
        val rightPad = max(6f, bounds.width() * 0.015f)
        val chartLeft = bounds.left + leftAxisW
        val chartRight = max(chartLeft + 60f, bounds.right - rightPad)
        val chartW = chartRight - chartLeft

        // 四季淡色背景区带（1-2冬 / 3-5春 / 6-8夏 / 9-11秋 / 12冬）
        val seasonBandColors = intArrayOf(
            withAlpha(palette.secondaryArgb, if (palette.isDark) 18 else 14),
            withAlpha(palette.successArgb, if (palette.isDark) 16 else 12),
            withAlpha(palette.warningArgb, if (palette.isDark) 16 else 12),
            withAlpha(palette.tertiaryArgb, if (palette.isDark) 16 else 12),
            withAlpha(palette.secondaryArgb, if (palette.isDark) 18 else 14),
        )
        val bandRanges = arrayOf(0f to 1.5f, 1.5f to 4.5f, 4.5f to 7.5f, 7.5f to 10.5f, 10.5f to 11f)
        val bandPaint = Paint(Paint.ANTI_ALIAS_FLAG)
        for (i in bandRanges.indices) {
            val (sIdx, eIdx) = bandRanges[i]
            bandPaint.color = seasonBandColors[i]
            val x1 = chartLeft + (sIdx / 11f) * chartW
            val x2 = chartLeft + (eIdx / 11f) * chartW
            canvas.drawRect(x1, topY, x2, bottomY, bandPaint)
        }

        // Y 轴参考刻度与极淡水平参考线（严格与曲线坐标系对齐）
        val baselinePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = withAlpha(palette.onBackgroundArgb, ((if (palette.isDark) 46 else 38) * axisFade).roundToInt())
            strokeWidth = max(1.4f, bounds.height() * 0.008f)
        }
        val gridPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = withAlpha(palette.onBackgroundArgb, ((if (palette.isDark) 32 else 26) * axisFade).roundToInt())
            strokeWidth = max(1f, bounds.height() * 0.006f)
            pathEffect = DashPathEffect(floatArrayOf(5f, 5f), 0f)
        }
        for (tick in scale.ticks) {
            val ratio = (tick.toFloat() / max(1, scale.ceiling)).coerceIn(0f, 1f)
            val y = bottomY - ratio * chartH
            if (tick == 0) {
                canvas.drawLine(chartLeft, y, chartRight, y, baselinePaint)
            } else {
                canvas.drawLine(chartLeft, y, chartRight, y, gridPaint)
            }
            if (leftAxisW > 0f) {
                val text = if (tick == scale.ceiling) topLabel else AnnualArtSpecBuilder.formatCompactCount(tick)
                val textY = when (tick) {
                    scale.ceiling -> y + yTickTextSize * 0.36f
                    0 -> y + yTickTextSize * 0.12f
                    else -> y + yTickTextSize * 0.34f
                }
                canvas.drawText(text, chartLeft - 7f, textY, yTickPaint)
            }
        }

        val wavePoints = AnnualArtSpecBuilder.buildMonthlyWave(snapshot)
        val xs = FloatArray(12)
        val ys = FloatArray(12)
        for (i in 0 until 12) {
            val pt = wavePoints[i]
            xs[i] = chartLeft + pt.nx * chartW
            ys[i] = topY + pt.ny * chartH
        }

        // 构造完整平滑三次贝塞尔波形与填充面积，按 progress 从 1 月向 12 月逐步描绘
        val linePath = Path()
        val fillPath = Path()
        linePath.moveTo(xs[0], ys[0])
        fillPath.moveTo(xs[0], bottomY)
        fillPath.lineTo(xs[0], ys[0])
        for (i in 0 until 11) {
            val midX = (xs[i] + xs[i + 1]) * 0.5f
            linePath.cubicTo(midX, ys[i], midX, ys[i + 1], xs[i + 1], ys[i + 1])
            fillPath.cubicTo(midX, ys[i], midX, ys[i + 1], xs[i + 1], ys[i + 1])
        }
        fillPath.lineTo(xs[11], bottomY)
        fillPath.close()

        val areaPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                0f,
                topY,
                0f,
                bottomY,
                withAlpha(palette.primaryArgb, if (palette.isDark) 118 else 86),
                withAlpha(palette.primaryArgb, 8),
                Shader.TileMode.CLAMP,
            )
        }
        val revealRight = chartLeft + chartW * t
        val clipSave = canvas.save()
        canvas.clipRect(chartLeft - 4f, topY - 12f, revealRight + 4f, bottomY + 2f)
        canvas.drawPath(fillPath, areaPaint)
        canvas.restoreToCount(clipSave)

        val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = max(3f, bounds.height() * 0.018f)
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
            color = palette.primaryArgb
        }
        if (t >= 0.999f) {
            canvas.drawPath(linePath, strokePaint)
        } else {
            val pm = PathMeasure(linePath, false)
            val seg = Path()
            pm.getSegment(0f, pm.length * t, seg, true)
            canvas.drawPath(seg, strokePaint)
        }

        // 数据节点与峰值光圈（节点随波形推进逐月点亮）
        val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG)
        val labelPaint = paintText(palette.onSurfaceMutedArgb, max(11f, labelH * 0.62f), bold = false).apply {
            textAlign = Paint.Align.CENTER
        }
        for (i in 0 until 12) {
            val pt = wavePoints[i]
            val nodeReveal = ((t - pt.nx * 0.88f) / 0.12f).coerceIn(0f, 1f)
            if (nodeReveal > 0.01f) {
                val dotR = (if (pt.isPeak) max(5.5f, bounds.height() * 0.032f) else max(3f, bounds.height() * 0.017f)) *
                    (0.4f + 0.6f * nodeReveal)
                if (pt.isPeak) {
                    dotPaint.color = withAlpha(palette.primaryArgb, (68 * nodeReveal).roundToInt())
                    canvas.drawCircle(xs[i], ys[i], dotR * 2.15f, dotPaint)
                }
                dotPaint.color = if (pt.count > 0) {
                    withAlpha(palette.primaryArgb, (255 * nodeReveal).roundToInt())
                } else {
                    withAlpha(palette.onBackgroundArgb, (48 * nodeReveal).roundToInt())
                }
                canvas.drawCircle(xs[i], ys[i], dotR, dotPaint)
            }

            if (showMonthLabels) {
                val showThisMonth = chartW >= 320f || pt.isPeak || pt.month == 1 || pt.month == 3 || pt.month == 6 || pt.month == 9 || pt.month == 12
                if (showThisMonth) {
                    labelPaint.color = if (pt.isPeak) palette.primaryArgb else palette.onSurfaceMutedArgb
                    labelPaint.typeface = Typeface.create(Typeface.DEFAULT, if (pt.isPeak) Typeface.BOLD else Typeface.NORMAL)
                    canvas.drawText("${pt.month}", xs[i], bounds.bottom - 2f, labelPaint)
                }
            }
        }
    }

    /** 7×24 星期×小时节奏热力矩阵 + 0~24时轴刻度 + 单时段上下限色阶标尺（对应 Page 4 下半区）。 */
    fun drawWeekHourMatrix(
        canvas: Canvas,
        bounds: RectF,
        snapshot: AnnualReportSnapshot,
        palette: AnnualShareCardPalette,
        progress: Float = 1f,
    ) {
        val matrix = snapshot.heatmap.weekHourMatrix
        val leftLabelW = max(24f, bounds.width() * 0.068f)
        val hourLabelH = max(18f, min(bounds.height() * 0.13f, 24f))
        val legendBandH = if (bounds.height() >= 115f) max(20f, min(bounds.height() * 0.14f, 26f)) else 0f
        val gridLeft = bounds.left + leftLabelW
        val gridW = max(60f, bounds.right - gridLeft)
        val gridH = max(36f, bounds.bottom - hourLabelH - legendBandH - bounds.top)

        val gapX = max(1.5f, gridW / 120f)
        val gapY = max(2f, gridH / 40f)
        val cellW = (gridW - gapX * 23) / 24f
        val cellH = (gridH - gapY * 6) / 7f
        val corner = min(cellW, cellH) * 0.28f

        val rawMax = matrix.maxOrNull() ?: 0
        val maxVal = max(1, rawMax)
        val cellPaint = Paint(Paint.ANTI_ALIAS_FLAG)
        val labelPaint = paintText(palette.onSurfaceMutedArgb, max(10.5f, min(cellH * 0.78f, 18f)), bold = false)
        val rect = RectF()
        val weekLabels = arrayOf("一", "二", "三", "四", "五", "六", "日")
        val maxVisibleCol = (24 * progress.coerceIn(0.08f, 1f)).roundToInt()

        for (day in 0 until 7) {
            val top = bounds.top + day * (cellH + gapY)
            canvas.drawText(
                weekLabels[day],
                bounds.left + 2f,
                top + cellH * 0.78f,
                labelPaint,
            )
            for (hour in 0 until 24) {
                if (hour >= maxVisibleCol) break
                val left = gridLeft + hour * (cellW + gapX)
                rect.set(left, top, left + cellW, top + cellH)
                val v = matrix.getOrElse(day * 24 + hour) { 0 }
                cellPaint.color = heatLevelColor(v, maxVal, palette)
                canvas.drawRoundRect(rect, corner, corner, cellPaint)
            }
        }

        // 横轴精确时间边界刻度：0时 / 6时 / 12时 / 18时 / 24时
        val hourBaseline = bounds.top + gridH + hourLabelH * 0.78f
        val tickTextSize = max(10.5f, min(hourLabelH * 0.64f, 16f))
        val hourPaint = paintText(palette.onSurfaceMutedArgb, tickTextSize, bold = false)
        val boundaries = arrayOf(
            Triple(0, gridLeft, Paint.Align.LEFT),
            Triple(6, gridLeft + 6f * (cellW + gapX), Paint.Align.CENTER),
            Triple(12, gridLeft + 12f * (cellW + gapX), Paint.Align.CENTER),
            Triple(18, gridLeft + 18f * (cellW + gapX), Paint.Align.CENTER),
            Triple(24, gridLeft + gridW, Paint.Align.RIGHT),
        )
        for ((h, x, align) in boundaries) {
            hourPaint.textAlign = align
            canvas.drawText("${h}时", x, hourBaseline, hourPaint)
        }

        // 底部单时段热度上下限标尺（0 □□□□□ 最高单时段 N 条）
        if (legendBandH > 0f) {
            val legendAlpha = ((progress - 0.12f) / 0.35f).coerceIn(0f, 1f)
            val legSize = max(8f, min(cellH * 0.72f, 12.5f))
            val legGap = max(3f, legSize * 0.35f)
            val legTextSize = max(11f, min(legendBandH * 0.56f, 15f))
            val legPaint = paintText(
                withAlpha(palette.onSurfaceMutedArgb, (255 * legendAlpha).roundToInt()),
                legTextSize,
                bold = false,
            )
            val prefixText = "单时段"
            val minText = "0"
            val maxText = "${AnnualArtSpecBuilder.formatCompactCount(rawMax)} 条"
            val levels = intArrayOf(0, 1, 2, 3, 4)
            val minW = legPaint.measureText(minText)
            val maxW = legPaint.measureText(maxText)
            val prefixW = legPaint.measureText(prefixText)
            val totalSwatchesW = levels.size * legSize + (levels.size - 1) * legGap
            val ly = bounds.bottom - 2f
            var lx = gridLeft + gridW - maxW - legGap - totalSwatchesW - legGap - minW
            if (lx - prefixW - legGap * 2f >= gridLeft) {
                canvas.drawText(prefixText, gridLeft, ly, legPaint)
            }
            canvas.drawText(minText, lx, ly, legPaint)
            lx += minW + legGap
            val swTop = ly - legSize * 0.84f
            for (lv in levels) {
                val baseCol = heatLevelColor(lv, 4, palette)
                cellPaint.color = withAlpha(baseCol, (Color.alpha(baseCol) * legendAlpha).roundToInt())
                canvas.drawRoundRect(RectF(lx, swTop, lx + legSize, swTop + legSize), legSize * 0.25f, legSize * 0.25f, cellPaint)
                lx += legSize + legGap
            }
            canvas.drawText(maxText, lx, ly, legPaint)
        }
    }

    /** 审核成果半圆仪表盘弧环（严格覆盖 4+1 全部状态，含 unknownStatusCount）。 */
    fun drawAuditGauge(
        canvas: Canvas,
        bounds: RectF,
        snapshot: AnnualReportSnapshot,
        palette: AnnualShareCardPalette,
        progress: Float = 1f,
    ) {
        val audit = snapshot.audit
        val strokeW = max(16f, min(bounds.width(), bounds.height()) * 0.105f)
        // 220° 弧线（160°..380°）底部延伸至 cy + radius*sin(20°) + strokeW/2，
        // 副标题基线位于 cy + radius*0.35f + descent，因此垂直总跨度约 1.50*radius + 1.35*strokeW
        val maxRadiusByW = bounds.width() * 0.42f - strokeW * 0.5f
        val maxRadiusByH = (bounds.height() - strokeW * 1.45f) / 1.50f
        val radius = max(36f, min(maxRadiusByW, maxRadiusByH))
        val cx = bounds.centerX()
        val cy = bounds.top + strokeW * 0.65f + radius
        val oval = RectF(cx - radius, cy - radius, cx + radius, cy + radius)

        val startAngle = 160f
        val totalSweep = 220f
        val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = strokeW
            strokeCap = Paint.Cap.ROUND
            color = withAlpha(palette.onBackgroundArgb, if (palette.isDark) 26 else 20)
        }
        canvas.drawArc(oval, startAngle, totalSweep, false, trackPaint)

        val total = max(1, audit.totalSubmitted)
        val rawSegments = listOf(
            audit.approvedCount to palette.successArgb,
            audit.partialCount to palette.warningArgb,
            audit.rejectedCount to palette.dangerArgb,
            audit.pendingCount to withAlpha(palette.onSurfaceMutedArgb, 170),
            audit.unknownStatusCount to withAlpha(palette.tertiaryArgb, 210),
        ).filter { it.first > 0 }

        val t = progress.coerceIn(0f, 1f)
        val segPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = strokeW
            strokeCap = Paint.Cap.BUTT
        }
        val gapDeg = if (rawSegments.size > 1) 2.2f else 0f
        val usableSweep = max(10f, totalSweep - gapDeg * (rawSegments.size - 1))
        var cursor = startAngle
        for ((cnt, col) in rawSegments) {
            val sweep = max(4f, usableSweep * (cnt.toFloat() / total)) * t
            segPaint.color = col
            canvas.drawArc(oval, cursor, sweep, false, segPaint)
            cursor += sweep + gapDeg
        }

        // 中央核心读数（统一 1 位小数精度）
        val rateText = AnnualReportAggregator.formatRatePercent(audit.effectiveApprovalRate)
        val mainPaint = paintText(palette.onBackgroundArgb, radius * 0.42f, bold = true).apply {
            textAlign = Paint.Align.CENTER
        }
        val subPaint = paintText(palette.onSurfaceMutedArgb, radius * 0.16f, bold = false).apply {
            textAlign = Paint.Align.CENTER
        }
        canvas.drawText(rateText, cx, cy + radius * 0.08f, mainPaint)
        canvas.drawText("已审综合采纳率", cx, cy + radius * 0.34f, subPaint)
    }

    /** 积分流动横向 Sankey 丝带图（左：来源 → 中：获得枢纽 → 右：去向与净留存）。 */
    fun drawPointsSankey(
        canvas: Canvas,
        bounds: RectF,
        snapshot: AnnualReportSnapshot,
        palette: AnnualShareCardPalette,
        progress: Float = 1f,
    ) {
        val pts = snapshot.points
        val bd = pts.breakdown
        val t = progress.coerceIn(0.05f, 1f)
        val w = bounds.width()
        val h = bounds.height()
        val nodeW = max(10f, w * 0.032f)
        val leftX = bounds.left + w * 0.02f
        val midX = bounds.centerX() - nodeW * 0.5f
        val rightX = bounds.right - w * 0.02f - nodeW
        val headerH = if (h >= 120f) max(20f, min(h * 0.12f, 26f)) else 0f
        val topPad = bounds.top + headerH + 6f
        val usableH = max(56f, h - headerH - 12f)

        val incomeItems = listOf(
            Triple("共建奖励", bd.contributionEarned, palette.primaryArgb),
            Triple("每日签到", bd.signInEarned, palette.successArgb),
            Triple("活动发放", bd.activityEarned, palette.secondaryArgb),
            Triple("其他获得", bd.otherEarned, palette.tertiaryArgb),
        ).filter { it.second > 0 }

        val retained = max(0, pts.netPoints)
        val outItems = listOf(
            Triple("抽奖/扣减", bd.lotteryAndDeductSpent, palette.dangerArgb),
            Triple("商品兑换", bd.exchangeSpent, palette.warningArgb),
            Triple("其他消耗", bd.otherSpent, withAlpha(palette.onSurfaceMutedArgb, 180)),
            Triple("年度净留存", retained, palette.successArgb),
        ).filter { it.second > 0 }

        val rawInTotal = incomeItems.sumOf { it.second }
        val rawOutTotal = outItems.sumOf { it.second }
        val totalIn = max(1, rawInTotal)
        val totalOut = max(1, rawOutTotal)
        val nodePaint = Paint(Paint.ANTI_ALIAS_FLAG)
        val ribbonPaint = Paint(Paint.ANTI_ALIAS_FLAG)
        val labelPaint = paintText(palette.onBackgroundArgb, max(11f, min(usableH * 0.078f, 23f)), bold = true)
        val valPaint = paintText(palette.onSurfaceMutedArgb, max(10f, min(usableH * 0.066f, 19f)), bold = false)

        // 顶部总量锚点标尺（来源合计 / 中枢总流转 / 去向与留存合计）
        if (headerH > 0f) {
            val hdrAlpha = (t / 0.35f).coerceIn(0f, 1f)
            val hdrPaint = paintText(
                withAlpha(palette.onSurfaceMutedArgb, (230 * hdrAlpha).roundToInt()),
                max(10.5f, min(headerH * 0.56f, 16f)),
                bold = false,
            )
            val hdrY = bounds.top + headerH * 0.72f
            hdrPaint.textAlign = Paint.Align.LEFT
            canvas.drawText("来源 +${AnnualArtSpecBuilder.formatCompactCount(rawInTotal)}", leftX, hdrY, hdrPaint)
            hdrPaint.textAlign = Paint.Align.CENTER
            hdrPaint.color = withAlpha(palette.primaryArgb, (240 * hdrAlpha).roundToInt())
            canvas.drawText("总流转 ${AnnualArtSpecBuilder.formatCompactCount(max(rawInTotal, rawOutTotal))} 分", bounds.centerX(), hdrY, hdrPaint)
            hdrPaint.color = withAlpha(palette.onSurfaceMutedArgb, (230 * hdrAlpha).roundToInt())
            hdrPaint.textAlign = Paint.Align.RIGHT
            canvas.drawText("去向与留存 ${AnnualArtSpecBuilder.formatCompactCount(rawOutTotal)}", rightX + nodeW, hdrY, hdrPaint)
        }

        // 两段接力流向：左→中(获得) 先推进，中→右(去向/留存) 紧随展开；终态 progress=1 时双段均 100% 落稳
        val inT = if (t >= 0.999f) 1f else (t / 0.58f).coerceIn(0.05f, 1f)
        val outT = if (t >= 0.999f) 1f else ((t - 0.34f) / 0.66f).coerceIn(0f, 1f)

        // 中枢柱
        val hubTop = topPad + usableH * 0.06f
        val hubH = usableH * 0.88f
        nodePaint.color = palette.primaryArgb
        canvas.drawRoundRect(RectF(midX, hubTop, midX + nodeW, hubTop + hubH), nodeW * 0.4f, nodeW * 0.4f, nodePaint)

        // 为极小占比项分配可安全容纳文字的最小高度，防止文字与下方柱体碰撞重叠
        fun computeBalancedHeights(values: List<Int>, total: Int, gap: Float): FloatArray {
            val count = values.size
            if (count == 0) return FloatArray(0)
            val avail = max(24f, usableH - gap * max(0, count - 1))
            val minSeg = min(max(18f, labelPaint.textSize * 1.42f), avail / count)
            val raw = FloatArray(count) { i -> max(minSeg, avail * (values[i].toFloat() / total)) }
            val sum = raw.sum()
            if (sum > avail + 0.5f) {
                val excess = sum - avail
                val reducible = raw.sumOf { (it - minSeg).coerceAtLeast(0f).toDouble() }.toFloat()
                if (reducible > 0.5f) {
                    for (i in 0 until count) {
                        val room = (raw[i] - minSeg).coerceAtLeast(0f)
                        raw[i] -= excess * (room / reducible)
                    }
                } else {
                    val scale = avail / sum
                    for (i in 0 until count) raw[i] *= scale
                }
            }
            return raw
        }

        // 左侧流入丝带
        val inGap = 8f
        val inHeights = computeBalancedHeights(incomeItems.map { it.second }, totalIn, inGap)
        var curLeftY = topPad
        var curHubInY = hubTop
        val twoLineThreshold = labelPaint.textSize + valPaint.textSize + 8f
        incomeItems.forEachIndexed { idx, (name, value, color) ->
            val segH = inHeights[idx]
            val hubSegH = hubH * (value.toFloat() / totalIn)
            nodePaint.color = color
            canvas.drawRoundRect(RectF(leftX, curLeftY, leftX + nodeW, curLeftY + segH), nodeW * 0.4f, nodeW * 0.4f, nodePaint)

            drawSankeyRibbon(
                canvas = canvas,
                x1 = leftX + nodeW,
                y1Top = curLeftY,
                y1Bottom = curLeftY + segH,
                x2 = leftX + nodeW + (midX - leftX - nodeW) * inT,
                y2Top = curHubInY,
                y2Bottom = curHubInY + hubSegH,
                color = color,
                paint = ribbonPaint,
                isDark = palette.isDark,
            )

            labelPaint.textAlign = Paint.Align.LEFT
            valPaint.textAlign = Paint.Align.LEFT
            val tx = leftX + nodeW + 10f
            val ty = curLeftY + segH * 0.5f
            if (segH < twoLineThreshold) {
                // 极窄色段采用单行紧凑排版，绝不向下溢出压挡下方色柱
                val baseline = ty + labelPaint.textSize * 0.34f
                canvas.drawText("$name +$value", tx, baseline, labelPaint)
            } else {
                canvas.drawText(name, tx, ty - 2f, labelPaint)
                canvas.drawText("+$value", tx, ty + valPaint.textSize * 1.05f, valPaint)
            }

            curLeftY += segH + inGap
            curHubInY += hubSegH
        }

        // 右侧流出丝带
        val outGap = 8f
        val outHeights = computeBalancedHeights(outItems.map { it.second }, totalOut, outGap)
        var curRightY = topPad
        var curHubOutY = hubTop
        outItems.forEachIndexed { idx, (name, value, color) ->
            val segH = outHeights[idx]
            val hubSegH = hubH * (value.toFloat() / totalOut)
            nodePaint.color = color
            canvas.drawRoundRect(RectF(rightX, curRightY, rightX + nodeW, curRightY + segH), nodeW * 0.4f, nodeW * 0.4f, nodePaint)

            if (outT > 0.01f) {
                drawSankeyRibbon(
                    canvas = canvas,
                    x1 = midX + nodeW,
                    y1Top = curHubOutY,
                    y1Bottom = curHubOutY + hubSegH,
                    x2 = midX + nodeW + (rightX - midX - nodeW) * outT,
                    y2Top = curRightY,
                    y2Bottom = curRightY + segH,
                    color = color,
                    paint = ribbonPaint,
                    isDark = palette.isDark,
                )
            }

            labelPaint.textAlign = Paint.Align.RIGHT
            valPaint.textAlign = Paint.Align.RIGHT
            val tx = rightX - 10f
            val ty = curRightY + segH * 0.5f
            val sign = if (name == "年度净留存") "+" else "-"
            if (segH < twoLineThreshold) {
                val baseline = ty + labelPaint.textSize * 0.34f
                canvas.drawText("$name $sign$value", tx, baseline, labelPaint)
            } else {
                canvas.drawText(name, tx, ty - 2f, labelPaint)
                canvas.drawText("$sign$value", tx, ty + valPaint.textSize * 1.05f, valPaint)
            }

            curRightY += segH + outGap
            curHubOutY += hubSegH
        }
    }

    private fun drawSankeyRibbon(
        canvas: Canvas,
        x1: Float,
        y1Top: Float,
        y1Bottom: Float,
        x2: Float,
        y2Top: Float,
        y2Bottom: Float,
        color: Int,
        paint: Paint,
        isDark: Boolean,
    ) {
        val midX = (x1 + x2) * 0.5f
        val path = Path().apply {
            moveTo(x1, y1Top)
            cubicTo(midX, y1Top, midX, y2Top, x2, y2Top)
            lineTo(x2, y2Bottom)
            cubicTo(midX, y2Bottom, midX, y1Bottom, x1, y1Bottom)
            close()
        }
        paint.shader = LinearGradient(
            x1,
            0f,
            x2,
            0f,
            withAlpha(color, if (isDark) 115 else 92),
            withAlpha(color, if (isDark) 62 else 48),
            Shader.TileMode.CLAMP,
        )
        canvas.drawPath(path, paint)
        paint.shader = null
    }

    /**
     * 12 个月积分获得（向上主色柱）与消耗（向下警示色柱）对比图。
     * 严格基于真实带时间戳的月度流水数组，无消耗月份不占位挤压获得区。
     */
    fun drawPointsMonthlyBars(
        canvas: Canvas,
        bounds: RectF,
        snapshot: AnnualReportSnapshot,
        palette: AnnualShareCardPalette,
        progress: Float = 1f,
    ) {
        val pts = snapshot.points
        val earned = if (pts.monthlyEarned.size == 12) pts.monthlyEarned else List(12) { 0 }
        val spent = if (pts.monthlySpent.size == 12) pts.monthlySpent else List(12) { 0 }
        val t = progress.coerceIn(0.05f, 1f)
        val axisFade = (t / 0.35f).coerceIn(0f, 1f)

        val rawMaxEarned = earned.maxOrNull() ?: 0
        val rawMaxSpent = spent.maxOrNull() ?: 0
        val hasSpent = rawMaxSpent > 0
        val earnedScale = AnnualArtSpecBuilder.buildNiceScale(rawMaxEarned)
        val spentScale = if (hasSpent) AnnualArtSpecBuilder.buildNiceScale(rawMaxSpent, desiredIntervals = 1) else null

        val yTickTextSize = max(10f, min(bounds.height() * 0.088f, 18f))
        val yTickPaint = paintText(
            withAlpha(palette.onSurfaceMutedArgb, (220 * axisFade).roundToInt()),
            yTickTextSize,
            bold = false,
        ).apply { textAlign = Paint.Align.RIGHT }
        val topEarnedLabel = "+${AnnualArtSpecBuilder.formatCompactCount(earnedScale.ceiling)}"
        val bottomSpentLabel = spentScale?.let { "-${AnnualArtSpecBuilder.formatCompactCount(it.ceiling)}" }
        val widestY = max(
            yTickPaint.measureText(topEarnedLabel),
            bottomSpentLabel?.let { yTickPaint.measureText(it) } ?: 0f,
        )
        val leftAxisW = if (bounds.width() >= 180f) max(30f, widestY + 10f) else 0f

        val padRight = bounds.width() * 0.02f
        val left = bounds.left + leftAxisW
        val right = max(left + 60f, bounds.right - padRight)
        val labelH = max(18f, bounds.height() * 0.16f)
        val top = bounds.top + max(10f, yTickTextSize * 0.6f)
        val chartBottom = bounds.bottom - labelH
        val chartH = max(36f, chartBottom - top)

        // 有消耗时按 70% 获得 / 30% 消耗分配中线，无消耗时全高度展示获得
        val baselineY = if (hasSpent) top + chartH * 0.70f else chartBottom - 4f
        val upMaxH = max(18f, baselineY - top)
        val downMaxH = if (hasSpent) max(14f, chartBottom - baselineY - 2f) else 0f

        val axisPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = withAlpha(palette.onSurfaceMutedArgb, ((if (palette.isDark) 78 else 62) * axisFade).roundToInt())
            strokeWidth = max(1.2f, bounds.height() * 0.01f)
        }
        val refGridPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = withAlpha(palette.onBackgroundArgb, ((if (palette.isDark) 30 else 24) * axisFade).roundToInt())
            strokeWidth = max(1f, bounds.height() * 0.007f)
            pathEffect = DashPathEffect(floatArrayOf(5f, 5f), 0f)
        }
        // 0 基线 + 上限虚线参考标尺（有消耗时补齐下限虚线）
        canvas.drawLine(left, baselineY, right, baselineY, axisPaint)
        canvas.drawLine(left, top, right, top, refGridPaint)
        if (hasSpent) {
            canvas.drawLine(left, baselineY + downMaxH, right, baselineY + downMaxH, refGridPaint)
        }
        if (leftAxisW > 0f) {
            canvas.drawText(topEarnedLabel, left - 6f, top + yTickTextSize * 0.34f, yTickPaint)
            canvas.drawText("0", left - 6f, baselineY + yTickTextSize * 0.34f, yTickPaint)
            if (bottomSpentLabel != null) {
                yTickPaint.color = withAlpha(palette.dangerArgb, (200 * axisFade).roundToInt())
                canvas.drawText(bottomSpentLabel, left - 6f, baselineY + downMaxH + yTickTextSize * 0.22f, yTickPaint)
            }
        }

        val colW = (right - left) / 12f
        val barW = max(5f, colW * 0.46f)
        val barPaint = Paint(Paint.ANTI_ALIAS_FLAG)
        val labelPaint = paintText(palette.onSurfaceMutedArgb, max(10f, min(colW * 0.42f, 20f)), bold = false).apply {
            textAlign = Paint.Align.CENTER
        }
        val peakLabelPaint = paintText(palette.primaryArgb, labelPaint.textSize, bold = true).apply {
            textAlign = Paint.Align.CENTER
        }

        for (i in 0 until 12) {
            val month = i + 1
            val cx = left + colW * (i + 0.5f)
            val isPeak = month == pts.peakMonth && earned[i] > 0
            // 左到右波浪展开，终态 progress=1 全部落稳
            val colT = if (t >= 0.999f) 1f else ((t * 1.45f) - (i / 12f) * 0.45f).coerceIn(0f, 1f)

            val eVal = earned[i]
            if (eVal > 0 && colT > 0.01f) {
                val bh = max(3f, upMaxH * (eVal.toFloat() / max(1, earnedScale.ceiling)) * colT)
                barPaint.color = if (isPeak) palette.primaryArgb else withAlpha(palette.primaryArgb, if (palette.isDark) 155 else 135)
                val r = RectF(cx - barW * 0.5f, baselineY - bh, cx + barW * 0.5f, baselineY)
                canvas.drawRoundRect(r, barW * 0.35f, barW * 0.35f, barPaint)
            }

            val sVal = spent[i]
            if (hasSpent && sVal > 0 && colT > 0.01f) {
                val spentCeil = max(1, spentScale?.ceiling ?: rawMaxSpent)
                val sh = max(3f, downMaxH * (sVal.toFloat() / spentCeil) * colT)
                barPaint.color = withAlpha(palette.dangerArgb, if (palette.isDark) 185 else 160)
                val r = RectF(cx - barW * 0.5f, baselineY + 1.5f, cx + barW * 0.5f, baselineY + 1.5f + sh)
                canvas.drawRoundRect(r, barW * 0.35f, barW * 0.35f, barPaint)
            }

            canvas.drawText(
                "$month",
                cx,
                bounds.bottom - labelH * 0.22f,
                if (isPeak) peakLabelPaint else labelPaint,
            )
        }
    }

    // ------------------------------------------------------------------
    // 2. 同源分享卡片渲染（供屏幕实时预览与离线 PNG 导出 100% 共用）
    // ------------------------------------------------------------------

    /**
     * 按共享动态布局引擎 [AnnualShareCardLayoutEngine] 渲染完整分享卡，
     * 屏幕预览与离线 PNG 100% 同源，彻底消除固定 Y 坐标导致的底部空白，支持用户自由组合积木与多卡分页。
     */
    /** 收集分享卡展示所需的封面与艺人头像 URL（预览与离线 PNG 共用，严格去重并限制上限）。 */
    fun collectShareMediaUrls(
        snapshot: AnnualReportSnapshot,
        options: AnnualShareOptions? = null,
        limit: Int = 24,
    ): List<String> {
        val out = LinkedHashSet<String>()
        for (a in snapshot.works.topArtists.take(3)) {
            if (a.avatarUrl.isNotBlank()) out.add(a.avatarUrl)
        }
        for (wk in snapshot.works.topWorks.take(4)) {
            if (wk.coverUrl.isNotBlank()) out.add(wk.coverUrl)
        }
        val excluded = options?.workWallConfig?.excludedKeys ?: emptySet()
        for (wk in snapshot.works.worksWall) {
            if (wk.key !in excluded && wk.coverUrl.isNotBlank()) {
                out.add(wk.coverUrl)
            }
        }
        if (snapshot.works.primaryCoverUrl.isNotBlank()) {
            out.add(snapshot.works.primaryCoverUrl)
        }
        return out.take(limit)
    }

    fun drawShareCard(
        canvas: Canvas,
        targetWidth: Float,
        targetHeight: Float,
        snapshot: AnnualReportSnapshot,
        basePalette: AnnualShareCardPalette,
        options: AnnualShareOptions,
        imageMap: Map<String, Bitmap> = emptyMap(),
        precomputedLayout: AnnualShareCardLayoutEngine.MultiCardLayoutSpec? = null,
        hiddenBlockId: AnnualShareBlockId? = null,
        animatedRects: Map<AnnualShareBlockId, AnnualShareCardLayoutEngine.LayoutRect>? = null,
        pageOverride: AnnualShareCardLayoutEngine.CardPageLayout? = null,
    ) {
        val palette = AnnualShareCardPalette.resolve(options.theme, basePalette)
        val layoutSpec = precomputedLayout ?: AnnualShareCardLayoutEngine.layout(snapshot, options)
        val page = pageOverride ?: layoutSpec.pageAt(options.pageIndex)
        val designW = page.designWidth
        val designH = page.designHeight
        val scaleX = targetWidth / designW
        val scaleY = targetHeight / designH
        val save = canvas.save()
        canvas.scale(scaleX, scaleY)
        try {
            drawShareBackdrop(canvas, designW, designH, snapshot, palette)
            if (page.isCenteredSparse) {
                drawSparseDecorativeAura(canvas, page, snapshot, palette)
            }
            drawDynamicHeader(canvas, page, snapshot, palette, options.format)
            for (placement in page.blocks) {
                if (hiddenBlockId != null && placement.blockId == hiddenBlockId) continue
                val effectivePlacement = animatedRects?.get(placement.blockId)?.let { animRect ->
                    placement.copy(rect = animRect)
                } ?: placement
                drawShareBlock(
                    canvas = canvas,
                    placement = effectivePlacement,
                    snapshot = snapshot,
                    palette = palette,
                    format = options.format,
                    imageMap = imageMap,
                    options = options,
                    resolvedBlocks = layoutSpec.resolvedBlocks,
                )
            }
            drawFooter(canvas, designW, designH, page.margin, snapshot, palette, options, page.pageIndex, page.pageCount)
            if (options.debugBounds && BuildConfig.DEBUG) {
                drawDebugLayoutBounds(canvas, page)
            }
        } finally {
            canvas.restoreToCount(save)
        }
    }

    /**
     * Round 6：为拖拽态浮层生成单个模块的 100% 不透明真实响应式快照位图：
     * - 支持按候选目标宽高（`overrideDesignWidth / overrideDesignHeight`）实时重排内部文字、封面与图表；
     * - 底层预涂不透明卡片色，彻底杜绝半透明内容与下方海报文字混叠不清。
     */
    fun renderSingleBlockPreviewBitmap(
        placement: AnnualShareCardLayoutEngine.BlockPlacement,
        snapshot: AnnualReportSnapshot,
        basePalette: AnnualShareCardPalette,
        options: AnnualShareOptions,
        imageMap: Map<String, Bitmap>,
        resolvedBlocks: List<AnnualShareBlockId>,
        targetWidthPx: Int,
        targetHeightPx: Int,
        overrideDesignWidth: Float? = null,
        overrideDesignHeight: Float? = null,
    ): Bitmap? {
        val outW = targetWidthPx.coerceIn(64, 1280)
        val outH = targetHeightPx.coerceIn(48, 1600)
        val designW = (overrideDesignWidth ?: placement.rect.width).coerceAtLeast(1f)
        val designH = (overrideDesignHeight ?: placement.rect.height).coerceAtLeast(1f)
        return runCatching {
            val bmp = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bmp)
            val palette = AnnualShareCardPalette.resolve(options.theme, basePalette)
            canvas.scale(outW / designW, outH / designH)
            // 先铺设 100% 不透明的抬升卡片底板，杜绝底层海报文字穿透
            val radius = if (options.format == AnnualShareCardFormat.SQUARE_1_1) 34f else 38f
            val opaqueBase = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = blendArgb(palette.backgroundArgb, palette.surfaceArgb, if (palette.isDark) 0.88f else 0.94f)
            }
            canvas.drawRoundRect(RectF(0f, 0f, designW, designH), radius, radius, opaqueBase)
            val localPlacement = placement.copy(
                rect = AnnualShareCardLayoutEngine.LayoutRect(0f, 0f, designW, designH),
            )
            drawShareBlock(
                canvas = canvas,
                placement = localPlacement,
                snapshot = snapshot,
                palette = palette,
                format = options.format,
                imageMap = imageMap,
                options = options,
                resolvedBlocks = resolvedBlocks,
            )
            bmp
        }.getOrNull()
    }

    private fun drawShareBackdrop(
        canvas: Canvas,
        w: Float,
        h: Float,
        snapshot: AnnualReportSnapshot,
        palette: AnnualShareCardPalette,
    ) {
        val baseTop = palette.backgroundArgb
        val baseBottom = blendArgb(palette.backgroundArgb, palette.surfaceElevatedArgb, 0.58f)
        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(0f, 0f, w, h, baseTop, baseBottom, Shader.TileMode.CLAMP)
        }
        canvas.drawRect(0f, 0f, w, h, bgPaint)

        // 右上柔和主色星云光晕
        val glow1 = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = RadialGradient(
                w * 0.84f,
                h * 0.14f,
                w * 0.72f,
                withAlpha(palette.primaryArgb, if (palette.isDark) 86 else 48),
                Color.TRANSPARENT,
                Shader.TileMode.CLAMP,
            )
        }
        canvas.drawCircle(w * 0.84f, h * 0.14f, w * 0.72f, glow1)

        // 左下辅助光晕
        val glow2 = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = RadialGradient(
                w * 0.15f,
                h * 0.86f,
                w * 0.68f,
                withAlpha(palette.tertiaryArgb, if (palette.isDark) 64 else 38),
                Color.TRANSPARENT,
                Shader.TileMode.CLAMP,
            )
        }
        canvas.drawCircle(w * 0.15f, h * 0.86f, w * 0.68f, glow2)

        // 纸感主题叠加微细网格点阵
        if (!palette.isDark) {
            val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = withAlpha(palette.onBackgroundArgb, 14)
            }
            var gx = 36f
            while (gx < w) {
                var gy = 36f
                while (gy < h) {
                    canvas.drawCircle(gx, gy, 1.8f, dotPaint)
                    gy += 48f
                }
                gx += 48f
            }
        }

        // 动态年份大水印（修复 Phase 1 硬编码 "2026" 缺陷）
        val watermarkPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = withAlpha(palette.onBackgroundArgb, if (palette.isDark) 15 else 12)
            textSize = w * 0.35f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textAlign = Paint.Align.RIGHT
        }
        canvas.drawText(snapshot.year.toString(), w - 36f, h * 0.24f, watermarkPaint)
    }

    private fun drawSparseDecorativeAura(
        canvas: Canvas,
        page: AnnualShareCardLayoutEngine.CardPageLayout,
        snapshot: AnnualReportSnapshot,
        palette: AnnualShareCardPalette,
    ) {
        val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 2f
            color = withAlpha(palette.primaryArgb, if (palette.isDark) 32 else 22)
        }
        val cx = page.designWidth * 0.5f
        val cy = (page.usableTop + page.usableBottom) * 0.5f
        val baseR = min(page.designWidth, page.usableBottom - page.usableTop) * 0.36f
        canvas.drawCircle(cx, cy, baseR, ringPaint)
        canvas.drawCircle(cx, cy, baseR * 1.18f, ringPaint)
        val stars = AnnualArtSpecBuilder.buildCoverStars(snapshot).take(24)
        val dot = Paint(Paint.ANTI_ALIAS_FLAG)
        for (s in stars) {
            dot.color = withAlpha(palette.primaryArgb, (s.alpha * 110).roundToInt())
            canvas.drawCircle(
                page.margin + s.nx * (page.designWidth - page.margin * 2f),
                page.usableTop + s.ny * (page.usableBottom - page.usableTop),
                3.5f + s.radiusNorm * 4f,
                dot,
            )
        }
    }

    private fun drawDynamicHeader(
        canvas: Canvas,
        page: AnnualShareCardLayoutEngine.CardPageLayout,
        snapshot: AnnualReportSnapshot,
        palette: AnnualShareCardPalette,
        format: AnnualShareCardFormat,
    ) {
        val x = page.headerRect.left
        val contentW = page.headerRect.width
        var y = page.headerRect.top

        y = drawHeaderTag(canvas, x, y, snapshot, palette, page.pageIndex, page.pageCount)

        if (page.pageIndex > 0) {
            y += 20f
            val contTitle = paintText(palette.onBackgroundArgb, 40f, bold = true)
            drawWrappedText(
                canvas,
                "${snapshot.year} 年度共建记忆 · 续页 ${page.pageIndex + 1}/${page.pageCount}",
                x,
                y,
                contentW,
                contTitle,
                48f,
                maxLines = 1,
            )
            return
        }

        val titleSize = when (format) {
            AnnualShareCardFormat.SQUARE_1_1 -> 44f
            AnnualShareCardFormat.HEATMAP_4_5 -> 48f
            else -> 54f
        }
        y += if (format == AnnualShareCardFormat.SQUARE_1_1) 24f else 34f
        val titlePaint = paintText(palette.onBackgroundArgb, titleSize, bold = true)
        y = drawWrappedText(
            canvas,
            AnnualShareCardLayoutEngine.headlineForFormat(snapshot, format),
            x,
            y,
            contentW,
            titlePaint,
            titleSize * 1.22f,
            maxLines = 2,
        )

        if (format != AnnualShareCardFormat.SQUARE_1_1) {
            y += 12f
            val subPaint = paintText(palette.onSurfaceMutedArgb, 26f, bold = false)
            drawWrappedText(
                canvas,
                AnnualShareCardLayoutEngine.subtitleForFormat(snapshot, format),
                x,
                y,
                contentW,
                subPaint,
                36f,
                maxLines = 2,
            )
        }
    }

    private fun drawShareBlock(
        canvas: Canvas,
        placement: AnnualShareCardLayoutEngine.BlockPlacement,
        snapshot: AnnualReportSnapshot,
        palette: AnnualShareCardPalette,
        format: AnnualShareCardFormat,
        imageMap: Map<String, Bitmap> = emptyMap(),
        options: AnnualShareOptions = AnnualShareOptions(format = format),
        resolvedBlocks: List<AnnualShareBlockId> = emptyList(),
    ) {
        val rect = RectF(placement.rect.left, placement.rect.top, placement.rect.right, placement.rect.bottom)
        val radius = if (format == AnnualShareCardFormat.SQUARE_1_1) 34f else 38f
        drawGlassCard(canvas, rect, radius, palette)
        val blockClipSave = canvas.save()
        canvas.clipPath(Path().apply { addRoundRect(rect, radius, radius, Path.Direction.CW) })
        try {
            drawShareBlockContent(canvas, placement, rect, snapshot, palette, format, imageMap, options, resolvedBlocks)
        } finally {
            canvas.restoreToCount(blockClipSave)
        }
    }

    private fun drawShareBlockContent(
        canvas: Canvas,
        placement: AnnualShareCardLayoutEngine.BlockPlacement,
        rect: RectF,
        snapshot: AnnualReportSnapshot,
        palette: AnnualShareCardPalette,
        format: AnnualShareCardFormat,
        imageMap: Map<String, Bitmap>,
        options: AnnualShareOptions,
        resolvedBlocks: List<AnnualShareBlockId>,
    ) {
        val isCompactW = rect.width() < 600f
        val padX = if (isCompactW) 24f else 36f
        val innerL = rect.left + padX
        val innerR = rect.right - padX
        val innerW = max(120f, innerR - innerL)
        val secTitle = paintText(palette.onBackgroundArgb, if (isCompactW) 24f else 29f, bold = true)

        val radius = if (format == AnnualShareCardFormat.SQUARE_1_1) 34f else 38f
        val clipSave = canvas.save()
        val clipPath = Path().apply { addRoundRect(rect, radius, radius, Path.Direction.CW) }
        canvas.clipPath(clipPath)
        try {
        when (placement.blockId) {
            AnnualShareBlockId.HERO_SUMMARY -> {
                val isShort = rect.height() < 260f
                val isVeryNarrow = innerW < 420f
                val titleSize = if (isShort || isVeryNarrow) 19.5f else 25f
                val titleY = rect.top + if (isShort) 32f else 52f
                canvas.drawText(
                    ellipsize("${snapshot.year} 年度共建总数", paintText(palette.onSurfaceMutedArgb, titleSize, false), innerW),
                    innerL,
                    titleY,
                    paintText(palette.onSurfaceMutedArgb, titleSize, false),
                )

                // 先锁定底部指标行占高，再把剩余净高分配给主数字，数学上彻底杜绝主数字与指标行挤占重叠
                val bottomPad = if (isShort) 12f else 18f
                val metricValOffset = if (isShort) 30f else 42f
                val metricLabelAscent = if (isShort) 18f else 22f
                val subRowY = rect.bottom - bottomPad - metricValOffset
                val heroZoneTop = titleY + if (isShort) 6f else 12f
                val heroZoneBottom = (subRowY - metricLabelAscent - if (isShort) 8f else 14f).coerceAtLeast(heroZoneTop + 28f)
                val heroAvailH = max(28f, heroZoneBottom - heroZoneTop)

                val numText = snapshot.totalContributions.toString()
                var numSize = min(if (isShort) 68f else 108f, min(heroAvailH * 0.96f, innerW * 0.24f)).coerceAtLeast(28f)
                val unitSize = if (numSize < 42f) 16.5f else if (isShort || isVeryNarrow) 20f else 26f
                val unitPaint = paintText(palette.onSurfaceMutedArgb, unitSize, false)
                val unitText = if (isVeryNarrow) "条共建" else "条曲库共建"
                val unitW = unitPaint.measureText(unitText)
                var heroPaint = paintText(palette.primaryArgb, numSize, bold = true)
                var numW = heroPaint.measureText(numText)
                if (numW + 10f + unitW > innerW && numW > 1f) {
                    val scale = ((innerW - 10f - unitW) / numW).coerceIn(0.35f, 1f)
                    numSize = (numSize * scale).coerceAtLeast(24f)
                    heroPaint = paintText(palette.primaryArgb, numSize, bold = true)
                    numW = heroPaint.measureText(numText)
                }
                val heroY = (heroZoneTop + (heroAvailH + numSize * 0.74f) * 0.5f).coerceAtMost(heroZoneBottom)
                canvas.drawText(numText, innerL, heroY, heroPaint)
                canvas.drawText(
                    ellipsize(unitText, unitPaint, max(24f, innerR - (innerL + numW + 10f))),
                    innerL + numW + 10f,
                    heroY - 3f,
                    unitPaint,
                )

                val adoptedText = AnnualReportAggregator.formatRatePercent(snapshot.audit.effectiveApprovalRate, emptyText = "—")
                val topDomain = snapshot.typeDistribution.firstOrNull { it.type != 0 }?.let {
                    AnnualReportAggregator.typeDisplayName(it.type)
                } ?: "—"
                if (isVeryNarrow) {
                    val colW = innerW / 2f
                    drawMetricColumn(canvas, innerL, subRowY, "活跃天数", "${snapshot.activeDaysCount} 天", palette, colW - 10f, compact = isShort)
                    drawMetricColumn(canvas, innerL + colW, subRowY, "采纳率", adoptedText, palette, colW - 10f, compact = isShort)
                } else {
                    val colW = innerW / 3f
                    drawMetricColumn(canvas, innerL, subRowY, "活跃天数", "${snapshot.activeDaysCount} 天", palette, colW - 12f, compact = isShort)
                    drawMetricColumn(canvas, innerL + colW, subRowY, if (innerW < 520f) "采纳率" else "已审采纳率", adoptedText, palette, colW - 12f, compact = isShort)
                    drawMetricColumn(canvas, innerL + colW * 2f, subRowY, "主攻领域", topDomain, palette, colW - 12f, compact = isShort)
                }
            }

            AnnualShareBlockId.MONTHLY_WAVEFORM -> {
                val headY = rect.top + if (rect.height() < 230f) 42f else 52f
                var titleMaxW = innerW
                if (snapshot.peakMonth > 0 && snapshot.peakMonthCount > 0) {
                    val peakNote = paintText(palette.primaryArgb, if (isCompactW) 20f else 24f, bold = true).apply { textAlign = Paint.Align.RIGHT }
                    val rawPeak = if (isCompactW) "${snapshot.peakMonth}月峰值 ${snapshot.peakMonthCount}" else "峰值 ${snapshot.peakMonth} 月 · ${snapshot.peakMonthCount} 条"
                    val noteText = ellipsize(rawPeak, peakNote, innerW * 0.54f)
                    canvas.drawText(noteText, innerR, headY, peakNote)
                    titleMaxW = max(90f, innerW - peakNote.measureText(noteText) - 12f)
                }
                val titleLabel = if (isCompactW) "月度波形" else "12 个月共建波形"
                canvas.drawText(ellipsize(titleLabel, secTitle, titleMaxW), innerL, headY, secTitle)
                drawMonthlyWaveform(
                    canvas = canvas,
                    bounds = RectF(innerL, headY + 24f, innerR, rect.bottom - 18f),
                    snapshot = snapshot,
                    palette = palette,
                    progress = 1f,
                    showMonthLabels = true,
                )
            }

            AnnualShareBlockId.HEATMAP_365 -> {
                val headY = rect.top + if (rect.height() < 230f) 42f else 52f
                val rightNote = if (snapshot.heatmap.peakTimeSlotLabel.isNotEmpty()) {
                    if (isCompactW) snapshot.heatmap.peakTimeSlotLabel else "最活跃：${snapshot.heatmap.peakTimeSlotLabel}"
                } else {
                    "连签 ${snapshot.longestStreakDays} 天"
                }
                val notePaint = paintText(palette.primaryArgb, if (isCompactW) 19f else 23f, bold = true).apply { textAlign = Paint.Align.RIGHT }
                val noteText = ellipsize(rightNote, notePaint, innerW * 0.50f)
                canvas.drawText(noteText, innerR, headY, notePaint)
                val titleMaxW = max(90f, innerW - notePaint.measureText(noteText) - 12f)
                val titleText = if (isCompactW) "全年热力" else "${snapshot.heatmap.yearLengthDays} 天活跃矩阵"
                canvas.drawText(ellipsize(titleText, secTitle, titleMaxW), innerL, headY, secTitle)
                drawHeatmap365(
                    canvas = canvas,
                    bounds = RectF(innerL, headY + 22f, innerR, rect.bottom - 18f),
                    snapshot = snapshot,
                    palette = palette,
                    progress = 1f,
                    showMonthLabels = true,
                )
            }

            AnnualShareBlockId.FOUR_SEASONS -> {
                val headY = rect.top + if (rect.height() < 220f) 40f else 48f
                val seasons = snapshot.seasons
                val maxSeason = seasons.maxOfOrNull { it.totalCount } ?: 0
                val totalSeason = seasons.sumOf { it.totalCount }
                val peakSeason = seasons.maxByOrNull { it.totalCount }
                if (peakSeason != null && maxSeason > 0 && innerW >= 340f) {
                    val peakShare = if (totalSeason > 0) {
                        AnnualReportAggregator.formatSharePercent(peakSeason.totalCount.toFloat() / totalSeason, peakSeason.totalCount)
                    } else {
                        "0%"
                    }
                    val peakStr = "峰值 ${peakSeason.label}季 · $peakShare"
                    val peakPaint = paintText(palette.primaryArgb, if (isCompactW) 17.5f else 20f, true).apply { textAlign = Paint.Align.RIGHT }
                    val peakW = peakPaint.measureText(peakStr)
                    canvas.drawText(peakStr, innerR, headY, peakPaint)
                    canvas.drawText(ellipsize("四季共建节奏", secTitle, max(100f, innerW - peakW - 10f)), innerL, headY, secTitle)
                } else {
                    canvas.drawText(ellipsize("四季共建节奏", secTitle, innerW), innerL, headY, secTitle)
                }
                if (seasons.size == 4) {
                    val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        color = withAlpha(palette.onBackgroundArgb, if (palette.isDark) 32 else 22)
                    }
                    val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG)
                    if (isCompactW) {
                        // 窄/半幅 Bento 2×2 网格：随卡片高度自适应扩展字号、色条与季节月份/主领域，消除大比例空余
                        val colW = (innerW - 16f) / 2f
                        val bodyTop = headY + 18f
                        val availH = max(96f, rect.bottom - 16f - bodyTop)
                        val rowH = availH / 2f
                        val tightRow = rowH < 64f
                        val spaciousRow = rowH >= 96f
                        val extraSpacious = rowH >= 132f
                        val barH = if (extraSpacious) 9f else if (spaciousRow) 7.5f else 6f
                        val cellBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                            color = withAlpha(palette.onBackgroundArgb, if (palette.isDark) 13 else 8)
                        }
                        seasons.forEachIndexed { idx, s ->
                            val col = idx % 2
                            val row = idx / 2
                            val sx = innerL + col * (colW + 16f)
                            val sy = bodyTop + row * rowH
                            val isPeak = maxSeason > 0 && s.totalCount == maxSeason
                            if (spaciousRow) {
                                canvas.drawRoundRect(RectF(sx - 4f, sy, sx + colW + 2f, sy + rowH - 10f), 14f, 14f, cellBgPaint)
                            }
                            val padIn = if (spaciousRow) 8f else 0f
                            val cx = sx + padIn
                            val cw = (colW - padIn * 2f).coerceAtLeast(60f)
                            val shareText = if (totalSeason > 0) {
                                AnnualReportAggregator.formatSharePercent(s.totalCount.toFloat() / totalSeason, s.totalCount)
                            } else {
                                "0%"
                            }
                            val labelSize = when {
                                tightRow || cw < 145f -> 16.5f
                                extraSpacious -> 21f
                                spaciousRow -> 19.5f
                                else -> 18.5f
                            }
                            val countSize = when {
                                tightRow || cw < 145f -> 21f
                                extraSpacious -> 29f
                                spaciousRow -> 26f
                                else -> 24f
                            }
                            val labelPaint = paintText(if (isPeak) palette.primaryArgb else palette.onSurfaceMutedArgb, labelSize, isPeak)
                            val seasonLbl = if (cw < 145f) "${s.label} · $shareText" else "${s.label}季 · $shareText"
                            val topPad = if (spaciousRow) 10f else 0f
                            val lblY = sy + topPad + labelSize
                            if (rowH < 70f) {
                                // 小宽矮卡（如 16:9 三行）：季节与条数同行左右对齐，进度条独立置于下方，彻底杜绝文字压住进度条
                                val compactCountPaint = paintText(palette.onBackgroundArgb, 18.5f, true).apply {
                                    textAlign = Paint.Align.RIGHT
                                }
                                val cntStr = "${s.totalCount} 条"
                                val cntW = compactCountPaint.measureText(cntStr)
                                canvas.drawText(ellipsize(seasonLbl, labelPaint, max(44f, cw - cntW - 6f)), cx, lblY, labelPaint)
                                canvas.drawText(cntStr, cx + cw, lblY, compactCountPaint)
                                val barTop = min(sy + rowH - barH - 6f, lblY + 11f)
                                canvas.drawRoundRect(RectF(cx, barTop, cx + cw, barTop + barH), barH / 2f, barH / 2f, trackPaint)
                                if (maxSeason > 0 && s.totalCount > 0) {
                                    val ratio = (s.totalCount.toFloat() / maxSeason).coerceIn(0.08f, 1f)
                                    fillPaint.color = if (isPeak) palette.primaryArgb else withAlpha(palette.primaryArgb, 145)
                                    canvas.drawRoundRect(RectF(cx, barTop, cx + cw * ratio, barTop + barH), barH / 2f, barH / 2f, fillPaint)
                                }
                            } else {
                                canvas.drawText(ellipsize(seasonLbl, labelPaint, cw), cx, lblY, labelPaint)
                                val countPaint = paintText(palette.onBackgroundArgb, countSize, true)
                                val countY = lblY + countSize + if (spaciousRow) 8f else 6f
                                canvas.drawText(ellipsize("${s.totalCount} 条", countPaint, cw), cx, countY, countPaint)
                                val barTop = min(sy + rowH - (if (spaciousRow) 38f else 10f), countY + if (spaciousRow) 12f else 8f)
                                canvas.drawRoundRect(RectF(cx, barTop, cx + cw, barTop + barH), barH / 2f, barH / 2f, trackPaint)
                                if (maxSeason > 0 && s.totalCount > 0) {
                                    val ratio = (s.totalCount.toFloat() / maxSeason).coerceIn(0.08f, 1f)
                                    fillPaint.color = if (isPeak) palette.primaryArgb else withAlpha(palette.primaryArgb, 145)
                                    canvas.drawRoundRect(RectF(cx, barTop, cx + cw * ratio, barTop + barH), barH / 2f, barH / 2f, fillPaint)
                                }
                                if (spaciousRow) {
                                    val subSize = if (extraSpacious) 16.5f else 15f
                                    val subPaint = paintText(palette.onSurfaceMutedArgb, subSize, false)
                                    val topName = if (s.topType != 0) AnnualReportAggregator.typeDisplayName(s.topType) else "休整"
                                    val subStr = if (cw >= 165f) "${s.monthsDesc} · $topName" else s.monthsDesc
                                    canvas.drawText(ellipsize(subStr, subPaint, cw), cx, barTop + barH + subSize + 6f, subPaint)
                                }
                            }
                        }
                    } else {
                        val colGapX = 16f
                        val colW = (innerW - colGapX * 3f) / 4f
                        val availBodyH = max(106f, (rect.bottom - 18f) - (headY + 14f))
                        val isShortFull = availBodyH < 130f
                        val isTallFull = availBodyH >= 190f
                        val cardTop = headY + 16f
                        val cardBot = rect.bottom - 18f
                        val tileBg = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                            color = withAlpha(palette.onBackgroundArgb, if (palette.isDark) 13 else 8)
                        }
                        val blockContentH = if (isShortFull) 94f else if (isTallFull) 152f else 124f
                        val baseY = cardTop + ((availBodyH - blockContentH) * 0.44f).coerceAtLeast(14f) + 20f
                        seasons.forEachIndexed { idx, s ->
                            val sx = innerL + (colW + colGapX) * idx
                            val isPeak = maxSeason > 0 && s.totalCount == maxSeason
                            if (isTallFull) {
                                canvas.drawRoundRect(RectF(sx, cardTop, sx + colW, cardBot), 18f, 18f, tileBg)
                            }
                            val padIn = if (isTallFull) 14f else 0f
                            val cx = sx + padIn
                            val cw = (colW - padIn * 2f).coerceAtLeast(60f)
                            val shareText = if (totalSeason > 0) {
                                AnnualReportAggregator.formatSharePercent(s.totalCount.toFloat() / totalSeason, s.totalCount)
                            } else {
                                "0%"
                            }
                            val labelPaint = paintText(if (isPeak) palette.primaryArgb else palette.onSurfaceMutedArgb, if (isTallFull) 23f else 22f, isPeak)
                            canvas.drawText(ellipsize("${s.label}季 · $shareText", labelPaint, cw), cx, baseY, labelPaint)
                            val countPaint = paintText(palette.onBackgroundArgb, if (isShortFull) 26f else if (isTallFull) 34f else 30f, true)
                            canvas.drawText(ellipsize("${s.totalCount} 条", countPaint, cw), cx, baseY + if (isShortFull) 34f else if (isTallFull) 46f else 40f, countPaint)
                            val barTop = baseY + if (isShortFull) 44f else if (isTallFull) 64f else 54f
                            val barH = if (isTallFull) 10f else 8f
                            canvas.drawRoundRect(RectF(cx, barTop, cx + cw, barTop + barH), barH / 2f, barH / 2f, trackPaint)
                            if (maxSeason > 0 && s.totalCount > 0) {
                                val ratio = (s.totalCount.toFloat() / maxSeason).coerceIn(0.06f, 1f)
                                fillPaint.color = if (isPeak) palette.primaryArgb else withAlpha(palette.primaryArgb, 145)
                                canvas.drawRoundRect(RectF(cx, barTop, cx + cw * ratio, barTop + barH), barH / 2f, barH / 2f, fillPaint)
                            }
                            canvas.drawText(ellipsize(s.monthsDesc, paintText(palette.onSurfaceMutedArgb, 18.5f, false), cw), cx, barTop + barH + 26f, paintText(palette.onSurfaceMutedArgb, 18.5f, false))
                            if (!isShortFull) {
                                val topName = if (s.topType != 0) AnnualReportAggregator.typeDisplayName(s.topType) else "休整"
                                val domPaint = paintText(palette.onSurfaceMutedArgb, 19.5f, false)
                                canvas.drawText(ellipsize(topName, domPaint, cw), cx, barTop + barH + 54f, domPaint)
                            }
                        }
                    }
                }
            }

            AnnualShareBlockId.DOMAIN_VINYL -> {
                val headY = rect.top + if (rect.height() < 220f) 40f else 48f
                val bodyTop = headY + 18f
                val bodyH = max(84f, rect.bottom - 16f - bodyTop)
                val headerCopyPlan = resolveDomainHeaderCopyPlan(
                    snapshot = snapshot,
                    innerWidth = innerW,
                    isCompactW = isCompactW,
                    maxVisibleSlots = 6,
                )
                val plan = headerCopyPlan.displayPlan
                val rightSub = paintText(palette.onSurfaceMutedArgb, if (isCompactW) 16.5f else 20.5f, false).apply { textAlign = Paint.Align.RIGHT }
                val subMaxW = if (headerCopyPlan.isNarrowMode) innerW * 0.52f else innerW * 0.56f
                val subText = ellipsize(headerCopyPlan.subtitle, rightSub, subMaxW)
                canvas.drawText(subText, innerR, headY, rightSub)
                canvas.drawText(ellipsize(headerCopyPlan.title, secTitle, max(96f, innerW - rightSub.measureText(subText) - 8f)), innerL, headY, secTitle)

                val colors = domainPaletteColors(palette)
                val entries = plan.entries
                if (innerW < 320f || (isCompactW && bodyH < 210f) || bodyH < 150f) {
                    // 窄幅(1/3)或矮卡(如 3:2 / 9:16 密排)：100% 全量堆叠色带 + 2列紧凑网格，完整呈现全部 6 个方向
                    val barH = if (bodyH < 130f) 11f else 13f
                    val totalKnown = entries.sumOf { it.count }.coerceAtLeast(1).toFloat()
                    var bx = innerL
                    val segPaint = Paint(Paint.ANTI_ALIAS_FLAG)
                    entries.forEachIndexed { idx, st ->
                        val sw = (innerW * (st.count / totalKnown)).coerceAtLeast(5f)
                        segPaint.color = colors[idx % colors.size]
                        canvas.drawRoundRect(RectF(bx, bodyTop, min(innerR, bx + sw - 2.5f), bodyTop + barH), 5f, 5f, segPaint)
                        bx += sw
                    }
                    val listTop = bodyTop + barH + if (bodyH < 130f) 10f else 12f
                    val listH = max(56f, rect.bottom - 12f - listTop)
                    val useTwoCols = entries.size >= 4 && (innerW >= 235f || bodyH < 165f)
                    val cols = if (useTwoCols) 2 else 1
                    val rows = ((entries.size + cols - 1) / cols).coerceAtLeast(1)
                    val colGap = if (innerW < 300f) 10f else 16f
                    val colW = (innerW - colGap * (cols - 1)) / cols.toFloat()
                    val stepY = listH / rows.toFloat()
                    val showCountInGrid = colW >= 195f
                    val nameSize = when {
                        cols == 2 && colW < 145f -> 15.5f
                        cols == 2 -> 17.5f
                        innerW < 300f -> 18f
                        else -> 19.5f
                    }
                    val pctSize = (nameSize - 0.5f).coerceAtLeast(14.5f)
                    val namePaint = paintText(palette.onBackgroundArgb, nameSize, true)
                    val pctPaint = paintText(palette.primaryArgb, pctSize, true).apply { textAlign = Paint.Align.RIGHT }
                    val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG)
                    val dotR = if (nameSize <= 16f) 4.2f else 5f
                    entries.forEachIndexed { idx, stat ->
                        val c = idx % cols
                        val r = idx / cols
                        val lx = innerL + c * (colW + colGap)
                        val rx = lx + colW
                        val cy = listTop + stepY * (r + 0.5f)
                        dotPaint.color = colors[idx % colors.size]
                        canvas.drawCircle(lx + dotR + 1f, cy - 2f, dotR, dotPaint)
                        val pctOnly = AnnualReportAggregator.formatSharePercent(stat.share, stat.count)
                        val pctStr = if (showCountInGrid) "${stat.count} · $pctOnly" else pctOnly
                        val pctW = pctPaint.measureText(pctStr)
                        val nameX = lx + dotR * 2f + 7f
                        canvas.drawText(
                            ellipsize(stat.label, namePaint, max(36f, rx - nameX - pctW - 5f)),
                            nameX,
                            cy + 5f,
                            namePaint,
                        )
                        canvas.drawText(pctStr, rx, cy + 5f, pctPaint)
                    }
                } else if (isCompactW) {
                    // 半幅(1/2)竖向充盈构图：上方居中黑胶环 + 下方 2×3 图例网格，完整呈现全部 6 个方向
                    val ringRatioH = if (entries.size > 4) 0.45f else 0.56f
                    val ringDim = min(innerW * 0.54f, bodyH * ringRatioH).coerceAtLeast(100f)
                    val ringLeft = innerL + (innerW - ringDim) * 0.5f
                    val ringTop = bodyTop + 2f
                    drawDomainVinylRings(
                        canvas = canvas,
                        bounds = RectF(ringLeft, ringTop, ringLeft + ringDim, ringTop + ringDim),
                        snapshot = snapshot,
                        palette = palette,
                        progress = 1f,
                    )
                    val legendTop = ringTop + ringDim + 12f
                    val legendH = max(68f, rect.bottom - 12f - legendTop)
                    val cols = if (innerW >= 320f && entries.size >= 3) 2 else 1
                    val rows = ((entries.size + cols - 1) / cols).coerceAtLeast(1)
                    val colGap = 14f
                    val colW = (innerW - colGap * (cols - 1)) / cols.toFloat()
                    val rowStep = legendH / rows.toFloat()
                    val showCountInGrid = colW >= 205f
                    val namePaint = paintText(palette.onBackgroundArgb, if (cols == 2 && entries.size > 4) 17.5f else if (cols == 2) 19f else 20.5f, true)
                    val pctPaint = paintText(palette.primaryArgb, if (cols == 2 && entries.size > 4) 17f else if (cols == 2) 18.5f else 20f, true).apply { textAlign = Paint.Align.RIGHT }
                    val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG)
                    entries.forEachIndexed { idx, stat ->
                        val c = idx % cols
                        val r = idx / cols
                        val lx = innerL + c * (colW + colGap)
                        val rx = lx + colW
                        val cy = legendTop + rowStep * (r + 0.5f)
                        dotPaint.color = colors[idx % colors.size]
                        canvas.drawCircle(lx + 5.5f, cy - 2.5f, 5f, dotPaint)
                        val pctOnly = AnnualReportAggregator.formatSharePercent(stat.share, stat.count)
                        val pctStr = if (showCountInGrid) "${stat.count} · $pctOnly" else pctOnly
                        val pctW = pctPaint.measureText(pctStr)
                        canvas.drawText(
                            ellipsize(stat.label, namePaint, max(44f, colW - 18f - pctW - 6f)),
                            lx + 16f,
                            cy + 5f,
                            namePaint,
                        )
                        canvas.drawText(pctStr, rx, cy + 5f, pctPaint)
                    }
                } else {
                    val ringDim = min(bodyH * 0.90f, innerW * 0.42f)
                    drawDomainVinylRings(
                        canvas = canvas,
                        bounds = RectF(innerL, bodyTop + (bodyH - ringDim) * 0.5f, innerL + ringDim, bodyTop + (bodyH + ringDim) * 0.5f),
                        snapshot = snapshot,
                        palette = palette,
                        progress = 1f,
                    )
                    val listX = innerL + ringDim + 26f
                    val listW = max(120f, innerR - listX)
                    val stepY = bodyH / max(1, entries.size)
                    val isDenseRows = entries.size >= 6 && stepY < 44f
                    val namePaint = paintText(palette.onBackgroundArgb, if (isDenseRows) 20.5f else 23.5f, true)
                    val pctPaint = paintText(palette.primaryArgb, if (isDenseRows) 19.5f else 22.5f, true).apply { textAlign = Paint.Align.RIGHT }
                    val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG)
                    val dotR = if (isDenseRows) 6f else 7f
                    entries.forEachIndexed { idx, stat ->
                        val cy = bodyTop + stepY * (idx + 0.5f)
                        dotPaint.color = colors[idx % colors.size]
                        canvas.drawCircle(listX + dotR, cy - 2.5f, dotR, dotPaint)
                        val pctStr = "${stat.count} · ${AnnualReportAggregator.formatSharePercent(stat.share, stat.count)}"
                        val pctW = pctPaint.measureText(pctStr)
                        val nameAvailW = max(56f, listW - (dotR * 2f + 10f) - pctW - 10f)
                        canvas.drawText(
                            ellipsize(stat.label, namePaint, nameAvailW),
                            listX + dotR * 2f + 10f,
                            cy + 5f,
                            namePaint,
                        )
                        canvas.drawText(
                            pctStr,
                            innerR,
                            cy + 5f,
                            pctPaint,
                        )
                    }
                }
            }

            AnnualShareBlockId.FEATURED_WORKS -> {
                val isShortCard = rect.height() < 460f
                val headY = rect.top + if (isShortCard || isCompactW) 42f else 52f
                val headLabel = if (isCompactW) "代表作品与音乐人" else "年度代表共建作品与音乐人"
                canvas.drawText(ellipsize(headLabel, secTitle, innerW), innerL, headY, secTitle)
                val bodyTop = headY + if (isShortCard) 18f else 26f
                val availH = max(110f, rect.bottom - 14f - bodyTop)

                val (maxArtists, maxWorks) = AnnualShareCardLayoutEngine.featuredWorkRowLimits(format, snapshot)
                val artists = snapshot.works.topArtists.take(maxArtists)
                val works = snapshot.works.topWorks.take(maxWorks)

                // 测算经典纵向全列布局所需高度：若空间不足或处于半幅/窄幅，自动切换为紧凑横向音乐人条 + 2×2 作品网格，绝不隐藏任何底部作品！
                val classicArtistsH = if (artists.isNotEmpty()) 26f + artists.size * 58f + 14f else 0f
                val classicWorksH = if (works.isNotEmpty()) 26f + works.size * 72f else 0f
                val classicTotalH = classicArtistsH + classicWorksH

                if (!isCompactW && availH >= classicTotalH) {
                    // 宽大完整纵向列表（按剩余空间温和分配行距，不留底空、不藏作品）
                    var curY = bodyTop + 14f
                    val itemPaint = paintText(palette.onBackgroundArgb, 25.5f, true)
                    val countPaint = paintText(palette.primaryArgb, 23.5f, true).apply { textAlign = Paint.Align.RIGHT }
                    val metaPaint = paintText(palette.onSurfaceMutedArgb, 20.5f, false)
                    val extraPerRow = ((availH - classicTotalH) / max(1, artists.size + works.size)).coerceIn(0f, 14f)

                    if (artists.isNotEmpty()) {
                        canvas.drawText("高频共建音乐人", innerL, curY, paintText(palette.onSurfaceMutedArgb, 21f, true))
                        curY += 18f
                        val avatarSize = 44f
                        artists.forEachIndexed { idx, a ->
                            val rowMidY = curY + avatarSize * 0.5f
                            drawCircularAvatar(
                                canvas = canvas,
                                cx = innerL + avatarSize * 0.5f,
                                cy = rowMidY,
                                radius = avatarSize * 0.5f,
                                bitmap = imageMap[a.avatarUrl],
                                label = a.name,
                                palette = palette,
                            )
                            val countStr = "共建 ${a.count} 次"
                            val countW = countPaint.measureText(countStr)
                            val nameX = innerL + avatarSize + 62f
                            val nameAvailW = max(80f, innerR - nameX - countW - 14f)
                            val textBaseline = rowMidY + 8f
                            canvas.drawText("#${idx + 1}", innerL + avatarSize + 14f, textBaseline, paintText(palette.primaryArgb, 23f, true))
                            canvas.drawText(ellipsize(a.name, itemPaint, nameAvailW), nameX, textBaseline, itemPaint)
                            canvas.drawText(countStr, innerR, textBaseline, countPaint)
                            curY += avatarSize + 13f + extraPerRow * 0.5f
                        }
                        curY += 14f
                    }
                    if (works.isNotEmpty()) {
                        canvas.drawText("代表修缮作品", innerL, curY, paintText(palette.onSurfaceMutedArgb, 21f, true))
                        curY += 16f
                        val thumbSize = 56f
                        for (wk in works) {
                            val thumbRect = RectF(innerL, curY, innerL + thumbSize, curY + thumbSize)
                            drawRoundedCoverThumb(
                                canvas = canvas,
                                dest = thumbRect,
                                corner = 13f,
                                bitmap = imageMap[wk.coverUrl],
                                isAlbum = wk.primaryType == NetEaseWikiClient.TYPE_ALBUM ||
                                    wk.primaryType == NetEaseWikiClient.TYPE_ALBUM_SUPPLEMENT,
                                palette = palette,
                            )
                            val textX = innerL + thumbSize + 16f
                            val countStr = "${wk.count} 次"
                            val countW = countPaint.measureText(countStr)
                            val availW = max(80f, innerR - textX - countW - 12f)
                            canvas.drawText(countStr, innerR, curY + 25f, countPaint)
                            canvas.drawText(ellipsize(wk.name, itemPaint, availW), textX, curY + 25f, itemPaint)
                            val typesText = wk.typesCovered.joinToString(" / ") { AnnualReportAggregator.typeDisplayName(it) }
                            val sub = if (wk.artistName.isNotEmpty()) "${wk.artistName} · $typesText" else typesText
                            canvas.drawText(ellipsize(sub, metaPaint, max(80f, innerR - textX - 8f)), textX, curY + 51f, metaPaint)
                            curY += thumbSize + 14f + extraPerRow * 0.6f
                        }
                    }
                } else {
                    // 响应式紧凑布局（高度受限通栏 / 半幅 1/2 / 窄幅 1/3）：
                    // 上方横向紧凑音乐人胶囊带 + 下方自适应 2 列作品网格或紧凑封面列表，100% 完整保留全部代表作品！
                    var curY = bodyTop
                    if (artists.isNotEmpty()) {
                        val chipGap = 8f
                        val chipH = if (availH < 230f) 34f else 38f
                        val showChips = innerW >= 340f
                        if (showChips) {
                            val singleRowChipW = (innerW - chipGap * (artists.size - 1)) / artists.size.toFloat()
                            val useTwoRows = artists.size >= 3 && singleRowChipW < 165f && availH >= 290f
                            val chipBg = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                                color = withAlpha(palette.onBackgroundArgb, if (palette.isDark) 18 else 12)
                            }
                            val colsPerRow = if (useTwoRows) 2 else artists.size
                            val chipW = (innerW - chipGap * (colsPerRow - 1)) / colsPerRow.toFloat()
                            val aNamePaint = paintText(palette.onBackgroundArgb, if (chipW < 155f) 15f else 17.5f, true)
                            val aCntPaint = paintText(palette.primaryArgb, if (chipW < 155f) 14f else 16f, true).apply { textAlign = Paint.Align.RIGHT }
                            artists.forEachIndexed { idx, a ->
                                val r = if (useTwoRows) idx / 2 else 0
                                val c = if (useTwoRows) idx % 2 else idx
                                val rowItems = if (useTwoRows) {
                                    if (r == 0) 2 else (artists.size - 2).coerceAtLeast(1)
                                } else {
                                    artists.size
                                }
                                val rowChipW = if (useTwoRows && rowItems == 1) {
                                    min(innerW, chipW * 1.15f)
                                } else {
                                    (innerW - chipGap * (rowItems - 1)) / rowItems.toFloat()
                                }
                                val cx1 = innerL + c * (rowChipW + chipGap)
                                val cy1 = curY + r * (chipH + 6f)
                                val cr = RectF(cx1, cy1, cx1 + rowChipW, cy1 + chipH)
                                canvas.drawRoundRect(cr, chipH * 0.5f, chipH * 0.5f, chipBg)
                                val avR = (chipH - 8f) * 0.5f
                                drawCircularAvatar(
                                    canvas = canvas,
                                    cx = cx1 + 4f + avR,
                                    cy = cy1 + chipH * 0.5f,
                                    radius = avR,
                                    bitmap = imageMap[a.avatarUrl],
                                    label = a.name,
                                    palette = palette,
                                )
                                val cntStr = "${a.count}次"
                                val cntW = aCntPaint.measureText(cntStr)
                                val nameStart = cx1 + avR * 2f + 10f
                                val nameMaxW = max(32f, cr.right - 10f - nameStart - cntW - 6f)
                                val baseY = cy1 + chipH * 0.5f + aNamePaint.textSize * 0.34f
                                canvas.drawText(ellipsize(a.name, aNamePaint, nameMaxW), nameStart, baseY, aNamePaint)
                                canvas.drawText(cntStr, cr.right - 10f, baseY, aCntPaint)
                            }
                            val chipRows = if (useTwoRows) (artists.size + 1) / 2 else 1
                            curY += chipRows * chipH + (chipRows - 1) * 6f + 10f
                        } else {
                            // 极窄(1/3)：按完整音乐人词元折行（绝不在艺人名中途断行），空间紧时自适应微缩字号杜绝省略号截断
                            val tokens = artists.map { "${it.name}(${it.count})" }
                            val sPaint = paintText(palette.onSurfaceMutedArgb, 14.5f, true)
                            val maxLinesAllowed = if (availH >= 210f) 2 else 1
                            val lines = ArrayList<String>(maxLinesAllowed)
                            var curLine = "音乐人："
                            for (tok in tokens) {
                                val sep = if (curLine == "音乐人：") "" else " · "
                                val cand = curLine + sep + tok
                                if (sPaint.measureText(cand) <= innerW || curLine == "音乐人：") {
                                    curLine = cand
                                } else if (lines.size + 1 < maxLinesAllowed) {
                                    lines.add(curLine)
                                    curLine = tok
                                } else {
                                    curLine = cand
                                }
                            }
                            if (curLine.isNotEmpty()) lines.add(curLine)
                            val lineH = 19f
                            lines.forEachIndexed { lIdx, ln ->
                                val drawP = Paint(sPaint)
                                val lw = drawP.measureText(ln)
                                if (lw > innerW && lw > 1f) {
                                    drawP.textSize = (sPaint.textSize * (innerW / lw)).coerceIn(11.5f, sPaint.textSize)
                                }
                                canvas.drawText(ln, innerL, curY + drawP.textSize + lIdx * lineH, drawP)
                            }
                            curY += lines.size * lineH + 8f
                        }
                    }

                    if (works.isNotEmpty()) {
                        val remH = max(56f, rect.bottom - 12f - curY)
                        // 宽卡/方卡矮区（innerW >= 440f 且高度偏扁）启用 2 列卡片网格填满留白；其余单列完整呈现，杜绝省略号截断！
                        val useGrid2Col = works.size >= 3 && (innerW >= 560f || (innerW >= 440f && remH <= 235f)) && (remH < works.size * 64f || !isCompactW)
                        val useSingleRowStrip = works.size >= 3 && innerW >= 580f && remH < 132f
                        if (useSingleRowStrip) {
                            val cols = works.size
                            val gapX = 12f
                            val cellW = (innerW - gapX * (cols - 1)) / cols.toFloat()
                            val thumbS = min(cellW * 0.42f, remH - 36f).coerceIn(28f, 64f)
                            val tPaint = paintText(palette.onBackgroundArgb, 16.5f, true)
                            val cPaint = paintText(palette.primaryArgb, 15f, true)
                            works.forEachIndexed { idx, wk ->
                                val lx = innerL + idx * (cellW + gapX)
                                drawRoundedCoverThumb(
                                    canvas = canvas,
                                    dest = RectF(lx, curY, lx + thumbS, curY + thumbS),
                                    corner = 10f,
                                    bitmap = imageMap[wk.coverUrl],
                                    isAlbum = wk.primaryType == NetEaseWikiClient.TYPE_ALBUM ||
                                        wk.primaryType == NetEaseWikiClient.TYPE_ALBUM_SUPPLEMENT,
                                    palette = palette,
                                )
                                val fitP = Paint(tPaint)
                                val rw = fitP.measureText(wk.name)
                                if (rw > cellW && rw > 1f) {
                                    fitP.textSize = (tPaint.textSize * (cellW / rw)).coerceIn(11.5f, tPaint.textSize)
                                }
                                val tStr = if (fitP.measureText(wk.name) <= cellW) wk.name else ellipsize(wk.name, fitP, cellW)
                                canvas.drawText(tStr, lx, curY + thumbS + 19f, fitP)
                                canvas.drawText("${wk.count} 次", lx, curY + thumbS + 36f, cPaint)
                            }
                        } else if (useGrid2Col) {
                            val cols = 2
                            val rows = (works.size + 1) / 2
                            val gapX = 12f
                            val gapY = if (remH < 108f) 6f else 10f
                            val cellW = (innerW - gapX) / 2f
                            val cellH = ((remH - gapY * (rows - 1)) / rows.toFloat()).coerceAtLeast(28f)
                            val thumbS = min(cellH - 6f, if (cellW < 230f) 44f else 54f).coerceIn(22f, 56f)
                            val tileBg = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                                color = withAlpha(palette.onBackgroundArgb, if (palette.isDark) 14 else 9)
                            }
                            val baseTSize = if (cellW < 230f) 16.5f else if (cellH < 44f) 17.5f else 20f
                            val tPaint = paintText(palette.onBackgroundArgb, baseTSize, true)
                            val cPaint = paintText(palette.primaryArgb, if (cellW < 230f) 15f else 17.5f, true).apply { textAlign = Paint.Align.RIGHT }
                            val subPaint = paintText(palette.onSurfaceMutedArgb, if (cellW < 230f) 13.5f else 15.5f, false)
                            works.forEachIndexed { idx, wk ->
                                val c = idx % cols
                                val r = idx / cols
                                val lx = innerL + c * (cellW + gapX)
                                val ty = curY + r * (cellH + gapY)
                                val cardR = RectF(lx, ty, lx + cellW, ty + cellH)
                                canvas.drawRoundRect(cardR, 12f, 12f, tileBg)
                                val coverTop = ty + (cellH - thumbS) * 0.5f
                                val coverL = lx + 7f
                                drawRoundedCoverThumb(
                                    canvas = canvas,
                                    dest = RectF(coverL, coverTop, coverL + thumbS, coverTop + thumbS),
                                    corner = 8f,
                                    bitmap = imageMap[wk.coverUrl],
                                    isAlbum = wk.primaryType == NetEaseWikiClient.TYPE_ALBUM ||
                                        wk.primaryType == NetEaseWikiClient.TYPE_ALBUM_SUPPLEMENT,
                                    palette = palette,
                                )
                                val tx = coverL + thumbS + 8f
                                val cntStr = "${wk.count}次"
                                val cntW = cPaint.measureText(cntStr)
                                val titleMaxW = max(36f, cardR.right - 8f - tx - cntW - 6f)
                                val fitP = Paint(tPaint)
                                val rawW = fitP.measureText(wk.name)
                                if (rawW > titleMaxW && rawW > 1f) {
                                    fitP.textSize = (tPaint.textSize * (titleMaxW / rawW)).coerceIn(11.5f, tPaint.textSize)
                                }
                                val titleStr = if (fitP.measureText(wk.name) <= titleMaxW) wk.name else ellipsize(wk.name, fitP, titleMaxW)
                                val midY = ty + cellH * 0.5f
                                if (cellH >= 54f && wk.artistName.isNotEmpty()) {
                                    canvas.drawText(titleStr, tx, midY - 3f, fitP)
                                    canvas.drawText(cntStr, cardR.right - 8f, midY - 3f, cPaint)
                                    canvas.drawText(ellipsize(wk.artistName, subPaint, max(36f, cardR.right - 8f - tx)), tx, midY + 18f, subPaint)
                                } else {
                                    val bY = midY + fitP.textSize * 0.35f
                                    canvas.drawText(titleStr, tx, bY, fitP)
                                    canvas.drawText(cntStr, cardR.right - 8f, midY + cPaint.textSize * 0.35f, cPaint)
                                }
                            }
                        } else {
                            // 紧凑纵向列表（窄幅 1/3 或半幅 1/2）：按 works.size 均分行高，给标题留足宽度杜绝无谓截断
                            val rowStep = remH / works.size.toFloat()
                            val isUltraNarrow = innerW < 310f
                            val thumbS = (rowStep - 8f).coerceIn(24f, if (isUltraNarrow) 34f else 46f)
                            val tPaint = paintText(palette.onBackgroundArgb, if (isUltraNarrow) 15f else 18.5f, true)
                            val cPaint = paintText(palette.primaryArgb, if (isUltraNarrow) 13.5f else 17f, true).apply { textAlign = Paint.Align.RIGHT }
                            val subPaint = paintText(palette.onSurfaceMutedArgb, if (isUltraNarrow) 12.5f else 14.5f, false)
                            works.forEachIndexed { idx, wk ->
                                val ry = curY + idx * rowStep
                                val coverTop = ry + (rowStep - thumbS) * 0.5f
                                drawRoundedCoverThumb(
                                    canvas = canvas,
                                    dest = RectF(innerL, coverTop, innerL + thumbS, coverTop + thumbS),
                                    corner = if (isUltraNarrow) 7f else 9f,
                                    bitmap = imageMap[wk.coverUrl],
                                    isAlbum = wk.primaryType == NetEaseWikiClient.TYPE_ALBUM ||
                                        wk.primaryType == NetEaseWikiClient.TYPE_ALBUM_SUPPLEMENT,
                                    palette = palette,
                                )
                                val tx = innerL + thumbS + if (isUltraNarrow) 8f else 10f
                                val cntStr = "${wk.count}次"
                                val cntW = cPaint.measureText(cntStr)
                                val titleMaxW = max(36f, innerR - tx - cntW - 6f)
                                val midY = ry + rowStep * 0.5f
                                // 动态缩放标题字号优先完整展示作品名，最小比例拒绝出现省略号截断
                                val fitTitlePaint = Paint(tPaint)
                                val rawTitleW = fitTitlePaint.measureText(wk.name)
                                if (rawTitleW > titleMaxW && rawTitleW > 1f) {
                                    fitTitlePaint.textSize = (tPaint.textSize * (titleMaxW / rawTitleW)).coerceIn(11.5f, tPaint.textSize)
                                }
                                val titleText = if (fitTitlePaint.measureText(wk.name) <= titleMaxW) wk.name else ellipsize(wk.name, fitTitlePaint, titleMaxW)
                                if (rowStep >= 36f && wk.artistName.isNotEmpty()) {
                                    val subAvailW = max(36f, innerR - tx - 4f)
                                    val primaryArtist = wk.artistName.substringBefore(" / ").ifBlank { wk.artistName }
                                    val chosenArtist = if (subPaint.measureText(wk.artistName) <= subAvailW) wk.artistName else primaryArtist
                                    val fitSubPaint = Paint(subPaint)
                                    val rawSubW = fitSubPaint.measureText(chosenArtist)
                                    if (rawSubW > subAvailW && rawSubW > 1f) {
                                        fitSubPaint.textSize = (subPaint.textSize * (subAvailW / rawSubW)).coerceIn(10.5f, subPaint.textSize)
                                    }
                                    val subText = if (fitSubPaint.measureText(chosenArtist) <= subAvailW) chosenArtist else ellipsize(chosenArtist, fitSubPaint, subAvailW)
                                    canvas.drawText(titleText, tx, midY - 2f, fitTitlePaint)
                                    canvas.drawText(cntStr, innerR, midY - 2f, cPaint)
                                    canvas.drawText(subText, tx, midY + fitSubPaint.textSize + 2f, fitSubPaint)
                                } else {
                                    val bY = midY + fitTitlePaint.textSize * 0.34f
                                    canvas.drawText(titleText, tx, bY, fitTitlePaint)
                                    canvas.drawText(cntStr, innerR, bY, cPaint)
                                }
                            }
                        }
                    }
                }
            }

            AnnualShareBlockId.AUDIT_SUMMARY -> {
                val audit = snapshot.audit
                val isShortCard = rect.height() < 220f
                val headY = rect.top + if (isShortCard) 40f else 48f
                val rate = AnnualReportAggregator.formatRatePercent(audit.effectiveApprovalRate)
                val isUltraNarrowAudit = innerW < 310f
                val ratePaint = paintText(palette.successArgb, if (isUltraNarrowAudit) 18.5f else if (isCompactW) 21f else 27f, true).apply { textAlign = Paint.Align.RIGHT }
                val rateText = if (isCompactW) "采纳 $rate" else "已审采纳率 $rate"
                val auditTitleText = if (isUltraNarrowAudit) "审核成果" else "年度审核成果"
                val auditTitlePaint = if (isUltraNarrowAudit) paintText(palette.onBackgroundArgb, 21f, true) else secTitle
                canvas.drawText(ellipsize(rateText, ratePaint, innerW * 0.52f), innerR, headY, ratePaint)
                canvas.drawText(ellipsize(auditTitleText, auditTitlePaint, max(84f, innerW - ratePaint.measureText(rateText) - 8f)), innerL, headY, auditTitlePaint)

                // 100% 堆叠比例条（直观展示通过/部分通过/未采纳/待审构成）
                val barTop = headY + 14f
                val barH = if (isShortCard) 8f else 11f
                val totalAudit = (audit.approvedCount + audit.partialCount + audit.rejectedCount + audit.pendingCount + audit.unknownStatusCount).coerceAtLeast(1).toFloat()
                val segs = listOf(
                    audit.approvedCount to palette.successArgb,
                    audit.partialCount to palette.warningArgb,
                    audit.rejectedCount to palette.dangerArgb,
                    (audit.pendingCount + audit.unknownStatusCount) to withAlpha(palette.onSurfaceMutedArgb, 130),
                ).filter { it.first > 0 }
                val barPaint = Paint(Paint.ANTI_ALIAS_FLAG)
                val barClip = canvas.save()
                val barRect = RectF(innerL, barTop, innerR, barTop + barH)
                canvas.clipPath(Path().apply { addRoundRect(barRect, barH * 0.5f, barH * 0.5f, Path.Direction.CW) })
                barPaint.color = withAlpha(palette.onBackgroundArgb, if (palette.isDark) 26 else 18)
                canvas.drawRect(barRect, barPaint)
                var sx = innerL
                for ((cnt, col) in segs) {
                    val sw = innerW * (cnt / totalAudit)
                    barPaint.color = col
                    canvas.drawRect(sx, barTop, sx + sw, barTop + barH, barPaint)
                    sx += sw
                }
                canvas.restoreToCount(barClip)

                val bodyTop = barTop + barH + if (isShortCard) 10f else 16f
                val footerReserve = if (audit.totalYunbei > 0) (if (isShortCard) 34f else 38f) else 14f
                val availMetricsH = max(42f, rect.bottom - footerReserve - bodyTop)
                val auditStats = listOf(
                    Triple("审核通过", formatGroupedInt(audit.approvedCount), palette.successArgb),
                    Triple("部分通过", formatGroupedInt(audit.partialCount), palette.warningArgb),
                    Triple("未采纳", formatGroupedInt(audit.rejectedCount), palette.dangerArgb),
                    Triple("待审/其他", formatGroupedInt(audit.pendingCount + audit.unknownStatusCount), palette.onSurfaceMutedArgb),
                )
                if (innerW < 310f) {
                    // 窄幅(1/3)：清晰 4 行左标签右数值账单，零重叠零挤压
                    val stepY = availMetricsH / 4f
                    val lblPaint = paintText(palette.onSurfaceMutedArgb, 17.5f, false)
                    val valPaint = paintText(palette.onBackgroundArgb, 22f, true).apply { textAlign = Paint.Align.RIGHT }
                    val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG)
                    auditStats.forEachIndexed { idx, (lbl, vStr, col) ->
                        val cy = bodyTop + stepY * (idx + 0.5f)
                        dotPaint.color = col
                        canvas.drawCircle(innerL + 5f, cy - 2f, 4.5f, dotPaint)
                        canvas.drawText(lbl, innerL + 16f, cy + 5f, lblPaint)
                        canvas.drawText(vStr, innerR, cy + 6f, valPaint)
                    }
                } else if (isCompactW) {
                    // 半幅(1/2)：2×2 微卡片网格，按真实可用高度自适应铺满，彻底根治 3560 压住未采纳与底部大片留白！
                    val gapX = 10f
                    val gapY = 10f
                    val tileW = (innerW - gapX) / 2f
                    val tileH = (availMetricsH - gapY) / 2f
                    val tileBg = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        color = withAlpha(palette.onBackgroundArgb, if (palette.isDark) 16 else 10)
                    }
                    val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG)
                    val lblSize = if (tileH < 68f) (tileH * 0.36f).coerceIn(14.5f, 18f) else (tileH * 0.21f).coerceIn(16f, 20f)
                    val valSize = if (tileH < 68f) (tileH * 0.44f).coerceIn(17.5f, 22f) else (tileH * 0.34f).coerceIn(22f, 36f)
                    val lblPaint = paintText(palette.onSurfaceMutedArgb, lblSize, false)
                    val valPaint = paintText(palette.onBackgroundArgb, valSize, true)
                    auditStats.forEachIndexed { idx, (lbl, vStr, col) ->
                        val c = idx % 2
                        val r = idx / 2
                        val tx = innerL + c * (tileW + gapX)
                        val ty = bodyTop + r * (tileH + gapY)
                        canvas.drawRoundRect(RectF(tx, ty, tx + tileW, ty + tileH), 14f, 14f, tileBg)
                        val pad = 12f
                        dotPaint.color = col
                        if (tileH < 68f) {
                            // 矮宽卡（如 16:9 三行）：单行左右排版（左圆点+标签，右对齐数值），彻底杜绝数字与标签重叠
                            val cy = ty + tileH * 0.5f
                            val rightValPaint = Paint(valPaint).apply { textAlign = Paint.Align.RIGHT }
                            val vW = rightValPaint.measureText(vStr)
                            val lblAvail = max(36f, tileW - pad * 2f - 14f - vW - 6f)
                            canvas.drawCircle(tx + pad + 4f, cy, 4f, dotPaint)
                            canvas.drawText(ellipsize(lbl, lblPaint, lblAvail), tx + pad + 14f, cy + lblSize * 0.35f, lblPaint)
                            canvas.drawText(vStr, tx + tileW - pad, cy + valSize * 0.35f, rightValPaint)
                        } else {
                            val labelY = ty + (tileH * 0.34f).coerceAtLeast(lblSize + 8f)
                            canvas.drawCircle(tx + pad + 4f, labelY - lblSize * 0.34f, 4.5f, dotPaint)
                            canvas.drawText(ellipsize(lbl, lblPaint, tileW - pad * 2f - 14f), tx + pad + 14f, labelY, lblPaint)
                            val valueY = min(ty + tileH - 10f, labelY + valSize + 10f)
                            canvas.drawText(ellipsize(vStr, valPaint, tileW - pad * 2f), tx + pad, valueY, valPaint)
                        }
                    }
                } else {
                    val gapX = 10f
                    val tileW = (innerW - gapX * 3f) / 4f
                    val tileH = min(availMetricsH, 120f).coerceAtLeast(36f)
                    val startY = bodyTop + ((availMetricsH - tileH) * 0.45f).coerceAtLeast(0f)
                    val tileBg = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        color = withAlpha(palette.onBackgroundArgb, if (palette.isDark) 15 else 9)
                    }
                    val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG)
                    val lblSize = if (tileH < 66f) (tileH * 0.28f).coerceIn(13.5f, 17f) else 20f
                    val valSize = if (tileH < 66f) (tileH * 0.40f).coerceIn(17.5f, 24f) else 32f
                    val lblPaint = paintText(palette.onSurfaceMutedArgb, lblSize, false)
                    val valPaint = paintText(palette.onBackgroundArgb, valSize, true)
                    auditStats.forEachIndexed { idx, (lbl, vStr, col) ->
                        val tx = innerL + idx * (tileW + gapX)
                        canvas.drawRoundRect(RectF(tx, startY, tx + tileW, startY + tileH), 12f, 12f, tileBg)
                        val pad = if (tileH < 66f) 10f else 14f
                        val labelY = startY + (tileH * 0.38f).coerceAtLeast(lblSize + 4f)
                        dotPaint.color = col
                        canvas.drawCircle(tx + pad + 4f, labelY - lblSize * 0.34f, if (tileH < 66f) 4f else 5f, dotPaint)
                        canvas.drawText(ellipsize(lbl, lblPaint, tileW - pad * 2f - 14f), tx + pad + 13f, labelY, lblPaint)
                        val valY = min(startY + tileH - 6f, labelY + valSize + if (tileH < 66f) 4f else 10f)
                        canvas.drawText(ellipsize(vStr, valPaint, tileW - pad * 2f), tx + pad, valY, valPaint)
                    }
                }
                if (audit.totalYunbei > 0) {
                    val ybPaint = paintText(palette.primaryArgb, if (isCompactW || isShortCard) 17.5f else 21f, true)
                    val ybText = if (isCompactW) {
                        "云贝奖励 +${formatGroupedInt(audit.totalYunbei)}"
                    } else {
                        "年度贡献云贝奖励 +${formatGroupedInt(audit.totalYunbei)}"
                    }
                    canvas.drawText(ellipsize(ybText, ybPaint, innerW), innerL, rect.bottom - 12f, ybPaint)
                }
            }

            AnnualShareBlockId.MILESTONES -> {
                val headY = rect.top + if (rect.height() < 210f) 40f else 48f
                canvas.drawText(ellipsize("年度里程碑印记", secTitle, innerW), innerL, headY, secTitle)
                val allItems = snapshot.milestones.take(3)
                val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = palette.primaryArgb }
                val spinePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = withAlpha(palette.primaryArgb, if (palette.isDark) 76 else 54)
                    strokeWidth = 3f
                    strokeCap = Paint.Cap.ROUND
                }
                if (allItems.isEmpty()) {
                    val emptyPaint = paintText(palette.onSurfaceMutedArgb, if (isCompactW) 19f else 24f, false)
                    canvas.drawText(
                        ellipsize("期待你在下一段音乐旅程里点亮首个里程碑", emptyPaint, innerW),
                        innerL,
                        headY + 56f,
                        emptyPaint,
                    )
                } else if (isCompactW) {
                    val startY = headY + if (rect.height() < 210f) 12f else 18f
                    val availH = max(60f, rect.bottom - 12f - startY)
                    val items = allItems
                    val gapY = if (availH < 130f) 5f else 8f
                    val cardH = ((availH - gapY * (items.size - 1)) / items.size.toFloat()).coerceAtLeast(24f)
                    val rowBg = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        color = withAlpha(palette.onBackgroundArgb, if (palette.isDark) 14 else 9)
                    }
                    val isUltraNarrowMs = innerW < 300f
                    val singleLinePill = cardH < 44f && innerW >= 300f
                    val titleSize = if (singleLinePill) {
                        (cardH * 0.48f).coerceIn(13.5f, 17f)
                    } else if (isUltraNarrowMs) {
                        (cardH * 0.30f).coerceIn(13.5f, 18f)
                    } else {
                        (cardH * 0.30f).coerceIn(15f, 21.5f)
                    }
                    val metricSize = if (singleLinePill) {
                        (cardH * 0.42f).coerceIn(12.5f, 15.5f)
                    } else if (isUltraNarrowMs) {
                        (cardH * 0.25f).coerceIn(12f, 16.5f)
                    } else {
                        (cardH * 0.25f).coerceIn(13.5f, 18.5f)
                    }
                    val badgeTitlePaint = paintText(palette.onBackgroundArgb, titleSize, bold = true)
                    val badgeMetricPaint = paintText(palette.primaryArgb, metricSize, bold = true)
                    val spineX = innerL + 10f
                    if (items.size >= 2) {
                        canvas.drawLine(
                            spineX,
                            startY + cardH * 0.5f,
                            spineX,
                            startY + (items.size - 1) * (cardH + gapY) + cardH * 0.5f,
                            spinePaint,
                        )
                    }
                    items.forEachIndexed { idx, ms ->
                        val top = startY + idx * (cardH + gapY)
                        val cy = top + cardH * 0.5f
                        canvas.drawCircle(spineX, cy, if (singleLinePill) 4.5f else 5.5f, dotPaint)
                        val cardL = spineX + 14f
                        val cardRect = RectF(cardL, top, innerR, top + cardH)
                        canvas.drawRoundRect(cardRect, if (singleLinePill) 9f else 12f, if (singleLinePill) 9f else 12f, rowBg)
                        val textMaxW = max(60f, cardRect.width() - 18f)
                        if (singleLinePill) {
                            val rightMetricPaint = Paint(badgeMetricPaint).apply { textAlign = Paint.Align.RIGHT }
                            val metricStr = ellipsize(ms.metricText, rightMetricPaint, textMaxW * 0.48f)
                            val mW = rightMetricPaint.measureText(metricStr)
                            val tAvail = max(48f, textMaxW - mW - 8f)
                            canvas.drawText(ellipsize(ms.title, badgeTitlePaint, tAvail), cardL + 9f, cy + titleSize * 0.35f, badgeTitlePaint)
                            canvas.drawText(metricStr, cardRect.right - 9f, cy + metricSize * 0.35f, rightMetricPaint)
                        } else {
                            val needsWrap = badgeTitlePaint.measureText(ms.title) > textMaxW && cardH >= 60f
                            if (needsWrap) {
                                val lineH = titleSize * 1.22f
                                val titleEndY = drawWrappedText(
                                    canvas = canvas,
                                    text = ms.title,
                                    x = cardL + 9f,
                                    startY = top + 7f,
                                    maxWidth = textMaxW,
                                    paint = badgeTitlePaint,
                                    lineHeight = lineH,
                                    maxLines = 2,
                                )
                                val metricY = (titleEndY + metricSize + 4f).coerceAtMost(top + cardH - 6f)
                                canvas.drawText(
                                    ellipsize(ms.metricText, badgeMetricPaint, textMaxW),
                                    cardL + 9f,
                                    metricY,
                                    badgeMetricPaint,
                                )
                            } else {
                                val titleY = (cy - 2f).coerceAtLeast(top + titleSize + 2f)
                                val metricY = (cy + metricSize + 2f).coerceAtMost(top + cardH - 4f)
                                canvas.drawText(
                                    ellipsize(ms.title, badgeTitlePaint, textMaxW),
                                    cardL + 9f,
                                    titleY,
                                    badgeTitlePaint,
                                )
                                canvas.drawText(
                                    ellipsize(ms.metricText, badgeMetricPaint, textMaxW),
                                    cardL + 9f,
                                    metricY,
                                    badgeMetricPaint,
                                )
                            }
                        }
                    }
                } else {
                    val startY = headY + if (rect.height() < 210f) 14f else 22f
                    val availH = max(60f, rect.bottom - 14f - startY)
                    val items = allItems
                    val gapY = if (availH < 135f) 6f else 10f
                    val cardH = ((availH - gapY * (items.size - 1)) / items.size.toFloat()).coerceIn(28f, 76f)
                    val totalH = items.size * cardH + (items.size - 1) * gapY
                    val baseTop = startY + ((availH - totalH) * 0.45f).coerceAtLeast(0f)
                    val rowBg = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        color = withAlpha(palette.onBackgroundArgb, if (palette.isDark) 14 else 9)
                    }
                    val tSize = if (cardH < 44f) (cardH * 0.48f).coerceIn(15f, 21f) else 25f
                    val mSize = if (cardH < 44f) (cardH * 0.44f).coerceIn(14f, 19f) else 23f
                    val badgeTitlePaint = paintText(palette.onBackgroundArgb, tSize, bold = true)
                    val badgeMetricPaint = paintText(palette.primaryArgb, mSize, bold = true).apply {
                        textAlign = Paint.Align.RIGHT
                    }
                    val spineX = innerL + 12f
                    if (items.size >= 2) {
                        canvas.drawLine(
                            spineX,
                            baseTop + cardH * 0.5f,
                            spineX,
                            baseTop + (items.size - 1) * (cardH + gapY) + cardH * 0.5f,
                            spinePaint,
                        )
                    }
                    items.forEachIndexed { idx, ms ->
                        val top = baseTop + idx * (cardH + gapY)
                        val cy = top + cardH * 0.5f
                        canvas.drawCircle(spineX, cy, 7f, dotPaint)
                        val cardL = spineX + 20f
                        val cardRect = RectF(cardL, top, innerR, top + cardH)
                        canvas.drawRoundRect(cardRect, 14f, 14f, rowBg)
                        val metricStr = ellipsize(ms.metricText, badgeMetricPaint, cardRect.width() * 0.44f)
                        val metricW = badgeMetricPaint.measureText(metricStr)
                        val titleAvailW = max(80f, cardRect.width() - 32f - metricW - 14f)
                        val baseY = cy + badgeTitlePaint.textSize * 0.34f
                        canvas.drawText(ellipsize(ms.title, badgeTitlePaint, titleAvailW), cardL + 16f, baseY, badgeTitlePaint)
                        canvas.drawText(metricStr, innerR - 16f, baseY, badgeMetricPaint)
                    }
                }
            }

            AnnualShareBlockId.POINTS_JOURNEY -> {
                val pts = snapshot.points
                val isNarrow = innerW < 560f
                val isShort = rect.height() < 220f
                val isHuge = pts.earnedPoints >= 1_000_000 || pts.spentPoints >= 1_000_000 || kotlin.math.abs(pts.netPoints) >= 1_000_000
                val headY = rect.top + if (isShort) 40f else 48f
                canvas.drawText(ellipsize("年度积分流水", secTitle, innerW), innerL, headY, secTitle)
                val earnedText = "+${formatGroupedInt(pts.earnedPoints)}"
                val spentText = "-${formatGroupedInt(pts.spentPoints)}"
                val netPrefix = if (pts.netPoints >= 0) "+" else "-"
                val netText = "$netPrefix${formatGroupedInt(kotlin.math.abs(pts.netPoints))}"
                val hasMonthlyBarsData = pts.monthlyEarned.any { it > 0 } || pts.monthlySpent.any { it > 0 }
                val rowY = headY + if (isShort) 28f else 34f
                val metricsBottomY: Float
                val probeValPaint = paintText(palette.onBackgroundArgb, 28f, true)
                val halfColW = (innerW - 14f) / 2f
                val needStackedLedger = innerW < 340f || (isNarrow && isHuge) ||
                    max(probeValPaint.measureText(earnedText), probeValPaint.measureText(spentText)) > halfColW - 6f

                if (isShort && innerW >= 340f) {
                    // 矮宽卡（如 16:9 三行）：三指标单行水平 3 列排布，彻底消除底部「年度净增」与页脚被裁切的问题
                    val colW = innerW / 3f
                    drawMetricColumn(canvas, innerL, rowY, "年度获得", earnedText, palette, colW - 8f)
                    drawMetricColumn(canvas, innerL + colW, rowY, "年度消耗", spentText, palette, colW - 8f)
                    drawMetricColumn(canvas, innerL + colW * 2f, rowY, "年度净增", netText, palette, colW - 8f)
                    metricsBottomY = rowY + 48f
                } else if (needStackedLedger && isNarrow) {
                    val isTightW = innerW < 250f
                    val lblPaint = paintText(palette.onSurfaceMutedArgb, if (isTightW || isShort) 16.5f else 19f, false)
                    val baseValSize = if (isTightW || isShort) 20f else 24.5f
                    val valRightPaint = paintText(palette.onBackgroundArgb, baseValSize, true).apply {
                        textAlign = Paint.Align.RIGHT
                    }
                    val rows = listOf(
                        (if (isTightW) "获得" else "年度获得") to earnedText,
                        (if (isTightW) "消耗" else "年度消耗") to spentText,
                        (if (isTightW) "净增" else "年度净增") to netText,
                    )
                    // 物理防重叠：动态确保最宽标签 + 最宽数字 + 12px 间距 <= innerW
                    val maxLblW = rows.maxOf { lblPaint.measureText(it.first) }
                    val maxValW = rows.maxOf { valRightPaint.measureText(it.second) }
                    if (maxLblW + maxValW + 12f > innerW && maxValW > 1f) {
                        val fitRatio = ((innerW - maxLblW - 12f).coerceAtLeast(60f)) / maxValW
                        valRightPaint.textSize = (baseValSize * fitRatio).coerceIn(15.5f, baseValSize)
                    }
                    val reserveFooter = if (isShort) 42f else 54f
                    val availLedgerH = max(68f, rect.bottom - reserveFooter - rowY)
                    val rowStep = (availLedgerH / 3f).coerceIn(24f, 42f)
                    rows.forEachIndexed { rIdx, (lbl, vStr) ->
                        val baseline = rowY + 6f + rIdx * rowStep
                        canvas.drawText(lbl, innerL, baseline, lblPaint)
                        canvas.drawText(vStr, innerR, baseline, valRightPaint)
                    }
                    metricsBottomY = rowY + 6f + (rows.size - 1) * rowStep + 14f
                } else if (isNarrow || isHuge) {
                    // 半幅(1/2)：保证第 1 行与第 2 行间距 >= 72px，物理杜绝 +234,067 撞到「年度净增」！
                    drawMetricColumn(canvas, innerL, rowY, "年度获得", earnedText, palette, halfColW)
                    drawMetricColumn(canvas, innerL + halfColW + 14f, rowY, "年度消耗", spentText, palette, halfColW)
                    val row2Gap = max(68f, min(86f, (rect.bottom - 56f - rowY) * 0.44f))
                    val row2Y = rowY + row2Gap
                    drawMetricColumn(canvas, innerL, row2Y, "年度净增", netText, palette, innerW)
                    metricsBottomY = row2Y + 52f
                } else {
                    val colW = innerW / 3f
                    drawMetricColumn(canvas, innerL, rowY, "年度获得", earnedText, palette, colW - 10f)
                    drawMetricColumn(canvas, innerL + colW, rowY, "年度消耗", spentText, palette, colW - 10f)
                    drawMetricColumn(canvas, innerL + colW * 2f, rowY, "年度净增", netText, palette, colW - 10f)
                    metricsBottomY = rowY + 56f
                }

                // 精简但零信息丢失的摘要文案（自动缩放字号或折行，彻底消除末尾 `...` 截断与正文重叠）
                val metaParts = ArrayList<String>(4)
                metaParts.add("${formatGroupedInt(pts.recordCount)} 笔")
                if (pts.peakMonth > 0 && pts.peakMonthEarned > 0) {
                    metaParts.add("峰值 ${pts.peakMonth}月 +${formatGroupedInt(pts.peakMonthEarned)}")
                }
                if (pts.benefitEventCount > 0) {
                    metaParts.add("权益 ${formatGroupedInt(pts.benefitEventCount)} 次")
                }
                if (snapshot.audit.totalYunbei > 0) {
                    metaParts.add("云贝 +${formatGroupedInt(snapshot.audit.totalYunbei)}")
                }
                val metaText = metaParts.joinToString(" · ")
                val baseMetaSize = if (isNarrow) 15.5f else 18f
                val peakPaint = paintText(palette.onSurfaceMutedArgb, baseMetaSize, false)
                if (!isNarrow && peakPaint.measureText(metaText) > innerW) {
                    val scaled = (baseMetaSize * (innerW / peakPaint.measureText(metaText))).coerceAtLeast(15f)
                    peakPaint.textSize = scaled
                }
                val metaLinesNeeded = AnnualShareCardLayoutEngine.estimateWrappedLines(metaText, innerW, peakPaint.textSize, maxLines = 2)
                val footerLineH = peakPaint.textSize * 1.24f
                val footerBottomPad = 12f
                val footerBlockH = metaLinesNeeded * footerLineH + footerBottomPad
                val chartRoomH = rect.bottom - footerBlockH - (metricsBottomY + 6f)
                val footerStartY = if (hasMonthlyBarsData && chartRoomH >= 68f) {
                    val chartBounds = RectF(innerL, metricsBottomY + 4f, innerR, rect.bottom - footerBlockH - 6f)
                    drawPointsMonthlyBars(canvas, chartBounds, snapshot, palette, progress = 1f)
                    rect.bottom - footerBlockH
                } else {
                    max(metricsBottomY + 6f, rect.bottom - footerBlockH)
                }

                if (metaText.isNotEmpty() && footerStartY + footerLineH * 0.8f <= rect.bottom - 4f) {
                    val maxFooterLines = if (rect.bottom - footerStartY - 6f >= footerLineH * 1.85f) 2 else 1
                    drawWrappedText(
                        canvas = canvas,
                        text = metaText,
                        x = innerL,
                        startY = footerStartY,
                        maxWidth = innerW,
                        paint = peakPaint,
                        lineHeight = footerLineH,
                        maxLines = maxFooterLines,
                    )
                }
            }

            AnnualShareBlockId.WORK_WALL -> {
                AnnualShareExtensionsRenderer.drawWorkWallBlock(
                    canvas = canvas,
                    rect = rect,
                    subPageIndex = placement.subPageIndex,
                    snapshot = snapshot,
                    palette = palette,
                    options = options,
                    imageMap = imageMap,
                )
            }

            AnnualShareBlockId.ANNUAL_REJECTION_INSIGHTS -> {
                AnnualShareExtensionsRenderer.drawRejectionInsightsBlock(
                    canvas = canvas,
                    rect = rect,
                    snapshot = snapshot,
                    palette = palette,
                    options = options,
                    resolvedBlocks = resolvedBlocks,
                )
            }
        }
        } finally {
            canvas.restoreToCount(clipSave)
        }
    }

    private fun drawRoundedCoverThumb(
        canvas: Canvas,
        dest: RectF,
        corner: Float,
        bitmap: Bitmap?,
        isAlbum: Boolean,
        palette: AnnualShareCardPalette,
    ) {
        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = blendArgb(palette.surfaceElevatedArgb, palette.primaryArgb, 0.16f)
        }
        canvas.drawRoundRect(dest, corner, corner, bgPaint)
        if (bitmap != null && !bitmap.isRecycled && bitmap.width > 0 && bitmap.height > 0) {
            val clipPath = Path().apply { addRoundRect(dest, corner, corner, Path.Direction.CW) }
            val src = centerCropSrcRect(bitmap.width, bitmap.height, dest.width(), dest.height())
            val bmpPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
            val save = canvas.save()
            canvas.clipPath(clipPath)
            canvas.drawBitmap(bitmap, src, dest, bmpPaint)
            canvas.restoreToCount(save)
        } else {
            val cx = dest.centerX()
            val cy = dest.centerY()
            val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = 2.4f
                color = withAlpha(palette.primaryArgb, 165)
            }
            canvas.drawCircle(cx, cy, dest.width() * (if (isAlbum) 0.30f else 0.24f), ringPaint)
            val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = palette.primaryArgb }
            canvas.drawCircle(cx, cy, dest.width() * 0.09f, dotPaint)
        }
        val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 1.5f
            color = withAlpha(palette.onBackgroundArgb, if (palette.isDark) 34 else 24)
        }
        canvas.drawRoundRect(dest, corner, corner, strokePaint)
    }

    private fun drawCircularAvatar(
        canvas: Canvas,
        cx: Float,
        cy: Float,
        radius: Float,
        bitmap: Bitmap?,
        label: String,
        palette: AnnualShareCardPalette,
    ) {
        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = blendArgb(palette.surfaceElevatedArgb, palette.primaryArgb, 0.22f)
        }
        canvas.drawCircle(cx, cy, radius, bgPaint)
        if (bitmap != null && !bitmap.isRecycled && bitmap.width > 0 && bitmap.height > 0) {
            val dest = RectF(cx - radius, cy - radius, cx + radius, cy + radius)
            val clipPath = Path().apply { addCircle(cx, cy, radius, Path.Direction.CW) }
            val src = centerCropSrcRect(bitmap.width, bitmap.height, dest.width(), dest.height())
            val bmpPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
            val save = canvas.save()
            canvas.clipPath(clipPath)
            canvas.drawBitmap(bitmap, src, dest, bmpPaint)
            canvas.restoreToCount(save)
        } else {
            val initial = label.trim().firstOrNull()?.uppercaseChar()?.toString() ?: "♪"
            val txtPaint = paintText(palette.primaryArgb, radius * 0.95f, bold = true).apply {
                textAlign = Paint.Align.CENTER
            }
            val fm = txtPaint.fontMetrics
            val baseline = cy - (fm.ascent + fm.descent) * 0.5f
            canvas.drawText(initial, cx, baseline, txtPaint)
        }
        val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 1.5f
            color = withAlpha(palette.primaryArgb, 110)
        }
        canvas.drawCircle(cx, cy, radius, strokePaint)
    }

    private fun centerCropSrcRect(srcW: Int, srcH: Int, dstW: Float, dstH: Float): Rect {
        val dstRatio = if (dstH > 0f) dstW / dstH else 1f
        val srcRatio = srcW.toFloat() / max(1, srcH).toFloat()
        return if (srcRatio > dstRatio) {
            val cropW = (srcH * dstRatio).roundToInt().coerceIn(1, srcW)
            val left = (srcW - cropW) / 2
            Rect(left, 0, left + cropW, srcH)
        } else {
            val cropH = (srcW / max(0.01f, dstRatio)).roundToInt().coerceIn(1, srcH)
            val top = (srcH - cropH) / 2
            Rect(0, top, srcW, top + cropH)
        }
    }

    private fun drawDebugLayoutBounds(
        canvas: Canvas,
        page: AnnualShareCardLayoutEngine.CardPageLayout,
    ) {
        val usablePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 3f
            color = Color.argb(200, 0, 200, 120)
            pathEffect = DashPathEffect(floatArrayOf(10f, 8f), 0f)
        }
        canvas.drawRect(page.margin, page.usableTop, page.designWidth - page.margin, page.usableBottom, usablePaint)
        val blockPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 2.5f
            color = Color.argb(210, 255, 80, 120)
        }
        for (b in page.blocks) {
            canvas.drawRect(b.rect.left, b.rect.top, b.rect.right, b.rect.bottom, blockPaint)
        }
        val pct = String.format(Locale.ROOT, "%.1f%%", page.bottomBlankRatio * 100f)
        val tag = "DEBUG bottomBlank=$pct sparse=${page.isCenteredSparse} p=${page.pageIndex + 1}/${page.pageCount}"
        val bg = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(190, 0, 0, 0) }
        val tp = paintText(Color.WHITE, 22f, true)
        val tw = tp.measureText(tag)
        canvas.drawRect(page.margin, 14f, page.margin + tw + 24f, 52f, bg)
        canvas.drawText(tag, page.margin + 12f, 40f, tp)
    }

    // ------------------------------------------------------------------
    // 公共绘制工具
    // ------------------------------------------------------------------

    private fun drawHeaderTag(
        canvas: Canvas,
        x: Float,
        y: Float,
        snapshot: AnnualReportSnapshot,
        palette: AnnualShareCardPalette,
        pageIndex: Int = 0,
        pageCount: Int = 1,
    ): Float {
        val pillText = "${snapshot.year} 年度共建报告"
        val pillPaint = paintText(palette.primaryArgb, 25f, bold = true)
        val tw = pillPaint.measureText(pillText)
        val rect = RectF(x, y, x + tw + 46f, y + 54f)
        val bg = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = withAlpha(palette.primaryArgb, if (palette.isDark) 48 else 28)
        }
        canvas.drawRoundRect(rect, 27f, 27f, bg)
        canvas.drawText(pillText, x + 23f, y + 36f, pillPaint)

        val zone = runCatching { ZoneId.of(snapshot.zoneId) }.getOrDefault(ZoneId.systemDefault())
        val stamp = if (snapshot.isFinalEdition) {
            "${snapshot.year} 终版"
        } else {
            val formatted = Instant.ofEpochMilli(snapshot.generatedAtMillis)
                .atZone(zone)
                .format(DateTimeFormatter.ofPattern("MM-dd HH:mm", Locale.CHINA))
            "截至 $formatted"
        }
        val suffix = if (pageCount > 1) " · ${pageIndex + 1}/$pageCount" else ""
        val stampPaint = paintText(palette.onSurfaceMutedArgb, 23f, bold = false)
        val availStampW = max(80f, 1080f - x - (rect.right + 20f))
        canvas.drawText(ellipsize("$stamp$suffix", stampPaint, availStampW), rect.right + 20f, y + 35f, stampPaint)
        return rect.bottom
    }

    private fun drawGlassCard(
        canvas: Canvas,
        rect: RectF,
        radius: Float,
        palette: AnnualShareCardPalette,
    ) {
        // Round 5：静谧杂志级微层级分区，去除过重描边与强卡片割裂感，靠留白与柔和色调关系自然分区
        val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = withAlpha(palette.surfaceArgb, if (palette.isDark) 152 else 196)
        }
        canvas.drawRoundRect(rect, radius, radius, fill)
        val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 1f
            color = withAlpha(palette.onBackgroundArgb, if (palette.isDark) 14 else 11)
        }
        canvas.drawRoundRect(rect, radius, radius, stroke)
    }

    private fun drawMetricColumn(
        canvas: Canvas,
        x: Float,
        y: Float,
        label: String,
        value: String,
        palette: AnnualShareCardPalette,
        maxWidth: Float = 260f,
        compact: Boolean = false,
    ) {
        val baseLabelSize = if (compact) {
            if (maxWidth < 170f) 15.5f else 17.5f
        } else {
            if (maxWidth < 170f) 18f else 22f
        }
        val labelPaint = paintText(palette.onSurfaceMutedArgb, baseLabelSize, bold = false)
        val rawLabelW = labelPaint.measureText(label)
        if (rawLabelW > maxWidth && rawLabelW > 1f) {
            labelPaint.textSize = (labelPaint.textSize * (maxWidth / rawLabelW)).coerceAtLeast(13.5f)
        }
        val baseValueSize = if (compact) {
            if (maxWidth < 170f) 22f else 25.5f
        } else {
            if (maxWidth < 170f) 28f else 34f
        }
        val valuePaint = paintText(palette.onBackgroundArgb, baseValueSize, bold = true)
        val rawValW = valuePaint.measureText(value)
        if (rawValW > maxWidth && rawValW > 1f) {
            valuePaint.textSize = (valuePaint.textSize * (maxWidth / rawValW)).coerceAtLeast(16.5f)
        }
        canvas.drawText(ellipsize(label, labelPaint, maxWidth), x, y, labelPaint)
        val valGap = if (compact) max(24f, valuePaint.textSize * 1.15f) else max(32f, valuePaint.textSize * 1.25f)
        canvas.drawText(ellipsize(value, valuePaint, maxWidth), x, y + valGap, valuePaint)
    }

    private fun drawFooter(
        canvas: Canvas,
        w: Float,
        h: Float,
        margin: Float,
        snapshot: AnnualReportSnapshot,
        palette: AnnualShareCardPalette,
        options: AnnualShareOptions,
        pageIndex: Int = 0,
        pageCount: Int = 1,
    ) {
        val lineY = h - 116f
        val divider = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = withAlpha(palette.onBackgroundArgb, 26)
            strokeWidth = 2f
        }
        canvas.drawLine(margin, lineY, w - margin, lineY, divider)

        canvas.drawText("Tune Wikite", margin, lineY + 44f, paintText(palette.onBackgroundArgb, 27f, true))
        val pageSuffix = if (pageCount > 1) " · 第 ${pageIndex + 1}/$pageCount 张" else ""
        canvas.drawText("网易云曲库共建 · ${snapshot.year} 年度记忆$pageSuffix", margin, lineY + 76f, paintText(palette.onSurfaceMutedArgb, 21f, false))

        val handle = if (options.includeNickname && snapshot.nickname.isNotEmpty()) {
            snapshot.nickname
        } else {
            "云小编"
        }
        val handlePaint = paintText(palette.onSurfaceMutedArgb, 24f, bold = true).apply { textAlign = Paint.Align.RIGHT }
        canvas.drawText(ellipsize(handle, handlePaint, w * 0.36f), w - margin, lineY + 56f, handlePaint)
    }

    private fun heatLevelColor(count: Int, maxCount: Int, palette: AnnualShareCardPalette): Int {
        if (count <= 0) {
            return withAlpha(palette.onBackgroundArgb, if (palette.isDark) 22 else 18)
        }
        val ratio = count.toFloat() / max(1, maxCount).toFloat()
        val alpha = when {
            ratio <= 0.25f -> if (palette.isDark) 90 else 82
            ratio <= 0.50f -> if (palette.isDark) 145 else 135
            ratio <= 0.78f -> if (palette.isDark) 202 else 192
            else -> 255
        }
        return withAlpha(palette.primaryArgb, alpha)
    }

    internal data class DomainDisplayEntry(
        val type: Int,
        val label: String,
        val count: Int,
        val share: Float,
        val isAggregatedOther: Boolean = false,
    )

    internal data class DomainDisplayPlan(
        val entries: List<DomainDisplayEntry>,
        val knownDomainCount: Int,
        val knownTotalCount: Int,
        val uncategorizedCount: Int,
        val totalDenominator: Int,
        val hasOmittedKnownFolded: Boolean,
        val headerSubtitle: String,
    )

    /**
     * 统一解析「贡献领域分布」展示条目：
     * - 严格以 [AnnualReportSnapshot.typeDistribution] 中已知领域（type != 0 且 count > 0）为准，保持原降序排序与总贡献分母口径；
     * - 默认完整展示全部 6 个方向，禁止静默截断；仅当调用方显式受限于更小槽位时，才将尾部类别动态汇总为「其他」并在副标题明示。
     */
    internal fun resolveDomainDisplayPlan(
        snapshot: AnnualReportSnapshot,
        maxVisibleSlots: Int = 6,
        compactSubtitle: Boolean = false,
    ): DomainDisplayPlan {
        val knownAll = snapshot.typeDistribution.filter { it.type != 0 && it.count > 0 }
        val knownTotal = knownAll.sumOf { it.count }
        val uncategorizedCount = snapshot.typeDistribution
            .filter { it.type == 0 && it.count > 0 }
            .sumOf { it.count }
        val totalDenom = snapshot.totalContributions.coerceAtLeast(knownTotal + uncategorizedCount)
        val safeSlots = maxVisibleSlots.coerceAtLeast(1)

        val entries: List<DomainDisplayEntry>
        val folded: Boolean
        if (knownAll.size <= safeSlots) {
            entries = knownAll.map { stat ->
                DomainDisplayEntry(
                    type = stat.type,
                    label = AnnualReportAggregator.typeDisplayName(stat.type),
                    count = stat.count,
                    share = stat.share,
                    isAggregatedOther = false,
                )
            }
            folded = false
        } else if (safeSlots == 1) {
            val sumCount = knownAll.sumOf { it.count }
            entries = listOf(
                DomainDisplayEntry(
                    type = -1,
                    label = "其他",
                    count = sumCount,
                    share = if (totalDenom > 0) sumCount.toFloat() / totalDenom else 0f,
                    isAggregatedOther = true,
                ),
            )
            folded = true
        } else {
            val head = knownAll.take(safeSlots - 1)
            val tail = knownAll.drop(safeSlots - 1)
            val tailCount = tail.sumOf { it.count }
            entries = buildList(safeSlots) {
                for (stat in head) {
                    add(
                        DomainDisplayEntry(
                            type = stat.type,
                            label = AnnualReportAggregator.typeDisplayName(stat.type),
                            count = stat.count,
                            share = stat.share,
                            isAggregatedOther = false,
                        ),
                    )
                }
                add(
                    DomainDisplayEntry(
                        type = -1,
                        label = "其他 (${tail.size}类)",
                        count = tailCount,
                        share = if (totalDenom > 0) tailCount.toFloat() / totalDenom else 0f,
                        isAggregatedOther = true,
                    ),
                )
            }
            folded = true
        }

        val knownCount = knownAll.size
        val subtitle = when {
            folded -> if (compactSubtitle) {
                "主要方向 · 含其余汇总"
            } else {
                "主要方向 · 其余类别合计（共 $knownCount 个方向）"
            }
            uncategorizedCount > 0 -> if (compactSubtitle) {
                "$knownCount 个方向 · 另含其他 $uncategorizedCount"
            } else {
                "$knownCount 个方向 · 另含其他 $uncategorizedCount 条"
            }
            else -> "$knownCount 个方向"
        }

        return DomainDisplayPlan(
            entries = entries,
            knownDomainCount = knownCount,
            knownTotalCount = knownTotal,
            uncategorizedCount = uncategorizedCount,
            totalDenominator = totalDenom,
            hasOmittedKnownFolded = folded,
            headerSubtitle = subtitle,
        )
    }

    /**
     * Round 7.2.1：针对 9:16 窄幅（1/3 宽，innerW < 340f）提供独立短标题与短副标题，
     * 确保标题与副标题在同一行内完整可读、零裁切、不挤压 2×3 领域网格，且不改变 3:2 / 16:9 等其余画幅文案。
     */
    internal fun resolveDomainHeaderCopy(
        plan: DomainDisplayPlan,
        innerWidth: Float,
    ): Pair<String, String> {
        if (innerWidth < 340f) {
            val shortSub = when {
                plan.hasOmittedKnownFolded -> "主要方向"
                plan.uncategorizedCount > 0 -> "${plan.knownDomainCount}类 · 其他${plan.uncategorizedCount}"
                else -> "${plan.knownDomainCount}类"
            }
            return "贡献领域" to shortSub
        }
        return "贡献领域分布" to plan.headerSubtitle
    }

    /**
     * 预览（[AnnualShareStudioV3]）与离线导出（[AnnualReportShareExporter]）共享的不可变领域标题展示计划。
     */
    internal fun resolveDomainHeaderCopyPlan(
        snapshot: AnnualReportSnapshot,
        innerWidth: Float,
        isCompactW: Boolean,
        maxVisibleSlots: Int = 6,
    ): DomainHeaderCopyPlan {
        val displayPlan = resolveDomainDisplayPlan(
            snapshot = snapshot,
            maxVisibleSlots = maxVisibleSlots,
            compactSubtitle = isCompactW || innerWidth < 420f,
        )
        val (title, subtitle) = resolveDomainHeaderCopy(displayPlan, innerWidth)
        return DomainHeaderCopyPlan(
            title = title,
            subtitle = subtitle,
            isNarrowMode = innerWidth < 340f,
            displayPlan = displayPlan,
        )
    }

    fun domainPaletteColors(palette: AnnualShareCardPalette): IntArray {
        // 若莫奈主题下 secondary 与 tertiary 色相过近，自动替换为更高辨识度的冷暖区分色
        val sec = palette.secondaryArgb
        val ter = if (colorDistance(sec, palette.tertiaryArgb) < 95) {
            if (palette.isDark) 0xFF64B5F6.toInt() else 0xFF2E6DD8.toInt()
        } else {
            palette.tertiaryArgb
        }
        val extra = if (palette.isDark) 0xFFB388FF.toInt() else 0xFF7B4CC9.toInt()
        return intArrayOf(
            palette.primaryArgb,
            ter,
            palette.successArgb,
            palette.warningArgb,
            extra,
            sec,
        )
    }

    private fun colorDistance(a: Int, b: Int): Int =
        abs(Color.red(a) - Color.red(b)) +
            abs(Color.green(a) - Color.green(b)) +
            abs(Color.blue(a) - Color.blue(b))

    private fun paintText(argb: Int, sizePx: Float, bold: Boolean): Paint =
        Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG or Paint.LINEAR_TEXT_FLAG).apply {
            color = argb
            textSize = sizePx
            typeface = Typeface.create(Typeface.DEFAULT, if (bold) Typeface.BOLD else Typeface.NORMAL)
            hinting = Paint.HINTING_OFF
        }

    private fun formatGroupedInt(value: Int): String =
        java.text.NumberFormat.getIntegerInstance(java.util.Locale.US).format(value)

    private fun drawWrappedText(
        canvas: Canvas,
        text: String,
        x: Float,
        startY: Float,
        maxWidth: Float,
        paint: Paint,
        lineHeight: Float,
        maxLines: Int = 3,
    ): Float {
        if (text.isEmpty()) return startY
        var y = startY + paint.textSize * 0.85f
        var start = 0
        var line = 0
        while (start < text.length && line < maxLines) {
            var count = paint.breakText(text, start, text.length, true, maxWidth, null)
            if (count <= 0) break
            // 防止孤立单字换行（如「卡」独占第二行）：若下一行仅剩 1~2 个字符且当前行足够宽，前移 1~2 字均衡换行
            val remaining = text.length - (start + count)
            if (line < maxLines - 1 && remaining in 1..2 && count >= 5) {
                val shift = (3 - remaining).coerceAtMost(count - 3)
                if (shift > 0) {
                    count -= shift
                }
            }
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

    private fun ellipsize(text: String, paint: Paint, maxWidth: Float): String {
        if (paint.measureText(text) <= maxWidth) return text
        val count = paint.breakText(text, true, max(1f, maxWidth - paint.measureText("…")), null)
        return if (count > 0) text.substring(0, count) + "…" else "…"
    }

    private fun withAlpha(argb: Int, alpha: Int): Int =
        Color.argb(alpha.coerceIn(0, 255), Color.red(argb), Color.green(argb), Color.blue(argb))

    private fun blendArgb(from: Int, to: Int, ratio: Float): Int {
        val t = ratio.coerceIn(0f, 1f)
        val r = (Color.red(from) * (1f - t) + Color.red(to) * t).roundToInt()
        val g = (Color.green(from) * (1f - t) + Color.green(to) * t).roundToInt()
        val b = (Color.blue(from) * (1f - t) + Color.blue(to) * t).roundToInt()
        return Color.rgb(r, g, b)
    }
}
