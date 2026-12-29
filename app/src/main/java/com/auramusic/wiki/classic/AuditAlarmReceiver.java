package com.auramusic.wiki.classic;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.concurrent.atomic.AtomicBoolean;

/**
 * 离线审核提醒的闹钟调度器（需求 3）。
 *
 * <p><b>为什么需要它</b>：{@link AuditPollingService} 是前台服务，只在应用进程存活、
 * 且系统未回收服务时才轮询。一旦进程被系统杀掉、或用户在最近任务里划掉应用
 * （非「强行停止」），服务即消失，此时<b>收不到任何通知</b>。
 *
 * <p>本接收器通过 {@link AlarmManager} 注册一个「一次性的、允许在 Doze 下唤醒」的闹钟，
 * 触发后立即续订下一次，并在后台线程完成一轮检查：
 * <ul>
 *   <li>进程已退出 → 系统重新拉起本应用的进程来投递广播，检查照常执行；</li>
 *   <li>设备重启 / 应用被覆盖安装 → 由 {@code BOOT_COMPLETED} / {@code MY_PACKAGE_REPLACED} 续订；</li>
 *   <li>处于 Doze / 空闲 → 使用 {@code setAndAllowWhileIdle}，仍保证被唤醒（时点可能略有偏移）。</li>
 * </ul>
 *
 * <p><b>能力边界</b>：用户「强行停止」（设置里强制停止 / 部分 ROM 的划掉清理）后，
 * Android 会冻结该应用的全部闹钟与广播，直到用户再次手动打开应用——这是系统级限制，
 * 任何本地方案都无法绕过；真正不受此限制的只有服务端推送（FCM / 厂商通道）。
 */
public class AuditAlarmReceiver extends BroadcastReceiver {

    private static final String TAG = "AuditAlarm";

    /** 自定义闹钟触发动作 */
    static final String ACTION_TICK = "com.auramusic.wiki.classic.action.AUDIT_TICK";

    private static final int REQUEST_CODE = 4211;
    /** 留足安全余量，在系统 ~10s 广播 ANR 窗口前提前释放 goAsync PendingResult。 */
    static final long GO_ASYNC_SAFETY_TIMEOUT_MS = 8_000L;
    /** 防止重叠闹钟 tick 堆积多个并发检查线程。 */
    private static final AtomicBoolean ALARM_POLL_IN_FLIGHT = new AtomicBoolean(false);
    /** 当前进程已知的最近一次排定闹钟触发点与周期，防止 onResume / Job 反复把快到期的闹钟往后推迟。 */
    private static volatile long scheduledDueElapsed;
    private static volatile int scheduledIntervalMinutes;

    interface TimeoutScheduler {
        @Nullable
        Runnable postDelayed(@NonNull Runnable task, long delayMs);
    }

    interface WorkExecutor {
        void execute(@NonNull Runnable work);
    }

    /** 保证 {@code PendingResult.finish()} 至多执行一次，避免超时看门狗与工作线程并发重复 finish。 */
    static final class PendingResultGuard {
        @Nullable
        private final Runnable finishAction;
        private final AtomicBoolean finished = new AtomicBoolean(false);

        PendingResultGuard(@Nullable Runnable finishAction) {
            this.finishAction = finishAction;
        }

        boolean finishOnce() {
            if (finished.compareAndSet(false, true)) {
                if (finishAction != null) {
                    try {
                        finishAction.run();
                    } catch (Throwable ignored) {
                    }
                }
                return true;
            }
            return false;
        }

        boolean isFinished() {
            return finished.get();
        }
    }

