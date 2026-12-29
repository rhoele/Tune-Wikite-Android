package com.auramusic.wiki.classic

import android.app.Activity
import android.content.Intent
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.auramusic.wiki.classic.coui.CouiActivity
import com.auramusic.wiki.classic.coui.CouiPage
import com.auramusic.wiki.classic.coui.CouiSettingsAdaptivePage
import com.auramusic.wiki.classic.coui.clearFocusOnBlankTap
import com.auramusic.wiki.classic.coui.couiSheetFadingEdges
import com.auramusic.wiki.classic.coui.isWideWindow
import com.auramusic.wiki.classic.coui.panelBlur
import io.github.suqi8.coui.kmp.basic.BasicComponent
import io.github.suqi8.coui.kmp.basic.BasicComponentDefaults
import io.github.suqi8.coui.kmp.basic.Card
import io.github.suqi8.coui.kmp.basic.CardListGroup
import io.github.suqi8.coui.kmp.basic.HorizontalDivider
import io.github.suqi8.coui.kmp.basic.Icon
import io.github.suqi8.coui.kmp.basic.SnackbarHostState
import io.github.suqi8.coui.kmp.basic.Text
import io.github.suqi8.coui.kmp.basic.TextField
import io.github.suqi8.coui.kmp.basic.TextFieldMode
import io.github.suqi8.coui.kmp.blur.MaterialBlurDefaults
import io.github.suqi8.coui.kmp.layout.BottomSheetDefaults
import io.github.suqi8.coui.kmp.layout.DialogButtonBar
import io.github.suqi8.coui.kmp.layout.DialogButtonBarAction
import io.github.suqi8.coui.kmp.layout.DialogDefaults
import com.auramusic.wiki.classic.coui.CouiBottomSheet
import com.auramusic.wiki.classic.coui.couiSheetBottomInsetPadding
import io.github.suqi8.coui.kmp.overlay.OverlayDialog
import io.github.suqi8.coui.kmp.preference.ArrowPreference
import io.github.suqi8.coui.kmp.preference.OverlayDropdownPreference
import io.github.suqi8.coui.kmp.preference.PreferenceCategory
import io.github.suqi8.coui.kmp.preference.SliderPreference
import io.github.suqi8.coui.kmp.preference.SwitchPreference
import io.github.suqi8.coui.kmp.theme.COUITheme
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

// ======================================================================
// 1. 设置二级页：显示（COUI，与原版 DisplaySettingsActivity 共享 WikiPrefs）
// ======================================================================

class CouiDisplaySettingsActivity : CouiActivity() {
    @Composable
    override fun Content() {
        CouiDisplaySettingsScreen(onBack = { finish() })
    }
}

@Composable
private fun CouiDisplaySettingsScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val colors = COUITheme.colorScheme

    var showCovers by remember { mutableStateOf(WikiPrefs.showContributionCovers(context)) }
    var showTransport by remember { mutableStateOf(WikiPrefs.showTransportCard(context)) }
    var showAccount by remember { mutableStateOf(WikiPrefs.showAccountCard(context)) }
    var showSearch by remember { mutableStateOf(WikiPrefs.showContributionSearch(context)) }
    var compactSearch by remember { mutableStateOf(WikiPrefs.compactSearchLayout(context)) }

    val layoutLabels = listOf(
        stringResource(R.string.settings_search_layout_normal),
        stringResource(R.string.settings_search_layout_compact),
    )

    CouiSettingsAdaptivePage(
        title = stringResource(R.string.display_title),
        onBack = onBack,
        leftContent = {
        item(key = "disp_list") {
            PreferenceCategory(title = stringResource(R.string.settings_section_display))
            Card(modifier = Modifier.padding(horizontal = 16.dp).padding(bottom = 16.dp)) {
                CardListGroup {
                    item {
                        SwitchPreference(
                            title = stringResource(R.string.settings_show_covers),
                            summary = stringResource(R.string.settings_show_covers_desc),
                            startAction = { ExtSettingsIcon(com.auramusic.wiki.classic.coui.CouiSemanticIcons.Album, colors.primary) },
                            checked = showCovers,
                            onCheckedChange = { checked ->
                                showCovers = checked
                                WikiPrefs.setShowContributionCovers(context, checked)
                            },
                        )
                    }
                }
            }
        }

        },
        rightContent = {
        item(key = "disp_cards") {
            PreferenceCategory(title = stringResource(R.string.settings_section_display_cards))
            Card(modifier = Modifier.padding(horizontal = 16.dp).padding(bottom = 16.dp)) {
                CardListGroup {
                    item {
                        SwitchPreference(
                            title = stringResource(R.string.settings_show_transport_card),
                            summary = stringResource(R.string.settings_show_transport_card_desc),
                            startAction = { ExtSettingsIcon(com.auramusic.wiki.classic.coui.CouiSemanticIcons.Layers, colors.blue) },
                            checked = showTransport,
                            onCheckedChange = { checked ->
                                showTransport = checked
                                WikiPrefs.setShowTransportCard(context, checked)
                            },
                        )
                    }
                    item {
                        SwitchPreference(
                            title = stringResource(R.string.settings_show_account_card),
                            summary = stringResource(R.string.settings_show_account_card_desc),
                            startAction = { ExtSettingsIcon(com.auramusic.wiki.classic.coui.CouiSemanticIcons.Account, colors.azure) },
                            checked = showAccount,
                            onCheckedChange = { checked ->
                                showAccount = checked
                                WikiPrefs.setShowAccountCard(context, checked)
                            },
                        )
                    }
                    item {
                        SwitchPreference(
                            title = stringResource(R.string.settings_show_search),
                            summary = stringResource(R.string.settings_show_search_desc),
                            startAction = { ExtSettingsIcon(com.auramusic.wiki.classic.coui.CouiSemanticIcons.Search, colors.orange) },
                            checked = showSearch,
                            onCheckedChange = { checked ->
                                showSearch = checked
                                WikiPrefs.setShowContributionSearch(context, checked)
                            },
                        )
                    }
                }
                Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
                    Text(
                        text = stringResource(R.string.settings_section_display_cards_desc),
                        style = COUITheme.textStyles.bodyS,
                        color = colors.labelTertiary,
                    )
                }
            }
        }

        item(key = "disp_search_layout") {
            PreferenceCategory(title = stringResource(R.string.settings_section_search_card))
            Card(modifier = Modifier.padding(horizontal = 16.dp).padding(bottom = 16.dp)) {
                CardListGroup {
                    item {
                        OverlayDropdownPreference(
                            title = stringResource(R.string.settings_search_layout_title),
                            summary = stringResource(R.string.settings_search_layout_desc),
                            startAction = { ExtSettingsIcon(com.auramusic.wiki.classic.coui.CouiSemanticIcons.NavStyleRes, colors.violet) },
                            items = layoutLabels,
                            selectedIndex = if (compactSearch) 1 else 0,
                            onSelectedIndexChange = { index ->
                                val target = index == 1
                                compactSearch = target
                                WikiPrefs.setCompactSearchLayout(context, target)
                            },
                        )
                    }
                }
            }
        }
        },
    )
}

// ======================================================================
// 2. 设置二级页：后台审核提醒（COUI，与原版 AuditSettingsActivity 共享业务）
// ======================================================================

class CouiAuditSettingsActivity : CouiActivity() {

