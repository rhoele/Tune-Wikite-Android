package com.auramusic.wiki.classic

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.auramusic.wiki.classic.coui.CouiCornerDotsIndicator
import com.auramusic.wiki.classic.coui.CouiCoverThumb
import com.auramusic.wiki.classic.coui.CouiPageContentScope
import com.auramusic.wiki.classic.coui.CouiRectTextField
import com.auramusic.wiki.classic.coui.couiPageScroll
import com.auramusic.wiki.classic.coui.rememberExtraBottomPadding
import io.github.suqi8.coui.kmp.basic.ButtonDefaults
import io.github.suqi8.coui.kmp.basic.Card
import io.github.suqi8.coui.kmp.basic.Chip
import io.github.suqi8.coui.kmp.basic.EmptyState
import io.github.suqi8.coui.kmp.basic.HorizontalDivider
import io.github.suqi8.coui.kmp.basic.Icon
import io.github.suqi8.coui.kmp.basic.SnackbarHostState
import io.github.suqi8.coui.kmp.basic.Text
import io.github.suqi8.coui.kmp.basic.TextField
import io.github.suqi8.coui.kmp.basic.TextFieldMode
import io.github.suqi8.coui.kmp.icon.COUIIcons
import io.github.suqi8.coui.kmp.icon.extended.ChevronForward
import io.github.suqi8.coui.kmp.theme.COUITheme
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.launch

/**
 * COUI 歌曲百科页：与原版 `WikiQueryView` 共用同一套业务（[WikiQueryStateHolder] →
 * [WikiIdParser] / [WikiClient] / [QueryHistoryStore]）。
 *
 * 迁移范围与原版一致：输入（ID / 分享链接）、粘贴、查询、历史、四态（内容 / 加载 / 空 / 错误）、
 * 歌曲资料 / 创作信息 / 贡献记录、打开网页、复制完整 JSON、刷新与「查询其他歌曲」。
 */
