package com.auramusic.wiki.classic

import android.app.Activity
import android.graphics.Bitmap
import android.graphics.Color as AndroidColor
import android.os.Handler
import android.os.Looper
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionOnScreen
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import com.auramusic.wiki.classic.coui.CouiBottomSheet
import com.auramusic.wiki.classic.coui.CouiCircleIconButton
import com.auramusic.wiki.classic.coui.CouiCoverThumb
import com.auramusic.wiki.classic.coui.couiSheetFadingEdges
import io.github.suqi8.coui.kmp.basic.Checkbox
import io.github.suqi8.coui.kmp.basic.HorizontalDivider
import io.github.suqi8.coui.kmp.basic.Icon
import io.github.suqi8.coui.kmp.basic.preciseClickAnchor
import io.github.suqi8.coui.kmp.basic.Slider
import io.github.suqi8.coui.kmp.basic.SliderDefaults
import io.github.suqi8.coui.kmp.basic.Text
import io.github.suqi8.coui.kmp.icon.COUIIcons
import io.github.suqi8.coui.kmp.icon.extended.ChevronBackward
import io.github.suqi8.coui.kmp.icon.extended.ChevronForward
import io.github.suqi8.coui.kmp.icon.extended.Close
import io.github.suqi8.coui.kmp.icon.extended.Pause
import io.github.suqi8.coui.kmp.icon.extended.Play
import io.github.suqi8.coui.kmp.layout.BottomSheetDefaults
import io.github.suqi8.coui.kmp.theme.COUITheme
import io.github.suqi8.coui.kmp.utils.CouiHapticEffect
import io.github.suqi8.coui.kmp.utils.rememberCouiHaptic
import java.util.Locale
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

internal data class AudioPreviewRequest(
    val tracks: List<AudioPreviewController.Track>,
    val startIndex: Int = 0,
    val albumId: Long = 0L,
    val albumName: String = "",
)

