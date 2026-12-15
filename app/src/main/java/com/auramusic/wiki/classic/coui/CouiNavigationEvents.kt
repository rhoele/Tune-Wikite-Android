package com.auramusic.wiki.classic.coui

import android.content.Context
import android.graphics.Color as AndroidColor
import android.graphics.drawable.ColorDrawable
import android.os.Build
import android.view.ViewGroup
import android.view.Window
import android.view.WindowManager
import android.window.BackEvent
import android.window.OnBackAnimationCallback
import android.window.OnBackInvokedCallback
import android.window.OnBackInvokedDispatcher
import androidx.activity.BackEventCompat
import androidx.activity.ComponentActivity
import androidx.activity.ComponentDialog
import androidx.activity.OnBackPressedCallback
import androidx.activity.OnBackPressedDispatcher
import androidx.annotation.RequiresApi
import androidx.core.view.WindowCompat
import androidx.lifecycle.LifecycleOwner
import androidx.navigationevent.NavigationEvent
import androidx.navigationevent.NavigationEventDispatcher
import androidx.navigationevent.NavigationEventDispatcherOwner
import androidx.navigationevent.NavigationEventInput
import androidx.navigationevent.OnBackInvokedDefaultInput
import androidx.navigationevent.OnBackInvokedOverlayInput

/**
 * 统一配置全屏透明边到边 Dialog 窗口（r55/r57）：
 * - 清除 `FLAG_DIM_BEHIND / FLAG_TRANSLUCENT_STATUS / FLAG_TRANSLUCENT_NAVIGATION` 并开启
 *   `FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS`，关闭默认系统 Dialog 窗口动画交由 COUI 弹簧接管；
 * - 配置 `LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS / SHORT_EDGES` 与关闭 API 29+ 对比度黑底，
 *   彻底消除挖孔屏状态栏变黑；
 * - 保持 `SOFT_INPUT_ADJUST_RESIZE` 以配合抽屉内 `imePadding()` 正常避让软键盘。
 */
internal fun configureTransparentEdgeToEdgeWindow(win: Window) {
    win.setBackgroundDrawable(ColorDrawable(AndroidColor.TRANSPARENT))
    win.setWindowAnimations(0)
    @Suppress("DEPRECATION")
    win.clearFlags(
        WindowManager.LayoutParams.FLAG_DIM_BEHIND or
            WindowManager.LayoutParams.FLAG_TRANSLUCENT_STATUS or
            WindowManager.LayoutParams.FLAG_TRANSLUCENT_NAVIGATION,
    )
    win.addFlags(WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS)
    WindowCompat.setDecorFitsSystemWindows(win, false)
    @Suppress("DEPRECATION")
    win.statusBarColor = AndroidColor.TRANSPARENT
    @Suppress("DEPRECATION")
    win.navigationBarColor = AndroidColor.TRANSPARENT
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        @Suppress("DEPRECATION")
        win.isStatusBarContrastEnforced = false
        win.isNavigationBarContrastEnforced = false
    }
    @Suppress("DEPRECATION")
    win.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
    val attrs = win.attributes
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
        attrs.layoutInDisplayCutoutMode =
            WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
    } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
        attrs.layoutInDisplayCutoutMode =
            WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
    }
    attrs.width = ViewGroup.LayoutParams.MATCH_PARENT
    attrs.height = ViewGroup.LayoutParams.MATCH_PARENT
    win.attributes = attrs
    win.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
}

/**
 * 纯函数（r46）：归一化预测性返回手势进度（`0f..1f`）。
 * - 若系统 `BackEvent.progress` 有效（`> 0.0001f`），直接透传；
 * - 若部分 ROM 在 `onBackProgressed` 中仅更新 `touchX` 而将 `progress` 置 0，
 *   则按相对起点的向内滑动距离（归一化基准 `screenWidthPx * 0.45f`）换算平滑进度。
 */
internal fun normalizePredictiveBackProgress(
    rawProgress: Float,
    touchX: Float,
    startTouchX: Float,
    swipeEdge: Int,
    screenWidthPx: Float,
): Float {
    if (rawProgress.isFinite() && rawProgress > 0.0001f) {
        return rawProgress.coerceIn(0f, 1f)
    }
    if (!screenWidthPx.isFinite() || screenWidthPx <= 1f) return 0f
    val inwardDelta = if (swipeEdge == NavigationEvent.EDGE_RIGHT) {
        startTouchX - touchX
    } else {
        touchX - startTouchX
    }
    val span = (screenWidthPx * 0.45f).coerceAtLeast(1f)
    return (inwardDelta / span).coerceIn(0f, 1f)
}

