package com.auramusic.wiki.classic

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.auramusic.wiki.classic.coui.panelBlur
import io.github.suqi8.coui.kmp.basic.Icon
import io.github.suqi8.coui.kmp.blur.MaterialBlurDefaults
import io.github.suqi8.coui.kmp.icon.COUIIcons
import io.github.suqi8.coui.kmp.icon.extended.Close
import io.github.suqi8.coui.kmp.icon.extended.Refresh
import kotlinx.coroutines.launch

/**
 * COUI 风格年度报告模块编排底部抽屉。
 *
 * 特性：
 * - 在 API 33+ 且开启 COUI 模糊时自动采样年报页面 Backdrop 呈现真实毛玻璃底板，API 26–32 优雅回落至不透明材质；
 * - 提供「完整回顾 / 精简分享 / 自定义」三种一键预设与分组开关卡片；
 * - 严格展示四态数据状态（可用 / 本年暂无 / 暂不支持 / 加载失败），对加载失败模块提供刷新重试入口；
 * - 切换任意开关即时重排故事页与进度分段，绝不重复发起已加载数据的网络请求。
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun AnnualReportModuleOrchestratorSheet(
    visible: Boolean,
    modules: List<AnnualReportStoryModule>,
    config: AnnualReportModuleConfig,
    activePageCount: Int,
    theme: StoryVisualTheme,
    motionEnabled: Boolean = true,
    onSelectPreset: (AnnualReportPreset) -> Unit,
    onToggleModule: (AnnualModuleId, Boolean) -> Unit,
    onRetryRefresh: () -> Unit,
    onDismiss: () -> Unit,
) {
    BackHandler(enabled = visible, onBack = onDismiss)

    val view = LocalView.current
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()
    val listState = rememberLazyListState()
    val blur = panelBlur(MaterialBlurDefaults::bottomSheet)
    val sheetShape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
    val dragOffsetPx = remember { Animatable(0f) }
    val dismissThresholdPx = with(density) { 120.dp.toPx() }

    LaunchedEffect(visible) {
        if (visible) {
            dragOffsetPx.snapTo(0f)
        }
    }

    val availableCount = remember(modules) {
        modules.count { it.availability == AnnualModuleAvailability.AVAILABLE }
    }
    val enabledCount = remember(modules) {
        modules.count { it.isEffectivelyEnabled }
    }
    val grouped = remember(modules) {
        AnnualModuleGroup.entries.map { g -> g to modules.filter { it.id.group == g } }
    }

    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(tween(if (motionEnabled) 210 else 0)),
        exit = fadeOut(tween(if (motionEnabled) 170 else 0)),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = if (theme.isDark) 0.56f else 0.36f))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onDismiss,
                ),
            contentAlignment = Alignment.BottomCenter,
        ) {
            Column(
                modifier = Modifier
                    .animateEnterExit(
                        enter = slideInVertically(
                            animationSpec = if (motionEnabled) {
                                spring(dampingRatio = 0.86f, stiffness = 420f)
                            } else {
                                tween(0)
                            },
                            initialOffsetY = { it },
                        ) + fadeIn(tween(if (motionEnabled) 180 else 0)),
                        exit = slideOutVertically(
                            animationSpec = tween(
                                durationMillis = if (motionEnabled) 200 else 0,
                                easing = FastOutSlowInEasing,
                            ),
                            targetOffsetY = { it },
                        ) + fadeOut(tween(if (motionEnabled) 150 else 0)),
                    )
                    .graphicsLayer {
                        translationY = dragOffsetPx.value.coerceAtLeast(0f)
                    }
                    .widthIn(max = 600.dp)
                    .fillMaxWidth()
                    .fillMaxHeight(0.84f)
                    .clip(sheetShape)
                    .then(
                        if (blur != null) {
                            blur.backgroundModifier
                        } else {
                            Modifier.background(theme.surfaceElevated)
                        },
                    )
                    .border(1.dp, theme.border, sheetShape)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = {},
                    )
                    .navigationBarsPadding()
                    .padding(top = 10.dp),
            ) {
                // 顶部拖拽指示条与头部区域（支持下拉关闭手势 + 阻尼回弹）
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .pointerInput(motionEnabled) {
                            detectVerticalDragGestures(
                                onVerticalDrag = { _, dragAmount ->
                                    scope.launch {
                                        val next = (dragOffsetPx.value + dragAmount).coerceAtLeast(0f)
                                        dragOffsetPx.snapTo(next)
                                    }
                                },
                                onDragEnd = {
                                    scope.launch {
                                        if (dragOffsetPx.value >= dismissThresholdPx) {
                                            HapticsManager.tap(view)
                                            onDismiss()
                                        } else {
                                            dragOffsetPx.animateTo(
                                                targetValue = 0f,
                                                animationSpec = spring(
                                                    dampingRatio = Spring.DampingRatioMediumBouncy,
                                                    stiffness = Spring.StiffnessMedium,
                                                ),
                                            )
                                        }
                                    }
                                },
                                onDragCancel = {
                                    scope.launch {
                                        dragOffsetPx.animateTo(0f)
                                    }
                                },
                            )
                        },
                ) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.CenterHorizontally)
                            .size(width = 38.dp, height = 4.dp)
                            .clip(CircleShape)
                            .background(theme.onMuted.copy(alpha = 0.32f)),
                    )

                    // 头部标题与实时统计
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "编排你的年度故事",
                                style = MaterialTheme.typography.titleMedium,
                                color = theme.onBackground,
                                fontWeight = FontWeight.Bold,
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            AnimatedContent(
                                targetState = "当前共 $activePageCount 页故事 · 已启用 $enabledCount / $availableCount 项可用模块",
                                transitionSpec = { fadeIn(tween(180)) togetherWith fadeOut(tween(140)) },
                                label = "orchestratorSummary",
                            ) { text ->
                                Text(
                                    text = text,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = theme.onMuted,
                                )
                            }
                        }
                        Box(
                            modifier = Modifier
                                .size(44.dp)
                                .clip(CircleShape)
                                .clickable {
                                    HapticsManager.tap(view)
                                    onDismiss()
                                }
                                .semantics { contentDescription = "关闭模块编排" },
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = COUIIcons.Close,
                                contentDescription = null,
                                tint = theme.onBackground,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                }

                // 三种预设一键切换（平滑色彩过渡）
                FlowRow(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    for (preset in AnnualReportPreset.entries) {
                        val selected = config.preset == preset
                        val shape = RoundedCornerShape(14.dp)
                        val chipBg by animateColorAsState(
                            targetValue = if (selected) {
                                theme.primary.copy(alpha = if (theme.isDark) 0.28f else 0.16f)
                            } else {
                                theme.surfaceCard.copy(alpha = if (theme.isDark) 0.72f else 0.90f)
                            },
                            animationSpec = tween(if (motionEnabled) 180 else 0),
                            label = "presetBg",
                        )
                        val chipBorder by animateColorAsState(
                            targetValue = if (selected) theme.primary else theme.border,
                            animationSpec = tween(if (motionEnabled) 180 else 0),
                            label = "presetBorder",
                        )
                        Surface(
                            shape = shape,
                            color = chipBg,
                            modifier = Modifier
                                .clip(shape)
                                .border(
                                    width = if (selected) 1.5.dp else 1.dp,
                                    color = chipBorder,
                                    shape = shape,
                                )
                                .clickable {
                                    HapticsManager.tap(view)
                                    onSelectPreset(preset)
                                },
                        ) {
                            Text(
                                text = preset.label,
                                style = MaterialTheme.typography.labelMedium,
                                color = if (selected) theme.primary else theme.onBackground,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 9.dp),
                            )
                        }
                    }
                }

                Text(
                    text = config.preset.desc,
                    style = MaterialTheme.typography.labelSmall,
                    color = theme.onMuted,
                    modifier = Modifier.padding(horizontal = 18.dp, vertical = 4.dp),
                )

                Spacer(modifier = Modifier.height(6.dp))

                // 分组模块列表（接入统一滚动边缘渐隐，末项绝不被裁）
                LazyColumn(
                    state = listState,
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .annualReportScrollEdgeEffect(listState),
                ) {
                    for ((group, groupModules) in grouped) {
                        item(key = "group_${group.name}") {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .animateContentSize(),
                            ) {
                                Text(
                                    text = group.title,
                                    style = MaterialTheme.typography.labelLarge,
                                    color = theme.primary,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(horizontal = 4.dp),
                                )
                                Spacer(modifier = Modifier.height(2.dp))
                                Text(
                                    text = group.subtitle,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = theme.onMuted,
                                    modifier = Modifier.padding(horizontal = 4.dp),
                                )
                                Spacer(modifier = Modifier.height(8.dp))

                                val cardShape = RoundedCornerShape(22.dp)
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(cardShape)
                                        .background(theme.surfaceCard.copy(alpha = if (theme.isDark) 0.86f else 0.96f))
                                        .border(1.dp, theme.border, cardShape)
                                        .padding(horizontal = 14.dp, vertical = 6.dp),
                                ) {
                                    groupModules.forEachIndexed { idx, mod ->
                                        if (idx > 0) {
                                            Box(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .height(0.8.dp)
                                                    .background(theme.border.copy(alpha = 0.65f)),
                                            )
                                        }
                                        OrchestratorModuleRow(
                                            module = mod,
                                            theme = theme,
                                            onToggle = { checked ->
                                                HapticsManager.tap(view)
                                                onToggleModule(mod.id, checked)
                                            },
                                            onRetryRefresh = onRetryRefresh,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun OrchestratorModuleRow(
    module: AnnualReportStoryModule,
    theme: StoryVisualTheme,
    onToggle: (Boolean) -> Unit,
    onRetryRefresh: () -> Unit,
) {
    val badgeColor = when (module.availability) {
        AnnualModuleAvailability.AVAILABLE -> theme.success
        AnnualModuleAvailability.EMPTY -> theme.onMuted
        AnnualModuleAvailability.UNAVAILABLE -> theme.secondary
        AnnualModuleAvailability.ERROR -> theme.danger
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .semantics(mergeDescendants = true) {
                contentDescription = module.accessibilityDescription
            }
            .padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = module.id.title,
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (module.availability == AnnualModuleAvailability.AVAILABLE) {
                        theme.onBackground
                    } else {
                        theme.onBackground.copy(alpha = 0.68f)
                    },
                    fontWeight = FontWeight.SemiBold,
                )
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(badgeColor.copy(alpha = if (theme.isDark) 0.22f else 0.12f))
                        .padding(horizontal = 7.dp, vertical = 2.dp),
                ) {
                    Text(
                        text = if (module.id.required) "必备" else module.availability.badgeLabel,
                        style = MaterialTheme.typography.labelSmall,
                        color = if (module.id.required) theme.primary else badgeColor,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 10.sp,
                    )
                }
            }

            Spacer(modifier = Modifier.height(3.dp))
            Text(
                text = module.id.description,
                style = MaterialTheme.typography.labelSmall,
                color = theme.onMuted,
                lineHeight = 16.sp,
            )

            if (module.dataSummary.isNotEmpty()) {
                Spacer(modifier = Modifier.height(3.dp))
                Text(
                    text = module.dataSummary,
                    style = MaterialTheme.typography.labelSmall,
                    color = theme.primary,
                    fontWeight = FontWeight.Medium,
                    lineHeight = 16.sp,
                )
            }

            if (module.unavailableReason.isNotEmpty()) {
                Spacer(modifier = Modifier.height(3.dp))
                Text(
                    text = module.unavailableReason,
                    style = MaterialTheme.typography.labelSmall,
                    color = if (module.availability == AnnualModuleAvailability.ERROR) theme.danger else theme.onMuted,
                    lineHeight = 16.sp,
                )
                if (module.availability == AnnualModuleAvailability.ERROR) {
                    TextButton(
                        onClick = onRetryRefresh,
                        contentPadding = PaddingValues(horizontal = 0.dp, vertical = 2.dp),
                    ) {
                        Icon(
                            imageVector = COUIIcons.Refresh,
                            contentDescription = null,
                            tint = theme.primary,
                            modifier = Modifier.size(13.dp),
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = "刷新重试",
                            style = MaterialTheme.typography.labelSmall,
                            color = theme.primary,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.width(10.dp))
        Switch(
            checked = module.isEffectivelyEnabled,
            enabled = module.canToggle,
            onCheckedChange = onToggle,
        )
    }
}
