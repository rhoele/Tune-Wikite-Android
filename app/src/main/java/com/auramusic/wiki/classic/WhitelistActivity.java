package com.auramusic.wiki.classic;

import android.content.Context;
import android.os.Bundle;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;

import androidx.annotation.Nullable;

import com.google.android.material.color.MaterialColors;
import com.google.android.material.divider.MaterialDivider;
import com.google.android.material.materialswitch.MaterialSwitch;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * 白名单进度页。
 *
 * <p>规则部分逐条照抄官方「白名单申请与清退规则」图片，不做任何补充或改写。
 *
 * <p>进度部分只展示<b>能从现有接口确认</b>的数据：按「审核通过」状态分别统计歌词与
 * 翻译的累计条数（{@code /api/rep/ugc/detail} 的 {@code total}）。以下三项没有可读取的
 * 接口，页面明确标注「不可确认」，不画进度条、不推断资格：
 * <ul>
 *   <li>连续 3 个月、每月 N 首（贡献接口没有按月筛选）；</li>
 *   <li>月度之星状态；</li>
 *   <li>当前白名单资格 / 警告与清退状态。</li>
 * </ul>
 */
public class WhitelistActivity extends BaseActivity {

    private static final int LYRIC_TOTAL_GOAL = WhitelistRules.LYRIC_TOTAL;
    private static final int LYRIC_MONTH_GOAL = WhitelistRules.LYRIC_MONTHLY;
    private static final int TRANSLATION_TOTAL_GOAL = WhitelistRules.TRANSLATION_TOTAL;
    private static final int TRANSLATION_MONTH_GOAL = WhitelistRules.TRANSLATION_MONTHLY;

