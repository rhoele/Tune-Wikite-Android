package com.auramusic.wiki.classic

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.io.FileOutputStream
import java.time.ZoneId
import java.time.ZonedDateTime

/**
 * Round 3 Final UX Quality Gate 真机 Android Skia 渲染验收测试：
 * 直接使用与正式分享工坊 100% 同源的 AnnualCanvasRenderer / AnnualShareCardLayoutEngine /
 * AnnualWorkWallEngine / AnnualShareExtensionsRenderer 生成真实 PNG 对照图与极端压力测试图。
 */
@RunWith(AndroidJUnit4::class)
class AnnualQualityGateRenderTest {

    private val shanghai: ZoneId = ZoneId.of("Asia/Shanghai")

    private fun ts(year: Int, month: Int, day: Int, hour: Int = 14): Long =
        ZonedDateTime.of(year, month, day, hour, 0, 0, 0, shanghai).toInstant().toEpochMilli()

    private fun makeDistinctCover(idx: Int): Bitmap {
        val palettes = arrayOf(
            0xFF1A535C.toInt() to 0xFF4ECDC4.toInt(),
            0xFF2B2D42.toInt() to 0xFFEF233C.toInt(),
            0xFF3A0CA3.toInt() to 0xFF7209B7.toInt(),
            0xFF003049.toInt() to 0xFFF77F00.toInt(),
            0xFF1B4332.toInt() to 0xFF52B788.toInt(),
            0xFF5F0F40.toInt() to 0xFFFB8B24.toInt(),
            0xFF1D3557.toInt() to 0xFFE63946.toInt(),
            0xFF22223B.toInt() to 0xFF9A8C98.toInt(),
            0xFF0B132B.toInt() to 0xFF5BC0BE.toInt(),
            0xFF3D405B.toInt() to 0xFFE07A5F.toInt(),
            0xFF264653.toInt() to 0xFF2A9D8F.toInt(),
            0xFF4A4E69.toInt() to 0xFFC9ADA7.toInt(),
            0xFF14213D.toInt() to 0xFFFCA311.toInt(),
            0xFF2D00F7.toInt() to 0xFFBC00DD.toInt(),
            0xFF006D77.toInt() to 0xFF83C5BE.toInt(),
            0xFF370617.toInt() to 0xFFDC2F02.toInt(),
        )
        val (c1, c2) = palettes[idx % palettes.size]
        val s = 240
        val bmp = Bitmap.createBitmap(s, s, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(0f, 0f, s.toFloat(), s.toFloat(), c1, c2, Shader.TileMode.CLAMP)
        }
        c.drawRect(0f, 0f, s.toFloat(), s.toFloat(), p)
        val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 8f
            color = Color.argb(150, 255, 255, 255)
        }
        c.drawCircle(s * 0.5f, s * 0.5f, s * 0.30f, ring)
        val txt = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 54f
            typeface = Typeface.DEFAULT_BOLD
            textAlign = Paint.Align.CENTER
        }
        c.drawText((idx + 1).toString().padStart(2, '0'), s * 0.5f, s * 0.58f, txt)
        return bmp
    }

    private fun savePng(file: File, bmp: Bitmap) {
        file.parentFile?.mkdirs()
        FileOutputStream(file).use { out ->
            bmp.compress(Bitmap.CompressFormat.PNG, 95, out)
        }
    }

    private fun stitchHorizontal(bitmaps: List<Pair<String, Bitmap>>, targetHeight: Int = 1100): Bitmap {
        val gap = 28
        val headerH = 64
        val pad = 28
        val scaled = bitmaps.map { (label, b) ->
            val ratio = targetHeight.toFloat() / b.height.toFloat()
            val w = (b.width * ratio).toInt().coerceAtLeast(100)
            label to Bitmap.createScaledBitmap(b, w, targetHeight, true)
        }
        val totalW = pad * 2 + scaled.sumOf { it.second.width } + gap * (scaled.size - 1).coerceAtLeast(0)
        val totalH = pad * 2 + headerH + targetHeight
        val out = Bitmap.createBitmap(totalW, totalH, Bitmap.Config.ARGB_8888)
        val c = Canvas(out)
        c.drawColor(0xFF0E131A.toInt())
        val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFFEAF2F8.toInt()
            textSize = 30f
            typeface = Typeface.DEFAULT_BOLD
        }
        var x = pad
        for ((label, b) in scaled) {
            c.drawText(label, x.toFloat(), (pad + 42).toFloat(), labelPaint)
            c.drawBitmap(b, x.toFloat(), (pad + headerH).toFloat(), null)
            x += b.width + gap
            b.recycle()
        }
        return out
    }

    private fun buildSnapshot(
        longText: Boolean = false,
        hugePoints: Boolean = false,
    ): Pair<AnnualReportSnapshot, Map<String, Bitmap>> {
        val contribs = ArrayList<Contribution>()
        val imageMap = LinkedHashMap<String, Bitmap>()
        val titles = if (longText) {
            listOf(
                "关于我们在仲夏夜重新整理华语独立音乐编年史与未发行母带档案特别纪念版 (Remastered 2026) 🎹✨" to "周杰伦 Jay Chou × 坂本龍一 Ryuichi Sakamoto & Friends",
                "The Extraordinary Symphonic Chronicles of Midnight Resonances & Unreleased Studio Demos (Deluxe Edition)" to "Radiohead / Thom Yorke / London Contemporary Orchestra",
                "雨夜电台 FM 98.7 — 城市漫游者声景档案 Vol.3 [24-bit/96kHz Hi-Res] 🎧🌙" to "落日飞车 Sunset Rollercoaster × HYUKOH",
                "Nocturne in C-sharp Minor, Op. Posth. (Live at Carnegie Hall, 2026) 🎼🎻" to "Frédéric Chopin / 郎朗 Lang Lang",
                "超级无敌长的中文专辑名称测试包含数字2026与English混排以及🔥🎵💿表情符号完整校验" to "超长组合艺人名称甲乙丙丁戊己庚辛壬癸 Ensemble",
                "Interstellar Ambient Soundscapes & Analog Synthesizer Improvisations Part IV" to "Brian Eno × Max Richter",
                "东京午夜便利店 Lo-Fi Hip Hop 磁带修复计划 (Tape Transfer 1998-2026)" to "Nujabes Tribute Collective",
                "星际穿越原声黑胶重制典藏版 · Hans Zimmer Live in Prague 🌌" to "Hans Zimmer & The Czech National Symphony Orchestra",
                "霓虹港湾 Neon Harbor (Extended Club Dub Mix) 🌊⚡" to "Sunset Tape / Midnight Runners",
                "纸飞机日记 Paper Plane Diary — 青春校园民谣全收录" to "白日梦蓝 Daydream Blue",
                "Digital Dreamscape Symphony No. 9 in D Minor [SACD ISO]" to "Virtual Philharmonic Orchestra",
                "夏日限定汽水气泡声学实验唱片 Vol.12 🍋🧊" to "海风俱乐部 Sea Breeze Club",
                "失重空间 Zero Gravity Acoustic Sessions (Unplugged)" to "Luna Echo × Starlight",
                "赛博朋克 2099 地下合成器浪潮选集 Synthwave Anthology" to "Kavinsky / Carpenter Brut Tribute",
                "江南雨巷古筝与电子环境音跨界合作专辑 🎋🌧️" to "云水禅心工作室 × Ambient Lab",
                "Final Encore: Live at Budokan 2026 Complete Recording" to "The Midnight Echoes Quartet",
            )
        } else {
            listOf(
                "Midnight Resonance" to "Luna Echo",
                "星轨回声" to "林深见鹿",
                "Neon Harbor (Live)" to "Sunset Tape",
                "纸飞机日记" to "白日梦蓝",
                "Velvet Horizon" to "Kaito",
                "雨夜电台 FM98" to "落日漫游",
                "Analog Dreams" to "Synth Wave",
                "长安夜未央" to "青衫客",
                "Solaris Overture" to "Nova Quartet",
                "海风与白噪音" to "潮汐实验室",
                "Nocturne 2026" to "Clara Lin",
                "黑胶时间胶囊" to "胶片电台",
                "Glass Garden" to "Mori",
                "城市边缘微光" to "晚风乐队",
                "Kinetic Pulse" to "Vektor",
                "冬日暖阳序曲" to "拾光音乐",
            )
        }
        var id = 1
        titles.forEachIndexed { idx, (name, artist) ->
            val url = "https://quality-gate.local/cover_$idx.png"
            imageMap[url] = makeDistinctCover(idx)
            val repeats = (18 - idx).coerceAtLeast(2)
            for (r in 0 until repeats) {
                val month = ((idx + r) % 12) + 1
                val day = ((idx * 3 + r * 2) % 27) + 1
                contribs.add(
                    Contribution().apply {
                        serverId = "qg_${id++}"
                        type = if (idx % 2 == 0) NetEaseWikiClient.TYPE_ALBUM_SUPPLEMENT else NetEaseWikiClient.TYPE_SONG
                        targetId = (20000L + idx).toString()
                        artistId = 5000L + idx
                        resolvedAlbumId = 30000L + idx
                        this.name = name
                        artistName = artist
                        coverUrl = url
                        status = if (r % 9 == 0) Contribution.STATUS_REJECTED else Contribution.STATUS_APPROVED
                        createTime = ts(2026, month, day, (idx + r) % 24)
                        yunbeiNum = if (hugePoints) 5000 else 15
                    },
                )
            }
        }
        val points = if (hugePoints) {
            listOf(
                CloudEditorClient.PointRecord().apply {
                    createTime = ts(2026, 7, 15)
                    points = 99_999_999
                    title = "年度曲库卓越贡献特别激励奖励"
                },
                CloudEditorClient.PointRecord().apply {
                    createTime = ts(2026, 9, 20)
                    points = -88_888_888
                    title = "年度限量黑胶典藏礼盒与黑胶VIP权益兑换"
                },
                CloudEditorClient.PointRecord().apply {
                    createTime = ts(2026, 11, 11)
                    points = 12_345_678
                    title = "双十一曲库共建冲刺翻倍奖励"
                },
                CloudEditorClient.PointRecord().apply {
                    createTime = ts(2026, 12, 20)
                    points = -2_345_678
                    title = "年底云贝与周边权益礼包兑换"
                },
            )
        } else {
            listOf(
                CloudEditorClient.PointRecord().apply {
                    createTime = ts(2026, 3, 10)
                    points = 125_000
                    title = "春季共建奖励"
                },
                CloudEditorClient.PointRecord().apply {
                    createTime = ts(2026, 7, 18)
                    points = 107_390
                    title = "暑期曲库冲刺奖励"
                },
                CloudEditorClient.PointRecord().apply {
                    createTime = ts(2026, 9, 5)
                    points = -167_850
                    title = "黑胶权益兑换"
                },
            )
        }
        val snapshot = AnnualReportAggregator.aggregate(
            year = 2026,
            userId = 9527L,
            fallbackNickname = if (longText) "超长云小编昵称测试_CloudEditor2026🎵" else "云小编",
            profile = CloudEditorClient.Profile().apply {
                level = 5
                totalPoints = 999_999
            },
            contributions = contribs,
            pointRecords = points,
            generatedAtMillis = ts(2026, 12, 28, 1),
            zoneId = shanghai,
        )
        return snapshot to imageMap
    }

    private fun renderBitmap(
        snapshot: AnnualReportSnapshot,
        palette: AnnualShareCardPalette,
        options: AnnualShareOptions,
        imageMap: Map<String, Bitmap>,
    ): Bitmap {
        val bmp = Bitmap.createBitmap(
            options.format.widthPx,
            options.format.heightPx,
            Bitmap.Config.ARGB_8888,
        )
        val canvas = Canvas(bmp)
        AnnualCanvasRenderer.drawShareCard(
            canvas = canvas,
            targetWidth = options.format.widthPx.toFloat(),
            targetHeight = options.format.heightPx.toFloat(),
            snapshot = snapshot,
            basePalette = palette,
            options = options,
            imageMap = imageMap,
        )
        return bmp
    }

    @Test
    fun renderAllQualityGateArtifacts() {
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        val outDir = File(ctx.getExternalFilesDir(null), "quality_gate").apply { mkdirs() }
        val palette = AnnualShareCardPalette.resolve(
            theme = AnnualShareTheme.SPECTRUM_CYAN,
            appBase = AnnualShareCardPalette(
                isDark = true,
                backgroundArgb = 0xFF0A141A.toInt(),
                surfaceArgb = 0xFF132028.toInt(),
                surfaceElevatedArgb = 0xFF1B2B35.toInt(),
                primaryArgb = 0xFF1EE3CF.toInt(),
                secondaryArgb = 0xFF56CCF2.toInt(),
                tertiaryArgb = 0xFFFFB74D.toInt(),
                onBackgroundArgb = 0xFFF2F7FA.toInt(),
                onSurfaceMutedArgb = 0xFF9EB3C0.toInt(),
                successArgb = 0xFF4CD97B.toInt(),
                warningArgb = 0xFFFFB74D.toInt(),
                dangerArgb = 0xFFFF6B6B.toInt(),
            ),
        )

        val (normalSnap, normalImgs) = buildSnapshot(longText = false, hugePoints = false)
        val (stressSnap, stressImgs) = buildSnapshot(longText = true, hugePoints = true)

        // 1. 三种作品墙主题对照图（同一 16 件作品）
        val wallPairs = ArrayList<Pair<String, Bitmap>>()
        for (wt in AnnualWorkWallEngine.WallTheme.entries) {
            val opts = AnnualShareOptions(
                format = AnnualShareCardFormat.WORKS_9_16,
                theme = AnnualShareTheme.SPECTRUM_CYAN,
                selectedBlocks = setOf(AnnualShareBlockId.WORK_WALL),
                workWallConfig = AnnualWorkWallEngine.WallConfig(
                    theme = wt,
                    mode = AnnualWorkWallEngine.WallMode.FULL,
                    denseStoryGrid = true,
                ),
            )
            val bmp = renderBitmap(normalSnap, palette, opts, normalImgs)
            savePng(File(outDir, "wall_theme_${wt.wireId}.png"), bmp)
            wallPairs.add("${wt.label} (${wt.name})" to bmp)
        }
        val wallCompare = stitchHorizontal(wallPairs, targetHeight = 1280)
        savePng(File(outDir, "01_wall_3themes_compare.png"), wallCompare)
        wallCompare.recycle()
        wallPairs.forEach { it.second.recycle() }

        // 2. 三种 Bento 预设 × 4 种画幅对照图 + 4 种画幅正式导出 PNG
        val bentoBlocks = setOf(
            AnnualShareBlockId.HERO_SUMMARY,
            AnnualShareBlockId.MONTHLY_WAVEFORM,
            AnnualShareBlockId.FOUR_SEASONS,
            AnnualShareBlockId.AUDIT_SUMMARY,
            AnnualShareBlockId.MILESTONES,
            AnnualShareBlockId.POINTS_JOURNEY,
            AnnualShareBlockId.WORK_WALL,
        )
        val formats = listOf(
            AnnualShareCardFormat.STORY_9_16 to "9x16",
            AnnualShareCardFormat.SQUARE_1_1 to "1x1",
            AnnualShareCardFormat.LANDSCAPE_3_2 to "3x2",
            AnnualShareCardFormat.LANDSCAPE_16_9 to "16x9",
        )
        for ((fmt, tag) in formats) {
            val presetBmps = ArrayList<Pair<String, Bitmap>>()
            for (preset in AnnualShareCardLayoutEngine.LayoutPreset.entries) {
                val opts = AnnualShareOptions(
                    format = fmt,
                    theme = AnnualShareTheme.SPECTRUM_CYAN,
                    selectedBlocks = bentoBlocks,
                    layoutPreset = preset,
                    pageIndex = 0,
                )
                val bmp = renderBitmap(normalSnap, palette, opts, normalImgs)
                if (preset == AnnualShareCardLayoutEngine.LayoutPreset.EDITORIAL) {
                    savePng(File(outDir, "03_export_$tag.png"), bmp)
                }
                presetBmps.add("${preset.label} ($tag)" to bmp)
            }
            val compare = stitchHorizontal(presetBmps, targetHeight = if (fmt.isLandscape) 640 else 960)
            savePng(File(outDir, "02_bento_compare_$tag.png"), compare)
            compare.recycle()
            presetBmps.forEach { it.second.recycle() }
        }

        // 3. 积分模块极大数值 + 长文本多行压力测试（4 画幅）
        val pointsPairs = ArrayList<Pair<String, Bitmap>>()
        for ((fmt, tag) in formats) {
            val opts = AnnualShareOptions(
                format = fmt,
                theme = AnnualShareTheme.SPECTRUM_CYAN,
                selectedBlocks = setOf(
                    AnnualShareBlockId.AUDIT_SUMMARY,
                    AnnualShareBlockId.POINTS_JOURNEY,
                    AnnualShareBlockId.MILESTONES,
                ),
                layoutPreset = AnnualShareCardLayoutEngine.LayoutPreset.MOSAIC,
            )
            val bmp = renderBitmap(stressSnap, palette, opts, stressImgs)
            pointsPairs.add("Points Stress ($tag)" to bmp)
        }
        val pointsCompare = stitchHorizontal(pointsPairs, targetHeight = 860)
        savePng(File(outDir, "04_stress_points_4formats.png"), pointsCompare)
        pointsCompare.recycle()
        pointsPairs.forEach { it.second.recycle() }

        // 4. 作品墙 + 代表作品超长中英混排/Emoji 名称压力测试
        val longNamePairs = ArrayList<Pair<String, Bitmap>>()
        for (wt in AnnualWorkWallEngine.WallTheme.entries) {
            val opts = AnnualShareOptions(
                format = AnnualShareCardFormat.WORKS_9_16,
                theme = AnnualShareTheme.SPECTRUM_CYAN,
                selectedBlocks = setOf(AnnualShareBlockId.WORK_WALL),
                workWallConfig = AnnualWorkWallEngine.WallConfig(theme = wt, mode = AnnualWorkWallEngine.WallMode.CURATED),
            )
            val bmp = renderBitmap(stressSnap, palette, opts, stressImgs)
            longNamePairs.add("LongName ${wt.label}" to bmp)
        }
        val featOpts = AnnualShareOptions(
            format = AnnualShareCardFormat.STORY_9_16,
            theme = AnnualShareTheme.SPECTRUM_CYAN,
            selectedBlocks = setOf(AnnualShareBlockId.HERO_SUMMARY, AnnualShareBlockId.FEATURED_WORKS),
            includeNickname = true,
        )
        longNamePairs.add("LongName 代表作品" to renderBitmap(stressSnap, palette, featOpts, stressImgs))
        val longCompare = stitchHorizontal(longNamePairs, targetHeight = 1120)
        savePng(File(outDir, "05_stress_long_names.png"), longCompare)
        longCompare.recycle()
        longNamePairs.forEach { it.second.recycle() }

        normalImgs.values.forEach { it.recycle() }
        stressImgs.values.forEach { it.recycle() }
        assertTrue(File(outDir, "01_wall_3themes_compare.png").length() > 10_000)
        assertTrue(File(outDir, "02_bento_compare_16x9.png").length() > 10_000)
        assertTrue(File(outDir, "04_stress_points_4formats.png").length() > 10_000)
        assertTrue(File(outDir, "05_stress_long_names.png").length() > 10_000)
    }

    private fun buildWorksSnapshot(workCount: Int): Pair<AnnualReportSnapshot, Map<String, Bitmap>> {
        val contribs = ArrayList<Contribution>()
        val imageMap = LinkedHashMap<String, Bitmap>()
        val baseTitles = listOf(
            "Midnight Resonance" to "Luna Echo",
            "星轨回声" to "林深见鹿",
            "Neon Harbor (Live)" to "Sunset Tape",
            "纸飞机日记" to "白日梦蓝",
            "Velvet Horizon" to "Kaito",
            "雨夜电台 FM98" to "落日漫游",
            "Analog Dreams" to "Synth Wave",
            "长安夜未央" to "青衫客",
            "Solaris Overture" to "Nova Quartet",
            "海风与白噪音" to "潮汐实验室",
            "Nocturne 2026" to "Clara Lin",
            "黑胶时间胶囊" to "胶片电台",
            "Glass Garden" to "Mori",
            "城市边缘微光" to "晚风乐队",
            "Kinetic Pulse" to "Vektor",
            "冬日暖阳序曲" to "拾光音乐",
            "Deep Ocean Drift" to "Azure Tape",
            "星河漫游指南" to "北极星乐团",
            "Amber Dusk" to "Haze Trio",
            "午夜留声机 Vol.20" to "银色唱片社",
        )
        var id = 1
        for (idx in 0 until workCount) {
            val (name, artist) = baseTitles[idx % baseTitles.size]
            val fullName = if (idx < baseTitles.size) name else "$name #${idx + 1}"
            val url = "https://ww-refinement.local/cover_$idx.png"
            imageMap[url] = makeDistinctCover(idx)
            val repeats = (22 - idx).coerceAtLeast(2)
            for (r in 0 until repeats) {
                val month = ((idx + r) % 12) + 1
                val day = ((idx * 3 + r * 2) % 27) + 1
                contribs.add(
                    Contribution().apply {
                        serverId = "wwr_${id++}"
                        type = if (idx % 2 == 0) NetEaseWikiClient.TYPE_ALBUM_SUPPLEMENT else NetEaseWikiClient.TYPE_SONG
                        targetId = (40000L + idx).toString()
                        artistId = 7000L + idx
                        resolvedAlbumId = 50000L + idx
                        this.name = fullName
                        artistName = artist
                        coverUrl = url
                        status = if (r % 8 == 0) Contribution.STATUS_REJECTED else Contribution.STATUS_APPROVED
                        createTime = ts(2026, month, day, (idx + r) % 24)
                        yunbeiNum = 15
                    },
                )
            }
        }
        val snapshot = AnnualReportAggregator.aggregate(
            year = 2026,
            userId = 9527L,
            fallbackNickname = "云小编",
            profile = CloudEditorClient.Profile().apply {
                level = 5
                totalPoints = 999_999
            },
            contributions = contribs,
            pointRecords = listOf(
                CloudEditorClient.PointRecord().apply {
                    createTime = ts(2026, 7, 18)
                    points = 128_000
                    title = "年度共建激励"
                },
            ),
            generatedAtMillis = ts(2026, 12, 28, 1),
            zoneId = shanghai,
        )
        return snapshot to imageMap
    }

    /**
     * Work Wall Layout & Share Preview Refinement 专项真机渲染验收：
     * 覆盖 4 / 8 / 16 / 20 件作品 × 3 种艺术主题 × 9:16 / 1:1 / 16:9 / 3:2 / 4:5 画幅 + 兄弟模块协同排版。
     */
    @Test
    fun renderWorkWallRefinementArtifacts() {
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        val outDir = File(ctx.getExternalFilesDir(null), "work_wall_refinement").apply { mkdirs() }
        val palette = AnnualShareCardPalette.resolve(
            theme = AnnualShareTheme.SPECTRUM_CYAN,
            appBase = AnnualShareCardPalette(
                isDark = true,
                backgroundArgb = 0xFF0A141A.toInt(),
                surfaceArgb = 0xFF132028.toInt(),
                surfaceElevatedArgb = 0xFF1B2B35.toInt(),
                primaryArgb = 0xFF1EE3CF.toInt(),
                secondaryArgb = 0xFF56CCF2.toInt(),
                tertiaryArgb = 0xFFFFB74D.toInt(),
                onBackgroundArgb = 0xFFF2F7FA.toInt(),
                onSurfaceMutedArgb = 0xFF9EB3C0.toInt(),
                successArgb = 0xFF4CD97B.toInt(),
                warningArgb = 0xFFFFB74D.toInt(),
                dangerArgb = 0xFFFF6B6B.toInt(),
            ),
        )

        val counts = listOf(4, 8, 16, 20)
        val formats = listOf(
            AnnualShareCardFormat.STORY_9_16 to "9x16",
            AnnualShareCardFormat.SQUARE_1_1 to "1x1",
            AnnualShareCardFormat.LANDSCAPE_16_9 to "16x9",
            AnnualShareCardFormat.LANDSCAPE_3_2 to "3x2",
            AnnualShareCardFormat.HEATMAP_4_5 to "4x5",
        )

        // 1. 4 / 8 / 16 / 20 件作品 × 3 主题（9:16、1:1、16:9）矩阵图
        for (count in counts) {
            val (snap, imgs) = buildWorksSnapshot(count)
            for ((fmt, tag) in formats.take(3)) {
                val pairs = ArrayList<Pair<String, Bitmap>>()
                for (wt in AnnualWorkWallEngine.WallTheme.entries) {
                    val opts = AnnualShareOptions(
                        format = fmt,
                        theme = AnnualShareTheme.SPECTRUM_CYAN,
                        selectedBlocks = setOf(AnnualShareBlockId.WORK_WALL),
                        workWallConfig = AnnualWorkWallEngine.WallConfig(
                            theme = wt,
                            mode = AnnualWorkWallEngine.WallMode.FULL,
                            isSquare = fmt == AnnualShareCardFormat.SQUARE_1_1,
                        ),
                        pageIndex = 0,
                    )
                    val layout = AnnualShareCardLayoutEngine.layout(snap, opts)
                    val pageCount = layout.pages.size.coerceAtLeast(1)
                    // 首页
                    val p0 = renderBitmap(snap, palette, opts.copy(pageIndex = 0), imgs)
                    pairs.add("${wt.label} ${count}件 P1/$pageCount" to p0)
                    // 若为多页，额外附上尾页验证均衡分页与尾页构图
                    if (pageCount > 1) {
                        val pLast = renderBitmap(snap, palette, opts.copy(pageIndex = pageCount - 1), imgs)
                        pairs.add("${wt.label} ${count}件 P$pageCount/$pageCount" to pLast)
                    }
                }
                val matrix = stitchHorizontal(pairs, targetHeight = if (fmt.isLandscape) 640 else 1040)
                savePng(File(outDir, "ww_${count}works_${tag}_3themes.png"), matrix)
                matrix.recycle()
                pairs.forEach { it.second.recycle() }
            }
            imgs.values.forEach { it.recycle() }
        }

        // 2. 16 件作品全 5 画幅（9:16 / 1:1 / 4:5 / 3:2 / 16:9）三主题验证（含 3:2 与 4:5）
        val (snap16, imgs16) = buildWorksSnapshot(16)
        for ((fmt, tag) in formats.drop(3)) {
            val pairs = ArrayList<Pair<String, Bitmap>>()
            for (wt in AnnualWorkWallEngine.WallTheme.entries) {
                val opts = AnnualShareOptions(
                    format = fmt,
                    theme = AnnualShareTheme.SPECTRUM_CYAN,
                    selectedBlocks = setOf(AnnualShareBlockId.WORK_WALL),
                    workWallConfig = AnnualWorkWallEngine.WallConfig(
                        theme = wt,
                        mode = AnnualWorkWallEngine.WallMode.FULL,
                        isSquare = fmt == AnnualShareCardFormat.SQUARE_1_1,
                    ),
                    pageIndex = 0,
                )
                val layout = AnnualShareCardLayoutEngine.layout(snap16, opts)
                val totalP = layout.pages.size.coerceAtLeast(1)
                val p0 = renderBitmap(snap16, palette, opts.copy(pageIndex = 0), imgs16)
                pairs.add("${wt.label} 16件 ($tag P1/$totalP)" to p0)
                if (totalP > 1) {
                    val pLast = renderBitmap(snap16, palette, opts.copy(pageIndex = totalP - 1), imgs16)
                    pairs.add("${wt.label} 16件 ($tag P$totalP/$totalP)" to pLast)
                }
            }
            val matrix = stitchHorizontal(pairs, targetHeight = if (fmt.isLandscape) 660 else 960)
            savePng(File(outDir, "ww_16works_${tag}_3themes.png"), matrix)
            matrix.recycle()
            pairs.forEach { it.second.recycle() }
        }

        // 3. 兄弟模块协同排版：WORK_WALL + HEATMAP_365 / FOUR_SEASONS / AUDIT_SUMMARY
        val siblingPairs = ArrayList<Pair<String, Bitmap>>()
        for ((fmt, tag) in listOf(
            AnnualShareCardFormat.STORY_9_16 to "9x16",
            AnnualShareCardFormat.SQUARE_1_1 to "1x1",
            AnnualShareCardFormat.LANDSCAPE_16_9 to "16x9",
            AnnualShareCardFormat.LANDSCAPE_3_2 to "3x2",
        )) {
            val opts = AnnualShareOptions(
                format = fmt,
                theme = AnnualShareTheme.SPECTRUM_CYAN,
                selectedBlocks = setOf(
                    AnnualShareBlockId.WORK_WALL,
                    AnnualShareBlockId.HEATMAP_365,
                    AnnualShareBlockId.FOUR_SEASONS,
                    AnnualShareBlockId.AUDIT_SUMMARY,
                ),
                layoutPreset = AnnualShareCardLayoutEngine.LayoutPreset.MOSAIC,
                workWallConfig = AnnualWorkWallEngine.WallConfig(
                    theme = AnnualWorkWallEngine.WallTheme.COLLAGE,
                    mode = AnnualWorkWallEngine.WallMode.CURATED,
                    isSquare = fmt == AnnualShareCardFormat.SQUARE_1_1,
                ),
                pageIndex = 0,
            )
            siblingPairs.add("Sibling MOSAIC ($tag)" to renderBitmap(snap16, palette, opts, imgs16))
        }
        val siblingMatrix = stitchHorizontal(siblingPairs, targetHeight = 820)
        savePng(File(outDir, "ww_sibling_coordination.png"), siblingMatrix)
        siblingMatrix.recycle()
        siblingPairs.forEach { it.second.recycle() }
        imgs16.values.forEach { it.recycle() }

        assertTrue(File(outDir, "ww_4works_9x16_3themes.png").length() > 10_000)
        assertTrue(File(outDir, "ww_16works_9x16_3themes.png").length() > 10_000)
        assertTrue(File(outDir, "ww_20works_16x9_3themes.png").length() > 10_000)
        assertTrue(File(outDir, "ww_sibling_coordination.png").length() > 10_000)
    }
}
