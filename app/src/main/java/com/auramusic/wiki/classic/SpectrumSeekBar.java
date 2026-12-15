package com.auramusic.wiki.classic;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;
import android.os.SystemClock;
import android.view.MotionEvent;
import android.view.View;
import android.view.animation.LinearInterpolator;
import android.view.animation.PathInterpolator;

import androidx.annotation.Nullable;

import com.google.android.material.color.MaterialColors;

/**
 * 音频进度条：把「加载音频 / 解析波形」的等待状态画进轨道内部，而不是另起一个转圈。
 *
 * <p>轨道本身是一条波形：每一根竖条的幅度对应一个「频段」，颜色取自
 * primary → tertiary → secondary 的横向渐变。三种状态共用同一套画法：
 * <ul>
 *   <li><b>播放 / 暂停</b>：已播放部分用多色渐变满亮度，未播放部分仍是同一条渐变，
 *       但压暗到约 1/3，末端是可按压拖动的拇指；</li>
 *   <li><b>解析中</b>：已解析到的部分直接显示真实波形，未解析到的部分是一排
 *       低矮的呼吸柱，并在整条轨道上从左到右展开，暗示「正在解析」；</li>
 *   <li><b>缓冲中</b>：整条轨道变成低幅流动的频谱，幅度不高，不会假装成歌曲轮廓。</li>
 * </ul>
 *
 * <p>所有高度变化都经过一次指数平滑（约 90ms 时间常数），再加上 560ms 的入场展开
 * 动画（Material 3 的 emphasized 缓动 cubic-bezier(0.05, 0.7, 0.1, 1)），
 * 因此从加载态切到真实波形不会出现生硬的跳变。
 */
final class SpectrumSeekBar extends View {

    /** 拖动 / 进度回调，位置单位为毫秒。 */
    interface OnSeekListener {
        void onSeekStart();

        void onSeekChanged(long positionMs);

        void onSeekEnd(long positionMs);
    }

    private static final int BAR_WIDTH_DP = 3;
    private static final int BAR_GAP_DP = 2;
    private static final float BAR_MAX_DP = 12f;
    private static final float TRACK_MIN_DP = 3f;
    /** 高度平滑的时间常数：越大越「粘」，90ms 接近 Material 的 spatial 弹簧手感。 */
    private static final float SMOOTH_MS = 90f;
    /** 入场展开时长与每根柱子的错峰比例。 */
    private static final long ENTRANCE_MS = 560L;
    private static final float ENTRANCE_STAGGER = 0.35f;
    /** 动画最长运行时间：解析失败等异常情况下不要一直空转。 */
    private static final long ANIMATION_CAP_MS = 20_000L;

    private final Paint barPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint thumbPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint haloPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint glowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rect = new RectF();

    private final int thumbColor;
    private final int[] spectrumColors;
    private final float density;

    private Shader spectrumShader;
    private int shaderWidth = -1;

    private long positionMs;
    private long durationMs;
    private boolean loading;
    private boolean analyzing;
    private boolean dragging;
    private float dragFraction;
    /** 0~2π 的动画相位；取值正好跨一个完整周期，循环处不会出现跳变。 */
    private float phase;
    /** 当前曲目的指纹：仅用于判断是否需要重置状态。 */
    private long trackSeed;
    /** 真实波形（每段响度，0~1）；解析完成前为 null。 */
    @Nullable
    private float[] waveform;
    /** 真实波形已覆盖到整首的哪个比例：解码是逐步完成的，先画出来的部分先显示。 */
    private float waveformCoverage = 1f;

    /** 每根柱子当前绘制的高度比例（0~1），用于把目标值平滑过去。 */
    @Nullable
    private float[] displayed;
    private int displayedCount;
    private long lastFrameNs;
    private long lastWaveformChangeMs;
    /** 入场展开进度 0~1（已按 Material 3 缓动），换歌时从头播放。 */
    private float entrance = 1f;
    @Nullable
    private ValueAnimator entranceAnimator;
    /** 加载辉光的可见度 0~1：用平滑过渡淡入淡出，避免解析完成时整条透明条「啪」地消失。 */
    private float glow;
    /** 拖动状态的动画进度 0~1：拇指放大、光环出现都跟着它走。 */
    private float dragAnim;
    @Nullable
    private ValueAnimator dragAnimator;

    @Nullable
    private OnSeekListener seekListener;

