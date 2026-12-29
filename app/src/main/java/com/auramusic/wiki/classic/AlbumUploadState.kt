package com.auramusic.wiki.classic

import android.app.Activity
import android.content.Context
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Handler
import android.os.Looper
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

/**
 * 专辑上传的共享状态机（COUI 侧使用）。
 *
 * 复用既有业务层：`AlbumDraft`（草稿模型 / albumVo 组装）、`NosUploader`（封面与音频上传）、
 * `NetEaseWikiClient`（艺人搜索 / 曲风字典 / 提交）、`TransferStash`（声云交接）、`WikiPrefs`。
 * 不复制任何请求实现；上传任务与页面解耦，切换目的地不中断。
 */
@Stable
internal class AlbumUploadState(
    private val context: Context,
    private val activity: Activity?,
) {

    private val main = Handler(Looper.getMainLooper())
    /** 艺人搜索、曲风字典、表单提交等轻量交互请求：独立线程池，绝不被大音频上传阻塞。 */
    private val apiWork = Executors.newFixedThreadPool(2)
    /** 封面裁剪与上传独立通道：与音频批量上传隔离，避免 20+ 首大音频堵死封面上传。 */
    private val coverWork = Executors.newSingleThreadExecutor()
    /** 本地文件/文件夹拷贝导入独立通道：边导入边进列表，绝不排在上传任务后面干等。 */
    private val importWork = Executors.newSingleThreadExecutor()
    /** 音频 NOS 上传池：限制 2 路并发避免手机上行带宽被打满导致搜索/封面请求超时。 */
    private val uploadWork = Executors.newFixedThreadPool(2)
    private val metaWork = Executors.newFixedThreadPool(2)
    private val activeUploadCancels = ConcurrentHashMap<AlbumDraft.Song, AtomicBoolean>()
    private val pendingImportTasks = AtomicInteger(0)

    var listener: (() -> Unit)? = null

    var targetArtist: AlbumDraft.Artist? = null
        private set
    var albumArtists: List<AlbumDraft.Artist> = emptyList()
        private set
    /** 已移除 / 上轮提交的艺人：作为「可重新添加」候选，顺序与原版一致（最新在前）。 */
    var removedAlbumArtists: List<AlbumDraft.Artist> = emptyList()
        private set
    /** 取消目标艺人后留下的候选（只接受已有艺人）。 */
    var targetSuggestions: List<AlbumDraft.Artist> = emptyList()
        private set
    var artistResults: List<AlbumDraft.Artist> = emptyList()
        private set
    var artistSearching = false
        private set
    var artistSearched = false
        private set

    // 文本类表单字段用 Compose 状态承载：COUI 的 TextField 是受控组件，
    // 只读快照会让输入内容在重组时被抹掉，这里必须能在输入时直接触发重组。
    var albumName by mutableStateOf("")
    var subtitle by mutableStateOf("")
    var transName by mutableStateOf("")
    var albumType by mutableStateOf(AlbumDraft.ALBUM_TYPES[0])
    var company by mutableStateOf("")
    var source by mutableStateOf("")
    var intro by mutableStateOf("")
    var publishTime: Long? = null
        private set
    var agreement by mutableStateOf(false)

    val languages = linkedSetOf<String>()
    val tags = linkedSetOf<AlbumDraft.Tag>()

    var styleTags: List<AlbumDraft.Tag> = emptyList()
        private set
    var styleTagsLoading = false
        private set
    var styleTagsFailed = false
        private set

    var songs: List<AlbumDraft.Song> = emptyList()
        private set

    var coverRawFile: File? = null
        private set
    var coverSquareFile: File? = null
        private set
    var coverRawNos: NosUploader.NosFile? = null
        private set
    var coverNos: NosUploader.NosFile? = null
        private set
    var coverUploading = false
        private set
    var coverError = ""
        private set
    var coverVersion = 0
        private set
    /** 每次提交成功并清空表单时递增，供页面同步清空本地输入框并滚回顶部。 */
    var submitResetToken = 0
        private set
    /** 封面上传的真实百分比（0~100），仅用于顶栏聚合进度，不参与校验。 */
    var coverPercent by mutableIntStateOf(0)
        private set

    /**
     * 全页聚合上传进度（对应原版 `uploadPercents` 求平均）：
     * 封面上传与所有在途曲目任务各算一个任务，顶栏进度条据此显示。
     */
    var uploadActive by mutableStateOf(false)
        private set
    var uploadPercent by mutableIntStateOf(0)
        private set

    var status = ""
        private set
    /**
     * 最近一次校验失败的字段标识（对应原版 `invalidFieldId`）：
     * 页面据此给对应输入框加 `isError`；空串表示没有字段级错误。
     */
    var invalidField = ""
        private set
    var submitting = false
        private set
    var importedCount = 0
        private set
    var importing = false
        private set

    // 页面顶部横幅（对应原版 card_au_banner）：0 隐藏、1 成功、2 失败。
    var bannerKind = 0
        private set
    var bannerTitle = ""
        private set
    var bannerDesc = ""
        private set

    fun dismissBanner() {
        bannerKind = 0
        notifyChanged()
    }

    private fun showBanner(success: Boolean, title: String, desc: String) {
        bannerKind = if (success) 1 else 2
        bannerTitle = title
        bannerDesc = desc
    }

    private var searchSeq = 0
    private var coverToken = 0

    companion object {
        private val AUDIO_EXTS = arrayOf(".mp3", ".m4a", ".aac", ".wav", ".flac", ".ape", ".ogg", ".opus")

        /** 字段级错误标识：与页面里的输入框一一对应。 */
        const val FIELD_TARGET = "target_artist"
        const val FIELD_ALBUM_NAME = "album_name"
        const val FIELD_COMPANY = "company"
        const val FIELD_SOURCE = "source"
        const val FIELD_PUBLISH = "publish_time"
    }

    /** 用户编辑某个字段后清除它的错误标记（对应原版 doAfterTextChanged 的行为）。 */
    fun clearInvalid(field: String) {
        if (invalidField == field) {
            invalidField = ""
            notifyChanged()
        }
    }

    // ------------------------------------------------------------------
    // 艺人
    // ------------------------------------------------------------------

    fun searchArtists(keyword: String) {
        val word = keyword.trim()
        if (word.isEmpty()) {
            // 清空关键词必须让在途请求失效，否则旧结果会在清空后重新冒出来
            searchSeq++
            artistSearching = false
            artistResults = emptyList()
            artistSearched = false
            notifyChanged()
            return
        }
        val seq = ++searchSeq
        artistSearching = true
        notifyChanged()
        apiWork.execute {
            // r41 #5b：只有明确粘贴艺人分享链接 / 口令才自动选中；
            // 纯数字逐字输入（如手动输入艺人 ID）绝不自动选中，而是将按 ID 命中的艺人置顶于候选列表供手动点击。
            val linkId = WikiIdParser.parseArtistLinkId(word)
            val pureId = if (linkId <= 0) WikiIdParser.parsePureArtistId(word) else -1L
            var linked: AlbumDraft.Artist? = null
            var result: List<AlbumDraft.Artist>? = null
            try {
                if (linkId > 0) {
                    linked = NetEaseWikiClient.fetchArtist(context, linkId, null)
                } else {
                    val combined = ArrayList<AlbumDraft.Artist>()
                    if (pureId > 0) {
                        val exact = runCatching { NetEaseWikiClient.fetchArtist(context, pureId, null) }.getOrNull()
                        if (exact != null) combined.add(exact)
                    }
                    val searched = runCatching { NetEaseWikiClient.searchArtists(context, word, null) }.getOrNull()
                    if (searched != null) {
                        for (artist in searched) {
                            if (combined.none { it == artist }) combined.add(artist)
                        }
                    }
                    result = combined
                }
            } catch (ignored: Exception) {
            }
            val picked = linked
            val data = result
            post {
                if (seq != searchSeq) return@post
                artistSearching = false
                artistSearched = true
                if (picked != null) {
                    useArtist(picked)
                } else {
                    artistResults = data ?: emptyList()
                }
            }
        }
    }

    /** 合并同 ID 艺人的非空头像，防止重复添加或分享链接补齐后覆盖掉有效头像 URL。 */
    private fun enrichArtist(artist: AlbumDraft.Artist): AlbumDraft.Artist {
        if (artist.avatar.isNotBlank()) return artist
        val existing = (listOfNotNull(targetArtist) + albumArtists + removedAlbumArtists + targetSuggestions)
            .firstOrNull { it == artist && it.avatar.isNotBlank() }
        return if (existing != null) AlbumDraft.Artist(artist.id, artist.name, existing.avatar) else artist
    }

    fun useArtist(raw: AlbumDraft.Artist) {
        val artist = enrichArtist(raw)
        // 选中后必须让在途搜索失效并清空请求状态：
        // 否则清空输入框后，上一次搜索的回调仍会把结果写回来，形成「选完又冒出列表」。
        searchSeq++
        artistSearching = false
        artistSearched = false
        artistResults = emptyList()
        targetArtist = artist
        targetSuggestions = targetSuggestions.filter { it != artist }
        // 已选目标艺人后消除该字段的错误标记（对应原版选中即清 error）
        if (invalidField == FIELD_TARGET) invalidField = ""
        albumArtists = if (albumArtists.any { it == artist }) {
            albumArtists.map { if (it == artist && it.avatar.isBlank() && artist.avatar.isNotBlank()) artist else it }
        } else {
            albumArtists + artist
        }
        removedAlbumArtists = removedAlbumArtists.filter { it != artist }
        // r60：对齐原版 AlbumUploadView 逻辑——已有单曲时不把专辑艺人变更回填/同步到单曲列表，
        // 仅后续新导入单曲时按当前 albumArtists 初始化默认艺人
        notifyChanged()
    }

    /** 取消已选目标艺人：保留为候选，可直接点回（与原版 chip 的关闭行为一致）。 */
    fun removeTargetArtist() {
        val current = targetArtist ?: return
        if (current.id > 0 && current.name.isNotEmpty()) {
            targetSuggestions = listOf(current) + targetSuggestions.filter { it != current }
        }
        targetArtist = null
        notifyChanged()
    }

    fun addAlbumArtist(raw: AlbumDraft.Artist) {
        val artist = enrichArtist(raw)
        if (albumArtists.any { it == artist }) {
            if (artist.avatar.isNotBlank()) {
                albumArtists = albumArtists.map {
                    if (it == artist && it.avatar.isBlank()) artist else it
                }
                notifyChanged()
            }
            return
        }
        albumArtists = albumArtists + artist
        removedAlbumArtists = removedAlbumArtists.filter { it != artist }
        notifyChanged()
    }

    fun removeAlbumArtist(artist: AlbumDraft.Artist) {
        albumArtists = albumArtists.filter { it != artist }
        if (artist.name.isNotEmpty() && removedAlbumArtists.none { it == artist }) {
            // 被移除的艺人回到候选首位，下次可一键填回（与原版一致）
            removedAlbumArtists = listOf(artist) + removedAlbumArtists
        }
        notifyChanged()
    }

    fun setPublishTime(millis: Long?) {
        publishTime = millis
        if (invalidField == FIELD_PUBLISH) invalidField = ""
        notifyChanged()
    }

    // ------------------------------------------------------------------
    // 艺人选择抽屉（专辑艺人 / 单曲艺人共用同一套搜索与链接解析）
    // ------------------------------------------------------------------

    var pickerKeyword by mutableStateOf("")
        private set
    var pickerResults by mutableStateOf<List<AlbumDraft.Artist>>(emptyList())
        private set
    var pickerSearching by mutableStateOf(false)
        private set
    private var pickerSeq = 0
    var pickerError by mutableStateOf("")
        private set

    /** 打开抽屉或关闭时重置搜索态，避免上次关键词残留在下一次选择里。 */
    fun resetPicker() {
        pickerSeq++
        pickerKeyword = ""
        pickerResults = emptyList()
        pickerSearching = false; pickerError = ""
        notifyChanged()
    }

    /**
     * 抽屉内搜索：空关键词由调用方展示候选，非空时走服务端搜索；
     * 若输入是分享链接 / 口令，则解析出艺人后直接回填（与原版 `ArtistPickerDialog` 一致）。
     */
    fun searchPickerArtists(keyword: String, onLinkedPick: (AlbumDraft.Artist) -> Unit) {
        pickerKeyword = keyword
        val word = keyword.trim()
        if (word.isEmpty()) {
            pickerSeq++
            pickerResults = emptyList()
            pickerSearching = false; pickerError = ""
            notifyChanged()
            return
        }
        val seq = ++pickerSeq
        pickerSearching = true; pickerError = ""
        notifyChanged()
        apiWork.execute {
            // r41 #5b：仅艺人链接 / 分享口令自动回填；纯数字输入置顶候选供用户确认点击，防止逐字输入被误选关窗
            val linkId = WikiIdParser.parseArtistLinkId(word)
            val pureId = if (linkId <= 0) WikiIdParser.parsePureArtistId(word) else -1L
            var linked: AlbumDraft.Artist? = null
            var results: List<AlbumDraft.Artist>? = null; var error = ""
            try {
                if (linkId > 0) {
                    linked = NetEaseWikiClient.fetchArtist(context, linkId, null)
                } else {
                    val combined = ArrayList<AlbumDraft.Artist>()
                    if (pureId > 0) {
                        val exact = runCatching { NetEaseWikiClient.fetchArtist(context, pureId, null) }.getOrNull()
                        if (exact != null) combined.add(exact)
                    }
                    val searched = runCatching { NetEaseWikiClient.searchArtists(context, word, null) }.getOrNull()
                    if (searched != null) {
                        for (artist in searched) {
                            if (combined.none { it == artist }) combined.add(artist)
                        }
                    }
                    results = combined
                }
            } catch (ignored: Exception) {
            }
            val picked = linked
            val data = results
            post {
                if (seq != pickerSeq) return@post
                pickerSearching = false; pickerError = ""
                if (picked != null) {
                    pickerKeyword = ""
                    pickerResults = emptyList()
                    onLinkedPick(picked)
                } else {
                    pickerResults = data ?: emptyList()
                    pickerError = error
                }
            }
        }
    }

    fun loadStyleTags(force: Boolean = false) {
        if (styleTagsLoading || (styleTags.isNotEmpty() && !force)) {
            if (styleTags.isNotEmpty()) return
            return
        }
        styleTagsLoading = true
        styleTagsFailed = false
        notifyChanged()
        apiWork.execute {
            var loaded: List<AlbumDraft.Tag>? = null
            try {
                loaded = NetEaseWikiClient.fetchStyleTags(context, null)
            } catch (ignored: Exception) {
            }
            val data = loaded
            post {
                styleTagsLoading = false
                if (data.isNullOrEmpty()) {
                    styleTagsFailed = true
                } else {
                    styleTags = data
                }
            }
        }
    }

    fun toggleLanguage(language: String, checked: Boolean) {
        AlbumDraft.toggleLanguage(languages, language, checked)
        // 对齐原版 AlbumUploadView：仅影响后续新增曲目的默认语种，不覆盖已在列表中的曲目
        notifyChanged()
    }

    fun toggleTag(tag: AlbumDraft.Tag, checked: Boolean): Boolean {
        if (checked) {
            if (tags.contains(tag)) return true
            if (tags.size >= 3) {
                android.widget.Toast.makeText(context, R.string.au_tag_limit, android.widget.Toast.LENGTH_SHORT).show()
                return false
            }
            tags.add(tag)
        } else {
            tags.remove(tag)
        }
        // 对齐原版 AlbumUploadView：仅影响后续新增曲目的默认风格，不覆盖已在列表中的曲目
        notifyChanged()
        return true
    }

    // ------------------------------------------------------------------
    // 音频导入与上传
    // ------------------------------------------------------------------

    fun importAudio(uris: List<Uri>) {
        if (uris.isEmpty()) return
        val pendingNow = pendingImportTasks.incrementAndGet()
        importing = pendingNow > 0
        importedCount = 0
        setStatus(context.getString(R.string.au_importing, uris.size))
        importWork.execute {
            var added = 0
            try {
                for (uri in uris) {
                    val file = copyAudioToCache(uri) ?: continue
                    val song = buildSong(file)
                    post {
                        addSongInternal(song)
                    }
                    added++
                }
            } finally {
                val remain = pendingImportTasks.decrementAndGet().coerceAtLeast(0)
                val addedFinal = added
                post {
                    importing = remain > 0
                    importedCount = addedFinal
                    if (remain == 0) {
                        if (addedFinal == 0) {
                            setStatus(context.getString(R.string.au_pick_audio_failed))
                        } else {
                            setStatus(context.getString(R.string.au_submit_hint))
                        }
                    }
                }
            }
        }
    }

    /** 从目录树导入音频（原版「选择文件夹」入口）。 */
    fun importFolder(treeUri: Uri) {
        val pendingNow = pendingImportTasks.incrementAndGet()
        importing = pendingNow > 0
        importedCount = 0
        setStatus(context.getString(R.string.au_importing, 1))
        importWork.execute {
            var added = 0
            var failed = 0
            var empty = false
            try {
                val uris = ArrayList<Uri>()
                collectAudioFiles(treeUri, uris, 0)
                if (uris.isEmpty()) {
                    empty = true
                    return@execute
                }
                val copied = ArrayList<File>()
                for (uri in uris) {
                    val file = copyAudioToCache(uri)
                    if (file == null) {
                        failed++
                        continue
                    }
                    copied.add(file)
                }
                // 按音频内嵌曲号排序，导入下载目录时保持专辑原曲序
                val trackNos = HashMap<File, Int>(copied.size)
                for (f in copied) {
                    val r = AudioTagger.read(f)
                    trackNos[f] = if (r.trackNo > 0) r.trackNo else Int.MAX_VALUE
                }
                copied.sortWith(compareBy<File> { trackNos[it] ?: Int.MAX_VALUE }.thenBy { it.name.lowercase() })
                for (file in copied) {
                    val song = buildSong(file)
                    post { addSongInternal(song) }
                    added++
                }
            } finally {
                val remain = pendingImportTasks.decrementAndGet().coerceAtLeast(0)
                val addedFinal = added
                val failedCount = failed
                val wasEmpty = empty
                post {
                    importing = remain > 0
                    importedCount = addedFinal
                    if (remain == 0) {
                        if (wasEmpty) {
                            setStatus(context.getString(R.string.au_folder_empty))
                        } else {
                            val baseMsg = context.getString(R.string.au_folder_imported, addedFinal)
                            setStatus(
                                if (failedCount > 0) {
                                    baseMsg + " · " + context.getString(R.string.au_import_partial, failedCount)
                                } else {
                                    baseMsg
                                },
                            )
                        }
                    }
                }
            }
        }
    }

    private fun collectAudioFiles(treeUri: Uri, out: MutableList<Uri>, depth: Int) {
        if (depth > 8 || out.size >= 300) return
        val root = androidx.documentfile.provider.DocumentFile.fromTreeUri(context, treeUri) ?: return
        walkFolder(root, out, depth)
    }

    private fun walkFolder(dir: androidx.documentfile.provider.DocumentFile?, out: MutableList<Uri>, depth: Int) {
        if (dir == null || depth > 8 || out.size >= 300) return
        for (child in dir.listFiles()) {
            if (out.size >= 300) return
            if (child.isDirectory) {
                walkFolder(child, out, depth + 1)
            } else if (child.isFile) {
                val name = child.name.orEmpty().lowercase()
                if (AUDIO_EXTS.any { name.endsWith(it) }) out.add(child.uri)
            }
        }
    }

    /** 消费声云下载交接内容；返回是否有内容被接收。 */
    fun consumeTransferStash(): Boolean {
        if (!TransferStash.hasContent()) return false
        val tracks = TransferStash.tracks()
        val cover = TransferStash.cover()
        val url = TransferStash.sourceUrl()
        val stashAlbum = TransferStash.albumTitle()
        val stashRelease = TransferStash.releaseDate()
        val stashDesc = TransferStash.description()
        TransferStash.clear()
        val added = ArrayList<AlbumDraft.Song>()
        tracks.forEach { item ->
            val song = AlbumDraft.Song()
            song.file = item.file
            song.mime = guessMime(item.file.name)
            song.name = if (item.title.isEmpty()) {
                AlbumDraft.cleanSongName(stripExt(item.file.name))
            } else {
                item.title
            }
            song.nameEdited = item.title.isNotEmpty()
            song.artists.addAll(albumArtists)
            song.language = languages.firstOrNull().orEmpty()
            song.tags.addAll(tags)
            added.add(song)
        }
        if (added.isNotEmpty()) {
            songs = songs + added
            renumber()
            notifyChanged()
            added.forEach { song ->
                // 声云交接时专辑名、发行日期、资料来源与介绍均严格由下载页勾选控制，不从音频内嵌标签反向覆盖回填
                resolveSongName(song, allowMetadataPrefill = false)
                uploadSong(song)
            }
        }
        if (cover != null && cover.isFile) {
            applyCover(cover, cover)
        }
        var metaChanged = false
        if (url.isNotEmpty()) {
            source = url
            metaChanged = true
        }
        if (stashAlbum.isNotEmpty()) {
            albumName = stashAlbum
            metaChanged = true
        }
        if (stashRelease.isNotEmpty()) {
            val millis = DateInputParser.parseReleaseDateMillis(stashRelease)
            if (millis != null) {
                publishTime = millis
                metaChanged = true
            }
        }
        if (stashDesc.isNotEmpty()) {
            intro = stashDesc
            metaChanged = true
        }
        if (metaChanged) {
            notifyChanged()
        }
        val summaryLabel = if (tracks.isNotEmpty()) {
            tracks.firstOrNull()?.title.orEmpty()
        } else {
            buildList {
                if (cover != null) add(context.getString(R.string.sc_handoff_cover))
                if (url.isNotEmpty()) add(context.getString(R.string.sc_source_label))
                if (stashAlbum.isNotEmpty()) add(context.getString(R.string.sc_handoff_album_title))
                if (stashRelease.isNotEmpty()) add(context.getString(R.string.sc_handoff_release_date))
                if (stashDesc.isNotEmpty()) add(context.getString(R.string.au_notes))
            }.joinToString(" / ")
        }
        setStatus(
            context.getString(R.string.au_handoff_loaded, summaryLabel) +
                if (tracks.size > 1) context.getString(R.string.au_handoff_batch, tracks.size) else "",
        )
        return true
    }

    fun removeSong(song: AlbumDraft.Song) {
        song.uploadToken++
        song.pendingUpload = false
        activeUploadCancels.remove(song)?.set(true)
        songs = songs.filter { it !== song }
        renumber()
        notifyChanged()
    }

    /** 拖拽排序：与原版 `AlbumSongAdapter.move` 一致，移动后按碟序重排曲号。 */
    fun moveSong(from: Int, to: Int) {
        val list = songs.toMutableList()
        if (from == to || from !in list.indices || to !in list.indices) return
        val song = list.removeAt(from)
        list.add(to, song)
        songs = list
        renumber()
        notifyChanged()
    }

    // ------------------------------------------------------------------
    // 曲目编辑
    // ------------------------------------------------------------------

    var songArtistResults: List<AlbumDraft.Artist> = emptyList()
        private set
    var songArtistSearching = false
        private set
    private var songSearchSeq = 0

    /** 曲目编辑弹窗内的「添加艺人」搜索，与目标艺人搜索互不干扰。 */
    fun searchSongArtists(keyword: String) {
        val word = keyword.trim()
        if (word.isEmpty()) {
            songArtistResults = emptyList()
            notifyChanged()
            return
        }
        val seq = ++songSearchSeq
        songArtistSearching = true
        notifyChanged()
        apiWork.execute {
            var result: List<AlbumDraft.Artist>? = null
            try {
                result = NetEaseWikiClient.searchArtists(context, word, null)
            } catch (ignored: Exception) {
            }
            val data = result
            post {
                if (seq != songSearchSeq) return@post
                songArtistSearching = false
                songArtistResults = data ?: emptyList()
            }
        }
    }

    fun clearSongArtistResults() {
        songSearchSeq++
        songArtistResults = emptyList()
        songArtistSearching = false
        notifyChanged()
    }

    /** 保存曲目编辑结果（名称 / 副标题 / 译名 / 碟序 / 曲序 / 艺人 / 语种 / 曲风），同一事务原子提交。 */
    fun updateSong(
        song: AlbumDraft.Song,
        name: String,
        subtitle: String,
        transName: String,
        disc: Int,
        track: Int,
        artists: List<AlbumDraft.Artist>,
        removed: List<AlbumDraft.Artist>,
        language: Set<String>,
        tags: List<AlbumDraft.Tag>,
    ) {
        val oldDisc = maxOf(1, song.disc)
        val oldTrack = maxOf(1, song.track)
        song.name = name.trim()
        song.nameEdited = true
        song.subtitle = subtitle.trim()
        song.transName = transName.trim()
        song.artists.clear()
        song.artists.addAll(artists)
        song.removedArtists.clear()
        song.removedArtists.addAll(removed)
        song.language = language.joinToString(",")
        song.tags.clear()
        song.tags.addAll(tags)
        val targetDisc = disc.coerceIn(1, 9)
        val targetTrack = track.coerceIn(1, 99)
        if (targetDisc != oldDisc) {
            moveSongToDisc(song, targetDisc)
        }
        if (targetTrack != oldTrack || targetDisc != oldDisc) {
            moveSongToTrack(song, targetTrack)
            return
        }
        notifyChanged()
    }

    /** 改碟序：把歌曲放到目标碟末尾。 */
    fun moveSongToDisc(song: AlbumDraft.Song, disc: Int) {
        val list = songs.toMutableList()
        list.remove(song)
        song.disc = disc
        var insert = list.size
        list.forEachIndexed { index, item ->
            if (item.disc == disc) insert = index + 1
        }
        list.add(insert.coerceAtMost(list.size), song)
        songs = list
        renumber()
        notifyChanged()
    }

    /** 改曲序：把歌曲移动到同碟内的目标位置。 */
    fun moveSongToTrack(song: AlbumDraft.Song, targetTrack: Int) {
        val list = songs.toMutableList()
        list.remove(song)
        val discIndexes = list.indices.filter { list[it].disc == song.disc }
        val position = when {
            targetTrack <= discIndexes.size -> discIndexes[(targetTrack - 1).coerceAtLeast(0)]
            discIndexes.isNotEmpty() -> discIndexes.last() + 1
            else -> list.size
        }
        list.add(position.coerceAtMost(list.size), song)
        songs = list
        renumber()
        notifyChanged()
    }

    fun retrySongUpload(song: AlbumDraft.Song) {
        if (song.uploading()) return
        uploadSong(song)
    }

    /** 记录用户点击「换音频」的曲目；选择器返回后由 [replaceAudioForPending] 消费。 */
    private var pendingReplace: AlbumDraft.Song? = null

    fun markReplaceTarget(song: AlbumDraft.Song) {
        pendingReplace = song
    }

    fun replaceAudioForPending(uri: Uri) {
        val song = pendingReplace ?: return
        pendingReplace = null
        replaceSongAudio(song, uri)
    }

    fun replaceSongAudio(song: AlbumDraft.Song, uri: Uri) {
        activeUploadCancels.remove(song)?.set(true)
        importWork.execute {
            val file = copyAudioToCache(uri)
            if (file == null) {
                post { setStatus(context.getString(R.string.au_pick_audio_failed)) }
                return@execute
            }
            post {
                song.file = file
                song.mime = guessMime(file.name)
                song.name = AlbumDraft.cleanSongName(stripExt(file.name))
                song.nameEdited = false
                song.nosFile = null
                song.uploadError = ""
                resolveSongName(song, allowMetadataPrefill = true)
                uploadSong(song)
            }
        }
    }

    private fun buildSong(file: File): AlbumDraft.Song {
        val song = AlbumDraft.Song()
        song.file = file
        song.mime = guessMime(file.name)
        song.name = AlbumDraft.cleanSongName(stripExt(file.name))
        song.artists.addAll(albumArtists)
        song.language = languages.firstOrNull().orEmpty()
        song.tags.addAll(tags)
        return song
    }

    private fun addSongInternal(song: AlbumDraft.Song) {
        songs = songs + song
        renumber()
        notifyChanged()
        resolveSongName(song)
        uploadSong(song)
    }

    private fun prefillAlbumMetadataIfEmpty(
        metaAlbum: String,
        metaReleaseDate: String,
        metaSourceUrl: String,
    ) {
        var changed = false
        if (metaAlbum.isNotBlank() && albumName.isBlank()) {
            albumName = metaAlbum.trim()
            changed = true
        }
        if (publishTime == null && metaReleaseDate.isNotBlank()) {
            val millis = DateInputParser.parseReleaseDateMillis(metaReleaseDate)
            if (millis != null) {
                publishTime = millis
                changed = true
            }
        }
        if (metaSourceUrl.isNotBlank() && source.isBlank()) {
            source = metaSourceUrl.trim()
            changed = true
        }
        if (changed) {
            notifyChanged()
        }
    }

    private fun resolveSongName(song: AlbumDraft.Song, allowMetadataPrefill: Boolean = true) {
        val file = song.file ?: return
        metaWork.execute {
            val meta = AudioTagger.read(file)
            val indexed = SoundCloudDownloadIndex.get(context).findByFile(file)
            val rawTitle = meta.title.ifBlank { indexed?.title.orEmpty() }
            val cleaned = AlbumDraft.cleanSongName(rawTitle)
            val metaAlbum = if (allowMetadataPrefill) {
                meta.album.ifBlank { indexed?.album.orEmpty() }
            } else {
                ""
            }
            val metaRelease = if (allowMetadataPrefill) {
                meta.releaseDate.ifBlank {
                    indexed?.releaseDate.orEmpty().ifBlank { meta.year }
                }
            } else {
                ""
            }
            val metaSource = if (allowMetadataPrefill) {
                meta.setUrl.ifBlank {
                    meta.sourceUrl.ifBlank {
                        indexed?.setUrl.orEmpty().ifBlank { indexed?.trackUrl.orEmpty() }
                    }
                }
            } else {
                ""
            }
            post {
                if (!song.nameEdited && cleaned.isNotEmpty() && cleaned != song.name) {
                    song.name = cleaned
                    notifyChanged()
                }
                if (allowMetadataPrefill) {
                    prefillAlbumMetadataIfEmpty(metaAlbum, metaRelease, metaSource)
                }
            }
        }
    }

    private fun uploadSong(song: AlbumDraft.Song) {
        android.util.Log.i("AlbumUploadState", "uploadSong enter file=${song.file?.name} stage=${song.uploadStage}")
        if (song.file == null) return
        activeUploadCancels.remove(song)?.set(true)
        val cancelFlag = AtomicBoolean(false)
        activeUploadCancels[song] = cancelFlag
        val token = ++song.uploadToken
        song.uploadStage = AlbumDraft.STAGE_QUEUED
        song.uploadPercent = 0
        song.uploadError = ""
        notifyChanged()
        uploadWork.execute {
            val file = song.file
            android.util.Log.i("AlbumUploadState", "upload task start token=$token current=${song.uploadToken} file=${file?.name}")
            if (file == null || token != song.uploadToken || cancelFlag.get()) {
                activeUploadCancels.remove(song, cancelFlag)
                return@execute
            }
            post {
                if (token == song.uploadToken) {
                    song.uploadStage = AlbumDraft.STAGE_PREPARING
                }
            }
            try {
                val nos = NosUploader.uploadAudio(context, file, song.mime, { percent ->
                    post {
                        if (token != song.uploadToken) return@post
                        song.uploadStage = AlbumDraft.STAGE_UPLOADING
                        song.uploadPercent = percent
                    }
                }, cancelFlag)
                post {
                    if (token == song.uploadToken) {
                        song.nosFile = nos
                        song.uploadStage = AlbumDraft.STAGE_IDLE
                        song.uploadPercent = 100
                        song.uploadError = ""
                        android.util.Log.i("AlbumUploadState", "upload done ${song.name}")
                    }
                }
            } catch (e: Exception) {
                if (!cancelFlag.get()) {
                    android.util.Log.w("AlbumUploadState", "upload failed: ${e.message}", e)
                }
                post {
                    if (token == song.uploadToken && !cancelFlag.get()) {
                        song.uploadStage = AlbumDraft.STAGE_IDLE
                        song.uploadError = messageOf(e)
                    }
                }
            } finally {
                activeUploadCancels.remove(song, cancelFlag)
            }
        }
    }

    // ------------------------------------------------------------------
    // 封面
    // ------------------------------------------------------------------

    /** 已复制到缓存的原图，等待裁剪页返回。 */
    var pendingRawCover: File? = null
        private set

    /** 把选中的图片复制到缓存，供裁剪页使用；返回是否成功。 */
    fun prepareCoverSource(uri: Uri): Boolean {
        val ext = if (uri.lastPathSegment.orEmpty().lowercase().endsWith(".png")) ".png" else ".jpg"
        val file = copyToCache(uri, "upload-cover", ext) ?: return false
        pendingRawCover = file
        return true
    }

    /** 接收裁剪结果；square 为空时自动从原图居中裁 1:1。 */
    fun applyCover(raw: File?, square: File?) {
        var squareFile = square
        val current = squareFile
        if (raw != null && (current == null || current.absolutePath == raw.absolutePath)) {
            squareFile = makeSquare(raw) ?: current
        }
        coverRawFile = raw
        coverSquareFile = squareFile
        coverRawNos = null
        coverNos = null
        coverError = ""
        coverUploading = squareFile != null
        coverPercent = 0
        coverVersion++
        if (squareFile == null) {
            notifyChanged()
            return
        }
        val token = ++coverToken
        notifyChanged()
        uploadCoverFiles(raw, squareFile, token)
    }

    /** 封面上传失败时直接重试已裁剪的 1:1 封面与原图，无需用户重新选图裁剪。 */
    fun retryCoverUpload() {
        val squareFile = coverSquareFile
        if (coverUploading || squareFile == null || !squareFile.isFile) return
        coverRawNos = null
        coverNos = null
        coverError = ""
        coverUploading = true
        coverPercent = 0
        val token = ++coverToken
        notifyChanged()
        uploadCoverFiles(coverRawFile, squareFile, token)
    }

    /** 与原版 `AlbumUploadView.uploadCover()` 一致：同时上传原图与 1:1 裁剪图，分两段汇报 0..50% / 50..100%。 */
    private fun uploadCoverFiles(rawFile: File?, squareFile: File, token: Int) {
        coverWork.execute {
            try {
                val uploadRawSeparately = rawFile != null &&
                    rawFile.isFile &&
                    rawFile.absolutePath != squareFile.absolutePath
                val rawNos = if (uploadRawSeparately) {
                    val rawMime = if (rawFile.name.lowercase().endsWith(".png")) "image/png" else "image/jpeg"
                    NosUploader.uploadImage(context, rawFile, rawMime) { percent ->
                        post {
                            if (token == coverToken) {
                                coverUploading = true
                                coverPercent = (percent.coerceIn(0, 100) / 2)
                            }
                        }
                    }
                } else {
                    null
                }
                val squareNos = NosUploader.uploadImage(context, squareFile, "image/jpeg") { percent ->
                    post {
                        if (token == coverToken) {
                            coverUploading = true
                            val clamped = percent.coerceIn(0, 100)
                            coverPercent = if (uploadRawSeparately) 50 + clamped / 2 else clamped
                        }
                    }
                }
                post {
                    if (token != coverToken) return@post
                    coverRawNos = rawNos ?: squareNos
                    coverNos = squareNos
                    coverUploading = false
                    coverPercent = 100
                    coverError = ""
                }
            } catch (e: Exception) {
                post {
                    if (token != coverToken) return@post
                    coverUploading = false
                    coverError = messageOf(e)
                }
            }
        }
    }

    // ------------------------------------------------------------------
    // 提交
    // ------------------------------------------------------------------

    /** 校验；返回错误文案，null 表示可以提交。失败时记录字段标识供页面高亮。 */
    fun validate(): String? {
        invalidField = ""
        return checkFields()
    }

    /** 记录出错字段并返回提示文案。 */
    private fun fail(field: String, message: String): String {
        invalidField = field
        return message
    }

    private fun checkFields(): String? {
        if (targetArtist == null) {
            return fail(FIELD_TARGET, context.getString(R.string.au_err_target_artist))
        }
        if (albumName.isBlank()) {
            return fail(FIELD_ALBUM_NAME, context.getString(R.string.au_err_album_name))
        }
        if (albumArtists.isEmpty()) return context.getString(R.string.au_err_album_artist)
        if (company.isBlank()) {
            return fail(FIELD_COMPANY, context.getString(R.string.au_err_company))
        }
        if (publishTime == null) {
            return fail(FIELD_PUBLISH, context.getString(R.string.au_err_publish))
        }
        if (languages.isEmpty()) return context.getString(R.string.au_err_language)
        if (albumType.isBlank()) return context.getString(R.string.au_err_type)
        if (songs.isEmpty()) return context.getString(R.string.au_err_songs)
        if (tags.size > 3) return context.getString(R.string.au_err_tags)
        if (source.isBlank()) {
            return fail(FIELD_SOURCE, context.getString(R.string.au_err_source))
        }
        for (song in songs) {
            if (song.uploading()) return context.getString(R.string.au_err_audio_uploading)
            val uploadError = song.uploadError.orEmpty()
            if (uploadError.isNotEmpty()) {
                return context.getString(R.string.au_err_audio_failed, uploadError)
            }
            if (!song.uploaded() || song.name.isBlank() || song.artists.isEmpty() || song.language.isBlank()) {
                return context.getString(R.string.au_err_song_fields)
            }
        }
        if (coverUploading || (coverSquareFile != null && coverNos == null)) {
            return if (coverError.isEmpty()) {
                context.getString(R.string.au_err_cover_uploading)
            } else {
                context.getString(R.string.au_err_cover_failed, coverError)
            }
        }
        if (!agreement) return context.getString(R.string.au_err_agreement)
        if (!WikiPrefs.hasCookie(context)) return context.getString(R.string.au_err_not_login)
        return null
    }

    /** 提交；返回是否成功发起（校验失败会写入 status）。 */
    fun submit(): Boolean {
        if (submitting) return false
        val error = validate()
        if (error != null) {
            setStatus(error)
            return false
        }
        val artist = targetArtist ?: return false
        val albumNameValue = albumName
        val subtitleValue = subtitle
        val transValue = transName
        val companyValue = company
        val languageValue = languages.joinToString(",")
        val tagSnapshot = ArrayList(tags)
        val sourceValue = source
        val introValue = intro
        val publishValue = publishTime ?: 0L
        val songSnapshot = ArrayList(songs)
        val artistsSnapshot = ArrayList(albumArtists)
        val rawNos = coverRawNos ?: coverNos
        val squareNos = coverNos
        submitting = true
        setStatus(context.getString(R.string.au_submitting))
        apiWork.execute {
            try {
                val vo = AlbumDraft.toAlbumVo(
                    albumNameValue, subtitleValue, albumType, transValue,
                    artistsSnapshot, companyValue, publishValue, languageValue,
                    tagSnapshot, introValue, songSnapshot, sourceValue, "", rawNos, squareNos,
                )
                NetEaseWikiClient.submitAlbum(context, artist.id, vo, null)
                post {
                    submitting = false
                    WikiPrefs.rememberCompany(context, companyValue)
                    setStatus(context.getString(R.string.au_submit_ok))
                    showBanner(
                        true,
                        context.getString(R.string.au_audit_ok_title),
                        context.getString(R.string.au_audit_ok_desc),
                    )
                    clearFormAfterSuccess(artist, artistsSnapshot)
                }
            } catch (e: Exception) {
                post {
                    submitting = false
                    setStatus(context.getString(R.string.au_submit_failed, messageOf(e)))
                    showBanner(
                        false,
                        context.getString(R.string.au_audit_fail_title),
                        messageOf(e),
                    )
                }
            }
        }
        return true
    }

    /** 提交成功后清空表单：对齐原版 `clearFormAfterSuccess`，把已提交艺人恢复为「可重新添加」候选并彻底清空封面。 */
    private fun clearFormAfterSuccess(
        submittedTarget: AlbumDraft.Artist,
        submittedAlbumArtists: List<AlbumDraft.Artist>,
    ) {
        var nextRemoved = removedAlbumArtists
        submittedAlbumArtists.forEach { artist ->
            if (artist.name.isNotEmpty() && nextRemoved.none { it == artist }) {
                nextRemoved = listOf(artist) + nextRemoved
            }
        }
        removedAlbumArtists = nextRemoved
        if (submittedTarget.id > 0 && submittedTarget.name.isNotEmpty()) {
            targetSuggestions = listOf(submittedTarget) + targetSuggestions.filter { it != submittedTarget }
        }
        targetArtist = null
        albumArtists = emptyList()
        searchSeq++
        artistResults = emptyList()
        artistSearching = false
        artistSearched = false

        albumName = ""
        subtitle = ""
        transName = ""
        company = ""
        source = ""
        intro = ""
        albumType = AlbumDraft.ALBUM_TYPES[0]
        publishTime = null
        languages.clear()
        tags.clear()
        agreement = false
        songs.forEach { song ->
            song.uploadToken++
            song.pendingUpload = false
            activeUploadCancels.remove(song)?.set(true)
            deleteCachedCopy(song.file)
        }
        songs = emptyList()

        coverToken++
        deleteCachedCopy(coverRawFile)
        if (coverSquareFile != coverRawFile) {
            deleteCachedCopy(coverSquareFile)
        }
        pendingRawCover = null
        coverRawFile = null
        coverSquareFile = null
        coverRawNos = null
        coverNos = null
        coverError = ""
        coverUploading = false
        coverPercent = 0
        coverVersion++
        invalidField = ""
        submitResetToken++
        UiSwitchDraftStore.clear(context)
        refreshUploadAggregate()
        notifyChanged()
    }

    private fun deleteCachedCopy(file: File?) {
        if (file == null || !file.isFile) return
        val cacheRoot = runCatching { context.cacheDir.canonicalPath }.getOrNull() ?: return
        val filePath = runCatching { file.canonicalPath }.getOrNull() ?: return
        if (filePath.startsWith(cacheRoot)) {
            file.delete()
        }
    }

    fun cancel() {
        searchSeq++
        coverToken++
        listener = null
        activeUploadCancels.values.forEach { it.set(true) }
        activeUploadCancels.clear()
        apiWork.shutdownNow()
        coverWork.shutdownNow()
        importWork.shutdownNow()
        uploadWork.shutdownNow()
        metaWork.shutdownNow()
    }

    // ------------------------------------------------------------------
    // 工具
    // ------------------------------------------------------------------

    private fun post(block: () -> Unit) {
        main.post {
            block()
            notifyChanged()
        }
    }

    private fun notifyChanged() {
        refreshUploadAggregate()
        listener?.invoke()
    }

    /**
     * 聚合所有在途任务（封面 + 曲目）的平均进度，语义与原版
     * `beginUploadTask / updateUploadProgress / endUploadTask` 的 `uploadPercents` 一致：
     * 每个任务一份百分比，全部结束后显示 0 并隐藏进度条。
     */
    private fun refreshUploadAggregate() {
        var sum = 0
        var count = 0
        if (coverUploading) {
            sum += coverPercent
            count++
        }
        songs.forEach { song ->
            when (song.uploadStage) {
                AlbumDraft.STAGE_QUEUED, AlbumDraft.STAGE_PREPARING -> count++
                AlbumDraft.STAGE_UPLOADING -> {
                    sum += song.uploadPercent.coerceIn(0, 100)
                    count++
                }
            }
        }
        uploadActive = count > 0
        uploadPercent = if (count == 0) 0 else sum / count
    }

    private fun setStatus(text: String) {
        status = text
        notifyChanged()
    }

    private fun renumber() {
        val counters = IntArray(32)
        songs.forEach { song ->
            val disc = song.disc.coerceIn(1, 31)
            song.disc = disc
            counters[disc]++
            song.track = counters[disc]
        }
    }

    private fun readAudioTitle(file: File): String {
        val meta = AudioTagger.read(file)
        if (meta.title.isNotBlank()) return meta.title.trim()
        return SoundCloudDownloadIndex.get(context).findByFile(file)?.title?.trim().orEmpty()
    }

    private fun copyAudioToCache(uri: Uri): File? {
        var ext = ".m4a"
        val name = uri.lastPathSegment.orEmpty().lowercase()
        AUDIO_EXTS.firstOrNull { name.endsWith(it) }?.let { ext = it }
        return copyToCache(uri, "upload-audio", ext)
    }

    private fun copyToCache(uri: Uri, dirName: String, ext: String): File? {
        val resolver = context.contentResolver
        val dir = File(context.cacheDir, dirName)
        if (!dir.isDirectory && !dir.mkdirs()) return null
        // 与原版一致：保留原始文件名（歌名兜底依赖它），重名时加序号而不是时间戳
        var name = displayName(uri)
        if (name.isEmpty()) name = "file-${System.currentTimeMillis()}"
        if (!name.contains('.')) name = "$name$ext"
        val out = AlbumUploadView.createUniqueFile(dir, name) ?: return null
        return try {
            val stream = resolver.openInputStream(uri)
            if (stream == null) {
                out.delete()
                return null
            }
            stream.use { input ->
                FileOutputStream(out).use { output -> input.copyTo(output) }
            }
            out
        } catch (e: Exception) {
            out.delete()
            null
        }
    }

    private fun displayName(uri: Uri): String {
        return try {
            context.contentResolver
                .query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)
                ?.use { cursor -> if (cursor.moveToFirst()) cursor.getString(0).orEmpty() else "" }
                .orEmpty()
                .ifEmpty { uri.lastPathSegment.orEmpty() }
        } catch (e: Exception) {
            uri.lastPathSegment.orEmpty()
        }
    }

    /** 把任意封面裁成 1:1（与原件同尺寸上限 2048）。 */
    private fun makeSquare(raw: File): File? {
        return try {
            val bounds = android.graphics.BitmapFactory.Options()
            bounds.inJustDecodeBounds = true
            android.graphics.BitmapFactory.decodeFile(raw.absolutePath, bounds)
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
            var sample = 1
            val edge = minOf(bounds.outWidth, bounds.outHeight)
            while (edge / sample > 2048) sample *= 2
            val options = android.graphics.BitmapFactory.Options()
            options.inSampleSize = sample
            val bitmap = android.graphics.BitmapFactory.decodeFile(raw.absolutePath, options) ?: return null
            val size = minOf(bitmap.width, bitmap.height)
            val left = (bitmap.width - size) / 2
            val top = (bitmap.height - size) / 2
            val square = android.graphics.Bitmap.createBitmap(bitmap, left, top, size, size)
            if (square !== bitmap) bitmap.recycle()
            val out = File(context.cacheDir, "cover-square-${System.currentTimeMillis()}.jpg")
            FileOutputStream(out).use { fos ->
                square.compress(android.graphics.Bitmap.CompressFormat.JPEG, 92, fos)
            }
            square.recycle()
            out
        } catch (e: Exception) {
            null
        }
    }

    private fun guessMime(name: String): String {
        val lower = name.lowercase()
        return when {
            lower.endsWith(".mp3") -> "audio/mpeg"
            lower.endsWith(".m4a") || lower.endsWith(".aac") -> "audio/mp4"
            lower.endsWith(".wav") -> "audio/wav"
            lower.endsWith(".flac") -> "audio/flac"
            lower.endsWith(".ape") -> "audio/ape"
            lower.endsWith(".ogg") -> "audio/ogg"
            lower.endsWith(".opus") -> "audio/opus"
            else -> "audio/mp4"
        }
    }

    private fun stripExt(name: String): String {
        val dot = name.lastIndexOf('.')
        return if (dot > 0) name.substring(0, dot) else name
    }

    private fun messageOf(e: Exception): String {
        val message = e.message
        return if (message.isNullOrEmpty()) e.javaClass.simpleName else message
    }

    // ------------------------------------------------------------------
    // 跨 UI 切换草稿快照与安全恢复（F-06）
    // ------------------------------------------------------------------

    fun hasActiveUpload(): Boolean {
        return submitting || coverUploading || activeUploadCancels.isNotEmpty() || songs.any { it.uploading() }
    }

    fun hasUnsavedDraft(): Boolean = captureDraft().hasContent()

    fun captureDraft(): UiSwitchDraftStore.AlbumFormDraft {
        val d = UiSwitchDraftStore.AlbumFormDraft()
        d.targetArtist = targetArtist
        d.albumArtists.addAll(albumArtists)
        d.removedAlbumArtists.addAll(removedAlbumArtists)
        d.targetSuggestions.addAll(targetSuggestions)
        d.albumName = albumName.trim()
        d.subtitle = subtitle.trim()
        d.transName = transName.trim()
        d.albumType = albumType.ifBlank { AlbumDraft.ALBUM_TYPES[0] }
        d.company = company.trim()
        d.publishTime = publishTime
        d.languages.addAll(languages)
        d.tags.addAll(tags)
        d.source = source.trim()
        d.intro = intro.trim()
        d.agreement = agreement
        d.coverRawPath = coverRawFile?.absolutePath.orEmpty()
        d.coverSquarePath = coverSquareFile?.absolutePath.orEmpty()
        d.coverRawNos = coverRawNos
        d.coverSquareNos = coverNos
        for (s in songs) {
            val sd = UiSwitchDraftStore.SongDraft()
            sd.name = s.name.orEmpty()
            sd.subtitle = s.subtitle.orEmpty()
            sd.transName = s.transName.orEmpty()
            sd.nameEdited = s.nameEdited
            sd.disc = s.disc
            sd.track = s.track
            sd.filePath = s.file?.absolutePath.orEmpty()
            sd.mime = s.mime.orEmpty().ifEmpty { "audio/mp4" }
            sd.artists.addAll(s.artists)
            sd.removedArtists.addAll(s.removedArtists)
            sd.language = s.language.orEmpty()
            sd.tags.addAll(s.tags)
            sd.nosFile = s.nosFile
            sd.uploadError = s.uploadError.orEmpty()
            d.songs.add(sd)
        }
        return d
    }

    fun restoreDraft(
        d: UiSwitchDraftStore.AlbumFormDraft?,
        stats: UiSwitchDraftStore.RestoreStats,
    ): Boolean {
        if (d == null || !d.hasContent()) return false
        activeUploadCancels.values.forEach { it.set(true) }
        activeUploadCancels.clear()
        targetArtist = d.targetArtist
        albumArtists = ArrayList(d.albumArtists)
        removedAlbumArtists = ArrayList(d.removedAlbumArtists)
        targetSuggestions = ArrayList(d.targetSuggestions)
        albumName = d.albumName
        subtitle = d.subtitle
        transName = d.transName
        albumType = d.albumType.ifBlank { AlbumDraft.ALBUM_TYPES[0] }
        company = d.company
        publishTime = d.publishTime
        languages.clear()
        languages.addAll(d.languages)
        tags.clear()
        tags.addAll(d.tags)
        source = d.source
        intro = d.intro
        agreement = d.agreement

        coverToken++
        coverUploading = false
        coverRawNos = d.coverRawNos
        coverNos = d.coverSquareNos
        val raw = d.coverRawPath.takeIf { it.isNotEmpty() }?.let { File(it) }
        val sq = d.coverSquarePath.takeIf { it.isNotEmpty() }?.let { File(it) }
        val rawExists = raw != null && raw.isFile
        val sqExists = sq != null && sq.isFile
        coverRawFile = if (rawExists) raw else null
        coverSquareFile = if (sqExists) sq else null
        val hadCoverPath = d.coverRawPath.isNotEmpty() || d.coverSquarePath.isNotEmpty()
        coverError = when {
            coverNos != null -> ""
            hadCoverPath && !rawExists && !sqExists -> {
                stats.missingAlbumCovers++
                context.getString(R.string.ui_switch_draft_missing_cover)
            }
            rawExists || sqExists -> context.getString(R.string.ui_switch_draft_cover_reupload)
            else -> ""
        }
        coverVersion++

        val restoredSongs = ArrayList<AlbumDraft.Song>(d.songs.size)
        for (sd in d.songs) {
            val s = AlbumDraft.Song()
            s.name = sd.name
            s.subtitle = sd.subtitle
            s.transName = sd.transName
            s.nameEdited = sd.nameEdited
            s.disc = maxOf(1, sd.disc)
            s.track = sd.track
            s.mime = sd.mime
            s.artists.addAll(sd.artists)
            s.removedArtists.addAll(sd.removedArtists)
            s.language = sd.language
            s.tags.addAll(sd.tags)
            s.nosFile = sd.nosFile
            s.uploadStage = AlbumDraft.STAGE_IDLE
            val f = sd.filePath.takeIf { it.isNotEmpty() }?.let { File(it) }
            if (f != null && f.isFile) {
                s.file = f
                s.uploadError = if (s.nosFile == null) {
                    sd.uploadError.ifEmpty {
                        context.getString(R.string.ui_switch_draft_interrupted_upload)
                    }
                } else {
                    null
                }
            } else {
                s.file = null
                if (s.nosFile == null) {
                    stats.missingAlbumAudios++
                    s.uploadError = context.getString(R.string.ui_switch_draft_missing_audio)
                } else {
                    s.uploadError = null
                }
            }
            restoredSongs.add(s)
        }
        songs = restoredSongs
        submitting = false
        refreshUploadAggregate()
        notifyChanged()
        stats.albumRestored = true
        return true
    }

    fun discardLocalDraft() {
        activeUploadCancels.values.forEach { it.set(true) }
        activeUploadCancels.clear()
        targetArtist = null
        albumArtists = emptyList()
        removedAlbumArtists = emptyList()
        targetSuggestions = emptyList()
        albumName = ""
        subtitle = ""
        transName = ""
        albumType = AlbumDraft.ALBUM_TYPES[0]
        company = ""
        publishTime = null
        languages.clear()
        tags.clear()
        source = ""
        intro = ""
        agreement = false
        coverToken++
        coverRawFile = null
        coverSquareFile = null
        coverRawNos = null
        coverNos = null
        coverUploading = false
        coverError = ""
        coverVersion++
        songs = emptyList()
        submitting = false
        refreshUploadAggregate()
        notifyChanged()
    }
}
