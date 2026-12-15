package com.auramusic.wiki.classic;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * COUI 设计令牌、组件样式、物理弹簧缩放与独立分组卡片契约回归单测。
 */
public class CouiStyleResourcesTest {

    private static final List<String> REQUIRED_SURFACE_TOKENS = Arrays.asList(
            "coui_preset_background", "coui_preset_surface",
            "coui_preset_surface_dim", "coui_preset_surface_bright",
            "coui_preset_surface_container_lowest", "coui_preset_surface_container_low",
            "coui_preset_surface_container", "coui_preset_surface_container_high",
            "coui_preset_surface_container_highest",
            "coui_rim_light_stroke", "coui_divider",
            "coui_control_track", "coui_switch_off_track",
            "coui_toolbar_back_bg", "coui_back_border");

    private static final List<String> REQUIRED_FIXED_TOKENS = Arrays.asList(
            "coui_preset_primary_fixed", "coui_preset_primary_fixed_dim",
            "coui_preset_on_primary_fixed", "coui_preset_on_primary_fixed_variant",
            "coui_preset_secondary_fixed", "coui_preset_secondary_fixed_dim",
            "coui_preset_tertiary_fixed", "coui_preset_tertiary_fixed_dim");

    @Test
    public void lightAndDarkCouiColorsCoverSurfaceLadderAndDistinctLevels() throws Exception {
        String light = readRes("values/colors_coui.xml");
        String dark = readRes("values-night/colors_coui.xml");

        for (String token : REQUIRED_SURFACE_TOKENS) {
            assertContains(light, "name=\"" + token + "\"", "浅色 colors_coui 缺少 " + token);
            assertContains(dark, "name=\"" + token + "\"", "深色 colors_coui 缺少 " + token);
        }
        for (String token : REQUIRED_FIXED_TOKENS) {
            assertContains(light, "name=\"" + token + "\"", "SPEC_2025 Fixed 缺少 " + token);
        }

        // 表面明度阶必须真正分层，避免嵌套卡片融合
        assertNotEquals("浅色画布与卡片底色不能同色",
                colorValue(light, "coui_preset_surface"),
                colorValue(light, "coui_preset_surface_container_high"));
        assertNotEquals("浅色 container_low 与 container_high 必须区分层次",
                colorValue(light, "coui_preset_surface_container_low"),
                colorValue(light, "coui_preset_surface_container_high"));
        assertNotEquals("深色 container_high 与 container_highest 必须区分层次",
                colorValue(dark, "coui_preset_surface_container_high"),
                colorValue(dark, "coui_preset_surface_container_highest"));
        assertNotEquals("浅色轮廓光不能是纯白画在纯白卡上",
                "#CCFFFFFF", colorValue(light, "coui_rim_light_stroke"));
    }

    @Test
    public void couiThemeOverlayDefinesPureSwitchInputChipAndDialogStyles() throws Exception {
        String themes = readRes("values/themes_coui.xml");
        assertContains(themes, "<item name=\"twCardCornerRadius\">20dp</item>",
                "COUI 卡片圆角令牌应保持 20dp");
        assertContains(themes, "<item name=\"thumbTint\">@color/coui_switch_thumb_tint</item>",
                "COUI 开关缺少纯白拇指着色器");
        assertContains(themes, "<item name=\"trackTint\">@color/coui_switch_track_tint</item>",
                "COUI 开关缺少胶囊轨道着色器");
        assertContains(themes, "<item name=\"textInputStyle\">@style/Widget.ClassicWiki.TextInput.Coui</item>",
                "COUI 主题缺少统一输入框样式");
        assertContains(themes, "<item name=\"chipStyle\">@style/Widget.ClassicWiki.Chip.Coui</item>",
                "COUI 主题缺少统一标签样式");

        String thumb = readRes("color/coui_switch_thumb_tint.xml");
        String track = readRes("color/coui_switch_track_tint.xml");
        assertContains(thumb, "#FFFFFF", "COUI 开关拇指必须为纯白");
        assertContains(track, "?attr/colorPrimary", "COUI 开关开启轨道必须跟随主题主色");
        assertContains(track, "?attr/twSwitchOffTrackColor", "COUI 开关关闭轨道必须使用中性灰令牌");
    }

    @Test
    public void groupedCardCornerSpecificationRemainsIntact() throws Exception {
        String settingsRows = readJava("SettingsRows.java");
        String styleHelper = readJava("CouiStyleHelper.java");
        assertContains(settingsRows, "static void applyGroupedCorners(",
                "独立分组卡片分位置圆角方法被破坏");
        assertContains(settingsRows, "card.setTag(R.id.tag_cou_corner, Boolean.TRUE);",
                "独立分组卡片缺少防覆盖标记");
        assertContains(styleHelper, "boolean cornerLocked = card.getTag(R.id.tag_cou_corner) != null;",
                "CouiStyleHelper 缺少分位置圆角守卫");
        assertContains(styleHelper, "id == R.id.nav_shell",
                "CouiStyleHelper 必须保护悬浮底栏 28dp 胶囊圆角不被压扁");
    }

