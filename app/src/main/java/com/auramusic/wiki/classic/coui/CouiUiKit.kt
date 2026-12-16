package com.auramusic.wiki.classic.coui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusManager
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.auramusic.wiki.classic.AppearanceManager
import io.github.suqi8.coui.kmp.basic.LinearProgressIndicator
import io.github.suqi8.coui.kmp.basic.TextField
import io.github.suqi8.coui.kmp.basic.TextFieldColors
import io.github.suqi8.coui.kmp.basic.TextFieldDefaults
import io.github.suqi8.coui.kmp.basic.TextFieldMode
import io.github.suqi8.coui.kmp.theme.COUITheme
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

/**
 * 点击页面空白处自动收起输入焦点与软键盘（不拦截任何按钮、输入框、菜单或列表滚动）。
 *
 * 原理：在 [PointerEventPass.Final] 观察手势，仅当整个按下→抬手过程为单指、位移不超过
 * `touchSlop` 且**未被任何子控件（输入框/按钮/菜单/滚动容器）消费**时，调用 `focusManager.clearFocus()`。
 */
internal fun Modifier.clearFocusOnBlankTap(focusManager: FocusManager): Modifier =
    this.pointerInput(focusManager) {
        val slop = viewConfiguration.touchSlop
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Final)
            if (down.isConsumed) return@awaitEachGesture
            val startX = down.position.x
            val startY = down.position.y
            var consumed = false
            var moved = false
            while (true) {
                val event = awaitPointerEvent(PointerEventPass.Final)
                if (event.changes.size > 1) {
                    consumed = true
                }
                val change = event.changes.firstOrNull { it.id == down.id } ?: break
                if (change.isConsumed) {
                    consumed = true
                }
                val dist = hypot(
                    (change.position.x - startX).toDouble(),
                    (change.position.y - startY).toDouble(),
                ).toFloat()
                if (dist > slop) {
                    moved = true
                }
                if (!change.pressed) {
                    if (!consumed && !moved) {
                        focusManager.clearFocus()
                    }
                    break
                }
            }
        }
    }

/**
 * 全应用统一的矩形输入/选择控件边框粗细规范（r34 正式调整）：
 * COUI 2.1.0 原生 `TextFieldDefaults.UnfocusedBorderWidth` 仅 `0.33.dp`（发丝线）、`BorderWidth` 仅 `1.0.dp`，
 * 高分屏辨识度偏弱；统一提升为未聚焦 `1.2.dp` / 聚焦或错误 `1.75.dp` / 禁用 `1.0.dp`，
 * 同时供 [CouiRectTextField]、音源格式与专辑类型选择矩形共享，确保厚度与色彩完全一致。
 */
internal fun couiFieldBorderWidth(
    focused: Boolean,
    isError: Boolean = false,
    enabled: Boolean = true,
): Dp = when {
    !enabled -> 1.0.dp
    focused || isError -> 1.75.dp
    else -> 1.2.dp
}

/** 全应用统一的矩形输入/选择控件边框配色（深浅色四态统一）。 */
@Composable
internal fun couiFieldBorderColor(
    focused: Boolean,
    isError: Boolean = false,
    enabled: Boolean = true,
): Color {
    val colors = COUITheme.colorScheme
    return when {
        !enabled -> colors.disable.copy(alpha = 0.45f)
        isError -> colors.error
        focused -> colors.primary
        else -> colors.labelSecondary.copy(alpha = if (colors.isDark) 0.44f else 0.34f)
    }
}

/**
 * 增强型 COUI Rectangle TextField 配色（保留给需要原生边框的特殊场景）。
 */
@Composable
internal fun couiRectTextFieldColors(): TextFieldColors {
    val colors = COUITheme.colorScheme
    return TextFieldDefaults.textFieldColors(
        unfocusedBorderColor = colors.labelSecondary.copy(
            alpha = if (colors.isDark) 0.44f else 0.36f,
        ),
        borderColor = colors.primary,
        errorColor = colors.error,
        disabledBorderColor = colors.disable.copy(alpha = 0.45f),
    )
}

/**
 * 单层增强边框的 COUI Rectangle TextField（r34 P1）：
 * - 隐藏 COUI 内部 `0.33.dp / 1.0.dp` 细边框（杜绝双层边框重叠），使用 `drawBehind` + `ClipOp.Difference`
 *   在精确的 `borderTop = 6.dp` 处绘制单层圆角矩形描边（未聚焦 `1.2.dp` / 聚焦与错误 `1.75.dp` / 禁用 `1.0.dp`）；
 * - 当浮动标签升起时按实测 `leadingIcon` 宽度与 `10.sp` 标签宽度精准挖空顶边，零离屏缓冲、零线条穿字；
 * - 100% 保留 COUI 原生浮动标签动画、错误抖动、清除按钮与光标交互。
 */
