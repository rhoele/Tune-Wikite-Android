package com.auramusic.wiki.classic;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

/**
 * Phase 8 (F-05 / D3) Classic 跨 Tab 迷你音频播放器专项单元测试。
 */
public class ClassicMiniPlayerTest {

    private static AudioPreviewController.Track sampleTrack(long id, String name, String artist) {
        return new AudioPreviewController.Track(id, name, artist, "https://example.com/c.jpg");
    }

    @Test
    public void minimizeAndCrossTabPersistence_keepsMiniBarVisibleAcrossAllFourTabs() {
        ClassicMiniPlayerCoordinator.Session session = new ClassicMiniPlayerCoordinator.Session();
        session.albumId = 2001L;
        session.albumName = "Demo EP";
        session.sheetOpen = true;

        // 抽屉展开时迷你条隐藏
        ClassicMiniPlayerCoordinator.UiModel whileOpen = ClassicMiniPlayerCoordinator.buildUiModel(
                session, sampleTrack(1L, "Track A", "Artist A"),
                AudioPreviewController.State.PLAYING, 3, 45_000, 180_000, "", "",
                "正在缓冲…", "播放失败");
        assertFalse(whileOpen.visible);

        // 用户点击最小化/收起抽屉：保持播放并转入迷你条
        boolean keepPlaying = ClassicMiniPlayerCoordinator.onSheetDismissed(
                session, false, AudioPreviewController.State.PLAYING, true);
        assertTrue(keepPlaying);
        assertTrue(session.minimized);
        assertFalse(session.sheetOpen);

        // 依次切换 4 个逻辑 Tab，迷你条 UI 投影均持续存在且状态完全一致
        String[] allTabs = {
                UiSwitchCoordinator.TAB_CONTRIBUTE,
                UiSwitchCoordinator.TAB_WIKI,
                UiSwitchCoordinator.TAB_DOWNLOAD,
                UiSwitchCoordinator.TAB_UPLOAD
        };
        for (String ignoredTab : allTabs) {
            ClassicMiniPlayerCoordinator.UiModel model = ClassicMiniPlayerCoordinator.buildUiModel(
                    session, sampleTrack(1L, "Track A", "Artist A"),
                    AudioPreviewController.State.PLAYING, 3, 45_000, 180_000, "", "",
                    "正在缓冲…", "播放失败");
            assertTrue(model.visible);
            assertEquals("Track A", model.title);
            assertEquals("Artist A", model.subtitle);
            assertTrue(model.playing);
            assertTrue("多曲目应显示下一曲按钮", model.multiTrack);
            assertEquals(250, model.progressPermille);
        }
    }

    @Test
    public void singleTrackAndPauseAndErrorStates_projectAccurately() {
        ClassicMiniPlayerCoordinator.Session session = new ClassicMiniPlayerCoordinator.Session();
        session.minimized = true;

        // 单曲暂停态：隐藏下一曲按钮，进度准确
        ClassicMiniPlayerCoordinator.UiModel paused = ClassicMiniPlayerCoordinator.buildUiModel(
                session, sampleTrack(2L, "Solo Song", "Soloist"),
                AudioPreviewController.State.PAUSED, 1, 90_000, 180_000, "", "VIP 30秒试听",
                "正在缓冲…", "播放失败");
        assertTrue(paused.visible);
        assertFalse(paused.playing);
        assertFalse("单曲不得显示下一曲按钮", paused.multiTrack);
        assertEquals("VIP 30秒试听", paused.subtitle);
        assertEquals(500, paused.progressPermille);

        // 加载缓冲态
        ClassicMiniPlayerCoordinator.UiModel loading = ClassicMiniPlayerCoordinator.buildUiModel(
                session, sampleTrack(2L, "Solo Song", "Soloist"),
                AudioPreviewController.State.LOADING, 1, 0, 0, "", "",
                "正在缓冲…", "播放失败");
        assertTrue(loading.visible);
        assertTrue(loading.loading);
        assertEquals("正在缓冲…", loading.subtitle);
        assertEquals(0, loading.progressPermille);

        // 错误态
        ClassicMiniPlayerCoordinator.UiModel err = ClassicMiniPlayerCoordinator.buildUiModel(
                session, sampleTrack(2L, "Solo Song", "Soloist"),
                AudioPreviewController.State.ERROR, 1, 0, 0, "网络超时", "",
                "正在缓冲…", "播放失败");
        assertTrue(err.visible);
        assertTrue(err.error);
        assertEquals("播放失败 · 网络超时", err.subtitle);
    }

