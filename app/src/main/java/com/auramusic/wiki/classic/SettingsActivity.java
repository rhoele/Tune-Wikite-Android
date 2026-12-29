package com.auramusic.wiki.classic;

import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.view.View;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.Nullable;
import androidx.core.app.NotificationManagerCompat;

import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;

/**
 * 设置一级目录（需求 4 / Stage 2）。
 *
 * <p>结构由「6 张大卡片」改为「3 个分组 + MD3 列表行」：
 * 通用（外观 / 显示）、账号与提醒（账号 / 通知 / 后台审核提醒）、其他（检查更新 / 关于）。
 * 入口与跳转目标完全不变；摘要由 {@link Md3ListItemView#setSupporting} 实时刷新。
 */
public class SettingsActivity extends BaseActivity {

    private Md3ListItemView rowUiStyle;
    private Md3ListItemView rowAppearance;
    private Md3ListItemView rowDisplay;
    private Md3ListItemView rowNotification;
    private Md3ListItemView rowAccount;
    private Md3ListItemView rowAudit;
    private Md3ListItemView rowRejectReasons;
    private Md3ListItemView rowDownload;
    private Md3ListItemView rowUpdate;
    private Md3ListItemView rowAbout;
    private ActivityResultLauncher<String> exportBackupLauncher;
    private ActivityResultLauncher<String[]> importBackupLauncher;
    /** 本次创建时采用的「设置项样式」，用于从外观页返回后判断是否需要重建 */
    private boolean appliedAsCards;

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        // 双 UI：界面风格为 COUI 时，设置一级目录交给 COUI 页面呈现。
        // 两级页面读写同一份设置存储，只是界面实现不同。
        if (AppearanceManager.isCoui(this)) {
            startActivity(new Intent(this, com.auramusic.wiki.classic.coui.CouiSettingsActivity.class));
            finish();
            return;
        }
        exportBackupLauncher = registerForActivityResult(
                new ActivityResultContracts.CreateDocument("application/json"),
                this::onExportBackupUri);
        importBackupLauncher = registerForActivityResult(
                new ActivityResultContracts.OpenDocument(),
                this::onImportBackupUri);
        setContentView(R.layout.activity_settings);
        bindToolbar(R.string.settings_title);

        rowUiStyle = findViewById(R.id.entry_ui_style);
        rowAppearance = findViewById(R.id.entry_appearance);
        rowDisplay = findViewById(R.id.entry_display);
        rowNotification = findViewById(R.id.entry_notification);
        rowAccount = findViewById(R.id.entry_account);
        rowAudit = findViewById(R.id.entry_audit);
        rowRejectReasons = findViewById(R.id.entry_reject_reasons);
        rowDownload = findViewById(R.id.entry_download);
        rowUpdate = findViewById(R.id.entry_update);
        rowAbout = findViewById(R.id.entry_about);
        if (rowAbout != null) {
            rowAbout.setTrailingValue("v" + BuildConfig.VERSION_NAME);
        }

        if (rowUiStyle != null) {
            rowUiStyle.setOnClickListener(v -> {
                HapticsManager.tap(v);
                pickUiStyleFromHome();
            });
        }
        openOnClick(R.id.entry_appearance, AppearanceSettingsActivity.class);
        openOnClick(R.id.entry_display, DisplaySettingsActivity.class);
        openOnClick(R.id.entry_contrib, ContributionSettingsActivity.class);
        openOnClick(R.id.entry_notification, NotificationSettingsActivity.class);
        openOnClick(R.id.entry_account, AccountSettingsActivity.class);
        openOnClick(R.id.entry_audit, AuditSettingsActivity.class);
        openOnClick(R.id.entry_reject_reasons, RejectReasonsActivity.class);
        openOnClick(R.id.entry_download, DownloadSettingsActivity.class);
        openOnClick(R.id.entry_about, AboutSettingsActivity.class);

        View rowBackup = findViewById(R.id.entry_backup);
        if (rowBackup != null) {
            rowBackup.setOnClickListener(v -> {
                HapticsManager.tap(v);
                showBackupDialog();
            });
        }

        if (rowUpdate != null) {
            rowUpdate.setSupporting(getString(R.string.settings_summary_update,
                    UpdateChecker.currentVersion(this)));
            rowUpdate.setOnClickListener(v -> {
                HapticsManager.tap(v);
                checkUpdate(v);
            });
        }

