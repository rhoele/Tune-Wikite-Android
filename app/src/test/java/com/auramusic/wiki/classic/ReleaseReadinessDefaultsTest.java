package com.auramusic.wiki.classic;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertTrue;

import android.content.SharedPreferences;

import androidx.annotation.Nullable;

import org.junit.Test;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * v1.3.0 发版收口单测：
 * 1) 全新安装默认隐藏接口通道卡片，老用户升级无感保留；
 * 2) 双 UI 共用 WhatsNewCatalog 一次性展示状态与条目完整性；
 * 3) FCM 方案 A 默认禁用门卫与 BuildConfig 校验。
 */
public class ReleaseReadinessDefaultsTest {

    @Test
    public void freshInstallHidesTransportCardAndStaysHiddenAfterLogin() {
        InMemoryPrefs prefs = new InMemoryPrefs();
        WikiPrefs.migrateDefaultsIfNeeded(prefs);

        assertTrue(prefs.contains(WikiPrefs.KEY_SHOW_TRANSPORT_CARD));
        assertFalse(prefs.getBoolean(WikiPrefs.KEY_SHOW_TRANSPORT_CARD, true));

        // 模拟用户登录后写入凭据，再次启动迁移不得把新装默认改回 true
        prefs.edit().putString(WikiPrefs.KEY_COOKIE, "MUSIC_U=demo").apply();
        WikiPrefs.migrateDefaultsIfNeeded(prefs);
        assertFalse(prefs.getBoolean(WikiPrefs.KEY_SHOW_TRANSPORT_CARD, true));
    }

    @Test
    public void legacyUpgradePreservesTransportCardUnlessExplicitlyDisabled() {
        InMemoryPrefs legacy = new InMemoryPrefs();
        legacy.edit().putString(WikiPrefs.KEY_COOKIE, "MUSIC_U=legacy").apply();
        WikiPrefs.migrateDefaultsIfNeeded(legacy);

        assertTrue(legacy.contains(WikiPrefs.KEY_SHOW_TRANSPORT_CARD));
        assertTrue(legacy.getBoolean(WikiPrefs.KEY_SHOW_TRANSPORT_CARD, false));

        InMemoryPrefs legacyTurnedOff = new InMemoryPrefs();
        legacyTurnedOff.edit()
                .putString(AppearanceManager.KEY_PALETTE, AppearanceManager.PALETTE_BLUE)
                .putBoolean(WikiPrefs.KEY_SHOW_TRANSPORT_CARD, false)
                .apply();
        WikiPrefs.migrateDefaultsIfNeeded(legacyTurnedOff);
        assertFalse(legacyTurnedOff.getBoolean(WikiPrefs.KEY_SHOW_TRANSPORT_CARD, true));
    }

    @Test
    public void whatsNewCatalogHasFourDistinctHighlightsAndOneShotStateRule() {
        List<WhatsNewCatalog.Highlight> highlights = WhatsNewCatalog.highlights();
        assertEquals(4, highlights.size());
        Set<String> ids = new HashSet<>();
        for (WhatsNewCatalog.Highlight item : highlights) {
            assertTrue(ids.add(item.id));
            assertNotEquals(0, item.titleRes);
            assertNotEquals(0, item.descRes);
            assertNotEquals(0, item.iconRes);
        }

        assertTrue(WhatsNewCatalog.shouldShowForSeen(0));
        assertTrue(WhatsNewCatalog.shouldShowForSeen(10202));
        assertFalse(WhatsNewCatalog.shouldShowForSeen(WhatsNewCatalog.RELEASE_ID_V1_3_0));
        assertFalse(WhatsNewCatalog.shouldShowForSeen(WhatsNewCatalog.RELEASE_ID_V1_3_0 + 1));
    }

    @Test
    public void whatsNewSeenKeyIsRuntimeOnlyAndExcludedFromBackup() throws Exception {
        Map<String, Object> raw = new HashMap<>();
        raw.put(WikiPrefs.KEY_WHATS_NEW_SEEN, WhatsNewCatalog.RELEASE_ID_V1_3_0);
        raw.put(WikiPrefs.KEY_SHOW_TRANSPORT_CARD, false);

        String json = SettingsBackupManager.buildJson(raw, "1.3.0", 1797184000000L);
        assertFalse(json.contains(WikiPrefs.KEY_WHATS_NEW_SEEN));
        assertTrue(json.contains(WikiPrefs.KEY_SHOW_TRANSPORT_CARD));
    }

