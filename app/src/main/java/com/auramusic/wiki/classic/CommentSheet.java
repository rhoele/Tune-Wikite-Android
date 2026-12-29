package com.auramusic.wiki.classic;

import android.app.Activity;
import android.content.Context;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;

import androidx.annotation.Nullable;
import androidx.core.widget.NestedScrollView;

import com.google.android.material.bottomsheet.BottomSheetBehavior;
import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.color.MaterialColors;
import com.google.android.material.divider.MaterialDivider;
import com.google.android.material.textfield.TextInputEditText;
import com.google.android.material.textfield.TextInputLayout;

import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * 评论入口（只读列表 + 浏览器兜底）。
 *
 * <p>与表单预览完全独立：这里不展示贡献表单，表单预览也不提供评论入口。
 * 固定评论的「直接发布」不在本抽屉内，由 {@link FixedCommentSender} 执行，
 * 保证「快捷按钮点一下即发布」的语义，而不是预填后再手动提交。
 */
final class CommentSheet {

    interface OnClose {
        void onClose();
    }

    private static final ExecutorService IO = Executors.newSingleThreadExecutor(runnable -> {
        Thread thread = new Thread(runnable, "comment-sheet");
        thread.setDaemon(true);
        return thread;
    });

    /** 每次拉取的条数；网易云接口单页上限 100。 */
    private static final int PAGE_SIZE = 20;

    /** 已加载的评论与分页状态，供「加载更多」续接。 */
    private static final class PageState {
        final List<MusicApiClient.Comment> items = new java.util.ArrayList<>();
        int total;
        int pageNo = 1;
        String cursor = "";
        MusicApiClient.CommentSort sort = MusicApiClient.CommentSort.RECOMMEND;
        boolean hasMore;
        boolean loading;
        /** 内容刷新正在排队：发布评论时若上一页还没回来，等它结束后补一次从头加载。 */
        boolean pendingReset;
        boolean twoPane;
        /** 整个抽屉共用的取消句柄（列表刷新、加载更多、发布评论都用它）。 */
        Http.CancelToken token;
        /** 输入法是否正在显示：显示时收起评论列表，避免输入框与键盘之间留一大段空白。 */
        boolean typing;
        /** 当前正在回复的目标评论（null 表示发表普通评论）。 */
        @Nullable
        MusicApiClient.Comment replyTarget;
        @Nullable
        Runnable onReplyChanged;
        /** 各顶层评论的楼层回复展开态缓存。 */
        final java.util.Map<Long, FloorCache> floors = new java.util.HashMap<>();
        /** 云端评论表情字典缓存（用于内联渲染与表情面板）。 */
        java.util.Map<String, CommentEmojiRegistry.EmojiEntry> emojiCatalog =
                java.util.Collections.emptyMap();
    }

    private static final class FloorCache {
        boolean expanded;
        boolean loading;
        boolean loadedOnce;
        boolean hasMore;
        long nextTime;
        @Nullable
        String error;
        final List<MusicApiClient.Comment> items = new java.util.ArrayList<>();
    }

    private CommentSheet() {
    }

    /**
     * @param album  true 为专辑评论，false 为单曲评论
     * @param targetId 专辑 / 单曲 ID，必须为正数
     */
    static void show(Activity activity, boolean album, long targetId, String targetName) {
        show(activity, album, targetId, targetName, false, 0L, "");
    }

    /**
     * 带可选对照目标（单曲 ↔ 所属专辑）的原版评论抽屉，与 COUI 评论抽屉保持双 UI 能力一致。
     */
    static void show(Activity activity, boolean album, long targetId, String targetName,
                     boolean hasAltTarget, long altTargetId, String altTargetName) {
        show(activity, album, targetId, targetName, hasAltTarget, altTargetId, altTargetName, null);
    }

