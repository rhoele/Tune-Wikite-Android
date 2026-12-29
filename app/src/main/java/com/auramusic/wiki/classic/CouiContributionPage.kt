package com.auramusic.wiki.classic

import android.content.Context
import android.text.format.DateFormat
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import com.auramusic.wiki.classic.coui.couiCapsuleTouchMotion
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.widthIn
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import com.auramusic.wiki.classic.coui.CouiCircleIconButton
import com.auramusic.wiki.classic.coui.CouiCornerDotsIndicator
import com.auramusic.wiki.classic.coui.CouiCoverThumb
import com.auramusic.wiki.classic.coui.CouiPageContentScope
import com.auramusic.wiki.classic.coui.CouiRectTextField
import com.auramusic.wiki.classic.coui.couiPageScroll
import com.auramusic.wiki.classic.coui.couiSheetFadingEdges
import com.auramusic.wiki.classic.coui.rememberExtraBottomPadding
import io.github.suqi8.coui.kmp.basic.Button
import io.github.suqi8.coui.kmp.basic.Card
import io.github.suqi8.coui.kmp.basic.CardDefaults
import io.github.suqi8.coui.kmp.basic.CardListGroup
import io.github.suqi8.coui.kmp.basic.EmptyState
import io.github.suqi8.coui.kmp.basic.FloatingNavigationBarDefaults
import io.github.suqi8.coui.kmp.basic.Icon
import io.github.suqi8.coui.kmp.basic.PullToRefresh
import io.github.suqi8.coui.kmp.basic.Text
import io.github.suqi8.coui.kmp.basic.TextField
import io.github.suqi8.coui.kmp.basic.TextFieldMode
import io.github.suqi8.coui.kmp.basic.rememberPullToRefreshState
import io.github.suqi8.coui.kmp.utils.rememberCOUIFlingBehavior
import io.github.suqi8.coui.kmp.effect.LocalMaterialBackdrop
import io.github.suqi8.coui.kmp.icon.COUIIcons
import io.github.suqi8.coui.kmp.icon.extended.ChevronForward
import io.github.suqi8.coui.kmp.icon.extended.Close
import io.github.suqi8.coui.kmp.icon.extended.Community
import io.github.suqi8.coui.kmp.icon.extended.Months
import io.github.suqi8.coui.kmp.icon.extended.Ok
import io.github.suqi8.coui.kmp.icon.extended.Reset
import io.github.suqi8.coui.kmp.icon.extended.Search
import io.github.suqi8.coui.kmp.layout.DialogButtonBar
import io.github.suqi8.coui.kmp.layout.DialogButtonBarAction
import io.github.suqi8.coui.kmp.layout.ListDialogItem
import com.auramusic.wiki.classic.coui.CouiBottomSheet
import com.auramusic.wiki.classic.coui.couiSheetBottomInsetPadding
import io.github.suqi8.coui.kmp.overlay.OverlayDialog
import io.github.suqi8.coui.kmp.overlay.OverlayListDialog
import io.github.suqi8.coui.kmp.preference.PreferenceCategory
import io.github.suqi8.coui.kmp.preference.RadioButtonPreference
import io.github.suqi8.coui.kmp.theme.COUITheme
import io.github.suqi8.coui.kmp.theme.Colors
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlin.math.abs
import kotlin.math.ln
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * 贡献列表的共享状态（原版与 COUI 共用同一数据源 [ContributionRepository]）。
 *
 * 状态机与原版一致：分类 / 审核状态 / 接口通道是数据源条件，翻页是页码替换，
 * 刷新与重试都通过仓库的代际校验丢弃过期结果，避免旧请求覆盖新条件。
 *
 * 搜索也复刻原版语义：服务端接口没有关键词参数，因此先按当前分类 / 状态全量扫描，
 * 再在客户端做关键词与提交日期过滤，命中集在内存里就地分页。
 */
@Stable
class ContributionUiStateHolder(private val repository: ContributionRepository) {

    var type by mutableIntStateOf(NetEaseWikiClient.TYPE_ALL)
        private set
    var status by mutableStateOf<Int?>(null)
        private set
    var page by mutableIntStateOf(1)
        private set
    var totalPages by mutableIntStateOf(1)
        private set
    var total by mutableIntStateOf(0)
        private set
    var items by mutableStateOf<List<Contribution>>(emptyList())
        private set
    /** 封面异步补齐版本号：仅当 CoverResolver 实际补齐新封面时递增，驱动单卡局部刷新。 */
    var coverVersion by mutableIntStateOf(0)
        private set
    var loading by mutableStateOf(false)
        private set
    /**
     * 需要回到列表顶部的代次。原版 `reload()`（切分类 / 状态 / 通道、提交检索）
     * 与 `navigateToPage()`（用户主动翻页）都会 `scrollTo(0, 0)`；下拉刷新不计数，
     * 以免刷新时列表位置被强行拉回顶部。
     */
    var scrollResetToken by mutableIntStateOf(0)
        private set

    /** 已被页面消费的回到顶部代次：切标签重新进入页面时不会重放旧代次。 */
    private var handledScrollReset = 0

    /**
     * 页面进入组合时调用：只有出现了新的代次才返回 true。
     *
     * 贡献页在切标签时会被销毁重建，`LaunchedEffect` 会重新启动；若只比较代次，
     * 每次回到贡献页都会被强制滚到顶部，破坏「往返保留位置」。
     */
    fun consumeScrollReset(): Boolean {
        if (handledScrollReset == scrollResetToken) return false
        handledScrollReset = scrollResetToken
        return true
    }

    var refreshing by mutableStateOf(false)
        private set
    var errorText by mutableStateOf<String?>(null)
        private set
    var notLoggedIn by mutableStateOf(false)
        private set

    /** 搜索关键词（输入框直接绑定，受控组件必须读 Compose 状态）。 */
    var keyword by mutableStateOf("")
    /** 提交日期范围（本地日零点 / 本地日末，0 表示不限制）。 */
    var dateFrom by mutableStateOf(0L)
        private set
    var dateTo by mutableStateOf(0L)
        private set
    /** 是否处于「命中集分页」模式。 */
    var searching by mutableStateOf(false)
        private set
    /** 命中条数 / 扫描进度提示。 */
    var searchLabel by mutableStateOf<String?>(null)
        private set
    var scanning by mutableStateOf(false)
        private set

    /** 账号卡片用到的登录态快照。 */
    var loggedIn by mutableStateOf(false)
        private set
    var accountName by mutableStateOf("")
        private set
    var accountUid by mutableStateOf(0L)
        private set
    var accountAvatar by mutableStateOf("")
        private set
    var statsText by mutableStateOf<String?>(null)
        private set

    var transport by mutableStateOf(TransportMode.AUTO)
        private set

    /** 待滚入可视区并执行定位脉冲高亮的条目稳定键与代次（由未读消息/通知/未通过原因跳转触发）。 */
    var focusTargetKey by mutableStateOf<String?>(null)
        private set
    var focusTargetToken by mutableIntStateOf(0)
        private set
    var pulseKey by mutableStateOf<String?>(null)
        private set
    var pulseToken by mutableIntStateOf(0)
        private set

    private var loadedOnce = false
    private var lastLoadedAt = 0L
    private var loadedCookieSnapshot = ""
    private var dataContext: Context? = null
    private var scanCache: List<Contribution>? = null
    private var searchMatches: List<Contribution> = emptyList()
    private var searchSeq = 0
    private var statsSeq = 0
    private var coverResolveSeq = 0
    private var focusSeq = 0
    private var pendingFocusKey: String? = null
    private var pendingFocusName: String = ""
    private var pendingFocusNotify: ((String) -> Unit)? = null
    private val mainHandler = android.os.Handler(android.os.Looper.getMainLooper())

    fun clearPulseIfMatches(key: String, token: Int) {
        if (pulseKey == key && pulseToken == token) {
            pulseKey = null
        }
    }

    /** 一次性消费定位目标：定位动作执行后立即清零，杜绝后续切页或列表变动重复强制滚动。 */
    fun consumeFocusTarget(): String? {
        val current = focusTargetKey ?: return null
        focusTargetKey = null
        return current
    }

    /** 定位滚动静止后再触发脉冲高亮，避免长距离滑动与卡片缩放描边动画并发掉帧。 */
    fun triggerPulse(key: String) {
        pulseKey = key
        pulseToken++
    }

    /** 主动取消并清空任何在途或残留定位状态（翻页 / 切分类 / 切状态 / 搜索时调用）。 */
    fun clearFocusState() {
        focusSeq++
        pendingFocusKey = null
        pendingFocusName = ""
        pendingFocusNotify = null
        focusTargetKey = null
        pulseKey = null
    }

    /** 未读集合发生变化（点开条目 / 收到新审核消息 / 全部已读）时即时重排当前页，未读置顶、已读归位。 */
    fun resortForUnread(context: Context) {
        dataContext = context.applicationContext
        if (items.isNotEmpty()) {
            items = sortForDisplay(items)
        }
    }

    /** 后台轮询或推送写入新审核结果时：在第 1 页非搜索态静默拉取最新状态，避免置顶卡片仍显示「待审核」。 */
    fun onExternalAuditResult(context: Context) {
        dataContext = context.applicationContext
        resortForUnread(context)
        if (!loadedOnce || loading || refreshing || searching || page != 1) return
        if (!SessionManager.isLoggedIn(context)) return
        reload(context, keepItems = true, resetScroll = false)
    }

    /** 前台回访时刷新账号并在登录态变更或第 1 页数据超过 30 秒时静默刷新（对齐原版 MainActivity.onResume）。 */
    fun onResumeRefreshIfNeeded(context: Context) {
        dataContext = context.applicationContext
        refreshAccount(context)
        if (!loadedOnce) return
        val currentCookie = SessionManager.cookie(context)
        if (currentCookie != loadedCookieSnapshot) {
            loadedCookieSnapshot = currentCookie
            reload(context, keepItems = false, resetScroll = true)
            return
        }
        if (loading || refreshing || searching || page != 1) return
        if (System.currentTimeMillis() - lastLoadedAt >= 30_000L) {
            reload(context, keepItems = true, resetScroll = false)
        }
    }

    /**
     * 按稳定键定位并跳转到某条贡献卡片（对齐原版 `MainActivity.focusEntry`）。
     * 用于点击审核消息抽屉条目或系统审核结果通知后跨分类、跨页精准定位并脉冲强调。
     */
    fun focusByKey(
        context: Context,
        key: String,
        name: String,
        queryType: Int,
        submitTime: Long,
        onMessage: (String) -> Unit,
    ) {
        val app = context.applicationContext
        dataContext = app
        if (!SessionManager.isLoggedIn(app)) {
            onMessage(app.getString(R.string.contrib_error_not_logged_in))
            return
        }
        val cleanKey = key.trim()
        if (cleanKey.isEmpty()) return
        val seq = ++focusSeq
        onMessage(app.getString(R.string.contrib_focus_locating))
        val types = if (queryType > 0) intArrayOf(queryType) else focusTypesFor(RejectArchive.CAT_OTHER)
        Thread({
            var foundType = 0
            var foundIndex = -1
            outer@ for (t in types) {
                var offset = 0
                for (p in 0 until 40) {
                    if (seq != focusSeq) return@Thread
                    val res = try {
                        NetEaseWikiClient.fetchPage(app, t, null, offset, 100, null)
                    } catch (ignored: Exception) {
                        break
                    }
                    val pageItems = res.items
                    for (i in pageItems.indices) {
                        val item = pageItems[i]
                        if (item != null && cleanKey == item.stableKey()) {
                            foundType = t
                            foundIndex = offset + i
                            break@outer
                        }
                    }
                    if (pageItems.size < 100) break
                    val last = pageItems.lastOrNull()
                    if (submitTime > 0L && last != null && last.createTime > 0L && last.createTime < submitTime) {
                        break
                    }
                    offset += 100
                }
            }
            mainHandler.post {
                if (seq != focusSeq) return@post
                if (foundIndex < 0) {
                    onMessage(app.getString(R.string.contrib_focus_not_found, name))
                    return@post
                }
                applyFocusTarget(app, foundType, foundIndex, cleanKey, name, onMessage)
            }
        }, "coui-focus-key").start()
    }

    /**
     * 按专辑/曲目名称与分类定位贡献卡片（对齐原版并发波次扫描，大幅缩短「未通过原因」长按跳转耗时）。
     */
    fun focusByAlbum(
        context: Context,
        album: String,
        noticeTime: Long,
        category: Int,
        onMessage: (String) -> Unit,
    ) {
        val app = context.applicationContext
        dataContext = app
        if (!SessionManager.isLoggedIn(app)) {
            onMessage(app.getString(R.string.contrib_error_not_logged_in))
            return
        }
        val targetNorm = focusNormalize(album)
        if (targetNorm.isEmpty()) return
        val seq = ++focusSeq
        onMessage(app.getString(R.string.contrib_focus_locating))
        val types = focusTypesFor(category)
        Thread({
            var bestType = 0
            var bestIndex = -1
            var bestKey = ""
            var bestScore = Int.MIN_VALUE
            val waveSize = 6
            val pool = java.util.concurrent.Executors.newFixedThreadPool(waveSize) { r ->
                Thread(r, "coui-focus-wave").apply { isDaemon = true }
            }
            try {
                for (t in types) {
                    if (seq != focusSeq) return@Thread
                    val first = try {
                        NetEaseWikiClient.fetchPage(app, t, null, 0, 100, null)
                    } catch (_: Exception) {
                        continue
                    }
                    fun inspectPage(pageItems: List<Contribution>, baseOffset: Int) {
                        for (i in pageItems.indices) {
                            val item = pageItems[i]
                            if (focusNormalize(item.displayName()) != targetNorm) continue
                            val rejected = item.statusEnum() == Contribution.Status.REJECTED
                            val beforeNotice = noticeTime <= 0L || item.createTime <= noticeTime + 5 * 60 * 1000L
                            val score = (if (rejected) 4 else 0) + (if (beforeNotice) 2 else 0)
                            if (score > bestScore) {
                                bestScore = score
                                bestType = t
                                bestIndex = baseOffset + i
                                bestKey = item.stableKey()
                            }
                        }
                    }
                    inspectPage(first.items, 0)
                    if (bestScore >= 6 || first.items.size < 100) {
                        if (bestScore >= 6) break
                        continue
                    }
                    val totalPagesForType = minOf(
                        24,
                        if (first.pageCount > 0) first.pageCount
                        else maxOf(1, (first.total + 99) / 100),
                    )
                    var p = 1
                    while (p < totalPagesForType && bestScore < 6) {
                        if (seq != focusSeq) return@Thread
                        val end = minOf(totalPagesForType, p + waveSize)
                        val futures = (p until end).map { pageIdx ->
                            val offset = pageIdx * 100
                            pageIdx to pool.submit<NetEaseWikiClient.Page?> {
                                try {
                                    NetEaseWikiClient.fetchPage(app, t, null, offset, 100, null)
                                } catch (_: Exception) {
                                    null
                                }
                            }
                        }
                        var reachedShortPage = false
                        for ((pageIdx, fut) in futures) {
                            val res = try {
                                fut.get(15, java.util.concurrent.TimeUnit.SECONDS)
                            } catch (_: Exception) {
                                null
                            } ?: continue
                            inspectPage(res.items, pageIdx * 100)
                            if (res.items.size < 100) reachedShortPage = true
                        }
                        if (bestScore >= 6 || reachedShortPage) break
                        p = end
                    }
                    if (bestScore >= 6) break
                }
            } finally {
                pool.shutdownNow()
            }
            mainHandler.post {
                if (seq != focusSeq) return@post
                if (bestIndex < 0 || bestKey.isEmpty()) {
                    onMessage(app.getString(R.string.contrib_focus_not_found, album))
                    return@post
                }
                applyFocusTarget(app, bestType, bestIndex, bestKey, album, onMessage)
            }
        }, "coui-focus-album").start()
    }