@Composable
internal fun CouiRectTextField(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 16.dp,
    label: String = "",
    useLabelAsPlaceholder: Boolean = false,
    enabled: Boolean = true,
    readOnly: Boolean = false,
    isError: Boolean = false,
    showClearButton: Boolean = false,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    keyboardActions: KeyboardActions = KeyboardActions.Default,
    leadingIcon: (@Composable () -> Unit)? = null,
    trailingIcon: (@Composable () -> Unit)? = null,
    singleLine: Boolean = false,
    maxLines: Int = if (singleLine) 1 else Int.MAX_VALUE,
    minLines: Int = 1,
    visualTransformation: VisualTransformation = VisualTransformation.None,
    interactionSource: MutableInteractionSource? = null,
) {
    val colors = COUITheme.colorScheme
    val source = interactionSource ?: remember { MutableInteractionSource() }
    val isFocused by source.collectIsFocusedAsState()
    val hasFloatingLabel = !useLabelAsPlaceholder && label.isNotEmpty()
    val isLabelFloating = hasFloatingLabel && (isFocused || value.isNotEmpty())
    val borderWidth by animateDpAsState(
        targetValue = couiFieldBorderWidth(focused = isFocused, isError = isError, enabled = enabled),
        animationSpec = tween(durationMillis = 150),
        label = "rectTfBorderW",
    )
    val borderColor by animateColorAsState(
        targetValue = couiFieldBorderColor(focused = isFocused, isError = isError, enabled = enabled),
        animationSpec = tween(durationMillis = 150),
        label = "rectTfBorderC",
    )
    val cutoutFraction by animateFloatAsState(
        targetValue = if (isLabelFloating) 1f else 0f,
        animationSpec = tween(durationMillis = 150),
        label = "rectTfCutout",
    )
    // r40 #1：内层 TextField 置 isError=false + errorColor=Transparent 彻底杜绝内外双层红框重叠，
    // 由外层统一绘制单层 1.75dp 精确挖空红框、柔和错误底色、红标签与 COUI 轻抖动。
    val labelTint by animateColorAsState(
        targetValue = when {
            !enabled -> colors.disable
            isError -> colors.error
            isFocused -> colors.primary
            else -> colors.labelSecondary
        },
        animationSpec = tween(durationMillis = 150),
        label = "rectTfLabelC",
    )
    val errorFillAlpha by animateFloatAsState(
        targetValue = if (isError && enabled) (if (colors.isDark) 0.08f else 0.045f) else 0f,
        animationSpec = tween(durationMillis = 180),
        label = "rectTfErrorFill",
    )
    val shakeOffsetPx = remember { Animatable(0f) }
    var prevError by remember { mutableStateOf(isError) }
    val density = LocalDensity.current
    val shakeAmpPx = with(density) { 4.dp.toPx() }
    LaunchedEffect(isError) {
        if (isError && !prevError) {
            for (target in floatArrayOf(-shakeAmpPx, shakeAmpPx, -shakeAmpPx * 0.55f, shakeAmpPx * 0.55f, 0f)) {
                shakeOffsetPx.animateTo(target, tween(durationMillis = 48))
            }
        } else if (!isError) {
            shakeOffsetPx.snapTo(0f)
        }
        prevError = isError
    }
    val textMeasurer = rememberTextMeasurer()
    val floatingStyle = COUITheme.textStyles.bodyXS.copy(fontSize = 10.sp)
    val floatingLabelWidthPx = remember(label, floatingStyle) {
        if (label.isEmpty()) 0f
        else textMeasurer.measure(text = label, style = floatingStyle, maxLines = 1).size.width.toFloat()
    }
    var leadingWidthPx by remember { mutableIntStateOf(0) }
    val wrappedLeading: (@Composable () -> Unit)? = if (leadingIcon != null) {
        {
            Box(Modifier.onSizeChanged { if (it.width != leadingWidthPx) leadingWidthPx = it.width }) {
                leadingIcon()
            }
        }
    } else {
        null
    }
    // 隐藏内置未聚焦/聚焦/错误边框杜绝双层描边；labelColor 与 cursorBrush 独立承接出错态红色。
    val internalColors = TextFieldDefaults.textFieldColors(
        labelColor = labelTint,
        unfocusedBorderColor = Color.Transparent,
        borderColor = Color.Transparent,
        disabledBorderColor = if (enabled) Color.Transparent else colors.disable,
        errorColor = Color.Transparent,
    )
    val cursorBrush = remember(isError, colors.error, colors.primary) {
        SolidColor(if (isError) colors.error else colors.primary)
    }
    val borderTopPx = with(density) { if (hasFloatingLabel) 6.dp.toPx() else 0f }
    val defaultStartPx = with(density) { 16.dp.toPx() }
    val cutoutPadPx = with(density) { 4.dp.toPx() }
    val cornerPx = with(density) { cornerRadius.toPx() }
    val errorTintColor = colors.error

    TextField(
        value = value,
        onValueChange = onValueChange,
        modifier = modifier
            .graphicsLayer {
                if (shakeOffsetPx.value != 0f) {
                    translationX = shakeOffsetPx.value
                }
            }
            .drawBehind {
                val strokePx = borderWidth.toPx()
                val halfStroke = strokePx / 2f
                val top = borderTopPx + halfStroke
                val rectHeight = (size.height - borderTopPx - strokePx).coerceAtLeast(0f)
                val rectWidth = (size.width - strokePx).coerceAtLeast(0f)
                val cr = CornerRadius(cornerPx, cornerPx)
                if (errorFillAlpha > 0.002f) {
                    drawRoundRect(
                        color = errorTintColor.copy(alpha = errorFillAlpha),
                        topLeft = Offset(halfStroke, top),
                        size = Size(rectWidth, rectHeight),
                        cornerRadius = cr,
                    )
                }
                val drawBorder = {
                    drawRoundRect(
                        color = borderColor,
                        topLeft = Offset(halfStroke, top),
                        size = Size(rectWidth, rectHeight),
                        cornerRadius = cr,
                        style = Stroke(width = strokePx),
                    )
                }
                if (cutoutFraction > 0.01f && floatingLabelWidthPx > 0f) {
                    val labelStart = if (leadingIcon != null && leadingWidthPx > 0) {
                        leadingWidthPx.toFloat()
                    } else {
                        defaultStartPx
                    }
                    val halfSpan = (floatingLabelWidthPx / 2f + cutoutPadPx) * cutoutFraction
                    val mid = labelStart + floatingLabelWidthPx / 2f
                    val cutLeft = (mid - halfSpan).coerceAtLeast(cornerPx * 0.45f)
                    val cutRight = (mid + halfSpan).coerceAtMost(size.width - cornerPx * 0.45f)
                    if (cutRight > cutLeft) {
                        clipRect(
                            left = cutLeft,
                            top = 0f,
                            right = cutRight,
                            bottom = borderTopPx + strokePx * 2.5f,
                            clipOp = ClipOp.Difference,
                        ) {
                            drawBorder()
                        }
                    } else {
                        drawBorder()
                    }
                } else {
                    drawBorder()
                }
            },
        backgroundMode = TextFieldMode.Rectangle,
        colors = internalColors,
        cornerRadius = cornerRadius,
        label = label,
        useLabelAsPlaceholder = useLabelAsPlaceholder,
        enabled = enabled,
        readOnly = readOnly,
        isError = false,
        showClearButton = showClearButton,
        keyboardOptions = keyboardOptions,
        keyboardActions = keyboardActions,
        leadingIcon = wrappedLeading,
        trailingIcon = trailingIcon,
        singleLine = singleLine,
        maxLines = maxLines,
        minLines = minLines,
        visualTransformation = visualTransformation,
        interactionSource = source,
        cursorBrush = cursorBrush,
    )
}