    /**
     * 完整版原版评论抽屉（支持单曲 ↔ 专辑切换、多曲专辑切单曲、推荐/最热/最新排序、删除本人评论与楼层回复）。
     */
    static void show(Activity activity, boolean album, long targetId, String targetName,
                     boolean hasAltTarget, long altTargetId, String altTargetName,
                     @Nullable List<MusicApiClient.TrackInfo> albumTracks) {
        if (activity == null || activity.isFinishing() || activity.isDestroyed()) {
            return;
        }
        if (targetId <= 0L) {
            Feedback.show(activity.findViewById(android.R.id.content),
                    R.string.comment_target_missing);
            return;
        }
        if (!WikiPrefs.hasCookie(activity)) {
            Feedback.action(activity.findViewById(android.R.id.content),
                    R.string.comment_need_login, R.string.comment_go_login,
                    () -> activity.startActivity(
                            new android.content.Intent(activity, LoginActivity.class)));
            return;
        }

        BottomSheetDialog dialog = new BottomSheetDialog(activity);
        LinearLayout root = new LinearLayout(activity);
        root.setOrientation(LinearLayout.VERTICAL);
        int pad = dp(activity, 16);
        root.setPadding(pad, dp(activity, 4), pad, dp(activity, 16));

        SheetChrome.addDragHandle(activity, root);

        LinearLayout titleRow = new LinearLayout(activity);
        titleRow.setOrientation(LinearLayout.HORIZONTAL);
        titleRow.setGravity(Gravity.CENTER_VERTICAL);
        root.addView(titleRow);

        final List<MusicApiClient.TrackInfo> tracks = albumTracks == null
                ? java.util.Collections.<MusicApiClient.TrackInfo>emptyList() : albumTracks;
        final boolean hasMultiTracks = tracks.size() > 1;
        final boolean[] canSwitch = {hasAltTarget && altTargetId > 0L};
        final long[] altIdBox = {altTargetId};
        final String[] altNameBox = {altTargetName == null ? "" : altTargetName};
        final boolean[] activeAlbum = {album};
        final long[] activeId = {targetId};
        final String[] activeName = {targetName == null ? "" : targetName};
        final String[] activeThread = {album
                ? MusicApiClient.albumThreadId(targetId) : MusicApiClient.songThreadId(targetId)};

        TextView tvTitle = new TextView(activity);
        Runnable syncTitle = () -> {
            String type = activity.getString(activeAlbum[0]
                    ? R.string.comment_title_album : R.string.comment_title_song);
            String n = activeName[0] == null ? "" : activeName[0].trim();
            tvTitle.setText(n.isEmpty() ? type : type + " · " + n);
        };
        syncTitle.run();
        tvTitle.setTextAppearance(com.google.android.material.R.style
                .TextAppearance_Material3_TitleMedium);
        tvTitle.setTextColor(MaterialColors.getColor(tvTitle,
                com.google.android.material.R.attr.colorOnSurface));
        tvTitle.setMaxLines(2);
        tvTitle.setEllipsize(android.text.TextUtils.TruncateAt.END);
        titleRow.addView(tvTitle, new LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        // 浏览器兜底属于次要操作：缩成标题右侧的文字链接，把纵向空间留给输入区
        TextView openWeb = new TextView(activity);
        openWeb.setText(R.string.comment_open_web);
        openWeb.setTextAppearance(com.google.android.material.R.style
                .TextAppearance_Material3_LabelLarge);
        openWeb.setTextColor(MaterialColors.getColor(openWeb,
                androidx.appcompat.R.attr.colorPrimary));
        int linkPad = dp(activity, 8);
        openWeb.setPadding(linkPad, linkPad, 0, linkPad);
        openWeb.setOnClickListener(v -> {
            HapticsManager.tap(v);
            dialog.dismiss();
            WikiLinks.open(activity, activeAlbum[0]
                    ? WikiLinks.albumUrl(activeId[0]) : WikiLinks.songUrl(activeId[0]));
        });
        titleRow.addView(openWeb);

        final PageState state = new PageState();
        state.emojiCatalog = CommentEmojiRegistry.peekCloudCatalog(activity);

        // 排序切换栏 + 刷新按钮（推荐 / 最热 / 最新）
        LinearLayout sortRow = new LinearLayout(activity);
        sortRow.setOrientation(LinearLayout.HORIZONTAL);
        sortRow.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams sortRowLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        sortRowLp.topMargin = dp(activity, 6);
        root.addView(sortRow, sortRowLp);

        NestedScrollView scroll = new NestedScrollView(activity);
        LinearLayout.LayoutParams scrollLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f);
        scrollLp.topMargin = dp(activity, 8);
        root.addView(scroll, scrollLp);

        LinearLayout list = new LinearLayout(activity);
        list.setOrientation(LinearLayout.VERTICAL);
        scroll.addView(list);

        final TextView[] sortChips = new TextView[3];
        final MusicApiClient.CommentSort[] sortValues = {
                MusicApiClient.CommentSort.RECOMMEND,
                MusicApiClient.CommentSort.HOT,
                MusicApiClient.CommentSort.LATEST,
        };
        final int[] sortLabels = {
                R.string.comment_sort_recommend,
                R.string.comment_sort_hot,
                R.string.comment_sort_latest,
        };
        Runnable syncSortStyle = () -> {
            for (int i = 0; i < sortChips.length; i++) {
                TextView chip = sortChips[i];
                if (chip == null) {
                    continue;
                }
                boolean selected = state.sort == sortValues[i];
                int bg = MaterialColors.getColor(chip, selected
                        ? com.google.android.material.R.attr.colorSecondaryContainer
                        : com.google.android.material.R.attr.colorSurfaceContainerHighest);
                int fg = MaterialColors.getColor(chip, selected
                        ? com.google.android.material.R.attr.colorOnSecondaryContainer
                        : com.google.android.material.R.attr.colorOnSurfaceVariant);
                android.graphics.drawable.GradientDrawable gd = new android.graphics.drawable.GradientDrawable();
                gd.setCornerRadius(dp(activity, 10));
                gd.setColor(bg);
                chip.setBackground(gd);
                chip.setTextColor(fg);
            }
        };
        for (int i = 0; i < sortValues.length; i++) {
            final MusicApiClient.CommentSort mode = sortValues[i];
            TextView chip = new TextView(activity);
            chip.setText(sortLabels[i]);
            chip.setTextAppearance(com.google.android.material.R.style.TextAppearance_Material3_LabelMedium);
            chip.setPadding(dp(activity, 10), dp(activity, 4), dp(activity, 10), dp(activity, 4));
            LinearLayout.LayoutParams cLp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            if (i > 0) {
                cLp.leftMargin = dp(activity, 6);
            }
            chip.setOnClickListener(v -> {
                if (state.sort == mode) {
                    return;
                }
                HapticsManager.tap(v);
                state.sort = mode;
                state.floors.clear();
                if (state.token != null) {
                    state.token.cancel();
                }
                state.token = new Http.CancelToken();
                state.loading = false;
                syncSortStyle.run();
                loadPage(activity, list, scroll, activeThread[0], dialog, state, true);
            });
            sortChips[i] = chip;
            sortRow.addView(chip, cLp);
        }
        syncSortStyle.run();

        View sortSpacer = new View(activity);
        sortRow.addView(sortSpacer, new LinearLayout.LayoutParams(0, 1, 1f));

        TextView refreshBtn = new TextView(activity);
        refreshBtn.setText(R.string.comment_refresh);
        refreshBtn.setTextAppearance(com.google.android.material.R.style.TextAppearance_Material3_LabelMedium);
        refreshBtn.setTextColor(MaterialColors.getColor(refreshBtn, androidx.appcompat.R.attr.colorPrimary));
        refreshBtn.setPadding(dp(activity, 8), dp(activity, 4), dp(activity, 4), dp(activity, 4));
        refreshBtn.setOnClickListener(v -> {
            HapticsManager.tap(v);
            state.floors.clear();
            if (state.token != null) {
                state.token.cancel();
            }
            state.token = new Http.CancelToken();
            state.loading = false;
            loadPage(activity, list, scroll, activeThread[0], dialog, state, true);
        });
        sortRow.addView(refreshBtn);

        final TextView switchBtn = new TextView(activity);
        Runnable syncSwitch = () -> {
            if (hasMultiTracks) {
                switchBtn.setText(activeAlbum[0]
                        ? R.string.comment_switch_track : R.string.comment_title_album);
                switchBtn.setVisibility(View.VISIBLE);
            } else {
                switchBtn.setText(activeAlbum[0]
                        ? R.string.comment_title_song : R.string.comment_title_album);
                switchBtn.setVisibility(canSwitch[0] ? View.VISIBLE : View.GONE);
            }
        };
        syncSwitch.run();
        switchBtn.setTextAppearance(com.google.android.material.R.style
                .TextAppearance_Material3_LabelMedium);
        switchBtn.setTextColor(MaterialColors.getColor(switchBtn,
                androidx.appcompat.R.attr.colorPrimary));
        switchBtn.setBackground(SheetChrome.rounded(switchBtn,
                com.google.android.material.R.attr.colorSurfaceContainerHighest, 10));
        switchBtn.setPadding(dp(activity, 10), dp(activity, 4), dp(activity, 10), dp(activity, 4));
        LinearLayout.LayoutParams swLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        swLp.rightMargin = dp(activity, 6);
        final Runnable[] onTargetSwitched = new Runnable[1];
        Runnable applyTargetSwitch = () -> {
            activeThread[0] = activeAlbum[0]
                    ? MusicApiClient.albumThreadId(activeId[0])
                    : MusicApiClient.songThreadId(activeId[0]);
            state.replyTarget = null;
            state.floors.clear();
            if (state.onReplyChanged != null) {
                state.onReplyChanged.run();
            }
            if (state.token != null) {
                state.token.cancel();
            }
            state.token = new Http.CancelToken();
            state.loading = false;
            syncTitle.run();
            syncSwitch.run();
            if (onTargetSwitched[0] != null) {
                onTargetSwitched[0].run();
            }
            showLoading(activity, list);
            loadPage(activity, list, scroll, activeThread[0], dialog, state, true);
        };
        switchBtn.setOnClickListener(v -> {
            HapticsManager.tap(v);
            if (hasMultiTracks) {
                if (activeAlbum[0]) {
                    CommentTargets.chooseTrackFromList(activity, tracks,
                            targetName == null ? "" : targetName, picked -> {
                                if (picked != null && dialog.isShowing()) {
                                    activeAlbum[0] = false;
                                    activeId[0] = picked.id;
                                    activeName[0] = picked.name;
                                    applyTargetSwitch.run();
                                }
                            });
                } else {
                    activeAlbum[0] = album;
                    activeId[0] = targetId;
                    activeName[0] = targetName == null ? "" : targetName;
                    applyTargetSwitch.run();
                }
                return;
            }
            if (!canSwitch[0] || altIdBox[0] <= 0L) {
                return;
            }
            boolean nextIsAlt = activeId[0] == targetId && activeAlbum[0] == album;
            activeAlbum[0] = nextIsAlt ? !album : album;
            activeId[0] = nextIsAlt ? altIdBox[0] : targetId;
            activeName[0] = nextIsAlt ? altNameBox[0]
                    : (targetName == null ? "" : targetName);
            applyTargetSwitch.run();
        });
        titleRow.addView(switchBtn, 1, swLp);
        // 单曲入口自动解析所属真实专辑，支持从贡献卡片直接切换单曲 ↔ 所属专辑评论
        if (!album && !canSwitch[0] && targetId > 0L) {
            final Http.CancelToken resolveToken = new Http.CancelToken();
            IO.execute(() -> {
                try {
                    MusicApiClient.SongDetail detail =
                            MusicApiClient.fetchSongDetail(activity, targetId, resolveToken);
                    if (detail != null && detail.albumId > 0L) {
                        activity.runOnUiThread(() -> {
                            if (dialog.isShowing() && !activity.isFinishing()) {
                                altIdBox[0] = detail.albumId;
                                altNameBox[0] = detail.albumName;
                                canSwitch[0] = true;
                                syncSwitch.run();
                            }
                        });
                    }
                } catch (Exception ignored) {
                    // 无法解析所属专辑时保持单曲视图
                }
            });
        }

        MaterialDivider divider = new MaterialDivider(activity);
        root.addView(divider);

        // 回复提示条（点击某条评论的「回复」后显示，与 COUI 评论抽屉行为一致）
        LinearLayout replyBanner = new LinearLayout(activity);
        replyBanner.setOrientation(LinearLayout.HORIZONTAL);
        replyBanner.setGravity(Gravity.CENTER_VERTICAL);
        replyBanner.setBackground(SheetChrome.rounded(replyBanner,
                com.google.android.material.R.attr.colorSurfaceContainerHighest, 10));
        replyBanner.setPadding(dp(activity, 10), dp(activity, 6), dp(activity, 10), dp(activity, 6));
        LinearLayout.LayoutParams replyBannerLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        replyBannerLp.topMargin = dp(activity, 8);
        replyBanner.setVisibility(View.GONE);
        TextView replyLabel = new TextView(activity);
        replyLabel.setTextAppearance(com.google.android.material.R.style
                .TextAppearance_Material3_LabelMedium);
        replyLabel.setTextColor(MaterialColors.getColor(replyLabel,
                androidx.appcompat.R.attr.colorPrimary));
        replyBanner.addView(replyLabel, new LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        TextView replyCancel = new TextView(activity);
        replyCancel.setText(R.string.comment_reply_cancel);
        replyCancel.setTextAppearance(com.google.android.material.R.style
                .TextAppearance_Material3_LabelMedium);
        replyCancel.setTextColor(MaterialColors.getColor(replyCancel,
                com.google.android.material.R.attr.colorOnSurfaceVariant));
        replyCancel.setPadding(dp(activity, 6), dp(activity, 2), dp(activity, 6), dp(activity, 2));
        replyCancel.setOnClickListener(v -> {
            state.replyTarget = null;
            if (state.onReplyChanged != null) {
                state.onReplyChanged.run();
            }
        });
        replyBanner.addView(replyCancel);
        root.addView(replyBanner, replyBannerLp);
        state.onReplyChanged = () -> {
            if (state.replyTarget == null) {
                replyBanner.setVisibility(View.GONE);
            } else {
                String nick = state.replyTarget.nickname.isEmpty()
                        ? activity.getString(R.string.unknown_creator) : state.replyTarget.nickname;
                replyLabel.setText(activity.getString(R.string.comment_replying_to, nick));
                replyBanner.setVisibility(View.VISIBLE);
            }
        };

        // ---------- 评论输入：与设置页「固定评论」联动 ----------
        LinearLayout compose = new LinearLayout(activity);
        compose.setOrientation(LinearLayout.HORIZONTAL);
        compose.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams composeLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        composeLp.topMargin = dp(activity, 8);
        root.addView(compose, composeLp);

        TextInputLayout til = new TextInputLayout(activity);
        til.setHint(activity.getString(R.string.comment_input_hint));
        til.setBoxBackgroundMode(TextInputLayout.BOX_BACKGROUND_OUTLINE);
        TextInputEditText input = new TextInputEditText(til.getContext());
        input.setMaxLines(3);
        input.setInputType(android.text.InputType.TYPE_CLASS_TEXT
                | android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        til.addView(input);
        compose.addView(til, new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        MaterialButton send = new MaterialButton(activity);
        send.setText(R.string.comment_send);
        LinearLayout.LayoutParams sendLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        sendLp.leftMargin = dp(activity, 8);
        compose.addView(send, sendLp);

        // 输入框原地内联渲染官方云端图片表情与高清小黄脸（零重复预览条）
        final CommentEmojiUi.InlineInputDecorator inlineEmoji =
                new CommentEmojiUi.InlineInputDecorator(input);
        inlineEmoji.updateCatalog(state.emojiCatalog);

        // 工具行：表情开关 + 填入固定评论
        LinearLayout toolsRow = new LinearLayout(activity);
        toolsRow.setOrientation(LinearLayout.HORIZONTAL);
        toolsRow.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams toolsLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        toolsLp.topMargin = dp(activity, 6);
        root.addView(toolsRow, toolsLp);

        final CommentEmojiUi.PickerController[] emojiPickerBox = new CommentEmojiUi.PickerController[1];
        CommentEmojiUi.PickerController emojiPicker = new CommentEmojiUi.PickerController(
                activity, input, () -> {
            if (!state.typing && !state.twoPane) {
                SheetChrome.fitScrollHeightReserving(activity, root, scroll, list, 0.90f, 72);
            }
        });
        emojiPickerBox[0] = emojiPicker;
        emojiPicker.updateGroups(state.emojiCatalog, state.emojiCatalog.isEmpty());
        toolsRow.addView(emojiPicker.toggleChip);

        // 设置页里已保存的固定评论直接预填，用户可改完再发；并附「填入固定评论」一键复位入口
        final String[] currentFixed = {WikiPrefs.fixedComment(activity, activeAlbum[0])};
        final TextView fillFixedBtn = new TextView(activity);
        fillFixedBtn.setText(R.string.comment_fill_fixed);
        fillFixedBtn.setTextAppearance(com.google.android.material.R.style.TextAppearance_Material3_LabelMedium);
        fillFixedBtn.setTextColor(MaterialColors.getColor(fillFixedBtn, androidx.appcompat.R.attr.colorPrimary));
        fillFixedBtn.setBackground(SheetChrome.rounded(fillFixedBtn,
                com.google.android.material.R.attr.colorSecondaryContainer, 8));
        fillFixedBtn.setPadding(dp(activity, 10), dp(activity, 4), dp(activity, 10), dp(activity, 4));
        LinearLayout.LayoutParams fillLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        fillLp.leftMargin = dp(activity, 8);
        fillFixedBtn.setOnClickListener(v -> {
            HapticsManager.tap(v);
            String tpl = currentFixed[0].trim();
            if (!tpl.isEmpty()) {
                input.setText(tpl);
                input.setSelection(tpl.length());
            }
        });
        toolsRow.addView(fillFixedBtn, fillLp);

        LinearLayout.LayoutParams pickerLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        pickerLp.topMargin = dp(activity, 8);
        root.addView(emojiPicker.panelView, pickerLp);

        Runnable syncInputState = () -> {
            CharSequence cur = input.getText();
            String rawText = cur == null ? "" : cur.toString();
            String trimmed = rawText.trim();
            int len = trimmed.length();
            boolean overLimit = len > MusicApiClient.MAX_COMMENT_LENGTH;
            CommentRateLimiter.Status st = CommentRateLimiter.status(activity);
            send.setEnabled(len > 0 && !overLimit && !st.blocked());
            String fixedTrimmed = currentFixed[0].trim();
            fillFixedBtn.setVisibility(!fixedTrimmed.isEmpty() && !trimmed.equals(fixedTrimmed)
                    ? View.VISIBLE : View.GONE);
            if (overLimit) {
                til.setError("超出评论字数上限（" + len + "/" + MusicApiClient.MAX_COMMENT_LENGTH + "）");
            } else {
                til.setError(null);
                if (st.blocked()) {
                    til.setHelperText(CommentRateLimiter.message(activity, st));
                } else if (len >= 100) {
                    til.setHelperText(len + "/" + MusicApiClient.MAX_COMMENT_LENGTH);
                } else {
                    til.setHelperText(fixedTrimmed.isEmpty()
                            ? activity.getString(R.string.comment_fixed_not_set)
                            : activity.getString(R.string.comment_fixed_ready));
                }
            }
        };
        if (!currentFixed[0].trim().isEmpty()) {
            input.setText(currentFixed[0]);
            input.setSelection(currentFixed[0].length());
        }
        onTargetSwitched[0] = () -> {
            String prevFixed = currentFixed[0].trim();
            String nextFixed = WikiPrefs.fixedComment(activity, activeAlbum[0]);
            currentFixed[0] = nextFixed;
            CharSequence cur = input.getText();
            String trimmed = cur == null ? "" : cur.toString().trim();
            if (trimmed.isEmpty() || trimmed.equals(prevFixed)) {
                input.setText(nextFixed);
                input.setSelection(nextFixed.length());
            }
            syncInputState.run();
        };

        input.addTextChangedListener(new android.text.TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {
                // 不需要
            }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
                // 不需要
            }

            @Override
            public void afterTextChanged(android.text.Editable s) {
                syncInputState.run();
            }
        });

        // ---------- 发布冷却：连续发送会被服务端限流，本地先做节流与倒计时 ----------
        final android.os.Handler cooldownHandler =
                new android.os.Handler(android.os.Looper.getMainLooper());
        final Runnable[] cooldownTick = new Runnable[1];
        cooldownTick[0] = new Runnable() {
            @Override
            public void run() {
                syncInputState.run();
                if (CommentRateLimiter.status(activity).blocked()) {
                    cooldownHandler.postDelayed(this, 1000L);
                }
            }
        };
        cooldownTick[0].run();

        // 发布评论与加载列表共用一个取消句柄：关掉抽屉即取消在途请求
        final Http.CancelToken sheetToken = new Http.CancelToken();
        state.token = sheetToken;
        send.setOnClickListener(v -> {
            HapticsManager.tap(v);
            CharSequence value = input.getText();
            final String content = value == null ? "" : value.toString().trim();
            if (content.isEmpty()) {
                Feedback.show(root, R.string.comment_empty_input);
                return;
            }
            if (content.length() > MusicApiClient.MAX_COMMENT_LENGTH) {
                Feedback.show(root, "评论字数不能超过 " + MusicApiClient.MAX_COMMENT_LENGTH + " 字");
                return;
            }
            if (!WikiPrefs.hasCookie(activity)) {
                Feedback.action(root, R.string.comment_need_login, R.string.comment_go_login,
                        () -> activity.startActivity(
                                new android.content.Intent(activity, LoginActivity.class)));
                return;
            }
            CommentRateLimiter.Status status = CommentRateLimiter.status(activity);
            if (status.blocked()) {
                Feedback.show(root, CommentRateLimiter.message(activity, status));
                return;
            }
            send.setEnabled(false);
            emojiPicker.hide();
            Feedback.show(root, R.string.comment_sending);
            final Http.CancelToken postToken = state.token;
            final String sendThread = activeThread[0];
            final boolean[] needLogin = {false};
            final MusicApiClient.Comment replyTarget = state.replyTarget;
            IO.execute(() -> {
                String failure = null;
                MusicApiClient.Comment posted = null;
                try {
                    if (replyTarget != null && replyTarget.commentId > 0L) {
                        posted = MusicApiClient.replyComment(activity, sendThread,
                                replyTarget.commentId, content, postToken);
                    } else {
                        posted = MusicApiClient.postComment(activity, sendThread, content, postToken);
                    }
                } catch (WikiException e) {
                    needLogin[0] = e.getKind() == WikiException.Kind.NO_CREDENTIAL;
                    failure = describe(activity, e);
                } catch (Exception e) {
                    failure = e.getMessage();
                }
                final String error = failure;
                final MusicApiClient.Comment newComment = posted;
                activity.runOnUiThread(() -> {
                    if (!dialog.isShowing()) {
                        return;
                    }
                    if (error == null) {
                        CommentRateLimiter.onSent(activity);
                        Feedback.dismiss();
                        Feedback.show(root, R.string.comment_sent);
                        input.setText("");
                        state.replyTarget = null;
                        if (state.onReplyChanged != null) {
                            state.onReplyChanged.run();
                        }
                        if (newComment != null) {
                            boolean exists = false;
                            if (newComment.commentId > 0L) {
                                for (MusicApiClient.Comment existing : state.items) {
                                    if (existing.commentId == newComment.commentId) {
                                        exists = true;
                                        break;
                                    }
                                }
                            }
                            if (!exists) {
                                state.items.add(0, newComment);
                                state.total = Math.max(state.total + 1, state.items.size());
                            }
                            render(activity, list, scroll, sendThread, dialog, state);
                            if (!state.twoPane && scroll.getParent() instanceof ViewGroup) {
                    SheetChrome.fitScrollHeightReserving(activity, (ViewGroup) scroll.getParent(),
                            scroll, list, 0.90f, 72);
                } else if (!state.twoPane) {
                    SheetChrome.fitScrollHeight(activity, scroll, list, 0.62f, 140);
                }
                            scroll.smoothScrollTo(0, 0);
                        } else {
                            loadPage(activity, list, scroll, sendThread, dialog, state, true);
                        }
                    } else {
                        if (error.contains("频繁")) {
                            CommentRateLimiter.onThrottled(activity);
                        }
                        if (needLogin[0]) {
                            // 登录态失效是唯一「用户自己能解决」的失败：给一个直达登录的按钮
                            Feedback.action(root, error, R.string.comment_go_login,
                                    () -> activity.startActivity(
                                            new android.content.Intent(activity, LoginActivity.class)));
                        } else {
                            Feedback.showLong(root, error);
                        }
                    }
                    cooldownTick[0].run();
                });
            });
        });

        int wDp = WindowLayoutMetrics.screenWidthDp(activity);
        int hDp = WindowLayoutMetrics.screenHeightDp(activity);
        boolean compactLand = WindowLayoutMetrics.isCompactLandscape(wDp, hDp);
        boolean twoPane = WindowLayoutMetrics.useTwoPaneSheet(wDp, hDp);
        state.twoPane = twoPane;
        if (twoPane) {
            View[] leftViews = {sortRow, scroll};
            View[] rightViews = {replyBanner, compose, toolsRow, emojiPicker.panelView};
            for (View lv : leftViews) {
                if (lv.getParent() instanceof ViewGroup) ((ViewGroup) lv.getParent()).removeView(lv);
            }
            if (divider.getParent() instanceof ViewGroup) ((ViewGroup) divider.getParent()).removeView(divider);
            for (View rv : rightViews) {
                if (rv.getParent() instanceof ViewGroup) ((ViewGroup) rv.getParent()).removeView(rv);
            }
            int paneH = dp(activity, WindowLayoutMetrics.twoPaneSheetContentHeightDp(hDp, 108, 24, compactLand, 480));

            LinearLayout twoPaneRow = new LinearLayout(activity);
            twoPaneRow.setOrientation(LinearLayout.HORIZONTAL);
            LinearLayout.LayoutParams rowLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, paneH);
            rowLp.topMargin = dp(activity, 6);

            LinearLayout leftCol = new LinearLayout(activity);
            leftCol.setOrientation(LinearLayout.VERTICAL);
            leftCol.setPadding(0, 0, dp(activity, 12), 0);
            leftCol.addView(sortRow, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            LinearLayout.LayoutParams leftScrollLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f);
            leftScrollLp.topMargin = dp(activity, 6);
            leftCol.addView(scroll, leftScrollLp);
            twoPaneRow.addView(leftCol, new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.MATCH_PARENT, 0.56f));

            View vDiv = new View(activity);
            vDiv.setBackgroundColor(MaterialColors.getColor(
                    vDiv, com.google.android.material.R.attr.colorOutlineVariant));
            twoPaneRow.addView(vDiv, new LinearLayout.LayoutParams(
                    Math.max(1, dp(activity, 1)), ViewGroup.LayoutParams.MATCH_PARENT));

            NestedScrollView rightScroll = new NestedScrollView(activity);
            rightScroll.setOverScrollMode(View.OVER_SCROLL_NEVER);
            LinearLayout rightCol = new LinearLayout(activity);
            rightCol.setOrientation(LinearLayout.VERTICAL);
            rightCol.setPadding(dp(activity, 12), 0, 0, dp(activity, 8));
            for (View rv : rightViews) {
                rightCol.addView(rv);
            }
            rightScroll.addView(rightCol, new android.widget.FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            twoPaneRow.addView(rightScroll, new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.MATCH_PARENT, 0.44f));

            root.addView(twoPaneRow, rowLp);
        }
        dialog.setContentView(root);
        CouiStyleHelper.applyBottomSheetChrome(dialog, root);
        BottomSheetBehavior<?> behavior = dialog.getBehavior();
        if (twoPane) {
            behavior.setMaxWidth(dp(activity, WindowLayoutMetrics.twoPaneSheetMaxWidthDp(wDp)));
        }
        behavior.setSkipCollapsed(true);
        behavior.setState(BottomSheetBehavior.STATE_EXPANDED);
        // 键盘弹出时让对话框窗口自己收缩（而不是靠 padding 把内容顶上去）：
        // 后者会在输入框与键盘之间留下整块空白
        if (dialog.getWindow() != null) {
            dialog.getWindow().setSoftInputMode(
                    android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        }
        androidx.core.view.ViewCompat.setOnApplyWindowInsetsListener(root, (v, insets) -> {
            int ime = insets.getInsets(
                    androidx.core.view.WindowInsetsCompat.Type.ime()).bottom;
            int nav = insets.getInsets(
                    androidx.core.view.WindowInsetsCompat.Type.navigationBars()).bottom;
            boolean typing = ime > 0;
            if (typing != state.typing) {
                state.typing = typing;
                if (typing) {
                    emojiPicker.hide();
                }
                // 单列竖屏打字期间收起评论列表；宽屏双栏始终保留左侧评论流边看边写
                if (!state.twoPane) {
                    scroll.setVisibility(typing ? View.GONE : View.VISIBLE);
                    divider.setVisibility(typing ? View.GONE : View.VISIBLE);
                    if (!typing) {
                        SheetChrome.fitScrollHeightReserving(activity, root, scroll, list, 0.90f, 72);
                    }
                }
            }
            v.setPadding(pad, v.getPaddingTop(), pad,
                    typing ? dp(activity, 8) : Math.max(pad, nav));
            return insets;
        });
        dialog.show();

        showLoading(activity, list);
        if (!state.twoPane) {
            SheetChrome.fitScrollHeightReserving(activity, root, scroll, list, 0.90f, 72);
        }
        dialog.setOnDismissListener(d -> {
            cooldownHandler.removeCallbacks(cooldownTick[0]);
            if (state.token != null) {
                state.token.cancel();
            }
        });
        loadPage(activity, list, scroll, activeThread[0], dialog, state, true);
        // 静默补齐/刷新完整云端评论表情字典（供表情面板分组与列表内联图标使用）
        IO.execute(() -> {
            java.util.Map<String, CommentEmojiRegistry.EmojiEntry> loaded =
                    CommentEmojiRegistry.loadCloudCatalog(activity, sheetToken);
            activity.runOnUiThread(() -> {
                if (!dialog.isShowing() || activity.isFinishing()) {
                    return;
                }
                if (!loaded.isEmpty()) {
                    state.emojiCatalog = loaded;
                }
                emojiPicker.updateGroups(state.emojiCatalog, false);
                inlineEmoji.updateCatalog(state.emojiCatalog);
                syncInputState.run();
                if (!state.items.isEmpty()) {
                    render(activity, list, scroll, activeThread[0], dialog, state);
                }
            });
        });
    }

