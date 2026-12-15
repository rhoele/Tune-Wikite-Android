package com.auramusic.wiki.classic

import android.app.Activity
import androidx.activity.ComponentDialog
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.navigationevent.compose.LocalNavigationEventDispatcherOwner
import androidx.navigationevent.setViewTreeNavigationEventDispatcherOwner
import com.auramusic.wiki.classic.coui.CouiCornerDotsIndicator
import com.auramusic.wiki.classic.coui.CouiSmoothLinearProgress
import com.auramusic.wiki.classic.coui.CouiAppTheme
import com.auramusic.wiki.classic.coui.CouiCoverThumb
import com.auramusic.wiki.classic.coui.configureTransparentEdgeToEdgeWindow
import com.auramusic.wiki.classic.coui.couiSheetFadingEdges
import com.auramusic.wiki.classic.coui.installDialogCouiNavigationEvents
import com.auramusic.wiki.classic.coui.panelBlur
import io.github.suqi8.coui.kmp.basic.Checkbox
import io.github.suqi8.coui.kmp.basic.HorizontalDivider
import io.github.suqi8.coui.kmp.basic.Icon
import io.github.suqi8.coui.kmp.basic.Scaffold
import io.github.suqi8.coui.kmp.basic.Text
import io.github.suqi8.coui.kmp.blur.MaterialBlurDefaults
import io.github.suqi8.coui.kmp.layout.BottomSheetDefaults
import io.github.suqi8.coui.kmp.layout.DialogButtonBar
import io.github.suqi8.coui.kmp.layout.DialogButtonBarAction
import io.github.suqi8.coui.kmp.layout.DialogDefaults
import io.github.suqi8.coui.kmp.overlay.OverlayBottomSheet
import io.github.suqi8.coui.kmp.overlay.OverlayDialog
import io.github.suqi8.coui.kmp.theme.COUITheme
import io.github.suqi8.coui.kmp.utils.CouiHapticEffect
import io.github.suqi8.coui.kmp.utils.rememberCouiHaptic
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 共享业务抽屉的 COUI 17 原生前端宿主（`PlaylistSheet` 与 `UpdateSheet`）。
 *
 * 原版 `PlaylistSheet.java` / `UpdateSheet.java` 完整保留用于原版 UI；
 * 当 `AppearanceManager.isCoui(activity)` 为真时，路由到此对象以透明全屏 `ComponentDialog` +
 * COUI `OverlayBottomSheet` 展示，100% 复用 `MusicApiClient`、`CoverLoader` 与 `UpdateChecker` 业务层。
 */
internal object CouiBusinessSheets {

    @JvmStatic
    fun showPlaylistSingle(
        activity: Activity,
        title: CharSequence,
        onPick: PlaylistSheet.OnPick,
    ) {
        presentHostDialog(activity) { visible, requestClose, onDismissFinished ->
            CouiPlaylistSheetBody(
                title = title.toString(),
                multi = false,
                preselected = emptyList(),
                allowEmpty = false,
                visible = visible,
                onDismissRequest = requestClose,
                onDismissFinished = onDismissFinished,
                onPickSingle = { playlist ->
                    requestClose { onPick.onPick(playlist) }
                },
                onPickMulti = {},
            )
        }
    }

    @JvmStatic
    fun showPlaylistMulti(
        activity: Activity,
        title: CharSequence,
        preselected: List<Long>?,
        allowEmpty: Boolean,
        onPick: PlaylistSheet.OnPickMulti,
    ) {
        presentHostDialog(activity) { visible, requestClose, onDismissFinished ->
            CouiPlaylistSheetBody(
                title = title.toString(),
                multi = true,
                preselected = preselected.orEmpty(),
                allowEmpty = allowEmpty,
                visible = visible,
                onDismissRequest = requestClose,
                onDismissFinished = onDismissFinished,
                onPickSingle = {},
                onPickMulti = { picked ->
                    requestClose { onPick.onPick(picked) }
                },
            )
        }
    }

