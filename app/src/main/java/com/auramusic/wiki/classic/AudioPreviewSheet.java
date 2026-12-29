package com.auramusic.wiki.classic;

import android.app.Activity;
import android.content.Context;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.core.widget.NestedScrollView;
import androidx.annotation.Nullable;

import com.google.android.material.bottomsheet.BottomSheetBehavior;
import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.checkbox.MaterialCheckBox;
import com.google.android.material.color.MaterialColors;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.imageview.ShapeableImageView;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * 音频预览播放器（底部抽屉）。
 *
 * <p>与 {@link AudioPreviewController} 的分工：抽屉只负责呈现与转发操作，
 * 播放状态、曲目切换、旧回调作废全部由控制器负责，因此切换曲目时抽屉重建的
 * 只是界面文本，不会把上一曲的进度或错误画到新曲目上。
 *
 * <p>关闭抽屉即停止播放并释放播放器（预览语义，不做后台播放）。
 */
final class AudioPreviewSheet {

    /**
     * 当前展示中的播放器抽屉。
     *
     * <p>控制器是进程级单例，如果允许同时开两个抽屉，后一个会覆盖播放队列，
     * 前一个的列表与索引就不再对应；更糟的是上层那个可能是透明的，
     * 看起来「按钮点不动」。因此同一时刻只保留一个。
     */
    @Nullable
    private static java.lang.ref.WeakReference<BottomSheetDialog> currentDialogRef;
    @Nullable
    private static Runnable markCurrentReplaced;

    private AudioPreviewSheet() {
    }

    /**
     * @param tracks     可播放队列
     * @param startIndex 起始曲目下标
     */
    static void show(Activity activity, List<AudioPreviewController.Track> tracks,
                     int startIndex) {
        show(activity, tracks, startIndex, 0L, null);
    }

    /**
     * @param albumId   非 0 表示队列来自专辑：播放器的「加入歌单」会加入整张专辑全部曲目，
     *                  评论入口同时提供专辑评论
     * @param albumName 专辑名称，仅用于提示
     */
    static void show(Activity activity, List<AudioPreviewController.Track> tracks,
                     int startIndex, long albumId, String albumName) {
        if (activity == null || activity.isFinishing() || activity.isDestroyed()) {
            return;
        }
        if (tracks == null || tracks.isEmpty()) {
            Feedback.show(activity, R.string.audio_no_song);
            return;
        }
        final AudioPreviewController controller = AudioPreviewController.get(activity);
        controller.setQueue(new ArrayList<>(tracks), startIndex);
        ClassicMiniPlayerCoordinator.onSheetOpened(albumId, albumName);
        presentSheet(activity, controller, albumId, albumName);
    }

    /** 从跨 Tab 迷你播放器重新展开当前播放抽屉：保留队列与进度，不重启曲目。 */
    static void reopenCurrent(Activity activity) {
        if (activity == null || activity.isFinishing() || activity.isDestroyed()) {
            return;
        }
        final AudioPreviewController controller = AudioPreviewController.get(activity);
        if (controller.current() == null
                || controller.queue().isEmpty()
                || controller.state() == AudioPreviewController.State.IDLE) {
            ClassicMiniPlayerCoordinator.clearSessionOnly();
            return;
        }
        ClassicMiniPlayerCoordinator.onSheetReopened();
        presentSheet(activity, controller,
                ClassicMiniPlayerCoordinator.currentAlbumId(),
                ClassicMiniPlayerCoordinator.currentAlbumName());
    }

    private static void presentSheet(Activity activity,
                                     final AudioPreviewController controller,
                                     long albumId,
                                     String albumName) {
        if (markCurrentReplaced != null) {
            markCurrentReplaced.run();
            markCurrentReplaced = null;
        }
        BottomSheetDialog existing = currentDialogRef == null ? null : currentDialogRef.get();
        if (existing != null) {
            try {
                existing.dismiss();
            } catch (Exception ignored) {
            }
            currentDialogRef = null;
        }
        final boolean[] explicitStop = {false};
        final boolean[] replaced = {false};
        markCurrentReplaced = () -> replaced[0] = true;

        BottomSheetDialog dialog = new BottomSheetDialog(activity);
        LinearLayout root = new LinearLayout(activity);
        root.setOrientation(LinearLayout.VERTICAL);
        final int pad = dp(activity, 16);
        root.setPadding(pad, dp(activity, 4), pad, dp(activity, 16));

        // ---------- 拖杆：恢复手势暗示，同时把顶部空出安全距离 ----------
        SheetChrome.addDragHandle(activity, root);

        // ---------- 头部：封面 + 曲名 + 关闭 ----------
        LinearLayout header = new LinearLayout(activity);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        root.addView(header);

        ShapeableImageView cover = new ShapeableImageView(activity);
        cover.setImageResource(R.drawable.ic_album_muted);
        LinearLayout.LayoutParams coverLp = new LinearLayout.LayoutParams(
                dp(activity, 56), dp(activity, 56));
        header.addView(cover, coverLp);

        LinearLayout meta = new LinearLayout(activity);
        meta.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams metaLp = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        metaLp.leftMargin = dp(activity, 12);
        header.addView(meta, metaLp);

        TextView title = new TextView(activity);
        title.setTextAppearance(com.google.android.material.R.style
                .TextAppearance_Material3_TitleMedium);
        title.setTextColor(MaterialColors.getColor(title,
                com.google.android.material.R.attr.colorOnSurface));
        title.setMaxLines(3);
        title.setEllipsize(android.text.TextUtils.TruncateAt.END);
        meta.addView(title);

        TextView artist = new TextView(activity);
        artist.setTextAppearance(com.google.android.material.R.style
                .TextAppearance_Material3_BodySmall);
        artist.setTextColor(MaterialColors.getColor(artist,
                com.google.android.material.R.attr.colorOnSurfaceVariant));
        artist.setMaxLines(2);
        artist.setEllipsize(android.text.TextUtils.TruncateAt.END);
        meta.addView(artist);

        ImageButton minimize = new ImageButton(activity);
        minimize.setImageResource(R.drawable.ic_expand_more);
        minimize.setBackgroundResource(selectableBorderless(activity));
        minimize.setContentDescription(activity.getString(R.string.audio_minimize));
        androidx.core.widget.ImageViewCompat.setImageTintList(minimize,
                android.content.res.ColorStateList.valueOf(
                        MaterialColors.getColor(minimize,
                                com.google.android.material.R.attr.colorOnSurfaceVariant)));
        minimize.setOnClickListener(v -> {
            HapticsManager.tap(v);
            explicitStop[0] = false;
            dialog.dismiss();
        });
        header.addView(minimize, new LinearLayout.LayoutParams(dp(activity, 40), dp(activity, 40)));

        ImageButton close = new ImageButton(activity);
        close.setImageResource(R.drawable.ic_close);
        close.setBackgroundResource(selectableBorderless(activity));
        close.setContentDescription(activity.getString(R.string.audio_close));
        androidx.core.widget.ImageViewCompat.setImageTintList(close,
                android.content.res.ColorStateList.valueOf(
                        MaterialColors.getColor(close,
                                com.google.android.material.R.attr.colorOnSurfaceVariant)));
        close.setOnClickListener(v -> {
            HapticsManager.tap(v);
            explicitStop[0] = true;
            dialog.dismiss();
        });
        header.addView(close, new LinearLayout.LayoutParams(dp(activity, 40), dp(activity, 40)));

        // ---------- 进度 ----------
        // 自绘波形进度条：加载状态直接画在轨道里（多色流动频谱），不再单起转圈
        SpectrumSeekBar seekBar = new SpectrumSeekBar(activity);
        seekBar.setProgress(0L, 0L);
        seekBar.setLoading(true);
        LinearLayout.LayoutParams sliderLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(activity, 44));
        sliderLp.topMargin = dp(activity, 8);
        root.addView(seekBar, sliderLp);

