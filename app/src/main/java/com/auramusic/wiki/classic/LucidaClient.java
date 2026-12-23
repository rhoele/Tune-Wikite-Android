package com.auramusic.wiki.classic;

import android.webkit.CookieManager;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedOutputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * lucida.to 客户端（对齐官方接口技术报告 + Jude-A/lucidadl 的调用方式）。
 *
 * <p>所有业务端点都必须经过 <b>统一入口</b> {@code /api/load?url=<内层路径>}；
 * 直接把内层路径当普通 URL 请求会失败。标准链路为：
 * <ol>
 *   <li>元数据：{@code /api/fetch/metadata} → 曲目信息与封面；</li>
 *   <li>建任务：POST {@code /api/fetch/stream/v2} → {@code handoff} + {@code server}；</li>
 *   <li>轮询：{@code https://<server>.lucida.to/api/fetch/request/<handoff>}；</li>
 *   <li>取文件：同一路径加 {@code /download}。</li>
 * </ol>
 *
 * <p>该服务经常返回「HTTP 200 空壳 JSON」，因此成功判定必须是
 * <b>合法 JSON 且包含 success 字段</b>，下载环节还必须校验 Content-Type 不是 HTML。
 * 建任务失败按 2s / 4s 重试三次。
 */
final class LucidaClient {

    private static final String BASE = "https://lucida.to";
    /** 官方镜像域列表：主站 lucida.to 遇到后端异常（如 Cannot read properties of undefined）时自动切换 lucida.su */
    private static final String[] BASES = {"https://lucida.to", "https://lucida.su"};
    private static final String[] HOSTS = {"lucida.to", "lucida.su"};
    private static final int CONNECT_TIMEOUT = 15000;
    private static final int READ_TIMEOUT = 60000;
    private static final long POLL_TIMEOUT_MS = 4 * 60 * 1000L;
    private static final long POLL_STALL_TIMEOUT_MS = 90_000L;
    private static final int MAX_POLL_CONSECUTIVE_ERRORS = 5;
    private static final long MIRROR_COOLDOWN_MS = 10 * 60 * 1000L;
    private static volatile long mirrorUnavailableUntilMs = 0L;
    private static final Pattern RETRY_AFTER_MARKER = Pattern.compile("\\[retry-after=(\\d+)\\]");
    private static final Pattern HTTP_CODE_PREFIX = Pattern.compile("(?:HTTP|下载失败 HTTP)\\s+(\\d{3})");
    private static final java.util.regex.Pattern TOKEN_PRIMARY = java.util.regex.Pattern.compile(
            "[\"']?primary[\"']?\\s*:\\s*\"([^\"]+)\"");
    private static final java.util.regex.Pattern TOKEN_SECONDARY = java.util.regex.Pattern.compile(
            "[\"']?secondary[\"']?\\s*:\\s*\"([^\"]+)\"");
    private static final java.util.regex.Pattern TOKEN_EXPIRY = java.util.regex.Pattern.compile(
            "[\"']?expiry[\"']?\\s*:\\s*(\\d{10,})");
    private static final java.util.regex.Pattern CANONICAL_SC_URL = java.util.regex.Pattern.compile(
            "\"url\"\\s*:\\s*\"(https://soundcloud\\.com/[^\"]+)\"");

    private static final String FALLBACK_UA = "Mozilla/5.0 (Linux; Android 14) "
            + "AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36";

    interface Transport {
        String request(String method, String url, String body) throws IOException;

        default String request(String method, String url, String body, boolean isNavigation,
                               AtomicBoolean cancelled) throws IOException {
            return request(method, url, body);
        }

        Downloaded download(String url, File dir, Progress progress,
                            AtomicBoolean cancelled) throws IOException;
    }

    /** 浏览器通道下载好的临时文件与其 MIME 类型（扩展名由调用方按类型决定） */
    static final class Downloaded {
        final File file;
        final String contentType;

        Downloaded(File file, String contentType) {
            this.file = file;
            this.contentType = contentType;
        }
    }

    /**
     * 浏览器通道按线程隔离。
     *
     * <p>整个下载流程（建任务 → 轮询 → 取文件）都在调用线程里同步执行，用 ThreadLocal 后
     * 两个下载任务并发时不会互相清掉对方的通道（此前是全局静态字段）。
     */
    private static final ThreadLocal<Transport> TRANSPORT = new ThreadLocal<>();

    /** 注入 / 清除当前线程的浏览器通道；为 {@code null} 时回到原生 HTTP 栈 */
    static void setTransport(Transport value) {
        if (value == null) {
            TRANSPORT.remove();
        } else {
            TRANSPORT.set(value);
        }
    }

    private static Transport transport() {
        return TRANSPORT.get();
    }

    /**
     * 是否是 Cloudflare 挑战（403 / 带挑战特征的 503 / cf-mitigated）。
     *
     * <p>后端过载时返回的普通 JSON 503 不再误判为浏览器挑战，避免盲目拉起 WebView。
     */
    static boolean isChallenge(Throwable error) {
        String message = error == null ? "" : error.getMessage();
        if (message == null || message.isEmpty()) {
            return false;
        }
        String lower = message.toLowerCase(Locale.ROOT);
        boolean hasCfMarker = lower.contains("cf-mitigated")
                || lower.contains("just a moment")
                || lower.contains("attention required")
                || lower.contains("challenges.cloudflare.com")
                || lower.contains("__cf_chl_")
                || lower.contains("cf-browser-verification")
                || lower.contains("enable javascript and cookies");
        if (hasCfMarker) {
            return true;
        }
        boolean is403 = message.startsWith("HTTP 403") || message.startsWith("下载失败 HTTP 403");
        if (is403) {
            boolean looksLikeJsonApiError = lower.contains("{\"success\":false")
                    || lower.contains("\"error\":");
            return !looksLikeJsonApiError;
        }
        boolean is503 = message.startsWith("HTTP 503") || message.startsWith("下载失败 HTTP 503");
        if (is503) {
            boolean looksLikeJsonApiError = lower.contains("{\"success\":false")
                    || lower.contains("\"error\":");
            return !looksLikeJsonApiError;
        }
        return false;
    }

    static boolean isRateLimited(Throwable error) {
        String message = error == null ? "" : error.getMessage();
        return message != null && (message.startsWith("HTTP 429")
                || message.startsWith("下载失败 HTTP 429"));
    }

    static boolean isMirrorDownError(Throwable error) {
        if (error == null) {
            return false;
        }
        String message = error.getMessage();
        if (message == null) {
            return false;
        }
        Matcher m = HTTP_CODE_PREFIX.matcher(message);
        if (m.find()) {
            try {
                int code = Integer.parseInt(m.group(1));
                if (code == 502 || code == 504 || (code >= 520 && code <= 526)) {
                    return true;
                }
            } catch (Exception ignored) {
                // ignore
            }
        }
        String lower = message.toLowerCase(Locale.ROOT);
        return lower.contains("timed out")
                || lower.contains("timeout")
                || lower.contains("超时")
                || lower.contains("failed to connect")
                || lower.contains("unable to resolve host")
                || lower.contains("connection refused")
                || lower.contains("connection reset");
    }

    static void resetMirrorCooldown() {
        mirrorUnavailableUntilMs = 0L;
    }

    static void markMirrorUnavailable() {
        mirrorUnavailableUntilMs = System.currentTimeMillis() + MIRROR_COOLDOWN_MS;
    }

    static boolean isMirrorCoolingDown() {
        return System.currentTimeMillis() < mirrorUnavailableUntilMs;
    }

    static long retryAfterMs(Throwable error) {
        String message = error == null ? "" : error.getMessage();
        if (message != null) {
            Matcher m = RETRY_AFTER_MARKER.matcher(message);
            if (m.find()) {
                try {
                    long sec = Long.parseLong(m.group(1));
                    return Math.max(1000L, Math.min(8000L, sec * 1000L));
                } catch (Exception ignored) {
                    // 回退默认等待
                }
            }
        }
        return 3000L;
    }

    static boolean isFatalPollError(Throwable error) {
        if (isChallenge(error)) {
            return true;
        }
        String message = error == null ? "" : error.getMessage();
        if (message == null) {
            return false;
        }
        return message.startsWith("HTTP 404") || message.startsWith("HTTP 410")
                || message.startsWith("HTTP 400")
                || message.contains("已取消")
                || message.contains("浏览器通道已关闭");
    }

    private static void applyHeaders(HttpURLConnection conn, String urlStr, boolean isNavigation) {
        String ua = CronetHttp.defaultUserAgent();
        conn.setRequestProperty("User-Agent", ua != null && !ua.isEmpty() ? ua : FALLBACK_UA);
        conn.setRequestProperty("Accept-Language", "zh-CN,zh;q=0.9,en;q=0.8");
        String baseOrigin = CronetHttp.baseOriginOf(urlStr);
        if (isNavigation) {
            conn.setRequestProperty("Accept",
                    "text/html,application/xhtml+xml,application/xml;q=0.9,image/avif,image/webp,*/*;q=0.8");
            conn.setRequestProperty("Sec-Fetch-Site", "none");
            conn.setRequestProperty("Sec-Fetch-Mode", "navigate");
            conn.setRequestProperty("Sec-Fetch-User", "?1");
            conn.setRequestProperty("Sec-Fetch-Dest", "document");
            conn.setRequestProperty("Upgrade-Insecure-Requests", "1");
        } else {
            conn.setRequestProperty("Referer", baseOrigin + "/");
            conn.setRequestProperty("Accept", "*/*");
            conn.setRequestProperty("Origin", baseOrigin);
            conn.setRequestProperty("Sec-Fetch-Site", CronetHttp.secFetchSiteOf(urlStr, baseOrigin));
            conn.setRequestProperty("Sec-Fetch-Mode", "cors");
            conn.setRequestProperty("Sec-Fetch-Dest", "empty");
        }
        try {
            String cookie = CookieManager.getInstance().getCookie(urlStr);
            if (cookie != null && !cookie.isEmpty()) {
                conn.setRequestProperty("Cookie", cookie);
            }
        } catch (Throwable ignored) {
            // 单元测试或无 WebView 环境忽略
        }
    }

    private static void saveResponseCookies(String urlStr, HttpURLConnection conn) {
        try {
            Map<String, List<String>> headers = conn.getHeaderFields();
            if (headers == null) {
                return;
            }
            CookieManager cm = CookieManager.getInstance();
            boolean changed = false;
            for (Map.Entry<String, List<String>> entry : headers.entrySet()) {
                if (entry.getKey() != null && "set-cookie".equalsIgnoreCase(entry.getKey())
                        && entry.getValue() != null) {
                    for (String val : entry.getValue()) {
                        if (val != null && !val.isEmpty()) {
                            cm.setCookie(urlStr, val);
                            changed = true;
                        }
                    }
                }
            }
            if (changed) {
                cm.flush();
            }
        } catch (Throwable ignored) {
            // 单元测试或无 WebView 环境忽略
        }
    }

    private LucidaClient() {
    }

    interface Progress {
        void onStatus(String text);

        void onPercent(int percent);

        default void onTransfer(long done, long total, long bytesPerSec) {
        }
    }

    static final class Track {
        String title = "";
        String artist = "";
        long durationMs;
        String url = "";
        String coverUrl = "";
        String account = "";
        String service = "";
    }

    /** 与 lucida 前端的 downscale 取值一致；顺序即下拉菜单顺序。 */
    static final String[] FORMATS = {
            "m4a-aac-320", "m4a-aac-256", "m4a-aac-192", "mp3-320", "mp3-192",
            "original", "flac-16", "wav", "opus-96", "bitcrush"
    };

    static String formatLabel(String value) {
        switch (value) {
            case "original":
                return "original（AAC 256，非无损）";
            case "wav":
                return "wav（16 bit PCM）";
            case "flac-16":
                return "flac-16（无损压缩）";
            case "bitcrush":
                return "bitcrush（约 8 kbps，刻意降质）";
            case "opus-96":
                return "opus-96";
            case "m4a-aac-320":
                return "m4a-aac-320";
            case "m4a-aac-256":
                return "m4a-aac-256";
            case "m4a-aac-192":
                return "m4a-aac-192";
            case "mp3-320":
                return "mp3-320";
            case "mp3-192":
                return "mp3-192";
            default:
                return value;
        }
    }

    /** 取元数据；失败按 2s / 4s 重试三次。 */
    static Track metadata(String pageUrl) throws IOException {
        String inner = "/api/fetch/metadata?url=" + enc(pageUrl);
        IOException last = null;
        for (int attempt = 0; attempt < 3; attempt++) {
            try {
                JSONObject root = new JSONObject(request("GET", loadUrl(inner), null));
                if (!root.optBoolean("success", false)) {
                    throw new IOException("服务返回失败：" + root.optString("error", "空响应"));
                }
                Track track = new Track();
                track.title = root.optString("title", "");
                track.url = root.optString("url", pageUrl);
                track.durationMs = root.optLong("durationMs", 0);
                JSONArray artists = root.optJSONArray("artists");
                if (artists != null && artists.length() > 0) {
                    StringBuilder sb = new StringBuilder();
                    for (int i = 0; i < artists.length(); i++) {
                        JSONObject a = artists.optJSONObject(i);
                        if (a == null) {
                            continue;
                        }
                        if (sb.length() > 0) {
                            sb.append(", ");
                        }
                        sb.append(a.optString("name", ""));
                    }
                    track.artist = sb.toString();
                }
                JSONArray covers = root.optJSONArray("coverArtwork");
                if (covers != null && covers.length() > 0) {
                    JSONObject c = covers.optJSONObject(0);
                    if (c != null) {
                        track.coverUrl = c.optString("url", "");
                    }
                }
                JSONObject stats = root.optJSONObject("stats");
                if (stats != null) {
                    track.account = stats.optString("account", "");
                    track.service = stats.optString("service", "");
                }
                return track;
            } catch (Exception e) {
                last = e instanceof IOException ? (IOException) e
                        : new IOException("响应解析失败", e);
                sleep(2000L * (attempt + 1));
            }
        }
        throw last == null ? new IOException("元数据请求失败") : last;
    }

    /**
     * 建任务并轮询到完成，最后把文件流式写入 {@code dir}。
     *
     * @return 已落盘的音频文件
     */
    static File download(String pageUrl, String downscale, String account, String title,
                         File dir, Progress progress) throws IOException {
        return download(pageUrl, downscale, account, title, dir, progress, null);
    }

    /** 规范化 SoundCloud 链接：去移动端子域与无用追踪参数（保留私密曲目 /s-xxx 路径）。 */
    static String sanitizeTrackUrl(String raw) {
        if (raw == null) {
            return "";
        }
        String url = raw.trim();
        url = url.replaceFirst("^https?://m\\.soundcloud\\.com/", "https://soundcloud.com/");
        int q = url.indexOf('?');
        if (q > 0 && url.contains("soundcloud.com/")) {
            url = url.substring(0, q);
        }
        int hash = url.indexOf('#');
        if (hash > 0 && url.contains("soundcloud.com/")) {
            url = url.substring(0, hash);
        }
        return url;
    }

    /** 从 Lucida 前端落地页提取一次有效的防滥用令牌（primary/secondary/expiry）与规范链接。 */
    private static final class PageSession {
        String primary;
        String secondary;
        Long expiry;
        String canonicalUrl;
    }

    private static PageSession fetchPageSession(String base, String trackUrl,
                                                boolean failFastMirror,
                                                AtomicBoolean cancelled) throws IOException {
        PageSession session = new PageSession();
        try {
            String url = base + "/?url=" + enc(trackUrl) + "&country=auto";
            String html = request("GET", url, null, true, cancelled);
            if (html == null || html.isEmpty()) {
                return session;
            }
            java.util.regex.Matcher m1 = TOKEN_PRIMARY.matcher(html);
            if (m1.find()) {
                session.primary = m1.group(1);
            }
            java.util.regex.Matcher m2 = TOKEN_SECONDARY.matcher(html);
            if (m2.find()) {
                session.secondary = m2.group(1);
            }
            java.util.regex.Matcher m3 = TOKEN_EXPIRY.matcher(html);
            if (m3.find()) {
                session.expiry = Long.parseLong(m3.group(1));
            }
            java.util.regex.Matcher m4 = CANONICAL_SC_URL.matcher(html);
            if (m4.find()) {
                session.canonicalUrl = sanitizeTrackUrl(m4.group(1).replace("\\/", "/"));
            }
        } catch (IOException e) {
            if ((cancelled != null && cancelled.get()) || isChallenge(e) || isRateLimited(e)
                    || (failFastMirror && isMirrorDownError(e))) {
                throw e;
            }
            // 普通页面解析异常降级为空令牌，不阻断后续建任务
        } catch (Exception ignored) {
            // 页面令牌提取失败时降级为空令牌，不阻断原有链路
        }
        return session;
    }

    /**
     * 建任务并轮询到完成，最后把文件流式写入 {@code dir}。
     *
     * @param cancelled 取消信号（可为 null）：置位后在轮询与取文件阶段尽快退出
     * @return 已落盘的音频文件
     */
    static File download(String pageUrl, String downscale, String account, String title,
                         File dir, Progress progress,
                         AtomicBoolean cancelled) throws IOException {
        if (!dir.isDirectory() && !dir.mkdirs()) {
            throw new IOException("无法创建下载目录");
        }
        String cleanUrl = sanitizeTrackUrl(pageUrl);
        String handoff = null;
        String server = null;
        String activeHost = HOSTS[0];
        IOException lastError = null;
        IOException firstChallenge = null;
        boolean usingBrowser = transport() != null;
        int domainCount = usingBrowser ? 1 : BASES.length;
        for (int d = 0; d < domainCount && handoff == null; d++) {
            if (cancelled != null && cancelled.get()) {
                throw new IOException("已取消下载");
            }
            if (d > 0 && isMirrorCoolingDown()) {
                continue;
            }
            String base = BASES[d];
            String host = HOSTS[d];
            if (progress != null) {
                progress.onStatus(d == 0 ? "正在向 lucida 建任务…" : "主站受限，切换备用镜像 lucida.su…");
            }
            PageSession session;
            try {
                session = fetchPageSession(base, cleanUrl, d > 0, cancelled);
            } catch (IOException e) {
                lastError = e;
                if (d > 0 && isMirrorDownError(e)) {
                    markMirrorUnavailable();
                    continue;
                }
                if (isChallenge(e)) {
                    if (usingBrowser) {
                        throw e;
                    }
                    if (firstChallenge == null) {
                        firstChallenge = e;
                    }
                    continue;
                }
                if (isRateLimited(e)) {
                    if (progress != null) {
                        progress.onStatus("服务限流（429），等待后切换重试…");
                    }
                    sleepCancelable(retryAfterMs(e), cancelled);
                    continue;
                }
                if (cancelled != null && cancelled.get()) {
                    throw e;
                }
                session = new PageSession();
            }
            String effectiveUrl = (session.canonicalUrl != null && !session.canonicalUrl.isEmpty())
                    ? session.canonicalUrl : cleanUrl;
            String effectiveAccount = account;
            if ((effectiveAccount == null || effectiveAccount.isEmpty())
                    && (session.primary == null || session.primary.isEmpty())) {
                try {
                    Track meta = metadataAt(base, effectiveUrl, cancelled);
                    if (meta.account != null && !meta.account.isEmpty()) {
                        effectiveAccount = meta.account;
                    }
                    if (meta.url != null && !meta.url.isEmpty()) {
                        effectiveUrl = sanitizeTrackUrl(meta.url);
                    }
                } catch (IOException e) {
                    if (cancelled != null && cancelled.get()) {
                        throw e;
                    }
                    if (isChallenge(e)) {
                        lastError = e;
                        if (usingBrowser) {
                            throw e;
                        }
                        if (firstChallenge == null) {
                            firstChallenge = e;
                        }
                        continue;
                    }
                } catch (Exception ignored) {
                    // 元数据可选，失败不阻断直接建任务
                }
            }
            for (int attempt = 0; attempt < 2 && handoff == null; attempt++) {
                if (cancelled != null && cancelled.get()) {
                    throw new IOException("已取消下载");
                }
                try {
                    JSONObject payload = new JSONObject();
                    payload.put("url", effectiveUrl);
                    payload.put("downscale", downscale);
                    payload.put("metadata", true);
                    payload.put("compat", false);
                    payload.put("private", true);
                    payload.put("handoff", true);
                    payload.put("upload", new JSONObject().put("enabled", false));
                    JSONObject token = new JSONObject();
                    token.put("primary", session.primary != null ? session.primary : JSONObject.NULL);
                    token.put("secondary", session.secondary != null ? session.secondary : JSONObject.NULL);
                    token.put("expiry", session.expiry != null ? session.expiry : JSONObject.NULL);
                    payload.put("token", token);
                    JSONObject accountObj = new JSONObject();
                    if (effectiveAccount != null && !effectiveAccount.isEmpty()
                            && !"auto".equalsIgnoreCase(effectiveAccount)) {
                        accountObj.put("type", "account");
                        accountObj.put("id", effectiveAccount);
                    } else {
                        accountObj.put("type", "country");
                        accountObj.put("id", attempt == 0 ? "auto" : "US");
                    }
                    payload.put("account", accountObj);

                    JSONObject root = new JSONObject(
                            request("POST", loadUrl(base, "/api/fetch/stream/v2"),
                                    payload.toString(), false, cancelled));
                    String h = root.optString("handoff", "");
                    if (!root.optBoolean("success", false) || h.isEmpty()) {
                        throw new IOException(root.optString("error", "建任务失败（空响应）"));
                    }
                    handoff = h;
                    server = root.optString("server", root.optString("name", "katze"));
                    activeHost = host;
                } catch (Exception e) {
                    lastError = e instanceof IOException ? (IOException) e
                            : new IOException("建任务失败", e);
                    if (cancelled != null && cancelled.get()) {
                        throw new IOException("已取消下载");
                    }
                    if (d > 0 && isMirrorDownError(lastError)) {
                        markMirrorUnavailable();
                        break;
                    }
                    if (isChallenge(lastError)) {
                        if (usingBrowser) {
                            throw lastError;
                        }
                        if (firstChallenge == null) {
                            firstChallenge = lastError;
                        }
                        break;
                    }
                    if (isRateLimited(lastError)) {
                        if (progress != null) {
                            progress.onStatus("服务限流（429），稍候重试…");
                        }
                        sleepCancelable(retryAfterMs(lastError), cancelled);
                        continue;
                    }
                    String msg = lastError.getMessage() == null ? "" : lastError.getMessage();
                    if (progress != null) {
                        progress.onStatus("建任务失败，重试中：" + friendlyError(msg));
                    }
                    if (msg.contains("Cannot read properties of undefined") && attempt == 0
                            && (effectiveAccount == null || effectiveAccount.isEmpty())) {
                        sleepCancelable(800L, cancelled);
                    } else if (msg.contains("Cannot read properties of undefined")) {
                        break;
                    } else {
                        sleepCancelable(1500L * (attempt + 1), cancelled);
                    }
                }
            }
        }
        if (handoff == null || server == null || server.isEmpty()) {
            if (firstChallenge != null) {
                throw firstChallenge;
            }
            throw lastError == null ? new IOException("建任务失败") : lastError;
        }

        String jobUrl = "https://" + server + "." + activeHost + "/api/fetch/request/" + handoff;
        long now = System.currentTimeMillis();
        long deadline = now + POLL_TIMEOUT_MS;
        long lastProgressAt = now;
        boolean completed = false;
        String lastMessage = "";
        String lastState = "";
        int consecutiveErrors = 0;
        while (System.currentTimeMillis() < deadline) {
            if (cancelled != null && cancelled.get()) {
                throw new IOException("已取消下载");
            }
            JSONObject status;
            try {
                status = new JSONObject(request("GET", jobUrl, null, false, cancelled));
                consecutiveErrors = 0;
            } catch (Exception e) {
                IOException io = e instanceof IOException ? (IOException) e
                        : new IOException("状态解析失败", e);
                if (isFatalPollError(io)) {
                    throw io;
                }
                consecutiveErrors++;
                if (consecutiveErrors >= MAX_POLL_CONSECUTIVE_ERRORS) {
                    throw new IOException("等待服务端处理失败（连续 " + consecutiveErrors + " 次错误）："
                            + friendlyError(io.getMessage()), io);
                }
                if (progress != null) {
                    progress.onStatus("等待服务端处理（重试 " + consecutiveErrors + "/"
                            + MAX_POLL_CONSECUTIVE_ERRORS + "）：" + friendlyError(io.getMessage()));
                }
                sleepCancelable(isRateLimited(io) ? retryAfterMs(io) : 2000L, cancelled);
                continue;
            }
            String state = status.optString("status", "");
            String message = status.optString("message", "").replace("{item}", "曲目");
            if (!message.equals(lastMessage) || !state.equals(lastState)) {
                lastProgressAt = System.currentTimeMillis();
                lastState = state;
                if (!message.isEmpty()) {
                    lastMessage = message;
                    if (progress != null) {
                        progress.onStatus(message);
                    }
                }
            }
            if ("completed".equals(state)) {
                completed = true;
                break;
            }
            if ("error".equals(state)) {
                throw new IOException("lucida：" + (message.isEmpty() ? "处理失败" : message));
            }
            if (System.currentTimeMillis() - lastProgressAt > POLL_STALL_TIMEOUT_MS) {
                throw new IOException("服务端处理长时间无进展，请重试");
            }
            sleepCancelable(1000L, cancelled);
        }
        if (!completed) {
            throw new IOException("处理超时，请稍后重试");
        }

        return fetchFile(jobUrl + "/download", dir, title, progress, cancelled);
    }

    /** 把临时文件改成「标题 + 按 MIME 推出来的扩展名」；目标已存在时先删。 */
    private static File renameTo(Downloaded result, File dir, String title) throws IOException {
        File out = new File(dir, safeName(title) + "." + extFor(result.contentType));
        if (out.exists() && !out.delete()) {
            result.file.delete();
            throw new IOException("写入文件失败");
        }
        if (!result.file.renameTo(out)) {
            result.file.delete();
            throw new IOException("写入文件失败");
        }
        return out;
    }

    /** 下载文件流；按 Content-Type 映射扩展名，拒绝 HTML / JSON 错误页。 */
    private static File fetchFile(String urlStr, File dir, String title, Progress progress,
                                  java.util.concurrent.atomic.AtomicBoolean cancelled)
            throws IOException {
        Transport bridge = transport();
        if (bridge != null) {
            // 需要过盾的地址不再让原生栈去碰：由页面内的 fetch 流式取回
            return renameTo(bridge.download(urlStr, dir, progress, cancelled), dir, title);
        }
        if (CronetHttp.available()) {
            return renameTo(CronetHttp.download(urlStr, dir, progress, cancelled), dir, title);
        }
        HttpURLConnection conn = (HttpURLConnection) new URL(urlStr).openConnection();
        conn.setConnectTimeout(CONNECT_TIMEOUT);
        conn.setReadTimeout(READ_TIMEOUT);
        conn.setInstanceFollowRedirects(true);
        applyHeaders(conn, urlStr, false);
        try {
            int code = conn.getResponseCode();
            saveResponseCookies(urlStr, conn);
            if (code < 200 || code >= 300) {
                InputStream err = conn.getErrorStream();
                String text = err == null ? "" : new String(readAll(err, 4096), StandardCharsets.UTF_8);
                throw new IOException(CronetHttp.formatHttpError("下载失败 HTTP", code,
                        conn.getHeaderField("cf-mitigated"), conn.getHeaderField("Retry-After"), text));
            }
            String type = conn.getContentType();
            if (!CronetHttp.isDownloadableType(type)) {
                throw new IOException("服务返回了网页而不是文件");
            }
            String ext = extFor(type);
            long total = conn.getContentLengthLong();
            File out = new File(dir, safeName(title) + "." + ext);
            // 先写 .part 再改名：下载中断时不会在最终文件名下留下「看起来正常」的残缺音频
            File part = new File(dir, out.getName() + ".part");
            try {
                try (InputStream in = conn.getInputStream();
                     OutputStream os = new BufferedOutputStream(new FileOutputStream(part), 65536)) {
                    byte[] buf = new byte[65536];
                    long read = 0;
                    int len;
                    int lastPercent = -1;
                    long startedAt = System.currentTimeMillis();
                    long lastTransferMs = 0L;
                    while ((len = in.read(buf)) != -1) {
                        if (cancelled != null && cancelled.get()) {
                            throw new IOException("已取消下载");
                        }
                        os.write(buf, 0, len);
                        read += len;
                        if (progress != null) {
                            if (total > 0) {
                                int percent = (int) Math.min(100L, read * 100 / total);
                                if (percent != lastPercent) {
                                    lastPercent = percent;
                                    progress.onPercent(percent);
                                }
                            }
                            long nowMs = System.currentTimeMillis();
                            if (nowMs - lastTransferMs >= 250L) {
                                lastTransferMs = nowMs;
                                long elapsedMs = Math.max(1L, nowMs - startedAt);
                                progress.onTransfer(read, total, read * 1000L / elapsedMs);
                            }
                        }
                    }
                    os.flush();
                    if (progress != null) {
                        long elapsedMs = Math.max(1L, System.currentTimeMillis() - startedAt);
                        progress.onTransfer(read, total, read * 1000L / elapsedMs);
                    }
                }
                if (part.length() <= 0) {
                    throw new IOException("下载结果为空");
                }
                if (total > 0 && part.length() < total) {
                    // 服务端声明了长度却提前断开：不能把半截文件改名成正式音频
                    throw new IOException("下载不完整（" + part.length() + "/" + total + " 字节）");
                }
                if (!part.renameTo(out)) {
                    // 目标已存在（同名覆盖）或改名失败：删掉旧目标后重试一次
                    if (!out.delete() || !part.renameTo(out)) {
                        throw new IOException("写入文件失败");
                    }
                }
                return out;
            } catch (Exception e) {
                part.delete();
                throw e;
            }
        } finally {
            conn.disconnect();
        }
    }

    private static String extFor(String contentType) {
        if (contentType == null) {
            return "m4a";
        }
        String type = contentType.toLowerCase(Locale.ROOT);
        if (type.contains("mpeg")) {
            return "mp3";
        }
        if (type.contains("flac")) {
            return "flac";
        }
        if (type.contains("wav")) {
            return "wav";
        }
        if (type.contains("ogg") || type.contains("opus")) {
            return "ogg";
        }
        // mp4 / aac 统一映射为 m4a，避免后缀与容器不一致
        return "m4a";
    }

    private static String safeName(String name) {
        String cleaned = name == null ? "" : name.replaceAll("[\\\\/:*?\"<>|\\r\\n\\t]", "_").trim();
        if (cleaned.length() > 100) {
            cleaned = cleaned.substring(0, 100);
        }
        return cleaned.isEmpty() ? "audio" : cleaned;
    }

    /** 单次元数据拉取（用于建任务前提取推荐 account / 规范 url）。 */
    private static Track metadataAt(String base, String pageUrl,
                                    AtomicBoolean cancelled) throws IOException {
        String inner = "/api/fetch/metadata?url=" + enc(pageUrl);
        try {
            JSONObject root = new JSONObject(
                    request("GET", loadUrl(base, inner), null, false, cancelled));
            if (!root.optBoolean("success", false)) {
                throw new IOException(root.optString("error", "空响应"));
            }
            Track track = new Track();
            track.title = root.optString("title", "");
            track.url = root.optString("url", pageUrl);
            JSONObject stats = root.optJSONObject("stats");
            if (stats != null) {
                track.account = stats.optString("account", "");
                track.service = stats.optString("service", "");
            }
            return track;
        } catch (IOException e) {
            throw e;
        } catch (Exception e) {
            throw new IOException("响应解析失败", e);
        }
    }

    private static String loadUrl(String innerPath) throws IOException {
        return loadUrl(BASE, innerPath);
    }

    private static String loadUrl(String base, String innerPath) throws IOException {
        return base + "/api/load?url=" + enc(innerPath);
    }

    private static String enc(String text) throws IOException {
        try {
            return URLEncoder.encode(text, "UTF-8");
        } catch (Exception e) {
            throw new IOException("参数编码失败", e);
        }
    }

    private static String request(String method, String urlStr, String body) throws IOException {
        return request(method, urlStr, body, false, null);
    }

    private static String request(String method, String urlStr, String body, boolean isNavigation,
                                  AtomicBoolean cancelled) throws IOException {
        if (cancelled != null && cancelled.get()) {
            throw new IOException("已取消下载");
        }
        Transport bridge = transport();
        if (bridge != null) {
            return bridge.request(method, urlStr, body, isNavigation, cancelled);
        }
        if (CronetHttp.available()) {
            return CronetHttp.request(method, urlStr, body, isNavigation, cancelled);
        }
        HttpURLConnection conn = (HttpURLConnection) new URL(urlStr).openConnection();
        conn.setRequestMethod(method);
        conn.setConnectTimeout(CONNECT_TIMEOUT);
        conn.setReadTimeout(READ_TIMEOUT);
        conn.setInstanceFollowRedirects(true);
        applyHeaders(conn, urlStr, isNavigation);
        if (body != null) {
            conn.setDoOutput(true);
            conn.setRequestProperty("Content-Type", "application/json");
            byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
            conn.setFixedLengthStreamingMode(bytes.length);
            try (OutputStream out = conn.getOutputStream()) {
                out.write(bytes);
            }
        }
        try {
            int code = conn.getResponseCode();
            saveResponseCookies(urlStr, conn);
            InputStream in = code >= 200 && code < 300
                    ? conn.getInputStream() : conn.getErrorStream();
            String text = new String(readAll(in, 2 * 1024 * 1024), StandardCharsets.UTF_8);
            if (code < 200 || code >= 300) {
                throw new IOException(CronetHttp.formatHttpError("HTTP", code,
                        conn.getHeaderField("cf-mitigated"), conn.getHeaderField("Retry-After"), text));
            }
            return text;
        } finally {
            conn.disconnect();
        }
    }

    private static byte[] readAll(InputStream in, int max) throws IOException {
        if (in == null) {
            return new byte[0];
        }
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buf = new byte[16384];
        int total = 0;
        int len;
        while ((len = in.read(buf)) != -1) {
            total += len;
            if (total > max) {
                throw new IOException("响应体过大");
            }
            out.write(buf, 0, len);
        }
        return out.toByteArray();
    }

    static String brief(String text) {
        if (text == null) {
            return "";
        }
        String one = text.replace('\n', ' ').trim();
        return one.length() > 160 ? one.substring(0, 160) : one;
    }

    /** 将可能含原始 HTML 错误页（如 Cloudflare 403/522）的异常文本压缩为可读中文摘要。 */
    static String friendlyError(String raw) {
        if (raw == null || raw.trim().isEmpty()) {
            return "未知错误";
        }
        String trimmed = raw.replace('\n', ' ').replace('\r', ' ').trim();
        String lower = trimmed.toLowerCase(Locale.ROOT);
        boolean hasHtml = lower.contains("<!doctype") || lower.contains("<html")
                || lower.contains("<head") || lower.contains("<title>");
        int httpCode = -1;
        Matcher m = HTTP_CODE_PREFIX.matcher(trimmed);
        if (m.find()) {
            try {
                httpCode = Integer.parseInt(m.group(1));
            } catch (Exception ignored) {
                // ignore
            }
        }
        if (lower.contains("just a moment") || lower.contains("cf-browser-verification")
                || lower.contains("cf-mitigated") || lower.contains("challenges.cloudflare.com")) {
            return httpCode > 0
                    ? "Cloudflare 拦截（HTTP " + httpCode + "），需完成浏览器验证或改用直连"
                    : "Cloudflare 拦截，需完成浏览器验证或改用直连";
        }
        if (httpCode >= 520 && httpCode <= 526) {
            return "lucida 节点连接超时（HTTP " + httpCode + "）";
        }
        if (httpCode == 502 || httpCode == 503 || httpCode == 504) {
            return "lucida 服务暂不可用（HTTP " + httpCode + "）";
        }
        if (hasHtml) {
            return httpCode > 0
                    ? "服务端返回异常页面（HTTP " + httpCode + "）"
                    : "服务端返回异常网页";
        }
        return trimmed.length() > 120 ? trimmed.substring(0, 120) : trimmed;
    }

    private static void sleep(long ms) {
        try {
            Thread.sleep(ms);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    static void sleepCancelable(long ms, AtomicBoolean cancelled) throws IOException {
        long deadline = System.currentTimeMillis() + Math.max(0L, ms);
        while (System.currentTimeMillis() < deadline) {
            if (cancelled != null && cancelled.get()) {
                throw new IOException("已取消下载");
            }
            long remain = deadline - System.currentTimeMillis();
            if (remain <= 0L) {
                break;
            }
            try {
                Thread.sleep(Math.min(150L, remain));
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new IOException("已取消下载", e);
            }
        }
    }
}
