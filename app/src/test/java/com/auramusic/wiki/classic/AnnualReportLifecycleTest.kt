package com.auramusic.wiki.classic

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

class AnnualReportLifecycleTest {

    private val shanghai: ZoneId = AnnualReportLifecycle.DEFAULT_REPORT_ZONE_ID

    private fun instantAt(year: Int, month: Int, day: Int, hour: Int = 12, minute: Int = 0, second: Int = 0, zone: ZoneId = shanghai): Instant =
        LocalDateTime.of(year, month, day, hour, minute, second).atZone(zone).toInstant()

    @Test
    fun editionState_coversAllBoundaryDates() {
        // 2026-12-27 -> PREVIEW
        assertEquals(
            AnnualReportLifecycle.EditionState.PREVIEW,
            AnnualReportLifecycle.computeEditionState(2026, instantAt(2026, 12, 27).toEpochMilli(), shanghai),
        )
        // 2026-12-31 23:59:59 -> still PREVIEW
        assertEquals(
            AnnualReportLifecycle.EditionState.PREVIEW,
            AnnualReportLifecycle.computeEditionState(2026, instantAt(2026, 12, 31, 23, 59, 59).toEpochMilli(), shanghai),
        )
        // 2027-01-01 00:00:00 -> CLOSED_PENDING (settle period starts)
        assertEquals(
            AnnualReportLifecycle.EditionState.CLOSED_PENDING,
            AnnualReportLifecycle.computeEditionState(2026, instantAt(2027, 1, 1, 0, 0, 0).toEpochMilli(), shanghai),
        )
        // 2027-01-07 23:59:59 -> still CLOSED_PENDING
        assertEquals(
            AnnualReportLifecycle.EditionState.CLOSED_PENDING,
            AnnualReportLifecycle.computeEditionState(2026, instantAt(2027, 1, 7, 23, 59, 59).toEpochMilli(), shanghai),
        )
        // 2027-01-08 00:00:00 -> PUBLISHED (complete)
        assertEquals(
            AnnualReportLifecycle.EditionState.PUBLISHED,
            AnnualReportLifecycle.computeEditionState(2026, instantAt(2027, 1, 8, 0, 0, 0).toEpochMilli(), shanghai, isComplete = true),
        )
        // 2027-03-31 23:59:59 -> PUBLISHED
        assertEquals(
            AnnualReportLifecycle.EditionState.PUBLISHED,
            AnnualReportLifecycle.computeEditionState(2026, instantAt(2027, 3, 31, 23, 59, 59).toEpochMilli(), shanghai, isComplete = true),
        )
        // 2027-04-01 00:00:00 -> ARCHIVED
        assertEquals(
            AnnualReportLifecycle.EditionState.ARCHIVED,
            AnnualReportLifecycle.computeEditionState(2026, instantAt(2027, 4, 1, 0, 0, 0).toEpochMilli(), shanghai, isComplete = true),
        )
    }

    @Test
    fun campaignPolicy_coversAllSevenBoundaryDates() {
        fun eval(y: Int, m: Int, d: Int, h: Int = 12, min: Int = 0, sec: Int = 0) =
            AnnualReportCampaignPolicy.evaluate(
                clock = Clock.fixed(instantAt(y, m, d, h, min, sec), shanghai),
                zoneId = shanghai,
            )

        // 2026-12-27 -> PREVIEW_CAMPAIGN for 2026
        val dec27 = eval(2026, 12, 27)
        assertEquals(AnnualReportCampaignPolicy.CampaignPhase.PREVIEW_CAMPAIGN, dec27.phase)
        assertEquals(2026, dec27.targetReportYear)
        assertTrue(dec27.showBanner)

        // 2026-12-31 23:59:59 -> PREVIEW_CAMPAIGN for 2026
        val dec31 = eval(2026, 12, 31, 23, 59, 59)
        assertEquals(AnnualReportCampaignPolicy.CampaignPhase.PREVIEW_CAMPAIGN, dec31.phase)
        assertEquals(2026, dec31.targetReportYear)

        // 2027-01-01 00:00:00 -> PENDING_CAMPAIGN for 2026
        val jan1 = eval(2027, 1, 1, 0, 0, 0)
        assertEquals(AnnualReportCampaignPolicy.CampaignPhase.PENDING_CAMPAIGN, jan1.phase)
        assertEquals(2026, jan1.targetReportYear)
        assertTrue(jan1.showBanner)

        // 2027-01-07 -> PENDING_CAMPAIGN for 2026
        val jan7 = eval(2027, 1, 7, 23, 59, 59)
        assertEquals(AnnualReportCampaignPolicy.CampaignPhase.PENDING_CAMPAIGN, jan7.phase)
        assertEquals(2026, jan7.targetReportYear)

        // 2027-01-08 -> RELEASE_CAMPAIGN for 2026
        val jan8 = eval(2027, 1, 8, 0, 0, 0)
        assertEquals(AnnualReportCampaignPolicy.CampaignPhase.RELEASE_CAMPAIGN, jan8.phase)
        assertEquals(2026, jan8.targetReportYear)
        assertTrue(jan8.showBanner)

        // 2027-03-31 -> RELEASE_CAMPAIGN for 2026
        val mar31 = eval(2027, 3, 31, 23, 59, 59)
        assertEquals(AnnualReportCampaignPolicy.CampaignPhase.RELEASE_CAMPAIGN, mar31.phase)
        assertEquals(2026, mar31.targetReportYear)
        assertTrue(mar31.showBanner)

        // 2027-04-01 -> ARCHIVE_ONLY (banner hidden, permanent archive still accessible)
        val apr1 = eval(2027, 4, 1, 0, 0, 0)
        assertEquals(AnnualReportCampaignPolicy.CampaignPhase.ARCHIVE_ONLY, apr1.phase)
        assertEquals(2027, apr1.targetReportYear)
        assertFalse(apr1.showBanner)
    }

