package com.auramusic.wiki.classic;

import android.app.Activity;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.drawable.GradientDrawable;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.widget.ImageViewCompat;
import androidx.core.widget.NestedScrollView;

import com.google.android.material.bottomsheet.BottomSheetBehavior;
import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.card.MaterialCardView;
import com.google.android.material.color.MaterialColors;
import com.google.android.material.divider.MaterialDivider;

import java.lang.ref.WeakReference;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * 批量收藏队列与记录抽屉（Classic MD3 BottomSheetDialog + COUI 路由）。
 *
 * <p>数据100%来源于 {@link CollectionBatchStore} 与 {@link PlaylistManager}：
 * <ul>
 *   <li>COUI 风格下直接路由至 {@code CouiBusinessSheets.showCollectionQueue(activity)}；</li>
 *   <li>Classic 下实时监听批次变更与忙碌状态，支持整批续传/重试、展开查看逐曲状态与错误原因、
 *       单条曲目重试、清理已完成以及删除单条批次记录。</li>
 * </ul>
 */
public final class CollectionQueueSheet {

    private static final int AUTO_EXPAND_ITEM_LIMIT = 10;

    @Nullable
    private static WeakReference<BottomSheetDialog> activeDialogRef;
    @Nullable
    private static WeakReference<Activity> activeActivityRef;

    private CollectionQueueSheet() {
    }

    public static void show(Activity activity) {
        if (activity == null || activity.isFinishing() || activity.isDestroyed()) {
            return;
        }
        if (AppearanceManager.isCoui(activity)) {
            CouiBusinessSheets.showCollectionQueue(activity);
            return;
        }
        BottomSheetDialog existingDialog = activeDialogRef == null ? null : activeDialogRef.get();
        Activity existingActivity = activeActivityRef == null ? null : activeActivityRef.get();
        if (existingDialog != null && existingDialog.isShowing() && existingActivity == activity) {
            return;
        }

        BottomSheetDialog dialog = new BottomSheetDialog(activity);
        activeDialogRef = new WeakReference<>(dialog);
        activeActivityRef = new WeakReference<>(activity);
        LinearLayout root = new LinearLayout(activity);
        root.setOrientation(LinearLayout.VERTICAL);
        int pad = dp(activity, 16);
        root.setPadding(pad, dp(activity, 4), pad, dp(activity, 16));

        SheetChrome.addDragHandle(activity, root);

        // ---------- 顶栏：标题 + 副标题 + 清理已完成 ----------
        LinearLayout header = new LinearLayout(activity);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        root.addView(header);

        LinearLayout titleBox = new LinearLayout(activity);
        titleBox.setOrientation(LinearLayout.VERTICAL);

        TextView tvTitle = new TextView(activity);
        tvTitle.setText(R.string.m2_queue_title);
        tvTitle.setTextAppearance(com.google.android.material.R.style
                .TextAppearance_Material3_TitleMedium);
        tvTitle.setTextColor(MaterialColors.getColor(tvTitle,
                com.google.android.material.R.attr.colorOnSurface));
        titleBox.addView(tvTitle);

        TextView tvSubtitle = new TextView(activity);
        tvSubtitle.setText(R.string.m2_queue_subtitle);
        tvSubtitle.setTextAppearance(com.google.android.material.R.style
                .TextAppearance_Material3_BodySmall);
        tvSubtitle.setTextColor(MaterialColors.getColor(tvSubtitle,
                com.google.android.material.R.attr.colorOnSurfaceVariant));
        LinearLayout.LayoutParams subLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT);
        subLp.topMargin = dp(activity, 2);
        titleBox.addView(tvSubtitle, subLp);

        LinearLayout.LayoutParams titleBoxLp = new LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        titleBoxLp.setMarginEnd(dp(activity, 8));
        header.addView(titleBox, titleBoxLp);

