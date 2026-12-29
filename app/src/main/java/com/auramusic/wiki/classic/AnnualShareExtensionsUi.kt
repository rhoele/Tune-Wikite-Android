package com.auramusic.wiki.classic

import android.graphics.Bitmap
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * 分享工坊三层架构配置弹窗：
 * 1. [ShareContentModulesSheet]：内容层 — 结构化模块列表（名称 + 说明 + 关键数据摘要 + 开关），绝不平铺堆砌；
 * 2. [ShareStyleConfigSheet]：样式层 — 画幅 + 视觉缩略图主题卡 + 作品墙风格缩略图 + 可收起高级选项；
 * 3. [WorkWallPickerSheet]：作品墙管理 — 独立高比例 3 列真实封面网格，自然换行不截断，支持全选/精选/清空/筛选；
 * 4. [RejectionMethodologySheet]：已归档审核通知 — 独立「统计口径」说明页，不挤占主画面。
 */

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ShareContentModulesSheet(
    snapshot: AnnualReportSnapshot,
    options: AnnualShareOptions,
    availableBlocks: List<AnnualShareBlockId>,
    activeBlocks: Set<AnnualShareBlockId>,
    surfaceColor: Color,
    cardColor: Color,
    primaryColor: Color,
    warningColor: Color,
    onBackground: Color,
    onMuted: Color,
    borderColor: Color,
    isDark: Boolean,
    onToggleBlock: (AnnualShareBlockId) -> Unit,
    onOpenWorkWallPicker: () -> Unit,
    onOpenRejectionMethodology: () -> Unit,
    onDismiss: () -> Unit,
) {
    val view = LocalView.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = surfaceColor,
        contentColor = onBackground,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight(0.84f)
                .navigationBarsPadding()
                .padding(horizontal = 20.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "分享内容模块",
                        style = MaterialTheme.typography.titleMedium,
                        color = onBackground,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        text = "已选 ${activeBlocks.size} / ${availableBlocks.size} 项 · 切换后预览实时更新",
                        style = MaterialTheme.typography.labelSmall,
                        color = onMuted,
                    )
                }
                StudioSmallActionPill(
                    label = "完成",
                    highlighted = true,
                    primaryColor = primaryColor,
                    onBackground = onBackground,
                    borderColor = borderColor,
                    isDark = isDark,
                    onClick = onDismiss,
                )
            }

            Spacer(modifier = Modifier.height(14.dp))

            LazyColumn(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                contentPadding = PaddingValues(bottom = 24.dp),
            ) {
                items(availableBlocks, key = { it.wireId }) { block ->
                    val checked = block in activeBlocks
                    val (desc, summary) = describeShareBlock(block, snapshot, options)
                    val shape = RoundedCornerShape(18.dp)
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(shape)
                            .background(cardColor.copy(alpha = if (isDark) 0.90f else 0.96f))
                            .border(
                                width = 1.dp,
                                color = if (checked) primaryColor.copy(alpha = 0.48f) else borderColor,
                                shape = shape,
                            )
                            .clickable {
                                HapticsManager.tap(view)
                                onToggleBlock(block)
                            }
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        text = block.label,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = onBackground,
                                        fontWeight = FontWeight.Bold,
                                    )
                                    if (block == AnnualShareBlockId.ANNUAL_REJECTION_INSIGHTS) {
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Box(
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(999.dp))
                                                .background(warningColor.copy(alpha = if (isDark) 0.22f else 0.14f))
                                                .padding(horizontal = 7.dp, vertical = 2.dp),
                                        ) {
                                            Text(
                                                text = "本机样本",
                                                color = warningColor,
                                                fontSize = 10.sp,
                                                fontWeight = FontWeight.SemiBold,
                                            )
                                        }
                                    }
                                }
                                Spacer(modifier = Modifier.height(2.dp))
                                Text(
                                    text = desc,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = onMuted,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    text = summary,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (checked) primaryColor else onMuted,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            Spacer(modifier = Modifier.width(10.dp))
                            Switch(
                                checked = checked,
                                onCheckedChange = {
                                    HapticsManager.tap(view)
                                    onToggleBlock(block)
                                },
                            )
                        }

                        if (block == AnnualShareBlockId.WORK_WALL && checked && snapshot.works.worksWall.isNotEmpty()) {
                            Spacer(modifier = Modifier.height(8.dp))
                            val visibleCount = snapshot.works.worksWall.count { it.key !in options.workWallConfig.excludedKeys }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = "风格：${options.workWallConfig.theme.label} · ${options.workWallConfig.mode.label}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = onMuted,
                                )
                                StudioSmallActionPill(
                                    label = "管理作品 ($visibleCount/${snapshot.works.worksWall.size}) ›",
                                    highlighted = true,
                                    primaryColor = primaryColor,
                                    onBackground = onBackground,
                                    borderColor = borderColor,
                                    isDark = isDark,
                                    onClick = onOpenWorkWallPicker,
                                )
                            }
                        }

                        if (block == AnnualShareBlockId.ANNUAL_REJECTION_INSIGHTS) {
                            Spacer(modifier = Modifier.height(8.dp))
                            val insights = options.rejectionInsights
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                val hint = if (insights != null && !insights.canGenerateStandaloneShare) {
                                    "明确原因不足 3 条，不建议单独出排行图"
                                } else {
                                    "按收到时间统计 · 不含私信原文与隐私"
                                }
                                Text(
                                    text = hint,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (insights != null && !insights.canGenerateStandaloneShare) warningColor else onMuted,
                                    modifier = Modifier.weight(1f),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                StudioSmallActionPill(
                                    label = "统计口径 ›",
                                    highlighted = false,
                                    primaryColor = primaryColor,
                                    onBackground = onBackground,
                                    borderColor = borderColor,
                                    isDark = isDark,
                                    onClick = onOpenRejectionMethodology,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ShareStyleConfigSheet(
    snapshot: AnnualReportSnapshot,
    options: AnnualShareOptions,
    basePalette: AnnualShareCardPalette,
    availableFormats: List<AnnualShareCardFormat>,
    workWallActive: Boolean,
    exporting: Boolean,
    exportingCsv: Boolean,
    surfaceColor: Color,
    cardColor: Color,
    primaryColor: Color,
    onBackground: Color,
    onMuted: Color,
    borderColor: Color,
    isDark: Boolean,
    onSelectFormat: (AnnualShareCardFormat) -> Unit,
    onSelectTheme: (AnnualShareTheme) -> Unit,
    onUpdateWorkWallConfig: (AnnualWorkWallEngine.WallConfig) -> Unit,
    onSwitchToStoryFullWorkWall: () -> Unit,
    onToggleIncludeNickname: (Boolean) -> Unit,
    onOpenOrchestrator: () -> Unit,
    onExportCsv: () -> Unit,
    onRegenerate: () -> Unit,
    onDismiss: () -> Unit,
) {
    val view = LocalView.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var advancedExpanded by remember { mutableStateOf(false) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = surfaceColor,
        contentColor = onBackground,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight(0.84f)
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 4.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "画幅与视觉样式",
                        style = MaterialTheme.typography.titleMedium,
                        color = onBackground,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        text = "调整画幅比例、艺术主题与作品墙陈列方式",
                        style = MaterialTheme.typography.labelSmall,
                        color = onMuted,
                    )
                }
                StudioSmallActionPill(
                    label = "完成",
                    highlighted = true,
                    primaryColor = primaryColor,
                    onBackground = onBackground,
                    borderColor = borderColor,
                    isDark = isDark,
                    onClick = onDismiss,
                )
            }

            Spacer(modifier = Modifier.height(16.dp))

            // 1. 画幅比例
            Text(
                text = "卡片画幅",
                style = MaterialTheme.typography.labelMedium,
                color = onMuted,
                fontWeight = FontWeight.SemiBold,
            )
            Spacer(modifier = Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                for (fmt in availableFormats) {
                    val selected = options.format == fmt
                    val shape = RoundedCornerShape(14.dp)
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .clip(shape)
                            .background(
                                if (selected) primaryColor.copy(alpha = if (isDark) 0.22f else 0.14f)
                                else cardColor,
                            )
                            .border(
                                width = if (selected) 1.5.dp else 1.dp,
                                color = if (selected) primaryColor else borderColor,
                                shape = shape,
                            )
                            .clickable {
                                HapticsManager.tap(view)
                                onSelectFormat(fmt)
                            }
                            .padding(vertical = 10.dp, horizontal = 6.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Text(
                            text = fmt.label,
                            style = MaterialTheme.typography.labelSmall,
                            color = if (selected) primaryColor else onBackground,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(18.dp))

            // 2. 视觉主题缩略图卡片（真实配色/构图预览，非文本 Chip）
            Text(
                text = "视觉主题",
                style = MaterialTheme.typography.labelMedium,
                color = onMuted,
                fontWeight = FontWeight.SemiBold,
            )
            Spacer(modifier = Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                for (t in AnnualShareTheme.entries) {
                    val pal = remember(t, basePalette) { AnnualShareCardPalette.resolve(t, basePalette) }
                    val selected = options.theme == t
                    val cardShape = RoundedCornerShape(16.dp)
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .clip(cardShape)
                            .background(cardColor)
                            .border(
                                width = if (selected) 2.dp else 1.dp,
                                color = if (selected) primaryColor else borderColor,
                                shape = cardShape,
                            )
                            .clickable {
                                HapticsManager.tap(view)
                                onSelectTheme(t)
                            }
                            .padding(6.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        // 迷你海报视觉缩略图
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .aspectRatio(0.78f)
                                .clip(RoundedCornerShape(10.dp))
                                .background(
                                    Brush.linearGradient(
                                        listOf(
                                            Color(pal.backgroundArgb),
                                            Color(pal.surfaceElevatedArgb),
                                        ),
                                    ),
                                )
                                .padding(8.dp),
                        ) {
                            Column(
                                modifier = Modifier.fillMaxSize(),
                                verticalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Box(
                                    modifier = Modifier
                                        .width(22.dp)
                                        .height(4.dp)
                                        .clip(CircleShape)
                                        .background(Color(pal.primaryArgb)),
                                )
                                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth(0.72f)
                                            .height(6.dp)
                                            .clip(CircleShape)
                                            .background(Color(pal.onBackgroundArgb).copy(alpha = 0.82f)),
                                    )
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth(0.95f)
                                            .height(14.dp)
                                            .clip(RoundedCornerShape(4.dp))
                                            .background(Color(pal.primaryArgb).copy(alpha = 0.28f)),
                                    )
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth(0.55f)
                                            .height(4.dp)
                                            .clip(CircleShape)
                                            .background(Color(pal.onSurfaceMutedArgb).copy(alpha = 0.55f)),
                                    )
                                }
                            }
                        }
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = t.label,
                            style = MaterialTheme.typography.labelSmall,
                            color = if (selected) primaryColor else onBackground,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }

            // 3. 作品墙陈列风格缩略图（仅当作品墙模块启用时展示）
            if (workWallActive && snapshot.works.worksWall.isNotEmpty()) {
                Spacer(modifier = Modifier.height(18.dp))
                Text(
                    text = "作品墙陈列风格",
                    style = MaterialTheme.typography.labelMedium,
                    color = onMuted,
                    fontWeight = FontWeight.SemiBold,
                )
                Spacer(modifier = Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    for (wt in AnnualWorkWallEngine.WallTheme.entries) {
                        val selected = options.workWallConfig.theme == wt
                        val shape = RoundedCornerShape(16.dp)
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .clip(shape)
                                .background(cardColor)
                                .border(
                                    width = if (selected) 2.dp else 1.dp,
                                    color = if (selected) primaryColor else borderColor,
                                    shape = shape,
                                )
                                .clickable {
                                    HapticsManager.tap(view)
                                    onUpdateWorkWallConfig(options.workWallConfig.copy(theme = wt))
                                }
                                .padding(8.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            WorkWallThemeGlyph(
                                theme = wt,
                                primaryColor = primaryColor,
                                mutedColor = onMuted,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(44.dp),
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = wt.label,
                                style = MaterialTheme.typography.labelSmall,
                                color = if (selected) primaryColor else onBackground,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))
                val isSquare = options.format == AnnualShareCardFormat.SQUARE_1_1
                val visibleCount = snapshot.works.worksWall.count { it.key !in options.workWallConfig.excludedKeys }
                if (isSquare) {
                    val overflow = (visibleCount - 9).coerceAtLeast(0)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = if (overflow > 0) "1:1 展示前 9 件，另有 +$overflow 件" else "1:1 精选 3×3 作品墙",
                            style = MaterialTheme.typography.labelSmall,
                            color = onMuted,
                        )
                        if (overflow > 0) {
                            StudioSmallActionPill(
                                label = "切至 9:16 完整多卡",
                                highlighted = true,
                                primaryColor = primaryColor,
                                onBackground = onBackground,
                                borderColor = borderColor,
                                isDark = isDark,
                                onClick = onSwitchToStoryFullWorkWall,
                            )
                        }
                    }
                } else {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        for (m in AnnualWorkWallEngine.WallMode.entries) {
                            StudioSmallActionPill(
                                label = m.label,
                                highlighted = options.workWallConfig.mode == m,
                                primaryColor = primaryColor,
                                onBackground = onBackground,
                                borderColor = borderColor,
                                isDark = isDark,
                                onClick = { onUpdateWorkWallConfig(options.workWallConfig.copy(mode = m)) },
                            )
                        }
                        if (options.workWallConfig.theme == AnnualWorkWallEngine.WallTheme.COLLAGE) {
                            StudioSmallActionPill(
                                label = if (options.workWallConfig.denseStoryGrid) "4×4 密排" else "3×4 标准",
                                highlighted = options.workWallConfig.denseStoryGrid,
                                primaryColor = primaryColor,
                                onBackground = onBackground,
                                borderColor = borderColor,
                                isDark = isDark,
                                onClick = {
                                    onUpdateWorkWallConfig(
                                        options.workWallConfig.copy(denseStoryGrid = !options.workWallConfig.denseStoryGrid),
                                    )
                                },
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(18.dp))

            // 4. 高级选项（默认收起，保持主界面清爽）
            val advShape = RoundedCornerShape(16.dp)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(advShape)
                    .background(cardColor)
                    .border(1.dp, borderColor, advShape)
                    .padding(horizontal = 14.dp, vertical = 12.dp),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            HapticsManager.tap(view)
                            advancedExpanded = !advancedExpanded
                        },
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = "高级选项（昵称、故事编排与数据导出）",
                        style = MaterialTheme.typography.labelMedium,
                        color = onBackground,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        text = if (advancedExpanded) "收起 ▲" else "展开 ▼",
                        style = MaterialTheme.typography.labelSmall,
                        color = primaryColor,
                    )
                }

                AnimatedVisibility(visible = advancedExpanded) {
                    Column(modifier = Modifier.padding(top = 12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "分享图显示昵称",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = onBackground,
                                    fontWeight = FontWeight.SemiBold,
                                )
                                Text(
                                    text = "默认隐藏，开启后将在卡片署名区域显示当前账号昵称",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = onMuted,
                                )
                            }
                            Spacer(modifier = Modifier.width(8.dp))
                            Switch(
                                checked = options.includeNickname,
                                enabled = snapshot.nickname.isNotEmpty() && !exporting,
                                onCheckedChange = onToggleIncludeNickname,
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            StudioSmallActionPill(
                                label = "故事编排 ›",
                                highlighted = false,
                                primaryColor = primaryColor,
                                onBackground = onBackground,
                                borderColor = borderColor,
                                isDark = isDark,
                                onClick = {
                                    onDismiss()
                                    onOpenOrchestrator()
                                },
                            )
                            StudioSmallActionPill(
                                label = if (exportingCsv) "导出中…" else "导出年度 CSV",
                                highlighted = false,
                                primaryColor = primaryColor,
                                onBackground = onBackground,
                                borderColor = borderColor,
                                isDark = isDark,
                                onClick = {
                                    if (!exportingCsv) onExportCsv()
                                },
                            )
                            StudioSmallActionPill(
                                label = "重扫数据",
                                highlighted = false,
                                primaryColor = primaryColor,
                                onBackground = onBackground,
                                borderColor = borderColor,
                                isDark = isDark,
                                onClick = {
                                    onDismiss()
                                    onRegenerate()
                                },
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(24.dp))
        }
    }
}

private enum class WorkWallFilter(val label: String) {
    ALL("全部"),
    SELECTED("已选"),
    ALBUM("专辑"),
    SONG("歌曲"),
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun WorkWallPickerSheet(
    works: List<AnnualWorkStat>,
    config: AnnualWorkWallEngine.WallConfig,
    imageMap: Map<String, Bitmap>,
    surfaceColor: Color,
    cardColor: Color,
    primaryColor: Color,
    onBackground: Color,
    onMuted: Color,
    borderColor: Color,
    isDark: Boolean,
    onUpdateConfig: (AnnualWorkWallEngine.WallConfig) -> Unit,
    onDismiss: () -> Unit,
) {
    val view = LocalView.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var filter by remember { mutableStateOf(WorkWallFilter.ALL) }

    val selectedCount = remember(works, config.excludedKeys) {
        works.count { it.key !in config.excludedKeys }
    }
    val filteredWorks = remember(works, config.excludedKeys, filter) {
        when (filter) {
            WorkWallFilter.ALL -> works
            WorkWallFilter.SELECTED -> works.filter { it.key !in config.excludedKeys }
            WorkWallFilter.ALBUM -> works.filter {
                it.primaryType == NetEaseWikiClient.TYPE_ALBUM || it.resolvedAlbumId > 0L
            }
            WorkWallFilter.SONG -> works.filter {
                it.primaryType != NetEaseWikiClient.TYPE_ALBUM
            }
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = surfaceColor,
        contentColor = onBackground,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight(0.88f)
                .navigationBarsPadding()
                .padding(horizontal = 18.dp),
        ) {
            // 顶栏：标题 + 已选/总数 + 完成
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "管理年度作品墙",
                        style = MaterialTheme.typography.titleMedium,
                        color = onBackground,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        text = "已选 $selectedCount / ${works.size} 件作品 · 轻触封面切换展示",
                        style = MaterialTheme.typography.labelSmall,
                        color = onMuted,
                    )
                }
                StudioSmallActionPill(
                    label = "完成",
                    highlighted = true,
                    primaryColor = primaryColor,
                    onBackground = onBackground,
                    borderColor = borderColor,
                    isDark = isDark,
                    onClick = onDismiss,
                )
            }

            Spacer(modifier = Modifier.height(12.dp))

            // 快捷操作行：全选 / 恢复精选 / 清空
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                StudioSmallActionPill(
                    label = "全选",
                    highlighted = selectedCount == works.size,
                    primaryColor = primaryColor,
                    onBackground = onBackground,
                    borderColor = borderColor,
                    isDark = isDark,
                    onClick = { onUpdateConfig(config.copy(excludedKeys = emptySet())) },
                )
                StudioSmallActionPill(
                    label = "恢复默认精选",
                    highlighted = false,
                    primaryColor = primaryColor,
                    onBackground = onBackground,
                    borderColor = borderColor,
                    isDark = isDark,
                    onClick = {
                        val curatedExclude = works.drop(9).map { it.key }.toSet()
                        onUpdateConfig(config.copy(excludedKeys = curatedExclude))
                    },
                )
                StudioSmallActionPill(
                    label = "清空",
                    highlighted = selectedCount == 0,
                    primaryColor = primaryColor,
                    onBackground = onBackground,
                    borderColor = borderColor,
                    isDark = isDark,
                    onClick = {
                        onUpdateConfig(config.copy(excludedKeys = works.map { it.key }.toSet()))
                    },
                )
            }

            Spacer(modifier = Modifier.height(10.dp))

            // 筛选条
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                for (f in WorkWallFilter.entries) {
                    StudioSmallActionPill(
                        label = f.label,
                        highlighted = filter == f,
                        primaryColor = primaryColor,
                        onBackground = onBackground,
                        borderColor = borderColor,
                        isDark = isDark,
                        onClick = { filter = f },
                    )
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            // 3 列真实封面网格（封面下方自然 2 行换行展示完整曲名，绝不截断成不可辨认碎片）
            LazyVerticalGrid(
                columns = GridCells.Fixed(3),
                modifier = Modifier.weight(1f),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
                contentPadding = PaddingValues(bottom = 24.dp),
            ) {
                items(filteredWorks, key = { it.key }) { work ->
                    val selected = work.key !in config.excludedKeys
                    val bmp = remember(work.coverUrl, imageMap) {
                        if (work.coverUrl.isNotBlank()) {
                            imageMap[work.coverUrl]
                                ?: runCatching { CoverLoader.get().cachedBitmap(work.coverUrl, 220) }.getOrNull()
                        } else {
                            null
                        }
                    }

                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .alpha(if (selected) 1f else 0.52f)
                            .clickable {
                                HapticsManager.tap(view)
                                val next = LinkedHashSet(config.excludedKeys)
                                if (selected) next.add(work.key) else next.remove(work.key)
                                onUpdateConfig(config.copy(excludedKeys = next))
                            },
                    ) {
                        val coverShape = RoundedCornerShape(14.dp)
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .aspectRatio(1f)
                                .clip(coverShape)
                                .background(cardColor)
                                .border(
                                    width = if (selected) 2.5.dp else 1.dp,
                                    color = if (selected) primaryColor else borderColor,
                                    shape = coverShape,
                                ),
                        ) {
                            if (bmp != null && !bmp.isRecycled) {
                                Image(
                                    bitmap = bmp.asImageBitmap(),
                                    contentDescription = work.name,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize(),
                                )
                            } else {
                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .background(primaryColor.copy(alpha = if (isDark) 0.18f else 0.10f)),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Text(
                                        text = work.name.trim().firstOrNull()?.toString() ?: "♪",
                                        color = primaryColor,
                                        fontSize = 24.sp,
                                        fontWeight = FontWeight.Bold,
                                    )
                                }
                            }

                            // 右上角选中角标
                            Box(
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .padding(6.dp)
                                    .size(22.dp)
                                    .clip(CircleShape)
                                    .background(
                                        if (selected) primaryColor else Color.Black.copy(alpha = 0.45f),
                                    )
                                    .border(1.dp, Color.White.copy(alpha = 0.85f), CircleShape),
                                contentAlignment = Alignment.Center,
                            ) {
                                if (selected) {
                                    Text(
                                        text = "✓",
                                        color = Color.White,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold,
                                    )
                                }
                            }

                            // 左下角次数小标
                            Box(
                                modifier = Modifier
                                    .align(Alignment.BottomStart)
                                    .padding(6.dp)
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(Color.Black.copy(alpha = 0.62f))
                                    .padding(horizontal = 6.dp, vertical = 2.dp),
                            ) {
                                Text(
                                    text = "${work.count}次",
                                    color = Color.White,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.SemiBold,
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(6.dp))

                        // 自然换行显示名称，不强行截断成不可辨认碎片
                        Text(
                            text = work.name,
                            style = MaterialTheme.typography.labelMedium,
                            color = onBackground,
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                            maxLines = 2,
                            softWrap = true,
                            overflow = TextOverflow.Ellipsis,
                            lineHeight = 16.sp,
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun RejectionMethodologySheet(
    insights: AnnualRejectionInsights.InsightsSummary,
    surfaceColor: Color,
    cardColor: Color,
    primaryColor: Color,
    warningColor: Color,
    onBackground: Color,
    onMuted: Color,
    borderColor: Color,
    isDark: Boolean,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = surfaceColor,
        contentColor = onBackground,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "已归档审核通知 · 统计口径",
                    style = MaterialTheme.typography.titleMedium,
                    color = onBackground,
                    fontWeight = FontWeight.Bold,
                )
                StudioSmallActionPill(
                    label = "知道了",
                    highlighted = true,
                    primaryColor = primaryColor,
                    onBackground = onBackground,
                    borderColor = borderColor,
                    isDark = isDark,
                    onClick = onDismiss,
                )
            }

            MethodologyItemCard(
                title = "数据来源与时间口径",
                body = "来源于本机同步的「曲库小学妹」历史私信通知（归档上限 ${AnnualRejectionInsights.ARCHIVE_CAP} 条），按通知收到时间归属 ${insights.year} 年；不含 contributionId 映射，与贡献流年度退回数（${insights.contributionRejectedCount} 条）分属双口径，不合并计算。",
                cardColor = cardColor,
                onBackground = onBackground,
                onMuted = onMuted,
                borderColor = borderColor,
            )
            MethodologyItemCard(
                title = "三类语义独立划分（不混算排行）",
                body = "本机 ${insights.archivedNoticeCount} 条样本中：明确原因 ${insights.explicitCount} 条参与主要原因 Top 排行（百分比分母为明确原因数）；「其他说明（未细分）」${insights.unspecifiedCount} 条与「未识别通知」${insights.unrecognizedCount} 条均独立展示，不参与 Top 排名。",
                cardColor = cardColor,
                onBackground = onBackground,
                onMuted = onMuted,
                borderColor = borderColor,
            )
            MethodologyItemCard(
                title = "隐私保护承诺",
                body = "分享图仅展示标准化原因类别、计数与样本内占比，绝不输出私信原文、昵称、UID 或任何 @ 提及。",
                cardColor = cardColor,
                onBackground = onBackground,
                onMuted = onMuted,
                borderColor = warningColor.copy(alpha = 0.45f),
            )
            Spacer(modifier = Modifier.height(12.dp))
        }
    }
}

@Composable
private fun MethodologyItemCard(
    title: String,
    body: String,
    cardColor: Color,
    onBackground: Color,
    onMuted: Color,
    borderColor: Color,
) {
    val shape = RoundedCornerShape(16.dp)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(cardColor)
            .border(1.dp, borderColor, shape)
            .padding(horizontal = 14.dp, vertical = 12.dp),
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.labelLarge,
            color = onBackground,
            fontWeight = FontWeight.Bold,
        )
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = body,
            style = MaterialTheme.typography.bodySmall,
            color = onMuted,
            lineHeight = 19.sp,
        )
    }
}

