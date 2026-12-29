package com.auramusic.wiki.classic

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import com.auramusic.wiki.classic.coui.CouiActionLeadingSlot
import com.auramusic.wiki.classic.coui.CouiMorphCopyIcon
import com.auramusic.wiki.classic.coui.CouiMorphExpandIcon
import com.auramusic.wiki.classic.coui.CouiSemanticIcons
import com.auramusic.wiki.classic.coui.couiOfficialTouchMotion
import io.github.suqi8.coui.kmp.theme.LocalContentColor
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.graphics.takeOrElse
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.isSpecified
import com.auramusic.wiki.classic.coui.CouiCornerDotsIndicator
import com.auramusic.wiki.classic.coui.CouiDotsState
import com.auramusic.wiki.classic.coui.CouiPageContentScope
import com.auramusic.wiki.classic.coui.CouiRectTextField
import com.auramusic.wiki.classic.coui.CouiSmoothLinearProgress
import com.auramusic.wiki.classic.coui.couiFieldBorderColor
import com.auramusic.wiki.classic.coui.couiFieldBorderWidth
import com.auramusic.wiki.classic.coui.couiPageScroll
import com.auramusic.wiki.classic.coui.rememberExtraBottomPadding
import io.github.suqi8.coui.kmp.basic.Button
import io.github.suqi8.coui.kmp.basic.ButtonDefaults
import io.github.suqi8.coui.kmp.basic.Card
import io.github.suqi8.coui.kmp.basic.CardListGroup
import io.github.suqi8.coui.kmp.basic.HorizontalDivider
import io.github.suqi8.coui.kmp.basic.Icon
import io.github.suqi8.coui.kmp.basic.preciseClickAnchor
import io.github.suqi8.coui.kmp.basic.SnackbarHostState
import io.github.suqi8.coui.kmp.basic.Text
import io.github.suqi8.coui.kmp.basic.TextField
import io.github.suqi8.coui.kmp.basic.TextFieldMode
import io.github.suqi8.coui.kmp.layout.ListDialogItem
import io.github.suqi8.coui.kmp.overlay.OverlayListDialog
import io.github.suqi8.coui.kmp.preference.CheckboxPreference
import io.github.suqi8.coui.kmp.theme.COUITheme
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * COUI 声云资源下载页：与原版 `SoundCloudDownloadView` 共用 [SoundCloudDownloadState]
 * （底层仍是既有 SoundCloud / lucida / DownloadStore 业务类）。
 *
 * 页面顺序严格对应原版：标题与说明 → 链接卡片 → 资源信息 → 下载设置（格式下拉 + WAV 开关）
 * → 封面 / 音频并列操作与进度 → 失败清单 → 传入专辑上传（封面 / 音频 / 资料来源复选）。
 *
 * 视觉层级：每张卡片用彩色图标徽标标题区分主题，主操作（解析 / 下载音频 / 传入上传）使用 COUI
 * 主色按钮，次要操作使用对应强调色的淡色按钮，信息类用胶囊标签，不再整页单调灰白。
 */
