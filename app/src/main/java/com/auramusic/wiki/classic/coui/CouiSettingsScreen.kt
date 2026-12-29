package com.auramusic.wiki.classic.coui

import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.ui.Alignment
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.app.NotificationManagerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.LifecycleOwner
import com.auramusic.wiki.classic.AppearanceManager
import com.auramusic.wiki.classic.CouiAuditSettingsActivity
import com.auramusic.wiki.classic.CouiContributionSettingsActivity
import com.auramusic.wiki.classic.CouiDisplaySettingsActivity
import com.auramusic.wiki.classic.CouiDownloadSettingsActivity
import com.auramusic.wiki.classic.CouiRejectReasonsActivity
import com.auramusic.wiki.classic.CouiSettingsBridge
import com.auramusic.wiki.classic.PageActionButton
import com.auramusic.wiki.classic.PageActionKind
import com.auramusic.wiki.classic.R
import com.auramusic.wiki.classic.SessionManager
import com.auramusic.wiki.classic.SettingsBackupManager
import com.auramusic.wiki.classic.UiSwitchCoordinator
import com.auramusic.wiki.classic.WikiPrefs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import io.github.suqi8.coui.kmp.basic.Card
import io.github.suqi8.coui.kmp.basic.CardListGroup
import io.github.suqi8.coui.kmp.basic.Icon
import io.github.suqi8.coui.kmp.basic.Text
import io.github.suqi8.coui.kmp.blur.MaterialBlurDefaults
import io.github.suqi8.coui.kmp.layout.BottomSheetDefaults
import io.github.suqi8.coui.kmp.layout.DialogButtonBar
import io.github.suqi8.coui.kmp.layout.DialogButtonBarAction
import io.github.suqi8.coui.kmp.layout.DialogDefaults
import io.github.suqi8.coui.kmp.overlay.OverlayDialog
import io.github.suqi8.coui.kmp.preference.ArrowPreference
import io.github.suqi8.coui.kmp.preference.MarkPreference
import io.github.suqi8.coui.kmp.preference.PreferenceCategory
import io.github.suqi8.coui.kmp.theme.COUITheme

/**
 * COUI 设置主页：界面风格与各设置分类入口的 COUI 呈现。
 *
 * 所有数据都读写同一份设置存储，与原版设置页共用；
 * 在页面恢复时自动刷新各项实时状态摘要，并保持 ColorOS 17 一致的分组与彩色图标层级。
 */
