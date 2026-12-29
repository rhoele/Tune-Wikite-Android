@file:OptIn(ExperimentalScrollBarApi::class)

package com.auramusic.wiki.classic.coui

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.SnapshotStateList
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.stringResource
import com.auramusic.wiki.classic.R
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.max
import androidx.compose.ui.unit.sp
import io.github.suqi8.coui.kmp.basic.COUIScrollBehavior
import io.github.suqi8.coui.kmp.basic.FabPosition
import io.github.suqi8.coui.kmp.basic.Icon
import io.github.suqi8.coui.kmp.basic.IconButton
import io.github.suqi8.coui.kmp.basic.Scaffold
import io.github.suqi8.coui.kmp.basic.ScrollBehavior
import io.github.suqi8.coui.kmp.basic.SmallTopAppBar
import io.github.suqi8.coui.kmp.basic.SnackbarHost
import io.github.suqi8.coui.kmp.basic.SnackbarHostState
import io.github.suqi8.coui.kmp.basic.ToolbarPosition
import io.github.suqi8.coui.kmp.basic.TopAppBar
import io.github.suqi8.coui.kmp.basic.TopAppBarDefaults
import io.github.suqi8.coui.kmp.basic.TopAppBarSearchState
import io.github.suqi8.coui.kmp.basic.VerticalScrollBar
import io.github.suqi8.coui.kmp.basic.glowScrollOffsetPx
import io.github.suqi8.coui.kmp.basic.rememberScrollBarAdapter
import io.github.suqi8.coui.kmp.blur.LayerBackdrop
import io.github.suqi8.coui.kmp.blur.TopAppBarGlow
import io.github.suqi8.coui.kmp.blur.layerBackdrop
import io.github.suqi8.coui.kmp.effect.LocalMaterialBackdrop
import io.github.suqi8.coui.kmp.effect.LocalPopupMaterialBlur
import io.github.suqi8.coui.kmp.icon.COUIIcons
import io.github.suqi8.coui.kmp.icon.extended.Back
import io.github.suqi8.coui.kmp.interfaces.ExperimentalScrollBarApi
import io.github.suqi8.coui.kmp.theme.COUITheme
import io.github.suqi8.coui.kmp.utils.overScrollVertical
import io.github.suqi8.coui.kmp.utils.rememberCOUIFlingBehavior
import io.github.suqi8.coui.kmp.utils.scrollEndHaptic

/**
 * COUI 页面骨架（来自官方 coui-app Skill 的 `CouiPage.kt`，按本项目包名落地）。
 *
 * 提供：[CouiPageScaffold]（任意内容）、[CouiPage]（懒加载列表页）、[isWideWindow]。
 * 顶栏的 COUI 17 模糊光晕、弹窗 / 菜单的页面 backdrop 桥接都在这里完成。
 */

/** 顶栏形态。 */
enum class CouiTopBarStyle {
    /** 可折叠大标题（宽屏时退化为固定小标题）。 */
    Large,

    /** 固定小标题。 */
    Small,

    /** ColorOS 设置首页形态：116dp 高、40sp 大标题、24dp / 18dp 边距。 */
    SettingsHome,
}

/** 页面内容需要的布局信息。实现结构相等，避免外层重组时触发活跃页无意义重排。 */
@Stable
data class CouiPageContentScope(
    val contentPadding: PaddingValues,
    val scrollBehavior: ScrollBehavior,
    val backdrop: LayerBackdrop?,
)

/** 页面列表统一使用的滚动修饰符：滚动边缘触感、COUI over-scroll、顶栏嵌套滚动。 */
fun Modifier.couiPageScroll(scope: CouiPageContentScope): Modifier = this
    .scrollEndHaptic()
    .overScrollVertical()
    .nestedScroll(scope.scrollBehavior.nestedScrollConnection)
    .fillMaxHeight()

/** 窗口是否宽到使用固定小标题：840dp，横屏时 600dp。 */
@Composable
fun isWideWindow(): Boolean {
    val size = LocalWindowInfo.current.containerSize
    return with(LocalDensity.current) {
        val wDp = size.width.toDp().value.toInt()
        val hDp = size.height.toDp().value.toInt()
        com.auramusic.wiki.classic.WindowLayoutMetrics.isWideWindow(wDp, hDp)
    }
}

@Composable
fun couiContentMaxWidth(): Dp {
    val size = LocalWindowInfo.current.containerSize
    val wDp = with(LocalDensity.current) { size.width.toDp().value.toInt() }
    val limit = com.auramusic.wiki.classic.WindowLayoutMetrics.contentMaxWidthDp(wDp)
    return if (limit > 0) limit.dp else Dp.Unspecified
}

@Composable
fun couiGridMaxWidth(): Dp {
    val size = LocalWindowInfo.current.containerSize
    val wDp = with(LocalDensity.current) { size.width.toDp().value.toInt() }
    val limit = com.auramusic.wiki.classic.WindowLayoutMetrics.gridMaxWidthDp(wDp)
    return if (limit > 0) limit.dp else Dp.Unspecified
}

