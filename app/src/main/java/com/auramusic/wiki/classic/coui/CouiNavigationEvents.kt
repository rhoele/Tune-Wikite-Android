package com.auramusic.wiki.classic.coui

import android.content.Context
import android.graphics.Color as AndroidColor
import android.graphics.drawable.ColorDrawable
import android.os.Build
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.view.ViewTreeObserver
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

/**
 * 供独立全屏 `ComponentDialog` 宿主（歌单、更新、公告及统一 `CouiBottomSheet`）复用的预测性返回链路：
 * - 在窗口真正 attach 后同步重绑 `OnBackInvokedCallback`，规避 `dialog.show()` 之前注册丢同步的罕见竞争；
 * - 失焦时自动取消未收尾的预测性返回进行态，防止 `NavigationEventDispatcher` 卡死；
 * - 提供零冲突兜底：当 `OverlayBottomSheet` 内部 handler 在极端重入/嵌套弹窗切换后短暂缺失，
 *   或小窗/分屏/无障碍/实体键送来传统 `KEYCODE_BACK` 时，仍能可靠关闭当前可关闭抽屉。
 */
fun installDialogCouiNavigationEvents(
    dialog: ComponentDialog,
    canFallbackDismiss: () -> Boolean = { false },
    onFallbackDismiss: () -> Unit = {},
): NavigationEventDispatcherOwner {
    val backInvokedDispatcher = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        dialog.onBackInvokedDispatcher
    } else {
        null
    }
    val bundle = buildCouiNavBundle(
        context = dialog.context,
        lifecycleOwner = dialog,
        onBackPressedDispatcher = dialog.onBackPressedDispatcher,
        onBackInvokedDispatcher = backInvokedDispatcher,
        canFallbackDismiss = canFallbackDismiss,
        onFallbackDismiss = onFallbackDismiss,
    )

    // 兜底捕获未走预测性返回通道的传统 KEYCODE_BACK（如分屏/小窗/实体键/部分输入法收起后残留事件）
    dialog.setOnKeyListener { _, keyCode, event ->
        if (keyCode == KeyEvent.KEYCODE_BACK && event != null && !event.isCanceled) {
            if (event.action == KeyEvent.ACTION_DOWN) {
                return@setOnKeyListener bundle.hasAnyEnabledHandler() || canFallbackDismiss()
            }
            if (event.action == KeyEvent.ACTION_UP) {
                if (bundle.triggerCompletedOrFallback()) {
                    return@setOnKeyListener true
                }
            }
        }
        false
    }

    dialog.window?.decorView?.let { decor ->
        val attachListener = object : View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(v: View) {
                bundle.resyncRegistrations()
            }

            override fun onViewDetachedFromWindow(v: View) {
                bundle.cancelInProgressIfAny()
            }
        }
        val focusListener = ViewTreeObserver.OnWindowFocusChangeListener { hasFocus ->
            if (!hasFocus) {
                // 失焦（如拉起悬浮窗/二级弹窗/通知栏）时清理半途中断的手势状态，防止状态机锁死
                bundle.cancelInProgressIfAny()
            } else {
                bundle.resyncRegistrations()
            }
        }
        decor.addOnAttachStateChangeListener(attachListener)
        decor.viewTreeObserver.addOnWindowFocusChangeListener(focusListener)
        dialog.setOnDismissListener {
            decor.removeOnAttachStateChangeListener(attachListener)
            if (decor.viewTreeObserver.isAlive) {
                decor.viewTreeObserver.removeOnWindowFocusChangeListener(focusListener)
            }
            bundle.dispose()
        }
    }
    return bundle.owner
}

private interface PredictiveTrackControl {
    val hasHandlers: Boolean
    fun resync()
    fun cancelIfInProgress()
}

private interface FallbackBackBridge {
    fun sync()
    fun unregister()
}