    private fun applyFocusTarget(
        context: Context,
        targetType: Int,
        globalIndex: Int,
        key: String,
        name: String,
        onMessage: (String) -> Unit,
    ) {
        val targetPage = maxOf(1, globalIndex / NetEaseWikiClient.PAGE_SIZE + 1)
        keyword = ""
        dateFrom = 0
        dateTo = 0
        searching = false
        searchLabel = null
        scanCache = null
        searchMatches = emptyList()
        status = null
        type = targetType
        pendingFocusKey = key
        pendingFocusName = name
        pendingFocusNotify = onMessage
        loadedOnce = true
        repository.invalidate()
        load(targetPage, keepItems = false)
    }

    private fun focusTypesFor(category: Int): IntArray = when (category) {
        RejectArchive.CAT_ALBUM -> intArrayOf(NetEaseWikiClient.TYPE_ALBUM_SUPPLEMENT)
        RejectArchive.CAT_FIX_ALBUM -> intArrayOf(NetEaseWikiClient.TYPE_ALBUM)
        RejectArchive.CAT_FIX_SONG -> intArrayOf(NetEaseWikiClient.TYPE_SONG)
        RejectArchive.CAT_FIX_ARTIST -> intArrayOf(NetEaseWikiClient.TYPE_ARTIST)
        RejectArchive.CAT_LYRIC -> intArrayOf(NetEaseWikiClient.TYPE_LYRIC)
        RejectArchive.CAT_TRANSLATION -> intArrayOf(NetEaseWikiClient.TYPE_LYRIC_TRANSLATION)
        RejectArchive.CAT_FIX -> intArrayOf(
            NetEaseWikiClient.TYPE_ALBUM,
            NetEaseWikiClient.TYPE_SONG,
            NetEaseWikiClient.TYPE_ARTIST,
        )
        else -> intArrayOf(
            NetEaseWikiClient.TYPE_ALBUM_SUPPLEMENT,
            NetEaseWikiClient.TYPE_ALBUM,
            NetEaseWikiClient.TYPE_SONG,
            NetEaseWikiClient.TYPE_ARTIST,
            NetEaseWikiClient.TYPE_LYRIC,
            NetEaseWikiClient.TYPE_LYRIC_TRANSLATION,
        )
    }

    private fun focusNormalize(raw: String?): String {
        if (raw == null) return ""
        return raw.replace('\u00a0', ' ').replace('　', ' ')
            .replace(Regex("[\u200B-\u200F\uFEFF]"), "")
            .replace('（', '(').replace('）', ')')
            .replace('：', ':').replace('／', '/')
            .replace(Regex("\\s+"), "")
            .lowercase(Locale.ROOT)
    }

    private fun isSearchActive(): Boolean =
        keyword.isNotBlank() || (dateFrom > 0 && dateTo > 0)

    fun ensureLoaded(context: Context) {
        dataContext = context.applicationContext
        refreshAccount(context)
        if (!loadedOnce) {
            loadedOnce = true
            load(1, keepItems = false)
        }
    }

    /** 从设置页或其他入口返回时刷新账号信息（登录态可能已变化）。 */
    fun refreshAccount(context: Context) {
        dataContext = context.applicationContext
        loggedIn = SessionManager.isLoggedIn(context)
        accountName = SessionManager.displayName(context)
        accountUid = SessionManager.userId(context)
        accountAvatar = SessionManager.avatarUrl(context)
        transport = WikiPrefs.transportMode(context)
        if (!loggedIn) {
            statsText = null
            return
        }
        val seq = ++statsSeq
        Thread {
            val text = try {
                val stats = NetEaseWikiClient.fetchStats(context.applicationContext, null)
                context.getString(R.string.contrib_stats, stats.ugcCount, stats.cloudShell)
            } catch (ignored: Exception) {
                null
            }
            if (seq == statsSeq) {
                statsText = text
            }
        }.start()
    }

    fun selectType(context: Context, value: Int) {
        if (value == type) return
        dataContext = context.applicationContext
        clearFocusState()
        type = value
        // r34 P1：切换分类不强制回到顶部，且加载期保留旧列表高度防止 LazyColumn 坍塌钳回 0
        reload(context, keepItems = true, resetScroll = false)
    }

    fun selectStatus(context: Context, value: Int?) {
        if (value == status) return
        dataContext = context.applicationContext
        clearFocusState()
        status = value
        // r34 P1：切换审核状态不强制回到顶部，加载期保持当前位置稳定
        reload(context, keepItems = true, resetScroll = false)
    }

    fun selectTransport(context: Context, mode: TransportMode) {
        if (mode == transport) return
        dataContext = context.applicationContext
        clearFocusState()
        WikiPrefs.setTransportMode(context, mode)
        transport = mode
        reload(context, keepItems = false, resetScroll = true)
    }

    fun refresh(context: Context) {
        if (loading || refreshing) return
        dataContext = context.applicationContext
        refreshAccount(context)
        refreshing = true
        reload(context, keepItems = true, resetScroll = false)
    }

    fun retry(context: Context) {
        dataContext = context.applicationContext
        reload(context, keepItems = false, resetScroll = false)
    }

    /** 提交检索：有扫描缓存时只做本地过滤，否则按当前分类 / 状态全量扫描。 */
    fun applySearch(context: Context) {
        dataContext = context.applicationContext
        if (!isSearchActive()) {
            resetSearch(context)
            return
        }
        val cache = scanCache
        if (cache != null) {
            searchSeq++
            repository.cancel()
            renderMatches(context, filter(cache))
            return
        }
        startScan(context, keepItems = false)
    }

    fun resetSearch(context: Context) {
        dataContext = context.applicationContext
        keyword = ""
        dateFrom = 0
        dateTo = 0
        scanCache = null
        searchMatches = emptyList()
        searching = false
        searchLabel = null
        repository.invalidate()
        load(1, keepItems = false)
    }

    fun setDateRange(context: Context, fromLocalStart: Long, toLocalEnd: Long) {
        dataContext = context.applicationContext
        dateFrom = fromLocalStart
        dateTo = toLocalEnd
    }

    fun goToPage(context: Context, target: Int) {
        // 翻页不因「上一页仍在加载」而失效：仓库会取消旧请求并用代次丢弃旧结果
        if (target == page || target < 1 || target > totalPages) return
        dataContext = context.applicationContext
        // 彻底清空定位残留，杜绝定位后翻页仍被残留 focusTargetKey 拉回固定高度
        clearFocusState()
        // 切换页码保留当前滚动位置，不强制拉回页面顶部；加载期保留旧列表占位防止 LazyColumn 高度坍塌
        if (searching) {
            page = target
            val sorted = sortForDisplay(pageSlice(searchMatches, target))
            items = sorted
            resolveAndPreloadCovers(context, sorted)
            return
        }
        load(target, keepItems = true)
    }

    fun cancel() {
        searchSeq++
        statsSeq++
        coverResolveSeq++
        repository.cancel()
    }

    // ------------------------------------------------------------------
    // 内部
    // ------------------------------------------------------------------

    /** 数据源变化：扫描缓存与命中集全部失效，按当前条件重新加载。 */
    private fun reload(context: Context, keepItems: Boolean, resetScroll: Boolean = !keepItems) {
        scanCache = null
        searchMatches = emptyList()
        searching = false
        repository.invalidate()
        // 仅在显式需要回顶的场景（换通道/翻页）才触发回顶；切分类、切审核状态与下拉刷新保留当前滚动位置
        if (resetScroll) scrollResetToken++
        if (isSearchActive()) {
            startScan(context, keepItems)
        } else {
            searchLabel = null
            load(1, keepItems)
        }
    }

    private fun startScan(context: Context, keepItems: Boolean) {
        if (!SessionManager.isLoggedIn(context)) {
            notLoggedIn = true
            loading = false
            refreshing = false
            items = emptyList()
            return
        }
        notLoggedIn = false
        errorText = null
        loading = true
        scanning = true
        searchLabel = context.getString(R.string.contrib_search_scanning)
        if (!keepItems) items = emptyList()
        val seq = ++searchSeq
        repository.scanAll(
            context = context,
            type = type,
            status = status,
            onProgress = { scanned ->
                if (seq == searchSeq) {
                    searchLabel = context.getString(R.string.contrib_search_progress, scanned)
                }
            },
            callback = { outcome ->
                if (seq != searchSeq) return@scanAll
                scanning = false
                loading = false
                refreshing = false
                when (outcome) {
                    is ContributionRepository.ScanOutcome.Ok -> {
                        scanCache = outcome.items
                        renderMatches(context, filter(outcome.items))
                    }

                    is ContributionRepository.ScanOutcome.Fail -> {
                        val kind = outcome.error?.kind
                        errorText = when (kind) {
                            WikiException.Kind.NO_NETWORK,
                            WikiException.Kind.TIMEOUT,
                            -> context.getString(R.string.contrib_error_network)

                            WikiException.Kind.NO_CREDENTIAL -> {
                                notLoggedIn = true
                                context.getString(R.string.contrib_error_not_logged_in)
                            }

                            else -> context.getString(R.string.contrib_error_business)
                        }
                        searchLabel = null
                    }

                    ContributionRepository.ScanOutcome.Cancelled -> Unit
                }
            },
        )
    }

    private fun renderMatches(context: Context, matches: List<Contribution>) {
        searching = true
        searchMatches = matches
        total = matches.size
        page = 1
        totalPages = maxOf(
            1,
            (matches.size + NetEaseWikiClient.PAGE_SIZE - 1) / NetEaseWikiClient.PAGE_SIZE,
        )
        val sorted = sortForDisplay(pageSlice(matches, 1))
        items = sorted
        resolveAndPreloadCovers(context, sorted)
        searchLabel = context.getString(R.string.contrib_search_result, matches.size)
        errorText = null
    }

    private fun load(targetPage: Int, keepItems: Boolean) {
        val context = dataContext ?: return
        if (!SessionManager.isLoggedIn(context)) {
            notLoggedIn = true
            loading = false
            refreshing = false
            items = emptyList()
            return
        }
        notLoggedIn = false
        errorText = null
        loading = true
        if (!keepItems) {
            // 换条件 / 换页时旧列表不再代表当前条件，直接清空，避免误读
            items = emptyList()
        }
        repository.load(context, type, status, targetPage) { outcome ->
            loading = false
            refreshing = false
            when (outcome) {
                is ContributionRepository.Outcome.Ok -> {
                    val result = outcome.page
                    lastLoadedAt = System.currentTimeMillis()
                    loadedCookieSnapshot = SessionManager.cookie(context)
                    // 审核结果聚合与私信归档（对齐原版 MainActivity.renderFetchedPage）：
                    // 状态变化的已出结果条目实时写入未读收件箱并驱动顶栏角标与卡片「新」描边
                    AuditInbox.observe(context, result.items)
                    RejectArchive.syncIfNeeded(context)
                    val sorted = sortForDisplay(result.items)
                    items = sorted
                    resolveAndPreloadCovers(context, sorted)
                    total = result.total
                    page = targetPage
                    totalPages = if (result.pageCount > 0) {
                        result.pageCount
                    } else {
                        maxOf(1, (result.total + NetEaseWikiClient.PAGE_SIZE - 1) / NetEaseWikiClient.PAGE_SIZE)
                    }
                    errorText = null
                    val wanted = pendingFocusKey
                    if (wanted != null) {
                        val wantedName = pendingFocusName
                        val notify = pendingFocusNotify
                        pendingFocusKey = null
                        pendingFocusName = ""
                        pendingFocusNotify = null
                        if (sorted.any { it.stableKey() == wanted }) {
                            Feedback.dismiss()
                            focusTargetKey = wanted
                            focusTargetToken++
                        } else {
                            notify?.invoke(context.getString(R.string.contrib_focus_not_found, wantedName))
                        }
                    }
                }

                is ContributionRepository.Outcome.Fail -> {
                    val kind = outcome.error?.kind
                    errorText = when (kind) {
                        WikiException.Kind.NO_NETWORK,
                        WikiException.Kind.TIMEOUT,
                        -> context.getString(R.string.contrib_error_network)

                        WikiException.Kind.NO_CREDENTIAL -> {
                            notLoggedIn = true
                            context.getString(R.string.contrib_error_not_logged_in)
                        }

                        else -> context.getString(R.string.contrib_error_business)
                    }
                }

                ContributionRepository.Outcome.Cancelled -> Unit
            }
        }
    }

    /** 关键词（名称 / 歌手，忽略大小写）+ 提交日期范围过滤，语义与原版一致。 */
    private fun filter(source: List<Contribution>): List<Contribution> {
        val word = keyword.trim().lowercase(Locale.ROOT)
        val byKeyword = word.isNotEmpty()
        val byDate = dateFrom > 0 && dateTo > 0
        if (!byKeyword && !byDate) return source
        return source.filter { item ->
            if (byKeyword) {
                val name = item.displayName().lowercase(Locale.ROOT)
                val artist = item.displayArtist().lowercase(Locale.ROOT)
                if (!name.contains(word) && !artist.contains(word)) return@filter false
            }
            if (byDate && (item.createTime <= 0 || item.createTime < dateFrom || item.createTime > dateTo)) {
                return@filter false
            }
            true
        }
    }

    /** 未读审核结果置顶；同组内按发布时间倒序（与服务端默认顺序一致）。 */
    private fun sortForDisplay(source: List<Contribution>): List<Contribution> {
        val context = dataContext ?: return source
        val unread = AuditInbox.unreadKeys(context)
        return source.sortedWith { a, b ->
            val unreadA = unread.contains(a.stableKey())
            val unreadB = unread.contains(b.stableKey())
            if (unreadA != unreadB) (if (unreadA) -1 else 1) else b.createTime.compareTo(a.createTime)
        }
    }

    private fun pageSlice(source: List<Contribution>, targetPage: Int): List<Contribution> {
        if (source.isEmpty()) return emptyList()
        val from = (maxOf(1, targetPage) - 1) * NetEaseWikiClient.PAGE_SIZE
        if (from >= source.size) return emptyList()
        val to = minOf(source.size, from + NetEaseWikiClient.PAGE_SIZE)
        return source.subList(from, to).toList()
    }

    /**
     * 对照原版 `MainActivity.preloadCovers` + `resolveMissingCovers`：
     * 1. 先把已有合法 URL 的封面按 56dp 预热进内存缓存，减少滚动时实时解码掉帧；
     * 2. 调用共享 `CoverResolver` 按 `bizId` 补齐单曲 / 歌词 / 翻译 / 专辑 / 艺人缺失或占位封面，
     *    补齐后再预热并推进 [coverVersion]，让对应卡片无闪烁上屏。
     */
    private fun resolveAndPreloadCovers(context: Context, list: List<Contribution>) {
        if (list.isEmpty() || !WikiPrefs.showContributionCovers(context)) return
        val coverPx = (56f * context.resources.displayMetrics.density + 0.5f).toInt().coerceAtLeast(1)
        val initialUrls = list.mapNotNull { it.coverUrl?.takeIf { u -> CoverLoader.canLoad(u) } }
        if (initialUrls.isNotEmpty()) {
            CoverLoader.get().preload(initialUrls, coverPx)
        }
        val seq = ++coverResolveSeq
        CoverResolver.get().resolve(list) { filled ->
            if (seq != coverResolveSeq || filled <= 0) return@resolve
            val resolvedUrls = list.mapNotNull { it.coverUrl?.takeIf { u -> CoverLoader.canLoad(u) } }
            if (resolvedUrls.isNotEmpty()) {
                CoverLoader.get().preload(resolvedUrls, coverPx)
            }
            coverVersion++
        }
    }
}

/**
 * 贡献页顶部吸顶、副标签栏收起展开与横向滚动同步状态（提升至 CouiMainShell，
 * 以便吸顶栏在 layerBackdrop 之外无缝承接顶栏模糊，并与列表内联筛选栏 0px 跳变同步横向位置）。
 */