/**
 * 借鉴 `sentacraft/corner-dots` 统一拓扑粒子连续过渡与 M3 Expressive Morphing 规范的
 * 18 态语义枚举（r35 全面扩展：覆盖连接、解析、提取元数据、搜索、阅读、抓取封面、
 * 安全校验、就绪、下载、解码、转码、整理保存、上传、完成、部分完成、错误、取消与空闲）：
 * - 任意两种状态切换均通过统一 9 粒子（3×3）弹簧形变平滑过渡，绝不硬切跳变；
 * - 终态与静止态在形变 settle 后自动停止动画帧，零常驻主线程开销。
 */
internal enum class CouiDotsState {
    Idle,
    Connecting,
    Parsing,
    Resolving,
    Searching,
    Reading,
    FetchingCover,
    Verifying,
    Ready,
    Downloading,
    Decoding,
    Transcoding,
    Saving,
    Uploading,
    Success,
    Partial,
    Error,
    Cancelled,
}

/** 9 粒子在归一化坐标系 `[-1f, 1f]` 下的姿态缓冲（零帧分配复用）。 */
private class DotPoseBuffer {
    val x = FloatArray(9)
    val y = FloatArray(9)
    val r = FloatArray(9)
    val a = FloatArray(9)
}

private fun CouiDotsState.isTerminal(): Boolean =
    this == CouiDotsState.Idle ||
        this == CouiDotsState.Ready ||
        this == CouiDotsState.Success ||
        this == CouiDotsState.Partial ||
        this == CouiDotsState.Error ||
        this == CouiDotsState.Cancelled

/**
 * 计算任意状态下 9 个粒子在时刻 `phase`（弧度 `0..2π`）的归一化姿态，
 * 确保任意两态 A → B 可通过 `lerp(poseA, poseB, springT)` 实现丝滑连续形变。
 */