    /**
     * 有界异步检查调度器（纯 Java 入口供单测直接验证）：
     * <ul>
     *   <li>若已有在途检查（{@code inFlight == true}），立即释放当前 {@code finishPending} 并跳过重复派发；</li>
     *   <li>否则挂接 {@code safetyTimeoutMs} 看门狗兜底释放 {@code PendingResult}，
     *       工作线程完成后取消看门狗、至多 finish 一次并释放 {@code inFlight}。</li>
     * </ul>
     */
    static boolean dispatchBoundedPoll(@NonNull AtomicBoolean inFlight,
                                       @Nullable Runnable finishPending,
                                       @Nullable Runnable onSafetyTimeout,
                                       @NonNull TimeoutScheduler scheduler,
                                       long safetyTimeoutMs,
                                       @NonNull WorkExecutor executor,
                                       @NonNull Runnable work) {
        final PendingResultGuard guard = new PendingResultGuard(finishPending);
        if (!inFlight.compareAndSet(false, true)) {
            guard.finishOnce();
            return false;
        }
        final Runnable timeoutTask = () -> {
            if (guard.finishOnce() && onSafetyTimeout != null) {
                try {
                    onSafetyTimeout.run();
                } catch (Throwable ignored) {
                }
            }
        };
        final Runnable cancelTimeout = scheduler.postDelayed(timeoutTask, Math.max(0L, safetyTimeoutMs));
        try {
            executor.execute(() -> {
                try {
                    work.run();
                } finally {
                    if (cancelTimeout != null) {
                        try {
                            cancelTimeout.run();
                        } catch (Throwable ignored) {
                        }
                    }
                    guard.finishOnce();
                    inFlight.set(false);
                }
            });
            return true;
        } catch (Throwable t) {
            if (cancelTimeout != null) {
                try {
                    cancelTimeout.run();
                } catch (Throwable ignored) {
                }
            }
            guard.finishOnce();
            inFlight.set(false);
            return false;
        }
    }

    interface ScheduleBackend {
        boolean isEnabled();
        boolean hasCredential();
        int intervalMinutes();
        long elapsedRealtime();
        default boolean canScheduleExact() {
            return false;
        }
        default void scheduleExactAlarm(long triggerAtElapsed) {
            scheduleBestEffortAlarm(triggerAtElapsed);
        }
        void scheduleBestEffortAlarm(long triggerAtElapsed);
        void cancelAlarm();
        void schedulePersistedJob();
        void cancelPersistedJob();
        boolean ranRecently(long windowMs);
        void runCheck(String source);
    }

    enum ScheduleOutcome {
        SCHEDULED_EXACT,
        SCHEDULED_BEST_EFFORT,
        SKIPPED_DUPLICATE,
        CANCELLED_DISABLED_OR_LOGGED_OUT
    }

    enum RestrictionHint {
        NOTIFICATION_DISABLED,
        EXACT_ALARM_MISSING,
        BATTERY_RESTRICTED,
        NORMAL_BEST_EFFORT
    }

    static RestrictionHint evaluateRestrictionHint(boolean notificationsEnabled,
                                                   boolean batteryOptimizationIgnored) {
        return evaluateRestrictionHint(notificationsEnabled, batteryOptimizationIgnored, true);
    }

    static RestrictionHint evaluateRestrictionHint(boolean notificationsEnabled,
                                                   boolean batteryOptimizationIgnored,
                                                   boolean exactAlarmAllowed) {
        if (!notificationsEnabled) {
            return RestrictionHint.NOTIFICATION_DISABLED;
        }
        if (!exactAlarmAllowed) {
            return RestrictionHint.EXACT_ALARM_MISSING;
        }
        if (!batteryOptimizationIgnored) {
            return RestrictionHint.BATTERY_RESTRICTED;
        }
        return RestrictionHint.NORMAL_BEST_EFFORT;
    }

    /** 判断进程内精确闹钟权限是否与已记录调度模式漂移（含授权升级与撤权降级）。 */
    static boolean shouldResyncExactAlarmMode(boolean exactAllowed,
                                              boolean recordedLastExact,
                                              boolean backgroundEnabled,
                                              boolean hasCookie) {
        return backgroundEnabled && hasCookie && exactAllowed != recordedLastExact;
    }

    static void schedule(Context context) {
        schedule(context, false);
    }

