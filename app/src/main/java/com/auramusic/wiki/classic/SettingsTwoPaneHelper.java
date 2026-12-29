package com.auramusic.wiki.classic;

import android.app.Activity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * Classic（MD3E）设置主页与二级设置子页通用双栏布局助手。
 *
 * <p>仅在 {@link WindowLayoutMetrics#useTwoPane(int, int)} 为真（{@code widthDp >= 720}）时，
 * 将 {@link MaxWidthLinearLayout} 内按顺序排列的分组视图重排为平衡的左右两列卡片网格，
 * 手机竖屏与窄分屏保持原 XML 单列结构零改动。
 */
final class SettingsTwoPaneHelper {

    private SettingsTwoPaneHelper() {
    }

    /**
     * 按直接子视图数量切分为左右两列（自动避开将分组标题与紧邻卡片拆散：
     * 优先在传入的 {@code splitIndex} 处切分；若 {@code splitIndex <= 0}，则按偶数边界中分）。
     *
     * @return 是否成功应用了双栏布局
     */
    static boolean applyTwoColumn(
            @NonNull Activity activity,
            @Nullable MaxWidthLinearLayout container,
            int maxWidthDp,
            int splitIndex) {
        if (container == null) {
            return false;
        }
        int wDp = WindowLayoutMetrics.screenWidthDp(activity);
        int hDp = WindowLayoutMetrics.screenHeightDp(activity);
        if (!WindowLayoutMetrics.useTwoPane(wDp, hDp)) {
            return false;
        }
        int count = container.getChildCount();
        if (count < 2) {
            return false;
        }
        int resolvedSplit = splitIndex > 0 && splitIndex < count ? splitIndex : (count + 1) / 2;
        if (resolvedSplit <= 0 || resolvedSplit >= count) {
            return false;
        }

        List<View> children = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            children.add(container.getChildAt(i));
        }
        container.removeAllViews();
        container.setCustomMaxWidthDp(maxWidthDp > 0 ? maxWidthDp : 1140);

        float d = activity.getResources().getDisplayMetrics().density;
        LinearLayout columns = new LinearLayout(activity);
        columns.setOrientation(LinearLayout.HORIZONTAL);
        columns.setBaselineAligned(false);

        LinearLayout leftCol = new LinearLayout(activity);
        leftCol.setOrientation(LinearLayout.VERTICAL);
        LinearLayout rightCol = new LinearLayout(activity);
        rightCol.setOrientation(LinearLayout.VERTICAL);

        for (int i = 0; i < children.size(); i++) {
            View child = children.get(i);
            if (i < resolvedSplit) {
                leftCol.addView(child);
            } else {
                if (i == resolvedSplit && child.getLayoutParams() instanceof ViewGroup.MarginLayoutParams) {
                    ((ViewGroup.MarginLayoutParams) child.getLayoutParams()).topMargin = 0;
                }
                rightCol.addView(child);
            }
        }

        LinearLayout.LayoutParams leftLp = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        leftLp.setMarginEnd(Math.round(12f * d));
        LinearLayout.LayoutParams rightLp = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        rightLp.setMarginStart(Math.round(12f * d));
        columns.addView(leftCol, leftLp);
        columns.addView(rightCol, rightLp);
        container.addView(columns, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        return true;
    }

    /**
     * 查找包含在指定滚动容器内的首个 {@link MaxWidthLinearLayout}（用于无显式 ID 的既有 XML 布局）。
     */
    @Nullable
    static MaxWidthLinearLayout findMaxWidthContainer(@Nullable View root) {
        if (root == null) {
            return null;
        }
        if (root instanceof MaxWidthLinearLayout) {
            return (MaxWidthLinearLayout) root;
        }
        if (root instanceof ViewGroup) {
            ViewGroup vg = (ViewGroup) root;
            for (int i = 0; i < vg.getChildCount(); i++) {
                MaxWidthLinearLayout found = findMaxWidthContainer(vg.getChildAt(i));
                if (found != null) {
                    return found;
                }
            }
        }
        return null;
    }

    /**
     * 按显式左右权重重组为左右双栏（如左预览/概览 44% + 右控制表单 56%）。
     */
    static boolean applyWeightedTwoColumn(
            @NonNull Activity activity,
            @Nullable MaxWidthLinearLayout container,
            int maxWidthDp,
            int splitIndex,
            float leftWeight,
            float rightWeight) {
        if (container == null) {
            return false;
        }
        int wDp = WindowLayoutMetrics.screenWidthDp(activity);
        int hDp = WindowLayoutMetrics.screenHeightDp(activity);
        if (!WindowLayoutMetrics.useTwoPane(wDp, hDp)) {
            return false;
        }
        int count = container.getChildCount();
        if (count < 2 || splitIndex <= 0 || splitIndex >= count) {
            return false;
        }
        List<View> children = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            children.add(container.getChildAt(i));
        }
        container.removeAllViews();
        container.setCustomMaxWidthDp(maxWidthDp > 0 ? maxWidthDp : 1140);

        float d = activity.getResources().getDisplayMetrics().density;
        LinearLayout columns = new LinearLayout(activity);
        columns.setOrientation(LinearLayout.HORIZONTAL);
        columns.setBaselineAligned(false);

        LinearLayout leftCol = new LinearLayout(activity);
        leftCol.setOrientation(LinearLayout.VERTICAL);
        LinearLayout rightCol = new LinearLayout(activity);
        rightCol.setOrientation(LinearLayout.VERTICAL);

        for (int i = 0; i < children.size(); i++) {
            View child = children.get(i);
            if (i < splitIndex) {
                leftCol.addView(child);
            } else {
                if (i == splitIndex && child.getLayoutParams() instanceof ViewGroup.MarginLayoutParams) {
                    ((ViewGroup.MarginLayoutParams) child.getLayoutParams()).topMargin = 0;
                }
                rightCol.addView(child);
            }
        }

        LinearLayout.LayoutParams leftLp = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, Math.max(0.2f, leftWeight));
        leftLp.setMarginEnd(Math.round(12f * d));
        LinearLayout.LayoutParams rightLp = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, Math.max(0.2f, rightWeight));
        rightLp.setMarginStart(Math.round(12f * d));
        columns.addView(leftCol, leftLp);
        columns.addView(rightCol, rightLp);
        container.addView(columns, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        return true;
    }
}