    private var resumeTick by mutableIntStateOf(0)

    override fun onResume() {
        super.onResume()
        resumeTick++
    }

    @Composable
    override fun Content() {
        CouiAuditSettingsScreen(onBack = { finish() }, tick = resumeTick)
    }
}

@Composable
private fun CouiAuditSettingsScreen(onBack: () -> Unit, tick: Int) {
    val context = LocalContext.current
    val activity = context as? Activity
    val colors = COUITheme.colorScheme
    val snackbarHostState = remember { SnackbarHostState() }
    val coroutineScope = rememberCoroutineScope()

    var auditEnabled by remember(tick) { mutableStateOf(WikiPrefs.backgroundAuditEnabled(context)) }
    val loggedIn = remember(tick) { SessionManager.isLoggedIn(context) }
    val batteryIgnored = remember(tick) { KeepAliveHelper.isBatteryOptimizationIgnored(context) }
    val exactAlarmAllowed = remember(tick) { KeepAliveHelper.canScheduleExactAlarms(context) }
    var lastAlarmExact by remember(tick) { mutableStateOf(WikiPrefs.lastAlarmExact(context)) }
    LaunchedEffect(tick, exactAlarmAllowed) {
        if (AuditAlarmReceiver.shouldResyncExactAlarmMode(
                exactAlarmAllowed,
                WikiPrefs.lastAlarmExact(context),
                WikiPrefs.backgroundAuditEnabled(context),
                WikiPrefs.hasCookie(context),
            )
        ) {
            AuditAlarmReceiver.schedule(context, true)
            lastAlarmExact = WikiPrefs.lastAlarmExact(context)
        }
    }
    val notifyEnabled = remember(tick) {
        try {
            androidx.core.app.NotificationManagerCompat.from(context).areNotificationsEnabled()
        } catch (_: Exception) {
            true
        }
    }
    val lastCheckText = remember(tick, exactAlarmAllowed, lastAlarmExact) {
        val at = WikiPrefs.lastAuditCheckAt(context)
        if (at <= 0L) {
            context.getString(R.string.settings_audit_last_check_never)
        } else {
            val timeStr = java.text.SimpleDateFormat("MM-dd HH:mm:ss", java.util.Locale.CHINA)
                .format(java.util.Date(at))
            val src = WikiPrefs.lastAuditCheckSource(context).ifEmpty { "后台轮询" }
            val mode = context.getString(
                if (lastAlarmExact) R.string.settings_audit_mode_exact
                else R.string.settings_audit_mode_best_effort,
            )
            context.getString(R.string.settings_audit_last_check, timeStr, src, mode)
        }
    }
    var sliderMinutes by remember(tick) {
        mutableFloatStateOf(snapAuditInterval(WikiPrefs.pollingIntervalMinutes(context)).toFloat())
    }
    var showAutoStartGuide by remember { mutableStateOf(false) }

    val osName = remember { KeepAliveHelper.osName() }
    val currentMinutes = snapAuditInterval(sliderMinutes.roundToInt())
    val roundsPer12h = maxOf(1, 720 / maxOf(1, currentMinutes))
    val stepCount = ((WikiPrefs.MAX_INTERVAL_MINUTES - WikiPrefs.MIN_INTERVAL_MINUTES) /
        maxOf(1, WikiPrefs.INTERVAL_STEP_MINUTES) - 1).coerceAtLeast(0)

    CouiSettingsAdaptivePage(
        title = stringResource(R.string.settings_group_audit),
        onBack = onBack,
        snackbarHostState = snackbarHostState,
        overlays = {
            val blur = panelBlur(MaterialBlurDefaults::dialog)
            OverlayDialog(
                show = showAutoStartGuide,
                title = stringResource(R.string.settings_oem_autostart_title),
                summary = stringResource(R.string.settings_oem_autostart_guide, osName),
                backgroundModifier = blur?.backgroundModifier ?: Modifier,
                backgroundColor = blur?.backgroundColor ?: DialogDefaults.backgroundColor(),
                materialStroke = blur != null,
                onDismissRequest = { showAutoStartGuide = false },
                content = {
                    DialogButtonBar(
                        negative = DialogButtonBarAction(
                            text = stringResource(R.string.au_action_cancel),
                            onClick = { showAutoStartGuide = false },
                        ),
                        positive = DialogButtonBarAction(
                            text = stringResource(R.string.settings_oem_autostart_open_details),
                            onClick = {
                                showAutoStartGuide = false
                                if (activity != null) KeepAliveHelper.openAppDetails(activity)
                            },
                        ),
                    )
                },
            )
        },
        leftContent = {
        item(key = "audit_switch") {
            PreferenceCategory(title = stringResource(R.string.settings_section_experience_switches))
            Card(modifier = Modifier.padding(horizontal = 16.dp).padding(bottom = 16.dp)) {
                CardListGroup {
                    item {
                        SwitchPreference(
                            title = stringResource(R.string.settings_bg_audit),
                            summary = stringResource(
                                if (loggedIn) R.string.settings_bg_audit_desc
                                else R.string.settings_bg_audit_need_login,
                            ),
                            startAction = { ExtSettingsIcon(com.auramusic.wiki.classic.coui.CouiSemanticIcons.AuditSchedule, colors.green) },
                            checked = auditEnabled,
                            onCheckedChange = { checked ->
                                auditEnabled = checked
                                WikiPrefs.get(context).edit()
                                    .putBoolean(WikiPrefs.KEY_BG_AUDIT, checked)
                                    .apply()
                                if (checked) {
                                    if (SessionManager.isLoggedIn(context)) {
                                        AuditPollingService.restart(context)
                                        lastAlarmExact = WikiPrefs.lastAlarmExact(context)
                                    } else {
                                        coroutineScope.launch {
                                            snackbarHostState.showSnackbar(
                                                context.getString(R.string.settings_cookie_need_login),
                                            )
                                        }
                                    }
                                } else {
                                    AuditPollingService.stop(context)
                                }
                            },
                        )
                    }
                }
            }
        }

        item(key = "audit_interval") {
            PreferenceCategory(title = stringResource(R.string.settings_section_audit_polling))
            Card(modifier = Modifier.padding(horizontal = 16.dp).padding(bottom = 16.dp)) {
                CardListGroup {
                    item {
                        SliderPreference(
                            value = sliderMinutes,
                            onValueChange = { value ->
                                sliderMinutes = snapAuditInterval(value.roundToInt()).toFloat()
                            },
                            onValueChangeFinished = {
                                val target = snapAuditInterval(sliderMinutes.roundToInt())
                                if (target != WikiPrefs.pollingIntervalMinutes(context)) {
                                    WikiPrefs.get(context).edit()
                                        .putInt(WikiPrefs.KEY_INTERVAL, target)
                                        .apply()
                                    if (WikiPrefs.backgroundAuditEnabled(context) &&
                                        SessionManager.isLoggedIn(context)
                                    ) {
                                        AuditPollingService.restart(context)
                                        lastAlarmExact = WikiPrefs.lastAlarmExact(context)
                                    }
                                    coroutineScope.launch {
                                        snackbarHostState.showSnackbar(
                                            context.getString(R.string.settings_interval_saved, target),
                                        )
                                    }
                                }
                            },
                            title = stringResource(R.string.settings_audit_interval_title),
                            summary = stringResource(R.string.settings_audit_interval_cost, roundsPer12h * 3),
                            valueText = stringResource(R.string.settings_interval_minutes, currentMinutes),
                            valueRange = WikiPrefs.MIN_INTERVAL_MINUTES.toFloat()..WikiPrefs.MAX_INTERVAL_MINUTES.toFloat(),
                            steps = stepCount,
                        )
                    }
                }
                Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
                    Text(
                        text = stringResource(R.string.settings_audit_interval_slider_desc),
                        style = COUITheme.textStyles.bodyS,
                        color = colors.labelTertiary,
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = lastCheckText,
                        style = COUITheme.textStyles.bodyXS,
                        color = colors.labelSecondary,
                    )
                }
            }
        }

        },
        rightContent = {
        item(key = "audit_keep_alive") {
            PreferenceCategory(title = stringResource(R.string.settings_section_keep_alive))
            Card(modifier = Modifier.padding(horizontal = 16.dp).padding(bottom = 16.dp)) {
                CardListGroup {
                    item {
                        ArrowPreference(
                            title = stringResource(R.string.settings_battery_opt_title),
                            summary = stringResource(R.string.settings_battery_opt_desc),
                            startAction = {
                                ExtSettingsIcon(
                                    R.drawable.ic_battery_charging_full,
                                    if (batteryIgnored) colors.green else colors.orange,
                                )
                            },
                            endActions = {
                                Text(
                                    text = stringResource(
                                        if (batteryIgnored) R.string.settings_battery_opt_yes
                                        else R.string.settings_battery_opt_no,
                                    ),
                                    style = COUITheme.textStyles.bodyM,
                                    color = if (batteryIgnored) colors.green else colors.orange,
                                )
                            },
                            onClick = {
                                if (activity != null) {
                                    KeepAliveHelper.openBatteryOptimizationSettings(activity)
                                }
                            },
                        )
                    }
                    item {
                        ArrowPreference(
                            title = stringResource(R.string.settings_audit_notify_title),
                            summary = stringResource(R.string.settings_audit_notify_desc),
                            startAction = {
                                ExtSettingsIcon(
                                    R.drawable.ic_notifications,
                                    if (notifyEnabled) colors.green else colors.error,
                                )
                            },
                            endActions = {
                                Text(
                                    text = stringResource(
                                        if (notifyEnabled) R.string.settings_audit_notify_on
                                        else R.string.settings_audit_notify_off,
                                    ),
                                    style = COUITheme.textStyles.bodyM,
                                    color = if (notifyEnabled) colors.green else colors.error,
                                )
                            },
                            onClick = {
                                if (activity != null) {
                                    KeepAliveHelper.openNotificationSettings(activity)
                                }
                            },
                        )
                    }
                    item {
                        ArrowPreference(
                            title = stringResource(R.string.settings_exact_alarm_title),
                            summary = stringResource(R.string.settings_exact_alarm_desc),
                            startAction = {
                                ExtSettingsIcon(
                                    com.auramusic.wiki.classic.coui.CouiSemanticIcons.AuditSchedule,
                                    if (exactAlarmAllowed) colors.green else colors.orange,
                                )
                            },
                            endActions = {
                                Text(
                                    text = stringResource(
                                        if (exactAlarmAllowed) R.string.settings_exact_alarm_yes
                                        else R.string.settings_exact_alarm_no,
                                    ),
                                    style = COUITheme.textStyles.bodyM,
                                    color = if (exactAlarmAllowed) colors.green else colors.orange,
                                )
                            },
                            onClick = {
                                if (activity != null) {
                                    KeepAliveHelper.openExactAlarmSettings(activity)
                                }
                            },
                        )
                    }
                    item {
                        ArrowPreference(
                            title = stringResource(R.string.settings_oem_autostart_title),
                            summary = stringResource(R.string.settings_oem_autostart_desc_os, osName),
                            startAction = { ExtSettingsIcon(R.drawable.ic_bolt, colors.azure) },
                            endActions = {
                                Text(
                                    text = stringResource(R.string.settings_oem_action),
                                    style = COUITheme.textStyles.bodyM,
                                    color = colors.labelTertiary,
                                )
                            },
                            onClick = {
                                if (activity == null || !KeepAliveHelper.openAutoStartSettings(activity)) {
                                    showAutoStartGuide = true
                                }
                            },
                        )
                    }
                }
                Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
                    Text(
                        text = stringResource(R.string.settings_keep_alive_hint),
                        style = COUITheme.textStyles.bodyS,
                        color = colors.labelTertiary,
                    )
                }
            }
        }
        },
    )
}

