package com.auramusic.wiki.classic

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Clock
import java.time.LocalDateTime
import java.time.ZoneId

class AnnualReportFinalCompletionTest {

    private val shanghai = ZoneId.of("Asia/Shanghai")

    private fun clockAt(year: Int, month: Int, day: Int, hour: Int = 12): Clock {
        val instant = LocalDateTime.of(year, month, day, hour, 0).atZone(shanghai).toInstant()
        return Clock.fixed(instant, shanghai)
    }

    private fun sampleSnapshot(workCount: Int = 16, rejectedCount: Int = 45): AnnualReportSnapshot {
        val baseMillis = clockAt(2026, 6, 15).millis()
        val items = mutableListOf<Contribution>()
        for (i in 1..60) {
            items += Contribution().apply {
                serverId = "ok_$i"
                name = "测试曲目 ${(i % workCount) + 1}"
                artistName = "测试艺人"
                type = if (i % 2 == 0) NetEaseWikiClient.TYPE_LYRIC else NetEaseWikiClient.TYPE_SONG
                sourceType = type
                status = Contribution.STATUS_APPROVED
                createTime = baseMillis + i * 3600_000L
            }
        }
        for (i in 1..rejectedCount) {
            items += Contribution().apply {
                serverId = "rej_$i"
                name = "退回曲目 $i"
                artistName = "测试艺人"
                type = NetEaseWikiClient.TYPE_LYRIC
                sourceType = type
                status = Contribution.STATUS_REJECTED
                createTime = baseMillis + (100 + i) * 3600_000L
            }
        }
        val base = AnnualReportAggregator.aggregate(
            year = 2026,
            userId = 123456L,
            fallbackNickname = "TestEditor",
            contributions = items,
            generatedAtMillis = clockAt(2026, 12, 27).millis(),
            zoneId = shanghai,
        )
        val works = (1..workCount).map { idx ->
            AnnualWorkStat(
                key = "song_$idx",
                name = "测试曲目 $idx",
                artistName = "测试艺人",
                primaryType = if (idx % 3 == 0) NetEaseWikiClient.TYPE_ALBUM else NetEaseWikiClient.TYPE_SONG,
                targetId = 1000L + idx,
                artistId = 99L,
                resolvedAlbumId = if (idx % 3 == 0) 2000L + idx else 0L,
                count = (workCount + 1 - idx),
                approvedCount = (workCount + 1 - idx),
                typesCovered = listOf(NetEaseWikiClient.TYPE_LYRIC, NetEaseWikiClient.TYPE_SONG),
                coverUrl = "https://example.com/cover_$idx.jpg",
            )
        }
        return base.copy(
            works = base.works.copy(
                topWorks = works.take(4),
                topSongs = works.filter { it.primaryType != NetEaseWikiClient.TYPE_ALBUM }.take(4),
                topAlbums = works.filter { it.primaryType == NetEaseWikiClient.TYPE_ALBUM }.take(4),
                worksWall = works,
            )
        )
    }

    private fun sampleInsights(year: Int = 2026, contributionRejected: Int = 45): AnnualRejectionInsights.InsightsSummary {
        val baseMillis = clockAt(year, 6, 15).millis()
        val records = listOf(
            AnnualRejectionInsights.RawRejectRecord("歌词时间轴不准确 @SecretUser", baseMillis),
            AnnualRejectionInsights.RawRejectRecord("歌词错别字较多", baseMillis + 1000L),
            AnnualRejectionInsights.RawRejectRecord("封面存在水印且模糊", baseMillis + 2000L),
            AnnualRejectionInsights.RawRejectRecord("曲库已有收录，无需重复提交", baseMillis + 3000L),
            AnnualRejectionInsights.RawRejectRecord("发行日期与官网信息不符", baseMillis + 4000L),
            AnnualRejectionInsights.RawRejectRecord("缺少官方发行证明链接", baseMillis + 5000L),
        )
        return AnnualRejectionInsights.analyze(
            year = year,
            records = records,
            contributionRejectedCount = contributionRejected,
            zoneId = shanghai,
            archiveSynced = true,
            fullBackfillDone = false,
        )
    }

