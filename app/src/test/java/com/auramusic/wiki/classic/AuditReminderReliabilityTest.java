package com.auramusic.wiki.classic;

import android.content.Intent;

import org.junit.Test;

import java.io.IOException;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

/**
 * Phase 3 (F-07 / D4) 后台审核提醒尽力而为调度与可靠性专项单元测试。
 *
 * <p>覆盖 8 类场景：普通调度、延迟执行、任务被取消、重复触发、应用重启恢复、
 * 关闭提醒停止、通知权限拒绝提示、后台限制下的恢复提示。
 */
public class AuditReminderReliabilityTest {

    private static final class FakeScheduleBackend implements AuditAlarmReceiver.ScheduleBackend {
        boolean enabled = true;
        boolean hasCred = true;
        int interval = 20;
        long now = 100_000L;
        boolean recentlyRan = false;

        boolean exactAllowed = false;
        boolean throwSecurityOnExact = false;
        int scheduleExactCount;
        int scheduleAlarmCount;
        @Override public boolean canScheduleExact() { return exactAllowed; }
        @Override public void scheduleExactAlarm(long t) {
            if (throwSecurityOnExact) throw new SecurityException("revoked");
            scheduleExactCount++; lastScheduledDue = t;
        }
        long lastScheduledDue;
        int cancelAlarmCount;
        int scheduleJobCount;
        int cancelJobCount;
        int runCheckCount;
        String lastRunSource;

        @Override
        public boolean isEnabled() {
            return enabled;
        }

        @Override
        public boolean hasCredential() {
            return hasCred;
        }

        @Override
        public int intervalMinutes() {
            return interval;
        }

        @Override
        public long elapsedRealtime() {
            return now;
        }

        @Override
        public void scheduleBestEffortAlarm(long triggerAtElapsed) {
            scheduleAlarmCount++;
            lastScheduledDue = triggerAtElapsed;
        }

        @Override
        public void cancelAlarm() {
            cancelAlarmCount++;
        }

        @Override
        public void schedulePersistedJob() {
            scheduleJobCount++;
        }

        @Override
        public void cancelPersistedJob() {
            cancelJobCount++;
        }

        @Override
        public boolean ranRecently(long windowMs) {
            return recentlyRan;
        }

        @Override
        public void runCheck(String source) {
            runCheckCount++;
            lastRunSource = source;
        }
    }

    @Test
    public void normalScheduling_schedulesBestEffortAlarmWithoutExactAlarm() {
        FakeScheduleBackend b = new FakeScheduleBackend();
        AuditAlarmReceiver.Coordinator c = new AuditAlarmReceiver.Coordinator();

        AuditAlarmReceiver.ScheduleOutcome out = c.schedule(b, false);
        assertEquals(AuditAlarmReceiver.ScheduleOutcome.SCHEDULED_BEST_EFFORT, out);
        assertEquals(1, b.scheduleAlarmCount);
        assertEquals(b.now + 20 * 60_000L, b.lastScheduledDue);
    }

    @Test
    public void duplicateScheduleAndThrottledTick_areDeduplicated() {
        FakeScheduleBackend b = new FakeScheduleBackend();
        AuditAlarmReceiver.Coordinator c = new AuditAlarmReceiver.Coordinator();

        assertEquals(AuditAlarmReceiver.ScheduleOutcome.SCHEDULED_BEST_EFFORT, c.schedule(b, false));
        // 同周期尚未到期再次调用，不重复推迟
        b.now += 60_000L;
        assertEquals(AuditAlarmReceiver.ScheduleOutcome.SKIPPED_DUPLICATE, c.schedule(b, false));
        assertEquals(1, b.scheduleAlarmCount);

        // 短时间内重复收到 TICK：续订下一轮但不重复发起网络检查
        b.recentlyRan = true;
        assertFalse(c.handleBroadcast(b, AuditAlarmReceiver.ACTION_TICK));
        assertEquals(0, b.runCheckCount);
        assertEquals(2, b.scheduleAlarmCount);
    }

