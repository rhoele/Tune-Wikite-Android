package com.auramusic.wiki.classic;

import android.app.Activity;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffColorFilter;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;
import android.util.TypedValue;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageButton;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.widget.Toolbar;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.ColorUtils;
import androidx.core.graphics.drawable.DrawableCompat;

import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.card.MaterialCardView;
import com.google.android.material.color.MaterialColors;
import com.google.android.material.slider.Slider;
import com.google.android.material.textfield.TextInputLayout;

/**
 * COUI 风格集中视觉适配引擎。
 *
 * <p>所有「COUI 与原版不同」的外观都在这里统一处理，业务页面不写
 * {@code if (isCoui)}：主题叠加层负责颜色与控件形态，本类负责那些主题表达不了
 * 的几何细节（20dp 卡片圆角、轮廓光描边、圆底返回按钮、抽屉顶圆角）。
 *
 * <p>原版模式下这些方法全部直接返回，不会改动任何已有视觉。
 */
public final class CouiStyleHelper {

    /** COUI 卡片圆角（与参考 APK 的分组卡一致） */
    private static final float CARD_RADIUS_DP = 20f;
    /** 抽屉顶部圆角 */
    private static final float SHEET_RADIUS_DP = 24f;
    /** 轮廓光描边宽度 */
    private static final float RIM_STROKE_DP = 0.75f;
    /** 只统一大卡片，避免破坏标签、封面缩略图等小圆角 */
    private static final float CARD_RADIUS_THRESHOLD_DP = 16f;

    private CouiStyleHelper() {
    }

    /**
     * 在 {@link BaseActivity#onCreate} 的 {@code setTheme} 之后、页面膨胀之前叠加主题层。
     *
     * <p>顺序有意义：先叠加 COUI 几何与控件形态，再在需要时用 COUI 原生预设配色
     * 覆盖语义色。两层都是 Overlay，与「调色板 / 深浅色 / 字体」互不干扰。
     */
    public static void applyOverlays(@NonNull Activity activity) {
        if (!AppearanceManager.isCoui(activity)) {
            return;
        }
        boolean follow = AppearanceManager.couiFollowMaterial(activity);
        activity.getTheme().applyStyle(R.style.ThemeOverlay_ClassicWiki_Coui, true);
        if (!follow) {
            activity.getTheme().applyStyle(R.style.ThemeOverlay_ClassicWiki_Coui_Preset, true);
        }
    }

    /**
     * 页面内容设置完成后统一施加 COUI 卡片几何与轮廓光。
     *
     * <p>只改外观（圆角 / 描边），不插入、不重排任何视图，因此不会影响卡片的信息结构。
     */
    public static void applyWindowChrome(@NonNull Activity activity, @Nullable View root) {
        if (root == null || !AppearanceManager.isCoui(activity)) {
            return;
        }
        traverseAndStyle(activity, root);
    }

    /**
     * 为「运行时才膨胀」的视图树（RecyclerView 列表项）施加 COUI 卡片几何。
     *
     * <p>页面级 {@link #applyWindowChrome} 只覆盖 setContentView 时的静态树，
     * 列表项由 Adapter 在滚动中创建，需要各自调用一次。
     */
    public static void applyCardsIn(@Nullable Context context, @Nullable View root) {
        if (context == null || root == null || !AppearanceManager.isCoui(context)) {
            return;
        }
        traverseAndStyle(context, root);
    }

    /** 输入框 COUI 圆角（dp） */
    private static final float INPUT_RADIUS_DP = 16f;

