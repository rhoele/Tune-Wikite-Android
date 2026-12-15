package com.auramusic.wiki.classic.coui

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** 与 COUI 2.1.0 `TopAppBarGlowDefaults.BlurRadiusPx` 一致的基准像素半径（保留供既有单测契约）。 */
internal const val SHEET_GLOW_BASE_RADIUS_PX = 30f

/** 与 COUI 2.1.0 `DialogDefaults.ScrollFadeLength`（32.dp）对齐的抽屉列表上下渐隐默认高度。 */
internal val SHEET_SCROLL_FADE_LENGTH: Dp = 28.dp

/**
 * 纯函数：根据滚动能力与滚动偏移计算抽屉边缘渐隐/淡出归一化强度（0f..1f）。
 *
 * - 当列表已处于最顶/最底（`canScroll == false`）时恒为 `0f`，绝不压挡首项或末项；
 * - 有滚动余量时按 `offsetPx / thresholdPx` 平滑渐显，滚动超过阈值后锁定 `1f`。
 */
internal fun sheetEdgeBlurAlpha(
    canScroll: Boolean,
    offsetPx: Int,
    thresholdPx: Float,
): Float {
    if (!canScroll) return 0f
    val safeThreshold = thresholdPx.coerceAtLeast(1f)
    if (offsetPx <= 0) return 1f
    return (offsetPx.toFloat() / safeThreshold).coerceIn(0f, 1f)
}

/**
 * 纯函数：计算抽屉顶/底渐进规格（保留纯数学契约供既有单测覆盖）。
 */
internal data class SheetProgressiveSpec(
    val blurRadiusPx: Float,
    val blurRadiusDp: Float,
    val fadePeakAlpha: Float,
    val midStopAlpha: Float,
)

internal fun computeSheetProgressiveSpec(
    hasBackdrop: Boolean,
    isDark: Boolean,
    blurStrengthScale: Float,
    baseBlurRadiusPx: Float = SHEET_GLOW_BASE_RADIUS_PX,
    density: Float = 1f,
    hasGlassFill: Boolean = false,
): SheetProgressiveSpec {
    val safeDensity = density.coerceAtLeast(0.5f)
    val radiusPx = (baseBlurRadiusPx.coerceAtLeast(8f) * blurStrengthScale.coerceAtLeast(0.25f))
        .coerceAtLeast(8f)
    val radiusDp = (radiusPx / safeDensity).coerceAtLeast(2f)
    val peak = when {
        hasBackdrop && hasGlassFill -> if (isDark) 0.16f else 0.30f
        hasBackdrop -> if (isDark) 0.40f else 0.92f
        else -> if (isDark) 0.78f else 0.86f
    }
    val mid = when {
        hasBackdrop && !hasGlassFill && !isDark -> 0.65f
        else -> peak * 0.42f
    }
    return SheetProgressiveSpec(
        blurRadiusPx = radiusPx,
        blurRadiusDp = radiusDp,
        fadePeakAlpha = peak,
        midStopAlpha = mid,
    )
}

/**
 * COUI 2.1.0 原生 `DialogScrollFadingEdgeKt.dialogFadingEdges` 同源抽屉列表边缘渐隐（`LazyListState` 版，r46）：
 * - 使用 `CompositingStrategy.Offscreen` + `BlendMode.DstIn` 纯透明度羽化，而非在抽屉内叠加额外模糊层；
 * - 零色偏、零额外 `LayerBackdrop` GPU 模糊开销，天然无缝融入实时毛玻璃抽屉与音频双色氛围光背景；
 * - 到达顶部或底部时对应方向渐隐高度平滑归零，首尾条目 100% 清晰无截断。
 */
