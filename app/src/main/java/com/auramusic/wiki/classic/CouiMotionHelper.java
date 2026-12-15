package com.auramusic.wiki.classic;

import android.animation.ValueAnimator;
import android.content.Context;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.view.ViewParent;
import android.widget.FrameLayout;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.dynamicanimation.animation.DynamicAnimation;
import androidx.dynamicanimation.animation.SpringAnimation;
import androidx.dynamicanimation.animation.SpringForce;

import com.google.android.material.bottomsheet.BottomSheetBehavior;
import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.google.android.material.card.MaterialCardView;

import java.lang.ref.WeakReference;
import java.util.WeakHashMap;

/**
 * COUI 物理弹簧手势形变引擎。
 *
 * <p>基于 {@link SpringAnimation} 实现速度连续、零跳变、纯 GPU 变换层的 60fps+/120fps
 * 弹性交互反馈，替代早期的固定时长补间：
 * <ul>
 *   <li><b>设置行 / 卡片按压</b>：内收微缩（避免全宽卡片横向膨胀被父容器裁边），松手阻尼回弹；</li>
 *   <li><b>按钮 / 圆底返回按钮</b>：轻快物理微缩 + 弹性回弹；</li>
 *   <li><b>抽屉拖杆</b>：随拖动速度平滑横向拉伸、纵向变薄，停顿或松手自动弹簧复位。</li>
 * </ul>
 *
 * <p>只在 COUI 风格下生效，同时严格遵守「动效强度」设置与系统「移除动画」开关，
 * 任一关闭时立即复位且零额外开销。
 */
public final class CouiMotionHelper {

    /** 卡片/行按压：轻度内收压感，不超出父容器边界 */
    private static final float ROW_PRESS_SCALE_X = 0.984f;
    private static final float ROW_PRESS_SCALE_Y = 0.974f;
    /** 按钮按压：更清脆的阻尼缩放 */
    private static final float BUTTON_PRESS_SCALE = 0.955f;

    /** 弹簧参数（标准 1.0x 基准，按 motionScale 同步缩放） */
    static final float STIFFNESS_PRESS = 680f;
    static final float DAMPING_PRESS = 0.86f;
    static final float STIFFNESS_RELEASE = 430f;
    static final float DAMPING_RELEASE = 0.64f;
    static final float STIFFNESS_SHEET_TRACK = 520f;
    static final float DAMPING_SHEET_TRACK = 0.78f;
    /** 全向流体跟手追踪与果冻回弹参数 */
    static final float STIFFNESS_FLUID_TRACK = 580f;
    static final float DAMPING_FLUID_TRACK = 0.80f;
    static final float STIFFNESS_FLUID_RELEASE = 360f;
    static final float DAMPING_FLUID_RELEASE = 0.56f;

    /** 拖杆最大横向拉伸比例与停顿自动复位延时 */
    private static final float SHEET_MAX_STRETCH = 0.50f;
    private static final long SHEET_IDLE_RESET_MS = 140L;

    /** 已启用按压形变的触摸视图 → 状态（弱引用避免内存泄漏） */
    private static final WeakHashMap<View, PressState> PRESS_STATES = new WeakHashMap<>();
    /** 视图 → 复用的 4 轴（缩放 + 位移）弹簧实例，消除触摸过程中的对象分配与 GC 抖动 */
    private static final WeakHashMap<View, SpringQuad> SPRING_CACHE = new WeakHashMap<>();

    private CouiMotionHelper() {
    }

    /** 是否应在当前上下文播放 COUI 物理动效（风格 + 应用动效开关 + 系统移除动画三重门禁）。 */
    static boolean enabled(@Nullable Context context) {
        return context != null
                && AppearanceManager.isCoui(context)
                && AppearanceManager.motionsEnabled(context)
                && ValueAnimator.areAnimatorsEnabled();
    }

    /**
     * 按用户「动效强度」折算弹簧刚度：
     * 强调（1.4x）时适当降低刚度，让回弹轨迹更舒展；标准（1.0x）保持利落手感。
     */
    static float scaledStiffness(@Nullable Context context, float baseStiffness) {
        if (context == null) {
            return baseStiffness;
        }
        float scale = AppearanceManager.motionScale(context);
        if (scale <= AppearanceManager.MOTION_OFF + 0.01f) {
            return baseStiffness;
        }
        return baseStiffness / (scale * scale);
    }

