package com.auramusic.wiki.classic

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.auramusic.wiki.classic.coui.CouiActivity
import com.auramusic.wiki.classic.coui.CouiCircleIconButton
import com.auramusic.wiki.classic.coui.CouiPage
import com.auramusic.wiki.classic.coui.couiOfficialTouchMotion
import com.auramusic.wiki.classic.coui.isWideWindow
import io.github.suqi8.coui.kmp.basic.HorizontalDivider
import io.github.suqi8.coui.kmp.basic.Icon
import io.github.suqi8.coui.kmp.basic.SnackbarHostState
import io.github.suqi8.coui.kmp.basic.Text
import io.github.suqi8.coui.kmp.icon.COUIIcons
import io.github.suqi8.coui.kmp.icon.extended.ExpandMore
import io.github.suqi8.coui.kmp.theme.COUITheme
import io.github.suqi8.coui.kmp.utils.CouiHapticEffect
import io.github.suqi8.coui.kmp.utils.rememberCouiHaptic
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.launch

/**
 * 未通过原因归档页（COUI）。
 *
 * 严格对齐原版 `RejectReasonsActivity` 交互、层次与动效，并采用纯硬件解析圆角保障 120Hz 满帧滚动：
 * - 汇总卡片为单行横向结构（语义图标 + 汇总统计/副标题 + 右侧 48dp 圆形同步按钮：短按增量、长按全量、
 *   空态 2s 呼吸缩放、同步时匀速旋转，空闲时 0 动画帧唤醒）；
 * - 项目类型分节卡采用 Tonal 色调容器与下方中性原因卡片明确分层，默认全部收起（严格遵循 v1.2.2 约定），
 *   展开/收起配合 `LazyColumn.animateItem` 弹簧位移淡入淡出与 180° 弹簧箭头旋转；
 * - 原因分组卡片与分节卡同宽（`16dp` 外边距），使用纯硬件 `RoundedCornerShape(20.dp)` 消除 81 张卡
 *   `SquircleShaderBrush` 逐卡 Shader 编译与离屏层掉帧；支持 4 色轮换语义图标底托（联动彩色图标底托偏好）、
 *   完整不截断原因文案、头部独立复制圆钮（360° 果冻形变）、40dp 圆形展开箭头与弹簧高度补间明细列表；
 * - 明细行单击复制通知原文、长按跳回 COUI「我的贡献」定位脉冲高亮；整页底部展示单次操作提示。
 */
class CouiRejectReasonsActivity : CouiActivity() {

    private var resumeTick by mutableIntStateOf(0)

    override fun onResume() {
        super.onResume()
        resumeTick++
    }

    override fun onStop() {
        super.onStop()
        RejectArchive.markSeen(this)
    }

    @Composable
    override fun Content() {
        CouiRejectReasonsScreen(onBack = { finish() }, resumeTick = resumeTick)
    }
}

private val RejectSummaryShape = RoundedCornerShape(24.dp)
private val RejectSectionShape = RoundedCornerShape(18.dp)
private val RejectGroupShape = RoundedCornerShape(20.dp)

private val RejectPlacementSpring = spring<IntOffset>(dampingRatio = 0.86f, stiffness = 360f)
private val RejectExpandSizeSpring = spring<IntSize>(dampingRatio = 0.86f, stiffness = 360f)
private val RejectArrowSpring = spring<Float>(dampingRatio = 0.80f, stiffness = 380f)

private val FallbackReasonIcons = intArrayOf(
    R.drawable.ic_report, R.drawable.ic_info, R.drawable.ic_category,
    R.drawable.ic_fact_check, R.drawable.ic_rule, R.drawable.ic_label,
    R.drawable.ic_bookmark, R.drawable.ic_priority_high,
)

@Immutable
private data class DecoratedRejectGroup(
    val key: String,
    val group: RejectArchive.Group,
    val iconRes: Int,
    val tileSlot: Int,
    val newCount: Int,
)