@Composable
fun CouiWikiPage(
    scope: CouiPageContentScope,
    holder: WikiQueryStateHolder,
    listState: LazyListState,
    snackbarHostState: SnackbarHostState,
    secondaryListState: LazyListState = androidx.compose.foundation.lazy.rememberLazyListState(),
) {
    val context = LocalContext.current
    val focusManager = androidx.compose.ui.platform.LocalFocusManager.current
    val coroutineScope = rememberCoroutineScope()
    val colors = COUITheme.colorScheme
    androidx.compose.runtime.LaunchedEffect(listState) {
        androidx.compose.runtime.snapshotFlow { listState.isScrollInProgress }.collect { scrolling ->
            if (scrolling) focusManager.clearFocus()
        }
    }
    LaunchedEffect(Unit) {
        holder.attach(context)
        holder.restoreLastQuery(context)
    }

    val showMessage: (String) -> Unit = { text ->
        coroutineScope.launch { snackbarHostState.showSnackbar(text) }
    }

    val useRail = com.auramusic.wiki.classic.coui.couiUseNavigationRail()
    if (com.auramusic.wiki.classic.coui.couiUseTwoPane()) {
        CouiWikiTwoPaneContent(
            scope = scope,
            holder = holder,
            listState = listState,
            leftListState = secondaryListState,
            extraBottom = if (useRail) 20.dp else 96.dp,
            showMessage = showMessage,
        )
        return
    }
    val wide = com.auramusic.wiki.classic.coui.isWideWindow()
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
            contentPadding = rememberExtraBottomPadding(scope.contentPadding, 96.dp),
            flingBehavior = io.github.suqi8.coui.kmp.utils.rememberCOUIFlingBehavior(),
        ) {
        item(key = "wiki_input") {
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 6.dp),
            ) {
                Column(Modifier.padding(16.dp)) {
                    CouiRectTextField(
                        value = holder.query,
                        onValueChange = { holder.query = it },
                        cornerRadius = 16.dp,
                        useLabelAsPlaceholder = false,
                        modifier = Modifier.fillMaxWidth(),
                        label = stringResource(R.string.wiki_input_hint),
                        singleLine = false,
                        maxLines = 3,
                        minLines = 1,
                        showClearButton = true,
                        leadingIcon = {
                            Icon(
                                imageVector = com.auramusic.wiki.classic.coui.CouiSemanticIcons.Search,
                                contentDescription = null,
                                tint = colors.labelTertiary,
                                modifier = Modifier
                                    .padding(start = 12.dp, end = 6.dp)
                                    .size(18.dp),
                            )
                        },
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(
                            onSearch = {
                                focusManager.clearFocus()
                                holder.submit(context, holder.query)
                            },
                        ),
                    )
                    Spacer(Modifier.height(12.dp))
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        PageActionButton(
                            text = stringResource(R.string.wiki_query),
                            iconVector = com.auramusic.wiki.classic.coui.CouiSemanticIcons.Search,
                            busy = holder.loading,
                            busyState = com.auramusic.wiki.classic.coui.CouiDotsState.Searching,
                            kind = PageActionKind.Primary,
                            enabled = !holder.loading,
                            modifier = Modifier.weight(1f),
                            onClick = {
                                focusManager.clearFocus()
                                holder.submit(context, holder.query)
                            },
                        )
                        PageActionButton(
                            text = stringResource(R.string.wiki_paste),
                            iconVector = com.auramusic.wiki.classic.coui.CouiSemanticIcons.Paste,
                            kind = PageActionKind.Neutral,
                            enabled = !holder.loading,
                            onClick = {
                                val text = readClipboard(context)
                                if (text.isNullOrBlank()) {
                                    showMessage(context.getString(R.string.wiki_clip_empty))
                                } else {
                                    holder.query = text.trim()
                                    showMessage(context.getString(R.string.wiki_clip_pasted))
                                }
                            },
                        )
                    }
                }
            }
        }

        if (holder.history.isNotEmpty()) {
            item(key = "wiki_history") {
                Column(Modifier.padding(top = 8.dp, bottom = 4.dp)) {
                    Text(
                        text = stringResource(R.string.wiki_history),
                        style = COUITheme.textStyles.bodyS,
                        color = colors.labelSecondary,
                        modifier = Modifier.padding(start = 20.dp, bottom = 8.dp),
                    )
                    LazyRow(
                        modifier = Modifier.fillMaxWidth(),
                        contentPadding = PaddingValues(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        items(holder.history.take(8)) { entry ->
                            Chip(
                                selected = false,
                                onClick = {
                                    focusManager.clearFocus()
                                    holder.selectHistory(context, entry)
                                },
                                label = entry.displayTitle(),
                            )
                        }
                    }
                }
            }
        }

        val wiki = holder.wiki
        when {
            holder.loading -> item(key = "wiki_loading") {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 220.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    CouiCornerDotsIndicator(
                        active = true,
                        state = com.auramusic.wiki.classic.coui.CouiDotsState.Searching,
                        size = 28.dp,
                    )
                    Spacer(Modifier.height(16.dp))
                    val pendingId = if (holder.pendingSongId > 0L) holder.pendingSongId else WikiIdParser.parse(holder.query)
                    Text(
                        text = stringResource(
                            R.string.wiki_loading,
                            if (pendingId > 0L) pendingId.toString() else holder.query.trim(),
                        ),
                        style = COUITheme.textStyles.bodyM,
                        color = colors.labelSecondary,
                    )
                }
            }

            holder.errorText != null && wiki == null -> item(key = "wiki_error") {
                EmptyState(
                    title = stringResource(R.string.contrib_error_title),
                    subtitle = holder.errorText,
                    actionText = stringResource(R.string.wiki_error_retry),
                    onActionClick = { holder.retry(context) },
                    illustration = {
                        Icon(
                            painter = painterResource(R.drawable.ic_wiki_error),
                            contentDescription = null,
                            tint = colors.error,
                            modifier = Modifier.size(56.dp),
                        )
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 32.dp),
                )
            }

            wiki == null -> item(key = "wiki_empty") {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 32.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    EmptyState(
                        title = stringResource(R.string.wiki_empty_title),
                        subtitle = stringResource(R.string.wiki_empty_desc),
                        illustration = {
                            Icon(
                                painter = painterResource(R.drawable.ic_wiki_empty),
                                contentDescription = null,
                                tint = colors.labelTertiary,
                                modifier = Modifier.size(56.dp),
                            )
                        },
                        modifier = Modifier.widthIn(max = 260.dp),
                    )
                }
            }

            else -> {
                if (holder.errorText != null) {
                    item(key = "wiki_inline_error") {
                        Card(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 6.dp),
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 12.dp),
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = holder.errorText.orEmpty(),
                                    style = COUITheme.textStyles.bodyS,
                                    color = colors.error,
                                    modifier = Modifier.weight(1f),
                                )
                                PageActionButton(
                                    text = stringResource(R.string.wiki_error_retry),
                                    kind = PageActionKind.Tonal,
                                    accent = colors.error,
                                    onClick = { holder.retry(context) },
                                )
                            }
                        }
                    }
                }
                item(key = "wiki_header") {
                    WikiHeaderCard(
                        wiki = wiki,
                        onOpenSong = {
                            if (holder.songId > 0) {
                                WikiLinks.open(context, WikiLinks.songUrl(holder.songId))
                            }
                        },
                        onCopyJson = {
                            val json = holder.rawJson()
                            val ok = WikiQueryView.isCopyableJson(json) && writeClipboard(context, json!!)
                            if (ok) {
                                showMessage(context.getString(R.string.wiki_clip_copied))
                            } else {
                                showMessage(context.getString(R.string.wiki_failed))
                            }
                            ok
                        },
                        onRefresh = { holder.retry(context) },
                        onQueryOther = {
                            holder.query = ""
                            holder.reset()
                        },
                    )
                }

                item(key = "wiki_info") {
                    WikiSectionCard(
                        title = stringResource(R.string.section_song_info),
                        iconVector = com.auramusic.wiki.classic.coui.CouiSemanticIcons.Song,
                        accent = colors.azure,
                    ) {
                        WikiField(stringResource(R.string.field_language), firstNonEmpty(wiki.language, wiki.lang))
                        WikiField(stringResource(R.string.field_bpm), wiki.bpm)
                        WikiField(stringResource(R.string.field_duration), wiki.duration)
                        WikiField(stringResource(R.string.field_release_date), wiki.releaseDate)
                        WikiField(stringResource(R.string.field_release_version), wiki.releaseVersion)
                        WikiField(stringResource(R.string.field_cover_type), wiki.coverType)
                        WikiField(stringResource(R.string.field_trans_name), wiki.transName)
                    }
                }

                item(key = "wiki_creative") {
                    WikiSectionCard(
                        title = stringResource(R.string.section_creative),
                        iconVector = com.auramusic.wiki.classic.coui.CouiSemanticIcons.Creative,
                        accent = colors.violet,
                    ) {
                        WikiField(stringResource(R.string.field_genres), wiki.genres.joinToString("、"))
                        WikiField(stringResource(R.string.field_moods), wiki.moods.joinToString("、"))
                        WikiField(
                            stringResource(R.string.field_entertainment),
                            wiki.entertainment.joinToString("、"),
                        )
                        WikiField(stringResource(R.string.field_locks), wiki.locks.joinToString("、"))
                        if (wiki.creators.isEmpty()) {
                            WikiField(stringResource(R.string.field_creators), "")
                        } else {
                            wiki.creators.forEach { creator ->
                                val names = creator.people.joinToString("、") { person ->
                                    person.name.ifBlank { context.getString(R.string.unknown_creator) }
                                }
                                val artistId = creator.people.firstOrNull()?.artistId.orEmpty()
                                WikiField(
                                    label = creator.role,
                                    value = names,
                                    onClick = if (artistId.isNotEmpty()) {
                                        {
                                            WikiLinks.open(context, WikiLinks.artistUrl(artistId))
                                        }
                                    } else {
                                        null
                                    },
                                )
                            }
                        }
                    }
                }

                item(key = "wiki_records") {
                    WikiSectionCard(
                        title = stringResource(R.string.section_records, wiki.records.size),
                        iconRes = com.auramusic.wiki.classic.coui.CouiSemanticIcons.FactCheckRes,
                        accent = colors.green,
                    ) {
                        if (wiki.records.isEmpty()) {
                            Text(
                                text = stringResource(R.string.records_empty),
                                style = COUITheme.textStyles.bodyS,
                                color = colors.labelTertiary,
                            )
                        } else {
                            wiki.records.forEachIndexed { index, record ->
                                if (index > 0) HorizontalDivider(color = colors.divider)
                                val approve = if (record.approveNames.isEmpty()) {
                                    context.getString(R.string.other_approve)
                                } else {
                                    record.approveNames.joinToString("、")
                                }
                                WikiRecordRow(
                                    title = record.nickName.ifBlank {
                                        context.getString(R.string.unknown_creator)
                                    },
                                    supporting = approve + " · " + formatRecordTime(context, record.createTime),
                                    onClick = if (record.userId > 0) {
                                        {
                                            WikiLinks.open(context, WikiLinks.userUrl(record.userId))
                                        }
                                    } else {
                                        null
                                    },
                                )
                            }
                        }
                    }
                }
            }
        }
    }
    }
}

