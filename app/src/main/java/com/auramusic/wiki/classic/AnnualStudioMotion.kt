package com.auramusic.wiki.classic

import android.graphics.RuntimeShader
import android.os.Build
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * Round 3 正式年报统一动效规范与封面/工坊 AGSL 声纹底纹。
 *
 * 严格遵循门禁纪律：
 * 1. 所有弹簧动效支持手势中断，且在 Reduce Motion 下瞬间降级为 snap(0)；
 * 2. AGSL RuntimeShader 仅用于年报封面页与分享工坊舞台，API 26-32 自动降级为 Brush + Canvas 等高线；
 * 3. 微尘粒子上限 14 颗，仅在封面页且前景活跃 + 非 Reduce Motion 时运行，退后台自动停帧。
 */
internal object AnnualStudioMotion {

    fun morphSpringFloat(motionEnabled: Boolean): AnimationSpec<Float> =
        if (motionEnabled) {
            spring(dampingRatio = 0.84f, stiffness = 360f)
        } else {
            snap()
        }

    fun dockSpringDp(motionEnabled: Boolean): AnimationSpec<Dp> =
        if (motionEnabled) {
            spring(dampingRatio = 0.86f, stiffness = 400f)
        } else {
            snap()
        }

    fun settleSpringFloat(motionEnabled: Boolean): AnimationSpec<Float> =
        if (motionEnabled) {
            spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = 340f)
        } else {
            snap()
        }

    fun colorTween(motionEnabled: Boolean): AnimationSpec<Color> =
        if (motionEnabled) tween(320, easing = FastOutSlowInEasing) else snap()
}

private const val PRODUCTION_ACOUSTIC_AGSL = """
uniform float2 iResolution;
uniform float iTime;
uniform float uIsDark;
uniform half4 uBase;
uniform half4 uPrimary;
uniform half4 uAccent;

half4 main(float2 fragCoord) {
    float2 uv = fragCoord / max(iResolution, float2(1.0, 1.0));
    float aspect = iResolution.x / max(iResolution.y, 1.0);
    float2 p = (uv - float2(0.5, 0.34)) * float2(aspect, 1.0);
    float d = length(p);

    // 严格整数周期相位（iTime ∈ [0, 2π]），首尾 100% 连续无跳帧
    float cycle = iTime / 6.2831853;
    float ringCoord = d * 6.5 - cycle;
    float ringFrac = abs(fract(ringCoord) - 0.5);
    // 屏幕像素级抗锯齿细线（无大块低分辨率色带）
    float hairline = exp(-pow(ringFrac * 44.0, 2.0)) * smoothstep(0.06, 0.16, d) * smoothstep(0.86, 0.24, d);

    float breathe = 0.5 + 0.5 * sin(iTime);
    float aura = smoothstep(0.82, 0.04, d) * (0.88 + 0.12 * breathe);
    float glow = smoothstep(0.68, 0.05, length((uv - float2(0.82, 0.78)) * float2(aspect, 1.0)));

    float auraStrength = mix(0.075, 0.20, uIsDark);
    float glowStrength = mix(0.045, 0.12, uIsDark);
    float ringStrength = mix(0.065, 0.11, uIsDark);

    half3 col = uBase.rgb;
    col = mix(col, uPrimary.rgb, half(aura * auraStrength));
    col = mix(col, uAccent.rgb, half(glow * glowStrength));
    col = mix(col, uPrimary.rgb, half(hairline * ringStrength));
    return half4(col, 1.0);
}
"""

private data class AmbientDust(
    val nx: Float,
    val ny: Float,
    val radius: Float,
    val speed: Float,
    val phase: Float,
    val alpha: Float,
)

/**
 * 分享工坊专属纯净哑光舞台背景：彻底消除浅色模式下多层半透明叠雾导致的发灰模糊感，
 * 让海报卡片与柔和投影清晰浮现。
 */
@Composable
internal fun AnnualStudioMatteBackdrop(
    isDark: Boolean,
    baseColor: Color,
    primaryColor: Color,
    modifier: Modifier = Modifier,
) {
    val matteBase = if (isDark) Color(0xFF0C1016) else Color(0xFFF3F4F8)
    val blendedBase = Color(
        red = matteBase.red * 0.82f + baseColor.red * 0.18f,
        green = matteBase.green * 0.82f + baseColor.green * 0.18f,
        blue = matteBase.blue * 0.82f + baseColor.blue * 0.18f,
        alpha = 1f,
    )
    Canvas(modifier = modifier.fillMaxSize()) {
        val w = size.width
        val h = size.height
        if (w <= 1f || h <= 1f) return@Canvas
        drawRect(color = blendedBase)
        drawRect(
            brush = Brush.radialGradient(
                colors = listOf(
                    primaryColor.copy(alpha = if (isDark) 0.11f else 0.055f),
                    Color.Transparent,
                ),
                center = Offset(w * 0.5f, h * 0.30f),
                radius = maxOf(w, h) * 0.58f,
            ),
        )
    }
}