/**
 * 给没有接入 `coui-nav` 的 COUI 页面补上官方 AndroidX 预测性返回事件链路（r56 双轨进度归一化增强）。
 *
 * - API 34+ 按官方双轨优先级分别挂载 `PRIORITY_DEFAULT`（匹配 COUI `OverlayBottomSheet` /
 *   `NavigationBackHandler` 默认优先级）与 `PRIORITY_OVERLAY`，并对每帧 `BackEvent` 执行
 *   [normalizePredictiveBackProgress]（原始 `progress > 0` 原样透传，ROM 置 0 时按 `touchX` 位移平滑补全）；
 * - API 33 挂载官方 `OnBackInvokedDefaultInput` + `OnBackInvokedOverlayInput`；
 * - API 33 以下通过 [LegacyBackPressedInput] 桥接 `OnBackPressedDispatcher`。
 */
fun ComponentActivity.installCouiNavigationEvents(): NavigationEventDispatcherOwner {
    return buildCouiNavOwner(
        context = this,
        lifecycleOwner = this,
        onBackPressedDispatcher = onBackPressedDispatcher,
        onBackInvokedDispatcher = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            onBackInvokedDispatcher
        } else {
            null
        },
    )
}

/** 供独立全屏 `ComponentDialog` 宿主（歌单、更新、公告及统一 `CouiBottomSheet`）复用同一套官方预测性返回链路。 */
fun installDialogCouiNavigationEvents(dialog: ComponentDialog): NavigationEventDispatcherOwner {
    return buildCouiNavOwner(
        context = dialog.context,
        lifecycleOwner = dialog,
        onBackPressedDispatcher = dialog.onBackPressedDispatcher,
        onBackInvokedDispatcher = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            dialog.onBackInvokedDispatcher
        } else {
            null
        },
    )
}

private fun buildCouiNavOwner(
    context: Context,
    lifecycleOwner: LifecycleOwner,
    onBackPressedDispatcher: OnBackPressedDispatcher,
    onBackInvokedDispatcher: OnBackInvokedDispatcher?,
): NavigationEventDispatcherOwner {
    val dispatcher = NavigationEventDispatcher()
    val screenWidthProvider: () -> Float = {
        context.resources.displayMetrics.widthPixels.toFloat().coerceAtLeast(1f)
    }
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE && onBackInvokedDispatcher != null) {
        dispatcher.addInput(
            DualTrackPredictiveBackInput(
                onBackInvokedDispatcher = onBackInvokedDispatcher,
                callbackPriority = OnBackInvokedDispatcher.PRIORITY_DEFAULT,
                screenWidthProvider = screenWidthProvider,
            ),
            NavigationEventDispatcher.PRIORITY_DEFAULT,
        )
        dispatcher.addInput(
            DualTrackPredictiveBackInput(
                onBackInvokedDispatcher = onBackInvokedDispatcher,
                callbackPriority = OnBackInvokedDispatcher.PRIORITY_OVERLAY,
                screenWidthProvider = screenWidthProvider,
            ),
            NavigationEventDispatcher.PRIORITY_OVERLAY,
        )
    } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && onBackInvokedDispatcher != null) {
        dispatcher.addInput(
            OnBackInvokedDefaultInput(onBackInvokedDispatcher),
            NavigationEventDispatcher.PRIORITY_DEFAULT,
        )
        dispatcher.addInput(
            OnBackInvokedOverlayInput(onBackInvokedDispatcher),
            NavigationEventDispatcher.PRIORITY_OVERLAY,
        )
    } else {
        dispatcher.addInput(LegacyBackPressedInput(lifecycleOwner, onBackPressedDispatcher))
    }
    return object : NavigationEventDispatcherOwner {
        override val navigationEventDispatcher: NavigationEventDispatcher = dispatcher
    }
}

/**
 * API 34+ 双轨预测性返回输入源：严格保持 `PRIORITY_DEFAULT` / `PRIORITY_OVERLAY` 分轨注册，
 * 在系统 `BackEvent.progress` 有效时原样透传，当部分 ROM 仅更新 `touchX` 而置 0 时回退为平滑归一化进度。
 */
