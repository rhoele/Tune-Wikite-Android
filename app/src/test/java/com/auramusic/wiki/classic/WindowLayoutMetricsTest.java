package com.auramusic.wiki.classic;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

/**
 * 共享响应式窗口断点与悬浮图层坐标纯函数单元测试（大屏/横屏/图层专项）。
 */
public class WindowLayoutMetricsTest {

    @Test
    public void widthClass_matchesMaterial3Breakpoints() {
        assertEquals(WindowLayoutMetrics.WidthClass.COMPACT, WindowLayoutMetrics.widthClass(405));
        assertEquals(WindowLayoutMetrics.WidthClass.COMPACT, WindowLayoutMetrics.widthClass(599));
        assertEquals(WindowLayoutMetrics.WidthClass.MEDIUM, WindowLayoutMetrics.widthClass(600));
        assertEquals(WindowLayoutMetrics.WidthClass.MEDIUM, WindowLayoutMetrics.widthClass(800));
        assertEquals(WindowLayoutMetrics.WidthClass.MEDIUM, WindowLayoutMetrics.widthClass(839));
        assertEquals(WindowLayoutMetrics.WidthClass.EXPANDED, WindowLayoutMetrics.widthClass(840));
        assertEquals(WindowLayoutMetrics.WidthClass.EXPANDED, WindowLayoutMetrics.widthClass(880));
        assertEquals(WindowLayoutMetrics.WidthClass.EXPANDED, WindowLayoutMetrics.widthClass(1280));
    }

    @Test
    public void compactLandscape_distinguishesPhoneLandscapeFromTabletLandscape() {
        assertFalse(WindowLayoutMetrics.isCompactLandscape(405, 880));
        assertTrue(WindowLayoutMetrics.isCompactLandscape(880, 405));
        assertFalse(WindowLayoutMetrics.isCompactLandscape(1280, 800));
        assertFalse(WindowLayoutMetrics.isCompactLandscape(800, 1280));
    }

    @Test
    public void contributionColumns_preventsSqueezingBelow680dpAndExpandsOnWide() {
        assertEquals(1, WindowLayoutMetrics.contributionColumns(405));
        assertEquals(1, WindowLayoutMetrics.contributionColumns(600));
        assertEquals(1, WindowLayoutMetrics.contributionColumns(679));
        assertEquals(2, WindowLayoutMetrics.contributionColumns(680));
        assertEquals(2, WindowLayoutMetrics.contributionColumns(800));
        assertEquals(2, WindowLayoutMetrics.contributionColumns(880));
        assertEquals(2, WindowLayoutMetrics.contributionColumns(1280));
    }

    @Test
    public void chromeAndSheetMaxWidths_zeroOnPhonePortraitAndBoundedOnWide() {
        assertEquals(0, WindowLayoutMetrics.contentMaxWidthDp(405));
        assertEquals(0, WindowLayoutMetrics.floatingChromeMaxWidthDp(405));
        assertEquals(0, WindowLayoutMetrics.sheetMaxWidthDp(405));

        assertEquals(720, WindowLayoutMetrics.contentMaxWidthDp(800));
        assertEquals(840, WindowLayoutMetrics.contentMaxWidthDp(1280));
        assertEquals(560, WindowLayoutMetrics.floatingChromeMaxWidthDp(880));
        assertEquals(560, WindowLayoutMetrics.floatingChromeMaxWidthDp(1280));
        assertEquals(600, WindowLayoutMetrics.sheetMaxWidthDp(800));
        assertEquals(640, WindowLayoutMetrics.sheetMaxWidthDp(1280));
        assertTrue(WindowLayoutMetrics.sheetMaxHeightFraction(405) > WindowLayoutMetrics.sheetMaxHeightFraction(880));
    }

    @Test
    public void floatingDock_respectsLandscapeCutoutsAndReSnapsOnRotation() {
        float[] res = WindowLayoutMetrics.computeFloatingDockPosition(
                2640f, 1216f, 210f, 36f,
                120f, 36f, 72f, 48f, 300f,
                true, 0.68f,
                1000f, 1500f,
                true, true);
        float targetX = res[0];
        float targetY = res[1];
        float leftX = res[2];
        float rightX = res[3];
        float maxY = res[5];

        assertEquals(rightX, targetX, 0.5f);
        assertTrue("横屏左侧边界必须避让挖孔安全区", leftX >= 156f);
        assertTrue("纵坐标不得压到底栏+分页条上", targetY <= maxY + 0.5f);
    }

