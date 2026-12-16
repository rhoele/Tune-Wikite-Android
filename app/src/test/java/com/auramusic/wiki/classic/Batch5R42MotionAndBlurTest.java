package com.auramusic.wiki.classic;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import com.auramusic.wiki.classic.coui.CouiNavigationEventsKt;
import com.auramusic.wiki.classic.coui.CouiSheetEdgeBlurKt;
import com.auramusic.wiki.classic.coui.SheetProgressiveSpec;

import org.junit.Test;

/**
 * r42 单元测试（覆盖 #2 氛围光相位连续性、#3 零胶囊跳变形变帧、#4 真 COUI 抽屉渐进模糊规范参数）：
 * 1) 播放器暂停/恢复播放时，氛围光与悬浮球呼吸相位增量推进、暂停期间精确停留在当前帧角度绝不跳回 0；
 * 2) 音频概览 ↔ 迷你悬浮球对称容器形变（cardExtraWidthPx = 0f）全程宽度等于高度（零横胶囊形态跳变）；
 * 3) 抽屉渐进模糊规格参数对齐 COUI TopAppBarGlow（30f * scale）并正确处理无模糊回退。
 */
public class Batch5R42MotionAndBlurTest {

    @Test
    public void ambientPhaseAdvancesContinuouslyAndHoldsOnPause() {
        double periodNs = 9_000_000_000.0;
        float twoPi = (float) (Math.PI * 2.0);

        // 播放推进 2.25 秒（1/4 周期）-> pi/2
        float p1 = CouiAudioPreviewKt.advanceAmbientPhase(0f, 2_250_000_000L, periodNs);
        assertEquals((float) (Math.PI / 2.0), p1, 0.001f);

        // 暂停（deltaNanos <= 0）：精确停留在当前相位，绝不跳回 0
        float paused = CouiAudioPreviewKt.advanceAmbientPhase(p1, 0L, periodNs);
        assertEquals(p1, paused, 0.0001f);

        // 恢复播放继续推进 6.75 秒（3/4 周期）-> 环绕回到 0
        float p2 = CouiAudioPreviewKt.advanceAmbientPhase(paused, 6_750_000_000L, periodNs);
        assertTrue(p2 >= 0f && p2 < twoPi);
        assertTrue(p2 < 0.01f || Math.abs(p2 - twoPi) < 0.01f);
    }

    @Test
    public void symmetricContainerMorphEliminatesCapsuleShapeJump() {
        // r42 生产参数：cardExtraWidthPx = 0f，壳层全程对称包覆封面（width == height），杜绝横胶囊→圆球突变
        for (float t : new float[]{0f, 0.25f, 0.5f, 0.75f, 1f}) {
            ContainerMorphFrame toMini = CouiAudioPreviewKt.computeContainerMorphFrame(
                    t, true, 72f, 1480f, 192f, 16f, 1020f, 1800f, 180f, 30f, 60f, 0f, 12f);
            assertEquals(toMini.getShellWidthPx(), toMini.getShellHeightPx(), 0.01f);
            assertTrue(toMini.getShellWidthPx() >= toMini.getCoverSizePx());

            ContainerMorphFrame toSheet = CouiAudioPreviewKt.computeContainerMorphFrame(
                    t, false, 1020f, 1800f, 180f, 30f, 72f, 1480f, 192f, 16f, 60f, 0f, 12f);
            assertEquals(toSheet.getShellWidthPx(), toSheet.getShellHeightPx(), 0.01f);
            assertTrue(toSheet.getShellWidthPx() >= toSheet.getCoverSizePx());
        }
    }

