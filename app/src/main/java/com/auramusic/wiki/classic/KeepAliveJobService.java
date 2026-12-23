package com.auramusic.wiki.classic;

import android.app.job.JobParameters;
import android.app.job.JobService;

/**
 * 持久化保活任务的执行体。
 *
 * <p>每次触发只做两件事：确保前台轮询服务在运行、续订下一次离线检查闹钟。
 * 具体是否真的启动，由 {@link AuditPollingService#startIfEnabled(Context)} 依据
 * 「后台提醒开关 + 是否已登录」自行判定，因此本类不需要重复业务判断。
 *
 * <p>不做耗时操作，立即 {@code jobFinished}，避免被系统判定为超时。
 */
public class KeepAliveJobService extends JobService {

    private volatile boolean stopped;

    @Override
    public boolean onStartJob(JobParameters params) {
        stopped = false;
        AuditPollingService.startIfEnabled(this);
        AuditAlarmReceiver.schedule(this);
        if (!WikiPrefs.backgroundAuditEnabled(this)
                || !WikiPrefs.hasCookie(this)
                || AuditPollingService.ranRecently(60_000L)) {
            jobFinished(params, false);
            return false;
        }
        // 在系统授予的 Job 网络窗口内等待本轮检查完成再 finish，防止 Doze 提前收回网络权限
        final android.content.Context app = getApplicationContext();
        new Thread(() -> {
            try {
                if (!stopped) {
                    AuditPollingService.runOnce(app);
                }
            } catch (Throwable ignored) {
            } finally {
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
        // 被系统中断时要求重新调度，提高存活率
        return true;
    }
}
