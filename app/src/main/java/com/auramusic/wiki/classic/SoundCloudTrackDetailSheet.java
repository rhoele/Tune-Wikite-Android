package com.auramusic.wiki.classic;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.annotation.Nullable;
import androidx.core.content.res.ResourcesCompat;
import androidx.core.graphics.ColorUtils;

import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.google.android.material.color.MaterialColors;

import java.util.Locale;

/**
 * 原版 MD3 声云单曲元数据详情与一键复制抽屉。
 */
final class SoundCloudTrackDetailSheet {

    private SoundCloudTrackDetailSheet() {
    }

    static void show(Context context,
                     int trackNo,
                     SoundCloudSetClient.Track item,
                     @Nullable SoundCloudSetClient.Set set,
                     @Nullable java.util.function.Consumer<String> onFeedback) {
        if (context == null || item == null) {
            return;
        }
        BottomSheetDialog dialog = new BottomSheetDialog(context);
        float density = context.getResources().getDisplayMetrics().density;
        int padH = Math.round(20 * density);
        int padV = Math.round(16 * density);

        LinearLayout root = new LinearLayout(context);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(padH, Math.round(12 * density), padH, padV);

        int surfaceColor = MaterialColors.getColor(
                root, com.google.android.material.R.attr.colorOnSurface);
        int secondaryColor = MaterialColors.getColor(
                root, com.google.android.material.R.attr.colorOnSurfaceVariant);
        int primaryColor = MaterialColors.getColor(
                root, androidx.appcompat.R.attr.colorPrimary);
        int outlineVariant = MaterialColors.getColor(
                root, com.google.android.material.R.attr.colorOutlineVariant);
        int chipNeutralFill = MaterialColors.getColor(
                root, com.google.android.material.R.attr.colorSurfaceContainerHighest);
        int chipPrimaryFill = ColorUtils.setAlphaComponent(primaryColor, 36);
        int ripplePrimary = ColorUtils.setAlphaComponent(primaryColor, 56);
        int rippleNeutral = ColorUtils.setAlphaComponent(surfaceColor, 36);

        Typeface displayFont = null;
        Typeface displayMedium = null;
        try {
            displayFont = ResourcesCompat.getFont(context, R.font.app_display);
            if (displayFont != null) {
                displayMedium = android.os.Build.VERSION.SDK_INT >= 28
                        ? Typeface.create(displayFont, 500, false)
                        : Typeface.create(displayFont, Typeface.BOLD);
            }
        } catch (Exception ignored) {
        }

        // 顶部拖拽条
        View handle = new View(context);
        GradientDrawable handleBg = new GradientDrawable();
        handleBg.setColor(ColorUtils.setAlphaComponent(secondaryColor, 96));
        handleBg.setCornerRadius(999 * density);
        handle.setBackground(handleBg);
        LinearLayout.LayoutParams handleLp = new LinearLayout.LayoutParams(
                Math.round(36 * density), Math.round(4 * density));
        handleLp.gravity = Gravity.CENTER_HORIZONTAL;
        handleLp.bottomMargin = Math.round(14 * density);
        root.addView(handle, handleLp);

        String titleText = TextUtils.isEmpty(item.title) ? item.url : item.title.trim();
        TextView tvTitle = new TextView(context);
        tvTitle.setText(trackNo > 0 ? (trackNo + ". " + titleText) : titleText);
        tvTitle.setTextSize(17f);
        tvTitle.setTextColor(surfaceColor);
        if (displayMedium != null) {
            tvTitle.setTypeface(displayMedium);
        } else {
            tvTitle.setTypeface(tvTitle.getTypeface(), Typeface.BOLD);
        }
        root.addView(tvTitle);

        String preferredArtist = SoundCloudDownloadStatus.preferredCopyArtist(item.artist, item.mainArtist);
        String uploader = item.artist == null ? "" : item.artist.trim();
        boolean showUploader = !uploader.isEmpty()
                && !SoundCloudDownloadStatus.mainArtistIncludesUploader(preferredArtist, uploader);
        String rawDate = !TextUtils.isEmpty(item.releaseDate)
                ? item.releaseDate : (set == null ? "" : set.releaseDate);
        String dateText = SoundCloudDownloadStatus.normalizeDateOnly(rawDate);
        String genreText = (!TextUtils.isEmpty(item.genre)
                ? item.genre : (set == null ? "" : set.genre)).trim();
        String descText = item.description == null ? "" : item.description.trim();

        LinearLayout metaBox = new LinearLayout(context);
        metaBox.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams metaLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        metaLp.topMargin = Math.round(10 * density);
        if (!preferredArtist.isEmpty()) {
            addKvRow(context, metaBox, context.getString(R.string.sc_track_detail_artist),
                    preferredArtist, secondaryColor, surfaceColor, displayFont, density);
        }
        if (showUploader) {
            addKvRow(context, metaBox, context.getString(R.string.sc_track_detail_uploader),
                    uploader, secondaryColor, surfaceColor, displayFont, density);
        }
        if (item.durationMs > 0L) {
            long sec = item.durationMs / 1000L;
            String dur = String.format(Locale.US, "%d:%02d", sec / 60L, sec % 60L);
            addKvRow(context, metaBox, context.getString(R.string.sc_track_detail_duration),
                    dur, secondaryColor, surfaceColor, displayFont, density);
        }
        if (!dateText.isEmpty()) {
            addKvRow(context, metaBox, context.getString(R.string.sc_track_detail_date),
                    dateText, secondaryColor, surfaceColor, displayFont, density);
        }
        if (!genreText.isEmpty()) {
            addKvRow(context, metaBox, context.getString(R.string.sc_track_detail_genre),
                    genreText, secondaryColor, surfaceColor, displayFont, density);
        }
        if (metaBox.getChildCount() > 0) {
            root.addView(metaBox, metaLp);
        }

        if (!descText.isEmpty()) {
            addDivider(context, root, outlineVariant, density);
            TextView tvDescLabel = new TextView(context);
            tvDescLabel.setText(R.string.sc_track_detail_desc);
            tvDescLabel.setTextSize(12.5f);
            tvDescLabel.setTextColor(secondaryColor);
            root.addView(tvDescLabel);

            TextView tvDesc = new TextView(context);
            tvDesc.setText(descText);
            tvDesc.setTextSize(13.5f);
            tvDesc.setTextColor(surfaceColor);
            tvDesc.setLineSpacing(0f, 1.25f);
            if (displayFont != null) {
                tvDesc.setTypeface(displayFont);
            }
            LinearLayout.LayoutParams descLp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            descLp.topMargin = Math.round(6 * density);
            root.addView(tvDesc, descLp);
        }

        addDivider(context, root, outlineVariant, density);

        com.google.android.material.chip.ChipGroup actions =
                new com.google.android.material.chip.ChipGroup(context);
        actions.setChipSpacingHorizontal(Math.round(8 * density));
        actions.setChipSpacingVertical(Math.round(8 * density));

        String combo = SoundCloudDownloadStatus.formatArtistAndTitleCopy(
                item.artist, item.mainArtist, titleText);
        if (!titleText.isEmpty()) {
            String lbl = context.getString(R.string.sc_track_copy_title);
            actions.addView(makeActionPill(context, lbl, chipPrimaryFill, primaryColor, ripplePrimary,
                    density, () -> copy(context, lbl, titleText, onFeedback)));
        }
        if (!preferredArtist.isEmpty()) {
            String lbl = context.getString(R.string.sc_track_copy_artist);
            actions.addView(makeActionPill(context, lbl, chipPrimaryFill, primaryColor, ripplePrimary,
                    density, () -> copy(context, lbl, preferredArtist, onFeedback)));
        }
        if (!combo.isEmpty() && !preferredArtist.isEmpty() && !titleText.isEmpty()) {
            String lbl = context.getString(R.string.sc_track_copy_artist_title);
            actions.addView(makeActionPill(context, lbl, chipNeutralFill, surfaceColor, rippleNeutral,
                    density, () -> copy(context, lbl, combo, onFeedback)));
        }
        if (!descText.isEmpty()) {
            String lbl = context.getString(R.string.sc_track_copy_desc);
            actions.addView(makeActionPill(context, lbl, chipNeutralFill, surfaceColor, rippleNeutral,
                    density, () -> copy(context, lbl, descText, onFeedback)));
        }
        if (!TextUtils.isEmpty(item.url)) {
            String lbl = context.getString(R.string.sc_track_copy_link);
            actions.addView(makeActionPill(context, lbl, chipNeutralFill, surfaceColor, rippleNeutral,
                    density, () -> copy(context, lbl, item.url, onFeedback)));
        }
        root.addView(actions);

        androidx.core.widget.NestedScrollView outer = new androidx.core.widget.NestedScrollView(context);
        outer.setOverScrollMode(View.OVER_SCROLL_NEVER);
        outer.addView(root);
        dialog.setContentView(outer);
        CouiStyleHelper.applyBottomSheetChrome(dialog, outer);
        SheetChrome.applyBottomInset(root, 16);
        dialog.getBehavior().setSkipCollapsed(true);
        dialog.getBehavior().setState(
                com.google.android.material.bottomsheet.BottomSheetBehavior.STATE_EXPANDED);
        dialog.show();
    }