    @Test
    public void delayedExecution_reschedulesCleanlyFromCurrentTimeAndRunsCheck() {
        FakeScheduleBackend b = new FakeScheduleBackend();
        AuditAlarmReceiver.Coordinator c = new AuditAlarmReceiver.Coordinator();

        c.schedule(b, false);
        // 模拟 ColorOS 省电延迟 45 分钟后才唤醒
        b.now += 45 * 60_000L;
        boolean ran = c.handleBroadcast(b, AuditAlarmReceiver.ACTION_TICK);

        assertTrue(ran);
        assertEquals(1, b.runCheckCount);
        assertEquals("离线调度", b.lastRunSource);
        assertEquals(b.now + 20 * 60_000L, b.lastScheduledDue);
    }

    @Test
    public void cancelAndDisableReminder_stopsAllSchedulesAndBlocksTick() {
        FakeScheduleBackend b = new FakeScheduleBackend();
        AuditAlarmReceiver.Coordinator c = new AuditAlarmReceiver.Coordinator();

        c.schedule(b, false);
        c.cancel(b);
        assertEquals(1, b.cancelAlarmCount);
        assertEquals(1, b.cancelJobCount);
        assertEquals(0L, c.scheduledDueElapsed);

        // 用户关闭后台提醒后，哪怕收到迟到广播也不执行且再次确保取消
        b.enabled = false;
        assertFalse(c.handleBroadcast(b, AuditAlarmReceiver.ACTION_TICK));
        assertEquals(0, b.runCheckCount);
        assertEquals(2, b.cancelAlarmCount);
        assertEquals(2, b.cancelJobCount);
    }

    @Test
    public void rebootAndPackageReplaced_restoresAlarmAndPersistedJob() {
        FakeScheduleBackend b = new FakeScheduleBackend();
        AuditAlarmReceiver.Coordinator c = new AuditAlarmReceiver.Coordinator();

        assertFalse(c.handleBroadcast(b, Intent.ACTION_BOOT_COMPLETED));
        assertEquals(1, b.scheduleAlarmCount);
        assertEquals(1, b.scheduleJobCount);

        b.now += 10_000L;
        assertFalse(c.handleBroadcast(b, Intent.ACTION_MY_PACKAGE_REPLACED));
        assertEquals(2, b.scheduleAlarmCount);
        assertEquals(2, b.scheduleJobCount);

        // 已关闭提醒时开机不误重启调度
        b.enabled = false;
        assertFalse(c.handleBroadcast(b, Intent.ACTION_BOOT_COMPLETED));
        assertEquals(1, b.cancelAlarmCount);
        assertEquals(1, b.cancelJobCount);
    }

    @Test
    public void notificationDeniedAndBatteryRestriction_produceClearOptionalHints() {
        assertEquals(
                AuditAlarmReceiver.RestrictionHint.NOTIFICATION_DISABLED,
                AuditAlarmReceiver.evaluateRestrictionHint(false, true));
        assertEquals(
                AuditAlarmReceiver.RestrictionHint.NOTIFICATION_DISABLED,
                AuditAlarmReceiver.evaluateRestrictionHint(false, false));
        assertEquals(
                AuditAlarmReceiver.RestrictionHint.BATTERY_RESTRICTED,
                AuditAlarmReceiver.evaluateRestrictionHint(true, false));
        assertEquals(
                AuditAlarmReceiver.RestrictionHint.NORMAL_BEST_EFFORT,
                AuditAlarmReceiver.evaluateRestrictionHint(true, true));
        assertEquals(
                AuditAlarmReceiver.RestrictionHint.EXACT_ALARM_MISSING,
                AuditAlarmReceiver.evaluateRestrictionHint(true, true, false));
        assertEquals(
                AuditAlarmReceiver.RestrictionHint.NORMAL_BEST_EFFORT,
                AuditAlarmReceiver.evaluateRestrictionHint(true, true, true));
    }

    @Test
    public void exactAlarmWhenGranted_andGracefulFallbackWhenRevoked() {
        FakeScheduleBackend b = new FakeScheduleBackend();
        b.exactAllowed = true;
        AuditAlarmReceiver.Coordinator c = new AuditAlarmReceiver.Coordinator();
        assertEquals(AuditAlarmReceiver.ScheduleOutcome.SCHEDULED_EXACT, c.schedule(b, false));
        assertEquals(1, b.scheduleExactCount);
        b.throwSecurityOnExact = true;
        assertEquals(AuditAlarmReceiver.ScheduleOutcome.SCHEDULED_BEST_EFFORT, c.schedule(b, true));
        assertEquals(1, b.scheduleAlarmCount);
        b.throwSecurityOnExact = false;
        assertFalse(c.handleBroadcast(b, android.app.AlarmManager.ACTION_SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED));
        assertEquals(2, b.scheduleExactCount);
        assertEquals(1, b.scheduleJobCount);
    }

