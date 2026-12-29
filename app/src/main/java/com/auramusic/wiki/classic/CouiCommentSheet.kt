package com.auramusic.wiki.classic

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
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
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.auramusic.wiki.classic.coui.CouiBottomSheet
import com.auramusic.wiki.classic.coui.CouiCornerDotsIndicator
import com.auramusic.wiki.classic.coui.CouiCoverThumb
import com.auramusic.wiki.classic.coui.CouiSemanticIcons
import com.auramusic.wiki.classic.coui.clearFocusOnBlankTap
import com.auramusic.wiki.classic.coui.couiSheetBottomInsetPadding
import com.auramusic.wiki.classic.coui.couiSheetFadingEdges
import io.github.suqi8.coui.kmp.basic.HorizontalDivider
import io.github.suqi8.coui.kmp.basic.Icon
import io.github.suqi8.coui.kmp.basic.Text
import io.github.suqi8.coui.kmp.basic.preciseClickAnchor
import io.github.suqi8.coui.kmp.icon.COUIIcons
import io.github.suqi8.coui.kmp.icon.extended.Community
import io.github.suqi8.coui.kmp.layout.BottomSheetDefaults
import io.github.suqi8.coui.kmp.layout.DialogButtonBar
import io.github.suqi8.coui.kmp.layout.DialogButtonBarAction
import io.github.suqi8.coui.kmp.layout.DialogDefaults
import io.github.suqi8.coui.kmp.overlay.OverlayDialog
import io.github.suqi8.coui.kmp.theme.COUITheme
import io.github.suqi8.coui.kmp.utils.CouiHapticEffect
import io.github.suqi8.coui.kmp.utils.rememberCouiHaptic
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal data class CommentRequest(
    val isAlbum: Boolean,
    val targetId: Long,
    val targetName: String,
    /** 可选的另一个评论目标（专辑预览或单曲专辑进入时同时携带单曲与专辑目标，支持一键切换）。 */
    val altIsAlbum: Boolean? = null,
    val altTargetId: Long = 0L,
    val altTargetName: String = "",
    /** 多曲专辑进入时携带的完整曲目列表，供抽屉顶栏一键切换任意单曲评论。 */
    val albumTracks: List<MusicApiClient.TrackInfo> = emptyList(),
)

private class FloorState {
    var expanded by mutableStateOf(false)
    var loading by mutableStateOf(false)
    var loadedOnce by mutableStateOf(false)
    var hasMore by mutableStateOf(false)
    var nextTime by mutableStateOf(0L)
    var error by mutableStateOf<String?>(null)
    val items = mutableStateListOf<MusicApiClient.Comment>()
}

