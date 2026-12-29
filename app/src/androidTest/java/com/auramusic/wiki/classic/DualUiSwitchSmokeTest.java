package com.auramusic.wiki.classic;

import static androidx.test.espresso.Espresso.onView;
import static androidx.test.espresso.action.ViewActions.click;
import static androidx.test.espresso.matcher.ViewMatchers.isDescendantOfA;
import static androidx.test.espresso.matcher.ViewMatchers.isDisplayed;
import static androidx.test.espresso.matcher.ViewMatchers.withContentDescription;
import static androidx.test.espresso.matcher.ViewMatchers.withId;
import static org.hamcrest.Matchers.allOf;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.view.View;

import androidx.compose.ui.platform.AbstractComposeView;
import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import com.auramusic.wiki.classic.coui.CouiMainActivity;

import org.junit.Test;
import org.junit.runner.RunWith;

/**
 * F-08 Dual-UI switching preference & activity handoff smoke test:
 * Classic -> COUI -> Classic round-trip via {@link UiSwitchCoordinator}, verifying committed
 * transaction cleanup, logical tab preservation, and strict SharedPreferences restoration.
 */
@RunWith(AndroidJUnit4.class)
public class DualUiSwitchSmokeTest {

    @Test
    public void classicToCouiAndBackRoundTrip_commitsSwitchAndRestoresPrefs() {
        Context ctx = SmokeTestSupport.targetContext();
        SmokeTestSupport.PrefsSnapshot snapshot = SmokeTestSupport.PrefsSnapshot.captureAndPrepare(
                ctx,
                AppearanceManager.UI_STYLE_CLASSIC,
                UiSwitchCoordinator.TAB_WIKI);

        ActivityScenario<MainActivity> initialScenario = null;
        try {
            initialScenario = ActivityScenario.launch(MainActivity.class);
            InstrumentationRegistry.getInstrumentation().waitForIdleSync();

            final int[] navId = new int[1];
            initialScenario.onActivity(a -> navId[0] = SmokeTestSupport.activeClassicNavId(a));

            // Select a non-default tab before switching so round-trip preservation is verified.
            onView(allOf(
                    withContentDescription(R.string.nav_download),
                    isDescendantOfA(withId(navId[0])),
                    isDisplayed()))
                    .perform(click());

            assertTrue("Download tab did not become active in Classic UI",
                    SmokeTestSupport.waitForConditionOnMain(3_000L, () ->
                            UiSwitchCoordinator.TAB_DOWNLOAD.equals(WikiPrefs.lastLogicalTab(ctx))));

            // 1) Classic -> COUI handoff
            final MainActivity sourceClassic = SmokeTestSupport.findResumedActivity(MainActivity.class);
            assertNotNull("Expected resumed MainActivity before switching to COUI", sourceClassic);

            final UiSwitchCoordinator.SwitchOutcome[] toCouiOutcome =
                    new UiSwitchCoordinator.SwitchOutcome[1];
            InstrumentationRegistry.getInstrumentation().runOnMainSync(() ->
                    toCouiOutcome[0] = UiSwitchCoordinator.executeSwitchFromActivity(
                            sourceClassic,
                            AppearanceManager.UI_STYLE_COUI,
                            false,
                            false,
                            null));
            assertEquals(UiSwitchCoordinator.SwitchOutcome.STARTED, toCouiOutcome[0]);

            CouiMainActivity resumedCoui = SmokeTestSupport.waitForResumedActivity(
                    CouiMainActivity.class, SmokeTestSupport.DEFAULT_TIMEOUT_MS);
            assertNotNull("CouiMainActivity should resume after Classic -> COUI handoff", resumedCoui);

            boolean couiComposeAttached = SmokeTestSupport.waitForConditionOnMain(
                    SmokeTestSupport.DEFAULT_TIMEOUT_MS, () -> {
                        AbstractComposeView root = SmokeTestSupport.findAttachedComposeRoot(resumedCoui);
                        return root != null && root.isAttachedToWindow() && root.getChildCount() > 0;
                    });
            assertTrue("CouiMainActivity Compose root should attach after handoff", couiComposeAttached);

            assertEquals(AppearanceManager.UI_STYLE_COUI, AppearanceManager.uiStyle(ctx));
            assertNull("Pending switch tx should be committed after COUI init",
                    WikiPrefs.get(ctx).getString(WikiPrefs.KEY_PENDING_UI_SWITCH, null));
            assertEquals(UiSwitchCoordinator.TAB_DOWNLOAD, WikiPrefs.lastLogicalTab(ctx));

            // 2) COUI -> Classic round-trip handoff
            final UiSwitchCoordinator.SwitchOutcome[] toClassicOutcome =
                    new UiSwitchCoordinator.SwitchOutcome[1];
            InstrumentationRegistry.getInstrumentation().runOnMainSync(() ->
                    toClassicOutcome[0] = UiSwitchCoordinator.executeSwitchFromActivity(
                            resumedCoui,
                            AppearanceManager.UI_STYLE_CLASSIC,
                            false,
                            false,
                            null));
            assertEquals(UiSwitchCoordinator.SwitchOutcome.STARTED, toClassicOutcome[0]);

            MainActivity resumedClassic = SmokeTestSupport.waitForResumedActivity(
                    MainActivity.class, SmokeTestSupport.DEFAULT_TIMEOUT_MS);
            assertNotNull("MainActivity should resume after COUI -> Classic handoff", resumedClassic);

            boolean classicRestored = SmokeTestSupport.waitForConditionOnMain(
                    SmokeTestSupport.DEFAULT_TIMEOUT_MS, () -> {
                        View root = resumedClassic.findViewById(R.id.main_root);
                        View download = resumedClassic.findViewById(R.id.page_download);
                        return root != null
                                && root.isAttachedToWindow()
                                && download != null
                                && download.getVisibility() == View.VISIBLE;
                    });
            assertTrue("Classic MainActivity should display preserved Download tab after round-trip",
                    classicRestored);

            assertEquals(AppearanceManager.UI_STYLE_CLASSIC, AppearanceManager.uiStyle(ctx));
            assertNull("Pending switch tx should be committed after Classic init",
                    WikiPrefs.get(ctx).getString(WikiPrefs.KEY_PENDING_UI_SWITCH, null));
            assertEquals(UiSwitchCoordinator.TAB_DOWNLOAD, WikiPrefs.lastLogicalTab(ctx));
        } finally {
            if (initialScenario != null) {
                try {
                    initialScenario.close();
                } catch (Throwable ignored) {
                }
            }
            SmokeTestSupport.finishTrackedDualUiActivities();
            snapshot.restore();
        }
    }

