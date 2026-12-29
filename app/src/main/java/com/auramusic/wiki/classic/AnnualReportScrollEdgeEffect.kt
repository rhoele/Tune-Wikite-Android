package com.auramusic.wiki.classic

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

/**
 * 年度共建报告统一滚动边缘柔边渐隐组件（API 26–37 全版本通用，与 COUI 2.1.0 `dialogFadingEdges` 同源）。
 *
 * 设计要点：
 * - 基于 `CompositingStrategy.Offscreen` + `BlendMode.DstIn` 做纯透明度羽化，零色偏地融入
 *   年报双色径向渐变背景与 COUI 17 毛玻璃容器；
 * - 仅在 `canScrollBackward / canScrollForward` 为真时按剩余可滚动距离平滑渐显，到达真正首尾时
 *   对应方向渐隐归零，确保首项与末项 100% 清晰可见；
 * - 不可滚动时自动退回 `CompositingStrategy.Auto`，零额外离屏合成开销，且永不拦截触控事件。
 */

/** 纯函数：按滚动能力与剩余可滚距离计算边缘柔边归一化强度（0f..1f），供 JVM 单元测试验证边界。 */
internal fun annualScrollEdgeFraction(
    canScroll: Boolean,
    remainingPx: Float,
    thresholdPx: Float,
): Float {
    if (!canScroll) return 0f
    val safeThreshold = thresholdPx.coerceAtLeast(1f)
    if (remainingPx <= 0f) return 0f
    return (remainingPx / safeThreshold).coerceIn(0f, 1f)
}

/** 纵向 `ScrollState` 自适应顶部/底部边缘柔边渐隐（用于 Story 故事页及长文本详情）。
 *
 * 传入 [edgeColor] 时采用局部顶/底渐变遮罩（零整屏 Offscreen 离屏合成，大幅降低 GPU 耗时）；
 * 未传入时退回 `CompositingStrategy.Offscreen + BlendMode.DstIn`。 */
internal fun Modifier.annualReportScrollEdgeEffect(
    scrollState: ScrollState,
    fadeLength: Dp = 26.dp,
    topEnabled: Boolean = true,
    bottomEnabled: Boolean = true,
    edgeColor: Color = Color.Unspecified,
): Modifier {
    val useLocalScrim = edgeColor != Color.Unspecified
    val base = if (useLocalScrim) {
        this
    } else {
        this.graphicsLayer {
            val active = scrollState.maxValue > 0 && (
                (topEnabled && scrollState.canScrollBackward) ||
                    (bottomEnabled && scrollState.canScrollForward)
                )
            compositingStrategy = if (active) CompositingStrategy.Offscreen else CompositingStrategy.Auto
        }
    }
    return base.drawWithContent {
        drawContent()
        val maxVal = scrollState.maxValue
        val maxFadePx = minOf(fadeLength.toPx(), size.height / 3f)
        if (maxFadePx <= 0.5f || maxVal <= 0) return@drawWithContent

        if (topEnabled && scrollState.canScrollBackward) {
            val fraction = annualScrollEdgeFraction(
                canScroll = true,
                remainingPx = scrollState.value.toFloat(),
                thresholdPx = maxFadePx,
            )
            val topFadePx = maxFadePx * fraction
            if (topFadePx > 0.5f) {
                if (useLocalScrim) {
                    drawRect(
                        brush = Brush.verticalGradient(
                            colors = listOf(edgeColor.copy(alpha = 0.92f), Color.Transparent),
                            startY = 0f,
                            endY = topFadePx,
                        ),
                        topLeft = Offset.Zero,
                        size = Size(size.width, topFadePx),
                    )
                } else {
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
        }

        if (bottomEnabled && scrollState.canScrollForward) {
            val remaining = (maxVal - scrollState.value).coerceAtLeast(0).toFloat()
            val fraction = annualScrollEdgeFraction(
                canScroll = true,
                remainingPx = remaining,
                thresholdPx = maxFadePx,
            )
            val bottomFadePx = maxFadePx * fraction
            if (bottomFadePx > 0.5f) {
                val startY = (size.height - bottomFadePx).coerceAtLeast(0f)
                if (useLocalScrim) {
                    drawRect(
                        brush = Brush.verticalGradient(
                            colors = listOf(Color.Transparent, edgeColor.copy(alpha = 0.92f)),
                            startY = startY,
                            endY = size.height,
                        ),
                        topLeft = Offset(0f, startY),
                        size = Size(size.width, bottomFadePx),
                    )
                } else {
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
    }
}

/** 纵向 `LazyListState` 自适应顶部/底部边缘柔边渐隐（用于数据明细页、钻取弹窗与模块编排抽屉）。 */
internal fun Modifier.annualReportScrollEdgeEffect(
    listState: LazyListState,
    fadeLength: Dp = 26.dp,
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
                annualScrollEdgeFraction(
                    canScroll = true,
                    remainingPx = listState.firstVisibleItemScrollOffset.toFloat(),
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
                val overflow = ((lastItem.offset + lastItem.size) - layoutInfo.viewportEndOffset)
                    .coerceAtLeast(1)
                    .toFloat()
                annualScrollEdgeFraction(
                    canScroll = true,
                    remainingPx = overflow,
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

/** 横向 `ScrollState` 自适应左右边缘柔边渐隐（用于月份/画幅/主题/筛选芯片条，消除右边缘硬切）。 */
internal fun Modifier.annualReportHorizontalEdgeEffect(
    scrollState: ScrollState,
    fadeLength: Dp = 20.dp,
    startEnabled: Boolean = true,
    endEnabled: Boolean = true,
): Modifier = this
    .graphicsLayer {
        val active = scrollState.maxValue > 0 && (
            (startEnabled && scrollState.canScrollBackward) ||
                (endEnabled && scrollState.canScrollForward)
            )
        compositingStrategy = if (active) CompositingStrategy.Offscreen else CompositingStrategy.Auto
    }
    .drawWithContent {
        drawContent()
        val maxVal = scrollState.maxValue
        val maxFadePx = minOf(fadeLength.toPx(), size.width / 4f)
        if (maxFadePx <= 0.5f || maxVal <= 0) return@drawWithContent

        if (startEnabled && scrollState.canScrollBackward) {
            val fraction = annualScrollEdgeFraction(
                canScroll = true,
                remainingPx = scrollState.value.toFloat(),
                thresholdPx = maxFadePx,
            )
            val startFadePx = maxFadePx * fraction
            if (startFadePx > 0.5f) {
                drawRect(
                    brush = Brush.horizontalGradient(
                        colors = listOf(Color.Transparent, Color.Black),
                        startX = 0f,
                        endX = startFadePx,
                    ),
                    topLeft = Offset.Zero,
                    size = Size(startFadePx, size.height),
                    blendMode = BlendMode.DstIn,
                )
            }
        }

        if (endEnabled && scrollState.canScrollForward) {
            val remaining = (maxVal - scrollState.value).coerceAtLeast(0).toFloat()
            val fraction = annualScrollEdgeFraction(
                canScroll = true,
                remainingPx = remaining,
                thresholdPx = maxFadePx,
            )
            val endFadePx = maxFadePx * fraction
            if (endFadePx > 0.5f) {
                val startX = (size.width - endFadePx).coerceAtLeast(0f)
                drawRect(
                    brush = Brush.horizontalGradient(
                        colors = listOf(Color.Black, Color.Transparent),
                        startX = startX,
                        endX = size.width,
                    ),
                    topLeft = Offset(startX, 0f),
                    size = Size(endFadePx, size.height),
                    blendMode = BlendMode.DstIn,
                )
            }
        }
    }
