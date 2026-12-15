package com.auramusic.wiki.classic.coui

import androidx.compose.runtime.Composable

/**
 * COUI 外观设置页（[CouiAppearanceScreen] 的宿主）。
 *
 * 与原版 `AppearanceSettingsActivity` 读写同一份设置存储；
 * 颜色模式只在本页提供，主设置页仅保留界面风格。
 */
class CouiAppearanceActivity : CouiActivity() {

    @Composable
    override fun Content() {
        CouiAppearanceScreen(onBack = { finish() })
    }
}
