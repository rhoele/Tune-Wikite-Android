package com.auramusic.wiki.classic

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.nio.charset.StandardCharsets
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime

/**
 * 2026 云小编年度共建报告（Cloud Editor Wrapped）核心聚合、缓存、异常降级与性能单元测试。
 *
 * 覆盖全部 15 项必测场景，不触碰任何真实账号写操作。
 */
class AnnualReportTest {

    private val shanghai: ZoneId = ZoneId.of("Asia/Shanghai")
    private val utc: ZoneId = ZoneId.of("UTC")
    private val newYork: ZoneId = ZoneId.of("America/New_York")

    // ------------------------------------------------------------------
    // 1. 空年度记录
    // ------------------------------------------------------------------

    @Test
    fun emptyYearSkipsMetricPagesAndProducesHonestSnapshot() {
        val genAt = zdt(2026, 6, 15, 12, 0, shanghai)
        val snapshot = AnnualReportAggregator.aggregate(
            year = 2026,
            userId = 10001L,
            fallbackNickname = "小曲库",
            profile = CloudEditorClient.Profile().apply {
                level = 3
                totalPoints = 5000 // 当前总积分绝不能反推年度获得
                signDays = 20      // 当前连续签到绝不能反推年度签到
            },
            contributions = emptyList(),
            pointRecords = emptyList(),
            generatedAtMillis = genAt,
            zoneId = shanghai,
        )

        assertEquals(0, snapshot.totalContributions)
        assertEquals(0, snapshot.activeDaysCount)
        assertEquals(0, snapshot.longestStreakDays)
        assertEquals(0, snapshot.audit.auditedCount)
        assertNull(snapshot.audit.strictApprovalRate)
        assertNull(snapshot.audit.effectiveApprovalRate)
        assertFalse(snapshot.points.available)
        assertEquals(0, snapshot.points.earnedPoints)
        assertFalse(snapshot.isFinalEdition)
        assertEquals(12, snapshot.monthlyStats.size)

        val pages = AnnualReportAggregator.storyPages(snapshot)
        assertEquals(listOf(AnnualStoryPage.COVER, AnnualStoryPage.SHARE_FINALE), pages)
    }

    // ------------------------------------------------------------------
    // 2. 只有一条记录
    // ------------------------------------------------------------------

    @Test
    fun singleRecordAggregatesAccurately() {
        val ts = zdt(2026, 3, 8, 19, 30, shanghai)
        val item = contrib(
            id = "s1",
            name = "夜曲",
            artist = "周杰伦",
            type = NetEaseWikiClient.TYPE_SONG,
            status = Contribution.STATUS_APPROVED,
            createTime = ts,
            yunbei = 5,
        )
        val snapshot = AnnualReportAggregator.aggregate(
            year = 2026,
            userId = 10002L,
            contributions = listOf(item),
            generatedAtMillis = zdt(2026, 12, 20, 10, 0, shanghai),
            zoneId = shanghai,
        )

        assertEquals(1, snapshot.totalContributions)
        assertEquals(1, snapshot.activeDaysCount)
        assertEquals(1, snapshot.longestStreakDays)
        assertEquals(3, snapshot.peakMonth)
        assertEquals(1, snapshot.peakMonthCount)
        assertEquals(1, snapshot.peakDayCount)
        assertEquals(1, snapshot.audit.approvedCount)
        assertEquals(1, snapshot.audit.auditedCount)
        assertEquals(1.0f, snapshot.audit.strictApprovalRate!!, 0.0001f)
        assertEquals(1.0f, snapshot.audit.effectiveApprovalRate!!, 0.0001f)
        assertEquals(5, snapshot.audit.totalYunbei)
        assertEquals("夜曲", snapshot.firstContribution?.name)
        assertEquals("夜曲", snapshot.latestContribution?.name)
        assertTrue(snapshot.milestones.any { it.kind == AnnualMilestoneKind.FIRST_CONTRIBUTION })

        val pages = AnnualReportAggregator.storyPages(snapshot)
        assertTrue(pages.contains(AnnualStoryPage.OVERVIEW))
        assertTrue(pages.contains(AnnualStoryPage.DOMAIN_DISTRIBUTION))
        assertTrue(pages.contains(AnnualStoryPage.MONTHLY_TRAJECTORY))
        assertTrue(pages.contains(AnnualStoryPage.AUDIT_OUTCOMES))
        assertFalse(pages.contains(AnnualStoryPage.POINTS_AND_BENEFITS))
    }

    // ------------------------------------------------------------------
    // 3. 多种贡献类型（含 type=0 依靠 sourceType 区分的歌词与翻译歌词）
    // ------------------------------------------------------------------

    @Test
    fun multipleContributionTypesIncludingLyricsAndTranslations() {
        val base = zdt(2026, 5, 1, 10, 0, shanghai)
        val items = listOf(
            contrib("1", "新专辑A", "艺人A", NetEaseWikiClient.TYPE_ALBUM_SUPPLEMENT, Contribution.STATUS_APPROVED, base),
            contrib("2", "新专辑B", "艺人B", NetEaseWikiClient.TYPE_ALBUM_SUPPLEMENT, Contribution.STATUS_APPROVED, base + 1000),
            contrib("3", "单曲C", "艺人C", NetEaseWikiClient.TYPE_SONG, Contribution.STATUS_PARTIAL, base + 2000),
            contrib("4", "专辑D", "艺人D", NetEaseWikiClient.TYPE_ALBUM, Contribution.STATUS_REJECTED, base + 3000),
            contrib("5", "艺人E", "", NetEaseWikiClient.TYPE_ARTIST, Contribution.STATUS_PENDING, base + 4000),
            // 歌词与翻译：type=0，依赖 sourceType 区分，且无 serverId
            contrib("", "歌曲F", "艺人F", type = 0, status = Contribution.STATUS_APPROVED, createTime = base + 5000, sourceType = NetEaseWikiClient.TYPE_LYRIC, bizId = "999"),
            contrib("", "歌曲F", "艺人F", type = 0, status = Contribution.STATUS_APPROVED, createTime = base + 9000, sourceType = NetEaseWikiClient.TYPE_LYRIC_TRANSLATION, bizId = "999"),
        )

        val snapshot = AnnualReportAggregator.aggregate(
            year = 2026,
            userId = 10003L,
            contributions = items,
            generatedAtMillis = zdt(2026, 12, 26, 20, 0, shanghai),
            zoneId = shanghai,
        )

        assertEquals(7, snapshot.totalContributions)
        assertEquals(6, snapshot.typeDistribution.size)
        assertEquals(NetEaseWikiClient.TYPE_ALBUM_SUPPLEMENT, snapshot.typeDistribution[0].type)
        assertEquals(2, snapshot.typeDistribution[0].count)
        assertTrue(snapshot.typeDistribution.any { it.type == NetEaseWikiClient.TYPE_LYRIC && it.count == 1 })
        assertTrue(snapshot.typeDistribution.any { it.type == NetEaseWikiClient.TYPE_LYRIC_TRANSLATION && it.count == 1 })
        assertTrue(snapshot.milestones.any { it.kind == AnnualMilestoneKind.MULTI_DOMAIN })
    }

    // ------------------------------------------------------------------
    // 4. 全年活动分布（12 个月 + 活跃天数 + 最长连续 + 峰值日/月）
    // ------------------------------------------------------------------

    @Test
    fun fullYearActivityDistributionStreakAndPeaks() {
        val items = ArrayList<Contribution>()
        // 连续 4 天（2 月 10..13）
        for (d in 10..13) {
            items.add(contrib("feb_$d", "歌$d", "艺人", NetEaseWikiClient.TYPE_SONG, Contribution.STATUS_APPROVED, zdt(2026, 2, d, 12, 0, shanghai)))
        }
        // 8 月 20 日峰值日：5 条
        for (k in 1..5) {
            items.add(contrib("aug_$k", "暑期$k", "艺人", NetEaseWikiClient.TYPE_ALBUM, Contribution.STATUS_APPROVED, zdt(2026, 8, 20, 10 + k, 0, shanghai)))
        }
        // 11 月 1 条
        items.add(contrib("nov_1", "冬歌", "艺人", NetEaseWikiClient.TYPE_LYRIC, Contribution.STATUS_APPROVED, zdt(2026, 11, 5, 22, 0, shanghai)))

        val snapshot = AnnualReportAggregator.aggregate(
            year = 2026,
            userId = 10004L,
            contributions = items,
            generatedAtMillis = zdt(2026, 12, 26, 20, 0, shanghai),
            zoneId = shanghai,
        )

        assertEquals(10, snapshot.totalContributions)
        assertEquals(6, snapshot.activeDaysCount)
        assertEquals(4, snapshot.longestStreakDays)
        assertEquals(8, snapshot.peakMonth)
        assertEquals(5, snapshot.peakMonthCount)
        assertEquals(5, snapshot.peakDayCount)
        assertEquals("8 月 20 日", snapshot.peakDayLabel)
        assertEquals(4, snapshot.monthlyStats[1].totalCount) // Feb
        assertEquals(4, snapshot.monthlyStats[1].activeDays)
        assertEquals(5, snapshot.monthlyStats[7].totalCount) // Aug
        assertEquals(1, snapshot.monthlyStats[7].activeDays)
        assertEquals(1, snapshot.monthlyStats[10].totalCount) // Nov
    }

    // ------------------------------------------------------------------
    // 5. 跨年时间边界（左闭右开 [2026-01-01T00:00:00, 2027-01-01T00:00:00)）
    // ------------------------------------------------------------------

    @Test
    fun crossYearHalfOpenIntervalBoundariesAreExact() {
        val range = AnnualReportAggregator.yearRange(2026, shanghai)
        val beforeStart = range.startMillis - 1L         // 2025-12-31 23:59:59.999
        val exactStart = range.startMillis               // 2026-01-01 00:00:00.000
        val beforeEnd = range.endMillis - 1L             // 2026-12-31 23:59:59.999
        val exactEnd = range.endMillis                   // 2027-01-01 00:00:00.000

        val items = listOf(
            contrib("old", "跨年前", "", NetEaseWikiClient.TYPE_SONG, Contribution.STATUS_APPROVED, beforeStart),
            contrib("start", "新年第一毫秒", "", NetEaseWikiClient.TYPE_SONG, Contribution.STATUS_APPROVED, exactStart),
            contrib("last", "年末最后一毫秒", "", NetEaseWikiClient.TYPE_SONG, Contribution.STATUS_APPROVED, beforeEnd),
            contrib("next", "次年第一毫秒", "", NetEaseWikiClient.TYPE_SONG, Contribution.STATUS_APPROVED, exactEnd),
        )

        val snapshot = AnnualReportAggregator.aggregate(
            year = 2026,
            userId = 10005L,
            contributions = items,
            generatedAtMillis = exactEnd, // 跨年后生成应为终版
            zoneId = shanghai,
        )

        assertEquals(2, snapshot.totalContributions)
        assertEquals("新年第一毫秒", snapshot.firstContribution?.name)
        assertEquals("年末最后一毫秒", snapshot.latestContribution?.name)
        assertTrue(snapshot.isFinalEdition)
    }

    // ------------------------------------------------------------------
    // 6. 不同时区差异验证
    // ------------------------------------------------------------------

    @Test
    fun timezoneBoundaryShiftsYearMembershipCorrectly() {
        // UTC 2025-12-31T20:00:00Z = Asia/Shanghai 2026-01-01T04:00:00+08:00 = America/New_York 2025-12-31T15:00:00-05:00
        val instantMs = Instant.parse("2025-12-31T20:00:00Z").toEpochMilli()
        val item = contrib("tz", "跨时区曲目", "", NetEaseWikiClient.TYPE_SONG, Contribution.STATUS_APPROVED, instantMs)

        val snapShanghai = AnnualReportAggregator.aggregate(
            year = 2026,
            userId = 10006L,
            contributions = listOf(item),
            generatedAtMillis = zdt(2026, 6, 1, 0, 0, shanghai),
            zoneId = shanghai,
        )
        val snapUtc = AnnualReportAggregator.aggregate(
            year = 2026,
            userId = 10006L,
            contributions = listOf(item),
            generatedAtMillis = zdt(2026, 6, 1, 0, 0, utc),
            zoneId = utc,
        )
        val snapNy = AnnualReportAggregator.aggregate(
            year = 2026,
            userId = 10006L,
            contributions = listOf(item),
            generatedAtMillis = zdt(2026, 6, 1, 0, 0, newYork),
            zoneId = newYork,
        )

        assertEquals(1, snapShanghai.totalContributions)
        assertEquals(0, snapUtc.totalContributions)
        assertEquals(0, snapNy.totalContributions)
    }

    // ------------------------------------------------------------------
    // 7. 审核状态变化与待审核隔离口径
    // ------------------------------------------------------------------

