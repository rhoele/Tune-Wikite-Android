package com.auramusic.wiki.classic.coui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.auramusic.wiki.classic.PageActionButton
import com.auramusic.wiki.classic.PageActionKind
import com.auramusic.wiki.classic.R
import com.auramusic.wiki.classic.WhatsNewCatalog
import io.github.suqi8.coui.kmp.basic.BasicComponent
import io.github.suqi8.coui.kmp.basic.Card
import io.github.suqi8.coui.kmp.basic.CardListGroup
import io.github.suqi8.coui.kmp.basic.Icon
import io.github.suqi8.coui.kmp.basic.Text
import io.github.suqi8.coui.kmp.icon.COUIIcons
import io.github.suqi8.coui.kmp.icon.extended.Backup
import io.github.suqi8.coui.kmp.icon.extended.Messages
import io.github.suqi8.coui.kmp.icon.extended.Music
import io.github.suqi8.coui.kmp.icon.extended.Theme
import io.github.suqi8.coui.kmp.theme.COUITheme

/**
 * COUI 17 侧的一次性「v1.3.0 更新亮点」底部抽屉：
 * - 复用全应用统一的 [CouiBottomSheet]（独立 `ComponentDialog` 宿主，120Hz 预测性返回）；
 * - 遵循 COUI 17 卡片分组规范（`Card` + `CardListGroup` + `BasicComponent` + `DialogButtonBar`）；
 * - 与原版 `WhatsNewSheet` 共用 [WhatsNewCatalog] 数据源与一次性已读状态。
 */
@Composable
internal fun CouiWhatsNewSheet(
    show: Boolean,
    onDismiss: () -> Unit,
) {
    val colors = COUITheme.colorScheme
    val highlights = remember { WhatsNewCatalog.highlights() }
    val scrollState = rememberScrollState()

    CouiBottomSheet(
        show = show,
        onDismissRequest = onDismiss,
        title = stringResource(R.string.whats_new_v130_title),
        showDragHandle = true,
        enablePullUp = false,
        backgroundColor = colors.backgroundElevatedWithCard,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .couiSheetBottomInsetPadding()
                .padding(bottom = 16.dp),
        ) {
            Text(
                text = stringResource(R.string.whats_new_v130_subtitle),
                style = COUITheme.textStyles.bodyM,
                color = colors.labelSecondary,
                modifier = Modifier.padding(horizontal = 24.dp),
            )
            Spacer(Modifier.height(14.dp))

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = false)
                    .verticalScroll(scrollState),
            ) {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp),
                ) {
                    CardListGroup {
                        highlights.forEach { item ->
                            item {
                                val icon = couiHighlightIcon(item.id)
                                val tint = when (item.id) {
                                    WhatsNewCatalog.ID_COUI -> colors.primary
                                    WhatsNewCatalog.ID_GESTURES -> colors.blue
                                    WhatsNewCatalog.ID_COMMENT_COLLECT -> colors.azure
                                    else -> colors.green
                                }
                                BasicComponent(
                                    title = stringResource(item.titleRes),
                                    summary = stringResource(item.descRes),
                                    startAction = {
                                        Icon(
                                            imageVector = icon,
                                            contentDescription = null,
                                            tint = tint,
                                            modifier = Modifier.size(24.dp),
                                        )
                                    },
                                )
                            }
                        }
                    }
                }
            }

            Spacer(Modifier.height(16.dp))
            PageActionButton(
                text = stringResource(R.string.whats_new_action_done),
                kind = PageActionKind.Primary,
                accent = colors.primary,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp),
                onClick = onDismiss,
            )
        }
    }
}

private fun couiHighlightIcon(id: String): ImageVector = when (id) {
    WhatsNewCatalog.ID_COUI -> COUIIcons.Theme
    WhatsNewCatalog.ID_GESTURES -> COUIIcons.Music
    WhatsNewCatalog.ID_COMMENT_COLLECT -> COUIIcons.Messages
    else -> COUIIcons.Backup
}
