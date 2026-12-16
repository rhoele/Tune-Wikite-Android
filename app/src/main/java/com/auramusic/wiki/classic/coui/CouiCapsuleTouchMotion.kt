package com.auramusic.wiki.classic.coui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.spring
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChangedIgnoreConsumed
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import com.auramusic.wiki.classic.AppearanceManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sign

/**
 * COUI 2.1.0 官方 `COUITouchMotion` + `COUIPressScale` + `COUIMaterialEffect.pressTargetScale`
 * 的 1:1 物理移植实现（零 `rotationZ`）。
 *
 * 用于解决两类官方库内部限制：
 * 1. `FloatingToolbar(content = ...)` 重载未内置挂接官方 `couiTouchMotion`；
 * 2. 位于 `LazyColumn` / `OverlayBottomSheet` 内的圆形按钮与明确操作按钮，若直接依赖
 *    `PointerEventPass.Final` 的原生 `couiTouchMotion`，纵向拖动超过 `touchSlop` 时会被
 *    外层纵向滚动容器立即消费（`isConsumed = true`）并强行中止，导致「只有水平形变位移，
 *    缺少与弹窗按钮一致的全方向形变位移」。
 *
 * 当 [claimDrag] 为 true 时：
 * - 按下（down）与抬手（up）绝不消费，确保 `clickable` 点击事件 100% 正常触发；
 * - 拖动超过 `DEAD_ZONE_PX`（5px）后在 `Main` 阶段主动消费移动事件，防止外层 `LazyColumn`
 *   或 `OverlayBottomSheet` 抢走纵向拖动，使按钮在水平、垂直与对角线任意方向均拥有与
 *   `OverlayDialog` 内官方 `Button` 100% 一致的全方向果冻形变、橡皮筋位移、按压缩放与
 *   `HandUpSpring` 回弹；
 * - 严格保留 `(velocity / 1000f) * VELOCITY_SCALE`、`distanceToRest` 与 `MAX_SAFE_BOUNCE = 0.72f`
 *   安全阻尼上限，杜绝大位移松手后零阻尼自激震荡。
 */
