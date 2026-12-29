package com.auramusic.wiki.classic

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.auramusic.wiki.classic.coui.CouiBottomSheet
import com.auramusic.wiki.classic.coui.couiSheetFadingEdges
import io.github.suqi8.coui.kmp.basic.HorizontalDivider
import io.github.suqi8.coui.kmp.basic.Icon
import io.github.suqi8.coui.kmp.basic.Text
import io.github.suqi8.coui.kmp.layout.BottomSheetDefaults
import io.github.suqi8.coui.kmp.theme.COUITheme
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import org.json.JSONArray
import org.json.JSONObject

/**
 * 贡献表单预览抽屉（COUI 版）。
 *
 * 字段与分组和原版 `ContributionFormSheet` 保持一致：基本信息、提交内容（歌词 / 翻译正文、
 * 逐字段审核结果、补充专辑表单）；底部动作复用 `ContributionActions` / `WikiLinks`，
 * 不复制业务实现。
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun CouiContributionFormSheet(
    item: Contribution,
    show: Boolean = true,
    onDismiss: () -> Unit,
    onAudioPreview: (Contribution) -> Unit,
) {
    val context = LocalContext.current
    val activity = context as? android.app.Activity
    val colors = COUITheme.colorScheme
    var resolvedTick by remember(item.stableKey()) { mutableIntStateOf(0) }

    // 打开已通过补充专辑表单时，后台静默定位真实新专辑 ID 并实时刷新基本信息与底部入口
    androidx.compose.runtime.LaunchedEffect(item.stableKey(), show) {
        if (show) {
            AlbumTargetResolver.prefetchAlbumIdAsync(context, item) { id ->
                if (id > 0L) resolvedTick++
            }
        }
    }
    @Suppress("UNUSED_EXPRESSION")
    resolvedTick

    val compactFormLand = com.auramusic.wiki.classic.coui.isCompactLandscape()
    val useTwoPaneForm = com.auramusic.wiki.classic.coui.couiUseTwoPaneSheet()
    val formSheetMaxW = if (useTwoPaneForm) {
        com.auramusic.wiki.classic.coui.couiTwoPaneSheetMaxWidth()
    } else {
        com.auramusic.wiki.classic.coui.couiResponsiveSheetMaxWidth()
    }
    CouiBottomSheet(
        show = show,
        title = item.displayName(),
        sheetMaxWidth = formSheetMaxW,
        showInMaxHeight = false,
        showDragHandle = true,
        enablePullUp = false,
        backgroundColor = BottomSheetDefaults.backgroundColor(),
        onDismissRequest = onDismiss,
    ) {
        val basicInfoItems: LazyListScope.() -> Unit = {
                item {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .background(colors.container4)
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            PagePill(
                                text = Contribution.statusName(item.status),
                                accent = formStatusAccent(item.status),
                            )
                            val typeLabel = NetEaseWikiClient.typeLabelRes(item.routeType())
                            if (typeLabel != 0) {
                                PagePill(
                                    text = stringResource(typeLabel),
                                    accent = colors.azure,
                                )
                            }
                            val artistLabel = item.displayArtist()
                            val showArtistText = artistLabel.isNotEmpty() ||
                                item.routeType() != NetEaseWikiClient.TYPE_ARTIST
                            if (showArtistText) {
                                Text(
                                    text = artistLabel.ifEmpty {
                                        stringResource(R.string.form_unknown_artist)
                                    },
                                    style = COUITheme.textStyles.bodyS,
                                    color = colors.labelSecondary,
                                    modifier = Modifier.weight(1f, fill = false),
                                )
                            }
                        }
                        if (item.rejectReason.isNotBlank()) {
                            Spacer(Modifier.height(10.dp))
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(colors.error.copy(alpha = if (colors.isDark) 0.16f else 0.09f))
                                    .padding(horizontal = 12.dp, vertical = 8.dp),
                            ) {
                                Text(
                                    text = stringResource(R.string.form_field_reject_reason),
                                    style = COUITheme.textStyles.bodyXS,
                                    color = colors.error,
                                )
                                Spacer(Modifier.height(2.dp))
                                Text(
                                    text = item.rejectReason.trim(),
                                    style = COUITheme.textStyles.bodyS,
                                    color = colors.labelPrimary,
                                )
                            }
                        }
                    }
                }

                item {
                    FormSectionTitle(stringResource(R.string.form_section_basic))
                }
                item {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .background(colors.container4)
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                    ) {
                        val shownTargetId = ContributionFormSheet.displayTargetId(item)
                        if (shownTargetId.isNotEmpty()) {
                            FormFieldRow(
                                label = stringResource(ContributionFormSheet.targetFieldLabelRes(item)),
                                value = shownTargetId,
                                onCopy = { copyText(context, shownTargetId) },
                            )
                        }
                        if (item.serverId.isNotBlank()) {
                            FormFieldRow(
                                label = stringResource(R.string.form_field_record),
                                value = item.serverId,
                                onCopy = { copyText(context, item.serverId) },
                            )
                        }
                        if (item.createTime > 0L) {
                            FormFieldRow(
                                label = stringResource(R.string.form_field_submitted),
                                value = formatTime(item.createTime),
                            )
                        }
                        if (item.approveNames.isNotEmpty()) {
                            FormFieldRow(
                                label = stringResource(R.string.form_field_reviewers),
                                value = item.approveNames.joinToString("、"),
                            )
                        }
                        if (item.rejectNames.isNotEmpty()) {
                            FormFieldRow(
                                label = stringResource(R.string.form_field_rejecters),
                                value = item.rejectNames.joinToString("、"),
                                valueColor = colors.error,
                            )
                        }
                        if (item.yunbeiNum > 0) {
                            FormFieldRow(
                                label = stringResource(R.string.form_field_yunbei),
                                value = stringResource(R.string.form_field_yunbei_value, item.yunbeiNum),
                                valueColor = colors.green,
                            )
                        }
                    }
                }

        }
        val contentDetailItems: LazyListScope.() -> Unit = {
                item {
                    FormSectionTitle(stringResource(R.string.form_section_content))
                }

                val lyric = item.lyricContent
                if (!lyric.isNullOrBlank()) {
                    item {
                        Text(
                            text = stringResource(R.string.form_submitted_lyric_note),
                            style = COUITheme.textStyles.bodyXS,
                            color = colors.labelTertiary,
                        )
                    }
                    item {
                        val labelRes = if (item.routeType() == NetEaseWikiClient.TYPE_LYRIC_TRANSLATION) {
                            R.string.form_label_translation
                        } else {
                            R.string.form_label_lyric
                        }
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(16.dp))
                                .background(colors.container4)
                                .padding(14.dp),
                        ) {
                            Text(
                                text = stringResource(labelRes),
                                style = COUITheme.textStyles.bodyL,
                                color = colors.labelPrimary,
                            )
                            Spacer(Modifier.height(8.dp))
                            val plainCopyState = com.auramusic.wiki.classic.coui.rememberCopyFeedbackState()
                            val timelineCopyState = com.auramusic.wiki.classic.coui.rememberCopyFeedbackState()
                            FlowRow(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                PageActionButton(
                                    text = stringResource(R.string.form_copy_plain),
                                    iconVector = com.auramusic.wiki.classic.coui.CouiSemanticIcons.Lyrics,
                                    copied = plainCopyState.copied,
                                    kind = PageActionKind.Tonal,
                                    accent = colors.primary,
                                    small = true,
                                    onClick = {
                                        plainCopyState.trigger()
                                        copyText(context, LyricTimeline.stripTimeline(lyric))
                                    },
                                )
                                if (LyricTimeline.hasTimeline(lyric)) {
                                    PageActionButton(
                                        text = stringResource(R.string.form_copy_timeline),
                                        iconVector = com.auramusic.wiki.classic.coui.CouiSemanticIcons.LyricsTimeline,
                                        copied = timelineCopyState.copied,
                                        kind = PageActionKind.Tonal,
                                        accent = colors.azure,
                                        small = true,
                                        onClick = {
                                            timelineCopyState.trigger()
                                            copyText(context, lyric)
                                        },
                                    )
                                }
                            }
                            Spacer(Modifier.height(10.dp))
                            Text(
                                text = lyric,
                                style = COUITheme.textStyles.bodyS,
                                color = colors.labelPrimary,
                            )
                        }
                    }
                } else if (item.detailRows.isNotEmpty()) {
                    if (item.routeType() != NetEaseWikiClient.TYPE_ALBUM_SUPPLEMENT) {
                        item {
                            Text(
                                text = stringResource(R.string.form_no_original_note),
                                style = COUITheme.textStyles.bodyXS,
                                color = colors.labelTertiary,
                            )
                        }
                    }
                    var albumRendered = false
                    item.detailRows.forEach { row ->
                        val albumJson = firstAlbumJson(row)
                        if (albumJson != null) {
                            if (!albumRendered) {
                                albumRendered = true
                                item {
                                    AlbumFormBlock(albumJson)
                                }
                            }
                        } else {
                            item {
                                DetailRowBlock(row)
                            }
                        }
                    }
                } else {
                    item {
                        Text(
                            text = stringResource(R.string.form_generic_missing),
                            style = COUITheme.textStyles.bodyS,
                            color = colors.labelTertiary,
                        )
                    }
                }
        }
        val actionsBlock: @Composable (Modifier) -> Unit = { actMod ->
            Column(actMod) {
                val id = WikiIdParser.parse(item.targetId)
                val album = ContributionActions.isAlbumTarget(item)
                val playable = (id > 0L || AlbumTargetResolver.cachedAlbumId(item) > 0L) &&
                    ContributionActions.isPlayable(item)
                val resolvedAlbumId = if (album) {
                    if (item.routeType() == NetEaseWikiClient.TYPE_ALBUM_SUPPLEMENT) {
                        AlbumTargetResolver.cachedAlbumId(item)
                    } else {
                        id
                    }
                } else {
                    0L
                }
                var albumSubscribed by remember(item.stableKey(), resolvedAlbumId) {
                    mutableStateOf<Boolean?>(MusicApiClient.peekAlbumSubscribed(resolvedAlbumId))
                }
                androidx.compose.runtime.LaunchedEffect(show, resolvedAlbumId) {
                    if (show && album && resolvedAlbumId > 0L && WikiPrefs.hasCookie(context)) {
                        val fetched = withContext(Dispatchers.IO) {
                            runCatching {
                                MusicApiClient.fetchAlbumSubscribed(
                                    context.applicationContext,
                                    resolvedAlbumId,
                                    Http.CancelToken(),
                                )
                            }.getOrNull()
                        }
                        if (fetched != null) {
                            albumSubscribed = fetched
                        }
                    }
                }
                if (playable && activity != null) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        PageActionButton(
                            text = stringResource(R.string.form_action_playlist),
                            iconVector = com.auramusic.wiki.classic.coui.CouiSemanticIcons.Playlist,
                            kind = PageActionKind.Tonal,
                            accent = colors.azure,
                            modifier = Modifier.weight(1f),
                            onClick = {
                                if (album) {
                                    PlaylistManager.addAlbum(activity, item, activity.window.decorView)
                                } else {
                                    PlaylistManager.addSong(activity, id, item.displayName())
                                }
                            },
                        )
                        PageActionButton(
                            text = stringResource(R.string.form_action_audio),
                            iconVector = com.auramusic.wiki.classic.coui.CouiSemanticIcons.Play,
                            kind = PageActionKind.Tonal,
                            accent = colors.primary,
                            modifier = Modifier.weight(1f),
                            onClick = {
                                onDismiss()
                                onAudioPreview(item)
                            },
                        )
                    }
                    if (album) {
                        Spacer(Modifier.height(8.dp))
                        val isSub = albumSubscribed == true
                        PageActionButton(
                            text = stringResource(
                                if (isSub) R.string.form_action_album_collected
                                else R.string.form_action_collect_album,
                            ),
                            iconVector = if (isSub) {
                                com.auramusic.wiki.classic.coui.CouiSemanticIcons.FavoritesFill
                            } else {
                                com.auramusic.wiki.classic.coui.CouiSemanticIcons.Favorites
                            },
                            kind = PageActionKind.Tonal,
                            accent = if (isSub) colors.green else colors.violet,
                            modifier = Modifier.fillMaxWidth(),
                            onClick = {
                                if (resolvedAlbumId > 0L && albumSubscribed != null) {
                                    ContributionActions.toggleAlbumCollect(
                                        activity,
                                        resolvedAlbumId,
                                        item.displayName(),
                                        activity.window.decorView,
                                        !isSub,
                                    ) { nextSub ->
                                        albumSubscribed = nextSub
                                    }
                                } else {
                                    ContributionActions.collectAlbum(
                                        activity,
                                        item,
                                        activity.window.decorView,
                                    ) { nextSub ->
                                        albumSubscribed = nextSub
                                    }
                                }
                            },
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PageActionButton(
                        text = stringResource(R.string.form_action_copy_link),
                        iconVector = com.auramusic.wiki.classic.coui.CouiSemanticIcons.Link,
                        kind = PageActionKind.Neutral,
                        modifier = Modifier.weight(1f),
                        onClick = {
                            if (activity != null) {
                                ContributionActions.perform(
                                    activity,
                                    activity.window.decorView,
                                    item,
                                    ContributionAction.COPY_LINK,
                                )
                            }
                        },
                    )
                    PageActionButton(
                        text = stringResource(R.string.form_action_open),
                        iconVector = com.auramusic.wiki.classic.coui.CouiSemanticIcons.OpenExternal,
                        kind = PageActionKind.Primary,
                        modifier = Modifier.weight(1f),
                        onClick = {
                            onDismiss()
                            if (activity != null) {
                                ContributionActions.perform(
                                    activity,
                                    activity.window.decorView,
                                    item,
                                    ContributionAction.OPEN_EXTERNAL,
                                )
                            } else {
                                val url = WikiLinks.urlFor(item)
                                if (url != null) WikiLinks.open(context, url)
                            }
                        },
                    )
                }
            }
        }

        if (useTwoPaneForm) {
            val leftState = androidx.compose.foundation.lazy.rememberLazyListState()
            val rightState = androidx.compose.foundation.lazy.rememberLazyListState()
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .height(com.auramusic.wiki.classic.coui.couiTwoPaneSheetContentHeight(104.dp, 24.dp, 500.dp))
                    .padding(horizontal = 16.dp)
                    .padding(bottom = 12.dp),
            ) {
                Column(Modifier.weight(0.43f).fillMaxHeight().padding(end = 12.dp)) {
                    SelectionContainer(modifier = Modifier.weight(1f).fillMaxWidth()) {
                        LazyColumn(
                            state = leftState,
                            modifier = Modifier.fillMaxSize().couiSheetFadingEdges(leftState),
                            contentPadding = PaddingValues(top = 4.dp, bottom = 8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) { basicInfoItems() }
                    }
                    actionsBlock(Modifier.fillMaxWidth().padding(top = 8.dp))
                }
                Box(Modifier.fillMaxHeight().width(0.75.dp).background(colors.divider))
                SelectionContainer(Modifier.weight(0.57f).fillMaxHeight().padding(start = 12.dp)) {
                    LazyColumn(
                        state = rightState,
                        modifier = Modifier.fillMaxSize().couiSheetFadingEdges(rightState),
                        contentPadding = PaddingValues(top = 4.dp, bottom = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) { contentDetailItems() }
                }
            }
        } else {
            Column(modifier = Modifier.fillMaxWidth()) {
                val formListState = androidx.compose.foundation.lazy.rememberLazyListState()
                SelectionContainer(Modifier.weight(1f, fill = false).fillMaxWidth()) {
                    LazyColumn(
                        state = formListState,
                        modifier = Modifier.fillMaxWidth()
                            .heightIn(max = if (compactFormLand) 240.dp else 560.dp)
                            .couiSheetFadingEdges(formListState),
                        contentPadding = PaddingValues(start = 24.dp, end = 24.dp, top = 4.dp, bottom = 16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        basicInfoItems()
                        contentDetailItems()
                    }
                }
                actionsBlock(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 24.dp, vertical = 12.dp))
            }
        }
    }
}

@Composable
private fun formStatusAccent(status: Int): Color {
    val colors = COUITheme.colorScheme
    return when (status) {
        Contribution.STATUS_APPROVED -> colors.green
        Contribution.STATUS_PARTIAL -> colors.primary
        Contribution.STATUS_REJECTED -> colors.error
        Contribution.STATUS_PENDING, Contribution.STATUS_AUDITING -> colors.violet
        else -> colors.labelSecondary
    }
}

@Composable
private fun FormSectionTitle(text: String) {
    Spacer(Modifier.height(8.dp))
    Text(
        text = text,
        style = COUITheme.textStyles.bodyL,
        color = COUITheme.colorScheme.primary,
    )
}

@Composable
private fun FormFieldRow(
    label: String,
    value: String,
    valueColor: Color = Color.Unspecified,
    onCopy: (() -> Unit)? = null,
) {
    val colors = COUITheme.colorScheme
    val resolvedValueColor = if (valueColor == Color.Unspecified) colors.labelPrimary else valueColor
    val copyState = com.auramusic.wiki.classic.coui.rememberCopyFeedbackState()
    // 短值「标签 + 值」同一行、值右对齐；长值或含换行则改为上下两段，杜绝长文本挤压截断。
    val longValue = value.length > 22 || value.contains('\n')
    if (longValue) {
        Column(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = label,
                    style = COUITheme.textStyles.bodyS,
                    color = colors.labelSecondary,
                    modifier = Modifier.weight(1f),
                )
                if (onCopy != null) {
                    androidx.compose.foundation.layout.Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .clickable {
                                copyState.trigger()
                                onCopy()
                            }
                            .padding(4.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        com.auramusic.wiki.classic.coui.CouiMorphCopyIcon(
                            copied = copyState.copied,
                            tint = colors.primary,
                            copiedTint = colors.green,
                            size = 15.dp,
                            contentDescription = stringResource(R.string.form_copy_content),
                        )
                    }
                }
            }
            Text(
                text = value,
                style = COUITheme.textStyles.bodyS,
                color = resolvedValueColor,
                modifier = Modifier.padding(top = 2.dp),
            )
        }
    } else {
        Row(
            modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = label,
                style = COUITheme.textStyles.bodyS,
                color = colors.labelSecondary,
                modifier = Modifier.weight(1f),
            )
            Spacer(Modifier.width(12.dp))
            Text(
                text = value,
                style = COUITheme.textStyles.bodyS,
                color = resolvedValueColor,
                textAlign = TextAlign.End,
            )
            if (onCopy != null) {
                Spacer(Modifier.width(6.dp))
                androidx.compose.foundation.layout.Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .clickable {
                            copyState.trigger()
                            onCopy()
                        }
                        .padding(3.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    com.auramusic.wiki.classic.coui.CouiMorphCopyIcon(
                        copied = copyState.copied,
                        tint = colors.primary,
                        copiedTint = colors.green,
                        size = 14.dp,
                        contentDescription = stringResource(R.string.form_copy_content),
                    )
                }
            }
        }
    }
}

@Composable
private fun DetailRowBlock(row: Contribution.DetailRow) {
    val colors = COUITheme.colorScheme
    val fieldTitle = row.fieldName.ifBlank { stringResource(R.string.form_field_content) }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(colors.container4)
            .padding(14.dp),
    ) {
        Text(
            text = fieldTitle,
            style = COUITheme.textStyles.bodyL,
            color = colors.labelPrimary,
        )
        ContentGroup(fieldTitle, R.string.form_state_approved, row.approved)
        ContentGroup(fieldTitle, R.string.form_state_rejected, row.rejected)
        ContentGroup(fieldTitle, R.string.form_state_auditing, row.auditing)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ContentGroup(fieldName: String, labelRes: Int, contents: List<String>) {
    if (contents.isEmpty()) return
    val context = LocalContext.current
    val colors = COUITheme.colorScheme
    val accent = when (labelRes) {
        R.string.form_state_approved -> colors.green
        R.string.form_state_rejected -> colors.error
        else -> colors.primary
    }
    val displayed = remember(fieldName, contents) {
        contents
            .map { ContributionFormSheet.formatDisplayContent(context, fieldName, it) }
            .filter { it.isNotEmpty() }
    }
    if (displayed.isEmpty()) return
    val shortTags = displayed.filter { !ContributionFormSheet.shouldShowExplicitCopyButton(fieldName, it) }
    val longBlocks = displayed.filter { ContributionFormSheet.shouldShowExplicitCopyButton(fieldName, it) }

    Spacer(Modifier.height(8.dp))
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        PagePill(text = stringResource(labelRes), accent = accent)
        if (shortTags.size > 1) {
            Spacer(Modifier.weight(1f))
            Text(
                text = stringResource(R.string.form_copy_all_tags),
                style = COUITheme.textStyles.bodyXS,
                color = colors.primary,
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .clickable { copyText(context, shortTags.joinToString("、")) }
                    .padding(horizontal = 6.dp, vertical = 2.dp),
            )
        }
    }
    if (shortTags.isNotEmpty()) {
        Spacer(Modifier.height(6.dp))
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            shortTags.forEach { tag ->
                Text(
                    text = tag,
                    style = COUITheme.textStyles.bodyS,
                    color = colors.labelPrimary,
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .background(colors.cardBackground.copy(alpha = if (colors.isDark) 0.72f else 0.90f))
                        .clickable { copyText(context, tag) }
                        .padding(horizontal = 10.dp, vertical = 5.dp),
                )
            }
        }
    }
    longBlocks.forEach { shown ->
        Spacer(Modifier.height(6.dp))
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(colors.cardBackground.copy(alpha = if (colors.isDark) 0.56f else 0.78f))
                .padding(10.dp),
        ) {
            Text(
                text = shown,
                style = COUITheme.textStyles.bodyS,
                color = colors.labelPrimary,
            )
            Spacer(Modifier.height(6.dp))
            val blockCopyState = com.auramusic.wiki.classic.coui.rememberCopyFeedbackState()
            PageActionButton(
                text = stringResource(R.string.form_copy_content),
                iconVector = com.auramusic.wiki.classic.coui.CouiSemanticIcons.Copy,
                copied = blockCopyState.copied,
                kind = PageActionKind.Tonal,
                accent = colors.primary,
                small = true,
                onClick = {
                    blockCopyState.trigger()
                    copyText(context, shown)
                },
            )
        }
    }
}

/** 补充专辑的 albumVo：字段直接展示，曲目列表按行展开。 */
@Composable
private fun AlbumFormBlock(json: String) {
    val context = LocalContext.current
    val colors = COUITheme.colorScheme
    val album = try {
        JSONObject(json)
    } catch (e: Exception) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(colors.container4)
                .padding(14.dp),
        ) {
            Text(
                text = stringResource(R.string.form_album_parse_failed),
                style = COUITheme.textStyles.bodyS,
                color = colors.error,
            )
            Text(
                text = pretty(json),
                style = COUITheme.textStyles.bodyS,
                color = colors.labelPrimary,
            )
        }
        return
    }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(colors.container4)
            .padding(14.dp),
    ) {
        optionalRow(context, R.string.form_album_name, album.optString("albumName", ""))
        optionalRow(context, R.string.form_album_trans_name, album.optString("transName", ""))
        optionalRow(context, R.string.form_album_subtitle, album.optString("subtitle", ""))
        optionalRow(context, R.string.form_album_artists, joinObjects(album.optJSONArray("artistIds"), "name"))
        optionalRow(context, R.string.form_album_company, album.optString("company", ""))
        val publish = album.optLong("publishTime", 0L)
        optionalRow(context, R.string.form_album_publish_time, if (publish > 0L) formatTime(publish) else "")
        optionalRow(context, R.string.form_album_language, album.optString("language", ""))
        optionalRow(context, R.string.form_album_type, album.optString("albumType", ""))
        optionalRow(context, R.string.form_album_tags, joinObjects(album.optJSONArray("songTags"), "name"))
        optionalRow(context, R.string.form_album_desc, album.optString("desc", ""))
        val sourceVal = album.optString("source", "").trim()
        if (sourceVal.isNotEmpty() && sourceVal != "null") {
            FormFieldRow(
                label = stringResource(R.string.form_album_source),
                value = sourceVal,
                onCopy = { copyText(context, sourceVal) },
            )
        }

        val discs = album.optJSONArray("albumSongDiscVoList")
        if (discs != null && discs.length() > 0) {
            Spacer(Modifier.height(8.dp))
            Text(
                text = stringResource(R.string.form_album_tracks, discs.length()),
                style = COUITheme.textStyles.bodyM,
                color = colors.primary,
            )
            for (i in 0 until discs.length()) {
                val disc = discs.optJSONObject(i) ?: continue
                val songName = disc.optString("songName", "").trim()
                if (songName.isEmpty()) continue
                val discNo = disc.optString("disc", "").trim()
                val trackNo = disc.optString("no", "").trim()
                val artists = joinObjects(disc.optJSONArray("artistChangeDTOS"), "name")
                val builder = StringBuilder()
                if (discNo.isNotEmpty() && discNo != "1") builder.append("Disc ").append(discNo).append(" · ")
                if (trackNo.isNotEmpty()) builder.append(trackNo).append(". ")
                builder.append(songName)
                if (artists.isNotEmpty()) builder.append(" — ").append(artists)
                Text(
                    text = builder.toString(),
                    style = COUITheme.textStyles.bodyS,
                    color = colors.labelPrimary,
                    modifier = Modifier.padding(vertical = 2.dp),
                )
            }
        }
        val summaryText = remember(json) { ContributionFormSheet.formatAlbumSummary(album) }
        if (summaryText.isNotEmpty()) {
            Spacer(Modifier.height(10.dp))
            val summaryCopyState = com.auramusic.wiki.classic.coui.rememberCopyFeedbackState()
            PageActionButton(
                text = stringResource(R.string.form_copy_album_summary),
                iconVector = com.auramusic.wiki.classic.coui.CouiSemanticIcons.Copy,
                copied = summaryCopyState.copied,
                kind = PageActionKind.Tonal,
                accent = colors.primary,
                small = true,
                onClick = {
                    summaryCopyState.trigger()
                    copyText(context, summaryText)
                },
            )
        }
    }
}

