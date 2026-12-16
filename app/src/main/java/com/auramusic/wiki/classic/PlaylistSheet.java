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

import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * 歌单选择抽屉（加载 / 空 / 失败重试 / 列表）。
 *
 * <p>「固定歌单」与「每次选择」两种模式共用这一个抽屉：固定模式在设置页选中后直接写入偏好，
 * 每次选择模式只把结果交给调用方执行一次收藏。
 */
final class PlaylistSheet {

    interface OnPick {
        void onPick(MusicApiClient.Playlist playlist);
    }

    /** 多选：一次把曲目加入一个或多个歌单。 */
    interface OnPickMulti {
        void onPick(List<MusicApiClient.Playlist> picked);
    }

    private static final ExecutorService IO = Executors.newSingleThreadExecutor(runnable -> {
        Thread thread = new Thread(runnable, "playlist-sheet");
        thread.setDaemon(true);
        return thread;
    });

    /** 后台并发检查各歌单是否已包含待加入单曲/曲目，对齐官方「已添加」状态。 */
    private static final ExecutorService CONTAINS_POOL = Executors.newFixedThreadPool(4, runnable -> {
        Thread thread = new Thread(runnable, "playlist-contains");
        thread.setDaemon(true);
        return thread;
    });

    private PlaylistSheet() {
    }

    static void show(Activity activity, CharSequence title, OnPick onPick) {
        if (activity == null || activity.isFinishing() || activity.isDestroyed()) {
            return;
        }
        if (AppearanceManager.isCoui(activity)) {
            CouiBusinessSheets.showPlaylistSingle(activity, title, onPick);
            return;
        }
        BottomSheetDialog dialog = new BottomSheetDialog(activity);

        LinearLayout root = new LinearLayout(activity);
        root.setOrientation(LinearLayout.VERTICAL);
        int pad = dp(activity, 16);
        root.setPadding(pad, dp(activity, 4), pad, dp(activity, 16));

        SheetChrome.addDragHandle(activity, root);

        TextView tvTitle = new TextView(activity);
        tvTitle.setText(title);
        tvTitle.setTextAppearance(com.google.android.material.R.style
                .TextAppearance_Material3_TitleMedium);
        tvTitle.setTextColor(MaterialColors.getColor(tvTitle,
                com.google.android.material.R.attr.colorOnSurface));
        root.addView(tvTitle);

        final java.util.List<MusicApiClient.Playlist> rawList = new java.util.ArrayList<>();
        final Runnable[] renderRef = new Runnable[1];
        LinearLayout sortRow = buildSortRow(activity, () -> {
            if (renderRef[0] != null) {
                renderRef[0].run();
            }
        });
        sortRow.setVisibility(View.GONE);
        root.addView(sortRow);

        NestedScrollView scroll = new NestedScrollView(activity);
        LinearLayout.LayoutParams scrollLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f);
        scrollLp.topMargin = dp(activity, 8);
        root.addView(scroll, scrollLp);

        LinearLayout list = new LinearLayout(activity);
        list.setOrientation(LinearLayout.VERTICAL);
        scroll.addView(list, new NestedScrollView.LayoutParams(
                NestedScrollView.LayoutParams.MATCH_PARENT,
                NestedScrollView.LayoutParams.WRAP_CONTENT));

        renderRef[0] = () -> {
            if (rawList.isEmpty()) {
                return;
            }
            boolean byRecent = WikiPrefs.playlistSortByRecent(activity);
            java.util.Map<Long, Long> usage = WikiPrefs.playlistRecentUsageMap(activity);
            List<MusicApiClient.Playlist> sorted = MusicApiClient.sortPlaylists(rawList, byRecent, usage);
            showList(activity, dialog, list, sorted, byRecent, usage, onPick);
        };

        dialog.setContentView(root);
        CouiStyleHelper.applyBottomSheetChrome(dialog, root);
        BottomSheetBehavior<?> behavior = dialog.getBehavior();
        behavior.setSkipCollapsed(true);
        behavior.setState(BottomSheetBehavior.STATE_EXPANDED);
        dialog.show();

