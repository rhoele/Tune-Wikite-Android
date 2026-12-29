package com.auramusic.wiki.classic

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.widget.Toast
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.auramusic.wiki.classic.coui.CouiCircleIconButton
import com.auramusic.wiki.classic.coui.CouiCoverThumb
import com.auramusic.wiki.classic.coui.CouiPageContentScope
import com.auramusic.wiki.classic.coui.couiPageScroll
import com.auramusic.wiki.classic.coui.couiSheetFadingEdges
import com.auramusic.wiki.classic.coui.panelBlur
import com.auramusic.wiki.classic.coui.rememberExtraBottomPadding
import io.github.suqi8.coui.kmp.basic.Button
import io.github.suqi8.coui.kmp.basic.ButtonDefaults
import io.github.suqi8.coui.kmp.basic.Card
import io.github.suqi8.coui.kmp.basic.CardDefaults
import io.github.suqi8.coui.kmp.basic.CardListGroup
import io.github.suqi8.coui.kmp.basic.Chip
import io.github.suqi8.coui.kmp.basic.DatePicker
import io.github.suqi8.coui.kmp.basic.DateValue
import io.github.suqi8.coui.kmp.basic.Icon
import io.github.suqi8.coui.kmp.basic.preciseClickAnchor
import io.github.suqi8.coui.kmp.basic.SnackbarHostState
import io.github.suqi8.coui.kmp.basic.Text
import io.github.suqi8.coui.kmp.basic.TextField
import io.github.suqi8.coui.kmp.basic.TextFieldMode
import io.github.suqi8.coui.kmp.blur.MaterialBlurDefaults
import io.github.suqi8.coui.kmp.icon.COUIIcons
import io.github.suqi8.coui.kmp.icon.extended.Add
import io.github.suqi8.coui.kmp.icon.extended.ChevronForward
import io.github.suqi8.coui.kmp.icon.extended.Close
import io.github.suqi8.coui.kmp.icon.extended.Ok
import io.github.suqi8.coui.kmp.layout.BottomSheetDefaults
import io.github.suqi8.coui.kmp.layout.DialogButtonBar
import com.auramusic.wiki.classic.coui.CouiRectTextField
import com.auramusic.wiki.classic.coui.CouiSmoothLinearProgress
import com.auramusic.wiki.classic.coui.clearFocusOnBlankTap
import com.auramusic.wiki.classic.coui.couiFieldBorderColor
import com.auramusic.wiki.classic.coui.couiFieldBorderWidth
import com.auramusic.wiki.classic.coui.couiOfficialTouchMotion
import io.github.suqi8.coui.kmp.layout.DialogButtonBarAction
import io.github.suqi8.coui.kmp.layout.DialogDefaults
import com.auramusic.wiki.classic.coui.CouiBottomSheet
import com.auramusic.wiki.classic.coui.couiSheetBottomInsetPadding
import io.github.suqi8.coui.kmp.overlay.OverlayDialog
import io.github.suqi8.coui.kmp.theme.COUITheme
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * COUI 专辑上传页：与原版 `AlbumUploadView` 共用 [AlbumUploadState]
 * （底层为 `AlbumDraft` / `NosUploader` / `NetEaseWikiClient` / `TransferStash`）。
 *
 * 页面顺序与字段位置严格对应原版：标题与说明 → 目标艺人 → 专辑图片 → 专辑信息
 * （名称 / 副标题 / 译名 / 类型 / 专辑艺人 / 发行公司 / 发行日期 / 语种 / 曲风 / 资料来源 / 说明 / 协议）
 * → 歌曲列表 → 提交。艺人选择保留原版的「头像结果列表 + 抽屉选择」形态。
 */