    /** 按用户「动效强度」微调阻尼比：强调档回弹略更轻盈。 */
    static float scaledDamping(@Nullable Context context, float baseDamping) {
        if (context == null) {
            return baseDamping;
        }
        float scale = AppearanceManager.motionScale(context);
        if (scale > AppearanceManager.MOTION_STANDARD + 0.01f) {
            return Math.max(0.45f, baseDamping * 0.90f);
        }
        return baseDamping;
    }

    /**
     * 计算任意 2D 拖拽位移下的流体形变与橡胶微位移。
     *
     * <p>采用双曲正切渐近阻力 + 体积守恒拉伸压缩：
     * <ul>
     *   <li>横向拖动时水平轻微跟随并柔和拉长、纵向微收窄；</li>
     *   <li>纵向拖动时垂直轻微跟随并柔和拉长、横向微收窄；</li>
     *   <li>任意斜向拖动平滑合成 2D 位移与流体张力，无硬截断与跳变。</li>
     * </ul>
     *
     * @param dx          相对按下点的水平位移（px，建议使用 rawX 差值避免自反馈抖动）
     * @param dy          相对按下点的垂直位移（px，建议使用 rawY 差值）
     * @param maxOffsetPx 最大橡胶跟随位移（px）
     * @param maxStretch  最大流体拉伸比例（如 0.055f）
     * @param pressScale  按下时的基准缩放（如 0.985f 或 1.0f）
     * @param out4        长度为 4 的输出数组：[0]=scaleX, [1]=scaleY, [2]=tx, [3]=ty
     */
    static void computeFluidTransform(float dx, float dy, float maxOffsetPx,
                                      float maxStretch, float pressScale,
                                      @NonNull float[] out4) {
        computeFluidTransform(dx, dy, maxOffsetPx, maxOffsetPx, maxStretch, pressScale, out4);
    }

    /**
     * 同上，但允许横向与纵向使用不同的最大跟随位移。
     *
     * <p>底栏这类「宽而矮」的表面，纵向位移稍大就会顶到父容器的可视边界并显得像整体漂移，
     * 因此纵向给更小的位移上限、把观感主要交给拉伸压缩（形变），横向则允许略多的跟手量。
     */
    static void computeFluidTransform(float dx, float dy,
                                      float maxOffsetX, float maxOffsetY,
                                      float maxStretch, float pressScale,
                                      @NonNull float[] out4) {
        if (maxOffsetX <= 0f && maxOffsetY <= 0f) {
            out4[0] = pressScale;
            out4[1] = pressScale;
            out4[2] = 0f;
            out4[3] = 0f;
            return;
        }
        float tx = maxOffsetX <= 0f ? 0f
                : (float) (maxOffsetX * Math.tanh(dx / (maxOffsetX * 2.2f)));
        float ty = maxOffsetY <= 0f ? 0f
                : (float) (maxOffsetY * Math.tanh(dy / (maxOffsetY * 2.6f)));
        // 归一化用「实际跟随量 / 该轴满量」，保证不同上限下形变强度观感一致
        float ax = maxOffsetX <= 0f ? 0f : Math.min(1f, Math.abs(tx) / maxOffsetX);
        float ay = maxOffsetY <= 0f ? 0f : Math.min(1f, Math.abs(ty) / maxOffsetY);
        float sx = pressScale + ax * maxStretch - ay * maxStretch * 0.5f;
        float sy = pressScale + ay * maxStretch - ax * maxStretch * 0.5f;
        out4[0] = sx;
        out4[1] = sy;
        out4[2] = tx;
        out4[3] = ty;
    }