@Composable
fun CouiSettingsScreen(
    onBack: () -> Unit,
    onSwitchToClassic: (saveDraft: Boolean, discardUnsaved: Boolean, onFailed: () -> Unit) -> Unit,
) {
    val context = LocalContext.current
    val refreshTheme = LocalCouiThemeRefresh.current
    val coroutineScope = rememberCoroutineScope()
    val colors = COUITheme.colorScheme
    var coui by remember { mutableStateOf(AppearanceManager.isCoui(context)) }
    var resumeTick by remember { mutableIntStateOf(0) }
    var showBackupSheet by remember { mutableStateOf(false) }
    var backupBannerText by remember { mutableStateOf<String?>(null) }
    var backupBannerError by remember { mutableStateOf(false) }
    var switchConfirmDirty by remember { mutableStateOf<UiSwitchCoordinator.DirtySummary?>(null) }
    var showDiscardConfirm by remember { mutableStateOf(false) }

    val exportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json"),
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        coroutineScope.launch {
            val err = withContext(Dispatchers.IO) {
                try {
                    val json = SettingsBackupManager.exportJson(context)
                    context.contentResolver.openOutputStream(uri)?.use { out ->
                        out.write(json.toByteArray(Charsets.UTF_8))
                        out.flush()
                    } ?: error("无法打开输出文件")
                    null
                } catch (e: Exception) {
                    e.message ?: "unknown"
                }
            }
            if (err == null) {
                backupBannerError = false
                backupBannerText = context.getString(R.string.settings_backup_export_ok)
            } else {
                backupBannerError = true
                backupBannerText = context.getString(R.string.settings_backup_export_failed, err)
            }
        }
    }

    val importLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        coroutineScope.launch {
            val outcome = withContext(Dispatchers.IO) {
                try {
                    val raw = context.contentResolver.openInputStream(uri)?.use { input ->
                        input.bufferedReader(Charsets.UTF_8).readText()
                    } ?: error("无法读取备份文件")
                    Result.success(SettingsBackupManager.importJson(context, raw))
                } catch (e: Exception) {
                    Result.failure(e)
                }
            }
            outcome.onSuccess { res ->
                backupBannerError = res.importedCount == 0
                backupBannerText = when {
                    res.importedCount == 0 -> context.getString(R.string.settings_backup_import_empty)
                    res.skippedCount > 0 -> context.getString(
                        R.string.settings_backup_import_partial,
                        res.importedCount,
                        res.skippedCount,
                    )
                    else -> context.getString(R.string.settings_backup_import_ok, res.importedCount)
                }
                if (res.importedCount > 0) {
                    AppearanceManager.applyDefaultNightMode(context)
                    if (!AppearanceManager.isCoui(context)) {
                        val dirty = UiSwitchCoordinator.inspectCurrentDirty(context)
                        AppearanceManager.setUiStyle(context, AppearanceManager.UI_STYLE_COUI)
                        onSwitchToClassic(dirty.hasUnsavedWork(), false) { coui = true }
                        return@onSuccess
                    }
                    resumeTick++
                    refreshTheme()
                }
            }.onFailure { e ->
                backupBannerError = true
                backupBannerText = context.getString(
                    R.string.settings_backup_import_failed,
                    e.message ?: "unknown",
                )
            }
        }
    }

    val lifecycleOwner = context as? LifecycleOwner
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                resumeTick++
            }
        }
        lifecycleOwner?.lifecycle?.addObserver(observer)
        onDispose { lifecycleOwner?.lifecycle?.removeObserver(observer) }
    }

    val appearanceSummary = remember(resumeTick) {
        AppearanceSummaryState(
            themeRes = AppearanceManager.themeLabelRes(AppearanceManager.themeMode(context)),
            paletteRes = AppearanceManager.activePaletteLabelRes(context),
            fontRes = AppearanceManager.fontLabelRes(AppearanceManager.fontScale(context)),
        )
    }
    val displayState = remember(resumeTick) {
        DisplaySummaryState(
            showCovers = WikiPrefs.showContributionCovers(context),
            showTransport = WikiPrefs.showTransportCard(context),
            showAccount = WikiPrefs.showAccountCard(context),
            showSearch = WikiPrefs.showContributionSearch(context),
        )
    }
    val notifEnabled = remember(resumeTick) {
        try {
            NotificationManagerCompat.from(context).areNotificationsEnabled()
        } catch (e: Exception) {
            true
        }
    }
    val auditEnabled = remember(resumeTick) { WikiPrefs.backgroundAuditEnabled(context) }
    val auditInterval = remember(resumeTick) { WikiPrefs.pollingIntervalMinutes(context) }
    val accountLoggedIn = remember(resumeTick) { SessionManager.isLoggedIn(context) }
    val accountName = remember(resumeTick) { SessionManager.displayName(context) }
    val rejectSummary = remember(resumeTick) { CouiSettingsBridge.rejectReasonsSummary(context) }
    var downloadSummary by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(resumeTick) {
        downloadSummary = withContext(Dispatchers.IO) {
            CouiSettingsBridge.loadDownloadSummaryAndAutoClean(context)
        }
    }
    val appVersion = remember {
        try {
            context.packageManager.getPackageInfo(context.packageName, 0).versionName.orEmpty()
        } catch (e: Exception) {
            ""
        }
    }

    val useTwoCol = couiUseTwoPane()
    val settingsOverlays: @Composable () -> Unit = {
            CouiBottomSheet(
                show = showBackupSheet,
                title = stringResource(R.string.settings_group_backup),
                showInMaxHeight = false,
                showDragHandle = true,
                enablePullUp = false,
                backgroundColor = BottomSheetDefaults.backgroundColor(),
                onDismissRequest = { showBackupSheet = false },
            ) {
                val backupScrollState = rememberScrollState()
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 460.dp)
                        .couiSheetFadingEdges(backupScrollState)
                        .verticalScroll(backupScrollState)
                        .navigationBarsPadding()
                        .padding(horizontal = 20.dp)
                        .padding(bottom = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(
                        text = stringResource(R.string.settings_backup_note),
                        style = COUITheme.textStyles.bodyS,
                        color = colors.labelSecondary,
                    )
                    val statusMsg = backupBannerText
                    if (!statusMsg.isNullOrBlank()) {
                        val tint = if (backupBannerError) colors.error else colors.green
                        Text(
                            text = statusMsg,
                            style = COUITheme.textStyles.bodyXS,
                            color = tint,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(tint.copy(alpha = if (colors.isDark) 0.18f else 0.10f))
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                        )
                    }
                    Spacer(Modifier.height(2.dp))
                    PageActionButton(
                        text = stringResource(R.string.settings_backup_export),
                        kind = PageActionKind.Primary,
                        modifier = Modifier.fillMaxWidth(),
                        onClick = { exportLauncher.launch(SettingsBackupManager.defaultBackupFileName()) },
                    )
                    PageActionButton(
                        text = stringResource(R.string.settings_backup_import),
                        kind = PageActionKind.Tonal,
                        accent = colors.primary,
                        modifier = Modifier.fillMaxWidth(),
                        onClick = { importLauncher.launch(arrayOf("application/json", "text/plain", "*/*")) },
                    )
                }
            }
            val pendingDirty = switchConfirmDirty
            val dialogBlur = panelBlur(MaterialBlurDefaults::dialog)
            OverlayDialog(
                show = pendingDirty != null,
                title = stringResource(R.string.ui_switch_unsaved_title),
                summary = if (pendingDirty != null) UiSwitchCoordinator.buildConfirmMessage(context, pendingDirty) else "",
                backgroundModifier = dialogBlur?.backgroundModifier ?: Modifier,
                backgroundColor = dialogBlur?.backgroundColor ?: DialogDefaults.backgroundColor(),
                materialStroke = dialogBlur != null,
                onDismissRequest = { switchConfirmDirty = null; coui = true },
                content = {
                    DialogButtonBar(
                        positive = DialogButtonBarAction(
                            text = stringResource(R.string.ui_switch_save_and_switch),
                            onClick = {
                                switchConfirmDirty = null
                                coui = false
                                onSwitchToClassic(true, false) { coui = true }
                            },
                        ),
                        neutral = DialogButtonBarAction(
                            text = stringResource(R.string.ui_switch_discard_entry),
                            onClick = {
                                switchConfirmDirty = null
                                showDiscardConfirm = true
                            },
                        ),
                        negative = DialogButtonBarAction(
                            text = stringResource(R.string.ui_switch_stay),
                            onClick = { switchConfirmDirty = null; coui = true },
                        ),
                    )
                },
            )
            OverlayDialog(
                show = showDiscardConfirm,
                title = stringResource(R.string.ui_switch_discard_confirm_title),
                summary = stringResource(R.string.ui_switch_discard_confirm_msg),
                backgroundModifier = dialogBlur?.backgroundModifier ?: Modifier,
                backgroundColor = dialogBlur?.backgroundColor ?: DialogDefaults.backgroundColor(),
                materialStroke = dialogBlur != null,
                onDismissRequest = { showDiscardConfirm = false; coui = true },
                content = {
                    DialogButtonBar(
                        negative = DialogButtonBarAction(
                            text = stringResource(R.string.ui_switch_stay),
                            onClick = { showDiscardConfirm = false; coui = true },
                        ),
                        positive = null,
                        neutral = DialogButtonBarAction(
                            text = stringResource(R.string.ui_switch_discard_and_switch),
                            onClick = {
                                showDiscardConfirm = false
                                coui = false
                                onSwitchToClassic(false, true) { coui = true }
                            },
                        ),
                    )
                },
            )
    }

    val leftSettingsGroups: LazyListScope.() -> Unit = {
        item(key = "ui_style") {
            PreferenceCategory(title = stringResource(R.string.appearance_ui_style))
            Card(modifier = Modifier.padding(horizontal = 16.dp).padding(bottom = 16.dp)) {
                CardListGroup {
                    item {
                        MarkPreference(
                            title = stringResource(R.string.appearance_ui_style_classic),
                            summary = stringResource(R.string.coui_settings_style_classic_desc),
                            checked = !coui,
                            onClick = {
                                if (coui) {
                                    val dirty = UiSwitchCoordinator.inspectCurrentDirty(context)
                                    if (dirty.hasUnsavedWork()) {
                                        switchConfirmDirty = dirty
                                    } else {
                                        coui = false
                                        onSwitchToClassic(false, false) { coui = true }
                                    }
                                }
                            },
                        )
                    }
                    item {
                        MarkPreference(
                            title = stringResource(R.string.appearance_ui_style_coui),
                            summary = stringResource(R.string.coui_settings_style_coui_desc),
                            checked = coui,
                            onClick = { },
                        )
                    }
                }
            }
        }

        item(key = "group_ui") {
            PreferenceCategory(title = stringResource(R.string.settings_section_general))
            Card(modifier = Modifier.padding(horizontal = 16.dp).padding(bottom = 16.dp)) {
                CardListGroup {
                    item {
                        ArrowPreference(
                            title = stringResource(R.string.settings_group_appearance),
                            summary = stringResource(
                                R.string.settings_summary_appearance,
                                stringResource(appearanceSummary.themeRes),
                                stringResource(appearanceSummary.paletteRes),
                                stringResource(appearanceSummary.fontRes),
                            ),
                            startAction = { CouiRowVectorIcon(CouiSemanticIcons.Appearance, colors.primary) },
                            onClick = { context.startActivity(Intent(context, CouiAppearanceActivity::class.java)) },
                        )
                    }
                    item {
                        val shownLabel = stringResource(R.string.settings_state_shown)
                        val hiddenLabel = stringResource(R.string.settings_state_hidden)
                        ArrowPreference(
                            title = stringResource(R.string.settings_group_display),
                            summary = stringResource(
                                R.string.settings_summary_display_stacked,
                                stringResource(
                                    if (displayState.showCovers) R.string.settings_summary_display_on
                                    else R.string.settings_summary_display_off,
                                ),
                                stringResource(
                                    R.string.settings_summary_display_cards,
                                    if (displayState.showTransport) shownLabel else hiddenLabel,
                                    if (displayState.showAccount) shownLabel else hiddenLabel,
                                    if (displayState.showSearch) shownLabel else hiddenLabel,
                                ),
                            ),
                            startAction = { CouiRowVectorIcon(CouiSemanticIcons.Grid, colors.blue) },
                            onClick = { context.startActivity(Intent(context, CouiDisplaySettingsActivity::class.java)) },
                        )
                    }
                    item {
                        ArrowPreference(
                            title = stringResource(R.string.settings_group_contrib),
                            summary = stringResource(R.string.settings_contrib_desc),
                            startAction = { SettingsRowIcon(CouiSemanticIcons.GestureTapRes, colors.violet) },
                            onClick = { context.startActivity(Intent(context, CouiContributionSettingsActivity::class.java)) },
                        )
                    }
                }
            }
        }

    }

    val rightSettingsGroups: LazyListScope.() -> Unit = {
        item(key = "group_business") {
            PreferenceCategory(title = stringResource(R.string.coui_settings_section_more))
            Card(modifier = Modifier.padding(horizontal = 16.dp).padding(bottom = 16.dp)) {
                CardListGroup {
                    item {
                        ArrowPreference(
                            title = stringResource(R.string.settings_group_download),
                            summary = downloadSummary ?: stringResource(R.string.settings_download_desc),
                            startAction = { CouiRowVectorIcon(CouiSemanticIcons.FileDownloads, colors.azure) },
                            onClick = { context.startActivity(Intent(context, CouiDownloadSettingsActivity::class.java)) },
                        )
                    }
                    item {
                        ArrowPreference(
                            title = stringResource(R.string.settings_group_notification),
                            summary = stringResource(
                                if (notifEnabled) R.string.settings_summary_notification_on
                                else R.string.settings_summary_notification_off,
                            ),
                            startAction = { CouiRowDrawableIcon(CouiSemanticIcons.NotificationRes, colors.orange) },
                            onClick = { context.startActivity(Intent(context, CouiNotificationSettingsActivity::class.java)) },
                        )
                    }
                    item {
                        ArrowPreference(
                            title = stringResource(R.string.settings_group_audit),
                            summary = if (auditEnabled) {
                                stringResource(R.string.settings_summary_audit_on, auditInterval)
                            } else {
                                stringResource(R.string.settings_summary_audit_off)
                            },
                            startAction = { CouiRowVectorIcon(CouiSemanticIcons.AuditSchedule, colors.green) },
                            onClick = { context.startActivity(Intent(context, CouiAuditSettingsActivity::class.java)) },
                        )
                    }
                    item {
                        ArrowPreference(
                            title = stringResource(R.string.settings_group_reject_reasons),
                            summary = rejectSummary,
                            startAction = { CouiRowDrawableIcon(CouiSemanticIcons.RejectRuleRes, colors.error) },
                            onClick = { context.startActivity(Intent(context, CouiRejectReasonsActivity::class.java)) },
                        )
                    }
                }
            }
        }

        item(key = "group_account") {
            PreferenceCategory(title = stringResource(R.string.settings_section_other))
            Card(modifier = Modifier.padding(horizontal = 16.dp).padding(bottom = 16.dp)) {
                CardListGroup {
                    item {
                        ArrowPreference(
                            title = stringResource(R.string.settings_group_account),
                            summary = if (accountLoggedIn) {
                                stringResource(
                                    R.string.settings_summary_account_on,
                                    accountName.ifEmpty { stringResource(R.string.login_account_unknown) },
                                )
                            } else {
                                stringResource(R.string.settings_summary_account_off)
                            },
                            startAction = { CouiRowVectorIcon(CouiSemanticIcons.Account, colors.primary) },
                            onClick = { context.startActivity(Intent(context, CouiAccountSettingsActivity::class.java)) },
                        )
                    }
                    item {
                        ArrowPreference(
                            title = stringResource(R.string.settings_group_backup),
                            summary = stringResource(R.string.settings_backup_summary),
                            startAction = { CouiRowVectorIcon(CouiSemanticIcons.Backup, colors.cyan) },
                            onClick = {
                                backupBannerText = null
                                backupBannerError = false
                                showBackupSheet = true
                            },
                        )
                    }
                    item {
                        val activity = context as? android.app.Activity
                        var checkingUpdate by remember { mutableStateOf(false) }
                        ArrowPreference(
                            title = stringResource(R.string.settings_group_update),
                            summary = if (checkingUpdate) {
                                stringResource(R.string.update_checking)
                            } else {
                                stringResource(
                                    R.string.settings_summary_update,
                                    CouiSettingsBridge.currentVersion(context),
                                )
                            },
                            enabled = !checkingUpdate,
                            startAction = {
                                CouiActionLeadingSlot(
                                    busy = checkingUpdate,
                                    busyState = CouiDotsState.Connecting,
                                    idleIcon = CouiSemanticIcons.Update,
                                    tint = colors.blue,
                                    size = CouiSemanticIcons.RowSize,
                                )
                            },
                            onClick = {
                                if (activity != null && !checkingUpdate) {
                                    checkingUpdate = true
                                    CouiSettingsBridge.checkUpdateManually(activity) {
                                        checkingUpdate = false
                                    }
                                }
                            },
                        )
                    }
                    item {
                        ArrowPreference(
                            title = stringResource(R.string.settings_group_about),
                            summary = stringResource(R.string.settings_group_about_desc),
                            startAction = { CouiRowVectorIcon(CouiSemanticIcons.Info, colors.labelSecondary) },
                            endActions = if (appVersion.isNotEmpty()) {
                                {
                                    Text(
                                        text = appVersion,
                                        style = COUITheme.textStyles.bodyM,
                                        color = colors.labelTertiary,
                                    )
                                }
                            } else {
                                {}
                            },
                            onClick = { context.startActivity(Intent(context, CouiAboutSettingsActivity::class.java)) },
                        )
                    }
                }
            }
        }
    }

    if (useTwoCol) {
        val leftListState = rememberLazyListState()
        val rightListState = rememberLazyListState()
        CouiPageScaffold(
            title = stringResource(R.string.settings_title),
            onBack = onBack,
            topBarStyle = CouiTopBarStyle.SettingsHome,
            wide = true,
            listState = leftListState,
            secondaryListState = rightListState,
        ) { scope ->
            Box(Modifier.fillMaxSize()) {
                Row(
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .widthIn(max = 1140.dp)
                        .fillMaxSize(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    LazyColumn(
                        state = leftListState,
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .couiPageScroll(scope),
                        contentPadding = scope.contentPadding,
                        flingBehavior = io.github.suqi8.coui.kmp.utils.rememberCOUIFlingBehavior(),
                    ) {
                        leftSettingsGroups()
                        item(key = "settings_left_tail") { Spacer(Modifier.height(24.dp)) }
                    }
                    LazyColumn(
                        state = rightListState,
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .couiPageScroll(scope),
                        contentPadding = scope.contentPadding,
                        flingBehavior = io.github.suqi8.coui.kmp.utils.rememberCOUIFlingBehavior(),
                    ) {
                        rightSettingsGroups()
                        item(key = "settings_right_tail") { Spacer(Modifier.height(24.dp)) }
                    }
                }
                settingsOverlays()
            }
        }
    } else {
        CouiPage(
            title = stringResource(R.string.settings_title),
            onBack = onBack,
            topBarStyle = CouiTopBarStyle.SettingsHome,
            wide = isWideWindow(),
            overlays = settingsOverlays,
        ) {
            leftSettingsGroups()
            rightSettingsGroups()
        }
    }
}

private class AppearanceSummaryState(
    val themeRes: Int,
    val paletteRes: Int,
    val fontRes: Int,
)

private class DisplaySummaryState(
    val showCovers: Boolean,
    val showTransport: Boolean,
    val showAccount: Boolean,
    val showSearch: Boolean,
)

@Composable
private fun SettingsRowIcon(resId: Int, tint: Color) {
    Icon(
        painter = painterResource(resId),
        contentDescription = null,
        tint = tint,
        modifier = Modifier.size(24.dp),
    )
}
