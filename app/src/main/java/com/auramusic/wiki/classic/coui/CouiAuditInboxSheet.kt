package com.auramusic.wiki.classic.coui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.auramusic.wiki.classic.Contribution
import com.auramusic.wiki.classic.CouiSettingsBridge
import com.auramusic.wiki.classic.PageActionButton
import com.auramusic.wiki.classic.PageActionKind
import com.auramusic.wiki.classic.R
import io.github.suqi8.coui.kmp.basic.HorizontalDivider
import io.github.suqi8.coui.kmp.basic.Icon
import io.github.suqi8.coui.kmp.basic.Text
import io.github.suqi8.coui.kmp.icon.COUIIcons
import io.github.suqi8.coui.kmp.icon.extended.ChevronForward
import io.github.suqi8.coui.kmp.theme.COUITheme
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * COUI 原生「审核消息」未读收件箱抽屉（完整还原原版 `MainActivity.showAuditMessages`）：
 * - 空态与有未读态统一采用 COUI 17 磨砂 `OverlayBottomSheet`；
 * - 每条消息展示条目名称、艺人、时间与 COUI 语义状态徽标，点击后自动标记已读并定位跳转至对应贡献卡片；
 * - 底部提供「全部已读」操作按钮（`R.string.msg_mark_all_read`）。
 */
@Composable
internal fun CouiAuditInboxSheet(
    show: Boolean,
    entries: List<CouiSettingsBridge.InboxItem>,
    onSelectEntry: (CouiSettingsBridge.InboxItem) -> Unit,
    onMarkAllRead: () -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = COUITheme.colorScheme
    val inboxTitle = stringResource(R.string.msg_title)
    val wideInbox = couiUseTwoPaneSheet()
    val compactInboxLand = isCompactLandscape()
    CouiBottomSheet(
        show = show,
        onDismissRequest = onDismiss,
        title = inboxTitle,
        sheetMaxWidth = if (wideInbox) couiTwoPaneSheetMaxWidth() else couiResponsiveSheetMaxWidth(),
        showDragHandle = true,
        enablePullUp = false,
        backgroundColor = colors.backgroundElevatedWithCard,
    ) {
        if (entries.isEmpty()) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 20.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(
                    imageVector = CouiSemanticIcons.AuditInbox,
                    contentDescription = null,
                    tint = colors.labelTertiary,
                    modifier = Modifier.size(28.dp),
                )
                Text(
                    text = stringResource(R.string.msg_empty),
                    style = COUITheme.textStyles.bodyM,
                    color = colors.labelSecondary,
                )
            }
        } else {
            val maxInboxH = if (wideInbox) (if (compactInboxLand) 260.dp else 480.dp) else 360.dp
            val rowEst = if (wideInbox) ((entries.size + 1) / 2) * 72 + 32 else entries.size * 72 + 40
            val listMaxHeight = rowEst.coerceIn(160, maxInboxH.value.toInt()).dp
            val inboxListState = androidx.compose.foundation.lazy.rememberLazyListState()
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding(),
            ) {
                LazyColumn(
                    state = inboxListState,
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f, fill = false)
                        .heightIn(max = listMaxHeight)
                        .couiSheetFadingEdges(inboxListState),
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(
                        horizontal = 16.dp,
                        vertical = 4.dp,
                    ),
                ) {
                    if (wideInbox && entries.size >= 2) {
                        val pairs = entries.chunked(2)
                        itemsIndexed(
                            items = pairs,
                            key = { idx, pair -> "${pair.first().key}#p$idx" },
                        ) { rowIdx, pair ->
                            if (rowIdx > 0) {
                                HorizontalDivider(color = colors.divider, modifier = Modifier.padding(horizontal = 8.dp))
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Box(Modifier.weight(1f)) {
                                    AuditInboxRow(entry = pair[0], onClick = { onSelectEntry(pair[0]) })
                                }
                                Box(Modifier.weight(1f)) {
                                    pair.getOrNull(1)?.let { second ->
                                        AuditInboxRow(entry = second, onClick = { onSelectEntry(second) })
                                    }
                                }
                            }
                        }
                    } else {
                        itemsIndexed(
                            items = entries,
                            key = { idx, item -> "${item.key}#$idx" },
                        ) { index, entry ->
                            if (index > 0) {
                                HorizontalDivider(
                                    color = colors.divider,
                                    modifier = Modifier.padding(horizontal = 16.dp),
                                )
                            }
                            AuditInboxRow(entry = entry, onClick = { onSelectEntry(entry) })
                        }
                    }
                }
                HorizontalDivider(color = colors.divider)
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                ) {
                    PageActionButton(
                        text = stringResource(R.string.msg_mark_all_read),
                        kind = PageActionKind.Tonal,
                        accent = colors.primary,
                        modifier = Modifier.fillMaxWidth(),
                        onClick = onMarkAllRead,
                    )
                }
            }
        }
    }
}

@Composable
private fun AuditInboxRow(
    entry: CouiSettingsBridge.InboxItem,
    onClick: () -> Unit,
) {
    val colors = COUITheme.colorScheme
    val (bg, fg) = inboxStatusColors(entry.status, colors)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = entry.name.ifBlank { stringResource(R.string.unknown_song) },
                style = COUITheme.textStyles.bodyL,
                color = colors.labelPrimary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(4.dp))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(bg)
                        .padding(horizontal = 8.dp, vertical = 2.dp),
                ) {
                    Text(
                        text = Contribution.statusName(entry.status),
                        style = COUITheme.textStyles.bodyXS,
                        color = fg,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                val meta = buildString {
                    if (entry.artist.isNotBlank()) append(entry.artist)
                    if (entry.time > 0L) {
                        if (isNotEmpty()) append(" · ")
                        append(formatInboxTime(entry.time))
                    }
                }
                if (meta.isNotEmpty()) {
                    Text(
                        text = meta,
                        style = COUITheme.textStyles.bodyXS,
                        color = colors.labelSecondary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                }
            }
        }
        Spacer(Modifier.width(8.dp))
        Icon(
            imageVector = COUIIcons.ChevronForward,
            contentDescription = null,
            tint = colors.labelTertiary,
            modifier = Modifier.size(18.dp),
        )
    }
}

private fun inboxStatusColors(
    status: Int,
    colors: io.github.suqi8.coui.kmp.theme.Colors,
): Pair<Color, Color> = when (status) {
    Contribution.STATUS_APPROVED ->
        (if (colors.isDark) colors.green.copy(alpha = 0.22f) else colors.containerGreen) to colors.green
    Contribution.STATUS_PARTIAL ->
        (if (colors.isDark) colors.primary.copy(alpha = 0.22f) else colors.containerTheme) to colors.primary
    Contribution.STATUS_REJECTED ->
        (if (colors.isDark) colors.error.copy(alpha = 0.22f) else colors.containerRed) to colors.error
    Contribution.STATUS_PENDING,
    Contribution.STATUS_AUDITING,
    -> (if (colors.isDark) colors.azure.copy(alpha = 0.22f) else colors.containerAzure) to colors.azure
    else -> colors.container4 to colors.labelSecondary
}

private fun formatInboxTime(millis: Long): String =
    SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault()).format(Date(millis))