    @JvmStatic
    fun showUpdate(activity: Activity, release: UpdateChecker.Release) {
        presentHostDialog(activity) { visible, requestClose, onDismissFinished ->
            CouiUpdateSheetBody(
                activity = activity,
                release = release,
                visible = visible,
                onDismissRequest = requestClose,
                onDismissFinished = onDismissFinished,
            )
        }
    }

    /**
     * 透明无遮罩全屏 `ComponentDialog` 宿主：把 Scrim、进退场弹簧动画、手势拖拽和预测性返回
     * 100% 交给 COUI `OverlayBottomSheet`，优先在 `onDismissFinished` 回调完成时关闭窗口，
     * 避免固定短延迟截断预测性返回退场动画。
     */
    private fun presentHostDialog(
        activity: Activity,
        content: @Composable (
            visible: Boolean,
            requestClose: (afterClosed: (() -> Unit)?) -> Unit,
            onDismissFinished: () -> Unit,
        ) -> Unit,
    ) {
        if (activity.isFinishing || activity.isDestroyed) return
        val dialog = ComponentDialog(activity, android.R.style.Theme_Translucent_NoTitleBar)
        val navOwner = installDialogCouiNavigationEvents(dialog)
        dialog.window?.let { win ->
            configureTransparentEdgeToEdgeWindow(win)
            win.decorView.setViewTreeNavigationEventDispatcherOwner(navOwner)
        }

        val composeView = ComposeView(activity).apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            setContent {
                val scope = rememberCoroutineScope()
                var visible by remember { mutableStateOf(false) }
                var closing by remember { mutableStateOf(false) }
                var pendingAfterClosed by remember { mutableStateOf<(() -> Unit)?>(null) }

                LaunchedEffect(Unit) { visible = true }

                val finalizeDismiss: () -> Unit = {
                    val cb = pendingAfterClosed
                    pendingAfterClosed = null
                    if (dialog.isShowing) {
                        dialog.dismiss()
                    }
                    cb?.invoke()
                }

                val requestClose: ((() -> Unit)?) -> Unit = { afterClosed ->
                    if (!closing) {
                        closing = true
                        pendingAfterClosed = afterClosed
                        visible = false
                        // 兜底超时：正常由 OverlayBottomSheet.onDismissFinished 精确收尾，
                        // 防止极端中断场景窗口常驻不关闭
                        scope.launch {
                            delay(560L)
                            if (dialog.isShowing) {
                                finalizeDismiss()
                            }
                        }
                    }
                }

                CompositionLocalProvider(LocalNavigationEventDispatcherOwner provides navOwner) {
                    CouiAppTheme {
                        val dark = COUITheme.colorScheme.isDark
                        SideEffect {
                            dialog.window?.let { win ->
                                val controller = WindowCompat.getInsetsController(win, win.decorView)
                                controller.isAppearanceLightStatusBars = !dark
                                controller.isAppearanceLightNavigationBars = !dark
                            }
                        }
                        val dialogSnackbarHostState = remember {
                            io.github.suqi8.coui.kmp.basic.SnackbarHostState()
                        }
                        var dialogActiveSnackbars by remember { mutableIntStateOf(0) }
                        DisposableEffect(dialogSnackbarHostState) {
                            val bridge = object : Feedback.Host {
                                override fun show(text: String) {
                                    scope.launch {
                                        dialogActiveSnackbars++
                                        try {
                                            val latest = dialogSnackbarHostState.newestSnackbarData()
                                            if (latest != null && latest.visuals.message != text) {
                                                latest.dismiss()
                                            }
                                            dialogSnackbarHostState.showSnackbar(text)
                                        } finally {
                                            dialogActiveSnackbars = (dialogActiveSnackbars - 1).coerceAtLeast(0)
                                        }
                                    }
                                }

                                override fun dismiss() {
                                    scope.launch { dialogSnackbarHostState.newestSnackbarData()?.dismiss() }
                                }
                            }
                            Feedback.attachHost(bridge)
                            onDispose { Feedback.detachHost(bridge) }
                        }
                        // 使用默认 Scaffold popupHost 承载 OverlayBottomSheet / OverlayDialog，
                        // 并挂接同窗顶层防遮挡 Snackbar，确保独立 Dialog 打开期间提示不被遮挡
                        Scaffold(containerColor = Color.Transparent) {
                            Box(Modifier.fillMaxSize()) {
                                content(visible, requestClose, finalizeDismiss)
                            }
                        }
                        com.auramusic.wiki.classic.coui.TopPrioritySnackbarOverlay(
                            snackbarHostState = dialogSnackbarHostState,
                            externalActiveCount = dialogActiveSnackbars,
                        )
                    }
                }
            }
        }
        dialog.setOnDismissListener {
            navOwner.navigationEventDispatcher.dispose()
        }
        dialog.setContentView(composeView)
        dialog.show()
        dialog.window?.let { win ->
            configureTransparentEdgeToEdgeWindow(win)
        }
    }
}

