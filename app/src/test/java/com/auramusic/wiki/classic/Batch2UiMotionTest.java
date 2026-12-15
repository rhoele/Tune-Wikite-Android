package com.auramusic.wiki.classic;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import com.auramusic.wiki.classic.coui.CouiPageKt;

import org.junit.Test;

/**
 * r40 批次 2 单元测试：
 * 1) #10 音频管理 A-Z 索引条动态手势排除区间（严格不超过 Android 200dp 上限，上下边界安全钳位）；
 * 2) #9 跳转/程序化滚动后顶栏模糊有效偏移合并；
 * 3) #4 音频预览封面 ↔ 迷你悬浮封面双向弹簧形变插值与圆环过渡透明度。
 */
public class Batch2UiMotionTest {

    @Test
    public void letterIndexExclusionBandNeverExceedsCapAndClampsEdges() {
        // 常规中间触摸：1000px 高索引条，上限 400px，触摸 y=500 -> [300, 700]
        int[] mid = LetterIndexBar.computeClampedExclusionBand(1000, 500f, 400);
        assertEquals(300, mid[0]);
        assertEquals(700, mid[1]);
        assertTrue(mid[1] - mid[0] <= 400);

        // 顶部触摸：y=20 -> 钳位到 [0, 400]
        int[] top = LetterIndexBar.computeClampedExclusionBand(1000, 20f, 400);
        assertEquals(0, top[0]);
        assertEquals(400, top[1]);

        // 底部触摸：y=990 -> 钳位到 [600, 1000]
        int[] bottom = LetterIndexBar.computeClampedExclusionBand(1000, 990f, 400);
        assertEquals(600, bottom[0]);
        assertEquals(1000, bottom[1]);

        // 索引条本身短于上限：完整覆盖 [0, 260]
        int[] shortBar = LetterIndexBar.computeClampedExclusionBand(260, 100f, 400);
        assertEquals(0, shortBar[0]);
        assertEquals(260, shortBar[1]);

        // 异常高度 0 安全返回 [0, 0]
        int[] empty = LetterIndexBar.computeClampedExclusionBand(0, 100f, 400);
        assertEquals(0, empty[0]);
        assertEquals(0, empty[1]);
    }

    @Test
    public void topBarGlowOffsetPreservesBlurAfterProgrammaticJump() {
        // 顶部静止：偏移为 0
        assertEquals(0f, CouiPageKt.effectiveTopBarGlowOffsetPx(0f, 0, 0, 96f), 0.001f);

        // 程序化跳转（如通知定位、A-Z 跳转、切页切回）导致 behaviorOffset=0 但列表已滚到第 5 项 -> 满阈值激活模糊
        assertEquals(96f, CouiPageKt.effectiveTopBarGlowOffsetPx(0f, 5, 0, 96f), 0.001f);

        // 首项局部滚动 42px -> 至少提供 42px 模糊过渡
        assertEquals(42f, CouiPageKt.effectiveTopBarGlowOffsetPx(0f, 0, 42, 96f), 0.001f);

        // 手势嵌套滚动已大于列表偏移 -> 取较大值
        assertEquals(128f, CouiPageKt.effectiveTopBarGlowOffsetPx(128f, 0, 42, 96f), 0.001f);

        // NaN 保护
        assertEquals(96f, CouiPageKt.effectiveTopBarGlowOffsetPx(Float.NaN, 2, 0, 96f), 0.001f);
    }

    @Test
    public void coverMorphFrameInterpolatesSmoothlyInBothDirections() {
        // 最小化：抽屉封面 (100, 1500, 192px, 16dp) -> 迷你封面 (1000, 1800, 174px, 29dp)
        CoverMorphFrame startMini = CouiAudioPreviewKt.computeCoverMorphFrame(
                0f, true, 100f, 1500f, 192f, 16f, 1000f, 1800f, 174f, 29f);
        assertEquals(100f, startMini.getX(), 0.01f);
        assertEquals(1500f, startMini.getY(), 0.01f);
        assertEquals(192f, startMini.getSizePx(), 0.01f);
        assertEquals(16f, startMini.getCornerDp(), 0.01f);
        assertEquals(0f, startMini.getRingAlpha(), 0.01f);

        CoverMorphFrame midMini = CouiAudioPreviewKt.computeCoverMorphFrame(
                0.5f, true, 100f, 1500f, 192f, 16f, 1000f, 1800f, 174f, 29f);
        assertEquals(550f, midMini.getX(), 0.01f);
        assertEquals(1650f, midMini.getY(), 0.01f);
        assertEquals(183f, midMini.getSizePx(), 0.01f);
        assertEquals(22.5f, midMini.getCornerDp(), 0.01f);

        CoverMorphFrame endMini = CouiAudioPreviewKt.computeCoverMorphFrame(
                1.2f, true, 100f, 1500f, 192f, 16f, 1000f, 1800f, 174f, 29f);
        assertEquals(1000f, endMini.getX(), 0.01f);
        assertEquals(1800f, endMini.getY(), 0.01f);
        assertEquals(174f, endMini.getSizePx(), 0.01f);
        assertEquals(29f, endMini.getCornerDp(), 0.01f);
        assertEquals(1f, endMini.getRingAlpha(), 0.01f);

        // 展开方向：圆环在前半段迅速淡出
        CoverMorphFrame startExpand = CouiAudioPreviewKt.computeCoverMorphFrame(
                0f, false, 1000f, 1800f, 174f, 29f, 100f, 1500f, 192f, 16f);
        assertEquals(1f, startExpand.getRingAlpha(), 0.01f);
        CoverMorphFrame midExpand = CouiAudioPreviewKt.computeCoverMorphFrame(
                0.5f, false, 1000f, 1800f, 174f, 29f, 100f, 1500f, 192f, 16f);
        assertEquals(0f, midExpand.getRingAlpha(), 0.01f);
    }
}
