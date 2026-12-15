package com.auramusic.wiki.classic;

import android.app.Activity;
import android.content.Context;
import android.graphics.Color;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewParent;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.widget.Toolbar;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.appbar.MaterialToolbar;
import com.google.android.material.color.MaterialColors;

/**
 * COUI 顶栏折叠 + 背景模糊（对标参考 App 的紧凑毛玻璃顶栏）。
 *
 * <p>开启后：
 * <ol>
 *   <li>内容区向上延伸一个顶栏高度，并补同样高度的上内边距 —— 列表在顶栏下方模糊穿过，
 *       而不是被一条不透明的横条挡在外面；</li>
 *   <li>顶栏背后插入一层 {@link BackdropBlurView}，随滚动进度淡入，形成紧凑毛玻璃顶栏；</li>
 *   <li>大标题随滚动上移并等比收小，滚动到底后成为紧凑顶栏里的常规标题。</li>
 * </ol>
 *
 * <p>只处理「根容器为 LinearLayout + Toolbar 后紧跟一个可滚动控件」这一常见页面结构，
 * 结构不匹配时安全退出，绝不改变原有布局层级与行为。
 */
final class CouiCollapsingHeader {

    /** 标题收小后的缩放比例 */
    private static final float TITLE_MIN_SCALE = 0.78f;
    /** 标题上移量（dp） */
    private static final float TITLE_LIFT_DP = 3f;
    /** 材质向下延伸并渐隐的长度（dp）：顶栏与内容之间的连续过渡带 */
    private static final float FADE_EXT_DP = 36f;
    /** 顶部超限下拉时模糊跟随的最大位移（dp） */
    private static final float OVERSCROLL_MAX_DP = 16f;

    private final Toolbar toolbar;
    @Nullable
    private final BackdropBlurView blur;
    @Nullable
    private final TextView title;
    private final View scrollView;
    private final int barHeightPx;
    private final float liftPx;
    private float progress = -1f;
    /** 顶部超限下拉的模糊位移上限（px） */
    private final float overscrollMaxPx;
    /** 当前超限位移（px）：让模糊跟随页面顶部的橡皮筋拉伸 */
    private float overscrollPx;
    @Nullable
    private android.animation.ValueAnimator overscrollAnimator;
    private float touchDownY;
    private int touchDownScroll;

    private CouiCollapsingHeader(@NonNull Toolbar toolbar, @Nullable BackdropBlurView blur,
                                 @Nullable TextView title, @NonNull View scrollView,
                                 int barHeightPx, float liftPx, float overscrollMaxPx) {
        this.toolbar = toolbar;
        this.blur = blur;
        this.title = title;
        this.scrollView = scrollView;
        this.barHeightPx = barHeightPx;
        this.liftPx = liftPx;
        this.overscrollMaxPx = overscrollMaxPx;
    }

    /** 每个 Toolbar 只安装一次；不满足布局条件或非 COUI 时静默跳过。 */
    static void install(@NonNull Activity activity, @Nullable Toolbar toolbar) {
        if (toolbar == null || !AppearanceManager.isCoui(activity)) {
            return;
        }
        if (toolbar.getTag(R.id.tag_cou_motion) != null) {
            return;
        }
        ViewParent rawParent = toolbar.getParent();
        if (!(rawParent instanceof ViewGroup)) {
            return;
        }
        final ViewGroup parent = (ViewGroup) rawParent;
        final int index = parent.indexOfChild(toolbar);
        if (index < 0) {
            return;
        }
        View scroll = findScrollableAfter(parent, index);
        if (scroll == null) {
            return;
        }
        toolbar.setTag(R.id.tag_cou_motion, Boolean.TRUE);

        Context context = toolbar.getContext();
        float density = context.getResources().getDisplayMetrics().density;
        // 按主题 actionBarSize 解析：此时 Toolbar 尚未完成测量，getHeight() 恒为 0
        int barHeight = resolveActionBarSize(context);

        // 材质向下多延伸一段并渐隐：顶栏与内容之间是大范围连续过渡，而不是一条硬边界。
        // 布局尺寸（host 实际绘制高度）与内容让位高度（barHeight）分开，内容布局不受影响。
        //
        // 只处理「根是 LinearLayout + Toolbar 后紧跟可滚动控件」的结构：
        // 该结构下内容可以从顶栏下方穿过，模糊才真实存在。
        // 若两者之间还夹着固定子栏（如音频文件管理页的排序栏），列表根本无法到达顶栏下方，
        // 此时不做任何接管 —— 避免出现「标题随滚动缩小、但背后没有内容可糊」的假效果与布局位移。
        boolean canStack = parent instanceof LinearLayout
                && scroll.getParent() == parent
                && scroll.getLayoutParams() instanceof LinearLayout.LayoutParams;
        if (!canStack) {
            return;
        }
        final int fadeExt = Math.round(FADE_EXT_DP * density);
        final int hostHeight = barHeight + fadeExt;

        // 1. 顶栏 + 玻璃层包进同一个 FrameLayout，玻璃层在下、Toolbar 在上
        FrameLayout host = new FrameLayout(context);

        BackdropBlurView glass = new BackdropBlurView(context);
        int surface = MaterialColors.getColor(toolbar,
                com.google.android.material.R.attr.colorSurface);
        boolean nightBar = CouiTouchGlowDrawable.isNight(context);
        // 材质参数走统一配置（模糊半径 / 饱和度 / 表面色 / 棱边彼此独立），
        // 不再把「不透明度」当作唯一旋钮：过去调高就变成色块、调低就看不见模糊。
        CouiGlassMaterial material = CouiGlassMaterial.of(CouiGlassMaterial.PRESET_STANDARD);
        material.applyTo(glass, context, surface, nightBar);
        // 顶栏是一条横贯屏幕的材质：关闭棱边描边，避免底边出现一条横向亮线
        glass.setRimVisible(false);
        glass.setBottomFadePx(fadeExt);
        glass.setMinimumHeight(barHeight);
        glass.setAlpha(0f);
        host.addView(glass, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));