    @Nullable
    private ValueAnimator animator;
    private long animationStartMs;

    SpectrumSeekBar(Context context) {
        super(context);
        density = context.getResources().getDisplayMetrics().density;
        thumbColor = MaterialColors.getColor(this, androidx.appcompat.R.attr.colorPrimary);
        spectrumColors = new int[]{
                MaterialColors.getColor(this, androidx.appcompat.R.attr.colorPrimary),
                MaterialColors.getColor(this, com.google.android.material.R.attr.colorTertiary),
                MaterialColors.getColor(this, com.google.android.material.R.attr.colorSecondary)};
        barPaint.setStrokeCap(Paint.Cap.ROUND);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_YES);
    }

    void setOnSeekListener(@Nullable OnSeekListener listener) {
        seekListener = listener;
    }

    /** 更新播放位置与总时长（毫秒）；拖动过程中忽略外部位置，避免手指被拽回。 */
    void setProgress(long position, long duration) {
        durationMs = Math.max(0L, duration);
        if (!dragging) {
            positionMs = Math.max(0L, Math.min(position, durationMs));
        }
        setContentDescription(getContext().getString(R.string.audio_position,
                format(positionMs), format(durationMs)));
        invalidate();
    }

    /** 设置当前曲目的指纹（用曲目 id 即可）：换歌时重置波形与入场动画。 */
    void setTrackSeed(long seed) {
        if (trackSeed == seed) {
            return;
        }
        trackSeed = seed;
        // 换歌时先清掉上一首的真实波形，避免短暂显示错歌的形状
        waveform = null;
        waveformCoverage = 1f;
        analyzing = true;
        displayed = null;
        startEntrance();
        startAnimation();
        invalidate();
    }

    /**
     * 设置从音频里解析出的真实波形（每段响度，0~1）。
     *
     * <p>解析是边解码边回报的：{@code coverage} 之前的柱子换成真实波形，
     * 后面的柱子继续显示低矮的呼吸柱，形成从左到右逐步「填满」的过程。
     *
     * @param coverage 已解析到整首的哪个比例（0~1）
     */
    void setWaveform(@Nullable float[] amplitudes, float coverage) {
        waveform = amplitudes;
        waveformCoverage = Math.max(0f, Math.min(1f, coverage));
        analyzing = waveformCoverage < 0.999f;
        lastWaveformChangeMs = SystemClock.uptimeMillis();
        if (analyzing) {
            startAnimation();
        }
        invalidate();
    }

    /** 外部强制结束「解析中」状态（解析失败或超时），让呼吸动画停下来。 */
    void setAnalyzing(boolean analyzing) {
        this.analyzing = analyzing;
        if (!analyzing) {
            invalidate();
        }
    }

    /** 加载中：整条轨道变成低幅流动的多色频谱；加载结束自动停下动画，避免空转耗电。 */
    void setLoading(boolean loading) {
        if (this.loading == loading) {
            return;
        }
        this.loading = loading;
        if (loading) {
            startAnimation();
        }
        invalidate();
    }

    // ------------------------------------------------------------------
    // 动画
    // ------------------------------------------------------------------

    private void startAnimation() {
        if (animator != null && animator.isRunning()) {
            return;
        }
        animationStartMs = SystemClock.uptimeMillis();
        // 相位严格按 0 → 2π 推进：所有正弦都以 2π 为周期，循环接缝处不会跳一下
        animator = ValueAnimator.ofFloat(0f, (float) (Math.PI * 2));
        animator.setDuration(1900L);
        animator.setRepeatCount(ValueAnimator.INFINITE);
        animator.setInterpolator(new LinearInterpolator());
        animator.addUpdateListener(a -> {
            long now = SystemClock.uptimeMillis();
            boolean idle = !loading && !analyzing
                    && now - lastWaveformChangeMs > 800L;
            if (idle || now - animationStartMs > ANIMATION_CAP_MS) {
                stopAnimation();
                return;
            }
            phase = (float) a.getAnimatedValue();
            invalidate();
        });
        animator.start();
    }

    private void stopAnimation() {
        if (animator != null) {
            animator.cancel();
            animator = null;
        }
        phase = 0f;
    }

    /**
     * 入场展开：柱子从 0 长到目标高度，并按横向位置错峰，形成由左到右「展开」的感觉。
     *
     * <p>缓动取 Material 3 的 emphasized 曲线 cubic-bezier(0.05, 0.7, 0.1, 1)，
     * 前端快、末端柔和收住，不会像线性动画那样机械。
     */
    private void startEntrance() {
        if (entranceAnimator != null) {
            entranceAnimator.cancel();
        }
        entrance = 0f;
        entranceAnimator = ValueAnimator.ofFloat(0f, 1f);
        entranceAnimator.setDuration(ENTRANCE_MS);
        entranceAnimator.setInterpolator(new PathInterpolator(0.05f, 0.7f, 0.1f, 1f));
        entranceAnimator.addUpdateListener(a -> {
            entrance = (float) a.getAnimatedValue();
            invalidate();
        });
        entranceAnimator.start();
    }

    @Override
    protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        stopAnimation();
        if (entranceAnimator != null) {
            entranceAnimator.cancel();
            entranceAnimator = null;
        }
        if (dragAnimator != null) {
            dragAnimator.cancel();
            dragAnimator = null;
        }
    }

    // ------------------------------------------------------------------
    // 绘制
    // ------------------------------------------------------------------

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        float left = getPaddingLeft();
        float right = getWidth() - getPaddingRight();
        float width = right - left;
        if (width <= 0f) {
            return;
        }
        ensureShader(left, width);
        float centerY = getHeight() / 2f;
        float fraction = currentFraction();
        float playX = left + width * fraction;

        int barCount = Math.max(1, (int) (width / (dp(BAR_WIDTH_DP) + dp(BAR_GAP_DP))));
        advanceBars(barCount);

        // 加载时整条轨道轻微发光，提示「正在取数据」；用 glow 做淡入淡出
        if (glow > 0.01f) {
            glowPaint.setColor(withAlpha(spectrumColors[0], (int) (0x24 * glow)));
            float glowH = dp(TRACK_MIN_DP) * 2f;
            rect.set(left, centerY - glowH, right, centerY + glowH);
            canvas.drawRoundRect(rect, glowH, glowH, glowPaint);
        }

        // 未播放部分：中性色矮波形
        drawBars(canvas, left, right, centerY, barCount, false, 1f);

        if (!loading && fraction > 0f) {
            // 已播放部分：裁到播放点以内，用多色渐变重画一遍更高的波形
            canvas.save();
            canvas.clipRect(left, 0f, playX, getHeight());
            drawBars(canvas, left, right, centerY, barCount, true, 1f);
            canvas.restore();
        }

        drawThumb(canvas, playX, centerY);
    }

    /** 先算出这一帧每根柱子的目标高度并做平滑，两个绘制层共用同一份结果。 */
    private void advanceBars(int barCount) {
        if (displayed == null || displayedCount != barCount) {
            displayed = new float[barCount];
            displayedCount = barCount;
            lastFrameNs = 0L;
        }
        long now = System.nanoTime();
        float dtMs = lastFrameNs == 0L ? 16f
                : Math.min(64f, (now - lastFrameNs) / 1_000_000f);
        lastFrameNs = now;
        boolean animating = animator != null && animator.isRunning();
        float k = animating ? 1f - (float) Math.exp(-dtMs / SMOOTH_MS) : 1f;
        // 辉光随状态淡入淡出：解析完成的瞬间不会整条消失
        float glowTarget = (loading || analyzing) ? 1f : 0f;
        glow += (glowTarget - glow) * (1f - (float) Math.exp(-dtMs / 60f));
        float[] values = displayed;
        for (int i = 0; i < barCount; i++) {
            float target = targetRatio(i, barCount) * entranceFactor(i, barCount);
            values[i] += (target - values[i]) * k;
        }
    }

    /**
     * 每根柱子的目标高度（0~1）。
     *
     * <p>优先级：真实波形（已解析到的部分）→ 解析/缓冲时的呼吸柱。
     * 没有真实数据时不会编造歌曲轮廓，只画一排低矮的呼吸柱。
     */
    private float targetRatio(int index, int barCount) {
        if (!loading && waveform != null && waveform.length > 0
                && !isProvisional(index, barCount)) {
            // 柱子高度 = 该段实际响度；只解析了一部分时按覆盖率拉伸到对应位置
            return 0.12f + 0.88f * sampleWaveform(localFraction(index, barCount));
        }
        // 呼吸柱：幅度刻意压低，更像「正在展开」而不是一条假波形
        float t = fractionAtBar(index, barCount);
        float breath = 0.5f + 0.5f * (float) Math.sin(phase + t * 5f);
        return 0.10f + 0.30f * breath;
    }

    /** 入场阶段每根柱子的展开系数：越靠右越晚开始，形成横向展开。 */
    private float entranceFactor(int index, int barCount) {
        if (entrance >= 1f) {
            return 1f;
        }
        float delay = fractionAtBar(index, barCount) * ENTRANCE_STAGGER;
        float local = (entrance - delay) / (1f - ENTRANCE_STAGGER);
        return Math.max(0f, Math.min(1f, local));
    }

    private void drawBars(Canvas canvas, float left, float right, float centerY,
                          int barCount, boolean played, float alpha) {
        float barW = dp(BAR_WIDTH_DP);
        float gap = dp(BAR_GAP_DP);
        float step = barW + gap;
        float maxH = dp(BAR_MAX_DP);
        float minH = dp(TRACK_MIN_DP);
        barPaint.setShader(spectrumShader);
        float[] values = displayed;
        if (values == null) {
            return;
        }
        int index = 0;
        for (float x = left + barW / 2f; x <= right - barW / 2f; x += step, index++) {
            float ratio = index < values.length ? values[index] : 0f;
            float amplitude = minH + (maxH - minH) * ratio;
            float half = amplitude / 2f;
            // 解析还没走到的部分：继续显示呼吸柱，但再压暗一档，与真实波形区分开
            boolean provisional = isProvisional(index, barCount);
            // 未播放部分也保持同一条渐变，只是压暗：避免「解析完成瞬间整条从彩色变灰」
            float level = played ? 1f : 0.32f;
            if (provisional) {
                level *= 0.55f;
            }
            int alphaValue = (int) (255 * alpha * level);
            if (!played && (loading || analyzing)) {
                // 加载 / 解析时未播放部分轻微呼吸，提示「还在动」
                float drift = (float) Math.sin(phase + index * 0.32f);
                alphaValue = (int) (alphaValue * (0.8f + 0.2f * (drift + 1f) / 2f));
            }
            barPaint.setAlpha(Math.max(0, Math.min(255, alphaValue)));
            rect.set(x - barW / 2f, centerY - half, x + barW / 2f, centerY + half);
            canvas.drawRoundRect(rect, barW / 2f, barW / 2f, barPaint);
        }
        barPaint.setAlpha(255);
    }

    /** 解码尚未覆盖到这个柱子。 */
    private boolean isProvisional(int index, int barCount) {
        if (loading || waveform == null || waveformCoverage >= 0.999f) {
            return false;
        }
        return fractionAtBar(index, barCount) > waveformCoverage;
    }

    /** 该柱子对应的整首比例（0~1）。 */
    private float fractionAtBar(int index, int barCount) {
        return barCount <= 1 ? 0f : index / (float) (barCount - 1);
    }

    /** 已解析部分内部的比例：把 [0, coverage] 拉伸成 [0, 1] 再取样。 */
    private float localFraction(int index, int barCount) {
        float t = fractionAtBar(index, barCount);
        if (waveformCoverage >= 0.999f) {
            return t;
        }
        return Math.min(1f, t / Math.max(0.0001f, waveformCoverage));
    }

    /** 在真实波形上做线性插值取样，柱子比桶数多时也不会出现阶梯。 */
    private float sampleWaveform(float fraction) {
        float[] data = waveform;
        if (data == null || data.length == 0) {
            return 0f;
        }
        float pos = Math.max(0f, Math.min(1f, fraction)) * (data.length - 1);
        int low = (int) pos;
        int high = Math.min(data.length - 1, low + 1);
        float blend = pos - low;
        return data[low] * (1f - blend) + data[high] * blend;
    }

    private void drawThumb(Canvas canvas, float playX, float centerY) {
        if (durationMs <= 0L) {
            return;
        }
        // 按下 / 松开都用一段微弹动画驱动：拇指变宽变高、光环由小到大淡入
        float amount = Math.max(0f, dragAnim);
        float visible = Math.min(1f, amount);
        float w = dp(4f + 2f * amount);
        float h = dp(18f + 8f * amount);
        if (visible > 0.02f) {
            haloPaint.setColor(withAlpha(thumbColor, (int) (0x33 * visible)));
            canvas.drawCircle(playX, centerY, dp(16f) * visible, haloPaint);
        }
        thumbPaint.setColor(thumbColor);
        rect.set(playX - w / 2f, centerY - h / 2f, playX + w / 2f, centerY + h / 2f);
        canvas.drawRoundRect(rect, w / 2f, w / 2f, thumbPaint);
    }

    /**
     * 按住 / 松开的拇指动效。
     *
     * <p>按下用带一点过冲的曲线（Material 3 Expressive 的微弹手感），松手用
     * emphasized 曲线柔和收回；过冲量控制得很小，避免拖杆在手指下抖动。
     */
    private void animateDrag(boolean pressed) {
        if (dragAnimator != null) {
            dragAnimator.cancel();
        }
        dragAnimator = ValueAnimator.ofFloat(dragAnim, pressed ? 1f : 0f);
        dragAnimator.setDuration(pressed ? 180L : 240L);
        dragAnimator.setInterpolator(pressed
                ? new PathInterpolator(0.15f, 1.25f, 0.3f, 1f)
                : new PathInterpolator(0.05f, 0.7f, 0.1f, 1f));
        dragAnimator.addUpdateListener(a -> {
            dragAnim = (float) a.getAnimatedValue();
            invalidate();
        });
        dragAnimator.start();
    }

    private void ensureShader(float left, float width) {
        int w = Math.round(width);
        if (spectrumShader != null && shaderWidth == w) {
            return;
        }
        shaderWidth = w;
        spectrumShader = new LinearGradient(left, 0f, left + width, 0f,
                spectrumColors, null, Shader.TileMode.CLAMP);
    }

    private float currentFraction() {
        if (dragging) {
            return dragFraction;
        }
        if (durationMs <= 0L) {
            return 0f;
        }
        return Math.max(0f, Math.min(1f, positionMs / (float) durationMs));
    }

    // ------------------------------------------------------------------
    // 触摸：按下即预览位置，滑动实时更新，松手才真正 seek
    // ------------------------------------------------------------------

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        if (durationMs <= 0L) {
            return false;
        }
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN: {
                dragging = true;
                animateDrag(true);
                if (getParent() != null) {
                    getParent().requestDisallowInterceptTouchEvent(true);
                }
                HapticsManager.tap(this);
                dragFraction = fractionAt(event.getX());
                if (seekListener != null) {
                    seekListener.onSeekStart();
                    seekListener.onSeekChanged((long) (dragFraction * durationMs));
                }
                invalidate();
                return true;
            }
            case MotionEvent.ACTION_MOVE: {
                if (!dragging) {
                    return false;
                }
                dragFraction = fractionAt(event.getX());
                if (seekListener != null) {
                    seekListener.onSeekChanged((long) (dragFraction * durationMs));
                }
                invalidate();
                return true;
            }
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL: {
                if (!dragging) {
                    return false;
                }
                dragging = false;
                animateDrag(false);
                long target = (long) (dragFraction * durationMs);
                positionMs = target;
                if (seekListener != null && event.getActionMasked() == MotionEvent.ACTION_UP) {
                    seekListener.onSeekEnd(target);
                }
                if (getParent() != null) {
                    getParent().requestDisallowInterceptTouchEvent(false);
                }
                performClick();
                invalidate();
                return true;
            }
            default:
                return super.onTouchEvent(event);
        }
    }

    @Override
    public boolean performClick() {
        super.performClick();
        return true;
    }

    /** 点击位置换算成 0~1 比例，两端各留半个拇指宽，避免拖到边缘时拇指被裁。 */
    private float fractionAt(float x) {
        float left = getPaddingLeft() + dp(6f);
        float right = getWidth() - getPaddingRight() - dp(6f);
        if (right <= left) {
            return 0f;
        }
        return Math.max(0f, Math.min(1f, (x - left) / (right - left)));
    }

    private int withAlpha(int color, int alpha) {
        return (color & 0x00FFFFFF) | (alpha << 24);
    }

    private float dp(float value) {
        return value * density;
    }

    /** 毫秒转 m:ss，供无障碍朗读使用。 */
    private static String format(long millis) {
        long totalSeconds = Math.max(0L, millis) / 1000L;
        return String.format(java.util.Locale.US, "%d:%02d",
                totalSeconds / 60L, totalSeconds % 60L);
    }
}
