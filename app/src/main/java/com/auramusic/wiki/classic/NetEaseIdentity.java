package com.auramusic.wiki.classic;

import android.content.Context;
import android.content.SharedPreferences;

import java.security.SecureRandom;

/**
 * 网页（WEAPI）通道的设备指纹 Cookie 补全。
 *
 * <p>网易风控不只认 {@code MUSIC_U}：{@code _ntes_nuid} / {@code _ntes_nnid} /
 * {@code WNMCID} / {@code NMTID} 这组「设备指纹」也被算进会话里。官方网页会由 JS
 * 生成并长期保持同一组值；第三方客户端如果每次请求都只带 {@code MUSIC_U}，
 * 服务端就会把它当成「没有设备信息的新客户端」，写得稍微频繁一点就进风控。
 *
 * <p>这里的策略是「只补缺、不覆盖」：
 * <ul>
 *   <li>网页登录抓到的 Cookie 通常已经带真实指纹，原样保留；</li>
 *   <li>只缺哪一项就补哪一项，并用本地持久化保证同一台设备始终是同一组值；</li>
 *   <li>{@code NMTID} 属于「每次请求刷新」的短指纹，按请求重新生成。</li>
 * </ul>
 */
final class NetEaseIdentity {

    private static final String PREFS = "netease_identity";
    private static final String KEY_NUID = "ntes_nuid";
    private static final String KEY_NNID = "ntes_nnid";
    private static final String KEY_WNMID = "wnmcid";

    /** 与 PC 客户端一致的身份字段由 {@link NetEaseWeApi#cookieHeader} 统一注入。 */
    private static final String HEX = "0123456789abcdef";
    private static final String LOWER = "abcdefghijklmnopqrstuvwxyz";
    private static final SecureRandom RANDOM = new SecureRandom();

    private NetEaseIdentity() {
    }

    /** 返回补齐设备指纹后的 Cookie 串；原串已完整的字段不会被覆盖。 */
    static String decorate(Context context, String cookie) {
        if (cookie == null || cookie.isEmpty()) {
            return cookie;
        }
        return fillMissing(
                cookie,
                nuid(context),
                nnid(context),
                wnmcid(context),
                randomHex(16),
                WikiPrefs.deviceId(context));
    }

    /** 纯函数版指纹补齐（只补缺、不覆盖），便于单元测试验证所有 Cookie 组合。 */
    static String fillMissing(String cookie, String nuid, String nnid,
                              String wnmcid, String nmtid, String deviceId) {
        if (cookie == null || cookie.isEmpty()) {
            return cookie;
        }
        StringBuilder sb = new StringBuilder(cookie);
        if (value(cookie, "_ntes_nuid").isEmpty()) {
            append(sb, "_ntes_nuid", nuid);
        }
        if (value(cookie, "_ntes_nnid").isEmpty()) {
            append(sb, "_ntes_nnid", nnid);
        }
        if (value(cookie, "WNMCID").isEmpty()) {
            append(sb, "WNMCID", wnmcid);
        }
        if (value(cookie, "NMTID").isEmpty()) {
            append(sb, "NMTID", nmtid);
        }
        if (value(cookie, "WEVNSM").isEmpty()) {
            append(sb, "WEVNSM", "1.0.0");
        }
        if (value(cookie, "__remember_me").isEmpty()) {
            append(sb, "__remember_me", "true");
        }
        if (value(cookie, "ntes_kaola_ad").isEmpty()) {
            append(sb, "ntes_kaola_ad", "1");
        }
        if (value(cookie, "deviceId").isEmpty()) {
            append(sb, "deviceId", deviceId);
        }
        return sb.toString();
    }

    // ------------------------------------------------------------------

    private static String nuid(Context context) {
        return stable(context, KEY_NUID, () -> randomHex(16));
    }

    private static String nnid(Context context) {
        return stable(context, KEY_NNID, () ->
                nuid(context) + "," + System.currentTimeMillis());
    }

    private static String wnmcid(Context context) {
        return stable(context, KEY_WNMID, () -> {
            StringBuilder sb = new StringBuilder(6);
            for (int i = 0; i < 6; i++) {
                sb.append(LOWER.charAt(RANDOM.nextInt(LOWER.length())));
            }
            return sb.append('.').append(System.currentTimeMillis()).append(".01.0").toString();
        });
    }

    private interface Factory {
        String create();
    }

    private static String stable(Context context, String key, Factory factory) {
        SharedPreferences prefs = prefs(context);
        String value = prefs.getString(key, "");
        if (value != null && !value.isEmpty()) {
            return value;
        }
        String created = factory.create();
        prefs.edit().putString(key, created).apply();
        return created;
    }

    private static SharedPreferences prefs(Context context) {
        return context.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    private static void append(StringBuilder sb, String key, String value) {
        if (sb.length() > 0) {
            sb.append("; ");
        }
        sb.append(key).append('=').append(value);
    }

    private static String randomHex(int bytes) {
        StringBuilder sb = new StringBuilder(bytes * 2);
        for (int i = 0; i < bytes; i++) {
            sb.append(HEX.charAt(RANDOM.nextInt(16)));
        }
        return sb.toString();
    }

    /** 从 Cookie 串取值，缺失返回空串。 */
    static String value(String cookie, String name) {
        String prefix = name + "=";
        for (String segment : cookie.split(";")) {
            String s = segment.trim();
            if (s.regionMatches(true, 0, prefix, 0, prefix.length())) {
                return s.substring(prefix.length()).trim();
            }
        }
        return "";
    }
}
