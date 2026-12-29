package com.auramusic.wiki.classic

import kotlin.math.abs
import kotlin.math.hypot

/**
 * Round 4 Stage 1：分享工坊双层编辑状态、不可变操作历史栈（撤销/重做/恢复默认）
 * 与纯 Kotlin 手势命中 / 拖动手柄 / 目标插入线几何仲裁。
 *
 * 全文件零 Android / Compose 依赖，支持 JVM 单元测试 100% 确定性验证。
 */
enum class ShareStudioEditMode(val wireId: String, val label: String) {
    /** 普通编辑模式（默认）：无需拖拽即可通过清晰按钮完成选块、跨度、前移/后移、撤销与重置。 */
    BASIC("basic", "普通编辑"),

    /** 高级布局编辑模式：显式拖动手柄、占位符、目标插入线、相邻让位与松手平滑落位。 */
    ADVANCED("advanced", "自由拖拽"),
}

/**
 * 不可变分享工坊排版配置快照。
 * 严禁共享可变集合：构造与变更全部输出全新不可变快照，确保撤销/重做与多卡分页 100% 同步。
 */
data class ShareStudioConfigSnapshot(
    val selectedBlocks: Set<AnnualShareBlockId>,
    val blockOrder: List<AnnualShareBlockId>,
    val blockSpanOverrides: Map<AnnualShareBlockId, AnnualShareCardLayoutEngine.BlockSpan>,
    val layoutPreset: AnnualShareCardLayoutEngine.LayoutPreset,
    val workWallConfig: AnnualWorkWallEngine.WallConfig,
    val layoutProportions: AnnualShareCardLayoutEngine.LayoutProportions = AnnualShareCardLayoutEngine.LayoutProportions(),
) {
    fun normalized(): ShareStudioConfigSnapshot = ShareStudioConfigSnapshot(
        selectedBlocks = selectedBlocks.toSet(),
        blockOrder = blockOrder.distinct(),
        blockSpanOverrides = blockSpanOverrides
            .filterValues { it != AnnualShareCardLayoutEngine.BlockSpan.AUTO }
            .toMap(),
        layoutPreset = layoutPreset,
        workWallConfig = workWallConfig.copy(excludedKeys = workWallConfig.excludedKeys.toSet()),
        layoutProportions = layoutProportions.normalized(),
    )

    val hasCustomOrderOrSpan: Boolean
        get() = blockOrder.isNotEmpty() || blockSpanOverrides.isNotEmpty() || !layoutProportions.isEmpty
}

/**
 * 有界不可变撤销 / 重做历史栈。
 */
data class ShareStudioHistoryStack(
    val current: ShareStudioConfigSnapshot,
    val undoStack: List<ShareStudioConfigSnapshot> = emptyList(),
    val redoStack: List<ShareStudioConfigSnapshot> = emptyList(),
    val maxDepth: Int = DEFAULT_MAX_DEPTH,
) {
    val canUndo: Boolean get() = undoStack.isNotEmpty()
    val canRedo: Boolean get() = redoStack.isNotEmpty()
    val undoCount: Int get() = undoStack.size
    val redoCount: Int get() = redoStack.size

    /** 提交一次新的不可变状态；若与当前状态完全一致则忽略，避免产生无效历史节点。 */
    fun commit(next: ShareStudioConfigSnapshot): ShareStudioHistoryStack {
        val cleanNext = next.normalized()
        val cleanCur = current.normalized()
        if (cleanNext == cleanCur) return this
        val appended = undoStack + cleanCur
        val trimmed = if (appended.size > maxDepth) {
            appended.subList(appended.size - maxDepth, appended.size)
        } else {
            appended
        }
        return copy(
            current = cleanNext,
            undoStack = trimmed,
            redoStack = emptyList(),
        )
    }

    /** 撤销上一步排版操作。 */
    fun undo(): ShareStudioHistoryStack {
        if (undoStack.isEmpty()) return this
        val previous = undoStack.last()
        val nextUndo = undoStack.dropLast(1)
        val nextRedo = (redoStack + current).let { list ->
            if (list.size > maxDepth) list.subList(list.size - maxDepth, list.size) else list
        }
        return copy(
            current = previous,
            undoStack = nextUndo,
            redoStack = nextRedo,
        )
    }

    /** 重做已撤销的操作。 */
    fun redo(): ShareStudioHistoryStack {
        if (redoStack.isEmpty()) return this
        val next = redoStack.last()
        val nextRedo = redoStack.dropLast(1)
        val nextUndo = (undoStack + current).let { list ->
            if (list.size > maxDepth) list.subList(list.size - maxDepth, list.size) else list
        }
        return copy(
            current = next,
            undoStack = nextUndo,
            redoStack = nextRedo,
        )
    }

    /** 恢复默认排版（同样记入历史栈，误点恢复默认也可一键撤销）。 */
    fun resetToDefault(defaultSnapshot: ShareStudioConfigSnapshot): ShareStudioHistoryStack =
        commit(defaultSnapshot)

    /** 切换画幅或账号/年份基线时重置历史栈起点。 */
    fun rebaseline(newBaseline: ShareStudioConfigSnapshot): ShareStudioHistoryStack =
        ShareStudioHistoryStack(
            current = newBaseline.normalized(),
            undoStack = emptyList(),
            redoStack = emptyList(),
            maxDepth = maxDepth,
        )

    companion object {
        const val DEFAULT_MAX_DEPTH = 40
    }
}

/**
 * 分享工坊排版纯函数变换器：确保普通编辑与高级拖拽输出一致的不可变配置。
 */
object AnnualShareStudioReducer {

    /**
     * Round 5.1：返回指定模块所有真正支持且立即生效的明确宽度档位：
     * 窄幅 (1/3)、半幅 (1/2)、宽幅 (2/3)、通栏 (100%)。
     * 不再暴露「自动 / 大卡」等模糊名称，也不再因为邻块状态隐藏有效宽度。
     */
    fun availableSpanChoices(
        blockId: AnnualShareBlockId,
        format: AnnualShareCardFormat,
        activeBlocks: List<AnnualShareBlockId>,
        hasExplicitOverride: Boolean,
    ): List<AnnualShareCardLayoutEngine.BlockSpan> {
        return AnnualShareCardLayoutEngine.interactiveSpansFor(blockId)
    }

    /**
     * 应用模块明确宽度档位：
     * - 锁定当前行拓扑（避免缩放非通栏宽度时在独行与合并行间跳变）；
     * - 若在多列行中切为「通栏」，干净拆分该模块为独立通栏行，其余同排模块保留自身宽度留在原位；
     * - 100% 即刻生效并可撤销/重做。
     */
    fun applyBlockSpan(
        snapshot: ShareStudioConfigSnapshot,
        blockId: AnnualShareBlockId,
        span: AnnualShareCardLayoutEngine.BlockSpan,
        currentRows: List<List<AnnualShareBlockId>> = emptyList(),
        currentWidths: Map<AnnualShareBlockId, Float> = emptyMap(),
    ): ShareStudioConfigSnapshot {
        val nextOverrides = snapshot.blockSpanOverrides.toMutableMap()
        val nextWidths = snapshot.layoutProportions.moduleWidthFractions.toMutableMap()
        val nextStarts = snapshot.layoutProportions.moduleStartFractions.toMutableMap()
        val cleanedCols = snapshot.layoutProportions.colSplitRatios.filterKeys { key ->
            !key.contains(blockId.wireId)
        }
        var nextRows = if (snapshot.layoutProportions.explicitRows.isNotEmpty()) {
            snapshot.layoutProportions.explicitRows.map { it.toMutableList() }.toMutableList()
        } else if (currentRows.isNotEmpty()) {
            currentRows.map { it.toMutableList() }.toMutableList()
        } else {
            mutableListOf()
        }

        if (span == AnnualShareCardLayoutEngine.BlockSpan.AUTO) {
            nextOverrides.remove(blockId)
            nextWidths.remove(blockId)
            nextStarts.remove(blockId)
        } else {
            val allowed = AnnualShareCardLayoutEngine.interactiveSpansFor(blockId)
            if (span != AnnualShareCardLayoutEngine.BlockSpan.HERO && span !in allowed) return snapshot
            val targetFrac = span.fraction.coerceIn(AnnualShareCardLayoutEngine.minWidthFractionFor(blockId), 1.0f)
            val resolvedSpan = if (span == AnnualShareCardLayoutEngine.BlockSpan.HERO) {
                AnnualShareCardLayoutEngine.BlockSpan.FULL
            } else {
                span
            }
            nextOverrides[blockId] = resolvedSpan
            nextWidths[blockId] = targetFrac
            val curStart = nextStarts[blockId] ?: 0f
            if (curStart + targetFrac > 1.0f) {
                nextStarts.remove(blockId)
            }

            // 保护当前行拓扑，避免比例变化触发行合并/拆行跳变
            val rowIdx = nextRows.indexOfFirst { blockId in it }
            if (rowIdx >= 0) {
                val row = nextRows[rowIdx]
                for (peerId in row) {
                    if (peerId != blockId && peerId !in nextWidths) {
                        currentWidths[peerId]?.let { nextWidths[peerId] = it }
                    }
                }
                if (row.size >= 2) {
                    if (targetFrac >= 0.96f) {
                        // 多列行中的模块设为通栏：拆分为独立通栏行，其余同排模块原地保持独立宽度
                        row.remove(blockId)
                        nextRows.add(rowIdx, mutableListOf(blockId))
                    } else {
                        // 检查同排其余模块最小宽之和是否仍容得下目标宽度
                        val peersMinSum = row.filter { it != blockId }
                            .sumOf { AnnualShareCardLayoutEngine.minWidthFractionFor(it).toDouble() }.toFloat()
                        if (targetFrac + peersMinSum > 1.01f) {
                            row.remove(blockId)
                            nextRows.add(rowIdx, mutableListOf(blockId))
                        } else {
                            // 若当前总宽超过 1.0，温和收敛同排其他列宽度（不低于各自最小宽）
                            val peersTotal = row.filter { it != blockId }
                                .sumOf { (nextWidths[it] ?: currentWidths[it] ?: 0.5f).toDouble() }.toFloat()
                            val availForPeers = (1.0f - targetFrac).coerceAtLeast(peersMinSum)
                            if (peersTotal > availForPeers && peersTotal > 0.01f) {
                                for (peerId in row) {
                                    if (peerId == blockId) continue
                                    val pw = nextWidths[peerId] ?: currentWidths[peerId] ?: 0.5f
                                    val minP = AnnualShareCardLayoutEngine.minWidthFractionFor(peerId)
                                    nextWidths[peerId] = (pw * (availForPeers / peersTotal)).coerceAtLeast(minP)
                                }
                            }
                        }
                    }
                }
            }
        }
        val finalRows = nextRows.filter { it.isNotEmpty() }.map { it.toList() }
        val nextOrder = if (finalRows.isNotEmpty()) finalRows.flatten() else snapshot.blockOrder
        val cleanedRowSplits = pruneRowSplitRatios(snapshot.layoutProportions.rowSplitRatios, finalRows)
        val cleanedRowHeights = pruneRowHeightFractions(snapshot.layoutProportions.rowHeightFractions, finalRows)
        return snapshot.copy(
            blockOrder = nextOrder,
            blockSpanOverrides = nextOverrides.toMap(),
            layoutProportions = snapshot.layoutProportions.copy(
                colSplitRatios = cleanedCols,
                rowSplitRatios = cleanedRowSplits,
                rowHeightFractions = cleanedRowHeights,
                moduleWidthFractions = nextWidths.toMap(),
                moduleStartFractions = nextStarts.toMap(),
                explicitRows = finalRows,
            ),
        ).normalized()
    }

