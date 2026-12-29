package com.auramusic.wiki.classic

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneId
import java.time.ZonedDateTime
import kotlin.math.abs

/**
 * Round 4 Stage 1 & Round 5 核心架构单元测试：
 * 1. 不可变快照与撤销 / 重做 / 恢复默认历史栈；
 * 2. 磁吸滞回（进 3.2% / 出 5.2%）与双曲越界阻尼；
 * 3. 相邻模块共享分隔边连续比例守恒（横向与纵向）与零重叠约束；
 * 4. 专用拖动手柄 / 共享分隔边命中与插入线几何计算；
 * 5. 16 件真实作品在 5 种画幅 × 3 主题下单页完整呈现与紧凑/画廊双密度切换；
 * 6. 模块可用尺寸真实过滤（避免出现点击无变化的半宽按钮）。
 */
class AnnualShareStudioRound5Test {

    private val shanghai: ZoneId = ZoneId.of("Asia/Shanghai")

    private fun zdt(year: Int, month: Int, day: Int, hour: Int = 20): Long =
        ZonedDateTime.of(year, month, day, hour, 0, 0, 0, shanghai).toInstant().toEpochMilli()

    private fun sampleSnapshot(workCount: Int = 16): AnnualReportSnapshot {
        val contribs = (1..workCount).flatMap { idx ->
            val month = ((idx - 1) % 12) + 1
            val day = ((idx * 2) % 26) + 1
            val type = when (idx % 3) {
                0 -> NetEaseWikiClient.TYPE_ALBUM_SUPPLEMENT
                1 -> NetEaseWikiClient.TYPE_SONG
                else -> NetEaseWikiClient.TYPE_LYRIC
            }
            listOf(
                Contribution().apply {
                    serverId = "r5_${idx}_a"
                    name = if (idx == 1) "超长中英混排专辑名称 Extraordinarily Long Symphony & Electronic Edition 2026" else "作品 $idx"
                    artistName = if (idx == 1) "Desx / Zef Parisoto / Paper Skies / Lumasi" else "艺人 $idx"
                    this.type = type
                    status = Contribution.STATUS_APPROVED
                    createTime = zdt(2026, month, day, 21)
                    yunbeiNum = 10
                    targetId = (20000L + idx).toString()
                    artistId = 3000L + idx
                    resolvedAlbumId = 40000L + idx
                    coverUrl = "https://p1.music.126.net/cover_$idx.jpg"
                },
                Contribution().apply {
                    serverId = "r5_${idx}_b"
                    name = if (idx == 1) "超长中英混排专辑名称 Extraordinarily Long Symphony & Electronic Edition 2026" else "作品 $idx"
                    artistName = if (idx == 1) "Desx / Zef Parisoto / Paper Skies / Lumasi" else "艺人 $idx"
                    this.type = type
                    status = Contribution.STATUS_APPROVED
                    createTime = zdt(2026, month, day, 22)
                    yunbeiNum = 5
                    targetId = (20000L + idx).toString()
                    artistId = 3000L + idx
                    resolvedAlbumId = 40000L + idx
                    coverUrl = "https://p1.music.126.net/cover_$idx.jpg"
                },
            )
        }
        val points = listOf(
            CloudEditorClient.PointRecord().apply {
                points = 12_500
                title = "曲库共建奖励"
                createTime = zdt(2026, 6, 15, 14)
            },
            CloudEditorClient.PointRecord().apply {
                points = -2_300
                title = "黑胶权益兑换"
                createTime = zdt(2026, 10, 1, 16)
            },
        )
        return AnnualReportAggregator.aggregate(
            year = 2026,
            userId = 574571544L,
            fallbackNickname = "云编辑测试",
            profile = CloudEditorClient.Profile().apply {
                level = 6
                totalPoints = 88_888
            },
            contributions = contribs,
            pointRecords = points,
            generatedAtMillis = zdt(2026, 12, 28, 12),
            zoneId = shanghai,
        )
    }

    @Test
    fun historyStack_commitUndoRedoAndResetPreserveImmutability() {
        val base = ShareStudioConfigSnapshot(
            selectedBlocks = setOf(AnnualShareBlockId.HERO_SUMMARY, AnnualShareBlockId.WORK_WALL),
            blockOrder = emptyList(),
            blockSpanOverrides = emptyMap(),
            layoutPreset = AnnualShareCardLayoutEngine.LayoutPreset.EDITORIAL,
            workWallConfig = AnnualWorkWallEngine.WallConfig(),
        )
        var stack = ShareStudioHistoryStack(current = base.normalized(), maxDepth = 5)
        assertFalse(stack.canUndo)
        assertFalse(stack.canRedo)

        // 相同快照不压栈
        stack = stack.commit(base)
        assertEquals(0, stack.undoCount)

        val step1 = AnnualShareStudioReducer.applyBlockSpan(
            stack.current,
            AnnualShareBlockId.WORK_WALL,
            AnnualShareCardLayoutEngine.BlockSpan.HALF,
        )
        stack = stack.commit(step1)
        assertTrue(stack.canUndo)
        assertFalse(stack.canRedo)
        assertEquals(AnnualShareCardLayoutEngine.BlockSpan.HALF, stack.current.blockSpanOverrides[AnnualShareBlockId.WORK_WALL])
        assertEquals(0.5f, stack.current.layoutProportions.moduleWidthFractions[AnnualShareBlockId.WORK_WALL]!!, 0.001f)

        val step2 = stack.current.copy(
            layoutProportions = stack.current.layoutProportions.copy(
                colSplitRatios = mapOf("col:audit_summary|points_journey" to 0.62f),
            ),
        )
        stack = stack.commit(step2)
        assertEquals(2, stack.undoCount)

        // 撤销一步 -> 回到 step1
        stack = stack.undo()
        assertEquals(1, stack.undoCount)
        assertEquals(1, stack.redoCount)
        assertTrue(stack.current.layoutProportions.colSplitRatios.isEmpty())
        assertEquals(AnnualShareCardLayoutEngine.BlockSpan.HALF, stack.current.blockSpanOverrides[AnnualShareBlockId.WORK_WALL])

        // 重做一步 -> 恢复 step2
        stack = stack.redo()
        assertEquals(0.62f, stack.current.layoutProportions.colSplitRatios["col:audit_summary|points_journey"]!!, 0.001f)

        // 恢复默认也记入历史，可一键撤销回来
        val reset = AnnualShareStudioReducer.resetLayoutOnly(stack.current)
        stack = stack.resetToDefault(reset)
        assertTrue(stack.current.blockSpanOverrides.isEmpty())
        assertTrue(stack.current.layoutProportions.isEmpty)
        stack = stack.undo()
        assertEquals(0.62f, stack.current.layoutProportions.colSplitRatios["col:audit_summary|points_journey"]!!, 0.001f)
    }

    @Test
    fun dividerSnapEngine_enforcesHysteresisAndOvershootDamping() {
        // 进入 1/2 (0.50) 吸附区（0.525 距 0.50 为 2.5% <= 3.2%）
        val entered = DividerSnapEngine.evaluate(
            rawRatio = 0.525f,
            minRatio = 0.25f,
            maxRatio = 0.75f,
            previousSnappedAnchor = null,
            axisSpanDesignPx = 900f,
        )
        assertEquals(0.50f, entered.effectiveRatio, 0.001f)
        assertEquals(0.50f, entered.snappedAnchor!!, 0.001f)
        assertTrue("首次进入锚点应触发一次穿越事件", entered.didCrossIntoAnchor)
        assertFalse(entered.isOvershooting)

        // 停留在退出滞回带内（0.545 距 0.50 为 4.5% > 3.2% 但 <= 5.2%）-> 保持吸附且不重复震动
        val held = DividerSnapEngine.evaluate(
            rawRatio = 0.545f,
            minRatio = 0.25f,
            maxRatio = 0.75f,
            previousSnappedAnchor = 0.50f,
            axisSpanDesignPx = 900f,
        )
        assertEquals(0.50f, held.effectiveRatio, 0.001f)
        assertFalse("滞回区内不应重复触发触觉事件", held.didCrossIntoAnchor)

        // 越过退出阈值（0.565 距 0.50 为 6.5% > 5.2%）-> 解除吸附，保留自由比例
        val released = DividerSnapEngine.evaluate(
            rawRatio = 0.565f,
            minRatio = 0.25f,
            maxRatio = 0.75f,
            previousSnappedAnchor = 0.50f,
            axisSpanDesignPx = 900f,
        )
        assertNull(released.snappedAnchor)
        assertEquals(0.565f, released.effectiveRatio, 0.001f)

        // 越界拖到 0.95 -> 真实比例严格钳制在 maxRatio (0.75)，视觉阻尼偏移受限且单调
        val over1 = DividerSnapEngine.evaluate(0.82f, 0.25f, 0.75f, null, 900f)
        val over2 = DividerSnapEngine.evaluate(0.98f, 0.25f, 0.75f, null, 900f)
        assertTrue(over1.isOvershooting && over2.isOvershooting)
        assertEquals(0.75f, over1.effectiveRatio, 0.001f)
        assertEquals(0.75f, over2.effectiveRatio, 0.001f)
        assertTrue(over2.dampedOvershootDesignPx > over1.dampedOvershootDesignPx)
        assertTrue(over2.dampedOvershootDesignPx <= DividerSnapEngine.MAX_OVERSHOOT_VISUAL_PX)
    }

