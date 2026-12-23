package com.auramusic.wiki.classic

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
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
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.auramusic.wiki.classic.coui.CouiBottomSheet
import com.auramusic.wiki.classic.coui.CouiDotsState
import com.auramusic.wiki.classic.coui.CouiSemanticIcons
import com.auramusic.wiki.classic.coui.couiOfficialTouchMotion
import com.auramusic.wiki.classic.coui.couiSheetBottomInsetPadding
import com.auramusic.wiki.classic.coui.panelBlur
import io.github.suqi8.coui.kmp.blur.MaterialBlurDefaults
import io.github.suqi8.coui.kmp.basic.Checkbox
import io.github.suqi8.coui.kmp.basic.HorizontalDivider
import io.github.suqi8.coui.kmp.basic.Text
import io.github.suqi8.coui.kmp.theme.COUITheme

/**
 * COUI 声云「曲目选择与元数据」顶层懒加载段：
 * - 将展开后的曲目行提升为 LazyColumn 顶层 itemsIndexed，50+ 首大歌单也能零卡顿滑动；
 * - 单曲 Set（tracks.size <= 1）自动收起多选复选框与快捷选曲芯片，点击或长按直接查看元数据详情；
 * - 多曲目 Set 展开底部附带内联操作栏（下载/续下所选 + 传入所选），无需跨屏翻找底部按钮。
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

    item(key = "dl_tracks_header") {
        val colors = COUITheme.colorScheme
        val bottomRadius by androidx.compose.animation.core.animateDpAsState(
            targetValue = if (expanded) 0.dp else 20.dp,
            animationSpec = spring(
                dampingRatio = Spring.DampingRatioNoBouncy,
                stiffness = Spring.StiffnessMediumLow,
            ),
            label = "dlTrackHeaderRadius",
        )
        val headerShape = RoundedCornerShape(
            topStart = 20.dp,
            topEnd = 20.dp,
            bottomStart = bottomRadius,
            bottomEnd = bottomRadius,
        )
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .padding(top = 6.dp, bottom = if (expanded) 0.dp else 6.dp)
                .clip(headerShape)
                .background(colors.cardBackground)
                .padding(
                    start = 16.dp,
                    end = 16.dp,
                    top = 16.dp,
                    bottom = if (expanded) 10.dp else 16.dp,
                ),
        ) {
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
                PageActionButton(
                    text = stringResource(
                        if (isMultiTrack) {
                            if (expanded) R.string.sc_track_picker_collapse
                            else R.string.sc_track_picker_expand
                        } else {
                            if (expanded) R.string.sc_track_meta_collapse
                            else R.string.sc_track_meta_expand
                        },
                    ),
                    kind = PageActionKind.Tonal,
                    accent = colors.primary,
                    small = true,
                    singleLine = true,
                    onClick = onToggleExpanded,
                )
            }
            if (expanded) {
                if (isMultiTrack) {
                    Spacer(Modifier.height(12.dp))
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
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    text = stringResource(
                        if (isMultiTrack) R.string.sc_track_picker_hint
                        else R.string.sc_track_single_hint,
                    ),
                    style = COUITheme.textStyles.bodyXS,
                    color = colors.labelTertiary,
                )
            }
        }
    }

    if (expanded) {
        itemsIndexed(
            items = playlist.tracks,
            key = { idx, item -> "dl_track_${item.id}_${item.url}_$idx" },
        ) { idx, item ->
            val colors = COUITheme.colorScheme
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
            val rowTint by animateColorAsState(
                targetValue = if (isMultiTrack && isSelected) {
                    colors.primary.copy(alpha = if (colors.isDark) 0.08f else 0.05f)
                } else {
                    Color.Transparent
                },
                animationSpec = tween(durationMillis = 160),
                label = "dlTrackSelectedTint",
            )
            Column(
                modifier = Modifier
                    .animateItem(
                        fadeInSpec = tween(durationMillis = 160),
                        fadeOutSpec = tween(durationMillis = 120),
                        placementSpec = spring(
                            dampingRatio = Spring.DampingRatioNoBouncy,
                            stiffness = Spring.StiffnessMediumLow,
                        ),
                    )
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .background(colors.cardBackground)
                    .padding(horizontal = 16.dp),
            ) {
                if (idx > 0) HorizontalDivider(color = colors.divider)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(rowTint)
                        .couiOfficialTouchMotion(
                            enabled = !busy,
                        )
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
                        .padding(vertical = 8.dp, horizontal = 2.dp),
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
                                maxLines = 3,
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
                            kind = if (isDirect) PageActionKind.Tonal else PageActionKind.Neutral,
                            accent = if (isDirect) colors.orange else Color.Unspecified,
                            enabled = !busy,
                            small = true,
                            singleLine = true,
                            onClick = { onDownloadSingle(item) },
                        )
                    }
                }
            }
        }

        item(key = "dl_tracks_footer") {
            val colors = COUITheme.colorScheme
            val footerShape = RoundedCornerShape(
                topStart = 0.dp,
                topEnd = 0.dp,
                bottomStart = 20.dp,
                bottomEnd = 20.dp,
            )
            val rimLight = com.auramusic.wiki.classic.AppearanceManager.couiRimLightEnabled(LocalContext.current)
            val rimColor = if (colors.isDark) Color.White.copy(alpha = 0.08f) else colors.divider.copy(alpha = 0.55f)
            Column(
                modifier = Modifier
                    .animateItem(
                        fadeInSpec = tween(durationMillis = 160),
                        fadeOutSpec = tween(durationMillis = 120),
                        placementSpec = spring(
                            dampingRatio = Spring.DampingRatioNoBouncy,
                            stiffness = Spring.StiffnessMediumLow,
                        ),
                    )
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .padding(bottom = 6.dp)
                    .clip(footerShape)
                    .background(colors.cardBackground)
                    .then(
                        if (rimLight) Modifier.border(0.75.dp, rimColor, footerShape) else Modifier,
                    )
                    .padding(
                        start = 16.dp,
                        end = 16.dp,
                        top = if (isMultiTrack) 8.dp else 4.dp,
                        bottom = if (isMultiTrack) 16.dp else 12.dp,
                    ),
            ) {
                if (isMultiTrack) {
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

/**
 * COUI 单曲元数据详情与一键复制抽屉（长按曲目行 / 点击单曲 Set 行唤起）。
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
        val copyText: (String, String) -> Unit = { label, text ->
            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
            cm?.setPrimaryClip(ClipData.newPlainText(label, text))
            onCopied(context.getString(R.string.sc_track_copied, label))
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .couiSheetBottomInsetPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                text = if (trackNo > 0) "$trackNo. $titleText" else titleText,
                style = COUITheme.textStyles.headlineXS.copy(fontFamily = ClassicDisplayFontFamily),
                color = colors.labelPrimary,
            )
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                if (preferredArtist.isNotEmpty()) {
                    TrackMetaKvRow(stringResource(R.string.sc_track_detail_artist), preferredArtist)
                }
                if (showUploader) {
                    TrackMetaKvRow(stringResource(R.string.sc_track_detail_uploader), uploader)
                }
                if (item.durationMs > 0L) {
                    val totalSec = item.durationMs / 1000L
                    val dur = String.format(java.util.Locale.US, "%d:%02d", totalSec / 60L, totalSec % 60L)
                    TrackMetaKvRow(stringResource(R.string.sc_track_detail_duration), dur)
                }
                if (dateText.isNotEmpty()) {
                    TrackMetaKvRow(stringResource(R.string.sc_track_detail_date), dateText)
                }
                if (genreText.isNotEmpty()) {
                    TrackMetaKvRow(stringResource(R.string.sc_track_detail_genre), genreText)
                }
            }
            if (descText.isNotEmpty()) {
                HorizontalDivider(color = colors.divider)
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
                        .heightIn(max = 220.dp)
                        .verticalScroll(rememberScrollState()),
                )
            }
            HorizontalDivider(color = colors.divider)
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (titleText.isNotEmpty()) {
                    val lbl = stringResource(R.string.sc_track_copy_title)
                    PageActionButton(
                        text = lbl,
                        kind = PageActionKind.Tonal,
                        accent = colors.primary,
                        small = true,
                        singleLine = true,
                        onClick = { copyText(lbl, titleText) },
                    )
                }
                if (preferredArtist.isNotEmpty()) {
                    val lbl = stringResource(R.string.sc_track_copy_artist)
                    PageActionButton(
                        text = lbl,
                        kind = PageActionKind.Tonal,
                        accent = colors.azure,
                        small = true,
                        singleLine = true,
                        onClick = { copyText(lbl, preferredArtist) },
                    )
                }
                if (artistTitleCombo.isNotEmpty() && preferredArtist.isNotEmpty() && titleText.isNotEmpty()) {
                    val lbl = stringResource(R.string.sc_track_copy_artist_title)
                    PageActionButton(
                        text = lbl,
                        kind = PageActionKind.Neutral,
                        small = true,
                        singleLine = true,
                        onClick = { copyText(lbl, artistTitleCombo) },
                    )
                }
                if (descText.isNotEmpty()) {
                    val lbl = stringResource(R.string.sc_track_copy_desc)
                    PageActionButton(
                        text = lbl,
                        kind = PageActionKind.Neutral,
                        small = true,
                        singleLine = true,
                        onClick = { copyText(lbl, descText) },
                    )
                }
                if (item.url.isNotBlank()) {
                    val lbl = stringResource(R.string.sc_track_copy_link)
                    PageActionButton(
                        text = lbl,
                        kind = PageActionKind.Neutral,
                        small = true,
                        singleLine = true,
                        onClick = { copyText(lbl, item.url) },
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
        horizontalArrangement = Arrangement.spacedBy(8.dp),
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
