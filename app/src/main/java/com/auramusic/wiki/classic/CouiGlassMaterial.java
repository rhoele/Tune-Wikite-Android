package com.auramusic.wiki.classic;

import android.content.Context;
import android.graphics.Color;

import androidx.annotation.NonNull;
import androidx.core.graphics.ColorUtils;

/**
 * COUI 玻璃材质参数（对标 AndroidLiquidGlass / Backdrop 与 OShin 的参数分层）。
 *
 * <p>把「模糊 / 饱和度 / 表面色 / 棱边 / 高光」拆成独立参数，避免过去所有效果都挤在
 * 一个 tint alpha 里：调不透明就看不到模糊，调透明就丢掉可读性。
 *
 * <p>对应关系：
 * <ul>
 *   <li>{@link #blurRadiusDp} ↔ Backdrop {@code blur(radius)}；</li>
 *   <li>{@link #saturation} ↔ Backdrop {@code vibrancy()}；</li>
 *   <li>{@link #surfaceAlphaDay}/{@link #surfaceAlphaNight} ↔ {@code onDrawSurface}；</li>
 *   <li>{@link #rimAlpha} ↔ OShin 的「高光 / 边缘」参数；</li>
 *   <li>{@link #blurStyle} ↔ {@link BackdropBlurView} 的样式（决定模糊轮数）。</li>
 * </ul>
 *
 * <p>折射（lens / refraction）与色散属于第二阶段，需要 AGSL {@code RuntimeShader}，
 * 这里不参与第一阶段实现，但参数预留位置。
 */
final class CouiGlassMaterial {

    /** 清透：弱模糊、细节可见 */
    static final int PRESET_CLEAR = 0;
    /** 标准：明显模糊 + 适中表面色，日常使用 */
    static final int PRESET_STANDARD = 1;
    /** 磨砂：强模糊、低对比，保证文字可读 */
    static final int PRESET_FROSTED = 2;

    /** BackdropBlurView 的绘制样式（模糊轮数 / 棱边形态） */
    final int blurStyle;
    /** 背景模糊半径（dp，原图像素尺度） */
    final float blurRadiusDp;
    /** 背景饱和度（1 = 原样，1.5 ≈ Backdrop 默认 vibrancy） */
    final float saturation;
    /** 浅色模式玻璃表面不透明度（0-255） */
    final int surfaceAlphaDay;
    /** 深色模式玻璃表面不透明度（0-255） */
    final int surfaceAlphaNight;
    /** 棱边 / 高光强度（0-255，0 表示关闭） */
    final int rimAlpha;

    private CouiGlassMaterial(int blurStyle, float blurRadiusDp, float saturation,
                              int surfaceAlphaDay, int surfaceAlphaNight, int rimAlpha) {
        this.blurStyle = blurStyle;
        this.blurRadiusDp = blurRadiusDp;
        this.saturation = saturation;
        this.surfaceAlphaDay = surfaceAlphaDay;
        this.surfaceAlphaNight = surfaceAlphaNight;
        this.rimAlpha = rimAlpha;
    }

    @NonNull
    static CouiGlassMaterial of(int preset) {
        switch (preset) {
            case PRESET_CLEAR:
                return new CouiGlassMaterial(BackdropBlurView.STYLE_LIQUID,
                        6f, 1.35f, 0x28, 0x1F, 0x55);
            case PRESET_FROSTED:
                return new CouiGlassMaterial(BackdropBlurView.STYLE_LIQUID,
                        16f, 1.1f, 0x7A, 0x66, 0x30);
            case PRESET_STANDARD:
            default:
                return new CouiGlassMaterial(BackdropBlurView.STYLE_LIQUID,
                        10f, 1.45f, 0x47, 0x3A, 0x40);
        }
    }

    /**
     * 把材质应用到玻璃层。
     *
     * @param surface 页面表面色（同时作为采样底色，保证位图没有透明空洞）
     * @param night   是否深色模式
     */
    void applyTo(@NonNull BackdropBlurView view, @NonNull Context context,
                 int surface, boolean night) {
        int tint = ColorUtils.setAlphaComponent(
                ColorUtils.blendARGB(surface, Color.WHITE, night ? 0.04f : 0.06f),
                night ? surfaceAlphaNight : surfaceAlphaDay);
        int rim = ColorUtils.setAlphaComponent(surface, rimAlpha);
        view.setGlassStyle(blurStyle, tint, rim);
        view.setBlurRadiusDp(blurRadiusDp);
        view.setSaturation(saturation);
        view.setBackdropBaseColor(surface);
    }
}