internal fun Modifier.couiSheetFadingEdges(
    listState: LazyListState,
    fadeLength: Dp = SHEET_SCROLL_FADE_LENGTH,
    topEnabled: Boolean = true,
    bottomEnabled: Boolean = true,
): Modifier = this
    .graphicsLayer {
        val active = (topEnabled && listState.canScrollBackward) ||
            (bottomEnabled && listState.canScrollForward)
        compositingStrategy = if (active) CompositingStrategy.Offscreen else CompositingStrategy.Auto
    }
    .drawWithContent {
        drawContent()
        val maxFadePx = minOf(fadeLength.toPx(), size.height / 3f)
        if (maxFadePx <= 0.5f) return@drawWithContent

        if (topEnabled && listState.canScrollBackward) {
            val topFraction = if (listState.firstVisibleItemIndex > 0) {
                1f
            } else {
                sheetEdgeBlurAlpha(
                    canScroll = true,
                    offsetPx = listState.firstVisibleItemScrollOffset,
                    thresholdPx = maxFadePx,
                )
            }
            val topFadePx = maxFadePx * topFraction
            if (topFadePx > 0.5f) {
                drawRect(
                    brush = Brush.verticalGradient(
                        colors = listOf(Color.Transparent, Color.Black),
                        startY = 0f,
                        endY = topFadePx,
                    ),
                    topLeft = Offset.Zero,
                    size = Size(size.width, topFadePx),
                    blendMode = BlendMode.DstIn,
                )
            }
        }

        if (bottomEnabled && listState.canScrollForward) {
            val layoutInfo = listState.layoutInfo
            val lastItem = layoutInfo.visibleItemsInfo.lastOrNull()
            val bottomFraction = if (lastItem != null && lastItem.index == layoutInfo.totalItemsCount - 1) {
                val overflow = (lastItem.offset + lastItem.size) - layoutInfo.viewportEndOffset
                sheetEdgeBlurAlpha(
                    canScroll = true,
                    offsetPx = overflow.coerceAtLeast(1),
                    thresholdPx = maxFadePx,
                )
            } else {
                1f
            }
            val bottomFadePx = maxFadePx * bottomFraction
            if (bottomFadePx > 0.5f) {
                val startY = (size.height - bottomFadePx).coerceAtLeast(0f)
                drawRect(
                    brush = Brush.verticalGradient(
                        colors = listOf(Color.Black, Color.Transparent),
                        startY = startY,
                        endY = size.height,
                    ),
                    topLeft = Offset(0f, startY),
                    size = Size(size.width, bottomFadePx),
                    blendMode = BlendMode.DstIn,
                )
            }
        }
    }

/**
 * COUI 2.1.0 原生 `DialogScrollFadingEdgeKt.dialogFadingEdges` 同源抽屉滚动边缘渐隐（`ScrollState` 版，r46）。
 * 1:1 复刻 COUI `ListDialog` / `StatementDialog` / `DialogContent` 的 `verticalScroll` 上下柔边渐隐逻辑。
 */
internal fun Modifier.couiSheetFadingEdges(
    scrollState: ScrollState,
    fadeLength: Dp = SHEET_SCROLL_FADE_LENGTH,
    topEnabled: Boolean = true,
    bottomEnabled: Boolean = true,
): Modifier = this
    .graphicsLayer {
        val active = scrollState.maxValue > 0 && (
            (topEnabled && scrollState.canScrollBackward) ||
                (bottomEnabled && scrollState.canScrollForward)
            )
        compositingStrategy = if (active) CompositingStrategy.Offscreen else CompositingStrategy.Auto
    }
    .drawWithContent {
        drawContent()
        val maxVal = scrollState.maxValue
        val maxFadePx = minOf(fadeLength.toPx(), size.height / 3f)
        if (maxFadePx <= 0.5f || maxVal <= 0) return@drawWithContent

        if (topEnabled && scrollState.canScrollBackward) {
            val topFadePx = maxFadePx * (scrollState.value.toFloat() / maxFadePx).coerceIn(0f, 1f)
            if (topFadePx > 0.5f) {
                drawRect(
                    brush = Brush.verticalGradient(
                        colors = listOf(Color.Transparent, Color.Black),
                        startY = 0f,
                        endY = topFadePx,
                    ),
                    topLeft = Offset.Zero,
                    size = Size(size.width, topFadePx),
                    blendMode = BlendMode.DstIn,
                )
            }
        }

        if (bottomEnabled && scrollState.canScrollForward) {
            val remaining = (maxVal - scrollState.value).coerceAtLeast(0)
            val bottomFadePx = maxFadePx * (remaining.toFloat() / maxFadePx).coerceIn(0f, 1f)
            if (bottomFadePx > 0.5f) {
                val startY = (size.height - bottomFadePx).coerceAtLeast(0f)
                drawRect(
                    brush = Brush.verticalGradient(
                        colors = listOf(Color.Black, Color.Transparent),
                        startY = startY,
                        endY = size.height,
                    ),
                    topLeft = Offset(0f, startY),
                    size = Size(size.width, bottomFadePx),
                    blendMode = BlendMode.DstIn,
                )
            }
        }
    }