/**
 * COUI 音频预览抽屉。
 *
 * 播放状态、队列与进度全部来自既有 [AudioPreviewController]（与原版共用同一实现，
 * 不修改任何播放/进度计算）；本文件只负责 COUI 呈现与转发操作。
 * 关闭抽屉即停止播放并释放播放器（与原版预览语义一致）。
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun CouiAudioPreviewSheet(
    tracks: List<AudioPreviewController.Track>,
    startIndex: Int,
    show: Boolean = true,
    minimized: Boolean = false,
    hideCoverForMorph: Boolean = false,
    hideCoverForMorphProvider: () -> Boolean = { hideCoverForMorph },
    keepMountedForMorph: Boolean = false,
    morphOverlayContent: @Composable BoxScope.() -> Unit = {},
    sharedCoverBitmap: ImageBitmap? = null,
    albumId: Long = 0L,
    albumName: String = "",
    onCoverBoundsChanged: ((Offset, Float, Boolean) -> Unit)? = null,
    onCoverCoordsChanged: ((LayoutCoordinates?) -> Unit)? = null,
    onCoverBottomOffsetChanged: ((Float, Float) -> Unit)? = null,
    onMinimize: (() -> Unit)? = null,
    onDismiss: () -> Unit,
    onAddToPlaylist: (AudioPreviewController.Track?) -> Unit,
    onAddAlbumToPlaylist: () -> Unit = {},
    onAddSelectedToPlaylist: (List<Long>) -> Unit = {},
    onComment: (CommentRequest) -> Unit,
) {
    val context = LocalContext.current
    val controller = remember { AudioPreviewController.get(context) }
    val rawHaptic = rememberCouiHaptic()
    val haptic: (CouiHapticEffect) -> Unit = remember(context, rawHaptic) {
        { effect ->
            if (HapticsManager.sceneEnabled(context, WikiPrefs.KEY_HAPTIC_SCENE_NAV)) {
                rawHaptic(effect)
            }
        }
    }
    var tick by remember { mutableIntStateOf(0) }
    var dragging by remember { mutableStateOf(false) }
    var dragValue by remember { mutableFloatStateOf(0f) }
    var waveform by remember { mutableStateOf<FloatArray?>(null) }
    var waveformCoverage by remember { mutableFloatStateOf(0f) }
    var lastWaveformUrl by remember { mutableStateOf("") }
    var selectionMode by remember(tracks, show) { mutableStateOf(false) }
    val selectedIndices = remember(tracks, show) { mutableStateListOf<Int>() }
    var showCommentTargetPicker by remember(tracks, show) { mutableStateOf(false) }
    var showPlaylistTargetPicker by remember(tracks, show) { mutableStateOf(false) }
    var albumSubscribed by remember(albumId, show) {
        mutableStateOf<Boolean?>(MusicApiClient.peekAlbumSubscribed(albumId))
    }
    LaunchedEffect(show, albumId) {
        if (show && albumId > 0L && WikiPrefs.hasCookie(context)) {
            val fetched = withContext(Dispatchers.IO) {
                runCatching {
                    MusicApiClient.fetchAlbumSubscribed(
                        context.applicationContext,
                        albumId,
                        Http.CancelToken(),
                    )
                }.getOrNull()
            }
            if (fetched != null) {
                albumSubscribed = fetched
            }
        }
    }
    val activeSession = show || minimized

    DisposableEffect(activeSession, tracks, startIndex) {
        if (!activeSession) {
            WaveformAnalyzer.cancel()
            controller.stop()
            return@DisposableEffect onDispose { }
        }
        val listener = object : AudioPreviewController.Listener {
            override fun onAudioStateChanged() {
                tick++
            }

            override fun onAudioProgress(positionMs: Int, durationMs: Int) {
                tick++
            }
        }
        controller.addListener(listener)
        controller.setQueue(tracks, startIndex)
        onDispose {
            controller.removeListener(listener)
            WaveformAnalyzer.cancel()
            controller.stop()
        }
    }

    // 控制器不是 Compose 状态机：读取 tick 让进度 / 状态变化触发重组
    @Suppress("UNUSED_EXPRESSION")
    tick

    val state = controller.state()
    val current = controller.current()
    val currentUrl = controller.currentUrl()
    val duration = controller.durationMs().coerceAtLeast(0)
    val position = controller.positionMs().coerceAtLeast(0)
    val error = controller.error()
    val queue = controller.queue()
    val playing = state == AudioPreviewController.State.PLAYING
    val loading = state == AudioPreviewController.State.LOADING
    val multiTrack = queue.size > 1
    val colors = COUITheme.colorScheme
    // r39 方向 4 升级：提取封面主色 + 辅色双光斑，挂载到 CouiBottomSheet.backgroundModifier
    // 覆盖全抽屉（含顶部把手与标题栏，彻底消除顶部截断），播放态驱动低频柔和动态漂移，暂停态零帧开销。
    var rawAmbientColors by remember(current?.coverUrl, colors.isDark) {
        mutableStateOf<Pair<Color, Color>?>(null)
    }
    LaunchedEffect(activeSession, current?.coverUrl, colors.isDark) {
        val coverUrl = current?.coverUrl.orEmpty()
        if (!activeSession || coverUrl.isEmpty() || !CoverLoader.canLoad(coverUrl)) {
            rawAmbientColors = null
            return@LaunchedEffect
        }
        val cached = CoverLoader.get().cachedBitmap(coverUrl, 128)
        if (cached != null && !cached.isRecycled) {
            rawAmbientColors = withContext(Dispatchers.Default) {
                extractCoverAmbientColors(cached, colors.isDark)
            }
        } else {
            CoverLoader.get().loadBitmapAsync(coverUrl, 128) { loaded ->
                if (loaded != null && !loaded.isRecycled) {
                    rawAmbientColors = extractCoverAmbientColors(loaded, colors.isDark)
                }
            }
        }
    }
    val ambientPrimary by animateColorAsState(
        targetValue = rawAmbientColors?.first ?: colors.primary,
        animationSpec = tween(durationMillis = 480),
        label = "audioAmbientPrimary",
    )
    val ambientSecondary by animateColorAsState(
        targetValue = rawAmbientColors?.second ?: colors.azure,
        animationSpec = tween(durationMillis = 480),
        label = "audioAmbientSecondary",
    )
    // r42 #2 / r53：用增量累积相位替代条件销毁的 InfiniteTransition，
    // 暂停或封面形变过渡期停留在当前帧角度绝不跳回 0f，避免形变期多路动画并发掉帧。
    var ambientMotionPhase by remember(current?.coverUrl) { mutableFloatStateOf(0f) }
    LaunchedEffect(show, playing, hideCoverForMorph, current?.coverUrl) {
        if (!show || !playing || hideCoverForMorph) return@LaunchedEffect
        val periodNs = 9_000_000_000.0
        var lastNanos = 0L
        while (true) {
            withFrameNanos { frameNanos ->
                if (lastNanos != 0L) {
                    ambientMotionPhase = advanceAmbientPhase(
                        currentPhase = ambientMotionPhase,
                        deltaNanos = frameNanos - lastNanos,
                        periodNanos = periodNs,
                    )
                }
                lastNanos = frameNanos
            }
        }
    }
    val fallbackSurfaceColor = BottomSheetDefaults.backgroundColor()
    val sheetBackgroundModifier = Modifier.background(fallbackSurfaceColor)
        .drawBehind {
            val baseAlpha = if (colors.isDark) 0.24f else 0.14f
            val w = size.width.coerceAtLeast(1f)
            val h = size.height.coerceAtLeast(1f)
            val phase = ambientMotionPhase
            val drift1X = w * (0.24f + 0.14f * cos(phase))
            val drift1Y = h * (0.10f + 0.05f * sin(phase))
            val radius1 = w * (0.86f + 0.08f * sin(phase))
            val alpha1 = baseAlpha * (0.90f + 0.10f * sin(phase))
            drawRect(
                brush = Brush.radialGradient(
                    colors = listOf(
                        ambientPrimary.copy(alpha = alpha1),
                        ambientPrimary.copy(alpha = alpha1 * 0.36f),
                        Color.Transparent,
                    ),
                    center = Offset(drift1X, drift1Y),
                    radius = radius1.coerceAtLeast(1f),
                ),
            )
            val drift2X = w * (0.78f - 0.13f * sin(phase))
            val drift2Y = h * (0.20f + 0.07f * cos(phase))
            val radius2 = w * (0.76f + 0.06f * cos(phase))
            val alpha2 = baseAlpha * 0.78f
            drawRect(
                brush = Brush.radialGradient(
                    colors = listOf(
                        ambientSecondary.copy(alpha = alpha2),
                        ambientSecondary.copy(alpha = alpha2 * 0.32f),
                        Color.Transparent,
                    ),
                    center = Offset(drift2X, drift2Y),
                    radius = radius2.coerceAtLeast(1f),
                ),
            )
        }

    // 对照原版 AudioPreviewSheet：换歌 400ms 后用共享 WaveformAnalyzer 渐进解析真实响度波形
    LaunchedEffect(show, current?.id, currentUrl) {
        if (!show || current == null || currentUrl.isEmpty() || currentUrl == lastWaveformUrl) {
            return@LaunchedEffect
        }
        lastWaveformUrl = currentUrl
        waveform = null
        waveformCoverage = 0f
        WaveformAnalyzer.cancel()
        delay(400L)
        val trackId = current.id
        WaveformAnalyzer.analyze(
            context.applicationContext,
            trackId,
            currentUrl,
            controller.durationMs().toLong(),
        ) { id, amplitudes, coverage ->
            if (controller.current()?.id == id) {
                waveform = amplitudes
                waveformCoverage = coverage
            }
        }
    }

    val useTwoPaneSheet = com.auramusic.wiki.classic.coui.couiUseTwoPaneSheet()
    val audioSheetMaxW = if (useTwoPaneSheet) {
        com.auramusic.wiki.classic.coui.couiTwoPaneSheetMaxWidth()
    } else {
        com.auramusic.wiki.classic.coui.couiResponsiveSheetMaxWidth()
    }
    CouiBottomSheet(
        show = show,
        title = stringResource(R.string.audio_title),
        sheetMaxWidth = audioSheetMaxW,
        startAction = if (onMinimize != null) {
            {
                CouiCircleIconButton(
                    onClick = onMinimize,
                    size = 38.dp,
                    tonal = true,
                    contentDescription = stringResource(R.string.audio_minimize),
                ) {
                    Icon(
                        imageVector = com.auramusic.wiki.classic.coui.CouiSemanticIcons.ExpandMore,
                        contentDescription = null,
                        tint = colors.labelSecondary,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
        } else {
            null
        },
        endAction = {
            CouiCircleIconButton(
                onClick = onDismiss,
                size = 38.dp,
                tonal = true,
                contentDescription = stringResource(R.string.audio_close),
            ) {
                Icon(
                    imageVector = COUIIcons.Close,
                    contentDescription = null,
                    tint = colors.labelSecondary,
                    modifier = Modifier.size(20.dp),
                )
            }
        },
        showInMaxHeight = false,
        showDragHandle = true,
        enablePullUp = false,
        backgroundModifier = sheetBackgroundModifier,
        backgroundColor = Color.Transparent,
        materialStroke = false,
        keepMountedWhile = keepMountedForMorph,
        overlayContent = morphOverlayContent,
        onDismissRequest = onDismiss,
    ) {
        var sheetColumnCoords by remember { mutableStateOf<LayoutCoordinates?>(null) }
        var sheetCoverLocalCoords by remember { mutableStateOf<LayoutCoordinates?>(null) }
        fun emitCoverBottomOffset() {
            val col = sheetColumnCoords?.takeIf { it.isAttached } ?: return
            val cov = sheetCoverLocalCoords?.takeIf { it.isAttached } ?: return
            if (col.size.height <= 0 || cov.size.width <= 0) return
            val localPos = col.localPositionOf(cov, Offset.Zero)
            val fromBottomPx = (col.size.height.toFloat() - localPos.y).coerceAtLeast(0f)
            onCoverBottomOffsetChanged?.invoke(fromBottomPx, cov.size.width.toFloat())
        }
        val compactLand = com.auramusic.wiki.classic.coui.isCompactLandscape()
        val sheetScroll = androidx.compose.foundation.rememberScrollState()
        val playerPaneContent: @Composable ColumnScope.() -> Unit = {
            // 最小化与关闭圆钮移至抽屉顶栏 startAction/endAction，释放完整行宽供长曲名与艺人名完整展示
            Row(verticalAlignment = Alignment.CenterVertically) {
                CouiCoverThumb(
                    url = current?.coverUrl,
                    size = 64.dp,
                    corner = 16.dp,
                    preloadedBitmap = sharedCoverBitmap,
                    contentDescription = current?.name?.takeIf { it.isNotBlank() }
                        ?.let { stringResource(R.string.a11y_song_cover, it) }
                        ?: stringResource(R.string.a11y_cover_art),
                    modifier = Modifier
                        .onGloballyPositioned { coords ->
                            // r57：统一使用 positionOnScreen 坐标系与跨窗顶层形变层像素级对齐；
                            // 同时传递 LayoutCoordinates 引用供形变层在 120fps 逐帧直读实时矩阵
                            // （穿透 OverlayBottomSheet 的 graphicsLayer.translationY），彻底消除落点跳变。
                            if (coords.isAttached && coords.size.width > 0) {
                                sheetCoverLocalCoords = coords
                                emitCoverBottomOffset()
                                onCoverCoordsChanged?.invoke(coords)
                                if (show) {
                                    onCoverBoundsChanged?.invoke(
                                        coords.positionOnScreen(),
                                        coords.size.width.toFloat(),
                                        !hideCoverForMorphProvider(),
                                    )
                                }
                            }
                        }
                        .graphicsLayer {
                            // r59：在 Dialog 绘制阶段直读 Snapshot 状态，与飞行层清零同帧原子交接，
                            // 彻底消除跨组合传递 Boolean 导致的落位 1 帧空洞
                            alpha = if (hideCoverForMorphProvider()) 0f else 1f
                        },
                )
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        text = current?.name.orEmpty().ifEmpty { stringResource(R.string.unknown_song) },
                        style = COUITheme.textStyles.headlineXS,
                        color = colors.labelPrimary,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.height(3.dp))
                    Text(
                        text = current?.artist.orEmpty().ifEmpty { stringResource(R.string.form_unknown_artist) },
                        style = COUITheme.textStyles.bodyS,
                        color = colors.labelSecondary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            Spacer(Modifier.height(6.dp))
            // r53：为出错或试听片段预留紧凑固定最小高度槽位，防止首帧加载完成后异步插入提示行
            // 引发底对齐 OverlayBottomSheet 进场尾段向上跳变。
            val trialNotice = controller.notice()
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 20.dp),
                contentAlignment = Alignment.CenterStart,
            ) {
                if (state == AudioPreviewController.State.ERROR) {
                    Text(
                        text = stringResource(
                            R.string.audio_error,
                            error.ifEmpty { stringResource(R.string.audio_error_unknown) },
                        ),
                        style = COUITheme.textStyles.bodyS,
                        color = colors.error,
                    )
                } else if (trialNotice.isNotEmpty()) {
                    Text(
                        text = trialNotice,
                        style = COUITheme.textStyles.bodyXS,
                        color = colors.primary,
                    )
                }
            }
            Spacer(Modifier.height(4.dp))

            val progress = if (duration > 0) {
                if (dragging) dragValue else position.toFloat() / duration
            } else {
                0f
            }.coerceIn(0f, 1f)

            // 严格对齐原版 SpectrumSeekBar 的颜色与波形加载逻辑：
            // 1. 轨道为从左到右固定的横向多色渐变（primary → azure → violet），而非整条随响度动态变色；
            // 2. WaveformAnalyzer 渐进解析时，0..waveformCoverage 显示真实波形，未覆盖部分为低矮呼吸柱逐步填满；
            // 3. 已播放区间（0..progress）满亮度绘制，未播放区间压暗绘制同一条渐变，缓冲态显示低幅流动频谱；
            // 4. 顶层叠加透明轨道的 COUI 原生 Slider，完整保留 COUI 17 玻璃滑块与手势触感。
            val analyzing = !loading && (waveform == null || waveformCoverage < 0.999f)
            val animPhase = if (!hideCoverForMorph && (loading || analyzing)) {
                val pulse = rememberInfiniteTransition(label = "audioSpectrumPhase")
                pulse.animateFloat(
                    initialValue = 0f,
                    targetValue = (PI * 2.0).toFloat(),
                    animationSpec = infiniteRepeatable(
                        animation = tween(durationMillis = 1900, easing = LinearEasing),
                        repeatMode = RepeatMode.Restart,
                    ),
                    label = "audioSpectrumPhaseValue",
                ).value
            } else {
                0f
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(44.dp),
                contentAlignment = Alignment.Center,
            ) {
                CouiSpectrumWaveformTrack(
                    progress = progress,
                    waveform = waveform,
                    waveformCoverage = waveformCoverage,
                    loading = loading,
                    analyzing = analyzing,
                    phase = animPhase,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(34.dp)
                        .padding(horizontal = 6.dp),
                )
                Slider(
                    value = progress,
                    onValueChange = { fraction ->
                        dragging = true
                        dragValue = fraction
                    },
                    onValueChangeFinished = {
                        if (duration > 0) controller.seekTo((dragValue * duration).toInt())
                        dragging = false
                    },
                    enabled = duration > 0,
                    material = false,
                    colors = SliderDefaults.sliderColors(
                        foregroundColor = Color.Transparent,
                        disabledForegroundColor = Color.Transparent,
                        backgroundColor = Color.Transparent,
                        disabledBackgroundColor = Color.Transparent,
                        thumbColor = colors.primary,
                    ),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            Row(Modifier.fillMaxWidth()) {
                Text(
                    text = formatMs(if (dragging && duration > 0) (dragValue * duration).toInt() else position),
                    style = COUITheme.textStyles.bodyS,
                    color = colors.labelSecondary,
                )
                Spacer(Modifier.weight(1f))
                Text(
                    text = formatMs(duration),
                    style = COUITheme.textStyles.bodyS,
                    color = colors.labelSecondary,
                )
            }

            Spacer(Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                CouiCircleIconButton(
                    onClick = { controller.prev() },
                    enabled = multiTrack,
                    size = 46.dp,
                    tonal = true,
                    contentDescription = stringResource(R.string.audio_prev),
                ) {
                    Icon(
                        imageVector = COUIIcons.ChevronBackward,
                        contentDescription = null,
                        tint = colors.labelPrimary,
                        modifier = Modifier.size(24.dp),
                    )
                }
                Spacer(Modifier.width(20.dp))
                CouiCircleIconButton(
                    onClick = { controller.toggle() },
                    size = 60.dp,
                    containerColor = colors.primary.copy(alpha = if (colors.isDark) 0.24f else 0.16f),
                    contentDescription = stringResource(
                        if (playing) R.string.audio_pause else R.string.audio_play,
                    ),
                ) {
                    com.auramusic.wiki.classic.coui.CouiMorphStateIcon(
                        targetState = playing,
                        icon = { isPlaying -> if (isPlaying) COUIIcons.Pause else COUIIcons.Play },
                        tint = { colors.primary },
                        size = 30.dp,
                    )
                }
                Spacer(Modifier.width(20.dp))
                CouiCircleIconButton(
                    onClick = { controller.next() },
                    enabled = multiTrack,
                    size = 46.dp,
                    tonal = true,
                    contentDescription = stringResource(R.string.audio_next),
                ) {
                    Icon(
                        imageVector = COUIIcons.ChevronForward,
                        contentDescription = null,
                        tint = colors.labelPrimary,
                        modifier = Modifier.size(24.dp),
                    )
                }
            }

            Spacer(Modifier.height(14.dp))
            // 固定单行高度操作槽（44.dp）：常规态与多选态原地平滑切换，杜绝多选时增删行引发整张抽屉跳变
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(44.dp),
                contentAlignment = Alignment.Center,
            ) {
                if (!selectionMode) {
                    val trackForComment = current
                    val resolvedAlbumName = albumName.ifBlank { stringResource(R.string.unknown_song) }
                    val resolvedTrackName = trackForComment?.name.orEmpty().ifBlank { stringResource(R.string.unknown_song) }
                    val hostActivity = context as? Activity
                    val compactActions = albumId > 0L
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        // 多曲专辑加入歌单：对齐评论按钮交互，弹出菜单明确选择「当前曲目加入歌单」或「全部曲目加入歌单」；单曲直达歌单
                        val playlistClickState = io.github.suqi8.coui.kmp.basic.rememberPreciseClickState()
                        Box(modifier = Modifier.weight(1f)) {
                            PageActionButton(
                                text = stringResource(R.string.form_action_playlist),
                                iconVector = com.auramusic.wiki.classic.coui.CouiSemanticIcons.Playlist,
                                kind = PageActionKind.Tonal,
                                accent = colors.primary,
                                small = compactActions,
                                enabled = current != null || albumId > 0L,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .preciseClickAnchor(playlistClickState),
                                onClick = {
                                    if (multiTrack && albumId > 0L && trackForComment != null) {
                                        showPlaylistTargetPicker = true
                                    } else if (trackForComment != null) {
                                        onAddToPlaylist(trackForComment)
                                    } else if (albumId > 0L) {
                                        onAddAlbumToPlaylist()
                                    }
                                },
                            )
                            val playlistPopupItems = remember(resolvedTrackName, queue.size) {
                                listOf(
                                    context.getString(R.string.audio_playlist_song, resolvedTrackName),
                                    context.getString(R.string.audio_playlist_album, queue.size),
                                )
                            }
                            io.github.suqi8.coui.kmp.overlay.OverlayListPopup(
                                show = showPlaylistTargetPicker && multiTrack && albumId > 0L && trackForComment != null,
                                popupPositionProvider = io.github.suqi8.coui.kmp.basic.ListPopupDefaults.ContextMenuPositionProvider,
                                preciseClickState = playlistClickState,
                                onDismissRequest = { showPlaylistTargetPicker = false },
                            ) {
                                io.github.suqi8.coui.kmp.basic.ListPopupColumn {
                                    playlistPopupItems.forEachIndexed { idx, label ->
                                        io.github.suqi8.coui.kmp.basic.DropdownImpl(
                                            text = label,
                                            optionSize = playlistPopupItems.size,
                                            isSelected = false,
                                            index = idx,
                                            onSelectedIndexChange = { which ->
                                                showPlaylistTargetPicker = false
                                                if (which == 0 && trackForComment != null) {
                                                    onAddToPlaylist(trackForComment)
                                                } else {
                                                    onAddAlbumToPlaylist()
                                                }
                                            },
                                        )
                                    }
                                }
                            }
                        }
                        if (albumId > 0L) {
                            val isSub = albumSubscribed == true
                            PageActionButton(
                                text = stringResource(
                                    if (isSub) R.string.album_collected_short
                                    else R.string.album_collect_short,
                                ),
                                iconVector = if (isSub) {
                                    com.auramusic.wiki.classic.coui.CouiSemanticIcons.FavoritesFill
                                } else {
                                    com.auramusic.wiki.classic.coui.CouiSemanticIcons.Favorites
                                },
                                kind = PageActionKind.Tonal,
                                accent = if (isSub) colors.green else colors.violet,
                                small = true,
                                modifier = Modifier.weight(1f),
                                onClick = {
                                    if (hostActivity != null) {
                                        val desired = albumSubscribed?.let { !it }
                                        ContributionActions.toggleAlbumCollect(
                                            hostActivity,
                                            albumId,
                                            resolvedAlbumName,
                                            hostActivity.window.decorView,
                                            desired,
                                        ) { nextSub ->
                                            albumSubscribed = nextSub
                                        }
                                    }
                                },
                            )
                        }
                        // 单曲 / 专辑评论选择：通过 rememberPreciseClickState + preciseClickAnchor 跟踪真实点击位置弹出
                        val commentClickState = io.github.suqi8.coui.kmp.basic.rememberPreciseClickState()
                        Box(modifier = Modifier.weight(1f)) {
                            PageActionButton(
                                text = stringResource(R.string.audio_comment),
                                iconVector = com.auramusic.wiki.classic.coui.CouiSemanticIcons.Comment,
                                kind = PageActionKind.Tonal,
                                accent = colors.azure,
                                small = compactActions,
                                enabled = current != null || albumId > 0L,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .preciseClickAnchor(commentClickState),
                                onClick = {
                                    if (albumId > 0L && trackForComment != null) {
                                        showCommentTargetPicker = true
                                    } else if (albumId > 0L) {
                                        onComment(CommentRequest(true, albumId, resolvedAlbumName))
                                    } else if (trackForComment != null) {
                                        onComment(CommentRequest(false, trackForComment.id, resolvedTrackName))
                                    }
                                },
                            )
                            val popupItems = remember(resolvedTrackName, resolvedAlbumName) {
                                listOf(
                                    context.getString(R.string.audio_comment_song, resolvedTrackName),
                                    context.getString(R.string.audio_comment_album, resolvedAlbumName),
                                )
                            }
                            io.github.suqi8.coui.kmp.overlay.OverlayListPopup(
                                show = showCommentTargetPicker && albumId > 0L && trackForComment != null,
                                popupPositionProvider = io.github.suqi8.coui.kmp.basic.ListPopupDefaults.ContextMenuPositionProvider,
                                preciseClickState = commentClickState,
                                onDismissRequest = { showCommentTargetPicker = false },
                            ) {
                                io.github.suqi8.coui.kmp.basic.ListPopupColumn {
                                    popupItems.forEachIndexed { idx, label ->
                                        io.github.suqi8.coui.kmp.basic.DropdownImpl(
                                            text = label,
                                            optionSize = popupItems.size,
                                            isSelected = false,
                                            index = idx,
                                            onSelectedIndexChange = { which ->
                                                showCommentTargetPicker = false
                                                if (which == 0 && trackForComment != null) {
                                                    onComment(
                                                        CommentRequest(
                                                            isAlbum = false,
                                                            targetId = trackForComment.id,
                                                            targetName = resolvedTrackName,
                                                            altIsAlbum = true,
                                                            altTargetId = albumId,
                                                            altTargetName = resolvedAlbumName,
                                                        ),
                                                    )
                                                } else {
                                                    onComment(
                                                        CommentRequest(
                                                            isAlbum = true,
                                                            targetId = albumId,
                                                            targetName = resolvedAlbumName,
                                                            altIsAlbum = if (trackForComment != null) false else null,
                                                            altTargetId = trackForComment?.id ?: 0L,
                                                            altTargetName = resolvedTrackName,
                                                        ),
                                                    )
                                                }
                                            },
                                        )
                                    }
                                }
                            }
                        }
                    }
                } else {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = stringResource(
                                if (selectedIndices.size == queue.size) R.string.download_audio_unselect_all
                                else R.string.playlist_select_all,
                            ),
                            style = COUITheme.textStyles.bodyS,
                            color = colors.primary,
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .clickable {
                                    haptic(CouiHapticEffect.Switch)
                                    if (selectedIndices.size == queue.size) {
                                        selectedIndices.clear()
                                    } else {
                                        selectedIndices.clear()
                                        for (i in queue.indices) selectedIndices.add(i)
                                    }
                                }
                                .padding(horizontal = 8.dp, vertical = 6.dp),
                        )
                        Text(
                            text = stringResource(R.string.action_clear),
                            style = COUITheme.textStyles.bodyS,
                            color = if (selectedIndices.isNotEmpty()) colors.labelSecondary else colors.disable,
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .clickable(enabled = selectedIndices.isNotEmpty()) {
                                    haptic(CouiHapticEffect.Switch)
                                    selectedIndices.clear()
                                }
                                .padding(horizontal = 8.dp, vertical = 6.dp),
                        )
                        Spacer(Modifier.weight(1f))
                        PageActionButton(
                            text = stringResource(R.string.audio_add_selected_to_playlist, selectedIndices.size),
                            iconVector = com.auramusic.wiki.classic.coui.CouiSemanticIcons.Playlist,
                            kind = PageActionKind.Primary,
                            small = true,
                            enabled = selectedIndices.isNotEmpty(),
                            onClick = {
                                val ids = selectedIndices
                                    .sorted()
                                    .mapNotNull { idx -> queue.getOrNull(idx)?.id }
                                if (ids.isNotEmpty()) {
                                    onAddSelectedToPlaylist(ids)
                                }
                                selectedIndices.clear()
                                selectionMode = false
                            },
                        )
                    }
                }
            }

        }
        val queuePaneContent: @Composable ColumnScope.(Boolean) -> Unit = { fullPaneHeight ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = if (selectionMode) {
                        stringResource(R.string.audio_queue_selected, selectedIndices.size)
                    } else {
                        stringResource(R.string.audio_queue)
                    },
                    style = COUITheme.textStyles.bodyL,
                    color = colors.labelPrimary,
                    modifier = Modifier.weight(1f),
                )
                if (multiTrack) {
                    Text(
                        text = stringResource(
                            if (selectionMode) R.string.audio_queue_done else R.string.audio_queue_select,
                        ),
                        style = COUITheme.textStyles.bodyM,
                        color = colors.primary,
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .clickable {
                                haptic(CouiHapticEffect.Switch)
                                selectionMode = !selectionMode
                                if (!selectionMode) selectedIndices.clear()
                            }
                            .padding(horizontal = 8.dp, vertical = 4.dp),
                    )
                }
            }
            val queueRowContent: @Composable (Int, AudioPreviewController.Track) -> Unit = { index, track ->
                    if (index > 0) HorizontalDivider(color = colors.divider)
                    val selected = index == controller.index()
                    val checked = selectedIndices.contains(index)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(
                                when {
                                    selected -> colors.primary.copy(alpha = if (colors.isDark) 0.14f else 0.08f)
                                    checked -> colors.primary.copy(alpha = if (colors.isDark) 0.10f else 0.05f)
                                    else -> Color.Transparent
                                },
                            )
                            .combinedClickable(
                                onClick = {
                                    if (selectionMode) {
                                        if (checked) selectedIndices.remove(index) else selectedIndices.add(index)
                                    } else {
                                        controller.playIndex(index)
                                    }
                                },
                                onLongClick = {
                                    if (multiTrack) {
                                        haptic(CouiHapticEffect.Switch)
                                        if (!selectionMode) selectionMode = true
                                        if (!selectedIndices.contains(index)) selectedIndices.add(index)
                                    }
                                },
                            )
                            .padding(horizontal = 8.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        CouiCoverThumb(url = track.coverUrl, size = 38.dp, corner = 10.dp)
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            Text(
                                text = track.name.ifEmpty { stringResource(R.string.unknown_song) },
                                style = COUITheme.textStyles.bodyM,
                                color = if (selected) colors.primary else colors.labelPrimary,
                                maxLines = 3,
                                overflow = TextOverflow.Ellipsis,
                            )
                            if (track.artist.isNotEmpty()) {
                                Text(
                                    text = track.artist,
                                    style = COUITheme.textStyles.bodyXS,
                                    color = colors.labelSecondary,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                        // 固定行尾占位宽度（56.dp）并留出涟漪缓冲边距，避免多选态切换重排及复选框涟漪右侧裁切
                        Box(
                            modifier = Modifier
                                .padding(start = 8.dp, end = 4.dp)
                                .widthIn(min = 56.dp),
                            contentAlignment = Alignment.CenterEnd,
                        ) {
                            androidx.compose.animation.AnimatedContent(
                                targetState = when {
                                    selectionMode -> 1
                                    selected -> 2
                                    else -> 0
                                },
                                label = "audioQueueTrail",
                            ) { trailMode ->
                                when (trailMode) {
                                    1 -> Box(
                                        modifier = Modifier.size(38.dp),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Checkbox(
                                            state = ToggleableState(checked),
                                            onClick = {
                                                if (checked) {
                                                    selectedIndices.remove(index)
                                                } else if (!selectedIndices.contains(index)) {
                                                    selectedIndices.add(index)
                                                }
                                            },
                                        )
                                    }
                                    2 -> PagePill(
                                        text = stringResource(R.string.audio_playing),
                                        accent = colors.primary,
                                    )
                                    else -> Spacer(Modifier.size(1.dp))
                                }
                            }
                        }
                    }
                }
            if (fullPaneHeight) {
                val queueListState = rememberLazyListState()
                LazyColumn(
                    state = queueListState,
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .couiSheetFadingEdges(queueListState),
                ) {
                    itemsIndexed(queue) { index, track ->
                        queueRowContent(index, track)
                    }
                }
            } else if (compactLand) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    queue.forEachIndexed { index, track ->
                        queueRowContent(index, track)
                    }
                }
            } else {
                val queueListState = rememberLazyListState()
                LazyColumn(
                    state = queueListState,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 240.dp)
                        .couiSheetFadingEdges(queueListState),
                ) {
                    itemsIndexed(queue) { index, track ->
                        queueRowContent(index, track)
                    }
                }
            }
        }

        if (useTwoPaneSheet) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .onGloballyPositioned { colCoords ->
                        sheetColumnCoords = colCoords
                        emitCoverBottomOffset()
                    }
                    .navigationBarsPadding()
                    .height(com.auramusic.wiki.classic.coui.couiTwoPaneSheetContentHeight(104.dp, 24.dp, 460.dp))
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 12.dp),
            ) {
                val leftW = com.auramusic.wiki.classic.coui.couiAudioSheetLeftWeight(audioSheetMaxW)
                Column(
                    modifier = Modifier
                        .weight(leftW)
                        .fillMaxHeight()
                        .verticalScroll(sheetScroll)
                        .padding(end = 12.dp),
                ) {
                    playerPaneContent()
                }
                Box(
                    modifier = Modifier
                        .fillMaxHeight()
                        .width(0.75.dp)
                        .background(colors.divider),
                )
                Column(
                    modifier = Modifier
                        .weight((1f - leftW).coerceAtLeast(0.45f))
                        .fillMaxHeight()
                        .padding(start = 12.dp),
                ) {
                    queuePaneContent(true)
                }
            }
        } else {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .onGloballyPositioned { colCoords ->
                        sheetColumnCoords = colCoords
                        emitCoverBottomOffset()
                    }
                    .navigationBarsPadding()
                    .then(if (compactLand) Modifier.verticalScroll(sheetScroll) else Modifier)
                    .padding(horizontal = 24.dp)
                    .padding(bottom = 16.dp),
            ) {
                playerPaneContent()
                Spacer(Modifier.height(14.dp))
                queuePaneContent(false)
            }
        }
    }
}

/**
 * 原版 `SpectrumSeekBar` 的 COUI 波形轨道层：
 * - 固定横向多色渐变（`primary → azure → violet`），不随播放位置整体变色；
 * - 已解析区（`0..waveformCoverage`）绘制真实响度波形，未覆盖区绘制低矮呼吸柱并随解析逐步填满；
 * - 已播放区（`0..progress`）以满亮度（`1.0f`）绘制，未播放区压暗（`0.32f`），未解析区再压暗（`×0.55f`）。
 */