@Composable
fun couiContributionColumns(): Int {
    val size = LocalWindowInfo.current.containerSize
    val wDp = with(LocalDensity.current) { size.width.toDp().value.toInt() }
    return com.auramusic.wiki.classic.WindowLayoutMetrics.contributionColumns(wDp)
}

@Composable
fun couiResponsiveSheetMaxWidth(): Dp {
    val size = LocalWindowInfo.current.containerSize
    val wDp = with(LocalDensity.current) { size.width.toDp().value.toInt() }
    val limit = com.auramusic.wiki.classic.WindowLayoutMetrics.sheetMaxWidthDp(wDp)
    return if (limit > 0) limit.dp else Dp.Unspecified
}

@Composable
fun couiUseNavigationRail(): Boolean {
    val size = LocalWindowInfo.current.containerSize
    return with(LocalDensity.current) {
        val wDp = size.width.toDp().value.toInt()
        val hDp = size.height.toDp().value.toInt()
        com.auramusic.wiki.classic.WindowLayoutMetrics.useNavigationRail(wDp, hDp)
    }
}

@Composable
fun couiUseTwoPane(): Boolean {
    val size = LocalWindowInfo.current.containerSize
    return with(LocalDensity.current) {
        val wDp = size.width.toDp().value.toInt()
        val hDp = size.height.toDp().value.toInt()
        com.auramusic.wiki.classic.WindowLayoutMetrics.useTwoPane(wDp, hDp)
    }
}

@Composable
fun couiUseTwoPaneSheet(): Boolean {
    val size = LocalWindowInfo.current.containerSize
    return with(LocalDensity.current) {
        val wDp = size.width.toDp().value.toInt()
        val hDp = size.height.toDp().value.toInt()
        com.auramusic.wiki.classic.WindowLayoutMetrics.useTwoPaneSheet(wDp, hDp)
    }
}

@Composable
fun couiTwoPaneSheetMaxWidth(): Dp {
    val size = LocalWindowInfo.current.containerSize
    val wDp = with(LocalDensity.current) { size.width.toDp().value.toInt() }
    return com.auramusic.wiki.classic.WindowLayoutMetrics.twoPaneSheetMaxWidthDp(wDp).dp
}

@Composable
fun couiTwoPaneLeftWidth(): Dp {
    val size = LocalWindowInfo.current.containerSize
    val wDp = with(LocalDensity.current) { size.width.toDp().value.toInt() }
    return com.auramusic.wiki.classic.WindowLayoutMetrics.twoPaneLeftWidthDp(wDp).dp
}

@Composable
fun couiWikiTwoPaneLeftWidth(containerWidthDp: Int = 0): Dp {
    val size = LocalWindowInfo.current.containerSize
    val winWDp = with(LocalDensity.current) { size.width.toDp().value.toInt() }
    val basis = if (containerWidthDp > 0) containerWidthDp else winWDp
    return com.auramusic.wiki.classic.WindowLayoutMetrics.wikiTwoPaneLeftWidthDp(basis).dp
}

@Composable
fun couiContribTwoPaneLeftWidth(containerWidthDp: Int = 0): Dp {
    val size = LocalWindowInfo.current.containerSize
    val winWDp = with(LocalDensity.current) { size.width.toDp().value.toInt() }
    val basis = if (containerWidthDp > 0) containerWidthDp else winWDp
    return com.auramusic.wiki.classic.WindowLayoutMetrics.contribTwoPaneLeftWidthDp(basis).dp
}

@Composable
fun couiTwoPaneSheetContentHeight(
    headerOverheadDp: Dp = 100.dp,
    bottomOverheadDp: Dp = 28.dp,
    tabletMaxDp: Dp = 460.dp,
): Dp {
    val size = LocalWindowInfo.current.containerSize
    val density = LocalDensity.current
    val winHDp = with(density) { size.height.toDp().value.toInt() }
    val winWDp = with(density) { size.width.toDp().value.toInt() }
    val compactLand = com.auramusic.wiki.classic.WindowLayoutMetrics.isCompactLandscape(winWDp, winHDp)
    return com.auramusic.wiki.classic.WindowLayoutMetrics.twoPaneSheetContentHeightDp(
        winHDp,
        headerOverheadDp.value.toInt(),
        bottomOverheadDp.value.toInt(),
        compactLand,
        tabletMaxDp.value.toInt(),
    ).dp
}

@Composable
fun couiAudioSheetLeftWeight(sheetWidthDp: Dp = Dp.Unspecified): Float {
    val size = LocalWindowInfo.current.containerSize
    val basis = if (sheetWidthDp != Dp.Unspecified) {
        sheetWidthDp.value.toInt()
    } else {
        with(LocalDensity.current) { size.width.toDp().value.toInt() }
    }
    return com.auramusic.wiki.classic.WindowLayoutMetrics.audioSheetLeftWeight(basis)
}

/**
 * 双栏设置/子页面通用容器：宽屏（`>= 720dp`）自动分拆左右两列独立滚动，
 * 且两列均联动 [CouiPageScaffold] 顶栏渐进模糊光晕；竖屏或窄分屏保持原单列 [CouiPage]。
 */