internal fun Modifier.couiOfficialTouchMotion(
    enabled: Boolean = true,
    pressScaleEnabled: Boolean = true,
    claimDrag: Boolean = true,
): Modifier = composed {
    val context = LocalContext.current
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()
    val state = remember { OfficialTouchMotionState() }
    // 保持 Modifier 树结构稳定：不在 enabled 切换时卸载重建 pointerInput，
    // 彻底消除分页胶囊刚加载完出现时首击落空无响应的问题。
    val enabledState = rememberUpdatedState(enabled)

    val maxStretchPx = with(density) { MAX_STRETCH_DISTANCE.toPx() }
    val maxDeformPx = with(density) { MAX_DEFORM_RUBBER_DISTANCE.toPx() }
    val eventPass = if (claimDrag) PointerEventPass.Main else PointerEventPass.Final

    this
        .pointerInput(context, state, maxStretchPx, maxDeformPx, pressScaleEnabled, claimDrag) {
            // 仅在位移超过系统 touchSlop 后才主动消费拖动，杜绝高分屏轻点微抖（5px ≈ 1.5dp）吞掉内部按钮点击
            val dragClaimThresholdPx = max(DEAD_ZONE_PX, viewConfiguration.touchSlop)
            awaitEachGesture {
                val down = awaitFirstDown(
                    requireUnconsumed = false,
                    pass = eventPass,
                )
                if (!enabledState.value || !AppearanceManager.motionsEnabled(context)) {
                    return@awaitEachGesture
                }

                val tracker = VelocityTracker()
                tracker.addPosition(down.uptimeMillis, down.position)
                var activeId = down.id
                // 按官方 TouchMotionState.down 用 inverseRubberBand 接续当前在途位移
                var startX = down.position.x - couiInverseRubberBand(
                    state.translationX.value,
                    RUBBER_CURVE_RATIO,
                    maxStretchPx,
                )
                var startY = down.position.y - couiInverseRubberBand(
                    state.translationY.value,
                    RUBBER_CURVE_RATIO,
                    maxStretchPx,
                )
                var lastX = down.position.x
                var lastY = down.position.y
                var cancelledByParent = false

                if (pressScaleEnabled) {
                    state.pressDown(scope)
                }

                try {
                    while (true) {
                        val event = awaitPointerEvent(eventPass)
                        val change = event.changes.firstOrNull { it.id == activeId }
                        if (change == null || !change.pressed) {
                            val replacement = event.changes.firstOrNull { it.pressed }
                            if (replacement != null) {
                                activeId = replacement.id
                                val shiftX = replacement.position.x - lastX
                                val shiftY = replacement.position.y - lastY
                                startX += shiftX
                                startY += shiftY
                                lastX = replacement.position.x
                                lastY = replacement.position.y
                                tracker.resetTracking()
                                tracker.addPosition(replacement.uptimeMillis, replacement.position)
                                continue
                            }
                            break
                        }

                        if (!claimDrag && change.positionChangedIgnoreConsumed() && change.isConsumed) {
                            cancelledByParent = true
                            break
                        }
                        lastX = change.position.x
                        lastY = change.position.y
                        tracker.addPosition(change.uptimeMillis, change.position)

                        val dx = lastX - startX
                        val dy = lastY - startY
                        if (claimDrag && (abs(dx) >= dragClaimThresholdPx || abs(dy) >= dragClaimThresholdPx)) {
                            // 仅在真正拖动超过系统 touchSlop 时消费移动事件，既阻止外层列表抢占纵向拖动，又绝不吞掉子按钮点击
                            change.consume()
                        }
                        state.move(
                            scope = scope,
                            dx = dx,
                            dy = dy,
                            maxStretchPx = maxStretchPx,
                            maxDeformPx = maxDeformPx,
                        )
                    }
                } finally {
                    if (pressScaleEnabled) {
                        state.pressUp(scope)
                    }
                    val velocity = if (cancelledByParent) {
                        0f to 0f
                    } else {
                        val v = tracker.calculateVelocity()
                        v.x to v.y
                    }
                    state.release(
                        scope = scope,
                        vx = velocity.first,
                        vy = velocity.second,
                        maxStretchPx = maxStretchPx,
                    )
                }
            }
        }
        .graphicsLayer {
            state.width = size.width
            state.height = size.height
            val pxDensity = this.density
            if (pxDensity > 0f) {
                state.widthDp = size.width / pxDensity
                state.heightDp = size.height / pxDensity
            }
            val press = state.press.value
            // 与 COUI 2.1.0 COUITouchMotionKt 字节码完全一致：scale = press + deform - 1f，零 rotationZ
            scaleX = (press + state.scaleX.value - 1f).coerceAtLeast(0.5f)
            scaleY = (press + state.scaleY.value - 1f).coerceAtLeast(0.5f)
            translationX = state.translationX.value
            translationY = state.translationY.value
        }
}

/** 悬浮工具栏/分页胶囊专用别名（`pressScaleEnabled = false`，对齐官方 `FloatingToolbar` 胶囊）。 */
internal fun Modifier.couiCapsuleTouchMotion(
    enabled: Boolean = true,
): Modifier = couiOfficialTouchMotion(
    enabled = enabled,
    pressScaleEnabled = false,
    claimDrag = true,
)

private class OfficialTouchMotionState {
    val press = Animatable(1f, PRESS_MIN_VISIBLE_CHANGE)
    val scaleX = Animatable(1f, DEFORM_MIN_VISIBLE_CHANGE)
    val scaleY = Animatable(1f, DEFORM_MIN_VISIBLE_CHANGE)
    val translationX = Animatable(0f, RUBBER_MIN_VISIBLE_CHANGE)
    val translationY = Animatable(0f, RUBBER_MIN_VISIBLE_CHANGE)

    var width: Float = 0f
    var height: Float = 0f
    var widthDp: Float = 0f
    var heightDp: Float = 0f

    fun pressDown(scope: CoroutineScope) {
        val target = couiPressTargetScale(widthDp, heightDp)
        val spec = couiPressScaleSpring(widthDp, heightDp, pressed = true)
        scope.launch { press.animateTo(target, spec) }
    }