private fun fillDotPose(
    state: CouiDotsState,
    phase: Float,
    animated: Boolean,
    out: DotPoseBuffer,
) {
    val twoPi = (2.0 * PI).toFloat()
    val p = if (animated) phase else 0f
    // 外圈 8 点顺时针网格索引：0,1,2,5,8,7,6,3；中心为 4
    val ringOrder = intArrayOf(0, 1, 2, 5, 8, 7, 6, 3)

    when (state) {
        CouiDotsState.Idle -> {
            // 紧凑 2×2 居中静息 4 点，其余粒子柔和隐入中心等待展开
            val c = 0.40f
            val coords = arrayOf(
                -c to -c, 0f to 0f, c to -c,
                0f to 0f, 0f to 0f, 0f to 0f,
                -c to c, 0f to 0f, c to c,
            )
            for (i in 0..8) {
                val isCorner = (i == 0 || i == 2 || i == 6 || i == 8)
                out.x[i] = coords[i].first
                out.y[i] = coords[i].second
                out.r[i] = if (isCorner) 0.145f else 0.04f
                out.a[i] = if (isCorner) 0.52f else 0f
            }
        }

        CouiDotsState.Connecting -> {
            // 外圈 8 点顺时针雷达接力追逐，中心微亮锚点
            val rad = 0.66f
            for (k in 0..7) {
                val idx = ringOrder[k]
                val ang = k * (twoPi / 8f) - (PI / 2.0).toFloat()
                val wave = if (animated) 0.5f + 0.5f * sin(p - k * (twoPi / 8f)) else 0.65f
                out.x[idx] = cos(ang) * rad
                out.y[idx] = sin(ang) * rad
                out.r[idx] = 0.085f + 0.075f * wave
                out.a[idx] = 0.25f + 0.75f * wave
            }
            out.x[4] = 0f
            out.y[4] = 0f
            out.r[4] = 0.09f
            out.a[4] = 0.35f
        }

        CouiDotsState.Parsing -> {
            // 经典 `corner-dots` 四角轨道顺时针连续律动 + 中心脉冲核
            val sp = 0.54f
            val corners = intArrayOf(0, 2, 8, 6)
            val cx = floatArrayOf(-sp, sp, sp, -sp)
            val cy = floatArrayOf(-sp, -sp, sp, sp)
            for (i in 0..8) {
                out.x[i] = 0f
                out.y[i] = 0f
                out.r[i] = 0.04f
                out.a[i] = 0f
            }
            for (k in 0..3) {
                val idx = corners[k]
                val w = if (animated) 0.5f + 0.5f * sin(p - k * (PI.toFloat() / 2f)) else 0.75f
                val expand = 1f + 0.14f * w
                out.x[idx] = cx[k] * expand
                out.y[idx] = cy[k] * expand
                out.r[idx] = 0.135f + 0.065f * w
                out.a[idx] = 0.38f + 0.62f * w
            }
            val cw = if (animated) 0.5f + 0.5f * cos(p * 2f) else 0.6f
            out.r[4] = 0.075f + 0.045f * cw
            out.a[4] = 0.32f + 0.45f * cw
        }

        CouiDotsState.Resolving -> {
            // 3×3 全点阵对角扫描波纹（提取结构化元数据语义）
            val step = 0.62f
            for (i in 0..8) {
                val col = i % 3
                val row = i / 3
                val diag = (col + row) * 0.72f
                val w = if (animated) 0.5f + 0.5f * sin(p - diag) else 0.7f
                out.x[i] = (col - 1) * step
                out.y[i] = (row - 1) * step
                out.r[i] = 0.085f + 0.065f * w
                out.a[i] = 0.28f + 0.72f * w
            }
        }

        CouiDotsState.Searching -> {
            // 对角交叉呼吸雷达（搜索 / 匹配语义）
            val step = 0.60f
            for (i in 0..8) {
                val col = i % 3
                val row = i / 3
                val onDiag = (col == row) || (col + row == 2)
                val shift = if (col == row) 0f else PI.toFloat()
                val w = if (animated) 0.5f + 0.5f * sin(p - shift) else 0.7f
                out.x[i] = (col - 1) * step * (if (onDiag) 0.92f + 0.15f * w else 0.75f)
                out.y[i] = (row - 1) * step * (if (onDiag) 0.92f + 0.15f * w else 0.75f)
                out.r[i] = if (onDiag) 0.105f + 0.055f * w else 0.05f
                out.a[i] = if (onDiag) 0.36f + 0.64f * w else 0.18f
            }
        }

        CouiDotsState.Reading -> {
            // 逐行阅读扫描波（读取/拉取列表语义）
            val step = 0.58f
            for (i in 0..8) {
                val col = i % 3
                val row = i / 3
                val shift = row * 0.9f + col * 0.45f
                val w = if (animated) 0.5f + 0.5f * sin(p - shift) else 0.68f
                out.x[i] = (col - 1) * step
                out.y[i] = (row - 1) * step
                out.r[i] = 0.085f + 0.055f * w
                out.a[i] = 0.25f + 0.75f * w
            }
        }

        CouiDotsState.FetchingCover -> {
            // 四角取景框外扩 + 中心光圈呼吸（封面图像语义）
            val frame = 0.68f
            for (i in 0..8) {
                val col = i % 3
                val row = i / 3
                val isCorner = (col != 1 && row != 1)
                if (isCorner) {
                    val cornerIdx = (if (row == 0) 0 else 2) + (if (col == 0) 0 else 1)
                    val w = if (animated) 0.5f + 0.5f * sin(p - cornerIdx * 0.8f) else 0.75f
                    out.x[i] = (col - 1) * frame
                    out.y[i] = (row - 1) * frame
                    out.r[i] = 0.105f + 0.035f * w
                    out.a[i] = 0.50f + 0.50f * w
                } else if (i == 4) {
                    val pulse = if (animated) 0.5f + 0.5f * cos(p) else 0.75f
                    out.x[i] = 0f
                    out.y[i] = 0f
                    out.r[i] = 0.15f + 0.075f * pulse
                    out.a[i] = 0.48f + 0.52f * pulse
                } else {
                    // 四边中点微弱辅助取景刻度
                    out.x[i] = (col - 1) * 0.68f
                    out.y[i] = (row - 1) * 0.68f
                    out.r[i] = 0.05f
                    out.a[i] = 0.26f
                }
            }
        }

        CouiDotsState.Verifying -> {
            // 安全盾牌 8 点双对称巡检 + 中心验证脉冲（Cloudflare / 通道核验）
            val rad = 0.68f
            for (k in 0..7) {
                val idx = ringOrder[k]
                val ang = k * (twoPi / 8f) + (if (animated) p * 0.5f else 0f)
                val wave = if (animated) 0.5f + 0.5f * sin(p * 2f - k * (PI.toFloat() / 2f)) else 0.75f
                out.x[idx] = cos(ang) * rad
                out.y[idx] = sin(ang) * rad
                out.r[idx] = 0.085f + 0.045f * wave
                out.a[idx] = 0.35f + 0.65f * wave
            }
            val lockPulse = if (animated) 0.5f + 0.5f * sin(p) else 0.85f
            out.x[4] = 0f
            out.y[4] = 0f
            out.r[4] = 0.14f + 0.04f * lockPulse
            out.a[4] = 0.70f + 0.30f * lockPulse
        }

        CouiDotsState.Ready -> {
            // 清晰菱形就绪阵型 + 实心中心核（静态终态）
            val d = 0.56f
            val coords = arrayOf(
                0f to -d, 0f to -d, d to 0f,
                -d to 0f, 0f to 0f, d to 0f,
                -d to 0f, 0f to d, 0f to d,
            )
            for (i in 0..8) {
                val main = (i == 1 || i == 3 || i == 4 || i == 5 || i == 7)
                out.x[i] = coords[i].first
                out.y[i] = coords[i].second
                out.r[i] = if (i == 4) 0.18f else if (main) 0.125f else 0.04f
                out.a[i] = if (main) 0.92f else 0f
            }
        }

        CouiDotsState.Downloading -> {
            // 3 列瀑布雨流向下连续冲刷（明确下行传输语义）
            val colX = floatArrayOf(-0.56f, 0f, 0.56f)
            val normP = ((p / twoPi) % 1f + 1f) % 1f
            for (col in 0..2) {
                val colShift = if (col == 1) 0f else 0.33f
                for (row in 0..2) {
                    val idx = row * 3 + col
                    val cycle = if (animated) (normP + colShift + row / 3f) % 1f else (row + 0.5f) / 3f
                    val yPos = -0.72f + cycle * 1.44f
                    val edgeFade = sin(cycle * PI.toFloat()).coerceIn(0f, 1f)
                    out.x[idx] = colX[col]
                    out.y[idx] = yPos
                    out.r[idx] = (if (col == 1) 0.135f else 0.11f) * (0.55f + 0.55f * edgeFade)
                    out.a[idx] = (0.18f + 0.82f * edgeFade)
                }
            }
        }

        CouiDotsState.Uploading -> {
            // 3 列升腾气流向上连续涌动（与下载方向相反）
            val colX = floatArrayOf(-0.56f, 0f, 0.56f)
            val normP = ((p / twoPi) % 1f + 1f) % 1f
            for (col in 0..2) {
                val colShift = if (col == 1) 0f else 0.33f
                for (row in 0..2) {
                    val idx = row * 3 + col
                    val cycle = if (animated) (normP + colShift + row / 3f) % 1f else (row + 0.5f) / 3f
                    val yPos = 0.72f - cycle * 1.44f
                    val edgeFade = sin(cycle * PI.toFloat()).coerceIn(0f, 1f)
                    out.x[idx] = colX[col]
                    out.y[idx] = yPos
                    out.r[idx] = (if (col == 1) 0.135f else 0.11f) * (0.55f + 0.55f * edgeFade)
                    out.a[idx] = (0.18f + 0.82f * edgeFade)
                }
            }
        }

        CouiDotsState.Decoding -> {
            // 3 柱竖向声波均衡器舒缓呼吸（音频解码语义）
            val colX = floatArrayOf(-0.54f, 0f, 0.54f)
            for (col in 0..2) {
                val amp = if (animated) 0.35f + 0.65f * (0.5f + 0.5f * sin(p - col * 1.15f)) else 0.7f
                for (row in 0..2) {
                    val idx = row * 3 + col
                    out.x[idx] = colX[col]
                    out.y[idx] = (row - 1) * 0.58f * amp
                    out.r[idx] = 0.125f
                    out.a[idx] = 0.45f + 0.55f * amp
                }
            }
        }

        CouiDotsState.Transcoding -> {
            // 双螺旋交错波形高速重组形变（区别于单纯解码：格式转码重构语义）
            for (i in 0..8) {
                val t = i / 8f
                val xPos = -0.72f + t * 1.44f
                val strand = if (i % 2 == 0) 1f else -1f
                val wave = if (animated) sin(p + t * twoPi) else sin(t * twoPi)
                out.x[i] = xPos
                out.y[i] = strand * wave * 0.56f
                val depth = 0.5f + 0.5f * cos(p + t * twoPi)
                out.r[i] = 0.095f + 0.055f * depth
                out.a[i] = 0.42f + 0.58f * depth
            }
        }

        CouiDotsState.Saving -> {
            // 9 点向中心螺旋收敛聚合脉冲（写标签与落盘整理语义）
            val breathe = if (animated) 0.5f + 0.5f * sin(p) else 0.45f
            val rad = 0.24f + 0.42f * (1f - breathe)
            for (k in 0..7) {
                val idx = ringOrder[k]
                val ang = k * (twoPi / 8f) + (if (animated) p * 0.65f else 0f)
                out.x[idx] = cos(ang) * rad
                out.y[idx] = sin(ang) * rad
                out.r[idx] = 0.085f + 0.035f * breathe
                out.a[idx] = 0.35f + 0.60f * breathe
            }
            out.x[4] = 0f
            out.y[4] = 0f
            out.r[4] = 0.145f + 0.06f * breathe
            out.a[4] = 0.95f
        }

        CouiDotsState.Success -> {
            // 9 粒子平滑汇聚成圆润对勾轨迹（终态静止）
            val checkX = floatArrayOf(-0.62f, -0.45f, -0.28f, -0.11f, 0.06f, 0.23f, 0.40f, 0.56f, 0.68f)
            val checkY = floatArrayOf(0.06f, 0.22f, 0.38f, 0.46f, 0.26f, 0.06f, -0.14f, -0.34f, -0.48f)
            for (i in 0..8) {
                out.x[i] = checkX[i]
                out.y[i] = checkY[i]
                out.r[i] = 0.115f
                out.a[i] = 0.96f
            }
        }

        CouiDotsState.Partial -> {
            // 感叹号轨迹（顶部竖线 + 底部圆点，部分完成/含试听语义）
            val px = floatArrayOf(0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f)
            val py = floatArrayOf(-0.62f, -0.44f, -0.26f, -0.08f, 0.08f, 0.12f, 0.52f, 0.56f, 0.54f)
            for (i in 0..8) {
                out.x[i] = px[i]
                out.y[i] = py[i]
                out.r[i] = if (i >= 6) 0.13f else 0.11f
                out.a[i] = 0.95f
            }
        }

        CouiDotsState.Error -> {
            // 双对角线叉号阵型（错误终态）
            val ex = floatArrayOf(-0.56f, -0.28f, 0f, 0.28f, 0.56f, 0.56f, 0.28f, -0.28f, -0.56f)
            val ey = floatArrayOf(-0.56f, -0.28f, 0f, 0.28f, 0.56f, -0.56f, -0.28f, 0.28f, 0.56f)
            for (i in 0..8) {
                out.x[i] = ex[i]
                out.y[i] = ey[i]
                out.r[i] = 0.11f
                out.a[i] = 0.96f
            }
        }

        CouiDotsState.Cancelled -> {
            // 外环 + 斜杠禁止阵型（与错误红叉清晰区分）
            val rad = 0.64f
            for (k in 0..7) {
                val idx = ringOrder[k]
                val ang = k * (twoPi / 8f)
                out.x[idx] = cos(ang) * rad
                out.y[idx] = sin(ang) * rad
                out.r[idx] = 0.095f
                out.a[idx] = 0.72f
            }
            out.x[4] = 0f
            out.y[4] = 0f
            out.r[4] = 0.11f
            out.a[4] = 0.85f
        }
    }
}

