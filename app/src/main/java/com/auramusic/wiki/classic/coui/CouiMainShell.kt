package com.auramusic.wiki.classic.coui

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.zIndex
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.auramusic.wiki.classic.AlbumUploadState
import com.auramusic.wiki.classic.AppearanceManager
import com.auramusic.wiki.classic.AudioPreviewRequest
import com.auramusic.wiki.classic.AuditPollingService
import com.auramusic.wiki.classic.ContributionChromeState
import com.auramusic.wiki.classic.ContributionFilterBar
import com.auramusic.wiki.classic.ContributionRepository
import com.auramusic.wiki.classic.ContributionUiStateHolder
import com.auramusic.wiki.classic.CouiContributionPage
import com.auramusic.wiki.classic.CouiContributionPager
import com.auramusic.wiki.classic.CouiDownloadPage
import com.auramusic.wiki.classic.CouiSettingsBridge
import com.auramusic.wiki.classic.CouiShellAudioPreviewHost
import com.auramusic.wiki.classic.CouiUploadPage
import com.auramusic.wiki.classic.CouiWikiPage
import com.auramusic.wiki.classic.CoverCropActivity
import com.auramusic.wiki.classic.FcmManager
import com.auramusic.wiki.classic.Feedback
import androidx.navigationevent.NavigationEventInfo
import androidx.navigationevent.compose.NavigationBackHandler
import androidx.navigationevent.compose.rememberNavigationEventState
import com.auramusic.wiki.classic.MainActivity
import com.auramusic.wiki.classic.MainShellBackPolicy
import com.auramusic.wiki.classic.NotificationHelper
import com.auramusic.wiki.classic.R
import com.auramusic.wiki.classic.SoundCloudDownloadState
import com.auramusic.wiki.classic.UiSwitchCoordinator
import com.auramusic.wiki.classic.UiSwitchDraftStore
import com.auramusic.wiki.classic.WikiQueryStateHolder
import io.github.suqi8.coui.kmp.basic.FloatingNavigationBar
import io.github.suqi8.coui.kmp.basic.FloatingNavigationBarItem
import io.github.suqi8.coui.kmp.basic.Icon
import io.github.suqi8.coui.kmp.basic.IconButton
import io.github.suqi8.coui.kmp.basic.SnackbarHostState
import io.github.suqi8.coui.kmp.icon.COUIIcons
import io.github.suqi8.coui.kmp.icon.extended.Download
import io.github.suqi8.coui.kmp.icon.extended.Refresh
import io.github.suqi8.coui.kmp.icon.extended.UploadCloud
import io.github.suqi8.coui.kmp.icon.extended.Search
import io.github.suqi8.coui.kmp.icon.extended.Community
import io.github.suqi8.coui.kmp.theme.COUITheme
import io.github.suqi8.coui.kmp.utils.CouiHapticEffect
import io.github.suqi8.coui.kmp.utils.rememberCouiHaptic
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import kotlinx.coroutines.launch

/** COUI 主界面的四个导航目的地。id 稳定，不随显示文案变化。 */
enum class CouiTab(val id: String, val labelRes: Int, val icon: ImageVector, val migrated: Boolean) {
    Download("download", R.string.nav_download, COUIIcons.Download, true),
    Upload("upload", R.string.nav_album_upload, COUIIcons.UploadCloud, true),
    Wiki("wiki", R.string.nav_wiki, COUIIcons.Search, true),
    Contribute("contribute", R.string.nav_contributions, COUIIcons.Community, true),
}

/**
 * COUI 主界面外壳：官方 `FloatingNavigationBar` + COUI 顶栏与材质桥接。
 *
 * 「声云下载」「专辑上传」「歌曲百科」「我的贡献」均已完成 COUI 接入并与原版共用业务层。
 */
class CouiMainActivity : CouiActivity() {

    private val repository = ContributionRepository()
    private val contributionHolder by lazy { ContributionUiStateHolder(repository) }
    private val wikiHolder by lazy { WikiQueryStateHolder() }
    private val downloadStateLazy = lazy { SoundCloudDownloadState(this, this) }
    private val uploadStateLazy = lazy { AlbumUploadState(this, this) }
    private val downloadState: SoundCloudDownloadState by downloadStateLazy
    private val uploadState: AlbumUploadState by uploadStateLazy
    private var uiSwitchShell: UiSwitchCoordinator.LiveShell? = null
    private var activeTabId: String = CouiTab.Wiki.id
    private var initialSwitchTabId: String? = null
    private var pendingRestoreNotice by mutableStateOf<String?>(null)

