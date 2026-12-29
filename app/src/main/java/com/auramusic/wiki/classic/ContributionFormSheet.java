package com.auramusic.wiki.classic;

import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.core.widget.NestedScrollView;

import com.google.android.material.bottomsheet.BottomSheetBehavior;
import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.chip.Chip;
import com.google.android.material.chip.ChipGroup;
import com.google.android.material.color.MaterialColors;
import com.google.android.material.divider.MaterialDivider;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/**
 * 贡献表单预览抽屉。
 *
 * <p><b>真实字段（真机核对）</b>：贡献列表接口 {@code /api/rep/ugc/detail} 在摘要之外
 * 还返回了本次提交的内容：
 * <ul>
 *   <li>歌词 / 翻译：{@code lyricContent} 即提交的 LRC 正文；</li>
 *   <li>歌曲 / 专辑 / 艺人 / 补充专辑：{@code detailRowResults[]} 按字段给出
 *       {@code approveItems / rejectItems / auditItems} 中的提交内容；</li>
 *   <li>{@code rejectReason}（驳回原因）、{@code yunbeiNum}（本次云贝）。</li>
 * </ul>
 *
 * <p><b>仍不可得</b>：接口没有返回「修改前原文」，也没有字段级 diff，因此预览只陈述
 * 提交了什么、哪些通过 / 被驳回 / 审核中，不臆造原文与差异。
 */
final class ContributionFormSheet {

