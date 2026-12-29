package com.auramusic.wiki.classic

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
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
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.auramusic.wiki.classic.coui.CouiCornerDotsIndicator
import com.auramusic.wiki.classic.coui.CouiPageContentScope
import com.auramusic.wiki.classic.coui.CouiRectTextField
import com.auramusic.wiki.classic.coui.couiPageScroll
import com.auramusic.wiki.classic.coui.couiWikiTwoPaneLeftWidth
import com.auramusic.wiki.classic.coui.rememberExtraBottomPadding
import io.github.suqi8.coui.kmp.basic.Card
import io.github.suqi8.coui.kmp.basic.Chip
import io.github.suqi8.coui.kmp.basic.EmptyState
import io.github.suqi8.coui.kmp.basic.HorizontalDivider
import io.github.suqi8.coui.kmp.basic.Icon
import io.github.suqi8.coui.kmp.basic.Text
import io.github.suqi8.coui.kmp.theme.COUITheme
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * COUI 歌曲百科宽屏 / 横屏双栏布局（Supporting Pane）：
 * - 左栏（320–380dp 独立滚动）：搜索框 + 紧凑按钮 + 历史胶囊 + 歌曲封面概览与快捷操作；
 * - 右栏（弹性宽度独立滚动）：四态提示 + 2 列短字段歌曲资料网格 + 创作信息 + 贡献记录。
 */