    @Test
    fun auditStatusChangesAndPendingExcludedFromApprovalDenominator() {
        val ts = zdt(2026, 4, 10, 14, 0, shanghai)
        val items = listOf(
            // 同键两条：先待审后通过，去重时应保留终态 APPROVED
            contrib("dup_1", "变态条目", "", NetEaseWikiClient.TYPE_SONG, Contribution.STATUS_PENDING, ts),
            contrib("dup_1", "变态条目", "", NetEaseWikiClient.TYPE_SONG, Contribution.STATUS_APPROVED, ts),
            contrib("p1", "部分通过", "", NetEaseWikiClient.TYPE_SONG, Contribution.STATUS_PARTIAL, ts + 1000),
            contrib("r1", "未采纳", "", NetEaseWikiClient.TYPE_SONG, Contribution.STATUS_REJECTED, ts + 2000),
            contrib("w1", "待审核", "", NetEaseWikiClient.TYPE_SONG, Contribution.STATUS_PENDING, ts + 3000),
            contrib("w2", "审核中", "", NetEaseWikiClient.TYPE_SONG, Contribution.STATUS_AUDITING, ts + 4000),
        )

        val snapshot = AnnualReportAggregator.aggregate(
            year = 2026,
            userId = 10007L,
            contributions = items,
            generatedAtMillis = zdt(2026, 12, 26, 10, 0, shanghai),
            zoneId = shanghai,
        )

        assertEquals(5, snapshot.totalContributions)
        assertEquals(1, snapshot.audit.approvedCount)
        assertEquals(1, snapshot.audit.partialCount)
        assertEquals(1, snapshot.audit.rejectedCount)
        assertEquals(2, snapshot.audit.pendingCount)
        // 已出结果 = 1 + 1 + 1 = 3，绝不含 2 条待审核
        assertEquals(3, snapshot.audit.auditedCount)
        assertEquals(1f / 3f, snapshot.audit.strictApprovalRate!!, 0.0001f)
        assertEquals(2f / 3f, snapshot.audit.effectiveApprovalRate!!, 0.0001f)
    }

    // ------------------------------------------------------------------
    // 8. 分页数据 + 积分流水聚合（含早停与积分/签到/抽奖/权益识别）
    // ------------------------------------------------------------------

    @Test
    fun paginatedContributionsAndPointFlowEventsAggregateCorrectly() {
        val fakeSource = FakeDataSource(
            contributionsResult = AnnualReportRepository.ContributionsFetchResult(
                items = (1..25).map { idx ->
                    contrib(
                        id = "pg_$idx",
                        name = "条目$idx",
                        artist = "艺人",
                        type = if (idx % 2 == 0) NetEaseWikiClient.TYPE_SONG else NetEaseWikiClient.TYPE_ALBUM,
                        status = Contribution.STATUS_APPROVED,
                        createTime = zdt(2026, (idx % 12) + 1, 10, 9, 0, shanghai),
                    )
                },
                truncated = false,
                missingStreams = emptyList(),
            ),
            pointsResult = AnnualReportRepository.PointsFetchResult(
                items = listOf(
                    pointRecord("每日签到", 5, zdt(2026, 1, 2, 8, 0, shanghai)),
                    pointRecord("百科编辑审核通过", 20, zdt(2026, 2, 3, 12, 0, shanghai)),
                    pointRecord("云小编抽奖消耗", -200, zdt(2026, 3, 4, 15, 0, shanghai)),
                    pointRecord("云小编抽奖奖励", 88, zdt(2026, 3, 4, 15, 1, shanghai)),
                    pointRecord("领取1日黑胶会员权益", 0, zdt(2026, 4, 5, 16, 0, shanghai)),
                    // 2025 年历史记录必须被过滤
                    pointRecord("去年签到", 5, zdt(2025, 12, 31, 23, 50, shanghai)),
                ),
                ok = true,
                truncated = false,
            ),
        )
        val store = InMemorySnapshotStore()
        val repo = AnnualReportRepository(fakeSource, store) { zdt(2026, 12, 26, 18, 0, shanghai) }

        val result = repo.loadReport(userId = 20001L, fallbackNickname = "乐迷", year = 2026, zoneId = shanghai)
        assertTrue(result is AnnualReportRepository.LoadResult.Success)
        val snap = (result as AnnualReportRepository.LoadResult.Success).snapshot
        assertFalse(result.fromCache)
        assertEquals(25, snap.totalContributions)
        assertTrue(snap.points.available)
        assertEquals(5, snap.points.recordCount)
        assertEquals(113, snap.points.earnedPoints)
        assertEquals(200, snap.points.spentPoints)
        assertEquals(-87, snap.points.netPoints)
        assertEquals(1, snap.points.signInCount)
        assertEquals(5, snap.points.signInPoints)
        assertEquals(1, snap.points.lotteryDrawCount)
        assertEquals(200, snap.points.lotterySpendPoints)
        assertEquals(88, snap.points.lotteryWinPoints)
        assertEquals(1, snap.points.benefitEventCount)
        assertTrue(AnnualReportAggregator.storyPages(snap).contains(AnnualStoryPage.POINTS_AND_BENEFITS))
    }

    // ------------------------------------------------------------------
    // 9. 网络失败（含回退旧缓存）
    // ------------------------------------------------------------------

    @Test
    fun networkFailureReturnsFailureWithFallbackCacheWhenAvailable() {
        val store = InMemorySnapshotStore()
        val firstTime = zdt(2026, 12, 1, 10, 0, shanghai)
        var now = firstTime
        val source = FakeDataSource(
            contributionsResult = AnnualReportRepository.ContributionsFetchResult(
                items = listOf(contrib("c1", "首条", "", NetEaseWikiClient.TYPE_SONG, Contribution.STATUS_APPROVED, zdt(2026, 5, 1, 10, 0, shanghai))),
            ),
        )
        val repo = AnnualReportRepository(source, store) { now }

        // 先成功写入缓存
        val ok = repo.loadReport(userId = 30001L, fallbackNickname = "甲", year = 2026, zoneId = shanghai)
        assertTrue(ok is AnnualReportRepository.LoadResult.Success)

        // 超过缓存 TTL 后强制断网
        now = firstTime + AnnualReportRepository.CACHE_TTL_MS + 5_000L
        source.contributionsError = WikiException(WikiException.Kind.NO_NETWORK, "网络不可用")

        val fail = repo.loadReport(userId = 30001L, fallbackNickname = "甲", year = 2026, zoneId = shanghai)
        assertTrue(fail is AnnualReportRepository.LoadResult.Failure)
        val failure = fail as AnnualReportRepository.LoadResult.Failure
        assertEquals("网络不可用", failure.message)
        assertNotNull(failure.fallbackCache)
        assertEquals(1, failure.fallbackCache?.totalContributions)
    }

    // ------------------------------------------------------------------
    // 10. 部分统计接口失败（积分失败 / 补齐流失败不阻断整份报告）
    // ------------------------------------------------------------------

    @Test
    fun partialApiFailureDegradesGracefullyWithoutBlockingReport() {
        val source = FakeDataSource(
            contributionsResult = AnnualReportRepository.ContributionsFetchResult(
                items = listOf(contrib("p1", "主单曲", "", NetEaseWikiClient.TYPE_SONG, Contribution.STATUS_APPROVED, zdt(2026, 7, 1, 12, 0, shanghai))),
                missingStreams = listOf(NetEaseWikiClient.TYPE_LYRIC),
            ),
            pointsError = WikiException(WikiException.Kind.TIMEOUT, "积分接口超时"),
            profileError = WikiException(WikiException.Kind.HTTP, "资料接口异常"),
        )
        val repo = AnnualReportRepository(source, InMemorySnapshotStore()) { zdt(2026, 12, 26, 12, 0, shanghai) }

        val res = repo.loadReport(userId = 40001L, fallbackNickname = "兜底昵称", year = 2026, zoneId = shanghai)
        assertTrue(res is AnnualReportRepository.LoadResult.Success)
        val snap = (res as AnnualReportRepository.LoadResult.Success).snapshot
        assertEquals(1, snap.totalContributions)
        assertEquals("兜底昵称", snap.nickname)
        assertFalse(snap.points.available)
        assertFalse(snap.completeness.pointsOk)
        assertTrue(snap.completeness.hasPartialGap)
        assertEquals(listOf(NetEaseWikiClient.TYPE_LYRIC), snap.completeness.missingContributionStreams)
        assertFalse(AnnualReportAggregator.storyPages(snap).contains(AnnualStoryPage.POINTS_AND_BENEFITS))
    }

    // ------------------------------------------------------------------
    // 11. 缓存恢复 + JSON 往返 + 年底后升级终版
    // ------------------------------------------------------------------

    @Test
    fun snapshotJsonRoundTripAndYearEndUpgradeToFinalEdition() {
        val store = InMemorySnapshotStore()
        var now = zdt(2026, 12, 26, 20, 0, shanghai)
        val source = FakeDataSource(
            contributionsResult = AnnualReportRepository.ContributionsFetchResult(
                items = listOf(contrib("k1", "年度歌", "歌手", NetEaseWikiClient.TYPE_SONG, Contribution.STATUS_APPROVED, zdt(2026, 9, 1, 10, 0, shanghai))),
            ),
            pointsResult = AnnualReportRepository.PointsFetchResult(
                items = listOf(pointRecord("每日签到", 10, zdt(2026, 9, 1, 9, 0, shanghai))),
                ok = true,
            ),
        )
        val repo = AnnualReportRepository(source, store) { now }
        val first = repo.loadReport(userId = 50001L, fallbackNickname = "乙", year = 2026, zoneId = shanghai) as AnnualReportRepository.LoadResult.Success
        assertFalse(first.snapshot.isFinalEdition)

        // JSON 序列化与反序列化严格保真
        val json = first.snapshot.toJson().toString()
        val restored = AnnualReportSnapshot.fromJson(JSONObject(json))
        assertNotNull(restored)
        assertEquals(first.snapshot, restored)

        // 清内存仅保留磁盘缓存，重新读取可完整恢复
        repo.clearMemory()
        val fromDisk = repo.loadReport(userId = 50001L, fallbackNickname = "乙", year = 2026, zoneId = shanghai) as AnnualReportRepository.LoadResult.Success
        assertTrue(fromDisk.fromCache)
        assertEquals(1, source.contribFetchCount)

        // 跨过 2027-01-01 后，年中缓存自动失效并重新生成终版报告
        now = zdt(2027, 1, 2, 9, 0, shanghai)
        val finalRes = repo.loadReport(userId = 50001L, fallbackNickname = "乙", year = 2026, zoneId = shanghai) as AnnualReportRepository.LoadResult.Success
        assertFalse(finalRes.fromCache)
        assertTrue(finalRes.snapshot.isFinalEdition)
        assertEquals(2, source.contribFetchCount)
    }

    // ------------------------------------------------------------------
    // 12. 账号切换隔离
    // ------------------------------------------------------------------

    @Test
    fun accountSwitchStrictlyIsolatesCachedSnapshots() {
        val store = InMemorySnapshotStore()
        val source = FakeDataSource(
            contributionsResult = AnnualReportRepository.ContributionsFetchResult(
                items = listOf(contrib("a1", "账号A的歌", "", NetEaseWikiClient.TYPE_SONG, Contribution.STATUS_APPROVED, zdt(2026, 2, 1, 10, 0, shanghai))),
            ),
        )
        val repo = AnnualReportRepository(source, store) { zdt(2026, 12, 26, 10, 0, shanghai) }

        val resA = repo.loadReport(userId = 111L, fallbackNickname = "用户A", year = 2026, zoneId = shanghai) as AnnualReportRepository.LoadResult.Success
        assertEquals(111L, resA.snapshot.userId)
        assertEquals(1, resA.snapshot.totalContributions)

        // 切换至账号 B，必须重新拉取，绝不串用账号 A 缓存
        source.contributionsResult = AnnualReportRepository.ContributionsFetchResult(items = emptyList())
        assertNull(repo.peekCached(userId = 222L, year = 2026, zoneId = shanghai))

        val resB = repo.loadReport(userId = 222L, fallbackNickname = "用户B", year = 2026, zoneId = shanghai) as AnnualReportRepository.LoadResult.Success
        assertFalse(resB.fromCache)
        assertEquals(222L, resB.snapshot.userId)
        assertEquals(0, resB.snapshot.totalContributions)
        assertEquals(2, source.contribFetchCount)

        // 退出登录清理后两个账号缓存均失效
        store.clearAll()
        repo.clearMemory()
        assertNull(repo.peekCached(userId = 111L, year = 2026, zoneId = shanghai))
        assertNull(repo.peekCached(userId = 222L, year = 2026, zoneId = shanghai))
    }

    // ------------------------------------------------------------------
    // 13. 重复进入命中缓存不重复拉取
    // ------------------------------------------------------------------

    @Test
    fun repeatedReentryUsesCacheWithoutDuplicateRequests() {
        val source = FakeDataSource(
            contributionsResult = AnnualReportRepository.ContributionsFetchResult(
                items = listOf(contrib("r1", "曲目", "", NetEaseWikiClient.TYPE_SONG, Contribution.STATUS_APPROVED, zdt(2026, 6, 1, 10, 0, shanghai))),
            ),
        )
        val repo = AnnualReportRepository(source, InMemorySnapshotStore()) { zdt(2026, 12, 26, 12, 0, shanghai) }

        val first = repo.loadReport(userId = 60001L, fallbackNickname = "丙", year = 2026, zoneId = shanghai) as AnnualReportRepository.LoadResult.Success
        val second = repo.loadReport(userId = 60001L, fallbackNickname = "丙", year = 2026, zoneId = shanghai) as AnnualReportRepository.LoadResult.Success
        val third = repo.loadReport(userId = 60001L, fallbackNickname = "丙", year = 2026, zoneId = shanghai) as AnnualReportRepository.LoadResult.Success

        assertFalse(first.fromCache)
        assertTrue(second.fromCache)
        assertTrue(third.fromCache)
        assertEquals(1, source.contribFetchCount)
    }

