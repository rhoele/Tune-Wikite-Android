package com.auramusic.wiki.classic.coui

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.activity.ComponentDialog
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.exclude
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.navigationevent.compose.LocalNavigationEventDispatcherOwner
import androidx.navigationevent.setViewTreeNavigationEventDispatcherOwner
import com.auramusic.wiki.classic.Feedback
import io.github.suqi8.coui.kmp.basic.Scaffold
import io.github.suqi8.coui.kmp.basic.SnackbarHostState
import io.github.suqi8.coui.kmp.layout.BottomSheetDefaults
import io.github.suqi8.coui.kmp.overlay.OverlayBottomSheet
import io.github.suqi8.coui.kmp.theme.COUITheme
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * 纯函数（r57）：决定透明边到边 Dialog 抽屉宿主是否应继续保持挂载。
 * - `show == true` 或外部 `keepMountedWhile == true`（如音频封面飞行形变期间）强制保活；
 * - 退场期间保持挂载直至 `OverlayBottomSheet.onDismissFinished` 完成（或兜底超时），
 *   退场完毕后立即卸载 Dialog 零常驻窗口开销。
 */
internal fun shouldKeepBottomSheetDialogMounted(
    show: Boolean,
    dismissSettled: Boolean,
    keepMountedWhile: Boolean,
): Boolean = show || !dismissSettled || keepMountedWhile

/**
 * 底部抽屉安全区内边距（r60）：
 * `OverlayBottomSheet` 外层已自动处理 `WindowInsets.ime`，内容区改用
 * `navigationBars.exclude(ime)` 避免键盘弹起后在键盘上方多出约 131px 导航栏留白，
 * 同时在非键盘态完整保留底部手势导航安全区。
 */
@Composable
internal fun Modifier.couiSheetBottomInsetPadding(): Modifier =
    this.windowInsetsPadding(WindowInsets.navigationBars.exclude(WindowInsets.ime))

/**
 * 供独立 `ComponentDialog` 根组合读取的响应式参数容器（r58）：
 * 所有字段均为 Compose Snapshot `mutableStateOf`，父组合更新时自动驱动 Dialog 内 `ComposeView` 重组，
 * 同时保持完全独立的根组合树——天然隔离 Activity 的 `LocalRootDialogStates / LocalRootPopupStates`
 * 与 `LayerBackdrop`，杜绝抽屉或嵌套弹窗逃逸到底层 Activity 窗口导致不可操作。
 */
@Stable
private class CouiBottomSheetHostState {
    var innerShow by mutableStateOf(false)
    var modifier by mutableStateOf<Modifier>(Modifier)
    var backgroundModifier by mutableStateOf<Modifier>(Modifier)
    var title by mutableStateOf<String?>(null)
    var startAction by mutableStateOf<(@Composable () -> Unit)?>(null)
    var endAction by mutableStateOf<(@Composable () -> Unit)?>(null)
    var backgroundColor by mutableStateOf(Color.Unspecified)
    var enableWindowDim by mutableStateOf(true)
    var cornerRadius by mutableStateOf(BottomSheetDefaults.cornerRadius)
    var sheetMaxWidth by mutableStateOf(640.dp)
    var onDismissRequest by mutableStateOf<(() -> Unit)?>(null)
    var onDismissFinished by mutableStateOf<(() -> Unit)?>(null)
    var showDragHandle by mutableStateOf(true)
    var showInMaxHeight by mutableStateOf(false)
    var allowDismiss by mutableStateOf(true)
    var dismissOnClickOutside by mutableStateOf(true)
    var draggable by mutableStateOf(true)
    var enablePullUp by mutableStateOf(false)
    var enableNestedScroll by mutableStateOf(true)
    var materialStroke by mutableStateOf(false)
    var overlayContent by mutableStateOf<@Composable BoxScope.() -> Unit>({})
    var content by mutableStateOf<@Composable () -> Unit>({})
}

/**
 * 全应用统一的 COUI 17 透明边到边 `ComponentDialog` 抽屉容器（r58）：
 * - 与 `CouiBusinessSheets` 共用完全一致的独立 `ComponentDialog` + `ComposeView(activity)` 根组合架构，
 *   窗口类型为 `ty=APPLICATION`，全屏态与小窗态均享有 120Hz 满帧预测性返回跟手联动；
 * - 独立根组合树使 Dialog 内 `Scaffold` 自动成为根宿主，`OverlayBottomSheet` 及抽屉内部任意
 *   嵌套 `OverlayDialog / OverlayListPopup` 均渲染在 Dialog 窗口内，触摸、拖拽、点击与返回 100% 响应；
 * - 复用 [configureTransparentEdgeToEdgeWindow] 与亮/暗状态栏图标同步，挖孔屏状态栏永不变黑；
 * - 支持 [keepMountedWhile] 与 [overlayContent]，供音频预览等跨窗封面形变在抽屉顶层无缝渲染。
 */