private fun snapAuditInterval(minutes: Int): Int {
    val min = WikiPrefs.MIN_INTERVAL_MINUTES
    val max = WikiPrefs.MAX_INTERVAL_MINUTES
    val step = maxOf(1, WikiPrefs.INTERVAL_STEP_MINUTES)
    val clamped = minutes.coerceIn(min, max)
    val snapped = min + Math.round((clamped - min) / step.toFloat()) * step
    return snapped.coerceIn(min, max)
}

// ======================================================================
// 3. 设置二级页：贡献与互动（COUI，与 ContributionSettingsActivity 共享业务）
// ======================================================================

class CouiContributionSettingsActivity : CouiActivity() {

    private var resumeTick by mutableIntStateOf(0)

    override fun onResume() {
        super.onResume()
        resumeTick++
    }

    @Composable
    override fun Content() {
        CouiContributionSettingsScreen(onBack = { finish() }, tick = resumeTick)
    }
}

@Composable
private fun CouiContributionSettingsScreen(onBack: () -> Unit, tick: Int) {
    val context = LocalContext.current
    val activity = context as? Activity
    val colors = COUITheme.colorScheme
    val snackbarHostState = remember { SnackbarHostState() }
    val coroutineScope = rememberCoroutineScope()

    var refresh by remember { mutableIntStateOf(0) }
    var showResetConfirm by remember { mutableStateOf(false) }

    // 固定评论编辑抽屉状态（常驻组合树以保留 COUI 退出动效）
    var editingCommentAlbum by remember { mutableStateOf<Boolean?>(null) }
    var lastEditingAlbum by remember { mutableStateOf(true) }
    var commentDraft by remember { mutableStateOf(androidx.compose.ui.text.input.TextFieldValue("")) }
    var showClearCommentConfirm by remember { mutableStateOf(false) }

    val fixedMode = remember(tick, refresh) { WikiPrefs.playlistFixedMode(context) }
    val fixedPlaylists = remember(tick, refresh) { WikiPrefs.fixedPlaylists(context) }
    val albumComment = remember(tick, refresh) { WikiPrefs.fixedComment(context, true).orEmpty() }
    val songComment = remember(tick, refresh) { WikiPrefs.fixedComment(context, false).orEmpty() }
    var confirmFixedComment by remember(tick, refresh) { mutableStateOf(WikiPrefs.confirmFixedComment(context)) }
    var queueBusy by remember { mutableStateOf(PlaylistManager.isBusy()) }
    var actionableQueueCount by remember {
        mutableIntStateOf(CollectionBatchStore.countActionableBatches(context))
    }

    LaunchedEffect(tick, refresh) {
        queueBusy = PlaylistManager.isBusy()
        actionableQueueCount = CollectionBatchStore.countActionableBatches(context)
    }

    DisposableEffect(context) {
        val storeListener = CollectionBatchStore.Listener {
            actionableQueueCount = CollectionBatchStore.countActionableBatches(context)
        }
        val busyListener = PlaylistManager.BusyListener { busy ->
            queueBusy = busy
            actionableQueueCount = CollectionBatchStore.countActionableBatches(context)
        }
        CollectionBatchStore.addListener(storeListener)
        PlaylistManager.addBusyListener(busyListener)
        queueBusy = PlaylistManager.isBusy()
        actionableQueueCount = CollectionBatchStore.countActionableBatches(context)
        onDispose {
            CollectionBatchStore.removeListener(storeListener)
            PlaylistManager.removeBusyListener(busyListener)
        }
    }

    val playlistModeLabels = listOf(
        stringResource(R.string.contrib_settings_playlist_fixed),
        stringResource(R.string.contrib_settings_playlist_choose),
    )

    val openFixedPlaylistPicker: () -> Unit = {
        if (activity != null) {
            val preselected = WikiPrefs.fixedPlaylists(context).map { it.id }
            PlaylistSheet.showMulti(
                activity,
                context.getString(R.string.playlist_fixed_pick_title),
                preselected,
                true,
            ) { picked ->
                WikiPrefs.clearFixedPlaylists(context)
                for (playlist in picked) {
                    WikiPrefs.addFixedPlaylist(context, playlist.id, playlist.name, playlist.coverUrl)
                }
                if (picked.isNotEmpty()) {
                    WikiPrefs.setPlaylistFixedMode(context, true)
                }
                refresh++
                val msg = if (picked.isEmpty()) {
                    context.getString(R.string.playlist_fixed_cleared)
                } else {
                    context.getString(R.string.playlist_fixed_saved, picked.size)
                }
                coroutineScope.launch { snackbarHostState.showSnackbar(msg) }
            }
        }
    }

    CouiSettingsAdaptivePage(
        title = stringResource(R.string.contrib_settings_title),
        onBack = onBack,
        snackbarHostState = snackbarHostState,
        overlays = {
            val dialogBlur = panelBlur(MaterialBlurDefaults::dialog)
            OverlayDialog(
                show = showResetConfirm,
                title = stringResource(R.string.contrib_settings_reset),
                summary = stringResource(R.string.contrib_settings_reset_confirm),
                backgroundModifier = dialogBlur?.backgroundModifier ?: Modifier,
                backgroundColor = dialogBlur?.backgroundColor ?: DialogDefaults.backgroundColor(),
                materialStroke = dialogBlur != null,
                onDismissRequest = { showResetConfirm = false },
                content = {
                    DialogButtonBar(
                        negative = DialogButtonBarAction(
                            text = stringResource(R.string.action_cancel),
                            onClick = { showResetConfirm = false },
                        ),
                        positive = DialogButtonBarAction(
                            text = stringResource(R.string.contrib_settings_reset),
                            onClick = {
                                showResetConfirm = false
                                WikiPrefs.resetCardActions(context)
                                refresh++
                                coroutineScope.launch {
                                    snackbarHostState.showSnackbar(
                                        context.getString(R.string.contrib_settings_reset_done),
                                    )
                                }
                            },
                        ),
                    )
                },
            )

            val commentSheetFocus = androidx.compose.ui.platform.LocalFocusManager.current
            val commentKeyboard = androidx.compose.ui.platform.LocalSoftwareKeyboardController.current
            val commentFocusRequester = remember { androidx.compose.ui.focus.FocusRequester() }
            val commentEmojiCatalog = rememberCommentEmojiCatalog(active = editingCommentAlbum != null)
            var showCommentEmojiPicker by remember(editingCommentAlbum) { mutableStateOf(false) }
            val commentFieldInteraction = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
            CouiBottomSheet(
                show = editingCommentAlbum != null,
                title = stringResource(
                    if (lastEditingAlbum) R.string.contrib_settings_comment_edit_album
                    else R.string.contrib_settings_comment_edit_song,
                ),
                showDragHandle = true,
                enablePullUp = false,
                backgroundColor = BottomSheetDefaults.backgroundColor(),
                onDismissRequest = {
                    showCommentEmojiPicker = false
                    editingCommentAlbum = null
                },
            ) {
                val commentScrollState = rememberScrollState()
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clearFocusOnBlankTap(commentSheetFocus)
                        .couiSheetBottomInsetPadding()
                        .padding(horizontal = 20.dp)
                        .padding(bottom = 16.dp),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f, fill = false)
                            .couiSheetFadingEdges(commentScrollState)
                            .verticalScroll(commentScrollState),
                    ) {
                        Text(
                            text = stringResource(R.string.contrib_settings_comment_editor_desc),
                            style = COUITheme.textStyles.bodyS,
                            color = colors.labelSecondary,
                        )
                        Spacer(Modifier.height(12.dp))
                        val commentTrimLen = commentDraft.text.trim().length
                        val commentOverLimit = commentTrimLen > MusicApiClient.MAX_COMMENT_LENGTH
                        CouiEmojiRectTextField(
                            value = commentDraft,
                            onValueChange = { commentDraft = it },
                            cloudCatalog = commentEmojiCatalog.cloudCatalog,
                            cornerRadius = 16.dp,
                            modifier = Modifier.fillMaxWidth(),
                            label = stringResource(R.string.contrib_settings_comment_hint),
                            isError = commentOverLimit,
                            minLines = if (showCommentEmojiPicker) 3 else 4,
                            maxLines = if (showCommentEmojiPicker) 5 else 8,
                            suppressSoftKeyboard = showCommentEmojiPicker,
                            onRequestKeyboard = {
                                showCommentEmojiPicker = false
                            },
                            focusRequester = commentFocusRequester,
                            interactionSource = commentFieldInteraction,
                        )
                        Spacer(Modifier.height(6.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text(
                                text = if (commentOverLimit) {
                                    "超出评论字数上限（$commentTrimLen/${MusicApiClient.MAX_COMMENT_LENGTH}）"
                                } else {
                                    "${stringResource(R.string.contrib_settings_comment_counter, commentTrimLen)} / ${MusicApiClient.MAX_COMMENT_LENGTH}"
                                },
                                style = COUITheme.textStyles.bodyXS,
                                color = if (commentOverLimit) colors.error else colors.labelTertiary,
                                modifier = Modifier.weight(1f),
                            )
                            CouiEmojiToggleChip(
                                expanded = showCommentEmojiPicker,
                                onClick = {
                                    val next = !showCommentEmojiPicker
                                    if (next) {
                                        commentKeyboard?.hide()
                                    }
                                    showCommentEmojiPicker = next
                                },
                            )
                        }
                    }
                    CouiCommentEmojiPicker(
                        visible = showCommentEmojiPicker,
                        groups = commentEmojiCatalog.groups,
                        loadingCloud = commentEmojiCatalog.loadingCloud,
                        canBackspace = commentDraft.text.isNotEmpty(),
                        onPick = { entry ->
                            val res = CommentEmojiRegistry.insertEmojiToken(
                                commentDraft.text,
                                commentDraft.selection.min,
                                commentDraft.selection.max,
                                entry.name,
                            )
                            commentDraft = androidx.compose.ui.text.input.TextFieldValue(
                                res.text,
                                androidx.compose.ui.text.TextRange(res.cursor),
                            )
                            commentFocusRequester.requestFocus()
                        },
                        onBackspace = {
                            if (!commentDraft.selection.collapsed) {
                                val start = commentDraft.selection.min
                                val end = commentDraft.selection.max
                                val nextText = commentDraft.text.substring(0, start) + commentDraft.text.substring(end)
                                commentDraft = androidx.compose.ui.text.input.TextFieldValue(
                                    nextText,
                                    androidx.compose.ui.text.TextRange(start),
                                )
                            } else {
                                val res = CommentEmojiRegistry.deleteLastTokenOrChar(
                                    commentDraft.text,
                                    commentDraft.selection.start,
                                    commentEmojiCatalog.cloudCatalog,
                                )
                                commentDraft = androidx.compose.ui.text.input.TextFieldValue(
                                    res.text,
                                    androidx.compose.ui.text.TextRange(res.cursor),
                                )
                            }
                            commentFocusRequester.requestFocus()
                        },
                    )
                    Spacer(Modifier.height(14.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        PageActionButton(
                            text = stringResource(R.string.action_clear),
                            kind = PageActionKind.Danger,
                            small = true,
                            onClick = { showClearCommentConfirm = true },
                        )
                        Spacer(Modifier.weight(1f))
                        PageActionButton(
                            text = stringResource(R.string.action_cancel),
                            kind = PageActionKind.Neutral,
                            small = true,
                            onClick = { editingCommentAlbum = null },
                        )
                        val canSaveComment = commentDraft.text.trim().length <= MusicApiClient.MAX_COMMENT_LENGTH
                        PageActionButton(
                            text = stringResource(R.string.action_save),
                            kind = PageActionKind.Primary,
                            small = true,
                            enabled = canSaveComment,
                            onClick = {
                                val targetAlbum = lastEditingAlbum
                                WikiPrefs.setFixedComment(context, targetAlbum, commentDraft.text.trim())
                                editingCommentAlbum = null
                                refresh++
                                coroutineScope.launch {
                                    snackbarHostState.showSnackbar(
                                        context.getString(R.string.contrib_settings_comment_saved),
                                    )
                                }
                            },
                        )
                    }
                }
                // r60：确认框挂载于独立 ComponentDialog 抽屉内部，避免渲染在底层 Activity 窗口被抽屉遮挡
                OverlayDialog(
                    show = showClearCommentConfirm,
                    title = stringResource(R.string.contrib_settings_comment_clear_title),
                    summary = stringResource(R.string.contrib_settings_comment_clear_confirm),
                    backgroundColor = DialogDefaults.backgroundColor(),
                    onDismissRequest = { showClearCommentConfirm = false },
                    content = {
                        DialogButtonBar(
                            negative = DialogButtonBarAction(
                                text = stringResource(R.string.action_cancel),
                                onClick = { showClearCommentConfirm = false },
                            ),
                            positive = null,
                            neutral = DialogButtonBarAction(
                                text = stringResource(R.string.action_clear),
                                onClick = {
                                    showClearCommentConfirm = false
                                    WikiPrefs.setFixedComment(context, lastEditingAlbum, "")
                                    commentDraft = androidx.compose.ui.text.input.TextFieldValue("")
                                    editingCommentAlbum = null
                                    refresh++
                                    coroutineScope.launch {
                                        snackbarHostState.showSnackbar(
                                            context.getString(R.string.contrib_settings_comment_cleared),
                                        )
                                    }
                                },
                            ),
                        )
                    },
                )
            }
        },
        leftContent = {
        item(key = "cs_basic_gestures") {
            PreferenceCategory(title = stringResource(R.string.contrib_settings_section_actions))
            Card(modifier = Modifier.padding(horizontal = 16.dp).padding(bottom = 16.dp)) {
                CardListGroup {
                    ContributionGesture.basicGestures().forEach { gesture ->
                        item(key = gesture.name) {
                            GestureActionDropdownRow(
                                gesture = gesture,
                                tint = colors.primary,
                                version = tick + refresh,
                                onChanged = { refresh++ },
                            )
                        }
                    }
                }
                Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
                    Text(
                        text = stringResource(R.string.contrib_settings_actions_desc),
                        style = COUITheme.textStyles.bodyS,
                        color = colors.labelTertiary,
                    )
                }
            }
        }

        item(key = "cs_swipe_gestures") {
            PreferenceCategory(title = stringResource(R.string.contrib_settings_section_swipe))
            Card(modifier = Modifier.padding(horizontal = 16.dp).padding(bottom = 16.dp)) {
                CardListGroup {
                    ContributionGesture.swipeGestures().forEach { gesture ->
                        item(key = gesture.name) {
                            GestureActionDropdownRow(
                                gesture = gesture,
                                tint = colors.azure,
                                version = tick + refresh,
                                onChanged = { refresh++ },
                            )
                        }
                    }
                }
                Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
                    Text(
                        text = stringResource(R.string.contrib_settings_swipe_desc),
                        style = COUITheme.textStyles.bodyS,
                        color = colors.labelTertiary,
                    )
                }
            }
        }

        },
        rightContent = {
        item(key = "cs_playlist") {
            PreferenceCategory(title = stringResource(R.string.contrib_settings_section_playlist))
            Card(modifier = Modifier.padding(horizontal = 16.dp).padding(bottom = 16.dp)) {
                CardListGroup {
                    item {
                        OverlayDropdownPreference(
                            title = stringResource(R.string.contrib_settings_playlist_mode),
                            summary = stringResource(R.string.contrib_settings_playlist_desc),
                            startAction = { ExtSettingsIcon(com.auramusic.wiki.classic.coui.CouiSemanticIcons.Playlist, colors.violet) },
                            items = playlistModeLabels,
                            selectedIndex = if (fixedMode) 0 else 1,
                            onSelectedIndexChange = { which ->
                                val useFixed = which == 0
                                WikiPrefs.setPlaylistFixedMode(context, useFixed)
                                refresh++
                                if (useFixed && WikiPrefs.fixedPlaylists(context).isEmpty()) {
                                    openFixedPlaylistPicker()
                                }
                            },
                        )
                    }
                    item {
                        val fixedSummary = when {
                            fixedPlaylists.isEmpty() -> stringResource(R.string.playlist_fixed_empty_short)
                            fixedPlaylists.size == 1 -> fixedPlaylists[0].name.orEmpty()
                                .ifEmpty { stringResource(R.string.playlist_unknown_name) }
                            else -> stringResource(R.string.playlist_fixed_count, fixedPlaylists.size)
                        }
                        ArrowPreference(
                            title = stringResource(R.string.contrib_settings_fixed_playlist),
                            startAction = { ExtSettingsIcon(com.auramusic.wiki.classic.coui.CouiSemanticIcons.Pin, colors.primary) },
                            endActions = {
                                Text(
                                    text = fixedSummary,
                                    style = COUITheme.textStyles.bodyM,
                                    color = colors.labelTertiary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.widthIn(max = 156.dp),
                                )
                            },
                            onClick = openFixedPlaylistPicker,
                        )
                    }
                    item {
                        val queueSummaryText = when {
                            queueBusy -> stringResource(R.string.m2_settings_queue_summary_running)
                            actionableQueueCount > 0 -> stringResource(
                                R.string.m2_settings_queue_summary_actionable,
                                actionableQueueCount,
                            )
                            else -> stringResource(R.string.m2_settings_queue_summary_idle)
                        }
                        val queueSummaryColor = when {
                            queueBusy -> colors.primary
                            actionableQueueCount > 0 -> colors.orange
                            else -> colors.labelTertiary
                        }
                        ArrowPreference(
                            title = stringResource(R.string.m2_settings_queue_title),
                            summary = stringResource(R.string.m2_settings_queue_desc),
                            startAction = {
                                ExtSettingsIcon(
                                    com.auramusic.wiki.classic.coui.CouiSemanticIcons.Tasks,
                                    if (queueBusy) colors.primary
                                    else if (actionableQueueCount > 0) colors.orange
                                    else colors.azure,
                                )
                            },
                            endActions = {
                                Text(
                                    text = queueSummaryText,
                                    style = COUITheme.textStyles.bodyM,
                                    color = queueSummaryColor,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.widthIn(max = 156.dp),
                                )
                            },
                            onClick = {
                                if (activity != null) {
                                    CollectionQueueSheet.show(activity)
                                }
                            },
                        )
                    }
                }
            }
        }

        item(key = "cs_comments") {
            PreferenceCategory(title = stringResource(R.string.contrib_settings_section_comments))
            Card(modifier = Modifier.padding(horizontal = 16.dp).padding(bottom = 16.dp)) {
                CardListGroup {
                    item {
                        ArrowPreference(
                            title = stringResource(R.string.contrib_settings_comment_album),
                            startAction = { ExtSettingsIcon(com.auramusic.wiki.classic.coui.CouiSemanticIcons.Album, colors.primary) },
                            endActions = {
                                Text(
                                    text = previewCommentText(albumComment),
                                    style = COUITheme.textStyles.bodyM,
                                    color = colors.labelTertiary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.widthIn(max = 156.dp),
                                )
                            },
                            onClick = {
                                lastEditingAlbum = true
                                val initial = WikiPrefs.fixedComment(context, true).orEmpty()
                                commentDraft = androidx.compose.ui.text.input.TextFieldValue(
                                    initial,
                                    androidx.compose.ui.text.TextRange(initial.length),
                                )
                                editingCommentAlbum = true
                            },
                        )
                    }
                    item {
                        ArrowPreference(
                            title = stringResource(R.string.contrib_settings_comment_song),
                            startAction = { ExtSettingsIcon(com.auramusic.wiki.classic.coui.CouiSemanticIcons.Song, colors.blue) },
                            endActions = {
                                Text(
                                    text = previewCommentText(songComment),
                                    style = COUITheme.textStyles.bodyM,
                                    color = colors.labelTertiary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.widthIn(max = 156.dp),
                                )
                            },
                            onClick = {
                                lastEditingAlbum = false
                                val initial = WikiPrefs.fixedComment(context, false).orEmpty()
                                commentDraft = androidx.compose.ui.text.input.TextFieldValue(
                                    initial,
                                    androidx.compose.ui.text.TextRange(initial.length),
                                )
                                editingCommentAlbum = false
                            },
                        )
                    }
                    item {
                        SwitchPreference(
                            title = stringResource(R.string.contrib_settings_comment_confirm),
                            summary = stringResource(R.string.contrib_settings_comment_confirm_desc),
                            startAction = { ExtSettingsIcon(com.auramusic.wiki.classic.coui.CouiSemanticIcons.Ok, colors.green) },
                            checked = confirmFixedComment,
                            onCheckedChange = { checked ->
                                confirmFixedComment = checked
                                WikiPrefs.setConfirmFixedComment(context, checked)
                            },
                        )
                    }
                }
                Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
                    Text(
                        text = stringResource(R.string.contrib_settings_comments_desc),
                        style = COUITheme.textStyles.bodyS,
                        color = colors.labelTertiary,
                    )
                }
            }
        }

        item(key = "cs_whitelist") {
            PreferenceCategory(title = stringResource(R.string.contrib_settings_section_whitelist))
            Card(modifier = Modifier.padding(horizontal = 16.dp).padding(bottom = 16.dp)) {
                CardListGroup {
                    item {
                        ArrowPreference(
                            title = stringResource(R.string.contrib_settings_whitelist),
                            summary = stringResource(R.string.contrib_settings_whitelist_desc),
                            startAction = { ExtSettingsIcon(com.auramusic.wiki.classic.coui.CouiSemanticIcons.FactCheckRes, colors.green) },
                            onClick = {
                                context.startActivity(Intent(context, CouiWhitelistActivity::class.java))
                            },
                        )
                    }
                }
            }
        }

        item(key = "cs_reset") {
            PreferenceCategory(title = stringResource(R.string.contrib_settings_section_reset))
            Card(modifier = Modifier.padding(horizontal = 16.dp).padding(bottom = 16.dp)) {
                CardListGroup {
                    item {
                        BasicComponent(
                            title = stringResource(R.string.contrib_settings_reset),
                            summary = stringResource(R.string.contrib_settings_reset_desc),
                            titleColor = BasicComponentDefaults.titleColor(color = colors.error),
                            startAction = { ExtSettingsIcon(com.auramusic.wiki.classic.coui.CouiSemanticIcons.Reset, colors.error) },
                            onClick = { showResetConfirm = true },
                        )
                    }
                }
            }
        }
        },
    )
}

