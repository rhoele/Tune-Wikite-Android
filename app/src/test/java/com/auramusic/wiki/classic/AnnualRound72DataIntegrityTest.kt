package com.auramusic.wiki.classic

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneId
import java.time.ZonedDateTime

/**
 * Round 7.2 定向回归测试：
 * 1. 缺陷 A：贡献领域分布 6 类完整表达、口径一致与显式「其他」汇总；
 * 2. 缺陷 B：16:9 第 3 页（及 3:2 / 9:16）审核通知原因 Top 5 完整渲染，禁止静默截断为 Top 3。
 */
class AnnualRound72DataIntegrityTest {

    private fun buildReal2026DomainSnapshot(
        includeUncategorized: Boolean = true,
    ): AnnualReportSnapshot {
        val shanghai = ZoneId.of("Asia/Shanghai")
        val sampleTime = ZonedDateTime.of(2026, 7, 15, 14, 0, 0, 0, shanghai).toInstant().toEpochMilli()
        val seed = Contribution().apply {
            serverId = "seed_1"
            name = "Seed Album"
            artistName = "Seed Artist"
            type = NetEaseWikiClient.TYPE_ALBUM_SUPPLEMENT
            status = Contribution.STATUS_APPROVED
            createTime = sampleTime
        }
        val base = AnnualReportAggregator.aggregate(
            year = 2026,
            userId = 574571544L,
            fallbackNickname = "TestEditor",
            profile = null,
            contributions = listOf(seed),
            pointRecords = emptyList(),
            generatedAtMillis = sampleTime + 3600_000L,
            zoneId = shanghai,
        )
        val total = if (includeUncategorized) 3977 else 3968
        val dist = buildList {
            add(AnnualContributionTypeStat(NetEaseWikiClient.TYPE_ALBUM_SUPPLEMENT, 3060, 2800, 3060f / total))
            add(AnnualContributionTypeStat(NetEaseWikiClient.TYPE_LYRIC_TRANSLATION, 283, 250, 283f / total))
            add(AnnualContributionTypeStat(NetEaseWikiClient.TYPE_LYRIC, 279, 250, 279f / total))
            add(AnnualContributionTypeStat(NetEaseWikiClient.TYPE_ARTIST, 218, 200, 218f / total))
            add(AnnualContributionTypeStat(NetEaseWikiClient.TYPE_SONG, 82, 70, 82f / total))
            add(AnnualContributionTypeStat(NetEaseWikiClient.TYPE_ALBUM, 46, 40, 46f / total))
            if (includeUncategorized) {
                add(AnnualContributionTypeStat(0, 9, 5, 9f / total))
            }
        }
        return base.copy(
            totalContributions = total,
            typeDistribution = dist,
        )
    }

    private fun buildReal2026RejectionInsights(
        categoryCounts: List<Pair<AnnualRejectionInsights.ReasonCategory, Int>> = listOf(
            AnnualRejectionInsights.ReasonCategory.DUPLICATE_EXISTING to 128,
            AnnualRejectionInsights.ReasonCategory.PROOF_SOURCE to 59,
            AnnualRejectionInsights.ReasonCategory.LYRIC_TRANSLATION to 56,
            AnnualRejectionInsights.ReasonCategory.ARTIST_CREDIT to 24,
            AnnualRejectionInsights.ReasonCategory.METADATA_INFO to 19,
            AnnualRejectionInsights.ReasonCategory.COVER_IMAGE to 15,
        ),
        unspecifiedCount: Int = 71,
    ): AnnualRejectionInsights.InsightsSummary {
        val explicitTotal = categoryCounts.sumOf { it.second }
        val archivedTotal = explicitTotal + unspecifiedCount
        val explicitStats = categoryCounts.map { (cat, cnt) ->
            AnnualRejectionInsights.CategoryStat(
                category = cat,
                count = cnt,
                sharePercent = if (archivedTotal > 0) cnt * 100f / archivedTotal else 0f,
                topRawReasons = emptyList(),
                shareOfExplicitPercent = if (explicitTotal > 0) cnt * 100f / explicitTotal else 0f,
            )
        }
        val allStats = if (unspecifiedCount > 0) {
            explicitStats + AnnualRejectionInsights.CategoryStat(
                category = AnnualRejectionInsights.ReasonCategory.OTHER_UNCLASSIFIED,
                count = unspecifiedCount,
                sharePercent = if (archivedTotal > 0) unspecifiedCount * 100f / archivedTotal else 0f,
                topRawReasons = emptyList(),
                shareOfExplicitPercent = 0f,
            )
        } else {
            explicitStats
        }
        return AnnualRejectionInsights.InsightsSummary(
            year = 2026,
            zoneId = "Asia/Shanghai",
            coverageState = AnnualReportLifecycle.CoverageState.AVAILABLE,
            contributionRejectedCount = 363,
            archivedNoticeCount = archivedTotal,
            totalArchivePoolSize = archivedTotal,
            categories = allStats,
            topRawReasons = emptyList(),
            topSuggestion = "核对已有曲库条目",
            coverageNotice = "本机已归档样本",
            explicitCategories = explicitStats,
            explicitCount = explicitTotal,
            unspecifiedCount = unspecifiedCount,
            unrecognizedCount = 0,
        )
    }