    /** 直接调整单个模块的连续宽度比例（支持独行左/右边缘与多列行尾右边缘，严格锁行零跳变）。 */
    fun applyModuleWidthFraction(
        snapshot: ShareStudioConfigSnapshot,
        blockId: AnnualShareBlockId,
        fraction: Float,
        startFraction: Float? = null,
        currentRows: List<List<AnnualShareBlockId>> = emptyList(),
        currentWidths: Map<AnnualShareBlockId, Float> = emptyMap(),
    ): ShareStudioConfigSnapshot {
        val minF = AnnualShareCardLayoutEngine.minWidthFractionFor(blockId)
        val clamped = fraction.coerceIn(minF, 1.0f)
        val matched = AnnualShareCardLayoutEngine.matchStandardSpan(clamped)
        val nextOverrides = snapshot.blockSpanOverrides.toMutableMap()
        if (matched != null) {
            nextOverrides[blockId] = matched
        } else {
            nextOverrides.remove(blockId)
        }
        val cleanedCols = snapshot.layoutProportions.colSplitRatios.filterKeys { key ->
            !key.contains(blockId.wireId)
        }
        val nextRows = if (snapshot.layoutProportions.explicitRows.isNotEmpty()) {
            snapshot.layoutProportions.explicitRows
        } else {
            currentRows
        }
        val nextWidths = snapshot.layoutProportions.moduleWidthFractions.toMutableMap()
        if (nextRows.isNotEmpty()) {
            val row = nextRows.firstOrNull { blockId in it }
            if (row != null) {
                for (peerId in row) {
                    if (peerId != blockId && peerId !in nextWidths) {
                        currentWidths[peerId]?.let { nextWidths[peerId] = it }
                    }
                }
            }
        }
        nextWidths[blockId] = clamped
        val nextStarts = snapshot.layoutProportions.moduleStartFractions.toMutableMap()
        if (startFraction != null) {
            val safeStart = startFraction.coerceIn(0f, (1.0f - clamped).coerceAtLeast(0f))
            if (safeStart <= 0.004f) nextStarts.remove(blockId) else nextStarts[blockId] = safeStart
        } else {
            val curStart = nextStarts[blockId] ?: 0f
            if (curStart + clamped > 1.0f) {
                nextStarts.remove(blockId)
            }
        }
        return snapshot.copy(
            blockSpanOverrides = nextOverrides.toMap(),
            layoutProportions = snapshot.layoutProportions.copy(
                colSplitRatios = cleanedCols,
                moduleWidthFractions = nextWidths.toMap(),
                moduleStartFractions = nextStarts.toMap(),
                explicitRows = nextRows,
            ),
        ).normalized()
    }

    /** 按步长（-1 前移 / +1 后移）独立调整单个模块顺序：同行内立即逐格交换，跨行时按视觉槽位顺滑交换，绝不空点无反应。 */
    fun moveBlock(
        snapshot: ShareStudioConfigSnapshot,
        resolvedOrder: List<AnnualShareBlockId>,
        targetId: AnnualShareBlockId,
        delta: Int,
        currentRows: List<List<AnnualShareBlockId>> = emptyList(),
        currentWidths: Map<AnnualShareBlockId, Float> = emptyMap(),
    ): ShareStudioConfigSnapshot {
        if (delta == 0) return snapshot
        val baseRows = if (currentRows.isNotEmpty()) {
            currentRows
        } else {
            snapshot.layoutProportions.explicitRows
        }
        val visualOrder = if (baseRows.isNotEmpty()) {
            baseRows.flatten().distinct()
        } else {
            resolvedOrder
        }
        if (visualOrder.size < 2) return snapshot
        val idx = visualOrder.indexOf(targetId)
        val nextIdx = idx + delta
        if (idx < 0 || nextIdx !in visualOrder.indices) return snapshot
        val neighborId = visualOrder[nextIdx]

        if (baseRows.isNotEmpty()) {
            val mutableRows = baseRows.map { it.toMutableList() }.toMutableList()
            var rA = -1
            var cA = -1
            var rB = -1
            var cB = -1
            mutableRows.forEachIndexed { r, row ->
                val ca = row.indexOf(targetId)
                if (ca >= 0) {
                    rA = r
                    cA = ca
                }
                val cb = row.indexOf(neighborId)
                if (cb >= 0) {
                    rB = r
                    cB = cb
                }
            }
            if (rA >= 0 && rB >= 0) {
                // 同行直接左右换位，跨行直接槽位对调：每次点击必定立即产生可感知的 1 步位移，且不破坏行结构
                mutableRows[rA][cA] = neighborId
                mutableRows[rB][cB] = targetId
                val updatedRows = mutableRows.map { it.toList() }
                val nextOrder = updatedRows.flatten().distinct()
                val cleanedCols = snapshot.layoutProportions.colSplitRatios.filterKeys { key ->
                    !key.contains(targetId.wireId) && !key.contains(neighborId.wireId)
                }
                val nextWidths = snapshot.layoutProportions.moduleWidthFractions.toMutableMap()
                for ((peerId, wFrac) in currentWidths) {
                    if (peerId !in nextWidths) {
                        nextWidths[peerId] = wFrac
                    }
                }
                if (rA != rB) {
                    val slotA = currentWidths[targetId] ?: nextWidths[targetId]
                    val slotB = currentWidths[neighborId] ?: nextWidths[neighborId]
                    if (slotB != null) {
                        nextWidths[targetId] = slotB.coerceIn(AnnualShareCardLayoutEngine.minWidthFractionFor(targetId), 1.0f)
                    }
                    if (slotA != null) {
                        nextWidths[neighborId] = slotA.coerceIn(AnnualShareCardLayoutEngine.minWidthFractionFor(neighborId), 1.0f)
                    }
                }
                val nextStarts = snapshot.layoutProportions.moduleStartFractions - targetId - neighborId
                val cleanedRowSplits = pruneRowSplitRatios(snapshot.layoutProportions.rowSplitRatios, updatedRows)
                val cleanedRowHeights = pruneRowHeightFractions(snapshot.layoutProportions.rowHeightFractions, updatedRows)
                return snapshot.copy(
                    blockOrder = nextOrder,
                    layoutProportions = snapshot.layoutProportions.copy(
                        colSplitRatios = cleanedCols,
                        rowSplitRatios = cleanedRowSplits,
                        rowHeightFractions = cleanedRowHeights,
                        moduleWidthFractions = nextWidths.toMap(),
                        moduleStartFractions = nextStarts,
                        explicitRows = updatedRows,
                    ),
                ).normalized()
            }
        }
        return reorderBlockToIndex(
            snapshot = snapshot,
            resolvedOrder = visualOrder,
            draggedId = targetId,
            targetIndex = nextIdx,
            preservePeerWidths = currentWidths,
            currentRows = currentRows,
        )
    }

    /** 将单个拖拽模块精准插入到目标全局索引位置；仅移动该 moduleId，绝不带动同排其他模块。 */
    fun reorderBlockToIndex(
        snapshot: ShareStudioConfigSnapshot,
        resolvedOrder: List<AnnualShareBlockId>,
        draggedId: AnnualShareBlockId,
        targetIndex: Int,
        preservePeerWidths: Map<AnnualShareBlockId, Float> = emptyMap(),
        currentRows: List<List<AnnualShareBlockId>> = emptyList(),
    ): ShareStudioConfigSnapshot {
        if (resolvedOrder.size < 2) return snapshot
        val fromIdx = resolvedOrder.indexOf(draggedId)
        if (fromIdx < 0) return snapshot
        val clampedTarget = targetIndex.coerceIn(0, resolvedOrder.lastIndex)
        if (clampedTarget == fromIdx) return snapshot
        val nextOrder = resolvedOrder.toMutableList()
        nextOrder.removeAt(fromIdx)
        nextOrder.add(clampedTarget, draggedId)
        val cleanedCols = snapshot.layoutProportions.colSplitRatios.filterKeys { key ->
            !key.contains(draggedId.wireId)
        }
        val nextWidths = snapshot.layoutProportions.moduleWidthFractions.toMutableMap()
        for ((peerId, wFrac) in preservePeerWidths) {
            if (peerId !in nextWidths) {
                nextWidths[peerId] = wFrac
            }
        }
        val nextStarts = snapshot.layoutProportions.moduleStartFractions - draggedId
        // 若已有显式行拓扑，则同步更新显式行顺序（仅移动 draggedId，绝不拉扯原同行伙伴）
        val baseRows = if (snapshot.layoutProportions.explicitRows.isNotEmpty()) {
            snapshot.layoutProportions.explicitRows
        } else {
            emptyList()
        }
        val updatedRows = if (baseRows.isNotEmpty()) {
            val anchorId = if (clampedTarget < nextOrder.size - 1) nextOrder[clampedTarget + 1] else nextOrder[clampedTarget - 1]
            val insertBeforeAnchor = clampedTarget < nextOrder.size - 1
            val stripped = baseRows.map { r -> r.filter { it != draggedId } }.filter { it.isNotEmpty() }.toMutableList()
            val anchorRowIdx = stripped.indexOfFirst { anchorId in it }
            if (anchorRowIdx >= 0) {
                val insertRowIdx = if (insertBeforeAnchor) anchorRowIdx else anchorRowIdx + 1
                stripped.add(insertRowIdx.coerceIn(0, stripped.size), listOf(draggedId))
            } else {
                stripped.add(listOf(draggedId))
            }
            stripped.toList()
        } else {
            emptyList()
        }
        val cleanedRowSplits = pruneRowSplitRatios(snapshot.layoutProportions.rowSplitRatios, updatedRows)
        val cleanedRowHeights = pruneRowHeightFractions(snapshot.layoutProportions.rowHeightFractions, updatedRows)
        return snapshot.copy(
            blockOrder = nextOrder.toList(),
            layoutProportions = snapshot.layoutProportions.copy(
                colSplitRatios = cleanedCols,
                rowSplitRatios = cleanedRowSplits,
                rowHeightFractions = cleanedRowHeights,
                moduleWidthFractions = nextWidths.toMap(),
                moduleStartFractions = nextStarts,
                explicitRows = updatedRows,
            ),
        ).normalized()
    }