@Composable
private fun GestureActionDropdownRow(
    gesture: ContributionGesture,
    tint: Color,
    version: Int,
    onChanged: () -> Unit,
) {
    val context = LocalContext.current
    val options = remember(gesture) { ContributionAction.optionsFor(gesture) }
    val labels = options.map { stringResource(ContributionSettingsActivity.actionLabelRes(it)) }
    val current = remember(gesture, version) { WikiPrefs.cardAction(context, gesture) }
    val selectedIndex = options.indexOf(current).coerceAtLeast(0)
    OverlayDropdownPreference(
        title = stringResource(ContributionSettingsActivity.gestureLabelRes(gesture)),
        startAction = { ExtSettingsIcon(ContributionSettingsActivity.gestureIconRes(gesture), tint) },
        items = labels,
        selectedIndex = selectedIndex,
        onSelectedIndexChange = { index ->
            val picked = options.getOrNull(index) ?: return@OverlayDropdownPreference
            WikiPrefs.setCardAction(context, gesture, picked)
            onChanged()
        },
    )
}

@Composable
private fun previewCommentText(raw: String): String {
    val trimmed = raw.trim()
    if (trimmed.isEmpty()) return stringResource(R.string.contrib_settings_comment_empty)
    val oneLine = trimmed.replace('\n', ' ')
    return if (oneLine.length > 18) oneLine.substring(0, 18) + "…" else oneLine
}

