package com.auramusic.wiki.classic

import android.content.Context
import android.os.Handler
import android.os.Looper
import java.util.concurrent.Executors

/**
 * 贡献数据仓库：原版与 COUI 两套界面共用的唯一数据入口。
 *
 * 这里不新增任何网络实现，而是复用现有数据层 [NetEaseWikiClient]：
 * 请求参数（type / auditStatus / offset / limit / 排序）、`全部` 标签的客户端聚合规则、
 * 页缓存键、代际校验与取消机制都与原版保持一致。
 *
 * 原版页面当前仍直接调用同一个 [NetEaseWikiClient]，因此两边拿到的数据、
 * 分页数量与审核状态解释完全一致；后续可把原版也逐步切到本仓库。
 */
class ContributionRepository {

    /** 一页数据的只读快照（[NetEaseWikiClient.Page] 的构造器是包内私有的）。 */
    data class PageResult(val items: List<Contribution>, val total: Int, val pageCount: Int)

    sealed interface Outcome {
        data class Ok(val page: PageResult, val fromCache: Boolean) : Outcome
        data class Fail(val error: WikiException?) : Outcome
        data object Cancelled : Outcome
    }

    /** 全量扫描（检索用）的结果。 */
    sealed interface ScanOutcome {
        data class Ok(val items: List<Contribution>) : ScanOutcome
        data class Fail(val error: WikiException?) : ScanOutcome
        data object Cancelled : ScanOutcome
    }

    companion object {
        /** 扫描页大小：大于展示分页，减少往返次数（与原版一致）。 */
        private const val SCAN_PAGE_SIZE = 400
        /** 扫描页数上限：超大账号也不会无限翻页（与原版一致）。 */
        private const val SCAN_MAX_PAGES = 60
    }

    private val executor = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "coui-contributions").apply { isDaemon = true }
    }
    private val main = Handler(Looper.getMainLooper())

    private var generation = 0
    private var inflight: Http.CancelToken? = null
    private val pageCache = HashMap<String, NetEaseWikiClient.Page>()

    /** 丢弃已排队 / 在途请求并清空页缓存（切换分类、状态或账号变化时调用）。 */
    fun invalidate() {
        generation++
        inflight?.cancel()
        inflight = null
        pageCache.clear()
        NetEaseWikiClient.invalidateAllTypesCache()
    }

    /** 取消在途请求（页面销毁时调用）。 */
    fun cancel() {
        generation++
        inflight?.cancel()
        inflight = null
    }

    /**
     * 加载指定页。回调始终在主线程执行；过期代际的结果会被丢弃，不会覆盖新条件的数据。
     */
    fun load(
        context: Context,
        type: Int,
        status: Int?,
        page: Int,
        callback: (Outcome) -> Unit,
    ) {
        val appContext = context.applicationContext
        generation++
        val gen = generation
        inflight?.cancel()
        val token = Http.CancelToken().also { inflight = it }

        val cacheKey = "$type/$status/$page"
        pageCache[cacheKey]?.let { cached ->
            main.post { if (gen == generation) callback(Outcome.Ok(cached.toResult(), true)) }
            return
        }

        val offset = (page - 1) * NetEaseWikiClient.PAGE_SIZE
        executor.execute {
            val outcome: Outcome = try {
                val result = if (type == NetEaseWikiClient.TYPE_ALL) {
                    NetEaseWikiClient.fetchAllTypesPage(
                        appContext, status, offset, NetEaseWikiClient.PAGE_SIZE, token
                    )
                } else {
                    NetEaseWikiClient.fetchPage(
                        appContext, type, status, offset, NetEaseWikiClient.PAGE_SIZE, token
                    )
                }
                pageCache[cacheKey] = result
                Outcome.Ok(result.toResult(), false)
            } catch (e: WikiException) {
                if (e.kind == WikiException.Kind.CANCELLED) Outcome.Cancelled else Outcome.Fail(e)
            } catch (t: Throwable) {
                Outcome.Fail(null)
            }
            main.post {
                if (gen != generation) return@post
                inflight = null
                callback(outcome)
            }
        }
    }

    private fun NetEaseWikiClient.Page.toResult(): PageResult =
        PageResult(items, total, pageCount)

    /**
     * 按当前分类 / 状态全量扫描（客户端检索用）。
     *
     * 服务端接口没有关键词参数，原版与 COUI 共用这条扫描链路：逐页拉取后由调用方本地过滤。
     * 进度回调与结果回调都在主线程执行；过期代际的结果会被丢弃。
     */
    fun scanAll(
        context: Context,
        type: Int,
        status: Int?,
        onProgress: (Int) -> Unit,
        callback: (ScanOutcome) -> Unit,
    ) {
        val appContext = context.applicationContext
        generation++
        val gen = generation
        inflight?.cancel()
        val token = Http.CancelToken().also { inflight = it }
        executor.execute {
            val outcome: ScanOutcome = try {
                val items = NetEaseWikiClient.scanAll(
                    appContext, type, status, SCAN_PAGE_SIZE, SCAN_MAX_PAGES, token,
                ) { scanned ->
                    main.post { if (gen == generation) onProgress(scanned) }
                }
                ScanOutcome.Ok(items)
            } catch (e: WikiException) {
                if (e.kind == WikiException.Kind.CANCELLED) ScanOutcome.Cancelled else ScanOutcome.Fail(e)
            } catch (t: Throwable) {
                ScanOutcome.Fail(null)
            }
            main.post {
                if (gen != generation) return@post
                inflight = null
                callback(outcome)
            }
        }
    }
}