    /**
     * Round 5.2 二维拖拽落位纯函数（实时模拟与松手提交 100% 同源）：
     * - 明确执行「并排吸附至左侧/右侧」或「另起一行插入上方/下方」；
     * - 支持跨页拖拽移动；
     * - 完整保留源行其余模块与被拖模块的独立宽度，杜绝非预期跳行或暴涨宽度。
     */
    fun applyDropTarget(
        snapshot: ShareStudioConfigSnapshot,
        target: StudioDragInsertionTarget,
        currentRows: List<List<AnnualShareBlockId>>,
        currentWidths: Map<AnnualShareBlockId, Float>,
    ): ShareStudioConfigSnapshot {
        if (!target.isValid || target.placementKind == DropPlacementKind.INVALID) return snapshot
        val draggedId = target.draggedBlockId
        val anchorId = target.targetAnchorBlockId ?: return snapshot

        val baseRows = if (currentRows.isNotEmpty()) {
            currentRows
        } else if (snapshot.layoutProportions.explicitRows.isNotEmpty()) {
            snapshot.layoutProportions.explicitRows
        } else {
            return snapshot
        }

        val nextWidths = snapshot.layoutProportions.moduleWidthFractions.toMutableMap()
        // 锁定当前所有受影响模块的独立宽度，确保拖拽离开或新增行后宽度稳定不突变
        for ((id, wf) in currentWidths) {
            if (id !in nextWidths) {
                nextWidths[id] = wf
            }
        }
        val draggedWidth = (nextWidths[draggedId] ?: currentWidths[draggedId] ?: 0.5f)
            .coerceIn(AnnualShareCardLayoutEngine.minWidthFractionFor(draggedId), 1.0f)
        nextWidths[draggedId] = draggedWidth

        val nextStarts = snapshot.layoutProportions.moduleStartFractions.toMutableMap()
        nextStarts.remove(draggedId)

        // 1. 从原行移除被拖动模块（原行其余伙伴原地保留各自独立宽度）
        val strippedRows = baseRows
            .map { row -> row.filter { it != draggedId }.toMutableList() }
            .filter { it.isNotEmpty() }
            .toMutableList()

        val anchorRowIdx = strippedRows.indexOfFirst { anchorId in it }
        if (anchorRowIdx < 0) return snapshot

        // 2. 按明确落位语义插入（全局行拆分并排同列 vs 另起一行）
        when (target.placementKind) {
            DropPlacementKind.DOCK_LEFT,
            DropPlacementKind.DOCK_RIGHT -> {
                val targetRow = strippedRows[anchorRowIdx]
                val anchorCol = targetRow.indexOf(anchorId).coerceAtLeast(0)
                fun effMinW(id: AnnualShareBlockId): Double {
                    val base = AnnualShareCardLayoutEngine.minWidthFractionFor(id).toDouble()
                    return if (target.maxCols >= 4 && id != AnnualShareBlockId.HEATMAP_365) kotlin.math.min(base, 0.25) else base
                }
                val existingMinSum = targetRow.sumOf { effMinW(it) }
                val draggedMin = effMinW(draggedId)
                val needsSplit = targetRow.size >= target.maxCols || (existingMinSum + draggedMin > 1.04)
                if (needsSplit && targetRow.size >= 2) {
                    // Round 6 全局布局求解：当目标行已满但 anchor + dragged 最小宽之和 <= 100% 时，
                    // 自动将同排其他被挤开的兄弟拆至相邻行，让 anchor 与 dragged 干净并排！
                    val displaced = targetRow.filter { it != anchorId }.toMutableList()
                    val newPairRow = if (target.placementKind == DropPlacementKind.DOCK_LEFT) {
                        mutableListOf(draggedId, anchorId)
                    } else {
                        mutableListOf(anchorId, draggedId)
                    }
                    strippedRows[anchorRowIdx] = newPairRow
                    if (displaced.isNotEmpty()) {
                        val insertDisplacedIdx = if (target.placementKind == DropPlacementKind.DOCK_LEFT) anchorRowIdx else anchorRowIdx + 1
                        strippedRows.add(insertDisplacedIdx.coerceIn(0, strippedRows.size), displaced)
                    }
                    for (id in newPairRow) nextStarts.remove(id)
                    val anchorW = nextWidths[anchorId] ?: currentWidths[anchorId] ?: 0.5f
                    val anchorMin = AnnualShareCardLayoutEngine.minWidthFractionFor(anchorId)
                    val dMinF = draggedMin.toFloat()
                    if (anchorW + draggedWidth > 1.005f) {
                        val remain = 1.0f - anchorW
                        if (remain >= dMinF) {
                            nextWidths[draggedId] = remain.coerceIn(dMinF, 1.0f)
                        } else {
                            val totalMin = (anchorMin + dMinF).coerceAtLeast(0.01f)
                            val spare = (1.0f - totalMin).coerceAtLeast(0f)
                            nextWidths[anchorId] = (anchorMin + spare * 0.5f).coerceIn(anchorMin, 1.0f)
                            nextWidths[draggedId] = (1.0f - nextWidths[anchorId]!!).coerceIn(dMinF, 1.0f)
                        }
                    }
                } else {
                    val insertCol = if (target.placementKind == DropPlacementKind.DOCK_LEFT) anchorCol else anchorCol + 1
                    targetRow.add(insertCol.coerceIn(0, targetRow.size), draggedId)
                    for (id in targetRow) nextStarts.remove(id)
                    val peerSum = targetRow.filter { it != draggedId }
                        .sumOf { (nextWidths[it] ?: currentWidths[it] ?: 0.5f).toDouble() }.toFloat()
                    val dMinF = draggedMin.toFloat()
                    if (peerSum + draggedWidth > 1.005f) {
                        val remaining = 1.0f - peerSum
                        if (remaining >= dMinF) {
                            nextWidths[draggedId] = remaining.coerceIn(dMinF, 1.0f)
                        } else {
                            val rawTotal = peerSum + draggedWidth
                            for (id in targetRow) {
                                val w = nextWidths[id] ?: currentWidths[id] ?: 0.5f
                                val minW = effMinW(id).toFloat()
                                nextWidths[id] = (w / rawTotal).coerceAtLeast(minW)
                            }
                        }
                    }
                }
            }
            DropPlacementKind.NEW_ROW_ABOVE -> {
                strippedRows.add(anchorRowIdx, mutableListOf(draggedId))
            }
            DropPlacementKind.NEW_ROW_BELOW -> {
                strippedRows.add(anchorRowIdx + 1, mutableListOf(draggedId))
            }
            DropPlacementKind.INVALID -> return snapshot
        }

        val finalRows = strippedRows.map { it.toList() }
        val finalOrder = finalRows.flatten()
        val cleanedCols = snapshot.layoutProportions.colSplitRatios.filterKeys { key ->
            !key.contains(draggedId.wireId)
        }
        val nextOverrides = snapshot.blockSpanOverrides.toMutableMap()
        val matched = AnnualShareCardLayoutEngine.matchStandardSpan(nextWidths[draggedId] ?: draggedWidth)
        if (matched != null) nextOverrides[draggedId] = matched else nextOverrides.remove(draggedId)
        val cleanedRowSplits = pruneRowSplitRatios(snapshot.layoutProportions.rowSplitRatios, finalRows)
        val cleanedRowHeights = pruneRowHeightFractions(snapshot.layoutProportions.rowHeightFractions, finalRows)

        return snapshot.copy(
            blockOrder = finalOrder,
            blockSpanOverrides = nextOverrides.toMap(),
            layoutProportions = snapshot.layoutProportions.copy(
                colSplitRatios = cleanedCols,
                rowSplitRatios = cleanedRowSplits,
                rowHeightFractions = cleanedRowHeights,
                moduleWidthFractions = nextWidths.toMap(),
                moduleStartFractions = nextStarts.toMap(),
                explicitRows = finalRows,
            ),
        ).normalized()
    }

    /** 切换模块显示/隐藏（至少保留 1 个有效模块，避免空白卡片）。 */
    fun toggleBlockVisibility(
        snapshot: ShareStudioConfigSnapshot,
        resolvedActiveBlocks: List<AnnualShareBlockId>,
        blockId: AnnualShareBlockId,
    ): ShareStudioConfigSnapshot {
        val nextSet = resolvedActiveBlocks.toMutableSet()
        if (blockId in nextSet) {
            if (nextSet.size <= 1) return snapshot
            nextSet.remove(blockId)
        } else {
            nextSet.add(blockId)
        }
        val nextOverrides = if (blockId !in nextSet) {
            snapshot.blockSpanOverrides - blockId
        } else {
            snapshot.blockSpanOverrides
        }
        val nextProps = if (blockId !in nextSet) {
            val prunedRows = if (snapshot.layoutProportions.explicitRows.isNotEmpty()) {
                snapshot.layoutProportions.explicitRows
                    .map { row -> row.filter { it != blockId } }
                    .filter { it.isNotEmpty() }
            } else {
                emptyList()
            }
            snapshot.layoutProportions.copy(
                colSplitRatios = snapshot.layoutProportions.colSplitRatios.filterKeys { !it.contains(blockId.wireId) },
                rowSplitRatios = pruneRowSplitRatios(snapshot.layoutProportions.rowSplitRatios, prunedRows),
                rowHeightFractions = pruneRowHeightFractions(
                    snapshot.layoutProportions.rowHeightFractions.filterKeys { !it.contains(blockId.wireId) },
                    prunedRows,
                ),
                moduleWidthFractions = snapshot.layoutProportions.moduleWidthFractions - blockId,
                moduleStartFractions = snapshot.layoutProportions.moduleStartFractions - blockId,
                explicitRows = prunedRows,
                pageBreakBeforeBlockIds = snapshot.layoutProportions.pageBreakBeforeBlockIds - blockId,
            )
        } else {
            val appendedRows = if (snapshot.layoutProportions.explicitRows.isNotEmpty() &&
                snapshot.layoutProportions.explicitRows.none { blockId in it }
            ) {
                snapshot.layoutProportions.explicitRows + listOf(listOf(blockId))
            } else {
                snapshot.layoutProportions.explicitRows
            }
            snapshot.layoutProportions.copy(explicitRows = appendedRows)
        }
        return snapshot.copy(
            selectedBlocks = nextSet.toSet(),
            blockSpanOverrides = nextOverrides,
            layoutProportions = nextProps,
        ).normalized()
    }