// ======================================================================
// 4. 白名单进度页（COUI，与原版 WhitelistActivity 100% 复用 WhitelistRules）
// ======================================================================

class CouiWhitelistActivity : CouiActivity() {
    @Composable
    override fun Content() {
        CouiWhitelistScreen(onBack = { finish() })
    }
}

private data class WhitelistMonthlyResult(
    val months: List<String>,
    val counts: IntArray,
    val partial: Boolean,
    val scanned: Int,
    val error: String?,
)

@Composable
private fun CouiWhitelistScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val appContext = context.applicationContext
    val colors = COUITheme.colorScheme

    var planLyric by remember { mutableStateOf(WikiPrefs.whitelistPlanLyric(context)) }
    var planTranslation by remember { mutableStateOf(WikiPrefs.whitelistPlanTranslation(context)) }

    var loggedIn by remember { mutableStateOf(SessionManager.isLoggedIn(context)) }
    var loadingTotals by remember { mutableStateOf(loggedIn) }
    var loadError by remember { mutableStateOf<String?>(null) }
    var lyricTotal by remember { mutableIntStateOf(-1) }
    var translationTotal by remember { mutableIntStateOf(-1) }
    var updatedAt by remember { mutableStateOf<String?>(null) }
    var lyricMonthly by remember { mutableStateOf<WhitelistMonthlyResult?>(null) }
    var translationMonthly by remember { mutableStateOf<WhitelistMonthlyResult?>(null) }
    var scanningMonthly by remember { mutableStateOf(false) }

    val cancelToken = remember { Http.CancelToken() }
    DisposableEffect(Unit) {
        onDispose { cancelToken.cancel() }
    }

    LaunchedEffect(Unit) {
        if (!SessionManager.isLoggedIn(appContext)) {
            loggedIn = false
            loadingTotals = false
            return@LaunchedEffect
        }
        loggedIn = true
        loadingTotals = true
        val totals = withContext(Dispatchers.IO) {
            try {
                val l = NetEaseWikiClient.fetchPage(
                    appContext, NetEaseWikiClient.TYPE_LYRIC, 5, 0, 1, cancelToken,
                ).total
                val t = NetEaseWikiClient.fetchPage(
                    appContext, NetEaseWikiClient.TYPE_LYRIC_TRANSLATION, 5, 0, 1, cancelToken,
                ).total
                Triple(l, t, null as String?)
            } catch (e: Exception) {
                Triple(-1, -1, e.message ?: e.javaClass.simpleName)
            }
        }
        loadingTotals = false
        if (totals.third != null) {
            loadError = totals.third
            return@LaunchedEffect
        }
        lyricTotal = totals.first
        translationTotal = totals.second
        updatedAt = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault()).format(Date())
        scanningMonthly = true
        lyricMonthly = withContext(Dispatchers.IO) {
            scanWhitelistMonthly(appContext, NetEaseWikiClient.TYPE_LYRIC, cancelToken)
        }
        translationMonthly = withContext(Dispatchers.IO) {
            scanWhitelistMonthly(appContext, NetEaseWikiClient.TYPE_LYRIC_TRANSLATION, cancelToken)
        }
        scanningMonthly = false
    }

    val warningResIds = remember {
        listOf(
            R.string.whitelist_warning_1, R.string.whitelist_warning_2,
            R.string.whitelist_warning_3, R.string.whitelist_warning_4,
            R.string.whitelist_warning_5, R.string.whitelist_warning_6,
            R.string.whitelist_warning_7, R.string.whitelist_warning_8,
            R.string.whitelist_warning_9, R.string.whitelist_warning_10,
        )
    }

    CouiSettingsAdaptivePage(
        title = stringResource(R.string.whitelist_title),
        onBack = onBack,
        leftContent = {
        item(key = "wl_plans") {
            PreferenceCategory(title = stringResource(R.string.whitelist_plan_title))
            Card(modifier = Modifier.padding(horizontal = 16.dp).padding(bottom = 16.dp)) {
                CardListGroup {
                    item {
                        SwitchPreference(
                            title = stringResource(R.string.whitelist_plan_lyric),
                            startAction = { ExtSettingsIcon(com.auramusic.wiki.classic.coui.CouiSemanticIcons.Lyrics, colors.primary) },
                            checked = planLyric,
                            onCheckedChange = { checked ->
                                planLyric = checked
                                WikiPrefs.setWhitelistPlanLyric(context, checked)
                            },
                        )
                    }
                    item {
                        SwitchPreference(
                            title = stringResource(R.string.whitelist_plan_translation),
                            startAction = { ExtSettingsIcon(com.auramusic.wiki.classic.coui.CouiSemanticIcons.Translate, colors.azure) },
                            checked = planTranslation,
                            onCheckedChange = { checked ->
                                planTranslation = checked
                                WikiPrefs.setWhitelistPlanTranslation(context, checked)
                            },
                        )
                    }
                }
                Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
                    Text(
                        text = stringResource(R.string.whitelist_plan_desc),
                        style = COUITheme.textStyles.bodyS,
                        color = colors.labelTertiary,
                    )
                }
            }
        }

        item(key = "wl_progress") {
            PreferenceCategory(title = stringResource(R.string.whitelist_section_progress))
            Card(modifier = Modifier.padding(horizontal = 16.dp).padding(bottom = 16.dp)) {
                Column(Modifier.padding(16.dp)) {
                    WhitelistProgressSection(
                        title = stringResource(R.string.whitelist_lyric_title),
                        totalGoal = WhitelistRules.LYRIC_TOTAL,
                        monthGoal = WhitelistRules.LYRIC_MONTHLY,
                        loggedIn = loggedIn,
                        loading = loadingTotals,
                        error = loadError,
                        approvedCount = lyricTotal,
                        monthly = lyricMonthly,
                        scanningMonthly = scanningMonthly,
                    )
                    HorizontalDivider(
                        color = colors.divider,
                        modifier = Modifier.padding(vertical = 14.dp),
                    )
                    WhitelistProgressSection(
                        title = stringResource(R.string.whitelist_translation_title),
                        totalGoal = WhitelistRules.TRANSLATION_TOTAL,
                        monthGoal = WhitelistRules.TRANSLATION_MONTHLY,
                        loggedIn = loggedIn,
                        loading = loadingTotals,
                        error = loadError,
                        approvedCount = translationTotal,
                        monthly = translationMonthly,
                        scanningMonthly = scanningMonthly,
                    )
                    if (!updatedAt.isNullOrEmpty()) {
                        Spacer(Modifier.height(10.dp))
                        Text(
                            text = stringResource(R.string.whitelist_updated, updatedAt.orEmpty()),
                            style = COUITheme.textStyles.bodyXS,
                            color = colors.labelTertiary,
                        )
                    }
                }
            }
        }

        },
        rightContent = {
        item(key = "wl_rules") {
            PreferenceCategory(title = stringResource(R.string.whitelist_section_rules))
            Card(modifier = Modifier.padding(horizontal = 16.dp).padding(bottom = 16.dp)) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = stringResource(R.string.whitelist_rules_lyric),
                        style = COUITheme.textStyles.bodyM.copy(fontWeight = FontWeight.SemiBold),
                        color = colors.primary,
                    )
                    Text(
                        text = stringResource(R.string.whitelist_rule_one, WhitelistRules.LYRIC_TOTAL),
                        style = COUITheme.textStyles.bodyS,
                        color = colors.labelPrimary,
                    )
                    Text(
                        text = stringResource(R.string.whitelist_rule_two, WhitelistRules.LYRIC_MONTHLY),
                        style = COUITheme.textStyles.bodyS,
                        color = colors.labelPrimary,
                    )
                    HorizontalDivider(
                        color = colors.divider,
                        modifier = Modifier.padding(vertical = 8.dp),
                    )
                    Text(
                        text = stringResource(R.string.whitelist_rules_translation),
                        style = COUITheme.textStyles.bodyM.copy(fontWeight = FontWeight.SemiBold),
                        color = colors.primary,
                    )
                    Text(
                        text = stringResource(R.string.whitelist_rule_one, WhitelistRules.TRANSLATION_TOTAL),
                        style = COUITheme.textStyles.bodyS,
                        color = colors.labelPrimary,
                    )
                    Text(
                        text = stringResource(R.string.whitelist_rule_two, WhitelistRules.TRANSLATION_MONTHLY),
                        style = COUITheme.textStyles.bodyS,
                        color = colors.labelPrimary,
                    )
                }
            }
        }

        item(key = "wl_warnings") {
            PreferenceCategory(title = stringResource(R.string.whitelist_section_warnings))
            Card(modifier = Modifier.padding(horizontal = 16.dp).padding(bottom = 16.dp)) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    warningResIds.forEach { resId ->
                        Text(
                            text = stringResource(resId),
                            style = COUITheme.textStyles.bodyS,
                            color = colors.labelPrimary,
                        )
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = stringResource(R.string.whitelist_revoke),
                        style = COUITheme.textStyles.bodyS,
                        color = colors.error,
                    )
                }
            }
        }
        },
    )
}

