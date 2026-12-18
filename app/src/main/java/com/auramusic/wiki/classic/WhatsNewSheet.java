package com.auramusic.wiki.classic;

import android.app.Activity;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.graphics.drawable.GradientDrawable;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.google.android.material.bottomsheet.BottomSheetBehavior;
import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.color.MaterialColors;

/**
 * 原版 Material 3 侧的一次性「v1.3.0 更新亮点」底部抽屉。
 *
 * <p>仅在 {@link WhatsNewCatalog#shouldShow(android.content.Context)} 为真时弹出一次，
 * 提供「体验 COUI 17」与「保持原版」直达操作，任何关闭方式均记录已读避免反复打扰。
 */
final class WhatsNewSheet {

    private WhatsNewSheet() {
    }

    static boolean showIfNeeded(Activity activity) {
        if (activity == null || activity.isFinishing() || activity.isDestroyed()
                || !WhatsNewCatalog.shouldShow(activity)) {
            return false;
        }
        show(activity);
        return true;
    }

    private static void show(Activity activity) {
        LinearLayout root = (LinearLayout) LayoutInflater.from(activity)
                .inflate(R.layout.sheet_whats_new, null);
        LinearLayout list = root.findViewById(R.id.whats_new_list);
        MaterialButton secondary = root.findViewById(R.id.btn_whats_new_secondary);
        MaterialButton primary = root.findViewById(R.id.btn_whats_new_primary);

        int primaryColor = MaterialColors.getColor(
                root, androidx.appcompat.R.attr.colorPrimary, 0xFFB3261E);
        int containerColor = MaterialColors.getColor(
                root, com.google.android.material.R.attr.colorPrimaryContainer, 0x1FB3261E);
        int onContainerColor = MaterialColors.getColor(
                root, com.google.android.material.R.attr.colorOnPrimaryContainer, primaryColor);
        int titleColor = MaterialColors.getColor(
                root, com.google.android.material.R.attr.colorOnSurface, 0xFF1C1B1F);
        int descColor = MaterialColors.getColor(
                root, com.google.android.material.R.attr.colorOnSurfaceVariant, 0xFF49454F);

        float density = activity.getResources().getDisplayMetrics().density;
        int iconBoxSize = Math.round(40f * density);
        int iconSize = Math.round(20f * density);
        int iconCorner = Math.round(12f * density);
        int rowGap = Math.round(14f * density);
        int textStart = Math.round(14f * density);
        int descTop = Math.round(2f * density);

        java.util.List<WhatsNewCatalog.Highlight> items = WhatsNewCatalog.highlights();
        for (int i = 0; i < items.size(); i++) {
            WhatsNewCatalog.Highlight item = items.get(i);
            LinearLayout row = new LinearLayout(activity);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.TOP);
            LinearLayout.LayoutParams rowLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            if (i > 0) {
                rowLp.topMargin = rowGap;
            }
            row.setLayoutParams(rowLp);

            LinearLayout iconHost = new LinearLayout(activity);
            iconHost.setGravity(Gravity.CENTER);
            LinearLayout.LayoutParams iconHostLp = new LinearLayout.LayoutParams(iconBoxSize, iconBoxSize);
            iconHost.setLayoutParams(iconHostLp);
            GradientDrawable badge = new GradientDrawable();
            badge.setColor(containerColor);
            badge.setCornerRadius(iconCorner);
            iconHost.setBackground(badge);

            ImageView icon = new ImageView(activity);
            icon.setLayoutParams(new LinearLayout.LayoutParams(iconSize, iconSize));
            icon.setImageResource(item.iconRes);
            icon.setImageTintList(ColorStateList.valueOf(onContainerColor));
            icon.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            iconHost.addView(icon);
            row.addView(iconHost);

            LinearLayout textCol = new LinearLayout(activity);
            textCol.setOrientation(LinearLayout.VERTICAL);
            LinearLayout.LayoutParams textLp = new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            textLp.setMarginStart(textStart);
            textCol.setLayoutParams(textLp);

            TextView title = new TextView(activity);
            title.setText(item.titleRes);
            title.setTextColor(titleColor);
            title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f);
            title.setTypeface(title.getTypeface(), android.graphics.Typeface.BOLD);
            textCol.addView(title);

            TextView desc = new TextView(activity);
            desc.setText(item.descRes);
            desc.setTextColor(descColor);
            desc.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f);
            desc.setLineSpacing(2f * density, 1f);
            LinearLayout.LayoutParams descLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            descLp.topMargin = descTop;
            desc.setLayoutParams(descLp);
            textCol.addView(desc);

            row.addView(textCol);
            list.addView(row);
        }

        BottomSheetDialog dialog = new BottomSheetDialog(activity);
        dialog.setContentView(root);
        CouiStyleHelper.applyBottomSheetChrome(dialog, root);
        dialog.getBehavior().setSkipCollapsed(true);
        dialog.getBehavior().setState(BottomSheetBehavior.STATE_EXPANDED);

        // 任何关闭路径均标记已阅，保证单版本只提示一次
        dialog.setOnDismissListener(d -> WhatsNewCatalog.markSeen(activity));

        boolean alreadyCoui = AppearanceManager.isCoui(activity);
        if (alreadyCoui) {
            secondary.setVisibility(View.GONE);
            primary.setText(R.string.whats_new_action_done);
            primary.setOnClickListener(v -> {
                HapticsManager.tap(v);
                dialog.dismiss();
            });
        } else {
            secondary.setOnClickListener(v -> {
                HapticsManager.tap(v);
                dialog.dismiss();
            });
            primary.setOnClickListener(v -> {
                HapticsManager.confirm(v);
                WhatsNewCatalog.markSeen(activity);
                AppearanceManager.setUiStyle(activity, AppearanceManager.UI_STYLE_COUI);
                dialog.dismiss();
                Intent toCoui = new Intent(activity,
                        com.auramusic.wiki.classic.coui.CouiMainActivity.class);
                toCoui.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
                activity.startActivity(toCoui);
                activity.finish();
            });
        }

        dialog.show();
    }
}