    /** 更新指定边缘调节手柄的连续比例（锁定行拓扑，区分独行右缘/独行左缘右锚定/多列行尾右缘/同行共享边）。 */
    fun applyDividerRatio(
        snapshot: ShareStudioConfigSnapshot,
        divider: AnnualShareCardLayoutEngine.SharedDividerEdge,
        ratio: Float,
        currentRows: List<List<AnnualShareBlockId>> = emptyList(),
        currentWidths: Map<AnnualShareBlockId, Float> = emptyMap(),
    ): ShareStudioConfigSnapshot {
        val clamped = ratio.coerceIn(divider.minRatio, divider.maxRatio)
        when (divider.role) {
            AnnualShareCardLayoutEngine.EdgeRole.SOLO_RIGHT_EDGE -> {
                val ownerId = divider.ownerBlockId ?: divider.firstBlocks.firstOrNull() ?: return snapshot
                val snappedFlush = if (divider.anchorStartFrac + clamped >= 0.985f) {
                    (1.0f - divider.anchorStartFrac).coerceIn(divider.minRatio, divider.maxRatio)
                } else {
                    clamped
                }
                return applyModuleWidthFraction(
                    snapshot = snapshot,
                    blockId = ownerId,
                    fraction = snappedFlush,
                    startFraction = divider.anchorStartFrac,
                    currentRows = currentRows,
                    currentWidths = currentWidths,
                )
            }
            AnnualShareCardLayoutEngine.EdgeRole.SOLO_LEFT_EDGE -> {
                val ownerId = divider.ownerBlockId ?: divider.firstBlocks.firstOrNull() ?: return snapshot
                val newStart = (divider.anchorRightFrac - clamped).coerceIn(0f, (1.0f - clamped).coerceAtLeast(0f))
                return applyModuleWidthFraction(
                    snapshot = snapshot,
                    blockId = ownerId,
                    fraction = clamped,
                    startFraction = newStart,
                    currentRows = currentRows,
                    currentWidths = currentWidths,
                )
            }
            AnnualShareCardLayoutEngine.EdgeRole.ROW_TAIL_RIGHT_EDGE -> {
                val ownerId = divider.ownerBlockId ?: divider.firstBlocks.firstOrNull() ?: return snapshot
                // 接近满行右缘上限时精确贴边（sumDesired == 1.0f），彻底消除拉到最右仍无法全行对齐
                val snappedTail = if (clamped >= divider.maxRatio - 0.015f) divider.maxRatio else clamped
                return applyModuleWidthFraction(
                    snapshot = snapshot,
                    blockId = ownerId,
                    fraction = snappedTail,
                    startFraction = null,
                    currentRows = currentRows,
                    currentWidths = currentWidths,
                )
            }
            AnnualShareCardLayoutEngine.EdgeRole.LAST_ROW_BOTTOM_EDGE -> {
                val lockedRows = if (snapshot.layoutProportions.explicitRows.isNotEmpty()) {
                    snapshot.layoutProportions.explicitRows
                } else {
                    currentRows
                }
                val nextProps = snapshot.layoutProportions.copy(
                    rowHeightFractions = snapshot.layoutProportions.rowHeightFractions + (divider.pairKey to clamped),
                    explicitRows = lockedRows,
                )
                return snapshot.copy(layoutProportions = nextProps).normalized()
            }
            AnnualShareCardLayoutEngine.EdgeRole.SHARED_BETWEEN_BLOCKS -> {
                val lockedRows = if (snapshot.layoutProportions.explicitRows.isNotEmpty()) {
                    snapshot.layoutProportions.explicitRows
                } else {
                    currentRows
                }
                val nextProps = when (divider.axis) {
                    AnnualShareCardLayoutEngine.DividerAxis.VERTICAL -> {
                        val leftId = divider.firstBlocks.firstOrNull()
                        val rightId = divider.secondBlocks.firstOrNull()
                        val nextWidths = snapshot.layoutProportions.moduleWidthFractions.toMutableMap()
                        if (leftId != null && rightId != null && currentWidths.isNotEmpty()) {
                            val rowOfPair = lockedRows.firstOrNull { leftId in it && rightId in it }
                            val rawPairFrac = (currentWidths[leftId] ?: 0.5f) + (currentWidths[rightId] ?: 0.5f)
                            val rowSum = rowOfPair?.sumOf { (currentWidths[it] ?: 0.5f).toDouble() }?.toFloat() ?: rawPairFrac
                            // 满行（sum >= 0.985）调共享边时严格守恒满行 1.0 总宽，杜绝浮点/colGap 复合缩水
                            val pairFrac = if (rowOfPair != null && rowSum >= 0.985f) {
                                if (rowOfPair.size == 2) {
                                    1.0f
                                } else {
                                    val otherSum = rowOfPair
                                        .filter { it != leftId && it != rightId }
                                        .sumOf { (currentWidths[it] ?: 0.33f).toDouble() }
                                        .toFloat()
                                    (1.0f - otherSum).coerceIn(0.40f, 1.0f)
                                }
                            } else {
                                rawPairFrac.coerceIn(0.40f, 1.0f)
                            }
                            if (rowOfPair != null) {
                                for (peerId in rowOfPair) {
                                    if (peerId != leftId && peerId != rightId && peerId !in nextWidths) {
                                        currentWidths[peerId]?.let { nextWidths[peerId] = it }
                                    }
                                }
                            }
                            nextWidths[leftId] = (pairFrac * clamped).coerceIn(AnnualShareCardLayoutEngine.minWidthFractionFor(leftId), 1.0f)
                            nextWidths[rightId] = (pairFrac * (1f - clamped)).coerceIn(AnnualShareCardLayoutEngine.minWidthFractionFor(rightId), 1.0f)
                        }
                        snapshot.layoutProportions.copy(
                            colSplitRatios = snapshot.layoutProportions.colSplitRatios + (divider.pairKey to clamped),
                            moduleWidthFractions = nextWidths.toMap(),
                            explicitRows = lockedRows,
                        )
                    }
                    AnnualShareCardLayoutEngine.DividerAxis.HORIZONTAL -> snapshot.layoutProportions.copy(
                        rowSplitRatios = snapshot.layoutProportions.rowSplitRatios + (divider.pairKey to clamped),
                        explicitRows = lockedRows,
                    )
                }
                return snapshot.copy(layoutProportions = nextProps).normalized()
            }
        }
    }

    /** 仅保留在当前相邻行对中仍然有效的行高分割比例，防止换序/拆行后残留旧比例扭曲行高与间隙。 */
    private fun pruneRowSplitRatios(
        existing: Map<String, Float>,
        rows: List<List<AnnualShareBlockId>>,
    ): Map<String, Float> {
        if (existing.isEmpty() || rows.size < 2) return emptyMap()
        val validKeys = HashSet<String>(rows.size)
        for (i in 0 until rows.size - 1) {
            validKeys.add(AnnualShareCardLayoutEngine.rowSplitKey(rows[i], rows[i + 1]))
        }
        return existing.filterKeys { it in validKeys }
    }

    /** 仅保留在当前行拓扑中仍然存在的单行高度覆盖，避免拆行/并排后残留失效行高键。 */
    private fun pruneRowHeightFractions(
        existing: Map<String, Float>,
        rows: List<List<AnnualShareBlockId>>,
    ): Map<String, Float> {
        if (existing.isEmpty() || rows.isEmpty()) return emptyMap()
        val validKeys = rows.mapTo(HashSet(rows.size)) { AnnualShareCardLayoutEngine.rowHeightKey(it) }
        return existing.filterKeys { it in validKeys }
    }

    /** 生成当前画幅的默认排版快照（清除自定义顺序、跨度与连续比例，恢复杂志混排预设）。 */
    fun resetLayoutOnly(snapshot: ShareStudioConfigSnapshot): ShareStudioConfigSnapshot =
        snapshot.copy(
            blockOrder = emptyList(),
            blockSpanOverrides = emptyMap(),
            layoutPreset = AnnualShareCardLayoutEngine.LayoutPreset.EDITORIAL,
            layoutProportions = AnnualShareCardLayoutEngine.LayoutProportions(),
        ).normalized()
}

/**
 * Round 5 磁吸锚点滞回与越界阻尼物理引擎（纯 Kotlin 可单测）：
 * - 常用锚点：`1/4, 1/3, 1/2, 2/3, 3/4`（仅在合法 `[minRatio, maxRatio]` 内生效）；
 * - 进/出滞回分离：进入阈值 `3.2%`，退出阈值 `5.2%`，彻底消除临界抖动；
 * - 越界阻尼：借鉴 COUI GridSpringChain 弹性阻力曲线，真实比例严格停在合法边界，视觉偏置渐进衰减并在松手时弹簧回位。
 */
object DividerSnapEngine {

    val STANDARD_ANCHORS = listOf(1f / 3f, 0.5f, 2f / 3f, 1.0f)
    const val ENTER_THRESHOLD = 0.032f
    const val EXIT_THRESHOLD = 0.052f
    const val MAX_OVERSHOOT_VISUAL_PX = 34f

    data class SnapStepResult(
        val effectiveRatio: Float,
        val snappedAnchor: Float?,
        val didCrossIntoAnchor: Boolean,
        val isOvershooting: Boolean,
        val dampedOvershootDesignPx: Float,
    )

    fun anchorLabel(anchor: Float): String = when {
        abs(anchor - 0.25f) < 0.01f -> "1/4"
        abs(anchor - (1f / 3f)) < 0.01f -> "窄幅 1/3"
        abs(anchor - 0.50f) < 0.01f -> "半幅 1/2"
        abs(anchor - (2f / 3f)) < 0.01f -> "宽幅 2/3"
        abs(anchor - 0.75f) < 0.01f -> "3/4"
        abs(anchor - 1.0f) < 0.01f -> "通栏 100%"
        else -> "${(anchor * 100).toInt()}%"
    }

    /**
     * 计算单次拖动帧的有效比例、磁吸锚点与越界阻尼视觉偏移。
     */
    fun evaluate(
        rawRatio: Float,
        minRatio: Float,
        maxRatio: Float,
        previousSnappedAnchor: Float?,
        axisSpanDesignPx: Float,
    ): SnapStepResult {
        val safeMin = minRatio.coerceIn(0.15f, 0.95f)
        val safeMax = maxRatio.coerceIn(safeMin, 1.0f)

        // 1. 越界判定与双曲阻尼（合法比例绝不越界，视觉偏移非线性渐进衰减）
        if (rawRatio < safeMin || rawRatio > safeMax) {
            val overshootRatio = if (rawRatio < safeMin) rawRatio - safeMin else rawRatio - safeMax
            val overshootPx = overshootRatio * axisSpanDesignPx.coerceAtLeast(100f)
            val sign = if (overshootPx >= 0f) 1f else -1f
            val mag = abs(overshootPx)
            val damped = sign * MAX_OVERSHOOT_VISUAL_PX * (1f - 1f / (1f + mag / 90f))
            return SnapStepResult(
                effectiveRatio = rawRatio.coerceIn(safeMin, safeMax),
                snappedAnchor = null,
                didCrossIntoAnchor = false,
                isOvershooting = true,
                dampedOvershootDesignPx = damped,
            )
        }

        val validAnchors = buildList {
            for (a in STANDARD_ANCHORS) {
                if (a in safeMin..safeMax) add(a)
            }
            // 多列行尾右边缘（safeMax < 1.0）也纳入右缘贴齐磁吸锚点，拉到头自然吸附对齐整行右侧
            if (safeMax < 0.995f && none { abs(it - safeMax) < 0.015f }) {
                add(safeMax)
            }
        }

        // 2. 已处于某锚点吸附态：采用更宽的退出阈值（5.2%）防止边界抖动
        if (previousSnappedAnchor != null && previousSnappedAnchor in safeMin..safeMax) {
            if (abs(rawRatio - previousSnappedAnchor) <= EXIT_THRESHOLD) {
                return SnapStepResult(
                    effectiveRatio = previousSnappedAnchor,
                    snappedAnchor = previousSnappedAnchor,
                    didCrossIntoAnchor = false,
                    isOvershooting = false,
                    dampedOvershootDesignPx = 0f,
                )
            }
        }

        // 3. 未吸附态：检查是否进入任一合法锚点的进入阈值（3.2%）
        val nearest = validAnchors.minByOrNull { abs(rawRatio - it) }
        if (nearest != null && abs(rawRatio - nearest) <= ENTER_THRESHOLD) {
            val crossed = previousSnappedAnchor == null || abs(previousSnappedAnchor - nearest) > 0.005f
            return SnapStepResult(
                effectiveRatio = nearest,
                snappedAnchor = nearest,
                didCrossIntoAnchor = crossed,
                isOvershooting = false,
                dampedOvershootDesignPx = 0f,
            )
        }

        // 4. 远离锚点：完全保留用户自由连续比例
        return SnapStepResult(
            effectiveRatio = rawRatio.coerceIn(safeMin, safeMax),
            snappedAnchor = null,
            didCrossIntoAnchor = false,
            isOvershooting = false,
            dampedOvershootDesignPx = 0f,
        )
    }
}