@Composable
private fun WhitelistProgressSection(
    title: String,
    totalGoal: Int,
    monthGoal: Int,
    loggedIn: Boolean,
    loading: Boolean,
    error: String?,
    approvedCount: Int,
    monthly: WhitelistMonthlyResult?,
    scanningMonthly: Boolean,
) {
    val colors = COUITheme.colorScheme
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            text = title,
            style = COUITheme.textStyles.bodyL.copy(fontWeight = FontWeight.SemiBold),
            color = colors.labelPrimary,
        )
        Text(
            text = stringResource(R.string.whitelist_condition_cumulative, totalGoal),
            style = COUITheme.textStyles.bodyS,
            color = colors.labelSecondary,
        )
        Text(
            text = stringResource(R.string.whitelist_condition_monthly, monthGoal),
            style = COUITheme.textStyles.bodyS,
            color = colors.labelSecondary,
        )
        when {
            !loggedIn -> Text(
                text = stringResource(R.string.whitelist_login),
                style = COUITheme.textStyles.bodyS,
                color = colors.labelTertiary,
            )
            loading -> Text(
                text = stringResource(R.string.whitelist_loading),
                style = COUITheme.textStyles.bodyS,
                color = colors.labelTertiary,
            )
            error != null -> Text(
                text = stringResource(R.string.whitelist_load_failed, error),
                style = COUITheme.textStyles.bodyS,
                color = colors.error,
            )
            approvedCount >= 0 -> {
                val have = approvedCount.coerceAtLeast(0)
                val progress = (have.toFloat() / totalGoal.coerceAtLeast(1)).coerceIn(0f, 1f)
                Spacer(Modifier.height(4.dp))
                com.auramusic.wiki.classic.coui.CouiSmoothLinearProgress(progress = progress)
                Spacer(Modifier.height(2.dp))
                val statusText = stringResource(R.string.whitelist_approved_have, have) + " · " +
                    if (WhitelistRules.reached(have, totalGoal)) {
                        stringResource(R.string.whitelist_reached)
                    } else {
                        stringResource(R.string.whitelist_remaining, WhitelistRules.remaining(have, totalGoal))
                    }
                Text(
                    text = statusText,
                    style = COUITheme.textStyles.bodyS,
                    color = colors.primary,
                )
                when {
                    monthly != null -> {
                        if (!monthly.error.isNullOrBlank()) {
                            Text(
                                text = stringResource(R.string.whitelist_monthly_failed, monthly.error),
                                style = COUITheme.textStyles.bodyS,
                                color = colors.error,
                            )
                        } else {
                            Spacer(Modifier.height(2.dp))
                            Text(
                                text = stringResource(R.string.whitelist_monthly_title),
                                style = COUITheme.textStyles.bodyS.copy(fontWeight = FontWeight.Medium),
                                color = colors.labelPrimary,
                            )
                            monthly.months.forEachIndexed { idx, month ->
                                Text(
                                    text = stringResource(
                                        R.string.whitelist_monthly_row,
                                        month,
                                        monthly.counts.getOrElse(idx) { 0 },
                                        monthGoal,
                                    ),
                                    style = COUITheme.textStyles.bodyS,
                                    color = colors.labelSecondary,
                                )
                            }
                            Text(
                                text = stringResource(
                                    if (WhitelistRules.allReached(monthly.counts, monthGoal)) {
                                        R.string.whitelist_monthly_achieved
                                    } else {
                                        R.string.whitelist_monthly_not_achieved
                                    },
                                ),
                                style = COUITheme.textStyles.bodyS,
                                color = colors.labelSecondary,
                            )
                            if (monthly.partial) {
                                Text(
                                    text = stringResource(R.string.whitelist_monthly_partial, monthly.scanned),
                                    style = COUITheme.textStyles.bodyXS,
                                    color = colors.labelTertiary,
                                )
                            }
                            Text(
                                text = stringResource(R.string.whitelist_monthly_note),
                                style = COUITheme.textStyles.bodyXS,
                                color = colors.labelTertiary,
                            )
                        }
                    }
                    scanningMonthly -> Text(
                        text = stringResource(R.string.whitelist_monthly_scanning),
                        style = COUITheme.textStyles.bodyS,
                        color = colors.labelTertiary,
                    )
                }
                Text(
                    text = stringResource(R.string.whitelist_star_unavailable),
                    style = COUITheme.textStyles.bodyXS,
                    color = colors.labelTertiary,
                )
                Text(
                    text = stringResource(R.string.whitelist_status_unavailable),
                    style = COUITheme.textStyles.bodyXS,
                    color = colors.labelTertiary,
                )
            }
        }
    }
}

