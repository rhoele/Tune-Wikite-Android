@file:OptIn(ExperimentalScrollBarApi::class)

package com.auramusic.wiki.classic

import android.media.MediaMetadataRetriever
import android.net.Uri
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.systemGestureExclusion
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.navigationevent.NavigationEventInfo
import androidx.navigationevent.compose.NavigationBackHandler
import androidx.navigationevent.compose.rememberNavigationEventState
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.auramusic.wiki.classic.coui.CouiActivity
import com.auramusic.wiki.classic.coui.CouiCircleIconButton
import com.auramusic.wiki.classic.coui.CouiPageScaffold
import com.auramusic.wiki.classic.coui.CouiSemanticIcons
import com.auramusic.wiki.classic.coui.LocalPageBackdrop
import com.auramusic.wiki.classic.coui.couiPageScroll
import com.auramusic.wiki.classic.coui.isWideWindow
import com.auramusic.wiki.classic.coui.panelBlur
import com.auramusic.wiki.classic.coui.rememberExtraBottomPadding
import io.github.suqi8.coui.kmp.basic.Checkbox
import io.github.suqi8.coui.kmp.basic.Icon
import io.github.suqi8.coui.kmp.basic.SnackbarHostState
import io.github.suqi8.coui.kmp.basic.Text
import io.github.suqi8.coui.kmp.basic.VerticalScrollBar
import io.github.suqi8.coui.kmp.basic.rememberScrollBarAdapter
import io.github.suqi8.coui.kmp.blur.MaterialBlurDefaults
import io.github.suqi8.coui.kmp.interfaces.ExperimentalScrollBarApi
import io.github.suqi8.coui.kmp.layout.DialogButtonBar
import io.github.suqi8.coui.kmp.layout.DialogButtonBarAction
import io.github.suqi8.coui.kmp.layout.DialogDefaults
import io.github.suqi8.coui.kmp.overlay.OverlayDialog
import io.github.suqi8.coui.kmp.theme.COUITheme
import io.github.suqi8.coui.kmp.utils.CouiHapticEffect
import io.github.suqi8.coui.kmp.utils.rememberCOUIFlingBehavior
import io.github.suqi8.coui.kmp.utils.rememberCouiHaptic
import java.io.File
import java.text.Collator
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 已下载音频管理页（COUI）。
 *
 * 与原版 `AudioManagerActivity` 100% 共享 `DownloadStore` 文件列表、SAF 目录迁移与删除逻辑：
 * - 排序标签栏（时间 / 名称 / 大小 + 正/倒序圆钮）置于 `CouiPageScaffold.topOverlay` 实现原版同款吸顶，
 *   无缝纳入唯一一体化 `UnifiedTopAppBarGlow` 动态模糊，无双重背景、无内容穿透；
 * - 名称排序时自动显示右侧可连续拖动的 [CouiLetterIndexBar]（支持 `A–Z / #` 按住连续滑动、
 *   移出横向边界仍跟手跟踪、防列表抢占、单字母去重跳转与 COUI 浮窗字母气泡预览，松手自动消散无残留）；
 * - 纯硬件解析 `RoundedCornerShape(18.dp)` 音频卡片保障 120Hz 满帧滚动；
 * - 底部局部悬浮操作栏（COUI 17 磨砂容器，自动避让手势栏，列表同步预留底部余量）：全选/取消全选、
 *   SAF 批量迁移（语义 `MoveFile` 图标）、COUI 磨砂 `OverlayDialog` 确认删除。
 */
class CouiAudioManagerActivity : CouiActivity() {

    private var resumeTick by mutableIntStateOf(0)
    private var pendingMoveCallback: ((Uri) -> Unit)? = null

    private val pickTree = registerForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        val cb = pendingMoveCallback
        pendingMoveCallback = null
        if (uri != null && cb != null) {
            cb(uri)
        }
    }

    override fun onResume() {
        super.onResume()
        resumeTick++
    }

    @Composable
    override fun Content() {
        CouiAudioManagerScreen(
            resumeTick = resumeTick,
            onPickMoveTree = { onPicked ->
                pendingMoveCallback = onPicked
                pickTree.launch(null)
            },
            onBack = { finish() },
        )
    }
}

