package com.auramusic.wiki.classic;

import android.content.Context;
import android.util.AttributeSet;
import android.widget.LinearLayout;

/**
 * 响应式内容最大宽度容器（Classic 端通用基座）。
 *
 * <p>基于共享 {@link WindowLayoutMetrics} 在每次 {@link #onMeasure} 中动态按可用宽度收敛：
 * <ul>
 *   <li>手机竖屏（{@code < 600dp}）：测量规格原样透传，对已有手机竖屏布局零影响；</li>
 *   <li>中等窗口 / 平板竖屏（{@code 600–839dp}）：收敛至 720dp（网格模式 960dp / 640dp）；</li>
 *   <li>平板横屏 / 宽屏手机横屏（{@code >= 840dp}）：收敛至 840dp（网格模式 960dp）。</li>
 * </ul>
 */
public class MaxWidthLinearLayout extends LinearLayout {

    private boolean gridMode = false;
    private int customMaxWidthDp = 0;

    public MaxWidthLinearLayout(Context context) {
        this(context, null);
    }

    public MaxWidthLinearLayout(Context context, AttributeSet attrs) {
        this(context, attrs, 0);
    }

    public MaxWidthLinearLayout(Context context, AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
    }

    public void setGridMode(boolean gridMode) {
        if (this.gridMode != gridMode) {
            this.gridMode = gridMode;
            requestLayout();
        }
    }

    public void setCustomMaxWidthDp(int maxWidthDp) {
        int safe = Math.max(0, maxWidthDp);
        if (this.customMaxWidthDp != safe) {
            this.customMaxWidthDp = safe;
            requestLayout();
        }
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        int mode = MeasureSpec.getMode(widthMeasureSpec);
        int size = MeasureSpec.getSize(widthMeasureSpec);
        if (mode != MeasureSpec.UNSPECIFIED && size > 0) {
            float density = getResources().getDisplayMetrics().density;
            int availDp = Math.round(size / Math.max(1f, density));
            int limitDp = customMaxWidthDp > 0
                    ? customMaxWidthDp
                    : (gridMode
                            ? WindowLayoutMetrics.gridMaxWidthDp(availDp)
                            : WindowLayoutMetrics.contentMaxWidthDp(availDp));
            if (limitDp > 0) {
                int maxPx = Math.round(limitDp * density);
                if (size > maxPx) {
                    widthMeasureSpec = MeasureSpec.makeMeasureSpec(maxPx, MeasureSpec.EXACTLY);
                }
            }
        }
        super.onMeasure(widthMeasureSpec, heightMeasureSpec);
    }
}