@Stable
class ContributionChromeState {
    var isFilterPinned by mutableStateOf(false)
    var statusRowCollapsed by mutableStateOf(false)
    var showPagePicker by mutableStateOf(false)
    /** 宽屏双栏左控栏宽度：供外层 CouiMainShell 将悬浮分页胶囊严格居中在右侧卡片区正下方。 */
    var twoPaneLeftOffsetDp by mutableStateOf(0.dp)
    // 吸顶筛选栏两层的稳态测量高度，供 UnifiedTopAppBarGlow 按离散档位更新高度，避免副标签栏动画期间逐帧重建 Vulkan 模糊层
    var pinnedPrimaryHeightPx by mutableIntStateOf(0)
    var pinnedStatusHeightPx by mutableIntStateOf(0)

    // 内联与吸顶各自持有独立 ScrollState，在吸顶切换瞬间 0px 跳变同步横向偏移（零 LazyRow Subcompose 开销）
    val inlineTypeScrollState: androidx.compose.foundation.ScrollState = androidx.compose.foundation.ScrollState(0)
    val pinnedTypeScrollState: androidx.compose.foundation.ScrollState = androidx.compose.foundation.ScrollState(0)
    val inlineStatusScrollState: androidx.compose.foundation.ScrollState = androidx.compose.foundation.ScrollState(0)
    val pinnedStatusScrollState: androidx.compose.foundation.ScrollState = androidx.compose.foundation.ScrollState(0)
}

/**
 * COUI 贡献页：真实数据、接口通道 / 分类 / 状态筛选、关键词与日期检索、页码分页。
 *
 * 业务数据全部来自共享的 [ContributionUiStateHolder]；卡片点击 / 长按复用原版
 * `AuditInbox` / `WikiLinks` / `ContributionActions`，不另写一套行为。
 */
