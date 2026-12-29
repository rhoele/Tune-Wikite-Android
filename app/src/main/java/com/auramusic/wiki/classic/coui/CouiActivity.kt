package com.auramusic.wiki.classic.coui

import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color as ComposeColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.navigationevent.NavigationEventDispatcherOwner
import androidx.navigationevent.compose.LocalNavigationEventDispatcherOwner
import androidx.navigationevent.setViewTreeNavigationEventDispatcherOwner
import com.auramusic.wiki.classic.AppearanceManager
import io.github.suqi8.coui.kmp.theme.COUITheme
import io.github.suqi8.coui.kmp.theme.ColorSchemeMode
import io.github.suqi8.coui.kmp.theme.ThemeController
import io.github.suqi8.coui.kmp.theme.ThemePaletteStyle

/** 通知当前 [CouiActivity] 立即重读外观偏好并刷新主题。 */
internal val LocalCouiThemeRefresh = staticCompositionLocalOf<() -> Unit> { {} }

/**
 * COUI 主题：颜色模式与「界面风格」完全独立。
 *
 * 读取用户的深浅色偏好、动态取色 / 调色板种子色 / 色彩风格、字号缩放与模糊开关，
 * 确保外观设置中的每一项在 COUI 侧即时生效，且不改变界面风格选择。
 */
@Composable
fun CouiAppTheme(
    refreshKey: Int = 0,
    content: @Composable () -> Unit,
) {
    val context = LocalContext.current
    val themeMode = remember(context, refreshKey) { AppearanceManager.themeMode(context) }
    val followMaterial = remember(context, refreshKey) { AppearanceManager.couiFollowMaterial(context) }
    val paletteSeed = remember(context, refreshKey) {
        AppearanceManager.paletteSeed(AppearanceManager.palette(context))
    }
    val variant = remember(context, refreshKey) { AppearanceManager.variant(context) }
    val mode = if (followMaterial) {
        when (themeMode) {
            AppearanceManager.THEME_LIGHT -> ColorSchemeMode.MonetLight
            AppearanceManager.THEME_DARK -> ColorSchemeMode.MonetDark
            else -> ColorSchemeMode.MonetSystem
        }
    } else {
        when (themeMode) {
            AppearanceManager.THEME_LIGHT -> ColorSchemeMode.Light
            AppearanceManager.THEME_DARK -> ColorSchemeMode.Dark
            else -> ColorSchemeMode.System
        }
    }
    val (keyColor, paletteStyle) = remember(context, followMaterial, paletteSeed, variant) {
        if (!followMaterial) {
            null to ThemePaletteStyle.TonalSpot
        } else if (paletteSeed == AppearanceManager.PALETTE_DYNAMIC &&
            AppearanceManager.dynamicColorSupported()
        ) {
            null to ThemePaletteStyle.TonalSpot
        } else {
            val effectiveSeed = if (paletteSeed == AppearanceManager.PALETTE_DYNAMIC) {
                AppearanceManager.PALETTE_RED
            } else {
                paletteSeed
            }
            val seedColor = ComposeColor(
                ContextCompat.getColor(context, AppearanceManager.palettePrimaryColorRes(effectiveSeed)),
            )
            val style = when {
                effectiveSeed == AppearanceManager.PALETTE_GRAPHITE &&
                    variant == AppearanceManager.VARIANT_TONAL -> ThemePaletteStyle.Neutral
                variant == AppearanceManager.VARIANT_VIBRANT -> ThemePaletteStyle.Vibrant
                variant == AppearanceManager.VARIANT_EXPRESSIVE -> ThemePaletteStyle.Expressive
                variant == AppearanceManager.VARIANT_NEUTRAL -> ThemePaletteStyle.Neutral
                else -> ThemePaletteStyle.TonalSpot
            }
            seedColor to style
        }
    }
    val controller = remember(mode, keyColor, paletteStyle) {
        ThemeController(
            colorSchemeMode = mode,
            keyColor = keyColor,
            paletteStyle = paletteStyle,
        )
    }
    val appFontScale = remember(context, refreshKey) {
        AppearanceManager.fontScale(context).coerceIn(0.85f, 1.35f)
    }
    val baseDensity = LocalDensity.current
    val scaledDensity = remember(baseDensity, appFontScale) {
        Density(baseDensity.density, baseDensity.fontScale * appFontScale)
    }
    val materialBlurEnabled = remember(context, refreshKey) {
        AppearanceManager.couiMaterialBlurEnabled(context) && couiBlurSupported()
    }
    val materialBlurStrengthScale = remember(context, refreshKey) {
        AppearanceManager.couiBlurStrengthScale(AppearanceManager.couiBlurStrength(context))
    }
    val motionScale = remember(context, refreshKey) {
        AppearanceManager.motionScale(context)
    }
    val pageTransitionBlurEnabled = remember(context, refreshKey, motionScale) {
        AppearanceManager.blurEnabled(context) &&
            AppearanceManager.blurSupported() &&
            motionScale > AppearanceManager.MOTION_OFF + 0.01f
    }
    CompositionLocalProvider(
        LocalDensity provides scaledDensity,
        LocalCouiBlurEnabled provides materialBlurEnabled,
        LocalCouiBlurStrengthScale provides materialBlurStrengthScale,
        LocalCouiPageTransitionBlurEnabled provides pageTransitionBlurEnabled,
        LocalCouiMotionScale provides motionScale,
    ) {
        COUITheme(controller = controller) { content() }
    }
}

