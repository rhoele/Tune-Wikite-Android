package com.auramusic.wiki.classic.coui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import io.github.suqi8.coui.kmp.basic.Text
import io.github.suqi8.coui.kmp.preference.SliderPreference
import kotlin.math.roundToInt
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.auramusic.wiki.classic.AppearanceManager
import com.auramusic.wiki.classic.R
import com.auramusic.wiki.classic.WikiPrefs
import io.github.suqi8.coui.kmp.basic.Card
import io.github.suqi8.coui.kmp.basic.CardListGroup
import io.github.suqi8.coui.kmp.basic.Icon
import io.github.suqi8.coui.kmp.layout.BottomSheetDefaults
import io.github.suqi8.coui.kmp.preference.ArrowPreference
import io.github.suqi8.coui.kmp.preference.MarkPreference
import io.github.suqi8.coui.kmp.preference.OverlayDropdownPreference
import io.github.suqi8.coui.kmp.preference.PreferenceCategory
import io.github.suqi8.coui.kmp.preference.SwitchPreference
import io.github.suqi8.coui.kmp.theme.COUITheme
import kotlin.math.abs

/**
 * COUI 外观页：与原版「外观设置」共用同一份设置存储（[AppearanceManager]）。
 *
 * 只保留 COUI 模式下真正生效的设置项：主题模式、配色方案（COUI 预设 / Material 调色板 + 色彩风格）、
 * 显示大小与实时材质模糊，消除无效选项引起的困惑。
 */