@Immutable
private data class RejectCategorySection(
    val category: Int,
    val groups: List<DecoratedRejectGroup>,
    val totalCount: Int,
    val newCount: Int,
)

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun CouiRejectReasonsScreen(onBack: () -> Unit, resumeTick: Int) {
    val context = LocalContext.current
    val colors = COUITheme.colorScheme
    val snackbarHostState = remember { SnackbarHostState() }
    val coroutineScope = rememberCoroutineScope()
    val rawHaptic = rememberCouiHaptic()
    val haptic: (CouiHapticEffect) -> Unit = remember(context, rawHaptic) {
        { effect ->
            if (AppearanceManager.hapticsEnabled(context)) {
                rawHaptic(effect)
            }
        }
    }

    val seenAt by remember {
        val prev = RejectArchive.seenAt(context)
        val effective = if (prev > 0L) prev else {
            val now = System.currentTimeMillis()
            RejectArchive.markSeen(context)
            now
        }
        mutableLongStateOf(effective)
    }

    var dataVersion by remember { mutableIntStateOf(0) }
    var syncing by remember { mutableStateOf(false) }

    val coloredTiles = remember(resumeTick) { AppearanceManager.iconTilesEnabled(context) }
    val rimLightEnabled = remember(resumeTick) { AppearanceManager.couiRimLightEnabled(context) }
    val motionsEnabled = remember(resumeTick) { AppearanceManager.motionsEnabled(context) }

    // 预合成纯硬件表面色，81 张原因卡零 RuntimeShader / 零 SW Path Mask / 零离屏层
    val opaqueCardColor = remember(colors.cardBackground, colors.background) {
        colors.cardBackground.compositeOver(colors.background)
    }
    val sectionTonalColor = remember(colors.primary, opaqueCardColor, colors.isDark) {
        colors.primary.copy(alpha = if (colors.isDark) 0.16f else 0.10f).compositeOver(opaqueCardColor)
    }
    val cardRimColor = remember(colors.divider, colors.isDark) {
        if (colors.isDark) Color.White.copy(alpha = 0.08f) else colors.divider.copy(alpha = 0.45f)
    }
    val tilePalette = remember(colors) {
        listOf(
            colors.primary.copy(alpha = if (colors.isDark) 0.22f else 0.14f) to colors.primary,
            colors.azure.copy(alpha = if (colors.isDark) 0.22f else 0.14f) to colors.azure,
            colors.violet.copy(alpha = if (colors.isDark) 0.22f else 0.14f) to colors.violet,
            colors.orange.copy(alpha = if (colors.isDark) 0.22f else 0.14f) to colors.orange,
        )
    }

    val expandedCategories = remember { mutableStateMapOf<Int, Boolean>() }
    val expandedGroups = remember { mutableStateMapOf<String, Boolean>() }

    val sections = remember(dataVersion, resumeTick, seenAt) {
        buildRejectSections(RejectArchive.groups(context), seenAt)
    }
    val totalCount = remember(sections) { sections.sumOf { it.totalCount } }
    val groupTotalCount = remember(sections) { sections.sumOf { it.groups.size } }
    val newCount = remember(sections) { sections.sumOf { it.newCount } }

    val showToast: (String) -> Unit = { msg ->
        coroutineScope.launch { snackbarHostState.showSnackbar(msg) }
    }

    val triggerSync: (Boolean, Boolean) -> Unit = { fullHistory, silent ->
        if (!syncing) {
            if (!SessionManager.isLoggedIn(context)) {
                if (!silent) showToast(context.getString(R.string.reject_archive_need_login))
            } else {
                syncing = true
                if (fullHistory && !silent) {
                    showToast(context.getString(R.string.reject_archive_sync_full_hint))
                }
                val before = RejectArchive.entries(context).size
                RejectArchive.syncNow(context, fullHistory) { _, error ->
                    syncing = false
                    dataVersion++
                    if (error != null) {
                        if (!silent) {
                            showToast(context.getString(R.string.reject_archive_sync_failed, error))
                        }
                    } else {
                        val added = RejectArchive.entries(context).size - before
                        if (added > 0) {
                            showToast(context.getString(R.string.reject_archive_synced, added))
                        } else if (!silent) {
                            showToast(context.getString(R.string.reject_archive_no_new))
                        }
                    }
                }
            }
        }
    }

    LaunchedEffect(resumeTick) {
        if (!SessionManager.isLoggedIn(context)) return@LaunchedEffect
        if (!RejectArchive.fullBackfillDone(context)) {
            triggerSync(true, true)
        } else if (RejectArchive.syncDue(context)) {
            triggerSync(false, true)
        }
    }

    val copyText: (String, Int) -> Unit = { text, msgRes ->
        if (text.isNotEmpty()) {
            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
            cm?.setPrimaryClip(ClipData.newPlainText(context.getString(R.string.reject_archive_title), text))
            haptic(CouiHapticEffect.Switch)
            showToast(context.getString(msgRes))
        }
    }

    val openInContributions: (RejectArchive.Entry) -> Unit = { entry ->
        val target = RejectArchive.jumpTarget(entry)
        if (target.isEmpty()) {
            showToast(context.getString(R.string.reject_archive_jump_no_album))
        } else {
            // COUI 模式下直达 CouiMainActivity，避免经由 MainActivity 二次转发引入冷跳与额外掉帧
            val targetActivity = if (AppearanceManager.isCoui(context)) {
                com.auramusic.wiki.classic.coui.CouiMainActivity::class.java
            } else {
                MainActivity::class.java
            }
            val intent = Intent(context, targetActivity).apply {
                putExtra(MainActivity.EXTRA_FOCUS_ALBUM, target)
                putExtra(MainActivity.EXTRA_FOCUS_TIME, entry.time)
                putExtra(MainActivity.EXTRA_FOCUS_CATEGORY, entry.category)
                addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            }
            context.startActivity(intent)
        }
    }

    CouiPage(
        title = stringResource(R.string.reject_archive_title),
        onBack = onBack,
        wide = isWideWindow(),
        snackbarHostState = snackbarHostState,
    ) {
        item(key = "rr_summary") {
            RejectSummaryCard(
                totalCount = totalCount,
                groupCount = groupTotalCount,
                newCount = newCount,
                syncing = syncing,
                coloredTiles = coloredTiles,
                motionsEnabled = motionsEnabled,
                cardColor = opaqueCardColor,
                rimLightEnabled = rimLightEnabled,
                rimColor = cardRimColor,
                onShortSync = {
                    haptic(CouiHapticEffect.Switch)
                    triggerSync(false, false)
                },
                onLongSync = {
                    haptic(CouiHapticEffect.EdgeShort)
                    triggerSync(true, false)
                },
            )
        }

        if (sections.isEmpty()) {
            item(key = "rr_empty") {
                RejectEmptyGuideBlock(
                    coloredTiles = coloredTiles,
                    cardColor = opaqueCardColor,
                    rimLightEnabled = rimLightEnabled,
                    rimColor = cardRimColor,
                )
            }
        } else {
            sections.forEach { section ->
                val catExpanded = expandedCategories[section.category] == true
                item(
                    key = "rr_cat_${section.category}",
                    contentType = "reject_category",
                ) {
                    RejectCategoryHeaderCard(
                        section = section,
                        expanded = catExpanded,
                        tonalColor = sectionTonalColor,
                        rimLightEnabled = rimLightEnabled,
                        rimColor = colors.primary.copy(alpha = if (colors.isDark) 0.24f else 0.16f),
                        onToggle = {
                            haptic(CouiHapticEffect.Switch)
                            expandedCategories[section.category] = !catExpanded
                        },
                        modifier = Modifier.animateItem(
                            fadeInSpec = tween(220),
                            placementSpec = RejectPlacementSpring,
                            fadeOutSpec = tween(150),
                        ),
                    )
                }
                if (catExpanded) {
                    section.groups.forEach { decorated ->
                        val gExpanded = expandedGroups[decorated.key] == true
                        item(
                            key = "rr_grp_${decorated.key}",
                            contentType = "reject_group",
                        ) {
                            val (tileBg, tileFg) = tilePalette[decorated.tileSlot % tilePalette.size]
                            RejectGroupCard(
                                decorated = decorated,
                                seenAt = seenAt,
                                expanded = gExpanded,
                                coloredTiles = coloredTiles,
                                tileBg = tileBg,
                                tileFg = tileFg,
                                cardColor = opaqueCardColor,
                                rimLightEnabled = rimLightEnabled,
                                rimColor = cardRimColor,
                                onToggle = {
                                    haptic(CouiHapticEffect.Switch)
                                    expandedGroups[decorated.key] = !gExpanded
                                },
                                onCopyReason = {
                                    val firstRaw = decorated.group.items.firstOrNull()?.raw.orEmpty()
                                    val template = RejectArchive.rawWithoutAlbum(firstRaw)
                                    if (template.isNotEmpty()) {
                                        copyText(template, R.string.reject_archive_copy_full)
                                    } else {
                                        copyText(decorated.group.reason, R.string.reject_archive_copy_reason)
                                    }
                                },
                                onCopyEntry = { entry ->
                                    copyText(entry.raw.orEmpty(), R.string.reject_archive_copy_raw)
                                },
                                onLongClickEntry = { entry ->
                                    haptic(CouiHapticEffect.EdgeShort)
                                    openInContributions(entry)
                                },
                                modifier = Modifier.animateItem(
                                    fadeInSpec = tween(220),
                                    placementSpec = RejectPlacementSpring,
                                    fadeOutSpec = tween(150),
                                ),
                            )
                        }
                    }
                }
            }
            item(key = "rr_bottom_hint") {
                Text(
                    text = stringResource(R.string.reject_archive_copy_hint),
                    style = COUITheme.textStyles.bodyXS,
                    color = colors.labelTertiary,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 6.dp)
                        .animateItem(
                            fadeInSpec = tween(200),
                            placementSpec = RejectPlacementSpring,
                            fadeOutSpec = tween(140),
                        ),
                )
            }
        }
    }
}