/**
 * COUI 17 评论抽屉（全面升级版）：
 * - 复用共享 `MusicApiClient`（推荐/最热/最新排序、发评、回复、点赞、删除本人评论、楼层回复查看）；
 * - 支持单曲 ↔ 所属专辑切换及多曲专辑一键切单曲（走原生 COUI 选项抽屉）；
 * - 发挥 COUI 与 Compose 动效特性：复合点赞弹簧微弹 + 放射脉冲环 + 数字垂直翻滚、
 *   列表 `animateItem` 弹簧增删、回复/横幅弹簧展开、楼层回复平滑展开收起、头像与一键填入模板。
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun CouiCommentSheet(
    request: CommentRequest,
    show: Boolean,
    onDismiss: () -> Unit,
    @Suppress("UNUSED_PARAMETER") onShowMessage: (String) -> Unit,
) {
    val context = LocalContext.current
    val activity = context as? Activity
    val focusManager = LocalFocusManager.current
    val scope = rememberCoroutineScope()
    val colors = COUITheme.colorScheme
    val rawHaptic = rememberCouiHaptic()
    val currentUid = remember(show) { SessionManager.userId(context) }

    fun fireHaptic(sceneKey: String = WikiPrefs.KEY_HAPTIC_SCENE_ACTION, effect: CouiHapticEffect = CouiHapticEffect.Switch) {
        if (HapticsManager.sceneEnabled(context, sceneKey)) {
            rawHaptic(effect)
        }
    }

    var activeIsAlbum by remember(request, show) { mutableStateOf(request.isAlbum) }
    var activeTargetId by remember(request, show) { mutableStateOf(request.targetId) }
    var activeTargetName by remember(request, show) { mutableStateOf(request.targetName) }
    var showTargetPopup by remember(request, show) { mutableStateOf(false) }

    // 备选目标：单曲进入时后台解析所属专辑；多曲专辑切换到某单曲后始终保留原专辑以便一键切回
    var resolvedAltId by remember(request, show) { mutableStateOf(request.altTargetId) }
    var resolvedAltName by remember(request, show) { mutableStateOf(request.altTargetName) }
    var resolvedAltIsAlbum by remember(request, show) { mutableStateOf(request.altIsAlbum) }

    LaunchedEffect(show, request) {
        if (show && !request.isAlbum && request.altTargetId <= 0L && request.targetId > 0L) {
            val detail = withContext(Dispatchers.IO) {
                try {
                    MusicApiClient.fetchSongDetail(context, request.targetId, Http.CancelToken())
                } catch (_: Exception) {
                    null
                }
            }
            if (detail != null && detail.albumId > 0L) {
                resolvedAltId = detail.albumId
                resolvedAltName = detail.albumName
                resolvedAltIsAlbum = true
            }
        }
    }

    val hasAltTarget = resolvedAltIsAlbum != null && resolvedAltId > 0L
    val hasMultiAlbumTracks = request.albumTracks.size > 1
    val canSwitchTarget = hasAltTarget || hasMultiAlbumTracks

    val threadId = remember(activeIsAlbum, activeTargetId) {
        if (activeIsAlbum) {
            MusicApiClient.albumThreadId(activeTargetId)
        } else {
            MusicApiClient.songThreadId(activeTargetId)
        }
    }
    var activeSort by remember(threadId, show) { mutableStateOf(MusicApiClient.CommentSort.RECOMMEND) }
    val cancelToken = remember(threadId, activeSort, show) { Http.CancelToken() }
    val comments = remember(threadId, activeSort) { mutableStateListOf<MusicApiClient.Comment>() }
    val likedOverrides = remember(threadId) { mutableStateMapOf<Long, Boolean>() }
    val likeCountOverrides = remember(threadId) { mutableStateMapOf<Long, Long>() }
    val likingIds = remember(threadId) { mutableStateMapOf<Long, Boolean>() }
    val floorStates = remember(threadId) { mutableStateMapOf<Long, FloorState>() }
    var total by remember(threadId) { mutableIntStateOf(0) }
    var pageNo by remember(threadId, activeSort) { mutableIntStateOf(1) }
    var cursor by remember(threadId, activeSort) { mutableStateOf("") }
    var hasMore by remember(threadId, activeSort) { mutableStateOf(false) }
    var loading by remember(threadId, activeSort) { mutableStateOf(false) }
    var sending by remember(threadId) { mutableStateOf(false) }
    var deletingComment by remember(threadId, show) { mutableStateOf<MusicApiClient.Comment?>(null) }
    var deletingBusy by remember(threadId) { mutableStateOf(false) }
    var errorText by remember(threadId, activeSort) { mutableStateOf<String?>(null) }
    val fixedComment = remember(activeIsAlbum, show) {
        WikiPrefs.fixedComment(context, activeIsAlbum).trim()
    }
    var inputValue by remember(threadId, show) {
        mutableStateOf(TextFieldValue(fixedComment, TextRange(fixedComment.length)))
    }
    var showEmojiPicker by remember(threadId, show) { mutableStateOf(false) }
    val emojiCatalog = rememberCommentEmojiCatalog(active = show)
    val inputInteraction = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
    val inputFocusRequester = remember { FocusRequester() }
    val keyboardController = LocalSoftwareKeyboardController.current
    var replyingTo by remember(threadId, show) { mutableStateOf<MusicApiClient.Comment?>(null) }
    var cooldownTick by remember { mutableIntStateOf(0) }
    // 抽屉内联状态/错误提示横幅（OverlayBottomSheet 位于宿主 SnackbarHost 之上，必须内联展示才不被遮挡）
    var bannerText by remember(threadId, show) { mutableStateOf<String?>(null) }
    var bannerIsError by remember(threadId, show) { mutableStateOf(false) }
    var bannerShowFallback by remember(threadId, show) { mutableStateOf(false) }
    var bannerShowLogin by remember(threadId, show) { mutableStateOf(false) }
    var isLoggedIn by remember(threadId, show) { mutableStateOf(WikiPrefs.hasCookie(context)) }
    val lifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, show) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (event == androidx.lifecycle.Lifecycle.Event.ON_RESUME) {
                val nowLoggedIn = WikiPrefs.hasCookie(context)
                isLoggedIn = nowLoggedIn
                if (nowLoggedIn && bannerShowLogin) {
                    bannerText = null
                    bannerShowLogin = false
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    fun openLoginFlow() {
        val intent = Intent(context, LoginActivity::class.java)
        if (context !is Activity) {
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
    }

    fun showSheetBanner(
        message: String,
        isError: Boolean,
        riskFallback: Boolean = false,
        needLogin: Boolean = false,
    ) {
        bannerText = message
        bannerIsError = isError
        bannerShowFallback = isError && riskFallback
        bannerShowLogin = isError && needLogin
    }

    fun copyCommentText(text: String): Boolean {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return false
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return false
        cm.setPrimaryClip(ClipData.newPlainText("comment", trimmed))
        return true
    }

    LaunchedEffect(bannerText, bannerIsError) {
        if (bannerText != null && !bannerIsError) {
            delay(4_000L)
            bannerText = null
        }
    }

    DisposableEffect(show, threadId, activeSort) {
        onDispose { cancelToken.cancel() }
    }

    fun loadComments(reset: Boolean) {
        if (loading) return
        loading = true
        errorText = null
        val targetPageNo = if (reset) 1 else pageNo + 1
        val currentCursor = if (reset) "" else cursor
        if (reset) {
            comments.clear()
            hasMore = false
            pageNo = 1
            cursor = ""
        }
        val targetThread = threadId
        val targetSort = activeSort
        val reqToken = cancelToken
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                try {
                    Result.success(
                        MusicApiClient.fetchCommentsSorted(
                            context,
                            targetThread,
                            targetSort,
                            targetPageNo,
                            20,
                            currentCursor,
                            reqToken,
                        ),
                    )
                } catch (e: Exception) {
                    Result.failure(e)
                }
            }
            if (reqToken.isCancelled) return@launch
            loading = false
            result.onSuccess { page ->
                val existingIds = comments.mapTo(HashSet()) { it.commentId }
                page.items.forEach { item ->
                    if (item.commentId <= 0L || existingIds.add(item.commentId)) {
                        comments.add(item)
                    }
                }
                pageNo = targetPageNo
                cursor = page.cursor
                total = maxOf(page.total, comments.size)
                hasMore = page.hasMore && page.items.isNotEmpty() && comments.size < total
            }.onFailure { e ->
                val msg = e.message?.takeIf { it.isNotBlank() }
                    ?: context.getString(R.string.contrib_error_network)
                if (comments.isEmpty()) {
                    errorText = msg
                } else {
                    showSheetBanner(msg, isError = true)
                }
            }
        }
    }

    fun loadFloorReplies(parentId: Long, loadMore: Boolean) {
        val st = floorStates.getOrPut(parentId) { FloorState() }
        if (st.loading) return
        st.loading = true
        st.error = null
        val reqTime = if (loadMore) st.nextTime else 0L
        val targetThread = threadId
        val reqToken = cancelToken
        scope.launch {
            val res = withContext(Dispatchers.IO) {
                try {
                    Result.success(
                        MusicApiClient.fetchFloorComments(
                            context,
                            targetThread,
                            parentId,
                            10,
                            reqTime,
                            reqToken,
                        ),
                    )
                } catch (e: Exception) {
                    Result.failure(e)
                }
            }
            if (reqToken.isCancelled) return@launch
            st.loading = false
            st.loadedOnce = true
            res.onSuccess { page ->
                if (!loadMore) st.items.clear()
                val seen = st.items.mapTo(HashSet()) { it.commentId }
                page.items.forEach { c ->
                    if (c.commentId <= 0L || seen.add(c.commentId)) {
                        st.items.add(c)
                    }
                }
                st.hasMore = page.hasMore && page.items.isNotEmpty()
                st.nextTime = page.nextTime
            }.onFailure { err ->
                st.error = context.getString(
                    R.string.comment_floor_failed,
                    err.message?.takeIf { it.isNotBlank() } ?: context.getString(R.string.playlist_error),
                )
            }
        }
    }

    LaunchedEffect(show, threadId, activeSort) {
        if (show) {
            loadComments(reset = true)
        }
    }

    // 频率限制倒计时刷新
    LaunchedEffect(show, cooldownTick) {
        if (!show) return@LaunchedEffect
        val st = CommentRateLimiter.status(context)
        if (st.blocked()) {
            delay(1000L)
            cooldownTick++
        }
    }

    val typeTitle = stringResource(
        if (activeIsAlbum) R.string.comment_title_album else R.string.comment_title_song,
    )
    val sheetTitle = if (activeTargetName.isBlank()) {
        typeTitle
    } else {
        "$typeTitle · ${activeTargetName.trim()}"
    }
    val rateStatus = remember(cooldownTick, show) { CommentRateLimiter.status(context) }

    val useTwoPaneSheet = com.auramusic.wiki.classic.coui.couiUseTwoPaneSheet()
    val commentCompactLand = com.auramusic.wiki.classic.coui.isCompactLandscape()
    val commentSheetMaxW = if (useTwoPaneSheet) {
        com.auramusic.wiki.classic.coui.couiTwoPaneSheetMaxWidth()
    } else {
        com.auramusic.wiki.classic.coui.couiResponsiveSheetMaxWidth()
    }
    CouiBottomSheet(
        show = show,
        title = sheetTitle,
        sheetMaxWidth = commentSheetMaxW,
        showInMaxHeight = false,
        showDragHandle = true,
        enablePullUp = false,
        backgroundColor = BottomSheetDefaults.backgroundColor(),
        onDismissRequest = {
            focusManager.clearFocus()
            onDismiss()
        },
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clearFocusOnBlankTap(focusManager)
                .couiSheetBottomInsetPadding()
                .padding(bottom = 16.dp),
        ) {
            // 顶栏元信息：目标切换胶囊 + 评论总数 + 刷新 + 浏览器兜底
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (canSwitchTarget) {
                    val albumBaseName = when {
                        request.isAlbum -> request.targetName
                        resolvedAltIsAlbum == true -> resolvedAltName
                        else -> ""
                    }
                    val albumBaseId = when {
                        request.isAlbum -> request.targetId
                        resolvedAltIsAlbum == true -> resolvedAltId
                        else -> 0L
                    }
                    val targetClickState = io.github.suqi8.coui.kmp.basic.rememberPreciseClickState()
                    Box {
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .background(colors.primary.copy(alpha = if (colors.isDark) 0.22f else 0.12f))
                                .preciseClickAnchor(targetClickState)
                                .clickable {
                                    fireHaptic(WikiPrefs.KEY_HAPTIC_SCENE_NAV)
                                    focusManager.clearFocus()
                                    if (hasMultiAlbumTracks && activeIsAlbum && !hasAltTarget && activity != null) {
                                        CommentTargets.chooseTrackFromList(
                                            activity,
                                            request.albumTracks,
                                            albumBaseName.ifBlank { activeTargetName },
                                        ) { picked ->
                                            if (picked != null) {
                                                activeIsAlbum = false
                                                activeTargetId = picked.id
                                                activeTargetName = picked.name
                                            }
                                        }
                                    } else {
                                        showTargetPopup = true
                                    }
                                }
                                .padding(horizontal = 10.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                imageVector = if (activeIsAlbum) CouiSemanticIcons.Album else CouiSemanticIcons.Song,
                                contentDescription = null,
                                tint = colors.primary,
                                modifier = Modifier.size(14.dp),
                            )
                            Spacer(Modifier.width(5.dp))
                            Text(
                                text = if (hasMultiAlbumTracks && activeIsAlbum && !hasAltTarget) {
                                    stringResource(R.string.comment_switch_track)
                                } else {
                                    typeTitle
                                },
                                style = COUITheme.textStyles.bodyXS.copy(fontWeight = FontWeight.Medium),
                                color = colors.primary,
                            )
                            Spacer(Modifier.width(2.dp))
                            com.auramusic.wiki.classic.coui.CouiMorphExpandIcon(
                                expanded = showTargetPopup,
                                tint = colors.primary,
                                size = 14.dp,
                            )
                        }
                        val popupOptions = remember(
                            hasMultiAlbumTracks,
                            hasAltTarget,
                            request.isAlbum,
                            request.targetName,
                            resolvedAltIsAlbum,
                            resolvedAltName,
                            albumBaseName,
                        ) {
                            if (hasMultiAlbumTracks) {
                                val albumLabel = context.getString(R.string.comment_title_album)
                                listOf(
                                    if (albumBaseName.isBlank()) albumLabel else "$albumLabel · ${albumBaseName.trim()}",
                                    context.getString(R.string.comment_switch_track),
                                )
                            } else {
                                val primaryLabel = context.getString(
                                    if (request.isAlbum) R.string.comment_title_album else R.string.comment_title_song,
                                )
                                val altLabel = context.getString(
                                    if (resolvedAltIsAlbum == true) R.string.comment_title_album else R.string.comment_title_song,
                                )
                                listOf(
                                    if (request.targetName.isBlank()) primaryLabel else "$primaryLabel · ${request.targetName.trim()}",
                                    if (resolvedAltName.isBlank()) altLabel else "$altLabel · ${resolvedAltName.trim()}",
                                )
                            }
                        }
                        io.github.suqi8.coui.kmp.overlay.OverlayListPopup(
                            show = showTargetPopup,
                            popupPositionProvider = io.github.suqi8.coui.kmp.basic.ListPopupDefaults.ContextMenuPositionProvider,
                            preciseClickState = targetClickState,
                            onDismissRequest = { showTargetPopup = false },
                        ) {
                            io.github.suqi8.coui.kmp.basic.ListPopupColumn {
                                popupOptions.forEachIndexed { idx, label ->
                                    val selectedOption = if (hasMultiAlbumTracks) {
                                        (idx == 0 && activeIsAlbum) || (idx == 1 && !activeIsAlbum)
                                    } else {
                                        val isPrimaryNow = activeIsAlbum == request.isAlbum && activeTargetId == request.targetId
                                        (idx == 0 && isPrimaryNow) || (idx == 1 && !isPrimaryNow)
                                    }
                                    io.github.suqi8.coui.kmp.basic.DropdownImpl(
                                        text = label,
                                        optionSize = popupOptions.size,
                                        isSelected = selectedOption,
                                        index = idx,
                                        onSelectedIndexChange = { which ->
                                            showTargetPopup = false
                                            if (hasMultiAlbumTracks) {
                                                if (which == 0 && albumBaseId > 0L) {
                                                    activeIsAlbum = true
                                                    activeTargetId = albumBaseId
                                                    activeTargetName = albumBaseName
                                                } else if (which == 1 && activity != null) {
                                                    CommentTargets.chooseTrackFromList(
                                                        activity,
                                                        request.albumTracks,
                                                        albumBaseName.ifBlank { activeTargetName },
                                                    ) { picked ->
                                                        if (picked != null) {
                                                            activeIsAlbum = false
                                                            activeTargetId = picked.id
                                                            activeTargetName = picked.name
                                                        }
                                                    }
                                                }
                                            } else if (which == 0) {
                                                activeIsAlbum = request.isAlbum
                                                activeTargetId = request.targetId
                                                activeTargetName = request.targetName
                                            } else if (hasAltTarget) {
                                                activeIsAlbum = resolvedAltIsAlbum == true
                                                activeTargetId = resolvedAltId
                                                activeTargetName = resolvedAltName
                                            }
                                        },
                                    )
                                }
                            }
                        }
                    }
                }
                Text(
                    text = if (total > 0) stringResource(R.string.comment_total, total) else "",
                    style = COUITheme.textStyles.bodyS,
                    color = colors.labelSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Box(
                    modifier = Modifier
                        .size(30.dp)
                        .clip(CircleShape)
                        .clickable(enabled = !loading) {
                            fireHaptic(WikiPrefs.KEY_HAPTIC_SCENE_NAV)
                            loadComments(reset = true)
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = CouiSemanticIcons.Refresh,
                        contentDescription = stringResource(R.string.comment_refresh),
                        tint = if (loading) colors.disable else colors.labelSecondary,
                        modifier = Modifier.size(16.dp),
                    )
                }
                Text(
                    text = stringResource(R.string.comment_open_web),
                    style = COUITheme.textStyles.bodyS,
                    color = colors.primary,
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .clickable {
                            val url = if (activeIsAlbum) {
                                WikiLinks.albumUrl(activeTargetId)
                            } else {
                                WikiLinks.songUrl(activeTargetId)
                            }
                            WikiLinks.open(context, url)
                        }
                        .padding(horizontal = 6.dp, vertical = 4.dp),
                )
            }

            val sortRowContent: @Composable () -> Unit = {
            // 排序切换栏：推荐 / 最热 / 最新（平滑色彩过渡 + 触感反馈）
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val sorts = remember {
                    listOf(
                        MusicApiClient.CommentSort.RECOMMEND to R.string.comment_sort_recommend,
                        MusicApiClient.CommentSort.HOT to R.string.comment_sort_hot,
                        MusicApiClient.CommentSort.LATEST to R.string.comment_sort_latest,
                    )
                }
                sorts.forEach { (sortMode, labelRes) ->
                    val selected = activeSort == sortMode
                    val pillBg by animateColorAsState(
                        targetValue = if (selected) {
                            colors.primary.copy(alpha = if (colors.isDark) 0.24f else 0.14f)
                        } else {
                            colors.container4
                        },
                        animationSpec = tween(durationMillis = 180),
                        label = "commentSortBg",
                    )
                    val pillFg by animateColorAsState(
                        targetValue = if (selected) colors.primary else colors.labelSecondary,
                        animationSpec = tween(durationMillis = 180),
                        label = "commentSortFg",
                    )
                    Text(
                        text = stringResource(labelRes),
                        style = COUITheme.textStyles.bodyXS.copy(
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                        ),
                        color = pillFg,
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .background(pillBg)
                            .clickable {
                                if (activeSort != sortMode) {
                                    fireHaptic(WikiPrefs.KEY_HAPTIC_SCENE_NAV)
                                    activeSort = sortMode
                                }
                            }
                            .padding(horizontal = 11.dp, vertical = 5.dp),
                    )
                }
            }

            }

            val commentListContent: @Composable ColumnScope.(Boolean) -> Unit = { fullPane ->
            when {
                loading && comments.isEmpty() -> {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f, fill = false)
                            .padding(vertical = 20.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            CouiCornerDotsIndicator(
                                active = true,
                                state = com.auramusic.wiki.classic.coui.CouiDotsState.Reading,
                                size = 26.dp,
                            )
                            Spacer(Modifier.height(10.dp))
                            Text(
                                text = stringResource(R.string.comment_loading),
                                style = COUITheme.textStyles.bodyS,
                                color = colors.labelSecondary,
                            )
                        }
                    }
                }

                errorText != null && comments.isEmpty() -> {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f, fill = false)
                            .padding(vertical = 20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                    ) {
                        Text(
                            text = errorText.orEmpty(),
                            style = COUITheme.textStyles.bodyM,
                            color = colors.labelSecondary,
                        )
                        Spacer(Modifier.height(10.dp))
                        PageActionButton(
                            text = stringResource(R.string.sc_action_retry),
                            iconVector = CouiSemanticIcons.Refresh,
                            kind = PageActionKind.Tonal,
                            accent = colors.primary,
                            small = true,
                            onClick = { loadComments(reset = true) },
                        )
                    }
                }

                comments.isEmpty() -> {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f, fill = false)
                            .padding(vertical = 20.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = stringResource(R.string.comment_empty),
                            style = COUITheme.textStyles.bodyM,
                            color = colors.labelSecondary,
                        )
                    }
                }

                else -> {
                    val compactLand = com.auramusic.wiki.classic.coui.isCompactLandscape()
                    val commentListState = androidx.compose.foundation.lazy.rememberLazyListState()
                    LazyColumn(
                        state = commentListState,
                        modifier = Modifier
                            .fillMaxWidth()
                            .then(
                                if (fullPane) {
                                    Modifier.weight(1f)
                                } else {
                                    Modifier
                                        .weight(1f, fill = false)
                                        .heightIn(
                                            min = 0.dp,
                                            max = when {
                                                compactLand && showEmojiPicker -> 92.dp
                                                compactLand -> 148.dp
                                                showEmojiPicker -> 210.dp
                                                else -> 380.dp
                                            },
                                        )
                                },
                            )
                            .couiSheetFadingEdges(commentListState),
                        contentPadding = PaddingValues(
                            start = 20.dp,
                            end = 20.dp,
                            top = 4.dp,
                            bottom = 12.dp,
                        ),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        items(
                            items = comments,
                            key = { c ->
                                if (c.commentId > 0L) "cid_${c.commentId}"
                                else "local_${c.time}_${c.content.hashCode()}"
                            },
                        ) { comment ->
                            val cid = comment.commentId
                            val isLiked = likedOverrides[cid] ?: comment.liked
                            val likeCount = likeCountOverrides[cid] ?: comment.likedCount
                            val isBusyLike = likingIds[cid] == true
                            val isMine = comment.isMine(currentUid)
                            val floorState = floorStates[cid]
                            CommentItemCard(
                                comment = comment,
                                cloudCatalog = emojiCatalog.cloudCatalog,
                                isLiked = isLiked,
                                likeCount = likeCount,
                                isBusyLike = isBusyLike,
                                isMine = isMine,
                                floorState = floorState,
                                onCopy = { text ->
                                    if (copyCommentText(text)) {
                                        fireHaptic(WikiPrefs.KEY_HAPTIC_SCENE_NAV)
                                        showSheetBanner(context.getString(R.string.comment_copied), isError = false)
                                    }
                                },
                                onReply = { target ->
                                    fireHaptic(WikiPrefs.KEY_HAPTIC_SCENE_NAV)
                                    replyingTo = target
                                },
                                onDeleteRequest = { target ->
                                    fireHaptic(WikiPrefs.KEY_HAPTIC_SCENE_ACTION, CouiHapticEffect.EdgeShort)
                                    deletingComment = target
                                },
                                onToggleLike = {
                                    if (cid <= 0L || isBusyLike) return@CommentItemCard
                                    val targetLike = !isLiked
                                    fireHaptic(WikiPrefs.KEY_HAPTIC_SCENE_ACTION)
                                    likingIds[cid] = true
                                    scope.launch {
                                        val err = withContext(Dispatchers.IO) {
                                            try {
                                                MusicApiClient.likeComment(
                                                    context,
                                                    threadId,
                                                    cid,
                                                    targetLike,
                                                    Http.CancelToken(),
                                                )
                                                null
                                            } catch (e: Exception) {
                                                e.message?.takeIf { it.isNotBlank() }
                                                    ?: context.getString(R.string.playlist_error)
                                            }
                                        }
                                        likingIds.remove(cid)
                                        if (err == null) {
                                            likedOverrides[cid] = targetLike
                                            likeCountOverrides[cid] = (likeCount + if (targetLike) 1L else -1L).coerceAtLeast(0L)
                                        } else {
                                            showSheetBanner(
                                                context.getString(R.string.comment_like_failed, err),
                                                isError = true,
                                            )
                                        }
                                    }
                                },
                                onToggleFloor = {
                                    if (cid <= 0L) return@CommentItemCard
                                    fireHaptic(WikiPrefs.KEY_HAPTIC_SCENE_NAV)
                                    val st = floorStates.getOrPut(cid) { FloorState() }
                                    st.expanded = !st.expanded
                                    if (st.expanded && !st.loadedOnce) {
                                        loadFloorReplies(cid, loadMore = false)
                                    }
                                },
                                onLoadMoreFloor = {
                                    if (cid > 0L) loadFloorReplies(cid, loadMore = true)
                                },
                                modifier = Modifier.animateItem(
                                    fadeInSpec = tween(220),
                                    placementSpec = spring(dampingRatio = 0.86f, stiffness = 360f),
                                    fadeOutSpec = tween(160),
                                ),
                            )
                        }
                        if (hasMore) {
                            item(key = "load_more") {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(12.dp))
                                        .clickable(enabled = !loading) { loadComments(reset = false) }
                                        .padding(vertical = 10.dp),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Text(
                                        text = stringResource(
                                            if (loading) R.string.comment_loading_more else R.string.comment_load_more,
                                        ),
                                        style = COUITheme.textStyles.bodyS,
                                        color = colors.primary,
                                    )
                                }
                            }
                        }
                    }
                }
            }

            }

            val composerCompactLand = com.auramusic.wiki.classic.coui.isCompactLandscape()
            val composerScroll = rememberScrollState()
            val composerBodyContent: @Composable ColumnScope.(Boolean) -> Unit = { includeDivider ->
                if (includeDivider) {
                    Spacer(Modifier.height(8.dp))
                    HorizontalDivider(color = colors.divider)
                    Spacer(Modifier.height(10.dp))
                }

                AnimatedVisibility(
                    visible = replyingTo != null,
                    enter = expandVertically(spring(dampingRatio = 0.85f, stiffness = 400f)) + fadeIn(tween(180)),
                    exit = shrinkVertically(tween(160)) + fadeOut(tween(140)),
                ) {
                    val activeReply = replyingTo
                    if (activeReply != null) {
                        Column(Modifier.padding(bottom = 8.dp)) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(colors.primary.copy(alpha = if (colors.isDark) 0.16f else 0.10f))
                                    .padding(horizontal = 12.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(Modifier.weight(1f)) {
                                    Text(
                                        text = stringResource(
                                            R.string.comment_replying_to,
                                            activeReply.nickname.ifBlank { stringResource(R.string.unknown_creator) },
                                        ),
                                        style = COUITheme.textStyles.bodyXS.copy(fontWeight = FontWeight.Medium),
                                        color = colors.primary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    if (activeReply.content.isNotBlank()) {
                                        Text(
                                            text = activeReply.content,
                                            style = COUITheme.textStyles.bodyXS,
                                            color = colors.labelSecondary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                }
                                Text(
                                    text = stringResource(R.string.comment_reply_cancel),
                                    style = COUITheme.textStyles.bodyXS,
                                    color = colors.labelSecondary,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(6.dp))
                                        .clickable { replyingTo = null }
                                        .padding(horizontal = 6.dp, vertical = 2.dp),
                                )
                            }
                        }
                    }
                }

                AnimatedVisibility(
                    visible = !bannerText.isNullOrBlank(),
                    enter = expandVertically(spring(dampingRatio = 0.85f, stiffness = 400f)) + fadeIn(tween(180)),
                    exit = shrinkVertically(tween(160)) + fadeOut(tween(140)),
                ) {
                    val activeBanner = bannerText
                    if (!activeBanner.isNullOrBlank()) {
                        val bannerTint = if (bannerIsError) colors.error else colors.green
                        Column(Modifier.padding(bottom = 8.dp)) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(bannerTint.copy(alpha = if (colors.isDark) 0.18f else 0.10f))
                                    .padding(horizontal = 12.dp, vertical = 8.dp),
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.Top,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Text(
                                        text = activeBanner,
                                        style = COUITheme.textStyles.bodyXS,
                                        color = bannerTint,
                                        modifier = Modifier.weight(1f),
                                    )
                                    Text(
                                        text = "关闭",
                                        style = COUITheme.textStyles.bodyXS,
                                        color = colors.labelSecondary,
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(6.dp))
                                            .clickable {
                                                bannerText = null
                                                bannerShowFallback = false
                                                bannerShowLogin = false
                                            }
                                            .padding(horizontal = 6.dp, vertical = 2.dp),
                                    )
                                }
                                if (bannerShowLogin) {
                                    Spacer(Modifier.height(6.dp))
                                    Row(
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Text(
                                            text = stringResource(R.string.comment_go_login),
                                            style = COUITheme.textStyles.bodyXS,
                                            color = colors.primary,
                                            fontWeight = FontWeight.Medium,
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(8.dp))
                                                .background(colors.primary.copy(alpha = if (colors.isDark) 0.22f else 0.12f))
                                                .clickable { openLoginFlow() }
                                                .padding(horizontal = 10.dp, vertical = 4.dp),
                                        )
                                    }
                                }
                                if (bannerShowFallback) {
                                    Spacer(Modifier.height(6.dp))
                                    Row(
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Text(
                                            text = "复制文案",
                                            style = COUITheme.textStyles.bodyXS,
                                            color = colors.primary,
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(8.dp))
                                                .background(colors.primary.copy(alpha = if (colors.isDark) 0.22f else 0.12f))
                                                .clickable {
                                                    if (copyCommentText(inputValue.text)) {
                                                        showSheetBanner("已复制评论内容，可粘贴到网易云发布", isError = false)
                                                    }
                                                }
                                                .padding(horizontal = 10.dp, vertical = 4.dp),
                                        )
                                        Text(
                                            text = "复制并在浏览器打开",
                                            style = COUITheme.textStyles.bodyXS,
                                            color = colors.primary,
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(8.dp))
                                                .background(colors.primary.copy(alpha = if (colors.isDark) 0.22f else 0.12f))
                                                .clickable {
                                                    copyCommentText(inputValue.text)
                                                    val url = if (activeIsAlbum) {
                                                        WikiLinks.albumUrl(activeTargetId)
                                                    } else {
                                                        WikiLinks.songUrl(activeTargetId)
                                                    }
                                                    WikiLinks.open(context, url)
                                                }
                                                .padding(horizontal = 10.dp, vertical = 4.dp),
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                if (!isLoggedIn && !bannerShowLogin) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 8.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(colors.primary.copy(alpha = if (colors.isDark) 0.16f else 0.08f))
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = stringResource(R.string.comment_need_login),
                            style = COUITheme.textStyles.bodyXS,
                            color = colors.labelSecondary,
                            modifier = Modifier.weight(1f),
                        )
                        Text(
                            text = stringResource(R.string.comment_go_login),
                            style = COUITheme.textStyles.bodyXS,
                            color = colors.primary,
                            fontWeight = FontWeight.Medium,
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .background(colors.primary.copy(alpha = if (colors.isDark) 0.22f else 0.14f))
                                .clickable { openLoginFlow() }
                                .padding(horizontal = 10.dp, vertical = 4.dp),
                        )
                    }
                }
                val trimmedLen = inputValue.text.trim().length
                val overLimit = trimmedLen > MusicApiClient.MAX_COMMENT_LENGTH
                CouiEmojiRectTextField(
                    value = inputValue,
                    onValueChange = { inputValue = it },
                    cloudCatalog = emojiCatalog.cloudCatalog,
                    cornerRadius = 16.dp,
                    label = stringResource(R.string.comment_input_hint),
                    isError = overLimit,
                    minLines = 1,
                    maxLines = 4,
                    suppressSoftKeyboard = showEmojiPicker,
                    onRequestKeyboard = {
                        showEmojiPicker = false
                    },
                    focusRequester = inputFocusRequester,
                    interactionSource = inputInteraction,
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
                            rateStatus.blocked() -> CommentRateLimiter.message(context, rateStatus)
                            trimmedLen >= 100 -> "$trimmedLen/${MusicApiClient.MAX_COMMENT_LENGTH}"
                            fixedComment.isEmpty() -> stringResource(R.string.comment_fixed_not_set)
                            else -> stringResource(R.string.comment_fixed_ready)
                        },
                        style = COUITheme.textStyles.bodyXS,
                        color = if (overLimit) colors.error else colors.labelSecondary,
                        modifier = Modifier.weight(1f),
                    )
                    CouiEmojiToggleChip(
                        expanded = showEmojiPicker,
                        onClick = {
                            fireHaptic(WikiPrefs.KEY_HAPTIC_SCENE_NAV)
                            val next = !showEmojiPicker
                            if (next) {
                                keyboardController?.hide()
                            }
                            showEmojiPicker = next
                        },
                    )
                    if (fixedComment.isNotEmpty() && inputValue.text.trim() != fixedComment) {
                        Text(
                            text = stringResource(R.string.comment_fill_fixed),
                            style = COUITheme.textStyles.bodyXS.copy(fontWeight = FontWeight.Medium),
                            color = colors.primary,
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .background(colors.primary.copy(alpha = if (colors.isDark) 0.20f else 0.12f))
                                .clickable {
                                    fireHaptic(WikiPrefs.KEY_HAPTIC_SCENE_NAV)
                                    inputValue = TextFieldValue(fixedComment, TextRange(fixedComment.length))
                                }
                                .padding(horizontal = 8.dp, vertical = 4.dp),
                        )
                    }
                }
                CouiCommentEmojiPicker(
                    visible = showEmojiPicker,
                    groups = emojiCatalog.groups,
                    loadingCloud = emojiCatalog.loadingCloud,
                    canBackspace = inputValue.text.isNotEmpty(),
                    onPick = { entry ->
                        val res = CommentEmojiRegistry.insertEmojiToken(
                            inputValue.text,
                            inputValue.selection.min,
                            inputValue.selection.max,
                            entry.name,
                        )
                        inputValue = TextFieldValue(res.text, TextRange(res.cursor))
                        inputFocusRequester.requestFocus()
                    },
                    onBackspace = {
                        if (!inputValue.selection.collapsed) {
                            val start = inputValue.selection.min
                            val end = inputValue.selection.max
                            val nextText = inputValue.text.substring(0, start) + inputValue.text.substring(end)
                            inputValue = TextFieldValue(nextText, TextRange(start))
                        } else {
                            val res = CommentEmojiRegistry.deleteLastTokenOrChar(
                                inputValue.text,
                                inputValue.selection.start,
                                emojiCatalog.cloudCatalog,
                            )
                            inputValue = TextFieldValue(res.text, TextRange(res.cursor))
                        }
                        inputFocusRequester.requestFocus()
                    },
                )
                Spacer(Modifier.height(10.dp))
                PageActionButton(
                    text = stringResource(
                        if (sending) R.string.comment_sending else R.string.comment_send,
                    ),
                    iconVector = CouiSemanticIcons.Send,
                    kind = PageActionKind.Primary,
                    enabled = !sending && trimmedLen in 1..MusicApiClient.MAX_COMMENT_LENGTH && !rateStatus.blocked(),
                    modifier = Modifier.fillMaxWidth(),
                    onClick = {
                        val content = inputValue.text.trim()
                        if (content.isEmpty()) return@PageActionButton
                        if (!WikiPrefs.hasCookie(context)) {
                            isLoggedIn = false
                            showSheetBanner(
                                context.getString(R.string.comment_need_login),
                                isError = true,
                                needLogin = true,
                            )
                            return@PageActionButton
                        }
                        focusManager.clearFocus()
                        showEmojiPicker = false
                        bannerText = null
                        bannerShowFallback = false
                        bannerShowLogin = false
                        sending = true
                        val replyTarget = replyingTo
                        scope.launch {
                            val res = withContext(Dispatchers.IO) {
                                try {
                                    val posted = if (replyTarget != null && replyTarget.commentId > 0L) {
                                        MusicApiClient.replyComment(
                                            context,
                                            threadId,
                                            replyTarget.commentId,
                                            content,
                                            cancelToken,
                                        )
                                    } else {
                                        MusicApiClient.postComment(context, threadId, content, cancelToken)
                                    }
                                    Result.success(posted)
                                } catch (e: Exception) {
                                    Result.failure(e)
                                }
                            }
                            sending = false
                            res.onSuccess { posted ->
                                CommentRateLimiter.onSent(context)
                                fireHaptic(WikiPrefs.KEY_HAPTIC_SCENE_ACTION)
                                inputValue = TextFieldValue("")
                                replyingTo = null
                                showSheetBanner(context.getString(R.string.comment_sent), isError = false)
                                cooldownTick++
                                if (posted != null) {
                                    val exists = posted.commentId > 0L && comments.any { it.commentId == posted.commentId }
                                    if (!exists) {
                                        comments.add(0, posted)
                                        total = maxOf(total + 1, comments.size)
                                    }
                                } else {
                                    loadComments(reset = true)
                                }
                            }.onFailure { e ->
                                val msg = e.message?.takeIf { it.isNotBlank() }
                                    ?: context.getString(R.string.contrib_error_network)
                                if (msg.contains("频繁")) CommentRateLimiter.onThrottled(context)
                                val isRisk250 = msg.contains("250") || msg.contains("风险") || msg.contains("拒绝")
                                val needLogin = MainShellBackPolicy.isLoginRequiredError(msg)
                                if (needLogin) isLoggedIn = false
                                showSheetBanner(msg, isError = true, riskFallback = isRisk250, needLogin = needLogin)
                                cooldownTick++
                            }
                        }
                    },
                )
            }

            if (useTwoPaneSheet) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(com.auramusic.wiki.classic.coui.couiTwoPaneSheetContentHeight(112.dp, 24.dp, 460.dp))
                        .padding(horizontal = 12.dp),
                ) {
                    Column(
                        modifier = Modifier
                            .weight(0.56f)
                            .fillMaxHeight(),
                    ) {
                        sortRowContent()
                        commentListContent(true)
                    }
                    Box(
                        modifier = Modifier
                            .fillMaxHeight()
                            .width(0.75.dp)
                            .background(colors.divider),
                    )
                    Column(
                        modifier = Modifier
                            .weight(0.44f)
                            .fillMaxHeight()
                            .verticalScroll(composerScroll)
                            .padding(start = 12.dp, end = 8.dp),
                    ) {
                        composerBodyContent(false)
                    }
                }
            } else {
                sortRowContent()
                commentListContent(false)
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .then(
                            if (composerCompactLand) {
                                Modifier
                                    .weight(1f, fill = false)
                                    .verticalScroll(composerScroll)
                            } else {
                                Modifier
                            },
                        )
                        .padding(horizontal = 20.dp),
                ) {
                    composerBodyContent(true)
                }
            }
        }

        // 删除本人评论二次确认弹窗（挂载在独立 ComponentDialog 抽屉内部，保证 100% 置顶可见可操作）
        OverlayDialog(
            show = deletingComment != null,
            title = stringResource(R.string.comment_delete_title),
            summary = stringResource(R.string.comment_delete_confirm),
            backgroundColor = DialogDefaults.backgroundColor(),
            onDismissRequest = { if (!deletingBusy) deletingComment = null },
            content = {
                DialogButtonBar(
                    negative = DialogButtonBarAction(
                        text = stringResource(R.string.action_cancel),
                        onClick = { if (!deletingBusy) deletingComment = null },
                    ),
                    positive = null,
                    neutral = DialogButtonBarAction(
                        text = stringResource(
                            if (deletingBusy) R.string.comment_deleting else R.string.comment_delete,
                        ),
                        onClick = {
                            val target = deletingComment ?: return@DialogButtonBarAction
                            if (deletingBusy || target.commentId <= 0L) return@DialogButtonBarAction
                            deletingBusy = true
                            scope.launch {
                                val err = withContext(Dispatchers.IO) {
                                    try {
                                        MusicApiClient.deleteComment(
                                            context,
                                            threadId,
                                            target.commentId,
                                            Http.CancelToken(),
                                        )
                                        null
                                    } catch (e: Exception) {
                                        e.message?.takeIf { it.isNotBlank() }
                                            ?: context.getString(R.string.playlist_error)
                                    }
                                }
                                deletingBusy = false
                                deletingComment = null
                                if (err == null) {
                                    fireHaptic(WikiPrefs.KEY_HAPTIC_SCENE_ACTION)
                                    comments.removeAll { it.commentId == target.commentId }
                                    floorStates.values.forEach { st ->
                                        st.items.removeAll { it.commentId == target.commentId }
                                    }
                                    total = (total - 1).coerceAtLeast(comments.size)
                                    showSheetBanner(context.getString(R.string.comment_deleted), isError = false)
                                } else {
                                    showSheetBanner(
                                        context.getString(R.string.comment_delete_failed, err),
                                        isError = true,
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

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun CommentItemCard(
    comment: MusicApiClient.Comment,
    cloudCatalog: Map<String, CommentEmojiRegistry.EmojiEntry>,
    isLiked: Boolean,
    likeCount: Long,
    isBusyLike: Boolean,
    isMine: Boolean,
    floorState: FloorState?,
    onCopy: (String) -> Unit,
    onReply: (MusicApiClient.Comment) -> Unit,
    onDeleteRequest: (MusicApiClient.Comment) -> Unit,
    onToggleLike: () -> Unit,
    onToggleFloor: () -> Unit,
    onLoadMoreFloor: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = COUITheme.colorScheme
    val cid = comment.commentId
    val metaLabel = remember(comment.timeStr, comment.time, comment.ipLocation) {
        val timePart = when {
            comment.timeStr.isNotBlank() -> comment.timeStr
            comment.time > 0L -> java.text.SimpleDateFormat(
                "yyyy-MM-dd HH:mm",
                java.util.Locale.getDefault(),
            ).format(java.util.Date(comment.time))
            else -> ""
        }
        listOf(timePart, comment.ipLocation)
            .filter { it.isNotBlank() }
            .joinToString(" · ")
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(colors.backgroundWithCard)
            .combinedClickable(
                onClick = {},
                onLongClick = { onCopy(comment.content) },
            )
            .padding(horizontal = 12.dp, vertical = 10.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (comment.avatarUrl.isNotBlank() && CoverLoader.canLoad(comment.avatarUrl)) {
                CouiCoverThumb(
                    url = comment.avatarUrl,
                    size = 28.dp,
                    corner = 14.dp,
                )
            } else {
                Box(
                    modifier = Modifier
                        .size(28.dp)
                        .clip(CircleShape)
                        .background(colors.container4),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = COUIIcons.Community,
                        contentDescription = null,
                        tint = colors.labelTertiary,
                        modifier = Modifier.size(16.dp),
                    )
                }
            }
            Column(Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    if (comment.hot) {
                        Text(
                            text = stringResource(R.string.comment_hot_badge),
                            style = COUITheme.textStyles.bodyXS,
                            color = colors.primary,
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .background(colors.primary.copy(alpha = if (colors.isDark) 0.22f else 0.12f))
                                .padding(horizontal = 5.dp, vertical = 1.dp),
                        )
                    }
                    if (isMine) {
                        Text(
                            text = stringResource(R.string.comment_mine_badge),
                            style = COUITheme.textStyles.bodyXS,
                            color = colors.green,
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .background(colors.green.copy(alpha = if (colors.isDark) 0.22f else 0.12f))
                                .padding(horizontal = 5.dp, vertical = 1.dp),
                        )
                    }
                    Text(
                        text = comment.nickname.ifBlank { stringResource(R.string.unknown_creator) },
                        style = COUITheme.textStyles.bodyS.copy(fontWeight = FontWeight.Medium),
                        color = colors.primary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                }
                if (metaLabel.isNotEmpty()) {
                    Text(
                        text = metaLabel,
                        style = COUITheme.textStyles.bodyXS,
                        color = colors.labelTertiary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }

        if (comment.replyToContent.isNotBlank()) {
            Spacer(Modifier.height(6.dp))
            val replyPrefix = if (comment.replyToNickname.isNotBlank()) {
                "@${comment.replyToNickname}："
            } else {
                ""
            }
            CouiEmojiText(
                plainText = comment.replyToContent,
                richContent = comment.replyToRichContent,
                cloudCatalog = cloudCatalog,
                prefix = replyPrefix,
                style = COUITheme.textStyles.bodyXS,
                color = colors.labelSecondary,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(colors.container4)
                    .padding(horizontal = 10.dp, vertical = 6.dp),
            )
        }

        Spacer(Modifier.height(6.dp))
        CouiEmojiText(
            plainText = comment.content,
            richContent = comment.richContent,
            cloudCatalog = cloudCatalog,
            style = COUITheme.textStyles.bodyM,
            color = colors.labelPrimary,
        )

        // 楼层回复展开区
        if (cid > 0L && comment.replyCount > 0) {
            val expanded = floorState?.expanded == true
            val chevronAngle by animateFloatAsState(
                targetValue = if (expanded) 180f else 0f,
                animationSpec = spring(dampingRatio = 0.80f, stiffness = 380f),
                label = "floorChevron",
            )
            Spacer(Modifier.height(6.dp))
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .background(colors.primary.copy(alpha = if (colors.isDark) 0.14f else 0.08f))
                    .clickable(onClick = onToggleFloor)
                    .padding(horizontal = 8.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                Text(
                    text = if (expanded) {
                        stringResource(R.string.comment_floor_collapse)
                    } else {
                        stringResource(R.string.comment_floor_expand, comment.replyCount)
                    },
                    style = COUITheme.textStyles.bodyXS.copy(fontWeight = FontWeight.Medium),
                    color = colors.primary,
                )
                Icon(
                    imageVector = CouiSemanticIcons.ExpandMore,
                    contentDescription = null,
                    tint = colors.primary,
                    modifier = Modifier
                        .size(14.dp)
                        .graphicsLayer { rotationZ = chevronAngle },
                )
            }
            AnimatedVisibility(
                visible = expanded,
                enter = expandVertically(spring(dampingRatio = 0.86f, stiffness = 360f)) + fadeIn(tween(180)),
                exit = shrinkVertically(tween(150)) + fadeOut(tween(130)),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 6.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(colors.container4)
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    val st = floorState
                    when {
                        st == null || (st.loading && st.items.isEmpty()) -> {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                CouiCornerDotsIndicator(active = true, size = 14.dp)
                                Text(
                                    text = stringResource(R.string.comment_floor_loading),
                                    style = COUITheme.textStyles.bodyXS,
                                    color = colors.labelSecondary,
                                )
                            }
                        }
                        st.error != null && st.items.isEmpty() -> {
                            Text(
                                text = st.error.orEmpty(),
                                style = COUITheme.textStyles.bodyXS,
                                color = colors.error,
                            )
                        }
                        st.items.isEmpty() -> {
                            Text(
                                text = stringResource(R.string.comment_floor_empty),
                                style = COUITheme.textStyles.bodyXS,
                                color = colors.labelSecondary,
                            )
                        }
                        else -> {
                            st.items.forEachIndexed { fIdx, floor ->
                                if (fIdx > 0) {
                                    HorizontalDivider(color = colors.divider.copy(alpha = 0.45f))
                                }
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(8.dp))
                                        .combinedClickable(
                                            onClick = { onReply(floor) },
                                            onLongClick = { onCopy(floor.content) },
                                        )
                                        .padding(vertical = 2.dp),
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    ) {
                                        Text(
                                            text = floor.nickname.ifBlank { stringResource(R.string.unknown_creator) },
                                            style = COUITheme.textStyles.bodyXS.copy(fontWeight = FontWeight.Medium),
                                            color = colors.primary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f, fill = false),
                                        )
                                        if (floor.timeStr.isNotBlank()) {
                                            Text(
                                                text = floor.timeStr,
                                                style = COUITheme.textStyles.bodyXS,
                                                color = colors.labelTertiary,
                                            )
                                        }
                                    }
                                    val floorPrefix = if (floor.replyToNickname.isNotBlank()) {
                                        "回复 @${floor.replyToNickname}："
                                    } else {
                                        ""
                                    }
                                    CouiEmojiText(
                                        plainText = floor.content,
                                        richContent = floor.richContent,
                                        cloudCatalog = cloudCatalog,
                                        prefix = floorPrefix,
                                        style = COUITheme.textStyles.bodyS,
                                        color = colors.labelPrimary,
                                    )
                                }
                            }
                            if (st.hasMore) {
                                Text(
                                    text = stringResource(
                                        if (st.loading) R.string.comment_loading_more
                                        else R.string.comment_floor_more,
                                    ),
                                    style = COUITheme.textStyles.bodyXS.copy(fontWeight = FontWeight.Medium),
                                    color = colors.primary,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(6.dp))
                                        .clickable(enabled = !st.loading, onClick = onLoadMoreFloor)
                                        .padding(vertical = 4.dp),
                                )
                            }
                        }
                    }
                }
            }
        }

        // 操作行：复制 / 回复 / 删除（本人） / 复合动效点赞
        Spacer(Modifier.height(6.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.End,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = stringResource(R.string.comment_copy),
                style = COUITheme.textStyles.bodyXS,
                color = colors.labelSecondary,
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .clickable { onCopy(comment.content) }
                    .padding(horizontal = 7.dp, vertical = 3.dp),
            )
            if (cid > 0L) {
                Spacer(Modifier.width(4.dp))
                Text(
                    text = stringResource(R.string.comment_reply),
                    style = COUITheme.textStyles.bodyXS,
                    color = colors.labelSecondary,
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .clickable { onReply(comment) }
                        .padding(horizontal = 7.dp, vertical = 3.dp),
                )
                if (isMine) {
                    Spacer(Modifier.width(4.dp))
                    Text(
                        text = stringResource(R.string.comment_delete),
                        style = COUITheme.textStyles.bodyXS,
                        color = colors.error,
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .clickable { onDeleteRequest(comment) }
                            .padding(horizontal = 7.dp, vertical = 3.dp),
                    )
                }
                Spacer(Modifier.width(6.dp))
                AnimatedCommentLikeButton(
                    isLiked = isLiked,
                    likeCount = likeCount,
                    enabled = !isBusyLike,
                    onClick = onToggleLike,
                )
            }
        }
    }
}

/**
 * COUI & Compose 复合点赞动效按钮：
 * - 点赞瞬间触发弹性微放回弹（1.0 → 1.34 → 0.92 → 1.0）+ 放射脉冲光环；
 * - 赞数使用 `AnimatedContent` 垂直翻滚过渡，配合平滑主色渐染。
 */