/**
 * 借鉴 `sentacraft/corner-dots` 多状态连续形变与 M3 Expressive Spring Morphing 打造的多态动态状态指示器（r35）：
 * - 统一 9 粒子拓扑引擎，任意两个状态 `fromState → state` 均通过物理弹簧 `spring(0.74f, 320f)` 平滑形变过渡；
 * - 错误态入场带短促阻尼水平抖动，完成/就绪态带自然弹性 settle；
 * - 静止/终态在形变动画 settle 完成后自动停止帧驱动（零常驻 CPU/GPU 唤醒），严格遵循系统与 App 动效开关。
 */
@Composable
internal fun CouiCornerDotsIndicator(
    active: Boolean,
    color: Color = COUITheme.colorScheme.primary,
    size: Dp = 18.dp,
    state: CouiDotsState = if (active) CouiDotsState.Parsing else CouiDotsState.Idle,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val scheme = COUITheme.colorScheme
    val motionOn = AppearanceManager.motionScale(context) > AppearanceManager.MOTION_OFF + 0.01f
    val isWorking = active && !state.isTerminal()
    val runLoop = isWorking && motionOn

    val targetColor = when (state) {
        CouiDotsState.Ready, CouiDotsState.Success -> scheme.green
        CouiDotsState.Partial -> scheme.orange
        CouiDotsState.Error -> scheme.error
        CouiDotsState.Cancelled, CouiDotsState.Idle -> scheme.labelTertiary
        CouiDotsState.FetchingCover -> scheme.azure
        CouiDotsState.Verifying -> scheme.cyan
        CouiDotsState.Decoding, CouiDotsState.Transcoding -> scheme.violet
        CouiDotsState.Saving -> scheme.mint
        else -> color
    }
    val animatedColor by animateColorAsState(
        targetValue = targetColor,
        animationSpec = tween(durationMillis = 220),
        label = "cornerDotsColor",
    )

    // 追踪任意两态切换：记录最近一帧真实渲染姿态，切态瞬间冻结为起点，
    // 彻底消除连续切态（Connecting→Parsing→Resolving→Ready）或动→静切态（Downloading→Success）的相位回跳。
    var fromState by remember { mutableStateOf(state) }
    var currentState by remember { mutableStateOf(state) }
    val morphAnim = remember { Animatable(1f) }
    val errorShake = remember { Animatable(0f) }

    // 预分配姿态缓冲：每帧零对象分配
    val frozenFromPose = remember { DotPoseBuffer() }
    val lastRenderedPose = remember { DotPoseBuffer() }
    val poseB = remember { DotPoseBuffer() }
    var hasRenderedFrame by remember { mutableStateOf(false) }

    LaunchedEffect(state, motionOn) {
        if (state != currentState) {
            if (hasRenderedFrame) {
                for (i in 0..8) {
                    frozenFromPose.x[i] = lastRenderedPose.x[i]
                    frozenFromPose.y[i] = lastRenderedPose.y[i]
                    frozenFromPose.r[i] = lastRenderedPose.r[i]
                    frozenFromPose.a[i] = lastRenderedPose.a[i]
                }
            } else {
                fillDotPose(currentState, 0f, false, frozenFromPose)
            }
            fromState = currentState
            currentState = state
            if (motionOn) {
                morphAnim.snapTo(0f)
                morphAnim.animateTo(
                    targetValue = 1f,
                    animationSpec = spring(
                        dampingRatio = 0.76f,
                        stiffness = Spring.StiffnessMediumLow,
                    ),
                )
                if (state == CouiDotsState.Error) {
                    errorShake.snapTo(0f)
                    errorShake.animateTo(
                        targetValue = 1f,
                        animationSpec = tween(durationMillis = 260, easing = LinearEasing),
                    )
                    errorShake.snapTo(0f)
                }
            } else {
                morphAnim.snapTo(1f)
            }
            fromState = currentState
        }
    }

    val phase = if (runLoop) {
        val periodMs = when (state) {
            CouiDotsState.Transcoding -> 720
            CouiDotsState.Decoding -> 860
            CouiDotsState.Connecting, CouiDotsState.Verifying -> 920
            CouiDotsState.Searching, CouiDotsState.Saving -> 940
            CouiDotsState.Downloading, CouiDotsState.Uploading -> 980
            CouiDotsState.FetchingCover, CouiDotsState.Resolving -> 1080
            CouiDotsState.Reading -> 1320
            else -> 1140
        }
        val transition = rememberInfiniteTransition(label = "cornerDots")
        transition.animateFloat(
            initialValue = 0f,
            targetValue = (2.0 * PI).toFloat(),
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = periodMs, easing = LinearEasing),
                repeatMode = RepeatMode.Restart,
            ),
            label = "cornerDotsPhase",
        ).value
    } else {
        0f
    }

    Canvas(modifier = modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val half = minOf(w, h) * 0.48f
        val shakePx = if (errorShake.value > 0f) {
            sin(errorShake.value * (4.0 * PI).toFloat()) * (1f - errorShake.value) * (w * 0.08f)
        } else {
            0f
        }
        val cx = w / 2f + shakePx
        val cy = h / 2f
        val t = morphAnim.value.coerceIn(0f, 1f)
        val strokeW = (w * 0.115f).coerceAtLeast(1.4f)

        fillDotPose(currentState, phase, runLoop, poseB)

        val morphing = fromState != currentState && t < 0.995f
        for (i in 0..8) {
            val nx = if (morphing) frozenFromPose.x[i] + (poseB.x[i] - frozenFromPose.x[i]) * t else poseB.x[i]
            val ny = if (morphing) frozenFromPose.y[i] + (poseB.y[i] - frozenFromPose.y[i]) * t else poseB.y[i]
            val nr = if (morphing) frozenFromPose.r[i] + (poseB.r[i] - frozenFromPose.r[i]) * t else poseB.r[i]
            val na = if (morphing) frozenFromPose.a[i] + (poseB.a[i] - frozenFromPose.a[i]) * t else poseB.a[i]
            lastRenderedPose.x[i] = nx
            lastRenderedPose.y[i] = ny
            lastRenderedPose.r[i] = nr
            lastRenderedPose.a[i] = na
            val alpha = na.coerceIn(0f, 1f)
            if (alpha > 0.01f && nr > 0.005f) {
                drawCircle(
                    color = animatedColor.copy(alpha = alpha),
                    radius = (nr * half).coerceAtLeast(0.8f),
                    center = Offset(cx + nx * half, cy + ny * half),
                )
            }
        }
        hasRenderedFrame = true

        // 精细语义叠加线条：旧态平滑淡出 (1 - t)，新态平滑淡入 t，双向切态零硬闪
        fun drawStateOverlay(target: CouiDotsState, weight: Float) {
            val wAlpha = weight.coerceIn(0f, 1f)
            if (wAlpha <= 0.01f) return
            when (target) {
                CouiDotsState.FetchingCover -> {
                    val pulse = if (runLoop) 0.5f + 0.5f * cos(phase) else 0.7f
                    drawCircle(
                        color = animatedColor.copy(alpha = (0.35f + 0.45f * pulse) * wAlpha),
                        radius = half * (0.34f + 0.10f * pulse),
                        center = Offset(cx, cy),
                        style = Stroke(width = strokeW * 0.85f),
                    )
                }

                CouiDotsState.Success -> {
                    val lineAlpha = (wAlpha * 0.95f).coerceIn(0f, 1f)
                    drawLine(
                        color = animatedColor.copy(alpha = lineAlpha),
                        start = Offset(cx - 0.62f * half, cy + 0.06f * half),
                        end = Offset(cx - 0.11f * half, cy + 0.46f * half),
                        strokeWidth = strokeW,
                        cap = StrokeCap.Round,
                    )
                    drawLine(
                        color = animatedColor.copy(alpha = lineAlpha),
                        start = Offset(cx - 0.11f * half, cy + 0.46f * half),
                        end = Offset(cx + 0.68f * half, cy - 0.48f * half),
                        strokeWidth = strokeW,
                        cap = StrokeCap.Round,
                    )
                }

                CouiDotsState.Error -> {
                    val lineAlpha = (wAlpha * 0.95f).coerceIn(0f, 1f)
                    val d = 0.56f * half
                    drawLine(
                        color = animatedColor.copy(alpha = lineAlpha),
                        start = Offset(cx - d, cy - d),
                        end = Offset(cx + d, cy + d),
                        strokeWidth = strokeW,
                        cap = StrokeCap.Round,
                    )
                    drawLine(
                        color = animatedColor.copy(alpha = lineAlpha),
                        start = Offset(cx + d, cy - d),
                        end = Offset(cx - d, cy + d),
                        strokeWidth = strokeW,
                        cap = StrokeCap.Round,
                    )
                }

                CouiDotsState.Cancelled -> {
                    val lineAlpha = (wAlpha * 0.85f).coerceIn(0f, 1f)
                    val d = 0.46f * half
                    drawLine(
                        color = animatedColor.copy(alpha = lineAlpha),
                        start = Offset(cx - d, cy - d),
                        end = Offset(cx + d, cy + d),
                        strokeWidth = strokeW * 0.9f,
                        cap = StrokeCap.Round,
                    )
                }

                else -> Unit
            }
        }

        if (morphing) {
            drawStateOverlay(fromState, 1f - t)
            drawStateOverlay(currentState, t)
        } else {
            drawStateOverlay(currentState, 1f)
        }
    }
}