    /** 选择封面原图后进入原版裁剪页；仅在用户确认裁剪（RESULT_OK）时回填并上传。 */
    private val coverCrop = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode != RESULT_OK) return@registerForActivityResult
        val path = result.data?.getStringExtra(CoverCropActivity.EXTRA_RESULT) ?: return@registerForActivityResult
        val square = java.io.File(path)
        uploadState.applyCover(uploadState.pendingRawCover, square)
    }

    /**
     * 封面来源与原版 `chooseCoverSource()` 一致：系统图库（Photo Picker）或本地存储（文档选择器）。
     * 两个入口各自持有独立契约实例，互不覆盖请求，也不共用可变 MIME。
     */
    private val pickCoverGallery = registerForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        uri?.let { startCoverCrop(it) }
    }

    private val pickCoverDocument = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let { startCoverCrop(it) }
    }

    private fun startCoverCrop(uri: Uri) {
        if (!uploadState.prepareCoverSource(uri)) return
        coverCrop.launch(
            Intent(this, CoverCropActivity::class.java)
                .putExtra(CoverCropActivity.EXTRA_SOURCE, uri.toString()),
        )
    }

    /** 音频导入：多选音频文档（与原版 `pickAudio` 一致，契约与 MIME 都独立固定）。 */
    private val pickAudio = registerForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (!uris.isNullOrEmpty()) uploadState.importAudio(uris)
    }

    /** 文件夹导入：目录树选择器（与原版 `pickFolder` 一致）。 */
    private val pickFolder = registerForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) uploadState.importFolder(uri)
    }

    /** 单曲换音频：与批量导入共用多选契约，但响应只取第一条（与原版一致）。 */
    private val replaceAudio = registerForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        val uri = uris.firstOrNull() ?: return@registerForActivityResult
        uploadState.replaceAudioForPending(uri)
    }

    /** 已应用的外观修订号：从设置页返回时据此决定是否需要重建（配色 / 字体） */
    private var appliedRevision = -1

    /**
     * 已应用的深浅色模式。颜色模式由 `AppCompatDelegate` 驱动，不会推进外观修订号，
     * 且对非 AppCompat 的 COUI 页面不生效，所以必须单独记录一份。
     */
    private var appliedThemeMode = AppearanceManager.THEME_SYSTEM

    /** 待消费的外部/通知/推送跳转 Intent（由 onCreate 与 onNewIntent 写入，CouiMainShell 幂等消费）。 */
    private var pendingRouteIntent by mutableStateOf<Intent?>(null)
    /** 前台回访刷新计数：驱动顶栏审核未读角标与收件箱与磁盘状态强同步。 */
    private var resumeInboxTick by mutableIntStateOf(0)

    override fun onCreate(savedInstanceState: Bundle?) {
        UiSwitchCoordinator.recoverIncompleteSwitchIfNeeded(this, intent)
        // 防止「收到 COUI 通知后切回原版，再点击旧通知」残留 COUI 外壳：透传全部 extras 直达原版主界面
        if (!AppearanceManager.isCoui(this) &&
            !UiSwitchCoordinator.isActiveSwitchTarget(this, intent, AppearanceManager.UI_STYLE_COUI)
        ) {
            super.onCreate(savedInstanceState)
            val forward = Intent(this, MainActivity::class.java).apply {
                intent?.extras?.let { putExtras(it) }
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            }
            startActivity(forward)
            finish()
            return
        }
        appliedRevision = AppearanceManager.revision(this)
        appliedThemeMode = AppearanceManager.themeMode(this)
        val resolvedStartTab = UiSwitchCoordinator.resolveLaunchLogicalTab(
            intent?.getStringExtra(UiSwitchCoordinator.EXTRA_SWITCH_TAB),
            intent?.getStringExtra(MainActivity.EXTRA_SONG_QUERY),
            intent?.getStringExtra(MainActivity.EXTRA_FOCUS_KEY),
            intent?.getStringExtra(MainActivity.EXTRA_FOCUS_ALBUM),
            intent?.hasExtra(MainActivity.EXTRA_DESTINATION) == true,
            intent?.getIntExtra(MainActivity.EXTRA_DESTINATION, MainActivity.DEST_WIKI)
                ?: MainActivity.DEST_WIKI,
            com.auramusic.wiki.classic.WikiPrefs.lastLogicalTab(this),
        )
        initialSwitchTabId = resolvedStartTab
        activeTabId = resolvedStartTab
        registerUiSwitchLiveShell()
        if (!restoreWorkspaceDraftAndCommitSwitch(intent)) {
            super.onCreate(savedInstanceState)
            return
        }
        super.onCreate(savedInstanceState)
        pendingRouteIntent = intent
        if (savedInstanceState != null) {
            wikiHolder.restoreState(this, savedInstanceState)
        } else if (intent?.getStringExtra(MainActivity.EXTRA_SONG_QUERY).isNullOrBlank()) {
            wikiHolder.restoreLastQuery(this)
        }
        // 完整对齐原版 MainActivity 通知与后台服务生命周期
        NotificationHelper.ensureChannels(this)
        requestNotificationPermission()
        FcmManager.ensureToken(this)
        AuditPollingService.startIfEnabled(this)
        CouiSettingsBridge.maybeAutoCleanDownloads(this)
        CouiSettingsBridge.checkUpdateSilently(this)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        pendingRouteIntent = Intent(intent)
    }

    private fun requestNotificationPermission() {
        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1001)
        }
    }

    @Deprecated("Overrides ComponentActivity permission callback to align with MainActivity")
    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<String>,
        grantResults: IntArray,
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == 1001 &&
            grantResults.isNotEmpty() &&
            grantResults[0] == PackageManager.PERMISSION_GRANTED
        ) {
            AuditPollingService.startIfEnabled(this)
            CouiSettingsBridge.checkAuditNow(this)
        }
    }

    @Composable
    override fun Content() {
        CouiMainShell(
            holder = contributionHolder,
            wikiHolder = wikiHolder,
            downloadState = downloadState,
            uploadState = uploadState,
            initialTabId = initialSwitchTabId,
            pendingNotice = pendingRestoreNotice,
            onConsumeNotice = { pendingRestoreNotice = null },
            onActiveTabChanged = {
                activeTabId = it
                com.auramusic.wiki.classic.WikiPrefs.setLastLogicalTab(this, it)
            },
            pendingIntent = pendingRouteIntent,
            resumeInboxTick = resumeInboxTick,
            onConsumeIntent = { pendingRouteIntent = null },
            onPickCoverGallery = {
                pickCoverGallery.launch(
                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
                )
            },
            onPickCoverStorage = { pickCoverDocument.launch(arrayOf("image/*")) },
            onPickAudio = { pickAudio.launch(arrayOf("audio/*")) },
            onPickFolder = { pickFolder.launch(null) },
            onReplaceAudio = { replaceAudio.launch(arrayOf("audio/*")) },
            onOpenSettings = {
                startActivity(Intent(this, CouiSettingsActivity::class.java))
            },
            onSwitchToClassic = { switchToClassic() },
        )
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        wikiHolder.saveState(outState)
        val shell = uiSwitchShell
        if (shell != null) {
            val dirty = shell.inspectDirty()
            if (dirty.hasAlbumDraft || dirty.hasSoundCloudDraft) {
                UiSwitchDraftStore.save(this, shell.captureDraft())
            }
        }
    }

    override fun onResume() {
        super.onResume()
        // 界面风格可能在设置页被切回原版：COUI 外壳不能继续存活，否则返回栈里会残留旧界面。
        if (!AppearanceManager.isCoui(this) &&
            !UiSwitchCoordinator.isActiveSwitchTarget(this, intent, AppearanceManager.UI_STYLE_COUI)
        ) {
            val forward = Intent(this, MainActivity::class.java).apply {
                pendingRouteIntent?.extras?.let { putExtras(it) }
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
            }
            startActivity(forward)
            finish()
            return
        }
        // 登录 / 授权返回后确保后台审核轮询正常运行并触发一次即时检查（与原版 MainActivity.onResume 一致）
        AuditPollingService.startIfEnabled(this)
        CouiSettingsBridge.checkAuditNow(this)
        FcmManager.ensureToken(this)
        resumeInboxTick++
        contributionHolder.onResumeRefreshIfNeeded(this)
        // 设置页里改深浅色 / 配色 / 字体后返回时需要重建。COUI 侧不在 BaseActivity 体系内，
        // AppCompatDelegate 不会替它重建，必须自己比对。
        val revision = AppearanceManager.revision(this)
        val themeMode = AppearanceManager.themeMode(this)
        if (revision != appliedRevision || themeMode != appliedThemeMode) {
            appliedRevision = revision
            appliedThemeMode = themeMode
            recreate()
        }
    }

    override fun onDestroy() {
        uiSwitchShell?.let {
            UiSwitchCoordinator.unregisterLiveShell(it)
            uiSwitchShell = null
        }
        repository.cancel()
        wikiHolder.cancel()
        if (downloadStateLazy.isInitialized()) downloadState.cancel()
        if (uploadStateLazy.isInitialized()) uploadState.cancel()
        super.onDestroy()
    }

    private fun registerUiSwitchLiveShell() {
        val shell = object : UiSwitchCoordinator.LiveShell {
            override fun inspectDirty(): UiSwitchCoordinator.DirtySummary {
                val albumDirty = uploadStateLazy.isInitialized() && uploadState.hasUnsavedDraft()
                val scDirty = downloadStateLazy.isInitialized() && downloadState.hasUnsavedDraft()
                val activeUp = uploadStateLazy.isInitialized() && uploadState.hasActiveUpload()
                val activeDown = downloadStateLazy.isInitialized() && downloadState.hasActiveDownload()
                return UiSwitchCoordinator.DirtySummary(
                    albumDirty,
                    scDirty,
                    activeUp,
                    activeDown,
                    activeTabId,
                )
            }

            override fun captureDraft(): UiSwitchDraftStore.WorkspaceDraft {
                val draft = UiSwitchDraftStore.WorkspaceDraft()
                draft.logicalTab = activeTabId
                if (uploadStateLazy.isInitialized()) {
                    draft.album = uploadState.captureDraft()
                }
                if (downloadStateLazy.isInitialized()) {
                    draft.soundCloud = downloadState.captureDraft()
                }
                return draft
            }

            override fun discardUnsavedDrafts() {
                if (uploadStateLazy.isInitialized()) {
                    uploadState.discardLocalDraft()
                }
                if (downloadStateLazy.isInitialized()) {
                    downloadState.discardLocalDraft()
                }
                UiSwitchDraftStore.clear(this@CouiMainActivity)
            }

            override fun finishAfterSwitchCommitted() {
                if (!isFinishing && !isDestroyed) {
                    finish()
                }
            }
        }
        uiSwitchShell = shell
        UiSwitchCoordinator.registerLiveShell(shell)
    }

    private fun restoreWorkspaceDraftAndCommitSwitch(incoming: Intent?): Boolean {
        val txId = incoming?.getStringExtra(UiSwitchCoordinator.EXTRA_SWITCH_TX_ID)
        if (incoming != null && txId != null) {
            incoming.removeExtra(UiSwitchCoordinator.EXTRA_SWITCH_TX_ID)
            incoming.removeExtra(UiSwitchCoordinator.EXTRA_SWITCH_TAB)
        }
        return try {
            val loaded = UiSwitchDraftStore.load(this)
            if (loaded.parseFailed) {
                pendingRestoreNotice = getString(R.string.ui_switch_restore_failed)
            } else if (loaded.draft != null && loaded.draft.hasContent()) {
                val stats = UiSwitchDraftStore.RestoreStats()
                if (loaded.draft.album != null && loaded.draft.album!!.hasContent()) {
                    uploadState.restoreDraft(loaded.draft.album, stats)
                }
                if (loaded.draft.soundCloud != null && loaded.draft.soundCloud!!.hasContent()) {
                    downloadState.restoreDraft(loaded.draft.soundCloud, stats)
                }
                UiSwitchDraftStore.clear(this)
                val missing = stats.missingAlbumCovers + stats.missingAlbumAudios + stats.missingSoundCloudFiles
                if (missing > 0) {
                    pendingRestoreNotice = getString(R.string.ui_switch_restored_missing_media, missing)
                } else if (txId != null && (stats.albumRestored || stats.soundCloudRestored)) {
                    pendingRestoreNotice = getString(R.string.ui_switch_restored)
                }
            }
            if (txId != null) {
                UiSwitchCoordinator.commitSwitch(this, txId)
            }
            true
        } catch (_: Throwable) {
            if (txId != null && UiSwitchCoordinator.rollbackFailedTargetInit(this, txId)) {
                return false
            }
            pendingRestoreNotice = getString(R.string.ui_switch_restore_failed)
            true
        }
    }

    /** 切回原版：统一走安全事务切换，不直接强杀未保存草稿。 */
    private fun switchToClassic() {
        UiSwitchCoordinator.requestSwitchClassic(this, AppearanceManager.UI_STYLE_CLASSIC, null)
    }
}