    /**
     * 拉取一页评论并重绘。
     *
     * <p>{@code reset} 为 true 时从头加载（首次进入 / 发布后刷新），否则按已加载条数续接。
     * 失败且已有内容时只提示错误，不清掉列表，避免「点了加载更多反而全没了」。
     */
    private static void loadPage(Activity activity, LinearLayout list, NestedScrollView scroll,
                                 String threadId, BottomSheetDialog dialog,
                                 PageState state, boolean reset) {
        if (state.loading) {
            // 发布成功后触发的刷新不能丢：等当前请求结束再补一次
            if (reset) {
                state.pendingReset = true;
            }
            return;
        }
        state.loading = true;
        final int targetPageNo = reset ? 1 : state.pageNo + 1;
        final String reqCursor = reset ? "" : state.cursor;
        if (reset) {
            state.items.clear();
            state.total = 0;
            state.pageNo = 1;
            state.cursor = "";
            state.hasMore = false;
            showLoading(activity, list);
            if (!state.twoPane && scroll.getParent() instanceof ViewGroup) {
                SheetChrome.fitScrollHeightReserving(activity, (ViewGroup) scroll.getParent(),
                        scroll, list, 0.90f, 72);
            } else if (!state.twoPane) {
                SheetChrome.fitScrollHeight(activity, scroll, list, 0.62f, 72);
            }
        }
        final MusicApiClient.CommentSort targetSort = state.sort;
        IO.execute(() -> {
            MusicApiClient.CommentPage page = null;
            String error = null;
            try {
                page = MusicApiClient.fetchCommentsSorted(activity, threadId, targetSort,
                        targetPageNo, PAGE_SIZE, reqCursor, state.token);
            } catch (WikiException e) {
                error = describe(activity, e);
            } catch (Exception e) {
                error = e.getMessage();
            }
            final MusicApiClient.CommentPage result = page;
            final String failure = error;
            activity.runOnUiThread(() -> {
                state.loading = false;
                if (!dialog.isShowing()) {
                    return;
                }
                if (failure != null) {
                    // 刷新失败就放弃这次排队，避免失败后立刻重试形成循环
                    state.pendingReset = false;
                    if (state.items.isEmpty()) {
                        showError(activity, list, failure);
                    } else {
                        Feedback.showLong(list, failure);
                        if (!state.twoPane && scroll.getParent() instanceof ViewGroup) {
                    SheetChrome.fitScrollHeightReserving(activity, (ViewGroup) scroll.getParent(),
                            scroll, list, 0.90f, 72);
                } else if (!state.twoPane) {
                    SheetChrome.fitScrollHeight(activity, scroll, list, 0.62f, 140);
                }
                    }
                    return;
                }
                if (result != null) {
                    java.util.Set<Long> seen = new java.util.HashSet<>();
                    for (MusicApiClient.Comment existing : state.items) {
                        if (existing.commentId > 0L) {
                            seen.add(existing.commentId);
                        }
                    }
                    for (MusicApiClient.Comment incoming : result.items) {
                        if (incoming.commentId <= 0L || seen.add(incoming.commentId)) {
                            state.items.add(incoming);
                        }
                    }
                    state.pageNo = targetPageNo;
                    state.cursor = result.cursor;
                    state.total = Math.max(result.total, state.items.size());
                    // 后端偶尔会在最后一页仍返回 more=true，用条数兜底避免死循环
                    state.hasMore = result.hasMore
                            && !result.items.isEmpty()
                            && state.items.size() < state.total;
                }
                if (state.items.isEmpty()) {
                    showEmpty(activity, list);
                } else {
                    render(activity, list, scroll, threadId, dialog, state);
                }
                if (!state.twoPane && scroll.getParent() instanceof ViewGroup) {
                    SheetChrome.fitScrollHeightReserving(activity, (ViewGroup) scroll.getParent(),
                            scroll, list, 0.90f, 72);
                } else if (!state.twoPane) {
                    SheetChrome.fitScrollHeight(activity, scroll, list, 0.62f, 140);
                }
                // 发布评论期间用户点了发送：这里补一次从头刷新，才能看到刚发的评论
                if (state.pendingReset) {
                    state.pendingReset = false;
                    loadPage(activity, list, scroll, threadId, dialog, state, true);
                }
            });
        });
    }