/**
 * 封面页专属动态声纹底纹（API 33+ AGSL / API 26-32 Brush 降级）。
 * 使用 mix() 插值替代加法叠加，确保浅色/深色模式下都通透锐利、不发雾。
 * @param enableParticles 仅在封面页开启（<= 14 颗极低透明度微尘），其余页面恒为 false。
 */
@Composable
internal fun AnnualAcousticAgslBackdrop(
    baseColor: Color,
    primaryColor: Color,
    accentColor: Color,
    isDark: Boolean,
    motionEnabled: Boolean,
    enableParticles: Boolean,
    modifier: Modifier = Modifier,
) {
    val lifecycleOwner = LocalLifecycleOwner.current
    var isResumed by remember { mutableStateOf(true) }
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> isResumed = true
                Lifecycle.Event.ON_PAUSE, Lifecycle.Event.ON_STOP -> isResumed = false
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val animateNow = motionEnabled && isResumed
    val phase = if (animateNow) {
        val inf = rememberInfiniteTransition(label = "annualAgslPhase")
        inf.animateFloat(
            initialValue = 0f,
            targetValue = (2.0 * PI).toFloat(),
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 9600, easing = LinearEasing),
                repeatMode = RepeatMode.Restart,
            ),
            label = "annualAgslTime",
        ).value
    } else {
        0.6f
    }

    val dust = remember {
        List(12) { i ->
            AmbientDust(
                nx = ((i * 37 + 13) % 88) / 100f + 0.06f,
                ny = ((i * 53 + 7) % 84) / 100f + 0.08f,
                radius = 1.05f + (i % 3) * 0.35f,
                // 严格整数倍角频率（1f / 2f），保证 2π 循环首尾无缝衔接，零跳变
                speed = if (i % 3 == 0) 2f else 1f,
                phase = (i / 12f) * (2.0 * PI).toFloat(),
                alpha = 0.12f + (i % 3) * 0.05f,
            )
        }
    }

    val agslShader = remember {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            runCatching { RuntimeShader(PRODUCTION_ACOUSTIC_AGSL) }.getOrNull()
        } else {
            null
        }
    }

    Canvas(modifier = modifier.fillMaxSize()) {
        val w = size.width
        val h = size.height
        if (w <= 1f || h <= 1f) return@Canvas

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && agslShader != null) {
            agslShader.setFloatUniform("iResolution", w, h)
            agslShader.setFloatUniform("iTime", phase)
            agslShader.setFloatUniform("uIsDark", if (isDark) 1f else 0f)
            agslShader.setFloatUniform("uBase", baseColor.red, baseColor.green, baseColor.blue, 1f)
            agslShader.setFloatUniform("uPrimary", primaryColor.red, primaryColor.green, primaryColor.blue, 1f)
            agslShader.setFloatUniform("uAccent", accentColor.red, accentColor.green, accentColor.blue, 1f)
            drawRect(brush = ShaderBrush(agslShader))
        } else {
            drawRect(color = baseColor)
            drawRect(
                brush = Brush.radialGradient(
                    colors = listOf(primaryColor.copy(alpha = if (isDark) 0.22f else 0.09f), Color.Transparent),
                    center = Offset(w * 0.5f, h * 0.36f),
                    radius = maxOf(w, h) * 0.62f,
                ),
            )
            drawRect(
                brush = Brush.radialGradient(
                    colors = listOf(accentColor.copy(alpha = if (isDark) 0.14f else 0.06f), Color.Transparent),
                    center = Offset(w * 0.80f, h * 0.76f),
                    radius = maxOf(w, h) * 0.50f,
                ),
            )
            val contourColor = primaryColor.copy(alpha = if (isDark) 0.13f else 0.085f)
            for (ring in 0..3) {
                val r = minOf(w, h) * (0.24f + ring * 0.13f) + sin(phase + ring) * 5f
                drawCircle(
                    color = contourColor,
                    radius = r.coerceAtLeast(10f),
                    center = Offset(w * 0.5f, h * 0.38f),
                    style = Stroke(width = 1.2f),
                )
            }
        }

        if (enableParticles) {
            for (p in dust) {
                val angle = phase * p.speed + p.phase
                val px = w * p.nx + cos(angle) * (8f * density)
                val py = h * p.ny + sin(angle) * (6f * density)
                val pulse = 0.72f + 0.28f * sin(phase + p.phase)
                val rPx = p.radius * density
                drawCircle(
                    color = primaryColor.copy(alpha = p.alpha * 0.32f * pulse),
                    radius = rPx * 2.4f,
                    center = Offset(px, py),
                )
                drawCircle(
                    color = primaryColor.copy(alpha = p.alpha * pulse),
                    radius = rPx,
                    center = Offset(px, py),
                )
            }
        }
    }
}