    @Test
    public void sheetProgressiveSpecAlignsWithCouiTopAppBarGlow() {
        // 标准强度（1.0f）3.5x 密度屏（PKX110）实色抽屉：blurRadiusDp = 30f / 3.5 ≈ 8.57f，深色峰值 0.40f 对齐 TopAppBarGlowKt
        SheetProgressiveSpec darkBlur = CouiSheetEdgeBlurKt.computeSheetProgressiveSpec(
                true, true, 1.0f, CouiSheetEdgeBlurKt.SHEET_GLOW_BASE_RADIUS_PX, 3.5f, false);
        assertEquals(30f, darkBlur.getBlurRadiusPx(), 0.01f);
        assertEquals(30f / 3.5f, darkBlur.getBlurRadiusDp(), 0.01f);
        assertEquals(0.40f, darkBlur.getFadePeakAlpha(), 0.001f);
        assertTrue(darkBlur.getMidStopAlpha() < darkBlur.getFadePeakAlpha());

        // 实时毛玻璃抽屉（hasGlassFill=true）：降低纯色罩峰值（0.16f），消除深灰补丁色差
        SheetProgressiveSpec glassDark = CouiSheetEdgeBlurKt.computeSheetProgressiveSpec(
                true, true, 1.0f, CouiSheetEdgeBlurKt.SHEET_GLOW_BASE_RADIUS_PX, 3.5f, true);
        assertEquals(0.16f, glassDark.getFadePeakAlpha(), 0.001f);

        // 浓模糊（1.35f）浅色：半径按比例放大，dp 同步除密度
        SheetProgressiveSpec lightStrong = CouiSheetEdgeBlurKt.computeSheetProgressiveSpec(
                true, false, 1.35f, CouiSheetEdgeBlurKt.SHEET_GLOW_BASE_RADIUS_PX, 3.0f, false);
        assertEquals(40.5f, lightStrong.getBlurRadiusPx(), 0.01f);
        assertEquals(13.5f, lightStrong.getBlurRadiusDp(), 0.01f);
        assertEquals(0.92f, lightStrong.getFadePeakAlpha(), 0.001f);

        // 无模糊回退（API 26–32 或用户关闭模糊）：提高羽化底色峰值保证文字不穿帮
        SheetProgressiveSpec fallback = CouiSheetEdgeBlurKt.computeSheetProgressiveSpec(
                false, true, 1.0f, CouiSheetEdgeBlurKt.SHEET_GLOW_BASE_RADIUS_PX, 3.0f, false);
        assertTrue(fallback.getFadePeakAlpha() > darkBlur.getFadePeakAlpha());
    }

    @Test
    public void blendedMorphTargetTracksLiveSheetAtCompletion() {
        // 最小化时直接跟踪迷你球最新停靠位置
        assertEquals(1020f, CouiAudioPreviewKt.computeBlendedMorphTargetX(
                0.5f, true, 72f, 80f, true, 1020f, true), 0.01f);

        // 展开前半段（<= 0.52）：保持上次静止落点，不被初露底部的抽屉向下拉扯
        assertEquals(1480f, CouiAudioPreviewKt.computeBlendedMorphTargetY(
                0.20f, false, 1480f, 1950f, true, 1800f, true), 0.01f);

        // r55：即便进入中后段（0.65），若抽屉仍远在屏底（差值 > 105px），平滑接近度因子也保持静止目标杜绝 S 型折返/过冲
        assertEquals(1480f, CouiAudioPreviewKt.computeBlendedMorphTargetY(
                0.65f, false, 1480f, 2280f, true, 1800f, true), 0.01f);

        // 展开收尾（>= 0.82）且抽屉接近落位（差值 <= 24px）：100% 锁定实时抽屉封面槽位，移交瞬间 0.0px 零跳变
        assertEquals(1492f, CouiAudioPreviewKt.computeBlendedMorphTargetY(
                0.82f, false, 1480f, 1492f, true, 1800f, true), 0.01f);
    }