    @Test
    public void explicitStopOrIdleOrEmptyQueue_hidesMiniBarCleanly() {
        ClassicMiniPlayerCoordinator.Session session = new ClassicMiniPlayerCoordinator.Session();
        session.sheetOpen = true;
        session.albumId = 99L;

        // 用户点击关闭按钮：明确停止并清空会话
        boolean keep = ClassicMiniPlayerCoordinator.onSheetDismissed(
                session, true, AudioPreviewController.State.PLAYING, true);
        assertFalse(keep);
        assertFalse(session.minimized);
        assertEquals(0L, session.albumId);

        // 即使会话误标 minimized，若队列为空或状态为 IDLE，绝不渲染空白条
        session.minimized = true;
        assertFalse(ClassicMiniPlayerCoordinator.buildUiModel(
                session, null, AudioPreviewController.State.PLAYING, 1, 0, 0, "", "",
                "缓冲中", "失败").visible);
        assertFalse(ClassicMiniPlayerCoordinator.buildUiModel(
                session, sampleTrack(3L, "X", "Y"), AudioPreviewController.State.IDLE, 1, 0, 0, "", "",
                "缓冲中", "失败").visible);
        assertFalse(ClassicMiniPlayerCoordinator.buildUiModel(
                session, sampleTrack(3L, "X", "Y"), AudioPreviewController.State.PLAYING, 0, 0, 0, "", "",
                "缓冲中", "失败").visible);
    }

    @Test
    public void reopenCurrent_hidesMiniBarWithoutClearingAlbumContext() {
        ClassicMiniPlayerCoordinator.clearSessionOnly();
        ClassicMiniPlayerCoordinator.onSheetOpened(777L, "Album Seven");
        assertTrue(ClassicMiniPlayerCoordinator.handleSheetDismissed(
                false, AudioPreviewController.State.PLAYING, true));
        assertTrue(ClassicMiniPlayerCoordinator.isMinimized());
        assertEquals(777L, ClassicMiniPlayerCoordinator.currentAlbumId());

        // 从任意 Tab 点击迷你条重新展开完整播放器
        ClassicMiniPlayerCoordinator.onSheetReopened();
        assertFalse(ClassicMiniPlayerCoordinator.isMinimized());
        assertEquals(777L, ClassicMiniPlayerCoordinator.currentAlbumId());
        assertEquals("Album Seven", ClassicMiniPlayerCoordinator.currentAlbumName());

        ClassicMiniPlayerCoordinator.clearSessionOnly();
    }

    @Test
    public void targetLiftCalculation_matchesAllFourChromeStatesWithoutJump() {
        int navOnly = 220;
        int pagerBase = 140;
        int navMargin = 48;
        int attachedInset = 64;
        int navBar = 64;
        int gap = 24;

        // 1. 仅底栏显示（歌曲百科 / 声云下载 / 专辑上传）
        assertEquals(navOnly + gap, ClassicMiniPlayerCoordinator.computeTargetLiftPx(
                false, false, true, navOnly, pagerBase, navMargin, attachedInset, navBar, gap));

        // 2. 底栏 + 页码条合并显示（我的贡献顶部）
        assertEquals(navOnly + pagerBase + gap, ClassicMiniPlayerCoordinator.computeTargetLiftPx(
                false, true, true, navOnly, pagerBase, navMargin, attachedInset, navBar, gap));

        // 3. 悬浮态下滚动隐藏底栏、页码条独立胶囊（我的贡献下滑）
        assertEquals(pagerBase + navMargin + gap, ClassicMiniPlayerCoordinator.computeTargetLiftPx(
                true, true, true, navOnly, pagerBase, navMargin, attachedInset, navBar, gap));

        // 4. 贴底态下滚动隐藏底栏、页码条独立吸底（补手势安全区）
        assertEquals(pagerBase + attachedInset + gap, ClassicMiniPlayerCoordinator.computeTargetLiftPx(
                true, true, false, navOnly, pagerBase, navMargin, attachedInset, navBar, gap));

        // 5. 均隐藏时避让手势条
        assertEquals(navBar + gap, ClassicMiniPlayerCoordinator.computeTargetLiftPx(
                true, false, true, navOnly, pagerBase, navMargin, attachedInset, navBar, gap));
    }