    private static final SimpleDateFormat UPDATED =
            new SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault());

    private static final ExecutorService IO = Executors.newSingleThreadExecutor(runnable -> {
        Thread thread = new Thread(runnable, "whitelist");
        thread.setDaemon(true);
        return thread;
    });

    private ProgressBlock lyricBlock;
    private ProgressBlock translationBlock;
    private TextView tvUpdated;
    private Http.CancelToken inflight;
    private Http.CancelToken monthlyInflight;

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_whitelist);
        bindToolbar(R.string.whitelist_title);

        LinearLayout groupProgress = findViewById(R.id.group_progress);
        LinearLayout groupRules = findViewById(R.id.group_rules);
        LinearLayout groupWarnings = findViewById(R.id.group_warnings);
        LinearLayout groupPlans = findViewById(R.id.group_plans);
        tvUpdated = findViewById(R.id.tv_updated);

        buildPlans(groupPlans);

        lyricBlock = new ProgressBlock(this, groupProgress,
                getString(R.string.whitelist_lyric_title), LYRIC_TOTAL_GOAL, LYRIC_MONTH_GOAL);
        addDivider(groupProgress);
        translationBlock = new ProgressBlock(this, groupProgress,
                getString(R.string.whitelist_translation_title),
                TRANSLATION_TOTAL_GOAL, TRANSLATION_MONTH_GOAL);

        buildRules(groupRules);
        buildWarnings(groupWarnings);
        SettingsTwoPaneHelper.applyTwoColumn(this, SettingsTwoPaneHelper.findMaxWidthContainer(findViewById(android.R.id.content)), 1140, 4);
        loadCounts();
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        if (inflight != null) {
            inflight.cancel();
        }
        if (monthlyInflight != null) {
            monthlyInflight.cancel();
        }
    }

    // ------------------------------------------------------------------
    // 关注计划（本机目标，不代表官方资格）
    // ------------------------------------------------------------------

    private void buildPlans(LinearLayout group) {
        if (group == null) {
            return;
        }
        group.removeAllViews();
        TextView desc = new TextView(this);
        desc.setText(R.string.whitelist_plan_desc);
        desc.setTextAppearance(R.style.TextAppearance_ClassicWiki_Supporting);
        group.addView(desc);

        SettingsRows.addSwitchRow(getLayoutInflater(), group,
                R.string.whitelist_plan_lyric, 0,
                WikiPrefs.whitelistPlanLyric(this),
                (button, checked) -> {
                    HapticsManager.toggle(button);
                    WikiPrefs.setWhitelistPlanLyric(this, checked);
                },
                R.drawable.ic_lyrics, Md3ListItemView.TILE_PRIMARY);
        SettingsRows.addSwitchRow(getLayoutInflater(), group,
                R.string.whitelist_plan_translation, 0,
                WikiPrefs.whitelistPlanTranslation(this),
                (button, checked) -> {
                    HapticsManager.toggle(button);
                    WikiPrefs.setWhitelistPlanTranslation(this, checked);
                },
                R.drawable.ic_translate, Md3ListItemView.TILE_SECONDARY);
    }

    // ------------------------------------------------------------------
    // 数据加载
    // ------------------------------------------------------------------

    private void loadCounts() {
        if (!SessionManager.isLoggedIn(this)) {
            lyricBlock.showMessage(getString(R.string.whitelist_login));
            translationBlock.showMessage(getString(R.string.whitelist_login));
            tvUpdated.setVisibility(View.GONE);
            return;
        }
        lyricBlock.showMessage(getString(R.string.whitelist_loading));
        translationBlock.showMessage(getString(R.string.whitelist_loading));
        tvUpdated.setVisibility(View.GONE);

        final Http.CancelToken token = new Http.CancelToken();
        inflight = token;
        final Context app = getApplicationContext();
        IO.execute(() -> {
            int lyric = -1;
            int translation = -1;
            String error = null;
            try {
                lyric = NetEaseWikiClient.fetchPage(app, NetEaseWikiClient.TYPE_LYRIC,
                        5, 0, 1, token).total;
                translation = NetEaseWikiClient.fetchPage(app,
                        NetEaseWikiClient.TYPE_LYRIC_TRANSLATION, 5, 0, 1, token).total;
            } catch (WikiException e) {
                error = e.getMessage();
            } catch (Exception e) {
                error = e.getMessage();
            }
            final int lyricCount = lyric;
            final int translationCount = translation;
            final String failure = error;
            runOnUiThread(() -> {
                if (isFinishing() || isDestroyed()) {
                    return;
                }
                if (failure != null) {
                    String message = getString(R.string.whitelist_load_failed, failure);
                    lyricBlock.showMessage(message);
                    translationBlock.showMessage(message);
                    return;
                }
                lyricBlock.bind(lyricCount);
                translationBlock.bind(translationCount);
                tvUpdated.setText(getString(R.string.whitelist_updated,
                        UPDATED.format(new Date())));
                tvUpdated.setVisibility(View.VISIBLE);
                startMonthlyScans();
            });
        });
    }

    /**
     * 统计最近三个月：按审核通过条目的提交时间分桶。
     *
     * <p>接口没有按月筛选，因此逐页扫描（每页 20 条），遇到早于窗口起点的条目即停止。
     * 扫描有页数上限，达到上限会明确标注「未覆盖全部历史」，不把部分结果当成完整结论。
     */
    private void startMonthlyScans() {
        if (monthlyInflight != null) {
            monthlyInflight.cancel();
        }
        final Http.CancelToken token = new Http.CancelToken();
        monthlyInflight = token;
        IO.execute(() -> {
            MonthlyScan lyric = scanMonthly(NetEaseWikiClient.TYPE_LYRIC, token);
            runOnUiThread(() -> {
                if (!isFinishing() && !isDestroyed()) {
                    lyricBlock.bindMonthly(lyric, LYRIC_MONTH_GOAL);
                }
            });
            MonthlyScan translation = scanMonthly(
                    NetEaseWikiClient.TYPE_LYRIC_TRANSLATION, token);
            runOnUiThread(() -> {
                if (!isFinishing() && !isDestroyed()) {
                    translationBlock.bindMonthly(translation, TRANSLATION_MONTH_GOAL);
                }
            });
        });
    }

    private MonthlyScan scanMonthly(int type, Http.CancelToken token) {
        String[] months = WhitelistRules.recentMonths(3, System.currentTimeMillis());
        int[] counts = new int[months.length];
        int offset = 0;
        int scanned = 0;
        int pages = 0;
        boolean partial = false;
        try {
            while (pages < 60) {
                NetEaseWikiClient.Page page = NetEaseWikiClient.fetchPage(
                        getApplicationContext(), type, 5, offset, 20, token);
                if (page.items.isEmpty()) {
                    break;
                }
                pages++;
                scanned += page.items.size();
                boolean olderThanWindow = false;
                for (Contribution item : page.items) {
                    if (item.createTime <= 0L) {
                        continue;
                    }
                    String key = WhitelistRules.monthKey(item.createTime);
                    for (int i = 0; i < months.length; i++) {
                        if (months[i].equals(key)) {
                            counts[i]++;
                            break;
                        }
                    }
                    if (key.compareTo(months[0]) < 0) {
                        olderThanWindow = true;
                    }
                }
                if (olderThanWindow || page.items.size() < 20) {
                    break;
                }
                offset += page.items.size();
                if (page.total > 0 && offset >= page.total) {
                    break;
                }
                if (pages >= 60) {
                    partial = true;
                }
            }
        } catch (WikiException e) {
            return new MonthlyScan(months, counts, partial, scanned, e.getMessage());
        } catch (Exception e) {
            return new MonthlyScan(months, counts, partial, scanned, e.getMessage());
        }
        return new MonthlyScan(months, counts, partial, scanned, null);
    }

    /** 月度统计结果 */
    private static final class MonthlyScan {
        final String[] months;
        final int[] counts;
        final boolean partial;
        final int scanned;
        final String error;

        MonthlyScan(String[] months, int[] counts, boolean partial, int scanned, String error) {
            this.months = months;
            this.counts = counts;
            this.partial = partial;
            this.scanned = scanned;
            this.error = error;
        }
    }

    // ------------------------------------------------------------------
    // 官方规则
    // ------------------------------------------------------------------

    private void buildRules(LinearLayout group) {
        if (group == null) {
            return;
        }
        group.removeAllViews();
        addRuleTitle(group, R.string.whitelist_rules_lyric);
        addRuleBody(group, getString(R.string.whitelist_rule_one, LYRIC_TOTAL_GOAL));
        addRuleBody(group, getString(R.string.whitelist_rule_two, LYRIC_MONTH_GOAL));

        group.addView(new MaterialDivider(this), dividerLp());

        addRuleTitle(group, R.string.whitelist_rules_translation);
        addRuleBody(group, getString(R.string.whitelist_rule_one, TRANSLATION_TOTAL_GOAL));
        addRuleBody(group, getString(R.string.whitelist_rule_two, TRANSLATION_MONTH_GOAL));
    }

    private void buildWarnings(LinearLayout group) {
        if (group == null) {
            return;
        }
        group.removeAllViews();
        int[] warnings = {
                R.string.whitelist_warning_1, R.string.whitelist_warning_2,
                R.string.whitelist_warning_3, R.string.whitelist_warning_4,
                R.string.whitelist_warning_5, R.string.whitelist_warning_6,
                R.string.whitelist_warning_7, R.string.whitelist_warning_8,
                R.string.whitelist_warning_9, R.string.whitelist_warning_10
        };
        for (int warning : warnings) {
            addRuleBody(group, getString(warning));
        }
        TextView revoke = new TextView(this);
        revoke.setText(R.string.whitelist_revoke);
        revoke.setTextAppearance(R.style.TextAppearance_ClassicWiki_Supporting);
        revoke.setTextColor(MaterialColors.getColor(revoke,
                androidx.appcompat.R.attr.colorError));
        revoke.setPadding(0, dp(12), 0, 0);
        revoke.setLineSpacing(0f, 1.2f);
        group.addView(revoke);
    }

    private void addRuleTitle(LinearLayout group, int res) {
        TextView title = new TextView(this);
        title.setText(res);
        title.setTextAppearance(com.google.android.material.R.style
                .TextAppearance_Material3_TitleSmall);
        title.setTextColor(MaterialColors.getColor(title,
                androidx.appcompat.R.attr.colorPrimary));
        title.setPadding(0, dp(4), 0, dp(4));
        group.addView(title);
    }

    private void addRuleBody(LinearLayout group, String text) {
        TextView body = new TextView(this);
        body.setText(text);
        body.setTextAppearance(com.google.android.material.R.style
                .TextAppearance_Material3_BodySmall);
        body.setTextColor(MaterialColors.getColor(body,
                com.google.android.material.R.attr.colorOnSurface));
        body.setLineSpacing(0f, 1.2f);
        body.setPadding(0, dp(4), 0, dp(4));
        group.addView(body);
    }

    private void addDivider(LinearLayout group) {
        group.addView(new MaterialDivider(this), dividerLp());
    }

    private LinearLayout.LayoutParams dividerLp() {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(12);
        lp.bottomMargin = dp(12);
        return lp;
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    // ------------------------------------------------------------------

    /** 一组「累计 / 连续月份 / 月度之星 / 资格」进度展示。 */
    private final class ProgressBlock {

        private final TextView title;
        private final TextView conditionCumulative;
        private final TextView conditionMonthly;
        private final TextView status;
        private final ProgressBar bar;
        private final TextView monthly;
        private final LinearLayout notes;
        private final int totalGoal;
        private final int monthGoal;

        ProgressBlock(Context context, LinearLayout parent, String titleText,
                      int totalGoal, int monthGoal) {
            this.totalGoal = totalGoal;
            this.monthGoal = monthGoal;
            LinearLayout box = new LinearLayout(context);
            box.setOrientation(LinearLayout.VERTICAL);
            parent.addView(box);

            title = new TextView(context);
            title.setText(titleText);
            title.setTextAppearance(com.google.android.material.R.style
                    .TextAppearance_Material3_TitleMedium);
            title.setTextColor(MaterialColors.getColor(title,
                    com.google.android.material.R.attr.colorOnSurface));
            box.addView(title);

            conditionCumulative = body(context);
            conditionCumulative.setText(getString(
                    R.string.whitelist_condition_cumulative, totalGoal));
            box.addView(conditionCumulative);

            conditionMonthly = body(context);
            conditionMonthly.setText(getString(
                    R.string.whitelist_condition_monthly, monthGoal));
            box.addView(conditionMonthly);

            bar = new ProgressBar(context, null, android.R.attr.progressBarStyleHorizontal);
            bar.setMax(totalGoal);
            bar.setProgressTintList(android.content.res.ColorStateList.valueOf(
                    MaterialColors.getColor(bar, androidx.appcompat.R.attr.colorPrimary)));
            bar.setVisibility(View.GONE);
            LinearLayout.LayoutParams barLp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, dp(8));
            barLp.topMargin = dp(8);
            box.addView(bar, barLp);

            status = body(context);
            status.setText(R.string.whitelist_loading);
            box.addView(status);

            monthly = body(context);
            monthly.setText(R.string.whitelist_monthly_scanning);
            monthly.setVisibility(View.GONE);
            box.addView(monthly);

            notes = new LinearLayout(context);
            notes.setOrientation(LinearLayout.VERTICAL);
            box.addView(notes);
        }

        void showMessage(String message) {
            bar.setVisibility(View.GONE);
            notes.removeAllViews();
            monthly.setVisibility(View.GONE);
            status.setText(message);
        }

        /** 展示最近三个月的逐月数量与「连续三个月」判断；失败/部分覆盖都如实标注。 */
        void bindMonthly(MonthlyScan scan, int goal) {
            if (scan == null) {
                return;
            }
            monthly.setVisibility(View.VISIBLE);
            if (scan.error != null && !scan.error.trim().isEmpty()) {
                monthly.setText(getString(R.string.whitelist_monthly_failed, scan.error));
                return;
            }
            StringBuilder sb = new StringBuilder();
            sb.append(getString(R.string.whitelist_monthly_title)).append('\n');
            for (int i = 0; i < scan.months.length; i++) {
                if (i > 0) {
                    sb.append('\n');
                }
                sb.append(getString(R.string.whitelist_monthly_row,
                        scan.months[i], scan.counts[i], goal));
            }
            sb.append('\n').append(getString(WhitelistRules.allReached(scan.counts, goal)
                    ? R.string.whitelist_monthly_achieved
                    : R.string.whitelist_monthly_not_achieved));
            if (scan.partial) {
                sb.append('\n').append(getString(R.string.whitelist_monthly_partial, scan.scanned));
            }
            sb.append('\n').append(getString(R.string.whitelist_monthly_note));
            monthly.setText(sb.toString());
        }

        /** 只绑定确认可得的累计数据；连续月份 / 星级 / 资格一律标注不可确认。 */
        void bind(int approved) {
            int have = Math.max(0, approved);
            bar.setVisibility(View.VISIBLE);
            bar.setProgress(Math.min(have, totalGoal));
            String statusText = getString(R.string.whitelist_approved_have, have);
            statusText += " · " + (have >= totalGoal
                    ? getString(R.string.whitelist_reached)
                    : getString(R.string.whitelist_remaining, totalGoal - have));
            status.setText(statusText);

            notes.removeAllViews();
            addNote(getString(R.string.whitelist_star_unavailable));
            addNote(getString(R.string.whitelist_status_unavailable));
        }

        private void addNote(String text) {
            // 必须用 Activity 上下文：getBaseContext 不带 Material 主题，
            // MaterialColors.getColor 会因缺少 colorOnSurfaceVariant 直接抛异常
            TextView note = body(WhitelistActivity.this);
            note.setText(text);
            notes.addView(note);
        }

        private TextView body(Context context) {
            TextView text = new TextView(context);
            text.setTextAppearance(com.google.android.material.R.style
                    .TextAppearance_Material3_BodySmall);
            text.setTextColor(MaterialColors.getColor(text,
                    com.google.android.material.R.attr.colorOnSurfaceVariant));
            text.setLineSpacing(0f, 1.2f);
            text.setPadding(0, dp(2), 0, dp(2));
            return text;
        }
    }
}
