package com.auramusic.wiki.classic

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneId

class AnnualRejectionInsightsTest {

    private val shanghai: ZoneId = AnnualReportLifecycle.DEFAULT_REPORT_ZONE_ID

    private fun ts(year: Int, month: Int, day: Int, hour: Int = 12): Long =
        LocalDateTime.of(year, month, day, hour, 0).atZone(shanghai).toInstant().toEpochMilli()

    @Test
    fun analyze_handlesZeroRejectedAndUnsyncedArchive() {
        val empty = AnnualRejectionInsights.analyze(
            year = 2026,
            records = emptyList(),
            contributionRejectedCount = 0,
            zoneId = shanghai,
        )
        assertEquals(AnnualReportLifecycle.CoverageState.EMPTY, empty.coverageState)
        assertFalse(empty.hasRenderableData)

        val unsynced = AnnualRejectionInsights.analyze(
            year = 2026,
            records = emptyList(),
            contributionRejectedCount = 12,
            zoneId = shanghai,
            archiveSynced = false,
        )
        assertEquals(AnnualReportLifecycle.CoverageState.UNAVAILABLE, unsynced.coverageState)
        assertEquals(12, unsynced.contributionRejectedCount)
        assertEquals(0, unsynced.archivedNoticeCount)
    }

    @Test
    fun analyze_classifiesAllSevenCategoriesAndPreservesRawReasons() {
        val records = listOf(
            AnnualRejectionInsights.RawRejectRecord("封面模糊有水印", ts(2026, 2, 10), RejectArchive.CAT_ALBUM),
            AnnualRejectionInsights.RawRejectRecord("封面尺寸不符合规范", ts(2026, 2, 11), RejectArchive.CAT_ALBUM),
            AnnualRejectionInsights.RawRejectRecord("歌词时间轴错位", ts(2026, 3, 5), RejectArchive.CAT_LYRIC),
            AnnualRejectionInsights.RawRejectRecord("曲库已有收录，重复提交", ts(2026, 4, 1), RejectArchive.CAT_ALBUM),
            AnnualRejectionInsights.RawRejectRecord("缺少官网发行证明依据", ts(2026, 5, 1), RejectArchive.CAT_FIX_ALBUM),
            AnnualRejectionInsights.RawRejectRecord("同名艺人关联错误", ts(2026, 6, 1), RejectArchive.CAT_FIX_ARTIST),
            AnnualRejectionInsights.RawRejectRecord("曲目发行日期与官方信息不符", ts(2026, 7, 1), RejectArchive.CAT_ALBUM),
            AnnualRejectionInsights.RawRejectRecord("特殊定制化审核驳回说明 @曲库小学妹", ts(2026, 8, 1), RejectArchive.CAT_OTHER),
            // 跨年噪声：2025-12-31 与 2027-01-01 必须被过滤
            AnnualRejectionInsights.RawRejectRecord("2025年旧记录", ts(2025, 12, 31, 23), RejectArchive.CAT_ALBUM),
            AnnualRejectionInsights.RawRejectRecord("2027年新记录", ts(2027, 1, 1, 0), RejectArchive.CAT_ALBUM),
        )

        val summary = AnnualRejectionInsights.analyze(
            year = 2026,
            records = records,
            contributionRejectedCount = 8,
            zoneId = shanghai,
            archiveSynced = true,
            fullBackfillDone = true,
        )

        assertEquals(AnnualReportLifecycle.CoverageState.AVAILABLE, summary.coverageState)
        assertEquals(8, summary.archivedNoticeCount)
        assertEquals(7, summary.categories.size)
        assertEquals(AnnualRejectionInsights.ReasonCategory.COVER_IMAGE, summary.categories.first().category)
        assertEquals(2, summary.categories.first().count)
        assertTrue(summary.topSuggestion.isNotBlank())
        assertEquals(3, summary.forSquareShare().size)
        assertEquals(8, summary.forStoryShare().size)
        // 验证脱敏：不得包含 @曲库小学妹
        assertTrue(summary.topRawReasons.none { it.reasonLabel.contains("@") })
    }

    @Test
    fun analyze_marksPartialWhenContributionRejectedExceedsArchive() {
        val records = listOf(
            AnnualRejectionInsights.RawRejectRecord("封面模糊", ts(2026, 5, 1), RejectArchive.CAT_ALBUM),
        )
        val summary = AnnualRejectionInsights.analyze(
            year = 2026,
            records = records,
            contributionRejectedCount = 25,
            zoneId = shanghai,
            archiveSynced = true,
            fullBackfillDone = true,
        )
        assertEquals(AnnualReportLifecycle.CoverageState.PARTIAL, summary.coverageState)
        assertEquals(1, summary.archivedNoticeCount)
        assertEquals(25, summary.contributionRejectedCount)
        assertTrue(summary.coverageNotice.contains("非全年提交全量"))
    }
}