    @Test
    public void springHelperHandlesNullContextGracefully() {
        assertEquals(680f, CouiMotionHelper.scaledStiffness(null, 680f), 0.001f);
        assertEquals(0.86f, CouiMotionHelper.scaledDamping(null, 0.86f), 0.001f);
        assertTrue(CouiMotionHelper.findViewByKeyedTag(null, R.id.tag_sheet_handle) == null);
    }

    @Test
    public void fluidTransformComputesOmnidirectionalStretchAndBoundedRubberOffset() {
        float[] out = new float[4];
        float maxOffset = 30f;
        float maxStretch = 0.055f;
        float base = 0.99f;

        // 原点：无位移，保持基准缩放
        CouiMotionHelper.computeFluidTransform(0f, 0f, maxOffset, maxStretch, base, out);
        assertEquals(base, out[0], 0.0001f);
        assertEquals(base, out[1], 0.0001f);
        assertEquals(0f, out[2], 0.0001f);
        assertEquals(0f, out[3], 0.0001f);

        // 纯向右拉：横向跟随并拉长、纵向微压缩
        CouiMotionHelper.computeFluidTransform(60f, 0f, maxOffset, maxStretch, base, out);
        assertTrue("向右拉时 tx 应大于 0 且严格小于上限", out[2] > 0f && out[2] < maxOffset);
        assertEquals(0f, out[3], 0.0001f);
        assertTrue("向右拉时 scaleX 应拉长", out[0] > base);
        assertTrue("向右拉时 scaleY 应微压缩", out[1] < base);

        // 纯向下拉：纵向跟随并拉长、横向微收窄
        CouiMotionHelper.computeFluidTransform(0f, 60f, maxOffset, maxStretch, base, out);
        assertEquals(0f, out[2], 0.0001f);
        assertTrue("向下拉时 ty 应大于 0 且严格小于上限", out[3] > 0f && out[3] < maxOffset);
        assertTrue("向下拉时 scaleY 应拉长", out[1] > base);
        assertTrue("向下拉时 scaleX 应微收窄", out[0] < base);

        // 极限斜向拉：两轴位移均为负且严格有界
        CouiMotionHelper.computeFluidTransform(-500f, -500f, maxOffset, maxStretch, base, out);
        assertTrue("斜向极限 tx 必须有界", out[2] < 0f && out[2] >= -maxOffset);
        assertTrue("斜向极限 ty 必须有界", out[3] < 0f && out[3] >= -maxOffset);
    }

    @Test
    public void couiNavBarHidesOvalAndEnablesTouchFollowGlowAndFluidLinkage() throws Exception {
        String navBar = readJava("ExpressiveNavBar.java");
        String touchGlow = readJava("CouiTouchGlowDrawable.java");
        assertContains(navBar, "indicator.setVisibility(GONE);",
                "COUI 底栏必须彻底隐藏选中背景椭圆");
        assertContains(navBar, "new CouiTouchGlowDrawable(",
                "COUI 底栏必须接入跟手手指位置动态高光");
        assertContains(navBar, "touchGlow.onTouchMove(",
                "COUI 底栏跟手高光必须随手指位置实时移动");
        assertContains(navBar, "setDeformSurfaceOverride(",
                "COUI 底栏必须支持与页面选择器合并后的整体形变联动");
        assertContains(navBar, "Math.hypot(dx, dy) > touchSlop",
                "COUI 底栏必须支持任意方向（2D）跟手流体形变");
        assertContains(touchGlow, "if (intensity <= 0.005f || !hasTouchPoint)",
                "跟手高光常态强度必须为 0 且不绘制任何全局静态高光");
        assertContains(touchGlow, "onTouchDown(",
                "跟手高光必须支持按下锚定手指位置");
        assertContains(touchGlow, "onTouchMove(",
                "跟手高光必须支持拖动实时跟随手指位置");
        assertContains(touchGlow, "onTouchUp(",
                "跟手高光必须支持松手淡出归零");
        assertContains(touchGlow, "Float.isNaN(lastX)",
                "首次绘制必须显式处理 NaN，否则着色器不会创建而画出黑色实心块");
    }

