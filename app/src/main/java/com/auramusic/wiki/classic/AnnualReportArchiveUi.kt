package com.auramusic.wiki.classic

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import java.time.Instant

/**
 * 云小编中心首页：年报活动引导入口（分时段可关闭）+ 永久保留的「年度共建档案」入口（Stage F / G）。
 */
@Composable
fun AnnualReportHubSection(
    userId: Long,
    onOpenYear: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val campaign = remember(userId) {
        AnnualReportCampaignPolicy.evaluate()
    }
    var dismissed by remember(userId, campaign.campaignId, campaign.targetReportYear) {
        mutableStateOf(
            if (campaign.showBanner && userId != 0L) {
                AnnualReportCampaignPolicy.isDismissed(
                    context = context,
                    userId = userId,
                    state = campaign,
                )
            } else {
                !campaign.showBanner
            },
        )
    }
    var showArchiveDialog by remember { mutableStateOf(false) }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        AnimatedVisibility(visible = campaign.showBanner && !dismissed) {
            Card(
                shape = RoundedCornerShape(20.dp),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                ),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = campaign.title,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        TextButton(
                            onClick = {
                                dismissed = true
                                if (userId != 0L) {
                                    AnnualReportCampaignPolicy.markDismissed(
                                        context = context,
                                        userId = userId,
                                        state = campaign,
                                    )
                                }
                            },
                        ) {
                            Text(
                                text = "收起",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.78f),
                            )
                        }
                    }
                    Text(
                        text = campaign.subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.85f),
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        FilledTonalButton(
                            onClick = { onOpenYear(campaign.targetReportYear) },
                        ) {
                            Text(text = campaign.ctaLabel)
                        }
                    }
                }
            }
        }

        // 永久保留的年度共建档案通用入口（无论活动期是否结束或横幅是否已关闭）
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(18.dp))
                .clickable { showArchiveDialog = true },
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.secondaryContainer),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = "档",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                    )
                }
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "年度共建档案",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        text = "随时查看 ${campaign.targetReportYear} 及往年个人曲库共建报告",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Text(
                    text = "查看",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.Medium,
                )
            }
        }
    }

    if (showArchiveDialog) {
        AnnualReportArchiveDialog(
            userId = userId,
            campaign = campaign,
            onDismiss = { showArchiveDialog = false },
            onSelectYear = { year ->
                showArchiveDialog = false
                onOpenYear(year)
            },
        )
    }
}

@Composable
private fun AnnualReportArchiveDialog(
    userId: Long,
    campaign: AnnualReportCampaignPolicy.CampaignState,
    onDismiss: () -> Unit,
    onSelectYear: (Int) -> Unit,
) {
    val context = LocalContext.current
    val nowMillis = remember { Instant.now().toEpochMilli() }
    val yearRows = remember(userId, campaign.targetReportYear) {
        val cachedYears = AnnualReportYearIndex.discoverCachedYears(
            cacheDir = AnnualReportRepository.cacheDir(context),
            userId = userId,
        )
        val candidateYears = LinkedHashSet<Int>()
        candidateYears.add(campaign.targetReportYear)
        cachedYears.forEach { candidateYears.add(it) }
        // 提供近 3 年可选历史查询入口（不伪造数据，点击后按真实贡献流拉取）
        for (offset in 1..2) {
            val prev = campaign.targetReportYear - offset
            if (prev >= 2022) candidateYears.add(prev)
        }
        candidateYears.sortedDescending().map { y ->
            val hasCache = y in cachedYears
            val edition = AnnualReportLifecycle.computeEditionState(
                reportYear = y,
                nowMillis = nowMillis,
                isComplete = hasCache,
            )
            Triple(y, hasCache, edition)
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = "年度共建档案",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.SemiBold,
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "统计统一采用中国标准时间（UTC+8）[1月1日 00:00, 次年1月1日 00:00)。未缓存的往年报告将在打开时按真实贡献流实时拉取。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(modifier = Modifier.height(4.dp))
                yearRows.forEach { (year, hasCache, edition) ->
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .clickable { onSelectYear(year) },
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "${year} 年度共建报告",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold,
                                )
                                Text(
                                    text = if (hasCache) {
                                        "${edition.label} · 本机已存档"
                                    } else {
                                        "${edition.label} · 点击按真实贡献流生成"
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Text(
                                text = "打开",
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.primary,
                                fontWeight = FontWeight.Medium,
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("关闭")
            }
        },
    )
}
