package com.auramusic.wiki.classic

import android.content.ClipData
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.core.content.FileProvider
import java.io.File
import java.io.FileOutputStream

/**
 * 年度共建报告离线分享图导出器（Phase 2：直接复用同源 [AnnualCanvasRenderer]）。
 *
 * 设计要点：
 * - 后台线程调用 [AnnualCanvasRenderer.drawShareCard] 渲染 `Bitmap`，与屏幕上实时预览 100% 同源；
 * - 渲染完成后立即 `bitmap.recycle()`，按内容与主题哈希落盘缓存 PNG（最多保留 6 张）；
 * - 分享图绝不包含用户 ID、Cookie、余额或未验证排名；
 * - 分享走 [FileProvider] 单文件只读授权；保存优先 API 29+ MediaStore，低版本走 SAF。
 */
object AnnualReportShareExporter {

    private const val MAX_CACHED_CARD_FILES = 10

    /**
     * 在后台线程渲染完整多卡（或单卡）PNG 列表。
     * 当 9:16 勾选模块超出单页上限时自动拆分为多张连续故事卡，每张均复用缓存。
     */
    fun renderOrGetCachedPngs(
        cacheDir: File,
        snapshot: AnnualReportSnapshot,
        palette: AnnualShareCardPalette,
        options: AnnualShareOptions,
    ): List<File> {
        val spec = AnnualShareCardLayoutEngine.layout(snapshot, options)
        val count = spec.pages.size.coerceAtLeast(1)
        val out = ArrayList<File>(count)
        for (idx in 0 until count) {
            out.add(
                renderOrGetCachedPng(
                    cacheDir = cacheDir,
                    snapshot = snapshot,
                    palette = palette,
                    options = options.copy(pageIndex = idx),
                )
            )
        }
        return out
    }

    /**
     * 在后台线程渲染（或命中缓存）指定画幅与主题的 PNG 分享卡。
     * 必须在非主线程调用。
     */
    fun renderOrGetCachedPng(
        cacheDir: File,
        snapshot: AnnualReportSnapshot,
        palette: AnnualShareCardPalette,
        options: AnnualShareOptions,
    ): File {
        if (!cacheDir.exists()) {
            cacheDir.mkdirs()
        }
        val resolvedPalette = AnnualShareCardPalette.resolve(options.theme, palette)
        val key = buildCacheKey(snapshot, resolvedPalette, options)
        val pageTag = if (options.pageIndex > 0) "_p${options.pageIndex + 1}" else ""
        val outFile = File(cacheDir, "card_${key}_${options.format.fileSuffix}$pageTag.png")
        if (outFile.exists() && outFile.length() > 0L) {
            return outFile
        }

        val bitmap = renderBitmap(snapshot, palette, options)
        try {
            val temp = File(cacheDir, outFile.name + ".tmp")
            FileOutputStream(temp).use { fos ->
                val ok = bitmap.compress(Bitmap.CompressFormat.PNG, 95, fos)
                if (!ok) {
                    throw IllegalStateException("PNG 压缩失败")
                }
                fos.flush()
            }
            if (!temp.renameTo(outFile)) {
                temp.copyTo(outFile, overwrite = true)
                temp.delete()
            }
        } finally {
            bitmap.recycle()
        }
        trimOldCardFiles(cacheDir, keepFileName = outFile.name)
        return outFile
    }

    /** 构造分享卡片 PNG（调用方负责在消费后调用 `bitmap.recycle()`）。 */
    fun renderBitmap(
        snapshot: AnnualReportSnapshot,
        palette: AnnualShareCardPalette,
        options: AnnualShareOptions,
    ): Bitmap {
        val w = options.format.widthPx
        val h = options.format.heightPx
        val imageMap = loadShareMediaBitmaps(snapshot, options)
        val bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        AnnualCanvasRenderer.drawShareCard(
            canvas = canvas,
            targetWidth = w.toFloat(),
            targetHeight = h.toFloat(),
            snapshot = snapshot,
            basePalette = palette,
            options = options,
            imageMap = imageMap,
        )
        return bitmap
    }

    /** 后台同步加载分享卡所需的封面与艺人头像（命中内存/磁盘缓存或限时网络拉取，失败自动降级占位）。 */
    private fun loadShareMediaBitmaps(
        snapshot: AnnualReportSnapshot,
        options: AnnualShareOptions,
    ): Map<String, Bitmap> {
        val urls = AnnualCanvasRenderer.collectShareMediaUrls(snapshot, options = options, limit = 24)
        if (urls.isEmpty()) return emptyMap()
        val loader = runCatching { CoverLoader.get() }.getOrNull() ?: return emptyMap()
        val map = LinkedHashMap<String, Bitmap>(urls.size)
        for (url in urls) {
            val bmp = runCatching { loader.loadBitmapBlocking(url, 220, 2_500L) }.getOrNull()
            if (bmp != null && !bmp.isRecycled) {
                map[url] = bmp
            }
        }
        return map
    }

