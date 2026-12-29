package com.auramusic.wiki.classic

import android.graphics.Bitmap
import android.graphics.RectF
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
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
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.auramusic.wiki.classic.coui.CouiCoverThumb
import com.auramusic.wiki.classic.coui.LocalCouiBlurEnabled
import com.auramusic.wiki.classic.coui.LocalPageBackdrop
import com.auramusic.wiki.classic.coui.couiBlurSupported
import com.auramusic.wiki.classic.coui.rememberMaterialBackdropProvider
import com.auramusic.wiki.classic.coui.rememberPageBackdrop
import io.github.suqi8.coui.kmp.basic.Icon
import io.github.suqi8.coui.kmp.blur.LayerBackdrop
import io.github.suqi8.coui.kmp.blur.MaterialBlurDefaults
import io.github.suqi8.coui.kmp.blur.couiMaterialBlur
import io.github.suqi8.coui.kmp.blur.layerBackdrop
import io.github.suqi8.coui.kmp.effect.LocalMaterialBackdrop
import io.github.suqi8.coui.kmp.icon.COUIIcons
import io.github.suqi8.coui.kmp.icon.extended.Album
import io.github.suqi8.coui.kmp.icon.extended.Close
import io.github.suqi8.coui.kmp.icon.extended.Contacts
import io.github.suqi8.coui.kmp.icon.extended.Download
import io.github.suqi8.coui.kmp.icon.extended.FavoritesFill
import io.github.suqi8.coui.kmp.icon.extended.Info
import io.github.suqi8.coui.kmp.icon.extended.Months
import io.github.suqi8.coui.kmp.icon.extended.Music
import io.github.suqi8.coui.kmp.icon.extended.Notes
import io.github.suqi8.coui.kmp.icon.extended.Ok
import io.github.suqi8.coui.kmp.icon.extended.Pause
import io.github.suqi8.coui.kmp.icon.extended.Play
import io.github.suqi8.coui.kmp.icon.extended.Refresh
import io.github.suqi8.coui.kmp.icon.extended.Share
import io.github.suqi8.coui.kmp.icon.extended.Tasks
import io.github.suqi8.coui.kmp.icon.extended.Timer
import io.github.suqi8.coui.kmp.icon.extended.Translate
import io.github.suqi8.coui.kmp.icon.extended.UploadCloud
import io.github.suqi8.coui.kmp.theme.COUITheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.roundToInt

/** 单页故事自动播放时长（毫秒）。 */
private const val STORY_AUTOPLAY_DURATION_MS = 7000L

/** 双模式视图：沉浸式故事模式 / 可钻取数据详情模式。 */
private enum class AnnualReportViewMode {
    STORY,
    DATA_DETAIL,
}

/** 年度报告页面状态（由 CloudEditorActivity 持有并驱动，避免引入额外 ViewModel 依赖）。 */
data class AnnualReportUiState(
    val visible: Boolean = false,
    val loading: Boolean = false,
    val targetYear: Int = AnnualReportAggregator.DEFAULT_REPORT_YEAR,
    val progress: AnnualReportRepository.LoadProgress =
        AnnualReportRepository.LoadProgress(AnnualReportRepository.LoadProgress.Stage.CHECKING_CACHE),
    val snapshot: AnnualReportSnapshot? = null,
    val fromCache: Boolean = false,
    val error: String? = null,
    val fallbackCache: AnnualReportSnapshot? = null,
    val exporting: Boolean = false,
    val exportError: String? = null,
    val lastFailedAction: PendingExportAction? = null,
    val details: AnnualReportDetails? = null,
    val detailsLoading: Boolean = false,
    val exportingCsv: Boolean = false,
    val moduleConfig: AnnualReportModuleConfig? = null,
)

enum class PendingExportAction {
    SHARE,
    SAVE,
}

/** 故事主题色盘：取材自当前应用 COUI / Material 调色板，不硬编码第三方版权视觉。 */
internal data class StoryVisualTheme(
    val isDark: Boolean,
    val background: Color,
    val surfaceCard: Color,
    val surfaceElevated: Color,
    val primary: Color,
    val secondary: Color,
    val tertiary: Color,
    val onBackground: Color,
    val onMuted: Color,
    val border: Color,
    val success: Color,
    val warning: Color,
    val danger: Color,
) {
    fun toExportPalette(): AnnualShareCardPalette = AnnualShareCardPalette(
        isDark = isDark,
        backgroundArgb = background.toArgb(),
        surfaceArgb = surfaceCard.toArgb(),
        surfaceElevatedArgb = surfaceElevated.toArgb(),
        primaryArgb = primary.toArgb(),
        secondaryArgb = secondary.toArgb(),
        tertiaryArgb = tertiary.toArgb(),
        onBackgroundArgb = onBackground.toArgb(),
        onSurfaceMutedArgb = onMuted.toArgb(),
        successArgb = success.toArgb(),
        warningArgb = warning.toArgb(),
        dangerArgb = danger.toArgb(),
    )
}

@Composable
private fun rememberStoryVisualTheme(): StoryVisualTheme {
    val context = LocalContext.current
    val isCoui = remember(context) { AppearanceManager.isCoui(context) }
    val m = MaterialTheme.colorScheme
    return if (isCoui) {
        val c = COUITheme.colorScheme
        val isDark = c.isDark
        StoryVisualTheme(
            isDark = isDark,
            background = c.backgroundWithCard,
            surfaceCard = c.cardBackground,
            surfaceElevated = c.surface,
            primary = c.primary,
            secondary = m.secondary,
            tertiary = m.tertiary,
            onBackground = c.labelPrimary,
            onMuted = c.labelSecondary,
            border = c.divider.copy(alpha = if (isDark) 0.55f else 0.7f),
            success = Color(if (isDark) 0xFF4CD97B else 0xFF1B8E4B),
            warning = Color(if (isDark) 0xFFFFB74D else 0xFFC77700),
            danger = c.error,
        )
    } else {
        val isDark = (m.surface.red + m.surface.green + m.surface.blue) < 1.5f
        StoryVisualTheme(
            isDark = isDark,
            background = m.surface,
            surfaceCard = m.surfaceContainerLow,
            surfaceElevated = m.surfaceContainerHigh,
            primary = m.primary,
            secondary = m.secondary,
            tertiary = m.tertiary,
            onBackground = m.onSurface,
            onMuted = m.onSurfaceVariant,
            border = m.outlineVariant.copy(alpha = 0.65f),
            success = Color(if (isDark) 0xFF4CD97B else 0xFF1B8E4B),
            warning = Color(if (isDark) 0xFFFFB74D else 0xFFC77700),
            danger = m.error,
        )
    }
}

/** 从年度主作品封面提取主色并做 WCAG AA (≥ 4.5:1) 对比度自适应，提取失败或无封面时无缝回退应用默认主题。 */
@Composable
private fun rememberDynamicStoryVisualTheme(
    base: StoryVisualTheme,
    primaryCoverUrl: String,
): StoryVisualTheme {
    var adaptedPrimaryArgb by remember(primaryCoverUrl, base.isDark) { mutableStateOf<Int?>(null) }
    var adaptedSecondaryArgb by remember(primaryCoverUrl, base.isDark) { mutableStateOf<Int?>(null) }

    LaunchedEffect(primaryCoverUrl, base.isDark, base.surfaceCard) {
        if (primaryCoverUrl.isBlank() || !CoverLoader.canLoad(primaryCoverUrl)) {
            adaptedPrimaryArgb = null
            adaptedSecondaryArgb = null
            return@LaunchedEffect
        }
        val surfaceArgb = base.surfaceCard.toArgb()
        val pair = withContext(Dispatchers.IO) {
            val bmp = runCatching {
                CoverLoader.get().loadBitmapBlocking(primaryCoverUrl, 96, 2_500L)
            }.getOrNull() ?: return@withContext null
            val rawDominant = AnnualReportVisualPalette.extractFromBitmap(primaryCoverUrl, bmp)
                ?: return@withContext null
            val safePrimary = AnnualReportVisualPalette.adaptAccentForSurface(
                rawAccentArgb = rawDominant,
                backgroundArgb = surfaceArgb,
                isDark = base.isDark,
            )
            val safeSecondary = AnnualReportVisualPalette.deriveSecondaryAccent(
                primaryArgb = safePrimary,
                backgroundArgb = surfaceArgb,
                isDark = base.isDark,
            )
            safePrimary to safeSecondary
        }
        adaptedPrimaryArgb = pair?.first
        adaptedSecondaryArgb = pair?.second
    }

    val animatedPrimary by animateColorAsState(
        targetValue = adaptedPrimaryArgb?.let(::Color) ?: base.primary,
        animationSpec = tween(420),
        label = "annualDynamicPrimary",
    )
    val animatedSecondary by animateColorAsState(
        targetValue = adaptedSecondaryArgb?.let(::Color) ?: base.secondary,
        animationSpec = tween(420),
        label = "annualDynamicSecondary",
    )
    return base.copy(primary = animatedPrimary, secondary = animatedSecondary)
}

/** 合并应用内动效开关与 Android 系统无障碍「移除动画」设置。 */
private fun isEffectiveMotionEnabled(context: android.content.Context): Boolean {
    if (!AppearanceManager.motionsEnabled(context)) return false
    val sysScale = runCatching {
        Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f)
    }.getOrDefault(1f)
    return sysScale > 0.01f
}

/**
 * 云小编中心首页的「2026 年度共建报告」入口横幅卡片。
 */
@Composable
fun AnnualReportEntryBanner(
    onOpen: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val theme = rememberStoryVisualTheme()
    val view = LocalView.current
    val shape = RoundedCornerShape(24.dp)

    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .clip(shape)
            .background(
                Brush.linearGradient(
                    colors = listOf(
                        theme.primary.copy(alpha = if (theme.isDark) 0.24f else 0.14f),
                        theme.tertiary.copy(alpha = if (theme.isDark) 0.18f else 0.10f),
                        theme.surfaceCard.copy(alpha = 0.92f),
                    ),
                ),
            )
            .border(1.dp, theme.primary.copy(alpha = if (theme.isDark) 0.34f else 0.22f), shape)
            .clickable {
                HapticsManager.tap(view)
                onOpen()
            }
            .padding(horizontal = 18.dp, vertical = 16.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(46.dp)
                    .clip(RoundedCornerShape(15.dp))
                    .background(theme.primary.copy(alpha = if (theme.isDark) 0.28f else 0.16f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = COUIIcons.FavoritesFill,
                    contentDescription = null,
                    tint = theme.primary,
                    modifier = Modifier.size(22.dp),
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.annual_report_entry_badge),
                    style = MaterialTheme.typography.labelSmall,
                    color = theme.primary,
                    fontWeight = FontWeight.SemiBold,
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = stringResource(R.string.annual_report_entry_title),
                    style = MaterialTheme.typography.titleMedium,
                    color = theme.onBackground,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = stringResource(R.string.annual_report_entry_desc),
                    style = MaterialTheme.typography.bodySmall,
                    color = theme.onMuted,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Surface(
                shape = RoundedCornerShape(999.dp),
                color = theme.primary,
                contentColor = Color.White,
            ) {
                Text(
                    text = stringResource(R.string.annual_report_entry_action),
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                )
            }
        }
    }
}

/**
 * 全屏沉浸式「云小编年度共建报告」容器（Phase 2：支持 Story + Data Detail 双模式）。
 */