    @Test
    fun layoutEngine_continuousSharedDividersConserveTotalSpanAndStayValid() {
        val snapshot = sampleSnapshot(16)
        val blocks = setOf(
            AnnualShareBlockId.HERO_SUMMARY,
            AnnualShareBlockId.FOUR_SEASONS,
            AnnualShareBlockId.AUDIT_SUMMARY,
            AnnualShareBlockId.POINTS_JOURNEY,
        )
        val baseOpts = AnnualShareOptions(
            format = AnnualShareCardFormat.STORY_9_16,
            selectedBlocks = blocks,
            layoutPreset = AnnualShareCardLayoutEngine.LayoutPreset.EDITORIAL,
        )
        val baseSpec = AnnualShareCardLayoutEngine.layout(snapshot, baseOpts)
        val page0 = baseSpec.pages.first()
        val vertDivider = page0.dividers.firstOrNull {
            it.axis == AnnualShareCardLayoutEngine.DividerAxis.VERTICAL &&
                it.role == AnnualShareCardLayoutEngine.EdgeRole.SHARED_BETWEEN_BLOCKS
        }
        val horizDivider = page0.dividers.firstOrNull { it.axis == AnnualShareCardLayoutEngine.DividerAxis.HORIZONTAL }
        assertNotNull("双列行必须产出竖直共享分隔边", vertDivider)
        assertNotNull("多行必须产出水平共享分隔边", horizDivider)

        // 调整左右相邻模块比例至 0.68 / 0.32，验证左右总宽守恒且比例真实改变
        val vDiv = vertDivider!!
        val leftId = vDiv.firstBlocks.first()
        val rightId = vDiv.secondBlocks.first()
        val baseLeft = page0.blocks.first { it.blockId == leftId }
        val baseRight = page0.blocks.first { it.blockId == rightId }
        val baseTotalW = baseLeft.rect.width + baseRight.rect.width

        val targetColRatio = 0.68f.coerceIn(vDiv.minRatio, vDiv.maxRatio)
        val hDiv = horizDivider!!
        val targetRowRatio = (hDiv.currentRatio + 0.12f).coerceIn(hDiv.minRatio, hDiv.maxRatio)
        val updatedOpts = baseOpts.copy(
            layoutProportions = AnnualShareCardLayoutEngine.LayoutProportions(
                colSplitRatios = mapOf(vDiv.pairKey to targetColRatio),
                rowSplitRatios = mapOf(hDiv.pairKey to targetRowRatio),
            ),
        )
        val updatedSpec = AnnualShareCardLayoutEngine.layout(snapshot, updatedOpts)
        val uPage = updatedSpec.pages.first()
        val uLeft = uPage.blocks.first { it.blockId == leftId }
        val uRight = uPage.blocks.first { it.blockId == rightId }
        val uTotalW = uLeft.rect.width + uRight.rect.width

        assertEquals("相邻两列总宽必须严格守恒", baseTotalW, uTotalW, 1.5f)
        assertEquals("左侧宽度占比必须精确匹配连续比例", targetColRatio, uLeft.rect.width / uTotalW, 0.02f)

        val audit = AnnualShareCardLayoutEngine.auditPage(uPage)
        assertEquals("连续调比例后必须 0 重叠", 0, audit.overlapCount)
        assertEquals("连续调比例后必须 0 越界", 0, audit.outOfBoundsCount)

        // 验证 44dp 宽热区命中共享分隔边
        val midX = (vDiv.lineRect.left + vDiv.lineRect.right) * 0.5f
        val midY = (vDiv.lineRect.top + vDiv.lineRect.bottom) * 0.5f
        val hit = StudioCanvasHitTester.hitTestSharedDivider(
            designX = midX + 20f,
            designY = midY,
            page = page0,
            selectedBlockId = leftId,
            hitSlopDesignPx = 70f,
        )
        assertNotNull(hit)
        assertEquals(vDiv.pairKey, hit!!.pairKey)
    }

    @Test
    fun workWall_16UniqueWorksFitSinglePageAcrossAllFiveFormatsAndThreeThemes() {
        val works16 = (1..16).map { i ->
            AnnualWorkStat(
                key = "album:${10000 + i}",
                name = "Work Title $i",
                artistName = "Artist $i",
                primaryType = NetEaseWikiClient.TYPE_ALBUM_SUPPLEMENT,
                targetId = 10000L + i,
                artistId = 2000L + i,
                resolvedAlbumId = 10000L + i,
                count = 18 - (i % 10),
                approvedCount = 12,
                typesCovered = listOf(NetEaseWikiClient.TYPE_ALBUM_SUPPLEMENT),
                coverUrl = "https://p1.music.126.net/w_$i.jpg",
            )
        }
        val fiveFormatBoxes = listOf(
            Triple(false, 936f, 1440f),  // 9:16
            Triple(true, 936f, 760f),    // 1:1
            Triple(false, 936f, 980f),   // 4:5
            Triple(false, 1360f, 760f),  // 3:2
            Triple(false, 1720f, 760f),  // 16:9
        )
        for (theme in AnnualWorkWallEngine.WallTheme.entries) {
            for ((isSquare, w, h) in fiveFormatBoxes) {
                val plans = AnnualWorkWallEngine.planWall(
                    works = works16,
                    config = AnnualWorkWallEngine.WallConfig(
                        theme = theme,
                        mode = AnnualWorkWallEngine.WallMode.FULL,
                        isSquare = isSquare,
                    ),
                    contentLeftPx = 60f,
                    contentTopPx = 120f,
                    contentWidthPx = w,
                    contentHeightPx = h,
                )
                assertEquals("16 件作品在 ($theme, ${w}x${h}) 下必须单页完整呈现", 1, plans.size)
                val plan = plans.first()
                assertEquals(16, plan.cells.size)
                assertEquals(16, plan.cells.map { it.work.key }.toSet().size)
                // 零重叠校验
                for (i in plan.cells.indices) {
                    val a = plan.cells[i]
                    assertTrue(a.leftPx >= 59.5f && a.rightPx <= 60f + w + 0.5f)
                    assertTrue(a.topPx >= 119.5f && a.bottomPx <= 120f + h + 0.5f)
                    for (j in i + 1 until plan.cells.size) {
                        val b = plan.cells[j]
                        val sep = a.rightPx <= b.leftPx + 0.5f ||
                            b.rightPx <= a.leftPx + 0.5f ||
                            a.bottomPx <= b.topPx + 0.5f ||
                            b.bottomPx <= a.topPx + 0.5f
                        assertTrue("($theme, ${w}x${h}) cells $i and $j overlap", sep)
                    }
                }
            }
        }

        // Compact 混排模式：900x300 矮条仍自动进入 COMPACT 紧凑网格并完整排下全部 16 张清晰封面（单张 >= 64px）
        val compactPlans = AnnualWorkWallEngine.planWall(
            works = works16,
            config = AnnualWorkWallEngine.WallConfig(
                theme = AnnualWorkWallEngine.WallTheme.ARCHIVE,
                mode = AnnualWorkWallEngine.WallMode.CURATED,
            ),
            contentLeftPx = 60f,
            contentTopPx = 120f,
            contentWidthPx = 900f,
            contentHeightPx = 300f,
        )
        assertEquals(1, compactPlans.size)
        assertEquals(AnnualWorkWallEngine.WallDensity.COMPACT, compactPlans.first().density)
        assertEquals(16, compactPlans.first().cells.size)
        assertEquals(0, compactPlans.first().overflowCount)

        // 极窄矮容器：低于最小可读尺寸时优雅降级并准确统计 overflowCount
        val narrowCompact = AnnualWorkWallEngine.planWall(
            works = works16,
            config = AnnualWorkWallEngine.WallConfig(
                theme = AnnualWorkWallEngine.WallTheme.ARCHIVE,
                mode = AnnualWorkWallEngine.WallMode.CURATED,
            ),
            contentLeftPx = 60f,
            contentTopPx = 120f,
            contentWidthPx = 300f,
            contentHeightPx = 210f,
        ).first()
        assertEquals(AnnualWorkWallEngine.WallDensity.COMPACT, narrowCompact.density)
        assertTrue(narrowCompact.cells.size in 4..12)
        assertEquals(16 - narrowCompact.cells.size, narrowCompact.overflowCount)
    }

    @Test
    fun round51_halfWidthModulesMoveIndependentlyAndFullWidthResizesImmediately() {
        val snapshot = sampleSnapshot(16)
        val blocks = setOf(
            AnnualShareBlockId.HERO_SUMMARY,
            AnnualShareBlockId.AUDIT_SUMMARY,
            AnnualShareBlockId.POINTS_JOURNEY,
            AnnualShareBlockId.MILESTONES,
        )
        val order = listOf(
            AnnualShareBlockId.HERO_SUMMARY,
            AnnualShareBlockId.AUDIT_SUMMARY,
            AnnualShareBlockId.POINTS_JOURNEY,
            AnnualShareBlockId.MILESTONES,
        )
        val baseSnap = ShareStudioConfigSnapshot(
            selectedBlocks = blocks,
            blockOrder = order,
            blockSpanOverrides = emptyMap(),
            layoutPreset = AnnualShareCardLayoutEngine.LayoutPreset.EDITORIAL,
            workWallConfig = AnnualWorkWallEngine.WallConfig(),
        )

        // 1. P0-1：两个半幅模块（AUDIT_SUMMARY + POINTS_JOURNEY）并排时，单独移动其中一个绝不带动另一个
        val baseLayout = AnnualShareCardLayoutEngine.layout(
            snapshot,
            AnnualShareOptions(
                format = AnnualShareCardFormat.STORY_9_16,
                selectedBlocks = blocks,
                blockOrder = order,
                layoutPreset = AnnualShareCardLayoutEngine.LayoutPreset.EDITORIAL,
            ),
        ).pages.first()
        val auditBase = baseLayout.blocks.first { it.blockId == AnnualShareBlockId.AUDIT_SUMMARY }
        val ptsBase = baseLayout.blocks.first { it.blockId == AnnualShareBlockId.POINTS_JOURNEY }
        assertEquals("初始两个半幅模块应位于同一行", auditBase.rowId, ptsBase.rowId)

        // 将左半幅 AUDIT_SUMMARY 独立移到最顶部（索引 0），并保留同行伙伴 POINTS_JOURNEY 的独立宽度
        val movedLeftSnap = AnnualShareStudioReducer.reorderBlockToIndex(
            snapshot = baseSnap,
            resolvedOrder = order,
            draggedId = AnnualShareBlockId.AUDIT_SUMMARY,
            targetIndex = 0,
            preservePeerWidths = mapOf(AnnualShareBlockId.POINTS_JOURNEY to ptsBase.widthFraction),
        )
        assertEquals(
            listOf(
                AnnualShareBlockId.AUDIT_SUMMARY,
                AnnualShareBlockId.HERO_SUMMARY,
                AnnualShareBlockId.POINTS_JOURNEY,
                AnnualShareBlockId.MILESTONES,
            ),
            movedLeftSnap.blockOrder,
        )
        val afterMoveLeftPage = AnnualShareCardLayoutEngine.layout(
            snapshot,
            AnnualShareOptions(
                format = AnnualShareCardFormat.STORY_9_16,
                selectedBlocks = blocks,
                blockOrder = movedLeftSnap.blockOrder,
                blockSpanOverrides = movedLeftSnap.blockSpanOverrides,
                layoutPreset = movedLeftSnap.layoutPreset,
                layoutProportions = movedLeftSnap.layoutProportions,
            ),
        ).pages.first()
        val auditAfter = afterMoveLeftPage.blocks.first { it.blockId == AnnualShareBlockId.AUDIT_SUMMARY }
        val heroAfter = afterMoveLeftPage.blocks.first { it.blockId == AnnualShareBlockId.HERO_SUMMARY }
        val ptsAfter = afterMoveLeftPage.blocks.first { it.blockId == AnnualShareBlockId.POINTS_JOURNEY }
        assertTrue("移动左半幅后，AUDIT 应在 HERO 上方", auditAfter.rect.top < heroAfter.rect.top)
        assertTrue("原同行伙伴 POINTS_JOURNEY 必须保留在 HERO 下方，绝不能被一起拽到顶行", ptsAfter.rect.top > heroAfter.rect.top)

        // 2. P0-2 & P0-3：通栏模块 HERO_SUMMARY 必须产出可拖动的左右边缘手柄，且直接缩窄为半幅(1/2)或窄幅(1/3)立即生效（无需先移动）
        val heroRightEdge = baseLayout.dividers.firstOrNull {
            it.ownerBlockId == AnnualShareBlockId.HERO_SUMMARY &&
                it.role == AnnualShareCardLayoutEngine.EdgeRole.SOLO_RIGHT_EDGE
        }
        assertNotNull("通栏模块必须直接提供右边缘宽度调节手柄", heroRightEdge)

        val shrunkHalfSnap = AnnualShareStudioReducer.applyDividerRatio(baseSnap, heroRightEdge!!, 0.50f)
        val shrunkHalfPage = AnnualShareCardLayoutEngine.layout(
            snapshot,
            AnnualShareOptions(
                format = AnnualShareCardFormat.STORY_9_16,
                selectedBlocks = blocks,
                blockOrder = shrunkHalfSnap.blockOrder,
                blockSpanOverrides = shrunkHalfSnap.blockSpanOverrides,
                layoutPreset = shrunkHalfSnap.layoutPreset,
                layoutProportions = shrunkHalfSnap.layoutProportions,
            ),
        ).pages.first()
        val heroHalf = shrunkHalfPage.blocks.first { it.blockId == AnnualShareBlockId.HERO_SUMMARY }
        assertEquals("通栏直接拖边缩窄到半幅必须立即生效", 0.50f, heroHalf.widthFraction, 0.05f)
        assertEquals(0, AnnualShareCardLayoutEngine.auditPage(shrunkHalfPage).overlapCount)

        // 直接设为窄幅 1/3 立即生效（不依赖移动到其他位置）
        val shrunkThirdSnap = AnnualShareStudioReducer.applyBlockSpan(
            baseSnap,
            AnnualShareBlockId.HERO_SUMMARY,
            AnnualShareCardLayoutEngine.BlockSpan.THIRD,
        )
        val shrunkThirdPage = AnnualShareCardLayoutEngine.layout(
            snapshot,
            AnnualShareOptions(
                format = AnnualShareCardFormat.STORY_9_16,
                selectedBlocks = blocks,
                blockOrder = shrunkThirdSnap.blockOrder,
                blockSpanOverrides = shrunkThirdSnap.blockSpanOverrides,
                layoutPreset = shrunkThirdSnap.layoutPreset,
                layoutProportions = shrunkThirdSnap.layoutProportions,
            ),
        ).pages.first()
        val heroThird = shrunkThirdPage.blocks.first { it.blockId == AnnualShareBlockId.HERO_SUMMARY }
        assertTrue("窄幅 1/3 必须立即生效（宽度占比约 33%）", heroThird.widthFraction <= 0.38f)

        // 3. P0-5：拖到安全区外必须显式判定不可放置，绝不静默接受非法位置
        val invalidDrop = StudioCanvasHitTester.computeInsertionTarget(
            draggedBlockId = AnnualShareBlockId.AUDIT_SUMMARY,
            rawDesignX = 500f,
            rawDesignY = 10f, // 页眉区外
            page = baseLayout,
            resolvedOrder = order,
        )
        assertNotNull(invalidDrop)
        assertFalse("拖出内容安全区必须返回 isValid=false", invalidDrop!!.isValid)
        assertNotNull("不可放置必须给出明确原因提示", invalidDrop.invalidReason)

        // 4. P1：所有模块支持扩大比例范围，不支持的极小比例给出明确约束原因
        val heroChoices = AnnualShareStudioReducer.availableSpanChoices(
            blockId = AnnualShareBlockId.HERO_SUMMARY,
            format = AnnualShareCardFormat.STORY_9_16,
            activeBlocks = order,
            hasExplicitOverride = false,
        )
        assertTrue(AnnualShareCardLayoutEngine.BlockSpan.THIRD in heroChoices)
        assertTrue(AnnualShareCardLayoutEngine.BlockSpan.HALF in heroChoices)
        assertTrue(AnnualShareCardLayoutEngine.BlockSpan.WIDE in heroChoices)
        assertTrue(AnnualShareCardLayoutEngine.BlockSpan.FULL in heroChoices)
        assertFalse("不再暴露模糊名称「自动」作为主尺寸档位", AnnualShareCardLayoutEngine.BlockSpan.AUTO in heroChoices)
        assertNotNull(
            "365 热力矩阵窄于半幅时必须返回明确约束原因",
            AnnualShareCardLayoutEngine.widthConstraintReason(AnnualShareBlockId.HEATMAP_365, 1f / 3f),
        )
    }

