package com.auramusic.wiki.classic;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import org.json.JSONObject;

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * 双 UI 切换事务协调器（F-06 核心，同时提供稳定逻辑 Tab 标识映射）。
 *
 * <p>切换事务状态机：
 * <ol>
 *   <li>通过活体主壳检查未提交专辑上传草稿、声云选曲/解析态及在途上传/下载任务；</li>
 *   <li>存在未保存内容时必须经用户明确确认（保存草稿并切换 / 暂不切换 / 放弃并切换）；</li>
 *   <li>原子写入草稿并落盘未提交事务标记 {@link PendingSwitch}，再启动目标 UI（不提前 CLEAR_TASK）；</li>
 *   <li>若草稿写入失败或目标 UI 启动失败，立即回滚 {@code KEY_UI_STYLE} 并完整保留原 UI 与页面状态；</li>
 *   <li>仅当目标 UI 初始化并恢复数据成功后，才 {@link #commitSwitch} 提交事务并结束旧任务栈；</li>
 *   <li>若切换途中进程被杀，下次启动由 {@link #recoverIncompleteSwitchIfNeeded} 自动回滚到原风格并保留草稿。</li>
 * </ol>
 */
public final class UiSwitchCoordinator {

    private static final String TAG = "UiSwitchTx";

    public static final String EXTRA_SWITCH_TX_ID = "extra_ui_switch_tx_id";
    public static final String EXTRA_SWITCH_TAB = "extra_ui_switch_tab";

    public static final String TAB_DOWNLOAD = "download";
    public static final String TAB_UPLOAD = "upload";
    public static final String TAB_WIKI = "wiki";
    public static final String TAB_CONTRIBUTE = "contribute";
    public static final int TAB_STATE_VERSION = 1;
    private static final String TAB_STATE_PREFIX_V1 = "v1:";

    private static final Object LOCK = new Object();
    @Nullable
    private static WeakReference<LiveShell> activeShellRef;
    /** 发起跨 UI 切换时快照的旧主壳引用：提交时仅关闭该旧壳，绝不误关已注册的新目标主壳。 */
    @Nullable
    private static WeakReference<LiveShell> pendingCloseShellRef;
    private static final List<WeakReference<Activity>> pendingCloseActivities = new ArrayList<>();

    private UiSwitchCoordinator() {
    }

    /** 主壳注册接口：向设置页暴露只读脏状态检查与草稿快照能力，绝不泄露认证凭据。 */
    public interface LiveShell {
        @NonNull
        DirtySummary inspectDirty();

        @NonNull
        UiSwitchDraftStore.WorkspaceDraft captureDraft();

        void discardUnsavedDrafts();

        void finishAfterSwitchCommitted();
    }

    public static final class DirtySummary {
        public final boolean hasAlbumDraft;
        public final boolean hasSoundCloudDraft;
        public final boolean hasActiveUpload;
        public final boolean hasActiveDownload;
        public final String currentTab;

        public DirtySummary(boolean hasAlbumDraft, boolean hasSoundCloudDraft,
                            boolean hasActiveUpload, boolean hasActiveDownload,
                            @Nullable String currentTab) {
            this.hasAlbumDraft = hasAlbumDraft;
            this.hasSoundCloudDraft = hasSoundCloudDraft;
            this.hasActiveUpload = hasActiveUpload;
            this.hasActiveDownload = hasActiveDownload;
            this.currentTab = normalizeTab(currentTab);
        }

        public boolean hasUnsavedWork() {
            return hasAlbumDraft || hasSoundCloudDraft || hasActiveUpload || hasActiveDownload;
        }
    }

    public static final class PendingSwitch {
        public final String txId;
        public final String fromStyle;
        public final String toStyle;
        public final String logicalTab;
        public final boolean hasDraft;
        public final long createdAt;

        public PendingSwitch(String txId, String fromStyle, String toStyle,
                             String logicalTab, boolean hasDraft, long createdAt) {
            this.txId = txId == null ? "" : txId;
            this.fromStyle = normalizeStyle(fromStyle);
            this.toStyle = normalizeStyle(toStyle);
            this.logicalTab = normalizeTab(logicalTab);
            this.hasDraft = hasDraft;
            this.createdAt = createdAt;
        }

        JSONObject toJson() throws Exception {
            return new JSONObject()
                    .put("txId", txId)
                    .put("fromStyle", fromStyle)
                    .put("toStyle", toStyle)
                    .put("logicalTab", logicalTab)
                    .put("hasDraft", hasDraft)
                    .put("createdAt", createdAt);
        }

        @Nullable
        static PendingSwitch fromJson(@Nullable String raw) {
            if (raw == null || raw.trim().isEmpty()) {
                return null;
            }
            try {
                JSONObject o = new JSONObject(raw);
                String txId = o.optString("txId", "");
                if (txId.isEmpty()) {
                    return null;
                }
                return new PendingSwitch(
                        txId,
                        o.optString("fromStyle", AppearanceManager.UI_STYLE_CLASSIC),
                        o.optString("toStyle", AppearanceManager.UI_STYLE_CLASSIC),
                        o.optString("logicalTab", TAB_WIKI),
                        o.optBoolean("hasDraft", false),
                        o.optLong("createdAt", 0L));
            } catch (Exception ignored) {
                return null;
            }
        }
    }

    /** 事务抽象：允许纯 JVM 单元测试验证完整保存、提交、失败回滚与杀进程恢复状态机。 */
    interface TransactionBackend {
        String getUiStyle();

        void setUiStyle(String style);

        @Nullable
        PendingSwitch getPendingSwitch();

        void savePendingSwitch(@Nullable PendingSwitch pending);

        boolean saveDraft(@NonNull UiSwitchDraftStore.WorkspaceDraft draft);

        void clearDraft();

        boolean startTargetUi(@NonNull String targetStyle, @NonNull String txId, @NonNull String logicalTab);
    }

    public enum SwitchOutcome {
        NO_OP,
        STARTED,
        FAILED_SAVE_DRAFT,
        FAILED_LAUNCH_TARGET
    }

    public static boolean isKnownTab(@Nullable String raw) {
        return TAB_DOWNLOAD.equals(raw)
                || TAB_UPLOAD.equals(raw)
                || TAB_WIKI.equals(raw)
                || TAB_CONTRIBUTE.equals(raw);
    }

    public static String normalizeTab(@Nullable String raw) {
        if (TAB_DOWNLOAD.equals(raw)) {
            return TAB_DOWNLOAD;
        }
        if (TAB_UPLOAD.equals(raw)) {
            return TAB_UPLOAD;
        }
        if (TAB_CONTRIBUTE.equals(raw)) {
            return TAB_CONTRIBUTE;
        }
        return TAB_WIKI;
    }

    /** 编码为带版本号的持久化格式（如 v1:contribute），与底栏索引完全解耦。 */
    public static String encodeLogicalTab(@Nullable String tabId) {
        return TAB_STATE_PREFIX_V1 + normalizeTab(tabId);
    }

    /**
     * 解码持久化的逻辑 Tab（D1 / F-03）：
     * <ul>
     *   <li>仅接受已知版本 {@code v1:<known_tab>} 或旧版裸合法 ID；</li>
     *   <li>首次安装（null/空）、未知版本（如 {@code v99:contribute}）、损坏数据或已移除 Tab ID
     *       一律安全回退到「歌曲百科（{@link #TAB_WIKI}）」。</li>
     * </ul>
     */
    public static String decodeLogicalTab(@Nullable String raw) {
        if (raw == null) {
            return TAB_WIKI;
        }
        String trimmed = raw.trim();
        if (trimmed.isEmpty()) {
            return TAB_WIKI;
        }
        int colon = trimmed.indexOf(':');
        if (colon >= 0) {
            String prefix = trimmed.substring(0, colon + 1);
            if (!TAB_STATE_PREFIX_V1.equals(prefix)) {
                return TAB_WIKI;
            }
            String id = trimmed.substring(colon + 1);
            return isKnownTab(id) ? id : TAB_WIKI;
        }
        return isKnownTab(trimmed) ? trimmed : TAB_WIKI;
    }

    /**
     * 双 UI 统一的首帧落点 Tab 决策函数（消除先渲染默认页再跳转的闪烁）。
     *
     * <p>优先级：跨 UI 切换显式 Tab → 推送带词查百科 → 通知/未通过原因定位贡献 →
     * 显式 EXTRA_DESTINATION → 持久化的共享逻辑 Tab → 默认「歌曲百科」。
     */
    public static String resolveLaunchLogicalTab(@Nullable String switchTabExtra,
                                                 @Nullable String songQueryExtra,
                                                 @Nullable String focusKeyExtra,
                                                 @Nullable String focusAlbumExtra,
                                                 boolean hasDestinationExtra,
                                                 int destinationExtra,
                                                 @Nullable String persistedRaw) {
        if (switchTabExtra != null && !switchTabExtra.trim().isEmpty()) {
            return decodeLogicalTab(switchTabExtra);
        }
        if (songQueryExtra != null && !songQueryExtra.trim().isEmpty()) {
            return TAB_WIKI;
        }
        if ((focusKeyExtra != null && !focusKeyExtra.trim().isEmpty())
                || (focusAlbumExtra != null && !focusAlbumExtra.trim().isEmpty())) {
            return TAB_CONTRIBUTE;
        }
        if (hasDestinationExtra) {
            return tabFromClassicDestination(destinationExtra);
        }
        return decodeLogicalTab(persistedRaw);
    }

    public static String normalizeStyle(@Nullable String raw) {
        return AppearanceManager.UI_STYLE_COUI.equals(raw)
                ? AppearanceManager.UI_STYLE_COUI
                : AppearanceManager.UI_STYLE_CLASSIC;
    }

    public static String tabFromClassicDestination(int dest) {
        switch (dest) {
            case MainActivity.DEST_DOWNLOAD:
                return TAB_DOWNLOAD;
            case MainActivity.DEST_ALBUM_UPLOAD:
                return TAB_UPLOAD;
            case MainActivity.DEST_CONTRIBUTIONS:
                return TAB_CONTRIBUTE;
            default:
                return TAB_WIKI;
        }
    }

    public static int classicDestinationFromTab(@Nullable String tabId) {
        String norm = normalizeTab(tabId);
        if (TAB_DOWNLOAD.equals(norm)) {
            return MainActivity.DEST_DOWNLOAD;
        }
        if (TAB_UPLOAD.equals(norm)) {
            return MainActivity.DEST_ALBUM_UPLOAD;
        }
        if (TAB_CONTRIBUTE.equals(norm)) {
            return MainActivity.DEST_CONTRIBUTIONS;
        }
        return MainActivity.DEST_WIKI;
    }

    public static void registerLiveShell(@NonNull LiveShell shell) {
        synchronized (LOCK) {
            activeShellRef = new WeakReference<>(shell);
        }
    }

    public static void unregisterLiveShell(@NonNull LiveShell shell) {
        synchronized (LOCK) {
            if (activeShellRef != null && activeShellRef.get() == shell) {
                activeShellRef = null;
            }
        }
    }

    @Nullable
    private static LiveShell liveShell() {
        synchronized (LOCK) {
            return activeShellRef == null ? null : activeShellRef.get();
        }
    }

    /** 检查当前是否存在未保存工作区数据或活跃在途任务。 */
    @NonNull
    public static DirtySummary inspectCurrentDirty(@NonNull Context context) {
        LiveShell shell = liveShell();
        if (shell != null) {
            try {
                return shell.inspectDirty();
            } catch (Exception ignored) {
            }
        }
        return new DirtySummary(false, false, false, false, WikiPrefs.lastLogicalTab(context));
    }

    /** 生成用户可读的未保存内容清单文案（绝不包含任何具体私密表单正文）。 */
    @NonNull
    public static String buildConfirmMessage(@NonNull Context context, @NonNull DirtySummary dirty) {
        List<String> items = new ArrayList<>();
        if (dirty.hasAlbumDraft) {
            items.add(context.getString(R.string.ui_switch_item_album));
        }
        if (dirty.hasSoundCloudDraft) {
            items.add(context.getString(R.string.ui_switch_item_soundcloud));
        }
        if (dirty.hasActiveUpload || dirty.hasActiveDownload) {
            items.add(context.getString(R.string.ui_switch_item_active_tasks));
        }
        String joined = android.text.TextUtils.join("、", items);
        return context.getString(R.string.ui_switch_unsaved_msg, joined);
    }

    /**
     * Classic 侧（MaterialAlertDialog）发起带安全检查的 UI 切换。
     * 无未保存数据时直接切换；有未保存数据时先弹窗确认。
     */
    public static void requestSwitchClassic(@NonNull Activity caller,
                                            @NonNull String targetStyle,
                                            @Nullable Runnable onCancelled) {
        String normalizedTarget = normalizeStyle(targetStyle);
        if (normalizedTarget.equals(AppearanceManager.uiStyle(caller))) {
            return;
        }
        DirtySummary dirty = inspectCurrentDirty(caller);
        if (!dirty.hasUnsavedWork()) {
            executeSwitchFromActivity(caller, normalizedTarget, false, false, onCancelled);
            return;
        }
        new MaterialAlertDialogBuilder(caller)
                .setTitle(R.string.ui_switch_unsaved_title)
                .setMessage(buildConfirmMessage(caller, dirty))
                .setPositiveButton(R.string.ui_switch_save_and_switch, (d, w) ->
                        executeSwitchFromActivity(caller, normalizedTarget, true, false, onCancelled))
                .setNegativeButton(R.string.ui_switch_stay, (d, w) -> {
                    if (onCancelled != null) {
                        onCancelled.run();
                    }
                })
                .setNeutralButton(R.string.ui_switch_discard_entry, (d, w) ->
                        confirmDiscardClassic(caller, normalizedTarget, onCancelled))
                .setOnCancelListener(d -> {
                    if (onCancelled != null) {
                        onCancelled.run();
                    }
                })
                .show();
    }

    private static void confirmDiscardClassic(@NonNull Activity caller,
                                              @NonNull String targetStyle,
                                              @Nullable Runnable onCancelled) {
        new MaterialAlertDialogBuilder(caller)
                .setTitle(R.string.ui_switch_discard_confirm_title)
                .setMessage(R.string.ui_switch_discard_confirm_msg)
                .setNegativeButton(R.string.ui_switch_stay, (d, w) -> {
                    if (onCancelled != null) {
                        onCancelled.run();
                    }
                })
                .setPositiveButton(R.string.ui_switch_discard_and_switch, (d, w) ->
                        executeSwitchFromActivity(caller, targetStyle, false, true, onCancelled))
                .setOnCancelListener(d -> {
                    if (onCancelled != null) {
                        onCancelled.run();
                    }
                })
                .show();
    }

    /**
     * 执行带失败回滚保护的 UI 切换（供 Classic 对话框与 COUI OverlayDialog 共用）。
     *
     * @param saveDraft true=保存当前工作区草稿并切换；false=不保存新草稿
     * @param discardUnsaved true=用户已二次确认放弃未保存内容，清空已有草稿后切换
     */
    @NonNull
    public static SwitchOutcome executeSwitchFromActivity(@NonNull Activity caller,
                                                          @NonNull String targetStyle,
                                                          boolean saveDraft,
                                                          boolean discardUnsaved,
                                                          @Nullable Runnable onFailedOrCancelled) {
        LiveShell shell = liveShell();
        DirtySummary dirty = inspectCurrentDirty(caller);
        UiSwitchDraftStore.WorkspaceDraft snapshot = null;
        if (saveDraft && shell != null) {
            snapshot = shell.captureDraft();
            snapshot.logicalTab = dirty.currentTab;
        }
        if (discardUnsaved && shell != null) {
            shell.discardUnsavedDrafts();
        }
        synchronized (LOCK) {
            pendingCloseActivities.add(new WeakReference<>(caller));
            if (shell != null) {
                pendingCloseShellRef = new WeakReference<>(shell);
            }
        }
        TransactionBackend backend = androidBackend(caller);
        SwitchOutcome outcome = executeSwitch(
                backend,
                targetStyle,
                dirty.currentTab,
                saveDraft ? snapshot : null,
                discardUnsaved);
        if (outcome != SwitchOutcome.STARTED) {
            removePendingClose(caller, shell);
        }
        if (outcome == SwitchOutcome.FAILED_SAVE_DRAFT) {
            Feedback.showLong(caller, caller.getString(R.string.ui_switch_save_failed));
            if (onFailedOrCancelled != null) {
                onFailedOrCancelled.run();
            }
        } else if (outcome == SwitchOutcome.FAILED_LAUNCH_TARGET) {
            Feedback.showLong(caller, caller.getString(R.string.ui_switch_launch_failed));
            if (onFailedOrCancelled != null) {
                onFailedOrCancelled.run();
            }
        }
        return outcome;
    }

    /** 纯事务状态机（可在 JVM 单测中直接验证所有成功/失败/回滚分支）。 */
    @NonNull
    static SwitchOutcome executeSwitch(@NonNull TransactionBackend backend,
                                       @NonNull String targetStyle,
                                       @Nullable String logicalTab,
                                       @Nullable UiSwitchDraftStore.WorkspaceDraft draftToSave,
                                       boolean discardExistingDraft) {
        String fromStyle = normalizeStyle(backend.getUiStyle());
        String toStyle = normalizeStyle(targetStyle);
        if (fromStyle.equals(toStyle)) {
            return SwitchOutcome.NO_OP;
        }
        String safeTab = normalizeTab(logicalTab);
        boolean hasDraft = false;
        if (draftToSave != null && draftToSave.hasContent()) {
            draftToSave.logicalTab = safeTab;
            if (!backend.saveDraft(draftToSave)) {
                return SwitchOutcome.FAILED_SAVE_DRAFT;
            }
            hasDraft = true;
        } else if (discardExistingDraft) {
            backend.clearDraft();
        }

        String txId = UUID.randomUUID().toString();
        PendingSwitch pending = new PendingSwitch(
                txId, fromStyle, toStyle, safeTab, hasDraft, System.currentTimeMillis());
        backend.savePendingSwitch(pending);
        backend.setUiStyle(toStyle);

        boolean launched = false;
        try {
            launched = backend.startTargetUi(toStyle, txId, safeTab);
        } catch (Throwable t) {
            Log.w(TAG, "启动目标 UI 异常，执行回滚", t);
            launched = false;
        }
        if (!launched) {
            backend.setUiStyle(fromStyle);
            backend.savePendingSwitch(null);
            return SwitchOutcome.FAILED_LAUNCH_TARGET;
        }
        return SwitchOutcome.STARTED;
    }

    /**
     * 目标 UI 初始化并恢复草稿成功后调用：正式提交事务并关闭旧任务栈中的原壳与设置页。
     */
    public static void commitSwitch(@NonNull Context context, @Nullable String txId) {
        if (txId == null || txId.isEmpty()) {
            return;
        }
        PendingSwitch pending = readPendingSwitch(context);
        if (pending != null && txId.equals(pending.txId)) {
            writePendingSwitch(context, null);
        }
        closeOldUiAfterCommit();
    }

    /**
     * 目标 UI 初始化或数据恢复发生未预期异常时回滚至原 UI，保留草稿不丢失。
     */
    public static boolean rollbackFailedTargetInit(@NonNull Activity failedTarget, @Nullable String txId) {
        if (txId == null || txId.isEmpty()) {
            return false;
        }
        PendingSwitch pending = readPendingSwitch(failedTarget);
        if (pending == null || !txId.equals(pending.txId)) {
            return false;
        }
        AppearanceManager.setUiStyle(failedTarget, pending.fromStyle);
        writePendingSwitch(failedTarget, null);
        synchronized (LOCK) {
            pendingCloseActivities.clear();
            pendingCloseShellRef = null;
        }
        try {
            Class<?> origClass = AppearanceManager.UI_STYLE_COUI.equals(pending.fromStyle)
                    ? com.auramusic.wiki.classic.coui.CouiMainActivity.class
                    : MainActivity.class;
            Intent back = new Intent(failedTarget, origClass)
                    .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_CLEAR_TOP);
            failedTarget.startActivity(back);
        } catch (Exception ignored) {
        }
        failedTarget.finish();
        return true;
    }

    /**
     * 冷启动 / 进程被回收后检查是否存在未提交的 UI 切换事务：
     * 若存在且当前 Intent 未携带该 {@code txId}，说明上次切换途中崩溃或被杀，
     * 自动回滚到原 UI 风格并保留磁盘草稿供自动恢复。
     */
    public static boolean recoverIncompleteSwitchIfNeeded(@NonNull Context context,
                                                          @Nullable Intent incomingIntent) {
        String incomingTx = incomingIntent == null
                ? null : incomingIntent.getStringExtra(EXTRA_SWITCH_TX_ID);
        return recoverIncompleteSwitch(androidBackend(context), incomingTx);
    }

    static boolean recoverIncompleteSwitch(@NonNull TransactionBackend backend,
                                           @Nullable String incomingTxId) {
        PendingSwitch pending = backend.getPendingSwitch();
        if (pending == null) {
            return false;
        }
        if (incomingTxId != null && incomingTxId.equals(pending.txId)) {
            return false;
        }
        // 未提交的切换事务：回滚风格，保留磁盘草稿供原 UI 恢复
        backend.setUiStyle(pending.fromStyle);
        backend.savePendingSwitch(null);
        return true;
    }

    /**
     * 在主壳中检查 Intent 是否携带有效的活跃切换事务，避免因风格瞬时未对齐被误重定向。
     */
    public static boolean isActiveSwitchTarget(@NonNull Context context,
                                               @Nullable Intent intent,
                                               @NonNull String expectedStyle) {
        if (intent == null) {
            return false;
        }
        String txId = intent.getStringExtra(EXTRA_SWITCH_TX_ID);
        if (txId == null || txId.isEmpty()) {
            return false;
        }
        PendingSwitch pending = readPendingSwitch(context);
        return pending != null
                && txId.equals(pending.txId)
                && normalizeStyle(expectedStyle).equals(pending.toStyle);
    }

    /** 供测试记录即将被替换关闭的旧主壳（与 executeSwitchFromActivity 逻辑一致）。 */
    static void markPendingCloseShellForTest(@Nullable LiveShell oldShell) {
        synchronized (LOCK) {
            pendingCloseShellRef = oldShell == null ? null : new WeakReference<>(oldShell);
        }
    }

    static void closeOldUiAfterCommit() {
        List<Activity> toFinish = new ArrayList<>();
        LiveShell oldShell;
        LiveShell currentActive;
        synchronized (LOCK) {
            for (WeakReference<Activity> ref : pendingCloseActivities) {
                Activity a = ref.get();
                if (a != null && !a.isFinishing() && !a.isDestroyed()) {
                    toFinish.add(a);
                }
            }
            pendingCloseActivities.clear();
            oldShell = pendingCloseShellRef == null ? null : pendingCloseShellRef.get();
            pendingCloseShellRef = null;
            currentActive = activeShellRef == null ? null : activeShellRef.get();
        }
        for (Activity a : toFinish) {
            try {
                a.finish();
            } catch (Exception ignored) {
            }
        }
        // 只关闭切换前记录的旧主壳，绝不误关刚刚注册的新目标主壳
        if (oldShell != null && oldShell != currentActive) {
            try {
                oldShell.finishAfterSwitchCommitted();
            } catch (Exception ignored) {
            }
        }
    }

    private static void removePendingClose(@NonNull Activity activity, @Nullable LiveShell shell) {
        synchronized (LOCK) {
            for (int i = pendingCloseActivities.size() - 1; i >= 0; i--) {
                Activity a = pendingCloseActivities.get(i).get();
                if (a == null || a == activity) {
                    pendingCloseActivities.remove(i);
                }
            }
            if (shell != null && pendingCloseShellRef != null && pendingCloseShellRef.get() == shell) {
                pendingCloseShellRef = null;
            }
        }
    }

    @Nullable
    static PendingSwitch readPendingSwitch(@NonNull Context context) {
        String raw = WikiPrefs.get(context).getString(WikiPrefs.KEY_PENDING_UI_SWITCH, null);
        return PendingSwitch.fromJson(raw);
    }

    static void writePendingSwitch(@NonNull Context context, @Nullable PendingSwitch pending) {
        SharedPreferences.Editor editor = WikiPrefs.get(context).edit();
        if (pending == null) {
            editor.remove(WikiPrefs.KEY_PENDING_UI_SWITCH);
        } else {
            try {
                editor.putString(WikiPrefs.KEY_PENDING_UI_SWITCH, pending.toJson().toString());
            } catch (Exception e) {
                editor.remove(WikiPrefs.KEY_PENDING_UI_SWITCH);
            }
        }
        editor.commit();
    }

    private static TransactionBackend androidBackend(@NonNull Context context) {
        final Context app = context.getApplicationContext();
        final Activity starterActivity = context instanceof Activity ? (Activity) context : null;
        return new TransactionBackend() {
            @Override
            public String getUiStyle() {
                return AppearanceManager.uiStyle(app);
            }

            @Override
            public void setUiStyle(String style) {
                AppearanceManager.setUiStyle(app, style);
            }

            @Nullable
            @Override
            public PendingSwitch getPendingSwitch() {
                return readPendingSwitch(app);
            }

            @Override
            public void savePendingSwitch(@Nullable PendingSwitch pending) {
                writePendingSwitch(app, pending);
            }

            @Override
            public boolean saveDraft(@NonNull UiSwitchDraftStore.WorkspaceDraft draft) {
                return UiSwitchDraftStore.save(app, draft);
            }

            @Override
            public void clearDraft() {
                UiSwitchDraftStore.clear(app);
            }

            @Override
            public boolean startTargetUi(@NonNull String targetStyle,
                                         @NonNull String txId,
                                         @NonNull String logicalTab) {
                Class<?> targetClass = AppearanceManager.UI_STYLE_COUI.equals(targetStyle)
                        ? com.auramusic.wiki.classic.coui.CouiMainActivity.class
                        : MainActivity.class;
                Intent intent = new Intent(starterActivity != null ? starterActivity : app, targetClass);
                intent.putExtra(EXTRA_SWITCH_TX_ID, txId);
                intent.putExtra(EXTRA_SWITCH_TAB, logicalTab);
                if (starterActivity == null) {
                    intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                    app.startActivity(intent);
                } else {
                    starterActivity.startActivity(intent);
                }
                return true;
            }
        };
    }
}