@Composable
fun AnnualReportStoryOverlay(
    state: AnnualReportUiState,
    onClose: () -> Unit,
    onRetry: () -> Unit,
    onRegenerate: () -> Unit,
    onUseFallbackCache: () -> Unit,
    onShareConfirmed: (AnnualShareOptions, AnnualShareCardPalette) -> Unit,
    onSaveImage: (AnnualShareOptions, AnnualShareCardPalette) -> Unit,
    onClearExportError: () -> Unit,
    onRequestDetails: () -> Unit = {},
    onExportCsv: () -> Unit = {},
    onUpdateModuleConfig: (AnnualReportModuleConfig) -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val baseTheme = rememberStoryVisualTheme()
    val theme = rememberDynamicStoryVisualTheme(
        base = baseTheme,
        primaryCoverUrl = state.snapshot?.works?.primaryCoverUrl.orEmpty(),
    )
    val context = LocalContext.current
    val motionEnabled = remember(context) { isEffectiveMotionEnabled(context) }

    var viewMode by rememberSaveable { mutableStateOf(AnnualReportViewMode.STORY) }
    var shareFormat by rememberSaveable { mutableStateOf(AnnualShareCardFormat.STORY_9_16) }
    var shareTheme by rememberSaveable { mutableStateOf(AnnualShareTheme.FOLLOW_APP) }
    var includeNickname by rememberSaveable { mutableStateOf(false) }
    var sharePageIndex by rememberSaveable { mutableIntStateOf(0) }
    var sharePageKey by rememberSaveable { mutableStateOf("") }
    var shareAnchorBlockWires by rememberSaveable { mutableStateOf("") }
    var showShareConfirm by rememberSaveable { mutableStateOf(false) }
    var showPersonaEvidence by rememberSaveable { mutableStateOf(false) }
    var showModuleOrchestrator by rememberSaveable { mutableStateOf(false) }
    var activeDrillDown by remember { mutableStateOf<AnnualDrillDownQuery?>(null) }

    BackHandler(enabled = true) {
        when {
            showShareConfirm -> showShareConfirm = false
            showModuleOrchestrator -> showModuleOrchestrator = false
            showPersonaEvidence -> showPersonaEvidence = false
            activeDrillDown != null -> activeDrillDown = null
            viewMode == AnnualReportViewMode.DATA_DETAIL -> viewMode = AnnualReportViewMode.STORY
            else -> onClose()
        }
    }

    // 专属年报页面 Backdrop：仅录制底层内容区（背景+Pager/明细），严禁自采样，供外部顶/底栏及抽屉呈现 COUI 17 毛玻璃
    val storyBackdrop = rememberPageBackdrop()
    val materialBackdropProvider = rememberMaterialBackdropProvider(storyBackdrop)

    CompositionLocalProvider(
        LocalPageBackdrop provides storyBackdrop,
        LocalMaterialBackdrop provides materialBackdropProvider,
    ) {
        Box(
            modifier = modifier
                .fillMaxSize()
                .background(theme.background),
        ) {
            when {
                state.loading && state.snapshot == null -> {
                    StoryAmbientBackdrop(theme = theme, motionEnabled = motionEnabled)
                    AnnualLoadingView(
                        year = state.targetYear,
                        progress = state.progress,
                        theme = theme,
                        onClose = onClose,
                    )
                }

                state.error != null && state.snapshot == null -> {
                    StoryAmbientBackdrop(theme = theme, motionEnabled = motionEnabled)
                    AnnualErrorView(
                        message = state.error,
                        hasFallbackCache = state.fallbackCache != null,
                        theme = theme,
                        onRetry = onRetry,
                        onUseFallbackCache = onUseFallbackCache,
                        onClose = onClose,
                    )
                }

                state.snapshot != null -> {
                    val snapshot = state.snapshot
                    val effectiveConfig = remember(state.moduleConfig, snapshot.userId, snapshot.year) {
                        state.moduleConfig?.takeIf {
                            it.userId == snapshot.userId && it.year == snapshot.year
                        }?.normalized() ?: AnnualReportModuleConfig.defaultFor(snapshot.userId, snapshot.year)
                    }
                    val evaluatedModules = remember(snapshot, effectiveConfig) {
                        AnnualReportModuleRegistry.evaluateModules(snapshot, effectiveConfig)
                    }
                    val pages = remember(snapshot, effectiveConfig) {
                        AnnualReportModuleRegistry.buildStoryPages(snapshot, effectiveConfig)
                    }

                    // Round 5/6.2：按画幅独立保存用户布局状态与不可变撤销/重做历史栈，并自动持久化至本机 SharedPreferences
                    val draftPrefs = remember(context) {
                        context.getSharedPreferences("annual_share_studio_drafts_v1", android.content.Context.MODE_PRIVATE)
                    }
                    val draftKey = remember(snapshot.userId, snapshot.year) {
                        "draft_${snapshot.userId}_${snapshot.year}"
                    }
                    val restoredDraft = remember(draftKey) {
                        runCatching { ShareStudioDraftCodec.decode(draftPrefs.getString(draftKey, null)) }.getOrNull()
                    }
                    var draftHydrated by remember(draftKey) { mutableStateOf(false) }
                    LaunchedEffect(draftKey) {
                        if (restoredDraft != null) {
                            shareFormat = restoredDraft.activeFormat
                            shareTheme = restoredDraft.activeTheme
                            includeNickname = restoredDraft.includeNickname
                        }
                        draftHydrated = true
                    }
                    var formatHistories by remember(draftKey) {
                        val initialMap = if (restoredDraft != null && restoredDraft.formatSnapshots.isNotEmpty()) {
                            restoredDraft.formatSnapshots.mapValues { (_, snap) ->
                                ShareStudioHistoryStack(current = snap.normalized())
                            }
                        } else {
                            mapOf(
                                shareFormat to ShareStudioHistoryStack(
                                    current = ShareStudioConfigSnapshot(
                                        selectedBlocks = effectiveConfig.shareBlockIds,
                                        blockOrder = emptyList(),
                                        blockSpanOverrides = emptyMap(),
                                        layoutPreset = AnnualShareCardLayoutEngine.LayoutPreset.EDITORIAL,
                                        workWallConfig = AnnualWorkWallEngine.WallConfig(),
                                    ).normalized(),
                                ),
                            )
                        }
                        mutableStateOf(initialMap)
                    }
                    LaunchedEffect(draftKey, draftHydrated, shareFormat, shareTheme, includeNickname, formatHistories) {
                        if (!draftHydrated) return@LaunchedEffect
                        val persisted = ShareStudioPersistedDraft(
                            activeFormat = shareFormat,
                            activeTheme = shareTheme,
                            includeNickname = includeNickname,
                            formatSnapshots = formatHistories.mapValues { (_, h) -> h.current },
                        )
                        val encoded = ShareStudioDraftCodec.encode(persisted)
                        draftPrefs.edit().putString(draftKey, encoded).apply()
                    }
                    val studioHistory = formatHistories[shareFormat] ?: ShareStudioHistoryStack(
                        current = ShareStudioConfigSnapshot(
                            selectedBlocks = emptySet(),
                            blockOrder = emptyList(),
                            blockSpanOverrides = emptyMap(),
                            layoutPreset = AnnualShareCardLayoutEngine.LayoutPreset.EDITORIAL,
                            workWallConfig = AnnualWorkWallEngine.WallConfig(),
                        ).normalized(),
                    )
                    val studioCurrent = studioHistory.current
                    val workWallConfig = studioCurrent.workWallConfig
                    val layoutPreset = studioCurrent.layoutPreset
                    val customBlockOrder = studioCurrent.blockOrder
                    val customBlockSpans = studioCurrent.blockSpanOverrides
                    val customLayoutProportions = studioCurrent.layoutProportions
                    val applyStudioHistory: (ShareStudioHistoryStack) -> Unit = { updated ->
                        if (updated != studioHistory) {
                            formatHistories = formatHistories + (shareFormat to updated)
                            if (updated.current.selectedBlocks != effectiveConfig.shareBlockIds) {
                                onUpdateModuleConfig(effectiveConfig.copy(shareBlockIds = updated.current.selectedBlocks))
                            }
                            onClearExportError()
                        }
                    }
                    val commitStudioSnapshot: (ShareStudioConfigSnapshot) -> Unit = { next ->
                        applyStudioHistory(studioHistory.commit(next))
                    }
                    var rejectionInsights by remember(snapshot.userId, snapshot.year, snapshot.audit.rejectedCount) {
                        mutableStateOf<AnnualRejectionInsights.InsightsSummary?>(null)
                    }
                    LaunchedEffect(snapshot.userId, snapshot.year, snapshot.audit.rejectedCount) {
                        val loaded = withContext(Dispatchers.IO) {
                            runCatching {
                                AnnualRejectionInsights.loadFromLocalArchive(
                                    context = context,
                                    year = snapshot.year,
                                    contributionRejectedCount = snapshot.audit.rejectedCount,
                                )
                            }.getOrNull()
                        }
                        rejectionInsights = loaded
                    }

                    // 当前分享选项与布局规格（实时联动模块勾选、版式预设、撤销/重做与多卡页数）
                    val currentShareOptions = remember(
                        shareFormat,
                        shareTheme,
                        includeNickname,
                        studioCurrent,
                        sharePageIndex,
                        rejectionInsights,
                    ) {
                        AnnualShareOptions(
                            format = shareFormat,
                            theme = shareTheme,
                            includeNickname = includeNickname,
                            selectedBlocks = studioCurrent.selectedBlocks,
                            pageIndex = sharePageIndex,
                            debugBounds = false,
                            workWallConfig = workWallConfig,
                            rejectionInsights = rejectionInsights,
                            layoutPreset = layoutPreset,
                            blockOrder = customBlockOrder,
                            blockSpanOverrides = customBlockSpans,
                            layoutProportions = customLayoutProportions,
                        )
                    }
                    var pendingFollowBlockWire by rememberSaveable { mutableStateOf("") }
                    val shareLayoutSpec = remember(snapshot, currentShareOptions) {
                        AnnualShareCardLayoutEngine.layout(snapshot, currentShareOptions)
                    }
                    LaunchedEffect(shareLayoutSpec.pages, pendingFollowBlockWire) {
                        val pages = shareLayoutSpec.pages
                        if (pages.isEmpty()) return@LaunchedEffect
                        val followBlock = pendingFollowBlockWire
                            .takeIf { it.isNotBlank() }
                            ?.let { w -> AnnualShareBlockId.entries.firstOrNull { it.wireId == w } }
                        val resolved = if (followBlock != null) {
                            val byFollow = pages.indexOfFirst { p -> p.blocks.any { it.blockId == followBlock } }
                            pendingFollowBlockWire = ""
                            if (byFollow >= 0) byFollow else sharePageIndex.coerceIn(0, pages.lastIndex)
                        } else {
                            val anchors = shareAnchorBlockWires
                                .split(',')
                                .mapNotNull { w -> AnnualShareBlockId.entries.firstOrNull { it.wireId == w } }
                            AnnualShareCardLayoutEngine.resolvePageIndex(
                                previousPageKey = sharePageKey.ifBlank { null },
                                previousAnchorBlocks = anchors,
                                newPages = pages,
                                fallbackIndex = sharePageIndex,
                            )
                        }
                        if (resolved != sharePageIndex) {
                            sharePageIndex = resolved
                        }
                        val activePage = pages[resolved]
                        sharePageKey = activePage.pageKey
                        shareAnchorBlockWires = activePage.blocks.joinToString(",") { it.blockId.wireId }
                    }

                    LaunchedEffect(snapshot.works.hasNotableWorks, snapshot.totalContributions, shareFormat) {
                        if (shareFormat == AnnualShareCardFormat.WORKS_9_16 && !snapshot.works.hasNotableWorks) {
                            shareFormat = AnnualShareCardFormat.STORY_9_16
                        }
                        if (shareFormat == AnnualShareCardFormat.HEATMAP_4_5 && snapshot.totalContributions == 0) {
                            shareFormat = AnnualShareCardFormat.STORY_9_16
                        }
                    }

                    val anyOverlayOpen = showModuleOrchestrator ||
                        showPersonaEvidence ||
                        activeDrillDown != null ||
                        showShareConfirm

                    AnnualStoryShell(
                        snapshot = snapshot,
                        pages = pages,
                        moduleConfig = effectiveConfig,
                        evaluatedModules = evaluatedModules,
                        storyBackdrop = storyBackdrop,
                        anyOverlayOpen = anyOverlayOpen,
                        viewMode = viewMode,
                        onSwitchMode = { mode ->
                            viewMode = mode
                            if (mode == AnnualReportViewMode.DATA_DETAIL && state.details == null) {
                                onRequestDetails()
                            }
                        },
                        details = state.details,
                        detailsLoading = state.detailsLoading,
                        exportingCsv = state.exportingCsv,
                        theme = theme,
                        motionEnabled = motionEnabled,
                        refreshing = state.loading,
                        exporting = state.exporting,
                        exportError = state.exportError,
                        shareOptions = currentShareOptions,
                        shareLayoutSpec = shareLayoutSpec,
                        canUndoStudio = studioHistory.canUndo,
                        canRedoStudio = studioHistory.canRedo,
                        onUndoStudio = { applyStudioHistory(studioHistory.undo()) },
                        onRedoStudio = { applyStudioHistory(studioHistory.redo()) },
                        onResetStudioLayout = {
                            val resetSnap = AnnualShareStudioReducer.resetLayoutOnly(studioCurrent)
                            applyStudioHistory(studioHistory.resetToDefault(resetSnap))
                        },
                        onUpdateLayoutProportions = { nextProps ->
                            commitStudioSnapshot(studioCurrent.copy(layoutProportions = nextProps))
                        },
                        onSelectShareFormat = { fmt ->
                            shareFormat = fmt
                            sharePageIndex = 0
                            sharePageKey = ""
                            shareAnchorBlockWires = ""
                            val existingForFmt = formatHistories[fmt]
                            if (existingForFmt == null) {
                                // 首次切到新画幅时以该画幅的推荐默认积木初始化独立布局状态，同时继承当前作品墙主题设置
                                val initSnap = ShareStudioConfigSnapshot(
                                    selectedBlocks = emptySet(),
                                    blockOrder = emptyList(),
                                    blockSpanOverrides = emptyMap(),
                                    layoutPreset = AnnualShareCardLayoutEngine.LayoutPreset.EDITORIAL,
                                    workWallConfig = workWallConfig.copy(isSquare = fmt == AnnualShareCardFormat.SQUARE_1_1),
                                ).normalized()
                                formatHistories = formatHistories + (fmt to ShareStudioHistoryStack(current = initSnap))
                                if (effectiveConfig.shareBlockIds.isNotEmpty()) {
                                    onUpdateModuleConfig(effectiveConfig.copy(shareBlockIds = emptySet()))
                                }
                            } else if (existingForFmt.current.selectedBlocks != effectiveConfig.shareBlockIds) {
                                onUpdateModuleConfig(effectiveConfig.copy(shareBlockIds = existingForFmt.current.selectedBlocks))
                            }
                            onClearExportError()
                        },
                        onSelectShareTheme = {
                            shareTheme = it
                            onClearExportError()
                        },
                        onSelectSharePage = { idx ->
                            val safeIdx = idx.coerceIn(0, (shareLayoutSpec.pages.size - 1).coerceAtLeast(0))
                            sharePageIndex = safeIdx
                            shareLayoutSpec.pages.getOrNull(safeIdx)?.let { p ->
                                sharePageKey = p.pageKey
                                shareAnchorBlockWires = p.blocks.joinToString(",") { it.blockId.wireId }
                            }
                            onClearExportError()
                        },
                        onToggleShareBlock = { blockId ->
                            val currentBlocks = AnnualReportModuleRegistry.resolveShareBlocks(
                                format = shareFormat,
                                snapshot = snapshot,
                                selectedBlocks = studioCurrent.selectedBlocks,
                                rejectionInsights = rejectionInsights,
                            )
                            val nextSnap = AnnualShareStudioReducer.toggleBlockVisibility(
                                snapshot = studioCurrent,
                                resolvedActiveBlocks = currentBlocks,
                                blockId = blockId,
                            )
                            commitStudioSnapshot(nextSnap)
                        },
                        onUpdateWorkWallConfig = { nextWall ->
                            commitStudioSnapshot(studioCurrent.copy(workWallConfig = nextWall))
                        },
                        onSelectLayoutPreset = { nextPreset ->
                            commitStudioSnapshot(
                                studioCurrent.copy(
                                    layoutPreset = nextPreset,
                                    blockOrder = emptyList(),
                                    blockSpanOverrides = emptyMap(),
                                    layoutProportions = AnnualShareCardLayoutEngine.LayoutProportions(),
                                ),
                            )
                        },
                        onUpdateCustomLayout = { nextOrder, nextSpans, nextProps, followBlockId ->
                            if (followBlockId != null) {
                                pendingFollowBlockWire = followBlockId.wireId
                            }
                            commitStudioSnapshot(
                                studioCurrent.copy(
                                    blockOrder = nextOrder,
                                    blockSpanOverrides = nextSpans,
                                    layoutProportions = nextProps,
                                ),
                            )
                        },
                        onSwitchToStoryFullWorkWall = {
                            shareFormat = AnnualShareCardFormat.STORY_9_16
                            val nextWall = workWallConfig.copy(
                                mode = AnnualWorkWallEngine.WallMode.FULL,
                                isSquare = false,
                            )
                            val nextBlocks = AnnualReportModuleRegistry.resolveShareBlocks(
                                format = AnnualShareCardFormat.STORY_9_16,
                                snapshot = snapshot,
                                selectedBlocks = studioCurrent.selectedBlocks,
                                rejectionInsights = rejectionInsights,
                            ).toMutableSet()
                            nextBlocks.add(AnnualShareBlockId.WORK_WALL)
                            sharePageIndex = 0
                            commitStudioSnapshot(
                                studioCurrent.copy(
                                    selectedBlocks = nextBlocks,
                                    workWallConfig = nextWall,
                                ),
                            )
                        },
                        onToggleIncludeNickname = {
                            includeNickname = it
                            onClearExportError()
                        },
                        onOpenOrchestrator = { showModuleOrchestrator = true },
                        onRequestShare = { showShareConfirm = true },
                        onRequestSave = {
                            onSaveImage(currentShareOptions, theme.toExportPalette())
                        },
                        onRetryExport = {
                            val pal = theme.toExportPalette()
                            if (state.lastFailedAction == PendingExportAction.SAVE) {
                                onSaveImage(currentShareOptions, pal)
                            } else {
                                onShareConfirmed(currentShareOptions, pal)
                            }
                        },
                        onRegenerate = onRegenerate,
                        onClose = onClose,
                        onShowPersonaEvidence = { showPersonaEvidence = true },
                        onDrillDown = { query ->
                            activeDrillDown = query
                            if (state.details == null) {
                                onRequestDetails()
                            }
                        },
                        onRequestDetails = onRequestDetails,
                        onExportCsv = onExportCsv,
                    )

                    AnnualReportModuleOrchestratorSheet(
                        visible = showModuleOrchestrator,
                        motionEnabled = motionEnabled,
                        modules = evaluatedModules,
                        config = effectiveConfig,
                        activePageCount = pages.size,
                        theme = theme,
                        onSelectPreset = { preset ->
                            onUpdateModuleConfig(AnnualReportModuleRegistry.applyPreset(effectiveConfig, preset))
                        },
                        onToggleModule = { id, enabled ->
                            onUpdateModuleConfig(AnnualReportModuleRegistry.toggleModule(effectiveConfig, id, enabled))
                        },
                        onRetryRefresh = {
                            showModuleOrchestrator = false
                            onRegenerate()
                        },
                        onDismiss = { showModuleOrchestrator = false },
                    )

                    if (showPersonaEvidence) {
                        PersonaEvidenceDialog(
                            persona = snapshot.persona,
                            theme = theme,
                            onDismiss = { showPersonaEvidence = false },
                        )
                    }

                    activeDrillDown?.let { query ->
                        AnnualDrillDownDialog(
                            query = query,
                            details = state.details,
                            detailsLoading = state.detailsLoading,
                            zoneIdStr = snapshot.zoneId,
                            theme = theme,
                            onRequestDetails = onRequestDetails,
                            onOpenDataDetail = {
                                activeDrillDown = null
                                viewMode = AnnualReportViewMode.DATA_DETAIL
                            },
                            onDismiss = { activeDrillDown = null },
                        )
                    }

                    if (showShareConfirm) {
                        val cardsSuffix = if (shareLayoutSpec.pages.size > 1) {
                            "共 ${shareLayoutSpec.pages.size} 张 ${shareFormat.label}"
                        } else {
                            shareFormat.label
                        }
                        AlertDialog(
                            onDismissRequest = { showShareConfirm = false },
                            title = { Text(stringResource(R.string.annual_report_share_confirm_title)) },
                            text = {
                                Text(
                                    stringResource(
                                        R.string.annual_report_share_confirm_msg,
                                        "$cardsSuffix（${shareTheme.label}）",
                                    ),
                                )
                            },
                            confirmButton = {
                                Button(
                                    onClick = {
                                        showShareConfirm = false
                                        onShareConfirmed(currentShareOptions, theme.toExportPalette())
                                    },
                                ) {
                                    Text(stringResource(R.string.annual_report_share_confirm_go))
                                }
                            },
                            dismissButton = {
                                TextButton(onClick = { showShareConfirm = false }) {
                                    Text(stringResource(R.string.action_cancel))
                                }
                            },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun StoryAmbientBackdrop(
    theme: StoryVisualTheme,
    motionEnabled: Boolean = true,
) {
    val drift = if (motionEnabled) {
        val transition = rememberInfiniteTransition(label = "ambientBackdropDrift")
        transition.animateFloat(
            initialValue = -1f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 14000, easing = LinearEasing),
                repeatMode = RepeatMode.Reverse,
            ),
            label = "driftPhase",
        ).value
    } else {
        0f
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .drawWithCache {
                val w = size.width
                val h = size.height
                val bgBrush = Brush.verticalGradient(
                    colors = listOf(
                        theme.background,
                        theme.surfaceElevated.copy(alpha = if (theme.isDark) 0.55f else 0.45f),
                        theme.background,
                    ),
                )
                val shiftX = w * 0.045f * drift
                val shiftY = h * 0.025f * drift
                val c1 = Offset(w * 0.88f + shiftX, h * 0.12f - shiftY)
                val c2 = Offset(w * 0.12f - shiftX, h * 0.86f + shiftY)
                val glow1 = Brush.radialGradient(
                    colors = listOf(
                        theme.primary.copy(alpha = if (theme.isDark) 0.24f else 0.14f),
                        Color.Transparent,
                    ),
                    center = c1,
                    radius = w * 0.85f,
                )
                val glow2 = Brush.radialGradient(
                    colors = listOf(
                        theme.tertiary.copy(alpha = if (theme.isDark) 0.20f else 0.12f),
                        Color.Transparent,
                    ),
                    center = c2,
                    radius = w * 0.78f,
                )
                onDrawBehind {
                    drawRect(brush = bgBrush)
                    drawCircle(brush = glow1, radius = w * 0.85f, center = c1)
                    drawCircle(brush = glow2, radius = w * 0.78f, center = c2)
                }
            },
    )
}

/** 外部浮层专用的 COUI 17 轻量毛玻璃修饰符（严格门控 API 33+ 与模糊开关，低版本自动降级为半透明不透明表面）。 */
@Composable
private fun storyChromeGlassModifier(
    backdrop: LayerBackdrop?,
    shape: Shape,
    theme: StoryVisualTheme,
    fallbackAlpha: Float = if (theme.isDark) 0.86f else 0.92f,
): Modifier {
    val useBlur = backdrop != null && LocalCouiBlurEnabled.current && couiBlurSupported()
    return if (useBlur) {
        val style = remember(theme.isDark) { MaterialBlurDefaults.dialog(theme.isDark) }
        Modifier
            .clip(shape)
            .couiMaterialBlur(backdrop = backdrop, style = style, shape = shape)
            .border(0.8.dp, theme.border, shape)
    } else {
        Modifier
            .clip(shape)
            .background(theme.surfaceCard.copy(alpha = fallbackAlpha))
            .border(1.dp, theme.border, shape)
    }
}

@Composable
private fun AnnualStoryShell(
    snapshot: AnnualReportSnapshot,
    pages: List<AnnualStoryPage>,
    moduleConfig: AnnualReportModuleConfig,
    evaluatedModules: List<AnnualReportStoryModule>,
    storyBackdrop: LayerBackdrop?,
    anyOverlayOpen: Boolean,
    viewMode: AnnualReportViewMode,
    onSwitchMode: (AnnualReportViewMode) -> Unit,
    details: AnnualReportDetails?,
    detailsLoading: Boolean,
    exportingCsv: Boolean,
    theme: StoryVisualTheme,
    motionEnabled: Boolean,
    refreshing: Boolean,
    exporting: Boolean,
    exportError: String?,
    shareOptions: AnnualShareOptions,
    shareLayoutSpec: AnnualShareCardLayoutEngine.MultiCardLayoutSpec,
    canUndoStudio: Boolean,
    canRedoStudio: Boolean,
    onUndoStudio: () -> Unit,
    onRedoStudio: () -> Unit,
    onResetStudioLayout: () -> Unit,
    onUpdateLayoutProportions: (AnnualShareCardLayoutEngine.LayoutProportions) -> Unit,
    onSelectShareFormat: (AnnualShareCardFormat) -> Unit,
    onSelectShareTheme: (AnnualShareTheme) -> Unit,
    onSelectSharePage: (Int) -> Unit,
    onToggleShareBlock: (AnnualShareBlockId) -> Unit,
    onUpdateWorkWallConfig: (AnnualWorkWallEngine.WallConfig) -> Unit,
    onSelectLayoutPreset: (AnnualShareCardLayoutEngine.LayoutPreset) -> Unit,
    onUpdateCustomLayout: (
        List<AnnualShareBlockId>,
        Map<AnnualShareBlockId, AnnualShareCardLayoutEngine.BlockSpan>,
        AnnualShareCardLayoutEngine.LayoutProportions,
        AnnualShareBlockId?,
    ) -> Unit,
    onSwitchToStoryFullWorkWall: () -> Unit,
    onToggleIncludeNickname: (Boolean) -> Unit,
    onOpenOrchestrator: () -> Unit,
    onRequestShare: () -> Unit,
    onRequestSave: () -> Unit,
    onRetryExport: () -> Unit,
    onRegenerate: () -> Unit,
    onClose: () -> Unit,
    onShowPersonaEvidence: () -> Unit,
    onDrillDown: (AnnualDrillDownQuery) -> Unit,
    onRequestDetails: () -> Unit,
    onExportCsv: () -> Unit,
) {
    val pagerState = rememberPagerState(initialPage = 0, pageCount = { pages.size })
    val scope = rememberCoroutineScope()
    val view = LocalView.current
    val lifecycleOwner = LocalLifecycleOwner.current

    var userPaused by rememberSaveable { mutableStateOf(!motionEnabled) }
    var isHolding by remember { mutableStateOf(false) }
    var isLifecyclePaused by remember { mutableStateOf(false) }
    var segmentProgress by remember { mutableFloatStateOf(0f) }

    // 模块动态增删后确保 pager 页码合法且尽量保持在原页面
    LaunchedEffect(pages) {
        if (pages.isNotEmpty() && pagerState.currentPage >= pages.size) {
            pagerState.scrollToPage(pages.lastIndex)
        }
    }

    // 有界预热：仅在当前页或下一页涉及封面/头像时预加载所需图片，不在首屏一次性拉取全量图片
    LaunchedEffect(pagerState.currentPage, pages, snapshot.works) {
        val current = pages.getOrNull(pagerState.currentPage)
        val next = pages.getOrNull(pagerState.currentPage + 1)
        val needsMedia = current == AnnualStoryPage.FEATURED_WORKS ||
            next == AnnualStoryPage.FEATURED_WORKS ||
            current == AnnualStoryPage.SHARE_FINALE ||
            next == AnnualStoryPage.SHARE_FINALE
        if (!needsMedia) return@LaunchedEffect
        val loader = runCatching { CoverLoader.get() }.getOrNull() ?: return@LaunchedEffect
        val urls = LinkedHashSet<String>()
        snapshot.works.topAlbums.take(4).forEach { if (it.coverUrl.isNotBlank()) urls.add(it.coverUrl) }
        snapshot.works.topSongs.take(6).forEach { if (it.coverUrl.isNotBlank()) urls.add(it.coverUrl) }
        snapshot.works.topArtists.take(6).forEach { if (it.avatarUrl.isNotBlank()) urls.add(it.avatarUrl) }
        snapshot.works.worksWall.take(12).forEach { if (it.coverUrl.isNotBlank()) urls.add(it.coverUrl) }
        if (urls.isNotEmpty()) {
            loader.preload(urls.take(16), 180)
        }
    }

    // 切后台自动暂停故事计时，回到前台恢复
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE) {
                isLifecyclePaused = true
            } else if (event == Lifecycle.Event.ON_RESUME) {
                isLifecyclePaused = false
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val isUserDragging by pagerState.interactionSource.collectIsDraggedAsState()
    var pageScrollJob by remember { mutableStateOf<Job?>(null) }
    var pendingTargetPage by remember { mutableStateOf<Int?>(null) }
    val navigateToPage: (Int) -> Unit = { rawTarget ->
        val clamped = rawTarget.coerceIn(0, (pages.size - 1).coerceAtLeast(0))
        pendingTargetPage = clamped
        pageScrollJob?.cancel()
        pageScrollJob = scope.launch {
            try {
                pagerState.animateScrollToPage(clamped)
            } finally {
                if (pendingTargetPage == clamped) {
                    pendingTargetPage = null
                }
            }
        }
    }
    LaunchedEffect(isUserDragging) {
        if (isUserDragging) {
            userPaused = true
            pageScrollJob?.cancel()
            pendingTargetPage = null
        }
    }

    val safeCurrentIdx = pagerState.currentPage.coerceIn(0, (pages.size - 1).coerceAtLeast(0))
    val currentPageType = pages.getOrNull(safeCurrentIdx) ?: AnnualStoryPage.COVER
    val isLastPage = safeCurrentIdx >= pages.lastIndex
    val shouldAutoAdvance = viewMode == AnnualReportViewMode.STORY &&
        !userPaused &&
        !isHolding &&
        !isLifecyclePaused &&
        !anyOverlayOpen &&
        !isLastPage &&
        !refreshing &&
        !exporting

    val lastPageFillAnim = remember { Animatable(0f) }
    LaunchedEffect(safeCurrentIdx, pages.size, isLastPage) {
        segmentProgress = 0f
        if (isLastPage) {
            lastPageFillAnim.snapTo(0f)
            if (motionEnabled) {
                lastPageFillAnim.animateTo(1f, animationSpec = tween(280, easing = FastOutSlowInEasing))
            } else {
                lastPageFillAnim.snapTo(1f)
            }
        } else {
            lastPageFillAnim.snapTo(0f)
        }
    }

    LaunchedEffect(safeCurrentIdx, shouldAutoAdvance, pages.size) {
        if (!shouldAutoAdvance) return@LaunchedEffect
        var lastNanos = 0L
        while (segmentProgress < 1f) {
            withFrameNanos { frameNanos ->
                if (lastNanos != 0L) {
                    val deltaMs = (frameNanos - lastNanos) / 1_000_000f
                    segmentProgress = (segmentProgress + deltaMs / STORY_AUTOPLAY_DURATION_MS)
                        .coerceAtMost(1f)
                }
                lastNanos = frameNanos
            }
        }
        if (safeCurrentIdx < pages.lastIndex) {
            navigateToPage(safeCurrentIdx + 1)
        }
    }

    // 统一单指针状态机：仅在非尾页启用轻点翻页与长按暂停，且尊重子交互控件已消费事件（!change.isConsumed）
    val tapGestureModifier = if (viewMode == AnnualReportViewMode.STORY && currentPageType != AnnualStoryPage.SHARE_FINALE) {
        Modifier.pointerInput(safeCurrentIdx, pages.size) {
            val slop = viewConfiguration.touchSlop
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Main)
                val startX = down.position.x
                val startY = down.position.y
                val downTime = System.currentTimeMillis()
                isHolding = true
                var moved = false
                try {
                    while (true) {
                        val event = awaitPointerEvent(PointerEventPass.Main)
                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                        val dist = hypot(
                            (change.position.x - startX).toDouble(),
                            (change.position.y - startY).toDouble(),
                        ).toFloat()
                        if (dist > slop) moved = true
                        if (!change.pressed) {
                            val elapsed = System.currentTimeMillis() - downTime
                            if (!moved && !change.isConsumed && elapsed < 260L) {
                                val width = size.width.coerceAtLeast(1)
                                when {
                                    startX < width * 0.28f -> {
                                        val basePage = pendingTargetPage ?: pagerState.currentPage
                                        if (basePage > 0) {
                                            HapticsManager.tap(view)
                                            navigateToPage(basePage - 1)
                                        }
                                    }

                                    startX > width * 0.72f -> {
                                        val basePage = pendingTargetPage ?: pagerState.currentPage
                                        if (basePage < pages.lastIndex) {
                                            HapticsManager.tap(view)
                                            navigateToPage(basePage + 1)
                                        }
                                    }

                                    else -> userPaused = !userPaused
                                }
                            }
                            break
                        }
                    }
                } finally {
                    isHolding = false
                }
            }
        }
    } else {
        Modifier
    }

    val enabledIds = remember(evaluatedModules) {
        evaluatedModules.filter { it.isEffectivelyEnabled }.map { it.id }.toSet()
    }
    val cutoutModifier = Modifier.windowInsetsPadding(WindowInsets.displayCutout.only(WindowInsetsSides.Horizontal))

    // 分层架构：底层 Box 录屏入 storyBackdrop（环境光 + Pager/明细），顶栏/底栏位于外部同级上层，彻底杜绝自采样
    Box(modifier = Modifier.fillMaxSize()) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .then(if (storyBackdrop != null) Modifier.layerBackdrop(storyBackdrop) else Modifier),
        ) {
            val isShareStudioFullStage = viewMode == AnnualReportViewMode.STORY &&
                currentPageType == AnnualStoryPage.SHARE_FINALE
            val backdropMode = when {
                isShareStudioFullStage -> 2
                viewMode == AnnualReportViewMode.STORY && currentPageType == AnnualStoryPage.COVER -> 1
                else -> 0
            }
            androidx.compose.animation.Crossfade(
                targetState = backdropMode,
                animationSpec = tween(if (motionEnabled) 420 else 0, easing = FastOutSlowInEasing),
                label = "annualBackdropCrossfade",
            ) { mode ->
                when (mode) {
                    2 -> AnnualStudioMatteBackdrop(
                        isDark = theme.isDark,
                        baseColor = theme.background,
                        primaryColor = theme.primary,
                    )
                    1 -> AnnualAcousticAgslBackdrop(
                        baseColor = theme.background,
                        primaryColor = theme.primary,
                        accentColor = theme.secondary,
                        isDark = theme.isDark,
                        motionEnabled = motionEnabled && !isLifecyclePaused && !anyOverlayOpen,
                        enableParticles = true,
                    )
                    else -> StoryAmbientBackdrop(
                        theme = theme,
                        motionEnabled = motionEnabled && !isLifecyclePaused && !anyOverlayOpen,
                    )
                }
            }

            val topHeaderReserve by animateDpAsState(
                targetValue = when {
                    isShareStudioFullStage -> 0.dp
                    viewMode == AnnualReportViewMode.STORY -> 74.dp
                    else -> 64.dp
                },
                animationSpec = AnnualStudioMotion.dockSpringDp(motionEnabled),
                label = "annualTopReserve",
            )

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .navigationBarsPadding()
                    .then(cutoutModifier),
            ) {
                if (topHeaderReserve > 0.dp) {
                    Spacer(modifier = Modifier.height(topHeaderReserve))
                }

                AnimatedContent(
                    targetState = viewMode,
                    transitionSpec = {
                        if (motionEnabled) {
                            val dir = if (targetState == AnnualReportViewMode.DATA_DETAIL) 1 else -1
                            (fadeIn(tween(220)) + slideInVertically(tween(260, easing = FastOutSlowInEasing)) { dir * it / 24 })
                                .togetherWith(fadeOut(tween(160)) + slideOutVertically(tween(180)) { -dir * it / 32 })
                        } else {
                            fadeIn(tween(0)) togetherWith fadeOut(tween(0))
                        }
                    },
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    label = "annualViewMode",
                ) { mode ->
                    if (mode == AnnualReportViewMode.DATA_DETAIL) {
                        AnnualReportDataDetailContent(
                            snapshot = snapshot,
                            details = details,
                            detailsLoading = detailsLoading,
                            exportingCsv = exportingCsv,
                            theme = theme,
                            onRequestDetails = onRequestDetails,
                            onExportCsv = onExportCsv,
                            modifier = Modifier.fillMaxSize(),
                        )
                    } else {
                        val exportPalette = remember(theme) { theme.toExportPalette() }
                        Column(modifier = Modifier.fillMaxSize()) {
                            HorizontalPager(
                                state = pagerState,
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxWidth()
                                    .then(tapGestureModifier),
                            ) { index ->
                                val page = pages.getOrNull(index) ?: AnnualStoryPage.COVER
                                val active = pagerState.currentPage == index && !isLifecyclePaused
                                val scrollState = rememberScrollState()

                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .graphicsLayer {
                                            if (motionEnabled) {
                                                val rawOffset = pagerState.getOffsetDistanceInPages(index).coerceIn(-1f, 1f)
                                                val pageOffset = abs(rawOffset)
                                                val scale = 1f - pageOffset * 0.055f
                                                scaleX = scale
                                                scaleY = scale
                                                alpha = 1f - pageOffset * 0.32f
                                                translationX = rawOffset * 18.dp.toPx()
                                            }
                                        }
                                        .padding(horizontal = if (page == AnnualStoryPage.SHARE_FINALE) 0.dp else 20.dp),
                                    contentAlignment = Alignment.TopCenter,
                                ) {
                            if (page == AnnualStoryPage.SHARE_FINALE) {
                                Box(
                                    modifier = Modifier
                                        .widthIn(max = 600.dp)
                                        .fillMaxSize(),
                                ) {
                                    AnnualShareStudioV3(
                                        snapshot = snapshot,
                                        theme = theme,
                                        basePalette = exportPalette,
                                        options = shareOptions,
                                        layoutSpec = shareLayoutSpec,
                                        canUndo = canUndoStudio,
                                        canRedo = canRedoStudio,
                                        onUndo = onUndoStudio,
                                        onRedo = onRedoStudio,
                                        onResetLayout = onResetStudioLayout,
                                        onUpdateProportions = onUpdateLayoutProportions,
                                        motionEnabled = motionEnabled && !isLifecyclePaused && !anyOverlayOpen,
                                        exporting = exporting,
                                        exportingCsv = exportingCsv,
                                        exportError = exportError,
                                        onBackToStory = {
                                            val target = (safeCurrentIdx - 1).coerceAtLeast(0)
                                            navigateToPage(target)
                                        },
                                        onClose = onClose,
                                        onSelectFormat = onSelectShareFormat,
                                        onSelectTheme = onSelectShareTheme,
                                        onSelectPage = onSelectSharePage,
                                        onToggleShareBlock = onToggleShareBlock,
                                        onUpdateWorkWallConfig = onUpdateWorkWallConfig,
                                        onSelectLayoutPreset = onSelectLayoutPreset,
                                        onUpdateCustomLayout = onUpdateCustomLayout,
                                        onToggleIncludeNickname = onToggleIncludeNickname,
                                        onRequestShare = onRequestShare,
                                        onRequestSave = onRequestSave,
                                        onExportCsv = onExportCsv,
                                        onRetryExport = onRetryExport,
                                        onRegenerate = onRegenerate,
                                    )
                                }
                            } else {
                            Column(
                                modifier = Modifier
                                    .widthIn(max = 600.dp)
                                    .fillMaxSize()
                                    .annualReportScrollEdgeEffect(scrollState)
                                    .verticalScroll(scrollState)
                                    .padding(top = 6.dp, bottom = 28.dp),
                            ) {
                                when (page) {
                                    AnnualStoryPage.COVER -> StoryCoverPage(
                                        snapshot = snapshot,
                                        showPersonaCard = AnnualModuleId.PERSONA_IDENTITY in enabledIds,
                                        active = active,
                                        motionEnabled = motionEnabled,
                                        theme = theme,
                                        palette = exportPalette,
                                        onShowEvidence = onShowPersonaEvidence,
                                    )

                                    AnnualStoryPage.OVERVIEW -> StoryOverviewHeatmapPage(
                                        snapshot = snapshot,
                                        showHeatmap = AnnualModuleId.HEATMAP_365 in enabledIds,
                                        active = active,
                                        motionEnabled = motionEnabled,
                                        theme = theme,
                                        palette = exportPalette,
                                        onDrillDown = onDrillDown,
                                    )

                                    AnnualStoryPage.DOMAIN_DISTRIBUTION -> StoryDomainVinylPage(
                                        snapshot = snapshot,
                                        active = active,
                                        motionEnabled = motionEnabled,
                                        theme = theme,
                                        palette = exportPalette,
                                        onDrillDown = onDrillDown,
                                    )

                                    AnnualStoryPage.MONTHLY_TRAJECTORY -> StoryRhythmAndSeasonsPage(
                                        snapshot = snapshot,
                                        showMonthly = AnnualModuleId.MONTHLY_TRAJECTORY in enabledIds,
                                        showSeasons = AnnualModuleId.FOUR_SEASONS in enabledIds,
                                        showWeekHour = AnnualModuleId.WEEK_HOUR_RHYTHM in enabledIds,
                                        active = active,
                                        motionEnabled = motionEnabled,
                                        theme = theme,
                                        palette = exportPalette,
                                        onDrillDown = onDrillDown,
                                    )

                                    AnnualStoryPage.FEATURED_WORKS -> StoryFeaturedWorksPage(
                                        snapshot = snapshot,
                                        showArtists = AnnualModuleId.FEATURED_ARTISTS in enabledIds,
                                        showWorks = AnnualModuleId.FEATURED_WORKS in enabledIds,
                                        showWorksWall = AnnualModuleId.WORKS_WALL in enabledIds,
                                        active = active,
                                        motionEnabled = motionEnabled,
                                        theme = theme,
                                        onDrillDown = onDrillDown,
                                    )

                                    AnnualStoryPage.AUDIT_OUTCOMES -> StoryAuditGaugePage(
                                        snapshot = snapshot,
                                        active = active,
                                        motionEnabled = motionEnabled,
                                        theme = theme,
                                        palette = exportPalette,
                                        onDrillDown = onDrillDown,
                                    )

                                    AnnualStoryPage.MILESTONES -> StoryMilestonesRoutePage(
                                        snapshot = snapshot,
                                        active = active,
                                        motionEnabled = motionEnabled,
                                        theme = theme,
                                        onDrillDown = onDrillDown,
                                    )

                                    AnnualStoryPage.POINTS_AND_BENEFITS -> StoryPointsSankeyPage(
                                        snapshot = snapshot,
                                        active = active,
                                        motionEnabled = motionEnabled,
                                        theme = theme,
                                        palette = exportPalette,
                                        onDrillDown = onDrillDown,
                                    )

                                    AnnualStoryPage.SHARE_FINALE -> Unit
                                }
                                }
                            }
                            }
                        }

                        // 为外部悬浮底栏预留精确安全高度（分享工坊独占底栏，无需额外留空）
                        if (currentPageType != AnnualStoryPage.SHARE_FINALE) {
                            Spacer(modifier = Modifier.height(64.dp))
                        }
                    }
                }
            }
            }
        }

        // 外部上层悬浮顶栏（平滑淡入淡出过渡，故事进度条仅统计故事章节，彻底消除最后两段横条同时跳变）
        val showStoryTopHeader = !(viewMode == AnnualReportViewMode.STORY && currentPageType == AnnualStoryPage.SHARE_FINALE)
        val storyChapterCount = remember(pages) {
            pages.count { it != AnnualStoryPage.SHARE_FINALE }.coerceAtLeast(1)
        }
        val clampedStoryChapterIdx = safeCurrentIdx.coerceIn(0, storyChapterCount - 1)
        AnimatedVisibility(
            visible = showStoryTopHeader,
            enter = fadeIn(tween(if (motionEnabled) 240 else 0)) +
                slideInVertically(tween(if (motionEnabled) 260 else 0, easing = FastOutSlowInEasing)) { -it / 3 },
            exit = fadeOut(tween(if (motionEnabled) 180 else 0)) +
                slideOutVertically(tween(if (motionEnabled) 200 else 0, easing = FastOutSlowInEasing)) { -it / 3 },
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .statusBarsPadding()
                .then(cutoutModifier),
        ) {
            StoryTopHeader(
                pageCount = storyChapterCount,
                currentPage = clampedStoryChapterIdx,
                currentProgress = segmentProgress,
                year = snapshot.year,
                viewMode = viewMode,
                isShareStudio = false,
                paused = userPaused || isLastPage,
                refreshing = refreshing,
                storyBackdrop = storyBackdrop,
                theme = theme,
                onSwitchMode = onSwitchMode,
                onTogglePause = {
                    if (isLastPage) {
                        userPaused = false
                        navigateToPage(0)
                    } else {
                        userPaused = !userPaused
                    }
                },
                onOpenOrchestrator = onOpenOrchestrator,
                onRegenerate = onRegenerate,
                onClose = onClose,
            )
        }

        // 外部上层悬浮底栏（平滑淡入淡出，进入分享工坊时无缝收起）
        AnimatedVisibility(
            visible = viewMode == AnnualReportViewMode.STORY && currentPageType != AnnualStoryPage.SHARE_FINALE,
            enter = fadeIn(tween(if (motionEnabled) 240 else 0)) +
                slideInVertically(tween(if (motionEnabled) 260 else 0, easing = FastOutSlowInEasing)) { it / 2 },
            exit = fadeOut(tween(if (motionEnabled) 180 else 0)) +
                slideOutVertically(tween(if (motionEnabled) 200 else 0, easing = FastOutSlowInEasing)) { it / 2 },
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .navigationBarsPadding()
                .then(cutoutModifier),
        ) {
            StoryBottomNavBar(
                currentIndex = safeCurrentIdx,
                pageCount = pages.size,
                storyBackdrop = storyBackdrop,
                theme = theme,
                onPrev = {
                    val basePage = pendingTargetPage ?: pagerState.currentPage
                    if (basePage > 0) {
                        HapticsManager.tap(view)
                        navigateToPage(basePage - 1)
                    }
                },
                onNext = {
                    val basePage = pendingTargetPage ?: pagerState.currentPage
                    if (basePage < pages.lastIndex) {
                        HapticsManager.tap(view)
                        navigateToPage(basePage + 1)
                    }
                },
            )
        }
    }
}

