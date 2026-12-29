package com.auramusic.wiki.classic;

import static androidx.test.espresso.Espresso.onView;
import static androidx.test.espresso.Espresso.pressBack;
import static androidx.test.espresso.Espresso.pressBackUnconditionally;
import static androidx.test.espresso.action.ViewActions.click;
import static androidx.test.espresso.assertion.ViewAssertions.matches;
import static androidx.test.espresso.matcher.RootMatchers.isDialog;
import static androidx.test.espresso.matcher.ViewMatchers.isDisplayed;
import static androidx.test.espresso.matcher.ViewMatchers.withId;
import static androidx.test.espresso.matcher.ViewMatchers.withText;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.app.Activity;

import androidx.compose.ui.platform.AbstractComposeView;
import androidx.lifecycle.Lifecycle;
import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import com.auramusic.wiki.classic.coui.CouiSettingsActivity;

import org.junit.After;
import org.junit.Test;
import org.junit.runner.RunWith;

/**
 * F-08 Settings & Audit Settings smoke tests:
 * 1. Classic SettingsActivity -> AuditSettingsActivity navigation, key controls, and system Back.
 * 2. Classic SettingsActivity offline backup MaterialAlertDialog open & Back dismissal.
 * 3. CouiSettingsActivity cold launch, recreate(), and system Back finish.
 * 4. CouiAuditSettingsActivity cold launch and system Back finish.
 */
@RunWith(AndroidJUnit4.class)
public class SettingsSmokeTest {

    private SmokeTestSupport.PrefsSnapshot prefsSnapshot;
    private ActivityScenario<?> activeScenario;

    @After
    public void tearDown() {
        try {
            if (activeScenario != null) {
                try {
                    activeScenario.close();
                } catch (Throwable ignored) {
                }
                activeScenario = null;
            }
            SmokeTestSupport.finishTrackedTestActivities();
        } finally {
            if (prefsSnapshot != null) {
                prefsSnapshot.restore();
                prefsSnapshot = null;
            }
        }
    }

    @Test
    public void classicSettings_toAuditSettings_showsControlsAndBackNavigates() {
        prefsSnapshot = SmokeTestSupport.PrefsSnapshot.captureAndPrepare(
                SmokeTestSupport.targetContext(),
                AppearanceManager.UI_STYLE_CLASSIC,
                UiSwitchCoordinator.TAB_WIKI);

        ActivityScenario<SettingsActivity> scenario = ActivityScenario.launch(SettingsActivity.class);
        activeScenario = scenario;
        InstrumentationRegistry.getInstrumentation().waitForIdleSync();

        assertEquals(Lifecycle.State.RESUMED, scenario.getState());
        onView(withId(R.id.toolbar)).check(matches(isDisplayed()));
        onView(withId(R.id.settings_container)).check(matches(isDisplayed()));

        onView(withId(R.id.entry_audit)).perform(SmokeTestSupport.nestedScrollTo(), click());

        AuditSettingsActivity auditActivity = SmokeTestSupport.waitForResumedActivity(
                AuditSettingsActivity.class, SmokeTestSupport.DEFAULT_TIMEOUT_MS);
        assertNotNull("Expected AuditSettingsActivity to resume from SettingsActivity", auditActivity);

        onView(withId(R.id.switch_background_audit))
                .perform(SmokeTestSupport.nestedScrollTo())
                .check(matches(isDisplayed()));
        onView(withId(R.id.slider_interval))
                .perform(SmokeTestSupport.nestedScrollTo())
                .check(matches(isDisplayed()));
        assertTrue("Expected switch_background_audit to expose MaterialSwitch",
                SmokeTestSupport.waitForConditionOnMain(SmokeTestSupport.DEFAULT_TIMEOUT_MS, () -> {
                    Md3ListItemView row = auditActivity.findViewById(R.id.switch_background_audit);
                    return row != null && row.getSwitch() != null;
                }));

        pressBack();
        SettingsActivity resumedSettings = SmokeTestSupport.waitForResumedActivity(
                SettingsActivity.class, SmokeTestSupport.DEFAULT_TIMEOUT_MS);
        assertNotNull("Expected SettingsActivity to resume after Back from AuditSettingsActivity",
                resumedSettings);
        assertTrue("Expected AuditSettingsActivity to finish after Back",
                SmokeTestSupport.waitForConditionOnMain(SmokeTestSupport.DEFAULT_TIMEOUT_MS,
                        () -> auditActivity.isFinishing() || auditActivity.isDestroyed()));

        pressBackUnconditionally();
        assertTrue("Expected SettingsActivity to finish cleanly on Back",
                SmokeTestSupport.waitForConditionOnMain(SmokeTestSupport.DEFAULT_TIMEOUT_MS,
                        () -> resumedSettings.isFinishing() || resumedSettings.isDestroyed()));
    }