@Composable
internal fun CouiUploadPage(
    scope: CouiPageContentScope,
    state: AlbumUploadState,
    listState: LazyListState,
    snackbarHostState: SnackbarHostState,
    onPickCoverGallery: () -> Unit,
    onPickCoverStorage: () -> Unit,
    onPickAudio: () -> Unit,
    onPickFolder: () -> Unit,
    onReplaceAudio: () -> Unit,
    secondaryListState: LazyListState = rememberLazyListState(),
) {
    val context = LocalContext.current
    val focusManager = androidx.compose.ui.platform.LocalFocusManager.current
    LaunchedEffect(listState) {
        androidx.compose.runtime.snapshotFlow { listState.isScrollInProgress }.collect { scrolling ->
            if (scrolling) focusManager.clearFocus()
        }
    }
    var revision by remember { mutableIntStateOf(0) }
    DisposableEffect(state) {
        state.listener = { revision++ }
        onDispose { state.listener = null }
    }
    LaunchedEffect(Unit) {
        state.consumeTransferStash()
        state.loadStyleTags()
    }
    val ui = remember(revision) { UploadUi(state) }
    // 校验失败时把出错的区块滚进可视区（原版 showFieldError 会滚动并聚焦到出错字段）。
    // 注意：不能用 BringIntoViewRequester —— 目标区块在 LazyColumn 里尚未组合时请求无效，
    // 所以直接按固定 item 顺序滚动到对应下标（up_header 之后依次是 artist / cover / info）。
    LaunchedEffect(ui.invalidField) {
        val base = if (ui.bannerKind != 0) 1 else 0
        when (ui.invalidField) {
            AlbumUploadState.FIELD_TARGET -> listState.animateScrollToItem(base + 1)
            AlbumUploadState.FIELD_ALBUM_NAME,
            AlbumUploadState.FIELD_COMPANY,
            AlbumUploadState.FIELD_SOURCE,
            AlbumUploadState.FIELD_PUBLISH,
            -> listState.animateScrollToItem(base + 3)
        }
    }
    var keyword by remember { mutableStateOf("") }
    var showDate by remember { mutableStateOf(false) }
    var showTypePicker by remember { mutableStateOf(false) }
    var showCoverSourcePicker by remember { mutableStateOf(false) }
    var showAgreementDialog by remember { mutableStateOf(false) }
    val colors = COUITheme.colorScheme
    var languageExpanded by remember { mutableStateOf(false) }
    var tagExpanded by remember { mutableStateOf(false) }
    var editingSong by remember { mutableStateOf<AlbumDraft.Song?>(null) }
    var editSongSession by remember { mutableIntStateOf(0) }
    var dateValue by remember { mutableStateOf(dateValueOf(ui.publishTime)) }
    // 手动输入与日历选择共享同一份状态：任一侧修改都会同步另一侧
    var dateText by remember { mutableStateOf("") }
    // 提交成功后同步清空本地搜索词、展开态并滚回顶部（与原版 clearFormAfterSuccess 一致）
    LaunchedEffect(ui.submitResetToken) {
        if (ui.submitResetToken > 0) {
            keyword = ""
            dateText = ""
            languageExpanded = false
            tagExpanded = false
            listState.animateScrollToItem(0)
        }
    }

    // 艺人抽屉：同一个抽屉服务「专辑艺人」与「单曲艺人」，由 pickerAdd 决定选择结果写回哪里。
    var pickerAdd by remember { mutableStateOf<((AlbumDraft.Artist) -> Unit)?>(null) }
    var pickerSuggestions by remember { mutableStateOf<List<AlbumDraft.Artist>>(emptyList()) }

    val closePicker = {
        state.resetPicker()
        pickerAdd = null
        pickerSuggestions = emptyList()
    }

    // 原版目标艺人输入框是「边输入边搜索」：这里用同样的 320ms 防抖。
    // keyword 只代表输入框内容，与请求状态 / 结果 / 已选艺人是彼此分离的状态；
    // 清空输入会主动让在途请求失效（searchArtists("") 递增代次）。
    LaunchedEffect(keyword) {
        if (keyword.isBlank()) {
            state.searchArtists("")
            return@LaunchedEffect
        }
        delay(320)
        state.searchArtists(keyword)
    }

    val useTwoPane = com.auramusic.wiki.classic.coui.couiUseTwoPane()
    val useRail = com.auramusic.wiki.classic.coui.couiUseNavigationRail()
    val extraBottom = if (useRail) 20.dp else 96.dp
    val panePadding = rememberExtraBottomPadding(scope.contentPadding, extraBottom)

    val upLeftFormItems: LazyListScope.() -> Unit = {
        if (ui.bannerKind != 0) {
            item(key = "up_banner") {
                UploadBanner(
                    success = ui.bannerKind == 1,
                    title = ui.bannerTitle,
                    desc = ui.bannerDesc,
                    onClose = { state.dismissBanner() },
                )
            }
        }
        item(key = "up_header") {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 8.dp),
            ) {
                Text(
                    text = stringResource(R.string.au_title),
                    style = COUITheme.textStyles.headlineS,
                    color = COUITheme.colorScheme.labelPrimary,
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = stringResource(R.string.au_desc),
                    style = COUITheme.textStyles.bodyS,
                    color = COUITheme.colorScheme.labelTertiary,
                )
            }
        }

        item(key = "up_artist") {
            UploadSectionCard(
                title = stringResource(R.string.au_target_artist),
                iconVector = com.auramusic.wiki.classic.coui.CouiSemanticIcons.Contacts,
                accent = colors.primary,
            ) {
                // 与原版一致：边输入边搜索（上方 LaunchedEffect 已做防抖），不额外加搜索按钮
                CouiRectTextField(
                    value = keyword,
                    onValueChange = {
                        keyword = it
                        state.clearInvalid(AlbumUploadState.FIELD_TARGET)
                    },
                    cornerRadius = 16.dp,
                    useLabelAsPlaceholder = false,
                    isError = ui.invalidField == AlbumUploadState.FIELD_TARGET,
                    modifier = Modifier.fillMaxWidth(),
                    label = stringResource(R.string.au_target_artist_hint),
                    singleLine = true,
                    showClearButton = true,
                    leadingIcon = {
                        Icon(
                            imageVector = com.auramusic.wiki.classic.coui.CouiSemanticIcons.Search,
                            contentDescription = null,
                            tint = if (ui.invalidField == AlbumUploadState.FIELD_TARGET) {
                                colors.error
                            } else {
                                colors.labelTertiary
                            },
                            modifier = Modifier
                                .padding(start = 12.dp, end = 6.dp)
                                .size(18.dp),
                        )
                    },
                )
                val target = ui.targetArtist
                Spacer(Modifier.height(8.dp))
                // r40 #2：目标艺人已选态与推荐态平滑过渡，与专辑/单曲艺人动效完全一致
                AnimatedContent(
                    targetState = target != null,
                    transitionSpec = {
                        fadeIn(tween(180)) togetherWith fadeOut(tween(120))
                    },
                    label = "targetArtistSelection",
                ) { hasTarget ->
                    FlowRow(
                        modifier = Modifier
                            .fillMaxWidth()
                            .animateContentSize(spring(dampingRatio = 0.82f, stiffness = 400f)),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        if (hasTarget && target != null) {
                            // 已选艺人保留原版的「艺人图标 + 名称」，不是纯文本 Chip
                            ArtistPill(
                                artist = target,
                                closable = true,
                                onClick = { state.removeTargetArtist() },
                                onClose = { state.removeTargetArtist() },
                            )
                        } else if (ui.targetSuggestions.isNotEmpty()) {
                            ui.targetSuggestions.forEach { artist ->
                                key("target-s-${artist.id}-${artist.name}") {
                                    ArtistPill(
                                        artist = artist,
                                        closable = false,
                                        onClick = { state.useArtist(artist) },
                                        onClose = {},
                                    )
                                }
                            }
                        }
                    }
                }
                AnimatedVisibility(
                    visible = ui.artistSearching,
                    enter = fadeIn(tween(150)) + expandVertically(tween(180)),
                    exit = fadeOut(tween(120)) + shrinkVertically(tween(150)),
                ) {
                    Column {
                        Spacer(Modifier.height(8.dp))
                        CouiSmoothLinearProgress(progress = null)
                    }
                }
                val targetResultMode = when {
                    ui.artistSearching -> 0
                    ui.artistResults.isNotEmpty() -> 1
                    ui.artistSearched -> 2
                    else -> 0
                }
                AnimatedContent(
                    targetState = targetResultMode,
                    transitionSpec = {
                        fadeIn(tween(180)) togetherWith fadeOut(tween(120))
                    },
                    label = "targetArtistResults",
                ) { mode ->
                    when (mode) {
                        1 -> Column(
                            Modifier
                                .fillMaxWidth()
                                .padding(top = 8.dp)
                                .heightIn(max = 240.dp)
                                .verticalScroll(rememberScrollState()),
                        ) {
                            ui.artistResults.forEach { artist ->
                                key("target-r-${artist.id}-${artist.name}") {
                                    ArtistResultRow(
                                        artist = artist,
                                        selected = artist == target,
                                        onClick = {
                                            // 选中即写表单：清空输入、清空建议、取消在途请求；
                                            // keyword 置空只会触发一次「清除结果」，不会再次搜索。
                                            state.useArtist(artist)
                                            keyword = ""
                                        },
                                    )
                                }
                            }
                        }
                        2 -> Text(
                            text = stringResource(R.string.au_artist_search_empty),
                            style = COUITheme.textStyles.bodyS,
                            color = COUITheme.colorScheme.labelTertiary,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 12.dp),
                            textAlign = TextAlign.Center,
                        )
                        else -> Spacer(Modifier.height(0.dp))
                    }
                }
            }
        }

        item(key = "up_cover") {
            UploadSectionCard(
                title = stringResource(R.string.au_cover_title),
                desc = stringResource(R.string.au_cover_desc),
                iconVector = com.auramusic.wiki.classic.coui.CouiSemanticIcons.CoverPhotos,
                accent = colors.azure,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CoverPreview(
                        path = ui.coverSquareFile?.absolutePath.orEmpty(),
                        version = ui.coverVersion,
                    )
                    Spacer(Modifier.width(16.dp))
                    Column(Modifier.weight(1f)) {
                        // COUI 弹出菜单：锚定并跟踪真实点击位置弹出图库 / 本地存储来源
                        val coverClickState = io.github.suqi8.coui.kmp.basic.rememberPreciseClickState()
                        Box {
                            PageActionButton(
                                text = stringResource(
                                    if (ui.coverSquareFile != null) R.string.au_cover_change else R.string.au_cover_add,
                                ),
                                iconVector = com.auramusic.wiki.classic.coui.CouiSemanticIcons.CoverPhotos,
                                busy = ui.coverUploading,
                                busyState = com.auramusic.wiki.classic.coui.CouiDotsState.Uploading,
                                kind = PageActionKind.Tonal,
                                accent = colors.azure,
                                modifier = Modifier.preciseClickAnchor(coverClickState),
                                onClick = { showCoverSourcePicker = true },
                            )
                            io.github.suqi8.coui.kmp.overlay.OverlayListPopup(
                                show = showCoverSourcePicker,
                                popupPositionProvider = io.github.suqi8.coui.kmp.basic.ListPopupDefaults.ContextMenuPositionProvider,
                                preciseClickState = coverClickState,
                                onDismissRequest = { showCoverSourcePicker = false },
                            ) {
                                val galleryLabel = stringResource(R.string.au_cover_source_gallery)
                                val storageLabel = stringResource(R.string.au_cover_source_storage)
                                io.github.suqi8.coui.kmp.basic.ListPopupColumn {
                                    io.github.suqi8.coui.kmp.basic.DropdownImpl(
                                        text = galleryLabel,
                                        optionSize = 2,
                                        isSelected = false,
                                        index = 0,
                                        onSelectedIndexChange = {
                                            showCoverSourcePicker = false
                                            onPickCoverGallery()
                                        },
                                    )
                                    io.github.suqi8.coui.kmp.basic.DropdownImpl(
                                        text = storageLabel,
                                        optionSize = 2,
                                        isSelected = false,
                                        index = 1,
                                        onSelectedIndexChange = {
                                            showCoverSourcePicker = false
                                            onPickCoverStorage()
                                        },
                                    )
                                }
                            }
                        }
                        val coverState = when {
                            ui.coverUploading -> stringResource(R.string.au_cover_uploading) +
                                " ${ui.coverPercent}%"

                            ui.coverError.isNotEmpty() ->
                                stringResource(R.string.au_err_cover_failed, ui.coverError)

                            ui.coverUploaded -> stringResource(R.string.au_cover_uploaded)
                            else -> ""
                        }
                        if (ui.coverUploading) {
                            Spacer(Modifier.height(8.dp))
                            CouiSmoothLinearProgress(progress = ui.coverPercent / 100f)
                        }
                        if (coverState.isNotEmpty()) {
                            Spacer(Modifier.height(6.dp))
                            Text(
                                text = coverState,
                                style = COUITheme.textStyles.bodyS,
                                color = when {
                                    ui.coverError.isNotEmpty() -> colors.error
                                    ui.coverUploading -> colors.primary
                                    else -> colors.green
                                },
                            )
                        }
                        if (ui.coverError.isNotEmpty() && !ui.coverUploading && ui.coverSquareFile != null) {
                            Spacer(Modifier.height(8.dp))
                            PageActionButton(
                                text = stringResource(R.string.action_retry),
                                kind = PageActionKind.Tonal,
                                accent = colors.error,
                                onClick = { state.retryCoverUpload() },
                            )
                        }
                    }
                }
            }
        }

        item(key = "up_info") {
            UploadSectionCard(
                title = stringResource(R.string.au_album_info),
                iconVector = com.auramusic.wiki.classic.coui.CouiSemanticIcons.Album,
                accent = colors.violet,
            ) {
                CouiRectTextField(
                    value = state.albumName,
                    onValueChange = {
                        state.albumName = it
                        state.clearInvalid(AlbumUploadState.FIELD_ALBUM_NAME)
                    },
                    // 原版 `textInputStyle` = MD3 OutlinedBox：hint 是浮动标签，
                    // 空态显示在框内、聚焦或有内容时上浮到描边上。
                    cornerRadius = 16.dp,
                    useLabelAsPlaceholder = false,
                    isError = ui.invalidField == AlbumUploadState.FIELD_ALBUM_NAME,
                    modifier = Modifier.fillMaxWidth(),
                    label = stringResource(R.string.au_album_name),
                    singleLine = false,
                    maxLines = 3,
                    minLines = 1,
                )
                Spacer(Modifier.height(8.dp))
                if (useTwoPane) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.Top,
                    ) {
                        Column(Modifier.weight(1f)) {
                            CouiRectTextField(
                                value = state.subtitle,
                                onValueChange = { state.subtitle = it },
                                cornerRadius = 16.dp,
                                useLabelAsPlaceholder = false,
                                modifier = Modifier.fillMaxWidth(),
                                label = stringResource(R.string.au_album_subtitle),
                                singleLine = false,
                                maxLines = 3,
                                minLines = 1,
                            )
                            Spacer(Modifier.height(4.dp))
                            FieldHint(stringResource(R.string.au_album_subtitle_hint))
                        }
                        CouiRectTextField(
                            value = state.transName,
                            onValueChange = { state.transName = it },
                            cornerRadius = 16.dp,
                            useLabelAsPlaceholder = false,
                            modifier = Modifier.weight(1f),
                            label = stringResource(R.string.au_album_trans),
                            singleLine = false,
                            maxLines = 3,
                            minLines = 1,
                        )
                    }
                } else {
                    CouiRectTextField(
                        value = state.subtitle,
                        onValueChange = { state.subtitle = it },
                        cornerRadius = 16.dp,
                        useLabelAsPlaceholder = false,
                        modifier = Modifier.fillMaxWidth(),
                        label = stringResource(R.string.au_album_subtitle),
                        singleLine = false,
                        maxLines = 3,
                        minLines = 1,
                    )
                    Spacer(Modifier.height(4.dp))
                    FieldHint(stringResource(R.string.au_album_subtitle_hint))
                    Spacer(Modifier.height(8.dp))
                    CouiRectTextField(
                        value = state.transName,
                        onValueChange = { state.transName = it },
                        cornerRadius = 16.dp,
                        useLabelAsPlaceholder = false,
                        modifier = Modifier.fillMaxWidth(),
                        label = stringResource(R.string.au_album_trans),
                        singleLine = false,
                        maxLines = 3,
                        minLines = 1,
                    )
                }
                Spacer(Modifier.height(12.dp))
                // 专辑类型选择（r34 视觉一致性优化）：与同卡矩形文本框保持同亮度透明底、56dp 最小高与统一描边粗细
                val albumTypes = remember { AlbumDraft.ALBUM_TYPES.toList() }
                val typeClickState = io.github.suqi8.coui.kmp.basic.rememberPreciseClickState()
                val typeRowShape = RoundedCornerShape(16.dp)
                val typeRowBg by animateColorAsState(
                    targetValue = if (showTypePicker) {
                        colors.primary.copy(alpha = if (colors.isDark) 0.12f else 0.06f)
                    } else {
                        Color.Transparent
                    },
                    animationSpec = tween(durationMillis = 160),
                    label = "upTypeRowBg",
                )
                val typeBorderColor by animateColorAsState(
                    targetValue = couiFieldBorderColor(focused = showTypePicker),
                    animationSpec = tween(durationMillis = 160),
                    label = "upTypeRowBorder",
                )
                Box(Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 56.dp)
                            .clip(typeRowShape)
                            .background(typeRowBg)
                            .border(
                                width = couiFieldBorderWidth(focused = showTypePicker),
                                color = typeBorderColor,
                                shape = typeRowShape,
                            )
                            .preciseClickAnchor(typeClickState)
                            .clickable { showTypePicker = true }
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = stringResource(R.string.au_album_type),
                            style = COUITheme.textStyles.bodyL,
                            color = COUITheme.colorScheme.labelPrimary,
                            modifier = Modifier.weight(1f),
                        )
                        Text(
                            text = state.albumType,
                            style = COUITheme.textStyles.bodyM,
                            color = COUITheme.colorScheme.primary,
                        )
                        Spacer(Modifier.width(4.dp))
                        com.auramusic.wiki.classic.coui.CouiMorphExpandIcon(
                            expanded = showTypePicker,
                            tint = if (showTypePicker) colors.primary else colors.labelTertiary,
                            size = 20.dp,
                        )
                    }
                    io.github.suqi8.coui.kmp.overlay.OverlayListPopup(
                        show = showTypePicker,
                        popupPositionProvider = io.github.suqi8.coui.kmp.basic.ListPopupDefaults.ContextMenuPositionProvider,
                        preciseClickState = typeClickState,
                        onDismissRequest = { showTypePicker = false },
                    ) {
                        io.github.suqi8.coui.kmp.basic.ListPopupColumn {
                            albumTypes.forEachIndexed { index, typeLabel ->
                                io.github.suqi8.coui.kmp.basic.DropdownImpl(
                                    text = typeLabel,
                                    optionSize = albumTypes.size,
                                    isSelected = typeLabel == state.albumType,
                                    index = index,
                                    onSelectedIndexChange = {
                                        showTypePicker = false
                                        state.albumType = albumTypes[it]
                                    },
                                )
                            }
                        }
                    }
                }
                Spacer(Modifier.height(8.dp))
                FieldLabel(stringResource(R.string.au_album_artists))
                Spacer(Modifier.height(6.dp))
                FlowRow(
                    modifier = Modifier
                        .fillMaxWidth()
                        .animateContentSize(spring(dampingRatio = 0.82f, stiffness = 400f)),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    ui.albumArtists.forEach { artist ->
                        key("album-a-${artist.id}-${artist.name}") {
                            ArtistPill(
                                artist = artist,
                                closable = true,
                                onClick = { state.removeAlbumArtist(artist) },
                                onClose = { state.removeAlbumArtist(artist) },
                            )
                        }
                    }
                    AddArtistPill(
                        onClick = {
                            state.resetPicker()
                            pickerSuggestions = ui.removedAlbumArtists
                            pickerAdd = { artist -> state.addAlbumArtist(artist) }
                        },
                    )
                }
                AnimatedVisibility(
                    visible = ui.removedAlbumArtists.isNotEmpty(),
                    enter = fadeIn(tween(160)) + expandVertically(tween(200)),
                    exit = fadeOut(tween(120)) + shrinkVertically(tween(160)),
                ) {
                    Column {
                        Spacer(Modifier.height(8.dp))
                        FieldLabel(stringResource(R.string.au_artist_suggestions))
                        Spacer(Modifier.height(6.dp))
                        FlowRow(
                            modifier = Modifier
                                .fillMaxWidth()
                                .animateContentSize(spring(dampingRatio = 0.82f, stiffness = 400f)),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            ui.removedAlbumArtists.forEach { artist ->
                                key("album-r-${artist.id}-${artist.name}") {
                                    ArtistPill(
                                        artist = artist,
                                        closable = false,
                                        onClick = { state.addAlbumArtist(artist) },
                                        onClose = {},
                                    )
                                }
                            }
                        }
                    }
                }
                Spacer(Modifier.height(12.dp))
                CouiRectTextField(
                    value = state.company,
                    onValueChange = {
                        state.company = it
                        state.clearInvalid(AlbumUploadState.FIELD_COMPANY)
                    },
                    cornerRadius = 16.dp,
                    useLabelAsPlaceholder = false,
                    isError = ui.invalidField == AlbumUploadState.FIELD_COMPANY,
                    modifier = Modifier.fillMaxWidth(),
                    label = stringResource(R.string.au_company),
                    singleLine = false,
                    maxLines = 3,
                    minLines = 1,
                )
                val history = remember(revision) { WikiPrefs.companyHistory(context) }
                val reco = ui.targetArtist?.name
                // 与原版 `refreshCompanyHistory()` 一致：仅在输入非空时按包含匹配展示历史，
                // 排除与输入完全同名的项，最多 5 条；输入为空时必须整块隐藏。
                val companyKeyword = state.company.trim()
                val historyMatches = remember(history, companyKeyword) {
                    if (companyKeyword.isEmpty()) {
                        emptyList()
                    } else {
                        history.filter { value ->
                            !value.equals(companyKeyword, ignoreCase = true) &&
                                value.contains(companyKeyword, ignoreCase = true)
                        }.take(5)
                    }
                }
                if (!reco.isNullOrEmpty() || historyMatches.isNotEmpty()) {
                    Spacer(Modifier.height(8.dp))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        if (!reco.isNullOrEmpty()) {
                            Chip(
                                selected = false,
                                onClick = { state.company = reco },
                                label = stringResource(R.string.au_company_reco, reco),
                            )
                        }
                    }
                    if (historyMatches.isNotEmpty()) {
                        Spacer(Modifier.height(8.dp))
                        FieldLabel(stringResource(R.string.au_company_history))
                        Spacer(Modifier.height(6.dp))
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            historyMatches.forEach { name ->
                                Chip(
                                    selected = false,
                                    onClick = { state.company = name },
                                    label = name,
                                )
                            }
                        }
                    }
                }
                Spacer(Modifier.height(12.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            dateValue = dateValueOf(ui.publishTime)
                            dateText = formatDateDigits(dateValue)
                            showDate = true
                        }
                        .padding(vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = stringResource(R.string.au_publish_date),
                        style = COUITheme.textStyles.bodyL,
                        color = COUITheme.colorScheme.labelPrimary,
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        text = ui.publishTime?.let { formatDate(it) }
                            ?: stringResource(R.string.au_publish_date_hint),
                        style = COUITheme.textStyles.bodyM,
                        color = if (ui.publishTime != null) {
                            COUITheme.colorScheme.primary
                        } else {
                            COUITheme.colorScheme.labelSecondary
                        },
                    )
                    Spacer(Modifier.width(4.dp))
                    Icon(
                        imageVector = COUIIcons.ChevronForward,
                        contentDescription = null,
                        tint = COUITheme.colorScheme.labelTertiary,
                        modifier = Modifier.size(20.dp),
                    )
                }
                Spacer(Modifier.height(8.dp))
                FieldLabel(stringResource(R.string.au_language))
                Spacer(Modifier.height(6.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    val visible = if (languageExpanded) {
                        AlbumDraft.LANGUAGES
                    } else {
                        AlbumDraft.LANGUAGES.filter {
                            AlbumDraft.CORE_LANGUAGES.contains(it) || ui.languages.contains(it)
                        }
                    }
                    visible.forEach { language ->
                        Chip(
                            selected = ui.languages.contains(language),
                            onClick = { state.toggleLanguage(language, !ui.languages.contains(language)) },
                            label = language,
                        )
                    }
                    // 原版把「更多语种 / 收起」也作为同组里的一个 Chip
                    Chip(
                        selected = false,
                        onClick = { languageExpanded = !languageExpanded },
                        label = stringResource(
                            if (languageExpanded) R.string.au_options_collapse
                            else R.string.au_options_more_languages,
                        ),
                    )
                }
                Spacer(Modifier.height(12.dp))
                FieldLabel(stringResource(R.string.au_tags))
                Spacer(Modifier.height(6.dp))
                when {
                    ui.styleTagsLoading -> Text(
                        text = stringResource(R.string.au_tags_loading),
                        style = COUITheme.textStyles.bodyS,
                        color = COUITheme.colorScheme.labelSecondary,
                    )

                    ui.styleTags.isEmpty() -> Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = stringResource(R.string.au_tags_load_failed),
                            style = COUITheme.textStyles.bodyS,
                            color = colors.labelSecondary,
                            modifier = Modifier.weight(1f),
                        )
                        PageActionButton(
                            text = stringResource(R.string.coui_retry),
                            iconVector = com.auramusic.wiki.classic.coui.CouiSemanticIcons.Refresh,
                            kind = PageActionKind.Tonal,
                            accent = colors.primary,
                            small = true,
                            onClick = { state.loadStyleTags(force = true) },
                        )
                    }

                    else -> FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        val visibleTags = if (tagExpanded || ui.styleTags.size <= 12) {
                            ui.styleTags
                        } else {
                            ui.styleTags.filterIndexed { index, tag ->
                                index < 12 || ui.tags.any { it.id == tag.id }
                            }
                        }
                        visibleTags.forEach { tag ->
                            Chip(
                                selected = ui.tags.any { it.id == tag.id },
                                onClick = { state.toggleTag(tag, !ui.tags.any { it.id == tag.id }) },
                                label = tag.name,
                            )
                        }
                        if (ui.styleTags.size > 12) {
                            Chip(
                                selected = false,
                                onClick = { tagExpanded = !tagExpanded },
                                label = stringResource(
                                    if (tagExpanded) R.string.au_options_collapse
                                    else R.string.au_options_more_tags,
                                ),
                            )
                        }
                    }
                }
                Spacer(Modifier.height(12.dp))
                CouiRectTextField(
                    value = state.source,
                    onValueChange = {
                        state.source = it
                        state.clearInvalid(AlbumUploadState.FIELD_SOURCE)
                    },
                    cornerRadius = 16.dp,
                    useLabelAsPlaceholder = false,
                    isError = ui.invalidField == AlbumUploadState.FIELD_SOURCE,
                    modifier = Modifier.fillMaxWidth(),
                    label = stringResource(R.string.au_source),
                    singleLine = false,
                    maxLines = 4,
                    minLines = 1,
                )
                Spacer(Modifier.height(4.dp))
                FieldHint(stringResource(R.string.au_source_hint))
                Spacer(Modifier.height(8.dp))
                CouiRectTextField(
                    value = state.intro,
                    onValueChange = { state.intro = it },
                    cornerRadius = 16.dp,
                    useLabelAsPlaceholder = false,
                    modifier = Modifier.fillMaxWidth(),
                    label = stringResource(R.string.au_notes),
                    singleLine = false,
                    maxLines = 30,
                    minLines = 3,
                )
                Spacer(Modifier.height(4.dp))
                FieldHint(stringResource(R.string.au_notes_hint))
                Spacer(Modifier.height(10.dp))
                // 视觉一致性对齐（建议 6）：与卡片同亮度透明底 + 统一 1.2dp 边框，勾选态轻主色底
                val agreeShape = RoundedCornerShape(16.dp)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(agreeShape)
                        .background(
                            if (state.agreement) {
                                colors.primary.copy(alpha = if (colors.isDark) 0.14f else 0.08f)
                            } else {
                                Color.Transparent
                            },
                        )
                        .border(
                            width = 1.2.dp,
                            color = if (state.agreement) {
                                colors.primary.copy(alpha = 0.55f)
                            } else {
                                couiFieldBorderColor(focused = false)
                            },
                            shape = agreeShape,
                        )
                        .clickable { state.agreement = !state.agreement }
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    io.github.suqi8.coui.kmp.basic.Checkbox(
                        state = androidx.compose.ui.state.ToggleableState(state.agreement),
                        onClick = { state.agreement = !state.agreement },
                    )
                    Spacer(Modifier.width(10.dp))
                    Text(
                        text = stringResource(R.string.au_agree),
                        style = COUITheme.textStyles.bodyM,
                        color = colors.labelPrimary,
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        text = stringResource(R.string.coui_view_detail),
                        style = COUITheme.textStyles.bodyS,
                        color = colors.primary,
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .clickable { showAgreementDialog = true }
                            .padding(horizontal = 6.dp, vertical = 4.dp),
                    )
                }
            }
        }

    }
    val upRightSongsAndSubmitItems: LazyListScope.() -> Unit = {
        item(key = "up_songs") {
            UploadSectionCard(
                title = stringResource(R.string.au_songs),
                desc = stringResource(R.string.au_songs_desc),
                iconVector = com.auramusic.wiki.classic.coui.CouiSemanticIcons.Song,
                accent = colors.orange,
            ) {
                if (ui.songs.isEmpty()) {
                    Text(
                        text = stringResource(R.string.au_songs_empty),
                        style = COUITheme.textStyles.bodyS,
                        color = colors.labelTertiary,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 12.dp),
                        textAlign = TextAlign.Center,
                    )
                } else {
                    SongList(
                        songs = ui.songs,
                        state = state,
                        version = revision,
                        onEdit = {
                            editSongSession++
                            editingSong = it
                        },
                    )
                }
                Spacer(Modifier.height(10.dp))
                // 原版两个独立入口：选择音频文件 / 选择文件夹，不合并成一个菜单
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PageActionButton(
                        text = stringResource(R.string.au_action_add_audio),
                        iconVector = com.auramusic.wiki.classic.coui.CouiSemanticIcons.AudioTape,
                        kind = PageActionKind.Tonal,
                        accent = colors.orange,
                        modifier = Modifier.weight(1f),
                        onClick = onPickAudio,
                    )
                    PageActionButton(
                        text = stringResource(R.string.au_action_pick_folder),
                        iconVector = com.auramusic.wiki.classic.coui.CouiSemanticIcons.AddFolder,
                        kind = PageActionKind.Neutral,
                        modifier = Modifier.weight(1f),
                        onClick = onPickFolder,
                    )
                }
                AnimatedVisibility(
                    visible = ui.importing,
                    enter = fadeIn(tween(150)) + expandVertically(tween(180)),
                    exit = fadeOut(tween(120)) + shrinkVertically(tween(150)),
                ) {
                    Column {
                        Spacer(Modifier.height(8.dp))
                        Text(
                            text = stringResource(R.string.au_importing, maxOf(1, ui.importedCount)),
                            style = COUITheme.textStyles.bodyS,
                            color = colors.labelSecondary,
                        )
                    }
                }
            }
        }

        item(key = "up_submit") {
            Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                PageActionButton(
                    text = if (ui.submitting) stringResource(R.string.au_submitting)
                    else stringResource(R.string.au_action_submit),
                    iconVector = com.auramusic.wiki.classic.coui.CouiSemanticIcons.Send,
                    busy = ui.submitting,
                    busyState = com.auramusic.wiki.classic.coui.CouiDotsState.Uploading,
                    kind = PageActionKind.Primary,
                    enabled = !ui.submitting,
                    modifier = Modifier.fillMaxWidth(),
                    onClick = {
                        focusManager.clearFocus()
                        state.submit()
                    },
                )
                AnimatedVisibility(
                    visible = ui.submitting,
                    enter = fadeIn(tween(150)) + expandVertically(tween(180)),
                    exit = fadeOut(tween(120)) + shrinkVertically(tween(150)),
                ) {
                    Column {
                        Spacer(Modifier.height(8.dp))
                        CouiSmoothLinearProgress(progress = null)
                    }
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    text = ui.status.ifEmpty { stringResource(R.string.au_submit_hint) },
                    style = COUITheme.textStyles.bodyS,
                    color = COUITheme.colorScheme.labelSecondary,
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
                    .widthIn(max = 1200.dp)
                    .fillMaxSize(),
            ) {
                LazyColumn(
                    state = listState,
                    modifier = Modifier
                        .weight(0.52f)
                        .fillMaxHeight()
                        .couiPageScroll(scope),
                    contentPadding = panePadding,
                    flingBehavior = io.github.suqi8.coui.kmp.utils.rememberCOUIFlingBehavior(),
                ) {
                    upLeftFormItems()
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
                        .weight(0.48f)
                        .fillMaxHeight()
                        .couiPageScroll(scope),
                    contentPadding = panePadding,
                    flingBehavior = io.github.suqi8.coui.kmp.utils.rememberCOUIFlingBehavior(),
                ) {
                    upRightSongsAndSubmitItems()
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
                upLeftFormItems()
                upRightSongsAndSubmitItems()
            }
        }
    }

    // 发行日期选择器：支持纯数字直接输入（如 20261213 自动匹配 2026-12-13）并与三列滚轮双向同步
    CouiBottomSheet(
        show = showDate,
        title = stringResource(R.string.au_date_pick),
        showInMaxHeight = false,
        showDragHandle = true,
        enablePullUp = false,
        backgroundColor = BottomSheetDefaults.backgroundColor(),
        onDismissRequest = { showDate = false },
    ) {
        val dateError = DateInputParser.isDefinitelyInvalid(dateText)
        val dateScrollState = androidx.compose.foundation.rememberScrollState()
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .couiSheetBottomInsetPadding()
                .padding(horizontal = 20.dp)
                .padding(bottom = 16.dp),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = false)
                    .couiSheetFadingEdges(dateScrollState)
                    .verticalScroll(dateScrollState),
            ) {
                CouiRectTextField(
                    value = dateText,
                    onValueChange = { input ->
                        val digits = DateInputParser.digitsOnly(input)
                        dateText = digits
                        DateInputParser.parse(digits)?.let { parsed ->
                            dateValue = DateValue(parsed.year, parsed.month, parsed.day)
                        }
                    },
                    cornerRadius = 16.dp,
                    useLabelAsPlaceholder = false,
                    modifier = Modifier.fillMaxWidth(),
                    label = stringResource(R.string.au_publish_date),
                    singleLine = true,
                    showClearButton = true,
                    isError = dateError,
                    visualTransformation = com.auramusic.wiki.classic.coui.CouiDateVisualTransformation,
                    keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(
                        keyboardType = androidx.compose.ui.text.input.KeyboardType.Number,
                    ),
                )
                if (dateError) {
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = stringResource(R.string.au_date_invalid),
                        style = COUITheme.textStyles.bodyS,
                        color = COUITheme.colorScheme.error,
                        modifier = Modifier.padding(horizontal = 4.dp),
                    )
                }
                Spacer(Modifier.height(12.dp))
                DatePicker(
                    value = dateValue,
                    onValueChange = {
                        dateValue = it
                        dateText = formatDateDigits(it)
                    },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            Spacer(Modifier.height(14.dp))
            DialogButtonBar(
                negative = DialogButtonBarAction(
                    text = stringResource(android.R.string.cancel),
                    onClick = { showDate = false },
                ),
                positive = DialogButtonBarAction(
                    text = stringResource(android.R.string.ok),
                    recommended = true,
                    onClick = {
                        if (dateText.isBlank()) {
                            state.setPublishTime(null)
                            showDate = false
                            return@DialogButtonBarAction
                        }
                        val parsed = DateInputParser.parse(dateText)
                        if (parsed != null) {
                            dateValue = DateValue(parsed.year, parsed.month, parsed.day)
                            state.setPublishTime(utcMillisOf(dateValue))
                            showDate = false
                        } else if (!dateError) {
                            state.setPublishTime(utcMillisOf(dateValue))
                            showDate = false
                        }
                    },
                ),
            )
        }
    }

    val agreeDialogBlur = panelBlur(MaterialBlurDefaults::dialog)
    OverlayDialog(
        show = showAgreementDialog,
        title = stringResource(R.string.au_agree),
        summary = stringResource(R.string.au_desc),
        backgroundModifier = agreeDialogBlur?.backgroundModifier ?: Modifier,
        backgroundColor = agreeDialogBlur?.backgroundColor ?: DialogDefaults.backgroundColor(),
        materialStroke = agreeDialogBlur != null,
        onDismissRequest = { showAgreementDialog = false },
        content = {
            DialogButtonBar(
                negative = DialogButtonBarAction(
                    text = stringResource(R.string.au_action_close),
                    onClick = { showAgreementDialog = false },
                ),
                positive = DialogButtonBarAction(
                    text = stringResource(android.R.string.ok),
                    recommended = true,
                    onClick = {
                        state.agreement = true
                        showAgreementDialog = false
                    },
                ),
            )
        },
    )

    // 保留最后一次编辑曲目与艺人回调引用，使抽屉在 show=false 退场动画期间不提前卸载；
    // 通过 editSongSession 隔离每次打开会话的本地 Draft，取消/下滑退出后重开绝不残留未保存内容。
    var lastEditingSong by remember { mutableStateOf<AlbumDraft.Song?>(null) }
    if (editingSong != null) lastEditingSong = editingSong
    lastEditingSong?.let { editing ->
        SongEditorSheet(
            song = editing,
            sessionId = editSongSession,
            show = editingSong != null,
            styleTags = ui.styleTags,
            onAddArtist = { artists, removed ->
                state.resetPicker()
                pickerSuggestions = removed.toList()
                pickerAdd = { artist ->
                    addSongDraftArtist(artists, removed, artist)
                }
            },
            onDismiss = {
                state.resetPicker()
                editingSong = null
            },
            onReplaceAudio = {
                state.markReplaceTarget(editing)
                editingSong = null
                onReplaceAudio()
            },
            onRemove = {
                state.removeSong(editing)
                editingSong = null
            },
            onSave = { name, subtitle, trans, disc, track, artists, removed, languages, tags ->
                state.updateSong(editing, name, subtitle, trans, disc, track, artists, removed, languages, tags)
                editingSong = null
            },
        )
    }

    var lastPickerAdd by remember { mutableStateOf<((AlbumDraft.Artist) -> Unit)?>(null) }
    if (pickerAdd != null) lastPickerAdd = pickerAdd
    lastPickerAdd?.let { add ->
        ArtistPickerSheet(
            state = state,
            show = pickerAdd != null,
            suggestions = pickerSuggestions,
            onPick = { artist ->
                add(artist)
                closePicker()
            },
            onDismiss = { closePicker() },
        )
    }
}