@Composable
internal fun CouiDownloadPage(
    scope: CouiPageContentScope,
    state: SoundCloudDownloadState,
    listState: LazyListState,
    snackbarHostState: SnackbarHostState,
    onTransferToAlbum: () -> Unit,
    secondaryListState: LazyListState = rememberLazyListState(),
) {
    val context = LocalContext.current
    val focusManager = androidx.compose.ui.platform.LocalFocusManager.current
    LaunchedEffect(listState) {
        androidx.compose.runtime.snapshotFlow { listState.isScrollInProgress }.collect { scrolling ->
            if (scrolling) focusManager.clearFocus()
        }
    }
    // 将 lucida 不可用时的兜底询问路由至原生 COUI OverlayDialog，彻底消除 COUI 模式下弹出粉色 MaterialAlertDialog
    var fallbackDetail by remember { mutableStateOf("") }
    var fallbackCallback by remember {
        mutableStateOf<java.util.function.Consumer<SoundCloudDownloader.Choice>?>(null)
    }
    DisposableEffect(Unit) {
        val host = SoundCloudDownloader.FallbackPromptHost { detail, onChoose ->
            fallbackDetail = detail
            fallbackCallback = onChoose
        }
        SoundCloudDownloader.attachPromptHost(host)
        onDispose {
            fallbackCallback?.accept(SoundCloudDownloader.Choice.STOP)
            fallbackCallback = null
            SoundCloudDownloader.detachPromptHost(host)
        }
    }
    val coroutineScope = rememberCoroutineScope()
    var revision by remember { mutableIntStateOf(0) }
    DisposableEffect(state) {
        state.listener = { revision++ }
        onDispose { state.listener = null }
    }

    // 每次状态变更生成一份只读快照；输入框本身不参与重建，避免打字时丢焦点
    val ui = remember(revision) { DownloadUi(state) }
    var showFormatPicker by remember { mutableStateOf(false) }
    var detailTrack by remember { mutableStateOf<Pair<Int, SoundCloudSetClient.Track>?>(null) }

    val showMessage: (String) -> Unit = { text ->
        coroutineScope.launch { snackbarHostState.showSnackbar(text) }
    }
    val colors = COUITheme.colorScheme
    val statusDotsState = when (ui.taskPhase) {
        SoundCloudDownloadState.TaskPhase.IDLE -> CouiDotsState.Idle
        SoundCloudDownloadState.TaskPhase.CONNECTING -> CouiDotsState.Connecting
        SoundCloudDownloadState.TaskPhase.PARSING -> CouiDotsState.Parsing
        SoundCloudDownloadState.TaskPhase.RESOLVING -> CouiDotsState.Resolving
        SoundCloudDownloadState.TaskPhase.READY -> CouiDotsState.Ready
        SoundCloudDownloadState.TaskPhase.DOWNLOADING_COVER -> CouiDotsState.FetchingCover
        SoundCloudDownloadState.TaskPhase.VERIFYING_CF -> CouiDotsState.Verifying
        SoundCloudDownloadState.TaskPhase.DOWNLOADING_AUDIO -> CouiDotsState.Downloading
        SoundCloudDownloadState.TaskPhase.DECODING -> CouiDotsState.Decoding
        SoundCloudDownloadState.TaskPhase.TRANSCODING -> CouiDotsState.Transcoding
        SoundCloudDownloadState.TaskPhase.TAGGING_SAVING -> CouiDotsState.Saving
        SoundCloudDownloadState.TaskPhase.COMPLETED -> CouiDotsState.Success
        SoundCloudDownloadState.TaskPhase.PARTIAL -> CouiDotsState.Partial
        SoundCloudDownloadState.TaskPhase.FAILED -> CouiDotsState.Error
        SoundCloudDownloadState.TaskPhase.CANCELLED -> CouiDotsState.Cancelled
    }
    val sharedPlaylist = ui.playlist
    val sharedAudioLabel = if (sharedPlaylist != null) {
        val downloadable = maxOf(0, sharedPlaylist.tracks.size - sharedPlaylist.previewCount)
        val selectedList = sharedPlaylist.tracks.filter { !it.previewOnly && it.url in ui.selectedTrackUrls }
        val selectedCount = selectedList.size
        val selectedCached = selectedList.count { it.url in ui.cachedTrackUrls }
        val isFull = selectedCount == downloadable
        when {
            downloadable == 0 -> stringResource(R.string.sc_action_preview_only)
            selectedCount == 0 -> stringResource(R.string.sc_action_select_none)
            isFull && selectedCached == 0 -> stringResource(R.string.sc_action_download_all, downloadable)
            isFull && selectedCached < downloadable ->
                stringResource(R.string.sc_action_resume_set, downloadable - selectedCached)
            isFull -> stringResource(R.string.sc_action_redownload_all, downloadable)
            selectedCached == 0 -> stringResource(R.string.sc_action_download_selected, selectedCount)
            selectedCached < selectedCount ->
                stringResource(R.string.sc_action_resume_selected, selectedCount - selectedCached)
            else -> stringResource(R.string.sc_action_redownload_selected, selectedCount)
        }
    } else if (ui.localAudioCount > 0) {
        stringResource(R.string.sc_action_redownload_audio)
    } else {
        stringResource(R.string.sc_action_download_audio)
    }
    val sharedCanDownloadAudio = if (sharedPlaylist != null) {
        val downloadable = maxOf(0, sharedPlaylist.tracks.size - sharedPlaylist.previewCount)
        val selectedCount = sharedPlaylist.tracks.count { !it.previewOnly && it.url in ui.selectedTrackUrls }
        !ui.audioDownloading && !ui.coverDownloading && downloadable > 0 && selectedCount > 0
    } else {
        !ui.audioDownloading && !ui.coverDownloading
    }

    val useTwoPane = com.auramusic.wiki.classic.coui.couiUseTwoPane()
    val useRail = com.auramusic.wiki.classic.coui.couiUseNavigationRail()
    val extraBottom = if (useRail) 20.dp else 96.dp
    val panePadding = rememberExtraBottomPadding(scope.contentPadding, extraBottom)

    val dlHeaderAndInfoItems: LazyListScope.() -> Unit = {
        item(key = "dl_header") {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 8.dp),
            ) {
                Text(
                    text = stringResource(R.string.sc_title),
                    style = COUITheme.textStyles.headlineS,
                    color = colors.labelPrimary,
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = stringResource(R.string.sc_desc),
                    style = COUITheme.textStyles.bodyS,
                    color = colors.labelTertiary,
                )
            }
        }

        item(key = "dl_input") {
            DownloadSectionCard(
                title = stringResource(R.string.sc_link_title),
                iconVector = CouiSemanticIcons.Download,
                accent = colors.orange,
            ) {
                CouiRectTextField(
                    value = state.query,
                    onValueChange = { state.query = it },
                    cornerRadius = 16.dp,
                    useLabelAsPlaceholder = false,
                    modifier = Modifier.fillMaxWidth(),
                    label = stringResource(R.string.sc_link_hint),
                    singleLine = false,
                    maxLines = 3,
                    minLines = 1,
                    showClearButton = true,
                    leadingIcon = {
                        Icon(
                            imageVector = CouiSemanticIcons.Link,
                            contentDescription = null,
                            tint = colors.labelTertiary,
                            modifier = Modifier
                                .padding(start = 12.dp, end = 6.dp)
                                .size(18.dp),
                        )
                    },
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go),
                    keyboardActions = KeyboardActions(onGo = {
                        focusManager.clearFocus()
                        state.resolve()
                    }),
                )
                Spacer(Modifier.height(12.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    PageActionButton(
                        text = stringResource(R.string.sc_action_paste),
                        iconVector = CouiSemanticIcons.Paste,
                        kind = PageActionKind.Neutral,
                        modifier = Modifier.weight(1f),
                        onClick = {
                            if (!state.pasteFromClipboard()) {
                                showMessage(context.getString(R.string.sc_error_no_url))
                            }
                        },
                    )
                    PageActionButton(
                        text = stringResource(R.string.sc_action_resolve),
                        iconVector = CouiSemanticIcons.Search,
                        busy = ui.resolving,
                        busyState = CouiDotsState.Resolving,
                        kind = PageActionKind.Primary,
                        enabled = !ui.resolving && !ui.audioDownloading,
                        modifier = Modifier.weight(1f),
                        onClick = {
                            focusManager.clearFocus()
                            state.resolve()
                        },
                    )
                }
                // 解析进度接真实任务状态（state.resolving），平滑展开收起避免卡片高度硬跳
                AnimatedVisibility(
                    visible = ui.resolving,
                    enter = fadeIn(tween(150)) + expandVertically(tween(180)),
                    exit = fadeOut(tween(120)) + shrinkVertically(tween(150)),
                ) {
                    Column {
                        Spacer(Modifier.height(12.dp))
                        CouiSmoothLinearProgress(progress = null)
                        Spacer(Modifier.height(8.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            CouiCornerDotsIndicator(
                                active = true,
                                state = CouiDotsState.Resolving,
                                color = colors.primary,
                                size = 18.dp,
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = stringResource(R.string.sc_status_resolving),
                                style = COUITheme.textStyles.bodyS,
                                color = colors.primary,
                                modifier = Modifier.weight(1f),
                            )
                            PageActionButton(
                                text = stringResource(R.string.sc_action_stop),
                                iconVector = CouiSemanticIcons.Close,
                                kind = PageActionKind.Danger,
                                small = true,
                                onClick = { state.requestStop() },
                            )
                        }
                    }
                }
            }
        }

        item(key = "dl_info") {
            DownloadSectionCard(
                title = stringResource(R.string.sc_info_title),
                iconVector = CouiSemanticIcons.Info,
                accent = colors.azure,
            ) {
                val track = ui.track
                val playlist = ui.playlist
                val rawCoverUrl = track?.coverUrl ?: playlist?.artworkUrl.orEmpty()
                if (track == null && playlist == null) {
                    // 未解析 / 解析中 / 失败态采用紧凑清晰的状态面板，不渲染貌似已成功的空白封面占位
                    val dotsState = when (ui.resolvePhase) {
                        SoundCloudDownloadState.ResolvePhase.PARSING ->
                            if (ui.taskPhase == SoundCloudDownloadState.TaskPhase.RESOLVING) {
                                CouiDotsState.Resolving
                            } else {
                                CouiDotsState.Parsing
                            }
                        SoundCloudDownloadState.ResolvePhase.FAILED -> CouiDotsState.Error
                        SoundCloudDownloadState.ResolvePhase.CANCELLED -> CouiDotsState.Cancelled
                        else -> CouiDotsState.Idle
                    }
                    val statusTagText = when (ui.resolvePhase) {
                        SoundCloudDownloadState.ResolvePhase.PARSING -> "正在解析"
                        SoundCloudDownloadState.ResolvePhase.FAILED -> "解析失败"
                        SoundCloudDownloadState.ResolvePhase.CANCELLED -> "已停止"
                        else -> "尚未解析"
                    }
                    val statusTagAccent = when (ui.resolvePhase) {
                        SoundCloudDownloadState.ResolvePhase.PARSING -> colors.primary
                        SoundCloudDownloadState.ResolvePhase.FAILED -> colors.error
                        else -> colors.labelSecondary
                    }
                    val phaseLabel = when (ui.resolvePhase) {
                        SoundCloudDownloadState.ResolvePhase.PARSING ->
                            stringResource(R.string.sc_status_resolving)
                        SoundCloudDownloadState.ResolvePhase.FAILED ->
                            ui.resolveError.ifBlank { stringResource(R.string.sc_info_empty) }
                        SoundCloudDownloadState.ResolvePhase.CANCELLED ->
                            stringResource(R.string.sc_status_stopped)
                        else -> stringResource(R.string.sc_info_empty)
                    }
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .background(colors.container4)
                            .padding(14.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            CouiCornerDotsIndicator(
                                active = ui.resolvePhase == SoundCloudDownloadState.ResolvePhase.PARSING,
                                state = dotsState,
                                color = colors.primary,
                                size = 18.dp,
                            )
                            PagePill(text = statusTagText, accent = statusTagAccent)
                            Spacer(Modifier.weight(1f))
                            PagePill(
                                text = LucidaClient.formatLabel(ui.format),
                                accent = colors.violet,
                            )
                        }
                        Spacer(Modifier.height(10.dp))
                        Text(
                            text = phaseLabel,
                            style = COUITheme.textStyles.bodyM,
                            color = when (ui.resolvePhase) {
                                SoundCloudDownloadState.ResolvePhase.PARSING -> colors.primary
                                SoundCloudDownloadState.ResolvePhase.FAILED -> colors.error
                                else -> colors.labelSecondary
                            },
                        )
                        if (ui.resolvePhase == SoundCloudDownloadState.ResolvePhase.FAILED && !ui.resolving) {
                            Spacer(Modifier.height(10.dp))
                            PageActionButton(
                                text = stringResource(R.string.sc_action_retry),
                                iconVector = com.auramusic.wiki.classic.coui.CouiSemanticIcons.Refresh,
                                kind = PageActionKind.Tonal,
                                accent = colors.error,
                                small = true,
                                onClick = { state.resolve() },
                            )
                        }
                        if (ui.coverDownloading || ui.hasCover) {
                            Spacer(Modifier.height(8.dp))
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                if (ui.coverWidth > 0 && ui.coverHeight > 0) {
                                    val resText = buildString {
                                        append("${ui.coverWidth}×${ui.coverHeight}")
                                        if (ui.coverVariant.isNotEmpty()) append(" · ${ui.coverVariant}")
                                    }
                                    PagePill(
                                        text = resText,
                                        accent = colors.green,
                                        iconVector = CouiSemanticIcons.Image,
                                    )
                                } else {
                                    PagePill(
                                        text = stringResource(R.string.sc_progress_cover),
                                        accent = colors.azure,
                                        iconVector = CouiSemanticIcons.Image,
                                    )
                                }
                            }
                            if (ui.coverFileName.isNotEmpty()) {
                                Spacer(Modifier.height(6.dp))
                                Text(
                                    text = stringResource(R.string.sc_status_cover_ok, ui.coverFileName),
                                    style = COUITheme.textStyles.bodyS,
                                    color = colors.green,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                } else {
                    val isPartial = (track != null && track.previewOnly) ||
                        (playlist != null && (playlist.previewCount > 0 || playlist.unavailableCount > 0))
                    val infoDotsState = when {
                        ui.coverDownloading -> CouiDotsState.FetchingCover
                        isPartial -> CouiDotsState.Partial
                        else -> CouiDotsState.Ready
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        CouiCornerDotsIndicator(
                            active = ui.coverDownloading,
                            state = infoDotsState,
                            size = 16.dp,
                        )
                        PagePill(
                            text = when {
                                ui.coverDownloading -> "正在抓取原图封面"
                                isPartial -> "部分受限（含试听）"
                                else -> "已取得完整信息"
                            },
                            accent = when {
                                ui.coverDownloading -> colors.azure
                                isPartial -> colors.orange
                                else -> colors.green
                            },
                        )
                        Spacer(Modifier.weight(1f))
                        PagePill(
                            text = LucidaClient.formatLabel(ui.format),
                            accent = colors.violet,
                        )
                    }
                    Spacer(Modifier.height(12.dp))
                    // 上行：固定 104dp 封面 + 标题 / 艺人，绝不让窄右侧列挤压分辨率信息
                    Row(verticalAlignment = Alignment.Top) {
                        val coverTitle = track?.title?.takeIf { it.isNotBlank() }
                            ?: playlist?.title?.takeIf { it.isNotBlank() }
                        SoundCloudCover(
                            url = rawCoverUrl,
                            localFile = state.coverFile,
                            size = 104.dp,
                            corner = 18.dp,
                            contentDescription = coverTitle
                                ?.let { stringResource(R.string.a11y_song_cover, it) }
                                ?: stringResource(R.string.a11y_cover_art),
                            onDecoded = { w, h, failed ->
                                state.reportPreviewResult(rawCoverUrl, w, h, failed)
                            },
                        )
                        Spacer(Modifier.width(14.dp))
                        Column(Modifier.weight(1f)) {
                            Text(
                                text = track?.title?.ifBlank { track.url }
                                    ?: playlist?.title.orEmpty(),
                                style = COUITheme.textStyles.headlineXS.copy(fontFamily = ClassicDisplayFontFamily),
                                color = colors.labelPrimary,
                                maxLines = 3,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = if (track != null) {
                                    SoundCloudDownloadStatus.formatSingleArtistLine(
                                        track.artist,
                                        track.mainArtist,
                                    )
                                } else {
                                    playlistMeta(context, playlist!!)
                                },
                                style = COUITheme.textStyles.bodyM.copy(fontFamily = ClassicDisplayFontFamily),
                                color = colors.labelSecondary,
                                maxLines = 3,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    // 下行全宽独立信息流：分辨率、时长与试听标记永不因封面加载或长文件名被截断
                    val duration = if (track != null) {
                        track.durationMs
                    } else {
                        playlist?.totalDurationMs() ?: 0L
                    }
                    Spacer(Modifier.height(12.dp))
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        val (resLabel, resAccent) = when {
                            ui.coverWidth > 0 && ui.coverHeight > 0 -> {
                                val suffix = if (ui.coverVariant.isNotEmpty()) " · ${ui.coverVariant}" else ""
                                "${ui.coverWidth}×${ui.coverHeight}$suffix" to colors.green
                            }
                            ui.coverDownloading -> "正在获取封面分辨率…" to colors.azure
                            ui.previewWidth > 0 && ui.previewHeight > 0 ->
                                "封面 ${ui.previewWidth}×${ui.previewHeight}" to colors.azure
                            ui.coverFailed || ui.previewFailed -> "封面加载失败" to colors.error
                            rawCoverUrl.isNotEmpty() -> "封面分辨率读取中…" to colors.labelSecondary
                            else -> "无可用封面分辨率" to colors.labelTertiary
                        }
                        PagePill(
                            text = resLabel,
                            accent = resAccent,
                            iconVector = CouiSemanticIcons.Image,
                        )
                        if (duration > 0) {
                            PagePill(
                                text = formatDuration(duration),
                                accent = colors.azure,
                                iconVector = CouiSemanticIcons.Duration,
                            )
                        }
                        if (track != null && track.previewOnly) {
                            PagePill(
                                text = stringResource(R.string.sc_action_preview_only),
                                accent = colors.orange,
                            )
                        }
                        if (playlist != null && ui.localAudioCount > 0) {
                            val downloadable = maxOf(0, playlist.tracks.size - playlist.previewCount)
                            val cacheText = if (ui.localAudioCount >= downloadable && downloadable > 0) {
                                stringResource(R.string.sc_local_set_full, downloadable)
                            } else {
                                stringResource(R.string.sc_local_set_partial, ui.localAudioCount, downloadable)
                            }
                            PagePill(
                                text = cacheText,
                                accent = colors.green,
                                iconVector = CouiSemanticIcons.FileDownloads,
                            )
                        } else if (track != null && ui.localAudioCount > 0) {
                            PagePill(
                                text = stringResource(R.string.sc_local_audio_ready),
                                accent = colors.green,
                                iconVector = CouiSemanticIcons.FileDownloads,
                            )
                            if (ui.directTrackUrls.isNotEmpty()) {
                                PagePill(
                                    text = stringResource(R.string.sc_badge_direct_fallback),
                                    accent = colors.orange,
                                    iconVector = CouiSemanticIcons.Report,
                                )
                            }
                        }
                        if (ui.localCoverCached) {
                            PagePill(
                                text = stringResource(R.string.sc_local_cover_ready),
                                accent = colors.green,
                                iconVector = CouiSemanticIcons.CoverPhotos,
                            )
                        }
                    }
                    // 封面落盘文件名单独占行，与分辨率完全解耦
                    val fileCaption = when {
                        ui.coverFileName.isNotEmpty() ->
                            stringResource(R.string.sc_status_cover_ok, ui.coverFileName)
                        ui.coverDownloading -> stringResource(R.string.sc_progress_cover)
                        ui.coverFailed -> "封面下载失败，可点击「下载封面」重试"
                        rawCoverUrl.isNotEmpty() || ui.previewWidth > 0 ->
                            "已加载封面预览，点击「下载封面」保存母带原图"
                        else -> stringResource(R.string.sc_no_cover)
                    }
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = fileCaption,
                        style = COUITheme.textStyles.bodyS,
                        color = when {
                            ui.coverFileName.isNotEmpty() -> colors.green
                            ui.coverFailed -> colors.error
                            else -> colors.labelTertiary
                        },
                        maxLines = 4,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }

    }
    val dlTracksPickerItems: LazyListScope.() -> Unit = {
        val currentSetForPicker = ui.playlist
        if (currentSetForPicker != null && currentSetForPicker.tracks.isNotEmpty()) {
            couiSoundCloudTrackPicker(
                playlist = currentSetForPicker,
                isMultiTrack = ui.isMultiTrackSet,
                expanded = ui.trackListExpanded,
                busy = ui.busy,
                audioDownloading = ui.audioDownloading,
                statusDotsState = statusDotsState,
                selectedTrackUrls = ui.selectedTrackUrls,
                cachedTrackUrls = ui.cachedTrackUrls,
                directTrackUrls = ui.directTrackUrls,
                localAudioCount = ui.localAudioCount,
                directCount = ui.directFallbackItems.size,
                handoffAudioCount = ui.handoffAudioCount,
                hasAudio = ui.hasAudio,
                audioLabel = sharedAudioLabel,
                canDownloadAudio = sharedCanDownloadAudio,
                onToggleExpanded = { state.toggleTrackListExpanded() },
                onSelectAll = { state.selectAllTracks() },
                onSelectDirect = { state.selectDirectFallbackTracks() },
                onInvert = { state.invertTrackSelection() },
                onClear = { state.clearTrackSelection() },
                onToggleTrack = { state.toggleTrackSelected(it) },
                onDownloadSingle = { state.retryFailedTrack(it) },
                onDownloadSelected = { state.downloadAudio() },
                onTransferSelected = {
                    if (state.transferSelectedToAlbum()) {
                        onTransferToAlbum()
                    }
                },
                onShowDetail = { trackNo, trackItem -> detailTrack = trackNo to trackItem },
            )
        }
    }
    val dlSettingsAndActionsItems: LazyListScope.() -> Unit = {
        item(key = "dl_settings") {
            DownloadSectionCard(
                title = stringResource(R.string.sc_format_title),
                desc = stringResource(R.string.sc_format_desc),
                iconVector = CouiSemanticIcons.Tune,
                accent = colors.violet,
            ) {
                // 对照 COUI 17 规范：通过 rememberPreciseClickState + preciseClickAnchor 跟踪真实点击位置弹出
                val formats = remember { LucidaClient.FORMATS.toList() }
                val formatClickState = io.github.suqi8.coui.kmp.basic.rememberPreciseClickState()
                val formatRowShape = RoundedCornerShape(16.dp)
                Box(Modifier.fillMaxWidth()) {
                    // r34 视觉一致性优化：表面与卡片同亮度（透明底 + 展开态轻主色底），边框粗细与 CouiRectTextField 完全一致
                    val formatEnabled = !ui.audioDownloading
                    val formatBg by animateColorAsState(
                        targetValue = if (showFormatPicker) {
                            colors.primary.copy(alpha = if (colors.isDark) 0.12f else 0.06f)
                        } else {
                            Color.Transparent
                        },
                        animationSpec = tween(durationMillis = 160),
                        label = "dlFormatBg",
                    )
                    val formatBorderColor by animateColorAsState(
                        targetValue = couiFieldBorderColor(
                            focused = showFormatPicker,
                            enabled = formatEnabled,
                        ),
                        animationSpec = tween(durationMillis = 160),
                        label = "dlFormatBorder",
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 56.dp)
                            .clip(formatRowShape)
                            .background(formatBg)
                            .border(
                                width = couiFieldBorderWidth(
                                    focused = showFormatPicker,
                                    enabled = formatEnabled,
                                ),
                                color = formatBorderColor,
                                shape = formatRowShape,
                            )
                            .preciseClickAnchor(formatClickState)
                            .clickable(enabled = formatEnabled) { showFormatPicker = true }
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = CouiSemanticIcons.ConvertAudio,
                            contentDescription = null,
                            tint = if (ui.audioDownloading) colors.labelTertiary else colors.violet,
                            modifier = Modifier.size(22.dp),
                        )
                        Spacer(Modifier.width(12.dp))
                        Text(
                            text = LucidaClient.formatLabel(ui.format),
                            style = COUITheme.textStyles.bodyL,
                            color = if (ui.audioDownloading) colors.labelTertiary else colors.labelPrimary,
                            modifier = Modifier.weight(1f),
                        )
                        CouiMorphExpandIcon(
                            expanded = showFormatPicker,
                            tint = if (showFormatPicker) colors.primary else colors.labelTertiary,
                            size = 20.dp,
                        )
                    }
                    io.github.suqi8.coui.kmp.overlay.OverlayListPopup(
                        show = showFormatPicker,
                        popupPositionProvider = io.github.suqi8.coui.kmp.basic.ListPopupDefaults.ContextMenuPositionProvider,
                        preciseClickState = formatClickState,
                        onDismissRequest = { showFormatPicker = false },
                    ) {
                        io.github.suqi8.coui.kmp.basic.ListPopupColumn {
                            formats.forEachIndexed { index, value ->
                                io.github.suqi8.coui.kmp.basic.DropdownImpl(
                                    text = LucidaClient.formatLabel(value),
                                    optionSize = formats.size,
                                    isSelected = value == ui.format,
                                    index = index,
                                    onSelectedIndexChange = {
                                        showFormatPicker = false
                                        state.setFormat(formats[it])
                                    },
                                )
                            }
                        }
                    }
                }
                Spacer(Modifier.height(12.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.sc_convert_title),
                            style = COUITheme.textStyles.bodyL,
                            color = colors.labelPrimary,
                        )
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = stringResource(R.string.sc_convert_desc),
                            style = COUITheme.textStyles.bodyS,
                            color = colors.labelTertiary,
                        )
                    }
                    Spacer(Modifier.width(12.dp))
                    io.github.suqi8.coui.kmp.basic.Switch(
                        checked = ui.convertToWav,
                        onCheckedChange = { state.setConvertToWav(it) },
                        enabled = !ui.busy,
                    )
                }
            }
        }

        item(key = "dl_actions") {
            val audioLabel = sharedAudioLabel
            val canDownloadAudio = sharedCanDownloadAudio
            val coverLabel = if (ui.localCoverCached) {
                stringResource(R.string.sc_action_redownload_cover)
            } else {
                stringResource(R.string.sc_action_download_cover)
            }
            Column(Modifier.padding(horizontal = 16.dp, vertical = 6.dp)) {
                // 原版：下载封面与下载音频并列一行，且不分属不同卡片；固定单行防文字折行截断
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    PageActionButton(
                        text = coverLabel,
                        iconVector = CouiSemanticIcons.CoverPhotos,
                        busy = ui.coverDownloading,
                        busyState = CouiDotsState.FetchingCover,
                        kind = PageActionKind.Tonal,
                        accent = colors.azure,
                        enabled = !ui.coverDownloading && !ui.audioDownloading,
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                        onClick = { state.downloadCover() },
                    )
                    PageActionButton(
                        text = audioLabel,
                        iconVector = CouiSemanticIcons.FileDownloads,
                        busy = ui.audioDownloading,
                        busyState = statusDotsState,
                        kind = PageActionKind.Primary,
                        enabled = canDownloadAudio,
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                        onClick = { state.downloadAudio() },
                    )
                }
                AnimatedVisibility(
                    visible = ui.coverDownloading || ui.audioDownloading,
                    enter = fadeIn(tween(150)) + expandVertically(tween(180)),
                    exit = fadeOut(tween(120)) + shrinkVertically(tween(150)),
                ) {
                    Column {
                        Spacer(Modifier.height(12.dp))
                        val realProgress = if (ui.audioDownloading) {
                            ui.audioPercent?.let { (it / 100f).coerceIn(0f, 1f) }
                        } else {
                            null
                        }
                        CouiSmoothLinearProgress(progress = realProgress)
                    }
                }
                Spacer(Modifier.height(12.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(colors.container4)
                        .padding(start = 14.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    CouiCornerDotsIndicator(
                        active = ui.busy,
                        state = statusDotsState,
                        color = colors.primary,
                        size = 18.dp,
                    )
                    Spacer(Modifier.width(10.dp))
                    Text(
                        text = ui.status.ifEmpty { stringResource(R.string.sc_status_idle) },
                        style = COUITheme.textStyles.bodyS,
                        color = colors.labelSecondary,
                        modifier = Modifier
                            .weight(1f)
                            .padding(vertical = 8.dp),
                    )
                    if (ui.busy) {
                        PageActionButton(
                            text = stringResource(R.string.sc_action_stop),
                            iconVector = CouiSemanticIcons.Close,
                            kind = PageActionKind.Danger,
                            small = true,
                            onClick = { state.requestStop() },
                        )
                    }
                    if (ui.hasRetry) {
                        PageActionButton(
                            text = stringResource(R.string.sc_action_retry),
                            iconVector = CouiSemanticIcons.Refresh,
                            kind = PageActionKind.Tonal,
                            enabled = !ui.busy,
                            small = true,
                            onClick = { state.runRetry() },
                        )
                    }
                }
            }
        }

        if (ui.failed.isNotEmpty()) {
            item(key = "dl_failures") {
                DownloadSectionCard(
                    title = stringResource(R.string.sc_failures_title),
                    iconVector = CouiSemanticIcons.Report,
                    accent = colors.error,
                ) {
                    if (ui.failed.size > 1) {
                        PageActionButton(
                            text = stringResource(R.string.sc_failure_retry_all, ui.failed.size),
                            iconVector = CouiSemanticIcons.Refresh,
                            kind = PageActionKind.Tonal,
                            accent = colors.error,
                            enabled = !ui.busy,
                            small = true,
                            modifier = Modifier.fillMaxWidth(),
                            onClick = { state.retryAllFailedTracks() },
                        )
                        Spacer(Modifier.height(8.dp))
                    }
                    ui.failed.forEachIndexed { index, failure ->
                        if (index > 0) HorizontalDivider(color = colors.divider)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(
                                    text = failure.track.title.ifBlank { failure.track.url },
                                    style = COUITheme.textStyles.bodyM.copy(fontFamily = ClassicDisplayFontFamily),
                                    color = colors.labelPrimary,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                if (failure.reason.isNotBlank()) {
                                    Spacer(Modifier.height(2.dp))
                                    Text(
                                        text = failure.reason,
                                        style = COUITheme.textStyles.bodyXS,
                                        color = colors.error,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                            Spacer(Modifier.width(8.dp))
                            PageActionButton(
                                text = stringResource(R.string.sc_failure_retry),
                                iconVector = CouiSemanticIcons.Refresh,
                                kind = PageActionKind.Tonal,
                                enabled = !ui.busy,
                                small = true,
                                onClick = { state.retryFailedTrack(failure.track) },
                            )
                        }
                    }
                }
            }
        }

        if (!ui.busy && ui.directFallbackItems.isNotEmpty()) {
            item(key = "dl_direct_warning") {
                DownloadSectionCard(
                    title = stringResource(R.string.sc_direct_warning_title),
                    desc = stringResource(R.string.sc_direct_warning_desc, ui.directFallbackItems.size),
                    iconVector = CouiSemanticIcons.Report,
                    accent = colors.orange,
                ) {
                    PageActionButton(
                        text = stringResource(R.string.sc_direct_retry_all, ui.directFallbackItems.size),
                        iconVector = CouiSemanticIcons.Refresh,
                        kind = PageActionKind.Tonal,
                        accent = colors.orange,
                        enabled = !ui.busy,
                        small = true,
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                        onClick = { state.redownloadDirectFallbackTracks() },
                    )
                    Spacer(Modifier.height(8.dp))
                    ui.directFallbackItems.forEachIndexed { index, item ->
                        if (index > 0) HorizontalDivider(color = colors.divider)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(
                                    text = "${item.trackNo}. ${item.track.title.ifBlank { item.track.url }}",
                                    style = COUITheme.textStyles.bodyM.copy(fontFamily = ClassicDisplayFontFamily),
                                    color = colors.labelPrimary,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = "已使用声云公开直连下载（低码率）",
                                    style = COUITheme.textStyles.bodyXS,
                                    color = colors.orange,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            Spacer(Modifier.width(8.dp))
                            PageActionButton(
                                text = stringResource(R.string.sc_failure_retry),
                                iconVector = CouiSemanticIcons.Refresh,
                                kind = PageActionKind.Tonal,
                                accent = colors.orange,
                                enabled = !ui.busy,
                                small = true,
                                singleLine = true,
                                onClick = { state.retryFailedTrack(item.track) },
                            )
                        }
                    }
                }
            }
        }

    }
    val dlHandoffItems: LazyListScope.() -> Unit = {
        item(key = "dl_handoff") {
            DownloadSectionCard(
                title = stringResource(R.string.sc_handoff_title),
                desc = stringResource(R.string.sc_handoff_desc),
                iconVector = CouiSemanticIcons.Upload,
                accent = colors.green,
            ) {
                CardListGroup {
                    item(key = "cover") {
                        CheckboxPreference(
                            title = stringResource(R.string.sc_handoff_cover),
                            checked = ui.wantCover,
                            enabled = ui.hasCover && !ui.busy,
                            onCheckedChange = { state.setWantCover(it) },
                        )
                    }
                    item(key = "audio") {
                        CheckboxPreference(
                            title = when {
                                ui.handoffAudioCount > 0 ->
                                    "${stringResource(R.string.sc_handoff_audio)}（已就绪 ${ui.handoffAudioCount} 首）"
                                ui.isMultiTrackSet && ui.localAudioCount > 0 ->
                                    "${stringResource(R.string.sc_handoff_audio)}（${stringResource(R.string.sc_handoff_audio_selected_not_ready)}）"
                                else -> stringResource(R.string.sc_handoff_audio)
                            },
                            checked = ui.wantAudio,
                            enabled = ui.hasAudio && !ui.busy,
                            onCheckedChange = { state.setWantAudio(it) },
                        )
                    }
                    item(key = "source") {
                        CheckboxPreference(
                            title = stringResource(R.string.sc_handoff_source),
                            checked = ui.wantSource,
                            enabled = ui.hasSource && !ui.busy,
                            onCheckedChange = { state.setWantSource(it) },
                        )
                    }
                    item(key = "album_title") {
                        val titleBase = stringResource(R.string.sc_handoff_album_title)
                        val titleLabel = if (ui.hasAlbumTitle) {
                            "$titleBase（${SoundCloudDownloadStatus.compactTitle(ui.handoffAlbumTitle, 20)}）"
                        } else {
                            titleBase
                        }
                        CheckboxPreference(
                            title = titleLabel,
                            checked = ui.wantAlbumTitle,
                            enabled = ui.hasAlbumTitle && !ui.busy,
                            onCheckedChange = { state.setWantAlbumTitle(it) },
                        )
                    }
                    item(key = "release_date") {
                        val dateBase = stringResource(R.string.sc_handoff_release_date)
                        val dateLabel = if (ui.hasReleaseDate) {
                            "$dateBase（${ui.handoffReleaseDate}）"
                        } else {
                            dateBase
                        }
                        CheckboxPreference(
                            title = dateLabel,
                            checked = ui.wantReleaseDate,
                            enabled = ui.hasReleaseDate && !ui.busy,
                            onCheckedChange = { state.setWantReleaseDate(it) },
                        )
                    }
                    item(key = "intro") {
                        val introBase = stringResource(
                            if (ui.isMultiTrackIntro) R.string.sc_handoff_intro_album
                            else R.string.sc_handoff_intro_single,
                        )
                        val introLabel = if (ui.hasDescription) {
                            "$introBase（${SoundCloudDownloadStatus.compactTitle(ui.handoffDescription, 18)}）"
                        } else {
                            introBase
                        }
                        CheckboxPreference(
                            title = introLabel,
                            checked = ui.wantDescription,
                            enabled = ui.hasDescription && !ui.busy,
                            onCheckedChange = { state.setWantDescription(it) },
                        )
                    }
                }
                Spacer(Modifier.height(12.dp))
                PageActionButton(
                    text = stringResource(R.string.sc_action_handoff),
                    iconVector = CouiSemanticIcons.Upload,
                    kind = PageActionKind.Primary,
                    enabled = ui.canHandoff,
                    modifier = Modifier.fillMaxWidth(),
                    onClick = {
                        if (state.transferToAlbum()) {
                            onTransferToAlbum()
                        } else {
                            showMessage(context.getString(R.string.sc_handoff_none))
                        }
                    },
                )
            }
        }
    }

    if (useTwoPane) {
        val rightListState = secondaryListState
        LaunchedEffect(rightListState) {
            androidx.compose.runtime.snapshotFlow { rightListState.isScrollInProgress }.collect { scrolling ->
                if (scrolling) focusManager.clearFocus()
            }
        }
        Box(Modifier.fillMaxSize()) {
            Row(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .widthIn(max = 1180.dp)
                    .fillMaxSize(),
            ) {
                LazyColumn(
                    state = listState,
                    modifier = Modifier
                        .weight(0.48f)
                        .fillMaxHeight()
                        .couiPageScroll(scope),
                    contentPadding = panePadding,
                    flingBehavior = io.github.suqi8.coui.kmp.utils.rememberCOUIFlingBehavior(),
                ) {
                    dlHeaderAndInfoItems()
                    dlSettingsAndActionsItems()
                }
                Box(
                    modifier = Modifier
                        .fillMaxHeight()
                        .padding(vertical = 12.dp)
                        .width(0.75.dp)
                        .background(colors.divider),
                )
                LazyColumn(
                    state = rightListState,
                    modifier = Modifier
                        .weight(0.52f)
                        .fillMaxHeight()
                        .couiPageScroll(scope),
                    contentPadding = panePadding,
                    flingBehavior = io.github.suqi8.coui.kmp.utils.rememberCOUIFlingBehavior(),
                ) {
                    dlTracksPickerItems()
                    dlHandoffItems()
                }
            }
        }
    } else {
        Box(Modifier.fillMaxSize()) {
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .let { base ->
                        val maxW = com.auramusic.wiki.classic.coui.couiContentMaxWidth()
                        if (maxW != androidx.compose.ui.unit.Dp.Unspecified) base.widthIn(max = maxW) else base
                    }
                    .couiPageScroll(scope),
                contentPadding = panePadding,
                flingBehavior = io.github.suqi8.coui.kmp.utils.rememberCOUIFlingBehavior(),
            ) {
                dlHeaderAndInfoItems()
                dlTracksPickerItems()
                dlSettingsAndActionsItems()
                dlHandoffItems()
            }
        }
    }

    val fallbackBlur = com.auramusic.wiki.classic.coui.panelBlur(
        io.github.suqi8.coui.kmp.blur.MaterialBlurDefaults::dialog,
    )
    io.github.suqi8.coui.kmp.overlay.OverlayDialog(
        show = fallbackCallback != null,
        title = stringResource(R.string.sc_fallback_title),
        summary = stringResource(R.string.sc_fallback_message, fallbackDetail),
        backgroundModifier = fallbackBlur?.backgroundModifier ?: Modifier,
        backgroundColor = fallbackBlur?.backgroundColor ?: io.github.suqi8.coui.kmp.layout.DialogDefaults.backgroundColor(),
        materialStroke = fallbackBlur != null,
        onDismissRequest = {
            val cb = fallbackCallback
            fallbackCallback = null
            cb?.accept(SoundCloudDownloader.Choice.STOP)
        },
        content = {
            io.github.suqi8.coui.kmp.layout.DialogButtonBar(
                negative = io.github.suqi8.coui.kmp.layout.DialogButtonBarAction(
                    text = stringResource(R.string.sc_fallback_retry),
                    onClick = {
                        val cb = fallbackCallback
                        fallbackCallback = null
                        cb?.accept(SoundCloudDownloader.Choice.RETRY)
                    },
                ),
                neutral = io.github.suqi8.coui.kmp.layout.DialogButtonBarAction(
                    text = stringResource(R.string.sc_fallback_stop),
                    onClick = {
                        val cb = fallbackCallback
                        fallbackCallback = null
                        cb?.accept(SoundCloudDownloader.Choice.STOP)
                    },
                ),
                positive = io.github.suqi8.coui.kmp.layout.DialogButtonBarAction(
                    text = stringResource(R.string.sc_fallback_use_direct),
                    recommended = true,
                    onClick = {
                        val cb = fallbackCallback
                        fallbackCallback = null
                        cb?.accept(SoundCloudDownloader.Choice.DIRECT)
                    },
                ),
            )
        },
    )

    CouiTrackDetailSheet(
        detail = detailTrack,
        playlist = ui.playlist,
        onCopied = showMessage,
        onDismiss = { detailTrack = null },
    )
}

/** 一次状态变更对应的只读快照，供懒加载项读取。 */
private class DownloadUi(state: SoundCloudDownloadState) {
    val busy: Boolean = state.busy
    val resolving: Boolean = state.resolving
    val resolvePhase: SoundCloudDownloadState.ResolvePhase = state.resolvePhase
    val taskPhase: SoundCloudDownloadState.TaskPhase = state.taskPhase
    val resolveError: String = state.resolveError
    val coverDownloading: Boolean = state.coverDownloading
    val audioDownloading: Boolean = state.audioDownloading
    val audioPercent: Int? = state.audioPercent
    val status: String = state.status
    val track: SoundCloudApiClient.Track? = state.track
    val playlist: SoundCloudSetClient.Set? = state.playlist
    val coverInfo: String = state.coverInfo
    val coverWidth: Int = state.coverWidth
    val coverHeight: Int = state.coverHeight
    val coverVariant: String = state.coverVariant
    val coverFileName: String = state.coverFileName
    val coverFailed: Boolean = state.coverFailed
    val previewWidth: Int = state.previewWidth
    val previewHeight: Int = state.previewHeight
    val previewFailed: Boolean = state.previewFailed
    val format: String = state.format
    val convertToWav: Boolean = state.convertToWav
    val failed: List<SoundCloudDownloadState.FailedItem> = state.failed
    val directFallbackItems: List<SoundCloudDownloadState.DirectFallbackItem> = state.directFallbackItems
    val trackListExpanded: Boolean = state.trackListExpanded
    val selectedTrackUrls: Set<String> = state.selectedTrackUrls
    val cachedTrackUrls: Set<String> = state.cachedTrackUrls
    val directTrackUrls: Set<String> = state.directTrackUrls
    val isMultiTrackSet: Boolean = state.isMultiTrackSet
    val handoffAudioCount: Int = state.handoffAudioCount
    val localAudioCount: Int = state.localAudioCount
    val localCoverCached: Boolean = state.localCoverCached
    val hasRetry: Boolean = state.hasRetry
    val canHandoff: Boolean = state.canHandoff
    val hasAudio: Boolean = state.hasAudio
    val hasCover: Boolean = state.hasCover
    val hasSource: Boolean = state.hasSource
    val handoffAlbumTitle: String = state.handoffAlbumTitle
    val handoffReleaseDate: String = state.handoffReleaseDate
    val isMultiTrackIntro: Boolean = state.isMultiTrackIntro
    val handoffDescription: String = state.handoffDescription
    val hasAlbumTitle: Boolean = state.hasAlbumTitle
    val hasReleaseDate: Boolean = state.hasReleaseDate
    val hasDescription: Boolean = state.hasDescription
    val wantAudio: Boolean = state.wantAudio
    val wantCover: Boolean = state.wantCover
    val wantSource: Boolean = state.wantSource
    val wantAlbumTitle: Boolean = state.wantAlbumTitle
    val wantReleaseDate: Boolean = state.wantReleaseDate
    val wantDescription: Boolean = state.wantDescription
}

@Composable
private fun DownloadSectionCard(
    title: String,
    accent: Color,
    iconRes: Int = 0,
    iconVector: androidx.compose.ui.graphics.vector.ImageVector? = null,
    desc: String? = null,
    content: @Composable () -> Unit,
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 6.dp),
    ) {
        Column(Modifier.padding(16.dp)) {
            PageSectionHeader(
                title = title,
                iconRes = iconRes,
                iconVector = iconVector,
                accent = accent,
                desc = desc,
            )
            Spacer(Modifier.height(14.dp))
            content()
        }
    }
}