// ======================================================================
// 1. COUI 歌单选择抽屉（单选 + 多选共用）
// ======================================================================

@Composable
private fun CouiPlaylistSheetBody(
    title: String,
    multi: Boolean,
    preselected: List<Long>,
    allowEmpty: Boolean,
    visible: Boolean,
    onDismissRequest: ((() -> Unit)?) -> Unit,
    onDismissFinished: () -> Unit,
    onPickSingle: (MusicApiClient.Playlist) -> Unit,
    onPickMulti: (List<MusicApiClient.Playlist>) -> Unit,
) {
    val context = LocalContext.current
    val appContext = context.applicationContext
    val colors = COUITheme.colorScheme
    val rawHaptic = rememberCouiHaptic()
    val haptic: (CouiHapticEffect) -> Unit = remember(context, rawHaptic) {
        { effect -> if (AppearanceManager.hapticsEnabled(context)) rawHaptic(effect) }
    }

    var retryTick by remember { mutableIntStateOf(0) }
    var sortByRecent by remember { mutableStateOf(WikiPrefs.playlistSortByRecent(appContext)) }
    val localRecentUsage = remember(retryTick) { WikiPrefs.playlistRecentUsageMap(appContext) }
    var loading by remember { mutableStateOf(true) }
    var errorMsg by remember { mutableStateOf<String?>(null) }
    var rawPlaylists by remember { mutableStateOf<List<MusicApiClient.Playlist>>(emptyList()) }
    val playlists = remember(rawPlaylists, sortByRecent, localRecentUsage) {
        MusicApiClient.sortPlaylists(rawPlaylists, sortByRecent, localRecentUsage)
    }
    val selectedIds = remember {
        mutableStateListOf<Long>().apply { addAll(preselected) }
    }

    val cancelToken = remember(retryTick) { Http.CancelToken() }
    DisposableEffect(cancelToken) {
        onDispose { cancelToken.cancel() }
    }

    LaunchedEffect(retryTick) {
        loading = true
        errorMsg = null
        val result = withContext(Dispatchers.IO) {
            try {
                MusicApiClient.fetchPlaylists(
                    appContext,
                    SessionManager.userId(appContext),
                    cancelToken,
                ) to null
            } catch (e: WikiException) {
                val msg = if (e.kind == WikiException.Kind.NO_CREDENTIAL) {
                    appContext.getString(R.string.playlist_need_login)
                } else {
                    val detail = e.message?.trim().orEmpty()
                    appContext.getString(
                        R.string.playlist_error_detail,
                        detail.ifEmpty { appContext.getString(R.string.playlist_error) },
                    )
                }
                emptyList<MusicApiClient.Playlist>() to msg
            } catch (e: Exception) {
                emptyList<MusicApiClient.Playlist>() to appContext.getString(
                    R.string.playlist_error_detail,
                    e.message ?: appContext.getString(R.string.playlist_error),
                )
            }
        }
        loading = false
        rawPlaylists = result.first
        errorMsg = result.second
        if (multi && rawPlaylists.isNotEmpty()) {
            val validIds = rawPlaylists.mapTo(HashSet()) { it.id }
            selectedIds.removeAll { it !in validIds }
        }
    }

    val blur = panelBlur(MaterialBlurDefaults::bottomSheet)
    OverlayBottomSheet(
        show = visible,
        title = title,
        showDragHandle = true,
        enablePullUp = false,
        backgroundModifier = blur?.backgroundModifier ?: Modifier,
        backgroundColor = blur?.backgroundColor ?: BottomSheetDefaults.backgroundColor(),
        materialStroke = blur != null,
        onDismissRequest = { onDismissRequest(null) },
        onDismissFinished = onDismissFinished,
    ) {
        // r55：统一外层 navigationBarsPadding + 常驻排序栏占位 + 固定中部高度 + 常驻底栏，
        // 保证加载态 / 错误态 / 空态与列表就绪态在任意字号下严格 0px 等高，彻底消除加载完上跳。
        val listHeight = if (multi) 400.dp else 440.dp
        val contentReady = !loading && errorMsg == null && playlists.isNotEmpty()
        val allChecked = playlists.isNotEmpty() && selectedIds.size == playlists.size
        val playlistListState = androidx.compose.foundation.lazy.rememberLazyListState()
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding(),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .graphicsLayer { alpha = if (contentReady) 1f else 0f }
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                val sortChoices = listOf(
                    true to R.string.playlist_sort_recent,
                    false to R.string.playlist_sort_default,
                )
                sortChoices.forEach { (isRecent, labelRes) ->
                    val active = sortByRecent == isRecent
                    Text(
                        text = stringResource(labelRes),
                        style = COUITheme.textStyles.bodyXS.copy(
                            fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                        ),
                        color = if (active) colors.primary else colors.labelSecondary,
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .background(
                                if (active) colors.primary.copy(alpha = if (colors.isDark) 0.24f else 0.14f)
                                else colors.container4,
                            )
                            .then(
                                if (contentReady) {
                                    Modifier.clickable {
                                        if (sortByRecent != isRecent) {
                                            haptic(CouiHapticEffect.Switch)
                                            sortByRecent = isRecent
                                            WikiPrefs.setPlaylistSortByRecent(appContext, isRecent)
                                        }
                                    }
                                } else {
                                    Modifier
                                },
                            )
                            .padding(horizontal = 10.dp, vertical = 5.dp),
                    )
                }
                Spacer(Modifier.weight(1f))
                if (multi) {
                    Text(
                        text = stringResource(
                            if (allChecked) R.string.download_audio_unselect_all
                            else R.string.playlist_select_all,
                        ),
                        style = COUITheme.textStyles.bodyS.copy(fontWeight = FontWeight.Medium),
                        color = colors.primary,
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .then(
                                if (contentReady) {
                                    Modifier.clickable {
                                        haptic(CouiHapticEffect.Switch)
                                        if (allChecked) {
                                            selectedIds.clear()
                                        } else {
                                            selectedIds.clear()
                                            selectedIds.addAll(playlists.map { it.id })
                                        }
                                    }
                                } else {
                                    Modifier
                                },
                            )
                            .padding(horizontal = 8.dp, vertical = 4.dp),
                    )
                }
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(listHeight),
            ) {
                when {
                    loading -> {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(vertical = 32.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center,
                        ) {
                            CouiCornerDotsIndicator(active = true, size = 26.dp)
                            Spacer(Modifier.height(12.dp))
                            Text(
                                text = stringResource(R.string.playlist_loading),
                                style = COUITheme.textStyles.bodyS,
                                color = colors.labelSecondary,
                            )
                        }
                    }
                    errorMsg != null -> {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(horizontal = 20.dp, vertical = 24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center,
                        ) {
                            Text(
                                text = errorMsg.orEmpty(),
                                style = COUITheme.textStyles.bodyS,
                                color = colors.labelSecondary,
                                textAlign = TextAlign.Center,
                            )
                            Spacer(Modifier.height(12.dp))
                            PageActionButton(
                                text = stringResource(R.string.action_retry),
                                kind = PageActionKind.Tonal,
                                accent = colors.primary,
                                small = true,
                                onClick = { retryTick++ },
                            )
                        }
                    }
                    playlists.isEmpty() -> {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(horizontal = 20.dp, vertical = 36.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = stringResource(R.string.playlist_empty),
                                style = COUITheme.textStyles.bodyS,
                                color = colors.labelSecondary,
                                textAlign = TextAlign.Center,
                            )
                        }
                    }
                    else -> {
                        LazyColumn(
                            state = playlistListState,
                            modifier = Modifier
                                .fillMaxSize()
                                .couiSheetFadingEdges(playlistListState),
                            contentPadding = androidx.compose.foundation.layout.PaddingValues(
                                start = 20.dp,
                                end = 20.dp,
                                top = 4.dp,
                                bottom = 12.dp,
                            ),
                        ) {
                            items(playlists, key = { it.id }) { playlist ->
                                val checked = playlist.id in selectedIds
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(14.dp))
                                        .clickable {
                                            haptic(CouiHapticEffect.Switch)
                                            if (multi) {
                                                if (checked) selectedIds.remove(playlist.id)
                                                else selectedIds.add(playlist.id)
                                            } else {
                                                onPickSingle(playlist)
                                            }
                                        }
                                        .padding(horizontal = 6.dp, vertical = 9.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    CouiCoverThumb(
                                        url = playlist.coverUrl,
                                        size = 40.dp,
                                        corner = 10.dp,
                                        placeholderRes = R.drawable.ic_library_music,
                                    )
                                    Spacer(Modifier.width(12.dp))
                                    Column(Modifier.weight(1f)) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        ) {
                                            Text(
                                                text = playlist.name.orEmpty()
                                                    .ifEmpty { stringResource(R.string.playlist_unknown_name) },
                                                style = COUITheme.textStyles.bodyM.copy(fontWeight = FontWeight.Medium),
                                                color = colors.labelPrimary,
                                                maxLines = 2,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.weight(1f, fill = false),
                                            )
                                            if (playlist.shared) {
                                                PagePill(
                                                    text = stringResource(R.string.playlist_shared_badge),
                                                    accent = colors.azure,
                                                )
                                            }
                                        }
                                        Spacer(Modifier.height(2.dp))
                                        val currentUid = remember { SessionManager.userId(appContext) }
                                        val effectiveTs = maxOf(
                                            playlist.recentActivityTime(),
                                            localRecentUsage[playlist.id] ?: 0L,
                                        )
                                        val subParts = mutableListOf(
                                            stringResource(R.string.playlist_track_count, playlist.trackCount),
                                        )
                                        if (playlist.isCollaboratorShared(currentUid) && playlist.creatorName.isNotEmpty()) {
                                            subParts.add(stringResource(R.string.playlist_shared_by, playlist.creatorName))
                                        }
                                        if (sortByRecent && effectiveTs > 0L) {
                                            val timeLabel = remember(effectiveTs) {
                                                java.text.SimpleDateFormat("MM-dd HH:mm", java.util.Locale.getDefault())
                                                    .format(java.util.Date(effectiveTs))
                                            }
                                            subParts.add(stringResource(R.string.playlist_recent_updated, timeLabel))
                                        }
                                        val subText = subParts.joinToString(" · ")
                                        Text(
                                            text = subText,
                                            style = COUITheme.textStyles.bodyXS,
                                            color = colors.labelTertiary,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                    if (multi) {
                                        Spacer(Modifier.width(8.dp))
                                        Checkbox(
                                            state = ToggleableState(checked),
                                            onClick = {
                                                haptic(CouiHapticEffect.Switch)
                                                if (checked) selectedIds.remove(playlist.id)
                                                else selectedIds.add(playlist.id)
                                            },
                                        )
                                    } else {
                                        Icon(
                                            painter = painterResource(R.drawable.ic_chevron_right),
                                            contentDescription = null,
                                            tint = colors.labelTertiary,
                                            modifier = Modifier.size(18.dp),
                                        )
                                    }
                                }
                                HorizontalDivider(color = colors.divider.copy(alpha = 0.45f))
                            }
                        }
                    }
                }
            }
            if (multi) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    PageActionButton(
                        text = stringResource(R.string.action_cancel),
                        kind = PageActionKind.Neutral,
                        modifier = Modifier.weight(1f),
                        onClick = { onDismissRequest(null) },
                    )
                    PageActionButton(
                        text = stringResource(
                            if (allowEmpty) R.string.playlist_save_selected
                            else R.string.playlist_add_selected,
                            selectedIds.size,
                        ),
                        kind = PageActionKind.Primary,
                        enabled = contentReady && (allowEmpty || selectedIds.isNotEmpty()),
                        modifier = Modifier.weight(1.4f),
                        onClick = {
                            val picked = playlists.filter { it.id in selectedIds }
                            onPickMulti(picked)
                        },
                    )
                }
            } else {
                Spacer(Modifier.height(10.dp))
            }
        }
    }
}