    @Test
    public void snappyAudioMorphSpringRespectsMotionScaleWithoutBallooning() {
        // 标准动效倍率：干脆利落的 COUI 临界阻尼弹簧（260f/290f），无拖沓感与逐帧阴影重建
        AudioMorphSpringParams miniStd = CouiAudioPreviewKt.computeAudioMorphSpringParams(true, 1.0f);
        AudioMorphSpringParams expandStd = CouiAudioPreviewKt.computeAudioMorphSpringParams(false, 1.0f);
        assertTrue(miniStd.getEnabled());
        assertTrue(expandStd.getEnabled());
        assertTrue(miniStd.getStiffness() >= 240f && miniStd.getStiffness() <= 300f);
        assertTrue(expandStd.getStiffness() >= 260f && expandStd.getStiffness() <= 320f);
        assertTrue(miniStd.getDampingRatio() >= 0.88f);
        assertTrue(expandStd.getDampingRatio() >= 0.88f);

        // 放大动效倍率（1.5x）时刚度按 1/scale^2 下降
        AudioMorphSpringParams miniSlow = CouiAudioPreviewKt.computeAudioMorphSpringParams(true, 1.5f);
        assertTrue(miniSlow.getStiffness() < miniStd.getStiffness());

        // 关闭动效（0f）时直接禁用飞行过渡
        AudioMorphSpringParams disabled = CouiAudioPreviewKt.computeAudioMorphSpringParams(true, 0f);
        assertTrue(!disabled.getEnabled());

        // 全程恒定 liftScale == 1.0f 且 elevationDp == 10f（杜绝气球放大与逐帧阴影重建掉帧）
        for (float t : new float[]{0f, 0.5f, 1f}) {
            ContainerMorphFrame f = CouiAudioPreviewKt.computeContainerMorphFrame(
                    t, true, 72f, 1480f, 192f, 16f, 1020f, 1800f, 180f, 30f, 40f, 0f, 10f);
            assertEquals(1.0f, f.getLiftScale(), 0.0001f);
            assertEquals(10.0f, f.getElevationDp(), 0.0001f);
        }

        // r54：全情景抛物线校验：
        // 1) 右侧靠下返回抽屉（toMini=false）：数学 a > 0（开口向上 ∪，屏幕 coverY = linearY + 0.85*arc），与上升抽屉搭配
        ContainerMorphFrame expandRightBottom = CouiAudioPreviewKt.computeContainerMorphFrame(
                0.5f, false, 1020f, 2050f, 180f, 30f, 72f, 1480f, 192f, 16f, 100f, 0f, 10f);
        // 线性中点 y=1765，向下弯弧 +85px -> 1850px（数学 a > 0）
        assertEquals(1850f, expandRightBottom.getCoverY(), 0.5f);

        // 2) 右侧靠上返回抽屉（toMini=false）：同样保持数学 a > 0（开口向上 ∪），先顺势下落再平缓切入槽位
        ContainerMorphFrame expandRightTop = CouiAudioPreviewKt.computeContainerMorphFrame(
                0.5f, false, 1020f, 300f, 180f, 30f, 72f, 1480f, 192f, 16f, 100f, 0f, 10f);
        assertEquals(890f + 85f, expandRightTop.getCoverY(), 0.5f);

        // 3) 左侧同列停靠返回/最小化（|dx| == 0）：垂直弧度衰减为 0，杜绝反向折返
        ContainerMorphFrame expandLeftVertical = CouiAudioPreviewKt.computeContainerMorphFrame(
                0.5f, false, 84f, 2050f, 180f, 30f, 84f, 1480f, 192f, 16f, 100f, 0f, 10f);
        assertEquals(1765f, expandLeftVertical.getCoverY(), 0.5f);
        ContainerMorphFrame miniLeftVertical = CouiAudioPreviewKt.computeContainerMorphFrame(
                0.5f, true, 84f, 1480f, 192f, 16f, 84f, 300f, 180f, 30f, 100f, 0f, 10f);
        assertEquals(890f, miniLeftVertical.getCoverY(), 0.5f);

        // r56：按水平跨度自适应恢复饱满抛物线弧高（横跨 910px @ 3.5x -> ~273px 基准，展开 0.85x ~232px）
        float fullSpanArc = CouiAudioPreviewKt.computeAudioMorphArcLiftPx(910f, 3.5f);
        assertEquals(273f, fullSpanArc, 1.0f);
        assertTrue(fullSpanArc * 0.85f >= 200f && fullSpanArc * 0.85f <= 260f);
        // 极小跨度按 56dp 下限钳位，超大跨度按 86dp 上限钳位
        assertEquals(196f, CouiAudioPreviewKt.computeAudioMorphArcLiftPx(20f, 3.5f), 0.5f);
        assertEquals(301f, CouiAudioPreviewKt.computeAudioMorphArcLiftPx(2000f, 3.5f), 0.5f);
    }

