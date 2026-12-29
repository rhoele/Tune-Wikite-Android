package com.auramusic.wiki.classic;

import android.content.Context;
import android.content.res.Configuration;

import androidx.annotation.NonNull;

/**
 * 双 UI（Classic + COUI）共享的窗口尺寸分级与响应式布局策略（纯函数，无 UI 依赖）。
 *
 * <p>严格遵循 Material 3 WindowSizeClass 断点，不依赖静态 {@code sw600dp} 写死策略：
 * <ul>
 *   <li><b>COMPACT</b>：{@code widthDp < 600}（手机竖屏、极窄分屏）；</li>
 *   <li><b>MEDIUM</b>：{@code 600 <= widthDp < 840}（大屏手机、平板竖屏、折屏展开、中等分屏）；</li>
 *   <li><b>EXPANDED</b>：{@code widthDp >= 840}（平板横屏、大屏桌面窗口、宽屏横持手机）。</li>
 * </ul>
 * 同时以 {@link #isCompactHeight(int)}（{@code heightDp < 480}）识别手机横屏场景，
 * 区分「高而宽的平板横屏」与「矮而宽的手机横屏」。
 */
public final class WindowLayoutMetrics {

    public enum WidthClass {
        COMPACT,
        MEDIUM,
        EXPANDED
    }

    public static final int BREAKPOINT_MEDIUM_DP = 600;
    public static final int BREAKPOINT_EXPANDED_DP = 840;
    public static final int COMPACT_HEIGHT_THRESHOLD_DP = 480;
    public static final int COMPACT_LANDSCAPE_MIN_WIDTH_DP = 560;
    /** 双列贡献卡片所需的最小窗口宽度：保证每张卡片可用宽度 >= 316dp，避免封面+三胶囊横向挤压。 */
    public static final int TWO_COLUMN_MIN_WIDTH_DP = 680;

    public static final int CONTENT_MAX_WIDTH_MEDIUM_DP = 720;
    public static final int CONTENT_MAX_WIDTH_EXPANDED_DP = 840;
    public static final int GRID_MAX_WIDTH_EXPANDED_DP = 960;

    public static final int FLOATING_NAV_MAX_WIDTH_DP = 560;
    public static final int ATTACHED_NAV_CONTENT_MAX_WIDTH_DP = 640;
    public static final int MINI_PLAYER_MAX_WIDTH_DP = 560;

    public static final int SHEET_MAX_WIDTH_MEDIUM_DP = 600;
    public static final int SHEET_MAX_WIDTH_EXPANDED_DP = 640;
    public static final int TWO_PANE_MIN_WIDTH_DP = 720;
    public static final int TWO_PANE_SHEET_MIN_WIDTH_DP = 680;
    public static final int TWO_PANE_SHEET_MAX_WIDTH_DP = 880;
    public static final int NAV_RAIL_WIDTH_DP = 76;
    public static final int RAIL_MINI_PLAYER_MAX_WIDTH_DP = 360;
    public static final int RAIL_MINI_PLAYER_SIDE_BY_SIDE_MIN_WIDTH_DP = 288;
    public static final int RAIL_PAGER_MAX_WIDTH_DP = 360;
    public static final int RAIL_PAGER_SIDE_BY_SIDE_MAX_WIDTH_DP = 340;
    public static final int RAIL_PAGER_SIDE_BY_SIDE_MIN_WIDTH_DP = 304;
    public static final int RAIL_BOTTOM_SIDE_BY_SIDE_GAP_DP = 12;

    private WindowLayoutMetrics() {
    }

    @NonNull
    public static WidthClass widthClass(int widthDp) {
        if (widthDp >= BREAKPOINT_EXPANDED_DP) {
            return WidthClass.EXPANDED;
        }
        if (widthDp >= BREAKPOINT_MEDIUM_DP) {
            return WidthClass.MEDIUM;
        }
        return WidthClass.COMPACT;
    }