@Composable
private fun StoryTopHeader(
    pageCount: Int,
    currentPage: Int,
    currentProgress: Float,
    year: Int,
    viewMode: AnnualReportViewMode,
    isShareStudio: Boolean,
    paused: Boolean,
    refreshing: Boolean,
    storyBackdrop: LayerBackdrop?,
    theme: StoryVisualTheme,
    onSwitchMode: (AnnualReportViewMode) -> Unit,
    onTogglePause: () -> Unit,
    onOpenOrchestrator: () -> Unit,
    onRegenerate: () -> Unit,
    onClose: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 6.dp),
    ) {
        if (viewMode == AnnualReportViewMode.STORY) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 2.dp)
                    .semantics {
                        contentDescription = "年度报告进度：第 ${currentPage + 1} 页，共 $pageCount 页"
                    },
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                for (i in 0 until pageCount) {
                    val isActiveSegment = i == currentPage
                    val fill = when {
                        i < currentPage -> 1f
                        isActiveSegment -> currentProgress.coerceIn(0f, 1f)
                        else -> 0f
                    }
                    val trackColor = if (isActiveSegment) {
                        theme.primary.copy(alpha = 0.32f)
                    } else {
                        theme.onBackground.copy(alpha = 0.16f)
                    }
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(3.5.dp)
                            .clip(CircleShape)
                            .background(trackColor),
                    ) {
                        if (fill > 0f) {
                            Box(
                                modifier = Modifier
                                    .fillMaxHeight()
                                    .fillMaxWidth(fill)
                                    .clip(CircleShape)
                                    .background(theme.primary),
                            )
                        }
                    }
                }
            }
            Spacer(modifier = Modifier.height(6.dp))
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // 双模式切换胶囊（故事 / 数据）— 支持 COUI 17 毛玻璃
            Row(
                modifier = Modifier
                    .then(storyChromeGlassModifier(storyBackdrop, RoundedCornerShape(999.dp), theme))
                    .padding(3.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                ModePillButton(
                    label = "$year 故事",
                    selected = viewMode == AnnualReportViewMode.STORY,
                    theme = theme,
                    onClick = { onSwitchMode(AnnualReportViewMode.STORY) },
                )
                ModePillButton(
                    label = "数据明细",
                    selected = viewMode == AnnualReportViewMode.DATA_DETAIL,
                    theme = theme,
                    onClick = { onSwitchMode(AnnualReportViewMode.DATA_DETAIL) },
                )
                if (refreshing) {
                    Spacer(modifier = Modifier.width(6.dp))
                    CircularProgressIndicator(
                        modifier = Modifier
                            .padding(end = 6.dp)
                            .size(12.dp),
                        strokeWidth = 1.8.dp,
                        color = theme.primary,
                    )
                }
            }

            Spacer(modifier = Modifier.weight(1f))

            if (viewMode == AnnualReportViewMode.STORY && !isShareStudio) {
                StoryHeaderIconButton(
                    icon = COUIIcons.Tasks,
                    contentDesc = stringResource(R.string.annual_report_orchestrate_modules),
                    storyBackdrop = storyBackdrop,
                    theme = theme,
                    onClick = onOpenOrchestrator,
                )
                StoryHeaderIconButton(
                    icon = if (paused) COUIIcons.Play else COUIIcons.Pause,
                    contentDesc = stringResource(
                        if (paused) R.string.annual_report_play else R.string.annual_report_pause,
                    ),
                    storyBackdrop = storyBackdrop,
                    theme = theme,
                    onClick = onTogglePause,
                )
            }
            StoryHeaderIconButton(
                icon = COUIIcons.Refresh,
                contentDesc = stringResource(R.string.annual_report_regenerate),
                storyBackdrop = storyBackdrop,
                theme = theme,
                enabled = !refreshing,
                onClick = onRegenerate,
            )
            StoryHeaderIconButton(
                icon = COUIIcons.Close,
                contentDesc = stringResource(R.string.annual_report_close),
                storyBackdrop = storyBackdrop,
                theme = theme,
                onClick = onClose,
            )
        }
    }
}

@Composable
private fun ModePillButton(
    label: String,
    selected: Boolean,
    theme: StoryVisualTheme,
    onClick: () -> Unit,
) {
    val bgColor by animateColorAsState(
        targetValue = if (selected) theme.primary else Color.Transparent,
        animationSpec = tween(220, easing = FastOutSlowInEasing),
        label = "modePillBg",
    )
    val textColor by animateColorAsState(
        targetValue = if (selected) Color.White else theme.onMuted,
        animationSpec = tween(220, easing = FastOutSlowInEasing),
        label = "modePillText",
    )
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(999.dp))
            .background(bgColor)
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 6.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = textColor,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            maxLines = 1,
        )
    }
}

/** 44dp–48dp 标准触控热区，视觉圆钮居中 36dp，自动接入 COUI 17 毛玻璃或低版本半透明回退。 */
@Composable
private fun StoryHeaderIconButton(
    icon: ImageVector,
    contentDesc: String,
    theme: StoryVisualTheme,
    storyBackdrop: LayerBackdrop? = null,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    Box(
        modifier = Modifier
            .size(44.dp)
            .clip(CircleShape)
            .clickable(enabled = enabled, onClick = onClick)
            .semantics { contentDescription = contentDesc },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .size(36.dp)
                .then(storyChromeGlassModifier(storyBackdrop, CircleShape, theme)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (enabled) theme.onBackground else theme.onMuted.copy(alpha = 0.45f),
                modifier = Modifier.size(17.dp),
            )
        }
    }
}

@Composable
private fun StoryBottomNavBar(
    currentIndex: Int,
    pageCount: Int,
    storyBackdrop: LayerBackdrop?,
    theme: StoryVisualTheme,
    onPrev: () -> Unit,
    onNext: () -> Unit,
) {
    val hasPrev = currentIndex > 0
    val hasNext = currentIndex < pageCount - 1
    val nextBg by animateColorAsState(
        targetValue = if (hasNext) theme.primary else theme.onBackground.copy(alpha = 0.06f),
        animationSpec = tween(220, easing = FastOutSlowInEasing),
        label = "nextPillBg",
    )
    val nextText by animateColorAsState(
        targetValue = if (hasNext) Color.White else theme.onMuted.copy(alpha = 0.50f),
        animationSpec = tween(220, easing = FastOutSlowInEasing),
        label = "nextPillText",
    )
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 18.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        Row(
            modifier = Modifier
                .widthIn(min = 272.dp, max = 400.dp)
                .fillMaxWidth()
                .then(storyChromeGlassModifier(storyBackdrop, RoundedCornerShape(999.dp), theme))
                .padding(horizontal = 5.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Box(
                modifier = Modifier
                    .heightIn(min = 42.dp)
                    .clip(RoundedCornerShape(999.dp))
                    .background(if (hasPrev) theme.onBackground.copy(alpha = if (theme.isDark) 0.10f else 0.06f) else Color.Transparent)
                    .clickable(enabled = hasPrev, onClick = onPrev)
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = "上一页",
                    style = MaterialTheme.typography.labelLarge,
                    color = if (hasPrev) theme.onBackground else theme.onMuted.copy(alpha = 0.35f),
                    fontWeight = FontWeight.Medium,
                )
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(6.dp)
                        .clip(CircleShape)
                        .background(theme.primary),
                )
                AnimatedContent(
                    targetState = currentIndex,
                    transitionSpec = {
                        val dir = if (targetState >= initialState) 1 else -1
                        (fadeIn(tween(180)) + slideInVertically(tween(200)) { dir * it / 2 })
                            .togetherWith(fadeOut(tween(140)) + slideOutVertically(tween(160)) { -dir * it / 2 })
                    },
                    label = "pageCounter",
                ) { idx ->
                    Text(
                        text = "${idx + 1} / $pageCount",
                        style = MaterialTheme.typography.labelMedium,
                        color = theme.onBackground.copy(alpha = 0.85f),
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }
            Box(
                modifier = Modifier
                    .heightIn(min = 42.dp)
                    .clip(RoundedCornerShape(999.dp))
                    .background(nextBg)
                    .clickable(enabled = hasNext, onClick = onNext)
                    .padding(horizontal = 18.dp, vertical = 10.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = if (hasNext) "下一页" else "已到尾页",
                    style = MaterialTheme.typography.labelLarge,
                    color = nextText,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }
    }
}

// ----------------------------------------------------------------------
// Phase 2 差异化故事化内容页面（每页独立数据艺术视觉）
// ----------------------------------------------------------------------

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun StoryCoverPage(
    snapshot: AnnualReportSnapshot,
    showPersonaCard: Boolean,
    active: Boolean,
    motionEnabled: Boolean,
    theme: StoryVisualTheme,
    palette: AnnualShareCardPalette,
    onShowEvidence: () -> Unit,
) {
    val artProgress = rememberSettledProgress(active = active, motionEnabled = motionEnabled, durationMs = 760)
    val enterProgress = rememberSettledProgress(active = active, motionEnabled = motionEnabled, durationMs = 620)
    val zone = remember(snapshot.zoneId) {
        runCatching { ZoneId.of(snapshot.zoneId) }.getOrDefault(ZoneId.systemDefault())
    }
    val editionLabel = remember(snapshot.generatedAtMillis, snapshot.isFinalEdition, snapshot.zoneId) {
        if (snapshot.isFinalEdition) {
            "${snapshot.year} 终版报告"
        } else {
            val formatted = Instant.ofEpochMilli(snapshot.generatedAtMillis)
                .atZone(zone)
                .format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm", Locale.CHINA))
            "统计截至 $formatted"
        }
    }

    if (!showPersonaCard) {
        Spacer(modifier = Modifier.height(26.dp))
    }

    // 数据驱动星轨年轮封面（星点入场汇聚，与分享艺术同源）
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(248.dp)
            .semantics {
                contentDescription = "${snapshot.year} 年云小编年度共建报告封面，12 个月密度年轮与星轨图"
            },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .drawWithCache {
                    onDrawBehind {
                        drawIntoCanvas { canvas ->
                            AnnualCanvasRenderer.drawCoverArtwork(
                                canvas = canvas.nativeCanvas,
                                w = size.width,
                                h = size.height,
                                snapshot = snapshot,
                                palette = palette,
                                progress = artProgress,
                            )
                        }
                    }
                },
        )
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.staggerReveal(enterProgress, index = 0),
        ) {
            Text(
                text = snapshot.year.toString(),
                fontSize = 72.sp,
                fontWeight = FontWeight.Black,
                color = theme.primary,
                letterSpacing = (-2).sp,
            )
            Text(
                text = "云小编年度共建报告",
                style = MaterialTheme.typography.titleSmall,
                color = theme.onBackground.copy(alpha = 0.88f),
                fontWeight = FontWeight.SemiBold,
            )
        }
    }

    if (showPersonaCard) {
        Spacer(modifier = Modifier.height(10.dp))

        // 双标签共建人格卡片 + 查看判定依据入口
        StoryCard(
            theme = theme,
            highlighted = true,
            modifier = Modifier.staggerReveal(enterProgress, index = 1),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = "年度共建人格",
                    style = MaterialTheme.typography.labelSmall,
                    color = theme.primary,
                    fontWeight = FontWeight.Bold,
                )
                if (snapshot.persona.evidences.isNotEmpty()) {
                    Text(
                        text = "查看判定依据 ›",
                        style = MaterialTheme.typography.labelMedium,
                        color = theme.primary,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .clickable(onClick = onShowEvidence)
                            .padding(horizontal = 8.dp, vertical = 4.dp),
                    )
                }
            }
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = snapshot.persona.primaryTitle.ifEmpty { snapshot.personaTitle.ifEmpty { "曲库共建同行者" } },
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Black,
                color = theme.onBackground,
            )
            if (snapshot.persona.rhythmTag.isNotEmpty()) {
                Spacer(modifier = Modifier.height(6.dp))
                StoryPill(text = "节奏标签 · ${snapshot.persona.rhythmTag}", theme = theme, accent = true)
            }
            Spacer(modifier = Modifier.height(10.dp))
            Text(
                text = snapshot.personaSummary,
                style = MaterialTheme.typography.bodyMedium,
                color = theme.onMuted,
                lineHeight = 22.sp,
            )
            Spacer(modifier = Modifier.height(12.dp))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (snapshot.nickname.isNotEmpty()) {
                    StoryPill(text = snapshot.nickname, theme = theme, accent = true)
                }
                if (snapshot.currentLevel > 0) {
                    val lvText = if (snapshot.currentLevelDesc.isNotEmpty()) {
                        "当前 Lv.${snapshot.currentLevel} · ${snapshot.currentLevelDesc}"
                    } else {
                        "当前 Lv.${snapshot.currentLevel}"
                    }
                    StoryPill(text = lvText, theme = theme, accent = false)
                }
            }
        }
    }

    Spacer(modifier = Modifier.height(12.dp))

    StoryCard(
        theme = theme,
        modifier = Modifier.staggerReveal(enterProgress, index = 2),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(
                imageVector = COUIIcons.Timer,
                contentDescription = null,
                tint = theme.primary,
                modifier = Modifier.size(18.dp),
            )
            Text(
                text = "$editionLabel（时区 ${snapshot.zoneId}）",
                style = MaterialTheme.typography.bodySmall,
                color = theme.onBackground,
                fontWeight = FontWeight.Medium,
            )
        }
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = "年度记录按提交时间归属 ${snapshot.year} 年；已锁定生成时区防跨区漂移，年底后可点击右上角重新生成终版。",
            style = MaterialTheme.typography.labelSmall,
            color = theme.onMuted,
            lineHeight = 18.sp,
        )
        if (snapshot.completeness.hasPartialGap) {
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = buildCompletenessNotice(snapshot.completeness),
                style = MaterialTheme.typography.labelSmall,
                color = theme.warning,
                lineHeight = 18.sp,
            )
        }
    }

    Spacer(modifier = Modifier.height(12.dp))
    Text(
        text = stringResource(R.string.annual_report_tap_hint),
        style = MaterialTheme.typography.labelSmall,
        color = theme.onMuted.copy(alpha = 0.78f),
        textAlign = TextAlign.Center,
        modifier = Modifier.fillMaxWidth(),
    )
}