private val AudioCardShape = RoundedCornerShape(18.dp)
private val AudioBarShape = RoundedCornerShape(24.dp)
private val AudioSortBarHeight = 52.dp
private val AudioTimeFmt = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault())

private enum class AudioSortMode { TIME, NAME, SIZE }

@Immutable
private data class AudioItemUi(
    val path: String,
    val file: File,
    val name: String,
    val size: Long,
    val modified: Long,
    val duration: String,
    val metaText: String,
    val letter: String,
)

@Composable
private fun CouiAudioManagerScreen(
    resumeTick: Int,
    onPickMoveTree: ((Uri) -> Unit) -> Unit,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val appContext = context.applicationContext
    val colors = COUITheme.colorScheme
    val snackbarHostState = remember { SnackbarHostState() }
    val coroutineScope = rememberCoroutineScope()
    val listState = rememberLazyListState()
    val rawHaptic = rememberCouiHaptic()
    val haptic: (CouiHapticEffect) -> Unit = remember(context, rawHaptic) {
        { effect ->
            if (AppearanceManager.hapticsEnabled(context)) {
                rawHaptic(effect)
            }
        }
    }

    var reloadTick by remember { mutableIntStateOf(0) }
    var loading by remember { mutableStateOf(true) }
    var busy by remember { mutableStateOf(false) }
    var rawItems by remember { mutableStateOf<List<AudioItemUi>>(emptyList()) }
    var sortMode by remember { mutableStateOf(AudioSortMode.TIME) }
    var ascending by remember { mutableStateOf(false) }
    val selectedPaths = remember { mutableStateListOf<String>() }
    var showDeleteConfirm by remember { mutableStateOf(false) }
    var activeIndexLetter by remember { mutableStateOf<String?>(null) }
    var previewBubbleVisible by remember { mutableStateOf(false) }
    var previewDismissSeq by remember { mutableIntStateOf(0) }
    var isDraggingIndex by remember { mutableStateOf(false) }
    var indexBackGuardActive by remember { mutableStateOf(false) }
    var indexScrollJob by remember { mutableStateOf<Job?>(null) }

    // 拖动 A-Z 索引条及松手后 320ms 保护窗内吞掉误触的右缘返回手势，彻底杜绝操作 A-Z 闪退/误退页面
    val indexBackGuardState = rememberNavigationEventState(NavigationEventInfo.None)
    NavigationBackHandler(
        state = indexBackGuardState,
        isBackEnabled = isDraggingIndex || indexBackGuardActive,
        onBackCompleted = {},
    )
    LaunchedEffect(isDraggingIndex) {
        if (isDraggingIndex) {
            indexBackGuardActive = true
        } else if (indexBackGuardActive) {
            delay(320L)
            indexBackGuardActive = false
        }
    }

    val rimLightEnabled = remember(resumeTick) { AppearanceManager.couiRimLightEnabled(context) }
    val opaqueCardColor = remember(colors.cardBackground, colors.background) {
        colors.cardBackground.compositeOver(colors.background)
    }
    val selectedCardColor = remember(colors.primary, opaqueCardColor, colors.isDark) {
        colors.primary.copy(alpha = if (colors.isDark) 0.16f else 0.10f).compositeOver(opaqueCardColor)
    }
    val cardRimColor = remember(colors.divider, colors.isDark) {
        if (colors.isDark) Color.White.copy(alpha = 0.08f) else colors.divider.copy(alpha = 0.45f)
    }

    // 松手后自动消散字母预览气泡，绝不残留
    LaunchedEffect(previewDismissSeq) {
        if (previewDismissSeq > 0) {
            delay(220L)
            previewBubbleVisible = false
            delay(180L)
            if (!previewBubbleVisible) {
                activeIndexLetter = null
            }
        }
    }

    LaunchedEffect(resumeTick, reloadTick) {
        loading = rawItems.isEmpty()
        val loaded = withContext(Dispatchers.IO) {
            DownloadStore.audioFiles(appContext).map { file ->
                val size = file.length()
                val mod = file.lastModified()
                val dur = readAudioDuration(file)
                val sizeStr = DownloadStore.formatSize(size)
                val timeStr = AudioTimeFmt.format(Date(mod))
                val meta = if (dur.isNotEmpty()) {
                    appContext.getString(R.string.download_audio_meta_time, sizeStr, timeStr, dur)
                } else {
                    appContext.getString(R.string.download_audio_meta, sizeStr, timeStr)
                }
                AudioItemUi(
                    path = file.absolutePath,
                    file = file,
                    name = file.name,
                    size = size,
                    modified = mod,
                    duration = dur,
                    metaText = meta,
                    letter = AudioFileAdapter.letterOf(file.name),
                )
            }
        }
        rawItems = loaded
        val alive = loaded.mapTo(HashSet()) { it.path }
        selectedPaths.removeAll { it !in alive }
        loading = false
    }

    val sortedItems = remember(rawItems, sortMode, ascending) {
        val collator = Collator.getInstance(Locale.CHINA).apply { strength = Collator.PRIMARY }
        rawItems.sortedWith { a, b ->
            var cmp = when (sortMode) {
                AudioSortMode.NAME -> {
                    val rankA = if (a.letter == "#") 27 else a.letter[0] - 'A'
                    val rankB = if (b.letter == "#") 27 else b.letter[0] - 'A'
                    if (rankA != rankB) rankA.compareTo(rankB) else collator.compare(a.name, b.name)
                }
                AudioSortMode.SIZE -> a.size.compareTo(b.size)
                AudioSortMode.TIME -> a.modified.compareTo(b.modified)
            }
            if (cmp == 0) cmp = collator.compare(a.name, b.name)
            if (ascending) cmp else -cmp
        }
    }

    // 仅在名称排序且至少 2 个分组时展示 A-Z 索引条（严格对齐原版 LetterIndexBar）
    val letters = remember(sortedItems, sortMode) {
        if (sortMode != AudioSortMode.NAME) {
            emptyList()
        } else {
            val distinct = sortedItems.map { it.letter }.distinct()
            if (distinct.size < 2) emptyList() else distinct
        }
    }
    val letterToFirstIndex = remember(sortedItems, letters) {
        if (letters.isEmpty()) {
            emptyMap()
        } else {
            val map = HashMap<String, Int>(letters.size)
            sortedItems.forEachIndexed { idx, item ->
                if (!map.containsKey(item.letter)) {
                    map[item.letter] = idx
                }
            }
            map
        }
    }

    val allSelected = sortedItems.isNotEmpty() && selectedPaths.size == sortedItems.size
    var bottomBarHeightPx by remember { mutableIntStateOf(0) }
    val density = LocalDensity.current

    // r41 #1：排序维度或正倒序变化后在重组完成时复位到列表顶部，
    // 配合下方按排序态分区的稳定 key，彻底杜绝 LazyListState 追踪旧首项 key 把列表强拽到底部。
    LaunchedEffect(sortMode, ascending) {
        listState.scrollToItem(0, 0)
    }

    CouiPageScaffold(
        title = stringResource(R.string.download_audio_title),
        onBack = onBack,
        wide = isWideWindow(),
        snackbarHostState = snackbarHostState,
        listState = listState,
        snackbarBottomClearance = { with(density) { bottomBarHeightPx.toDp() } },
        // 吸顶排序栏置于 Scaffold topOverlay，紧贴顶栏并由唯一 UnifiedTopAppBarGlow 无缝承接模糊
        topOverlay = { topInsetPx ->
            val hasBackdrop = LocalPageBackdrop.current != null
            val solidSurface = remember(colors.cardBackground, colors.backgroundElevatedWithCard, colors.background, colors.isDark) {
                if (colors.isDark) {
                    colors.backgroundElevatedWithCard.compositeOver(colors.background)
                } else {
                    colors.cardBackground.compositeOver(colors.background)
                }
            }
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .offset { IntOffset(0, topInsetPx()) }
                    .then(
                        if (hasBackdrop) {
                            Modifier
                        } else {
                            Modifier.background(colors.backgroundWithCard)
                        },
                    ),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(AudioSortBarHeight)
                        .padding(horizontal = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    AudioSortChip(
                        label = stringResource(R.string.download_audio_sort_time),
                        selected = sortMode == AudioSortMode.TIME,
                        opaqueBacking = hasBackdrop,
                        solidSurface = solidSurface,
                        onClick = {
                            haptic(CouiHapticEffect.Switch)
                            sortMode = AudioSortMode.TIME
                        },
                    )
                    AudioSortChip(
                        label = stringResource(R.string.download_audio_sort_name),
                        selected = sortMode == AudioSortMode.NAME,
                        opaqueBacking = hasBackdrop,
                        solidSurface = solidSurface,
                        onClick = {
                            haptic(CouiHapticEffect.Switch)
                            sortMode = AudioSortMode.NAME
                        },
                    )
                    AudioSortChip(
                        label = stringResource(R.string.download_audio_sort_size),
                        selected = sortMode == AudioSortMode.SIZE,
                        opaqueBacking = hasBackdrop,
                        solidSurface = solidSurface,
                        onClick = {
                            haptic(CouiHapticEffect.Switch)
                            sortMode = AudioSortMode.SIZE
                        },
                    )
                    Spacer(Modifier.weight(1f))
                    CouiCircleIconButton(
                        onClick = {
                            haptic(CouiHapticEffect.Switch)
                            ascending = !ascending
                        },
                        size = 36.dp,
                        containerColor = if (hasBackdrop) solidSurface.copy(alpha = 0.94f) else colors.secondaryButton,
                        contentDescription = stringResource(
                            if (ascending) R.string.download_audio_sort_asc
                            else R.string.download_audio_sort_desc,
                        ),
                    ) {
                        com.auramusic.wiki.classic.coui.CouiMorphExpandIcon(
                            expanded = ascending,
                            tint = colors.labelPrimary,
                            size = 18.dp,
                        )
                    }
                }
                if (!hasBackdrop) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(0.5.dp)
                            .background(colors.divider.copy(alpha = 0.5f)),
                    )
                }
            }
        },
        bottomBar = {
            val barBlur = panelBlur(MaterialBlurDefaults::bottomSheet)
            val hasSelection = selectedPaths.isNotEmpty()
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .onSizeChanged { size ->
                        if (size.height != bottomBarHeightPx) {
                            bottomBarHeightPx = size.height
                        }
                    }
                    .padding(horizontal = 16.dp, vertical = 10.dp)
                    .then(barBlur?.backgroundModifier ?: Modifier)
                    .background(
                        barBlur?.backgroundColor ?: opaqueCardColor,
                        AudioBarShape,
                    )
                    .border(
                        width = 0.75.dp,
                        color = if (colors.isDark) Color.White.copy(alpha = 0.12f) else colors.divider.copy(alpha = 0.50f),
                        shape = AudioBarShape,
                    )
                    .padding(horizontal = 16.dp, vertical = if (hasSelection) 12.dp else 10.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (busy || loading) {
                        com.auramusic.wiki.classic.coui.CouiCornerDotsIndicator(
                            active = true,
                            color = colors.primary,
                            size = 16.dp,
                        )
                        Spacer(Modifier.width(8.dp))
                    }
                    Text(
                        text = stringResource(
                            R.string.download_audio_selected,
                            selectedPaths.size,
                            sortedItems.size,
                        ),
                        style = COUITheme.textStyles.bodyM,
                        color = if (hasSelection) colors.labelPrimary else colors.labelSecondary,
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        text = stringResource(
                            if (allSelected) R.string.download_audio_unselect_all
                            else R.string.download_audio_select_all,
                        ),
                        style = COUITheme.textStyles.bodyM.copy(fontWeight = FontWeight.Medium),
                        color = if (sortedItems.isEmpty()) colors.labelTertiary else colors.primary,
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .background(
                                if (sortedItems.isNotEmpty()) {
                                    colors.primary.copy(alpha = if (colors.isDark) 0.16f else 0.10f)
                                } else {
                                    Color.Transparent
                                },
                            )
                            .clickable(enabled = sortedItems.isNotEmpty() && !busy) {
                                haptic(CouiHapticEffect.Switch)
                                if (allSelected) {
                                    selectedPaths.clear()
                                } else {
                                    selectedPaths.clear()
                                    selectedPaths.addAll(sortedItems.map { it.path })
                                }
                            }
                            .padding(horizontal = 12.dp, vertical = 5.dp),
                    )
                }
                // 仅在选中音频后平滑展开迁移 / 删除操作栏，浏览态保持单行紧凑玻璃胶囊释放更多可视面积
                AnimatedVisibility(
                    visible = hasSelection,
                    enter = fadeIn(tween(150)) + androidx.compose.animation.expandVertically(tween(180)),
                    exit = fadeOut(tween(120)) + androidx.compose.animation.shrinkVertically(tween(160)),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 10.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        PageActionButton(
                            text = stringResource(R.string.download_audio_move),
                            iconVector = CouiSemanticIcons.MoveFile,
                            kind = PageActionKind.Tonal,
                            accent = colors.primary,
                            enabled = selectedPaths.isNotEmpty() && !busy,
                            small = true,
                            modifier = Modifier.weight(1f),
                            onClick = {
                                val files = sortedItems.filter { it.path in selectedPaths }.map { it.file }
                                if (files.isNotEmpty()) {
                                    onPickMoveTree { treeUri ->
                                        busy = true
                                        coroutineScope.launch {
                                            val res = withContext(Dispatchers.IO) {
                                                DownloadStore.moveToTree(appContext, files, treeUri)
                                            }
                                            busy = false
                                            reloadTick++
                                            snackbarHostState.showSnackbar(
                                                context.getString(R.string.download_audio_move_done, res),
                                            )
                                        }
                                    }
                                }
                            },
                        )
                        PageActionButton(
                            text = stringResource(R.string.download_audio_delete),
                            iconVector = CouiSemanticIcons.Delete,
                            kind = PageActionKind.Danger,
                            enabled = selectedPaths.isNotEmpty() && !busy,
                            small = true,
                            modifier = Modifier.weight(1f),
                            onClick = { showDeleteConfirm = true },
                        )
                    }
                }
            }
        },
    ) { scope ->
        val extraBottomPad = if (selectedPaths.isNotEmpty()) 122.dp else 72.dp
        val listContentPadding = remember(scope.contentPadding, extraBottomPad) {
            ExtraTopBottomPadding(
                base = scope.contentPadding,
                extraTop = AudioSortBarHeight + 6.dp,
                extraBottom = extraBottomPad,
            )
        }
        val audioMaxW = com.auramusic.wiki.classic.coui.couiContentMaxWidth()
        Box(Modifier.fillMaxSize()) {
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .then(
                        if (audioMaxW != androidx.compose.ui.unit.Dp.Unspecified) {
                            Modifier.widthIn(max = audioMaxW)
                        } else {
                            Modifier
                        },
                    )
                    .couiPageScroll(scope),
                contentPadding = listContentPadding,
                flingBehavior = rememberCOUIFlingBehavior(),
            ) {
                if (!loading && sortedItems.isEmpty()) {
                    item(key = "am_empty") {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 24.dp, vertical = 56.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Icon(
                                painter = painterResource(CouiSemanticIcons.AudioFileRes),
                                contentDescription = null,
                                tint = colors.labelTertiary,
                                modifier = Modifier.size(36.dp),
                            )
                            Text(
                                text = stringResource(R.string.download_audio_empty),
                                style = COUITheme.textStyles.bodyM,
                                color = colors.labelSecondary,
                                textAlign = TextAlign.Center,
                            )
                        }
                    }
                } else {
                    items(
                        items = sortedItems,
                        key = { "${sortMode.name}:${if (ascending) 1 else 0}:${it.path}" },
                        contentType = { "audio_file" },
                    ) { item ->
                        val checked = item.path in selectedPaths
                        val toggle: () -> Unit = {
                            haptic(CouiHapticEffect.Switch)
                            if (checked) selectedPaths.remove(item.path) else selectedPaths.add(item.path)
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(
                                    start = 16.dp,
                                    end = 16.dp,
                                    bottom = 8.dp,
                                )
                                .background(
                                    if (checked) selectedCardColor else opaqueCardColor,
                                    AudioCardShape,
                                )
                                .then(
                                    when {
                                        checked -> Modifier.border(1.25.dp, colors.primary.copy(alpha = 0.65f), AudioCardShape)
                                        rimLightEnabled -> Modifier.border(0.75.dp, cardRimColor, AudioCardShape)
                                        else -> Modifier
                                    },
                                )
                                .clip(AudioCardShape)
                                .clickable(onClick = toggle)
                                .padding(
                                    start = 14.dp,
                                    end = if (letters.isNotEmpty()) 38.dp else 14.dp,
                                    top = 12.dp,
                                    bottom = 12.dp,
                                ),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Checkbox(
                                state = ToggleableState(checked),
                                onClick = toggle,
                            )
                            Spacer(Modifier.width(10.dp))
                            Column(Modifier.weight(1f)) {
                                Text(
                                    text = item.name,
                                    style = COUITheme.textStyles.bodyM.copy(fontWeight = FontWeight.Medium),
                                    color = colors.labelPrimary,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Spacer(Modifier.height(3.dp))
                                Text(
                                    text = item.metaText,
                                    style = COUITheme.textStyles.bodyXS,
                                    color = colors.labelTertiary,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }
            }

            if (letters.isNotEmpty()) {
                CouiLetterIndexBar(
                    letters = letters,
                    activeLetter = if (previewBubbleVisible) activeIndexLetter else null,
                    modifier = Modifier
                        .align(Alignment.CenterEnd)
                        .padding(
                            top = listContentPadding.calculateTopPadding() + 8.dp,
                            bottom = listContentPadding.calculateBottomPadding() + 8.dp,
                            // 关键修复（r40 #10）：内缩 8dp 避开硬件右缘返回热区，配合动态 192dp 排除区杜绝误退
                            end = 8.dp,
                        ),
                    onDraggingChanged = { dragging ->
                        isDraggingIndex = dragging
                    },
                    onSelectLetter = { letter ->
                        if (activeIndexLetter != letter || !previewBubbleVisible) {
                            activeIndexLetter = letter
                            previewBubbleVisible = true
                            haptic(CouiHapticEffect.Switch)
                            val targetIdx = letterToFirstIndex[letter]
                            if (targetIdx != null && sortedItems.isNotEmpty()) {
                                val safeIdx = targetIdx.coerceIn(0, sortedItems.lastIndex)
                                indexScrollJob?.cancel()
                                indexScrollJob = coroutineScope.launch {
                                    listState.scrollToItem(safeIdx)
                                }
                            }
                        }
                    },
                    onRelease = {
                        isDraggingIndex = false
                        previewDismissSeq++
                    },
                )
            } else {
                VerticalScrollBar(
                    adapter = rememberScrollBarAdapter(listState),
                    modifier = Modifier
                        .align(Alignment.CenterEnd)
                        .fillMaxHeight(),
                    trackPadding = listContentPadding,
                )
            }

            // A-Z 拖动实时预览气泡（稳定无着色器重建，松手淡出无残留）
            AnimatedVisibility(
                visible = previewBubbleVisible && activeIndexLetter != null,
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .padding(end = 58.dp),
                enter = fadeIn(tween(110)) + scaleIn(tween(130), initialScale = 0.85f),
                exit = fadeOut(tween(160)) + scaleOut(tween(160), targetScale = 0.9f),
            ) {
                Box(
                    modifier = Modifier
                        .size(56.dp)
                        .shadow(8.dp, CircleShape)
                        .clip(CircleShape)
                        .background(colors.primary)
                        .border(
                            width = 1.dp,
                            color = colors.onPrimary.copy(alpha = 0.22f),
                            shape = CircleShape,
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = activeIndexLetter.orEmpty(),
                        style = COUITheme.textStyles.headlineS.copy(fontWeight = FontWeight.Bold),
                        color = colors.onPrimary,
                    )
                }
            }

            val dialogBlur = panelBlur(MaterialBlurDefaults::dialog)
            OverlayDialog(
                show = showDeleteConfirm,
                title = stringResource(R.string.download_audio_delete),
                summary = stringResource(R.string.download_audio_delete_confirm),
                backgroundModifier = dialogBlur?.backgroundModifier ?: Modifier,
                backgroundColor = dialogBlur?.backgroundColor ?: DialogDefaults.backgroundColor(),
                materialStroke = dialogBlur != null,
                onDismissRequest = { showDeleteConfirm = false },
                content = {
                    DialogButtonBar(
                        negative = DialogButtonBarAction(
                            text = stringResource(R.string.au_action_cancel),
                            onClick = { showDeleteConfirm = false },
                        ),
                        positive = null,
                        neutral = DialogButtonBarAction(
                            text = stringResource(R.string.download_delete_action),
                            onClick = {
                                showDeleteConfirm = false
                                val targets = sortedItems.filter { it.path in selectedPaths }.map { it.file }
                                if (targets.isNotEmpty()) {
                                    busy = true
                                    coroutineScope.launch {
                                        val deleted = withContext(Dispatchers.IO) {
                                            val index = SoundCloudDownloadIndex.get(appContext)
                                            targets.count { file ->
                                                val ok = file.delete()
                                                if (ok) index.removeByFile(file)
                                                ok
                                            }
                                        }
                                        busy = false
                                        reloadTick++
                                        snackbarHostState.showSnackbar(
                                            context.getString(R.string.download_audio_deleted, deleted),
                                        )
                                    }
                                }
                            },
                        ),
                    )
                },
            )
        }
    }
}

/**
 * 可连续拖动的 COUI 字母快速索引条（对齐原版 `LetterIndexBar` 并强化跟手拖动与反馈）：
 * - 34dp 宽热区、22dp 视觉细胶囊，不遮挡文件名；
 * - 按下即消费指针事件（防止外层 `LazyColumn` 抢占纵向拖动），支持持续上下拖动、
 *   手指横移出控件范围后仍持续跟踪纵坐标并精准钳位到 `[0, letters.lastIndex]`；
 * - 抬手或取消时立刻通知上层淡出预览气泡，绝不残留。
 */
@Composable
private fun CouiLetterIndexBar(
    letters: List<String>,
    activeLetter: String?,
    onDraggingChanged: (Boolean) -> Unit,
    onSelectLetter: (String) -> Unit,
    onRelease: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = COUITheme.colorScheme
    val density = LocalDensity.current
    val vPadPx = with(density) { 8.dp.toPx() }
    // Android 10+ / ColorOS 单边系统手势排除区硬上限为 200dp；动态锁定 192dp 居中跟随手指，绝不被系统裁掉
    val maxExclusionBandPx = with(density) { 192.dp.toPx() }
    var lastTouchY by remember { mutableFloatStateOf(-1f) }

    val latestLetters by rememberUpdatedState(letters)
    val latestOnSelect by rememberUpdatedState(onSelectLetter)
    val latestOnRelease by rememberUpdatedState(onRelease)
    val latestOnDragging by rememberUpdatedState(onDraggingChanged)

    Box(
        modifier = modifier
            .width(34.dp)
            .systemGestureExclusion { coords ->
                val h = coords.size.height.toFloat().coerceAtLeast(1f)
                val w = coords.size.width.toFloat().coerceAtLeast(1f)
                val centerY = if (lastTouchY >= 0f) lastTouchY else h / 2f
                val band = LetterIndexBar.computeClampedExclusionBand(
                    h.toInt(),
                    centerY,
                    maxExclusionBandPx.toInt(),
                )
                Rect(0f, band[0].toFloat(), w, band[1].toFloat())
            }
            .pointerInput(Unit) {
                fun pickAt(y: Float) {
                    val list = latestLetters
                    if (list.isEmpty()) return
                    val h = size.height.toFloat()
                    if (h <= 0f) return
                    lastTouchY = y.coerceIn(0f, h)
                    val usable = (h - 2f * vPadPx).coerceAtLeast(1f)
                    val fraction = ((y - vPadPx) / usable).coerceIn(0f, 0.9999f)
                    val idx = (fraction * list.size).toInt().coerceIn(0, list.lastIndex)
                    latestOnSelect(list[idx])
                }
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    down.consume()
                    latestOnDragging(true)
                    pickAt(down.position.y)
                    try {
                        while (true) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull { it.id == down.id }
                                ?: event.changes.firstOrNull()
                            if (change == null || !change.pressed) {
                                break
                            }
                            change.consume()
                            pickAt(change.position.y)
                        }
                    } finally {
                        latestOnDragging(false)
                        latestOnRelease()
                    }
                }
            },
        contentAlignment = Alignment.CenterEnd,
    ) {
        Column(
            modifier = Modifier
                .padding(end = 3.dp)
                .width(18.dp)
                .clip(RoundedCornerShape(9.dp))
                .background(
                    if (activeLetter != null) {
                        colors.cardBackground.copy(alpha = if (colors.isDark) 0.88f else 0.94f)
                    } else {
                        colors.cardBackground.copy(alpha = if (colors.isDark) 0.42f else 0.56f)
                    },
                )
                .padding(vertical = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(1.dp),
        ) {
            letters.forEach { letter ->
                val isActive = letter == activeLetter
                Box(
                    modifier = Modifier
                        .size(16.dp)
                        .clip(CircleShape)
                        .background(if (isActive) colors.primary else Color.Transparent),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = letter,
                        style = COUITheme.textStyles.bodyXS.copy(
                            fontWeight = if (isActive) FontWeight.Bold else FontWeight.SemiBold,
                        ),
                        color = if (isActive) colors.onPrimary else colors.primary,
                    )
                }
            }
        }
    }
}