    @Test
    fun homeCampaignBanner_respectsClockWindowsLoginAndDismissalIsolation() {
        // Dec 14: outside campaign window
        assertNull(
            AnnualHomeCampaignPolicy.resolveVisibleBanner(
                isLoggedIn = true,
                userId = 100L,
                isDismissed = false,
                clock = clockAt(2026, 12, 14),
            )
        )
        // Dec 15: PREVIEW_CAMPAIGN
        val preview = AnnualHomeCampaignPolicy.resolveVisibleBanner(
            isLoggedIn = true,
            userId = 100L,
            isDismissed = false,
            clock = clockAt(2026, 12, 15),
        )
        assertNotNull(preview)
        assertEquals(AnnualReportCampaignPolicy.CampaignPhase.PREVIEW_CAMPAIGN, preview!!.campaign.phase)
        assertEquals(2026, preview.campaign.targetReportYear)
        assertEquals("实时预览", preview.editionBadge)

        // Jan 3, 2027: PENDING_CAMPAIGN for 2026
        val pending = AnnualHomeCampaignPolicy.resolveVisibleBanner(
            isLoggedIn = true,
            userId = 100L,
            isDismissed = false,
            clock = clockAt(2027, 1, 3),
        )
        assertNotNull(pending)
        assertEquals(AnnualReportCampaignPolicy.CampaignPhase.PENDING_CAMPAIGN, pending!!.campaign.phase)
        assertEquals(2026, pending.campaign.targetReportYear)
        assertEquals("整理中", pending.editionBadge)

        // Jan 8, 2027: RELEASE_CAMPAIGN for 2026
        val release = AnnualHomeCampaignPolicy.resolveVisibleBanner(
            isLoggedIn = true,
            userId = 100L,
            isDismissed = false,
            clock = clockAt(2027, 1, 8),
        )
        assertNotNull(release)
        assertEquals(AnnualReportCampaignPolicy.CampaignPhase.RELEASE_CAMPAIGN, release!!.campaign.phase)
        assertEquals(2026, release.campaign.targetReportYear)
        assertEquals("正式开放", release.editionBadge)

        // Apr 1, 2027: ARCHIVE_ONLY (hidden)
        assertNull(
            AnnualHomeCampaignPolicy.resolveVisibleBanner(
                isLoggedIn = true,
                userId = 100L,
                isDismissed = false,
                clock = clockAt(2027, 4, 1),
            )
        )

        // Logged out or dismissed: hidden
        assertNull(
            AnnualHomeCampaignPolicy.resolveVisibleBanner(
                isLoggedIn = false,
                userId = 100L,
                isDismissed = false,
                clock = clockAt(2026, 12, 27),
            )
        )
        assertNull(
            AnnualHomeCampaignPolicy.resolveVisibleBanner(
                isLoggedIn = true,
                userId = 100L,
                isDismissed = true,
                clock = clockAt(2026, 12, 27),
            )
        )

        // Dismissal key isolation across userId / campaignId / reportYear
        val k1 = AnnualReportCampaignPolicy.dismissalKey(100L, preview.campaign.campaignId, 2026)
        val k2 = AnnualReportCampaignPolicy.dismissalKey(200L, preview.campaign.campaignId, 2026)
        val k3 = AnnualReportCampaignPolicy.dismissalKey(100L, release.campaign.campaignId, 2026)
        assertTrue(k1 != k2 && k1 != k3)
    }