    @Test
    public void goAsyncBoundedDispatch_fastPollFinishesOnceAndCancelsWatchdog() {
        AtomicBoolean inFlight = new AtomicBoolean(false);
        AtomicInteger finishCount = new AtomicInteger(0);
        AtomicInteger timeoutLogCount = new AtomicInteger(0);
        AtomicInteger cancelCount = new AtomicInteger(0);
        AtomicReference<Runnable> scheduledTimeout = new AtomicReference<>();

        boolean dispatched = AuditAlarmReceiver.dispatchBoundedPoll(
                inFlight,
                finishCount::incrementAndGet,
                timeoutLogCount::incrementAndGet,
                (task, delayMs) -> {
                    assertEquals(AuditAlarmReceiver.GO_ASYNC_SAFETY_TIMEOUT_MS, delayMs);
                    scheduledTimeout.set(task);
                    return cancelCount::incrementAndGet;
                },
                AuditAlarmReceiver.GO_ASYNC_SAFETY_TIMEOUT_MS,
                Runnable::run,
                () -> assertTrue(inFlight.get()));

        assertTrue(dispatched);
        assertEquals(1, finishCount.get());
        assertEquals(1, cancelCount.get());
        assertEquals(0, timeoutLogCount.get());
        assertFalse(inFlight.get());

        // 模拟竞态：看门狗即使已入队仍执行，不得重复 finish
        scheduledTimeout.get().run();
        assertEquals(1, finishCount.get());
        assertEquals(0, timeoutLogCount.get());
    }

    @Test
    public void goAsyncBoundedDispatch_slowPollReleasesAtSafetyTimeoutAndDeduplicatesOverlap() throws Exception {
        AtomicBoolean inFlight = new AtomicBoolean(false);
        AtomicInteger finishCount = new AtomicInteger(0);
        AtomicInteger timeoutLogCount = new AtomicInteger(0);
        AtomicReference<Runnable> scheduledTimeout = new AtomicReference<>();
        CountDownLatch workStarted = new CountDownLatch(1);
        CountDownLatch allowWorkFinish = new CountDownLatch(1);
        CountDownLatch workExited = new CountDownLatch(1);

        boolean first = AuditAlarmReceiver.dispatchBoundedPoll(
                inFlight,
                finishCount::incrementAndGet,
                timeoutLogCount::incrementAndGet,
                (task, delayMs) -> {
                    scheduledTimeout.set(task);
                    return () -> {
                    };
                },
                AuditAlarmReceiver.GO_ASYNC_SAFETY_TIMEOUT_MS,
                work -> new Thread(() -> {
                    try {
                        work.run();
                    } finally {
                        workExited.countDown();
                    }
                }, "test-slow-poll").start(),
                () -> {
                    workStarted.countDown();
                    try {
                        assertTrue(allowWorkFinish.await(5, TimeUnit.SECONDS));
                    } catch (InterruptedException ignored) {
                    }
                });

        assertTrue(first);
        assertTrue(workStarted.await(5, TimeUnit.SECONDS));
        assertTrue(inFlight.get());

        // 看门狗在 8s 触发：立即释放 PendingResult，但仍在运行的工作线程保持 inFlight=true
        scheduledTimeout.get().run();
        assertEquals(1, finishCount.get());
        assertEquals(1, timeoutLogCount.get());
        assertTrue(inFlight.get());

        // 重叠的第二个闹钟 tick 必须跳过派发，且立即释放其自身 PendingResult
        AtomicInteger overlapFinishCount = new AtomicInteger(0);
        AtomicInteger overlapWorkCount = new AtomicInteger(0);
        boolean second = AuditAlarmReceiver.dispatchBoundedPoll(
                inFlight,
                overlapFinishCount::incrementAndGet,
                null,
                (task, delayMs) -> () -> {
                },
                AuditAlarmReceiver.GO_ASYNC_SAFETY_TIMEOUT_MS,
                Runnable::run,
                overlapWorkCount::incrementAndGet);
        assertFalse(second);
        assertEquals(1, overlapFinishCount.get());
        assertEquals(0, overlapWorkCount.get());

        // 慢请求最终完成：不得重复 finish，且释放 inFlight 以允许后续闹钟
        allowWorkFinish.countDown();
        assertTrue(workExited.await(5, TimeUnit.SECONDS));
        assertEquals(1, finishCount.get());
        assertFalse(inFlight.get());
    }