    private static void showLoading(Context context, LinearLayout list) {
        list.removeAllViews();
        LinearLayout box = new LinearLayout(context);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setGravity(Gravity.CENTER_HORIZONTAL);
        box.setPadding(0, dp(context, 32), 0, dp(context, 32));
        box.addView(new ProgressBar(context));
        TextView text = new TextView(context);
        text.setText(R.string.comment_loading);
        text.setTextAppearance(com.google.android.material.R.style
                .TextAppearance_Material3_BodyMedium);
        text.setTextColor(MaterialColors.getColor(text,
                com.google.android.material.R.attr.colorOnSurfaceVariant));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(context, 12);
        box.addView(text, lp);
        list.addView(box);
    }

    private static void showEmpty(Context context, LinearLayout list) {
        list.removeAllViews();
        TextView text = new TextView(context);
        text.setText(R.string.comment_empty);
        text.setGravity(Gravity.CENTER);
        text.setPadding(0, dp(context, 40), 0, dp(context, 40));
        text.setTextAppearance(com.google.android.material.R.style
                .TextAppearance_Material3_BodyMedium);
        text.setTextColor(MaterialColors.getColor(text,
                com.google.android.material.R.attr.colorOnSurfaceVariant));
        list.addView(text);
    }

    private static void showError(Context context, LinearLayout list, String message) {
        list.removeAllViews();
        TextView text = new TextView(context);
        text.setText(message);
        text.setGravity(Gravity.CENTER);
        text.setPadding(0, dp(context, 32), 0, dp(context, 32));
        text.setTextAppearance(com.google.android.material.R.style
                .TextAppearance_Material3_BodyMedium);
        text.setTextColor(MaterialColors.getColor(text,
                com.google.android.material.R.attr.colorOnSurfaceVariant));
        list.addView(text);
    }

