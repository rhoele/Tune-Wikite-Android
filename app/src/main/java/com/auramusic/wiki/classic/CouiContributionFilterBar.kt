package com.auramusic.wiki.classic

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.auramusic.wiki.classic.coui.LocalPageBackdrop
import com.auramusic.wiki.classic.coui.couiOfficialTouchMotion
import io.github.suqi8.coui.kmp.basic.Icon
import io.github.suqi8.coui.kmp.basic.TabRow
import io.github.suqi8.coui.kmp.basic.TabRowDefaults
import io.github.suqi8.coui.kmp.basic.Text
import io.github.suqi8.coui.kmp.icon.COUIIcons
import io.github.suqi8.coui.kmp.icon.extended.ExpandMore
import io.github.suqi8.coui.kmp.theme.COUITheme
import io.github.suqi8.coui.kmp.theme.Colors
import io.github.suqi8.coui.kmp.utils.CouiHapticEffect
import io.github.suqi8.coui.kmp.utils.rememberCouiHaptic

private val ContributionTypeLabels: List<String> = NetEaseWikiClient.TYPE_LABELS.toList()
private val SubTabPressSpring = spring<Float>(dampingRatio = 0.72f, stiffness = 520f)

// 对齐 COUI 2.1.0 ChipTab 官方弹簧阻尼参数
private val SubTabRevealSpring = spring<Float>(dampingRatio = 0.80f, stiffness = 260f)
private val SubTabRowExpandSpring = spring<androidx.compose.ui.unit.IntSize>(
    dampingRatio = 0.86f,
    stiffness = 400f,
)
private val SubTabRowSlideSpring = spring<androidx.compose.ui.unit.IntOffset>(
    dampingRatio = 0.88f,
    stiffness = 420f,
)

/**
 * 定制化 COUI 贡献页两层筛选标签栏（对照原版 `TabLayout` + `ChipGroup` 全面视觉与动效升级）：
 *
 * 1. **主标签栏（贡献分类）**：复用 COUI 原生 `TabRow` 弹性下划线指示器，吸顶态自动提亮未选中文字对比度，
 *    叠加基于 `BlendMode.DstIn` 的动态双向水平边缘羽化（与下方磨砂光晕零色块断层融合），并支持与内联实例
 *    0px 跳变同步横向滚动位置；
 * 2. **副标签栏（审核状态）**：采用定制化 `CouiStatusSubTabChip`（24/18dp 超椭圆曲率 + COUI 原生
 *    `couiPressScale` + 弹性色点展开），吸顶透明态自动切换为高不透明磨砂实体托底（浅色 94% 卡片底 + 细描边，
 *    深色 92% 抬升底 + ColorOS 17 轮廓高光边），选中态全部以语义柔和底与实底预合成（96% 不透明），彻底阻断
 *    下方贡献卡片滚动穿透文字，大幅提升透明场景下的可读性；
 * 3. **收起态状态回显胶囊**：副标签栏向下滑动收起且当前存在非「全部」筛选时，主标签栏右侧弹性浮现紧凑
 *    状态胶囊（支持 360° 全方向 `couiOfficialTouchMotion`），随时提示当前筛选态且轻点即刻展开副标签栏。
 */