@Composable
internal fun CouiContributionPage(
    scope: CouiPageContentScope,
    holder: ContributionUiStateHolder,
    listState: LazyListState,
    leftListState: LazyListState = rememberLazyListState(),
    snackbarHostState: io.github.suqi8.coui.kmp.basic.SnackbarHostState,
    chromeState: ContributionChromeState = remember { ContributionChromeState() },
    onOpenAudioPreview: ((AudioPreviewRequest) -> Unit)? = null,
) {
    val context = LocalContext.current
    val focusManager = androidx.compose.ui.platform.LocalFocusManager.current
    val coroutineScope = rememberCoroutineScope()
    val useTwoPane = com.auramusic.wiki.classic.coui.couiUseTwoPane()
    var twoPaneRightTwoCol by remember { mutableStateOf(false) }
    LaunchedEffect(useTwoPane) {
        if (useTwoPane) {
            chromeState.isFilterPinned = false
        } else {
            chromeState.twoPaneLeftOffsetDp = 0.dp
            twoPaneRightTwoCol = false
        }
    }
    LaunchedEffect(Unit) { holder.ensureLoaded(context) }
    // 使用 snapshotFlow 监听滚动起止，杜绝组合期读取 isScrollInProgress 导致每次起滑/停滑触发整页重组
    LaunchedEffect(listState, leftListState) {
        snapshotFlow { listState.isScrollInProgress || leftListState.isScrollInProgress }.collect { scrolling ->
            if (scrolling) focusManager.clearFocus()
        }
    }
    // 原版 reload() / navigateToPage()：换筛选条件或翻页都回到列表顶部并恢复大标题（同一代次只消费一次）
    var pendingTopResetOnData by remember { mutableStateOf(false) }
    LaunchedEffect(holder.scrollResetToken) {
        if (holder.consumeScrollReset()) {
            pendingTopResetOnData = true
            chromeState.statusRowCollapsed = false
            chromeState.isFilterPinned = false
            scope.scrollBehavior.state.heightOffset = 0f
            scope.scrollBehavior.state.contentOffset = 0f
            listState.scrollToItem(0, 0)
        }
    }
    LaunchedEffect(pendingTopResetOnData, holder.items) {
        if (pendingTopResetOnData && holder.items.isNotEmpty() && holder.focusTargetKey == null) {
            pendingTopResetOnData = false
            chromeState.statusRowCollapsed = false
            chromeState.isFilterPinned = false
            scope.scrollBehavior.state.heightOffset = 0f
            scope.scrollBehavior.state.contentOffset = 0f
            listState.scrollToItem(0, 0)
        }
    }

    // 显示设置里的三张顶部卡片与搜索布局都是原版已有的开关，这里必须即时跟随
    var displayTick by remember { mutableIntStateOf(0) }
    DisposableEffect(context) {
        val prefs = WikiPrefs.get(context)
        val listener = android.content.SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            if (
                key == WikiPrefs.KEY_SHOW_TRANSPORT_CARD ||
                key == WikiPrefs.KEY_SHOW_ACCOUNT_CARD ||
                key == WikiPrefs.KEY_SHOW_SEARCH ||
                key == WikiPrefs.KEY_SEARCH_LAYOUT ||
                key == WikiPrefs.KEY_SHOW_COVERS ||
                key == WikiPrefs.KEY_CARD_ACTIONS
            ) {
                displayTick++
            }
        }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        onDispose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }
    val showTransport = remember(displayTick) { WikiPrefs.showTransportCard(context) }
    val showAccount = remember(displayTick) { WikiPrefs.showAccountCard(context) }
    val showSearch = remember(displayTick) { WikiPrefs.showContributionSearch(context) }
    val compactSearch = remember(displayTick) { WikiPrefs.compactSearchLayout(context) }
    // 提升到列表层读取一次，避免每张卡片入屏时重复查 3 次 SharedPreferences 与重复创建 haptic
    val showCovers = remember(displayTick) { WikiPrefs.showContributionCovers(context) }
    val leftSwipeAction = remember(displayTick) { WikiPrefs.cardAction(context, ContributionGesture.SWIPE_LEFT) }
    val rightSwipeAction = remember(displayTick) { WikiPrefs.cardAction(context, ContributionGesture.SWIPE_RIGHT) }
    val rawHaptic = io.github.suqi8.coui.kmp.utils.rememberCouiHaptic()
    val haptic: (io.github.suqi8.coui.kmp.utils.CouiHapticEffect) -> Unit = remember(context, rawHaptic) {
        { effect ->
            if (HapticsManager.sceneEnabled(context, WikiPrefs.KEY_HAPTIC_SCENE_GESTURE)) rawHaptic(effect)
        }
    }

    var datePickStage by remember { mutableIntStateOf(0) }
    var datePickValue by remember { mutableStateOf(dateValueOf(0L)) }
    var pendingFrom by remember { mutableStateOf(0L) }
    var confirmLogout by remember { mutableStateOf(false) }
    var previewItem by remember { mutableStateOf<Contribution?>(null) }
    // COUI 音频预览队列（曲目列表 + 起始下标 + 可选专辑上下文）；null 表示抽屉关闭
    var audioRequest by remember {
        mutableStateOf<AudioPreviewRequest?>(null)
    }
    // COUI 评论抽屉请求；null 表示抽屉关闭
    var commentRequest by remember {
        mutableStateOf<CommentRequest?>(null)
    }

    val showMessage: (String) -> Unit = { text ->
        coroutineScope.launch { snackbarHostState.showSnackbar(text) }
    }

    /** 打开 COUI 音频预览：单曲直接入队，专辑通过 AlbumTargetResolver 自动定位已入库专辑并取完整曲目。 */
    val openAudioPreview: (Contribution) -> Unit = { item ->
        val id = WikiIdParser.parse(item.targetId)
        if (!ContributionActions.isPlayable(item)) {
            showMessage(ContributionActions.unplayableReason(context, item))
        } else if (id <= 0L && AlbumTargetResolver.cachedAlbumId(item) <= 0L) {
            showMessage(ContributionActions.unplayableReason(context, item))
        } else if (ContributionActions.isAlbumTarget(item)) {
            coroutineScope.launch {
                val outcome = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                    try {
                        Result.success(AlbumTargetResolver.resolveAlbumDetail(context, item, Http.CancelToken()))
                    } catch (e: Exception) {
                        Result.failure(e)
                    }
                }
                outcome.onSuccess { detail ->
                    val req = AudioPreviewRequest(
                        tracks = detail.tracks.map {
                            AudioPreviewController.Track(it.id, it.name, it.artist, detail.coverUrl)
                        },
                        startIndex = 0,
                        albumId = detail.id,
                        albumName = item.displayName().ifBlank { detail.name },
                    )
                    if (onOpenAudioPreview != null) onOpenAudioPreview(req) else audioRequest = req
                }.onFailure { err ->
                    val reason = err.message?.trim().orEmpty()
                        .ifEmpty { context.getString(R.string.playlist_error) }
                    showMessage(context.getString(R.string.album_tracks_failed, reason))
                }
            }
        } else {
            val req = AudioPreviewRequest(
                tracks = listOf(
                    AudioPreviewController.Track(
                        id,
                        item.displayName(),
                        item.displayArtist(),
                        item.coverUrl.orEmpty(),
                    ),
                ),
                startIndex = 0,
            )
            if (onOpenAudioPreview != null) onOpenAudioPreview(req) else audioRequest = req
        }
    }

    // 未读集合与轮廓光开关均实时监听，确保点开卡片/全部已读/后台推送到达后立即更新描边与「新」胶囊
    var inboxTick by remember { mutableIntStateOf(0) }
    val handledExternalSeq = remember { longArrayOf(AuditInbox.externalNewResultSeq()) }
    DisposableEffect(Unit) {
        val listener = AuditInbox.Listener {
            inboxTick++
            val seq = AuditInbox.externalNewResultSeq()
            if (seq > handledExternalSeq[0]) {
                handledExternalSeq[0] = seq
                holder.onExternalAuditResult(context)
            } else {
                holder.resortForUnread(context)
            }
        }
        AuditInbox.addListener(listener)
        onDispose { AuditInbox.removeListener(listener) }
    }
    val unread = remember(holder.items, inboxTick) {
        if (holder.items.isEmpty()) emptySet() else AuditInbox.unreadKeys(context)
    }
    val rimLightEnabled = remember(displayTick) { AppearanceManager.couiRimLightEnabled(context) }
    val onPreviewCard: (Contribution) -> Unit = remember { { previewItem = it } }
    val onAudioPreviewCard: (Contribution) -> Unit = remember(context) { openAudioPreview }
    val onOpenCommentCard: (CommentRequest) -> Unit = remember { { commentRequest = it } }
    val bgColor = COUITheme.colorScheme.background
    val cardBgRaw = COUITheme.colorScheme.cardBackground
    val dividerColor = COUITheme.colorScheme.divider
    val isDarkTheme = COUITheme.colorScheme.isDark
    val opaqueCardColor = remember(cardBgRaw, bgColor) { cardBgRaw.compositeOver(bgColor) }
    // 遵循 COUI「轮廓光」偏好：开启时用 0.75dp 贴合超椭圆的细微轮廓描边，关闭时保持纯净无描边
    val cardRimColor = remember(dividerColor, isDarkTheme) {
        if (isDarkTheme) Color.White.copy(alpha = 0.08f) else dividerColor.copy(alpha = 0.55f)
    }
    val primaryColor = COUITheme.colorScheme.primary
    val greenColor = COUITheme.colorScheme.green
    val container4Color = COUITheme.colorScheme.container4
    val leftPanelBg = remember(primaryColor, bgColor) {
        primaryColor.copy(alpha = 0.24f).compositeOver(bgColor)
    }
    val rightPanelBg = remember(greenColor, bgColor) {
        greenColor.copy(alpha = 0.22f).compositeOver(bgColor)
    }
    val disabledPanelBg = remember(container4Color, bgColor) {
        container4Color.compositeOver(bgColor)
    }
    val themeColors = COUITheme.colorScheme
    val themeTextStyles = COUITheme.textStyles
    val unknownTimeText = stringResource(R.string.unknown_time)
    val newBadgeText = stringResource(R.string.msg_new_badge)
    val cardStyles = remember(
        themeColors,
        themeTextStyles,
        opaqueCardColor,
        cardRimColor,
        leftPanelBg,
        rightPanelBg,
        disabledPanelBg,
        unknownTimeText,
        newBadgeText,
    ) {
        ContributionCardStyles(
            colors = themeColors,
            titleStyle = themeTextStyles.bodyL.copy(
                fontFamily = ClassicDisplayFontFamily,
                color = themeColors.labelPrimary,
            ),
            artistStyle = themeTextStyles.bodyS.copy(
                fontFamily = ClassicDisplayFontFamily,
                color = themeColors.labelSecondary,
            ),
            timeStyle = themeTextStyles.bodyXS.copy(
                color = themeColors.labelSecondary,
            ),
            badgeBaseStyle = themeTextStyles.bodyXS,
            typeBadgeStyle = themeTextStyles.bodyXS.copy(color = themeColors.labelSecondary),
            newBadgeStyle = themeTextStyles.bodyXS.copy(color = themeColors.primary),
            newBadgeBg = themeColors.primary.copy(alpha = if (themeColors.isDark) 0.24f else 0.14f),
            unreadStrokeColor = themeColors.primary.copy(alpha = if (themeColors.isDark) 0.85f else 0.72f),
            opaqueCardColor = opaqueCardColor,
            cardRimColor = cardRimColor,
            leftPanelBg = leftPanelBg,
            rightPanelBg = rightPanelBg,
            disabledPanelBg = disabledPanelBg,
            unknownTimeText = unknownTimeText,
            newBadgeText = newBadgeText,
        )
    }
    val isListScrolling = remember(listState) { { listState.isScrollInProgress } }
    val stableItems = remember(holder.items, holder.coverVersion) {
        holder.items.map { item ->
            val typeRes = NetEaseWikiClient.typeLabelRes(item.routeType())
            val typeLabel = if (typeRes != 0) context.getString(typeRes) else ""
            StableContribution(
                raw = item,
                stableKey = item.stableKey(),
                listKey = item.stableKey() + "#" + (if (item.type > 0) item.type else item.sourceType),
                coverUrl = item.coverUrl.orEmpty(),
                displayName = item.displayName(),
                artistName = item.artistName.orEmpty(),
                statusName = Contribution.statusName(item.status),
                typeLabel = typeLabel,
                formattedTime = if (item.createTime > 0) formatTime(item.createTime) else null,
            )
        }
    }

    // 吸顶筛选栏位于顶部可选卡片（通道 / 账号 / 搜索）之后，保持原版布局顺序：
    // 内联 filter_header 滚至顶栏底边时无缝切换至位于 TopAppBar 之上的 topOverlay 吸顶（0px 跳变、绝不切头）；
    // 吸顶后下滑累计 84dp 收起副状态栏与分页器，上滑 36dp 或取消吸顶时展开。
    val filterHeaderIndex = (if (showTransport) 1 else 0) +
        (if (showAccount) 1 else 0) +
        (if (showSearch) 1 else 0)
    // 内联 ↔ 吸顶切换瞬间同步主/副标签栏的横向滚动偏移，彻底消除吸顶时标签栏跳回最左侧的问题
    LaunchedEffect(chromeState.isFilterPinned) {
        if (chromeState.isFilterPinned) {
            chromeState.pinnedTypeScrollState.scrollTo(chromeState.inlineTypeScrollState.value)
            chromeState.pinnedStatusScrollState.scrollTo(chromeState.inlineStatusScrollState.value)
        } else {
            chromeState.inlineTypeScrollState.scrollTo(chromeState.pinnedTypeScrollState.value)
            chromeState.inlineStatusScrollState.scrollTo(chromeState.pinnedStatusScrollState.value)
        }
    }

    // 定位跳转脉冲强调（整页只维护 1 对 Animatable，杜绝为列表每张卡片分配 Animatable 与 LaunchedEffect 协程）
    val activePulseScale = remember { Animatable(1f) }
    val activePulseAlpha = remember { Animatable(0f) }
    LaunchedEffect(holder.pulseToken) {
        val key = holder.pulseKey
        val token = holder.pulseToken
        if (token > 0 && key != null) {
            haptic(io.github.suqi8.coui.kmp.utils.CouiHapticEffect.Switch)
            activePulseAlpha.snapTo(1f)
            activePulseScale.animateTo(1.025f, tween(durationMillis = 140))
            activePulseScale.animateTo(1f, tween(durationMillis = 220))
            delay(1200L)
            activePulseAlpha.animateTo(0f, tween(durationMillis = 460))
            holder.clearPulseIfMatches(key, token)
        }
    }

    // 定位跳转：一次性消费 focusTargetKey；远距离先预跳到目标附近再短距顺滑滚入，
    // 彻底消除跨十余张卡片触发大面积封面解码与模糊重建掉帧，且滚动静止后再播脉冲强调。
    val isWideContrib = com.auramusic.wiki.classic.coui.couiContributionColumns() >= 2
    val focusDensity = androidx.compose.ui.platform.LocalDensity.current
    LaunchedEffect(holder.focusTargetToken, holder.items, useTwoPane, isWideContrib, twoPaneRightTwoCol) {
        val targetKey = holder.focusTargetKey ?: return@LaunchedEffect
        val itemIdx = holder.items.indexOfFirst { it.stableKey() == targetKey }
        if (itemIdx >= 0) {
            val consumedKey = holder.consumeFocusTarget() ?: return@LaunchedEffect
            val activeTwoCol = if (useTwoPane) twoPaneRightTwoCol else isWideContrib
            val rowIdx = if (activeTwoCol) itemIdx / 2 else itemIdx
            val totalRows = if (activeTwoCol) (holder.items.size + 1) / 2 else holder.items.size
            val lazyIdx = if (useTwoPane) rowIdx else filterHeaderIndex + 1 + rowIdx
            val maxIdx = (if (useTwoPane) totalRows - 1 else filterHeaderIndex + totalRows).coerceAtLeast(0)
            val safeTopOffsetPx = with(focusDensity) { (if (useTwoPane) 16.dp else 104.dp).roundToPx() }
            chromeState.statusRowCollapsed = false
            val currentFirst = listState.firstVisibleItemIndex
            if (abs(lazyIdx - currentFirst) > 5) {
                val jumpIdx = if (lazyIdx > currentFirst) {
                    (lazyIdx - 3).coerceAtLeast(0)
                } else {
                    (lazyIdx + 3).coerceAtMost(maxIdx)
                }
                listState.scrollToItem(index = jumpIdx, scrollOffset = 0)
            }
            listState.animateScrollToItem(index = lazyIdx, scrollOffset = -safeTopOffsetPx)
            holder.triggerPulse(consumedKey)
        }
    }
    val density = androidx.compose.ui.platform.LocalDensity.current
    val chipsHidePx = with(density) { 84.dp.toPx() }
    val chipsShowPx = with(density) { 36.dp.toPx() }
    val itemStepPx = with(density) { 48.dp.toPx() }
    val topExtraPadPx = with(density) { 12.dp.roundToPx() }
    LaunchedEffect(listState, useTwoPane, filterHeaderIndex, chipsHidePx, chipsShowPx, topExtraPadPx) {
        var prevIndex = listState.firstVisibleItemIndex
        var prevOffset = listState.firstVisibleItemScrollOffset
        var accumDown = 0f
        var accumUp = 0f
        snapshotFlow {
            val firstIdx = listState.firstVisibleItemIndex
            val firstOff = listState.firstVisibleItemScrollOffset
            val pinned = if (useTwoPane) {
                false
            } else if (firstIdx > filterHeaderIndex) {
                true
            } else {
                val headerItem = listState.layoutInfo.visibleItemsInfo.firstOrNull { it.key == "filter_header" }
                headerItem != null && headerItem.offset <= -topExtraPadPx
            }
            // 将 idx / off / pinned 压缩进单个 Long 避免每帧堆分配 Triple
            ((firstIdx.toLong() and 0xFFFFFFL) shl 40) or
                ((firstOff.toLong() and 0x7FFFFFFFL) shl 8) or
                (if (pinned) 1L else 0L)
        }.collect { packed ->
            val idx = ((packed ushr 40) and 0xFFFFFFL).toInt()
            val off = ((packed ushr 8) and 0x7FFFFFFFL).toInt()
            val pinned = (packed and 1L) != 0L
            if (chromeState.isFilterPinned != pinned) {
                chromeState.isFilterPinned = pinned
            }
            val allowAutoHide = if (useTwoPane) (idx > 0 || off > topExtraPadPx) else pinned
            if (!allowAutoHide) {
                if (chromeState.statusRowCollapsed) chromeState.statusRowCollapsed = false
                accumDown = 0f
                accumUp = 0f
            } else {
                val delta = when {
                    idx == prevIndex -> (off - prevOffset).toFloat()
                    idx > prevIndex -> itemStepPx
                    else -> -itemStepPx
                }
                if (delta > 0f) {
                    accumDown += delta
                    accumUp = 0f
                    if (!chromeState.statusRowCollapsed && accumDown >= chipsHidePx) {
                        chromeState.statusRowCollapsed = true
                        accumDown = 0f
                    }
                } else if (delta < 0f) {
                    accumUp += -delta
                    accumDown = 0f
                    if (chromeState.statusRowCollapsed && accumUp >= chipsShowPx) {
                        chromeState.statusRowCollapsed = false
                        accumUp = 0f
                    }
                }
            }
            prevIndex = idx
            prevOffset = off
        }
    }

    // 原版用 SwipeRefreshLayout 下拉刷新：这里用 COUI 的 PullToRefresh 还原同一手势，
    // 拖动反馈 / 刷新进度 / 完成后收起都由组件负责，不再在顶栏额外放刷新按钮。
    // 页面选择器已提升至 CouiMainShell 的 bottomBar（layerBackdrop 外），获取真实 COUI 17 模糊材质。
    val renderContributionFeed: LazyListScope.(Boolean) -> Unit = { twoColCards ->
        when {
            holder.notLoggedIn -> item(key = "not_logged_in") {
                EmptyState(
                    title = stringResource(R.string.contrib_error_title),
                    subtitle = stringResource(R.string.contrib_error_not_logged_in),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 24.dp, vertical = 48.dp),
                )
            }

            holder.loading && holder.items.isEmpty() -> item(key = "loading") {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 220.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    CouiCornerDotsIndicator(
                        active = true,
                        state = if (holder.searching) {
                            com.auramusic.wiki.classic.coui.CouiDotsState.Searching
                        } else {
                            com.auramusic.wiki.classic.coui.CouiDotsState.Reading
                        },
                        size = 28.dp,
                    )
                    if (holder.searching) {
                        Spacer(Modifier.height(12.dp))
                        Text(
                            text = holder.searchLabel.orEmpty(),
                            style = COUITheme.textStyles.bodyS,
                            color = COUITheme.colorScheme.labelSecondary,
                        )
                    }
                }
            }

            holder.errorText != null && holder.items.isEmpty() -> item(key = "error") {
                EmptyState(
                    title = stringResource(R.string.contrib_error_title),
                    subtitle = holder.errorText,
                    actionText = stringResource(R.string.coui_retry),
                    onActionClick = { holder.retry(context) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 24.dp, vertical = 48.dp),
                )
            }

            holder.items.isEmpty() -> item(key = "empty") {
                val searchingEmpty = holder.searching || holder.searchLabel != null
                EmptyState(
                    title = stringResource(
                        if (searchingEmpty) R.string.contrib_search_empty_title
                        else R.string.contrib_empty_title,
                    ),
                    subtitle = stringResource(
                        if (searchingEmpty) R.string.contrib_search_empty_desc
                        else R.string.contrib_empty_desc,
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 24.dp, vertical = 48.dp),
                )
            }

            else -> if (!twoColCards) {
                itemsIndexed(
                    stableItems,
                    // key 里带上条目自身真实类型：不同筛选条件下同一记录不会被复用成旧类型的卡片
                    key = { _, it -> it.listKey },
                    contentType = { _, _ -> "contribution_card" },
                ) { _, wrapped ->
                    val itemKey = wrapped.stableKey
                    val isPulsing = holder.pulseKey == itemKey
                    ContributionCard(
                        wrapped = wrapped,
                        unread = unread.contains(itemKey),
                        pulseScale = if (isPulsing) activePulseScale.value else 1f,
                        pulseAlpha = if (isPulsing) activePulseAlpha.value else 0f,
                        showCover = showCovers,
                        rimLightEnabled = rimLightEnabled,
                        leftAction = leftSwipeAction,
                        rightAction = rightSwipeAction,
                        styles = cardStyles,
                        coroutineScope = coroutineScope,
                        haptic = haptic,
                        isListScrolling = isListScrolling,
                        onPreview = onPreviewCard,
                        onAudioPreview = onAudioPreviewCard,
                        onOpenComment = onOpenCommentCard,
                    )
                }
            } else {
                val pairCount = (stableItems.size + 1) / 2
                items(
                    count = pairCount,
                    key = { rowIdx -> "row2_${stableItems[rowIdx * 2].listKey}" },
                    contentType = { "contribution_row_2col" },
                ) { rowIdx ->
                    val left = stableItems[rowIdx * 2]
                    val right = stableItems.getOrNull(rowIdx * 2 + 1)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(0.dp),
                    ) {
                        Box(Modifier.weight(1f).clipToBounds()) {
                            val leftKey = left.stableKey
                            val leftPulsing = holder.pulseKey == leftKey
                            ContributionCard(
                                wrapped = left,
                                unread = unread.contains(leftKey),
                                pulseScale = if (leftPulsing) activePulseScale.value else 1f,
                                pulseAlpha = if (leftPulsing) activePulseAlpha.value else 0f,
                                showCover = showCovers,
                                rimLightEnabled = rimLightEnabled,
                                leftAction = leftSwipeAction,
                                rightAction = rightSwipeAction,
                                styles = cardStyles,
                                coroutineScope = coroutineScope,
                                haptic = haptic,
                                isListScrolling = isListScrolling,
                                onPreview = onPreviewCard,
                                onAudioPreview = onAudioPreviewCard,
                                onOpenComment = onOpenCommentCard,
                            )
                        }
                        Box(Modifier.weight(1f).clipToBounds()) {
                            if (right != null) {
                                val rightKey = right.stableKey
                                val rightPulsing = holder.pulseKey == rightKey
                                ContributionCard(
                                    wrapped = right,
                                    unread = unread.contains(rightKey),
                                    pulseScale = if (rightPulsing) activePulseScale.value else 1f,
                                    pulseAlpha = if (rightPulsing) activePulseAlpha.value else 0f,
                                    showCover = showCovers,
                                    rimLightEnabled = rimLightEnabled,
                                    leftAction = leftSwipeAction,
                                    rightAction = rightSwipeAction,
                                    styles = cardStyles,
                                    coroutineScope = coroutineScope,
                                    haptic = haptic,
                                    isListScrolling = isListScrolling,
                                    onPreview = onPreviewCard,
                                    onAudioPreview = onAudioPreviewCard,
                                    onOpenComment = onOpenCommentCard,
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    Box(Modifier.fillMaxSize()) {
        val pullState = rememberPullToRefreshState()
        val listContentAlpha = animateFloatAsState(
            targetValue = if (holder.loading && !holder.refreshing && holder.items.isNotEmpty()) 0.62f else 1f,
            animationSpec = tween(durationMillis = 180),
            label = "contribListAlpha",
        )
        if (useTwoPane) {
            val leftPanePadding = remember(scope.contentPadding) {
                SplitPaneContentPadding(scope.contentPadding, keepStart = true, keepEnd = false, extraBottom = 16.dp)
            }
            val rightPanePadding = remember(scope.contentPadding) {
                SplitPaneContentPadding(scope.contentPadding, keepStart = false, keepEnd = true, extraBottom = 72.dp)
            }
            BoxWithConstraints(Modifier.fillMaxSize()) {
                val rowMaxW = minOf(maxWidth, 1240.dp)
                val leftW = com.auramusic.wiki.classic.coui.couiContribTwoPaneLeftWidth(rowMaxW.value.toInt())
                val rightW = (rowMaxW - leftW).coerceAtLeast(240.dp)
                val rightTwoCol = rightW >= 600.dp
                LaunchedEffect(leftW, rightTwoCol) {
                    chromeState.twoPaneLeftOffsetDp = leftW
                    twoPaneRightTwoCol = rightTwoCol
                }
                Row(
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .widthIn(max = 1240.dp)
                        .fillMaxSize(),
                ) {
                    LazyColumn(
                        state = leftListState,
                        modifier = Modifier
                            .width(leftW)
                            .fillMaxHeight()
                            .couiPageScroll(scope),
                        contentPadding = leftPanePadding,
                        flingBehavior = rememberCOUIFlingBehavior(),
                    ) {
                        if (showTransport) {
                            item(key = "transport_2p") {
                                TransportCard(holder, context, compactPane = true)
                            }
                        }
                        if (showAccount) {
                            item(key = "account_2p") {
                                AccountCard(
                                    holder = holder,
                                    onAction = {
                                        context.startActivity(android.content.Intent(context, LoginActivity::class.java))
                                    },
                                    onLogoutRequest = { confirmLogout = true },
                                    compactPane = true,
                                )
                            }
                        }
                        if (showSearch) {
                            item(key = "search_2p") {
                                if (compactSearch) {
                                    CompactSearchRow(
                                        holder = holder,
                                        onPickDate = {
                                            pendingFrom = holder.dateFrom
                                            datePickValue = dateValueOf(holder.dateFrom)
                                            datePickStage = 1
                                        },
                                        onSearch = { holder.applySearch(context) },
                                        onReset = { holder.resetSearch(context) },
                                        compactPane = true,
                                    )
                                } else {
                                    SearchCard(
                                        holder = holder,
                                        onPickDate = {
                                            pendingFrom = holder.dateFrom
                                            datePickValue = dateValueOf(holder.dateFrom)
                                            datePickStage = 1
                                        },
                                        onSearch = { holder.applySearch(context) },
                                        onReset = { holder.resetSearch(context) },
                                        compactPane = true,
                                    )
                                }
                            }
                        }
                        item(key = "filter_2p") {
                            ContributionTwoPaneFilterCard(
                                selectedType = holder.type,
                                selectedStatus = holder.status,
                                onSelectType = { holder.selectType(context, it) },
                                onSelectStatus = { holder.selectStatus(context, it) },
                            )
                        }
                    }

                    PullToRefresh(
                        isRefreshing = holder.refreshing,
                        onRefresh = { holder.refresh(context) },
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight(),
                        pullToRefreshState = pullState,
                    ) {
                        LazyColumn(
                            state = listState,
                            modifier = Modifier
                                .fillMaxSize()
                                .couiPageScroll(scope)
                                .graphicsLayer { alpha = listContentAlpha.value },
                            contentPadding = rightPanePadding,
                            flingBehavior = rememberCOUIFlingBehavior(),
                        ) {
                            renderContributionFeed(rightTwoCol)
                        }
                    }
                }
            }
        } else {
            val contribMaxW = com.auramusic.wiki.classic.coui.couiGridMaxWidth()
            PullToRefresh(
                isRefreshing = holder.refreshing,
                onRefresh = { holder.refresh(context) },
                modifier = Modifier.fillMaxSize(),
                pullToRefreshState = pullState,
            ) {
                Box(Modifier.fillMaxSize()) {
                    LazyColumn(
                        state = listState,
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .then(
                                if (contribMaxW != androidx.compose.ui.unit.Dp.Unspecified) {
                                    Modifier.widthIn(max = contribMaxW)
                                } else {
                                    Modifier
                                },
                            )
                            .couiPageScroll(scope)
                            .graphicsLayer { alpha = listContentAlpha.value },
                        // 页面选择器悬浮在底栏之上，额外留出它的 50dp + 8dp 间距 + 14dp 呼吸感，
                        // 保证最后一张卡片不会被选择器或底栏遮挡；使用懒读 PaddingValues 避免滚动时每帧整页重组。
                        contentPadding = rememberExtraBottomPadding(scope.contentPadding, 72.dp),
                        flingBehavior = rememberCOUIFlingBehavior(),
                    ) {
                        if (showTransport) {
                            item(key = "transport") {
                                TransportCard(holder, context)
                            }
                        }

                        if (showAccount) {
                            item(key = "account") {
                                AccountCard(
                                    holder = holder,
                                    onAction = {
                                        context.startActivity(android.content.Intent(context, LoginActivity::class.java))
                                    },
                                    onLogoutRequest = { confirmLogout = true },
                                )
                            }
                        }

                        if (showSearch) {
                            item(key = "search") {
                                if (compactSearch) {
                                    CompactSearchRow(
                                        holder = holder,
                                        onPickDate = {
                                            pendingFrom = holder.dateFrom
                                            datePickValue = dateValueOf(holder.dateFrom)
                                            datePickStage = 1
                                        },
                                        onSearch = { holder.applySearch(context) },
                                        onReset = { holder.resetSearch(context) },
                                    )
                                } else {
                                    SearchCard(
                                        holder = holder,
                                        onPickDate = {
                                            pendingFrom = holder.dateFrom
                                            datePickValue = dateValueOf(holder.dateFrom)
                                            datePickStage = 1
                                        },
                                        onSearch = { holder.applySearch(context) },
                                        onReset = { holder.resetSearch(context) },
                                    )
                                }
                            }
                        }

                        item(key = "filter_header") {
                            Box(
                                modifier = Modifier.graphicsLayer {
                                    // 吸顶后由最顶层 topOverlay（位于 TopAppBarGlow 之上、layerBackdrop 之外）接管，
                                    // 此处隐去避免重影，同时保持列表项高度稳定不跳动。
                                    alpha = if (chromeState.isFilterPinned) 0f else 1f
                                },
                            ) {
                                ContributionFilterBar(
                                    selectedType = holder.type,
                                    selectedStatus = holder.status,
                                    showStatusRow = true,
                                    pinned = false,
                                    typeScrollState = chromeState.inlineTypeScrollState,
                                    statusScrollState = chromeState.inlineStatusScrollState,
                                    onSelectType = { holder.selectType(context, it) },
                                    onSelectStatus = { holder.selectStatus(context, it) },
                                )
                            }
                        }

                        renderContributionFeed(isWideContrib)
                    }
                }
            }
        }
    }

    // 始终保持 OverlayDialog / OverlayBottomSheet 处于组合树内，由 `show` 参数驱动退出动画，
    // 彻底修复此前 `if (show)` 提前卸载导致抽屉/弹窗突然消失的问题。
    val dialogBlur = com.auramusic.wiki.classic.coui.panelBlur(
        io.github.suqi8.coui.kmp.blur.MaterialBlurDefaults::dialog,
    )
    OverlayDialog(
        show = confirmLogout,
        title = stringResource(R.string.login_logout_title),
        summary = stringResource(R.string.login_logout_msg),
        onDismissRequest = { confirmLogout = false },
        backgroundModifier = dialogBlur?.backgroundModifier ?: Modifier,
        backgroundColor = dialogBlur?.backgroundColor ?: io.github.suqi8.coui.kmp.layout.DialogDefaults.backgroundColor(),
        materialStroke = dialogBlur != null,
        content = {
            DialogButtonBar(
                negative = DialogButtonBarAction(
                    text = stringResource(R.string.back),
                    onClick = { confirmLogout = false },
                ),
                positive = DialogButtonBarAction(
                    text = stringResource(R.string.login_logout),
                    onClick = {
                        confirmLogout = false
                        SessionManager.clearAccountData(context)
                        SessionManager.clear(context)
                        AuditPollingService.stop(context)
                        holder.refreshAccount(context)
                        holder.refresh(context)
                        showMessage(context.getString(R.string.login_logout_done))
                    },
                ),
            )
        },
    )

    var lastPreviewItem by remember { mutableStateOf<Contribution?>(null) }
    if (previewItem != null) lastPreviewItem = previewItem
    lastPreviewItem?.let { currentPreview ->
        CouiContributionFormSheet(
            item = currentPreview,
            show = previewItem != null,
            onDismiss = { previewItem = null },
            onAudioPreview = { openAudioPreview(it) },
        )
    }

    var lastAudioRequest by remember {
        mutableStateOf<AudioPreviewRequest?>(null)
    }
    if (audioRequest != null) lastAudioRequest = audioRequest
    lastAudioRequest?.let { req ->
        val activity = context as? android.app.Activity
        CouiAudioPreviewSheet(
            tracks = req.tracks,
            startIndex = req.startIndex,
            show = audioRequest != null,
            albumId = req.albumId,
            albumName = req.albumName,
            onDismiss = { audioRequest = null },
            onAddToPlaylist = { track ->
                if (activity != null && track != null) {
                    PlaylistManager.addSong(activity, track.id, track.name)
                }
            },
            onAddAlbumToPlaylist = {
                if (activity != null && req.albumId > 0L) {
                    PlaylistManager.addAlbum(activity, req.albumId, req.albumName)
                }
            },
            onAddSelectedToPlaylist = { ids ->
                if (activity != null) {
                    PlaylistManager.addTracks(activity, ids, req.albumName)
                }
            },
            onComment = { reqComment ->
                audioRequest = null
                commentRequest = reqComment
            },
        )
    }

    var lastCommentRequest by remember { mutableStateOf<CommentRequest?>(null) }
    if (commentRequest != null) lastCommentRequest = commentRequest
    lastCommentRequest?.let { req ->
        CouiCommentSheet(
            request = req,
            show = commentRequest != null,
            onDismiss = { commentRequest = null },
            onShowMessage = showMessage,
        )
    }

    // 页码选择抽屉托管于透明边到边 Dialog（CouiBottomSheet），享有完整 120Hz 预测性返回联动
    val pagePickerListState = androidx.compose.foundation.lazy.rememberLazyListState()
    LaunchedEffect(chromeState.showPagePicker, holder.page) {
        if (chromeState.showPagePicker) {
            pagePickerListState.scrollToItem((holder.page - 1).coerceAtLeast(0))
        }
    }
    val pagePickerTitle = stringResource(R.string.contrib_page_info_full, holder.page, holder.totalPages, holder.total)
    CouiBottomSheet(
        show = chromeState.showPagePicker,
        title = pagePickerTitle,
        showInMaxHeight = false,
        showDragHandle = true,
        enablePullUp = false,
        onDismissRequest = { chromeState.showPagePicker = false },
        backgroundColor = io.github.suqi8.coui.kmp.layout.BottomSheetDefaults.backgroundColor(),
    ) {
        val pickerColors = COUITheme.colorScheme
        val navBottom = androidx.compose.foundation.layout.WindowInsets.navigationBars
            .asPaddingValues()
            .calculateBottomPadding()
        LazyColumn(
            state = pagePickerListState,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 420.dp)
                .couiSheetFadingEdges(pagePickerListState),
            contentPadding = PaddingValues(
                top = 4.dp,
                bottom = navBottom + 16.dp,
            ),
        ) {
            items(holder.totalPages) { index ->
                val pageNo = index + 1
                val isPageSelected = pageNo == holder.page
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .semantics { this.selected = isPageSelected }
                        .clickable {
                            chromeState.showPagePicker = false
                            holder.goToPage(context, pageNo)
                        }
                        .padding(horizontal = 24.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = context.getString(R.string.contrib_page_current, pageNo),
                        style = COUITheme.textStyles.bodyL,
                        color = if (isPageSelected) pickerColors.primary else pickerColors.labelPrimary,
                        modifier = Modifier.weight(1f),
                    )
                    if (isPageSelected) {
                        Icon(
                            imageVector = COUIIcons.Ok,
                            contentDescription = null,
                            tint = pickerColors.primary,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
            }
        }
    }

    val dateTitleRes = if (datePickStage == 2) {
        R.string.contrib_search_date_to
    } else {
        R.string.contrib_search_date_from
    }
    // 对照 ColorOS 17 与上传页：日期选择器支持纯数字直接输入（如 20261213 通过 VisualTransformation
    // 自动显示为 2026-12-13，零光标跳位），并与三列滚轮双向同步，同时关闭 enablePullUp 防止超限上拉露底。
    var dateInputText by remember(datePickStage) {
        mutableStateOf(
            String.format(
                java.util.Locale.US,
                "%04d%02d%02d",
                datePickValue.year,
                datePickValue.month,
                datePickValue.day,
            ),
        )
    }
    val dateInputInvalid = DateInputParser.isDefinitelyInvalid(dateInputText)
    CouiBottomSheet(
        show = datePickStage != 0,
        title = stringResource(dateTitleRes),
        showInMaxHeight = false,
        showDragHandle = true,
        enablePullUp = false,
        onDismissRequest = { datePickStage = 0 },
        backgroundColor = io.github.suqi8.coui.kmp.layout.BottomSheetDefaults.backgroundColor(),
    ) {
        val contribDateScrollState = rememberScrollState()
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .couiSheetBottomInsetPadding()
                .padding(horizontal = 20.dp)
                .padding(bottom = 16.dp),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = false)
                    .couiSheetFadingEdges(contribDateScrollState)
                    .verticalScroll(contribDateScrollState),
            ) {
                CouiRectTextField(
                    value = dateInputText,
                    onValueChange = { raw ->
                        val digits = DateInputParser.digitsOnly(raw)
                        dateInputText = digits
                        DateInputParser.parse(digits)?.let { parsed ->
                            datePickValue = io.github.suqi8.coui.kmp.basic.DateValue(
                                parsed.year,
                                parsed.month,
                                parsed.day,
                            )
                        }
                    },
                    cornerRadius = 16.dp,
                    useLabelAsPlaceholder = false,
                    label = stringResource(dateTitleRes),
                    singleLine = true,
                    showClearButton = true,
                    isError = dateInputInvalid,
                    visualTransformation = com.auramusic.wiki.classic.coui.CouiDateVisualTransformation,
                    keyboardOptions = KeyboardOptions(
                        keyboardType = androidx.compose.ui.text.input.KeyboardType.Number,
                    ),
                    modifier = Modifier.fillMaxWidth(),
                )
                if (dateInputInvalid) {
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = stringResource(R.string.au_date_invalid),
                        style = COUITheme.textStyles.bodyS,
                        color = COUITheme.colorScheme.error,
                        modifier = Modifier.padding(horizontal = 4.dp),
                    )
                }
                Spacer(Modifier.height(10.dp))
                io.github.suqi8.coui.kmp.basic.DatePicker(
                    value = datePickValue,
                    onValueChange = {
                        datePickValue = it
                        dateInputText = String.format(
                            java.util.Locale.US,
                            "%04d%02d%02d",
                            it.year,
                            it.month,
                            it.day,
                        )
                    },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            Spacer(Modifier.height(14.dp))
            DialogButtonBar(
                negative = DialogButtonBarAction(
                    text = stringResource(android.R.string.cancel),
                    onClick = { datePickStage = 0 },
                ),
                positive = DialogButtonBarAction(
                    text = stringResource(android.R.string.ok),
                    recommended = true,
                    onClick = {
                        if (dateInputInvalid) return@DialogButtonBarAction
                        DateInputParser.parse(dateInputText)?.let { parsed ->
                            datePickValue = io.github.suqi8.coui.kmp.basic.DateValue(
                                parsed.year,
                                parsed.month,
                                parsed.day,
                            )
                        }
                        if (datePickStage == 1) {
                            pendingFrom = localDayStartOf(datePickValue)
                            val nextVal = dateValueOf(
                                holder.dateTo.takeIf { it > 0 } ?: pendingFrom,
                            )
                            datePickValue = nextVal
                            dateInputText = String.format(
                                java.util.Locale.US,
                                "%04d%02d%02d",
                                nextVal.year,
                                nextVal.month,
                                nextVal.day,
                            )
                            datePickStage = 2
                        } else {
                            var from = pendingFrom
                            var to = localDayEndOf(datePickValue)
                            if (to < from) {
                                val swap = from
                                from = localDayStartOf(dateValueOf(to))
                                to = localDayEndOf(dateValueOf(swap))
                            }
                            holder.setDateRange(context, from, to)
                            datePickStage = 0
                            holder.applySearch(context)
                        }
                    },
                ),
            )
        }
    }
}

@Stable
private class SplitPaneContentPadding(
    private val base: PaddingValues,
    private val keepStart: Boolean,
    private val keepEnd: Boolean,
    private val extraBottom: Dp,
) : PaddingValues {
    override fun calculateLeftPadding(layoutDirection: LayoutDirection): Dp = when (layoutDirection) {
        LayoutDirection.Ltr -> if (keepStart) base.calculateLeftPadding(layoutDirection) else 0.dp
        LayoutDirection.Rtl -> if (keepEnd) base.calculateLeftPadding(layoutDirection) else 0.dp
    }

    override fun calculateTopPadding(): Dp = base.calculateTopPadding()

    override fun calculateRightPadding(layoutDirection: LayoutDirection): Dp = when (layoutDirection) {
        LayoutDirection.Ltr -> if (keepEnd) base.calculateRightPadding(layoutDirection) else 0.dp
        LayoutDirection.Rtl -> if (keepStart) base.calculateRightPadding(layoutDirection) else 0.dp
    }

    override fun calculateBottomPadding(): Dp = base.calculateBottomPadding() + extraBottom
}

/** 接口通道（原版：自动 / App eapi / 网页 weapi 单选）。 */
@Composable
private fun TransportCard(
    holder: ContributionUiStateHolder,
    context: Context,
    compactPane: Boolean = false,
) {
    Column {
        PreferenceCategory(title = stringResource(R.string.contrib_transport_title))
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = if (compactPane) 12.dp else 16.dp)
                .padding(bottom = if (compactPane) 8.dp else 12.dp),
        ) {
            CardListGroup {
                TransportMode.values().forEach { mode ->
                    item(key = mode.name) {
                        RadioButtonPreference(
                            title = stringResource(mode.labelRes()),
                            summary = if (mode == TransportMode.AUTO) {
                                stringResource(R.string.contrib_transport_desc)
                            } else {
                                null
                            },
                            selected = holder.transport == mode,
                            onClick = { holder.selectTransport(context, mode) },
                        )
                    }
                }
            }
        }
    }
}

/** 账号卡片（原版：头像 / 昵称 / UID / 统计 / 登录或退出）。 */
@Composable
private fun AccountCard(
    holder: ContributionUiStateHolder,
    onAction: () -> Unit,
    onLogoutRequest: () -> Unit,
    compactPane: Boolean = false,
) {
    val avatarSize = if (compactPane) 40.dp else 48.dp
    Column {
        if (!compactPane) {
            Text(
                text = stringResource(R.string.contrib_account_title),
                style = COUITheme.textStyles.headlineXS,
                color = COUITheme.colorScheme.labelPrimary,
                modifier = Modifier.padding(start = 20.dp, top = 4.dp, bottom = 8.dp),
            )
        }
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = if (compactPane) 12.dp else 16.dp)
                .padding(bottom = if (compactPane) 8.dp else 12.dp),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(if (compactPane) 12.dp else 16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (holder.loggedIn && holder.accountAvatar.isNotEmpty()) {
                    CouiCoverThumb(url = holder.accountAvatar, size = avatarSize, corner = avatarSize / 2)
                } else {
                    Icon(
                        imageVector = com.auramusic.wiki.classic.coui.CouiSemanticIcons.Account,
                        contentDescription = null,
                        tint = COUITheme.colorScheme.labelTertiary,
                        modifier = Modifier.size(avatarSize),
                    )
                }
                Spacer(Modifier.width(if (compactPane) 10.dp else 16.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        text = holder.accountName.ifBlank {
                            stringResource(
                                if (holder.loggedIn) R.string.login_account_unknown
                                else R.string.login_not_logged_in,
                            )
                        },
                        style = if (compactPane) COUITheme.textStyles.bodyM else COUITheme.textStyles.bodyL,
                        color = COUITheme.colorScheme.labelPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = if (holder.accountUid > 0) {
                            stringResource(R.string.contrib_uid, holder.accountUid.toString())
                        } else {
                            stringResource(R.string.contrib_uid_none)
                        },
                        style = if (compactPane) COUITheme.textStyles.bodyXS else COUITheme.textStyles.bodyS,
                        color = COUITheme.colorScheme.labelSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    holder.statsText?.let { stats ->
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = stats,
                            style = if (compactPane) COUITheme.textStyles.bodyXS else COUITheme.textStyles.bodyS,
                            color = COUITheme.colorScheme.labelTertiary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                Spacer(Modifier.width(if (compactPane) 6.dp else 8.dp))
                PageActionButton(
                    text = stringResource(
                        if (holder.loggedIn) R.string.login_logout else R.string.login_cookie_submit,
                    ),
                    kind = if (holder.loggedIn) PageActionKind.Neutral else PageActionKind.Primary,
                    small = true,
                    onClick = { if (holder.loggedIn) onLogoutRequest() else onAction() },
                )
            }
        }
    }
}

/** 精简长条搜索：输入框 + 日期筛选 + 搜索按钮压缩到一行（原版「精简长条」布局）。 */
@Composable
private fun CompactSearchRow(
    holder: ContributionUiStateHolder,
    onPickDate: () -> Unit,
    onSearch: () -> Unit,
    onReset: () -> Unit,
    compactPane: Boolean = false,
) {
    val focusManager = androidx.compose.ui.platform.LocalFocusManager.current
    val btnSize = if (compactPane) 36.dp else 42.dp
    val iconSize = if (compactPane) 18.dp else 20.dp
    val gap = if (compactPane) 6.dp else 8.dp
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = if (compactPane) 12.dp else 16.dp)
            .padding(bottom = if (compactPane) 8.dp else 4.dp),
    ) {
        Column(Modifier.padding(if (compactPane) 10.dp else 12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                CouiRectTextField(
                    value = holder.keyword,
                    onValueChange = { holder.keyword = it },
                    cornerRadius = 16.dp,
                    useLabelAsPlaceholder = false,
                    modifier = Modifier.weight(1f),
                    label = stringResource(R.string.contrib_search_compact_hint),
                    singleLine = true,
                    trailingIcon = {
                        // 紧凑内嵌重置按钮：避免大尺寸 IconButton 压线，且仅在有检索条件时凸显
                        if (holder.keyword.isNotEmpty() || holder.dateFrom > 0) {
                            CouiCircleIconButton(
                                onClick = onReset,
                                size = 28.dp,
                                tonal = true,
                                contentDescription = stringResource(R.string.contrib_search_reset),
                                modifier = Modifier.padding(end = 6.dp),
                            ) {
                                Icon(
                                    imageVector = com.auramusic.wiki.classic.coui.CouiSemanticIcons.Reset,
                                    contentDescription = null,
                                    tint = COUITheme.colorScheme.labelSecondary,
                                    modifier = Modifier.size(16.dp),
                                )
                            }
                        }
                    },
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = {
                        focusManager.clearFocus()
                        onSearch()
                    }),
                )
                Spacer(Modifier.width(gap))
                CouiCircleIconButton(
                    onClick = onPickDate,
                    size = btnSize,
                    tonal = holder.dateFrom <= 0,
                    containerColor = if (holder.dateFrom > 0) {
                        COUITheme.colorScheme.primary.copy(alpha = 0.16f)
                    } else {
                        Color.Unspecified
                    },
                    contentDescription = stringResource(R.string.contrib_search_date_title),
                ) {
                    Icon(
                        imageVector = COUIIcons.Months,
                        contentDescription = null,
                        tint = if (holder.dateFrom > 0) {
                            COUITheme.colorScheme.primary
                        } else {
                            COUITheme.colorScheme.labelSecondary
                        },
                        modifier = Modifier.size(iconSize),
                    )
                }
                Spacer(Modifier.width(gap))
                CouiCircleIconButton(
                    onClick = onSearch,
                    size = btnSize,
                    containerColor = COUITheme.colorScheme.primary,
                    contentDescription = stringResource(R.string.contrib_search_apply),
                ) {
                    Icon(
                        imageVector = COUIIcons.Search,
                        contentDescription = null,
                        tint = COUITheme.colorScheme.onPrimary,
                        modifier = Modifier.size(iconSize),
                    )
                }
            }
            holder.searchLabel?.let { label ->
                Spacer(Modifier.height(6.dp))
                Text(
                    text = label,
                    style = COUITheme.textStyles.bodyS,
                    color = COUITheme.colorScheme.labelSecondary,
                )
            }
        }
    }
}