/**
 * 所有 COUI 页面的宿主基类。
 *
 * 集中处理三件每个 COUI 页面都必须一致的事情，避免逐个 Composable 重复判断：
 *  1. 系统栏：edge-to-edge + 系统栏透明 + 按 COUI 实际深浅色设置图标明暗（防止 Material 表面色黑边）；
 *  2. 主题：`CouiAppTheme`（颜色模式跟随用户设置）；
 *  3. 返回事件链路：提供 `NavigationEventDispatcherOwner`，否则打开任何 COUI 弹窗 /
 *     下拉菜单都会崩（见 [installCouiNavigationEvents]）。
 */
abstract class CouiActivity : ComponentActivity() {

    private lateinit var navigationEvents: NavigationEventDispatcherOwner
    private var themeTick by mutableIntStateOf(0)

    @Composable
    protected abstract fun Content()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        navigationEvents = installCouiNavigationEvents()
        window.decorView.setViewTreeNavigationEventDispatcherOwner(navigationEvents)
        // 交给 COUI Scaffold / TopAppBar 自己处理系统栏 Insets
        WindowCompat.setDecorFitsSystemWindows(window, false)
        // 系统栏透明：主题里的 statusBarColor 来自 Material 表面色，而 COUI 的深浅色
        // 与系统主题可能不同（例如系统深色 + 用户强制 COUI 浅色），否则会留下一条黑边。
        @Suppress("DEPRECATION")
        window.statusBarColor = Color.TRANSPARENT
        @Suppress("DEPRECATION")
        window.navigationBarColor = Color.TRANSPARENT
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q) {
            window.isStatusBarContrastEnforced = false
            window.isNavigationBarContrastEnforced = false
        }
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.P) {
            val lp = window.attributes
            lp.layoutInDisplayCutoutMode =
                if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.R) {
                    android.view.WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
                } else {
                    android.view.WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
                }
            window.attributes = lp
        }
        setContent {
            CompositionLocalProvider(
                LocalNavigationEventDispatcherOwner provides navigationEvents,
                LocalCouiThemeRefresh provides { themeTick++ },
            ) {
                CouiAppTheme(refreshKey = themeTick) {
                    val dark = COUITheme.colorScheme.isDark
                    SideEffect {
                        val controller = WindowCompat.getInsetsController(window, window.decorView)
                        controller.isAppearanceLightStatusBars = !dark
                        controller.isAppearanceLightNavigationBars = !dark
                    }
                    Content()
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        themeTick++
    }

    override fun onDestroy() {
        if (::navigationEvents.isInitialized) {
            navigationEvents.navigationEventDispatcher.dispose()
        }
        super.onDestroy()
    }
}