@Composable
fun CouiAppearanceScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val refreshTheme = LocalCouiThemeRefresh.current
    val colors = COUITheme.colorScheme

    var themeMode by remember { mutableIntStateOf(AppearanceManager.themeMode(context)) }
    var palette by remember { mutableStateOf(AppearanceManager.palette(context)) }
    var variant by remember { mutableStateOf(AppearanceManager.paletteVariant(context)) }
    var fontScale by remember { mutableStateOf(AppearanceManager.fontScale(context)) }
    var blur by remember { mutableStateOf(AppearanceManager.blurEnabled(context)) }
    var materialBlur by remember { mutableStateOf(AppearanceManager.couiMaterialBlurEnabled(context)) }
    var blurStrength by remember { mutableIntStateOf(AppearanceManager.couiBlurStrength(context)) }
    var motionScale by remember { mutableStateOf(AppearanceManager.motionScale(context)) }
    var hapticsEnabled by remember { mutableStateOf(AppearanceManager.hapticsEnabled(context)) }
    var hapticLevel by remember { mutableIntStateOf(AppearanceManager.hapticLevel(context)) }
    var hapticGesture by remember {
        mutableStateOf(WikiPrefs.get(context).getBoolean(WikiPrefs.KEY_HAPTIC_SCENE_GESTURE, true))
    }
    var hapticNav by remember {
        mutableStateOf(WikiPrefs.get(context).getBoolean(WikiPrefs.KEY_HAPTIC_SCENE_NAV, true))
    }
    var hapticPager by remember {
        mutableStateOf(WikiPrefs.get(context).getBoolean(WikiPrefs.KEY_HAPTIC_SCENE_PAGER, true))
    }
    var hapticAction by remember {
        mutableStateOf(WikiPrefs.get(context).getBoolean(WikiPrefs.KEY_HAPTIC_SCENE_ACTION, true))
    }
    var showHapticScenesSheet by remember { mutableStateOf(false) }
    var followMaterial by remember { mutableStateOf(AppearanceManager.couiFollowMaterial(context)) }
    var rimLight by remember { mutableStateOf(AppearanceManager.couiRimLightEnabled(context)) }
    val pageBlurSupported = remember { AppearanceManager.blurSupported() }
    val materialBlurAvailable = remember { couiBlurSupported() }
    val blurStrengths = remember {
        listOf(
            AppearanceManager.BLUR_STRENGTH_LIGHT,
            AppearanceManager.BLUR_STRENGTH_STANDARD,
            AppearanceManager.BLUR_STRENGTH_HEAVY,
        )
    }
    val blurStrengthItems = blurStrengths.map { stringResource(AppearanceManager.couiBlurStrengthLabelRes(it)) }
    val motionScales = remember {
        listOf(
            AppearanceManager.MOTION_OFF,
            AppearanceManager.MOTION_STANDARD,
            AppearanceManager.MOTION_EMPHASIZED,
        )
    }
    val motionItems = motionScales.map { stringResource(AppearanceManager.motionLabelRes(it)) }
    val hapticLevels = remember {
        listOf(
            AppearanceManager.HAPTIC_LIGHT,
            AppearanceManager.HAPTIC_STANDARD,
            AppearanceManager.HAPTIC_STRONG,
        )
    }
    val hapticItems = hapticLevels.map { stringResource(AppearanceManager.hapticLevelLabelRes(it)) }

    val palettes = remember {
        buildList {
            if (AppearanceManager.dynamicColorSupported()) add(AppearanceManager.PALETTE_DYNAMIC)
            addAll(AppearanceManager.PRESET_PALETTES)
        }
    }
    val paletteItems = palettes.map { stringResource(AppearanceManager.paletteLabelRes(it)) }
    val variantItems = AppearanceManager.VARIANTS.map { stringResource(AppearanceManager.variantLabelRes(it)) }
    var fontSliderValue by remember(fontScale) { mutableStateOf(fontScale.coerceIn(0.85f, 1.35f)) }

    CouiSettingsAdaptivePage(
        title = stringResource(R.string.appearance_title),
        onBack = onBack,
        maxWidth = 1180.dp,
        leftWeight = 0.46f,
        rightWeight = 0.54f,
        overlays = {
            CouiBottomSheet(
                show = showHapticScenesSheet,
                title = stringResource(R.string.appearance_haptic_scenes),
                showInMaxHeight = false,
                showDragHandle = true,
                enablePullUp = false,
                backgroundColor = BottomSheetDefaults.backgroundColor(),
                onDismissRequest = { showHapticScenesSheet = false },
            ) {
                val hapticScrollState = rememberScrollState()
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 460.dp)
                        .couiSheetFadingEdges(hapticScrollState)
                        .verticalScroll(hapticScrollState)
                        .navigationBarsPadding()
                        .padding(horizontal = 16.dp)
                        .padding(bottom = 16.dp),
                ) {
                    Card {
                        CardListGroup {
                            item {
                                SwitchPreference(
                                    title = stringResource(R.string.appearance_haptic_scene_gesture),
                                    summary = stringResource(R.string.appearance_haptic_scene_gesture_desc),
                                    checked = hapticGesture,
                                    onCheckedChange = {
                                        hapticGesture = it
                                        AppearanceManager.setHapticSceneEnabled(
                                            context,
                                            WikiPrefs.KEY_HAPTIC_SCENE_GESTURE,
                                            it,
                                        )
                                    },
                                )
                            }
                            item {
                                SwitchPreference(
                                    title = stringResource(R.string.appearance_haptic_scene_nav),
                                    summary = stringResource(R.string.appearance_haptic_scene_nav_desc),
                                    checked = hapticNav,
                                    onCheckedChange = {
                                        hapticNav = it
                                        AppearanceManager.setHapticSceneEnabled(
                                            context,
                                            WikiPrefs.KEY_HAPTIC_SCENE_NAV,
                                            it,
                                        )
                                    },
                                )
                            }
                            item {
                                SwitchPreference(
                                    title = stringResource(R.string.appearance_haptic_scene_pager),
                                    summary = stringResource(R.string.appearance_haptic_scene_pager_desc),
                                    checked = hapticPager,
                                    onCheckedChange = {
                                        hapticPager = it
                                        AppearanceManager.setHapticSceneEnabled(
                                            context,
                                            WikiPrefs.KEY_HAPTIC_SCENE_PAGER,
                                            it,
                                        )
                                    },
                                )
                            }
                            item {
                                SwitchPreference(
                                    title = stringResource(R.string.appearance_haptic_scene_action),
                                    summary = stringResource(R.string.appearance_haptic_scene_action_desc),
                                    checked = hapticAction,
                                    onCheckedChange = {
                                        hapticAction = it
                                        AppearanceManager.setHapticSceneEnabled(
                                            context,
                                            WikiPrefs.KEY_HAPTIC_SCENE_ACTION,
                                            it,
                                        )
                                    },
                                )
                            }
                        }
                    }
                }
            }
        },
        leftContent = {
        item(key = "preview") {
            val paletteLabel = stringResource(AppearanceManager.paletteLabelRes(AppearanceManager.paletteSeed(palette)))
            CouiAppearancePreviewCard(
                paletteLabel = paletteLabel,
                followMaterial = followMaterial,
                previewFontScale = fontSliderValue,
                appliedFontScale = fontScale,
            )
        }
        item(key = "theme") {
            PreferenceCategory(title = stringResource(R.string.appearance_section_theme))
            Card(modifier = Modifier.padding(horizontal = 16.dp).padding(bottom = 16.dp)) {
                CardListGroup {
                    item {
                        MarkPreference(
                            title = stringResource(R.string.appearance_theme_system),
                            summary = stringResource(R.string.appearance_theme_system_desc),
                            checked = themeMode == AppearanceManager.THEME_SYSTEM,
                            onClick = {
                                if (themeMode != AppearanceManager.THEME_SYSTEM) {
                                    themeMode = AppearanceManager.THEME_SYSTEM
                                    AppearanceManager.setThemeMode(context, themeMode)
                                    refreshTheme()
                                }
                            },
                        )
                    }
                    item {
                        MarkPreference(
                            title = stringResource(R.string.appearance_theme_light),
                            summary = stringResource(R.string.appearance_theme_light_desc),
                            checked = themeMode == AppearanceManager.THEME_LIGHT,
                            onClick = {
                                if (themeMode != AppearanceManager.THEME_LIGHT) {
                                    themeMode = AppearanceManager.THEME_LIGHT
                                    AppearanceManager.setThemeMode(context, themeMode)
                                    refreshTheme()
                                }
                            },
                        )
                    }
                    item {
                        MarkPreference(
                            title = stringResource(R.string.appearance_theme_dark),
                            summary = stringResource(R.string.appearance_theme_dark_desc),
                            checked = themeMode == AppearanceManager.THEME_DARK,
                            onClick = {
                                if (themeMode != AppearanceManager.THEME_DARK) {
                                    themeMode = AppearanceManager.THEME_DARK
                                    AppearanceManager.setThemeMode(context, themeMode)
                                    refreshTheme()
                                }
                            },
                        )
                    }
                }
            }
        }

        item(key = "palette") {
            PreferenceCategory(title = stringResource(R.string.appearance_section_palette))
            Card(modifier = Modifier.padding(horizontal = 16.dp).padding(bottom = 16.dp)) {
                CardListGroup {
                    item {
                        OverlayDropdownPreference(
                            title = stringResource(R.string.appearance_section_palette),
                            summary = stringResource(
                                when {
                                    !followMaterial -> R.string.appearance_coui_palette_override_note
                                    !AppearanceManager.dynamicColorSupported() -> R.string.appearance_dynamic_unavailable
                                    else -> R.string.appearance_option_palette_desc
                                },
                            ),
                            startAction = { CouiRowDrawableIcon(CouiSemanticIcons.PaletteRes, colors.primary) },
                            items = paletteItems,
                            selectedIndex = palettes.indexOf(AppearanceManager.paletteSeed(palette)).coerceAtLeast(0),
                            showValue = followMaterial,
                            onSelectedIndexChange = { index ->
                                val seed = palettes.getOrNull(index) ?: return@OverlayDropdownPreference
                                if (!followMaterial) {
                                    followMaterial = true
                                    AppearanceManager.setCouiFollowMaterial(context, true)
                                }
                                palette = AppearanceManager.combinePalette(seed, variant)
                                AppearanceManager.setPalette(context, palette)
                                refreshTheme()
                            },
                        )
                    }
                    if (followMaterial) {
                        val isDynamic = AppearanceManager.paletteSeed(palette) == AppearanceManager.PALETTE_DYNAMIC &&
                            AppearanceManager.dynamicColorSupported()
                        item {
                            OverlayDropdownPreference(
                                title = stringResource(R.string.appearance_section_variant),
                                summary = if (isDynamic) stringResource(R.string.appearance_coui_dynamic_variant_note) else null,
                                startAction = { AppearanceRowIcon(CouiSemanticIcons.ContrastRes, colors.violet) },
                                items = variantItems,
                                selectedIndex = if (isDynamic) {
                                    0
                                } else {
                                    AppearanceManager.VARIANTS.indexOf(variant).coerceAtLeast(0)
                                },
                                enabled = !isDynamic,
                                onSelectedIndexChange = { index ->
                                    val next = AppearanceManager.VARIANTS.getOrNull(index)
                                        ?: return@OverlayDropdownPreference
                                    variant = next
                                    AppearanceManager.setVariant(context, next)
                                    refreshTheme()
                                },
                            )
                        }
                    }
                    item {
                        SwitchPreference(
                            title = stringResource(R.string.appearance_coui_follow_material),
                            summary = stringResource(R.string.appearance_coui_follow_material_desc),
                            startAction = { AppearanceRowIcon(R.drawable.ic_style_coui, colors.azure) },
                            checked = followMaterial,
                            onCheckedChange = {
                                followMaterial = it
                                AppearanceManager.setCouiFollowMaterial(context, it)
                                refreshTheme()
                            },
                        )
                    }
                }
            }
        }

        },
        rightContent = {
        item(key = "font") {
            val snappedPct = (fontSliderValue / 0.05f).roundToInt() * 5
            PreferenceCategory(title = stringResource(R.string.appearance_section_font))
            Card(modifier = Modifier.padding(horizontal = 16.dp).padding(bottom = 16.dp)) {
                CardListGroup {
                    item {
                        SliderPreference(
                            value = fontSliderValue,
                            onValueChange = { raw ->
                                val snapped = ((raw / 0.05f).roundToInt() * 0.05f).coerceIn(0.85f, 1.35f)
                                fontSliderValue = snapped
                            },
                            onValueChangeFinished = {
                                val snapped = ((fontSliderValue / 0.05f).roundToInt() * 0.05f).coerceIn(0.85f, 1.35f)
                                if (abs(snapped - fontScale) > 0.001f) {
                                    fontScale = snapped
                                    AppearanceManager.setFontScale(context, snapped)
                                    refreshTheme()
                                }
                            },
                            title = stringResource(R.string.appearance_display_size),
                            summary = stringResource(R.string.appearance_option_font_desc),
                            valueText = "${snappedPct}%",
                            valueRange = 0.85f..1.35f,
                            steps = 9,
                        )
                    }
                }
            }
        }

        item(key = "experience") {
            PreferenceCategory(title = stringResource(R.string.appearance_section_experience))
            Card(modifier = Modifier.padding(horizontal = 16.dp).padding(bottom = 16.dp)) {
                CardListGroup {
                    item {
                        OverlayDropdownPreference(
                            title = stringResource(R.string.appearance_motion),
                            summary = stringResource(R.string.appearance_coui_motion_desc),
                            startAction = { AppearanceRowIcon(CouiSemanticIcons.MotionRes, colors.primary) },
                            items = motionItems,
                            selectedIndex = motionScales.indices.minByOrNull {
                                abs(motionScales[it] - motionScale)
                            } ?: 1,
                            onSelectedIndexChange = { index ->
                                val next = motionScales.getOrNull(index) ?: return@OverlayDropdownPreference
                                motionScale = next
                                AppearanceManager.setMotionScale(context, next)
                                refreshTheme()
                            },
                        )
                    }
                    item {
                        SwitchPreference(
                            title = stringResource(R.string.appearance_haptics),
                            summary = stringResource(R.string.appearance_haptics_desc),
                            startAction = { AppearanceRowIcon(CouiSemanticIcons.VibrationRes, colors.orange) },
                            checked = hapticsEnabled,
                            onCheckedChange = {
                                hapticsEnabled = it
                                AppearanceManager.setHapticsEnabled(context, it)
                            },
                        )
                    }
                    item {
                        OverlayDropdownPreference(
                            title = stringResource(R.string.appearance_haptic_level),
                            startAction = { CouiRowVectorIcon(CouiSemanticIcons.Tune, colors.violet) },
                            items = hapticItems,
                            selectedIndex = hapticLevels.indexOf(hapticLevel).coerceAtLeast(0),
                            enabled = hapticsEnabled,
                            onSelectedIndexChange = { index ->
                                val next = hapticLevels.getOrNull(index) ?: return@OverlayDropdownPreference
                                hapticLevel = next
                                AppearanceManager.setHapticLevel(context, next)
                            },
                        )
                    }
                    item {
                        val enabledSceneCount = listOf(hapticGesture, hapticNav, hapticPager, hapticAction).count { it }
                        ArrowPreference(
                            title = stringResource(R.string.appearance_haptic_scenes),
                            summary = stringResource(R.string.appearance_haptic_scenes_summary, enabledSceneCount),
                            startAction = { CouiRowDrawableIcon(CouiSemanticIcons.ScenesRes, colors.primary) },
                            enabled = hapticsEnabled,
                            onClick = { showHapticScenesSheet = true },
                        )
                    }
                    item {
                        val motionsOn = motionScale > AppearanceManager.MOTION_OFF + 0.01f
                        val pageBlurEffective = pageBlurSupported && motionsOn
                        SwitchPreference(
                            title = stringResource(R.string.appearance_blur),
                            summary = stringResource(
                                when {
                                    !pageBlurSupported -> R.string.appearance_blur_unavailable
                                    !motionsOn -> R.string.appearance_blur_motion_off
                                    else -> R.string.appearance_blur_desc
                                },
                            ),
                            startAction = { CouiRowVectorIcon(CouiSemanticIcons.Layers, colors.cyan) },
                            checked = blur && pageBlurEffective,
                            enabled = pageBlurEffective,
                            onCheckedChange = {
                                blur = it
                                AppearanceManager.setBlurEnabled(context, it)
                                refreshTheme()
                            },
                        )
                    }
                    item {
                        SwitchPreference(
                            title = stringResource(R.string.appearance_material_blur),
                            summary = stringResource(
                                if (materialBlurAvailable) R.string.appearance_material_blur_desc
                                else R.string.appearance_material_blur_unavailable,
                            ),
                            startAction = { AppearanceRowIcon(R.drawable.ic_glass, colors.azure) },
                            checked = materialBlur && materialBlurAvailable,
                            enabled = materialBlurAvailable,
                            onCheckedChange = {
                                materialBlur = it
                                AppearanceManager.setCouiMaterialBlurEnabled(context, it)
                                refreshTheme()
                            },
                        )
                    }
                    if (materialBlurAvailable) {
                        item {
                            OverlayDropdownPreference(
                                title = stringResource(R.string.appearance_blur_strength),
                                summary = stringResource(R.string.appearance_blur_strength_desc),
                                startAction = { CouiRowVectorIcon(CouiSemanticIcons.Filter, colors.cyan) },
                                items = blurStrengthItems,
                                selectedIndex = blurStrengths.indexOf(blurStrength).coerceAtLeast(0),
                                enabled = materialBlur,
                                onSelectedIndexChange = { index ->
                                    val next = blurStrengths.getOrNull(index) ?: return@OverlayDropdownPreference
                                    blurStrength = next
                                    AppearanceManager.setCouiBlurStrength(context, next)
                                    refreshTheme()
                                },
                            )
                        }
                    }
                    item {
                        SwitchPreference(
                            title = stringResource(R.string.appearance_coui_rim_light),
                            summary = stringResource(R.string.appearance_coui_rim_light_desc),
                            startAction = { AppearanceRowIcon(R.drawable.ic_rim_light, colors.violet) },
                            checked = rimLight,
                            onCheckedChange = {
                                rimLight = it
                                AppearanceManager.setCouiRimLightEnabled(context, it)
                                refreshTheme()
                            },
                        )
                    }
                }
            }
        }
        },
    )
}

