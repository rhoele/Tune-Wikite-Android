package com.auramusic.wiki.classic;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.json.JSONObject;
import org.junit.Test;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * r38 新增体验与安全能力单测：配置 JSON 备份白名单与敏感凭据硬剔除、
 * 材质模糊强度档位缩放与分场景触感映射。
 */
public class SettingsBackupAndUiTest {

    @Test
    public void backupExportExcludesAllSensitiveCredentialsAndPreservesUserTemplates() throws Exception {
        Map<String, Object> prefs = new LinkedHashMap<>();
        // 敏感凭据（绝不可出现在导出 JSON 中）
        prefs.put(WikiPrefs.KEY_COOKIE, "MUSIC_U=TOP_SECRET_COOKIE; __csrf=secret_csrf");
        prefs.put(WikiPrefs.KEY_DEVICE_ID, "secret_device_id_999");
        prefs.put(WikiPrefs.KEY_FCM_UPLOADED_TOKEN, "fcm_secret_token");
        prefs.put(WikiPrefs.KEY_DONE_IDS, "[\"done_1\"]");
        // 正常用户偏好与模板
        prefs.put(WikiPrefs.KEY_UI_STYLE, AppearanceManager.UI_STYLE_COUI);
        prefs.put(WikiPrefs.KEY_COUI_BLUR_STRENGTH, AppearanceManager.BLUR_STRENGTH_HEAVY);
        prefs.put(WikiPrefs.KEY_HAPTIC_SCENE_GESTURE, false);
        prefs.put(WikiPrefs.KEY_COMMENT_ALBUM, "✓uploaded.");
        prefs.put(WikiPrefs.KEY_COMMENT_SONG, "已上传✓");
        prefs.put(WikiPrefs.KEY_MINI_PLAYER_RIGHT, false);
        prefs.put(WikiPrefs.KEY_MINI_PLAYER_Y, 0.42f);
        prefs.put("unknown_runtime_key", "should_be_ignored");

        String json = SettingsBackupManager.buildJson(prefs, "1.2.2", 1797184000000L);
        assertFalse(json.contains("TOP_SECRET_COOKIE"));
        assertFalse(json.contains("secret_device_id_999"));
        assertFalse(json.contains("fcm_secret_token"));
        assertFalse(json.contains("unknown_runtime_key"));

        JSONObject root = new JSONObject(json);
        assertTrue(root.getBoolean("excludedCredentials"));
        assertEquals(7, root.getInt("count"));

        SettingsBackupManager.ImportResult parsed = SettingsBackupManager.parseJson(json);
        assertEquals(7, parsed.importedCount);
        assertEquals(0, parsed.skippedCount);
        assertEquals("✓uploaded.", parsed.parsedValues.get(WikiPrefs.KEY_COMMENT_ALBUM));
        assertEquals("已上传✓", parsed.parsedValues.get(WikiPrefs.KEY_COMMENT_SONG));
        assertEquals(Boolean.FALSE, parsed.parsedValues.get(WikiPrefs.KEY_HAPTIC_SCENE_GESTURE));
        assertEquals(AppearanceManager.BLUR_STRENGTH_HEAVY,
                parsed.parsedValues.get(WikiPrefs.KEY_COUI_BLUR_STRENGTH));
    }

    @Test
    public void backupImportRejectsInjectedSensitiveKeysAndMismatchedTypes() {
        String malicious = "{"
                + "\"schemaVersion\":1,"
                + "\"preferences\":{"
                + "  \"music_cookie\":\"MUSIC_U=evil\","
                + "  \"transport_device_id\":\"evil_dev\","
                + "  \"contrib_comment_song\":\"已上传✓\","
                + "  \"appearance_coui_blur_strength\":\"not_a_number\","
                + "  \"unknown_key\":true"
                + "}}";
        SettingsBackupManager.ImportResult result = SettingsBackupManager.parseJson(malicious);
        assertEquals(1, result.importedCount);
        assertEquals(4, result.skippedCount);
        assertFalse(result.parsedValues.containsKey(WikiPrefs.KEY_COOKIE));
        assertFalse(result.parsedValues.containsKey(WikiPrefs.KEY_DEVICE_ID));
        assertEquals("已上传✓", result.parsedValues.get(WikiPrefs.KEY_COMMENT_SONG));
    }

    @Test(expected = IllegalArgumentException.class)
    public void backupImportRejectsMalformedJson() {
        SettingsBackupManager.parseJson("{invalid json");
    }

    @Test
    public void blurStrengthScaleAndHapticSceneMappingMatchSpec() {
        assertEquals(0.68f, AppearanceManager.couiBlurStrengthScale(AppearanceManager.BLUR_STRENGTH_LIGHT), 0.001f);
        assertEquals(1.0f, AppearanceManager.couiBlurStrengthScale(AppearanceManager.BLUR_STRENGTH_STANDARD), 0.001f);
        assertEquals(1.38f, AppearanceManager.couiBlurStrengthScale(AppearanceManager.BLUR_STRENGTH_HEAVY), 0.001f);
        assertEquals(1.0f, AppearanceManager.couiBlurStrengthScale(99), 0.001f);

        assertEquals(WikiPrefs.KEY_HAPTIC_SCENE_GESTURE,
                HapticsManager.sceneKeyFor(HapticsManager.SCENE_SWIPE));
        assertEquals(WikiPrefs.KEY_HAPTIC_SCENE_GESTURE,
                HapticsManager.sceneKeyFor(HapticsManager.SCENE_LONG_PRESS));
        assertEquals(WikiPrefs.KEY_HAPTIC_SCENE_NAV,
                HapticsManager.sceneKeyFor(HapticsManager.SCENE_TOGGLE));
        assertEquals(WikiPrefs.KEY_HAPTIC_SCENE_ACTION,
                HapticsManager.sceneKeyFor(HapticsManager.SCENE_CONFIRM));
        assertNull(HapticsManager.sceneKeyFor(HapticsManager.SCENE_TAP));
    }

    @Test
    public void soundCloudPreviewCandidatesPrioritizeStableSizeAndFallbackHosts() {
        java.util.List<String> list = CouiDownloadPageKt.buildSoundCloudPreviewCandidates(
                "http://i1.sndcdn.com/artworks-abc123-large.jpg");
        assertTrue(list.size() >= 5);
        assertEquals("https://i1.sndcdn.com/artworks-abc123-t500x500.jpg", list.get(0));
        assertTrue(list.contains("https://i1.sndcdn.com/artworks-abc123-large.jpg"));
        assertTrue(list.contains("https://i2.sndcdn.com/artworks-abc123-t500x500.jpg"));
        assertTrue(list.contains("https://i1.sndcdn.com/artworks-abc123-original.jpg"));
        assertTrue(CouiDownloadPageKt.buildSoundCloudPreviewCandidates("").isEmpty());
    }
}