@Composable
internal fun CouiWikiTwoPaneContent(
    scope: CouiPageContentScope,
    holder: WikiQueryStateHolder,
    listState: LazyListState,
    leftListState: LazyListState = rememberLazyListState(),
    extraBottom: Dp,
    showMessage: (String) -> Unit,
) {
    val context = LocalContext.current
    val focusManager = androidx.compose.ui.platform.LocalFocusManager.current
    val colors = COUITheme.colorScheme
    val panePadding = rememberExtraBottomPadding(scope.contentPadding, extraBottom)
    val wiki = holder.wiki

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val leftW = couiWikiTwoPaneLeftWidth(maxWidth.value.toInt())
        Row(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .widthIn(max = 1140.dp)
                .fillMaxSize(),
        ) {
            LazyColumn(
                state = leftListState,
                modifier = Modifier
                    .width(leftW)
                    .fillMaxHeight()
                    .couiPageScroll(scope),
                contentPadding = panePadding,
                flingBehavior = io.github.suqi8.coui.kmp.utils.rememberCOUIFlingBehavior(),
            ) {
                item(key = "wiki_input_2p") {
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 6.dp),
                    ) {
                        Column(Modifier.padding(14.dp)) {
                            CouiRectTextField(
                                value = holder.query,
                                onValueChange = { holder.query = it },
                                cornerRadius = 16.dp,
                                useLabelAsPlaceholder = false,
                                modifier = Modifier.fillMaxWidth(),
                                label = stringResource(R.string.wiki_input_hint),
                                singleLine = false,
                                maxLines = 2,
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
                            Spacer(Modifier.height(10.dp))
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
                                        val text = readWikiClipboard(context)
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
                    item(key = "wiki_hist_2p") {
                        Column(Modifier.padding(top = 4.dp, bottom = 4.dp)) {
                            Text(
                                text = stringResource(R.string.wiki_history),
                                style = COUITheme.textStyles.bodyS,
                                color = colors.labelSecondary,
                                modifier = Modifier.padding(start = 18.dp, bottom = 6.dp),
                            )
                            LazyRow(
                                modifier = Modifier.fillMaxWidth(),
                                contentPadding = PaddingValues(horizontal = 14.dp),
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
                if (wiki != null) {
                    item(key = "wiki_hdr_2p") {
                        WikiHeaderCard(
                            wiki = wiki,
                            onOpenSong = {
                                if (holder.songId > 0) {
                                    WikiLinks.open(context, WikiLinks.songUrl(holder.songId))
                                }
                            },
                            onCopyJson = {
                                val json = holder.rawJson()
                                val ok = WikiQueryView.isCopyableJson(json) && writeWikiClipboard(context, json!!)
                                showMessage(context.getString(if (ok) R.string.wiki_clip_copied else R.string.wiki_failed))
                                ok
                            },
                            onRefresh = { holder.retry(context) },
                            onQueryOther = {
                                holder.query = ""
                                holder.reset()
                            },
                        )
                    }
                }
            }

            Box(
                modifier = Modifier
                    .fillMaxHeight()
                    .padding(vertical = 12.dp)
                    .width(0.75.dp)
                    .background(colors.divider),
            )

            LazyColumn(
                state = listState,
                modifier = Modifier
                    .weight(1f)
                    .couiPageScroll(scope),
                contentPadding = panePadding,
                flingBehavior = io.github.suqi8.coui.kmp.utils.rememberCOUIFlingBehavior(),
            ) {
                when {
                    holder.loading -> item(key = "wiki_load_2p") {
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
                            Spacer(Modifier.height(14.dp))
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

                    holder.errorText != null && wiki == null -> item(key = "wiki_err_2p") {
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
                                .padding(horizontal = 16.dp, vertical = 32.dp),
                        )
                    }

                    wiki == null -> item(key = "wiki_empty_2p") {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 36.dp),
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
                                modifier = Modifier.widthIn(max = 280.dp),
                            )
                        }
                    }

                    else -> {
                        if (holder.errorText != null) {
                            item(key = "wiki_inline_err_2p") {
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

                        item(key = "wiki_info_2p") {
                            WikiSectionCard(
                                title = stringResource(R.string.section_song_info),
                                iconVector = com.auramusic.wiki.classic.coui.CouiSemanticIcons.Song,
                                accent = colors.azure,
                            ) {
                                WikiFieldPair(
                                    stringResource(R.string.field_language),
                                    firstNonEmptyStr(wiki.language, wiki.lang),
                                    stringResource(R.string.field_bpm),
                                    wiki.bpm,
                                )
                                WikiFieldPair(
                                    stringResource(R.string.field_duration),
                                    wiki.duration,
                                    stringResource(R.string.field_release_date),
                                    wiki.releaseDate,
                                )
                                WikiFieldPair(
                                    stringResource(R.string.field_release_version),
                                    wiki.releaseVersion,
                                    stringResource(R.string.field_cover_type),
                                    wiki.coverType,
                                )
                                WikiField(stringResource(R.string.field_trans_name), wiki.transName)
                            }
                        }

                        item(key = "wiki_creative_2p") {
                            WikiSectionCard(
                                title = stringResource(R.string.section_creative),
                                iconVector = com.auramusic.wiki.classic.coui.CouiSemanticIcons.Creative,
                                accent = colors.violet,
                            ) {
                                WikiFieldPair(
                                    stringResource(R.string.field_genres),
                                    wiki.genres.joinToString("、"),
                                    stringResource(R.string.field_moods),
                                    wiki.moods.joinToString("、"),
                                )
                                WikiFieldPair(
                                    stringResource(R.string.field_entertainment),
                                    wiki.entertainment.joinToString("、"),
                                    stringResource(R.string.field_locks),
                                    wiki.locks.joinToString("、"),
                                )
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
                                                { WikiLinks.open(context, WikiLinks.artistUrl(artistId)) }
                                            } else {
                                                null
                                            },
                                        )
                                    }
                                }
                            }
                        }

                        item(key = "wiki_records_2p") {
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
                                            supporting = approve + " · " + formatWikiRecordTime(context, record.createTime),
                                            onClick = if (record.userId > 0) {
                                                { WikiLinks.open(context, WikiLinks.userUrl(record.userId)) }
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
}

@Composable
internal fun WikiFieldPair(label1: String, value1: String, label2: String, value2: String) {
    val fontScale = androidx.compose.ui.platform.LocalDensity.current.fontScale
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val availDp = maxWidth.value.toInt()
        if (WindowLayoutMetrics.shouldStackWikiFieldPair(availDp, fontScale)) {
            Column(Modifier.fillMaxWidth()) {
                WikiField(label1, value1)
                WikiField(label2, value2)
            }
        } else {
            val halfDp = ((availDp - 14) / 2).coerceAtLeast(120)
            val labelW = WindowLayoutMetrics.wikiFieldLabelWidthDp(halfDp).dp
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.Top) {
                Box(Modifier.weight(1f)) { WikiField(label1, value1, labelWidth = labelW) }
                Box(Modifier.weight(1f)) { WikiField(label2, value2, labelWidth = labelW) }
            }
        }
    }
}

private val WIKI_TWO_PANE_TIME = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault())

private fun formatWikiRecordTime(context: Context, millis: Long): String {
    if (millis <= 0L) return context.getString(R.string.unknown_time)
    val ms = if (millis < 100000000000L) millis * 1000L else millis
    return try {
        WIKI_TWO_PANE_TIME.format(Date(ms))
    } catch (e: Exception) {
        context.getString(R.string.unknown_time)
    }
}

private fun firstNonEmptyStr(vararg values: String?): String =
    values.firstOrNull { !it.isNullOrBlank() }?.trim().orEmpty()

private fun readWikiClipboard(context: Context): String? {
    val manager = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return null
    if (!manager.hasPrimaryClip()) return null
    val clip = manager.primaryClip ?: return null
    if (clip.itemCount == 0) return null
    return clip.getItemAt(0).coerceToText(context)?.toString()
}

private fun writeWikiClipboard(context: Context, text: String): Boolean {
    val manager = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return false
    return try {
        manager.setPrimaryClip(ClipData.newPlainText(context.getString(R.string.wiki_clip_label), text))
        true
    } catch (e: Exception) {
        false
    }
}