private class CouiNavBundle(
    val owner: NavigationEventDispatcherOwner,
    private val predictiveInputs: List<PredictiveTrackControl>,
    private val keyFallbackInput: ProgrammaticBackInput,
    private val fallbackCallback: FallbackBackBridge?,
    private val canFallbackDismiss: () -> Boolean,
    private val onFallbackDismiss: () -> Unit,
) {
    fun hasAnyEnabledHandler(): Boolean =
        predictiveInputs.any { it.hasHandlers } || keyFallbackInput.hasHandlers

    fun resyncRegistrations() {
        predictiveInputs.forEach { it.resync() }
        fallbackCallback?.sync()
    }

    fun cancelInProgressIfAny() {
        predictiveInputs.forEach { it.cancelIfInProgress() }
    }

    fun triggerCompletedOrFallback(): Boolean {
        cancelInProgressIfAny()
        if (keyFallbackInput.hasHandlers) {
            keyFallbackInput.dispatchCompleted()
            return true
        }
        if (canFallbackDismiss()) {
            onFallbackDismiss()
            return true
        }
        return false
    }

    private var disposed = false

    fun dispose() {
        if (disposed) return
        disposed = true
        cancelInProgressIfAny()
        fallbackCallback?.unregister()
        runCatching { owner.navigationEventDispatcher.dispose() }
    }
}

private fun buildCouiNavOwner(
    context: Context,
    lifecycleOwner: LifecycleOwner,
    onBackPressedDispatcher: OnBackPressedDispatcher,
    onBackInvokedDispatcher: OnBackInvokedDispatcher?,
): NavigationEventDispatcherOwner = buildCouiNavBundle(
    context = context,
    lifecycleOwner = lifecycleOwner,
    onBackPressedDispatcher = onBackPressedDispatcher,
    onBackInvokedDispatcher = onBackInvokedDispatcher,
    canFallbackDismiss = { false },
    onFallbackDismiss = {},
).owner

private fun buildCouiNavBundle(
    context: Context,
    lifecycleOwner: LifecycleOwner,
    onBackPressedDispatcher: OnBackPressedDispatcher,
    onBackInvokedDispatcher: OnBackInvokedDispatcher?,
    canFallbackDismiss: () -> Boolean,
    onFallbackDismiss: () -> Unit,
): CouiNavBundle {
    val dispatcher = NavigationEventDispatcher()
    val screenWidthProvider: () -> Float = {
        context.resources.displayMetrics.widthPixels.toFloat().coerceAtLeast(1f)
    }
    val keyFallbackInput = ProgrammaticBackInput()
    dispatcher.addInput(keyFallbackInput, NavigationEventDispatcher.PRIORITY_DEFAULT)

    val predictiveInputs = ArrayList<PredictiveTrackControl>(2)
    var fallbackBridge: FallbackBackBridge? = null
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE && onBackInvokedDispatcher != null) {
        val bridge = FallbackInvokedBridge(
            onBackInvokedDispatcher = onBackInvokedDispatcher,
            hasPrimaryHandlers = { predictiveInputs.any { it.hasHandlers } },
            canFallbackDismiss = canFallbackDismiss,
            onFallbackDismiss = onFallbackDismiss,
        )
        fallbackBridge = bridge
        val defaultInput = DualTrackPredictiveBackInput(
            onBackInvokedDispatcher = onBackInvokedDispatcher,
            callbackPriority = OnBackInvokedDispatcher.PRIORITY_DEFAULT,
            screenWidthProvider = screenWidthProvider,
            onHandlerPresenceChanged = { bridge.sync() },
        )
        val overlayInput = DualTrackPredictiveBackInput(
            onBackInvokedDispatcher = onBackInvokedDispatcher,
            callbackPriority = OnBackInvokedDispatcher.PRIORITY_OVERLAY,
            screenWidthProvider = screenWidthProvider,
            onHandlerPresenceChanged = { bridge.sync() },
        )
        predictiveInputs.add(defaultInput)
        predictiveInputs.add(overlayInput)
        dispatcher.addInput(defaultInput, NavigationEventDispatcher.PRIORITY_DEFAULT)
        dispatcher.addInput(overlayInput, NavigationEventDispatcher.PRIORITY_OVERLAY)
        bridge.sync()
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
    val owner = object : NavigationEventDispatcherOwner {
        override val navigationEventDispatcher: NavigationEventDispatcher = dispatcher
    }
    return CouiNavBundle(
        owner = owner,
        predictiveInputs = predictiveInputs,
        keyFallbackInput = keyFallbackInput,
        fallbackCallback = fallbackBridge,
        canFallbackDismiss = canFallbackDismiss,
        onFallbackDismiss = onFallbackDismiss,
    )
}

/** 供 KEYCODE_BACK 兜底路径把返回完成事件送入 NavigationEventDispatcher，保持与嵌套弹窗一致的关闭顺序。 */
private class ProgrammaticBackInput : NavigationEventInput() {
    var hasHandlers: Boolean = false
        private set

    override fun onHasEnabledHandlersChanged(hasEnabledHandlers: Boolean) {
        hasHandlers = hasEnabledHandlers
    }