    @Test
    fun round52_locksRowTopologyOnResize_supportsFullRowTailEdge_leftEdgeAnchorsRight_sideDockAndCrossPageDrop() {
        val snapshot = sampleSnapshot(16)
        val blocks = setOf(
            AnnualShareBlockId.HERO_SUMMARY,
            AnnualShareBlockId.MONTHLY_WAVEFORM,
            AnnualShareBlockId.AUDIT_SUMMARY,
            AnnualShareBlockId.POINTS_JOURNEY,
            AnnualShareBlockId.MILESTONES,
            AnnualShareBlockId.DOMAIN_VINYL,
        )
        val order = listOf(
            AnnualShareBlockId.HERO_SUMMARY,
            AnnualShareBlockId.MONTHLY_WAVEFORM,
            AnnualShareBlockId.AUDIT_SUMMARY,
            AnnualShareBlockId.POINTS_JOURNEY,
            AnnualShareBlockId.MILESTONES,
            AnnualShareBlockId.DOMAIN_VINYL,
        )
        val baseSnap = ShareStudioConfigSnapshot(
            selectedBlocks = blocks,
            blockOrder = order,
            blockSpanOverrides = emptyMap(),
            layoutPreset = AnnualShareCardLayoutEngine.LayoutPreset.EDITORIAL,
            workWallConfig = AnnualWorkWallEngine.WallConfig(),
        )
        fun layoutFor(snap: ShareStudioConfigSnapshot, fmt: AnnualShareCardFormat = AnnualShareCardFormat.STORY_9_16) =
            AnnualShareCardLayoutEngine.layout(
                snapshot,
                AnnualShareOptions(
                    format = fmt,
                    selectedBlocks = snap.selectedBlocks,
                    blockOrder = snap.blockOrder,
                    blockSpanOverrides = snap.blockSpanOverrides,
                    layoutPreset = snap.layoutPreset,
                    workWallConfig = snap.workWallConfig,
                    layoutProportions = snap.layoutProportions,
                ),
            )

        // Issue 1：非通栏模块来回调整比例时，行拓扑被严格锁定，绝不在「单独一行 ↔ 与其他模块合并行」间来回跳变
        val initSpec = layoutFor(baseSnap)
        val initRows = AnnualShareCardLayoutEngine.extractAllRowGroups(initSpec)
        val initWidths = initSpec.pages.flatMap { it.blocks }.associate { it.blockId to it.widthFraction }
        var curSnap = AnnualShareStudioReducer.applyBlockSpan(
            snapshot = baseSnap,
            blockId = AnnualShareBlockId.HERO_SUMMARY,
            span = AnnualShareCardLayoutEngine.BlockSpan.THIRD,
            currentRows = initRows,
            currentWidths = initWidths,
        )
        val specAfterThird = layoutFor(curSnap)
        val heroThirdRow = specAfterThird.pages.first().blocks.filter {
            it.rowId == specAfterThird.pages.first().blocks.first { b -> b.blockId == AnnualShareBlockId.HERO_SUMMARY }.rowId
        }
        assertEquals("HERO 缩为 1/3 后应保持独立一行，不应把下行的波形模块强行拉上同行", 1, heroThirdRow.size)

        // 来回从 1/3 -> 2/3 -> 1/2 连续缩放，始终保持独立一行零跳行
        for (targetW in listOf(0.66f, 0.48f, 0.36f, 0.72f)) {
            val sp = layoutFor(curSnap)
            val rightEdge = sp.pages.first().dividers.first {
                it.ownerBlockId == AnnualShareBlockId.HERO_SUMMARY &&
                    it.role == AnnualShareCardLayoutEngine.EdgeRole.SOLO_RIGHT_EDGE
            }
            curSnap = AnnualShareStudioReducer.applyDividerRatio(
                snapshot = curSnap,
                divider = rightEdge,
                ratio = targetW,
                currentRows = AnnualShareCardLayoutEngine.extractAllRowGroups(sp),
                currentWidths = sp.pages.flatMap { it.blocks }.associate { it.blockId to it.widthFraction },
            )
            val afterSp = layoutFor(curSnap)
            val hBlk = afterSp.pages.first().blocks.first { it.blockId == AnnualShareBlockId.HERO_SUMMARY }
            val sameRowCnt = afterSp.pages.first().blocks.count { it.rowId == hBlk.rowId }
            assertEquals("比例 $targetW 下不得发生独行↔合并行跳变", 1, sameRowCnt)
            assertEquals("宽度应精确响应", targetW, hBlk.widthFraction, 0.03f)
        }

        // Issue 6：拖动独行模块左边缘，右边缘必须严格锚定不动，仅左边缘向内移动！
        val fullHeroSnap = AnnualShareStudioReducer.applyBlockSpan(
            snapshot = curSnap,
            blockId = AnnualShareBlockId.HERO_SUMMARY,
            span = AnnualShareCardLayoutEngine.BlockSpan.FULL,
            currentRows = AnnualShareCardLayoutEngine.extractAllRowGroups(layoutFor(curSnap)),
            currentWidths = layoutFor(curSnap).pages.flatMap { it.blocks }.associate { it.blockId to it.widthFraction },
        )
        val fullHeroSpec = layoutFor(fullHeroSnap)
        val heroFullBefore = fullHeroSpec.pages.first().blocks.first { it.blockId == AnnualShareBlockId.HERO_SUMMARY }
        val leftEdge = fullHeroSpec.pages.first().dividers.first {
            it.ownerBlockId == AnnualShareBlockId.HERO_SUMMARY &&
                it.role == AnnualShareCardLayoutEngine.EdgeRole.SOLO_LEFT_EDGE
        }
        val shrunkFromLeftSnap = AnnualShareStudioReducer.applyDividerRatio(
            snapshot = fullHeroSnap,
            divider = leftEdge,
            ratio = 0.55f,
            currentRows = AnnualShareCardLayoutEngine.extractAllRowGroups(fullHeroSpec),
            currentWidths = fullHeroSpec.pages.flatMap { it.blocks }.associate { it.blockId to it.widthFraction },
        )
        val heroAfterLeftDrag = layoutFor(shrunkFromLeftSnap).pages.first().blocks.first { it.blockId == AnnualShareBlockId.HERO_SUMMARY }
        assertEquals("拖动左边缘时右边缘必须严格锚定不动", heroFullBefore.rect.right, heroAfterLeftDrag.rect.right, 2.0f)
        assertTrue("拖动左边缘必须使左边缘向右内收", heroAfterLeftDrag.rect.left > heroFullBefore.rect.left + 200f)

        // Issue 2：两个非通栏模块占满一行 100% 时，最右侧模块依然必须提供 ROW_TAIL_RIGHT_EDGE 并可直接缩窄
        val pairPage = initSpec.pages.first { p ->
            p.blocks.any { it.blockId == AnnualShareBlockId.AUDIT_SUMMARY } &&
                p.blocks.any { it.blockId == AnnualShareBlockId.POINTS_JOURNEY }
        }
        val tailEdge = pairPage.dividers.firstOrNull {
            it.ownerBlockId == AnnualShareBlockId.POINTS_JOURNEY &&
                it.role == AnnualShareCardLayoutEngine.EdgeRole.ROW_TAIL_RIGHT_EDGE
        }
        assertNotNull("满行最右侧非通栏模块必须提供可拖动的 ROW_TAIL_RIGHT_EDGE", tailEdge)
        val tailBefore = pairPage.blocks.first { it.blockId == AnnualShareBlockId.POINTS_JOURNEY }
        val tailShrunkSnap = AnnualShareStudioReducer.applyDividerRatio(
            snapshot = baseSnap,
            divider = tailEdge!!,
            ratio = 0.34f,
            currentRows = initRows,
            currentWidths = initWidths,
        )
        val tailAfterSpec = layoutFor(tailShrunkSnap)
        val tailAfter = tailAfterSpec.pages.flatMap { it.blocks }.first { it.blockId == AnnualShareBlockId.POINTS_JOURNEY }
        assertTrue("满行末列拖右缘缩窄后宽度必须明显缩小", tailAfter.rect.width < tailBefore.rect.width - 40f)

        // Issue 3 & Issue 7：将波形模块拖至非通栏核心数字右侧空白区，必须识别为 DOCK_RIGHT 并真正并排落位
        val heroHalfSnap = AnnualShareStudioReducer.applyBlockSpan(
            snapshot = baseSnap,
            blockId = AnnualShareBlockId.HERO_SUMMARY,
            span = AnnualShareCardLayoutEngine.BlockSpan.THIRD,
            currentRows = initRows,
            currentWidths = initWidths,
        )
        val heroHalfSpec = layoutFor(heroHalfSnap)
        val p0 = heroHalfSpec.pages.first()
        val heroBlk = p0.blocks.first { it.blockId == AnnualShareBlockId.HERO_SUMMARY }
        val rightEmptyX = heroBlk.rect.right + 160f
        val heroMidY = (heroBlk.rect.top + heroBlk.rect.bottom) * 0.5f
        val sideTarget = StudioCanvasHitTester.computeInsertionTarget(
            draggedBlockId = AnnualShareBlockId.MONTHLY_WAVEFORM,
            rawDesignX = rightEmptyX,
            rawDesignY = heroMidY,
            page = p0,
            resolvedOrder = heroHalfSpec.resolvedBlocks,
        )
        assertNotNull(sideTarget)
        assertTrue("拖入非通栏模块右侧空白区必须合法", sideTarget!!.isValid)
        assertEquals("拖入非通栏模块右侧空白区必须识别为并排右侧吸附 DOCK_RIGHT", DropPlacementKind.DOCK_RIGHT, sideTarget.placementKind)
        val dockedSnap = AnnualShareStudioReducer.applyDropTarget(
            snapshot = heroHalfSnap,
            target = sideTarget,
            currentRows = AnnualShareCardLayoutEngine.extractAllRowGroups(heroHalfSpec),
            currentWidths = heroHalfSpec.pages.flatMap { it.blocks }.associate { it.blockId to it.widthFraction },
        )
        val dockedPage = layoutFor(dockedSnap).pages.first()
        val dockedHero = dockedPage.blocks.first { it.blockId == AnnualShareBlockId.HERO_SUMMARY }
        val dockedWave = dockedPage.blocks.first { it.blockId == AnnualShareBlockId.MONTHLY_WAVEFORM }
        assertEquals("松手后波形模块必须与核心数字并排同一行", dockedHero.rowId, dockedWave.rowId)
        assertTrue("波形模块必须在核心数字右侧", dockedWave.rect.left > dockedHero.rect.right)

        // Issue 4 & Issue 5：跨页拖拽与跨页前移/后移能够准确把模块移至目标页并定位新页码
        val multiPageSpec = layoutFor(baseSnap, AnnualShareCardFormat.SQUARE_1_1)
        assertTrue("1:1 多模块应拆分为至少 2 页以验证跨页移动", multiPageSpec.pages.size >= 2)
        val firstOnPage0 = multiPageSpec.pages[0].blocks.first().blockId
        val anchorOnPage1 = multiPageSpec.pages[1].blocks.first()
        val crossPageTarget = StudioCanvasHitTester.computeInsertionTarget(
            draggedBlockId = firstOnPage0,
            rawDesignX = (anchorOnPage1.rect.left + anchorOnPage1.rect.right) * 0.5f,
            rawDesignY = anchorOnPage1.rect.bottom - 6f,
            page = multiPageSpec.pages[1],
            resolvedOrder = multiPageSpec.resolvedBlocks,
        )
        assertNotNull(crossPageTarget)
        assertTrue(crossPageTarget!!.isValid)
        assertEquals(1, crossPageTarget.targetPageIndex)
        val afterCrossDrop = AnnualShareStudioReducer.applyDropTarget(
            snapshot = baseSnap,
            target = crossPageTarget,
            currentRows = AnnualShareCardLayoutEngine.extractAllRowGroups(multiPageSpec),
            currentWidths = multiPageSpec.pages.flatMap { it.blocks }.associate { it.blockId to it.widthFraction },
        )
        val afterCrossSpec = layoutFor(afterCrossDrop, AnnualShareCardFormat.SQUARE_1_1)
        val newPageOfMoved = afterCrossSpec.pages.indexOfFirst { p -> p.blocks.any { it.blockId == firstOnPage0 } }
        assertTrue("跨页拖拽松手后，模块必须落位到目标页 (>=1)", newPageOfMoved >= 1)
    }