@Composable
private fun CouiSpectrumWaveformTrack(
    progress: Float,
    waveform: FloatArray?,
    waveformCoverage: Float,
    loading: Boolean,
    analyzing: Boolean,
    phase: Float,
    modifier: Modifier = Modifier,
) {
    val colors = COUITheme.colorScheme
    val spectrumColors = remember(colors.primary, colors.azure, colors.violet) {
        listOf(colors.primary, colors.azure, colors.violet)
    }
    Canvas(modifier = modifier) {
        val width = size.width
        val height = size.height
        if (width <= 0f || height <= 0f) return@Canvas
        val centerY = height / 2f
        val barW = 3.dp.toPx()
        val gap = 2.dp.toPx()
        val step = barW + gap
        val maxH = 14.dp.toPx()
        val minH = 3.dp.toPx()
        val barCount = max(1, (width / step).toInt())
        val playX = width * progress.coerceIn(0f, 1f)
        val gradientBrush = Brush.horizontalGradient(
            colors = spectrumColors,
            startX = 0f,
            endX = width,
        )

        if (loading || analyzing) {
            val glowH = minH * 2f
            drawRoundRect(
                color = colors.primary.copy(alpha = if (loading) 0.14f else 0.08f),
                topLeft = Offset(0f, centerY - glowH),
                size = Size(width, glowH * 2f),
                cornerRadius = CornerRadius(glowH, glowH),
            )
        }

        fun drawPass(played: Boolean) {
            var idx = 0
            var x = barW / 2f
            while (x <= width - barW / 2f && idx < barCount) {
                val barFraction = if (barCount <= 1) 0f else idx / (barCount - 1).toFloat()
                val provisional = !loading && waveform != null && waveformCoverage < 0.999f && barFraction > waveformCoverage
                val ratio = if (!loading && waveform != null && waveform.isNotEmpty() && !provisional) {
                    val localFrac = if (waveformCoverage >= 0.999f) {
                        barFraction
                    } else {
                        (barFraction / waveformCoverage.coerceAtLeast(0.0001f)).coerceIn(0f, 1f)
                    }
                    0.12f + 0.88f * sampleWaveformLinear(waveform, localFrac)
                } else {
                    val breath = 0.5f + 0.5f * sin(phase + barFraction * 5f)
                    0.10f + 0.30f * breath
                }
                val amp = minH + (maxH - minH) * ratio
                var alpha = if (played) 1f else 0.32f
                if (provisional) alpha *= 0.55f
                if (!played && (loading || analyzing)) {
                    val drift = sin(phase + idx * 0.32f)
                    alpha *= (0.8f + 0.2f * (drift + 1f) / 2f)
                }
                drawRoundRect(
                    brush = gradientBrush,
                    topLeft = Offset(x - barW / 2f, centerY - amp / 2f),
                    size = Size(barW, amp),
                    cornerRadius = CornerRadius(barW / 2f, barW / 2f),
                    alpha = alpha.coerceIn(0f, 1f),
                )
                x += step
                idx++
            }
        }

        // 未播放底层：整条横向渐变压暗绘制
        drawPass(played = false)
        // 已播放前景：裁到播放点以内满亮度绘制
        if (!loading && progress > 0f) {
            clipRect(left = 0f, top = 0f, right = playX, bottom = height) {
                drawPass(played = true)
            }
        }
    }
}