    /**
     * 用复用物理弹簧把视图平滑驱动到指定缩放值，保持当前速度连续、零跳变。
     * 动效关闭时直接落到终态并停止旧弹簧。
     */
    static void springToScale(@Nullable View view, float targetX, float targetY,
                              float baseStiffness, float baseDamping) {
        if (view == null) {
            return;
        }
        Context context = view.getContext();
        if (!enabled(context)) {
            cancelSprings(view);
            view.setScaleX(targetX);
            view.setScaleY(targetY);
            return;
        }
        // 清理可能残留的 ViewPropertyAnimator，防止两套动画互相覆写属性
        view.animate().cancel();
        SpringQuad quad = getOrCreateSprings(view);
        float stiffness = scaledStiffness(context, baseStiffness);
        float damping = scaledDamping(context, baseDamping);
        quad.animateScale(targetX, targetY, stiffness, damping);
    }

    /**
     * 4 轴全向流体驱动：同步弹簧平滑过渡缩放（scaleX/Y）与 2D 微位移（translationX/Y）。
     */
    static void springToFluid(@Nullable View view, float targetScaleX, float targetScaleY,
                              float targetTx, float targetTy,
                              float baseStiffness, float baseDamping) {
        if (view == null) {
            return;
        }
        Context context = view.getContext();
        if (!enabled(context)) {
            cancelSprings(view);
            view.setScaleX(targetScaleX);
            view.setScaleY(targetScaleY);
            view.setTranslationX(targetTx);
            view.setTranslationY(targetTy);
            return;
        }
        view.animate().cancel();
        SpringQuad quad = getOrCreateSprings(view);
        float stiffness = scaledStiffness(context, baseStiffness);
        float damping = scaledDamping(context, baseDamping);
        quad.animateAll(targetScaleX, targetScaleY, targetTx, targetTy, stiffness, damping);
    }

    /** 4 轴果冻弹簧回弹归位（scale→1f, translation→0f）。 */
    static void resetFluid(@Nullable View view) {
        springToFluid(view, 1f, 1f, 0f, 0f, STIFFNESS_FLUID_RELEASE, DAMPING_FLUID_RELEASE);
    }

    /** 轻盈果冻微弹反馈（用于翻页页码胶囊 / 图标选中）。 */
    static void bounceScale(@Nullable View view, float fromScale) {
        if (view == null || !enabled(view.getContext())) {
            return;
        }
        cancelSprings(view);
        view.setScaleX(fromScale);
        view.setScaleY(fromScale);
        springToScale(view, 1f, 1f, 380f, 0.54f);
    }

    /** 立即取消视图上正在运行的全部 4 轴弹簧（用于视图分离或手势接管）。 */
    static void cancelSprings(@Nullable View view) {
        if (view == null) {
            return;
        }
        SpringQuad quad = SPRING_CACHE.get(view);
        if (quad != null) {
            quad.cancel();
        }
    }

    private static SpringQuad getOrCreateSprings(@NonNull View view) {
        SpringQuad quad = SPRING_CACHE.get(view);
        if (quad == null) {
            quad = new SpringQuad(view);
            SPRING_CACHE.put(view, quad);
        }
        return quad;
    }

    /** 解析行按压时的实际缩放目标：独立卡片模式下缩放外层单子卡片，保证卡片轮廓与行内容同体形变。 */
    private static View resolveRowTarget(@NonNull View touchView) {
        ViewParent parent = touchView.getParent();
        if (parent instanceof MaterialCardView && ((MaterialCardView) parent).getChildCount() == 1) {
            return (View) parent;
        }
        return touchView;
    }

    /**
     * 登记一个需要「按下微缩、松手弹性回弹」的设置行。
     *
     * <p>幂等且支持刷新目标：若设置行在首次遍历之后才被 {@link SettingsRows#applyRowStyle}
     * 包进独立卡片，再次调用会自动把形变目标更新为外层卡片。
     */
    static void enablePressDeform(@Nullable View touchView) {
        if (touchView == null || !AppearanceManager.isCoui(touchView.getContext())) {
            return;
        }
        View target = resolveRowTarget(touchView);
        PressState existing = PRESS_STATES.get(touchView);
        if (existing != null) {
            if (existing.target.get() != target) {
                existing.target = new WeakReference<>(target);
            }
            return;
        }
        PRESS_STATES.put(touchView, new PressState(target));
    }