    @Test
    fun round6_dragTransaction_freezesPagination_supportsGlobalRowSplit_unifiesCandidateGeometry_andShowsAll16CuratedWorks() {
        val snapshot = sampleSnapshot(16)
        val blocks = setOf(
            AnnualShareBlockId.HERO_SUMMARY,
            AnnualShareBlockId.MONTHLY_WAVEFORM,
            AnnualShareBlockId.HEATMAP_365,
            AnnualShareBlockId.FOUR_SEASONS,
            AnnualShareBlockId.FEATURED_WORKS,
            AnnualShareBlockId.WORK_WALL,
            AnnualShareBlockId.MILESTONES,
            AnnualShareBlockId.POINTS_JOURNEY,
        )
        val baseSnap = ShareStudioConfigSnapshot(
            selectedBlocks = blocks,
            blockOrder = emptyList(),
            blockSpanOverrides = emptyMap(),
            layoutPreset = AnnualShareCardLayoutEngine.LayoutPreset.EDITORIAL,
            workWallConfig = AnnualWorkWallEngine.WallConfig(mode = AnnualWorkWallEngine.WallMode.CURATED),
        )
        val baseOpts = AnnualShareOptions(
            format = AnnualShareCardFormat.STORY_9_16,
            selectedBlocks = baseSnap.selectedBlocks,
            layoutPreset = baseSnap.layoutPreset,
            workWallConfig = baseSnap.workWallConfig,
        )
        val committedSpec = AnnualShareCardLayoutEngine.layout(snapshot, baseOpts)
        assertTrue("9:16 8 模块应分页为 >= 2 页", committedSpec.pages.size >= 2)
        val frozenPageCount = committedSpec.pages.size

        // 1. Stage A：启动 DragTransaction（从第 2 页拿起 FEATURED_WORKS）
        val srcPage = committedSpec.pages.first { p -> p.blocks.any { it.blockId == AnnualShareBlockId.FEATURED_WORKS } }
        var tx = DragTransactionEngine.begin(
            transactionId = 101L,
            sourceModuleId = AnnualShareBlockId.FEATURED_WORKS,
            sourcePage = srcPage,
            committedSnapshot = baseSnap,
            committedSpec = committedSpec,
        )!!
        assertEquals(srcPage.pageKey, tx.sourcePageKey)
        assertEquals(srcPage.pageKey, tx.activePreviewPageKey)
        assertEquals(frozenPageCount, tx.committedPageCount)

        // 2. 跨页切换到第 1 页（使用稳定 PageKey，正式分页总数绝对不变）
        if (tx.activePreviewPageIndex > 0) {
            tx = DragTransactionEngine.switchPreviewPage(tx, -1)
        }
        assertEquals(0, tx.activePreviewPageIndex)
        assertEquals(committedSpec.pages[0].pageKey, tx.activePreviewPageKey)
        assertEquals("拖动中正式分页总数必须冻结", frozenPageCount, tx.committedPageCount)

        // 3. Stage B：在第 1 页悬停在核心数字下方 -> 生成冻结页数的候选单页布局与统一候选矩形
        val heroOnP0 = committedSpec.pages[0].blocks.first { it.blockId == AnnualShareBlockId.HERO_SUMMARY }
        val evalValid = DragTransactionEngine.evaluatePointer(
            tx = tx,
            rawDesignX = (heroOnP0.rect.left + heroOnP0.rect.right) * 0.5f,
            rawDesignY = heroOnP0.rect.bottom - 12f,
            snapshot = snapshot,
            baseOptions = baseOpts,
            maxCols = 3,
        )
        assertEquals(DragStatus.VALID_TARGET, evalValid.dragStatus)
        assertNotNull("合法目标必须生成候选单页布局", evalValid.candidatePageLayout)
        assertNotNull("合法目标必须生成统一候选矩形供浮层与目标框共用", evalValid.candidateBlockRect)
        assertEquals(
            "拖动预览中页面总数必须严格保持冻结值，严禁 3/3 跳变 2/2",
            frozenPageCount,
            evalValid.candidatePageLayout!!.pageCount,
        )
        assertEquals(0, evalValid.candidatePageLayout!!.pageIndex)
        val candWidthFromGeo = AnnualShareCardLayoutEngine.ModuleLayoutGeometry.widthFractionOf(
            evalValid.candidateBlockRect!!,
            evalValid.candidatePageLayout!!,
        )
        assertEquals(evalValid.candidateWidthFraction!!, candWidthFromGeo, 0.02f)

        // 4. 非法落位（拖出顶部安全区）-> commit() 返回 null，已提交快照无损回滚
        val evalInvalid = DragTransactionEngine.evaluatePointer(
            tx = evalValid,
            rawDesignX = 500f,
            rawDesignY = 8f,
            snapshot = snapshot,
            baseOptions = baseOpts,
            maxCols = 3,
        )
        assertEquals(DragStatus.INVALID_TARGET, evalInvalid.dragStatus)
        assertNull("非法落位松手必须拒绝提交并回滚", DragTransactionEngine.commit(evalInvalid))
        assertEquals("回滚后正式快照必须 100% 保持原样", baseSnap, evalInvalid.committedSnapshot)

        // 5. Stage B 全局并排拆行求解：在包含 [MONTHLY_WAVEFORM, HEATMAP_365] 的满行上，
        // 将 FEATURED_WORKS 拖到 MONTHLY_WAVEFORM 右侧，必须允许并排并自动把 HEATMAP_365 拆到相邻行，而不再报错拒绝！
        val fullRowBlocks = setOf(
            AnnualShareBlockId.HERO_SUMMARY,
            AnnualShareBlockId.MONTHLY_WAVEFORM,
            AnnualShareBlockId.HEATMAP_365,
            AnnualShareBlockId.FEATURED_WORKS,
        )
        val fullRowExplicit = listOf(
            listOf(AnnualShareBlockId.HERO_SUMMARY),
            listOf(AnnualShareBlockId.MONTHLY_WAVEFORM, AnnualShareBlockId.HEATMAP_365),
            listOf(AnnualShareBlockId.FEATURED_WORKS),
        )
        val fullRowSnap = ShareStudioConfigSnapshot(
            selectedBlocks = fullRowBlocks,
            blockOrder = fullRowExplicit.flatten(),
            blockSpanOverrides = emptyMap(),
            layoutPreset = AnnualShareCardLayoutEngine.LayoutPreset.EDITORIAL,
            workWallConfig = AnnualWorkWallEngine.WallConfig(),
            layoutProportions = AnnualShareCardLayoutEngine.LayoutProportions(
                moduleWidthFractions = mapOf(
                    AnnualShareBlockId.MONTHLY_WAVEFORM to 0.48f,
                    AnnualShareBlockId.HEATMAP_365 to 0.52f,
                    AnnualShareBlockId.FEATURED_WORKS to 0.87f,
                ),
                explicitRows = fullRowExplicit,
            ),
        )
        val fullRowOpts = baseOpts.copy(
            selectedBlocks = fullRowSnap.selectedBlocks,
            blockOrder = fullRowSnap.blockOrder,
            layoutProportions = fullRowSnap.layoutProportions,
        )
        val fullRowSpec = AnnualShareCardLayoutEngine.layout(snapshot, fullRowOpts)
        val p0Full = fullRowSpec.pages.first()
        val waveBlk = p0Full.blocks.first { it.blockId == AnnualShareBlockId.MONTHLY_WAVEFORM }
        val splitTarget = StudioCanvasHitTester.computeInsertionTarget(
            draggedBlockId = AnnualShareBlockId.FEATURED_WORKS,
            rawDesignX = waveBlk.rect.right - 20f,
            rawDesignY = (waveBlk.rect.top + waveBlk.rect.bottom) * 0.5f,
            page = p0Full,
            resolvedOrder = fullRowSpec.resolvedBlocks,
            maxCols = 3,
        )
        assertNotNull(splitTarget)
        assertTrue("全局拆行求解应允许与左块并排，不再被旧行空间锁死", splitTarget!!.isValid)
        assertTrue("应标记需要拆分原行", splitTarget.requiresRowSplit)
        assertEquals(DropPlacementKind.DOCK_RIGHT, splitTarget.placementKind)
        val afterSplitSnap = AnnualShareStudioReducer.applyDropTarget(
            snapshot = fullRowSnap,
            target = splitTarget,
            currentRows = fullRowExplicit,
            currentWidths = p0Full.blocks.associate { it.blockId to it.widthFraction },
        )
        val rowsAfterSplit = afterSplitSnap.layoutProportions.explicitRows
        assertTrue(
            "拆分后 MONTHLY_WAVEFORM 与 FEATURED_WORKS 应并排同行",
            rowsAfterSplit.any { it == listOf(AnnualShareBlockId.MONTHLY_WAVEFORM, AnnualShareBlockId.FEATURED_WORKS) },
        )
        assertTrue(
            "被挤开的 HEATMAP_365 应完整保留在独立相邻行中",
            rowsAfterSplit.any { AnnualShareBlockId.HEATMAP_365 in it },
        )

        // 6. Stage C（R6-09）：16 部真实作品在默认 CURATED 模式下，9:16 宽容器中必须全部 16 张完整展示（0 折叠），绝不再出现 10 张 +「+6 部更多作品」
        val curatedPlan916 = AnnualWorkWallEngine.planWall(
            works = snapshot.works.worksWall,
            config = AnnualWorkWallEngine.WallConfig(
                theme = AnnualWorkWallEngine.WallTheme.ARCHIVE,
                mode = AnnualWorkWallEngine.WallMode.CURATED,
                isSquare = false,
            ),
            contentLeftPx = 90f,
            contentTopPx = 120f,
            contentWidthPx = 888f,
            contentHeightPx = 680f,
        )
        assertEquals(1, curatedPlan916.size)
        assertEquals("9:16 混排作品墙在足够空间内必须展示全部 16 张真实封面", 16, curatedPlan916.first().cells.size)
        assertEquals("不得折叠为 +6 部更多作品", 0, curatedPlan916.first().overflowCount)

        // 7. 分项性能采样（候选布局单页求解 / 全量分页计算 / 提交布局），供 Round 6 性能报告独立核验
        val iters = 60
        // 预热
        repeat(10) {
            AnnualShareCardLayoutEngine.layout(snapshot, baseOpts)
            DragTransactionEngine.evaluatePointer(tx, 540f, heroOnP0.rect.bottom - 12f, snapshot, baseOpts, 3)
        }
        val tCand0 = System.nanoTime()
        repeat(iters) { i ->
            val y = if (i % 2 == 0) heroOnP0.rect.bottom - 12f else heroOnP0.rect.top + 12f
            DragTransactionEngine.evaluatePointer(tx, 540f, y, snapshot, baseOpts, 3)
        }
        val candAvgMs = (System.nanoTime() - tCand0) / 1_000_000.0 / iters

        val tPage0 = System.nanoTime()
        repeat(iters) {
            AnnualShareCardLayoutEngine.layout(snapshot, baseOpts)
        }
        val pageAvgMs = (System.nanoTime() - tPage0) / 1_000_000.0 / iters

        val tCommit0 = System.nanoTime()
        repeat(iters) {
            val committed = DragTransactionEngine.commit(evalValid)!!
            AnnualShareCardLayoutEngine.layout(
                snapshot,
                baseOpts.copy(
                    blockOrder = committed.blockOrder,
                    blockSpanOverrides = committed.blockSpanOverrides,
                    layoutProportions = committed.layoutProportions,
                ),
            )
        }
        val commitAvgMs = (System.nanoTime() - tCommit0) / 1_000_000.0 / iters
        println(
            "ROUND6_BENCH_MS candidate_eval=${"%.3f".format(candAvgMs)} " +
                "pagination=${"%.3f".format(pageAvgMs)} commit_layout=${"%.3f".format(commitAvgMs)}",
        )
        assertTrue("候选布局平均耗时应 < 25ms, 实际=${candAvgMs}ms", candAvgMs < 25.0)
        assertTrue("分页计算平均耗时应 < 40ms, 实际=${pageAvgMs}ms", pageAvgMs < 40.0)
        assertTrue("提交布局平均耗时应 < 40ms, 实际=${commitAvgMs}ms", commitAvgMs < 40.0)
    }