@Composable
private fun UploadSectionCard(
    title: String,
    accent: Color,
    modifier: Modifier = Modifier,
    iconRes: Int = 0,
    iconVector: androidx.compose.ui.graphics.vector.ImageVector? = null,
    desc: String? = null,
    content: @Composable () -> Unit,
) {
    Card(
        modifier = modifier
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

@Composable
private fun FieldLabel(text: String) {
    Text(
        text = text,
        style = COUITheme.textStyles.bodyS,
        color = COUITheme.colorScheme.labelTertiary,
    )
}

/** 艺人结果行：头像 + 名称 + ID（与原版 `item_artist_result` 一致，不是横向 Chip）。 */
@Composable
private fun ArtistResultRow(
    artist: AlbumDraft.Artist,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val colors = COUITheme.colorScheme
    val rowBg by animateColorAsState(
        targetValue = if (selected) {
            colors.primary.copy(alpha = if (colors.isDark) 0.16f else 0.10f)
        } else {
            Color.Transparent
        },
        animationSpec = tween(durationMillis = 160),
        label = "artistResultBg",
    )
    val titleColor by animateColorAsState(
        targetValue = if (selected) colors.primary else colors.labelPrimary,
        animationSpec = tween(durationMillis = 160),
        label = "artistResultTitle",
    )
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(rowBg)
            .clickable(onClick = onClick)
            .padding(horizontal = 6.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CouiCoverThumb(
            url = avatarUrl(artist.avatar),
            size = 40.dp,
            corner = 20.dp,
            placeholderRes = R.drawable.ic_account_muted,
        )
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = artist.name.ifBlank { stringResource(R.string.form_unknown_artist) },
                style = COUITheme.textStyles.bodyL,
                color = titleColor,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = "ID " + artist.id,
                style = COUITheme.textStyles.bodyS,
                color = colors.labelTertiary,
            )
        }
    }
}