/** 二维拖拽落位语义：清晰区分另起一行（上/下）与并排吸附（左/右）及不可放置。 */
enum class DropPlacementKind {
    NEW_ROW_ABOVE,
    NEW_ROW_BELOW,
    DOCK_LEFT,
    DOCK_RIGHT,
    INVALID,
}

/**
 * 拖拽移动模式的目标落位语义、指示线、跨页 PageKey、合法性校验与状态文案。
 */
data class StudioDragInsertionTarget(
    val draggedBlockId: AnnualShareBlockId,
    val targetOrderIndex: Int,
    val targetAnchorBlockId: AnnualShareBlockId?,
    val insertBefore: Boolean,
    val indicatorRect: AnnualShareCardLayoutEngine.LayoutRect,
    val isVerticalIndicator: Boolean,
    val isValid: Boolean = true,
    val invalidReason: String? = null,
    val placementKind: DropPlacementKind = if (!isValid) {
        DropPlacementKind.INVALID
    } else if (isVerticalIndicator) {
        if (insertBefore) DropPlacementKind.DOCK_LEFT else DropPlacementKind.DOCK_RIGHT
    } else {
        if (insertBefore) DropPlacementKind.NEW_ROW_ABOVE else DropPlacementKind.NEW_ROW_BELOW
    },
    val targetPageIndex: Int = 0,
    val targetPageKey: String = "",
    val statusLabel: String = "",
    val maxCols: Int = 3,
    val requiresRowSplit: Boolean = false,
)

/** Round 6 拖拽事务状态枚举。 */
enum class DragStatus {
    IDLE,
    DRAGGING,
    VALID_TARGET,
    INVALID_TARGET,
    EDGE_HOVERING,
}

/**
 * Round 6 核心架构：不可变拖拽事务模型（DragTransaction）。
 *
 * 严格隔离已提交布局（Committed Layout）与候选预览（Candidate Layout）：
 * - 拖动全程冻结 `committedSnapshot`、`committedPages` 与 `committedPageCount`，严禁拖动中修改正式分页；
 * - 使用稳定 `sourcePageKey` / `activePreviewPageKey` 管理跨页状态，不以易变数组下标作为页面身份；
 * - 候选预览产出单一权威 `candidatePageLayout`、`candidateBlockRect` 与 `candidateWidthFraction`，
 *   浮动预览与目标占位框 100% 共用同一候选几何，彻底消除尺寸错位与页面数跳动；
 * - 松手合法则一次性提交并生成单次 Undo，非法或取消则无损回滚至 `committedSnapshot`。
 */
data class DragTransaction(
    val transactionId: Long,
    val sourceModuleId: AnnualShareBlockId,
    val sourcePageKey: String,
    val sourcePageIndex: Int,
    val sourceBounds: AnnualShareCardLayoutEngine.LayoutRect,
    val sourceWidthFraction: Float,
    val committedSnapshot: ShareStudioConfigSnapshot,
    val committedPages: List<AnnualShareCardLayoutEngine.CardPageLayout>,
    val committedResolvedOrder: List<AnnualShareBlockId>,
    val committedRows: List<List<AnnualShareBlockId>>,
    val committedWidths: Map<AnnualShareBlockId, Float>,
    val activePreviewPageKey: String,
    val activePreviewPageIndex: Int,
    val candidateTarget: StudioDragInsertionTarget? = null,
    val candidateSnapshot: ShareStudioConfigSnapshot? = null,
    val candidatePageLayout: AnnualShareCardLayoutEngine.CardPageLayout? = null,
    val candidateBlockRect: AnnualShareCardLayoutEngine.LayoutRect? = null,
    val candidateWidthFraction: Float? = null,
    val dragStatus: DragStatus = DragStatus.DRAGGING,
    val edgeHoverDirection: Int = 0,
) {
    val committedPageCount: Int get() = committedPages.size.coerceAtLeast(1)
    val isCrossPage: Boolean get() = activePreviewPageKey != sourcePageKey
    val activePreviewCommittedPage: AnnualShareCardLayoutEngine.CardPageLayout?
        get() = committedPages.firstOrNull { it.pageKey == activePreviewPageKey }
            ?: committedPages.getOrNull(activePreviewPageIndex)
}

/**
 * Round 6 纯 Kotlin 拖拽事务引擎（零 Android / Compose 依赖，100% JVM 可测）。
 */
object DragTransactionEngine {

    /** 开始一次独立拖拽事务，冻结当前已提交的布局快照与全部页面分页快照。 */
    fun begin(
        transactionId: Long,
        sourceModuleId: AnnualShareBlockId,
        sourcePage: AnnualShareCardLayoutEngine.CardPageLayout,
        committedSnapshot: ShareStudioConfigSnapshot,
        committedSpec: AnnualShareCardLayoutEngine.MultiCardLayoutSpec,
    ): DragTransaction? {
        val placement = sourcePage.blocks.firstOrNull { it.blockId == sourceModuleId } ?: return null
        val rows = AnnualShareCardLayoutEngine.extractAllRowGroups(committedSpec)
        val widths = committedSpec.pages.flatMap { it.blocks }.associate { it.blockId to it.widthFraction }
        return DragTransaction(
            transactionId = transactionId,
            sourceModuleId = sourceModuleId,
            sourcePageKey = sourcePage.pageKey,
            sourcePageIndex = sourcePage.pageIndex,
            sourceBounds = placement.rect,
            sourceWidthFraction = placement.widthFraction,
            committedSnapshot = committedSnapshot,
            committedPages = committedSpec.pages,
            committedResolvedOrder = committedSpec.resolvedBlocks,
            committedRows = rows,
            committedWidths = widths,
            activePreviewPageKey = sourcePage.pageKey,
            activePreviewPageIndex = sourcePage.pageIndex,
            dragStatus = DragStatus.DRAGGING,
        )
    }

    /** 跨页悬停切页：仅切换事务内的 `activePreviewPageKey`，绝不修改正式分页或丢弃来源信息。 */
    fun switchPreviewPage(tx: DragTransaction, direction: Int): DragTransaction {
        if (direction == 0 || tx.committedPages.size <= 1) return tx
        val nextIdx = (tx.activePreviewPageIndex + direction).coerceIn(0, tx.committedPages.lastIndex)
        if (nextIdx == tx.activePreviewPageIndex) return tx
        val nextPage = tx.committedPages[nextIdx]
        return tx.copy(
            activePreviewPageKey = nextPage.pageKey,
            activePreviewPageIndex = nextIdx,
            candidateTarget = null,
            candidateSnapshot = null,
            candidatePageLayout = null,
            candidateBlockRect = null,
            candidateWidthFraction = null,
            dragStatus = DragStatus.DRAGGING,
            edgeHoverDirection = 0,
        )
    }

    /** 更新边缘悬停方向（仅状态记录，用于 UI 渲染轻量边缘进度条）。 */
    fun withEdgeHover(tx: DragTransaction, direction: Int): DragTransaction {
        if (tx.edgeHoverDirection == direction) return tx
        val nextStatus = when {
            direction != 0 -> DragStatus.EDGE_HOVERING
            tx.candidateTarget?.isValid == true && tx.candidateBlockRect != null -> DragStatus.VALID_TARGET
            tx.candidateTarget != null && !tx.candidateTarget.isValid -> DragStatus.INVALID_TARGET
            else -> DragStatus.DRAGGING
        }
        return tx.copy(edgeHoverDirection = direction, dragStatus = nextStatus)
    }

    /**
     * 在冻结分页前提下实时求解候选目标与单页候选几何布局：
     * - 内置目标指纹去重：指针在同目标区域内滑动时 O(1) 复用已有候选，零冗余布局重算；
     * - 全局重排：允许通过拆分目标行实现合法并排；
     * - 单页冻结渲染：候选页严格保持 `pageIndex = tx.activePreviewPageIndex` 与 `pageCount = tx.committedPageCount`。
     */
    fun evaluatePointer(
        tx: DragTransaction,
        rawDesignX: Float,
        rawDesignY: Float,
        snapshot: AnnualReportSnapshot,
        baseOptions: AnnualShareOptions,
        maxCols: Int,
    ): DragTransaction {
        val evalPage = tx.activePreviewCommittedPage ?: return tx
        val target = StudioCanvasHitTester.computeInsertionTarget(
            draggedBlockId = tx.sourceModuleId,
            rawDesignX = rawDesignX,
            rawDesignY = rawDesignY,
            page = evalPage,
            resolvedOrder = tx.committedResolvedOrder,
            maxCols = maxCols,
        )

        // 去重短路：目标锚点、落位方式、合法性与目标页未变化时直接复用已有候选
        val prev = tx.candidateTarget
        if (prev != null && target != null &&
            prev.targetAnchorBlockId == target.targetAnchorBlockId &&
            prev.placementKind == target.placementKind &&
            prev.isValid == target.isValid &&
            prev.targetPageKey == target.targetPageKey
        ) {
            return tx
        }

        if (target == null) {
            return tx.copy(
                candidateTarget = null,
                candidateSnapshot = null,
                candidatePageLayout = null,
                candidateBlockRect = null,
                candidateWidthFraction = null,
                dragStatus = if (tx.edgeHoverDirection != 0) DragStatus.EDGE_HOVERING else DragStatus.DRAGGING,
            )
        }

        if (!target.isValid || target.placementKind == DropPlacementKind.INVALID) {
            return tx.copy(
                candidateTarget = target,
                candidateSnapshot = null,
                candidatePageLayout = null,
                candidateBlockRect = null,
                candidateWidthFraction = null,
                dragStatus = if (tx.edgeHoverDirection != 0) DragStatus.EDGE_HOVERING else DragStatus.INVALID_TARGET,
            )
        }

        val rawSimSnap = AnnualShareStudioReducer.applyDropTarget(
            snapshot = tx.committedSnapshot,
            target = target,
            currentRows = tx.committedRows,
            currentWidths = tx.committedWidths,
        )

        // 跨页拖拽时记录显式分页边界：保留原各页首页锚点（若被拖走则顺延至该页下一个剩余块），
        // 确保目标页新增一行可被安全弹性压缩留在目标页，且相邻页未触碰模块绝不串页。
        val simSnap = if (tx.isCrossPage) {
            val nextBreaks = LinkedHashSet<AnnualShareBlockId>()
            for (pIdx in 1 until tx.committedPages.size) {
                val pageBlocks = tx.committedPages[pIdx].blocks
                    .map { it.blockId }
                    .filter { it != tx.sourceModuleId }
                val firstRemaining = pageBlocks.firstOrNull()
                if (firstRemaining != null) {
                    nextBreaks.add(firstRemaining)
                }
            }
            rawSimSnap.copy(
                layoutProportions = rawSimSnap.layoutProportions.copy(
                    pageBreakBeforeBlockIds = nextBreaks.toSet(),
                ),
            ).normalized()
        } else {
            rawSimSnap
        }

        // 同页且拓扑与顺序完全未变化 -> 视为回到原位，不显示虚假候选框
        val sameTopology = !tx.isCrossPage &&
            simSnap.layoutProportions.explicitRows == tx.committedRows &&
            simSnap.blockOrder == tx.committedResolvedOrder
        if (sameTopology) {
            return tx.copy(
                candidateTarget = target.copy(isValid = false, invalidReason = "位于原位置，继续拖动以换位"),
                candidateSnapshot = null,
                candidatePageLayout = null,
                candidateBlockRect = null,
                candidateWidthFraction = null,
                dragStatus = if (tx.edgeHoverDirection != 0) DragStatus.EDGE_HOVERING else DragStatus.DRAGGING,
            )
        }

        val candOpts = baseOptions.copy(
            blockOrder = simSnap.blockOrder,
            blockSpanOverrides = simSnap.blockSpanOverrides,
            layoutProportions = simSnap.layoutProportions,
        )

        // 单一真相校验：用真实分页引擎校验该落位在松手后是否确实留在当前目标页，
        // 彻底杜绝“预览显示可放、松手飘回原页”的所见非所得问题！
        val realSpec = AnnualShareCardLayoutEngine.layout(snapshot, candOpts)
        val landedPageIdx = realSpec.pages.indexOfFirst { p -> p.blocks.any { it.blockId == tx.sourceModuleId } }
        if (landedPageIdx != tx.activePreviewPageIndex) {
            return tx.copy(
                candidateTarget = target.copy(
                    isValid = false,
                    placementKind = DropPlacementKind.INVALID,
                    invalidReason = "当前页纵向已满 · 可拖至同行并排",
                    statusLabel = "当前页纵向已满 · 可拖至同行并排",
                ),
                candidateSnapshot = null,
                candidatePageLayout = null,
                candidateBlockRect = null,
                candidateWidthFraction = null,
                dragStatus = if (tx.edgeHoverDirection != 0) DragStatus.EDGE_HOVERING else DragStatus.INVALID_TARGET,
            )
        }

        val candPage = realSpec.pages[landedPageIdx].copy(
            pageIndex = tx.activePreviewPageIndex,
            pageCount = tx.committedPageCount,
            pageKey = evalPage.pageKey,
        )
        val candBlock = candPage.blocks.firstOrNull { it.blockId == tx.sourceModuleId }
        return tx.copy(
            candidateTarget = target,
            candidateSnapshot = simSnap,
            candidatePageLayout = candPage,
            candidateBlockRect = candBlock?.rect,
            candidateWidthFraction = candBlock?.widthFraction,
            dragStatus = if (tx.edgeHoverDirection != 0) DragStatus.EDGE_HOVERING else DragStatus.VALID_TARGET,
        )
    }