    @Test
    fun round6Hotfix_multiColFlushRightNoShrink_stableGap_narrowWallZeroClip_andCenterTapSafe() {
        val snapshot = sampleSnapshot(workCount = 16)
        val allBlocks = listOf(
            AnnualShareBlockId.HERO_SUMMARY,
            AnnualShareBlockId.MONTHLY_WAVEFORM,
            AnnualShareBlockId.HEATMAP_365,
            AnnualShareBlockId.FOUR_SEASONS,
            AnnualShareBlockId.DOMAIN_VINYL,
            AnnualShareBlockId.FEATURED_WORKS,
            AnnualShareBlockId.AUDIT_SUMMARY,
            AnnualShareBlockId.MILESTONES,
            AnnualShareBlockId.WORK_WALL,
        )
        val explicitRows = listOf(
            listOf(AnnualShareBlockId.HERO_SUMMARY),
            listOf(AnnualShareBlockId.MONTHLY_WAVEFORM, AnnualShareBlockId.HEATMAP_365),
            listOf(AnnualShareBlockId.FOUR_SEASONS, AnnualShareBlockId.DOMAIN_VINYL),
            listOf(AnnualShareBlockId.FEATURED_WORKS),
            listOf(AnnualShareBlockId.AUDIT_SUMMARY),
            listOf(AnnualShareBlockId.MILESTONES, AnnualShareBlockId.WORK_WALL),
        )
        var snap = ShareStudioConfigSnapshot(
            selectedBlocks = allBlocks.toSet(),
            blockOrder = allBlocks,
            blockSpanOverrides = emptyMap(),
            layoutPreset = AnnualShareCardLayoutEngine.LayoutPreset.EDITORIAL,
            workWallConfig = AnnualWorkWallEngine.WallConfig(mode = AnnualWorkWallEngine.WallMode.CURATED),
            layoutProportions = AnnualShareCardLayoutEngine.LayoutProportions(
                explicitRows = explicitRows,
            ),
        ).normalized()

        fun layoutOf(s: ShareStudioConfigSnapshot) = AnnualShareCardLayoutEngine.layout(
            snapshot = snapshot,
            options = AnnualShareOptions(
                format = AnnualShareCardFormat.STORY_9_16,
                selectedBlocks = s.selectedBlocks,
                blockOrder = s.blockOrder,
                blockSpanOverrides = s.blockSpanOverrides,
                layoutPreset = s.layoutPreset,
                workWallConfig = s.workWallConfig,
                layoutProportions = s.layoutProportions,
            ),
        )

        // 1. 连续 5 次来回拖动 MILESTONES | WORK_WALL 共享分隔边（跨越 0.42 与 0.60 阈值）：
        //    a) 总页数绝不跳变；b) 行右边缘始终严格贴齐 designWidth - margin（零复利缩水）！
        val initialSpec = layoutOf(snap)
        val initialPageCount = initialSpec.pages.size
        val testRatios = listOf(0.38f, 0.45f, 0.58f, 0.63f, 0.42f)
        for (r in testRatios) {
            val curSpec = layoutOf(snap)
            val wallPage = curSpec.pages.first { p -> p.blocks.any { it.blockId == AnnualShareBlockId.WORK_WALL } }
            val sharedDiv = wallPage.dividers.first {
                it.role == AnnualShareCardLayoutEngine.EdgeRole.SHARED_BETWEEN_BLOCKS &&
                    it.axis == AnnualShareCardLayoutEngine.DividerAxis.VERTICAL &&
                    AnnualShareBlockId.MILESTONES in it.firstBlocks &&
                    AnnualShareBlockId.WORK_WALL in it.secondBlocks
            }
            val curRows = AnnualShareCardLayoutEngine.extractAllRowGroups(curSpec)
            val curWidths = curSpec.pages.flatMap { it.blocks }.associate { it.blockId to it.widthFraction }
            snap = AnnualShareStudioReducer.applyDividerRatio(
                snapshot = snap,
                divider = sharedDiv,
                ratio = r,
                currentRows = curRows,
                currentWidths = curWidths,
            )
            val nextSpec = layoutOf(snap)
            assertEquals("跨越 42%/60% 阈值调宽时总页数严禁跳变", initialPageCount, nextSpec.pages.size)
            val updatedPage = nextSpec.pages.first { p -> p.blocks.any { it.blockId == AnnualShareBlockId.WORK_WALL } }
            val wallBlk = updatedPage.blocks.first { it.blockId == AnnualShareBlockId.WORK_WALL }
            val expectedRight = updatedPage.designWidth - updatedPage.margin
            assertEquals(
                "连续第 r=$r 调共享分隔边后行右缘必须像素级贴齐 $expectedRight",
                expectedRight,
                wallBlk.rect.right,
                1.0f,
            )
        }

        // 2. 先将多列尾列右边缘缩窄再拉到最右（maxRatio）：必须 100% 恢复全行右对齐！
        run {
            val curSpec = layoutOf(snap)
            val wallPage = curSpec.pages.first { p -> p.blocks.any { it.blockId == AnnualShareBlockId.WORK_WALL } }
            val tailDiv = wallPage.dividers.first {
                it.role == AnnualShareCardLayoutEngine.EdgeRole.ROW_TAIL_RIGHT_EDGE &&
                    it.ownerBlockId == AnnualShareBlockId.WORK_WALL
            }
            val curRows = AnnualShareCardLayoutEngine.extractAllRowGroups(curSpec)
            val curWidths = curSpec.pages.flatMap { it.blocks }.associate { it.blockId to it.widthFraction }
            // 先缩窄到 minRatio
            val shrunkSnap = AnnualShareStudioReducer.applyDividerRatio(
                snapshot = snap,
                divider = tailDiv,
                ratio = tailDiv.minRatio,
                currentRows = curRows,
                currentWidths = curWidths,
            )
            val shrunkSpec = layoutOf(shrunkSnap)
            val shrunkPage = shrunkSpec.pages.first { p -> p.blocks.any { it.blockId == AnnualShareBlockId.WORK_WALL } }
            val shrunkTailDiv = shrunkPage.dividers.first {
                it.role == AnnualShareCardLayoutEngine.EdgeRole.ROW_TAIL_RIGHT_EDGE &&
                    it.ownerBlockId == AnnualShareBlockId.WORK_WALL
            }
            // 再拉到最右（maxRatio）
            val fullSnap = AnnualShareStudioReducer.applyDividerRatio(
                snapshot = shrunkSnap,
                divider = shrunkTailDiv,
                ratio = shrunkTailDiv.maxRatio,
                currentRows = AnnualShareCardLayoutEngine.extractAllRowGroups(shrunkSpec),
                currentWidths = shrunkSpec.pages.flatMap { it.blocks }.associate { it.blockId to it.widthFraction },
            )
            val fullSpec = layoutOf(fullSnap)
            val fullPage = fullSpec.pages.first { p -> p.blocks.any { it.blockId == AnnualShareBlockId.WORK_WALL } }
            val fullWallBlk = fullPage.blocks.first { it.blockId == AnnualShareBlockId.WORK_WALL }
            val expectedRight = fullPage.designWidth - fullPage.margin
            assertEquals("多列尾列拉至最右必须完全贴齐整行右侧", expectedRight, fullWallBlk.rect.right, 1.0f)
        }

        // 3. 行间隙稳定性验证：无论如何调宽，相邻行间距不得暴涨超过 baseGap + 4px（9:16 baseGap = 28px -> <= 32.5px）
        run {
            val checkSpec = layoutOf(snap)
            for (page in checkSpec.pages) {
                val rowBands = page.blocks.groupBy { it.rowId }.values
                    .map { grp -> grp.minOf { it.rect.top } to grp.maxOf { it.rect.bottom } }
                    .sortedBy { it.first }
                for (i in 1 until rowBands.size) {
                    val gap = rowBands[i].first - rowBands[i - 1].second
                    assertTrue("行间隙应保持克制(<=32.5f)，实际=$gap", gap <= 32.5f)
                }
            }
        }

        // 4. 窄列作品墙零右缘/下缘裁切（3 套主题 × 16 作品 × 极窄 210px 容器）
        for (theme in AnnualWorkWallEngine.WallTheme.entries) {
            val plans = AnnualWorkWallEngine.planWall(
                works = snapshot.works.worksWall,
                config = AnnualWorkWallEngine.WallConfig(theme = theme, mode = AnnualWorkWallEngine.WallMode.CURATED),
                contentLeftPx = 24f,
                contentTopPx = 58f,
                contentWidthPx = 210f,
                contentHeightPx = 320f,
            )
            val p = plans.first()
            assertTrue("窄列 $theme 应产出有效封面", p.cells.isNotEmpty())
            for (c in p.cells) {
                assertTrue("窄列 $theme 左缘不得越界: ${c.leftPx}", c.leftPx >= 24f - 0.5f)
                assertTrue("窄列 $theme 右缘不得越界裁切: ${c.rightPx} > ${24f + 210f}", c.rightPx <= 24f + 210f + 0.5f)
                assertTrue("窄列 $theme 下缘不得越界裁切: ${c.bottomPx} > ${58f + 320f}", c.bottomPx <= 58f + 320f + 0.5f)
            }
        }

        // 5. 窄模块中心点击安全：即使选中了 1/3 窄模块，其中心点不得被 hitTestSharedDivider 吞噬
        run {
            val narrowSpec = layoutOf(snap)
            val wallPage = narrowSpec.pages.first { p -> p.blocks.any { it.blockId == AnnualShareBlockId.WORK_WALL } }
            val wallBlk = wallPage.blocks.first { it.blockId == AnnualShareBlockId.WORK_WALL }
            val cx = (wallBlk.rect.left + wallBlk.rect.right) * 0.5f
            val cy = (wallBlk.rect.top + wallBlk.rect.bottom) * 0.5f
            val hitDiv = StudioCanvasHitTester.hitTestSharedDivider(
                designX = cx,
                designY = cy,
                page = wallPage,
                selectedBlockId = wallBlk.blockId,
                hitSlopDesignPx = 100f,
            )
            assertNull("模块中心点击绝不得被调边热区吞噬，应保留给选中/取消选中", hitDiv)
            val hitBlk = StudioCanvasHitTester.hitTestBlock(cx, cy, wallPage)
            assertEquals(wallBlk.blockId, hitBlk?.blockId)
        }
    }

