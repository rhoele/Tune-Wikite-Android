package com.auramusic.wiki.classic;

import android.annotation.SuppressLint;
import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.webkit.CookieManager;
import android.webkit.JavascriptInterface;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;

import java.util.LinkedHashSet;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * 隐式单实例 WebView 易盾 Watchman 客户端：
 * 在 {@code https://music.163.com/} 源上下文中初始化官方 {@code tool.min.js}
 * （{@code initWatchman}），并在每次写操作前实时调用 {@code wm.getToken(bid, cb)}
 * 生成约 170 字符的一次性反作弊 {@code checkToken}（不缓存、不复用）。
 *
 * <p>设计要点：
 * <ul>
 *   <li>进程内复用单个离屏 {@link WebView}（绑定 {@code ApplicationContext}），
 *       保留稳定的 {@code WM_TID / WM_DID / WM_NI / WM_NIKE} 设备环境，避免每次重建触发风控；</li>
 *   <li>初始化失败不会永久锁死，下次用户发起写操作时自动重试引导；</li>
 *   <li>纯 JVM 单测环境（无 {@code Context} 或无主线程 {@code Looper}）直接安全返回空串。</li>
 * </ul>
 */
final class NetEaseWatchman {

    private static final String TAG = "NetEaseWatchman";
    private static final String ORIGIN_URL = "https://music.163.com/";
    private static final String PRODUCT_NUMBER = "YD00000558929251";
    private static final String BUSINESS_ID = "bd5d2f973ef74cd2a61325a412ae54d9";
    private static final String SCRIPT_URL = "https://acstatic-dun.126.net/tool.min.js";

    private static final long INIT_TIMEOUT_MS = 8_000L;
    private static final long TOKEN_TIMEOUT_MS = 5_000L;
    private static final int FULL_TOKEN_MIN_LEN = 80;

    private static final String[] WATCHMAN_COOKIE_KEYS = {
            "WM_TID", "WM_DID", "WM_NI", "WM_NIKE"
    };

    private static final Object REQUEST_LOCK = new Object();
    private static final Object INIT_LOCK = new Object();
    private static final AtomicInteger REQ_SEQ = new AtomicInteger(1);

    @SuppressLint("StaticFieldLeak")
    private static WebView webView;
    private static volatile boolean ready;
    private static volatile String lastInitError = "";
    private static CountDownLatch initLatch;
    private static final ConcurrentHashMap<String, TokenSlot> PENDING = new ConcurrentHashMap<>();

    private static final class TokenSlot {
        final CountDownLatch latch = new CountDownLatch(1);
        volatile String token = "";
        volatile String error = "";
    }

    private NetEaseWatchman() {
    }

    /** 判断令牌是否为完整的 Watchman checkToken（通常约 170 字符，区别于 32 位 /v3/b 引导串）。 */
    static boolean isFullWatchmanToken(String token) {
        return token != null && token.trim().length() >= FULL_TOKEN_MIN_LEN;
    }

    /**
     * 实时生成一枚一次性 Watchman {@code checkToken}（必须在后台 IO 线程调用）。
     * 失败或超时返回空串，由调用方安全降级。
     */
    static String acquireToken(Context context, Http.CancelToken cancelToken) {
        if (context == null) {
            return "";
        }
        Looper mainLooper = Looper.getMainLooper();
        if (mainLooper == null || Looper.myLooper() == mainLooper) {
            Log.w(TAG, "acquireToken 不能在主线程或无 Looper 环境调用");
            return "";
        }
        if (cancelToken != null && cancelToken.isCancelled()) {
            return "";
        }
        Context appCtx = context.getApplicationContext();
        if (appCtx == null) {
            return "";
        }
        synchronized (REQUEST_LOCK) {
            if (cancelToken != null && cancelToken.isCancelled()) {
                return "";
            }
            if (!ensureReady(appCtx, mainLooper, cancelToken)) {
                Log.w(TAG, "Watchman 未就绪：" + lastInitError);
                return "";
            }
            if (cancelToken != null && cancelToken.isCancelled()) {
                return "";
            }
            String reqId = "wm_" + REQ_SEQ.getAndIncrement();
            TokenSlot slot = new TokenSlot();
            PENDING.put(reqId, slot);
            Handler main = new Handler(mainLooper);
            main.post(() -> {
                WebView view = webView;
                if (view == null) {
                    slot.error = "webview released";
                    slot.latch.countDown();
                    return;
                }
                String js = "window.__requestWmToken && window.__requestWmToken('"
                        + reqId + "','" + BUSINESS_ID + "');";
                try {
                    view.evaluateJavascript(js, null);
                } catch (Exception e) {
                    slot.error = "eval failed: " + e.getMessage();
                    slot.latch.countDown();
                }
            });
            try {
                boolean done = awaitLatch(slot.latch, TOKEN_TIMEOUT_MS, cancelToken);
                if (!done) {
                    Log.w(TAG, "Watchman getToken 超时或已取消");
                    return "";
                }
                String tok = slot.token == null ? "" : slot.token.trim();
                if (!tok.isEmpty()) {
                    Log.d(TAG, "Watchman 实时生成 checkToken（长度 " + tok.length() + "）");
                    return tok;
                }
                Log.w(TAG, "Watchman getToken 返回空：" + slot.error);
                // 若实例异常则重置 ready 标记，允许下次重新引导
                if (slot.error != null && slot.error.contains("not ready")) {
                    ready = false;
                }
                return "";
            } finally {
                PENDING.remove(reqId);
            }
        }
    }

    /** 读取隐式 WebView 在 music.163.com 域下产生的 Watchman 设备指纹 Cookie（WM_TID 等）。 */
    static String watchmanCookies() {
        try {
            if (Looper.getMainLooper() == null) {
                return "";
            }
            CookieManager.getInstance().flush();
            String raw = CookieManager.getInstance().getCookie(ORIGIN_URL);
            String extracted = extractWatchmanCookies(raw);
            if (!extracted.isEmpty()) {
                Log.d(TAG, "Watchman Cookie 命中字段数：" + extracted.split(";").length);
            }
            return extracted;
        } catch (Exception e) {
            return "";
        }
    }

    /** 从 Cookie 串中仅提取 Watchman 设备字段（WM_TID / WM_DID / WM_NI / WM_NIKE）。 */
    static String extractWatchmanCookies(String cookieHeader) {
        if (cookieHeader == null || cookieHeader.trim().isEmpty()) {
            return "";
        }
        StringBuilder sb = new StringBuilder();
        for (String key : WATCHMAN_COOKIE_KEYS) {
            String val = NetEaseIdentity.value(cookieHeader, key);
            if (!val.isEmpty()) {
                if (sb.length() > 0) {
                    sb.append("; ");
                }
                sb.append(key).append("=").append(val);
            }
        }
        return sb.toString();
    }

    /** 把 {@code extraCookies} 中缺失的字段合并到 {@code baseCookie}，绝不覆盖已有字段。 */
    static String mergeCookieHeader(String baseCookie, String extraCookies) {
        if (extraCookies == null || extraCookies.trim().isEmpty()) {
            return baseCookie == null ? "" : baseCookie;
        }
        if (baseCookie == null || baseCookie.trim().isEmpty()) {
            return extraCookies.trim();
        }
        Set<String> existing = new LinkedHashSet<>();
        for (String part : baseCookie.split(";")) {
            int eq = part.indexOf('=');
            if (eq > 0) {
                existing.add(part.substring(0, eq).trim());
            }
        }
        StringBuilder sb = new StringBuilder(baseCookie.trim());
        for (String part : extraCookies.split(";")) {
            String seg = part.trim();
            int eq = seg.indexOf('=');
            if (eq <= 0) {
                continue;
            }
            String key = seg.substring(0, eq).trim();
            if (!key.isEmpty() && !existing.contains(key)) {
                if (sb.length() > 0) {
                    sb.append("; ");
                }
                sb.append(seg);
                existing.add(key);
            }
        }
        return sb.toString();
    }

    // ------------------------------------------------------------------

    private static boolean ensureReady(Context appCtx, Looper mainLooper,
                                       Http.CancelToken cancelToken) {
        if (ready && webView != null) {
            return true;
        }
        CountDownLatch latch;
        synchronized (INIT_LOCK) {
            if (ready && webView != null) {
                return true;
            }
            lastInitError = "";
            latch = new CountDownLatch(1);
            initLatch = latch;
        }
        Handler main = new Handler(mainLooper);
        main.post(() -> initOrRebootOnMain(appCtx));
        awaitLatch(latch, INIT_TIMEOUT_MS, cancelToken);
        return ready && webView != null;
    }

    @SuppressLint("SetJavaScriptEnabled")
    private static void initOrRebootOnMain(Context appCtx) {
        try {
            if (webView == null) {
                WebView view = new WebView(appCtx);
                WebSettings settings = view.getSettings();
                settings.setJavaScriptEnabled(true);
                settings.setDomStorageEnabled(true);
                settings.setBlockNetworkImage(true);
                settings.setLoadsImagesAutomatically(false);
                settings.setUserAgentString(NetEaseWeApi.DESKTOP_UA);
                CookieManager cm = CookieManager.getInstance();
                cm.setAcceptCookie(true);
                cm.setAcceptThirdPartyCookies(view, true);
                view.setWebViewClient(new WebViewClient());
                view.addJavascriptInterface(new Bridge(), "AndroidWatchman");
                view.layout(0, 0, 1080, 1920);
                webView = view;
                view.loadDataWithBaseURL(ORIGIN_URL, buildHostHtml(),
                        "text/html", "UTF-8", ORIGIN_URL);
            } else {
                webView.evaluateJavascript("window.__bootWatchman && window.__bootWatchman();", null);
            }
        } catch (Exception e) {
            lastInitError = "webview init ex: " + e.getMessage();
            Log.w(TAG, lastInitError);
            finishInitLatch();
        }
    }

    private static void finishInitLatch() {
        CountDownLatch latch;
        synchronized (INIT_LOCK) {
            latch = initLatch;
        }
        if (latch != null) {
            latch.countDown();
        }
    }

    private static boolean awaitLatch(CountDownLatch latch, long timeoutMs,
                                      Http.CancelToken cancelToken) {
        long deadline = System.currentTimeMillis() + timeoutMs;
        while (true) {
            if (cancelToken != null && cancelToken.isCancelled()) {
                return false;
            }
            long left = deadline - System.currentTimeMillis();
            if (left <= 0L) {
                return latch.getCount() == 0L;
            }
            try {
                if (latch.await(Math.min(left, 200L), TimeUnit.MILLISECONDS)) {
                    return true;
                }
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return false;
            }
        }
    }

    private static String buildHostHtml() {
        return "<!DOCTYPE html><html><head><meta charset=\"utf-8\"></head><body><script>"
                + "(function(){"
                + "window.__wmInstance=null;window.__wmReady=false;window.__wmBooting=false;"
                + "window.__bootWatchman=function(){"
                + "  if(window.__wmReady){AndroidWatchman.onReady('cached');return;}"
                + "  if(window.__wmBooting){return;}"
                + "  window.__wmBooting=true;"
                + "  var startInit=function(){"
                + "    if(typeof window.initWatchman!=='function'){"
                + "      window.__wmBooting=false;"
                + "      AndroidWatchman.onInitError('initWatchman missing');"
                + "      return;"
                + "    }"
                + "    try{"
                + "      window.initWatchman({"
                + "        auto:true,"
                + "        productNumber:'" + PRODUCT_NUMBER + "',"
                + "        protocol:'https',"
                + "        onload:function(instance){"
                + "          window.__wmInstance=instance||window.WM||null;"
                + "          window.__wmReady=!!window.__wmInstance;"
                + "          window.__wmBooting=false;"
                + "          if(window.__wmReady){AndroidWatchman.onReady('ok');}"
                + "          else{AndroidWatchman.onInitError('empty instance');}"
                + "        },"
                + "        onerror:function(err){"
                + "          window.__wmBooting=false;"
                + "          AndroidWatchman.onInitError('init err: '+String(err));"
                + "        }"
                + "      });"
                + "    }catch(e){"
                + "      window.__wmBooting=false;"
                + "      AndroidWatchman.onInitError('init ex: '+String(e));"
                + "    }"
                + "  };"
                + "  if(typeof window.initWatchman==='function'){startInit();return;}"
                + "  var s=document.createElement('script');"
                + "  s.src='" + SCRIPT_URL + "';"
                + "  s.async=true;"
                + "  s.onload=startInit;"
                + "  s.onerror=function(){"
                + "    window.__wmBooting=false;"
                + "    AndroidWatchman.onInitError('script load failed');"
                + "  };"
                + "  document.head.appendChild(s);"
                + "};"
                + "window.__requestWmToken=function(reqId,bid){"
                + "  try{"
                + "    var wm=window.__wmInstance||window.WM;"
                + "    if(!wm||typeof wm.getToken!=='function'){"
                + "      AndroidWatchman.onTokenError(reqId,'wm not ready');"
                + "      return;"
                + "    }"
                + "    wm.getToken(bid,function(token){"
                + "      AndroidWatchman.onToken(reqId,token?String(token):'');"
                + "    });"
                + "  }catch(e){"
                + "    AndroidWatchman.onTokenError(reqId,'getToken ex: '+String(e));"
                + "  }"
                + "};"
                + "window.__bootWatchman();"
                + "})();"
                + "</script></body></html>";
    }

    private static final class Bridge {
        @JavascriptInterface
        public void onReady(String info) {
            ready = true;
            lastInitError = "";
            Log.d(TAG, "Watchman SDK 就绪：" + info);
            finishInitLatch();
        }

        @JavascriptInterface
        public void onInitError(String reason) {
            ready = false;
            lastInitError = reason == null ? "unknown" : reason;
            Log.w(TAG, "Watchman SDK 初始化失败：" + lastInitError);
            finishInitLatch();
        }

        @JavascriptInterface
        public void onToken(String reqId, String token) {
            TokenSlot slot = reqId == null ? null : PENDING.get(reqId);
            if (slot != null) {
                slot.token = token == null ? "" : token;
                slot.latch.countDown();
            }
        }

        @JavascriptInterface
        public void onTokenError(String reqId, String reason) {
            TokenSlot slot = reqId == null ? null : PENDING.get(reqId);
            if (slot != null) {
                slot.error = reason == null ? "unknown" : reason;
                slot.latch.countDown();
            }
        }
    }
}