@Composable
fun CouiSettingsAdaptivePage(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String = "",
    onBack: (() -> Unit)? = null,
    topBarStyle: CouiTopBarStyle = CouiTopBarStyle.Large,
    maxWidth: Dp = 1140.dp,
    leftWeight: Float = 1f,
    rightWeight: Float = 1f,
    actions: @Composable RowScope.() -> Unit = {},
    snackbarHostState: SnackbarHostState? = null,
    overlays: @Composable () -> Unit = {},
    leftContent: LazyListScope.() -> Unit,
    rightContent: LazyListScope.() -> Unit,
) {
    val useTwoCol = couiUseTwoPane()
    val leftListState = rememberLazyListState()
    val rightListState = rememberLazyListState()
    if (useTwoCol) {
        CouiPageScaffold(
            title = title,
            modifier = modifier,
            subtitle = subtitle,
            onBack = onBack,
            topBarStyle = topBarStyle,
            wide = true,
            actions = actions,
            snackbarHostState = snackbarHostState,
            listState = leftListState,
            secondaryListState = rightListState,
        ) { scope ->
            Box(Modifier.fillMaxSize()) {
                Row(
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .widthIn(max = maxWidth)
                        .fillMaxSize(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    LazyColumn(
                        state = leftListState,
                        modifier = Modifier
                            .weight(leftWeight)
                            .fillMaxHeight()
                            .couiPageScroll(scope),
                        contentPadding = scope.contentPadding,
                        flingBehavior = rememberCOUIFlingBehavior(),
                    ) {
                        leftContent()
                        item(key = "coui_settings_left_tail") { Spacer(Modifier.height(24.dp)) }
                    }
                    LazyColumn(
                        state = rightListState,
                        modifier = Modifier
                            .weight(rightWeight)
                            .fillMaxHeight()
                            .couiPageScroll(scope),
                        contentPadding = scope.contentPadding,
                        flingBehavior = rememberCOUIFlingBehavior(),
                    ) {
                        rightContent()
                        item(key = "coui_settings_right_tail") { Spacer(Modifier.height(24.dp)) }
                    }
                }
                overlays()
            }
        }
    } else {
        CouiPage(
            title = title,
            modifier = modifier,
            subtitle = subtitle,
            onBack = onBack,
            topBarStyle = topBarStyle,
            wide = isWideWindow(),
            actions = actions,
            snackbarHostState = snackbarHostState,
            listState = leftListState,
            overlays = overlays,
        ) {
            leftContent()
            rightContent()
        }
    }
}

/**
 * COUI 页面：带 COUI 17 顶栏光晕、把整页记录进 [LocalPageBackdrop]（弹窗可模糊它），
 * 并给底栏 / FAB / 悬浮工具栏提供同一份材质 backdrop。
 */
@Composable
fun CouiPageScaffold(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String = "",
    onBack: (() -> Unit)? = null,
    topBarStyle: CouiTopBarStyle = CouiTopBarStyle.Large,
    wide: Boolean = false,
    consumeStartInset: Boolean = false,
    actions: @Composable RowScope.() -> Unit = {},
    topBarBottomContent: @Composable () -> Unit = {},
    topOverlay: @Composable (topInsetPx: () -> Int) -> Unit = {},
    topOverlayGlowHeightPx: (() -> Int)? = null,
    topBarContainer: @Composable (topBar: @Composable () -> Unit) -> Unit = { topBar -> topBar() },
    topBarSearchState: TopAppBarSearchState? = null,
    snackbarHostState: SnackbarHostState? = null,
    bottomBar: @Composable () -> Unit = {},
    floatingActionButton: @Composable () -> Unit = {},
    floatingActionButtonPosition: FabPosition = FabPosition.End,
    floatingToolbar: @Composable () -> Unit = {},
    floatingToolbarPosition: ToolbarPosition = ToolbarPosition.BottomCenter,
    scrollBehavior: ScrollBehavior = COUIScrollBehavior(),
    listState: LazyListState? = null,
    secondaryListState: LazyListState? = null,
    snackbarBottomClearance: () -> Dp = { 0.dp },
    registerFeedbackHost: Boolean = true,
    floatingOverlay: @Composable BoxScope.() -> Unit = {},
    content: @Composable (CouiPageContentScope) -> Unit,
) {
    val backdrop = rememberPageBackdrop()
    val materialBackdrop = rememberMaterialBackdropProvider(backdrop)
    val popupBlur = rememberPopupMaterialBlur(backdrop)
    var topBarHeightPx by remember { mutableIntStateOf(0) }
    var topOverlayHeightPx by remember { mutableIntStateOf(0) }
    var hostActiveSnackbars by remember { mutableIntStateOf(0) }
    val density = LocalDensity.current
    val scaffoldScope = rememberCoroutineScope()

    // r41 #3：任意带 snackbarHostState 的 COUI 页面（主壳层 + 全部设置/音频管理子页）
    // 自动向 Feedback 栈注册顶层宿主，退出时自动弹出，确保全场景 Snackbar 永远不被抽屉或底层窗口遮挡。
    if (snackbarHostState != null && registerFeedbackHost) {
        DisposableEffect(snackbarHostState) {
            val bridge = object : com.auramusic.wiki.classic.Feedback.Host {
                override fun show(text: String) {
                    scaffoldScope.launch {
                        hostActiveSnackbars++
                        try {
                            val latest = snackbarHostState.newestSnackbarData()
                            if (latest != null && latest.visuals.message != text) {
                                latest.dismiss()
                            }
                            snackbarHostState.showSnackbar(text)
                        } finally {
                            hostActiveSnackbars = (hostActiveSnackbars - 1).coerceAtLeast(0)
                        }
                    }
                }

                override fun dismiss() {
                    scaffoldScope.launch { snackbarHostState.newestSnackbarData()?.dismiss() }
                }
            }
            com.auramusic.wiki.classic.Feedback.attachHost(bridge)
            onDispose { com.auramusic.wiki.classic.Feedback.detachHost(bridge) }
        }
    }
    Scaffold(
        modifier = modifier,
        topBar = {
            Box(
                modifier = Modifier.onSizeChanged { size ->
                    if (size.height != topBarHeightPx) {
                        topBarHeightPx = size.height
                    }
                },
            ) {
                CompositionLocalProvider(
                    LocalPageBackdrop provides backdrop,
                    LocalMaterialBackdrop provides materialBackdrop,
                ) {
                    topBarContainer {
                        CouiPageTopBar(
                            title = title,
                            scrollBehavior = scrollBehavior,
                            backdrop = backdrop,
                            showGlow = false,
                            subtitle = subtitle,
                            onBack = onBack,
                            style = topBarStyle,
                            wide = wide,
                            consumeStartInset = consumeStartInset,
                            actions = actions,
                            searchState = topBarSearchState,
                            bottomContent = topBarBottomContent,
                        )
                    }
                }
            }
        },
        // 这些槽位在页面记录之外，因此它们的材质才能模糊页面。
        bottomBar = {
            CompositionLocalProvider(
                LocalPageBackdrop provides backdrop,
                LocalMaterialBackdrop provides materialBackdrop,
            ) { bottomBar() }
        },
        floatingActionButton = {
            CompositionLocalProvider(
                LocalPageBackdrop provides backdrop,
                LocalMaterialBackdrop provides materialBackdrop,
            ) { floatingActionButton() }
        },
        floatingActionButtonPosition = floatingActionButtonPosition,
        floatingToolbar = {
            CompositionLocalProvider(
                LocalPageBackdrop provides backdrop,
                LocalMaterialBackdrop provides materialBackdrop,
            ) { floatingToolbar() }
        },
        floatingToolbarPosition = floatingToolbarPosition,
        // r39：SnackbarHost 改由顶层非抢焦 Popup 承载（高于 OverlayBottomSheet / Dialog / 悬浮封面），
        // 彻底杜绝弹窗或抽屉打开时 Toast/Snackbar 被遮挡；无消息时不挂载 Popup，零开销。
        snackbarHost = {},
    ) { innerPadding ->
        val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
        val safeHorizontal = WindowInsets.displayCutout
            .union(WindowInsets.navigationBars)
            .only(if (consumeStartInset) WindowInsetsSides.End else WindowInsetsSides.Horizontal)
            .asPaddingValues()
        // 严禁在组合期读取 innerPadding.calculateTopPadding()，否则顶栏折叠每帧都会触发整页重组；
        // 改为仅在布局/光晕读取 lambda 内按需懒读。
        val topInsetProvider = remember(innerPadding, density) {
            {
                if (topBarHeightPx > 0) {
                    topBarHeightPx
                } else {
                    with(density) { innerPadding.calculateTopPadding().roundToPx() }
                }
            }
        }
        val compactLandscape = isCompactLandscape()
        val extraTopPadding = if (compactLandscape) 4.dp else 12.dp
        val padding = remember(innerPadding, navBottom, safeHorizontal, extraTopPadding) {
            PageContentPadding(innerPadding, navBottom, safeHorizontal, extraTopPadding)
        }
        val scope = remember(padding, scrollBehavior, backdrop) {
            CouiPageContentScope(padding, scrollBehavior, backdrop)
        }
        val focusManager = androidx.compose.ui.platform.LocalFocusManager.current
        Box(
            Modifier
                .fillMaxSize()
                .clearFocusOnBlankTap(focusManager),
        ) {
            // 层级 1：页面主体滚动内容（采集进 LayerBackdrop）
            Box(Modifier.fillMaxSize().then(if (backdrop != null) Modifier.layerBackdrop(backdrop) else Modifier)) {
                CompositionLocalProvider(
                    LocalPageBackdrop provides backdrop,
                    LocalPopupMaterialBlur provides popupBlur,
                ) {
                    content(scope)
                }
            }
            // 层级 2：唯一一体化 TopAppBarGlow（位于 layerBackdrop 之外，随 topBar + topOverlay 稳态延伸）
            if (backdrop != null) {
                UnifiedTopAppBarGlow(
                    backdrop = backdrop,
                    scrollBehavior = scrollBehavior,
                    listState = listState,
                    secondaryListState = secondaryListState,
                    activeTopPx = topInsetProvider,
                    overlayHeightPx = topOverlayGlowHeightPx ?: { topOverlayHeightPx },
                    modifier = Modifier.align(Alignment.TopCenter),
                )
            }
            // 层级 3：吸顶筛选栏等 topOverlay（位于 Scaffold 内容层内：高于滚动内容与统一模糊光晕、
            // 紧贴无光晕溢出且无分割线的 TopAppBar 底边，同时严格低于 Scaffold 内置的 popupHost，
            // 确保所有 OverlayBottomSheet / OverlayDialog / OverlayListPopup 与 Scrim 完整覆盖并拦截触摸）
            CompositionLocalProvider(
                LocalPageBackdrop provides backdrop,
                LocalMaterialBackdrop provides materialBackdrop,
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .then(
                            if (topOverlayGlowHeightPx == null) {
                                Modifier.onSizeChanged { size ->
                                    if (size.height != topOverlayHeightPx) {
                                        topOverlayHeightPx = size.height
                                    }
                                }
                            } else {
                                Modifier
                            },
                        ),
                ) {
                    topOverlay(topInsetProvider)
                }
            }
            // 层级 4：跨页悬浮浮层（如迷你播放悬浮球与壳层抽屉宿主）
            // 严格位于 layerBackdrop 之外、UnifiedTopAppBarGlow 与 topOverlay 之上，
            // 彻底杜绝悬浮球被顶栏渐进模糊误糊或钻到筛选标签栏之下，同时自然低于 Scaffold popupHost。
            CompositionLocalProvider(
                LocalPageBackdrop provides backdrop,
                LocalMaterialBackdrop provides materialBackdrop,
                LocalPopupMaterialBlur provides popupBlur,
            ) {
                floatingOverlay()
            }
        }
    }
    if (snackbarHostState != null) {
        TopPrioritySnackbarOverlay(
            snackbarHostState = snackbarHostState,
            bottomClearance = snackbarBottomClearance,
            externalActiveCount = hostActiveSnackbars,
        )
    }
}