/** Page 2：年度总览 + 可选 365 天贡献日历热力图（横轴对齐优化 + 大字号适配 + 空年优雅态）。 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun StoryOverviewHeatmapPage(
    snapshot: AnnualReportSnapshot,
    showHeatmap: Boolean,
    active: Boolean,
    motionEnabled: Boolean,
    theme: StoryVisualTheme,
    palette: AnnualShareCardPalette,
    onDrillDown: (AnnualDrillDownQuery) -> Unit,
) {
    val settledTotal = rememberSettledInt(snapshot.totalContributions, active, motionEnabled)
    val settledDays = rememberSettledInt(snapshot.activeDaysCount, active, motionEnabled)
    val settledStreak = rememberSettledInt(snapshot.longestStreakDays, active, motionEnabled)
    val hmProgress = rememberSettledProgress(active = active, motionEnabled = motionEnabled, durationMs = 700)
    val enterProgress = rememberSettledProgress(active = active, motionEnabled = motionEnabled, durationMs = 560)
    val largeFont = LocalDensity.current.fontScale >= 1.45f

    StoryPageTitle(
        kicker = if (showHeatmap) "年度贡献总览 · 365 天足迹" else "年度贡献总览",
        title = if (snapshot.totalContributions > 0) "这一年，你为曲库留下了" else "${snapshot.year} 年曲库共建总览",
        theme = theme,
    )

    Spacer(modifier = Modifier.height(12.dp))

    if (snapshot.totalContributions <= 0) {
        Spacer(modifier = Modifier.height(24.dp))
        StoryCard(theme = theme, highlighted = true) {
            Text(
                text = "本年度暂无提交记录",
                style = MaterialTheme.typography.titleMedium,
                color = theme.onBackground,
                fontWeight = FontWeight.Bold,
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = "当你在 ${snapshot.year} 年完成第一笔曲库共建后，这里将自动呈现活跃天数、365 天贡献日历与首笔足迹。",
                style = MaterialTheme.typography.bodySmall,
                color = theme.onMuted,
                lineHeight = 20.sp,
            )
        }
        return
    }

    // 大数字与三项核心指标（大字号下自适应折行，杜绝截断）
    StoryCard(
        theme = theme,
        highlighted = true,
        modifier = Modifier.staggerReveal(enterProgress, index = 0),
    ) {
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
            modifier = Modifier.semantics {
                contentDescription = "${snapshot.year} 年累计提交 ${snapshot.totalContributions} 条曲库共建"
            },
        ) {
            Text(
                text = settledTotal.toString(),
                fontSize = if (largeFont) 44.sp else 56.sp,
                fontWeight = FontWeight.Black,
                color = theme.primary,
                lineHeight = if (largeFont) 48.sp else 60.sp,
            )
            Text(
                text = "条曲库共建",
                style = MaterialTheme.typography.titleMedium,
                color = theme.onBackground,
                modifier = Modifier.padding(top = if (largeFont) 16.dp else 24.dp),
            )
        }
        Spacer(modifier = Modifier.height(12.dp))
        if (largeFont) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                MetricMiniTile(
                    label = "活跃天数",
                    value = "$settledDays 天",
                    semanticValue = "活跃天数 ${snapshot.activeDaysCount} 天",
                    theme = theme,
                    modifier = Modifier.fillMaxWidth().staggerReveal(enterProgress, index = 1),
                )
                MetricMiniTile(
                    label = "最长连续",
                    value = "$settledStreak 天",
                    semanticValue = "最长连续 ${snapshot.longestStreakDays} 天",
                    theme = theme,
                    modifier = Modifier.fillMaxWidth().staggerReveal(enterProgress, index = 2),
                )
                MetricMiniTile(
                    label = "最高产日",
                    value = if (snapshot.peakDayCount > 0) "${snapshot.peakDayCount} 条" else "—",
                    sub = snapshot.peakDayLabel,
                    semanticValue = "最高产日 ${snapshot.peakDayLabel} ${snapshot.peakDayCount} 条",
                    theme = theme,
                    modifier = Modifier
                        .fillMaxWidth()
                        .staggerReveal(enterProgress, index = 3)
                        .clickable(enabled = snapshot.heatmap.peakDayOfYear > 0) {
                            onDrillDown(
                                AnnualDrillDownQuery.ByDayOfYear(
                                    snapshot.heatmap.peakDayOfYear,
                                    snapshot.peakDayLabel.ifEmpty { "最高产日" },
                                ),
                            )
                        },
                )
            }
        } else {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                MetricMiniTile(
                    label = "活跃天数",
                    value = "$settledDays 天",
                    semanticValue = "活跃天数 ${snapshot.activeDaysCount} 天",
                    theme = theme,
                    modifier = Modifier.weight(1f).staggerReveal(enterProgress, index = 1),
                )
                MetricMiniTile(
                    label = "最长连续",
                    value = "$settledStreak 天",
                    semanticValue = "最长连续 ${snapshot.longestStreakDays} 天",
                    theme = theme,
                    modifier = Modifier.weight(1f).staggerReveal(enterProgress, index = 2),
                )
                MetricMiniTile(
                    label = "最高产日",
                    value = if (snapshot.peakDayCount > 0) "${snapshot.peakDayCount} 条" else "—",
                    sub = snapshot.peakDayLabel,
                    semanticValue = "最高产日 ${snapshot.peakDayLabel} ${snapshot.peakDayCount} 条",
                    theme = theme,
                    modifier = Modifier
                        .weight(1f)
                        .staggerReveal(enterProgress, index = 3)
                        .clickable(enabled = snapshot.heatmap.peakDayOfYear > 0) {
                            onDrillDown(
                                AnnualDrillDownQuery.ByDayOfYear(
                                    snapshot.heatmap.peakDayOfYear,
                                    snapshot.peakDayLabel.ifEmpty { "最高产日" },
                                ),
                            )
                        },
                )
            }
        }
    }

    if (showHeatmap) {
        Spacer(modifier = Modifier.height(12.dp))

        // 365 天日历热力图（紧贴网格横轴 + 精确闰年周列刻度线 + 星期左轴 + 底部色阶）
        StoryCard(
            theme = theme,
            modifier = Modifier.staggerReveal(enterProgress, index = 2),
        ) {
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    text = "${snapshot.heatmap.yearLengthDays} 天贡献日历",
                    style = MaterialTheme.typography.titleSmall,
                    color = theme.onBackground,
                    fontWeight = FontWeight.Bold,
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        Box(
                            modifier = Modifier
                                .size(9.dp)
                                .border(1.5.dp, Color(palette.secondaryArgb), RoundedCornerShape(2.5.dp)),
                        )
                        Text(
                            text = "最长连续",
                            style = MaterialTheme.typography.labelSmall,
                            color = theme.onMuted,
                        )
                    }
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        Box(
                            modifier = Modifier
                                .size(9.dp)
                                .border(1.8.dp, Color(palette.warningArgb), RoundedCornerShape(2.5.dp)),
                        )
                        Text(
                            text = "最高产日",
                            style = MaterialTheme.typography.labelSmall,
                            color = theme.onMuted,
                        )
                    }
                }
            }
            Spacer(modifier = Modifier.height(10.dp))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(148.dp)
                    .semantics {
                        contentDescription =
                            "${snapshot.year} 年日历热力图：单日贡献区间 0 至 ${snapshot.heatmap.maxDailyCount} 条，共 ${snapshot.activeDaysCount} 个活跃日，最长连续 ${snapshot.longestStreakDays} 天，最高产日 ${snapshot.peakDayLabel} 提交 ${snapshot.peakDayCount} 条"
                    }
                    .drawWithCache {
                        val rect = RectF(0f, 0f, size.width, size.height)
                        onDrawBehind {
                            drawIntoCanvas { c ->
                                AnnualCanvasRenderer.drawHeatmap365(
                                    canvas = c.nativeCanvas,
                                    bounds = rect,
                                    snapshot = snapshot,
                                    palette = palette,
                                    progress = hmProgress,
                                    showMonthLabels = true,
                                )
                            }
                        }
                    },
            )
        }
    }

    // 年度首笔足迹（点击可钻取当天记录并默认在网易云打开）
    snapshot.firstContribution?.let { first ->
        Spacer(modifier = Modifier.height(12.dp))
        val zone = remember(snapshot.zoneId) {
            runCatching { ZoneId.of(snapshot.zoneId) }.getOrDefault(ZoneId.systemDefault())
        }
        val firstZdt = remember(first.createTime, snapshot.zoneId) {
            Instant.ofEpochMilli(first.createTime).atZone(zone)
        }
        val firstTimeText = remember(firstZdt) {
            firstZdt.format(DateTimeFormatter.ofPattern("yyyy 年 M 月 d 日 HH:mm", Locale.CHINA))
        }
        StoryCard(
            theme = theme,
            modifier = Modifier
                .staggerReveal(enterProgress, index = 3)
                .clickable {
                    onDrillDown(
                        AnnualDrillDownQuery.ByDayOfYear(
                            firstZdt.dayOfYear,
                            firstZdt.format(DateTimeFormatter.ofPattern("M 月 d 日", Locale.CHINA)),
                        ),
                    )
                },
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "${snapshot.year} 年的第一笔足迹",
                    style = MaterialTheme.typography.labelMedium,
                    color = theme.primary,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    text = "查看当日 ›",
                    style = MaterialTheme.typography.labelSmall,
                    color = theme.onMuted,
                )
            }
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = first.name.ifEmpty { AnnualReportAggregator.typeDisplayName(first.type) },
                style = MaterialTheme.typography.titleMedium,
                color = theme.onBackground,
                fontWeight = FontWeight.Bold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (first.artistName.isNotEmpty()) {
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = first.artistName,
                    style = MaterialTheme.typography.bodySmall,
                    color = theme.onMuted,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(modifier = Modifier.height(8.dp))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                StoryPill(text = AnnualReportAggregator.typeDisplayName(first.type), theme = theme, accent = false)
                StoryPill(text = firstTimeText, theme = theme, accent = false)
            }
        }
    }
}

/** Page 3：贡献领域黑胶同心唱片环 + 选中环高亮聚焦 + 可钻取明细列表。 */
@Composable
private fun StoryDomainVinylPage(
    snapshot: AnnualReportSnapshot,
    active: Boolean,
    motionEnabled: Boolean,
    theme: StoryVisualTheme,
    palette: AnnualShareCardPalette,
    onDrillDown: (AnnualDrillDownQuery) -> Unit,
) {
    val knownStats = remember(snapshot.typeDistribution) { snapshot.typeDistribution.filter { it.type != 0 } }
    val otherStat = remember(snapshot.typeDistribution) { snapshot.typeDistribution.firstOrNull { it.type == 0 } }
    val top = knownStats.firstOrNull() ?: snapshot.typeDistribution.firstOrNull()
    val topName = top?.let { AnnualReportAggregator.typeDisplayName(it.type) } ?: "曲库共建"
    val ringProgress = rememberSettledProgress(active = active, motionEnabled = motionEnabled, durationMs = 740)
    val enterProgress = rememberSettledProgress(active = active, motionEnabled = motionEnabled, durationMs = 560)
    val ringColors = remember(palette) { AnnualCanvasRenderer.domainPaletteColors(palette) }
    var focusedIdx by remember { mutableIntStateOf(-1) }

    StoryPageTitle(
        kicker = "贡献领域分布",
        title = "你最常深耕「$topName」",
        subtitle = "覆盖 ${snapshot.knownDomainCount} 个官方曲库共建方向 · 点击任意领域聚焦圆环并查看明细",
        theme = theme,
    )

    Spacer(modifier = Modifier.height(14.dp))

    // 黑胶同心唱片环可视化（支持选中高亮）
    val topSummary = top?.let {
        "主攻领域为 $topName（${it.count} 条，占 ${AnnualReportAggregator.formatSharePercent(it.share, it.count)}）"
    } ?: "主攻领域为 $topName"
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(216.dp)
            .semantics {
                contentDescription = "黑胶唱片同心环贡献领域图：共 ${snapshot.totalContributions} 条贡献，覆盖 ${snapshot.knownDomainCount} 个官方方向，$topSummary"
            },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .size(210.dp)
                .drawWithCache {
                    val rect = RectF(0f, 0f, size.width, size.height)
                    onDrawBehind {
                        drawIntoCanvas { c ->
                            AnnualCanvasRenderer.drawDomainVinylRings(
                                canvas = c.nativeCanvas,
                                bounds = rect,
                                snapshot = snapshot,
                                palette = palette,
                                progress = ringProgress,
                                highlightedIndex = focusedIdx,
                            )
                        }
                    }
                },
        )
    }

    Spacer(modifier = Modifier.height(12.dp))

    StoryCard(theme = theme) {
        knownStats.forEachIndexed { idx, stat ->
            val dotColor = Color(ringColors[idx % ringColors.size])
            val isHighlighted = focusedIdx == idx || (focusedIdx < 0 && idx == 0)
            if (idx > 0) Spacer(modifier = Modifier.height(8.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .staggerReveal(enterProgress, index = idx.coerceAtMost(5))
                    .clip(RoundedCornerShape(14.dp))
                    .background(theme.onBackground.copy(alpha = if (isHighlighted) 0.085f else 0.035f))
                    .clickable {
                        focusedIdx = idx
                        onDrillDown(AnnualDrillDownQuery.ByDomain(stat.type))
                    }
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .size(10.dp)
                        .clip(CircleShape)
                        .background(dotColor),
                )
                Spacer(modifier = Modifier.width(8.dp))
                Icon(
                    imageVector = domainIcon(stat.type),
                    contentDescription = null,
                    tint = if (isHighlighted) theme.primary else theme.onMuted,
                    modifier = Modifier.size(17.dp),
                )
                Spacer(modifier = Modifier.width(8.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = AnnualReportAggregator.typeDisplayName(stat.type),
                        style = MaterialTheme.typography.bodyMedium,
                        color = theme.onBackground,
                        fontWeight = if (isHighlighted) FontWeight.Bold else FontWeight.Medium,
                    )
                    if (stat.approvedCount > 0) {
                        Text(
                            text = "已通过 ${stat.approvedCount} 条",
                            style = MaterialTheme.typography.labelSmall,
                            color = theme.onMuted,
                        )
                    }
                }
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = "${stat.count} 条 · ${AnnualReportAggregator.formatSharePercent(stat.share, stat.count)}",
                    style = MaterialTheme.typography.labelMedium,
                    color = if (isHighlighted) theme.primary else theme.onMuted,
                    fontWeight = FontWeight.Bold,
                )
            }
        }

        if (otherStat != null && otherStat.count > 0) {
            Spacer(modifier = Modifier.height(10.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(theme.onBackground.copy(alpha = 0.03f))
                    .clickable { onDrillDown(AnnualDrillDownQuery.ByDomain(0)) }
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = "另含未归类其他贡献（不计入官方领域数）",
                    style = MaterialTheme.typography.labelSmall,
                    color = theme.onMuted,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    text = "${otherStat.count} 条 · ${AnnualReportAggregator.formatSharePercent(otherStat.share, otherStat.count)} ›",
                    style = MaterialTheme.typography.labelSmall,
                    color = theme.onMuted,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }
    }
}