    /** 构造多张连续故事卡的系统分享面板 Intent（单张退回标准 `ACTION_SEND`）。 */
    fun buildMultiShareIntent(
        context: Context,
        pngFiles: List<File>,
        snapshot: AnnualReportSnapshot,
    ): Intent {
        if (pngFiles.size <= 1) {
            return buildShareIntent(context, pngFiles.first(), snapshot)
        }
        val uris = ArrayList<Uri>(pngFiles.size)
        for (f in pngFiles) {
            uris.add(FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", f))
        }
        val sendIntent = Intent(Intent.ACTION_SEND_MULTIPLE).apply {
            type = "image/png"
            putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris)
            putExtra(
                Intent.EXTRA_TEXT,
                "Tune Wikite · ${snapshot.year} 云小编年度共建报告（共 ${pngFiles.size} 张）",
            )
            val clip = ClipData.newRawUri("annual_report", uris[0])
            for (i in 1 until uris.size) {
                clip.addItem(ClipData.Item(uris[i]))
            }
            clipData = clip
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        return Intent.createChooser(sendIntent, "分享 ${snapshot.year} 年度共建报告")
    }

    /** 构造系统分享面板 Intent（仅暴露单个 PNG 文件的只读 URI）。 */
    fun buildShareIntent(
        context: Context,
        pngFile: File,
        snapshot: AnnualReportSnapshot,
    ): Intent {
        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            pngFile,
        )
        val sendIntent = Intent(Intent.ACTION_SEND).apply {
            type = "image/png"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(
                Intent.EXTRA_TEXT,
                "Tune Wikite · ${snapshot.year} 云小编年度共建报告",
            )
            clipData = ClipData.newRawUri("annual_report", uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        return Intent.createChooser(sendIntent, "分享 ${snapshot.year} 年度共建报告")
    }

    /** API 29+ 直接写入系统相册 Pictures/TuneWikite，无需额外存储权限。 */
    fun saveToGalleryApi29Plus(
        context: Context,
        pngFile: File,
        snapshot: AnnualReportSnapshot,
        format: AnnualShareCardFormat,
        pageIndex: Int = 0,
        pageCount: Int = 1,
    ): Uri {
        val fileName = suggestedFileName(snapshot, format, pageIndex, pageCount)
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, fileName)
            put(MediaStore.Images.Media.MIME_TYPE, "image/png")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                put(
                    MediaStore.Images.Media.RELATIVE_PATH,
                    "${Environment.DIRECTORY_PICTURES}/TuneWikite",
                )
                put(MediaStore.Images.Media.IS_PENDING, 1)
            }
        }
        val resolver = context.contentResolver
        val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
            ?: throw IllegalStateException("无法创建相册图片条目")
        try {
            resolver.openOutputStream(uri)?.use { out ->
                pngFile.inputStream().use { input -> input.copyTo(out) }
                out.flush()
            } ?: throw IllegalStateException("无法打开相册输出流")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val done = ContentValues().apply {
                    put(MediaStore.Images.Media.IS_PENDING, 0)
                }
                resolver.update(uri, done, null, null)
            }
            return uri
        } catch (t: Throwable) {
            runCatching { resolver.delete(uri, null, null) }
            throw t
        }
    }

    /** API 26–28 通过 SAF 选定目标 URI 写入 PNG。 */
    fun writeToUri(context: Context, pngFile: File, destination: Uri) {
        context.contentResolver.openOutputStream(destination)?.use { out ->
            pngFile.inputStream().use { input -> input.copyTo(out) }
            out.flush()
        } ?: throw IllegalStateException("无法写入目标文件")
    }

    fun suggestedFileName(
        snapshot: AnnualReportSnapshot,
        format: AnnualShareCardFormat,
        pageIndex: Int = 0,
        pageCount: Int = 1,
    ): String {
        val pagePart = if (pageCount > 1) "_p${pageIndex + 1}of$pageCount" else ""
        return "TuneWikite_CloudEditor_${snapshot.year}_${format.fileSuffix}$pagePart.png"
    }

    internal fun buildCacheKey(
        snapshot: AnnualReportSnapshot,
        palette: AnnualShareCardPalette,
        options: AnnualShareOptions,
        rendererVersion: String = AnnualCanvasRenderer.RENDERER_CACHE_VERSION,
    ): String {
        val blocksKey = options.selectedBlocks.map { it.wireId }.sorted().joinToString(",")
        val raw = listOf(
            rendererVersion,
            BuildConfig.VERSION_CODE,
            snapshot.schemaVersion,
            snapshot.year,
            snapshot.generatedAtMillis,
            snapshot.totalContributions,
            snapshot.audit.approvedCount,
            snapshot.points.earnedPoints,
            options.format.fileSuffix,
            options.theme.id,
            if (options.includeNickname) snapshot.nickname else "",
            blocksKey,
            options.pageIndex,
            if (options.debugBounds) "dbg" else "rel",
            snapshot.works.primaryCoverUrl.hashCode(),
            snapshot.works.topWorks.count { it.coverUrl.isNotBlank() },
            snapshot.works.topArtists.count { it.avatarUrl.isNotBlank() },
            options.workWallConfig.theme.wireId,
            options.workWallConfig.mode.wireId,
            options.workWallConfig.denseStoryGrid,
            options.workWallConfig.excludedKeys.sorted().joinToString(","),
            options.layoutPreset.wireId,
            options.blockOrder.joinToString(",") { it.wireId },
            options.blockSpanOverrides.entries.sortedBy { it.key.wireId }.joinToString(",") { "${it.key.wireId}=${it.value.name}" },
            options.layoutProportions.cacheSignature(),
            options.rejectionInsights?.archivedNoticeCount ?: -1,
            options.rejectionInsights?.coverageState?.wireId ?: "",
            palette.cacheHash(),
        ).joinToString("|")
        return Integer.toHexString(raw.hashCode())
    }

    private fun trimOldCardFiles(cacheDir: File, keepFileName: String) {
        val cards = cacheDir.listFiles { f ->
            f.isFile && f.name.startsWith("card_") && f.name.endsWith(".png")
        }?.sortedByDescending { it.lastModified() } ?: return
        if (cards.size <= MAX_CACHED_CARD_FILES) return
        for (idx in MAX_CACHED_CARD_FILES until cards.size) {
            val file = cards[idx]
            if (file.name != keepFileName) {
                runCatching { file.delete() }
            }
        }
    }
}