@Composable
fun CouiBottomSheet(
    show: Boolean,
    modifier: Modifier = Modifier,
    backgroundModifier: Modifier = Modifier,
    title: String? = null,
    startAction: (@Composable () -> Unit)? = null,
    endAction: (@Composable () -> Unit)? = null,
    backgroundColor: Color = BottomSheetDefaults.backgroundColor(),
    enableWindowDim: Boolean = true,
    cornerRadius: Dp = BottomSheetDefaults.cornerRadius,
    sheetMaxWidth: Dp = couiResponsiveSheetMaxWidth(),
    onDismissRequest: (() -> Unit)? = null,
    onDismissFinished: (() -> Unit)? = null,
    showDragHandle: Boolean = true,
    showInMaxHeight: Boolean = false,
    allowDismiss: Boolean = true,
    dismissOnClickOutside: Boolean = true,
    draggable: Boolean = true,
    enablePullUp: Boolean = false,
    enableNestedScroll: Boolean = true,
    materialStroke: Boolean = false,
    keepMountedWhile: Boolean = false,
    overlayContent: @Composable BoxScope.() -> Unit = {},
    content: @Composable () -> Unit,
) {
    val context = LocalContext.current
    val activity = remember(context) { context.findActivity() }
    if (activity == null || activity.isFinishing || activity.isDestroyed) {
        OverlayBottomSheet(
            show = show,
            modifier = modifier,
            backgroundModifier = backgroundModifier,
            title = title,
            startAction = startAction,
            endAction = endAction,
            backgroundColor = backgroundColor,
            enableWindowDim = enableWindowDim,
            cornerRadius = cornerRadius,
            sheetMaxWidth = sheetMaxWidth,
            onDismissRequest = onDismissRequest,
            onDismissFinished = onDismissFinished,
            showDragHandle = showDragHandle,
            showInMaxHeight = showInMaxHeight,
            allowDismiss = allowDismiss,
            dismissOnClickOutside = dismissOnClickOutside,
            draggable = draggable,
            enablePullUp = enablePullUp,
            enableNestedScroll = enableNestedScroll,
            materialStroke = materialStroke,
            content = content,
        )
        return
    }

    var mounted by remember { mutableStateOf(show || keepMountedWhile) }
    var dismissSettled by remember { mutableStateOf(!show) }
    val hostState = remember { CouiBottomSheetHostState() }

    if (show) {
        mounted = true
        dismissSettled = false
    } else if (keepMountedWhile) {
        mounted = true
    }

    hostState.modifier = modifier
    hostState.backgroundModifier = backgroundModifier
    hostState.title = title
    hostState.startAction = startAction
    hostState.endAction = endAction
    hostState.backgroundColor = backgroundColor
    hostState.enableWindowDim = enableWindowDim
    hostState.cornerRadius = cornerRadius
    hostState.sheetMaxWidth = sheetMaxWidth
    hostState.onDismissRequest = onDismissRequest
    hostState.onDismissFinished = {
        dismissSettled = true
        onDismissFinished?.invoke()
    }
    hostState.showDragHandle = showDragHandle
    hostState.showInMaxHeight = showInMaxHeight
    hostState.allowDismiss = allowDismiss
    hostState.dismissOnClickOutside = dismissOnClickOutside
    hostState.draggable = draggable
    hostState.enablePullUp = enablePullUp
    hostState.enableNestedScroll = enableNestedScroll
    hostState.materialStroke = materialStroke
    hostState.overlayContent = overlayContent
    hostState.content = content

    LaunchedEffect(show, mounted) {
        if (!mounted) {
            hostState.innerShow = false
            return@LaunchedEffect
        }
        if (show) {
            hostState.innerShow = true
        } else {
            hostState.innerShow = false
            // 兜底超时：正常由 OverlayBottomSheet.onDismissFinished 精确收尾，
            // 防止极端中断场景 Dialog 常驻不关闭
            delay(580L)
            dismissSettled = true
        }
    }

    LaunchedEffect(show, dismissSettled, keepMountedWhile) {
        if (!shouldKeepBottomSheetDialogMounted(show, dismissSettled, keepMountedWhile)) {
            mounted = false
        }
    }

    if (!mounted) return

    DisposableEffect(activity, mounted) {
        val dialog = ComponentDialog(activity, android.R.style.Theme_Translucent_NoTitleBar)
        val navOwner = installDialogCouiNavigationEvents(
            dialog = dialog,
            canFallbackDismiss = { hostState.innerShow && hostState.allowDismiss },
            onFallbackDismiss = { hostState.onDismissRequest?.invoke() },
        )
        dialog.setCancelable(false)
        dialog.setCanceledOnTouchOutside(false)
        dialog.window?.let { win ->
            configureTransparentEdgeToEdgeWindow(win)
            win.decorView.setViewTreeNavigationEventDispatcherOwner(navOwner)
        }

        val composeView = ComposeView(activity).apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            setContent {
                CompositionLocalProvider(LocalNavigationEventDispatcherOwner provides navOwner) {
                    CouiAppTheme {
                        val dark = COUITheme.colorScheme.isDark
                        SideEffect {
                            dialog.window?.let { win ->
                                val controller = WindowCompat.getInsetsController(win, win.decorView)
                                controller.isAppearanceLightStatusBars = !dark
                                controller.isAppearanceLightNavigationBars = !dark
                            }
                        }
                        val scope = rememberCoroutineScope()
                        val dialogSnackbarHostState = remember { SnackbarHostState() }
                        var dialogActiveSnackbars by remember { mutableIntStateOf(0) }
                        DisposableEffect(dialogSnackbarHostState) {
                            val bridge = object : Feedback.Host {
                                override fun show(text: String) {
                                    scope.launch {
                                        dialogActiveSnackbars++
                                        try {
                                            val latest = dialogSnackbarHostState.newestSnackbarData()
                                            if (latest != null && latest.visuals.message != text) {
                                                latest.dismiss()
                                            }
                                            dialogSnackbarHostState.showSnackbar(text)
                                        } finally {
                                            dialogActiveSnackbars = (dialogActiveSnackbars - 1).coerceAtLeast(0)
                                        }
                                    }
                                }

                                override fun dismiss() {
                                    scope.launch { dialogSnackbarHostState.newestSnackbarData()?.dismiss() }
                                }
                            }
                            Feedback.attachHost(bridge)
                            onDispose { Feedback.detachHost(bridge) }
                        }

                        Box(Modifier.fillMaxSize()) {
                            Scaffold(containerColor = Color.Transparent) {
                                Box(Modifier.fillMaxSize()) {
                                    OverlayBottomSheet(
                                        show = hostState.innerShow,
                                        modifier = hostState.modifier,
                                        backgroundModifier = hostState.backgroundModifier,
                                        title = hostState.title,
                                        startAction = hostState.startAction,
                                        endAction = hostState.endAction,
                                        backgroundColor = hostState.backgroundColor,
                                        enableWindowDim = hostState.enableWindowDim,
                                        cornerRadius = hostState.cornerRadius,
                                        sheetMaxWidth = hostState.sheetMaxWidth,
                                        onDismissRequest = hostState.onDismissRequest,
                                        onDismissFinished = hostState.onDismissFinished,
                                        showDragHandle = hostState.showDragHandle,
                                        showInMaxHeight = hostState.showInMaxHeight,
                                        allowDismiss = hostState.allowDismiss,
                                        dismissOnClickOutside = hostState.dismissOnClickOutside,
                                        draggable = hostState.draggable,
                                        enablePullUp = hostState.enablePullUp,
                                        enableNestedScroll = hostState.enableNestedScroll,
                                        materialStroke = hostState.materialStroke,
                                        content = hostState.content,
                                    )
                                }
                            }
                            hostState.overlayContent.invoke(this)
                            TopPrioritySnackbarOverlay(
                                snackbarHostState = dialogSnackbarHostState,
                                externalActiveCount = dialogActiveSnackbars,
                            )
                        }
                    }
                }
            }
        }

        dialog.setContentView(composeView)
        if (!activity.isFinishing && !activity.isDestroyed) {
            dialog.show()
            dialog.window?.let { win ->
                configureTransparentEdgeToEdgeWindow(win)
            }
        }

        onDispose {
            hostState.innerShow = false
            if (dialog.isShowing) {
                runCatching { dialog.dismiss() }
            }
            runCatching { navOwner.navigationEventDispatcher.dispose() }
        }
    }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