/** 贡献搜索（原版普通布局：标题 / 说明 / 关键词 / 日期范围 / 重置 + 搜索 / 命中条数）。 */
@Composable
private fun SearchCard(
    holder: ContributionUiStateHolder,
    onPickDate: () -> Unit,
    onSearch: () -> Unit,
    onReset: () -> Unit,
    compactPane: Boolean = false,
) {
    val focusManager = androidx.compose.ui.platform.LocalFocusManager.current
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = if (compactPane) 12.dp else 16.dp)
            .padding(bottom = if (compactPane) 8.dp else 4.dp),
    ) {
        Column(Modifier.padding(if (compactPane) 12.dp else 16.dp)) {
            Text(
                text = stringResource(R.string.contrib_search_title),
                style = COUITheme.textStyles.headlineXS,
                color = COUITheme.colorScheme.labelPrimary,
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = stringResource(R.string.contrib_search_desc),
                style = COUITheme.textStyles.bodyS,
                color = COUITheme.colorScheme.labelTertiary,
            )
            Spacer(Modifier.height(12.dp))
            CouiRectTextField(
                value = holder.keyword,
                onValueChange = { holder.keyword = it },
                cornerRadius = 16.dp,
                useLabelAsPlaceholder = false,
                modifier = Modifier.fillMaxWidth(),
                label = stringResource(R.string.contrib_search_keyword_hint),
                singleLine = true,
                showClearButton = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = {
                    focusManager.clearFocus()
                    onSearch()
                }),
            )
            Spacer(Modifier.height(8.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onPickDate)
                    .padding(vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(R.string.contrib_search_date_label),
                    style = COUITheme.textStyles.bodyL,
                    color = COUITheme.colorScheme.labelPrimary,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    text = if (holder.dateFrom > 0 && holder.dateTo > 0) {
                        stringResource(
                            R.string.contrib_search_date_range,
                            formatDay(holder.dateFrom),
                            formatDay(holder.dateTo),
                        )
                    } else {
                        stringResource(R.string.contrib_search_date_none)
                    },
                    style = COUITheme.textStyles.bodyM,
                    color = if (holder.dateFrom > 0) {
                        COUITheme.colorScheme.primary
                    } else {
                        COUITheme.colorScheme.labelSecondary
                    },
                )
                Icon(
                    imageVector = COUIIcons.ChevronForward,
                    contentDescription = null,
                    tint = COUITheme.colorScheme.labelTertiary,
                    modifier = Modifier.size(20.dp),
                )
            }
            Spacer(Modifier.height(4.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PageActionButton(
                    text = stringResource(R.string.contrib_search_reset),
                    iconVector = com.auramusic.wiki.classic.coui.CouiSemanticIcons.Reset,
                    kind = PageActionKind.Neutral,
                    modifier = Modifier.weight(1f),
                    onClick = onReset,
                )
                PageActionButton(
                    text = stringResource(R.string.contrib_search_apply),
                    iconVector = com.auramusic.wiki.classic.coui.CouiSemanticIcons.Search,
                    kind = PageActionKind.Primary,
                    modifier = Modifier.weight(1f),
                    onClick = onSearch,
                )
            }
            holder.searchLabel?.let { label ->
                Spacer(Modifier.height(8.dp))
                Text(
                    text = label,
                    style = COUITheme.textStyles.bodyS,
                    color = COUITheme.colorScheme.labelSecondary,
                )
            }
        }
    }
}

