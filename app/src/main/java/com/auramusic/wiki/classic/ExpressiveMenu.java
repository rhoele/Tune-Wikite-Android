package com.auramusic.wiki.classic;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Rect;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.os.Build;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.view.animation.OvershootInterpolator;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.PopupWindow;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.google.android.material.card.MaterialCardView;
import com.google.android.material.color.MaterialColors;

import java.util.ArrayList;
import java.util.List;

/**
 * Expressive / COUI 悬浮选择面板。
 *
 * <ul>
 *   <li>紧凑尺寸：14sp 文案、44dp 行高，随点击方向弹性展开；</li>
 *   <li>支持长列表自动滚动与屏幕边界钳制；</li>
 *   <li>COUI 风格下（对标参考 App 图 1）：支持任意方向（上下左右斜向）跟手流体形变、
 *       2D 橡胶微位移、滑选实时高亮预览与欠阻尼弹簧果冻回弹，并在手指位置实时跟随叠加局部高光。</li>
 * </ul>
 */
final class ExpressiveMenu {

    interface OnPick {
        void onPick(int index);
    }

    private static final int MAX_WIDTH_DP = 260;
    private static final int MIN_WIDTH_DP = 140;
    /**
     * 卡片外的透明绘制余量（dp）。
     * 留足 24dp，保证任意方向 2D 流体微位移 + 弹簧回弹过冲绝不被 PopupWindow 裁平。
     */
    private static final int WRAPPER_PADDING_DP = 24;
    /** 复用的轻回弹插值器，避免每次弹菜单重新分配 */
    private static final OvershootInterpolator ENTER_INTERPOLATOR = new OvershootInterpolator(1.6f);

    private ExpressiveMenu() {
    }

    /**
     * 以 {@code anchor} 为基准弹出选择面板。
     */
    static void show(@Nullable View anchor, CharSequence[] items, int checked, OnPick onPick) {
        present(anchor, items, checked, onPick, false);
    }

    /** 没有可用的贴靠控件时居中显示。 */
    static void showCentered(@Nullable View root, CharSequence[] items, int checked,
                             OnPick onPick) {
        present(root, items, checked, onPick, true);
    }