    @Test
    public void predictiveBackProgressNormalizesRawAndTouchDelta() {
        // 系统传来有效 progress 时直接透传
        assertEquals(0.42f, CouiNavigationEventsKt.normalizePredictiveBackProgress(
                0.42f, 300f, 0f, 0, 1216f), 0.0001f);

        // 当 ROM 侧滑仅更新 touchX 而将 rawProgress 置 0 时，按左边缘内滑位移换算进度
        float leftNorm = CouiNavigationEventsKt.normalizePredictiveBackProgress(
                0f, 273.6f, 0f, 0, 1216f);
        assertEquals(0.50f, leftNorm, 0.01f);

        // 右边缘内滑位移换算进度（EDGE_RIGHT = 1）
        float rightNorm = CouiNavigationEventsKt.normalizePredictiveBackProgress(
                0f, 1216f - 273.6f, 1216f, 1, 1216f);
        assertEquals(0.50f, rightNorm, 0.01f);

        // 反向滑动钳位在 0f
        assertEquals(0f, CouiNavigationEventsKt.normalizePredictiveBackProgress(
                0f, 0f, 50f, 0, 1216f), 0.0001f);
    }

    @Test
    public void bottomSheetDialogHostLifecycleTracksShowDismissAndMorph() {
        // 展示中必须保持挂载
        assertTrue(com.auramusic.wiki.classic.coui.CouiBottomSheetKt
                .shouldKeepBottomSheetDialogMounted(true, true, false));
        // 关闭但退场动画尚未收口：保持挂载让预测性返回/弹簧退场播完
        assertTrue(com.auramusic.wiki.classic.coui.CouiBottomSheetKt
                .shouldKeepBottomSheetDialogMounted(false, false, false));
        // 音频封面飞行形变期间强制保活
        assertTrue(com.auramusic.wiki.classic.coui.CouiBottomSheetKt
                .shouldKeepBottomSheetDialogMounted(false, true, true));
        // 仅当隐藏 + 退场收口 + 无形变保活时卸载 Dialog 零常驻窗口开销
        assertTrue(!com.auramusic.wiki.classic.coui.CouiBottomSheetKt
                .shouldKeepBottomSheetDialogMounted(false, true, false));
    }

    @Test
    public void miniCoverVisibilityBridgesCrossWindowExpandFirstFrame() {
        // 正常停靠态显示，抽屉静态打开态隐藏
        assertTrue(CouiAudioPreviewKt.shouldShowMiniCoverDuringMorph(true, false, false, false));
        assertTrue(!CouiAudioPreviewKt.shouldShowMiniCoverDuringMorph(false, false, false, false));
        // 展开起飞首帧（Dialog 尚未提交首帧 Surface）：迷你球保持托底可见，消除 1 帧空洞
        assertTrue(CouiAudioPreviewKt.shouldShowMiniCoverDuringMorph(false, true, false, false));
        // Dialog 首帧提交完毕开始起飞：迷你球立即隐身交接给飞行层
        assertTrue(!CouiAudioPreviewKt.shouldShowMiniCoverDuringMorph(false, true, false, true));
        // 最小化飞行期间隐藏迷你球，落位清零 activeMorph 后恢复显示
        assertTrue(!CouiAudioPreviewKt.shouldShowMiniCoverDuringMorph(true, true, true, true));
    }