private fun sampleWaveformLinear(data: FloatArray, fraction: Float): Float {
    if (data.isEmpty()) return 0f
    val pos = fraction.coerceIn(0f, 1f) * (data.size - 1)
    val low = pos.toInt()
    val high = (low + 1).coerceAtMost(data.lastIndex)
    val blend = pos - low
    return data[low] * (1f - blend) + data[high] * blend
}

private fun formatMs(ms: Int): String {
    val total = (ms.coerceAtLeast(0)) / 1000
    return String.format(Locale.CHINA, "%d:%02d", total / 60, total % 60)
}

/**
 * 方向 4（r39 升级）：从当前封面采样双色低饱和弥散环境光（主色 + 色相区分的次色），
 * 6×6 轻量网格采样、无第三方 Palette 依赖，按深浅色模式温和钳位饱和度与明度。
 */
internal fun extractCoverAmbientColors(bitmap: Bitmap, isDark: Boolean): Pair<Color, Color>? {
    if (bitmap.isRecycled || bitmap.width <= 0 || bitmap.height <= 0) return null
    val w = bitmap.width
    val h = bitmap.height
    val grid = 6
    var rSum = 0f
    var gSum = 0f
    var bSum = 0f
    var weightSum = 0f
    val hsv = FloatArray(3)
    val samples = ArrayList<Int>(grid * grid)
    for (gx in 1..grid) {
        val px = ((w * gx) / (grid + 1)).coerceIn(0, w - 1)
        for (gy in 1..grid) {
            val py = ((h * gy) / (grid + 1)).coerceIn(0, h - 1)
            val pixel = bitmap.getPixel(px, py)
            if (AndroidColor.alpha(pixel) < 128) continue
            AndroidColor.colorToHSV(pixel, hsv)
            val sat = hsv[1]
            val value = hsv[2]
            if (value < 0.10f || (value > 0.94f && sat < 0.08f)) continue
            samples.add(pixel)
            val weight = 0.35f + sat * 1.4f
            rSum += AndroidColor.red(pixel) * weight
            gSum += AndroidColor.green(pixel) * weight
            bSum += AndroidColor.blue(pixel) * weight
            weightSum += weight
        }
    }
    if (weightSum <= 0.01f) return null
    val avgRgb = AndroidColor.rgb(
        (rSum / weightSum).roundToInt().coerceIn(0, 255),
        (gSum / weightSum).roundToInt().coerceIn(0, 255),
        (bSum / weightSum).roundToInt().coerceIn(0, 255),
    )
    val primaryHsv = FloatArray(3)
    AndroidColor.colorToHSV(avgRgb, primaryHsv)
    primaryHsv[1] = primaryHsv[1].coerceIn(0.30f, if (isDark) 0.74f else 0.58f)
    primaryHsv[2] = if (isDark) primaryHsv[2].coerceIn(0.50f, 0.80f) else primaryHsv[2].coerceIn(0.46f, 0.74f)
    val primaryColor = Color(AndroidColor.HSVToColor(primaryHsv))

    // 挑选色相差异 >= 35° 且饱和度较高的辅色；单色封面则顺时针偏移 +28° 合成自然邻近双色
    var bestSecondaryScore = -1f
    val bestSecondaryHsv = FloatArray(3)
    for (pixel in samples) {
        AndroidColor.colorToHSV(pixel, hsv)
        val rawDiff = abs(hsv[0] - primaryHsv[0])
        val hueDiff = min(rawDiff, 360f - rawDiff)
        if (hueDiff >= 35f) {
            val score = hsv[1] * 1.3f + (hueDiff / 180f) * 0.5f
            if (score > bestSecondaryScore) {
                bestSecondaryScore = score
                bestSecondaryHsv[0] = hsv[0]
                bestSecondaryHsv[1] = hsv[1]
                bestSecondaryHsv[2] = hsv[2]
            }
        }
    }
    if (bestSecondaryScore < 0f) {
        bestSecondaryHsv[0] = (primaryHsv[0] + 28f) % 360f
        bestSecondaryHsv[1] = (primaryHsv[1] * 0.92f).coerceIn(0.28f, 0.70f)
        bestSecondaryHsv[2] = primaryHsv[2]
    } else {
        bestSecondaryHsv[1] = bestSecondaryHsv[1].coerceIn(0.28f, if (isDark) 0.72f else 0.56f)
        bestSecondaryHsv[2] = if (isDark) bestSecondaryHsv[2].coerceIn(0.48f, 0.78f) else bestSecondaryHsv[2].coerceIn(0.46f, 0.72f)
    }
    val secondaryColor = Color(AndroidColor.HSVToColor(bestSecondaryHsv))
    return primaryColor to secondaryColor
}

/**
 * 方向 3（r41 精修版）：零闪变、全屏幕安全区可拖动吸附的迷你悬浮音频预览封面。
 *
 * - 根治闪变：会话存活期间保持组合树常驻，通过同帧原子 `graphicsLayer { alpha }` 与容器形变层交接，
 *   并复用顶层预解码 `sharedCoverBitmap`，彻底消除 `AnimatedVisibility` 卸载重建与异步占位双闪；
 * - 视觉精修：双色封面环境光柔晕（播放态微呼吸）、渐变圆头 `3dp` 进度环、播放态 3 柱微律动频谱徽标与精致关闭角标。
 */