@Composable
private fun AnimatedCommentLikeButton(
    isLiked: Boolean,
    likeCount: Long,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val colors = COUITheme.colorScheme
    val tint by animateColorAsState(
        targetValue = if (isLiked) colors.primary else colors.labelSecondary,
        animationSpec = tween(durationMillis = 180),
        label = "commentLikeTint",
    )
    val iconScale = remember { Animatable(1f) }
    val ringProgress = remember { Animatable(0f) }
    var prevLiked by remember { mutableStateOf(isLiked) }

    LaunchedEffect(isLiked) {
        if (isLiked && !prevLiked) {
            launch {
                iconScale.snapTo(0.82f)
                iconScale.animateTo(1.34f, tween(durationMillis = 110, easing = FastOutSlowInEasing))
                iconScale.animateTo(
                    1f,
                    spring(
                        dampingRatio = Spring.DampingRatioMediumBouncy,
                        stiffness = Spring.StiffnessMedium,
                    ),
                )
            }
            launch {
                ringProgress.snapTo(0.01f)
                ringProgress.animateTo(1f, tween(durationMillis = 380, easing = FastOutSlowInEasing))
                ringProgress.snapTo(0f)
            }
        }
        prevLiked = isLiked
    }

    val likeLabel = when {
        likeCount > 0L -> stringResource(R.string.comment_likes, likeCount)
        isLiked -> stringResource(R.string.comment_liked)
        else -> stringResource(R.string.comment_like)
    }

    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .semantics { selected = isLiked }
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 6.dp, vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier.size(18.dp),
            contentAlignment = Alignment.Center,
        ) {
            val rp = ringProgress.value
            if (rp > 0.005f && rp < 0.995f) {
                Canvas(modifier = Modifier.size(18.dp)) {
                    val radius = (size.minDimension * 0.35f) + (size.minDimension * 0.45f * rp)
                    val alpha = (1f - rp).coerceIn(0f, 1f) * 0.65f
                    drawCircle(
                        color = colors.primary.copy(alpha = alpha),
                        radius = radius,
                        style = Stroke(width = (2.dp.toPx() * (1f - rp * 0.6f)).coerceAtLeast(0.5f)),
                    )
                }
            }
            Icon(
                painter = painterResource(R.drawable.ic_thumb_up),
                contentDescription = null,
                tint = tint,
                modifier = Modifier
                    .size(14.dp)
                    .graphicsLayer {
                        val s = iconScale.value
                        scaleX = s
                        scaleY = s
                    },
            )
        }
        Spacer(Modifier.width(3.dp))
        AnimatedContent(
            targetState = likeLabel,
            transitionSpec = {
                val upward = isLiked
                (slideInVertically(tween(170)) { if (upward) it / 2 else -it / 2 } + fadeIn(tween(150))) togetherWith
                    (slideOutVertically(tween(140)) { if (upward) -it / 2 else it / 2 } + fadeOut(tween(120)))
            },
            label = "commentLikeCountRoll",
        ) { label ->
            Text(
                text = label,
                style = COUITheme.textStyles.bodyXS.copy(
                    fontWeight = if (isLiked) FontWeight.Medium else FontWeight.Normal,
                ),
                color = tint,
            )
        }
    }
}