    /** 重绘已加载的评论：总数摘要 + 评论卡 + 底部「加载更多」。 */
    private static void render(Activity activity, LinearLayout list, NestedScrollView scroll,
                               String threadId, BottomSheetDialog dialog, PageState state) {
        list.removeAllViews();
        TextView summary = new TextView(activity);
        summary.setText(activity.getString(R.string.comment_total, state.total));
        summary.setTextAppearance(com.google.android.material.R.style
                .TextAppearance_Material3_LabelMedium);
        summary.setTextColor(MaterialColors.getColor(summary,
                com.google.android.material.R.attr.colorOnSurfaceVariant));
        summary.setPadding(0, 0, 0, dp(activity, 4));
        list.addView(summary);

        for (int i = 0; i < state.items.size(); i++) {
            MusicApiClient.Comment comment = state.items.get(i);
            LinearLayout block = new LinearLayout(activity);
            block.setOrientation(LinearLayout.VERTICAL);
            // 轻量圆角容器替掉分割线：条目之间靠间距与色块区分，不做厚重卡片。
            // 色阶必须比抽屉底色（colorSurfaceContainerLow）高两档，否则深色模式下完全看不出卡片
            block.setBackground(SheetChrome.rounded(block,
                    com.google.android.material.R.attr.colorSurfaceContainerHighest, 14));
            int padH = dp(activity, 12);
            block.setPadding(padH, dp(activity, 10), padH, dp(activity, 6));
            LinearLayout.LayoutParams blockLp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT);
            blockLp.bottomMargin = dp(activity, 8);
            block.setLayoutParams(blockLp);

            LinearLayout header = new LinearLayout(activity);
            header.setOrientation(LinearLayout.HORIZONTAL);
            header.setGravity(Gravity.CENTER_VERTICAL);
            int avatarSize = dp(activity, 26);
            com.google.android.material.imageview.ShapeableImageView avatar =
                    new com.google.android.material.imageview.ShapeableImageView(activity);
            LinearLayout.LayoutParams avatarLp = new LinearLayout.LayoutParams(avatarSize, avatarSize);
            avatarLp.rightMargin = dp(activity, 8);
            avatar.setLayoutParams(avatarLp);
            avatar.setScaleType(android.widget.ImageView.ScaleType.CENTER_CROP);
            avatar.setImageResource(R.drawable.ic_account_muted);
            avatar.setShapeAppearanceModel(new com.google.android.material.shape.ShapeAppearanceModel
                    .Builder().setAllCornerSizes(avatarSize / 2f).build());
            if (CoverLoader.canLoad(comment.avatarUrl)) {
                CoverLoader.get().load(avatar, comment.avatarUrl, avatarSize);
            }
            header.addView(avatar);

            if (comment.hot) {
                TextView hot = new TextView(activity);
                hot.setText(R.string.comment_hot_badge);
                hot.setTextAppearance(com.google.android.material.R.style
                        .TextAppearance_Material3_LabelSmall);
                hot.setTextColor(MaterialColors.getColor(hot,
                        androidx.appcompat.R.attr.colorPrimary));
                hot.setPadding(dp(activity, 5), dp(activity, 1), dp(activity, 5), dp(activity, 1));
                hot.setBackground(SheetChrome.rounded(hot,
                        com.google.android.material.R.attr.colorSurfaceContainerLow, 6));
                LinearLayout.LayoutParams hotLp = new LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.WRAP_CONTENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT);
                hotLp.rightMargin = dp(activity, 6);
                header.addView(hot, hotLp);
            }
            if (comment.isMine(SessionManager.userId(activity))) {
                TextView mine = new TextView(activity);
                mine.setText(R.string.comment_mine_badge);
                mine.setTextAppearance(com.google.android.material.R.style
                        .TextAppearance_Material3_LabelSmall);
                mine.setTextColor(MaterialColors.getColor(mine,
                        com.google.android.material.R.attr.colorOnSecondaryContainer));
                mine.setPadding(dp(activity, 5), dp(activity, 1), dp(activity, 5), dp(activity, 1));
                mine.setBackground(SheetChrome.rounded(mine,
                        com.google.android.material.R.attr.colorSecondaryContainer, 6));
                LinearLayout.LayoutParams mineLp = new LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.WRAP_CONTENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT);
                mineLp.rightMargin = dp(activity, 6);
                header.addView(mine, mineLp);
            }
            TextView name = new TextView(activity);
            name.setText(comment.nickname.isEmpty()
                    ? activity.getString(R.string.unknown_creator) : comment.nickname);
            name.setTextAppearance(com.google.android.material.R.style
                    .TextAppearance_Material3_LabelLarge);
            name.setTextColor(MaterialColors.getColor(name,
                    androidx.appcompat.R.attr.colorPrimary));
            header.addView(name, new LinearLayout.LayoutParams(
                    0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
            String ts = comment.timeStr;
            if (ts.isEmpty() && comment.time > 0L) {
                ts = new java.text.SimpleDateFormat("yyyy-MM-dd HH:mm", java.util.Locale.getDefault())
                        .format(new java.util.Date(comment.time));
            }
            String meta = ts;
            if (!comment.ipLocation.isEmpty()) {
                meta = meta.isEmpty() ? comment.ipLocation : meta + " · " + comment.ipLocation;
            }
            if (!meta.isEmpty()) {
                TextView timeView = new TextView(activity);
                timeView.setText(meta);
                timeView.setTextAppearance(com.google.android.material.R.style
                        .TextAppearance_Material3_LabelSmall);
                timeView.setTextColor(MaterialColors.getColor(timeView,
                        com.google.android.material.R.attr.colorOnSurfaceVariant));
                header.addView(timeView);
            }
            block.addView(header);

            if (!comment.replyToContent.isEmpty()) {
                TextView reply = new TextView(activity);
                String prefix = comment.replyToNickname.isEmpty()
                        ? "" : "@" + comment.replyToNickname + "：";
                reply.setTextAppearance(com.google.android.material.R.style
                        .TextAppearance_Material3_BodySmall);
                reply.setTextColor(MaterialColors.getColor(reply,
                        com.google.android.material.R.attr.colorOnSurfaceVariant));
                CommentEmojiUi.bindEmojiText(reply, prefix,
                        comment.replyToRichContent, comment.replyToContent, state.emojiCatalog);
                reply.setPadding(dp(activity, 8), dp(activity, 4), dp(activity, 8), dp(activity, 4));
                reply.setBackground(SheetChrome.rounded(reply,
                        com.google.android.material.R.attr.colorSurfaceContainerLow, 8));
                LinearLayout.LayoutParams replyLp = new LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT);
                replyLp.topMargin = dp(activity, 4);
                block.addView(reply, replyLp);
            }

            TextView content = new TextView(activity);
            content.setTextAppearance(com.google.android.material.R.style
                    .TextAppearance_Material3_BodyMedium);
            content.setTextColor(MaterialColors.getColor(content,
                    com.google.android.material.R.attr.colorOnSurface));
            content.setLineSpacing(0f, 1.15f);
            CommentEmojiUi.bindEmojiText(content, "",
                    comment.richContent, comment.content, state.emojiCatalog);
            LinearLayout.LayoutParams contentLp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT);
            contentLp.topMargin = dp(activity, 2);
            block.addView(content, contentLp);

            if (comment.commentId > 0L && comment.replyCount > 0) {
                block.addView(floorSection(activity, list, scroll, dialog, comment, threadId, state));
            }
            block.addView(likeRow(activity, list, scroll, dialog, comment, threadId, state));
            list.addView(block);
        }

        if (state.hasMore) {
            list.addView(loadMoreRow(activity, list, scroll, threadId, dialog, state));
        }
    }

    /**
     * 「加载更多」：整行 48dp 热区、主色文字，位于列表末尾。
     *
     * <p>点击后按钮自身换成「正在加载」并禁用，避免连续点击触发多页请求。
     */
    private static View loadMoreRow(Activity activity, LinearLayout list, NestedScrollView scroll,
                                    String threadId, BottomSheetDialog dialog, PageState state) {
        TextView more = new TextView(activity);
        more.setText(R.string.comment_load_more);
        more.setGravity(Gravity.CENTER);
        more.setTextAppearance(com.google.android.material.R.style
                .TextAppearance_Material3_LabelLarge);
        more.setTextColor(MaterialColors.getColor(more,
                androidx.appcompat.R.attr.colorPrimary));
        more.setMinHeight(dp(activity, 48));
        android.util.TypedValue ripple = new android.util.TypedValue();
        if (activity.getTheme().resolveAttribute(
                android.R.attr.selectableItemBackground, ripple, true)) {
            more.setBackgroundResource(ripple.resourceId);
        }
        more.setOnClickListener(v -> {
            HapticsManager.tap(v);
            more.setText(R.string.comment_loading_more);
            more.setEnabled(false);
            loadPage(activity, list, scroll, threadId, dialog, state, false);
        });
        return more;
    }

    /** 楼层回复折叠区（按需请求 /api/resource/comment/floor/get）。 */
    private static View floorSection(Activity activity, LinearLayout list, NestedScrollView scroll,
                                     BottomSheetDialog dialog, MusicApiClient.Comment comment,
                                     String threadId, PageState state) {
        LinearLayout wrap = new LinearLayout(activity);
        wrap.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams wrapLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        wrapLp.topMargin = dp(activity, 6);
        wrap.setLayoutParams(wrapLp);

        FloorCache cache = state.floors.get(comment.commentId);
        boolean expanded = cache != null && cache.expanded;

        TextView toggle = new TextView(activity);
        toggle.setText(expanded
                ? activity.getString(R.string.comment_floor_collapse)
                : activity.getString(R.string.comment_floor_expand, comment.replyCount));
        toggle.setTextAppearance(com.google.android.material.R.style.TextAppearance_Material3_LabelSmall);
        toggle.setTextColor(MaterialColors.getColor(toggle, androidx.appcompat.R.attr.colorPrimary));
        toggle.setBackground(SheetChrome.rounded(toggle,
                com.google.android.material.R.attr.colorSurfaceContainerLow, 8));
        toggle.setPadding(dp(activity, 8), dp(activity, 3), dp(activity, 8), dp(activity, 3));
        toggle.setOnClickListener(v -> {
            HapticsManager.tap(v);
            FloorCache fc = state.floors.get(comment.commentId);
            if (fc == null) {
                fc = new FloorCache();
                state.floors.put(comment.commentId, fc);
            }
            fc.expanded = !fc.expanded;
            render(activity, list, scroll, threadId, dialog, state);
            if (fc.expanded && !fc.loadedOnce) {
                loadFloorPage(activity, list, scroll, dialog, comment.commentId, threadId, state, false);
            }
        });
        wrap.addView(toggle, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT));

        if (expanded && cache != null) {
            LinearLayout box = new LinearLayout(activity);
            box.setOrientation(LinearLayout.VERTICAL);
            box.setBackground(SheetChrome.rounded(box,
                    com.google.android.material.R.attr.colorSurfaceContainerLow, 10));
            box.setPadding(dp(activity, 10), dp(activity, 6), dp(activity, 10), dp(activity, 6));
            LinearLayout.LayoutParams boxLp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            boxLp.topMargin = dp(activity, 6);
            if (cache.loading && cache.items.isEmpty()) {
                TextView loadingTv = new TextView(activity);
                loadingTv.setText(R.string.comment_floor_loading);
                loadingTv.setTextAppearance(com.google.android.material.R.style.TextAppearance_Material3_BodySmall);
                box.addView(loadingTv);
            } else if (cache.error != null && cache.items.isEmpty()) {
                TextView errTv = new TextView(activity);
                errTv.setText(cache.error);
                errTv.setTextAppearance(com.google.android.material.R.style.TextAppearance_Material3_BodySmall);
                errTv.setTextColor(MaterialColors.getColor(errTv, androidx.appcompat.R.attr.colorError));
                box.addView(errTv);
            } else if (cache.items.isEmpty()) {
                TextView emptyTv = new TextView(activity);
                emptyTv.setText(R.string.comment_floor_empty);
                emptyTv.setTextAppearance(com.google.android.material.R.style.TextAppearance_Material3_BodySmall);
                box.addView(emptyTv);
            } else {
                for (int i = 0; i < cache.items.size(); i++) {
                    MusicApiClient.Comment floor = cache.items.get(i);
                    TextView rowTv = new TextView(activity);
                    String nick = floor.nickname.isEmpty()
                            ? activity.getString(R.string.unknown_creator) : floor.nickname;
                    String prefix = floor.replyToNickname.isEmpty()
                            ? nick + "：" : nick + " 回复 @" + floor.replyToNickname + "：";
                    rowTv.setTextAppearance(com.google.android.material.R.style.TextAppearance_Material3_BodySmall);
                    rowTv.setTextColor(MaterialColors.getColor(rowTv,
                            com.google.android.material.R.attr.colorOnSurface));
                    CommentEmojiUi.bindEmojiText(rowTv, prefix,
                            floor.richContent, floor.content, state.emojiCatalog);
                    rowTv.setPadding(0, dp(activity, i > 0 ? 4 : 0), 0, dp(activity, 2));
                    rowTv.setOnClickListener(v -> {
                        HapticsManager.tap(v);
                        state.replyTarget = floor;
                        if (state.onReplyChanged != null) {
                            state.onReplyChanged.run();
                        }
                    });
                    box.addView(rowTv);
                }
                if (cache.hasMore) {
                    TextView moreTv = new TextView(activity);
                    moreTv.setText(cache.loading ? R.string.comment_loading_more : R.string.comment_floor_more);
                    moreTv.setTextAppearance(com.google.android.material.R.style.TextAppearance_Material3_LabelSmall);
                    moreTv.setTextColor(MaterialColors.getColor(moreTv, androidx.appcompat.R.attr.colorPrimary));
                    moreTv.setPadding(0, dp(activity, 4), 0, dp(activity, 2));
                    moreTv.setOnClickListener(v -> loadFloorPage(activity, list, scroll, dialog,
                            comment.commentId, threadId, state, true));
                    box.addView(moreTv);
                }
            }
            wrap.addView(box, boxLp);
        }
        return wrap;
    }

    private static void loadFloorPage(Activity activity, LinearLayout list, NestedScrollView scroll,
                                      BottomSheetDialog dialog, long parentId, String threadId,
                                      PageState state, boolean loadMore) {
        FloorCache fc = state.floors.get(parentId);
        if (fc == null) {
            fc = new FloorCache();
            state.floors.put(parentId, fc);
        }
        if (fc.loading) {
            return;
        }
        fc.loading = true;
        fc.error = null;
        final long reqTime = loadMore ? fc.nextTime : 0L;
        final FloorCache targetCache = fc;
        IO.execute(() -> {
            MusicApiClient.FloorCommentPage page = null;
            String err = null;
            try {
                page = MusicApiClient.fetchFloorComments(activity, threadId, parentId, 10,
                        reqTime, state.token);
            } catch (WikiException e) {
                err = describe(activity, e);
            } catch (Exception e) {
                err = e.getMessage();
            }
            final MusicApiClient.FloorCommentPage res = page;
            final String failure = err;
            activity.runOnUiThread(() -> {
                targetCache.loading = false;
                targetCache.loadedOnce = true;
                if (!dialog.isShowing()) {
                    return;
                }
                if (failure != null) {
                    targetCache.error = activity.getString(R.string.comment_floor_failed, failure);
                } else if (res != null) {
                    if (!loadMore) {
                        targetCache.items.clear();
                    }
                    java.util.Set<Long> seen = new java.util.HashSet<>();
                    for (MusicApiClient.Comment c : targetCache.items) {
                        if (c.commentId > 0L) {
                            seen.add(c.commentId);
                        }
                    }
                    for (MusicApiClient.Comment c : res.items) {
                        if (c.commentId <= 0L || seen.add(c.commentId)) {
                            targetCache.items.add(c);
                        }
                    }
                    targetCache.hasMore = res.hasMore && !res.items.isEmpty();
                    targetCache.nextTime = res.nextTime;
                }
                render(activity, list, scroll, threadId, dialog, state);
            });
        });
    }

    /**
     * 单条评论操作行：复制 / 回复 / 删除（本人） / 带弹性放大动效的点赞控件。
     */
    private static View likeRow(Activity activity, LinearLayout list, NestedScrollView scroll,
                                BottomSheetDialog dialog, MusicApiClient.Comment comment,
                                String threadId, PageState state) {
        LinearLayout row = new LinearLayout(activity);
        row.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams rowLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        rowLp.topMargin = dp(activity, 2);
        rowLp.bottomMargin = dp(activity, 2);
        row.setLayoutParams(rowLp);

        int pad = dp(activity, 6);
        row.setPadding(pad, dp(activity, 2), pad, dp(activity, 2));

        TextView copyBtn = new TextView(activity);
        copyBtn.setText(R.string.comment_copy);
        copyBtn.setTextAppearance(com.google.android.material.R.style.TextAppearance_Material3_LabelSmall);
        copyBtn.setTextColor(MaterialColors.getColor(copyBtn,
                com.google.android.material.R.attr.colorOnSurfaceVariant));
        copyBtn.setPadding(dp(activity, 6), dp(activity, 2), dp(activity, 8), dp(activity, 2));
        copyBtn.setOnClickListener(v -> {
            HapticsManager.tap(v);
            android.content.ClipboardManager cm = (android.content.ClipboardManager) activity
                    .getSystemService(Context.CLIPBOARD_SERVICE);
            if (cm != null) {
                cm.setPrimaryClip(android.content.ClipData.newPlainText("comment", comment.content));
                Feedback.show(list, R.string.comment_copied);
            }
        });
        row.addView(copyBtn);

        if (comment.commentId > 0L) {
            TextView replyBtn = new TextView(activity);
            replyBtn.setText(R.string.comment_reply);
            replyBtn.setTextAppearance(com.google.android.material.R.style
                    .TextAppearance_Material3_LabelSmall);
            replyBtn.setTextColor(MaterialColors.getColor(replyBtn,
                    com.google.android.material.R.attr.colorOnSurfaceVariant));
            replyBtn.setPadding(dp(activity, 6), dp(activity, 2), dp(activity, 8), dp(activity, 2));
            replyBtn.setOnClickListener(v -> {
                HapticsManager.tap(v);
                state.replyTarget = comment;
                if (state.onReplyChanged != null) {
                    state.onReplyChanged.run();
                }
            });
            row.addView(replyBtn);

            if (comment.isMine(SessionManager.userId(activity))) {
                TextView deleteBtn = new TextView(activity);
                deleteBtn.setText(R.string.comment_delete);
                deleteBtn.setTextAppearance(com.google.android.material.R.style
                        .TextAppearance_Material3_LabelSmall);
                deleteBtn.setTextColor(MaterialColors.getColor(deleteBtn,
                        androidx.appcompat.R.attr.colorError));
                deleteBtn.setPadding(dp(activity, 6), dp(activity, 2), dp(activity, 8), dp(activity, 2));
                deleteBtn.setOnClickListener(v -> {
                    HapticsManager.tap(v);
                    new com.google.android.material.dialog.MaterialAlertDialogBuilder(activity)
                            .setTitle(R.string.comment_delete_title)
                            .setMessage(R.string.comment_delete_confirm)
                            .setNegativeButton(R.string.action_cancel, null)
                            .setPositiveButton(R.string.comment_delete, (d, w) -> {
                                Feedback.show(list, R.string.comment_deleting);
                                IO.execute(() -> {
                                    String failure = null;
                                    try {
                                        MusicApiClient.deleteComment(activity, threadId,
                                                comment.commentId, new Http.CancelToken());
                                    } catch (WikiException e) {
                                        failure = describe(activity, e);
                                    } catch (Exception e) {
                                        failure = e.getMessage();
                                    }
                                    final String err = failure;
                                    activity.runOnUiThread(() -> {
                                        if (!dialog.isShowing()) {
                                            return;
                                        }
                                        if (err == null) {
                                            for (int idx = state.items.size() - 1; idx >= 0; idx--) {
                                                if (state.items.get(idx).commentId == comment.commentId) {
                                                    state.items.remove(idx);
                                                }
                                            }
                                            state.total = Math.max(state.items.size(), state.total - 1);
                                            Feedback.show(list, R.string.comment_deleted);
                                            if (state.items.isEmpty()) {
                                                showEmpty(activity, list);
                                            } else {
                                                render(activity, list, scroll, threadId, dialog, state);
                                            }
                                        } else {
                                            Feedback.showLong(list, activity.getString(
                                                    R.string.comment_delete_failed, err));
                                        }
                                    });
                                });
                            })
                            .show();
                });
                row.addView(deleteBtn);
            }
        }

        LinearLayout likeBox = new LinearLayout(activity);
        likeBox.setOrientation(LinearLayout.HORIZONTAL);
        likeBox.setGravity(Gravity.CENTER_VERTICAL);
        likeBox.setPadding(dp(activity, 4), dp(activity, 2), 0, dp(activity, 2));

        final android.widget.ImageView icon = new android.widget.ImageView(activity);
        icon.setImageResource(R.drawable.ic_thumb_up);
        int iconSize = dp(activity, 16);
        likeBox.addView(icon, new LinearLayout.LayoutParams(iconSize, iconSize));

        final TextView like = new TextView(activity);
        like.setTextAppearance(com.google.android.material.R.style
                .TextAppearance_Material3_LabelSmall);
        LinearLayout.LayoutParams likeLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        likeLp.leftMargin = dp(activity, 4);
        likeBox.addView(like, likeLp);
        row.addView(likeBox);

        final boolean[] liked = {comment.liked};
        final long[] count = {comment.likedCount};
        Runnable renderLike = () -> {
            if (count[0] > 0L) {
                like.setText(activity.getString(R.string.comment_likes, count[0]));
            } else {
                like.setText(liked[0] ? R.string.comment_liked : R.string.comment_like);
            }
            int color = MaterialColors.getColor(like, liked[0]
                    ? androidx.appcompat.R.attr.colorPrimary
                    : com.google.android.material.R.attr.colorOnSurfaceVariant);
            like.setTextColor(color);
            androidx.core.widget.ImageViewCompat.setImageTintList(icon,
                    android.content.res.ColorStateList.valueOf(color));
        };
        renderLike.run();

        likeBox.setOnClickListener(v -> {
            if (comment.commentId <= 0L || !likeBox.isEnabled()) {
                return;
            }
            final boolean target = !liked[0];
            likeBox.setEnabled(false);
            HapticsManager.tap(likeBox);
            final Http.CancelToken token = new Http.CancelToken();
            IO.execute(() -> {
                String failure = null;
                try {
                    MusicApiClient.likeComment(activity, threadId, comment.commentId,
                            target, token);
                } catch (WikiException e) {
                    failure = describe(activity, e);
                } catch (Exception e) {
                    failure = e.getMessage();
                }
                final String error = failure;
                activity.runOnUiThread(() -> {
                    likeBox.setEnabled(true);
                    if (error == null) {
                        liked[0] = target;
                        count[0] = Math.max(0L, count[0] + (target ? 1L : -1L));
                        renderLike.run();
                        if (target) {
                            icon.animate().cancel();
                            icon.setScaleX(0.8f);
                            icon.setScaleY(0.8f);
                            icon.animate().scaleX(1.32f).scaleY(1.32f).setDuration(110L)
                                    .withEndAction(() -> icon.animate().scaleX(1f).scaleY(1f)
                                            .setDuration(180L).start())
                                    .start();
                        }
                    } else {
                        Feedback.showLong(row, activity.getString(
                                R.string.comment_like_failed, error));
                    }
                });
            });
        });
        return row;
    }

    private static String describe(Context context, WikiException e) {
        if (e == null) {
            return context.getString(R.string.comment_error, "");
        }
        if (e.getKind() == WikiException.Kind.NO_CREDENTIAL) {
            // 服务端返回 301 / 250 时会带上具体原因，直接展示，别一律说成「未登录」
            String message = e.getMessage();
            return message == null || message.trim().isEmpty()
                    ? context.getString(R.string.comment_need_login) : message;
        }
        String message = e.getMessage();
        return context.getString(R.string.comment_error,
                message == null || message.trim().isEmpty()
                        ? context.getString(R.string.playlist_error) : message);
    }

    private static int dp(Context context, int value) {
        return Math.round(value * context.getResources().getDisplayMetrics().density);
    }
}