        LinearLayout timeRow = new LinearLayout(activity);
        timeRow.setOrientation(LinearLayout.HORIZONTAL);
        root.addView(timeRow);
        TextView position = new TextView(activity);
        position.setTextAppearance(com.google.android.material.R.style
                .TextAppearance_Material3_LabelSmall);
        position.setTextColor(MaterialColors.getColor(position,
                com.google.android.material.R.attr.colorOnSurfaceVariant));
        timeRow.addView(position, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView duration = new TextView(activity);
        duration.setTextAppearance(com.google.android.material.R.style
                .TextAppearance_Material3_LabelSmall);
        duration.setTextColor(MaterialColors.getColor(duration,
                com.google.android.material.R.attr.colorOnSurfaceVariant));
        timeRow.addView(duration);

        // ---------- 播放控制：上一曲 / 播放 / 下一曲 等距对称 ----------
        LinearLayout controls = new LinearLayout(activity);
        controls.setOrientation(LinearLayout.HORIZONTAL);
        controls.setGravity(Gravity.CENTER);
        controls.setPadding(0, dp(activity, 8), 0, dp(activity, 8));
        root.addView(controls);

        ImageButton prev = iconButton(activity, R.drawable.ic_skip_previous,
                activity.getString(R.string.audio_prev));
        prev.setOnClickListener(v -> {
            HapticsManager.tap(v);
            controller.prev();
        });
        controls.addView(prev, new LinearLayout.LayoutParams(dp(activity, 48), dp(activity, 48)));

        // 圆形主按钮：用 FrameLayout + 居中的 ImageView，图标换播放/暂停时不会位移
        FrameLayout playWrap = new FrameLayout(activity);
        GradientDrawable playBg = new GradientDrawable();
        playBg.setShape(GradientDrawable.OVAL);
        playBg.setColor(MaterialColors.getColor(controls,
                com.google.android.material.R.attr.colorPrimaryContainer));
        playWrap.setBackground(playBg);
        playWrap.setContentDescription(activity.getString(R.string.audio_play));
        LinearLayout.LayoutParams playLp = new LinearLayout.LayoutParams(
                dp(activity, 64), dp(activity, 64));
        playLp.leftMargin = dp(activity, 24);
        playLp.rightMargin = dp(activity, 24);
        controls.addView(playWrap, playLp);

        ImageView playIcon = new ImageView(activity);
        playIcon.setImageResource(R.drawable.ic_play_arrow);
        playIcon.setImageTintList(android.content.res.ColorStateList.valueOf(
                MaterialColors.getColor(controls,
                        com.google.android.material.R.attr.colorOnPrimaryContainer)));
        FrameLayout.LayoutParams iconLp = new FrameLayout.LayoutParams(
                dp(activity, 28), dp(activity, 28), Gravity.CENTER);
        playWrap.addView(playIcon, iconLp);
        playWrap.setOnClickListener(v -> {
            HapticsManager.tap(v);
            controller.toggle();
        });

        ImageButton next = iconButton(activity, R.drawable.ic_skip_next,
                activity.getString(R.string.audio_next));
        next.setOnClickListener(v -> {
            HapticsManager.tap(v);
            controller.next();
        });
        controls.addView(next, new LinearLayout.LayoutParams(dp(activity, 48), dp(activity, 48)));

        // 单曲队列时上一曲 / 下一曲没有意义，置灰避免点了没反应
        boolean multiTrack = controller.queue().size() > 1;
        setControlEnabled(prev, multiTrack);
        setControlEnabled(next, multiTrack);

        // ---------- 状态 / 错误（加载状态已在进度条内部表达） ----------
        TextView status = new TextView(activity);
        status.setGravity(Gravity.CENTER);
        status.setTextAppearance(com.google.android.material.R.style
                .TextAppearance_Material3_BodySmall);
        status.setTextColor(MaterialColors.getColor(status,
                com.google.android.material.R.attr.colorOnSurfaceVariant));
        root.addView(status);

        // ---------- 统一底部操作槽（固定单行高度，常规态与多选态原地切换，零高度跳变） ----------
        FrameLayout actionSlot = new FrameLayout(activity);
        actionSlot.setMinimumHeight(dp(activity, 48));
        actionSlot.setPadding(0, dp(activity, 6), 0, dp(activity, 6));
        root.addView(actionSlot, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        LinearLayout actions = new LinearLayout(activity);
        actions.setOrientation(LinearLayout.HORIZONTAL);
        actions.setGravity(Gravity.CENTER_VERTICAL);
        actionSlot.addView(actions, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        MaterialButton toPlaylist = tonalButton(activity, root,
                R.string.form_action_playlist, R.drawable.ic_library_music);
        toPlaylist.setOnClickListener(v -> {
            HapticsManager.tap(v);
            AudioPreviewController.Track track = controller.current();
            if (multiTrack && albumId > 0L && track != null) {
                String safeAlbumName = albumName == null ? "" : albumName;
                OptionSheet.show(activity,
                        activity.getString(R.string.audio_playlist_pick_title),
                        new CharSequence[]{
                                activity.getString(R.string.audio_playlist_song, track.name),
                                activity.getString(R.string.audio_playlist_album, controller.queue().size())},
                        new CharSequence[]{
                                activity.getString(R.string.audio_playlist_song_desc),
                                activity.getString(R.string.audio_playlist_album_desc)},
                        which -> {
                            if (which == 0) {
                                PlaylistManager.addSong(activity, track.id, track.name, root);
                            } else {
                                PlaylistManager.addAlbum(activity, albumId, safeAlbumName, root);
                            }
                        });
                return;
            }
            if (track != null) {
                PlaylistManager.addSong(activity, track.id, track.name, root);
            } else if (albumId > 0L) {
                // 锚点用抽屉内的 root：Snackbar 若挂在 Activity 上会被抽屉盖住
                PlaylistManager.addAlbum(activity, albumId,
                        albumName == null ? "" : albumName, root);
            }
        });
        actions.addView(toPlaylist, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        if (albumId > 0L) {
            final Boolean[] albumSubState = {MusicApiClient.peekAlbumSubscribed(albumId)};
            MaterialButton collectAlbum = tonalButton(activity, root,
                    Boolean.TRUE.equals(albumSubState[0])
                            ? R.string.album_collected_short : R.string.album_collect_short,
                    Boolean.TRUE.equals(albumSubState[0])
                            ? R.drawable.ic_star_filled : R.drawable.ic_star_outline);
            collectAlbum.setMaxLines(2);
            collectAlbum.setPadding(dp(activity, 8), collectAlbum.getPaddingTop(),
                    dp(activity, 8), collectAlbum.getPaddingBottom());
            Runnable renderCollect = () -> {
                boolean isSub = Boolean.TRUE.equals(albumSubState[0]);
                collectAlbum.setText(isSub ? R.string.album_collected_short : R.string.album_collect_short);
                collectAlbum.setIconResource(isSub ? R.drawable.ic_star_filled : R.drawable.ic_star_outline);
            };
            if (WikiPrefs.hasCookie(activity)) {
                new Thread(() -> {
                    try {
                        boolean isSub = MusicApiClient.fetchAlbumSubscribed(
                                activity.getApplicationContext(), albumId, new Http.CancelToken());
                        activity.runOnUiThread(() -> {
                            if (!activity.isFinishing() && !activity.isDestroyed() && dialog.isShowing()) {
                                albumSubState[0] = isSub;
                                renderCollect.run();
                            }
                        });
                    } catch (Exception ignored) {
                        // 静默忽略初始收藏态拉取失败
                    }
                }, "audio-album-sub-probe").start();
            }
            collectAlbum.setOnClickListener(v -> {
                HapticsManager.tap(v);
                String safeAlbumName = albumName == null ? "" : albumName;
                Boolean desired = albumSubState[0] == null ? null : !albumSubState[0];
                ContributionActions.toggleAlbumCollect(
                        activity, albumId, safeAlbumName, root, desired, nextSub -> {
                            albumSubState[0] = nextSub;
                            renderCollect.run();
                        });
            });
            LinearLayout.LayoutParams collectLp = new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            collectLp.leftMargin = dp(activity, 8);
            actions.addView(collectAlbum, collectLp);
        }

        MaterialButton comments = tonalButton(activity, root,
                R.string.audio_comment, R.drawable.ic_comment);
        comments.setOnClickListener(v -> {
            HapticsManager.tap(v);
            openComments(activity, controller, albumId, albumName);
        });
        LinearLayout.LayoutParams commentLp = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        commentLp.leftMargin = dp(activity, 8);
        actions.addView(comments, commentLp);

        // 多选操作条（置于同一 actionSlot 内，与 actions 原地互斥显示）
        LinearLayout selectionBar = new LinearLayout(activity);
        selectionBar.setOrientation(LinearLayout.HORIZONTAL);
        selectionBar.setGravity(Gravity.CENTER_VERTICAL);
        selectionBar.setVisibility(View.GONE);
        actionSlot.addView(selectionBar, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        int togglePad = dp(activity, 6);
        TextView selectAll = new TextView(activity);
        selectAll.setText(R.string.playlist_select_all);
        selectAll.setTextAppearance(com.google.android.material.R.style
                .TextAppearance_Material3_LabelLarge);
        selectAll.setTextColor(MaterialColors.getColor(selectAll,
                androidx.appcompat.R.attr.colorPrimary));
        selectAll.setPadding(togglePad, togglePad, togglePad, togglePad);
        selectionBar.addView(selectAll);

        TextView clearSelection = new TextView(activity);
        clearSelection.setText(R.string.action_clear);
        clearSelection.setTextAppearance(com.google.android.material.R.style
                .TextAppearance_Material3_LabelLarge);
        clearSelection.setTextColor(MaterialColors.getColor(clearSelection,
                com.google.android.material.R.attr.colorOnSurfaceVariant));
        clearSelection.setPadding(togglePad, togglePad, togglePad, togglePad);
        selectionBar.addView(clearSelection);

        View barSpacer = new View(activity);
        selectionBar.addView(barSpacer, new LinearLayout.LayoutParams(0, 1, 1f));

        MaterialButton addSelected = new MaterialButton(activity);
        addSelected.setText(activity.getString(R.string.audio_add_selected_to_playlist, 0));
        addSelected.setIconResource(R.drawable.ic_library_music);
        addSelected.setIconGravity(MaterialButton.ICON_GRAVITY_TEXT_START);
        addSelected.setIconPadding(dp(activity, 6));
        addSelected.setIconSize(dp(activity, 16));
        addSelected.setInsetTop(0);
        addSelected.setInsetBottom(0);
        addSelected.setMinHeight(0);
        addSelected.setMinimumHeight(dp(activity, 36));
        addSelected.setEnabled(false);
        selectionBar.addView(addSelected, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        // ---------- 队列头：标题 + 多选切换 ----------
        LinearLayout queueHeader = new LinearLayout(activity);
        queueHeader.setOrientation(LinearLayout.HORIZONTAL);
        queueHeader.setGravity(Gravity.CENTER_VERTICAL);
        queueHeader.setPadding(0, dp(activity, 8), 0, dp(activity, 4));
        root.addView(queueHeader);

        TextView queueTitle = new TextView(activity);
        queueTitle.setText(R.string.audio_queue);
        queueTitle.setTextAppearance(com.google.android.material.R.style
                .TextAppearance_Material3_TitleSmall);
        queueTitle.setTextColor(MaterialColors.getColor(queueTitle,
                com.google.android.material.R.attr.colorOnSurfaceVariant));
        queueHeader.addView(queueTitle, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView selectToggle = new TextView(activity);
        selectToggle.setText(R.string.audio_queue_select);
        selectToggle.setTextAppearance(com.google.android.material.R.style
                .TextAppearance_Material3_LabelLarge);
        selectToggle.setTextColor(MaterialColors.getColor(selectToggle,
                androidx.appcompat.R.attr.colorPrimary));
        selectToggle.setPadding(togglePad, togglePad, togglePad, togglePad);
        // 只有一首曲目时没有可多选的对象
        selectToggle.setVisibility(multiTrack ? View.VISIBLE : View.GONE);
        queueHeader.addView(selectToggle);

        final TextView selectedCount = queueTitle;

        // ---------- 队列列表 ----------
        NestedScrollView scroll = new NestedScrollView(activity);
        LinearLayout queueList = new LinearLayout(activity);
        queueList.setOrientation(LinearLayout.VERTICAL);
        // 底部留 16dp：最后一行贴住裁剪边缘会显得被切掉
        queueList.setPadding(0, 0, 0, dp(activity, 16));
        scroll.setClipToPadding(false);
        scroll.addView(queueList, new NestedScrollView.LayoutParams(
                NestedScrollView.LayoutParams.MATCH_PARENT,
                NestedScrollView.LayoutParams.WRAP_CONTENT));
        root.addView(scroll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(activity, 56)));

        final List<QueueRow> rows = new ArrayList<>();
        final Set<Integer> selected = new LinkedHashSet<>();
        final boolean[] selectionMode = {false};

        for (int i = 0; i < controller.queue().size(); i++) {
            QueueRow row = createQueueRow(activity);
            final int target = i;
            row.root.setOnClickListener(v -> {
                HapticsManager.tap(v);
                if (selectionMode[0]) {
                    toggleSelection(selected, target);
                    renderRows(activity, rows, controller, selected, selectionMode[0],
                            selectedCount, addSelected);
                } else {
                    controller.playIndex(target);
                }
            });
            row.root.setOnLongClickListener(v -> {
                HapticsManager.longPress(v);
                if (!selectionMode[0]) {
                    selectionMode[0] = true;
                    selectToggle.setText(R.string.audio_queue_done);
                    selectionBar.setVisibility(View.VISIBLE);
                    actions.setVisibility(View.GONE);
                }
                if (selected.isEmpty() || !selected.contains(target)) {
                    selected.add(target);
                }
                renderRows(activity, rows, controller, selected, true,
                        selectedCount, addSelected);
                return true;
            });
            queueList.addView(row.root);
            rows.add(row);
        }
        bindQueueCovers(activity, rows, controller.queue());
        selectToggle.setOnClickListener(v -> {
            HapticsManager.tap(v);
            selectionMode[0] = !selectionMode[0];
            if (!selectionMode[0]) {
                selected.clear();
            }
            selectToggle.setText(selectionMode[0]
                    ? R.string.audio_queue_done : R.string.audio_queue_select);
            selectionBar.setVisibility(selectionMode[0] ? View.VISIBLE : View.GONE);
            actions.setVisibility(selectionMode[0] ? View.GONE : View.VISIBLE);
            renderRows(activity, rows, controller, selected, selectionMode[0],
                    selectedCount, addSelected);
        });

        selectAll.setOnClickListener(v -> {
            if (selected.size() == controller.queue().size()) {
                selected.clear();
            } else {
                for (int i = 0; i < controller.queue().size(); i++) {
                    selected.add(i);
                }
            }
            renderRows(activity, rows, controller, selected, true,
                    selectedCount, addSelected);
        });

        clearSelection.setOnClickListener(v -> {
            if (selected.isEmpty()) {
                return;
            }
            selected.clear();
            renderRows(activity, rows, controller, selected, true,
                    selectedCount, addSelected);
        });

        addSelected.setOnClickListener(v -> {
            if (selected.isEmpty()) {
                return;
            }
            List<Long> ids = new ArrayList<>(selected.size());
            for (Integer index : selected) {
                if (index >= 0 && index < controller.queue().size()) {
                    ids.add(controller.queue().get(index).id);
                }
            }
            HapticsManager.tap(v);
            PlaylistManager.addTracks(activity, ids,
                    albumId > 0L && albumName != null ? albumName : "", root);
            selected.clear();
            selectionMode[0] = false;
            selectToggle.setText(R.string.audio_queue_select);
            selectionBar.setVisibility(View.GONE);
            actions.setVisibility(View.VISIBLE);
            renderRows(activity, rows, controller, selected, false,
                    selectedCount, addSelected);
        });

        int wDp = WindowLayoutMetrics.screenWidthDp(activity);
        int hDp = WindowLayoutMetrics.screenHeightDp(activity);
        boolean compactLand = WindowLayoutMetrics.isCompactLandscape(wDp, hDp);
        boolean twoPane = WindowLayoutMetrics.useTwoPaneSheet(wDp, hDp);
        View sheetContent = root;
        if (twoPane) {
            // 宽屏 / 横屏双栏面板（Spotify / M3 Adaptive 范式）：左栏播控 + 右栏独立全高队列，彻底消除嵌套滚动并成倍提升可见曲目数
            View[] leftViews = {header, seekBar, timeRow, controls, status, actionSlot};
            for (View lv : leftViews) {
                if (lv.getParent() instanceof ViewGroup) {
                    ((ViewGroup) lv.getParent()).removeView(lv);
                }
            }
            if (queueHeader.getParent() instanceof ViewGroup) {
                ((ViewGroup) queueHeader.getParent()).removeView(queueHeader);
            }
            if (scroll.getParent() instanceof ViewGroup) {
                ((ViewGroup) scroll.getParent()).removeView(scroll);
            }
            int paneH = dp(activity, WindowLayoutMetrics.twoPaneSheetContentHeightDp(hDp, 100, 24, compactLand, 460));
            float leftWeight = WindowLayoutMetrics.audioSheetLeftWeight(WindowLayoutMetrics.twoPaneSheetMaxWidthDp(wDp));
            float rightWeight = Math.max(0.45f, 1f - leftWeight);

            LinearLayout twoPaneRow = new LinearLayout(activity);
            twoPaneRow.setOrientation(LinearLayout.HORIZONTAL);
            LinearLayout.LayoutParams rowLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, paneH);
            rowLp.topMargin = dp(activity, 4);

            NestedScrollView leftScroll = new NestedScrollView(activity);
            leftScroll.setOverScrollMode(View.OVER_SCROLL_NEVER);
            LinearLayout leftCol = new LinearLayout(activity);
            leftCol.setOrientation(LinearLayout.VERTICAL);
            leftCol.setPadding(0, 0, dp(activity, 12), dp(activity, 8));
            for (View lv : leftViews) {
                leftCol.addView(lv);
            }
            leftScroll.addView(leftCol, new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            twoPaneRow.addView(leftScroll, new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.MATCH_PARENT, leftWeight));

            View vDiv = new View(activity);
            vDiv.setBackgroundColor(MaterialColors.getColor(
                    vDiv, com.google.android.material.R.attr.colorOutlineVariant));
            twoPaneRow.addView(vDiv, new LinearLayout.LayoutParams(
                    Math.max(1, dp(activity, 1)), ViewGroup.LayoutParams.MATCH_PARENT));

            LinearLayout rightCol = new LinearLayout(activity);
            rightCol.setOrientation(LinearLayout.VERTICAL);
            rightCol.setPadding(dp(activity, 12), 0, 0, 0);
            queueHeader.setPadding(0, 0, 0, dp(activity, 6));
            rightCol.addView(queueHeader, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            scroll.setNestedScrollingEnabled(true);
            rightCol.addView(scroll, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
            twoPaneRow.addView(rightCol, new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.MATCH_PARENT, rightWeight));

            root.addView(twoPaneRow, rowLp);
        }
        dialog.setContentView(sheetContent);
        CouiStyleHelper.applyBottomSheetChrome(dialog, sheetContent);
        if (twoPane) {
            dialog.getBehavior().setMaxWidth(
                    dp(activity, WindowLayoutMetrics.twoPaneSheetMaxWidthDp(wDp)));
        }
        BottomSheetBehavior<?> behavior = dialog.getBehavior();
        behavior.setSkipCollapsed(true);
        behavior.setState(BottomSheetBehavior.STATE_EXPANDED);

        final boolean[] dragging = {false};
        seekBar.setOnSeekListener(new SpectrumSeekBar.OnSeekListener() {
            @Override
            public void onSeekStart() {
                dragging[0] = true;
            }

            @Override
            public void onSeekChanged(long positionMs) {
                position.setText(format((int) positionMs));
            }

            @Override
            public void onSeekEnd(long positionMs) {
                dragging[0] = false;
                controller.seekTo((int) positionMs);
            }
        });

        // 记录上一帧渲染的曲目 id，用于区分「切歌」与普通状态刷新
        final long[] lastTrackId = {0L};
        // 记录已发起波形解析的音频地址，避免同一次播放重复解码
        final String[] lastWaveformUrl = {""};
        AudioPreviewController.Listener listener = new AudioPreviewController.Listener() {
            @Override
            public void onAudioStateChanged() {
                AudioPreviewController.Track track = controller.current();
                if (track != null) {
                    // 用曲目 id 当波形指纹：换歌时整条波形的轮廓随之变化
                    seekBar.setTrackSeed(track.id);
                    // 解析这首歌的真实响度波形；完成前先用指纹轮廓占位。
                    // 延后 1.5 秒再开始：先让播放器把起始缓冲拿稳，避免解码抢带宽导致开头卡顿
                    String streamUrl = controller.currentUrl();
                    if (!streamUrl.isEmpty() && !streamUrl.equals(lastWaveformUrl[0])) {
                        lastWaveformUrl[0] = streamUrl;
                        // 换歌时停掉上一首还没算完的解析，别让它继续占带宽
                        WaveformAnalyzer.cancel();
                        seekBar.postDelayed(() -> {
                            if (!dialog.isShowing()) {
                                return;
                            }
                            // 延迟期间又切了歌：旧地址已经作废，不用再浪费一次解码
                            if (!streamUrl.equals(controller.currentUrl())) {
                                return;
                            }
                            // 只需要短暂让路：解析是边解码边回报的，越早开始越早看到真波形
                            WaveformAnalyzer.analyze(activity.getApplicationContext(),
                                    track.id, streamUrl, controller.durationMs(),
                                    (id, amplitudes, coverage) -> {
                                        AudioPreviewController.Track now = controller.current();
                                        if (now != null && now.id == id) {
                                            seekBar.setWaveform(amplitudes, coverage);
                                        }
                                    });
                            // 解析失败时不能让呼吸动画一直转：超时就当作「没有真实波形」停掉
                            seekBar.postDelayed(() -> {
                                AudioPreviewController.Track now = controller.current();
                                if (now == null || now.id == track.id) {
                                    seekBar.setAnalyzing(false);
                                }
                            }, 20000L);
                        }, 400L);
                    }
                    title.setText(track.name.isEmpty()
                            ? activity.getString(R.string.unknown_song) : track.name);
                    artist.setText(track.artist.isEmpty()
                            ? activity.getString(R.string.form_unknown_artist) : track.artist);
                    if (CoverLoader.canLoad(track.coverUrl)) {
                        CoverLoader.get().load(cover, track.coverUrl, dp(activity, 56));
                    } else {
                        cover.setTag(null);
                        cover.setImageResource(R.drawable.ic_album_muted);
                    }
                }
                AudioPreviewController.State state = controller.state();
                boolean playing = state == AudioPreviewController.State.PLAYING;
                playIcon.setImageResource(playing ? R.drawable.ic_pause : R.drawable.ic_play_arrow);
                playWrap.setContentDescription(activity.getString(
                        playing ? R.string.audio_pause : R.string.audio_play));
                boolean multi = controller.queue().size() > 1;
                setControlEnabled(prev, multi);
                setControlEnabled(next, multi);
                // 加载中：让进度条内部变成流动频谱，不再另起转圈与「正在加载」文字
                seekBar.setLoading(state == AudioPreviewController.State.LOADING);
                if (state == AudioPreviewController.State.ERROR) {
                    status.setText(activity.getString(R.string.audio_error,
                            controller.error()));
                    status.setTextColor(MaterialColors.getColor(status,
                            androidx.appcompat.R.attr.colorError));
                } else if (!controller.notice().isEmpty()) {
                    status.setText(controller.notice());
                    status.setTextColor(MaterialColors.getColor(status,
                            androidx.appcompat.R.attr.colorPrimary));
                } else {
                    status.setText("");
                }
                int durationMs = controller.durationMs();
                seekBar.setProgress(controller.positionMs(), durationMs);
                duration.setText(format(durationMs));
                renderRows(activity, rows, controller, selected, selectionMode[0],
                        selectedCount, addSelected);
                // 切歌后把当前行滚进视口：长专辑里点「下一曲」时高亮可能已经跑出屏幕
                AudioPreviewController.Track current = controller.current();
                int currentIndex = controller.index();
                if (current != null && current.id != lastTrackId[0]
                        && !selectionMode[0]
                        && currentIndex >= 0 && currentIndex < rows.size()) {
                    lastTrackId[0] = current.id;
                    final View target = rows.get(currentIndex).root;
                    target.post(() -> target.requestRectangleOnScreen(
                            new android.graphics.Rect(0, 0, target.getWidth(), target.getHeight()),
                            true));
                }
            }

            @Override
            public void onAudioProgress(int positionMs, int durationMs) {
                if (!dragging[0]) {
                    position.setText(format(positionMs));
                    seekBar.setProgress(positionMs, durationMs);
                }
                duration.setText(format(durationMs));
            }
        };
        controller.addListener(listener);
        dialog.setOnDismissListener(d -> {
            if (currentDialogRef != null && currentDialogRef.get() == dialog) {
                currentDialogRef = null;
                markCurrentReplaced = null;
            }
            controller.removeListener(listener);
            WaveformAnalyzer.cancel();
            if (replaced[0]) {
                return;
            }
            boolean keepPlaying = ClassicMiniPlayerCoordinator.handleSheetDismissed(
                    explicitStop[0], controller.state(), controller.current() != null);
            if (!keepPlaying) {
                ClassicMiniPlayerCoordinator.stopAndClear(controller);
            }
        });

        // 底部导航栏 Insets：内容底边至少留 16dp，避免按钮贴住手势条
        ViewCompat.setOnApplyWindowInsetsListener(root, (v, insets) -> {
            int bottom = insets.getInsets(WindowInsetsCompat.Type.navigationBars()).bottom;
            v.setPadding(pad, v.getPaddingTop(), pad, Math.max(pad, bottom));
            return insets;
        });

        dialog.show();
        currentDialogRef = new java.lang.ref.WeakReference<>(dialog);
        // 队列高度按「剩余空间」决定：头部与底部按钮先占位，剩下的都给列表，
        // 避免底部按钮被顶出抽屉而被垂直截断
        if (!twoPane && !compactLand) {
            SheetChrome.fitScrollHeightReserving(activity, root, scroll, queueList, 0.9f, 56);
        }
        root.post(listener::onAudioStateChanged);
    }

    // ------------------------------------------------------------------

    /** 队列行：封面 + 标题/艺人 + 状态或勾选，当前曲目用轻量背景强调。 */
    private static final class QueueRow {
        View root;
        ShapeableImageView cover;
        TextView title;
        TextView artist;
        TextView status;
        MaterialCheckBox check;
    }

    private static QueueRow createQueueRow(Context context) {
        QueueRow row = new QueueRow();
        LinearLayout box = new LinearLayout(context);
        box.setOrientation(LinearLayout.HORIZONTAL);
        box.setGravity(Gravity.CENTER_VERTICAL);
        int v = dp(context, 8);
        int h = dp(context, 6);
        box.setPadding(h, v, h, v);
        row.root = box;

        ShapeableImageView cover = new ShapeableImageView(context);
        cover.setImageResource(R.drawable.ic_album_muted);
        cover.setScaleType(ImageView.ScaleType.CENTER_CROP);
        cover.setShapeAppearanceModel(new com.google.android.material.shape.ShapeAppearanceModel
                .Builder().setAllCornerSizes(dp(context, 10)).build());
        int size = dp(context, 40);
        box.addView(cover, new LinearLayout.LayoutParams(size, size));
        row.cover = cover;

        LinearLayout texts = new LinearLayout(context);
        texts.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams textsLp = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        textsLp.leftMargin = dp(context, 12);
        box.addView(texts, textsLp);

        TextView title = new TextView(context);
        title.setTextAppearance(com.google.android.material.R.style
                .TextAppearance_Material3_BodyLarge);
        title.setMaxLines(3);
        title.setEllipsize(android.text.TextUtils.TruncateAt.END);
        texts.addView(title);
        row.title = title;

        TextView artist = new TextView(context);
        artist.setTextAppearance(com.google.android.material.R.style
                .TextAppearance_Material3_BodySmall);
        artist.setMaxLines(2);
        artist.setEllipsize(android.text.TextUtils.TruncateAt.END);
        texts.addView(artist);
        row.artist = artist;

        // 固定行尾 56dp 宽度占位槽，切换多选复选框与「播放中」标签时左侧曲名宽度零跳变
        FrameLayout trailingSlot = new FrameLayout(context);
        LinearLayout.LayoutParams trailingLp = new LinearLayout.LayoutParams(
                dp(context, 56), ViewGroup.LayoutParams.WRAP_CONTENT);
        trailingLp.leftMargin = dp(context, 8);
        box.addView(trailingSlot, trailingLp);

        TextView status = new TextView(context);
        status.setTextAppearance(com.google.android.material.R.style
                .TextAppearance_Material3_LabelSmall);
        status.setText(R.string.audio_playing);
        status.setVisibility(View.GONE);
        trailingSlot.addView(status, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.END | Gravity.CENTER_VERTICAL));
        row.status = status;

        MaterialCheckBox check = new MaterialCheckBox(context);
        check.setClickable(false);
        check.setFocusable(false);
        check.setVisibility(View.GONE);
        trailingSlot.addView(check, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.END | Gravity.CENTER_VERTICAL));
        row.check = check;
        return row;
    }

    /**
     * 填充队列行的曲名 / 艺人 / 封面。
     *
     * <p>只在建立队列时执行一次：切歌与多选只改高亮，不重复请求封面。
     */
    private static void bindQueueCovers(Context context, List<QueueRow> rows,
                                        List<AudioPreviewController.Track> queue) {
        for (int i = 0; i < rows.size() && i < queue.size(); i++) {
            AudioPreviewController.Track track = queue.get(i);
            QueueRow row = rows.get(i);
            row.title.setText(track.name.isEmpty()
                    ? context.getString(R.string.unknown_song) : track.name);
            row.artist.setText(track.artist.isEmpty()
                    ? context.getString(R.string.form_unknown_artist) : track.artist);
            if (CoverLoader.canLoad(track.coverUrl)) {
                CoverLoader.get().load(row.cover, track.coverUrl, dp(context, 40));
            } else {
                row.cover.setTag(null);
                row.cover.setImageResource(R.drawable.ic_album_muted);
            }
        }
    }

    private static void toggleSelection(Set<Integer> selected, int index) {
        if (!selected.remove(index)) {
            selected.add(index);
        }
    }

    /** 统一刷新队列行的视觉：当前曲目 > 已勾选 > 普通。 */
    private static void renderRows(Context context, List<QueueRow> rows,
                                   AudioPreviewController controller, Set<Integer> selected,
                                   boolean selectionMode, TextView selectedCount,
                                   MaterialButton addSelected) {
        int current = controller.index();
        int primary = rows.isEmpty() ? 0
                : MaterialColors.getColor(rows.get(0).root, androidx.appcompat.R.attr.colorPrimary);
        for (int i = 0; i < rows.size(); i++) {
            QueueRow row = rows.get(i);
            boolean playing = i == current;
            boolean checked = selected.contains(i);
            row.title.setTextColor(playing ? primary
                    : MaterialColors.getColor(row.root,
                    com.google.android.material.R.attr.colorOnSurface));
            row.artist.setTextColor(MaterialColors.getColor(row.root,
                    com.google.android.material.R.attr.colorOnSurfaceVariant));
            row.check.setVisibility(selectionMode ? View.VISIBLE : View.GONE);
            row.check.setChecked(checked);
            row.status.setVisibility(playing && !selectionMode ? View.VISIBLE : View.GONE);
            if (checked) {
                // 选中底色用 60% 的 secondaryContainer：整列勾选时不会变成一整块深色，
                // 仍能分出每一行的边界
                android.graphics.drawable.GradientDrawable bg =
                        new android.graphics.drawable.GradientDrawable();
                bg.setCornerRadius(dp(context, 12));
                bg.setColor(androidx.core.graphics.ColorUtils.setAlphaComponent(
                        MaterialColors.getColor(row.root,
                                com.google.android.material.R.attr.colorSecondaryContainer), 0x99));
                row.root.setBackground(bg);
            } else if (playing) {
                row.root.setBackground(SheetChrome.rounded(row.root,
                        com.google.android.material.R.attr.colorSurfaceContainerHighest, 12));
            } else {
                row.root.setBackgroundResource(selectableItemBackground(context));
            }
        }
        if (selectedCount != null) {
            // 多选时把标题换成已选数量，退出后恢复「播放列表」
            selectedCount.setText(selectionMode
                    ? context.getString(R.string.audio_queue_selected, selected.size())
                    : context.getString(R.string.audio_queue));
        }
        if (addSelected != null) {
            addSelected.setEnabled(!selected.isEmpty());
            addSelected.setText(context.getString(R.string.audio_add_selected_to_playlist, selected.size()));
        }
    }


    /** 评论入口：来自专辑时让用户明确选专辑评论还是当前曲目的单曲评论。 */
    private static void openComments(Activity activity, AudioPreviewController controller,
                                     long albumId, String albumName) {
        AudioPreviewController.Track track = controller.current();
        if (track == null) {
            return;
        }
        if (albumId > 0L) {
            String name = albumName == null || albumName.trim().isEmpty()
                    ? activity.getString(R.string.unknown_song) : albumName;
            OptionSheet.show(activity,
                    activity.getString(R.string.audio_comment_pick_title),
                    new CharSequence[]{
                            activity.getString(R.string.audio_comment_song, track.name),
                            activity.getString(R.string.audio_comment_album, name)},
                    new CharSequence[]{
                            activity.getString(R.string.audio_comment_song_desc),
                            activity.getString(R.string.audio_comment_album_desc)},
                    which -> {
                        if (which == 0) {
                            CommentSheet.show(activity, false, track.id, track.name);
                        } else {
                            CommentSheet.show(activity, true, albumId, name);
                        }
                    });
            return;
        }
        CommentSheet.show(activity, false, track.id, track.name);
    }

    /**
     * 次级操作按钮：tonal 风格（secondaryContainer），比主色实心按钮轻，
     * 避免「加入歌单 / 查看评论」在播放器里抢走播放键的视觉重心。
     */
    private static MaterialButton tonalButton(Activity activity, View token,
                                              int textRes, int iconRes) {
        MaterialButton button = new MaterialButton(activity);
        button.setText(textRes);
        button.setMaxLines(2);
        button.setEllipsize(android.text.TextUtils.TruncateAt.END);
        button.setIconResource(iconRes);
        button.setIconGravity(MaterialButton.ICON_GRAVITY_TEXT_START);
        button.setIconPadding(dp(activity, 5));
        button.setIconSize(dp(activity, 16));
        int fg = MaterialColors.getColor(token,
                com.google.android.material.R.attr.colorOnSecondaryContainer);
        button.setBackgroundTintList(android.content.res.ColorStateList.valueOf(
                MaterialColors.getColor(token,
                        com.google.android.material.R.attr.colorSecondaryContainer)));
        button.setTextColor(fg);
        button.setIconTint(android.content.res.ColorStateList.valueOf(fg));
        button.setInsetTop(0);
        button.setInsetBottom(0);
        button.setMinHeight(0);
        button.setMinimumHeight(dp(activity, 40));
        button.setPadding(dp(activity, 6), 0, dp(activity, 6), 0);
        return button;
    }

    private static void setControlEnabled(ImageButton button, boolean enabled) {
        if (button == null) {
            return;
        }
        button.setEnabled(enabled);
        button.setAlpha(enabled ? 1f : 0.38f);
    }

    private static ImageButton iconButton(Context context, int icon, String description) {
        ImageButton button = new ImageButton(context);
        button.setImageResource(icon);
        button.setBackgroundResource(selectableBorderless(context));
        button.setContentDescription(description);
        // 图标随主题取色：原先固定白色，浅色模式下几乎看不见
        androidx.core.widget.ImageViewCompat.setImageTintList(button,
                android.content.res.ColorStateList.valueOf(
                        MaterialColors.getColor(button,
                                com.google.android.material.R.attr.colorOnSurface)));
        return button;
    }

    private static int selectableBorderless(Context context) {
        android.util.TypedValue value = new android.util.TypedValue();
        if (context.getTheme().resolveAttribute(
                android.R.attr.selectableItemBackgroundBorderless, value, true)) {
            return value.resourceId;
        }
        return Color.TRANSPARENT;
    }

    private static int selectableItemBackground(Context context) {
        android.util.TypedValue value = new android.util.TypedValue();
        if (context.getTheme().resolveAttribute(
                android.R.attr.selectableItemBackground, value, true)) {
            return value.resourceId;
        }
        return Color.TRANSPARENT;
    }

    private static String format(int ms) {
        int total = Math.max(0, ms) / 1000;
        return String.format(java.util.Locale.US, "%d:%02d", total / 60, total % 60);
    }

    private static int dp(Context context, int value) {
        return Math.round(value * context.getResources().getDisplayMetrics().density);
    }
}