@Composable
private fun WorkWallThemeGlyph(
    theme: AnnualWorkWallEngine.WallTheme,
    primaryColor: Color,
    mutedColor: Color,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val base = mutedColor.copy(alpha = 0.25f)
        val accent = primaryColor.copy(alpha = 0.78f)
        when (theme) {
            AnnualWorkWallEngine.WallTheme.ARCHIVE -> {
                val gap = 4.dp.toPx()
                val cw = (w - gap * 2) / 3f
                val ch = (h - gap) / 2f
                for (r in 0..1) {
                    for (c in 0..2) {
                        drawRoundRect(
                            color = if (r == 0 && c == 0) accent else base,
                            topLeft = Offset(c * (cw + gap), r * (ch + gap)),
                            size = Size(cw, ch),
                            cornerRadius = CornerRadius(4f, 4f),
                        )
                    }
                }
            }
            AnnualWorkWallEngine.WallTheme.COLLAGE -> {
                val gap = 4.dp.toPx()
                val leftW = w * 0.46f
                drawRoundRect(
                    color = accent,
                    topLeft = Offset.Zero,
                    size = Size(leftW, h),
                    cornerRadius = CornerRadius(6f, 6f),
                )
                val rightL = leftW + gap
                val rightW = (w - rightL - gap) / 2f
                val rh = (h - gap) / 2f
                for (r in 0..1) {
                    for (c in 0..1) {
                        drawRoundRect(
                            color = base,
                            topLeft = Offset(rightL + c * (rightW + gap), r * (rh + gap)),
                            size = Size(rightW, rh),
                            cornerRadius = CornerRadius(4f, 4f),
                        )
                    }
                }
            }
            AnnualWorkWallEngine.WallTheme.VINYL -> {
                val sleeve = h * 0.86f
                val startX = (w - sleeve * 1.28f) / 2f
                val topY = (h - sleeve) / 2f
                val discR = sleeve * 0.44f
                drawCircle(
                    color = Color(0xFF1F242D),
                    radius = discR,
                    center = Offset(startX + sleeve * 0.92f, h / 2f),
                )
                drawCircle(
                    color = accent,
                    radius = discR * 0.34f,
                    center = Offset(startX + sleeve * 0.92f, h / 2f),
                )
                drawRoundRect(
                    color = accent.copy(alpha = 0.88f),
                    topLeft = Offset(startX, topY),
                    size = Size(sleeve, sleeve),
                    cornerRadius = CornerRadius(6f, 6f),
                )
            }
        }
    }
}

