package com.auramusic.wiki.classic;

import android.content.Context;
import android.util.Log;

import androidx.annotation.Nullable;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 网易易盾反作弊 Token（checkToken / X-antiCheatToken）获取。
 *
 * <p>2026 年起，网易云把「评论、收藏、关注、私信」等写操作接到了易盾人机校验上：
 * 第三方客户端即使 Cookie 完全正确，缺少反作弊 Token 也会被伪装成
 * {@code 250「您的操作过于频繁，请稍后再试」} 拒绝——这不是真的频控，
 * 所以等多久都不会恢复，换 IP / 换加密通道也没用。
 *
 * <p>官方客户端每次写操作前都会请求一次易盾的 Token 注册端点，拿到一枚短时效 Token：
 * <pre>GET https://ac.dun.163yun.com/v3/b?pn=YD00000558929251
 * → null([200,1795595396576,"u+gBOHMKOLVBFFRUVVbZHEZT8044cr0R"])</pre>
 * 随后这枚 Token 会作为 {@code X-antiCheatToken} 请求头（App 通道）或
 * {@code checkToken} 字段（网页通道）随请求发出。
 *
 * <p>Token 与账号无关、只与易盾业务号有关，因此不需要携带 Cookie；
 * 但它会过期，这里只缓存 {@value #TTL_MS} 毫秒，保证一次评论的多次尝试共用同一枚，
 * 又不会把过期 Token 发出去。
 */
final class NetEaseGuard {

    private static final String TAG = "NetEaseGuard";
    /** 网易云音乐 Android 客户端对应的易盾业务号 */
    private static final String TOKEN_URL = "https://ac.dun.163yun.com/v3/b?pn=YD00000558929251";
    private static final String UA = NetEaseEapi.UA;

    /** 缓存时长：足够覆盖一次写操作的多通道尝试，又远小于 Token 的实际有效期。 */
    private static final long TTL_MS = 60_000L;

    /** 响应形如 {@code null([200,<时间戳>,"<Token>"])}。 */
    private static final Pattern JSONP =
            Pattern.compile("\\[\\s*(\\d+)\\s*,\\s*\\d+\\s*,\\s*\"([^\"]+)\"\\s*]");

    private static String cached = "";
    private static long cachedAt;

    private NetEaseGuard() {
    }

    /** 解析易盾 JSONP 响应体；仅当状态码为 200 且 Token 非空时返回 Token，否则返回空串。 */
    static String parseToken(String body) {
        if (body == null || body.isEmpty()) {
            return "";
        }
        Matcher matcher = JSONP.matcher(body);
        if (matcher.find() && "200".equals(matcher.group(1))) {
            String tok = matcher.group(2);
            return tok == null ? "" : tok.trim();
        }
        return "";
    }

    /**
     * 写请求被服务端拒绝（尤其 code=250）后立即使当前缓存的易盾 Token 失效，
     * 避免兜底通道或下一次重试继续复用已被消费/拒单的旧 Token。
     */
    static synchronized void invalidate() {
        cached = "";
        cachedAt = 0L;
    }

    /**
     * 优先通过隐式 WebView 易盾 Watchman SDK 实时生成一次性 {@code checkToken}（约 170 字符、不缓存）；
     * 当缺少 {@code context} 或 Watchman 初始化/取码失败时，降级到 {@code /v3/b} 引导端点。
     */
    static String checkToken(@Nullable Context context, Http.CancelToken token) {
        if (context != null) {
            String watchman = NetEaseWatchman.acquireToken(context, token);
            if (!watchman.isEmpty()) {
                return watchman;
            }
        }
        return checkToken(token);
    }

    /**
     * 取一枚可用的反作弊 Token（无 Context 降级入口）。
     *
     * <p>失败时返回空串：调用方应继续发起请求（服务端对未触发风控的账号仍可能放行），
     * 而不是把「拿不到 Token」当成致命错误。
     */
    static synchronized String checkToken(Http.CancelToken token) {
        long now = System.currentTimeMillis();
        if (!cached.isEmpty() && now - cachedAt < TTL_MS) {
            return cached;
        }
        try {
            // 单独设短超时：取不到 Token 也不该把写操作拖到 8 秒的连接超时
            String body = Http.get(TOKEN_URL, UA, null, null, token, 3000, 3000, 64 * 1024);
            String parsed = parseToken(body);
            if (!parsed.isEmpty()) {
                cached = parsed;
                cachedAt = now;
                Log.d(TAG, "已获取反作弊 Token（长度 " + cached.length() + "）");
                return cached;
            }
            Log.w(TAG, "反作弊 Token 响应异常：" + brief(body));
        } catch (Exception e) {
            Log.w(TAG, "获取反作弊 Token 失败：" + e.getMessage());
        }
        return "";
    }

    private static String brief(String text) {
        if (text == null) {
            return "";
        }
        String trimmed = text.trim();
        return trimmed.length() <= 120 ? trimmed : trimmed.substring(0, 120) + "…";
    }
}