/** 滑动限度 56dp（可从容单行容纳 4 字短标签与 20dp 图标），色块总宽 84dp（内侧 28dp 藏在卡片圆角下杜绝露底），越界缓冲 16dp，图标漂移 10dp。 */
private val SWIPE_TRAVEL = 56.dp
private val SWIPE_PANEL_WIDTH = 84.dp
private val SWIPE_OVERDRAG = 16.dp
private val SWIPE_ICON_DRIFT = 10.dp
private const val SWIPE_SETTLE_MS = 150

/**
 * 触发比例 0.98：原版 `ContributionAdapter.TRIGGER_PROGRESS` 定义。
 */
private const val SWIPE_TRIGGER_PROGRESS = 0.98f

/**
 * 拖动位移映射，与原版 `ContributionAdapter.applySwipeDrag` 完全一致：
 * 锁定单侧方向、封顶于 `max + overdragCap`（避免拖穿 64dp 色块露出底色），
 * 超过 `max` 后按对数阻力递增。
 */
private fun resistSwipe(raw: Float, direction: Int, max: Float, overdragCap: Float): Float {
    if (max <= 0f || direction == 0) return 0f
    val clamped = if (direction < 0) {
        raw.coerceIn(-(max + overdragCap), 0f)
    } else {
        raw.coerceIn(0f, max + overdragCap)
    }
    val magnitude = abs(clamped)
    if (magnitude <= max) return clamped
    val extra = magnitude - max
    val sign = if (clamped < 0f) -1f else 1f
    return sign * (max + max * 0.25f * ln(1f + extra / max))
}

/** 贡献卡片硬件加速圆角形状：背景与描边共用同一解析 RRect，Skia Vulkan 单次硬件 DRRect 绘制，零 RuntimeShader、零 SW Path Mask、零离屏层。 */
private val ContributionCardShape = RoundedCornerShape(24.dp)
private val ContributionCoverPlaceholderShape = RoundedCornerShape(12.dp)

/** 列表渲染期只读包装：预计算全部展示字段与键，滚动组合阶段零字符串拼接、零 SimpleDateFormat 格式化。 */
@Immutable
private data class StableContribution(
    val raw: Contribution,
    val stableKey: String,
    val listKey: String,
    val coverUrl: String,
    val displayName: String,
    val artistName: String,
    val statusName: String,
    val typeLabel: String,
    val formattedTime: String?,
)

/** 卡片层共享预合并样式包：彻底省去每张卡片 5 处 COUI Text 的 LocalTextStyle/TextStyle.merge 分配。 */
@Immutable
private class ContributionCardStyles(
    val colors: Colors,
    val titleStyle: TextStyle,
    val artistStyle: TextStyle,
    val timeStyle: TextStyle,
    val badgeBaseStyle: TextStyle,
    val typeBadgeStyle: TextStyle,
    val newBadgeStyle: TextStyle,
    val newBadgeBg: Color,
    val unreadStrokeColor: Color,
    val opaqueCardColor: Color,
    val cardRimColor: Color,
    val leftPanelBg: Color,
    val rightPanelBg: Color,
    val disabledPanelBg: Color,
    val unknownTimeText: String,
    val newBadgeText: String,
) {
    private val approvedPair = statusBadgeColors(Contribution.STATUS_APPROVED, colors)
    private val partialPair = statusBadgeColors(Contribution.STATUS_PARTIAL, colors)
    private val rejectedPair = statusBadgeColors(Contribution.STATUS_REJECTED, colors)
    private val pendingPair = statusBadgeColors(Contribution.STATUS_PENDING, colors)
    private val defaultPair = statusBadgeColors(-1, colors)

    private val approvedStyle = badgeBaseStyle.copy(color = approvedPair.second)
    private val partialStyle = badgeBaseStyle.copy(color = partialPair.second)
    private val rejectedStyle = badgeBaseStyle.copy(color = rejectedPair.second)
    private val pendingStyle = badgeBaseStyle.copy(color = pendingPair.second)
    private val defaultStyle = badgeBaseStyle.copy(color = defaultPair.second)

    fun statusBg(status: Int): Color = when (status) {
        Contribution.STATUS_APPROVED -> approvedPair.first
        Contribution.STATUS_PARTIAL -> partialPair.first
        Contribution.STATUS_REJECTED -> rejectedPair.first
        Contribution.STATUS_PENDING, Contribution.STATUS_AUDITING -> pendingPair.first
        else -> defaultPair.first
    }

    fun statusTextStyle(status: Int): TextStyle = when (status) {
        Contribution.STATUS_APPROVED -> approvedStyle
        Contribution.STATUS_PARTIAL -> partialStyle
        Contribution.STATUS_REJECTED -> rejectedStyle
        Contribution.STATUS_PENDING, Contribution.STATUS_AUDITING -> pendingStyle
        else -> defaultStyle
    }
}

/** 懒初始化卡片滑动状态：静止滚动零 Animatable、零 derivedStateOf 分配，仅在真正横滑时才按需实例化动画器。 */
@Stable
private class CardSwipeState {
    var offsetPx by mutableFloatStateOf(0f)
        private set
    var swipeSide by mutableIntStateOf(0)
        private set

    private var anim: Animatable<Float, *>? = null

    fun updateOffset(value: Float) {
        offsetPx = value
        val nextSide = when {
            value < -0.5f -> -1
            value > 0.5f -> 1
            else -> 0
        }
        if (nextSide != swipeSide) {
            swipeSide = nextSide
        }
    }

    suspend fun animateBack(from: Float) {
        val targetAnim = anim ?: Animatable(from).also { anim = it }
        targetAnim.snapTo(from)
        targetAnim.animateTo(0f, tween(durationMillis = SWIPE_SETTLE_MS)) {
            updateOffset(value)
        }
        updateOffset(0f)
    }
}

