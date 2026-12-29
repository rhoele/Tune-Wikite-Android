package com.auramusic.wiki.classic;

import android.app.Activity;
import android.content.Context;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;

import android.view.WindowManager;

import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.core.widget.NestedScrollView;

import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.google.android.material.color.MaterialColors;

/**
 * 底部抽屉的公共外观：拖杆与「按内容取高」的滚动区。
 *
 * <p>各抽屉此前各写一份顶部内边距与固定百分比高度，导致有的抽屉没有拖杆、
 * 有的短列表下方留一大片空白。这里统一成两条规则：
 * <ul>
 *   <li>顶部固定一根 32×4dp 拖杆，暗示可拖动下滑关闭；</li>
 *   <li>滚动区高度 = 内容高度，上限为屏幕的一定比例，不再写死像素。</li>
 * </ul>
 */
final class SheetChrome {

    private SheetChrome() {
    }

    /** 在抽屉根布局顶部加一根居中拖杆（含上下留白）。 */
    static void addDragHandle(Context context, LinearLayout root) {
        if (context == null || root == null) {
            return;
        }
        FrameLayout holder = new FrameLayout(context);
        root.addView(holder, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        View handle = new View(context);
        GradientDrawable shape = new GradientDrawable();
        shape.setShape(GradientDrawable.RECTANGLE);
        shape.setCornerRadius(dp(context, 2));
        shape.setColor(MaterialColors.getColor(root,
                com.google.android.material.R.attr.colorOutlineVariant));
        handle.setBackground(shape);
        handle.setContentDescription(context.getString(R.string.audio_inset_handle));
        // COUI 下由 CouiMotionHelper 找到这根拖杆做跟手拉伸
        handle.setTag(R.id.tag_sheet_handle, Boolean.TRUE);

        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(
                dp(context, 32), dp(context, 4), Gravity.CENTER_HORIZONTAL);
        lp.topMargin = dp(context, 8);
        lp.bottomMargin = dp(context, 12);
        holder.addView(handle, lp);
    }

    /**
     * 按内容高度设置滚动区，上限为屏幕的 {@code maxFraction}。
     *
     * <p>列表短（例如只有一条评论、一首歌）时抽屉自动收缩，不留空白；
     * 列表长时封顶并在内部滚动。内容异步渲染后需要再调用一次。
     */
    /**
     * 为 BottomSheetDialog 施加统一的宽屏/横屏最大宽度约束（600–640dp 居中，手机竖屏零改动）。
     */
    static void applyResponsiveWidth(BottomSheetDialog dialog) {
        if (dialog == null) {
            return;
        }
        Context context = dialog.getContext();
        int widthDp = WindowLayoutMetrics.screenWidthDp(context);
        int maxWidthDp = WindowLayoutMetrics.sheetMaxWidthDp(widthDp);
        if (maxWidthDp > 0) {
            dialog.getBehavior().setMaxWidth(dp(context, maxWidthDp));
        }
    }

    /** 启用窗口级键盘避让，防止与手写 IME padding 叠加产生大段空白。 */
    static void configureImeResize(BottomSheetDialog dialog) {
        if (dialog != null && dialog.getWindow() != null) {
            dialog.getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        }
    }

    /** 统一底部导航栏安全区；键盘弹出时收紧至 imeBottomDp，杜绝键盘上方多余空白。 */
    static void applyBottomInset(View root, int minBottomDp) {
        applyBottomInset(root, minBottomDp, 8);
    }

    static void applyBottomInset(View root, int minBottomDp, int imeBottomDp) {
        if (root == null) {
            return;
        }
        final int minPx = dp(root.getContext(), minBottomDp);
        final int imePadPx = dp(root.getContext(), imeBottomDp);
        ViewCompat.setOnApplyWindowInsetsListener(root, (v, insets) -> {
            int nav = insets.getInsets(WindowInsetsCompat.Type.navigationBars()).bottom;
            int ime = insets.getInsets(WindowInsetsCompat.Type.ime()).bottom;
            int targetBottom = ime > 0 ? imePadPx : Math.max(minPx, nav);
            if (v.getPaddingBottom() != targetBottom) {
                v.setPadding(v.getPaddingLeft(), v.getPaddingTop(), v.getPaddingRight(), targetBottom);
            }
            return insets;
        });
        ViewCompat.requestApplyInsets(root);
    }

    static void fitScrollHeight(Activity activity, NestedScrollView scroll,
                                View content, float maxFraction, int minDp) {
        if (activity == null || scroll == null || content == null) {
            return;
        }
        content.post(() -> {
            if (activity.isFinishing() || activity.isDestroyed()) {
                return;
            }
            int screenH = activity.getResources().getDisplayMetrics().heightPixels;
            int max = (int) (screenH * maxFraction);
            int measured = measureContentHeight(scroll, content);
            int height = Math.min(max, Math.max(dp(activity, minDp), measured));
            ViewGroup.LayoutParams lp = scroll.getLayoutParams();
            if (lp != null && lp.height != height) {
                lp.height = height;
                scroll.setLayoutParams(lp);
            }
        });
    }

    /**
     * 按「剩余空间」决定滚动区高度。
     *
     * <p>{@link #fitScrollHeight} 只看内容与屏幕比例，遇到「头部 + 列表 + 底部按钮」的
     * 长内容时，列表会把底部按钮顶出抽屉，表现为按钮被垂直截断。这里先扣掉同一容器里
     * 其它可见子视图、它们的外边距以及容器自身的上下内边距，再用剩余高度封顶，
     * 保证固定在底部的按钮始终完整可见。
     */
    static void fitScrollHeightReserving(Activity activity, ViewGroup root,
                                         NestedScrollView scroll, View content,
                                         float maxFraction, int minDp) {
        if (activity == null || root == null || scroll == null || content == null) {
            return;
        }
        content.post(() -> {
            if (activity.isFinishing() || activity.isDestroyed()) {
                return;
            }
            int screenH = activity.getResources().getDisplayMetrics().heightPixels;
            // 抽屉窗口从状态栏下沿开始：先扣掉顶部系统栏，否则算出来的高度会超屏，
            // 表现为列表最后一行或底部按钮贴着屏幕边缘被裁掉
            int topInset = 0;
            int imeInset = 0;
            View decor = root.getRootView();
            if (decor != null) {
                WindowInsetsCompat wi = ViewCompat.getRootWindowInsets(decor);
                if (wi != null) {
                    topInset = wi.getInsets(WindowInsetsCompat.Type.systemBars()).top;
                    imeInset = wi.getInsets(WindowInsetsCompat.Type.ime()).bottom;
                }
            }
            int usableScreenH = Math.max(dp(activity, 200), screenH - imeInset);
            float responsiveFrac = Math.min(maxFraction,
                    WindowLayoutMetrics.sheetMaxHeightFraction(WindowLayoutMetrics.screenHeightDp(activity)));
            int maxTotal = (int) (usableScreenH * responsiveFrac) - topInset - dp(activity, 8);
            int reserved = root.getPaddingTop() + root.getPaddingBottom();
            for (int i = 0; i < root.getChildCount(); i++) {
                View child = root.getChildAt(i);
                if (child == scroll || child.getVisibility() == View.GONE) {
                    continue;
                }
                reserved += child.getHeight();
                ViewGroup.LayoutParams lp = child.getLayoutParams();
                if (lp instanceof ViewGroup.MarginLayoutParams) {
                    ViewGroup.MarginLayoutParams mlp = (ViewGroup.MarginLayoutParams) lp;
                    reserved += mlp.topMargin + mlp.bottomMargin;
                }
            }
            int rawAvailable = Math.max(0, maxTotal - reserved);
            int safeMin = Math.min(dp(activity, minDp), rawAvailable);
            int measured = measureContentHeight(scroll, content);
            int height = Math.min(rawAvailable, Math.max(safeMin, measured));
            ViewGroup.LayoutParams lp = scroll.getLayoutParams();
            if (lp != null && lp.height != height) {
                lp.height = height;
                scroll.setLayoutParams(lp);
            }
        });
    }

    /**
     * 生成一个圆角纯色背景（颜色取主题属性，深浅色自动切换）。
     *
     * @param token     用于解析主题色的任意视图（通常是被设置背景的父容器）
     * @param colorAttr 语义色属性，如 {@code colorSurfaceContainerLow}
     * @param radiusDp  圆角半径（dp）
     */
    static GradientDrawable rounded(View token, int colorAttr, int radiusDp) {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setShape(GradientDrawable.RECTANGLE);
        drawable.setCornerRadius(dp(token.getContext(), radiusDp));
        drawable.setColor(MaterialColors.getColor(token, colorAttr));
        return drawable;
    }

    private static int measureContentHeight(View scroll, View content) {
        int width = scroll.getWidth() > 0 ? scroll.getWidth() : content.getWidth();
        if (width > 0) {
            content.measure(
                    View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
            int m = content.getMeasuredHeight();
            if (m > 0) {
                return m;
            }
        }
        return content.getHeight();
    }

    private static int dp(Context context, int value) {
        return Math.round(value * context.getResources().getDisplayMetrics().density);
    }
}
