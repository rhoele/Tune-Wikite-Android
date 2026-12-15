package com.auramusic.wiki.classic;

import android.graphics.Color;
import android.graphics.Typeface;
import android.os.Bundle;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.annotation.Nullable;

import com.google.android.material.button.MaterialButton;
import com.google.android.material.color.MaterialColors;

/**
 * 玻璃材质最小 PoC（A/B/C 三态）。
 *
 * <p>目的只有一个：证明「背景真实采样 → 真实模糊 → 玻璃表面」这条链路是有效的，
 * 而不是靠半透明色块冒充模糊。页面结构：
 * <ul>
 *   <li>背景：可滚动的强烈对比内容（彩色矩形块 + 清晰大字）；</li>
 *   <li>前景：顶部一整条玻璃 + 底部圆角玻璃，内容从它们背后滚过；</li>
 *   <li>中间三个按钮切换：A 原始背景 / B 只做模糊（无 tint）/ C 模糊 + 玻璃表面。</li>
 * </ul>
 *
 * <p>仅供调试：通过 {@code adb shell am start -n com.auramusic.wiki.classic/.CouiGlassPocActivity}
 * 打开，不影响任何业务页面。
 */
public class CouiGlassPocActivity extends BaseActivity {

    private static final int MODE_RAW = 0;
    private static final int MODE_BLUR = 1;
    private static final int MODE_GLASS = 2;

    private static final int[] ROW_COLORS = {
            0xFF2F6FDF, 0xFFE0532F, 0xFF1E9E6A, 0xFF7A3FD8,
            0xFFD8A11E, 0xFF0E7FA8, 0xFFC7226B, 0xFF4B5563};

    private BackdropBlurView topGlass;
    private BackdropBlurView bottomGlass;
    private View content;
    private int surface;
    private boolean night;
    private int mode = MODE_GLASS;
    private int topHeight;
    private int bottomHeight;

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        float density = getResources().getDisplayMetrics().density;
        surface = MaterialColors.getColor(this,
                com.google.android.material.R.attr.colorSurface, Color.WHITE);
        night = CouiTouchGlowDrawable.isNight(this);
        topHeight = Math.round(120f * density);
        bottomHeight = Math.round(96f * density);

        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(surface);

        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setClipToPadding(false);
        LinearLayout list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        int pad = Math.round(16f * density);
        list.setPadding(pad, pad, pad, pad);
        for (int i = 0; i < 26; i++) {
            list.addView(buildRow("行 " + (i + 1) + " · 对比文字 ABC 123",
                    ROW_COLORS[i % ROW_COLORS.length], density));
        }
        scroll.addView(list, new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        root.addView(scroll, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
        content = list;

        // 顶部整条玻璃：与真实顶栏同尺寸（含 120dp 高）
        topGlass = new BackdropBlurView(this);
        root.addView(topGlass, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, topHeight, Gravity.TOP));
        TextView title = new TextView(this);
        title.setText("COUI 玻璃 PoC");
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 24f);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        title.setTextColor(MaterialColors.getColor(this,
                com.google.android.material.R.attr.colorOnSurface, Color.BLACK));
        FrameLayout.LayoutParams titleLp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        titleLp.setMargins(pad * 2, pad * 3, pad, pad);
        root.addView(title, titleLp);

        // 底部圆角玻璃
        bottomGlass = new BackdropBlurView(this);
        bottomGlass.setCornerRadiusPx(Math.round(28f * density));
        FrameLayout.LayoutParams blp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, bottomHeight, Gravity.BOTTOM);
        blp.setMargins(pad, 0, pad, pad * 2);
        root.addView(bottomGlass, blp);

        // A / B / C 切换
        LinearLayout buttons = new LinearLayout(this);
        buttons.setOrientation(LinearLayout.HORIZONTAL);
        buttons.setGravity(Gravity.CENTER);
        String[] labels = {"A 原始", "B 模糊", "C 玻璃"};
        for (int i = 0; i < labels.length; i++) {
            final int target = i;
            MaterialButton button = new MaterialButton(this);
            button.setText(labels[i]);
            button.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f);
            button.setInsetTop(0);
            button.setInsetBottom(0);
            button.setOnClickListener(v -> {
                mode = target;
                applyMode();
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            lp.setMargins(pad / 2, 0, pad / 2, 0);
            buttons.addView(button, lp);
        }
        FrameLayout.LayoutParams btnLp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.CENTER);
        btnLp.setMargins(pad * 2, 0, pad * 2, 0);
        root.addView(buttons, btnLp);

        setContentView(root);
        root.post(() -> {
            topGlass.setSourceView(content);
            bottomGlass.setSourceView(content);
            applyMode();
        });
    }

    private View buildRow(String text, int color, float density) {
        TextView row = new TextView(this);
        row.setText(text);
        row.setTextSize(TypedValue.COMPLEX_UNIT_SP, 22f);
        row.setTypeface(Typeface.DEFAULT_BOLD);
        row.setTextColor(Color.WHITE);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setBackgroundColor(color);
        row.setPadding(Math.round(18f * density), 0, Math.round(18f * density), 0);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Math.round(84f * density));
        lp.bottomMargin = Math.round(6f * density);
        row.setLayoutParams(lp);
        return row;
    }

    /** 三种状态：A 原始背景 / B 真实模糊无 tint / C 模糊 + 玻璃表面 */
    private void applyMode() {
        topGlass.setAlpha(1f);
        bottomGlass.setAlpha(1f);
        switch (mode) {
            case MODE_RAW:
                topGlass.setVisibility(View.INVISIBLE);
                bottomGlass.setVisibility(View.INVISIBLE);
                break;
            case MODE_BLUR:
                topGlass.setVisibility(View.VISIBLE);
                bottomGlass.setVisibility(View.VISIBLE);
                for (BackdropBlurView glass : new BackdropBlurView[]{topGlass, bottomGlass}) {
                    glass.setGlassStyle(BackdropBlurView.STYLE_LIQUID,
                            Color.TRANSPARENT, Color.TRANSPARENT);
                    glass.setRimVisible(false);
                    glass.setBlurRadiusDp(10f);
                    glass.setSaturation(1.45f);
                    glass.setBackdropBaseColor(surface);
                }
                break;
            case MODE_GLASS:
            default:
                topGlass.setVisibility(View.VISIBLE);
                bottomGlass.setVisibility(View.VISIBLE);
                CouiGlassMaterial.of(CouiGlassMaterial.PRESET_STANDARD)
                        .applyTo(topGlass, this, surface, night);
                CouiGlassMaterial.of(CouiGlassMaterial.PRESET_STANDARD)
                        .applyTo(bottomGlass, this, surface, night);
                topGlass.setRimVisible(false);
                bottomGlass.setRimVisible(true);
                break;
        }
        // 采样底色 / 样式变化后必须重新采样
        topGlass.refresh();
        bottomGlass.refresh();
    }
}