private val snackbarEntriesField by lazy {
    runCatching {
        SnackbarHostState::class.java.declaredFields
            .firstOrNull { SnapshotStateList::class.java.isAssignableFrom(it.type) }
            ?.apply { isAccessible = true }
    }.getOrNull()
}

/**
 * 全场景顶层防遮挡 Snackbar 浮层（r41 #3 性能与混淆双保险版）：
 * - 按需挂载非抢焦 `Popup`：同时参考 `SnackbarHostState` 内部列表与外部活跃计数 [externalActiveCount]，
 *   仅在存在活跃消息或 420ms 原生弹簧退场窗口内才创建子窗口，无提示时零 `Popup`、零双窗口合成开销；
 * - 延迟读取 `bottomClearance()` 并在活跃期间叠算 `navigationBarsPadding()` + `imePadding()` + 弹簧避让，
 *   不引起外层页面与列表重组，同时稳居 `OverlayBottomSheet`、`OverlayDialog`、`topOverlay` 与悬浮封面之上。
 */
@Composable
internal fun TopPrioritySnackbarOverlay(
    snackbarHostState: SnackbarHostState,
    bottomClearance: () -> Dp = { 0.dp },
    externalActiveCount: Int = 0,
) {
    val entriesList = remember(snackbarHostState) {
        runCatching {
            snackbarEntriesField?.get(snackbarHostState) as? SnapshotStateList<*>
        }.getOrNull()
    }
    val hasActiveEntries by remember(entriesList, externalActiveCount) {
        derivedStateOf {
            externalActiveCount > 0 || (entriesList?.isNotEmpty() ?: true)
        }
    }
    var keepingForExit by remember { mutableStateOf(false) }
    LaunchedEffect(hasActiveEntries) {
        if (hasActiveEntries) {
            keepingForExit = true
        } else if (keepingForExit) {
            // 留足 COUI Snackbar 原生弹簧退场时长，退场完成后卸载 Popup 恢复零开销单窗口
            delay(420L)
            keepingForExit = false
        }
    }
    if (!hasActiveEntries && !keepingForExit) return

    val animatedClearance by animateDpAsState(
        targetValue = bottomClearance().coerceAtLeast(0.dp),
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioNoBouncy,
            stiffness = Spring.StiffnessMediumLow,
        ),
        label = "snackbarClearance",
    )
    Popup(
        alignment = Alignment.BottomCenter,
        properties = PopupProperties(
            focusable = false,
            dismissOnBackPress = false,
            dismissOnClickOutside = false,
            clippingEnabled = false,
        ),
    ) {
        SnackbarHost(
            state = snackbarHostState,
            modifier = Modifier
                .navigationBarsPadding()
                .imePadding()
                .padding(
                    start = 16.dp,
                    end = 16.dp,
                    top = 12.dp,
                    bottom = 12.dp + animatedClearance,
                ),
        )
    }
}

