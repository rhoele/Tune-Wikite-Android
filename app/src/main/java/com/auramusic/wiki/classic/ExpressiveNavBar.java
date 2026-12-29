package com.auramusic.wiki.classic;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Canvas;
import android.graphics.Typeface;
import android.text.TextUtils;
import android.util.AttributeSet;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.view.ViewParent;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.DrawableRes;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;
import androidx.core.view.AccessibilityDelegateCompat;
import androidx.core.view.ViewCompat;
import androidx.core.view.accessibility.AccessibilityNodeInfoCompat;
import androidx.core.widget.ImageViewCompat;
import androidx.core.widget.TextViewCompat;

import com.google.android.material.color.MaterialColors;
import com.google.android.material.shape.MaterialShapeDrawable;

import java.util.ArrayList;
import java.util.List;

/**
 * M3 Expressive / COUI 底部导航栏。
 *
 * <ul>
 *   <li><b>原版（Expressive）</b>：保留完整选中胶囊底板、横向拖拽吸附与双态描边/填充图标；</li>
 *   <li><b>COUI 风格</b>：彻底隐藏选中项背景椭圆，静态保持纯净高对比实心图标（无全局静态光晕）；
 *       手指按压或向任意方向拖动时，在手指当前位置亮起并实时跟随的动态高光，配合 2D 流体形变、
 *       橡胶微位移与物理弹簧果冻回弹，松手高光淡出归零。</li>
 * </ul>
 */
public class ExpressiveNavBar extends ViewGroup {

    /** 选中回调；返回 true 表示事件已消费。 */
    public interface OnItemSelectedListener {
        boolean onItemSelected(int itemId);
    }
    public interface OnItemReselectedListener {
        void onItemReselected(int itemId);
    }

    /** 单个标签的声明：id（沿用菜单 id）+ 描边图标 + 填充图标 + 文案。 */
    public static final class Item {
        final int id;
        @DrawableRes
        final int iconOutline;
        @DrawableRes
        final int iconFilled;
        @StringRes
        final int label;

        public Item(int id, @DrawableRes int iconOutline,
                    @DrawableRes int iconFilled, @StringRes int label) {
            this.id = id;
            this.iconOutline = iconOutline;
            this.iconFilled = iconFilled;
            this.label = label;
        }
    }

    private final List<Item> items = new ArrayList<>();
    private final List<ItemView> itemViews = new ArrayList<>();

    /** 原版选中底板（COUI 模式下完全隐藏，不显示背景椭圆） */
    private final View indicator;

    private final int insetH;
    private final int insetV;
    private final int iconSize;
    private final int labelGap;
    private final int touchSlop;
    /**
     * 跟手位移上限（横向 / 纵向分开）。
     *
     * <p>底栏是「宽而矮」的一条，纵向位移过大就会整体漂移、并顶到覆盖层可视边界，
     * 因此纵向只保留很小的橡胶位移，把主要观感交给拉伸压缩（形变）。
     */
    private final float maxFluidOffsetX;
    private final float maxFluidOffsetY;
    /** 流体拉伸比例：位移主要转化为形变，而不是整体平移 */
    private static final float FLUID_STRETCH = 0.088f;
    /** 拖动基准缩放：轻微内收，松手弹簧回弹 */
    private static final float FLUID_BASE_SCALE = 0.986f;

    private final int activeTint;
    private final int inactiveTint;

    private OnItemSelectedListener listener;
    private OnItemReselectedListener reselectListener;
    private int selectedIndex = -1;
    /** 拖动过程中的临时选中项（>=0 时优先于 selectedIndex 显示） */
    private int previewIndex = -1;

    /** COUI：隐藏背景椭圆，启用跟手位置高光 + 全向 2D 流体形变 */
    private final boolean coui;
    @Nullable
    private final CouiTouchGlowDrawable touchGlow;

    /** 默认参与形变的视图：外层胶囊卡片（存在时）或底栏自身 */
    private View deformSurface;
    /** 合并态（如贡献页页面选择器展开时）外部指定的整体形变表面（overlayContent） */
    @Nullable
    private View deformSurfaceOverride;
    /** 联动同步形变的外部背景层（例如开启玻璃模式时的 BackdropBlurView） */
    @Nullable
    private View externalDeformTarget;
    private boolean vertical;
    /** 当前是否处于 COUI 按压形变中 */
    private boolean pressDeformed;

