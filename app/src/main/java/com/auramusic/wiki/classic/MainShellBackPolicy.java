package com.auramusic.wiki.classic;

import androidx.annotation.Nullable;

/**
 * 双 UI 主壳统一返回决策策略（D2 / F-04）与评论登录态提示判定（F-01）。
 *
 * <p>严格遵循 D2 统一规则：
 * <ol>
 *   <li>存在顶层 Dialog / Bottom Sheet / Drawer / 嵌套覆盖层时，优先由顶层窗口自行关闭；</li>
 *   <li>存在子页面 / 详情页 / 内部导航栈时，优先返回上一级；</li>
 *   <li>位于非首页（非「歌曲百科」）顶层 Tab 时，先切回「歌曲百科（{@link UiSwitchCoordinator#TAB_WIKI}）」；</li>
 *   <li>位于「歌曲百科」根页时，不拦截，交还 Android 系统正常处理返回与 Predictive Back 退场。</li>
 * </ol>
 */
public final class MainShellBackPolicy {

    public enum Action {
        /** 顶层覆盖层（Dialog/Sheet/Drawer）消费返回 */
        DISMISS_OVERLAY,
        /** 内部子页或导航栈消费返回 */
        POP_SUBPAGE,
        /** 非首页顶层 Tab 返回至「歌曲百科」首页 */
        SWITCH_TO_HOME_WIKI,
        /** 处于「歌曲百科」根页，交还 Android 系统正常返回 */
        DELEGATE_TO_SYSTEM
    }

    private MainShellBackPolicy() {
    }

    public static Action decide(@Nullable String currentLogicalTab,
                                boolean hasOverlayWindow,
                                boolean hasInternalBackStack) {
        if (hasOverlayWindow) {
            return Action.DISMISS_OVERLAY;
        }
        if (hasInternalBackStack) {
            return Action.POP_SUBPAGE;
        }
        String tab = UiSwitchCoordinator.normalizeTab(currentLogicalTab);
        if (!UiSwitchCoordinator.TAB_WIKI.equals(tab)) {
            return Action.SWITCH_TO_HOME_WIKI;
        }
        return Action.DELEGATE_TO_SYSTEM;
    }

    /**
     * 主壳的 Tab 级返回回调（OnBackPressedCallback / NavigationBackHandler）是否应启用：
     * 仅在无壳内覆盖层且当前 Tab 不是「歌曲百科」时启用，从而在首页彻底放行系统 Predictive Back。
     */
    public static boolean shouldInterceptTabBack(@Nullable String currentLogicalTab,
                                                 boolean hasShellOverlay) {
        return decide(currentLogicalTab, hasShellOverlay, false) == Action.SWITCH_TO_HOME_WIKI;
    }

    /** 判断评论失败错误是否属于「需要登录/凭据失效」场景，用于决定是否展示快捷登录按钮（F-01）。 */
    public static boolean isLoginRequiredError(@Nullable String errorMessage) {
        if (errorMessage == null || errorMessage.trim().isEmpty()) {
            return false;
        }
        String lower = errorMessage.toLowerCase(java.util.Locale.ROOT);
        return errorMessage.contains("登录")
                || errorMessage.contains("凭据")
                || lower.contains("no_credential")
                || lower.contains("code=301")
                || lower.contains(" 301");
    }
}