@Composable
private fun ContributionCard(
    wrapped: StableContribution,
    unread: Boolean,
    pulseScale: Float,
    pulseAlpha: Float,
    showCover: Boolean,
    rimLightEnabled: Boolean,
    leftAction: ContributionAction,
    rightAction: ContributionAction,
    styles: ContributionCardStyles,
    coroutineScope: kotlinx.coroutines.CoroutineScope,
    haptic: (io.github.suqi8.coui.kmp.utils.CouiHapticEffect) -> Unit,
    isListScrolling: () -> Boolean,
    onPreview: (Contribution) -> Unit,
    onAudioPreview: (Contribution) -> Unit,
    onOpenComment: (CommentRequest) -> Unit,
) {
    val item = wrapped.raw
    val itemKey = wrapped.stableKey
    val context = LocalContext.current
    val activity = context as? android.app.Activity
    val density = androidx.compose.ui.platform.LocalDensity.current
    val travelPx = with(density) { SWIPE_TRAVEL.toPx() }
    val overdragPx = with(density) { SWIPE_OVERDRAG.toPx() }

    val swipeState = remember(itemKey) { CardSwipeState() }
    val swipeSide = swipeState.swipeSide

    val markRead = {
        AuditInbox.markRead(context, itemKey)
    }
    /**
     * 手势分发：与原版 `ContributionAdapter.dispatch` 完全一致——
     * 先按用户配置取该手势绑定的动作，再执行；预览类动作用 COUI 面板承接。
     */
    val dispatch: (ContributionGesture) -> Unit = { gesture ->
        if (activity != null) {
            val action = WikiPrefs.cardAction(context, gesture)
            if (action != ContributionAction.NONE) {
                markRead()
                if (action == ContributionAction.FORM_PREVIEW) {
                    // 表单预览用 COUI 底部面板承接，语义与动作一致
                    onPreview(item)
                } else if (action == ContributionAction.AUDIO_PREVIEW) {
                    // 音频预览改用 COUI 播放器
                    onAudioPreview(item)
                } else if (action == ContributionAction.SMART_COMMENTS) {
                    CommentTargets.smartOf(
                        activity,
                        item,
                        object : CommentTargets.ResolvedCallback {
                            override fun onResolved(resolved: CommentTargets.ResolvedTarget?) {
                                val p = resolved?.primary
                                if (p == null) {
                                    Feedback.show(activity.window.decorView, R.string.comment_action_needs_commentable)
                                    return
                                }
                                val alt = resolved.alt
                                onOpenComment(
                                    CommentRequest(
                                        isAlbum = p.album,
                                        targetId = p.id,
                                        targetName = p.name,
                                        altIsAlbum = alt?.album,
                                        altTargetId = alt?.id ?: 0L,
                                        altTargetName = alt?.name.orEmpty(),
                                        albumTracks = resolved.albumTracks,
                                    ),
                                )
                            }

                            override fun onUnavailable(message: String) {
                                Feedback.showLong(activity.window.decorView, message)
                            }
                        },
                    )
                } else if (action == ContributionAction.ALBUM_COMMENTS) {
                    CommentTargets.albumOfAsync(
                        activity,
                        item,
                        object : CommentTargets.ResolvedCallback {
                            override fun onResolved(resolved: CommentTargets.ResolvedTarget?) {
                                val p = resolved?.primary
                                if (p == null) {
                                    Feedback.show(activity.window.decorView, R.string.action_needs_album)
                                    return
                                }
                                val alt = resolved.alt
                                onOpenComment(
                                    CommentRequest(
                                        isAlbum = true,
                                        targetId = p.id,
                                        targetName = p.name,
                                        altIsAlbum = alt?.album,
                                        altTargetId = alt?.id ?: 0L,
                                        altTargetName = alt?.name.orEmpty(),
                                        albumTracks = resolved.albumTracks,
                                    ),
                                )
                            }

                            override fun onUnavailable(message: String) {
                                Feedback.showLong(activity.window.decorView, message)
                            }
                        },
                    )
                } else if (action == ContributionAction.SONG_COMMENTS) {
                    CommentTargets.songOf(
                        activity,
                        item,
                        object : CommentTargets.Callback {
                            override fun onTarget(target: CommentTargets.Target?) {
                                if (target == null) {
                                    Feedback.show(activity.window.decorView, R.string.action_needs_song)
                                    return
                                }
                                onOpenComment(
                                    CommentRequest(
                                        isAlbum = false,
                                        targetId = target.id,
                                        targetName = target.name,
                                    ),
                                )
                            }

                            override fun onUnavailable(message: String) {
                                Feedback.showLong(activity.window.decorView, message)
                            }
                        },
                    )
                } else {
                    ContributionActions.perform(activity, activity.window.decorView, item, action)
                }
            }
        }
    }

    /**
     * 达到阈值：与原版 `ContributionAdapter.settleSwipe` 顺序完全一致——
     * 先触感反馈，再在 150ms 内平滑回弹归位 `0f`（色块内容同步淡出），归位后再执行动作，
     * 避免抽屉/提示在卡片歪斜时弹出。
     */
    val commitSwipe: (Int, Float) -> Unit = { direction, from ->
        val gesture = if (direction < 0) ContributionGesture.SWIPE_LEFT else ContributionGesture.SWIPE_RIGHT
        haptic(io.github.suqi8.coui.kmp.utils.CouiHapticEffect.Switch)
        coroutineScope.launch {
            swipeState.animateBack(from)
            dispatch(gesture)
        }
    }

    /** 未达阈值：从当前位置平滑回弹复位，不执行动作。 */
    val settleBack: (Float) -> Unit = { from ->
        coroutineScope.launch {
            swipeState.animateBack(from)
        }
    }

    // pointerInput 放在未平移的外层 Box 上（与原版 getRawX 一致），水平边距统一 16.dp 对齐顶部信息卡：
    // 避免 Card 自身 graphicsLayer.translationX 变化导致局部坐标回环抖动。
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .padding(bottom = 10.dp)
            .pointerInput(itemKey, activity, leftAction, rightAction) {
                if (activity == null) return@pointerInput
                val touchSlop = viewConfiguration.touchSlop
                val longPressMs = viewConfiguration.longPressTimeoutMillis
                val doubleTapMs = viewConfiguration.doubleTapTimeoutMillis
                var pendingTap = false
                var lastUpAt = 0L
                var pendingJob: kotlinx.coroutines.Job? = null

                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    // 列表仍在惯性滚动或首次按下已被父容器消费：本次手势只用于停住滚动，绝不触发单击或双击
                    if (isListScrolling() || down.isConsumed) {
                        pendingTap = false
                        pendingJob?.cancel()
                        pendingJob = null
                        return@awaitEachGesture
                    }
                    val startX = down.position.x
                    val startY = down.position.y
                    val downAt = down.uptimeMillis

                    // 双击窗口内再次按下：提交双击并吞掉本次手势
                    if (pendingTap && downAt - lastUpAt <= doubleTapMs) {
                        pendingTap = false
                        pendingJob?.cancel()
                        pendingJob = null
                        dispatch(ContributionGesture.DOUBLE_TAP)
                        var event: androidx.compose.ui.input.pointer.PointerEvent
                        do {
                            event = awaitPointerEvent()
                            event.changes.forEach { it.consume() }
                        } while (event.changes.any { it.pressed })
                        return@awaitEachGesture
                    }
                    // 双击窗口已过但延时任务还没跑：立即补发单击，避免丢点击
                    if (pendingTap) {
                        pendingTap = false
                        pendingJob?.cancel()
                        pendingJob = null
                        dispatch(ContributionGesture.TAP)
                    }

                    var longFired = false
                    var direction = 0 // 0 未定 / 1 横向 / 2 纵向
                    var swipeDir = 0 // -1 左滑 / +1 右滑（锁定单侧，反向拖动平滑回退至 0）
                    var draggingNow = false
                    var crossedThreshold = false
                    var cancelled = false
                    var maxTravel = 0f
                    val longPressJob = coroutineScope.launch {
                        // 多等一帧，确保越过系统长按阈值
                        delay(longPressMs + 16L)
                        if (direction == 0 && !longFired && !cancelled && !isListScrolling()) {
                            longFired = true
                            haptic(io.github.suqi8.coui.kmp.utils.CouiHapticEffect.Strength)
                            dispatch(ContributionGesture.LONG_PRESS)
                        }
                    }

                    while (true) {
                        val event = awaitPointerEvent()
                        // 多指触控直接作废当前单卡手势，防止缩放/误触回落为单击
                        if (event.changes.size > 1) {
                            cancelled = true
                            longPressJob.cancel()
                            if (draggingNow) settleBack(swipeState.offsetPx)
                            break
                        }
                        val change = event.changes.firstOrNull { it.id == down.id }
                        if (change == null) {
                            cancelled = true
                            longPressJob.cancel()
                            if (draggingNow) settleBack(swipeState.offsetPx)
                            break
                        }
                        val dx = change.position.x - startX
                        val dy = change.position.y - startY
                        val travel = kotlin.math.hypot(dx.toDouble(), dy.toDouble()).toFloat()
                        if (travel > maxTravel) maxTravel = travel

                        if (!change.pressed) {
                            longPressJob.cancel()
                            if (draggingNow) {
                                val value = swipeState.offsetPx
                                if (abs(value) >= travelPx * SWIPE_TRIGGER_PROGRESS) {
                                    commitSwipe(swipeDir, value)
                                } else {
                                    settleBack(value)
                                }
                            } else if (
                                !longFired &&
                                !cancelled &&
                                direction == 0 &&
                                !change.isConsumed &&
                                !isListScrolling() &&
                                maxTravel <= touchSlop
                            ) {
                                // 严格防误触：只有未被父滚动消费、全程位移 <= touchSlop、未长按/取消的真实点击才触发单击
                                if (WikiPrefs.cardAction(activity, ContributionGesture.DOUBLE_TAP) == ContributionAction.NONE) {
                                    dispatch(ContributionGesture.TAP)
                                } else {
                                    pendingTap = true
                                    lastUpAt = change.uptimeMillis
                                    pendingJob = coroutineScope.launch {
                                        delay(doubleTapMs + 16L)
                                        if (pendingTap) {
                                            pendingTap = false
                                            dispatch(ContributionGesture.TAP)
                                        }
                                    }
                                }
                            }
                            break
                        }

                        // 父滚动容器（或超限回弹）已消费移动事件：立即作废点击并交给列表，避免上划失效后回落单击
                        if (direction == 0 && (change.isConsumed || isListScrolling())) {
                            direction = 2
                            cancelled = true
                            longPressJob.cancel()
                            break
                        }

                        if (direction == 0 && !longFired) {
                            if (abs(dx) > touchSlop || abs(dy) > touchSlop) {
                                // 方向角保护：横向位移须明显大于纵向（1.25 倍）才进入横滑，防止对角线滚列表误触发横滑
                                if (abs(dx) > touchSlop && abs(dx) > abs(dy) * 1.25f) {
                                    direction = 1
                                    swipeDir = if (dx < 0) -1 else 1
                                    val action = if (swipeDir < 0) leftAction else rightAction
                                    longPressJob.cancel()
                                    if (action == ContributionAction.NONE) {
                                        cancelled = true
                                        var e: androidx.compose.ui.input.pointer.PointerEvent
                                        do {
                                            e = awaitPointerEvent()
                                            e.changes.forEach { it.consume() }
                                        } while (e.changes.any { it.pressed })
                                        return@awaitEachGesture
                                    }
                                    draggingNow = true
                                    swipeState.updateOffset(0f)
                                } else {
                                    // 纵向或斜向：立即交还列表，本卡片不再响应这次手势
                                    direction = 2
                                    cancelled = true
                                    longPressJob.cancel()
                                    break
                                }
                            }
                        }
                        if (draggingNow) {
                            change.consume()
                            val mapped = resistSwipe(dx, swipeDir, travelPx, overdragPx)
                            swipeState.updateOffset(mapped)
                            val reached = abs(mapped) >= travelPx * SWIPE_TRIGGER_PROGRESS
                            if (reached && !crossedThreshold) {
                                crossedThreshold = true
                                haptic(io.github.suqi8.coui.kmp.utils.CouiHapticEffect.Switch)
                            } else if (!reached) {
                                crossedThreshold = false
                            }
                        }
                    }
                }
            },
    ) {
        // 背景动作区：仅在发生横向位移时组合对应单侧色块（静止滚动零开销）
        if (swipeSide < 0) {
            val leftApplicable = remember(itemKey, leftAction) {
                ContributionActions.isApplicable(context, item, leftAction)
            }
            val currentOffset = swipeState.offsetPx
            Box(Modifier.matchParentSize()) {
                Row(
                    modifier = Modifier.matchParentSize(),
                    horizontalArrangement = Arrangement.End,
                ) {
                    val absOffset = (-currentOffset).coerceAtLeast(0f)
                    SwipeActionPanel(
                        action = leftAction,
                        applicable = leftApplicable,
                        progress = (absOffset / travelPx).coerceIn(0f, 1f),
                        overDragPx = maxOf(0f, absOffset - travelPx) / 2f,
                        accent = styles.colors.primary,
                        background = styles.leftPanelBg,
                        disabledBackground = styles.disabledPanelBg,
                        alignToEnd = true,
                    )
                }
            }
        } else if (swipeSide > 0) {
            val rightApplicable = remember(itemKey, rightAction) {
                ContributionActions.isApplicable(context, item, rightAction)
            }
            val currentOffset = swipeState.offsetPx
            Box(Modifier.matchParentSize()) {
                Row(
                    modifier = Modifier.matchParentSize(),
                    horizontalArrangement = Arrangement.Start,
                ) {
                    val posOffset = currentOffset.coerceAtLeast(0f)
                    SwipeActionPanel(
                        action = rightAction,
                        applicable = rightApplicable,
                        progress = (posOffset / travelPx).coerceIn(0f, 1f),
                        overDragPx = maxOf(0f, posOffset - travelPx) / 2f,
                        accent = styles.colors.green,
                        background = styles.rightPanelBg,
                        disabledBackground = styles.disabledPanelBg,
                        alignToEnd = false,
                    )
                }
            }
        }

        // 极致 120Hz 硬件零开销渲染 + 三级同心边缘显示逻辑：
        val pulsingNow = pulseAlpha > 0.01f
        val borderWidth = when {
            pulsingNow -> 2.dp
            unread -> 1.5.dp
            rimLightEnabled -> 0.75.dp
            else -> 0.dp
        }
        val borderColor = when {
            pulsingNow -> styles.colors.primary.copy(alpha = pulseAlpha.coerceIn(0f, 1f))
            unread -> styles.unreadStrokeColor
            else -> styles.cardRimColor
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .then(
                    if (swipeSide != 0 || pulsingNow) {
                        Modifier.graphicsLayer {
                            translationX = swipeState.offsetPx
                            scaleX = pulseScale
                            scaleY = pulseScale
                        }
                    } else {
                        Modifier
                    },
                )
                .background(styles.opaqueCardColor, ContributionCardShape)
                .then(
                    if (borderWidth > 0.dp) {
                        Modifier.border(width = borderWidth, color = borderColor, shape = ContributionCardShape)
                    } else {
                        Modifier
                    },
                ),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    // 原版卡片内边距 = spacing_lg（16dp）
                    .padding(16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (showCover) {
                    val url = wrapped.coverUrl
                    if (url.isNotEmpty() && CoverLoader.canLoad(url)) {
                        // 原版封面 56dp、圆角 12dp（ShapeAppearance.ClassicWiki.Cover）
                        CouiCoverThumb(url, corner = 12.dp)
                    } else {
                        // 原版 iv_cover：底色 surfaceContainerHighest + ic_album_muted
                        Box(
                            modifier = Modifier
                                .size(56.dp)
                                .background(styles.colors.container4, ContributionCoverPlaceholderShape),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = com.auramusic.wiki.classic.coui.CouiSemanticIcons.Album,
                                contentDescription = null,
                                tint = styles.colors.labelTertiary,
                                modifier = Modifier.size(24.dp),
                            )
                        }
                    }
                    // 原版封面与文字间距 = spacing_lg（16dp）
                    Spacer(Modifier.width(16.dp))
                }
                Column(Modifier.weight(1f)) {
                    BasicText(
                        text = wrapped.displayName,
                        style = styles.titleStyle,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (wrapped.artistName.isNotEmpty()) {
                        Spacer(Modifier.height(4.dp))
                        BasicText(
                            text = wrapped.artistName,
                            style = styles.artistStyle,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        ContributionBadge(
                            text = wrapped.statusName,
                            background = styles.statusBg(item.status),
                            textStyle = styles.statusTextStyle(item.status),
                        )
                        if (wrapped.typeLabel.isNotEmpty()) {
                            ContributionBadge(
                                text = wrapped.typeLabel,
                                background = styles.colors.container4,
                                textStyle = styles.typeBadgeStyle,
                            )
                        }
                        if (unread) {
                            ContributionBadge(
                                text = styles.newBadgeText,
                                background = styles.newBadgeBg,
                                textStyle = styles.newBadgeStyle,
                            )
                        }
                        BasicText(
                            text = wrapped.formattedTime ?: styles.unknownTimeText,
                            style = styles.timeStyle,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier
                                .weight(1f)
                                .padding(start = 4.dp),
                        )
                    }
                }
            }
        }
    }
}

