package com.auramusic.wiki.classic.coui

import android.os.Build
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import io.github.suqi8.coui.kmp.blur.Backdrop
import io.github.suqi8.coui.kmp.blur.LayerBackdrop
import io.github.suqi8.coui.kmp.blur.MaterialBlendMode
import io.github.suqi8.coui.kmp.blur.MaterialBlurStyle
import io.github.suqi8.coui.kmp.blur.ViewBlurStyle
import io.github.suqi8.coui.kmp.blur.couiMaterialBlur
import io.github.suqi8.coui.kmp.blur.couiViewBlur
import io.github.suqi8.coui.kmp.blur.isRuntimeShaderSupported
import io.github.suqi8.coui.kmp.blur.rememberLayerBackdrop
import io.github.suqi8.coui.kmp.effect.MaterialBackdropProvider
import io.github.suqi8.coui.kmp.effect.MaterialBackdropSpec
import io.github.suqi8.coui.kmp.effect.MaterialBlurBlendMode
import io.github.suqi8.coui.kmp.effect.MaterialBlurProvider
import io.github.suqi8.coui.kmp.effect.MaterialBlurSpec
import io.github.suqi8.coui.kmp.theme.COUITheme

/**
 * COUI 17 材质模糊的页面侧桥接（来自官方 coui-app Skill 的 `CouiBlur.kt`）。
 *
 * 与官方示例的唯一差异：本项目 minSdk 为 26，而 `coui-blur` 的所有效果依赖 RuntimeShader
 * （API 33+）。因此这里先判断 [Build.VERSION.SDK_INT] 再调用库内的能力探测，确保 API 26–32
 * 完全不会触达模糊相关的类；低版本一律返回 null，由 COUI 组件自身的「不透明材质」回退接管。
 */

/** 是否启用 COUI 17 实时材质模糊（顶栏 / 底栏 / 弹窗毛玻璃，独立于页面切换模糊）。 */
val LocalCouiBlurEnabled = staticCompositionLocalOf { true }

/** COUI 17 实时材质模糊半径缩放系数（轻 0.68f / 标准 1.0f / 浓 1.38f）。 */
val LocalCouiBlurStrengthScale = staticCompositionLocalOf { 1f }

/** 是否启用页面切换离场模糊（对应设置项「页面切换模糊」，仅在切换主页面离场过渡期生效）。 */
val LocalCouiPageTransitionBlurEnabled = staticCompositionLocalOf { true }

/** 当前动效缩放系数（0f 表示关闭动效）。 */
val LocalCouiMotionScale = staticCompositionLocalOf { 1f }

/** 当前页面的 backdrop：由 [CouiPageScaffold] 提供，供弹窗 / 菜单模糊整页内容。 */
val LocalPageBackdrop = staticCompositionLocalOf<LayerBackdrop?> { null }

/** 运行环境是否支持 COUI 材质模糊（API 33+ 且 RuntimeShader 可用）。 */
internal fun couiBlurSupported(): Boolean =
    Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && isRuntimeShaderSupported()

/** 返回记录「页面内容 + 窗口底色」的 backdrop；模糊关闭或系统不支持时返回 null。 */
@Composable
fun rememberPageBackdrop(): LayerBackdrop? {
    if (!LocalCouiBlurEnabled.current || !couiBlurSupported()) return null
    val background by rememberUpdatedState(COUITheme.colorScheme.backgroundWithCard)
    return rememberLayerBackdrop {
        drawRect(background)
        drawContent()
    }
}

/** 把 backdrop 桥接到 coui-ui 的 `LocalMaterialBackdrop`（按钮 / 悬浮底栏 / FAB / 工具栏）。 */
@Composable
fun rememberMaterialBackdropProvider(backdrop: Backdrop?): MaterialBackdropProvider? {
    val active = LocalCouiBlurEnabled.current && backdrop != null && couiBlurSupported()
    val strengthScale = LocalCouiBlurStrengthScale.current
    return remember(backdrop, active, strengthScale) {
        if (active) {
            MaterialBackdropProvider { spec, shape ->
                Modifier.couiViewBlur(
                    backdrop = backdrop,
                    style = spec.toViewBlurStyle(strengthScale),
                    shape = shape,
                )
            }
        } else {
            null
        }
    }
}

/** 把 backdrop 桥接到 coui-ui 的 `LocalPopupMaterialBlur`（下拉菜单 / 列表弹窗 / 上下文菜单）。 */
@Composable
fun rememberPopupMaterialBlur(backdrop: Backdrop?): MaterialBlurProvider? {
    val active = LocalCouiBlurEnabled.current && backdrop != null && couiBlurSupported()
    val strengthScale = LocalCouiBlurStrengthScale.current
    return remember(backdrop, active, strengthScale) {
        if (active) {
            MaterialBlurProvider { spec, shape ->
                Modifier.couiMaterialBlur(
                    backdrop = backdrop,
                    style = spec.toMaterialBlurStyle(strengthScale),
                    shape = shape,
                )
            }
        } else {
            null
        }
    }
}

/** 弹窗 / 底部面板的模糊面板：把 [backgroundModifier] 与 [backgroundColor] 交给对应组件。 */
@Immutable
class PanelBlur(val backgroundModifier: Modifier, val backgroundColor: Color)

/** 返回页面背后的面板模糊；不支持时返回 null（保留不透明表面）。 */
@Composable
fun panelBlur(style: (isDark: Boolean) -> MaterialBlurStyle): PanelBlur? {
    val backdrop = LocalPageBackdrop.current
    if (!LocalCouiBlurEnabled.current || backdrop == null || !couiBlurSupported()) return null
    val isDark = COUITheme.colorScheme.isDark
    val strengthScale = LocalCouiBlurStrengthScale.current
    return remember(backdrop, isDark, style, strengthScale) {
        val base = style(isDark)
        val scaled = if (strengthScale == 1f) {
            base
        } else {
            base.copy(blurRadiusPx = (base.blurRadiusPx * strengthScale).coerceAtLeast(4f))
        }
        PanelBlur(
            backgroundModifier = Modifier.couiMaterialBlur(
                backdrop = backdrop,
                style = scaled,
            ),
            backgroundColor = Color.Transparent,
        )
    }
}

private fun MaterialBackdropSpec.toViewBlurStyle(scale: Float): ViewBlurStyle = ViewBlurStyle(
    blurRadiusPx = if (scale == 1f) blurRadiusPx else (blurRadiusPx * scale).coerceAtLeast(4f),
    layer1 = layer1,
    mode1 = mode1,
    layer2 = layer2,
    mode2 = mode2,
)

private fun MaterialBlurSpec.toMaterialBlurStyle(scale: Float): MaterialBlurStyle = MaterialBlurStyle(
    blurRadiusPx = if (scale == 1f) blurRadiusPx else (blurRadiusPx * scale).coerceAtLeast(4f),
    mixColor = mixColor,
    blendColor = blendColor,
    blendMode = when (blendMode) {
        MaterialBlurBlendMode.Overlay -> MaterialBlendMode.Overlay
        MaterialBlurBlendMode.ColorDodge -> MaterialBlendMode.ColorDodge
        MaterialBlurBlendMode.GlowOverlay -> MaterialBlendMode.GlowOverlay
        MaterialBlurBlendMode.GlowColorDodge -> MaterialBlendMode.GlowColorDodge
    },
)