/** Page 4：12 月音频波形 + 四季画像 + 7×24 时段节奏矩阵（按用户模块配置条件展示，隐藏块零占位）。 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun StoryRhythmAndSeasonsPage(
    snapshot: AnnualReportSnapshot,
    showMonthly: Boolean,
    showSeasons: Boolean,
    showWeekHour: Boolean,
    active: Boolean,
    motionEnabled: Boolean,
    theme: StoryVisualTheme,
    palette: AnnualShareCardPalette,
    onDrillDown: (AnnualDrillDownQuery) -> Unit,
) {
    val activeMonths = snapshot.monthlyStats.count { it.totalCount > 0 }
    val waveProgress = rememberSettledProgress(active = active, motionEnabled = motionEnabled, durationMs = 760)
    val enterProgress = rememberSettledProgress(active = active, motionEnabled = motionEnabled, durationMs = 600)
    val headline = if (snapshot.peakMonth > 0 && snapshot.peakMonthCount > 0) {
        "${snapshot.peakMonth} 月奏响你的年度最高音"
    } else {
        "年度时间节奏与四季"
    }

    StoryPageTitle(
        kicker = "年度节奏 · 四季与 7×24 分布",
        title = headline,
        subtitle = "全年 $activeMonths 个活跃月份 · 固定按 ${snapshot.zoneId} 提交时间统计",
        theme = theme,
    )

    if (showMonthly) {
        Spacer(modifier = Modifier.height(12.dp))

        // 12 个月连续波形 + 四季背景色带（PathMeasure 逐步描绘）
        StoryCard(theme = theme) {
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    text = "12 个月共建波形",
                    style = MaterialTheme.typography.titleSmall,
                    color = theme.onBackground,
                    fontWeight = FontWeight.Bold,
                )
                if (snapshot.peakMonth > 0 && snapshot.peakMonthCount > 0) {
                    StoryPill(
                        text = "峰值 ${snapshot.peakMonth} 月 · ${snapshot.peakMonthCount} 条",
                        theme = theme,
                        accent = true,
                    )
                }
            }
            Spacer(modifier = Modifier.height(10.dp))
            val waveScale = remember(snapshot.monthlyStats) {
                AnnualArtSpecBuilder.buildNiceScale(snapshot.monthlyStats.maxOfOrNull { it.totalCount } ?: 0)
            }
            val chartDesc = remember(snapshot.monthlyStats, snapshot.peakMonth, snapshot.peakMonthCount, waveScale) {
                val peakPart = if (snapshot.peakMonth > 0 && snapshot.peakMonthCount > 0) {
                    "峰值 ${snapshot.peakMonth} 月 ${snapshot.peakMonthCount} 条；"
                } else {
                    ""
                }
                val monthlyPart = snapshot.monthlyStats.joinToString("，") { "${it.month}月${it.totalCount}条" }
                "12个月共建波形图：纵轴区间 0 至 ${waveScale.ceiling} 条，${peakPart}$monthlyPart"
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(168.dp)
                    .semantics { contentDescription = chartDesc }
                    .drawWithCache {
                        val rect = RectF(0f, 0f, size.width, size.height)
                        onDrawBehind {
                            drawIntoCanvas { c ->
                                AnnualCanvasRenderer.drawMonthlyWaveform(
                                    canvas = c.nativeCanvas,
                                    bounds = rect,
                                    snapshot = snapshot,
                                    palette = palette,
                                    progress = waveProgress,
                                    showMonthLabels = true,
                                )
                            }
                        }
                    },
            )
            Spacer(modifier = Modifier.height(8.dp))
            // 可点击钻取月份胶囊条（接入横向柔边渐隐）
            val monthScroll = rememberScrollState()
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .annualReportHorizontalEdgeEffect(monthScroll)
                    .horizontalScroll(monthScroll),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                for (m in snapshot.monthlyStats) {
                    if (m.totalCount > 0) {
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = if (m.month == snapshot.peakMonth) {
                                theme.primary.copy(alpha = if (theme.isDark) 0.26f else 0.16f)
                            } else {
                                theme.onBackground.copy(alpha = 0.06f)
                            },
                            modifier = Modifier
                                .clip(RoundedCornerShape(999.dp))
                                .clickable { onDrillDown(AnnualDrillDownQuery.ByMonth(m.month)) },
                        ) {
                            Text(
                                text = "${m.month}月 ${m.totalCount}",
                                style = MaterialTheme.typography.labelSmall,
                                color = if (m.month == snapshot.peakMonth) theme.primary else theme.onMuted,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                            )
                        }
                    }
                }
            }
        }
    }

    // 四季共建画像（2×2 卡片，大字号自动切单列防截断）
    if (showSeasons && snapshot.seasons.size == 4) {
        Spacer(modifier = Modifier.height(12.dp))
        val largeFont = LocalDensity.current.fontScale >= 1.5f
        StoryCard(theme = theme) {
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = "四季共建画像",
                    style = MaterialTheme.typography.titleSmall,
                    color = theme.onBackground,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    text = "同年自然月口径（冬=1·2·12月）",
                    style = MaterialTheme.typography.labelSmall,
                    color = theme.onMuted,
                )
            }
            Spacer(modifier = Modifier.height(10.dp))
            val maxSeasonCount = remember(snapshot.seasons) { snapshot.seasons.maxOfOrNull { it.totalCount } ?: 0 }
            val annualSeasonTotal = remember(snapshot.seasons) { snapshot.seasons.sumOf { it.totalCount } }
            if (largeFont) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    snapshot.seasons.forEachIndexed { idx, s ->
                        SeasonMiniCard(s, annualSeasonTotal, maxSeasonCount, theme, Modifier.fillMaxWidth().staggerReveal(enterProgress, idx))
                    }
                }
            } else {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SeasonMiniCard(snapshot.seasons[0], annualSeasonTotal, maxSeasonCount, theme, Modifier.weight(1f).staggerReveal(enterProgress, 0))
                    SeasonMiniCard(snapshot.seasons[1], annualSeasonTotal, maxSeasonCount, theme, Modifier.weight(1f).staggerReveal(enterProgress, 1))
                }
                Spacer(modifier = Modifier.height(8.dp))
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SeasonMiniCard(snapshot.seasons[2], annualSeasonTotal, maxSeasonCount, theme, Modifier.weight(1f).staggerReveal(enterProgress, 2))
                    SeasonMiniCard(snapshot.seasons[3], annualSeasonTotal, maxSeasonCount, theme, Modifier.weight(1f).staggerReveal(enterProgress, 3))
                }
            }
        }
    }

    // 7×24 节奏热力矩阵
    if (showWeekHour) {
        Spacer(modifier = Modifier.height(12.dp))
        StoryCard(theme = theme) {
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    text = "7×24 时段热力分布",
                    style = MaterialTheme.typography.titleSmall,
                    color = theme.onBackground,
                    fontWeight = FontWeight.Bold,
                )
                val hm = snapshot.heatmap
                if (hm.peakWeekday > 0 && hm.peakTimeSlotLabel.isNotEmpty()) {
                    StoryPill(
                        text = "${AnnualReportAggregator.weekdayLabel(hm.peakWeekday)} · ${hm.peakTimeSlotLabel}",
                        theme = theme,
                        accent = true,
                    )
                }
            }
            Spacer(modifier = Modifier.height(10.dp))
            val maxSlotCount = remember(snapshot.heatmap.weekHourMatrix) { snapshot.heatmap.weekHourMatrix.maxOrNull() ?: 0 }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(164.dp)
                    .semantics {
                        contentDescription = "7乘24小时贡献分布矩阵：单时段区间 0 至 ${maxSlotCount} 条，最活跃星期为${
                            AnnualReportAggregator.weekdayLabel(snapshot.heatmap.peakWeekday)
                        }，最活跃时段为${snapshot.heatmap.peakTimeSlotLabel}"
                    }
                    .drawWithCache {
                        val rect = RectF(0f, 0f, size.width, size.height)
                        onDrawBehind {
                            drawIntoCanvas { c ->
                                AnnualCanvasRenderer.drawWeekHourMatrix(
                                    canvas = c.nativeCanvas,
                                    bounds = rect,
                                    snapshot = snapshot,
                                    palette = palette,
                                    progress = waveProgress,
                                )
                            }
                        }
                    },
            )
        }
    }
}

@Composable
private fun SeasonMiniCard(
    season: AnnualSeasonStat,
    annualTotal: Int,
    maxSeasonCount: Int,
    theme: StoryVisualTheme,
    modifier: Modifier = Modifier,
) {
    val isPeakSeason = maxSeasonCount > 0 && season.totalCount == maxSeasonCount
    val relRatio = if (maxSeasonCount > 0) (season.totalCount.toFloat() / maxSeasonCount).coerceIn(0f, 1f) else 0f
    val shareText = if (annualTotal > 0) {
        AnnualReportAggregator.formatSharePercent(season.totalCount.toFloat() / annualTotal, season.totalCount)
    } else {
        "0%"
    }
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .background(theme.onBackground.copy(alpha = if (theme.isDark) 0.06f else 0.045f))
            .padding(horizontal = 12.dp, vertical = 10.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "${season.label}季",
                style = MaterialTheme.typography.labelLarge,
                color = theme.primary,
                fontWeight = FontWeight.Bold,
            )
            Text(
                text = season.monthsDesc,
                style = MaterialTheme.typography.labelSmall,
                color = theme.onMuted,
            )
        }
        Spacer(modifier = Modifier.height(4.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.Bottom,
        ) {
            Text(
                text = "${season.totalCount} 条",
                style = MaterialTheme.typography.titleMedium,
                color = theme.onBackground,
                fontWeight = FontWeight.Bold,
            )
            Text(
                text = shareText,
                style = MaterialTheme.typography.labelSmall,
                color = if (isPeakSeason) theme.primary else theme.onMuted,
                fontWeight = if (isPeakSeason) FontWeight.Bold else FontWeight.Medium,
            )
        }
        Spacer(modifier = Modifier.height(5.dp))
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(4.dp)
                .clip(RoundedCornerShape(999.dp))
                .background(theme.onBackground.copy(alpha = if (theme.isDark) 0.12f else 0.08f)),
        ) {
            if (relRatio > 0f) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(relRatio)
                        .fillMaxHeight()
                        .clip(RoundedCornerShape(999.dp))
                        .background(if (isPeakSeason) theme.primary else theme.primary.copy(alpha = 0.55f)),
                )
            }
        }
        Spacer(modifier = Modifier.height(6.dp))
        val topDomain = if (season.topType != 0) AnnualReportAggregator.typeDisplayName(season.topType) else "本季休整"
        Text(
            text = "主打：$topDomain",
            style = MaterialTheme.typography.labelSmall,
            color = theme.onMuted,
            lineHeight = 16.sp,
        )
        if (season.peakDayCount > 0) {
            Text(
                text = "峰值：${season.peakDayLabel}（${season.peakDayCount} 条）",
                style = MaterialTheme.typography.labelSmall,
                color = theme.onMuted,
                lineHeight = 16.sp,
            )
        }
    }
}

/** Page 5（条件化页面）：年度共建代表作品、代表专辑/歌曲、音乐人头像与作品墙（120Hz 可见性动效 + 点击钻取）。 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun StoryFeaturedWorksPage(
    snapshot: AnnualReportSnapshot,
    showArtists: Boolean,
    showWorks: Boolean,
    showWorksWall: Boolean,
    active: Boolean,
    motionEnabled: Boolean,
    theme: StoryVisualTheme,
    onDrillDown: (AnnualDrillDownQuery) -> Unit,
) {
    val works = snapshot.works
    val enterProgress = rememberSettledProgress(active = active, motionEnabled = motionEnabled, durationMs = 560)
    var expandWorksWall by rememberSaveable(snapshot.year) { mutableStateOf(false) }

    val leadArtist = if (showArtists) works.topArtists.firstOrNull() else null
    val leadAlbum = if (showWorks) works.topAlbums.firstOrNull() else null
    val headline = when {
        leadArtist != null -> "这一年你为「${leadArtist.name}」共建最多"
        leadAlbum != null -> "年度最常打磨的专辑《${leadAlbum.name}》"
        else -> "你反复打磨的代表作品"
    }

    StoryPageTitle(
        kicker = "年度音乐档案 · 代表作品",
        title = headline,
        subtitle = "基于曲库提交记录统计共建次数（非听歌播放量或最爱榜单）· 点击条目可查看详情并在网易云打开",
        theme = theme,
    )

    // 1. 年度代表专辑（仅统计直接专辑与补充专辑共建）
    if (showWorks && works.topAlbums.isNotEmpty()) {
        Spacer(modifier = Modifier.height(14.dp))
        StoryCard(theme = theme, highlighted = true, modifier = Modifier.animateContentSize()) {
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = "年度代表共建专辑",
                    style = MaterialTheme.typography.titleSmall,
                    color = theme.onBackground,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    text = "直接专辑与补充专辑共建",
                    style = MaterialTheme.typography.labelSmall,
                    color = theme.onMuted,
                )
            }
            Spacer(modifier = Modifier.height(10.dp))
            val heroAlbum = works.topAlbums.first()
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .staggerReveal(enterProgress, index = 0)
                    .clip(RoundedCornerShape(16.dp))
                    .background(theme.primary.copy(alpha = if (theme.isDark) 0.14f else 0.09f))
                    .clickable { onDrillDown(AnnualDrillDownQuery.ByWork(heroAlbum)) }
                    .padding(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                AnnualArtworkThumb(
                    url = heroAlbum.coverUrl,
                    size = 84.dp,
                    corner = 16.dp,
                    isAlbum = true,
                    enterProgress = enterProgress,
                    motionEnabled = motionEnabled,
                    theme = theme,
                    contentDescription = "${heroAlbum.name} 专辑封面",
                )
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    StoryPill(text = "专辑 #1 · 共建 ${heroAlbum.count} 次", theme = theme, accent = true)
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = heroAlbum.name,
                        style = MaterialTheme.typography.titleSmall,
                        color = theme.onBackground,
                        fontWeight = FontWeight.Bold,
                        lineHeight = 21.sp,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (heroAlbum.artistName.isNotEmpty()) {
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = heroAlbum.artistName,
                            style = MaterialTheme.typography.labelSmall,
                            color = theme.onMuted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Spacer(modifier = Modifier.height(3.dp))
                    Text(
                        text = heroAlbum.typesCovered.joinToString(" / ") { AnnualReportAggregator.typeDisplayName(it) },
                        style = MaterialTheme.typography.labelSmall,
                        color = theme.primary.copy(alpha = 0.88f),
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            works.topAlbums.drop(1).take(3).forEachIndexed { idx, album ->
                Spacer(modifier = Modifier.height(8.dp))
                AnnualWorkVisualRow(
                    work = album,
                    isAlbum = true,
                    index = (idx + 1).coerceAtMost(4),
                    enterProgress = enterProgress,
                    motionEnabled = motionEnabled,
                    theme = theme,
                    onClick = { onDrillDown(AnnualDrillDownQuery.ByWork(album)) },
                )
            }
        }
    }

    // 2. 年度代表歌曲
    if (showWorks && works.topSongs.isNotEmpty()) {
        Spacer(modifier = Modifier.height(12.dp))
        StoryCard(theme = theme, modifier = Modifier.animateContentSize()) {
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = "年度代表共建歌曲",
                    style = MaterialTheme.typography.titleSmall,
                    color = theme.onBackground,
                    fontWeight = FontWeight.Bold,
                )
                if (works.repeatedWorkCount > 0) {
                    Text(
                        text = "${works.repeatedWorkCount} 项作品获多次修缮",
                        style = MaterialTheme.typography.labelSmall,
                        color = theme.primary,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }
            Spacer(modifier = Modifier.height(10.dp))
            works.topSongs.take(5).forEachIndexed { idx, song ->
                if (idx > 0) Spacer(modifier = Modifier.height(8.dp))
                AnnualWorkVisualRow(
                    work = song,
                    isAlbum = false,
                    index = (idx + 1).coerceAtMost(5),
                    enterProgress = enterProgress,
                    motionEnabled = motionEnabled,
                    theme = theme,
                    onClick = { onDrillDown(AnnualDrillDownQuery.ByWork(song)) },
                )
            }
        }
    } else if (showWorks && works.topAlbums.isEmpty() && works.topWorks.isNotEmpty()) {
        // 兼容旧缓存快照（尚无分离专辑/歌曲字段）
        Spacer(modifier = Modifier.height(12.dp))
        StoryCard(theme = theme, modifier = Modifier.animateContentSize()) {
            Text(
                text = "年度代表性共建作品",
                style = MaterialTheme.typography.titleSmall,
                color = theme.onBackground,
                fontWeight = FontWeight.Bold,
            )
            Spacer(modifier = Modifier.height(10.dp))
            works.topWorks.take(5).forEachIndexed { idx, wk ->
                if (idx > 0) Spacer(modifier = Modifier.height(8.dp))
                AnnualWorkVisualRow(
                    work = wk,
                    isAlbum = wk.primaryType == NetEaseWikiClient.TYPE_ALBUM ||
                        wk.primaryType == NetEaseWikiClient.TYPE_ALBUM_SUPPLEMENT,
                    index = (idx + 1).coerceAtMost(5),
                    enterProgress = enterProgress,
                    motionEnabled = motionEnabled,
                    theme = theme,
                    onClick = { onDrillDown(AnnualDrillDownQuery.ByWork(wk)) },
                )
            }
        }
    }

    // 3. 年度代表音乐人（严格按 artistId 匹配真实头像，无稳定 ID 时优雅降级字母徽章）
    if (showArtists && works.topArtists.isNotEmpty()) {
        Spacer(modifier = Modifier.height(12.dp))
        StoryCard(theme = theme, modifier = Modifier.animateContentSize()) {
            Text(
                text = "年度共建最多的音乐人",
                style = MaterialTheme.typography.titleSmall,
                color = theme.onBackground,
                fontWeight = FontWeight.Bold,
            )
            Spacer(modifier = Modifier.height(10.dp))
            works.topArtists.take(5).forEachIndexed { idx, artist ->
                if (idx > 0) Spacer(modifier = Modifier.height(8.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .staggerReveal(enterProgress, index = idx.coerceAtMost(4))
                        .clip(RoundedCornerShape(14.dp))
                        .background(theme.onBackground.copy(alpha = if (idx == 0) 0.08f else 0.04f))
                        .clickable { onDrillDown(AnnualDrillDownQuery.ByArtist(artist.name)) }
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    AnnualArtistAvatar(
                        name = artist.name,
                        avatarUrl = artist.avatarUrl,
                        rank = idx + 1,
                        theme = theme,
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = artist.name,
                            style = MaterialTheme.typography.bodyMedium,
                            color = theme.onBackground,
                            fontWeight = FontWeight.Bold,
                            lineHeight = 20.sp,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = "#${idx + 1} · 已通过 ${artist.approvedCount} 条",
                            style = MaterialTheme.typography.labelSmall,
                            color = theme.onMuted,
                        )
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    StoryPill(text = "共建 ${artist.count} 次", theme = theme, accent = idx == 0)
                }
            }
        }
    }

    // 4. 年度共建作品墙（4 列圆角封面拼贴，默认最多 12 项，可展开至 16 项）
    if (showWorksWall && works.worksWall.size >= 2) {
        Spacer(modifier = Modifier.height(12.dp))
        val displayedWall = if (expandWorksWall) works.worksWall.take(16) else works.worksWall.take(12)
        val rows = remember(displayedWall) { displayedWall.chunked(4) }
        StoryCard(theme = theme, modifier = Modifier.animateContentSize()) {
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = "年度共建作品墙",
                    style = MaterialTheme.typography.titleSmall,
                    color = theme.onBackground,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    text = "共 ${works.worksWall.size} 项真实封面/档案 · 点击查看明细",
                    style = MaterialTheme.typography.labelSmall,
                    color = theme.onMuted,
                )
            }
            Spacer(modifier = Modifier.height(10.dp))
            rows.forEachIndexed { rowIdx, rowItems ->
                if (rowIdx > 0) Spacer(modifier = Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    rowItems.forEachIndexed { colIdx, item ->
                        val tileScale = if (motionEnabled) {
                            val delayBias = ((rowIdx * 4 + colIdx).coerceAtMost(11)) * 0.035f
                            val localT = ((enterProgress - delayBias) / (1f - delayBias)).coerceIn(0f, 1f)
                            0.92f + 0.08f * localT
                        } else {
                            1f
                        }
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .aspectRatio(1f)
                                .graphicsLayer {
                                    scaleX = tileScale
                                    scaleY = tileScale
                                    alpha = if (motionEnabled) (0.35f + 0.65f * enterProgress).coerceIn(0f, 1f) else 1f
                                }
                                .clip(RoundedCornerShape(14.dp))
                                .background(theme.surfaceElevated)
                                .border(0.8.dp, theme.border.copy(alpha = 0.6f), RoundedCornerShape(14.dp))
                                .clickable { onDrillDown(AnnualDrillDownQuery.ByWork(item)) },
                            contentAlignment = Alignment.BottomStart,
                        ) {
                            if (item.coverUrl.isNotBlank() && CoverLoader.canLoad(item.coverUrl)) {
                                CouiCoverThumb(
                                    url = item.coverUrl,
                                    size = 96.dp,
                                    corner = 14.dp,
                                    contentDescription = "${item.name} 封面",
                                    modifier = Modifier.fillMaxSize(),
                                )
                            } else {
                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .background(theme.primary.copy(alpha = if (theme.isDark) 0.16f else 0.10f)),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(
                                        imageVector = domainIcon(item.primaryType),
                                        contentDescription = null,
                                        tint = theme.primary.copy(alpha = 0.78f),
                                        modifier = Modifier.size(22.dp),
                                    )
                                }
                            }
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(
                                        Brush.verticalGradient(
                                            colors = listOf(Color.Transparent, Color.Black.copy(alpha = 0.68f)),
                                        ),
                                    )
                                    .padding(horizontal = 6.dp, vertical = 4.dp),
                            ) {
                                Text(
                                    text = item.name,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = Color.White,
                                    fontSize = 10.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                    repeat(4 - rowItems.size) {
                        Spacer(modifier = Modifier.weight(1f))
                    }
                }
            }
            if (works.worksWall.size > 12) {
                Spacer(modifier = Modifier.height(10.dp))
                Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                    Text(
                        text = if (expandWorksWall) "收起作品墙" else "展开全部 ${works.worksWall.size} 项 ›",
                        style = MaterialTheme.typography.labelMedium,
                        color = theme.primary,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .clickable { expandWorksWall = !expandWorksWall }
                            .padding(horizontal = 12.dp, vertical = 4.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun AnnualWorkVisualRow(
    work: AnnualWorkStat,
    isAlbum: Boolean,
    index: Int,
    enterProgress: Float,
    motionEnabled: Boolean,
    theme: StoryVisualTheme,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .staggerReveal(enterProgress, index = index)
            .clip(RoundedCornerShape(14.dp))
            .background(theme.onBackground.copy(alpha = 0.04f))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AnnualArtworkThumb(
            url = work.coverUrl,
            size = 54.dp,
            corner = 12.dp,
            isAlbum = isAlbum,
            enterProgress = enterProgress,
            motionEnabled = motionEnabled,
            theme = theme,
            contentDescription = "${work.name} 封面",
        )
        Spacer(modifier = Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = work.name,
                style = MaterialTheme.typography.bodyMedium,
                color = theme.onBackground,
                fontWeight = FontWeight.SemiBold,
                lineHeight = 20.sp,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (work.artistName.isNotEmpty()) {
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = work.artistName,
                    style = MaterialTheme.typography.labelSmall,
                    color = theme.onMuted,
                    lineHeight = 16.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(modifier = Modifier.height(2.dp))
            val types = work.typesCovered.joinToString(" / ") { AnnualReportAggregator.typeDisplayName(it) }
            Text(
                text = types,
                style = MaterialTheme.typography.labelSmall,
                color = theme.primary.copy(alpha = 0.85f),
                fontWeight = FontWeight.Medium,
                lineHeight = 16.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(modifier = Modifier.width(8.dp))
        StoryPill(text = "共建 ${work.count} 次", theme = theme, accent = work.count >= 2)
    }
}

@Composable
private fun AnnualArtworkThumb(
    url: String,
    size: androidx.compose.ui.unit.Dp,
    corner: androidx.compose.ui.unit.Dp,
    isAlbum: Boolean,
    enterProgress: Float,
    motionEnabled: Boolean,
    theme: StoryVisualTheme,
    contentDescription: String,
) {
    val scale = if (motionEnabled) (0.94f + 0.06f * enterProgress).coerceIn(0.94f, 1f) else 1f
    val shape = RoundedCornerShape(corner)
    Box(
        modifier = Modifier
            .size(size)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(shape)
            .background(theme.primary.copy(alpha = if (theme.isDark) 0.14f else 0.09f))
            .border(0.8.dp, theme.border.copy(alpha = 0.6f), shape),
        contentAlignment = Alignment.Center,
    ) {
        if (url.isNotBlank() && CoverLoader.canLoad(url)) {
            CouiCoverThumb(
                url = url,
                size = size,
                corner = corner,
                contentDescription = contentDescription,
            )
        } else {
            Icon(
                imageVector = if (isAlbum) COUIIcons.Album else COUIIcons.Music,
                contentDescription = contentDescription,
                tint = theme.primary.copy(alpha = 0.82f),
                modifier = Modifier.size(size * 0.42f),
            )
        }
    }
}

@Composable
private fun AnnualArtistAvatar(
    name: String,
    avatarUrl: String,
    rank: Int,
    theme: StoryVisualTheme,
) {
    val size = 44.dp
    Box(
        modifier = Modifier
            .size(size)
            .clip(CircleShape)
            .background(theme.primary.copy(alpha = if (rank == 1) 0.22f else 0.12f))
            .border(1.dp, theme.primary.copy(alpha = if (rank == 1) 0.55f else 0.25f), CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        if (avatarUrl.isNotBlank() && CoverLoader.canLoad(avatarUrl)) {
            CouiCoverThumb(
                url = avatarUrl,
                size = size,
                corner = 22.dp,
                contentDescription = "$name 头像",
            )
        } else {
            val initial = name.trim().firstOrNull()?.uppercaseChar()?.toString() ?: "♪"
            Text(
                text = initial,
                style = MaterialTheme.typography.titleSmall,
                color = theme.primary,
                fontWeight = FontWeight.Black,
            )
        }
    }
}

/** Page 6：年度审核成果（半圆仪表盘 + 严格闭合 4+1 状态矩阵含 unknownStatusCount + 统一 1 位小数通过率）。 */
@Composable
private fun StoryAuditGaugePage(
    snapshot: AnnualReportSnapshot,
    active: Boolean,
    motionEnabled: Boolean,
    theme: StoryVisualTheme,
    palette: AnnualShareCardPalette,
    onDrillDown: (AnnualDrillDownQuery) -> Unit,
) {
    val audit = snapshot.audit
    val gaugeProgress = rememberSettledProgress(active = active, motionEnabled = motionEnabled, durationMs = 700)
    val approvedVal = rememberSettledInt(audit.approvedCount, active, motionEnabled)
    val partialVal = rememberSettledInt(audit.partialCount, active, motionEnabled)
    val rejectedVal = rememberSettledInt(audit.rejectedCount, active, motionEnabled)
    val pendingVal = rememberSettledInt(audit.pendingCount, active, motionEnabled)
    val unknownVal = rememberSettledInt(audit.unknownStatusCount, active, motionEnabled)
    val yunbeiVal = rememberSettledInt(audit.totalYunbei, active, motionEnabled)

    val effectiveText = AnnualReportAggregator.formatRatePercent(audit.effectiveApprovalRate)
    val strictText = AnnualReportAggregator.formatRatePercent(audit.strictApprovalRate)

    val headline = when {
        audit.effectiveApprovalRate != null -> "已审核采纳率达到 $effectiveText"
        audit.pendingCount > 0 -> "${audit.pendingCount} 条共建正在等待审核结果"
        else -> "年度审核成果"
    }

    var auditMethodologyExpanded by remember { mutableStateOf(false) }

    StoryPageTitle(
        kicker = "年度审核成果",
        title = headline,
        subtitle = "点击任意状态格可查看对应明细 · 待审核与未映射状态不计入分母",
        theme = theme,
    )

    Spacer(modifier = Modifier.height(12.dp))

    // 中号动画环形图（Donut）+ 100% 堆叠状态条（覆盖全部 totalSubmitted 含未映射状态）
    StoryCard(theme = theme) {
        val totalSub = audit.totalSubmitted.coerceAtLeast(1).toFloat()
        val ringBg = theme.onMuted.copy(alpha = if (theme.isDark) 0.16f else 0.12f)
        val approvedColor = theme.success
        val partialColor = theme.warning
        val rejectedColor = theme.danger
        val pendingColor = theme.onMuted.copy(alpha = 0.50f)
        val unknownColor = theme.tertiary

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .semantics {
                    contentDescription =
                        "年度审核成果：综合采纳率 $effectiveText，完全通过率 $strictText，通过 ${audit.approvedCount} 条，部分通过 ${audit.partialCount} 条，未采纳 ${audit.rejectedCount} 条，待审核 ${audit.pendingCount} 条" +
                            if (audit.unknownStatusCount > 0) "，未映射状态 ${audit.unknownStatusCount} 条" else ""
                },
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // 中号 Donut Ring（128dp，既恢复视觉表现力又不挤压手机端下方矩阵）
            Box(
                modifier = Modifier.size(128.dp),
                contentAlignment = Alignment.Center,
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val strokeW = 14.dp.toPx()
                    val inset = strokeW / 2f
                    val arcSize = androidx.compose.ui.geometry.Size(size.width - strokeW, size.height - strokeW)
                    val topLeft = androidx.compose.ui.geometry.Offset(inset, inset)
                    val stroke = androidx.compose.ui.graphics.drawscope.Stroke(
                        width = strokeW,
                        cap = androidx.compose.ui.graphics.StrokeCap.Butt,
                    )
                    drawArc(
                        color = ringBg,
                        startAngle = 0f,
                        sweepAngle = 360f,
                        useCenter = false,
                        topLeft = topLeft,
                        size = arcSize,
                        style = stroke,
                    )
                    val segments = listOf(
                        audit.approvedCount to approvedColor,
                        audit.partialCount to partialColor,
                        audit.rejectedCount to rejectedColor,
                        audit.pendingCount to pendingColor,
                        audit.unknownStatusCount to unknownColor,
                    )
                    var start = -90f
                    val maxSweep = 360f * gaugeProgress
                    var swept = 0f
                    for ((count, segColor) in segments) {
                        if (count <= 0) continue
                        val fullSeg = (count / totalSub) * 360f
                        val drawSweep = (fullSeg).coerceAtMost((maxSweep - swept).coerceAtLeast(0f))
                        if (drawSweep > 0.25f) {
                            drawArc(
                                color = segColor,
                                startAngle = start,
                                sweepAngle = drawSweep,
                                useCenter = false,
                                topLeft = topLeft,
                                size = arcSize,
                                style = stroke,
                            )
                            start += drawSweep
                            swept += drawSweep
                        }
                    }
                }
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = effectiveText,
                        style = MaterialTheme.typography.titleLarge,
                        color = theme.primary,
                        fontWeight = FontWeight.Black,
                    )
                    Text(
                        text = "综合采纳率",
                        style = MaterialTheme.typography.labelSmall,
                        color = theme.onMuted,
                        fontSize = 10.sp,
                    )
                }
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Column {
                    Text(
                        text = "完全通过率",
                        style = MaterialTheme.typography.labelSmall,
                        color = theme.onMuted,
                    )
                    Text(
                        text = strictText,
                        style = MaterialTheme.typography.headlineSmall,
                        color = theme.onBackground,
                        fontWeight = FontWeight.Bold,
                    )
                }
                Column {
                    Text(
                        text = "已出结果 / 全量提交",
                        style = MaterialTheme.typography.labelSmall,
                        color = theme.onMuted,
                    )
                    Text(
                        text = "${audit.auditedCount} / ${audit.totalSubmitted} 条",
                        style = MaterialTheme.typography.titleMedium,
                        color = theme.onBackground,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
                Text(
                    text = "(通过 + 部分) ÷ 已出结果",
                    style = MaterialTheme.typography.labelSmall,
                    color = theme.onMuted,
                    fontSize = 11.sp,
                )
            }
        }

        Spacer(modifier = Modifier.height(14.dp))

        // 100% 堆叠状态分布条（严格覆盖 5 桶总和 = totalSubmitted）
        val approvedFrac = (audit.approvedCount / totalSub) * gaugeProgress
        val partialFrac = (audit.partialCount / totalSub) * gaugeProgress
        val rejectedFrac = (audit.rejectedCount / totalSub) * gaugeProgress
        val pendingFrac = (audit.pendingCount / totalSub) * gaugeProgress
        val unknownFrac = (audit.unknownStatusCount / totalSub) * gaugeProgress
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(12.dp)
                .clip(RoundedCornerShape(999.dp))
                .background(ringBg),
        ) {
            Row(modifier = Modifier.fillMaxSize()) {
                if (approvedFrac > 0.001f) {
                    Box(modifier = Modifier.weight(approvedFrac).fillMaxHeight().background(approvedColor))
                }
                if (partialFrac > 0.001f) {
                    Box(modifier = Modifier.weight(partialFrac).fillMaxHeight().background(partialColor))
                }
                if (rejectedFrac > 0.001f) {
                    Box(modifier = Modifier.weight(rejectedFrac).fillMaxHeight().background(rejectedColor))
                }
                if (pendingFrac > 0.001f) {
                    Box(modifier = Modifier.weight(pendingFrac).fillMaxHeight().background(pendingColor))
                }
                if (unknownFrac > 0.001f) {
                    Box(modifier = Modifier.weight(unknownFrac).fillMaxHeight().background(unknownColor))
                }
                val rem = (1f - approvedFrac - partialFrac - rejectedFrac - pendingFrac - unknownFrac).coerceAtLeast(0f)
                if (rem > 0.002f) {
                    Spacer(modifier = Modifier.weight(rem))
                }
            }
        }
    }

    Spacer(modifier = Modifier.height(10.dp))

    // 完整状态格（保证 4+1 状态总和严格等于 totalSubmitted；大字号自动切单列不截断）
    val largeFontAudit = LocalDensity.current.fontScale >= 1.5f
    StoryCard(theme = theme) {
        if (largeFontAudit) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                AuditStatusTile(
                    label = "审核通过",
                    displayCount = approvedVal,
                    finalCount = audit.approvedCount,
                    dotColor = theme.success,
                    theme = theme,
                    modifier = Modifier.fillMaxWidth().clickable { onDrillDown(AnnualDrillDownQuery.ByStatus(StatusBucket.APPROVED)) },
                )
                AuditStatusTile(
                    label = "部分通过",
                    displayCount = partialVal,
                    finalCount = audit.partialCount,
                    dotColor = theme.warning,
                    theme = theme,
                    modifier = Modifier.fillMaxWidth().clickable { onDrillDown(AnnualDrillDownQuery.ByStatus(StatusBucket.PARTIAL)) },
                )
                AuditStatusTile(
                    label = "未采纳",
                    displayCount = rejectedVal,
                    finalCount = audit.rejectedCount,
                    dotColor = theme.danger,
                    theme = theme,
                    modifier = Modifier.fillMaxWidth().clickable { onDrillDown(AnnualDrillDownQuery.ByStatus(StatusBucket.REJECTED)) },
                )
                AuditStatusTile(
                    label = "待审核/审核中",
                    displayCount = pendingVal,
                    finalCount = audit.pendingCount,
                    dotColor = theme.onMuted,
                    theme = theme,
                    modifier = Modifier.fillMaxWidth().clickable { onDrillDown(AnnualDrillDownQuery.ByStatus(StatusBucket.PENDING)) },
                )
            }
        } else {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                AuditStatusTile(
                    label = "审核通过",
                    displayCount = approvedVal,
                    finalCount = audit.approvedCount,
                    dotColor = theme.success,
                    theme = theme,
                    modifier = Modifier.weight(1f).clickable { onDrillDown(AnnualDrillDownQuery.ByStatus(StatusBucket.APPROVED)) },
                )
                AuditStatusTile(
                    label = "部分通过",
                    displayCount = partialVal,
                    finalCount = audit.partialCount,
                    dotColor = theme.warning,
                    theme = theme,
                    modifier = Modifier.weight(1f).clickable { onDrillDown(AnnualDrillDownQuery.ByStatus(StatusBucket.PARTIAL)) },
                )
            }
            Spacer(modifier = Modifier.height(8.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                AuditStatusTile(
                    label = "未采纳",
                    displayCount = rejectedVal,
                    finalCount = audit.rejectedCount,
                    dotColor = theme.danger,
                    theme = theme,
                    modifier = Modifier.weight(1f).clickable { onDrillDown(AnnualDrillDownQuery.ByStatus(StatusBucket.REJECTED)) },
                )
                AuditStatusTile(
                    label = "待审核/审核中",
                    displayCount = pendingVal,
                    finalCount = audit.pendingCount,
                    dotColor = theme.onMuted,
                    theme = theme,
                    modifier = Modifier.weight(1f).clickable { onDrillDown(AnnualDrillDownQuery.ByStatus(StatusBucket.PENDING)) },
                )
            }
        }
        if (audit.unknownStatusCount > 0) {
            Spacer(modifier = Modifier.height(8.dp))
            // 面向用户清晰标明「未映射状态」（不暗示已知审核结果，不暴露原始内部状态码）
            AuditStatusTile(
                label = "未映射状态（不计入分母）",
                displayCount = unknownVal,
                finalCount = audit.unknownStatusCount,
                dotColor = theme.tertiary,
                theme = theme,
                modifier = Modifier.fillMaxWidth().clickable {
                    onDrillDown(AnnualDrillDownQuery.ByStatus(StatusBucket.UNKNOWN))
                },
            )
        }
    }

    Spacer(modifier = Modifier.height(10.dp))

    if (audit.totalYunbei > 0) {
        // 年度贡献自带云贝奖励亮点卡（与积分流水严格独立）
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(18.dp))
                .background(
                    Brush.horizontalGradient(
                        colors = listOf(
                            theme.warning.copy(alpha = if (theme.isDark) 0.22f else 0.14f),
                            theme.primary.copy(alpha = if (theme.isDark) 0.16f else 0.10f),
                        ),
                    ),
                )
                .border(1.dp, theme.warning.copy(alpha = 0.36f), RoundedCornerShape(18.dp))
                .padding(horizontal = 16.dp, vertical = 14.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "年度贡献记录自带云贝奖励",
                        style = MaterialTheme.typography.labelMedium,
                        color = theme.onBackground,
                        fontWeight = FontWeight.Bold,
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = "与积分流水独立统计，不混入收支净额",
                        style = MaterialTheme.typography.labelSmall,
                        color = theme.onMuted,
                    )
                }
                Text(
                    text = "+%,d".format(yunbeiVal),
                    style = MaterialTheme.typography.headlineSmall,
                    color = theme.warning,
                    fontWeight = FontWeight.Black,
                )
            }
        }
        Spacer(modifier = Modifier.height(8.dp))
    }

    // 精简口径展开入口（避免长段免责说明挤占主屏幕）
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable { auditMethodologyExpanded = !auditMethodologyExpanded }
            .padding(vertical = 6.dp, horizontal = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = "年度提交共 ${audit.totalSubmitted} 条 · 已出结果 ${audit.auditedCount} 条",
            style = MaterialTheme.typography.labelSmall,
            color = theme.onMuted,
        )
        Text(
            text = if (auditMethodologyExpanded) "收起口径 ▲" else "统计口径 ›",
            style = MaterialTheme.typography.labelSmall,
            color = theme.primary,
            fontWeight = FontWeight.SemiBold,
        )
    }
    AnimatedVisibility(visible = auditMethodologyExpanded) {
        val unknownNote = if (audit.unknownStatusCount > 0) "、${audit.unknownStatusCount} 条未映射状态" else ""
        Text(
            text = "完全通过率 = 审核通过 ÷ 已出结果；综合采纳率 = (审核通过 + 部分通过) ÷ 已出结果。待审核/审核中（${audit.pendingCount} 条$unknownNote）不计入分母；因接口不返回独立审核时间戳，成果归属至提交年份 ${snapshot.year}。",
            style = MaterialTheme.typography.labelSmall,
            color = theme.onMuted,
            lineHeight = 18.sp,
            modifier = Modifier.padding(horizontal = 4.dp, vertical = 4.dp),
        )
    }
}