/**
 * 艺人选择抽屉：搜索框 + 头像结果列表 + 「直接添加关键词」。
 * 空关键词时展示候选（已移除 / 上轮提交的艺人），与原版 `ArtistPickerDialog` 一致。
 */
@Composable
private fun ArtistPickerSheet(
    state: AlbumUploadState,
    show: Boolean = true,
    suggestions: List<AlbumDraft.Artist>,
    onPick: (AlbumDraft.Artist) -> Unit,
    onDismiss: () -> Unit,
) {
    var input by remember { mutableStateOf("") }
    val latestOnPick by rememberUpdatedState(onPick)
    LaunchedEffect(show) {
        if (!show) input = ""
    }
    LaunchedEffect(show, input) {
        if (!show) return@LaunchedEffect
        if (input.isBlank()) {
            state.searchPickerArtists("") { linked -> latestOnPick(linked) }
            return@LaunchedEffect
        }
        delay(320)
        state.searchPickerArtists(input) { linked -> latestOnPick(linked) }
    }
    val pickerTitle = stringResource(R.string.au_artist_search_title)
    CouiBottomSheet(
        show = show,
        title = pickerTitle,
        // 关闭 enablePullUp 防止超限上拉露出下层页面；配合 couiSheetBottomInsetPadding 确保键盘态贴合无多余导航栏留白
        showInMaxHeight = false,
        showDragHandle = true,
        enablePullUp = false,
        backgroundColor = BottomSheetDefaults.backgroundColor(),
        onDismissRequest = onDismiss,
    ) {
        val sheetFocusManager = androidx.compose.ui.platform.LocalFocusManager.current
        val pickerListState = androidx.compose.foundation.lazy.rememberLazyListState()
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clearFocusOnBlankTap(sheetFocusManager)
                .couiSheetBottomInsetPadding(),
        ) {
            CouiRectTextField(
                value = input,
                onValueChange = { input = it },
                cornerRadius = 16.dp,
                useLabelAsPlaceholder = false,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp),
                label = stringResource(R.string.au_artist_search_hint),
                singleLine = true,
                showClearButton = true,
            )
            // r60：固定高度进度槽，防止 320ms 防抖搜索开始/结束时纵向挤压「直接添加」行导致点击偏移漏点
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(10.dp)
                    .padding(horizontal = 24.dp),
                contentAlignment = Alignment.Center,
            ) {
                if (state.pickerSearching) {
                    CouiSmoothLinearProgress(progress = null, modifier = Modifier.fillMaxWidth())
                }
            }
            if (input.isBlank() && suggestions.isNotEmpty()) {
                Text(
                    text = stringResource(R.string.au_artist_suggestions),
                    style = COUITheme.textStyles.bodyS,
                    color = COUITheme.colorScheme.labelTertiary,
                    modifier = Modifier.padding(start = 28.dp, top = 4.dp, bottom = 6.dp),
                )
            } else if (input.isNotBlank() && state.pickerError.isNotEmpty()) {
                Text(
                    text = state.pickerError,
                    style = COUITheme.textStyles.bodyS,
                    color = COUITheme.colorScheme.error,
                    modifier = Modifier.padding(start = 28.dp, end = 24.dp, top = 2.dp, bottom = 4.dp),
                )
            }
            val pickerCompactLand = com.auramusic.wiki.classic.coui.isCompactLandscape()
            LazyColumn(
                state = pickerListState,
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = false)
                    .heightIn(max = if (pickerCompactLand) 220.dp else 380.dp)
                    .couiSheetFadingEdges(pickerListState),
                contentPadding = PaddingValues(top = 4.dp, bottom = 14.dp),
            ) {
                if (input.isBlank()) {
                    items(suggestions, key = { "s-${it.id}-${it.name}" }) { artist ->
                        Column(
                            Modifier
                                .animateItem(
                                    fadeInSpec = tween(160),
                                    placementSpec = spring(dampingRatio = 0.85f, stiffness = 420f),
                                )
                                .padding(horizontal = 24.dp),
                        ) {
                            ArtistResultRow(
                                artist = artist,
                                selected = false,
                                onClick = {
                                    sheetFocusManager.clearFocus()
                                    latestOnPick(artist)
                                },
                            )
                        }
                    }
                } else {
                    // 与原版 / 网页版一致：只要有输入就始终保留「直接添加」入口
                    item(key = "custom") {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable {
                                            val trimmed = input.trim()
                                            if (trimmed.isNotEmpty()) {
                                                sheetFocusManager.clearFocus()
                                                latestOnPick(AlbumDraft.Artist(0, trimmed, ""))
                                            }
                                        }
                                        .padding(horizontal = 24.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Icon(
                                        imageVector = COUIIcons.Add,
                                        contentDescription = null,
                                        tint = COUITheme.colorScheme.primary,
                                        modifier = Modifier.size(40.dp),
                                    )
                                    Spacer(Modifier.width(12.dp))
                                    Column {
                                        Text(
                                            text = stringResource(R.string.au_artist_add_custom, input.trim()),
                                            style = COUITheme.textStyles.bodyL,
                                            color = COUITheme.colorScheme.primary,
                                        )
                                        Text(
                                            text = stringResource(R.string.au_artist_add_custom_hint),
                                            style = COUITheme.textStyles.bodyS,
                                            color = COUITheme.colorScheme.labelTertiary,
                                        )
                                    }
                                }
                            }
                            items(state.pickerResults, key = { "p-${it.id}-${it.name}" }) { artist ->
                                Column(
                                    Modifier
                                        .animateItem(
                                            fadeInSpec = tween(160),
                                            placementSpec = spring(dampingRatio = 0.85f, stiffness = 420f),
                                        )
                                        .padding(horizontal = 24.dp),
                                ) {
                                    ArtistResultRow(
                                        artist = artist,
                                        selected = false,
                                        onClick = {
                                            sheetFocusManager.clearFocus()
                                            latestOnPick(artist)
                                        },
                                    )
                                }
                            }
                }
            }
        }
    }
}