    fun pressUp(scope: CoroutineScope) {
        val spec = couiPressScaleSpring(widthDp, heightDp, pressed = false)
        scope.launch { press.animateTo(1f, spec) }
    }

    fun move(
        scope: CoroutineScope,
        dx: Float,
        dy: Float,
        maxStretchPx: Float,
        maxDeformPx: Float,
    ) {
        val rubberSpec = couiSpring(DRAG_SPRING_RESPONSE, DRAG_SPRING_BOUNCE, RUBBER_MIN_VISIBLE_CHANGE)
        val targetTx = couiRubberBand(dx, RUBBER_CURVE_RATIO, maxStretchPx)
        val targetTy = couiRubberBand(dy, RUBBER_CURVE_RATIO, maxStretchPx)
        scope.launch { translationX.animateTo(targetTx, rubberSpec) }
        scope.launch { translationY.animateTo(targetTy, rubberSpec) }

        if (abs(dx) >= DEAD_ZONE_PX || abs(dy) >= DEAD_ZONE_PX) {
            val deformSpec = couiSpring(DRAG_SPRING_RESPONSE, DRAG_SPRING_BOUNCE, DEFORM_MIN_VISIBLE_CHANGE)
            val maxScale = couiDeformMaxScale(width, height)
            val (sx, sy) = couiDeformScale(dx, dy, maxDeformPx, maxScale)
            scope.launch { scaleX.animateTo(sx, deformSpec) }
            scope.launch { scaleY.animateTo(sy, deformSpec) }
        }
    }

    fun release(
        scope: CoroutineScope,
        vx: Float,
        vy: Float,
        maxStretchPx: Float,
    ) {
        // 严格对齐官方 TouchMotionState.release：先将 px/s 除以 1000 转为 px/ms 再乘 VelocityScale
        val vxScaled = (vx / 1000f) * VELOCITY_SCALE
        val vyScaled = (vy / 1000f) * VELOCITY_SCALE
        val totalDistance = max(1f, maxStretchPx)
        val (response, baseBounce) = couiHandUpSpring(widthDp, heightDp)

        handUp(scope, translationX, 0f, vxScaled, totalDistance, response, baseBounce, RUBBER_MIN_VISIBLE_CHANGE)
        handUp(scope, translationY, 0f, vyScaled, totalDistance, response, baseBounce, RUBBER_MIN_VISIBLE_CHANGE)

        if (abs(scaleX.value - 1f) < DEFORM_REST_EPSILON) {
            scope.launch { scaleX.snapTo(1f) }
        } else {
            handUp(scope, scaleX, 1f, vxScaled, totalDistance, response, baseBounce, DEFORM_MIN_VISIBLE_CHANGE)
        }
        if (abs(scaleY.value - 1f) < DEFORM_REST_EPSILON) {
            scope.launch { scaleY.snapTo(1f) }
        } else {
            handUp(scope, scaleY, 1f, vyScaled, totalDistance, response, baseBounce, DEFORM_MIN_VISIBLE_CHANGE)
        }
    }

    private fun handUp(
        scope: CoroutineScope,
        animatable: Animatable<Float, *>,
        targetValue: Float,
        velocity: Float,
        totalDistance: Float,
        response: Float,
        baseBounce: Float,
        visibilityThreshold: Float,
    ) {
        val distanceToRest = abs(animatable.value - targetValue)
        val initialVelocity = couiHandUpInitialVelocity(velocity, totalDistance, distanceToRest)
        val bounce = couiHandUpBounce(initialVelocity, baseBounce)
        val spec = couiSpring(response, bounce, visibilityThreshold)
        scope.launch {
            animatable.animateTo(
                targetValue = targetValue,
                animationSpec = spec,
                initialVelocity = initialVelocity,
            )
        }
    }
}