    // ==================== 缺陷 A：贡献领域分布 ====================

    @Test
    fun domainDisplayPlan_preservesAllSixKnownCategoriesWithExactCountsAndOrder() {
        val snapshot = buildReal2026DomainSnapshot(includeUncategorized = true)
        val plan = AnnualCanvasRenderer.resolveDomainDisplayPlan(snapshot, maxVisibleSlots = 6, compactSubtitle = false)

        assertEquals(6, plan.knownDomainCount)
        assertEquals(6, plan.entries.size)
        assertFalse(plan.hasOmittedKnownFolded)
        assertEquals(listOf("补充专辑", "翻译歌词", "歌词", "艺人", "歌曲", "专辑"), plan.entries.map { it.label })
        assertEquals(listOf(3060, 283, 279, 218, 82, 46), plan.entries.map { it.count })
        assertEquals(3968, plan.knownTotalCount)
        assertEquals(9, plan.uncategorizedCount)
        assertEquals(3977, plan.knownTotalCount + plan.uncategorizedCount)
        assertEquals(3977, plan.totalDenominator)
        assertTrue(plan.headerSubtitle.contains("6 个方向"))
        assertTrue(plan.headerSubtitle.contains("9"))
        // 占比分母保持 3977 口径
        assertEquals(3060f / 3977f, plan.entries[0].share, 1e-5f)
        assertEquals(46f / 3977f, plan.entries[5].share, 1e-5f)
    }

    @Test
    fun domainDisplayPlan_foldsTailIntoExplicitOtherWithDynamicSumWhenConstrained() {
        val snapshot = buildReal2026DomainSnapshot(includeUncategorized = false)
        val plan = AnnualCanvasRenderer.resolveDomainDisplayPlan(snapshot, maxVisibleSlots = 4, compactSubtitle = false)

        assertTrue(plan.hasOmittedKnownFolded)
        assertEquals(4, plan.entries.size)
        assertEquals(listOf("补充专辑", "翻译歌词", "歌词"), plan.entries.take(3).map { it.label })
        val folded = plan.entries.last()
        assertTrue(folded.isAggregatedOther)
        assertEquals(218 + 82 + 46, folded.count)
        assertEquals(3968, plan.entries.sumOf { it.count })
        assertTrue(plan.headerSubtitle.contains("其余类别合计"))
    }

    @Test
    fun domainDisplayPlan_emptyOrZeroEntriesNeverGenerateFakeCategories() {
        val base = buildReal2026DomainSnapshot(includeUncategorized = false)
        val emptySnapshot = base.copy(
            totalContributions = 0,
            typeDistribution = listOf(
                AnnualContributionTypeStat(NetEaseWikiClient.TYPE_ALBUM_SUPPLEMENT, 0, 0, 0f),
            ),
        )
        val plan = AnnualCanvasRenderer.resolveDomainDisplayPlan(emptySnapshot, maxVisibleSlots = 6)

        assertEquals(0, plan.entries.size)
        assertEquals(0, plan.knownDomainCount)
        assertFalse(plan.hasOmittedKnownFolded)
    }