@Composable
internal fun StudioSmallActionPill(
    label: String,
    highlighted: Boolean,
    primaryColor: Color,
    onBackground: Color,
    borderColor: Color,
    isDark: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val view = LocalView.current
    val shape = RoundedCornerShape(999.dp)
    Box(
        modifier = modifier
            .background(
                color = if (highlighted) primaryColor.copy(alpha = if (isDark) 0.24f else 0.14f) else Color.Transparent,
                shape = shape,
            )
            .border(
                width = 1.dp,
                color = if (highlighted) primaryColor.copy(alpha = 0.65f) else borderColor,
                shape = shape,
            )
            .clip(shape)
            .clickable {
                HapticsManager.tap(view)
                onClick()
            }
            .padding(horizontal = 12.dp, vertical = 6.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            color = if (highlighted) primaryColor else onBackground,
            fontSize = 12.sp,
            fontWeight = if (highlighted) FontWeight.SemiBold else FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

private fun describeShareBlock(
    block: AnnualShareBlockId,
    snapshot: AnnualReportSnapshot,
    options: AnnualShareOptions,
): Pair<String, String> = when (block) {
    AnnualShareBlockId.HERO_SUMMARY ->
        "年度总共建量、活跃天数与最长连续记录" to "共 ${snapshot.totalContributions} 条 · ${snapshot.activeDaysCount} 天活跃"
    AnnualShareBlockId.MONTHLY_WAVEFORM ->
        "12 个月贡献波动与高峰月份曲线" to "峰值 ${snapshot.peakMonth} 月（${snapshot.peakMonthCount} 条）"
    AnnualShareBlockId.HEATMAP_365 ->
        "全年每日共建轨迹与高产日标点" to "最高单日 ${snapshot.peakDayCount} 条"
    AnnualShareBlockId.FOUR_SEASONS ->
        "春夏秋冬四季贡献节奏对比" to "覆盖 ${snapshot.seasons.count { it.totalCount > 0 }} 个季节"
    AnnualShareBlockId.DOMAIN_VINYL ->
        "按贡献类型拆分的曲库贡献领域" to "涵盖 ${snapshot.typeDistribution.size} 类贡献"
    AnnualShareBlockId.FEATURED_WORKS ->
        "高频修缮的代表专辑、歌曲与艺人" to "代表作品 ${snapshot.works.topWorks.size} 件"
    AnnualShareBlockId.WORK_WALL -> {
        val visible = snapshot.works.worksWall.count { it.key !in options.workWallConfig.excludedKeys }
        "真实封面陈列墙，支持三套视觉风格" to "已选 $visible / ${snapshot.works.worksWall.size} 件作品"
    }
    AnnualShareBlockId.AUDIT_SUMMARY -> {
        val rate = AnnualReportAggregator.formatRatePercent(snapshot.audit.effectiveApprovalRate)
        "贡献流审核结果与综合采纳率" to "已出结果 ${snapshot.audit.auditedCount} 条 · 采纳率 $rate"
    }
    AnnualShareBlockId.ANNUAL_REJECTION_INSIGHTS -> {
        val ins = options.rejectionInsights
        val summary = if (ins != null) {
            "本机 ${ins.archivedNoticeCount} 条样本（明确原因 ${ins.explicitCount} 条）"
        } else {
            "暂无本机归档通知样本"
        }
        "本机通知样本 · 按收到时间统计（非全年完整）" to summary
    }
    AnnualShareBlockId.MILESTONES ->
        "年度首笔足迹与关键成长节点" to "收录 ${snapshot.milestones.size} 个里程碑"
    AnnualShareBlockId.POINTS_JOURNEY ->
        "年度带时间戳积分获得与消耗记录" to "净增 ${if (snapshot.points.netPoints >= 0) "+" else ""}${snapshot.points.netPoints} 积分"
}