private class ExtraTopBottomPadding(
    private val base: PaddingValues,
    private val extraTop: Dp,
    private val extraBottom: Dp,
) : PaddingValues {
    override fun calculateLeftPadding(layoutDirection: LayoutDirection): Dp = base.calculateLeftPadding(layoutDirection)
    override fun calculateTopPadding(): Dp = base.calculateTopPadding() + extraTop
    override fun calculateRightPadding(layoutDirection: LayoutDirection): Dp = base.calculateRightPadding(layoutDirection)
    override fun calculateBottomPadding(): Dp = base.calculateBottomPadding() + extraBottom
}

@Composable
private fun AudioSortChip(
    label: String,
    selected: Boolean,
    opaqueBacking: Boolean,
    solidSurface: Color,
    onClick: () -> Unit,
) {
    val colors = COUITheme.colorScheme
    val bg = when {
        selected && opaqueBacking -> colors.primary
            .copy(alpha = if (colors.isDark) 0.28f else 0.16f)
            .compositeOver(solidSurface)
            .copy(alpha = 0.96f)
        selected -> colors.primary.copy(alpha = if (colors.isDark) 0.22f else 0.14f)
        opaqueBacking -> solidSurface.copy(alpha = if (colors.isDark) 0.92f else 0.94f)
        else -> colors.cardBackground
    }
    val border = if (selected) {
        colors.primary.copy(alpha = 0.55f)
    } else if (opaqueBacking && colors.isDark) {
        Color.White.copy(alpha = 0.12f)
    } else {
        colors.divider.copy(alpha = 0.55f)
    }
    Box(
        modifier = Modifier
            .height(34.dp)
            .background(bg, CircleShape)
            .border(0.75.dp, border, CircleShape)
            .clip(CircleShape)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            style = COUITheme.textStyles.bodyS.copy(
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            ),
            color = if (selected) colors.primary else colors.labelPrimary.copy(alpha = 0.85f),
        )
    }
}

private fun readAudioDuration(file: File): String {
    val retriever = MediaMetadataRetriever()
    return try {
        retriever.setDataSource(file.absolutePath)
        val raw = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION) ?: return ""
        val sec = raw.toLong() / 1000L
        String.format(Locale.getDefault(), "%d:%02d", sec / 60, sec % 60)
    } catch (_: Exception) {
        ""
    } finally {
        try {
            retriever.release()
        } catch (_: Exception) {
        }
    }
}