        MaterialButton btnClearCompleted = new MaterialButton(
                activity, null, androidx.appcompat.R.attr.borderlessButtonStyle);
        btnClearCompleted.setText(R.string.m2_queue_clear_completed);
        btnClearCompleted.setIconResource(R.drawable.ic_delete_sweep);
        btnClearCompleted.setIconGravity(MaterialButton.ICON_GRAVITY_TEXT_START);
        btnClearCompleted.setIconPadding(dp(activity, 4));
        btnClearCompleted.setIconSize(dp(activity, 16));
        btnClearCompleted.setInsetTop(0);
        btnClearCompleted.setInsetBottom(0);
        btnClearCompleted.setMinHeight(0);
        btnClearCompleted.setMinimumHeight(dp(activity, 36));
        header.addView(btnClearCompleted);

        // ---------- 状态 2：全局执行中横幅 ----------
        LinearLayout runningBanner = buildRunningBanner(activity);
        runningBanner.setVisibility(View.GONE);
        root.addView(runningBanner);

        // ---------- 主体滚动列表 ----------
        NestedScrollView scroll = new NestedScrollView(activity);
        LinearLayout.LayoutParams scrollLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f);
        scrollLp.topMargin = dp(activity, 10);
        root.addView(scroll, scrollLp);

        LinearLayout list = new LinearLayout(activity);
        list.setOrientation(LinearLayout.VERTICAL);
        scroll.addView(list, new NestedScrollView.LayoutParams(
                NestedScrollView.LayoutParams.MATCH_PARENT,
                NestedScrollView.LayoutParams.WRAP_CONTENT));

        final Map<String, Boolean> expandedMap = new HashMap<>();
        final int wDp = WindowLayoutMetrics.screenWidthDp(activity);
        final int hDp = WindowLayoutMetrics.screenHeightDp(activity);
        final boolean twoPane = WindowLayoutMetrics.useTwoPaneSheet(wDp, hDp);
        final float maxFraction = twoPane ? 0.86f : 0.78f;

        final Runnable[] renderRef = new Runnable[1];
        renderRef[0] = () -> {
            if (!dialog.isShowing() || activity.isFinishing() || activity.isDestroyed()) {
                return;
            }
            List<CollectionBatchStore.CollectionBatch> batches =
                    CollectionBatchStore.listBatches(activity);
            boolean busy = PlaylistManager.isBusy() || hasRunningBatch(batches);
            runningBanner.setVisibility(busy ? View.VISIBLE : View.GONE);

            list.removeAllViews();
            if (batches.isEmpty()) {
                addEmptyState(activity, list);
            } else {
                for (int i = 0; i < batches.size(); i++) {
                    CollectionBatchStore.CollectionBatch batch = batches.get(i);
                    boolean expanded = resolveExpanded(expandedMap, batch);
                    MaterialCardView card = buildBatchCard(
                            activity,
                            root,
                            batch,
                            busy,
                            expanded,
                            () -> {
                                expandedMap.put(batch.batchId, !expanded);
                                renderRef[0].run();
                            },
                            () -> {
                                if (CollectionBatchStore.deleteBatch(activity, batch.batchId)) {
                                    expandedMap.remove(batch.batchId);
                                    Feedback.show(root, R.string.m2_queue_deleted_batch);
                                    renderRef[0].run();
                                }
                            });
                    LinearLayout.LayoutParams cardLp = new LinearLayout.LayoutParams(
                            LinearLayout.LayoutParams.MATCH_PARENT,
                            LinearLayout.LayoutParams.WRAP_CONTENT);
                    if (i < batches.size() - 1) {
                        cardLp.bottomMargin = dp(activity, 10);
                    }
                    list.addView(card, cardLp);
                }
            }
            SheetChrome.fitScrollHeightReserving(activity, root, scroll, list, maxFraction, 120);
        };

        btnClearCompleted.setOnClickListener(v -> {
            HapticsManager.tap(v);
            int removed = CollectionBatchStore.clearCompleted(activity);
            if (removed > 0) {
                Feedback.show(root, activity.getString(R.string.m2_queue_cleared_completed, removed));
                renderRef[0].run();
            } else {
                Feedback.show(root, R.string.m2_queue_no_completed);
            }
        });

        dialog.setContentView(root);
        CouiStyleHelper.applyBottomSheetChrome(dialog, root);
        if (twoPane) {
            dialog.getBehavior().setMaxWidth(
                    dp(activity, WindowLayoutMetrics.twoPaneSheetMaxWidthDp(wDp)));
        }
        SheetChrome.applyBottomInset(root, 16);
        BottomSheetBehavior<?> behavior = dialog.getBehavior();
        behavior.setSkipCollapsed(true);
        behavior.setState(BottomSheetBehavior.STATE_EXPANDED);

        final CollectionBatchStore.Listener batchListener = () -> {
            if (dialog.isShowing() && !activity.isFinishing() && !activity.isDestroyed()) {
                renderRef[0].run();
            }
        };
        final PlaylistManager.BusyListener busyListener = busy -> {
            if (dialog.isShowing() && !activity.isFinishing() && !activity.isDestroyed()) {
                renderRef[0].run();
            }
        };

        dialog.setOnDismissListener(d -> {
            CollectionBatchStore.removeListener(batchListener);
            PlaylistManager.removeBusyListener(busyListener);
            if (activeDialogRef != null && activeDialogRef.get() == dialog) {
                activeDialogRef = null;
                activeActivityRef = null;
            }
        });

        CollectionBatchStore.addListener(batchListener);
        PlaylistManager.addBusyListener(busyListener);

        dialog.show();
        renderRef[0].run();
    }

    private static boolean hasRunningBatch(
            @NonNull List<CollectionBatchStore.CollectionBatch> batches) {
        for (CollectionBatchStore.CollectionBatch batch : batches) {
            if (batch.status == CollectionBatchStore.BatchStatus.RUNNING) {
                return true;
            }
        }
        return false;
    }

    private static boolean resolveExpanded(
            @NonNull Map<String, Boolean> expandedMap,
            @NonNull CollectionBatchStore.CollectionBatch batch) {
        Boolean saved = expandedMap.get(batch.batchId);
        if (saved != null) {
            return saved;
        }
        boolean hasActionable = batch.failedCount() > 0 || batch.pendingCount() > 0;
        boolean autoExpand = hasActionable && batch.items.size() <= AUTO_EXPAND_ITEM_LIMIT;
        expandedMap.put(batch.batchId, autoExpand);
        return autoExpand;
    }

    private static LinearLayout buildRunningBanner(Context context) {
        LinearLayout banner = new LinearLayout(context);
        banner.setOrientation(LinearLayout.HORIZONTAL);
        banner.setGravity(Gravity.CENTER_VERTICAL);
        banner.setBackground(SheetChrome.rounded(
                banner, com.google.android.material.R.attr.colorPrimaryContainer, 12));
        int hPad = dp(context, 12);
        int vPad = dp(context, 10);
        banner.setPadding(hPad, vPad, hPad, vPad);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(context, 8);
        banner.setLayoutParams(lp);

        ProgressBar progress = new ProgressBar(context);
        progress.setIndeterminate(true);
        int size = dp(context, 18);
        LinearLayout.LayoutParams pLp = new LinearLayout.LayoutParams(size, size);
        pLp.setMarginEnd(dp(context, 10));
        banner.addView(progress, pLp);

        TextView text = new TextView(context);
        text.setText(R.string.m2_queue_running_banner);
        text.setTextAppearance(com.google.android.material.R.style
                .TextAppearance_Material3_BodySmall);
        text.setTextColor(MaterialColors.getColor(text,
                com.google.android.material.R.attr.colorOnPrimaryContainer));
        banner.addView(text, new LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        return banner;
    }

    private static void addEmptyState(Context context, LinearLayout list) {
        LinearLayout box = new LinearLayout(context);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setGravity(Gravity.CENTER_HORIZONTAL);
        box.setPadding(dp(context, 20), dp(context, 36), dp(context, 20), dp(context, 36));

        ImageView icon = new ImageView(context);
        icon.setImageResource(R.drawable.ic_library_music);
        ImageViewCompat.setImageTintList(icon, ColorStateList.valueOf(MaterialColors.getColor(
                icon, com.google.android.material.R.attr.colorOnSurfaceVariant)));
        int iconSize = dp(context, 40);
        box.addView(icon, new LinearLayout.LayoutParams(iconSize, iconSize));

        TextView title = new TextView(context);
        title.setText(R.string.m2_queue_empty_title);
        title.setGravity(Gravity.CENTER);
        title.setTextAppearance(com.google.android.material.R.style
                .TextAppearance_Material3_TitleSmall);
        title.setTextColor(MaterialColors.getColor(title,
                com.google.android.material.R.attr.colorOnSurface));
        LinearLayout.LayoutParams tLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT);
        tLp.topMargin = dp(context, 12);
        box.addView(title, tLp);

        TextView desc = new TextView(context);
        desc.setText(R.string.m2_queue_empty_desc);
        desc.setGravity(Gravity.CENTER);
        desc.setTextAppearance(com.google.android.material.R.style
                .TextAppearance_Material3_BodySmall);
        desc.setTextColor(MaterialColors.getColor(desc,
                com.google.android.material.R.attr.colorOnSurfaceVariant));
        LinearLayout.LayoutParams dLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT);
        dLp.topMargin = dp(context, 6);
        box.addView(desc, dLp);

        list.addView(box);
    }

    private static MaterialCardView buildBatchCard(
            Activity activity,
            View feedbackRoot,
            CollectionBatchStore.CollectionBatch batch,
            boolean busy,
            boolean expanded,
            Runnable onToggleExpand,
            Runnable onDelete) {
        MaterialCardView card = new MaterialCardView(activity);
        card.setCardBackgroundColor(MaterialColors.getColor(card,
                com.google.android.material.R.attr.colorSurfaceContainerHigh));
        card.setRadius(dp(activity, 16));
        card.setCardElevation(0f);
        card.setStrokeWidth(0);

        LinearLayout inner = new LinearLayout(activity);
        inner.setOrientation(LinearLayout.VERTICAL);
        int pad = dp(activity, 14);
        inner.setPadding(pad, pad, pad, dp(activity, 10));
        card.addView(inner, new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));

        // 顶部：对象名称 + 时间 + 状态徽标
        LinearLayout topRow = new LinearLayout(activity);
        topRow.setOrientation(LinearLayout.HORIZONTAL);
        topRow.setGravity(Gravity.CENTER_VERTICAL);
        inner.addView(topRow);

        LinearLayout titleCol = new LinearLayout(activity);
        titleCol.setOrientation(LinearLayout.VERTICAL);

        TextView tvTarget = new TextView(activity);
        String targetTitle = batch.targetName.isEmpty()
                ? activity.getString(R.string.m2_default_target_name)
                : batch.targetName;
        tvTarget.setText(targetTitle);
        tvTarget.setTextAppearance(com.google.android.material.R.style
                .TextAppearance_Material3_TitleSmall);
        tvTarget.setTextColor(MaterialColors.getColor(tvTarget,
                com.google.android.material.R.attr.colorOnSurface));
        tvTarget.setMaxLines(2);
        tvTarget.setEllipsize(TextUtils.TruncateAt.END);
        titleCol.addView(tvTarget);

        long timeMs = batch.updatedAt > 0L ? batch.updatedAt : batch.createdAt;
        if (timeMs > 0L) {
            TextView tvTime = new TextView(activity);
            tvTime.setText(new SimpleDateFormat("MM-dd HH:mm", Locale.getDefault())
                    .format(new Date(timeMs)));
            tvTime.setTextAppearance(com.google.android.material.R.style
                    .TextAppearance_Material3_BodySmall);
            tvTime.setTextColor(MaterialColors.getColor(tvTime,
                    com.google.android.material.R.attr.colorOnSurfaceVariant));
            titleCol.addView(tvTime);
        }

        LinearLayout.LayoutParams tcLp = new LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        tcLp.setMarginEnd(dp(activity, 8));
        topRow.addView(titleCol, tcLp);

        topRow.addView(buildBatchStatusChip(activity, batch.status));

        // 目标歌单摘要
        String targetsSummary = formatTargetsSummary(activity, batch);
        if (!targetsSummary.isEmpty()) {
            TextView tvTargets = new TextView(activity);
            tvTargets.setText(targetsSummary);
            tvTargets.setTextAppearance(com.google.android.material.R.style
                    .TextAppearance_Material3_BodySmall);
            tvTargets.setTextColor(MaterialColors.getColor(tvTargets,
                    com.google.android.material.R.attr.colorOnSurfaceVariant));
            tvTargets.setMaxLines(2);
            tvTargets.setEllipsize(TextUtils.TruncateAt.END);
            LinearLayout.LayoutParams tgLp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT);
            tgLp.topMargin = dp(activity, 6);
            inner.addView(tvTargets, tgLp);
        }

        // 统计计数
        int added = batch.addedCount();
        int duplicate = batch.duplicateCount();
        int failed = batch.failedCount();
        int pending = batch.pendingCount();
        TextView tvCounts = new TextView(activity);
        tvCounts.setText(pending > 0
                ? activity.getString(R.string.m2_batch_counts_with_pending,
                        added, duplicate, failed, pending)
                : activity.getString(R.string.m2_batch_counts,
                        added, duplicate, failed));
        tvCounts.setTextAppearance(com.google.android.material.R.style
                .TextAppearance_Material3_BodySmall);
        tvCounts.setTextColor(MaterialColors.getColor(tvCounts,
                failed > 0
                        ? androidx.appcompat.R.attr.colorError
                        : com.google.android.material.R.attr.colorOnSurfaceVariant));
        LinearLayout.LayoutParams cntLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT);
        cntLp.topMargin = dp(activity, 2);
        inner.addView(tvCounts, cntLp);

        // 操作栏：继续/重试 + 展开/收起 + 删除
        LinearLayout actions = new LinearLayout(activity);
        actions.setOrientation(LinearLayout.HORIZONTAL);
        actions.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams actLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT);
        actLp.topMargin = dp(activity, 8);
        inner.addView(actions, actLp);

        if (batch.isResumable()) {
            boolean resumeLabel = batch.status == CollectionBatchStore.BatchStatus.INTERRUPTED
                    || batch.status == CollectionBatchStore.BatchStatus.PENDING
                    || pending > 0;
            MaterialButton retryBtn = new MaterialButton(activity);
            retryBtn.setText(resumeLabel
                    ? R.string.m2_action_resume_batch
                    : R.string.m2_action_retry_batch);
            int bgAttr = resumeLabel
                    ? androidx.appcompat.R.attr.colorPrimary
                    : com.google.android.material.R.attr.colorSecondaryContainer;
            int fgAttr = resumeLabel
                    ? com.google.android.material.R.attr.colorOnPrimary
                    : com.google.android.material.R.attr.colorOnSecondaryContainer;
            retryBtn.setBackgroundTintList(ColorStateList.valueOf(
                    MaterialColors.getColor(retryBtn, bgAttr)));
            retryBtn.setTextColor(MaterialColors.getColor(retryBtn, fgAttr));
            retryBtn.setTextAppearance(com.google.android.material.R.style
                    .TextAppearance_Material3_LabelMedium);
            retryBtn.setInsetTop(0);
            retryBtn.setInsetBottom(0);
            retryBtn.setMinHeight(0);
            retryBtn.setMinimumHeight(dp(activity, 34));
            retryBtn.setPadding(dp(activity, 12), dp(activity, 4), dp(activity, 12), dp(activity, 4));
            retryBtn.setEnabled(!busy);
            retryBtn.setAlpha(busy ? 0.45f : 1f);
            retryBtn.setOnClickListener(v -> {
                HapticsManager.tap(v);
                PlaylistManager.retryBatch(activity, batch.batchId, feedbackRoot);
            });
            LinearLayout.LayoutParams rLp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT);
            rLp.setMarginEnd(dp(activity, 6));
            actions.addView(retryBtn, rLp);
        }

        if (!batch.items.isEmpty()) {
            MaterialButton toggleBtn = new MaterialButton(
                    activity, null, androidx.appcompat.R.attr.borderlessButtonStyle);
            toggleBtn.setText(expanded
                    ? activity.getString(R.string.m2_batch_collapse_items)
                    : activity.getString(R.string.m2_batch_expand_items, batch.items.size()));
            toggleBtn.setTextAppearance(com.google.android.material.R.style
                    .TextAppearance_Material3_LabelMedium);
            toggleBtn.setInsetTop(0);
            toggleBtn.setInsetBottom(0);
            toggleBtn.setMinHeight(0);
            toggleBtn.setMinimumHeight(dp(activity, 34));
            toggleBtn.setPadding(dp(activity, 8), dp(activity, 4), dp(activity, 8), dp(activity, 4));
            toggleBtn.setOnClickListener(v -> {
                HapticsManager.tap(v);
                onToggleExpand.run();
            });
            actions.addView(toggleBtn);
        }

        View spacer = new View(activity);
        actions.addView(spacer, new LinearLayout.LayoutParams(0, 1, 1f));

        boolean isThisRunning = batch.status == CollectionBatchStore.BatchStatus.RUNNING;
        MaterialButton deleteBtn = new MaterialButton(
                activity, null, androidx.appcompat.R.attr.borderlessButtonStyle);
        deleteBtn.setText(R.string.m2_queue_delete_batch);
        deleteBtn.setTextColor(MaterialColors.getColor(deleteBtn,
                isThisRunning
                        ? com.google.android.material.R.attr.colorOnSurfaceVariant
                        : androidx.appcompat.R.attr.colorError));
        deleteBtn.setTextAppearance(com.google.android.material.R.style
                .TextAppearance_Material3_LabelMedium);
        deleteBtn.setInsetTop(0);
        deleteBtn.setInsetBottom(0);
        deleteBtn.setMinHeight(0);
        deleteBtn.setMinimumHeight(dp(activity, 34));
        deleteBtn.setPadding(dp(activity, 8), dp(activity, 4), dp(activity, 8), dp(activity, 4));
        deleteBtn.setEnabled(!isThisRunning);
        deleteBtn.setAlpha(isThisRunning ? 0.38f : 1f);
        deleteBtn.setOnClickListener(v -> {
            HapticsManager.tap(v);
            onDelete.run();
        });
        actions.addView(deleteBtn);

        // 展开后的逐曲明细
        if (expanded && !batch.items.isEmpty()) {
            MaterialDivider divider = new MaterialDivider(activity);
            LinearLayout.LayoutParams divLp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT);
            divLp.topMargin = dp(activity, 8);
            divLp.bottomMargin = dp(activity, 6);
            inner.addView(divider, divLp);

            boolean showPlaylistName = batch.targets.size() > 1;
            for (int i = 0; i < batch.items.size(); i++) {
                CollectionBatchStore.CollectionItem item = batch.items.get(i);
                View itemRow = buildItemRow(
                        activity, feedbackRoot, batch.batchId, item, showPlaylistName, busy);
                inner.addView(itemRow);
            }
        }

        return card;
    }

    private static View buildItemRow(
            Activity activity,
            View feedbackRoot,
            String batchId,
            CollectionBatchStore.CollectionItem item,
            boolean showPlaylistName,
            boolean busy) {
        LinearLayout row = new LinearLayout(activity);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(0, dp(activity, 6), 0, dp(activity, 6));

        LinearLayout left = new LinearLayout(activity);
        left.setOrientation(LinearLayout.VERTICAL);

        TextView tvTrack = new TextView(activity);
        String trackLabel = item.trackName.isEmpty()
                ? activity.getString(R.string.m2_default_track_name, item.trackId)
                : item.trackName;
        tvTrack.setText(trackLabel);
        tvTrack.setTextAppearance(com.google.android.material.R.style
                .TextAppearance_Material3_BodyMedium);
        tvTrack.setTextColor(MaterialColors.getColor(tvTrack,
                com.google.android.material.R.attr.colorOnSurface));
        tvTrack.setMaxLines(1);
        tvTrack.setEllipsize(TextUtils.TruncateAt.END);
        left.addView(tvTrack);

        if (showPlaylistName && !item.playlistName.isEmpty()) {
            TextView tvPlaylist = new TextView(activity);
            tvPlaylist.setText(item.playlistName);
            tvPlaylist.setTextAppearance(com.google.android.material.R.style
                    .TextAppearance_Material3_BodySmall);
            tvPlaylist.setTextColor(MaterialColors.getColor(tvPlaylist,
                    com.google.android.material.R.attr.colorOnSurfaceVariant));
            tvPlaylist.setMaxLines(1);
            tvPlaylist.setEllipsize(TextUtils.TruncateAt.END);
            left.addView(tvPlaylist);
        }

        if (!item.errorReason.isEmpty()) {
            TextView tvErr = new TextView(activity);
            tvErr.setText(item.errorReason);
            tvErr.setTextAppearance(com.google.android.material.R.style
                    .TextAppearance_Material3_BodySmall);
            tvErr.setTextColor(MaterialColors.getColor(tvErr,
                    item.status == CollectionBatchStore.ItemStatus.FAILED
                            ? androidx.appcompat.R.attr.colorError
                            : com.google.android.material.R.attr.colorOnSurfaceVariant));
            tvErr.setMaxLines(2);
            tvErr.setEllipsize(TextUtils.TruncateAt.END);
            left.addView(tvErr);
        }

        LinearLayout.LayoutParams leftLp = new LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        leftLp.setMarginEnd(dp(activity, 8));
        row.addView(left, leftLp);

        row.addView(buildItemStatusBadge(activity, item.status));

        if (item.isRetryable()) {
            MaterialButton retryItemBtn = new MaterialButton(
                    activity, null, androidx.appcompat.R.attr.borderlessButtonStyle);
            retryItemBtn.setText(R.string.m2_action_retry_item);
            retryItemBtn.setTextAppearance(com.google.android.material.R.style
                    .TextAppearance_Material3_LabelMedium);
            retryItemBtn.setInsetTop(0);
            retryItemBtn.setInsetBottom(0);
            retryItemBtn.setMinHeight(0);
            retryItemBtn.setMinimumHeight(dp(activity, 30));
            retryItemBtn.setMinimumWidth(0);
            retryItemBtn.setMinWidth(0);
            retryItemBtn.setPadding(dp(activity, 8), dp(activity, 2), dp(activity, 4), dp(activity, 2));
            retryItemBtn.setEnabled(!busy);
            retryItemBtn.setAlpha(busy ? 0.38f : 1f);
            retryItemBtn.setOnClickListener(v -> {
                HapticsManager.tap(v);
                PlaylistManager.retryItem(
                        activity, batchId, item.playlistId, item.trackId, feedbackRoot);
            });
            LinearLayout.LayoutParams btnLp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT);
            btnLp.setMarginStart(dp(activity, 4));
            row.addView(retryItemBtn, btnLp);
        }

        return row;
    }

    private static String formatTargetsSummary(
            Context context, CollectionBatchStore.CollectionBatch batch) {
        if (!batch.targets.isEmpty()) {
            String first = batch.targets.get(0).name;
            if (batch.targets.size() == 1) {
                return context.getString(R.string.m2_batch_targets_single, first);
            }
            return context.getString(R.string.m2_batch_targets_multi, first, batch.targets.size());
        }
        if (!batch.items.isEmpty()) {
            String first = batch.items.get(0).playlistName;
            if (!first.isEmpty()) {
                return context.getString(R.string.m2_batch_targets_single, first);
            }
        }
        return "";
    }

    private static TextView buildBatchStatusChip(
            Context context, CollectionBatchStore.BatchStatus status) {
        int textRes;
        int bgAttr;
        int fgAttr;
        switch (status) {
            case PENDING:
                textRes = R.string.m2_status_pending;
                bgAttr = com.google.android.material.R.attr.colorSurfaceContainerHighest;
                fgAttr = com.google.android.material.R.attr.colorOnSurfaceVariant;
                break;
            case RUNNING:
                textRes = R.string.m2_status_running;
                bgAttr = com.google.android.material.R.attr.colorPrimaryContainer;
                fgAttr = com.google.android.material.R.attr.colorOnPrimaryContainer;
                break;
            case INTERRUPTED:
                textRes = R.string.m2_status_interrupted;
                bgAttr = com.google.android.material.R.attr.colorTertiaryContainer;
                fgAttr = com.google.android.material.R.attr.colorOnTertiaryContainer;
                break;
            case COMPLETED:
                textRes = R.string.m2_status_completed;
                bgAttr = com.google.android.material.R.attr.colorSecondaryContainer;
                fgAttr = com.google.android.material.R.attr.colorOnSecondaryContainer;
                break;
            case PARTIAL_FAILED:
                textRes = R.string.m2_status_partial_failed;
                bgAttr = com.google.android.material.R.attr.colorErrorContainer;
                fgAttr = com.google.android.material.R.attr.colorOnErrorContainer;
                break;
            case FAILED:
            default:
                textRes = R.string.m2_status_failed;
                bgAttr = com.google.android.material.R.attr.colorErrorContainer;
                fgAttr = com.google.android.material.R.attr.colorOnErrorContainer;
                break;
        }
        return buildStatusPill(context, textRes, bgAttr, fgAttr);
    }

    private static TextView buildItemStatusBadge(
            Context context, CollectionBatchStore.ItemStatus status) {
        int textRes;
        int bgAttr;
        int fgAttr;
        switch (status) {
            case ADDED:
                textRes = R.string.m2_item_status_added;
                bgAttr = com.google.android.material.R.attr.colorSecondaryContainer;
                fgAttr = com.google.android.material.R.attr.colorOnSecondaryContainer;
                break;
            case DUPLICATE:
                textRes = R.string.m2_item_status_duplicate;
                bgAttr = com.google.android.material.R.attr.colorSurfaceContainerHighest;
                fgAttr = com.google.android.material.R.attr.colorOnSurfaceVariant;
                break;
            case FAILED:
                textRes = R.string.m2_item_status_failed;
                bgAttr = com.google.android.material.R.attr.colorErrorContainer;
                fgAttr = com.google.android.material.R.attr.colorOnErrorContainer;
                break;
            case PENDING:
            default:
                textRes = R.string.m2_item_status_pending;
                bgAttr = com.google.android.material.R.attr.colorTertiaryContainer;
                fgAttr = com.google.android.material.R.attr.colorOnTertiaryContainer;
                break;
        }
        return buildStatusPill(context, textRes, bgAttr, fgAttr);
    }

    private static TextView buildStatusPill(Context context, int textRes, int bgAttr, int fgAttr) {
        TextView chip = new TextView(context);
        chip.setText(textRes);
        chip.setTextAppearance(com.google.android.material.R.style
                .TextAppearance_Material3_LabelSmall);
        chip.setTextColor(MaterialColors.getColor(chip, fgAttr));
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(dp(context, 8));
        bg.setColor(MaterialColors.getColor(chip, bgAttr));
        chip.setBackground(bg);
        chip.setPadding(dp(context, 8), dp(context, 3), dp(context, 8), dp(context, 3));
        return chip;
    }

    private static int dp(Context context, int value) {
        return Math.round(value * context.getResources().getDisplayMetrics().density);
    }
}