@Composable
internal fun WikiHeaderCard(
    wiki: SongWiki,
    onOpenSong: () -> Unit,
    onCopyJson: () -> Boolean,
    onRefresh: () -> Unit,
    onQueryOther: () -> Unit,
) {
    val colors = COUITheme.colorScheme
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 6.dp),
    ) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                CouiCoverThumb(
                    url = wiki.coverUrl,
                    size = 88.dp,
                    corner = 20.dp,
                    contentDescription = stringResource(R.string.a11y_song_cover, wiki.displayName()),
                )
                Spacer(Modifier.width(16.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        text = wiki.displayName(),
                        style = COUITheme.textStyles.headlineXS.copy(fontFamily = ClassicDisplayFontFamily),
                        color = colors.labelPrimary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = wiki.displayArtists(),
                        style = COUITheme.textStyles.bodyM.copy(fontFamily = ClassicDisplayFontFamily),
                        color = colors.labelSecondary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.height(8.dp))
                    PagePill(
                        text = stringResource(R.string.field_song_id) + " · " +
                            if (wiki.songId > 0) wiki.songId.toString() else "—",
                        accent = colors.primary,
                    )
                }
            }
            Spacer(Modifier.height(16.dp))
            // 操作区按原版做成横向可滑动，窄屏下不会把按钮挤成两行；
            // 按钮传入 claimDrag = false 避免拦截横向 LazyRow 滚动，让右侧「刷新 / 查另一首」可顺畅滑出。
            val jsonCopyState = com.auramusic.wiki.classic.coui.rememberCopyFeedbackState()
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                item {
                    PageActionButton(
                        text = stringResource(R.string.wiki_open_song),
                        iconVector = com.auramusic.wiki.classic.coui.CouiSemanticIcons.OpenExternal,
                        kind = PageActionKind.Primary,
                        small = true,
                        claimDrag = false,
                        onClick = onOpenSong,
                    )
                }
                item {
                    PageActionButton(
                        text = stringResource(R.string.wiki_copy_json),
                        iconVector = com.auramusic.wiki.classic.coui.CouiSemanticIcons.Copy,
                        copied = jsonCopyState.copied,
                        kind = PageActionKind.Tonal,
                        accent = colors.azure,
                        small = true,
                        claimDrag = false,
                        onClick = {
                            if (onCopyJson()) {
                                jsonCopyState.trigger()
                            }
                        },
                    )
                }
                item {
                    PageActionButton(
                        text = stringResource(R.string.wiki_refresh),
                        iconVector = com.auramusic.wiki.classic.coui.CouiSemanticIcons.Refresh,
                        kind = PageActionKind.Tonal,
                        accent = colors.green,
                        small = true,
                        claimDrag = false,
                        onClick = onRefresh,
                    )
                }
                item {
                    PageActionButton(
                        text = stringResource(R.string.wiki_query_other),
                        iconVector = com.auramusic.wiki.classic.coui.CouiSemanticIcons.Reset,
                        kind = PageActionKind.Neutral,
                        small = true,
                        claimDrag = false,
                        onClick = onQueryOther,
                    )
                }
            }
        }
    }
}

