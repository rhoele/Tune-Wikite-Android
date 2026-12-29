package com.auramusic.wiki.classic;

import android.app.Activity;
import android.content.Context;
import android.content.DialogInterface;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;

import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.core.widget.NestedScrollView;

import com.google.android.material.bottomsheet.BottomSheetBehavior;
import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.color.MaterialColors;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.materialswitch.MaterialSwitch;
import com.google.android.material.textfield.TextInputEditText;
import com.google.android.material.textfield.TextInputLayout;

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
        tvTitle.setMaxLines(2);
        tvTitle.setEllipsize(android.text.TextUtils.TruncateAt.END);
        titleRow.addView(tvTitle, new LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        final java.util.List<MusicApiClient.Playlist> rawList = new java.util.ArrayList<>();
        final java.util.List<Long> createdPinOrder = new java.util.ArrayList<>();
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

        MaterialButton btnCreate = buildCreateActionButton(activity, root,
                () -> showCreatePlaylistDialog(activity, dialog, root, created -> {
                    prependCreatedPlaylist(rawList, createdPinOrder, created);
                    sortRow.setVisibility(View.VISIBLE);
                    if (renderRef[0] != null) {
                        renderRef[0].run();
                    }
                    SheetChrome.fitScrollHeightReserving(activity, root, scroll, list,
                            WindowLayoutMetrics.useTwoPaneSheet(
                                    WindowLayoutMetrics.screenWidthDp(activity),
                                    WindowLayoutMetrics.screenHeightDp(activity)) ? 0.86f : 0.72f,
                            0);
                    scroll.post(() -> scroll.scrollTo(0, 0));
                    Feedback.show(root, activity.getString(
                            R.string.m2_create_playlist_created, created.name));
                }));
        titleRow.addView(btnCreate);

        renderRef[0] = () -> {
            if (rawList.isEmpty()) {
                return;
            }
            boolean byRecent = WikiPrefs.playlistSortByRecent(activity);
            java.util.Map<Long, Long> usage = WikiPrefs.playlistRecentUsageMap(activity);
            List<MusicApiClient.Playlist> sorted = sortWithPinned(
                    rawList, byRecent, usage, createdPinOrder);
            showList(activity, dialog, list, sorted, byRecent, usage, onPick);
        };

        dialog.setContentView(root);
        CouiStyleHelper.applyBottomSheetChrome(dialog, root);
        SheetChrome.applyBottomInset(root, 16);
        BottomSheetBehavior<?> behavior = dialog.getBehavior();
        behavior.setSkipCollapsed(true);
        behavior.setState(BottomSheetBehavior.STATE_EXPANDED);
        dialog.show();

        showLoading(activity, list);
        SheetChrome.fitScrollHeightReserving(activity, root, scroll, list, WindowLayoutMetrics.useTwoPaneSheet(WindowLayoutMetrics.screenWidthDp(activity), WindowLayoutMetrics.screenHeightDp(activity)) ? 0.86f : 0.72f, 72);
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
                        if (rawList.isEmpty()) {
                            showError(activity, dialog, list, failure,
                                    () -> show(activity, title, onPick));
                        }
                    } else if (result == null || result.isEmpty()) {
                        if (rawList.isEmpty()) {
                            showEmpty(activity, list);
                        }
                    } else {
                        mergeFetchedPlaylists(rawList, createdPinOrder, result);
                        sortRow.setVisibility(View.VISIBLE);
                        renderRef[0].run();
                    }
                    // 高度随列表内容变化，不写死百分比像素
                    SheetChrome.fitScrollHeightReserving(activity, root, scroll, list, WindowLayoutMetrics.useTwoPaneSheet(WindowLayoutMetrics.screenWidthDp(activity), WindowLayoutMetrics.screenHeightDp(activity)) ? 0.86f : 0.72f, 0);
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
        tvTitle.setMaxLines(2);
        tvTitle.setEllipsize(android.text.TextUtils.TruncateAt.END);
        titleRow.addView(tvTitle, new LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        final java.util.LinkedHashMap<Long, MusicApiClient.Playlist> selected =
                new java.util.LinkedHashMap<>();
        final java.util.Set<Long> preselectedIds = new java.util.HashSet<>();
        if (preselected != null) {
            preselectedIds.addAll(preselected);
        }
        final java.util.List<MusicApiClient.Playlist> rawAll = new java.util.ArrayList<>();
        final java.util.List<Long> createdPinOrder = new java.util.ArrayList<>();
        final java.util.List<MusicApiClient.Playlist> all = new java.util.ArrayList<>();
        final java.util.Map<Long, MultiRowHolder> rowHolders = new java.util.LinkedHashMap<>();
        final java.util.Map<Long, MusicApiClient.PlaylistContainState> containStates =
                new java.util.concurrent.ConcurrentHashMap<>();
        final boolean singleTargetTrack = targetSongIds != null && targetSongIds.size() == 1;
        final Runnable[] renderMultiRef = new Runnable[1];
        final Runnable[] refreshRef = new Runnable[1];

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

        MaterialButton btnCreate = buildCreateActionButton(activity, root,
                () -> showCreatePlaylistDialog(activity, dialog, root, created -> {
                    prependCreatedPlaylist(rawAll, createdPinOrder, created);
                    selected.put(created.id, created);
                    sortRow.setVisibility(View.VISIBLE);
                    if (renderMultiRef[0] != null) {
                        renderMultiRef[0].run();
                    }
                    if (refreshRef[0] != null) {
                        refreshRef[0].run();
                    }
                    SheetChrome.fitScrollHeightReserving(activity, root, scroll, list,
                            WindowLayoutMetrics.useTwoPaneSheet(
                                    WindowLayoutMetrics.screenWidthDp(activity),
                                    WindowLayoutMetrics.screenHeightDp(activity)) ? 0.86f : 0.72f,
                            0);
                    scroll.post(() -> scroll.scrollTo(0, 0));
                    Feedback.show(root, activity.getString(
                            R.string.m2_create_playlist_created, created.name));
                }));
        LinearLayout.LayoutParams createLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        createLp.setMarginEnd(dp(activity, 4));
        titleRow.addView(btnCreate, createLp);

        TextView selectAll = new TextView(activity);
        selectAll.setText(R.string.playlist_select_all);
        selectAll.setTextAppearance(com.google.android.material.R.style
                .TextAppearance_Material3_LabelLarge);
        selectAll.setTextColor(MaterialColors.getColor(selectAll,
                androidx.appcompat.R.attr.colorPrimary));
        int textPad = dp(activity, 8);
        selectAll.setPadding(textPad, textPad, textPad, textPad);
        titleRow.addView(selectAll);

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
        refreshRef[0] = refresh;
        renderMultiRef[0] = () -> {
            if (rawAll.isEmpty()) {
                return;
            }
            boolean byRecent = WikiPrefs.playlistSortByRecent(activity);
            java.util.Map<Long, Long> usage = WikiPrefs.playlistRecentUsageMap(activity);
            List<MusicApiClient.Playlist> sorted = sortWithPinned(
                    rawAll, byRecent, usage, createdPinOrder);
            all.clear();
            all.addAll(sorted);
            rowHolders.clear();
            list.removeAllViews();
            for (MusicApiClient.Playlist playlist : sorted) {
                MusicApiClient.PlaylistContainState contain = containStates.get(playlist.id);
                boolean singleAlreadyIn = isSingleAlreadyIn(singleTargetTrack, contain);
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
                MultiRowHolder holder = multiRow(activity, playlist, byRecent, usage, contain,
                        singleAlreadyIn, box, () -> {
                    boolean blocked = isSingleAlreadyIn(singleTargetTrack,
                            containStates.get(playlist.id));
                    if (blocked) {
                        selected.remove(playlist.id);
                        box.setChecked(false);
                        box.setEnabled(false);
                        Feedback.show(root, R.string.playlist_already_contains_hint);
                        refresh.run();
                        return;
                    }
                    boolean nowChecked = toggleSelection(selected, playlist, false);
                    box.setChecked(nowChecked);
                    refresh.run();
                });
                rowHolders.put(playlist.id, holder);
            }
            boolean multiGrid = WindowLayoutMetrics.useTwoPaneSheet(
                    WindowLayoutMetrics.screenWidthDp(activity),
                    WindowLayoutMetrics.screenHeightDp(activity));
            if (multiGrid) {
                dialog.getBehavior().setMaxWidth(dp(activity,
                        WindowLayoutMetrics.twoPaneSheetMaxWidthDp(WindowLayoutMetrics.screenWidthDp(activity))));
                java.util.List<MultiRowHolder> ordered = new java.util.ArrayList<>(rowHolders.values());
                for (int i = 0; i < ordered.size(); i += 2) {
                    LinearLayout pair = new LinearLayout(activity);
                    pair.setOrientation(LinearLayout.HORIZONTAL);
                    pair.addView(ordered.get(i).row, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
                    if (i + 1 < ordered.size()) {
                        LinearLayout.LayoutParams rLp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
                        rLp.setMarginStart(dp(activity, 8));
                        pair.addView(ordered.get(i + 1).row, rLp);
                    } else {
                        pair.addView(new View(activity), new LinearLayout.LayoutParams(0, 1, 1f));
                    }
                    list.addView(pair);
                }
            } else {
                for (MultiRowHolder h : rowHolders.values()) {
                    list.addView(h.row);
                }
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
                if (!isSingleAlreadyIn(singleTargetTrack, containStates.get(p.id))) {
                    eligibleCount++;
                }
            }
            boolean selectEverything = selected.size() < eligibleCount;
            if (!selectEverything) {
                selected.clear();
            }
            for (MusicApiClient.Playlist playlist : all) {
                MultiRowHolder holder = rowHolders.get(playlist.id);
                boolean blocked = isSingleAlreadyIn(singleTargetTrack, containStates.get(playlist.id));
                if (blocked) {
                    selected.remove(playlist.id);
                    if (holder != null) {
                        holder.box.setChecked(false);
                        holder.box.setEnabled(false);
                    }
                    continue;
                }
                if (selectEverything) {
                    selected.put(playlist.id, playlist);
                }
                if (holder != null) {
                    holder.box.setChecked(selectEverything);
                }
            }
            refresh.run();
        });

        dialog.setContentView(root);
        CouiStyleHelper.applyBottomSheetChrome(dialog, root);
        SheetChrome.applyBottomInset(root, 16);
        BottomSheetBehavior<?> behavior = dialog.getBehavior();
        behavior.setSkipCollapsed(true);
        behavior.setState(BottomSheetBehavior.STATE_EXPANDED);
        dialog.show();

        showLoading(activity, list);
        SheetChrome.fitScrollHeightReserving(activity, root, scroll, list, WindowLayoutMetrics.useTwoPaneSheet(WindowLayoutMetrics.screenWidthDp(activity), WindowLayoutMetrics.screenHeightDp(activity)) ? 0.86f : 0.72f, 72);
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
                    if (rawAll.isEmpty()) {
                        showError(activity, dialog, list, failure,
                                () -> showMulti(activity, title, preselected, allowEmpty,
                                        targetSongIds, onPick));
                        SheetChrome.fitScrollHeightReserving(activity, root, scroll, list, WindowLayoutMetrics.useTwoPaneSheet(WindowLayoutMetrics.screenWidthDp(activity), WindowLayoutMetrics.screenHeightDp(activity)) ? 0.86f : 0.72f, 0);
                    }
                    return;
                }
                if (result == null || result.isEmpty()) {
                    if (rawAll.isEmpty()) {
                        showEmpty(activity, list);
                        SheetChrome.fitScrollHeightReserving(activity, root, scroll, list, WindowLayoutMetrics.useTwoPaneSheet(WindowLayoutMetrics.screenWidthDp(activity), WindowLayoutMetrics.screenHeightDp(activity)) ? 0.86f : 0.72f, 0);
                    }
                    return;
                }
                mergeFetchedPlaylists(rawAll, createdPinOrder, result);
                for (MusicApiClient.Playlist playlist : result) {
                    if (preselectedIds.contains(playlist.id)) {
                        selected.put(playlist.id, playlist);
                    }
                }
                sortRow.setVisibility(View.VISIBLE);
                renderMultiRef[0].run();
                SheetChrome.fitScrollHeightReserving(activity, root, scroll, list, WindowLayoutMetrics.useTwoPaneSheet(WindowLayoutMetrics.screenWidthDp(activity), WindowLayoutMetrics.screenHeightDp(activity)) ? 0.86f : 0.72f, 0);
                // 按网易云官方逻辑：后台 4 并发渐进检查哪些歌单已添加目标曲目
                if (targetSongIds != null && !targetSongIds.isEmpty()) {
                    final Context appCtx = activity.getApplicationContext();
                    final List<MusicApiClient.Playlist> orderedCheck = MusicApiClient.sortPlaylists(
                            result,
                            WikiPrefs.playlistSortByRecent(activity),
                            WikiPrefs.playlistRecentUsageMap(activity));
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
                                if (st.isAnyContained()) {
                                    activity.runOnUiThread(() -> {
                                        if (!dialog.isShowing()) {
                                            return;
                                        }
                                        MultiRowHolder holder = rowHolders.get(targetPl.id);
                                        if (holder == null) {
                                            return;
                                        }
                                        boolean byRecentNow = WikiPrefs.playlistSortByRecent(activity);
                                        java.util.Map<Long, Long> usageNow =
                                                WikiPrefs.playlistRecentUsageMap(activity);
                                        boolean blocked = isSingleAlreadyIn(singleTargetTrack, st);
                                        applyContainState(activity, holder, byRecentNow, usageNow,
                                                st, blocked);
                                        if (blocked && selected.remove(targetPl.id) != null) {
                                            refresh.run();
                                        }
                                    });
                                }
                            } catch (Exception ignored) {
                                // 单条歌单包含检测失败不影响其余歌单展示与勾选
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

    static boolean isSingleAlreadyIn(boolean singleTargetTrack,
                                     @Nullable MusicApiClient.PlaylistContainState containState) {
        return singleTargetTrack && containState != null && containState.isAllContained();
    }

    /** 以 selected 集合作为唯一状态源切换选中，避免 CheckBox 视图状态与计数失步。 */
    static boolean toggleSelection(java.util.Map<Long, MusicApiClient.Playlist> selected,
                                   MusicApiClient.Playlist playlist,
                                   boolean singleAlreadyIn) {
        if (singleAlreadyIn) {
            selected.remove(playlist.id);
            return false;
        }
        if (selected.containsKey(playlist.id)) {
            selected.remove(playlist.id);
            return false;
        }
        selected.put(playlist.id, playlist);
        return true;
    }

    private static final class MultiRowHolder {
        final View row;
        final TextView subtitle;
        final com.google.android.material.checkbox.MaterialCheckBox box;
        final MusicApiClient.Playlist playlist;

        MultiRowHolder(View row, TextView subtitle,
                       com.google.android.material.checkbox.MaterialCheckBox box,
                       MusicApiClient.Playlist playlist) {
            this.row = row;
            this.subtitle = subtitle;
            this.box = box;
            this.playlist = playlist;
        }
    }

    private static void applyContainState(Context context, MultiRowHolder holder,
                                          boolean byRecent, java.util.Map<Long, Long> usage,
                                          @Nullable MusicApiClient.PlaylistContainState containState,
                                          boolean singleAlreadyIn) {
        holder.row.setAlpha(singleAlreadyIn ? 0.64f : 1f);
        String sub = playlistSubText(context, holder.playlist, byRecent, usage);
        if (containState != null && containState.isAnyContained()) {
            String badge = containState.total == 1
                    ? context.getString(R.string.playlist_contains_single)
                    : (containState.isAllContained()
                    ? context.getString(R.string.playlist_contains_all)
                    : context.getString(R.string.playlist_contains_partial,
                    containState.matched, containState.total));
            sub = badge + " · " + sub;
        }
        holder.subtitle.setText(sub);
        holder.subtitle.setTextColor(MaterialColors.getColor(holder.subtitle,
                containState != null && containState.isAnyContained()
                        ? androidx.appcompat.R.attr.colorPrimary
                        : com.google.android.material.R.attr.colorOnSurfaceVariant));
        if (singleAlreadyIn) {
            holder.box.setChecked(false);
            holder.box.setEnabled(false);
        }
    }

    /** 多选行：封面 + 标题/曲目数 + 官方「已添加」状态 + 勾选框，整行可点。 */
    private static MultiRowHolder multiRow(Context context, MusicApiClient.Playlist playlist,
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

        TextView count = new TextView(context);
        count.setTextAppearance(com.google.android.material.R.style
                .TextAppearance_Material3_BodySmall);
        texts.addView(count);

        // 禁止 CheckBox 拦截整行点击：否则直接点复选框只会改变视觉勾选态，不会触发 onToggle 更新计数
        box.setClickable(false);
        box.setFocusable(false);
        row.addView(box);
        MultiRowHolder holder = new MultiRowHolder(row, count, box, playlist);
        applyContainState(context, holder, byRecent, usage, containState, singleAlreadyIn);
        row.setOnClickListener(v2 -> onToggle.run());
        return holder;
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

    private interface OnPlaylistCreated {
        void onCreated(MusicApiClient.Playlist playlist);
    }

    private static MaterialButton buildCreateActionButton(Activity activity,
                                                          View token,
                                                          Runnable onClick) {
        MaterialButton button = new MaterialButton(activity);
        button.setText(R.string.m2_create_playlist_action);
        button.setIconResource(R.drawable.ic_add);
        button.setIconGravity(MaterialButton.ICON_GRAVITY_TEXT_START);
        button.setIconPadding(dp(activity, 4));
        button.setIconSize(dp(activity, 16));
        int fg = MaterialColors.getColor(token,
                com.google.android.material.R.attr.colorOnSecondaryContainer);
        int bg = MaterialColors.getColor(token,
                com.google.android.material.R.attr.colorSecondaryContainer);
        button.setBackgroundTintList(android.content.res.ColorStateList.valueOf(bg));
        button.setTextColor(fg);
        button.setIconTint(android.content.res.ColorStateList.valueOf(fg));
        button.setTextAppearance(com.google.android.material.R.style
                .TextAppearance_Material3_LabelMedium);
        button.setInsetTop(0);
        button.setInsetBottom(0);
        button.setMinHeight(0);
        button.setMinimumHeight(dp(activity, 32));
        button.setPadding(dp(activity, 10), dp(activity, 4), dp(activity, 12), dp(activity, 4));
        button.setOnClickListener(v -> {
            HapticsManager.tap(v);
            onClick.run();
        });
        return button;
    }

    private static void mergeFetchedPlaylists(List<MusicApiClient.Playlist> target,
                                              List<Long> createdPinOrder,
                                              List<MusicApiClient.Playlist> fetched) {
        List<MusicApiClient.Playlist> preserved = new java.util.ArrayList<>();
        java.util.Set<Long> fetchedIds = new java.util.HashSet<>(fetched.size());
        for (MusicApiClient.Playlist p : fetched) {
            fetchedIds.add(p.id);
        }
        if (createdPinOrder != null && !createdPinOrder.isEmpty()) {
            for (MusicApiClient.Playlist existing : target) {
                if (createdPinOrder.contains(existing.id) && !fetchedIds.contains(existing.id)) {
                    preserved.add(existing);
                }
            }
        }
        target.clear();
        target.addAll(preserved);
        target.addAll(fetched);
    }

    private static void prependCreatedPlaylist(List<MusicApiClient.Playlist> target,
                                               List<Long> createdPinOrder,
                                               MusicApiClient.Playlist created) {
        if (created == null) {
            return;
        }
        for (int i = target.size() - 1; i >= 0; i--) {
            if (target.get(i).id == created.id) {
                target.remove(i);
            }
        }
        target.add(0, created);
        createdPinOrder.remove(created.id);
        createdPinOrder.add(0, created.id);
    }

    private static List<MusicApiClient.Playlist> sortWithPinned(
            List<MusicApiClient.Playlist> source,
            boolean byRecent,
            java.util.Map<Long, Long> usage,
            List<Long> createdPinOrder) {
        List<MusicApiClient.Playlist> sorted = MusicApiClient.sortPlaylists(source, byRecent, usage);
        if (createdPinOrder == null || createdPinOrder.isEmpty() || sorted.isEmpty()) {
            return sorted;
        }
        List<MusicApiClient.Playlist> pinned = new java.util.ArrayList<>();
        List<MusicApiClient.Playlist> rest = new java.util.ArrayList<>(sorted);
        for (Long id : createdPinOrder) {
            if (id == null) {
                continue;
            }
            for (int i = 0; i < rest.size(); i++) {
                if (rest.get(i).id == id) {
                    pinned.add(rest.remove(i));
                    break;
                }
            }
        }
        pinned.addAll(rest);
        return pinned;
    }

    private static void showCreatePlaylistDialog(Activity activity,
                                                 BottomSheetDialog sheetDialog,
                                                 View sheetRoot,
                                                 OnPlaylistCreated onCreated) {
        if (activity == null || activity.isFinishing() || activity.isDestroyed()) {
            return;
        }
        LinearLayout content = new LinearLayout(activity);
        content.setOrientation(LinearLayout.VERTICAL);
        int hPad = dp(activity, 20);
        content.setPadding(hPad, dp(activity, 12), hPad, dp(activity, 4));

        TextInputLayout til = new TextInputLayout(activity);
        til.setHint(activity.getString(R.string.m2_create_playlist_name_label));
        til.setPlaceholderText(activity.getString(R.string.m2_create_playlist_name_hint));
        til.setBoxBackgroundMode(TextInputLayout.BOX_BACKGROUND_OUTLINE);
        til.setCounterEnabled(true);
        til.setCounterMaxLength(MusicApiClient.MAX_PLAYLIST_NAME_LENGTH);

        TextInputEditText edit = new TextInputEditText(til.getContext());
        edit.setInputType(InputType.TYPE_CLASS_TEXT);
        edit.setSingleLine(true);
        edit.setImeOptions(EditorInfo.IME_ACTION_DONE);
        til.addView(edit);
        content.addView(til, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT));

        LinearLayout privateRow = new LinearLayout(activity);
        privateRow.setOrientation(LinearLayout.HORIZONTAL);
        privateRow.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams rowLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT);
        rowLp.topMargin = dp(activity, 12);
        privateRow.setPadding(dp(activity, 2), dp(activity, 6), dp(activity, 2), dp(activity, 6));
        android.util.TypedValue ripple = new android.util.TypedValue();
        if (activity.getTheme().resolveAttribute(
                android.R.attr.selectableItemBackground, ripple, true)) {
            privateRow.setBackgroundResource(ripple.resourceId);
        }

        LinearLayout privateTexts = new LinearLayout(activity);
        privateTexts.setOrientation(LinearLayout.VERTICAL);
        TextView privateTitle = new TextView(activity);
        privateTitle.setText(R.string.m2_create_playlist_private);
        privateTitle.setTextAppearance(com.google.android.material.R.style
                .TextAppearance_Material3_BodyLarge);
        privateTitle.setTextColor(MaterialColors.getColor(privateTitle,
                com.google.android.material.R.attr.colorOnSurface));
        privateTexts.addView(privateTitle);

        TextView privateDesc = new TextView(activity);
        privateDesc.setText(R.string.m2_create_playlist_private_desc);
        privateDesc.setTextAppearance(com.google.android.material.R.style
                .TextAppearance_Material3_BodySmall);
        privateDesc.setTextColor(MaterialColors.getColor(privateDesc,
                com.google.android.material.R.attr.colorOnSurfaceVariant));
        privateTexts.addView(privateDesc);

        LinearLayout.LayoutParams ptLp = new LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        ptLp.setMarginEnd(dp(activity, 12));
        privateRow.addView(privateTexts, ptLp);

        MaterialSwitch privateSwitch = new MaterialSwitch(activity);
        privateSwitch.setChecked(false);
        privateRow.addView(privateSwitch);
        privateRow.setOnClickListener(v -> {
            if (privateSwitch.isEnabled()) {
                privateSwitch.toggle();
            }
        });
        content.addView(privateRow, rowLp);

        TextView statusView = new TextView(activity);
        statusView.setText(R.string.m2_create_playlist_creating);
        statusView.setTextAppearance(com.google.android.material.R.style
                .TextAppearance_Material3_BodySmall);
        statusView.setTextColor(MaterialColors.getColor(statusView,
                androidx.appcompat.R.attr.colorPrimary));
        LinearLayout.LayoutParams stLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT);
        stLp.topMargin = dp(activity, 8);
        statusView.setVisibility(View.GONE);
        content.addView(statusView, stLp);

        edit.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {
            }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
            }

            @Override
            public void afterTextChanged(Editable s) {
                if (til.getError() != null) {
                    til.setError(null);
                }
            }
        });

        AlertDialog createDialog = new MaterialAlertDialogBuilder(activity)
                .setTitle(R.string.m2_create_playlist_title)
                .setView(content)
                .setNegativeButton(R.string.action_cancel, null)
                .setPositiveButton(R.string.m2_create_playlist_confirm, null)
                .create();

        Http.CancelToken createToken = new Http.CancelToken();
        createDialog.setOnDismissListener(d -> createToken.cancel());
        createDialog.show();
        CouiStyleHelper.applyCardsIn(activity, content);

        Button positive = createDialog.getButton(DialogInterface.BUTTON_POSITIVE);
        Button negative = createDialog.getButton(DialogInterface.BUTTON_NEGATIVE);
        final boolean[] submitting = new boolean[1];

        Runnable submit = () -> {
            if (submitting[0]) {
                return;
            }
            String raw = edit.getText() == null ? "" : edit.getText().toString();
            String trimmed = raw.trim();
            if (trimmed.isEmpty()) {
                til.setError(activity.getString(R.string.m2_create_playlist_empty_name));
                edit.requestFocus();
                return;
            }
            if (trimmed.length() > MusicApiClient.MAX_PLAYLIST_NAME_LENGTH) {
                til.setError(activity.getString(
                        R.string.m2_create_playlist_name_too_long,
                        MusicApiClient.MAX_PLAYLIST_NAME_LENGTH));
                edit.requestFocus();
                return;
            }
            final String validatedName;
            try {
                validatedName = MusicApiClient.normalizeCreatePlaylistName(raw);
            } catch (WikiException ex) {
                til.setError(describeCreateError(activity, ex));
                edit.requestFocus();
                return;
            }

            submitting[0] = true;
            til.setError(null);
            edit.setEnabled(false);
            privateSwitch.setEnabled(false);
            privateRow.setClickable(false);
            if (positive != null) {
                positive.setEnabled(false);
            }
            if (negative != null) {
                negative.setEnabled(false);
            }
            statusView.setText(R.string.m2_create_playlist_creating);
            statusView.setVisibility(View.VISIBLE);

            final boolean isPrivate = privateSwitch.isChecked();
            IO.execute(() -> {
                MusicApiClient.Playlist created = null;
                String failure = null;
                try {
                    created = MusicApiClient.createPlaylist(
                            activity, validatedName, isPrivate, createToken);
                } catch (WikiException e) {
                    failure = formatCreateFailureMessage(activity, describeCreateError(activity, e));
                } catch (Exception e) {
                    String msg = e.getMessage();
                    failure = formatCreateFailureMessage(activity,
                            msg == null || msg.trim().isEmpty()
                                    ? activity.getString(R.string.playlist_error) : msg.trim());
                }
                final MusicApiClient.Playlist createdResult = created;
                final String errorMsg = failure;
                activity.runOnUiThread(() -> {
                    if (activity.isFinishing() || activity.isDestroyed()
                            || !createDialog.isShowing()) {
                        return;
                    }
                    submitting[0] = false;
                    if (errorMsg != null || createdResult == null) {
                        edit.setEnabled(true);
                        privateSwitch.setEnabled(true);
                        privateRow.setClickable(true);
                        if (positive != null) {
                            positive.setEnabled(true);
                        }
                        if (negative != null) {
                            negative.setEnabled(true);
                        }
                        statusView.setVisibility(View.GONE);
                        til.setError(errorMsg != null ? errorMsg
                                : activity.getString(R.string.m2_create_playlist_failed,
                                        activity.getString(R.string.playlist_error)));
                        edit.requestFocus();
                        return;
                    }
                    createDialog.dismiss();
                    if (sheetDialog.isShowing() && onCreated != null) {
                        onCreated.onCreated(createdResult);
                    }
                });
            });
        };

        if (positive != null) {
            positive.setOnClickListener(v -> submit.run());
        }
        edit.setOnEditorActionListener((v, actionId, event) -> {
            if (actionId == EditorInfo.IME_ACTION_DONE) {
                submit.run();
                return true;
            }
            return false;
        });
        edit.requestFocus();
    }

    private static String formatCreateFailureMessage(Context context, String detail) {
        String clean = detail == null ? "" : detail.trim();
        if (clean.isEmpty()) {
            clean = context.getString(R.string.playlist_error);
        }
        String prefix = context.getString(R.string.m2_create_playlist_failed, "");
        if (!prefix.isEmpty() && clean.startsWith(prefix)) {
            return clean;
        }
        return context.getString(R.string.m2_create_playlist_failed, clean);
    }

    private static String describeCreateError(Context context, @Nullable WikiException e) {
        if (e == null) {
            return context.getString(R.string.playlist_error);
        }
        if (e.getKind() == WikiException.Kind.NO_CREDENTIAL) {
            return context.getString(R.string.playlist_need_login);
        }
        String message = e.getMessage();
        return message == null || message.trim().isEmpty()
                ? context.getString(R.string.playlist_error) : message.trim();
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
