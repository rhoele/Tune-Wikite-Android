package com.auramusic.wiki.classic;

import android.animation.ObjectAnimator;
import android.content.Context;
import android.content.res.Configuration;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.RadialGradient;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;
import android.util.Property;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.google.android.material.color.MaterialColors;

/**
 * COUI 跟手形变动态高光层（仅在手指按压 / 拖动期间于手指位置亮起并实时跟随）。
 *
 * <p>常态（未触摸）完全透明、不执行任何绘制，绝不产生全局静态反光；
 * 手指按下并向任意方向拖动时，在指尖位置 {@code (x, y)} 呈现两层协同光效：
 * <ol>
 *   <li><b>表面跟手柔光斑</b>：以手指为中心的柔和径向聚光光晕，向四周平滑羽化消散；</li>
 *   <li><b>边缘局部受光高光</b>：以手指为光源照亮附近卡片/胶囊圆角棱边，远离指尖自然衰减。</li>
 * </ol>
 * 松手后平滑淡出归零。
 */
public final class CouiTouchGlowDrawable extends Drawable {

    private static final Property<CouiTouchGlowDrawable, Float> INTENSITY_PROP =
            new Property<CouiTouchGlowDrawable, Float>(Float.class, "intensity") {
                @Override
                public Float get(CouiTouchGlowDrawable d) {
                    return d.intensity;
                }

                @Override
                public void set(CouiTouchGlowDrawable d, Float value) {
                    d.setIntensity(value);
                }
            };

    private final boolean night;
    private final int primaryRgb;
    private final float density;

    private final Paint surfaceGlowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint rimGlowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path clipPath = new Path();
    private final RectF contentRect = new RectF();
    private final Rect insets = new Rect();

    private float cornerRadiusPx;
    /** 当前手指在载体内的局部坐标 */
    private float touchX;
    private float touchY;
    /** 高光显示强度：[0, 1]，常态恒为 0（不可见） */
    private float intensity;
    private boolean hasTouchPoint;

    private float lastX = Float.NaN;
    private float lastY = Float.NaN;
    private float lastRadius = Float.NaN;
    private float lastIntensity = Float.NaN;

    @Nullable
    private ObjectAnimator fadeAnimator;

    public CouiTouchGlowDrawable(@NonNull Context context, @Nullable View colorTokenView) {
        this.night = isNight(context);
        this.density = context.getResources().getDisplayMetrics().density;
        int primary = colorTokenView != null
                ? MaterialColors.getColor(colorTokenView, androidx.appcompat.R.attr.colorPrimary, 0xFF0A59F7)
                : 0xFF0A59F7;
        this.primaryRgb = primary & 0x00FFFFFF;
        rimGlowPaint.setStyle(Paint.Style.STROKE);
        rimGlowPaint.setStrokeWidth(Math.max(1.2f, 1.25f * density));
    }

