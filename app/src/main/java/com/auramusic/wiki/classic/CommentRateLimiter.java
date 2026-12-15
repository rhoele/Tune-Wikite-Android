package com.auramusic.wiki.classic;

import android.content.Context;
import android.content.SharedPreferences;

/**
 * 评论发送的本地节流。
 *
 * <p>背景：网易云的「操作过于频繁」有两种含义——真正的频次限制，以及易盾反作弊
 * 校验失败时的伪装提示。前者可以等，后者等多久都没用（见 {@link NetEaseGuard}）。
 * 既然分不清是哪一种，客户端能做的就是「不要把节奏打到会被判频控的程度」：
 *
 * <ul>
 *   <li>两条评论之间至少间隔 {@link #MIN_GAP_MS}，避免连点；</li>
 *   <li>一小时内最多成功发布 {@link #HOURLY_MAX} 条，超出后显示倒计时；</li>
 *   <li>一旦真被服务端限流，本地进入 {@link #THROTTLE_COOLDOWN_MS} 冷却，
 *       期间发送按钮禁用并显示倒计时，避免用户在风控期继续撞墙；</li>
 *   <li>时间戳落在私有 SharedPreferences 里，重开抽屉、重启应用都仍然生效。</li>
 * </ul>
 */
final class CommentRateLimiter {

    private static final String PREFS = "comment_rate";
    private static final String KEY_UNTIL = "until";
    private static final String KEY_WINDOW_START = "window_start";
    private static final String KEY_WINDOW_COUNT = "window_count";

    /** 两次发布之间的最小间隔。 */
    private static final long MIN_GAP_MS = 15_000L;
    /** 每小时最多成功发布多少条。 */
    private static final int HOURLY_MAX = 12;
    private static final long WINDOW_MS = 60 * 60_000L;
    /** 被服务端判定「频繁」后的冷却时长（2 分钟：既避免连续撞风控，又不因单次 250 长时间锁死按钮）。 */
    private static final long THROTTLE_COOLDOWN_MS = 2 * 60_000L;

    /** 当前是否允许发送、以及不允许时的原因。 */
    static final class Status {
        /** 距离可以再次发送还剩多少毫秒；0 表示现在就可以发。 */
        final long remainingMs;
        /** true 表示卡在一小时上限上，false 表示卡在间隔 / 风控冷却上。 */
        final boolean hourly;

        Status(long remainingMs, boolean hourly) {
            this.remainingMs = remainingMs;
            this.hourly = hourly;
        }

        boolean blocked() {
            return remainingMs > 0L;
        }
    }

    private CommentRateLimiter() {
    }

    /** 纯函数版节流状态评估：便于无 Context 单测覆盖最小间隔、小时上限与风控冷却。 */
    static Status evaluate(long now, long until, long windowStart, int windowCount) {
        long gapLeft = Math.max(0L, until - now);
        if (windowStart > 0L && now - windowStart < WINDOW_MS && windowCount >= HOURLY_MAX) {
            long hourLeft = Math.max(0L, windowStart + WINDOW_MS - now);
            if (hourLeft >= gapLeft) {
                return new Status(hourLeft, true);
            }
        }
        return new Status(gapLeft, false);
    }

    /** 计算当前节流状态。 */
    static Status status(Context context) {
        if (context == null) {
            return new Status(0L, false);
        }
        SharedPreferences prefs = prefs(context);
        return evaluate(
                System.currentTimeMillis(),
                prefs.getLong(KEY_UNTIL, 0L),
                prefs.getLong(KEY_WINDOW_START, 0L),
                prefs.getInt(KEY_WINDOW_COUNT, 0));
    }

    /** 距离下一次允许发送还剩多少毫秒；0 表示现在就可以发。 */
    static long remainingMs(Context context) {
        return status(context).remainingMs;
    }

    /** 把状态转成可直接展示的提示文案。 */
    static String message(Context context, Status status) {
        long seconds = Math.max(1L, (status.remainingMs + 999L) / 1000L);
        if (status.hourly) {
            long minutes = Math.max(1L, (seconds + 59L) / 60L);
            return context.getString(R.string.comment_hourly_limit, HOURLY_MAX, minutes);
        }
        return context.getString(R.string.comment_cooldown, seconds);
    }

    /** 发送成功：进入最小间隔，并计入本小时额度。 */
    static void onSent(Context context) {
        if (context == null) {
            return;
        }
        SharedPreferences prefs = prefs(context);
        long now = System.currentTimeMillis();
        long start = prefs.getLong(KEY_WINDOW_START, 0L);
        int count = prefs.getInt(KEY_WINDOW_COUNT, 0);
        if (start <= 0L || now - start >= WINDOW_MS) {
            start = now;
            count = 0;
        }
        long until = Math.max(prefs.getLong(KEY_UNTIL, 0L), now + MIN_GAP_MS);
        prefs.edit()
                .putLong(KEY_WINDOW_START, start)
                .putInt(KEY_WINDOW_COUNT, count + 1)
                .putLong(KEY_UNTIL, until)
                .apply();
    }

    /** 被服务端以「操作过于频繁」拒绝：进入较长冷却。 */
    static void onThrottled(Context context) {
        if (context == null) {
            return;
        }
        SharedPreferences prefs = prefs(context);
        long until = System.currentTimeMillis() + THROTTLE_COOLDOWN_MS;
        // 只在更晚时才覆盖：避免一次成功的短间隔把正在进行的冷却缩短
        if (until > prefs.getLong(KEY_UNTIL, 0L)) {
            prefs.edit().putLong(KEY_UNTIL, until).apply();
        }
    }

    private static SharedPreferences prefs(Context context) {
        return context.getApplicationContext()
                .getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }
}