        // 圆形返回按钮不再单独做一层模糊（两层材质叠加会出现可见接缝与不同步），
        // 改为让整块玻璃在按钮下方做局部透镜：按钮形变时，其覆盖区域的背景同步形变。
        View navButton = findNavigationButton(toolbar);
        if (navButton != null) {
            glass.setLensTarget(navButton);
        }

        parent.removeView(toolbar);
        // 形变不被 Toolbar / host 裁切（否则上下方向会露出不可视边界）
        host.setClipChildren(false);
        host.addView(toolbar, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, barHeight));
        // 顶栏自身不再铺不透明底色，材质交给下方玻璃层
        toolbar.setBackgroundColor(Color.TRANSPARENT);
        toolbar.setClipChildren(false);

        // 2. 内容与顶栏一起放进同一个 FrameLayout：
        //    scroll 占满全部高度（避免「顶栏占位 / 负边距」让底部缺一块空白），
        //    host 作为叠加层绘制在内容之上，内容再用自身 paddingTop 在顶栏下方穿过。
        LinearLayout.LayoutParams slp = (LinearLayout.LayoutParams) scroll.getLayoutParams();
        int scrollIndex = parent.indexOfChild(scroll);
        parent.removeView(scroll);
        LinearLayout.LayoutParams stackLp = new LinearLayout.LayoutParams(
                slp.width, slp.height, slp.weight);
        stackLp.gravity = slp.gravity;
        stackLp.setMarginStart(slp.getMarginStart());
        stackLp.topMargin = slp.topMargin;
        stackLp.setMarginEnd(slp.getMarginEnd());
        stackLp.bottomMargin = slp.bottomMargin;
        FrameLayout stack = new FrameLayout(context);
        stack.setClipChildren(false);
        parent.addView(stack, Math.min(scrollIndex, parent.getChildCount()), stackLp);
        stack.addView(scroll, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT));
        stack.addView(host, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, hostHeight));
        // 内容起点 = 顶栏高度（不含渐隐区，布局与触摸区域保持不变）；
        // 滚动时内容会一直滑到状态栏之下（不再「消失」）
        scroll.setPadding(scroll.getPaddingLeft(),
                scroll.getPaddingTop() + barHeight,
                scroll.getPaddingRight(), scroll.getPaddingBottom());
        if (scroll instanceof ViewGroup) {
            ((ViewGroup) scroll).setClipToPadding(false);
        }
        if (activity instanceof BaseActivity) {
            // 顶栏材质与内容一起铺到状态栏之下：参考 App 的顶栏是「含状态栏的一整条」毛玻璃，
            // 且内容滑到状态栏位置时应被模糊穿过，而不是被滚动容器裁掉后「消失」。
            extendIntoStatusBar(activity, parent, host, toolbar, scroll, barHeight, fadeExt);
        }

        // 3. 玻璃层采样源 = 正在滚动的内容（不含顶栏自身，避免自采样反馈）
        glass.setSourceView(scroll);
        // ScrollView / NestedScrollView 会在绘制时对自身内容做 canvas 平移，
        // 软件绘制到降采样位图时顶部区域可能整块落在位图之外（表现为「只有蒙版、没有模糊」）。
        // 布局完成后改采其内容子 View：它不做平移，按窗口坐标对齐就能拿到正确画面。
        final View scrollRef2 = scroll;
        final BackdropBlurView glassRef = glass;
        final int[] srcAttempt = {0};
        Runnable bindSource = new Runnable() {
            @Override
            public void run() {
                View src = resolveBlurSource(scrollRef2);
                if (src == scrollRef2 && srcAttempt[0]++ < 5) {
                    // 内容子 View 还没完成测量：稍后重试，避免退回「滚动容器」导致采样为空
                    toolbar.postDelayed(this, 100L);
                    return;
                }
                glassRef.setSourceView(src);
            }
        };
        toolbar.postDelayed(bindSource, 80L);

        TextView titleView = findTitleView(toolbar);
        CouiCollapsingHeader header = new CouiCollapsingHeader(
                toolbar, glass, titleView, scroll, barHeight,
                TITLE_LIFT_DP * density, OVERSCROLL_MAX_DP * density);
        header.attachScrollListener();
        header.attachOverscrollTracking();
        toolbar.post(header::refresh);
    }

    /**
     * 选择模糊采样源。
     *
     * <p>{@code ScrollView / NestedScrollView} 在绘制时会对内容做 {@code canvas.translate(0, -scrollY)}，
     * 把这样的视图软件绘制到降采样位图时，玻璃所在区域可能整体落在位图之外，
     * 结果就是「只有一层蒙版、看不到模糊」。改采其内容子 View（不做平移），
     * 由 {@code BackdropBlurView} 按窗口坐标重新对齐即可得到正确画面。
     */
    @NonNull
    private static View resolveBlurSource(@NonNull View scroll) {
        if ((scroll instanceof android.widget.ScrollView
                || scroll instanceof androidx.core.widget.NestedScrollView)
                && scroll instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) scroll;
            if (group.getChildCount() > 0) {
                View child = group.getChildAt(0);
                if (child != null && child.getHeight() > 0) {
                    return child;
                }
            }
        }
        return scroll;
    }

    /**
     * 等 window insets 下发后，把状态栏高度交给顶栏接管：
     * 玻璃材质与滚动内容一起铺到屏幕顶边，滑动到状态栏时不再出现「内容消失」，
     * 顶栏也才呈现参考 App 那种「含状态栏的一整条毛玻璃」。
     *
     * <p>只在「顶栏所在容器就是页面根布局」时执行（此时根布局的顶部内边距只可能是状态栏），
     * 任何一步对不上都直接放弃，保持原有布局不动。
     */
    private static void extendIntoStatusBar(@NonNull Activity activity,
                                            @NonNull ViewGroup toolbarParent,
                                            @NonNull View host,
                                            @NonNull Toolbar toolbar,
                                            @NonNull View scroll,
                                            int barHeight,
                                            int fadeExt) {
        final int[] attempt = {0};
        Runnable extend = new Runnable() {
            @Override
            public void run() {
                View decorContent = activity.findViewById(android.R.id.content);
                if (!(decorContent instanceof ViewGroup)) {
                    return;
                }
                ViewGroup decorGroup = (ViewGroup) decorContent;
                View root = decorGroup.getChildCount() > 0 ? decorGroup.getChildAt(0) : null;
                if (root != toolbarParent) {
                    // 顶栏不在页面根布局里：接管状态栏内边距会破坏该页面的布局层级
                    return;
                }
                int statusTop = root.getPaddingTop();
                if (statusTop <= 0) {
                    // insets 尚未下发：稍后重试，绝不拿错误的 0 去扩展
                    if (attempt[0]++ < 8) {
                        toolbar.postDelayed(this, 50L);
                    }
                    return;
                }
                ((BaseActivity) activity).handOverTopInsetToContent();
                ViewGroup.LayoutParams hostLp = host.getLayoutParams();
                if (hostLp != null && hostLp.height != statusTop + barHeight + fadeExt) {
                    hostLp.height = statusTop + barHeight + fadeExt;
                    host.setLayoutParams(hostLp);
                }
                ViewGroup.LayoutParams tLp = toolbar.getLayoutParams();
                if (tLp instanceof FrameLayout.LayoutParams) {
                    FrameLayout.LayoutParams flp = (FrameLayout.LayoutParams) tLp;
                    if (flp.topMargin != statusTop) {
                        flp.topMargin = statusTop;
                        toolbar.setLayoutParams(flp);
                    }
                }
                // 内容起点随之下移一个状态栏高度，滚动时可一直滑到状态栏之下
                scroll.setPadding(scroll.getPaddingLeft(),
                        scroll.getPaddingTop() + statusTop,
                        scroll.getPaddingRight(), scroll.getPaddingBottom());
            }
        };
        toolbar.post(extend);
    }

    /** 找到 Toolbar 的导航按钮（返回箭头所在的 ImageButton）。 */
    @Nullable
    private static View findNavigationButton(@NonNull Toolbar toolbar) {
        for (int i = 0; i < toolbar.getChildCount(); i++) {
            View child = toolbar.getChildAt(i);
            if (child instanceof android.widget.ImageButton) {
                return child;
            }
        }
        return null;
    }

    /** 从主题解析统一顶栏高度（actionBarSize）。 */
    private static int resolveActionBarSize(@NonNull Context context) {
        android.util.TypedValue tv = new android.util.TypedValue();
        if (context.getTheme().resolveAttribute(
                androidx.appcompat.R.attr.actionBarSize, tv, true)) {
            return android.util.TypedValue.complexToDimensionPixelSize(
                    tv.data, context.getResources().getDisplayMetrics());
        }
        return Math.round(56f * context.getResources().getDisplayMetrics().density);
    }

    /** 找到 Toolbar 之后第一个可滚动控件（自身或后代）。 */
    @Nullable
    private static View findScrollableAfter(@NonNull ViewGroup parent, int toolbarIndex) {
        for (int i = toolbarIndex + 1; i < parent.getChildCount(); i++) {
            View child = parent.getChildAt(i);
            View found = findScrollable(child, 0);
            if (found != null) {
                return found;
            }
        }
        return null;
    }

    @Nullable
    private static View findScrollable(@Nullable View view, int depth) {
        if (view == null || depth > 3 || view.getVisibility() == View.GONE) {
            return null;
        }
        if (view instanceof RecyclerView
                || view instanceof androidx.core.widget.NestedScrollView
                || view instanceof android.widget.ScrollView) {
            return view;
        }
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) {
                View found = findScrollable(group.getChildAt(i), depth + 1);
                if (found != null) {
                    return found;
                }
            }
        }
        return null;
    }

    @Nullable
    private static TextView findTitleView(@NonNull Toolbar toolbar) {
        CharSequence title = toolbar.getTitle();
        if (title == null || title.length() == 0) {
            return null;
        }
        for (int i = 0; i < toolbar.getChildCount(); i++) {
            View child = toolbar.getChildAt(i);
            if (child instanceof TextView
                    && title.toString().contentEquals(((TextView) child).getText())) {
                return (TextView) child;
            }
        }
        return null;
    }

    private void attachScrollListener() {
        if (scrollView instanceof RecyclerView) {
            ((RecyclerView) scrollView).addOnScrollListener(new RecyclerView.OnScrollListener() {
                @Override
                public void onScrolled(@NonNull RecyclerView rv, int dx, int dy) {
                    refresh();
                }
            });
        } else {
            scrollView.setOnScrollChangeListener((v, scrollX, scrollY, oldX, oldY) -> refresh());
        }
    }

    private int scrollOffset() {
        if (scrollView instanceof RecyclerView) {
            // 用滚动容器自己统计的偏移：按首个子项高度估算会在不同 item 高度下跳变，
            // 表现为标题缩小与滑动位置不同步。
            return ((RecyclerView) scrollView).computeVerticalScrollOffset();
        }
        return scrollView.getScrollY();
    }

    private void refresh() {
        // 布局完成后确保采样源已切换到「不做 canvas 平移」的内容容器，
        // 否则玻璃位图里会是空的（只剩蒙版）
        bindBestSource();
        int offset = Math.max(0, scrollOffset());
        float raw = Math.min(1f, offset / (float) Math.max(1, barHeightPx));
        // smoothstep：起手柔和、末段收束，避免进度线性导致标题匀速收小的机械感
        float eased = raw * raw * (3f - 2f * raw);
        applyProgress(eased);
        // 关键：只要内容在滚动就必须重采样（markDirty 自身按帧合并）。
        // 过去把重采样放在「进度变化时」里，一旦滚过一个顶栏高度、进度恒为 1，
        // 位图就永久停在那一刻；随后位图随 dst 一起滑出玻璃区域，只剩一层蒙版色 ——
        // 这正是「看起来只有半透明、没有模糊」的真正原因。
        // 这里不再做 30fps 节流：慢速拖动时能少一帧过期背景，快速滑动时也不会漏采样。
        if (blur != null && (offset > 0 || overscrollPx != 0f)) {
            blur.markDirty();
        }
    }

    /** 尽量把采样源换成滚动容器的内容子 View（ScrollView 会给自身内容做 canvas 平移）。 */
    private void bindBestSource() {
        View want = resolveBlurSource(scrollView);
        if (want == scrollView) {
            return;
        }
        if (blur != null && blur.getSourceView() != want) {
            blur.setSourceView(want);
        }
    }

    private void applyProgress(float value) {
        if (Math.abs(value - progress) < 0.004f) {
            return;
        }
        progress = value;
        float alpha = Math.min(1f, value * 2.2f);
        if (blur != null) {
            // 玻璃材质比标题更早到位：内容刚滑到顶栏下方时就必须被完全遮住，
            // 否则半透明的早期阶段会露出下方仍清晰的文字。
            blur.setAlpha(alpha);
        }
        if (title != null) {
            float scale = 1f - (1f - TITLE_MIN_SCALE) * value;
            title.setPivotX(0f);
            title.setPivotY(title.getHeight());
            title.setScaleX(scale);
            title.setScaleY(scale);
            title.setTranslationY(-liftPx * value);
        }
    }

    /**
     * 顶部超限下拉联动：把「已经到底还继续下拉」的橡皮筋状态纳入模糊更新。
     *
     * <p>{@code NestedScrollView} 在顶部继续下拉时 {@code scrollY} 恒为 0，
     * 普通滚动回调完全收不到信号，模糊层就会在页面已经拉伸时保持静止。
     * 这里只读触摸事件（返回 false，不消费），把下拉距离折算成有界的模糊位移，
     * 松手后用动画平滑归零。
     */
    private void attachOverscrollTracking() {
        scrollView.setOnTouchListener((v, event) -> {
            switch (event.getActionMasked()) {
                case android.view.MotionEvent.ACTION_DOWN:
                    touchDownY = event.getY();
                    touchDownScroll = scrollOffset();
                    cancelOverscrollAnimator();
                    break;
                case android.view.MotionEvent.ACTION_MOVE: {
                    if (scrollOffset() > 0 || touchDownScroll > 0) {
                        // 已经滚走：普通滚动会驱动刷新，这里不接管
                        if (overscrollPx != 0f) {
                            setOverscroll(0f);
                        }
                        break;
                    }
                    float drag = event.getY() - touchDownY;
                    if (drag <= 0f) {
                        if (overscrollPx != 0f) {
                            setOverscroll(0f);
                        }
                        break;
                    }
                    // 双曲正切：起手跟手、越拉越沉，上限 overscrollMaxPx
                    float target = (float) (overscrollMaxPx
                            * Math.tanh(drag / (overscrollMaxPx * 2.4f)));
                    setOverscroll(target);
                    break;
                }
                case android.view.MotionEvent.ACTION_UP:
                case android.view.MotionEvent.ACTION_CANCEL:
                    animateOverscrollToZero();
                    break;
                default:
                    break;
            }
            return false;
        });
    }

    private void setOverscroll(float value) {
        float clamped = Math.max(0f, Math.min(overscrollMaxPx, value));
        if (Math.abs(clamped - overscrollPx) < 0.2f) {
            return;
        }
        overscrollPx = clamped;
        if (blur != null) {
            blur.setDrawOffsetY(clamped);
            blur.markDirty();
        }
    }

    private void animateOverscrollToZero() {
        if (overscrollPx == 0f) {
            return;
        }
        cancelOverscrollAnimator();
        android.animation.ValueAnimator animator =
                android.animation.ValueAnimator.ofFloat(overscrollPx, 0f);
        animator.setDuration(260L);
        animator.setInterpolator(new android.view.animation.DecelerateInterpolator(1.6f));
        animator.addUpdateListener(a -> setOverscroll((float) a.getAnimatedValue()));
        animator.start();
        overscrollAnimator = animator;
    }

    private void cancelOverscrollAnimator() {
        if (overscrollAnimator != null) {
            overscrollAnimator.cancel();
            overscrollAnimator = null;
        }
    }
}