// ======================================================================
// 2. COUI 应用内更新抽屉（100% 复用 UpdateChecker）
// ======================================================================

@Composable
private fun CouiUpdateSheetBody(
    activity: Activity,
    release: UpdateChecker.Release,
    visible: Boolean,
    onDismissRequest: ((() -> Unit)?) -> Unit,
    onDismissFinished: () -> Unit,
) {
    val context = LocalContext.current
    val colors = COUITheme.colorScheme
    val scope = rememberCoroutineScope()

    val currentVersion = remember { UpdateChecker.currentVersion(context) }
    val metaText = remember(release, currentVersion) {
        if (release.apkSize > 0L) {
            context.getString(
                R.string.update_sheet_meta,
                currentVersion,
                DownloadStore.formatSize(release.apkSize),
            )
        } else {
            context.getString(R.string.update_sheet_meta_plain, currentVersion)
        }
    }
    val bodyText = remember(release) {
        val base = if (release.notes.isNullOrEmpty()) {
            context.getString(R.string.update_notes_empty)
        } else {
            UpdateChecker.plainNotes(release.notes)
        }
        if (release.apkUrl == null) {
            base + "\n\n" + context.getString(R.string.update_no_apk)
        } else {
            base
        }
    }

    var downloading by remember { mutableStateOf(false) }
    var progressPct by remember { mutableIntStateOf(0) }
    var failedOnce by remember { mutableStateOf(false) }
    var showInstallPermDialog by remember { mutableStateOf(false) }
    var activeToken by remember { mutableStateOf<Http.CancelToken?>(null) }

    DisposableEffect(Unit) {
        onDispose { activeToken?.cancel() }
    }

    val startDownload: () -> Unit = {
        if (release.apkUrl != null) {
            if (!UpdateChecker.canInstall(activity)) {
                showInstallPermDialog = true
            } else {
                val token = Http.CancelToken()
                activeToken = token
                downloading = true
                failedOnce = false
                progressPct = 0
                scope.launch {
                    val result = withContext(Dispatchers.IO) {
                        try {
                            val file = UpdateChecker.download(activity, release, { pct ->
                                progressPct = pct.coerceIn(0, 100)
                            }, token)
                            Triple(file, false, false)
                        } catch (e: WikiException) {
                            Triple(null as File?, e.kind == WikiException.Kind.CANCELLED, true)
                        } catch (_: Exception) {
                            Triple(null as File?, false, true)
                        }
                    }
                    if (activeToken !== token) return@launch
                    val apk: File? = result.first
                    val cancelled: Boolean = result.second
                    val failed: Boolean = result.third
                    if (failed) {
                        downloading = false
                        if (cancelled) {
                            Feedback.show(activity, R.string.update_cancelled)
                        } else {
                            failedOnce = true
                            Feedback.showLong(activity, activity.getString(R.string.update_download_failed))
                        }
                    } else if (apk != null) {
                        downloading = false
                        onDismissRequest {
                            try {
                                UpdateChecker.install(activity, apk)
                            } catch (_: Exception) {
                                Feedback.showLong(activity, activity.getString(R.string.update_install_failed))
                            }
                        }
                    }
                }
            }
        }
    }

    val sheetBlur = panelBlur(MaterialBlurDefaults::bottomSheet)
    val updateTitle = stringResource(R.string.update_found_title, release.version)
    OverlayBottomSheet(
        show = visible,
        title = updateTitle,
        showDragHandle = true,
        enablePullUp = false,
        backgroundModifier = sheetBlur?.backgroundModifier ?: Modifier,
        backgroundColor = sheetBlur?.backgroundColor ?: BottomSheetDefaults.backgroundColor(),
        materialStroke = sheetBlur != null,
        onDismissRequest = {
            activeToken?.cancel()
            onDismissRequest(null)
        },
        onDismissFinished = onDismissFinished,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp)
                .padding(bottom = 16.dp),
        ) {
            Text(
                text = metaText,
                style = COUITheme.textStyles.bodyS,
                color = colors.primary,
                modifier = Modifier.padding(bottom = 8.dp),
            )
            val notesScrollState = rememberScrollState()
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 320.dp)
                    .couiSheetFadingEdges(notesScrollState)
                    .verticalScroll(notesScrollState),
            ) {
                Text(
                    text = bodyText,
                    style = COUITheme.textStyles.bodyM,
                    color = colors.labelPrimary,
                )
            }
            if (downloading) {
                Spacer(Modifier.height(14.dp))
                Text(
                    text = stringResource(R.string.update_download_percent, progressPct),
                    style = COUITheme.textStyles.bodyS,
                    color = colors.labelSecondary,
                )
                Spacer(Modifier.height(6.dp))
                CouiSmoothLinearProgress(progress = progressPct / 100f)
            }
            Spacer(Modifier.height(16.dp))
            PageActionButton(
                text = stringResource(
                    when {
                        downloading -> R.string.update_action_cancel
                        failedOnce -> R.string.update_action_retry
                        else -> R.string.update_action_download
                    },
                ),
                iconRes = if (downloading) R.drawable.ic_close else R.drawable.ic_system_update,
                kind = if (downloading) PageActionKind.Danger else PageActionKind.Primary,
                enabled = release.apkUrl != null,
                modifier = Modifier.fillMaxWidth(),
                onClick = {
                    if (downloading) {
                        activeToken?.cancel()
                    } else {
                        startDownload()
                    }
                },
            )
            if (!downloading) {
                Spacer(Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    PageActionButton(
                        text = stringResource(R.string.update_action_ignore),
                        kind = PageActionKind.Neutral,
                        small = true,
                        modifier = Modifier.weight(1f),
                        onClick = {
                            WikiPrefs.setIgnoredUpdateVersion(activity, release.version)
                            onDismissRequest {
                                Feedback.show(
                                    activity,
                                    activity.getString(R.string.update_ignored, release.version),
                                )
                            }
                        },
                    )
                    PageActionButton(
                        text = stringResource(R.string.update_later),
                        kind = PageActionKind.Neutral,
                        small = true,
                        modifier = Modifier.weight(1f),
                        onClick = { onDismissRequest(null) },
                    )
                }
            }
        }
    }

    val dialogBlur = panelBlur(MaterialBlurDefaults::dialog)
    OverlayDialog(
        show = showInstallPermDialog,
        title = stringResource(R.string.update_install_title),
        summary = stringResource(R.string.update_install_desc),
        backgroundModifier = dialogBlur?.backgroundModifier ?: Modifier,
        backgroundColor = dialogBlur?.backgroundColor ?: DialogDefaults.backgroundColor(),
        materialStroke = dialogBlur != null,
        onDismissRequest = { showInstallPermDialog = false },
        content = {
            DialogButtonBar(
                negative = DialogButtonBarAction(
                    text = stringResource(R.string.update_later),
                    onClick = { showInstallPermDialog = false },
                ),
                positive = DialogButtonBarAction(
                    text = stringResource(R.string.update_install_settings),
                    onClick = {
                        showInstallPermDialog = false
                        UpdateChecker.openInstallPermission(activity)
                    },
                ),
            )
        },
    )
}