private fun scanWhitelistMonthly(
    appContext: android.content.Context,
    type: Int,
    token: Http.CancelToken,
): WhitelistMonthlyResult {
    val months = WhitelistRules.recentMonths(3, System.currentTimeMillis())
    val counts = IntArray(months.size)
    var offset = 0
    var scanned = 0
    var pages = 0
    var partial = false
    return try {
        while (pages < 60) {
            val page = NetEaseWikiClient.fetchPage(appContext, type, 5, offset, 20, token)
            if (page.items.isEmpty()) break
            pages++
            scanned += page.items.size
            var olderThanWindow = false
            for (item in page.items) {
                if (item.createTime <= 0L) continue
                val key = WhitelistRules.monthKey(item.createTime)
                for (i in months.indices) {
                    if (months[i] == key) {
                        counts[i]++
                        break
                    }
                }
                if (key < months[0]) olderThanWindow = true
            }
            if (olderThanWindow || page.items.size < 20) break
            offset += page.items.size
            if (page.total > 0 && offset >= page.total) break
            if (pages >= 60) partial = true
        }
        WhitelistMonthlyResult(months.toList(), counts, partial, scanned, null)
    } catch (e: Exception) {
        WhitelistMonthlyResult(months.toList(), counts, partial, scanned, e.message ?: e.javaClass.simpleName)
    }
}

@Composable
private fun ExtSettingsIcon(resId: Int, tint: Color) {
    Icon(
        painter = painterResource(resId),
        contentDescription = null,
        tint = tint,
        modifier = Modifier.size(24.dp),
    )
}

@Composable
private fun ExtSettingsIcon(imageVector: androidx.compose.ui.graphics.vector.ImageVector, tint: Color) {
    Icon(
        imageVector = imageVector,
        contentDescription = null,
        tint = tint,
        modifier = Modifier.size(24.dp),
    )
}
