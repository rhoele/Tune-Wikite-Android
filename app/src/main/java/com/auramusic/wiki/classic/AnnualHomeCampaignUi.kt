package com.auramusic.wiki.classic

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.view.View
import android.widget.TextView
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.suqi8.coui.kmp.icon.COUIIcons
import io.github.suqi8.coui.kmp.icon.extended.FavoritesFill
import io.github.suqi8.coui.kmp.theme.COUITheme
import java.time.Clock
import java.time.Instant
import java.time.ZoneId

/**
 * App 顶层主页面时段轻量年报活动引导（与云小编中心大横幅和永久年度档案完全区分）。
 *
 * 设计纪律：
 * - 统一复用 [AnnualReportCampaignPolicy] 与 [AnnualReportLifecycle]（Asia/Shanghai + 可注入 Clock），
 *   绝不另写日期判断；
 * - 仅在活动窗口（12/15–12/31 实时预览、1/1–1/7 数据整理中、1/8–3/31 正式开放）且已登录未关闭时显示；
 * - 关闭状态按 `userId + campaignId + reportYear` 隔离，绝不影响云小编中心永久「年度共建档案」入口；
 * - 不在主页面预先扫描年度贡献历史，点击后直接拉起目标年份的年度报告。
 */
object AnnualHomeCampaignPolicy {

    data class HomeCampaignBanner(
        val campaign: AnnualReportCampaignPolicy.CampaignState,
        val editionState: AnnualReportLifecycle.EditionState,
        val editionBadge: String,
    )

    /** 纯 JVM 可测解析：判定顶层主页面是否应当展示轻量活动条。 */
    fun resolveVisibleBanner(
        isLoggedIn: Boolean,
        userId: Long,
        isDismissed: Boolean,
        clock: Clock = Clock.system(AnnualReportLifecycle.DEFAULT_REPORT_ZONE_ID),
        zoneId: ZoneId = AnnualReportLifecycle.DEFAULT_REPORT_ZONE_ID,
    ): HomeCampaignBanner? {
        if (!isLoggedIn || userId == 0L || isDismissed) return null
        val campaign = AnnualReportCampaignPolicy.evaluate(clock = clock, zoneId = zoneId)
        if (!campaign.showBanner) return null
        val nowMillis = Instant.now(clock).toEpochMilli()
        val editionState = AnnualReportLifecycle.computeEditionState(
            reportYear = campaign.targetReportYear,
            nowMillis = nowMillis,
            zoneId = zoneId,
            isComplete = true,
        )
        val badge = when (campaign.phase) {
            AnnualReportCampaignPolicy.CampaignPhase.PREVIEW_CAMPAIGN -> "实时预览"
            AnnualReportCampaignPolicy.CampaignPhase.PENDING_CAMPAIGN -> "整理中"
            AnnualReportCampaignPolicy.CampaignPhase.RELEASE_CAMPAIGN -> "正式开放"
            AnnualReportCampaignPolicy.CampaignPhase.ARCHIVE_ONLY -> return null
        }
        return HomeCampaignBanner(
            campaign = campaign,
            editionState = editionState,
            editionBadge = badge,
        )
    }

    /** Android 运行时解析：O(1) 读取会话与 Prefs，绝不触发网络或历史扫描。 */
    @JvmStatic
    fun resolveForContext(
        context: Context,
        clock: Clock = Clock.system(AnnualReportLifecycle.DEFAULT_REPORT_ZONE_ID),
    ): HomeCampaignBanner? {
        val loggedIn = SessionManager.isLoggedIn(context)
        val userId = SessionManager.userId(context)
        if (!loggedIn || userId == 0L) return null
        val campaign = AnnualReportCampaignPolicy.evaluate(clock = clock)
        if (!campaign.showBanner) return null
        val dismissed = AnnualReportCampaignPolicy.isDismissed(context, userId, campaign)
        return resolveVisibleBanner(
            isLoggedIn = true,
            userId = userId,
            isDismissed = dismissed,
            clock = clock,
        )
    }

    /** 仅关闭当前账号当前活动期的主页轻量引导，不影响永久年度档案入口。 */
    @JvmStatic
    fun dismiss(context: Context, banner: HomeCampaignBanner) {
        val userId = SessionManager.userId(context)
        if (userId != 0L) {
            AnnualReportCampaignPolicy.markDismissed(context, userId, banner.campaign)
        }
    }

    /** 点击直达目标年份的年度共建报告，不预扫历史数据。 */
    @JvmStatic
    fun openTargetReport(context: Context, banner: HomeCampaignBanner) {
        val intent = Intent(context, CloudEditorActivity::class.java).apply {
            putExtra(CloudEditorActivity.EXTRA_OPEN_ANNUAL_REPORT, true)
            putExtra(CloudEditorActivity.EXTRA_ANNUAL_REPORT_YEAR, banner.campaign.targetReportYear)
        }
        context.startActivity(intent)
    }