    @Test
    public void goAsyncBoundedDispatch_executorFailureCleansUpInFlightAndFinishes() {
        AtomicBoolean inFlight = new AtomicBoolean(false);
        AtomicInteger finishCount = new AtomicInteger(0);
        AtomicInteger cancelCount = new AtomicInteger(0);

        boolean dispatched = AuditAlarmReceiver.dispatchBoundedPoll(
                inFlight,
                finishCount::incrementAndGet,
                null,
                (task, delayMs) -> cancelCount::incrementAndGet,
                AuditAlarmReceiver.GO_ASYNC_SAFETY_TIMEOUT_MS,
                work -> {
                    throw new OutOfMemoryError("thread limit");
                },
                () -> {
                });

        assertFalse(dispatched);
        assertEquals(1, finishCount.get());
        assertEquals(1, cancelCount.get());
        assertFalse(inFlight.get());
    }

    @Test
    public void goAsyncBoundedDispatch_cancelsTokenOnSafetyTimeoutAndSkipsCancelOnFastCompletion() throws Exception {
        // 1) 快速完成路径：CancelToken 不得被取消，即使看门狗回调随后误触发也不得取消
        AtomicBoolean fastInFlight = new AtomicBoolean(false);
        Http.CancelToken fastToken = new Http.CancelToken();
        AtomicReference<Runnable> fastTimeout = new AtomicReference<>();
        boolean fastDispatched = AuditAlarmReceiver.dispatchBoundedPoll(
                fastInFlight,
                () -> {
                },
                fastToken::cancel,
                (task, delayMs) -> {
                    fastTimeout.set(task);
                    return () -> {
                    };
                },
                AuditAlarmReceiver.GO_ASYNC_SAFETY_TIMEOUT_MS,
                Runnable::run,
                () -> assertFalse(fastToken.isCancelled()));
        assertTrue(fastDispatched);
        assertFalse(fastToken.isCancelled());
        fastTimeout.get().run();
        assertFalse(fastToken.isCancelled());

        // 2) 8s 超时路径：看门狗触发后立即取消 CancelToken，工作线程感知取消并退出后释放 inFlight
        AtomicBoolean slowInFlight = new AtomicBoolean(false);
        Http.CancelToken slowToken = new Http.CancelToken();
        AtomicInteger slowFinishCount = new AtomicInteger(0);
        AtomicReference<Runnable> slowTimeout = new AtomicReference<>();
        CountDownLatch workStarted = new CountDownLatch(1);
        CountDownLatch allowWorkExit = new CountDownLatch(1);
        CountDownLatch workExited = new CountDownLatch(1);
        AtomicBoolean observedCancelledInWorker = new AtomicBoolean(false);

        boolean slowDispatched = AuditAlarmReceiver.dispatchBoundedPoll(
                slowInFlight,
                slowFinishCount::incrementAndGet,
                slowToken::cancel,
                (task, delayMs) -> {
                    slowTimeout.set(task);
                    return () -> {
                    };
                },
                AuditAlarmReceiver.GO_ASYNC_SAFETY_TIMEOUT_MS,
                work -> new Thread(() -> {
                    try {
                        work.run();
                    } finally {
                        workExited.countDown();
                    }
                }, "test-cancel-timeout").start(),
                () -> {
                    workStarted.countDown();
                    try {
                        assertTrue(allowWorkExit.await(5, TimeUnit.SECONDS));
                    } catch (InterruptedException ignored) {
                    }
                    observedCancelledInWorker.set(slowToken.isCancelled());
                });

        assertTrue(slowDispatched);
        assertTrue(workStarted.await(5, TimeUnit.SECONDS));
        assertFalse(slowToken.isCancelled());

        slowTimeout.get().run();
        assertTrue(slowToken.isCancelled());
        assertEquals(1, slowFinishCount.get());
        assertTrue(slowInFlight.get());

        allowWorkExit.countDown();
        assertTrue(workExited.await(5, TimeUnit.SECONDS));
        assertTrue(observedCancelledInWorker.get());
        assertFalse(slowInFlight.get());
        assertEquals(1, slowFinishCount.get());
    }

