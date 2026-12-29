package com.auramusic.wiki.classic

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.os.Environment
import android.text.TextPaint
import android.text.TextUtils
import java.io.File
import java.io.FileOutputStream
import kotlin.math.min

/**
 * Debug-only Bento 版式真实 PNG 渲染器。
 * 使用原生 android.graphics.Canvas 生成 9:16 / 1:1 / 3:2 / 16:9 × EDITORIAL / MOSAIC / ARCHIVE 真实 PNG，
 * 覆盖 10 类模拟年报模块、FULL/HALF/THIRD/QUARTER/HERO 跨度、同行/跨行组合、长标题截断与底边距审计。
 */
internal object VisualLabBentoPngRenderer {

    enum class Aspect(val id: String, val label: String, val widthPx: Int, val heightPx: Int) {
        STORY_9_16("9x16", "9:16", 1080, 1920),
        SQUARE_1_1("1x1", "1:1", 1080, 1080),
        PHOTO_3_2("3x2", "3:2", 1620, 1080),
        WIDE_16_9("16x9", "16:9", 1920, 1080),
    }

    enum class Preset(val id: String, val label: String) {
        EDITORIAL("editorial", "EDITORIAL"),
        MOSAIC("mosaic", "MOSAIC"),
        ARCHIVE("archive", "ARCHIVE"),
    }

    data class BentoModule(
        val id: String,
        val badge: String,
        val title: String,
        val longTitle: String,
        val metric: String,
        val subtitle: String,
        val accentHex: Int,
        val visualType: String, // metric, wave, heatmap, seasons, domains, artists, work, audit, points, wall
    )

    data class ExportResult(
        val file: File,
        val width: Int,
        val height: Int,
        val bytes: Long,
        val durationMs: Long,
        val bottomWhitespaceRatio: Float,
        val minFontPx: Float,
    )

    val allModules: List<BentoModule> = listOf(
        BentoModule("core", "HERO · 核心数字", "年度曲库共建总览", "2026 年度网易云音乐曲库共建总记录与活跃天数全景统计", "3,970 条", "覆盖 284 活跃天 · 最长连击 42 天", 0xFF3CE0C8.toInt(), "metric"),
        BentoModule("wave", "月度波形", "月度贡献节律", "1 月至 12 月全年度曲库共建提交数量平滑趋势波形图", "峰值 10 月 · 512", "下半年贡献占比 62.4%", 0xFF38BDF8.toInt(), "wave"),
        BentoModule("heat", "365 热力图", "全年活跃矩阵", "2026 年 365 天每日共建密度分布与高频周末热点热力图", "284 / 365 天", "周末均产 16.4 条", 0xFF34D399.toInt(), "heatmap"),
        BentoModule("season", "四季画像", "四季与黄金时段", "春夏秋冬四季贡献重心分布及夜间高频黄金活跃时段画像", "秋季最高 · 22:00", "春 705 · 夏 1,125 · 秋 1,275 · 冬 865", 0xFFF2B65A.toInt(), "seasons"),
        BentoModule("domain", "贡献领域", "高频贡献领域", "歌词、翻译歌词、专辑封面与专辑信息五大共建领域分布", "歌词 46.4%", "歌词 1,842 · 翻译 814 · 封面 596", 0xFFA78BFA.toInt(), "domains"),
        BentoModule("artist", "高频艺人", "年度高频共建艺人", "全年曲库修缮次数排名前三的重点关联音乐人档案", "Desx · Nujabes", "Yorushika · Lamp · Mili", 0xFFF472B6.toInt(), "artists"),
        BentoModule("work", "代表作品", "年度代表共建作品", "全年累计获得多次词条与歌词修缮的代表性高光单曲作品", "Magic Mirror", "Desx / Zef Parisoto · 共建 7 次", 0xFF60A5FA.toInt(), "work"),
        BentoModule("audit", "审核成果", "年度审核通过表现", "全量 3,970 条记录中已审核分母 3,923 条综合采纳率结构", "90.9% 采纳率", "通过 3,554 · 部分 11 · 未采纳 358", 0xFF3CE0C8.toInt(), "audit"),
        BentoModule("points", "积分旅程", "积分与云贝收益", "年度积分收支净变动与独立统计的年度贡献云贝奖励明细", "+64,540 积分", "收入 232,390 · 年度云贝 +61,100", 0xFFFBBF24.toInt(), "points"),
        BentoModule("wall", "作品墙", "年度精选作品墙", "从全年已采纳共建作品中精选的九宫格音乐档案封面合集", "9 首精选封面", "ARCHIVE / COLLAGE / VINYL", 0xFFC084FC.toInt(), "wall"),
    )