    @Test
    fun `explicitRows preserves full width for untouched solo half-preferred blocks after resizing another row`() {
        val snapshot = sampleSnapshot(workCount = 8)
        val blocks = listOf(
            AnnualShareBlockId.HERO_SUMMARY,
            AnnualShareBlockId.MONTHLY_WAVEFORM,
            AnnualShareBlockId.HEATMAP_365,
            AnnualShareBlockId.FOUR_SEASONS,
            AnnualShareBlockId.DOMAIN_VINYL,
            AnnualShareBlockId.AUDIT_SUMMARY,
            AnnualShareBlockId.MILESTONES,
            AnnualShareBlockId.POINTS_JOURNEY,
        )
        val baseSnap = ShareStudioConfigSnapshot(
            selectedBlocks = blocks.toSet(),
            blockOrder = blocks,
            blockSpanOverrides = emptyMap(),
            layoutPreset = AnnualShareCardLayoutEngine.LayoutPreset.EDITORIAL,
            workWallConfig = AnnualWorkWallEngine.WallConfig(),
        ).normalized()
        fun layoutOf(s: ShareStudioConfigSnapshot) = AnnualShareCardLayoutEngine.layout(
            snapshot = snapshot,
            options = AnnualShareOptions(
                format = AnnualShareCardFormat.STORY_9_16,
                selectedBlocks = s.selectedBlocks,
                blockOrder = s.blockOrder,
                blockSpanOverrides = s.blockSpanOverrides,
                layoutPreset = s.layoutPreset,
                workWallConfig = s.workWallConfig,
                layoutProportions = s.layoutProportions,
            ),
        )

        val initSpec = layoutOf(baseSnap)
        val initPoints = initSpec.pages.flatMap { it.blocks }.first { it.blockId == AnnualShareBlockId.POINTS_JOURNEY }
        assertTrue("初始孤儿独行积分流水应铺满全宽", initPoints.widthFraction >= 0.98f)

        val pageWithPair = initSpec.pages.first { p ->
            p.blocks.any { it.blockId == AnnualShareBlockId.AUDIT_SUMMARY } &&
                p.blocks.any { it.blockId == AnnualShareBlockId.MILESTONES }
        }
        val sharedDiv = pageWithPair.dividers.first {
            it.role == AnnualShareCardLayoutEngine.EdgeRole.SHARED_BETWEEN_BLOCKS &&
                AnnualShareBlockId.AUDIT_SUMMARY in it.firstBlocks &&
                AnnualShareBlockId.MILESTONES in it.secondBlocks
        }
        val resizedSnap = AnnualShareStudioReducer.applyDividerRatio(
            snapshot = baseSnap,
            divider = sharedDiv,
            ratio = 0.36f,
            currentRows = AnnualShareCardLayoutEngine.extractAllRowGroups(initSpec),
            currentWidths = initSpec.pages.flatMap { it.blocks }.associate { it.blockId to it.widthFraction },
        )
        val resizedSpec = layoutOf(resizedSnap)
        val afterPoints = resizedSpec.pages.flatMap { it.blocks }.first { it.blockId == AnnualShareBlockId.POINTS_JOURNEY }
        assertEquals(
            "调整上方并排行共享分隔边后，无关独行积分流水不得意外缩成半宽",
            initPoints.rect.width,
            afterPoints.rect.width,
            1.0f,
        )
        assertTrue("无关独行积分流水 widthFraction 应维持 1.0f", afterPoints.widthFraction >= 0.98f)
    }

    @Test
    fun `dense overview preset fits all 10 standard blocks on single 9x16 page with zero overlaps`() {
        val snapshot = sampleSnapshot(workCount = 16)
        val tenBlocks = listOf(
            AnnualShareBlockId.HERO_SUMMARY,
            AnnualShareBlockId.MONTHLY_WAVEFORM,
            AnnualShareBlockId.DOMAIN_VINYL,
            AnnualShareBlockId.HEATMAP_365,
            AnnualShareBlockId.FOUR_SEASONS,
            AnnualShareBlockId.AUDIT_SUMMARY,
            AnnualShareBlockId.POINTS_JOURNEY,
            AnnualShareBlockId.MILESTONES,
            AnnualShareBlockId.FEATURED_WORKS,
            AnnualShareBlockId.WORK_WALL,
        )
        val spec = AnnualShareCardLayoutEngine.layout(
            snapshot = snapshot,
            options = AnnualShareOptions(
                format = AnnualShareCardFormat.STORY_9_16,
                selectedBlocks = tenBlocks.toSet(),
                blockOrder = emptyList(),
                layoutPreset = AnnualShareCardLayoutEngine.LayoutPreset.DENSE_OVERVIEW,
                workWallConfig = AnnualWorkWallEngine.WallConfig(mode = AnnualWorkWallEngine.WallMode.CURATED),
            ),
        )
        assertEquals("全览密排应将 10 个核心模块稳定收纳于 1 页", 1, spec.pages.size)
        val page = spec.pages.first()
        assertEquals(10, page.blocks.size)
        val audit = AnnualShareCardLayoutEngine.auditPage(page)
        assertEquals("全览密排零重叠", 0, audit.overlapCount)
        assertEquals("全览密排零越界", 0, audit.outOfBoundsCount)
        assertTrue("全览密排应充分利用底部留白（bottomBlankRatio=${page.bottomBlankRatio}）", page.bottomBlankRatio < 0.12f)
    }