    fun dispatchCompleted() {
        dispatchOnBackCompleted()
    }
}

/**
 * API 34+ 零冲突兜底桥：仅在主预测性返回输入源均无启用 handler、但抽屉逻辑上仍可关闭时挂载
 * `PRIORITY_DEFAULT` 回调；只要 `OverlayBottomSheet` / 嵌套弹窗的原生 handler 活跃即立刻退让，
 * 既不抢占 120Hz 预测性返回，又彻底杜绝极端状态失步导致抽屉“返回关不掉”。
 */
@RequiresApi(Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
private class FallbackInvokedBridge(
    private val onBackInvokedDispatcher: OnBackInvokedDispatcher,
    private val hasPrimaryHandlers: () -> Boolean,
    private val canFallbackDismiss: () -> Boolean,
    private val onFallbackDismiss: () -> Unit,
) : FallbackBackBridge {
    private var registered = false
    private val callback = OnBackInvokedCallback {
        if (!hasPrimaryHandlers() && canFallbackDismiss()) {
            onFallbackDismiss()
        }
    }

    override fun sync() {
        val shouldRegister = !hasPrimaryHandlers() && canFallbackDismiss()
        if (shouldRegister && !registered) {
            runCatching {
                onBackInvokedDispatcher.registerOnBackInvokedCallback(
                    OnBackInvokedDispatcher.PRIORITY_DEFAULT,
                    callback,
                )
                registered = true
            }
        } else if (!shouldRegister && registered) {
            unregister()
        }
    }

    override fun unregister() {
        if (registered) {
            runCatching { onBackInvokedDispatcher.unregisterOnBackInvokedCallback(callback) }
            registered = false
        }
    }
}

/**
 * API 34+ 双轨预测性返回输入源：严格保持 `PRIORITY_DEFAULT` / `PRIORITY_OVERLAY` 分轨注册，
 * 在系统 `BackEvent.progress` 有效时原样透传，当部分 ROM 仅更新 `touchX` 而置 0 时回退为平滑归一化进度。
 * 同时跟踪进行态并在窗口 attach/聚焦变化时自愈重同步，防止罕见中断后卡死返回手势。
 */
@RequiresApi(Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
private class DualTrackPredictiveBackInput(
    private val onBackInvokedDispatcher: OnBackInvokedDispatcher,
    private val callbackPriority: Int,
    private val screenWidthProvider: () -> Float,
    private val onHandlerPresenceChanged: () -> Unit = {},
) : NavigationEventInput(), PredictiveTrackControl {

    override var hasHandlers: Boolean = false
        private set
    private var registered = false
    private var inProgress = false
    private var startTouchX = 0f

    private val callback: OnBackInvokedCallback = object : OnBackAnimationCallback {
        override fun onBackStarted(backEvent: BackEvent) {
            if (inProgress) {
                dispatchOnBackCancelled()
            }
            inProgress = true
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
            inProgress = false
            dispatchOnBackCompleted()
        }

        override fun onBackCancelled() {
            inProgress = false
            dispatchOnBackCancelled()
        }
    }

    override fun onHasEnabledHandlersChanged(hasEnabledHandlers: Boolean) {
        hasHandlers = hasEnabledHandlers
        updateRegistration(hasEnabledHandlers)
        onHandlerPresenceChanged()
    }

    override fun onRemoved() {
        hasHandlers = false
        cancelIfInProgress()
        updateRegistration(false)
        onHandlerPresenceChanged()
    }

    override fun cancelIfInProgress() {
        if (inProgress) {
            inProgress = false
            runCatching { dispatchOnBackCancelled() }
        }
    }

    /** 窗口完成 attach 或重新获焦后强制刷新一次回调注册，修复极少数 ROM 预注册失步。 */
    override fun resync() {
        if (!hasHandlers) return
        if (registered) {
            runCatching { onBackInvokedDispatcher.unregisterOnBackInvokedCallback(callback) }
            registered = false
        }
        updateRegistration(true)
    }

    private fun updateRegistration(shouldRegister: Boolean) {
        if (shouldRegister && !registered) {
            runCatching {
                onBackInvokedDispatcher.registerOnBackInvokedCallback(callbackPriority, callback)
                registered = true
            }
        } else if (!shouldRegister && registered) {
            cancelIfInProgress()
            runCatching { onBackInvokedDispatcher.unregisterOnBackInvokedCallback(callback) }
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