// ---------------------------------------------------------------------------
// 声云 / 上传 / 百科 / 播放器 / 表单抽屉共用的彩色层级组件（本文件拥有，其余页面直接复用）
// ---------------------------------------------------------------------------

/**
 * 区块标题：彩色圆角图标徽标 + 标题（+ 说明）。用强调色把卡片主题区分开，
 * 避免整页只有黑白灰层级。
 */
@Composable
internal fun PageSectionHeader(
    title: String,
    accent: Color,
    modifier: Modifier = Modifier,
    iconRes: Int = 0,
    iconVector: androidx.compose.ui.graphics.vector.ImageVector? = null,
    desc: String? = null,
) {
    Column(modifier = modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(RoundedCornerShape(11.dp))
                    .background(accent.copy(alpha = if (COUITheme.colorScheme.isDark) 0.22f else 0.14f)),
                contentAlignment = Alignment.Center,
            ) {
                if (iconVector != null) {
                    Icon(
                        imageVector = iconVector,
                        contentDescription = null,
                        tint = accent,
                        modifier = Modifier.size(20.dp),
                    )
                } else if (iconRes != 0) {
                    Icon(
                        painter = painterResource(iconRes),
                        contentDescription = null,
                        tint = accent,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
            Spacer(Modifier.width(12.dp))
            Text(
                text = title,
                style = COUITheme.textStyles.headlineXS,
                color = COUITheme.colorScheme.labelPrimary,
                modifier = Modifier.weight(1f),
            )
        }
        if (desc != null) {
            Spacer(Modifier.height(8.dp))
            Text(
                text = desc,
                style = COUITheme.textStyles.bodyS,
                color = COUITheme.colorScheme.labelTertiary,
            )
        }
    }
}

/** 信息胶囊：强调色淡底 + 强调色文字（可带前置小图标）。 */
@Composable
internal fun PagePill(
    text: String,
    accent: Color,
    modifier: Modifier = Modifier,
    iconRes: Int? = null,
    iconVector: androidx.compose.ui.graphics.vector.ImageVector? = null,
) {
    Row(
        modifier = modifier
            .clip(CircleShape)
            .background(accent.copy(alpha = if (COUITheme.colorScheme.isDark) 0.22f else 0.14f))
            .padding(horizontal = 10.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (iconVector != null) {
            Icon(
                imageVector = iconVector,
                contentDescription = null,
                tint = accent,
                modifier = Modifier.size(14.dp),
            )
            Spacer(Modifier.width(4.dp))
        } else if (iconRes != null) {
            Icon(
                painter = painterResource(iconRes),
                contentDescription = null,
                tint = accent,
                modifier = Modifier.size(14.dp),
            )
            Spacer(Modifier.width(4.dp))
        }
        Text(
            text = text,
            style = COUITheme.textStyles.bodyXS,
            color = accent,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** 页面操作按钮的层级：主操作 / 强调色淡底 / 中性 / 危险。 */
internal enum class PageActionKind { Primary, Tonal, Neutral, Danger }

/**
 * 统一的页面操作按钮：COUI [Button] + 前置图标（支持多态复制对勾与 9 粒子忙闲无缝过渡）。
 * 一屏只放一个 [PageActionKind.Primary]，其余用 [PageActionKind.Tonal] / [PageActionKind.Neutral]。
 */
@Composable
internal fun PageActionButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    iconRes: Int? = null,
    iconVector: androidx.compose.ui.graphics.vector.ImageVector? = null,
    copied: Boolean = false,
    busy: Boolean = false,
    busyState: CouiDotsState = CouiDotsState.Parsing,
    kind: PageActionKind = PageActionKind.Neutral,
    accent: Color = Color.Unspecified,
    enabled: Boolean = true,
    small: Boolean = false,
    singleLine: Boolean = false,
    claimDrag: Boolean = true,
) {
    val scheme = COUITheme.colorScheme
    val tonalAlpha = if (scheme.isDark) 0.22f else 0.12f
    val buttonColors = when (kind) {
        PageActionKind.Primary -> ButtonDefaults.buttonColorsPrimary()
        PageActionKind.Tonal -> {
            val tint = accent.takeOrElse { scheme.primary }
            ButtonDefaults.buttonColors(color = tint.copy(alpha = tonalAlpha), contentColor = tint)
        }
        PageActionKind.Danger -> ButtonDefaults.buttonColors(
            color = scheme.error.copy(alpha = tonalAlpha),
            contentColor = scheme.error,
        )
        PageActionKind.Neutral -> ButtonDefaults.buttonColors()
    }
    val minHeight = if (small) ButtonDefaults.MinHeightSmall else ButtonDefaults.MinHeight
    val cornerRadius = if (small) ButtonDefaults.CornerRadiusSmall else ButtonDefaults.CornerRadius
    // 使用紧凑合理的水平内边距 + 最多两行折行，确保大字号或并排操作按钮不发生文本截断
    val insideMargin = remember(small) {
        if (small) PaddingValues(horizontal = 12.dp, vertical = 6.dp)
        else PaddingValues(horizontal = 14.dp, vertical = 10.dp)
    }
    // 当 cornerRadius 未指定时按 COUI 按钮规范走高度一半（全圆角胶囊）；使用硬件解析 RoundedCornerShape / CircleShape
    // 直接绘制，避免每颗按钮在滚动列表内新建 RuntimeShader 拖慢 UI 线程。
    val shape = remember(cornerRadius, minHeight) {
        if (cornerRadius.isSpecified) RoundedCornerShape(cornerRadius) else CircleShape
    }
    val bgColor = if (enabled) buttonColors.color else buttonColors.disabledColor
    val contentColor = if (enabled) buttonColors.contentColor else buttonColors.disabledContentColor
    // 使用单层 COUI 2.1.0 官方物理引擎（claimDrag = true），让位于 LazyColumn / 抽屉内的操作按钮
    // 也拥有与 OverlayDialog 按钮一致的 360° 全方向果冻形变与位移（不再被外层纵向滚动抢断）。
    Row(
        modifier = modifier
            .couiOfficialTouchMotion(
                enabled = enabled,
                pressScaleEnabled = true,
                claimDrag = claimDrag,
            )
            .defaultMinSize(
                minWidth = if (small) ButtonDefaults.MinWidthSmall else ButtonDefaults.MinWidth,
                minHeight = minHeight,
            )
            .clip(shape)
            .background(bgColor)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(insideMargin),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CompositionLocalProvider(LocalContentColor provides contentColor) {
            PageActionContent(
                text = text,
                iconRes = iconRes,
                iconVector = iconVector,
                copied = copied,
                busy = busy,
                busyState = busyState,
                small = small,
                singleLine = singleLine,
            )
        }
    }
}

@Composable
private fun RowScope.PageActionContent(
    text: String,
    iconRes: Int?,
    iconVector: androidx.compose.ui.graphics.vector.ImageVector?,
    copied: Boolean,
    busy: Boolean,
    busyState: CouiDotsState,
    small: Boolean,
    singleLine: Boolean = false,
) {
    val contentColor = LocalContentColor.current
    val scheme = COUITheme.colorScheme
    val iconSize = if (small) 16.dp else 18.dp
    if (iconVector != null) {
        if (copied) {
            CouiMorphCopyIcon(
                copied = true,
                tint = contentColor,
                copiedTint = if (contentColor == scheme.onPrimary) contentColor else scheme.green,
                baseIcon = iconVector,
                size = iconSize,
            )
        } else {
            CouiActionLeadingSlot(
                busy = busy,
                busyState = busyState,
                idleIcon = iconVector,
                tint = contentColor,
                size = iconSize,
            )
        }
        Spacer(Modifier.width(6.dp))
    } else if (iconRes != null) {
        Icon(
            painter = painterResource(iconRes),
            contentDescription = null,
            tint = contentColor,
            modifier = Modifier.size(iconSize),
        )
        Spacer(Modifier.width(6.dp))
    }
    Text(
        text = text,
        style = if (small) ButtonDefaults.textStyleSmall() else COUITheme.textStyles.buttonM,
        color = contentColor,
        textAlign = TextAlign.Center,
        maxLines = if (singleLine) 1 else 2,
        softWrap = !singleLine,
        overflow = TextOverflow.Ellipsis,
    )
}

private fun playlistMeta(context: android.content.Context, set: SoundCloudSetClient.Set): String {
    val count = context.getString(R.string.sc_set_count, set.totalCount)
    var meta = if (set.artist.isEmpty()) count else set.artist + " · " + count
    if (set.unavailableCount > 0) {
        meta += " · " + context.getString(R.string.sc_set_unavailable, set.unavailableCount)
    }
    if (set.previewCount > 0) {
        meta += " · " + context.getString(R.string.sc_set_preview_only, set.previewCount)
    }
    return meta
}

private fun formatDuration(ms: Long): String {
    val totalSeconds = ms / 1000
    return String.format(Locale.CHINA, "%d:%02d", totalSeconds / 60, totalSeconds % 60)
}

/**
 * 声云封面预览：使用与原版相同的直连抓取（CoverLoader 只放行百科封面域名，
 * 这里不能借它，也不应扩大它的白名单影响原版行为）。
 *
 * r39 修复：
 * 1. 优先解码本地已落盘的 `localFile`（下载完成后必现封面，不依赖网络预览）；
 * 2. 不再把解析地址盲目改成 `-original.`（部分曲目无原图会 404/超时），改为按
 *    `-t500x500` → 原始地址 → `-large` → `-t300x300` → `-original` 及多 CDN 节点顺序降级重试；
 * 3. 先 `inJustDecodeBounds` 读取真实分辨率再按目标尺寸采样解码，杜绝大图 OOM/卡顿；
 * 4. 失败时轻点占位图可手动立即重试。
 */
@Composable
private fun SoundCloudCover(
    url: String,
    localFile: java.io.File? = null,
    size: Dp,
    corner: Dp,
    contentDescription: String? = null,
    onDecoded: (width: Int, height: Int, failed: Boolean) -> Unit = { _, _, _ -> },
) {
    var retryTick by remember(url) { mutableIntStateOf(0) }
    val localKey = remember(localFile?.absolutePath, localFile?.lastModified()) {
        if (localFile != null && localFile.isFile) {
            "file:${localFile.absolutePath}:${localFile.lastModified()}"
        } else {
            ""
        }
    }
    val cacheKey = if (localKey.isNotEmpty()) localKey else url
    val entry by produceState<SoundCloudPreviewEntry?>(
        initialValue = if (cacheKey.isNotEmpty()) coverCache.get(cacheKey) else null,
        url,
        localKey,
        retryTick,
    ) {
        if (localFile != null && localFile.isFile) {
            val cachedLocal = coverCache.get(localKey)
            if (cachedLocal != null && !cachedLocal.bitmap.isRecycled) {
                value = cachedLocal
                onDecoded(cachedLocal.origWidth, cachedLocal.origHeight, false)
                return@produceState
            }
            val decoded = withContext(Dispatchers.IO) {
                decodeLocalCoverSampled(localFile, 512)
            }
            if (decoded != null && !decoded.bitmap.isRecycled) {
                coverCache.put(localKey, decoded)
                value = decoded
                onDecoded(decoded.origWidth, decoded.origHeight, false)
                return@produceState
            }
        }
        if (url.isEmpty()) {
            value = null
            return@produceState
        }
        val cached = coverCache.get(url)
        if (cached != null && !cached.bitmap.isRecycled) {
            value = cached
            onDecoded(cached.origWidth, cached.origHeight, false)
        } else {
            val loaded = withContext(Dispatchers.IO) {
                fetchSoundCloudCoverWithFallback(url)?.also { coverCache.put(url, it) }
            }
            value = loaded
            if (loaded != null && !loaded.bitmap.isRecycled) {
                onDecoded(loaded.origWidth, loaded.origHeight, false)
            } else {
                onDecoded(0, 0, true)
            }
        }
    }
    val colors = COUITheme.colorScheme
    val loadedBitmap = entry?.bitmap?.takeIf { !it.isRecycled }
    Box(
        modifier = Modifier
            .size(size)
            .clip(RoundedCornerShape(corner))
            .background(colors.container4)
            .then(
                if (loadedBitmap == null && url.isNotEmpty()) {
                    Modifier.clickable { retryTick++ }
                } else {
                    Modifier
                },
            ),
        contentAlignment = Alignment.Center,
    ) {
        if (loadedBitmap != null) {
            val image = remember(loadedBitmap) { loadedBitmap.asImageBitmap() }
            Image(
                bitmap = image,
                contentDescription = contentDescription,
                contentScale = ContentScale.Crop,
                modifier = Modifier.size(size),
            )
        } else {
            Icon(
                imageVector = CouiSemanticIcons.Album,
                contentDescription = if (url.isNotEmpty()) {
                    stringResource(R.string.a11y_retry_load_cover)
                } else {
                    null
                },
                tint = colors.labelTertiary,
                modifier = Modifier.size((size * 0.32f).coerceIn(24.dp, 40.dp)),
            )
        }
    }
}

private class SoundCloudPreviewEntry(
    val bitmap: Bitmap,
    val origWidth: Int,
    val origHeight: Int,
)

private val SC_PREVIEW_SUFFIX = Regex(
    "-(original|t\\d+x\\d+|crop|large|small|tiny|mini|badge)(,[^.\\n]*)?\\.(jpg|jpeg|png|webp)$",
    RegexOption.IGNORE_CASE,
)
private val SC_PREVIEW_HOST = Regex("^https?://i\\d\\.sndcdn\\.com/", RegexOption.IGNORE_CASE)

/** 构造声云封面预览候选链（优先稳定快速的 t500x500，再依次降级原始地址、large、t300x300、original 与备用 CDN 节点）。 */
internal fun buildSoundCloudPreviewCandidates(rawUrl: String): List<String> {
    val trimmed = rawUrl.trim()
    if (trimmed.isEmpty()) return emptyList()
    val normalized = if (trimmed.startsWith("http://", ignoreCase = true)) {
        "https://" + trimmed.substring(7)
    } else {
        trimmed
    }
    val out = LinkedHashSet<String>()
    val cleanNoQuery = normalized.substringBefore('?')
    val suffixMatch = SC_PREVIEW_SUFFIX.find(cleanNoQuery)
    if (SC_PREVIEW_HOST.containsMatchIn(cleanNoQuery) && suffixMatch != null) {
        val base = cleanNoQuery.substring(0, suffixMatch.range.first)
        val ext = suffixMatch.groupValues[3].ifEmpty { "jpg" }
        val altBase = if (base.contains("://i1.sndcdn.com/")) {
            base.replace("://i1.sndcdn.com/", "://i2.sndcdn.com/")
        } else {
            SC_PREVIEW_HOST.replace(base, "https://i1.sndcdn.com/")
        }
        out.add("$base-t500x500.$ext")
        out.add(normalized)
        out.add("$altBase-t500x500.$ext")
        out.add("$base-large.$ext")
        out.add("$base-t300x300.$ext")
        out.add("$base-original.$ext")
    } else {
        out.add(normalized)
    }
    return out.toList()
}

private fun decodeLocalCoverSampled(file: java.io.File, maxEdgePx: Int): SoundCloudPreviewEntry? {
    return try {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        val opts = BitmapFactory.Options().apply {
            inSampleSize = computeSampleSize(bounds.outWidth, bounds.outHeight, maxEdgePx)
        }
        val bmp = BitmapFactory.decodeFile(file.absolutePath, opts) ?: return null
        SoundCloudPreviewEntry(bmp, bounds.outWidth, bounds.outHeight)
    } catch (_: Exception) {
        null
    }
}

private fun fetchSoundCloudCoverWithFallback(rawUrl: String): SoundCloudPreviewEntry? {
    val candidates = buildSoundCloudPreviewCandidates(rawUrl)
    for (candidate in candidates) {
        val decoded = fetchSingleSoundCloudCover(candidate, maxEdgePx = 512)
        if (decoded != null) return decoded
    }
    return null
}

private fun fetchSingleSoundCloudCover(url: String, maxEdgePx: Int): SoundCloudPreviewEntry? {
    return try {
        val conn = java.net.URL(url).openConnection() as java.net.HttpURLConnection
        conn.connectTimeout = 8000
        conn.readTimeout = 12000
        conn.instanceFollowRedirects = true
        conn.setRequestProperty(
            "User-Agent",
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Safari/537.36",
        )
        conn.setRequestProperty("Accept", "image/webp,image/apng,image/*,*/*;q=0.8")
        try {
            val code = conn.responseCode
            if (code !in 200..299) return null
            val data = conn.inputStream.use { input ->
                val out = java.io.ByteArrayOutputStream()
                val buf = ByteArray(16 * 1024)
                var total = 0
                while (true) {
                    val read = input.read(buf)
                    if (read <= 0) break
                    total += read
                    if (total > 16 * 1024 * 1024) return null
                    out.write(buf, 0, read)
                }
                out.toByteArray()
            }
            if (data.isEmpty()) return null
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(data, 0, data.size, bounds)
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
            val opts = BitmapFactory.Options().apply {
                inSampleSize = computeSampleSize(bounds.outWidth, bounds.outHeight, maxEdgePx)
            }
            val bmp = BitmapFactory.decodeByteArray(data, 0, data.size, opts) ?: return null
            SoundCloudPreviewEntry(bmp, bounds.outWidth, bounds.outHeight)
        } finally {
            conn.disconnect()
        }
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: Exception) {
        null
    }
}

private fun computeSampleSize(width: Int, height: Int, maxEdgePx: Int): Int {
    var sample = 1
    var w = width
    var h = height
    while (w / 2 >= maxEdgePx && h / 2 >= maxEdgePx) {
        sample *= 2
        w /= 2
        h /= 2
    }
    return sample.coerceAtLeast(1)
}

private val coverCache = android.util.LruCache<String, SoundCloudPreviewEntry>(16)