/** 顶部汇总卡片：1:1 对齐原版单行结构（图标底托 + 汇总文案 + 右侧 48dp 圆形短/长按同步按钮）。 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun RejectSummaryCard(
    totalCount: Int,
    groupCount: Int,
    newCount: Int,
    syncing: Boolean,
    coloredTiles: Boolean,
    motionsEnabled: Boolean,
    cardColor: Color,
    rimLightEnabled: Boolean,
    rimColor: Color,
    onShortSync: () -> Unit,
    onLongSync: () -> Unit,
) {
    val colors = COUITheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .padding(bottom = 12.dp)
            .background(cardColor, RejectSummaryShape)
            .then(
                if (rimLightEnabled) {
                    Modifier.border(0.75.dp, rimColor, RejectSummaryShape)
                } else {
                    Modifier
                },
            )
            .padding(start = 16.dp, top = 14.dp, end = 12.dp, bottom = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(40.dp)
                .then(
                    if (coloredTiles) {
                        Modifier
                            .clip(CircleShape)
                            .background(colors.error.copy(alpha = if (colors.isDark) 0.20f else 0.12f))
                    } else {
                        Modifier
                    },
                ),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                painter = painterResource(com.auramusic.wiki.classic.coui.CouiSemanticIcons.RejectRuleRes),
                contentDescription = null,
                tint = if (coloredTiles) colors.error else colors.labelSecondary,
                modifier = Modifier.size(22.dp),
            )
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            if (totalCount > 0) {
                Text(
                    text = if (newCount > 0) {
                        stringResource(R.string.reject_archive_summary_new, totalCount, groupCount, newCount)
                    } else {
                        stringResource(R.string.reject_archive_summary, totalCount, groupCount)
                    },
                    style = COUITheme.textStyles.bodyL.copy(fontWeight = FontWeight.SemiBold),
                    color = colors.labelPrimary,
                )
                Spacer(Modifier.height(2.dp))
            }
            Text(
                text = stringResource(R.string.reject_archive_subtitle),
                style = COUITheme.textStyles.bodyS,
                color = colors.labelSecondary,
            )
        }
        Spacer(Modifier.width(8.dp))
        RejectSyncCircleButton(
            syncing = syncing,
            breathe = totalCount == 0 && !syncing && motionsEnabled,
            onShortSync = onShortSync,
            onLongSync = onLongSync,
        )
    }
}

/**
 * 圆形同步按钮（48dp）：
 * - 仅在 `syncing == true` 或空态呼吸时才启动无限动画，静止态 0 动画帧唤醒、绝不拖累滚动帧率；
 * - 挂载 `couiOfficialTouchMotion` 保持 360° 全方向果冻形变与位移；
 * - 短按增量同步、长按全量扫描历史（1:1 对齐原版）。
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun RejectSyncCircleButton(
    syncing: Boolean,
    breathe: Boolean,
    onShortSync: () -> Unit,
    onLongSync: () -> Unit,
) {
    val colors = COUITheme.colorScheme
    val spinAngle = if (syncing) {
        val infinite = rememberInfiniteTransition(label = "rejectSyncSpin")
        val a by infinite.animateFloat(
            initialValue = 0f,
            targetValue = 360f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 900, easing = LinearEasing),
                repeatMode = RepeatMode.Restart,
            ),
            label = "rejectSpinDeg",
        )
        a
    } else {
        0f
    }
    val breathScale = if (breathe) {
        val infinite = rememberInfiniteTransition(label = "rejectSyncBreathe")
        val s by infinite.animateFloat(
            initialValue = 1f,
            targetValue = 1.06f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 1000),
                repeatMode = RepeatMode.Reverse,
            ),
            label = "rejectBreatheScale",
        )
        s
    } else {
        1f
    }
    val bgColor = colors.primary.copy(alpha = if (colors.isDark) 0.22f else 0.14f)
    Box(
        modifier = Modifier
            .size(44.dp)
            .couiOfficialTouchMotion(enabled = !syncing, pressScaleEnabled = true, claimDrag = true)
            .graphicsLayer {
                scaleX = breathScale
                scaleY = breathScale
            }
            .clip(CircleShape)
            .background(bgColor)
            .combinedClickable(
                enabled = !syncing,
                onClick = onShortSync,
                onLongClick = onLongSync,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            painter = painterResource(R.drawable.ic_sync),
            contentDescription = stringResource(R.string.reject_archive_sync),
            tint = colors.primary,
            modifier = Modifier
                .size(22.dp)
                .graphicsLayer { rotationZ = spinAngle },
        )
    }
}

/** 空态说明 + 指向右上角同步按钮的引导卡（1:1 对齐原版 `layout_reject_empty`）。 */
@Composable
private fun RejectEmptyGuideBlock(
    coloredTiles: Boolean,
    cardColor: Color,
    rimLightEnabled: Boolean,
    rimColor: Color,
) {
    val colors = COUITheme.colorScheme
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Spacer(Modifier.height(12.dp))
        Box(
            modifier = Modifier
                .size(64.dp)
                .then(
                    if (coloredTiles) {
                        Modifier
                            .clip(CircleShape)
                            .background(colors.primary.copy(alpha = if (colors.isDark) 0.18f else 0.12f))
                    } else {
                        Modifier
                    },
                ),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                painter = painterResource(R.drawable.ic_wiki_empty),
                contentDescription = null,
                tint = if (coloredTiles) colors.primary else colors.labelSecondary,
                modifier = Modifier.size(34.dp),
            )
        }
        Spacer(Modifier.height(14.dp))
        Text(
            text = stringResource(R.string.reject_archive_empty),
            style = COUITheme.textStyles.bodyM,
            color = colors.labelSecondary,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(18.dp))
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(cardColor, RejectGroupShape)
                .then(
                    if (rimLightEnabled) {
                        Modifier.border(0.75.dp, rimColor, RejectGroupShape)
                    } else {
                        Modifier
                    },
                )
                .padding(16.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(R.string.reject_archive_guide_title),
                    style = COUITheme.textStyles.bodyM.copy(fontWeight = FontWeight.SemiBold),
                    color = colors.labelPrimary,
                    modifier = Modifier.weight(1f),
                )
                Icon(
                    painter = painterResource(R.drawable.ic_north_east),
                    contentDescription = null,
                    tint = colors.primary,
                    modifier = Modifier.size(20.dp),
                )
            }
            Spacer(Modifier.height(8.dp))
            Text(
                text = stringResource(R.string.reject_archive_guide_short),
                style = COUITheme.textStyles.bodyS,
                color = colors.labelSecondary,
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = stringResource(R.string.reject_archive_guide_long),
                style = COUITheme.textStyles.bodyS,
                color = colors.labelSecondary,
            )
        }
    }
}

