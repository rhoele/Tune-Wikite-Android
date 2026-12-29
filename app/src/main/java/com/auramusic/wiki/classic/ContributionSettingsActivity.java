package com.auramusic.wiki.classic;

import android.content.Intent;
import android.os.Bundle;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.View;
import android.widget.LinearLayout;

import androidx.annotation.Nullable;

import com.google.android.material.appbar.MaterialToolbar;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.color.MaterialColors;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.divider.MaterialDivider;
import com.google.android.material.textfield.TextInputEditText;
import com.google.android.material.textfield.TextInputLayout;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/**
 * 设置二级页：贡献与互动。
 *
 * <p>承载本轮新增的三组配置：
 * <ul>
 *   <li>卡片五种手势分别绑定哪个动作；</li>
 *   <li>加入歌单是「固定歌单」还是「每次选择」；</li>
 *   <li>专辑 / 单曲固定评论文本（点击快捷按钮时直接发布）。</li>
 * </ul>
 * 所有改动即时落库（{@link WikiPrefs}），返回贡献页后无需重启即可生效。
 */
public class ContributionSettingsActivity extends BaseActivity {

    private final Map<ContributionGesture, View> actionRows =
            new EnumMap<>(ContributionGesture.class);
    private View rowPlaylistMode;
    private View rowFixedPlaylist;
    private Md3ListItemView rowCollectionQueue;
    private View rowCommentAlbum;
    private View rowCommentSong;