@Composable
internal fun ContributionFilterBar(
    selectedType: Int,
    selectedStatus: Int?,
    showStatusRow: Boolean,
    pinned: Boolean,
    typeListState: LazyListState = rememberLazyListState(),
    statusScrollState: ScrollState = rememberScrollState(),
    onSelectType: (Int) -> Unit,
    onSelectStatus: (Int?) -> Unit,
    onExpandStatusRow: () -> Unit = {},
) {
    val context = LocalContext.current
    val colors = COUITheme.colorScheme
    val isDark = colors.isDark
    val hasBackdrop = LocalPageBackdrop.current != null
    val rawHaptic = rememberCouiHaptic()
    val triggerSwitchHaptic = remember(context, rawHaptic) {
        {
            if (HapticsManager.sceneEnabled(context, WikiPrefs.KEY_HAPTIC_SCENE_NAV)) {
                rawHaptic(CouiHapticEffect.Switch)
            }
        }
    }

    val selectedTypeIndex = remember(selectedType) {
        NetEaseWikiClient.TYPE_VALUES.indexOf(selectedType).coerceAtLeast(0)
    }
    val selectedStatusIndex = remember(selectedStatus) {
        NetEaseWikiClient.STATUS_VALUES.indexOf(selectedStatus).coerceAtLeast(0)
    }

    // 主标签栏吸顶态适度提亮未选中文字，确保叠在半透明磨砂光晕上依然清晰锐利
    val unselectedTabColor = if (pinned) {
        colors.labelPrimary.copy(alpha = if (isDark) 0.72f else 0.66f)
    } else {
        colors.labelSecondary
    }
    val tabRowColors = TabRowDefaults.underlineColors(
        trackColor = Color.Transparent,
        indicatorColor = colors.primary,
        contentColor = unselectedTabColor,
        selectedContentColor = colors.labelPrimary,
    )

    val showCompactStatusPill = pinned && !showStatusRow && selectedStatus != null

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .then(
                if (pinned && !hasBackdrop) {
                    // 关闭模糊或 API 26–32 无 TopAppBarGlow 时，吸顶栏自动回落为不透明表面，杜绝透明压字
                    Modifier.background(colors.backgroundWithCard)
                } else {
                    Modifier
                },
            )
            .then(
                if (pinned) {
                    Modifier.clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = {},
                    )
                } else {
                    Modifier
                },
            ),
    ) {
        // 第一层：主分类标签栏 + 收起态筛选回显胶囊
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 4.dp, bottom = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TabRow(
                tabs = ContributionTypeLabels,
                selectedTabIndex = selectedTypeIndex,
                onTabSelected = { index ->
                    val value = NetEaseWikiClient.TYPE_VALUES.getOrNull(index) ?: return@TabRow
                    triggerSwitchHaptic()
                    onSelectType(value)
                },
                colors = tabRowColors,
                listState = typeListState,
                itemSpacing = 14.dp,
                horizontalMargin = 16.dp,
                modifier = Modifier.weight(1f),
            )
            AnimatedVisibility(
                visible = showCompactStatusPill,
                enter = fadeIn(tween(180)) +
                    scaleIn(initialScale = 0.86f, animationSpec = SubTabRevealSpring) +
                    expandHorizontally(expandFrom = Alignment.End),
                exit = fadeOut(tween(120)) +
                    scaleOut(targetScale = 0.86f, animationSpec = tween(120)) +
                    shrinkHorizontally(shrinkTowards = Alignment.End),
            ) {
                val statusLabel = NetEaseWikiClient.STATUS_LABELS.getOrNull(selectedStatusIndex).orEmpty()
                if (statusLabel.isNotEmpty() && selectedStatus != null) {
                    CompactActiveStatusPill(
                        status = selectedStatus,
                        label = statusLabel,
                        onClick = {
                            triggerSwitchHaptic()
                            onExpandStatusRow()
                        },
                        modifier = Modifier.padding(start = 6.dp, end = 14.dp),
                    )
                }
            }
        }

        // 第二层：定制化审核状态副标签栏（从主标签下方层次滑出/收回，透明态高可视度实体化托底）
        AnimatedVisibility(
            visible = showStatusRow,
            modifier = Modifier.clipToBounds(),
            enter = expandVertically(
                animationSpec = SubTabRowExpandSpring,
                expandFrom = Alignment.Top,
            ) + slideInVertically(
                animationSpec = SubTabRowSlideSpring,
                initialOffsetY = { -it / 3 },
            ) + fadeIn(animationSpec = tween(durationMillis = 170)),
            exit = shrinkVertically(
                animationSpec = SubTabRowExpandSpring,
                shrinkTowards = Alignment.Top,
            ) + slideOutVertically(
                animationSpec = SubTabRowSlideSpring,
                targetOffsetY = { -it / 3 },
            ) + fadeOut(animationSpec = tween(durationMillis = 120)),
        ) {
            // 仅 6 颗固定审核状态胶囊：使用零 Subcompose 开销的 horizontalScroll Row，
            // 彻底消除吸顶挂载瞬间 LazyRow SubcomposeLayout 引发的单帧掉帧尖峰。
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(statusScrollState)
                    .padding(horizontal = 16.dp)
                    .padding(top = 4.dp, bottom = 9.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                for (index in NetEaseWikiClient.STATUS_VALUES.indices) {
                    val statusVal = NetEaseWikiClient.STATUS_VALUES[index]
                    val selected = selectedStatus == statusVal
                    CouiStatusSubTabChip(
                        label = NetEaseWikiClient.STATUS_LABELS[index],
                        status = statusVal,
                        selected = selected,
                        pinned = pinned,
                        onClick = {
                            triggerSwitchHaptic()
                            onSelectStatus(statusVal)
                        },
                    )
                }
            }
        }

        if (pinned && !hasBackdrop) {
            // 仅在关闭模糊或低版本不透明回退模式下绘制细分隔线（与原生 COUI TopAppBar showDivider = !hasGlow 严格一致），
            // 开启模糊时由唯一一体化 TopAppBarGlow 自然羽化过渡，彻底消除底部硬接缝。
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(0.5.dp)
                    .background(
                        if (isDark) {
                            Color.White.copy(alpha = 0.12f)
                        } else {
                            colors.divider.copy(alpha = 0.48f)
                        },
                    ),
            )
        }
    }
}