/** 项目类型分节卡片：Tonal 色调容器与下方中性原因卡片明确分层，右侧 40dp 圆形底托展开箭头。 */
@Composable
private fun RejectCategoryHeaderCard(
    section: RejectCategorySection,
    expanded: Boolean,
    tonalColor: Color,
    rimLightEnabled: Boolean,
    rimColor: Color,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = COUITheme.colorScheme
    val arrowRot by animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        animationSpec = RejectArrowSpring,
        label = "catArrowRot",
    )
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .padding(top = 4.dp, bottom = 10.dp)
            .background(tonalColor, RejectSectionShape)
            .then(
                if (rimLightEnabled) {
                    Modifier.border(0.75.dp, rimColor, RejectSectionShape)
                } else {
                    Modifier
                },
            )
            .clip(RejectSectionShape)
            .clickable(onClick = onToggle)
            .padding(start = 16.dp, top = 10.dp, end = 12.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                text = stringResource(rejectCategoryLabelRes(section.category)),
                style = COUITheme.textStyles.bodyL.copy(fontWeight = FontWeight.SemiBold),
                color = colors.labelPrimary,
            )
            Spacer(Modifier.height(2.dp))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    text = stringResource(
                        R.string.reject_category_section_count,
                        section.totalCount,
                        section.groups.size,
                    ),
                    style = COUITheme.textStyles.bodyS,
                    color = colors.labelSecondary,
                )
                if (section.newCount > 0) {
                    NewCountBadge(text = stringResource(R.string.reject_archive_new_count, section.newCount))
                }
            }
        }
        Spacer(Modifier.width(8.dp))
        CouiCircleIconButton(
            onClick = onToggle,
            size = 38.dp,
            containerColor = colors.container4,
            contentDescription = stringResource(
                if (expanded) R.string.reject_archive_collapse else R.string.reject_archive_expand,
            ),
        ) {
            Icon(
                imageVector = COUIIcons.ExpandMore,
                contentDescription = null,
                tint = colors.labelSecondary,
                modifier = Modifier
                    .size(20.dp)
                    .graphicsLayer { rotationZ = arrowRot },
            )
        }
    }
}