@Composable
internal fun CouiFloatingAudioMiniCover(
    sessionActive: Boolean,
    visible: Boolean,
    morphing: Boolean = false,
    morphToMini: Boolean = false,
    morphWindowReady: Boolean = true,
    sharedCoverBitmap: ImageBitmap? = null,
    ambientPrimary: Color = COUITheme.colorScheme.primary,
    ambientSecondary: Color = COUITheme.colorScheme.azure,
    onDockBoundsChanged: ((Offset, Float) -> Unit)? = null,
    onDockCoordsChanged: ((LayoutCoordinates?) -> Unit)? = null,
    onExpand: () -> Unit,
    onClose: () -> Unit,
    bottomClearancePx: Float = 0f,
    modifier: Modifier = Modifier,
) {
    if (!sessionActive) return
    val context = LocalContext.current
    val controller = remember { AudioPreviewController.get(context) }
    val colors = COUITheme.colorScheme
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val rawHaptic = rememberCouiHaptic()
    var tick by remember { mutableIntStateOf(0) }

    DisposableEffect(sessionActive) {
        val listener = object : AudioPreviewController.Listener {
            override fun onAudioStateChanged() {
                tick++
            }

            override fun onAudioProgress(positionMs: Int, durationMs: Int) {
                tick++
            }
        }
        controller.addListener(listener)
        onDispose { controller.removeListener(listener) }
    }
    @Suppress("UNUSED_EXPRESSION")
    tick

    val current = controller.current()
    val playing = controller.state() == AudioPreviewController.State.PLAYING
    val duration = controller.durationMs().coerceAtLeast(0)
    val position = controller.positionMs().coerceAtLeast(0)
    val progress = if (duration > 0) (position.toFloat() / duration).coerceIn(0f, 1f) else 0f
    val layoutDir = androidx.compose.ui.platform.LocalLayoutDirection.current
    val safeBars = WindowInsets.displayCutout.union(WindowInsets.navigationBars).asPaddingValues()
    val safeLeftPx = with(density) { safeBars.calculateLeftPadding(layoutDir).toPx() }
    val safeRightPx = with(density) { safeBars.calculateRightPadding(layoutDir).toPx() }
    val statusTopPx = with(density) { WindowInsets.statusBars.asPaddingValues().calculateTopPadding().toPx() }
    val navBottomPx = with(density) { WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding().toPx() }
    val interactiveNow = visible && !morphing
    val showNow = shouldShowMiniCoverDuringMorph(
        visible = visible,
        hasActiveMorph = morphing,
        morphToMini = morphToMini,
        morphWindowReady = morphWindowReady,
    )

    var haloPulse by remember(current?.coverUrl) { mutableFloatStateOf(0f) }
    LaunchedEffect(interactiveNow, playing, current?.coverUrl) {
        if (!interactiveNow || !playing) return@LaunchedEffect
        val periodNs = 2_400_000_000.0
        var lastNanos = 0L
        while (true) {
            withFrameNanos { frameNanos ->
                if (lastNanos != 0L) {
                    haloPulse = advanceAmbientPhase(
                        currentPhase = haloPulse,
                        deltaNanos = frameNanos - lastNanos,
                        periodNanos = periodNs,
                    )
                }
                lastNanos = frameNanos
            }
        }
    }

    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val bubbleDp = 60.dp
        val outerDp = bubbleDp + 10.dp
        val marginDp = 12.dp
        val maxW = with(density) { maxWidth.toPx() }
        val maxH = with(density) { maxHeight.toPx() }
        val bubblePx = with(density) { bubbleDp.toPx() }
        val containerPx = with(density) { outerDp.toPx() }
        val marginPx = with(density) { marginDp.toPx() }
        val padPx = with(density) { 5.dp.toPx() }
        val extraBottomPx = bottomClearancePx.coerceAtLeast(0f)
        val dockBounds = WindowLayoutMetrics.computeFloatingDockPosition(
            maxW,
            maxH,
            containerPx,
            marginPx,
            safeLeftPx,
            safeRightPx,
            statusTopPx,
            navBottomPx,
            extraBottomPx,
            WikiPrefs.miniPlayerOnRight(context),
            WikiPrefs.miniPlayerYFraction(context),
            0f,
            0f,
            false,
            false,
        )
        val leftX = dockBounds[2]
        val rightX = dockBounds[3]
        val minY = dockBounds[4]
        val maxY = dockBounds[5]

        var initialized by remember { mutableStateOf(false) }
        var lastWindowW by remember { mutableFloatStateOf(0f) }
        val offsetX = remember { Animatable(dockBounds[0]) }
        val offsetY = remember { Animatable(dockBounds[1]) }

        LaunchedEffect(maxW, maxH, safeLeftPx, safeRightPx, minY, maxY) {
            if (maxW > 0f && maxH > 0f) {
                val widthChanged = initialized && kotlin.math.abs(maxW - lastWindowW) > 24f
                val target = WindowLayoutMetrics.computeFloatingDockPosition(
                    maxW,
                    maxH,
                    containerPx,
                    marginPx,
                    safeLeftPx,
                    safeRightPx,
                    statusTopPx,
                    navBottomPx,
                    extraBottomPx,
                    WikiPrefs.miniPlayerOnRight(context),
                    WikiPrefs.miniPlayerYFraction(context),
                    offsetX.value,
                    offsetY.value,
                    initialized,
                    widthChanged,
                )
                offsetX.snapTo(target[0])
                offsetY.snapTo(target[1])
                initialized = true
                lastWindowW = maxW
                onDockBoundsChanged?.invoke(
                    Offset(offsetX.value + padPx, offsetY.value + padPx),
                    bubblePx,
                )
            }
        }

        val expandDesc = stringResource(R.string.audio_mini_expand)
        val closeDesc = stringResource(R.string.audio_close)

        Box(
            modifier = Modifier
                .offset { IntOffset(offsetX.value.roundToInt(), offsetY.value.roundToInt()) }
                .size(outerDp)
                .graphicsLayer {
                    // 原子切换 alpha，杜绝卸载/重挂引发的闪变与二次淡入
                    alpha = if (showNow) 1f else 0f
                }
                .then(
                    if (interactiveNow) {
                        Modifier.pointerInput(leftX, rightX, minY, maxY, maxH) {
                            detectDragGestures(
                                onDragEnd = {
                                    val snapRight = offsetX.value + containerPx / 2f >= maxW / 2f
                                    val targetX = if (snapRight) rightX else leftX
                                    val clampedY = offsetY.value.coerceIn(minY, maxY)
                                    val frac = if (maxH > 0f) clampedY / maxH else 0.68f
                                    WikiPrefs.setMiniPlayerDock(context, snapRight, frac)
                                    onDockBoundsChanged?.invoke(
                                        Offset(targetX + padPx, clampedY + padPx),
                                        bubblePx,
                                    )
                                    if (HapticsManager.sceneEnabled(context, WikiPrefs.KEY_HAPTIC_SCENE_GESTURE)) {
                                        rawHaptic(CouiHapticEffect.Switch)
                                    }
                                    scope.launch {
                                        offsetX.animateTo(
                                            targetX,
                                            spring(
                                                dampingRatio = Spring.DampingRatioMediumBouncy,
                                                stiffness = Spring.StiffnessMedium,
                                            ),
                                        )
                                    }
                                    scope.launch {
                                        offsetY.animateTo(clampedY, spring(stiffness = Spring.StiffnessMedium))
                                    }
                                },
                                onDrag = { change, dragAmount ->
                                    change.consume()
                                    scope.launch {
                                        offsetX.snapTo((offsetX.value + dragAmount.x).coerceIn(leftX, rightX))
                                        offsetY.snapTo((offsetY.value + dragAmount.y).coerceIn(minY, maxY))
                                    }
                                },
                            )
                        }
                    } else {
                        Modifier
                    },
                ),
            contentAlignment = Alignment.Center,
        ) {
            // 双色封面柔光外晕（播放态轻呼吸，暂停态定格当前相位零跳变）
            val pulsePhase = haloPulse
            val haloAlpha = if (playing) {
                (if (colors.isDark) 0.34f else 0.24f) * (0.84f + 0.16f * sin(pulsePhase))
            } else {
                if (colors.isDark) 0.20f else 0.14f
            }
            Box(
                modifier = Modifier
                    .size(bubbleDp)
                    .drawBehind {
                        drawCircle(
                            brush = Brush.radialGradient(
                                colors = listOf(
                                    ambientPrimary.copy(alpha = haloAlpha),
                                    ambientSecondary.copy(alpha = haloAlpha * 0.45f),
                                    Color.Transparent,
                                ),
                                radius = size.minDimension * 0.66f,
                            ),
                            radius = size.minDimension * 0.66f,
                        )
                    }
                    .shadow(10.dp, CircleShape, ambientColor = ambientPrimary, spotColor = ambientPrimary)
                    .clip(CircleShape)
                    .background(colors.cardBackground)
                    .border(
                        width = 0.75.dp,
                        color = if (colors.isDark) Color.White.copy(alpha = 0.16f) else colors.divider.copy(alpha = 0.55f),
                        shape = CircleShape,
                    )
                    .onGloballyPositioned { coords ->
                        if (coords.isAttached && coords.size.width > 0) {
                            onDockCoordsChanged?.invoke(coords)
                            onDockBoundsChanged?.invoke(
                                coords.positionOnScreen(),
                                coords.size.width.toFloat(),
                            )
                        }
                    }
                    .semantics { contentDescription = expandDesc }
                    .then(
                        if (interactiveNow) {
                            Modifier.clickable {
                                if (HapticsManager.sceneEnabled(context, WikiPrefs.KEY_HAPTIC_SCENE_NAV)) {
                                    rawHaptic(CouiHapticEffect.Switch)
                                }
                                onExpand()
                            }
                        } else {
                            Modifier
                        },
                    ),
                contentAlignment = Alignment.Center,
            ) {
                CouiCoverThumb(
                    url = current?.coverUrl,
                    size = bubbleDp - 8.dp,
                    corner = (bubbleDp - 8.dp) / 2f,
                    preloadedBitmap = sharedCoverBitmap,
                )
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val strokePx = 2.75.dp.toPx()
                    val inset = strokePx / 2f + 0.5.dp.toPx()
                    val arcSize = Size(size.width - inset * 2f, size.height - inset * 2f)
                    val topLeft = Offset(inset, inset)
                    drawArc(
                        color = ambientPrimary.copy(alpha = if (colors.isDark) 0.24f else 0.18f),
                        startAngle = -90f,
                        sweepAngle = 360f,
                        useCenter = false,
                        topLeft = topLeft,
                        size = arcSize,
                        style = Stroke(width = strokePx),
                    )
                    if (progress > 0f) {
                        drawArc(
                            brush = Brush.sweepGradient(
                                0.0f to ambientPrimary,
                                0.55f to ambientSecondary,
                                1.0f to ambientPrimary,
                            ),
                            startAngle = -90f,
                            sweepAngle = 360f * progress,
                            useCenter = false,
                            topLeft = topLeft,
                            size = arcSize,
                            style = Stroke(width = strokePx, cap = StrokeCap.Round),
                        )
                    }
                }
                // 右下角状态徽标：播放态 3 柱微律动音频指示器，暂停态切清晰播放图标
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(3.dp)
                        .size(19.dp)
                        .clip(CircleShape)
                        .background(ambientPrimary)
                        .border(1.dp, colors.cardBackground, CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    if (playing) {
                        MiniEqualizerBars(phase = haloPulse, tint = Color.White)
                    } else {
                        Icon(
                            imageVector = COUIIcons.Play,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(11.dp),
                        )
                    }
                }
            }
            // 右上角轻量关闭圆钮（停止播放）
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .size(22.dp)
                    .shadow(4.dp, CircleShape)
                    .clip(CircleShape)
                    .background(colors.cardBackground.copy(alpha = if (colors.isDark) 0.94f else 0.96f))
                    .border(0.75.dp, colors.divider.copy(alpha = 0.65f), CircleShape)
                    .semantics { contentDescription = closeDesc }
                    .then(if (interactiveNow) Modifier.clickable { onClose() } else Modifier),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = COUIIcons.Close,
                    contentDescription = null,
                    tint = colors.labelSecondary,
                    modifier = Modifier.size(12.dp),
                )
            }
        }
    }
}

@Composable
private fun MiniEqualizerBars(phase: Float, tint: Color) {
    Canvas(modifier = Modifier.size(10.dp)) {
        val barW = size.width * 0.22f
        val gap = size.width * 0.14f
        val totalW = barW * 3f + gap * 2f
        val startX = (size.width - totalW) / 2f
        val heights = floatArrayOf(
            0.38f + 0.50f * ((sin(phase * 2.0) + 1.0) * 0.5).toFloat(),
            0.48f + 0.46f * ((sin(phase * 2.0 + 2.1) + 1.0) * 0.5).toFloat(),
            0.34f + 0.54f * ((sin(phase * 2.0 + 4.2) + 1.0) * 0.5).toFloat(),
        )
        for (i in 0..2) {
            val h = (size.height * heights[i]).coerceAtLeast(barW)
            val x = startX + i * (barW + gap)
            drawRoundRect(
                color = tint,
                topLeft = Offset(x, size.height - h),
                size = Size(barW, h),
                cornerRadius = CornerRadius(barW / 2f, barW / 2f),
            )
        }
    }
}

internal data class CoverMorphSpec(
    val coverUrl: String?,
    val trackTitle: String,
    val toMini: Boolean,
    val startOrigin: Offset,
    val startSizePx: Float,
    val startCornerDp: Float,
    val endOrigin: Offset,
    val endSizePx: Float,
    val endCornerDp: Float,
)

internal data class CoverMorphFrame(
    val x: Float,
    val y: Float,
    val sizePx: Float,
    val cornerDp: Float,
    val ringAlpha: Float,
)

/** 容器化共享形变实时帧参数（覆盖抛物线弧线位移 + 容器壳层平顺圆盘↔卡片扩展 + 飞行微浮缩放 + 进度环淡入）。 */
internal data class ContainerMorphFrame(
    val coverX: Float,
    val coverY: Float,
    val coverSizePx: Float,
    val coverCornerDp: Float,
    val shellX: Float,
    val shellY: Float,
    val shellWidthPx: Float,
    val shellHeightPx: Float,
    val shellCornerDp: Float,
    val shellAlpha: Float,
    val ringAlpha: Float,
    val liftScale: Float = 1f,
    val elevationDp: Float = 10f,
)

/** r45：音频概览 ↔ 悬浮球 COUI 17 流体弹簧参数（严格遵循 LocalCouiMotionScale）。 */
internal data class AudioMorphSpringParams(
    val enabled: Boolean,
    val dampingRatio: Float,
    val stiffness: Float,
    val visibilityThreshold: Float,
)

/**
 * 纯函数（r46）：计算音频概览封面 ↔ 悬浮球 COUI 临界阻尼弹簧参数。
 * - 采用干脆利落的临界阻尼区间：最小化 `stiffness = 260f / damping = 0.90f`（~315ms）、
 *   展开 `stiffness = 290f / damping = 0.92f`（~285ms），清晰展现离位/复位过程且绝不发慢拖沓；
 * - 弹簧周期 T ∝ 1/√k，刚度按 1/scale² 随 [motionScale] 缩放；关闭动效（<= 0.01f）直接跳过飞行过渡。
 */
internal fun computeAudioMorphSpringParams(
    toMini: Boolean,
    motionScale: Float,
): AudioMorphSpringParams {
    if (motionScale <= 0.01f) {
        return AudioMorphSpringParams(
            enabled = false,
            dampingRatio = 1f,
            stiffness = 1000f,
            visibilityThreshold = 0.01f,
        )
    }
    val safeScale = motionScale.coerceIn(0.4f, 2.5f)
    // r54：展开弹簧（260f / 0.96f，~390ms）与 COUI OverlayBottomSheet 临界阻尼进场同频，
    // 配合 120fps 实时 LayoutCoordinates 落点追踪实现 0.0px 零跳变交接。
    val baseStiffness = 260f
    val damping = if (toMini) 0.90f else 0.96f
    return AudioMorphSpringParams(
        enabled = true,
        dampingRatio = damping,
        stiffness = (baseStiffness / (safeScale * safeScale)).coerceIn(60f, 900f),
        visibilityThreshold = if (toMini) 0.002f else 0.001f,
    )
}

