package com.auramusic.wiki.classic

import android.graphics.Bitmap
import android.util.LruCache
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

/**
 * 年度报告封面主色提取与 WCAG 对比度护栏引擎（零外部 Palette 依赖）。
 *
 * 设计要点：
 * 1. 纯像素 HSV 量化直方图提取：仅在后台线程对 32×32 缩略副本采样，用完立即回收，绝不持有原图 Bitmap；
 * 2. 确定性输出：同一封面 URL 始终提取相同主色并缓存于内存 LRU，避免重进或翻页时闪烁跳色；
 * 3. WCAG 2.1 对比度护栏：自动微调明度与饱和度，保证动态主题主色在深色/浅色底板上均满足 >= 4.5:1 文本可读对比度；
 * 4. 纯数学逻辑函数（`extractDominantArgbFromPixels` / `contrastRatio` / `adaptAccentForSurface`）可在 JVM 直接单测。
 */
object AnnualReportVisualPalette {

    /** 封面 URL → 原始提取主色 ARGB 缓存（不存 Bitmap，仅存 4 字节 Int）。 */
    private val cache = LruCache<String, Int>(32)

    private const val HUE_BINS = 24
    private const val SAMPLE_SIDE = 32

    /** 读取已缓存的封面原始主色（未命中返回 null）。 */
    fun peekCachedAccent(coverUrl: String?): Int? {
        val key = coverUrl?.trim().orEmpty()
        if (key.isEmpty()) return null
        return cache.get(key)
    }

    /** 写入缓存（供后台提取后复用）。 */
    fun putCachedAccent(coverUrl: String, argb: Int) {
        val key = coverUrl.trim()
        if (key.isNotEmpty()) {
            cache.put(key, argb)
        }
    }

    /** 清空主色缓存（退登或切换账号时调用）。 */
    fun clearCache() {
        cache.evictAll()
    }

    /**
     * 在后台线程从封面 [Bitmap] 提取主色并写入缓存。
     * 严禁在主线程调用；内部仅生成 32×32 临时副本并在提取完毕后立即 `recycle()`。
     */
    fun extractFromBitmap(coverUrl: String, source: Bitmap): Int? {
        peekCachedAccent(coverUrl)?.let { return it }
        if (source.isRecycled || source.width <= 0 || source.height <= 0) return null
        val scaled = if (source.width > SAMPLE_SIDE || source.height > SAMPLE_SIDE) {
            Bitmap.createScaledBitmap(source, SAMPLE_SIDE, SAMPLE_SIDE, true)
        } else {
            source
        }
        return try {
            val w = scaled.width
            val h = scaled.height
            val pixels = IntArray(w * h)
            scaled.getPixels(pixels, 0, w, 0, 0, w, h)
            val dominant = extractDominantArgbFromPixels(pixels)
            if (dominant != null) {
                putCachedAccent(coverUrl, dominant)
            }
            dominant
        } finally {
            if (scaled !== source && !scaled.isRecycled) {
                scaled.recycle()
            }
        }
    }

    /**
     * 纯像素主色提取（无 Android Color 依赖，支持纯 JVM 单元测试）。
     * 过滤透明、过暗、过亮与近灰像素，按色相桶加权（覆盖率 × 鲜艳度）选出最稳健主色。
     */
    fun extractDominantArgbFromPixels(pixels: IntArray): Int? {
        if (pixels.isEmpty()) return null
        val binWeight = DoubleArray(HUE_BINS)
        val binR = DoubleArray(HUE_BINS)
        val binG = DoubleArray(HUE_BINS)
        val binB = DoubleArray(HUE_BINS)

        val hsv = FloatArray(3)
        var fallbackR = 0.0
        var fallbackG = 0.0
        var fallbackB = 0.0
        var fallbackCount = 0

        for (px in pixels) {
            val a = (px ushr 24) and 0xFF
            if (a < 180) continue
            val r = (px ushr 16) and 0xFF
            val g = (px ushr 8) and 0xFF
            val b = px and 0xFF
            rgbToHsv(r, g, b, hsv)
            val h = hsv[0]
            val s = hsv[1]
            val v = hsv[2]
            if (v < 0.12f || v > 0.96f) continue
            fallbackR += r
            fallbackG += g
            fallbackB += b
            fallbackCount++
            if (s < 0.16f) continue
            val bin = ((h / 360f) * HUE_BINS).toInt().coerceIn(0, HUE_BINS - 1)
            val weight = (0.35 + s * 0.65) * (0.45 + (1.0 - abs(v - 0.55f)))
            binWeight[bin] += weight
            binR[bin] += r * weight
            binG[bin] += g * weight
            binB[bin] += b * weight
        }

        var bestBin = -1
        var bestWeight = 0.0
        for (i in 0 until HUE_BINS) {
            if (binWeight[i] > bestWeight) {
                bestWeight = binWeight[i]
                bestBin = i
            }
        }
        if (bestBin >= 0 && bestWeight > 0.0) {
            val r = (binR[bestBin] / bestWeight).toInt().coerceIn(0, 255)
            val g = (binG[bestBin] / bestWeight).toInt().coerceIn(0, 255)
            val b = (binB[bestBin] / bestWeight).toInt().coerceIn(0, 255)
            return packArgb(255, r, g, b)
        }
        // 纯黑白/低饱和灰度封面不强行染色，返回 null 优雅回退应用默认主题色
        return null
    }