private fun avatarUrl(raw: String?): String {
    if (raw.isNullOrEmpty()) return ""
    return if (raw.startsWith("http://")) "https://" + raw.substring("http://".length) else raw
}

/**
 * 已选 / 候选艺人胶囊：保留原版的「艺人头像 + 名称」形态。
 * 不使用纯文本 Chip，避免丢失原版艺人图标。
 */
@Composable
private fun ArtistPill(
    artist: AlbumDraft.Artist,
    closable: Boolean,
    onClick: () -> Unit,
    onClose: () -> Unit,
) {
    val colors = COUITheme.colorScheme
    val enterScale = remember { Animatable(0.86f) }
    val enterAlpha = remember { Animatable(0f) }
    LaunchedEffect(artist.id, artist.name, closable) {
        enterAlpha.animateTo(1f, tween(durationMillis = 150))
    }
    LaunchedEffect(artist.id, artist.name, closable) {
        enterScale.animateTo(1f, spring(dampingRatio = 0.72f, stiffness = 460f))
    }
    val pillBg by animateColorAsState(
        targetValue = if (closable) {
            colors.primary.copy(alpha = if (colors.isDark) 0.22f else 0.16f)
        } else {
            colors.secondaryButton
        },
        animationSpec = tween(durationMillis = 160),
        label = "artistPillBg",
    )
    Row(
        modifier = Modifier
            .graphicsLayer {
                scaleX = enterScale.value
                scaleY = enterScale.value
                alpha = enterAlpha.value
            }
            .couiOfficialTouchMotion(pressScaleEnabled = true, claimDrag = true)
            .heightIn(min = 34.dp)
            .clip(RoundedCornerShape(50))
            .background(pillBg)
            .clickable(onClick = onClick)
            .padding(start = 5.dp, end = if (closable) 10.dp else 12.dp, top = 4.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CouiCoverThumb(
            url = avatarUrl(artist.avatar),
            size = 26.dp,
            corner = 13.dp,
            placeholderRes = R.drawable.ic_account_muted,
        )
        Spacer(Modifier.width(8.dp))
        Text(
            text = artist.name.ifBlank { stringResource(R.string.form_unknown_artist) },
            style = COUITheme.textStyles.bodyM,
            color = colors.labelPrimary,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f, fill = false),
        )
        if (closable) {
            Spacer(Modifier.width(6.dp))
            Icon(
                imageVector = COUIIcons.Close,
                contentDescription = stringResource(
                    R.string.a11y_remove_artist,
                    artist.name.ifBlank { stringResource(R.string.form_unknown_artist) },
                ),
                tint = colors.labelSecondary,
                modifier = Modifier
                    .size(16.dp)
                    .clickable(onClick = onClose),
            )
        }
    }
}

/**
 * 「添加艺人」轻量胶囊入口：与 [ArtistPill] 等高（34dp）同圆角（50%），
 * 保留原版 `ic_person_add` 图标 + 主色文字，与已选艺人同处 FlowRow 内联排布，
 * 避免大号实心 Button 叠在细胶囊下方造成体量失衡。
 */