@Composable
internal fun CouiMainShell(
    holder: ContributionUiStateHolder,
    wikiHolder: WikiQueryStateHolder,
    downloadState: SoundCloudDownloadState,
    uploadState: AlbumUploadState,
    initialTabId: String? = null,
    pendingNotice: String? = null,
    onConsumeNotice: () -> Unit = {},
    onActiveTabChanged: (String) -> Unit = {},
    pendingIntent: Intent?,
    resumeInboxTick: Int,
    onConsumeIntent: () -> Unit,
    onPickCoverGallery: () -> Unit,
    onPickCoverStorage: () -> Unit,
    onPickAudio: () -> Unit,
    onPickFolder: () -> Unit,
    onReplaceAudio: () -> Unit,
    onOpenSettings: () -> Unit,
    onSwitchToClassic: () -> Unit,
) {
    val context = LocalContext.current
    val activity = context as? Activity
    var tabId by rememberSaveable { mutableStateOf(initialTabId ?: CouiTab.Wiki.id) }
    LaunchedEffect(tabId) { onActiveTabChanged(tabId) }
    val tab = CouiTab.entries.firstOrNull { it.id == tabId } ?: CouiTab.Wiki
    val snackbarHostState = remember { SnackbarHostState() }
    val coroutineScope = rememberCoroutineScope()
    val showShellMessage: (String) -> Unit = remember(snackbarHostState, coroutineScope) {
        { text ->
            coroutineScope.launch {
                val latest = snackbarHostState.newestSnackbarData()
                if (latest != null && latest.visuals.message != text) {
                    latest.dismiss()
                }
                snackbarHostState.showSnackbar(text)
            }
        }
    }
    // 实时监听 AuditInbox 未读审核消息：驱动顶栏铃铛红点角标与未读消息抽屉
    LaunchedEffect(pendingNotice) {
        val msg = pendingNotice
        if (!msg.isNullOrBlank()) {
            onConsumeNotice()
            showShellMessage(msg)
        }
    }
    var inboxVersion by remember { mutableIntStateOf(0) }
    var showAuditInbox by remember { mutableStateOf(false) }
    // 一次性 v1.3.0 更新亮点抽屉（首次进入时展示一次，与原版共用 WhatsNewCatalog 状态）
    var showWhatsNew by rememberSaveable {
        mutableStateOf(com.auramusic.wiki.classic.WhatsNewCatalog.shouldShow(context))
    }
    // 方向 3 + 旋转保活：横竖屏切换重建时自动衔接仍在播放的音频预览请求，杜绝「声音继续播但悬浮球消失」的幽灵放音
    var shellAudioRequest by remember {
        mutableStateOf<AudioPreviewRequest?>(
            com.auramusic.wiki.classic.CouiAudioSessionMirror.restoreIfActive(context),
        )
    }
    var shellAudioMinimized by rememberSaveable {
        mutableStateOf(com.auramusic.wiki.classic.CouiAudioSessionMirror.minimized)
    }
    LaunchedEffect(shellAudioRequest, shellAudioMinimized) {
        com.auramusic.wiki.classic.CouiAudioSessionMirror.sync(shellAudioRequest, shellAudioMinimized)
    }
    DisposableEffect(Unit) {
        val unregister = CouiSettingsBridge.addInboxListener { inboxVersion++ }
        onDispose { unregister() }
    }
    val inboxEntries = remember(inboxVersion, resumeInboxTick) { CouiSettingsBridge.inboxEntries(context) }
    val unreadCount = inboxEntries.size
    var homeCampaignDismissTick by remember { mutableIntStateOf(0) }
    val homeCampaignBanner = remember(resumeInboxTick, homeCampaignDismissTick, tab) {
        if (tab == CouiTab.Wiki || tab == CouiTab.Contribute) {
            com.auramusic.wiki.classic.AnnualHomeCampaignPolicy.resolveForContext(context)
        } else {
            null
        }
    }
    // 注：Feedback.attachHost 已下沉至 CouiPageScaffold 统一管理（主壳层 + 全部子页共享同一宿主栈）
    // 已访问过的 Tab 保持组合树存活，避免每次切页冷重建整页导致 250–450ms 停顿
    val visitedTabs = remember { mutableStateListOf(tab) }
    LaunchedEffect(tab) {
        if (tab !in visitedTabs) visitedTabs.add(tab)
        if (tab == CouiTab.Upload) uploadState.consumeTransferStash()
    }
    // D2 / F-04：统一主壳返回策略——顶层覆盖层优先自行消费，非「歌曲百科」顶层 Tab 返回先回百科，百科根页放行系统返回与 Predictive Back
    val hasShellOverlay = showAuditInbox || showWhatsNew || (shellAudioRequest != null && !shellAudioMinimized)
    val tabBackState = rememberNavigationEventState(NavigationEventInfo.None)
    NavigationBackHandler(
        state = tabBackState,
        isBackEnabled = MainShellBackPolicy.shouldInterceptTabBack(tab.id, hasShellOverlay),
        onBackCompleted = {
            if (tab != CouiTab.Wiki) {
                if (CouiTab.Wiki !in visitedTabs) visitedTabs.add(CouiTab.Wiki)
                tabId = CouiTab.Wiki.id
            }
        },
    )
    // 消费来自系统审核通知、FCM 推送与「未通过原因」长按跳转的 Intent（幂等，只执行一次）
    LaunchedEffect(pendingIntent) {
        val incoming = pendingIntent ?: return@LaunchedEffect
        onConsumeIntent()
        val songQuery = incoming.getStringExtra(MainActivity.EXTRA_SONG_QUERY)?.trim().orEmpty()
        if (songQuery.isNotEmpty()) {
            incoming.removeExtra(MainActivity.EXTRA_SONG_QUERY)
            if (CouiTab.Wiki !in visitedTabs) visitedTabs.add(CouiTab.Wiki)
            tabId = CouiTab.Wiki.id
            wikiHolder.query = songQuery
            wikiHolder.submit(context, songQuery)
            return@LaunchedEffect
        }
        val focusKey = incoming.getStringExtra(MainActivity.EXTRA_FOCUS_KEY)?.trim().orEmpty()
        val focusAlbum = incoming.getStringExtra(MainActivity.EXTRA_FOCUS_ALBUM)?.trim().orEmpty()
        if (focusKey.isNotEmpty()) {
            val focusType = incoming.getIntExtra(MainActivity.EXTRA_FOCUS_TYPE, 0)
            val focusSubmit = incoming.getLongExtra(MainActivity.EXTRA_FOCUS_SUBMIT, 0L)
            incoming.removeExtra(MainActivity.EXTRA_FOCUS_KEY)
            incoming.removeExtra(MainActivity.EXTRA_FOCUS_TYPE)
            incoming.removeExtra(MainActivity.EXTRA_FOCUS_SUBMIT)
            CouiSettingsBridge.markInboxRead(context, focusKey)
            if (CouiTab.Contribute !in visitedTabs) visitedTabs.add(CouiTab.Contribute)
            tabId = CouiTab.Contribute.id
            holder.focusByKey(context, focusKey, focusAlbum, focusType, focusSubmit, showShellMessage)
            return@LaunchedEffect
        }
        if (focusAlbum.isNotEmpty()) {
            val focusTime = incoming.getLongExtra(MainActivity.EXTRA_FOCUS_TIME, 0L)
            val focusCategory = incoming.getIntExtra(
                MainActivity.EXTRA_FOCUS_CATEGORY,
                CouiSettingsBridge.rejectCategoryOther,
            )
            incoming.removeExtra(MainActivity.EXTRA_FOCUS_ALBUM)
            incoming.removeExtra(MainActivity.EXTRA_FOCUS_TIME)
            incoming.removeExtra(MainActivity.EXTRA_FOCUS_CATEGORY)
            if (CouiTab.Contribute !in visitedTabs) visitedTabs.add(CouiTab.Contribute)
            tabId = CouiTab.Contribute.id
            holder.focusByAlbum(context, focusAlbum, focusTime, focusCategory, showShellMessage)
            return@LaunchedEffect
        }
        if (incoming.hasExtra(MainActivity.EXTRA_DESTINATION)) {
            val dest = incoming.getIntExtra(MainActivity.EXTRA_DESTINATION, MainActivity.DEST_CONTRIBUTIONS)
            incoming.removeExtra(MainActivity.EXTRA_DESTINATION)
            val target = when (dest) {
                MainActivity.DEST_WIKI -> CouiTab.Wiki
                MainActivity.DEST_DOWNLOAD -> CouiTab.Download
                MainActivity.DEST_ALBUM_UPLOAD -> CouiTab.Upload
                else -> CouiTab.Contribute
            }
            if (target !in visitedTabs) visitedTabs.add(target)
            tabId = target.id
        }
    }

    // 列表滚动位置提升到外壳层：切换目的地再切回来时回到原位置，
    // 而不是重新从顶部开始（saveable 同时覆盖 Activity 重建）。
    val contributionListState = rememberSaveable(saver = LazyListState.Saver) { LazyListState() }
    val contributionLeftListState = rememberSaveable(saver = LazyListState.Saver) { LazyListState() }
    val wikiListState = rememberSaveable(saver = LazyListState.Saver) { LazyListState() }
    val wikiLeftListState = rememberSaveable(saver = LazyListState.Saver) { LazyListState() }
    val downloadListState = rememberSaveable(saver = LazyListState.Saver) { LazyListState() }
    val downloadRightListState = rememberSaveable(saver = LazyListState.Saver) { LazyListState() }
    val uploadListState = rememberSaveable(saver = LazyListState.Saver) { LazyListState() }
    val uploadRightListState = rememberSaveable(saver = LazyListState.Saver) { LazyListState() }
    val contribChrome = remember { ContributionChromeState() }
    // 每个 Tab 拥有独立的顶栏折叠与光晕状态，彻底杜绝贡献页下滑后切到其他页顶栏卡死在小标题态
    val contributeScrollBehavior = io.github.suqi8.coui.kmp.basic.COUIScrollBehavior()
    val wikiScrollBehavior = io.github.suqi8.coui.kmp.basic.COUIScrollBehavior()
    val downloadScrollBehavior = io.github.suqi8.coui.kmp.basic.COUIScrollBehavior()
    val uploadScrollBehavior = io.github.suqi8.coui.kmp.basic.COUIScrollBehavior()
    val activeScrollBehavior = when (tab) {
        CouiTab.Contribute -> contributeScrollBehavior
        CouiTab.Wiki -> wikiScrollBehavior
        CouiTab.Download -> downloadScrollBehavior
        CouiTab.Upload -> uploadScrollBehavior
    }
    val activeListState = when (tab) {
        CouiTab.Contribute -> contributionListState
        CouiTab.Wiki -> wikiListState
        CouiTab.Download -> downloadListState
        CouiTab.Upload -> uploadListState
    }
    val activeSecondaryListState = when (tab) {
        CouiTab.Contribute -> contributionLeftListState
        CouiTab.Wiki -> wikiLeftListState
        CouiTab.Download -> downloadRightListState
        CouiTab.Upload -> uploadRightListState
    }
    var navBarHeightPx by remember { mutableIntStateOf(0) }
    val density = LocalDensity.current
    val audioShellState = com.auramusic.wiki.classic.rememberCouiAudioShellState(
        audioRequest = shellAudioRequest,
        minimized = shellAudioMinimized,
    )

    val useRail = couiUseNavigationRail()
    LaunchedEffect(useRail) {
        if (useRail) navBarHeightPx = 0
    }
    val onSelectTab: (CouiTab) -> Unit = { item ->
        if (item.id == tab.id) {
            val targetList = when (item) {
                CouiTab.Contribute -> contributionListState
                CouiTab.Wiki -> wikiListState
                CouiTab.Download -> downloadListState
                CouiTab.Upload -> uploadListState
            }
            val targetBehavior = when (item) {
                CouiTab.Contribute -> contributeScrollBehavior
                CouiTab.Wiki -> wikiScrollBehavior
                CouiTab.Download -> downloadScrollBehavior
                CouiTab.Upload -> uploadScrollBehavior
            }
            if (item == CouiTab.Contribute) contribChrome.statusRowCollapsed = false
            val targetSecondary = when (item) {
                CouiTab.Contribute -> contributionLeftListState
                CouiTab.Wiki -> wikiLeftListState
                CouiTab.Download -> downloadRightListState
                CouiTab.Upload -> uploadRightListState
            }
            targetBehavior.state.heightOffset = 0f
            targetBehavior.state.contentOffset = 0f
            coroutineScope.launch { targetList.animateScrollToItem(0) }
            if (targetSecondary != null) { coroutineScope.launch { targetSecondary.animateScrollToItem(0) } }
        } else {
            if (item !in visitedTabs) visitedTabs.add(item)
            tabId = item.id
        }
    }
    Box(modifier = Modifier.fillMaxSize()) {
    Row(modifier = Modifier.fillMaxSize()) {
        if (useRail) {
            CouiMainNavigationRail(selectedTab = tab, onSelectTab = onSelectTab)
        }
    CouiPageScaffold(
        title = stringResource(tab.labelRes),
        modifier = Modifier.weight(1f).fillMaxHeight(),
        wide = isWideWindow(),
        consumeStartInset = useRail,
        snackbarHostState = snackbarHostState,
        scrollBehavior = activeScrollBehavior,
        listState = activeListState,
        secondaryListState = activeSecondaryListState,
        // 延迟到 Snackbar 活跃时才读取 statusRowCollapsed / navBarHeightPx，杜绝滚动期整页重组
        snackbarBottomClearance = {
            val pagerVisible = tab == CouiTab.Contribute &&
                (holder.items.isNotEmpty() || (holder.loading && holder.totalPages > 1)) &&
                !holder.notLoggedIn &&
                !contribChrome.statusRowCollapsed
            with(density) { navBarHeightPx.toDp() } + (if (pagerVisible) 52.dp else 0.dp)
        },
        actions = {
            // 严格对齐原版 MainActivity.onCreateOptionsMenu（order: settings=0, messages=4, submit=50）
            // 从左到右顺序：设置 → 审核消息（带红点角标）→ [专辑上传页] 提交审核，图标与前景色完全统一；
            // 全部位于 CouiPageTopBar 无垂直拖拽抢占的 overlay Row，原生内置 materialPanel 360° 全方向形变位移。
            // 1）全局「设置」圆钮（对应原版 R.id.action_settings，order=0）
            IconButton(
                onClick = onOpenSettings,
                material = true,
            ) {
                Icon(
                    imageVector = CouiSemanticIcons.Settings,
                    contentDescription = stringResource(R.string.settings_title),
                    tint = COUITheme.colorScheme.labelPrimary,
                )
            }
            // 2）全局「审核消息」未读收件箱圆钮 + COUI 原生数字红点角标（对应原版 R.id.action_messages，order=4）
            IconButton(
                onClick = {
                    showAuditInbox = true
                    CouiSettingsBridge.checkAuditNow(context)
                },
                material = true,
                redDot = if (unreadCount > 0) unreadCount else null,
            ) {
                Icon(
                    imageVector = CouiSemanticIcons.AuditInbox,
                    contentDescription = stringResource(R.string.msg_title),
                    tint = COUITheme.colorScheme.labelPrimary,
                )
            }
            // 3）专辑上传页「提交审核」圆钮（对应原版 R.id.action_submit_album，order=50）
            if (tab == CouiTab.Upload) {
                IconButton(
                    onClick = {
                        val started = uploadState.submit()
                        if (!started && uploadState.status.isNotBlank()) {
                            showShellMessage(uploadState.status)
                        }
                    },
                    enabled = !uploadState.submitting,
                    material = true,
                ) {
                    CouiActionLeadingSlot(
                        busy = uploadState.submitting,
                        busyState = CouiDotsState.Uploading,
                        idleIcon = CouiSemanticIcons.Send,
                        tint = if (uploadState.submitting) {
                            COUITheme.colorScheme.primary
                        } else {
                            COUITheme.colorScheme.labelPrimary
                        },
                        size = 22.dp,
                        contentDescription = stringResource(R.string.au_action_submit),
                    )
                }
            }
        },
        // 顶栏下方仅承载全局上传进度条，保持原版「通道/账号/搜索 → 筛选标签 → 贡献卡片」顺序
        topBarBottomContent = {
            if (!uploadState.uploadActive) {
                com.auramusic.wiki.classic.CouiAnnualHomeCampaignStrip(
                    banner = homeCampaignBanner,
                    onOpen = { b ->
                        com.auramusic.wiki.classic.AnnualHomeCampaignPolicy.openTargetReport(context, b)
                    },
                    onDismiss = { b ->
                        com.auramusic.wiki.classic.AnnualHomeCampaignPolicy.dismiss(context, b)
                        homeCampaignDismissTick++
                    },
                )
            }
            if (uploadState.uploadActive) {
                CouiSmoothLinearProgress(
                    progress = uploadState.uploadPercent / 100f,
                    height = 4.dp,
                )
            }
        },
        // 贡献页吸顶筛选栏位于 Scaffold 之外的最顶层（高于 TopAppBarGlow 绝不切头），
        // 在贡献页内常驻组合树并通过 layout 控制显隐，滚过筛选栏瞬间零组合开销（0ms），绝不丢帧。
        topOverlayGlowHeightPx = if (tab == CouiTab.Contribute) {
            {
                if (!contribChrome.isFilterPinned) {
                    0
                } else {
                    val primaryH = contribChrome.pinnedPrimaryHeightPx.takeIf { it > 0 }
                        ?: with(density) { 46.dp.roundToPx() }
                    val statusH = if (contribChrome.statusRowCollapsed) {
                        0
                    } else {
                        contribChrome.pinnedStatusHeightPx.takeIf { it > 0 }
                            ?: with(density) { 47.dp.roundToPx() }
                    }
                    primaryH + statusH
                }
            }
        } else {
            null
        },
        topOverlay = { topInsetPx ->
            if (tab == CouiTab.Contribute) {
                val overlayGridMaxW = couiGridMaxWidth()
                val safeHorizontal = androidx.compose.foundation.layout.WindowInsets.displayCutout
                    .union(androidx.compose.foundation.layout.WindowInsets.navigationBars)
                    .only(if (useRail) WindowInsetsSides.End else WindowInsetsSides.Horizontal)
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .windowInsetsPadding(safeHorizontal)
                        .layout { measurable, constraints ->
                            if (!contribChrome.isFilterPinned) {
                                // 未吸顶时跳过绘制与触摸命中，同时完整保留组合树与记忆状态
                                layout(0, 0) {}
                            } else {
                                val placeable = measurable.measure(constraints)
                                layout(placeable.width, placeable.height) {
                                    placeable.placeRelative(0, topInsetPx())
                                }
                            }
                        },
                    contentAlignment = Alignment.TopCenter,
                ) {
                    Box(
                        modifier = if (overlayGridMaxW != androidx.compose.ui.unit.Dp.Unspecified) {
                            Modifier.widthIn(max = overlayGridMaxW).fillMaxWidth()
                        } else {
                            Modifier.fillMaxWidth()
                        },
                    ) {
                    ContributionFilterBar(
                        selectedType = holder.type,
                        selectedStatus = holder.status,
                        showStatusRow = !contribChrome.statusRowCollapsed,
                        pinned = true,
                        typeScrollState = contribChrome.pinnedTypeScrollState,
                        statusScrollState = contribChrome.pinnedStatusScrollState,
                        onSelectType = {
                            if (it == holder.type && contribChrome.statusRowCollapsed) {
                                contribChrome.statusRowCollapsed = false
                            } else {
                                holder.selectType(context, it)
                            }
                        },
                        onSelectStatus = { holder.selectStatus(context, it) },
                        onExpandStatusRow = { contribChrome.statusRowCollapsed = false },
                        onMeasureRowHeights = { primaryH, statusH ->
                            if (primaryH > 0) contribChrome.pinnedPrimaryHeightPx = primaryH
                            if (statusH > 0) contribChrome.pinnedStatusHeightPx = statusH
                        },
                    )
                    }
                }
            }
        },
        // 保持 COUI 原生悬浮底栏 + 居中紧凑官方 FloatingToolbar 分页胶囊（常驻组合树，滚动收起跳过模糊采样）；
        // 页码抽屉提升至 CouiContributionPage 内渲染，避免在 floatingToolbar 槽位里发生坐标错位。
        floatingToolbar = {
            val bottomOffset = if (useRail) 10.dp else with(density) { (navBarHeightPx.toDp() - 4.dp).coerceAtLeast(0.dp) }
            val pagerPresent = tab == CouiTab.Contribute &&
                (holder.items.isNotEmpty() || (holder.loading && holder.totalPages > 1)) &&
                !holder.notLoggedIn
            val pagerStartOffset = if (tab == CouiTab.Contribute) contribChrome.twoPaneLeftOffsetDp else 0.dp
            CouiContributionPager(
                holder = holder,
                present = pagerPresent,
                visible = !contribChrome.statusRowCollapsed,
                onOpenPagePicker = { contribChrome.showPagePicker = true },
                modifier = Modifier
                    .then(if (pagerStartOffset > 0.dp) Modifier.padding(start = pagerStartOffset) else Modifier)
                    .then(if (useRail) Modifier.navigationBarsPadding() else Modifier)
                    .padding(bottom = bottomOffset),
            )
        },
        bottomBar = {
            if (!useRail) {
                Box(
                    modifier = Modifier.onSizeChanged { size ->
                        if (size.height != navBarHeightPx) {
                            navBarHeightPx = size.height
                        }
                    },
                ) {
                    FloatingNavigationBar {
                        CouiTab.entries.forEach { item ->
                            FloatingNavigationBarItem(
                                selected = item.id == tab.id,
                                onClick = { onSelectTab(item) },
                                icon = item.icon,
                                label = stringResource(item.labelRes),
                            )
                        }
                    }
                }
            }
        },
        floatingOverlay = {
            // 一次性 v1.3.0 更新亮点抽屉（位于 floatingOverlay，走独立 ComponentDialog 宿主）
            CouiWhatsNewSheet(
                show = showWhatsNew,
                onDismiss = {
                    com.auramusic.wiki.classic.WhatsNewCatalog.markSeen(context)
                    showWhatsNew = false
                },
            )
            // COUI 原生「审核消息」未读收件箱抽屉（位于 layerBackdrop 之外，享有完整页面 backdrop 模糊）
            CouiAuditInboxSheet(
                show = showAuditInbox,
                entries = inboxEntries,
                onSelectEntry = { entry ->
                    showAuditInbox = false
                    CouiSettingsBridge.markInboxRead(context, entry.key)
                    if (CouiTab.Contribute !in visitedTabs) visitedTabs.add(CouiTab.Contribute)
                    tabId = CouiTab.Contribute.id
                    if (!entry.key.startsWith("push:")) {
                        holder.focusByKey(
                            context = context,
                            key = entry.key,
                            name = entry.name,
                            queryType = entry.type,
                            submitTime = entry.time,
                            onMessage = showShellMessage,
                        )
                    }
                },
                onMarkAllRead = {
                    CouiSettingsBridge.markAllInboxRead(context)
                    showAuditInbox = false
                },
                onDismiss = { showAuditInbox = false },
            )
            // 音频预览与评论抽屉留在 floatingOverlay 内，保留页面毛玻璃与弹窗层级。
            com.auramusic.wiki.classic.CouiShellAudioSheetsHost(
                shellState = audioShellState,
                onMinimize = { shellAudioMinimized = true },
                onDismissAudio = {
                    shellAudioRequest = null
                    shellAudioMinimized = false
                },
                onShowMessage = showShellMessage,
            )
        },
    ) { scope ->
        // 页面切换过渡与离场模糊（r35 严格参照原版 MotionManager.crossFade() 实现，彻底消除闪动跳变）：
        // 1) 同步捕捉 tab 变更：首帧即同步置位 outgoingTab 与 progress=0f，杜绝 LaunchedEffect 延迟 1 帧导致的先闪新页再闪回旧页；
        // 2) 离场页使用恒定 16dp 硬件 BlurEffect（API 31+），与原版 BLUR_RADIUS_DP=16f 完全一致，在单个 graphicsLayer 内动态读写，
        //    不增删 Modifier 节点，杜绝每帧重建 RenderEffect 引发的重绘闪烁；
        // 3) 时长 300ms * motionScale、位移 12dp * motionScale、M3 Emphasized 曲线，入场页 zIndex(1f) 叠于离场页之上；
        // 4) 静止与列表滚动期间 renderEffect=null、alpha=1f、translationY=0f，零额外 GPU/CPU 负担。
        val pageTransitionBlur = LocalCouiPageTransitionBlurEnabled.current
        val motionScale = LocalCouiMotionScale.current
        val motionsOn = motionScale > AppearanceManager.MOTION_OFF + 0.01f
        var committedTab by remember { mutableStateOf(tab) }
        var outgoingTab by remember { mutableStateOf<CouiTab?>(null) }
        var transitionToken by remember { mutableIntStateOf(0) }
        var transitionProgress by remember { mutableFloatStateOf(1f) }
        if (tab != committedTab) {
            val from = committedTab
            committedTab = tab
            if (motionsOn) {
                outgoingTab = from
                transitionProgress = 0f
                transitionToken++
            } else {
                outgoingTab = null
                transitionProgress = 1f
            }
        }
        val emphasizedEasing = remember { CubicBezierEasing(0.2f, 0f, 0f, 1f) }
        LaunchedEffect(transitionToken) {
            if (transitionToken > 0 && outgoingTab != null) {
                val durationMs = (300f * motionScale).toInt().coerceIn(140, 450)
                animate(
                    initialValue = 0f,
                    targetValue = 1f,
                    animationSpec = tween(durationMillis = durationMs, easing = emphasizedEasing),
                ) { value, _ ->
                    transitionProgress = value
                }
                outgoingTab = null
                transitionProgress = 1f
            }
        }
        val travelPx = with(density) { (12f * motionScale).dp.toPx() }
        val blurRadiusPx = with(density) { 16.dp.toPx() }
        val outgoingBlurEffect = remember(blurRadiusPx) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                BlurEffect(blurRadiusPx, blurRadiusPx, TileMode.Clamp)
            } else {
                null
            }
        }

        Box(Modifier.fillMaxSize()) {
            visitedTabs.forEach { visited ->
                key(visited.id) {
                    val active = visited == tab
                    val isOutgoing = visited == outgoingTab && transitionProgress < 0.999f
                    val shouldPlace = active || isOutgoing
                    val shouldPlaceState = rememberUpdatedState(shouldPlace)
                    val tabScrollBehavior = when (visited) {
                        CouiTab.Contribute -> contributeScrollBehavior
                        CouiTab.Wiki -> wikiScrollBehavior
                        CouiTab.Download -> downloadScrollBehavior
                        CouiTab.Upload -> uploadScrollBehavior
                    }
                    val currentTabScope = remember(scope.contentPadding, tabScrollBehavior, scope.backdrop) {
                        CouiPageContentScope(scope.contentPadding, tabScrollBehavior, scope.backdrop)
                    }
                    // 非活跃页冻结 scope 引用，避免当前页滚动引起顶栏高度变化时波及后台保活页重组/重测
                    val frozenScope = remember { mutableStateOf(currentTabScope) }
                    if (active && frozenScope.value != currentTabScope) {
                        frozenScope.value = currentTabScope
                    }
                    val activeState = rememberUpdatedState(active)
                    val outgoingState = rememberUpdatedState(isOutgoing)
                    val blurOnState = rememberUpdatedState(pageTransitionBlur)
                    // 仅在切页过渡窗口（outgoingTab != null）挂载图形层；静止与列表滚动期零 graphicsLayer 开销（回稳至 r34 帧耗时）
                    val isTransitioning = outgoingTab != null && (active || isOutgoing)
                    val transitionModifier = if (isTransitioning) {
                        Modifier
                            .zIndex(if (active) 1f else 0f)
                            .graphicsLayer {
                                val p = transitionProgress
                                if (outgoingState.value) {
                                    alpha = (1f - p).coerceIn(0f, 1f)
                                    translationY = 0f
                                    renderEffect = if (blurOnState.value) outgoingBlurEffect else null
                                } else if (activeState.value) {
                                    alpha = p.coerceIn(0f, 1f)
                                    translationY = (1f - p) * travelPx
                                    renderEffect = null
                                }
                            }
                    } else {
                        Modifier
                    }
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .layout { measurable, constraints ->
                                // 保留已测量的子项（Compose 在输入不变时直接复用缓存），防止 LazyColumn 回收重 subcompose；
                                // 非活跃且非离场页跳过 place 放置：零绘制、零触摸、切回时 < 2ms 瞬时恢复。
                                val placeable = measurable.measure(constraints)
                                layout(placeable.width, placeable.height) {
                                    if (shouldPlaceState.value) placeable.place(0, 0)
                                }
                            }
                            .then(transitionModifier),
                    ) {
                        val pageScope = frozenScope.value
                        when (visited) {
                            CouiTab.Contribute -> CouiContributionPage(
                                scope = pageScope,
                                holder = holder,
                                listState = contributionListState,
                                leftListState = contributionLeftListState,
                                snackbarHostState = snackbarHostState,
                                chromeState = contribChrome,
                                onOpenAudioPreview = { req ->
                                    shellAudioRequest = req
                                    shellAudioMinimized = false
                                },
                            )
                            CouiTab.Wiki -> CouiWikiPage(pageScope, wikiHolder, wikiListState, snackbarHostState, secondaryListState = wikiLeftListState)
                            CouiTab.Download -> CouiDownloadPage(
                                scope = pageScope,
                                state = downloadState,
                                listState = downloadListState,
                                snackbarHostState = snackbarHostState,
                                onTransferToAlbum = {
                                    uploadState.consumeTransferStash()
                                    if (CouiTab.Upload !in visitedTabs) visitedTabs.add(CouiTab.Upload)
                                    tabId = CouiTab.Upload.id
                                },
                                secondaryListState = downloadRightListState,
                            )
                            CouiTab.Upload -> CouiUploadPage(
                                scope = pageScope,
                                state = uploadState,
                                listState = uploadListState,
                                secondaryListState = uploadRightListState,
                                snackbarHostState = snackbarHostState,
                                onPickCoverGallery = onPickCoverGallery,
                                onPickCoverStorage = onPickCoverStorage,
                                onPickAudio = onPickAudio,
                                onPickFolder = onPickFolder,
                                onReplaceAudio = onReplaceAudio,
                            )
                        }
                    }
                }
            }
        }
    }
    }
    // 将音频预览最小化悬浮球与形变层置于 Scaffold 之外的根 Box 顶层（zIndex 30f），
    // 彻底避免被 Scaffold 内 topBar 文字、圆形按钮与 bottomBar 导航栏遮挡。
    if (shellAudioRequest != null) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .zIndex(30f),
        ) {
            val contribPagerVisible = tab == CouiTab.Contribute &&
                (holder.items.isNotEmpty() || (holder.loading && holder.totalPages > 1)) &&
                !holder.notLoggedIn &&
                !contribChrome.statusRowCollapsed
            val pagerClearancePx = if (contribPagerVisible) with(density) { 54.dp.toPx() } else 0f
            com.auramusic.wiki.classic.CouiShellAudioFloatingOverlay(
                shellState = audioShellState,
                onExpand = { shellAudioMinimized = false },
                onDismissAudio = {
                    com.auramusic.wiki.classic.CouiAudioSessionMirror.clear()
                    shellAudioRequest = null
                    shellAudioMinimized = false
                },
                bottomClearancePx = navBarHeightPx.toFloat() + pagerClearancePx,
            )
        }
    }
    }
}

