package com.auramusic.wiki.classic;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffXfermode;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.os.SystemClock;
import android.util.AttributeSet;
import android.view.View;
import android.view.ViewTreeObserver;

import androidx.annotation.Nullable;

/**
 * 底栏「亚克力 / 液态玻璃」背景模糊层。
 *
 * <p>Android 没有提供「模糊某个 View <b>背后</b>内容」的公开 API
 * （{@code RenderEffect} 模糊的是视图自身的内容，{@code Window#setBackgroundBlurRadius}
 * 模糊的是窗口背后的壁纸）。因此这里采用业界通行的自绘方案：
 * <ol>
 *   <li>把底栏背后的内容源视图（{@code source}）整体绘制到一张<b>降采样</b>位图上
 *       （默认 1/6 边长，内存开销极小）；</li>
 *   <li>对这张小位图做两到三轮盒式模糊（盒式模糊近似高斯，视觉上足够柔和）；</li>
 *   <li>绘制时按自身在源视图中的位置裁出对应区域、放大铺满，并叠加一层
 *       MD3 表面色蒙版，得到「亚克力 / 液态玻璃」的通透观感。</li>
 * </ol>
 *
 * <p>性能约束：模糊半径按降采样比例折算，因此小位图上的邻居采样即可覆盖大范围；
 * 滚动过程中的刷新由 {@link #markDirty()} 节流（默认 60ms 一次），避免每帧重建位图。
 *
 * <p>降级：{@link #STYLE_NONE} 时本视图不绘制任何内容，底栏由不透明表面色承载，
 * 因此任何机型、任何系统版本都不会出现「模糊不可用导致看不清」的问题。
 */
public class BackdropBlurView extends View {

    /** 不开启模糊：底栏改用不透明表面色 */
    public static final int STYLE_NONE = 0;
    /** 亚克力：中等模糊 + 较高不透明度，接近系统「亚克力」材质 */
    public static final int STYLE_ACRYLIC = 1;
    /** 液态玻璃：更强模糊 + 更高通透度 + 高光描边 */
    public static final int STYLE_LIQUID = 2;

    /** 降采样倍数：6 表示位图边长为源视图的 1/6 */
    private static final int DOWNSCALE = 6;
    /**
     * 采样区域外扩（dp）。
     *
     * <p>三个作用：
     * <ol>
     *   <li><b>边缘均匀</b>：盒式模糊在图像边界会做夹取（clamp），若采样区正好等于玻璃层，
     *       四条边会出现明显的「变硬」带，观感就是模糊不均匀；</li>
     *   <li><b>快速滚动余量</b>：快速滑动时一帧内内容可移动上百像素，外扩不足就会在
     *       玻璃边缘露出上一帧未覆盖的清晰内容；</li>
     *   <li><b>超限位移余量</b>：外扩出来的部分作为绘制阶段的位移缓冲
     *       （下拉 / 回弹 / overscroll），不需要逐帧重采样。</li>
     * </ol>
     */
    private static final int BLUR_MARGIN_DP = 24;
    /** 位图保护上限（像素），异常大的采样区域不做模糊以免 OOM */
    private static final int MAX_SOURCE_PIXELS = 8_000_000;