    /** WCAG 2.1 相对亮度（0.0 = 纯黑，1.0 = 纯白）。 */
    fun relativeLuminance(argb: Int): Double {
        fun linearize(channel: Int): Double {
            val c = channel / 255.0
            return if (c <= 0.03928) c / 12.92 else ((c + 0.055) / 1.055).pow(2.4)
        }
        val r = linearize((argb ushr 16) and 0xFF)
        val g = linearize((argb ushr 8) and 0xFF)
        val b = linearize(argb and 0xFF)
        return 0.2126 * r + 0.7152 * g + 0.0722 * b
    }

    /** WCAG 2.1 对比度比值（1.0 .. 21.0）。 */
    fun contrastRatio(fgArgb: Int, bgArgb: Int): Double {
        val l1 = relativeLuminance(fgArgb)
        val l2 = relativeLuminance(bgArgb)
        val hi = max(l1, l2)
        val lo = min(l1, l2)
        return (hi + 0.05) / (lo + 0.05)
    }

    /**
     * 将封面提取主色安全适配为指定背景上的高可读主题主色：
     * - 深色模式：提升明度并适度收束过高饱和度，避免深底霓虹刺眼或过暗看不清；
     * - 浅色模式：压低明度，避免亮黄/浅粉在白底上失去对比度；
     * - 强制满足 [minContrast]（默认 4.5:1 WCAG AA 文本级标准）。
     */
    fun adaptAccentForSurface(
        rawAccentArgb: Int,
        backgroundArgb: Int,
        isDark: Boolean,
        minContrast: Double = 4.5,
    ): Int {
        val hsv = FloatArray(3)
        rgbToHsv(
            (rawAccentArgb ushr 16) and 0xFF,
            (rawAccentArgb ushr 8) and 0xFF,
            rawAccentArgb and 0xFF,
            hsv,
        )
        val hue = hsv[0]
        var sat = hsv[1].coerceIn(if (isDark) 0.36f else 0.42f, if (isDark) 0.78f else 0.85f)
        var value = if (isDark) hsv[2].coerceIn(0.68f, 0.94f) else hsv[2].coerceIn(0.28f, 0.56f)

        var candidate = hsvToArgb(hue, sat, value)
        if (contrastRatio(candidate, backgroundArgb) >= minContrast) {
            return candidate
        }
        for (step in 1..20) {
            if (isDark) {
                value = (value + 0.03f).coerceAtMost(0.98f)
                sat = (sat - 0.025f).coerceAtLeast(0.18f)
            } else {
                value = (value - 0.03f).coerceAtLeast(0.14f)
                sat = (sat + 0.01f).coerceAtMost(0.90f)
            }
            candidate = hsvToArgb(hue, sat, value)
            if (contrastRatio(candidate, backgroundArgb) >= minContrast) {
                return candidate
            }
        }
        return candidate
    }

    /** 由主色推导协调的辅助色（色相偏移 +34°，同样满足可读性护栏）。 */
    fun deriveSecondaryAccent(
        primaryArgb: Int,
        backgroundArgb: Int,
        isDark: Boolean,
    ): Int {
        val hsv = FloatArray(3)
        rgbToHsv(
            (primaryArgb ushr 16) and 0xFF,
            (primaryArgb ushr 8) and 0xFF,
            primaryArgb and 0xFF,
            hsv,
        )
        val shifted = hsvToArgb((hsv[0] + 34f) % 360f, hsv[1], hsv[2])
        return adaptAccentForSurface(shifted, backgroundArgb, isDark, minContrast = 4.0)
    }

    private fun packArgb(a: Int, r: Int, g: Int, b: Int): Int =
        ((a and 0xFF) shl 24) or ((r and 0xFF) shl 16) or ((g and 0xFF) shl 8) or (b and 0xFF)

    private fun rgbToHsv(r: Int, g: Int, b: Int, out: FloatArray) {
        val rf = r / 255f
        val gf = g / 255f
        val bf = b / 255f
        val maxC = max(rf, max(gf, bf))
        val minC = min(rf, min(gf, bf))
        val delta = maxC - minC

        val h = when {
            delta < 1e-5f -> 0f
            maxC == rf -> 60f * (((gf - bf) / delta) % 6f)
            maxC == gf -> 60f * (((bf - rf) / delta) + 2f)
            else -> 60f * (((rf - gf) / delta) + 4f)
        }.let { if (it < 0f) it + 360f else it }

        val s = if (maxC < 1e-5f) 0f else delta / maxC
        out[0] = h
        out[1] = s
        out[2] = maxC
    }

    private fun hsvToArgb(h: Float, s: Float, v: Float): Int {
        val c = v * s
        val x = c * (1f - abs(((h / 60f) % 2f) - 1f))
        val m = v - c
        val (rf, gf, bf) = when {
            h < 60f -> Triple(c, x, 0f)
            h < 120f -> Triple(x, c, 0f)
            h < 180f -> Triple(0f, c, x)
            h < 240f -> Triple(0f, x, c)
            h < 300f -> Triple(x, 0f, c)
            else -> Triple(c, 0f, x)
        }
        return packArgb(
            255,
            ((rf + m) * 255f).toInt().coerceIn(0, 255),
            ((gf + m) * 255f).toInt().coerceIn(0, 255),
            ((bf + m) * 255f).toInt().coerceIn(0, 255),
        )
    }
}
