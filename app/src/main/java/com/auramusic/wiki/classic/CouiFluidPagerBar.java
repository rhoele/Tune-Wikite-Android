package com.auramusic.wiki.classic;

import android.content.Context;
import android.util.AttributeSet;
import android.view.MotionEvent;
import android.view.ViewConfiguration;
import android.widget.LinearLayout;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/**
 * 贡献页页面选择器容器。
 *
 * <p>子按钮需要保留自身点击，因此按下阶段不拦截；一旦手指位移超过阈值，父容器抢占事件，
 * 交由外部驱动合并胶囊的 2D 流体形变与手指位置跟随高光，松手时再交还按键点击语义。
 */
public final class CouiFluidPagerBar extends LinearLayout {

    /** 全向跟手手势回调（坐标均相对本容器）。 */
    public interface OnFluidGesture {
        /** 手指按下：锚定初始高光位置。 */
        void onFluidPress(float localX, float localY);

        /** 手指移动：实时更新跟随高光；{@code dragging} 为真时才驱动流体形变。 */
        void onFluidMove(float localX, float localY, float dx, float dy, boolean dragging);

        /** 手指抬起 / 取消：高光淡出、形变回弹。 */
        void onFluidRelease();
    }

    private final int touchSlop;
    @Nullable
    private OnFluidGesture gesture;

    private float downRawX;
    private float downRawY;
    private boolean pressed;
    private boolean dragging;

    public CouiFluidPagerBar(@NonNull Context context) {
        this(context, null);
    }

    public CouiFluidPagerBar(@NonNull Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        touchSlop = ViewConfiguration.get(context).getScaledTouchSlop();
    }

    public void setOnFluidGesture(@Nullable OnFluidGesture listener) {
        this.gesture = listener;
    }

    @Override
    public boolean onInterceptTouchEvent(MotionEvent event) {
        if (gesture == null) {
            return false;
        }
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                downRawX = event.getRawX();
                downRawY = event.getRawY();
                pressed = true;
                dragging = false;
                gesture.onFluidPress(event.getX(), event.getY());
                return false;
            case MotionEvent.ACTION_MOVE: {
                if (!pressed) {
                    return false;
                }
                float dx = event.getRawX() - downRawX;
                float dy = event.getRawY() - downRawY;
                if (!dragging && Math.hypot(dx, dy) > touchSlop) {
                    dragging = true;
                }
                gesture.onFluidMove(event.getX(), event.getY(), dx, dy, dragging);
                return dragging;
            }
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                if (pressed) {
                    pressed = false;
                    dragging = false;
                    gesture.onFluidRelease();
                }
                return false;
            default:
                return false;
        }
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        if (gesture == null) {
            return super.onTouchEvent(event);
        }
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_MOVE: {
                float dx = event.getRawX() - downRawX;
                float dy = event.getRawY() - downRawY;
                gesture.onFluidMove(event.getX(), event.getY(), dx, dy, dragging);
                return true;
            }
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                pressed = false;
                dragging = false;
                gesture.onFluidRelease();
                return true;
            default:
                return true;
        }
    }

    @Override
    protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        if (pressed) {
            pressed = false;
            dragging = false;
            if (gesture != null) {
                gesture.onFluidRelease();
            }
        }
    }
}