/**
 * Page 7：个人里程碑纵向星轨路线图。
 * 左侧连接线按 `routeProgress (0→1)` 自上而下逐步绘制，各节点依次轻滑入场；
 * 依赖 [rememberSettledProgress] 的 `finally { snapTo(1f) }` 保障，无论切页还是中断，全部节点终态必然 `alpha = 1f` 清晰呈现。
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun StoryMilestonesRoutePage(
    snapshot: AnnualReportSnapshot,
    active: Boolean,
    motionEnabled: Boolean,
    theme: StoryVisualTheme,
    onDrillDown: (AnnualDrillDownQuery) -> Unit,
) {
    val zone = remember(snapshot.zoneId) {
        runCatching { ZoneId.of(snapshot.zoneId) }.getOrDefault(ZoneId.systemDefault())
    }
    val routeProgress = rememberSettledProgress(active = active, motionEnabled = motionEnabled, durationMs = 760)
    val count = snapshot.milestones.size.coerceAtLeast(1)

    StoryPageTitle(
        kicker = "个人里程碑路线",
        title = "值得纪念的 ${snapshot.milestones.size} 个星标节点",
        subtitle = "沿年度足迹串联每一枚真实成就 · 点击带日期节点可在弹窗直达网易云音乐",
        theme = theme,
    )

    Spacer(modifier = Modifier.height(12.dp))

    BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
        val compact = maxWidth < 360.dp
        StoryCard(theme = theme) {
            snapshot.milestones.forEachIndexed { idx, ms ->
                val isLast = idx == snapshot.milestones.lastIndex
                val clickableQuery: AnnualDrillDownQuery? = when {
                    ms.dateMillis != null -> {
                        val zdt = Instant.ofEpochMilli(ms.dateMillis).atZone(zone)
                        AnnualDrillDownQuery.ByDayOfYear(
                            zdt.dayOfYear,
                            zdt.format(DateTimeFormatter.ofPattern("M 月 d 日", Locale.CHINA)),
                        )
                    }

                    ms.kind == AnnualMilestoneKind.HIGH_APPROVAL -> AnnualDrillDownQuery.ByStatus(StatusBucket.APPROVED)
                    ms.kind == AnnualMilestoneKind.POINTS_EARNER -> AnnualDrillDownQuery.ByPointCategory(null)
                    else -> null
                }

                // 节点逐个点亮进度，终态 routeProgress == 1f 时所有节点严格 == 1f
                val nodeStart = (idx.toFloat() / count) * 0.65f
                val nodeReveal = ((routeProgress - nodeStart) / 0.35f).coerceIn(0f, 1f)
                val lineReveal = ((routeProgress - (nodeStart + 0.08f)) / 0.32f).coerceIn(0f, 1f)

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .graphicsLayer {
                            alpha = nodeReveal
                            translationX = (1f - nodeReveal) * 14.dp.toPx()
                        }
                        .clip(RoundedCornerShape(14.dp))
                        .then(
                            if (clickableQuery != null) {
                                Modifier.clickable { onDrillDown(clickableQuery) }
                            } else {
                                Modifier
                            },
                        )
                        .padding(vertical = if (compact) 5.dp else 7.dp, horizontal = 4.dp),
                    verticalAlignment = Alignment.Top,
                ) {
                    // 左侧连续星轨路线与节点徽标（线段随 routeProgress 逐步绘制）
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.width(34.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(30.dp)
                                .clip(CircleShape)
                                .background(theme.primary.copy(alpha = if (theme.isDark) 0.26f else 0.16f))
                                .border(1.5.dp, theme.primary, CircleShape),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = milestoneIcon(ms.kind),
                                contentDescription = null,
                                tint = theme.primary,
                                modifier = Modifier.size(15.dp),
                            )
                        }
                        if (!isLast) {
                            val lineHeight = if (compact) 26.dp else 30.dp
                            Canvas(
                                modifier = Modifier
                                    .width(4.dp)
                                    .height(lineHeight),
                            ) {
                                val drawnH = size.height * lineReveal
                                if (drawnH > 0.5f) {
                                    drawLine(
                                        brush = Brush.verticalGradient(
                                            listOf(
                                                theme.primary.copy(alpha = 0.62f),
                                                theme.primary.copy(alpha = 0.20f),
                                            ),
                                        ),
                                        start = Offset(size.width * 0.5f, 0f),
                                        end = Offset(size.width * 0.5f, drawnH),
                                        strokeWidth = 2.dp.toPx(),
                                        cap = StrokeCap.Round,
                                    )
                                }
                            }
                        }
                    }

                    Spacer(modifier = Modifier.width(10.dp))

                    // 右侧节点文字与指标胶囊（大字号/窄屏下自动折行，绝不静默截断）
                    Column(modifier = Modifier.weight(1f)) {
                        FlowRow(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Text(
                                text = ms.title,
                                style = MaterialTheme.typography.titleSmall,
                                color = theme.onBackground,
                                fontWeight = FontWeight.Bold,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                            StoryPill(text = ms.metricText, theme = theme, accent = true)
                        }
                        Spacer(modifier = Modifier.height(3.dp))
                        Text(
                            text = ms.subtitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = theme.onMuted,
                            lineHeight = 18.sp,
                        )
                    }
                }
            }
        }
    }
}

/** Page 8：年度积分流动（三数共享同一进度严格守恒 + 两段接力 Sankey + 峰值积分月 + 分类钻取）。 */
@Composable
private fun StoryPointsSankeyPage(
    snapshot: AnnualReportSnapshot,
    active: Boolean,
    motionEnabled: Boolean,
    theme: StoryVisualTheme,
    palette: AnnualShareCardPalette,
    onDrillDown: (AnnualDrillDownQuery) -> Unit,
) {
    val pts = snapshot.points
    val progress = rememberSettledProgress(active = active, motionEnabled = motionEnabled, durationMs = 760)
    val largeFont = LocalDensity.current.fontScale >= 1.5f
    // 三项数值由同一进度 t 派生，保证动画每一帧 earned - spent == net 严格数学守恒
    val earnedDisp = (pts.earnedPoints * progress).roundToInt()
    val spentDisp = (pts.spentPoints * progress).roundToInt()
    val netDisp = earnedDisp - spentDisp

    StoryPageTitle(
        kicker = "年度积分流动与权益",
        title = "每一份积分的来路与去向",
        subtitle = "严格依据 ${snapshot.year} 年带时间戳的 ${pts.recordCount} 条真实流水统计（不含当前账户余额）",
        theme = theme,
    )

    Spacer(modifier = Modifier.height(12.dp))

    StoryCard(theme = theme, highlighted = true) {
        if (largeFont) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                MetricMiniTile(
                    label = "年度获得",
                    value = "+$earnedDisp",
                    semanticValue = "年度获得加 ${pts.earnedPoints} 积分",
                    theme = theme,
                    modifier = Modifier.fillMaxWidth(),
                )
                MetricMiniTile(
                    label = "年度消耗",
                    value = "-$spentDisp",
                    semanticValue = "年度消耗减 ${pts.spentPoints} 积分",
                    theme = theme,
                    modifier = Modifier.fillMaxWidth(),
                )
                MetricMiniTile(
                    label = "年度净增",
                    value = if (netDisp >= 0) "+$netDisp" else "$netDisp",
                    semanticValue = "年度净增 ${pts.netPoints} 积分",
                    theme = theme,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        } else {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                MetricMiniTile(
                    label = "年度获得",
                    value = "+$earnedDisp",
                    semanticValue = "年度获得加 ${pts.earnedPoints} 积分",
                    theme = theme,
                    modifier = Modifier.weight(1f),
                )
                MetricMiniTile(
                    label = "年度消耗",
                    value = "-$spentDisp",
                    semanticValue = "年度消耗减 ${pts.spentPoints} 积分",
                    theme = theme,
                    modifier = Modifier.weight(1f),
                )
                MetricMiniTile(
                    label = "年度净增",
                    value = if (netDisp >= 0) "+$netDisp" else "$netDisp",
                    semanticValue = "年度净增 ${pts.netPoints} 积分",
                    theme = theme,
                    modifier = Modifier.weight(1f),
                )
            }
        }
        if (pts.peakMonth > 0 && pts.peakMonthEarned > 0) {
            Spacer(modifier = Modifier.height(10.dp))
            StoryPill(
                text = "积分收获峰值：${pts.peakMonth} 月（+${pts.peakMonthEarned} 积分）",
                theme = theme,
                accent = true,
            )
        }
    }

    val hasMonthlyPoints = pts.monthlyEarned.size == 12 || pts.monthlySpent.size == 12
    if (hasMonthlyPoints) {
        Spacer(modifier = Modifier.height(12.dp))
        StoryCard(theme = theme) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "12 个月积分收支变化",
                    style = MaterialTheme.typography.titleSmall,
                    color = theme.onBackground,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    text = if (pts.spentPoints > 0) "上：获得 · 下：消耗" else "按月真实获得",
                    style = MaterialTheme.typography.labelSmall,
                    color = theme.onMuted,
                )
            }
            Spacer(modifier = Modifier.height(8.dp))
            val earnedScale = remember(pts.monthlyEarned) {
                AnnualArtSpecBuilder.buildNiceScale(pts.monthlyEarned.maxOrNull() ?: 0)
            }
            val maxMonthSpent = remember(pts.monthlySpent) { pts.monthlySpent.maxOrNull() ?: 0 }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(142.dp)
                    .semantics {
                        val spentPart = if (maxMonthSpent > 0) "，单月最高消耗 $maxMonthSpent 积分" else ""
                        val peakPart = if (pts.peakMonth > 0) "，${pts.peakMonth} 月获得最多，共 ${pts.peakMonthEarned} 积分" else ""
                        contentDescription = "12 个月积分收支变化图：月度获得参考上限 ${earnedScale.ceiling} 积分${spentPart}${peakPart}"
                    }
                    .drawWithCache {
                        val rect = RectF(0f, 0f, size.width, size.height)
                        onDrawBehind {
                            drawIntoCanvas { c ->
                                AnnualCanvasRenderer.drawPointsMonthlyBars(
                                    canvas = c.nativeCanvas,
                                    bounds = rect,
                                    snapshot = snapshot,
                                    palette = palette,
                                    progress = progress,
                                )
                            }
                        }
                    },
            )
        }
    }

    // 横向 Sankey 丝带流向图（仅在存在可可靠识别分类时展示，缺乏分类时不强行拆分）
    if (pts.breakdown.hasReliableBreakdown) {
        Spacer(modifier = Modifier.height(12.dp))
        StoryCard(theme = theme) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "积分流向结构（Sankey）",
                    style = MaterialTheme.typography.titleSmall,
                    color = theme.onBackground,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    text = "左：来源 → 右：去向与留存",
                    style = MaterialTheme.typography.labelSmall,
                    color = theme.onMuted,
                )
            }
            Spacer(modifier = Modifier.height(10.dp))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(198.dp)
                    .semantics {
                        contentDescription =
                            "积分流动结构图：总来源 ${pts.earnedPoints} 积分，总消耗 ${pts.spentPoints} 积分，年度净留存 ${pts.netPoints} 积分"
                    }
                    .drawWithCache {
                        val rect = RectF(0f, 0f, size.width, size.height)
                        onDrawBehind {
                            drawIntoCanvas { c ->
                                AnnualCanvasRenderer.drawPointsSankey(
                                    canvas = c.nativeCanvas,
                                    bounds = rect,
                                    snapshot = snapshot,
                                    palette = palette,
                                    progress = progress,
                                )
                            }
                        }
                    },
            )
        }
    }

    Spacer(modifier = Modifier.height(12.dp))

    // 分类活动明细（点击可钻取该分类流水；未知标题统一归入“其他”，不臆测归属）
    StoryCard(theme = theme) {
        Text(
            text = if (pts.breakdown.hasReliableBreakdown) {
                "流水分类明细（点按查看记录）"
            } else {
                "年度积分流水记录（点按查看明细）"
            },
            style = MaterialTheme.typography.titleSmall,
            color = theme.onBackground,
            fontWeight = FontWeight.SemiBold,
        )
        Spacer(modifier = Modifier.height(8.dp))
        val bd = pts.breakdown
        if (bd.hasReliableBreakdown) {
            if (bd.contributionEarned > 0) {
                PointsEventRow("曲库共建奖励", "+${bd.contributionEarned} 积分", theme) {
                    onDrillDown(AnnualDrillDownQuery.ByPointCategory(AnnualPointCategory.CONTRIBUTION_REWARD))
                }
            }
            if (pts.signInCount > 0) {
                PointsEventRow("每日签到记录", "${pts.signInCount} 次 · +${pts.signInPoints} 积分", theme) {
                    onDrillDown(AnnualDrillDownQuery.ByPointCategory(AnnualPointCategory.SIGN_IN))
                }
            }
            if (bd.activityEarned > 0) {
                PointsEventRow("活动与权益发放", "+${bd.activityEarned} 积分", theme) {
                    onDrillDown(AnnualDrillDownQuery.ByPointCategory(AnnualPointCategory.ACTIVITY_GRANT))
                }
            }
            if (bd.otherEarned > 0) {
                PointsEventRow("其他积分获取", "+${bd.otherEarned} 积分", theme) {
                    onDrillDown(AnnualDrillDownQuery.ByPointCategory(AnnualPointCategory.OTHER_EARNED))
                }
            }
            if (bd.lotteryAndDeductSpent > 0) {
                PointsEventRow("抽奖与权益扣减", "-${bd.lotteryAndDeductSpent} 积分", theme) {
                    onDrillDown(AnnualDrillDownQuery.ByPointCategory(AnnualPointCategory.LOTTERY_OR_DEDUCT))
                }
            }
            if (bd.exchangeSpent > 0) {
                PointsEventRow("商品与权益兑换", "-${bd.exchangeSpent} 积分", theme) {
                    onDrillDown(AnnualDrillDownQuery.ByPointCategory(AnnualPointCategory.EXCHANGE))
                }
            }
            if (bd.otherSpent > 0) {
                PointsEventRow("其他积分消耗", "-${bd.otherSpent} 积分", theme) {
                    onDrillDown(AnnualDrillDownQuery.ByPointCategory(AnnualPointCategory.OTHER_SPENT))
                }
            }
        } else {
            PointsEventRow("查看全部年度积分流水", "${pts.recordCount} 条记录", theme) {
                onDrillDown(AnnualDrillDownQuery.ByPointCategory(null))
            }
        }
        if (pts.benefitHighlights.isNotEmpty()) {
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = "流水权益摘录：${pts.benefitHighlights.joinToString(" · ")}",
                style = MaterialTheme.typography.labelSmall,
                color = theme.onMuted,
            )
        }
    }

    Spacer(modifier = Modifier.height(10.dp))
    Text(
        text = buildString {
            append("说明：仅统计接口返回带时间戳的积分流水，绝不以当前积分余额反推全年，亦与贡献页云贝奖励严格分开；黑胶会员每日领取接口仅提供当日状态，不反推全年领取次数。")
            if (pts.truncated) {
                append("（历史流水超出单次拉取上限，已展示可达范围内记录）")
            }
        },
        style = MaterialTheme.typography.labelSmall,
        color = theme.onMuted,
        lineHeight = 18.sp,
    )
}

