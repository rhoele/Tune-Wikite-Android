package com.auramusic.wiki.classic;

import android.content.Context;
import android.content.SharedPreferences;
import android.util.Log;

import androidx.annotation.Nullable;

import org.json.JSONArray;
import org.json.JSONObject;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 网易云评论区表情目录、{@code richContent} 富文本标签转换器与内联分词器（双 UI 共用）。
 *
 * <p>官方客户端（9.6.x）对两类评论表情走独立机制：
 * <ul>
 *   <li><b>经典内置小黄脸</b>（如 {@code [大笑]}、{@code [可爱]}、{@code [爱心]}，共 60 枚）：
 *       发评保持纯文本方括号短码，图片托管于 {@code s1.music.126.net/style/web2/emt/emoji_{ID}.png}；</li>
 *   <li><b>新版云端动态表情</b>（含猫猫 {@code [认可]}、新版小黄脸、云朵表情及 VIP 特色表情）：
 *       按需从 {@code /api/social/emoji/bff/home/all} 拉取字典并持久化缓存（24h TTL）；发评/回复时
 *       {@code content} 保留纯文本，{@code richContent} 编码为 {@code <c0m_cvt j="..."/>} 标签并走
 *       {@code /api/v1/resource/comments/add|reply}；图片地址按网易云 NOS {@code encryptId} 规则生成
 *       {@code https://p1.music.126.net/{encId}/{picId}.{format}}，复用 {@link CoverLoader} 三级缓存。</li>
 * </ul>
 */
public final class CommentEmojiRegistry {

    private static final String TAG = "CommentEmojiRegistry";
    private static final String PREFS_NAME = "comment_emoji_cache";
    private static final String KEY_CATALOG_JSON_V1 = "catalog_json_v1";
    private static final String KEY_CATALOG_JSON_V2 = "catalog_json_v2";
    private static final String KEY_UPDATED_AT = "updated_at_ms";
    private static final String EMOJI_ALL_PATH = "/api/social/emoji/bff/home/all";

    /** 网易云 NOS picId 签名密钥（公开静态算法，仅用于拼出 p1.music.126.net 缩略图地址）。 */
    private static final byte[] NOS_ID_KEY = "3go8&$8*3*3h0k(2)2".getBytes(StandardCharsets.US_ASCII);
    private static final String CLASSIC_CDN_PREFIX = "https://s1.music.126.net/style/web2/emt/emoji_";
    private static final String CLASSIC_CDN_SUFFIX = ".png";

    /** 字典缓存有效期（24 小时）。 */
    static final long CACHE_TTL_MS = 24L * 60L * 60L * 1000L;
    /** 拉取失败后的重试冷却（60 秒），避免弱网下反复阻塞。 */
    private static final long FAIL_BACKOFF_MS = 60L * 1000L;
    private static final int DEFAULT_DIMENSION = 700;

    /** 匹配评论中的方括号表情短码，如 {@code [认可]}、{@code [EMO听歌]}。 */
    private static final Pattern BRACKET_TOKEN = Pattern.compile("\\[([^\\[\\]\\r\\n]{1,24})\\]");
    /** 匹配官方评论富文本标签 {@code <c0m_cvt j="..."/>}。 */
    private static final Pattern RICH_TAG_PATTERN =
            Pattern.compile("<c0m_cvt\\s+j=\"([^\"]+)\"\\s*/?>");

    private static final Object REFRESH_LOCK = new Object();
    private static volatile Map<String, EmojiEntry> memCatalog = Collections.emptyMap();
    private static volatile long memUpdatedAtMs = 0L;
    private static volatile boolean memHasV2Meta = false;
    private static volatile boolean diskLoaded = false;
    private static volatile long lastFailAtMs = 0L;

    /** 网易云网页版 core.js 固化顺序的 60 枚经典内置小黄脸映射（短码 / 官方编号）。 */
    private static final List<EmojiEntry> CLASSIC_LIST;
    private static final Map<String, EmojiEntry> CLASSIC_MAP;

    static {
        // 严格使用官方 s1.music.126.net/style/web2/emt/emoji_{ID}.png 原图，
        // 避免以系统 Emoji 替代导致与网易云官方评论区外观不一致；面板与正文侧按清晰尺寸渲染。
        String[][] raw = {
                {"大笑", "86"}, {"可爱", "85"}, {"憨笑", "359"}, {"色", "95"},
                {"亲亲", "363"}, {"惊恐", "96"}, {"流泪", "356"}, {"亲", "362"},
                {"呆", "352"}, {"哀伤", "342"}, {"呲牙", "343"}, {"吐舌", "348"},
                {"撇嘴", "353"}, {"怒", "361"}, {"奸笑", "341"}, {"汗", "97"},
                {"痛苦", "346"}, {"惶恐", "354"}, {"生病", "350"}, {"口罩", "351"},
                {"大哭", "357"}, {"晕", "355"}, {"发怒", "115"}, {"开心", "360"},
                {"鬼脸", "94"}, {"皱眉", "87"}, {"流感", "358"}, {"爱心", "33"},
                {"心碎", "34"}, {"钟情", "303"}, {"星星", "309"}, {"生气", "314"},
                {"便便", "89"}, {"强", "13"}, {"弱", "372"}, {"拜", "14"},
                {"牵手", "379"}, {"跳舞", "380"}, {"禁止", "374"}, {"这边", "262"},
                {"爱意", "106"}, {"示爱", "376"}, {"嘴唇", "367"}, {"狗", "81"},
                {"猫", "78"}, {"猪", "100"}, {"兔子", "459"}, {"小鸡", "450"},
                {"公鸡", "461"}, {"幽灵", "116"}, {"圣诞", "411"}, {"外星", "101"},
                {"钻石", "52"}, {"礼物", "107"}, {"男孩", "0"}, {"女孩", "1"},
                {"蛋糕", "337"}, {"18", "186"}, {"圈", "312"}, {"叉", "313"}
        };
        List<EmojiEntry> list = new ArrayList<>(raw.length);
        Map<String, EmojiEntry> map = new LinkedHashMap<>(raw.length);
        for (String[] pair : raw) {
            EmojiEntry entry = EmojiEntry.classic(pair[0], pair[1]);
            list.add(entry);
            map.put(entry.name, entry);
        }
        CLASSIC_LIST = Collections.unmodifiableList(list);
        CLASSIC_MAP = Collections.unmodifiableMap(map);
    }

    /** 单枚表情的元数据（云端动态表情或经典内置小黄脸）。 */
    public static final class EmojiEntry {
        public final String name;
        public final long picId;
        public final int width;
        public final int height;
        public final String format;
        public final int vip;
        public final boolean cloud;
        public final String imageUrl;
        /** 经典小黄脸对应的高清系统矢量 Emoji 字符；云端贴图为空串。 */
        public final String glyph;

        EmojiEntry(String name, long picId, int width, int height) {
            this(name, picId, width, height, "jpg", -1, true,
                    cloudPicUrl(picId, width, height, "jpg"), "");
        }

        EmojiEntry(String name, long picId, int width, int height, String format, int vip) {
            this(name, picId, width, height, format, vip, true,
                    cloudPicUrl(picId, width, height, format), "");
        }

        private EmojiEntry(String name, long picId, int width, int height,
                           String format, int vip, boolean cloud, String imageUrl, String glyph) {
            this.name = name;
            this.picId = picId;
            this.width = width > 0 ? width : DEFAULT_DIMENSION;
            this.height = height > 0 ? height : DEFAULT_DIMENSION;
            this.format = sanitizeFormat(format);
            this.vip = vip;
            this.cloud = cloud;
            this.imageUrl = imageUrl == null ? "" : imageUrl;
            this.glyph = glyph == null ? "" : glyph;
        }

        static EmojiEntry classic(String name, String classicId) {
            return new EmojiEntry(name, 0L, 21, 21, "png", -1, false,
                    CLASSIC_CDN_PREFIX + classicId + CLASSIC_CDN_SUFFIX, "");
        }

        public String shortcode() {
            return "[" + name + "]";
        }

        public boolean isVip() {
            return vip > 0;
        }

        public boolean isClassic() {
            return !cloud;
        }

        public boolean isVectorGlyph() {
            return !glyph.isEmpty();
        }

        public float aspectRatio() {
            return clampAspectRatio(width, height);
        }
    }

    /** 表情面板的分组标签页。 */
    public static final class EmojiGroup {
        public final String id;
        public final String title;
        public final boolean vipHint;
        public final int spanCount;
        public final List<EmojiEntry> items;

        public EmojiGroup(String id, String title, boolean vipHint, int spanCount,
                          List<EmojiEntry> items) {
            this.id = id;
            this.title = title;
            this.vipHint = vipHint;
            this.spanCount = Math.max(4, spanCount);
            this.items = items == null ? Collections.<EmojiEntry>emptyList()
                    : Collections.unmodifiableList(items);
        }
    }

    /** 评论正文内联渲染分词段（普通文本、云端图片表情或经典内置表情）。 */
    public static final class TextSegment {
        public final boolean isEmoji;
        /** 是否为 21×21 旧版经典网页表情（用于按更紧凑清晰尺寸渲染，避免过度放大发糊）。 */
        public final boolean isClassic;
        /** 普通文本内容，或表情加载前/离线兜底的短码文案（如 {@code [认可]}）。 */
        public final String text;
        /** 表情图片 CDN 地址（普通文本为空串）。 */
        public final String imageUrl;
        /** 预留矢量字符字段（当前默认空串，严格使用官方图片以保持外观一致）。 */
        public final String glyph;
        /** 宽高比（普通文本为 1f，宽幅贴纸按比例拉伸并限幅 1.0..3.6）。 */
        public final float aspectRatio;

        private TextSegment(boolean isEmoji, boolean isClassic, String text, String imageUrl,
                            String glyph, float aspectRatio) {
            this.isEmoji = isEmoji;
            this.isClassic = isClassic;
            this.text = text == null ? "" : text;
            this.imageUrl = imageUrl == null ? "" : imageUrl;
            this.glyph = glyph == null ? "" : glyph;
            this.aspectRatio = aspectRatio;
        }

        public boolean isVectorGlyph() {
            return isEmoji && !glyph.isEmpty();
        }

        public static TextSegment plain(String text) {
            return new TextSegment(false, false, text, "", "", 1f);
        }

        public static TextSegment emoji(String label, String imageUrl, float aspectRatio) {
            return new TextSegment(true, false, label, imageUrl, "", aspectRatio);
        }

        public static TextSegment classicEmoji(String label, String imageUrl) {
            return new TextSegment(true, true, label, imageUrl, "", 1f);
        }

        public static TextSegment glyphEmoji(String label, String glyph) {
            return new TextSegment(true, true, label, "", glyph, 1f);
        }
    }

    /** 输入框内命中的单个 {@code [名称]} 表情短码位置（供双 UI 输入框内联装饰共用）。 */
    public static final class TokenMatch {
        public final int start;
        public final int end;
        public final EmojiEntry entry;

        public TokenMatch(int start, int end, EmojiEntry entry) {
            this.start = start;
            this.end = end;
            this.entry = entry;
        }
    }

    /** 光标处插入或退格删除的结果（双 UI 共用，保证原子删整枚短码）。 */
    public static final class EditResult {
        public final String text;
        public final int cursor;

        public EditResult(String text, int cursor) {
            this.text = text == null ? "" : text;
            this.cursor = Math.max(0, Math.min(cursor, this.text.length()));
        }
    }

    private CommentEmojiRegistry() {
    }

    // ------------------------------------------------------------------
    // 经典内置表情与分组目录
    // ------------------------------------------------------------------

    /** 全部 60 枚官方经典内置小黄脸（离线可用）。 */
    public static List<EmojiEntry> classicEmojis() {
        return CLASSIC_LIST;
    }

    /** 经典内置小黄脸名称索引（不含方括号，如 {@code "大笑"}）。 */
    public static Map<String, EmojiEntry> classicEmojiMap() {
        return CLASSIC_MAP;
    }

    /**
     * 按网易云官方 9.6.x 表情栏结构构造分组：
     * <ol>
     *   <li><b>小黄脸</b>：官方 700×700 猫猫与新版小黄脸（{@code [认可]}、{@code [笑了]} 等）；</li>
     *   <li><b>云朵</b>：官方 700×700 云朵表情包（{@code [微笑]}、{@code [哈哈]} 等）；</li>
     *   <li><b>经典</b>：60 枚经典内置表情（纯文本短码直发、官方原图呈现，离线可用）；</li>
     *   <li><b>黑胶/特色</b>：VIP 及专题表情（仅在非空时展示，并带温和提示）。</li>
     * </ol>
     * 所有云端分组均与 {@link #buildRichContent} 共享同名首项去重后的唯一条目，保证所点即所发。
     */
    public static List<EmojiGroup> buildPickerGroups(@Nullable Map<String, EmojiEntry> cloudCatalog) {
        List<EmojiGroup> groups = new ArrayList<>(4);
        List<EmojiEntry> yellowCloud = new ArrayList<>();
        List<EmojiEntry> cloudPack = new ArrayList<>();
        List<EmojiEntry> vipCloud = new ArrayList<>();
        if (cloudCatalog != null && !cloudCatalog.isEmpty()) {
            boolean enteredCloudPack = false;
            for (EmojiEntry entry : cloudCatalog.values()) {
                if (entry == null || !entry.cloud) {
                    continue;
                }
                if (entry.isVip()) {
                    vipCloud.add(entry);
                    continue;
                }
                if (!enteredCloudPack && "微笑".equals(entry.name)) {
                    enteredCloudPack = true;
                }
                if (enteredCloudPack) {
                    cloudPack.add(entry);
                } else {
                    yellowCloud.add(entry);
                }
            }
        }
        if (!yellowCloud.isEmpty()) {
            groups.add(new EmojiGroup("cloud_yellow", "小黄脸", false, 7, yellowCloud));
        }
        if (!cloudPack.isEmpty()) {
            groups.add(new EmojiGroup("cloud_pack", "云朵", false, 7, cloudPack));
        }
        groups.add(new EmojiGroup("classic", "经典", false, 7, CLASSIC_LIST));
        if (!vipCloud.isEmpty()) {
            groups.add(new EmojiGroup("cloud_vip", "黑胶/特色", true, 5, vipCloud));
        }
        return Collections.unmodifiableList(groups);
    }

    // ------------------------------------------------------------------
    // 发评 richContent 转换
    // ------------------------------------------------------------------

    /** 快速判断正文是否可能包含表情短码；不含成对方括号时直接跳过查表与网络请求。 */
    public static boolean containsBracketCandidate(@Nullable String text) {
        if (text == null || text.length() < 3) {
            return false;
        }
        int open = text.indexOf('[');
        return open >= 0 && text.indexOf(']', open + 1) > open + 1;
    }

    /** 快速判断评论正文或富文本是否可能包含需要内联渲染的表情。 */
    public static boolean hasRenderableCandidate(@Nullable String richContent,
                                                 @Nullable String plainContent) {
        if (richContent != null && richContent.contains("<c0m_cvt")) {
            return true;
        }
        return containsBracketCandidate(plainContent) || containsBracketCandidate(richContent);
    }

    /**
     * 将评论纯文本转换为官方 {@code richContent} 格式。
     *
     * <p>调用方需在后台线程执行；网络异常时静默降级为缓存或 {@code null}，绝不阻断发评流程。
     */
    @Nullable
    static String resolveRichContent(@Nullable Context context, @Nullable String plainText,
                                     @Nullable Http.CancelToken token) {
        if (!containsBracketCandidate(plainText)) {
            return null;
        }
        Map<String, EmojiEntry> catalog = getCatalog(context, token, false);
        return buildRichContent(plainText, catalog);
    }

    /**
     * 纯函数转换：使用给定字典把正文里命中的云端 {@code [名称]} 替换为 {@code <c0m_cvt j="..."/>}。
     * 未命中的方括号片段（例如老版小黄脸 {@code [大笑]} 或普通文本 {@code [Remix]}）原样保留。
     */
    @Nullable
    static String buildRichContent(@Nullable String plainText,
                                   @Nullable Map<String, EmojiEntry> catalog) {
        if (!containsBracketCandidate(plainText) || catalog == null || catalog.isEmpty()) {
            return null;
        }
        Matcher matcher = BRACKET_TOKEN.matcher(plainText);
        StringBuffer sb = new StringBuffer(plainText.length() + 128);
        boolean matched = false;
        while (matcher.find()) {
            String key = matcher.group(1);
            EmojiEntry entry = key == null ? null : catalog.get(key.trim());
            if (entry != null && entry.cloud && entry.picId > 0L) {
                matcher.appendReplacement(sb, Matcher.quoteReplacement(formatEmojiTag(entry)));
                matched = true;
            }
        }
        if (!matched) {
            return null;
        }
        matcher.appendTail(sb);
        return sb.toString();
    }

    /**
     * 按官方 {@code q61.k} / {@code EmojiTagJson} 规范构造单枚表情标签：
     * {@code <c0m_cvt j="uriEncode(json)"/>}。
     */
    static String formatEmojiTag(EmojiEntry entry) {
        String textValue = "[" + entry.name + "]";
        String json = "{\"text\":" + quoteJsonString(textValue)
                + ",\"type\":\"emoji\""
                + ",\"width\":" + entry.width
                + ",\"height\":" + entry.height
                + ",\"pid\":" + entry.picId + "}";
        return "<c0m_cvt j=\"" + uriEncode(json) + "\"/>";
    }

    // ------------------------------------------------------------------
    // 评论正文内联表情分词（COUI InlineTextContent & 原版 ImageSpan 共用）
    // ------------------------------------------------------------------

    /**
     * 将评论的 {@code richContent} / {@code content} 解析为内联文本与表情图片段：
     * <ul>
     *   <li>若 {@code richContent} 含 {@code <c0m_cvt j="..."/>} 标签，优先直解标签内的 {@code pid/width/height}，
     *       标签间隙文本继续匹配云端短码与经典小黄脸；</li>
     *   <li>否则扫描 {@code plainContent}（兜底 {@code richContent}）中的 {@code [名称]}，
     *       优先匹配云端字典，再匹配经典小黄脸；未命中的普通括号原样保留为纯文本。</li>
     * </ul>
     */
    public static List<TextSegment> parseInlineSegments(@Nullable String richContent,
                                                        @Nullable String plainContent,
                                                        @Nullable Map<String, EmojiEntry> cloudCatalog) {
        String safeRich = richContent == null ? "" : richContent;
        String safePlain = plainContent == null ? "" : plainContent;
        boolean hasRichTag = safeRich.contains("<c0m_cvt");
        String source = hasRichTag ? safeRich : (!safePlain.isEmpty() ? safePlain : safeRich);
        if (source.isEmpty()) {
            return Collections.emptyList();
        }
        if (!hasRichTag && !containsBracketCandidate(source)) {
            return Collections.singletonList(TextSegment.plain(source));
        }
        List<TextSegment> out = new ArrayList<>();
        if (hasRichTag) {
            Matcher tagMatcher = RICH_TAG_PATTERN.matcher(source);
            int lastEnd = 0;
            while (tagMatcher.find()) {
                if (tagMatcher.start() > lastEnd) {
                    appendClassicBracketSegments(source.substring(lastEnd, tagMatcher.start()), out);
                }
                TextSegment tagSeg = parseRichTagSegment(tagMatcher.group(1), tagMatcher.group(0));
                appendSegment(out, tagSeg);
                lastEnd = tagMatcher.end();
            }
            if (lastEnd < source.length()) {
                appendClassicBracketSegments(source.substring(lastEnd), out);
            }
        } else {
            appendClassicBracketSegments(source, out);
        }
        return out;
    }

    /**
     * 严格对齐官方评论区渲染规则：
     * - 云端表情（如 {@code [认可]}）必须来自 {@code richContent} 中的 {@code <c0m_cvt j="..."/>} 标签；
     * - 评论正文中的纯文本方括号仅解析 60 枚经典内置表情（{@code CLASSIC_MAP}），绝不把未带富文本标签的
     *   纯文本 {@code [认可]} 误渲染成云端贴图。
     */
    private static void appendClassicBracketSegments(String chunk, List<TextSegment> out) {
        if (chunk.isEmpty()) {
            return;
        }
        if (!containsBracketCandidate(chunk)) {
            appendSegment(out, TextSegment.plain(chunk));
            return;
        }
        Matcher m = BRACKET_TOKEN.matcher(chunk);
        int lastEnd = 0;
        while (m.find()) {
            String rawName = m.group(1);
            String key = rawName == null ? "" : rawName.trim();
            EmojiEntry entry = key.isEmpty() ? null : CLASSIC_MAP.get(key);
            if (entry != null && !entry.imageUrl.isEmpty()) {
                if (m.start() > lastEnd) {
                    appendSegment(out, TextSegment.plain(chunk.substring(lastEnd, m.start())));
                }
                appendSegment(out, TextSegment.classicEmoji(entry.shortcode(), entry.imageUrl));
                lastEnd = m.end();
            }
        }
        if (lastEnd < chunk.length()) {
            appendSegment(out, TextSegment.plain(chunk.substring(lastEnd)));
        }
    }

    private static TextSegment parseRichTagSegment(@Nullable String encodedJson, String rawTag) {
        if (encodedJson == null || encodedJson.isEmpty()) {
            return TextSegment.plain(rawTag);
        }
        try {
            JSONObject obj = new JSONObject(urlDecode(encodedJson));
            String type = obj.optString("type", "");
            String label = obj.optString("text", "").trim();
            long pid = obj.optLong("pid", 0L);
            if (pid <= 0L) {
                pid = obj.optLong("picId", 0L);
            }
            if ("emoji".equalsIgnoreCase(type) && pid > 0L) {
                int w = obj.optInt("width", DEFAULT_DIMENSION);
                int h = obj.optInt("height", DEFAULT_DIMENSION);
                String url = cloudPicUrl(pid, w, h, "jpg");
                String safeLabel = label.isEmpty() ? "[表情]" : label;
                return TextSegment.emoji(safeLabel, url, clampAspectRatio(w, h));
            }
            if (!label.isEmpty()) {
                return TextSegment.plain(label);
            }
        } catch (Exception ignored) {
            // 非标准标签降级保留原文
        }
        return TextSegment.plain(rawTag);
    }

    private static void appendSegment(List<TextSegment> out, TextSegment seg) {
        if (seg == null) {
            return;
        }
        if (!seg.isEmoji) {
            if (seg.text.isEmpty()) {
                return;
            }
            if (!out.isEmpty()) {
                TextSegment prev = out.get(out.size() - 1);
                if (!prev.isEmoji) {
                    out.set(out.size() - 1, TextSegment.plain(prev.text + seg.text));
                    return;
                }
            }
        }
        out.add(seg);
    }

    // ------------------------------------------------------------------
    // 输入框内联匹配、云端已含表情提取、光标插入与原子退格（双 UI 共用）
    // ------------------------------------------------------------------

    /**
     * 扫描草稿文本中的所有合法 {@code [名称]} 表情短码位置（优先匹配云端表情，其次经典小黄脸）。
     * 用于原版 {@code TextInputEditText} 内联渲染与 COUI {@code VisualTransformation}。
     */
    public static List<TokenMatch> findTokenMatches(@Nullable String text,
                                                    @Nullable Map<String, EmojiEntry> cloudCatalog) {
        if (!containsBracketCandidate(text)) {
            return Collections.emptyList();
        }
        List<TokenMatch> out = null;
        Matcher m = BRACKET_TOKEN.matcher(text);
        while (m.find()) {
            String rawName = m.group(1);
            String key = rawName == null ? "" : rawName.trim();
            if (key.isEmpty()) {
                continue;
            }
            EmojiEntry entry = null;
            if (cloudCatalog != null && !cloudCatalog.isEmpty()) {
                entry = cloudCatalog.get(key);
            }
            if (entry == null) {
                entry = CLASSIC_MAP.get(key);
            }
            if (entry != null && (entry.isVectorGlyph() || !entry.imageUrl.isEmpty())) {
                if (out == null) {
                    out = new ArrayList<>();
                }
                out.add(new TokenMatch(m.start(), m.end(), entry));
            }
        }
        return out == null ? Collections.<TokenMatch>emptyList() : Collections.unmodifiableList(out);
    }

    /**
     * 提取草稿文本中去重后的云端图片表情列表（不含已在输入框内联呈现的经典小黄脸，也不重复正文文字）。
     */
    public static List<EmojiEntry> extractUniqueCloudEmojis(
            @Nullable String text,
            @Nullable Map<String, EmojiEntry> cloudCatalog) {
        if (cloudCatalog == null || cloudCatalog.isEmpty() || !containsBracketCandidate(text)) {
            return Collections.emptyList();
        }
        Map<String, EmojiEntry> seen = null;
        Matcher m = BRACKET_TOKEN.matcher(text);
        while (m.find()) {
            String rawName = m.group(1);
            String key = rawName == null ? "" : rawName.trim();
            if (key.isEmpty()) {
                continue;
            }
            EmojiEntry entry = cloudCatalog.get(key);
            if (entry != null && entry.cloud && !entry.imageUrl.isEmpty()) {
                if (seen == null) {
                    seen = new LinkedHashMap<>();
                }
                if (!seen.containsKey(entry.name)) {
                    seen.put(entry.name, entry);
                }
            }
        }
        return seen == null ? Collections.<EmojiEntry>emptyList()
                : Collections.unmodifiableList(new ArrayList<>(seen.values()));
    }

    /** 在指定光标/选区处插入 {@code [名称]} 表情短码。 */
    public static EditResult insertEmojiToken(@Nullable String current, int selStart, int selEnd,
                                              String emojiName) {
        String base = current == null ? "" : current;
        String token = "[" + normalizeName(emojiName) + "]";
        int len = base.length();
        int start = selStart < 0 ? len : Math.max(0, Math.min(selStart, len));
        int end = selEnd < 0 ? start : Math.max(start, Math.min(selEnd, len));
        String next = base.substring(0, start) + token + base.substring(end);
        return new EditResult(next, start + token.length());
    }

    /**
     * 退格删除：若光标紧跟合法表情短码 {@code [xxx]} 则整枚原子删除，否则删 1 个 Unicode 字符。
     */
    public static EditResult deleteLastTokenOrChar(@Nullable String current, int cursor) {
        return deleteLastTokenOrChar(current, cursor, null);
    }

    /**
     * 带云端字典校验的退格删除：当提供 {@code cloudCatalog} 时，仅对已识别表情短码原子整枚删除，
     * 避免把普通文本如 {@code [Remix]} 整段误删；未提供字典时兼容任意方括号短码。
     */
    public static EditResult deleteLastTokenOrChar(@Nullable String current, int cursor,
                                                   @Nullable Map<String, EmojiEntry> cloudCatalog) {
        String base = current == null ? "" : current;
        int len = base.length();
        int pos = cursor < 0 ? len : Math.max(0, Math.min(cursor, len));
        if (pos == 0) {
            return new EditResult(base, 0);
        }
        if (cloudCatalog != null) {
            List<TokenMatch> matches = findTokenMatches(base, cloudCatalog);
            for (TokenMatch m : matches) {
                if (m.end == pos || (pos > m.start && pos < m.end)) {
                    String next = base.substring(0, m.start) + base.substring(m.end);
                    return new EditResult(next, m.start);
                }
            }
        } else if (base.charAt(pos - 1) == ']') {
            int open = base.lastIndexOf('[', pos - 2);
            if (open >= 0 && pos - open <= 26) {
                String inner = base.substring(open + 1, pos - 1);
                if (!inner.isEmpty() && inner.indexOf('[') < 0 && inner.indexOf(']') < 0
                        && inner.indexOf('\n') < 0 && inner.indexOf('\r') < 0) {
                    String next = base.substring(0, open) + base.substring(pos);
                    return new EditResult(next, open);
                }
            }
        }
        int cutStart = Character.offsetByCodePoints(base, pos, -1);
        String next = base.substring(0, cutStart) + base.substring(pos);
        return new EditResult(next, cutStart);
    }

    /**
     * 双 UI 共用的系统输入法原子退格与光标防误入修正：
     * <ol>
     *   <li>用户按系统键盘退格键删掉已识别表情短码的右括号 {@code ]}（或短码内部字符）时，
     *       自动升级为整枚原子删除，解决「系统输入法只删一个字符导致残缺短码」问题；</li>
     *   <li>用户点击移动光标落入已识别表情短码内部时，自动吸附到较近边界，避免把文字打进短码中间。</li>
     * </ol>
     * 无需修正时返回 {@code null}，调用方按原输入结果放行。
     */
    @Nullable
    public static EditResult resolveAtomicTextEdit(@Nullable String oldText,
                                                   int oldSelStart, int oldSelEnd,
                                                   @Nullable String newText,
                                                   int newSelStart, int newSelEnd,
                                                   @Nullable Map<String, EmojiEntry> cloudCatalog) {
        String prev = oldText == null ? "" : oldText;
        String next = newText == null ? "" : newText;
        if (prev.isEmpty() || !containsBracketCandidate(prev)) {
            return null;
        }
        List<TokenMatch> matches = findTokenMatches(prev, cloudCatalog);
        if (matches.isEmpty()) {
            return null;
        }
        // 情况 1：纯光标移动落入某枚表情短码内部 -> 吸附至较近边界
        if (prev.equals(next)) {
            if (newSelStart == newSelEnd) {
                for (TokenMatch m : matches) {
                    if (newSelStart > m.start && newSelStart < m.end) {
                        int snapped = (newSelStart - m.start) < (m.end - newSelStart)
                                ? m.start : m.end;
                        return new EditResult(next, snapped);
                    }
                }
            }
            return null;
        }
        // 情况 2：系统键盘单次退格删掉了某枚表情短码的末尾 ']'（或其中单字）
        if (oldSelStart == oldSelEnd && newSelStart == newSelEnd
                && prev.length() - next.length() == 1
                && newSelStart == oldSelStart - 1
                && newSelStart >= 0 && newSelStart < prev.length()) {
            boolean matchesSingleDelete =
                    next.regionMatches(0, prev, 0, newSelStart)
                            && next.regionMatches(newSelStart, prev, oldSelStart,
                                    prev.length() - oldSelStart);
            if (matchesSingleDelete) {
                for (TokenMatch m : matches) {
                    if (oldSelStart == m.end || (newSelStart >= m.start && newSelStart < m.end)) {
                        String cleaned = prev.substring(0, m.start) + prev.substring(m.end);
                        return new EditResult(cleaned, m.start);
                    }
                }
            }
        }
        return null;
    }

    // ------------------------------------------------------------------
    // JSON 解析、磁盘缓存与远端刷新
    // ------------------------------------------------------------------

    /**
     * 解析 {@code /api/social/emoji/bff/home/all} 响应 JSON 中的 {@code data.emojis} 列表。
     * 同名表情保留服务端顺序的首项（对应主包/新版素材）。
     */
    static Map<String, EmojiEntry> parseEmojiList(@Nullable JSONObject root) {
        if (root == null) {
            return Collections.emptyMap();
        }
        JSONObject data = root.optJSONObject("data");
        JSONArray emojis = data == null ? null : data.optJSONArray("emojis");
        if (emojis == null || emojis.length() == 0) {
            return Collections.emptyMap();
        }
        Map<String, EmojiEntry> result = new LinkedHashMap<>();
        for (int i = 0; i < emojis.length(); i++) {
            JSONObject item = emojis.optJSONObject(i);
            if (item == null) {
                continue;
            }
            String name = normalizeName(item.optString("name", ""));
            if (name.isEmpty()) {
                name = normalizeName(item.optString("emojiName", ""));
            }
            long picId = item.optLong("picId", 0L);
            if (picId <= 0L) {
                picId = item.optLong("emojiId", 0L);
            }
            if (name.isEmpty() || picId <= 0L) {
                continue;
            }
            if (!result.containsKey(name)) {
                int width = item.optInt("width", DEFAULT_DIMENSION);
                int height = item.optInt("height", DEFAULT_DIMENSION);
                String format = sanitizeFormat(item.optString("format", "jpg"));
                int vip = item.optInt("vip", -1);
                result.put(name, new EmojiEntry(name, picId, width, height, format, vip));
            }
        }
        return result.isEmpty() ? Collections.emptyMap() : Collections.unmodifiableMap(result);
    }

    /** 将字典序列化为紧凑 JSON 数组，便于持久化到私有 SharedPreferences。 */
    static String serializeCatalog(Map<String, EmojiEntry> catalog) {
        JSONArray arr = new JSONArray();
        for (EmojiEntry entry : catalog.values()) {
            try {
                JSONObject obj = new JSONObject();
                obj.put("n", entry.name);
                obj.put("p", entry.picId);
                obj.put("w", entry.width);
                obj.put("h", entry.height);
                obj.put("f", entry.format);
                obj.put("v", entry.vip);
                arr.put(obj);
            } catch (Exception ignored) {
                // 字段均为基础类型，不会抛异常
            }
        }
        return arr.toString();
    }

    /** 从紧凑缓存 JSON（兼容 v1 与 v2）反序列化云端表情字典。 */
    static Map<String, EmojiEntry> deserializeCatalog(@Nullable String raw) {
        if (raw == null || raw.trim().isEmpty()) {
            return Collections.emptyMap();
        }
        try {
            JSONArray arr = new JSONArray(raw);
            if (arr.length() == 0) {
                return Collections.emptyMap();
            }
            Map<String, EmojiEntry> result = new LinkedHashMap<>();
            for (int i = 0; i < arr.length(); i++) {
                JSONObject obj = arr.optJSONObject(i);
                if (obj == null) {
                    continue;
                }
                String name = normalizeName(obj.optString("n", ""));
                long picId = obj.optLong("p", 0L);
                if (name.isEmpty() || picId <= 0L || result.containsKey(name)) {
                    continue;
                }
                int width = obj.optInt("w", DEFAULT_DIMENSION);
                int height = obj.optInt("h", DEFAULT_DIMENSION);
                String format = sanitizeFormat(obj.optString("f", "jpg"));
                int vip = obj.optInt("v", -1);
                result.put(name, new EmojiEntry(name, picId, width, height, format, vip));
            }
            return result.isEmpty() ? Collections.emptyMap() : Collections.unmodifiableMap(result);
        } catch (Exception e) {
            return Collections.emptyMap();
        }
    }

    /**
     * 非阻塞读取当前已缓存的云端表情字典（不触发网络请求，主线程可安全调用）。
     */
    public static Map<String, EmojiEntry> peekCloudCatalog(@Nullable Context context) {
        if (!memCatalog.isEmpty()) {
            return memCatalog;
        }
        if (!diskLoaded && context != null) {
            synchronized (REFRESH_LOCK) {
                if (!diskLoaded) {
                    loadFromDiskLocked(context);
                    diskLoaded = true;
                }
            }
        }
        return memCatalog;
    }

    /**
     * 后台加载或刷新完整云端表情字典（含 VIP 分组与格式字段，供表情面板与内联渲染使用）。
     */
    public static Map<String, EmojiEntry> loadCloudCatalog(@Nullable Context context,
                                                           @Nullable Http.CancelToken token) {
        return getCatalog(context, token, true);
    }

    private static Map<String, EmojiEntry> getCatalog(@Nullable Context context,
                                                      @Nullable Http.CancelToken token,
                                                      boolean requireV2Meta) {
        long now = System.currentTimeMillis();
        Map<String, EmojiEntry> current = memCatalog;
        if (!current.isEmpty()
                && now - memUpdatedAtMs < CACHE_TTL_MS
                && (!requireV2Meta || memHasV2Meta)) {
            return current;
        }
        synchronized (REFRESH_LOCK) {
            now = System.currentTimeMillis();
            if (!diskLoaded && context != null) {
                loadFromDiskLocked(context);
                diskLoaded = true;
            }
            if (!memCatalog.isEmpty()
                    && now - memUpdatedAtMs < CACHE_TTL_MS
                    && (!requireV2Meta || memHasV2Meta)) {
                return memCatalog;
            }
            if (context == null) {
                return memCatalog;
            }
            if (lastFailAtMs > 0L && now - lastFailAtMs < FAIL_BACKOFF_MS) {
                return memCatalog;
            }
            Map<String, EmojiEntry> fetched = fetchRemote(context, token);
            if (!fetched.isEmpty()) {
                memCatalog = fetched;
                memUpdatedAtMs = System.currentTimeMillis();
                memHasV2Meta = true;
                lastFailAtMs = 0L;
                saveToDisk(context, fetched, memUpdatedAtMs);
                Log.d(TAG, "已刷新云端评论表情字典：" + fetched.size() + " 项");
            } else {
                lastFailAtMs = System.currentTimeMillis();
            }
            return memCatalog;
        }
    }

    private static void loadFromDiskLocked(Context context) {
        try {
            SharedPreferences sp = prefs(context);
            String rawV2 = sp.getString(KEY_CATALOG_JSON_V2, "");
            long updatedAt = sp.getLong(KEY_UPDATED_AT, 0L);
            if (!rawV2.isEmpty()) {
                Map<String, EmojiEntry> loaded = deserializeCatalog(rawV2);
                if (!loaded.isEmpty()) {
                    memCatalog = loaded;
                    memUpdatedAtMs = updatedAt;
                    memHasV2Meta = true;
                    return;
                }
            }
            String rawV1 = sp.getString(KEY_CATALOG_JSON_V1, "");
            Map<String, EmojiEntry> loadedV1 = deserializeCatalog(rawV1);
            if (!loadedV1.isEmpty()) {
                memCatalog = loadedV1;
                memUpdatedAtMs = updatedAt;
                memHasV2Meta = false;
            }
        } catch (Exception e) {
            Log.d(TAG, "读取本地表情缓存失败：" + e.getMessage());
        }
    }

    private static void saveToDisk(Context context, Map<String, EmojiEntry> catalog, long updatedAt) {
        try {
            String serialized = serializeCatalog(catalog);
            prefs(context).edit()
                    .putString(KEY_CATALOG_JSON_V2, serialized)
                    .putString(KEY_CATALOG_JSON_V1, serialized)
                    .putLong(KEY_UPDATED_AT, updatedAt)
                    .apply();
        } catch (Exception e) {
            Log.d(TAG, "写入本地表情缓存失败：" + e.getMessage());
        }
    }

    private static Map<String, EmojiEntry> fetchRemote(Context context,
                                                       @Nullable Http.CancelToken token) {
        Http.CancelToken safeToken = token != null ? token : new Http.CancelToken();
        try {
            JSONObject root = NetEaseEapi.post(EMOJI_ALL_PATH, new JSONObject(),
                    WikiPrefs.deviceId(context), WikiPrefs.cookie(context), safeToken);
            if (root != null && root.optInt("code", -1) == 200) {
                Map<String, EmojiEntry> parsed = parseEmojiList(root);
                if (!parsed.isEmpty()) {
                    return parsed;
                }
            }
            Log.d(TAG, "EAPI 拉取云端表情字典返回异常：" + (root == null ? "null" : root.optInt("code", -1)));
        } catch (Exception e) {
            Log.d(TAG, "EAPI 拉取云端表情字典失败：" + e.getMessage());
        }
        try {
            JSONObject root = NetEaseWeApi.post(EMOJI_ALL_PATH, new JSONObject(),
                    WikiPrefs.cookie(context), safeToken);
            if (root != null && root.optInt("code", -1) == 200) {
                return parseEmojiList(root);
            }
        } catch (Exception e) {
            Log.d(TAG, "WEAPI 兜底拉取云端表情字典失败：" + e.getMessage());
        }
        return Collections.emptyMap();
    }

    private static SharedPreferences prefs(Context context) {
        return context.getApplicationContext()
                .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
    }

    // ------------------------------------------------------------------
    // NOS 图片地址构造与编码工具（纯 Java 实现，兼容 JVM 单测与 API 26+）
    // ------------------------------------------------------------------

    /** 按网易云 NOS 规则计算 64 位 {@code picId} 的 URL 签名段。 */
    public static String encryptPicId(long picId) {
        byte[] bytes = String.valueOf(picId).getBytes(StandardCharsets.US_ASCII);
        for (int i = 0; i < bytes.length; i++) {
            bytes[i] = (byte) (bytes[i] ^ NOS_ID_KEY[i % NOS_ID_KEY.length]);
        }
        try {
            byte[] md5 = MessageDigest.getInstance("MD5").digest(bytes);
            return base64UrlSafe(md5);
        } catch (Exception e) {
            return "";
        }
    }

    /** 根据云端表情 {@code picId} 与宽高构造网易云 CDN 地址（非方图自动附加等比缩放参数）。 */
    public static String cloudPicUrl(long picId, int width, int height, @Nullable String format) {
        if (picId <= 0L) {
            return "";
        }
        String enc = encryptPicId(picId);
        if (enc.isEmpty()) {
            return "";
        }
        String base = "https://p1.music.126.net/" + enc + "/" + picId + "." + sanitizeFormat(format);
        if (width > 0 && height > 0 && Math.abs(width - height) > Math.max(width, height) / 10) {
            int targetH = 128;
            int targetW = Math.max(64, Math.min(480, Math.round(targetH * (float) width / (float) height)));
            return base + "?param=" + targetW + "y" + targetH;
        }
        return base;
    }

    private static float clampAspectRatio(int width, int height) {
        if (width <= 0 || height <= 0) {
            return 1f;
        }
        float ratio = (float) width / (float) height;
        return Math.max(1f, Math.min(3.6f, ratio));
    }

    private static String sanitizeFormat(@Nullable String raw) {
        if (raw == null) {
            return "jpg";
        }
        String lower = raw.trim().toLowerCase(Locale.ROOT);
        if ("png".equals(lower) || "webp".equals(lower) || "gif".equals(lower) || "jpg".equals(lower)) {
            return lower;
        }
        return "jpg";
    }

    private static String base64UrlSafe(byte[] input) {
        char[] table = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-_".toCharArray();
        StringBuilder sb = new StringBuilder(((input.length + 2) / 3) * 4);
        int i = 0;
        while (i < input.length) {
            int b0 = input[i++] & 0xFF;
            int b1 = i < input.length ? (input[i++] & 0xFF) : -1;
            int b2 = i < input.length ? (input[i++] & 0xFF) : -1;
            sb.append(table[b0 >> 2]);
            if (b1 < 0) {
                sb.append(table[(b0 & 0x03) << 4]);
                sb.append("==");
            } else if (b2 < 0) {
                sb.append(table[((b0 & 0x03) << 4) | (b1 >> 4)]);
                sb.append(table[(b1 & 0x0F) << 2]);
                sb.append('=');
            } else {
                sb.append(table[((b0 & 0x03) << 4) | (b1 >> 4)]);
                sb.append(table[((b1 & 0x0F) << 2) | (b2 >> 6)]);
                sb.append(table[b2 & 0x3F]);
            }
        }
        return sb.toString();
    }

    private static String normalizeName(@Nullable String raw) {
        if (raw == null) {
            return "";
        }
        String trimmed = raw.trim();
        if (trimmed.length() >= 2 && trimmed.startsWith("[") && trimmed.endsWith("]")) {
            trimmed = trimmed.substring(1, trimmed.length() - 1).trim();
        }
        return trimmed;
    }

    /** 与 Android {@code Uri.encode(String)} 一致的百分号编码（RFC 2396 非保留字符不转义，其余转大写 %XX）。 */
    static String uriEncode(String input) {
        byte[] bytes = input.getBytes(StandardCharsets.UTF_8);
        StringBuilder sb = new StringBuilder(bytes.length * 2);
        char[] hex = "0123456789ABCDEF".toCharArray();
        for (byte b : bytes) {
            int c = b & 0xFF;
            if ((c >= 'A' && c <= 'Z')
                    || (c >= 'a' && c <= 'z')
                    || (c >= '0' && c <= '9')
                    || c == '_' || c == '-' || c == '!' || c == '.'
                    || c == '~' || c == '\'' || c == '(' || c == ')' || c == '*') {
                sb.append((char) c);
            } else {
                sb.append('%').append(hex[(c >> 4) & 0x0F]).append(hex[c & 0x0F]);
            }
        }
        return sb.toString();
    }

    /** 纯 Java UTF-8 百分号解码（不将 {@code +} 误转为空格，用于解析 {@code c0m_cvt} 的 JSON）。 */
    static String urlDecode(String encoded) {
        int len = encoded.length();
        byte[] buf = new byte[len];
        int out = 0;
        for (int i = 0; i < len; i++) {
            char ch = encoded.charAt(i);
            if (ch == '%' && i + 2 < len) {
                int hi = hexDigit(encoded.charAt(i + 1));
                int lo = hexDigit(encoded.charAt(i + 2));
                if (hi >= 0 && lo >= 0) {
                    buf[out++] = (byte) ((hi << 4) | lo);
                    i += 2;
                    continue;
                }
            }
            byte[] utf8 = String.valueOf(ch).getBytes(StandardCharsets.UTF_8);
            if (out + utf8.length > buf.length) {
                byte[] grown = new byte[Math.max(buf.length * 2, out + utf8.length)];
                System.arraycopy(buf, 0, grown, 0, out);
                buf = grown;
            }
            System.arraycopy(utf8, 0, buf, out, utf8.length);
            out += utf8.length;
        }
        return new String(buf, 0, out, StandardCharsets.UTF_8);
    }

    private static int hexDigit(char c) {
        if (c >= '0' && c <= '9') return c - '0';
        if (c >= 'a' && c <= 'f') return c - 'a' + 10;
        if (c >= 'A' && c <= 'F') return c - 'A' + 10;
        return -1;
    }

    private static String quoteJsonString(String value) {
        StringBuilder sb = new StringBuilder(value.length() + 4);
        sb.append('"');
        for (int i = 0; i < value.length(); i++) {
            char ch = value.charAt(i);
            switch (ch) {
                case '"':
                    sb.append("\\\"");
                    break;
                case '\\':
                    sb.append("\\\\");
                    break;
                case '\b':
                    sb.append("\\b");
                    break;
                case '\f':
                    sb.append("\\f");
                    break;
                case '\n':
                    sb.append("\\n");
                    break;
                case '\r':
                    sb.append("\\r");
                    break;
                case '\t':
                    sb.append("\\t");
                    break;
                default:
                    if (ch < 0x20) {
                        sb.append(String.format(Locale.US, "\\u%04x", (int) ch));
                    } else {
                        sb.append(ch);
                    }
                    break;
            }
        }
        sb.append('"');
        return sb.toString();
    }
}
