package com.auramusic.wiki.classic.coui

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.app.NotificationManagerCompat
import com.auramusic.wiki.classic.AuditPollingService
import com.auramusic.wiki.classic.CloudEditorActivity
import com.auramusic.wiki.classic.LoginActivity
import com.auramusic.wiki.classic.NotificationHelper
import com.auramusic.wiki.classic.R
import com.auramusic.wiki.classic.SessionManager
import io.github.suqi8.coui.kmp.basic.BasicComponent
import io.github.suqi8.coui.kmp.basic.BasicComponentDefaults
import io.github.suqi8.coui.kmp.basic.Card
import io.github.suqi8.coui.kmp.basic.CardListGroup
import io.github.suqi8.coui.kmp.basic.Icon
import io.github.suqi8.coui.kmp.basic.SnackbarHostState
import io.github.suqi8.coui.kmp.basic.Text
import io.github.suqi8.coui.kmp.blur.MaterialBlurDefaults
import io.github.suqi8.coui.kmp.layout.DialogButtonBar
import io.github.suqi8.coui.kmp.layout.DialogButtonBarAction
import io.github.suqi8.coui.kmp.layout.DialogDefaults
import io.github.suqi8.coui.kmp.overlay.OverlayDialog
import io.github.suqi8.coui.kmp.preference.ArrowPreference
import io.github.suqi8.coui.kmp.preference.PreferenceCategory
import io.github.suqi8.coui.kmp.theme.COUITheme
import kotlinx.coroutines.launch

/** 设置二级页：通知（COUI）。与原版 `NotificationSettingsActivity` 读写同一套系统权限状态。 */
class CouiNotificationSettingsActivity : CouiActivity() {

    private var resumeTick by mutableIntStateOf(0)

    override fun onResume() {
        super.onResume()
        resumeTick++
    }

    @Composable
    override fun Content() {
        CouiNotificationSettingsScreen(onBack = { finish() }, tick = resumeTick)
    }
}

@Composable
private fun CouiNotificationSettingsScreen(onBack: () -> Unit, tick: Int) {
    val context = LocalContext.current
    val colors = COUITheme.colorScheme
    val snackbarHostState = remember { SnackbarHostState() }
    val coroutineScope = rememberCoroutineScope()
    val enabled = remember(tick) {
        try {
            NotificationManagerCompat.from(context).areNotificationsEnabled()
        } catch (e: Exception) {
            true
        }
    }

    CouiSettingsAdaptivePage(
        title = stringResource(R.string.settings_group_notification),
        onBack = onBack,
        maxWidth = 1080.dp,
        snackbarHostState = snackbarHostState,
        leftContent = {
        item(key = "nt_state") {
            PreferenceCategory(title = stringResource(R.string.settings_notification_section_state))
            Card(modifier = Modifier.padding(horizontal = 16.dp).padding(bottom = 16.dp)) {
                CardListGroup {
                    item {
                        ArrowPreference(
                            title = stringResource(R.string.settings_notification_permission_title),
                            summary = stringResource(
                                if (enabled) R.string.settings_permission_on_short
                                else R.string.settings_permission_off_short,
                            ),
                            startAction = {
                                CouiRowDrawableIcon(
                                    CouiSemanticIcons.NotificationRes,
                                    if (enabled) colors.primary else colors.error,
                                )
                            },
                            endActions = {
                                Text(
                                    text = stringResource(
                                        if (enabled) R.string.settings_permission_value_on
                                        else R.string.settings_permission_value_off,
                                    ),
                                    style = COUITheme.textStyles.bodyM,
                                    color = if (enabled) colors.primary else colors.error,
                                )
                            },
                            onClick = { openNotificationSettings(context) },
                        )
                    }
                }
            }
        }
        },
        rightContent = {
        item(key = "nt_actions") {
            PreferenceCategory(title = stringResource(R.string.settings_notification_section_test))
            Card(modifier = Modifier.padding(horizontal = 16.dp).padding(bottom = 16.dp)) {
                CardListGroup {
                    item {
                        BasicComponent(
                            title = stringResource(R.string.settings_test_notification_title),
                            summary = stringResource(R.string.settings_test_notification_desc),
                            startAction = { CouiRowVectorIcon(CouiSemanticIcons.Send, colors.orange) },
                            onClick = {
                                try {
                                    NotificationHelper.sendAuditChannelTest(context)
                                    coroutineScope.launch {
                                        snackbarHostState.showSnackbar(
                                            context.getString(R.string.settings_notification_sent),
                                        )
                                    }
                                } catch (e: Exception) {
                                    coroutineScope.launch {
                                        snackbarHostState.showSnackbar(
                                            context.getString(
                                                R.string.settings_notification_failed,
                                                e.message ?: e.javaClass.simpleName,
                                            ),
                                        )
                                    }
                                }
                            },
                        )
                    }
                    item {
                        ArrowPreference(
                            title = stringResource(R.string.settings_open_system_title),
                            summary = stringResource(R.string.settings_open_system_desc),
                            startAction = { CouiRowVectorIcon(CouiSemanticIcons.Settings, colors.azure) },
                            onClick = { openNotificationSettings(context) },
                        )
                    }
                }
            }
        }
        },
    )
}

