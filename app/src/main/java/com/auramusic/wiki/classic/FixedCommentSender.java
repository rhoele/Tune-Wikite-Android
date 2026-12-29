package com.auramusic.wiki.classic;

import android.app.Activity;
import android.content.Intent;
import android.view.View;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * 固定评论快捷发送。
 *
 * <p>语义是「点一下即发布」：不进入编辑页、不预填待提交。目标类型严格按按钮决定
 * （专辑只能是专辑、单曲只能是单曲），目标 ID 缺失或内容为空时不发请求。
 *
 * <p>防重复：{@link #BUSY} 保证同一时刻只有一次提交；请求期间再次点击只提示
 * 「正在发布」，不会产生第二条评论。
 */
final class FixedCommentSender {

    private static final ExecutorService IO = Executors.newSingleThreadExecutor(runnable -> {
        Thread thread = new Thread(runnable, "fixed-comment");
        thread.setDaemon(true);
        return thread;
    });

    private static final AtomicBoolean BUSY = new AtomicBoolean(false);

    private FixedCommentSender() {
    }

    /**
     * 手势触发固定评论的统一入口：
     * <ul>
     *   <li>若用户开启「手势发固定评论前确认」（默认开启）：弹出双 UI 确认抽屉，展示目标与文案，
     *       并支持在确认前一键切换单曲 ↔ 专辑或选曲，同时支持临时微调文案；</li>
     *   <li>若关闭确认：直接按当前解析目标一键直发，保持熟手极速体验。</li>
     * </ul>
     */
    static void sendWithOptionalConfirm(Activity activity,
                                        CommentTargets.ResolvedTarget resolved) {
        if (activity == null || activity.isFinishing() || activity.isDestroyed()
                || resolved == null || resolved.primary == null) {
            return;
        }
        if (!WikiPrefs.confirmFixedComment(activity)) {
            send(activity, resolved.primary.album, resolved.primary.id, resolved.primary.name);
            return;
        }
        if (!WikiPrefs.hasCookie(activity)) {
            Feedback.action(anchor(activity), R.string.comment_need_login, R.string.comment_go_login,
                    () -> activity.startActivity(new Intent(activity, LoginActivity.class)));
            return;
        }
        if (AppearanceManager.isCoui(activity)) {
            CouiBusinessSheets.showFixedCommentConfirm(activity, resolved,
                    (album, targetId, targetName, content) ->
                            send(activity, album, targetId, targetName, content));
            return;
        }
        showClassicConfirmSheet(activity, resolved);
    }

    /** Classic Material 3 固定评论发前确认抽屉（与 COUI 能力 1:1 对齐）。 */
    private static void showClassicConfirmSheet(Activity activity,
                                                CommentTargets.ResolvedTarget resolved) {
        com.google.android.material.bottomsheet.BottomSheetDialog dialog =
                new com.google.android.material.bottomsheet.BottomSheetDialog(activity);
        android.widget.LinearLayout root = new android.widget.LinearLayout(activity);
        root.setOrientation(android.widget.LinearLayout.VERTICAL);
        float d = activity.getResources().getDisplayMetrics().density;
        int pad = Math.round(16f * d);
        root.setPadding(pad, Math.round(4f * d), pad, pad);
        SheetChrome.addDragHandle(activity, root);

        android.widget.TextView tvTitle = new android.widget.TextView(activity);
        tvTitle.setText(R.string.comment_confirm_title);
        tvTitle.setTextAppearance(com.google.android.material.R.style.TextAppearance_Material3_TitleMedium);
        root.addView(tvTitle);

        androidx.core.widget.NestedScrollView bodyScroll = new androidx.core.widget.NestedScrollView(activity);
        bodyScroll.setOverScrollMode(View.OVER_SCROLL_NEVER);
        android.widget.LinearLayout body = new android.widget.LinearLayout(activity);
        body.setOrientation(android.widget.LinearLayout.VERTICAL);
        bodyScroll.addView(body, new android.widget.FrameLayout.LayoutParams(
                android.widget.FrameLayout.LayoutParams.MATCH_PARENT, android.widget.FrameLayout.LayoutParams.WRAP_CONTENT));
        root.addView(bodyScroll, new android.widget.LinearLayout.LayoutParams(
                android.widget.LinearLayout.LayoutParams.MATCH_PARENT, android.widget.LinearLayout.LayoutParams.WRAP_CONTENT));

        final CommentTargets.Target[] active = {resolved.primary};
        final android.widget.TextView tvTarget = new android.widget.TextView(activity);
        tvTarget.setTextAppearance(com.google.android.material.R.style.TextAppearance_Material3_BodyMedium);
        android.widget.LinearLayout.LayoutParams targetLp = new android.widget.LinearLayout.LayoutParams(
                android.widget.LinearLayout.LayoutParams.MATCH_PARENT, android.widget.LinearLayout.LayoutParams.WRAP_CONTENT);
        targetLp.topMargin = Math.round(10f * d);
        body.addView(tvTarget, targetLp);

        android.widget.LinearLayout switchRow = new android.widget.LinearLayout(activity);
        switchRow.setOrientation(android.widget.LinearLayout.HORIZONTAL);
        android.widget.LinearLayout.LayoutParams swRowLp = new android.widget.LinearLayout.LayoutParams(
                android.widget.LinearLayout.LayoutParams.MATCH_PARENT, android.widget.LinearLayout.LayoutParams.WRAP_CONTENT);
        swRowLp.topMargin = Math.round(8f * d);
        body.addView(switchRow, swRowLp);

        com.google.android.material.textfield.TextInputLayout til = new com.google.android.material.textfield.TextInputLayout(activity);
        til.setHint(activity.getString(R.string.comment_confirm_content));
        til.setBoxBackgroundMode(com.google.android.material.textfield.TextInputLayout.BOX_BACKGROUND_OUTLINE);
        com.google.android.material.textfield.TextInputEditText input = new com.google.android.material.textfield.TextInputEditText(til.getContext());
        input.setMinLines(2);
        input.setMaxLines(5);
        input.setGravity(android.view.Gravity.TOP | android.view.Gravity.START);
        til.addView(input);
        android.widget.LinearLayout.LayoutParams tilLp = new android.widget.LinearLayout.LayoutParams(
                android.widget.LinearLayout.LayoutParams.MATCH_PARENT, android.widget.LinearLayout.LayoutParams.WRAP_CONTENT);
        tilLp.topMargin = Math.round(10f * d);
        body.addView(til, tilLp);

        @SuppressWarnings("unchecked")
        final java.util.Map<String, CommentEmojiRegistry.EmojiEntry>[] emojiCatalogBox =
                new java.util.Map[]{CommentEmojiRegistry.peekCloudCatalog(activity)};
        final CommentEmojiUi.InlineInputDecorator inlineEmoji = new CommentEmojiUi.InlineInputDecorator(input);
        inlineEmoji.updateCatalog(emojiCatalogBox[0]);
        android.widget.LinearLayout metaRow = new android.widget.LinearLayout(activity);
        metaRow.setOrientation(android.widget.LinearLayout.HORIZONTAL);
        metaRow.setGravity(android.view.Gravity.CENTER_VERTICAL);
        android.widget.LinearLayout.LayoutParams metaLp = new android.widget.LinearLayout.LayoutParams(
                android.widget.LinearLayout.LayoutParams.MATCH_PARENT, android.widget.LinearLayout.LayoutParams.WRAP_CONTENT);
        metaLp.topMargin = Math.round(6f * d);
        body.addView(metaRow, metaLp);
        final android.widget.TextView tvCounter = new android.widget.TextView(activity);
        tvCounter.setTextAppearance(R.style.TextAppearance_ClassicWiki_Supporting);
        metaRow.addView(tvCounter, new android.widget.LinearLayout.LayoutParams(0, android.widget.LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        final CommentEmojiUi.PickerController emojiPicker = new CommentEmojiUi.PickerController(activity, input,
                () -> SheetChrome.fitScrollHeightReserving(activity, root, bodyScroll, body, 0.88f, 0));
        emojiPicker.updateGroups(emojiCatalogBox[0], emojiCatalogBox[0].isEmpty());
        metaRow.addView(emojiPicker.toggleChip);
        android.widget.LinearLayout.LayoutParams pickerLp = new android.widget.LinearLayout.LayoutParams(
                android.widget.LinearLayout.LayoutParams.MATCH_PARENT, android.widget.LinearLayout.LayoutParams.WRAP_CONTENT);
        pickerLp.topMargin = Math.round(8f * d);
        body.addView(emojiPicker.panelView, pickerLp);

        com.google.android.material.button.MaterialButton btnSwitch =
                new com.google.android.material.button.MaterialButton(activity, null,
                        com.google.android.material.R.attr.materialButtonOutlinedStyle);
        switchRow.addView(btnSwitch);

        final Runnable[] syncUi = new Runnable[1];
        syncUi[0] = () -> {
            CommentTargets.Target cur = active[0];
            String typeLabel = activity.getString(cur.album
                    ? R.string.comment_title_album : R.string.comment_title_song);
            String name = cur.name == null || cur.name.trim().isEmpty() ? typeLabel : cur.name.trim();
            tvTarget.setText(typeLabel + " · " + name);
            String preset = WikiPrefs.fixedComment(activity, cur.album);
            input.setText(preset);
            input.setSelection(preset.length());

            if (resolved.alt != null && resolved.alt.id > 0L) {
                switchRow.setVisibility(View.VISIBLE);
                btnSwitch.setText(cur.album
                        ? R.string.comment_confirm_switch_song
                        : R.string.comment_confirm_switch_album);
            } else if (resolved.albumTracks.size() > 1) {
                switchRow.setVisibility(View.VISIBLE);
                btnSwitch.setText(cur.album
                        ? activity.getString(R.string.comment_confirm_pick_track, resolved.albumTracks.size())
                        : activity.getString(R.string.comment_confirm_switch_album));
            } else {
                switchRow.setVisibility(View.GONE);
            }
        };
        syncUi[0].run();

        btnSwitch.setOnClickListener(v -> {
            HapticsManager.tap(v);
            if (resolved.alt != null && resolved.alt.id > 0L) {
                active[0] = (active[0] == resolved.primary) ? resolved.alt : resolved.primary;
                syncUi[0].run();
            } else if (resolved.albumTracks.size() > 1) {
                if (!active[0].album) {
                    active[0] = resolved.primary;
                    syncUi[0].run();
                } else {
                    CommentTargets.chooseTrackFromList(activity, resolved.albumTracks,
                            resolved.primary.name, target -> {
                                if (target != null) {
                                    active[0] = target;
                                    syncUi[0].run();
                                }
                            });
                }
            }
        });

        android.widget.LinearLayout actions = new android.widget.LinearLayout(activity);
        actions.setOrientation(android.widget.LinearLayout.HORIZONTAL);
        actions.setGravity(android.view.Gravity.END | android.view.Gravity.CENTER_VERTICAL);
        android.widget.LinearLayout.LayoutParams actLp = new android.widget.LinearLayout.LayoutParams(
                android.widget.LinearLayout.LayoutParams.MATCH_PARENT,
                android.widget.LinearLayout.LayoutParams.WRAP_CONTENT);
        actLp.topMargin = Math.round(14f * d);
        root.addView(actions, actLp);

        com.google.android.material.button.MaterialButton btnCancel =
                new com.google.android.material.button.MaterialButton(activity, null,
                        androidx.appcompat.R.attr.borderlessButtonStyle);
        btnCancel.setText(R.string.action_cancel);
        btnCancel.setOnClickListener(v -> dialog.dismiss());
        actions.addView(btnCancel);

        com.google.android.material.button.MaterialButton btnConfirm =
                new com.google.android.material.button.MaterialButton(activity);
        btnConfirm.setText(R.string.comment_confirm_send);
        btnConfirm.setOnClickListener(v -> {
            HapticsManager.tap(v);
            CharSequence txt = input.getText();
            String finalText = txt == null ? "" : txt.toString().trim();
            if (finalText.isEmpty()) {
                Feedback.show(root, R.string.comment_empty_input);
                return;
            }
            if (finalText.length() > MusicApiClient.MAX_COMMENT_LENGTH) {
                Feedback.show(root, "评论字数不能超过 " + MusicApiClient.MAX_COMMENT_LENGTH + " 字");
                return;
            }
            dialog.dismiss();
            CommentTargets.Target cur = active[0];
            send(activity, cur.album, cur.id, cur.name, finalText);
        });
        actions.addView(btnConfirm);

        final int normalColor = com.google.android.material.color.MaterialColors.getColor(
                tvCounter, com.google.android.material.R.attr.colorOnSurfaceVariant);
        final int errorColor = com.google.android.material.color.MaterialColors.getColor(
                tvCounter, androidx.appcompat.R.attr.colorError);
        final Runnable updateCounter = () -> {
            CharSequence txt = input.getText();
            int len = txt == null ? 0 : txt.toString().trim().length();
            boolean over = len > MusicApiClient.MAX_COMMENT_LENGTH;
            if (over) {
                tvCounter.setText("超出评论字数上限（" + len + "/" + MusicApiClient.MAX_COMMENT_LENGTH + "）");
                tvCounter.setTextColor(errorColor);
            } else if (len == 0) {
                tvCounter.setText(R.string.comment_fixed_not_set);
                tvCounter.setTextColor(normalColor);
            } else {
                tvCounter.setText(len + "/" + MusicApiClient.MAX_COMMENT_LENGTH);
                tvCounter.setTextColor(normalColor);
            }
            btnConfirm.setEnabled(len > 0 && !over);
        };
        updateCounter.run();
        input.addTextChangedListener(new android.text.TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) {}
            @Override public void afterTextChanged(android.text.Editable s) { updateCounter.run(); }
        });
        IO.execute(() -> {
            java.util.Map<String, CommentEmojiRegistry.EmojiEntry> loaded =
                    CommentEmojiRegistry.loadCloudCatalog(activity, null);
            activity.runOnUiThread(() -> {
                if (!dialog.isShowing() || activity.isFinishing()) return;
                if (!loaded.isEmpty()) emojiCatalogBox[0] = loaded;
                emojiPicker.updateGroups(emojiCatalogBox[0], false);
                inlineEmoji.updateCatalog(emojiCatalogBox[0]);
            });
        });

        int wDp = WindowLayoutMetrics.screenWidthDp(activity);
        int hDp = WindowLayoutMetrics.screenHeightDp(activity);
        boolean twoPane = WindowLayoutMetrics.useTwoPaneSheet(wDp, hDp);
        if (twoPane && emojiPicker.panelView.getParent() instanceof android.view.ViewGroup) {
            ((android.view.ViewGroup) emojiPicker.panelView.getParent()).removeView(emojiPicker.panelView);
            if (bodyScroll.getParent() instanceof android.view.ViewGroup) {
                ((android.view.ViewGroup) bodyScroll.getParent()).removeView(bodyScroll);
            }
            android.widget.LinearLayout splitRow = new android.widget.LinearLayout(activity);
            splitRow.setOrientation(android.widget.LinearLayout.HORIZONTAL);
            splitRow.addView(bodyScroll, new android.widget.LinearLayout.LayoutParams(
                    0, android.widget.LinearLayout.LayoutParams.WRAP_CONTENT, 0.54f));
            android.widget.LinearLayout.LayoutParams rLp = new android.widget.LinearLayout.LayoutParams(
                    0, android.widget.LinearLayout.LayoutParams.WRAP_CONTENT, 0.46f);
            rLp.setMarginStart(Math.round(12f * d));
            splitRow.addView(emojiPicker.panelView, rLp);
            int actionsIdx = root.indexOfChild(actions);
            root.addView(splitRow, Math.max(0, actionsIdx), new android.widget.LinearLayout.LayoutParams(
                    android.widget.LinearLayout.LayoutParams.MATCH_PARENT,
                    android.widget.LinearLayout.LayoutParams.WRAP_CONTENT));
        }

        dialog.setContentView(root);
        CouiStyleHelper.applyBottomSheetChrome(dialog, root);
        if (twoPane) {
            dialog.getBehavior().setMaxWidth(Math.round(
                    Math.min(780, WindowLayoutMetrics.twoPaneSheetMaxWidthDp(wDp)) * d));
        }
        SheetChrome.configureImeResize(dialog);
        dialog.getBehavior().setSkipCollapsed(true);
        dialog.getBehavior().setState(
                com.google.android.material.bottomsheet.BottomSheetBehavior.STATE_EXPANDED);
        final int imePad = Math.round(8f * d);
        androidx.core.view.ViewCompat.setOnApplyWindowInsetsListener(root, (v, insets) -> {
            int ime = insets.getInsets(androidx.core.view.WindowInsetsCompat.Type.ime()).bottom;
            int nav = insets.getInsets(androidx.core.view.WindowInsetsCompat.Type.navigationBars()).bottom;
            boolean typing = ime > 0;
            if (typing) emojiPicker.hide();
            v.setPadding(pad, v.getPaddingTop(), pad, typing ? imePad : Math.max(pad, nav));
            if (!twoPane) {
                SheetChrome.fitScrollHeightReserving(activity, root, bodyScroll, body, 0.88f, 0);
            }
            return insets;
        });
        dialog.show();
        if (!twoPane) {
            SheetChrome.fitScrollHeightReserving(activity, root, bodyScroll, body, 0.88f, 0);
        }
    }

    /**
     * @param album    true 发布专辑固定评论，false 发布单曲固定评论
     * @param targetId 专辑 / 单曲 ID
     * @param name     目标名称，仅用于成功提示
     */
    static void send(Activity activity, boolean album, long targetId, String name) {
        send(activity, album, targetId, name, null);
    }

    static void send(Activity activity, boolean album, long targetId, String name,
                     @androidx.annotation.Nullable String overrideContent) {
        if (activity == null || activity.isFinishing() || activity.isDestroyed()) {
            return;
        }
        View anchor = anchor(activity);
        if (targetId <= 0L) {
            Feedback.show(anchor, R.string.comment_target_missing);
            return;
        }
        if (!WikiPrefs.hasCookie(activity)) {
            Feedback.action(anchor, R.string.comment_need_login, R.string.comment_go_login,
                    () -> activity.startActivity(new Intent(activity, LoginActivity.class)));
            return;
        }
        String content = overrideContent != null
                ? overrideContent : WikiPrefs.fixedComment(activity, album);
        if (content.trim().isEmpty()) {
            Class<?> targetSettings = AppearanceManager.isCoui(activity)
                    ? CouiContributionSettingsActivity.class
                    : ContributionSettingsActivity.class;
            Feedback.action(anchor, R.string.comment_fixed_empty,
                    R.string.comment_open_settings,
                    () -> activity.startActivity(new Intent(activity, targetSettings)));
            return;
        }
        if (content.trim().length() > MusicApiClient.MAX_COMMENT_LENGTH) {
            Feedback.show(anchor, "评论字数不能超过 " + MusicApiClient.MAX_COMMENT_LENGTH + " 字");
            return;
        }
        if (!BUSY.compareAndSet(false, true)) {
            Feedback.show(anchor, R.string.comment_fixed_sending);
            return;
        }
        // 与评论抽屉共用同一套节流，避免绕过界面连续发固定评论
        CommentRateLimiter.Status status = CommentRateLimiter.status(activity);
        if (status.blocked()) {
            BUSY.set(false);
            Feedback.show(anchor, CommentRateLimiter.message(activity, status));
            return;
        }
        Feedback.show(anchor, R.string.comment_fixed_sending);
        Http.CancelToken token = new Http.CancelToken();
        String threadId = album
                ? MusicApiClient.albumThreadId(targetId) : MusicApiClient.songThreadId(targetId);

        IO.execute(() -> {
            String error = null;
            final boolean[] needLogin = {false};
            try {
                MusicApiClient.postComment(activity, threadId, content, token);
            } catch (WikiException e) {
                needLogin[0] = e.getKind() == WikiException.Kind.NO_CREDENTIAL;
                error = describe(activity, e);
            } catch (Exception e) {
                error = e.getMessage();
            } finally {
                BUSY.set(false);
            }
            if (error == null) {
                CommentRateLimiter.onSent(activity);
            } else if (error.contains("频繁")) {
                CommentRateLimiter.onThrottled(activity);
            }
            final String failure = error;
            activity.runOnUiThread(() -> {
                if (activity.isFinishing() || activity.isDestroyed()) {
                    return;
                }
                String type = activity.getString(album
                        ? R.string.comment_label_album : R.string.comment_label_song);
                String target = name == null || name.trim().isEmpty()
                        ? type : type + "《" + name.trim() + "》";
                if (failure == null) {
                    Feedback.show(anchor, activity.getString(
                            R.string.comment_fixed_sent, target));
                } else if (needLogin[0]) {
                    Feedback.action(anchor, activity.getString(
                            R.string.comment_fixed_failed, failure), R.string.comment_go_login,
                            () -> activity.startActivity(
                                    new Intent(activity, LoginActivity.class)));
                } else {
                    Feedback.showLong(anchor, activity.getString(
                            R.string.comment_fixed_failed, failure));
                }
            });
        });
    }

    private static String describe(Activity activity, WikiException e) {
        if (e == null) {
            return activity.getString(R.string.comment_error, "");
        }
        if (e.getKind() == WikiException.Kind.NO_CREDENTIAL) {
            String message = e.getMessage();
            return message == null || message.trim().isEmpty()
                    ? activity.getString(R.string.comment_need_login) : message;
        }
        String message = e.getMessage();
        return message == null || message.trim().isEmpty()
                ? activity.getString(R.string.playlist_error) : message;
    }

    private static View anchor(Activity activity) {
        View content = activity.findViewById(android.R.id.content);
        return content != null ? content : activity.getWindow().getDecorView();
    }
}