    private final float[] fluidOut = new float[4];
    private float downX;
    private float downY;
    private float downRawX;
    private float downRawY;
    private boolean dragging;

    public ExpressiveNavBar(Context context) {
        this(context, null);
    }

    public ExpressiveNavBar(Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        float density = getResources().getDisplayMetrics().density;
        insetH = Math.round(6f * density);
        insetV = Math.round(4f * density);
        iconSize = Math.round(24f * density);
        labelGap = Math.round(2f * density);
        touchSlop = ViewConfiguration.get(context).getScaledTouchSlop();
        maxFluidOffsetX = 5f * density;
        maxFluidOffsetY = 2.5f * density;

        boolean coui = AppearanceManager.isCoui(context);
        this.coui = coui;
        boolean nightMode = CouiTouchGlowDrawable.isNight(context);
        int primaryColor = MaterialColors.getColor(this, androidx.appcompat.R.attr.colorPrimary);

        // COUI 选中态：深色高对比亮白、浅色鲜明主色；原版保持 secondaryContainer 胶囊语义
        activeTint = coui
                ? (nightMode
                        ? MaterialColors.getColor(this,
                                com.google.android.material.R.attr.colorOnSurface)
                        : primaryColor)
                : MaterialColors.getColor(this,
                        com.google.android.material.R.attr.colorOnSecondaryContainer);
        inactiveTint = MaterialColors.getColor(this,
                com.google.android.material.R.attr.colorOnSurfaceVariant);
        int pillColor = MaterialColors.getColor(this,
                com.google.android.material.R.attr.colorSecondaryContainer);

        indicator = new View(context);
        MaterialShapeDrawable background = new MaterialShapeDrawable();
        background.setFillColor(ColorStateList.valueOf(pillColor));
        indicator.setBackground(background);
        indicator.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        addView(indicator);
        // COUI 彻底隐藏选中项背景椭圆
        if (coui) {
            indicator.setVisibility(GONE);
            touchGlow = new CouiTouchGlowDrawable(context, this);
            touchGlow.setCallback(this);
        } else {
            touchGlow = null;
        }

        setClipChildren(true);
        setClipToPadding(false);
    }

    @Override
    protected boolean verifyDrawable(@NonNull android.graphics.drawable.Drawable who) {
        return who == touchGlow || super.verifyDrawable(who);
    }

    /** 绑定与底栏同步缩放/位移的外部背景层（例如毛玻璃层），消除前景与玻璃脱节。 */
    public void setExternalDeformTarget(@Nullable View target) {
        this.externalDeformTarget = target;
    }

    /**
     * 指定合并态的整体形变表面（例如贡献页展开页面选择器时传入 {@code overlayContent}），
     * 让底栏与页面选择器作为一块完整液态胶囊同步做 2D 流体形变与回弹。
     */
    public void setDeformSurfaceOverride(@Nullable View surface) {
        if (this.deformSurfaceOverride == surface) {
            return;
        }
        View old = activeDeformSurface();
        if (old != null) {
            CouiMotionHelper.cancelSprings(old);
            old.setScaleX(1f);
            old.setScaleY(1f);
            old.setTranslationX(0f);
            old.setTranslationY(0f);
        }
        this.deformSurfaceOverride = surface;
    }

    /** 供外部合并控件（页面选择器）复用同一套 2D 全向流体驱动。 */
    public void applyExternalFluid(float dx, float dy) {
        if (!couiMotionEnabled()) {
            return;
        }
        CouiMotionHelper.computeFluidTransform(dx, dy,
                maxFluidOffsetX, maxFluidOffsetY, FLUID_STRETCH, FLUID_BASE_SCALE, fluidOut);
        springShellFluid(fluidOut[0], fluidOut[1], fluidOut[2], fluidOut[3],
                CouiMotionHelper.STIFFNESS_FLUID_TRACK,
                CouiMotionHelper.DAMPING_FLUID_TRACK);
    }

    /** 供外部合并控件（页面选择器）触发松手 4 轴物理弹簧回弹。 */
    public void resetExternalFluid() {
        if (!coui) {
            return;
        }
        springShellFluid(1f, 1f, 0f, 0f,
                CouiMotionHelper.STIFFNESS_FLUID_RELEASE,
                CouiMotionHelper.DAMPING_FLUID_RELEASE);
    }

    // ------------------------------------------------------------------
    // 对外 API
    // ------------------------------------------------------------------

