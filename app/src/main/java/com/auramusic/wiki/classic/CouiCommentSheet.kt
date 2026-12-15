package com.auramusic.wiki.classic

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.auramusic.wiki.classic.coui.CouiCornerDotsIndicator
import com.auramusic.wiki.classic.coui.CouiBottomSheet
import com.auramusic.wiki.classic.coui.clearFocusOnBlankTap
import com.auramusic.wiki.classic.coui.couiSheetBottomInsetPadding
import com.auramusic.wiki.classic.coui.couiSheetFadingEdges
import io.github.suqi8.coui.kmp.basic.HorizontalDivider
import io.github.suqi8.coui.kmp.basic.Icon
import io.github.suqi8.coui.kmp.basic.preciseClickAnchor
import io.github.suqi8.coui.kmp.basic.Text
import io.github.suqi8.coui.kmp.basic.TextField
import io.github.suqi8.coui.kmp.basic.TextFieldMode
import io.github.suqi8.coui.kmp.layout.BottomSheetDefaults
import io.github.suqi8.coui.kmp.theme.COUITheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal data class CommentRequest(
    val isAlbum: Boolean,
    val targetId: Long,
    val targetName: String,
    /** 可选的另一个评论目标（专辑预览进入时同时携带单曲与专辑目标，支持在抽屉顶栏弹出菜单一键切换）。 */
    val altIsAlbum: Boolean? = null,
    val altTargetId: Long = 0L,
    val altTargetName: String = "",
)

/**
 * COUI 17 评论抽屉：复用原版 `MusicApiClient.fetchComments / postComment`、
 * `CommentRateLimiter`、`WikiPrefs.fixedComment` 与 `WikiLinks`，
 * 与原版 `CommentSheet` 保持 100% 业务一致，视觉统一为 COUI 模糊底部面板 + 多行输入框；
 * 当同时具备单曲与专辑两个目标时，在头部提供锚定式 COUI `OverlayListPopup` 弹出菜单，
 * 切换后实时更新 `threadId`（`R_SO_4_*` ↔ `R_AL_3_*`）、评论列表与固定评论预填内容。
 */