private fun openNotificationSettings(context: android.content.Context) {
    try {
        context.startActivity(
            Intent("android.settings.APP_NOTIFICATION_SETTINGS")
                .putExtra("android.provider.extra.APP_PACKAGE", context.packageName)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
    } catch (e: Exception) {
        try {
            context.startActivity(
                Intent("android.settings.APPLICATION_DETAILS_SETTINGS")
                    .setData(Uri.parse("package:" + context.packageName))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            )
        } catch (ignored: Exception) {
        }
    }
}

/** 设置二级页：账号与凭据（COUI）。登录 / 云小编入口与原版一致，退出登录走 COUI 弹窗确认。 */
class CouiAccountSettingsActivity : CouiActivity() {

    private var resumeTick by mutableIntStateOf(0)

    override fun onResume() {
        super.onResume()
        resumeTick++
    }

    @Composable
    override fun Content() {
        CouiAccountSettingsScreen(onBack = { finish() }, tick = resumeTick)
    }
}

@Composable
private fun CouiAccountSettingsScreen(onBack: () -> Unit, tick: Int) {
    val context = LocalContext.current
    val colors = COUITheme.colorScheme
    val snackbarHostState = remember { SnackbarHostState() }
    val coroutineScope = rememberCoroutineScope()
    var showLogout by remember { mutableStateOf(false) }
    var localRefresh by remember { mutableIntStateOf(0) }
    val state = remember(tick, localRefresh) {
        AccountState(
            loggedIn = SessionManager.isLoggedIn(context),
            name = SessionManager.displayName(context),
            userId = SessionManager.userId(context),
        )
    }
    var wasLoggedIn by remember { mutableStateOf(state.loggedIn) }

    LaunchedEffect(tick) {
        val nowLoggedIn = SessionManager.isLoggedIn(context)
        if (nowLoggedIn && !wasLoggedIn) {
            snackbarHostState.showSnackbar(context.getString(R.string.login_success))
        }
        wasLoggedIn = nowLoggedIn
    }

    CouiSettingsAdaptivePage(
        title = stringResource(R.string.settings_group_account),
        onBack = onBack,
        maxWidth = 1080.dp,
        snackbarHostState = snackbarHostState,
        overlays = {
            val blur = panelBlur(MaterialBlurDefaults::dialog)
            OverlayDialog(
                show = showLogout,
                title = stringResource(R.string.login_logout_title),
                summary = stringResource(R.string.login_logout_msg),
                backgroundModifier = blur?.backgroundModifier ?: Modifier,
                backgroundColor = blur?.backgroundColor ?: DialogDefaults.backgroundColor(),
                materialStroke = blur != null,
                onDismissRequest = { showLogout = false },
                content = {
                    DialogButtonBar(
                        negative = DialogButtonBarAction(
                            text = stringResource(android.R.string.cancel),
                            onClick = { showLogout = false },
                        ),
                        positive = null,
                        neutral = DialogButtonBarAction(
                            text = stringResource(R.string.login_logout),
                            onClick = {
                                showLogout = false
                                // 与原版一致：一并清掉该账号的审核收件箱与归档数据
                                SessionManager.clearAccountData(context)
                                SessionManager.clear(context)
                                AuditPollingService.stop(context)
                                wasLoggedIn = false
                                localRefresh++
                                coroutineScope.launch {
                                    snackbarHostState.showSnackbar(
                                        context.getString(R.string.login_logout_done),
                                    )
                                }
                            },
                        ),
                    )
                },
            )
        },
        leftContent = {
        item(key = "ac_state") {
            PreferenceCategory(title = stringResource(R.string.settings_section_account_state))
            Card(modifier = Modifier.padding(horizontal = 16.dp).padding(bottom = 16.dp)) {
                CardListGroup {
                    item {
                        ArrowPreference(
                            title = if (state.loggedIn) {
                                state.name.ifEmpty { stringResource(R.string.login_account_unknown) }
                            } else {
                                stringResource(R.string.settings_account_logged_out_title)
                            },
                            summary = if (state.loggedIn) {
                                stringResource(R.string.settings_account_id, state.userId)
                            } else {
                                stringResource(R.string.settings_account_logged_out)
                            },
                            startAction = {
                                CouiRowVectorIcon(
                                    CouiSemanticIcons.Account,
                                    if (state.loggedIn) colors.primary else colors.labelTertiary,
                                )
                            },
                            onClick = {
                                context.startActivity(Intent(context, LoginActivity::class.java))
                            },
                        )
                    }
                    item {
                        BasicComponent(
                            title = stringResource(R.string.settings_account_logout),
                            titleColor = BasicComponentDefaults.titleColor(
                                color = colors.error,
                                disabledColor = colors.disabledNeutral,
                            ),
                            startAction = {
                                CouiRowVectorIcon(
                                    CouiSemanticIcons.Logout,
                                    if (state.loggedIn) colors.error else colors.disabledNeutral,
                                )
                            },
                            enabled = state.loggedIn,
                            onClick = { showLogout = true },
                        )
                    }
                }
            }
        }
        },
        rightContent = {
        item(key = "ac_cloud") {
            PreferenceCategory(title = stringResource(R.string.settings_section_account_cloud_credentials))
            Card(modifier = Modifier.padding(horizontal = 16.dp).padding(bottom = 16.dp)) {
                CardListGroup {
                    item {
                        ArrowPreference(
                            title = stringResource(R.string.cloud_editor_title),
                            summary = stringResource(R.string.cloud_editor_entry_desc),
                            startAction = { CouiRowVectorIcon(CouiSemanticIcons.Lock, colors.orange) },
                            onClick = {
                                context.startActivity(Intent(context, CloudEditorActivity::class.java))
                            },
                        )
                    }
                }
                Column(Modifier.padding(16.dp)) {
                    Text(
                        text = stringResource(R.string.settings_account_credentials_desc),
                        style = COUITheme.textStyles.bodyS,
                        color = colors.labelTertiary,
                    )
                }
            }
        }
        },
    )
}

private class AccountState(val loggedIn: Boolean, val name: String, val userId: Long)

/** 设置二级页：关于（COUI）。版本号与能力说明与原版一致。 */
class CouiAboutSettingsActivity : CouiActivity() {

    @Composable
    override fun Content() {
        CouiAboutSettingsScreen(onBack = { finish() })
    }
}

@Composable
private fun CouiAboutSettingsScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val colors = COUITheme.colorScheme
    val version = remember {
        try {
            context.packageManager.getPackageInfo(context.packageName, 0).versionName.orEmpty()
        } catch (e: Exception) {
            ""
        }
    }
    CouiSettingsAdaptivePage(
        title = stringResource(R.string.settings_group_about),
        onBack = onBack,
        maxWidth = 1080.dp,
        leftContent = {
        item(key = "about") {
            PreferenceCategory(title = stringResource(R.string.settings_section_about))
            Card(modifier = Modifier.padding(horizontal = 16.dp).padding(bottom = 16.dp)) {
                CardListGroup {
                    item {
                        BasicComponent(
                            title = stringResource(R.string.settings_about_app_name),
                            startAction = { SubSettingsIcon(R.drawable.ic_wiki_book, colors.primary) },
                            endActions = {
                                Text(
                                    text = stringResource(R.string.settings_about_version, version),
                                    style = COUITheme.textStyles.bodyM,
                                    color = colors.labelTertiary,
                                )
                            },
                        )
                    }
                }
            }
        }
        },
        rightContent = {
        item(key = "about_desc") {
            PreferenceCategory(title = stringResource(R.string.settings_group_about))
            Card(modifier = Modifier.padding(horizontal = 16.dp).padding(bottom = 16.dp)) {
                Column(Modifier.padding(16.dp)) {
                    Text(
                        text = stringResource(R.string.settings_about_desc),
                        style = COUITheme.textStyles.bodyS,
                        color = colors.labelSecondary,
                    )
                }
            }
        }
        },
    )
}

@Composable
private fun SubSettingsIcon(resId: Int, tint: Color) {
    Icon(
        painter = painterResource(resId),
        contentDescription = null,
        tint = tint,
        modifier = Modifier.size(24.dp),
    )
}
