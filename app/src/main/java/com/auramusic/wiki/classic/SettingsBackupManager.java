package com.auramusic.wiki.classic;

import android.content.Context;
import android.content.SharedPreferences;

import androidx.annotation.Nullable;

import org.json.JSONException;
import org.json.JSONObject;

import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;

/**
 * 偏好配置与固定模板的本地 JSON 导入/导出备份（方向 6）。
 *
 * <p>安全边界：采用<b>显式白名单</b>导出，绝不遍历导出全部 SharedPreferences，
 * 从根源杜绝 {@link WikiPrefs#KEY_COOKIE}、{@link WikiPrefs#KEY_DEVICE_ID}、
 * {@link WikiPrefs#KEY_FCM_UPLOADED_TOKEN} 与运行时去重状态等敏感/隐私信息外泄。
 */
public final class SettingsBackupManager {

    static final int SCHEMA_VERSION = 1;

    enum ValueType {
        STRING,
        BOOLEAN,
        INT,
        LONG,
        FLOAT
    }

    /** 显式可备份偏好白名单（键名 → 值类型）。严格不含任何登录凭据或设备 ID。 */
    private static final Map<String, ValueType> ALLOWLIST;

    /** 明确禁止出现在导出/导入包中的敏感键（供安全断言与单测双重护栏）。 */
    static final Set<String> FORBIDDEN_KEYS = Collections.unmodifiableSet(new LinkedHashSet<>(Arrays.asList(
            WikiPrefs.KEY_COOKIE,
            WikiPrefs.KEY_DEVICE_ID,
            WikiPrefs.KEY_FCM_UPLOADED_TOKEN,
            WikiPrefs.KEY_DONE_IDS,
            WikiPrefs.KEY_UPDATE_CHECK_AT
    )));

    static {
        Map<String, ValueType> m = new LinkedHashMap<>();
        // 外观与主题
        m.put(WikiPrefs.KEY_UI_STYLE, ValueType.STRING);
        m.put(AppearanceManager.KEY_THEME_MODE, ValueType.INT);
        m.put(AppearanceManager.KEY_PALETTE, ValueType.STRING);
        m.put(WikiPrefs.KEY_SCHEME_VARIANT, ValueType.STRING);
        m.put(AppearanceManager.KEY_FONT_SCALE, ValueType.FLOAT);
        m.put(WikiPrefs.KEY_COUI_FOLLOW_MATERIAL, ValueType.BOOLEAN);
        m.put(WikiPrefs.KEY_COUI_RIM_LIGHT, ValueType.BOOLEAN);
        m.put(WikiPrefs.KEY_BLUR, ValueType.BOOLEAN);
        m.put(WikiPrefs.KEY_COUI_MATERIAL_BLUR, ValueType.BOOLEAN);
        m.put(WikiPrefs.KEY_COUI_BLUR_STRENGTH, ValueType.INT);
        m.put(WikiPrefs.KEY_MOTION_SCALE, ValueType.FLOAT);
        m.put(WikiPrefs.KEY_HAPTICS, ValueType.BOOLEAN);
        m.put(WikiPrefs.KEY_HAPTIC_LEVEL, ValueType.INT);
        m.put(WikiPrefs.KEY_HAPTIC_SCENE_GESTURE, ValueType.BOOLEAN);
        m.put(WikiPrefs.KEY_HAPTIC_SCENE_NAV, ValueType.BOOLEAN);
        m.put(WikiPrefs.KEY_HAPTIC_SCENE_PAGER, ValueType.BOOLEAN);
        m.put(WikiPrefs.KEY_HAPTIC_SCENE_ACTION, ValueType.BOOLEAN);
        m.put(WikiPrefs.KEY_NAV_STYLE, ValueType.STRING);
        m.put(WikiPrefs.KEY_NAV_GLASS, ValueType.INT);
        m.put(WikiPrefs.KEY_ICON_TILES, ValueType.BOOLEAN);
        m.put(WikiPrefs.KEY_LIST_DENSITY, ValueType.FLOAT);
        m.put(WikiPrefs.KEY_ROW_STYLE, ValueType.STRING);
        m.put(WikiPrefs.KEY_MINI_PLAYER_RIGHT, ValueType.BOOLEAN);
        m.put(WikiPrefs.KEY_MINI_PLAYER_Y, ValueType.FLOAT);

        // 显示与布局
        m.put(WikiPrefs.KEY_TRANSPORT, ValueType.STRING);
        m.put(WikiPrefs.KEY_SHOW_COVERS, ValueType.BOOLEAN);
        m.put(WikiPrefs.KEY_SHOW_TRANSPORT_CARD, ValueType.BOOLEAN);
        m.put(WikiPrefs.KEY_SHOW_ACCOUNT_CARD, ValueType.BOOLEAN);
        m.put(WikiPrefs.KEY_SHOW_SEARCH, ValueType.BOOLEAN);
        m.put(WikiPrefs.KEY_SEARCH_LAYOUT, ValueType.STRING);
        m.put(WikiPrefs.KEY_CLOUD_SHOW_TASKS, ValueType.BOOLEAN);
        m.put(WikiPrefs.KEY_CLOUD_AUTO_LOTTERY, ValueType.BOOLEAN);

        // 贡献手势、固定歌单、固定评论与提醒
        m.put(WikiPrefs.KEY_CARD_ACTIONS, ValueType.STRING);
        m.put(WikiPrefs.KEY_PLAYLIST_MODE, ValueType.STRING);
        m.put(WikiPrefs.KEY_PLAYLIST_ID, ValueType.LONG);
        m.put(WikiPrefs.KEY_PLAYLIST_NAME, ValueType.STRING);
        m.put(WikiPrefs.KEY_PLAYLIST_COVER, ValueType.STRING);
        m.put(WikiPrefs.KEY_PLAYLISTS, ValueType.STRING);
        m.put(WikiPrefs.KEY_PLAYLIST_SORT, ValueType.STRING);
        m.put(WikiPrefs.KEY_COMMENT_ALBUM, ValueType.STRING);
        m.put(WikiPrefs.KEY_COMMENT_SONG, ValueType.STRING);
        m.put(WikiPrefs.KEY_CONFIRM_FIXED_COMMENT, ValueType.BOOLEAN);
        m.put(WikiPrefs.KEY_WHITELIST_PLAN_LYRIC, ValueType.BOOLEAN);
        m.put(WikiPrefs.KEY_WHITELIST_PLAN_TRANSLATION, ValueType.BOOLEAN);
        m.put(WikiPrefs.KEY_BG_AUDIT, ValueType.BOOLEAN);
        m.put(WikiPrefs.KEY_INTERVAL, ValueType.INT);
        m.put(WikiPrefs.KEY_COMPANY_HISTORY, ValueType.STRING);

        ALLOWLIST = Collections.unmodifiableMap(m);
    }

