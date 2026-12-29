package com.auramusic.wiki.classic

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.suqi8.coui.kmp.basic.Icon
import io.github.suqi8.coui.kmp.icon.COUIIcons
import io.github.suqi8.coui.kmp.icon.extended.Download
import io.github.suqi8.coui.kmp.icon.extended.Ok
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** 钻取查询条件（支持从故事页任意图表/里程碑/状态格秒开本地明细，零额外网络请求）。 */
internal sealed interface AnnualDrillDownQuery {
    val title: String
    val subtitle: String

    data class ByMonth(val month: Int) : AnnualDrillDownQuery {
        override val title: String = "${month} 月贡献明细"
        override val subtitle: String = "按提交时间归属该月的全部曲库共建记录"
    }

    data class ByDomain(val type: Int) : AnnualDrillDownQuery {
        override val title: String = "「${AnnualReportAggregator.typeDisplayName(type)}」领域明细"
        override val subtitle: String = "该共建方向下的全部年度提交记录"
    }

    data class ByStatus(val statusBucket: StatusBucket) : AnnualDrillDownQuery {
        override val title: String = "「${statusBucket.label}」贡献明细"
        override val subtitle: String = "按当前审核状态筛选的年度提交记录"
    }

    data class ByDayOfYear(val dayOfYear: Int, val label: String) : AnnualDrillDownQuery {
        override val title: String = "$label 共建明细"
        override val subtitle: String = "该日提交的全部曲库共建记录"
    }

    data class ByArtist(val artistName: String) : AnnualDrillDownQuery {
        override val title: String = "「$artistName」相关共建"
        override val subtitle: String = "精确匹配该音乐人的年度共建记录"
    }

    data class ByWork(val work: AnnualWorkStat) : AnnualDrillDownQuery {
        override val title: String = "「${work.name}」共建明细"
        override val subtitle: String = "精确匹配该作品的年度共建记录"
    }

    data class ByPointCategory(val category: AnnualPointCategory?) : AnnualDrillDownQuery {
        override val title: String = category?.displayName ?: "全部年度积分流水"
        override val subtitle: String = "按真实带时间戳积分流水筛选"
    }
}

internal enum class StatusBucket(val label: String) {
    APPROVED("审核通过"),
    PARTIAL("部分通过"),
    REJECTED("未采纳"),
    PENDING("待审核/审核中"),
    UNKNOWN("其他状态"),
}

internal fun AnnualContributionLite.matchesBucket(bucket: StatusBucket): Boolean = when (bucket) {
    StatusBucket.APPROVED -> status == Contribution.STATUS_APPROVED
    StatusBucket.PARTIAL -> status == Contribution.STATUS_PARTIAL
    StatusBucket.REJECTED -> status == Contribution.STATUS_REJECTED
    StatusBucket.PENDING -> status == Contribution.STATUS_PENDING || status == Contribution.STATUS_AUDITING
    StatusBucket.UNKNOWN -> status != Contribution.STATUS_APPROVED &&
        status != Contribution.STATUS_PARTIAL &&
        status != Contribution.STATUS_REJECTED &&
        status != Contribution.STATUS_PENDING &&
        status != Contribution.STATUS_AUDITING
}

/**
 * 透明共建人格判定依据对话框（D 项：允许用户核查每条判定规则与真实数值）。
 */