    @Test
    public void songDraftArtistAllowsMultipleDistinctCustomArtistsAndDeduplicates() {
        java.util.List<AlbumDraft.Artist> artists = new java.util.ArrayList<>();
        java.util.List<AlbumDraft.Artist> removed = new java.util.ArrayList<>();

        AlbumDraft.Artist c1 = new AlbumDraft.Artist(0L, "CustomAlpha", "");
        AlbumDraft.Artist c2 = new AlbumDraft.Artist(0L, "CustomBeta", "");
        AlbumDraft.Artist c2Dup = new AlbumDraft.Artist(0L, "  CustomBeta  ", "");
        AlbumDraft.Artist blank = new AlbumDraft.Artist(0L, "   ", "");
        AlbumDraft.Artist catalog = new AlbumDraft.Artist(12345L, "CatalogOne", "");
        AlbumDraft.Artist catalogDup = new AlbumDraft.Artist(12345L, "CatalogOneRenamed", "");

        // 连续添加多个 id=0 自定义艺人必须全部成功（修复 r60 前 it.id==artist.id 吞掉第二个自定义艺人问题）
        assertTrue(CouiUploadPageKt.addSongDraftArtist(artists, removed, c1));
        assertTrue(CouiUploadPageKt.addSongDraftArtist(artists, removed, c2));
        assertTrue(!CouiUploadPageKt.addSongDraftArtist(artists, removed, c2Dup));
        assertTrue(!CouiUploadPageKt.addSongDraftArtist(artists, removed, blank));
        assertTrue(CouiUploadPageKt.addSongDraftArtist(artists, removed, catalog));
        assertTrue(!CouiUploadPageKt.addSongDraftArtist(artists, removed, catalogDup));
        assertEquals(3, artists.size());

        // 分别移除两个自定义艺人：候选列表必须保留两者而非按 id=0 互覆盖
        CouiUploadPageKt.removeSongDraftArtist(artists, removed, c1);
        CouiUploadPageKt.removeSongDraftArtist(artists, removed, c2);
        assertEquals(1, artists.size());
        assertEquals(2, removed.size());

        // 仅点回 CustomAlpha：CustomBeta 必须留在候选中
        assertTrue(CouiUploadPageKt.addSongDraftArtist(artists, removed, c1));
        assertEquals(2, artists.size());
        assertEquals(1, removed.size());
        assertEquals("CustomBeta", removed.get(0).name);
    }

    @Test
    public void expandMorphSettledYUsesNewSheetGeometryAcrossDifferentTrackCounts() {
        // 签名匹配且已测得新抽屉纯布局底距时，直接以窗口底边反推新抽屉静止 Y，不受旧抽屉高度残留干扰
        float resolvedTall = CouiAudioPreviewKt.resolveExpandMorphSettledY(
                1820f, 1240f, 2640f, true);
        assertEquals(1400f, resolvedTall, 0.01f);

        // 签名不匹配（仍是上一张不同曲目数抽屉的旧几何）时安全回退
        float fallback = CouiAudioPreviewKt.resolveExpandMorphSettledY(
                1820f, 1240f, 2640f, false);
        assertEquals(1820f, fallback, 0.01f);

        // 不同曲目数生成的布局签名必须不同
        AudioPreviewRequest single = new AudioPreviewRequest(
                java.util.Collections.singletonList(
                        new AudioPreviewController.Track(101L, "A", "X", "")),
                0, 0L, "");
        AudioPreviewRequest multi = new AudioPreviewRequest(
                java.util.Arrays.asList(
                        new AudioPreviewController.Track(101L, "A", "X", ""),
                        new AudioPreviewController.Track(102L, "B", "X", "")),
                0, 500L, "EP");
        assertTrue(!CouiAudioPreviewKt.audioRequestLayoutSignature(single)
                .equals(CouiAudioPreviewKt.audioRequestLayoutSignature(multi)));
    }
}