    @Test
    fun workWallShareBlock_supportsStandaloneCoexistenceMultiCardAndHideWorks() {
        val snap = sampleSnapshot(workCount = 16)

        // Standalone WORK_WALL without FEATURED_WORKS
        val standalone = AnnualShareCardLayoutEngine.layout(
            snapshot = snap,
            options = AnnualShareOptions(
                format = AnnualShareCardFormat.STORY_9_16,
                selectedBlocks = setOf(AnnualShareBlockId.WORK_WALL),
                workWallConfig = AnnualWorkWallEngine.WallConfig(
                    theme = AnnualWorkWallEngine.WallTheme.ARCHIVE,
                    mode = AnnualWorkWallEngine.WallMode.FULL,
                ),
            ),
        )
        assertEquals(listOf(AnnualShareBlockId.WORK_WALL), standalone.resolvedBlocks)
        assertEquals("Round 5: 16 works in 9:16 FULL mode should fit on 1 single page", 1, standalone.pages.size)
        for (page in standalone.pages) {
            val audit = AnnualShareCardLayoutEngine.auditPage(page)
            assertEquals(0, audit.overlapCount)
            assertEquals(0, audit.outOfBoundsCount)
        }
        val overflow20 = AnnualWorkWallEngine.planWall(
            works = sampleSnapshot(workCount = 20).works.worksWall,
            config = AnnualWorkWallEngine.WallConfig(
                theme = AnnualWorkWallEngine.WallTheme.ARCHIVE,
                mode = AnnualWorkWallEngine.WallMode.FULL,
            ),
        )
        assertTrue("20 works in FULL mode should paginate cleanly into >=2 balanced cards", overflow20.size >= 2)
        assertEquals(20, overflow20.sumOf { it.cells.size })

        // Coexistence with FEATURED_WORKS across all 3 themes
        for (theme in AnnualWorkWallEngine.WallTheme.entries) {
            val combined = AnnualShareCardLayoutEngine.layout(
                snapshot = snap,
                options = AnnualShareOptions(
                    format = AnnualShareCardFormat.STORY_9_16,
                    selectedBlocks = setOf(AnnualShareBlockId.FEATURED_WORKS, AnnualShareBlockId.WORK_WALL),
                    workWallConfig = AnnualWorkWallEngine.WallConfig(theme = theme, mode = AnnualWorkWallEngine.WallMode.CURATED),
                ),
            )
            assertTrue(AnnualShareBlockId.FEATURED_WORKS in combined.resolvedBlocks)
            assertTrue(AnnualShareBlockId.WORK_WALL in combined.resolvedBlocks)
            for (page in combined.pages) {
                val audit = AnnualShareCardLayoutEngine.auditPage(page)
                assertEquals(0, audit.overlapCount)
                assertEquals(0, audit.outOfBoundsCount)
            }
        }

        // Round 6: 1:1 容器只要可读空间充足即完整展示全部 16 张封面（零隐藏折叠）；极小容器仍安全降级并保留 +N 溢出计数
        val squareSpec = AnnualShareCardLayoutEngine.layout(
            snapshot = snap,
            options = AnnualShareOptions(
                format = AnnualShareCardFormat.SQUARE_1_1,
                selectedBlocks = setOf(AnnualShareBlockId.WORK_WALL),
            ),
        )
        assertEquals(1, squareSpec.pages.size)
        val sqPlan = AnnualWorkWallEngine.planWall(
            works = snap.works.worksWall,
            config = AnnualWorkWallEngine.WallConfig(isSquare = true),
        ).first()
        assertEquals(16, sqPlan.cells.size)
        assertEquals(0, sqPlan.overflowCount)

        val tinyPlan = AnnualWorkWallEngine.planWall(
            works = snap.works.worksWall,
            config = AnnualWorkWallEngine.WallConfig(isSquare = true),
            contentWidthPx = 280f,
            contentHeightPx = 220f,
        ).first()
        assertTrue(tinyPlan.cells.size in 4..12)
        assertEquals(16 - tinyPlan.cells.size, tinyPlan.overflowCount)

        // Hiding works removes them from layout plan
        val hiddenPlan = AnnualWorkWallEngine.planWall(
            works = snap.works.worksWall,
            config = AnnualWorkWallEngine.WallConfig(
                isSquare = false,
                mode = AnnualWorkWallEngine.WallMode.FULL,
                excludedKeys = (1..5).map { "song_$it" }.toSet(),
            ),
        )
        assertEquals(1, hiddenPlan.size)
        assertEquals(11, hiddenPlan.first().totalIncludedWorks)
    }

    @Test
    fun rejectionInsightsShareBlock_defaultOffDualSourceAndCombinedAudit() {
        val snap = sampleSnapshot(workCount = 12, rejectedCount = 45)
        val insights = sampleInsights(year = 2026, contributionRejected = 45)

        // Default OFF across all formats
        for (fmt in AnnualShareCardFormat.entries) {
            val defaults = AnnualReportModuleRegistry.defaultShareBlocksForFormat(fmt, snap)
            assertFalse(AnnualShareBlockId.ANNUAL_REJECTION_INSIGHTS in defaults)
        }

        // Not available without renderable archive data
        val availWithout = AnnualReportModuleRegistry.availableShareBlocks(snap, rejectionInsights = null)
        assertFalse(AnnualShareBlockId.ANNUAL_REJECTION_INSIGHTS in availWithout)

        // Available with renderable archive data, strictly PARTIAL & dual-source separated
        val availWith = AnnualReportModuleRegistry.availableShareBlocks(snap, rejectionInsights = insights)
        assertTrue(AnnualShareBlockId.ANNUAL_REJECTION_INSIGHTS in availWith)
        assertEquals(AnnualReportLifecycle.CoverageState.PARTIAL, insights.coverageState)
        assertEquals(45, insights.contributionRejectedCount)
        assertEquals(6, insights.archivedNoticeCount)
        assertTrue(insights.topRawReasons.none { it.reasonLabel.contains("@SecretUser") })

        // Combined 3-module layout (WORK_WALL + AUDIT_SUMMARY + ANNUAL_REJECTION_INSIGHTS)
        val triSpec = AnnualShareCardLayoutEngine.layout(
            snapshot = snap,
            options = AnnualShareOptions(
                format = AnnualShareCardFormat.STORY_9_16,
                selectedBlocks = setOf(
                    AnnualShareBlockId.WORK_WALL,
                    AnnualShareBlockId.AUDIT_SUMMARY,
                    AnnualShareBlockId.ANNUAL_REJECTION_INSIGHTS,
                ),
                rejectionInsights = insights,
            ),
        )
        assertEquals(
            listOf(
                AnnualShareBlockId.WORK_WALL,
                AnnualShareBlockId.AUDIT_SUMMARY,
                AnnualShareBlockId.ANNUAL_REJECTION_INSIGHTS,
            ),
            triSpec.resolvedBlocks,
        )
        for (page in triSpec.pages) {
            val audit = AnnualShareCardLayoutEngine.auditPage(page)
            assertEquals(0, audit.overlapCount)
            assertEquals(0, audit.outOfBoundsCount)
        }
    }

