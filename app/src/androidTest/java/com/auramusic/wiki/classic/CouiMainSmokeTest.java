package com.auramusic.wiki.classic;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.os.Build;
import android.view.KeyEvent;

import androidx.annotation.StringRes;
import androidx.compose.ui.platform.AbstractComposeView;
import androidx.lifecycle.Lifecycle;
import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import com.auramusic.wiki.classic.coui.CouiMainActivity;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

/**
 * F-08 COUI UI smoke tests:
 * 1. Cold launch & pause/resume lifecycle with Compose root attachment & API 26-32 blur fallback safety.
 * 2. Activity recreation via {@link ActivityScenario#recreate()}.
 * 3. COUI 4-tab switching via adaptive rail / floating nav bar & tab state persistence.
 * 4. Offline-safe COUI BottomSheet open & Back-press dismissal without crashing host Activity.
 */
@RunWith(AndroidJUnit4.class)
public class CouiMainSmokeTest {

    private SmokeTestSupport.PrefsSnapshot prefsSnapshot;
    private ActivityScenario<CouiMainActivity> scenario;

    @Before
    public void setUp() {
        prefsSnapshot = SmokeTestSupport.PrefsSnapshot.captureAndPrepare(
                SmokeTestSupport.targetContext(),
                AppearanceManager.UI_STYLE_COUI,
                UiSwitchCoordinator.TAB_WIKI);
    }

    @After
    public void tearDown() {
        try {
            if (scenario != null) {
                try {
                    scenario.close();
                } catch (Throwable ignored) {
                }
                scenario = null;
            }
            SmokeTestSupport.finishTrackedDualUiActivities();
        } finally {
            if (prefsSnapshot != null) {
                prefsSnapshot.restore();
            }
        }
    }

    @Test
    public void coldLaunchAndResume_attachesComposeRootSafeOnApi26To32() {
        scenario = ActivityScenario.launch(CouiMainActivity.class);
        InstrumentationRegistry.getInstrumentation().waitForIdleSync();

        assertEquals(Lifecycle.State.RESUMED, scenario.getState());
        assertComposeRootAttachedAndLaidOut();

        // Classic RenderEffect / page-transition blur is gated at API 31+ (Build.VERSION_CODES.S).
        // COUI RuntimeShader material blur (CouiBlurKt.couiBlurSupported()) is separately gated at
        // API 33+ (Build.VERSION_CODES.TIRAMISU) + isRuntimeShaderSupported(), so API 26-32 devices
        // never touch RuntimeShader classes and fall back to opaque COUI surfaces even when the
        // user preference couiMaterialBlurEnabled() defaults to true.
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) {
            assertFalse("Classic RenderEffect blur must be disabled below API 31",
                    AppearanceManager.blurSupported());
        } else {
            assertTrue("Classic RenderEffect blur is supported at API 31+",
                    AppearanceManager.blurSupported());
        }
        // Read preference to ensure default-enabled material blur still falls back cleanly on < API 33.
        AppearanceManager.couiMaterialBlurEnabled(SmokeTestSupport.targetContext());

        // Verify pause -> resume cycle keeps Compose tree attached cleanly.
        scenario.moveToState(Lifecycle.State.STARTED);
        scenario.moveToState(Lifecycle.State.RESUMED);
        InstrumentationRegistry.getInstrumentation().waitForIdleSync();

