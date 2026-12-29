package com.auramusic.wiki.classic

import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector4D
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties

/**
 * Round 3 正式分享工坊（Poster Morph 舞台 + 视觉模块目录 + 宽画幅 Bento + SharedTransition 作品画廊）。
 *
 * 独立模块化文件，避免继续膨胀 AnnualReportStoryScreen.kt：
 * - 单一权威组图页码（1 / N），退出可返回原故事页而不重置任何分享配置；
 * - 预览态 / 停靠编辑态 / 全屏预览三态丝滑弹簧过渡，编辑时海报始终可见；
 * - 实时预览与离线 PNG 100% 共用 AnnualCanvasRenderer.drawShareCard 逻辑坐标与等比缩放。
 */
@Composable
internal fun AnnualShareStudioV3(
    snapshot: AnnualReportSnapshot,
    theme: StoryVisualTheme,
    basePalette: AnnualShareCardPalette,
    options: AnnualShareOptions,
    layoutSpec: AnnualShareCardLayoutEngine.MultiCardLayoutSpec,
    canUndo: Boolean = false,
    canRedo: Boolean = false,
    onUndo: () -> Unit = {},
    onRedo: () -> Unit = {},
    onResetLayout: () -> Unit = {},
    onUpdateProportions: (AnnualShareCardLayoutEngine.LayoutProportions) -> Unit = {},
    motionEnabled: Boolean,
    exporting: Boolean,
    exportingCsv: Boolean,
    exportError: String?,
    onBackToStory: () -> Unit,
    onClose: () -> Unit,
    onSelectFormat: (AnnualShareCardFormat) -> Unit,
    onSelectTheme: (AnnualShareTheme) -> Unit,
    onSelectPage: (Int) -> Unit,
    onToggleShareBlock: (AnnualShareBlockId) -> Unit,
    onUpdateWorkWallConfig: (AnnualWorkWallEngine.WallConfig) -> Unit,
    onSelectLayoutPreset: (AnnualShareCardLayoutEngine.LayoutPreset) -> Unit,
    onUpdateCustomLayout: (
        List<AnnualShareBlockId>,
        Map<AnnualShareBlockId, AnnualShareCardLayoutEngine.BlockSpan>,
        AnnualShareCardLayoutEngine.LayoutProportions,
        AnnualShareBlockId?,
    ) -> Unit,
    onToggleIncludeNickname: (Boolean) -> Unit,
    onRequestShare: () -> Unit,
    onRequestSave: () -> Unit,
    onExportCsv: () -> Unit,
    onRetryExport: () -> Unit,
    onRegenerate: () -> Unit,
) {
    val view = LocalView.current

    // 异步加载真实封面与艺人头像，与离线 PNG 100% 同源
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

    // 状态持久性：切 Tab / 收起展开 / 打开画廊均保留当前状态
    var activeInspectorTab by rememberSaveable { mutableStateOf<String?>(null) }
    var isFullscreen by rememberSaveable { mutableStateOf(false) }
    var showGalleryOverview by rememberSaveable { mutableStateOf(false) }
    var showWorkWallPicker by rememberSaveable { mutableStateOf(false) }
    var showRejectionMethodology by rememberSaveable { mutableStateOf(false) }
    var savedWallFilterIdx by rememberSaveable { mutableStateOf(0) }
    var editMode by rememberSaveable { mutableStateOf(ShareStudioEditMode.BASIC) }
    var selectedBlockId by remember { mutableStateOf<AnnualShareBlockId?>(null) }
    // Round 6：单一权威拖拽事务状态（正式布局与候选预览严格隔离，拖动期冻结正式分页）
    var activeDragTx by remember { mutableStateOf<DragTransaction?>(null) }
    var dragTxSeq by remember { mutableStateOf(0L) }
    var dragEdgeSwitchCooldown by remember { mutableStateOf(false) }
    val dragEdgeProgressAnim = remember { Animatable(0f) }
    var lastDragFingerDesignPos by remember { mutableStateOf<Offset?>(null) }
    var pendingDropAnimRect by remember { mutableStateOf<Pair<AnnualShareBlockId, Rect>?>(null) }
    var draggingBlockPreviewBmp by remember { mutableStateOf<Bitmap?>(null) }
    var dragPreviewBmpKey by remember { mutableStateOf("") }
    var isRollingBackDrag by remember { mutableStateOf(false) }
    val dragOffsetAnim = remember { Animatable(Offset.Zero, Offset.VectorConverter) }
    var constraintNotice by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(constraintNotice) {
        if (constraintNotice != null) {
            kotlinx.coroutines.delay(2200L)
            constraintNotice = null
        }
    }
    // 边缘调节连续拖拽态（锁定显式行拓扑与冻结分页，松手单次提交撤销，杜绝调边期间页数 3↔4 闪烁跳页）
    var liveDragProportions by remember { mutableStateOf<AnnualShareCardLayoutEngine.LayoutProportions?>(null) }
    var resizingFrozenSpec by remember { mutableStateOf<AnnualShareCardLayoutEngine.MultiCardLayoutSpec?>(null) }
    var resizingFrozenPageIdx by remember { mutableStateOf(0) }
    var activeResizingDivider by remember { mutableStateOf<AnnualShareCardLayoutEngine.SharedDividerEdge?>(null) }
    var activeDividerSnapAnchor by remember { mutableStateOf<Float?>(null) }
    var activeDividerLiveRatio by remember { mutableStateOf<Float?>(null) }
    val dividerOvershootAnim = remember { Animatable(0f) }
    val studioScope = rememberCoroutineScope()
    val workWallGridState = rememberLazyGridState()
    val overviewGridState = rememberLazyGridState()

    val effectiveOptions = remember(options, liveDragProportions) {
        val transient = liveDragProportions
        if (transient != null) options.copy(layoutProportions = transient) else options
    }
    val effectiveLayoutSpec = remember(
        snapshot,
        effectiveOptions,
        layoutSpec,
        liveDragProportions,
        resizingFrozenSpec,
        resizingFrozenPageIdx,
    ) {
        val frozen = resizingFrozenSpec
        if (liveDragProportions != null && frozen != null && frozen.pages.isNotEmpty()) {
            val targetIdx = resizingFrozenPageIdx.coerceIn(0, frozen.pages.lastIndex)
            val frozenPage = frozen.pages[targetIdx]
            val pageBlockSet = frozenPage.blocks.map { it.blockId }.toSet()
            val mappedRows = effectiveOptions.layoutProportions.explicitRows
                .map { r -> r.filter { it in pageBlockSet } }
                .filter { it.isNotEmpty() }
            val mappedSet = mappedRows.flatten().toSet()
            val missingFromRows = frozenPage.blocks
                .map { it.blockId }
                .filter { it !in mappedSet }
            val pageRows = if (missingFromRows.isEmpty()) {
                mappedRows
            } else {
                mappedRows + missingFromRows.map { listOf(it) }
            }
            val pageIds = pageRows.flatten().ifEmpty { frozenPage.blocks.map { it.blockId } }
            val updatedPage = AnnualShareCardLayoutEngine.layoutSinglePageCandidate(
                snapshot = snapshot,
                options = effectiveOptions,
                targetPageIndex = targetIdx,
                frozenPageCount = frozen.pages.size,
                pageBlockIds = pageIds,
                pageExplicitRows = pageRows,
                stablePageKey = frozenPage.pageKey,
            )
            val patchedPages = frozen.pages.toMutableList().apply { this[targetIdx] = updatedPage }
            frozen.copy(pages = patchedPages)
        } else if (liveDragProportions != null) {
            AnnualShareCardLayoutEngine.layout(snapshot, effectiveOptions)
        } else {
            layoutSpec
        }
    }
    val allCurrentRows = remember(effectiveLayoutSpec) {
        AnnualShareCardLayoutEngine.extractAllRowGroups(effectiveLayoutSpec)
    }
    val allCurrentWidths = remember(effectiveLayoutSpec) {
        effectiveLayoutSpec.pages.flatMap { it.blocks }.associate { it.blockId to it.widthFraction }
    }

    val isEditing = activeInspectorTab != null && !isFullscreen && !showGalleryOverview

    // Round 4/5/6：分层系统返回，与「完成 / 收起 / 取消拖拽事务」完全一致
    val hasStudioLocalBack = showWorkWallPicker ||
        showRejectionMethodology ||
        isFullscreen ||
        showGalleryOverview ||
        activeResizingDivider != null ||
        activeDragTx != null ||
        selectedBlockId != null ||
        editMode == ShareStudioEditMode.ADVANCED ||
        activeInspectorTab != null
    BackHandler(enabled = hasStudioLocalBack) {
        when {
            showWorkWallPicker -> showWorkWallPicker = false
            showRejectionMethodology -> showRejectionMethodology = false
            isFullscreen -> isFullscreen = false
            showGalleryOverview -> showGalleryOverview = false
            activeResizingDivider != null -> {
                activeResizingDivider = null
                liveDragProportions = null
                resizingFrozenSpec = null
                activeDividerSnapAnchor = null
                activeDividerLiveRatio = null
            }
            activeDragTx != null -> {
                activeDragTx = null
                lastDragFingerDesignPos = null
                draggingBlockPreviewBmp = null
                dragPreviewBmpKey = ""
                dragEdgeSwitchCooldown = false
                isRollingBackDrag = false
                studioScope.launch {
                    dragOffsetAnim.snapTo(Offset.Zero)
                    dragEdgeProgressAnim.snapTo(0f)
                }
            }
            selectedBlockId != null -> selectedBlockId = null
            editMode == ShareStudioEditMode.ADVANCED -> editMode = ShareStudioEditMode.BASIC
            activeInspectorTab != null -> activeInspectorTab = null
        }
    }
    val availableFormats = remember(snapshot.totalContributions, snapshot.works.hasNotableWorks) {
        buildList {
            add(AnnualShareCardFormat.STORY_9_16)
            add(AnnualShareCardFormat.SQUARE_1_1)
            if (snapshot.totalContributions > 0) add(AnnualShareCardFormat.HEATMAP_4_5)
            add(AnnualShareCardFormat.LANDSCAPE_3_2)
            add(AnnualShareCardFormat.LANDSCAPE_16_9)
            if (snapshot.works.hasNotableWorks) add(AnnualShareCardFormat.WORKS_9_16)
        }
    }
    val activeBlocksSet = remember(effectiveLayoutSpec) { effectiveLayoutSpec.resolvedBlocks.toSet() }
    val visibleWorksCount = remember(snapshot.works.worksWall, options.workWallConfig.excludedKeys) {
        snapshot.works.worksWall.count { it.key !in options.workWallConfig.excludedKeys }
    }
    val pageCount = effectiveLayoutSpec.pages.size.coerceAtLeast(1)
    val safePageIndex = options.pageIndex.coerceIn(0, pageCount - 1)
    val activePageLayout = effectiveLayoutSpec.pages.getOrNull(safePageIndex)
    val selectedBlockOnActivePage = remember(selectedBlockId, activePageLayout, isFullscreen, showGalleryOverview, isEditing) {
        if (isFullscreen || showGalleryOverview || isEditing) {
            null
        } else {
            selectedBlockId?.let { id -> activePageLayout?.blocks?.firstOrNull { it.blockId == id } }
        }
    }
    LaunchedEffect(isFullscreen, showGalleryOverview, isEditing) {
        if (isFullscreen || showGalleryOverview || isEditing) {
            selectedBlockId = null
            activeDragTx = null
            lastDragFingerDesignPos = null
            pendingDropAnimRect = null
            draggingBlockPreviewBmp = null
            dragPreviewBmpKey = ""
            dragEdgeSwitchCooldown = false
            isRollingBackDrag = false
            dragOffsetAnim.snapTo(Offset.Zero)
            dragEdgeProgressAnim.snapTo(0f)
            activeResizingDivider = null
            liveDragProportions = null
            resizingFrozenSpec = null
            activeDividerSnapAnchor = null
            activeDividerLiveRatio = null
        }
    }
    LaunchedEffect(options.format) {
        selectedBlockId = null
        activeDragTx = null
        lastDragFingerDesignPos = null
        pendingDropAnimRect = null
        draggingBlockPreviewBmp = null
        dragPreviewBmpKey = ""
        dragEdgeSwitchCooldown = false
        isRollingBackDrag = false
        dragOffsetAnim.snapTo(Offset.Zero)
        dragEdgeProgressAnim.snapTo(0f)
        activeResizingDivider = null
        liveDragProportions = null
        resizingFrozenSpec = null
        activeDividerSnapAnchor = null
        activeDividerLiveRatio = null
    }
    // 切页或重分页后若选中模块已不在当前页（非拖拽态），自动清除跨页幽灵选中，避免选中框无响应
    LaunchedEffect(safePageIndex, activePageLayout, activeDragTx, activeResizingDivider) {
        val sel = selectedBlockId
        if (sel != null && activeDragTx == null && activeResizingDivider == null && activePageLayout != null) {
            if (activePageLayout.blocks.none { it.blockId == sel }) {
                selectedBlockId = null
            }
        }
    }
    // Round 6：跨页边缘悬停自动切页（带线性进度指示 + 单次切换后冷却锁，切页后立即以当前手指位置评估新页候选落位）
    val txEdgeDir = activeDragTx?.edgeHoverDirection ?: 0
    val txActivePreviewKey = activeDragTx?.activePreviewPageKey
    LaunchedEffect(activeDragTx?.transactionId, txEdgeDir, txActivePreviewKey, dragEdgeSwitchCooldown) {
        val tx = activeDragTx
        if (tx == null || txEdgeDir == 0 || tx.committedPageCount <= 1 || dragEdgeSwitchCooldown || isRollingBackDrag) {
            dragEdgeProgressAnim.snapTo(0f)
            return@LaunchedEffect
        }
        val targetIdx = (tx.activePreviewPageIndex + txEdgeDir).coerceIn(0, tx.committedPageCount - 1)
        if (targetIdx == tx.activePreviewPageIndex) {
            dragEdgeProgressAnim.snapTo(0f)
            return@LaunchedEffect
        }
        dragEdgeProgressAnim.snapTo(0f)
        dragEdgeProgressAnim.animateTo(
            targetValue = 1f,
            animationSpec = tween(durationMillis = 680, easing = FastOutSlowInEasing),
        )
        val latest = activeDragTx
        if (latest != null && latest.transactionId == tx.transactionId && latest.edgeHoverDirection == txEdgeDir && !isRollingBackDrag) {
            HapticsManager.tap(view)
            dragEdgeSwitchCooldown = true
            dragEdgeProgressAnim.snapTo(0f)
            val switched = DragTransactionEngine.switchPreviewPage(latest, txEdgeDir)
            val fingerDesign = lastDragFingerDesignPos
            val evaluatedOnNewPage = if (fingerDesign != null) {
                val newEvalPage = switched.activePreviewCommittedPage
                val clampedX = if (newEvalPage != null) {
                    fingerDesign.x.coerceIn(newEvalPage.margin, newEvalPage.designWidth - newEvalPage.margin)
                } else {
                    fingerDesign.x
                }
                val maxCols = if (options.format.isLandscape) 4 else 3
                DragTransactionEngine.evaluatePointer(
                    tx = switched,
                    rawDesignX = clampedX,
                    rawDesignY = fingerDesign.y,
                    snapshot = snapshot,
                    baseOptions = effectiveOptions,
                    maxCols = maxCols,
                )
            } else {
                switched
            }
            activeDragTx = evaluatedOnNewPage
        }
    }
    val hasCustomLayout = options.blockOrder.isNotEmpty() ||
        options.blockSpanOverrides.isNotEmpty() ||
        !options.layoutProportions.isEmpty ||
        options.layoutPreset != AnnualShareCardLayoutEngine.LayoutPreset.EDITORIAL
    val currentResolvedOrder = remember(allCurrentRows, effectiveLayoutSpec.resolvedBlocks) {
        val visual = allCurrentRows.flatten().distinct()
        if (visual.isNotEmpty()) visual else effectiveLayoutSpec.resolvedBlocks
    }
    val currentStudioSnapshot = remember(options) {
        ShareStudioConfigSnapshot(
            selectedBlocks = options.selectedBlocks,
            blockOrder = options.blockOrder,
            blockSpanOverrides = options.blockSpanOverrides,
            layoutPreset = options.layoutPreset,
            workWallConfig = options.workWallConfig,
            layoutProportions = options.layoutProportions,
        )
    }
    val moveBlockInOrder: (AnnualShareBlockId, Int) -> Unit = { targetId, delta ->
        val idx = currentResolvedOrder.indexOf(targetId)
        val nextIdx = idx + delta
        if (idx >= 0 && nextIdx in currentResolvedOrder.indices) {
            val nextSnap = AnnualShareStudioReducer.moveBlock(
                snapshot = currentStudioSnapshot,
                resolvedOrder = currentResolvedOrder,
                targetId = targetId,
                delta = delta,
                currentRows = allCurrentRows,
                currentWidths = allCurrentWidths,
            )
            onUpdateCustomLayout(nextSnap.blockOrder, nextSnap.blockSpanOverrides, nextSnap.layoutProportions, targetId)
        }
    }
    val updateBlockSpan: (AnnualShareBlockId, AnnualShareCardLayoutEngine.BlockSpan) -> Unit = { targetId, nextSpan ->
        val reason = if (nextSpan != AnnualShareCardLayoutEngine.BlockSpan.AUTO) {
            AnnualShareCardLayoutEngine.widthConstraintReason(targetId, nextSpan.fraction)
        } else {
            null
        }
        if (reason != null) {
            constraintNotice = reason
        } else {
            val nextSnap = AnnualShareStudioReducer.applyBlockSpan(
                snapshot = currentStudioSnapshot,
                blockId = targetId,
                span = nextSpan,
                currentRows = allCurrentRows,
                currentWidths = allCurrentWidths,
            )
            onUpdateCustomLayout(nextSnap.blockOrder, nextSnap.blockSpanOverrides, nextSnap.layoutProportions, targetId)
        }
    }
    val posterPagerState = rememberPagerState(
        initialPage = safePageIndex,
        pageCount = { pageCount },
    )
    var programmaticTargetPage by remember { mutableStateOf<Int?>(null) }
    var suppressNextPageScrollAnim by remember { mutableStateOf(false) }
    LaunchedEffect(safePageIndex, pageCount, showGalleryOverview) {
        if (showGalleryOverview) return@LaunchedEffect
        if (posterPagerState.currentPage != safePageIndex && safePageIndex < pageCount) {
            programmaticTargetPage = safePageIndex
            val skipAnim = suppressNextPageScrollAnim
            suppressNextPageScrollAnim = false
            try {
                if (motionEnabled && !skipAnim) {
                    posterPagerState.animateScrollToPage(safePageIndex)
                } else {
                    posterPagerState.scrollToPage(safePageIndex)
                }
            } finally {
                programmaticTargetPage = null
            }
        } else if (suppressNextPageScrollAnim) {
            suppressNextPageScrollAnim = false
        }
    }
    LaunchedEffect(posterPagerState.settledPage) {
        if (showGalleryOverview || programmaticTargetPage != null) return@LaunchedEffect
        val settled = posterPagerState.settledPage.coerceIn(0, pageCount - 1)
        if (settled != options.pageIndex) {
            onSelectPage(settled)
        }
    }

    val sheetSurface = if (theme.isDark) Color(0xFF151A22) else Color.White
    val tileSurface = if (theme.isDark) Color(0xFF1E2530) else Color(0xFFF3F5F9)
    val subtleBorder = if (theme.isDark) Color.White.copy(alpha = 0.08f) else Color.Black.copy(alpha = 0.07f)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 14.dp, vertical = 4.dp),
    ) {
        // 单一紧凑顶栏（44dp，彻底消除双顶栏，释放约 88dp 给海报舞台）
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(44.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.weight(1f),
            ) {
                Text(
                    text = "‹ 返回",
                    style = MaterialTheme.typography.labelMedium,
                    color = theme.primary,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(theme.primary.copy(alpha = if (theme.isDark) 0.16f else 0.11f))
                        .clickable {
                            HapticsManager.tap(view)
                            onBackToStory()
                        }
                        .padding(horizontal = 11.dp, vertical = 5.dp),
                )
                Column(modifier = Modifier.weight(1f)) {
                    val txBar = activeDragTx
                    val topBarTitle = when {
                        txBar != null && txBar.isCrossPage ->
                            "来源 ${txBar.sourcePageIndex + 1}/${txBar.committedPageCount} → 目标 ${txBar.activePreviewPageIndex + 1}/${txBar.committedPageCount}"
                        txBar != null ->
                            "移动 ${txBar.sourceModuleId.label} · ${txBar.activePreviewPageIndex + 1}/${txBar.committedPageCount}"
                        pageCount > 1 ->
                            "分享工坊 · ${safePageIndex + 1}/$pageCount"
                        else ->
                            "${snapshot.year} 分享工坊"
                    }
                    val topBarSubtitle: String
                    val topBarSubColor: Color
                    if (txBar != null) {
                        val candFrac = txBar.candidateWidthFraction
                        val widthNote = candFrac?.let { " · ${(it * 100f).toInt()}%" }.orEmpty()
                        when (txBar.dragStatus) {
                            DragStatus.EDGE_HOVERING -> {
                                val nextP = (txBar.activePreviewPageIndex + txBar.edgeHoverDirection).coerceIn(0, txBar.committedPageCount - 1) + 1
                                topBarSubtitle = "边缘悬停 · 即将切换至第 $nextP 页"
                                topBarSubColor = theme.primary
                            }
                            DragStatus.VALID_TARGET -> {
                                topBarSubtitle = "${txBar.candidateTarget?.statusLabel.orEmpty()}$widthNote"
                                topBarSubColor = theme.primary
                            }
                            DragStatus.INVALID_TARGET -> {
                                topBarSubtitle = txBar.candidateTarget?.invalidReason ?: "当前位置不可放置，松手返回原位"
                                topBarSubColor = Color(0xFFE05246)
                            }
                            else -> {
                                topBarSubtitle = if (txBar.committedPageCount > 1) {
                                    "拖至目标位置松手 · 靠左右边缘可跨页"
                                } else {
                                    "拖至目标位置松手放置"
                                }
                                topBarSubColor = theme.onMuted
                            }
                        }
                    } else {
                        topBarSubtitle = "${options.format.label} · ${options.layoutPreset.label}"
                        topBarSubColor = theme.onMuted
                    }
                    Text(
                        text = topBarTitle,
                        style = MaterialTheme.typography.titleSmall,
                        color = if (txBar != null) theme.primary else theme.onBackground,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = topBarSubtitle,
                        fontSize = 11.sp,
                        color = topBarSubColor,
                        fontWeight = if (txBar != null) FontWeight.Medium else FontWeight.Normal,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (pageCount > 1 && !isFullscreen) {
                    StudioSmallActionPill(
                        label = if (showGalleryOverview) "返回单张" else "总览($pageCount)",
                        highlighted = showGalleryOverview,
                        primaryColor = theme.primary,
                        onBackground = theme.onBackground,
                        borderColor = subtleBorder,
                        isDark = theme.isDark,
                        onClick = {
                            val nextOverview = !showGalleryOverview
                            showGalleryOverview = nextOverview
                            if (nextOverview) {
                                activeInspectorTab = null
                            }
                        },
                    )
                }
                StudioSmallActionPill(
                    label = if (isFullscreen) "退出全屏" else "全屏",
                    highlighted = isFullscreen,
                    primaryColor = theme.primary,
                    onBackground = theme.onBackground,
                    borderColor = subtleBorder,
                    isDark = theme.isDark,
                    onClick = {
                        isFullscreen = !isFullscreen
                        if (isFullscreen) showGalleryOverview = false
                    },
                )
                Box(
                    modifier = Modifier
                        .size(30.dp)
                        .clip(CircleShape)
                        .background(if (theme.isDark) Color.White.copy(alpha = 0.08f) else Color.Black.copy(alpha = 0.06f))
                        .clickable {
                            HapticsManager.tap(view)
                            onClose()
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = "×",
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                        color = theme.onBackground,
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(6.dp))

        // 纯净哑光海报舞台：零拉伸比例切换 + 柔和物理投影 + 多卡左右滑动（点击四周空白区可退出选中态）
        BoxWithConstraints(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .clickable(
                    enabled = selectedBlockId != null && activeDragTx == null && activeResizingDivider == null && !isFullscreen && !showGalleryOverview,
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                ) {
                    selectedBlockId = null
                },
            contentAlignment = Alignment.Center,
        ) {
            val targetAspect = options.format.widthPx.toFloat() / options.format.heightPx.toFloat()
            val dotsReserveH = if (pageCount > 1 && !showGalleryOverview && !isFullscreen) 24.dp else 4.dp
            val directHudReserveH = when {
                isFullscreen || showGalleryOverview || isEditing -> 0.dp
                selectedBlockOnActivePage != null -> 114.dp
                else -> 40.dp
            }
            val availPosterH = (maxHeight - dotsReserveH - directHudReserveH - 8.dp).coerceAtLeast(130.dp)
            val availPosterW = (maxWidth - 12.dp).coerceAtLeast(130.dp)
            val fitWByH = availPosterH * targetAspect
            val maxDesiredW = when {
                isFullscreen -> availPosterW
                options.format.isLandscape -> availPosterW
                options.format == AnnualShareCardFormat.SQUARE_1_1 -> availPosterW * 0.96f
                options.format == AnnualShareCardFormat.HEATMAP_4_5 -> availPosterW * 0.94f
                else -> availPosterW * 0.92f
            }
            val exactTargetW = minOf(maxDesiredW, fitWByH, availPosterW).coerceAtLeast(100.dp)
            val exactTargetH = (exactTargetW / targetAspect).coerceAtMost(availPosterH)

            val animW by animateDpAsState(
                targetValue = exactTargetW,
                animationSpec = AnnualStudioMotion.dockSpringDp(motionEnabled),
                label = "v3PosterStageW",
            )
            val animH by animateDpAsState(
                targetValue = exactTargetH,
                animationSpec = AnnualStudioMotion.dockSpringDp(motionEnabled),
                label = "v3PosterStageH",
            )

            AnimatedContent(
                targetState = showGalleryOverview && pageCount > 1,
                modifier = Modifier.fillMaxSize(),
                transitionSpec = {
                    if (motionEnabled) {
                        (fadeIn(tween(220)) + scaleIn(tween(220), initialScale = 0.96f)) togetherWith
                            (fadeOut(tween(160)) + scaleOut(tween(160), targetScale = 0.96f))
                    } else {
                        fadeIn(tween(0)) togetherWith fadeOut(tween(0))
                    }
                },
                label = "v3SingleVsOverview",
            ) { isOverviewMode ->
                if (isOverviewMode) {
                    val gridCols = if (options.format.isLandscape) 1 else 2
                    LazyVerticalGrid(
                        columns = GridCells.Fixed(gridCols),
                        state = overviewGridState,
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 4.dp, vertical = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        items(
                            items = layoutSpec.pages.indices.toList(),
                            key = { idx -> layoutSpec.pages.getOrNull(idx)?.pageKey ?: "p_$idx" },
                        ) { idx ->
                            val isCur = safePageIndex == idx
                            val cardShape = RoundedCornerShape(14.dp)
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable(
                                        interactionSource = remember { MutableInteractionSource() },
                                        indication = null,
                                    ) {
                                        HapticsManager.tap(view)
                                        onSelectPage(idx)
                                        showGalleryOverview = false
                                    }
                                    .padding(4.dp),
                            ) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .aspectRatio(targetAspect)
                                        .shadow(
                                            elevation = if (isCur) 12.dp else 5.dp,
                                            shape = cardShape,
                                            clip = false,
                                        )
                                        .background(Color(basePalette.backgroundArgb), cardShape)
                                        .clip(cardShape)
                                        .border(
                                            width = if (isCur) 2.dp else 0.75.dp,
                                            color = if (isCur) theme.primary else subtleBorder,
                                            shape = cardShape,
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
                                    text = "第 ${idx + 1} / $pageCount 张",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (isCur) theme.primary else theme.onMuted,
                                    fontWeight = if (isCur) FontWeight.Bold else FontWeight.Normal,
                                )
                            }
                        }
                    }
                } else {
                    Column(
                        modifier = Modifier.fillMaxSize(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                    ) {
                    val posterShape = RoundedCornerShape(18.dp)
                    val density = LocalDensity.current
                    val renderPoster: @Composable (Int) -> Unit = { pageIdx ->
                        val pageLayoutForIdx = effectiveLayoutSpec.pages.getOrNull(pageIdx)
                        val selectedOnThisPage = if (pageIdx == safePageIndex) selectedBlockOnActivePage else null
                        Box(
                            modifier = Modifier
                                .size(width = animW, height = animH)
                                .shadow(
                                    elevation = if (theme.isDark) 18.dp else 12.dp,
                                    shape = posterShape,
                                    clip = false,
                                    ambientColor = Color.Black.copy(alpha = 0.22f),
                                    spotColor = Color.Black.copy(alpha = 0.28f),
                                )
                                .background(Color(basePalette.backgroundArgb), posterShape)
                                .clip(posterShape)
                                .border(0.75.dp, subtleBorder, posterShape)
                                .semantics {
                                    contentDescription =
                                        "${options.format.label}实时预览，主题 ${options.theme.label}，版式 ${options.layoutPreset.label}，第 ${pageIdx + 1} 共 $pageCount 张"
                                },
                            contentAlignment = Alignment.Center,
                        ) {
                            // 严格按目标画幅比例绘制 Canvas，杜绝弹簧过渡中文字与图表被压扁/拉伸
                            AnimatedContent(
                                targetState = options.format,
                                transitionSpec = {
                                    fadeIn(tween(if (motionEnabled) 180 else 0)) togetherWith
                                        fadeOut(tween(if (motionEnabled) 140 else 0))
                                },
                                label = "v3ZeroStretchPoster",
                            ) { fmt ->
                                val exactAspect = fmt.widthPx.toFloat() / fmt.heightPx.toFloat()
                                val latestPageLayout by rememberUpdatedState(pageLayoutForIdx)
                                val latestEffectiveLayoutSpec by rememberUpdatedState(effectiveLayoutSpec)
                                val latestIsFullscreen by rememberUpdatedState(isFullscreen)
                                val latestIsEditing by rememberUpdatedState(isEditing)
                                val latestEditMode by rememberUpdatedState(editMode)
                                val latestSelectedBlockId by rememberUpdatedState(selectedBlockId)
                                val latestActiveDragTx by rememberUpdatedState(activeDragTx)
                                val latestResolvedOrder by rememberUpdatedState(currentResolvedOrder)
                                val latestStudioSnapshot by rememberUpdatedState(currentStudioSnapshot)
                                val latestAllCurrentRows by rememberUpdatedState(allCurrentRows)
                                val latestAllCurrentWidths by rememberUpdatedState(allCurrentWidths)
                                val latestOnUpdateCustomLayout by rememberUpdatedState(onUpdateCustomLayout)
                                val latestActiveResizing by rememberUpdatedState(activeResizingDivider)
                                val latestSnapshot by rememberUpdatedState(snapshot)
                                val latestBasePalette by rememberUpdatedState(basePalette)
                                val latestEffectiveOptions by rememberUpdatedState(effectiveOptions)
                                val latestShareImageMap by rememberUpdatedState(shareImageMap)
                                // 28dp 边缘热区（配合窄块自适应收缩），既顺手命中边缘又绝不吞噬模块主体点击
                                val dividerHitSlopPx = with(density) { 28.dp.toPx() }
                                BoxWithConstraints(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .aspectRatio(exactAspect, matchHeightConstraintsFirst = false)
                                        // Round 6 统一单 pointerInput 手势优先级仲裁（基于 DragTransaction 事务模型）：
                                        // 1) 命中顶部居中 6 点移动手柄：创建 DragTransaction，冻结正式分页，计算候选布局并实时 morph 浮层；
                                        // 2) 命中边缘手柄（独行左/右缘、多列行尾右缘、同行共享边、行间水平边）：冻结分页 + 锁行连续调比 + 磁吸滞回 + 左缘右锚定；
                                        // 3) 轻点模块/空白：无超时稳定选中、切换选中或取消选中；
                                        // 4) 未命中分隔边/手柄的横向滑动：不消费，完整交还 HorizontalPager 翻页。
                                        .pointerInput(pageIdx, fmt) {
                                            awaitEachGesture {
                                                val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                                                if (activeDragTx != null || activeResizingDivider != null) return@awaitEachGesture
                                                val downPos = down.position
                                                val slop = viewConfiguration.touchSlop
                                                val pl = latestPageLayout
                                                val canInteractCanvas = !latestIsFullscreen && !latestIsEditing && pl != null &&
                                                    size.width > 0 && size.height > 0
                                                val scaleX = if (size.width > 0) fmt.widthPx / size.width.toFloat() else 1f
                                                val scaleY = if (size.height > 0) fmt.heightPx / size.height.toFloat() else 1f
                                                val downDx = AnnualShareCardLayoutEngine.ModuleLayoutGeometry.screenToDesignX(downPos.x, fmt, size.width.toFloat())
                                                val downDy = AnnualShareCardLayoutEngine.ModuleLayoutGeometry.screenToDesignY(downPos.y, fmt, size.height.toFloat())
                                                val hitSlopDesign = dividerHitSlopPx * maxOf(scaleX, scaleY)

                                                // 优先级 1：命中专用顶部居中 6 点移动手柄
                                                val handleHit = if (canInteractCanvas) {
                                                    when {
                                                        latestEditMode == ShareStudioEditMode.ADVANCED ->
                                                            StudioCanvasHitTester.hitTestDragHandle(downDx, downDy, pl, onlyBlockId = null)
                                                        latestSelectedBlockId != null ->
                                                            StudioCanvasHitTester.hitTestDragHandle(downDx, downDy, pl, onlyBlockId = latestSelectedBlockId)
                                                        else -> null
                                                    }
                                                } else {
                                                    null
                                                }

                                                // 优先级 2：命中选中模块的共享分隔边 / 独行左右边缘 / 多列行尾右边缘
                                                val dividerHit = if (canInteractCanvas && handleHit == null) {
                                                    StudioCanvasHitTester.hitTestSharedDivider(
                                                        designX = downDx,
                                                        designY = downDy,
                                                        page = pl,
                                                        selectedBlockId = latestSelectedBlockId,
                                                        hitSlopDesignPx = hitSlopDesign,
                                                    )
                                                } else {
                                                    null
                                                }

                                                if (dividerHit != null && pl != null) {
                                                    var dragStarted = false
                                                    var lastSnap: ShareStudioConfigSnapshot? = null
                                                    var snappedAnchor: Float? = null
                                                    val baseSnap = latestStudioSnapshot
                                                    val lockedRows = latestAllCurrentRows
                                                    val lockedWidths = latestAllCurrentWidths
                                                    val startRatio = dividerHit.currentRatio
                                                    try {
                                                        while (true) {
                                                            val event = awaitPointerEvent(pass = PointerEventPass.Initial)
                                                            val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                                            if (!change.pressed) {
                                                                if (dragStarted) change.consume()
                                                                break
                                                            }
                                                            val totalDeltaPx = change.position - downPos
                                                            val axisDeltaPx = when (dividerHit.axis) {
                                                                AnnualShareCardLayoutEngine.DividerAxis.VERTICAL -> totalDeltaPx.x
                                                                AnnualShareCardLayoutEngine.DividerAxis.HORIZONTAL -> totalDeltaPx.y
                                                            }
                                                            val crossDeltaPx = when (dividerHit.axis) {
                                                                AnnualShareCardLayoutEngine.DividerAxis.VERTICAL -> totalDeltaPx.y
                                                                AnnualShareCardLayoutEngine.DividerAxis.HORIZONTAL -> totalDeltaPx.x
                                                            }
                                                            if (!dragStarted &&
                                                                kotlin.math.abs(axisDeltaPx) > slop * 0.65f &&
                                                                kotlin.math.abs(axisDeltaPx) >= kotlin.math.abs(crossDeltaPx) * 0.75f
                                                            ) {
                                                                dragStarted = true
                                                                resizingFrozenSpec = latestEffectiveLayoutSpec
                                                                resizingFrozenPageIdx = pageIdx
                                                                activeResizingDivider = dividerHit
                                                                activeDividerLiveRatio = startRatio
                                                                studioScope.launch { dividerOvershootAnim.snapTo(0f) }
                                                                HapticsManager.tap(view)
                                                            }
                                                            if (dragStarted) {
                                                                change.consume()
                                                                val axisDesignDelta = when (dividerHit.axis) {
                                                                    AnnualShareCardLayoutEngine.DividerAxis.VERTICAL -> axisDeltaPx * scaleX
                                                                    AnnualShareCardLayoutEngine.DividerAxis.HORIZONTAL -> axisDeltaPx * scaleY
                                                                }
                                                                val signedDelta = if (dividerHit.role == AnnualShareCardLayoutEngine.EdgeRole.SOLO_LEFT_EDGE) {
                                                                    -axisDesignDelta
                                                                } else {
                                                                    axisDesignDelta
                                                                }
                                                                val rawRatio = startRatio + signedDelta / dividerHit.combinedSpanPx
                                                                val snapRes = DividerSnapEngine.evaluate(
                                                                    rawRatio = rawRatio,
                                                                    minRatio = dividerHit.minRatio,
                                                                    maxRatio = dividerHit.maxRatio,
                                                                    previousSnappedAnchor = snappedAnchor,
                                                                    axisSpanDesignPx = dividerHit.combinedSpanPx,
                                                                )
                                                                if (snapRes.didCrossIntoAnchor) {
                                                                    HapticsManager.tap(view)
                                                                }
                                                                snappedAnchor = snapRes.snappedAnchor
                                                                activeDividerSnapAnchor = snapRes.snappedAnchor
                                                                activeDividerLiveRatio = snapRes.effectiveRatio
                                                                val visualOvershoot = if (dividerHit.role == AnnualShareCardLayoutEngine.EdgeRole.SOLO_LEFT_EDGE) {
                                                                    -snapRes.dampedOvershootDesignPx
                                                                } else {
                                                                    snapRes.dampedOvershootDesignPx
                                                                }
                                                                studioScope.launch {
                                                                    dividerOvershootAnim.snapTo(visualOvershoot)
                                                                }
                                                                val nextSnap = AnnualShareStudioReducer.applyDividerRatio(
                                                                    snapshot = baseSnap,
                                                                    divider = dividerHit,
                                                                    ratio = snapRes.effectiveRatio,
                                                                    currentRows = lockedRows,
                                                                    currentWidths = lockedWidths,
                                                                )
                                                                lastSnap = nextSnap
                                                                liveDragProportions = nextSnap.layoutProportions
                                                            }
                                                        }
                                                    } finally {
                                                        val commitSnap = lastSnap
                                                        activeResizingDivider = null
                                                        activeDividerSnapAnchor = null
                                                        activeDividerLiveRatio = null
                                                        liveDragProportions = null
                                                        resizingFrozenSpec = null
                                                        studioScope.launch {
                                                            if (dividerOvershootAnim.value != 0f) {
                                                                if (motionEnabled) {
                                                                    dividerOvershootAnim.animateTo(
                                                                        targetValue = 0f,
                                                                        animationSpec = spring(dampingRatio = 0.72f, stiffness = 420f),
                                                                    )
                                                                } else {
                                                                    dividerOvershootAnim.snapTo(0f)
                                                                }
                                                            }
                                                        }
                                                        if (dragStarted && commitSnap != null && commitSnap != baseSnap) {
                                                            latestOnUpdateCustomLayout(
                                                                commitSnap.blockOrder,
                                                                commitSnap.blockSpanOverrides,
                                                                commitSnap.layoutProportions,
                                                                dividerHit.ownerBlockId ?: dividerHit.firstBlocks.firstOrNull(),
                                                            )
                                                        }
                                                    }
                                                    if (!dragStarted) {
                                                        val activePl = latestPageLayout ?: pl
                                                        val hit = StudioCanvasHitTester.hitTestBlock(downDx, downDy, activePl)
                                                        if (hit != null) {
                                                            HapticsManager.tap(view)
                                                            selectedBlockId = if (latestSelectedBlockId == hit.blockId) null else hit.blockId
                                                        } else if (latestSelectedBlockId != null) {
                                                            selectedBlockId = null
                                                        }
                                                    }
                                                    return@awaitEachGesture
                                                }

                                                // 优先级 3：命中手柄 -> 短按切选中、长按(120ms)或拖动立即起拖；非手柄 -> 稳定轻点选中/取消选中，滑动交还翻页
                                                var movedBeyondSlop = false
                                                var released = false
                                                var upChange: androidx.compose.ui.input.pointer.PointerInputChange? = null
                                                if (handleHit != null) {
                                                    upChange = withTimeoutOrNull(120L) {
                                                        while (true) {
                                                            val event = awaitPointerEvent(pass = PointerEventPass.Initial)
                                                            val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                                            if (!change.pressed) {
                                                                released = true
                                                                return@withTimeoutOrNull change
                                                            }
                                                            if ((change.position - downPos).getDistance() > slop * 0.45f) {
                                                                movedBeyondSlop = true
                                                                return@withTimeoutOrNull null
                                                            }
                                                        }
                                                        null
                                                    }
                                                } else {
                                                    while (true) {
                                                        val event = awaitPointerEvent(pass = PointerEventPass.Initial)
                                                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                                        if (!change.pressed) {
                                                            released = true
                                                            upChange = change
                                                            break
                                                        }
                                                        if ((change.position - downPos).getDistance() > slop) {
                                                            movedBeyondSlop = true
                                                            break
                                                        }
                                                    }
                                                }

                                                if (released && !movedBeyondSlop) {
                                                    upChange?.consume()
                                                    if (latestIsFullscreen) {
                                                        isFullscreen = false
                                                        return@awaitEachGesture
                                                    }
                                                    if (latestIsEditing) {
                                                        activeInspectorTab = null
                                                        return@awaitEachGesture
                                                    }
                                                    val activePl = latestPageLayout ?: return@awaitEachGesture
                                                    if (size.width <= 0 || size.height <= 0) return@awaitEachGesture
                                                    val hit = StudioCanvasHitTester.hitTestBlock(downDx, downDy, activePl)
                                                    if (hit != null) {
                                                        HapticsManager.tap(view)
                                                        selectedBlockId = if (latestSelectedBlockId == hit.blockId) null else hit.blockId
                                                    } else if (latestSelectedBlockId != null) {
                                                        selectedBlockId = null
                                                    }
                                                } else if (!released && handleHit != null && canInteractCanvas) {
                                                    // Round 6：启动独立 DragTransaction（冻结正式分页，绝不在拖动中改写正式布局）
                                                    val activePl = latestPageLayout ?: pl
                                                    val nextTxId = dragTxSeq + 1L
                                                    dragTxSeq = nextTxId
                                                    val startedTx = DragTransactionEngine.begin(
                                                        transactionId = nextTxId,
                                                        sourceModuleId = handleHit.blockId,
                                                        sourcePage = activePl,
                                                        committedSnapshot = latestStudioSnapshot,
                                                        committedSpec = latestEffectiveLayoutSpec,
                                                    ) ?: return@awaitEachGesture
                                                    HapticsManager.tap(view)
                                                    selectedBlockId = handleHit.blockId
                                                    isRollingBackDrag = false
                                                    dragEdgeSwitchCooldown = false
                                                    lastDragFingerDesignPos = Offset(downDx, downDy)
                                                    activeDragTx = startedTx
                                                    // 初始 100% 不透明模块快照
                                                    val initKey = "${handleHit.blockId.wireId}:${handleHit.rect.width.toInt() / 16}x${handleHit.rect.height.toInt() / 16}"
                                                    dragPreviewBmpKey = initKey
                                                    draggingBlockPreviewBmp = AnnualCanvasRenderer.renderSingleBlockPreviewBitmap(
                                                        placement = handleHit,
                                                        snapshot = latestSnapshot,
                                                        basePalette = latestBasePalette,
                                                        options = latestEffectiveOptions.copy(format = fmt, pageIndex = pageIdx),
                                                        imageMap = latestShareImageMap,
                                                        resolvedBlocks = latestResolvedOrder,
                                                        targetWidthPx = (handleHit.rect.width / scaleX).toInt().coerceAtLeast(64),
                                                        targetHeightPx = (handleHit.rect.height / scaleY).toInt().coerceAtLeast(48),
                                                    )
                                                    studioScope.launch {
                                                        dragOffsetAnim.snapTo(Offset.Zero)
                                                        dragEdgeProgressAnim.snapTo(0f)
                                                    }
                                                    var currentOffset = Offset.Zero
                                                    try {
                                                        val originRect = startedTx.sourceBounds
                                                        val overshootAllowPx = 84f
                                                        val minDxPx = (activePl.margin - (originRect.left + originRect.width * 0.5f)) / scaleX - overshootAllowPx
                                                        val maxDxPx = ((activePl.designWidth - activePl.margin) - (originRect.left + originRect.width * 0.5f)) / scaleX + overshootAllowPx
                                                        val minDyPx = (activePl.usableTop - originRect.top) / scaleY - overshootAllowPx
                                                        val maxDyPx = (activePl.usableBottom - originRect.top) / scaleY + overshootAllowPx
                                                        // 边缘跨页热区严格收窄至外侧极窄边缘（<= 18dp 且 <= 画布宽 5.5%），
                                                        // 避免模块拖向左右贴边并排时误触切页
                                                        val edgeZonePx = with(density) { 18.dp.toPx() }
                                                            .coerceAtMost(size.width * 0.055f)
                                                            .coerceAtLeast(12f)
                                                        val maxCols = if (fmt.isLandscape) 4 else 3

                                                        while (true) {
                                                            val event = awaitPointerEvent(pass = PointerEventPass.Initial)
                                                            val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                                            if (!change.pressed) {
                                                                change.consume()
                                                                break
                                                            }
                                                            val delta = change.position - change.previousPosition
                                                            if (delta != Offset.Zero) {
                                                                change.consume()
                                                                val nextOffset = Offset(
                                                                    x = (currentOffset.x + delta.x).coerceIn(minDxPx, maxDxPx),
                                                                    y = (currentOffset.y + delta.y).coerceIn(minDyPx, maxDyPx),
                                                                )
                                                                currentOffset = nextOffset
                                                                studioScope.launch { dragOffsetAnim.snapTo(nextOffset) }

                                                                // 直接读取同步 MutableState（activeDragTx），杜绝 rememberUpdatedState 延迟覆写刚切好的目标页！
                                                                val curTx = activeDragTx
                                                                if (curTx == null || curTx.transactionId != nextTxId) break

                                                                val fingerPos = change.position
                                                                val hoverDir = if (curTx.committedPageCount > 1) {
                                                                    when {
                                                                        fingerPos.x < edgeZonePx && curTx.activePreviewPageIndex > 0 -> -1
                                                                        fingerPos.x > size.width - edgeZonePx && curTx.activePreviewPageIndex < curTx.committedPageCount - 1 -> 1
                                                                        else -> 0
                                                                    }
                                                                } else {
                                                                    0
                                                                }
                                                                // 离开边缘热区时解除单次翻页冷却锁，避免一次悬停连跳两页；
                                                                // 冷却锁生效期间不再置 EDGE_HOVERING，确保刚切到新页后即刻在边缘附近松手也能正常合法落位！
                                                                if (hoverDir == 0 && dragEdgeSwitchCooldown) {
                                                                    dragEdgeSwitchCooldown = false
                                                                }
                                                                val effectiveHoverDir = if (dragEdgeSwitchCooldown) 0 else hoverDir

                                                                val txWithEdge = DragTransactionEngine.withEdgeHover(curTx, effectiveHoverDir)
                                                                val evalPage = txWithEdge.activePreviewCommittedPage ?: activePl
                                                                val rawDesignXUnclamped = AnnualShareCardLayoutEngine.ModuleLayoutGeometry
                                                                    .screenToDesignX(fingerPos.x, fmt, size.width.toFloat())
                                                                val rawFingerX = if (hoverDir != 0) {
                                                                    rawDesignXUnclamped.coerceIn(evalPage.margin, evalPage.designWidth - evalPage.margin)
                                                                } else {
                                                                    rawDesignXUnclamped
                                                                }
                                                                val rawFingerY = AnnualShareCardLayoutEngine.ModuleLayoutGeometry
                                                                    .screenToDesignY(fingerPos.y, fmt, size.height.toFloat())
                                                                lastDragFingerDesignPos = Offset(rawDesignXUnclamped, rawFingerY)

                                                                val evaluatedTx = DragTransactionEngine.evaluatePointer(
                                                                    tx = txWithEdge,
                                                                    rawDesignX = rawFingerX,
                                                                    rawDesignY = rawFingerY,
                                                                    snapshot = latestSnapshot,
                                                                    baseOptions = latestEffectiveOptions.copy(format = fmt),
                                                                    maxCols = maxCols,
                                                                )
                                                                if (evaluatedTx.candidateTarget?.targetAnchorBlockId != curTx.candidateTarget?.targetAnchorBlockId ||
                                                                    evaluatedTx.candidateTarget?.placementKind != curTx.candidateTarget?.placementKind ||
                                                                    evaluatedTx.dragStatus != curTx.dragStatus
                                                                ) {
                                                                    if (evaluatedTx.dragStatus == DragStatus.VALID_TARGET) {
                                                                        HapticsManager.tap(view)
                                                                    }
                                                                }
                                                                activeDragTx = evaluatedTx
                                                            }
                                                        }
                                                    } finally {
                                                        val finalTx = activeDragTx?.takeIf { it.transactionId == nextTxId }
                                                        val commitSnap = DragTransactionEngine.commit(finalTx)
                                                        dragEdgeSwitchCooldown = false
                                                        lastDragFingerDesignPos = null
                                                        studioScope.launch { dragEdgeProgressAnim.snapTo(0f) }
                                                        if (commitSnap != null && finalTx != null) {
                                                            // 合法落位：记录松手瞬间浮层设计稿矩形，交给 blockRectAnims 无缝弹簧飞入目标槽位！
                                                            val candR = finalTx.candidateBlockRect ?: finalTx.sourceBounds
                                                            val releaseCx = (finalTx.sourceBounds.left + finalTx.sourceBounds.width * 0.5f) + currentOffset.x * scaleX
                                                            val releaseTop = finalTx.sourceBounds.top + currentOffset.y * scaleY
                                                            pendingDropAnimRect = finalTx.sourceModuleId to Rect(
                                                                left = releaseCx - candR.width * 0.5f,
                                                                top = releaseTop,
                                                                right = releaseCx + candR.width * 0.5f,
                                                                bottom = releaseTop + candR.height,
                                                            )
                                                            // 跨页拖拽已在预览期停留在目标页：立即静默对齐 pager 并抑制松手后的二次翻页动画！
                                                            if (finalTx.isCrossPage) {
                                                                val landedPage = finalTx.activePreviewPageIndex
                                                                    .coerceIn(0, (finalTx.committedPageCount - 1).coerceAtLeast(0))
                                                                suppressNextPageScrollAnim = true
                                                                onSelectPage(landedPage)
                                                                studioScope.launch {
                                                                    posterPagerState.scrollToPage(landedPage)
                                                                }
                                                            }
                                                            activeDragTx = null
                                                            draggingBlockPreviewBmp = null
                                                            dragPreviewBmpKey = ""
                                                            isRollingBackDrag = false
                                                            studioScope.launch { dragOffsetAnim.snapTo(Offset.Zero) }
                                                            latestOnUpdateCustomLayout(
                                                                commitSnap.blockOrder,
                                                                commitSnap.blockSpanOverrides,
                                                                commitSnap.layoutProportions,
                                                                finalTx.sourceModuleId,
                                                            )
                                                        } else if (finalTx != null) {
                                                            // 非法落位或取消：无损回滚至来源页与原位，不触碰正式分页
                                                            isRollingBackDrag = true
                                                            activeDragTx = finalTx.copy(
                                                                activePreviewPageKey = finalTx.sourcePageKey,
                                                                activePreviewPageIndex = finalTx.sourcePageIndex,
                                                                candidateTarget = null,
                                                                candidateSnapshot = null,
                                                                candidatePageLayout = null,
                                                                candidateBlockRect = null,
                                                                candidateWidthFraction = null,
                                                                dragStatus = DragStatus.DRAGGING,
                                                                edgeHoverDirection = 0,
                                                            )
                                                            studioScope.launch {
                                                                try {
                                                                    if (motionEnabled && dragOffsetAnim.value != Offset.Zero) {
                                                                        dragOffsetAnim.animateTo(
                                                                            targetValue = Offset.Zero,
                                                                            animationSpec = spring(dampingRatio = 0.76f, stiffness = 420f),
                                                                        )
                                                                    } else {
                                                                        dragOffsetAnim.snapTo(Offset.Zero)
                                                                    }
                                                                } finally {
                                                                    if (activeDragTx?.transactionId == nextTxId) {
                                                                        activeDragTx = null
                                                                        draggingBlockPreviewBmp = null
                                                                        dragPreviewBmpKey = ""
                                                                    }
                                                                    isRollingBackDrag = false
                                                                }
                                                            }
                                                        }
                                                    }
                                                }
                                            }
                                        },
                                ) {
                                    val boxW = maxWidth
                                    val boxH = maxHeight
                                    val isCurrentActivePage = pageIdx == safePageIndex && !isFullscreen && !isEditing
                                    val activeResizing = if (isCurrentActivePage) activeResizingDivider else null
                                    val overshootDesignPx = dividerOvershootAnim.value
                                    val tx = if (isCurrentActivePage) activeDragTx else null
                                    val isDraggingOnThisPage = tx != null

                                    // 拖动期间只展示事务冻结分页下的当前预览页（绝不触发正式分页总数跳动！）
                                    val renderPageOverride = if (tx != null) {
                                        tx.candidatePageLayout ?: tx.activePreviewCommittedPage
                                    } else {
                                        null
                                    }
                                    val displayPage = renderPageOverride ?: pageLayoutForIdx
                                    val displayPageIdx = tx?.activePreviewPageIndex ?: pageIdx

                                    // Round 6：候选尺寸变化时，动态按真实候选宽高重绘 100% 不透明浮层位图（所见即所得！）
                                    val candRectForBmp = tx?.candidateBlockRect ?: tx?.sourceBounds
                                    LaunchedEffect(
                                        tx?.transactionId,
                                        candRectForBmp?.width?.toInt()?.div(16),
                                        candRectForBmp?.height?.toInt()?.div(16),
                                        fmt,
                                    ) {
                                        if (tx == null || candRectForBmp == null) return@LaunchedEffect
                                        val bucketKey = "${tx.sourceModuleId.wireId}:${candRectForBmp.width.toInt() / 16}x${candRectForBmp.height.toInt() / 16}"
                                        if (bucketKey == dragPreviewBmpKey && draggingBlockPreviewBmp != null) return@LaunchedEffect
                                        val sourcePlacement = tx.committedPages
                                            .firstOrNull { it.pageKey == tx.sourcePageKey }
                                            ?.blocks
                                            ?.firstOrNull { it.blockId == tx.sourceModuleId }
                                            ?: return@LaunchedEffect
                                        val pxW = with(density) { (boxW * (candRectForBmp.width / fmt.widthPx.toFloat())).toPx() }.toInt().coerceAtLeast(64)
                                        val pxH = with(density) { (boxH * (candRectForBmp.height / fmt.heightPx.toFloat())).toPx() }.toInt().coerceAtLeast(48)
                                        val rendered = AnnualCanvasRenderer.renderSingleBlockPreviewBitmap(
                                            placement = sourcePlacement,
                                            snapshot = snapshot,
                                            basePalette = basePalette,
                                            options = effectiveOptions.copy(format = fmt, pageIndex = tx.activePreviewPageIndex),
                                            imageMap = shareImageMap,
                                            resolvedBlocks = tx.committedResolvedOrder,
                                            targetWidthPx = pxW,
                                            targetHeightPx = pxH,
                                            overrideDesignWidth = candRectForBmp.width,
                                            overrideDesignHeight = candRectForBmp.height,
                                        )
                                        if (rendered != null && activeDragTx?.transactionId == tx.transactionId) {
                                            dragPreviewBmpKey = bucketKey
                                            draggingBlockPreviewBmp = rendered
                                        }
                                    }

                                    // Round 6 Compose 弹簧动效层：以真实页码判定切页（不再被同页重排 pageKey 变化误杀动画！），
                                    // 支持同页前移/后移/Undo/Redo 平滑位移 + 拖拽松手从释放坐标飞入目标槽位，跨页切换时瞬间对齐杜绝跨页鬼影飞行
                                    val blockRectAnims = remember(pageIdx, fmt) {
                                        mutableStateMapOf<AnnualShareBlockId, Animatable<Rect, AnimationVector4D>>()
                                    }
                                    var lastAnimatedPageIdx by remember(pageIdx, fmt) { mutableStateOf(displayPageIdx) }
                                    val shouldAnimateBlocks = isCurrentActivePage && motionEnabled && activeResizing == null
                                    LaunchedEffect(displayPage, displayPageIdx, shouldAnimateBlocks) {
                                        val pg = displayPage ?: return@LaunchedEffect
                                        val switchedPage = lastAnimatedPageIdx != displayPageIdx
                                        lastAnimatedPageIdx = displayPageIdx
                                        val activeIds = pg.blocks.map { it.blockId }.toSet()
                                        blockRectAnims.keys.retainAll(activeIds)
                                        val dropSeed = pendingDropAnimRect
                                        if (dropSeed != null && dropSeed.first in activeIds) {
                                            pendingDropAnimRect = null
                                        }
                                        for (blk in pg.blocks) {
                                            val targetRect = Rect(blk.rect.left, blk.rect.top, blk.rect.right, blk.rect.bottom)
                                            val isDroppedBlock = dropSeed != null && dropSeed.first == blk.blockId && shouldAnimateBlocks
                                            val existing = blockRectAnims[blk.blockId]
                                            if (isDroppedBlock && dropSeed != null) {
                                                val anim = existing ?: Animatable(dropSeed.second, Rect.VectorConverter).also {
                                                    blockRectAnims[blk.blockId] = it
                                                }
                                                anim.snapTo(dropSeed.second)
                                                launch {
                                                    anim.animateTo(
                                                        targetValue = targetRect,
                                                        animationSpec = spring(dampingRatio = 0.80f, stiffness = 360f),
                                                    )
                                                }
                                            } else if (existing == null) {
                                                blockRectAnims[blk.blockId] = Animatable(targetRect, Rect.VectorConverter)
                                            } else if (!shouldAnimateBlocks || switchedPage) {
                                                existing.snapTo(targetRect)
                                            } else {
                                                val cur = existing.value
                                                val needsAnim = kotlin.math.abs(cur.left - targetRect.left) > 0.5f ||
                                                    kotlin.math.abs(cur.top - targetRect.top) > 0.5f ||
                                                    kotlin.math.abs(cur.right - targetRect.right) > 0.5f ||
                                                    kotlin.math.abs(cur.bottom - targetRect.bottom) > 0.5f
                                                if (needsAnim) {
                                                    studioScope.launch {
                                                        existing.animateTo(
                                                            targetValue = targetRect,
                                                            animationSpec = spring(dampingRatio = 0.80f, stiffness = 360f),
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                    }

                                    Box(
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .drawBehind {
                                                val animRectsMap = if (isCurrentActivePage && blockRectAnims.isNotEmpty()) {
                                                    blockRectAnims.mapValues { (_, anim) ->
                                                        val r = anim.value
                                                        AnnualShareCardLayoutEngine.LayoutRect(r.left, r.top, r.right, r.bottom)
                                                    }
                                                } else {
                                                    null
                                                }
                                                drawIntoCanvas { c ->
                                                    AnnualCanvasRenderer.drawShareCard(
                                                        canvas = c.nativeCanvas,
                                                        targetWidth = size.width,
                                                        targetHeight = size.height,
                                                        snapshot = snapshot,
                                                        basePalette = basePalette,
                                                        options = effectiveOptions.copy(
                                                            format = fmt,
                                                            pageIndex = tx?.activePreviewPageIndex ?: pageIdx,
                                                        ),
                                                        imageMap = shareImageMap,
                                                        precomputedLayout = effectiveLayoutSpec,
                                                        hiddenBlockId = tx?.sourceModuleId,
                                                        animatedRects = animRectsMap,
                                                        pageOverride = renderPageOverride,
                                                    )
                                                }
                                            },
                                    )

                                    // 1. 圆角精确挖空聚焦遮罩（仅静态选中时显示）
                                    val cardRadiusDesign = if (fmt == AnnualShareCardFormat.SQUARE_1_1) 34f else 38f
                                    if (isCurrentActivePage && selectedOnThisPage != null && !isDraggingOnThisPage && activeResizing == null) {
                                        Canvas(modifier = Modifier.fillMaxSize()) {
                                            val sx = size.width / fmt.widthPx.toFloat()
                                            val sy = size.height / fmt.heightPx.toFloat()
                                            val animR = blockRectAnims[selectedOnThisPage.blockId]?.value
                                            val srcL = animR?.left ?: selectedOnThisPage.rect.left
                                            val srcT = animR?.top ?: selectedOnThisPage.rect.top
                                            val srcR = animR?.right ?: selectedOnThisPage.rect.right
                                            val srcB = animR?.bottom ?: selectedOnThisPage.rect.bottom
                                            val l = (srcL * sx).coerceIn(0f, size.width)
                                            val t = (srcT * sy).coerceIn(0f, size.height)
                                            val r = (srcR * sx).coerceIn(l, size.width)
                                            val b = (srcB * sy).coerceIn(t, size.height)
                                            val rx = cardRadiusDesign * sx
                                            val ry = cardRadiusDesign * sy
                                            val holePath = Path().apply {
                                                addRoundRect(RoundRect(l, t, r, b, CornerRadius(rx, ry)))
                                            }
                                            val dim = Color.Black.copy(alpha = if (theme.isDark) 0.24f else 0.12f)
                                            clipPath(holePath, clipOp = ClipOp.Difference) {
                                                drawRect(dim, Offset.Zero, size)
                                            }
                                        }
                                    }

                                    // 1b. 边缘中点调节手柄层（支持通栏左右缩窄、独行左缘右锚定、满行末列右缘缩窄、同行共享边与行间水平边）
                                    if (isCurrentActivePage && pageLayoutForIdx != null && selectedOnThisPage != null && !isDraggingOnThisPage) {
                                        val relatedDividers = pageLayoutForIdx.dividers.filter { d ->
                                            selectedOnThisPage.blockId in d.firstBlocks ||
                                                selectedOnThisPage.blockId in d.secondBlocks ||
                                                d.ownerBlockId == selectedOnThisPage.blockId
                                        }
                                        val resizingNow = activeResizing
                                        Canvas(modifier = Modifier.fillMaxSize()) {
                                            val sx = size.width / fmt.widthPx.toFloat()
                                            val sy = size.height / fmt.heightPx.toFloat()
                                            val cr = CornerRadius(cardRadiusDesign * sx, cardRadiusDesign * sy)
                                            if (resizingNow != null) {
                                                val highlightedIds = (resizingNow.firstBlocks + resizingNow.secondBlocks).toSet()
                                                for (blk in pageLayoutForIdx.blocks) {
                                                    if (blk.blockId !in highlightedIds) continue
                                                    drawRoundRect(
                                                        color = theme.primary.copy(alpha = 0.07f),
                                                        topLeft = Offset(blk.rect.left * sx, blk.rect.top * sy),
                                                        size = Size(blk.rect.width * sx, blk.rect.height * sy),
                                                        cornerRadius = cr,
                                                    )
                                                    drawRoundRect(
                                                        color = theme.primary.copy(alpha = 0.78f),
                                                        topLeft = Offset(blk.rect.left * sx, blk.rect.top * sy),
                                                        size = Size(blk.rect.width * sx, blk.rect.height * sy),
                                                        cornerRadius = cr,
                                                        style = Stroke(width = 1.6.dp.toPx()),
                                                    )
                                                }
                                            }
                                            for (d in relatedDividers) {
                                                val isThisActive = resizingNow?.id == d.id
                                                val visualShiftX = if (isThisActive && d.axis == AnnualShareCardLayoutEngine.DividerAxis.VERTICAL) {
                                                    overshootDesignPx * sx
                                                } else {
                                                    0f
                                                }
                                                val visualShiftY = if (isThisActive && d.axis == AnnualShareCardLayoutEngine.DividerAxis.HORIZONTAL) {
                                                    overshootDesignPx * sy
                                                } else {
                                                    0f
                                                }
                                                val rawCx = (d.lineRect.left + d.lineRect.right) * 0.5f * sx + visualShiftX
                                                val rawCy = (d.lineRect.top + d.lineRect.bottom) * 0.5f * sy + visualShiftY
                                                val handleColor = if (isThisActive) theme.primary else theme.primary.copy(alpha = 0.78f)
                                                val haloColor = if (theme.isDark) Color(0xCC111419) else Color(0xEBFFFFFF)
                                                if (d.axis == AnnualShareCardLayoutEngine.DividerAxis.VERTICAL) {
                                                    val pillW = if (isThisActive) 5.dp.toPx() else 3.6.dp.toPx()
                                                    val pillH = if (isThisActive) 34.dp.toPx() else 24.dp.toPx()
                                                    val cx = rawCx.coerceIn(pillW + 2.dp.toPx(), size.width - pillW - 2.dp.toPx())
                                                    if (isThisActive) {
                                                        drawLine(
                                                            color = handleColor.copy(alpha = 0.55f),
                                                            start = Offset(cx, d.lineRect.top * sy),
                                                            end = Offset(cx, d.lineRect.bottom * sy),
                                                            strokeWidth = 1.6.dp.toPx(),
                                                            cap = StrokeCap.Round,
                                                        )
                                                    }
                                                    drawRoundRect(
                                                        color = haloColor,
                                                        topLeft = Offset(cx - pillW * 0.5f - 1.5.dp.toPx(), rawCy - pillH * 0.5f - 1.5.dp.toPx()),
                                                        size = Size(pillW + 3.dp.toPx(), pillH + 3.dp.toPx()),
                                                        cornerRadius = CornerRadius(99f, 99f),
                                                    )
                                                    drawRoundRect(
                                                        color = handleColor,
                                                        topLeft = Offset(cx - pillW * 0.5f, rawCy - pillH * 0.5f),
                                                        size = Size(pillW, pillH),
                                                        cornerRadius = CornerRadius(99f, 99f),
                                                    )
                                                } else {
                                                    val pillW = if (isThisActive) 34.dp.toPx() else 24.dp.toPx()
                                                    val pillH = if (isThisActive) 5.dp.toPx() else 3.6.dp.toPx()
                                                    val cy = rawCy.coerceIn(pillH + 2.dp.toPx(), size.height - pillH - 2.dp.toPx())
                                                    if (isThisActive) {
                                                        drawLine(
                                                            color = handleColor.copy(alpha = 0.55f),
                                                            start = Offset(d.lineRect.left * sx, cy),
                                                            end = Offset(d.lineRect.right * sx, cy),
                                                            strokeWidth = 1.6.dp.toPx(),
                                                            cap = StrokeCap.Round,
                                                        )
                                                    }
                                                    drawRoundRect(
                                                        color = haloColor,
                                                        topLeft = Offset(rawCx - pillW * 0.5f - 1.5.dp.toPx(), cy - pillH * 0.5f - 1.5.dp.toPx()),
                                                        size = Size(pillW + 3.dp.toPx(), pillH + 3.dp.toPx()),
                                                        cornerRadius = CornerRadius(99f, 99f),
                                                    )
                                                    drawRoundRect(
                                                        color = handleColor,
                                                        topLeft = Offset(rawCx - pillW * 0.5f, cy - pillH * 0.5f),
                                                        size = Size(pillW, pillH),
                                                        cornerRadius = CornerRadius(99f, 99f),
                                                    )
                                                }
                                            }
                                        }
                                        // 拖动边缘调整尺寸时的轻量比例徽标
                                        if (resizingNow != null && activeDividerLiveRatio != null) {
                                            val liveRatio = activeDividerLiveRatio!!
                                            val livePct = (liveRatio * 100f).toInt()
                                            val otherPct = 100 - livePct
                                            val snapLbl = activeDividerSnapAnchor?.let { " · 吸附 ${DividerSnapEngine.anchorLabel(it)}" }.orEmpty()
                                            val dampLbl = if (kotlin.math.abs(overshootDesignPx) > 1.5f) " · 已达边界" else ""
                                            val ratioText = when (resizingNow.role) {
                                                AnnualShareCardLayoutEngine.EdgeRole.SOLO_LEFT_EDGE ->
                                                    "左缘 · ${AnnualShareCardLayoutEngine.describeWidthFraction(liveRatio)}$snapLbl$dampLbl"
                                                AnnualShareCardLayoutEngine.EdgeRole.SOLO_RIGHT_EDGE,
                                                AnnualShareCardLayoutEngine.EdgeRole.ROW_TAIL_RIGHT_EDGE ->
                                                    "宽度 · ${AnnualShareCardLayoutEngine.describeWidthFraction(liveRatio)}$snapLbl$dampLbl"
                                                AnnualShareCardLayoutEngine.EdgeRole.LAST_ROW_BOTTOM_EDGE ->
                                                    "高度 $livePct%$snapLbl$dampLbl"
                                                AnnualShareCardLayoutEngine.EdgeRole.SHARED_BETWEEN_BLOCKS ->
                                                    if (resizingNow.axis == AnnualShareCardLayoutEngine.DividerAxis.VERTICAL) {
                                                        "列宽 $livePct% / $otherPct%$snapLbl$dampLbl"
                                                    } else {
                                                        "行高 $livePct% / $otherPct%$snapLbl$dampLbl"
                                                    }
                                            }
                                            Box(
                                                modifier = Modifier
                                                    .align(Alignment.TopCenter)
                                                    .padding(top = 8.dp)
                                                    .background(theme.primary.copy(alpha = 0.92f), RoundedCornerShape(999.dp))
                                                    .padding(horizontal = 10.dp, vertical = 3.dp),
                                            ) {
                                                Text(
                                                    text = ratioText,
                                                    fontSize = 10.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    color = Color.White,
                                                )
                                            }
                                        }
                                    }

                                    // 2. Round 6 克制拖拽视觉层：静谧原位占位 + 1:1 精确候选目标框 + 非侵入细边缘跨页进度 + 100% 不透明自适应浮层
                                    if (isCurrentActivePage && (editMode == ShareStudioEditMode.ADVANCED || tx != null) && displayPage != null) {
                                        val exactCornerDp = boxW * (cardRadiusDesign / fmt.widthPx.toFloat())
                                        val edgeProg = dragEdgeProgressAnim.value

                                        Canvas(modifier = Modifier.fillMaxSize()) {
                                            val sx = size.width / fmt.widthPx.toFloat()
                                            val sy = size.height / fmt.heightPx.toFloat()
                                            val cr = CornerRadius(cardRadiusDesign * sx, cardRadiusDesign * sy)
                                            val dashEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 8f), 0f)

                                            // 自由拖拽静态态：极轻轮廓
                                            if (editMode == ShareStudioEditMode.ADVANCED && tx == null) {
                                                for (blk in displayPage.blocks) {
                                                    drawRoundRect(
                                                        color = theme.primary.copy(alpha = 0.24f),
                                                        topLeft = Offset(blk.rect.left * sx, blk.rect.top * sy),
                                                        size = Size(blk.rect.width * sx, blk.rect.height * sy),
                                                        cornerRadius = cr,
                                                        style = Stroke(width = 1.dp.toPx(), pathEffect = dashEffect),
                                                    )
                                                }
                                            }

                                            if (tx != null) {
                                                // A. 原位低存在感占位（仅在来源页且未落入其他有效目标，或回滚时显示）
                                                if (!tx.isCrossPage && tx.candidateBlockRect == null) {
                                                    val orig = tx.sourceBounds
                                                    drawRoundRect(
                                                        color = theme.onBackground.copy(alpha = if (theme.isDark) 0.06f else 0.04f),
                                                        topLeft = Offset(orig.left * sx, orig.top * sy),
                                                        size = Size(orig.width * sx, orig.height * sy),
                                                        cornerRadius = cr,
                                                    )
                                                    drawRoundRect(
                                                        color = theme.primary.copy(alpha = 0.36f),
                                                        topLeft = Offset(orig.left * sx, orig.top * sy),
                                                        size = Size(orig.width * sx, orig.height * sy),
                                                        cornerRadius = cr,
                                                        style = Stroke(width = 1.2.dp.toPx(), pathEffect = dashEffect),
                                                    )
                                                }

                                                // B. 合法候选落位：与最终模块 1:1 几何完全一致的简洁目标框（无冗余气泡和杂乱虚线）
                                                val candRect = tx.candidateBlockRect
                                                if (tx.dragStatus == DragStatus.VALID_TARGET && candRect != null) {
                                                    val animTarget = blockRectAnims[tx.sourceModuleId]?.value
                                                    val plL = (animTarget?.left ?: candRect.left) * sx
                                                    val plT = (animTarget?.top ?: candRect.top) * sy
                                                    val plW = ((animTarget?.width ?: candRect.width) * sx).coerceAtLeast(16f)
                                                    val plH = ((animTarget?.height ?: candRect.height) * sy).coerceAtLeast(16f)
                                                    drawRoundRect(
                                                        color = theme.primary.copy(alpha = if (theme.isDark) 0.14f else 0.10f),
                                                        topLeft = Offset(plL, plT),
                                                        size = Size(plW, plH),
                                                        cornerRadius = cr,
                                                    )
                                                    drawRoundRect(
                                                        color = theme.primary.copy(alpha = 0.88f),
                                                        topLeft = Offset(plL, plT),
                                                        size = Size(plW, plH),
                                                        cornerRadius = cr,
                                                        style = Stroke(width = 1.8.dp.toPx()),
                                                    )
                                                }

                                                // C. 跨页边缘悬停细进度条（紧贴海报外缘 4dp，绝不遮挡画面内容）
                                                if (tx.committedPageCount > 1 && tx.edgeHoverDirection != 0 && edgeProg > 0.01f) {
                                                    val barW = 4.dp.toPx()
                                                    val barH = size.height * 0.42f * edgeProg.coerceIn(0.05f, 1f)
                                                    val barTop = (size.height - barH) * 0.5f
                                                    val barX = if (tx.edgeHoverDirection < 0) 2.dp.toPx() else size.width - barW - 2.dp.toPx()
                                                    drawRoundRect(
                                                        color = theme.primary.copy(alpha = 0.90f),
                                                        topLeft = Offset(barX, barTop),
                                                        size = Size(barW, barH),
                                                        cornerRadius = CornerRadius(99f, 99f),
                                                    )
                                                }
                                            }
                                        }

                                        // 自由拖拽模式下的各模块顶部居中 6 点移动手柄
                                        if (tx == null && editMode == ShareStudioEditMode.ADVANCED) {
                                            for (blk in displayPage.blocks) {
                                                val hRect = StudioCanvasHitTester.dragHandleRect(blk.rect, fmt.widthPx.toFloat())
                                                val cxDp = boxW * ((hRect.left + hRect.right) * 0.5f / fmt.widthPx.toFloat())
                                                val topDp = boxH * (blk.rect.top / fmt.heightPx.toFloat()) + 3.dp
                                                val isSelHandle = selectedOnThisPage?.blockId == blk.blockId
                                                val gripShape = RoundedCornerShape(999.dp)
                                                Box(
                                                    modifier = Modifier
                                                        .offset(x = cxDp - 14.dp, y = topDp)
                                                        .size(width = 28.dp, height = 16.dp)
                                                        .background(
                                                            if (isSelHandle) theme.primary else sheetSurface.copy(alpha = 0.92f),
                                                            gripShape,
                                                        )
                                                        .border(
                                                            width = 0.9.dp,
                                                            color = if (isSelHandle) Color.White.copy(alpha = 0.65f) else theme.primary.copy(alpha = 0.6f),
                                                            shape = gripShape,
                                                        )
                                                        .semantics {
                                                            contentDescription = "拖动手柄 ${blk.blockId.label}"
                                                        },
                                                    contentAlignment = Alignment.Center,
                                                ) {
                                                    StudioVectorGlyph(
                                                        kind = StudioGlyphKind.GRIP_6DOT,
                                                        tint = if (isSelHandle) Color.White else theme.primary,
                                                        size = 10.dp,
                                                    )
                                                }
                                            }
                                        }

                                        // 3a. Round 6 统一候选尺寸的 100% 不透明抬升浮层（顶部中心锚定手指，随候选落位平滑变宽/变高并实时重排内容！）
                                        if (tx != null) {
                                            val targetFloatRect = tx.candidateBlockRect ?: tx.sourceBounds
                                            val targetFloatW = boxW * (targetFloatRect.width / fmt.widthPx.toFloat())
                                            val targetFloatH = boxH * (targetFloatRect.height / fmt.heightPx.toFloat())
                                            val morphSpring = if (motionEnabled) {
                                                spring<Dp>(dampingRatio = 0.80f, stiffness = 420f)
                                            } else {
                                                tween(0)
                                            }
                                            val animFloatW by animateDpAsState(targetFloatW, morphSpring, label = "dragFloatW")
                                            val animFloatH by animateDpAsState(targetFloatH, morphSpring, label = "dragFloatH")
                                            val originCenterX = boxW * ((tx.sourceBounds.left + tx.sourceBounds.width * 0.5f) / fmt.widthPx.toFloat())
                                            val originTopY = boxH * (tx.sourceBounds.top / fmt.heightPx.toFloat())
                                            val floatLeftX = originCenterX - animFloatW * 0.5f
                                            val isInvalidNow = tx.dragStatus == DragStatus.INVALID_TARGET
                                            val floatShape = RoundedCornerShape(exactCornerDp)
                                            val floatAccent = if (isInvalidNow) Color(0xFFE05246) else theme.primary
                                            val curDragOffset = dragOffsetAnim.value
                                            val previewBmp = draggingBlockPreviewBmp
                                            Box(
                                                modifier = Modifier
                                                    .offset(x = floatLeftX, y = originTopY)
                                                    .size(width = animFloatW, height = animFloatH)
                                                    .graphicsLayer {
                                                        translationX = curDragOffset.x
                                                        translationY = curDragOffset.y
                                                        scaleX = if (isRollingBackDrag) 1.0f else 1.025f
                                                        scaleY = if (isRollingBackDrag) 1.0f else 1.025f
                                                        alpha = 1.0f
                                                    }
                                                    .shadow(
                                                        elevation = if (isRollingBackDrag) 4.dp else 20.dp,
                                                        shape = floatShape,
                                                        clip = false,
                                                        ambientColor = Color.Black.copy(alpha = 0.42f),
                                                        spotColor = Color.Black.copy(alpha = 0.48f),
                                                    )
                                                    .background(Color(basePalette.backgroundArgb), floatShape)
                                                    .clip(floatShape)
                                                    .border(
                                                        width = if (isInvalidNow) 2.2.dp else 1.8.dp,
                                                        color = floatAccent,
                                                        shape = floatShape,
                                                    ),
                                                contentAlignment = Alignment.Center,
                                            ) {
                                                if (previewBmp != null && !previewBmp.isRecycled) {
                                                    Image(
                                                        bitmap = previewBmp.asImageBitmap(),
                                                        contentDescription = null,
                                                        contentScale = ContentScale.FillBounds,
                                                        modifier = Modifier.fillMaxSize(),
                                                    )
                                                }
                                            }
                                        }
                                    }

                                    // 3b. 静态选中框（非拖拽、非调边时显示，精准贴合卡片圆角，零四角外露）
                                    if (selectedOnThisPage != null && isCurrentActivePage && activeResizing == null && !isDraggingOnThisPage) {
                                        val targetX = boxW * (selectedOnThisPage.rect.left / fmt.widthPx.toFloat())
                                        val targetY = boxH * (selectedOnThisPage.rect.top / fmt.heightPx.toFloat())
                                        val targetW = boxW * (selectedOnThisPage.rect.width / fmt.widthPx.toFloat())
                                        val targetH = boxH * (selectedOnThisPage.rect.height / fmt.heightPx.toFloat())
                                        val frameSpring = if (motionEnabled) {
                                            spring<Dp>(dampingRatio = 0.80f, stiffness = 420f)
                                        } else {
                                            tween(0)
                                        }
                                        val animFrameX by animateDpAsState(targetX, frameSpring, label = "selFrameX")
                                        val animFrameY by animateDpAsState(targetY, frameSpring, label = "selFrameY")
                                        val animFrameW by animateDpAsState(targetW, frameSpring, label = "selFrameW")
                                        val animFrameH by animateDpAsState(targetH, frameSpring, label = "selFrameH")
                                        val exactCornerDp = boxW * (cardRadiusDesign / fmt.widthPx.toFloat())
                                        val frameShape = RoundedCornerShape(exactCornerDp)
                                        Box(
                                            modifier = Modifier
                                                .offset(x = animFrameX, y = animFrameY)
                                                .size(width = animFrameW, height = animFrameH)
                                                .background(theme.primary.copy(alpha = 0.025f), frameShape)
                                                .border(1.5.dp, theme.primary, frameShape),
                                        ) {
                                            if (editMode != ShareStudioEditMode.ADVANCED) {
                                                val gripShape = RoundedCornerShape(999.dp)
                                                Box(
                                                    modifier = Modifier
                                                        .align(Alignment.TopCenter)
                                                        .padding(top = 3.dp)
                                                        .size(width = 28.dp, height = 16.dp)
                                                        .background(theme.primary.copy(alpha = 0.90f), gripShape)
                                                        .semantics {
                                                            contentDescription = "拖动手柄 ${selectedOnThisPage.blockId.label}"
                                                        },
                                                    contentAlignment = Alignment.Center,
                                                ) {
                                                    StudioVectorGlyph(
                                                        kind = StudioGlyphKind.GRIP_6DOT,
                                                        tint = Color.White,
                                                        size = 10.dp,
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    if (pageCount > 1) {
                        HorizontalPager(
                            state = posterPagerState,
                            userScrollEnabled = activeDragTx == null && activeResizingDivider == null,
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                        ) { pageIdx ->
                            Box(
                                modifier = Modifier.fillMaxWidth(),
                                contentAlignment = Alignment.Center,
                            ) {
                                renderPoster(pageIdx)
                            }
                        }
                    } else {
                        renderPoster(0)
                    }

                    if (pageCount > 1 && !isFullscreen) {
                        Spacer(modifier = Modifier.height(6.dp))
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            val displayedDotIdx = activeDragTx?.activePreviewPageIndex ?: safePageIndex
                            for (idx in 0 until pageCount) {
                                val selected = displayedDotIdx == idx
                                val dotWidth by animateDpAsState(
                                    targetValue = if (selected) 22.dp else 7.dp,
                                    animationSpec = if (motionEnabled) {
                                        spring(dampingRatio = 0.78f, stiffness = 460f)
                                    } else {
                                        tween(0)
                                    },
                                    label = "sharePageDotW_$idx",
                                )
                                val dotColor by animateColorAsState(
                                    targetValue = if (selected) theme.primary else theme.onMuted.copy(alpha = 0.30f),
                                    animationSpec = tween(if (motionEnabled) 200 else 0),
                                    label = "sharePageDotC_$idx",
                                )
                                Box(
                                    modifier = Modifier
                                        .clip(CircleShape)
                                        .clickable {
                                            HapticsManager.tap(view)
                                            onSelectPage(idx)
                                        }
                                        .padding(horizontal = 3.dp, vertical = 5.dp),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .height(7.dp)
                                            .width(dotWidth)
                                            .clip(CircleShape)
                                            .background(dotColor),
                                    )
                                }
                            }
                        }
                    }

                    // Round 4 Stage 1 双层编辑工具栏（未选中态：模式切换 + 撤销/重做；选中态：完整普通编辑面板 + 跨度 + 排序 + 撤销/重做/重置）
                    if (!isFullscreen && !isEditing) {
                        val selBlock = selectedBlockOnActivePage
                        AnimatedContent(
                            targetState = selBlock,
                            transitionSpec = {
                                if (motionEnabled) {
                                    (fadeIn(tween(180)) + scaleIn(
                                        animationSpec = spring(dampingRatio = 0.80f, stiffness = 460f),
                                        initialScale = 0.95f,
                                    )) togetherWith (fadeOut(tween(120)) + scaleOut(
                                        animationSpec = tween(120),
                                        targetScale = 0.97f,
                                    ))
                                } else {
                                    fadeIn(tween(0)) togetherWith fadeOut(tween(0))
                                }
                            },
                            label = "v3DirectManipHud",
                        ) { activeBlock ->
                            if (activeBlock == null) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(top = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    Row(
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        StudioVectorActionPill(
                                            label = ShareStudioEditMode.BASIC.label,
                                            glyph = StudioGlyphKind.EDIT_MODE,
                                            highlighted = editMode == ShareStudioEditMode.BASIC,
                                            enabled = true,
                                            primaryColor = theme.primary,
                                            onBackground = theme.onBackground,
                                            onMuted = theme.onMuted,
                                            borderColor = subtleBorder,
                                            isDark = theme.isDark,
                                            onClick = {
                                                HapticsManager.tap(view)
                                                editMode = ShareStudioEditMode.BASIC
                                            },
                                        )
                                        StudioVectorActionPill(
                                            label = ShareStudioEditMode.ADVANCED.label,
                                            glyph = StudioGlyphKind.GRIP_6DOT,
                                            highlighted = editMode == ShareStudioEditMode.ADVANCED,
                                            enabled = true,
                                            primaryColor = theme.primary,
                                            onBackground = theme.onBackground,
                                            onMuted = theme.onMuted,
                                            borderColor = subtleBorder,
                                            isDark = theme.isDark,
                                            onClick = {
                                                HapticsManager.tap(view)
                                                editMode = ShareStudioEditMode.ADVANCED
                                            },
                                        )
                                    }
                                    Row(
                                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        StudioVectorActionPill(
                                            label = "撤销",
                                            glyph = StudioGlyphKind.UNDO,
                                            highlighted = false,
                                            enabled = canUndo,
                                            primaryColor = theme.primary,
                                            onBackground = theme.onBackground,
                                            onMuted = theme.onMuted,
                                            borderColor = subtleBorder,
                                            isDark = theme.isDark,
                                            onClick = {
                                                HapticsManager.tap(view)
                                                onUndo()
                                            },
                                        )
                                        StudioVectorActionPill(
                                            label = "重做",
                                            glyph = StudioGlyphKind.REDO,
                                            highlighted = false,
                                            enabled = canRedo,
                                            primaryColor = theme.primary,
                                            onBackground = theme.onBackground,
                                            onMuted = theme.onMuted,
                                            borderColor = subtleBorder,
                                            isDark = theme.isDark,
                                            onClick = {
                                                HapticsManager.tap(view)
                                                onRedo()
                                            },
                                        )
                                        if (hasCustomLayout) {
                                            StudioVectorActionPill(
                                                label = "重置",
                                                glyph = StudioGlyphKind.RESET,
                                                highlighted = false,
                                                enabled = true,
                                                primaryColor = theme.primary,
                                                onBackground = theme.onBackground,
                                                onMuted = theme.onMuted,
                                                borderColor = subtleBorder,
                                                isDark = theme.isDark,
                                                onClick = {
                                                    HapticsManager.tap(view)
                                                    onResetLayout()
                                                },
                                            )
                                        }
                                    }
                                }
                            } else {
                                val orderIdx = currentResolvedOrder.indexOf(activeBlock.blockId)
                                val canMovePrev = orderIdx > 0
                                val canMoveNext = orderIdx >= 0 && orderIdx < currentResolvedOrder.lastIndex
                                val actualFrac = activeBlock.widthFraction
                                val matchedStdSpan = AnnualShareCardLayoutEngine.matchStandardSpan(actualFrac)
                                val widthDesc = AnnualShareCardLayoutEngine.describeWidthFraction(actualFrac)
                                val spanChoices = remember(activeBlock.blockId, options.format, currentResolvedOrder) {
                                    AnnualShareStudioReducer.availableSpanChoices(
                                        blockId = activeBlock.blockId,
                                        format = options.format,
                                        activeBlocks = currentResolvedOrder,
                                        hasExplicitOverride = true,
                                    )
                                }
                                val hudShape = RoundedCornerShape(16.dp)
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(top = 6.dp)
                                        .background(sheetSurface.copy(alpha = if (theme.isDark) 0.95f else 0.98f), hudShape)
                                        .border(1.dp, theme.primary.copy(alpha = 0.34f), hudShape)
                                        .clip(hudShape)
                                        .padding(horizontal = 10.dp, vertical = 8.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                    ) {
                                        Text(
                                            text = "${activeBlock.blockId.label} · $widthDesc",
                                            style = MaterialTheme.typography.labelMedium,
                                            fontWeight = FontWeight.Bold,
                                            color = theme.onBackground,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f),
                                        )
                                        Row(
                                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            StudioVectorActionPill(
                                                label = "前移",
                                                glyph = StudioGlyphKind.MOVE_UP,
                                                highlighted = false,
                                                enabled = canMovePrev,
                                                primaryColor = theme.primary,
                                                onBackground = theme.onBackground,
                                                onMuted = theme.onMuted,
                                                borderColor = subtleBorder,
                                                isDark = theme.isDark,
                                                onClick = {
                                                    HapticsManager.tap(view)
                                                    moveBlockInOrder(activeBlock.blockId, -1)
                                                },
                                            )
                                            StudioVectorActionPill(
                                                label = "后移",
                                                glyph = StudioGlyphKind.MOVE_DOWN,
                                                highlighted = false,
                                                enabled = canMoveNext,
                                                primaryColor = theme.primary,
                                                onBackground = theme.onBackground,
                                                onMuted = theme.onMuted,
                                                borderColor = subtleBorder,
                                                isDark = theme.isDark,
                                                onClick = {
                                                    HapticsManager.tap(view)
                                                    moveBlockInOrder(activeBlock.blockId, 1)
                                                },
                                            )
                                            StudioVectorActionPill(
                                                label = "完成",
                                                glyph = StudioGlyphKind.CHECK,
                                                highlighted = true,
                                                enabled = true,
                                                primaryColor = theme.primary,
                                                onBackground = theme.onBackground,
                                                onMuted = theme.onMuted,
                                                borderColor = subtleBorder,
                                                isDark = theme.isDark,
                                                onClick = {
                                                    HapticsManager.tap(view)
                                                    selectedBlockId = null
                                                },
                                            )
                                        }
                                    }
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .horizontalScroll(rememberScrollState()),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                                    ) {
                                        Text(
                                            text = "宽度",
                                            fontSize = 11.sp,
                                            color = theme.onMuted,
                                        )
                                        for (spanOption in spanChoices) {
                                            val isSpanSelected = matchedStdSpan == spanOption
                                            val pillLabel = if (spanOption.ratioHint.isNotEmpty() && spanOption != AnnualShareCardLayoutEngine.BlockSpan.FULL) {
                                                "${spanOption.shortLabel} ${spanOption.ratioHint}"
                                            } else {
                                                spanOption.shortLabel
                                            }
                                            StudioSmallActionPill(
                                                label = pillLabel,
                                                highlighted = isSpanSelected,
                                                primaryColor = theme.primary,
                                                onBackground = theme.onBackground,
                                                borderColor = subtleBorder,
                                                isDark = theme.isDark,
                                                onClick = { updateBlockSpan(activeBlock.blockId, spanOption) },
                                            )
                                        }
                                        if (matchedStdSpan == null) {
                                            StudioSmallActionPill(
                                                label = "自定义 ${(actualFrac * 100f).toInt()}%",
                                                highlighted = true,
                                                primaryColor = theme.primary,
                                                onBackground = theme.onBackground,
                                                borderColor = subtleBorder,
                                                isDark = theme.isDark,
                                                onClick = {},
                                            )
                                        }
                                        StudioVectorActionPill(
                                            label = "撤销",
                                            glyph = StudioGlyphKind.UNDO,
                                            highlighted = false,
                                            enabled = canUndo,
                                            primaryColor = theme.primary,
                                            onBackground = theme.onBackground,
                                            onMuted = theme.onMuted,
                                            borderColor = subtleBorder,
                                            isDark = theme.isDark,
                                            onClick = {
                                                HapticsManager.tap(view)
                                                onUndo()
                                            },
                                        )
                                        StudioVectorActionPill(
                                            label = "重做",
                                            glyph = StudioGlyphKind.REDO,
                                            highlighted = false,
                                            enabled = canRedo,
                                            primaryColor = theme.primary,
                                            onBackground = theme.onBackground,
                                            onMuted = theme.onMuted,
                                            borderColor = subtleBorder,
                                            isDark = theme.isDark,
                                            onClick = {
                                                HapticsManager.tap(view)
                                                onRedo()
                                            },
                                        )
                                        if (hasCustomLayout) {
                                            StudioVectorActionPill(
                                                label = "重置",
                                                glyph = StudioGlyphKind.RESET,
                                                highlighted = false,
                                                enabled = true,
                                                primaryColor = theme.primary,
                                                onBackground = theme.onBackground,
                                                onMuted = theme.onMuted,
                                                borderColor = subtleBorder,
                                                isDark = theme.isDark,
                                                onClick = {
                                                    HapticsManager.tap(view)
                                                    onResetLayout()
                                                },
                                            )
                                        }
                                    }
                                    if (constraintNotice != null) {
                                        Text(
                                            text = constraintNotice!!,
                                            fontSize = 10.sp,
                                            color = theme.warning,
                                            fontWeight = FontWeight.Medium,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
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

        if (!isFullscreen) {
            Spacer(modifier = Modifier.height(8.dp))

            // 一体化底部编辑工作台：使用单容器 AnimatedContent + 弹簧 SizeTransform，消除收起/展开硬切跳变
            AnimatedContent(
                targetState = isEditing,
                transitionSpec = {
                    if (motionEnabled) {
                        if (targetState) {
                            (fadeIn(tween(200)) + slideInVertically(
                                animationSpec = spring(dampingRatio = 0.86f, stiffness = 420f),
                                initialOffsetY = { it / 5 },
                            )) togetherWith fadeOut(tween(120)) using SizeTransform(clip = false) { _, _ ->
                                spring(dampingRatio = 0.86f, stiffness = 420f)
                            }
                        } else {
                            fadeIn(tween(180)) togetherWith (fadeOut(tween(130)) + slideOutVertically(
                                animationSpec = tween(180, easing = FastOutSlowInEasing),
                                targetOffsetY = { it / 5 },
                            )) using SizeTransform(clip = false) { _, _ ->
                                spring(dampingRatio = 0.88f, stiffness = 440f)
                            }
                        }
                    } else {
                        fadeIn(tween(0)) togetherWith fadeOut(tween(0))
                    }
                },
                label = "v3StudioConsoleMorph",
            ) { expanded ->
                if (!expanded) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        StudioCompactPillTab(
                            title = "内容",
                            badge = "${activeBlocksSet.size}",
                            sheetSurface = sheetSurface,
                            subtleBorder = subtleBorder,
                            theme = theme,
                            modifier = Modifier.weight(1f),
                            onClick = {
                                HapticsManager.tap(view)
                                showGalleryOverview = false
                                activeInspectorTab = "content"
                            },
                        )
                        StudioCompactPillTab(
                            title = "版式",
                            badge = options.layoutPreset.label.take(2),
                            sheetSurface = sheetSurface,
                            subtleBorder = subtleBorder,
                            theme = theme,
                            modifier = Modifier.weight(1f),
                            onClick = {
                                HapticsManager.tap(view)
                                showGalleryOverview = false
                                activeInspectorTab = "style"
                            },
                        )
                        StudioCompactPillTab(
                            title = "作品墙",
                            badge = "$visibleWorksCount",
                            sheetSurface = sheetSurface,
                            subtleBorder = subtleBorder,
                            theme = theme,
                            modifier = Modifier.weight(1f),
                            onClick = {
                                HapticsManager.tap(view)
                                showGalleryOverview = false
                                activeInspectorTab = "wall"
                            },
                        )
                    }
                } else {
                    val panelShape = RoundedCornerShape(20.dp)
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .shadow(
                                elevation = if (theme.isDark) 10.dp else 6.dp,
                                shape = panelShape,
                                clip = false,
                                ambientColor = Color.Black.copy(alpha = 0.12f),
                            )
                            .background(sheetSurface, panelShape)
                            .border(0.75.dp, subtleBorder, panelShape)
                            .clip(panelShape)
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                    ) {
                        // 顶部分段 Tab 栏 + 收起按钮（单一层级）
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Row(
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(tileSurface)
                                    .padding(3.dp),
                                horizontalArrangement = Arrangement.spacedBy(2.dp),
                            ) {
                                val tabs = listOf(
                                    "content" to "内容(${activeBlocksSet.size})",
                                    "style" to "版式与主题",
                                    "wall" to "作品墙",
                                )
                                tabs.forEach { (key, label) ->
                                    val selected = activeInspectorTab == key
                                    val tabBg by animateColorAsState(
                                        targetValue = if (selected) sheetSurface else Color.Transparent,
                                        animationSpec = tween(if (motionEnabled) 180 else 0),
                                        label = "studioTabBg_$key",
                                    )
                                    val tabFg by animateColorAsState(
                                        targetValue = if (selected) theme.primary else theme.onMuted,
                                        animationSpec = tween(if (motionEnabled) 180 else 0),
                                        label = "studioTabFg_$key",
                                    )
                                    Box(
                                        modifier = Modifier
                                            .weight(1f)
                                            .clip(RoundedCornerShape(9.dp))
                                            .background(tabBg)
                                            .clickable {
                                                HapticsManager.tap(view)
                                                activeInspectorTab = key
                                            }
                                            .padding(vertical = 6.dp),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Text(
                                            text = label,
                                            fontSize = 12.sp,
                                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                            color = tabFg,
                                            maxLines = 1,
                                        )
                                    }
                                }
                            }
                            Text(
                                text = "收起",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = theme.onMuted,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(tileSurface)
                                    .clickable {
                                        HapticsManager.tap(view)
                                        activeInspectorTab = null
                                    }
                                    .padding(horizontal = 10.dp, vertical = 7.dp),
                            )
                        }

                        Spacer(modifier = Modifier.height(10.dp))

                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = 246.dp)
                                .verticalScroll(rememberScrollState()),
                        ) {
                            AnimatedContent(
                                targetState = activeInspectorTab,
                                transitionSpec = {
                                    fadeIn(tween(if (motionEnabled) 170 else 0)) togetherWith
                                        fadeOut(tween(if (motionEnabled) 120 else 0))
                                },
                                label = "v3InspectorBody",
                            ) { tab ->
                                when (tab) {
                                    "content" -> VisualModuleCatalogContent(
                                        snapshot = snapshot,
                                        options = options,
                                        activeBlocks = activeBlocksSet,
                                        theme = theme,
                                        tileSurface = tileSurface,
                                        subtleBorder = subtleBorder,
                                        onToggleBlock = onToggleShareBlock,
                                        onOpenWorkWallPicker = { showWorkWallPicker = true },
                                        onOpenRejectionMethodology = { showRejectionMethodology = true },
                                    )

                                    "style" -> StyleAndBentoInspectorContent(
                                        availableFormats = availableFormats,
                                        options = options,
                                        theme = theme,
                                        tileSurface = tileSurface,
                                        sheetSurface = sheetSurface,
                                        subtleBorder = subtleBorder,
                                        exportingCsv = exportingCsv,
                                        onSelectFormat = onSelectFormat,
                                        onSelectLayoutPreset = onSelectLayoutPreset,
                                        onSelectTheme = onSelectTheme,
                                        onToggleIncludeNickname = onToggleIncludeNickname,
                                        onExportCsv = onExportCsv,
                                        onRegenerate = onRegenerate,
                                    )

                                    "wall" -> WorkWallArtInspectorContent(
                                        snapshot = snapshot,
                                        options = options,
                                        visibleWorksCount = visibleWorksCount,
                                        theme = theme,
                                        tileSurface = tileSurface,
                                        subtleBorder = subtleBorder,
                                        onUpdateWorkWallConfig = onUpdateWorkWallConfig,
                                        onOpenPicker = { showWorkWallPicker = true },
                                    )
                                }
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            // 始终可达的保存 / 分享主操作栏
            if (!exportError.isNullOrBlank()) {
                Text(
                    text = "导出失败：$exportError（点击重试）",
                    style = MaterialTheme.typography.labelSmall,
                    color = theme.danger,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 6.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .clickable { onRetryExport() }
                        .padding(vertical = 3.dp),
                    textAlign = TextAlign.Center,
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                val actionBtnShape = RoundedCornerShape(14.dp)
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .background(sheetSurface, actionBtnShape)
                        .border(1.dp, theme.primary.copy(alpha = 0.45f), actionBtnShape)
                        .clip(actionBtnShape)
                        .clickable(enabled = !exporting) {
                            HapticsManager.tap(view)
                            onRequestSave()
                        }
                        .padding(vertical = 11.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = if (exporting) "生成 PNG…" else if (pageCount > 1) "保存全部 ($pageCount 张)" else "保存到相册",
                        style = MaterialTheme.typography.labelLarge,
                        color = theme.primary,
                        fontWeight = FontWeight.Bold,
                    )
                }
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .background(theme.primary, actionBtnShape)
                        .clip(actionBtnShape)
                        .clickable(enabled = !exporting) {
                            HapticsManager.tap(view)
                            onRequestShare()
                        }
                        .padding(vertical = 11.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = if (exporting) "渲染中…" else if (pageCount > 1) "分享组图 ($pageCount)" else "立即分享",
                        style = MaterialTheme.typography.labelLarge,
                        color = if (theme.isDark) Color(0xFF06161B) else Color.White,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }
        }
    }

    // 升级版 3 列真实封面画廊（含 SharedTransitionLayout 放大与滚动位置保持）
    if (showWorkWallPicker) {
        WorkWallGalleryModalV3(
            works = snapshot.works.worksWall,
            config = options.workWallConfig,
            imageMap = shareImageMap,
            gridState = workWallGridState,
            selectedFilterIdx = savedWallFilterIdx,
            onFilterIdxChange = { savedWallFilterIdx = it },
            theme = theme,
            onUpdateConfig = onUpdateWorkWallConfig,
            onDismiss = { showWorkWallPicker = false },
        )
    }

    if (showRejectionMethodology && options.rejectionInsights != null) {
        RejectionMethodologySheet(
            insights = options.rejectionInsights,
            surfaceColor = theme.surfaceCard,
            cardColor = theme.surfaceElevated,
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
private fun StudioCompactPillTab(
    title: String,
    badge: String,
    sheetSurface: Color,
    subtleBorder: Color,
    theme: StoryVisualTheme,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(14.dp)
    Row(
        modifier = modifier
            .shadow(elevation = if (theme.isDark) 4.dp else 2.dp, shape = shape, clip = false, ambientColor = Color.Black.copy(alpha = 0.08f))
            .background(sheetSurface, shape)
            .border(0.75.dp, subtleBorder, shape)
            .clip(shape)
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        Text(
            text = title,
            fontSize = 13.sp,
            color = theme.onBackground,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
        )
        Spacer(modifier = Modifier.width(5.dp))
        Text(
            text = badge,
            fontSize = 11.sp,
            color = theme.primary,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            modifier = Modifier
                .clip(RoundedCornerShape(999.dp))
                .background(theme.primary.copy(alpha = if (theme.isDark) 0.18f else 0.11f))
                .padding(horizontal = 6.dp, vertical = 1.dp),
        )
    }
}

/** 2 列紧凑视觉模块目录（一屏展示 6–8 个模块，彻底告别臃肿单列长列表）。 */
@Composable
private fun VisualModuleCatalogContent(
    snapshot: AnnualReportSnapshot,
    options: AnnualShareOptions,
    activeBlocks: Set<AnnualShareBlockId>,
    theme: StoryVisualTheme,
    tileSurface: Color,
    subtleBorder: Color,
    onToggleBlock: (AnnualShareBlockId) -> Unit,
    onOpenWorkWallPicker: () -> Unit,
    onOpenRejectionMethodology: () -> Unit,
) {
    val grouped = remember {
        AnnualReportModuleRegistry.ShareBlockCategory.entries.map { cat ->
            cat to AnnualShareBlockId.entries.filter { AnnualReportModuleRegistry.categoryOf(it) == cat }
        }
    }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        for ((category, blocks) in grouped) {
            Text(
                text = category.label,
                fontSize = 11.sp,
                color = theme.onMuted,
                fontWeight = FontWeight.Bold,
            )
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                blocks.chunked(2).forEach { pair ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        pair.forEach { block ->
                            val status = AnnualReportModuleRegistry.shareBlockStatus(block, snapshot, options.rejectionInsights)
                            val toggleable = status == AnnualReportModuleRegistry.ShareBlockStatus.AVAILABLE ||
                                status == AnnualReportModuleRegistry.ShareBlockStatus.PARTIAL
                            val checked = block in activeBlocks && toggleable
                            val shortMetric = moduleCompactMetric(block, snapshot, options, status)
                            val shape = RoundedCornerShape(12.dp)
                            val tileBg by animateColorAsState(
                                targetValue = when {
                                    checked -> theme.primary.copy(alpha = if (theme.isDark) 0.18f else 0.10f)
                                    toggleable -> tileSurface
                                    else -> tileSurface.copy(alpha = 0.55f)
                                },
                                animationSpec = tween(180),
                                label = "modBg_${block.name}",
                            )
                            val tileBorder by animateColorAsState(
                                targetValue = if (checked) theme.primary.copy(alpha = 0.68f) else subtleBorder,
                                animationSpec = tween(180),
                                label = "modBorder_${block.name}",
                            )
                            val iconTint by animateColorAsState(
                                targetValue = if (checked) theme.primary else theme.onMuted,
                                animationSpec = tween(180),
                                label = "modTint_${block.name}",
                            )
                            Row(
                                modifier = Modifier
                                    .weight(1f)
                                    .background(tileBg, shape)
                                    .border(
                                        width = if (checked) 1.25.dp else 0.75.dp,
                                        color = tileBorder,
                                        shape = shape,
                                    )
                                    .clip(shape)
                                    .clickable(enabled = toggleable) { onToggleBlock(block) }
                                    .padding(horizontal = 8.dp, vertical = 7.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                ModuleMiniThumbnail(
                                    block = block,
                                    primary = iconTint,
                                    surface = if (theme.isDark) Color(0xFF131820) else Color.White,
                                )
                                Spacer(modifier = Modifier.width(7.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = block.label,
                                        fontSize = 12.sp,
                                        color = if (toggleable) theme.onBackground else theme.onMuted,
                                        fontWeight = if (checked) FontWeight.Bold else FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        text = shortMetric,
                                        fontSize = 10.sp,
                                        color = if (checked) theme.primary else theme.onMuted,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                VectorCheckBadge(
                                    checked = checked,
                                    toggleable = toggleable,
                                    primaryColor = theme.primary,
                                    checkColor = if (theme.isDark) Color(0xFF06161B) else Color.White,
                                    uncheckedColor = subtleBorder,
                                    size = 18.dp,
                                )
                            }
                        }
                        if (pair.size == 1) {
                            Spacer(modifier = Modifier.weight(1f))
                        }
                    }
                }
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth().padding(top = 2.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (snapshot.works.worksWall.isNotEmpty()) {
                Text(
                    text = "挑选作品封面 ›",
                    style = MaterialTheme.typography.labelSmall,
                    color = theme.primary,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .clickable { onOpenWorkWallPicker() }
                        .padding(horizontal = 6.dp, vertical = 4.dp),
                )
            }
            if (options.rejectionInsights != null) {
                Text(
                    text = "审核样本口径说明 ›",
                    style = MaterialTheme.typography.labelSmall,
                    color = theme.onMuted,
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .clickable { onOpenRejectionMethodology() }
                        .padding(horizontal = 6.dp, vertical = 4.dp),
                )
            }
        }
    }
}

private fun moduleCompactMetric(
    block: AnnualShareBlockId,
    snapshot: AnnualReportSnapshot,
    options: AnnualShareOptions,
    status: AnnualReportModuleRegistry.ShareBlockStatus,
): String {
    if (status == AnnualReportModuleRegistry.ShareBlockStatus.EMPTY) return "暂无数据"
    if (status == AnnualReportModuleRegistry.ShareBlockStatus.UNAVAILABLE) return "暂不可用"
    return when (block) {
        AnnualShareBlockId.HERO_SUMMARY -> "${snapshot.totalContributions} 条 · ${snapshot.activeDaysCount} 天"
        AnnualShareBlockId.MONTHLY_WAVEFORM -> "峰值 ${snapshot.peakMonth} 月"
        AnnualShareBlockId.HEATMAP_365 -> "连签 ${snapshot.longestStreakDays} 天"
        AnnualShareBlockId.FOUR_SEASONS -> "四季度节奏"
        AnnualShareBlockId.DOMAIN_VINYL -> "${snapshot.typeDistribution.size} 类领域"
        AnnualShareBlockId.FEATURED_WORKS -> "${snapshot.works.topArtists.size} 艺人 · ${snapshot.works.topWorks.size} 作品"
        AnnualShareBlockId.WORK_WALL -> "${snapshot.works.worksWall.size} 件封面"
        AnnualShareBlockId.AUDIT_SUMMARY -> "通过 ${snapshot.audit.approvedCount} · 云贝 +${snapshot.audit.totalYunbei}"
        AnnualShareBlockId.MILESTONES -> "${snapshot.milestones.size} 项节点"
        AnnualShareBlockId.POINTS_JOURNEY -> "净增 ${snapshot.points.netPoints} 分"
        AnnualShareBlockId.ANNUAL_REJECTION_INSIGHTS -> "归档 ${options.rejectionInsights?.archivedNoticeCount ?: 0} 条"
    }
}

@Composable
private fun VectorCheckBadge(
    checked: Boolean,
    toggleable: Boolean,
    primaryColor: Color,
    checkColor: Color,
    uncheckedColor: Color,
    size: Dp = 18.dp,
) {
    val bgColor by animateColorAsState(
        targetValue = when {
            checked -> primaryColor
            toggleable -> uncheckedColor
            else -> Color.Transparent
        },
        animationSpec = tween(180),
        label = "vectorCheckBg",
    )
    Canvas(
        modifier = Modifier
            .size(size)
            .clip(CircleShape)
            .background(bgColor),
    ) {
        if (checked) {
            val w = this.size.width
            val h = this.size.height
            val path = Path().apply {
                moveTo(w * 0.27f, h * 0.52f)
                lineTo(w * 0.44f, h * 0.69f)
                lineTo(w * 0.74f, h * 0.34f)
            }
            drawPath(
                path = path,
                color = checkColor,
                style = Stroke(
                    width = (w * 0.125f).coerceAtLeast(1.8f),
                    cap = StrokeCap.Round,
                    join = StrokeJoin.Round,
                ),
            )
        }
    }
}

@Composable
private fun ModuleMiniThumbnail(
    block: AnnualShareBlockId,
    primary: Color,
    surface: Color,
) {
    Canvas(
        modifier = Modifier
            .size(34.dp)
            .clip(RoundedCornerShape(9.dp))
            .background(surface),
    ) {
        val w = size.width
        val h = size.height
        val pad = w * 0.15f
        val innerW = w - pad * 2f
        val innerH = h - pad * 2f
        val cr = CornerRadius(w * 0.08f, w * 0.08f)
        val strokeW = (w * 0.085f).coerceAtLeast(2.2f)
        when (block) {
            AnnualShareBlockId.HERO_SUMMARY -> {
                // 大数字主块 + 底部 3 列指标条
                drawRoundRect(primary, Offset(pad, pad), Size(innerW * 0.68f, innerH * 0.44f), cr)
                drawRoundRect(primary.copy(alpha = 0.28f), Offset(pad + innerW * 0.74f, pad), Size(innerW * 0.26f, innerH * 0.44f), cr)
                val segW = (innerW - w * 0.08f) / 3f
                for (i in 0..2) {
                    drawRoundRect(
                        primary.copy(alpha = 0.45f + i * 0.15f),
                        Offset(pad + i * (segW + w * 0.04f), pad + innerH * 0.60f),
                        Size(segW, innerH * 0.36f),
                        CornerRadius(w * 0.05f, w * 0.05f),
                    )
                }
            }
            AnnualShareBlockId.MONTHLY_WAVEFORM -> {
                // 5 根等比例柱状波形
                val heights = listOf(0.38f, 0.66f, 0.48f, 0.94f, 0.58f)
                val gap = innerW * 0.06f
                val bw = (innerW - gap * (heights.size - 1)) / heights.size
                heights.forEachIndexed { i, r ->
                    val bh = innerH * r
                    drawRoundRect(
                        primary.copy(alpha = if (i == 3) 1f else 0.72f),
                        Offset(pad + i * (bw + gap), pad + innerH - bh),
                        Size(bw, bh),
                        CornerRadius(bw * 0.32f, bw * 0.32f),
                    )
                }
            }
            AnnualShareBlockId.HEATMAP_365 -> {
                // 4×3 居中比例热力格矩阵
                val cols = 4
                val rows = 3
                val gap = innerW * 0.08f
                val cellW = (innerW - gap * (cols - 1)) / cols
                val cellH = (innerH - gap * (rows - 1)) / rows
                val alphas = floatArrayOf(0.30f, 0.65f, 0.95f, 0.42f, 0.80f, 0.35f, 0.55f, 0.95f, 0.45f, 0.88f, 0.70f, 0.32f)
                for (r in 0 until rows) {
                    for (c in 0 until cols) {
                        drawRoundRect(
                            primary.copy(alpha = alphas[r * cols + c]),
                            Offset(pad + c * (cellW + gap), pad + r * (cellH + gap)),
                            Size(cellW, cellH),
                            CornerRadius(cellW * 0.28f, cellW * 0.28f),
                        )
                    }
                }
            }
            AnnualShareBlockId.FOUR_SEASONS -> {
                // 四象限季节卡片
                val gap = innerW * 0.10f
                val cellW = (innerW - gap) / 2f
                val cellH = (innerH - gap) / 2f
                val alphas = floatArrayOf(0.42f, 0.95f, 0.68f, 0.32f)
                for (r in 0..1) {
                    for (c in 0..1) {
                        drawRoundRect(
                            primary.copy(alpha = alphas[r * 2 + c]),
                            Offset(pad + c * (cellW + gap), pad + r * (cellH + gap)),
                            Size(cellW, cellH),
                            CornerRadius(w * 0.07f, w * 0.07f),
                        )
                    }
                }
            }
            AnnualShareBlockId.DOMAIN_VINYL -> {
                // 黑胶唱片同心环
                val cx = w / 2f
                val cy = h / 2f
                drawCircle(primary.copy(alpha = 0.24f), radius = innerW * 0.48f, center = Offset(cx, cy))
                drawCircle(primary, radius = innerW * 0.44f, center = Offset(cx, cy), style = Stroke(width = strokeW * 0.85f))
                drawCircle(primary.copy(alpha = 0.55f), radius = innerW * 0.26f, center = Offset(cx, cy), style = Stroke(width = strokeW * 0.55f))
                drawCircle(primary, radius = innerW * 0.11f, center = Offset(cx, cy))
            }
            AnnualShareBlockId.FEATURED_WORKS -> {
                // 左侧封面块 + 右侧双行标题线
                val coverS = innerH * 0.72f
                val coverY = (h - coverS) / 2f
                drawRoundRect(primary, Offset(pad, coverY), Size(coverS, coverS), CornerRadius(w * 0.08f, w * 0.08f))
                val lx = pad + coverS + innerW * 0.10f
                val lw = (w - pad - lx).coerceAtLeast(4f)
                drawRoundRect(primary.copy(alpha = 0.85f), Offset(lx, coverY + coverS * 0.16f), Size(lw, innerH * 0.18f), cr)
                drawRoundRect(primary.copy(alpha = 0.42f), Offset(lx, coverY + coverS * 0.56f), Size(lw * 0.72f, innerH * 0.16f), cr)
            }
            AnnualShareBlockId.WORK_WALL -> {
                // 非对称 2×2 拼贴画墙（左上主封 + 右/下辅封）
                val gap = innerW * 0.09f
                val heroS = innerW * 0.56f
                val sideW = innerW - heroS - gap
                val sideH = (heroS - gap) / 2f
                drawRoundRect(primary, Offset(pad, pad), Size(heroS, heroS), CornerRadius(w * 0.08f, w * 0.08f))
                drawRoundRect(primary.copy(alpha = 0.62f), Offset(pad + heroS + gap, pad), Size(sideW, sideH), CornerRadius(w * 0.06f, w * 0.06f))
                drawRoundRect(primary.copy(alpha = 0.42f), Offset(pad + heroS + gap, pad + sideH + gap), Size(sideW, sideH), CornerRadius(w * 0.06f, w * 0.06f))
                drawRoundRect(primary.copy(alpha = 0.52f), Offset(pad, pad + heroS + gap), Size(innerW, innerH - heroS - gap), CornerRadius(w * 0.06f, w * 0.06f))
            }
            AnnualShareBlockId.AUDIT_SUMMARY -> {
                // Donut 环形进度图
                val diameter = innerW * 0.84f
                val topLeft = Offset((w - diameter) / 2f, (h - diameter) / 2f)
                drawCircle(primary.copy(alpha = 0.24f), radius = diameter / 2f, center = Offset(w / 2f, h / 2f), style = Stroke(width = strokeW * 1.25f))
                drawArc(
                    color = primary,
                    startAngle = -90f,
                    sweepAngle = 285f,
                    useCenter = false,
                    topLeft = topLeft,
                    size = Size(diameter, diameter),
                    style = Stroke(width = strokeW * 1.25f, cap = StrokeCap.Round),
                )
            }
            AnnualShareBlockId.MILESTONES -> {
                // 垂直时间轴 + 3 个节点与横线
                val axisX = pad + innerW * 0.14f
                drawLine(
                    color = primary.copy(alpha = 0.35f),
                    start = Offset(axisX, pad + innerH * 0.12f),
                    end = Offset(axisX, pad + innerH * 0.88f),
                    strokeWidth = strokeW * 0.6f,
                    cap = StrokeCap.Round,
                )
                val ys = floatArrayOf(0.18f, 0.50f, 0.82f)
                val widths = floatArrayOf(0.68f, 0.52f, 0.62f)
                ys.forEachIndexed { idx, frac ->
                    val cy = pad + innerH * frac
                    drawCircle(primary, radius = w * 0.065f, center = Offset(axisX, cy))
                    drawRoundRect(
                        primary.copy(alpha = if (idx == 0) 0.90f else 0.55f),
                        Offset(axisX + innerW * 0.16f, cy - innerH * 0.07f),
                        Size(innerW * widths[idx], innerH * 0.14f),
                        cr,
                    )
                }
            }
            AnnualShareBlockId.POINTS_JOURNEY -> {
                // 上升折线趋势图
                val path = Path().apply {
                    moveTo(pad, pad + innerH * 0.78f)
                    lineTo(pad + innerW * 0.34f, pad + innerH * 0.48f)
                    lineTo(pad + innerW * 0.62f, pad + innerH * 0.62f)
                    lineTo(pad + innerW, pad + innerH * 0.18f)
                }
                drawPath(
                    path = path,
                    color = primary,
                    style = Stroke(width = strokeW * 1.1f, cap = StrokeCap.Round, join = StrokeJoin.Round),
                )
                drawCircle(primary, radius = w * 0.075f, center = Offset(pad + innerW, pad + innerH * 0.18f))
            }
            AnnualShareBlockId.ANNUAL_REJECTION_INSIGHTS -> {
                // 3 条比例水平条形分布
                val widths = floatArrayOf(0.92f, 0.64f, 0.42f)
                val barH = innerH * 0.22f
                val gap = (innerH - barH * 3f) / 2f
                widths.forEachIndexed { idx, frac ->
                    drawRoundRect(
                        primary.copy(alpha = 0.92f - idx * 0.24f),
                        Offset(pad, pad + idx * (barH + gap)),
                        Size(innerW * frac, barH),
                        CornerRadius(barH / 2f, barH / 2f),
                    )
                }
            }
        }
    }
}

private fun moduleLiveSummary(
    block: AnnualShareBlockId,
    snapshot: AnnualReportSnapshot,
    options: AnnualShareOptions,
    status: AnnualReportModuleRegistry.ShareBlockStatus,
): String {
    if (status == AnnualReportModuleRegistry.ShareBlockStatus.EMPTY) return "当前年度暂无该项数据"
    if (status == AnnualReportModuleRegistry.ShareBlockStatus.UNAVAILABLE) return "数据源暂不可用"
    return when (block) {
        AnnualShareBlockId.HERO_SUMMARY -> "全年共建 ${snapshot.totalContributions} 条 · 活跃 ${snapshot.activeDaysCount} 天"
        AnnualShareBlockId.MONTHLY_WAVEFORM -> "12 个月节奏曲线 · 峰值 ${snapshot.peakMonth} 月"
        AnnualShareBlockId.HEATMAP_365 -> "365 天活跃矩阵 · 最长连续 ${snapshot.longestStreakDays} 天"
        AnnualShareBlockId.FOUR_SEASONS -> "春/夏/秋/冬四季度活跃画像"
        AnnualShareBlockId.DOMAIN_VINYL -> "涵盖 ${snapshot.typeDistribution.size} 类贡献领域分布"
        AnnualShareBlockId.FEATURED_WORKS -> "高频共建艺人 ${snapshot.works.topArtists.size} 位 · 代表作品 ${snapshot.works.topWorks.size} 件"
        AnnualShareBlockId.WORK_WALL -> "共 ${snapshot.works.worksWall.size} 件真实封面 · 风格：${options.workWallConfig.theme.label}"
        AnnualShareBlockId.AUDIT_SUMMARY -> "通过 ${snapshot.audit.approvedCount} · 云贝 +${snapshot.audit.totalYunbei}（独立统计）"
        AnnualShareBlockId.MILESTONES -> "共 ${snapshot.milestones.size} 项年度里程碑节点"
        AnnualShareBlockId.POINTS_JOURNEY -> "获得 +${snapshot.points.earnedPoints} · 消耗 -${snapshot.points.spentPoints} · 净增 ${snapshot.points.netPoints}（非余额）"
        AnnualShareBlockId.ANNUAL_REJECTION_INSIGHTS -> "本机已归档样本 ${options.rejectionInsights?.archivedNoticeCount ?: 0} 条"
    }
}

@Composable
private fun StyleAndBentoInspectorContent(
    availableFormats: List<AnnualShareCardFormat>,
    options: AnnualShareOptions,
    theme: StoryVisualTheme,
    tileSurface: Color,
    sheetSurface: Color,
    subtleBorder: Color,
    exportingCsv: Boolean,
    onSelectFormat: (AnnualShareCardFormat) -> Unit,
    onSelectLayoutPreset: (AnnualShareCardLayoutEngine.LayoutPreset) -> Unit,
    onSelectTheme: (AnnualShareTheme) -> Unit,
    onToggleIncludeNickname: (Boolean) -> Unit,
    onExportCsv: () -> Unit,
    onRegenerate: () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        // 2×3 比例画幅网格：6 种画幅一屏全览，杜绝右侧裁切
        Text("画幅比例", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = theme.onMuted)
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            availableFormats.chunked(3).forEach { rowFormats ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    rowFormats.forEach { fmt ->
                        val selected = options.format == fmt
                        val shape = RoundedCornerShape(11.dp)
                        val shortName = when (fmt) {
                            AnnualShareCardFormat.STORY_9_16 -> "9:16 竖版"
                            AnnualShareCardFormat.SQUARE_1_1 -> "1:1 方图"
                            AnnualShareCardFormat.HEATMAP_4_5 -> "4:5 热力"
                            AnnualShareCardFormat.LANDSCAPE_3_2 -> "3:2 横版"
                            AnnualShareCardFormat.LANDSCAPE_16_9 -> "16:9 宽屏"
                            AnnualShareCardFormat.WORKS_9_16 -> "9:16 作品墙"
                        }
                        Row(
                            modifier = Modifier
                                .weight(1f)
                                .background(
                                    color = if (selected) theme.primary.copy(alpha = if (theme.isDark) 0.20f else 0.11f) else tileSurface,
                                    shape = shape,
                                )
                                .border(if (selected) 1.2.dp else 0.75.dp, if (selected) theme.primary else subtleBorder, shape)
                                .clip(shape)
                                .clickable { onSelectFormat(fmt) }
                                .padding(horizontal = 7.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center,
                        ) {
                            val rw = when {
                                fmt == AnnualShareCardFormat.LANDSCAPE_16_9 -> 16.dp
                                fmt.isLandscape -> 14.dp
                                fmt == AnnualShareCardFormat.SQUARE_1_1 -> 12.dp
                                else -> 9.dp
                            }
                            val rh = when {
                                fmt == AnnualShareCardFormat.LANDSCAPE_16_9 -> 9.dp
                                fmt.isLandscape -> 10.dp
                                fmt == AnnualShareCardFormat.SQUARE_1_1 -> 12.dp
                                else -> 14.dp
                            }
                            Box(
                                modifier = Modifier
                                    .size(width = rw, height = rh)
                                    .clip(RoundedCornerShape(2.dp))
                                    .border(1.4.dp, if (selected) theme.primary else theme.onMuted, RoundedCornerShape(2.dp)),
                            )
                            Spacer(modifier = Modifier.width(5.dp))
                            Text(
                                text = shortName,
                                fontSize = 11.sp,
                                color = if (selected) theme.primary else theme.onBackground,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    repeat(3 - rowFormats.size) {
                        Spacer(modifier = Modifier.weight(1f))
                    }
                }
            }
        }

        // Bento 分段选择器
        Text("Bento 排版", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = theme.onMuted)
        val bentoTrackShape = RoundedCornerShape(11.dp)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(tileSurface, bentoTrackShape)
                .clip(bentoTrackShape)
                .padding(3.dp),
            horizontalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            AnnualShareCardLayoutEngine.LayoutPreset.entries.forEach { preset ->
                val selected = options.layoutPreset == preset
                val segShape = RoundedCornerShape(8.dp)
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .background(if (selected) sheetSurface else Color.Transparent, segShape)
                        .clip(segShape)
                        .clickable { onSelectLayoutPreset(preset) }
                        .padding(vertical = 7.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = preset.label,
                        fontSize = 11.5.sp,
                        color = if (selected) theme.primary else theme.onMuted,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                        maxLines = 1,
                        softWrap = false,
                    )
                }
            }
        }

        // 4 色点主题胶囊（等宽铺满，无裁剪）
        Text("海报主题", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = theme.onMuted)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            AnnualShareTheme.entries.forEach { t ->
                val selected = options.theme == t
                val dotColor = when (t) {
                    AnnualShareTheme.FOLLOW_APP -> theme.primary
                    AnnualShareTheme.WARM_GOLD_VINYL -> Color(0xFFC89B54)
                    AnnualShareTheme.SPECTRUM_CYAN -> Color(0xFF14B8C4)
                    AnnualShareTheme.DAYLIGHT_PAPER -> Color(0xFFECE6D9)
                }
                val shortThemeLabel = when (t) {
                    AnnualShareTheme.FOLLOW_APP -> "随应用"
                    AnnualShareTheme.WARM_GOLD_VINYL -> "黑胶金"
                    AnnualShareTheme.SPECTRUM_CYAN -> "频谱青"
                    AnnualShareTheme.DAYLIGHT_PAPER -> "日光纸"
                }
                val shape = RoundedCornerShape(10.dp)
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .background(
                            color = if (selected) theme.primary.copy(alpha = if (theme.isDark) 0.20f else 0.11f) else tileSurface,
                            shape = shape,
                        )
                        .border(if (selected) 1.2.dp else 0.75.dp, if (selected) theme.primary else subtleBorder, shape)
                        .clip(shape)
                        .clickable { onSelectTheme(t) }
                        .padding(horizontal = 6.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center,
                ) {
                    Box(
                        modifier = Modifier
                            .size(10.dp)
                            .background(dotColor, CircleShape)
                            .border(0.6.dp, subtleBorder, CircleShape),
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = shortThemeLabel,
                        fontSize = 11.sp,
                        color = if (selected) theme.primary else theme.onBackground,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                        maxLines = 1,
                    )
                }
            }
        }

        // 底部轻选项行：昵称开关 + 导出 CSV + 重新生成
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("落款昵称", fontSize = 12.sp, color = theme.onBackground, fontWeight = FontWeight.Medium)
                Switch(checked = options.includeNickname, onCheckedChange = onToggleIncludeNickname)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                StudioSmallActionPill(
                    label = if (exportingCsv) "导出中…" else "导出 CSV",
                    highlighted = false,
                    primaryColor = theme.primary,
                    onBackground = theme.onBackground,
                    borderColor = subtleBorder,
                    isDark = theme.isDark,
                    onClick = { if (!exportingCsv) onExportCsv() },
                )
                StudioSmallActionPill(
                    label = "刷新",
                    highlighted = false,
                    primaryColor = theme.primary,
                    onBackground = theme.onBackground,
                    borderColor = subtleBorder,
                    isDark = theme.isDark,
                    onClick = onRegenerate,
                )
            }
        }
    }
}

@Composable
private fun WorkWallArtInspectorContent(
    snapshot: AnnualReportSnapshot,
    options: AnnualShareOptions,
    visibleWorksCount: Int,
    theme: StoryVisualTheme,
    tileSurface: Color,
    subtleBorder: Color,
    onUpdateWorkWallConfig: (AnnualWorkWallEngine.WallConfig) -> Unit,
    onOpenPicker: () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("作品墙艺术主题", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = theme.onMuted)
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            AnnualWorkWallEngine.WallTheme.entries.forEach { wt ->
                val selected = options.workWallConfig.theme == wt
                val shape = RoundedCornerShape(12.dp)
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier
                        .weight(1f)
                        .background(
                            color = if (selected) theme.primary.copy(alpha = if (theme.isDark) 0.20f else 0.11f) else tileSurface,
                            shape = shape,
                        )
                        .border(if (selected) 1.2.dp else 0.75.dp, if (selected) theme.primary else subtleBorder, shape)
                        .clip(shape)
                        .clickable { onUpdateWorkWallConfig(options.workWallConfig.copy(theme = wt)) }
                        .padding(horizontal = 8.dp, vertical = 7.dp),
                ) {
                    WallThemeMiniPreview(
                        wallTheme = wt,
                        selected = selected,
                        primary = theme.primary,
                        muted = theme.onMuted,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(34.dp),
                    )
                    Spacer(modifier = Modifier.height(5.dp))
                    Text(
                        text = wt.label,
                        fontSize = 11.5.sp,
                        color = if (selected) theme.primary else theme.onBackground,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                    )
                }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            AnnualWorkWallEngine.WallMode.entries.forEach { m ->
                StudioSmallActionPill(
                    label = m.label,
                    highlighted = options.workWallConfig.mode == m,
                    primaryColor = theme.primary,
                    onBackground = theme.onBackground,
                    borderColor = subtleBorder,
                    isDark = theme.isDark,
                    onClick = { onUpdateWorkWallConfig(options.workWallConfig.copy(mode = m)) },
                )
            }
            Spacer(modifier = Modifier.weight(1f))
            StudioSmallActionPill(
                label = "管理封面 ($visibleWorksCount/${snapshot.works.worksWall.size}) ›",
                highlighted = true,
                primaryColor = theme.primary,
                onBackground = theme.onBackground,
                borderColor = subtleBorder,
                isDark = theme.isDark,
                onClick = onOpenPicker,
            )
        }
    }
}

@Composable
private fun WallThemeMiniPreview(
    wallTheme: AnnualWorkWallEngine.WallTheme,
    selected: Boolean,
    primary: Color,
    muted: Color,
    modifier: Modifier = Modifier,
) {
    val accent = if (selected) primary else muted.copy(alpha = 0.72f)
    val fillSoft = accent.copy(alpha = if (selected) 0.34f else 0.18f)
    val fillStrong = accent.copy(alpha = if (selected) 0.68f else 0.34f)
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val r = CornerRadius(4f, 4f)
        when (wallTheme) {
            AnnualWorkWallEngine.WallTheme.ARCHIVE -> {
                // 4×2 高密度编号档案网格示意
                val cols = 4
                val rows = 2
                val gap = 4f
                val cw = (w - gap * (cols - 1)) / cols
                val ch = (h - gap * (rows - 1)) / rows
                for (row in 0 until rows) {
                    for (col in 0 until cols) {
                        val x = col * (cw + gap)
                        val y = row * (ch + gap)
                        drawRoundRect(
                            color = if ((row + col) % 2 == 0) fillStrong else fillSoft,
                            topLeft = Offset(x, y),
                            size = Size(cw, ch),
                            cornerRadius = r,
                        )
                        drawCircle(
                            color = accent,
                            radius = 1.6f,
                            center = Offset(x + 4f, y + 4f),
                        )
                    }
                }
            }

            AnnualWorkWallEngine.WallTheme.COLLAGE -> {
                // 动态不对称主视觉焦点 + 右侧伴随拼贴块示意
                val gap = 4f
                val heroW = w * 0.56f
                drawRoundRect(
                    color = fillStrong,
                    topLeft = Offset(0f, 0f),
                    size = Size(heroW, h),
                    cornerRadius = CornerRadius(5f, 5f),
                )
                drawRoundRect(
                    color = accent,
                    topLeft = Offset(0f, 0f),
                    size = Size(heroW, h),
                    cornerRadius = CornerRadius(5f, 5f),
                    style = Stroke(width = 1.5f),
                )
                val rightX = heroW + gap
                val rightW = (w - rightX).coerceAtLeast(4f)
                val topH = (h - gap) * 0.55f
                val botH = (h - gap) - topH
                drawRoundRect(
                    color = fillSoft,
                    topLeft = Offset(rightX, 0f),
                    size = Size(rightW, topH),
                    cornerRadius = r,
                )
                val halfRightW = (rightW - gap) * 0.5f
                drawRoundRect(
                    color = fillSoft,
                    topLeft = Offset(rightX, topH + gap),
                    size = Size(halfRightW, botH),
                    cornerRadius = r,
                )
                drawRoundRect(
                    color = fillStrong.copy(alpha = 0.55f),
                    topLeft = Offset(rightX + halfRightW + gap, topH + gap),
                    size = Size(halfRightW, botH),
                    cornerRadius = r,
                )
            }

            AnnualWorkWallEngine.WallTheme.VINYL -> {
                // 双层木纹陈列架 + 黑胶封套 + 露边圆盘示意
                val slotW = (w - 8f) / 3f
                val sleeveH = h * 0.72f
                val sleeveW = (slotW * 0.68f).coerceAtMost(sleeveH)
                val topY = (h - sleeveH) * 0.35f
                for (i in 0 until 3) {
                    val x = i * (slotW + 4f) + 2f
                    val discR = sleeveH * 0.44f
                    drawCircle(
                        color = accent.copy(alpha = if (selected) 0.52f else 0.30f),
                        radius = discR,
                        center = Offset(x + sleeveW + discR * 0.36f, topY + sleeveH * 0.5f),
                    )
                    drawCircle(
                        color = primary.copy(alpha = 0.9f),
                        radius = discR * 0.28f,
                        center = Offset(x + sleeveW + discR * 0.36f, topY + sleeveH * 0.5f),
                    )
                    drawRoundRect(
                        color = fillStrong,
                        topLeft = Offset(x, topY),
                        size = Size(sleeveW, sleeveH),
                        cornerRadius = r,
                    )
                }
                // 底部托架线
                drawRoundRect(
                    color = accent.copy(alpha = 0.65f),
                    topLeft = Offset(0f, topY + sleeveH + 2.5f),
                    size = Size(w, 3f),
                    cornerRadius = CornerRadius(2f, 2f),
                )
            }
        }
    }
}

/**
 * 升级版 3 列作品画廊弹窗（Demo B 正式转正）：
 * - 原生 SharedTransitionLayout（稳定 key `work_<key>`）点击放大封面详情；
 * - 返回网格保留 LazyGridState 滚动位置与多选状态；
 * - 分类筛选、全选 / 恢复精选 / 清空、选中数量实时同步到海报与 PNG。
 */
@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
private fun WorkWallGalleryModalV3(
    works: List<AnnualWorkStat>,
    config: AnnualWorkWallEngine.WallConfig,
    imageMap: Map<String, Bitmap>,
    gridState: LazyGridState,
    selectedFilterIdx: Int,
    onFilterIdxChange: (Int) -> Unit,
    theme: StoryVisualTheme,
    onUpdateConfig: (AnnualWorkWallEngine.WallConfig) -> Unit,
    onDismiss: () -> Unit,
) {
    val view = LocalView.current
    val filterLabels = remember { listOf("全部", "已选", "专辑", "歌曲") }
    var zoomedWork by remember { mutableStateOf<AnnualWorkStat?>(null) }

    val selectedCount = remember(works, config.excludedKeys) {
        works.count { it.key !in config.excludedKeys }
    }
    val filteredWorks = remember(works, config.excludedKeys, selectedFilterIdx) {
        when (selectedFilterIdx) {
            1 -> works.filter { it.key !in config.excludedKeys }
            2 -> works.filter { it.key.startsWith("album:") || it.resolvedAlbumId > 0L }
            3 -> works.filter { !it.key.startsWith("album:") }
            else -> works
        }
    }

    // 使用稳定固定高度的底部 Dialog 替代 ModalBottomSheet，彻底根治与 LazyVerticalGrid + SharedTransitionLayout 嵌套滚动冲突导致的抽屉上下跳动闪变
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false,
        ),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.54f))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onDismiss,
                ),
            contentAlignment = Alignment.BottomCenter,
        ) {
            val sheetShape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .fillMaxHeight(0.88f)
                    .background(theme.surfaceCard, sheetShape)
                    .clip(sheetShape)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = {},
                    )
                    .navigationBarsPadding()
                    .padding(horizontal = 18.dp),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 10.dp, bottom = 10.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Box(
                        modifier = Modifier
                            .width(38.dp)
                            .height(4.dp)
                            .clip(CircleShape)
                            .background(theme.onMuted.copy(alpha = 0.30f)),
                    )
                }
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "年度作品画廊",
                        style = MaterialTheme.typography.titleMedium,
                        color = theme.onBackground,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        text = "已选 $selectedCount / ${works.size} 件 · 点封面切换选中 · 点「放大」查看详情",
                        style = MaterialTheme.typography.labelSmall,
                        color = theme.onMuted,
                    )
                }
                StudioSmallActionPill(
                    label = "完成",
                    highlighted = true,
                    primaryColor = theme.primary,
                    onBackground = theme.onBackground,
                    borderColor = theme.border,
                    isDark = theme.isDark,
                    onClick = onDismiss,
                )
            }

            Spacer(modifier = Modifier.height(10.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                StudioSmallActionPill(
                    label = "全选",
                    highlighted = selectedCount == works.size,
                    primaryColor = theme.primary,
                    onBackground = theme.onBackground,
                    borderColor = theme.border,
                    isDark = theme.isDark,
                    onClick = { onUpdateConfig(config.copy(excludedKeys = emptySet())) },
                )
                StudioSmallActionPill(
                    label = "恢复精选",
                    highlighted = false,
                    primaryColor = theme.primary,
                    onBackground = theme.onBackground,
                    borderColor = theme.border,
                    isDark = theme.isDark,
                    onClick = { onUpdateConfig(config.copy(excludedKeys = works.drop(9).map { it.key }.toSet())) },
                )
                StudioSmallActionPill(
                    label = "清空",
                    highlighted = selectedCount == 0,
                    primaryColor = theme.primary,
                    onBackground = theme.onBackground,
                    borderColor = theme.border,
                    isDark = theme.isDark,
                    onClick = { onUpdateConfig(config.copy(excludedKeys = works.map { it.key }.toSet())) },
                )
            }

            Spacer(modifier = Modifier.height(8.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                filterLabels.forEachIndexed { idx, label ->
                    StudioSmallActionPill(
                        label = label,
                        highlighted = selectedFilterIdx == idx,
                        primaryColor = theme.primary,
                        onBackground = theme.onBackground,
                        borderColor = theme.border,
                        isDark = theme.isDark,
                        onClick = { onFilterIdxChange(idx) },
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            SharedTransitionLayout(modifier = Modifier.weight(1f)) {
                AnimatedContent(
                    targetState = zoomedWork,
                    label = "workWallGallerySharedTransition",
                ) { activeZoom ->
                    if (activeZoom == null) {
                        LazyVerticalGrid(
                            columns = GridCells.Fixed(3),
                            state = gridState,
                            modifier = Modifier.fillMaxSize(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                            contentPadding = PaddingValues(bottom = 24.dp),
                        ) {
                            items(filteredWorks, key = { it.key }) { work ->
                                val selected = work.key !in config.excludedKeys
                                val bmp = remember(work.coverUrl, imageMap) {
                                    if (work.coverUrl.isNotBlank()) {
                                        imageMap[work.coverUrl]
                                            ?: runCatching { CoverLoader.get().cachedBitmap(work.coverUrl, 220) }.getOrNull()
                                    } else {
                                        null
                                    }
                                }
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(14.dp))
                                        .alpha(if (selected) 1f else 0.50f)
                                        .clickable {
                                            HapticsManager.tap(view)
                                            val next = LinkedHashSet(config.excludedKeys)
                                            if (selected) next.add(work.key) else next.remove(work.key)
                                            onUpdateConfig(config.copy(excludedKeys = next))
                                        },
                                ) {
                                    val shape = RoundedCornerShape(14.dp)
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .aspectRatio(1f)
                                            .sharedElement(
                                                sharedContentState = rememberSharedContentState(key = "work_${work.key}"),
                                                animatedVisibilityScope = this@AnimatedContent,
                                            )
                                            .background(theme.surfaceElevated, shape)
                                            .clip(shape)
                                            .border(
                                                width = if (selected) 2.2.dp else 1.dp,
                                                color = if (selected) theme.primary else theme.border,
                                                shape = shape,
                                            ),
                                    ) {
                                        if (bmp != null && !bmp.isRecycled) {
                                            Image(
                                                bitmap = bmp.asImageBitmap(),
                                                contentDescription = work.name,
                                                contentScale = ContentScale.Crop,
                                                modifier = Modifier.fillMaxSize(),
                                            )
                                        }
                                        Box(
                                            modifier = Modifier
                                                .align(Alignment.TopEnd)
                                                .padding(6.dp),
                                        ) {
                                            VectorCheckBadge(
                                                checked = selected,
                                                toggleable = true,
                                                primaryColor = theme.primary,
                                                checkColor = if (theme.isDark) Color(0xFF06161B) else Color.White,
                                                uncheckedColor = Color.Black.copy(alpha = 0.52f),
                                                size = 20.dp,
                                            )
                                        }
                                        Text(
                                            text = "放大",
                                            color = Color.White,
                                            fontSize = 10.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            modifier = Modifier
                                                .align(Alignment.BottomEnd)
                                                .padding(5.dp)
                                                .clip(RoundedCornerShape(6.dp))
                                                .background(Color.Black.copy(alpha = 0.62f))
                                                .clickable { zoomedWork = work }
                                                .padding(horizontal = 6.dp, vertical = 2.dp),
                                        )
                                    }
                                    Spacer(modifier = Modifier.height(5.dp))
                                    Text(
                                        text = work.name,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = theme.onBackground,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                        lineHeight = 14.sp,
                                    )
                                    Text(
                                        text = "共建 ${work.count} 次",
                                        fontSize = 10.sp,
                                        color = theme.onMuted,
                                    )
                                }
                            }
                        }
                    } else {
                        val selected = activeZoom.key !in config.excludedKeys
                        val bmp = remember(activeZoom.coverUrl, imageMap) {
                            if (activeZoom.coverUrl.isNotBlank()) {
                                imageMap[activeZoom.coverUrl]
                                    ?: runCatching { CoverLoader.get().cachedBitmap(activeZoom.coverUrl, 220) }.getOrNull()
                            } else {
                                null
                            }
                        }
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .verticalScroll(rememberScrollState()),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            val zoomShape = RoundedCornerShape(22.dp)
                            Box(
                                modifier = Modifier
                                    .size(236.dp)
                                    .sharedElement(
                                        sharedContentState = rememberSharedContentState(key = "work_${activeZoom.key}"),
                                        animatedVisibilityScope = this@AnimatedContent,
                                    )
                                    .background(theme.surfaceElevated, zoomShape)
                                    .clip(zoomShape)
                                    .border(2.dp, theme.primary, zoomShape),
                            ) {
                                if (bmp != null && !bmp.isRecycled) {
                                    Image(
                                        bitmap = bmp.asImageBitmap(),
                                        contentDescription = activeZoom.name,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.fillMaxSize(),
                                    )
                                }
                            }
                            Spacer(modifier = Modifier.height(14.dp))
                            Text(
                                text = activeZoom.name,
                                style = MaterialTheme.typography.titleMedium,
                                color = theme.onBackground,
                                fontWeight = FontWeight.Bold,
                                textAlign = TextAlign.Center,
                            )
                            if (activeZoom.artistName.isNotBlank()) {
                                Text(
                                    text = activeZoom.artistName,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = theme.onMuted,
                                )
                            }
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = "全年共建 ${activeZoom.count} 次 · 已通过 ${activeZoom.approvedCount} 次",
                                style = MaterialTheme.typography.labelMedium,
                                color = theme.primary,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Spacer(modifier = Modifier.height(16.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                StudioSmallActionPill(
                                    label = if (selected) "移出作品墙" else "加入作品墙",
                                    highlighted = !selected,
                                    primaryColor = theme.primary,
                                    onBackground = theme.onBackground,
                                    borderColor = theme.border,
                                    isDark = theme.isDark,
                                    onClick = {
                                        val next = LinkedHashSet(config.excludedKeys)
                                        if (selected) next.add(activeZoom.key) else next.remove(activeZoom.key)
                                        onUpdateConfig(config.copy(excludedKeys = next))
                                    },
                                )
                                StudioSmallActionPill(
                                    label = "返回画廊",
                                    highlighted = true,
                                    primaryColor = theme.primary,
                                    onBackground = theme.onBackground,
                                    borderColor = theme.border,
                                    isDark = theme.isDark,
                                    onClick = { zoomedWork = null },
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

private enum class StudioGlyphKind {
    EDIT_MODE,
    GRIP_6DOT,
    MOVE_UP,
    MOVE_DOWN,
    UNDO,
    REDO,
    RESET,
    CHECK,
}

/** 纯 Canvas 矢量微图标，零文字字符替代图标，保证任意 DPI 锐利清晰。 */
@Composable
private fun StudioVectorGlyph(
    kind: StudioGlyphKind,
    tint: Color,
    size: Dp = 13.dp,
) {
    Canvas(modifier = Modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val sw = (w * 0.13f).coerceIn(1.3.dp.toPx(), 2.2.dp.toPx())
        val stroke = Stroke(width = sw, cap = StrokeCap.Round, join = StrokeJoin.Round)
        when (kind) {
            StudioGlyphKind.GRIP_6DOT -> {
                val r = (w * 0.105f).coerceAtLeast(1.3.dp.toPx())
                val xs = floatArrayOf(w * 0.32f, w * 0.68f)
                val ys = floatArrayOf(h * 0.22f, h * 0.50f, h * 0.78f)
                for (y in ys) {
                    for (x in xs) {
                        drawCircle(color = tint, radius = r, center = Offset(x, y))
                    }
                }
            }
            StudioGlyphKind.EDIT_MODE -> {
                val p = Path().apply {
                    moveTo(w * 0.18f, h * 0.82f)
                    lineTo(w * 0.28f, h * 0.58f)
                    lineTo(w * 0.70f, h * 0.16f)
                    lineTo(w * 0.84f, h * 0.30f)
                    lineTo(w * 0.42f, h * 0.72f)
                    close()
                }
                drawPath(path = p, color = tint, style = stroke)
            }
            StudioGlyphKind.MOVE_UP -> {
                val p = Path().apply {
                    moveTo(w * 0.50f, h * 0.82f)
                    lineTo(w * 0.50f, h * 0.20f)
                    moveTo(w * 0.24f, h * 0.44f)
                    lineTo(w * 0.50f, h * 0.18f)
                    lineTo(w * 0.76f, h * 0.44f)
                }
                drawPath(path = p, color = tint, style = stroke)
            }
            StudioGlyphKind.MOVE_DOWN -> {
                val p = Path().apply {
                    moveTo(w * 0.50f, h * 0.18f)
                    lineTo(w * 0.50f, h * 0.80f)
                    moveTo(w * 0.24f, h * 0.56f)
                    lineTo(w * 0.50f, h * 0.82f)
                    lineTo(w * 0.76f, h * 0.56f)
                }
                drawPath(path = p, color = tint, style = stroke)
            }
            StudioGlyphKind.UNDO -> {
                val p = Path().apply {
                    moveTo(w * 0.34f, h * 0.24f)
                    lineTo(w * 0.16f, h * 0.42f)
                    lineTo(w * 0.34f, h * 0.60f)
                    moveTo(w * 0.18f, h * 0.42f)
                    lineTo(w * 0.62f, h * 0.42f)
                    cubicTo(w * 0.84f, h * 0.42f, w * 0.84f, h * 0.76f, w * 0.56f, h * 0.76f)
                    lineTo(w * 0.38f, h * 0.76f)
                }
                drawPath(path = p, color = tint, style = stroke)
            }
            StudioGlyphKind.REDO -> {
                val p = Path().apply {
                    moveTo(w * 0.66f, h * 0.24f)
                    lineTo(w * 0.84f, h * 0.42f)
                    lineTo(w * 0.66f, h * 0.60f)
                    moveTo(w * 0.82f, h * 0.42f)
                    lineTo(w * 0.38f, h * 0.42f)
                    cubicTo(w * 0.16f, h * 0.42f, w * 0.16f, h * 0.76f, w * 0.44f, h * 0.76f)
                    lineTo(w * 0.62f, h * 0.76f)
                }
                drawPath(path = p, color = tint, style = stroke)
            }
            StudioGlyphKind.RESET -> {
                val p = Path().apply {
                    moveTo(w * 0.22f, h * 0.26f)
                    lineTo(w * 0.22f, h * 0.48f)
                    lineTo(w * 0.44f, h * 0.48f)
                }
                drawPath(path = p, color = tint, style = stroke)
                drawArc(
                    color = tint,
                    startAngle = -140f,
                    sweepAngle = 285f,
                    useCenter = false,
                    topLeft = Offset(w * 0.18f, h * 0.18f),
                    size = Size(w * 0.64f, h * 0.64f),
                    style = stroke,
                )
            }
            StudioGlyphKind.CHECK -> {
                val p = Path().apply {
                    moveTo(w * 0.18f, h * 0.54f)
                    lineTo(w * 0.42f, h * 0.76f)
                    lineTo(w * 0.82f, h * 0.26f)
                }
                drawPath(path = p, color = tint, style = stroke)
            }
        }
    }
}

@Composable
private fun StudioVectorActionPill(
    label: String,
    glyph: StudioGlyphKind,
    highlighted: Boolean,
    enabled: Boolean,
    primaryColor: Color,
    onBackground: Color,
    onMuted: Color,
    borderColor: Color,
    isDark: Boolean,
    onClick: () -> Unit,
) {
    val bg = when {
        highlighted -> primaryColor.copy(alpha = if (isDark) 0.24f else 0.15f)
        else -> if (isDark) Color.White.copy(alpha = 0.06f) else Color.Black.copy(alpha = 0.045f)
    }
    val fg = when {
        !enabled -> onMuted.copy(alpha = 0.36f)
        highlighted -> primaryColor
        else -> onBackground
    }
    val shape = RoundedCornerShape(999.dp)
    Row(
        modifier = Modifier
            .background(bg, shape)
            .border(
                width = if (highlighted) 1.dp else 0.75.dp,
                color = if (highlighted) primaryColor.copy(alpha = 0.55f) else borderColor,
                shape = shape,
            )
            .clip(shape)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        StudioVectorGlyph(kind = glyph, tint = fg, size = 12.dp)
        Text(
            text = label,
            fontSize = 11.sp,
            fontWeight = if (highlighted) FontWeight.Bold else FontWeight.Medium,
            color = fg,
            maxLines = 1,
        )
    }
}
