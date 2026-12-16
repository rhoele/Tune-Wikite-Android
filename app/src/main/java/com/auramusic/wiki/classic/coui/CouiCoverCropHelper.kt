package com.auramusic.wiki.classic.coui

import android.graphics.Bitmap
import android.graphics.Color as AndroidColor
import android.view.ViewGroup
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.navigationevent.NavigationEventDispatcherOwner
import androidx.navigationevent.compose.LocalNavigationEventDispatcherOwner
import androidx.navigationevent.setViewTreeNavigationEventDispatcherOwner
import com.auramusic.wiki.classic.PageActionButton
import com.auramusic.wiki.classic.PageActionKind
import com.auramusic.wiki.classic.R
import com.auramusic.wiki.classic.SquareCropView
import io.github.suqi8.coui.kmp.basic.Text
import io.github.suqi8.coui.kmp.theme.COUITheme

/**
 * 「调整专辑封面」COUI 2.1.0 适配层（Issue 4）。
 *
 * 复用既有 `SquareCropView` 与 `CoverCropActivity.export()` 全部裁剪算法与解码逻辑（零复制），
 * 仅在 COUI 风格下替换顶栏、说明区与底部双按钮操作栏，原版风格继续走 `activity_cover_crop.xml`。
 */
internal object CouiCoverCropHelper {

    @JvmStatic
    fun install(
        activity: ComponentActivity,
        bitmap: Bitmap,
        onCropViewReady: (SquareCropView) -> Unit,
        onConfirm: () -> Unit,
        onCancel: () -> Unit,
    ): NavigationEventDispatcherOwner {
        val navEvents = activity.installCouiNavigationEvents()
        activity.window.decorView.setViewTreeNavigationEventDispatcherOwner(navEvents)
        WindowCompat.setDecorFitsSystemWindows(activity.window, false)
        @Suppress("DEPRECATION")
        activity.window.statusBarColor = AndroidColor.TRANSPARENT
        @Suppress("DEPRECATION")
        activity.window.navigationBarColor = AndroidColor.TRANSPARENT

        activity.setContent {
            CompositionLocalProvider(LocalNavigationEventDispatcherOwner provides navEvents) {
                CouiAppTheme {
                    val colors = COUITheme.colorScheme
                    SideEffect {
                        val controller = WindowCompat.getInsetsController(activity.window, activity.window.decorView)
                        controller.isAppearanceLightStatusBars = !colors.isDark
                        controller.isAppearanceLightNavigationBars = !colors.isDark
                    }
                    CouiPageScaffold(
                        title = stringResource(R.string.crop_title),
                        onBack = onCancel,
                        wide = isWideWindow(),
                        topBarStyle = CouiTopBarStyle.Small,
                    ) { scope ->
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(top = scope.contentPadding.calculateTopPadding())
                                .navigationBarsPadding()
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                        ) {
                            Text(
                                text = stringResource(R.string.crop_desc),
                                style = COUITheme.textStyles.bodyS,
                                color = colors.labelSecondary,
                                modifier = Modifier.padding(horizontal = 4.dp),
                            )
                            Spacer(Modifier.height(12.dp))
                            val frameShape = RoundedCornerShape(22.dp)
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .weight(1f)
                                    .clip(frameShape)
                                    .background(colors.cardBackground)
                                    .border(
                                        width = 0.75.dp,
                                        color = if (colors.isDark) Color.White.copy(alpha = 0.10f)
                                        else colors.divider.copy(alpha = 0.50f),
                                        shape = frameShape,
                                    ),
                            ) {
                                AndroidView(
                                    factory = { ctx ->
                                        SquareCropView(ctx).apply {
                                            layoutParams = ViewGroup.LayoutParams(
                                                ViewGroup.LayoutParams.MATCH_PARENT,
                                                ViewGroup.LayoutParams.MATCH_PARENT,
                                            )
                                            setBitmap(bitmap)
                                            onCropViewReady(this)
                                        }
                                    },
                                    modifier = Modifier.fillMaxSize(),
                                )
                            }
                            Spacer(Modifier.height(16.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                PageActionButton(
                                    text = stringResource(R.string.au_action_cancel),
                                    kind = PageActionKind.Neutral,
                                    modifier = Modifier.weight(1f),
                                    onClick = onCancel,
                                )
                                PageActionButton(
                                    text = stringResource(R.string.crop_done),
                                    iconVector = CouiSemanticIcons.Ok,
                                    kind = PageActionKind.Primary,
                                    modifier = Modifier.weight(1f),
                                    onClick = onConfirm,
                                )
                            }
                        }
                    }
                }
            }
        }
        return navEvents
    }
}