    @Test
    fun `unchecking sole page 2 block does not spill page 1 10-block dense explicit layout`() {
        val snapshot = sampleSnapshot(workCount = 16)
        val tenRows = listOf(
            listOf(AnnualShareBlockId.HERO_SUMMARY, AnnualShareBlockId.MONTHLY_WAVEFORM, AnnualShareBlockId.DOMAIN_VINYL),
            listOf(AnnualShareBlockId.HEATMAP_365, AnnualShareBlockId.FOUR_SEASONS),
            listOf(AnnualShareBlockId.AUDIT_SUMMARY, AnnualShareBlockId.POINTS_JOURNEY, AnnualShareBlockId.MILESTONES),
            listOf(AnnualShareBlockId.FEATURED_WORKS, AnnualShareBlockId.WORK_WALL),
            listOf(AnnualShareBlockId.ANNUAL_REJECTION_INSIGHTS),
        )
        val allEleven = tenRows.flatten()
        val withPage2 = ShareStudioConfigSnapshot(
            selectedBlocks = allEleven.toSet(),
            blockOrder = allEleven,
            blockSpanOverrides = emptyMap(),
            layoutPreset = AnnualShareCardLayoutEngine.LayoutPreset.EDITORIAL,
            workWallConfig = AnnualWorkWallEngine.WallConfig(mode = AnnualWorkWallEngine.WallMode.CURATED),
            layoutProportions = AnnualShareCardLayoutEngine.LayoutProportions(
                explicitRows = tenRows,
                pageBreakBeforeBlockIds = setOf(AnnualShareBlockId.ANNUAL_REJECTION_INSIGHTS),
            ),
        ).normalized()

        val toggledOff = AnnualShareStudioReducer.toggleBlockVisibility(
            snapshot = withPage2,
            resolvedActiveBlocks = allEleven,
            blockId = AnnualShareBlockId.ANNUAL_REJECTION_INSIGHTS,
        )
        assertFalse(
            "取消勾选后 explicitRows 应同步移除已隐藏模块",
            toggledOff.layoutProportions.explicitRows.flatten().contains(AnnualShareBlockId.ANNUAL_REJECTION_INSIGHTS),
        )
        val afterSpec = AnnualShareCardLayoutEngine.layout(
            snapshot = snapshot,
            options = AnnualShareOptions(
                format = AnnualShareCardFormat.STORY_9_16,
                selectedBlocks = toggledOff.selectedBlocks,
                blockOrder = toggledOff.blockOrder,
                blockSpanOverrides = toggledOff.blockSpanOverrides,
                layoutPreset = toggledOff.layoutPreset,
                workWallConfig = toggledOff.workWallConfig,
                layoutProportions = toggledOff.layoutProportions,
            ),
        )
        assertEquals("取消第 2 页唯一模块后，第 1 页 10 模块密排不得溢出拆页", 1, afterSpec.pages.size)
        assertEquals(10, afterSpec.pages.first().blocks.size)
    }

    @Test
    fun `toggleBlockVisibility appends newly enabled block to explicitRows so mid-resize never drops it`() {
        val base = ShareStudioConfigSnapshot(
            selectedBlocks = setOf(AnnualShareBlockId.HERO_SUMMARY, AnnualShareBlockId.AUDIT_SUMMARY),
            blockOrder = listOf(AnnualShareBlockId.HERO_SUMMARY, AnnualShareBlockId.AUDIT_SUMMARY),
            blockSpanOverrides = emptyMap(),
            layoutPreset = AnnualShareCardLayoutEngine.LayoutPreset.EDITORIAL,
            workWallConfig = AnnualWorkWallEngine.WallConfig(),
            layoutProportions = AnnualShareCardLayoutEngine.LayoutProportions(
                explicitRows = listOf(listOf(AnnualShareBlockId.HERO_SUMMARY, AnnualShareBlockId.AUDIT_SUMMARY)),
            ),
        ).normalized()

        val enabled = AnnualShareStudioReducer.toggleBlockVisibility(
            snapshot = base,
            resolvedActiveBlocks = listOf(AnnualShareBlockId.HERO_SUMMARY, AnnualShareBlockId.AUDIT_SUMMARY),
            blockId = AnnualShareBlockId.MILESTONES,
        )
        assertTrue(
            "新开启的模块应自动加入 explicitRows，避免拖拽调节分隔边时瞬间消失",
            enabled.layoutProportions.explicitRows.flatten().contains(AnnualShareBlockId.MILESTONES),
        )
    }

    @Test
    fun `draft codec round-trips full multi-format studio state cleanly`() {
        val snap916 = ShareStudioConfigSnapshot(
            selectedBlocks = setOf(AnnualShareBlockId.HERO_SUMMARY, AnnualShareBlockId.WORK_WALL, AnnualShareBlockId.AUDIT_SUMMARY),
            blockOrder = listOf(AnnualShareBlockId.HERO_SUMMARY, AnnualShareBlockId.AUDIT_SUMMARY, AnnualShareBlockId.WORK_WALL),
            blockSpanOverrides = mapOf(AnnualShareBlockId.AUDIT_SUMMARY to AnnualShareCardLayoutEngine.BlockSpan.THIRD),
            layoutPreset = AnnualShareCardLayoutEngine.LayoutPreset.DENSE_OVERVIEW,
            workWallConfig = AnnualWorkWallEngine.WallConfig(
                theme = AnnualWorkWallEngine.WallTheme.VINYL,
                mode = AnnualWorkWallEngine.WallMode.CURATED,
                excludedKeys = setOf("album|123=a;b,c"),
            ),
            layoutProportions = AnnualShareCardLayoutEngine.LayoutProportions(
                colSplitRatios = mapOf("hero_summary|audit_summary" to 0.42f),
                rowSplitRatios = mapOf("hero_summary+audit_summary||work_wall" to 0.38f),
                rowHeightFractions = mapOf("work_wall" to 0.45f),
                moduleWidthFractions = mapOf(AnnualShareBlockId.AUDIT_SUMMARY to 0.333f),
                explicitRows = listOf(
                    listOf(AnnualShareBlockId.HERO_SUMMARY, AnnualShareBlockId.AUDIT_SUMMARY),
                    listOf(AnnualShareBlockId.WORK_WALL),
                ),
                pageBreakBeforeBlockIds = setOf(AnnualShareBlockId.WORK_WALL),
            ),
        ).normalized()
        val original = ShareStudioPersistedDraft(
            activeFormat = AnnualShareCardFormat.STORY_9_16,
            activeTheme = AnnualShareTheme.SPECTRUM_CYAN,
            includeNickname = true,
            formatSnapshots = mapOf(AnnualShareCardFormat.STORY_9_16 to snap916),
        )
        val encoded = ShareStudioDraftCodec.encode(original)
        val decoded = ShareStudioDraftCodec.decode(encoded)
        assertNotNull(decoded)
        assertEquals(original.activeFormat, decoded!!.activeFormat)
        assertEquals(original.activeTheme, decoded.activeTheme)
        assertEquals(original.includeNickname, decoded.includeNickname)
        val dSnap = decoded.formatSnapshots[AnnualShareCardFormat.STORY_9_16]!!
        assertEquals(snap916.layoutPreset, dSnap.layoutPreset)
        assertEquals(snap916.selectedBlocks, dSnap.selectedBlocks)
        assertEquals(snap916.workWallConfig.theme, dSnap.workWallConfig.theme)
        assertEquals(snap916.workWallConfig.excludedKeys, dSnap.workWallConfig.excludedKeys)
        assertEquals(snap916.layoutProportions.explicitRows, dSnap.layoutProportions.explicitRows)
        assertEquals(snap916.layoutProportions.pageBreakBeforeBlockIds, dSnap.layoutProportions.pageBreakBeforeBlockIds)
        assertEquals(0.45f, dSnap.layoutProportions.rowHeightFractions["work_wall"]!!, 0.001f)
    }

    @Test
    fun `rejection insights supports narrow third width span`() {
        assertTrue(
            "已归档审核通知应支持 1/3 窄幅",
            AnnualShareCardLayoutEngine.BlockSpan.THIRD in AnnualShareCardLayoutEngine.interactiveSpansFor(
                AnnualShareBlockId.ANNUAL_REJECTION_INSIGHTS,
            ),
        )
    }

    @Test
    fun `round63 dense overview fits all 11 modules including rejection insights into one 9x16 page`() {
        val snapshot = sampleSnapshot(16)
        val all11 = AnnualShareBlockId.entries.toSet()
        val sampleRejection = AnnualRejectionInsights.InsightsSummary(
            year = 2026,
            zoneId = "Asia/Shanghai",
            coverageState = AnnualReportLifecycle.CoverageState.PARTIAL,
            contributionRejectedCount = 363,
            archivedNoticeCount = 372,
            totalArchivePoolSize = 372,
            categories = listOf(
                AnnualRejectionInsights.CategoryStat(
                    category = AnnualRejectionInsights.ReasonCategory.DUPLICATE_EXISTING,
                    count = 128,
                    sharePercent = 34.4f,
                    topRawReasons = emptyList(),
                    shareOfExplicitPercent = 42.5f,
                ),
                AnnualRejectionInsights.CategoryStat(
                    category = AnnualRejectionInsights.ReasonCategory.PROOF_SOURCE,
                    count = 59,
                    sharePercent = 15.9f,
                    topRawReasons = emptyList(),
                    shareOfExplicitPercent = 19.6f,
                ),
            ),
            topRawReasons = emptyList(),
            topSuggestion = "提交前先查重",
            coverageNotice = "本机样本",
        )
        val layoutSpec = AnnualShareCardLayoutEngine.layout(
            snapshot = snapshot,
            options = AnnualShareOptions(
                format = AnnualShareCardFormat.STORY_9_16,
                selectedBlocks = all11,
                blockOrder = emptyList(),
                layoutPreset = AnnualShareCardLayoutEngine.LayoutPreset.DENSE_OVERVIEW,
                workWallConfig = AnnualWorkWallEngine.WallConfig(mode = AnnualWorkWallEngine.WallMode.CURATED),
                rejectionInsights = sampleRejection,
            ),
        )
        assertEquals("全览密排在 9:16 下必须将全部 11 个模块装入单页 1/1", 1, layoutSpec.pages.size)
        val page = layoutSpec.pages.first()
        assertEquals(11, page.blocks.size)
        assertEquals(0, AnnualShareCardLayoutEngine.auditPage(page).overlapCount)
        val rejBlock = page.blocks.first { it.blockId == AnnualShareBlockId.ANNUAL_REJECTION_INSIGHTS }
        assertTrue(
            "已归档审核通知应位于通栏横向紧凑模式 (w >= 520, h < 360)",
            rejBlock.rect.width >= 520f && rejBlock.rect.height < 360f,
        )
    }