    @Test
    public void exactAlarmModeResync_handlesBothUpgradeAndRevocationDowngrade() {
        // 未授权 -> 已授权：需要重新排定精确闹钟并同步状态
        assertTrue(AuditAlarmReceiver.shouldResyncExactAlarmMode(true, false, true, true));
        // 已授权 -> 进程内被撤权：同样需要立即重排并降级同步状态
        assertTrue(AuditAlarmReceiver.shouldResyncExactAlarmMode(false, true, true, true));
        // 状态一致时无需重复重排
        assertFalse(AuditAlarmReceiver.shouldResyncExactAlarmMode(true, true, true, true));
        assertFalse(AuditAlarmReceiver.shouldResyncExactAlarmMode(false, false, true, true));
        // 关闭后台提醒或未登录时不触发重排
        assertFalse(AuditAlarmReceiver.shouldResyncExactAlarmMode(false, true, false, true));
        assertFalse(AuditAlarmReceiver.shouldResyncExactAlarmMode(true, false, true, false));
    }

    private static final class StubHttpURLConnection extends HttpURLConnection {
        final AtomicInteger disconnectCount = new AtomicInteger(0);
        final AtomicReference<Thread> disconnectThread = new AtomicReference<>();
        final CountDownLatch disconnectedLatch = new CountDownLatch(1);
        final long disconnectDelayMs;

        StubHttpURLConnection(long disconnectDelayMs) throws IOException {
            super(new URL("https://example.invalid/test"));
            this.disconnectDelayMs = disconnectDelayMs;
        }

        @Override
        public void disconnect() {
            if (disconnectDelayMs > 0L) {
                try {
                    Thread.sleep(disconnectDelayMs);
                } catch (InterruptedException ignored) {
                    Thread.currentThread().interrupt();
                }
            }
            disconnectThread.set(Thread.currentThread());
            disconnectCount.incrementAndGet();
            disconnectedLatch.countDown();
        }

        @Override
        public boolean usingProxy() {
            return false;
        }

        @Override
        public void connect() {
        }
    }

    @Test
    public void cancelToken_disconnectsOffCallerThreadWithoutBlocking() throws Exception {
        Http.CancelToken token = new Http.CancelToken();
        StubHttpURLConnection conn = new StubHttpURLConnection(150L);
        token.attach(conn);

        Thread caller = Thread.currentThread();
        long startNs = System.nanoTime();
        token.cancel();
        long callElapsedMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - startNs);