        assertEquals(Lifecycle.State.RESUMED, scenario.getState());
        assertComposeRootAttachedAndLaidOut();
    }

    @Test
    public void recreate_preservesResumedStateAndComposeRoot() {
        scenario = ActivityScenario.launch(CouiMainActivity.class);
        InstrumentationRegistry.getInstrumentation().waitForIdleSync();
        assertComposeRootAttachedAndLaidOut();

        scenario.recreate();
        InstrumentationRegistry.getInstrumentation().waitForIdleSync();

        assertEquals(Lifecycle.State.RESUMED, scenario.getState());
        assertComposeRootAttachedAndLaidOut();
    }

    @Test
    public void logicalTabSwitching_switchesAllFourTabsAndPreservesAcrossRecreate() {
        scenario = ActivityScenario.launch(CouiMainActivity.class);
        InstrumentationRegistry.getInstrumentation().waitForIdleSync();
        assertComposeRootAttachedAndLaidOut();

        Context ctx = SmokeTestSupport.targetContext();
        assertEquals(UiSwitchCoordinator.TAB_WIKI, WikiPrefs.lastLogicalTab(ctx));

        switchCouiTabAndVerify(R.string.nav_download, UiSwitchCoordinator.TAB_DOWNLOAD);
        switchCouiTabAndVerify(R.string.nav_album_upload, UiSwitchCoordinator.TAB_UPLOAD);
        assertTrue("Expected Upload toolbar submit action when Upload tab is active",
                SmokeTestSupport.waitForAnyVisibleAppText(
                        SmokeTestSupport.DEFAULT_TIMEOUT_MS,
                        ctx.getString(R.string.au_action_submit)));
        switchCouiTabAndVerify(R.string.nav_contributions, UiSwitchCoordinator.TAB_CONTRIBUTE);
        switchCouiTabAndVerify(R.string.nav_wiki, UiSwitchCoordinator.TAB_WIKI);

        // Switch to a non-default tab and verify recreate() preserves both RESUMED state and tab.
        switchCouiTabAndVerify(R.string.nav_download, UiSwitchCoordinator.TAB_DOWNLOAD);
        scenario.recreate();
        InstrumentationRegistry.getInstrumentation().waitForIdleSync();

        assertEquals(Lifecycle.State.RESUMED, scenario.getState());
        assertComposeRootAttachedAndLaidOut();
        assertEquals(UiSwitchCoordinator.TAB_DOWNLOAD, WikiPrefs.lastLogicalTab(ctx));
    }

    @Test
    public void auditInboxSheet_opensAndDismissesOnBack_keepsHostResumed() {
        prefsSnapshot.setBackgroundAuditEnabledForTest(false);
        scenario = ActivityScenario.launch(CouiMainActivity.class);
        InstrumentationRegistry.getInstrumentation().waitForIdleSync();
        assertComposeRootAttachedAndLaidOut();

        Context ctx = SmokeTestSupport.targetContext();
        final CouiMainActivity[] hostRef = new CouiMainActivity[1];
        scenario.onActivity(a -> hostRef[0] = a);
        assertTrue("Expected COUI Audit Inbox top bar button",
                SmokeTestSupport.tapCouiTopBarAction(hostRef[0], R.string.msg_title));

        String emptyLabel = ctx.getString(R.string.msg_empty);
        String markAllLabel = ctx.getString(R.string.msg_mark_all_read);
        assertTrue("Expected CouiAuditInboxSheet content to become visible",
                SmokeTestSupport.waitForAnyVisibleAppText(
                        SmokeTestSupport.DEFAULT_TIMEOUT_MS, emptyLabel, markAllLabel));

        InstrumentationRegistry.getInstrumentation().sendKeyDownUpSync(KeyEvent.KEYCODE_BACK);
        assertTrue("Expected CouiAuditInboxSheet to dismiss on Back press",
                SmokeTestSupport.waitForAllVisibleAppTextGone(
                        SmokeTestSupport.DEFAULT_TIMEOUT_MS, emptyLabel, markAllLabel));

        assertEquals(Lifecycle.State.RESUMED, scenario.getState());
        assertComposeRootAttachedAndLaidOut();
    }

    private void switchCouiTabAndVerify(@StringRes int labelRes, String expectedLogicalTab) {
        final CouiMainActivity[] hostRef = new CouiMainActivity[1];
        scenario.onActivity(a -> hostRef[0] = a);
        assertTrue("Expected COUI nav tab to be clickable for " + expectedLogicalTab,
                SmokeTestSupport.tapCouiNavTab(hostRef[0], labelRes));

        Context ctx = SmokeTestSupport.targetContext();
        assertTrue("Expected WikiPrefs.lastLogicalTab to update to " + expectedLogicalTab,
                SmokeTestSupport.waitForConditionOnMain(SmokeTestSupport.DEFAULT_TIMEOUT_MS,
                        () -> expectedLogicalTab.equals(WikiPrefs.lastLogicalTab(ctx))));
        assertEquals(Lifecycle.State.RESUMED, scenario.getState());
        assertComposeRootAttachedAndLaidOut();
    }

    private void assertComposeRootAttachedAndLaidOut() {
        boolean attached = SmokeTestSupport.waitForConditionOnMain(SmokeTestSupport.DEFAULT_TIMEOUT_MS, () -> {
            final boolean[] ok = new boolean[1];
            scenario.onActivity(activity -> {
                if (activity.isFinishing() || activity.isDestroyed()) {
                    return;
                }
                AbstractComposeView composeView = SmokeTestSupport.findAttachedComposeRoot(activity);
                ok[0] = composeView != null
                        && composeView.isAttachedToWindow()
                        && composeView.getChildCount() > 0
                        && composeView.getWidth() > 0
                        && composeView.getHeight() > 0;
            });
            return ok[0];
        });
        assertTrue("Expected COUI Compose root to be attached with non-zero bounds", attached);
    }
}