    // ------------------------------------------------------------------
    // 14. 分享图片规格、隐私默认值与缓存键校验
    // ------------------------------------------------------------------

    @Test
    fun shareCardSpecPrivacyDefaultsAndFileNamingAreConsistent() {
        assertEquals(1080, AnnualShareCardFormat.STORY_9_16.widthPx)
        assertEquals(1920, AnnualShareCardFormat.STORY_9_16.heightPx)
        assertEquals(1080, AnnualShareCardFormat.SQUARE_1_1.widthPx)
        assertEquals(1080, AnnualShareCardFormat.SQUARE_1_1.heightPx)

        val defaultOpts = AnnualShareOptions()
        assertEquals(AnnualShareCardFormat.STORY_9_16, defaultOpts.format)
        assertFalse("默认不得暴露用户昵称", defaultOpts.includeNickname)

        val snap = AnnualReportAggregator.aggregate(
            year = 2026,
            userId = 70001L,
            fallbackNickname = "隐私测试账号",
            generatedAtMillis = zdt(2026, 12, 26, 20, 0, shanghai),
            zoneId = shanghai,
        )
        assertEquals(
            "TuneWikite_CloudEditor_2026_story_9x16.png",
            AnnualReportShareExporter.suggestedFileName(snap, AnnualShareCardFormat.STORY_9_16),
        )
        assertEquals(
            "TuneWikite_CloudEditor_2026_summary_1x1.png",
            AnnualReportShareExporter.suggestedFileName(snap, AnnualShareCardFormat.SQUARE_1_1),
        )

        val darkPalette = AnnualShareCardPalette(
            isDark = true,
            backgroundArgb = 0xFF101216.toInt(),
            surfaceArgb = 0xFF1A1E26.toInt(),
            surfaceElevatedArgb = 0xFF232833.toInt(),
            primaryArgb = 0xFF3D5F90.toInt(),
            secondaryArgb = 0xFF5678A8.toInt(),
            tertiaryArgb = 0xFF7D62A6.toInt(),
            onBackgroundArgb = 0xFFF2F4F8.toInt(),
            onSurfaceMutedArgb = 0xFFAAB2C0.toInt(),
        )
        val lightPalette = darkPalette.copy(isDark = false, backgroundArgb = 0xFFF7F8FA.toInt())
        assertNotEquals(darkPalette.cacheHash(), lightPalette.cacheHash())
    }

    // ------------------------------------------------------------------
    // 15. 大量数据性能基准（20,000 条贡献 + 10,000 条流水）
    // ------------------------------------------------------------------

    @Test
    fun largeDatasetPerformanceStaysWellUnderBudget() {
        val startMs = zdt(2026, 1, 1, 0, 0, shanghai)
        val dayMs = 24L * 3600L * 1000L
        val types = intArrayOf(
            NetEaseWikiClient.TYPE_ALBUM_SUPPLEMENT,
            NetEaseWikiClient.TYPE_SONG,
            NetEaseWikiClient.TYPE_ALBUM,
            NetEaseWikiClient.TYPE_ARTIST,
            NetEaseWikiClient.TYPE_LYRIC,
            NetEaseWikiClient.TYPE_LYRIC_TRANSLATION,
        )
        val statuses = intArrayOf(
            Contribution.STATUS_APPROVED,
            Contribution.STATUS_APPROVED,
            Contribution.STATUS_PARTIAL,
            Contribution.STATUS_REJECTED,
            Contribution.STATUS_PENDING,
        )

        val contributions = ArrayList<Contribution>(20_000)
        for (i in 0 until 20_000) {
            val dayOffset = i % 360
            contributions.add(
                contrib(
                    id = "bulk_$i",
                    name = "曲目 $i",
                    artist = "艺人",
                    type = types[i % types.size],
                    status = statuses[i % statuses.size],
                    createTime = startMs + dayOffset * dayMs + (i % 86_000) * 1000L,
                )
            )
        }
        val points = ArrayList<CloudEditorClient.PointRecord>(10_000)
        for (i in 0 until 10_000) {
            val dayOffset = i % 360
            points.add(
                pointRecord(
                    title = if (i % 10 == 0) "每日签到" else "百科编辑审核通过",
                    points = if (i % 25 == 0) -200 else 10,
                    createTime = startMs + dayOffset * dayMs + (i % 50_000) * 1000L,
                )
            )
        }

        val t0 = System.nanoTime()
        val snap = AnnualReportAggregator.aggregate(
            year = 2026,
            userId = 80001L,
            contributions = contributions,
            pointRecords = points,
            generatedAtMillis = zdt(2026, 12, 26, 22, 0, shanghai),
            zoneId = shanghai,
        )
        val elapsedMs = (System.nanoTime() - t0) / 1_000_000L

        assertEquals(20_000, snap.totalContributions)
        assertEquals(360, snap.activeDaysCount)
        assertEquals(360, snap.longestStreakDays)
        assertEquals(16_000, snap.audit.auditedCount)
        assertEquals(4_000, snap.audit.pendingCount)
        assertTrue(snap.points.available)
        assertEquals(10_000, snap.points.recordCount)
        assertTrue("3万条记录聚合耗时过高：${elapsedMs}ms", elapsedMs < 2000L)
    }

    // ------------------------------------------------------------------
    // 16. P0 回归：unknownStatusCount 闭合 + unknownStatusCodes 记录
    // ------------------------------------------------------------------

    @Test
    fun unknownStatusIsTrackedAndClosedWithTotalSubmitted() {
        val base = zdt(2026, 4, 1, 10, 0, shanghai)
        val items = listOf(
            contrib("u1", "曲1", "艺人", NetEaseWikiClient.TYPE_SONG, Contribution.STATUS_APPROVED, base),
            contrib("u2", "曲2", "艺人", NetEaseWikiClient.TYPE_SONG, Contribution.STATUS_PARTIAL, base + 1000),
            contrib("u3", "曲3", "艺人", NetEaseWikiClient.TYPE_SONG, Contribution.STATUS_REJECTED, base + 2000),
            contrib("u4", "曲4", "艺人", NetEaseWikiClient.TYPE_SONG, Contribution.STATUS_PENDING, base + 3000),
            contrib("u5", "曲5", "艺人", NetEaseWikiClient.TYPE_SONG, 99, base + 4000), // 未识别状态码
            contrib("u6", "曲6", "艺人", NetEaseWikiClient.TYPE_SONG, Integer.MIN_VALUE, base + 5000), // 缺失状态
        )
        val snap = AnnualReportAggregator.aggregate(
            year = 2026,
            userId = 90001L,
            contributions = items,
            generatedAtMillis = zdt(2026, 12, 26, 12, 0, shanghai),
            zoneId = shanghai,
        )
        val a = snap.audit
        assertEquals(6, a.totalSubmitted)
        assertEquals(2, a.unknownStatusCount)
        assertEquals(1, a.unknownStatusCodes[99])
        assertEquals(1, a.unknownStatusCodes[Integer.MIN_VALUE])
        assertEquals(
            a.totalSubmitted,
            a.approvedCount + a.partialCount + a.rejectedCount + a.pendingCount + a.unknownStatusCount,
        )
        // 未识别状态与待审核均不进入已审核分母
        assertEquals(3, a.auditedCount)
    }

    // ------------------------------------------------------------------
    // 17. P0 回归：统一 1 位小数通过率，消除 90% vs 91% 冲突
    // ------------------------------------------------------------------

    @Test
    fun rateFormattingIsConsistentAcrossPersonaMilestonesAndSummary() {
        assertEquals("90.6%", AnnualReportAggregator.formatRatePercent(3537f / 3905f))
        assertEquals("90.9%", AnnualReportAggregator.formatRatePercent(3548f / 3905f))
        assertEquals("100%", AnnualReportAggregator.formatRatePercent(1.0f))
        assertEquals("暂无", AnnualReportAggregator.formatRatePercent(null))
        assertEquals("<1%", AnnualReportAggregator.formatSharePercent(9f / 3955f, 9))
        assertEquals("0%", AnnualReportAggregator.formatSharePercent(0f, 0))

        // 构造 90.9% 场景（10 通过 + 1 未采纳 = 10/11 = 90.909%）
        val base = zdt(2026, 6, 1, 10, 0, shanghai)
        val items = (1..10).map {
            contrib("r$it", "曲$it", "歌手", NetEaseWikiClient.TYPE_SONG, Contribution.STATUS_APPROVED, base + it * 1000L)
        } + contrib("r11", "曲11", "歌手", NetEaseWikiClient.TYPE_SONG, Contribution.STATUS_REJECTED, base + 12000L)

        val snap = AnnualReportAggregator.aggregate(
            year = 2026,
            userId = 90002L,
            contributions = items,
            generatedAtMillis = zdt(2026, 12, 26, 12, 0, shanghai),
            zoneId = shanghai,
        )
        val expectedPct = AnnualReportAggregator.formatRatePercent(snap.audit.effectiveApprovalRate)
        assertEquals("90.9%", expectedPct)
        assertTrue(snap.personaSummary.contains(expectedPct))
        val highMs = snap.milestones.first { it.kind == AnnualMilestoneKind.HIGH_APPROVAL }
        assertEquals(expectedPct, highMs.metricText)
        assertTrue(highMs.subtitle.contains(expectedPct))
    }

    // ------------------------------------------------------------------
    // 18. P0 回归：type=0 兜底项不计入官方领域数与 MULTI_DOMAIN
    // ------------------------------------------------------------------

    @Test
    fun unknownTypeZeroIsExcludedFromKnownDomainCount() {
        val base = zdt(2026, 5, 1, 10, 0, shanghai)
        val items = listOf(
            contrib("d1", "A", "艺人", NetEaseWikiClient.TYPE_SONG, Contribution.STATUS_APPROVED, base),
            contrib("d2", "B", "艺人", NetEaseWikiClient.TYPE_ALBUM, Contribution.STATUS_APPROVED, base + 1000),
            contrib("d3", "C", "艺人", type = 999, status = Contribution.STATUS_APPROVED, createTime = base + 2000, sourceType = 0),
        )
        val snap = AnnualReportAggregator.aggregate(
            year = 2026,
            userId = 90003L,
            contributions = items,
            generatedAtMillis = zdt(2026, 12, 26, 12, 0, shanghai),
            zoneId = shanghai,
        )
        assertEquals(3, snap.typeDistribution.size)
        assertEquals(2, snap.knownDomainCount)
        assertFalse(snap.milestones.any { it.kind == AnnualMilestoneKind.MULTI_DOMAIN })
    }

    // ------------------------------------------------------------------
    // 19. A. 365/366 天热力图与 7×24 节奏（含闰年与时区校验）
    // ------------------------------------------------------------------

    @Test
    fun heatmapAndWeekHourMatrixSupportLeapYearAndTimezone() {
        // 2024 闰年（366 天）测试
        val leapItems = listOf(
            contrib("l1", "一", "A", NetEaseWikiClient.TYPE_SONG, Contribution.STATUS_APPROVED, zdt(2024, 2, 29, 23, 30, shanghai)),
            contrib("l2", "二", "A", NetEaseWikiClient.TYPE_SONG, Contribution.STATUS_APPROVED, zdt(2024, 3, 1, 23, 45, shanghai)),
            contrib("l3", "三", "A", NetEaseWikiClient.TYPE_SONG, Contribution.STATUS_APPROVED, zdt(2024, 12, 31, 22, 10, shanghai)),
        )
        val snapSh = AnnualReportAggregator.aggregate(
            year = 2024,
            userId = 90004L,
            contributions = leapItems,
            generatedAtMillis = zdt(2025, 1, 2, 0, 0, shanghai),
            zoneId = shanghai,
        )
        assertEquals(366, snapSh.heatmap.yearLengthDays)
        assertEquals(366, snapSh.heatmap.dailyCounts.size)
        assertEquals(3, snapSh.heatmap.weekHourMatrix.sum())
        assertEquals(3, snapSh.heatmap.weekdayCounts.sum())
        assertEquals(3, snapSh.heatmap.hourCounts.sum())
        assertEquals(23, snapSh.heatmap.peakHour)
        assertTrue(snapSh.heatmap.peakTimeSlotLabel.contains("深夜"))
        assertEquals(60, snapSh.heatmap.longestStreakStartDayOfYear) // 2024-02-29 是第 60 天
        assertEquals(61, snapSh.heatmap.longestStreakEndDayOfYear)   // 2024-03-01 是第 61 天

        // 同一批时间戳切换到 UTC 时，23:30 Asia/Shanghai 变为 15:30 UTC
        val snapUtc = AnnualReportAggregator.aggregate(
            year = 2024,
            userId = 90004L,
            contributions = leapItems,
            generatedAtMillis = zdt(2025, 1, 2, 0, 0, utc),
            zoneId = utc,
        )
        assertEquals(15, snapUtc.heatmap.peakHour)
        assertTrue(snapUtc.heatmap.peakTimeSlotLabel.contains("午后"))
    }

    // ------------------------------------------------------------------
    // 20. B. 四季画像（同年自然月冬季不跨年混算）
    // ------------------------------------------------------------------