/** 纯函数：计算抽屉封面 ↔ 悬浮迷你封面 COUI 弹簧形变在进度 `progress` 处的实时帧参数（兼容既有单测契约）。 */
internal fun computeCoverMorphFrame(
    progress: Float,
    toMini: Boolean,
    startX: Float,
    startY: Float,
    startSizePx: Float,
    startCornerDp: Float,
    endX: Float,
    endY: Float,
    endSizePx: Float,
    endCornerDp: Float,
): CoverMorphFrame {
    val p = progress.coerceIn(0f, 1f)
    val curX = startX + (endX - startX) * p
    val curY = startY + (endY - startY) * p
    val curSize = (startSizePx + (endSizePx - startSizePx) * p).coerceAtLeast(1f)
    val curCorner = (startCornerDp + (endCornerDp - startCornerDp) * p).coerceAtLeast(0f)
    val ringAlpha = if (toMini) {
        ((p - 0.55f) / 0.45f).coerceIn(0f, 1f)
    } else {
        (1f - p / 0.35f).coerceIn(0f, 1f)
    }
    return CoverMorphFrame(curX, curY, curSize, curCorner, ringAlpha)
}

/** 纯函数：按真实帧间隔增量推进氛围光/呼吸相位，暂停时停止推进即定格当前角度零跳变。 */
internal fun advanceAmbientPhase(
    currentPhase: Float,
    deltaNanos: Long,
    periodNanos: Double,
): Float {
    if (deltaNanos <= 0L || periodNanos <= 0.0) return currentPhase
    val twoPi = (PI * 2.0).toFloat()
    val deltaRad = ((deltaNanos.toDouble() / periodNanos) * twoPi).toFloat()
    val next = (currentPhase + deltaRad) % twoPi
    return if (next < 0f) next + twoPi else next
}

/**
 * 纯函数（r55）：计算形变目标落点——
 * - 最小化时跟踪迷你悬浮球最新停靠点；
 * - 展开时在 0..0.52 瞄准上次静止落点，彻底隔离抽屉刚进场尚在屏底时的剧烈向下拉扯（根治 S 型折返与 +150px 过冲）；
 * - 0.52..0.82 结合与静止落点的平滑接近度因子（`proxHi = 105px → proxLo = 24px`）连续吸合抽屉实时封面槽，
 *   末段（`progress >= 0.82` 且抽屉到位）100% 锁定实时槽位，移交瞬间 0.0px 零跳变。
 */
internal fun computeBlendedMorphTargetX(
    progress: Float,
    toMini: Boolean,
    settledX: Float,
    liveSheetX: Float,
    hasLiveSheet: Boolean,
    miniX: Float,
    hasMini: Boolean,
): Float {
    if (toMini) return if (hasMini) miniX else settledX
    if (!hasLiveSheet) return settledX
    val t = ((progress - 0.52f) / 0.30f).coerceIn(0f, 1f)
    val smooth = t * t * (3f - 2f * t)
    return settledX + (liveSheetX - settledX) * smooth
}

@JvmOverloads
internal fun computeBlendedMorphTargetY(
    progress: Float,
    toMini: Boolean,
    settledY: Float,
    liveSheetY: Float,
    hasLiveSheet: Boolean,
    miniY: Float,
    hasMini: Boolean,
    proximityHighPx: Float = 105f,
    proximityLowPx: Float = 24f,
): Float {
    if (toMini) return if (hasMini) miniY else settledY
    if (!hasLiveSheet) return settledY
    val t = ((progress - 0.52f) / 0.30f).coerceIn(0f, 1f)
    val progressWeight = t * t * (3f - 2f * t)
    val dist = abs(liveSheetY - settledY)
    val span = (proximityHighPx - proximityLowPx).coerceAtLeast(1f)
    val pRaw = ((proximityHighPx - dist) / span).coerceIn(0f, 1f)
    val proximityWeight = pRaw * pRaw * (3f - 2f * pRaw)
    val weight = progressWeight * proximityWeight
    return settledY + (liveSheetY - settledY) * weight
}

/**
 * 纯函数（r56）：按水平跨度自适应计算音频封面 ↔ 悬浮球抛物线基准弧高（px）。
 * - 横跨屏幕（右侧停靠 ↔ 左侧封面槽，约 900px）时提供约 78dp（~273px）基准弧高：
 *   返回抽屉（`0.85x`）约 232px 饱满 `a > 0` 开口向上 ∪ 弧，最小化（`1.0x`）约 273px 轻盈 `a < 0` ∩ 弧；
 * - 配合 [computeContainerMorphFrame] 内的水平跨度衰减，左侧同列停靠仍平滑收敛归零无折返。
 */
internal fun computeAudioMorphArcLiftPx(
    horizontalSpanPx: Float,
    density: Float,
): Float {
    val safeDensity = density.coerceAtLeast(1f)
    val minPx = 56f * safeDensity
    val maxPx = 86f * safeDensity
    return (abs(horizontalSpanPx) * 0.30f).coerceIn(minPx, maxPx)
}

/**
 * 纯函数（r45 COUI 17 流体封面离位/复位形变引擎）：
 * 以封面圆心为视觉锚点，在最小化（toMini=true）与展开（toMini=false）之间让封面以抛物线弧度、
 * 中段微浮缩放（1.0 → 1.085 → 1.0）与柔和光晕阴影平稳离位与复位，起止帧 100% 精准贴合零跳变。
 */
internal fun computeContainerMorphFrame(
    progress: Float,
    toMini: Boolean,
    startX: Float,
    startY: Float,
    startSizePx: Float,
    startCornerDp: Float,
    endX: Float,
    endY: Float,
    endSizePx: Float,
    endCornerDp: Float,
    arcLiftPx: Float,
    cardExtraWidthPx: Float,
    cardPaddingPx: Float,
): ContainerMorphFrame {
    val p = progress.coerceIn(0f, 1f)
    val flightBell = sin(p * PI).toFloat().coerceAtLeast(0f)
    // r54 全 8 情景抛物线校准（屏幕 Y 向下，视觉数学坐标 Y_math = -Y_screen）：
    // 1. 水平跨度衰减：当悬浮球停靠左侧与抽屉封面同列（|dx| 很小）时，按水平跨度平滑收敛垂直弧度，
    //    杜绝左停靠上下直飞时出现反向折返或诡异凸起；
    // 2. 最小化（toMini=true）：使用数学 a < 0（开口向下 ∩，屏幕 coverY = linearY - arc），轻盈起跳脱离抽屉；
    // 3. 返回抽屉（toMini=false）：使用数学 a > 0（开口向上 ∪，屏幕 coverY = linearY + arc），
    //    右侧靠下返回时顺势下兜并随底部升起的抽屉同向汇入，右侧靠上返回时先顺势下落再平缓切入封面槽。
    val horizSpanRef = (startSizePx.coerceAtLeast(1f) * 1.8f)
    val horizScale = (abs(endX - startX) / horizSpanRef).coerceIn(0f, 1f)
    val effectiveArc = (if (toMini) arcLiftPx else arcLiftPx * 0.85f) * horizScale
    val arc = (flightBell * effectiveArc).coerceAtLeast(0f)
    val coverX = startX + (endX - startX) * p
    val linearY = startY + (endY - startY) * p
    val coverY = if (toMini) (linearY - arc) else (linearY + arc)
    val coverSize = (startSizePx + (endSizePx - startSizePx) * p).coerceAtLeast(1f)
    val coverCorner = (startCornerDp + (endCornerDp - startCornerDp) * p).coerceAtLeast(0f)

    // 全程平滑单调权重：收起时从 1→0 平顺缩圆，展开时从 0→1 平顺舒展
    val smooth = p * p * (3f - 2f * p)
    val cardWeight = if (toMini) (1f - smooth) else smooth
    val pad = cardPaddingPx.coerceAtLeast(0f) * cardWeight
    val shellW = coverSize + pad * 2f + cardExtraWidthPx.coerceAtLeast(0f) * cardWeight
    val shellH = coverSize + pad * 2f
    val shellX = coverX - pad
    val shellY = coverY - pad
    val shellCorner = coverCorner + 6f * cardWeight
    val shellAlpha = if (toMini) {
        (0.92f - 0.16f * smooth).coerceIn(0f, 1f)
    } else {
        (0.76f * (1f - ((p - 0.72f) / 0.28f).coerceIn(0f, 1f))).coerceIn(0f, 1f)
    }
    val ringAlpha = if (toMini) {
        ((p - 0.45f) / 0.50f).coerceIn(0f, 1f)
    } else {
        (1f - (p / 0.42f)).coerceIn(0f, 1f)
    }
    // 取消气球式放大与逐帧阴影重建（恒定 1.0f / 10dp），杜绝掉帧与诡异弹跳
    return ContainerMorphFrame(
        coverX = coverX,
        coverY = coverY,
        coverSizePx = coverSize,
        coverCornerDp = coverCorner,
        shellX = shellX,
        shellY = shellY,
        shellWidthPx = shellW,
        shellHeightPx = shellH,
        shellCornerDp = shellCorner,
        shellAlpha = shellAlpha,
        ringAlpha = ringAlpha,
        liftScale = 1f,
        elevationDp = 10f,
    )
}

/**
 * 纯函数（r59）：决定迷你悬浮球在跨窗形变交接期间是否应保持可见。
 * - 非形变期按 [visible] 正常显隐；
 * - 展开起飞首帧（`hasActiveMorph && !morphToMini && !morphWindowReady`）继续停留在原位托底，
 *   待独立 Dialog 窗口完成首帧绘制提交后再原子隐身，彻底消除跨窗新建窗口导致的 1 帧空洞。
 */
internal fun shouldShowMiniCoverDuringMorph(
    visible: Boolean,
    hasActiveMorph: Boolean,
    morphToMini: Boolean,
    morphWindowReady: Boolean,
): Boolean = when {
    !hasActiveMorph -> visible
    !morphToMini && !morphWindowReady -> true
    else -> false
}

/**
 * 供 `CouiMainShell`（子包 `.coui`）挂载的跨 Tab 音频预览与悬浮迷你封面托管层。
 * 放在 `com.auramusic.wiki.classic` 同包内直接衔接包级私有的 `AudioPreviewController` 与 `PlaylistManager`，
 * 共享同一份预解码封面位图与双色环境光，驱动抽屉封面 ↔ 迷你悬浮封面之间的零闪变容器形变动效。
 */
/**
 * 纯函数（2026-12-16）：当用户从曲目数相异的专辑/单曲抽屉最小化后直接展开新抽屉时，
 * 优先使用由新抽屉纯布局几何反推的静止封面 Y（`windowBottomY - coverFromBottomPx`，
 * 100% 不受 `OverlayBottomSheet` 入场滑行 `translationY` 影响），彻底消除末帧在旧抽屉位置跳变至新抽屉位置。
 */
internal fun resolveExpandMorphSettledY(
    fallbackSettledY: Float,
    predictedSheetBottomInsetPx: Float,
    overlayBottomScreenY: Float,
    predictedSignatureMatches: Boolean,
): Float {
    if (predictedSignatureMatches && predictedSheetBottomInsetPx > 0f && overlayBottomScreenY > 0f) {
        return (overlayBottomScreenY - predictedSheetBottomInsetPx).coerceAtLeast(0f)
    }
    return fallbackSettledY
}

internal fun audioRequestLayoutSignature(request: AudioPreviewRequest?): String {
    if (request == null) return ""
    val firstId = request.tracks.firstOrNull()?.id ?: 0L
    return "${request.albumId}#${request.tracks.size}#$firstId"
}

@androidx.compose.runtime.Stable
/**
 * 进程级 COUI 音频会话镜像：在横竖屏旋转 / 窗口尺寸变更导致 Activity 重建时保留活跃请求与最小化态，
 * 避免单例播放器继续出声而界面上的悬浮球/抽屉丢失。
 */
internal object CouiAudioSessionMirror {
    @Volatile
    var request: AudioPreviewRequest? = null
        private set

    @Volatile
    var minimized: Boolean = false
        private set

    fun sync(req: AudioPreviewRequest?, min: Boolean) {
        request = req
        minimized = if (req == null) false else min
    }

    fun restoreIfActive(context: android.content.Context): AudioPreviewRequest? {
        val req = request ?: return null
        val ctrl = AudioPreviewController.get(context)
        if (ctrl.current() == null && ctrl.queue().isEmpty()) {
            clear()
            return null
        }
        return req
    }

    fun clear() {
        request = null
        minimized = false
    }
}