@Composable
internal fun CouiCommentSheet(
    request: CommentRequest,
    show: Boolean,
    onDismiss: () -> Unit,
    @Suppress("UNUSED_PARAMETER") onShowMessage: (String) -> Unit,
) {
    val context = LocalContext.current
    val focusManager = LocalFocusManager.current
    val scope = rememberCoroutineScope()
    val colors = COUITheme.colorScheme
    val rawHaptic = io.github.suqi8.coui.kmp.utils.rememberCouiHaptic()

    var useAltTarget by remember(request, show) { mutableStateOf(false) }
    var showTargetPopup by remember(request, show) { mutableStateOf(false) }
    // 从单曲贡献卡片直接进入评论时，后台自动解析该单曲所属真实专辑，支持在抽屉内无损切换单曲 ↔ 所属专辑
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
    val activeIsAlbum = if (useAltTarget && hasAltTarget) (resolvedAltIsAlbum == true) else request.isAlbum
    val activeTargetId = if (useAltTarget && hasAltTarget) resolvedAltId else request.targetId
    val activeTargetName = if (useAltTarget && hasAltTarget) resolvedAltName else request.targetName

    val threadId = remember(activeIsAlbum, activeTargetId) {
        if (activeIsAlbum) {
            MusicApiClient.albumThreadId(activeTargetId)
        } else {
            MusicApiClient.songThreadId(activeTargetId)
        }
    }
    val cancelToken = remember(threadId, show) { Http.CancelToken() }
    val comments = remember(threadId) { mutableStateListOf<MusicApiClient.Comment>() }
    val likedOverrides = remember(threadId) { mutableStateMapOf<Long, Boolean>() }
    val likeCountOverrides = remember(threadId) { mutableStateMapOf<Long, Long>() }
    val likingIds = remember(threadId) { mutableStateMapOf<Long, Boolean>() }
    var total by remember(threadId) { mutableIntStateOf(0) }
    var hasMore by remember(threadId) { mutableStateOf(false) }
    var loading by remember(threadId) { mutableStateOf(false) }
    var sending by remember(threadId) { mutableStateOf(false) }
    var errorText by remember(threadId) { mutableStateOf<String?>(null) }
    val fixedComment = remember(activeIsAlbum, show) {
        WikiPrefs.fixedComment(context, activeIsAlbum).trim()
    }
    var inputText by remember(threadId, show) { mutableStateOf(fixedComment) }
    var replyingTo by remember(threadId, show) { mutableStateOf<MusicApiClient.Comment?>(null) }
    var cooldownTick by remember { mutableIntStateOf(0) }
    // 抽屉内联状态/错误提示横幅（OverlayBottomSheet 位于宿主 SnackbarHost 之上，必须内联展示才不被遮挡）
    var bannerText by remember(threadId, show) { mutableStateOf<String?>(null) }
    var bannerIsError by remember(threadId, show) { mutableStateOf(false) }
    var bannerShowFallback by remember(threadId, show) { mutableStateOf(false) }

    fun showSheetBanner(message: String, isError: Boolean, riskFallback: Boolean = false) {
        bannerText = message
        bannerIsError = isError
        bannerShowFallback = isError && riskFallback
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

    DisposableEffect(show, threadId) {
        onDispose { cancelToken.cancel() }
    }

    fun loadComments(reset: Boolean) {
        if (loading) return
        loading = true
        errorText = null
        if (reset) {
            comments.clear()
            total = 0
            hasMore = false
        }
        val offset = if (reset) 0 else comments.size
        val targetThread = threadId
        val reqToken = cancelToken
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                try {
                    Result.success(MusicApiClient.fetchComments(context, targetThread, offset, 20, reqToken))
                } catch (e: Exception) {
                    Result.failure(e)
                }
            }
            if (reqToken.isCancelled) return@launch
            loading = false
            result.onSuccess { page ->
                comments.addAll(page.items)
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

    LaunchedEffect(show, threadId) {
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

    CouiBottomSheet(
        show = show,
        title = sheetTitle,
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
            val commentMetaBar: @Composable () -> Unit = {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp)
                        .padding(bottom = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                        if (hasAltTarget) {
                            val primaryLabel = stringResource(
                                if (request.isAlbum) R.string.comment_title_album else R.string.comment_title_song,
                            )
                            val altLabel = stringResource(
                                if (resolvedAltIsAlbum == true) R.string.comment_title_album else R.string.comment_title_song,
                            )
                            val popupOptions = remember(primaryLabel, altLabel, request.targetName, resolvedAltName) {
                                listOf(
                                    if (request.targetName.isBlank()) primaryLabel else "$primaryLabel · ${request.targetName.trim()}",
                                    if (resolvedAltName.isBlank()) altLabel else "$altLabel · ${resolvedAltName.trim()}",
                                )
                            }
                            val targetClickState = io.github.suqi8.coui.kmp.basic.rememberPreciseClickState()
                            Box {
                                Row(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(colors.primary.copy(alpha = if (colors.isDark) 0.24f else 0.14f))
                                        .preciseClickAnchor(targetClickState)
                                        .clickable {
                                            focusManager.clearFocus()
                                            showTargetPopup = true
                                        }
                                        .padding(horizontal = 10.dp, vertical = 5.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Icon(
                                        imageVector = if (activeIsAlbum) {
                                            com.auramusic.wiki.classic.coui.CouiSemanticIcons.Album
                                        } else {
                                            com.auramusic.wiki.classic.coui.CouiSemanticIcons.Song
                                        },
                                        contentDescription = null,
                                        tint = colors.primary,
                                        modifier = Modifier.size(14.dp),
                                    )
                                    Spacer(Modifier.width(5.dp))
                                    Text(
                                        text = typeTitle,
                                        style = COUITheme.textStyles.bodyXS,
                                        color = colors.primary,
                                    )
                                    Spacer(Modifier.width(2.dp))
                                    Icon(
                                        painter = painterResource(R.drawable.ic_expand_more),
                                        contentDescription = null,
                                        tint = colors.primary,
                                        modifier = Modifier.size(14.dp),
                                    )
                                }
                                io.github.suqi8.coui.kmp.overlay.OverlayListPopup(
                                    show = showTargetPopup,
                                    popupPositionProvider = io.github.suqi8.coui.kmp.basic.ListPopupDefaults.ContextMenuPositionProvider,
                                    preciseClickState = targetClickState,
                                    onDismissRequest = { showTargetPopup = false },
                                ) {
                                    io.github.suqi8.coui.kmp.basic.ListPopupColumn {
                                        popupOptions.forEachIndexed { idx, label ->
                                            io.github.suqi8.coui.kmp.basic.DropdownImpl(
                                                text = label,
                                                optionSize = popupOptions.size,
                                                isSelected = (idx == 1) == useAltTarget,
                                                index = idx,
                                                onSelectedIndexChange = { which ->
                                                    showTargetPopup = false
                                                    useAltTarget = (which == 1)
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
                            modifier = Modifier.weight(1f),
                        )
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
                }

            commentMetaBar()
            when {
                loading && comments.isEmpty() -> {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f, fill = false)
                            .heightIn(min = 120.dp, max = 280.dp),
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
                            .heightIn(min = 120.dp, max = 280.dp)
                            .padding(vertical = 12.dp),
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
                            iconVector = com.auramusic.wiki.classic.coui.CouiSemanticIcons.Refresh,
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
                            .heightIn(min = 120.dp, max = 280.dp),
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
                    val commentListState = androidx.compose.foundation.lazy.rememberLazyListState()
                    LazyColumn(
                        state = commentListState,
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f, fill = false)
                            .heightIn(min = 120.dp, max = 360.dp)
                            .couiSheetFadingEdges(commentListState),
                        contentPadding = PaddingValues(
                            start = 20.dp,
                            end = 20.dp,
                            top = 4.dp,
                            bottom = 12.dp,
                        ),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        itemsIndexed(
                            comments,
                            key = { idx, c -> "${c.commentId}#${c.nickname}#$idx#${c.content.hashCode()}" },
                        ) { _, comment ->
                            val cid = comment.commentId
                            val isLiked = likedOverrides[cid] ?: comment.liked
                            val likeCount = likeCountOverrides[cid] ?: comment.likedCount
                            val isBusyLike = likingIds[cid] == true
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(colors.backgroundWithCard)
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    if (comment.hot) {
                                        Text(
                                            text = stringResource(R.string.comment_hot_badge),
                                            style = COUITheme.textStyles.bodyXS,
                                            color = colors.primary,
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(6.dp))
                                                .background(colors.primary.copy(alpha = if (colors.isDark) 0.22f else 0.12f))
                                                .padding(horizontal = 6.dp, vertical = 1.dp),
                                        )
                                    }
                                    Text(
                                        text = comment.nickname.ifBlank { stringResource(R.string.unknown_creator) },
                                        style = COUITheme.textStyles.bodyS,
                                        color = colors.primary,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f),
                                    )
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
                                if (comment.replyToContent.isNotBlank()) {
                                    Spacer(Modifier.height(6.dp))
                                    val replyPrefix = if (comment.replyToNickname.isNotBlank()) {
                                        "@${comment.replyToNickname}："
                                    } else {
                                        ""
                                    }
                                    Text(
                                        text = replyPrefix + comment.replyToContent,
                                        style = COUITheme.textStyles.bodyXS,
                                        color = colors.labelSecondary,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(colors.container4)
                                            .padding(horizontal = 10.dp, vertical = 6.dp),
                                    )
                                }
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    text = comment.content,
                                    style = COUITheme.textStyles.bodyM,
                                    color = colors.labelPrimary,
                                )
                                if (cid > 0L) {
                                    Spacer(Modifier.height(6.dp))
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.End,
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Text(
                                            text = stringResource(R.string.comment_reply),
                                            style = COUITheme.textStyles.bodyXS,
                                            color = colors.labelSecondary,
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(8.dp))
                                                .clickable { replyingTo = comment }
                                                .padding(horizontal = 8.dp, vertical = 2.dp),
                                        )
                                        Spacer(Modifier.width(8.dp))
                                        val tint = if (isLiked) colors.primary else colors.labelSecondary
                                        val likeLabel = when {
                                            likeCount > 0L -> stringResource(R.string.comment_likes, likeCount)
                                            isLiked -> stringResource(R.string.comment_liked)
                                            else -> stringResource(R.string.comment_like)
                                        }
                                        Row(
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(8.dp))
                                                .clickable(enabled = !isBusyLike) {
                                                    val targetLike = !isLiked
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
                                                }
                                                .padding(horizontal = 6.dp, vertical = 2.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            Icon(
                                                painter = painterResource(R.drawable.ic_thumb_up),
                                                contentDescription = null,
                                                tint = tint,
                                                modifier = Modifier.size(14.dp),
                                            )
                                            Spacer(Modifier.width(4.dp))
                                            Text(
                                                text = likeLabel,
                                                style = COUITheme.textStyles.bodyXS,
                                                color = tint,
                                            )
                                        }
                                    }
                                }
                            }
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

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp),
            ) {
            Spacer(Modifier.height(8.dp))
            HorizontalDivider(color = colors.divider)
            Spacer(Modifier.height(10.dp))

            val activeReply = replyingTo
            if (activeReply != null) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(colors.primary.copy(alpha = if (colors.isDark) 0.16f else 0.10f))
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = stringResource(
                            R.string.comment_replying_to,
                            activeReply.nickname.ifBlank { stringResource(R.string.unknown_creator) },
                        ),
                        style = COUITheme.textStyles.bodyXS,
                        color = colors.primary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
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
                Spacer(Modifier.height(8.dp))
            }

            val activeBanner = bannerText
            if (!activeBanner.isNullOrBlank()) {
                val bannerTint = if (bannerIsError) colors.error else colors.green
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
                                }
                                .padding(horizontal = 6.dp, vertical = 2.dp),
                        )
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
                                        if (copyCommentText(inputText)) {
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
                                        copyCommentText(inputText)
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
                Spacer(Modifier.height(8.dp))
            }

            val trimmedLen = inputText.trim().length
            val overLimit = trimmedLen > MusicApiClient.MAX_COMMENT_LENGTH
            com.auramusic.wiki.classic.coui.CouiRectTextField(
                value = inputText,
                onValueChange = { inputText = it },
                cornerRadius = 16.dp,
                useLabelAsPlaceholder = false,
                label = stringResource(R.string.comment_input_hint),
                isError = overLimit,
                singleLine = false,
                maxLines = 4,
                minLines = 1,
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(4.dp))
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
            )
            Spacer(Modifier.height(10.dp))
            PageActionButton(
                text = stringResource(
                    if (sending) R.string.comment_sending else R.string.comment_send,
                ),
                iconVector = com.auramusic.wiki.classic.coui.CouiSemanticIcons.Send,
                kind = PageActionKind.Primary,
                enabled = !sending && trimmedLen in 1..MusicApiClient.MAX_COMMENT_LENGTH && !rateStatus.blocked(),
                modifier = Modifier.fillMaxWidth(),
                onClick = {
                    val content = inputText.trim()
                    if (content.isEmpty()) return@PageActionButton
                    if (!WikiPrefs.hasCookie(context)) {
                        showSheetBanner(context.getString(R.string.comment_need_login), isError = true)
                        return@PageActionButton
                    }
                    focusManager.clearFocus()
                    bannerText = null
                    bannerShowFallback = false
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
                            if (HapticsManager.sceneEnabled(context, WikiPrefs.KEY_HAPTIC_SCENE_ACTION)) {
                                rawHaptic(io.github.suqi8.coui.kmp.utils.CouiHapticEffect.Switch)
                            }
                            inputText = ""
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
                            showSheetBanner(msg, isError = true, riskFallback = isRisk250)
                            cooldownTick++
                        }
                    }
                },
            )
            }
        }
    }
}