    @Test
    fun yearRange_handlesLeapYearDstAndCrossTimezoneInvariance() {
        val leap2024 = AnnualReportLifecycle.yearRange(2024, shanghai)
        assertEquals(366L, (leap2024.endMillis - leap2024.startMillis) / 86_400_000L)
        val normal2026 = AnnualReportLifecycle.yearRange(2026, shanghai)
        assertEquals(365L, (normal2026.endMillis - normal2026.startMillis) / 86_400_000L)

        // DST zone (America/New_York) still yields exact [Jan 1 00:00, next Jan 1 00:00)
        val nyZone = ZoneId.of("America/New_York")
        val ny2026 = AnnualReportLifecycle.yearRange(2026, nyZone)
        val justBeforeEnd = LocalDateTime.of(2026, 12, 31, 23, 59, 59).atZone(nyZone).toInstant().toEpochMilli()
        val exactNextStart = LocalDateTime.of(2027, 1, 1, 0, 0, 0).atZone(nyZone).toInstant().toEpochMilli()
        assertTrue(ny2026.contains(justBeforeEnd))
        assertFalse(ny2026.contains(exactNextStart))

        // Timezone invariance: 2026-12-31 23:30 Asia/Shanghai is inside 2026 under Asia/Shanghai,
        // even if caller's device is in UTC or Los Angeles.
        val shanghaiRange = AnnualReportLifecycle.yearRange(2026, shanghai)
        val shanghaiDec31 = instantAt(2026, 12, 31, 23, 30, 0, shanghai).toEpochMilli()
        val shanghaiJan1 = instantAt(2027, 1, 1, 0, 0, 0, shanghai).toEpochMilli()
        assertTrue(shanghaiRange.contains(shanghaiDec31))
        assertFalse(shanghaiRange.contains(shanghaiJan1))
    }

    @Test
    fun futureDayAndElapsedMonths_distinguishFutureFromNoActivity() {
        val nov15 = instantAt(2026, 11, 15).toEpochMilli()
        assertFalse(AnnualReportLifecycle.isFutureDayOfYear(2026, LocalDate.of(2026, 11, 15).dayOfYear, nov15, shanghai))
        assertTrue(AnnualReportLifecycle.isFutureDayOfYear(2026, LocalDate.of(2026, 11, 16).dayOfYear, nov15, shanghai))
        assertEquals(11, AnnualReportLifecycle.elapsedMonthCount(2026, nov15, shanghai))
        assertEquals(12, AnnualReportLifecycle.elapsedMonthCount(2025, nov15, shanghai))
    }

    @Test
    fun yearIndex_discoversOnlyMatchingAccountYears() {
        val tempDir: File = Files.createTempDirectory("annual_year_index_test").toFile()
        try {
            File(tempDir, "snapshot_1001_2026.json").writeText("{}")
            File(tempDir, "snapshot_1001_2024.json").writeText("{}")
            File(tempDir, "snapshot_2002_2025.json").writeText("{}")
            File(tempDir, "other_file.txt").writeText("{}")

            val years1001 = AnnualReportYearIndex.discoverCachedYears(tempDir, 1001L)
            val years2002 = AnnualReportYearIndex.discoverCachedYears(tempDir, 2002L)
            assertEquals(listOf(2026, 2024), years1001)
            assertEquals(listOf(2025), years2002)
        } finally {
            tempDir.deleteRecursively()
        }
    }
}