    /** 仅当事务处于合法落位态时返回待提交快照；非法或取消返回 null（无损回滚）。 */
    fun commit(tx: DragTransaction?): ShareStudioConfigSnapshot? {
        if (tx == null) return null
        if (tx.dragStatus != DragStatus.VALID_TARGET) return null
        if (tx.candidateTarget?.isValid != true || tx.candidateTarget.placementKind == DropPlacementKind.INVALID) return null
        return tx.candidateSnapshot
    }
}

/**
 * 纯 Kotlin 画布命中与拖拽落位几何引擎：
 * - 统一坐标映射（屏幕 px → 海报设计稿 px）；
 * - 专用顶部居中微胶囊拖动手柄（绝不遮挡右侧数字），与边缘中点调尺寸手柄清晰分离；
 * - 明确区分合法落位与越界/非法落位，拒绝静默接受非法位置。
 */
object StudioCanvasHitTester {

    /** 拖动手柄在设计稿坐标系中的点击热区（位于模块顶部居中偏上边缘，折算屏幕 >= 44dp，绝不遮挡右侧数字）。 */
    fun dragHandleRect(
        blockRect: AnnualShareCardLayoutEngine.LayoutRect,
        designWidth: Float,
    ): AnnualShareCardLayoutEngine.LayoutRect {
        val handleW = (designWidth * 0.135f).coerceIn(104f, 156f).coerceAtMost(blockRect.width * 0.56f)
        val handleH = 74f.coerceAtMost(blockRect.height * 0.44f)
        val cx = (blockRect.left + blockRect.right) * 0.5f
        val top = blockRect.top + 2f
        return AnnualShareCardLayoutEngine.LayoutRect(
            left = (cx - handleW * 0.5f).coerceAtLeast(blockRect.left + 8f),
            top = top,
            right = (cx + handleW * 0.5f).coerceAtMost(blockRect.right - 8f),
            bottom = (top + handleH).coerceAtMost(blockRect.bottom - 8f),
        )
    }

    /** 命中测试：查找设计坐标 `(designX, designY)` 命中的模块。 */
    fun hitTestBlock(
        designX: Float,
        designY: Float,
        page: AnnualShareCardLayoutEngine.CardPageLayout?,
    ): AnnualShareCardLayoutEngine.BlockPlacement? {
        if (page == null) return null
        return page.blocks.firstOrNull { b ->
            designX >= b.rect.left &&
                designX <= b.rect.right &&
                designY >= b.rect.top &&
                designY <= b.rect.bottom
        }
    }

    /**
     * 命中测试：检测点击是否命中与当前选中模块相邻的共享分隔边（或高级模式下任意共享分隔边）。
     * 触控命中带宽 `hitSlopDesignPx` 由外层按 `44dp` 换算为设计稿坐标，保证无需精确点中细线。
     */
    fun hitTestSharedDivider(
        designX: Float,
        designY: Float,
        page: AnnualShareCardLayoutEngine.CardPageLayout?,
        selectedBlockId: AnnualShareBlockId?,
        hitSlopDesignPx: Float = 68f,
    ): AnnualShareCardLayoutEngine.SharedDividerEdge? {
        if (page == null || page.dividers.isEmpty()) return null
        val candidates = if (selectedBlockId != null) {
            page.dividers.filter {
                selectedBlockId in it.firstBlocks ||
                    selectedBlockId in it.secondBlocks ||
                    it.ownerBlockId == selectedBlockId
            }
        } else {
            emptyList()
        }
        if (candidates.isEmpty()) return null
        val baseHalfSlop = hitSlopDesignPx * 0.5f
        val selectedRect = selectedBlockId?.let { id -> page.blocks.firstOrNull { it.blockId == id }?.rect }
        var best: AnnualShareCardLayoutEngine.SharedDividerEdge? = null
        var bestDist = Float.MAX_VALUE
        for (d in candidates) {
            val r = d.lineRect
            // 窄列/矮块自适应收缩边沿热区，确保模块中心始终保留 >50% 可直接点击区域，绝不吞噬选中/取消选中点击
            val halfSlop = if (selectedRect != null) {
                val ownerDim = when (d.axis) {
                    AnnualShareCardLayoutEngine.DividerAxis.VERTICAL -> selectedRect.width
                    AnnualShareCardLayoutEngine.DividerAxis.HORIZONTAL -> selectedRect.height
                }
                minOf(baseHalfSlop, (ownerDim * 0.24f).coerceAtLeast(18f))
            } else {
                baseHalfSlop
            }
            val inBand = when (d.axis) {
                AnnualShareCardLayoutEngine.DividerAxis.VERTICAL ->
                    designX >= r.left - halfSlop && designX <= r.right + halfSlop &&
                        designY >= r.top - 16f && designY <= r.bottom + 16f
                AnnualShareCardLayoutEngine.DividerAxis.HORIZONTAL ->
                    designY >= r.top - halfSlop && designY <= r.bottom + halfSlop &&
                        designX >= r.left - 16f && designX <= r.right + 16f
            }
            if (!inBand) continue
            val dist = when (d.axis) {
                AnnualShareCardLayoutEngine.DividerAxis.VERTICAL -> abs(designX - (r.left + r.right) * 0.5f)
                AnnualShareCardLayoutEngine.DividerAxis.HORIZONTAL -> abs(designY - (r.top + r.bottom) * 0.5f)
            }
            if (dist < bestDist) {
                bestDist = dist
                best = d
            }
        }
        return best
    }

    /** 命中测试：仅检查专用拖动手柄热区（支持选中模块单手柄或高级模式全部模块手柄）。 */
    fun hitTestDragHandle(
        designX: Float,
        designY: Float,
        page: AnnualShareCardLayoutEngine.CardPageLayout?,
        onlyBlockId: AnnualShareBlockId? = null,
    ): AnnualShareCardLayoutEngine.BlockPlacement? {
        if (page == null) return null
        val pool = if (onlyBlockId != null) {
            page.blocks.filter { it.blockId == onlyBlockId }
        } else {
            page.blocks
        }
        return pool.firstOrNull { b ->
            val hRect = dragHandleRect(b.rect, page.designWidth)
            designX >= hRect.left &&
                designX <= hRect.right &&
                designY >= hRect.top &&
                designY <= hRect.bottom
        }
    }

    private data class DockCheck(
        val allowed: Boolean,
        val requiresRowSplit: Boolean = false,
        val reason: String? = null,
    )

    /**
     * Round 6 全局并排求解检查：
     * 1. 若目标行直接容纳（列数未满且最小宽度之和 <= 100%），直接允许并排；
     * 2. 若目标行已满，但锚点模块与被拖模块最小宽之和 <= 100%，允许通过「拆分同排被挤开的兄弟至相邻行」完成全局合法重排；
     * 3. 仅当两者自身最小宽度之和超过 100% 时才拒绝，并给出精确约束原因。
     */
    private fun checkDockWithAnchor(
        anchor: AnnualShareCardLayoutEngine.BlockPlacement,
        rowBlocks: List<AnnualShareCardLayoutEngine.BlockPlacement>,
        draggedBlockId: AnnualShareBlockId,
        maxCols: Int,
    ): DockCheck {
        fun effectiveMin(id: AnnualShareBlockId): Double {
            val base = AnnualShareCardLayoutEngine.minWidthFractionFor(id).toDouble()
            // 宽画幅（4 列模式）下普通模块允许低至 1/4（0.25）参与并排，防止 3/4 列贴边被误拒
            return if (maxCols >= 4 && id != AnnualShareBlockId.HEATMAP_365) minOf(base, 0.25) else base
        }
        val draggedMin = effectiveMin(draggedBlockId)
        val existingMinSum = rowBlocks.sumOf { effectiveMin(it.blockId) }
        if (rowBlocks.size < maxCols && existingMinSum + draggedMin <= 1.04) {
            return DockCheck(allowed = true, requiresRowSplit = false)
        }
        val anchorMin = effectiveMin(anchor.blockId)
        if (rowBlocks.size >= 2 && anchorMin + draggedMin <= 1.04) {
            return DockCheck(allowed = true, requiresRowSplit = true)
        }
        val sumPct = ((anchorMin + draggedMin) * 100.0).toInt()
        return DockCheck(
            allowed = false,
            requiresRowSplit = false,
            reason = "最小宽度合计 ${sumPct}% 超出单行容量，请改为独占一行",
        )
    }

