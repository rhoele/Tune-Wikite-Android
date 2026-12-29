package com.auramusic.wiki.classic;

import static androidx.test.espresso.Espresso.onView;
import static androidx.test.espresso.Espresso.pressBack;
import static androidx.test.espresso.action.ViewActions.click;
import static androidx.test.espresso.assertion.ViewAssertions.matches;
import static androidx.test.espresso.matcher.RootMatchers.isDialog;
import static androidx.test.espresso.matcher.ViewMatchers.isDescendantOfA;
import static androidx.test.espresso.matcher.ViewMatchers.isDisplayed;
import static androidx.test.espresso.matcher.ViewMatchers.withContentDescription;
import static androidx.test.espresso.matcher.ViewMatchers.withId;
import static androidx.test.espresso.matcher.ViewMatchers.withText;
import static org.hamcrest.Matchers.allOf;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.view.View;

import androidx.annotation.IdRes;
import androidx.annotation.StringRes;
import androidx.lifecycle.Lifecycle;
import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

/**
 * F-08 Classic UI smoke tests:
 * 1. Cold launch & pause/resume lifecycle stability.
 * 2. Logical tab switching across all 4 destinations with persisted tab updates.
 * 3. Activity recreation via {@link ActivityScenario#recreate()}.
 * 4. Offline-safe BottomSheet open & Back-press dismissal without crashing host Activity.
 */
@RunWith(AndroidJUnit4.class)
public class ClassicMainSmokeTest {

    private SmokeTestSupport.PrefsSnapshot prefsSnapshot;
    private ActivityScenario<MainActivity> scenario;