internal class CouiAudioShellState(
    audioRequest: AudioPreviewRequest?,
    minimized: Boolean,
) {
    var audioRequest by androidx.compose.runtime.mutableStateOf(audioRequest)
    var minimized by androidx.compose.runtime.mutableStateOf(minimized)
    var lastAudio by androidx.compose.runtime.mutableStateOf(audioRequest)
    var commentRequest by androidx.compose.runtime.mutableStateOf<CommentRequest?>(null)
    var sheetCoverOrigin by androidx.compose.runtime.mutableStateOf<Offset?>(null)
    var sheetCoverOriginSignature by androidx.compose.runtime.mutableStateOf("")
    var sheetCoverFromBottomPx by androidx.compose.runtime.mutableFloatStateOf(0f)
    var sheetCoverFromBottomSignature by androidx.compose.runtime.mutableStateOf("")
    var liveSheetCoverOrigin by androidx.compose.runtime.mutableStateOf<Offset?>(null)
    var sheetCoverCoords: LayoutCoordinates? = null
    var sheetCoverSizePx by androidx.compose.runtime.mutableFloatStateOf(0f)
    var miniCoverOrigin by androidx.compose.runtime.mutableStateOf<Offset?>(null)
    var miniCoverCoords: LayoutCoordinates? = null
    var miniCoverSizePx by androidx.compose.runtime.mutableFloatStateOf(0f)
    var prevMinimized by androidx.compose.runtime.mutableStateOf(minimized)
    var activeMorph by androidx.compose.runtime.mutableStateOf<CoverMorphSpec?>(null)
    var morphStarted by androidx.compose.runtime.mutableStateOf(false)
    var morphWindowReady by androidx.compose.runtime.mutableStateOf(false)
    var morphToken by androidx.compose.runtime.mutableIntStateOf(0)
    val morphProgress = Animatable(0f)
    // r53：单例共享预解码封面位图与双色环境光，杜绝抽屉 / 悬浮球 / 飞行形变层三处重复解码闪变
    var sharedCoverBitmap by androidx.compose.runtime.mutableStateOf<ImageBitmap?>(null)
    var ambientPrimary by androidx.compose.runtime.mutableStateOf(Color.Transparent)
    var ambientSecondary by androidx.compose.runtime.mutableStateOf(Color.Transparent)
}

@Composable
internal fun rememberCouiAudioShellState(
    audioRequest: AudioPreviewRequest?,
    minimized: Boolean,
): CouiAudioShellState {
    val context = LocalContext.current
    val controller = remember { AudioPreviewController.get(context) }
    val colors = COUITheme.colorScheme
    val density = LocalDensity.current
    val motionScale = com.auramusic.wiki.classic.coui.LocalCouiMotionScale.current
    val state = remember { CouiAudioShellState(audioRequest, minimized) }
    state.audioRequest = audioRequest
    state.minimized = minimized
    if (audioRequest != null) state.lastAudio = audioRequest

    var hostTick by remember { mutableIntStateOf(0) }
    DisposableEffect(audioRequest != null) {
        if (audioRequest == null) return@DisposableEffect onDispose { }
        val listener = object : AudioPreviewController.Listener {
            override fun onAudioStateChanged() {
                hostTick++
            }

            override fun onAudioProgress(positionMs: Int, durationMs: Int) {
            }
        }
        controller.addListener(listener)
        onDispose { controller.removeListener(listener) }
    }
    @Suppress("UNUSED_EXPRESSION")
    hostTick

    val activeCoverUrl = controller.current()?.coverUrl
        ?: audioRequest?.tracks?.getOrNull(audioRequest.startIndex)?.coverUrl
    var sharedCoverRaw by remember(activeCoverUrl) {
        mutableStateOf<Bitmap?>(CoverLoader.get().cachedBitmap(activeCoverUrl, 200))
    }
    DisposableEffect(activeCoverUrl) {
        var alive = true
        var retryRunnable: Runnable? = null
        val retryDelaysMs = longArrayOf(1200L, 2600L)
        val mainHandler = Handler(Looper.getMainLooper())

        fun requestCover(attempt: Int) {
            if (!alive || activeCoverUrl.isNullOrEmpty() || !CoverLoader.canLoad(activeCoverUrl)) return
            CoverLoader.get().loadBitmapAsync(activeCoverUrl, 200) { loaded ->
                if (!alive) return@loadBitmapAsync
                if (loaded != null && !loaded.isRecycled) {
                    sharedCoverRaw = loaded
                } else if (attempt < retryDelaysMs.size) {
                    val next = Runnable { requestCover(attempt + 1) }
                    retryRunnable = next
                    mainHandler.postDelayed(next, retryDelaysMs[attempt])
                }
            }
        }
        if (sharedCoverRaw == null && !activeCoverUrl.isNullOrEmpty() && CoverLoader.canLoad(activeCoverUrl)) {
            requestCover(0)
        }
        onDispose {
            alive = false
            retryRunnable?.let { mainHandler.removeCallbacks(it) }
            retryRunnable = null
        }
    }
    val sharedCoverBitmap: ImageBitmap? = remember(sharedCoverRaw) {
        val bmp = sharedCoverRaw
        if (bmp != null && !bmp.isRecycled) bmp.asImageBitmap() else null
    }
    var sharedAmbientRaw by remember(sharedCoverRaw, colors.isDark) {
        mutableStateOf<Pair<Color, Color>?>(null)
    }
    LaunchedEffect(sharedCoverRaw, colors.isDark) {
        val bmp = sharedCoverRaw
        sharedAmbientRaw = if (bmp != null && !bmp.isRecycled) {
            withContext(Dispatchers.Default) { extractCoverAmbientColors(bmp, colors.isDark) }
        } else {
            null
        }
    }
    val hostAmbientPrimary by animateColorAsState(
        targetValue = sharedAmbientRaw?.first ?: colors.primary,
        animationSpec = tween(durationMillis = 360),
        label = "hostAmbientPrimary",
    )
    val hostAmbientSecondary by animateColorAsState(
        targetValue = sharedAmbientRaw?.second ?: colors.azure,
        animationSpec = tween(durationMillis = 360),
        label = "hostAmbientSecondary",
    )
    state.sharedCoverBitmap = sharedCoverBitmap
    state.ambientPrimary = hostAmbientPrimary
    state.ambientSecondary = hostAmbientSecondary

    val currentSig = audioRequestLayoutSignature(audioRequest)
    if (currentSig.isNotEmpty() && state.sheetCoverOriginSignature.isNotEmpty() && state.sheetCoverOriginSignature != currentSig) {
        // 切换到了曲目数或内容不同的新专辑/单曲抽屉：立即作废旧抽屉高度落点，防止展开飞行瞄准旧位置后跳变
        state.sheetCoverOrigin = null
        state.liveSheetCoverOrigin = null
        state.sheetCoverCoords = null
        state.sheetCoverOriginSignature = ""
    }

    // r53：在组合首帧同步建立形变交接（零 delay、零 1 帧空洞、零双封面重影）
    if (audioRequest == null) {
        if (state.activeMorph != null || state.prevMinimized || state.morphStarted || state.morphWindowReady) {
            state.activeMorph = null
            state.morphStarted = false
            state.morphWindowReady = false
            state.prevMinimized = false
        }
    } else if (minimized != state.prevMinimized) {
        val springParams = computeAudioMorphSpringParams(toMini = minimized, motionScale = motionScale)
        // r54：离位起点优先直读实时附着的 LayoutCoordinates，避免使用上一帧或拖动前陈旧坐标
        val fromSheet = if (minimized) {
            state.sheetCoverCoords?.takeIf { it.isAttached }?.positionOnScreen() ?: state.sheetCoverOrigin
        } else {
            state.sheetCoverOrigin?.takeIf { state.sheetCoverOriginSignature == currentSig }
        }
        val toMini = state.miniCoverCoords?.takeIf { it.isAttached }?.positionOnScreen() ?: state.miniCoverOrigin
        if (fromSheet != null && minimized) {
            state.sheetCoverOrigin = fromSheet
            state.sheetCoverOriginSignature = currentSig
        }
        if (toMini != null) {
            state.miniCoverOrigin = toMini
        }
        val trackTitle = controller.current()?.name
            ?: audioRequest.tracks.getOrNull(audioRequest.startIndex)?.name.orEmpty()
        val nextSpec: CoverMorphSpec? = if (!springParams.enabled) {
            null
        } else if (!minimized && fromSheet == null && toMini != null && state.miniCoverSizePx > 0f) {
            val screenHeightPx = context.resources.displayMetrics.heightPixels.toFloat()
            val defaultTargetY = screenHeightPx * 0.55f
            CoverMorphSpec(
                coverUrl = activeCoverUrl,
                trackTitle = trackTitle,
                toMini = false,
                startOrigin = toMini,
                startSizePx = state.miniCoverSizePx,
                startCornerDp = 30f,
                endOrigin = Offset(with(density) { 24.dp.toPx() }, defaultTargetY),
                endSizePx = with(density) { 64.dp.toPx() },
                endCornerDp = 16f,
            )
        } else if (fromSheet != null && toMini != null && state.sheetCoverSizePx > 0f && state.miniCoverSizePx > 0f) {
            if (minimized) {
                CoverMorphSpec(
                    coverUrl = activeCoverUrl,
                    trackTitle = trackTitle,
                    toMini = true,
                    startOrigin = fromSheet,
                    startSizePx = state.sheetCoverSizePx,
                    startCornerDp = 16f,
                    endOrigin = toMini,
                    endSizePx = state.miniCoverSizePx,
                    endCornerDp = 30f,
                )
            } else {
                CoverMorphSpec(
                    coverUrl = activeCoverUrl,
                    trackTitle = trackTitle,
                    toMini = false,
                    startOrigin = toMini,
                    startSizePx = state.miniCoverSizePx,
                    startCornerDp = 30f,
                    endOrigin = fromSheet,
                    endSizePx = state.sheetCoverSizePx,
                    endCornerDp = 16f,
                )
            }
        } else {
            null
        }
        state.prevMinimized = minimized
        state.morphStarted = false
        // 最小化时独立 Dialog 已在屏上直接就绪；展开时等待新 Dialog 完成首帧提交再起飞隐藏迷你球
        state.morphWindowReady = nextSpec == null || nextSpec.toMini
        state.activeMorph = nextSpec
        if (nextSpec != null) {
            state.morphToken++
        }
    }

    LaunchedEffect(state.morphToken) {
        val spec = state.activeMorph ?: return@LaunchedEffect
        val springParams = computeAudioMorphSpringParams(toMini = spec.toMini, motionScale = motionScale)
        if (!springParams.enabled) {
            state.morphProgress.snapTo(1f)
            state.activeMorph = null
            state.morphStarted = false
            state.morphWindowReady = false
            return@LaunchedEffect
        }
        state.morphProgress.snapTo(0f)
        if (!spec.toMini && !state.morphWindowReady) {
            withTimeoutOrNull(120L) {
                snapshotFlow { state.morphWindowReady }.first { it }
            }
            state.morphWindowReady = true
        }
        state.morphStarted = true
        state.morphProgress.animateTo(
            targetValue = 1f,
            animationSpec = spring(
                dampingRatio = springParams.dampingRatio,
                stiffness = springParams.stiffness,
                visibilityThreshold = springParams.visibilityThreshold,
            ),
        )
        // 到达 1f 后同帧原子清零，与目标封面 alpha 0→1 无缝衔接
        state.activeMorph = null
        state.morphStarted = false
        state.morphWindowReady = false
    }
    return state
}