@Composable
private fun optionalRow(context: Context, labelRes: Int, value: String) {
    if (value.isBlank() || value.trim() == "null") return
    FormFieldRow(context.getString(labelRes), value.trim())
}

// ---------------------------------------------------------------------------
// 数据格式化（与原版 `ContributionFormSheet` 相同的展示规则）
// ---------------------------------------------------------------------------

private val FORM_TIME = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault())

private fun formatTime(millis: Long): String {
    if (millis <= 0L) return ""
    val ms = if (millis < 100000000000L) millis * 1000L else millis
    return try {
        FORM_TIME.format(Date(ms))
    } catch (e: Exception) {
        ""
    }
}

private fun firstAlbumJson(row: Contribution.DetailRow): String? {
    val candidates = ArrayList<String>()
    candidates.addAll(row.approved)
    candidates.addAll(row.auditing)
    candidates.addAll(row.rejected)
    return candidates.firstOrNull { content ->
        val value = content.trim()
        value.startsWith("{") &&
            (value.contains("\"albumName\"") || value.contains("\"albumSongDiscVoList\""))
    }
}

private fun joinObjects(array: JSONArray?, key: String): String {
    if (array == null) return ""
    val builder = StringBuilder()
    for (i in 0 until array.length()) {
        val item = array.opt(i)
        val name = when (item) {
            is JSONObject -> item.optString(key, "").trim()
            null, JSONObject.NULL -> ""
            else -> item.toString().trim()
        }
        if (name.isEmpty()) continue
        if (builder.isNotEmpty()) builder.append("、")
        builder.append(name)
    }
    return builder.toString()
}

private fun pretty(content: String): String {
    val value = content.trim()
    if (!value.startsWith("{")) return value
    return try {
        JSONObject(value).toString(2)
    } catch (e: Exception) {
        value
    }
}

private fun copyText(context: Context, text: String) {
    val activity = context as? android.app.Activity
    if (text.trim().isEmpty()) {
        if (activity != null) Feedback.show(activity, R.string.form_copy_empty)
        return
    }
    try {
        val manager = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
            ?: return
        manager.setPrimaryClip(ClipData.newPlainText("contribution", text))
        if (activity != null) Feedback.show(activity, R.string.form_copied)
    } catch (e: Exception) {
        if (activity != null) Feedback.show(activity, R.string.form_copy_failed)
    }
}
