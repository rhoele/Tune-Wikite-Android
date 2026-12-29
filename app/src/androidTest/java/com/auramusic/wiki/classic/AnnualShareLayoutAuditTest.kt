package com.auramusic.wiki.classic

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.io.FileOutputStream
import java.time.ZoneId
import java.time.ZonedDateTime

/**
 * 分享图片真实 Android Skia Canvas + Typeface 端到端布局量化审计测试。
 *
 * 仅使用测试夹具数据，绝不触碰真实用户账号或生产聚合缓存。
 * 覆盖 9:16 (1080×1920) 与 1:1 (1080×1080) 两种核心画幅下的：
 * - 内容数量矩阵（最少 / 精简 / 中等 / 全选多卡 / 作品墙偏重）
 * - 极端文本长度（极短 / 超长中英文 / 多艺人 / 符号数字 Emoji / 长里程碑）
 * - 图片状态矩阵（全加载含异形比例 / 部分缺失 / 全部加载失败降级）
 */
@RunWith(AndroidJUnit4::class)
class AnnualShareLayoutAuditTest {

    private val shanghai: ZoneId = ZoneId.of("Asia/Shanghai")

    private fun ts(year: Int, month: Int, day: Int, hour: Int = 14): Long =
        ZonedDateTime.of(year, month, day, hour, 0, 0, 0, shanghai).toInstant().toEpochMilli()