        assertTrue(token.isCancelled());
        // cancel() 不得阻塞主线程等待底层 socket/disconnect 耗时
        assertTrue("cancel() took too long on caller thread: " + callElapsedMs + "ms",
                callElapsedMs < 100L);
        assertTrue(conn.disconnectedLatch.await(5, TimeUnit.SECONDS));
        assertEquals(1, conn.disconnectCount.get());
        Thread worker = conn.disconnectThread.get();
        assertTrue(worker != null && worker != caller);
        assertTrue(worker.isDaemon());
        assertEquals("wiki-http-cancel", worker.getName());
    }

    @Test
    public void cancelToken_cancelBeforeAttach_immediatelyDisconnectsOffThreadOnAttach() throws Exception {
        AtomicInteger executorInvocations = new AtomicInteger(0);
        CountDownLatch execDone = new CountDownLatch(1);
        Http.CancelToken token = new Http.CancelToken(task -> {
            executorInvocations.incrementAndGet();
            Thread t = new Thread(() -> {
                try {
                    task.run();
                } finally {
                    execDone.countDown();
                }
            }, "test-cancel-exec");
            t.start();
        });
        StubHttpURLConnection conn = new StubHttpURLConnection(0L);

        // 先 cancel()，后 attach()：模拟请求线程刚 openConnection 尚未 attach 时主线程看门狗触发
        token.cancel();
        assertTrue(token.isCancelled());
        assertEquals(0, executorInvocations.get());

        token.attach(conn);
        assertTrue(execDone.await(5, TimeUnit.SECONDS));
        assertEquals(1, executorInvocations.get());
        assertEquals(1, conn.disconnectCount.get());
        assertTrue(conn.disconnectThread.get() != Thread.currentThread());

        // detach 后再次 cancel() 不得误断已解绑的连接
        token.detach();
        token.cancel();
        assertEquals(1, executorInvocations.get());
        assertEquals(1, conn.disconnectCount.get());
    }

    @Test
    public void freezeThawElapsedJump_recoversNextWaitAndReschedulesAlarmCleanly() {
        FakeScheduleBackend b = new FakeScheduleBackend();
        b.interval = 15;
        b.now = 100_000L;
        AuditAlarmReceiver.Coordinator c = new AuditAlarmReceiver.Coordinator();

        assertEquals(AuditAlarmReceiver.ScheduleOutcome.SCHEDULED_BEST_EFFORT, c.schedule(b, false));
        long initialDue = b.lastScheduledDue;
        assertEquals(100_000L + 15 * 60_000L, initialDue);

        // 模拟 ColorOS cgroup.freeze=1 冻结 2.5 小时后解冻（elapsedRealtime 单调前进 150 分钟）
        long freezeDurationMs = 150 * 60_000L;
        b.now += freezeDurationMs;

        // 过期 scheduledDueElapsed 不再被当作重复调度跳过，而是从解冻后的当前时刻重排
        assertEquals(AuditAlarmReceiver.ScheduleOutcome.SCHEDULED_BEST_EFFORT, c.schedule(b, false));
        assertEquals(b.now + 15 * 60_000L, b.lastScheduledDue);

        // 前台轮询等待计算不出现负值，并收敛到 5s 下限立即补跑
        assertEquals(5_000L, AuditPollingService.computeNextWaitMs(
                100_000L, 100_000L + freezeDurationMs, 15 * 60_000L, true));

        // 解冻后已远超 20s 节流窗，不得误跳过补跑
        assertFalse(AuditPollingService.shouldSkipOverlappingTrigger(
                "离线调度", 100_000L, 100_000L + freezeDurationMs,
                AuditPollingService.CHECK_THROTTLE_MS));
    }

    @Test
    public void alarmAndJobDuplicateGuard_skipsOverlappingBackgroundRunWithinThrottle() {
        long completed = 500_000L;
        long throttle = AuditPollingService.CHECK_THROTTLE_MS;

        // 闹钟与保活 Job 同时通过外层检查并先后进入 synchronized runOnce：后者应被锁内去重跳过
        assertTrue(AuditPollingService.shouldSkipOverlappingTrigger(
                "离线调度", completed, completed + 1_500L, throttle));
        assertTrue(AuditPollingService.shouldSkipOverlappingTrigger(
                "保活任务", completed, completed + throttle - 1L, throttle));

        // 到达或超过节流窗口后放行
        assertFalse(AuditPollingService.shouldSkipOverlappingTrigger(
                "离线调度", completed, completed + throttle, throttle));
        assertFalse(AuditPollingService.shouldSkipOverlappingTrigger(
                "保活任务", completed, completed + throttle + 5_000L, throttle));

        // 前台即时 / 前台服务显式触发不得被后台重叠防重拦截
        assertFalse(AuditPollingService.shouldSkipOverlappingTrigger(
                "前台服务", completed, completed + 500L, throttle));
        assertFalse(AuditPollingService.shouldSkipOverlappingTrigger(
                "前台即时", completed, completed + 500L, throttle));

        // 未完成过检查或异常时间戳边界不跳过
        assertFalse(AuditPollingService.shouldSkipOverlappingTrigger(
                "离线调度", 0L, completed + 500L, throttle));
        assertFalse(AuditPollingService.shouldSkipOverlappingTrigger(
                "离线调度", completed, completed - 1L, throttle));
    }
}