        showLoading(activity, list);
        Http.CancelToken token = new Http.CancelToken();
        dialog.setOnDismissListener(d -> token.cancel());

        IO.execute(() -> {
            List<MusicApiClient.Playlist> playlists;
            String error = null;
            try {
                playlists = MusicApiClient.fetchPlaylists(activity,
                        SessionManager.userId(activity), token);
            } catch (WikiException e) {
                playlists = null;
                error = describe(activity, e);
            }
            final List<MusicApiClient.Playlist> result = playlists;
            final String failure = error;
            activity.runOnUiThread(() -> {
                if (dialog.isShowing()) {
                    if (failure != null) {
                        showError(activity, dialog, list, failure,
                                () -> show(activity, title, onPick));
                    } else if (result == null || result.isEmpty()) {
                        showEmpty(activity, list);
                    } else {
                        rawList.clear();
                        rawList.addAll(result);
                        sortRow.setVisibility(View.VISIBLE);
                        renderRef[0].run();
                    }
                    // 高度随列表内容变化，不写死百分比像素
                    SheetChrome.fitScrollHeight(activity, scroll, list, 0.55f, 120);
                }
            });
        });
    }

    // ------------------------------------------------------------------

    /**
     * 多选歌单抽屉：勾选一个或多个歌单后一次性加入。
     *
     * <p>加载 / 空 / 失败三态与单选版一致；底部固定「取消 / 加入所选（N）」，
     * 未勾选时按钮禁用，不会提交空选择。
     */
    static void showMulti(Activity activity, CharSequence title, List<Long> preselected,
                          OnPickMulti onPick) {
        showMulti(activity, title, preselected, false, onPick);
    }

    /**
     * 多选歌单抽屉（可允许空结果）。
     *
     * @param allowEmpty true 时「一个都不勾」也能确认——用于设置页管理固定歌单，
     *                   取消全部勾选即等于清空；「加入歌单」场景必须保持禁用
     */
    static void showMulti(Activity activity, CharSequence title, List<Long> preselected,
                          boolean allowEmpty, OnPickMulti onPick) {
        showMulti(activity, title, preselected, allowEmpty, null, onPick);
    }

    /**
     * 多选歌单抽屉（支持传入待添加的曲目 ID 列表以按官方逻辑展示「已添加 / 已含 X/N 首」状态）。
     */
    static void showMulti(Activity activity, CharSequence title, List<Long> preselected,
                          boolean allowEmpty, @Nullable List<Long> targetSongIds,
                          OnPickMulti onPick) {
        if (activity == null || activity.isFinishing() || activity.isDestroyed()) {
            return;
        }
        if (AppearanceManager.isCoui(activity)) {
            CouiBusinessSheets.showPlaylistMulti(activity, title, preselected, allowEmpty,
                    targetSongIds, onPick);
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

        TextView tvTitle = new TextView(activity);
        tvTitle.setText(title);
        tvTitle.setTextAppearance(com.google.android.material.R.style
                .TextAppearance_Material3_TitleMedium);
        tvTitle.setTextColor(MaterialColors.getColor(tvTitle,
                com.google.android.material.R.attr.colorOnSurface));
        titleRow.addView(tvTitle, new LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        TextView selectAll = new TextView(activity);
        selectAll.setText(R.string.playlist_select_all);
        selectAll.setTextAppearance(com.google.android.material.R.style
                .TextAppearance_Material3_LabelLarge);
        selectAll.setTextColor(MaterialColors.getColor(selectAll,
                androidx.appcompat.R.attr.colorPrimary));
        int textPad = dp(activity, 8);
        selectAll.setPadding(textPad, textPad, textPad, textPad);
        titleRow.addView(selectAll);

        final java.util.LinkedHashMap<Long, MusicApiClient.Playlist> selected =
                new java.util.LinkedHashMap<>();
        final java.util.Set<Long> preselectedIds = new java.util.HashSet<>();
        if (preselected != null) {
            preselectedIds.addAll(preselected);
        }
        final java.util.List<MusicApiClient.Playlist> rawAll = new java.util.ArrayList<>();
        final java.util.List<MusicApiClient.Playlist> all = new java.util.ArrayList<>();
        final java.util.List<com.google.android.material.checkbox.MaterialCheckBox> boxes =
                new java.util.ArrayList<>();
        final java.util.Map<Long, MusicApiClient.PlaylistContainState> containStates =
                new java.util.concurrent.ConcurrentHashMap<>();
        final boolean singleTargetTrack = targetSongIds != null && targetSongIds.size() == 1;
        final Runnable[] renderMultiRef = new Runnable[1];

        LinearLayout sortRow = buildSortRow(activity, () -> {
            if (renderMultiRef[0] != null) {
                renderMultiRef[0].run();
            }
        });
        sortRow.setVisibility(View.GONE);
        root.addView(sortRow);

        NestedScrollView scroll = new NestedScrollView(activity);
        LinearLayout.LayoutParams scrollLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f);
        scrollLp.topMargin = dp(activity, 8);
        root.addView(scroll, scrollLp);

        LinearLayout list = new LinearLayout(activity);
        list.setOrientation(LinearLayout.VERTICAL);
        scroll.addView(list, new NestedScrollView.LayoutParams(
                NestedScrollView.LayoutParams.MATCH_PARENT,
                NestedScrollView.LayoutParams.WRAP_CONTENT));

        LinearLayout bottom = new LinearLayout(activity);
        bottom.setOrientation(LinearLayout.HORIZONTAL);
        bottom.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams bottomLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        bottomLp.topMargin = dp(activity, 8);
        root.addView(bottom, bottomLp);

        TextView cancel = new TextView(activity);
        cancel.setText(R.string.action_cancel);
        cancel.setTextAppearance(com.google.android.material.R.style
                .TextAppearance_Material3_LabelLarge);
        cancel.setTextColor(MaterialColors.getColor(cancel,
                com.google.android.material.R.attr.colorOnSurfaceVariant));
        cancel.setPadding(textPad, textPad, textPad, textPad);
        cancel.setOnClickListener(v -> dialog.dismiss());
        bottom.addView(cancel);

        MaterialButton confirm = new MaterialButton(activity);
        confirm.setEnabled(false);
        confirm.setText(activity.getString(R.string.playlist_add_selected, 0));
        LinearLayout.LayoutParams confirmLp = new LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        confirmLp.leftMargin = dp(activity, 8);
        bottom.addView(confirm, confirmLp);

        Runnable refresh = () -> {
            confirm.setEnabled(allowEmpty || !selected.isEmpty());
            if (allowEmpty) {
                confirm.setText(activity.getString(
                        R.string.playlist_save_selected, selected.size()));
            } else {
                confirm.setText(activity.getString(
                        R.string.playlist_add_selected, selected.size()));
            }
        };
        renderMultiRef[0] = () -> {
            if (rawAll.isEmpty()) {
                return;
            }
            boolean byRecent = WikiPrefs.playlistSortByRecent(activity);
            java.util.Map<Long, Long> usage = WikiPrefs.playlistRecentUsageMap(activity);
            List<MusicApiClient.Playlist> sorted = MusicApiClient.sortPlaylists(rawAll, byRecent, usage);
            all.clear();
            all.addAll(sorted);
            boxes.clear();
            list.removeAllViews();
            for (MusicApiClient.Playlist playlist : sorted) {
                MusicApiClient.PlaylistContainState contain = containStates.get(playlist.id);
                boolean singleAlreadyIn = singleTargetTrack && contain != null && contain.isAllContained();
                com.google.android.material.checkbox.MaterialCheckBox box =
                        new com.google.android.material.checkbox.MaterialCheckBox(activity);
                if (singleAlreadyIn) {
                    selected.remove(playlist.id);
                    box.setChecked(false);
                    box.setEnabled(false);
                } else if (selected.containsKey(playlist.id)) {
                    box.setChecked(true);
                    selected.put(playlist.id, playlist);
                }
                list.addView(multiRow(activity, playlist, byRecent, usage, contain, singleAlreadyIn, box, () -> {
                    if (singleAlreadyIn) {
                        Feedback.show(root, R.string.playlist_already_contains_hint);
                        return;
                    }
                    if (box.isChecked()) {
                        selected.put(playlist.id, playlist);
                    } else {
                        selected.remove(playlist.id);
                    }
                    refresh.run();
                }));
                boxes.add(box);
            }
            refresh.run();
        };
        confirm.setOnClickListener(v -> {
            if (selected.isEmpty() && !allowEmpty) {
                return;
            }
            dialog.dismiss();
            onPick.onPick(new java.util.ArrayList<>(selected.values()));
        });
        selectAll.setOnClickListener(v -> {
            int eligibleCount = 0;
            for (MusicApiClient.Playlist p : all) {
                MusicApiClient.PlaylistContainState st = containStates.get(p.id);
                if (!(singleTargetTrack && st != null && st.isAllContained())) {
                    eligibleCount++;
                }
            }
            boolean selectEverything = selected.size() < eligibleCount;
            for (int i = 0; i < boxes.size(); i++) {
                com.google.android.material.checkbox.MaterialCheckBox box = boxes.get(i);
                MusicApiClient.Playlist playlist = all.get(i);
                MusicApiClient.PlaylistContainState st = containStates.get(playlist.id);
                boolean blocked = singleTargetTrack && st != null && st.isAllContained();
                if (blocked) {
                    box.setChecked(false);
                    selected.remove(playlist.id);
                    continue;
                }
                box.setChecked(selectEverything);
                if (selectEverything) {
                    selected.put(playlist.id, playlist);
                }
            }
            if (!selectEverything) {
                selected.clear();
            }
            refresh.run();
        });

        dialog.setContentView(root);
        CouiStyleHelper.applyBottomSheetChrome(dialog, root);
        BottomSheetBehavior<?> behavior = dialog.getBehavior();
        behavior.setSkipCollapsed(true);
        behavior.setState(BottomSheetBehavior.STATE_EXPANDED);
        dialog.show();

        showLoading(activity, list);
        Http.CancelToken token = new Http.CancelToken();
        dialog.setOnDismissListener(d -> token.cancel());

        IO.execute(() -> {
            List<MusicApiClient.Playlist> playlists;
            String error = null;
            try {
                playlists = MusicApiClient.fetchPlaylists(activity,
                        SessionManager.userId(activity), token);
            } catch (WikiException e) {
                playlists = null;
                error = describe(activity, e);
            }
            final List<MusicApiClient.Playlist> result = playlists;
            final String failure = error;
            activity.runOnUiThread(() -> {
                if (!dialog.isShowing()) {
                    return;
                }
                if (failure != null) {
                    showError(activity, dialog, list, failure,
                            () -> showMulti(activity, title, preselected, allowEmpty, onPick));
                    return;
                }
                if (result == null || result.isEmpty()) {
                    showEmpty(activity, list);
                    return;
                }
                rawAll.clear();
                rawAll.addAll(result);
                for (MusicApiClient.Playlist playlist : result) {
                    if (preselectedIds.contains(playlist.id)) {
                        selected.put(playlist.id, playlist);
                    }
                }
                sortRow.setVisibility(View.VISIBLE);
                renderMultiRef[0].run();
                SheetChrome.fitScrollHeight(activity, scroll, list, 0.55f, 120);
                // 按网易云官方逻辑：后台 4 并发渐进检查哪些歌单已添加目标曲目
                if (targetSongIds != null && !targetSongIds.isEmpty()) {
                    final Context appCtx = activity.getApplicationContext();
                    final List<MusicApiClient.Playlist> orderedCheck = MusicApiClient.sortPlaylists(
                            result,
                            WikiPrefs.playlistSortByRecent(activity),
                            WikiPrefs.playlistRecentUsageMap(activity));
                    final java.util.concurrent.atomic.AtomicInteger done =
                            new java.util.concurrent.atomic.AtomicInteger(0);
                    final int checkCap = Math.min(orderedCheck.size(), 40);
                    for (int i = 0; i < checkCap; i++) {
                        final MusicApiClient.Playlist targetPl = orderedCheck.get(i);
                        CONTAINS_POOL.execute(() -> {
                            if (token.isCancelled()) {
                                return;
                            }
                            try {
                                java.util.Set<Long> existingIds = MusicApiClient
                                        .fetchPlaylistTrackIdsCached(appCtx, targetPl, token);
                                if (token.isCancelled()) {
                                    return;
                                }
                                MusicApiClient.PlaylistContainState st = MusicApiClient
                                        .computePlaylistContainState(existingIds, targetSongIds);
                                containStates.put(targetPl.id, st);
                                int finished = done.incrementAndGet();
                                if (st.isAnyContained() || finished == checkCap || finished % 6 == 0) {
                                    activity.runOnUiThread(() -> {
                                        if (dialog.isShowing()) {
                                            renderMultiRef[0].run();
                                        }
                                    });
                                }
                            } catch (Exception ignored) {
                                done.incrementAndGet();
                            }
                        });
                    }
                }
            });
        });
    }

    /** 歌单排序切换栏（双 UI 一致性：默认排序 / 最近收藏）。 */
    private static LinearLayout buildSortRow(Context context, Runnable onChanged) {
        LinearLayout row = new LinearLayout(context);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(0, dp(context, 8), 0, dp(context, 2));

        TextView btnDefault = new TextView(context);
        TextView btnRecent = new TextView(context);
        btnDefault.setText(R.string.playlist_sort_default);
        btnRecent.setText(R.string.playlist_sort_recent);

        Runnable syncStyle = () -> {
            boolean byRecent = WikiPrefs.playlistSortByRecent(context);
            styleSortChip(btnDefault, !byRecent);
            styleSortChip(btnRecent, byRecent);
        };
        syncStyle.run();

        btnDefault.setOnClickListener(v -> {
            HapticsManager.tap(v);
            if (WikiPrefs.playlistSortByRecent(context)) {
                WikiPrefs.setPlaylistSortByRecent(context, false);
                syncStyle.run();
                onChanged.run();
            }
        });
        btnRecent.setOnClickListener(v -> {
            HapticsManager.tap(v);
            if (!WikiPrefs.playlistSortByRecent(context)) {
                WikiPrefs.setPlaylistSortByRecent(context, true);
                syncStyle.run();
                onChanged.run();
            }
        });

        row.addView(btnRecent);
        LinearLayout.LayoutParams secondLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        secondLp.leftMargin = dp(context, 8);
        row.addView(btnDefault, secondLp);
        return row;
    }

    private static void styleSortChip(TextView chip, boolean active) {
        Context context = chip.getContext();
        chip.setTextAppearance(com.google.android.material.R.style
                .TextAppearance_Material3_LabelMedium);
        int bg = active
                ? MaterialColors.getColor(chip, com.google.android.material.R.attr.colorSecondaryContainer)
                : MaterialColors.getColor(chip, com.google.android.material.R.attr.colorSurfaceContainerHighest);
        int fg = active
                ? MaterialColors.getColor(chip, com.google.android.material.R.attr.colorOnSecondaryContainer)
                : MaterialColors.getColor(chip, com.google.android.material.R.attr.colorOnSurfaceVariant);
        android.graphics.drawable.GradientDrawable gd = new android.graphics.drawable.GradientDrawable();
        gd.setCornerRadius(dp(context, 10));
        gd.setColor(bg);
        chip.setBackground(gd);
        chip.setTextColor(fg);
        chip.setPadding(dp(context, 10), dp(context, 5), dp(context, 10), dp(context, 5));
    }

    private static String playlistSubText(Context context, MusicApiClient.Playlist playlist,
                                          boolean byRecent, java.util.Map<Long, Long> usage) {
        StringBuilder sb = new StringBuilder(
                context.getString(R.string.playlist_track_count, playlist.trackCount));
        if (playlist.shared) {
            long currentUid = SessionManager.userId(context);
            sb.append(" · ");
            if (playlist.isCollaboratorShared(currentUid) && !playlist.creatorName.isEmpty()) {
                sb.append(context.getString(R.string.playlist_shared_by, playlist.creatorName));
            } else {
                sb.append(context.getString(R.string.playlist_shared_badge));
            }
        }
        if (byRecent) {
            long ts = playlist.recentActivityTime();
            Long local = usage == null ? null : usage.get(playlist.id);
            if (local != null && local > ts) {
                ts = local;
            }
            if (ts > 0L) {
                String formatted = new java.text.SimpleDateFormat("MM-dd HH:mm", java.util.Locale.getDefault())
                        .format(new java.util.Date(ts));
                sb.append(" · ").append(context.getString(R.string.playlist_recent_updated, formatted));
            }
        }
        return sb.toString();
    }

    /** 多选行：封面 + 标题/曲目数 + 官方「已添加」状态 + 勾选框，整行可点。 */
    private static View multiRow(Context context, MusicApiClient.Playlist playlist,
                                 boolean byRecent, java.util.Map<Long, Long> usage,
                                 @Nullable MusicApiClient.PlaylistContainState containState,
                                 boolean singleAlreadyIn,
                                 com.google.android.material.checkbox.MaterialCheckBox box,
                                 Runnable onToggle) {
        LinearLayout row = new LinearLayout(context);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        int v = dp(context, 8);
        int h = dp(context, 8);
        row.setPadding(h, v, h, v);
        row.setAlpha(singleAlreadyIn ? 0.64f : 1f);
        android.util.TypedValue ripple = new android.util.TypedValue();
        if (context.getTheme().resolveAttribute(
                android.R.attr.selectableItemBackground, ripple, true)) {
            row.setBackgroundResource(ripple.resourceId);
        }

        int size = dp(context, 40);
        com.google.android.material.imageview.ShapeableImageView cover =
                new com.google.android.material.imageview.ShapeableImageView(context);
        LinearLayout.LayoutParams coverLp = new LinearLayout.LayoutParams(size, size);
        cover.setLayoutParams(coverLp);
        cover.setScaleType(android.widget.ImageView.ScaleType.CENTER_CROP);
        cover.setImageResource(R.drawable.ic_library_music);
        cover.setShapeAppearanceModel(new com.google.android.material.shape.ShapeAppearanceModel
                .Builder().setAllCornerSizes(dp(context, 10)).build());
        if (CoverLoader.canLoad(playlist.coverUrl)) {
            CoverLoader.get().load(cover, playlist.coverUrl, size);
        } else {
            cover.setTag(null);
        }
        row.addView(cover);

        LinearLayout texts = new LinearLayout(context);
        texts.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams textsLp = new LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        textsLp.leftMargin = dp(context, 12);
        row.addView(texts, textsLp);

        TextView name = new TextView(context);
        name.setText(playlist.name);
        name.setTextAppearance(com.google.android.material.R.style
                .TextAppearance_Material3_BodyLarge);
        name.setTextColor(MaterialColors.getColor(name,
                com.google.android.material.R.attr.colorOnSurface));
        name.setMaxLines(2);
        name.setEllipsize(android.text.TextUtils.TruncateAt.END);
        texts.addView(name);

        String sub = playlistSubText(context, playlist, byRecent, usage);
        if (containState != null && containState.isAnyContained()) {
            String badge = containState.total == 1
                    ? context.getString(R.string.playlist_contains_single)
                    : (containState.isAllContained()
                    ? context.getString(R.string.playlist_contains_all)
                    : context.getString(R.string.playlist_contains_partial,
                    containState.matched, containState.total));
            sub = badge + " · " + sub;
        }
        TextView count = new TextView(context);
        count.setText(sub);
        count.setTextAppearance(com.google.android.material.R.style
                .TextAppearance_Material3_BodySmall);
        count.setTextColor(MaterialColors.getColor(count,
                containState != null && containState.isAnyContained()
                        ? androidx.appcompat.R.attr.colorPrimary
                        : com.google.android.material.R.attr.colorOnSurfaceVariant));
        texts.addView(count);

        box.setOnClickListener(null);
        row.addView(box);
        row.setOnClickListener(v2 -> {
            if (!singleAlreadyIn) {
                box.setChecked(!box.isChecked());
            }
            onToggle.run();
        });
        return row;
    }

    // ------------------------------------------------------------------

    private static void showLoading(Context context, LinearLayout list) {
        list.removeAllViews();
        LinearLayout box = new LinearLayout(context);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setGravity(Gravity.CENTER_HORIZONTAL);
        box.setPadding(0, dp(context, 32), 0, dp(context, 32));
        ProgressBar bar = new ProgressBar(context);
        box.addView(bar);
        TextView text = new TextView(context);
        text.setText(R.string.playlist_loading);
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
        text.setText(R.string.playlist_empty);
        text.setGravity(Gravity.CENTER);
        text.setPadding(0, dp(context, 40), 0, dp(context, 40));
        text.setTextAppearance(com.google.android.material.R.style
                .TextAppearance_Material3_BodyMedium);
        text.setTextColor(MaterialColors.getColor(text,
                com.google.android.material.R.attr.colorOnSurfaceVariant));
        list.addView(text);
    }

    private static void showError(Activity activity, BottomSheetDialog dialog, LinearLayout list,
                                  String message, Runnable retry) {
        list.removeAllViews();
        TextView text = new TextView(activity);
        text.setText(message);
        text.setGravity(Gravity.CENTER);
        text.setTextAppearance(com.google.android.material.R.style
                .TextAppearance_Material3_BodyMedium);
        text.setTextColor(MaterialColors.getColor(text,
                com.google.android.material.R.attr.colorOnSurfaceVariant));
        text.setPadding(0, dp(activity, 24), 0, dp(activity, 8));
        list.addView(text);

        MaterialButton button = new MaterialButton(activity);
        button.setText(R.string.action_retry);
        button.setOnClickListener(v -> {
            dialog.dismiss();
            retry.run();
        });
        list.addView(button, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT));
    }

    private static void showList(Activity activity, BottomSheetDialog dialog, LinearLayout list,
                                 List<MusicApiClient.Playlist> playlists,
                                 boolean byRecent, java.util.Map<Long, Long> usage, OnPick onPick) {
        list.removeAllViews();
        for (MusicApiClient.Playlist playlist : playlists) {
            Md3ListItemView row = new Md3ListItemView(activity);
            row.setTitle(playlist.name);
            row.setSupporting(playlistSubText(activity, playlist, byRecent, usage));
            row.setTrailingMode(Md3ListItemView.TRAILING_CHEVRON);
            row.setPadding(dp(activity, 8), 0, dp(activity, 8), 0);
            row.setOnClickListener(v -> {
                dialog.dismiss();
                onPick.onPick(playlist);
            });

            // 歌单封面：放在行首，加载失败时保留默认音乐图标
            com.google.android.material.imageview.ShapeableImageView cover =
                    new com.google.android.material.imageview.ShapeableImageView(activity);
            int size = dp(activity, 40);
            LinearLayout.LayoutParams coverLp = new LinearLayout.LayoutParams(size, size);
            coverLp.rightMargin = dp(activity, 12);
            cover.setLayoutParams(coverLp);
            cover.setScaleType(android.widget.ImageView.ScaleType.CENTER_CROP);
            cover.setImageResource(R.drawable.ic_library_music);
            cover.setShapeAppearanceModel(new com.google.android.material.shape.ShapeAppearanceModel
                    .Builder()
                    .setAllCornerSizes(dp(activity, 10))
                    .build());
            if (CoverLoader.canLoad(playlist.coverUrl)) {
                CoverLoader.get().load(cover, playlist.coverUrl, size);
            } else {
                cover.setTag(null);
            }
            row.addView(cover, 0);
            list.addView(row);
        }
    }

    @Nullable
    private static String describe(Context context, WikiException e) {
        if (e == null) {
            return context.getString(R.string.playlist_error);
        }
        if (e.getKind() == WikiException.Kind.NO_CREDENTIAL) {
            return context.getString(R.string.playlist_need_login);
        }
        String message = e.getMessage();
        return context.getString(R.string.playlist_error_detail,
                message == null || message.trim().isEmpty()
                        ? context.getString(R.string.playlist_error) : message);
    }

    private static int dp(Context context, int value) {
        return Math.round(value * context.getResources().getDisplayMetrics().density);
    }
}