    private fun makeTestBitmap(w: Int, h: Int, c1: Int, c2: Int): Bitmap {
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(0f, 0f, w.toFloat(), h.toFloat(), c1, c2, Shader.TileMode.CLAMP)
        }
        c.drawRect(0f, 0f, w.toFloat(), h.toFloat(), p)
        val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 6f
            color = Color.argb(140, 255, 255, 255)
        }
        c.drawCircle(w * 0.5f, h * 0.5f, minOf(w, h) * 0.28f, ring)
        return bmp
    }

    private fun buildRichSnapshot(
        longTextMode: Boolean = false,
        shortTextMode: Boolean = false,
        worksHeavy: Boolean = false,
    ): AnnualReportSnapshot {
        val contribs = ArrayList<Contribution>()
        val worksMeta = if (longTextMode) {
            listOf(
                Triple(
                    "关于我们在仲夏夜里重新整理华语独立音乐编年史与未发行母带档案的完整特别纪念典藏版 (Remastered 2026) 🎹✨",
                    "周杰伦 / Jay Chou × 坂本龍一 (Ryuichi Sakamoto) & Friends #01",
                    NetEaseWikiClient.TYPE_ALBUM,
                ),
                Triple(
                    "The Extraordinary Symphonic Chronicles of Midnight Resonances & Unreleased Studio Demos (Deluxe Edition)",
                    "Radiohead / Thom Yorke / Jonny Greenwood feat. London Contemporary Orchestra",
                    NetEaseWikiClient.TYPE_SONG,
                ),
                Triple(
                    "雨夜电台 FM 98.7 — 城市漫游者声景档案 Vol.3 [24-bit/96kHz Hi-Res]",
                    "落日飞车 Sunset Rollercoaster × HYUKOH",
                    NetEaseWikiClient.TYPE_ALBUM_SUPPLEMENT,
                ),
                Triple(
                    "Nocturne in C-sharp Minor, Op. Posth. (Live at Carnegie Hall, 2026) 🎼",
                    "Chopin / 郎朗 Lang Lang",
                    NetEaseWikiClient.TYPE_LYRIC,
                ),
            )
        } else if (shortTextMode) {
            listOf(
                Triple("梦", "A", NetEaseWikiClient.TYPE_SONG),
                Triple("光", "B", NetEaseWikiClient.TYPE_ALBUM),
            )
        } else {
            listOf(
                Triple("Midnight Resonance", "Luna Echo", NetEaseWikiClient.TYPE_ALBUM),
                Triple("星轨回声", "林深见鹿", NetEaseWikiClient.TYPE_SONG),
                Triple("Neon Harbor (Live)", "Sunset Tape", NetEaseWikiClient.TYPE_ALBUM_SUPPLEMENT),
                Triple("纸飞机日记", "白日梦蓝", NetEaseWikiClient.TYPE_LYRIC),
            )
        }

        val coverUrls = listOf(
            "https://example.invalid/cover_square.jpg",
            "https://example.invalid/cover_wide.jpg",
            "https://example.invalid/cover_tall.jpg",
            "https://example.invalid/cover_4.jpg",
        )
        val avatarUrls = listOf(
            "https://example.invalid/avatar_1.jpg",
            "https://example.invalid/avatar_2.jpg",
            "https://example.invalid/avatar_3.jpg",
        )

        var idx = 1
        val repeatPerWork = if (worksHeavy) 12 else 5
        for (wIdx in worksMeta.indices) {
            val (wName, aName, wType) = worksMeta[wIdx]
            for (r in 0 until repeatPerWork) {
                val month = ((wIdx * 3 + r) % 12) + 1
                val day = ((r * 4 + wIdx) % 26) + 1
                contribs.add(
                    Contribution().apply {
                        serverId = "audit_${idx++}"
                        type = wType
                        sourceType = wType
                        status = if (r % 5 == 0) Contribution.STATUS_PARTIAL else Contribution.STATUS_APPROVED
                        name = wName
                        artistName = aName
                        targetId = (200000L + wIdx).toString()
                        artistId = 300000L + wIdx
                        resolvedAlbumId = if (wType == NetEaseWikiClient.TYPE_ALBUM || wType == NetEaseWikiClient.TYPE_ALBUM_SUPPLEMENT) 400000L + wIdx else 0L
                        coverUrl = coverUrls[wIdx % coverUrls.size]
                        createTime = ts(2026, month, day, (9 + r * 2) % 24)
                        yunbeiNum = if (r % 2 == 0) 10 else 0
                    },
                )
            }
        }

        val points = listOf(
            CloudEditorClient.PointRecord().apply {
                title = "编辑通过奖励"; points = 120; createTime = ts(2026, 3, 12)
            },
            CloudEditorClient.PointRecord().apply {
                title = "连续签到奖励"; points = 260; createTime = ts(2026, 7, 18)
            },
            CloudEditorClient.PointRecord().apply {
                title = "积分抽奖消耗"; points = -90; createTime = ts(2026, 8, 5)
            },
        )

        val base = AnnualReportAggregator.aggregate(
            year = 2026,
            userId = 880001L,
            fallbackNickname = if (longTextMode) "极长测试昵称_SuperLongCloudEditorNickname2026✨" else "测试云小编",
            contributions = contribs,
            pointRecords = points,
            completeness = AnnualDataCompleteness.COMPLETE,
            generatedAtMillis = ts(2026, 12, 27, 15),
            zoneId = shanghai,
        )

        val patchedArtists = base.works.topArtists.mapIndexed { i, a ->
            a.copy(avatarUrl = avatarUrls.getOrElse(i) { "" })
        }
        val patchedMilestones = if (longTextMode) {
            listOf(
                AnnualMilestone(
                    id = "m1",
                    kind = AnnualMilestoneKind.VOLUME_TIER,
                    title = "超长里程碑标题：在深夜持续修缮经典华语与古典专辑元数据档案馆",
                    subtitle = "年度关键节点",
                    metricText = "2026-12-25 · 累计 99,999 条",
                    dateMillis = ts(2026, 12, 25),
                ),
                AnnualMilestone(
                    id = "m2",
                    kind = AnnualMilestoneKind.LONGEST_STREAK,
                    title = "连续不间断曲库修缮纪录保持者 🎹✨",
                    subtitle = "耐力印记",
                    metricText = "连续 365 天不间断",
                    dateMillis = ts(2026, 10, 1),
                ),
                AnnualMilestone(
                    id = "m3",
                    kind = AnnualMilestoneKind.HIGH_APPROVAL,
                    title = "高采纳率精修标杆",
                    subtitle = "质量徽章",
                    metricText = "采纳率 98.6% · 零退回",
                    dateMillis = ts(2026, 11, 11),
                ),
            )
        } else {
            base.milestones
        }

        return base.copy(
            works = base.works.copy(topArtists = patchedArtists),
            milestones = patchedMilestones,
        )
    }

    @Test
    fun renderRealPngAuditMatrixAndVerifyMetrics() {
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        val outDir = File(ctx.externalCacheDir ?: ctx.cacheDir, "ar_layout_audit")
        outDir.deleteRecursively()
        outDir.mkdirs()

        val palette = AnnualShareCardPalette(
            isDark = true,
            backgroundArgb = 0xFF101218.toInt(),
            surfaceArgb = 0xFF1A1E28.toInt(),
            surfaceElevatedArgb = 0xFF232938.toInt(),
            primaryArgb = 0xFFE53935.toInt(),
            secondaryArgb = 0xFFFF8A65.toInt(),
            tertiaryArgb = 0xFF64B5F6.toInt(),
            onBackgroundArgb = 0xFFF5F6FA.toInt(),
            onSurfaceMutedArgb = 0xFFA7B0C0.toInt(),
        )
        val imgAllOk = mapOf(
            "https://example.invalid/cover_square.jpg" to makeTestBitmap(220, 220, 0xFF1E88E5.toInt(), 0xFF8E24AA.toInt()),
            "https://example.invalid/cover_wide.jpg" to makeTestBitmap(320, 180, 0xFF00897B.toInt(), 0xFF43A047.toInt()),
            "https://example.invalid/cover_tall.jpg" to makeTestBitmap(160, 240, 0xFFF4511E.toInt(), 0xFFFB8C00.toInt()),
            "https://example.invalid/cover_4.jpg" to makeTestBitmap(220, 220, 0xFF3949AB.toInt(), 0xFF00ACC1.toInt()),
            "https://example.invalid/avatar_1.jpg" to makeTestBitmap(200, 200, 0xFFD81B60.toInt(), 0xFF8E24AA.toInt()),
            "https://example.invalid/avatar_2.jpg" to makeTestBitmap(240, 160, 0xFF1E88E5.toInt(), 0xFF00ACC1.toInt()),
            "https://example.invalid/avatar_3.jpg" to makeTestBitmap(180, 240, 0xFF43A047.toInt(), 0xFFFDD835.toInt()),
        )
        val imgPartial = mapOf(
            "https://example.invalid/cover_square.jpg" to imgAllOk.getValue("https://example.invalid/cover_square.jpg"),
        )
        val imgEmpty = emptyMap<String, Bitmap>()

        data class CaseSpec(
            val name: String,
            val snapshot: AnnualReportSnapshot,
            val format: AnnualShareCardFormat,
            val blocks: Set<AnnualShareBlockId>,
            val imageMap: Map<String, Bitmap>,
            val theme: AnnualShareTheme = AnnualShareTheme.WARM_GOLD_VINYL,
        )

        val rich = buildRichSnapshot()
        val longSnap = buildRichSnapshot(longTextMode = true)
        val shortSnap = buildRichSnapshot(shortTextMode = true)
        val worksHeavySnap = buildRichSnapshot(worksHeavy = true)
        val allBlocks = AnnualReportModuleRegistry.availableShareBlocks(rich).toSet()

        val cases = listOf(
            // 1. 内容数量矩阵 (9:16 & 1:1)
            CaseSpec("01_minimal_9x16", rich, AnnualShareCardFormat.STORY_9_16, setOf(AnnualShareBlockId.HERO_SUMMARY), imgAllOk),
            CaseSpec("02_minimal_1x1", rich, AnnualShareCardFormat.SQUARE_1_1, setOf(AnnualShareBlockId.HERO_SUMMARY), imgAllOk),
            CaseSpec("03_compact_default_9x16", rich, AnnualShareCardFormat.STORY_9_16, emptySet(), imgAllOk),
            CaseSpec("04_compact_default_1x1", rich, AnnualShareCardFormat.SQUARE_1_1, emptySet(), imgAllOk),
            CaseSpec("05_full_all9_9x16", rich, AnnualShareCardFormat.STORY_9_16, allBlocks, imgAllOk),
            CaseSpec("06_full_all9_1x1", rich, AnnualShareCardFormat.SQUARE_1_1, allBlocks, imgAllOk),
            CaseSpec("07_works_heavy_9x16", worksHeavySnap, AnnualShareCardFormat.WORKS_9_16, emptySet(), imgAllOk, AnnualShareTheme.DAYLIGHT_PAPER),
            CaseSpec("08_works_featured_1x1", worksHeavySnap, AnnualShareCardFormat.SQUARE_1_1, setOf(AnnualShareBlockId.HERO_SUMMARY, AnnualShareBlockId.FEATURED_WORKS), imgAllOk),
            // 2. 极端文本长度矩阵
            CaseSpec("09_short_text_1x1", shortSnap, AnnualShareCardFormat.SQUARE_1_1, setOf(AnnualShareBlockId.HERO_SUMMARY, AnnualShareBlockId.FEATURED_WORKS), imgAllOk),
            CaseSpec("10_long_zh_en_emoji_9x16", longSnap, AnnualShareCardFormat.STORY_9_16, setOf(AnnualShareBlockId.HERO_SUMMARY, AnnualShareBlockId.FEATURED_WORKS, AnnualShareBlockId.MILESTONES), imgAllOk),
            CaseSpec("11_long_zh_en_emoji_1x1", longSnap, AnnualShareCardFormat.SQUARE_1_1, setOf(AnnualShareBlockId.FEATURED_WORKS, AnnualShareBlockId.MILESTONES), imgAllOk),
            // 3. 图片状态矩阵（部分缺失 + 全加载失败降级）
            CaseSpec("12_img_partial_9x16", rich, AnnualShareCardFormat.WORKS_9_16, emptySet(), imgPartial),
            CaseSpec("13_img_failed_fallback_9x16", rich, AnnualShareCardFormat.WORKS_9_16, emptySet(), imgEmpty),
            CaseSpec("14_four_seasons_1x1", rich, AnnualShareCardFormat.SQUARE_1_1, setOf(AnnualShareBlockId.HERO_SUMMARY, AnnualShareBlockId.FOUR_SEASONS), imgEmpty, AnnualShareTheme.DAYLIGHT_PAPER),
        )

        val reportArr = JSONArray()
        try {
            for (c in cases) {
                val baseOpts = AnnualShareOptions(
                    format = c.format,
                    theme = c.theme,
                    includeNickname = true,
                    selectedBlocks = c.blocks,
                )
                val spec = AnnualShareCardLayoutEngine.layout(c.snapshot, baseOpts)
                assertTrue("${c.name} must produce >= 1 page", spec.pages.isNotEmpty())

                for (page in spec.pages) {
                    val m = AnnualShareCardLayoutEngine.auditPage(page)
                    assertEquals("${c.name} p${page.pageIndex} overlap", 0, m.overlapCount)
                    assertEquals("${c.name} p${page.pageIndex} outOfBounds", 0, m.outOfBoundsCount)
                    assertTrue("${c.name} p${page.pageIndex} bottomGap >= 24", m.bottomGapToFooter >= 24f)

                    val w = c.format.widthPx
                    val h = c.format.heightPx
                    val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                    val fileName = "${c.name}_p${page.pageIndex + 1}of${page.pageCount}.png"
                    val outFile = File(outDir, fileName)
                    try {
                        val canvas = Canvas(bmp)
                        AnnualCanvasRenderer.drawShareCard(
                            canvas = canvas,
                            targetWidth = w.toFloat(),
                            targetHeight = h.toFloat(),
                            snapshot = c.snapshot,
                            basePalette = palette,
                            options = baseOpts.copy(pageIndex = page.pageIndex),
                            imageMap = c.imageMap,
                        )
                        FileOutputStream(outFile).use { fos ->
                            assertTrue(bmp.compress(Bitmap.CompressFormat.PNG, 95, fos))
                        }
                    } finally {
                        bmp.recycle()
                    }

                    val decoded = BitmapFactory.decodeFile(outFile.absolutePath)
                    assertNotNull("$fileName must decode cleanly", decoded)
                    assertEquals(w, decoded.width)
                    assertEquals(h, decoded.height)
                    decoded.recycle()
                    assertTrue("$fileName size > 10KB", outFile.length() > 10_000L)

                    reportArr.put(
                        JSONObject().apply {
                            put("file", fileName)
                            put("case", c.name)
                            put("format", c.format.name)
                            put("canvas", "${w}x${h}")
                            put("page", "${page.pageIndex + 1}/${page.pageCount}")
                            put("blocks", page.blocks.joinToString(",") { it.blockId.wireId })
                            put("truncatedBlocks", spec.truncatedBlockCount)
                            put("utilizationPct", String.format(java.util.Locale.ROOT, "%.1f", m.utilizationRatio * 100f))
                            put("topGapPx", m.topGap.toInt())
                            put("bottomGapToFooterPx", m.bottomGapToFooter.toInt())
                            put("maxEmptyVerticalGapPx", m.maxEmptyVerticalGap.toInt())
                            put("overlapCount", m.overlapCount)
                            put("outOfBoundsCount", m.outOfBoundsCount)
                            put("fileBytes", outFile.length())
                        },
                    )
                }
            }
            File(outDir, "metrics.json").writeText(reportArr.toString(2))
        } finally {
            imgAllOk.values.forEach { if (!it.isRecycled) it.recycle() }
        }
    }
}