/**
 * 纯函数：把 `ScrollBehavior` 的嵌套滚动偏移与 `LazyListState` 的实际列表偏移合并。
 *
 * 解决通知定位跳转、A-Z 字母索引跳转、跨 Tab 切回等**程序化滚动**不经过 `NestedScrollConnection`
 * 导致 `glowScrollOffsetPx()` 归零、顶栏完全失去模糊的问题。
 */
internal fun effectiveTopBarGlowOffsetPx(
    behaviorOffsetPx: Float,
    firstVisibleItemIndex: Int,
    firstVisibleItemScrollOffsetPx: Int,
    fallbackThresholdPx: Float,
): Float {
    val safeBehavior = if (behaviorOffsetPx.isNaN()) 0f else behaviorOffsetPx.coerceAtLeast(0f)
    val listFallback = when {
        firstVisibleItemIndex > 0 -> fallbackThresholdPx.coerceAtLeast(1f)
        firstVisibleItemScrollOffsetPx > 0 -> firstVisibleItemScrollOffsetPx.toFloat()
        else -> 0f
    }
    return maxOf(safeBehavior, listFallback)
}

@Composable
private fun UnifiedTopAppBarGlow(
    backdrop: LayerBackdrop,
    scrollBehavior: ScrollBehavior,
    listState: LazyListState?,
    secondaryListState: LazyListState? = null,
    activeTopPx: () -> Int,
    overlayHeightPx: () -> Int,
    modifier: Modifier = Modifier,
) {
    val density = LocalDensity.current
    val themeColors = COUITheme.colorScheme
    val blurStrengthScale = LocalCouiBlurStrengthScale.current
    val topPx = activeTopPx()
    if (topPx <= 0) return
    val overlayPx = overlayHeightPx()
    // 严格只使用单层 COUI 2.1.0 原生 TopAppBarGlow（单调递减 ProgressiveBlur + 原生渐变），
    // 绝不外叠任何非单调遮罩层，且避免用 animateDpAsState 逐帧拉伸模糊容器高度（否则会在吸顶瞬间
    // 连续 24 帧反复重建 2.6MB Vulkan Blur RenderTarget 引发滚动掉帧）。
    val extraFeather = if (overlayPx > 0) {
        io.github.suqi8.coui.kmp.blur.TopAppBarGlowDefaults.ExtraHeight + 24.dp
    } else {
        io.github.suqi8.coui.kmp.blur.TopAppBarGlowDefaults.ExtraHeight
    }
    val targetTotalPx = topPx + overlayPx
    val glowHeightDp = with(density) { targetTotalPx.toDp() } + extraFeather
    val thresholdPx = with(density) {
        io.github.suqi8.coui.kmp.blur.TopAppBarGlowDefaults.AlphaScrollThreshold.toPx()
    }.coerceAtLeast(1f)
    // 使用 derivedStateOf 钳位到 [0, thresholdPx]，双栏任意一列滚过阈值即激活顶栏渐进模糊，
    // 彻底避免仅滚动右栏时右上角圆形按钮与正文发生无遮挡重叠，同时兼顾 120Hz 零开销。
    val listScrollFallbackPx by remember(listState, secondaryListState, thresholdPx) {
        derivedStateOf {
            fun offsetOf(state: LazyListState?): Float {
                if (state == null) return 0f
                return if (state.firstVisibleItemIndex > 0) {
                    thresholdPx
                } else {
                    state.firstVisibleItemScrollOffset.toFloat().coerceIn(0f, thresholdPx)
                }
            }
            maxOf(offsetOf(listState), offsetOf(secondaryListState))
        }
    }
    val effectiveScrollOffsetPx = effectiveTopBarGlowOffsetPx(
        behaviorOffsetPx = scrollBehavior.glowScrollOffsetPx(),
        firstVisibleItemIndex = if (listScrollFallbackPx >= thresholdPx) 1 else 0,
        firstVisibleItemScrollOffsetPx = listScrollFallbackPx.toInt(),
        fallbackThresholdPx = thresholdPx,
    )
    val scaledBlurRadiusPx = (
        io.github.suqi8.coui.kmp.blur.TopAppBarGlowDefaults.BlurRadiusPx * blurStrengthScale
        ).coerceAtLeast(4f)
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(glowHeightDp),
    ) {
        TopAppBarGlow(
            backdrop = backdrop,
            scrollOffsetPx = effectiveScrollOffsetPx,
            isDark = themeColors.isDark,
            baseColor = themeColors.backgroundWithCard,
            blurRadiusPx = scaledBlurRadiusPx,
            enabled = true,
        )
    }
}