    private static void addKvRow(Context context, LinearLayout parent, String label, String value,
                                 int labelColor, int valueColor, @Nullable Typeface displayFont,
                                 float density) {
        LinearLayout row = new LinearLayout(context);
        row.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams rowLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        rowLp.topMargin = Math.round(4 * density);

        TextView tvLabel = new TextView(context);
        tvLabel.setText(label);
        tvLabel.setTextSize(13f);
        tvLabel.setTextColor(labelColor);
        LinearLayout.LayoutParams lLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lLp.setMarginEnd(Math.round(10 * density));
        row.addView(tvLabel, lLp);

        TextView tvVal = new TextView(context);
        tvVal.setText(value);
        tvVal.setTextSize(13f);
        tvVal.setTextColor(valueColor);
        if (displayFont != null) {
            tvVal.setTypeface(displayFont);
        }
        LinearLayout.LayoutParams vLp = new LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        row.addView(tvVal, vLp);
        parent.addView(row, rowLp);
    }

    private static void addDivider(Context context, LinearLayout root, int outlineVariant, float density) {
        View div = new View(context);
        div.setBackgroundColor(ColorUtils.setAlphaComponent(outlineVariant, 128));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, Math.max(1, Math.round(density)));
        lp.topMargin = Math.round(12 * density);
        lp.bottomMargin = Math.round(12 * density);
        root.addView(div, lp);
    }

    private static TextView makeActionPill(Context context, String text, int fillColor, int textColor,
                                           int rippleColor, float density, Runnable onClick) {
        TextView btn = new TextView(context);
        btn.setText(text);
        btn.setTextSize(12.5f);
        btn.setTextColor(textColor);
        btn.setGravity(Gravity.CENTER);
        btn.setMaxLines(1);
        btn.setSingleLine(true);
        btn.setPadding(Math.round(14 * density), Math.round(8 * density),
                Math.round(14 * density), Math.round(8 * density));
        GradientDrawable content = new GradientDrawable();
        content.setColor(fillColor);
        content.setCornerRadius(999 * density);
        GradientDrawable mask = new GradientDrawable();
        mask.setColor(0xFFFFFFFF);
        mask.setCornerRadius(999 * density);
        btn.setBackground(new RippleDrawable(ColorStateList.valueOf(rippleColor), content, mask));
        btn.setClickable(true);
        btn.setFocusable(true);
        btn.setOnClickListener(v -> {
            HapticsManager.tap(v);
            onClick.run();
        });
        return btn;
    }

    private static void copy(Context context, String label, String value,
                             @Nullable java.util.function.Consumer<String> onFeedback) {
        ClipboardManager cm = (ClipboardManager) context.getSystemService(Context.CLIPBOARD_SERVICE);
        if (cm != null) {
            cm.setPrimaryClip(ClipData.newPlainText(label, value));
        }
        if (onFeedback != null) {
            onFeedback.accept(context.getString(R.string.sc_track_copied, label));
        }
    }
}