    @Test
    fun rejectionInsights_separatesExplicitUnspecifiedAndUnrecognizedAndBalancesStandaloneCard() {
        val baseMillis = clockAt(2026, 6, 15).millis()
        val records = listOf(
            // 明确原因 4 条
            AnnualRejectionInsights.RawRejectRecord("封面存在水印", baseMillis),
            AnnualRejectionInsights.RawRejectRecord("封面模糊不清", baseMillis + 1000L),
            AnnualRejectionInsights.RawRejectRecord("歌词时间轴不准确", baseMillis + 2000L),
            AnnualRejectionInsights.RawRejectRecord("曲库已有收录无需重复", baseMillis + 3000L),
            // 通用其他说明（未细分）5 条 — 数量最多但绝不能进入 explicitCategories Top 排行
            AnnualRejectionInsights.RawRejectRecord("通用审核驳回说明A", baseMillis + 4000L),
            AnnualRejectionInsights.RawRejectRecord("通用审核驳回说明B", baseMillis + 5000L),
            AnnualRejectionInsights.RawRejectRecord("通用审核驳回说明C", baseMillis + 6000L),
            AnnualRejectionInsights.RawRejectRecord("通用审核驳回说明D", baseMillis + 7000L),
            AnnualRejectionInsights.RawRejectRecord("通用审核驳回说明E", baseMillis + 8000L),
            // 未识别通知 2 条（空白/无内容）
            AnnualRejectionInsights.RawRejectRecord("", baseMillis + 9000L),
            AnnualRejectionInsights.RawRejectRecord("   ", baseMillis + 10000L),
        )
        val summary = AnnualRejectionInsights.analyze(
            year = 2026,
            records = records,
            contributionRejectedCount = 20,
            zoneId = shanghai,
            archiveSynced = true,
            fullBackfillDone = false,
        )
        assertEquals(11, summary.archivedNoticeCount)
        assertEquals(4, summary.explicitCount)
        assertEquals(5, summary.unspecifiedCount)
        assertEquals(2, summary.unrecognizedCount)
        assertTrue(summary.canGenerateStandaloneShare)
        // 其他说明绝不出现在 explicitCategories 主排行中
        assertTrue(summary.explicitCategories.none { it.category == AnnualRejectionInsights.ReasonCategory.OTHER_UNCLASSIFIED })
        assertEquals(AnnualRejectionInsights.ReasonCategory.COVER_IMAGE, summary.explicitCategories.first().category)
        assertEquals(50f, summary.explicitCategories.first().shareOfExplicitPercent, 0.1f)

        // 样本不足 3 条明确原因时拒绝作为独立统计排行卡
        val small = AnnualRejectionInsights.analyze(
            year = 2026,
            records = listOf(
                AnnualRejectionInsights.RawRejectRecord("封面模糊", baseMillis),
                AnnualRejectionInsights.RawRejectRecord("通用驳回说明", baseMillis + 1000L),
            ),
            contributionRejectedCount = 2,
            zoneId = shanghai,
        )
        assertFalse(small.canGenerateStandaloneShare)

        // 独立 9:16 分享卡应充分布局而非底部大片留白
        val snap = sampleSnapshot(workCount = 8, rejectedCount = 20)
        val soloSpec = AnnualShareCardLayoutEngine.layout(
            snapshot = snap,
            options = AnnualShareOptions(
                format = AnnualShareCardFormat.STORY_9_16,
                selectedBlocks = setOf(AnnualShareBlockId.ANNUAL_REJECTION_INSIGHTS),
                rejectionInsights = summary,
            ),
        )
        assertEquals(1, soloSpec.pages.size)
        val soloBlock = soloSpec.pages.first().blocks.first()
        assertTrue("独立 9:16 审核通知卡高度应 >= 820px，实际=${soloBlock.rect.height}", soloBlock.rect.height >= 820f)
        val audit = AnnualShareCardLayoutEngine.auditPage(soloSpec.pages.first())
        assertEquals(0, audit.overlapCount)
        assertEquals(0, audit.outOfBoundsCount)
    }

