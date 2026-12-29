package com.auramusic.wiki.classic.coui

import android.content.Intent
import androidx.compose.runtime.Composable
import com.auramusic.wiki.classic.AppearanceManager
import com.auramusic.wiki.classic.SettingsActivity
import com.auramusic.wiki.classic.UiSwitchCoordinator

/**
 * COUI 界面的设置主页（双 UI 体系的 COUI 侧入口）。
 *
 * 与原版设置页共用同一份设置存储（[AppearanceManager] / [com.auramusic.wiki.classic.WikiPrefs]），
 * 因此两种界面看到的数据完全一致：这里只是另一套「界面实现」。
 */
class CouiSettingsActivity : CouiActivity() {

    @Composable
    override fun Content() {
        CouiSettingsScreen(
            onBack = { finish() },
            onSwitchToClassic = { saveDraft, discardUnsaved, onFailed ->
                UiSwitchCoordinator.executeSwitchFromActivity(
                    this,
                    AppearanceManager.UI_STYLE_CLASSIC,
                    saveDraft,
                    discardUnsaved,
                    onFailed,
                )
            },
        )
    }
}