private const val DEAD_ZONE_PX = 5f
private const val DEFORM_MAX_SCALE = 1.2f
private const val K1 = 350000
private const val K2 = 15
private const val K_MIN_AREA = 38416f
private const val K_MIN_SCALE = 1.03f
private val MAX_STRETCH_DISTANCE = 28.dp
private const val RUBBER_CURVE_RATIO = 0.05f
private val MAX_DEFORM_RUBBER_DISTANCE = 150.dp
private const val DEFORM_RUBBER_CURVE_RATIO = 0.55f
private const val DRAG_SPRING_RESPONSE = 0.15f
private const val DRAG_SPRING_BOUNCE = 0.15f
private const val HAND_UP_SPRING_RESPONSE = 0.42f
private const val HAND_UP_SPRING_BOUNCE = 0.65f
private const val HAND_UP_LARGE_AREA_SPRING_RESPONSE = 0.45f
private const val HAND_UP_LARGE_AREA_SPRING_BOUNCE = 0.65f
private const val HAND_UP_MAX_INITIAL_VELOCITY = 1000f
/** 硬性阻尼安全上限：确保 dampingRatio = 1 - bounce 始终 >= 0.28f，绝不退化为零阻尼自激震荡。 */
private const val MAX_SAFE_BOUNCE = 0.72f
private const val HAND_UP_SMALL_AREA_REF_WIDTH_DP = 56f
private const val HAND_UP_LARGE_AREA_REF_WIDTH_DP = 100f
private val HAND_UP_AREA_EASING = CubicBezierEasing(0.55026454f, 0f, 0.8915344f, 0.18783069f)
private const val VELOCITY_SCALE = 0.3f
private const val DEFORM_REST_EPSILON = 0.002f
private const val RUBBER_MIN_VISIBLE_CHANGE = 0.5f
private const val DEFORM_MIN_VISIBLE_CHANGE = 0.0005f
private const val PRESS_MIN_VISIBLE_CHANGE = 0.001f
private const val PRESS_HAND_UP_MIN_VISIBLE_CHANGE = 0.0001f
private const val PRESS_ASPECT_RATIO_THRESHOLD = 2f
private val JELLY_PRESS_SPRING = spring(1f, 631.65f, PRESS_MIN_VISIBLE_CHANGE)
private val JELLY_RELEASE_SPRING = spring(0.4f, 157.91f, PRESS_HAND_UP_MIN_VISIBLE_CHANGE)
private val CANDY_PRESS_SPRING = spring(1f, 438.65f, PRESS_MIN_VISIBLE_CHANGE)
private val CANDY_RELEASE_SPRING = spring(0.5f, 157.91f, PRESS_HAND_UP_MIN_VISIBLE_CHANGE)

private fun couiPressTargetScale(widthDp: Float, heightDp: Float): Float {
    val area = (widthDp * heightDp).coerceIn(400f, 22500f)
    val t = (area - 400f) / (22500f - 400f)
    // 与 COUIMaterialEffect.pressTargetScale 一致：小圆钮 ~0.86f，宽按钮 ~0.94..0.97f
    val eased = t * t * (3f - 2f * t)
    return 0.85f + eased * 0.12f
}

private fun couiPressScaleSpring(widthDp: Float, heightDp: Float, pressed: Boolean): SpringSpec<Float> {
    val shortSide = min(widthDp, heightDp)
    val aspectRatio = if (shortSide > 0f) max(widthDp, heightDp) / shortSide else 1f
    val isJelly = aspectRatio <= PRESS_ASPECT_RATIO_THRESHOLD
    return if (isJelly) {
        if (pressed) JELLY_PRESS_SPRING else JELLY_RELEASE_SPRING
    } else {
        if (pressed) CANDY_PRESS_SPRING else CANDY_RELEASE_SPRING
    }
}

private fun couiRubberBand(offset: Float, curveRatio: Float, maxDistance: Float): Float {
    if (maxDistance <= 0f) return 0f
    return (1f - 1f / (curveRatio * abs(offset) / maxDistance + 1f)) * maxDistance * sign(offset)
}

private fun couiInverseRubberBand(result: Float, curveRatio: Float, maxDistance: Float): Float {
    if (maxDistance <= 0f || curveRatio <= 0f) return 0f
    val clamped = abs(result).coerceAtMost(maxDistance * 0.98f)
    if (clamped <= 0f) return 0f
    return (clamped * maxDistance / ((maxDistance - clamped) * curveRatio)) * sign(result)
}