    public static boolean isCompactHeight(int heightDp) {
        return heightDp > 0 && heightDp < COMPACT_HEIGHT_THRESHOLD_DP;
    }

    /** 手机横屏特征：高度紧凑（< 480dp）且宽度较宽（>= 560dp）。 */
    public static boolean isCompactLandscape(int widthDp, int heightDp) {
        return isCompactHeight(heightDp) && widthDp >= COMPACT_LANDSCAPE_MIN_WIDTH_DP;
    }

    /** 是否属于宽屏窗口（平板横屏、横持宽屏手机或宽分屏）：用于小标题栏、居中限宽等策略。 */
    public static boolean isWideWindow(int widthDp, int heightDp) {
        return widthDp >= BREAKPOINT_EXPANDED_DP
                || (widthDp >= BREAKPOINT_MEDIUM_DP && heightDp < widthDp);
    }

    /** 贡献卡片网格列数：手机竖屏与窄分屏（< 680dp）为 1 列，宽屏（>= 680dp）为 2 列。 */
    public static int contributionColumns(int widthDp) {
        return widthDp >= TWO_COLUMN_MIN_WIDTH_DP ? 2 : 1;
    }

    /**
     * 表单/阅读/设置页的内容最大宽度（dp）；返回 0 表示不限制（Compact 全宽）。
     */
    public static int contentMaxWidthDp(int widthDp) {
        WidthClass wc = widthClass(widthDp);
        if (wc == WidthClass.EXPANDED) {
            return CONTENT_MAX_WIDTH_EXPANDED_DP;
        }
        if (wc == WidthClass.MEDIUM) {
            return CONTENT_MAX_WIDTH_MEDIUM_DP;
        }
        return 0;
    }

    /**
     * 贡献卡片列表区最大宽度（dp）：2 列模式放宽至 960dp，1 列中等宽屏收敛至 640dp，Compact 不限制。
     */
    public static int gridMaxWidthDp(int widthDp) {
        if (widthDp >= TWO_COLUMN_MIN_WIDTH_DP) {
            return GRID_MAX_WIDTH_EXPANDED_DP;
        }
        if (widthDp >= BREAKPOINT_MEDIUM_DP) {
            return 640;
        }
        return 0;
    }

    /**
     * 悬浮底栏与迷你播放器在宽屏下的居中最大宽度（dp）；Compact（手机竖屏）返回 0 表示保持原全宽边距。
     */
    public static int floatingChromeMaxWidthDp(int widthDp) {
        return widthDp >= BREAKPOINT_MEDIUM_DP ? FLOATING_NAV_MAX_WIDTH_DP : 0;
    }

    /**
     * 底部抽屉（BottomSheet）响应式最大宽度（dp）；Compact 返回 0 表示撑满屏幕宽。
     */
    public static int sheetMaxWidthDp(int widthDp) {
        WidthClass wc = widthClass(widthDp);
        if (wc == WidthClass.EXPANDED) {
            return SHEET_MAX_WIDTH_EXPANDED_DP;
        }
        if (wc == WidthClass.MEDIUM) {
            return Math.min(Math.max(480, widthDp - 32), SHEET_MAX_WIDTH_MEDIUM_DP);
        }
        return 0;
    }

    /** 抽屉最大可用高度占比：紧凑横屏稍微放宽以保底栏按钮可见，高窗口留出顶部呼吸空间。 */
    public static float sheetMaxHeightFraction(int heightDp) {
        return isCompactHeight(heightDp) ? 0.92f : 0.88f;
    }

    /** 是否启用左侧 Navigation Rail 替代底部导航栏（平板与手机横屏释放垂直高度，手机竖屏维持底栏）。 */
    public static boolean useNavigationRail(int widthDp, int heightDp) {
        return widthDp >= BREAKPOINT_MEDIUM_DP || isCompactLandscape(widthDp, heightDp);
    }

