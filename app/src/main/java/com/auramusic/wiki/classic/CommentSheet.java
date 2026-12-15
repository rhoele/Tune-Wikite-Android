package com.auramusic.wiki.classic;

import android.app.Activity;
import android.content.Context;
import android.view.Gravity;
import android.view.View;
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
        boolean hasMore;
        boolean loading;
        /** 内容刷新正在排队：发布评论时若上一页还没回来，等它结束后补一次从头加载。 */
        boolean pendingReset;
        /** 整个抽屉共用的取消句柄（列表刷新、加载更多、发布评论都用它）。 */
        Http.CancelToken token;
        /** 输入法是否正在显示：显示时收起评论列表，避免输入框与键盘之间留一大段空白。 */
        boolean typing;
        /** 当前正在回复的目标评论（null 表示发表普通评论）。 */
        @Nullable
        MusicApiClient.Comment replyTarget;
        @Nullable
        Runnable onReplyChanged;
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
        if (activity == null || activity.isFinishing() || activity.isDestroyed()) {
            return;
        }
        if (targetId <= 0L) {
            Feedback.show(activity.findViewById(android.R.id.content),
                    R.string.comment_target_missing);
            return;
        }
        if (!WikiPrefs.hasCookie(activity)) {
            Feedback.show(activity.findViewById(android.R.id.content),
                    R.string.comment_need_login);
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

        NestedScrollView scroll = new NestedScrollView(activity);
        LinearLayout.LayoutParams scrollLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f);
        scrollLp.topMargin = dp(activity, 8);
        root.addView(scroll, scrollLp);

        LinearLayout list = new LinearLayout(activity);
        list.setOrientation(LinearLayout.VERTICAL);
        scroll.addView(list);

        final PageState state = new PageState();

        final TextView switchBtn = new TextView(activity);
        Runnable syncSwitch = () -> {
            switchBtn.setText(activeAlbum[0]
                    ? R.string.comment_title_song : R.string.comment_title_album);
            switchBtn.setVisibility(canSwitch[0] ? View.VISIBLE : View.GONE);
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
        switchBtn.setOnClickListener(v -> {
            if (!canSwitch[0] || altIdBox[0] <= 0L) {
                return;
            }
            HapticsManager.tap(v);
            boolean nextIsAlt = activeId[0] == targetId && activeAlbum[0] == album;
            activeAlbum[0] = nextIsAlt ? !album : album;
            activeId[0] = nextIsAlt ? altIdBox[0] : targetId;
            activeName[0] = nextIsAlt ? altNameBox[0]
                    : (targetName == null ? "" : targetName);
            activeThread[0] = activeAlbum[0]
                    ? MusicApiClient.albumThreadId(activeId[0])
                    : MusicApiClient.songThreadId(activeId[0]);
            state.replyTarget = null;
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

        // 设置页里已保存的固定评论直接预填，用户可改完再发；切换单曲↔专辑时同步刷新固定文案（对齐 COUI）
        final String[] currentFixed = {WikiPrefs.fixedComment(activity, activeAlbum[0])};
        Runnable syncInputState = () -> {
            CharSequence cur = input.getText();
            String trimmed = cur == null ? "" : cur.toString().trim();
            int len = trimmed.length();
            boolean overLimit = len > MusicApiClient.MAX_COMMENT_LENGTH;
            CommentRateLimiter.Status st = CommentRateLimiter.status(activity);
            send.setEnabled(len > 0 && !overLimit && !st.blocked());
            if (overLimit) {
                til.setError("超出评论字数上限（" + len + "/" + MusicApiClient.MAX_COMMENT_LENGTH + "）");
            } else {
                til.setError(null);
                if (st.blocked()) {
                    til.setHelperText(CommentRateLimiter.message(activity, st));
                } else if (len >= 100) {
                    til.setHelperText(len + "/" + MusicApiClient.MAX_COMMENT_LENGTH);
                } else {
                    til.setHelperText(currentFixed[0].trim().isEmpty()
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
                Feedback.show(root, R.string.comment_need_login);
                return;
            }
            CommentRateLimiter.Status status = CommentRateLimiter.status(activity);
            if (status.blocked()) {
                Feedback.show(root, CommentRateLimiter.message(activity, status));
                return;
            }
            send.setEnabled(false);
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
                            SheetChrome.fitScrollHeight(activity, scroll, list, 0.62f, 140);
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

        dialog.setContentView(root);
        CouiStyleHelper.applyBottomSheetChrome(dialog, root);
        BottomSheetBehavior<?> behavior = dialog.getBehavior();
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
                // 打字期间收起评论列表，把空间留给输入；收起键盘后恢复列表
                scroll.setVisibility(typing ? View.GONE : View.VISIBLE);
                divider.setVisibility(typing ? View.GONE : View.VISIBLE);
                if (!typing) {
                    SheetChrome.fitScrollHeight(activity, scroll, list, 0.62f, 140);
                }
            }
            v.setPadding(pad, v.getPaddingTop(), pad,
                    typing ? dp(activity, 8) : Math.max(pad, nav));
            return insets;
        });
        dialog.show();

        showLoading(activity, list);
        SheetChrome.fitScrollHeight(activity, scroll, list, 0.62f, 140);
        dialog.setOnDismissListener(d -> {
            cooldownHandler.removeCallbacks(cooldownTick[0]);
            if (state.token != null) {
                state.token.cancel();
            }
        });
        loadPage(activity, list, scroll, activeThread[0], dialog, state, true);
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
        if (reset) {
            state.items.clear();
            state.total = 0;
            state.hasMore = false;
            showLoading(activity, list);
            SheetChrome.fitScrollHeight(activity, scroll, list, 0.62f, 140);
        }
        final int offset = reset ? 0 : state.items.size();
        IO.execute(() -> {
            MusicApiClient.CommentPage page = null;
            String error = null;
            try {
                page = MusicApiClient.fetchComments(activity, threadId, offset, PAGE_SIZE,
                        state.token);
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
                        SheetChrome.fitScrollHeight(activity, scroll, list, 0.62f, 140);
                    }
                    return;
                }
                if (result != null) {
                    state.items.addAll(result.items);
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
                SheetChrome.fitScrollHeight(activity, scroll, list, 0.62f, 140);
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
                reply.setText(prefix + comment.replyToContent);
                reply.setTextAppearance(com.google.android.material.R.style
                        .TextAppearance_Material3_BodySmall);
                reply.setTextColor(MaterialColors.getColor(reply,
                        com.google.android.material.R.attr.colorOnSurfaceVariant));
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
            content.setText(comment.content);
            content.setTextAppearance(com.google.android.material.R.style
                    .TextAppearance_Material3_BodyMedium);
            content.setTextColor(MaterialColors.getColor(content,
                    com.google.android.material.R.attr.colorOnSurface));
            content.setLineSpacing(0f, 1.15f);
            LinearLayout.LayoutParams contentLp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT);
            contentLp.topMargin = dp(activity, 2);
            block.addView(content, contentLp);

            block.addView(likeRow(activity, comment, threadId, state));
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

    /**
     * 单条评论的点赞控件。
     *
     * <p>点赞状态与数量来自评论接口（{@code liked} / {@code likedCount}）；
     * 点击后调用真实点赞 / 取消点赞接口，成功才更新本地计数，失败原样保留。
     */
    private static View likeRow(Activity activity, MusicApiClient.Comment comment,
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

        if (comment.commentId > 0L) {
            TextView replyBtn = new TextView(activity);
            replyBtn.setText(R.string.comment_reply);
            replyBtn.setTextAppearance(com.google.android.material.R.style
                    .TextAppearance_Material3_LabelSmall);
            replyBtn.setTextColor(MaterialColors.getColor(replyBtn,
                    com.google.android.material.R.attr.colorOnSurfaceVariant));
            replyBtn.setPadding(dp(activity, 6), dp(activity, 2), dp(activity, 10), dp(activity, 2));
            replyBtn.setOnClickListener(v -> {
                HapticsManager.tap(v);
                state.replyTarget = comment;
                if (state.onReplyChanged != null) {
                    state.onReplyChanged.run();
                }
            });
            row.addView(replyBtn);
        }

        final android.widget.ImageView icon = new android.widget.ImageView(activity);
        icon.setImageResource(R.drawable.ic_thumb_up);
        int iconSize = dp(activity, 16);
        row.addView(icon, new LinearLayout.LayoutParams(iconSize, iconSize));

        final TextView like = new TextView(activity);
        like.setTextAppearance(com.google.android.material.R.style
                .TextAppearance_Material3_LabelSmall);
        LinearLayout.LayoutParams likeLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        likeLp.leftMargin = dp(activity, 4);
        row.addView(like, likeLp);

        final boolean[] liked = {comment.liked};
        final long[] count = {comment.likedCount};
        Runnable render = () -> {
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
        render.run();

        row.setOnClickListener(v -> {
            if (comment.commentId <= 0L || !row.isEnabled()) {
                return;
            }
            final boolean target = !liked[0];
            row.setEnabled(false);
            HapticsManager.tap(row);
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
                    row.setEnabled(true);
                    if (error == null) {
                        liked[0] = target;
                        count[0] = Math.max(0L, count[0] + (target ? 1L : -1L));
                        render.run();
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