    @Test
    fun fourSeasonsUseStrictCalendarYearDefinition() {
        val items = listOf(
            contrib("s0", "上年冬", "A", NetEaseWikiClient.TYPE_SONG, Contribution.STATUS_APPROVED, zdt(2025, 12, 20, 10, 0, shanghai)),
            contrib("s1", "一月冬", "A", NetEaseWikiClient.TYPE_ALBUM, Contribution.STATUS_APPROVED, zdt(2026, 1, 15, 10, 0, shanghai)),
            contrib("s2", "十二月冬", "A", NetEaseWikiClient.TYPE_ALBUM, Contribution.STATUS_APPROVED, zdt(2026, 12, 10, 10, 0, shanghai)),
            contrib("s3", "春", "A", NetEaseWikiClient.TYPE_LYRIC, Contribution.STATUS_APPROVED, zdt(2026, 4, 8, 10, 0, shanghai)),
            contrib("s4", "夏1", "A", NetEaseWikiClient.TYPE_SONG, Contribution.STATUS_APPROVED, zdt(2026, 7, 20, 10, 0, shanghai)),
            contrib("s5", "夏2", "A", NetEaseWikiClient.TYPE_SONG, Contribution.STATUS_APPROVED, zdt(2026, 7, 20, 11, 0, shanghai)),
            contrib("s6", "秋", "A", NetEaseWikiClient.TYPE_ARTIST, Contribution.STATUS_APPROVED, zdt(2026, 10, 5, 10, 0, shanghai)),
        )
        val snap = AnnualReportAggregator.aggregate(
            year = 2026,
            userId = 90005L,
            contributions = items,
            generatedAtMillis = zdt(2026, 12, 26, 12, 0, shanghai),
            zoneId = shanghai,
        )
        assertEquals(4, snap.seasons.size)
        val spring = snap.seasons.first { it.seasonId == 1 }
        val summer = snap.seasons.first { it.seasonId == 2 }
        val autumn = snap.seasons.first { it.seasonId == 3 }
        val winter = snap.seasons.first { it.seasonId == 4 }

        assertEquals(1, spring.totalCount)
        assertEquals(NetEaseWikiClient.TYPE_LYRIC, spring.topType)
        assertEquals(2, summer.totalCount)
        assertEquals(2, summer.peakDayCount)
        assertEquals("7 月 20 日", summer.peakDayLabel)
        assertEquals(1, autumn.totalCount)
        // 冬季仅计当年 1-2 月 + 当年 12 月，绝不包含 2025-12-20
        assertEquals(2, winter.totalCount)
        assertEquals(NetEaseWikiClient.TYPE_ALBUM, winter.topType)
    }

    // ------------------------------------------------------------------
    // 21. C. 年度代表作品安全聚类（合并同曲多流，防止未解析 101 误合并）
    // ------------------------------------------------------------------

    @Test
    fun featuredWorksMergeSameSongStreamsAndGuardUnresolvedSupplements() {
        val base = zdt(2026, 8, 1, 10, 0, shanghai)
        val sameSongEdit = contrib("w1", "晴天", "周杰伦", NetEaseWikiClient.TYPE_SONG, Contribution.STATUS_APPROVED, base, bizId = "186016")
        val sameSongLyric = contrib("", "晴天", "周杰伦", type = 0, status = Contribution.STATUS_APPROVED, createTime = base + 1000, sourceType = NetEaseWikiClient.TYPE_LYRIC, bizId = "186016")
        val sameSongTrans = contrib("", "晴天", "周杰伦", type = 0, status = Contribution.STATUS_APPROVED, createTime = base + 2000, sourceType = NetEaseWikiClient.TYPE_LYRIC_TRANSLATION, bizId = "186016")

        // 两张不同名称的未解析补充专辑共用同一个 artistId(777) 作为 targetId，绝不能错误合并成同一张专辑！
        val suppA = contrib("w4", "独立EP一", "独立乐队A / 客座B", NetEaseWikiClient.TYPE_ALBUM_SUPPLEMENT, Contribution.STATUS_PENDING, base + 3000, bizId = "777").apply {
            artistId = 777L
            resolvedAlbumId = 0L
        }
        val suppB = contrib("w5", "独立EP二", "独立乐队A", NetEaseWikiClient.TYPE_ALBUM_SUPPLEMENT, Contribution.STATUS_PENDING, base + 4000, bizId = "777").apply {
            artistId = 777L
            resolvedAlbumId = 0L
        }

        val snap = AnnualReportAggregator.aggregate(
            year = 2026,
            userId = 90006L,
            contributions = listOf(sameSongEdit, sameSongLyric, sameSongTrans, suppA, suppB),
            generatedAtMillis = zdt(2026, 12, 26, 12, 0, shanghai),
            zoneId = shanghai,
        )

        assertTrue(snap.works.hasNotableWorks)
        assertTrue(AnnualReportAggregator.storyPages(snap).contains(AnnualStoryPage.FEATURED_WORKS))
        // 同曲 3 条合并为 1 条 count=3
        val topWork = snap.works.topWorks.first()
        assertEquals("晴天", topWork.name)
        assertEquals(3, topWork.count)
        assertEquals(3, topWork.typesCovered.size)
        // 未解析补充专辑分别独立，不共用 album:777
        assertTrue(snap.works.topWorks.any { it.name == "独立EP一" && it.count == 1 })
        assertTrue(snap.works.topWorks.any { it.name == "独立EP二" && it.count == 1 })
        // 艺人统计拆分 "独立乐队A / 客座B"
        assertEquals("周杰伦", snap.works.topArtists.first().name)
        assertEquals(3, snap.works.topArtists.first().count)
        assertTrue(snap.works.topArtists.any { it.name == "独立乐队A" && it.count == 2 })
    }

    // ------------------------------------------------------------------
    // 22. D. 共建人格门槛与透明规则依据
    // ------------------------------------------------------------------

    @Test
    fun personaRespectsMinSampleThresholdAndProducesTransparentEvidence() {
        val base = zdt(2026, 2, 1, 10, 0, shanghai)
        // 小样本（5 条 < 20 门槛）不强行贴深度标签
        val smallItems = (1..5).map {
            contrib("sm$it", "专辑$it", "A", NetEaseWikiClient.TYPE_ALBUM_SUPPLEMENT, Contribution.STATUS_APPROVED, base + it * 1000L)
        }
        val smallSnap = AnnualReportAggregator.aggregate(
            year = 2026,
            userId = 90007L,
            contributions = smallItems,
            generatedAtMillis = zdt(2026, 12, 26, 12, 0, shanghai),
            zoneId = shanghai,
        )
        assertFalse(smallSnap.persona.meetsThreshold)
        assertEquals("曲库新芽探索者", smallSnap.persona.primaryTitle)
        assertTrue(smallSnap.persona.evidences.isNotEmpty())

        // 达标样本：40 天连续每天提交 1 条补充专辑 -> 命中「专辑档案师」+「持续共建者」
        val dayMs = 24L * 3600L * 1000L
        val largeItems = (0 until 40).map { d ->
            contrib("lg$d", "专辑$d", "A", NetEaseWikiClient.TYPE_ALBUM_SUPPLEMENT, Contribution.STATUS_APPROVED, base + d * dayMs)
        }
        val largeSnap = AnnualReportAggregator.aggregate(
            year = 2026,
            userId = 90007L,
            contributions = largeItems,
            generatedAtMillis = zdt(2026, 12, 26, 12, 0, shanghai),
            zoneId = shanghai,
        )
        assertTrue(largeSnap.persona.meetsThreshold)
        assertEquals("专辑档案师", largeSnap.persona.primaryTitle)
        assertEquals("持续共建者", largeSnap.persona.rhythmTag)
        assertTrue(largeSnap.persona.evidences.any { it.matched && it.label.contains("专辑类") })
        assertTrue(largeSnap.persona.evidences.any { it.matched && it.label.contains("持续活跃度") })
    }

    // ------------------------------------------------------------------
    // 23. 积分流向拆解严格守恒
    // ------------------------------------------------------------------

    @Test
    fun pointsBreakdownIsStrictlyBalancedWithEarnedSpentAndNet() {
        val base = zdt(2026, 3, 1, 9, 0, shanghai)
        val records = listOf(
            pointRecord("百科编辑审核通过", 120, base),
            pointRecord("每日签到", 5, base + 1000),
            pointRecord("权益发放", 50, base + 2000),
            pointRecord("神秘加分", 15, base + 3000),
            pointRecord("权益扣减", -200, base + 4000),
            pointRecord("兑换商品「音箱」", -500, base + 5000),
            pointRecord("杂项消费", -10, base + 6000),
        )
        val snap = AnnualReportAggregator.aggregate(
            year = 2026,
            userId = 90008L,
            pointRecords = records,
            generatedAtMillis = zdt(2026, 12, 26, 12, 0, shanghai),
            zoneId = shanghai,
        )
        val pts = snap.points
        assertEquals(190, pts.earnedPoints)
        assertEquals(710, pts.spentPoints)
        assertEquals(-520, pts.netPoints)
        assertEquals(pts.earnedPoints, pts.breakdown.totalEarned)
        assertEquals(pts.spentPoints, pts.breakdown.totalSpent)
        assertEquals(120, pts.breakdown.contributionEarned)
        assertEquals(5, pts.breakdown.signInEarned)
        assertEquals(50, pts.breakdown.activityEarned)
        assertEquals(15, pts.breakdown.otherEarned)
        assertEquals(200, pts.breakdown.lotteryAndDeductSpent)
        assertEquals(500, pts.breakdown.exchangeSpent)
        assertEquals(10, pts.breakdown.otherSpent)
    }

    // ------------------------------------------------------------------
    // 24. F. 安全 CSV 导出（UTF-8 BOM + 公式注入消毒 + 隐私白名单）
    // ------------------------------------------------------------------

    @Test
    fun csvExporterNeutralizesFormulasEscapesQuotesAndExcludesPrivateIds() {
        val items = listOf(
            AnnualContributionLite(
                stableKey = "SECRET_SERVER_ID_999",
                createTime = zdt(2026, 6, 1, 14, 30, shanghai),
                month = 6,
                dayOfYear = 152,
                type = NetEaseWikiClient.TYPE_SONG,
                status = Contribution.STATUS_APPROVED,
                name = "=SUM(A1:A5), \"危险曲名\"",
                artistName = "@InjectedArtist",
                targetId = 12345L,
                artistId = 67890L,
                resolvedAlbumId = 0L,
                yunbeiNum = 10,
            ),
        )
        val baos = ByteArrayOutputStream()
        val count = AnnualCsvExporter.writeCsv(baos, items, shanghai.id)
        assertEquals(1, count)
        val text = baos.toString(StandardCharsets.UTF_8.name())
        // UTF-8 BOM
        assertTrue(text.startsWith("\uFEFF"))
        // 公式注入消毒 + RFC-4180 转义
        assertTrue(text.contains("\"'=SUM(A1:A5), \"\"危险曲名\"\"\""))
        assertTrue(text.contains("'@InjectedArtist"))
        // 隐私白名单：绝不包含内部 serverId
        assertFalse(text.contains("SECRET_SERVER_ID_999"))
    }

    // ------------------------------------------------------------------
    // 25. G. 轻量明细索引往返 + 跨时区锁定
    // ------------------------------------------------------------------

    @Test
    fun detailsJsonRoundTripAndLockedZonePreventTimezoneDrift() {
        val base = zdt(2026, 7, 1, 12, 0, shanghai)
        val bundle = AnnualReportAggregator.aggregateWithDetails(
            year = 2026,
            userId = 90009L,
            contributions = listOf(
                contrib("k1", "夜航星", "不才", NetEaseWikiClient.TYPE_SONG, Contribution.STATUS_APPROVED, base, bizId = "555", yunbei = 20),
            ),
            pointRecords = listOf(pointRecord("每日签到", 5, base)),
            generatedAtMillis = zdt(2026, 12, 26, 12, 0, shanghai),
            zoneId = shanghai,
        )
        val restored = AnnualReportDetails.fromJson(JSONObject(bundle.details.toJson().toString()))
        assertNotNull(restored)
        assertEquals(bundle.details, restored)

        // 模拟设备出差到纽约时区：resolveLockedZone 仍锁定原生成时区 Asia/Shanghai
        val store = InMemorySnapshotStore()
        store.write(bundle.snapshot)
        val repo = AnnualReportRepository(FakeDataSource(), store) { zdt(2026, 12, 26, 12, 0, shanghai) }
        val locked = repo.resolveLockedZone(userId = 90009L, year = 2026, fallback = newYork)
        assertEquals(shanghai, locked)
    }

    // ------------------------------------------------------------------
    // 26. 同源艺术规格构建器边界校验（无 NaN、坐标均在 [0, 1]）
    // ------------------------------------------------------------------

    @Test
    fun artSpecBuilderProducesBoundedNormalizedCoordinates() {
        val emptySnap = AnnualReportAggregator.aggregate(
            year = 2026,
            userId = 90010L,
            generatedAtMillis = zdt(2026, 12, 26, 12, 0, shanghai),
            zoneId = shanghai,
        )
        val starsEmpty = AnnualArtSpecBuilder.buildCoverStars(emptySnap)
        assertTrue(starsEmpty.isNotEmpty())
        assertTrue(starsEmpty.all { it.nx in 0f..1f && it.ny in 0f..1f && !it.nx.isNaN() && !it.ny.isNaN() })

        val waveEmpty = AnnualArtSpecBuilder.buildMonthlyWave(emptySnap)
        assertEquals(12, waveEmpty.size)
        assertTrue(waveEmpty.all { it.nx in 0f..1f && it.ny in 0f..1f })
    }