    /** 是否启用主页面左右双栏布局（Supporting Pane / Two-Pane Workbench）。 */
    public static boolean useTwoPane(int widthDp, int heightDp) {
        return widthDp >= TWO_PANE_MIN_WIDTH_DP;
    }

    /** 复合型抽屉（音频试听、评论、表单等）是否转为宽屏双栏面板以成倍提升列表信息密度。 */
    public static boolean useTwoPaneSheet(int widthDp, int heightDp) {
        return widthDp >= TWO_PANE_SHEET_MIN_WIDTH_DP || isCompactLandscape(widthDp, heightDp);
    }

    /** 宽屏双栏抽屉的最大宽度（dp）。 */
    public static int twoPaneSheetMaxWidthDp(int widthDp) {
        if (widthDp <= 0) {
            return TWO_PANE_SHEET_MAX_WIDTH_DP;
        }
        return Math.min(TWO_PANE_SHEET_MAX_WIDTH_DP, Math.max(600, widthDp - 32));
    }

    /** 双栏页面左侧固定控制/概览栏宽度（dp）。 */
    public static int twoPaneLeftWidthDp(int widthDp) {
        if (widthDp >= 1000) {
            return 380;
        }
        if (widthDp >= 840) {
            return 348;
        }
        return 320;
    }

    /**
     * 歌曲百科双栏左栏宽度（dp），基于实际可用容器宽度计算，避免横屏窄内容区挤压标题或右栏资料表。
     */
    public static int wikiTwoPaneLeftWidthDp(int contentWidthDp) {
        if (contentWidthDp >= 1040) {
            return 388;
        }
        if (contentWidthDp >= 860) {
            return 356;
        }
        if (contentWidthDp >= 700) {
            return Math.min(340, Math.max(300, Math.round(contentWidthDp * 0.42f)));
        }
        return Math.max(260, Math.round(contentWidthDp * 0.44f));
    }

    /**
     * COUI「我的贡献」宽屏 / 横屏双栏左侧控制栏宽度（dp）：
     * 手机横屏（内容区约 811dp）收敛至 ~284dp 以给右侧卡片流留出 520dp+ 舒展宽度；
     * 平板横屏（>= 1080dp）适度放宽至 328dp，让右栏保持 >= 600dp 自动展开 2 列卡片网格。
     */
    public static int contribTwoPaneLeftWidthDp(int contentWidthDp) {
        if (contentWidthDp >= 1080) {
            return 328;
        }
        if (contentWidthDp >= 900) {
            return 304;
        }
        if (contentWidthDp >= 720) {
            return Math.min(296, Math.max(264, Math.round(contentWidthDp * 0.35f)));
        }
        return Math.max(248, Math.round(contentWidthDp * 0.38f));
    }

    /**
     * 双栏抽屉（音频试听 / 评论 / 贡献表单等）内容区实时安全高度（dp）：
     * 基于真实窗口高度扣除顶部系统栏+拖杆+标题栏与底部安全留白，根治紧凑横屏写死 284/304dp 导致的溢出。
     */
    public static int twoPaneSheetContentHeightDp(
            int windowHeightDp,
            int headerOverheadDp,
            int bottomOverheadDp,
            boolean compactLandscape,
            int tabletMaxDp) {
        if (windowHeightDp <= 0) {
            return compactLandscape ? 260 : tabletMaxDp;
        }
        int usable = windowHeightDp - Math.max(0, headerOverheadDp) - Math.max(0, bottomOverheadDp);
        int floor = compactLandscape ? 196 : 260;
        int ceil = compactLandscape ? Math.max(floor, usable) : Math.max(floor, Math.min(tabletMaxDp, usable));
        return Math.max(floor, Math.min(ceil, usable));
    }