/**
 * 平滑 COUI 线性进度条（建议 2 深度定制）：
 * - 统一采用更清晰的 5dp 轨道高度与 COUI 主题语义色；
 * - 有真实确定进度（`0f..1f`）时使用缓动插值渲染确定进度；
 * - 无法获取真实百分比时使用不确定加载，绝不伪造假进度。
 */
@Composable
internal fun CouiSmoothLinearProgress(
    progress: Float?,
    modifier: Modifier = Modifier,
    height: Dp = 5.dp,
) {
    val colors = io.github.suqi8.coui.kmp.basic.ProgressIndicatorDefaults.progressIndicatorColors(
        foregroundColor = COUITheme.colorScheme.primary,
        backgroundColor = COUITheme.colorScheme.primary.copy(
            alpha = if (COUITheme.colorScheme.isDark) 0.22f else 0.14f,
        ),
    )
    if (progress != null) {
        val animated by animateFloatAsState(
            targetValue = progress.coerceIn(0f, 1f),
            animationSpec = tween(durationMillis = 220),
            label = "couiLinearProgress",
        )
        LinearProgressIndicator(
            progress = animated,
            colors = colors,
            height = height,
            modifier = modifier.fillMaxWidth(),
        )
    } else {
        LinearProgressIndicator(
            progress = null,
            colors = colors,
            height = height,
            modifier = modifier.fillMaxWidth(),
        )
    }
}