    @Test
    public void railAndTwoPaneRules_keepPhonePortraitUntouchedAndUpgradeWide() {
        // 手机竖屏（409x887dp）：维持底栏 + 单列 + 常规 BottomSheet
        assertFalse(WindowLayoutMetrics.useNavigationRail(409, 887));
        assertFalse(WindowLayoutMetrics.useTwoPane(409, 887));
        assertFalse(WindowLayoutMetrics.useTwoPaneSheet(409, 887));

        // 手机横屏（887x409dp）：启用 Rail + 双栏主页面 + 双栏抽屉
        assertTrue(WindowLayoutMetrics.useNavigationRail(887, 409));
        assertTrue(WindowLayoutMetrics.useTwoPane(887, 409));
        assertTrue(WindowLayoutMetrics.useTwoPaneSheet(887, 409));
        assertEquals(855, WindowLayoutMetrics.twoPaneSheetMaxWidthDp(887));
        assertEquals(348, WindowLayoutMetrics.twoPaneLeftWidthDp(887));

        // 平板竖屏（800x1280dp）与平板横屏（1280x800dp）
        assertTrue(WindowLayoutMetrics.useNavigationRail(800, 1280));
        assertTrue(WindowLayoutMetrics.useTwoPane(800, 1280));
        assertEquals(320, WindowLayoutMetrics.twoPaneLeftWidthDp(800));
        assertTrue(WindowLayoutMetrics.useNavigationRail(1280, 800));
        assertTrue(WindowLayoutMetrics.useTwoPane(1280, 800));
        assertEquals(880, WindowLayoutMetrics.twoPaneSheetMaxWidthDp(1280));
        assertEquals(380, WindowLayoutMetrics.twoPaneLeftWidthDp(1280));
    }

    @Test
    public void wikiTwoPaneAndFieldPair_preventSqueezingOnNarrowRightPaneAndLargeFont() {
        assertEquals(388, WindowLayoutMetrics.wikiTwoPaneLeftWidthDp(1200));
        assertEquals(356, WindowLayoutMetrics.wikiTwoPaneLeftWidthDp(900));
        assertTrue(WindowLayoutMetrics.wikiTwoPaneLeftWidthDp(760) >= 300);
        assertTrue(WindowLayoutMetrics.wikiTwoPaneLeftWidthDp(760) <= 340);
        assertTrue(WindowLayoutMetrics.wikiTwoPaneLeftWidthDp(620) >= 260);

        assertTrue(WindowLayoutMetrics.shouldStackWikiFieldPair(380, 1.0f));
        assertTrue(WindowLayoutMetrics.shouldStackWikiFieldPair(520, 1.25f));
        assertTrue(WindowLayoutMetrics.shouldStackWikiFieldPair(520, 1.35f));
        assertFalse(WindowLayoutMetrics.shouldStackWikiFieldPair(480, 1.0f));

        assertEquals(68, WindowLayoutMetrics.wikiFieldLabelWidthDp(180));
        assertEquals(76, WindowLayoutMetrics.wikiFieldLabelWidthDp(220));
        assertEquals(88, WindowLayoutMetrics.wikiFieldLabelWidthDp(260));
    }

    @Test
    public void twoPaneSheetHeightAndAudioWeight_adaptToCompactLandscapeAndTablet() {
        // 极矮横屏 360dp：扣除顶栏与底栏后不得强行撑到 284/304dp 导致截断
        int compactH = WindowLayoutMetrics.twoPaneSheetContentHeightDp(360, 108, 20, true, 520);
        assertEquals(232, compactH);
        // 常规手机横屏 409dp
        int phoneLandH = WindowLayoutMetrics.twoPaneSheetContentHeightDp(409, 108, 20, true, 520);
        assertEquals(281, phoneLandH);
        // 平板 800dp：受 tabletMaxDp 上限约束
        int tabletH = WindowLayoutMetrics.twoPaneSheetContentHeightDp(800, 108, 24, false, 520);
        assertEquals(520, tabletH);
        // 异常高度兜底
        assertEquals(260, WindowLayoutMetrics.twoPaneSheetContentHeightDp(0, 108, 20, true, 520));

        // 音频双栏抽屉左侧播控权重
        assertEquals(0.50f, WindowLayoutMetrics.audioSheetLeftWeight(720), 0.001f);
        assertEquals(0.45f, WindowLayoutMetrics.audioSheetLeftWeight(880), 0.001f);
    }

    @Test
    public void navRailCapsuleWidth_expandsForLargeFontScales() {
        assertEquals(74, WindowLayoutMetrics.navRailCapsuleWidthDp(1.0f));
        assertEquals(78, WindowLayoutMetrics.navRailCapsuleWidthDp(1.15f));
        assertEquals(84, WindowLayoutMetrics.navRailCapsuleWidthDp(1.30f));
    }

    @Test
    public void contribTwoPaneLeftWidth_leavesGenerousRightPaneAcrossBreakpoints() {
        // 手机横屏内容区（887 - 76 = 811dp）：左栏 ~284dp，右栏 > 520dp
        int phoneLand = WindowLayoutMetrics.contribTwoPaneLeftWidthDp(811);
        assertEquals(284, phoneLand);
        assertTrue(811 - phoneLand >= 520);
        // 平板竖屏内容区（800 - 76 = 724dp）：左栏保底 264dp
        assertEquals(264, WindowLayoutMetrics.contribTwoPaneLeftWidthDp(724));
        // 平板横屏内容区（1280 - 76 = 1204dp）：左栏 328dp，右栏 >= 870dp 足以 2 列
        assertEquals(328, WindowLayoutMetrics.contribTwoPaneLeftWidthDp(1204));
        assertEquals(304, WindowLayoutMetrics.contribTwoPaneLeftWidthDp(960));
    }
}