    @Test
    fun domainDisplayPlan_consistentAcrossCompactAndWideSubtitles() {
        val snapshot = buildReal2026DomainSnapshot(includeUncategorized = true)
        val wide = AnnualCanvasRenderer.resolveDomainDisplayPlan(snapshot, maxVisibleSlots = 6, compactSubtitle = false)
        val compact = AnnualCanvasRenderer.resolveDomainDisplayPlan(snapshot, maxVisibleSlots = 6, compactSubtitle = true)

        assertEquals(wide.entries, compact.entries)
        assertEquals(wide.knownTotalCount, compact.knownTotalCount)
        assertEquals(wide.totalDenominator, compact.totalDenominator)
    }

    // ==================== 缺陷 B：审核通知 Top 5 ====================

    @Test
    fun rejectionTopRenderPlan_selectsTopFiveFromSixCategoriesInExactOrder() {
        val insights = buildReal2026RejectionInsights()
        val plan = AnnualShareExtensionsRenderer.resolveRejectionTopRenderPlan(
            insights = insights,
            rectWidth = 1760f,
            rectHeight = 460f,
            availListH = 220f,
            isSquare = false,
            isTallStandalone = false,
            isCompactW = false,
            isUltraNarrow = false,
        )

        assertEquals(5, plan.items.size)
        assertEquals(listOf(128, 59, 56, 24, 19), plan.items.map { it.count })
        assertEquals(
            listOf(
                "已有收录或同类提交",
                "来源依据或证明不足",
                "歌词与翻译规范问题",
                "艺人署名与关联偏差",
                "曲目与专辑信息不符",
            ),
            plan.items.map { it.category.label },
        )
        assertTrue(plan.sectionTitle.contains("Top 5"))
        assertTrue(plan.sectionTitle.contains("301"))
    }

    @Test
    fun rejectionTopRenderPlan_16x9Page3NeverSilentlyTruncatesToTop3() {
        // 复现 16:9 第 3 页实际几何（宽 1760f、可用列表高度 210f）：原 62f 最小行高导致仅绘制 3 项后 break
        val insights = buildReal2026RejectionInsights()
        val availH = 210f
        val plan = AnnualShareExtensionsRenderer.resolveRejectionTopRenderPlan(
            insights = insights,
            rectWidth = 1760f,
            rectHeight = 450f,
            availListH = availH,
            isSquare = false,
            isTallStandalone = false,
            isCompactW = false,
            isUltraNarrow = false,
        )

        assertEquals(5, plan.items.size)
        val rowsUsed = if (plan.twoColumn) (plan.items.size + 1) / 2 else plan.items.size
        assertTrue("Expected $rowsUsed * ${plan.rowStep} <= $availH", rowsUsed * plan.rowStep <= availH + 1f)
    }

    @Test
    fun rejectionTopRenderPlan_3x2And9x16RetainAllFiveItems() {
        val insights = buildReal2026RejectionInsights()
        // 9:16 独立高卡
        val plan9x16 = AnnualShareExtensionsRenderer.resolveRejectionTopRenderPlan(
            insights = insights,
            rectWidth = 960f,
            rectHeight = 920f,
            availListH = 620f,
            isSquare = false,
            isTallStandalone = true,
            isCompactW = false,
            isUltraNarrow = false,
        )
        assertEquals(5, plan9x16.items.size)
        assertFalse(plan9x16.twoColumn)

        // 3:2 卡片
        val plan3x2 = AnnualShareExtensionsRenderer.resolveRejectionTopRenderPlan(
            insights = insights,
            rectWidth = 720f,
            rectHeight = 480f,
            availListH = 240f,
            isSquare = false,
            isTallStandalone = false,
            isCompactW = false,
            isUltraNarrow = false,
        )
        assertEquals(5, plan3x2.items.size)
        assertTrue(plan3x2.items.size * plan3x2.rowStep <= 241f)
    }

