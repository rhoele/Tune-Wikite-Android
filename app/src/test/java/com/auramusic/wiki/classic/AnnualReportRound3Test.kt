package com.auramusic.wiki.classic

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneId
import java.time.ZonedDateTime

/**
 * Round 3 正式集成回归测试：
 * 覆盖 6 画幅 × 3 Bento 预设零裁切零静默丢弃、4 类视觉模块目录与状态机、
 * 作品墙 3 主题与过滤、积分与云贝独立统计。
 */
class AnnualReportRound3Test {

    private val shanghai: ZoneId = ZoneId.of("Asia/Shanghai")

    private fun zdt(year: Int, month: Int, day: Int, hour: Int = 20): Long =
        ZonedDateTime.of(year, month, day, hour, 0, 0, 0, shanghai).toInstant().toEpochMilli()

    private fun richSnapshot(workCount: Int = 15): AnnualReportSnapshot {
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
                    serverId = "c_${idx}_a"
                    name = "年度代表作品 $idx"
                    artistName = "艺术家 $idx"
                    this.type = type
                    status = Contribution.STATUS_APPROVED
                    createTime = zdt(2026, month, day, 21)
                    yunbeiNum = 5
                    targetId = (10000L + idx).toString()
                    artistId = 2000L + idx
                    resolvedAlbumId = 30000L + idx
                    coverUrl = "https://example.com/cover_$idx.jpg"
                },
                Contribution().apply {
                    serverId = "c_${idx}_b"
                    name = "年度代表作品 $idx"
                    artistName = "艺术家 $idx"
                    this.type = type
                    status = if (idx % 5 == 0) Contribution.STATUS_REJECTED else Contribution.STATUS_APPROVED
                    createTime = zdt(2026, month, day, 22)
                    yunbeiNum = if (idx % 5 == 0) 0 else 5
                    targetId = (10000L + idx).toString()
                    artistId = 2000L + idx
                    resolvedAlbumId = 30000L + idx
                    coverUrl = "https://example.com/cover_$idx.jpg"
                },
            )
        }
        val points = listOf(
            CloudEditorClient.PointRecord().apply {
                points = 1200
                title = "年度任务奖励"
                createTime = zdt(2026, 4, 10, 12)
            },
            CloudEditorClient.PointRecord().apply {
                points = 800
                title = "词条审核通过"
                createTime = zdt(2026, 8, 18, 15)
            },
            CloudEditorClient.PointRecord().apply {
                points = -500
                title = "黑胶 VIP 权益兑换"
                createTime = zdt(2026, 9, 2, 18)
            },
        )
        return AnnualReportAggregator.aggregate(
            year = 2026,
            userId = 9527L,
            fallbackNickname = "云编辑档案员",
            profile = CloudEditorClient.Profile().apply {
                level = 5
                totalPoints = 99_999 // 当前余额绝不能混入年度获得积分
            },
            contributions = contribs,
            pointRecords = points,
            generatedAtMillis = zdt(2026, 12, 27, 12),
            zoneId = shanghai,
        )
    }

    @Test
    fun allSixFormatsAndThreePresetsHaveZeroDropZeroOverlapAndSafeMargins() {
        val snapshot = richSnapshot()
        val allBlocks = AnnualShareBlockId.entries.filter { it != AnnualShareBlockId.ANNUAL_REJECTION_INSIGHTS }.toSet()
        val formats = listOf(
            AnnualShareCardFormat.STORY_9_16,
            AnnualShareCardFormat.SQUARE_1_1,
            AnnualShareCardFormat.HEATMAP_4_5,
            AnnualShareCardFormat.LANDSCAPE_3_2,
            AnnualShareCardFormat.LANDSCAPE_16_9,
            AnnualShareCardFormat.WORKS_9_16,
        )
        for (format in formats) {
            for (preset in AnnualShareCardLayoutEngine.LayoutPreset.entries) {
                val options = AnnualShareOptions(
                    format = format,
                    selectedBlocks = allBlocks,
                    layoutPreset = preset,
                    workWallConfig = AnnualWorkWallEngine.WallConfig(
                        theme = AnnualWorkWallEngine.WallTheme.VINYL,
                        mode = AnnualWorkWallEngine.WallMode.CURATED,
                    ),
                )
                val spec = AnnualShareCardLayoutEngine.layout(snapshot, options)
                assertTrue("[$format/$preset] should produce at least 1 card", spec.pages.isNotEmpty())
                assertEquals("[$format/$preset] must not silently drop blocks", 0, spec.truncatedBlockCount)
                for (card in spec.pages) {
                    val lastBottom = card.blocks.maxOfOrNull { it.rect.bottom } ?: card.usableTop
                    val gapToFooter = card.footerLineY - lastBottom
                    assertTrue(
                        "[$format/$preset card ${card.pageIndex}] gapToFooter=$gapToFooter < 24",
                        gapToFooter >= 24f,
                    )
                    for (i in card.blocks.indices) {
                        val a = card.blocks[i]
                        assertTrue("[$format/$preset] width > 0", a.rect.width > 0f)
                        assertTrue("[$format/$preset] height > 0", a.rect.height > 0f)
                        assertTrue("[$format/$preset] left >= 0", a.rect.left >= 0f)
                        assertTrue("[$format/$preset] right <= designWidth", a.rect.right <= card.designWidth + 0.5f)
                        assertTrue("[$format/$preset] bottom <= designHeight", a.rect.bottom <= card.designHeight + 0.5f)
                        for (j in i + 1 until card.blocks.size) {
                            val b = card.blocks[j]
                            assertFalse(
                                "[$format/$preset] overlap between ${a.blockId} and ${b.blockId}",
                                a.rect.intersects(b.rect),
                            )
                        }
                    }
                }
            }
        }
    }

    @Test
    fun categorizedModuleCatalogCoversAllShareBlocksAndStatuses() {
        val snapshot = richSnapshot()
        for (block in AnnualShareBlockId.entries) {
            val cat = AnnualReportModuleRegistry.categoryOf(block)
            assertTrue("Category must be one of 4 defined categories", cat in AnnualReportModuleRegistry.ShareBlockCategory.entries)
        }
        assertEquals(
            AnnualReportModuleRegistry.ShareBlockStatus.AVAILABLE,
            AnnualReportModuleRegistry.shareBlockStatus(AnnualShareBlockId.POINTS_JOURNEY, snapshot, null),
        )
        assertEquals(
            AnnualReportModuleRegistry.ShareBlockStatus.UNAVAILABLE,
            AnnualReportModuleRegistry.shareBlockStatus(AnnualShareBlockId.ANNUAL_REJECTION_INSIGHTS, snapshot, null),
        )
    }

    @Test
    fun workWallThemesAndExclusionsProduceValidCellsAndSeparateYunbeiFromPoints() {
        val snapshot = richSnapshot(workCount = 15)
        val works = snapshot.works.worksWall
        assertTrue("Expected >= 14 unique works in wall", works.size >= 14)
        val excluded = setOf(works[0].key, works[1].key)
        for (wallTheme in AnnualWorkWallEngine.WallTheme.entries) {
            val plans = AnnualWorkWallEngine.planWall(
                works = works,
                config = AnnualWorkWallEngine.WallConfig(
                    theme = wallTheme,
                    mode = AnnualWorkWallEngine.WallMode.FULL,
                    excludedKeys = excluded,
                ),
            )
            assertEquals("Theme $wallTheme should fit ${works.size - 2} (<=16) visible works on a single card", 1, plans.size)
            val placedKeys = plans.flatMap { p -> p.cells.map { it.work.key } }
            assertEquals(works.size - 2, placedKeys.size)
            assertFalse(placedKeys.any { it in excluded })
        }
        // 贡献自带云贝与积分净增严格独立统计，绝不把余额当年度收入
        assertEquals(2000, snapshot.points.earnedPoints)
        assertEquals(500, snapshot.points.spentPoints)
        assertEquals(1500, snapshot.points.netPoints)
        assertTrue(snapshot.audit.totalYunbei > 0)
        assertFalse(snapshot.points.earnedPoints == 99_999)
    }

    @Test
    fun pageKeyPreservesUserCardAcrossBlockAndBentoMutations() {
        val snapshot = richSnapshot(workCount = 12)
        val baseBlocks = setOf(
            AnnualShareBlockId.HERO_SUMMARY,
            AnnualShareBlockId.MONTHLY_WAVEFORM,
            AnnualShareBlockId.FOUR_SEASONS,
            AnnualShareBlockId.AUDIT_SUMMARY,
            AnnualShareBlockId.MILESTONES,
            AnnualShareBlockId.POINTS_JOURNEY,
            AnnualShareBlockId.WORK_WALL,
        )
        val layoutA = AnnualShareCardLayoutEngine.layout(
            snapshot,
            AnnualShareOptions(
                format = AnnualShareCardFormat.STORY_9_16,
                selectedBlocks = baseBlocks,
                layoutPreset = AnnualShareCardLayoutEngine.LayoutPreset.ARCHIVE,
            ),
        )
        assertTrue("Expected multi-page layout", layoutA.pages.size >= 2)
        val lastPage = layoutA.pages.last()
        assertTrue(lastPage.pageKey.isNotBlank())
        val anchors = lastPage.blocks.map { it.blockId }

        // 切换至 EDITORIAL Bento 预设后，应稳定定位到包含原锚点模块的页面而非无故跳回第 0 页
        val layoutB = AnnualShareCardLayoutEngine.layout(
            snapshot,
            AnnualShareOptions(
                format = AnnualShareCardFormat.STORY_9_16,
                selectedBlocks = baseBlocks,
                layoutPreset = AnnualShareCardLayoutEngine.LayoutPreset.EDITORIAL,
            ),
        )
        val resolvedIdx = AnnualShareCardLayoutEngine.resolvePageIndex(
            previousPageKey = lastPage.pageKey,
            previousAnchorBlocks = anchors,
            newPages = layoutB.pages,
            fallbackIndex = layoutA.pages.lastIndex,
        )
        val resolvedBlocks = layoutB.pages[resolvedIdx].blocks.map { it.blockId }.toSet()
        assertTrue("Resolved page should contain anchor block", anchors.any { it in resolvedBlocks })

        // 当原卡片全部模块被关闭时，回退至最接近的有效页码
        val layoutC = AnnualShareCardLayoutEngine.layout(
            snapshot,
            AnnualShareOptions(
                format = AnnualShareCardFormat.STORY_9_16,
                selectedBlocks = setOf(AnnualShareBlockId.HERO_SUMMARY),
                layoutPreset = AnnualShareCardLayoutEngine.LayoutPreset.EDITORIAL,
            ),
        )
        val fallbackIdx = AnnualShareCardLayoutEngine.resolvePageIndex(
            previousPageKey = lastPage.pageKey,
            previousAnchorBlocks = anchors,
            newPages = layoutC.pages,
            fallbackIndex = 2,
        )
        assertEquals(layoutC.pages.lastIndex, fallbackIdx)
    }

    @Test
    fun allFiveBentoSpansParticipateAcrossFormatsAndPresets() {
        val snapshot = richSnapshot(workCount = 12)
        val allCompact = setOf(
            AnnualShareBlockId.HERO_SUMMARY,
            AnnualShareBlockId.FOUR_SEASONS,
            AnnualShareBlockId.AUDIT_SUMMARY,
            AnnualShareBlockId.MILESTONES,
            AnnualShareBlockId.POINTS_JOURNEY,
            AnnualShareBlockId.WORK_WALL,
        )
        val seenSpans = HashSet<AnnualShareCardLayoutEngine.BlockSpan>()
        for (fmt in listOf(
            AnnualShareCardFormat.STORY_9_16,
            AnnualShareCardFormat.SQUARE_1_1,
            AnnualShareCardFormat.LANDSCAPE_3_2,
            AnnualShareCardFormat.LANDSCAPE_16_9,
        )) {
            for (preset in AnnualShareCardLayoutEngine.LayoutPreset.entries) {
                val spec = AnnualShareCardLayoutEngine.layout(
                    snapshot,
                    AnnualShareOptions(format = fmt, selectedBlocks = allCompact, layoutPreset = preset),
                )
                spec.pages.forEach { p -> p.blocks.forEach { seenSpans.add(it.span) } }
            }
        }
        assertTrue("FULL must participate", AnnualShareCardLayoutEngine.BlockSpan.FULL in seenSpans)
        assertTrue("HALF must participate", AnnualShareCardLayoutEngine.BlockSpan.HALF in seenSpans)
        assertTrue("THIRD must participate", AnnualShareCardLayoutEngine.BlockSpan.THIRD in seenSpans)
        assertTrue("QUARTER must participate", AnnualShareCardLayoutEngine.BlockSpan.QUARTER in seenSpans)
        // Round 5.1 废除了模糊的「大卡(HERO)」档位，改用明确的 WIDE(2/3)/HALF(1/2)/THIRD(1/3)/FULL(100%)
        val wideSpec = AnnualShareCardLayoutEngine.layout(
            snapshot,
            AnnualShareOptions(
                format = AnnualShareCardFormat.STORY_9_16,
                selectedBlocks = allCompact,
                blockSpanOverrides = mapOf(AnnualShareBlockId.HERO_SUMMARY to AnnualShareCardLayoutEngine.BlockSpan.WIDE),
            ),
        )
        assertTrue(
            "WIDE (2/3) must participate when selected",
            wideSpec.pages.any { p -> p.blocks.any { it.span == AnnualShareCardLayoutEngine.BlockSpan.WIDE } },
        )
    }

    @Test
    fun layoutEngine_supportsCustomBlockOrderSpanOverridesAndCompactWorkWallCoexistence() {
        val snapshot = richSnapshot(workCount = 12)
        val options = AnnualShareOptions(
            format = AnnualShareCardFormat.STORY_9_16,
            selectedBlocks = setOf(
                AnnualShareBlockId.HERO_SUMMARY,
                AnnualShareBlockId.MONTHLY_WAVEFORM,
                AnnualShareBlockId.WORK_WALL,
            ),
            blockOrder = listOf(
                AnnualShareBlockId.WORK_WALL,
                AnnualShareBlockId.HERO_SUMMARY,
                AnnualShareBlockId.MONTHLY_WAVEFORM,
            ),
            blockSpanOverrides = mapOf(
                AnnualShareBlockId.WORK_WALL to AnnualShareCardLayoutEngine.BlockSpan.FULL,
            ),
        )
        val spec = AnnualShareCardLayoutEngine.layout(snapshot, options)
        assertEquals("紧凑作品墙与同页模块应共存于同一张卡，避免拆页", 1, spec.pages.size)
        val pageBlocks = spec.pages.first().blocks
        assertEquals(AnnualShareBlockId.WORK_WALL, pageBlocks.first().blockId)
        assertEquals(3, pageBlocks.size)
        val heroSpec = AnnualShareCardLayoutEngine.layout(
            snapshot,
            options.copy(
                blockSpanOverrides = mapOf(
                    AnnualShareBlockId.WORK_WALL to AnnualShareCardLayoutEngine.BlockSpan.HERO,
                ),
            ),
        )
        val heroWall = heroSpec.pages.flatMap { it.blocks }.first { it.blockId == AnnualShareBlockId.WORK_WALL }
        val compactWall = pageBlocks.first { it.blockId == AnnualShareBlockId.WORK_WALL }
        assertTrue("HERO 跨度作品墙高度应高于紧凑 FULL 跨度", heroWall.rect.height > compactWall.rect.height)
    }
}