    /**
     * 为按钮类控件（MaterialButton / 圆底返回按钮）挂载 COUI 跟手形变与指尖高光。
     *
     * <p>与底栏 / 弹出菜单使用同一套流体数学模型：按下轻微内收，向任意方向拖动时
     * 产生 2D 橡胶位移 + 正交拉伸压缩，并在手指位置实时亮起高光；松手四轴弹簧回弹。
     * 通过 tag 保证幂等，仅在 COUI 风格下生效，且绝不消费事件、不影响原点击监听。
     */
    static void attachButtonPressDeform(@Nullable View button) {
        attachButtonPressDeform(button, true);
    }

    /**
     * 同上，可关闭指尖高光。
     *
     * <p>顶栏圆形返回按钮不需要按钮外的高光光晕：光晕被 Toolbar 的边界裁切后，
     * 上下方向会露出一条「不可视边界」，反而破坏玻璃材质的整体感。这类按钮只保留
     * 形变本身，背景反馈交给顶栏玻璃的局部透镜（见 {@code BackdropBlurView#setLensTarget}）。
     */
    static void attachButtonPressDeform(@Nullable View button, boolean withGlow) {
        if (button == null
                || button.getTag(R.id.tag_cou_motion) != null
                || !AppearanceManager.isCoui(button.getContext())) {
            return;
        }
        button.setTag(R.id.tag_cou_motion, Boolean.TRUE);
        final PressState state = new PressState(button);
        final int slop = ViewConfiguration.get(button.getContext()).getScaledTouchSlop();
        final float maxOffsetX = 3.4f * button.getResources().getDisplayMetrics().density;
        // 垂直方向给更大的跟随量：上下拖动的形变与回弹更容易被感知
        final float maxOffsetY = 4.2f * button.getResources().getDisplayMetrics().density;
        final float[] fluidOut = new float[4];
        final CouiTouchGlowDrawable glow = withGlow
                ? new CouiTouchGlowDrawable(button.getContext(), button) : null;
        if (glow != null) {
            button.getOverlay().add(glow);
            button.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> {
                int w = Math.max(0, r - l);
                int h = Math.max(0, b - t);
                glow.setBounds(0, 0, w, h);
                glow.setCornerRadius(Math.min(w, h) / 2f);
            });
            button.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
                @Override
                public void onViewAttachedToWindow(View v) {
                }

                @Override
                public void onViewDetachedFromWindow(View v) {
                    glow.resetImmediate();
                }
            });
        }
        button.setOnTouchListener((v, event) -> {
            if (!v.isEnabled() || !enabled(v.getContext())) {
                if (state.pressed) {
                    state.pressed = false;
                    if (glow != null) {
                        glow.resetImmediate();
                    }
                    resetFluid(v);
                }
                return false;
            }
            switch (event.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    state.pressed = true;
                    state.downX = event.getX();
                    state.downY = event.getY();
                    if (glow != null) {
                        if (v.getWidth() > 0 && v.getHeight() > 0) {
                            glow.setBounds(0, 0, v.getWidth(), v.getHeight());
                        }
                        glow.onTouchDown(v.getContext(), event.getX(), event.getY());
                    }
                    springToFluid(v, BUTTON_PRESS_SCALE, BUTTON_PRESS_SCALE, 0f, 0f,
                            STIFFNESS_PRESS, DAMPING_PRESS);
                    break;
                case MotionEvent.ACTION_MOVE: {
                    float dx = event.getX() - state.downX;
                    float dy = event.getY() - state.downY;
                    if (!state.pressed) {
                        break;
                    }
                    if (Math.abs(dx) <= slop && Math.abs(dy) <= slop) {
                        break;
                    }
                    if (glow != null) {
                        glow.onTouchMove(v.getContext(), event.getX(), event.getY());
                    }
                    computeFluidTransform(dx, dy, maxOffsetX, maxOffsetY,
                            0.10f, BUTTON_PRESS_SCALE, fluidOut);
                    springToFluid(v, fluidOut[0], fluidOut[1], fluidOut[2], fluidOut[3],
                            STIFFNESS_FLUID_TRACK, DAMPING_FLUID_TRACK);
                    break;
                }
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    if (state.pressed) {
                        state.pressed = false;
                        if (glow != null) {
                            glow.onTouchUp(v.getContext());
                        }
                        resetFluid(v);
                    }
                    break;
                default:
                    break;
            }
            return false;
        });
    }

    /**
     * 由设置行自身的触摸回调转发事件：只读事件、绝不消费。
     *
     * <p>支持惰性登记：如果页面打开时动效曾被关闭、随后在当前页重新打开，
     * 首次按下即可自动生效而无需重建页面；同时严格拦截置灰禁用行。
     */
    public static void onPressTouch(@Nullable View touchView, @NonNull MotionEvent event) {
        if (touchView == null || !AppearanceManager.isCoui(touchView.getContext())) {
            return;
        }
        if (!touchView.isClickable() || !touchView.isEnabled()) {
            PressState stale = PRESS_STATES.get(touchView);
            if (stale != null && stale.pressed) {
                stale.pressed = false;
                View target = stale.target.get();
                if (target != null) {
                    springToScale(target, 1f, 1f, STIFFNESS_RELEASE, DAMPING_RELEASE);
                }
            }
            return;
        }
        PressState state = PRESS_STATES.get(touchView);
        if (state == null) {
            if (!enabled(touchView.getContext())) {
                return;
            }
            enablePressDeform(touchView);
            state = PRESS_STATES.get(touchView);
            if (state == null) {
                return;
            }
        }
        // 运行时再校验一次目标，防止设置行被包裹到独立卡片后目标过时
        View target = resolveRowTarget(touchView);
        if (state.target.get() != target) {
            state.target = new WeakReference<>(target);
        }
        final int slop = ViewConfiguration.get(touchView.getContext()).getScaledTouchSlop();
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                if (!enabled(touchView.getContext())) {
                    return;
                }
                state.pressed = true;
                state.downX = event.getX();
                state.downY = event.getY();
                springToScale(target, ROW_PRESS_SCALE_X, ROW_PRESS_SCALE_Y,
                        STIFFNESS_PRESS, DAMPING_PRESS);
                break;
            case MotionEvent.ACTION_MOVE:
                if (state.pressed && (Math.abs(event.getX() - state.downX) > slop
                        || Math.abs(event.getY() - state.downY) > slop)) {
                    state.pressed = false;
                    springToScale(target, 1f, 1f, STIFFNESS_RELEASE, DAMPING_RELEASE);
                }
                break;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                if (state.pressed) {
                    state.pressed = false;
                    springToScale(target, 1f, 1f, STIFFNESS_RELEASE, DAMPING_RELEASE);
                }
                break;
            default:
                break;
        }
    }

    /**
     * 抽屉拖杆跟手拉伸：拖动过程中横向平滑拉长、纵向变薄，停顿或松手后物理弹簧回弹。
     *
     * <p>修复历史 Bug：{@link SheetChrome#addDragHandle} 通过 keyed tag
     * {@code setTag(R.id.tag_sheet_handle, Boolean.TRUE)} 标记拖杆，而
     * {@code View.findViewWithTag} 只查无 key tag 导致此前永远返回 null。
     * 这里改为按 key 递归查找，彻底恢复拖杆跟手形变。
     */
    static void attachSheetDragStretch(@NonNull BottomSheetDialog dialog, @NonNull View root) {
        final View handle = findViewByKeyedTag(root, R.id.tag_sheet_handle);
        if (handle == null || handle.getTag(R.id.tag_cou_motion) != null) {
            return;
        }
        if (!AppearanceManager.isCoui(root.getContext())) {
            return;
        }
        final BottomSheetBehavior<FrameLayout> behavior;
        try {
            behavior = dialog.getBehavior();
        } catch (RuntimeException e) {
            return;
        }
        handle.setTag(R.id.tag_cou_motion, Boolean.TRUE);

        final Runnable idleReset = () ->
                springToScale(handle, 1f, 1f, STIFFNESS_RELEASE, DAMPING_RELEASE);

        behavior.addBottomSheetCallback(new BottomSheetBehavior.BottomSheetCallback() {
            private float lastOffset = Float.NaN;

            @Override
            public void onStateChanged(@NonNull View sheet, int newState) {
                if (newState == BottomSheetBehavior.STATE_DRAGGING) {
                    return;
                }
                lastOffset = Float.NaN;
                handle.removeCallbacks(idleReset);
                springToScale(handle, 1f, 1f, STIFFNESS_RELEASE, DAMPING_RELEASE);
            }

            @Override
            public void onSlide(@NonNull View sheet, float offset) {
                if (!enabled(handle.getContext())
                        || behavior.getState() != BottomSheetBehavior.STATE_DRAGGING) {
                    return;
                }
                if (Float.isNaN(lastOffset)) {
                    lastOffset = offset;
                    return;
                }
                float delta = Math.abs(offset - lastOffset);
                lastOffset = offset;
                float stretch = Math.min(SHEET_MAX_STRETCH, 0.04f + delta * 9f);
                springToScale(handle, 1f + stretch, 1f - stretch * 0.36f,
                        STIFFNESS_SHEET_TRACK, DAMPING_SHEET_TRACK);
                // 手指停住但尚未松手时自动弹簧回位，避免拖杆僵在拉伸态
                handle.removeCallbacks(idleReset);
                handle.postDelayed(idleReset, SHEET_IDLE_RESET_MS);
            }
        });
    }

    /** 递归按 keyed tag 查找子视图（与 {@link View#setTag(int, Object)} 配对）。 */
    @Nullable
    static View findViewByKeyedTag(@Nullable View root, int key) {
        if (root == null) {
            return null;
        }
        if (root.getTag(key) != null) {
            return root;
        }
        if (root instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) root;
            for (int i = 0; i < group.getChildCount(); i++) {
                View found = findViewByKeyedTag(group.getChildAt(i), key);
                if (found != null) {
                    return found;
                }
            }
        }
        return null;
    }

    /** 单个触摸视图的按压状态。 */
    private static final class PressState {
        WeakReference<View> target;
        boolean pressed;
        float downX;
        float downY;

        PressState(View target) {
            this.target = new WeakReference<>(target);
        }
    }

    /** 绑定在单个视图上的 4 轴（缩放 + 位移）物理弹簧组，全程复用、零 GC。 */
    private static final class SpringQuad {
        final SpringAnimation animSx;
        final SpringAnimation animSy;
        final SpringAnimation animTx;
        final SpringAnimation animTy;
        final SpringForce forceSx;
        final SpringForce forceSy;
        final SpringForce forceTx;
        final SpringForce forceTy;

        SpringQuad(@NonNull View view) {
            forceSx = new SpringForce(1f);
            forceSy = new SpringForce(1f);
            forceTx = new SpringForce(0f);
            forceTy = new SpringForce(0f);
            animSx = new SpringAnimation(view, DynamicAnimation.SCALE_X).setSpring(forceSx);
            animSy = new SpringAnimation(view, DynamicAnimation.SCALE_Y).setSpring(forceSy);
            animTx = new SpringAnimation(view, DynamicAnimation.TRANSLATION_X).setSpring(forceTx);
            animTy = new SpringAnimation(view, DynamicAnimation.TRANSLATION_Y).setSpring(forceTy);
        }

        void animateScale(float sx, float sy, float stiffness, float damping) {
            forceSx.setStiffness(stiffness).setDampingRatio(damping).setFinalPosition(sx);
            forceSy.setStiffness(stiffness).setDampingRatio(damping).setFinalPosition(sy);
            animSx.animateToFinalPosition(sx);
            animSy.animateToFinalPosition(sy);
        }

        void animateAll(float sx, float sy, float tx, float ty, float stiffness, float damping) {
            forceSx.setStiffness(stiffness).setDampingRatio(damping).setFinalPosition(sx);
            forceSy.setStiffness(stiffness).setDampingRatio(damping).setFinalPosition(sy);
            forceTx.setStiffness(stiffness).setDampingRatio(damping).setFinalPosition(tx);
            forceTy.setStiffness(stiffness).setDampingRatio(damping).setFinalPosition(ty);
            animSx.animateToFinalPosition(sx);
            animSy.animateToFinalPosition(sy);
            animTx.animateToFinalPosition(tx);
            animTy.animateToFinalPosition(ty);
        }

        void cancel() {
            animSx.cancel();
            animSy.cancel();
            animTx.cancel();
            animTy.cancel();
        }
    }
}