    // ------------------------------------------------------------------
    // 27. 365/366 天热力图月份周列精确对齐（兼容平年与闰年）
    // ------------------------------------------------------------------

    @Test
    fun heatmapMonthColumnsComputeExactLeapAndNonLeapWeekCols() {
        // 2026-01-01 为周四（ISO = 4，offset = 3）
        val cols2026 = AnnualArtSpecBuilder.buildHeatmapMonthColumns(2026, firstDayOfWeekIso = 4)
        assertEquals(12, cols2026.size)
        assertEquals(1 to 0, cols2026[0])
        // 2026-03-01 为第 60 天：(3 + 59) / 7 = 8
        assertEquals(3 to 8, cols2026[2])
        // 2024 闰年 2024-01-01 为周一（ISO = 1，offset = 0）；2024-03-01 为第 61 天：(0 + 60) / 7 = 8
        val cols2024 = AnnualArtSpecBuilder.buildHeatmapMonthColumns(2024, firstDayOfWeekIso = 1)
        assertEquals(3 to 8, cols2024[2])
        // 2024-12-01 为第 336 天：(0 + 335) / 7 = 47；且全程单调递增
        assertEquals(12 to 47, cols2024[11])
        for (i in 1 until cols2026.size) {
            assertTrue(cols2026[i].second > cols2026[i - 1].second)
        }
    }

    // ------------------------------------------------------------------
    // 28. 统一滚动边缘柔边渐隐纯数学边界验证
    // ------------------------------------------------------------------

    @Test
    fun scrollEdgeFractionVanishesAtBoundariesAndScalesSmoothly() {
        assertEquals(0f, annualScrollEdgeFraction(canScroll = false, remainingPx = 100f, thresholdPx = 40f), 1e-4f)
        assertEquals(0f, annualScrollEdgeFraction(canScroll = true, remainingPx = 0f, thresholdPx = 40f), 1e-4f)
        assertEquals(0.5f, annualScrollEdgeFraction(canScroll = true, remainingPx = 20f, thresholdPx = 40f), 1e-4f)
        assertEquals(1f, annualScrollEdgeFraction(canScroll = true, remainingPx = 999f, thresholdPx = 40f), 1e-4f)
    }

    // ------------------------------------------------------------------
    // 29. 模块编排四态严格区分（AVAILABLE / EMPTY / UNAVAILABLE / ERROR）
    // ------------------------------------------------------------------

    @Test
    fun moduleRegistryDistinguishesAllFourAvailabilityStates() {
        val base = zdt(2026, 5, 1, 10, 0, shanghai)
        val snap = AnnualReportAggregator.aggregate(
            year = 2026,
            userId = 90011L,
            contributions = listOf(
                contrib("m1", "SongA", "ArtistA", NetEaseWikiClient.TYPE_SONG, Contribution.STATUS_APPROVED, base, bizId = "1001"),
            ),
            pointRecords = emptyList(),
            completeness = AnnualDataCompleteness(
                contributionsOk = true,
                contributionsTruncated = false,
                missingContributionStreams = emptyList(),
                pointsOk = false, // 积分接口加载失败 -> 必须是 ERROR，绝非 EMPTY
                pointsTruncated = false,
                profileOk = true,
            ),
            generatedAtMillis = zdt(2026, 12, 27, 10, 0, shanghai),
            zoneId = shanghai,
        )
        val cfg = AnnualReportModuleConfig.defaultFor(90011L, 2026)
        val mods = AnnualReportModuleRegistry.evaluateModules(snap, cfg)
            .associateBy { it.id }

        assertEquals(AnnualModuleAvailability.AVAILABLE, mods[AnnualModuleId.OVERVIEW]!!.availability)
        assertEquals(AnnualModuleAvailability.ERROR, mods[AnnualModuleId.POINTS_JOURNEY]!!.availability)
        // 单条记录不足以构成代表作品榜单，对应模块应诚实标为 EMPTY
        assertEquals(AnnualModuleAvailability.EMPTY, mods[AnnualModuleId.FEATURED_ARTISTS]!!.availability)
        // 年报不挂载无历史变化依据的实时荣誉榜模块
        assertTrue(AnnualModuleId.entries.none { it.wireId.startsWith("rank_") || it.wireId == "annual_rank" })
    }

    // ------------------------------------------------------------------
    // 30. 预设切换、必备主线锁定与关闭模块零占位
    // ------------------------------------------------------------------

    @Test
    fun moduleConfigEnforcesCoreAndReflowsStoryPagesWithoutPlaceholders() {
        val snap = buildRichSnapshot(userId = 90012L)
        val fullCfg = AnnualReportModuleConfig.defaultFor(90012L, 2026, AnnualReportPreset.FULL)
        val fullPages = AnnualReportModuleRegistry.buildStoryPages(snap, fullCfg)
        assertTrue(fullPages.contains(AnnualStoryPage.AUDIT_OUTCOMES))
        assertTrue(fullPages.contains(AnnualStoryPage.POINTS_AND_BENEFITS))

        // 尝试关闭必备主线（COVER / OVERVIEW / SHARE_FINALE）必须被忽略
        val triedDisableCore = AnnualReportModuleRegistry.toggleModule(fullCfg, AnnualModuleId.COVER, false)
        assertTrue(AnnualModuleId.COVER in triedDisableCore.selectedModuleIds)

        // 精简预设：跳过审核成果与积分页，零占位
        val compactCfg = AnnualReportModuleRegistry.applyPreset(fullCfg, AnnualReportPreset.COMPACT)
        assertEquals(AnnualReportPreset.COMPACT, compactCfg.preset)
        val compactPages = AnnualReportModuleRegistry.buildStoryPages(snap, compactCfg)
        assertFalse(compactPages.contains(AnnualStoryPage.AUDIT_OUTCOMES))
        assertFalse(compactPages.contains(AnnualStoryPage.POINTS_AND_BENEFITS))
        assertEquals(AnnualStoryPage.COVER, compactPages.first())
        assertEquals(AnnualStoryPage.SHARE_FINALE, compactPages.last())

        // 最少选择（全部可选关闭）：仅剩封面 + 总览 + 分享
        val minimalCfg = fullCfg.copy(preset = AnnualReportPreset.CUSTOM, selectedModuleIds = emptySet()).normalized()
        val minimalPages = AnnualReportModuleRegistry.buildStoryPages(snap, minimalCfg)
        assertEquals(listOf(AnnualStoryPage.COVER, AnnualStoryPage.OVERVIEW, AnnualStoryPage.SHARE_FINALE), minimalPages)
    }

    // ------------------------------------------------------------------
    // 31. 模块配置 JSON 持久化、Schema 容错与账号切换隔离清理
    // ------------------------------------------------------------------

    @Test
    fun moduleConfigRoundTripsIsolatesAccountsAndClearsOnLogout() {
        val store = InMemorySnapshotStore()
        val repo = AnnualReportRepository(FakeDataSource(), store) { zdt(2026, 12, 27, 11, 0, shanghai) }

        val custom = AnnualReportModuleConfig(
            userId = 1001L,
            year = 2026,
            preset = AnnualReportPreset.CUSTOM,
            selectedModuleIds = setOf(AnnualModuleId.COVER, AnnualModuleId.DOMAIN_DISTRIBUTION),
            shareBlockIds = setOf(AnnualShareBlockId.HERO_SUMMARY, AnnualShareBlockId.HEATMAP_365),
        )
        val saved = repo.saveModuleConfig(custom)
        assertTrue(AnnualModuleId.SHARE_FINALE in saved.selectedModuleIds)

        // JSON 含未知未来或已下线旧模块 wireId 时安全忽略不崩
        val json = saved.toJson()
        json.getJSONArray("selectedModuleIds").put("rank_day")
        json.getJSONArray("selectedModuleIds").put("future_unknown_module_v9")
        json.getJSONArray("shareBlockIds").put("rank_snapshot")
        val restored = AnnualReportModuleConfig.fromJson(json)
        assertNotNull(restored)
        assertEquals(saved.selectedModuleIds, restored!!.selectedModuleIds)
        assertEquals(saved.shareBlockIds, restored.shareBlockIds)

        // 另一账号读不到 1001L 的自定义配置
        val otherUserCfg = repo.loadModuleConfig(userId = 2002L, year = 2026)
        assertEquals(AnnualReportPreset.FULL, otherUserCfg.preset)

        // 退出登录清理后恢复默认配置
        store.clearAll()
        repo.clearMemory()
        val afterLogout = repo.loadModuleConfig(userId = 1001L, year = 2026)
        assertEquals(AnnualReportPreset.FULL, afterLogout.preset)
    }

    // ------------------------------------------------------------------
    // 32. 积分峰值月份与 Snapshot Schema v3 往返（含 v2 兼容）
    // ------------------------------------------------------------------

    @Test
    fun pointsPeakMonthAndSchemaV3RoundTripWithV2Compatibility() {
        val snap = buildRichSnapshot(userId = 90013L)
        assertEquals(7, snap.points.peakMonth)
        assertEquals(305, snap.points.peakMonthEarned)

        val v3Json = snap.toJson()
        assertEquals(AnnualReportSnapshot.CURRENT_SCHEMA_VERSION, v3Json.getInt("schemaVersion"))
        val restoredV3 = AnnualReportSnapshot.fromJson(v3Json)
        assertNotNull(restoredV3)
        assertEquals(7, restoredV3!!.points.peakMonth)
        assertEquals(305, restoredV3.points.peakMonthEarned)
        assertEquals(12, restoredV3.points.monthlyEarned.size)
        assertEquals(12, restoredV3.points.monthlySpent.size)
        assertEquals(305, restoredV3.points.monthlyEarned[6])
        assertEquals(150, restoredV3.points.monthlySpent[7])

        // 模拟旧版 schemaVersion = 2 缓存且携带已下线的 rankSnapshot 字段：应安全忽略不崩
        v3Json.put("schemaVersion", 2)
        v3Json.put("rankSnapshot", org.json.JSONObject().apply {
            put("capturedAtMillis", zdt(2026, 12, 27, 10, 0, shanghai))
            put("boards", org.json.JSONArray())
        })
        val restoredV2 = AnnualReportSnapshot.fromJson(v3Json)
        assertNotNull(restoredV2)
        assertEquals(snap.totalContributions, restoredV2!!.totalContributions)
        assertEquals(snap.points.netPoints, restoredV2.points.netPoints)
    }

    // ------------------------------------------------------------------
    // 33. 分享布局引擎：消除 9:16 / 1:1 / 4:5 / 作品卡底部大空白且零重叠
    // ------------------------------------------------------------------

    @Test
    fun shareLayoutEngineEliminatesBottomVoidAndPreventsOverlapAcrossAllFormats() {
        val snap = buildRichSnapshot(userId = 90014L)
        for (fmt in AnnualShareCardFormat.entries) {
            val spec = AnnualShareCardLayoutEngine.layout(
                snap,
                AnnualShareOptions(format = fmt),
            )
            assertTrue("画幅 $fmt 至少应有 1 页", spec.pages.isNotEmpty())
            for (page in spec.pages) {
                assertTrue(page.blocks.isNotEmpty())
                // 验证每个积木块严格位于可用区内、互不重叠
                for (i in page.blocks.indices) {
                    val r = page.blocks[i].rect
                    assertTrue(r.top >= page.usableTop - 0.5f)
                    assertTrue(r.bottom <= page.usableBottom + 0.5f)
                    assertTrue(r.height > 80f)
                    if (i > 0) {
                        val prev = page.blocks[i - 1].rect
                        val sameRow = kotlin.math.abs(r.top - prev.top) <= 1f && r.left >= prev.right + 10f
                        val nextRow = r.top >= prev.bottom + 10f
                        assertTrue("积木块 $i 应与前一块同行并排无重叠或换行间距 >= 10px", sameRow || nextRow)
                    }
                }
                // 默认完整推荐组合底部空白必须远低于旧版 20% 缺陷（≤ 10%）
                if (!page.isCenteredSparse) {
                    assertTrue(
                        "画幅 $fmt 底部留白 ${page.bottomBlankRatio} 超出阈值",
                        page.bottomBlankRatio <= 0.105f,
                    )
                }
            }
        }
    }

    // ------------------------------------------------------------------
    // 34. 分享布局引擎：稀疏模块居中 & 关闭模块零占位
    // ------------------------------------------------------------------

    @Test
    fun shareLayoutCentersSparseContentAndOmitsDisabledBlocks() {
        val snap = buildRichSnapshot(userId = 90015L)
        val sparseOpts = AnnualShareOptions(
            format = AnnualShareCardFormat.STORY_9_16,
            selectedBlocks = setOf(AnnualShareBlockId.HERO_SUMMARY),
        )
        val spec = AnnualShareCardLayoutEngine.layout(snap, sparseOpts)
        assertEquals(1, spec.pages.size)
        assertEquals(listOf(AnnualShareBlockId.HERO_SUMMARY), spec.pages[0].blocks.map { it.blockId })
        assertTrue("仅 1 个积木块时应触发稀疏垂直居中", spec.pages[0].isCenteredSparse)
        assertTrue(spec.pages[0].blocks[0].rect.top > spec.pages[0].usableTop + 40f)
    }