/** 页面内容 padding：Scaffold 内边距 + 横屏刘海/侧边导航安全区 + 顶部呼吸留白（紧凑横屏收紧至 4dp）。 */
@Stable
private class PageContentPadding(
    private val innerPadding: PaddingValues,
    private val navBottom: Dp,
    private val safeHorizontal: PaddingValues,
    private val extraTop: Dp = 12.dp,
) : PaddingValues {
    override fun calculateLeftPadding(layoutDirection: LayoutDirection): Dp = max(
        innerPadding.calculateLeftPadding(layoutDirection),
        safeHorizontal.calculateLeftPadding(layoutDirection),
    )

    override fun calculateTopPadding(): Dp = innerPadding.calculateTopPadding() + extraTop

    override fun calculateRightPadding(layoutDirection: LayoutDirection): Dp = max(
        innerPadding.calculateRightPadding(layoutDirection),
        safeHorizontal.calculateRightPadding(layoutDirection),
    )

    override fun calculateBottomPadding(): Dp = max(innerPadding.calculateBottomPadding(), navBottom)
}

/** 当前窗口是否为紧凑高度横屏（如横持手机，高度 < 500dp 且宽度 >= 560dp）。 */
@Composable
fun isCompactLandscape(): Boolean {
    val density = LocalDensity.current
    val size = LocalWindowInfo.current.containerSize
    val w = with(density) { size.width.toDp().value.toInt() }
    val h = with(density) { size.height.toDp().value.toInt() }
    return com.auramusic.wiki.classic.WindowLayoutMetrics.isCompactLandscape(w, h)
}