    private static void traverseAndStyle(@NonNull Context context, @NonNull View view) {
        if (view instanceof MaterialCardView) {
            MaterialCardView card = (MaterialCardView) view;
            // 主题分段按钮、图标底托、悬浮底栏胶囊（28dp 且有页面选择器合并态）保持专用几何
            int id = card.getId();
            boolean skip = id == R.id.btn_theme_system
                    || id == R.id.btn_theme_light
                    || id == R.id.btn_theme_dark
                    || id == R.id.tile_item_leading
                    || id == R.id.nav_shell;
            if (!skip && card.getCardBackgroundColor().getDefaultColor() != Color.TRANSPARENT) {
                applyCardChrome(card, context);
            }
        }
        // 统一显式声明了旧样式的输入框圆角为 COUI 16dp（只改曲率，不改高度与校验结构）
        if (view instanceof TextInputLayout) {
            float r = INPUT_RADIUS_DP * context.getResources().getDisplayMetrics().density;
            ((TextInputLayout) view).setBoxCornerRadii(r, r, r, r);
        }
        // 统一显式声明了 Expressive 样式的滑块未激活轨道色，避免在浅色纯白卡片上融隐
        if (view instanceof Slider) {
            ((Slider) view).setTrackInactiveTintList(
                    ColorStateList.valueOf(controlTrackColor(context)));
        }
        // 可点击的设置行登记 COUI 物理按压形变（由行自身的触摸回调驱动，不抢占事件）
        if (view instanceof Md3ListItemView && view.isClickable()) {
            CouiMotionHelper.enablePressDeform(view);
        } else if (view instanceof MaterialButton && view.isClickable()) {
            CouiMotionHelper.attachButtonPressDeform(view);
        }
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) {
                traverseAndStyle(context, group.getChildAt(i));
            }
        }
    }

    /**
     * 为单张卡片施加 COUI 圆角与可选轮廓光描边。
     *
     * <p>轮廓光关闭时清除描边；开启时仅绘制轻柔 0.75dp 细描边，不添加全局静态反光面。
     */
    public static void applyCardChrome(@NonNull MaterialCardView card, @NonNull Context context) {
        if (!AppearanceManager.isCoui(context)) {
            return;
        }
        // 透明外壳卡（独立卡片模式的整组容器）不参与描边，否则会画出一圈多余的轮廓
        if (card.getCardBackgroundColor().getDefaultColor() == Color.TRANSPARENT) {
            return;
        }
        float density = context.getResources().getDisplayMetrics().density;
        // 「独立分组卡片」的圆角是分位置的（首卡上大下小、末卡上小下大），
        // 已在布局侧标记过的卡不能再被这里抹平成统一半径
        boolean cornerLocked = card.getTag(R.id.tag_cou_corner) != null;
        if (!cornerLocked && card.getRadius() >= CARD_RADIUS_THRESHOLD_DP * density) {
            card.setRadius(cardRadius(context));
        }
        if (AppearanceManager.couiRimLightEnabled(context)) {
            // 只给「原本没有明显描边」的卡片补轮廓光；调色板选中环等刻意加粗的描边保持不动
            if (card.getStrokeWidth() <= Math.round(1.2f * density)) {
                card.setStrokeWidth(Math.max(1, Math.round(RIM_STROKE_DP * density)));
                card.setStrokeColor(ColorStateList.valueOf(rimLightColor(context)));
            }
        } else if (card.getStrokeWidth() <= Math.round(1.2f * density)) {
            card.setStrokeWidth(0);
        }
    }

    /**
     * 为底栏胶囊（或合并了贡献页页面选择器的整块覆盖层）施加纯净 0.75dp 轮廓描边。
     *
     * <ul>
     *   <li>未合并时：描边画在 {@code navShell} 自身，不改其 28dp 胶囊圆角；</li>
     *   <li>合并态（贡献页页面选择器展开）：清除 {@code navShell} 独立描边以彻底消除接缝分割线，
     *       改为在 {@code overlayContent} 外缘绘制一道连续纯净的 0.75dp 轮廓描边；</li>
     *   <li>贴底通栏或开启毛玻璃时：静默清除，由玻璃层自身承担边缘。</li>
     * </ul>
     */
    public static void applyNavCapsuleChrome(@Nullable MaterialCardView navShell,
                                             @Nullable View overlayContent,
                                             @NonNull Context context,
                                             boolean floating, boolean glassOn,
                                             boolean merged,
                                             int insetH, int topInset, int bottomInset,
                                             float radiusPx) {
        boolean showStroke = AppearanceManager.isCoui(context)
                && floating && !glassOn
                && AppearanceManager.couiRimLightEnabled(context);
        if (!showStroke) {
            if (navShell != null) {
                navShell.setStrokeWidth(0);
            }
            detachOverlayBorder(overlayContent);
            return;
        }
        float density = context.getResources().getDisplayMetrics().density;
        int strokePx = Math.max(1, Math.round(RIM_STROKE_DP * density));
        int strokeColor = rimLightColor(context);
        if (merged && overlayContent != null) {
            // 合并态：清掉底栏自身描边（彻底消灭接缝分割线），由覆盖层外缘绘制连续纯净描边
            if (navShell != null) {
                navShell.setStrokeWidth(0);
            }
            detachOverlayBorder(overlayContent);
            InsetStrokeDrawable border = new InsetStrokeDrawable(
                    strokePx, strokeColor, radiusPx, insetH, topInset, insetH, bottomInset);
            overlayContent.setTag(R.id.tag_cou_highlight, border);
            overlayContent.getOverlay().add(border);
            if (overlayContent.getWidth() > 0 && overlayContent.getHeight() > 0) {
                border.setBounds(0, 0, overlayContent.getWidth(), overlayContent.getHeight());
            }
            if (overlayContent.getTag(R.id.tag_cou_motion) == null) {
                overlayContent.setTag(R.id.tag_cou_motion, Boolean.TRUE);
                overlayContent.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> {
                    Object tag = v.getTag(R.id.tag_cou_highlight);
                    if (tag instanceof Drawable) {
                        ((Drawable) tag).setBounds(0, 0, Math.max(0, r - l), Math.max(0, b - t));
                    }
                });
            }
        } else {
            detachOverlayBorder(overlayContent);
            if (navShell != null) {
                navShell.setStrokeWidth(strokePx);
                navShell.setStrokeColor(ColorStateList.valueOf(strokeColor));
            }
        }
    }

    /** 逐帧更新合并覆盖层纯净外框描边的内缩边距（动画期零对象分配）。 */
    public static void updateOverlayBorderInsets(@Nullable View overlayContent,
                                                 int left, int top, int right, int bottom) {
        if (overlayContent == null) {
            return;
        }
        Object existing = overlayContent.getTag(R.id.tag_cou_highlight);
        if (existing instanceof InsetStrokeDrawable) {
            ((InsetStrokeDrawable) existing).setInsets(left, top, right, bottom);
        }
    }

    /** 卸载挂在合并覆盖层上的纯净外框描边。 */
    public static void detachOverlayBorder(@Nullable View overlayContent) {
        if (overlayContent == null) {
            return;
        }
        Object existing = overlayContent.getTag(R.id.tag_cou_highlight);
        if (existing instanceof Drawable) {
            overlayContent.getOverlay().remove((Drawable) existing);
            overlayContent.setTag(R.id.tag_cou_highlight, null);
        }
    }

    /** 极简的纯净单色圆角描边层，仅用于合并态胶囊外缘以消灭接缝横线，无任何静态反光。 */
    private static final class InsetStrokeDrawable extends Drawable {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF rect = new RectF();
        private final float radiusPx;
        private int insetLeft;
        private int insetTop;
        private int insetRight;
        private int insetBottom;

        InsetStrokeDrawable(int strokePx, int color, float radiusPx,
                            int left, int top, int right, int bottom) {
            this.radiusPx = radiusPx;
            this.insetLeft = left;
            this.insetTop = top;
            this.insetRight = right;
            this.insetBottom = bottom;
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(strokePx);
            paint.setColor(color);
        }

        void setInsets(int left, int top, int right, int bottom) {
            if (insetLeft != left || insetTop != top
                    || insetRight != right || insetBottom != bottom) {
                insetLeft = left;
                insetTop = top;
                insetRight = right;
                insetBottom = bottom;
                invalidateSelf();
            }
        }

        @Override
        public void draw(@NonNull Canvas canvas) {
            Rect b = getBounds();
            float half = paint.getStrokeWidth() / 2f;
            float l = b.left + insetLeft + half;
            float t = b.top + insetTop + half;
            float r = b.right - insetRight - half;
            float bm = b.bottom - insetBottom - half;
            if (r <= l || bm <= t) {
                return;
            }
            float rad = Math.min(radiusPx, Math.min(r - l, bm - t) / 2f);
            rect.set(l, t, r, bm);
            canvas.drawRoundRect(rect, rad, rad, paint);
        }

        @Override
        public void setAlpha(int alpha) {
            paint.setAlpha(alpha);
            invalidateSelf();
        }

        @Override
        public void setColorFilter(@Nullable ColorFilter colorFilter) {
            paint.setColorFilter(colorFilter);
            invalidateSelf();
        }

        @Override
        public int getOpacity() {
            return PixelFormat.TRANSLUCENT;
        }
    }

    /** COUI 顶栏返回按钮：中性圆底 + 可选轮廓光 + 轻量弹性按压，替代裸箭头。 */
    public static void applyToolbarBackChrome(@NonNull Context context, @Nullable Toolbar toolbar) {
        if (toolbar == null || !AppearanceManager.isCoui(context)) {
            return;
        }
        Drawable backIcon = ContextCompat.getDrawable(context, R.drawable.ic_back);
        if (backIcon == null) {
            return;
        }
        Drawable iconCopy = backIcon.mutate();
        int onSurface = MaterialColors.getColor(toolbar,
                com.google.android.material.R.attr.colorOnSurface);
        // 用独立 ColorFilter 替代 setTint：避免被 LayerDrawable.setTintList(null) 连坐清空，
        // 保证深色模式雪白、浅色模式深黑，绝不退回矢量原始色。
        iconCopy.setColorFilter(new PorterDuffColorFilter(onSurface, PorterDuff.Mode.SRC_IN));

        float density = context.getResources().getDisplayMetrics().density;
        // 外框固定 48dp：Toolbar 的导航按钮按 FIT_CENTER 缩放图标，
        // 只有让 Drawable 的固有尺寸与按钮尺寸一致，圆底与箭头才不会被放大/位移。
        int box = Math.round(48f * density);
        int circleSize = Math.round(40f * density);
        int iconSize = Math.round(24f * density);
        int circleInset = (box - circleSize) / 2;
        int iconInset = (box - iconSize) / 2;

        // 预设配色用纯净圆底，跟随 Material 时取表面容器色，保证与各调色板协调
        int circleFill = AppearanceManager.couiFollowMaterial(context)
                ? MaterialColors.getColor(toolbar,
                        com.google.android.material.R.attr.colorSurfaceContainerHighest)
                : resolveColor(context, R.attr.twToolbarBackBgColor, R.color.coui_toolbar_back_bg);

        // 玻璃圆底：只保留很低的自身不透明度，让顶栏背后那层真实模糊透出来。
        // 暗色用「顶部白光 + 底部压暗」，浅色用「顶部淡白 + 底部淡灰」，模拟受光玻璃棱面；
        // 若这里仍然接近不透明，按钮就只会显示为一块半透明色块（看不到背后的模糊）。
        boolean night = CouiTouchGlowDrawable.isNight(context);
        // 圆底只保留很淡的一层：按钮区域要能看见背后同一份模糊材质（配合顶栏透镜），
        // 否则按钮会变成一颗不透明白圆，形变时与周围玻璃完全脱节。
        GradientDrawable circle = new GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM, new int[]{
                ColorUtils.setAlphaComponent(
                        ColorUtils.blendARGB(circleFill, Color.WHITE, night ? 0.34f : 0.16f),
                        night ? 0x2E : 0x4D),
                ColorUtils.setAlphaComponent(
                        ColorUtils.blendARGB(circleFill, Color.BLACK, 0.10f),
                        night ? 0x18 : 0x2A)});
        circle.setShape(GradientDrawable.OVAL);
        circle.setSize(circleSize, circleSize);
        // 轮廓光开启用 1dp 清晰描边，关闭保留 0.5dp 柔边避免浅色白圆隐身
        float strokeDp = AppearanceManager.couiRimLightEnabled(context) ? 1f : 0.5f;
        circle.setStroke(Math.max(1, Math.round(strokeDp * density)),
                ContextCompat.getColor(context, R.color.coui_back_border));

        // 顶部受光：自上而下渐隐的白色高光，让玻璃有明确受光方向而不是均匀半透明
        GradientDrawable sheen = new GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM, new int[]{
                ColorUtils.setAlphaComponent(Color.WHITE, night ? 0x2A : 0x38),
                ColorUtils.setAlphaComponent(Color.WHITE, 0x00)});
        sheen.setShape(GradientDrawable.OVAL);
        sheen.setSize(circleSize, circleSize);

        LayerDrawable layered = new LayerDrawable(new Drawable[]{circle, sheen, iconCopy});
        layered.setLayerInset(0, circleInset, circleInset, circleInset, circleInset);
        layered.setLayerInset(1, circleInset, circleInset, circleInset, circleInset);
        layered.setLayerInset(2, iconInset, iconInset, iconInset, iconInset);
        toolbar.setNavigationIcon(layered);
        // MaterialToolbar.setNavigationIcon 内部会对传入的 Drawable 执行 mutate() 拷贝并刷统一 tint，
        // 把圆底也染成纯色。这里直接操作 toolbar 实际持有的那份副本：清掉外层 tint，
        // 再给副本里的箭头层单独施加 PorterDuffColorFilter，确保浅色深黑、深色雪白。
        Drawable applied = toolbar.getNavigationIcon();
        if (applied != null) {
            DrawableCompat.setTintList(applied, null);
            Drawable unwrapped = DrawableCompat.unwrap(applied);
            if (unwrapped instanceof LayerDrawable
                    && ((LayerDrawable) unwrapped).getNumberOfLayers() > 2) {
                Drawable arrowLayer = ((LayerDrawable) unwrapped).getDrawable(2);
                if (arrowLayer != null) {
                    arrowLayer.setColorFilter(
                            new PorterDuffColorFilter(onSurface, PorterDuff.Mode.SRC_IN));
                }
            }
            applied.invalidateSelf();
        }

        // 为顶栏导航按钮挂载物理弹簧按压反馈：关闭按钮外的高光光晕
        // （光晕被 Toolbar 边界裁切会露出上下不可视边界），背景反馈由顶栏玻璃的局部透镜承担
        for (int i = 0; i < toolbar.getChildCount(); i++) {
            View child = toolbar.getChildAt(i);
            if (child instanceof ImageButton) {
                CouiMotionHelper.attachButtonPressDeform(child, false);
                break;
            }
        }
    }

    /**
     * 抽屉统一外观：24dp 顶圆角、顶部轮廓光描边、开启轮廓裁剪，并清掉 Material 自带的方角底。
     *
     * <p>只处理视觉，不改抽屉高度、滚动区或 Insets —— 这些仍由各抽屉自己的
     * {@link SheetChrome} 与内容逻辑决定，避免两种风格出现行为差异。
     */
    public static void applyBottomSheetChrome(@NonNull BottomSheetDialog dialog,
                                              @Nullable View root) {
        // r41 #3：无论 Classic 还是 COUI 风格，一律开启 Material 1.13 原生退场与预测性返回缩放跟手动画
        dialog.setDismissWithAnimation(true);
        // 大屏/横屏抽屉统一限宽居中，避免在平板或横屏上拉满全屏
        SheetChrome.applyResponsiveWidth(dialog);
        Context context = dialog.getContext();
        if (root == null || !AppearanceManager.isCoui(context)) {
            return;
        }
        float density = context.getResources().getDisplayMetrics().density;
        float topRadius = SHEET_RADIUS_DP * density;
        int fill = MaterialColors.getColor(root,
                com.google.android.material.R.attr.colorSurfaceContainerHigh);

        GradientDrawable bg = new GradientDrawable();
        bg.setColor(fill);
        bg.setCornerRadii(new float[]{topRadius, topRadius, topRadius, topRadius, 0f, 0f, 0f, 0f});
        if (AppearanceManager.couiRimLightEnabled(context)) {
            int stroke = Math.max(1, Math.round(RIM_STROKE_DP * density));
            bg.setStroke(stroke, rimLightColor(context));
            // 仅露出顶部与两个顶圆角的轮廓光，左右和底边负边距藏在屏幕外，不画多余边线
            LayerDrawable topOnlyRim = new LayerDrawable(new Drawable[]{bg});
            topOnlyRim.setLayerInset(0, -stroke, 0, -stroke, -stroke);
            root.setBackground(topOnlyRim);
        } else {
            root.setBackground(bg);
        }
        root.setClipToOutline(true);

        // 父容器自带方角背景会盖住上面的圆角：立即改为透明。
        // 不用 setOnShowListener —— 多个抽屉自身也用它，会互相覆盖。
        FrameLayout sheet = dialog.findViewById(
                com.google.android.material.R.id.design_bottom_sheet);
        if (sheet != null) {
            sheet.setBackgroundColor(Color.TRANSPARENT);
        } else {
            root.post(() -> {
                FrameLayout host = dialog.findViewById(
                        com.google.android.material.R.id.design_bottom_sheet);
                if (host != null) {
                    host.setBackgroundColor(Color.TRANSPARENT);
                }
            });
        }

        // 抽屉内容多是代码动态构建的，首帧后再遍历一次，把内部卡片一并收成 COUI 几何
        root.post(() -> applyCardsIn(context, root));
        // 拖杆跟手拉伸（COUI 的手势形变特性之一）
        CouiMotionHelper.attachSheetDragStretch(dialog, root);
    }

    // ------------------------------------------------------------------
    // 主题令牌读取
    // ------------------------------------------------------------------

    /** 卡片统一圆角（可由主题覆盖，默认 20dp）。 */
    static float cardRadius(Context context) {
        return resolveDimension(context, R.attr.twCardCornerRadius,
                CARD_RADIUS_DP * context.getResources().getDisplayMetrics().density);
    }

    /** 轮廓光描边色。 */
    public static int rimLightColor(@NonNull Context context) {
        return resolveColor(context, R.attr.twCardRimStrokeColor, R.color.coui_rim_light_stroke);
    }

    /** 卡片内分割线色。 */
    public static int dividerColor(@NonNull Context context) {
        return resolveColor(context, R.attr.twCardDividerColor, R.color.coui_divider);
    }

    /** 分段控件轨道底色。 */
    public static int controlTrackColor(@NonNull Context context) {
        return resolveColor(context, R.attr.twControlTrackColor, R.color.coui_control_track);
    }

    private static int resolveColor(Context context, int attr, int fallbackRes) {
        TypedValue tv = new TypedValue();
        if (context.getTheme().resolveAttribute(attr, tv, true)) {
            if (tv.resourceId != 0) {
                return ContextCompat.getColor(context, tv.resourceId);
            }
            // resolveRefs 会把 @color 引用解成最终 ARGB：只有确认为颜色类型时才直接采用，
            // 否则（例如被解成其他类型）退回兜底色，避免拿到 0 绘制成纯黑。
            if (tv.type >= TypedValue.TYPE_FIRST_COLOR_INT
                    && tv.type <= TypedValue.TYPE_LAST_COLOR_INT) {
                return tv.data;
            }
        }
        return ContextCompat.getColor(context, fallbackRes);
    }

    private static float resolveDimension(Context context, int attr, float fallback) {
        TypedValue tv = new TypedValue();
        if (context.getTheme().resolveAttribute(attr, tv, true)) {
            return tv.getDimension(context.getResources().getDisplayMetrics());
        }
        return fallback;
    }
}
