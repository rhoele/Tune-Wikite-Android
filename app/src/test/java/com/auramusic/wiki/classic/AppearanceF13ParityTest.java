package com.auramusic.wiki.classic;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

/**
 * F-13 回归契约单测：COUI 外观页字号缩放（85%–135%）、预览卡相对缩放、自适应双栏布局与双 UI 共享偏好键一致性。
 */
public class AppearanceF13ParityTest {

    @Test
    public void sharedPreferenceKeys_remainIdenticalAcrossClassicAndCoui() throws Exception {
        String appearanceMgr = readSource("app/src/main/java/com/auramusic/wiki/classic/AppearanceManager.java");
        String couiScreen = readSource("app/src/main/java/com/auramusic/wiki/classic/coui/CouiAppearanceScreen.kt");
        String couiActivity = readSource("app/src/main/java/com/auramusic/wiki/classic/coui/CouiActivity.kt");
        String classicScreen = readSource("app/src/main/java/com/auramusic/wiki/classic/AppearanceSettingsActivity.java");

        assertContains(appearanceMgr, "public static final String KEY_THEME_MODE = \"appearance_theme_mode\";",
                "AppearanceManager 缺少主题模式键");
        assertContains(appearanceMgr, "public static final String KEY_PALETTE = \"appearance_palette\";",
                "AppearanceManager 缺少调色板键");
        assertContains(appearanceMgr, "public static final String KEY_FONT_SCALE = \"appearance_font_scale\";",
                "AppearanceManager 缺少字体缩放键");

        // 双 UI 均通过 AppearanceManager 读写同一组持久化键
        for (String call : new String[]{
                "AppearanceManager.themeMode(", "AppearanceManager.setThemeMode(",
                "AppearanceManager.palette(", "AppearanceManager.setPalette(",
                "AppearanceManager.setVariant(",
                "AppearanceManager.fontScale(", "AppearanceManager.setFontScale(",
                "AppearanceManager.setCouiFollowMaterial(",
        }) {
            assertContains(couiScreen, call, "CouiAppearanceScreen 缺少共享调用：" + call);
        }
        assertContains(couiScreen, "AppearanceManager.paletteVariant(context)",
                "CouiAppearanceScreen 必须通过 AppearanceManager.paletteVariant 读取变体");
        assertContains(couiActivity, "AppearanceManager.fontScale(context)",
                "CouiActivity 必须从共享 AppearanceManager 读取字体缩放以保证重启恢复");
        assertContains(classicScreen, "AppearanceManager.setFontScale(",
                "Classic 外观页必须写入同一 AppearanceManager.setFontScale");
        assertContains(classicScreen, "AppearanceManager.setPalette(",
                "Classic 外观页必须写入同一 AppearanceManager.setPalette");
        assertContains(classicScreen, "AppearanceManager.setThemeMode(",
                "Classic 外观页必须写入同一 AppearanceManager.setThemeMode");
    }

    @Test
    public void paletteSeedAndVariantRoundTrip_preservesAllPresetsAndVariants() {
        for (String seed : AppearanceManager.PRESET_PALETTES) {
            for (String variant : AppearanceManager.VARIANTS) {
                String combined = AppearanceManager.combinePalette(seed, variant);
                assertEquals(seed, AppearanceManager.paletteSeed(combined));
                assertEquals(variant, AppearanceManager.paletteVariant(combined));
                assertEquals(seed + "|" + variant, AppearanceManager.paletteKey(seed, variant));
            }
        }
        assertEquals(AppearanceManager.PALETTE_DYNAMIC,
                AppearanceManager.paletteSeed(AppearanceManager.PALETTE_DYNAMIC));
        assertEquals(AppearanceManager.VARIANT_TONAL,
                AppearanceManager.paletteVariant(AppearanceManager.PALETTE_DYNAMIC));
    }

    @Test
    public void couiAppearanceScreen_supports85To135FontScaleAndAdaptiveTwoPane() throws Exception {
        String couiScreen = readSource("app/src/main/java/com/auramusic/wiki/classic/coui/CouiAppearanceScreen.kt");
        assertContains(couiScreen, "valueRange = 0.85f..1.35f",
                "COUI 外观页滑块范围必须为 85%–135%");
        assertContains(couiScreen, "steps = 9",
                "0.85..1.35 按 0.05 步进应有 9 个中间步点（共 11 档）");
        assertContains(couiScreen, "CouiSettingsAdaptivePage(",
                "COUI 外观页必须使用 CouiSettingsAdaptivePage 适配平板与横屏双栏");
        assertContains(couiScreen, "val ratio = targetScale / appliedFontScale.coerceIn(0.85f, 1.35f)",
                "预览卡文字缩放必须按当前已生效字号计算相对比例，避免与 LocalDensity.fontScale 双重叠加");
        assertContains(couiScreen, "text = \"${(targetScale * 100f).roundToInt()}%\"",
                "预览卡百分比标签必须显示目标缩放百分比而非相对比例");
    }

    @Test
    public void adaptiveTwoPaneBreakpoints_coverPhoneTabletAndLandscape() {
        assertTrue(WindowLayoutMetrics.useTwoPane(720, 480));
        assertTrue(WindowLayoutMetrics.useTwoPane(1024, 768));
        assertTrue(!WindowLayoutMetrics.useTwoPane(412, 915));
    }

    private static void assertContains(String haystack, String needle, String message) {
        if (!haystack.contains(needle)) {
            throw new AssertionError(message + "（未找到：" + needle + "）");
        }
    }

    private static String readSource(String relativePath) throws Exception {
        File dir = new File(".").getAbsoluteFile();
        while (dir != null) {
            File candidate = new File(dir, relativePath);
            if (candidate.isFile()) {
                return new String(Files.readAllBytes(candidate.toPath()), StandardCharsets.UTF_8);
            }
            dir = dir.getParentFile();
        }
        throw new IllegalStateException("找不到文件：" + relativePath);
    }
}