        // 按「设置项样式」偏好重排：独立卡片模式下每行单独成卡，分组卡透明化
        appliedAsCards = AppearanceManager.rowsAsCards(this);
        SettingsRows.applyRowStyle(findViewById(R.id.group_general));
        SettingsRows.applyRowStyle(findViewById(R.id.group_download));
        SettingsRows.applyRowStyle(findViewById(R.id.group_account_notify));
        SettingsRows.applyRowStyle(findViewById(R.id.group_other));
        applyTwoColumnSettingsIfNeeded();
        // 启动时顺带检查下载目录的自动清理条件
        DownloadStore.maybeAutoClean(this);
    }

    /**
     * 宽屏 / 横屏（>= 720dp）下将 4 组设置重排为左右 2 列卡片网格（总宽收敛至 1140dp），
     * 消除单列 840dp 超宽设置行与右侧大面积留白；手机竖屏保持原单列零改动。
     */
    private void applyTwoColumnSettingsIfNeeded() {
        int wDp = WindowLayoutMetrics.screenWidthDp(this);
        int hDp = WindowLayoutMetrics.screenHeightDp(this);
        if (!WindowLayoutMetrics.useTwoPane(wDp, hDp)) {
            return;
        }
        MaxWidthLinearLayout container = findViewById(R.id.settings_container);
        if (container == null || container.getChildCount() < 8) {
            return;
        }
        // 原 8 个直接子视图：(0,1)通用、(2,3)下载与存储、(4,5)账号与提醒、(6,7)其他
        java.util.List<View> children = new java.util.ArrayList<>(container.getChildCount());
        for (int i = 0; i < container.getChildCount(); i++) {
            children.add(container.getChildAt(i));
        }
        container.removeAllViews();
        container.setCustomMaxWidthDp(1140);

        float d = getResources().getDisplayMetrics().density;
        android.widget.LinearLayout columns = new android.widget.LinearLayout(this);
        columns.setOrientation(android.widget.LinearLayout.HORIZONTAL);
        columns.setBaselineAligned(false);

        android.widget.LinearLayout leftCol = new android.widget.LinearLayout(this);
        leftCol.setOrientation(android.widget.LinearLayout.VERTICAL);
        android.widget.LinearLayout rightCol = new android.widget.LinearLayout(this);
        rightCol.setOrientation(android.widget.LinearLayout.VERTICAL);

        for (int i = 0; i < children.size(); i++) {
            View child = children.get(i);
            if (i < 4) {
                leftCol.addView(child);
            } else {
                if (i == 4 && child.getLayoutParams() instanceof android.view.ViewGroup.MarginLayoutParams) {
                    ((android.view.ViewGroup.MarginLayoutParams) child.getLayoutParams()).topMargin = 0;
                }
                rightCol.addView(child);
            }
        }

        android.widget.LinearLayout.LayoutParams lLp = new android.widget.LinearLayout.LayoutParams(
                0, android.view.ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        lLp.setMarginEnd(Math.round(12f * d));
        android.widget.LinearLayout.LayoutParams rLp = new android.widget.LinearLayout.LayoutParams(
                0, android.view.ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        rLp.setMarginStart(Math.round(12f * d));
        columns.addView(leftCol, lLp);
        columns.addView(rightCol, rLp);
        container.addView(columns, new android.widget.LinearLayout.LayoutParams(
                android.view.ViewGroup.LayoutParams.MATCH_PARENT,
                android.view.ViewGroup.LayoutParams.WRAP_CONTENT));
    }

    @Override
    protected void onResume() {
        super.onResume();
        // 外观页可以改「设置项样式」；返回本页时结构不会自动变，需要重建一次
        if (appliedAsCards != AppearanceManager.rowsAsCards(this)) {
            recreate();
            return;
        }
        updateSummaries();
    }

    private void pickUiStyleFromHome() {
        String[] items = {
                getString(R.string.appearance_ui_style_classic),
                getString(R.string.appearance_ui_style_coui),
        };
        int checked = AppearanceManager.isCoui(this) ? 1 : 0;
        SettingsRows.showSingleChoice(this, R.string.appearance_ui_style, items, checked, which -> {
            String target = which == 1
                    ? AppearanceManager.UI_STYLE_COUI
                    : AppearanceManager.UI_STYLE_CLASSIC;
            UiSwitchCoordinator.requestSwitchClassic(this, target, this::updateSummaries);
        });
    }

    private void openOnClick(int viewId, Class<?> target) {
        View entry = findViewById(viewId);
        if (entry != null) {
            entry.setOnClickListener(v -> {
                HapticsManager.tap(v);
                startActivity(new Intent(this, target));
            });
        }
    }

    /** 二级页可能改动状态，回到一级页时重算摘要，保证展示与配置一致。 */
    private void updateSummaries() {
        if (rowUiStyle != null) {
            String styleName = getString(
                    AppearanceManager.uiStyleLabelRes(AppearanceManager.uiStyle(this)));
            rowUiStyle.setSupporting(getString(R.string.settings_summary_ui_style, styleName));
        }
        if (rowAppearance != null) {
            String appearance = getString(R.string.settings_summary_appearance,
                    getString(AppearanceManager.themeLabelRes(AppearanceManager.themeMode(this))),
                    getString(AppearanceManager.activePaletteLabelRes(this)),
                    getString(AppearanceManager.fontLabelRes(AppearanceManager.fontScale(this))));
            String haptics = AppearanceManager.hapticsEnabled(this)
                    ? getString(AppearanceManager.hapticLevelLabelRes(AppearanceManager.hapticLevel(this)))
                    : getString(R.string.appearance_state_off);
            String experience = getString(R.string.settings_summary_experience,
                    getString(AppearanceManager.motionLabelRes(AppearanceManager.motionScale(this))),
                    haptics,
                    getString(AppearanceManager.navStyleLabelRes(AppearanceManager.navStyle(this))));
            rowAppearance.setSupporting(getString(R.string.settings_summary_appearance_stacked,
                    appearance, experience));
        }

        if (rowDisplay != null) {
            String covers = getString(WikiPrefs.showContributionCovers(this)
                    ? R.string.settings_summary_display_on
                    : R.string.settings_summary_display_off);
            String cards = getString(R.string.settings_summary_display_cards,
                    stateLabel(WikiPrefs.showTransportCard(this)),
                    stateLabel(WikiPrefs.showAccountCard(this)),
                    stateLabel(WikiPrefs.showContributionSearch(this)));
            rowDisplay.setSupporting(getString(R.string.settings_summary_display_stacked, covers, cards));
        }

        if (rowNotification != null) {
            boolean enabled;
            try {
                enabled = NotificationManagerCompat.from(this).areNotificationsEnabled();
            } catch (Exception e) {
                enabled = true;
            }
            rowNotification.setSupporting(getString(enabled
                    ? R.string.settings_summary_notification_on
                    : R.string.settings_summary_notification_off));
        }

        if (rowAccount != null) {
            if (SessionManager.isLoggedIn(this)) {
                String name = SessionManager.displayName(this);
                if (name.isEmpty()) {
                    name = getString(R.string.login_account_unknown);
                }
                rowAccount.setSupporting(getString(R.string.settings_summary_account_on, name));
            } else {
                rowAccount.setSupporting(getString(R.string.settings_summary_account_off));
            }
        }

        if (rowAudit != null) {
            rowAudit.setSupporting(WikiPrefs.backgroundAuditEnabled(this)
                    ? getString(R.string.settings_summary_audit_on,
                    WikiPrefs.pollingIntervalMinutes(this))
                    : getString(R.string.settings_summary_audit_off));
        }

        if (rowRejectReasons != null) {
            int count = RejectArchive.entries(this).size();
            rowRejectReasons.setSupporting(count == 0
                    ? getString(R.string.settings_reject_reasons_desc)
                    : getString(R.string.settings_reject_reasons_count,
                    count, RejectArchive.groups(this).size()));
        }

        if (rowDownload != null) {
            // 目录扫描放到后台，避免设置页首帧被磁盘 IO 拖慢
            new Thread(() -> {
                long coverBytes = DownloadStore.sizeOf(this, DownloadStore.KIND_COVER);
                long audioBytes = DownloadStore.sizeOf(this, DownloadStore.KIND_AUDIO);
                int covers = DownloadStore.countFiles(
                        DownloadStore.dir(this, DownloadStore.KIND_COVER));
                int tracks = DownloadStore.countFiles(
                        DownloadStore.dir(this, DownloadStore.KIND_AUDIO));
                runOnUiThread(() -> {
                    if (!isFinishing() && !isDestroyed()) {
                        rowDownload.setSupporting(getString(R.string.settings_summary_download,
                                DownloadStore.formatSize(coverBytes + audioBytes),
                                covers, tracks));
                    }
                });
            }, "settings-download").start();
        }

        if (rowUpdate != null) {
            rowUpdate.setSupporting(getString(R.string.settings_summary_update,
                    UpdateChecker.currentVersion(this)));
        }
    }

    /** 手动检查：期间把行切到「正在检查更新…」，结束后恢复版本摘要。 */
    private void checkUpdate(View anchor) {
        if (rowUpdate == null) {
            return;
        }
        rowUpdate.setEnabled(false);
        rowUpdate.setSupporting(getString(R.string.update_checking));
        UpdateSheet.checkManually(this, () -> {
            rowUpdate.setEnabled(true);
            rowUpdate.setSupporting(getString(R.string.settings_summary_update,
                    UpdateChecker.currentVersion(this)));
        });
    }

    private String stateLabel(boolean shown) {
        return getString(shown ? R.string.settings_state_shown : R.string.settings_state_hidden);
    }

    /** 双 UI 一致性：原版设置页同样提供本地 SAF JSON 配置导出与恢复（不含敏感凭据）。 */
    private void showBackupDialog() {
        new MaterialAlertDialogBuilder(this)
                .setTitle(R.string.settings_group_backup)
                .setMessage(R.string.settings_backup_note)
                .setPositiveButton(R.string.settings_backup_export, (d, w) -> {
                    if (exportBackupLauncher != null) {
                        exportBackupLauncher.launch(SettingsBackupManager.defaultBackupFileName());
                    }
                })
                .setNeutralButton(R.string.settings_backup_import, (d, w) -> {
                    if (importBackupLauncher != null) {
                        importBackupLauncher.launch(new String[]{"application/json", "text/plain", "*/*"});
                    }
                })
                .setNegativeButton(R.string.action_cancel, null)
                .show();
    }

    private void onExportBackupUri(@Nullable Uri uri) {
        if (uri == null) {
            return;
        }
        new Thread(() -> {
            String error = null;
            try {
                String json = SettingsBackupManager.exportJson(this);
                try (OutputStream out = getContentResolver().openOutputStream(uri)) {
                    if (out == null) {
                        throw new IllegalStateException("无法打开输出文件");
                    }
                    out.write(json.getBytes(StandardCharsets.UTF_8));
                    out.flush();
                }
            } catch (Exception e) {
                error = e.getMessage() == null ? "unknown" : e.getMessage();
            }
            final String err = error;
            runOnUiThread(() -> {
                if (isFinishing() || isDestroyed()) {
                    return;
                }
                if (err == null) {
                    Feedback.show(this, R.string.settings_backup_export_ok);
                } else {
                    Feedback.showLong(this, getString(R.string.settings_backup_export_failed, err));
                }
            });
        }, "settings-backup-export").start();
    }

    private void onImportBackupUri(@Nullable Uri uri) {
        if (uri == null) {
            return;
        }
        new Thread(() -> {
            SettingsBackupManager.ImportResult result = null;
            String error = null;
            try {
                StringBuilder sb = new StringBuilder();
                try (InputStream in = getContentResolver().openInputStream(uri)) {
                    if (in == null) {
                        throw new IllegalStateException("无法读取备份文件");
                    }
                    try (BufferedReader reader = new BufferedReader(
                            new InputStreamReader(in, StandardCharsets.UTF_8))) {
                        char[] buf = new char[4096];
                        int n;
                        while ((n = reader.read(buf)) > 0) {
                            sb.append(buf, 0, n);
                        }
                    }
                }
                result = SettingsBackupManager.importJson(this, sb.toString());
            } catch (Exception e) {
                error = e.getMessage() == null ? "unknown" : e.getMessage();
            }
            final SettingsBackupManager.ImportResult res = result;
            final String err = error;
            runOnUiThread(() -> {
                if (isFinishing() || isDestroyed()) {
                    return;
                }
                if (err != null) {
                    Feedback.showLong(this, getString(R.string.settings_backup_import_failed, err));
                    return;
                }
                if (res == null || res.importedCount == 0) {
                    Feedback.show(this, R.string.settings_backup_import_empty);
                    return;
                }
                String msg = res.skippedCount > 0
                        ? getString(R.string.settings_backup_import_partial, res.importedCount, res.skippedCount)
                        : getString(R.string.settings_backup_import_ok, res.importedCount);
                AppearanceManager.applyDefaultNightMode(this);
                if (AppearanceManager.isCoui(this)) {
                    UiSwitchCoordinator.DirtySummary dirty = UiSwitchCoordinator.inspectCurrentDirty(this);
                    AppearanceManager.setUiStyle(this, AppearanceManager.UI_STYLE_CLASSIC);
                    UiSwitchCoordinator.executeSwitchFromActivity(
                            this, AppearanceManager.UI_STYLE_COUI, dirty.hasUnsavedWork(), false, null);
                    return;
                }
                Feedback.show(this, msg);
                updateSummaries();
                recreate();
            });
        }, "settings-backup-import").start();
    }
}