/**
 * 定制化 COUI 副标签页胶囊：
 * - 超椭圆曲率 `SquircleShape(18.dp)` + 原生 `couiPressScale` 按压缩放（不干扰横向滑动）；
 * - 吸顶态（`pinned = true`）下无论选中或未选中均保持 92%–96% 高不透明度实体托底与清晰边缘轮廓光，
 *   彻底避免下方滚动卡片的封面与文字透穿胶囊影响可读性；
 * - 选中时左侧弹性展开 `6.dp` 语义圆点指示器，与卡片状态徽章形成直观色彩对应。
 */
@Composable
private fun CouiStatusSubTabChip(
    label: String,
    status: Int?,
    selected: Boolean,
    pinned: Boolean,
    onClick: () -> Unit,
) {
    val colors = COUITheme.colorScheme
    val isDark = colors.isDark
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val pressScale by animateFloatAsState(
        targetValue = if (pressed) 0.94f else 1f,
        animationSpec = SubTabPressSpring,
        label = "subTabPressScale",
    )

    val accent = statusAccentColor(status, colors)
    val solidSurface = remember(colors.cardBackground, colors.backgroundElevatedWithCard, colors.background, isDark) {
        if (isDark) {
            colors.backgroundElevatedWithCard.compositeOver(colors.background)
        } else {
            colors.cardBackground.compositeOver(colors.background)
        }
    }

    val targetContainer = when {
        selected -> {
            val tintAlpha = when {
                isDark -> 0.24f
                status == Contribution.STATUS_APPROVED -> 0.16f
                else -> 0.13f
            }
            val blended = accent.copy(alpha = tintAlpha).compositeOver(solidSurface)
            blended.copy(alpha = if (pinned) 0.96f else 1f)
        }
        pinned -> solidSurface.copy(alpha = if (isDark) 0.92f else 0.94f)
        else -> colors.container4
    }

    val targetBorderColor = when {
        selected -> accent.copy(alpha = if (isDark) 0.56f else 0.38f)
        pinned -> if (isDark) Color.White.copy(alpha = 0.18f) else colors.divider.copy(alpha = 0.72f)
        else -> if (isDark) Color.White.copy(alpha = 0.06f) else colors.divider.copy(alpha = 0.28f)
    }

    val targetContentColor = when {
        selected -> accent
        pinned -> colors.labelPrimary.copy(alpha = if (isDark) 0.90f else 0.86f)
        else -> colors.labelSecondary
    }

    val containerColor by animateColorAsState(
        targetValue = targetContainer,
        animationSpec = tween(durationMillis = 180),
        label = "subTabContainer",
    )
    val borderColor by animateColorAsState(
        targetValue = targetBorderColor,
        animationSpec = tween(durationMillis = 180),
        label = "subTabBorder",
    )
    val contentColor by animateColorAsState(
        targetValue = targetContentColor,
        animationSpec = tween(durationMillis = 160),
        label = "subTabContent",
    )
    val borderWidth = if (selected) 1.dp else 0.75.dp

    // 34dp 高度全圆角胶囊直接使用硬件解析 `CircleShape`（background + border 单次 Skia 硬件 DRRect 绘制，
    // 零 RuntimeShader 编译、零 SW Path Mask），配合单浮点 pressScale 保障 120Hz 零掉帧。
    Row(
        modifier = Modifier
            .then(
                if (pressScale != 1f) {
                    Modifier.graphicsLayer {
                        scaleX = pressScale
                        scaleY = pressScale
                    }
                } else {
                    Modifier
                },
            )
            .height(34.dp)
            .background(containerColor, CircleShape)
            .border(width = borderWidth, color = borderColor, shape = CircleShape)
            .clip(CircleShape)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick,
            )
            .padding(horizontal = 13.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        AnimatedVisibility(
            visible = selected,
            enter = expandHorizontally(expandFrom = Alignment.Start) +
                scaleIn(initialScale = 0.35f, animationSpec = SubTabRevealSpring) +
                fadeIn(tween(150)),
            exit = shrinkHorizontally(shrinkTowards = Alignment.Start) +
                scaleOut(targetScale = 0.35f, animationSpec = tween(110)) +
                fadeOut(tween(110)),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(6.dp)
                        .clip(CircleShape)
                        .background(accent),
                )
                Spacer(Modifier.width(6.dp))
            }
        }
        Text(
            text = label,
            style = COUITheme.textStyles.bodyS.copy(
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            ),
            color = contentColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/**
 * 副标签栏收起且当前处于非「全部」状态筛选时，在主标签栏右侧浮现的紧凑筛选胶囊：
 * 既避免收起后失去筛选态反馈，又支持一键展开副标签栏；挂载 `couiOfficialTouchMotion` 保持 360° 全方向果冻手感。
 */
@Composable
private fun CompactActiveStatusPill(
    status: Int,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = COUITheme.colorScheme
    val isDark = colors.isDark
    val accent = statusAccentColor(status, colors)
    val solidSurface = if (isDark) {
        colors.backgroundElevatedWithCard.compositeOver(colors.background)
    } else {
        colors.cardBackground.compositeOver(colors.background)
    }
    val bg = accent.copy(alpha = if (isDark) 0.24f else 0.14f)
        .compositeOver(solidSurface)
        .copy(alpha = 0.96f)
    val borderColor = accent.copy(alpha = if (isDark) 0.56f else 0.40f)

    Row(
        modifier = modifier
            .couiOfficialTouchMotion(pressScaleEnabled = true, claimDrag = true)
            .height(30.dp)
            .background(bg, CircleShape)
            .border(width = 1.dp, color = borderColor, shape = CircleShape)
            .clip(CircleShape)
            .clickable(onClick = onClick)
            .padding(start = 10.dp, end = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(6.dp)
                .clip(CircleShape)
                .background(accent),
        )
        Spacer(Modifier.width(5.dp))
        Text(
            text = label,
            style = COUITheme.textStyles.bodyXS.copy(fontWeight = FontWeight.SemiBold),
            color = accent,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(Modifier.width(2.dp))
        Icon(
            imageVector = COUIIcons.ExpandMore,
            contentDescription = null,
            tint = accent,
            modifier = Modifier.size(14.dp),
        )
    }
}

/** 审核状态语义主色（浅色「已通过」使用高对比度深琥珀色满足 WCAG AA，深色沿用 COUI 高亮语义色）。 */
private fun statusAccentColor(status: Int?, c: Colors): Color = when (status) {
    Contribution.STATUS_APPROVED -> if (c.isDark) c.yellow else Color(0xFFB4690E)
    Contribution.STATUS_PARTIAL -> c.primary
    Contribution.STATUS_REJECTED -> c.error
    Contribution.STATUS_PENDING,
    Contribution.STATUS_AUDITING,
    -> c.violet
    else -> c.primary
}