    public void setVertical(boolean vertical) {
        if (this.vertical != vertical) {
            this.vertical = vertical;
            for (ItemView view : itemViews) { view.applyOrientation(vertical); }
            requestLayout();
        }
    }

    public boolean isVertical() { return vertical; }

    public void setItems(@NonNull List<Item> newItems) {
        for (ItemView view : itemViews) {
            removeView(view);
        }
        itemViews.clear();
        items.clear();

        for (Item item : newItems) {
            ItemView view = new ItemView(getContext(), item);
            view.setOnClickListener(v -> {
                int index = itemViews.indexOf(v);
                if (index >= 0) {
                    select(index, true);
                }
            });
            addView(view);
            itemViews.add(view);
            items.add(item);
        }
        if (selectedIndex >= items.size()) {
            selectedIndex = -1;
        }
        requestLayout();
    }

    public void setOnItemSelectedListener(@Nullable OnItemSelectedListener listener) {
        this.listener = listener;
    }
    public void setOnItemReselectedListener(@Nullable OnItemReselectedListener listener) {
        this.reselectListener = listener;
    }

    /** 外部切换选中项（不触发监听，避免与调用方的目的地切换互相递归）。 */
    public void setSelectedItemId(int itemId) {
        for (int i = 0; i < items.size(); i++) {
            if (items.get(i).id == itemId) {
                if (i != selectedIndex) {
                    select(i, false);
                } else {
                    previewIndex = -1;
                    applyItemStates(true);
                }
                return;
            }
        }
    }

    public int getSelectedItemId() {
        return selectedIndex >= 0 && selectedIndex < items.size()
                ? items.get(selectedIndex).id : 0;
    }

    // ------------------------------------------------------------------
    // 选中 / 底板动画 / 跟手位置高光绘制
    // ------------------------------------------------------------------

    private void select(int index, boolean notify) {
        select(index, notify, false);
    }

    private void select(int index, boolean notify, boolean fromDrag) {
        if (index < 0 || index >= items.size()) {
            return;
        }
        boolean changed = index != selectedIndex;
        selectedIndex = index;
        previewIndex = -1;
        applyItemStates(true);
        animateIndicatorTo(index, true);
        if (changed && !fromDrag) {
            bounceItem(index);
        }
        if (notify && changed && listener != null) {
            listener.onItemSelected(items.get(index).id);
        } else if (notify && !changed && !fromDrag && reselectListener != null) {
            reselectListener.onItemReselected(items.get(index).id);
        }
    }

    private int activeIndex() {
        return previewIndex >= 0 ? previewIndex : selectedIndex;
    }

    private void applyItemStates(boolean animate) {
        boolean animated = animate && MotionManager.animationsEnabled(getContext());
        long duration = Math.min(160L, MotionManager.controlDuration(getContext()));
        int active = activeIndex();
        for (int i = 0; i < itemViews.size(); i++) {
            ItemView item = itemViews.get(i);
            boolean on = i == active;
            item.setSelected(on);
            int tint = on ? activeTint : inactiveTint;
            ImageViewCompat.setImageTintList(item.outline, ColorStateList.valueOf(tint));
            ImageViewCompat.setImageTintList(item.filled, ColorStateList.valueOf(tint));
            item.label.setTextColor(tint);
            item.label.setTypeface(null, on ? Typeface.BOLD : Typeface.NORMAL);

            float outlineAlpha = on ? 0f : 1f;
            float filledAlpha = on ? 1f : 0f;
            if (!animated) {
                item.outline.setAlpha(outlineAlpha);
                item.filled.setAlpha(filledAlpha);
                continue;
            }
            item.outline.animate().alpha(outlineAlpha).setDuration(duration)
                    .setInterpolator(MotionManager.standard(getContext())).start();
            item.filled.animate().alpha(filledAlpha).setDuration(duration)
                    .setInterpolator(MotionManager.standard(getContext())).start();
        }
    }