    @Test
    fun rejectionTopRenderPlan_fewerThanFiveOrEmptyNeverFabricatesItems() {
        val twoItems = buildReal2026RejectionInsights(
            categoryCounts = listOf(
                AnnualRejectionInsights.ReasonCategory.DUPLICATE_EXISTING to 10,
                AnnualRejectionInsights.ReasonCategory.PROOF_SOURCE to 10,
            ),
            unspecifiedCount = 5,
        )
        val planTwo = AnnualShareExtensionsRenderer.resolveRejectionTopRenderPlan(
            insights = twoItems,
            rectWidth = 1760f,
            rectHeight = 450f,
            availListH = 120f,
            isSquare = false,
            isTallStandalone = false,
            isCompactW = false,
            isUltraNarrow = false,
        )
        assertEquals(2, planTwo.items.size)
        assertTrue(planTwo.sectionTitle.contains("Top 2"))

        val emptyInsights = buildReal2026RejectionInsights(categoryCounts = emptyList(), unspecifiedCount = 0)
        val planEmpty = AnnualShareExtensionsRenderer.resolveRejectionTopRenderPlan(
            insights = emptyInsights,
            rectWidth = 1760f,
            rectHeight = 450f,
            availListH = 100f,
            isSquare = false,
            isTallStandalone = false,
            isCompactW = false,
            isUltraNarrow = false,
        )
        assertEquals(0, planEmpty.items.size)
    }

    @Test
    fun domainHeaderCopyPlan_narrow9x16UsesShortCopyAndOtherRatiosPreserveFullSubtitle() {
        val snapshot = buildReal2026DomainSnapshot()
        // 9:16 窄幅 1/3 卡（innerW ≈ 270f < 340f）
        val narrowPlan = AnnualCanvasRenderer.resolveDomainHeaderCopyPlan(
            snapshot = snapshot,
            innerWidth = 270f,
            isCompactW = true,
        )
        assertTrue(narrowPlan.isNarrowMode)
        assertEquals("贡献领域", narrowPlan.title)
        assertEquals("6类 · 其他9", narrowPlan.subtitle)
        assertEquals(6, narrowPlan.displayPlan.entries.size)
        assertEquals(9, narrowPlan.displayPlan.uncategorizedCount)
        assertEquals(3977, narrowPlan.displayPlan.totalDenominator)

        // 阈值边界稳定（339f 窄幅 vs 340f 完整）
        val justBelow = AnnualCanvasRenderer.resolveDomainHeaderCopyPlan(snapshot, innerWidth = 339f, isCompactW = true)
        val atThreshold = AnnualCanvasRenderer.resolveDomainHeaderCopyPlan(snapshot, innerWidth = 340f, isCompactW = true)
        assertTrue(justBelow.isNarrowMode)
        assertFalse(atThreshold.isNarrowMode)
        assertEquals("贡献领域", justBelow.title)
        assertEquals("贡献领域分布", atThreshold.title)

        // 3:2 / 16:9 / 1:1 / 4:5 保持原有完整文案
        val widePlan = AnnualCanvasRenderer.resolveDomainHeaderCopyPlan(
            snapshot = snapshot,
            innerWidth = 720f,
            isCompactW = false,
        )
        assertFalse(widePlan.isNarrowMode)
        assertEquals("贡献领域分布", widePlan.title)
        assertEquals("6 个方向 · 另含其他 9 条", widePlan.subtitle)
    }

    @Test
    fun previewAndExport_shareIdenticalLayoutAndDomainHeaderCopyPlanOn9x16() {
        val snapshot = buildReal2026DomainSnapshot()
        val options = AnnualShareOptions(
            format = AnnualShareCardFormat.STORY_9_16,
            layoutPreset = AnnualShareCardLayoutEngine.LayoutPreset.DENSE_OVERVIEW,
            selectedBlocks = setOf(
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
                AnnualShareBlockId.ANNUAL_REJECTION_INSIGHTS,
            ),
        )
        // 预览路径（AnnualShareStudioV3）与导出路径（AnnualReportShareExporter）均调用同一布局引擎
        val previewLayout = AnnualShareCardLayoutEngine.layout(snapshot, options)
        val exportLayout = AnnualShareCardLayoutEngine.layout(snapshot, options.copy(pageIndex = 0))
        val previewBlock = previewLayout.pages.flatMap { it.blocks }.first { it.blockId == AnnualShareBlockId.DOMAIN_VINYL }
        val exportBlock = exportLayout.pages.flatMap { it.blocks }.first { it.blockId == AnnualShareBlockId.DOMAIN_VINYL }
        assertEquals(previewBlock.rect.width, exportBlock.rect.width, 0.01f)

        val isCompactW = previewBlock.rect.width < 600f
        val padX = if (isCompactW) 24f else 36f
        val previewInnerW = (previewBlock.rect.width - padX * 2f).coerceAtLeast(120f)
        val exportInnerW = (exportBlock.rect.width - padX * 2f).coerceAtLeast(120f)
        val previewPlan = AnnualCanvasRenderer.resolveDomainHeaderCopyPlan(snapshot, previewInnerW, isCompactW)
        val exportPlan = AnnualCanvasRenderer.resolveDomainHeaderCopyPlan(snapshot, exportInnerW, isCompactW)

        assertEquals(previewPlan, exportPlan)
        assertTrue(previewPlan.isNarrowMode)
        assertEquals("贡献领域", exportPlan.title)
        assertEquals("6类 · 其他9", exportPlan.subtitle)
    }