private fun couiDeformMaxScale(width: Float, height: Float): Float {
    val area = (width * height).toInt()
    val longSide = max(width, height)
    val shortSide = min(width, height)
    if (area.toFloat() <= K_MIN_AREA || shortSide == 0f) return DEFORM_MAX_SCALE
    val factor = min(
        (K1 / 1_000_000.0) * ln(area.toDouble() / K_MIN_AREA.toDouble()) +
            (K2 / 1_000.0) * (longSide / shortSide - 1f),
        1.0,
    )
    return max((DEFORM_MAX_SCALE - K_MIN_SCALE) * (1.0 - factor).toFloat() + K_MIN_SCALE, K_MIN_SCALE)
}

private fun couiDirectionScale(
    distance: Float,
    maxDeformDistance: Float,
    maxScale: Float,
    alongX: Boolean,
): Pair<Float, Float> {
    if (distance <= 0f || maxDeformDistance <= 0f) return 1f to 1f
    val primary = couiRubberBand(distance, DEFORM_RUBBER_CURVE_RATIO, maxDeformDistance) /
        maxDeformDistance * (maxScale - 1f) + 1f
    val secondary = if (primary > 0f) 1f / primary else 1f
    return if (alongX) primary to secondary else secondary to primary
}

private fun couiDeformScale(
    dx: Float,
    dy: Float,
    maxDeformDistance: Float,
    maxScale: Float,
): Pair<Float, Float> {
    val ax = abs(dx)
    val ay = abs(dy)
    val sxPair = couiDirectionScale(ax, maxDeformDistance, maxScale, alongX = true)
    val syPair = couiDirectionScale(ay, maxDeformDistance, maxScale, alongX = false)
    val sum = ax + ay
    if (sum <= 0f) return 1f to 1f
    if (ay <= 0f) return sxPair
    if (ax <= 0f) return syPair
    val wx = ax / sum
    val wy = ay / sum
    val outX = exp((ln(sxPair.first.toDouble()).toFloat() * wx + ln(syPair.first.toDouble()).toFloat() * wy).toDouble()).toFloat()
    val outY = exp((ln(sxPair.second.toDouble()).toFloat() * wx + ln(syPair.second.toDouble()).toFloat() * wy).toDouble()).toFloat()
    return outX to outY
}

private fun couiHandUpSpring(widthDp: Float, heightDp: Float): Pair<Float, Float> {
    val minArea = HAND_UP_SMALL_AREA_REF_WIDTH_DP * HAND_UP_SMALL_AREA_REF_WIDTH_DP
    val maxArea = HAND_UP_LARGE_AREA_REF_WIDTH_DP * HAND_UP_LARGE_AREA_REF_WIDTH_DP
    val raw = ((widthDp * heightDp - minArea) / (maxArea - minArea)).coerceIn(0f, 1f)
    val t = HAND_UP_AREA_EASING.transform(raw)
    val response = HAND_UP_SPRING_RESPONSE + (HAND_UP_LARGE_AREA_SPRING_RESPONSE - HAND_UP_SPRING_RESPONSE) * t
    val bounce = HAND_UP_SPRING_BOUNCE + (HAND_UP_LARGE_AREA_SPRING_BOUNCE - HAND_UP_SPRING_BOUNCE) * t
    return response to bounce
}

private fun couiHandUpInitialVelocity(velocity: Float, totalDistance: Float, scale: Float): Float {
    if (totalDistance <= 0f) return 0f
    return (velocity / totalDistance * scale).coerceIn(-HAND_UP_MAX_INITIAL_VELOCITY, HAND_UP_MAX_INITIAL_VELOCITY)
}

private fun couiHandUpBounce(initialVelocity: Float, springBounce: Float): Float {
    val velFactor = min(abs(initialVelocity) / HAND_UP_MAX_INITIAL_VELOCITY, 1f)
    return min(max(velFactor, abs(springBounce.coerceIn(-1f, 1f))), MAX_SAFE_BOUNCE)
}

private fun couiSpring(response: Float, bounce: Float, visibilityThreshold: Float): SpringSpec<Float> {
    val omega = (2.0 * PI).toFloat() / response
    return spring(
        dampingRatio = (1f - bounce.coerceIn(0f, MAX_SAFE_BOUNCE)).coerceAtLeast(0.28f),
        stiffness = omega * omega,
        visibilityThreshold = visibilityThreshold,
    )
}