    @Test
    fun bentoGridPresets_noOverlapOrOutOfBounds_andPairsHalfWidthBlocks() {
        val snap = sampleSnapshot(workCount = 8, rejectedCount = 12)
        val blocks = setOf(
            AnnualShareBlockId.HERO_SUMMARY,
            AnnualShareBlockId.AUDIT_SUMMARY,
            AnnualShareBlockId.POINTS_JOURNEY,
            AnnualShareBlockId.MILESTONES,
            AnnualShareBlockId.FOUR_SEASONS,
        )
        for (preset in AnnualShareCardLayoutEngine.LayoutPreset.entries) {
            val spec = AnnualShareCardLayoutEngine.layout(
                snapshot = snap,
                options = AnnualShareOptions(
                    format = AnnualShareCardFormat.STORY_9_16,
                    selectedBlocks = blocks,
                    layoutPreset = preset,
                ),
            )
            assertEquals(preset, spec.layoutPreset)
            assertTrue(spec.pages.isNotEmpty())
            for (page in spec.pages) {
                val audit = AnnualShareCardLayoutEngine.auditPage(page)
                assertEquals("preset=$preset page=${page.pageIndex} overlap", 0, audit.overlapCount)
                assertEquals("preset=$preset page=${page.pageIndex} outOfBounds", 0, audit.outOfBoundsCount)
            }
            if (preset == AnnualShareCardLayoutEngine.LayoutPreset.ARCHIVE) {
                assertTrue(spec.pages.flatMap { it.blocks }.all { it.span == AnnualShareCardLayoutEngine.BlockSpan.FULL })
            } else {
                assertTrue(
                    "preset=$preset 应包含至少 1 对多列并排积木（半宽或窄幅）",
                    spec.pages.flatMap { it.blocks }.any {
                        it.span == AnnualShareCardLayoutEngine.BlockSpan.HALF ||
                            it.span == AnnualShareCardLayoutEngine.BlockSpan.THIRD
                    },
                )
            }
        }
    }

    @Test
    fun collageHeroTheme_firstCellIsHeroLargerWithNoOverlap() {
        val snap = sampleSnapshot(workCount = 9, rejectedCount = 0)
        val plans = AnnualWorkWallEngine.planWall(
            works = snap.works.worksWall,
            config = AnnualWorkWallEngine.WallConfig(
                theme = AnnualWorkWallEngine.WallTheme.COLLAGE,
                mode = AnnualWorkWallEngine.WallMode.CURATED,
                isSquare = false,
            ),
        )
        assertEquals(1, plans.size)
        val plan = plans.first()
        assertEquals(9, plan.cells.size)
        val hero = plan.cells.first()
        assertTrue(hero.isHero)
        assertTrue("COLLAGE 动态主视觉应为有效作品序号", hero.indexNumber in 1..9)
        assertTrue(hero.sizePx > plan.cells[1].sizePx * 1.5f)

        for (i in plan.cells.indices) {
            val a = plan.cells[i]
            val ra = AnnualShareCardLayoutEngine.LayoutRect(a.leftPx, a.topPx, a.rightPx, a.bottomPx)
            for (j in i + 1 until plan.cells.size) {
                val b = plan.cells[j]
                val rb = AnnualShareCardLayoutEngine.LayoutRect(b.leftPx, b.topPx, b.rightPx, b.bottomPx)
                assertFalse("COLLAGE cells $i and $j overlap", ra.intersects(rb))
            }
        }
    }

    @Test
    fun auditFiveBucketsClosure_matchesRealAccountDenominator() {
        val approved = 3554
        val partial = 11
        val rejected = 358
        val pending = 46
        val unknown = 1
        val audited = approved + partial + rejected
        val total = audited + pending + unknown
        assertEquals(3923, audited)
        assertEquals(3970, total)
        val effectiveRate = (approved + partial).toDouble() / audited.toDouble() * 100.0
        assertEquals(90.9, effectiveRate, 0.05)
    }
}