@Composable
private fun CouiMainNavigationRail(
    selectedTab: CouiTab,
    onSelectTab: (CouiTab) -> Unit,
) {
    val colors = COUITheme.colorScheme
    val motionEnabled = LocalCouiMotionScale.current > AppearanceManager.MOTION_OFF + 0.01f
    val blurOn = LocalCouiBlurEnabled.current
    val blurStrength = LocalCouiBlurStrengthScale.current
    val context = LocalContext.current
    val rawHaptic = rememberCouiHaptic()
    val haptic: (CouiHapticEffect) -> Unit = remember(context, rawHaptic) {
        { effect ->
            if (com.auramusic.wiki.classic.HapticsManager.sceneEnabled(
                    context,
                    com.auramusic.wiki.classic.WikiPrefs.KEY_HAPTIC_SCENE_NAV,
                )
            ) {
                rawHaptic(effect)
            }
        }
    }
    val railSafeStart = WindowInsets.displayCutout
        .union(WindowInsets.navigationBars)
        .only(WindowInsetsSides.Start)

    val capsuleShape = RoundedCornerShape(28.dp)
    val capsuleAlpha = when {
        !blurOn -> 1f
        colors.isDark -> (0.86f + 0.04f * (blurStrength - 1f)).coerceIn(0.80f, 0.94f)
        else -> (0.93f + 0.03f * (blurStrength - 1f)).coerceIn(0.88f, 0.98f)
    }
    val capsuleBg = colors.cardBackground.copy(alpha = capsuleAlpha)
    val rimColor = if (colors.isDark) {
        Color.White.copy(alpha = if (blurOn) 0.14f else 0.08f)
    } else {
        colors.divider.copy(alpha = if (blurOn) 0.78f else 0.52f)
    }

    Box(
        modifier = Modifier
            .fillMaxHeight()
            .background(colors.backgroundWithCard)
            .windowInsetsPadding(railSafeStart)
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(start = 10.dp, end = 6.dp, top = 8.dp, bottom = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        val railWidthDp = com.auramusic.wiki.classic.WindowLayoutMetrics.navRailCapsuleWidthDp(LocalDensity.current.fontScale).dp
        Column(
            modifier = Modifier
                .width(railWidthDp)
                .couiCapsuleTouchMotion(enabled = motionEnabled)
                .background(capsuleBg, capsuleShape)
                .border(0.75.dp, rimColor, capsuleShape)
                .clip(capsuleShape)
                .padding(vertical = 10.dp, horizontal = 5.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterVertically),
        ) {
            CouiTab.entries.forEach { item ->
                val selected = item.id == selectedTab.id
                val itemTint by animateColorAsState(
                    targetValue = if (selected) colors.primary else colors.labelSecondary,
                    animationSpec = tween(if (motionEnabled) 180 else 0),
                    label = "railTint_${item.id}",
                )
                val pillBg by animateColorAsState(
                    targetValue = if (selected) {
                        colors.primary.copy(alpha = if (colors.isDark) 0.20f else 0.12f)
                    } else {
                        Color.Transparent
                    },
                    animationSpec = tween(if (motionEnabled) 180 else 0),
                    label = "railPill_${item.id}",
                )
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .couiOfficialTouchMotion(enabled = motionEnabled, pressScaleEnabled = true, claimDrag = false)
                        .clip(RoundedCornerShape(18.dp))
                        .background(pillBg)
                        .clickable {
                            haptic(CouiHapticEffect.Switch)
                            onSelectTab(item)
                        }
                        .padding(vertical = 8.dp, horizontal = 4.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Icon(
                        imageVector = item.icon,
                        contentDescription = stringResource(item.labelRes),
                        tint = itemTint,
                        modifier = Modifier.size(22.dp),
                    )
                    Spacer(Modifier.height(3.dp))
                    io.github.suqi8.coui.kmp.basic.Text(
                        text = stringResource(item.labelRes),
                        style = COUITheme.textStyles.caption.copy(
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                        ),
                        color = itemTint,
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}
