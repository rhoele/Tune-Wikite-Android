package com.auramusic.wiki.classic

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.auramusic.wiki.classic.coui.CouiBottomSheet
import com.auramusic.wiki.classic.coui.CouiDotsState
import com.auramusic.wiki.classic.coui.CouiMorphExpandIcon
import com.auramusic.wiki.classic.coui.CouiSemanticIcons
import com.auramusic.wiki.classic.coui.couiOfficialTouchMotion
import com.auramusic.wiki.classic.coui.couiSheetBottomInsetPadding
import com.auramusic.wiki.classic.coui.panelBlur
import com.auramusic.wiki.classic.coui.rememberCopyFeedbackState
import io.github.suqi8.coui.kmp.basic.ButtonDefaults
import io.github.suqi8.coui.kmp.basic.Card
import io.github.suqi8.coui.kmp.basic.Checkbox
import io.github.suqi8.coui.kmp.basic.HorizontalDivider
import io.github.suqi8.coui.kmp.basic.Text
import io.github.suqi8.coui.kmp.blur.MaterialBlurDefaults
import io.github.suqi8.coui.kmp.theme.COUITheme

private const val COUI_TRACK_PAGE_CHUNK = 25

/**
 * COUI 声云「曲目选择与元数据」一体化官方卡片：
 * - 完整复用 COUI 官方 [Card] 连续曲率大圆角材质，彻底消除拆分卡片导致的断层、残缺边框与闪烁；
 * - 展开 / 收起统一使用单节奏 [AnimatedVisibility] + [CouiMorphExpandIcon] 弹簧旋转箭头；
 * - 内部按 25 首分块渐进渲染（超出时提供「展开更多 / 展开全部」），兼顾 50–100 首大歌单流畅度；
 * - 曲目行不再挂载 `claimDrag = true` 抢夺纵向滚动手势，分割线按 COUI 规范缩进对齐曲名；
 * - 单曲 Set 自动收起冗余多选控件；长按任意曲目（单曲点击/长按）可唤起 [CouiTrackDetailSheet]。
 */