/** 宽屏/平板下的内容居中限宽修饰符（与原版 MaxWidthLinearLayout 840dp 对齐）。 */
fun Modifier.couiWideContentWidth(maxWidth: Dp = 840.dp): Modifier =
    this.widthIn(max = maxWidth).fillMaxWidth()

/**
 * 在不触发组合期读取 `calculateTopPadding()` 的前提下为底部追加额外留白（例如悬浮底栏/分页器避让）。
 * 懒读取可避免折叠顶栏在滚动期间每帧触发整个页面 Composable 重组。
 */
@Composable
fun rememberExtraBottomPadding(base: PaddingValues, extraBottom: Dp): PaddingValues =
    remember(base, extraBottom) { ExtraBottomPadding(base, extraBottom) }

@Stable
private class ExtraBottomPadding(
    private val base: PaddingValues,
    private val extraBottom: Dp,
) : PaddingValues {
    override fun calculateLeftPadding(layoutDirection: LayoutDirection): Dp = base.calculateLeftPadding(layoutDirection)

    override fun calculateTopPadding(): Dp = base.calculateTopPadding()

    override fun calculateRightPadding(layoutDirection: LayoutDirection): Dp = base.calculateRightPadding(layoutDirection)

    override fun calculateBottomPadding(): Dp = base.calculateBottomPadding() + extraBottom
}

/**
 * 懒加载列表版 COUI 页面：带页面滚动行为与滚动条。
 *
 * @param overlays 页面内的弹窗与底部面板；放在列表旁边，避免懒加载项滚出屏幕时被销毁。
 */
@Composable
fun CouiPage(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String = "",
    onBack: (() -> Unit)? = null,
    topBarStyle: CouiTopBarStyle = CouiTopBarStyle.Large,
    wide: Boolean = false,
    actions: @Composable RowScope.() -> Unit = {},
    topBarBottomContent: @Composable () -> Unit = {},
    snackbarHostState: SnackbarHostState? = null,
    listState: LazyListState = rememberLazyListState(),
    overlays: @Composable () -> Unit = {},
    content: LazyListScope.() -> Unit,
) {
    CouiPageScaffold(
        title = title,
        modifier = modifier,
        subtitle = subtitle,
        onBack = onBack,
        topBarStyle = topBarStyle,
        wide = wide,
        actions = actions,
        topBarBottomContent = topBarBottomContent,
        snackbarHostState = snackbarHostState,
        listState = listState,
    ) { scope ->
        val contentMaxW = couiContentMaxWidth()
        Box(Modifier.fillMaxSize()) {
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .then(if (contentMaxW != Dp.Unspecified) Modifier.widthIn(max = contentMaxW) else Modifier)
                    .couiPageScroll(scope),
                contentPadding = scope.contentPadding,
                // COUI 列表用 SpringOverScroller 回弹，比 Compose 默认更「长」。
                flingBehavior = rememberCOUIFlingBehavior(),
            ) {
                content()
                item(key = "coui_page_tail") { Spacer(Modifier.height(32.dp)) }
            }
            VerticalScrollBar(
                adapter = rememberScrollBarAdapter(listState),
                modifier = Modifier.align(Alignment.CenterEnd).fillMaxHeight(),
                trackPadding = scope.contentPadding,
            )
            overlays()
        }
    }
}