    // ------------------------------------------------------------------
    // 35. 分享布局引擎：9:16 超量自动多卡拆分 & 1:1 安全限容不越界
    // ------------------------------------------------------------------

    @Test
    fun shareLayoutSplitsOverflowingStoryIntoMultipleCardsAndCapsSquareSafely() {
        val snap = buildRichSnapshot(userId = 90016L)
        val allBlocks = AnnualShareBlockId.entries.toSet()

        // 9:16 全选全部积木块：自动拆分为 >= 2 张连续故事卡，且每张块均不越界
        val storySpec = AnnualShareCardLayoutEngine.layout(
            snap,
            AnnualShareOptions(
                format = AnnualShareCardFormat.STORY_9_16,
                selectedBlocks = allBlocks,
            ),
        )
        assertTrue("9:16 全选所有模块应自动拆分为多张卡，实际=${storySpec.pages.size}", storySpec.pages.size >= 2)
        val placedIds = storySpec.pages.flatMap { p -> p.blocks.map { it.blockId } }
        val expectedAvailable = AnnualReportModuleRegistry.availableShareBlocks(snap).toSet()
        assertEquals(expectedAvailable, placedIds.toSet())
        for (p in storySpec.pages) {
            assertTrue(p.blocks.last().rect.bottom <= p.usableBottom + 0.5f)
        }

        // Round 3：1:1 / 3:2 / 16:9 全选所有模块均自动拆页，绝不静默丢弃用户选中模块，且零重叠零越界
        for (fmt in listOf(
            AnnualShareCardFormat.SQUARE_1_1,
            AnnualShareCardFormat.LANDSCAPE_3_2,
            AnnualShareCardFormat.LANDSCAPE_16_9,
        )) {
            for (preset in AnnualShareCardLayoutEngine.LayoutPreset.entries) {
                val spec = AnnualShareCardLayoutEngine.layout(
                    snap,
                    AnnualShareOptions(
                        format = fmt,
                        selectedBlocks = allBlocks,
                        layoutPreset = preset,
                    ),
                )
                assertEquals("画幅 $fmt / $preset 不应静默丢弃模块", 0, spec.truncatedBlockCount)
                assertTrue("画幅 $fmt / $preset 全选模块应拆页或完整排布", spec.pages.size >= 1)
                val placed = spec.pages.flatMap { p -> p.blocks.map { it.blockId } }.toSet()
                assertEquals("画幅 $fmt / $preset 应包含全部选中可用模块", expectedAvailable, placed)
                for (p in spec.pages) {
                    val audit = AnnualShareCardLayoutEngine.auditPage(p)
                    assertEquals("画幅 $fmt / $preset 应零重叠", 0, audit.overlapCount)
                    assertEquals("画幅 $fmt / $preset 应零越界", 0, audit.outOfBoundsCount)
                }
            }
        }
    }

    // ------------------------------------------------------------------
    // 37. 长文本多艺人/Emoji/不同数据量梯度（0 / 1 / 6 / 60）排版稳定性
    // ------------------------------------------------------------------

    @Test
    fun shareLayoutHandlesExtremeTextAndVariedDataVolumes() {
        val longName = "HALO STATION (Live Cinematic Bass DJ Mix 2026 Extended Anniversary Edition) 🎵🔥超长中英混排标题测试"
        val multiArtists = "Lumasi / Au5 / Dani King / Virtual Riot / Eliminate / Seven Lions"
        val lines = AnnualShareCardLayoutEngine.estimateWrappedLines(longName, maxWidthPx = 600f, textSizePx = 28f, maxLines = 2)
        assertEquals(2, lines)

        val dayMs = 24L * 3600L * 1000L
        val base = zdt(2026, 1, 2, 10, 0, shanghai)
        for (n in intArrayOf(0, 1, 3, 6, 20, 60)) {
            val items = (0 until n).map { i ->
                contrib(
                    id = "vol_${n}_$i",
                    name = if (i == 0) longName else "Work #$i",
                    artist = if (i == 0) multiArtists else "Artist ${i % 4}",
                    type = if (i % 2 == 0) NetEaseWikiClient.TYPE_SONG else NetEaseWikiClient.TYPE_ALBUM_SUPPLEMENT,
                    status = Contribution.STATUS_APPROVED,
                    createTime = base + i * dayMs,
                    bizId = "${5000 + (i % 5)}",
                )
            }
            val snap = AnnualReportAggregator.aggregate(
                year = 2026,
                userId = 90017L,
                contributions = items,
                generatedAtMillis = zdt(2026, 12, 27, 10, 0, shanghai),
                zoneId = shanghai,
            )
            val spec = AnnualShareCardLayoutEngine.layout(snap, AnnualShareOptions(AnnualShareCardFormat.STORY_9_16))
            assertTrue(spec.pages.isNotEmpty())
            assertTrue(spec.pages.all { p -> p.blocks.all { !it.rect.height.isNaN() && it.rect.height > 0f } })
        }
    }

    // ------------------------------------------------------------------
    // 38. 网易云音乐 App 深链（orpheus://）路由一致性核查
    // ------------------------------------------------------------------

    @Test
    fun appSchemeUrlRoutesContributionsToNetEaseMusicAppTargets() {
        val song = contrib("s1", "晴天", "周杰伦", NetEaseWikiClient.TYPE_LYRIC, Contribution.STATUS_APPROVED, 1000L, bizId = "186016")
        assertEquals("orpheus://song/186016", WikiLinks.appSchemeUrl(song))

        val pendingSupp = contrib("s2", "新专辑", "歌手A", NetEaseWikiClient.TYPE_ALBUM_SUPPLEMENT, Contribution.STATUS_PENDING, 1000L, bizId = "8888").apply {
            artistId = 8888L
        }
        // 待审核补充专辑尚无新专辑 ID，必须直达艺人页而非无效专辑页
        assertEquals("orpheus://artist/8888", WikiLinks.appSchemeUrl(pendingSupp))

        val approvedSupp = contrib("s3", "新专辑", "歌手A", NetEaseWikiClient.TYPE_ALBUM_SUPPLEMENT, Contribution.STATUS_APPROVED, 1000L, bizId = "99999").apply {
            artistId = 8888L
        }
        assertEquals("orpheus://album/99999", WikiLinks.appSchemeUrl(approvedSupp))
    }

    // ------------------------------------------------------------------
    // 39. 年度代表艺人语义：直属词条与作品关联统一归并 + 最低样本门槛 (>=2)
    // ------------------------------------------------------------------

    @Test
    fun topArtistsUnifiesArtistAndWorkContributionsAndEnforcesMinSampleThreshold() {
        val base = zdt(2026, 6, 1, 10, 0, shanghai)
        // 1) 单条提交不足最低门槛（< 2），不得生成代表艺人榜单
        val singleSnap = AnnualReportAggregator.aggregate(
            year = 2026,
            userId = 90018L,
            contributions = listOf(
                contrib("a1", "晴天", "周杰伦", NetEaseWikiClient.TYPE_SONG, Contribution.STATUS_APPROVED, base, bizId = "186016"),
            ),
            generatedAtMillis = zdt(2026, 12, 27, 10, 0, shanghai),
            zoneId = shanghai,
        )
        assertTrue("单条贡献不应生成 topArtists", singleSnap.works.topArtists.isEmpty())

        // 2) 同一位艺人的直接艺人词条(TYPE_ARTIST, 带 targetId) + 关联歌曲(TYPE_SONG) 必须合并为同一条目并回填 artistId
        val mergedSnap = AnnualReportAggregator.aggregate(
            year = 2026,
            userId = 90019L,
            contributions = listOf(
                contrib("a2", "周杰伦", "", NetEaseWikiClient.TYPE_ARTIST, Contribution.STATUS_APPROVED, base, bizId = "6452"),
                contrib("a3", "晴天", "周杰伦 / 客座C", NetEaseWikiClient.TYPE_SONG, Contribution.STATUS_APPROVED, base + 1000L, bizId = "186016"),
            ),
            generatedAtMillis = zdt(2026, 12, 27, 10, 0, shanghai),
            zoneId = shanghai,
        )
        assertEquals(1, mergedSnap.works.topArtists.size)
        val jay = mergedSnap.works.topArtists.first()
        assertEquals("周杰伦", jay.name)
        assertEquals(2, jay.count)
        assertEquals(6452L, jay.artistId)
        assertTrue("仅出现 1 次的客座艺人不得入榜", mergedSnap.works.topArtists.none { it.name == "客座C" })
    }

    // ------------------------------------------------------------------
    // 40. 年度积分旅程：12 个月收支守恒、不明标题归“其他”且与云贝完全隔离
    // ------------------------------------------------------------------

    @Test
    fun pointsJourneyTracks12MonthFlowsAndFallsBackUnclearTitlesToOther() {
        val pts = listOf(
            pointRecord("系统调整补偿", 40, zdt(2026, 2, 10, 9, 0, shanghai)),
            pointRecord("未知历史变动", -15, zdt(2026, 2, 12, 10, 0, shanghai)),
            pointRecord("未知专项奖励", 60, zdt(2026, 11, 5, 18, 0, shanghai)),
            // 跨年 2025 与 2027 记录必须严格排除
            pointRecord("百科编辑审核通过", 999, zdt(2025, 12, 31, 23, 59, shanghai)),
            pointRecord("百科编辑审核通过", 888, zdt(2027, 1, 1, 0, 0, shanghai)),
        )
        val snap = AnnualReportAggregator.aggregate(
            year = 2026,
            userId = 90020L,
            contributions = listOf(
                contrib("y1", "SongX", "ArtistX", NetEaseWikiClient.TYPE_SONG, Contribution.STATUS_APPROVED, zdt(2026, 4, 1, 10, 0, shanghai), yunbei = 500),
            ),
            pointRecords = pts,
            generatedAtMillis = zdt(2026, 12, 27, 10, 0, shanghai),
            zoneId = shanghai,
        )

        // 云贝奖励(500) 绝不混入积分流水(earned = 40 + 60 = 100)
        assertEquals(500, snap.audit.totalYunbei)
        assertEquals(100, snap.points.earnedPoints)
        assertEquals(15, snap.points.spentPoints)
        assertEquals(85, snap.points.netPoints)
        assertEquals(snap.points.earnedPoints, snap.points.monthlyEarned.sum())
        assertEquals(snap.points.spentPoints, snap.points.monthlySpent.sum())
        assertEquals(11, snap.points.peakMonth)
        assertEquals(60, snap.points.peakMonthEarned)
        assertEquals(40, snap.points.monthlyEarned[1])
        assertEquals(15, snap.points.monthlySpent[1])
        // 不明确事件全部诚实归入 OTHER_EARNED / OTHER_SPENT，且 hasReliableBreakdown == false
        assertEquals(100, snap.points.breakdown.otherEarned)
        assertEquals(15, snap.points.breakdown.otherSpent)
        assertFalse(snap.points.breakdown.hasReliableBreakdown)
        assertEquals(snap.points.earnedPoints, snap.points.breakdown.totalEarned)
        assertEquals(snap.points.spentPoints, snap.points.breakdown.totalSpent)
    }

    // ------------------------------------------------------------------
    // 41. 统计图友好刻度（nice ticks）与上下限边界回归（0 / 1 / 2 / 7 / 51 / 618 / 3966）
    // ------------------------------------------------------------------

    @Test
    fun chartNiceScaleHandlesFullRangeWithoutZeroDivDuplicatesOrDecimals() {
        val cases = intArrayOf(0, 1, 2, 3, 7, 51, 618, 3966, 10_000)
        for (maxVal in cases) {
            val scale = AnnualArtSpecBuilder.buildNiceScale(maxVal)
            assertEquals("最小值应恒为 0 (max=$maxVal)", 0, scale.minValue)
            assertTrue("上限必须 >= 1 防除零 (max=$maxVal)", scale.ceiling >= 1)
            assertTrue("上限必须覆盖真实最大值 (max=$maxVal, ceil=${scale.ceiling})", scale.ceiling >= maxVal)
            assertEquals("首刻度必须为 0 (max=$maxVal)", 0, scale.ticks.first())
            assertEquals("末刻度必须等于上限 (max=$maxVal)", scale.ceiling, scale.ticks.last())
            assertEquals("不得出现重复刻度 (max=$maxVal, ticks=${scale.ticks})", scale.ticks.size, scale.ticks.distinct().size)
            for (i in 1 until scale.ticks.size) {
                assertTrue("刻度必须严格递增 (max=$maxVal, ticks=${scale.ticks})", scale.ticks[i] > scale.ticks[i - 1])
            }
        }

        // 核验关键跨度的友好整数刻度分布
        assertEquals(listOf(0, 1), AnnualArtSpecBuilder.buildNiceScale(0).ticks)
        assertEquals(listOf(0, 1), AnnualArtSpecBuilder.buildNiceScale(1).ticks)
        assertEquals(listOf(0, 1, 2), AnnualArtSpecBuilder.buildNiceScale(2).ticks)
        assertEquals(listOf(0, 4, 8), AnnualArtSpecBuilder.buildNiceScale(7).ticks)
        assertEquals(listOf(0, 30, 60), AnnualArtSpecBuilder.buildNiceScale(51).ticks)
        assertEquals(listOf(0, 400, 800), AnnualArtSpecBuilder.buildNiceScale(618).ticks)
        assertEquals(listOf(0, 2000, 4000), AnnualArtSpecBuilder.buildNiceScale(3966).ticks)

        // 紧凑格式化核验
        assertEquals("0", AnnualArtSpecBuilder.formatCompactCount(0))
        assertEquals("60条", AnnualArtSpecBuilder.formatCompactCount(60, "条"))
        assertEquals("800", AnnualArtSpecBuilder.formatCompactCount(800))
        assertEquals("2k", AnnualArtSpecBuilder.formatCompactCount(2000))
        assertEquals("4k条", AnnualArtSpecBuilder.formatCompactCount(4000, "条"))
        assertEquals("1.5k", AnnualArtSpecBuilder.formatCompactCount(1500))

        // 验证月度波形归一化坐标严格对齐 0 基线与 nice-tick 上限
        val snap = buildRichSnapshot(userId = 90021L)
        val wave = AnnualArtSpecBuilder.buildMonthlyWave(snap)
        val rawMax = snap.monthlyStats.maxOfOrNull { it.totalCount } ?: 0
        val waveScale = AnnualArtSpecBuilder.buildNiceScale(rawMax)
        assertEquals(12, wave.size)
        for (pt in wave) {
            val expectedNy = 1f - (pt.count.toFloat() / waveScale.ceiling)
            assertEquals("第 ${pt.month} 月波形应严格对齐 Y 轴坐标系", expectedNy, pt.ny, 1e-4f)
            if (pt.count == 0) {
                assertEquals("0 条月份应严格落在底基线 ny=1", 1f, pt.ny, 1e-4f)
            }
        }
    }