    /**
     * Round 6 二维四区 + 全局行拆分侧边吸附求解器（支持同页与跨页拖拽）：
     * 1. 若指针落入某行右侧或左侧的空白区域：直接吸附至该行侧边（并排同列）；
     * 2. 若指针落入兄弟模块内部：上 25% 另起一行上方、下 25% 另起一行下方、中左/中右并排吸附（支持全局拆行重排）；
     * 3. 仅当违反真实最小宽度或拖出画布安全区时返回 INVALID，并附带清晰约束原因。
     */
    fun computeInsertionTarget(
        draggedBlockId: AnnualShareBlockId,
        rawDesignX: Float,
        rawDesignY: Float,
        page: AnnualShareCardLayoutEngine.CardPageLayout?,
        resolvedOrder: List<AnnualShareBlockId>,
        maxCols: Int = 3,
    ): StudioDragInsertionTarget? {
        if (page == null) return null
        val fromIdx = resolvedOrder.indexOf(draggedBlockId)
        if (fromIdx < 0) return null

        // 越界检测：若指针拖出当前页内容安全区超过容差（如进入页眉/页脚/画布外），显式返回不可放置状态
        val outOfSafeArea = rawDesignX < page.margin - 26f ||
            rawDesignX > page.designWidth - page.margin + 26f ||
            rawDesignY < page.usableTop - 26f ||
            rawDesignY > page.usableBottom + 26f
        if (outOfSafeArea) {
            val origin = page.blocks.firstOrNull { it.blockId == draggedBlockId }?.rect
                ?: AnnualShareCardLayoutEngine.LayoutRect(page.margin, page.usableTop, page.designWidth - page.margin, page.usableTop + 8f)
            return StudioDragInsertionTarget(
                draggedBlockId = draggedBlockId,
                targetOrderIndex = fromIdx,
                targetAnchorBlockId = null,
                insertBefore = true,
                indicatorRect = origin,
                isVerticalIndicator = false,
                isValid = false,
                invalidReason = "超出当前页安全区 · 松手返回原位",
                placementKind = DropPlacementKind.INVALID,
                targetPageIndex = page.pageIndex,
                targetPageKey = page.pageKey,
                statusLabel = "超出安全区 · 松手返回原位",
                maxCols = maxCols,
            )
        }

        val clampedX = rawDesignX.coerceIn(page.margin, page.designWidth - page.margin)
        val clampedY = rawDesignY.coerceIn(page.usableTop, page.usableBottom)

        val siblings = page.blocks.filter { it.blockId != draggedBlockId }
        if (siblings.isEmpty()) return null

        val rowGroups = siblings
            .groupBy { it.rowId }
            .values
            .map { list -> list.sortedBy { it.rect.left } }
            .sortedBy { row -> row.minOf { it.rect.top } }

        fun buildResult(
            anchor: AnnualShareCardLayoutEngine.BlockPlacement,
            kind: DropPlacementKind,
            invalidMsg: String? = null,
            requiresSplit: Boolean = false,
        ): StudioDragInsertionTarget {
            val anchorIdx = resolvedOrder.indexOf(anchor.blockId).coerceAtLeast(0)
            val isVert = kind == DropPlacementKind.DOCK_LEFT || kind == DropPlacementKind.DOCK_RIGHT
            val before = kind == DropPlacementKind.DOCK_LEFT || kind == DropPlacementKind.NEW_ROW_ABOVE
            val indRect = when (kind) {
                DropPlacementKind.DOCK_LEFT -> {
                    val lx = (anchor.rect.left - 8f).coerceAtLeast(page.margin)
                    AnnualShareCardLayoutEngine.LayoutRect(lx - 4f, anchor.rect.top + 8f, lx + 4f, anchor.rect.bottom - 8f)
                }
                DropPlacementKind.DOCK_RIGHT -> {
                    val rx = (anchor.rect.right + 8f).coerceAtMost(page.designWidth - page.margin)
                    AnnualShareCardLayoutEngine.LayoutRect(rx - 4f, anchor.rect.top + 8f, rx + 4f, anchor.rect.bottom - 8f)
                }
                DropPlacementKind.NEW_ROW_ABOVE -> {
                    val ly = (anchor.rect.top - 9f).coerceAtLeast(page.usableTop)
                    AnnualShareCardLayoutEngine.LayoutRect(page.margin + 8f, ly - 4f, page.designWidth - page.margin - 8f, ly + 4f)
                }
                DropPlacementKind.NEW_ROW_BELOW -> {
                    val ly = (anchor.rect.bottom + 9f).coerceAtMost(page.usableBottom)
                    AnnualShareCardLayoutEngine.LayoutRect(page.margin + 8f, ly - 4f, page.designWidth - page.margin - 8f, ly + 4f)
                }
                DropPlacementKind.INVALID -> anchor.rect
            }
            val rawInsertSlot = if (before) anchorIdx else anchorIdx + 1
            val adjustedTarget = if (fromIdx < rawInsertSlot) {
                (rawInsertSlot - 1).coerceIn(0, resolvedOrder.lastIndex)
            } else {
                rawInsertSlot.coerceIn(0, resolvedOrder.lastIndex)
            }
            val valid = kind != DropPlacementKind.INVALID && invalidMsg == null
            val splitHint = if (requiresSplit) "（邻块自动换行）" else ""
            val label = when (kind) {
                DropPlacementKind.DOCK_LEFT -> "并排 · ${anchor.blockId.label} 左侧$splitHint"
                DropPlacementKind.DOCK_RIGHT -> "并排 · ${anchor.blockId.label} 右侧$splitHint"
                DropPlacementKind.NEW_ROW_ABOVE -> "另起一行 · ${anchor.blockId.label} 上方"
                DropPlacementKind.NEW_ROW_BELOW -> "另起一行 · ${anchor.blockId.label} 下方"
                DropPlacementKind.INVALID -> invalidMsg ?: "空间不足 · 请改为独占一行"
            }
            return StudioDragInsertionTarget(
                draggedBlockId = draggedBlockId,
                targetOrderIndex = adjustedTarget,
                targetAnchorBlockId = anchor.blockId,
                insertBefore = before,
                indicatorRect = indRect,
                isVerticalIndicator = isVert,
                isValid = valid,
                invalidReason = invalidMsg,
                placementKind = kind,
                targetPageIndex = page.pageIndex,
                targetPageKey = page.pageKey,
                statusLabel = label,
                maxCols = maxCols,
                requiresRowSplit = requiresSplit,
            )
        }

        // 1. 优先判定：指针落入某行右侧或左侧的空白区，或满行/近满行外侧贴边热区
        val matchingBand = rowGroups.firstOrNull { row ->
            val rTop = row.minOf { it.rect.top }
            val rBot = row.maxOf { it.rect.bottom }
            clampedY >= rTop - 8f && clampedY <= rBot + 8f
        }
        if (matchingBand != null) {
            val rowLeft = matchingBand.minOf { it.rect.left }
            val rowRight = matchingBand.maxOf { it.rect.right }
            val rTop = matchingBand.minOf { it.rect.top }
            val rBot = matchingBand.maxOf { it.rect.bottom }
            val rowH = (rBot - rTop).coerceAtLeast(1f)
            val inRowMiddleY = clampedY >= rTop + rowH * 0.12f && clampedY <= rBot - rowH * 0.12f
            val canvasAvailW = (page.designWidth - page.margin * 2f).coerceAtLeast(120f)
            val edgeDockInset = (canvasAvailW * 0.13f).coerceIn(48f, 112f)
            if (clampedX > rowRight + 4f || (inRowMiddleY && clampedX >= rowRight - edgeDockInset && rowRight >= page.designWidth - page.margin - 36f)) {
                val anchor = matchingBand.last()
                val check = checkDockWithAnchor(anchor, matchingBand, draggedBlockId, maxCols)
                return if (check.allowed) {
                    buildResult(anchor, DropPlacementKind.DOCK_RIGHT, requiresSplit = check.requiresRowSplit)
                } else {
                    buildResult(anchor, DropPlacementKind.INVALID, check.reason)
                }
            }
            if (clampedX < rowLeft - 4f || (inRowMiddleY && clampedX <= rowLeft + edgeDockInset && rowLeft <= page.margin + 36f)) {
                val anchor = matchingBand.first()
                val check = checkDockWithAnchor(anchor, matchingBand, draggedBlockId, maxCols)
                return if (check.allowed) {
                    buildResult(anchor, DropPlacementKind.DOCK_LEFT, requiresSplit = check.requiresRowSplit)
                } else {
                    buildResult(anchor, DropPlacementKind.INVALID, check.reason)
                }
            }
        }

        // 2. 指针直接悬停在某个兄弟模块上：侧边贴靠优先（在模块中段 14%~86% 高度内的左右 24% 优先左右并排），避免宽扁模块只能上下挤位
        val hovered = siblings.firstOrNull { b ->
            clampedX >= b.rect.left &&
                clampedX <= b.rect.right &&
                clampedY >= b.rect.top &&
                clampedY <= b.rect.bottom
        }
        if (hovered != null) {
            val hoveredRow = rowGroups.firstOrNull { row -> row.any { it.blockId == hovered.blockId } } ?: listOf(hovered)
            val relX = ((clampedX - hovered.rect.left) / hovered.rect.width.coerceAtLeast(1f)).coerceIn(0f, 1f)
            val relY = ((clampedY - hovered.rect.top) / hovered.rect.height.coerceAtLeast(1f)).coerceIn(0f, 1f)
            val dockCheck = checkDockWithAnchor(hovered, hoveredRow, draggedBlockId, maxCols)
            val inSideDockBandY = relY in 0.14f..0.86f
            return when {
                inSideDockBandY && relX < 0.24f -> if (dockCheck.allowed) {
                    buildResult(hovered, DropPlacementKind.DOCK_LEFT, requiresSplit = dockCheck.requiresRowSplit)
                } else {
                    buildResult(hovered, DropPlacementKind.INVALID, dockCheck.reason)
                }
                inSideDockBandY && relX > 0.76f -> if (dockCheck.allowed) {
                    buildResult(hovered, DropPlacementKind.DOCK_RIGHT, requiresSplit = dockCheck.requiresRowSplit)
                } else {
                    buildResult(hovered, DropPlacementKind.INVALID, dockCheck.reason)
                }
                relY < 0.25f -> buildResult(hovered, DropPlacementKind.NEW_ROW_ABOVE)
                relY > 0.75f -> buildResult(hovered, DropPlacementKind.NEW_ROW_BELOW)
                relX < 0.36f -> if (dockCheck.allowed) {
                    buildResult(hovered, DropPlacementKind.DOCK_LEFT, requiresSplit = dockCheck.requiresRowSplit)
                } else {
                    buildResult(hovered, DropPlacementKind.INVALID, dockCheck.reason)
                }
                relX > 0.64f -> if (dockCheck.allowed) {
                    buildResult(hovered, DropPlacementKind.DOCK_RIGHT, requiresSplit = dockCheck.requiresRowSplit)
                } else {
                    buildResult(hovered, DropPlacementKind.INVALID, dockCheck.reason)
                }
                else -> if (relY < 0.5f) {
                    buildResult(hovered, DropPlacementKind.NEW_ROW_ABOVE)
                } else {
                    buildResult(hovered, DropPlacementKind.NEW_ROW_BELOW)
                }
            }
        }

        // 3. 指针落在行间隙或首行上方/末行下方：明确另起一行插入
        val nearestRow = rowGroups.minByOrNull { row ->
            val midY = (row.minOf { it.rect.top } + row.maxOf { it.rect.bottom }) * 0.5f
            abs(clampedY - midY)
        } ?: return null
        val rowMidY = (nearestRow.minOf { it.rect.top } + nearestRow.maxOf { it.rect.bottom }) * 0.5f
        val rowAnchor = nearestRow.first()
        return if (clampedY < rowMidY) {
            buildResult(rowAnchor, DropPlacementKind.NEW_ROW_ABOVE)
        } else {
            buildResult(rowAnchor, DropPlacementKind.NEW_ROW_BELOW)
        }
    }