private fun swipeActionIcon(action: ContributionAction): ImageVector = when (action) {
    ContributionAction.COPY_LINK -> com.auramusic.wiki.classic.coui.CouiSemanticIcons.Copy
    ContributionAction.OPEN_EXTERNAL -> com.auramusic.wiki.classic.coui.CouiSemanticIcons.Link
    ContributionAction.OPEN_IN_APP -> com.auramusic.wiki.classic.coui.CouiSemanticIcons.OpenExternal
    ContributionAction.FORM_PREVIEW -> com.auramusic.wiki.classic.coui.CouiSemanticIcons.File
    ContributionAction.ADD_TO_PLAYLIST -> com.auramusic.wiki.classic.coui.CouiSemanticIcons.Playlist
    ContributionAction.COLLECT_ALBUM -> com.auramusic.wiki.classic.coui.CouiSemanticIcons.Favorites
    ContributionAction.AUDIO_PREVIEW -> com.auramusic.wiki.classic.coui.CouiSemanticIcons.Play
    ContributionAction.SMART_COMMENTS,
    ContributionAction.ALBUM_COMMENTS,
    ContributionAction.SONG_COMMENTS,
    -> com.auramusic.wiki.classic.coui.CouiSemanticIcons.Comment
    ContributionAction.SMART_FIXED_COMMENT,
    ContributionAction.ALBUM_FIXED_COMMENT,
    ContributionAction.SONG_FIXED_COMMENT,
    -> com.auramusic.wiki.classic.coui.CouiSemanticIcons.Send
    ContributionAction.NONE -> com.auramusic.wiki.classic.coui.CouiSemanticIcons.Close
}

/** 滑动显露区：色块本身实心常驻随卡片滑开物理显露；仅图标 + 文案按进度淡入、缩放并随越界居中外移（对齐原版 setPanelContent）。 */
@Composable
private fun SwipeActionPanel(
    action: ContributionAction,
    applicable: Boolean,
    progress: Float,
    overDragPx: Float,
    accent: Color,
    background: Color,
    disabledBackground: Color,
    alignToEnd: Boolean,
) {
    val context = LocalContext.current
    val iconVector = swipeActionIcon(action)
    // 显露区使用四字以内短标签，配合 56dp 可见条带在常规/大字号下稳定单行居中
    val shortRes = ContributionSettingsActivity.actionShortLabelRes(action)
    val label = if (shortRes != 0) context.getString(shortRes) else ""
    val tint = if (applicable) accent else COUITheme.colorScheme.labelSecondary
    val panelBackground = if (applicable) background else disabledBackground
    val eased = progress.coerceIn(0f, 1f)
    // 色块只圆外缘两角，内侧保持直边，藏在卡片圆角下方
    val shape = remember(alignToEnd) {
        if (alignToEnd) {
            RoundedCornerShape(topEnd = 24.dp, bottomEnd = 24.dp)
        } else {
            RoundedCornerShape(topStart = 24.dp, bottomStart = 24.dp)
        }
    }
    Box(
        modifier = Modifier
            .width(SWIPE_PANEL_WIDTH)
            .fillMaxHeight()
            .background(panelBackground, shape),
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
            modifier = Modifier
                // 可见条带 = 色块外缘的 56dp（内侧 28dp 永远被卡片圆角盖住）
                .align(if (alignToEnd) Alignment.CenterEnd else Alignment.CenterStart)
                .width(SWIPE_TRAVEL)
                .fillMaxHeight()
                .padding(horizontal = 2.dp, vertical = 10.dp)
                .graphicsLayer {
                    // 原版 setPanelContent：内容随进度向外侧漂移（iconDrift = 10dp），越界时跟随中心外移
                    val baseDrift = (1f - eased) * SWIPE_ICON_DRIFT.toPx() * (if (alignToEnd) 1f else -1f)
                    val overShift = if (alignToEnd) -overDragPx else overDragPx
                    translationX = baseDrift + overShift
                    alpha = eased
                },
        ) {
            Icon(
                imageVector = iconVector,
                contentDescription = null,
                tint = tint,
                modifier = Modifier
                    .size(20.dp)
                    .graphicsLayer {
                        // 原版：图标 0.45 → 1.0
                        val scale = 0.45f + 0.55f * eased
                        scaleX = scale
                        scaleY = scale
                    },
            )
            if (label.isNotEmpty()) {
                Spacer(Modifier.height(4.dp))
                Text(
                    text = label,
                    style = COUITheme.textStyles.bodyXS.copy(
                        fontSize = 11.sp,
                        lineHeight = 13.sp,
                    ),
                    color = tint,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                    modifier = Modifier.graphicsLayer {
                        // 原版：文字 0.8 → 1.0
                        val scale = 0.8f + 0.2f * eased
                        scaleX = scale
                        scaleY = scale
                    },
                )
            }
        }
    }
}

@Composable
private fun ContributionBadge(text: String, background: Color, textStyle: TextStyle) {
    BasicText(
        text = text,
        style = textStyle,
        maxLines = 1,
        softWrap = false,
        modifier = Modifier
            // 原版 bg_status_pill 的圆角是 shape_full（全圆胶囊），background 直接画圆角省去一次 clip 节点
            .background(background, CircleShape)
            // 原版 paddingStart/End = spacing_md（12dp）、paddingTop/Bottom = spacing_xs（4dp）
            .padding(horizontal = 12.dp, vertical = 4.dp),
    )
}

/**
 * 底部页面选择器（悬浮底栏上方，与底栏同一水平外边距与材质）。
 *
 * 结构严格对应原版：首页 / 上一页 / 页码（点击展开页码面板）/ 下一页 / 末页。
 * 页码面板内只列实际页码，首末页已由两侧按钮承担，不重复「跳到第一页 / 最后一页」。
 */
/**
 * 贡献页页面选择器：独立悬浮在列表上方、底栏正上方的 COUI 胶囊。
 *
 * 形态与上一版保持一致：上圆角与底栏呼应、下圆角略收窄，水平外边距与底栏对齐，
 * 自带 COUI 底栏材质（有 backdrop 时用同一套模糊采样）。
 */
@Composable
fun CouiContributionPager(
    holder: ContributionUiStateHolder,
    present: Boolean = true,
    visible: Boolean = true,
    onOpenPagePicker: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    if (!present) return
    val context = LocalContext.current
    val pages = holder.totalPages
    val canPrev = holder.page > 1
    val canNext = holder.page < pages
    val colors = COUITheme.colorScheme

    val rawPagerHaptic = io.github.suqi8.coui.kmp.utils.rememberCouiHaptic()
    val pagerHaptic = remember(context, rawPagerHaptic) {
        {
            if (HapticsManager.sceneEnabled(context, WikiPrefs.KEY_HAPTIC_SCENE_PAGER)) {
                rawPagerHaptic(io.github.suqi8.coui.kmp.utils.CouiHapticEffect.Switch)
            }
        }
    }

    // 滚动收起/展开使用单浮点动画 + 隐藏态跳过 place：既保留 FloatingToolbar 组合树零销毁重建（省去 40ms/次重组），
    // 又在收起后彻底停止 DrawBackdropNode 每帧模糊采样且绝不拦截触摸。
    val pagerProgress = animateFloatAsState(
        targetValue = if (visible) 1f else 0f,
        animationSpec = tween(durationMillis = 180, easing = FastOutSlowInEasing),
        label = "contribPagerProgress",
    )

    // 居中紧凑官方 FloatingToolbar 悬浮液态玻璃胶囊（内置完整 5 控）：
    // 1) 移除外层 Row 空 clickable 截流，避免轻点按钮边缘间隙被静默吞掉；
    // 2) 扩充 5 颗控件有效触控热区至 40-44dp 并保持 couiCapsuleTouchMotion 节点常驻不重建。
    io.github.suqi8.coui.kmp.basic.FloatingToolbar(
        modifier = modifier
            .layout { measurable, constraints ->
                val p = pagerProgress.value
                if (p <= 0.01f) {
                    layout(0, 0) {}
                } else {
                    val placeable = measurable.measure(constraints)
                    layout(placeable.width, placeable.height) {
                        placeable.placeRelativeWithLayer(0, 0) {
                            alpha = p
                            translationY = (1f - p) * 20.dp.toPx()
                            val s = 0.94f + 0.06f * p
                            scaleX = s
                            scaleY = s
                        }
                    }
                }
            }
            .padding(horizontal = 16.dp)
            .couiCapsuleTouchMotion(enabled = visible),
        visible = true,
        materialEffect = true,
        outSidePadding = PaddingValues(0.dp),
    ) {
        Row(
            modifier = Modifier
                .height(48.dp)
                .padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            PagerIconButton(
                enabled = canPrev,
                tonal = false,
                description = stringResource(R.string.contrib_page_first),
                onClick = {
                    pagerHaptic()
                    holder.goToPage(context, 1)
                },
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_first_page),
                    contentDescription = null,
                    tint = if (canPrev) colors.labelSecondary else colors.disable,
                    modifier = Modifier.size(18.dp),
                )
            }
            PagerIconButton(
                enabled = canPrev,
                tonal = true,
                description = stringResource(R.string.contrib_page_prev),
                onClick = {
                    pagerHaptic()
                    holder.goToPage(context, holder.page - 1)
                },
            ) {
                Icon(
                    imageVector = com.auramusic.wiki.classic.coui.CouiSemanticIcons.ChevronBackward,
                    contentDescription = null,
                    tint = if (canPrev) colors.primary else colors.disable,
                    modifier = Modifier.size(18.dp),
                )
            }
            Spacer(Modifier.width(4.dp))
            Box(
                modifier = Modifier
                    .weight(1f, fill = false)
                    .height(40.dp)
                    .clip(CircleShape)
                    .background(colors.primary.copy(alpha = if (colors.isDark) 0.16f else 0.10f))
                    .clickable(enabled = pages > 1) {
                        pagerHaptic()
                        onOpenPagePicker()
                    }
                    .padding(horizontal = 12.dp),
                contentAlignment = Alignment.Center,
            ) {
                val pageInfo = stringResource(
                    R.string.contrib_page_info_full,
                    holder.page,
                    pages,
                    holder.total,
                )
                val pageAppear = remember { Animatable(1f) }
                var pageInfoSeen by remember { mutableStateOf<String?>(null) }
                LaunchedEffect(pageInfo) {
                    if (pageInfoSeen != null && pageInfoSeen != pageInfo) {
                        pageAppear.snapTo(0f)
                        pageAppear.animateTo(1f, tween(durationMillis = 160))
                    }
                    pageInfoSeen = pageInfo
                }
                // 将间距纳入 AnimatedVisibility 内部随加载指示器连续收缩至 0dp，
                // 避免 spacedBy(6.dp) 在节点卸载瞬间归零导致页码文字向左瞬移 6dp。
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    AnimatedVisibility(
                        visible = holder.loading && !holder.refreshing,
                        enter = fadeIn(tween(150)) + expandHorizontally(
                            animationSpec = tween(180, easing = FastOutSlowInEasing),
                            expandFrom = Alignment.Start,
                        ),
                        exit = fadeOut(tween(120)) + shrinkHorizontally(
                            animationSpec = tween(180, easing = FastOutSlowInEasing),
                            shrinkTowards = Alignment.Start,
                        ),
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            CouiCornerDotsIndicator(
                                active = true,
                                state = com.auramusic.wiki.classic.coui.CouiDotsState.Reading,
                                color = colors.primary,
                                size = 14.dp,
                            )
                            Spacer(Modifier.width(6.dp))
                        }
                    }
                    Text(
                        text = pageInfo,
                        style = COUITheme.textStyles.bodyS,
                        color = colors.primary,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .weight(1f, fill = false)
                            .graphicsLayer {
                                val progress = pageAppear.value
                                alpha = 0.55f + 0.45f * progress
                                translationY = (1f - progress) * 2.dp.toPx()
                            },
                    )
                }
            }
            Spacer(Modifier.width(4.dp))
            PagerIconButton(
                enabled = canNext,
                tonal = true,
                description = stringResource(R.string.contrib_page_next),
                onClick = {
                    pagerHaptic()
                    holder.goToPage(context, holder.page + 1)
                },
            ) {
                Icon(
                    imageVector = com.auramusic.wiki.classic.coui.CouiSemanticIcons.ChevronForward,
                    contentDescription = null,
                    tint = if (canNext) colors.primary else colors.disable,
                    modifier = Modifier.size(18.dp),
                )
            }
            PagerIconButton(
                enabled = canNext,
                tonal = false,
                description = stringResource(R.string.contrib_page_last),
                onClick = {
                    pagerHaptic()
                    holder.goToPage(context, pages)
                },
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_last_page),
                    contentDescription = null,
                    tint = if (canNext) colors.labelSecondary else colors.disable,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
    }
}

@Composable
private fun PagerIconButton(
    enabled: Boolean,
    tonal: Boolean,
    description: String,
    onClick: () -> Unit,
    content: @Composable () -> Unit,
) {
    val colors = COUITheme.colorScheme
    Box(
        modifier = Modifier
            .size(width = 40.dp, height = 44.dp)
            .clip(CircleShape)
            .semantics { contentDescription = description }
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .size(34.dp)
                .clip(CircleShape)
                .background(
                    if (tonal) {
                        colors.primary.copy(alpha = if (colors.isDark) 0.16f else 0.10f)
                    } else {
                        Color.Transparent
                    },
                ),
            contentAlignment = Alignment.Center,
        ) {
            content()
        }
    }
}

/**
 * 状态胶囊语义配色（浅色保留柔和容器 + 主标签色，深色改用高对比语义半透底 + 亮色文字），
 * 解决深色模式下 `containerYellow` / `containerViolet` 偏灰、与 `container4` 类型胶囊撞色的问题。
 */
private fun statusBadgeColors(status: Int, c: Colors): Pair<Color, Color> = when (status) {
    Contribution.STATUS_APPROVED -> if (c.isDark) {
        c.yellow.copy(alpha = 0.22f) to c.yellow
    } else {
        c.containerYellow to c.labelPrimary
    }

    Contribution.STATUS_PARTIAL -> c.primary.copy(alpha = if (c.isDark) 0.22f else 0.14f) to c.primary

    Contribution.STATUS_REJECTED -> c.error.copy(alpha = if (c.isDark) 0.22f else 0.14f) to c.error

    Contribution.STATUS_PENDING,
    Contribution.STATUS_AUDITING,
    -> if (c.isDark) {
        c.violet.copy(alpha = 0.24f) to c.violet
    } else {
        c.containerViolet to c.labelPrimary
    }

    else -> c.container4 to c.labelSecondary
}

/** 原版展示字体 DM Sans（`res/font/app_display.xml`）在 Compose 侧的映射。 */
internal val ClassicDisplayFontFamily = FontFamily(
    Font(R.font.dm_sans_regular, FontWeight.Normal),
    Font(R.font.dm_sans_medium, FontWeight.Medium),
)

private val DAY_FORMAT = SimpleDateFormat("yyyy-MM-dd", Locale.getDefault())
private val TIME_FORMAT = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault())

private fun formatDay(millis: Long): String = DAY_FORMAT.format(Date(millis))

private fun formatTime(millis: Long): String {
    if (millis <= 0L) return "—"
    // 与原版一致：秒级时间戳自动换算为毫秒；复用主线程 SimpleDateFormat 避免每卡重复解析格式串
    val ms = if (millis < 100_000_000_000L) millis * 1000L else millis
    return TIME_FORMAT.format(Date(ms))
}

private fun dateValueOf(localMillis: Long): io.github.suqi8.coui.kmp.basic.DateValue {
    val calendar = Calendar.getInstance()
    if (localMillis > 0) calendar.timeInMillis = localMillis
    return io.github.suqi8.coui.kmp.basic.DateValue(
        calendar.get(Calendar.YEAR),
        calendar.get(Calendar.MONTH) + 1,
        calendar.get(Calendar.DAY_OF_MONTH),
    )
}

private fun localDayStartOf(value: io.github.suqi8.coui.kmp.basic.DateValue): Long {
    val calendar = Calendar.getInstance()
    calendar.set(value.year, value.month - 1, value.day, 0, 0, 0)
    calendar.set(Calendar.MILLISECOND, 0)
    return calendar.timeInMillis
}

private fun localDayEndOf(value: io.github.suqi8.coui.kmp.basic.DateValue): Long =
    localDayStartOf(value) + 24L * 60L * 60L * 1000L - 1L