    /**
     * 音频试听双栏抽屉左侧播控栏权重：较窄横屏稍微放宽左栏至 0.50，防止 3 枚操作按钮挤压截断；
     * 平板宽抽屉保持 0.45 / 0.55 以优先展示更宽的播放队列。
     */
    public static float audioSheetLeftWeight(int sheetWidthDp) {
        if (sheetWidthDp > 0 && sheetWidthDp < 780) {
            return 0.50f;
        }
        return 0.45f;
    }

    /** 百科双列短字段是否应自动堆叠为单列（窄右栏或大字号防取值列挤压成竖排）。 */
    public static boolean shouldStackWikiFieldPair(int rightPaneWidthDp, float fontScale) {
        return (rightPaneWidthDp > 0 && rightPaneWidthDp < 420) || fontScale >= 1.25f;
    }

    /** 百科字段标签宽度（dp）：窄字段收窄至 68dp，避免 88dp 标签在双列中吞掉超过一半宽度。 */
    public static int wikiFieldLabelWidthDp(int fieldWidthDp) {
        if (fieldWidthDp > 0 && fieldWidthDp < 195) {
            return 68;
        }
        if (fieldWidthDp > 0 && fieldWidthDp < 240) {
            return 76;
        }
        return 88;
    }

    /** Navigation Rail 胶囊推荐宽度（dp）：大字号时适度放宽避免标签裁切。 */
    public static int navRailCapsuleWidthDp(float fontScale) {
        if (fontScale >= 1.25f) {
            return 84;
        }
        if (fontScale >= 1.1f) {
            return 78;
        }
        return 74;
    }

    /**
     * 计算 COUI 音频悬浮球在给定窗口尺寸、安全区与方向变化下的安全停靠坐标（纯函数）。
     */
    @NonNull
    public static float[] computeFloatingDockPosition(
            float windowWidthPx,
            float windowHeightPx,
            float containerPx,
            float marginPx,
            float leftSafeInsetPx,
            float rightSafeInsetPx,
            float topSafeInsetPx,
            float bottomSafeInsetPx,
            float bottomClearancePx,
            boolean preferRight,
            float preferYFraction,
            float currentX,
            float currentY,
            boolean initialized,
            boolean orientationOrWidthChanged) {
        float leftX = Math.max(marginPx, leftSafeInsetPx + marginPx);
        float rightX = Math.max(leftX, windowWidthPx - containerPx - Math.max(marginPx, rightSafeInsetPx + marginPx));
        float minY = Math.max(marginPx, topSafeInsetPx + marginPx);
        float maxY = Math.max(minY, windowHeightPx - containerPx - bottomSafeInsetPx - Math.max(0f, bottomClearancePx) - marginPx);

        float clampedFrac = Math.max(0.05f, Math.min(0.95f, preferYFraction));
        float targetX;
        float targetY;
        if (!initialized || orientationOrWidthChanged) {
            targetX = preferRight ? rightX : leftX;
            targetY = clamp(windowHeightPx * clampedFrac, minY, maxY);
        } else {
            targetX = clamp(currentX, leftX, rightX);
            targetY = clamp(currentY, minY, maxY);
        }
        return new float[]{targetX, targetY, leftX, rightX, minY, maxY};
    }

    public static int screenWidthDp(@NonNull Context context) {
        Configuration cfg = context.getResources().getConfiguration();
        if (cfg.screenWidthDp > 0) {
            return cfg.screenWidthDp;
        }
        float density = context.getResources().getDisplayMetrics().density;
        return Math.round(context.getResources().getDisplayMetrics().widthPixels / Math.max(1f, density));
    }

    public static int screenHeightDp(@NonNull Context context) {
        Configuration cfg = context.getResources().getConfiguration();
        if (cfg.screenHeightDp > 0) {
            return cfg.screenHeightDp;
        }
        float density = context.getResources().getDisplayMetrics().density;
        return Math.round(context.getResources().getDisplayMetrics().heightPixels / Math.max(1f, density));
    }

    private static float clamp(float value, float min, float max) {
        return Math.max(min, Math.min(max, value));
    }
}