    /** 导入结果汇总。 */
    public static final class ImportResult {
        public final int importedCount;
        public final int skippedCount;
        public final Map<String, Object> parsedValues;

        ImportResult(int importedCount, int skippedCount, Map<String, Object> parsedValues) {
            this.importedCount = importedCount;
            this.skippedCount = skippedCount;
            this.parsedValues = parsedValues;
        }
    }

    private SettingsBackupManager() {
    }

    /** 导出当前设备白名单偏好为格式化 JSON（不含任何登录凭据）。 */
    public static String exportJson(Context context) {
        SharedPreferences prefs = WikiPrefs.get(context);
        String version = "";
        try {
            version = context.getPackageManager()
                    .getPackageInfo(context.getPackageName(), 0).versionName;
        } catch (Exception ignored) {
            // 忽略版本号读取失败
        }
        return buildJson(prefs.getAll(), version == null ? "" : version, System.currentTimeMillis());
    }

    /** 纯函数版导出序列化（便于 JVM 单元测试覆盖白名单与凭据剔除）。 */
    static String buildJson(Map<String, ?> source, String appVersion, long exportedAtMs) {
        JSONObject root = new JSONObject();
        JSONObject prefsObj = new JSONObject();
        int count = 0;
        if (source != null) {
            for (Map.Entry<String, ValueType> entry : ALLOWLIST.entrySet()) {
                String key = entry.getKey();
                if (FORBIDDEN_KEYS.contains(key) || !source.containsKey(key)) {
                    continue;
                }
                Object val = source.get(key);
                if (val == null) {
                    continue;
                }
                try {
                    switch (entry.getValue()) {
                        case STRING:
                            if (val instanceof String) {
                                prefsObj.put(key, val);
                                count++;
                            }
                            break;
                        case BOOLEAN:
                            if (val instanceof Boolean) {
                                prefsObj.put(key, val);
                                count++;
                            }
                            break;
                        case INT:
                            if (val instanceof Number) {
                                prefsObj.put(key, ((Number) val).intValue());
                                count++;
                            }
                            break;
                        case LONG:
                            if (val instanceof Number) {
                                prefsObj.put(key, ((Number) val).longValue());
                                count++;
                            }
                            break;
                        case FLOAT:
                            if (val instanceof Number) {
                                double d = ((Number) val).doubleValue();
                                if (!Double.isNaN(d) && !Double.isInfinite(d)) {
                                    prefsObj.put(key, d);
                                    count++;
                                }
                            }
                            break;
                    }
                } catch (JSONException ignored) {
                    // 跳过无法序列化的单项
                }
            }
        }
        try {
            root.put("schemaVersion", SCHEMA_VERSION);
            root.put("app", "Tune Wikite");
            root.put("appVersion", appVersion == null ? "" : appVersion);
            root.put("exportedAt", exportedAtMs);
            root.put("excludedCredentials", true);
            root.put("count", count);
            root.put("preferences", prefsObj);
            return root.toString(2);
        } catch (JSONException e) {
            return "{}";
        }
    }