    private void animateIndicatorTo(int index, boolean animate) {
        if (coui || index < 0 || indicator.getWidth() == 0 || indicator.getHeight() == 0) return;
        indicator.animate().cancel();
        if (vertical) {
            float targetY = indicatorTopFor(index);
            indicator.setTranslationX(0f);
            if (!animate || !MotionManager.animationsEnabled(getContext())) {
                indicator.setTranslationY(targetY - indicator.getTop());
                return;
            }
            indicator.animate().translationY(targetY - indicator.getTop())
                    .setDuration(MotionManager.controlDuration(getContext()))
                    .setInterpolator(MotionManager.emphasized(getContext())).start();
            return;
        }
        float target = indicatorLeftFor(index);
        indicator.setTranslationY(0f);
        if (!animate || !MotionManager.animationsEnabled(getContext())) {
            indicator.setTranslationX(target - indicator.getLeft());
            return;
        }
        indicator.animate().translationX(target - indicator.getLeft())
                .setDuration(MotionManager.controlDuration(getContext()))
                .setInterpolator(MotionManager.emphasized(getContext())).start();
    }

    @Override
    protected void dispatchDraw(@NonNull Canvas canvas) {
        super.dispatchDraw(canvas);
        // 仅在手指按压/拖动期间绘制跟手高光，常态强度为 0 完全静默不绘制
        if (touchGlow != null) {
            touchGlow.draw(canvas);
        }
    }

    // ------------------------------------------------------------------
    // COUI：全向 2D 物理弹簧流体形变
    // ------------------------------------------------------------------

    private boolean couiMotionEnabled() {
        return coui && CouiMotionHelper.enabled(getContext());
    }

    /** 仅悬浮胶囊形态才对整条底栏外壳施加位移与缩放，贴底通栏固定贴边不露黑边。 */
    private boolean canDeformShell() {
        return AppearanceManager.isFloatingNav(getContext());
    }

    private View activeDeformSurface() {
        if (deformSurfaceOverride != null) {
            return deformSurfaceOverride;
        }
        if (deformSurface == null) {
            ViewParent parent = getParent();
            deformSurface = parent instanceof View ? (View) parent : this;
        }
        return deformSurface;
    }

    private void springShellFluid(float sx, float sy, float tx, float ty,
                                  float stiffness, float damping) {
        if (!canDeformShell()) {
            return;
        }
        View surface = activeDeformSurface();
        if (surface.getWidth() > 0 && surface.getHeight() > 0) {
            surface.setPivotX(surface.getWidth() / 2f);
            surface.setPivotY(surface.getHeight() / 2f);
        }
        CouiMotionHelper.springToFluid(surface, sx, sy, tx, ty, stiffness, damping);
        if (externalDeformTarget != null && externalDeformTarget != surface
                && externalDeformTarget.getVisibility() == VISIBLE) {
            externalDeformTarget.setPivotX(externalDeformTarget.getWidth() / 2f);
            externalDeformTarget.setPivotY(externalDeformTarget.getHeight() / 2f);
            CouiMotionHelper.springToFluid(externalDeformTarget, sx, sy, tx, ty,
                    stiffness, damping);
        }
    }

    private void startPressDeform(float x, float y) {
        if (!couiMotionEnabled()) {
            return;
        }
        pressDeformed = true;
        if (touchGlow != null) {
            touchGlow.onTouchDown(getContext(), x, y);
        }
        springShellFluid(1.008f, 0.968f, 0f, 0f,
                CouiMotionHelper.STIFFNESS_PRESS, CouiMotionHelper.DAMPING_PRESS);
    }

    private void endPressDeform() {
        if (touchGlow != null) {
            touchGlow.onTouchUp(getContext());
        }
        if (!pressDeformed && !dragging) {
            return;
        }
        pressDeformed = false;
        if (!coui) {
            return;
        }
        View surface = activeDeformSurface();
        CouiMotionHelper.resetFluid(surface);
        if (externalDeformTarget != null && externalDeformTarget != surface) {
            CouiMotionHelper.resetFluid(externalDeformTarget);
        }
        for (ItemView item : itemViews) {
            CouiMotionHelper.springToScale(item.iconBox, 1f, 1f,
                    CouiMotionHelper.STIFFNESS_RELEASE, CouiMotionHelper.DAMPING_RELEASE);
        }
    }

