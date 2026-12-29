package com.auramusic.wiki.classic

import android.content.Context
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import androidx.annotation.VisibleForTesting
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.util.concurrent.Executors

/**
 * 歌曲百科查询状态机。
 *
 * 业务全部复用原版：输入归一化 [WikiIdParser]、请求 [WikiClient]、历史 [QueryHistoryStore]，
 * 原版 `WikiQueryView` 与 COUI 页共用同一套数据来源与错误文案映射。
 */
@Stable
class WikiQueryStateHolder @VisibleForTesting constructor(
    private var historyBackend: HistoryBackend? = null,
) {

    constructor() : this(null)

    fun interface NetworkFallback {
        fun fetch(input: String)
    }

    interface HistoryBackend {
        fun load(): List<QueryHistory.Entry>
        fun last(): QueryHistory.Entry?
        fun push(entry: QueryHistory.Entry)
        fun isActiveCleared(): Boolean
        fun setActiveCleared(cleared: Boolean)
    }

    data class SavedSnapshot(
        val input: String,
        val lastInput: String,
        val songId: Long,
        val json: String,
        val errorText: String?,
    )

    private class StoreBackend(private val store: QueryHistoryStore) : HistoryBackend {
        override fun load(): List<QueryHistory.Entry> = store.load()
        override fun last(): QueryHistory.Entry? = store.last()
        override fun push(entry: QueryHistory.Entry) = store.push(entry)
        override fun isActiveCleared(): Boolean = store.isActiveCleared()
        override fun setActiveCleared(cleared: Boolean) = store.setActiveCleared(cleared)
    }

    /** 输入框内容 */
    var query by mutableStateOf("")

    /** 当前结果；null 表示尚无内容 */
    var wiki by mutableStateOf<SongWiki?>(null)

    /** 当前展示的歌曲 ID（打开网页用） */
    var songId by mutableLongStateOf(-1L)
        private set

    /** 当前正在查询的歌曲 ID（供加载中文案准确显示，避免输入未同步时显示 -1） */
    var pendingSongId by mutableLongStateOf(-1L)
        private set

    var loading by mutableStateOf(false)
        private set

    /** 已本地化的错误文案（HTTP 类已格式化状态码） */
    var errorText by mutableStateOf<String?>(null)
        private set

    /** 查询历史（最近优先，最多 20 条） */
    var history by mutableStateOf<List<QueryHistory.Entry>>(emptyList())
        private set

    private var lastInput = ""
    private var generation = 0
    private var inflight: Http.CancelToken? = null
    private var initialRestoreHandled = false

    private val executor = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "coui-wiki-query").apply { isDaemon = true }
    }
    private val main = Handler(Looper.getMainLooper())

    private var appContext: Context? = null
    init {
        if (historyBackend != null) {
            history = historyBackend?.load().orEmpty()
        }
    }

    fun attach(context: Context) {
        if (historyBackend != null) return
        val app = context.applicationContext
        appContext = app
        val store = QueryHistoryStore(app)
        historyBackend = StoreBackend(store)
        history = store.load()
    }

    /** 冷启动自动恢复上次有效查询（F-02，与原版 WikiQueryView.restoreLastQuery 对齐）。 */
    fun restoreLastQuery(context: Context): Boolean {
        attach(context)
        return restoreLastQueryWithFallback { fallbackInput -> submit(context, fallbackInput) }
    }

    @VisibleForTesting
    fun restoreLastQueryWithFallback(onNetworkFallback: NetworkFallback): Boolean {
        if (initialRestoreHandled) return false
        initialRestoreHandled = true
        val backend = historyBackend ?: return false
        history = backend.load()
        if (wiki != null || loading || errorText != null) return false
        if (backend.isActiveCleared()) return false
        val last = backend.last() ?: return false
        val title = last.displayTitle()
        if (!last.json.isNullOrBlank()) {
            try {
                val cached = SongWiki.fromJson(last.json)
                wiki = cached
                songId = if (cached.songId > 0L) cached.songId else last.id
                pendingSongId = songId
                query = title
                lastInput = title
                errorText = null
                return true
            } catch (_: WikiException) {
                // 缓存 JSON 损坏时回退重新查询
            }
        }
        val target = if (last.id > 0L) last.id.toString() else title
        if (target.isEmpty()) return false
        query = title
        lastInput = title
        onNetworkFallback.fetch(target)
        return true
    }

    fun saveState(out: Bundle?) {
        if (out == null) return
        val snap = captureSnapshot()
        out.putString(KEY_INPUT, snap.input)
        out.putString(KEY_LAST_INPUT, snap.lastInput)
        out.putLong(KEY_SONG_ID, snap.songId)
        out.putString(KEY_JSON, snap.json)
        if (snap.errorText != null) {
            out.putString(KEY_ERROR, snap.errorText)
        } else {
            out.remove(KEY_ERROR)
        }
    }

    fun restoreState(context: Context, saved: Bundle?): Boolean {
        attach(context)
        if (saved == null) return false
        val snap = SavedSnapshot(
            input = saved.getString(KEY_INPUT, ""),
            lastInput = saved.getString(KEY_LAST_INPUT, ""),
            songId = saved.getLong(KEY_SONG_ID, -1L),
            json = saved.getString(KEY_JSON, ""),
            errorText = saved.getString(KEY_ERROR),
        )
        return restoreSnapshot(snap)
    }

    @VisibleForTesting
    fun captureSnapshot(): SavedSnapshot = SavedSnapshot(
        input = query,
        lastInput = lastInput,
        songId = songId,
        json = wiki?.rawJson.orEmpty(),
        errorText = errorText,
    )

    @VisibleForTesting
    fun restoreSnapshot(snap: SavedSnapshot?): Boolean {
        if (snap == null) return false
        initialRestoreHandled = true
        query = snap.input
        lastInput = snap.lastInput.ifEmpty { snap.input.trim() }
        errorText = snap.errorText
        if (snap.json.isNotEmpty()) {
            try {
                val parsed = SongWiki.fromJson(snap.json)
                wiki = parsed
                songId = if (snap.songId > 0L) snap.songId else parsed.songId
                pendingSongId = songId
                return true
            } catch (_: WikiException) {
                wiki = null
            }
        }
        return query.isNotEmpty() || errorText != null
    }

    @VisibleForTesting
    fun applyFetchFailureForTest(message: String) {
        loading = false
        errorText = message
    }

    companion object {
        private const val KEY_INPUT = "wiki_input"
        private const val KEY_LAST_INPUT = "wiki_last_input"
        private const val KEY_SONG_ID = "wiki_song_id"
        private const val KEY_JSON = "wiki_json"
        private const val KEY_ERROR = "wiki_error"
    }



    fun submit(context: Context, raw: String) {
        attach(context)
        initialRestoreHandled = true
        val input = raw.trim()
        lastInput = input
        val directId = WikiIdParser.parse(input)
        val shortUrl = if (WikiIdParser.isValid(directId)) null else WikiIdParser.extractShortUrl(input)
        if (!WikiIdParser.isValid(directId) && shortUrl == null) {
            loading = false
            errorText = context.getString(R.string.wiki_id_invalid)
            return
        }

        generation++
        val gen = generation
        inflight?.cancel()
        val token = Http.CancelToken().also { inflight = it }
        pendingSongId = if (WikiIdParser.isValid(directId)) directId else -1L
        loading = true
        errorText = null

        val app = appContext ?: context.applicationContext
        executor.execute {
            val resolvedId = if (WikiIdParser.isValid(directId)) {
                directId
            } else {
                WikiIdParser.resolveSongId(input, token)
            }
            if (!WikiIdParser.isValid(resolvedId)) {
                main.post {
                    if (gen != generation) return@post
                    inflight = null
                    loading = false
                    errorText = app.getString(R.string.wiki_id_invalid)
                }
                return@execute
            }
            val outcome: Result<SongWiki> = try {
                Result.success(WikiClient.fetch(resolvedId, token))
            } catch (e: WikiException) {
                Result.failure(e)
            } catch (t: Throwable) {
                Result.failure(WikiException(WikiException.Kind.UNKNOWN, t.message, t))
            }
            main.post {
                if (gen != generation) return@post
                inflight = null
                loading = false
                outcome.fold(
                    onSuccess = { result ->
                        wiki = result
                        songId = if (result.songId > 0) result.songId else resolvedId
                        pendingSongId = songId
                        errorText = null
                        historyBackend?.push(
                            QueryHistory.Entry(input, songId, result.rawJson, 0),
                        )
                        history = historyBackend?.load().orEmpty()
                    },
                    onFailure = { error ->
                        if (error is WikiException && error.kind == WikiException.Kind.CANCELLED) {
                            return@fold
                        }
                        errorText = describe(app, error)
                    },
                )
            }
        }
    }

    /** 点选查询历史：同步回填输入框，优先用离线缓存的 JSON 瞬时还原并置顶，失败再重新联网。 */
    fun selectHistory(context: Context, entry: QueryHistory.Entry) {
        attach(context)
        selectHistoryWithFallback(entry) { fallback -> submit(context, fallback) }
    }

    @VisibleForTesting
    fun selectHistoryWithFallback(
        entry: QueryHistory.Entry,
        onNetworkFallback: NetworkFallback,
    ) {
        initialRestoreHandled = true
        val title = entry.displayTitle()
        query = title
        lastInput = title
        if (!entry.json.isNullOrBlank()) {
            try {
                val cached = SongWiki.fromJson(entry.json)
                generation++
                inflight?.cancel()
                inflight = null
                loading = false
                errorText = null
                wiki = cached
                songId = if (cached.songId > 0L) cached.songId else entry.id
                pendingSongId = songId
                historyBackend?.push(QueryHistory.Entry(entry.input, songId, entry.json, entry.scrollY))
                history = historyBackend?.load().orEmpty()
                return
            } catch (_: WikiException) {
                // 历史 JSON 不可解析时降级重新联网查询
            }
        }
        onNetworkFallback.fetch(if (entry.id > 0L) entry.id.toString() else title)
    }

    /** 重试最后一次输入（错误态的重试按钮）。 */
    fun retry(context: Context) {
        val target = lastInput.ifEmpty { query.trim() }
        if (target.isNotEmpty()) submit(context, target)
    }

    /** 清空当前结果，回到初始空态（对应原版「查询其他歌曲」），同步持久化清空标记。 */
    fun reset() {
        initialRestoreHandled = true
        generation++
        inflight?.cancel()
        inflight = null
        loading = false
        wiki = null
        songId = -1L
        pendingSongId = -1L
        lastInput = ""
        errorText = null
        historyBackend?.setActiveCleared(true)
    }

    /** 页面销毁时取消在途请求。 */
    fun cancel() {
        generation++
        inflight?.cancel()
        inflight = null
    }

    /** 复制当前结果的完整 JSON；没有结果返回 false。 */
    fun rawJson(): String? = wiki?.rawJson?.takeIf { it.isNotEmpty() }

    private fun describe(context: Context, error: Throwable): String {
        val wikiError = error as? WikiException
            ?: return context.getString(R.string.wiki_failed)
        val res = WikiClient.messageRes(wikiError)
        return if (wikiError.kind == WikiException.Kind.HTTP) {
            context.getString(res, wikiError.httpCode)
        } else {
            context.getString(res)
        }
    }
}