    @Test
    fun `round63 landscape 16x9 allows 3 explicit rows on single page`() {
        val snapshot = sampleSnapshot(16)
        val selected = setOf(
            AnnualShareBlockId.HERO_SUMMARY,
            AnnualShareBlockId.MONTHLY_WAVEFORM,
            AnnualShareBlockId.DOMAIN_VINYL,
            AnnualShareBlockId.HEATMAP_365,
            AnnualShareBlockId.FOUR_SEASONS,
            AnnualShareBlockId.AUDIT_SUMMARY,
            AnnualShareBlockId.POINTS_JOURNEY,
            AnnualShareBlockId.MILESTONES,
        )
        val rows = listOf(
            listOf(AnnualShareBlockId.HERO_SUMMARY, AnnualShareBlockId.MONTHLY_WAVEFORM, AnnualShareBlockId.DOMAIN_VINYL),
            listOf(AnnualShareBlockId.HEATMAP_365, AnnualShareBlockId.FOUR_SEASONS),
            listOf(AnnualShareBlockId.AUDIT_SUMMARY, AnnualShareBlockId.POINTS_JOURNEY, AnnualShareBlockId.MILESTONES),
        )
        val spec = AnnualShareCardLayoutEngine.layout(
            snapshot = snapshot,
            options = AnnualShareOptions(
                format = AnnualShareCardFormat.LANDSCAPE_16_9,
                selectedBlocks = selected,
                blockOrder = rows.flatten(),
                layoutPreset = AnnualShareCardLayoutEngine.LayoutPreset.EDITORIAL,
                layoutProportions = AnnualShareCardLayoutEngine.LayoutProportions(explicitRows = rows),
            ),
        )
        assertEquals("16:9 宽屏显式 3 行必须弹性留在单页内", 1, spec.pages.size)
        assertEquals(8, spec.pages.first().blocks.size)
        assertEquals(0, AnnualShareCardLayoutEngine.auditPage(spec.pages.first()).overlapCount)
    }

    @Test
    fun `round63 edge docking near right side of wide row docks instead of inserting new row`() {
        val snapshot = sampleSnapshot(16)
        val selected = setOf(
            AnnualShareBlockId.HERO_SUMMARY,
            AnnualShareBlockId.MONTHLY_WAVEFORM,
            AnnualShareBlockId.AUDIT_SUMMARY,
            AnnualShareBlockId.POINTS_JOURNEY,
        )
        val rows = listOf(
            listOf(AnnualShareBlockId.HERO_SUMMARY, AnnualShareBlockId.MONTHLY_WAVEFORM),
            listOf(AnnualShareBlockId.AUDIT_SUMMARY, AnnualShareBlockId.POINTS_JOURNEY),
        )
        val page = AnnualShareCardLayoutEngine.layout(
            snapshot = snapshot,
            options = AnnualShareOptions(
                format = AnnualShareCardFormat.LANDSCAPE_16_9,
                selectedBlocks = selected,
                blockOrder = rows.flatten(),
                layoutPreset = AnnualShareCardLayoutEngine.LayoutPreset.EDITORIAL,
                layoutProportions = AnnualShareCardLayoutEngine.LayoutProportions(explicitRows = rows),
            ),
        ).pages.first()
        val monthly = page.blocks.first { it.blockId == AnnualShareBlockId.MONTHLY_WAVEFORM }
        val target = StudioCanvasHitTester.computeInsertionTarget(
            draggedBlockId = AnnualShareBlockId.POINTS_JOURNEY,
            rawDesignX = monthly.rect.right - 16f,
            rawDesignY = (monthly.rect.top + monthly.rect.bottom) * 0.5f,
            page = page,
            resolvedOrder = rows.flatten(),
            maxCols = 4,
        )
        assertNotNull("贴边拖拽应命中停靠目标", target)
        assertEquals(
            "满行右侧贴边应触发 DOCK_RIGHT 而非上下挤开换行",
            DropPlacementKind.DOCK_RIGHT,
            target!!.placementKind,
        )
    }

    @Test
    fun `round64 landscape 16x9 allows new 3rd row with featured works and heatmap AND keeps 3-col dock together`() {
        val snapshot = sampleSnapshot(16)
        val rows2 = listOf(
            listOf(AnnualShareBlockId.HERO_SUMMARY, AnnualShareBlockId.DOMAIN_VINYL, AnnualShareBlockId.FEATURED_WORKS),
            listOf(AnnualShareBlockId.POINTS_JOURNEY, AnnualShareBlockId.HEATMAP_365),
        )
        // 1. 另起第 3 行拖入 MONTHLY_WAVEFORM 必须留在单页 1/1（不再报当前页纵向已满）
        val rows3 = rows2 + listOf(listOf(AnnualShareBlockId.MONTHLY_WAVEFORM))
        val spec3 = AnnualShareCardLayoutEngine.layout(
            snapshot = snapshot,
            options = AnnualShareOptions(
                format = AnnualShareCardFormat.LANDSCAPE_16_9,
                selectedBlocks = rows3.flatten().toSet(),
                blockOrder = rows3.flatten(),
                layoutPreset = AnnualShareCardLayoutEngine.LayoutPreset.DENSE_OVERVIEW,
                layoutProportions = AnnualShareCardLayoutEngine.LayoutProportions(explicitRows = rows3),
            ),
        )
        assertEquals("16:9 含代表作品+热力图时拖入第 3 行必须留在单页", 1, spec3.pages.size)
        assertEquals(6, spec3.pages.first().blocks.size)

        // 2. 贴边并排拖入第 2 行（POINTS_JOURNEY + HEATMAP_365）右侧时，3 模块应同留第 2 行，绝不把 POINTS_JOURNEY 踢成独行
        val baseSnap = ShareStudioConfigSnapshot(
            selectedBlocks = rows3.flatten().toSet(),
            blockOrder = rows3.flatten(),
            blockSpanOverrides = emptyMap(),
            layoutPreset = AnnualShareCardLayoutEngine.LayoutPreset.DENSE_OVERVIEW,
            workWallConfig = AnnualWorkWallEngine.WallConfig(),
            layoutProportions = AnnualShareCardLayoutEngine.LayoutProportions(explicitRows = rows3),
        ).normalized()
        val dockTarget = StudioDragInsertionTarget(
            draggedBlockId = AnnualShareBlockId.MONTHLY_WAVEFORM,
            targetOrderIndex = 5,
            targetAnchorBlockId = AnnualShareBlockId.HEATMAP_365,
            insertBefore = false,
            indicatorRect = AnnualShareCardLayoutEngine.LayoutRect(0f, 0f, 4f, 100f),
            isVerticalIndicator = true,
            isValid = true,
            placementKind = DropPlacementKind.DOCK_RIGHT,
            maxCols = 4,
        )
        val dockedSnap = AnnualShareStudioReducer.applyDropTarget(
            snapshot = baseSnap,
            target = dockTarget,
            currentRows = rows3,
            currentWidths = mapOf(
                AnnualShareBlockId.POINTS_JOURNEY to 0.35f,
                AnnualShareBlockId.HEATMAP_365 to 0.65f,
                AnnualShareBlockId.MONTHLY_WAVEFORM to 0.33f,
            ),
        )
        assertEquals("16:9 第 2 行停靠第 3 个模块后总行数应为 2 行，不把原同行伙伴踢成独立第 3 行", 2, dockedSnap.layoutProportions.explicitRows.size)
        assertEquals(
            listOf(AnnualShareBlockId.POINTS_JOURNEY, AnnualShareBlockId.HEATMAP_365, AnnualShareBlockId.MONTHLY_WAVEFORM),
            dockedSnap.layoutProportions.explicitRows[1],
        )
    }

    @Test
    fun `round65 moveBlock single tap swaps immediately within row and across rows without dead clicks`() {
        val rows = listOf(
            listOf(AnnualShareBlockId.HERO_SUMMARY, AnnualShareBlockId.MONTHLY_WAVEFORM, AnnualShareBlockId.WORK_WALL),
            listOf(AnnualShareBlockId.HEATMAP_365, AnnualShareBlockId.FOUR_SEASONS, AnnualShareBlockId.AUDIT_SUMMARY),
            listOf(AnnualShareBlockId.POINTS_JOURNEY, AnnualShareBlockId.MILESTONES, AnnualShareBlockId.FEATURED_WORKS),
        )
        val widths = rows.flatten().associateWith { 0.333f }
        var snap = ShareStudioConfigSnapshot(
            selectedBlocks = rows.flatten().toSet(),
            blockOrder = rows.flatten(),
            blockSpanOverrides = emptyMap(),
            layoutPreset = AnnualShareCardLayoutEngine.LayoutPreset.DENSE_OVERVIEW,
            workWallConfig = AnnualWorkWallEngine.WallConfig(),
            layoutProportions = AnnualShareCardLayoutEngine.LayoutProportions(explicitRows = rows),
        ).normalized()

        // 1. 单击「后移」：MONTHLY_WAVEFORM 从第 1 行第 2 列立刻换到第 1 行第 3 列（绝不空点或拆出独行）
        snap = AnnualShareStudioReducer.moveBlock(
            snapshot = snap,
            resolvedOrder = snap.blockOrder,
            targetId = AnnualShareBlockId.MONTHLY_WAVEFORM,
            delta = 1,
            currentRows = snap.layoutProportions.explicitRows,
            currentWidths = widths,
        )
        assertEquals(3, snap.layoutProportions.explicitRows.size)
        assertEquals(
            listOf(AnnualShareBlockId.HERO_SUMMARY, AnnualShareBlockId.WORK_WALL, AnnualShareBlockId.MONTHLY_WAVEFORM),
            snap.layoutProportions.explicitRows[0],
        )

        // 2. 再次单击「后移」：从第 1 行尾立刻跨行换到第 2 行首（与 HEATMAP_365 槽位对调）
        snap = AnnualShareStudioReducer.moveBlock(
            snapshot = snap,
            resolvedOrder = snap.blockOrder,
            targetId = AnnualShareBlockId.MONTHLY_WAVEFORM,
            delta = 1,
            currentRows = snap.layoutProportions.explicitRows,
            currentWidths = widths,
        )
        assertEquals(3, snap.layoutProportions.explicitRows.size)
        assertEquals(AnnualShareBlockId.HEATMAP_365, snap.layoutProportions.explicitRows[0][2])
        assertEquals(AnnualShareBlockId.MONTHLY_WAVEFORM, snap.layoutProportions.explicitRows[1][0])

        // 3. 单击「前移」：立即回到第 1 行第 3 列
        snap = AnnualShareStudioReducer.moveBlock(
            snapshot = snap,
            resolvedOrder = snap.blockOrder,
            targetId = AnnualShareBlockId.MONTHLY_WAVEFORM,
            delta = -1,
            currentRows = snap.layoutProportions.explicitRows,
            currentWidths = widths,
        )
        assertEquals(AnnualShareBlockId.MONTHLY_WAVEFORM, snap.layoutProportions.explicitRows[0][2])
        assertEquals(AnnualShareBlockId.HEATMAP_365, snap.layoutProportions.explicitRows[1][0])
    }
}
