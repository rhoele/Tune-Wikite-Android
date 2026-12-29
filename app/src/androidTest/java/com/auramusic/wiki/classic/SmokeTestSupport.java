package com.auramusic.wiki.classic;

import android.app.Activity;
import android.app.UiAutomation;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Rect;
import android.os.SystemClock;
import android.util.DisplayMetrics;
import android.view.InputDevice;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.accessibility.AccessibilityWindowInfo;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;
import androidx.appcompat.widget.Toolbar;
import androidx.compose.ui.platform.AbstractComposeView;
import androidx.core.widget.NestedScrollView;
import androidx.test.espresso.UiController;
import androidx.test.espresso.ViewAction;
import androidx.test.espresso.matcher.ViewMatchers;
import androidx.test.platform.app.InstrumentationRegistry;
import androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry;
import androidx.test.runner.lifecycle.Stage;

import org.hamcrest.Matcher;
import org.hamcrest.Matchers;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Shared test utilities for F-08 Android instrumentation smoke tests.
 *
 * <p>Guarantees strict snapshot/restore of every touched {@link WikiPrefs} key without ever reading,
 * modifying, or deleting {@link WikiPrefs#KEY_COOKIE}. Suppresses first-launch modal sheets and
 * silent update network checks during test execution while restoring exact original state afterwards.
 */
final class SmokeTestSupport {

    static final long DEFAULT_TIMEOUT_MS = 10_000L;

    interface MainThreadCheck {
        boolean evaluate();
    }

    interface BooleanCheck {
        boolean evaluate();
    }

    interface RectFilter {
        boolean matches(@NonNull Rect bounds);
    }

    private static final class PrefEntry {
        final boolean existed;
        @Nullable
        final Object value;

        PrefEntry(boolean existed, @Nullable Object value) {
            this.existed = existed;
            this.value = value;
        }
    }

    static final class PrefsSnapshot {
        private final Context appContext;
        private final Map<String, PrefEntry> captured = new LinkedHashMap<>();

        private PrefsSnapshot(Context appContext) {
            this.appContext = appContext.getApplicationContext();
        }

        static PrefsSnapshot captureAndPrepare(Context context, String uiStyle, String logicalTab) {
            Context app = context.getApplicationContext();
            PrefsSnapshot snapshot = new PrefsSnapshot(app);
            SharedPreferences prefs = WikiPrefs.get(app);

            snapshot.captureString(prefs, WikiPrefs.KEY_UI_STYLE);
            snapshot.captureString(prefs, WikiPrefs.KEY_LAST_LOGICAL_TAB);
            snapshot.captureString(prefs, WikiPrefs.KEY_PENDING_UI_SWITCH);
            snapshot.captureInt(prefs, AppearanceManager.KEY_REVISION);
            snapshot.captureInt(prefs, WikiPrefs.KEY_WHATS_NEW_SEEN);
            snapshot.captureBoolean(prefs, WikiPrefs.KEY_APPEARANCE_NOTICE);
            snapshot.captureLong(prefs, WikiPrefs.KEY_UPDATE_CHECK_AT);
            snapshot.captureBoolean(prefs, WikiPrefs.KEY_BG_AUDIT);
            snapshot.captureBoolean(prefs, WikiPrefs.KEY_LAST_ALARM_EXACT);

            // Prepare deterministic, offline-safe smoke state (never touch KEY_COOKIE).
            prefs.edit()
                    .putString(WikiPrefs.KEY_UI_STYLE, uiStyle)
                    .putString(WikiPrefs.KEY_LAST_LOGICAL_TAB,
                            UiSwitchCoordinator.encodeLogicalTab(logicalTab))
                    .remove(WikiPrefs.KEY_PENDING_UI_SWITCH)
                    .putInt(WikiPrefs.KEY_WHATS_NEW_SEEN, WhatsNewCatalog.RELEASE_ID_V1_3_0)
                    .putBoolean(WikiPrefs.KEY_APPEARANCE_NOTICE, true)
                    .putLong(WikiPrefs.KEY_UPDATE_CHECK_AT, System.currentTimeMillis())
                    .commit();
            return snapshot;
        }

        private void captureString(SharedPreferences prefs, String key) {
            if (prefs.contains(key)) {
                captured.put(key, new PrefEntry(true, prefs.getString(key, null)));
            } else {
                captured.put(key, new PrefEntry(false, null));
            }
        }

        private void captureInt(SharedPreferences prefs, String key) {
            if (prefs.contains(key)) {
                captured.put(key, new PrefEntry(true, prefs.getInt(key, 0)));
            } else {
                captured.put(key, new PrefEntry(false, null));
            }
        }

        private void captureLong(SharedPreferences prefs, String key) {
            if (prefs.contains(key)) {
                captured.put(key, new PrefEntry(true, prefs.getLong(key, 0L)));
            } else {
                captured.put(key, new PrefEntry(false, null));
            }
        }

        private void captureBoolean(SharedPreferences prefs, String key) {
            if (prefs.contains(key)) {
                captured.put(key, new PrefEntry(true, prefs.getBoolean(key, false)));
            } else {
                captured.put(key, new PrefEntry(false, null));
            }
        }

        void setBackgroundAuditEnabledForTest(boolean enabled) {
            WikiPrefs.get(appContext).edit()
                    .putBoolean(WikiPrefs.KEY_BG_AUDIT, enabled)
                    .commit();
        }

        void restore() {
            SharedPreferences.Editor editor = WikiPrefs.get(appContext).edit();
            for (Map.Entry<String, PrefEntry> entry : captured.entrySet()) {
                String key = entry.getKey();
                PrefEntry saved = entry.getValue();
                if (!saved.existed) {
                    editor.remove(key);
                } else if (saved.value instanceof String) {
                    editor.putString(key, (String) saved.value);
                } else if (saved.value instanceof Integer) {
                    editor.putInt(key, (Integer) saved.value);
                } else if (saved.value instanceof Long) {
                    editor.putLong(key, (Long) saved.value);
                } else if (saved.value instanceof Boolean) {
                    editor.putBoolean(key, (Boolean) saved.value);
                } else {
                    editor.remove(key);
                }
            }
            editor.commit();
        }
    }

    private SmokeTestSupport() {
    }

    static Context targetContext() {
        return InstrumentationRegistry.getInstrumentation().getTargetContext();
    }

    static boolean waitForConditionOnMain(long timeoutMs, @NonNull MainThreadCheck check) {
        long deadline = SystemClock.uptimeMillis() + timeoutMs;
        while (SystemClock.uptimeMillis() < deadline) {
            final AtomicBoolean ok = new AtomicBoolean(false);
            InstrumentationRegistry.getInstrumentation().runOnMainSync(() -> ok.set(check.evaluate()));
            if (ok.get()) {
                return true;
            }
            SystemClock.sleep(50L);
        }
        final AtomicBoolean finalCheck = new AtomicBoolean(false);
        InstrumentationRegistry.getInstrumentation().runOnMainSync(() -> finalCheck.set(check.evaluate()));
        return finalCheck.get();
    }

    @Nullable
    static <T extends Activity> T waitForResumedActivity(@NonNull Class<T> activityClass, long timeoutMs) {
        long deadline = SystemClock.uptimeMillis() + timeoutMs;
        while (SystemClock.uptimeMillis() < deadline) {
            T found = findResumedActivity(activityClass);
            if (found != null) {
                InstrumentationRegistry.getInstrumentation().waitForIdleSync();
                T rechecked = findResumedActivity(activityClass);
                if (rechecked != null) {
                    return rechecked;
                }
            }
            SystemClock.sleep(50L);
        }
        return findResumedActivity(activityClass);
    }

    @Nullable
    static <T extends Activity> T findResumedActivity(@NonNull Class<T> activityClass) {
        final AtomicReference<T> ref = new AtomicReference<>();
        InstrumentationRegistry.getInstrumentation().runOnMainSync(() -> {
            Collection<Activity> resumed = ActivityLifecycleMonitorRegistry.getInstance()
                    .getActivitiesInStage(Stage.RESUMED);
            for (Activity a : resumed) {
                if (activityClass.isInstance(a) && !a.isFinishing() && !a.isDestroyed()) {
                    ref.set(activityClass.cast(a));
                    break;
                }
            }
        });
        return ref.get();
    }

    static void finishTrackedDualUiActivities() {
        finishTrackedActivities(false);
    }

    static void finishTrackedTestActivities() {
        finishTrackedActivities(true);
    }

    private static void finishTrackedActivities(boolean includeSettings) {
        InstrumentationRegistry.getInstrumentation().runOnMainSync(() -> {
            List<Activity> toFinish = new ArrayList<>();
            for (Stage stage : new Stage[]{
                    Stage.CREATED, Stage.STARTED, Stage.RESUMED, Stage.PAUSED, Stage.STOPPED
            }) {
                Collection<Activity> activities =
                        ActivityLifecycleMonitorRegistry.getInstance().getActivitiesInStage(stage);
                for (Activity a : activities) {
                    if (isTrackedActivity(a, includeSettings)
                            && !a.isFinishing() && !a.isDestroyed()) {
                        toFinish.add(a);
                    }
                }
            }
            for (Activity a : toFinish) {
                a.finish();
            }
        });
        InstrumentationRegistry.getInstrumentation().waitForIdleSync();
    }

    private static boolean isTrackedActivity(@NonNull Activity a, boolean includeSettings) {
        String name = a.getClass().getName();
        if (a instanceof MainActivity
                || "com.auramusic.wiki.classic.coui.CouiMainActivity".equals(name)) {
            return true;
        }
        return includeSettings && (a instanceof SettingsActivity
                || a instanceof AuditSettingsActivity
                || a instanceof CouiAuditSettingsActivity
                || "com.auramusic.wiki.classic.coui.CouiSettingsActivity".equals(name));
    }

    static boolean waitForCondition(long timeoutMs, @NonNull BooleanCheck check) {
        long deadline = SystemClock.uptimeMillis() + timeoutMs;
        while (SystemClock.uptimeMillis() < deadline) {
            if (check.evaluate()) {
                return true;
            }
            SystemClock.sleep(50L);
        }
        return check.evaluate();
    }

    /**
     * Espresso {@link ViewAction} that scrolls an ancestor {@link NestedScrollView} so the target
     * view is visible before assertions or clicks on both portrait phones and wide tablets.
     */
    static ViewAction nestedScrollTo() {
        return new ViewAction() {
            @Override
            public Matcher<View> getConstraints() {
                return Matchers.allOf(
                        ViewMatchers.withEffectiveVisibility(ViewMatchers.Visibility.VISIBLE),
                        ViewMatchers.isDescendantOfA(ViewMatchers.isAssignableFrom(NestedScrollView.class)));
            }

            @Override
            public String getDescription() {
                return "scroll NestedScrollView to make target view visible";
            }

            @Override
            public void perform(UiController uiController, View view) {
                Object parent = view.getParent();
                NestedScrollView scrollView = null;
                while (parent instanceof View) {
                    if (parent instanceof NestedScrollView) {
                        scrollView = (NestedScrollView) parent;
                        break;
                    }
                    parent = ((View) parent).getParent();
                }
                if (scrollView != null) {
                    Rect rect = new Rect();
                    view.getDrawingRect(rect);
                    scrollView.offsetDescendantRectToMyCoords(view, rect);
                    int targetY = Math.max(0, rect.top - scrollView.getHeight() / 3);
                    scrollView.scrollTo(0, targetY);
                    uiController.loopMainThreadUntilIdle();
                }
            }
        };
    }

    static boolean tapCouiNavTab(@NonNull Activity activity, @StringRes int labelRes) {
        final boolean[] useRail = new boolean[1];
        final int[] sizePx = new int[2];
        InstrumentationRegistry.getInstrumentation().runOnMainSync(() -> {
            useRail[0] = WindowLayoutMetrics.useNavigationRail(
                    WindowLayoutMetrics.screenWidthDp(activity),
                    WindowLayoutMetrics.screenHeightDp(activity));
            DisplayMetrics dm = activity.getResources().getDisplayMetrics();
            sizePx[0] = dm.widthPixels;
            sizePx[1] = dm.heightPixels;
        });
        String label = activity.getString(labelRes);
        RectFilter navRegion = bounds -> useRail[0]
                ? bounds.centerX() < sizePx[0] / 3
                : bounds.centerY() > sizePx[1] / 2;
        return tapVisibleAppNodeByLabel(label, navRegion, DEFAULT_TIMEOUT_MS);
    }

    static boolean tapCouiTopBarAction(@NonNull Activity activity, @StringRes int labelRes) {
        final int[] heightPx = new int[1];
        InstrumentationRegistry.getInstrumentation().runOnMainSync(() ->
                heightPx[0] = activity.getResources().getDisplayMetrics().heightPixels);
        String label = activity.getString(labelRes);
        return tapVisibleAppNodeByLabel(label, bounds -> bounds.centerY() < heightPx[0] / 3,
                DEFAULT_TIMEOUT_MS);
    }

    static boolean tapVisibleAppNodeByLabel(@NonNull String label,
                                            @Nullable RectFilter regionFilter,
                                            long timeoutMs) {
        UiAutomation uiAutomation = InstrumentationRegistry.getInstrumentation().getUiAutomation();
        String pkg = targetContext().getPackageName();
        long deadline = SystemClock.uptimeMillis() + timeoutMs;
        while (SystemClock.uptimeMillis() < deadline) {
            AccessibilityNodeInfo target = findClickableAppNode(uiAutomation, pkg, label, regionFilter);
            if (target != null) {
                Rect bounds = new Rect();
                target.getBoundsInScreen(bounds);
                boolean clicked = injectTouchTap(uiAutomation, bounds)
                        || target.performAction(AccessibilityNodeInfo.ACTION_CLICK);
                target.recycle();
                if (clicked) {
                    InstrumentationRegistry.getInstrumentation().waitForIdleSync();
                    return true;
                }
            }
            SystemClock.sleep(50L);
        }
        return false;
    }

    static boolean waitForAnyVisibleAppText(long timeoutMs, @NonNull String... labels) {
        UiAutomation uiAutomation = InstrumentationRegistry.getInstrumentation().getUiAutomation();
        String pkg = targetContext().getPackageName();
        return waitForCondition(timeoutMs, () -> hasAnyVisibleAppText(uiAutomation, pkg, labels));
    }

    static boolean waitForAllVisibleAppTextGone(long timeoutMs, @NonNull String... labels) {
        UiAutomation uiAutomation = InstrumentationRegistry.getInstrumentation().getUiAutomation();
        String pkg = targetContext().getPackageName();
        return waitForCondition(timeoutMs, () -> !hasAnyVisibleAppText(uiAutomation, pkg, labels));
    }

    private static boolean hasAnyVisibleAppText(@NonNull UiAutomation uiAutomation,
                                                @NonNull String pkg,
                                                @NonNull String... labels) {
        for (AccessibilityNodeInfo root : collectAppWindowRoots(uiAutomation, pkg)) {
            boolean found = containsAnyVisibleLabel(root, labels);
            root.recycle();
            if (found) {
                return true;
            }
        }
        return false;
    }

    @Nullable
    private static AccessibilityNodeInfo findClickableAppNode(@NonNull UiAutomation uiAutomation,
                                                              @NonNull String pkg,
                                                              @NonNull String label,
                                                              @Nullable RectFilter regionFilter) {
        for (AccessibilityNodeInfo root : collectAppWindowRoots(uiAutomation, pkg)) {
            AccessibilityNodeInfo found = findClickableNodeInTree(root, label, regionFilter);
            root.recycle();
            if (found != null) {
                return found;
            }
        }
        return null;
    }

    @NonNull
    private static List<AccessibilityNodeInfo> collectAppWindowRoots(@NonNull UiAutomation uiAutomation,
                                                                     @NonNull String pkg) {
        List<AccessibilityNodeInfo> roots = new ArrayList<>();
        List<AccessibilityWindowInfo> windows = uiAutomation.getWindows();
        if (windows != null) {
            for (AccessibilityWindowInfo win : windows) {
                AccessibilityNodeInfo root = win.getRoot();
                if (root != null) {
                    CharSequence rootPkg = root.getPackageName();
                    if (rootPkg == null || pkg.equals(rootPkg.toString())) {
                        roots.add(root);
                    } else {
                        root.recycle();
                    }
                }
            }
        }
        if (roots.isEmpty()) {
            AccessibilityNodeInfo activeRoot = uiAutomation.getRootInActiveWindow();
            if (activeRoot != null) {
                CharSequence rootPkg = activeRoot.getPackageName();
                if (rootPkg == null || pkg.equals(rootPkg.toString())) {
                    roots.add(activeRoot);
                } else {
                    activeRoot.recycle();
                }
            }
        }
        return roots;
    }

    private static boolean containsAnyVisibleLabel(@NonNull AccessibilityNodeInfo node,
                                                   @NonNull String... labels) {
        if (node.isVisibleToUser()) {
            for (String label : labels) {
                if (nodeMatchesLabel(node, label)) {
                    return true;
                }
            }
        }
        int childCount = node.getChildCount();
        for (int i = 0; i < childCount; i++) {
            AccessibilityNodeInfo child = node.getChild(i);
            if (child != null) {
                boolean found = containsAnyVisibleLabel(child, labels);
                child.recycle();
                if (found) {
                    return true;
                }
            }
        }
        return false;
    }

    @Nullable
    private static AccessibilityNodeInfo findClickableNodeInTree(@NonNull AccessibilityNodeInfo node,
                                                                 @NonNull String label,
                                                                 @Nullable RectFilter regionFilter) {
        if (node.isVisibleToUser() && nodeMatchesLabel(node, label)) {
            AccessibilityNodeInfo clickable = findClickableAncestorCopy(node);
            if (clickable != null) {
                Rect bounds = new Rect();
                clickable.getBoundsInScreen(bounds);
                if (clickable.isVisibleToUser() && clickable.isEnabled()
                        && bounds.width() > 0 && bounds.height() > 0
                        && (regionFilter == null || regionFilter.matches(bounds))) {
                    return clickable;
                }
                clickable.recycle();
            }
        }
        int childCount = node.getChildCount();
        for (int i = 0; i < childCount; i++) {
            AccessibilityNodeInfo child = node.getChild(i);
            if (child != null) {
                AccessibilityNodeInfo found = findClickableNodeInTree(child, label, regionFilter);
                child.recycle();
                if (found != null) {
                    return found;
                }
            }
        }
        return null;
    }

    private static boolean nodeMatchesLabel(@NonNull AccessibilityNodeInfo node,
                                            @NonNull String label) {
        CharSequence text = node.getText();
        if (text != null && label.equals(text.toString().trim())) {
            return true;
        }
        CharSequence desc = node.getContentDescription();
        return desc != null && label.equals(desc.toString().trim());
    }

    @Nullable
    private static AccessibilityNodeInfo findClickableAncestorCopy(@NonNull AccessibilityNodeInfo node) {
        if (isNodeClickable(node)) {
            return AccessibilityNodeInfo.obtain(node);
        }
        AccessibilityNodeInfo current = node.getParent();
        for (int depth = 0; current != null && depth < 8; depth++) {
            if (isNodeClickable(current)) {
                return current;
            }
            AccessibilityNodeInfo next = current.getParent();
            current.recycle();
            current = next;
        }
        if (current != null) {
            current.recycle();
        }
        return null;
    }

    private static boolean isNodeClickable(@NonNull AccessibilityNodeInfo node) {
        if (node.isClickable()) {
            return true;
        }
        for (AccessibilityNodeInfo.AccessibilityAction action : node.getActionList()) {
            if (action.getId() == AccessibilityNodeInfo.ACTION_CLICK) {
                return true;
            }
        }
        return false;
    }

    private static boolean injectTouchTap(@NonNull UiAutomation uiAutomation,
                                          @NonNull Rect bounds) {
        long downTime = SystemClock.uptimeMillis();
        MotionEvent down = MotionEvent.obtain(
                downTime, downTime, MotionEvent.ACTION_DOWN,
                bounds.centerX(), bounds.centerY(), 0);
        down.setSource(InputDevice.SOURCE_TOUCHSCREEN);
        boolean downOk = uiAutomation.injectInputEvent(down, true);
        down.recycle();
        if (!downOk) {
            return false;
        }
        SystemClock.sleep(40L);
        MotionEvent up = MotionEvent.obtain(
                downTime, SystemClock.uptimeMillis(), MotionEvent.ACTION_UP,
                bounds.centerX(), bounds.centerY(), 0);
        up.setSource(InputDevice.SOURCE_TOUCHSCREEN);
        boolean upOk = uiAutomation.injectInputEvent(up, true);
        up.recycle();
        return upOk;
    }

    @Nullable
    static AbstractComposeView findAttachedComposeRoot(@NonNull Activity activity) {
        View content = activity.findViewById(android.R.id.content);
        return findComposeView(content);
    }

    @Nullable
    private static AbstractComposeView findComposeView(@Nullable View root) {
        if (root == null) {
            return null;
        }
        if (root instanceof AbstractComposeView) {
            return (AbstractComposeView) root;
        }
        if (root instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) root;
            for (int i = 0; i < group.getChildCount(); i++) {
                AbstractComposeView found = findComposeView(group.getChildAt(i));
                if (found != null) {
                    return found;
                }
            }
        }
        return null;
    }

    static int activeClassicNavId(@NonNull Activity activity) {
        boolean useRail = WindowLayoutMetrics.useNavigationRail(
                WindowLayoutMetrics.screenWidthDp(activity),
                WindowLayoutMetrics.screenHeightDp(activity));
        return useRail ? R.id.nav_rail : R.id.bottom_nav;
    }

    @Nullable
    static CharSequence toolbarTitle(@NonNull Activity activity) {
        Toolbar toolbar = activity.findViewById(R.id.toolbar);
        return toolbar == null ? null : toolbar.getTitle();
    }
}