/** F-13：COUI 外观页实时预览卡，随主题、调色板与 85%–135% 字号滑块即时刷新。 */
@Composable
private fun CouiAppearancePreviewCard(
    paletteLabel: String,
    followMaterial: Boolean,
    previewFontScale: Float,
    appliedFontScale: Float,
) {
    val colors = COUITheme.colorScheme
    val targetScale = previewFontScale.coerceIn(0.85f, 1.35f)
    // CouiAppTheme 已将已提交的 appFontScale 注入 LocalDensity.fontScale，预览卡片仅叠加相对差值，
    // 防止在松手提交后产生双重缩放与跳变。
    val ratio = targetScale / appliedFontScale.coerceIn(0.85f, 1.35f)
    Card(modifier = Modifier.padding(horizontal = 16.dp).padding(top = 8.dp, bottom = 16.dp)) {
        Column(modifier = Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(12.dp).clip(CircleShape).background(colors.primary))
                    Box(Modifier.size(12.dp).clip(CircleShape).background(colors.azure))
                    Box(Modifier.size(12.dp).clip(CircleShape).background(colors.violet))
                    Box(Modifier.size(12.dp).clip(CircleShape).background(colors.green))
                }
                Box(modifier = Modifier.clip(RoundedCornerShape(999.dp)).background(colors.primary.copy(alpha = 0.14f)).padding(horizontal = 10.dp, vertical = 4.dp)) {
                    Text(text = if (followMaterial) paletteLabel else "COUI 17", style = COUITheme.textStyles.caption, color = colors.primary, fontWeight = FontWeight.Medium)
                }
            }
            Text(text = stringResource(R.string.app_name), style = COUITheme.textStyles.bodyL.copy(fontSize = (16f * ratio).sp, fontWeight = FontWeight.SemiBold), color = colors.labelPrimary)
            Text(text = stringResource(R.string.appearance_option_font_desc), style = COUITheme.textStyles.bodyS.copy(fontSize = (13f * ratio).sp, lineHeight = (19f * ratio).sp), color = colors.labelSecondary)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Box(modifier = Modifier.clip(RoundedCornerShape(10.dp)).background(colors.primary).padding(horizontal = 12.dp, vertical = 6.dp)) {
                    Text(text = "${(targetScale * 100f).roundToInt()}%", style = COUITheme.textStyles.caption, color = Color.White, fontWeight = FontWeight.SemiBold)
                }
                Box(modifier = Modifier.clip(RoundedCornerShape(10.dp)).background(colors.backgroundWithCard).padding(horizontal = 12.dp, vertical = 6.dp)) {
                    Text(text = stringResource(R.string.appearance_title), style = COUITheme.textStyles.caption, color = colors.labelPrimary)
                }
            }
        }
    }
}

@Composable
private fun AppearanceRowIcon(resId: Int, tint: Color) {
    Icon(
        painter = painterResource(resId),
        contentDescription = null,
        tint = tint,
        modifier = Modifier.size(24.dp),
    )
}
