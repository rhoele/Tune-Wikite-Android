package com.auramusic.wiki.classic.coui

import android.content.Intent
import androidx.compose.runtime.Composable
import com.auramusic.wiki.classic.AppearanceManager
import com.auramusic.wiki.classic.SettingsActivity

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
            onSwitchToClassic = {
                // 写回界面风格后回到原版主界面：清空整个任务栈，
                // 避免返回栈里残留一整套 COUI 页面（COUI 主界面 / 设置页）。
                AppearanceManager.setUiStyle(this, AppearanceManager.UI_STYLE_CLASSIC)
                startActivity(
                    Intent(this, com.auramusic.wiki.classic.MainActivity::class.java)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
                )
                finish()
            },
        )
    }
}
