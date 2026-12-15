package com.auramusic.wiki.classic;

/**
 * 官方白名单门槛（来自用户提供的「白名单申请与清退规则」图片）。
 *
 * <p>只保留规则里出现的数字与关系，不额外添加任何资格条件：
 * <ul>
 *   <li>歌词：累计 1000 首（或月度之星）且连续 3 个月每月 300 首；</li>
 *   <li>翻译：累计 300 首且连续 3 个月每月 100 首。</li>
 * </ul>
 * 「累计」与「连续月份」是两个独立条件，必须同时满足；本类只提供数值换算，
 * 不推断用户是否已经具备资格。
 */
final class WhitelistRules {

    static final int LYRIC_TOTAL = 1000;
    static final int LYRIC_MONTHLY = 300;
    static final int TRANSLATION_TOTAL = 300;
    static final int TRANSLATION_MONTHLY = 100;

    private WhitelistRules() {
    }

    /** 距离目标还差多少；已达成返回 0。 */
    static int remaining(int have, int goal) {
        return Math.max(0, goal - Math.max(0, have));
    }

    /** 是否达到某个数值门槛（不代表白名单资格）。 */
    static boolean reached(int have, int goal) {
        return Math.max(0, have) >= goal;
    }

    /** 进度条百分比（0–100），只用于累计量这类可以确认的数值。 */
    static int percent(int have, int goal) {
        if (goal <= 0) {
            return 0;
        }
        return Math.min(100, Math.max(0, (int) Math.round(Math.max(0, have) * 100.0 / goal)));
    }

    /**
     * 时间戳所属月份（本地时区，格式 {@code yyyy-MM}）。
     *
     * <p>用于把「审核通过」的贡献按提交月份分桶。注意：接口只提供提交时间，
     * 因此这是「提交月份」而不是「审核通过月份」。
     */
    static String monthKey(long millis) {
        java.util.Calendar calendar = java.util.Calendar.getInstance();
        calendar.setTimeInMillis(millis);
        return String.format(java.util.Locale.US, "%04d-%02d",
                calendar.get(java.util.Calendar.YEAR),
                calendar.get(java.util.Calendar.MONTH) + 1);
    }

    /** 最近 {@code count} 个月的键，按时间从早到晚排列（含当前月）。 */
    static String[] recentMonths(int count, long nowMillis) {
        int size = Math.max(1, count);
        String[] months = new String[size];
        java.util.Calendar calendar = java.util.Calendar.getInstance();
        calendar.setTimeInMillis(nowMillis);
        calendar.set(java.util.Calendar.DAY_OF_MONTH, 1);
        calendar.set(java.util.Calendar.HOUR_OF_DAY, 0);
        calendar.set(java.util.Calendar.MINUTE, 0);
        calendar.set(java.util.Calendar.SECOND, 0);
        calendar.set(java.util.Calendar.MILLISECOND, 0);
        for (int i = size - 1; i >= 0; i--) {
            months[i] = monthKey(calendar.getTimeInMillis());
            calendar.add(java.util.Calendar.MONTH, -1);
        }
        return months;
    }

    /** 逐月数量是否全部达到月度目标（即「连续 N 个月每月达标」）。 */
    static boolean allReached(int[] countsPerMonth, int goal) {
        if (countsPerMonth == null || countsPerMonth.length == 0) {
            return false;
        }
        for (int count : countsPerMonth) {
            if (count < goal) {
                return false;
            }
        }
        return true;
    }
}