    private final CollectionBatchStore.Listener queueBatchListener = this::refreshPlaylistRows;
    private final PlaylistManager.BusyListener queueBusyListener = busy -> refreshPlaylistRows();

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_contribution_settings);
        bindToolbar(R.string.contrib_settings_title);

        LinearLayout groupActions = findViewById(R.id.group_actions);
        LinearLayout groupSwipe = findViewById(R.id.group_swipe);
        LinearLayout groupReset = findViewById(R.id.group_reset);
        LinearLayout groupPlaylist = findViewById(R.id.group_playlist);
        LinearLayout groupComments = findViewById(R.id.group_comments);
        LinearLayout groupWhitelist = findViewById(R.id.group_whitelist);

        buildBasicGroup(groupActions);
        buildSwipeGroup(groupSwipe);
        buildResetGroup(groupReset);
        buildPlaylistGroup(groupPlaylist);
        buildCommentGroup(groupComments);

        View whitelist = findViewById(R.id.entry_whitelist);
        if (whitelist != null) {
            whitelist.setOnClickListener(v -> {
                HapticsManager.tap(v);
                startActivity(new Intent(this, WhitelistActivity.class));
            });
        }

        SettingsRows.applyRowStyle(groupActions);
        SettingsRows.applyRowStyle(groupSwipe);
        SettingsRows.applyRowStyle(groupReset);
        SettingsRows.applyRowStyle(groupPlaylist);
        SettingsRows.applyRowStyle(groupComments);
        SettingsRows.applyRowStyle(groupWhitelist);
        SettingsTwoPaneHelper.applyTwoColumn(this, SettingsTwoPaneHelper.findMaxWidthContainer(findViewById(android.R.id.content)), 1140, 8);
    }

    @Override
    protected void onStart() {
        super.onStart();
        CollectionBatchStore.addListener(queueBatchListener);
        PlaylistManager.addBusyListener(queueBusyListener);
        refreshPlaylistRows();
    }

    @Override
    protected void onStop() {
        CollectionBatchStore.removeListener(queueBatchListener);
        PlaylistManager.removeBusyListener(queueBusyListener);
        super.onStop();
    }

    @Override
    protected void onResume() {
        super.onResume();
        refreshActionRows();
        refreshPlaylistRows();
        refreshCommentRows();
    }

    // ------------------------------------------------------------------
    // 卡片快捷操作：基础操作（单击 / 双击 / 长按）
    // ------------------------------------------------------------------

    private void buildBasicGroup(LinearLayout group) {
        if (group == null) {
            return;
        }
        group.removeAllViews();
        addGestureRows(group, ContributionGesture.basicGestures());
    }

    // ------------------------------------------------------------------
    // 卡片快捷操作：恢复默认（独立成行，避免被当成第五种手势）
    // ------------------------------------------------------------------

    private void buildResetGroup(LinearLayout group) {
        if (group == null) {
            return;
        }
        group.removeAllViews();

        Md3ListItemView reset = new Md3ListItemView(this);
        reset.setTitle(getString(R.string.contrib_settings_reset));
        reset.setSupporting(getString(R.string.contrib_settings_reset_desc));
        reset.setLeadingIcon(R.drawable.ic_sync, Md3ListItemView.TILE_NONE);
        reset.setTrailingMode(Md3ListItemView.TRAILING_NONE);
        reset.setOnClickListener(v -> {
            HapticsManager.tap(v);
            new MaterialAlertDialogBuilder(this)
                    .setTitle(R.string.contrib_settings_reset)
                    .setMessage(R.string.contrib_settings_reset_confirm)
                    .setNegativeButton(R.string.action_cancel, null)
                    .setPositiveButton(R.string.contrib_settings_reset, (dialog, which) -> {
                        WikiPrefs.resetCardActions(this);
                        refreshActionRows();
                        Feedback.show(findViewById(android.R.id.content),
                                R.string.contrib_settings_reset_done);
                    })
                    .show();
        });
        group.addView(reset);
    }

    // ------------------------------------------------------------------
    // 卡片快捷操作：滑动操作（左滑 / 右滑）
    // ------------------------------------------------------------------

    private void buildSwipeGroup(LinearLayout group) {
        if (group == null) {
            return;
        }
        group.removeAllViews();
        addGestureRows(group, ContributionGesture.swipeGestures());
    }

    /**
     * 批量生成手势行：图标固定表示手势本身，行尾取值为当前绑定的动作。
     *
     * <p>基础操作与滑动操作只是传入的手势集合不同，动作候选由
     * {@link ContributionAction#optionsFor(ContributionGesture)} 按类别过滤。
     */
    private void addGestureRows(LinearLayout group, ContributionGesture[] gestures) {
        for (ContributionGesture gesture : gestures) {
            final ContributionGesture target = gesture;
            View row = SettingsRows.addOptionRow(getLayoutInflater(), group,
                    gestureLabelRes(gesture), 0,
                    () -> actionLabel(this, WikiPrefs.cardAction(this, target)),
                    null, gestureIconRes(gesture), gestureIconTone(gesture));
            if (row != null) {
                actionRows.put(gesture, row);
                row.setOnClickListener(v -> {
                    HapticsManager.tap(v);
                    pickAction(target);
                });
            }
        }
    }

    /**
     * 选择某个手势要执行的动作。
     *
     * <p>候选列表由 {@link ContributionAction#optionsFor} 按类别过滤，两类互不相交；
     * 选择器与「外观设置」里的其它设置项一致：贴着被点击的行弹出矩形选框，
     * 当前值用对勾标出，不使用抽屉。
     */
    private void pickAction(ContributionGesture gesture) {
        ContributionAction[] options = ContributionAction.optionsFor(gesture);
        CharSequence[] labels = new CharSequence[options.length];
        int checked = -1;
        ContributionAction current = WikiPrefs.cardAction(this, gesture);
        for (int i = 0; i < options.length; i++) {
            labels[i] = actionLabel(this, options[i]);
            if (options[i] == current) {
                checked = i;
            }
        }
        SettingsRows.showSingleChoice(actionRows.get(gesture), labels, checked, which -> {
            WikiPrefs.setCardAction(this, gesture, options[which]);
            refreshActionRows();
        });
    }

    private void refreshActionRows() {
        for (Map.Entry<ContributionGesture, View> entry : actionRows.entrySet()) {
            View row = entry.getValue();
            if (row instanceof Md3ListItemView) {
                ((Md3ListItemView) row).setTrailingValue(
                        actionLabel(this, WikiPrefs.cardAction(this, entry.getKey())));
            }
        }
    }

    // ------------------------------------------------------------------
    // 加入歌单
    // ------------------------------------------------------------------

    private void buildPlaylistGroup(LinearLayout group) {
        if (group == null) {
            return;
        }
        group.removeAllViews();

        rowPlaylistMode = SettingsRows.addOptionRow(getLayoutInflater(), group,
                R.string.contrib_settings_playlist_mode,
                R.string.contrib_settings_playlist_desc,
                () -> getString(WikiPrefs.playlistFixedMode(this)
                        ? R.string.contrib_settings_playlist_fixed
                        : R.string.contrib_settings_playlist_choose),
                () -> SettingsRows.showSingleChoice(rowPlaylistMode,
                        new CharSequence[]{
                                getString(R.string.contrib_settings_playlist_fixed),
                                getString(R.string.contrib_settings_playlist_choose)},
                        WikiPrefs.playlistFixedMode(this) ? 0 : 1,
                        which -> {
                            WikiPrefs.setPlaylistFixedMode(this, which == 0);
                            if (which == 0 && WikiPrefs.fixedPlaylists(this).isEmpty()) {
                                addFixedPlaylists();
                            }
                            refreshPlaylistRows();
                        }),
                R.drawable.ic_library_music, Md3ListItemView.TILE_SECONDARY);

        rowFixedPlaylist = SettingsRows.addOptionRow(getLayoutInflater(), group,
                R.string.contrib_settings_fixed_playlist, 0,
                this::fixedPlaylistSummary,
                this::addFixedPlaylists,
                R.drawable.ic_bookmark, Md3ListItemView.TILE_PRIMARY);

        group.addView(new MaterialDivider(this));

        rowCollectionQueue = new Md3ListItemView(this);
        rowCollectionQueue.setTitle(getString(R.string.m2_settings_queue_title));
        rowCollectionQueue.setSupporting(getString(R.string.m2_settings_queue_desc));
        rowCollectionQueue.setLeadingIcon(R.drawable.ic_schedule, Md3ListItemView.TILE_TERTIARY);
        rowCollectionQueue.setTrailingMode(Md3ListItemView.TRAILING_VALUE);
        rowCollectionQueue.setTrailingValue(collectionQueueSummary());
        rowCollectionQueue.setOnClickListener(v -> {
            HapticsManager.tap(v);
            CollectionQueueSheet.show(this);
        });
        group.addView(rowCollectionQueue);
    }

    private String collectionQueueSummary() {
        if (PlaylistManager.isBusy()) {
            return getString(R.string.m2_settings_queue_summary_running);
        }
        int actionable = CollectionBatchStore.countActionableBatches(this);
        if (actionable > 0) {
            return getString(R.string.m2_settings_queue_summary_actionable, actionable);
        }
        return getString(R.string.m2_settings_queue_summary_idle);
    }

    /** 行尾取值：未选择 / 单个歌单名 / N 个歌单。 */
    private String fixedPlaylistSummary() {
        List<WikiPrefs.FixedPlaylist> list = WikiPrefs.fixedPlaylists(this);
        if (list.isEmpty()) {
            return getString(R.string.playlist_fixed_empty_short);
        }
        if (list.size() == 1) {
            String name = list.get(0).name;
            return name == null || name.isEmpty()
                    ? getString(R.string.playlist_unknown_name) : name;
        }
        return getString(R.string.playlist_fixed_count, list.size());
    }

    /**
     * 选择固定歌单：直接打开多选抽屉，现有歌单预先勾选。
     *
     * <p>不再用「列表对话框 + 点击即弹删除确认 + 添加/清空/取消三个按钮」的两级流程：
     * 勾选状态本身就是这份配置，取消全部勾选即清空，一次确认完成。
     */
    private void addFixedPlaylists() {
        List<Long> preselected = new ArrayList<>();
        for (WikiPrefs.FixedPlaylist playlist : WikiPrefs.fixedPlaylists(this)) {
            preselected.add(playlist.id);
        }
        PlaylistSheet.showMulti(this, getString(R.string.playlist_fixed_pick_title), preselected,
                true, picked -> {
                    // 抽屉里已把现有歌单预先勾选，因此这里按「最终选中集合」整体替换：
                    // 取消勾选等于移出，避免出现「取消了却仍留在固定歌单里」。
                    WikiPrefs.clearFixedPlaylists(this);
                    for (MusicApiClient.Playlist playlist : picked) {
                        WikiPrefs.addFixedPlaylist(this, playlist.id, playlist.name,
                                playlist.coverUrl);
                    }
                    if (!picked.isEmpty()) {
                        WikiPrefs.setPlaylistFixedMode(this, true);
                    }
                    refreshPlaylistRows();
                    Feedback.show(findViewById(android.R.id.content), picked.isEmpty()
                            ? getString(R.string.playlist_fixed_cleared)
                            : getString(R.string.playlist_fixed_saved, picked.size()));
                });
    }

    private void refreshPlaylistRows() {
        if (rowPlaylistMode instanceof Md3ListItemView) {
            ((Md3ListItemView) rowPlaylistMode).setTrailingValue(getString(
                    WikiPrefs.playlistFixedMode(this)
                            ? R.string.contrib_settings_playlist_fixed
                            : R.string.contrib_settings_playlist_choose));
        }
        if (rowFixedPlaylist instanceof Md3ListItemView) {
            ((Md3ListItemView) rowFixedPlaylist).setTrailingValue(fixedPlaylistSummary());
            // 固定歌单的管理入口始终可点：即使当前是「每次选择」，也应该能预先配置
            SettingsRows.setRowEnabled(rowFixedPlaylist, true);
        }
        if (rowCollectionQueue != null) {
            rowCollectionQueue.setTrailingValue(collectionQueueSummary());
        }
    }

    // ------------------------------------------------------------------
    // 固定评论
    // ------------------------------------------------------------------

    private void buildCommentGroup(LinearLayout group) {
        if (group == null) {
            return;
        }
        group.removeAllViews();
        rowCommentAlbum = SettingsRows.addOptionRow(getLayoutInflater(), group,
                R.string.contrib_settings_comment_album, 0,
                () -> previewText(WikiPrefs.fixedComment(this, true)),
                () -> editComment(true),
                R.drawable.ic_album, Md3ListItemView.TILE_PRIMARY);

        rowCommentSong = SettingsRows.addOptionRow(getLayoutInflater(), group,
                R.string.contrib_settings_comment_song, 0,
                () -> previewText(WikiPrefs.fixedComment(this, false)),
                () -> editComment(false),
                R.drawable.ic_music_note, Md3ListItemView.TILE_SECONDARY);

        SettingsRows.addSwitchRow(getLayoutInflater(), group,
                R.string.contrib_settings_comment_confirm,
                R.string.contrib_settings_comment_confirm_desc,
                WikiPrefs.confirmFixedComment(this),
                (buttonView, isChecked) -> WikiPrefs.setConfirmFixedComment(this, isChecked),
                R.drawable.ic_fact_check, Md3ListItemView.TILE_PRIMARY);
    }

    private CharSequence previewText(String text) {
        String value = text == null ? "" : text.trim();
        if (value.isEmpty()) {
            return getString(R.string.contrib_settings_comment_empty);
        }
        String singleLine = value.replace('\n', ' ');
        return singleLine.length() > 18 ? singleLine.substring(0, 18) + "…" : singleLine;
    }

    /**
     * 编辑固定评论：底部抽屉里的多行输入，底部固定「取消 / 保存」。
     *
     * <p>替换此前的三键对话框（清空、保存、取消并排，且清空立即生效）：
     * 现在清空需要二次确认，保存前能一直看到字数，输入区不会被按钮挤压。
     */
    private void editComment(boolean album) {
        final com.google.android.material.bottomsheet.BottomSheetDialog dialog =
                new com.google.android.material.bottomsheet.BottomSheetDialog(this);
        android.widget.LinearLayout root = new android.widget.LinearLayout(this);
        root.setOrientation(android.widget.LinearLayout.VERTICAL);
        int pad = Math.round(16f * getResources().getDisplayMetrics().density);
        root.setPadding(pad, Math.round(4f * getResources().getDisplayMetrics().density),
                pad, pad);

        SheetChrome.addDragHandle(this, root);

        android.widget.TextView title = new android.widget.TextView(this);
        title.setText(album ? R.string.contrib_settings_comment_edit_album
                : R.string.contrib_settings_comment_edit_song);
        title.setTextAppearance(com.google.android.material.R.style
                .TextAppearance_Material3_TitleMedium);
        root.addView(title);

        // 横屏或弹出软键盘/表情面板时可滚动主体区，确保底部「清空 / 取消 / 保存」始终可达
        androidx.core.widget.NestedScrollView bodyScroll =
                new androidx.core.widget.NestedScrollView(this);
        bodyScroll.setOverScrollMode(View.OVER_SCROLL_NEVER);
        android.widget.LinearLayout body = new android.widget.LinearLayout(this);
        body.setOrientation(android.widget.LinearLayout.VERTICAL);
        bodyScroll.addView(body, new android.widget.FrameLayout.LayoutParams(
                android.widget.FrameLayout.LayoutParams.MATCH_PARENT,
                android.widget.FrameLayout.LayoutParams.WRAP_CONTENT));
        root.addView(bodyScroll, new android.widget.LinearLayout.LayoutParams(
                android.widget.LinearLayout.LayoutParams.MATCH_PARENT,
                android.widget.LinearLayout.LayoutParams.WRAP_CONTENT));

        android.widget.TextView desc = new android.widget.TextView(this);
        desc.setText(R.string.contrib_settings_comment_editor_desc);
        desc.setTextAppearance(R.style.TextAppearance_ClassicWiki_Supporting);
        android.widget.LinearLayout.LayoutParams descLp =
                new android.widget.LinearLayout.LayoutParams(
                        android.widget.LinearLayout.LayoutParams.MATCH_PARENT,
                        android.widget.LinearLayout.LayoutParams.WRAP_CONTENT);
        descLp.topMargin = Math.round(4f * getResources().getDisplayMetrics().density);
        body.addView(desc, descLp);

        String current = WikiPrefs.fixedComment(this, album);
        TextInputLayout layout = new TextInputLayout(this);
        layout.setHint(getString(R.string.contrib_settings_comment_hint));
        layout.setBoxBackgroundMode(TextInputLayout.BOX_BACKGROUND_OUTLINE);

        boolean compactLand = getResources().getConfiguration().screenHeightDp < 480;
        TextInputEditText edit = new TextInputEditText(this);
        edit.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        edit.setMinLines(compactLand ? 2 : 5);
        edit.setMaxLines(compactLand ? 4 : 8);
        edit.setGravity(android.view.Gravity.TOP | android.view.Gravity.START);
        edit.setText(current);
        edit.setSelection(edit.getText() == null ? 0 : edit.getText().length());
        layout.addView(edit);
        android.widget.LinearLayout.LayoutParams layoutLp =
                new android.widget.LinearLayout.LayoutParams(
                        android.widget.LinearLayout.LayoutParams.MATCH_PARENT,
                        android.widget.LinearLayout.LayoutParams.WRAP_CONTENT);
        layoutLp.topMargin = Math.round(12f * getResources().getDisplayMetrics().density);
        body.addView(layout, layoutLp);

        final java.util.Map<String, CommentEmojiRegistry.EmojiEntry>[] emojiCatalogBox =
                new java.util.Map[]{CommentEmojiRegistry.peekCloudCatalog(this)};

        final CommentEmojiUi.InlineInputDecorator inlineEmoji =
                new CommentEmojiUi.InlineInputDecorator(edit);
        inlineEmoji.updateCatalog(emojiCatalogBox[0]);

        android.widget.LinearLayout metaRow = new android.widget.LinearLayout(this);
        metaRow.setOrientation(android.widget.LinearLayout.HORIZONTAL);
        metaRow.setGravity(android.view.Gravity.CENTER_VERTICAL);
        android.widget.LinearLayout.LayoutParams metaLp =
                new android.widget.LinearLayout.LayoutParams(
                        android.widget.LinearLayout.LayoutParams.MATCH_PARENT,
                        android.widget.LinearLayout.LayoutParams.WRAP_CONTENT);
        metaLp.topMargin = Math.round(6f * getResources().getDisplayMetrics().density);
        body.addView(metaRow, metaLp);

        final android.widget.TextView counter = new android.widget.TextView(this);
        counter.setTextAppearance(R.style.TextAppearance_ClassicWiki_Supporting);
        counter.setText(getString(R.string.contrib_settings_comment_counter,
                current == null ? 0 : current.length()));
        metaRow.addView(counter, new android.widget.LinearLayout.LayoutParams(
                0, android.widget.LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        final CommentEmojiUi.PickerController emojiPicker =
                new CommentEmojiUi.PickerController(this, edit,
                        () -> SheetChrome.fitScrollHeightReserving(
                                this, root, bodyScroll, body, 0.88f, 0));
        emojiPicker.updateGroups(emojiCatalogBox[0], emojiCatalogBox[0].isEmpty());
        metaRow.addView(emojiPicker.toggleChip);

        android.widget.LinearLayout.LayoutParams pickerLp =
                new android.widget.LinearLayout.LayoutParams(
                        android.widget.LinearLayout.LayoutParams.MATCH_PARENT,
                        android.widget.LinearLayout.LayoutParams.WRAP_CONTENT);
        pickerLp.topMargin = Math.round(8f * getResources().getDisplayMetrics().density);
        body.addView(emojiPicker.panelView, pickerLp);

        new Thread(() -> {
            java.util.Map<String, CommentEmojiRegistry.EmojiEntry> loaded =
                    CommentEmojiRegistry.loadCloudCatalog(this, null);
            runOnUiThread(() -> {
                if (!dialog.isShowing() || isFinishing()) {
                    return;
                }
                if (!loaded.isEmpty()) {
                    emojiCatalogBox[0] = loaded;
                }
                emojiPicker.updateGroups(emojiCatalogBox[0], false);
                inlineEmoji.updateCatalog(emojiCatalogBox[0]);
            });
        }, "fixed-comment-emoji").start();

        android.widget.LinearLayout bottom = new android.widget.LinearLayout(this);
        bottom.setOrientation(android.widget.LinearLayout.HORIZONTAL);
        bottom.setGravity(android.view.Gravity.CENTER_VERTICAL);
        android.widget.LinearLayout.LayoutParams bottomLp =
                new android.widget.LinearLayout.LayoutParams(
                        android.widget.LinearLayout.LayoutParams.MATCH_PARENT,
                        android.widget.LinearLayout.LayoutParams.WRAP_CONTENT);
        bottomLp.topMargin = Math.round(12f * getResources().getDisplayMetrics().density);
        root.addView(bottom, bottomLp);

        MaterialButton clear = new MaterialButton(this, null,
                androidx.appcompat.R.attr.borderlessButtonStyle);
        clear.setText(R.string.action_clear);
        clear.setTextColor(MaterialColors.getColor(clear,
                androidx.appcompat.R.attr.colorError));
        clear.setOnClickListener(v -> new MaterialAlertDialogBuilder(this)
                .setTitle(R.string.contrib_settings_comment_clear_title)
                .setMessage(R.string.contrib_settings_comment_clear_confirm)
                .setNegativeButton(R.string.action_cancel, null)
                .setPositiveButton(R.string.action_clear, (d, w) -> {
                    WikiPrefs.setFixedComment(this, album, "");
                    refreshCommentRows();
                    dialog.dismiss();
                    Feedback.show(findViewById(android.R.id.content),
                            R.string.contrib_settings_comment_cleared);
                })
                .show());
        bottom.addView(clear);

        View spacer = new View(this);
        bottom.addView(spacer, new android.widget.LinearLayout.LayoutParams(
                0, 1, 1f));

        MaterialButton cancel = new MaterialButton(this, null,
                androidx.appcompat.R.attr.borderlessButtonStyle);
        cancel.setText(R.string.action_cancel);
        cancel.setOnClickListener(v -> dialog.dismiss());
        bottom.addView(cancel);

        MaterialButton save = new MaterialButton(this);
        save.setText(R.string.action_save);
        android.widget.LinearLayout.LayoutParams saveLp =
                new android.widget.LinearLayout.LayoutParams(
                        android.widget.LinearLayout.LayoutParams.WRAP_CONTENT,
                        android.widget.LinearLayout.LayoutParams.WRAP_CONTENT);
        saveLp.leftMargin = Math.round(8f * getResources().getDisplayMetrics().density);
        bottom.addView(save, saveLp);

        final int counterNormalColor = MaterialColors.getColor(counter,
                com.google.android.material.R.attr.colorOnSurfaceVariant);
        final int counterErrorColor = MaterialColors.getColor(counter,
                androidx.appcompat.R.attr.colorError);
        final Runnable updateCounter = () -> {
            String rawText = edit.getText() == null ? "" : edit.getText().toString();
            int trimmedLen = rawText.trim().length();
            boolean over = trimmedLen > MusicApiClient.MAX_COMMENT_LENGTH;
            if (over) {
                counter.setText("超出评论字数上限（" + trimmedLen + "/" + MusicApiClient.MAX_COMMENT_LENGTH + "）");
                counter.setTextColor(counterErrorColor);
                layout.setError(" ");
            } else {
                counter.setText(getString(R.string.contrib_settings_comment_counter, trimmedLen)
                        + " / " + MusicApiClient.MAX_COMMENT_LENGTH);
                counter.setTextColor(counterNormalColor);
                layout.setError(null);
            }
            save.setEnabled(!over);
        };
        updateCounter.run();

        edit.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {
            }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
            }

            @Override
            public void afterTextChanged(Editable s) {
                updateCounter.run();
            }
        });

        save.setOnClickListener(v -> {
            HapticsManager.tap(v);
            String text = edit.getText() == null ? "" : edit.getText().toString().trim();
            if (text.length() > MusicApiClient.MAX_COMMENT_LENGTH) {
                Feedback.show(root, "评论字数不能超过 " + MusicApiClient.MAX_COMMENT_LENGTH + " 字");
                return;
            }
            WikiPrefs.setFixedComment(this, album, text);
            refreshCommentRows();
            dialog.dismiss();
            Feedback.show(findViewById(android.R.id.content),
                    R.string.contrib_settings_comment_saved);
        });

        dialog.setContentView(root);
        CouiStyleHelper.applyBottomSheetChrome(dialog, root);
        SheetChrome.configureImeResize(dialog);
        com.google.android.material.bottomsheet.BottomSheetBehavior<?> behavior =
                dialog.getBehavior();
        behavior.setSkipCollapsed(true);
        behavior.setState(com.google.android.material.bottomsheet.BottomSheetBehavior
                .STATE_EXPANDED);
        final int imePad = Math.round(8f * getResources().getDisplayMetrics().density);
        androidx.core.view.ViewCompat.setOnApplyWindowInsetsListener(root, (v, insets) -> {
            int ime = insets.getInsets(
                    androidx.core.view.WindowInsetsCompat.Type.ime()).bottom;
            int nav = insets.getInsets(
                    androidx.core.view.WindowInsetsCompat.Type.navigationBars()).bottom;
            boolean typing = ime > 0;
            if (typing) {
                emojiPicker.hide();
            }
            // 窗口已使用 ADJUST_RESIZE 自动随键盘上移，切勿再叠加上 ime padding 造成大片空白
            v.setPadding(pad, v.getPaddingTop(), pad, typing ? imePad : Math.max(pad, nav));
            SheetChrome.fitScrollHeightReserving(this, root, bodyScroll, body, 0.88f, 0);
            return insets;
        });
        dialog.show();
        SheetChrome.fitScrollHeightReserving(this, root, bodyScroll, body, 0.88f, 0);
        edit.requestFocus();
    }

    private void refreshCommentRows() {
        if (rowCommentAlbum instanceof Md3ListItemView) {
            ((Md3ListItemView) rowCommentAlbum).setTrailingValue(
                    previewText(WikiPrefs.fixedComment(this, true)));
        }
        if (rowCommentSong instanceof Md3ListItemView) {
            ((Md3ListItemView) rowCommentSong).setTrailingValue(
                    previewText(WikiPrefs.fixedComment(this, false)));
        }
    }

    // ------------------------------------------------------------------
    // 文案 / 图标映射
    // ------------------------------------------------------------------

    static int gestureLabelRes(ContributionGesture gesture) {
        switch (gesture) {
            case DOUBLE_TAP:
                return R.string.gesture_double_tap;
            case LONG_PRESS:
                return R.string.gesture_long_press;
            case SWIPE_LEFT:
                return R.string.gesture_swipe_left;
            case SWIPE_RIGHT:
                return R.string.gesture_swipe_right;
            case TAP:
            default:
                return R.string.gesture_tap;
        }
    }

    /**
     * 手势行本身的前导图标：画的是「手势」，不是该手势当前绑定的动作。
     *
     * <p>之前这里按默认动作取图标（链接 / 复制 / 歌单…），用户改了绑定后图标就跟文字对不上，
     * 看起来像是「这一行在做某件事」。改成手势符号后，行图标恒定表示操作方式，
     * 右侧取值才表示当前绑定的动作。
     */
    static int gestureIconRes(ContributionGesture gesture) {
        switch (gesture) {
            case DOUBLE_TAP:
                return R.drawable.ic_gesture_double_tap;
            case LONG_PRESS:
                return R.drawable.ic_gesture_long_press;
            case SWIPE_LEFT:
                return R.drawable.ic_gesture_swipe_left;
            case SWIPE_RIGHT:
                return R.drawable.ic_gesture_swipe_right;
            case TAP:
            default:
                return R.drawable.ic_gesture_tap;
        }
    }

    /**
     * 底托分类色：同一类别用同一种颜色，靠颜色就能看出「基础操作 / 滑动操作」两组，
     * 不再按手势各取一色导致看起来杂乱。
     */
    static int gestureIconTone(ContributionGesture gesture) {
        return gesture != null && gesture.isSwipe()
                ? Md3ListItemView.TILE_SECONDARY
                : Md3ListItemView.TILE_PRIMARY;
    }

    static int actionLabelRes(ContributionAction action) {
        switch (action) {
            case COPY_LINK:
                return R.string.action_copy_link;
            case OPEN_EXTERNAL:
                return R.string.action_open_external;
            case OPEN_IN_APP:
                return R.string.action_open_in_app;
            case FORM_PREVIEW:
                return R.string.action_form_preview;
            case ADD_TO_PLAYLIST:
                return R.string.action_add_playlist;
            case COLLECT_ALBUM:
                return R.string.action_collect_album;
            case AUDIO_PREVIEW:
                return R.string.action_audio_preview;
            case SMART_COMMENTS:
                return R.string.action_smart_comments;
            case SMART_FIXED_COMMENT:
                return R.string.action_smart_fixed_comment;
            case ALBUM_COMMENTS:
                return R.string.action_album_comments;
            case SONG_COMMENTS:
                return R.string.action_song_comments;
            case ALBUM_FIXED_COMMENT:
                return R.string.action_album_fixed_comment;
            case SONG_FIXED_COMMENT:
                return R.string.action_song_fixed_comment;
            case NONE:
            default:
                return R.string.action_none;
        }
    }

    static CharSequence actionLabel(android.content.Context context, ContributionAction action) {
        return context.getString(actionLabelRes(action));
    }

    /**
     * 滑动显露区里用的短标签（四字以内）。
     *
     * <p>窄条只有 32dp 宽，一行两个汉字，完整文案（如「打开网易云页面」）会被裁掉；
     * 选择面板继续用 {@link #actionLabelRes(ContributionAction)} 的全称。
     */
    static int actionShortLabelRes(ContributionAction action) {
        switch (action) {
            case COPY_LINK:
                return R.string.action_short_copy_link;
            case OPEN_EXTERNAL:
                return R.string.action_short_open_external;
            case OPEN_IN_APP:
                return R.string.action_short_open_in_app;
            case FORM_PREVIEW:
                return R.string.action_short_form_preview;
            case ADD_TO_PLAYLIST:
                return R.string.action_short_add_playlist;
            case COLLECT_ALBUM:
                return R.string.action_short_collect_album;
            case AUDIO_PREVIEW:
                return R.string.action_short_audio_preview;
            case SMART_COMMENTS:
                return R.string.action_short_smart_comments;
            case SMART_FIXED_COMMENT:
                return R.string.action_short_smart_fixed_comment;
            case ALBUM_COMMENTS:
                return R.string.action_short_album_comments;
            case SONG_COMMENTS:
                return R.string.action_short_song_comments;
            case ALBUM_FIXED_COMMENT:
                return R.string.action_short_album_fixed_comment;
            case SONG_FIXED_COMMENT:
                return R.string.action_short_song_fixed_comment;
            case NONE:
            default:
                return R.string.action_short_none;
        }
    }

    /** 动作对应的语义图标：滑动显露区、选择面板共用同一套映射。 */
    static int actionIconRes(ContributionAction action) {
        switch (action) {
            case COPY_LINK:
                return R.drawable.ic_wiki_copy;
            case OPEN_EXTERNAL:
                return R.drawable.ic_wiki_open;
            case OPEN_IN_APP:
                return R.drawable.ic_wiki_open;
            case FORM_PREVIEW:
                return R.drawable.ic_plagiarism;
            case ADD_TO_PLAYLIST:
                return R.drawable.ic_library_music;
            case COLLECT_ALBUM:
                return R.drawable.ic_star_outline;
            case AUDIO_PREVIEW:
                return R.drawable.ic_play_arrow;
            case SMART_COMMENTS:
            case ALBUM_COMMENTS:
            case SONG_COMMENTS:
                return R.drawable.ic_comment;
            case SMART_FIXED_COMMENT:
            case ALBUM_FIXED_COMMENT:
            case SONG_FIXED_COMMENT:
                return R.drawable.ic_send;
            case NONE:
            default:
                return R.drawable.ic_close;
        }
    }
}
