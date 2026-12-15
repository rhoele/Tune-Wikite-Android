package com.auramusic.wiki.classic;

/**
 * LRC 歌词 / 翻译的时间轴处理。
 *
 * <p>复制功能统一复用这里的规则，避免「复制歌词（带时间轴）」与
 * 「复制歌词（不带时间轴）」各写一套正则导致结果不一致。
 *
 * <p>规则刻意保守：
 * <ul>
 *   <li>只处理<b>行首</b>的时间标签，正文中间出现的 {@code [00:12]} 不动；</li>
 *   <li>一行可以有多个时间标签（同一句重复出现的 LRC 写法），全部移除；</li>
 *   <li>元数据行（{@code [ti:]} / {@code [ar:]} / {@code [al:]} / {@code [by:]}
 *       / {@code [offset:]} / {@code [re:]} / {@code [ve:]}）在「不带时间轴」时整行丢弃；
 *       带时间轴时原样保留；</li>
 *   <li>保留原始换行与行内空白，不做 trim 合并。</li>
 * </ul>
 */
public final class LyricTimeline {

    private static final java.util.regex.Pattern TIMESTAMP =
            java.util.regex.Pattern.compile("^\\[\\d{1,3}:\\d{1,2}(?:[.:]\\d{1,3})?\\]");

    private static final java.util.regex.Pattern METADATA =
            java.util.regex.Pattern.compile(
                    "^\\[(ti|ar|al|by|offset|re|ve|length|tool|kana):.*\\]$",
                    java.util.regex.Pattern.CASE_INSENSITIVE);

    private LyricTimeline() {
    }

    /** 文本是否包含行首时间标签。 */
    public static boolean hasTimeline(String text) {
        if (text == null || text.isEmpty()) {
            return false;
        }
        for (String line : text.split("\n", -1)) {
            if (TIMESTAMP.matcher(line.trim()).find()) {
                return true;
            }
        }
        return false;
    }

    /**
     * 去掉行首时间标签（保留正文与换行）。
     *
     * <p>没有任何时间标签时原样返回，不生成虚假的时间信息。
     */
    public static String stripTimeline(String text) {
        if (text == null || text.isEmpty()) {
            return "";
        }
        String[] lines = text.split("\n", -1);
        StringBuilder sb = new StringBuilder(text.length());
        for (int i = 0; i < lines.length; i++) {
            String line = lines[i];
            if (METADATA.matcher(line.trim()).matches()) {
                continue;
            }
            String stripped = stripLeadingTags(line);
            if (sb.length() > 0 || i > 0) {
                sb.append('\n');
            }
            sb.append(stripped);
        }
        // 元数据行被整行丢弃后可能出现连续空行，压缩为单个空行（正文空行本身有意义）
        return collapseBlankLines(sb.toString());
    }

    private static String stripLeadingTags(String line) {
        String out = line;
        int guard = 0;
        while (guard++ < 16) {
            java.util.regex.Matcher m = TIMESTAMP.matcher(out);
            if (!m.find()) {
                break;
            }
            out = out.substring(m.end());
        }
        return out;
    }

    private static String collapseBlankLines(String text) {
        String[] lines = text.split("\n", -1);
        StringBuilder sb = new StringBuilder(text.length());
        boolean lastBlank = false;
        for (String line : lines) {
            boolean blank = line.trim().isEmpty();
            if (blank && lastBlank) {
                continue;
            }
            if (sb.length() > 0) {
                sb.append('\n');
            }
            sb.append(line);
            lastBlank = blank;
        }
        return sb.toString().trim();
    }
}