    /**
     * 计算拖拽过程中当前页邻近模块的视觉让位偏移（设计稿 px），用于渲染平滑让位反馈。
     */
    fun computeSiblingShiftOffsets(
        page: AnnualShareCardLayoutEngine.CardPageLayout?,
        target: StudioDragInsertionTarget?,
        resolvedOrder: List<AnnualShareBlockId>,
    ): Map<AnnualShareBlockId, Pair<Float, Float>> {
        if (page == null || target == null || !target.isValid) return emptyMap()
        val fromIdx = resolvedOrder.indexOf(target.draggedBlockId)
        val toIdx = target.targetOrderIndex
        if (fromIdx < 0 || fromIdx == toIdx) return emptyMap()
        val shifts = LinkedHashMap<AnnualShareBlockId, Pair<Float, Float>>()
        for (b in page.blocks) {
            if (b.blockId == target.draggedBlockId) continue
            val idx = resolvedOrder.indexOf(b.blockId)
            if (idx < 0) continue
            if (target.isVerticalIndicator) {
                if (fromIdx < toIdx && idx in (fromIdx + 1)..toIdx) {
                    shifts[b.blockId] = -18f to 0f
                } else if (fromIdx > toIdx && idx in toIdx until fromIdx) {
                    shifts[b.blockId] = 18f to 0f
                }
            } else {
                if (fromIdx < toIdx && idx in (fromIdx + 1)..toIdx) {
                    shifts[b.blockId] = 0f to -16f
                } else if (fromIdx > toIdx && idx in toIdx until fromIdx) {
                    shifts[b.blockId] = 0f to 16f
                }
            }
        }
        return shifts
    }
}

/**
 * Round 6.2：分享工坊完整海报草稿持久化数据结构与纯 Kotlin 编解码器（零 Android 依赖，100% JVM 可单测）。
 * 退出年报/分享工坊后自动保留用户的画幅、主题、昵称开关及各画幅下的完整自定义 Bento 排版与比例。
 */
data class ShareStudioPersistedDraft(
    val activeFormat: AnnualShareCardFormat,
    val activeTheme: AnnualShareTheme,
    val includeNickname: Boolean,
    val formatSnapshots: Map<AnnualShareCardFormat, ShareStudioConfigSnapshot>,
)

object ShareStudioDraftCodec {
    private const val HEADER = "TW_SHARE_DRAFT_V1"

    private fun enc(raw: String): String = buildString(raw.length) {
        for (ch in raw) {
            when (ch) {
                '%' -> append("%25")
                '|' -> append("%7C")
                ';' -> append("%3B")
                ',' -> append("%2C")
                '=' -> append("%3D")
                '\n' -> append("%0A")
                '\r' -> append("%0D")
                else -> append(ch)
            }
        }
    }

    private fun dec(raw: String): String {
        if ('%' !in raw) return raw
        val sb = StringBuilder(raw.length)
        var i = 0
        while (i < raw.length) {
            if (raw[i] == '%' && i + 2 < raw.length) {
                val hex = raw.substring(i + 1, i + 3)
                val code = hex.toIntOrNull(16)
                if (code != null) {
                    sb.append(code.toChar())
                    i += 3
                    continue
                }
            }
            sb.append(raw[i])
            i++
        }
        return sb.toString()
    }

    private fun blockByWire(wire: String): AnnualShareBlockId? =
        AnnualShareBlockId.entries.firstOrNull { it.wireId == wire }

    fun encode(draft: ShareStudioPersistedDraft): String = buildString {
        appendLine(HEADER)
        appendLine("meta|${draft.activeFormat.name}|${draft.activeTheme.name}|${draft.includeNickname}")
        for ((fmt, rawSnap) in draft.formatSnapshots) {
            val snap = rawSnap.normalized()
            val sel = snap.selectedBlocks.joinToString(",") { it.wireId }
            val ord = snap.blockOrder.joinToString(",") { it.wireId }
            val spans = snap.blockSpanOverrides.entries.joinToString(",") { "${it.key.wireId}=${it.value.name}" }
            val wall = listOf(
                snap.workWallConfig.theme.wireId,
                snap.workWallConfig.mode.wireId,
                snap.workWallConfig.isSquare.toString(),
                snap.workWallConfig.denseStoryGrid.toString(),
                snap.workWallConfig.excludedKeys.joinToString(",") { enc(it) },
            ).joinToString(";")
            val p = snap.layoutProportions
            val colSplits = p.colSplitRatios.entries.joinToString(",") { "${enc(it.key)}=${it.value}" }
            val rowSplits = p.rowSplitRatios.entries.joinToString(",") { "${enc(it.key)}=${it.value}" }
            val rowHeights = p.rowHeightFractions.entries.joinToString(",") { "${enc(it.key)}=${it.value}" }
            val modWidths = p.moduleWidthFractions.entries.joinToString(",") { "${it.key.wireId}=${it.value}" }
            val modStarts = p.moduleStartFractions.entries.joinToString(",") { "${it.key.wireId}=${it.value}" }
            val expRows = p.explicitRows.joinToString(";") { row -> row.joinToString(",") { it.wireId } }
            val breaks = p.pageBreakBeforeBlockIds.joinToString(",") { it.wireId }
            appendLine(
                listOf(
                    "fmt",
                    fmt.name,
                    snap.layoutPreset.wireId,
                    sel,
                    ord,
                    spans,
                    wall,
                    colSplits,
                    rowSplits,
                    rowHeights,
                    modWidths,
                    modStarts,
                    expRows,
                    breaks,
                ).joinToString("|"),
            )
        }
    }

    fun decode(raw: String?): ShareStudioPersistedDraft? {
        if (raw.isNullOrBlank()) return null
        val lines = raw.lineSequence().map { it.trimEnd('\r') }.filter { it.isNotEmpty() }.toList()
        if (lines.firstOrNull() != HEADER) return null

        var activeFormat = AnnualShareCardFormat.STORY_9_16
        var activeTheme = AnnualShareTheme.FOLLOW_APP
        var includeNickname = false
        val snapshots = LinkedHashMap<AnnualShareCardFormat, ShareStudioConfigSnapshot>()

        for (line in lines.drop(1)) {
            val parts = line.split('|')
            when (parts.firstOrNull()) {
                "meta" -> {
                    if (parts.size >= 4) {
                        activeFormat = AnnualShareCardFormat.entries.firstOrNull { it.name == parts[1] }
                            ?: AnnualShareCardFormat.STORY_9_16
                        activeTheme = AnnualShareTheme.entries.firstOrNull { it.name == parts[2] }
                            ?: AnnualShareTheme.FOLLOW_APP
                        includeNickname = parts[3].toBooleanStrictOrNull() ?: false
                    }
                }
                "fmt" -> {
                    if (parts.size < 14) continue
                    val fmt = AnnualShareCardFormat.entries.firstOrNull { it.name == parts[1] } ?: continue
                    val preset = AnnualShareCardLayoutEngine.LayoutPreset.fromWireId(parts[2])
                    val sel = parts[3].split(',').mapNotNull { if (it.isEmpty()) null else blockByWire(it) }.toSet()
                    val ord = parts[4].split(',').mapNotNull { if (it.isEmpty()) null else blockByWire(it) }
                    val spans = parts[5].split(',').mapNotNull { entry ->
                        val idx = entry.indexOf('=')
                        if (idx <= 0) return@mapNotNull null
                        val b = blockByWire(entry.substring(0, idx)) ?: return@mapNotNull null
                        val sp = AnnualShareCardLayoutEngine.BlockSpan.entries.firstOrNull {
                            it.name == entry.substring(idx + 1)
                        } ?: return@mapNotNull null
                        b to sp
                    }.toMap()
                    val wallParts = parts[6].split(';')
                    val wallConfig = AnnualWorkWallEngine.WallConfig(
                        theme = AnnualWorkWallEngine.WallTheme.fromWireId(wallParts.getOrNull(0)),
                        mode = AnnualWorkWallEngine.WallMode.fromWireId(wallParts.getOrNull(1)),
                        isSquare = wallParts.getOrNull(2)?.toBooleanStrictOrNull() ?: (fmt == AnnualShareCardFormat.SQUARE_1_1),
                        denseStoryGrid = wallParts.getOrNull(3)?.toBooleanStrictOrNull() ?: false,
                        excludedKeys = wallParts.getOrNull(4)
                            ?.split(',')
                            ?.filter { it.isNotEmpty() }
                            ?.map { dec(it) }
                            ?.toSet()
                            ?: emptySet(),
                    )
                    fun parseFloatMap(s: String): Map<String, Float> = s.split(',').mapNotNull { entry ->
                        val idx = entry.indexOf('=')
                        if (idx <= 0) return@mapNotNull null
                        val k = dec(entry.substring(0, idx))
                        val v = entry.substring(idx + 1).toFloatOrNull() ?: return@mapNotNull null
                        k to v
                    }.toMap()

                    fun parseBlockFloatMap(s: String): Map<AnnualShareBlockId, Float> = s.split(',').mapNotNull { entry ->
                        val idx = entry.indexOf('=')
                        if (idx <= 0) return@mapNotNull null
                        val b = blockByWire(entry.substring(0, idx)) ?: return@mapNotNull null
                        val v = entry.substring(idx + 1).toFloatOrNull() ?: return@mapNotNull null
                        b to v
                    }.toMap()

                    val expRows = parts[12].split(';')
                        .filter { it.isNotEmpty() }
                        .map { rowStr ->
                            rowStr.split(',').mapNotNull { if (it.isEmpty()) null else blockByWire(it) }
                        }
                        .filter { it.isNotEmpty() }
                    val breaks = parts[13].split(',')
                        .mapNotNull { if (it.isEmpty()) null else blockByWire(it) }
                        .toSet()

                    val props = AnnualShareCardLayoutEngine.LayoutProportions(
                        colSplitRatios = parseFloatMap(parts[7]),
                        rowSplitRatios = parseFloatMap(parts[8]),
                        rowHeightFractions = parseFloatMap(parts[9]),
                        moduleWidthFractions = parseBlockFloatMap(parts[10]),
                        moduleStartFractions = parseBlockFloatMap(parts[11]),
                        explicitRows = expRows,
                        pageBreakBeforeBlockIds = breaks,
                    ).normalized()

                    snapshots[fmt] = ShareStudioConfigSnapshot(
                        selectedBlocks = sel,
                        blockOrder = ord,
                        blockSpanOverrides = spans,
                        layoutPreset = preset,
                        workWallConfig = wallConfig,
                        layoutProportions = props,
                    ).normalized()
                }
            }
        }
        return ShareStudioPersistedDraft(
            activeFormat = activeFormat,
            activeTheme = activeTheme,
            includeNickname = includeNickname,
            formatSnapshots = snapshots,
        )
    }
}