    private static final SimpleDateFormat TIME =
            new SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault());

    private ContributionFormSheet() {
    }

    static void show(Activity activity, Contribution item) {
        if (activity == null || item == null || activity.isFinishing() || activity.isDestroyed()) {
            return;
        }
        BottomSheetDialog dialog = new BottomSheetDialog(activity);
        LinearLayout root = new LinearLayout(activity);
        root.setOrientation(LinearLayout.VERTICAL);
        int pad = dp(activity, 16);
        root.setPadding(pad, dp(activity, 4), pad, dp(activity, 16));

        SheetChrome.addDragHandle(activity, root);

        int wDp = WindowLayoutMetrics.screenWidthDp(activity);
        int hDp = WindowLayoutMetrics.screenHeightDp(activity);
        boolean compactLand = WindowLayoutMetrics.isCompactLandscape(wDp, hDp);
        boolean twoPane = WindowLayoutMetrics.useTwoPaneSheet(wDp, hDp);

        NestedScrollView scroll = new NestedScrollView(activity);
        LinearLayout body = new LinearLayout(activity);
        body.setOrientation(LinearLayout.VERTICAL);
        scroll.addView(body);

        LinearLayout actions = new LinearLayout(activity);
        actions.setOrientation(LinearLayout.VERTICAL);

        if (twoPane) {
            int paneH = dp(activity, WindowLayoutMetrics.twoPaneSheetContentHeightDp(hDp, 96, 24, compactLand, 520));
            LinearLayout twoPaneRow = new LinearLayout(activity);
            twoPaneRow.setOrientation(LinearLayout.HORIZONTAL);
            root.addView(twoPaneRow, new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, paneH));

            LinearLayout leftCol = new LinearLayout(activity);
            leftCol.setOrientation(LinearLayout.VERTICAL);
            leftCol.setPadding(0, 0, dp(activity, 12), 0);
            NestedScrollView leftScroll = new NestedScrollView(activity);
            leftScroll.setOverScrollMode(View.OVER_SCROLL_NEVER);
            LinearLayout leftBody = new LinearLayout(activity);
            leftBody.setOrientation(LinearLayout.VERTICAL);
            leftScroll.addView(leftBody);
            leftCol.addView(leftScroll, new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));
            LinearLayout.LayoutParams actionsLp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            actionsLp.topMargin = dp(activity, 6);
            leftCol.addView(actions, actionsLp);
            twoPaneRow.addView(leftCol, new LinearLayout.LayoutParams(
                    0, LinearLayout.LayoutParams.MATCH_PARENT, 0.43f));

            View vDiv = new View(activity);
            vDiv.setBackgroundColor(MaterialColors.getColor(
                    vDiv, com.google.android.material.R.attr.colorOutlineVariant));
            twoPaneRow.addView(vDiv, new LinearLayout.LayoutParams(
                    Math.max(1, dp(activity, 1)), LinearLayout.LayoutParams.MATCH_PARENT));

            scroll.setPadding(dp(activity, 12), 0, 0, 0);
            twoPaneRow.addView(scroll, new LinearLayout.LayoutParams(
                    0, LinearLayout.LayoutParams.MATCH_PARENT, 0.57f));

            buildHeader(activity, leftBody, item);
            buildBasicSection(activity, leftBody, item);
            buildContentSection(activity, body, item, dialog);
            buildActions(activity, actions, dialog, item);
        } else {
            root.addView(scroll, new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, dp(activity, 240)));
            LinearLayout.LayoutParams actionsLp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            actionsLp.topMargin = dp(activity, 4);
            root.addView(actions, actionsLp);
            buildHeader(activity, body, item);
            buildBasicSection(activity, body, item);
            buildContentSection(activity, body, item, dialog);
            buildActions(activity, actions, dialog, item);
        }

        dialog.setContentView(root);
        CouiStyleHelper.applyBottomSheetChrome(dialog, root);
        BottomSheetBehavior<?> behavior = dialog.getBehavior();
        if (twoPane) {
            behavior.setMaxWidth(dp(activity, WindowLayoutMetrics.twoPaneSheetMaxWidthDp(wDp)));
        }
        behavior.setSkipCollapsed(true);
        behavior.setState(BottomSheetBehavior.STATE_EXPANDED);
        androidx.core.view.ViewCompat.setOnApplyWindowInsetsListener(root, (v, insets) -> {
            int nav = insets.getInsets(
                    androidx.core.view.WindowInsetsCompat.Type.navigationBars()).bottom;
            v.setPadding(pad, v.getPaddingTop(), pad, Math.max(pad, nav));
            return insets;
        });
        dialog.show();
        AlbumTargetResolver.prefetchAlbumIdAsync(activity, item, null);
        if (!twoPane) {
            SheetChrome.fitScrollHeightReserving(activity, root, scroll, body, 0.92f, 200);
        }
    }

    // ------------------------------------------------------------------

    private static void buildHeader(Activity activity, LinearLayout body, Contribution item) {
        TextView title = new TextView(activity);
        title.setText(item.displayName());
        title.setTextIsSelectable(true);
        title.setTextAppearance(com.google.android.material.R.style
                .TextAppearance_Material3_HeadlineSmall);
        title.setTextColor(MaterialColors.getColor(title,
                com.google.android.material.R.attr.colorOnSurface));
        body.addView(title);

        LinearLayout meta = new LinearLayout(activity);
        meta.setOrientation(LinearLayout.HORIZONTAL);
        meta.setGravity(Gravity.CENTER_VERTICAL);
        meta.setPadding(0, dp(activity, 6), 0, 0);

        String artistText = item.displayArtist();
        boolean showArtist = !artistText.isEmpty()
                || item.routeType() != NetEaseWikiClient.TYPE_ARTIST;
        if (showArtist) {
            TextView artist = new TextView(activity);
            artist.setText(artistText.isEmpty()
                    ? activity.getString(R.string.form_unknown_artist) : artistText);
            artist.setTextIsSelectable(true);
            artist.setTextAppearance(com.google.android.material.R.style
                    .TextAppearance_Material3_BodyMedium);
            artist.setTextColor(MaterialColors.getColor(artist,
                    com.google.android.material.R.attr.colorOnSurfaceVariant));
            meta.addView(artist);
        }

        TextView status = new TextView(activity);
        status.setText(Contribution.statusName(item.status));
        status.setTextAppearance(com.google.android.material.R.style
                .TextAppearance_Material3_LabelMedium);
        status.setPadding(dp(activity, 8), dp(activity, 2), dp(activity, 8), dp(activity, 2));
        status.setBackgroundResource(R.drawable.bg_status_pill);
        status.setBackgroundTintList(android.content.res.ColorStateList.valueOf(
                MaterialColors.getColor(status,
                        com.google.android.material.R.attr.colorSecondaryContainer)));
        status.setTextColor(MaterialColors.getColor(status,
                com.google.android.material.R.attr.colorOnSecondaryContainer));
        LinearLayout.LayoutParams statusLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        statusLp.leftMargin = showArtist ? dp(activity, 8) : 0;
        meta.addView(status, statusLp);

        int typeLabel = NetEaseWikiClient.typeLabelRes(item.routeType());
        if (typeLabel != 0) {
            TextView type = new TextView(activity);
            type.setText(typeLabel);
            type.setTextAppearance(com.google.android.material.R.style
                    .TextAppearance_Material3_LabelMedium);
            type.setPadding(dp(activity, 8), dp(activity, 2), dp(activity, 8), dp(activity, 2));
            type.setBackgroundResource(R.drawable.bg_status_pill);
            type.setBackgroundTintList(android.content.res.ColorStateList.valueOf(
                    MaterialColors.getColor(type,
                            com.google.android.material.R.attr.colorSurfaceContainerHighest)));
            type.setTextColor(MaterialColors.getColor(type,
                    com.google.android.material.R.attr.colorOnSurfaceVariant));
            LinearLayout.LayoutParams typeLp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT);
            typeLp.leftMargin = dp(activity, 6);
            meta.addView(type, typeLp);
        }
        body.addView(meta);

        body.addView(new MaterialDivider(activity), dividerLp(activity));
    }

    private static void buildBasicSection(Activity activity, LinearLayout body, Contribution item) {
        body.addView(sectionTitle(activity, activity.getString(R.string.form_section_basic)));
        LinearLayout group = sectionCard(activity);
        body.addView(group);
        String targetShown = displayTargetId(item);
        if (!targetShown.isEmpty()) {
            addRow(activity, group, activity.getString(targetFieldLabelRes(item)),
                    targetShown, false);
        }
        if (!TextUtils.isEmpty(item.serverId)) {
            addRow(activity, group, activity.getString(R.string.form_field_record),
                    item.serverId, false);
        }
        if (item.createTime > 0L) {
            addRow(activity, group, activity.getString(R.string.form_field_submitted),
                    formatTime(item.createTime), false);
        }
        if (!item.approveNames.isEmpty()) {
            addRow(activity, group, activity.getString(R.string.form_field_reviewers),
                    join(item.approveNames), false);
        }
        if (!item.rejectNames.isEmpty()) {
            addRow(activity, group, activity.getString(R.string.form_field_rejecters),
                    join(item.rejectNames), false);
        }
        if (item.yunbeiNum > 0) {
            addRow(activity, group, activity.getString(R.string.form_field_yunbei),
                    activity.getString(R.string.form_field_yunbei_value, item.yunbeiNum), false);
        }
        if (item.rejectReason != null && !item.rejectReason.trim().isEmpty()) {
            LinearLayout callout = new LinearLayout(activity);
            callout.setOrientation(LinearLayout.VERTICAL);
            int pad = dp(activity, 10);
            callout.setPadding(pad, dp(activity, 8), pad, dp(activity, 8));
            android.graphics.drawable.GradientDrawable bg = new android.graphics.drawable.GradientDrawable();
            bg.setCornerRadius(dp(activity, 12));
            bg.setColor(androidx.core.graphics.ColorUtils.setAlphaComponent(
                    MaterialColors.getColor(callout, androidx.appcompat.R.attr.colorError), 0x1A));
            callout.setBackground(bg);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            lp.topMargin = dp(activity, 6);
            lp.bottomMargin = dp(activity, 4);
            group.addView(callout, lp);

            TextView reasonLabel = new TextView(activity);
            reasonLabel.setText(R.string.form_field_reject_reason);
            reasonLabel.setTextAppearance(com.google.android.material.R.style
                    .TextAppearance_Material3_LabelMedium);
            reasonLabel.setTextColor(MaterialColors.getColor(reasonLabel,
                    androidx.appcompat.R.attr.colorError));
            callout.addView(reasonLabel);

            TextView reasonValue = new TextView(activity);
            reasonValue.setText(item.rejectReason.trim());
            reasonValue.setTextIsSelectable(true);
            reasonValue.setTextAppearance(com.google.android.material.R.style
                    .TextAppearance_Material3_BodySmall);
            reasonValue.setTextColor(MaterialColors.getColor(reasonValue,
                    com.google.android.material.R.attr.colorOnSurface));
            reasonValue.setPadding(0, dp(activity, 2), 0, 0);
            callout.addView(reasonValue);
        }
    }

    /**
     * 分组容器：把一段字段放进一张轻量圆角卡片。
     *
     * <p>取 {@code colorSurfaceContainerHighest}：抽屉底色是 {@code colorSurfaceContainerLow}，
     * 两者相差两档，深色模式下也能明确看出圆角分组（High 只差一档，容易看成没有卡片）。
     */
    private static LinearLayout sectionCard(Activity activity) {
        LinearLayout group = new LinearLayout(activity);
        group.setOrientation(LinearLayout.VERTICAL);
        group.setBackground(SheetChrome.rounded(group,
                com.google.android.material.R.attr.colorSurfaceContainerHighest, 16));
        int padH = dp(activity, 12);
        group.setPadding(padH, dp(activity, 6), padH, dp(activity, 6));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = dp(activity, 8);
        group.setLayoutParams(lp);
        return group;
    }

    private static void buildContentSection(Activity activity, LinearLayout body,
                                            Contribution item, BottomSheetDialog dialog) {
        body.addView(sectionTitle(activity, activity.getString(R.string.form_section_content)));

        // 歌词 / 翻译：接口直接返回用户提交的正文（lyricContent），优先展示它
        if (item.lyricContent != null && !item.lyricContent.trim().isEmpty()) {
            TextView note = new TextView(activity);
            note.setText(R.string.form_submitted_lyric_note);
            note.setTextAppearance(com.google.android.material.R.style
                    .TextAppearance_Material3_LabelMedium);
            note.setTextColor(MaterialColors.getColor(note,
                    com.google.android.material.R.attr.colorTertiary));
            body.addView(note);
            LinearLayout group = sectionCard(activity);
            body.addView(group);
            int labelRes = item.routeType() == NetEaseWikiClient.TYPE_LYRIC_TRANSLATION
                    ? R.string.form_label_translation : R.string.form_label_lyric;
            addLyricBlock(activity, group, activity.getString(labelRes), item.lyricContent);
            return;
        }

        // 歌曲 / 专辑 / 艺人 / 补充专辑：接口返回逐字段的提交内容与审核结果
        if (item.detailRows != null && !item.detailRows.isEmpty()) {
            boolean albumSupplement = item.routeType() == NetEaseWikiClient.TYPE_ALBUM_SUPPLEMENT;
            if (!albumSupplement) {
                TextView note = new TextView(activity);
                note.setText(R.string.form_no_original_note);
                note.setTextAppearance(com.google.android.material.R.style
                        .TextAppearance_Material3_BodySmall);
                note.setTextColor(MaterialColors.getColor(note,
                        com.google.android.material.R.attr.colorOnSurfaceVariant));
                body.addView(note);
            }
            boolean albumRendered = false;
            LinearLayout group = sectionCard(activity);
            body.addView(group);
            for (Contribution.DetailRow row : item.detailRows) {
                String albumJson = firstAlbumJson(row);
                if (albumJson != null) {
                    if (!albumRendered) {
                        addAlbumForm(activity, group, albumJson);
                        albumRendered = true;
                    }
                    continue;
                }
                addDetailRow(activity, group, row);
            }
            return;
        }

        TextView extra = new TextView(activity);
        extra.setText(R.string.form_generic_missing);
        extra.setTextAppearance(com.google.android.material.R.style
                .TextAppearance_Material3_BodySmall);
        extra.setTextColor(MaterialColors.getColor(extra,
                com.google.android.material.R.attr.colorOnSurfaceVariant));
        extra.setPadding(0, dp(activity, 8), 0, dp(activity, 8));
        body.addView(extra);
    }

    /** 一个表单字段：字段名 + 按审核状态分组的内容。 */
    private static void addDetailRow(Activity activity, LinearLayout body,
                                     Contribution.DetailRow row) {
        String fieldTitle = row.fieldName == null || row.fieldName.trim().isEmpty()
                ? activity.getString(R.string.form_field_content) : row.fieldName.trim();
        TextView field = new TextView(activity);
        field.setText(fieldTitle);
        field.setTextAppearance(com.google.android.material.R.style
                .TextAppearance_Material3_TitleSmall);
        field.setTextColor(MaterialColors.getColor(field,
                com.google.android.material.R.attr.colorOnSurface));
        field.setPadding(0, dp(activity, 12), 0, dp(activity, 2));
        body.addView(field);

        addContents(activity, body, fieldTitle, R.string.form_state_approved, row.approved);
        addContents(activity, body, fieldTitle, R.string.form_state_rejected, row.rejected);
        addContents(activity, body, fieldTitle, R.string.form_state_auditing, row.auditing);
    }

    private static void addContents(Activity activity, LinearLayout body, String fieldName,
                                    int labelRes, java.util.List<String> contents) {
        if (contents == null || contents.isEmpty()) {
            return;
        }
        TextView label = new TextView(activity);
        label.setText(labelRes);
        label.setTextAppearance(com.google.android.material.R.style
                .TextAppearance_Material3_LabelMedium);
        label.setTextColor(MaterialColors.getColor(label,
                labelRes == R.string.form_state_rejected
                        ? androidx.appcompat.R.attr.colorError
                        : androidx.appcompat.R.attr.colorPrimary));
        label.setPadding(0, dp(activity, 4), 0, dp(activity, 2));
        body.addView(label);

        java.util.List<String> shortTags = new java.util.ArrayList<>();
        java.util.List<String> longBlocks = new java.util.ArrayList<>();
        for (String content : contents) {
            String shown = formatDisplayContent(activity, fieldName, content);
            if (shouldShowExplicitCopyButton(fieldName, shown)) {
                longBlocks.add(shown);
            } else if (!shown.isEmpty()) {
                shortTags.add(shown);
            }
        }

        if (!shortTags.isEmpty()) {
            ChipGroup tagGroup = new ChipGroup(activity);
            tagGroup.setChipSpacingHorizontal(dp(activity, 6));
            tagGroup.setChipSpacingVertical(dp(activity, 4));
            for (String tag : shortTags) {
                addCopyChip(activity, tagGroup, tag, () -> copy(activity, tag));
            }
            if (shortTags.size() > 1) {
                String joined = String.join("、", shortTags);
                addCopyChip(activity, tagGroup, activity.getString(R.string.form_copy_all_tags),
                        () -> copy(activity, joined));
            }
            body.addView(tagGroup);
        }

        for (String shown : longBlocks) {
            TextView text = new TextView(activity);
            text.setText(shown);
            text.setTextIsSelectable(true);
            text.setTextAppearance(com.google.android.material.R.style
                    .TextAppearance_Material3_BodySmall);
            text.setTextColor(MaterialColors.getColor(text,
                    com.google.android.material.R.attr.colorOnSurface));
            text.setLineSpacing(0f, 1.2f);
            text.setBackgroundColor(MaterialColors.getColor(text,
                    com.google.android.material.R.attr.colorSurfaceContainerHighest));
            int pad = dp(activity, 8);
            text.setPadding(pad, pad, pad, pad);
            body.addView(text, contentLp(activity));

            ChipGroup chips = new ChipGroup(activity);
            addCopyChip(activity, chips, activity.getString(R.string.form_copy_content),
                    () -> copy(activity, shown));
            body.addView(chips);
        }
    }

    /** 从表单明细中找出补充专辑提交的 albumVo JSON。 */
    private static String firstAlbumJson(Contribution.DetailRow row) {
        if (row == null) {
            return null;
        }
        for (String content : row.approved) {
            if (isAlbumJson(content)) {
                return content;
            }
        }
        for (String content : row.auditing) {
            if (isAlbumJson(content)) {
                return content;
            }
        }
        for (String content : row.rejected) {
            if (isAlbumJson(content)) {
                return content;
            }
        }
        return null;
    }

    private static boolean isAlbumJson(String content) {
        return content != null && content.trim().startsWith("{")
                && (content.contains("\"albumName\"")
                || content.contains("\"albumSongDiscVoList\""));
    }

    /**
     * 渲染补充专辑的 albumVo：专辑名、艺人、公司、发行时间、语言、类型、曲风、简介、
     * 来源与完整曲目列表。空字段直接省略，不显示「—」占位。
     */
    private static void addAlbumForm(Activity activity, LinearLayout body, String json) {
        org.json.JSONObject album;
        try {
            album = new org.json.JSONObject(json);
        } catch (Exception e) {
            TextView raw = new TextView(activity);
            raw.setText(R.string.form_album_parse_failed);
            raw.setTextAppearance(com.google.android.material.R.style
                    .TextAppearance_Material3_BodySmall);
            raw.setTextColor(MaterialColors.getColor(raw,
                    androidx.appcompat.R.attr.colorError));
            body.addView(raw);
            addTextBlock(activity, body, pretty(json));
            return;
        }
        addOptionalRow(activity, body, R.string.form_album_name,
                album.optString("albumName", ""));
        addOptionalRow(activity, body, R.string.form_album_trans_name,
                album.optString("transName", ""));
        addOptionalRow(activity, body, R.string.form_album_subtitle,
                album.optString("subtitle", ""));
        addOptionalRow(activity, body, R.string.form_album_artists,
                joinObjects(album.optJSONArray("artistIds"), "name"));
        addOptionalRow(activity, body, R.string.form_album_company,
                album.optString("company", ""));
        long publish = album.optLong("publishTime", 0L);
        addOptionalRow(activity, body, R.string.form_album_publish_time,
                publish > 0L ? formatTime(publish) : "");
        addOptionalRow(activity, body, R.string.form_album_language,
                album.optString("language", ""));
        addOptionalRow(activity, body, R.string.form_album_type,
                album.optString("albumType", ""));
        addOptionalRow(activity, body, R.string.form_album_tags,
                joinObjects(album.optJSONArray("songTags"), "name"));
        addOptionalRow(activity, body, R.string.form_album_desc,
                album.optString("desc", ""));
        addOptionalRow(activity, body, R.string.form_album_source,
                album.optString("source", ""));

        org.json.JSONArray discs = album.optJSONArray("albumSongDiscVoList");
        if (discs != null && discs.length() > 0) {
            TextView title = new TextView(activity);
            title.setText(activity.getString(R.string.form_album_tracks, discs.length()));
            title.setTextAppearance(com.google.android.material.R.style
                    .TextAppearance_Material3_TitleSmall);
            title.setTextColor(MaterialColors.getColor(title,
                    androidx.appcompat.R.attr.colorPrimary));
            title.setPadding(0, dp(activity, 12), 0, dp(activity, 4));
            body.addView(title);
            for (int i = 0; i < discs.length(); i++) {
                org.json.JSONObject disc = discs.optJSONObject(i);
                if (disc == null) {
                    continue;
                }
                String songName = disc.optString("songName", "").trim();
                if (songName.isEmpty()) {
                    continue;
                }
                String discNo = disc.optString("disc", "").trim();
                String trackNo = disc.optString("no", "").trim();
                String artists = joinObjects(disc.optJSONArray("artistChangeDTOS"), "name");
                StringBuilder line = new StringBuilder();
                if (!discNo.isEmpty() && !"1".equals(discNo)) {
                    line.append("Disc ").append(discNo).append(" · ");
                }
                if (!trackNo.isEmpty()) {
                    line.append(trackNo).append(". ");
                }
                line.append(songName);
                if (!artists.isEmpty()) {
                    line.append(" — ").append(artists);
                }
                addTextBlock(activity, body, line.toString());
            }
        }
        String summaryText = formatAlbumSummary(album);
        if (!summaryText.isEmpty()) {
            ChipGroup albumActions = new ChipGroup(activity);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            lp.topMargin = dp(activity, 8);
            addCopyChip(activity, albumActions, activity.getString(R.string.form_copy_album_summary),
                    () -> copy(activity, summaryText));
            body.addView(albumActions, lp);
        }
    }

    private static void addOptionalRow(Activity activity, LinearLayout body, int labelRes,
                                       String value) {
        if (value == null || value.trim().isEmpty() || "null".equals(value.trim())) {
            return;
        }
        addRow(activity, body, activity.getString(labelRes), value.trim(), false);
    }

    private static String joinObjects(org.json.JSONArray array, String key) {
        if (array == null) {
            return "";
        }
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < array.length(); i++) {
            Object item = array.opt(i);
            String name = "";
            if (item instanceof org.json.JSONObject) {
                name = ((org.json.JSONObject) item).optString(key, "").trim();
            } else if (item != null && item != org.json.JSONObject.NULL) {
                name = String.valueOf(item).trim();
            }
            if (name.isEmpty()) {
                continue;
            }
            if (sb.length() > 0) {
                sb.append("、");
            }
            sb.append(name);
        }
        return sb.toString();
    }

    private static void addTextBlock(Activity activity, LinearLayout body, String text) {
        TextView view = new TextView(activity);
        view.setText(text);
        view.setTextIsSelectable(true);
        view.setTextAppearance(com.google.android.material.R.style
                .TextAppearance_Material3_BodySmall);
        view.setTextColor(MaterialColors.getColor(view,
                com.google.android.material.R.attr.colorOnSurface));
        view.setLineSpacing(0f, 1.2f);
        view.setPadding(0, dp(activity, 2), 0, dp(activity, 2));
        body.addView(view);
    }

    /**
     * 明细内容的可读化（双 UI 共用）：
     * <ul>
     *   <li>艺人 / 标签 / 曲目对象数组提取人可读名称；</li>
     *   <li>图片 JSON 按真实原图/1:1 裁剪与有效图片键计数，不再误把元数据键数当图片张数；</li>
     *   <li>单层对象优先提取可读名称字段，避免直接把原始 JSON 甩到界面；</li>
     *   <li>艺人「类型 / 地区」若下发纯数字枚举码，映射为官方中文表述。</li>
     * </ul>
     */
    static String formatDisplayContent(Context context, @androidx.annotation.Nullable String fieldName,
                                       @androidx.annotation.Nullable String content) {
        String value = content == null ? "" : content.trim();
        if (value.isEmpty() || "null".equalsIgnoreCase(value)) {
            return "";
        }
        String field = fieldName == null ? "" : fieldName.trim();
        if (value.startsWith("[")) {
            try {
                org.json.JSONArray arr = new org.json.JSONArray(value);
                String names = namesFromArray(arr);
                if (!names.isEmpty()) {
                    return names;
                }
                if (arr.length() > 0 && looksLikeImagePayload(value)) {
                    return arr.length() == 1
                            ? context.getString(R.string.form_image_single)
                            : context.getString(R.string.form_image_files, arr.length());
                }
            } catch (Exception ignored) {
                // 不是合法 JSON 数组：按原文展示
            }
        }
        if (value.startsWith("{")) {
            try {
                org.json.JSONObject obj = new org.json.JSONObject(value);
                if (looksLikeImagePayload(value)) {
                    return describeImageObject(context, obj);
                }
                String extracted = extractReadableObjectText(obj);
                if (!extracted.isEmpty()) {
                    return mapFieldEnumIfNeeded(field, extracted);
                }
            } catch (Exception ignored) {
                // 非法 JSON 回退原文
            }
        }
        return mapFieldEnumIfNeeded(field, pretty(value));
    }

    private static boolean looksLikeImagePayload(String raw) {
        return raw.contains("nosKey") || raw.contains("NosKey")
                || raw.contains("picUrl") || raw.contains("imgUrl")
                || raw.contains("img1v1Url");
    }

    private static String describeImageObject(Context context, org.json.JSONObject obj) {
        boolean hasRaw = false;
        boolean hasSquare = false;
        int imageKeyCount = 0;
        java.util.Iterator<String> keys = obj.keys();
        while (keys.hasNext()) {
            String k = keys.next();
            String v = obj.optString(k, "").trim();
            if (v.isEmpty() || "null".equalsIgnoreCase(v)) {
                continue;
            }
            String lower = k.toLowerCase(Locale.ROOT);
            boolean isImgKey = lower.contains("noskey") || lower.contains("picurl")
                    || lower.contains("imgurl") || lower.endsWith("url");
            if (!isImgKey) {
                continue;
            }
            imageKeyCount++;
            if (lower.contains("1v1") || lower.contains("square") || lower.contains("crop")) {
                hasSquare = true;
            } else if (lower.contains("raw") || lower.contains("origin")
                    || lower.equals("noskey") || lower.equals("picurl")) {
                hasRaw = true;
            }
        }
        if (hasRaw && hasSquare) {
            return context.getString(R.string.form_image_raw_and_square);
        }
        if (imageKeyCount <= 1) {
            return context.getString(R.string.form_image_single);
        }
        return context.getString(R.string.form_image_files, imageKeyCount);
    }

    private static String extractReadableObjectText(org.json.JSONObject obj) {
        String[] keys = {"name", "label", "title", "artistName", "songName",
                "albumName", "tagName", "value", "text", "desc"};
        for (String key : keys) {
            String v = obj.optString(key, "").trim();
            if (!v.isEmpty() && !"null".equalsIgnoreCase(v)) {
                return v;
            }
        }
        return "";
    }

    static String mapFieldEnumIfNeeded(String fieldName, String value) {
        if (fieldName.isEmpty() || value.isEmpty()) {
            return value;
        }
        if (fieldName.contains("地区")) {
            switch (value) {
                case "7":
                    return "华语";
                case "96":
                    return "欧美";
                case "8":
                    return "日本";
                case "16":
                    return "韩国";
                case "0":
                    return "其他";
                default:
                    return value;
            }
        }
        if (fieldName.contains("类型") && !fieldName.contains("专辑")) {
            switch (value) {
                case "1":
                    return "男歌手";
                case "2":
                    return "女歌手";
                case "3":
                    return "乐队/组合";
                default:
                    return value;
            }
        }
        return value;
    }

    /**
     * 把「对象数组」渲染成人能读的清单。
     *
     * <p>实测不同字段用不同键名：专辑艺人用 {@code artistName}，曲目用 {@code songName}，
     * 只有一个 {@code name} 取法会把数组原样 JSON 丢到界面上。
     */
    private static String namesFromArray(org.json.JSONArray array) {
        String[] keys = {"name", "artistName", "songName", "albumName", "tagName", "label", "value"};
        for (String key : keys) {
            String names = joinObjects(array, key);
            if (!names.isEmpty()) {
                return names;
            }
        }
        return "";
    }

    /** 形如 JSON 的提交内容（补充专辑的 albumVo）按缩进展示，便于阅读与复制。 */
    private static String pretty(String content) {
        String value = content == null ? "" : content.trim();
        if (!value.startsWith("{")) {
            return value;
        }
        try {
            return new org.json.JSONObject(value).toString(2);
        } catch (Exception e) {
            return value;
        }
    }

    private static LinearLayout.LayoutParams contentLp(Context context) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(context, 2);
        return lp;
    }

    private static void addLyricBlock(Activity activity, LinearLayout container, String label,
                                      String text) {
        if (text == null || text.trim().isEmpty()) {
            return;
        }
        TextView title = new TextView(activity);
        title.setText(label);
        title.setTextAppearance(com.google.android.material.R.style
                .TextAppearance_Material3_TitleSmall);
        title.setTextColor(MaterialColors.getColor(title,
                com.google.android.material.R.attr.colorOnSurface));
        title.setPadding(0, dp(activity, 10), 0, dp(activity, 4));
        container.addView(title);

        boolean timeline = LyricTimeline.hasTimeline(text);
        ChipGroup chips = new ChipGroup(activity);
        chips.setChipSpacingHorizontal(dp(activity, 8));
        addCopyChip(activity, chips, activity.getString(R.string.form_copy_plain), () -> {
            String plain = LyricTimeline.stripTimeline(text);
            if (plain.trim().isEmpty()) {
                Feedback.show(activity, R.string.form_copy_empty);
                return;
            }
            copy(activity, plain);
        });
        if (timeline) {
            addCopyChip(activity, chips, activity.getString(R.string.form_copy_timeline),
                    () -> copy(activity, text));
        }
        container.addView(chips);

        TextView content = new TextView(activity);
        // 展示原始正文（保留时间轴），不做截断：长歌词由抽屉自身滚动承载
        content.setText(text);
        content.setTextAppearance(com.google.android.material.R.style
                .TextAppearance_Material3_BodySmall);
        content.setTextColor(MaterialColors.getColor(content,
                com.google.android.material.R.attr.colorOnSurface));
        content.setLineSpacing(0f, 1.2f);
        content.setTextIsSelectable(true);
        content.setPadding(0, dp(activity, 6), 0, 0);
        container.addView(content);
    }

    private static void addCopyChip(Activity activity, ChipGroup group, CharSequence label,
                                    Runnable action) {
        Chip chip = new Chip(activity);
        chip.setText(label);
        chip.setCheckable(false);
        chip.setEnsureMinTouchTargetSize(true);
        chip.setOnClickListener(v -> {
            HapticsManager.tap(v);
            action.run();
        });
        group.addView(chip);
    }

    private static void buildActions(Activity activity, LinearLayout container, BottomSheetDialog dialog,
                                     Contribution item) {
        container.addView(new MaterialDivider(activity), dividerLp(activity));

        long id = WikiIdParser.parse(item.targetId);
        boolean album = ContributionActions.isAlbumTarget(item);
        // 艺人等没有可播放目标：不提供歌单 / 音频入口，而不是摆两个禁用按钮
        boolean playable = (id > 0L || AlbumTargetResolver.cachedAlbumId(item) > 0L)
                && ContributionActions.isPlayable(item);
        int gap = dp(activity, 8);

        if (playable) {
            LinearLayout row = new LinearLayout(activity);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setPadding(0, dp(activity, 12), 0, 0);
            container.addView(row);

            MaterialButton playlist = new MaterialButton(activity);
            playlist.setText(R.string.form_action_playlist);
            applyTonal(playlist);
            playlist.setOnClickListener(v -> {
                HapticsManager.tap(v);
                if (album) {
                    PlaylistManager.addAlbum(activity, item, container);
                } else {
                    PlaylistManager.addSong(activity, id, item.displayName(), container);
                }
            });
            row.addView(playlist, weightLp());

            MaterialButton audio = new MaterialButton(activity);
            audio.setText(R.string.form_action_audio);
            applyTonal(audio);
            audio.setOnClickListener(v -> {
                HapticsManager.tap(v);
                dialog.dismiss();
                if (album) {
                    ContributionActions.playAlbum(activity, item);
                } else {
                    ContributionActions.previewAudio(activity, id, item);
                }
            });
            LinearLayout.LayoutParams audioLp = weightLp();
            audioLp.leftMargin = gap;
            row.addView(audio, audioLp);

            if (album) {
                MaterialButton collectBtn = new MaterialButton(activity);
                applyTonal(collectBtn);
                collectBtn.setIconGravity(MaterialButton.ICON_GRAVITY_TEXT_START);
                collectBtn.setIconPadding(dp(activity, 6));
                collectBtn.setIconSize(dp(activity, 18));
                final long knownAlbumId = item.routeType() == NetEaseWikiClient.TYPE_ALBUM_SUPPLEMENT
                        ? AlbumTargetResolver.cachedAlbumId(item)
                        : id;
                final Boolean[] subState = {MusicApiClient.peekAlbumSubscribed(knownAlbumId)};
                Runnable renderCollect = () -> {
                    boolean isSub = Boolean.TRUE.equals(subState[0]);
                    collectBtn.setText(isSub
                            ? R.string.form_action_album_collected
                            : R.string.form_action_collect_album);
                    collectBtn.setIconResource(isSub
                            ? R.drawable.ic_star_filled
                            : R.drawable.ic_star_outline);
                };
                renderCollect.run();
                if (knownAlbumId > 0L && WikiPrefs.hasCookie(activity)) {
                    new Thread(() -> {
                        try {
                            boolean isSub = MusicApiClient.fetchAlbumSubscribed(
                                    activity.getApplicationContext(), knownAlbumId, new Http.CancelToken());
                            activity.runOnUiThread(() -> {
                                if (!activity.isFinishing() && !activity.isDestroyed() && dialog.isShowing()) {
                                    subState[0] = isSub;
                                    renderCollect.run();
                                }
                            });
                        } catch (Exception ignored) {
                            // 静默忽略初始状态探测失败
                        }
                    }, "album-sub-probe").start();
                }
                collectBtn.setOnClickListener(v -> {
                    HapticsManager.tap(v);
                    if (knownAlbumId > 0L && subState[0] != null) {
                        ContributionActions.toggleAlbumCollect(
                                activity, knownAlbumId, item.displayName(), container,
                                !subState[0], nextSub -> {
                                    subState[0] = nextSub;
                                    renderCollect.run();
                                });
                    } else {
                        ContributionActions.collectAlbum(activity, item, container, nextSub -> {
                            subState[0] = nextSub;
                            renderCollect.run();
                        });
                    }
                });
                LinearLayout.LayoutParams collectLp = new LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT);
                collectLp.topMargin = gap;
                container.addView(collectBtn, collectLp);
            }
        }

        // 第二行：复制链接（轻） + 打开页面（主）。复制不关闭抽屉，方便复制完继续看表单
        LinearLayout linkRow = new LinearLayout(activity);
        linkRow.setOrientation(LinearLayout.HORIZONTAL);
        linkRow.setPadding(0, playable ? gap : dp(activity, 12), 0, 0);
        container.addView(linkRow);

        MaterialButton copy = new MaterialButton(activity);
        copy.setText(R.string.form_action_copy_link);
        applyTonal(copy);
        copy.setOnClickListener(v -> {
            HapticsManager.tap(v);
            ContributionActions.perform(activity, container, item, ContributionAction.COPY_LINK);
        });
        linkRow.addView(copy, weightLp());

        MaterialButton open = new MaterialButton(activity);
        open.setText(R.string.form_action_open);
        open.setOnClickListener(v -> {
            HapticsManager.tap(v);
            dialog.dismiss();
            ContributionActions.perform(activity, activity.getWindow().getDecorView(),
                    item, ContributionAction.OPEN_EXTERNAL);
        });
        LinearLayout.LayoutParams openLp = weightLp();
        openLp.leftMargin = gap;
        linkRow.addView(open, openLp);
    }

    private static LinearLayout.LayoutParams weightLp() {
        return new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
    }

    /** 次级按钮：secondaryContainer 底 + onSecondaryContainer 文字，和主按钮区分层级。 */
    private static void applyTonal(MaterialButton button) {
        button.setBackgroundTintList(android.content.res.ColorStateList.valueOf(
                MaterialColors.getColor(button,
                        com.google.android.material.R.attr.colorSecondaryContainer)));
        int fg = MaterialColors.getColor(button,
                com.google.android.material.R.attr.colorOnSecondaryContainer);
        button.setTextColor(fg);
        button.setIconTint(android.content.res.ColorStateList.valueOf(fg));
    }

    // ------------------------------------------------------------------

    static boolean isSongType(int routeType) {
        return routeType == NetEaseWikiClient.TYPE_SONG
                || routeType == NetEaseWikiClient.TYPE_LYRIC
                || routeType == NetEaseWikiClient.TYPE_LYRIC_TRANSLATION;
    }

    /**
     * 是否可执行「专辑评论 / 专辑固定评论」（只看类型）。
     *
     * <p>补充专辑（101）需要看状态：待审核 / 审核中条目的 {@code bizId} 实测是<b>艺人 ID</b>，
     * 按专辑处理会打开错误的评论目标；审核通过后 {@code bizId} 才是新建的专辑 ID。
     * 该状态判断集中在 {@link ContributionActions#isAlbumTarget(Contribution)}，调用方优先用它。
     */
    static boolean isAlbumType(int routeType) {
        return routeType == NetEaseWikiClient.TYPE_ALBUM;
    }

    /** 是否具备可播放目标（单曲或专辑），用于加入歌单 / 音频预览。 */
    static boolean isPlayableType(int routeType) {
        return isSongType(routeType) || isAlbumType(routeType);
    }

    /**
     * 按贡献类型与审核状态返回精准的目标编号标签资源（双 UI 共用）。
     */
    static int targetFieldLabelRes(Contribution item) {
        if (item == null) {
            return R.string.form_field_target;
        }
        switch (item.routeType()) {
            case NetEaseWikiClient.TYPE_SONG:
            case NetEaseWikiClient.TYPE_LYRIC:
            case NetEaseWikiClient.TYPE_LYRIC_TRANSLATION:
                return R.string.form_field_song_id;
            case NetEaseWikiClient.TYPE_ALBUM:
                return R.string.form_field_album_id;
            case NetEaseWikiClient.TYPE_ARTIST:
                return R.string.form_field_artist_id;
            case NetEaseWikiClient.TYPE_ALBUM_SUPPLEMENT: {
                long resolved = AlbumTargetResolver.cachedAlbumId(item);
                if (resolved > 0L) {
                    long raw = WikiIdParser.parse(item.targetId);
                    return resolved != raw ? R.string.form_field_resolved_album_id : R.string.form_field_album_id;
                }
                return R.string.form_field_supplement_artist_id;
            }
            default:
                return R.string.form_field_target;
        }
    }

    /** 返回用于基本信息区展示的精准编号（补充专辑已定位到新专辑时优先显示真实新专辑 ID）。 */
    static String displayTargetId(Contribution item) {
        if (item == null) {
            return "";
        }
        if (item.routeType() == NetEaseWikiClient.TYPE_ALBUM_SUPPLEMENT) {
            long resolved = AlbumTargetResolver.cachedAlbumId(item);
            if (resolved > 0L) {
                return String.valueOf(resolved);
            }
        }
        long raw = WikiIdParser.parse(item.targetId);
        return raw > 0L ? String.valueOf(raw) : "";
    }

    /**
     * 表单内容是否需要单独展示显式「复制内容」按钮（纯函数，双 UI 共用）。
     * 短标签（如情绪、语种、单个曲风词）改为紧凑可点/可选胶囊，避免满屏冗余大按钮。
     */
    static boolean shouldShowExplicitCopyButton(String fieldName, String shownContent) {
        if (shownContent == null) {
            return false;
        }
        String text = shownContent.trim();
        if (text.isEmpty()) {
            return false;
        }
        if (text.contains("\n") || text.contains("http://") || text.contains("https://")) {
            return true;
        }
        if (text.length() >= 16) {
            return true;
        }
        if (fieldName != null) {
            String f = fieldName.trim();
            if (f.contains("简介") || f.contains("来源") || f.contains("译名")
                    || f.contains("别名") || f.contains("备注") || f.contains("链接")
                    || f.contains("歌词") || f.contains("翻译")) {
                return true;
            }
        }
        return false;
    }

    /** 把补充专辑 albumVo 整理为整洁可读文本，便于一键复制整个表单摘要。 */
    static String formatAlbumSummary(org.json.JSONObject album) {
        if (album == null) {
            return "";
        }
        StringBuilder sb = new StringBuilder();
        appendSummaryLine(sb, "专辑名", album.optString("albumName", ""));
        appendSummaryLine(sb, "翻译名", album.optString("transName", ""));
        appendSummaryLine(sb, "副标题", album.optString("subtitle", ""));
        appendSummaryLine(sb, "专辑艺人", joinObjects(album.optJSONArray("artistIds"), "name"));
        appendSummaryLine(sb, "发行公司", album.optString("company", ""));
        long publish = album.optLong("publishTime", 0L);
        if (publish > 0L) {
            appendSummaryLine(sb, "发行时间", formatTime(publish));
        }
        appendSummaryLine(sb, "语种", album.optString("language", ""));
        appendSummaryLine(sb, "专辑类型", album.optString("albumType", ""));
        appendSummaryLine(sb, "曲风", joinObjects(album.optJSONArray("songTags"), "name"));
        appendSummaryLine(sb, "专辑介绍", album.optString("desc", ""));
        appendSummaryLine(sb, "资料来源", album.optString("source", ""));
        org.json.JSONArray discs = album.optJSONArray("albumSongDiscVoList");
        if (discs != null && discs.length() > 0) {
            if (sb.length() > 0) {
                sb.append('\n');
            }
            sb.append("曲目列表（").append(discs.length()).append(" 首）：");
            for (int i = 0; i < discs.length(); i++) {
                org.json.JSONObject disc = discs.optJSONObject(i);
                if (disc == null) {
                    continue;
                }
                String songName = disc.optString("songName", "").trim();
                if (songName.isEmpty()) {
                    continue;
                }
                String discNo = disc.optString("disc", "").trim();
                String trackNo = disc.optString("no", "").trim();
                String artists = joinObjects(disc.optJSONArray("artistChangeDTOS"), "name");
                sb.append('\n');
                if (!discNo.isEmpty() && !"1".equals(discNo)) {
                    sb.append("Disc ").append(discNo).append(" · ");
                }
                if (!trackNo.isEmpty()) {
                    sb.append(trackNo).append(". ");
                }
                sb.append(songName);
                if (!artists.isEmpty()) {
                    sb.append(" — ").append(artists);
                }
            }
        }
        return sb.toString().trim();
    }

    private static void appendSummaryLine(StringBuilder sb, String label, String value) {
        if (value == null) {
            return;
        }
        String trimmed = value.trim();
        if (trimmed.isEmpty() || "null".equals(trimmed)) {
            return;
        }
        if (sb.length() > 0) {
            sb.append('\n');
        }
        sb.append(label).append("：").append(trimmed);
    }

    private static TextView sectionTitle(Context context, String text) {
        TextView title = new TextView(context);
        title.setText(text);
        title.setTextAppearance(com.google.android.material.R.style
                .TextAppearance_Material3_TitleSmall);
        title.setTextColor(MaterialColors.getColor(title,
                androidx.appcompat.R.attr.colorPrimary));
        title.setPadding(0, dp(context, 14), 0, dp(context, 4));
        return title;
    }

    private static void addRow(Context context, LinearLayout body, String label, String value,
                               boolean missing) {
        String shown = missing || value == null || value.trim().isEmpty()
                ? context.getString(R.string.form_value_missing) : value.trim();
        // 长值（专辑名、来源 URL、长文本）改为「标签在上、值在下」，避免左右两列互相挤压
        boolean longValue = shown.length() > 22 || shown.contains("\n");

        LinearLayout row = new LinearLayout(context);
        row.setOrientation(longValue ? LinearLayout.VERTICAL : LinearLayout.HORIZONTAL);
        row.setPadding(0, dp(context, 4), 0, dp(context, 4));

        TextView tvLabel = new TextView(context);
        tvLabel.setText(label);
        tvLabel.setTextAppearance(com.google.android.material.R.style
                .TextAppearance_Material3_BodySmall);
        tvLabel.setTextColor(MaterialColors.getColor(tvLabel,
                com.google.android.material.R.attr.colorOnSurfaceVariant));
        if (longValue) {
            tvLabel.setLayoutParams(new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT));
        } else {
            tvLabel.setLayoutParams(new LinearLayout.LayoutParams(0,
                    LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        }
        row.addView(tvLabel);

        TextView tvValue = new TextView(context);
        tvValue.setText(shown);
        tvValue.setTextIsSelectable(true);
        tvValue.setGravity(longValue ? Gravity.START : Gravity.END);
        tvValue.setTextAppearance(com.google.android.material.R.style
                .TextAppearance_Material3_BodySmall);
        tvValue.setTextColor(MaterialColors.getColor(tvValue,
                missing ? com.google.android.material.R.attr.colorOnSurfaceVariant
                        : com.google.android.material.R.attr.colorOnSurface));
        if (longValue) {
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT);
            lp.topMargin = dp(context, 2);
            tvValue.setLayoutParams(lp);
            tvValue.setLineSpacing(0f, 1.2f);
        } else {
            tvValue.setLayoutParams(new LinearLayout.LayoutParams(0,
                    LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        }
        row.addView(tvValue);
        body.addView(row);
    }

    private static LinearLayout.LayoutParams dividerLp(Context context) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(context, 8);
        return lp;
    }

    private static String join(java.util.List<String> values) {
        return values == null ? "" : String.join("、", values);
    }

    private static String formatTime(long millis) {
        if (millis <= 0L) {
            return "";
        }
        long ms = millis < 100000000000L ? millis * 1000L : millis;
        try {
            return TIME.format(new Date(ms));
        } catch (Exception e) {
            return "";
        }
    }

    private static void copy(Activity activity, String text) {
        try {
            ClipboardManager cm = (ClipboardManager) activity
                    .getSystemService(Context.CLIPBOARD_SERVICE);
            if (cm == null) {
                return;
            }
            cm.setPrimaryClip(ClipData.newPlainText("lyric", text));
            Feedback.show(activity, R.string.form_copied);
        } catch (Exception e) {
            Feedback.show(activity, R.string.form_copy_failed);
        }
    }

    private static int dp(Context context, int value) {
        return Math.round(value * context.getResources().getDisplayMetrics().density);
    }
}