@Composable
internal fun CouiShellAudioSheetsHost(
    shellState: CouiAudioShellState,
    onMinimize: () -> Unit,
    onDismissAudio: () -> Unit,
    onShowMessage: (String) -> Unit,
) {
    val context = LocalContext.current
    val activity = context as? Activity
    val audioRequest = shellState.audioRequest
    val minimized = shellState.minimized

    shellState.lastAudio?.let { req ->
        CouiAudioPreviewSheet(
            tracks = req.tracks,
            startIndex = req.startIndex,
            show = audioRequest != null && !minimized,
            minimized = audioRequest != null && minimized,
            hideCoverForMorph = shellState.activeMorph != null,
            hideCoverForMorphProvider = { shellState.activeMorph != null },
            keepMountedForMorph = shellState.activeMorph != null,
            morphOverlayContent = {
                CouiAudioMorphFlightLayer(shellState = shellState)
            },
            sharedCoverBitmap = shellState.sharedCoverBitmap,
            albumId = req.albumId,
            albumName = req.albumName,
            onCoverBoundsChanged = { origin, sizePx, settled ->
                val reqSig = audioRequestLayoutSignature(req)
                shellState.liveSheetCoverOrigin = origin
                if (settled || shellState.sheetCoverOrigin == null || shellState.sheetCoverOriginSignature != reqSig) {
                    shellState.sheetCoverOrigin = origin
                    shellState.sheetCoverOriginSignature = reqSig
                    shellState.sheetCoverSizePx = sizePx
                }
            },
            onCoverCoordsChanged = { coords ->
                shellState.sheetCoverCoords = coords
            },
            onCoverBottomOffsetChanged = { fromBottomPx, sizePx ->
                val reqSig = audioRequestLayoutSignature(req)
                shellState.sheetCoverFromBottomPx = fromBottomPx
                shellState.sheetCoverFromBottomSignature = reqSig
                if (sizePx > 0f) {
                    shellState.sheetCoverSizePx = sizePx
                }
            },
            onMinimize = onMinimize,
            onDismiss = {
                shellState.activeMorph = null
                shellState.morphStarted = false
                shellState.morphWindowReady = false
                onDismissAudio()
            },
            onAddToPlaylist = { track ->
                if (activity != null && track != null) {
                    PlaylistManager.addSong(activity, track.id, track.name)
                }
            },
            onAddAlbumToPlaylist = {
                if (activity != null && req.albumId > 0L) {
                    PlaylistManager.addAlbum(activity, req.albumId, req.albumName)
                }
            },
            onAddSelectedToPlaylist = { ids ->
                if (activity != null) {
                    PlaylistManager.addTracks(activity, ids, req.albumName)
                }
            },
            onComment = { reqComment ->
                onMinimize()
                shellState.commentRequest = reqComment
            },
        )
    }
    var lastComment by remember { mutableStateOf<CommentRequest?>(null) }
    if (shellState.commentRequest != null) lastComment = shellState.commentRequest
    lastComment?.let { req ->
        CouiCommentSheet(
            request = req,
            show = shellState.commentRequest != null,
            onDismiss = { shellState.commentRequest = null },
            onShowMessage = onShowMessage,
        )
    }
}

@Composable
internal fun CouiShellAudioFloatingOverlay(
    shellState: CouiAudioShellState,
    onExpand: () -> Unit,
    onDismissAudio: () -> Unit,
    bottomClearancePx: Float = 0f,
) {
    val colors = COUITheme.colorScheme
    val audioRequest = shellState.audioRequest
    val minimized = shellState.minimized
    val hostAmbientPrimary = if (shellState.ambientPrimary == Color.Transparent) {
        colors.primary
    } else {
        shellState.ambientPrimary
    }
    val hostAmbientSecondary = if (shellState.ambientSecondary == Color.Transparent) {
        colors.azure
    } else {
        shellState.ambientSecondary
    }

    Box(modifier = Modifier.fillMaxSize()) {
        val activeMorph = shellState.activeMorph
        CouiFloatingAudioMiniCover(
            sessionActive = audioRequest != null,
            visible = audioRequest != null && minimized,
            morphing = activeMorph != null,
            morphToMini = activeMorph?.toMini ?: false,
            morphWindowReady = shellState.morphWindowReady,
            sharedCoverBitmap = shellState.sharedCoverBitmap,
            ambientPrimary = hostAmbientPrimary,
            ambientSecondary = hostAmbientSecondary,
            onDockBoundsChanged = { origin, sizePx ->
                shellState.miniCoverOrigin = origin
                shellState.miniCoverSizePx = sizePx
            },
            onDockCoordsChanged = { coords ->
                shellState.miniCoverCoords = coords
            },
            onExpand = onExpand,
            onClose = {
                shellState.activeMorph = null
                shellState.morphStarted = false
                shellState.morphWindowReady = false
                onDismissAudio()
            },
            bottomClearancePx = bottomClearancePx,
        )
    }
}

/**
 * r57/r59 跨窗音频封面飞行形变层：挂载在 `CouiBottomSheet.overlayContent` 顶层，
 * 全程使用 `positionOnScreen()` 对齐 Activity 内迷你悬浮球与 Dialog 内抽屉封面槽，
 * 展开首帧经 `withFrameNanos` 确认 Dialog 已绘制提交后再通知 Activity 隐身迷你球并起飞，
 * 确保飞行封面稳居抽屉与暗幕之上且首尾 0 闪帧、0.0px 零跳变。
 */
@Composable
private fun CouiAudioMorphFlightLayer(
    shellState: CouiAudioShellState,
) {
    val morph = shellState.activeMorph ?: return
    LaunchedEffect(morph) {
        if (!morph.toMini && !shellState.morphWindowReady) {
            withFrameNanos { }
            shellState.morphWindowReady = true
        }
    }
    val context = LocalContext.current
    val controller = remember { AudioPreviewController.get(context) }
    val colors = COUITheme.colorScheme
    val density = LocalDensity.current
    val hostAmbientPrimary = if (shellState.ambientPrimary == Color.Transparent) {
        colors.primary
    } else {
        shellState.ambientPrimary
    }
    val hostAmbientSecondary = if (shellState.ambientSecondary == Color.Transparent) {
        colors.azure
    } else {
        shellState.ambientSecondary
    }
    var overlayScreenOrigin by remember { mutableStateOf(Offset.Zero) }
    var overlayHeightPx by remember { mutableFloatStateOf(0f) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .onGloballyPositioned { coords ->
                if (coords.isAttached) {
                    overlayScreenOrigin = coords.positionOnScreen()
                    overlayHeightPx = coords.size.height.toFloat()
                }
            },
    ) {
        val displayProgress = if (shellState.morphStarted) {
            shellState.morphProgress.value.coerceIn(0f, 1f)
        } else {
            0f
        }
        val liveSheet = shellState.sheetCoverCoords
            ?.takeIf { it.isAttached }
            ?.positionOnScreen()
            ?: shellState.liveSheetCoverOrigin
        val liveMini = shellState.miniCoverCoords
            ?.takeIf { it.isAttached }
            ?.positionOnScreen()
            ?: shellState.miniCoverOrigin
        val activeSig = audioRequestLayoutSignature(shellState.audioRequest ?: shellState.lastAudio)
        val effectiveSettledY = if (!morph.toMini) {
            resolveExpandMorphSettledY(
                fallbackSettledY = morph.endOrigin.y,
                predictedSheetBottomInsetPx = shellState.sheetCoverFromBottomPx,
                overlayBottomScreenY = overlayScreenOrigin.y + overlayHeightPx,
                predictedSignatureMatches = activeSig.isNotEmpty() && shellState.sheetCoverFromBottomSignature == activeSig,
            )
        } else {
            morph.endOrigin.y
        }
        val liveEndX = computeBlendedMorphTargetX(
            progress = displayProgress,
            toMini = morph.toMini,
            settledX = morph.endOrigin.x,
            liveSheetX = liveSheet?.x ?: morph.endOrigin.x,
            hasLiveSheet = !morph.toMini && liveSheet != null,
            miniX = liveMini?.x ?: morph.endOrigin.x,
            hasMini = morph.toMini && liveMini != null,
        )
        val liveEndY = computeBlendedMorphTargetY(
            progress = displayProgress,
            toMini = morph.toMini,
            settledY = effectiveSettledY,
            liveSheetY = liveSheet?.y ?: effectiveSettledY,
            hasLiveSheet = !morph.toMini && liveSheet != null,
            miniY = liveMini?.y ?: morph.endOrigin.y,
            hasMini = morph.toMini && liveMini != null,
            proximityHighPx = with(density) { 30.dp.toPx() },
            proximityLowPx = with(density) { 7.dp.toPx() },
        )
        val arcLiftPx = computeAudioMorphArcLiftPx(
            horizontalSpanPx = liveEndX - morph.startOrigin.x,
            density = density.density,
        )
        val cardExtraWidthPx = 0f
        val cardPaddingPx = with(density) { 2.dp.toPx() }
        val frame = computeContainerMorphFrame(
            progress = displayProgress,
            toMini = morph.toMini,
            startX = morph.startOrigin.x - overlayScreenOrigin.x,
            startY = morph.startOrigin.y - overlayScreenOrigin.y,
            startSizePx = morph.startSizePx,
            startCornerDp = morph.startCornerDp,
            endX = liveEndX - overlayScreenOrigin.x,
            endY = liveEndY - overlayScreenOrigin.y,
            endSizePx = morph.endSizePx,
            endCornerDp = morph.endCornerDp,
            arcLiftPx = arcLiftPx,
            cardExtraWidthPx = cardExtraWidthPx,
            cardPaddingPx = cardPaddingPx,
        )
        val shellW = with(density) { frame.shellWidthPx.toDp() }
        val shellH = with(density) { frame.shellHeightPx.toDp() }
        val shellShape = RoundedCornerShape(frame.shellCornerDp.dp)
        val coverSizeDp = with(density) { frame.coverSizePx.toDp() }
        val innerInsetDp = 4.dp * frame.ringAlpha
        val innerCoverSizeDp = (coverSizeDp - innerInsetDp * 2f).coerceAtLeast(16.dp)
        val innerCoverCornerDp = (frame.coverCornerDp.dp - innerInsetDp).coerceAtLeast(0.dp)
        val coverShape = RoundedCornerShape(frame.coverCornerDp.dp)
        val morphProgressFraction = if (controller.durationMs() > 0) {
            (controller.positionMs().toFloat() / controller.durationMs().toFloat()).coerceIn(0f, 1f)
        } else {
            0f
        }
        Box(modifier = Modifier.fillMaxSize()) {
            Box(
                modifier = Modifier
                    .graphicsLayer {
                        translationX = frame.shellX
                        translationY = frame.shellY
                        alpha = frame.shellAlpha
                    }
                    .size(width = shellW, height = shellH)
                    .clip(shellShape)
                    .background(colors.cardBackground)
                    .drawBehind {
                        drawRect(
                            brush = Brush.linearGradient(
                                colors = listOf(
                                    hostAmbientPrimary.copy(alpha = if (colors.isDark) 0.28f else 0.16f),
                                    hostAmbientSecondary.copy(alpha = if (colors.isDark) 0.16f else 0.08f),
                                ),
                            ),
                        )
                    }
                    .border(
                        width = 0.75.dp,
                        color = if (colors.isDark) Color.White.copy(alpha = 0.16f) else colors.divider.copy(alpha = 0.55f),
                        shape = shellShape,
                    ),
            )
            Box(
                modifier = Modifier
                    .graphicsLayer {
                        translationX = frame.coverX
                        translationY = frame.coverY
                    }
                    .size(coverSizeDp)
                    .clip(coverShape),
                contentAlignment = Alignment.Center,
            ) {
                CouiCoverThumb(
                    url = morph.coverUrl,
                    size = innerCoverSizeDp,
                    corner = innerCoverCornerDp,
                    preloadedBitmap = shellState.sharedCoverBitmap,
                )
                if (frame.ringAlpha > 0.02f) {
                    Canvas(
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer { alpha = frame.ringAlpha },
                    ) {
                        val strokePx = 2.75.dp.toPx()
                        val inset = strokePx / 2f + 0.5.dp.toPx()
                        val arcSize = Size(size.width - inset * 2f, size.height - inset * 2f)
                        val topLeft = Offset(inset, inset)
                        drawArc(
                            color = hostAmbientPrimary.copy(alpha = if (colors.isDark) 0.24f else 0.18f),
                            startAngle = -90f,
                            sweepAngle = 360f,
                            useCenter = false,
                            topLeft = topLeft,
                            size = arcSize,
                            style = Stroke(width = strokePx),
                        )
                        if (morphProgressFraction > 0f) {
                            drawArc(
                                brush = Brush.sweepGradient(
                                    0.0f to hostAmbientPrimary,
                                    0.55f to hostAmbientSecondary,
                                    1.0f to hostAmbientPrimary,
                                ),
                                startAngle = -90f,
                                sweepAngle = 360f * morphProgressFraction,
                                useCenter = false,
                                topLeft = topLeft,
                                size = arcSize,
                                style = Stroke(width = strokePx, cap = StrokeCap.Round),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun CouiShellAudioPreviewHost(
    audioRequest: AudioPreviewRequest?,
    minimized: Boolean,
    onMinimize: () -> Unit,
    onExpand: () -> Unit,
    onDismissAudio: () -> Unit,
    onShowMessage: (String) -> Unit,
    bottomClearancePx: Float = 0f,
) {
    val shellState = rememberCouiAudioShellState(audioRequest = audioRequest, minimized = minimized)
    CouiShellAudioSheetsHost(
        shellState = shellState,
        onMinimize = onMinimize,
        onDismissAudio = onDismissAudio,
        onShowMessage = onShowMessage,
    )
    CouiShellAudioFloatingOverlay(
        shellState = shellState,
        onExpand = onExpand,
        onDismissAudio = onDismissAudio,
        bottomClearancePx = bottomClearancePx,
    )
}