    private final Paint bitmapPaint = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.DITHER_FLAG);
    private final Paint strokePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    /** 蒙版：上浅下深的纵向渐变，让玻璃有「受光面」，而不是一块平涂色 */
    private final Paint tintPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    /** 顶部柔光（仅液态玻璃），模拟玻璃受光后的高光带 */
    private final Paint sheenPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    @Nullable
    private Shader tintShader;
    @Nullable
    private Shader rimShader;
    private int shaderKey;
    private final Path clipPath = new Path();
    private final RectF clipRect = new RectF();
    private final RectF rimRect = new RectF();
    private final Rect dstRect = new Rect();
    private final int[] selfLocation = new int[2];
    private final int[] sourceLocation = new int[2];
    private final Runnable refreshRunnable = this::refresh;

    @Nullable
    private View source;
    /** 已注册滚动监听的视图树（换源 / 销毁时摘除） */
    @Nullable
    private ViewTreeObserver observedTree;
    private final ViewTreeObserver.OnScrollChangedListener scrollChangedListener = this::markDirty;
    @Nullable
    private Bitmap backdrop;
    @Nullable
    private Canvas backdropCanvas;

    private int glassStyle = STYLE_NONE;
    private int cornerRadiusPx;
    /**
     * 模糊半径（dp，原图像素尺度）。
     *
     * <p>与 Backdrop 的 {@code blur(radius)} 对应：值为负数时按样式取默认值
     * （液态 18dp、亚克力 12dp）。模糊在降采样位图上执行，这里按降采样比例折算，
     * 因此无论位图多小，视觉模糊半径都与这里一致。
     */
    private float blurRadiusDp = -1f;
    /**
     * 背景饱和度（vibrancy）。
     *
     * <p>与 Backdrop 的 {@code vibrancy()} 对应：1 = 原样，1.5 = 官方默认。
     * 只作用于模糊后的背景，不改变玻璃表面色与前景图标。
     */
    private float saturation = 1f;
    /**
     * 顶部裁掉的像素：底栏收起时把玻璃层上方多出来的那一条藏起来。
     *
     * <p>用裁剪而不是改布局高度：改高度会让采样位图重新分配，动画期间每帧重建
     * 就会出现「一层纯蒙版色」的闪现。
     */
    private int topInsetPx;
    private int tintColor = Color.TRANSPARENT;
    private int rimColor = Color.TRANSPARENT;
    /**
     * 采样位图的底色。
     *
     * <p>很多页面的背景色画在<b>上层容器</b>（根布局）而不是被采样的内容视图上，
     * 直接绘制内容视图会得到一张整块透明的位图 —— 模糊结果为空，画面上只剩蒙版，
     * 看起来就是「明显的半透明、没有模糊」。先铺一层页面表面色再叠内容，
     * 位图才与屏幕上真正看到的东西一致。
     */
    private int baseColor = Color.TRANSPARENT;
    /** 是否绘制液态玻璃的棱边描边：顶栏这类需要与内容无缝衔接的整条材质应关闭 */
    private boolean rimVisible = true;
    /**
     * 底边渐隐高度（px）。
     *
     * <p>顶栏是一条横贯屏幕的材质，若在底边直接结束，会看到一条「模糊 / 清晰」的硬切边，
     * 观感就是一条分割线。让材质在最后一段内渐隐到透明，边界才与内容自然融合。
     */
    private int bottomFadePx;
    @Nullable
    private Shader fadeShader;
    private final Paint fadePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private static final PorterDuffXfermode DST_IN_XFERMODE =
            new PorterDuffXfermode(PorterDuff.Mode.DST_IN);
    private int fadeKey;
    /**
     * 局部透镜（Lens）：按钮形变时，按钮覆盖区域从同一张位图里放大偏移取样。
     *
     * <p>这是「按钮与背景协调」的关键：不再给按钮单独做一层模糊（会出现两层材质叠加、
     * 边缘可见接缝），而是让按钮窗口看到的是同一份背景的放大版本，
     * 视觉上按钮与周围玻璃是同一块材质，只是被手指「捏」出了形变。
     */
    private boolean lensEnabled;
    private float lensCx;
    private float lensCy;
    private float lensRadius;
    private float lensScaleX = 1f;
    private float lensScaleY = 1f;
    @Nullable
    private View lensTarget;
    private final Path lensPath = new Path();
    private final Paint lensSurfacePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private boolean refreshScheduled;
    /** 本次采样在源视图中的区域（源本地坐标，已含外扩） */
    private final Rect regionRect = new Rect();
    /** 模糊像素缓冲，复用避免每帧产生大对象、触发 GC 抖动 */
    private int[] pixelsBuf;
    private int[] tempBuf;
    /** 绘制阶段的纵向视觉位移（px）：用于跟随下拉 / 回弹，不触发重采样 */
    private float drawOffsetY;
    /** 过渡跟随的截止时间戳（毫秒），期间按帧重采样 */
    private long followUntil;
    /** 跟随期间的最近一次采样时间：限制在约 30fps，把帧预算留给弹簧动效 */
    private long lastFollowCapture;
    private final Runnable followRunnable = new Runnable() {
        @Override
        public void run() {
            long now = SystemClock.uptimeMillis();
            if (now > followUntil) {
                return;
            }
            if (now - lastFollowCapture >= 32L) {
                lastFollowCapture = now;
                markDirty();
            }
            postOnAnimation(this);
        }
    };

    public BackdropBlurView(Context context) {
        this(context, null);
    }

    public BackdropBlurView(Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        setWillNotDraw(false);
        // 玻璃层纯装饰：不拦截触摸、不参与无障碍焦点
        setClickable(false);
        setFocusable(false);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
    }

    // ------------------------------------------------------------------
    // 配置
    // ------------------------------------------------------------------

    /**
     * 设置被模糊的内容源（底栏背后真正滚动的那块内容）。
     *
     * <p>切换来源时<b>不立即回收</b>旧位图：回收后到下一帧重采样之间会只剩一层蒙版色，
     * 观感上就是「切换页面时模糊突然衰减一下又恢复」。保留旧位图并在下一帧覆盖，
     * 最多只有一帧轻微失真的模糊，不会有闪断。
     */
    public void setSourceView(@Nullable View view) {
        if (source == view) {
            return;
        }
        source = view;
        observeSourceScroll(view);
        cancelScheduledRefresh();
        drawOffsetY = 0f;
        if (view == null || glassStyle == STYLE_NONE) {
            recycle();
            invalidate();
            return;
        }
        markDirty();
    }

    /**
     * 监听采样源视图树内的任何滚动（含 RecyclerView / ScrollView / NestedScrollView）。
     *
     * <p>这是 Views 版 {@code layerBackdrop} 的「内容变化 → 背景失效」通知：
     * 过去依赖各页面手动调用 {@link #markDirty()}，一旦某个列表滚动没有接线，
     * 模糊位图就会停在旧内容上，随绘制偏移滑出玻璃区域后只剩蒙版色。
     */
    private void observeSourceScroll(@Nullable View view) {
        if (observedTree != null && observedTree.isAlive()) {
            try {
                observedTree.removeOnScrollChangedListener(scrollChangedListener);
            } catch (Throwable ignored) {
                // 视图树已销毁，忽略
            }
        }
        observedTree = null;
        if (view == null) {
            return;
        }
        ViewTreeObserver tree = view.getViewTreeObserver();
        if (tree.isAlive()) {
            tree.addOnScrollChangedListener(scrollChangedListener);
            observedTree = tree;
        }
    }

    /** 当前采样源（供外部在布局完成后复查是否需要切换）。 */
    @Nullable
    public View getSourceView() {
        return source;
    }

    /** 设置玻璃样式与配色；{@code STYLE_NONE} 时停止一切绘制与位图分配 */
    public void setGlassStyle(int style, int tint, int rim) {
        boolean changed = glassStyle != style;
        glassStyle = style;
        tintColor = tint;
        rimColor = rim;
        shaderKey = 0;
        if (style == STYLE_NONE) {
            cancelScheduledRefresh();
            recycle();
        } else if (changed) {
            // 样式变化会改变模糊轮数，下一帧重新采样即可。
            markDirty();
        }
        invalidate();
    }

    public int getGlassStyle() {
        return glassStyle;
    }

    /** 圆角半径（px），需与底栏外壳保持一致 */
    public void setCornerRadiusPx(int radius) {
        if (cornerRadiusPx != radius) {
            cornerRadiusPx = radius;
            invalidate();
        }
    }

    /** 顶部裁掉的像素（px）：只影响绘制，不改变采样位图，可逐帧变化 */
    public void setTopInsetPx(int inset) {
        int clamped = Math.max(0, inset);
        if (topInsetPx != clamped) {
            topInsetPx = clamped;
            invalidate();
        }
    }

    /**
     * 是否绘制液态玻璃棱边。
     *
     * <p>底栏 / 弹出菜单需要一圈清晰的玻璃棱边；而顶栏是一条横贯屏幕的材质，
     * 画上棱边会在底边形成一条突兀的横向亮线（看起来像分割线），因此顶栏关闭它。
     */
    public void setRimVisible(boolean visible) {
        if (rimVisible != visible) {
            rimVisible = visible;
            invalidate();
        }
    }

    /** 底边渐隐高度（px）：0 表示不做渐隐（默认） */
    public void setBottomFadePx(int px) {
        int clamped = Math.max(0, px);
        if (bottomFadePx != clamped) {
            bottomFadePx = clamped;
            fadeKey = 0;
            invalidate();
        }
    }

    /**
     * 设置按钮形变透镜的目标视图（通常是顶栏圆形返回按钮）。
     *
     * <p>绘制时直接读取目标当前的 scale / translation 并与同一帧的玻璃一起合成，
     * 保证按钮与背景永远同步，不需要额外的动画回调，也不会有「按钮动了、背景没动」的割裂。
     */
    public void setLensTarget(@Nullable View target) {
        if (lensTarget != target) {
            lensTarget = target;
            lensEnabled = false;
            invalidate();
        }
    }

    /** 根据透镜目标当前状态刷新局部透镜参数（每帧绘制前调用一次） */
    private void syncLens() {
        View target = lensTarget;
        if (target == null || !target.isShown() || target.getWidth() <= 0) {
            lensEnabled = false;
            return;
        }
        float sx = target.getScaleX();
        float sy = target.getScaleY();
        boolean active = Math.abs(sx - 1f) > 0.002f || Math.abs(sy - 1f) > 0.002f
                || Math.abs(target.getTranslationX()) > 0.3f
                || Math.abs(target.getTranslationY()) > 0.3f;
        if (!active) {
            lensEnabled = false;
            return;
        }
        getLocationInWindow(selfLocation);
        target.getLocationInWindow(sourceLocation);
        lensCx = sourceLocation[0] - selfLocation[0] + target.getWidth() * sx / 2f;
        lensCy = sourceLocation[1] - selfLocation[1] + target.getHeight() * sy / 2f;
        lensRadius = Math.min(target.getWidth(), target.getHeight()) / 2f;
        lensScaleX = sx;
        lensScaleY = sy;
        lensEnabled = true;
    }

    /**
     * 设置采样位图的底色（通常是页面表面色）。
     *
     * <p>内容视图自身是透明的（背景画在更上层容器）时，必须由本方法补齐底色，
     * 否则采样位图整块透明，模糊出来是空的，只剩一层蒙版色。
     */
    public void setBackdropBaseColor(int color) {
        if (baseColor != color) {
            baseColor = color;
            markDirty();
        }
    }

    /** 模糊半径（dp）：与 Backdrop 的 {@code blur(radius)} 同义，负值表示用样式默认值 */
    public void setBlurRadiusDp(float radiusDp) {
        if (blurRadiusDp != radiusDp) {
            blurRadiusDp = radiusDp;
            markDirty();
        }
    }

    /** 背景饱和度（vibrancy）：1 = 原样，1.5 ≈ Backdrop 的 {@code vibrancy()} */
    public void setSaturation(float value) {
        float clamped = Math.max(0f, Math.min(2f, value));
        if (saturation != clamped) {
            saturation = clamped;
            bitmapPaint.setColorFilter(saturation == 1f ? null
                    : new android.graphics.ColorMatrixColorFilter(
                    saturationMatrix(clamped)));
            invalidate();
        }
    }

    /** 饱和度 3x3 色彩矩阵（保持亮度权重、只放大色度，避免整体过曝） */
    private static float[] saturationMatrix(float s) {
        final float lr = 0.213f;
        final float lg = 0.715f;
        final float lb = 0.072f;
        return new float[]{
                (1 - s) * lr + s, (1 - s) * lg, (1 - s) * lb, 0, 0,
                (1 - s) * lr, (1 - s) * lg + s, (1 - s) * lb, 0, 0,
                (1 - s) * lr, (1 - s) * lg, (1 - s) * lb + s, 0, 0,
                0, 0, 0, 1, 0};
    }

    /**
     * 实际绘制区域的顶边（px）。
     *
     * <p>裁剪量必须限制在当前高度之内：底栏样式切换时会先读旧高度，
     * 越界的裁剪会把整块玻璃裁掉。
     */
    private int drawTop() {
        return Math.min(topInsetPx, Math.max(0, getHeight() - 1));
    }

    /**
     * 设置绘制阶段的纵向位移（px）。
     *
     * <p>下拉 / 回弹时内容在屏幕上有位移但 {@code scrollY} 不变。这里<b>只平移已采样的模糊位图</b>，
     * 不触发重采样：既能让模糊与超限动画同步，又不会额外占用主线程帧预算。
     * 可平移的范围由采样外扩量（{@link #BLUR_MARGIN_PX}）保证，不会露出空白。
     */
    public void setDrawOffsetY(float offset) {
        if (Math.abs(drawOffsetY - offset) < 0.5f) {
            return;
        }
        drawOffsetY = offset;
        invalidate();
    }

    /** 当前绘制位移（px），供外部做回弹动画时取起点 */
    public float getDrawOffsetY() {
        return drawOffsetY;
    }

    /**
     * 在一段时间内按帧跟随重采样（页面切换等连续变化场景）。
     *
     * <p>交叉淡入淡出期间，底栏背后的合成结果每帧都在变；若只在切换开始采样一次，
     * 新页面完全显现前模糊会一直停在旧内容上，表现为「模糊滞后出现」。
     */
    public void followFor(long durationMs) {
        if (glassStyle == STYLE_NONE) {
            return;
        }
        followUntil = SystemClock.uptimeMillis() + Math.max(0L, durationMs);
        lastFollowCapture = 0L;
        removeCallbacks(followRunnable);
        postOnAnimation(followRunnable);
    }

    // ------------------------------------------------------------------
    // 刷新调度
    // ------------------------------------------------------------------

    /** 立即重建模糊位图（布局变化、页面切换等低频场景使用） */
    public void refresh() {
        cancelScheduledRefresh();
        if (glassStyle == STYLE_NONE) {
            recycle();
            postInvalidateOnAnimation();
            return;
        }
        capture();
        postInvalidateOnAnimation();
    }

    /**
     * 按帧刷新：相当于 Web 里的 requestAnimationFrame。
     *
     * <p>滚动、输入法联动、页面切换时只把重建任务挂到下一帧，保证同一帧内无论收到多少次
     * 位置变化通知，都只重采样一次；同时限制最小间隔（约 30fps），避免软件重绘占满主线程，
     * 保证滚动超限 / 回弹动画始终有帧预算可用。
     */
    public void markDirty() {
        if (glassStyle == STYLE_NONE || refreshScheduled) {
            return;
        }
        // 每帧最多重采样一次：统一挂到下一帧的动画回调上，避免「延迟 16ms + 帧对齐」
        // 造成的 16/33ms 交替，观感上就是模糊刷新时快时慢。
        refreshScheduled = true;
        postOnAnimation(refreshRunnable);
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        // 视图树可能在分离期间被重建，重新挂上滚动监听，保证换页回来仍能跟随
        if (observedTree == null) {
            observeSourceScroll(source);
        }
    }

    @Override
    protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        cancelScheduledRefresh();
        removeCallbacks(followRunnable);
        followUntil = 0L;
        observeSourceScroll(null);
        recycle();
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        if (w != oldw || h != oldh) {
            // 尺寸变化（页面选择器展开 / 底栏样式切换）时立刻重采样：
            // 只 markDirty 会把旧位图拉伸着画一帧，观感上就是「闪一下」。
            refresh();
        }
    }

    private void cancelScheduledRefresh() {
        refreshScheduled = false;
        removeCallbacks(refreshRunnable);
    }

    private void recycle() {
        if (backdrop != null) {
            Bitmap old = backdrop;
            backdrop = null;
            if (backdropCanvas != null) {
                backdropCanvas.setBitmap(null);
            }
            try {
                if (!old.isRecycled()) {
                    old.recycle();
                }
            } catch (Throwable ignored) {
                // 回收失败无需处理
            }
        }
    }

    // ------------------------------------------------------------------
    // 采样与模糊
    // ------------------------------------------------------------------

    private void capture() {
        View src = source;
        int viewWidth = getWidth();
        int viewHeight = getHeight();
        // 淡出 / 不可见时不做任何采样与模糊：顶栏玻璃在常态下 alpha = 0，
        // 若仍按帧重建位图，会在滚动与页面加载期间白白占用主线程帧预算。
        if (getAlpha() <= 0.01f || getVisibility() != VISIBLE) {
            return;
        }
        if (src == null || viewWidth <= 0 || viewHeight <= 0
                || src.getWidth() <= 0 || src.getHeight() <= 0) {
            return;
        }
        getLocationInWindow(selfLocation);
        src.getLocationInWindow(sourceLocation);
        int left = selfLocation[0] - sourceLocation[0];
        int top = selfLocation[1] - sourceLocation[1];
        int margin = Math.round(BLUR_MARGIN_DP * getResources().getDisplayMetrics().density);
        // 采样区域 = 玻璃层矩形 + 外扩。外扩部分既参与模糊（消除边缘夹取造成的「硬边」），
        // 也作为绘制阶段快速位移 / 超限位移的缓冲。
        int l = clamp(left - margin, 0, src.getWidth());
        int t = clamp(top - margin, 0, src.getHeight());
        int r = clamp(left + viewWidth + margin, 0, src.getWidth());
        int b = clamp(top + viewHeight + margin, 0, src.getHeight());
        int regionWidth = r - l;
        int regionHeight = b - t;
        if (regionWidth <= 0 || regionHeight <= 0) {
            return;
        }
        if ((long) regionWidth * regionHeight > MAX_SOURCE_PIXELS) {
            recycle();
            return;
        }
        regionRect.set(l, t, r, b);

        int w = Math.max(1, regionWidth / DOWNSCALE);
        int h = Math.max(1, regionHeight / DOWNSCALE);
        if (backdrop == null || backdrop.getWidth() != w || backdrop.getHeight() != h) {
            recycle();
            try {
                backdrop = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
            } catch (OutOfMemoryError e) {
                backdrop = null;
                return;
            }
            backdropCanvas = new Canvas(backdrop);
        }
        if (backdropCanvas == null) {
            return;
        }
        backdrop.eraseColor(Color.TRANSPARENT);
        int save = backdropCanvas.save();
        // 内容视图自身透明时（背景画在更上层容器），先铺一层页面表面色：
        // 否则位图整块透明，模糊结果为「空」，观感就是只有一层半透明蒙版。
        if (Color.alpha(baseColor) > 0) {
            backdropCanvas.drawColor(baseColor);
        }
        // 只采样玻璃层及其外扩区域，而不是整页内容：位图尺寸只和底栏区域相关
        backdropCanvas.scale((float) w / regionWidth, (float) h / regionHeight);
        // 平移必须使用「裁剪后的采样区左上角」：玻璃位于源视图顶部之外时 top 为负，
        // 若直接用未裁剪的 top 平移，绘制会整体错位，位图里只剩透明像素（表现为只有蒙版没有模糊）。
        backdropCanvas.translate(-regionRect.left, -regionRect.top);
        try {
            src.draw(backdropCanvas);
        } catch (Throwable t1) {
            recycle();
            return;
        } finally {
            try {
                backdropCanvas.restoreToCount(save);
            } catch (Throwable ignored) {
                // 忽略
            }
        }
        boolean liquid = glassStyle == STYLE_LIQUID;
        // 模糊半径以「原图像素」为单位给出，这里按降采样比例折算到位图半径，
        // 保证不同密度的机型、不同大小的玻璃层得到一致的视觉模糊。
        // 半径不能超过位图高度的一半，否则会把整条顶栏糊成均匀色块。
        int defaultDp = liquid ? 9 : 6;
        float radiusDp = blurRadiusDp > 0f ? blurRadiusDp : defaultDp;
        int radius = Math.max(1, Math.round(
                radiusDp * getResources().getDisplayMetrics().density / DOWNSCALE));
        // 半径不能超过位图短边的一半，否则会把整条顶栏 / 底栏糊成均匀色块。
        radius = Math.min(radius, Math.max(1, Math.min(w, h) / 2));
        boxBlur(backdrop, liquid ? 3 : 2, radius);
    }

    /**
     * 盒式模糊（就地修改）。横竖各扫一遍为一轮，两轮即可近似高斯，
     * 由于位图已被降采样，单轮成本为 O(像素数)，整体非常轻量。
     *
     * <p>像素缓冲复用为成员变量：60fps 下每帧分配两个 int[] 会造成持续 GC，
     * 表现为掉帧与「模糊刷新不匀」。
     */
    private void boxBlur(Bitmap bitmap, int rounds, int radius) {
        int w = bitmap.getWidth();
        int h = bitmap.getHeight();
        int size = w * h;
        if (pixelsBuf == null || pixelsBuf.length != size) {
            pixelsBuf = new int[size];
            tempBuf = new int[size];
        }
        bitmap.getPixels(pixelsBuf, 0, w, 0, 0, w, h);
        for (int i = 0; i < rounds; i++) {
            blurHorizontal(pixelsBuf, tempBuf, w, h, radius);
            blurVertical(tempBuf, pixelsBuf, w, h, radius);
        }
        bitmap.setPixels(pixelsBuf, 0, w, 0, 0, w, h);
    }

    private static void blurHorizontal(int[] in, int[] out, int w, int h, int radius) {
        int window = radius * 2 + 1;
        for (int y = 0; y < h; y++) {
            int row = y * w;
            int a = 0;
            int r = 0;
            int g = 0;
            int b = 0;
            for (int i = -radius; i <= radius; i++) {
                int c = in[row + clamp(i, 0, w - 1)];
                a += (c >>> 24) & 0xFF;
                r += (c >> 16) & 0xFF;
                g += (c >> 8) & 0xFF;
                b += c & 0xFF;
            }
            for (int x = 0; x < w; x++) {
                out[row + x] = ((a / window) << 24) | ((r / window) << 16)
                        | ((g / window) << 8) | (b / window);
                int leave = in[row + clamp(x - radius, 0, w - 1)];
                int enter = in[row + clamp(x + radius + 1, 0, w - 1)];
                a += ((enter >>> 24) & 0xFF) - ((leave >>> 24) & 0xFF);
                r += ((enter >> 16) & 0xFF) - ((leave >> 16) & 0xFF);
                g += ((enter >> 8) & 0xFF) - ((leave >> 8) & 0xFF);
                b += (enter & 0xFF) - (leave & 0xFF);
            }
        }
    }

    private static void blurVertical(int[] in, int[] out, int w, int h, int radius) {
        int window = radius * 2 + 1;
        for (int x = 0; x < w; x++) {
            int a = 0;
            int r = 0;
            int g = 0;
            int b = 0;
            for (int i = -radius; i <= radius; i++) {
                int c = in[clamp(i, 0, h - 1) * w + x];
                a += (c >>> 24) & 0xFF;
                r += (c >> 16) & 0xFF;
                g += (c >> 8) & 0xFF;
                b += c & 0xFF;
            }
            for (int y = 0; y < h; y++) {
                out[y * w + x] = ((a / window) << 24) | ((r / window) << 16)
                        | ((g / window) << 8) | (b / window);
                int leave = in[clamp(y - radius, 0, h - 1) * w + x];
                int enter = in[clamp(y + radius + 1, 0, h - 1) * w + x];
                a += ((enter >>> 24) & 0xFF) - ((leave >>> 24) & 0xFF);
                r += ((enter >> 16) & 0xFF) - ((leave >> 16) & 0xFF);
                g += ((enter >> 8) & 0xFF) - ((leave >> 8) & 0xFF);
                b += (enter & 0xFF) - (leave & 0xFF);
            }
        }
    }

    private static int clamp(int value, int min, int max) {
        return value < min ? min : (value > max ? max : value);
    }

    // ------------------------------------------------------------------
    // 绘制
    // ------------------------------------------------------------------

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        if (glassStyle == STYLE_NONE || getWidth() <= 0 || getHeight() <= 0) {
            return;
        }
        if (backdrop == null || backdrop.isRecycled() || backdropCanvas == null) {
            // 尚未完成首次采样：至少保证有表面色垫底，避免出现空洞
            drawTint(canvas);
            return;
        }
        View src = source;
        if (src == null) {
            drawTint(canvas);
            return;
        }
        getLocationInWindow(selfLocation);
        src.getLocationInWindow(sourceLocation);
        int viewLeft = selfLocation[0] - sourceLocation[0];
        int viewTop = selfLocation[1] - sourceLocation[1];
        // 采样区自带外扩，因此位图绘制范围可以略大于自身；
        // 位移量受外扩余量约束，保证任何偏移下都不会露出空白。
        int maxDown = Math.max(0, viewTop - regionRect.top);
        int maxUp = Math.max(0, regionRect.bottom - (viewTop + getHeight()));
        float offset = Math.max(-maxUp, Math.min(maxDown, drawOffsetY));
        dstRect.set(regionRect.left - viewLeft,
                regionRect.top - viewTop + Math.round(offset),
                regionRect.right - viewLeft,
                regionRect.bottom - viewTop + Math.round(offset));

        int save = applyClip(canvas);
        syncLens();
        // 底边渐隐：把「模糊背景 + 表面色」一起按纵向 alpha 遮罩衰减，
        // 材质与下方清晰内容之间不再出现一条硬切边。
        int fade = Math.min(bottomFadePx, Math.max(0, getHeight() - drawTop()));
        int layer = fade > 0 ? canvas.saveLayer(null, null) : save;
        canvas.drawBitmap(backdrop, null, dstRect, bitmapPaint);
        ensureShaders(getHeight());
        if (tintShader != null) {
            canvas.drawRect(0f, drawTop(), getWidth(), getHeight(), tintPaint);
        } else {
            canvas.drawColor(tintColor, PorterDuff.Mode.SRC_OVER);
        }
        if (lensEnabled && lensRadius > 0f) {
            drawLens(canvas);
        }
        if (layer != save) {
            ensureFadeShader(fade);
            if (fadeShader != null) {
                fadePaint.setShader(fadeShader);
                fadePaint.setXfermode(DST_IN_XFERMODE);
                canvas.drawRect(0f, getHeight() - fade, getWidth(), getHeight(), fadePaint);
                fadePaint.setXfermode(null);
            }
            canvas.restoreToCount(layer);
        }
        if (glassStyle == STYLE_LIQUID) {
            int top = drawTop();
            // 顶部柔光带：让玻璃有明确的受光方向（Expressive 材质的关键观感）
            canvas.drawRect(0f, top, getWidth(),
                    top + Math.max(1f, (getHeight() - top) * 0.55f), sheenPaint);
        }
        if (glassStyle == STYLE_LIQUID && rimVisible) {
            int top = drawTop();
            // 液态玻璃：自上而下渐隐的细描边，模拟玻璃棱边。
            // 描边必须内缩半个线宽，否则一半落在裁剪区外，看起来像一条断掉的直线；
            // 也不复用 clipRect —— 圆角为 0 时它不会被更新，会留下上一次的矩形（轴线矩形）。
            float strokeWidth = getResources().getDisplayMetrics().density;
            strokePaint.setStrokeWidth(strokeWidth);
            float half = strokeWidth / 2f;
            rimRect.set(half, top + half, getWidth() - half, getHeight() - half);
            strokePaint.setStyle(Paint.Style.STROKE);
            strokePaint.setShader(rimShader);
            if (rimShader == null) {
                strokePaint.setColor(rimColor);
            }
            canvas.drawRoundRect(rimRect, cornerRadiusPx, cornerRadiusPx, strokePaint);
            strokePaint.setShader(null);
        }
        canvas.restoreToCount(save);
    }

    /**
     * 绘制按钮透镜：在同一张已模糊位图上做「绕按钮中心的放大 + 跟随位移」，
     * 让按钮形变时其覆盖区域的背景同步形变，而不是按钮单独动、背景纹丝不动。
     */
    private void drawLens(Canvas canvas) {
        float cx = lensCx;
        float cy = lensCy;
        int layer = canvas.saveLayer(null, null);
        lensPath.reset();
        lensPath.addCircle(cx, cy, lensRadius, Path.Direction.CW);
        canvas.clipPath(lensPath);
        // 放大系数略强于按钮自身缩放，形变才「看得出来但不夸张」
        float ex = 1f + (lensScaleX - 1f) * 1.6f;
        float ey = 1f + (lensScaleY - 1f) * 1.6f;
        canvas.translate(cx, cy);
        canvas.scale(ex, ey);
        canvas.translate(-cx, -cy);
        if (backdrop != null && !backdrop.isRecycled()) {
            canvas.drawBitmap(backdrop, null, dstRect, bitmapPaint);
        }
        canvas.restoreToCount(layer);
        // 透镜表面：极淡的一层白，让按钮区域比周围材质略「亮」一点点，
        // 仍然能看清背后的模糊，不会变成不透明圆块
        lensSurfacePaint.setStyle(Paint.Style.FILL);
        lensSurfacePaint.setColor(0x14FFFFFF);
        canvas.drawCircle(cx, cy, lensRadius, lensSurfacePaint);
    }

    /** 底边渐隐遮罩：不透明 → 透明，用于把材质边缘融进内容 */
    private void ensureFadeShader(int fade) {
        // 渐隐高度为 0（或尚未测量出高度）时不需要遮罩：
        // LinearGradient 的起止点重合会抛 IllegalArgumentException
        if (fade <= 0 || getHeight() <= 0) {
            fadeShader = null;
            fadeKey = 0;
            return;
        }
        int key = (getWidth() * 31 + getHeight()) * 31 + fade;
        if (fadeKey == key && fadeShader != null) {
            return;
        }
        fadeKey = key;
        fadeShader = new LinearGradient(0f, getHeight() - fade, 0f, getHeight(),
                0xFFFFFFFF, 0x00FFFFFF, Shader.TileMode.CLAMP);
    }

    private void drawTint(Canvas canvas) {
        int save = applyClip(canvas);
        ensureShaders(getHeight());
        if (tintShader != null) {
            canvas.drawRect(0f, 0f, getWidth(), getHeight(), tintPaint);
        } else {
            canvas.drawColor(tintColor, PorterDuff.Mode.SRC_OVER);
        }
        canvas.restoreToCount(save);
    }

    /**
     * 构建材质所需的纵向渐变（随高度 / 配色变化时重建一次，不在每帧创建对象）。
     *
     * <p>蒙版顶部略通透、底部更实：既保留「透出内容」的玻璃感，又保证底栏图标
     * 始终有足够对比度；液态玻璃额外叠一层顶部柔光与渐隐棱边。
     */
    private void ensureShaders(int height) {
        int key = (height * 31 + tintColor) * 31 + rimColor + glassStyle * 7;
        if (shaderKey == key && tintShader != null) {
            return;
        }
        if (height <= 0) {
            return;
        }
        shaderKey = key;
        tintShader = new LinearGradient(0f, 0f, 0f, height,
                fadeAlpha(tintColor, 0.86f), tintColor, Shader.TileMode.CLAMP);
        tintPaint.setShader(tintShader);
        if (glassStyle == STYLE_LIQUID) {
            rimShader = new LinearGradient(0f, 0f, 0f, height,
                    rimColor, fadeAlpha(rimColor, 0.16f), Shader.TileMode.CLAMP);
            sheenPaint.setShader(new LinearGradient(0f, 0f, 0f,
                    Math.max(1f, height * 0.55f),
                    fadeAlpha(Color.WHITE, 0.07f), Color.TRANSPARENT, Shader.TileMode.CLAMP));
        } else {
            rimShader = null;
            sheenPaint.setShader(null);
        }
    }

    /** 按系数缩放颜色自身的 alpha（用于同一配色的明暗/浓淡派生） */
    private static int fadeAlpha(int color, float factor) {
        int alpha = Math.round(((color >>> 24) & 0xFF) * Math.max(0f, Math.min(1f, factor)));
        return (color & 0x00FFFFFF) | (alpha << 24);
    }

    private int applyClip(Canvas canvas) {
        int save = canvas.save();
        // 顶边可能被裁掉一截（底栏收起），圆角要按剩下的区域重新算，
        // 否则上圆角会跟着被裁掉一半、变成直角
        clipRect.set(0f, drawTop(), getWidth(), getHeight());
        if (cornerRadiusPx > 0) {
            clipPath.reset();
            clipPath.addRoundRect(clipRect, cornerRadiusPx, cornerRadiusPx, Path.Direction.CW);
            canvas.clipPath(clipPath);
        } else {
            canvas.clipRect(clipRect);
        }
        return save;
    }
}
