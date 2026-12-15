package com.auramusic.wiki.classic

import android.content.Context
import android.os.Handler
import android.os.Looper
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
class WikiQueryStateHolder {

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

    private val executor = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "coui-wiki-query").apply { isDaemon = true }
    }
    private val main = Handler(Looper.getMainLooper())

    private var appContext: Context? = null
    private var historyStore: QueryHistoryStore? = null

    fun attach(context: Context) {
        if (historyStore != null) return
        val app = context.applicationContext
        appContext = app
        historyStore = QueryHistoryStore(app)
        history = historyStore?.load().orEmpty()
    }

    fun submit(context: Context, raw: String) {
        attach(context)
        val input = raw.trim()
        lastInput = input
        val directId = WikiIdParser.parse(input)
        val shortUrl = if (WikiIdParser.isValid(directId)) null else WikiIdParser.extractShortUrl(input)
        if (!WikiIdParser.isValid(directId) && shortUrl == null) {
            loading = false
            wiki = null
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
        wiki = null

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
                        historyStore?.push(
                            QueryHistory.Entry(input, songId, result.rawJson, 0),
                        )
                        history = historyStore?.load().orEmpty()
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

    /** 点选查询历史：同步回填输入框，优先用离线缓存的 JSON 瞬时还原（对齐原版 WikiQueryView），失败再重新联网。 */
    fun selectHistory(context: Context, entry: QueryHistory.Entry) {
        attach(context)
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
                return
            } catch (_: WikiException) {
                // 历史 JSON 不可解析时降级重新联网查询
            }
        }
        submit(context, if (entry.id > 0L) entry.id.toString() else title)
    }

    /** 重试最后一次输入（错误态的重试按钮）。 */
    fun retry(context: Context) {
        if (lastInput.isNotEmpty()) submit(context, lastInput)
    }

    /** 清空当前结果，回到初始空态（对应原版「查询其他歌曲」）。 */
    fun reset() {
        generation++
        inflight?.cancel()
        inflight = null
        loading = false
        wiki = null
        errorText = null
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