    /** 便捷入口：直接为 Classic MainActivity 绑定顶层主页面轻量活动条。 */
    @JvmStatic
    fun bindClassicActivity(activity: Activity) {
        bindClassicStrip(
            activity = activity,
            container = activity.findViewById(R.id.card_home_annual_campaign),
            badgeView = activity.findViewById(R.id.tv_home_annual_badge),
            titleView = activity.findViewById(R.id.tv_home_annual_title),
            subtitleView = activity.findViewById(R.id.tv_home_annual_subtitle),
            closeButton = activity.findViewById(R.id.btn_home_annual_close),
        )
    }

    /** 原版 MD3 主页面轻量活动条绑定器（供 MainActivity.onCreate / onResume 调用）。 */
    @JvmStatic
    fun bindClassicStrip(
        activity: Activity,
        container: View?,
        badgeView: TextView?,
        titleView: TextView?,
        subtitleView: TextView?,
        closeButton: View?,
    ) {
        if (container == null) return
        val banner = resolveForContext(activity)
        if (banner == null) {
            container.visibility = View.GONE
            container.setOnClickListener(null)
            closeButton?.setOnClickListener(null)
            return
        }
        badgeView?.text = banner.editionBadge
        titleView?.text = banner.campaign.title
        subtitleView?.text = banner.campaign.subtitle
        container.contentDescription = "${banner.campaign.title}，${banner.editionBadge}，${banner.campaign.subtitle}"
        container.setOnClickListener {
            HapticsManager.tap(it)
            openTargetReport(activity, banner)
        }
        closeButton?.setOnClickListener {
            HapticsManager.tap(it)
            dismiss(activity, banner)
            MotionManager.animateVisibility(activity, container, false)
        }
        if (container.visibility != View.VISIBLE) {
            MotionManager.animateVisibility(activity, container, true)
        }
    }
}

/**
 * COUI 主页面顶栏下方轻量年度活动引导条（非阻断、不遮挡搜索与底栏、支持独立关闭）。
 */
@Composable
internal fun CouiAnnualHomeCampaignStrip(
    banner: AnnualHomeCampaignPolicy.HomeCampaignBanner?,
    onOpen: (AnnualHomeCampaignPolicy.HomeCampaignBanner) -> Unit,
    onDismiss: (AnnualHomeCampaignPolicy.HomeCampaignBanner) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = COUITheme.colorScheme
    val view = LocalView.current

    AnimatedVisibility(
        visible = banner != null,
        enter = fadeIn() + expandVertically(),
        exit = fadeOut() + shrinkVertically(),
        modifier = modifier,
    ) {
        val active = banner ?: return@AnimatedVisibility
        val shape = RoundedCornerShape(16.dp)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 4.dp)
                .clip(shape)
                .background(
                    Brush.horizontalGradient(
                        colors = listOf(
                            colors.primary.copy(alpha = if (colors.isDark) 0.22f else 0.11f),
                            colors.cardBackground.copy(alpha = if (colors.isDark) 0.94f else 0.96f),
                        ),
                    ),
                )
                .border(1.dp, colors.primary.copy(alpha = if (colors.isDark) 0.32f else 0.20f), shape)
                .clickable {
                    HapticsManager.tap(view)
                    onOpen(active)
                }
                .semantics {
                    contentDescription = "${active.campaign.title}，${active.editionBadge}，点击打开年度共建报告"
                }
                .padding(start = 12.dp, end = 6.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(30.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(colors.primary.copy(alpha = if (colors.isDark) 0.26f else 0.14f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = COUIIcons.FavoritesFill,
                    contentDescription = null,
                    tint = colors.primary,
                    modifier = Modifier.size(16.dp),
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = active.campaign.title,
                        color = colors.labelPrimary,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .background(colors.primary.copy(alpha = if (colors.isDark) 0.26f else 0.14f))
                            .padding(horizontal = 6.dp, vertical = 1.dp),
                    ) {
                        Text(
                            text = active.editionBadge,
                            color = colors.primary,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                        )
                    }
                }
                Text(
                    text = active.campaign.subtitle,
                    color = colors.labelSecondary,
                    fontSize = 11.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(modifier = Modifier.width(2.dp))
            Box(
                modifier = Modifier
                    .size(28.dp)
                    .clip(CircleShape)
                    .clickable {
                        HapticsManager.tap(view)
                        onDismiss(active)
                    }
                    .semantics { contentDescription = "关闭年度活动提示" },
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = "×",
                    color = colors.labelSecondary,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Medium,
                )
            }
        }
    }
}