/**
 * Page 9：同源动态分享工坊（4 画幅 × 4 主题 × 自由积木模块勾选 × 多卡连续故事拆分）。
 * 屏幕实时预览与后台 PNG 导出共用 [AnnualShareCardLayoutEngine] + [AnnualCanvasRenderer.drawShareCard]。
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun StoryShareStudioPage(
    snapshot: AnnualReportSnapshot,
    theme: StoryVisualTheme,
    basePalette: AnnualShareCardPalette,
    options: AnnualShareOptions,
    layoutSpec: AnnualShareCardLayoutEngine.MultiCardLayoutSpec,
    motionEnabled: Boolean,
    exporting: Boolean,
    exportingCsv: Boolean,
    exportError: String?,
    onSelectFormat: (AnnualShareCardFormat) -> Unit,
    onSelectTheme: (AnnualShareTheme) -> Unit,
    onSelectPage: (Int) -> Unit,
    onToggleShareBlock: (AnnualShareBlockId) -> Unit,
    onUpdateWorkWallConfig: (AnnualWorkWallEngine.WallConfig) -> Unit,
    onSelectLayoutPreset: (AnnualShareCardLayoutEngine.LayoutPreset) -> Unit,
    onSwitchToStoryFullWorkWall: () -> Unit,
    onToggleIncludeNickname: (Boolean) -> Unit,
    onOpenOrchestrator: () -> Unit,
    onRequestShare: () -> Unit,
    onRequestSave: () -> Unit,
    onExportCsv: () -> Unit,
    onRetryExport: () -> Unit,
    onRegenerate: () -> Unit,
) {
    // 异步加载分享卡中的真实封面与艺人头像，与离线 PNG 100% 同源
    val shareMediaUrls = remember(snapshot.works, options.workWallConfig.excludedKeys) {
        AnnualCanvasRenderer.collectShareMediaUrls(snapshot, options = options, limit = 24)
    }
    var shareImageMap by remember(shareMediaUrls) {
        val initial = LinkedHashMap<String, Bitmap>()
        val loader = runCatching { CoverLoader.get() }.getOrNull()
        if (loader != null) {
            for (u in shareMediaUrls) {
                loader.cachedBitmap(u, 220)?.takeIf { !it.isRecycled }?.let { initial[u] = it }
            }
        }
        mutableStateOf<Map<String, Bitmap>>(initial)
    }
    DisposableEffect(shareMediaUrls) {
        var active = true
        val loader = runCatching { CoverLoader.get() }.getOrNull()
        if (loader != null) {
            for (u in shareMediaUrls) {
                if (shareImageMap[u] == null) {
                    loader.loadBitmapAsync(u, 220) { bmp ->
                        if (active && bmp != null && !bmp.isRecycled) {
                            shareImageMap = shareImageMap + (u to bmp)
                        }
                    }
                }
            }
        }
        onDispose { active = false }
    }

    var activeInspectorTab by remember { mutableStateOf<String?>(null) }
    var showWorkWallPicker by remember { mutableStateOf(false) }
    var showRejectionMethodology by remember { mutableStateOf(false) }
    var showGalleryOverview by remember { mutableStateOf(false) }
    val isEditing = activeInspectorTab != null

    val availableFormats = remember(snapshot.totalContributions, snapshot.works.hasNotableWorks) {
        buildList {
            add(AnnualShareCardFormat.STORY_9_16)
            add(AnnualShareCardFormat.SQUARE_1_1)
            if (snapshot.totalContributions > 0) add(AnnualShareCardFormat.HEATMAP_4_5)
            if (snapshot.works.hasNotableWorks) add(AnnualShareCardFormat.WORKS_9_16)
        }
    }
    val availBlocks = remember(snapshot, options.rejectionInsights) {
        AnnualReportModuleRegistry.availableShareBlocks(snapshot, options.rejectionInsights)
    }
    val activeBlocksSet = remember(layoutSpec) { layoutSpec.resolvedBlocks.toSet() }
    val workWallActive = AnnualShareBlockId.WORK_WALL in activeBlocksSet && snapshot.works.worksWall.isNotEmpty()
    val visibleWorksCount = remember(snapshot.works.worksWall, options.workWallConfig.excludedKeys) {
        snapshot.works.worksWall.count { it.key !in options.workWallConfig.excludedKeys }
    }

    // 精简标题区（不再用大量平铺配置挤占首屏）
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = "收藏与分享工坊",
                style = MaterialTheme.typography.labelMedium,
                color = theme.primary,
                fontWeight = FontWeight.Bold,
            )
            Text(
                text = "${snapshot.year} 年度纪念卡 · ${options.format.label}",
                style = MaterialTheme.typography.titleLarge,
                color = theme.onBackground,
                fontWeight = FontWeight.Black,
            )
        }
        if (layoutSpec.pages.size > 1) {
            StudioSmallActionPill(
                label = if (showGalleryOverview) "单张预览" else "组图 (${layoutSpec.pages.size})",
                highlighted = showGalleryOverview,
                primaryColor = theme.primary,
                onBackground = theme.onBackground,
                borderColor = theme.border,
                isDark = theme.isDark,
                onClick = { showGalleryOverview = !showGalleryOverview },
            )
        }
    }

    Spacer(modifier = Modifier.height(10.dp))

    // 主视觉区（预览永远占据核心视觉舞台）
    val resolvedPal = remember(options.theme, basePalette) {
        AnnualShareCardPalette.resolve(options.theme, basePalette)
    }
    val stageGlowColor by animateColorAsState(
        targetValue = Color(resolvedPal.primaryArgb).copy(alpha = if (theme.isDark) 0.24f else 0.14f),
        animationSpec = tween(360),
        label = "shareStageAuraColor",
    )
    val stageBreath = if (motionEnabled) {
        val inf = rememberInfiniteTransition(label = "shareStageBreath")
        inf.animateFloat(
            initialValue = 0.92f,
            targetValue = 1.06f,
            animationSpec = infiniteRepeatable(
                animation = tween(5200, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse,
            ),
            label = "shareStageScale",
        ).value
    } else {
        1f
    }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxWidth()
            .animateContentSize(animationSpec = tween(if (motionEnabled) 280 else 0, easing = FastOutSlowInEasing)),
        contentAlignment = Alignment.Center,
    ) {
        val targetAspect = options.format.widthPx.toFloat() / options.format.heightPx.toFloat()
        val animatedAspect by animateFloatAsState(
            targetValue = targetAspect,
            animationSpec = tween(if (motionEnabled) 320 else 0, easing = FastOutSlowInEasing),
            label = "posterAspectMorph",
        )
        val basePreviewW = when (options.format) {
            AnnualShareCardFormat.SQUARE_1_1 -> minOf(maxWidth * 0.84f, 308.dp)
            AnnualShareCardFormat.HEATMAP_4_5 -> minOf(maxWidth * 0.76f, 276.dp)
            else -> minOf(maxWidth * 0.56f, 210.dp)
        }
        val targetPreviewW = if (isEditing) basePreviewW * 0.64f else basePreviewW
        val previewW by animateDpAsState(
            targetValue = targetPreviewW,
            animationSpec = tween(if (motionEnabled) 300 else 0, easing = FastOutSlowInEasing),
            label = "posterDockWidth",
        )
        val contourColor = Color(resolvedPal.primaryArgb).copy(alpha = if (theme.isDark) 0.14f else 0.09f)

        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            if (showGalleryOverview && layoutSpec.pages.size > 1) {
                val galleryScroll = rememberScrollState()
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(galleryScroll),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    for (idx in layoutSpec.pages.indices) {
                        val isCur = options.pageIndex == idx
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier.clickable {
                                onSelectPage(idx)
                                showGalleryOverview = false
                            },
                        ) {
                            Box(
                                modifier = Modifier
                                    .width(156.dp)
                                    .aspectRatio(animatedAspect)
                                    .clip(RoundedCornerShape(16.dp))
                                    .border(
                                        width = if (isCur) 2.5.dp else 1.dp,
                                        color = if (isCur) theme.primary else theme.border,
                                        shape = RoundedCornerShape(16.dp),
                                    )
                                    .drawWithCache {
                                        onDrawBehind {
                                            drawIntoCanvas { c ->
                                                AnnualCanvasRenderer.drawShareCard(
                                                    canvas = c.nativeCanvas,
                                                    targetWidth = size.width,
                                                    targetHeight = size.height,
                                                    snapshot = snapshot,
                                                    basePalette = basePalette,
                                                    options = options.copy(pageIndex = idx),
                                                    imageMap = shareImageMap,
                                                    precomputedLayout = layoutSpec,
                                                )
                                            }
                                        }
                                    },
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = "第 ${idx + 1}/${layoutSpec.pages.size} 张",
                                style = MaterialTheme.typography.labelSmall,
                                color = if (isCur) theme.primary else theme.onMuted,
                                fontWeight = if (isCur) FontWeight.Bold else FontWeight.Normal,
                            )
                        }
                    }
                }
            } else {
                // 带有轻量化等高线底纹与呼吸光晕的海报舞台（编辑时平滑缩放停靠顶部，绝不被遮挡）
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(28.dp))
                        .drawWithCache {
                            val w = size.width
                            val h = size.height
                            val contourPaths = (0..4).map { ring ->
                                val rx = w * (0.28f + ring * 0.14f)
                                val ry = h * (0.26f + ring * 0.14f)
                                androidx.compose.ui.graphics.Path().apply {
                                    addOval(
                                        androidx.compose.ui.geometry.Rect(
                                            left = w * 0.5f - rx,
                                            top = h * 0.5f - ry + (ring - 2) * 8f,
                                            right = w * 0.5f + rx,
                                            bottom = h * 0.5f + ry + (ring - 2) * 8f,
                                        ),
                                    )
                                }
                            }
                            onDrawBehind {
                                contourPaths.forEach { p ->
                                    drawPath(
                                        path = p,
                                        color = contourColor,
                                        style = androidx.compose.ui.graphics.drawscope.Stroke(width = 1.2.dp.toPx()),
                                    )
                                }
                            }
                        }
                        .background(
                            Brush.radialGradient(
                                colors = listOf(stageGlowColor, Color.Transparent),
                                radius = 560f * stageBreath,
                            ),
                        )
                        .padding(horizontal = 12.dp, vertical = if (isEditing) 8.dp else 10.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Box(
                        modifier = Modifier
                            .width(previewW)
                            .aspectRatio(animatedAspect)
                            .clip(RoundedCornerShape(22.dp))
                            .border(1.dp, theme.primary.copy(alpha = 0.44f), RoundedCornerShape(22.dp))
                            .semantics {
                                contentDescription =
                                    "${options.format.label}实时预览，主题 ${options.theme.label}，版式 ${options.layoutPreset.label}，第 ${options.pageIndex + 1} 共 ${layoutSpec.pages.size} 张"
                            }
                            .drawWithCache {
                                onDrawBehind {
                                    drawIntoCanvas { c ->
                                        AnnualCanvasRenderer.drawShareCard(
                                            canvas = c.nativeCanvas,
                                            targetWidth = size.width,
                                            targetHeight = size.height,
                                            snapshot = snapshot,
                                            basePalette = basePalette,
                                            options = options,
                                            imageMap = shareImageMap,
                                            precomputedLayout = layoutSpec,
                                        )
                                    }
                                }
                            },
                    )
                }

                // 单张多卡分页切换器
                if (layoutSpec.pages.size > 1) {
                    Spacer(modifier = Modifier.height(8.dp))
                    val pageScroll = rememberScrollState()
                    Row(
                        modifier = Modifier.horizontalScroll(pageScroll),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        for (idx in layoutSpec.pages.indices) {
                            FormatOptionChip(
                                label = "第 ${idx + 1}/${layoutSpec.pages.size} 张",
                                selected = options.pageIndex == idx,
                                theme = theme,
                                onClick = { onSelectPage(idx) },
                            )
                        }
                    }
                } else if (layoutSpec.truncatedBlockCount > 0) {
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = "1:1 总结卡保留前 ${layoutSpec.resolvedBlocks.size} 项核心模块；切至 9:16 可自动拆分多卡。",
                        style = MaterialTheme.typography.labelSmall,
                        color = theme.onMuted,
                        textAlign = TextAlign.Center,
                        lineHeight = 16.sp,
                    )
                }
            }
        }
    }

    Spacer(modifier = Modifier.height(10.dp))

    // 三层树内停靠控制坞：内容 / 样式 / 作品墙（点击展开下方检查器，绝不遮挡上方海报）
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        StudioDockButton(
            title = "内容",
            subtitle = "${activeBlocksSet.size} 个模块",
            theme = theme,
            accent = activeInspectorTab == "content",
            modifier = Modifier.weight(1f),
            onClick = { activeInspectorTab = if (activeInspectorTab == "content") null else "content" },
        )
        StudioDockButton(
            title = "样式",
            subtitle = "${options.layoutPreset.label}·${options.theme.label}",
            theme = theme,
            accent = activeInspectorTab == "style",
            modifier = Modifier.weight(1f),
            onClick = { activeInspectorTab = if (activeInspectorTab == "style") null else "style" },
        )
        if (workWallActive) {
            StudioDockButton(
                title = "作品墙",
                subtitle = "$visibleWorksCount/${snapshot.works.worksWall.size} 件",
                theme = theme,
                accent = activeInspectorTab == "wall",
                modifier = Modifier.weight(1f),
                onClick = { activeInspectorTab = if (activeInspectorTab == "wall") null else "wall" },
            )
        }
    }

    // 树内展开式编辑检查器（无遮罩 Modal，支持 AnimatedContent 细腻切换）
    AnimatedVisibility(
        visible = activeInspectorTab != null,
        enter = fadeIn(tween(if (motionEnabled) 220 else 0)) + expandVertically(tween(if (motionEnabled) 260 else 0, easing = FastOutSlowInEasing)),
        exit = fadeOut(tween(if (motionEnabled) 180 else 0)) + shrinkVertically(tween(if (motionEnabled) 220 else 0, easing = FastOutSlowInEasing)),
    ) {
        Column(modifier = Modifier.fillMaxWidth().padding(top = 10.dp)) {
            StoryCard(theme = theme) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = when (activeInspectorTab) {
                            "content" -> "内容积木组合"
                            "style" -> "画幅、主题与版式"
                            "wall" -> "作品墙风格与陈列"
                            else -> ""
                        },
                        style = MaterialTheme.typography.titleSmall,
                        color = theme.onBackground,
                        fontWeight = FontWeight.Bold,
                    )
                    StudioSmallActionPill(
                        label = "收起",
                        highlighted = false,
                        primaryColor = theme.primary,
                        onBackground = theme.onBackground,
                        borderColor = theme.border,
                        isDark = theme.isDark,
                        onClick = { activeInspectorTab = null },
                    )
                }
                Spacer(modifier = Modifier.height(10.dp))

                AnimatedContent(
                    targetState = activeInspectorTab,
                    transitionSpec = {
                        fadeIn(tween(if (motionEnabled) 200 else 0)) togetherWith
                            fadeOut(tween(if (motionEnabled) 160 else 0))
                    },
                    label = "inspectorTabContent",
                ) { tab ->
                    when (tab) {
                        "content" -> Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                availBlocks.forEach { block ->
                                    val selected = block in activeBlocksSet
                                    FormatOptionChip(
                                        label = block.label,
                                        selected = selected,
                                        theme = theme,
                                        onClick = { onToggleShareBlock(block) },
                                    )
                                }
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                if (snapshot.works.worksWall.isNotEmpty()) {
                                    Text(
                                        text = "管理作品封面 ›",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = theme.primary,
                                        fontWeight = FontWeight.SemiBold,
                                        modifier = Modifier.clickable { showWorkWallPicker = true },
                                    )
                                }
                                if (options.rejectionInsights != null) {
                                    Text(
                                        text = "审核样本口径 ›",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = theme.onMuted,
                                        modifier = Modifier.clickable { showRejectionMethodology = true },
                                    )
                                }
                            }
                        }

                        "style" -> Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text("画幅比例", style = MaterialTheme.typography.labelSmall, color = theme.onMuted)
                            Row(
                                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                availableFormats.forEach { fmt ->
                                    FormatOptionChip(
                                        label = fmt.label,
                                        selected = options.format == fmt,
                                        theme = theme,
                                        onClick = { onSelectFormat(fmt) },
                                    )
                                }
                            }
                            Text("版式节奏（Bento 混排）", style = MaterialTheme.typography.labelSmall, color = theme.onMuted)
                            Row(
                                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                AnnualShareCardLayoutEngine.LayoutPreset.entries.forEach { preset ->
                                    FormatOptionChip(
                                        label = preset.label,
                                        selected = options.layoutPreset == preset,
                                        theme = theme,
                                        onClick = { onSelectLayoutPreset(preset) },
                                    )
                                }
                            }
                            Text("视觉主题", style = MaterialTheme.typography.labelSmall, color = theme.onMuted)
                            Row(
                                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                AnnualShareTheme.entries.forEach { t ->
                                    FormatOptionChip(
                                        label = t.label,
                                        selected = options.theme == t,
                                        theme = theme,
                                        onClick = { onSelectTheme(t) },
                                    )
                                }
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = "在卡片页脚显示昵称",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = theme.onBackground,
                                )
                                Switch(
                                    checked = options.includeNickname,
                                    onCheckedChange = onToggleIncludeNickname,
                                )
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                OutlinedButton(
                                    onClick = onExportCsv,
                                    enabled = !exportingCsv,
                                    modifier = Modifier.weight(1f),
                                    shape = RoundedCornerShape(12.dp),
                                ) {
                                    Text(if (exportingCsv) "导出中..." else "导出 CSV")
                                }
                                OutlinedButton(
                                    onClick = onRegenerate,
                                    enabled = !exporting,
                                    modifier = Modifier.weight(1f),
                                    shape = RoundedCornerShape(12.dp),
                                ) {
                                    Text("重新生成")
                                }
                            }
                        }

                        "wall" -> Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            // 真实封面驱动的三套作品墙主题缩略图
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                val sampleCovers = remember(snapshot.works.worksWall, shareImageMap) {
                                    snapshot.works.worksWall.mapNotNull { w ->
                                        shareImageMap[w.coverUrl]?.takeIf { !it.isRecycled }
                                    }.take(4)
                                }
                                AnnualWorkWallEngine.WallTheme.entries.forEach { wt ->
                                    val selected = options.workWallConfig.theme == wt
                                    Column(
                                        modifier = Modifier
                                            .weight(1f)
                                            .clip(RoundedCornerShape(14.dp))
                                            .background(
                                                if (selected) theme.primary.copy(alpha = if (theme.isDark) 0.22f else 0.14f)
                                                else theme.background.copy(alpha = 0.5f),
                                            )
                                            .border(
                                                width = if (selected) 1.5.dp else 1.dp,
                                                color = if (selected) theme.primary else theme.border,
                                                shape = RoundedCornerShape(14.dp),
                                            )
                                            .clickable {
                                                onUpdateWorkWallConfig(options.workWallConfig.copy(theme = wt))
                                            }
                                            .padding(8.dp),
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .height(48.dp)
                                                .clip(RoundedCornerShape(8.dp))
                                                .background(theme.surfaceCard)
                                                .drawWithCache {
                                                    onDrawBehind {
                                                        val pad = 4f
                                                        when (wt) {
                                                            AnnualWorkWallEngine.WallTheme.ARCHIVE -> {
                                                                val cw = (size.width - pad * 3) / 2f
                                                                val ch = (size.height - pad * 2)
                                                                for (i in 0 until 2) {
                                                                    val r = android.graphics.RectF(
                                                                        pad + i * (cw + pad),
                                                                        pad,
                                                                        pad + i * (cw + pad) + cw,
                                                                        pad + ch,
                                                                    )
                                                                    val b = sampleCovers.getOrNull(i)
                                                                    drawIntoCanvas { c ->
                                                                        if (b != null) {
                                                                            c.nativeCanvas.drawBitmap(b, null, r, null)
                                                                        } else {
                                                                            val p = android.graphics.Paint().apply { color = resolvedPal.primaryArgb; alpha = 90 }
                                                                            c.nativeCanvas.drawRoundRect(r, 6f, 6f, p)
                                                                        }
                                                                    }
                                                                }
                                                            }
                                                            AnnualWorkWallEngine.WallTheme.COLLAGE -> {
                                                                val heroW = size.width * 0.58f
                                                                val sideW = size.width - heroW - pad * 3
                                                                val sideH = (size.height - pad * 3) / 2f
                                                                val rects = listOf(
                                                                    android.graphics.RectF(pad, pad, pad + heroW, size.height - pad),
                                                                    android.graphics.RectF(pad * 2 + heroW, pad, pad * 2 + heroW + sideW, pad + sideH),
                                                                    android.graphics.RectF(pad * 2 + heroW, pad * 2 + sideH, pad * 2 + heroW + sideW, size.height - pad),
                                                                )
                                                                drawIntoCanvas { c ->
                                                                    rects.forEachIndexed { idx, r ->
                                                                        val b = sampleCovers.getOrNull(idx)
                                                                        if (b != null) {
                                                                            c.nativeCanvas.drawBitmap(b, null, r, null)
                                                                        } else {
                                                                            val p = android.graphics.Paint().apply { color = resolvedPal.secondaryArgb; alpha = 110 }
                                                                            c.nativeCanvas.drawRoundRect(r, 6f, 6f, p)
                                                                        }
                                                                    }
                                                                }
                                                            }
                                                            AnnualWorkWallEngine.WallTheme.VINYL -> {
                                                                val sl = minOf(size.width * 0.56f, size.height - pad * 2)
                                                                val top = (size.height - sl) / 2f
                                                                val left = (size.width - sl * 1.32f) / 2f
                                                                drawIntoCanvas { c ->
                                                                    val discP = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF15181F.toInt() }
                                                                    val cx = left + sl * 0.92f
                                                                    val cy = size.height / 2f
                                                                    c.nativeCanvas.drawCircle(cx, cy, sl * 0.45f, discP)
                                                                    val lblP = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply { color = resolvedPal.primaryArgb }
                                                                    c.nativeCanvas.drawCircle(cx, cy, sl * 0.14f, lblP)
                                                                    val r = android.graphics.RectF(left, top, left + sl, top + sl)
                                                                    val b = sampleCovers.firstOrNull()
                                                                    if (b != null) {
                                                                        c.nativeCanvas.drawBitmap(b, null, r, null)
                                                                    } else {
                                                                        val p = android.graphics.Paint().apply { color = resolvedPal.tertiaryArgb; alpha = 140 }
                                                                        c.nativeCanvas.drawRoundRect(r, 6f, 6f, p)
                                                                    }
                                                                }
                                                            }
                                                        }
                                                    }
                                                },
                                        )
                                        Spacer(modifier = Modifier.height(6.dp))
                                        Text(
                                            text = wt.label,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = if (selected) theme.primary else theme.onBackground,
                                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                        )
                                    }
                                }
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                AnnualWorkWallEngine.WallMode.entries.forEach { m ->
                                    FormatOptionChip(
                                        label = m.label,
                                        selected = options.workWallConfig.mode == m,
                                        theme = theme,
                                        onClick = { onUpdateWorkWallConfig(options.workWallConfig.copy(mode = m)) },
                                    )
                                }
                                Spacer(modifier = Modifier.weight(1f))
                                StudioSmallActionPill(
                                    label = "挑选封面",
                                    highlighted = true,
                                    primaryColor = theme.primary,
                                    onBackground = theme.onBackground,
                                    borderColor = theme.border,
                                    isDark = theme.isDark,
                                    onClick = { showWorkWallPicker = true },
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (exportError != null) {
        Spacer(modifier = Modifier.height(10.dp))
        StoryCard(theme = theme) {
            Text(
                text = stringResource(R.string.annual_report_export_failed, exportError),
                style = MaterialTheme.typography.bodySmall,
                color = theme.danger,
            )
            Spacer(modifier = Modifier.height(8.dp))
            OutlinedButton(onClick = onRetryExport) {
                Text(stringResource(R.string.action_retry))
            }
        }
    }

    Spacer(modifier = Modifier.height(10.dp))

    // 底部固定主操作区：保存与分享清晰直达
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        FilledTonalButton(
            onClick = onRequestSave,
            enabled = !exporting,
            modifier = Modifier.weight(1f),
            shape = RoundedCornerShape(16.dp),
            contentPadding = PaddingValues(vertical = 13.dp),
        ) {
            Icon(imageVector = COUIIcons.Download, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.width(6.dp))
            Text(stringResource(R.string.annual_report_save_btn))
        }
        Button(
            onClick = onRequestShare,
            enabled = !exporting,
            modifier = Modifier.weight(1f),
            shape = RoundedCornerShape(16.dp),
            contentPadding = PaddingValues(vertical = 13.dp),
            colors = ButtonDefaults.buttonColors(containerColor = theme.primary),
        ) {
            Icon(
                imageVector = COUIIcons.Share,
                contentDescription = null,
                tint = Color.White,
                modifier = Modifier.size(18.dp),
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(stringResource(R.string.annual_report_share_btn), color = Color.White)
        }
    }

    if (exporting) {
        Spacer(modifier = Modifier.height(8.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = theme.primary)
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = stringResource(R.string.annual_report_exporting),
                style = MaterialTheme.typography.labelMedium,
                color = theme.onMuted,
            )
        }
    }

    // 弹窗 C：独立真实封面作品墙网格选择器（点击「挑选封面」时打开管理全部 20+ 封面）
    if (showWorkWallPicker && snapshot.works.worksWall.isNotEmpty()) {
        WorkWallPickerSheet(
            works = snapshot.works.worksWall,
            config = options.workWallConfig,
            imageMap = shareImageMap,
            surfaceColor = theme.background,
            cardColor = theme.surfaceCard,
            primaryColor = theme.primary,
            onBackground = theme.onBackground,
            onMuted = theme.onMuted,
            borderColor = theme.border,
            isDark = theme.isDark,
            onUpdateConfig = onUpdateWorkWallConfig,
            onDismiss = { showWorkWallPicker = false },
        )
    }

    // 弹窗 D：已归档审核通知统计口径说明
    val curInsights = options.rejectionInsights
    if (showRejectionMethodology && curInsights != null) {
        RejectionMethodologySheet(
            insights = curInsights,
            surfaceColor = theme.background,
            cardColor = theme.surfaceCard,
            primaryColor = theme.primary,
            warningColor = theme.warning,
            onBackground = theme.onBackground,
            onMuted = theme.onMuted,
            borderColor = theme.border,
            isDark = theme.isDark,
            onDismiss = { showRejectionMethodology = false },
        )
    }
}

@Composable
private fun StudioDockButton(
    title: String,
    subtitle: String,
    theme: StoryVisualTheme,
    modifier: Modifier = Modifier,
    accent: Boolean = false,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(16.dp)
    Column(
        modifier = modifier
            .clip(shape)
            .background(
                if (accent) theme.primary.copy(alpha = if (theme.isDark) 0.20f else 0.12f)
                else theme.surfaceCard.copy(alpha = if (theme.isDark) 0.90f else 0.96f),
            )
            .border(
                width = 1.dp,
                color = if (accent) theme.primary.copy(alpha = 0.55f) else theme.border,
                shape = shape,
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.labelLarge,
            color = if (accent) theme.primary else theme.onBackground,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
        )
        Spacer(modifier = Modifier.height(2.dp))
        Text(
            text = subtitle,
            style = MaterialTheme.typography.labelSmall,
            color = theme.onMuted,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

// ----------------------------------------------------------------------
// 加载态、失败态与通用子组件
// ----------------------------------------------------------------------

@Composable
private fun AnnualLoadingView(
    year: Int,
    progress: AnnualReportRepository.LoadProgress,
    theme: StoryVisualTheme,
    onClose: () -> Unit,
) {
    val stageText = when (progress.stage) {
        AnnualReportRepository.LoadProgress.Stage.CHECKING_CACHE ->
            stringResource(R.string.annual_report_loading_cache)

        AnnualReportRepository.LoadProgress.Stage.FETCHING_CONTRIBUTIONS ->
            stringResource(R.string.annual_report_loading_contrib, year, progress.scannedItems)

        AnnualReportRepository.LoadProgress.Stage.FETCHING_POINTS ->
            stringResource(R.string.annual_report_loading_points, year)

        AnnualReportRepository.LoadProgress.Stage.AGGREGATING ->
            stringResource(R.string.annual_report_loading_aggregate)
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(24.dp),
    ) {
        StoryHeaderIconButton(
            icon = COUIIcons.Close,
            contentDesc = stringResource(R.string.annual_report_close),
            theme = theme,
            onClick = onClose,
        )
        Column(
            modifier = Modifier.align(Alignment.Center),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            CircularProgressIndicator(color = theme.primary)
            Spacer(modifier = Modifier.height(18.dp))
            Text(
                text = "正在生成 $year 年度共建报告",
                style = MaterialTheme.typography.titleMedium,
                color = theme.onBackground,
                fontWeight = FontWeight.Bold,
            )
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = stageText,
                style = MaterialTheme.typography.bodySmall,
                color = theme.onMuted,
                textAlign = TextAlign.Center,
            )
        }
    }
}

@Composable
private fun AnnualErrorView(
    message: String,
    hasFallbackCache: Boolean,
    theme: StoryVisualTheme,
    onRetry: () -> Unit,
    onUseFallbackCache: () -> Unit,
    onClose: () -> Unit,
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(24.dp),
    ) {
        StoryHeaderIconButton(
            icon = COUIIcons.Close,
            contentDesc = stringResource(R.string.annual_report_close),
            theme = theme,
            onClick = onClose,
        )
        Column(
            modifier = Modifier
                .align(Alignment.Center)
                .widthIn(max = 360.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Icon(
                imageVector = COUIIcons.Info,
                contentDescription = null,
                tint = theme.danger,
                modifier = Modifier.size(40.dp),
            )
            Spacer(modifier = Modifier.height(12.dp))
            Text(
                text = stringResource(R.string.annual_report_error_title),
                style = MaterialTheme.typography.titleMedium,
                color = theme.onBackground,
                fontWeight = FontWeight.Bold,
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = message,
                style = MaterialTheme.typography.bodySmall,
                color = theme.onMuted,
                textAlign = TextAlign.Center,
            )
            Spacer(modifier = Modifier.height(18.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                if (hasFallbackCache) {
                    FilledTonalButton(onClick = onUseFallbackCache) {
                        Text(stringResource(R.string.annual_report_use_cache))
                    }
                }
                Button(
                    onClick = onRetry,
                    colors = ButtonDefaults.buttonColors(containerColor = theme.primary),
                ) {
                    Text(stringResource(R.string.action_retry), color = Color.White)
                }
            }
        }
    }
}

@Composable
private fun StoryPageTitle(
    kicker: String,
    title: String,
    theme: StoryVisualTheme,
    subtitle: String? = null,
) {
    Text(
        text = kicker,
        style = MaterialTheme.typography.labelMedium,
        color = theme.primary,
        fontWeight = FontWeight.Bold,
    )
    Spacer(modifier = Modifier.height(4.dp))
    Text(
        text = title,
        style = MaterialTheme.typography.headlineSmall,
        color = theme.onBackground,
        fontWeight = FontWeight.Bold,
        lineHeight = 31.sp,
    )
    if (!subtitle.isNullOrEmpty()) {
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = subtitle,
            style = MaterialTheme.typography.bodySmall,
            color = theme.onMuted,
            lineHeight = 18.sp,
        )
    }
}

@Composable
private fun StoryCard(
    theme: StoryVisualTheme,
    modifier: Modifier = Modifier,
    highlighted: Boolean = false,
    content: @Composable () -> Unit,
) {
    val shape = RoundedCornerShape(22.dp)
    val bg = if (highlighted) {
        theme.surfaceCard.copy(alpha = if (theme.isDark) 0.90f else 0.96f)
    } else {
        theme.surfaceCard.copy(alpha = if (theme.isDark) 0.80f else 0.93f)
    }
    val borderColor = if (highlighted) theme.primary.copy(alpha = 0.34f) else theme.border
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(bg)
            .border(1.dp, borderColor, shape)
            .padding(horizontal = 16.dp, vertical = 14.dp),
    ) {
        content()
    }
}

@Composable
private fun StoryPill(
    text: String,
    theme: StoryVisualTheme,
    accent: Boolean,
) {
    val bg = if (accent) {
        theme.primary.copy(alpha = if (theme.isDark) 0.24f else 0.14f)
    } else {
        theme.onBackground.copy(alpha = 0.08f)
    }
    val fg = if (accent) theme.primary else theme.onMuted
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(999.dp))
            .background(bg)
            .padding(horizontal = 10.dp, vertical = 5.dp),
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            color = fg,
            fontWeight = FontWeight.SemiBold,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun MetricMiniTile(
    label: String,
    value: String,
    semanticValue: String,
    theme: StoryVisualTheme,
    modifier: Modifier = Modifier,
    sub: String = "",
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .background(theme.onBackground.copy(alpha = if (theme.isDark) 0.06f else 0.045f))
            .semantics(mergeDescendants = true) { contentDescription = semanticValue }
            .padding(horizontal = 11.dp, vertical = 10.dp),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = theme.onMuted,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = value,
            style = MaterialTheme.typography.titleMedium,
            color = theme.onBackground,
            fontWeight = FontWeight.Bold,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        if (sub.isNotEmpty()) {
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = sub,
                style = MaterialTheme.typography.labelSmall,
                color = theme.onMuted,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun AuditStatusTile(
    label: String,
    displayCount: Int,
    finalCount: Int,
    dotColor: Color,
    theme: StoryVisualTheme,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(15.dp))
            .background(theme.onBackground.copy(alpha = if (theme.isDark) 0.06f else 0.045f))
            .semantics(mergeDescendants = true) { contentDescription = "$label $finalCount 条，点击查看明细" }
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(10.dp)
                .clip(CircleShape)
                .background(dotColor),
        )
        Spacer(modifier = Modifier.width(8.dp))
        Column {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = theme.onMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = "$displayCount 条",
                style = MaterialTheme.typography.titleSmall,
                color = theme.onBackground,
                fontWeight = FontWeight.Bold,
            )
        }
    }
}

@Composable
private fun PointsEventRow(
    title: String,
    detail: String,
    theme: StoryVisualTheme,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 6.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.bodySmall,
            color = theme.onBackground,
            fontWeight = FontWeight.Medium,
        )
        Text(
            text = "$detail ›",
            style = MaterialTheme.typography.labelMedium,
            color = theme.primary,
            fontWeight = FontWeight.SemiBold,
        )
    }
}

@Composable
private fun FormatOptionChip(
    label: String,
    selected: Boolean,
    theme: StoryVisualTheme,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(14.dp)
    Box(
        modifier = Modifier
            .clip(shape)
            .background(
                if (selected) theme.primary.copy(alpha = if (theme.isDark) 0.28f else 0.16f)
                else theme.surfaceCard.copy(alpha = 0.78f),
            )
            .border(if (selected) 1.5.dp else 1.dp, if (selected) theme.primary else theme.border, shape)
            .clickable(onClick = onClick)
            .padding(horizontal = 13.dp, vertical = 9.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = if (selected) theme.primary else theme.onBackground,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
        )
    }
}

@Composable
private fun ThemeOptionChip(
    label: String,
    swatchColor: Color,
    bgHintColor: Color,
    selected: Boolean,
    theme: StoryVisualTheme,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(999.dp)
    Row(
        modifier = Modifier
            .clip(shape)
            .background(
                if (selected) theme.primary.copy(alpha = if (theme.isDark) 0.24f else 0.14f)
                else theme.surfaceCard.copy(alpha = 0.72f),
            )
            .border(if (selected) 1.5.dp else 1.dp, if (selected) theme.primary else theme.border, shape)
            .clickable(onClick = onClick)
            .padding(horizontal = 11.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Box(
            modifier = Modifier
                .size(14.dp)
                .clip(CircleShape)
                .background(bgHintColor)
                .border(2.dp, swatchColor, CircleShape),
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = if (selected) theme.primary else theme.onBackground,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
        )
    }
}

/**
 * 轻量交错入场修饰符：基于已受控落稳的 `progress (0..1)` 派生单元素透明度与微位移，
 * 绝不新建独立协程，终态 `progress == 1f` 时严格保证 `alpha == 1f, translationY == 0f`。
 */