/** 页面顶栏：页面被记录进 [backdrop] 时使用 COUI 17 的收敛光晕。 */
@Composable
fun CouiPageTopBar(
    title: String,
    scrollBehavior: ScrollBehavior,
    backdrop: LayerBackdrop?,
    modifier: Modifier = Modifier,
    showGlow: Boolean = true,
    subtitle: String = "",
    onBack: (() -> Unit)? = null,
    style: CouiTopBarStyle = CouiTopBarStyle.Large,
    wide: Boolean = false,
    consumeStartInset: Boolean = false,
    actions: @Composable RowScope.() -> Unit = {},
    searchState: TopAppBarSearchState? = null,
    bottomContent: @Composable () -> Unit = {},
) {
    val colors = COUITheme.colorScheme
    // 透明 + 光晕时隐藏分割线（与 COUI 17 一致）；没有光晕时保持实心顶栏。
    val barColor = if (backdrop != null) Color.Transparent else colors.backgroundWithCard
    val glow: (@Composable BoxScope.() -> Unit)? = if (backdrop != null && showGlow) {
        {
            TopAppBarGlow(
                backdrop = backdrop,
                scrollOffsetPx = scrollBehavior.glowScrollOffsetPx(),
                isDark = colors.isDark,
                baseColor = colors.backgroundWithCard,
                enabled = true,
            )
        }
    } else {
        null
    }
    // 关键：COUI TopAppBarLayout 会在整条顶栏根节点挂载 Modifier.draggable(Orientation.Vertical)，
    // 若把顶栏圆形 IconButton(material = true) 直接放进 TopAppBar 内部槽位，纵向拖动会被 TopAppBar
    // 消费并强行中止 IconButton 内部的 couiTouchMotion，导致顶栏圆钮只有水平形变位移。
    // 这里在 TopAppBar 内部仅用等宽占位留白保证标题正常省略，把真正的返回/操作圆钮放在同级上层
    // overlay Row（严格对齐 TopAppBarDefaults.CollapsedHeight / HorizontalPadding / ActionItemSpacing），
    // 让所有顶栏圆钮 100% 释放原生 materialPanel 全方向 2D 形变与位移，同时不干扰标题区下拉折叠。
    val density = LocalDensity.current
    val windowSize = LocalWindowInfo.current.containerSize
    val barHorizontalPadding = remember(windowSize, density) {
        with(density) {
            TopAppBarDefaults.horizontalPadding(
                barWidth = windowSize.width.toDp(),
                windowHeight = windowSize.height.toDp(),
            )
        }
    }
    var actionsWidthPx by remember { mutableIntStateOf(0) }
    val navPlaceholder: @Composable () -> Unit = {
        if (onBack != null) {
            Spacer(Modifier.size(40.dp))
        }
    }
    val actionsPlaceholder: @Composable RowScope.() -> Unit = {
        if (actionsWidthPx > 0) {
            Spacer(Modifier.width(with(density) { actionsWidthPx.toDp() }))
        }
    }
    val horizontalSafeInsets = WindowInsets.displayCutout
        .union(WindowInsets.navigationBars)
        .only(if (consumeStartInset) WindowInsetsSides.End else WindowInsetsSides.Horizontal)
    Box(
        modifier = modifier
            .fillMaxWidth()
            .windowInsetsPadding(horizontalSafeInsets),
    ) {
        if (style == CouiTopBarStyle.Small || wide) {
            SmallTopAppBar(
                title = title,
                subtitle = subtitle,
                color = barColor,
                scrollBehavior = scrollBehavior,
                // 显式关闭顶栏默认分割线：showGlow=false 时 TopAppBar 否则会在标题下方额外画一条 1px 横线
                showDivider = false,
                glow = glow,
                navigationIcon = navPlaceholder,
                actions = actionsPlaceholder,
                bottomContent = bottomContent,
            )
        } else {
            val home = style == CouiTopBarStyle.SettingsHome
            TopAppBar(
                title = title,
                subtitle = subtitle,
                color = barColor,
                scrollBehavior = scrollBehavior,
                showDivider = false,
                expandedHeight = if (home) 116.dp else TopAppBarDefaults.ExpandedHeight,
                largeTitleFontSize = if (home) 40.sp else TopAppBarDefaults.largeTitleFontSize(),
                titlePadding = if (home) 24.dp else Dp.Unspecified,
                largeTitleBottomMargin = if (home) 18.dp else Dp.Unspecified,
                glow = glow,
                navigationIcon = navPlaceholder,
                actions = actionsPlaceholder,
                searchState = searchState,
                bottomContent = bottomContent,
            )
        }
        // 上层无垂直拖拽抢占的操作行：承载返回圆钮与右侧全部圆钮（设置 / 消息 / 提交等）
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .height(TopAppBarDefaults.CollapsedHeight)
                .padding(horizontal = barHorizontalPadding),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (onBack != null) {
                IconButton(
                    onClick = onBack,
                    material = true,
                ) {
                    Icon(
                        imageVector = COUIIcons.Back,
                        contentDescription = stringResource(R.string.back),
                        tint = colors.labelPrimary,
                    )
                }
            }
            Spacer(Modifier.weight(1f))
            Row(
                modifier = Modifier.onSizeChanged { size ->
                    if (size.width != actionsWidthPx) actionsWidthPx = size.width
                },
                horizontalArrangement = Arrangement.spacedBy(TopAppBarDefaults.ActionItemSpacing),
                verticalAlignment = Alignment.CenterVertically,
                content = actions,
            )
        }
    }
}