    @Test
    public void couiMenuAndContribPagerSupportFluidDeformTouchGlowAndSeamlessMerge() throws Exception {
        String menu = readJava("ExpressiveMenu.java");
        String main = readJava("MainActivity.java");
        String helper = readJava("CouiStyleHelper.java");
        String mainLayout = readRes("layout/activity_main.xml");

        assertContains(menu, "class FluidMenuHost",
                "弹出选择菜单（图 1）必须支持全向跟手流体形变");
        assertContains(menu, "new CouiTouchGlowDrawable(",
                "弹出选择菜单（图 1）必须接入跟手手指位置高光");
        assertContains(menu, "touchGlow.onTouchMove(",
                "弹出选择菜单跟手高光必须随手指位置实时跟随");
        assertContains(menu, "WRAPPER_PADDING_DP = 24",
                "弹出菜单透明外圈必须留足 2D 流体位移与过冲空间");
        assertContains(helper, "public static void detachOverlayBorder(",
                "合并态必须通过 detachOverlayBorder 统一管理纯净外框描边，彻底消灭接缝分割线");
        assertContains(helper, "navShell.setStrokeWidth(0);",
                "合并态必须清掉底栏自身描边以消除接缝横线");
        assertContains(main, "attachPagerFluidTouch()",
                "贡献页页面选择器必须挂载与底栏联动的全向流体手势");
        assertContains(main, "new CouiTouchGlowDrawable(this, pagerBar)",
                "贡献页页面选择器拖动时必须接入跟手手指位置高光");
        String pagerBar = readJava("CouiFluidPagerBar.java");
        assertContains(pagerBar, "onInterceptTouchEvent(",
                "页面选择器必须在子按钮之上抢占拖动事件，否则页码等子控件上无法跟手形变");
        assertContains(pagerBar, "Math.hypot(dx, dy) > touchSlop",
                "页面选择器必须支持任意方向（2D）跟手拖动判定");
        assertContains(mainLayout, "com.auramusic.wiki.classic.CouiFluidPagerBar",
                "主布局的页面选择器必须使用可拦截拖动的流体容器");
        assertContains(main, "setDeformSurfaceOverride(merged && !navChromeHidden ? overlayContent : null)",
                "合并态下底栏形变必须同步联动整个 overlayContent");
        assertContains(mainLayout, "android:id=\"@+id/overlay_content\"",
                "主布局缺少 overlay_content");
    }

    @Test
    public void couiTopBarBlurCollapsingAndRootClipContracts() throws Exception {
        String mainLayout = readRes("layout/activity_main.xml");
        String navBar = readJava("ExpressiveNavBar.java");
        String blur = readJava("BackdropBlurView.java");
        String header = readJava("CouiCollapsingHeader.java");
        String base = readJava("BaseActivity.java");
        String helper = readJava("CouiStyleHelper.java");
        String motion = readJava("CouiMotionHelper.java");

        assertContains(mainLayout, "android:clipChildren=\"false\"",
                "根布局必须关闭 clipChildren：否则底栏形变/上移时顶部会被 overlay 边界裁平");
        assertContains(navBar, "maxFluidOffsetY",
                "底栏必须使用横纵分轴位移上限（纵向极小），让形变而非平移承担主要观感");
        assertContains(blur, "getAlpha() <= 0.01f",
                "玻璃层不可见时必须跳过采样与模糊，避免页面加载/滚动期浪费帧预算");
        assertContains(blur, "now - lastFollowCapture >= 32L",
                "过渡期跟随采样必须节流到约 30fps，把帧预算让给弹簧动效");
        assertContains(header, "setSourceView(scroll)",
                "顶栏玻璃必须采样正在滚动的内容，才能实现模糊上穿");
        assertContains(header, "TITLE_MIN_SCALE",
                "上滑时标题必须收小移位");
        assertContains(base, "CouiCollapsingHeader.install(this, toolbar)",
                "统一顶栏必须在基类安装折叠 + 模糊效果");
        assertContains(helper, "GradientDrawable.Orientation.TOP_BOTTOM",
                "圆形返回按钮必须使用玻璃渐变圆底");
        assertContains(motion, "computeFluidTransform(dx, dy, maxOffsetX, maxOffsetY",
                "圆形按钮必须复用与底栏一致的流体形变模型（横纵分轴位移上限）");
    }

    private static String colorValue(String xml, String name) {
        Matcher m = Pattern.compile("name=\"" + Pattern.quote(name) + "\">([^<]+)<").matcher(xml);
        assertTrue("未找到颜色定义：" + name, m.find());
        return m.group(1).trim();
    }

    private static void assertContains(String haystack, String needle, String message) {
        if (!haystack.contains(needle)) {
            throw new AssertionError(message + "（未找到：" + needle + "）");
        }
    }

    private static String readRes(String relativePath) throws Exception {
        File file = locate("app/src/main/res/" + relativePath);
        return new String(Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8);
    }

    private static String readJava(String fileName) throws Exception {
        File file = locate("app/src/main/java/com/auramusic/wiki/classic/" + fileName);
        return new String(Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8);
    }

    private static File locate(String relativePath) {
        File dir = new File(".").getAbsoluteFile();
        while (dir != null) {
            File candidate = new File(dir, relativePath);
            if (candidate.isFile()) {
                return candidate;
            }
            dir = dir.getParentFile();
        }
        throw new IllegalStateException("找不到文件：" + relativePath);
    }
}