private fun Modifier.staggerReveal(
    progress: Float,
    index: Int,
    step: Float = 0.11f,
): Modifier = graphicsLayer {
    val start = (index * step).coerceAtMost(0.55f)
    val local = ((progress - start) / (1f - start).coerceAtLeast(0.25f)).coerceIn(0f, 1f)
    alpha = local
    translationY = (1f - local) * 14.dp.toPx()
    val s = 0.96f + 0.04f * local
    scaleX = s
    scaleY = s
}

/**
 * 一次性落稳数字动画（修复 Phase 1 四大问题）：
 * - 每页仅首次进入时播放 1 次，回到已看页不归零重闪；
 * - 中途离开页面时直接 `snapTo(target)` 落稳最终值，绝不卡在中间值；
 * - 关闭动效或系统开启「移除动画」时直接返回终值。
 */
@Composable
private fun rememberSettledInt(target: Int, active: Boolean, motionEnabled: Boolean): Int {
    if (!motionEnabled) return target
    val anim = remember(target) { Animatable(0f) }
    var playedOnce by remember(target) { mutableStateOf(false) }

    LaunchedEffect(target, active) {
        if (active && !playedOnce) {
            try {
                anim.snapTo(0f)
                anim.animateTo(
                    targetValue = target.toFloat(),
                    animationSpec = tween(durationMillis = 640, easing = FastOutSlowInEasing),
                )
            } finally {
                anim.snapTo(target.toFloat())
                playedOnce = true
            }
        } else if (playedOnce) {
            anim.snapTo(target.toFloat())
        }
    }
    return if (playedOnce) target else anim.value.roundToInt()
}

/** 一次性落稳 0..1 动画进度（供同源 Canvas 图表与艺术背景使用）。 */
@Composable
private fun rememberSettledProgress(
    active: Boolean,
    motionEnabled: Boolean,
    durationMs: Int = 680,
): Float {
    if (!motionEnabled) return 1f
    val anim = remember { Animatable(0f) }
    var playedOnce by remember { mutableStateOf(false) }

    LaunchedEffect(active) {
        if (active && !playedOnce) {
            try {
                anim.snapTo(0f)
                anim.animateTo(
                    targetValue = 1f,
                    animationSpec = tween(durationMillis = durationMs, easing = FastOutSlowInEasing),
                )
            } finally {
                anim.snapTo(1f)
                playedOnce = true
            }
        } else if (playedOnce) {
            anim.snapTo(1f)
        }
    }
    return if (playedOnce) 1f else anim.value
}

private fun domainIcon(type: Int): ImageVector = when (type) {
    NetEaseWikiClient.TYPE_ALBUM_SUPPLEMENT -> COUIIcons.UploadCloud
    NetEaseWikiClient.TYPE_SONG -> COUIIcons.Music
    NetEaseWikiClient.TYPE_ALBUM -> COUIIcons.Album
    NetEaseWikiClient.TYPE_ARTIST -> COUIIcons.Contacts
    NetEaseWikiClient.TYPE_LYRIC -> COUIIcons.Notes
    NetEaseWikiClient.TYPE_LYRIC_TRANSLATION -> COUIIcons.Translate
    else -> COUIIcons.Tasks
}

private fun milestoneIcon(kind: AnnualMilestoneKind): ImageVector = when (kind) {
    AnnualMilestoneKind.FIRST_CONTRIBUTION -> COUIIcons.FavoritesFill
    AnnualMilestoneKind.VOLUME_TIER -> COUIIcons.Tasks
    AnnualMilestoneKind.LONGEST_STREAK -> COUIIcons.Timer
    AnnualMilestoneKind.PEAK_DAY -> COUIIcons.Months
    AnnualMilestoneKind.PEAK_MONTH -> COUIIcons.Months
    AnnualMilestoneKind.MULTI_DOMAIN -> COUIIcons.Album
    AnnualMilestoneKind.HIGH_APPROVAL -> COUIIcons.Ok
    AnnualMilestoneKind.POINTS_EARNER -> COUIIcons.FavoritesFill
}

private fun buildCompletenessNotice(c: AnnualDataCompleteness): String {
    val parts = ArrayList<String>()
    if (c.missingContributionStreams.isNotEmpty()) {
        val names = c.missingContributionStreams.joinToString("、") {
            AnnualReportAggregator.typeDisplayName(it)
        }
        parts.add("$names 补齐流暂未拉取成功")
    }
    if (c.contributionsTruncated) {
        parts.add("贡献记录达到单次扫描上限")
    }
    if (!c.pointsOk) {
        parts.add("积分流水暂不可用，已自动跳过积分页")
    } else if (c.pointsTruncated) {
        parts.add("积分流水达到单次拉取上限")
    }
    return "数据完整度提示：" + parts.joinToString("；") + "。"
}