    /**
     * 任意方向拖动：在手指位置实时跟随高光，同时根据 2D 矢量 (dx, dy) 驱动胶囊
     * （含合并的页面选择器与毛玻璃）产生全向流体拉伸与橡胶微位移；手指下方图标等比柔和放大。
     */
    private void applyDragDeform(float localX, float localY, float dx, float dy) {
        if (!couiMotionEnabled()) {
            return;
        }
        int cell = vertical ? cellHeight() : cellWidth();
        if (cell <= 0) return;
        if (touchGlow != null) touchGlow.onTouchMove(getContext(), localX, localY);
        float limX = vertical ? maxFluidOffsetY : maxFluidOffsetX;
        float limY = vertical ? maxFluidOffsetX : maxFluidOffsetY;
        CouiMotionHelper.computeFluidTransform(dx, dy, limX, limY, FLUID_STRETCH, FLUID_BASE_SCALE, fluidOut);
        springShellFluid(fluidOut[0], fluidOut[1], fluidOut[2], fluidOut[3],
                CouiMotionHelper.STIFFNESS_FLUID_TRACK, CouiMotionHelper.DAMPING_FLUID_TRACK);
        for (int i = 0; i < itemViews.size(); i++) {
            float distance = vertical ? Math.abs(cellCenterY(i) - localY) / cell : Math.abs(cellCenterX(i) - localX) / cell;
            float influence = Math.max(0f, 1f - distance);
            float bulge = influence * influence;
            float iconScale = 1f + 0.16f * bulge;
            CouiMotionHelper.springToScale(itemViews.get(i).iconBox, iconScale, iconScale,
                    CouiMotionHelper.STIFFNESS_FLUID_TRACK, CouiMotionHelper.DAMPING_FLUID_TRACK);
        }
    }

    /** 选中项的轻盈图标微弹：仅缩放图标盒，文字保持清晰锐利。 */
    private void bounceItem(int index) {
        if (!couiMotionEnabled() || index < 0 || index >= itemViews.size()) {
            return;
        }
        CouiMotionHelper.bounceScale(itemViews.get(index).iconBox, 0.88f);
    }