    @Test
    public void navRailBottomLayout_sideBySideWhenWideAndStacksCleanlyWhenNarrow() {
        int minPager = 912;   // 304dp @ 3x
        int maxPager = 1020;  // 340dp @ 3x
        int minMini = 864;    // 288dp @ 3x
        int maxMini = 1080;   // 360dp @ 3x
        int gap = 36;         // 12dp @ 3x

        // 1. 宽横屏（如 PKX110 2640px 扣除侧栏与左右安全区后剩 2166px）：完整目标宽度并排不重叠
        ClassicMiniPlayerCoordinator.RailBottomLayout wide =
                ClassicMiniPlayerCoordinator.computeRailBottomLayout(
                        2166, true, true, minPager, maxPager, minMini, maxMini, gap);
        assertTrue(wide.sideBySide);
        assertEquals(maxPager, wide.pagerWidthPx);
        assertEquals(maxMini, wide.miniWidthPx);
        assertTrue(wide.pagerWidthPx + gap + wide.miniWidthPx <= 2166);

        // 2. 中等横屏（可用 1940px，满足最小并排 912+36+864=1812 但小于完整 2136）：按比例分配且留足间距
        ClassicMiniPlayerCoordinator.RailBottomLayout medium =
                ClassicMiniPlayerCoordinator.computeRailBottomLayout(
                        1940, true, true, minPager, maxPager, minMini, maxMini, gap);
        assertTrue(medium.sideBySide);
        assertTrue(medium.pagerWidthPx >= minPager && medium.pagerWidthPx <= maxPager);
        assertTrue(medium.miniWidthPx >= minMini && medium.miniWidthPx <= maxMini);
        assertEquals(1940 - gap, medium.pagerWidthPx + medium.miniWidthPx);

        // 3. 窄分屏侧栏（可用 1500px < 1812px）：安全回退为非并排（垂直叠放）
        ClassicMiniPlayerCoordinator.RailBottomLayout narrow =
                ClassicMiniPlayerCoordinator.computeRailBottomLayout(
                        1500, true, true, minPager, maxPager, minMini, maxMini, gap);
        assertFalse(narrow.sideBySide);
        assertEquals(maxPager, narrow.pagerWidthPx);
        assertEquals(maxMini, narrow.miniWidthPx);

        // 4. 仅分页条或仅迷你条可见时无需并排偏移
        assertFalse(ClassicMiniPlayerCoordinator.computeRailBottomLayout(
                2166, true, false, minPager, maxPager, minMini, maxMini, gap).sideBySide);
        assertFalse(ClassicMiniPlayerCoordinator.computeRailBottomLayout(
                2166, false, true, minPager, maxPager, minMini, maxMini, gap).sideBySide);
    }

    @Test
    public void navRailTargetLift_alignsWhenSideBySideAndClearsPagerWhenStacked() {
        int navOnly = 108;
        int pagerBase = 168;
        int navMargin = 0;        // 贴边态下底栏自身 margin 为 0
        int railMargin = 102;     // 侧栏独立分页胶囊自带底边距（含安全区 + 10dp/12dp）
        int attachedInset = 72;
        int navBar = 72;
        int gap = 24;

        // 1. 侧栏横屏并排（悬浮/贴边一致）：迷你条与分页胶囊对齐于同一底部安全基线
        assertEquals(railMargin, ClassicMiniPlayerCoordinator.computeTargetLiftPx(
                true, true, true, true, true,
                navOnly, pagerBase, navMargin, railMargin, attachedInset, navBar, gap));
        assertEquals(railMargin, ClassicMiniPlayerCoordinator.computeTargetLiftPx(
                true, true, true, true, false,
                navOnly, pagerBase, navMargin, railMargin, attachedInset, navBar, gap));

        // 2. 侧栏窄屏回退叠放：无论悬浮还是贴边态，都严格抬升至 pagerBase + railMargin + gap 之上
        assertEquals(pagerBase + railMargin + gap, ClassicMiniPlayerCoordinator.computeTargetLiftPx(
                true, false, true, true, false,
                navOnly, pagerBase, navMargin, railMargin, attachedInset, navBar, gap));
        assertEquals(pagerBase + railMargin + gap, ClassicMiniPlayerCoordinator.computeTargetLiftPx(
                true, false, true, true, true,
                navOnly, pagerBase, navMargin, railMargin, attachedInset, navBar, gap));

        // 3. 侧栏其他 Tab（无分页条）：保持同一底部安全基线，切 Tab 不上下跳动
        assertEquals(railMargin, ClassicMiniPlayerCoordinator.computeTargetLiftPx(
                true, false, true, false, false,
                navOnly, pagerBase, navMargin, railMargin, attachedInset, navBar, gap));

        // 4. 非侧栏模式完全兼容既有底栏逻辑
        assertEquals(pagerBase + attachedInset + gap, ClassicMiniPlayerCoordinator.computeTargetLiftPx(
                false, false, true, true, false,
                navOnly, pagerBase, navMargin, railMargin, attachedInset, navBar, gap));
    }