@Composable
private fun AddArtistPill(onClick: () -> Unit) {
    val primary = COUITheme.colorScheme.primary
    Row(
        modifier = Modifier
            .couiOfficialTouchMotion(pressScaleEnabled = true, claimDrag = true)
            .heightIn(min = 34.dp)
            .clip(RoundedCornerShape(50))
            .background(primary.copy(alpha = 0.08f))
            .border(1.dp, primary.copy(alpha = 0.35f), RoundedCornerShape(50))
            .clickable(onClick = onClick)
            .padding(start = 10.dp, end = 12.dp, top = 4.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            painter = painterResource(R.drawable.ic_person_add),
            contentDescription = null,
            tint = primary,
            modifier = Modifier.size(18.dp),
        )
        Spacer(Modifier.width(6.dp))
        Text(
            text = stringResource(R.string.au_action_add_artist),
            style = COUITheme.textStyles.bodyM,
            color = primary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** 曲目列表：左侧拖拽手柄排序，整行点击打开编辑（对应原版 `item_album_song`）。 */
@Composable
private fun SongList(
    songs: List<AlbumDraft.Song>,
    state: AlbumUploadState,
    version: Int,
    onEdit: (AlbumDraft.Song) -> Unit,
) {
    val context = LocalContext.current
    val heights = remember { mutableStateMapOf<AlbumDraft.Song, Float>() }
    val density = androidx.compose.ui.platform.LocalDensity.current
    val spacingPx = with(density) { 8.dp.toPx() }
    val haptic = io.github.suqi8.coui.kmp.utils.rememberCouiHaptic()
    var draggingSong by remember { mutableStateOf<AlbumDraft.Song?>(null) }
    var dragDelta by remember { mutableFloatStateOf(0f) }
    var lastSwapAt by remember { mutableLongStateOf(0L) }
    LaunchedEffect(songs) { heights.keys.retainAll(songs.toSet()) }
    // version 仅用于在曲目元信息变化（碟序 / 曲序 / 名称 / 上传状态）时触发重组
    @Suppress("UNUSED_EXPRESSION")
    version

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        songs.forEachIndexed { index, song ->
            key(song) {
                val stage = song.uploadStage
                val isDragging = draggingSong === song
                val anyDragging = draggingSong != null
                // r39：非拖动邻项在槽位交换瞬间以 COUI 弹簧平滑让位，消除瞬移跳格
                var prevIndex by remember { mutableIntStateOf(index) }
                val swapOffset = remember { Animatable(0f) }
                LaunchedEffect(index) {
                    if (index != prevIndex && !isDragging) {
                        val deltaSlots = prevIndex - index
                        val stepPx = (heights[song] ?: 140f) + spacingPx
                        swapOffset.snapTo(deltaSlots * stepPx)
                        swapOffset.animateTo(
                            targetValue = 0f,
                            animationSpec = spring(dampingRatio = 0.82f, stiffness = 420f),
                        )
                    }
                    prevIndex = index
                }
                SongRow(
                    song = song,
                    name = song.name.ifBlank { song.file?.name.orEmpty() },
                    meta = songMeta(song),
                    hasError = song.uploadError.orEmpty().isNotEmpty(),
                    showProgress = stage != AlbumDraft.STAGE_IDLE,
                    progress = if (stage == AlbumDraft.STAGE_UPLOADING) song.uploadPercent / 100f else null,
                    uploaded = song.uploaded(),
                    dragging = isDragging,
                    dimmed = anyDragging && !isDragging,
                    dragOffset = if (isDragging) dragDelta else swapOffset.value,
                    onClick = { if (draggingSong == null) onEdit(song) },
                    onDragStart = {
                        draggingSong = song
                        dragDelta = 0f
                        lastSwapAt = 0L
                        if (HapticsManager.sceneEnabled(context, WikiPrefs.KEY_HAPTIC_SCENE_PAGER)) {
                            haptic(io.github.suqi8.coui.kmp.utils.CouiHapticEffect.SteppingShort)
                        }
                    },
                    onDrag = { dy ->
                        dragDelta += dy
                        val list = state.songs
                        val from = list.indexOfFirst { it === song }
                        if (from >= 0) {
                            val now = android.os.SystemClock.uptimeMillis()
                            if (now - lastSwapAt >= 65L) {
                                // 使用相邻项真实高度 + 55% 滞回阈值，避免依赖滞后布局帧的 bounds 产生往返闪动与跳变
                                if (dragDelta > 0f && from + 1 < list.size) {
                                    val nextSong = list[from + 1]
                                    val step = (heights[nextSong] ?: 140f) + spacingPx
                                    if (dragDelta >= step * 0.55f) {
                                        dragDelta -= step
                                        lastSwapAt = now
                                        state.moveSong(from, from + 1)
                                        if (HapticsManager.sceneEnabled(context, WikiPrefs.KEY_HAPTIC_SCENE_PAGER)) {
                                            haptic(io.github.suqi8.coui.kmp.utils.CouiHapticEffect.SteppingShort)
                                        }
                                    }
                                } else if (dragDelta < 0f && from - 1 >= 0) {
                                    val prevSong = list[from - 1]
                                    val step = (heights[prevSong] ?: 140f) + spacingPx
                                    if (-dragDelta >= step * 0.55f) {
                                        dragDelta += step
                                        lastSwapAt = now
                                        state.moveSong(from, from - 1)
                                        if (HapticsManager.sceneEnabled(context, WikiPrefs.KEY_HAPTIC_SCENE_PAGER)) {
                                            haptic(io.github.suqi8.coui.kmp.utils.CouiHapticEffect.SteppingShort)
                                        }
                                    }
                                }
                            }
                        }
                    },
                    onDragEnd = {
                        draggingSong = null
                        dragDelta = 0f
                    },
                    modifier = Modifier.onGloballyPositioned { heights[song] = it.size.height.toFloat() },
                )
            }
        }
    }
}

@Composable
private fun SongRow(
    song: AlbumDraft.Song,
    name: String,
    meta: String,
    hasError: Boolean,
    showProgress: Boolean,
    progress: Float?,
    uploaded: Boolean,
    dragging: Boolean,
    dimmed: Boolean = false,
    dragOffset: Float,
    onClick: () -> Unit,
    onDragStart: () -> Unit,
    onDrag: (Float) -> Unit,
    onDragEnd: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = COUITheme.colorScheme
    val rowShape = remember { RoundedCornerShape(16.dp) }
    val scale by animateFloatAsState(
        targetValue = if (dragging) 1.025f else 1f,
        animationSpec = spring(dampingRatio = 0.78f, stiffness = Spring.StiffnessMediumLow),
        label = "songRowScale",
    )
    val rowAlpha by animateFloatAsState(
        targetValue = if (dimmed) 0.86f else 1f,
        animationSpec = tween(durationMillis = 160),
        label = "songRowAlpha",
    )
    val elevation by animateDpAsState(
        targetValue = if (dragging) 12.dp else 0.dp,
        animationSpec = spring(dampingRatio = 0.85f, stiffness = Spring.StiffnessMediumLow),
        label = "songRowElevation",
    )
    val settledOffset by animateFloatAsState(
        targetValue = if (dragging) dragOffset else 0f,
        animationSpec = spring(dampingRatio = 0.82f, stiffness = Spring.StiffnessMedium),
        label = "songRowOffset",
    )
    val effectiveOffset = if (dragging) dragOffset else if (dimmed) dragOffset else settledOffset
    val restBg = colors.backgroundWithCard
    val draggingBg = remember(colors.primary, colors.backgroundElevated, colors.isDark) {
        colors.primary.copy(alpha = if (colors.isDark) 0.16f else 0.10f)
            .compositeOver(colors.backgroundElevated)
    }
    val rowBg by animateColorAsState(
        targetValue = if (dragging) draggingBg else restBg,
        animationSpec = tween(durationMillis = 150),
        label = "songRowBg",
    )
    val borderColor by animateColorAsState(
        targetValue = if (dragging) colors.primary.copy(alpha = 0.65f) else colors.divider.copy(alpha = 0.65f),
        animationSpec = tween(durationMillis = 150),
        label = "songRowBorder",
    )
    Row(
        modifier = modifier
            .fillMaxWidth()
            .zIndex(if (dragging) 10f else 0f)
            .graphicsLayer {
                translationY = effectiveOffset
                shadowElevation = elevation.toPx()
                shape = rowShape
                clip = false
                scaleX = scale
                scaleY = scale
                alpha = rowAlpha
            }
            .clip(rowShape)
            .background(rowBg)
            .border(
                width = if (dragging) 1.5.dp else 1.dp,
                color = borderColor,
                shape = rowShape,
            )
            .padding(start = 4.dp, end = 12.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(width = 40.dp, height = 48.dp)
                .pointerInput(song) {
                    detectDragGestures(
                        onDragStart = { onDragStart() },
                        onDrag = { change, amount ->
                            change.consume()
                            onDrag(amount.y)
                        },
                        onDragEnd = { onDragEnd() },
                        onDragCancel = { onDragEnd() },
                    )
                },
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                painter = painterResource(R.drawable.ic_drag),
                contentDescription = stringResource(R.string.au_song_track),
                tint = COUITheme.colorScheme.labelSecondary,
                modifier = Modifier.size(24.dp),
            )
        }
        Column(
            modifier = Modifier
                .weight(1f)
                .clip(RoundedCornerShape(8.dp))
                .clickable(onClick = onClick)
                .padding(horizontal = 4.dp, vertical = 2.dp),
        ) {
            Text(
                text = name,
                style = COUITheme.textStyles.bodyL,
                color = COUITheme.colorScheme.labelPrimary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = meta,
                style = COUITheme.textStyles.bodyS,
                color = if (hasError) {
                    COUITheme.colorScheme.error
                } else {
                    COUITheme.colorScheme.labelTertiary
                },
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
            )
            if (showProgress) {
                Spacer(Modifier.height(4.dp))
                // 真实进度 + 平滑缓动：数据来自 NosUploader 的实时回调，统一 5dp COUI 轨道
                CouiSmoothLinearProgress(progress = progress)
            }
        }
        if (uploaded) {
            Icon(
                imageVector = com.auramusic.wiki.classic.coui.CouiSemanticIcons.Ok,
                contentDescription = stringResource(R.string.au_song_uploaded),
                tint = colors.green,
                modifier = Modifier
                    .padding(start = 8.dp)
                    .size(20.dp),
            )
        }
        Icon(
            imageVector = COUIIcons.ChevronForward,
            contentDescription = null,
            tint = colors.labelTertiary,
            modifier = Modifier
                .padding(start = 4.dp)
                .size(18.dp),
        )
    }
}

/** 曲目行副标题：碟序曲序 · 艺人 · 上传状态 / 错误（与原版 `AlbumSongAdapter.bindMeta` 一致）。 */
@Composable
private fun songMeta(song: AlbumDraft.Song): String {
    val builder = StringBuilder(
        stringResource(R.string.au_song_disc_track, maxOf(1, song.disc), maxOf(1, song.track)),
    )
    if (song.artists.isNotEmpty()) {
        builder.append(" · ").append(song.artists.joinToString(", ") { it.name })
    }
    when (song.uploadStage) {
        AlbumDraft.STAGE_QUEUED -> builder.append(" · ").append(stringResource(R.string.au_song_queued))
        AlbumDraft.STAGE_PREPARING -> builder.append(" · ").append(stringResource(R.string.au_song_preparing))
        AlbumDraft.STAGE_UPLOADING ->
            builder.append(" · ").append(stringResource(R.string.au_song_uploading, song.uploadPercent))
        else -> if (song.uploadError.orEmpty().isNotEmpty()) {
            builder.append(" · ").append(song.uploadError)
        }
    }
    return builder.toString()
}

/**
 * 曲目编辑面板：名称 / 副标题 / 译名、碟序曲序步进器、艺人增删、语种、曲风、换音频、移除。
 * 严格遵循 `Committed Data → Edit Draft → Save / Discard` 事务模型：
 * - 每次打开均由 [sessionId] 重建独立 Draft，未点击保存（取消 / 下滑 / 返回）即彻底丢弃；
 * - 顶部左上角「取消」与右上角「保存」置于 COUI `OverlayBottomSheet` 标题栏操作槽；
 * - 碟序 / 曲序改用定制化 COUI 步进器，仅在点击保存时原子提交，不再提前改写外部列表。
 */
@Composable
private fun SongEditorSheet(
    song: AlbumDraft.Song,
    sessionId: Int,
    show: Boolean = true,
    styleTags: List<AlbumDraft.Tag>,
    onAddArtist: (MutableList<AlbumDraft.Artist>, MutableList<AlbumDraft.Artist>) -> Unit,
    onDismiss: () -> Unit,
    onReplaceAudio: () -> Unit,
    onRemove: () -> Unit,
    onSave: (
        String,
        String,
        String,
        Int,
        Int,
        List<AlbumDraft.Artist>,
        List<AlbumDraft.Artist>,
        Set<String>,
        List<AlbumDraft.Tag>,
    ) -> Unit,
) {
    var name by remember(song, sessionId) { mutableStateOf(song.name) }
    var subtitle by remember(song, sessionId) { mutableStateOf(song.subtitle) }
    var transName by remember(song, sessionId) { mutableStateOf(song.transName) }
    val artists = remember(song, sessionId) {
        mutableStateListOf<AlbumDraft.Artist>().also { it.addAll(song.artists) }
    }
    val removed = remember(song, sessionId) {
        mutableStateListOf<AlbumDraft.Artist>().also { it.addAll(song.removedArtists) }
    }
    var languages by remember(song, sessionId) {
        mutableStateOf(
            linkedSetOf<String>().also { set ->
                song.language.split(",").forEach { if (it.isNotBlank()) set.add(it.trim()) }
            },
        )
    }
    val tags = remember(song, sessionId) {
        mutableStateListOf<AlbumDraft.Tag>().also { it.addAll(song.tags) }
    }
    var languageExpanded by remember(song, sessionId) { mutableStateOf(false) }
    var tagExpanded by remember(song, sessionId) { mutableStateOf(false) }
    var confirmRemove by remember(song, sessionId) { mutableStateOf(false) }
    var discValue by remember(song, sessionId) { mutableIntStateOf(maxOf(1, song.disc)) }
    var trackValue by remember(song, sessionId) { mutableIntStateOf(maxOf(1, song.track)) }
    val context = LocalContext.current
    val focusManager = androidx.compose.ui.platform.LocalFocusManager.current
    val rawHaptic = io.github.suqi8.coui.kmp.utils.rememberCouiHaptic()
    val errName = stringResource(R.string.au_song_name)
    val errArtists = stringResource(R.string.au_song_artists)
    val errLanguage = stringResource(R.string.au_song_language)

    val colors = COUITheme.colorScheme

    val submitSave: () -> Unit = {
        focusManager.clearFocus()
        val trimmed = name.trim()
        if (trimmed.isEmpty()) {
            Toast.makeText(context, errName, Toast.LENGTH_SHORT).show()
        } else if (artists.isEmpty()) {
            Toast.makeText(context, errArtists, Toast.LENGTH_SHORT).show()
        } else if (languages.isEmpty()) {
            Toast.makeText(context, errLanguage, Toast.LENGTH_SHORT).show()
        } else {
            onSave(
                trimmed,
                subtitle,
                transName,
                discValue,
                trackValue,
                artists.toList(),
                removed.toList(),
                languages,
                tags.toList(),
            )
        }
    }

    val songEditorTitle = stringResource(R.string.au_dialog_song_title)
    CouiBottomSheet(
        show = show,
        title = songEditorTitle,
        startAction = {
            CouiCircleIconButton(
                onClick = {
                    focusManager.clearFocus()
                    onDismiss()
                },
                size = 38.dp,
                tonal = true,
                contentDescription = stringResource(R.string.au_action_cancel),
            ) {
                Icon(
                    imageVector = COUIIcons.Close,
                    contentDescription = null,
                    tint = colors.labelSecondary,
                    modifier = Modifier.size(20.dp),
                )
            }
        },
        endAction = {
            CouiCircleIconButton(
                onClick = submitSave,
                size = 38.dp,
                containerColor = colors.primary,
                contentDescription = stringResource(R.string.au_action_save),
            ) {
                Icon(
                    imageVector = COUIIcons.Ok,
                    contentDescription = null,
                    tint = colors.onPrimary,
                    modifier = Modifier.size(20.dp),
                )
            }
        },
        showInMaxHeight = false,
        showDragHandle = true,
        enablePullUp = false,
        backgroundColor = BottomSheetDefaults.backgroundColor(),
        onDismissRequest = {
            focusManager.clearFocus()
            onDismiss()
        },
    ) {
        val songEditorListState = androidx.compose.foundation.lazy.rememberLazyListState()
        LazyColumn(
            state = songEditorListState,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 560.dp)
                .clearFocusOnBlankTap(focusManager)
                .couiSheetBottomInsetPadding()
                .couiSheetFadingEdges(songEditorListState),
            contentPadding = PaddingValues(
                start = 24.dp,
                end = 24.dp,
                top = 8.dp,
                bottom = 24.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                Column {
                    CouiRectTextField(
                        value = name,
                        onValueChange = { name = it },
                        cornerRadius = 16.dp,
                        useLabelAsPlaceholder = false,
                        modifier = Modifier.fillMaxWidth(),
                        label = stringResource(R.string.au_song_name),
                        singleLine = false,
                        maxLines = 3,
                        minLines = 1,
                    )
                    Spacer(Modifier.height(8.dp))
                    CouiRectTextField(
                        value = subtitle,
                        onValueChange = { subtitle = it },
                        cornerRadius = 16.dp,
                        useLabelAsPlaceholder = false,
                        modifier = Modifier.fillMaxWidth(),
                        label = stringResource(R.string.au_song_subtitle),
                        singleLine = false,
                        maxLines = 3,
                        minLines = 1,
                    )
                    Spacer(Modifier.height(8.dp))
                    CouiRectTextField(
                        value = transName,
                        onValueChange = { transName = it },
                        cornerRadius = 16.dp,
                        useLabelAsPlaceholder = false,
                        modifier = Modifier.fillMaxWidth(),
                        label = stringResource(R.string.au_song_trans),
                        singleLine = false,
                        maxLines = 3,
                        minLines = 1,
                    )
                }
            }

            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    CouiStepperRow(
                        label = stringResource(R.string.au_song_disc),
                        value = discValue,
                        min = 1,
                        max = 9,
                        onChange = { next ->
                            if (HapticsManager.sceneEnabled(context, WikiPrefs.KEY_HAPTIC_SCENE_PAGER)) {
                                rawHaptic(io.github.suqi8.coui.kmp.utils.CouiHapticEffect.Switch)
                            }
                            discValue = next
                        },
                    )
                    CouiStepperRow(
                        label = stringResource(R.string.au_song_track),
                        value = trackValue,
                        min = 1,
                        max = 99,
                        onChange = { next ->
                            if (HapticsManager.sceneEnabled(context, WikiPrefs.KEY_HAPTIC_SCENE_PAGER)) {
                                rawHaptic(io.github.suqi8.coui.kmp.utils.CouiHapticEffect.Switch)
                            }
                            trackValue = next
                        },
                    )
                }
            }

            item {
                Column {
                    FieldLabel(stringResource(R.string.au_song_artists))
                    Spacer(Modifier.height(6.dp))
                    FlowRow(
                        modifier = Modifier
                            .fillMaxWidth()
                            .animateContentSize(spring(dampingRatio = 0.82f, stiffness = 400f)),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        artists.forEach { artist ->
                            key("song-a-${artist.id}-${artist.name}") {
                                ArtistPill(
                                    artist = artist,
                                    closable = true,
                                    onClick = { removeSongDraftArtist(artists, removed, artist) },
                                    onClose = { removeSongDraftArtist(artists, removed, artist) },
                                )
                            }
                        }
                        AddArtistPill(onClick = { onAddArtist(artists, removed) })
                    }
                    AnimatedVisibility(
                        visible = removed.isNotEmpty(),
                        enter = fadeIn(tween(160)) + expandVertically(tween(200)),
                        exit = fadeOut(tween(120)) + shrinkVertically(tween(160)),
                    ) {
                        Column {
                            Spacer(Modifier.height(8.dp))
                            FieldLabel(stringResource(R.string.au_artist_suggest))
                            Spacer(Modifier.height(6.dp))
                            FlowRow(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .animateContentSize(spring(dampingRatio = 0.82f, stiffness = 400f)),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                removed.forEach { artist ->
                                    key("song-r-${artist.id}-${artist.name}") {
                                        ArtistPill(
                                            artist = artist,
                                            closable = false,
                                            onClick = { addSongDraftArtist(artists, removed, artist) },
                                            onClose = {},
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            item {
                Column {
                    FieldLabel(stringResource(R.string.au_song_language))
                    Spacer(Modifier.height(6.dp))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        val visible = if (languageExpanded) {
                            AlbumDraft.LANGUAGES
                        } else {
                            AlbumDraft.LANGUAGES.filter {
                                AlbumDraft.CORE_LANGUAGES.contains(it) || languages.contains(it)
                            }
                        }
                        visible.forEach { language ->
                            Chip(
                                selected = languages.contains(language),
                                onClick = {
                                    val next = LinkedHashSet(languages)
                                    AlbumDraft.toggleLanguage(next, language, !languages.contains(language))
                                    languages = next
                                },
                                label = language,
                            )
                        }
                        Chip(
                            selected = false,
                            onClick = { languageExpanded = !languageExpanded },
                            label = stringResource(
                                if (languageExpanded) R.string.au_options_collapse
                                else R.string.au_options_more_languages,
                            ),
                        )
                    }
                }
            }

            if (styleTags.isNotEmpty()) {
                item {
                    Column {
                        FieldLabel(stringResource(R.string.au_song_tags))
                        Spacer(Modifier.height(6.dp))
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            val visibleTags = if (tagExpanded || styleTags.size <= 12) {
                                styleTags
                            } else {
                                styleTags.filterIndexed { index, tag ->
                                    index < 12 || tags.any { it.id == tag.id }
                                }
                            }
                            visibleTags.forEach { tag ->
                                Chip(
                                    selected = tags.any { it.id == tag.id },
                                    onClick = {
                                        if (tags.any { it.id == tag.id }) {
                                            tags.removeAll { it.id == tag.id }
                                        } else if (tags.size >= 3) {
                                            android.widget.Toast.makeText(
                                                context,
                                                R.string.au_tag_limit,
                                                android.widget.Toast.LENGTH_SHORT,
                                            ).show()
                                        } else {
                                            tags.add(tag)
                                        }
                                    },
                                    label = tag.name,
                                )
                            }
                            if (styleTags.size > 12) {
                                Chip(
                                    selected = false,
                                    onClick = { tagExpanded = !tagExpanded },
                                    label = stringResource(
                                        if (tagExpanded) R.string.au_options_collapse
                                        else R.string.au_options_more_tags,
                                    ),
                                )
                            }
                        }
                    }
                }
            }

            item {
                PageActionButton(
                    text = stringResource(R.string.au_action_replace_audio),
                    iconVector = com.auramusic.wiki.classic.coui.CouiSemanticIcons.Replace,
                    kind = PageActionKind.Tonal,
                    accent = colors.azure,
                    enabled = !song.uploading(),
                    modifier = Modifier.fillMaxWidth(),
                    onClick = onReplaceAudio,
                )
            }

            item {
                Text(
                    text = stringResource(R.string.au_song_audio_file, song.file?.name ?: "—"),
                    style = COUITheme.textStyles.bodyS,
                    color = colors.labelTertiary,
                )
            }

            item {
                PageActionButton(
                    text = stringResource(R.string.au_action_remove_song),
                    iconVector = com.auramusic.wiki.classic.coui.CouiSemanticIcons.Delete,
                    kind = PageActionKind.Danger,
                    modifier = Modifier.fillMaxWidth(),
                    onClick = { confirmRemove = true },
                )
            }
        }
        // r60：确认框挂载于独立 ComponentDialog 抽屉内部，避免渲染在底层 Activity 窗口被抽屉遮挡
        OverlayDialog(
            show = confirmRemove,
            title = stringResource(R.string.au_action_remove_song),
            summary = song.name.ifBlank { song.file?.name.orEmpty() },
            backgroundColor = DialogDefaults.backgroundColor(),
            onDismissRequest = { confirmRemove = false },
            content = {
                DialogButtonBar(
                    negative = DialogButtonBarAction(
                        text = stringResource(R.string.au_action_cancel),
                        onClick = { confirmRemove = false },
                    ),
                    positive = null,
                    neutral = DialogButtonBarAction(
                        text = stringResource(R.string.au_action_remove),
                        onClick = {
                            confirmRemove = false
                            onRemove()
                        },
                    ),
                )
            },
        )
    }
}

/**
 * 纯函数（r60）：向单曲草稿艺人列表添加艺人并从已移除候选中清除。
 * 严格使用 [AlbumDraft.Artist.equals] 判等（曲库艺人按 `id > 0`、无匹配直接添加的自定义艺人 `id == 0` 按名称区分），
 * 解决此前 `it.id == artist.id` 将所有自定义艺人误判为同一人导致添加失败的缺陷。
 */
internal fun addSongDraftArtist(
    artists: MutableList<AlbumDraft.Artist>,
    removed: MutableList<AlbumDraft.Artist>,
    picked: AlbumDraft.Artist,
): Boolean {
    val trimmed = picked.name.trim()
    val normalized = if (picked.id <= 0L) {
        if (trimmed.isEmpty()) return false
        AlbumDraft.Artist(0L, trimmed, picked.avatar)
    } else {
        picked
    }
    removed.removeAll { it == normalized }
    if (artists.any { it == normalized }) return false
    artists.add(normalized)
    return true
}

/**
 * 纯函数（r60）：从单曲草稿移除艺人并放入候选首位，严格按 [AlbumDraft.Artist.equals] 区分多个自定义艺人。
 */
internal fun removeSongDraftArtist(
    artists: MutableList<AlbumDraft.Artist>,
    removed: MutableList<AlbumDraft.Artist>,
    artist: AlbumDraft.Artist,
) {
    artists.removeAll { it == artist }
    if (artist.name.isNotBlank() && removed.none { it == artist }) {
        removed.add(0, artist)
    }
}

/** 顶部横幅：对应原版 `card_au_banner`，提交成功 / 失败时出现，可关闭。 */
@Composable
private fun UploadBanner(
    success: Boolean,
    title: String,
    desc: String,
    onClose: () -> Unit,
) {
    val colors = COUITheme.colorScheme
    val accent = if (success) colors.success else colors.error
    Card(
        colors = CardDefaults.defaultColors(
            color = accent.copy(alpha = if (colors.isDark) 0.16f else 0.10f),
        ),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 6.dp),
    ) {
        Row(
            modifier = Modifier.padding(start = 16.dp, end = 10.dp, top = 12.dp, bottom = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = if (success) COUIIcons.Ok else COUIIcons.Close,
                contentDescription = null,
                tint = accent,
                modifier = Modifier.size(24.dp),
            )
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = COUITheme.textStyles.bodyL,
                    color = colors.labelPrimary,
                )
                if (desc.isNotEmpty()) {
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = desc,
                        style = COUITheme.textStyles.bodyS,
                        color = colors.labelSecondary,
                    )
                }
            }
            Spacer(Modifier.width(8.dp))
            CouiCircleIconButton(
                onClick = onClose,
                size = 34.dp,
                tonal = false,
                contentDescription = stringResource(R.string.au_action_close),
            ) {
                Icon(
                    imageVector = COUIIcons.Close,
                    contentDescription = null,
                    tint = colors.labelTertiary,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
    }
}

/** 输入框辅助说明（对应原版 TextInputLayout 的 helperText）。 */
@Composable
private fun FieldHint(text: String) {
    Text(
        text = text,
        style = COUITheme.textStyles.bodyXS,
        color = COUITheme.colorScheme.labelTertiary,
    )
}

/** 定制化 COUI 步进器行：用于碟序 / 曲序数值增减，边界自动禁用并带触感反馈。 */
@Composable
private fun CouiStepperRow(
    label: String,
    value: Int,
    min: Int,
    max: Int,
    onChange: (Int) -> Unit,
) {
    val colors = COUITheme.colorScheme
    val shape = RoundedCornerShape(16.dp)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(colors.backgroundWithCard)
            .border(1.dp, colors.divider.copy(alpha = 0.55f), shape)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            style = COUITheme.textStyles.bodyL,
            color = colors.labelPrimary,
            modifier = Modifier.weight(1f),
        )
        CouiCircleIconButton(
            onClick = { if (value > min) onChange(value - 1) },
            enabled = value > min,
            size = 34.dp,
            tonal = true,
            contentDescription = stringResource(R.string.a11y_stepper_decrease, label),
        ) {
            Text(
                text = "−",
                style = COUITheme.textStyles.bodyL,
                color = if (value > min) colors.labelPrimary else colors.labelTertiary,
            )
        }
        Text(
            text = value.toString(),
            style = COUITheme.textStyles.bodyL,
            color = colors.primary,
            textAlign = TextAlign.Center,
            modifier = Modifier.width(42.dp),
        )
        CouiCircleIconButton(
            onClick = { if (value < max) onChange(value + 1) },
            enabled = value < max,
            size = 34.dp,
            tonal = true,
            contentDescription = stringResource(R.string.a11y_stepper_increase, label),
        ) {
            Icon(
                imageVector = COUIIcons.Add,
                contentDescription = null,
                tint = if (value < max) colors.labelPrimary else colors.labelTertiary,
                modifier = Modifier.size(18.dp),
            )
        }
    }
}

@Composable
private fun CoverPreview(path: String, version: Int) {
    val bitmap by produceState<Bitmap?>(initialValue = null, path, version) {
        value = if (path.isEmpty()) {
            null
        } else {
            withContext(Dispatchers.IO) { BitmapFactory.decodeFile(path) }
        }
    }
    val colors = COUITheme.colorScheme
    val placeholderBg = colors.labelPrimary.copy(alpha = if (colors.isDark) 0.08f else 0.05f)
    Box(
        modifier = Modifier
            .size(104.dp)
            .clip(RoundedCornerShape(20.dp))
            .background(placeholderBg),
        contentAlignment = Alignment.Center,
    ) {
        val loaded = bitmap
        if (loaded != null && !loaded.isRecycled) {
            val image = remember(loaded) { loaded.asImageBitmap() }
            Image(
                bitmap = image,
                contentDescription = stringResource(R.string.a11y_album_cover_preview),
                contentScale = ContentScale.Crop,
                modifier = Modifier.size(104.dp),
            )
        } else {
            Icon(
                imageVector = com.auramusic.wiki.classic.coui.CouiSemanticIcons.Image,
                contentDescription = stringResource(R.string.a11y_album_cover_empty),
                tint = colors.labelTertiary,
                modifier = Modifier.size(32.dp),
            )
        }
    }
}

/** 与 MaterialDatePicker 一致：选择结果表示「所选日期在 UTC 的零点」，避免时区导致日期偏移。 */
private fun utcMillisOf(value: DateValue): Long {
    val calendar = Calendar.getInstance(java.util.TimeZone.getTimeZone("UTC"))
    calendar.set(value.year, value.month - 1, value.day, 0, 0, 0)
    calendar.set(Calendar.MILLISECOND, 0)
    return calendar.timeInMillis
}

private fun dateValueOf(millis: Long?): DateValue {
    val calendar = Calendar.getInstance(java.util.TimeZone.getTimeZone("UTC"))
    if (millis != null && millis > 0) calendar.timeInMillis = millis
    return DateValue(
        calendar.get(Calendar.YEAR),
        calendar.get(Calendar.MONTH) + 1,
        calendar.get(Calendar.DAY_OF_MONTH),
    )
}

private fun formatDateDigits(value: DateValue): String =
    String.format(Locale.US, "%04d%02d%02d", value.year, value.month, value.day)

private fun formatDate(millis: Long): String {
    val format = SimpleDateFormat("yyyy-MM-dd", Locale.getDefault())
    format.timeZone = java.util.TimeZone.getTimeZone("UTC")
    return format.format(Date(millis))
}

/** 一次状态变更对应的只读快照。 */
private class UploadUi(state: AlbumUploadState) {
    val targetArtist: AlbumDraft.Artist? = state.targetArtist
    val invalidField: String = state.invalidField
    val albumArtists: List<AlbumDraft.Artist> = state.albumArtists
    val removedAlbumArtists: List<AlbumDraft.Artist> = state.removedAlbumArtists
    val targetSuggestions: List<AlbumDraft.Artist> = state.targetSuggestions
    val artistResults: List<AlbumDraft.Artist> = state.artistResults
    val artistSearching: Boolean = state.artistSearching
    val artistSearched: Boolean = state.artistSearched
    val publishTime: Long? = state.publishTime
    val languages: Set<String> = LinkedHashSet(state.languages)
    val tags: List<AlbumDraft.Tag> = ArrayList(state.tags)
    val styleTags: List<AlbumDraft.Tag> = state.styleTags
    val styleTagsLoading: Boolean = state.styleTagsLoading
    val songs: List<AlbumDraft.Song> = ArrayList(state.songs)
    val coverSquareFile: java.io.File? = state.coverSquareFile
    val coverUploaded: Boolean = state.coverNos != null
    val coverVersion: Int = state.coverVersion
    val submitResetToken: Int = state.submitResetToken
    val coverUploading: Boolean = state.coverUploading
    val coverPercent: Int = state.coverPercent
    val coverError: String = state.coverError
    val status: String = state.status
    val submitting: Boolean = state.submitting
    val importing: Boolean = state.importing
    val importedCount: Int = state.importedCount
    val bannerKind: Int = state.bannerKind
    val bannerTitle: String = state.bannerTitle
    val bannerDesc: String = state.bannerDesc
}