@Composable
internal fun PersonaEvidenceDialog(
    persona: AnnualPersonaProfile,
    theme: StoryVisualTheme,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = theme.surfaceElevated,
        titleContentColor = theme.onBackground,
        textContentColor = theme.onMuted,
        title = {
            Column {
                Text(
                    text = "共建人格判定依据",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = theme.onBackground,
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = persona.combinedTitle,
                    style = MaterialTheme.typography.labelLarge,
                    color = theme.primary,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        },
        text = {
            val scrollState = rememberScrollState()
            Column(
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier
                    .heightIn(max = 380.dp)
                    .annualReportScrollEdgeEffect(scrollState)
                    .verticalScroll(scrollState),
            ) {
                Text(
                    text = if (persona.meetsThreshold) {
                        "基于真实提交统计（样本 ${persona.sampleCount} 条），所有标签均按公开规则生成："
                    } else {
                        "当前年度样本 ${persona.sampleCount} 条，未达 ${persona.minSampleThreshold} 条深度分类门槛，暂不强行贴标签："
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = theme.onMuted,
                )
                for (ev in persona.evidences) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(
                                if (ev.matched) theme.primary.copy(alpha = if (theme.isDark) 0.18f else 0.10f)
                                else theme.onBackground.copy(alpha = 0.05f),
                            )
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = ev.label,
                                style = MaterialTheme.typography.labelMedium,
                                color = theme.onBackground,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Text(
                                text = "实测：${ev.actualText}",
                                style = MaterialTheme.typography.bodySmall,
                                color = if (ev.matched) theme.primary else theme.onMuted,
                                fontWeight = if (ev.matched) FontWeight.SemiBold else FontWeight.Normal,
                            )
                            Text(
                                text = "规则：${ev.ruleText}",
                                style = MaterialTheme.typography.labelSmall,
                                color = theme.onMuted,
                            )
                        }
                        if (ev.matched) {
                            Spacer(modifier = Modifier.width(6.dp))
                            Icon(
                                imageVector = COUIIcons.Ok,
                                contentDescription = "已命中",
                                tint = theme.primary,
                                modifier = Modifier.size(16.dp),
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("知道了", color = theme.primary)
            }
        },
    )
}

/**
 * 故事页点击图表/状态/里程碑后的轻量钻取弹窗（直接消费本地压缩索引，零额外网络请求）。
 */
@Composable
internal fun AnnualDrillDownDialog(
    query: AnnualDrillDownQuery,
    details: AnnualReportDetails?,
    detailsLoading: Boolean,
    zoneIdStr: String,
    theme: StoryVisualTheme,
    onRequestDetails: () -> Unit,
    onOpenDataDetail: () -> Unit = {},
    onDismiss: () -> Unit,
) {
    LaunchedEffect(query, details) {
        if (details == null) {
            onRequestDetails()
        }
    }
    val context = LocalContext.current
    val zone = remember(zoneIdStr) {
        runCatching { ZoneId.of(zoneIdStr) }.getOrDefault(ZoneId.systemDefault())
    }
    val timeFmt = remember { DateTimeFormatter.ofPattern("MM-dd HH:mm", Locale.CHINA) }

    val filteredContribs = remember(query, details) {
        if (details == null || query is AnnualDrillDownQuery.ByPointCategory) {
            emptyList()
        } else {
            val base = when (query) {
                is AnnualDrillDownQuery.ByMonth -> details.contributions.filter { it.month == query.month }
                is AnnualDrillDownQuery.ByDomain -> details.contributions.filter { it.type == query.type }
                is AnnualDrillDownQuery.ByStatus -> details.contributions.filter { it.matchesBucket(query.statusBucket) }
                is AnnualDrillDownQuery.ByDayOfYear -> details.contributions.filter { it.dayOfYear == query.dayOfYear }
                is AnnualDrillDownQuery.ByArtist -> details.contributions.filter {
                    AnnualReportAggregator.matchesArtistDrillDown(it, query.artistName)
                }

                is AnnualDrillDownQuery.ByWork -> details.contributions.filter {
                    AnnualReportAggregator.matchesWorkDrillDown(it, query.work)
                }

                is AnnualDrillDownQuery.ByPointCategory -> emptyList()
            }
            base.asReversed()
        }
    }

    val filteredPoints = remember(query, details) {
        if (details == null || query !is AnnualDrillDownQuery.ByPointCategory) {
            emptyList()
        } else {
            val base = if (query.category == null) {
                details.points
            } else {
                details.points.filter { it.category == query.category }
            }
            base.asReversed()
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = theme.surfaceElevated,
        titleContentColor = theme.onBackground,
        title = {
            Column {
                Text(
                    text = query.title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = theme.onBackground,
                )
                Spacer(modifier = Modifier.height(2.dp))
                val countText = when {
                    details == null -> query.subtitle
                    query is AnnualDrillDownQuery.ByPointCategory -> "共 ${filteredPoints.size} 条记录 · ${query.subtitle}"
                    else -> "共 ${filteredContribs.size} 条记录 · 点击条目默认用网易云音乐打开"
                }
                Text(
                    text = countText,
                    style = MaterialTheme.typography.labelSmall,
                    color = theme.onMuted,
                )
            }
        },
        text = {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 96.dp, max = 380.dp),
            ) {
                when {
                    detailsLoading && details == null -> {
                        CircularProgressIndicator(
                            color = theme.primary,
                            modifier = Modifier.align(Alignment.Center),
                        )
                    }

                    details == null -> {
                        Text(
                            text = "本地明细索引尚未生成，请点击右上角刷新年度报告后重试。",
                            style = MaterialTheme.typography.bodySmall,
                            color = theme.onMuted,
                            modifier = Modifier.align(Alignment.Center),
                        )
                    }

                    query is AnnualDrillDownQuery.ByPointCategory -> {
                        if (filteredPoints.isEmpty()) {
                            Text(
                                text = "该分类下暂无流水记录",
                                style = MaterialTheme.typography.bodySmall,
                                color = theme.onMuted,
                                modifier = Modifier.align(Alignment.Center),
                            )
                        } else {
                            val listState = rememberLazyListState()
                            val shownPoints = filteredPoints.take(300)
                            LazyColumn(
                                state = listState,
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                                contentPadding = PaddingValues(vertical = 4.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(max = 380.dp)
                                    .annualReportScrollEdgeEffect(listState),
                            ) {
                                items(shownPoints) { pt ->
                                    PointLiteRow(pt = pt, zone = zone, fmt = timeFmt, theme = theme)
                                }
                                if (filteredPoints.size > shownPoints.size) {
                                    item(key = "more_points") {
                                        TextButton(
                                            onClick = {
                                                onDismiss()
                                                onOpenDataDetail()
                                            },
                                            modifier = Modifier.fillMaxWidth(),
                                        ) {
                                            Text(
                                                text = "仅展示最近 300 条 · 前往数据明细查看全部 ${filteredPoints.size} 条 ›",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = theme.primary,
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    filteredContribs.isEmpty() -> {
                        Text(
                            text = "该条件下暂无贡献记录",
                            style = MaterialTheme.typography.bodySmall,
                            color = theme.onMuted,
                            modifier = Modifier.align(Alignment.Center),
                        )
                    }

                    else -> {
                        val listState = rememberLazyListState()
                        val shownContribs = filteredContribs.take(300)
                        LazyColumn(
                            state = listState,
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                            contentPadding = PaddingValues(vertical = 4.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = 380.dp)
                                .annualReportScrollEdgeEffect(listState),
                        ) {
                            items(shownContribs, key = { it.stableKey + "_" + it.createTime }) { item ->
                                ContributionLiteRow(
                                    item = item,
                                    zone = zone,
                                    fmt = timeFmt,
                                    theme = theme,
                                    onClick = {
                                        WikiLinks.openPreferNetEaseApp(context, item.toLinkContribution())
                                    },
                                )
                            }
                            if (filteredContribs.size > shownContribs.size) {
                                item(key = "more_contribs") {
                                    TextButton(
                                        onClick = {
                                            onDismiss()
                                            onOpenDataDetail()
                                        },
                                        modifier = Modifier.fillMaxWidth(),
                                    ) {
                                        Text(
                                            text = "仅展示最近 300 条 · 前往数据明细查看全部 ${filteredContribs.size} 条 ›",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = theme.primary,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("关闭", color = theme.primary)
            }
        },
    )
}

/**
 * 「数据详情模式（Data Detail）」：
 * 与沉浸式 Story 模式并存，提供全量可筛选贡献明细、积分流水明细与一键隐私安全 CSV 导出。
 */
@Composable
internal fun AnnualReportDataDetailContent(
    snapshot: AnnualReportSnapshot,
    details: AnnualReportDetails?,
    detailsLoading: Boolean,
    exportingCsv: Boolean,
    theme: StoryVisualTheme,
    onRequestDetails: () -> Unit,
    onExportCsv: () -> Unit,
    modifier: Modifier = Modifier,
) {
    LaunchedEffect(snapshot.generatedAtMillis, details) {
        if (details == null) {
            onRequestDetails()
        }
    }

    val context = LocalContext.current
    val zone = remember(snapshot.zoneId) {
        runCatching { ZoneId.of(snapshot.zoneId) }.getOrDefault(ZoneId.systemDefault())
    }
    val timeFmt = remember { DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm", Locale.CHINA) }

    // 0 = 贡献明细, 1 = 积分流水
    var subTab by rememberSaveable { mutableIntStateOf(0) }
    var selectedMonth by rememberSaveable { mutableIntStateOf(0) } // 0 = 全部
    var selectedType by rememberSaveable { mutableIntStateOf(-1) } // -1 = 全部
    var selectedBucket by rememberSaveable { mutableStateOf<StatusBucket?>(null) }
    var selectedPointCat by rememberSaveable { mutableStateOf<AnnualPointCategory?>(null) }

    val filteredContribs = remember(details, selectedMonth, selectedType, selectedBucket) {
        val src = details?.contributions ?: emptyList()
        src.asSequence()
            .filter { selectedMonth == 0 || it.month == selectedMonth }
            .filter { selectedType == -1 || it.type == selectedType }
            .filter { selectedBucket == null || it.matchesBucket(selectedBucket!!) }
            .toList()
            .asReversed()
    }

    val filteredPoints = remember(details, selectedPointCat) {
        val src = details?.points ?: emptyList()
        src.asSequence()
            .filter { selectedPointCat == null || it.category == selectedPointCat }
            .toList()
            .asReversed()
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp),
        contentAlignment = Alignment.TopCenter,
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 600.dp)
                .fillMaxSize(),
        ) {
            // 顶部摘要与 CSV 导出操作条
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(20.dp))
                    .background(theme.surfaceCard.copy(alpha = if (theme.isDark) 0.88f else 0.96f))
                    .border(1.dp, theme.border, RoundedCornerShape(20.dp))
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "${snapshot.year} 年度数据明细",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = theme.onBackground,
                    )
                    Text(
                        text = "共建 ${snapshot.totalContributions} 条 · 采纳率 ${
                            AnnualReportAggregator.formatRatePercent(snapshot.audit.effectiveApprovalRate)
                        } · 时区 ${snapshot.zoneId}",
                        style = MaterialTheme.typography.labelSmall,
                        color = theme.onMuted,
                        lineHeight = 16.sp,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                FilledTonalButton(
                    onClick = onExportCsv,
                    enabled = !exportingCsv && snapshot.totalContributions > 0,
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                    shape = RoundedCornerShape(14.dp),
                ) {
                    if (exportingCsv) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(14.dp),
                            strokeWidth = 2.dp,
                            color = theme.primary,
                        )
                    } else {
                        Icon(
                            imageVector = COUIIcons.Download,
                            contentDescription = null,
                            modifier = Modifier.size(15.dp),
                        )
                    }
                    Spacer(modifier = Modifier.width(5.dp))
                    Text(
                        text = "导出 CSV",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            // 贡献明细 / 积分流水 二级切换
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                DetailSegmentTab(
                    label = "贡献明细 (${snapshot.totalContributions})",
                    selected = subTab == 0,
                    theme = theme,
                    onClick = { subTab = 0 },
                    modifier = Modifier.weight(1f),
                )
                if (snapshot.points.available) {
                    DetailSegmentTab(
                        label = "积分流水 (${snapshot.points.recordCount})",
                        selected = subTab == 1,
                        theme = theme,
                        onClick = { subTab = 1 },
                        modifier = Modifier.weight(1f),
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            // 筛选芯片行（接入横向边缘柔边渐隐，消除右边缘硬裁）
            if (subTab == 0) {
                val monthChipScroll = rememberScrollState()
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .annualReportHorizontalEdgeEffect(monthChipScroll)
                        .horizontalScroll(monthChipScroll),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    FilterMiniChip("全年月", selectedMonth == 0, theme) { selectedMonth = 0 }
                    for (m in 1..12) {
                        val cnt = snapshot.monthlyStats.getOrNull(m - 1)?.totalCount ?: 0
                        if (cnt > 0) {
                            FilterMiniChip("${m}月($cnt)", selectedMonth == m, theme) {
                                selectedMonth = if (selectedMonth == m) 0 else m
                            }
                        }
                    }
                }
                Spacer(modifier = Modifier.height(6.dp))
                val typeChipScroll = rememberScrollState()
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .annualReportHorizontalEdgeEffect(typeChipScroll)
                        .horizontalScroll(typeChipScroll),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    FilterMiniChip("全部领域", selectedType == -1, theme) { selectedType = -1 }
                    for (stat in snapshot.typeDistribution) {
                        val label = "${AnnualReportAggregator.typeDisplayName(stat.type)}(${stat.count})"
                        FilterMiniChip(label, selectedType == stat.type, theme) {
                            selectedType = if (selectedType == stat.type) -1 else stat.type
                        }
                    }
                    StatusBucket.entries.forEach { b ->
                        val show = b != StatusBucket.UNKNOWN || snapshot.audit.unknownStatusCount > 0
                        if (show) {
                            FilterMiniChip(b.label, selectedBucket == b, theme) {
                                selectedBucket = if (selectedBucket == b) null else b
                            }
                        }
                    }
                }
            } else {
                val ptChipScroll = rememberScrollState()
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .annualReportHorizontalEdgeEffect(ptChipScroll)
                        .horizontalScroll(ptChipScroll),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    FilterMiniChip("全部分类", selectedPointCat == null, theme) { selectedPointCat = null }
                    AnnualPointCategory.entries
                        .filter { it != AnnualPointCategory.NEUTRAL_EVENT }
                        .forEach { cat ->
                            FilterMiniChip(cat.displayName, selectedPointCat == cat, theme) {
                                selectedPointCat = if (selectedPointCat == cat) null else cat
                            }
                        }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            // 列表主体
            Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                when {
                    detailsLoading && details == null -> {
                        CircularProgressIndicator(
                            color = theme.primary,
                            modifier = Modifier.align(Alignment.Center),
                        )
                    }

                    details == null -> {
                        Text(
                            text = "本地明细尚未缓存，点击右上角刷新报告后即可在此钻取与导出 CSV。",
                            style = MaterialTheme.typography.bodySmall,
                            color = theme.onMuted,
                            modifier = Modifier.align(Alignment.Center),
                        )
                    }

                    subTab == 0 -> {
                        if (filteredContribs.isEmpty()) {
                            Text(
                                text = "当前筛选条件下暂无贡献记录",
                                style = MaterialTheme.typography.bodySmall,
                                color = theme.onMuted,
                                modifier = Modifier.align(Alignment.Center),
                            )
                        } else {
                            val contribListState = rememberLazyListState()
                            LazyColumn(
                                state = contribListState,
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                                contentPadding = PaddingValues(top = 2.dp, bottom = 24.dp),
                                modifier = Modifier
                                    .fillMaxSize()
                                    .annualReportScrollEdgeEffect(contribListState),
                            ) {
                                item(key = "header_count") {
                                    Text(
                                        text = "命中 ${filteredContribs.size} 条记录 · 点击条目默认用网易云音乐打开（未安装自动跳浏览器）",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = theme.onMuted,
                                        lineHeight = 16.sp,
                                        modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp),
                                    )
                                }
                                items(filteredContribs, key = { it.stableKey + "_" + it.createTime }) { item ->
                                    ContributionLiteRow(
                                        item = item,
                                        zone = zone,
                                        fmt = timeFmt,
                                        theme = theme,
                                        onClick = {
                                            WikiLinks.openPreferNetEaseApp(context, item.toLinkContribution())
                                        },
                                    )
                                }
                            }
                        }
                    }

                    else -> {
                        if (filteredPoints.isEmpty()) {
                            Text(
                                text = "当前分类下暂无积分流水",
                                style = MaterialTheme.typography.bodySmall,
                                color = theme.onMuted,
                                modifier = Modifier.align(Alignment.Center),
                            )
                        } else {
                            val ptsListState = rememberLazyListState()
                            LazyColumn(
                                state = ptsListState,
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                                contentPadding = PaddingValues(top = 2.dp, bottom = 24.dp),
                                modifier = Modifier
                                    .fillMaxSize()
                                    .annualReportScrollEdgeEffect(ptsListState),
                            ) {
                                item(key = "pts_count") {
                                    Text(
                                        text = "命中 ${filteredPoints.size} 条积分流水（不含账户余额或 Cookie）",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = theme.onMuted,
                                        modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp),
                                    )
                                }
                                items(filteredPoints) { pt ->
                                    PointLiteRow(pt = pt, zone = zone, fmt = timeFmt, theme = theme)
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
private fun DetailSegmentTab(
    label: String,
    selected: Boolean,
    theme: StoryVisualTheme,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(14.dp)
    Box(
        modifier = modifier
            .clip(shape)
            .background(
                if (selected) theme.primary.copy(alpha = if (theme.isDark) 0.28f else 0.16f)
                else theme.surfaceCard.copy(alpha = 0.72f),
            )
            .border(1.dp, if (selected) theme.primary else theme.border, shape)
            .clickable(onClick = onClick)
            .padding(vertical = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = if (selected) theme.primary else theme.onBackground,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun FilterMiniChip(
    label: String,
    selected: Boolean,
    theme: StoryVisualTheme,
    onClick: () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(999.dp),
        color = if (selected) theme.primary else theme.surfaceCard.copy(alpha = 0.85f),
        border = if (selected) null else androidx.compose.foundation.BorderStroke(1.dp, theme.border),
        modifier = Modifier
            .clip(RoundedCornerShape(999.dp))
            .clickable(onClick = onClick),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = if (selected) Color.White else theme.onBackground,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
            modifier = Modifier.padding(horizontal = 11.dp, vertical = 6.dp),
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ContributionLiteRow(
    item: AnnualContributionLite,
    zone: ZoneId,
    fmt: DateTimeFormatter,
    theme: StoryVisualTheme,
    onClick: () -> Unit,
) {
    val statusColor = when (item.status) {
        Contribution.STATUS_APPROVED -> theme.success
        Contribution.STATUS_PARTIAL -> theme.warning
        Contribution.STATUS_REJECTED -> theme.danger
        Contribution.STATUS_PENDING, Contribution.STATUS_AUDITING -> theme.onMuted
        else -> theme.tertiary
    }
    val timeText = remember(item.createTime, zone) {
        if (item.createTime > 0L) Instant.ofEpochMilli(item.createTime).atZone(zone).format(fmt) else "—"
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(theme.surfaceCard.copy(alpha = if (theme.isDark) 0.84f else 0.96f))
            .border(1.dp, theme.border, RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 13.dp, vertical = 10.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Box(
            modifier = Modifier
                .padding(top = 6.dp)
                .size(8.dp)
                .clip(CircleShape)
                .background(statusColor),
        )
        Spacer(modifier = Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = item.name.ifEmpty { AnnualReportAggregator.typeDisplayName(item.type) },
                style = MaterialTheme.typography.bodyMedium,
                color = theme.onBackground,
                fontWeight = FontWeight.SemiBold,
                lineHeight = 20.sp,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (item.artistName.isNotEmpty()) {
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = item.artistName,
                    style = MaterialTheme.typography.labelSmall,
                    color = theme.onMuted,
                    lineHeight = 16.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(modifier = Modifier.height(4.dp))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = AnnualReportAggregator.typeDisplayName(item.type),
                    style = MaterialTheme.typography.labelSmall,
                    color = theme.primary,
                    fontWeight = FontWeight.Medium,
                )
                Text(
                    text = timeText,
                    style = MaterialTheme.typography.labelSmall,
                    color = theme.onMuted,
                )
                if (item.yunbeiNum > 0) {
                    Text(
                        text = "+${item.yunbeiNum} 云贝",
                        style = MaterialTheme.typography.labelSmall,
                        color = theme.warning,
                        fontWeight = FontWeight.Medium,
                    )
                }
                Text(
                    text = AnnualReportAggregator.statusDisplayName(item.status),
                    style = MaterialTheme.typography.labelSmall,
                    color = statusColor,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }
    }
}

@Composable
private fun PointLiteRow(
    pt: AnnualPointLite,
    zone: ZoneId,
    fmt: DateTimeFormatter,
    theme: StoryVisualTheme,
) {
    val timeText = remember(pt.createTime, zone) {
        if (pt.createTime > 0L) Instant.ofEpochMilli(pt.createTime).atZone(zone).format(fmt) else "—"
    }
    val ptsColor = when {
        pt.points > 0 -> theme.success
        pt.points < 0 -> theme.danger
        else -> theme.onMuted
    }
    val ptsText = when {
        pt.points > 0 -> "+${pt.points}"
        else -> "${pt.points}"
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(theme.surfaceCard.copy(alpha = if (theme.isDark) 0.82f else 0.95f))
            .border(1.dp, theme.border, RoundedCornerShape(14.dp))
            .padding(horizontal = 13.dp, vertical = 10.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = pt.title.ifEmpty { pt.category.displayName },
                style = MaterialTheme.typography.bodySmall,
                color = theme.onBackground,
                fontWeight = FontWeight.SemiBold,
                lineHeight = 19.sp,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(modifier = Modifier.height(3.dp))
            Text(
                text = "${pt.category.displayName} · $timeText",
                style = MaterialTheme.typography.labelSmall,
                color = theme.onMuted,
                lineHeight = 16.sp,
            )
        }
        Spacer(modifier = Modifier.width(10.dp))
        Text(
            text = ptsText,
            style = MaterialTheme.typography.titleSmall,
            color = ptsColor,
            fontWeight = FontWeight.Bold,
            fontSize = 15.sp,
        )
    }
}
