package com.auramusic.wiki.classic

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AnnualWorkWallTest {

    private fun sampleWorks(n: Int): List<AnnualWorkStat> = (1..n).map { i ->
        AnnualWorkStat(
            key = "work_$i",
            name = "Sample Album $i",
            artistName = "Artist $i",
            primaryType = NetEaseWikiClient.TYPE_ALBUM_SUPPLEMENT,
            targetId = 1000L + i,
            artistId = 2000L + i,
            resolvedAlbumId = 1000L + i,
            count = 20 - (i % 15),
            approvedCount = 15,
            typesCovered = listOf(NetEaseWikiClient.TYPE_ALBUM_SUPPLEMENT),
            coverUrl = "https://example.com/cover_$i.jpg",
        )
    }

    private fun assertNoOverlapAndInBounds(
        plan: AnnualWorkWallEngine.WallCardPlan,
        leftBound: Float = 72f,
        topBound: Float = 260f,
        rightBound: Float = 72f + 936f,
        bottomBound: Float = 260f + (if (plan.isSquare) 660f else 1440f),
    ) {
        for (cell in plan.cells) {
            assertTrue("left in bounds", cell.leftPx >= leftBound - 0.5f)
            assertTrue("top in bounds", cell.topPx >= topBound - 0.5f)
            assertTrue("right in bounds", cell.rightPx <= rightBound + 0.5f)
            assertTrue("bottom in bounds", cell.bottomPx <= bottomBound + 0.5f)
        }
        for (i in plan.cells.indices) {
            for (j in i + 1 until plan.cells.size) {
                val a = plan.cells[i]
                val b = plan.cells[j]
                val separated = a.rightPx <= b.leftPx + 0.5f ||
                    b.rightPx <= a.leftPx + 0.5f ||
                    a.bottomPx <= b.topPx + 0.5f ||
                    b.bottomPx <= a.topPx + 0.5f
                assertTrue("cells $i and $j must not overlap", separated)
            }
        }
    }

    @Test
    fun planWall_handlesAllCountsThemesAndFormatsWithoutOverlap() {
        val counts = listOf(0, 1, 2, 3, 4, 5, 6, 7, 9, 12, 16, 20)
        // 覆盖 5 种画幅的实际可用绘制区：9:16 / 1:1 / 4:5 / 3:2 / 16:9
        val boxes = listOf(
            Triple(false, 936f, 1440f),  // 9:16
            Triple(true, 936f, 660f),    // 1:1
            Triple(false, 936f, 920f),   // 4:5
            Triple(false, 1360f, 760f),  // 3:2
            Triple(false, 1720f, 760f),  // 16:9
        )
        for (theme in AnnualWorkWallEngine.WallTheme.entries) {
            for ((isSquare, w, h) in boxes) {
                for (count in counts) {
                    val works = sampleWorks(count)
                    // 1) 精选单卡模式
                    val curatedPlans = AnnualWorkWallEngine.planWall(
                        works = works,
                        config = AnnualWorkWallEngine.WallConfig(
                            theme = theme,
                            mode = AnnualWorkWallEngine.WallMode.CURATED,
                            isSquare = isSquare,
                        ),
                        contentLeftPx = 72f,
                        contentTopPx = 260f,
                        contentWidthPx = w,
                        contentHeightPx = h,
                    )
                    assertEquals(1, curatedPlans.size)
                    val plan = curatedPlans.first()
                    assertNoOverlapAndInBounds(plan, 72f, 260f, 72f + w, 260f + h)
                    val curatedKeys = plan.cells.map { it.work.key }
                    assertEquals("单页内严禁重复作品", curatedKeys.size, curatedKeys.toSet().size)
                    assertEquals(count, plan.cells.size + plan.overflowCount)

                    // 2) 完整多卡模式：每件选中作品恰好出现 1 次，零重复、零漏项
                    val fullPlans = AnnualWorkWallEngine.planWall(
                        works = works,
                        config = AnnualWorkWallEngine.WallConfig(
                            theme = theme,
                            mode = AnnualWorkWallEngine.WallMode.FULL,
                            isSquare = isSquare,
                        ),
                        contentLeftPx = 72f,
                        contentTopPx = 260f,
                        contentWidthPx = w,
                        contentHeightPx = h,
                    )
                    assertTrue(fullPlans.isNotEmpty())
                    val allKeys = fullPlans.flatMap { p -> p.cells.map { it.work.key } }
                    assertEquals("完整多卡总数必须严格等于输入数量 ($theme count=$count)", count, allKeys.size)
                    assertEquals("跨页与同页均严禁重复作品 ($theme count=$count)", allKeys.size, allKeys.toSet().size)
                    assertEquals(works.map { it.key }.toSet(), allKeys.toSet())
                    fullPlans.forEach { p ->
                        assertNoOverlapAndInBounds(p, 72f, 260f, 72f + w, 260f + h)
                        assertEquals("完整多卡模式不应残留未展示溢出计数", 0, p.overflowCount)
                    }
                }
            }
        }
    }

    @Test
    fun planWall_16WorksBalancedPaginationAndNoSparseTail() {
        val works16 = sampleWorks(16)
        for (theme in AnnualWorkWallEngine.WallTheme.entries) {
            val plans = AnnualWorkWallEngine.planWall(
                works = works16,
                config = AnnualWorkWallEngine.WallConfig(
                    theme = theme,
                    mode = AnnualWorkWallEngine.WallMode.FULL,
                    isSquare = false,
                ),
            )
            // 如果分页，前后页差值必须 <= 1（例如 8+8），绝不出现 12+4 失衡尾页
            if (plans.size > 1) {
                val sizes = plans.map { it.cells.size }
                assertTrue(
                    "16 件作品分页必须均衡 ($theme -> $sizes)",
                    sizes.max() - sizes.min() <= 1,
                )
            }
            assertEquals(16, plans.sumOf { it.cells.size })
            val uniqueKeys = plans.flatMap { p -> p.cells.map { it.work.key } }.toSet()
            assertEquals(16, uniqueKeys.size)
        }
    }

    @Test
    fun planWall_fullModeDeduplicatesInputAndRespectsExclusions() {
        val base = sampleWorks(20)
        // 故意注入重复 key，验证引擎按稳定 ID 去重
        val duplicatedInput = base + base.take(3)
        val excluded = setOf("work_1", "work_2")
        val plans = AnnualWorkWallEngine.planWall(
            works = duplicatedInput,
            config = AnnualWorkWallEngine.WallConfig(
                theme = AnnualWorkWallEngine.WallTheme.ARCHIVE,
                mode = AnnualWorkWallEngine.WallMode.FULL,
                isSquare = false,
                excludedKeys = excluded,
            ),
        )
        assertEquals(2, plans.size)
        assertEquals(18, plans.first().totalIncludedWorks)
        // 均衡分页：18 -> 9 + 9
        assertEquals(9, plans[0].cells.size)
        assertEquals(9, plans[1].cells.size)
        assertEquals(0, plans[1].overflowCount)
        val allKeys = plans.flatMap { it.cells }.map { it.work.key }
        assertEquals(18, allKeys.size)
        assertEquals(18, allKeys.toSet().size)
        assertTrue(allKeys.none { it in excluded })
        plans.forEach { assertNoOverlapAndInBounds(it) }
    }

    @Test
    fun planWall_collageDynamicHeroNotFixedAtIndexZero() {
        // 第 1 项贡献低且无封面，第 3 项贡献最高且有封面 -> 主视觉必须动态选中第 3 项而非固定 index 0
        val works = listOf(
            sampleWorks(1).first().copy(key = "w_low", count = 1, approvedCount = 1, coverUrl = ""),
            sampleWorks(1).first().copy(key = "w_mid", count = 5, approvedCount = 4, coverUrl = "https://example.com/2.jpg"),
            sampleWorks(1).first().copy(key = "w_top", count = 48, approvedCount = 45, coverUrl = "https://example.com/3.jpg"),
            sampleWorks(1).first().copy(key = "w_other", count = 6, approvedCount = 6, coverUrl = "https://example.com/4.jpg"),
        )
        val plans = AnnualWorkWallEngine.planWall(
            works = works,
            config = AnnualWorkWallEngine.WallConfig(
                theme = AnnualWorkWallEngine.WallTheme.COLLAGE,
                mode = AnnualWorkWallEngine.WallMode.CURATED,
                isSquare = false,
            ),
        )
        val plan = plans.first()
        val heroes = plan.cells.filter { it.isHero }
        assertEquals(1, heroes.size)
        assertEquals("w_top", heroes.first().work.key)
        assertEquals(4, plan.cells.map { it.work.key }.toSet().size)
        assertNoOverlapAndInBounds(plan)
    }

    @Test
    fun planWall_lastPageRecomputesAdaptiveCompositionForSparseCounts() {
        for (sparseCount in listOf(1, 2, 3, 4)) {
            val plans = AnnualWorkWallEngine.planWall(
                works = sampleWorks(sparseCount),
                config = AnnualWorkWallEngine.WallConfig(
                    theme = AnnualWorkWallEngine.WallTheme.COLLAGE,
                    mode = AnnualWorkWallEngine.WallMode.FULL,
                    isSquare = false,
                ),
            )
            val plan = plans.first()
            assertEquals(sparseCount, plan.cells.size)
            assertNoOverlapAndInBounds(plan)
            // 验证每个单元格占据了可观的有效面积，而不是缩成稀疏小格
            val totalCellArea = plan.cells.sumOf { (it.widthPx * it.heightPx).toDouble() }
            val containerArea = 936.0 * 1440.0
            assertTrue(
                "稀疏页 ($sparseCount 件) 有效覆盖面积偏低: ${totalCellArea / containerArea}",
                totalCellArea / containerArea >= 0.45,
            )
        }
    }

    @Test
    fun planWall_collageCoversStayStrictlySquareAcrossAllGeometries() {
        val boxes = listOf(
            936f to 360f,   // 紧凑共页模式
            936f to 960f,   // 1:1 方形画布
            936f to 1440f,  // 9:16 竖版
            1480f to 620f,  // 16:9 横版
        )
        for ((w, h) in boxes) {
            for (count in listOf(1, 2, 3, 4, 5, 6, 8, 9)) {
                val plans = AnnualWorkWallEngine.planWall(
                    works = sampleWorks(count),
                    config = AnnualWorkWallEngine.WallConfig(
                        theme = AnnualWorkWallEngine.WallTheme.COLLAGE,
                        mode = AnnualWorkWallEngine.WallMode.CURATED,
                        isSquare = (w == h),
                    ),
                    contentWidthPx = w,
                    contentHeightPx = h,
                )
                for (plan in plans) {
                    assertNoOverlapAndInBounds(
                        plan = plan,
                        leftBound = 72f,
                        topBound = 260f,
                        rightBound = 72f + w,
                        bottomBound = 260f + h,
                    )
                    for (cell in plan.cells) {
                        val ratio = cell.widthPx / cell.heightPx.coerceAtLeast(1f)
                        assertTrue(
                            "COLLAGE 封面必须严格保持 1:1（禁止 16:9 裁剪变形）: box=${w}x${h}, count=$count, ratio=$ratio",
                            kotlin.math.abs(ratio - 1f) <= 0.03f,
                        )
                    }
                }
            }
        }
    }
}
