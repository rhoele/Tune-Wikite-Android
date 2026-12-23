package com.auramusic.wiki.classic;

import androidx.annotation.Nullable;

import java.time.DateTimeException;
import java.time.LocalDate;
import java.util.Locale;

/**
 * 统一的日期输入解析与数字自动格式化工具（上传页与贡献页共用）。
 *
 * <p>设计目标：
 * <ul>
 *   <li>支持用户直接连续输入数字（如 {@code 20261213}），自动格式化为 {@code 2026-12-13}，无需手敲连字符；</li>
 *   <li>同时兼容粘贴 {@code yyyy-M-d} / {@code yyyy/M/d} / {@code yyyy.M.d} 等带分隔符格式；</li>
 *   <li>用 {@link LocalDate#of(int, int, int)} 校验真实日历（闰年、大小月天数，年份范围 1900–2200）。</li>
 * </ul>
 */
public final class DateInputParser {

    public static final int MIN_YEAR = 1900;
    public static final int MAX_YEAR = 2200;

    public static final class ParsedDate {
        public final int year;
        public final int month;
        public final int day;

        public ParsedDate(int year, int month, int day) {
            this.year = year;
            this.month = month;
            this.day = day;
        }

        public String formatted() {
            return String.format(Locale.US, "%04d-%02d-%02d", year, month, day);
        }
    }

    private DateInputParser() {
    }

    /**
     * 将用户输入归一化为最多 8 位纯数字（{@code yyyyMMdd}），配合 Compose {@code VisualTransformation}
     * 展示为 {@code yyyy-MM-dd}，彻底消除连字符插入导致的光标跳位与数字倒序问题。
     */
    public static String digitsOnly(String raw) {
        if (raw == null || raw.isEmpty()) {
            return "";
        }
        String trimmed = raw.trim();
        if (trimmed.contains("/") || trimmed.contains(".") || trimmed.contains("-")) {
            ParsedDate parsed = parse(trimmed);
            if (parsed != null) {
                return String.format(Locale.US, "%04d%02d%02d", parsed.year, parsed.month, parsed.day);
            }
        }
        StringBuilder digits = new StringBuilder(8);
        for (int i = 0; i < trimmed.length() && digits.length() < 8; i++) {
            char c = trimmed.charAt(i);
            if (c >= '0' && c <= '9') {
                digits.append(c);
            }
        }
        return digits.toString();
    }

    /**
     * 将用户输入实时归一化为友好的日期文本：
     * <ul>
     *   <li>若输入纯数字（或正在编辑由数字生成的串）：按 {@code yyyy-MM-dd} 自动插入连字符，最多 8 位数字；</li>
     *   <li>若用户主动粘贴了带 {@code - / .} 的简写日期（如 {@code 2026-5-9}），保留规范分隔符并支持解析。</li>
     * </ul>
     */
    public static String normalizeInput(String raw) {
        if (raw == null || raw.isEmpty()) {
            return "";
        }
        String trimmed = raw.trim();
        // 先检查是否属于带分隔符且月/日可能为 1 位的完整粘贴串（例如 2026/5/9）
        if (trimmed.contains("/") || trimmed.contains(".")) {
            ParsedDate parsed = parse(trimmed);
            if (parsed != null) {
                return parsed.formatted();
            }
        }
        // 提取全部数字，最多保留 8 位（yyyyMMdd）
        StringBuilder digits = new StringBuilder(8);
        for (int i = 0; i < trimmed.length() && digits.length() < 8; i++) {
            char c = trimmed.charAt(i);
            if (c >= '0' && c <= '9') {
                digits.append(c);
            }
        }
        int len = digits.length();
        if (len == 0) {
            return "";
        }
        if (len <= 4) {
            return digits.toString();
        }
        if (len <= 6) {
            return digits.substring(0, 4) + "-" + digits.substring(4);
        }
        return digits.substring(0, 4) + "-" + digits.substring(4, 6) + "-" + digits.substring(6);
    }