/**
 * 纯数字日期可视化转换（`20261213` → `2026-12-13`）：
 * 状态中仅保留纯数字（最多 8 位），由视觉转换层自动渲染连字符与精确光标映射，
 * 杜绝手动插入连字符引发的光标回跳、数字倒序及删不掉连字符问题。
 */
internal object CouiDateVisualTransformation : androidx.compose.ui.text.input.VisualTransformation {
    override fun filter(
        text: androidx.compose.ui.text.AnnotatedString,
    ): androidx.compose.ui.text.input.TransformedText {
        val raw = text.text
        val out = buildString(raw.length + 2) {
            for (i in raw.indices) {
                if (i == 4 || i == 6) append('-')
                append(raw[i])
            }
        }
        val mapping = object : androidx.compose.ui.text.input.OffsetMapping {
            override fun originalToTransformed(offset: Int): Int {
                val clamped = offset.coerceIn(0, raw.length)
                return when {
                    clamped <= 4 -> clamped
                    clamped <= 6 -> clamped + 1
                    else -> clamped + 2
                }.coerceIn(0, out.length)
            }

            override fun transformedToOriginal(offset: Int): Int {
                val clamped = offset.coerceIn(0, out.length)
                return when {
                    clamped <= 4 -> clamped
                    clamped <= 7 -> clamped - 1
                    else -> clamped - 2
                }.coerceIn(0, raw.length)
            }
        }
        return androidx.compose.ui.text.input.TransformedText(
            androidx.compose.ui.text.AnnotatedString(out),
            mapping,
        )
    }
}