    private static void present(@Nullable View anchor, CharSequence[] items, int checked,
                                OnPick onPick, boolean centered) {
        if (anchor == null || items == null || items.length == 0) {
            return;
        }
        Context context = anchor.getContext();
        float density = context.getResources().getDisplayMetrics().density;
        int checkedIndex = (checked >= 0 && checked < items.length) ? checked : -1;
        boolean coui = AppearanceManager.isCoui(context);

        MaterialCardView card = new MaterialCardView(context);
        card.setRadius(Math.round((coui ? 20f : 18f) * density));
        card.setCardElevation((coui ? 8f : 6f) * density);
        card.setCardBackgroundColor(MaterialColors.getColor(card,
                com.google.android.material.R.attr.colorSurfaceContainerHigh));
        card.setStrokeWidth(0);
        card.setClipToOutline(true);
        card.setClipChildren(true);
        card.setUseCompatPadding(false);
        if (coui) {
            CouiStyleHelper.applyCardChrome(card, context);
        }

        LinearLayout column = new LinearLayout(context);
        column.setOrientation(LinearLayout.VERTICAL);
        int innerPad = Math.round(6f * density);
        column.setPadding(innerPad, innerPad, innerPad, innerPad);
        ScrollView scroller = new ScrollView(context);
        scroller.setVerticalScrollBarEnabled(false);
        scroller.setOverScrollMode(View.OVER_SCROLL_NEVER);
        scroller.addView(column, new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        card.addView(scroller, new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        int rowRadius = Math.round(14f * density);
        int selectedBg = MaterialColors.getColor(card, coui
                ? com.google.android.material.R.attr.colorPrimaryContainer
                : com.google.android.material.R.attr.colorTertiaryContainer);
        int selectedFg = MaterialColors.getColor(card, coui
                ? com.google.android.material.R.attr.colorOnPrimaryContainer
                : com.google.android.material.R.attr.colorOnTertiaryContainer);
        int normalFg = MaterialColors.getColor(card,
                com.google.android.material.R.attr.colorOnSurface);
        int rippleColor = (normalFg & 0x00FFFFFF) | 0x1F000000;
        int hoverBg = (selectedBg & 0x00FFFFFF) | 0x99000000;

        // 透明外圈：为 2D 全向流体微位移与回弹过冲留出完整绘制空间
        int wrapperPad = Math.round(WRAPPER_PADDING_DP * density);
        final List<RowHolder> rows = new ArrayList<>(items.length);

        final PopupWindow[] popupRef = new PopupWindow[1];
        final FrameLayout wrapper = coui
                ? new FluidMenuHost(context, card, scroller, rows, checkedIndex,
                        rowRadius, selectedBg, hoverBg, selectedFg, normalFg, rippleColor,
                        index -> {
                            PopupWindow p = popupRef[0];
                            if (p != null) {
                                p.dismiss();
                            }
                            if (onPick != null) {
                                onPick.onPick(index);
                            }
                        })
                : new FrameLayout(context);
        wrapper.setPadding(wrapperPad, wrapperPad, wrapperPad, wrapperPad);
        wrapper.setClipChildren(false);
        wrapper.setClipToPadding(false);
        wrapper.addView(card, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        final PopupWindow popup = new PopupWindow(wrapper,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT, true);
        popupRef[0] = popup;
        popup.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        popup.setOutsideTouchable(true);
        popup.setFocusable(true);
        popup.setInputMethodMode(PopupWindow.INPUT_METHOD_NOT_NEEDED);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
            popup.setElevation(6f * density);
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            android.transition.Fade exit = new android.transition.Fade();
            exit.setDuration(90L);
            popup.setExitTransition(exit);
        }

        for (int i = 0; i < items.length; i++) {
            final int index = i;
            final boolean selected = i == checkedIndex;

            LinearLayout row = new LinearLayout(context);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(Math.round(10f * density), 0, Math.round(12f * density), 0);
            row.setMinimumHeight(Math.round(44f * density));
            row.setBackground(selected ? pill(selectedBg, rowRadius)
                    : ripple(rowRadius, rippleColor));

            ImageView check = new ImageView(context);
            int icon = Math.round(18f * density);
            LinearLayout.LayoutParams checkLp = new LinearLayout.LayoutParams(icon, icon);
            checkLp.setMarginEnd(Math.round(6f * density));
            check.setImageResource(R.drawable.ic_check);
            check.setImageTintList(ColorStateList.valueOf(selected ? selectedFg : Color.TRANSPARENT));
            check.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            row.addView(check, checkLp);

            TextView label = new TextView(context);
            label.setText(items[i]);
            label.setTextAppearance(com.google.android.material.R.style
                    .TextAppearance_Material3_BodyMedium);
            label.setTextColor(selected ? selectedFg : normalFg);
            if (selected) {
                label.setTypeface(label.getTypeface(), Typeface.BOLD);
            }
            label.setMaxLines(2);
            row.addView(label, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT));

            row.setOnClickListener(v -> {
                HapticsManager.tap(v);
                popup.dismiss();
                if (onPick != null) {
                    onPick.onPick(index);
                }
            });
            LinearLayout.LayoutParams rowLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            if (i > 0) {
                rowLp.topMargin = Math.round(1f * density);
            }
            column.addView(row, rowLp);
            rows.add(new RowHolder(row, check, label));
        }

        column.measure(View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED),
                View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
        int maxCardWidth = Math.min(
                Math.round(MAX_WIDTH_DP * density),
                context.getResources().getDisplayMetrics().widthPixels
                        - Math.round(48f * density));
        Rect visible = new Rect();
        anchor.getWindowVisibleDisplayFrame(visible);
        int margin = Math.round(8f * density);
        int maxCardHeight = Math.max(Math.round(160f * density),
                Math.round((visible.height() - margin * 2 - wrapperPad * 2) * 0.72f));

        final int cardWidth = Math.min(maxCardWidth,
                Math.max(column.getMeasuredWidth() + innerPad * 2,
                        Math.round(MIN_WIDTH_DP * density)));
        if (card.getLayoutParams() instanceof FrameLayout.LayoutParams) {
            FrameLayout.LayoutParams cardLp = (FrameLayout.LayoutParams) card.getLayoutParams();
            cardLp.width = cardWidth;
            cardLp.height = ViewGroup.LayoutParams.WRAP_CONTENT;
            card.setLayoutParams(cardLp);
        }
        wrapper.measure(View.MeasureSpec.makeMeasureSpec(cardWidth + wrapperPad * 2,
                        View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(maxCardHeight + wrapperPad * 2,
                        View.MeasureSpec.AT_MOST));
        final int totalWidth = wrapper.getMeasuredWidth();
        final int totalHeight = Math.min(wrapper.getMeasuredHeight(), maxCardHeight + wrapperPad * 2);
        final int cardHeight = Math.max(1, totalHeight - wrapperPad * 2);
        popup.setWidth(totalWidth);
        popup.setHeight(totalHeight);

        if (!anchor.isAttachedToWindow()) {
            return;
        }

        if (centered) {
            card.setPivotX(cardWidth / 2f);
            card.setPivotY(cardHeight / 2f);
            popup.showAtLocation(anchor, Gravity.CENTER, 0, 0);
            startEnterAnimation(card);
            return;
        }

        int[] location = new int[2];
        anchor.getLocationOnScreen(location);

        float[] touch = Md3ListItemView.lastTouchPoint();
        boolean touchInside = touch != null
                && touch[0] >= location[0] - margin
                && touch[0] <= location[0] + anchor.getWidth() + margin
                && touch[1] >= location[1] - margin
                && touch[1] <= location[1] + anchor.getHeight() + margin;
        int desiredLeft;
        int desiredTop;
        if (touchInside) {
            desiredLeft = Math.round(touch[0]) - margin;
            desiredTop = Math.round(touch[1]) + margin;
        } else {
            desiredLeft = location[0] + anchor.getPaddingLeft();
            desiredTop = location[1] + Math.round(anchor.getHeight() / 2f);
        }
        int rawX = desiredLeft - wrapperPad;
        int rawY = desiredTop - wrapperPad;
        int x = Math.max(visible.left + margin,
                Math.min(rawX, visible.right - totalWidth - margin));
        int y = Math.max(visible.top + margin,
                Math.min(rawY, visible.bottom - totalHeight - margin));
        card.setPivotX(x < rawX ? cardWidth : 0f);
        card.setPivotY(y < rawY ? cardHeight : 0f);

        View root = anchor.getRootView();
        if (root != null) {
            int[] rootLocation = new int[2];
            root.getLocationOnScreen(rootLocation);
            x -= rootLocation[0];
            y -= rootLocation[1];
        }
        popup.showAtLocation(anchor, Gravity.NO_GRAVITY, x, y);
        startEnterAnimation(card);
    }

    /**
     * 现身动画：从点击方向轻微放大并淡入；严格遵循「动效强度」与系统「移除动画」。
     */
    private static void startEnterAnimation(View card) {
        Context context = card.getContext();
        long duration = MotionManager.duration(context, 220);
        if (duration <= 0L || !MotionManager.animationsEnabled(context)) {
            card.setScaleX(1f);
            card.setScaleY(1f);
            card.setAlpha(1f);
            return;
        }
        card.setScaleX(0.88f);
        card.setScaleY(0.88f);
        card.setAlpha(0f);
        card.animate()
                .alpha(1f)
                .scaleX(1f)
                .scaleY(1f)
                .withLayer()
                .setDuration(duration)
                .setInterpolator(ENTER_INTERPOLATOR)
                .start();
    }

    private static Drawable pill(int color, int radius) {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setColor(color);
        drawable.setCornerRadius(radius);
        return drawable;
    }

    /** 未选中行：透明底 + 按胶囊轮廓裁剪的涟漪。 */
    private static Drawable ripple(int radius, int rippleColor) {
        GradientDrawable mask = new GradientDrawable();
        mask.setColor(Color.WHITE);
        mask.setCornerRadius(radius);
        return new RippleDrawable(ColorStateList.valueOf(rippleColor), null, mask);
    }

    private static final class RowHolder {
        final LinearLayout row;
        final ImageView check;
        final TextView label;

        RowHolder(LinearLayout row, ImageView check, TextView label) {
            this.row = row;
            this.check = check;
            this.label = label;
        }
    }

    /**
     * COUI 悬浮菜单全向流体容器（复刻参考 App 图 1 手感）。
     *
     * <p>手指在菜单卡片上向任意方向（上/下/左/右/斜向）滑动时，整张菜单卡片产生
     * 体积守恒的 2D 流体拉伸与橡胶微位移；同时支持在选项间滑动实时高亮预览，松手时
     * 若停在有效选项上则选中并收起，拖出卡片则以物理弹簧果冻回弹归位。
     */
    private static final class FluidMenuHost extends FrameLayout {

        private final View card;
        private final ScrollView scroller;
        private final List<RowHolder> rows;
        private final int checkedIndex;
        private final int rowRadius;
        private final int selectedBg;
        private final int hoverBg;
        private final int selectedFg;
        private final int normalFg;
        private final int rippleColor;
        private final OnPick onPick;

        private final int touchSlop;
        private final float maxOffsetPx;
        private final float[] fluidOut = new float[4];
        private final float[] glowLocal = new float[2];
        private final int[] tmpLoc = new int[2];
        private final CouiTouchGlowDrawable touchGlow;

        private float downRawX;
        private float downRawY;
        private boolean tracking;
        private boolean fluidDragging;
        private int hoveredIndex = -1;

        FluidMenuHost(@NonNull Context context, @NonNull View card, @NonNull ScrollView scroller,
                      @NonNull List<RowHolder> rows, int checkedIndex,
                      int rowRadius, int selectedBg, int hoverBg,
                      int selectedFg, int normalFg, int rippleColor,
                      @NonNull OnPick onPick) {
            super(context);
            this.card = card;
            this.scroller = scroller;
            this.rows = rows;
            this.checkedIndex = checkedIndex;
            this.rowRadius = rowRadius;
            this.selectedBg = selectedBg;
            this.hoverBg = hoverBg;
            this.selectedFg = selectedFg;
            this.normalFg = normalFg;
            this.rippleColor = rippleColor;
            this.onPick = onPick;
            float density = context.getResources().getDisplayMetrics().density;
            this.touchSlop = Math.max(1, ViewConfiguration.get(context).getScaledTouchSlop() / 2);
            this.maxOffsetPx = 12f * density;

            this.touchGlow = new CouiTouchGlowDrawable(context, card);
            this.touchGlow.setCornerRadius(20f * density);
            card.getOverlay().add(touchGlow);
            card.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) ->
                    touchGlow.setBounds(0, 0, Math.max(0, r - l), Math.max(0, b - t)));
        }

        private void syncGlowBounds() {
            if (card.getWidth() > 0 && card.getHeight() > 0) {
                touchGlow.setBounds(0, 0, card.getWidth(), card.getHeight());
            }
        }

        /** 将屏幕坐标换算到卡片自身坐标系，确保形变/缩放期间高光仍紧贴指尖正下方。 */
        private void toCardLocal(float rawX, float rawY, float[] out) {
            card.getLocationOnScreen(tmpLoc);
            float sx = Math.max(0.5f, card.getScaleX());
            float sy = Math.max(0.5f, card.getScaleY());
            out[0] = (rawX - tmpLoc[0]) / sx;
            out[1] = (rawY - tmpLoc[1]) / sy;
        }

        private boolean canScrollVertically() {
            return scroller.canScrollVertically(-1) || scroller.canScrollVertically(1);
        }

        private boolean isInsideCard(float rawX, float rawY) {
            card.getLocationOnScreen(tmpLoc);
            return rawX >= tmpLoc[0] && rawX <= tmpLoc[0] + card.getWidth()
                    && rawY >= tmpLoc[1] && rawY <= tmpLoc[1] + card.getHeight();
        }

        private int hitRowIndex(float rawX, float rawY) {
            if (!isInsideCard(rawX, rawY)) {
                return -1;
            }
            for (int i = 0; i < rows.size(); i++) {
                View r = rows.get(i).row;
                r.getLocationOnScreen(tmpLoc);
                if (rawY >= tmpLoc[1] && rawY <= tmpLoc[1] + r.getHeight()) {
                    return i;
                }
            }
            return -1;
        }

        private void updateHover(int newIndex) {
            if (newIndex == hoveredIndex) {
                return;
            }
            hoveredIndex = newIndex;
            if (newIndex >= 0) {
                HapticsManager.swipe(card);
            }
            int active = hoveredIndex >= 0 ? hoveredIndex : checkedIndex;
            for (int i = 0; i < rows.size(); i++) {
                RowHolder h = rows.get(i);
                boolean isChecked = i == checkedIndex;
                boolean isActive = i == active;
                if (isChecked && (hoveredIndex < 0 || hoveredIndex == checkedIndex)) {
                    h.row.setBackground(pill(selectedBg, rowRadius));
                    h.label.setTextColor(selectedFg);
                    h.label.setTypeface(null, Typeface.BOLD);
                } else if (isActive) {
                    h.row.setBackground(pill(hoverBg, rowRadius));
                    h.label.setTextColor(selectedFg);
                    h.label.setTypeface(null, Typeface.BOLD);
                } else {
                    h.row.setBackground(ripple(rowRadius, rippleColor));
                    h.label.setTextColor(normalFg);
                    h.label.setTypeface(null, isChecked ? Typeface.BOLD : Typeface.NORMAL);
                }
                h.check.setImageTintList(ColorStateList.valueOf(
                        isChecked ? (isActive ? selectedFg : normalFg) : Color.TRANSPARENT));
            }
        }

        @Override
        public boolean onInterceptTouchEvent(MotionEvent event) {
            if (!CouiMotionHelper.enabled(getContext())) {
                return false;
            }
            switch (event.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    downRawX = event.getRawX();
                    downRawY = event.getRawY();
                    tracking = isInsideCard(downRawX, downRawY);
                    fluidDragging = false;
                    hoveredIndex = -1;
                    if (tracking) {
                        // 从卡片中心做流体形变，避免入场时的角落支点影响拖动对称性
                        card.setPivotX(card.getWidth() / 2f);
                        card.setPivotY(card.getHeight() / 2f);
                        CouiMotionHelper.springToFluid(card, 0.986f, 0.986f, 0f, 0f,
                                CouiMotionHelper.STIFFNESS_PRESS, CouiMotionHelper.DAMPING_PRESS);
                        syncGlowBounds();
                        toCardLocal(downRawX, downRawY, glowLocal);
                        touchGlow.onTouchDown(getContext(), glowLocal[0], glowLocal[1]);
                    }
                    break;
                case MotionEvent.ACTION_MOVE:
                    if (!tracking) {
                        break;
                    }
                    float dx = event.getRawX() - downRawX;
                    float dy = event.getRawY() - downRawY;
                    if (!fluidDragging && Math.hypot(dx, dy) > touchSlop) {
                        // 长列表需要竖向滚动时，仅在横向为主或滑到边界时抢占做流体形变
                        if (canScrollVertically() && Math.abs(dy) > Math.abs(dx) * 1.25f) {
                            tracking = false;
                            CouiMotionHelper.resetFluid(card);
                            touchGlow.onTouchUp(getContext());
                            return false;
                        }
                        fluidDragging = true;
                        applyFluid(dx, dy);
                        toCardLocal(event.getRawX(), event.getRawY(), glowLocal);
                        touchGlow.onTouchMove(getContext(), glowLocal[0], glowLocal[1]);
                        updateHover(hitRowIndex(event.getRawX(), event.getRawY()));
                        return true;
                    }
                    toCardLocal(event.getRawX(), event.getRawY(), glowLocal);
                    touchGlow.onTouchMove(getContext(), glowLocal[0], glowLocal[1]);
                    break;
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    if (tracking && !fluidDragging) {
                        tracking = false;
                        CouiMotionHelper.resetFluid(card);
                        touchGlow.onTouchUp(getContext());
                    }
                    break;
                default:
                    break;
            }
            return false;
        }

        @Override
        public boolean onTouchEvent(MotionEvent event) {
            if (!fluidDragging) {
                return super.onTouchEvent(event);
            }
            switch (event.getActionMasked()) {
                case MotionEvent.ACTION_MOVE:
                    float dx = event.getRawX() - downRawX;
                    float dy = event.getRawY() - downRawY;
                    applyFluid(dx, dy);
                    toCardLocal(event.getRawX(), event.getRawY(), glowLocal);
                    touchGlow.onTouchMove(getContext(), glowLocal[0], glowLocal[1]);
                    updateHover(hitRowIndex(event.getRawX(), event.getRawY()));
                    return true;
                case MotionEvent.ACTION_UP:
                    int picked = hitRowIndex(event.getRawX(), event.getRawY());
                    float releaseDx = Math.abs(event.getRawX() - downRawX);
                    fluidDragging = false;
                    tracking = false;
                    touchGlow.onTouchUp(getContext());
                    if (picked >= 0 && releaseDx < card.getWidth() * 0.45f) {
                        HapticsManager.tap(card);
                        onPick.onPick(picked);
                    } else {
                        updateHover(-1);
                        CouiMotionHelper.resetFluid(card);
                    }
                    return true;
                case MotionEvent.ACTION_CANCEL:
                    fluidDragging = false;
                    tracking = false;
                    touchGlow.onTouchUp(getContext());
                    updateHover(-1);
                    CouiMotionHelper.resetFluid(card);
                    return true;
                default:
                    return true;
            }
        }

        private void applyFluid(float dx, float dy) {
            CouiMotionHelper.computeFluidTransform(dx, dy, maxOffsetPx, 0.055f, 0.988f, fluidOut);
            CouiMotionHelper.springToFluid(card,
                    fluidOut[0], fluidOut[1], fluidOut[2], fluidOut[3],
                    CouiMotionHelper.STIFFNESS_FLUID_TRACK,
                    CouiMotionHelper.DAMPING_FLUID_TRACK);
        }

        @Override
        protected void onDetachedFromWindow() {
            super.onDetachedFromWindow();
            touchGlow.resetImmediate();
            card.getOverlay().remove(touchGlow);
            CouiMotionHelper.cancelSprings(card);
            card.setScaleX(1f);
            card.setScaleY(1f);
            card.setTranslationX(0f);
            card.setTranslationY(0f);
        }
    }
}