    public static boolean isNight(@NonNull Context context) {
        return (context.getResources().getConfiguration().uiMode
                & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES;
    }

    public void setCornerRadius(float radiusPx) {
        if (Math.abs(cornerRadiusPx - radiusPx) > 0.25f) {
            cornerRadiusPx = radiusPx;
            invalidateSelf();
        }
    }

    public void setInsets(int left, int top, int right, int bottom) {
        if (insets.left != left || insets.top != top
                || insets.right != right || insets.bottom != bottom) {
            insets.set(left, top, right, bottom);
            lastRadius = Float.NaN;
            invalidateSelf();
        }
    }

    /** 手指按下：立即锚定指尖位置并柔和淡入跟手高光。 */
    public void onTouchDown(@NonNull Context context, float x, float y) {
        if (!CouiMotionHelper.enabled(context)) {
            return;
        }
        touchX = x;
        touchY = y;
        hasTouchPoint = true;
        animateIntensityTo(context, 1f, 110);
    }

    /** 手指移动：实时更新高光中心紧跟手指 2D 位置。 */
    public void onTouchMove(@NonNull Context context, float x, float y) {
        if (!CouiMotionHelper.enabled(context)) {
            return;
        }
        touchX = x;
        touchY = y;
        hasTouchPoint = true;
        if (intensity < 0.99f && (fadeAnimator == null || !fadeAnimator.isRunning())) {
            animateIntensityTo(context, 1f, 90);
        } else {
            invalidateSelf();
        }
    }

    /** 手指抬起 / 取消：柔和淡出归零，回归纯净静态外观。 */
    public void onTouchUp(@Nullable Context context) {
        if (!hasTouchPoint && intensity <= 0.001f) {
            return;
        }
        if (context == null) {
            resetImmediate();
            return;
        }
        animateIntensityTo(context, 0f, 220);
    }

    /** 立即隐藏并停止动画（视图脱离窗口时调用）。 */
    public void resetImmediate() {
        if (fadeAnimator != null) {
            fadeAnimator.cancel();
            fadeAnimator = null;
        }
        hasTouchPoint = false;
        setIntensity(0f);
    }

    private void animateIntensityTo(@NonNull Context context, float target, int baseMs) {
        if (fadeAnimator != null) {
            fadeAnimator.cancel();
            fadeAnimator = null;
        }
        long duration = MotionManager.duration(context, baseMs);
        if (duration <= 0L || !MotionManager.animationsEnabled(context)) {
            setIntensity(target);
            return;
        }
        fadeAnimator = ObjectAnimator.ofFloat(this, INTENSITY_PROP, intensity, target);
        fadeAnimator.setDuration(duration);
        fadeAnimator.setInterpolator(MotionManager.standard(context));
        fadeAnimator.start();
    }

    private void setIntensity(float value) {
        float clamped = Math.max(0f, Math.min(1f, value));
        if (Math.abs(intensity - clamped) > 0.001f || clamped == 0f) {
            intensity = clamped;
            invalidateSelf();
        }
    }

    @Override
    protected void onBoundsChange(@NonNull Rect bounds) {
        super.onBoundsChange(bounds);
        lastRadius = Float.NaN;
    }

    @Override
    public void draw(@NonNull Canvas canvas) {
        // 常态强度为 0 时直接返回，零静态高光、零绘制开销
        if (intensity <= 0.005f || !hasTouchPoint) {
            return;
        }
        Rect bounds = getBounds();
        float left = bounds.left + insets.left;
        float top = bounds.top + insets.top;
        float right = bounds.right - insets.right;
        float bottom = bounds.bottom - insets.bottom;
        float w = right - left;
        float h = bottom - top;
        if (w <= 2f || h <= 2f) {
            return;
        }

        // 将光源坐标软钳制在控件内缘附近，避免手指拉很远时高光完全脱离表面
        float cx = Math.max(left - 24f * density, Math.min(right + 24f * density, touchX));
        float cy = Math.max(top - 24f * density, Math.min(bottom + 24f * density, touchY));
        float surfaceRadius = Math.max(Math.min(w, h) * 0.92f, 56f * density);
        float rimRadius = surfaceRadius * 0.9f;

        // 首次绘制 last* 为 NaN（NaN 比较恒为 false），必须显式判空，否则着色器不会被创建
        if (Float.isNaN(lastX) || Float.isNaN(lastRadius) || Float.isNaN(lastIntensity)
                || Math.abs(cx - lastX) > 0.25f
                || Math.abs(cy - lastY) > 0.25f
                || Math.abs(surfaceRadius - lastRadius) > 0.5f
                || Math.abs(intensity - lastIntensity) > 0.008f) {
            lastX = cx;
            lastY = cy;
            lastRadius = surfaceRadius;
            lastIntensity = intensity;

            // 三级平滑羽化：中心柔和、外缘彻底归零，避免出现可见的圆形硬边
            int surfRgb = night ? 0x00FFFFFF : primaryRgb;
            int surfCenterA = Math.round((night ? 46f : 36f) * intensity);
            int surfMidA = Math.round((night ? 22f : 15f) * intensity);
            int surfOuterA = Math.round((night ? 7f : 4f) * intensity);
            surfaceGlowPaint.setShader(new RadialGradient(
                    cx, cy, surfaceRadius,
                    new int[]{(surfCenterA << 24) | surfRgb, (surfMidA << 24) | surfRgb,
                            (surfOuterA << 24) | surfRgb, surfRgb},
                    new float[]{0f, 0.34f, 0.68f, 1f},
                    Shader.TileMode.CLAMP));

            // 边缘棱边局部受光：只在指尖附近的一段圆角外框上亮起
            int rimRgb = night ? 0x00FFFFFF : primaryRgb;
            int rimCenterA = Math.round((night ? 150f : 96f) * intensity);
            int rimMidA = Math.round((night ? 50f : 32f) * intensity);
            int rimOuterA = Math.round((night ? 12f : 8f) * intensity);
            rimGlowPaint.setShader(new RadialGradient(
                    cx, cy, rimRadius,
                    new int[]{(rimCenterA << 24) | rimRgb, (rimMidA << 24) | rimRgb,
                            (rimOuterA << 24) | rimRgb, rimRgb},
                    new float[]{0f, 0.36f, 0.7f, 1f},
                    Shader.TileMode.CLAMP));
        }

        float r = Math.min(cornerRadiusPx, Math.min(w, h) / 2f);
        contentRect.set(left, top, right, bottom);
        clipPath.reset();
        clipPath.addRoundRect(contentRect, r, r, Path.Direction.CW);

        int save = canvas.save();
        canvas.clipPath(clipPath);
        // 着色器未就绪时绝不绘制，避免默认黑色画笔兜底出现黑块
        if (surfaceGlowPaint.getShader() != null) {
            canvas.drawCircle(cx, cy, surfaceRadius, surfaceGlowPaint);
        }
        canvas.restoreToCount(save);

        float halfStroke = rimGlowPaint.getStrokeWidth() / 2f;
        contentRect.set(left + halfStroke, top + halfStroke,
                right - halfStroke, bottom - halfStroke);
        clipPath.reset();
        clipPath.addRoundRect(contentRect, r, r, Path.Direction.CW);
        canvas.drawPath(clipPath, rimGlowPaint);
    }

    @Override
    public void setAlpha(int alpha) {
        surfaceGlowPaint.setAlpha(alpha);
        rimGlowPaint.setAlpha(alpha);
        invalidateSelf();
    }

    @Override
    public void setColorFilter(@Nullable ColorFilter colorFilter) {
        surfaceGlowPaint.setColorFilter(colorFilter);
        rimGlowPaint.setColorFilter(colorFilter);
        invalidateSelf();
    }

    @Override
    public int getOpacity() {
        return PixelFormat.TRANSLUCENT;
    }
}
