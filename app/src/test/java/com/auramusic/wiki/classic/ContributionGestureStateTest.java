package com.auramusic.wiki.classic;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/**
 * 手势状态机契约：单击 / 双击互斥、长按抑制单击、横滑与纵向滚动分流、取消清理。
 */
public class ContributionGestureStateTest {

    private static final int SLOP = 20;
    private static final long LONG_PRESS = 400L;
    private static final long DOUBLE_TAP = 300L;

    private ContributionGestureState state() {
        return new ContributionGestureState(SLOP, LONG_PRESS, DOUBLE_TAP);
    }

    @Test
    public void singleTapCommitsAfterDoubleTapWindow() {
        ContributionGestureState s = state();
        assertEquals(ContributionGestureState.Event.NONE, s.onDown(100, 100, 0));
        assertEquals(ContributionGestureState.Event.TAP_PENDING, s.onUp(101, 100, 80));
        assertEquals(ContributionGestureState.Event.NONE, s.commitPendingTap(200));
        assertEquals(ContributionGestureState.Event.TAP, s.commitPendingTap(400));
    }

    @Test
    public void doubleTapDoesNotAlsoFireSingleTap() {
        ContributionGestureState s = state();
        s.onDown(100, 100, 0);
        assertEquals(ContributionGestureState.Event.TAP_PENDING, s.onUp(100, 100, 60));
        assertEquals(ContributionGestureState.Event.DOUBLE_TAP, s.onDown(102, 101, 200));
        assertEquals(ContributionGestureState.Event.NONE, s.onUp(102, 101, 260));
        assertEquals(ContributionGestureState.Event.NONE, s.commitPendingTap(1200));
    }

    @Test
    public void longPressSuppressesTap() {
        ContributionGestureState s = state();
        s.onDown(100, 100, 0);
        assertEquals(ContributionGestureState.Event.NONE, s.checkLongPress(300));
        assertEquals(ContributionGestureState.Event.LONG_PRESS, s.checkLongPress(420));
        assertEquals(ContributionGestureState.Event.NONE, s.onUp(100, 100, 500));
    }

    @Test
    public void longPressRequiresStillFinger() {
        ContributionGestureState s = state();
        s.onDown(100, 100, 0);
        s.onMove(100, 260, 100);
        assertEquals(ContributionGestureState.Event.NONE, s.checkLongPress(900));
    }

    @Test
    public void horizontalSwipeWinsOverTap() {
        ContributionGestureState s = state();
        s.onDown(300, 100, 0);
        assertEquals(ContributionGestureState.Event.NONE, s.onMove(280, 102, 10));
        assertEquals(ContributionGestureState.Event.SWIPE_LEFT, s.onMove(250, 104, 20));
        assertEquals(ContributionGestureState.Event.NONE, s.onUp(200, 104, 40));
        assertEquals(ContributionGestureState.Event.NONE, s.commitPendingTap(1000));
    }

    @Test
    public void rightSwipeDetected() {
        ContributionGestureState s = state();
        s.onDown(100, 100, 0);
        assertEquals(ContributionGestureState.Event.SWIPE_RIGHT, s.onMove(140, 102, 20));
    }

    @Test
    public void verticalMoveYieldsScrollOnceAndStopsTracking() {
        ContributionGestureState s = state();
        s.onDown(100, 100, 0);
        assertEquals(ContributionGestureState.Event.VERTICAL_SCROLL, s.onMove(102, 160, 30));
        assertEquals(ContributionGestureState.Event.NONE, s.onMove(104, 260, 40));
        assertEquals(ContributionGestureState.Event.NONE, s.onUp(104, 260, 60));
    }

    @Test
    public void doubleTapWindowClosesAfterTimeout() {
        ContributionGestureState s = state();
        s.onDown(100, 100, 0);
        s.onUp(100, 100, 50);
        // 超过双击窗口后再次按下，应作为新的点击，而不是双击
        assertEquals(ContributionGestureState.Event.NONE, s.onDown(100, 100, 800));
        assertEquals(ContributionGestureState.Event.TAP_PENDING, s.onUp(100, 100, 850));
        assertEquals(ContributionGestureState.Event.TAP, s.commitPendingTap(1300));
    }

    @Test
    public void cancelDuringPendingTapStillCommitsTap() {
        ContributionGestureState s = state();
        s.onDown(100, 100, 0);
        s.onUp(100, 100, 50);
        assertEquals(ContributionGestureState.Event.TAP, s.onCancel());
        assertEquals(ContributionGestureState.Event.NONE, s.onCancel());
    }

    @Test
    public void cancelDuringSwipeCleansState() {
        ContributionGestureState s = state();
        s.onDown(300, 100, 0);
        s.onMove(200, 100, 20);
        assertEquals(ContributionGestureState.Event.CANCELLED, s.onCancel());
        assertFalse(s.isConsumed());
        assertEquals(ContributionGestureState.Event.NONE, s.onUp(200, 100, 30));
    }

    @Test
    public void smallJitterKeepsTap() {
        ContributionGestureState s = state();
        s.onDown(100, 100, 0);
        s.onMove(108, 104, 10);
        assertEquals(ContributionGestureState.Event.TAP_PENDING, s.onUp(108, 104, 60));
    }

    @Test
    public void resetClearsPendingTap() {
        ContributionGestureState s = state();
        s.onDown(100, 100, 0);
        s.onUp(100, 100, 50);
        assertTrue(s.awaitingTapCommit());
        s.reset();
        assertFalse(s.awaitingTapCommit());
        assertEquals(ContributionGestureState.Event.NONE, s.commitPendingTap(1000));
    }
}