    // ------------------------------------------------------------------
    // 42. 问题三回归：同名同艺人跨 targetId 合并去重 & 钻取弹窗零模糊泄漏
    // ------------------------------------------------------------------

    @Test
    fun sameNameSongsWithDifferentTargetIdsMergeAndDrillDownMatchesExactlyWithoutRemixLeakage() {
        val base = zdt(2026, 6, 1, 12, 0, shanghai)
        val items = listOf(
            // Wings of Fire 同名同艺人但不同 targetId（单曲版 vs 专辑版）必须合并为 1 张卡
            contrib("wf1", "Wings of Fire", "Artist Alpha", NetEaseWikiClient.TYPE_SONG, Contribution.STATUS_APPROVED, base, bizId = "10001"),
            contrib("wf2", "Wings of Fire", "Artist Alpha", NetEaseWikiClient.TYPE_LYRIC, Contribution.STATUS_APPROVED, base + 1000, bizId = "20002"),
            // 不同艺人的同名歌曲必须保持独立（给 2 条确保进入 topWorks 前 6）
            contrib("wf3", "Wings of Fire", "Artist Beta", NetEaseWikiClient.TYPE_SONG, Contribution.STATUS_APPROVED, base + 2000, bizId = "30003"),
            contrib("wf4", "Wings of Fire", "Artist Beta", NetEaseWikiClient.TYPE_LYRIC, Contribution.STATUS_APPROVED, base + 2500, bizId = "30004"),
            // DON'T KILL MY VIBE 原曲 3 条 vs Remix/Live 4 条：点击原曲钻取必须严格只返回 3 条
            contrib("dk1", "DON'T KILL MY VIBE", "Artist Gamma", NetEaseWikiClient.TYPE_SONG, Contribution.STATUS_APPROVED, base + 3000, bizId = "40001"),
            contrib("dk2", "DON'T KILL MY VIBE", "Artist Gamma", NetEaseWikiClient.TYPE_LYRIC, Contribution.STATUS_APPROVED, base + 4000, bizId = "40001"),
            contrib("dk3", "DON'T KILL MY VIBE", "Artist Gamma", NetEaseWikiClient.TYPE_LYRIC_TRANSLATION, Contribution.STATUS_APPROVED, base + 5000, bizId = "40002"),
            contrib("dk4", "DON'T KILL MY VIBE (Remix)", "Artist Gamma", NetEaseWikiClient.TYPE_SONG, Contribution.STATUS_APPROVED, base + 6000, bizId = "40003"),
            contrib("dk5", "DON'T KILL MY VIBE (VIP Remix)", "Artist Gamma", NetEaseWikiClient.TYPE_SONG, Contribution.STATUS_APPROVED, base + 7000, bizId = "40004"),
            contrib("dk6", "DON'T KILL MY VIBE (Live)", "Artist Gamma", NetEaseWikiClient.TYPE_SONG, Contribution.STATUS_APPROVED, base + 8000, bizId = "40005"),
            contrib("dk7", "DON'T KILL MY VIBE (Acoustic)", "Artist Gamma", NetEaseWikiClient.TYPE_SONG, Contribution.STATUS_APPROVED, base + 9000, bizId = "40006"),
        )

        val res = AnnualReportAggregator.aggregateWithDetails(
            year = 2026,
            userId = 90022L,
            contributions = items,
            generatedAtMillis = zdt(2026, 12, 27, 10, 0, shanghai),
            zoneId = shanghai,
        )

        val alphaWings = res.snapshot.works.topWorks.filter { it.name == "Wings of Fire" && it.artistName == "Artist Alpha" }
        assertEquals("同名同艺人不同 targetId 应合并为单张卡片", 1, alphaWings.size)
        assertEquals(2, alphaWings.first().count)

        val betaWings = res.snapshot.works.topWorks.filter { it.name == "Wings of Fire" && it.artistName == "Artist Beta" }
        assertEquals("不同艺人的同名作品不得误合并", 1, betaWings.size)
        assertEquals(2, betaWings.first().count)

        val origVibe = res.snapshot.works.topWorks.first { it.name == "DON'T KILL MY VIBE" }
        assertEquals(3, origVibe.count)
        val drilledWorks = res.details.contributions.filter { AnnualReportAggregator.matchesWorkDrillDown(it, origVibe) }
        assertEquals("钻取条数必须与卡片 count 严格相等（不泄漏 Remix/Live）", origVibe.count, drilledWorks.size)
        assertTrue(drilledWorks.all { it.name == "DON'T KILL MY VIBE" })

        val gammaArtist = res.snapshot.works.topArtists.first { it.name == "Artist Gamma" }
        val drilledArtist = res.details.contributions.filter { AnnualReportAggregator.matchesArtistDrillDown(it, gammaArtist.name) }
        assertEquals("艺人钻取条数必须与卡片 count 严格相等", gammaArtist.count, drilledArtist.size)
    }

    // ------------------------------------------------------------------
    // 43. 问题六回归：里程碑携带精确达成日期、连续冲刺起止区间与当月占比
    // ------------------------------------------------------------------

    @Test
    fun milestonesIncludeExactCrossingDatesStreakSpanAndMonthShare() {
        val dayMs = 24L * 3600L * 1000L
        val base = zdt(2026, 7, 1, 10, 0, shanghai)
        val items = ArrayList<Contribution>()
        // 连续 4 天提交，其中 7 月 2 日单日提交 6 条，共 12 条覆盖 3 类领域
        items.add(contrib("m1", "S1", "A1", NetEaseWikiClient.TYPE_SONG, Contribution.STATUS_APPROVED, base))
        for (i in 0 until 6) {
            items.add(contrib("m2_$i", "P$i", "A1", NetEaseWikiClient.TYPE_LYRIC, Contribution.STATUS_APPROVED, base + dayMs + i * 1000L))
        }
        items.add(contrib("m3", "S3", "A1", NetEaseWikiClient.TYPE_ALBUM, Contribution.STATUS_APPROVED, base + 2 * dayMs))
        for (i in 0 until 4) {
            items.add(contrib("m4_$i", "S4_$i", "A1", NetEaseWikiClient.TYPE_SONG, Contribution.STATUS_APPROVED, base + 3 * dayMs + i * 1000L))
        }

        val snap = AnnualReportAggregator.aggregate(
            year = 2026,
            userId = 90023L,
            contributions = items,
            generatedAtMillis = zdt(2026, 12, 27, 10, 0, shanghai),
            zoneId = shanghai,
        )

        val volumeMs = snap.milestones.first { it.kind == AnnualMilestoneKind.VOLUME_TIER }
        assertTrue("突破 10 条里程碑应携带精确达成时间戳", volumeMs.dateMillis != null)
        assertTrue("副标题应包含达成作品或日期", volumeMs.subtitle.contains("7 月 4 日"))

        val streakMs = snap.milestones.first { it.kind == AnnualMilestoneKind.LONGEST_STREAK }
        assertTrue("连续冲刺应展示起止日期区间", streakMs.subtitle.contains("7 月 1 日") && streakMs.subtitle.contains("7 月 4 日"))
        assertTrue(streakMs.dateMillis != null)

        val peakMs = snap.milestones.first { it.kind == AnnualMilestoneKind.PEAK_DAY }
        assertTrue("单日最高产应展示占当月比例", peakMs.subtitle.contains("50.0%"))

        val domainMs = snap.milestones.first { it.kind == AnnualMilestoneKind.MULTI_DOMAIN }
        assertTrue("全能领域里程碑应记录解锁日期", domainMs.dateMillis != null && domainMs.subtitle.contains("7 月 3 日"))
    }

    // ------------------------------------------------------------------
    // 44. 问题二回归：分享卡多页拆卡孤块再均衡与边界不越界
    // ------------------------------------------------------------------

    @Test
    fun shareLayoutRebalancesOrphanLastPageOnMultiPageStory() {
        val snap = buildRichSnapshot(userId = 90024L)
        val spec = AnnualShareCardLayoutEngine.layout(
            snap,
            AnnualShareOptions(
                format = AnnualShareCardFormat.STORY_9_16,
                selectedBlocks = AnnualShareBlockId.entries.toSet(),
            ),
        )
        assertTrue(spec.pages.size >= 2)
        for (p in spec.pages) {
            assertTrue("每页所有积木不得越过底栏", p.blocks.last().rect.bottom <= p.usableBottom + 0.5f)
            assertTrue("每页首块不得越过页头", p.blocks.first().rect.top >= p.usableTop - 0.5f)
        }
        val prevCount = spec.pages[spec.pages.lastIndex - 1].blocks.size
        val lastCount = spec.pages.last().blocks.size
        assertFalse("前一页有 >=3 块时不应把最后 1 块孤立在尾页", lastCount == 1 && prevCount >= 3)
    }

    private fun buildRichSnapshot(userId: Long): AnnualReportSnapshot {
        val base = zdt(2026, 1, 5, 10, 0, shanghai)
        val dayMs = 24L * 3600L * 1000L
        val items = (0 until 36).map { i ->
            contrib(
                id = "rich_$i",
                name = "代表作品 ${i % 5}",
                artist = "艺人A / 艺人B",
                type = when (i % 4) {
                    0 -> NetEaseWikiClient.TYPE_ALBUM_SUPPLEMENT
                    1 -> NetEaseWikiClient.TYPE_SONG
                    2 -> NetEaseWikiClient.TYPE_LYRIC
                    else -> NetEaseWikiClient.TYPE_ARTIST
                },
                status = if (i % 6 == 0) Contribution.STATUS_REJECTED else Contribution.STATUS_APPROVED,
                createTime = base + i * 9L * dayMs,
                bizId = "${3000 + (i % 5)}",
                yunbei = 10,
            )
        }
        val pts = listOf(
            pointRecord("百科编辑审核通过", 120, zdt(2026, 3, 10, 12, 0, shanghai)),
            pointRecord("百科编辑审核通过", 300, zdt(2026, 7, 15, 12, 0, shanghai)),
            pointRecord("每日签到", 5, zdt(2026, 7, 16, 8, 0, shanghai)),
            pointRecord("兑换商品「耳机」", -150, zdt(2026, 8, 1, 14, 0, shanghai)),
        )
        return AnnualReportAggregator.aggregate(
            year = 2026,
            userId = userId,
            fallbackNickname = "Tester",
            contributions = items,
            pointRecords = pts,
            generatedAtMillis = zdt(2026, 12, 27, 10, 0, shanghai),
            zoneId = shanghai,
        )
    }

    // ------------------------------------------------------------------
    // 测试辅助桩
    // ------------------------------------------------------------------

    private fun zdt(y: Int, m: Int, d: Int, h: Int, min: Int, zone: ZoneId): Long =
        ZonedDateTime.of(LocalDate.of(y, m, d), java.time.LocalTime.of(h, min), zone)
            .toInstant()
            .toEpochMilli()

    private fun contrib(
        id: String,
        name: String,
        artist: String,
        type: Int,
        status: Int,
        createTime: Long,
        sourceType: Int = type,
        bizId: String = "100",
        yunbei: Int = 0,
    ): Contribution = Contribution().apply {
        this.serverId = id
        this.name = name
        this.artistName = artist
        this.type = type
        this.sourceType = sourceType
        this.status = status
        this.createTime = createTime
        this.targetId = bizId
        this.yunbeiNum = yunbei
    }

    private fun pointRecord(
        title: String,
        points: Int,
        createTime: Long,
    ): CloudEditorClient.PointRecord = CloudEditorClient.PointRecord().apply {
        this.title = title
        this.points = points
        this.createTime = createTime
    }

    // ------------------------------------------------------------------
    // 44. 图片数据富化：严守 artistId > 0L 边界、专辑/歌曲分离与 JSON v3 往返
    // ------------------------------------------------------------------