@RequiresApi(Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
private class DualTrackPredictiveBackInput(
    private val onBackInvokedDispatcher: OnBackInvokedDispatcher,
    private val callbackPriority: Int,
    private val screenWidthProvider: () -> Float,
) : NavigationEventInput() {

    private var registered = false
    private var startTouchX = 0f

    private val callback: OnBackInvokedCallback = object : OnBackAnimationCallback {
        override fun onBackStarted(backEvent: BackEvent) {
            startTouchX = backEvent.touchX
            val edge = backEvent.toNavigationEdge()
            val norm = normalizePredictiveBackProgress(
                rawProgress = backEvent.progress,
                touchX = backEvent.touchX,
                startTouchX = startTouchX,
                swipeEdge = edge,
                screenWidthPx = screenWidthProvider(),
            )
            dispatchOnBackStarted(
                NavigationEvent(
                    swipeEdge = edge,
                    progress = norm,
                    touchX = backEvent.touchX,
                    touchY = backEvent.touchY,
                ),
            )
        }

        override fun onBackProgressed(backEvent: BackEvent) {
            val edge = backEvent.toNavigationEdge()
            val norm = normalizePredictiveBackProgress(
                rawProgress = backEvent.progress,
                touchX = backEvent.touchX,
                startTouchX = startTouchX,
                swipeEdge = edge,
                screenWidthPx = screenWidthProvider(),
            )
            dispatchOnBackProgressed(
                NavigationEvent(
                    swipeEdge = edge,
                    progress = norm,
                    touchX = backEvent.touchX,
                    touchY = backEvent.touchY,
                ),
            )
        }

        override fun onBackInvoked() {
            dispatchOnBackCompleted()
        }

        override fun onBackCancelled() {
            dispatchOnBackCancelled()
        }
    }

    override fun onHasEnabledHandlersChanged(hasEnabledHandlers: Boolean) {
        updateRegistration(hasEnabledHandlers)
    }

    override fun onRemoved() {
        updateRegistration(false)
    }

    private fun updateRegistration(shouldRegister: Boolean) {
        if (shouldRegister && !registered) {
            onBackInvokedDispatcher.registerOnBackInvokedCallback(callbackPriority, callback)
            registered = true
        } else if (!shouldRegister && registered) {
            onBackInvokedDispatcher.unregisterOnBackInvokedCallback(callback)
            registered = false
        }
    }
}

@RequiresApi(Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
private fun BackEvent.toNavigationEdge(): Int = if (swipeEdge == BackEvent.EDGE_RIGHT) {
    NavigationEvent.EDGE_RIGHT
} else {
    NavigationEvent.EDGE_LEFT
}

/** API 33 以下或兼容路径：把 OnBackPressedDispatcher 与预测性返回进度完整桥接到 NavigationEventInput。 */
private class LegacyBackPressedInput(
    owner: LifecycleOwner,
    onBackPressedDispatcher: OnBackPressedDispatcher,
) : NavigationEventInput() {

    private val callback = object : OnBackPressedCallback(false) {
        override fun handleOnBackStarted(backEvent: BackEventCompat) {
            dispatchOnBackStarted(backEvent.toNavigationEvent())
        }

        override fun handleOnBackProgressed(backEvent: BackEventCompat) {
            dispatchOnBackProgressed(backEvent.toNavigationEvent())
        }

        override fun handleOnBackPressed() {
            dispatchOnBackCompleted()
        }

        override fun handleOnBackCancelled() {
            dispatchOnBackCancelled()
        }
    }

    init {
        onBackPressedDispatcher.addCallback(owner, callback)
    }

    override fun onHasEnabledHandlersChanged(hasEnabledHandlers: Boolean) {
        callback.isEnabled = hasEnabledHandlers
    }

    override fun onRemoved() {
        callback.remove()
    }
}

private fun BackEventCompat.toNavigationEvent(): NavigationEvent = NavigationEvent(
    swipeEdge = if (swipeEdge == BackEventCompat.EDGE_RIGHT) {
        NavigationEvent.EDGE_RIGHT
    } else {
        NavigationEvent.EDGE_LEFT
    },
    progress = progress,
    touchX = touchX,
    touchY = touchY,
)
