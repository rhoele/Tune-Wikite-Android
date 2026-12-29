package com.auramusic.wiki.classic;

import android.app.Activity;
import android.view.View;
import android.widget.LinearLayout;

import androidx.annotation.Nullable;

import com.google.android.material.bottomsheet.BottomSheetBehavior;
import com.google.android.material.bottomsheet.BottomSheetDialog;

/**
 * 轻量二级菜单抽屉：标题 + 一组矩形列表项 + 取消。
 *
 * <p>评论目标选择、多曲目专辑选曲这类「让用户明确选一项」的动作统一走这里，
 * 与设置页、封面选择等处的列表控件保持同一套视觉语言；不使用层层嵌套的 Dialog。
 */
final class OptionSheet {

    interface OnPick {
        void onPick(int index);
    }

    private OptionSheet() {
    }

    /**
     * @param items     主标题（必填）
     * @param subtitles 可选副标题，长度不足或有空洞时按空串处理
     */
    static void show(Activity activity, CharSequence title, CharSequence[] items,
                     @Nullable CharSequence[] subtitles, OnPick onPick) {
        show(activity, title, items, subtitles, -1, onPick);
    }

    /**
     * @param checkedIndex 当前已选项的下标（-1 表示没有），会在行尾显示主色对勾
     */
    static void show(Activity activity, CharSequence title, CharSequence[] items,
                     @Nullable CharSequence[] subtitles, int checkedIndex, OnPick onPick) {
        if (activity == null || activity.isFinishing() || activity.isDestroyed()) {
            return;
        }
        if (items == null || items.length == 0 || onPick == null) {
            return;
        }
        if (AppearanceManager.isCoui(activity)) {
            CouiBusinessSheets.showOptionSheet(activity, title, items, subtitles, checkedIndex, onPick);
            return;
        }
        BottomSheetDialog dialog = new BottomSheetDialog(activity);
        LinearLayout root = new LinearLayout(activity);
        root.setOrientation(LinearLayout.VERTICAL);
        int pad = dp(activity, 16);
        root.setPadding(pad, dp(activity, 4), pad, dp(activity, 16));

        SheetChrome.addDragHandle(activity, root);

        android.widget.TextView tvTitle = new android.widget.TextView(activity);
        tvTitle.setText(title);
        tvTitle.setTextAppearance(com.google.android.material.R.style
                .TextAppearance_Material3_TitleMedium);
        tvTitle.setTextColor(com.google.android.material.color.MaterialColors.getColor(tvTitle,
                com.google.android.material.R.attr.colorOnSurface));
        tvTitle.setMaxLines(2);
        tvTitle.setEllipsize(android.text.TextUtils.TruncateAt.END);
        root.addView(tvTitle);

        androidx.core.widget.NestedScrollView scroll = new androidx.core.widget.NestedScrollView(activity);
        LinearLayout list = new LinearLayout(activity);
        list.setOrientation(LinearLayout.VERTICAL);
        scroll.addView(list, new androidx.core.widget.NestedScrollView.LayoutParams(
                androidx.core.widget.NestedScrollView.LayoutParams.MATCH_PARENT,
                androidx.core.widget.NestedScrollView.LayoutParams.WRAP_CONTENT));
        LinearLayout.LayoutParams scrollLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        scrollLp.topMargin = dp(activity, 8);
        root.addView(scroll, scrollLp);

        for (int i = 0; i < items.length; i++) {
            final int index = i;
            Md3ListItemView row = new Md3ListItemView(activity);
            row.setTitle(items[i]);
            if (subtitles != null && i < subtitles.length && subtitles[i] != null
                    && subtitles[i].length() > 0) {
                row.setSupporting(subtitles[i]);
            }
            row.setTrailingMode(Md3ListItemView.TRAILING_NONE);
            if (i == checkedIndex) {
                // 已选项用主色对勾标记，避免只靠背景高亮判断
                row.setTrailingMode(Md3ListItemView.TRAILING_VALUE_PLAIN);
                row.setTrailingValue("✓");
                row.setTrailingValueColor(android.content.res.ColorStateList.valueOf(
                        com.google.android.material.color.MaterialColors.getColor(row,
                                androidx.appcompat.R.attr.colorPrimary)));
            }
            row.setPadding(dp(activity, 4), row.getPaddingTop(), dp(activity, 4), row.getPaddingBottom());
            row.setOnClickListener(v -> {
                HapticsManager.tap(v);
                dialog.dismiss();
                onPick.onPick(index);
            });
            list.addView(row);
        }

        dialog.setContentView(root);
        CouiStyleHelper.applyBottomSheetChrome(dialog, root);
        SheetChrome.applyBottomInset(root, 16);
        BottomSheetBehavior<?> behavior = dialog.getBehavior();
        behavior.setSkipCollapsed(true);
        behavior.setState(BottomSheetBehavior.STATE_EXPANDED);
        dialog.show();
        SheetChrome.fitScrollHeightReserving(activity, root, scroll, list, 0.65f, 0);
    }

    private static int dp(android.content.Context context, int value) {
        return Math.round(value * context.getResources().getDisplayMetrics().density);
    }
}