    @Before
    public void setUp() {
        prefsSnapshot = SmokeTestSupport.PrefsSnapshot.captureAndPrepare(
                SmokeTestSupport.targetContext(),
                AppearanceManager.UI_STYLE_CLASSIC,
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
    public void coldLaunchAndResume_showsRootAndNavigation() {
        scenario = ActivityScenario.launch(MainActivity.class);
        InstrumentationRegistry.getInstrumentation().waitForIdleSync();

        assertEquals(Lifecycle.State.RESUMED, scenario.getState());
        onView(withId(R.id.main_root)).check(matches(isDisplayed()));
        onView(withId(R.id.toolbar)).check(matches(isDisplayed()));
        onView(withId(R.id.content_host)).check(matches(isDisplayed()));

        final int[] navId = new int[1];
        scenario.onActivity(activity -> {
            navId[0] = SmokeTestSupport.activeClassicNavId(activity);
            View wiki = activity.findViewById(R.id.wiki_view);
            assertEquals(View.VISIBLE, wiki.getVisibility());
        });
        onView(withId(navId[0])).check(matches(isDisplayed()));

        // Verify pause -> resume cycle stays healthy offline.
        scenario.moveToState(Lifecycle.State.STARTED);
        scenario.moveToState(Lifecycle.State.RESUMED);
        InstrumentationRegistry.getInstrumentation().waitForIdleSync();

        assertEquals(Lifecycle.State.RESUMED, scenario.getState());
        onView(withId(R.id.main_root)).check(matches(isDisplayed()));
        onView(withId(navId[0])).check(matches(isDisplayed()));
    }

    @Test
    public void logicalTabSwitching_switchesAllFourTabsAndUpdatesState() {
        scenario = ActivityScenario.launch(MainActivity.class);
        InstrumentationRegistry.getInstrumentation().waitForIdleSync();

        Context ctx = SmokeTestSupport.targetContext();
        assertEquals(UiSwitchCoordinator.TAB_WIKI, WikiPrefs.lastLogicalTab(ctx));

        final int[] navId = new int[1];
        scenario.onActivity(activity -> navId[0] = SmokeTestSupport.activeClassicNavId(activity));

        switchAndVerifyTab(navId[0], R.string.nav_download, R.id.page_download,
                UiSwitchCoordinator.TAB_DOWNLOAD);
        switchAndVerifyTab(navId[0], R.string.nav_album_upload, R.id.page_album_upload,
                UiSwitchCoordinator.TAB_UPLOAD);
        switchAndVerifyTab(navId[0], R.string.nav_contributions, R.id.page_contributions,
                UiSwitchCoordinator.TAB_CONTRIBUTE);
        switchAndVerifyTab(navId[0], R.string.nav_wiki, R.id.wiki_view,
                UiSwitchCoordinator.TAB_WIKI);
    }

    @Test
    public void recreate_preservesResumedStateAndSelectedTab() {
        scenario = ActivityScenario.launch(MainActivity.class);
        InstrumentationRegistry.getInstrumentation().waitForIdleSync();

        final int[] navId = new int[1];
        scenario.onActivity(activity -> navId[0] = SmokeTestSupport.activeClassicNavId(activity));

        switchAndVerifyTab(navId[0], R.string.nav_album_upload, R.id.page_album_upload,
                UiSwitchCoordinator.TAB_UPLOAD);

        scenario.recreate();
        InstrumentationRegistry.getInstrumentation().waitForIdleSync();

        assertEquals(Lifecycle.State.RESUMED, scenario.getState());
        onView(withId(R.id.main_root)).check(matches(isDisplayed()));
        onView(withId(R.id.toolbar)).check(matches(isDisplayed()));

        Context ctx = SmokeTestSupport.targetContext();
        assertEquals(UiSwitchCoordinator.TAB_UPLOAD, WikiPrefs.lastLogicalTab(ctx));
        scenario.onActivity(activity -> {
            View upload = activity.findViewById(R.id.page_album_upload);
            assertEquals(View.VISIBLE, upload.getVisibility());
            assertEquals(activity.getString(R.string.nav_album_upload),
                    String.valueOf(SmokeTestSupport.toolbarTitle(activity)));
        });
    }

    @Test
    public void auditMessagesSheet_opensAndDismissesOnBack_keepsHostResumed() {
        // Disable background audit polling during test so toolbar messages click never triggers network I/O.
        prefsSnapshot.setBackgroundAuditEnabledForTest(false);
        scenario = ActivityScenario.launch(MainActivity.class);
        InstrumentationRegistry.getInstrumentation().waitForIdleSync();

        onView(withId(R.id.action_messages)).perform(click());
        onView(withId(R.id.tv_sheet_title))
                .inRoot(isDialog())
                .check(matches(allOf(isDisplayed(), withText(R.string.msg_title))));

        pressBack();
        InstrumentationRegistry.getInstrumentation().waitForIdleSync();

        assertEquals(Lifecycle.State.RESUMED, scenario.getState());
        onView(withId(R.id.main_root)).check(matches(isDisplayed()));
    }

    private void switchAndVerifyTab(@IdRes int navId,
                                    @StringRes int tabLabelRes,
                                    @IdRes int expectedPageId,
                                    String expectedLogicalTab) {
        onView(allOf(
                withContentDescription(tabLabelRes),
                isDescendantOfA(withId(navId)),
                isDisplayed()))
                .perform(click());

        final boolean settled = SmokeTestSupport.waitForConditionOnMain(3_000L, () -> {
            final boolean[] ok = new boolean[1];
            scenario.onActivity(activity -> {
                View page = activity.findViewById(expectedPageId);
                ok[0] = page != null
                        && page.getVisibility() == View.VISIBLE
                        && page.getAlpha() >= 0.99f;
            });
            return ok[0];
        });
        assertTrue("Expected tab page to become visible and settled for " + expectedLogicalTab, settled);

        Context ctx = SmokeTestSupport.targetContext();
        assertEquals(expectedLogicalTab, WikiPrefs.lastLogicalTab(ctx));
        scenario.onActivity(activity -> assertEquals(
                activity.getString(tabLabelRes),
                String.valueOf(SmokeTestSupport.toolbarTitle(activity))));
    }
}