@OptIn(ExperimentalFoundationApi::class)
internal fun LazyListScope.couiSoundCloudTrackPicker(
    playlist: SoundCloudSetClient.Set,
    isMultiTrack: Boolean,
    expanded: Boolean,
    busy: Boolean,
    audioDownloading: Boolean,
    statusDotsState: CouiDotsState,
    selectedTrackUrls: Set<String>,
    cachedTrackUrls: Set<String>,
    directTrackUrls: Set<String>,
    localAudioCount: Int,
    directCount: Int,
    handoffAudioCount: Int,
    hasAudio: Boolean,
    audioLabel: String,
    canDownloadAudio: Boolean,
    onToggleExpanded: () -> Unit,
    onSelectAll: () -> Unit,
    onSelectDirect: () -> Unit,
    onInvert: () -> Unit,
    onClear: () -> Unit,
    onToggleTrack: (String) -> Unit,
    onDownloadSingle: (SoundCloudSetClient.Track) -> Unit,
    onDownloadSelected: () -> Unit,
    onTransferSelected: () -> Unit,
    onShowDetail: (Int, SoundCloudSetClient.Track) -> Unit,
) {
    item(key = "dl_tracks_card") {
        val colors = COUITheme.colorScheme
        val downloadableCount = maxOf(0, playlist.tracks.size - playlist.previewCount)
        val selectedCount = playlist.tracks.count { !it.previewOnly && it.url in selectedTrackUrls }
        val summaryLine = buildString {
            if (isMultiTrack) {
                append("已选 ").append(selectedCount).append('/').append(downloadableCount).append(" 首")
            } else {
                append(playlist.tracks.size).append(" 首")
            }
            if (localAudioCount > 0) {
                append(" · 本地已有 ").append(localAudioCount).append(" 首")
            }
            if (directCount > 0) {
                append(" · 直连 ").append(directCount).append(" 首")
            }
            if (playlist.previewCount > 0) {
                append(" · 仅试听 ").append(playlist.previewCount).append(" 首")
            }
        }

        var visibleLimit by remember(playlist.url, playlist.tracks.size) {
            mutableIntStateOf(COUI_TRACK_PAGE_CHUNK)
        }
        LaunchedEffect(expanded) {
            if (!expanded) {
                visibleLimit = COUI_TRACK_PAGE_CHUNK
            }
        }
        val togglePillBg = colors.primary.copy(alpha = if (colors.isDark) 0.22f else 0.12f)

        Card(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 6.dp),
        ) {
            Column(Modifier.padding(16.dp)) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .clickable(onClick = onToggleExpanded)
                        .padding(vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        PageSectionHeader(
                            title = stringResource(
                                if (isMultiTrack) R.string.sc_track_picker_title
                                else R.string.sc_track_meta_title,
                            ),
                            desc = summaryLine,
                            iconVector = CouiSemanticIcons.Playlist,
                            accent = colors.primary,
                        )
                    }
                    Spacer(Modifier.width(8.dp))
                    Row(
                        modifier = Modifier
                            .couiOfficialTouchMotion(enabled = true, pressScaleEnabled = true, claimDrag = true)
                            .clip(CircleShape)
                            .background(togglePillBg)
                            .clickable(onClick = onToggleExpanded)
                            .padding(start = 12.dp, end = 8.dp, top = 7.dp, bottom = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = stringResource(
                                if (isMultiTrack) {
                                    if (expanded) R.string.sc_track_picker_collapse
                                    else R.string.sc_track_picker_expand
                                } else {
                                    if (expanded) R.string.sc_track_meta_collapse
                                    else R.string.sc_track_meta_expand
                                },
                            ),
                            style = ButtonDefaults.textStyleSmall(),
                            color = colors.primary,
                            maxLines = 1,
                            softWrap = false,
                        )
                        Spacer(Modifier.width(3.dp))
                        CouiMorphExpandIcon(
                            expanded = expanded,
                            tint = colors.primary,
                            size = 16.dp,
                        )
                    }
                }

                AnimatedVisibility(
                    visible = expanded,
                    enter = fadeIn(tween(150)) + expandVertically(
                        animationSpec = spring(
                            dampingRatio = Spring.DampingRatioNoBouncy,
                            stiffness = Spring.StiffnessMediumLow,
                        ),
                        expandFrom = Alignment.Top,
                    ),
                    exit = fadeOut(tween(120)) + shrinkVertically(
                        animationSpec = tween(180),
                        shrinkTowards = Alignment.Top,
                    ),
                ) {
                    Column(Modifier.padding(top = 12.dp)) {
                        if (isMultiTrack) {
                            FlowRow(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                PageActionButton(
                                    text = stringResource(R.string.sc_track_select_all),
                                    kind = PageActionKind.Neutral,
                                    enabled = !busy,
                                    small = true,
                                    singleLine = true,
                                    onClick = onSelectAll,
                                )
                                if (directCount > 0) {
                                    PageActionButton(
                                        text = stringResource(R.string.sc_track_select_direct),
                                        kind = PageActionKind.Tonal,
                                        accent = colors.orange,
                                        enabled = !busy,
                                        small = true,
                                        singleLine = true,
                                        onClick = onSelectDirect,
                                    )
                                }
                                PageActionButton(
                                    text = stringResource(R.string.sc_track_select_invert),
                                    kind = PageActionKind.Neutral,
                                    enabled = !busy,
                                    small = true,
                                    singleLine = true,
                                    onClick = onInvert,
                                )
                                PageActionButton(
                                    text = stringResource(R.string.sc_track_select_clear),
                                    kind = PageActionKind.Neutral,
                                    enabled = !busy,
                                    small = true,
                                    singleLine = true,
                                    onClick = onClear,
                                )
                            }
                            Spacer(Modifier.height(8.dp))
                        }

                        Text(
                            text = stringResource(
                                if (isMultiTrack) R.string.sc_track_picker_hint
                                else R.string.sc_track_single_hint,
                            ),
                            style = COUITheme.textStyles.bodyXS,
                            color = colors.labelTertiary,
                        )
                        Spacer(Modifier.height(6.dp))

                        val renderCount = minOf(playlist.tracks.size, visibleLimit)
                        val dividerIndent = if (isMultiTrack) 42.dp else 0.dp
                        for (idx in 0 until renderCount) {
                            val item = playlist.tracks[idx]
                            if (idx > 0) {
                                HorizontalDivider(
                                    modifier = Modifier.padding(start = dividerIndent),
                                    color = colors.divider,
                                )
                            }
                            val isSelected = !item.previewOnly && item.url in selectedTrackUrls
                            val isCached = item.url in cachedTrackUrls
                            val isDirect = item.url in directTrackUrls
                            val hasDesc = item.description.isNotBlank()
                            val metaLine = SoundCloudDownloadStatus.formatTrackMetadata(
                                item.artist,
                                item.mainArtist,
                                item.durationMs,
                                item.releaseDate.ifBlank { playlist.releaseDate },
                                item.genre.ifBlank { playlist.genre },
                            )

                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .combinedClickable(
                                        onClick = {
                                            if (isMultiTrack) {
                                                if (!item.previewOnly && !busy) {
                                                    onToggleTrack(item.url)
                                                }
                                            } else {
                                                onShowDetail(idx + 1, item)
                                            }
                                        },
                                        onLongClick = { onShowDetail(idx + 1, item) },
                                    )
                                    .padding(vertical = 7.dp, horizontal = 2.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                if (isMultiTrack) {
                                    Checkbox(
                                        state = ToggleableState(isSelected),
                                        onClick = { onToggleTrack(item.url) },
                                        enabled = !item.previewOnly && !busy,
                                    )
                                    Spacer(Modifier.width(10.dp))
                                }
                                Column(Modifier.weight(1f)) {
                                    Text(
                                        text = "${idx + 1}. ${item.title.ifBlank { item.url }}",
                                        style = COUITheme.textStyles.bodyM.copy(fontFamily = ClassicDisplayFontFamily),
                                        color = if (item.previewOnly) colors.labelTertiary else colors.labelPrimary,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    if (metaLine.isNotEmpty()) {
                                        Spacer(Modifier.height(2.dp))
                                        Text(
                                            text = metaLine,
                                            style = COUITheme.textStyles.bodyXS.copy(fontFamily = ClassicDisplayFontFamily),
                                            color = colors.labelTertiary,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                    if (item.previewOnly || isDirect || isCached || hasDesc) {
                                        Spacer(Modifier.height(4.dp))
                                        FlowRow(
                                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                                            verticalArrangement = Arrangement.spacedBy(4.dp),
                                        ) {
                                            if (item.previewOnly) {
                                                PagePill(
                                                    text = stringResource(R.string.sc_badge_preview_only),
                                                    accent = colors.orange,
                                                )
                                            } else if (isDirect) {
                                                PagePill(
                                                    text = stringResource(R.string.sc_badge_direct_fallback),
                                                    accent = colors.orange,
                                                )
                                            } else if (isCached) {
                                                PagePill(
                                                    text = stringResource(R.string.sc_badge_local_cached),
                                                    accent = colors.green,
                                                )
                                            }
                                            if (hasDesc) {
                                                PagePill(
                                                    text = stringResource(R.string.sc_badge_has_desc),
                                                    accent = colors.azure,
                                                )
                                            }
                                        }
                                    }
                                }
                                if (!item.previewOnly) {
                                    Spacer(Modifier.width(8.dp))
                                    PageActionButton(
                                        text = if (isCached) stringResource(R.string.sc_failure_retry) else "下载",
                                        kind = PageActionKind.Tonal,
                                        accent = when {
                                            isDirect -> colors.orange
                                            isCached -> colors.azure
                                            else -> colors.primary
                                        },
                                        enabled = !busy,
                                        small = true,
                                        singleLine = true,
                                        onClick = { onDownloadSingle(item) },
                                    )
                                }
                            }
                        }

                        val hiddenCount = playlist.tracks.size - renderCount
                        if (hiddenCount > 0) {
                            Spacer(Modifier.height(8.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                PageActionButton(
                                    text = stringResource(R.string.sc_track_load_more, hiddenCount),
                                    kind = PageActionKind.Tonal,
                                    accent = colors.primary,
                                    small = true,
                                    singleLine = true,
                                    modifier = Modifier.weight(1f),
                                    onClick = { visibleLimit += COUI_TRACK_PAGE_CHUNK },
                                )
                                PageActionButton(
                                    text = stringResource(R.string.sc_track_load_all),
                                    kind = PageActionKind.Neutral,
                                    small = true,
                                    singleLine = true,
                                    onClick = { visibleLimit = playlist.tracks.size },
                                )
                            }
                        }

                        if (isMultiTrack) {
                            Spacer(Modifier.height(10.dp))
                            HorizontalDivider(color = colors.divider)
                            Spacer(Modifier.height(12.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                PageActionButton(
                                    text = audioLabel,
                                    iconVector = CouiSemanticIcons.FileDownloads,
                                    busy = audioDownloading,
                                    busyState = statusDotsState,
                                    kind = PageActionKind.Primary,
                                    enabled = canDownloadAudio,
                                    small = true,
                                    singleLine = true,
                                    modifier = Modifier.weight(1f),
                                    onClick = onDownloadSelected,
                                )
                                PageActionButton(
                                    text = if (handoffAudioCount > 0) {
                                        stringResource(R.string.sc_track_action_handoff_selected, handoffAudioCount)
                                    } else {
                                        stringResource(R.string.sc_handoff_audio_selected_not_ready)
                                    },
                                    iconVector = CouiSemanticIcons.Upload,
                                    kind = PageActionKind.Tonal,
                                    accent = colors.green,
                                    enabled = hasAudio && !busy,
                                    small = true,
                                    singleLine = true,
                                    modifier = Modifier.weight(1f),
                                    onClick = onTransferSelected,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * COUI 单曲元数据详情与一键复制抽屉（长按曲目行 / 点击单曲 Set 行唤起）：
 * - 接入 COUI 材质磨砂与边框、结构化分组卡片及 [CouiMorphCopyIcon] 复制对勾动效。
 */
@Composable
internal fun CouiTrackDetailSheet(
    detail: Pair<Int, SoundCloudSetClient.Track>?,
    playlist: SoundCloudSetClient.Set?,
    onCopied: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val colors = COUITheme.colorScheme
    val trackNo = detail?.first ?: 0
    val item = detail?.second
    val sheetBlur = panelBlur(MaterialBlurDefaults::dialog)
    CouiBottomSheet(
        show = item != null,
        onDismissRequest = onDismiss,
        title = stringResource(R.string.sc_track_detail_title),
        showDragHandle = true,
        enablePullUp = false,
        backgroundModifier = sheetBlur?.backgroundModifier ?: Modifier,
        backgroundColor = sheetBlur?.backgroundColor ?: colors.backgroundElevatedWithCard,
        materialStroke = sheetBlur != null,
    ) {
        if (item == null) return@CouiBottomSheet
        val titleText = item.title.ifBlank { item.url }
        val preferredArtist = SoundCloudDownloadStatus.preferredCopyArtist(item.artist, item.mainArtist)
        val uploader = item.artist.trim()
        val showUploader = uploader.isNotEmpty() &&
            !SoundCloudDownloadStatus.mainArtistIncludesUploader(preferredArtist, uploader)
        val dateText = SoundCloudDownloadStatus.normalizeDateOnly(
            item.releaseDate.ifBlank { playlist?.releaseDate.orEmpty() },
        )
        val genreText = item.genre.ifBlank { playlist?.genre.orEmpty() }.trim()
        val descText = item.description.trim()
        val artistTitleCombo = SoundCloudDownloadStatus.formatArtistAndTitleCopy(
            item.artist,
            item.mainArtist,
            titleText,
        )

        val copyTitleState = rememberCopyFeedbackState()
        val copyArtistState = rememberCopyFeedbackState()
        val copyComboState = rememberCopyFeedbackState()
        val copyDescState = rememberCopyFeedbackState()
        val copyLinkState = rememberCopyFeedbackState()

        val copyText: (String, String, com.auramusic.wiki.classic.coui.CopyFeedbackState) -> Unit = { label, text, fb ->
            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
            cm?.setPrimaryClip(ClipData.newPlainText(label, text))
            fb.trigger()
            onCopied(context.getString(R.string.sc_track_copied, label))
        }

        val metaRows = buildList {
            if (preferredArtist.isNotEmpty()) {
                add(stringResource(R.string.sc_track_detail_artist) to preferredArtist)
            }
            if (showUploader) {
                add(stringResource(R.string.sc_track_detail_uploader) to uploader)
            }
            if (item.durationMs > 0L) {
                val totalSec = item.durationMs / 1000L
                val dur = String.format(java.util.Locale.US, "%d:%02d", totalSec / 60L, totalSec % 60L)
                add(stringResource(R.string.sc_track_detail_duration) to dur)
            }
            if (dateText.isNotEmpty()) {
                add(stringResource(R.string.sc_track_detail_date) to dateText)
            }
            if (genreText.isNotEmpty()) {
                add(stringResource(R.string.sc_track_detail_genre) to genreText)
            }
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .couiSheetBottomInsetPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = if (trackNo > 0) "$trackNo. $titleText" else titleText,
                style = COUITheme.textStyles.headlineXS.copy(fontFamily = ClassicDisplayFontFamily),
                color = colors.labelPrimary,
            )

            if (metaRows.isNotEmpty()) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(colors.container4)
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                ) {
                    metaRows.forEachIndexed { i, (label, value) ->
                        if (i > 0) {
                            HorizontalDivider(
                                modifier = Modifier.padding(vertical = 6.dp),
                                color = colors.divider,
                            )
                        }
                        TrackMetaKvRow(label, value)
                    }
                }
            }

            if (descText.isNotEmpty()) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(colors.container4)
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = stringResource(R.string.sc_track_detail_desc),
                        style = COUITheme.textStyles.bodyS,
                        color = colors.labelSecondary,
                    )
                    Text(
                        text = descText,
                        style = COUITheme.textStyles.bodyS.copy(fontFamily = ClassicDisplayFontFamily),
                        color = colors.labelPrimary,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 200.dp)
                            .verticalScroll(rememberScrollState()),
                    )
                }
            }

            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (titleText.isNotEmpty()) {
                    val lbl = stringResource(R.string.sc_track_copy_title)
                    PageActionButton(
                        text = lbl,
                        iconVector = CouiSemanticIcons.Copy,
                        copied = copyTitleState.copied,
                        kind = PageActionKind.Tonal,
                        accent = colors.primary,
                        small = true,
                        singleLine = true,
                        onClick = { copyText(lbl, titleText, copyTitleState) },
                    )
                }
                if (preferredArtist.isNotEmpty()) {
                    val lbl = stringResource(R.string.sc_track_copy_artist)
                    PageActionButton(
                        text = lbl,
                        iconVector = CouiSemanticIcons.Copy,
                        copied = copyArtistState.copied,
                        kind = PageActionKind.Tonal,
                        accent = colors.azure,
                        small = true,
                        singleLine = true,
                        onClick = { copyText(lbl, preferredArtist, copyArtistState) },
                    )
                }
                if (artistTitleCombo.isNotEmpty() && preferredArtist.isNotEmpty() && titleText.isNotEmpty()) {
                    val lbl = stringResource(R.string.sc_track_copy_artist_title)
                    PageActionButton(
                        text = lbl,
                        iconVector = CouiSemanticIcons.Copy,
                        copied = copyComboState.copied,
                        kind = PageActionKind.Neutral,
                        small = true,
                        singleLine = true,
                        onClick = { copyText(lbl, artistTitleCombo, copyComboState) },
                    )
                }
                if (descText.isNotEmpty()) {
                    val lbl = stringResource(R.string.sc_track_copy_desc)
                    PageActionButton(
                        text = lbl,
                        iconVector = CouiSemanticIcons.Copy,
                        copied = copyDescState.copied,
                        kind = PageActionKind.Neutral,
                        small = true,
                        singleLine = true,
                        onClick = { copyText(lbl, descText, copyDescState) },
                    )
                }
                if (item.url.isNotBlank()) {
                    val lbl = stringResource(R.string.sc_track_copy_link)
                    PageActionButton(
                        text = lbl,
                        iconVector = CouiSemanticIcons.Copy,
                        copied = copyLinkState.copied,
                        kind = PageActionKind.Neutral,
                        small = true,
                        singleLine = true,
                        onClick = { copyText(lbl, item.url, copyLinkState) },
                    )
                }
            }
        }
    }
}

@Composable
private fun TrackMetaKvRow(label: String, value: String) {
    val colors = COUITheme.colorScheme
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Text(
            text = label,
            style = COUITheme.textStyles.bodyS,
            color = colors.labelTertiary,
        )
        Text(
            text = value,
            style = COUITheme.textStyles.bodyS.copy(fontFamily = ClassicDisplayFontFamily),
            color = colors.labelPrimary,
            modifier = Modifier.weight(1f),
        )
    }
}
