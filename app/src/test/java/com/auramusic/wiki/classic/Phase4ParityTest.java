package com.auramusic.wiki.classic;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

/**
 * Phase 4 (F-01 & F-04 / D2) 操作体验一致性专项单元测试。
 */
public class Phase4ParityTest {

    @Test
    public void backPolicy_allNonHomeTabs_switchToWikiFirst() {
        assertEquals(MainShellBackPolicy.Action.SWITCH_TO_HOME_WIKI,
                MainShellBackPolicy.decide(UiSwitchCoordinator.TAB_CONTRIBUTE, false, false));
        assertEquals(MainShellBackPolicy.Action.SWITCH_TO_HOME_WIKI,
                MainShellBackPolicy.decide(UiSwitchCoordinator.TAB_DOWNLOAD, false, false));
        assertEquals(MainShellBackPolicy.Action.SWITCH_TO_HOME_WIKI,
                MainShellBackPolicy.decide(UiSwitchCoordinator.TAB_UPLOAD, false, false));

        assertTrue(MainShellBackPolicy.shouldInterceptTabBack(UiSwitchCoordinator.TAB_CONTRIBUTE, false));
        assertTrue(MainShellBackPolicy.shouldInterceptTabBack(UiSwitchCoordinator.TAB_DOWNLOAD, false));
        assertTrue(MainShellBackPolicy.shouldInterceptTabBack(UiSwitchCoordinator.TAB_UPLOAD, false));
    }

    @Test
    public void backPolicy_homeWikiTab_delegatesToAndroidSystem() {
        assertEquals(MainShellBackPolicy.Action.DELEGATE_TO_SYSTEM,
                MainShellBackPolicy.decide(UiSwitchCoordinator.TAB_WIKI, false, false));
        assertFalse("处于歌曲百科根页时必须放行系统返回与 Predictive Back",
                MainShellBackPolicy.shouldInterceptTabBack(UiSwitchCoordinator.TAB_WIKI, false));
        assertFalse(MainShellBackPolicy.shouldInterceptTabBack("unknown_tab", false));
    }

    @Test
    public void backPolicy_overlayAndSubpage_takePriorityOverTabBack() {
        assertEquals(MainShellBackPolicy.Action.DISMISS_OVERLAY,
                MainShellBackPolicy.decide(UiSwitchCoordinator.TAB_CONTRIBUTE, true, true));
        assertEquals(MainShellBackPolicy.Action.DISMISS_OVERLAY,
                MainShellBackPolicy.decide(UiSwitchCoordinator.TAB_WIKI, true, false));
        assertEquals(MainShellBackPolicy.Action.POP_SUBPAGE,
                MainShellBackPolicy.decide(UiSwitchCoordinator.TAB_DOWNLOAD, false, true));
        assertFalse(MainShellBackPolicy.shouldInterceptTabBack(UiSwitchCoordinator.TAB_CONTRIBUTE, true));
    }

    @Test
    public void backPolicy_consecutiveBacks_transitionCleanlyToSystem() {
        String currentTab = UiSwitchCoordinator.TAB_UPLOAD;
        boolean overlay = true;

        assertEquals(MainShellBackPolicy.Action.DISMISS_OVERLAY,
                MainShellBackPolicy.decide(currentTab, overlay, false));
        overlay = false;

        assertEquals(MainShellBackPolicy.Action.SWITCH_TO_HOME_WIKI,
                MainShellBackPolicy.decide(currentTab, overlay, false));
        currentTab = UiSwitchCoordinator.TAB_WIKI;

        assertEquals(MainShellBackPolicy.Action.DELEGATE_TO_SYSTEM,
                MainShellBackPolicy.decide(currentTab, overlay, false));
    }

    @Test
    public void commentLoginErrorDetection_matchesUnauthenticatedCasesOnly() {
        assertTrue(MainShellBackPolicy.isLoginRequiredError("请先登录后再发表评论"));
        assertTrue(MainShellBackPolicy.isLoginRequiredError("登录凭据已失效"));
        assertTrue(MainShellBackPolicy.isLoginRequiredError("NO_CREDENTIAL"));
        assertTrue(MainShellBackPolicy.isLoginRequiredError("HTTP code=301"));

        assertFalse(MainShellBackPolicy.isLoginRequiredError("操作过于频繁，请稍后再试"));
        assertFalse(MainShellBackPolicy.isLoginRequiredError("网络连接超时"));
        assertFalse(MainShellBackPolicy.isLoginRequiredError(null));
        assertFalse(MainShellBackPolicy.isLoginRequiredError(""));
    }
}