/** 原因分组卡片：纯硬件解析圆角、4 色轮换语义底托、不截断文案、头部独立复制圆钮 + 圆形展开箭头。 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun RejectGroupCard(
    decorated: DecoratedRejectGroup,
    seenAt: Long,
    expanded: Boolean,
    coloredTiles: Boolean,
    tileBg: Color,
    tileFg: Color,
    cardColor: Color,
    rimLightEnabled: Boolean,
    rimColor: Color,
    onToggle: () -> Unit,
    onCopyReason: () -> Unit,
    onCopyEntry: (RejectArchive.Entry) -> Unit,
    onLongClickEntry: (RejectArchive.Entry) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = COUITheme.colorScheme
    val group = decorated.group
    val arrowRot by animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        animationSpec = RejectArrowSpring,
        label = "grpArrowRot",
    )
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .padding(bottom = 10.dp)
            .background(cardColor, RejectGroupShape)
            .then(
                if (rimLightEnabled) {
                    Modifier.border(0.75.dp, rimColor, RejectGroupShape)
                } else {
                    Modifier
                },
            )
            .clip(RejectGroupShape),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(onClick = onToggle)
                .padding(start = 16.dp, top = 12.dp, end = 12.dp, bottom = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .then(
                        if (coloredTiles) {
                            Modifier
                                .clip(CircleShape)
                                .background(tileBg)
                        } else {
                            Modifier
                        },
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    painter = painterResource(decorated.iconRes),
                    contentDescription = null,
                    tint = if (coloredTiles) tileFg else colors.labelSecondary,
                    modifier = Modifier.size(18.dp),
                )
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    text = group.reason,
                    style = COUITheme.textStyles.bodyM.copy(fontWeight = FontWeight.Medium),
                    color = colors.labelPrimary,
                )
                Spacer(Modifier.height(2.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = stringResource(R.string.reject_archive_group_entries, group.items.size),
                        style = COUITheme.textStyles.bodyXS,
                        color = colors.labelTertiary,
                    )
                    if (decorated.newCount > 0) {
                        NewCountBadge(text = stringResource(R.string.reject_archive_new_count, decorated.newCount))
                    }
                }
            }
            Spacer(Modifier.width(4.dp))
            // 独立复制圆钮：与展开箭头分开，一键复制完整原因模板并带绿色对勾瞬时反馈
            val copyFeedback = com.auramusic.wiki.classic.coui.rememberCopyFeedbackState()
            CouiCircleIconButton(
                onClick = {
                    copyFeedback.trigger()
                    onCopyReason()
                },
                size = 38.dp,
                tonal = false,
                contentDescription = stringResource(R.string.reject_archive_copy_reason_action),
            ) {
                com.auramusic.wiki.classic.coui.CouiMorphCopyIcon(
                    copied = copyFeedback.copied,
                    tint = colors.labelSecondary,
                    copiedTint = colors.green,
                    size = 18.dp,
                )
            }
            Spacer(Modifier.width(4.dp))
            CouiCircleIconButton(
                onClick = onToggle,
                size = 38.dp,
                containerColor = if (coloredTiles) {
                    colors.primary.copy(alpha = if (colors.isDark) 0.16f else 0.10f)
                } else {
                    colors.container4
                },
                contentDescription = stringResource(
                    if (expanded) R.string.reject_archive_collapse else R.string.reject_archive_expand,
                ),
            ) {
                Icon(
                    imageVector = COUIIcons.ExpandMore,
                    contentDescription = null,
                    tint = if (coloredTiles) colors.primary else colors.labelSecondary,
                    modifier = Modifier
                        .size(20.dp)
                        .graphicsLayer { rotationZ = arrowRot },
                )
            }
        }
        AnimatedVisibility(
            visible = expanded,
            enter = expandVertically(
                animationSpec = RejectExpandSizeSpring,
                expandFrom = Alignment.Top,
            ) + fadeIn(tween(180)),
            exit = shrinkVertically(
                animationSpec = RejectExpandSizeSpring,
                shrinkTowards = Alignment.Top,
            ) + fadeOut(tween(130)),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .padding(bottom = 10.dp),
            ) {
                HorizontalDivider(color = colors.divider)
                Spacer(Modifier.height(4.dp))
                group.items.forEachIndexed { idx, entry ->
                    if (idx > 0) {
                        HorizontalDivider(
                            color = colors.divider.copy(alpha = 0.45f),
                            modifier = Modifier.padding(vertical = 1.dp),
                        )
                    }
                    val isNew = entry.time > seenAt
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .combinedClickable(
                                onClick = { onCopyEntry(entry) },
                                onLongClick = { onLongClickEntry(entry) },
                            )
                            .padding(horizontal = 4.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = RejectArchive.displayName(entry),
                            style = COUITheme.textStyles.bodyS,
                            color = if (isNew) colors.primary else colors.labelPrimary,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        if (isNew) {
                            Spacer(Modifier.width(6.dp))
                            NewCountBadge(text = stringResource(R.string.reject_archive_new_badge))
                        }
                        if (entry.time > 0L) {
                            Spacer(Modifier.width(10.dp))
                            Text(
                                text = formatRejectTime(entry.time),
                                style = COUITheme.textStyles.bodyXS,
                                color = colors.labelTertiary,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun NewCountBadge(text: String) {
    val colors = COUITheme.colorScheme
    Box(
        modifier = Modifier
            .clip(CircleShape)
            .background(colors.primary.copy(alpha = if (colors.isDark) 0.24f else 0.14f))
            .padding(horizontal = 6.dp, vertical = 1.dp),
    ) {
        Text(
            text = text,
            style = COUITheme.textStyles.bodyXS.copy(fontWeight = FontWeight.SemiBold),
            color = colors.primary,
        )
    }
}

private fun buildRejectSections(
    groups: List<RejectArchive.Group>,
    seenAt: Long,
): List<RejectCategorySection> {
    val byCat = LinkedHashMap<Int, MutableList<RejectArchive.Group>>()
    for (g in groups) {
        byCat.getOrPut(g.category) { ArrayList() }.add(g)
    }
    var lastIcon = 0
    var lastSlot = -1
    return byCat.entries.map { (cat, rawGroups) ->
        val decorated = rawGroups.mapIndexed { idx, g ->
            var icon = rejectSemanticIcon(g.reason)
            if (icon == 0) {
                val hash = (g.reason?.hashCode() ?: 0) and 0x7fffffff
                icon = FallbackReasonIcons[hash % FallbackReasonIcons.size]
            }
            if (icon == lastIcon) {
                icon = FallbackReasonIcons.firstOrNull { it != icon } ?: icon
            }
            lastIcon = icon
            var slot = ((g.reason?.hashCode() ?: 0) and 0x7fffffff) % 4
            if (slot == lastSlot) slot = (slot + 1) % 4
            lastSlot = slot
            val newCnt = g.items.count { it != null && it.time > seenAt }
            DecoratedRejectGroup(
                key = "$cat|${g.reason}#$idx",
                group = g,
                iconRes = icon,
                tileSlot = slot,
                newCount = newCnt,
            )
        }
        RejectCategorySection(
            category = cat,
            groups = decorated,
            totalCount = decorated.sumOf { it.group.items.size },
            newCount = decorated.sumOf { it.newCount },
        )
    }
}

private val REJECT_TIME_FMT = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault())

private fun formatRejectTime(millis: Long): String = REJECT_TIME_FMT.format(Date(millis))

private fun rejectCategoryLabelRes(category: Int): Int = when (category) {
    RejectArchive.CAT_ALBUM -> R.string.reject_cat_album
    RejectArchive.CAT_FIX_ALBUM -> R.string.reject_cat_fix_album
    RejectArchive.CAT_FIX_SONG -> R.string.reject_cat_fix_song
    RejectArchive.CAT_FIX_ARTIST -> R.string.reject_cat_fix_artist
    RejectArchive.CAT_FIX -> R.string.reject_cat_fix
    RejectArchive.CAT_FIX_LYRIC -> R.string.reject_cat_fix_lyric
    RejectArchive.CAT_FIX_TRANSLATION -> R.string.reject_cat_fix_translation
    RejectArchive.CAT_LYRIC -> R.string.reject_cat_lyric
    RejectArchive.CAT_TRANSLATION -> R.string.reject_cat_translation
    else -> R.string.reject_cat_other
}

private fun rejectSemanticIcon(reason: String?): Int {
    if (reason.isNullOrEmpty()) return 0
    return when {
        reason.contains("版权") -> R.drawable.ic_copyright
        reason.contains("歌手") || reason.contains("艺人") || reason.contains("非个人") || reason.contains("音乐人") -> R.drawable.ic_person_alert
        reason.contains("非正式") || reason.contains("发行") -> R.drawable.ic_unpublished
        reason.contains("翻译") -> R.drawable.ic_translate
        reason.contains("歌词") || reason.contains("时间轴") -> R.drawable.ic_lyrics
        reason.contains("封面") || reason.contains("图片") -> R.drawable.ic_broken_image
        reason.contains("链接") -> R.drawable.ic_link_off
        reason.contains("不存在") || reason.contains("无法找到") || reason.contains("找不到") -> R.drawable.ic_search_off
        reason.contains("重复") || reason.contains("已在曲库中") -> R.drawable.ic_content_copy
        reason.contains("不一致") || reason.contains("不符") -> R.drawable.ic_difference
        reason.contains("来源") || reason.contains("参考") -> R.drawable.ic_plagiarism
        reason.contains("资料") -> R.drawable.ic_fact_check
        reason.contains("歌曲") || reason.contains("音频") -> R.drawable.ic_music_note
        reason.contains("专辑") -> R.drawable.ic_album
        reason.contains("传输") || reason.contains("下载") || reason.contains("网络") -> R.drawable.ic_cloud_off
        reason.contains("规则") || reason.contains("规定") || reason.contains("违规") -> R.drawable.ic_rule
        else -> 0
    }
}