    /** 纯函数版解析与校验导入 JSON（严格过滤非白名单键与敏感键）。 */
    static ImportResult parseJson(@Nullable String rawJson) throws IllegalArgumentException {
        if (rawJson == null || rawJson.trim().isEmpty()) {
            throw new IllegalArgumentException("备份文件内容为空");
        }
        final JSONObject root;
        try {
            root = new JSONObject(rawJson.trim());
        } catch (JSONException e) {
            throw new IllegalArgumentException("备份文件不是有效的 JSON 格式");
        }
        JSONObject prefsObj = root.optJSONObject("preferences");
        if (prefsObj == null) {
            throw new IllegalArgumentException("备份文件缺少 preferences 字段");
        }
        Map<String, Object> parsed = new LinkedHashMap<>();
        int skipped = 0;
        java.util.Iterator<String> keys = prefsObj.keys();
        while (keys.hasNext()) {
            String key = keys.next();
            if (FORBIDDEN_KEYS.contains(key)) {
                skipped++;
                continue;
            }
            ValueType type = ALLOWLIST.get(key);
            if (type == null || prefsObj.isNull(key)) {
                skipped++;
                continue;
            }
            Object raw = prefsObj.opt(key);
            if (raw == null) {
                skipped++;
                continue;
            }
            switch (type) {
                case STRING:
                    if (raw instanceof String) {
                        parsed.put(key, raw);
                    } else {
                        skipped++;
                    }
                    break;
                case BOOLEAN:
                    if (raw instanceof Boolean) {
                        parsed.put(key, raw);
                    } else {
                        skipped++;
                    }
                    break;
                case INT:
                    if (raw instanceof Number) {
                        parsed.put(key, ((Number) raw).intValue());
                    } else {
                        skipped++;
                    }
                    break;
                case LONG:
                    if (raw instanceof Number) {
                        parsed.put(key, ((Number) raw).longValue());
                    } else {
                        skipped++;
                    }
                    break;
                case FLOAT:
                    if (raw instanceof Number) {
                        float f = ((Number) raw).floatValue();
                        if (!Float.isNaN(f) && !Float.isInfinite(f)) {
                            parsed.put(key, f);
                        } else {
                            skipped++;
                        }
                    } else {
                        skipped++;
                    }
                    break;
            }
        }
        return new ImportResult(parsed.size(), skipped, parsed);
    }

    /** 把解析通过的白名单配置写回本地 SharedPreferences，并推进外观修订号。 */
    public static ImportResult importJson(Context context, String rawJson)
            throws IllegalArgumentException {
        ImportResult result = parseJson(rawJson);
        if (result.importedCount == 0) {
            return result;
        }
        SharedPreferences prefs = WikiPrefs.get(context);
        SharedPreferences.Editor editor = prefs.edit();
        for (Map.Entry<String, Object> entry : result.parsedValues.entrySet()) {
            String key = entry.getKey();
            Object val = entry.getValue();
            ValueType type = ALLOWLIST.get(key);
            if (type == null || val == null) {
                continue;
            }
            switch (type) {
                case STRING:
                    editor.putString(key, (String) val);
                    break;
                case BOOLEAN:
                    editor.putBoolean(key, (Boolean) val);
                    break;
                case INT:
                    editor.putInt(key, (Integer) val);
                    break;
                case LONG:
                    editor.putLong(key, (Long) val);
                    break;
                case FLOAT:
                    editor.putFloat(key, (Float) val);
                    break;
            }
        }
        editor.putInt(AppearanceManager.KEY_REVISION, AppearanceManager.revision(context) + 1);
        editor.commit();
        return result;
    }

    /** 默认导出文件名。 */
    public static String defaultBackupFileName() {
        java.text.SimpleDateFormat fmt = new java.text.SimpleDateFormat(
                "yyyyMMdd-HHmm", java.util.Locale.US);
        return "tune-wikite-settings-" + fmt.format(new java.util.Date()) + ".json";
    }
}
