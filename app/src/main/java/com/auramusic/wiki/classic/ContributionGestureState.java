package com.auramusic.wiki.classic;

/**
 * 贡献卡片的手势判定状态机（纯 Java，无 Android 依赖，便于单元测试）。
 *
 * <p>要解决的是同一张卡片上五种操作的冲突：
 * <ul>
 *   <li>单击与双击互斥：按下抬起后先进入「待定单击」，超时未出现第二击才提交单击；</li>
 *   <li>长按优先于单击：长按触发后抬手不再提交单击；</li>
 *   <li>水平滑动优先于点击：横向位移超过阈值即判为滑动，不再产生点击；</li>
 *   <li>纵向位移交给父容器（列表滚动），本状态机只发一次 {@link Event#VERTICAL_SCROLL}
 *       并停止跟踪；</li>
 *   <li>取消（父容器拦截 / 事件被回收）时清理全部中间状态。</li>
 * </ul>
 *
 * <p>状态机的输入是原始坐标与时间戳，输出是一次性的 {@link Event}。调用方负责：
 * 按下后按 {@code longPressMs} 调度长按检查、抬起后按 {@code doubleTapMs} 调度单击提交。
 * 这样可以完全离线测试时序，不需要真实触摸事件。
 */
public final class ContributionGestureState {

    /** 判定结果；{@link #NONE} 表示继续跟踪、不产生动作。 */
    public enum Event {
        NONE,
        /** 已抬手，等待双击窗口结束；调用方应安排一次单击提交 */
        TAP_PENDING,
        /** 超过双击窗口仍无第二击，提交单击 */
        TAP,
        DOUBLE_TAP,
        LONG_PRESS,
        SWIPE_LEFT,
        SWIPE_RIGHT,
        /** 纵向位移，交给列表滚动 */
        VERTICAL_SCROLL,
        CANCELLED
    }

    private enum State {
        IDLE, DOWN, PENDING_TAP, SWIPED, LONG_PRESSED, CONSUMED
    }

    private final int touchSlop;
    private final long longPressMs;
    private final long doubleTapMs;

    private State state = State.IDLE;
    private float downX;
    private float downY;
    private long downAt;
    private long lastUpAt;
    private boolean moved;
    /** 双击手势在第二次按下时已消费；抬手不得再产生单击 */
    private boolean suppressUp;
    private String direction = "";

    public ContributionGestureState(int touchSlop, long longPressMs, long doubleTapMs) {
        this.touchSlop = Math.max(1, touchSlop);
        this.longPressMs = Math.max(1L, longPressMs);
        this.doubleTapMs = Math.max(1L, doubleTapMs);
    }

    public void reset() {
        state = State.IDLE;
        moved = false;
        suppressUp = false;
        direction = "";
    }

    /** 是否处于「等待双击窗口结束」的状态。 */
    public boolean awaitingTapCommit() {
        return state == State.PENDING_TAP;
    }

    /** 已进入滑动 / 长按 / 双击等终态，本次手势不应再响应其它动作。 */
    public boolean isConsumed() {
        return state == State.SWIPED || state == State.LONG_PRESSED || state == State.CONSUMED;
    }

    public Event onDown(float x, float y, long now) {
        if (state == State.PENDING_TAP) {
            // 双击窗口内再次按下：判定为双击，并抑制后续抬手产生的单击
            if (now - lastUpAt <= doubleTapMs) {
                state = State.CONSUMED;
                suppressUp = true;
                lastUpAt = now;
                return Event.DOUBLE_TAP;
            }
            // 已经超出双击窗口：旧的待定单击作废（调用方应已按超时提交），按新按下处理
        }
        state = State.DOWN;
        downX = x;
        downY = y;
        downAt = now;
        moved = false;
        suppressUp = false;
        direction = "";
        return Event.NONE;
    }

    public Event onMove(float x, float y, long now) {
        if (state != State.DOWN) {
            return Event.NONE;
        }
        float dx = x - downX;
        float dy = y - downY;
        float absX = Math.abs(dx);
        float absY = Math.abs(dy);

        if ("horizontal".equals(direction)) {
            return Event.NONE;
        }
        if ("vertical".equals(direction)) {
            return Event.NONE;
        }
        if (absX <= touchSlop && absY <= touchSlop) {
            return Event.NONE;
        }
        moved = true;
        if (absX > absY) {
            direction = "horizontal";
            state = State.SWIPED;
            return dx < 0 ? Event.SWIPE_LEFT : Event.SWIPE_RIGHT;
        }
        direction = "vertical";
        state = State.IDLE;
        return Event.VERTICAL_SCROLL;
    }

    /** 由按下时安排的延时任务调用；移动过或已结束则返回 {@link Event#NONE}。 */
    public Event checkLongPress(long now) {
        if (state != State.DOWN || moved) {
            return Event.NONE;
        }
        if (now - downAt < longPressMs) {
            return Event.NONE;
        }
        state = State.LONG_PRESSED;
        return Event.LONG_PRESS;
    }

    public Event onUp(float x, float y, long now) {
        lastUpAt = now;
        if (suppressUp) {
            reset();
            return Event.NONE;
        }
        if (state == State.SWIPED || state == State.LONG_PRESSED || state == State.CONSUMED) {
            reset();
            return Event.NONE;
        }
        if (state == State.PENDING_TAP) {
            // 理论上不会出现：待定期间的新一次按下已被判为双击
            reset();
            return Event.NONE;
        }
        if (state != State.DOWN) {
            return Event.NONE;
        }
        float dx = x - downX;
        float dy = y - downY;
        if (Math.abs(dx) > touchSlop || Math.abs(dy) > touchSlop) {
            reset();
            return Event.NONE;
        }
        state = State.PENDING_TAP;
        return Event.TAP_PENDING;
    }

    public Event commitPendingTap(long now) {
        if (state != State.PENDING_TAP) {
            return Event.NONE;
        }
        // 双击窗口内不允许提交单击，避免「单击抢先、双击再来一次」的双触发
        if (now - lastUpAt < doubleTapMs) {
            return Event.NONE;
        }
        reset();
        return Event.TAP;
    }

    public Event onCancel() {
        boolean tracking = state == State.DOWN || state == State.PENDING_TAP
                || state == State.SWIPED || state == State.LONG_PRESSED;
        if (state == State.PENDING_TAP) {
            // 取消时待定单击仍然提交：用户已经完成了一次点击（例如列表在点击后开始滚动）
            reset();
            return Event.TAP;
        }
        reset();
        return tracking ? Event.CANCELLED : Event.NONE;
    }

    public boolean isDoubleTapWindowOpen(long now) {
        return state == State.CONSUMED && suppressUp && now - lastUpAt <= doubleTapMs;
    }
}