    @Test
    public void classicSettings_backupDialog_opensAndDismissesOnBack() {
        prefsSnapshot = SmokeTestSupport.PrefsSnapshot.captureAndPrepare(
                SmokeTestSupport.targetContext(),
                AppearanceManager.UI_STYLE_CLASSIC,
                UiSwitchCoordinator.TAB_WIKI);

        ActivityScenario<SettingsActivity> scenario = ActivityScenario.launch(SettingsActivity.class);
        activeScenario = scenario;
        InstrumentationRegistry.getInstrumentation().waitForIdleSync();

        onView(withId(R.id.entry_backup)).perform(SmokeTestSupport.nestedScrollTo(), click());
        onView(withText(R.string.settings_backup_note))
                .inRoot(isDialog())
                .check(matches(isDisplayed()));

        pressBack();
        InstrumentationRegistry.getInstrumentation().waitForIdleSync();

        assertEquals(Lifecycle.State.RESUMED, scenario.getState());
        onView(withId(R.id.settings_container)).check(matches(isDisplayed()));
    }

    @Test
    public void couiSettings_coldLaunchRecreateAndBack_finishesCleanly() {
        prefsSnapshot = SmokeTestSupport.PrefsSnapshot.captureAndPrepare(
                SmokeTestSupport.targetContext(),
                AppearanceManager.UI_STYLE_COUI,
                UiSwitchCoordinator.TAB_WIKI);

        ActivityScenario<CouiSettingsActivity> scenario =
                ActivityScenario.launch(CouiSettingsActivity.class);
        activeScenario = scenario;
        InstrumentationRegistry.getInstrumentation().waitForIdleSync();

        assertEquals(Lifecycle.State.RESUMED, scenario.getState());
        assertComposeRootAttached(scenario);

        scenario.recreate();
        InstrumentationRegistry.getInstrumentation().waitForIdleSync();

        assertEquals(Lifecycle.State.RESUMED, scenario.getState());
        assertComposeRootAttached(scenario);

        final Activity[] hostRef = new Activity[1];
        scenario.onActivity(a -> hostRef[0] = a);
        pressBackUnconditionally();

        assertTrue("Expected CouiSettingsActivity to finish cleanly on Back",
                SmokeTestSupport.waitForConditionOnMain(SmokeTestSupport.DEFAULT_TIMEOUT_MS,
                        () -> hostRef[0].isFinishing() || hostRef[0].isDestroyed()));
    }

    @Test
    public void couiAuditSettings_coldLaunchAndBack_finishesCleanly() {
        prefsSnapshot = SmokeTestSupport.PrefsSnapshot.captureAndPrepare(
                SmokeTestSupport.targetContext(),
                AppearanceManager.UI_STYLE_COUI,
                UiSwitchCoordinator.TAB_WIKI);

        ActivityScenario<CouiAuditSettingsActivity> scenario =
                ActivityScenario.launch(CouiAuditSettingsActivity.class);
        activeScenario = scenario;
        InstrumentationRegistry.getInstrumentation().waitForIdleSync();

        assertEquals(Lifecycle.State.RESUMED, scenario.getState());
        assertComposeRootAttached(scenario);

        final Activity[] hostRef = new Activity[1];
        scenario.onActivity(a -> hostRef[0] = a);
        pressBackUnconditionally();

        assertTrue("Expected CouiAuditSettingsActivity to finish cleanly on Back",
                SmokeTestSupport.waitForConditionOnMain(SmokeTestSupport.DEFAULT_TIMEOUT_MS,
                        () -> hostRef[0].isFinishing() || hostRef[0].isDestroyed()));
    }

    private <T extends Activity> void assertComposeRootAttached(ActivityScenario<T> scenario) {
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
        assertTrue("Expected COUI settings Compose root to attach with non-zero bounds", attached);
    }
}