    static void schedule(Context context, boolean force) {
        if (!WikiPrefs.backgroundAuditEnabled(context) || !WikiPrefs.hasCookie(context)) {
            cancel(context);
            return;
        }
        AlarmManager am = (AlarmManager) context.getSystemService(Context.ALARM_SERVICE);
        if (am == null) {
            return;
        }
        int intervalMinutes = WikiPrefs.pollingIntervalMinutes(context);
        long nowElapsed = SystemClock.elapsedRealtime();
        if (!force
                && scheduledIntervalMinutes == intervalMinutes
                && scheduledDueElapsed > nowElapsed + 5_000L) {
            return;
        }
        long triggerAtElapsed = nowElapsed + intervalMinutes * 60_000L;
        PendingIntent pi = pendingIntent(context);
        try {
            if (canUseExactAlarm(am)) {
                try {
                    am.setExactAndAllowWhileIdle(
                            AlarmManager.ELAPSED_REALTIME_WAKEUP, triggerAtElapsed, pi);
                    scheduledDueElapsed = triggerAtElapsed;
                    scheduledIntervalMinutes = intervalMinutes;
                    WikiPrefs.setLastAlarmExact(context, true);
                    Log.i(TAG, "已排定精确离线检查，目标间隔=" + intervalMinutes + " 分钟");
                    return;
                } catch (SecurityException se) {
                    Log.w(TAG, "精确闹钟被系统拒绝，回退尽力而为调度", se);
                }
            }
            am.setAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP, triggerAtElapsed, pi);
            scheduledDueElapsed = triggerAtElapsed;
            scheduledIntervalMinutes = intervalMinutes;
            WikiPrefs.setLastAlarmExact(context, false);
            Log.i(TAG, "已排定尽力而为离线检查，目标间隔=" + intervalMinutes + " 分钟");
        } catch (Exception e) {
            Log.w(TAG, "排定离线检查失败", e);
        }
    }

    private static boolean canUseExactAlarm(AlarmManager am) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) {
            return true;
        }
        try {
            return am.canScheduleExactAlarms();
        } catch (Throwable ignored) {
            return false;
        }
    }

    static final class Coordinator {
        long scheduledDueElapsed;
        int scheduledIntervalMinutes;

        ScheduleOutcome schedule(ScheduleBackend backend, boolean force) {
            if (!backend.isEnabled() || !backend.hasCredential()) {
                cancel(backend);
                return ScheduleOutcome.CANCELLED_DISABLED_OR_LOGGED_OUT;
            }
            int interval = Math.max(WikiPrefs.MIN_INTERVAL_MINUTES,
                    Math.min(WikiPrefs.MAX_INTERVAL_MINUTES, backend.intervalMinutes()));
            long now = backend.elapsedRealtime();
            if (!force
                    && scheduledIntervalMinutes == interval
                    && scheduledDueElapsed > now + 5_000L) {
                return ScheduleOutcome.SKIPPED_DUPLICATE;
            }
            long due = now + interval * 60_000L;
            scheduledDueElapsed = due;
            scheduledIntervalMinutes = interval;
            if (backend.canScheduleExact()) {
                try {
                    backend.scheduleExactAlarm(due);
                    return ScheduleOutcome.SCHEDULED_EXACT;
                } catch (SecurityException ignored) {
                    // 回退尽力而为
                }
            }
            backend.scheduleBestEffortAlarm(due);
            return ScheduleOutcome.SCHEDULED_BEST_EFFORT;
        }

        void cancel(ScheduleBackend backend) {
            scheduledDueElapsed = 0L;
            scheduledIntervalMinutes = 0;
            backend.cancelAlarm();
            backend.cancelPersistedJob();
        }

        boolean handleBroadcast(ScheduleBackend backend, String action) {
            if (Intent.ACTION_BOOT_COMPLETED.equals(action)
                    || Intent.ACTION_MY_PACKAGE_REPLACED.equals(action)
                    || AlarmManager.ACTION_SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED.equals(action)) {
                ScheduleOutcome out = schedule(backend, true);
                if (out == ScheduleOutcome.SCHEDULED_EXACT
                        || out == ScheduleOutcome.SCHEDULED_BEST_EFFORT) {
                    backend.schedulePersistedJob();
                }
                return false;
            }
            if (!ACTION_TICK.equals(action)) {
                return false;
            }
            ScheduleOutcome next = schedule(backend, true);
            if (next == ScheduleOutcome.CANCELLED_DISABLED_OR_LOGGED_OUT) {
                return false;
            }
            if (backend.ranRecently(AuditPollingService.CHECK_THROTTLE_MS)) {
                return false;
            }
            backend.runCheck("离线调度");
            return true;
        }
    }

    /** 取消已排定的离线检查（关闭后台提醒 / 退出登录 / 凭据失效时调用） */
    static void cancel(Context context) {
        scheduledDueElapsed = 0L;
        scheduledIntervalMinutes = 0;
        AlarmManager am = (AlarmManager) context.getSystemService(Context.ALARM_SERVICE);
        if (am == null) {
            return;
        }
        try {
            am.cancel(pendingIntent(context));
            Log.d(TAG, "已取消离线检查闹钟");
        } catch (Exception e) {
            Log.w(TAG, "取消离线检查闹钟失败", e);
        }
    }

    private static PendingIntent pendingIntent(Context context) {
        Intent intent = new Intent(context, AuditAlarmReceiver.class);
        intent.setAction(ACTION_TICK);
        int flags = PendingIntent.FLAG_UPDATE_CURRENT;
        if (Build.VERSION.SDK_INT >= 23) {
            flags |= PendingIntent.FLAG_IMMUTABLE;
        }
        return PendingIntent.getBroadcast(context, REQUEST_CODE, intent, flags);
    }

    @Override
    public void onReceive(Context context, Intent intent) {
        String action = intent == null ? null : intent.getAction();
        Context app = context.getApplicationContext();

        if (Intent.ACTION_BOOT_COMPLETED.equals(action)
                || Intent.ACTION_MY_PACKAGE_REPLACED.equals(action)
                || AlarmManager.ACTION_SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED.equals(action)) {
            if (!WikiPrefs.backgroundAuditEnabled(app) || !WikiPrefs.hasCookie(app)) {
                cancel(app);
                KeepAliveScheduler.cancel(app);
                return;
            }
            schedule(app, true);
            KeepAliveScheduler.schedule(app);
            return;
        }
        // 本接收器为 exported=true（BOOT_COMPLETED 需要），故只认自家闹钟动作，
        // 其余外部广播（即使以显式 Intent 投递）一律忽略，避免被第三方触发无谓的网络检查。
        if (!ACTION_TICK.equals(action)) {
            Log.d(TAG, "忽略非闹钟广播 action=" + action);
            return;
        }

        if (!WikiPrefs.backgroundAuditEnabled(app) || !WikiPrefs.hasCookie(app)) {
            cancel(app);
            KeepAliveScheduler.cancel(app);
            return;
        }
        schedule(app, true);

        if (AuditPollingService.ranRecently(AuditPollingService.CHECK_THROTTLE_MS)) {
            Log.d(TAG, "刚完成一轮审核检查，本次闹钟跳过重复请求");
            return;
        }

        if (ALARM_POLL_IN_FLIGHT.get()) {
            Log.d(TAG, "上一轮离线检查尚在执行中，跳过重叠闹钟触发");
            return;
        }

        final PendingResult pending = goAsync();
        final Handler mainHandler = new Handler(Looper.getMainLooper());
        final Http.CancelToken cancelToken = new Http.CancelToken();
        boolean dispatched = dispatchBoundedPoll(
                ALARM_POLL_IN_FLIGHT,
                () -> {
                    if (pending != null) {
                        try {
                            pending.finish();
                        } catch (Exception ignored) {
                        }
                    }
                },
                () -> {
                    cancelToken.cancel();
                    Log.w(TAG, "离线检查超过 " + GO_ASYNC_SAFETY_TIMEOUT_MS
                            + "ms，提前释放 goAsync PendingResult 并取消在途请求以防广播 ANR");
                },
                (task, delayMs) -> {
                    mainHandler.postDelayed(task, delayMs);
                    return () -> mainHandler.removeCallbacks(task);
                },
                GO_ASYNC_SAFETY_TIMEOUT_MS,
                work -> new Thread(work, "wiki-audit-alarm").start(),
                () -> {
                    android.os.PowerManager.WakeLock wl = null;
                    try {
                        wl = AuditPollingService.acquireShortWakeLock(
                                app, "TuneWikite:AuditAlarm", 45_000L);
                        AuditPollingService.runOnce(app, "离线调度", cancelToken);
                    } catch (Throwable e) {
                        // 后台检查的任何异常都不得让进程崩溃
                        Log.w(TAG, "离线检查执行失败", e);
                    } finally {
                        AuditPollingService.releaseWakeLock(wl);
                    }
                });
        if (!dispatched) {
            Log.d(TAG, "离线检查未派发（并发跳过或线程启动失败）");
        }
    }
}