@Composable
internal fun WikiSectionCard(
    title: String,
    accent: Color,
    iconRes: Int = 0,
    iconVector: androidx.compose.ui.graphics.vector.ImageVector? = null,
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
            )
            Spacer(Modifier.height(12.dp))
            content()
        }
    }
}

@Composable
internal fun WikiField(label: String, value: String, onClick: (() -> Unit)? = null, labelWidth: androidx.compose.ui.unit.Dp = 88.dp) {
    val colors = COUITheme.colorScheme
    val shown = value.ifBlank { "—" }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .then(
                if (onClick != null) {
                    Modifier.clickable(onClick = onClick)
                } else {
                    Modifier
                },
            )
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            style = COUITheme.textStyles.bodyM,
            color = colors.labelSecondary,
            modifier = Modifier.width(labelWidth),
        )
        Text(
            text = shown,
            style = COUITheme.textStyles.bodyM.copy(fontFamily = ClassicDisplayFontFamily),
            color = if (onClick != null) colors.primary else colors.labelPrimary,
            modifier = Modifier.weight(1f),
        )
        if (onClick != null) {
            Spacer(Modifier.width(4.dp))
            Icon(
                imageVector = COUIIcons.ChevronForward,
                contentDescription = null,
                tint = colors.primary,
                modifier = Modifier.size(16.dp),
            )
        }
    }
}

