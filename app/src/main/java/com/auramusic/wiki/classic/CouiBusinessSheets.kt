package com.auramusic.wiki.classic

import android.app.Activity
import androidx.activity.ComponentDialog
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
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
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.navigationevent.compose.LocalNavigationEventDispatcherOwner
import androidx.navigationevent.setViewTreeNavigationEventDispatcherOwner
import com.auramusic.wiki.classic.coui.CouiCornerDotsIndicator
import com.auramusic.wiki.classic.coui.CouiRectTextField
import com.auramusic.wiki.classic.coui.CouiSmoothLinearProgress
import com.auramusic.wiki.classic.coui.CouiAppTheme
import com.auramusic.wiki.classic.coui.CouiCoverThumb
import com.auramusic.wiki.classic.coui.clearFocusOnBlankTap
import com.auramusic.wiki.classic.coui.configureTransparentEdgeToEdgeWindow
import com.auramusic.wiki.classic.coui.couiSheetBottomInsetPadding
import com.auramusic.wiki.classic.coui.couiSheetFadingEdges
import com.auramusic.wiki.classic.coui.installDialogCouiNavigationEvents
import com.auramusic.wiki.classic.coui.panelBlur
import io.github.suqi8.coui.kmp.basic.Card
import io.github.suqi8.coui.kmp.basic.CardDefaults
import io.github.suqi8.coui.kmp.basic.CardListGroup
import io.github.suqi8.coui.kmp.basic.Checkbox
import io.github.suqi8.coui.kmp.basic.HorizontalDivider
import io.github.suqi8.coui.kmp.basic.Icon
import io.github.suqi8.coui.kmp.basic.Scaffold
import io.github.suqi8.coui.kmp.basic.Text
import io.github.suqi8.coui.kmp.blur.MaterialBlurDefaults
import io.github.suqi8.coui.kmp.icon.COUIIcons
import io.github.suqi8.coui.kmp.icon.extended.Ok
import io.github.suqi8.coui.kmp.layout.BottomSheetDefaults
import io.github.suqi8.coui.kmp.layout.DialogButtonBar
import io.github.suqi8.coui.kmp.layout.DialogButtonBarAction
import io.github.suqi8.coui.kmp.layout.DialogDefaults
import io.github.suqi8.coui.kmp.overlay.OverlayBottomSheet
import io.github.suqi8.coui.kmp.overlay.OverlayDialog
import io.github.suqi8.coui.kmp.preference.SwitchPreference
import io.github.suqi8.coui.kmp.theme.COUITheme
import io.github.suqi8.coui.kmp.utils.CouiHapticEffect
import io.github.suqi8.coui.kmp.utils.rememberCouiHaptic
import java.io.File
import java.lang.ref.WeakReference
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext

/**
 * 共享业务抽屉的 COUI 17 原生前端宿主（`PlaylistSheet` 与 `UpdateSheet`）。
 *
 * 原版 `PlaylistSheet.java` / `UpdateSheet.java` 完整保留用于原版 UI；
 * 当 `AppearanceManager.isCoui(activity)` 为真时，路由到此对象以透明全屏 `ComponentDialog` +
 * COUI `OverlayBottomSheet` 展示，100% 复用 `MusicApiClient`、`CoverLoader` 与 `UpdateChecker` 业务层。
 */
internal object CouiBusinessSheets {

    private var activeQueueDialog: WeakReference<ComponentDialog>? = null

    fun interface OnConfirmFixedComment {
        fun onConfirm(album: Boolean, targetId: Long, targetName: String, content: String)
    }

    @JvmStatic
    fun showOptionSheet(
        activity: Activity,
        title: CharSequence,
        items: Array<CharSequence>,
        subtitles: Array<CharSequence?>?,
        checkedIndex: Int,
        onPick: OptionSheet.OnPick,
    ) {
        val labelList = items.map { it.toString() }
        val subtitleList = subtitles?.map { it?.toString().orEmpty() }.orEmpty()
        presentHostDialog(activity) { visible, requestClose, onDismissFinished ->
            CouiOptionSheetBody(
                title = title.toString(),
                items = labelList,
                subtitles = subtitleList,
                checkedIndex = checkedIndex,
                visible = visible,
                onDismissRequest = requestClose,
                onDismissFinished = onDismissFinished,
                onPick = { index ->
                    requestClose { onPick.onPick(index) }
                },
            )
        }
    }

    @JvmStatic
    fun showFixedCommentConfirm(
        activity: Activity,
        resolved: CommentTargets.ResolvedTarget,
        onConfirm: OnConfirmFixedComment,
    ) {
        presentHostDialog(activity) { visible, requestClose, onDismissFinished ->
            CouiFixedCommentConfirmBody(
                activity = activity,
                resolved = resolved,
                visible = visible,
                onDismissRequest = requestClose,
                onDismissFinished = onDismissFinished,
                onConfirm = { album, id, name, text ->
                    requestClose { onConfirm.onConfirm(album, id, name, text) }
                },
            )
        }
    }