    @Test
    public void classicToCouiAndBack_preservesUploadTabAndClearsPendingSwitch() {
        Context ctx = SmokeTestSupport.targetContext();
        SmokeTestSupport.PrefsSnapshot snapshot = SmokeTestSupport.PrefsSnapshot.captureAndPrepare(
                ctx,
                AppearanceManager.UI_STYLE_CLASSIC,
                UiSwitchCoordinator.TAB_WIKI);

        ActivityScenario<MainActivity> initialScenario = null;
        try {
            initialScenario = ActivityScenario.launch(MainActivity.class);
            InstrumentationRegistry.getInstrumentation().waitForIdleSync();

            final int[] navId = new int[1];
            initialScenario.onActivity(a -> navId[0] = SmokeTestSupport.activeClassicNavId(a));

            onView(allOf(
                    withContentDescription(R.string.nav_album_upload),
                    isDescendantOfA(withId(navId[0])),
                    isDisplayed()))
                    .perform(click());

            assertTrue("Upload tab did not become active in Classic UI",
                    SmokeTestSupport.waitForConditionOnMain(3_000L, () ->
                            UiSwitchCoordinator.TAB_UPLOAD.equals(WikiPrefs.lastLogicalTab(ctx))));

            // 1) Classic -> COUI handoff with Upload tab active
            final MainActivity sourceClassic = SmokeTestSupport.findResumedActivity(MainActivity.class);
            assertNotNull("Expected resumed MainActivity before switching to COUI", sourceClassic);

            final UiSwitchCoordinator.SwitchOutcome[] toCouiOutcome =
                    new UiSwitchCoordinator.SwitchOutcome[1];
            InstrumentationRegistry.getInstrumentation().runOnMainSync(() ->
                    toCouiOutcome[0] = UiSwitchCoordinator.executeSwitchFromActivity(
                            sourceClassic,
                            AppearanceManager.UI_STYLE_COUI,
                            false,
                            false,
                            null));
            assertEquals(UiSwitchCoordinator.SwitchOutcome.STARTED, toCouiOutcome[0]);

            CouiMainActivity resumedCoui = SmokeTestSupport.waitForResumedActivity(
                    CouiMainActivity.class, SmokeTestSupport.DEFAULT_TIMEOUT_MS);
            assertNotNull("CouiMainActivity should resume after Classic -> COUI handoff", resumedCoui);

            boolean couiComposeAttached = SmokeTestSupport.waitForConditionOnMain(
                    SmokeTestSupport.DEFAULT_TIMEOUT_MS, () -> {
                        AbstractComposeView root = SmokeTestSupport.findAttachedComposeRoot(resumedCoui);
                        return root != null && root.isAttachedToWindow() && root.getChildCount() > 0;
                    });
            assertTrue("CouiMainActivity Compose root should attach after handoff", couiComposeAttached);
            assertTrue("CouiMainActivity should show Upload submit action for preserved Upload tab",
                    SmokeTestSupport.waitForAnyVisibleAppText(
                            SmokeTestSupport.DEFAULT_TIMEOUT_MS,
                            ctx.getString(R.string.au_action_submit)));

            assertEquals(AppearanceManager.UI_STYLE_COUI, AppearanceManager.uiStyle(ctx));
            assertNull("Pending switch tx should be cleared after COUI init",
                    WikiPrefs.get(ctx).getString(WikiPrefs.KEY_PENDING_UI_SWITCH, null));
            assertEquals(UiSwitchCoordinator.TAB_UPLOAD, WikiPrefs.lastLogicalTab(ctx));

            // 2) COUI -> Classic round-trip handoff
            final UiSwitchCoordinator.SwitchOutcome[] toClassicOutcome =
                    new UiSwitchCoordinator.SwitchOutcome[1];
            InstrumentationRegistry.getInstrumentation().runOnMainSync(() ->
                    toClassicOutcome[0] = UiSwitchCoordinator.executeSwitchFromActivity(
                            resumedCoui,
                            AppearanceManager.UI_STYLE_CLASSIC,
                            false,
                            false,
                            null));
            assertEquals(UiSwitchCoordinator.SwitchOutcome.STARTED, toClassicOutcome[0]);

            MainActivity resumedClassic = SmokeTestSupport.waitForResumedActivity(
                    MainActivity.class, SmokeTestSupport.DEFAULT_TIMEOUT_MS);
            assertNotNull("MainActivity should resume after COUI -> Classic handoff", resumedClassic);

            boolean classicRestored = SmokeTestSupport.waitForConditionOnMain(
                    SmokeTestSupport.DEFAULT_TIMEOUT_MS, () -> {
                        View root = resumedClassic.findViewById(R.id.main_root);
                        View upload = resumedClassic.findViewById(R.id.page_album_upload);
                        return root != null
                                && root.isAttachedToWindow()
                                && upload != null
                                && upload.getVisibility() == View.VISIBLE;
                    });
            assertTrue("Classic MainActivity should display preserved Upload tab after round-trip",
                    classicRestored);
            assertEquals(ctx.getString(R.string.nav_album_upload),
                    String.valueOf(SmokeTestSupport.toolbarTitle(resumedClassic)));

            assertEquals(AppearanceManager.UI_STYLE_CLASSIC, AppearanceManager.uiStyle(ctx));
            assertNull("Pending switch tx should be cleared after Classic init",
                    WikiPrefs.get(ctx).getString(WikiPrefs.KEY_PENDING_UI_SWITCH, null));
            assertEquals(UiSwitchCoordinator.TAB_UPLOAD, WikiPrefs.lastLogicalTab(ctx));
        } finally {
            if (initialScenario != null) {
                try {
                    initialScenario.close();
                } catch (Throwable ignored) {
                }
            }
            SmokeTestSupport.finishTrackedDualUiActivities();
            snapshot.restore();
        }
    }
}