    @Test
    public void fcmPlanADefaultBuildIsDisabledAndGateRequiresBothFlagAndUrl() {
        assertFalse(BuildConfig.FCM_ENABLED);
        assertEquals("", BuildConfig.FCM_SERVER_BASE_URL);
        assertFalse(FcmManager.isFeatureEnabled());

        assertFalse(FcmManager.isFeatureEnabled(false, "https://push.example.com"));
        assertFalse(FcmManager.isFeatureEnabled(true, null));
        assertFalse(FcmManager.isFeatureEnabled(true, ""));
        assertFalse(FcmManager.isFeatureEnabled(true, "   "));
        assertTrue(FcmManager.isFeatureEnabled(true, "https://push.example.com"));
    }

    /** 极简内存版 SharedPreferences，用于纯 JVM 验证迁移逻辑。 */
    private static final class InMemoryPrefs implements SharedPreferences {
        private final Map<String, Object> map = new HashMap<>();

        @Override
        public Map<String, ?> getAll() {
            return new HashMap<>(map);
        }

        @Nullable
        @Override
        public String getString(String key, @Nullable String defValue) {
            Object v = map.get(key);
            return v instanceof String ? (String) v : defValue;
        }

        @Nullable
        @Override
        @SuppressWarnings("unchecked")
        public Set<String> getStringSet(String key, @Nullable Set<String> defValues) {
            Object v = map.get(key);
            return v instanceof Set ? (Set<String>) v : defValues;
        }

        @Override
        public int getInt(String key, int defValue) {
            Object v = map.get(key);
            return v instanceof Integer ? (Integer) v : defValue;
        }

        @Override
        public long getLong(String key, long defValue) {
            Object v = map.get(key);
            return v instanceof Long ? (Long) v : defValue;
        }

        @Override
        public float getFloat(String key, float defValue) {
            Object v = map.get(key);
            return v instanceof Float ? (Float) v : defValue;
        }

        @Override
        public boolean getBoolean(String key, boolean defValue) {
            Object v = map.get(key);
            return v instanceof Boolean ? (Boolean) v : defValue;
        }

        @Override
        public boolean contains(String key) {
            return map.containsKey(key);
        }

        @Override
        public Editor edit() {
            return new Editor() {
                private final Map<String, Object> pending = new HashMap<>();
                private final Set<String> removals = new HashSet<>();
                private boolean clear;

                @Override
                public Editor putString(String key, @Nullable String value) {
                    pending.put(key, value);
                    return this;
                }

                @Override
                public Editor putStringSet(String key, @Nullable Set<String> values) {
                    pending.put(key, values);
                    return this;
                }

                @Override
                public Editor putInt(String key, int value) {
                    pending.put(key, value);
                    return this;
                }

                @Override
                public Editor putLong(String key, long value) {
                    pending.put(key, value);
                    return this;
                }

                @Override
                public Editor putFloat(String key, float value) {
                    pending.put(key, value);
                    return this;
                }

                @Override
                public Editor putBoolean(String key, boolean value) {
                    pending.put(key, value);
                    return this;
                }

                @Override
                public Editor remove(String key) {
                    removals.add(key);
                    return this;
                }

                @Override
                public Editor clear() {
                    clear = true;
                    return this;
                }

                @Override
                public boolean commit() {
                    apply();
                    return true;
                }

                @Override
                public void apply() {
                    if (clear) {
                        map.clear();
                    }
                    for (String k : removals) {
                        map.remove(k);
                    }
                    map.putAll(pending);
                }
            };
        }

        @Override
        public void registerOnSharedPreferenceChangeListener(OnSharedPreferenceChangeListener listener) {
        }

        @Override
        public void unregisterOnSharedPreferenceChangeListener(OnSharedPreferenceChangeListener listener) {
        }
    }
}