    @Test
    fun enrichWorksMediaEnforcesStrictArtistIdAndSeparatesAlbumsFromSongs() {
        val cAlbumSup = contrib(
            id = "as1",
            name = "Midnight Archive",
            artist = "Artist Alpha",
            type = NetEaseWikiClient.TYPE_ALBUM_SUPPLEMENT,
            status = Contribution.STATUS_APPROVED,
            createTime = zdt(2026, 3, 10, 12, 0, shanghai),
            bizId = "50001",
        ).apply {
            artistId = 1001L
            coverUrl = "https://p1.music.126.net/real_supplement_cover.jpg"
            resolvedAlbumId = 50001L
        }
        val cAlbumDirect = contrib(
            id = "al1",
            name = "Glass Horizon",
            artist = "Artist Alpha",
            type = NetEaseWikiClient.TYPE_ALBUM,
            status = Contribution.STATUS_APPROVED,
            createTime = zdt(2026, 4, 1, 14, 0, shanghai),
            bizId = "50002",
        ).apply {
            artistId = 1001L
        }
        val cSong = contrib(
            id = "sg1",
            name = "Echoes in Rain",
            artist = "NoIdSoloArtist", // 无稳定 artistId，严禁按名字猜头像
            type = NetEaseWikiClient.TYPE_SONG,
            status = Contribution.STATUS_APPROVED,
            createTime = zdt(2026, 5, 2, 18, 0, shanghai),
            bizId = "60001",
        )
        val cLyric = contrib(
            id = "ly1",
            name = "Echoes in Rain",
            artist = "NoIdSoloArtist",
            type = NetEaseWikiClient.TYPE_LYRIC,
            status = Contribution.STATUS_APPROVED,
            createTime = zdt(2026, 5, 3, 18, 0, shanghai),
            bizId = "60001",
        )

        val rawSnap = AnnualReportAggregator.aggregate(
            year = 2026,
            userId = 90044L,
            contributions = listOf(cAlbumSup, cAlbumDirect, cSong, cLyric),
            pointRecords = emptyList(),
            completeness = AnnualDataCompleteness(
                contributionsOk = true,
                contributionsTruncated = false,
                missingContributionStreams = emptyList(),
                pointsOk = true,
                pointsTruncated = false,
                profileOk = true,
            ),
            generatedAtMillis = zdt(2026, 12, 27, 12, 0, shanghai),
            zoneId = shanghai,
        )

        // 直接专辑与歌曲必须严格分离
        assertEquals(2, rawSnap.works.topAlbums.size)
        assertEquals(1, rawSnap.works.topSongs.size)
        assertEquals("Echoes in Rain", rawSnap.works.topSongs.first().name)
        assertEquals(2, rawSnap.works.topSongs.first().count)

        val enriched = AnnualReportAggregator.enrichWorksMedia(
            snapshot = rawSnap,
            songCovers = mapOf(60001L to "https://p2.music.126.net/song_60001.jpg"),
            albumCovers = mapOf(50002L to "https://p2.music.126.net/album_50002.jpg"),
            artistAvatars = mapOf(
                1001L to "https://p2.music.126.net/artist_1001.jpg",
                0L to "https://p2.music.126.net/should_never_match_zero.jpg",
            ),
        )

        // 1. 补充专辑保留真实 nosKey 封面，直接专辑回填 API 封面，歌曲回填 API 封面
        val supAlbum = enriched.works.topAlbums.first { it.targetId == 50001L }
        val dirAlbum = enriched.works.topAlbums.first { it.targetId == 50002L }
        assertEquals("https://p1.music.126.net/real_supplement_cover.jpg", supAlbum.coverUrl)
        assertEquals("https://p2.music.126.net/album_50002.jpg", dirAlbum.coverUrl)
        assertEquals("https://p2.music.126.net/song_60001.jpg", enriched.works.topSongs.first().coverUrl)
        assertTrue(enriched.works.primaryCoverUrl.isNotBlank())
        assertTrue(enriched.works.worksWall.size >= 3)

        // 2. 艺人头像严守 artistId > 0L：Alpha 匹配成功，无稳定 ID 的艺人严禁回填
        val alpha = enriched.works.topArtists.first { it.name == "Artist Alpha" }
        val noIdArtist = enriched.works.topArtists.first { it.name == "NoIdSoloArtist" }
        assertEquals("https://p2.music.126.net/artist_1001.jpg", alpha.avatarUrl)
        assertEquals("", noIdArtist.avatarUrl)

        // 3. Schema v3 JSON 往返无损保留封面、头像与作品墙
        val restored = AnnualReportSnapshot.fromJson(enriched.toJson())
        assertNotNull(restored)
        assertEquals(enriched.works.primaryCoverUrl, restored!!.works.primaryCoverUrl)
        assertEquals(enriched.works.topAlbums.size, restored.works.topAlbums.size)
        assertEquals(enriched.works.topSongs.first().coverUrl, restored.works.topSongs.first().coverUrl)
        assertEquals(alpha.avatarUrl, restored.works.topArtists.first { it.name == "Artist Alpha" }.avatarUrl)
        assertEquals(enriched.works.worksWall.size, restored.works.worksWall.size)
    }

    // ------------------------------------------------------------------
    // 45. 封面主色提取与 WCAG AA (>= 4.5:1) 对比度自适应
    // ------------------------------------------------------------------

    @Test
    fun visualPaletteDominantColorAndWcagContrastCompliance() {
        // 饱和暖橙像素块应提取出稳定主色
        val warmPixels = IntArray(64) { 0xFFE86A2C.toInt() }
        val extracted = AnnualReportVisualPalette.extractDominantArgbFromPixels(warmPixels)
        assertNotNull(extracted)

        // 纯灰低饱和像素应放弃提取，触发回退默认主题
        val grayPixels = IntArray(64) { 0xFF7A7A7A.toInt() }
        assertNull(AnnualReportVisualPalette.extractDominantArgbFromPixels(grayPixels))

        // 无论输入多极端（纯黑/纯白/亮黄/深蓝），深浅底色均须满足 WCAG AA >= 4.5:1
        val darkSurface = 0xFF141418.toInt()
        val lightSurface = 0xFFFFFFFF.toInt()
        val extremes = intArrayOf(
            0xFF000000.toInt(),
            0xFFFFFFFF.toInt(),
            0xFFFFFF00.toInt(),
            0xFF0B1C5C.toInt(),
            extracted!!,
        )
        for (raw in extremes) {
            val adaptedDark = AnnualReportVisualPalette.adaptAccentForSurface(raw, darkSurface, isDark = true)
            val adaptedLight = AnnualReportVisualPalette.adaptAccentForSurface(raw, lightSurface, isDark = false)
            assertTrue(
                "Dark contrast must be >= 4.5 for 0x${Integer.toHexString(raw)}",
                AnnualReportVisualPalette.contrastRatio(adaptedDark, darkSurface) >= 4.5,
            )
            assertTrue(
                "Light contrast must be >= 4.5 for 0x${Integer.toHexString(raw)}",
                AnnualReportVisualPalette.contrastRatio(adaptedLight, lightSurface) >= 4.5,
            )
        }
    }

    // ------------------------------------------------------------------
    // 46. 作品墙模块编排开关与关闭后页面移除（零占位）
    // ------------------------------------------------------------------

    @Test
    fun worksWallModuleToggleAndEmptyGuardrail() {
        val snap = buildRichSnapshot(userId = 90046L)
        val cfg = AnnualReportModuleConfig.defaultFor(90046L, 2026, AnnualReportPreset.FULL)
        val mods = AnnualReportModuleRegistry.evaluateModules(snap, cfg).associateBy { it.id }
        assertTrue(mods.containsKey(AnnualModuleId.WORKS_WALL))

        // 同时关闭代表音乐人、代表作品、作品墙后，FEATURED_WORKS 故事页必须完全移除
        var hidden = AnnualReportModuleRegistry.toggleModule(cfg, AnnualModuleId.FEATURED_ARTISTS, false)
        hidden = AnnualReportModuleRegistry.toggleModule(hidden, AnnualModuleId.FEATURED_WORKS, false)
        hidden = AnnualReportModuleRegistry.toggleModule(hidden, AnnualModuleId.WORKS_WALL, false)
        val pages = AnnualReportModuleRegistry.buildStoryPages(snap, hidden)
        assertFalse(pages.contains(AnnualStoryPage.FEATURED_WORKS))
    }

    // ------------------------------------------------------------------
    // 47. 分享卡布局量化审计：零重叠 / 零越界 / 1:1 截断安全 / Emoji 换行估算
    // ------------------------------------------------------------------

    @Test
    fun shareLayoutAuditZeroOverlapZeroOutOfBoundsAndEmojiWrapping() {
        val snap = buildRichSnapshot(userId = 90099L)
        val allBlocks = AnnualReportModuleRegistry.availableShareBlocks(snap).toSet()
        val scenarios = listOf(
            setOf(AnnualShareBlockId.HERO_SUMMARY),
            emptySet(),
            setOf(AnnualShareBlockId.HERO_SUMMARY, AnnualShareBlockId.FEATURED_WORKS),
            setOf(AnnualShareBlockId.HERO_SUMMARY, AnnualShareBlockId.FOUR_SEASONS, AnnualShareBlockId.MILESTONES),
            allBlocks,
        )
        for (fmt in AnnualShareCardFormat.entries) {
            for (blocks in scenarios) {
                val spec = AnnualShareCardLayoutEngine.layout(
                    snap,
                    AnnualShareOptions(format = fmt, selectedBlocks = blocks),
                )
                assertTrue("format=$fmt 应至少有 1 页", spec.pages.isNotEmpty())
                for (page in spec.pages) {
                    val m = AnnualShareCardLayoutEngine.auditPage(page)
                    assertEquals("format=$fmt p=${page.pageIndex} 零重叠", 0, m.overlapCount)
                    assertEquals("format=$fmt p=${page.pageIndex} 零越界", 0, m.outOfBoundsCount)
                    assertTrue("format=$fmt p=${page.pageIndex} 底部距页脚线应 >= 24px", m.bottomGapToFooter >= 24f)
                    assertTrue("format=$fmt p=${page.pageIndex} 利用率应在合理区间", m.utilizationRatio in 0.10f..1.01f)
                }
            }
        }
        // Round 3：1:1 全选 9 模块自动拆分多张方卡，零静默丢弃、零重叠
        val sqAll = AnnualShareCardLayoutEngine.layout(
            snap,
            AnnualShareOptions(format = AnnualShareCardFormat.SQUARE_1_1, selectedBlocks = allBlocks),
        )
        assertTrue(sqAll.pages.size >= 2)
        assertEquals(0, sqAll.truncatedBlockCount)

        // 9:16 全选 9 模块自动拆分多张连续故事卡，零截断
        val stAll = AnnualShareCardLayoutEngine.layout(
            snap,
            AnnualShareOptions(format = AnnualShareCardFormat.STORY_9_16, selectedBlocks = allBlocks),
        )
        assertTrue(stAll.pages.size >= 2)
        assertEquals(0, stAll.truncatedBlockCount)

        // Emoji 代理对按单个字符计量而非双字符误算
        val emojiLines = AnnualShareCardLayoutEngine.estimateWrappedLines(
            text = "🎹✨🎵🎶🎧",
            maxWidthPx = 200f,
            textSizePx = 28f,
            maxLines = 3,
        )
        assertEquals(1, emojiLines)
    }

    private class InMemorySnapshotStore : AnnualReportRepository.AnnualSnapshotStore {
        private val map = HashMap<String, AnnualReportSnapshot>()
        private val configMap = HashMap<String, AnnualReportModuleConfig>()
        override fun read(userId: Long, year: Int): AnnualReportSnapshot? = map["${userId}_$year"]
        override fun write(snapshot: AnnualReportSnapshot) {
            map["${snapshot.userId}_${snapshot.year}"] = snapshot
        }

        override fun readConfig(userId: Long, year: Int): AnnualReportModuleConfig? = configMap["${userId}_$year"]
        override fun writeConfig(config: AnnualReportModuleConfig) {
            configMap["${config.userId}_${config.year}"] = config
        }

        override fun clearAll() {
            map.clear()
            configMap.clear()
        }
    }

    private class FakeDataSource(
        var contributionsResult: AnnualReportRepository.ContributionsFetchResult =
            AnnualReportRepository.ContributionsFetchResult(emptyList()),
        var pointsResult: AnnualReportRepository.PointsFetchResult =
            AnnualReportRepository.PointsFetchResult(emptyList(), ok = true),
        var profileResult: CloudEditorClient.Profile? = null,
        var contributionsError: WikiException? = null,
        var pointsError: WikiException? = null,
        var profileError: WikiException? = null,
    ) : AnnualReportRepository.AnnualDataSource {
        var contribFetchCount = 0

        override fun fetchProfile(token: Http.CancelToken): CloudEditorClient.Profile? {
            profileError?.let { throw it }
            return profileResult
        }

        override fun fetchContributionsForYear(
            range: AnnualTimeRange,
            token: Http.CancelToken,
            onProgress: (Int) -> Unit,
        ): AnnualReportRepository.ContributionsFetchResult {
            contribFetchCount++
            contributionsError?.let { throw it }
            onProgress(contributionsResult.items.size)
            return contributionsResult
        }

        override fun fetchPointsForYear(
            range: AnnualTimeRange,
            zoneId: ZoneId,
            seedFlow: List<CloudEditorClient.PointRecord>,
            token: Http.CancelToken,
        ): AnnualReportRepository.PointsFetchResult {
            pointsError?.let { throw it }
            return pointsResult
        }
    }
}