    @Override
    protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        if (coui) {
            pressDeformed = false;
            dragging = false;
            if (touchGlow != null) {
                touchGlow.resetImmediate();
            }
            View surface = activeDeformSurface();
            CouiMotionHelper.cancelSprings(surface);
            surface.setScaleX(1f);
            surface.setScaleY(1f);
            surface.setTranslationX(0f);
            surface.setTranslationY(0f);
            if (externalDeformTarget != null) {
                CouiMotionHelper.cancelSprings(externalDeformTarget);
                externalDeformTarget.setScaleX(1f);
                externalDeformTarget.setScaleY(1f);
                externalDeformTarget.setTranslationX(0f);
                externalDeformTarget.setTranslationY(0f);
            }
            for (ItemView item : itemViews) {
                CouiMotionHelper.cancelSprings(item.iconBox);
                item.iconBox.setScaleX(1f);
                item.iconBox.setScaleY(1f);
            }
        }
    }

    // ------------------------------------------------------------------
    // 测量 / 布局
    // ------------------------------------------------------------------

    private int cellWidth() {
        if (itemViews.isEmpty()) {
            return 0;
        }
        return (getWidth() - getPaddingLeft() - getPaddingRight()) / itemViews.size();
    }

    /** 标签 i 在该方向下的可视列序号（RTL 时镜像）。 */
    private int visualIndex(int index) {
        return getLayoutDirection() == LAYOUT_DIRECTION_RTL
                ? itemViews.size() - 1 - index : index;
    }

    private float cellCenterX(int index) {
        int cell = cellWidth();
        return getPaddingLeft() + visualIndex(index) * cell + cell / 2f;
    }

    private float indicatorLeftFor(int index) {
        return cellCenterX(index) - indicator.getWidth() / 2f;
    }

    private float minIndicatorLeft() {
        return getPaddingLeft() + insetH;
    }

    private float maxIndicatorLeft() {
        return getWidth() - getPaddingRight() - insetH - indicator.getWidth();
    }

    private int cellHeight() {
        if (itemViews.isEmpty()) return 0;
        float density = getResources().getDisplayMetrics().density;
        int avail = Math.max(0, getHeight() - getPaddingTop() - getPaddingBottom());
        int preferred = Math.round(62f * density);
        return Math.min(preferred, Math.max(1, avail / itemViews.size()));
    }

    private int verticalStartTop() {
        int avail = Math.max(0, getHeight() - getPaddingTop() - getPaddingBottom());
        return getPaddingTop() + Math.max(0, (avail - cellHeight() * itemViews.size()) / 2);
    }

    private float cellCenterY(int index) {
        int cell = cellHeight();
        return verticalStartTop() + index * cell + cell / 2f;
    }

    private float indicatorTopFor(int index) {
        return cellCenterY(index) - indicator.getHeight() / 2f;
    }

    private float minIndicatorTop() { return verticalStartTop() + insetV; }

    private float maxIndicatorTop() {
        return verticalStartTop() + itemViews.size() * cellHeight() - insetV - indicator.getHeight();
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        float density = getResources().getDisplayMetrics().density;
        if (vertical) {
            int width = MeasureSpec.getMode(widthMeasureSpec) == MeasureSpec.EXACTLY
                    ? MeasureSpec.getSize(widthMeasureSpec)
                    : Math.round(72f * density) + getPaddingLeft() + getPaddingRight();
            int preferredCellH = Math.round(62f * density);
            int desiredH = itemViews.size() * preferredCellH + getPaddingTop() + getPaddingBottom()
                    + Math.round(12f * density);
            int hMode = MeasureSpec.getMode(heightMeasureSpec);
            int hSize = MeasureSpec.getSize(heightMeasureSpec);
            int height = hMode == MeasureSpec.EXACTLY ? hSize
                    : (hMode == MeasureSpec.AT_MOST ? Math.min(desiredH, hSize) : desiredH);
            int itemW = Math.max(0, width - getPaddingLeft() - getPaddingRight());
            int availH = Math.max(0, height - getPaddingTop() - getPaddingBottom());
            int cellH = itemViews.isEmpty() ? 0 : Math.min(preferredCellH, Math.max(1, availH / itemViews.size()));
            int cw = MeasureSpec.makeMeasureSpec(itemW, MeasureSpec.EXACTLY);
            int ch = MeasureSpec.makeMeasureSpec(cellH, MeasureSpec.EXACTLY);
            for (ItemView view : itemViews) view.measure(cw, ch);
            indicator.measure(
                    MeasureSpec.makeMeasureSpec(Math.max(0, itemW - 2 * insetH), MeasureSpec.EXACTLY),
                    MeasureSpec.makeMeasureSpec(Math.max(0, cellH - 2 * insetV), MeasureSpec.EXACTLY));
            setMeasuredDimension(width, height);
            return;
        }
        int width = MeasureSpec.getSize(widthMeasureSpec);
        int height = MeasureSpec.getMode(heightMeasureSpec) == MeasureSpec.EXACTLY
                ? MeasureSpec.getSize(heightMeasureSpec)
                : Math.max(getSuggestedMinimumHeight(), Math.round(56f * density));
        int cell = itemViews.isEmpty() ? 0
                : Math.max(0, (width - getPaddingLeft() - getPaddingRight()) / itemViews.size());
        int itemHeight = height - getPaddingTop() - getPaddingBottom();
        int childWidth = MeasureSpec.makeMeasureSpec(cell, MeasureSpec.EXACTLY);
        int childHeight = MeasureSpec.makeMeasureSpec(itemHeight, MeasureSpec.EXACTLY);
        for (ItemView view : itemViews) view.measure(childWidth, childHeight);
        indicator.measure(
                MeasureSpec.makeMeasureSpec(Math.max(0, cell - 2 * insetH), MeasureSpec.EXACTLY),
                MeasureSpec.makeMeasureSpec(Math.max(0, itemHeight - 2 * insetV), MeasureSpec.EXACTLY));
        setMeasuredDimension(width, height);
    }

    @Override
    protected void onLayout(boolean changed, int l, int t, int r, int b) {
        int count = itemViews.size();
        if (count == 0) return;
        int left = getPaddingLeft();
        int top = getPaddingTop();
        int width = getWidth() - left - getPaddingRight();
        int height = getHeight() - top - getPaddingBottom();
        float density = getResources().getDisplayMetrics().density;
        if (vertical) {
            int cellH = cellHeight();
            int startY = verticalStartTop();
            for (int i = 0; i < count; i++) {
                int childTop = startY + i * cellH;
                itemViews.get(i).layout(left, childTop, left + width, childTop + cellH);
            }
            int pillW = Math.max(0, width - 2 * insetH);
            int pillH = Math.max(0, cellH - 2 * insetV);
            indicator.layout(left + insetH, 0, left + insetH + pillW, pillH);
            MaterialShapeDrawable background = (MaterialShapeDrawable) indicator.getBackground();
            float radius = Math.min(Math.min(pillW, pillH) / 2f, Math.round(20f * density));
            background.setShapeAppearanceModel(background.getShapeAppearanceModel().toBuilder()
                    .setAllCornerSizes(radius).build());
            if (touchGlow != null) {
                touchGlow.setBounds(0, 0, getWidth(), getHeight());
                touchGlow.setCornerRadius(AppearanceManager.isFloatingNav(getContext())
                        ? Math.round(28f * density) : 0f);
            }
            if (!dragging) {
                int active = Math.max(0, activeIndex());
                indicator.setTranslationX(0f);
                indicator.setTranslationY(indicatorTopFor(active) - indicator.getTop());
            }
            return;
        }
        int cell = width / count;
        for (int i = 0; i < count; i++) {
            int visual = visualIndex(i);
            int childLeft = left + visual * cell;
            int childRight = visual == count - 1 ? left + width : childLeft + cell;
            itemViews.get(i).layout(childLeft, top, childRight, top + height);
        }
        int pillWidth = Math.max(0, cell - 2 * insetH);
        int pillHeight = Math.max(0, height - 2 * insetV);
        indicator.layout(0, top + insetV, pillWidth, top + insetV + pillHeight);
        MaterialShapeDrawable background = (MaterialShapeDrawable) indicator.getBackground();
        float radius = Math.min(pillHeight / 2f, Math.round(28f * density));
        background.setShapeAppearanceModel(background.getShapeAppearanceModel().toBuilder()
                .setAllCornerSizes(radius).build());
        if (touchGlow != null) {
            touchGlow.setBounds(0, 0, getWidth(), getHeight());
            touchGlow.setCornerRadius(AppearanceManager.isFloatingNav(getContext())
                    ? Math.round(28f * density) : 0f);
        }
        if (!dragging) {
            int active = Math.max(0, activeIndex());
            indicator.setTranslationY(0f);
            indicator.setTranslationX(indicatorLeftFor(active) - indicator.getLeft());
        }
    }

    @Override
    public int getSuggestedMinimumHeight() {
        return getLayoutParams() != null && getLayoutParams().height > 0
                ? getLayoutParams().height : super.getSuggestedMinimumHeight();
    }

    // ------------------------------------------------------------------
    // 任意方向拖动与滑选
    // ------------------------------------------------------------------

    @Override
    public boolean onInterceptTouchEvent(MotionEvent event) {
        if (itemViews.isEmpty()) {
            return false;
        }
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                downX = event.getX();
                downY = event.getY();
                downRawX = event.getRawX();
                downRawY = event.getRawY();
                dragging = false;
                startPressDeform(downX, downY);
                break;
            case MotionEvent.ACTION_MOVE:
                float dx = event.getRawX() - downRawX;
                float dy = event.getRawY() - downRawY;
                boolean crossed = coui
                        ? Math.hypot(dx, dy) > touchSlop
                        : (vertical ? Math.abs(event.getY() - downY) : Math.abs(event.getX() - downX)) > touchSlop;
                if (!dragging && crossed) {
                    dragging = true;
                    indicator.animate().cancel();
                    float localX = downX + dx;
                    float localY = downY + dy;
                    dragTo(localX, localY);
                    applyDragDeform(localX, localY, dx, dy);
                    return true;
                }
                break;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                endPressDeform();
                break;
            default:
                break;
        }
        return false;
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                return true;
            case MotionEvent.ACTION_MOVE: {
                float dx = event.getRawX() - downRawX;
                float dy = event.getRawY() - downRawY;
                boolean crossed = coui
                        ? Math.hypot(dx, dy) > touchSlop
                        : (vertical ? Math.abs(event.getY() - downY) : Math.abs(event.getX() - downX)) > touchSlop;
                if (!dragging && crossed) {
                    dragging = true;
                    indicator.animate().cancel();
                }
                if (dragging) {
                    float localX = downX + dx;
                    float localY = downY + dy;
                    dragTo(localX, localY);
                    applyDragDeform(localX, localY, dx, dy);
                    return true;
                }
                break;
            }
            case MotionEvent.ACTION_UP: {
                boolean wasDragging = dragging;
                float dx = event.getRawX() - downRawX;
                float dy = event.getRawY() - downRawY;
                dragging = false;
                endPressDeform();
                if (wasDragging) {
                    int target = nearestIndex(downX + dx, downY + dy);
                    boolean orthogonalPull = vertical
                            ? Math.abs(dx) > Math.abs(dy) * 1.3f
                            : Math.abs(dy) > Math.abs(dx) * 1.3f;
                    if (coui && target == selectedIndex && orthogonalPull) {
                        previewIndex = -1;
                        applyItemStates(true);
                    } else {
                        select(target, true, true);
                    }
                    return true;
                }
                return true;
            }
            case MotionEvent.ACTION_CANCEL: {
                boolean cancelledDrag = dragging;
                dragging = false;
                endPressDeform();
                if (cancelledDrag) {
                    previewIndex = -1;
                    applyItemStates(true);
                    animateIndicatorTo(selectedIndex, true);
                    return true;
                }
                return true;
            }
            default:
                break;
        }
        return super.onTouchEvent(event);
    }

    private void dragTo(float localX, float localY) {
        if (!coui) {
            if (vertical && indicator.getHeight() > 0) {
                float target = localY - indicator.getHeight() / 2f;
                indicator.setTranslationY(Math.max(minIndicatorTop(),
                        Math.min(maxIndicatorTop(), target)) - indicator.getTop());
            } else if (!vertical && indicator.getWidth() > 0) {
                float target = localX - indicator.getWidth() / 2f;
                indicator.setTranslationX(Math.max(minIndicatorLeft(),
                        Math.min(maxIndicatorLeft(), target)) - indicator.getLeft());
            }
        }
        int index = nearestIndex(localX, localY);
        if (index != previewIndex) {
            previewIndex = index;
            applyItemStates(true);
            HapticsManager.swipe(this);
        }
    }

    private int nearestIndex(float x, float y) {
        if (itemViews.isEmpty()) return -1;
        if (vertical) {
            int cell = cellHeight();
            if (cell <= 0) return 0;
            int index = (int) ((y - verticalStartTop()) / cell);
            return Math.max(0, Math.min(itemViews.size() - 1, index));
        }
        int cell = cellWidth();
        if (cell <= 0) return 0;
        int index = (int) ((x - getPaddingLeft()) / cell);
        index = Math.max(0, Math.min(itemViews.size() - 1, index));
        return getLayoutDirection() == LAYOUT_DIRECTION_RTL
                ? itemViews.size() - 1 - index : index;
    }

    // ------------------------------------------------------------------
    // 单个标签
    // ------------------------------------------------------------------

    private final class ItemView extends LinearLayout {

        final FrameLayout iconBox;
        final ImageView outline;
        final ImageView filled;
        final TextView label;

        ItemView(Context context, Item item) {
            super(context);
            setOrientation(VERTICAL);
            setGravity(Gravity.CENTER);
            setClickable(true);
            setFocusable(true);
            setContentDescription(context.getString(item.label));
            int padding = Math.round(4f * getResources().getDisplayMetrics().density);
            setPadding(0, padding, 0, padding);

            TypedValue ripple = new TypedValue();
            if (context.getTheme().resolveAttribute(
                    android.R.attr.selectableItemBackgroundBorderless, ripple, true)) {
                setBackgroundResource(ripple.resourceId);
            }

            iconBox = new FrameLayout(context);
            outline = new ImageView(context);
            outline.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
            outline.setImageResource(item.iconOutline);
            ImageViewCompat.setImageTintList(outline, ColorStateList.valueOf(inactiveTint));
            filled = new ImageView(context);
            filled.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
            filled.setImageResource(item.iconFilled);
            filled.setAlpha(0f);
            ImageViewCompat.setImageTintList(filled, ColorStateList.valueOf(inactiveTint));
            iconBox.addView(outline,
                    new FrameLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));
            iconBox.addView(filled,
                    new FrameLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));
            addView(iconBox, new LayoutParams(iconSize, iconSize));

            label = new TextView(context);
            TextViewCompat.setTextAppearance(label,
                    com.google.android.material.R.style.TextAppearance_Material3_LabelMedium);
            label.setGravity(Gravity.CENTER);
            applyOrientation(vertical);
            label.setText(item.label);
            label.setTextColor(inactiveTint);
            LayoutParams lp = new LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT);
            lp.topMargin = labelGap;
            addView(label, lp);

            ViewCompat.setAccessibilityDelegate(this, new AccessibilityDelegateCompat() {
                @Override
                public void onInitializeAccessibilityNodeInfo(@NonNull View host,
                                                              @NonNull AccessibilityNodeInfoCompat info) {
                    super.onInitializeAccessibilityNodeInfo(host, info);
                    info.setSelected(isSelected());
                }
            });
        }

        void applyOrientation(boolean vertical) {
            label.setMaxLines(vertical ? 2 : 1);
            label.setEllipsize(TextUtils.TruncateAt.END);
        }
    }
}