    /**
     * 判断当前输入是否处于「已输满但非法」状态（输入未满 8 位且非带分隔符完整串时不报红，避免打字中途闪红错）。
     */
    public static boolean isDefinitelyInvalid(String raw) {
        if (raw == null || raw.trim().isEmpty()) {
            return false;
        }
        if (parse(raw) != null) {
            return false;
        }
        String digits = extractDigits(raw);
        if (digits.length() >= 8) {
            return true;
        }
        // 已输入超过 4 位年份，检查年份范围或月份明显超界（如 13~99 / 00）
        if (digits.length() >= 4) {
            int year = Integer.parseInt(digits.substring(0, 4));
            if (year < MIN_YEAR || year > MAX_YEAR) {
                return true;
            }
        }
        if (digits.length() >= 6) {
            int month = Integer.parseInt(digits.substring(4, 6));
            if (month < 1 || month > 12) {
                return true;
            }
        }
        return false;
    }

    /** 解析合法日期（支持 {@code 20261213}、{@code 2026-12-13}、{@code 2026/5/9}、{@code 2026.5.9}）。 */
    @Nullable
    public static ParsedDate parse(String raw) {
        if (raw == null) {
            return null;
        }
        String trimmed = raw.trim();
        if (trimmed.isEmpty()) {
            return null;
        }
        String normalized = trimmed.replace('/', '-').replace('.', '-');
        if (normalized.contains("-")) {
            String[] parts = normalized.split("-");
            if (parts.length == 3) {
                Integer y = toInt(parts[0]);
                Integer m = toInt(parts[1]);
                Integer d = toInt(parts[2]);
                if (y != null && m != null && d != null) {
                    return validate(y, m, d);
                }
            }
        }
        String digits = extractDigits(trimmed);
        if (digits.length() == 8) {
            int y = Integer.parseInt(digits.substring(0, 4));
            int m = Integer.parseInt(digits.substring(4, 6));
            int d = Integer.parseInt(digits.substring(6, 8));
            return validate(y, m, d);
        }
        return null;
    }

    /** 解析 SoundCloud/ISO 日期字符串（如 {@code 2025-08-14T00:00:00Z} 或 {@code 2025-08-14}）为 UTC 零点毫秒时间戳。 */
    @Nullable
    public static Long parseReleaseDateMillis(@Nullable String raw) {
        if (raw == null || raw.trim().isEmpty()) {
            return null;
        }
        String trimmed = raw.trim();
        int t = trimmed.indexOf('T');
        if (t > 0) {
            trimmed = trimmed.substring(0, t).trim();
        }
        int sp = trimmed.indexOf(' ');
        if (sp > 0) {
            trimmed = trimmed.substring(0, sp).trim();
        }
        ParsedDate parsed = parse(trimmed);
        if (parsed == null) {
            return null;
        }
        java.util.Calendar cal = java.util.Calendar.getInstance(java.util.TimeZone.getTimeZone("UTC"));
        cal.clear();
        cal.set(parsed.year, parsed.month - 1, parsed.day, 0, 0, 0);
        return cal.getTimeInMillis();
    }

    @Nullable
    private static ParsedDate validate(int year, int month, int day) {
        if (year < MIN_YEAR || year > MAX_YEAR) {
            return null;
        }
        try {
            LocalDate date = LocalDate.of(year, month, day);
            return new ParsedDate(date.getYear(), date.getMonthValue(), date.getDayOfMonth());
        } catch (DateTimeException ignored) {
            return null;
        }
    }

    private static String extractDigits(String s) {
        StringBuilder sb = new StringBuilder(s.length());
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c >= '0' && c <= '9') {
                sb.append(c);
            }
        }
        return sb.toString();
    }

    @Nullable
    private static Integer toInt(String part) {
        if (part == null || part.isEmpty() || part.length() > 4) {
            return null;
        }
        for (int i = 0; i < part.length(); i++) {
            char c = part.charAt(i);
            if (c < '0' || c > '9') {
                return null;
            }
        }
        try {
            return Integer.parseInt(part);
        } catch (NumberFormatException ignored) {
            return null;
        }
    }
}