    @Test
    public void hostDestroyReleasePolicy_preservesOnRotationAndUiSwitch_releasesOnFinish() {
        assertFalse("配置变更重建不得杀死正在播放的迷你播放器",
                ClassicMiniPlayerCoordinator.shouldReleaseOnHostDestroy(true, true, false));
        assertFalse("跨 UI 切换交接不得误杀播放器",
                ClassicMiniPlayerCoordinator.shouldReleaseOnHostDestroy(true, false, true));
        assertFalse("系统后台回收非主动退出不强制中断",
                ClassicMiniPlayerCoordinator.shouldReleaseOnHostDestroy(false, false, false));
        assertTrue("用户真正退出主壳时必须释放音频资源",
                ClassicMiniPlayerCoordinator.shouldReleaseOnHostDestroy(true, false, false));
    }

    @Test
    public void navRailCenteredStart_attachedAndFloatingPagersAreSymmetricInContentArea() {
        // 1. 贴底态 PKX110 横屏：screenW=2640, railStart=361, rightSafeInset=0, targetW=1071
        int attachedStart = ClassicMiniPlayerCoordinator.computeRailCenteredStartPx(
                2640, 361, 0, 1071);
        assertEquals(965, attachedStart);
        assertEquals(604, attachedStart - 361);
        assertEquals(604, 2640 - (attachedStart + 1071));

        // 2. 悬浮态 PKX110 横屏（含两侧各 60px 对称内边距）：pager 区间 [986, 2057]，左右边距均为 583px
        int floatingStart = ClassicMiniPlayerCoordinator.computeRailCenteredStartPx(
                2640, 403, 0, 1191);
        assertEquals(926, floatingStart);
        int pagerLeft = floatingStart + 60;
        int pagerRight = floatingStart + 1191 - 60;
        assertEquals(986, pagerLeft);
        assertEquals(2057, pagerRight);
        assertEquals(583, pagerLeft - 403);
        assertEquals(583, 2640 - pagerRight);
    }

    @Test
    public void navRailCenteredStart_landscape270AndNarrowClamping_neverOffsetsOrOverflows() {
        // 1. 270 度横屏右侧存在挖孔安全区（rightSafeInset > 0）
        int landscape270Start = ClassicMiniPlayerCoordinator.computeRailCenteredStartPx(
                2640, 229, 132, 1071);
        assertEquals(833, landscape270Start);
        assertEquals(604, landscape270Start - 229);
        assertEquals(604, (2640 - 132) - (landscape270Start + 1071));

        // 1b. 中等窄横屏（wm size 1216x1800, attached, railStart=318）：完整 1800px 窗口宽下误差 <= 1px
        int caseDStart = ClassicMiniPlayerCoordinator.computeRailCenteredStartPx(
                1800, 318, 0, 1071);
        assertEquals(523, caseDStart);
        assertEquals(205, caseDStart - 318);
        assertEquals(206, 1800 - (caseDStart + 1071));

        // 2. 窄屏且覆盖层宽于可用区：钳位在 railStart，不得侵占侧栏或左越界
        int clampedToRail = ClassicMiniPlayerCoordinator.computeRailCenteredStartPx(
                1000, 361, 0, 1071);
        assertEquals(361, clampedToRail);
        assertTrue(clampedToRail >= 361);

        // 3. 极窄窗口（可用区 <= 0）与负值输入保护：不得小于 railStart，不得为负
        int extremeNarrow = ClassicMiniPlayerCoordinator.computeRailCenteredStartPx(
                300, 361, 132, 1071);
        assertEquals(361, extremeNarrow);
        assertTrue(extremeNarrow >= 0);

        int negativeInputs = ClassicMiniPlayerCoordinator.computeRailCenteredStartPx(
                -50, -40, -20, -100);
        assertEquals(0, negativeInputs);

        int negativeRailAndInset = ClassicMiniPlayerCoordinator.computeRailCenteredStartPx(
                1000, -40, -20, 200);
        assertEquals(400, negativeRailAndInset);
    }
}