    @JvmStatic
    fun showPlaylistSingle(
        activity: Activity,
        title: CharSequence,
        onPick: PlaylistSheet.OnPick,
    ) {
        presentHostDialog(activity) { visible, requestClose, onDismissFinished ->
            CouiPlaylistSheetBody(
                activity = activity,
                title = title.toString(),
                multi = false,
                preselected = emptyList(),
                allowEmpty = false,
                targetSongIds = emptyList(),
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
        showPlaylistMulti(activity, title, preselected, allowEmpty, null, onPick)
    }

    @JvmStatic
    fun showPlaylistMulti(
        activity: Activity,
        title: CharSequence,
        preselected: List<Long>?,
        allowEmpty: Boolean,
        targetSongIds: List<Long>?,
        onPick: PlaylistSheet.OnPickMulti,
    ) {
        presentHostDialog(activity) { visible, requestClose, onDismissFinished ->
            CouiPlaylistSheetBody(
                activity = activity,
                title = title.toString(),
                multi = true,
                preselected = preselected.orEmpty(),
                allowEmpty = allowEmpty,
                targetSongIds = targetSongIds.orEmpty(),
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
    fun showCollectionQueue(activity: Activity) {
        val existing = activeQueueDialog?.get()
        if (existing != null && existing.isShowing) return
        val dialog = presentHostDialog(activity) { visible, requestClose, onDismissFinished ->
            CouiCollectionQueueSheetBody(
                activity = activity,
                visible = visible,
                onDismissRequest = requestClose,
                onDismissFinished = onDismissFinished,
            )
        }
        if (dialog != null) {
            activeQueueDialog = WeakReference(dialog)
            dialog.setOnDismissListener {
                if (activeQueueDialog?.get() === dialog) {
                    activeQueueDialog = null
                }
            }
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
    ): ComponentDialog? {
        if (activity.isFinishing || activity.isDestroyed) return null
        val dialog = ComponentDialog(activity, android.R.style.Theme_Translucent_NoTitleBar)
        var fallbackCloseRef: (() -> Unit)? = null
        val navOwner = installDialogCouiNavigationEvents(
            dialog = dialog,
            canFallbackDismiss = { dialog.isShowing && fallbackCloseRef != null },
            onFallbackDismiss = { fallbackCloseRef?.invoke() },
        )
        dialog.setCancelable(false)
        dialog.setCanceledOnTouchOutside(false)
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
                SideEffect {
                    fallbackCloseRef = { requestClose(null) }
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
        dialog.setContentView(composeView)
        dialog.show()
        dialog.window?.let { win ->
            configureTransparentEdgeToEdgeWindow(win)
        }
        return dialog
    }
}

// ======================================================================
// 1. COUI 歌单选择抽屉（单选 + 多选共用）
// ======================================================================

@Composable
private fun CouiPlaylistSheetBody(
    activity: Activity,
    title: String,
    multi: Boolean,
    preselected: List<Long>,
    allowEmpty: Boolean,
    targetSongIds: List<Long>,
    visible: Boolean,
    onDismissRequest: ((() -> Unit)?) -> Unit,
    onDismissFinished: () -> Unit,
    onPickSingle: (MusicApiClient.Playlist) -> Unit,
    onPickMulti: (List<MusicApiClient.Playlist>) -> Unit,
) {
    val context = LocalContext.current
    val appContext = context.applicationContext
    val colors = COUITheme.colorScheme
    val scope = rememberCoroutineScope()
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
    var createdTopIds by remember { mutableStateOf<List<Long>>(emptyList()) }
    val playlists = remember(rawPlaylists, sortByRecent, localRecentUsage, createdTopIds) {
        val sorted = MusicApiClient.sortPlaylists(rawPlaylists, sortByRecent, localRecentUsage)
        if (createdTopIds.isEmpty()) {
            sorted
        } else {
            val byId = sorted.associateBy { it.id }
            val pinned = createdTopIds.mapNotNull { byId[it] }
            val pinnedSet = pinned.mapTo(HashSet()) { it.id }
            pinned + sorted.filter { it.id !in pinnedSet }
        }
    }
    val selectedIds = remember {
        mutableStateListOf<Long>().apply { addAll(preselected) }
    }
    val containStates = remember(retryTick, targetSongIds) {
        mutableStateMapOf<Long, MusicApiClient.PlaylistContainState>()
    }
    var checkingContains by remember(retryTick, targetSongIds) { mutableStateOf(false) }
    val singleTargetTrack = targetSongIds.size == 1

    var showCreateDialog by remember { mutableStateOf(false) }
    var createName by remember { mutableStateOf("") }
    var createPrivate by remember { mutableStateOf(false) }
    var creatingPlaylist by remember { mutableStateOf(false) }
    var createError by remember { mutableStateOf<String?>(null) }
    var createCancelToken by remember { mutableStateOf<Http.CancelToken?>(null) }
    DisposableEffect(Unit) {
        onDispose { createCancelToken?.cancel() }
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
        val fetched = result.first
        val fetchedIds = fetched.mapTo(HashSet()) { it.id }
        val topSet = createdTopIds.toHashSet()
        val preserved = rawPlaylists.filter { it.id in topSet && it.id !in fetchedIds }
        val merged = preserved + fetched
        rawPlaylists = merged
        errorMsg = if (merged.isEmpty()) result.second else null
        if (multi && rawPlaylists.isNotEmpty()) {
            val validIds = rawPlaylists.mapTo(HashSet()) { it.id }
            selectedIds.removeAll { it !in validIds }
        }
    }

    // 按网易云官方逻辑：歌单就绪后后台 4 并发渐进核对哪些歌单已包含选中单曲/曲目
    LaunchedEffect(rawPlaylists, targetSongIds, retryTick) {
        if (!multi || targetSongIds.isEmpty() || rawPlaylists.isEmpty()) return@LaunchedEffect
        checkingContains = true
        val ordered = MusicApiClient.sortPlaylists(rawPlaylists, sortByRecent, localRecentUsage)
            .take(40)
        val sem = Semaphore(4)
        try {
            withContext(Dispatchers.IO) {
                ordered.map { pl ->
                    async {
                        if (cancelToken.isCancelled) return@async
                        sem.withPermit {
                            if (cancelToken.isCancelled) return@withPermit
                            val st = try {
                                val existing = MusicApiClient.fetchPlaylistTrackIdsCached(
                                    appContext,
                                    pl,
                                    cancelToken,
                                )
                                MusicApiClient.computePlaylistContainState(existing, targetSongIds)
                            } catch (_: Exception) {
                                null
                            }
                            if (st != null && !cancelToken.isCancelled) {
                                withContext(Dispatchers.Main) {
                                    containStates[pl.id] = st
                                    if (singleTargetTrack && st.isAllContained()) {
                                        selectedIds.remove(pl.id)
                                    }
                                }
                            }
                        }
                    }
                }.awaitAll()
            }
        } finally {
            checkingContains = false
        }
    }

    val playlistListState = androidx.compose.foundation.lazy.rememberLazyListState()
    val openCreateDialog: () -> Unit = {
        haptic(CouiHapticEffect.Switch)
        createName = ""
        createPrivate = false
        createError = null
        showCreateDialog = true
    }
    val dismissCreateDialog: () -> Unit = {
        createCancelToken?.cancel()
        createCancelToken = null
        creatingPlaylist = false
        showCreateDialog = false
    }
    val submitCreatePlaylist: () -> Unit = {
        if (!creatingPlaylist) {
            val trimmed = createName.trim()
            val validationError: String? = when {
                trimmed.isEmpty() -> appContext.getString(R.string.m2_create_playlist_empty_name)
                trimmed.length > MusicApiClient.MAX_PLAYLIST_NAME_LENGTH -> appContext.getString(
                    R.string.m2_create_playlist_name_too_long,
                    MusicApiClient.MAX_PLAYLIST_NAME_LENGTH,
                )
                else -> try {
                    MusicApiClient.normalizeCreatePlaylistName(createName)
                    null
                } catch (e: WikiException) {
                    e.message?.takeIf { it.isNotBlank() }
                        ?: appContext.getString(R.string.m2_create_playlist_empty_name)
                }
            }
            if (validationError != null) {
                createError = validationError
            } else {
                val cleanName = trimmed
                val token = Http.CancelToken()
                createCancelToken?.cancel()
                createCancelToken = token
                creatingPlaylist = true
                createError = null
                scope.launch {
                    val outcome = withContext(Dispatchers.IO) {
                        try {
                            MusicApiClient.createPlaylist(appContext, cleanName, createPrivate, token) to null
                        } catch (e: WikiException) {
                            null to e
                        } catch (e: Exception) {
                            null to WikiException(
                                if (e is java.io.IOException) WikiException.Kind.NO_NETWORK
                                else WikiException.Kind.UNKNOWN,
                                e.message ?: appContext.getString(R.string.playlist_error),
                                e,
                            )
                        }
                    }
                    if (createCancelToken !== token) return@launch
                    createCancelToken = null
                    creatingPlaylist = false
                    val created = outcome.first
                    val err = outcome.second
                    if (created != null) {
                        haptic(CouiHapticEffect.Switch)
                        rawPlaylists = listOf(created) + rawPlaylists.filter { it.id != created.id }
                        createdTopIds = listOf(created.id) + createdTopIds.filter { it != created.id }
                        errorMsg = null
                        if (multi && created.id !in selectedIds) {
                            selectedIds.add(0, created.id)
                        }
                        showCreateDialog = false
                        scope.launch {
                            if (playlists.isNotEmpty()) {
                                playlistListState.animateScrollToItem(0)
                            }
                        }
                        val createdTitle = created.name.ifBlank { cleanName }
                        Feedback.show(
                            activity,
                            activity.getString(R.string.m2_create_playlist_created, createdTitle),
                        )
                    } else if (err != null && err.kind != WikiException.Kind.CANCELLED) {
                        createError = if (err.kind == WikiException.Kind.NO_CREDENTIAL) {
                            appContext.getString(R.string.playlist_need_login)
                        } else {
                            val detail = err.message?.trim().orEmpty()
                                .ifEmpty { appContext.getString(R.string.playlist_error) }
                            if (detail.startsWith("创建歌单失败：")) {
                                detail
                            } else {
                                appContext.getString(R.string.m2_create_playlist_failed, detail)
                            }
                        }
                    }
                }
            }
        }
    }

    val blur = panelBlur(MaterialBlurDefaults::bottomSheet)
    val widePlaylistSheet = com.auramusic.wiki.classic.coui.couiUseTwoPaneSheet()
    val responsiveSheetW = if (widePlaylistSheet) {
        com.auramusic.wiki.classic.coui.couiTwoPaneSheetMaxWidth()
    } else {
        com.auramusic.wiki.classic.coui.couiResponsiveSheetMaxWidth()
    }
    OverlayBottomSheet(
        show = visible,
        title = title,
        sheetMaxWidth = if (responsiveSheetW != androidx.compose.ui.unit.Dp.Unspecified) responsiveSheetW else 640.dp,
        showDragHandle = true,
        enablePullUp = false,
        backgroundModifier = blur?.backgroundModifier ?: Modifier,
        backgroundColor = blur?.backgroundColor ?: BottomSheetDefaults.backgroundColor(),
        materialStroke = blur != null,
        onDismissRequest = { onDismissRequest(null) },
        onDismissFinished = onDismissFinished,
    ) {
        val compactLand = com.auramusic.wiki.classic.coui.isCompactLandscape()
        val maxListHeight = when {
            compactLand -> 240.dp
            widePlaylistSheet -> 500.dp
            multi -> 400.dp
            else -> 440.dp
        }
        val minListHeight = if (loading) 112.dp else 0.dp
        val canCreate = !loading
        val contentReady = canCreate && errorMsg == null && playlists.isNotEmpty()
        val eligibleIds = playlists.filter { pl ->
            val st = containStates[pl.id]
            !(singleTargetTrack && st != null && st.isAllContained())
        }.map { it.id }
        val allChecked = eligibleIds.isNotEmpty() && eligibleIds.all { it in selectedIds }
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .couiSheetBottomInsetPadding(),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .graphicsLayer { alpha = if (canCreate) 1f else 0f }
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (contentReady) {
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
                            maxLines = 1,
                            softWrap = false,
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .background(
                                    if (active) colors.primary.copy(alpha = if (colors.isDark) 0.24f else 0.14f)
                                    else colors.container4,
                                )
                                .clickable {
                                    if (sortByRecent != isRecent) {
                                        haptic(CouiHapticEffect.Switch)
                                        sortByRecent = isRecent
                                        WikiPrefs.setPlaylistSortByRecent(appContext, isRecent)
                                    }
                                }
                                .padding(horizontal = 10.dp, vertical = 5.dp),
                        )
                    }
                }
                Spacer(Modifier.weight(1f))
                if (checkingContains && contentReady) {
                    CouiCornerDotsIndicator(active = true, size = 14.dp)
                }
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .background(colors.primary.copy(alpha = if (colors.isDark) 0.20f else 0.12f))
                        .then(
                            if (canCreate) Modifier.clickable(onClick = openCreateDialog) else Modifier,
                        )
                        .padding(horizontal = 10.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Icon(
                        imageVector = com.auramusic.wiki.classic.coui.CouiSemanticIcons.Add,
                        contentDescription = null,
                        tint = colors.primary,
                        modifier = Modifier.size(14.dp),
                    )
                    Text(
                        text = stringResource(R.string.m2_create_playlist_action),
                        style = COUITheme.textStyles.bodyXS.copy(fontWeight = FontWeight.Medium),
                        color = colors.primary,
                        maxLines = 1,
                        softWrap = false,
                    )
                }
                if (multi && contentReady) {
                    Text(
                        text = stringResource(
                            if (allChecked) R.string.download_audio_unselect_all
                            else R.string.playlist_select_all,
                        ),
                        style = COUITheme.textStyles.bodyS.copy(fontWeight = FontWeight.Medium),
                        color = colors.primary,
                        maxLines = 1,
                        softWrap = false,
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .clickable {
                                haptic(CouiHapticEffect.Switch)
                                if (allChecked) {
                                    selectedIds.clear()
                                } else {
                                    selectedIds.clear()
                                    selectedIds.addAll(eligibleIds)
                                }
                            }
                            .padding(horizontal = 8.dp, vertical = 4.dp),
                    )
                }
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = false)
                    .heightIn(min = minListHeight, max = maxListHeight),
            ) {
                when {
                    loading -> {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 24.dp),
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
                                .fillMaxWidth()
                                .padding(horizontal = 20.dp, vertical = 20.dp),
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
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                PageActionButton(
                                    text = stringResource(R.string.action_retry),
                                    kind = PageActionKind.Tonal,
                                    accent = colors.primary,
                                    small = true,
                                    onClick = { retryTick++ },
                                )
                                PageActionButton(
                                    text = stringResource(R.string.m2_create_playlist_action),
                                    iconVector = com.auramusic.wiki.classic.coui.CouiSemanticIcons.Add,
                                    kind = PageActionKind.Tonal,
                                    accent = colors.primary,
                                    small = true,
                                    onClick = openCreateDialog,
                                )
                            }
                        }
                    }
                    playlists.isEmpty() -> {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 20.dp, vertical = 24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Text(
                                text = stringResource(R.string.playlist_empty),
                                style = COUITheme.textStyles.bodyS,
                                color = colors.labelSecondary,
                                textAlign = TextAlign.Center,
                            )
                            PageActionButton(
                                text = stringResource(R.string.m2_create_playlist_action),
                                iconVector = com.auramusic.wiki.classic.coui.CouiSemanticIcons.Add,
                                kind = PageActionKind.Tonal,
                                accent = colors.primary,
                                small = true,
                                onClick = openCreateDialog,
                            )
                        }
                    }
                    else -> {
                        val renderPlaylistItem: @Composable (MusicApiClient.Playlist) -> Unit = { playlist ->
                                val contain = containStates[playlist.id]
                                val singleAlreadyIn = singleTargetTrack && contain != null && contain.isAllContained()
                                val checked = !singleAlreadyIn && playlist.id in selectedIds
                                val rowBg by androidx.compose.animation.animateColorAsState(
                                    targetValue = if (checked) {
                                        colors.primary.copy(alpha = if (colors.isDark) 0.14f else 0.08f)
                                    } else {
                                        Color.Transparent
                                    },
                                    animationSpec = androidx.compose.animation.core.tween(durationMillis = 160),
                                    label = "playlistRowBg",
                                )
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .graphicsLayer { alpha = if (singleAlreadyIn) 0.62f else 1f }
                                        .clip(RoundedCornerShape(14.dp))
                                        .background(rowBg)
                                        .clickable {
                                            haptic(CouiHapticEffect.Switch)
                                            if (singleAlreadyIn) {
                                                (context as? Activity)?.let { act ->
                                                    Feedback.show(act, R.string.playlist_already_contains_hint)
                                                }
                                            } else if (multi) {
                                                if (checked) selectedIds.remove(playlist.id)
                                                else selectedIds.add(playlist.id)
                                            } else {
                                                onPickSingle(playlist)
                                            }
                                        }
                                        .padding(start = 10.dp, end = 10.dp, top = 9.dp, bottom = 9.dp),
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
                                            if (contain != null && contain.isAnyContained()) {
                                                val containLabel = when {
                                                    contain.total == 1 -> stringResource(R.string.playlist_contains_single)
                                                    contain.isAllContained() -> stringResource(R.string.playlist_contains_all)
                                                    else -> stringResource(
                                                        R.string.playlist_contains_partial,
                                                        contain.matched,
                                                        contain.total,
                                                    )
                                                }
                                                PagePill(
                                                    text = containLabel,
                                                    accent = if (contain.isAllContained()) colors.green else colors.primary,
                                                )
                                            }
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
                                        Spacer(Modifier.width(6.dp))
                                        // 固定 38dp 居中容器：保证 Checkbox 圆形涟漪完整不被行右边界阻挡，且已收录↔可选态切换零抖动
                                        Box(
                                            modifier = Modifier.size(38.dp),
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            androidx.compose.animation.AnimatedContent(
                                                targetState = singleAlreadyIn,
                                                label = "playlistTrailCheck",
                                            ) { alreadyIn ->
                                                if (alreadyIn) {
                                                    Icon(
                                                        imageVector = COUIIcons.Ok,
                                                        contentDescription = stringResource(R.string.playlist_contains_single),
                                                        tint = colors.green,
                                                        modifier = Modifier.size(20.dp),
                                                    )
                                                } else {
                                                    Checkbox(
                                                        state = ToggleableState(checked),
                                                        onClick = {
                                                            haptic(CouiHapticEffect.Switch)
                                                            if (checked) selectedIds.remove(playlist.id)
                                                            else selectedIds.add(playlist.id)
                                                        },
                                                    )
                                                }
                                            }
                                        }
                                    } else {
                                        Spacer(Modifier.width(8.dp))
                                        Icon(
                                            imageVector = com.auramusic.wiki.classic.coui.CouiSemanticIcons.ChevronForward,
                                            contentDescription = null,
                                            tint = colors.labelTertiary,
                                            modifier = Modifier.size(18.dp),
                                        )
                                    }
                                }
                                HorizontalDivider(
                                    color = colors.divider.copy(alpha = 0.45f),
                                    modifier = Modifier.padding(horizontal = 10.dp),
                                )
                        }
                        LazyColumn(
                            state = playlistListState,
                            modifier = Modifier
                                .fillMaxSize()
                                .couiSheetFadingEdges(playlistListState),
                            contentPadding = androidx.compose.foundation.layout.PaddingValues(
                                start = 10.dp,
                                end = 10.dp,
                                top = 4.dp,
                                bottom = 12.dp,
                            ),
                        ) {
                            if (widePlaylistSheet && playlists.size >= 2) {
                                val pairs = playlists.chunked(2)
                                items(pairs, key = { it.first().id }) { pair ->
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        Column(Modifier.weight(1f)) { renderPlaylistItem(pair[0]) }
                                        Column(Modifier.weight(1f)) {
                                            pair.getOrNull(1)?.let { second -> renderPlaylistItem(second) }
                                        }
                                    }
                                }
                            } else {
                                items(playlists, key = { it.id }) { playlist ->
                                    renderPlaylistItem(playlist)
                                }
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

    val dialogBlur = panelBlur(MaterialBlurDefaults::dialog)
    OverlayDialog(
        show = showCreateDialog,
        title = stringResource(R.string.m2_create_playlist_title),
        backgroundModifier = dialogBlur?.backgroundModifier ?: Modifier,
        backgroundColor = dialogBlur?.backgroundColor ?: DialogDefaults.backgroundColor(),
        materialStroke = dialogBlur != null,
        onDismissRequest = dismissCreateDialog,
        content = {
            val trimmedLen = createName.trim().length
            val overLimit = trimmedLen > MusicApiClient.MAX_PLAYLIST_NAME_LENGTH
            Column(modifier = Modifier.fillMaxWidth()) {
                CouiRectTextField(
                    value = createName,
                    onValueChange = {
                        createName = it
                        if (createError != null) createError = null
                    },
                    cornerRadius = 16.dp,
                    label = stringResource(R.string.m2_create_playlist_name_label),
                    useLabelAsPlaceholder = false,
                    enabled = !creatingPlaylist,
                    isError = createError != null || overLimit,
                    singleLine = true,
                    showClearButton = !creatingPlaylist,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { submitCreatePlaylist() }),
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(6.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = createError ?: stringResource(R.string.m2_create_playlist_name_hint),
                        style = COUITheme.textStyles.bodyXS,
                        color = if (createError != null || overLimit) colors.error else colors.labelTertiary,
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        text = "$trimmedLen/${MusicApiClient.MAX_PLAYLIST_NAME_LENGTH}",
                        style = COUITheme.textStyles.bodyXS,
                        color = if (overLimit) colors.error else colors.labelTertiary,
                    )
                }
                Spacer(Modifier.height(10.dp))
                Card(
                    colors = CardDefaults.defaultColors(color = colors.container4),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    CardListGroup {
                        item {
                            SwitchPreference(
                                title = stringResource(R.string.m2_create_playlist_private),
                                summary = stringResource(R.string.m2_create_playlist_private_desc),
                                checked = createPrivate,
                                enabled = !creatingPlaylist,
                                onCheckedChange = { createPrivate = it },
                            )
                        }
                    }
                }
                Spacer(Modifier.height(14.dp))
                DialogButtonBar(
                    negative = DialogButtonBarAction(
                        text = stringResource(R.string.action_cancel),
                        onClick = dismissCreateDialog,
                    ),
                    positive = DialogButtonBarAction(
                        text = stringResource(
                            if (creatingPlaylist) R.string.m2_create_playlist_creating
                            else R.string.m2_create_playlist_confirm,
                        ),
                        recommended = true,
                        onClick = submitCreatePlaylist,
                    ),
                )
            }
        },
    )
}

// ======================================================================
// 1b. COUI 17 批量收藏队列与记录抽屉（100% 复用 CollectionBatchStore + PlaylistManager）
// ======================================================================

@Composable
private fun CouiCollectionQueueSheetBody(
    activity: Activity,
    visible: Boolean,
    onDismissRequest: ((() -> Unit)?) -> Unit,
    onDismissFinished: () -> Unit,
) {
    val context = LocalContext.current
    val appContext = context.applicationContext
    val colors = COUITheme.colorScheme
    val rawHaptic = rememberCouiHaptic()
    val haptic: (CouiHapticEffect) -> Unit = remember(context, rawHaptic) {
        { effect -> if (AppearanceManager.hapticsEnabled(context)) rawHaptic(effect) }
    }

    var batches by remember { mutableStateOf(CollectionBatchStore.listBatches(appContext)) }
    var busy by remember { mutableStateOf(PlaylistManager.isBusy()) }
    val expandedBatchIds = remember { mutableStateMapOf<String, Boolean>() }

    DisposableEffect(appContext) {
        val storeListener = CollectionBatchStore.Listener {
            batches = CollectionBatchStore.listBatches(appContext)
        }
        val busyListener = PlaylistManager.BusyListener { nextBusy ->
            busy = nextBusy
        }
        CollectionBatchStore.addListener(storeListener)
        PlaylistManager.addBusyListener(busyListener)
        batches = CollectionBatchStore.listBatches(appContext)
        busy = PlaylistManager.isBusy()
        onDispose {
            CollectionBatchStore.removeListener(storeListener)
            PlaylistManager.removeBusyListener(busyListener)
        }
    }

    val anyRunning = busy || batches.any { it.status == CollectionBatchStore.BatchStatus.RUNNING }

    val blur = panelBlur(MaterialBlurDefaults::bottomSheet)
    val wideQueueSheet = com.auramusic.wiki.classic.coui.couiUseTwoPaneSheet()
    val responsiveSheetW = if (wideQueueSheet) {
        com.auramusic.wiki.classic.coui.couiTwoPaneSheetMaxWidth()
    } else {
        com.auramusic.wiki.classic.coui.couiResponsiveSheetMaxWidth()
    }
    OverlayBottomSheet(
        show = visible,
        title = stringResource(R.string.m2_queue_title),
        sheetMaxWidth = if (responsiveSheetW != androidx.compose.ui.unit.Dp.Unspecified) responsiveSheetW else 640.dp,
        showDragHandle = true,
        enablePullUp = false,
        backgroundModifier = blur?.backgroundModifier ?: Modifier,
        backgroundColor = blur?.backgroundColor ?: BottomSheetDefaults.backgroundColor(),
        materialStroke = blur != null,
        onDismissRequest = { onDismissRequest(null) },
        onDismissFinished = onDismissFinished,
    ) {
        val compactLand = com.auramusic.wiki.classic.coui.isCompactLandscape()
        val maxListHeight = when {
            compactLand -> 260.dp
            wideQueueSheet -> 520.dp
            else -> 480.dp
        }
        val listState = androidx.compose.foundation.lazy.rememberLazyListState()
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .couiSheetBottomInsetPadding(),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    text = stringResource(R.string.m2_queue_subtitle),
                    style = COUITheme.textStyles.bodyS,
                    color = colors.labelSecondary,
                    modifier = Modifier.weight(1f),
                )
                PageActionButton(
                    text = stringResource(R.string.m2_queue_clear_completed),
                    kind = PageActionKind.Tonal,
                    accent = colors.primary,
                    small = true,
                    enabled = batches.isNotEmpty(),
                    onClick = {
                        val cleared = CollectionBatchStore.clearCompleted(appContext)
                        if (cleared > 0) {
                            haptic(CouiHapticEffect.Switch)
                            Feedback.show(
                                activity,
                                activity.getString(R.string.m2_queue_cleared_completed, cleared),
                            )
                        } else {
                            Feedback.show(activity, R.string.m2_queue_no_completed)
                        }
                    },
                )
            }
            if (anyRunning) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp)
                        .padding(bottom = 10.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(colors.primary.copy(alpha = if (colors.isDark) 0.18f else 0.10f))
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    CouiCornerDotsIndicator(active = true, size = 16.dp)
                    Text(
                        text = stringResource(R.string.m2_queue_running_banner),
                        style = COUITheme.textStyles.bodyS.copy(fontWeight = FontWeight.Medium),
                        color = colors.primary,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
            if (batches.isEmpty()) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 24.dp, vertical = 28.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(
                        imageVector = com.auramusic.wiki.classic.coui.CouiSemanticIcons.Tasks,
                        contentDescription = null,
                        tint = colors.labelTertiary,
                        modifier = Modifier.size(30.dp),
                    )
                    Text(
                        text = stringResource(R.string.m2_queue_empty_title),
                        style = COUITheme.textStyles.headlineXS,
                        color = colors.labelPrimary,
                        textAlign = TextAlign.Center,
                    )
                    Text(
                        text = stringResource(R.string.m2_queue_empty_desc),
                        style = COUITheme.textStyles.bodyS,
                        color = colors.labelSecondary,
                        textAlign = TextAlign.Center,
                    )
                }
            } else {
                LazyColumn(
                    state = listState,
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f, fill = false)
                        .heightIn(max = maxListHeight)
                        .couiSheetFadingEdges(listState),
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(
                        start = 16.dp,
                        end = 16.dp,
                        top = 2.dp,
                        bottom = 16.dp,
                    ),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    items(batches, key = { it.batchId }) { batch ->
                        val defaultExpanded = (batch.failedCount() > 0 || batch.pendingCount() > 0) &&
                            batch.items.size <= 10
                        val isExpanded = expandedBatchIds[batch.batchId] ?: defaultExpanded
                        CouiCollectionBatchCard(
                            batch = batch,
                            anyRunning = anyRunning,
                            expanded = isExpanded,
                            onToggleExpand = {
                                haptic(CouiHapticEffect.Switch)
                                expandedBatchIds[batch.batchId] = !isExpanded
                            },
                            onRetryBatch = {
                                haptic(CouiHapticEffect.Switch)
                                PlaylistManager.retryBatch(activity, batch.batchId, null)
                            },
                            onRetryItem = { item ->
                                haptic(CouiHapticEffect.Switch)
                                PlaylistManager.retryItem(
                                    activity,
                                    batch.batchId,
                                    item.playlistId,
                                    item.trackId,
                                    null,
                                )
                            },
                            onDeleteBatch = {
                                val removed = CollectionBatchStore.deleteBatch(appContext, batch.batchId)
                                if (removed) {
                                    haptic(CouiHapticEffect.Switch)
                                    expandedBatchIds.remove(batch.batchId)
                                    Feedback.show(activity, R.string.m2_queue_deleted_batch)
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
private fun CouiCollectionBatchCard(
    batch: CollectionBatchStore.CollectionBatch,
    anyRunning: Boolean,
    expanded: Boolean,
    onToggleExpand: () -> Unit,
    onRetryBatch: () -> Unit,
    onRetryItem: (CollectionBatchStore.CollectionItem) -> Unit,
    onDeleteBatch: () -> Unit,
) {
    val colors = COUITheme.colorScheme
    val statusMeta = when (batch.status) {
        CollectionBatchStore.BatchStatus.PENDING -> R.string.m2_status_pending to colors.labelSecondary
        CollectionBatchStore.BatchStatus.RUNNING -> R.string.m2_status_running to colors.primary
        CollectionBatchStore.BatchStatus.INTERRUPTED -> R.string.m2_status_interrupted to colors.orange
        CollectionBatchStore.BatchStatus.COMPLETED -> R.string.m2_status_completed to colors.green
        CollectionBatchStore.BatchStatus.PARTIAL_FAILED -> R.string.m2_status_partial_failed to colors.orange
        CollectionBatchStore.BatchStatus.FAILED -> R.string.m2_status_failed to colors.error
    }
    val timeLabel = remember(batch.updatedAt, batch.createdAt) {
        val ts = if (batch.updatedAt > 0L) batch.updatedAt else batch.createdAt
        if (ts > 0L) SimpleDateFormat("MM-dd HH:mm", Locale.getDefault()).format(Date(ts)) else ""
    }
    val added = batch.addedCount()
    val duplicate = batch.duplicateCount()
    val failed = batch.failedCount()
    val pending = batch.pendingCount()
    val isPendingOrInterrupted =
        batch.status == CollectionBatchStore.BatchStatus.INTERRUPTED ||
            batch.status == CollectionBatchStore.BatchStatus.PENDING

    Card(
        colors = CardDefaults.defaultColors(color = colors.container4),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Column(Modifier.weight(1f)) {
                    Text(
                        text = batch.targetName.ifBlank { stringResource(R.string.m2_default_target_name) },
                        style = COUITheme.textStyles.bodyL.copy(fontWeight = FontWeight.SemiBold),
                        color = colors.labelPrimary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (timeLabel.isNotEmpty()) {
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = timeLabel,
                            style = COUITheme.textStyles.bodyXS,
                            color = colors.labelTertiary,
                        )
                    }
                }
                PagePill(
                    text = stringResource(statusMeta.first),
                    accent = statusMeta.second,
                )
            }
            if (batch.targets.isNotEmpty()) {
                val firstTarget = batch.targets.first().name.ifBlank {
                    stringResource(R.string.playlist_unknown_name)
                }
                val targetsText = if (batch.targets.size == 1) {
                    stringResource(R.string.m2_batch_targets_single, firstTarget)
                } else {
                    stringResource(R.string.m2_batch_targets_multi, firstTarget, batch.targets.size)
                }
                Text(
                    text = targetsText,
                    style = COUITheme.textStyles.bodyS,
                    color = colors.labelSecondary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Text(
                text = if (pending > 0) {
                    stringResource(R.string.m2_batch_counts_with_pending, added, duplicate, failed, pending)
                } else {
                    stringResource(R.string.m2_batch_counts, added, duplicate, failed)
                },
                style = COUITheme.textStyles.bodyXS,
                color = colors.labelTertiary,
            )
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (batch.isResumable()) {
                    PageActionButton(
                        text = stringResource(
                            if (isPendingOrInterrupted) R.string.m2_action_resume_batch
                            else R.string.m2_action_retry_batch,
                        ),
                        iconVector = com.auramusic.wiki.classic.coui.CouiSemanticIcons.Refresh,
                        kind = if (isPendingOrInterrupted) PageActionKind.Primary else PageActionKind.Tonal,
                        accent = colors.primary,
                        small = true,
                        enabled = !anyRunning,
                        onClick = onRetryBatch,
                    )
                }
                if (batch.items.isNotEmpty()) {
                    PageActionButton(
                        text = if (expanded) {
                            stringResource(R.string.m2_batch_collapse_items)
                        } else {
                            stringResource(R.string.m2_batch_expand_items, batch.items.size)
                        },
                        iconVector = if (expanded) {
                            com.auramusic.wiki.classic.coui.CouiSemanticIcons.ExpandLess
                        } else {
                            com.auramusic.wiki.classic.coui.CouiSemanticIcons.ExpandMore
                        },
                        kind = PageActionKind.Neutral,
                        small = true,
                        onClick = onToggleExpand,
                    )
                }
                PageActionButton(
                    text = stringResource(R.string.m2_queue_delete_batch),
                    iconVector = com.auramusic.wiki.classic.coui.CouiSemanticIcons.Delete,
                    kind = PageActionKind.Danger,
                    small = true,
                    enabled = batch.status != CollectionBatchStore.BatchStatus.RUNNING,
                    onClick = onDeleteBatch,
                )
            }
            if (expanded && batch.items.isNotEmpty()) {
                HorizontalDivider(color = colors.divider.copy(alpha = 0.55f))
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    batch.items.forEachIndexed { index, item ->
                        if (index > 0) {
                            HorizontalDivider(color = colors.divider.copy(alpha = 0.35f))
                        }
                        CouiCollectionItemRow(
                            item = item,
                            anyRunning = anyRunning,
                            onRetry = { onRetryItem(item) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun CouiCollectionItemRow(
    item: CollectionBatchStore.CollectionItem,
    anyRunning: Boolean,
    onRetry: () -> Unit,
) {
    val colors = COUITheme.colorScheme
    val itemStatusMeta = when (item.status) {
        CollectionBatchStore.ItemStatus.PENDING -> R.string.m2_item_status_pending to colors.orange
        CollectionBatchStore.ItemStatus.ADDED -> R.string.m2_item_status_added to colors.green
        CollectionBatchStore.ItemStatus.DUPLICATE -> R.string.m2_item_status_duplicate to colors.azure
        CollectionBatchStore.ItemStatus.FAILED -> R.string.m2_item_status_failed to colors.error
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            Text(
                text = item.trackName.ifBlank {
                    stringResource(R.string.m2_default_track_name, item.trackId)
                },
                style = COUITheme.textStyles.bodyM.copy(fontWeight = FontWeight.Medium),
                color = colors.labelPrimary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                PagePill(
                    text = stringResource(itemStatusMeta.first),
                    accent = itemStatusMeta.second,
                )
                Text(
                    text = item.playlistName.ifBlank { stringResource(R.string.playlist_unknown_name) },
                    style = COUITheme.textStyles.bodyXS,
                    color = colors.labelTertiary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
            }
            if (item.errorReason.isNotBlank()) {
                Text(
                    text = item.errorReason,
                    style = COUITheme.textStyles.bodyXS,
                    color = colors.error,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (item.isRetryable()) {
            PageActionButton(
                text = stringResource(R.string.m2_action_retry_item),
                kind = PageActionKind.Tonal,
                accent = colors.primary,
                small = true,
                enabled = !anyRunning,
                onClick = onRetry,
            )
        }
    }
}

// ======================================================================
// 3. COUI 17 原生二级选项列表抽屉（替换 OptionSheet 在 COUI 模式下的 MD3E 抽屉）
// ======================================================================

@Composable
private fun CouiOptionSheetBody(
    title: String,
    items: List<String>,
    subtitles: List<String>,
    checkedIndex: Int,
    visible: Boolean,
    onDismissRequest: ((() -> Unit)?) -> Unit,
    onDismissFinished: () -> Unit,
    onPick: (Int) -> Unit,
) {
    val context = LocalContext.current
    val colors = COUITheme.colorScheme
    val rawHaptic = rememberCouiHaptic()
    val haptic: () -> Unit = remember(context, rawHaptic) {
        {
            if (AppearanceManager.hapticsEnabled(context)) {
                rawHaptic(CouiHapticEffect.Switch)
            }
        }
    }
    val listState = androidx.compose.foundation.lazy.rememberLazyListState()

    val blur = panelBlur(MaterialBlurDefaults::bottomSheet)
    val responsiveSheetW = com.auramusic.wiki.classic.coui.couiResponsiveSheetMaxWidth()
    OverlayBottomSheet(
        show = visible,
        title = title,
        sheetMaxWidth = if (responsiveSheetW != androidx.compose.ui.unit.Dp.Unspecified) responsiveSheetW else 640.dp,
        showDragHandle = true,
        enablePullUp = false,
        backgroundModifier = blur?.backgroundModifier ?: Modifier,
        backgroundColor = blur?.backgroundColor ?: BottomSheetDefaults.backgroundColor(),
        materialStroke = blur != null,
        onDismissRequest = { onDismissRequest(null) },
        onDismissFinished = onDismissFinished,
    ) {
        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 440.dp)
                .couiSheetBottomInsetPadding()
                .couiSheetFadingEdges(listState),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(
                start = 16.dp,
                end = 16.dp,
                top = 4.dp,
                bottom = 16.dp,
            ),
        ) {
            items(items.size, key = { it }) { index ->
                val label = items[index]
                val sub = subtitles.getOrNull(index).orEmpty()
                val checked = index == checkedIndex
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(
                            if (checked) colors.primary.copy(alpha = if (colors.isDark) 0.16f else 0.10f)
                            else Color.Transparent,
                        )
                        .semantics { selected = checked }
                        .clickable {
                            haptic()
                            onPick(index)
                        }
                        .padding(horizontal = 12.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            text = label,
                            style = COUITheme.textStyles.bodyL.copy(
                                fontWeight = if (checked) FontWeight.SemiBold else FontWeight.Medium,
                            ),
                            color = if (checked) colors.primary else colors.labelPrimary,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (sub.isNotBlank()) {
                            Spacer(Modifier.height(2.dp))
                            Text(
                                text = sub,
                                style = COUITheme.textStyles.bodyS,
                                color = colors.labelSecondary,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    if (checked) {
                        Spacer(Modifier.width(10.dp))
                        Icon(
                            imageVector = COUIIcons.Ok,
                            contentDescription = null,
                            tint = colors.primary,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
                if (index < items.lastIndex) {
                    HorizontalDivider(
                        color = colors.divider.copy(alpha = 0.45f),
                        modifier = Modifier.padding(horizontal = 8.dp),
                    )
                }
            }
        }
    }
}

// ======================================================================
// 4. COUI 17 固定评论发前核对确认抽屉（支持一键切换单曲/专辑与临时微调文案）
// ======================================================================

@Composable
private fun CouiFixedCommentConfirmBody(
    activity: Activity,
    resolved: CommentTargets.ResolvedTarget,
    visible: Boolean,
    onDismissRequest: ((() -> Unit)?) -> Unit,
    onDismissFinished: () -> Unit,
    onConfirm: (Boolean, Long, String, String) -> Unit,
) {
    val context = LocalContext.current
    val focusManager = LocalFocusManager.current
    val colors = COUITheme.colorScheme
    val rawHaptic = rememberCouiHaptic()
    val haptic: () -> Unit = remember(context, rawHaptic) {
        {
            if (HapticsManager.sceneEnabled(context, WikiPrefs.KEY_HAPTIC_SCENE_ACTION)) {
                rawHaptic(CouiHapticEffect.Switch)
            }
        }
    }
    val keyboardController = androidx.compose.ui.platform.LocalSoftwareKeyboardController.current
    val inputFocusRequester = remember { androidx.compose.ui.focus.FocusRequester() }
    val fieldInteraction = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
    val emojiCatalog = rememberCommentEmojiCatalog(active = visible)
    var showEmojiPicker by remember(visible) { mutableStateOf(false) }
    var activeTarget by remember(resolved) { mutableStateOf(resolved.primary) }
    var draft by remember(activeTarget.album, activeTarget.id) {
        val init = WikiPrefs.fixedComment(context, activeTarget.album).orEmpty()
        mutableStateOf(
            androidx.compose.ui.text.input.TextFieldValue(
                init,
                androidx.compose.ui.text.TextRange(init.length),
            ),
        )
    }
    val trimmedLen = draft.text.trim().length
    val overLimit = trimmedLen > MusicApiClient.MAX_COMMENT_LENGTH
    val typeLabel = stringResource(
        if (activeTarget.album) R.string.comment_title_album else R.string.comment_title_song,
    )
    val displayTargetName = activeTarget.name.trim().ifEmpty { typeLabel }

    val blur = panelBlur(MaterialBlurDefaults::bottomSheet)

    val wideConfirm = com.auramusic.wiki.classic.coui.couiUseTwoPaneSheet()
    val confirmSheetW = if (wideConfirm) {
        minOf(780.dp, com.auramusic.wiki.classic.coui.couiTwoPaneSheetMaxWidth())
    } else {
        com.auramusic.wiki.classic.coui.couiResponsiveSheetMaxWidth()
    }
    OverlayBottomSheet(
        show = visible,
        title = stringResource(R.string.comment_confirm_title),
        sheetMaxWidth = if (confirmSheetW != androidx.compose.ui.unit.Dp.Unspecified) confirmSheetW else 640.dp,
        showDragHandle = true,
        enablePullUp = false,
        backgroundModifier = blur?.backgroundModifier ?: Modifier,
        backgroundColor = blur?.backgroundColor ?: BottomSheetDefaults.backgroundColor(),
        materialStroke = blur != null,
        onDismissRequest = {
            focusManager.clearFocus()
            onDismissRequest(null)
        },
        onDismissFinished = onDismissFinished,
    ) {
        val confirmScroll = rememberScrollState()
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clearFocusOnBlankTap(focusManager)
                .couiSheetBottomInsetPadding()
                .padding(horizontal = 20.dp)
                .padding(bottom = 16.dp),
        ) {
            val confirmLeftForm: @Composable () -> Unit = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .couiSheetFadingEdges(confirmScroll)
                    .verticalScroll(confirmScroll),
            ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(colors.container4)
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                PagePill(
                    text = typeLabel,
                    accent = if (activeTarget.album) colors.azure else colors.primary,
                )
                Text(
                    text = displayTargetName,
                    style = COUITheme.textStyles.bodyM.copy(fontWeight = FontWeight.Medium),
                    color = colors.labelPrimary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
            }
            val canToggleAlt = resolved.alt != null && resolved.alt.id > 0L
            val hasMultiTracks = resolved.albumTracks.size > 1
            if (canToggleAlt || hasMultiTracks) {
                Spacer(Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    val switchText = when {
                        canToggleAlt -> stringResource(
                            if (activeTarget.album) R.string.comment_confirm_switch_song
                            else R.string.comment_confirm_switch_album,
                        )
                        activeTarget.album -> stringResource(
                            R.string.comment_confirm_pick_track,
                            resolved.albumTracks.size,
                        )
                        else -> stringResource(R.string.comment_confirm_switch_album)
                    }
                    PageActionButton(
                        text = switchText,
                        kind = PageActionKind.Tonal,
                        accent = colors.primary,
                        small = true,
                        onClick = {
                            haptic()
                            if (canToggleAlt) {
                                val altTarget = resolved.alt
                                activeTarget = if (activeTarget == resolved.primary) {
                                    altTarget
                                } else {
                                    resolved.primary
                                }
                            } else if (hasMultiTracks) {
                                if (!activeTarget.album) {
                                    activeTarget = resolved.primary
                                } else {
                                    CommentTargets.chooseTrackFromList(
                                        activity,
                                        resolved.albumTracks,
                                        resolved.primary.name,
                                    ) { picked ->
                                        if (picked != null) {
                                            activeTarget = picked
                                        }
                                    }
                                }
                            }
                        },
                    )
                }
            }
            Spacer(Modifier.height(10.dp))
            CouiEmojiRectTextField(
                value = draft,
                onValueChange = { draft = it },
                cloudCatalog = emojiCatalog.cloudCatalog,
                cornerRadius = 16.dp,
                label = stringResource(R.string.comment_confirm_content),
                isError = overLimit,
                minLines = if (showEmojiPicker) 2 else 3,
                maxLines = 5,
                suppressSoftKeyboard = showEmojiPicker,
                onRequestKeyboard = { showEmojiPicker = false },
                focusRequester = inputFocusRequester,
                interactionSource = fieldInteraction,
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(6.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = when {
                        overLimit -> "超出评论字数上限（$trimmedLen/${MusicApiClient.MAX_COMMENT_LENGTH}）"
                        trimmedLen == 0 -> stringResource(R.string.comment_fixed_not_set)
                        else -> "$trimmedLen/${MusicApiClient.MAX_COMMENT_LENGTH}"
                    },
                    style = COUITheme.textStyles.bodyXS,
                    color = if (overLimit) colors.error else colors.labelSecondary,
                    modifier = Modifier.weight(1f),
                )
                CouiEmojiToggleChip(
                    expanded = showEmojiPicker,
                    onClick = {
                        val next = !showEmojiPicker
                        if (next) keyboardController?.hide()
                        showEmojiPicker = next
                    },
                )
            }
            }
            }
            val confirmEmojiPanel: @Composable () -> Unit = {
            CouiCommentEmojiPicker(
                visible = showEmojiPicker,
                groups = emojiCatalog.groups,
                loadingCloud = emojiCatalog.loadingCloud,
                canBackspace = draft.text.isNotEmpty(),
                onPick = { entry ->
                    val res = CommentEmojiRegistry.insertEmojiToken(
                        draft.text,
                        draft.selection.min,
                        draft.selection.max,
                        entry.name,
                    )
                    draft = androidx.compose.ui.text.input.TextFieldValue(
                        res.text,
                        androidx.compose.ui.text.TextRange(res.cursor),
                    )
                    inputFocusRequester.requestFocus()
                },
                onBackspace = {
                    if (!draft.selection.collapsed) {
                        val start = draft.selection.min
                        val end = draft.selection.max
                        val nextText = draft.text.substring(0, start) + draft.text.substring(end)
                        draft = androidx.compose.ui.text.input.TextFieldValue(
                            nextText,
                            androidx.compose.ui.text.TextRange(start),
                        )
                    } else {
                        val res = CommentEmojiRegistry.deleteLastTokenOrChar(
                            draft.text,
                            draft.selection.start,
                            emojiCatalog.cloudCatalog,
                        )
                        draft = androidx.compose.ui.text.input.TextFieldValue(
                            res.text,
                            androidx.compose.ui.text.TextRange(res.cursor),
                        )
                    }
                    inputFocusRequester.requestFocus()
                },
            )
            }
            if (wideConfirm && showEmojiPicker) {
                Row(
                    modifier = Modifier.fillMaxWidth().weight(1f, fill = false),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.Top,
                ) {
                    Box(Modifier.weight(0.54f)) { confirmLeftForm() }
                    Box(Modifier.weight(0.46f)) { confirmEmojiPanel() }
                }
            } else {
                Box(Modifier.fillMaxWidth().weight(1f, fill = false)) { confirmLeftForm() }
                confirmEmojiPanel()
            }
            Spacer(Modifier.height(12.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                PageActionButton(
                    text = stringResource(R.string.action_cancel),
                    kind = PageActionKind.Neutral,
                    modifier = Modifier.weight(1f),
                    onClick = {
                        focusManager.clearFocus()
                        onDismissRequest(null)
                    },
                )
                PageActionButton(
                    text = stringResource(R.string.comment_confirm_send),
                    iconVector = com.auramusic.wiki.classic.coui.CouiSemanticIcons.Send,
                    kind = PageActionKind.Primary,
                    enabled = trimmedLen in 1..MusicApiClient.MAX_COMMENT_LENGTH,
                    modifier = Modifier.weight(1.4f),
                    onClick = {
                        haptic()
                        focusManager.clearFocus()
                        onConfirm(
                            activeTarget.album,
                            activeTarget.id,
                            activeTarget.name,
                            draft.text.trim(),
                        )
                    },
                )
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
    val updateSheetW = com.auramusic.wiki.classic.coui.couiResponsiveSheetMaxWidth()
    OverlayBottomSheet(
        show = visible,
        title = updateTitle,
        sheetMaxWidth = if (updateSheetW != androidx.compose.ui.unit.Dp.Unspecified) updateSheetW else 640.dp,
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
                .couiSheetBottomInsetPadding()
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
                    .weight(1f, fill = false)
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
                iconVector = when {
                    downloading -> com.auramusic.wiki.classic.coui.CouiSemanticIcons.Close
                    failedOnce -> com.auramusic.wiki.classic.coui.CouiSemanticIcons.Refresh
                    else -> com.auramusic.wiki.classic.coui.CouiSemanticIcons.Update
                },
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
