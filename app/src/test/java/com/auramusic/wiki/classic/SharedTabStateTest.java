package com.auramusic.wiki.classic;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

/**
 * Phase 7 (D1 / F-03) 跨 UI 共享逻辑 Tab 状态专项单元测试。
 */
public class SharedTabStateTest {

    @Test
    public void defaultTab_firstInstallOrEmpty_fallsBackToWiki() {
        assertEquals(UiSwitchCoordinator.TAB_WIKI,
                UiSwitchCoordinator.decodeLogicalTab(null));
        assertEquals(UiSwitchCoordinator.TAB_WIKI,
                UiSwitchCoordinator.decodeLogicalTab(""));
        assertEquals(UiSwitchCoordinator.TAB_WIKI,
                UiSwitchCoordinator.decodeLogicalTab("   "));

        String launch = UiSwitchCoordinator.resolveLaunchLogicalTab(
                null, null, null, null, false, MainActivity.DEST_WIKI, null);
        assertEquals(UiSwitchCoordinator.TAB_WIKI, launch);
    }

    @Test
    public void classicSelectsOtherTab_thenSwitchesToCoui_preservesLogicalTab() {
        // Classic 选中「我的贡献」并编码落盘
        String encoded = UiSwitchCoordinator.encodeLogicalTab(
                UiSwitchCoordinator.tabFromClassicDestination(MainActivity.DEST_CONTRIBUTIONS));
        assertEquals("v1:contribute", encoded);

        // 冷启动 COUI（无显式 switch extra）读取同一共享持久化键
        String couiColdStart = UiSwitchCoordinator.resolveLaunchLogicalTab(
                null, null, null, null, false, MainActivity.DEST_WIKI, encoded);
        assertEquals(UiSwitchCoordinator.TAB_CONTRIBUTE, couiColdStart);

        // 直接从 Classic 切换到 COUI（带 EXTRA_SWITCH_TAB）
        String couiSwitch = UiSwitchCoordinator.resolveLaunchLogicalTab(
                UiSwitchCoordinator.TAB_UPLOAD, null, null, null, false, MainActivity.DEST_WIKI, encoded);
        assertEquals(UiSwitchCoordinator.TAB_UPLOAD, couiSwitch);
    }

    @Test
    public void couiSelectsOtherTab_thenSwitchesToClassic_preservesLogicalTab() {
        String encoded = UiSwitchCoordinator.encodeLogicalTab(UiSwitchCoordinator.TAB_DOWNLOAD);
        assertEquals("v1:download", encoded);

        // 杀进程后冷启动 Classic 恢复同一逻辑 Tab
        String classicColdStart = UiSwitchCoordinator.resolveLaunchLogicalTab(
                null, null, null, null, false, MainActivity.DEST_WIKI, encoded);
        assertEquals(UiSwitchCoordinator.TAB_DOWNLOAD, classicColdStart);
        assertEquals(MainActivity.DEST_DOWNLOAD,
                UiSwitchCoordinator.classicDestinationFromTab(classicColdStart));
    }

    @Test
    public void invalidTabOrUnknownVersion_fallsBackSafelyToWiki() {
        assertEquals(UiSwitchCoordinator.TAB_WIKI,
                UiSwitchCoordinator.decodeLogicalTab("removed_tab_legacy"));
        assertEquals(UiSwitchCoordinator.TAB_WIKI,
                UiSwitchCoordinator.decodeLogicalTab("v1:removed_tab"));
        assertEquals(UiSwitchCoordinator.TAB_WIKI,
                UiSwitchCoordinator.decodeLogicalTab("v2:contribute"));
        assertEquals(UiSwitchCoordinator.TAB_WIKI,
                UiSwitchCoordinator.decodeLogicalTab("v99:download"));
        assertEquals(UiSwitchCoordinator.TAB_WIKI,
                UiSwitchCoordinator.decodeLogicalTab("{corrupted:json}"));

        // 兼容旧版无前缀裸合法 Tab ID
        assertEquals(UiSwitchCoordinator.TAB_UPLOAD,
                UiSwitchCoordinator.decodeLogicalTab("upload"));
    }

    @Test
    public void externalIntents_overridePersistedTabWithoutCorruptingFallback() {
        String persisted = UiSwitchCoordinator.encodeLogicalTab(UiSwitchCoordinator.TAB_DOWNLOAD);

        assertEquals(UiSwitchCoordinator.TAB_WIKI,
                UiSwitchCoordinator.resolveLaunchLogicalTab(
                        null, "123456", null, null, false, MainActivity.DEST_WIKI, persisted));
        assertEquals(UiSwitchCoordinator.TAB_CONTRIBUTE,
                UiSwitchCoordinator.resolveLaunchLogicalTab(
                        null, null, "audit_key_1", null, false, MainActivity.DEST_WIKI, persisted));
        assertEquals(UiSwitchCoordinator.TAB_CONTRIBUTE,
                UiSwitchCoordinator.resolveLaunchLogicalTab(
                        null, null, null, "Test Album", false, MainActivity.DEST_WIKI, persisted));
        assertEquals(UiSwitchCoordinator.TAB_UPLOAD,
                UiSwitchCoordinator.resolveLaunchLogicalTab(
                        null, null, null, null, true, MainActivity.DEST_ALBUM_UPLOAD, persisted));
    }

    @Test
    public void uiSwitchFailureAndRollback_preservesOriginalLogicalTab() {
        final String[] persistedTab = {UiSwitchCoordinator.encodeLogicalTab(UiSwitchCoordinator.TAB_CONTRIBUTE)};
        UiSwitchCoordinator.TransactionBackend backend = new UiSwitchCoordinator.TransactionBackend() {
            String style = AppearanceManager.UI_STYLE_CLASSIC;
            UiSwitchCoordinator.PendingSwitch pending;

            @Override public String getUiStyle() { return style; }
            @Override public void setUiStyle(String s) { style = s; }
            @Override public UiSwitchCoordinator.PendingSwitch getPendingSwitch() { return pending; }
            @Override public void savePendingSwitch(UiSwitchCoordinator.PendingSwitch p) { pending = p; }
            @Override public boolean saveDraft(UiSwitchDraftStore.WorkspaceDraft d) { return true; }
            @Override public void clearDraft() {}
            @Override public boolean startTargetUi(String targetStyle, String txId, String logicalTab) {
                return false; // 模拟目标 UI 启动失败
            }
        };

        UiSwitchCoordinator.SwitchOutcome out = UiSwitchCoordinator.executeSwitch(
                backend,
                AppearanceManager.UI_STYLE_COUI,
                UiSwitchCoordinator.decodeLogicalTab(persistedTab[0]),
                null,
                false);

        assertEquals(UiSwitchCoordinator.SwitchOutcome.FAILED_LAUNCH_TARGET, out);
        assertEquals(AppearanceManager.UI_STYLE_CLASSIC, backend.getUiStyle());
        assertNull(backend.getPendingSwitch());
        // 切换失败回滚后，共享逻辑 Tab 保持原值「我的贡献」
        assertEquals(UiSwitchCoordinator.TAB_CONTRIBUTE,
                UiSwitchCoordinator.decodeLogicalTab(persistedTab[0]));
        assertTrue(UiSwitchCoordinator.isKnownTab(UiSwitchCoordinator.decodeLogicalTab(persistedTab[0])));
    }
}