@Composable
internal fun WikiRecordRow(title: String, supporting: String, onClick: (() -> Unit)? = null) {
    val colors = COUITheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                text = title,
                style = COUITheme.textStyles.bodyL,
                color = colors.labelPrimary,
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = supporting,
                style = COUITheme.textStyles.bodyS,
                color = colors.labelTertiary,
            )
        }
        if (onClick != null) {
            Spacer(Modifier.width(8.dp))
            Icon(
                imageVector = COUIIcons.ChevronForward,
                contentDescription = null,
                tint = colors.labelTertiary,
                modifier = Modifier.size(18.dp),
            )
        }
    }
}

private val RECORD_TIME = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault())

private fun formatRecordTime(context: Context, millis: Long): String {
    if (millis <= 0L) return context.getString(R.string.unknown_time)
    val ms = if (millis < 100000000000L) millis * 1000L else millis
    return try {
        RECORD_TIME.format(Date(ms))
    } catch (e: Exception) {
        context.getString(R.string.unknown_time)
    }
}

private fun firstNonEmpty(vararg values: String?): String {
    return values.firstOrNull { !it.isNullOrBlank() }?.trim().orEmpty()
}

private fun readClipboard(context: Context): String? {
    val manager = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        ?: return null
    if (!manager.hasPrimaryClip()) return null
    val clip = manager.primaryClip ?: return null
    if (clip.itemCount == 0) return null
    return clip.getItemAt(0).coerceToText(context)?.toString()
}

private fun writeClipboard(context: Context, text: String): Boolean {
    val manager = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        ?: return false
    return try {
        manager.setPrimaryClip(ClipData.newPlainText(context.getString(R.string.wiki_clip_label), text))
        true
    } catch (e: Exception) {
        false
    }
}
