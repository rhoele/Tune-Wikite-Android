package com.auramusic.wiki.classic

import android.app.Activity
import android.content.ClipboardManager
import android.content.Context
import android.os.Handler
import android.os.Looper
import androidx.compose.runtime.Stable
import androidx.compose.runtime.mutableStateOf
import java.io.File
import java.util.Locale
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

/**
 * 声云资源下载页的共享状态机（COUI 侧使用）。
 *
 * 网络与落盘全部复用既有业务类：[SoundCloudApiClient] / [SoundCloudSetClient] /
 * [SoundCloudCoverClient] / [SoundCloudDownloader] / [DownloadStore] / [TransferStash]，
 * 不复制任何请求或解析实现；本类只负责把原版页面的操作编排抽成可观察状态。
 */
@Stable
internal class SoundCloudDownloadState(
    private val context: Context,
    private val activity: Activity?,
) {

    /** 资源解析阶段（与封面下载、音频下载独立追踪，互不覆盖）。 */
    enum class ResolvePhase { IDLE, PARSING, RESOLVED, FAILED, CANCELLED }

    /**
     * 声云真实任务管线阶段（r34 严格对齐真实业务回调，绝不虚构不存在的阶段）：
     * - 未勾选转 WAV 时绝不进入 DECODING / TRANSCODING；
     * - 仅在真实收到对应回调时切换阶段并驱动多态动态图标。
     */
    enum class TaskPhase {
        IDLE,
        CONNECTING,
        PARSING,
        RESOLVING,
        READY,
        DOWNLOADING_COVER,
        VERIFYING_CF,
        DOWNLOADING_AUDIO,
        DECODING,
        TRANSCODING,
        TAGGING_SAVING,
        COMPLETED,
        PARTIAL,
        FAILED,
        CANCELLED,
    }

    /** 已下载的一首音频，保留标题用于交接给上传页。 */
    data class Downloaded(val file: File, val title: String, val artist: String)

    private val main = Handler(Looper.getMainLooper())
    /** 解析、封面抓取与音频下载分池执行（解析/封面使用多槽并发池，取消慢连接后新任务立刻启动不排队）。 */
    private val resolveExecutor = Executors.newFixedThreadPool(3) { r ->
        Thread(r, "sc-resolve").apply { isDaemon = true }
    }
    private val coverExecutor = Executors.newFixedThreadPool(2) { r ->
        Thread(r, "sc-cover").apply { isDaemon = true }
    }
    private val audioExecutor = Executors.newSingleThreadExecutor { r ->
        Thread(r, "sc-audio").apply { isDaemon = true }
    }
    private val cancelRequested = AtomicBoolean(false)

    @Volatile
    private var stopRequested = false

    /** 解析代次：换链接或手动停止后丢弃迟到的旧结果 */
    private var resolveSeq = 0
    private var resolveFuture: java.util.concurrent.Future<*>? = null
    /** 封面与音频各自独立任务代次 */
    private var coverSeq = 0
    private var coverFuture: java.util.concurrent.Future<*>? = null
    private var taskSeq = 0
    private var retryAction: (() -> Unit)? = null
    private var resolvedUrl = ""

    /** 状态变更回调（始终在主线程触发）。 */
    var listener: (() -> Unit)? = null

    /**
     * 输入框绑定 Compose 状态：COUI 的 TextField 是受控组件，
     * 只有读 Compose 状态才能在打字时刷新显示。
     */
    private val queryState = mutableStateOf("")

    var query: String
        get() = queryState.value
        set(value) {
            if (queryState.value == value) return
            queryState.value = value
            updateHandoff()
        }

    var resolvePhase: ResolvePhase = ResolvePhase.IDLE
        private set

    var taskPhase: TaskPhase = TaskPhase.IDLE
        private set

    var resolveError: String = ""
        private set

    val resolving: Boolean
        get() = resolvePhase == ResolvePhase.PARSING

    var coverDownloading = false
        private set

    var audioDownloading = false
        private set

    /** 真实音频下载进度（0..100），不确定阶段为 null，绝不使用假进度。 */
    var audioPercent: Int? = null
        private set

    val busy: Boolean
        get() = resolving || coverDownloading || audioDownloading

    var status = ""
        private set

    internal var track: SoundCloudApiClient.Track? = null
        private set

    internal var playlist: SoundCloudSetClient.Set? = null
        private set

    var coverFile: File? = null
        private set

    /** 封面结构化元数据（独立于长文件名存储，杜绝封面加载后分辨率信息被省略号截断）。 */
    var coverWidth: Int = 0
        private set

    var coverHeight: Int = 0
        private set

    var coverVariant: String = ""
        private set

    var coverFileName: String = ""
        private set

    var coverFailed: Boolean = false
        private set

    /** 预览图异步解码得到的尺寸（尚未下载封面原图前即展示真实分辨率，不留空白）。 */
    var previewWidth: Int = 0
        private set

    var previewHeight: Int = 0
        private set

    var previewFailed: Boolean = false
        private set

    private var previewReportedUrl: String = ""

    var coverInfo = ""
        private set

    var format = LucidaClient.FORMATS[0]
        private set

    var convertToWav = false
        private set

    var downloaded: List<Downloaded> = emptyList()
        private set

    internal var failed: List<SoundCloudSetClient.Track> = emptyList()
        private set

    var wantAudio = false
        private set

    var wantCover = false
        private set

    var wantSource = false
        private set

    val hasRetry: Boolean get() = retryAction != null
    val hasAudio: Boolean get() = downloaded.isNotEmpty()
    val hasCover: Boolean get() = coverFile?.isFile == true
    val hasSource: Boolean get() = currentUrl().isNotEmpty()
    val canHandoff: Boolean
        get() = !busy && ((hasAudio && wantAudio) || (hasCover && wantCover) || (hasSource && wantSource))

    fun currentUrl(): String = SoundCloudCoverClient.extractUrl(query)

    fun setFormat(value: String) {
        if (value !in LucidaClient.FORMATS) return
        format = value
        notifyChanged()
    }

    fun setConvertToWav(value: Boolean) {
        convertToWav = value
        notifyChanged()
    }

    fun setWantAudio(value: Boolean) {
        wantAudio = value && hasAudio && !busy
        notifyChanged()
    }

    fun setWantCover(value: Boolean) {
        wantCover = value && hasCover && !busy
        notifyChanged()
    }

    fun setWantSource(value: Boolean) {
        wantSource = value && hasSource && !busy
        notifyChanged()
    }

    /** 读取剪贴板并归一化为链接；返回是否读到了内容。 */
    fun pasteFromClipboard(): Boolean {
        val manager = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
            ?: return false
        if (!manager.hasPrimaryClip()) return false
        val clip = manager.primaryClip ?: return false
        if (clip.itemCount == 0) return false
        val text = clip.getItemAt(0).coerceToText(context)?.toString().orEmpty()
        if (text.isEmpty()) return false
        query = SoundCloudCoverClient.extractUrl(text)
        return true
    }

    /** 预览图加载回调：记录真实像素分辨率或失败状态，保证封面加载前后分辨率字段独立完整显示。 */
    fun reportPreviewResult(url: String, width: Int, height: Int, failed: Boolean) {
        if (url.isEmpty()) return
        if (url == previewReportedUrl && width == previewWidth && height == previewHeight && failed == previewFailed) {
            return
        }
        previewReportedUrl = url
        previewWidth = width.coerceAtLeast(0)
        previewHeight = height.coerceAtLeast(0)
        previewFailed = failed
        notifyChanged()
    }

    fun resolve() {
        val url = currentUrl()
        if (url.isEmpty()) {
            resolvePhase = ResolvePhase.FAILED
            taskPhase = TaskPhase.FAILED
            resolveError = context.getString(R.string.sc_error_no_url)
            setStatus(resolveError)
            return
        }
        val seq = ++resolveSeq
        resolveFuture?.cancel(true)
        resolvePhase = ResolvePhase.PARSING
        taskPhase = TaskPhase.PARSING
        resolveError = ""
        hideRetry()
        status = context.getString(R.string.sc_status_resolving)
        updateHandoff()
        notifyChanged()
        resolveFuture = resolveExecutor.submit {
            try {
                // set 链接先按播放列表解析；拿不到曲目清单时回退单曲解析
                if (SoundCloudSetClient.looksLikeSet(url)) {
                    post {
                        if (seq == resolveSeq && resolvePhase == ResolvePhase.PARSING) {
                            taskPhase = TaskPhase.RESOLVING
                        }
                    }
                    var parsed: SoundCloudSetClient.Set? = null
                    try {
                        parsed = SoundCloudSetClient.fetch(url)
                    } catch (ignored: Exception) {
                        // 短链失效或页面被风控，交给单曲通道或报错
                    }
                    if (parsed != null) {
                        val result = parsed
                        post {
                            if (seq != resolveSeq) return@post
                            resetDownloadsIfUrlChanged(url)
                            playlist = result
                            track = null
                            resolvePhase = ResolvePhase.RESOLVED
                            taskPhase = if (result.previewCount > 0 || result.unavailableCount > 0) {
                                TaskPhase.PARTIAL
                            } else {
                                TaskPhase.READY
                            }
                            resolveError = ""
                            hideRetry()
                            status = "已解析：" + result.title + " · " + result.totalCount + " 首" +
                                if (result.unavailableCount > 0) {
                                    "（" + result.unavailableCount + " 首不可用）"
                                } else {
                                    ""
                                }
                            updateHandoff()
                        }
                        return@submit
                    }
                    // 仅当路径明确包含 /sets/ 或 /playlists/ 时才禁止回退单曲；on.soundcloud.com 短链允许回退单曲解析
                    if (SoundCloudSetClient.isExplicitSet(url)) {
                        throw Exception(context.getString(R.string.sc_set_parse_failed))
                    }
                }
                post {
                    if (seq == resolveSeq && resolvePhase == ResolvePhase.PARSING) {
                        taskPhase = TaskPhase.RESOLVING
                    }
                }
                val resolved = SoundCloudApiClient.resolve(url)
                post {
                    if (seq != resolveSeq) return@post
                    resetDownloadsIfUrlChanged(url)
                    playlist = null
                    track = resolved
                    resolvePhase = ResolvePhase.RESOLVED
                    taskPhase = if (resolved.previewOnly) TaskPhase.PARTIAL else TaskPhase.READY
                    resolveError = ""
                    hideRetry()
                    status = "已解析：" + resolved.title
                    updateHandoff()
                }
            } catch (e: Exception) {
                post {
                    if (seq != resolveSeq) return@post
                    val msg = context.getString(R.string.sc_resolve_failed, messageOf(e))
                    resolvePhase = ResolvePhase.FAILED
                    taskPhase = TaskPhase.FAILED
                    resolveError = msg
                    status = msg
                    showRetry { resolve() }
                }
            }
        }
    }

    fun downloadCover() {
        val url = currentUrl()
        if (url.isEmpty()) {
            setStatus(context.getString(R.string.sc_error_no_url))
            return
        }
        val fallback = track?.coverUrl ?: playlist?.artworkUrl.orEmpty()
        val fallbackTitle = track?.title ?: playlist?.title.orEmpty()
        val seq = ++coverSeq
        coverFuture?.cancel(true)
        coverDownloading = true
        coverFailed = false
        taskPhase = TaskPhase.DOWNLOADING_COVER
        coverInfo = context.getString(R.string.sc_progress_cover)
        hideRetry()
        status = context.getString(R.string.sc_progress_cover)
        updateHandoff()
        notifyChanged()
        coverFuture = coverExecutor.submit {
            try {
                val dir = DownloadStore.dir(context, DownloadStore.KIND_COVER)
                val result = SoundCloudCoverClient.fetch(url, fallback, dir, fallbackTitle)
                DownloadStore.exportAsync(context, DownloadStore.KIND_COVER, result.file)
                post {
                    if (seq != coverSeq) return@post
                    coverDownloading = false
                    coverFailed = false
                    coverFile = result.file
                    coverWidth = result.width
                    coverHeight = result.height
                    coverVariant = if (result.isOriginal()) "original" else result.variant.orEmpty()
                    coverFileName = result.file.name
                    coverInfo = context.getString(R.string.sc_status_cover_ok, result.file.name) +
                        " · " + result.width + "×" + result.height +
                        if (result.isOriginal()) " · original" else " · " + result.variant
                    if (!audioDownloading) {
                        taskPhase = TaskPhase.COMPLETED
                    }
                    hideRetry()
                    status = context.getString(R.string.sc_status_cover_ok, result.file.name)
                    wantCover = true
                    updateHandoff()
                }
            } catch (e: Exception) {
                post {
                    if (seq != coverSeq) return@post
                    coverDownloading = false
                    coverFailed = true
                    coverInfo = context.getString(R.string.sc_no_cover)
                    if (!audioDownloading) {
                        taskPhase = TaskPhase.FAILED
                    }
                    status = context.getString(R.string.sc_cover_failed, messageOf(e))
                    showRetry { downloadCover() }
                }
            }
        }
    }

    fun downloadAudio() {
        val url = currentUrl()
        if (url.isEmpty()) {
            setStatus(context.getString(R.string.sc_error_no_url))
            return
        }
        if (audioDownloading) return
        val current = playlist
        if (current != null) {
            downloadSetAudio(current)
            return
        }
        val convert = convertToWav
        // 转换 WAV 需要可解码的容器，统一让 lucida 产出 m4a-aac-320
        val lucidaFormat = if (convert) "m4a-aac-320" else format
        // 若已解析出曲目规范链接，优先传规范链接（避免 on.soundcloud.com 短链或追踪参数触发 lucida 后端 undefined 异常）
        val resolvedUrl = track?.url?.takeIf { it.isNotBlank() } ?: url
        val title = titleOf(track?.title, resolvedUrl)
        val artist = track?.artist.orEmpty()
        val tags = tagsFor(title, artist, track, null, 0)
        val seq = ++taskSeq
        cancelRequested.set(false)
        stopRequested = false
        audioDownloading = true
        audioPercent = 0
        taskPhase = TaskPhase.DOWNLOADING_AUDIO
        hideRetry()
        status = context.getString(R.string.sc_progress_audio, 0)
        updateHandoff()
        notifyChanged()
        // 每次单曲下载重新询问「是否允许直连兜底」
        SoundCloudDownloader.resetPrompt()
        audioExecutor.execute {
            try {
                val dir = DownloadStore.dir(context, DownloadStore.KIND_AUDIO)
                val downloadedFile = SoundCloudDownloader.download(
                    activity, resolvedUrl, lucidaFormat, dir, title, tags,
                    object : SoundCloudDownloader.Progress {
                        override fun onStatus(text: String) {
                            post {
                                if (seq != taskSeq) return@post
                                taskPhase = phaseFromStatusText(text, TaskPhase.DOWNLOADING_AUDIO)
                                status = text
                            }
                        }

                        override fun onPercent(percent: Int) {
                            post {
                                if (seq != taskSeq) return@post
                                taskPhase = TaskPhase.DOWNLOADING_AUDIO
                                audioPercent = percent.coerceIn(0, 100)
                                status = context.getString(R.string.sc_progress_audio, percent)
                            }
                        }
                    },
                    cancelRequested,
                )
                var result = downloadedFile
                if (convert) {
                    post {
                        if (seq == taskSeq) {
                            audioPercent = null
                            taskPhase = TaskPhase.DECODING
                            status = context.getString(R.string.sc_progress_convert)
                        }
                    }
                    val wav = File(downloadedFile.parentFile, stripExt(downloadedFile.name) + "-32bit.wav")
                    result = PcmWavConverter.toWav32(downloadedFile, wav, PcmWavConverter.Progress { text ->
                        post {
                            if (seq == taskSeq) {
                                taskPhase = phaseFromStatusText(text, TaskPhase.DECODING)
                                status = text
                            }
                        }
                    })
                }
                val finalFile = result
                post {
                    if (seq == taskSeq) {
                        taskPhase = TaskPhase.TAGGING_SAVING
                    }
                }
                DownloadStore.exportAsync(context, DownloadStore.KIND_AUDIO, finalFile)
                post {
                    if (seq != taskSeq) return@post
                    audioDownloading = false
                    audioPercent = null
                    taskPhase = TaskPhase.COMPLETED
                    downloaded = listOf(Downloaded(finalFile, title, artist))
                    hideRetry()
                    status = context.getString(
                        if (convert) R.string.sc_status_convert_ok else R.string.sc_status_audio_ok,
                        finalFile.name,
                    )
                    wantAudio = true
                    updateHandoff()
                }
            } catch (e: Exception) {
                val cancelled = cancelRequested.get()
                post {
                    if (seq != taskSeq) return@post
                    audioDownloading = false
                    audioPercent = null
                    if (cancelled) {
                        taskPhase = TaskPhase.CANCELLED
                        status = context.getString(R.string.sc_status_stopped)
                        hideRetry()
                        updateHandoff()
                        return@post
                    }
                    taskPhase = TaskPhase.FAILED
                    status = context.getString(R.string.sc_audio_failed, messageOf(e))
                    showRetry { downloadAudio() }
                }
            }
        }
    }

    /** 批量下载 set 里的全部曲目；单首失败不中断，最后汇总失败清单并支持逐首重下。 */
    private fun downloadSetAudio(current: SoundCloudSetClient.Set) {
        if (current.tracks.isEmpty()) {
            setStatus(context.getString(R.string.sc_set_empty))
            return
        }
        val convert = convertToWav
        val lucidaFormat = if (convert) "m4a-aac-320" else format
        val total = current.tracks.size
        val downloadable = maxOf(0, total - current.previewCount)
        if (downloadable == 0) {
            setStatus(context.getString(R.string.sc_status_set_all_preview, current.previewCount))
            return
        }
        val seq = ++taskSeq
        cancelRequested.set(false)
        stopRequested = false
        audioDownloading = true
        audioPercent = 0
        taskPhase = TaskPhase.DOWNLOADING_AUDIO
        hideRetry()
        status = context.getString(R.string.sc_progress_set, 0, downloadable, 0)
        updateHandoff()
        notifyChanged()
        // 每批 set 只询问一次「是否允许直连兜底」
        SoundCloudDownloader.resetPrompt()
        audioExecutor.execute {
            val dir = DownloadStore.dir(context, DownloadStore.KIND_AUDIO)
            val out = ArrayList<Downloaded>()
            val failedItems = ArrayList<SoundCloudSetClient.Track>()
            var skippedPreview = 0
            var processed = 0
            var stopped = false
            for (i in 0 until total) {
                if (stopRequested || cancelRequested.get()) {
                    stopped = true
                    break
                }
                val item = current.tracks[i]
                if (item.previewOnly) {
                    skippedPreview++
                    continue
                }
                val index = ++processed
                val trackTitle = titleOf(item.title, item.url)
                post {
                    if (seq != taskSeq) return@post
                    audioPercent = ((index - 1) * 100 / downloadable).coerceIn(0, 99)
                    status = context.getString(
                        R.string.sc_progress_set_current, trackTitle, index, downloadable,
                    )
                }
                try {
                    // 前缀序号既保证文件顺序，也避免同名曲目互相覆盖
                    val fileName = String.format(Locale.CHINA, "%02d - %s", index, trackTitle)
                    val tags = tagsFor(trackTitle, item.artist, null, current, index)
                    var result = SoundCloudDownloader.download(
                        activity, item.url, lucidaFormat, dir, fileName, tags,
                        object : SoundCloudDownloader.Progress {
                            override fun onStatus(text: String) {
                                post {
                                    if (seq != taskSeq) return@post
                                    status = context.getString(
                                        R.string.sc_progress_set_current, trackTitle, index, downloadable,
                                    )
                                }
                            }

                            override fun onPercent(percent: Int) {
                                post {
                                    if (seq != taskSeq) return@post
                                    val combined = (((index - 1) * 100 + percent.coerceIn(0, 100)) / downloadable)
                                        .coerceIn(0, 100)
                                    audioPercent = combined
                                    status = context.getString(
                                        R.string.sc_progress_set_current, trackTitle, index, downloadable,
                                    ) + " · " + percent + "%"
                                }
                            }
                        },
                        cancelRequested,
                    )
                    if (convert) {
                        val wav = File(result.parentFile, stripExt(result.name) + "-32bit.wav")
                        result = PcmWavConverter.toWav32(result, wav, PcmWavConverter.Progress { text ->
                            post {
                                if (seq == taskSeq) {
                                    taskPhase = phaseFromStatusText(text, TaskPhase.DECODING)
                                }
                            }
                        })
                    }
                    out.add(Downloaded(result, item.title, item.artist))
                    DownloadStore.exportAsync(context, DownloadStore.KIND_AUDIO, result)
                } catch (e: Exception) {
                    failedItems.add(item)
                }
            }
            val failedCount = failedItems.size
            val previewSkipped = skippedPreview
            val processedCount = processed
            post {
                if (seq != taskSeq) return@post
                audioDownloading = false
                audioPercent = null
                downloaded = out.toList()
                failed = failedItems.toList()
                hideRetry()
                when {
                    stopped -> {
                        taskPhase = TaskPhase.CANCELLED
                        status = context.getString(
                            R.string.sc_status_stopped_partial, out.size,
                            maxOf(0, downloadable - processedCount),
                        )
                        wantAudio = out.isNotEmpty()
                        updateHandoff()
                    }

                    out.isEmpty() -> {
                        if (previewSkipped > 0) {
                            taskPhase = TaskPhase.PARTIAL
                            status = context.getString(
                                R.string.sc_status_set_all_preview, previewSkipped,
                            )
                            updateHandoff()
                        } else {
                            taskPhase = TaskPhase.FAILED
                            status = context.getString(R.string.sc_audio_failed, "")
                            showRetry { thisOrNullSet()?.let { downloadSetAudio(it) } }
                        }
                    }

                    else -> {
                        val totalFailed: Int = failedCount + previewSkipped
                        taskPhase = if (failedCount == 0 && previewSkipped == 0) {
                            TaskPhase.COMPLETED
                        } else {
                            TaskPhase.PARTIAL
                        }
                        status = when {
                            failedCount == 0 && previewSkipped == 0 ->
                                context.getString(R.string.sc_status_set_ok, out.size)
                            failedCount == 0 ->
                                context.getString(R.string.sc_status_set_preview_partial, out.size, previewSkipped)
                            else ->
                                context.getString(R.string.sc_status_set_partial, out.size, totalFailed)
                        }
                        wantAudio = true
                        updateHandoff()
                    }
                }
            }
        }
    }

    private fun thisOrNullSet(): SoundCloudSetClient.Set? = playlist

    /** 单首重下：成功后从失败清单移除并加入可交接列表。 */
    internal fun retryFailedTrack(item: SoundCloudSetClient.Track) {
        if (audioDownloading) return
        val convert = convertToWav
        val lucidaFormat = if (convert) "m4a-aac-320" else format
        val title = titleOf(item.title, item.url)
        val current = playlist
        // 重下时仍按该曲目在合集里的位置写音轨号
        val trackNo = current?.tracks?.indexOf(item)?.plus(1) ?: 0
        val seq = ++taskSeq
        cancelRequested.set(false)
        stopRequested = false
        audioDownloading = true
        audioPercent = 0
        hideRetry()
        status = context.getString(R.string.sc_progress_set_current, title, 1, 1)
        updateHandoff()
        notifyChanged()
        audioExecutor.execute {
            try {
                val dir = DownloadStore.dir(context, DownloadStore.KIND_AUDIO)
                var result = SoundCloudDownloader.download(
                    activity, item.url, lucidaFormat, dir, title,
                    tagsFor(title, item.artist, null, current, trackNo),
                    object : SoundCloudDownloader.Progress {
                        override fun onStatus(text: String) {
                            post {
                                if (seq != taskSeq) return@post
                                status = context.getString(R.string.sc_progress_set_current, title, 1, 1)
                            }
                        }

                        override fun onPercent(percent: Int) {
                            post {
                                if (seq != taskSeq) return@post
                                audioPercent = percent.coerceIn(0, 100)
                                status = context.getString(R.string.sc_progress_set_current, title, 1, 1) +
                                    " · " + percent + "%"
                            }
                        }
                    },
                    cancelRequested,
                )
                if (convert) {
                    val wav = File(result.parentFile, stripExt(result.name) + "-32bit.wav")
                    result = PcmWavConverter.toWav32(result, wav, null)
                }
                val finalFile = result
                DownloadStore.exportAsync(context, DownloadStore.KIND_AUDIO, finalFile)
                post {
                    if (seq != taskSeq) return@post
                    audioDownloading = false
                    audioPercent = null
                    downloaded = downloaded + Downloaded(finalFile, item.title, item.artist)
                    failed = failed - item
                    hideRetry()
                    status = context.getString(R.string.sc_status_audio_ok, finalFile.name)
                    wantAudio = true
                    updateHandoff()
                }
            } catch (e: Exception) {
                post {
                    if (seq != taskSeq) return@post
                    audioDownloading = false
                    audioPercent = null
                    status = context.getString(R.string.sc_audio_failed, messageOf(e))
                    showRetry { retryFailedTrack(item) }
                }
            }
        }
    }

    /** 传入专辑上传；返回是否真的写入了交接数据。 */
    fun transferToAlbum(): Boolean {
        val wantA = wantAudio && hasAudio
        val wantC = wantCover && hasCover
        val wantS = wantSource && hasSource
        if (!wantA && !wantC && !wantS) {
            setStatus(context.getString(R.string.sc_handoff_none))
            return false
        }
        val tracks = if (wantA) {
            downloaded.map { TransferStash.Track(it.file, it.title, it.artist) }
        } else {
            emptyList()
        }
        TransferStash.put(tracks, if (wantC) coverFile else null, if (wantS) currentUrl() else "")
        return true
    }

    /** 用户点按「停止」：立刻取消当前解析/封面/音频任务，复位卡死状态。 */
    fun requestStop() {
        stopRequested = true
        cancelRequested.set(true)
        if (resolving) {
            resolveSeq++
            resolveFuture?.cancel(true)
            resolveFuture = null
            resolvePhase = ResolvePhase.CANCELLED
        }
        if (coverDownloading) {
            coverSeq++
            coverFuture?.cancel(true)
            coverFuture = null
            coverDownloading = false
        }
        taskPhase = TaskPhase.CANCELLED
        hideRetry()
        status = if (audioDownloading) {
            context.getString(R.string.sc_status_stopping)
        } else {
            context.getString(R.string.sc_status_stopped)
        }
        updateHandoff()
        notifyChanged()
    }

    /** 页面销毁时释放通道（切换目的地不销毁，下载任务继续）。 */
    fun cancel() {
        resolveSeq++
        coverSeq++
        taskSeq++
        resolveFuture?.cancel(true)
        coverFuture?.cancel(true)
        cancelRequested.set(true)
        stopRequested = true
        listener = null
        try {
            LucidaBrowser.closeAll()
        } catch (ignored: Exception) {
        }
        resolveExecutor.shutdownNow()
        coverExecutor.shutdownNow()
        audioExecutor.shutdownNow()
    }

    // ------------------------------------------------------------------
    // 内部工具
    // ------------------------------------------------------------------

    private fun post(block: () -> Unit) {
        main.post {
            block()
            notifyChanged()
        }
    }

    private fun notifyChanged() {
        listener?.invoke()
    }

    private fun setStatus(text: String) {
        status = text
        notifyChanged()
    }

    private fun showRetry(action: () -> Unit) {
        retryAction = action
        updateHandoff()
    }

    private fun hideRetry() {
        retryAction = null
    }

    fun runRetry() {
        val action = retryAction ?: return
        hideRetry()
        action()
    }

    /** 勾选项与已下载文件联动：内容不存在时取消勾选。 */
    private fun updateHandoff() {
        if (!hasAudio) wantAudio = false
        if (!hasCover) wantCover = false
        if (!hasSource) wantSource = false
    }

    /** 换链接后清掉上一批下载结果，避免把旧文件传给新专辑。 */
    private fun resetDownloadsIfUrlChanged(url: String) {
        if (url == resolvedUrl) return
        resolvedUrl = url
        downloaded = emptyList()
        coverFile = null
        coverWidth = 0
        coverHeight = 0
        coverVariant = ""
        coverFileName = ""
        coverFailed = false
        previewWidth = 0
        previewHeight = 0
        previewFailed = false
        previewReportedUrl = ""
        coverInfo = ""
        failed = emptyList()
        wantAudio = false
        wantCover = false
        updateHandoff()
    }

    /** 根据真实下载/解码/转码/写标签回调文案推导阶段，不虚构任何步骤。 */
    private fun phaseFromStatusText(text: String, fallback: TaskPhase): TaskPhase = when {
        text.contains("转码") || text.contains("WAV") -> TaskPhase.TRANSCODING
        text.contains("解码") -> TaskPhase.DECODING
        text.contains("元数据") || text.contains("整理") || text.contains("写入") -> TaskPhase.TAGGING_SAVING
        text.contains("验证") || text.contains("Cloudflare") -> TaskPhase.VERIFYING_CF
        text.contains("连接") || text.contains("请求") || text.contains("准备") -> TaskPhase.CONNECTING
        else -> fallback
    }

    private fun messageOf(e: Exception): String {
        val message = e.message
        return if (message.isNullOrEmpty()) e.javaClass.simpleName else message
    }

    /** 组装落盘后要写入的标签：set 补专辑名 / 曲序，单曲补风格与年份。 */
    private fun tagsFor(
        title: String,
        artist: String,
        track: SoundCloudApiClient.Track?,
        set: SoundCloudSetClient.Set?,
        trackNo: Int,
    ): AudioTagger.Tags {
        val tags = AudioTagger.Tags()
        tags.title = title
        tags.artist = artist
        if (set != null) {
            tags.album = set.title
            tags.albumArtist = set.artist
            tags.coverUrl = set.artworkUrl
            tags.trackNo = trackNo
        } else if (track != null) {
            tags.genre = track.genre
            tags.year = yearOf(track.releaseDate)
            tags.coverUrl = track.coverUrl
        }
        return tags
    }

    private fun yearOf(date: String?): String {
        return if (!date.isNullOrEmpty() && date.length >= 4 && date[0].isDigit()) {
            date.substring(0, 4)
        } else {
            ""
        }
    }

    /** 下载文件名用的标题；解析失败时退到链接末尾的 slug。 */
    private fun titleOf(title: String?, url: String): String {
        if (!title.isNullOrEmpty()) return title.trim()
        var path = url.trim()
        val cut = path.indexOf('?')
        if (cut >= 0) path = path.substring(0, cut)
        while (path.endsWith("/")) path = path.substring(0, path.length - 1)
        val slash = path.lastIndexOf('/')
        if (slash < 0) return "soundcloud-audio"
        val slug = path.substring(slash + 1).replace('-', ' ').replace('_', ' ').trim()
        return slug.ifEmpty { "soundcloud-audio" }
    }

    private fun stripExt(name: String): String {
        val dot = name.lastIndexOf('.')
        return if (dot > 0) name.substring(0, dot) else name
    }
}
