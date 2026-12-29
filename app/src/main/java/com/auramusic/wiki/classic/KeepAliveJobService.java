package com.auramusic.wiki.classic;

import android.app.job.JobParameters;
import android.app.job.JobService;

/**
 * 持久化保活任务的执行体。
 *
 * <p>每次触发负责：确保前台轮询服务在运行、续订下一次离线检查闹钟，并在需要时于
 * 系统授予的 Job 网络窗口内执行一轮审核检查；若系统通过 {@link #onStopJob(JobParameters)}
 * 中断任务，则立即取消在途请求句柄并请求重新调度。
 */
public class KeepAliveJobService extends JobService {

    private volatile boolean stopped;
    private volatile Http.CancelToken activeCancelToken;

    @Override
    public boolean onStartJob(JobParameters params) {
        stopped = false;
        AuditPollingService.startIfEnabled(this);
        AuditAlarmReceiver.schedule(this);
        if (!WikiPrefs.backgroundAuditEnabled(this)
                || !WikiPrefs.hasCookie(this)
                || AuditPollingService.ranRecently(60_000L)) {
            activeCancelToken = null;
            jobFinished(params, false);
            return false;
        }
        // 在系统授予的 Job 网络窗口内等待本轮检查完成再 finish，防止 Doze 提前收回网络权限
        final android.content.Context app = getApplicationContext();
        final Http.CancelToken token = new Http.CancelToken();
        activeCancelToken = token;
        new Thread(() -> {
            android.os.PowerManager.WakeLock wl = null;
            try {
                wl = AuditPollingService.acquireShortWakeLock(app, "TuneWikite:KeepAliveJob", 45_000L);
                if (!stopped && !token.isCancelled()) {
                    AuditPollingService.runOnce(app, "保活任务", token);
                }
            } catch (Throwable ignored) {
            } finally {
                if (activeCancelToken == token) {
                    activeCancelToken = null;
                }
                AuditPollingService.releaseWakeLock(wl);
                if (!stopped) {
                    jobFinished(params, false);
                }
            }
        }, "wiki-keepalive-check").start();
        return true;
    }

    @Override
    public boolean onStopJob(JobParameters params) {
        stopped = true;
        Http.CancelToken t = activeCancelToken;
        if (t != null) {
            t.cancel();
        }
        // 被系统中断时要求重新调度，提高存活率
        return true;
    }
}