    private data class TileRect(
        val module: BentoModule,
        val spanLabel: String,
        val rect: RectF,
    )

    fun exportSingle(
        context: Context,
        aspect: Aspect,
        preset: Preset,
        moduleCount: Int = 10,
        useLongTitle: Boolean = false,
    ): ExportResult {
        val startNs = System.nanoTime()
        val w = aspect.widthPx
        val h = aspect.heightPx
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)

        // Background gradient
        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                0f, 0f, w.toFloat(), h.toFloat(),
                intArrayOf(0xFF0B111A.toInt(), 0xFF101C28.toInt(), 0xFF0B0E15.toInt()),
                floatArrayOf(0f, 0.5f, 1f),
                Shader.TileMode.CLAMP,
            )
        }
        canvas.drawRect(0f, 0f, w.toFloat(), h.toFloat(), bgPaint)

        // Subtle topographic contour rings
        val contourPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 2f
            color = 0x183CE0C8
        }
        for (i in 1..6) {
            canvas.drawCircle(w * 0.85f, h * 0.14f, min(w, h) * (0.14f * i), contourPaint)
        }

        val pad = w * 0.045f
        val gap = min(w, h) * 0.018f
        val headerH = h * (if (w > h) 0.11f else 0.085f)
        val footerH = h * 0.042f

        // Header
        val monoPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFF3CE0C8.toInt()
            textSize = min(w, h) * 0.022f
            typeface = Typeface.MONOSPACE
            isFakeBoldText = true
        }
        val titlePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = min(w, h) * 0.038f
            typeface = Typeface.DEFAULT_BOLD
        }
        canvas.drawText(
            "TUNE WIKITE 2026 · ${aspect.label} · ${preset.label} · ${moduleCount} MODULES",
            pad,
            pad + monoPaint.textSize,
            monoPaint,
        )
        canvas.drawText(
            if (useLongTitle) "云小编年度共建档案报告（长标题压力测试版式验证）" else "云小编年度共建档案报告",
            pad,
            pad + monoPaint.textSize + titlePaint.textSize * 1.25f,
            titlePaint,
        )

        val contentTop = pad + headerH
        val contentBottom = h - pad - footerH
        val contentRect = RectF(pad, contentTop, w - pad, contentBottom)
        val activeMods = allModules.take(moduleCount.coerceIn(4, allModules.size))

        val tiles = computeLayout(aspect, preset, activeMods, contentRect, gap)
        var minFont = Float.MAX_VALUE
        var maxBottom = contentTop

        for (tile in tiles) {
            maxBottom = maxOf(maxBottom, tile.rect.bottom)
            val f = drawTile(canvas, tile, useLongTitle)
            if (f < minFont) minFont = f
        }

        // Footer
        val footerPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFF8B9AB0.toInt()
            textSize = min(w, h) * 0.018f
            typeface = Typeface.MONOSPACE
        }
        canvas.drawText(
            "VISUAL LAB MOCK PNG · ${w}x${h} · MIN_FONT=${minFont.toInt()}px · NO REAL USER DATA",
            pad,
            h - pad * 0.65f,
            footerPaint,
        )

        val dir = File(
            context.getExternalFilesDir(Environment.DIRECTORY_PICTURES) ?: context.cacheDir,
            "visual_lab",
        ).apply { mkdirs() }
        val suffix = if (useLongTitle) "_long" else ""
        val outFile = File(dir, "bento_${aspect.id}_${preset.id}_${moduleCount}m${suffix}.png")
        FileOutputStream(outFile).use { fos ->
            bmp.compress(Bitmap.CompressFormat.PNG, 100, fos)
        }
        bmp.recycle()

        val elapsedMs = (System.nanoTime() - startNs) / 1_000_000L
        val bottomWhiteRatio = ((contentBottom - maxBottom).coerceAtLeast(0f) / contentRect.height())
        return ExportResult(
            file = outFile,
            width = w,
            height = h,
            bytes = outFile.length(),
            durationMs = elapsedMs,
            bottomWhitespaceRatio = bottomWhiteRatio,
            minFontPx = if (minFont == Float.MAX_VALUE) 0f else minFont,
        )
    }

    fun exportMatrix(context: Context): List<ExportResult> {
        val results = mutableListOf<ExportResult>()
        for (aspect in Aspect.entries) {
            for (preset in Preset.entries) {
                results.add(exportSingle(context, aspect, preset, moduleCount = 10, useLongTitle = false))
            }
        }
        // Extra long-title + reduced-module stress exports
        results.add(exportSingle(context, Aspect.STORY_9_16, Preset.EDITORIAL, moduleCount = 6, useLongTitle = true))
        results.add(exportSingle(context, Aspect.WIDE_16_9, Preset.MOSAIC, moduleCount = 8, useLongTitle = true))
        return results
    }

    private fun computeLayout(
        aspect: Aspect,
        preset: Preset,
        mods: List<BentoModule>,
        area: RectF,
        gap: Float,
    ): List<TileRect> {
        val tiles = mutableListOf<TileRect>()
        val isLandscape = aspect == Aspect.WIDE_16_9 || aspect == Aspect.PHOTO_3_2

        when (preset) {
            Preset.EDITORIAL -> {
                if (isLandscape) {
                    // Cross-row Hero on left (cols 0..1, rows 0..1) + stacked halves on right + 3-col / 4-col bottom
                    val topH = area.height() * 0.44f
                    val midH = area.height() * 0.28f
                    val botH = area.height() - topH - midH - gap * 2f
                    val leftW = area.width() * 0.44f
                    val rightX = area.left + leftW + gap
                    val rightW = area.width() - leftW - gap
                    val rightHalfH = (topH - gap) / 2f

                    var idx = 0
                    if (idx < mods.size) tiles.add(TileRect(mods[idx++], "HERO 2×2", RectF(area.left, area.top, area.left + leftW, area.top + topH)))
                    if (idx < mods.size) tiles.add(TileRect(mods[idx++], "HALF", RectF(rightX, area.top, area.right, area.top + rightHalfH)))
                    if (idx < mods.size) tiles.add(TileRect(mods[idx++], "HALF", RectF(rightX, area.top + rightHalfH + gap, area.right, area.top + topH)))

                    // Row 2: 3 THIRD tiles
                    val row2Top = area.top + topH + gap
                    val thirdW = (area.width() - gap * 2f) / 3f
                    for (c in 0 until 3) {
                        if (idx < mods.size) {
                            val l = area.left + c * (thirdW + gap)
                            tiles.add(TileRect(mods[idx++], "THIRD", RectF(l, row2Top, l + thirdW, row2Top + midH)))
                        }
                    }

                    // Row 3: up to 4 QUARTER tiles
                    val row3Top = row2Top + midH + gap
                    val rem = (mods.size - idx).coerceAtLeast(1)
                    val cols = rem.coerceAtMost(4)
                    val colW = (area.width() - gap * (cols - 1)) / cols
                    val spanTag = when (cols) {
                        1 -> "FULL"
                        2 -> "HALF"
                        3 -> "THIRD"
                        else -> "QUARTER"
                    }
                    for (c in 0 until cols) {
                        if (idx < mods.size) {
                            val l = area.left + c * (colW + gap)
                            tiles.add(TileRect(mods[idx++], spanTag, RectF(l, row3Top, l + colW, row3Top + botH)))
                        }
                    }
                } else {
                    // Portrait / Square Editorial: Row 1 HERO FULL, Row 2 HALF+HALF, Row 3 THIRD×3, Row 4 QUARTER or HALF×2 + FULL
                    val rows = listOf(1, 2, 3, 2, 2)
                    val weights = listOf(1.25f, 1.0f, 0.95f, 0.95f, 1.0f)
                    layoutByRowGroups(mods, area, gap, rows, weights, tiles)
                }
            }

            Preset.MOSAIC -> {
                if (isLandscape) {
                    // Asymmetric 4-column mosaic with cross-row featured column
                    val cols = 4
                    val colW = (area.width() - gap * (cols - 1)) / cols
                    val rowH = (area.height() - gap * 2f) / 3f
                    var idx = 0
                    // Col 0-1 Row 0: HALF
                    if (idx < mods.size) tiles.add(TileRect(mods[idx++], "HALF", RectF(area.left, area.top, area.left + colW * 2 + gap, area.top + rowH)))
                    // Col 2-3 Row 0-1: HERO 2×2
                    if (idx < mods.size) tiles.add(TileRect(mods[idx++], "HERO 2×2", RectF(area.left + (colW + gap) * 2, area.top, area.right, area.top + rowH * 2 + gap)))
                    // Col 0, 1 Row 1: QUARTER + QUARTER
                    if (idx < mods.size) tiles.add(TileRect(mods[idx++], "QUARTER", RectF(area.left, area.top + rowH + gap, area.left + colW, area.top + rowH * 2 + gap)))
                    if (idx < mods.size) tiles.add(TileRect(mods[idx++], "QUARTER", RectF(area.left + colW + gap, area.top + rowH + gap, area.left + colW * 2 + gap, area.top + rowH * 2 + gap)))
                    // Bottom row: remaining split cleanly into up to 6 or 4+2
                    val rem = mods.size - idx
                    if (rem > 0) {
                        val bCols = rem.coerceAtMost(6)
                        val bW = (area.width() - gap * (bCols - 1)) / bCols
                        val topY = area.top + (rowH + gap) * 2
                        for (c in 0 until bCols) {
                            val l = area.left + c * (bW + gap)
                            tiles.add(TileRect(mods[idx++], if (bCols >= 4) "QUARTER" else "THIRD", RectF(l, topY, l + bW, area.bottom)))
                        }
                    }
                } else {
                    val rows = listOf(2, 1, 3, 2, 2)
                    val weights = listOf(1.1f, 1.0f, 0.95f, 0.95f, 1.0f)
                    layoutByRowGroups(mods, area, gap, rows, weights, tiles)
                }
            }

            Preset.ARCHIVE -> {
                // Clean editorial archive: 2 columns in landscape, 1-2 structured rows in portrait
                if (isLandscape) {
                    val cols = 2
                    val rowCount = (mods.size + 1) / 2
                    val colW = (area.width() - gap) / cols
                    val rowH = (area.height() - gap * (rowCount - 1)) / rowCount
                    mods.forEachIndexed { i, m ->
                        val r = i / 2
                        val c = i % 2
                        val l = area.left + c * (colW + gap)
                        val t = area.top + r * (rowH + gap)
                        tiles.add(TileRect(m, "ARCHIVE %02d".format(i + 1), RectF(l, t, l + colW, t + rowH)))
                    }
                } else {
                    val rows = listOf(1, 2, 2, 2, 2, 1)
                    val weights = listOf(1.1f, 1f, 1f, 1f, 1f, 1f)
                    layoutByRowGroups(mods, area, gap, rows, weights, tiles)
                }
            }
        }
        return tiles
    }

    private fun layoutByRowGroups(
        mods: List<BentoModule>,
        area: RectF,
        gap: Float,
        rowCounts: List<Int>,
        rowWeights: List<Float>,
        out: MutableList<TileRect>,
    ) {
        val activeRows = mutableListOf<Pair<List<BentoModule>, Float>>()
        var cursor = 0
        for (r in rowCounts.indices) {
            if (cursor >= mods.size) break
            val take = rowCounts[r].coerceAtMost(mods.size - cursor)
            activeRows.add(mods.subList(cursor, cursor + take) to rowWeights.getOrElse(r) { 1f })
            cursor += take
        }
        val totalWeight = activeRows.sumOf { it.second.toDouble() }.toFloat().coerceAtLeast(1f)
        val availH = area.height() - gap * (activeRows.size - 1).coerceAtLeast(0)
        var y = area.top
        for ((rowMods, wgt) in activeRows) {
            val rowH = availH * (wgt / totalWeight)
            val cols = rowMods.size
            val colW = (area.width() - gap * (cols - 1)) / cols
            val tag = when (cols) {
                1 -> if (y == area.top) "HERO FULL" else "FULL"
                2 -> "HALF"
                3 -> "THIRD"
                else -> "QUARTER"
            }
            rowMods.forEachIndexed { c, mod ->
                val l = area.left + c * (colW + gap)
                out.add(TileRect(mod, tag, RectF(l, y, l + colW, y + rowH)))
            }
            y += rowH + gap
        }
    }

    private fun drawTile(canvas: Canvas, tile: TileRect, useLongTitle: Boolean): Float {
        val r = tile.rect
        val corner = min(r.width(), r.height()) * 0.10f.coerceAtMost(24f)

        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF161D28.toInt() }
        val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 2f
            color = (tile.module.accentHex and 0x00FFFFFF) or 0x55000000
        }
        canvas.drawRoundRect(r, corner, corner, bgPaint)
        canvas.drawRoundRect(r, corner, corner, borderPaint)

        val padX = (r.width() * 0.06f).coerceIn(14f, 28f)
        val padY = (r.height() * 0.08f).coerceIn(12f, 24f)
        val innerW = (r.width() - padX * 2f).coerceAtLeast(40f)

        val badgeSize = (min(r.width(), r.height()) * 0.105f).coerceIn(16f, 24f)
        val titleSize = (min(r.width(), r.height()) * 0.125f).coerceIn(18f, 30f)
        val metricSize = (min(r.width(), r.height()) * 0.21f).coerceIn(22f, 52f)
        val subSize = (min(r.width(), r.height()) * 0.105f).coerceIn(16f, 24f)

        val badgePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = tile.module.accentHex
            textSize = badgeSize
            typeface = Typeface.MONOSPACE
            isFakeBoldText = true
        }
        val titlePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFFD9E2EC.toInt()
            textSize = titleSize
            typeface = Typeface.DEFAULT_BOLD
        }
        val metricPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = metricSize
            typeface = Typeface.DEFAULT_BOLD
        }
        val subPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFF93A1B5.toInt()
            textSize = subSize
        }

        val badgeTxt = TextUtils.ellipsize("${tile.spanLabel} · ${tile.module.badge}", badgePaint, innerW, TextUtils.TruncateAt.END).toString()
        val rawTitle = if (useLongTitle) tile.module.longTitle else tile.module.title
        val titleTxt = TextUtils.ellipsize(rawTitle, titlePaint, innerW, TextUtils.TruncateAt.END).toString()
        val metricTxt = TextUtils.ellipsize(tile.module.metric, metricPaint, innerW, TextUtils.TruncateAt.END).toString()
        val subTxt = TextUtils.ellipsize(tile.module.subtitle, subPaint, innerW, TextUtils.TruncateAt.END).toString()

        var y = r.top + padY + badgeSize
        canvas.drawText(badgeTxt, r.left + padX, y, badgePaint)
        y += titleSize * 1.25f
        if (y < r.bottom - padY) {
            canvas.drawText(titleTxt, r.left + padX, y, titlePaint)
        }

        // Draw mini graphic motif if tile has vertical room
        val graphicTop = y + 8f
        val graphicBottom = r.bottom - padY - metricSize - subSize - 10f
        if (graphicBottom - graphicTop > 26f) {
            drawMiniGraphic(canvas, tile.module, RectF(r.left + padX, graphicTop, r.right - padX, graphicBottom))
        }

        val subY = r.bottom - padY
        val metricY = subY - subSize * 1.35f
        if (metricY > y + 6f) {
            canvas.drawText(metricTxt, r.left + padX, metricY, metricPaint)
            canvas.drawText(subTxt, r.left + padX, subY, subPaint)
        }
        return minOf(badgeSize, subSize)
    }

    private fun drawMiniGraphic(canvas: Canvas, mod: BentoModule, box: RectF) {
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = mod.accentHex }
        when (mod.visualType) {
            "wave" -> {
                val p = Path()
                val pts = listOf(0.3f, 0.25f, 0.52f, 0.45f, 0.72f, 0.62f, 0.85f, 0.78f, 0.98f, 0.60f, 0.42f)
                pts.forEachIndexed { i, v ->
                    val x = box.left + box.width() * (i.toFloat() / (pts.size - 1))
                    val y = box.bottom - box.height() * v
                    if (i == 0) p.moveTo(x, y) else p.lineTo(x, y)
                }
                paint.style = Paint.Style.STROKE
                paint.strokeWidth = 3.5f
                canvas.drawPath(p, paint)
            }
            "heatmap" -> {
                val cols = 14
                val rows = 4
                val g = 4f
                val cw = (box.width() - g * (cols - 1)) / cols
                val ch = (box.height() - g * (rows - 1)) / rows
                for (c in 0 until cols) {
                    for (r in 0 until rows) {
                        val alpha = 40 + ((c * 19 + r * 31) % 200)
                        paint.color = (mod.accentHex and 0x00FFFFFF) or (alpha shl 24)
                        val x = box.left + c * (cw + g)
                        val y = box.top + r * (ch + g)
                        canvas.drawRoundRect(x, y, x + cw, y + ch, 3f, 3f, paint)
                    }
                }
            }
            "audit" -> {
                val segs = listOf(0.895f to 0xFF3CE0C8.toInt(), 0.005f to 0xFFF2B65A.toInt(), 0.09f to 0xFFF472B6.toInt(), 0.01f to 0xFF93A1B5.toInt())
                var x = box.left
                val barH = (box.height() * 0.42f).coerceIn(10f, 22f)
                val cy = box.centerY()
                for ((ratio, col) in segs) {
                    val segW = (box.width() * ratio).coerceAtLeast(6f)
                    paint.color = col
                    canvas.drawRoundRect(x, cy - barH / 2f, (x + segW - 2f).coerceAtMost(box.right), cy + barH / 2f, 6f, 6f, paint)
                    x += segW
                }
            }
            "wall" -> {
                val cols = 4
                val g = 6f
                val sz = min((box.width() - g * (cols - 1)) / cols, box.height())
                val colors = listOf(0xFF0F766E.toInt(), 0xFF7C2D12.toInt(), 0xFF312E81.toInt(), 0xFF831843.toInt())
                for (i in 0 until cols) {
                    paint.color = colors[i % colors.size]
                    val x = box.left + i * (sz + g)
                    canvas.drawRoundRect(x, box.top, x + sz, box.top + sz, 8f, 8f, paint)
                }
            }
            else -> {
                val bars = listOf(0.92f, 0.64f, 0.48f, 0.34f)
                val g = 5f
                val bh = ((box.height() - g * (bars.size - 1)) / bars.size).coerceAtLeast(4f)
                bars.forEachIndexed { i, ratio ->
                    val y = box.top + i * (bh + g)
                    paint.color = (mod.accentHex and 0x00FFFFFF) or ((220 - i * 40) shl 24)
                    canvas.drawRoundRect(box.left, y, box.left + box.width() * ratio, y + bh, 4f, 4f, paint)
                }
            }
        }
    }
}