    @Test
    fun exportCacheKey_includesRendererCacheVersionToPreventStalePreUpgradePng() {
        val snapshot = buildReal2026DomainSnapshot()
        val basePalette = AnnualShareCardPalette(
            isDark = false,
            backgroundArgb = 0xFFF7F5F0.toInt(),
            surfaceArgb = 0xFFFFFFFF.toInt(),
            surfaceElevatedArgb = 0xFFFFFFFF.toInt(),
            primaryArgb = 0xFF3E6B48.toInt(),
            secondaryArgb = 0xFF8B6F47.toInt(),
            tertiaryArgb = 0xFF4A6D8C.toInt(),
            onBackgroundArgb = 0xFF1A1C19.toInt(),
            onSurfaceMutedArgb = 0xFF5A5F57.toInt(),
        )
        val palette = AnnualShareCardPalette.resolve(AnnualShareTheme.DAYLIGHT_PAPER, basePalette)
        val options = AnnualShareOptions(
            format = AnnualShareCardFormat.STORY_9_16,
            layoutPreset = AnnualShareCardLayoutEngine.LayoutPreset.DENSE_OVERVIEW,
        )
        val keyCurrent = AnnualReportShareExporter.buildCacheKey(snapshot, palette, options)
        val keySame = AnnualReportShareExporter.buildCacheKey(snapshot, palette, options)
        val keyOldRenderer = AnnualReportShareExporter.buildCacheKey(
            snapshot = snapshot,
            palette = palette,
            options = options,
            rendererVersion = "legacy_r7_2_no_version",
        )
        assertEquals(keyCurrent, keySame)
        assertNotEquals(keyOldRenderer, keyCurrent)
    }

    @Test
    fun rejectionTopRenderPlan_16x9Page3ArchiveUsesTwoColumnThreePlusTwoGrid() {
        val insights = buildReal2026RejectionInsights()
        val snapshot = buildReal2026DomainSnapshot()
        val options = AnnualShareOptions(
            format = AnnualShareCardFormat.LANDSCAPE_16_9,
            layoutPreset = AnnualShareCardLayoutEngine.LayoutPreset.ARCHIVE,
            selectedBlocks = AnnualShareBlockId.entries.toSet(),
            rejectionInsights = insights,
        )
        val layout = AnnualShareCardLayoutEngine.layout(snapshot, options)
        val rejBlock = layout.pages.flatMap { it.blocks }.first { it.blockId == AnnualShareBlockId.ANNUAL_REJECTION_INSIGHTS }
        val rectW = rejBlock.rect.width
        val rectH = rejBlock.rect.height
        // 复现 AnnualShareExtensionsRenderer.drawRejectionInsightsBlock 的实际可用列表高度计算
        val availListH = (rectH - 269f).coerceAtLeast(100f)
        val plan = AnnualShareExtensionsRenderer.resolveRejectionTopRenderPlan(
            insights = insights,
            rectWidth = rectW,
            rectHeight = rectH,
            availListH = availListH,
            isSquare = false,
            isTallStandalone = false,
            isCompactW = rectW < 600f,
            isUltraNarrow = rectW < 420f,
        )
        assertTrue("16:9 P3 典藏清单应进入 2×3 双列网格 (rectW=$rectW, rectH=$rectH, availListH=$availListH)", plan.twoColumn)
        assertEquals(5, plan.items.size)
        assertEquals(listOf(128, 59, 56, 24, 19), plan.items.map { it.count })
        val leftCount = (plan.items.size + 1) / 2
        val rightCount = plan.items.size - leftCount
        assertEquals(3, leftCount)
        assertEquals(2, rightCount)
        assertEquals(301, insights.explicitCount)
        assertEquals(71, insights.unspecifiedCount)
        assertEquals(372, insights.archivedNoticeCount)
    }
}
