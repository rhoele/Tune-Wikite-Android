package com.auramusic.wiki.classic;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/**
 * 集中管理应用偏好键名，避免多处硬编码字符串导致读写不一致。
 */
public final class WikiPrefs {

    public static final String PREFS_NAME = "wiki_settings";

    public static final String KEY_BG_AUDIT = "bg_audit_enabled";
    public static final String KEY_INTERVAL = "polling_interval_minutes";
    public static final String KEY_COOKIE = "music_cookie";
    /**
     * 后台审核提醒的「已出结果」去重键集合。
     *
     * <p>键格式变更（改用 {@link Contribution#stableKey()}）时须同步改这里的键名，
     * 否则旧键与新键不匹配会把历史已审核条目全部误判为新结果，造成通知轰炸；
     * 换名后 {@code contains()} 为 false，首轮只播种不推送。
     */
    public static final String KEY_DONE_IDS = "audit_known_done_keys_v2";
    public static final String KEY_LAST_AUDIT_AT = "audit_last_check_at_v1";
    public static final String KEY_LAST_AUDIT_SOURCE = "audit_last_check_source_v1";
    public static final String KEY_LAST_AUDIT_OK = "audit_last_check_ok_v1";
    public static final String KEY_LAST_ALARM_EXACT = "audit_last_alarm_exact_v1";
    /** 待提交的跨 UI 切换事务 JSON（目标 UI 初始化并恢复后提交清除，失败/杀进程后回滚） */
    public static final String KEY_PENDING_UI_SWITCH = "ui_switch_pending_tx_v1";
    /** 双 UI 共享的逻辑 Tab 标识（download / upload / wiki / contribute） */
    public static final String KEY_LAST_LOGICAL_TAB = "ui_last_logical_tab_v1";
    /** 接口通道（{@link TransportMode} 的枚举名），与原 APK 的 {@code channel} 偏好一致 */
    public static final String KEY_TRANSPORT = "transport_channel";
    /** 「自动」模式下最近一次成功的通道，用于跳过注定失败的首跳 */
    private static final String KEY_TRANSPORT_HINT = "transport_channel_hint";
    /** eapi 通道所需的设备标识 */
    public static final String KEY_DEVICE_ID = "transport_device_id";
    /** 是否在贡献卡片上展示资源封面（需求 4：部分可读、部分不可读时由用户自主决定） */
    public static final String KEY_SHOW_COVERS = "contrib_show_covers";
    /** 「我的贡献」页是否展示接口通道卡片（需求 3：整块卡片可隐藏，隐藏后下方内容自动上移） */
    public static final String KEY_SHOW_TRANSPORT_CARD = "contrib_show_transport_card";
    /** 「我的贡献」页是否展示账号卡片（含「我的曲库贡献」标题） */
    public static final String KEY_SHOW_ACCOUNT_CARD = "contrib_show_account_card";
    /** 「我的贡献」页是否展示贡献搜索模块（需求 5） */
    public static final String KEY_SHOW_SEARCH = "contrib_show_search";
    /** 贡献搜索卡片布局模式（normal / compact） */
    public static final String KEY_SEARCH_LAYOUT = "contrib_search_layout";
    public static final String SEARCH_LAYOUT_NORMAL = "normal";
    public static final String SEARCH_LAYOUT_COMPACT = "compact";
    /** 发行公司历史输入（JSON 数组，最近使用在前） */
    public static final String KEY_COMPANY_HISTORY = "album_company_history_v1";
    /** 上次启动静默检查更新的时间戳（毫秒），用于限制每天最多一次 */
    public static final String KEY_UPDATE_CHECK_AT = "app_update_check_at";
    /** 用户主动「忽略此版本」的版本号；只有更新的版本才会再次提醒 */
    private static final String KEY_UPDATE_IGNORED = "app_update_ignored_version";
    /**
     * 云小编页是否展示「积分任务」模块。
     *
     * <p>该模块使用率低，默认隐藏；开关暂放在云小编页右上角的页面设置里。
     * 后续若迁移到「自动化」设置页，只需复用同一键名，不影响已保存的偏好。
     */
    public static final String KEY_CLOUD_SHOW_TASKS = "cloud_editor_show_tasks";
    /**
     * 云小编页「自动抽奖」开关：一次操作连续抽完当日剩余次数（最多 3 次）。
     *
     * <p>与积分任务开关一样先落在 WikiPrefs，便于后续整体迁移到自动化设置页。
     */
    public static final String KEY_CLOUD_AUTO_LOTTERY = "cloud_editor_auto_lottery";
    /** 云小编抽奖：最近一次计数所属的自然日（yyyyMMdd） */
    private static final String KEY_CLOUD_LOTTERY_DAY = "cloud_editor_lottery_day";
    /** 云小编抽奖：当日已成功抽奖次数（跨天自动归零） */
    private static final String KEY_CLOUD_LOTTERY_USED = "cloud_editor_lottery_used";

    // ------------------------------------------------------------------
    // 贡献卡片快捷操作 / 歌单 / 固定评论（本轮新增）
    // ------------------------------------------------------------------

    /** 手势 → 动作映射（JSON 对象，键为 {@link ContributionGesture#id()}） */
    public static final String KEY_CARD_ACTIONS = "contrib_card_actions_v1";
    /** 加入歌单方式：{@link #PLAYLIST_MODE_FIXED} / {@link #PLAYLIST_MODE_CHOOSE} */
    public static final String KEY_PLAYLIST_MODE = "contrib_playlist_mode";
    /** 固定歌单 ID（long，0 表示未选择） */
    public static final String KEY_PLAYLIST_ID = "contrib_playlist_id";
    /** 固定歌单名称（仅用于界面展示，加入时仍以 ID 为准） */
    public static final String KEY_PLAYLIST_NAME = "contrib_playlist_name";
    /** 固定歌单封面（仅用于设置页展示） */
    public static final String KEY_PLAYLIST_COVER = "contrib_playlist_cover";
    /** 固定歌单集合（JSON 数组，多选；旧版单歌单键在首次读取时迁移进来） */
    public static final String KEY_PLAYLISTS = "contrib_playlists_v1";
    /** 歌单抽屉排序方式（default 默认排序 / recent 按最近收藏时间排序） */
    public static final String KEY_PLAYLIST_SORT = "contrib_playlist_sort";
    /** 本地近期加入歌单时间戳缓存（JSON 对象：{playlistId: epochMs}），弥补接口缓存延迟 */
    public static final String KEY_PLAYLIST_RECENT_USAGE = "contrib_playlist_recent_usage_v1";
    /** 专辑固定评论内容 */
    public static final String KEY_COMMENT_ALBUM = "contrib_comment_album";
    /** 单曲固定评论内容 */
    public static final String KEY_COMMENT_SONG = "contrib_comment_song";
    /** 手势发布固定评论前是否弹出核对确认（默认开启，可一键切换单曲/专辑，熟手可关闭直发） */
    public static final String KEY_CONFIRM_FIXED_COMMENT = "contrib_confirm_fixed_comment";
    /** 是否关注歌词白名单进度（仅本机计划，不代表官方资格） */
    public static final String KEY_WHITELIST_PLAN_LYRIC = "whitelist_plan_lyric";
    /** 是否关注翻译白名单进度 */
    public static final String KEY_WHITELIST_PLAN_TRANSLATION = "whitelist_plan_translation";

    public static final String PLAYLIST_MODE_FIXED = "fixed";
    public static final String PLAYLIST_MODE_CHOOSE = "choose";
    public static final String PLAYLIST_SORT_DEFAULT = "default";
    public static final String PLAYLIST_SORT_RECENT = "recent";

    // ------------------------------------------------------------------
    // 交互与动效（第二阶段：控件体验 / 导航栏 / 转场）
    // ------------------------------------------------------------------

    /** 系统振动反馈总开关 */
    public static final String KEY_HAPTICS = "ui_haptics_enabled";
    /** 振动强度档位（{@link AppearanceManager#HAPTIC_LIGHT} 等） */
    public static final String KEY_HAPTIC_LEVEL = "ui_haptic_level";
    /** 场景触感：卡片手势触发（滑动 / 长按 / 快捷动作） */
    public static final String KEY_HAPTIC_SCENE_GESTURE = "ui_haptic_scene_gesture";
    /** 场景触感：底栏与标签页切换 */
    public static final String KEY_HAPTIC_SCENE_NAV = "ui_haptic_scene_nav";
    /** 场景触感：分页胶囊拖动与滑块调节 */
    public static final String KEY_HAPTIC_SCENE_PAGER = "ui_haptic_scene_pager";
    /** 场景触感：提交、发评与操作完成确认 */
    public static final String KEY_HAPTIC_SCENE_ACTION = "ui_haptic_scene_action";
    /** 动效强度（0 表示关闭动效，1 标准，>1 强调） */
    public static final String KEY_MOTION_SCALE = "ui_motion_scale";
    /** 底部导航栏样式（floating 悬浮胶囊 / attached 贴底通栏） */
    public static final String KEY_NAV_STYLE = "ui_nav_style";
    /** 页面层级切换时的离场模糊效果开关（Android 12+） */
    public static final String KEY_BLUR = "ui_blur_enabled";
    /** 底栏玻璃效果档位（{@link AppearanceManager#GLASS_NONE} 等） */
    public static final String KEY_NAV_GLASS = "ui_nav_glass";
    /** 设置行前导图标是否使用彩色底托（Expressive 风格） */
    public static final String KEY_ICON_TILES = "ui_icon_tiles";
    /** 列表密度缩放（1.0 标准，<1 紧凑，>1 宽松） */
    public static final String KEY_LIST_DENSITY = "ui_list_density";
    /** 设置项呈现样式：grouped（同一张卡）/ separate（每项独立圆角卡） */
    public static final String KEY_ROW_STYLE = "ui_row_style";
    /** 色彩方案变体（tonal / vibrant / expressive / neutral），与种子色相互独立 */
    public static final String KEY_SCHEME_VARIANT = "appearance_scheme_variant";
    /** 界面风格（classic 原版 / coui 风格），与深浅色模式完全独立 */
    public static final String KEY_UI_STYLE = "appearance_ui_style";
    /** COUI 模式下是否跟随上方 Material 调色板；关闭则使用 COUI 原生预设配色 */
    public static final String KEY_COUI_FOLLOW_MATERIAL = "appearance_coui_follow_material";
    /** COUI 组件表面轮廓光（描边与内光晕）开关 */
    public static final String KEY_COUI_RIM_LIGHT = "appearance_coui_rim_light";
    /** COUI 17 实时材质模糊（顶栏 / 底栏 / 弹窗毛玻璃，独立于页面切换模糊） */
    public static final String KEY_COUI_MATERIAL_BLUR = "appearance_coui_material_blur";
    /** COUI 17 实时材质模糊强度（0 轻 / 1 标准 / 2 浓） */
    public static final String KEY_COUI_BLUR_STRENGTH = "appearance_coui_blur_strength";
    /** 迷你音频预览悬浮封面停靠侧（true = 右侧，false = 左侧） */
    public static final String KEY_MINI_PLAYER_RIGHT = "audio_mini_player_right";
    /** 迷你音频预览悬浮封面纵向相对位置（0.16f .. 0.78f） */
    public static final String KEY_MINI_PLAYER_Y = "audio_mini_player_y_fraction";
    /** 默认外观变更的一次性提示是否已展示（老用户升级后解释为什么外观变了） */
    public static final String KEY_APPEARANCE_NOTICE = "ui_appearance_notice_shown";
    /** 已阅的「版本更新亮点」版本号（整数，与 WhatsNewCatalog.RELEASE_ID_* 对齐，单版本仅弹出一次） */
    public static final String KEY_WHATS_NEW_SEEN = "whats_new_seen_release";

    // ------------------------------------------------------------------
    // 推送（FCM）
    // ------------------------------------------------------------------

    /** 最近一次成功上报到自有服务器的 FCM 令牌，避免重复上报 */
    public static final String KEY_FCM_UPLOADED_TOKEN = "fcm_uploaded_token";

    /**
     * 轮询周期下限（分钟）。
     *
     * <p>每轮固定 3 个请求（全部 + 歌词 + 翻译），1 分钟一轮约合每天 4300 次请求，
     * 既有触发风控的风险，也会让射频长期处于唤醒状态；5 分钟是「及时性」与
     * 「请求量 / 耗电」的折中点（约 864 次/天）。
     */
    public static final int MIN_INTERVAL_MINUTES = 5;
    /** 轮询周期上限（分钟），与设置页 Slider 的右端一致 */
    public static final int MAX_INTERVAL_MINUTES = 120;
    /** 设置页 Slider 的步长（分钟） */
    public static final int INTERVAL_STEP_MINUTES = 5;
    public static final int DEFAULT_INTERVAL_MINUTES = 15;

    private WikiPrefs() {
    }

    public static SharedPreferences get(Context context) {
        return context.getApplicationContext()
                .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
    }

    public static String cookie(Context context) {
        String v = get(context).getString(KEY_COOKIE, "");
        return v == null ? "" : v.trim();
    }

    /** 上次静默检查更新的时间；0 表示从未检查。 */
    public static long updateCheckedAt(Context context) {
        return get(context).getLong(KEY_UPDATE_CHECK_AT, 0L);
    }

    public static void setUpdateCheckedAt(Context context, long at) {
        get(context).edit().putLong(KEY_UPDATE_CHECK_AT, at).apply();
    }

    /** 被忽略的版本号；空串表示没有忽略任何版本。 */
    public static String ignoredUpdateVersion(Context context) {
        String v = get(context).getString(KEY_UPDATE_IGNORED, "");
        return v == null ? "" : v;
    }

    public static void setIgnoredUpdateVersion(Context context, String version) {
        get(context).edit().putString(KEY_UPDATE_IGNORED, version == null ? "" : version).apply();
    }

    public static boolean hasCookie(Context context) {
        return !cookie(context).isEmpty();
    }

    /** 云小编页是否展示积分任务模块，默认隐藏（使用率低） */
    public static boolean showCloudTasks(Context context) {
        return get(context).getBoolean(KEY_CLOUD_SHOW_TASKS, false);
    }

    public static void setShowCloudTasks(Context context, boolean show) {
        get(context).edit().putBoolean(KEY_CLOUD_SHOW_TASKS, show).apply();
    }

    /** 云小编页是否自动连抽，默认关闭 */
    public static boolean autoLottery(Context context) {
        return get(context).getBoolean(KEY_CLOUD_AUTO_LOTTERY, false);
    }

    public static void setAutoLottery(Context context, boolean enabled) {
        get(context).edit().putBoolean(KEY_CLOUD_AUTO_LOTTERY, enabled).apply();
    }

    /**
     * 今日已成功抽奖的次数。
     *
     * <p>服务端返回的「剩余次数」并不可靠（实测次数用尽后仍返回可用），
     * 因此在本地按自然日记一份硬上限，跨天自动归零。
     */
    public static int lotteryUsedToday(Context context) {
        SharedPreferences prefs = get(context);
        String today = dayStamp();
        if (!today.equals(prefs.getString(KEY_CLOUD_LOTTERY_DAY, ""))) {
            return 0;
        }
        return Math.max(0, prefs.getInt(KEY_CLOUD_LOTTERY_USED, 0));
    }

    /** 记一次成功抽奖，返回更新后的今日已用次数。 */
    public static int markLotteryUsed(Context context) {
        int used = lotteryUsedToday(context) + 1;
        get(context).edit()
                .putString(KEY_CLOUD_LOTTERY_DAY, dayStamp())
                .putInt(KEY_CLOUD_LOTTERY_USED, used)
                .apply();
        return used;
    }

    private static String dayStamp() {
        return new java.text.SimpleDateFormat("yyyyMMdd", java.util.Locale.CHINA)
                .format(new java.util.Date());
    }

    public static boolean backgroundAuditEnabled(Context context) {
        return get(context).getBoolean(KEY_BG_AUDIT, true);
    }

    public static int pollingIntervalMinutes(Context context) {
        int v = get(context).getInt(KEY_INTERVAL, DEFAULT_INTERVAL_MINUTES);
        // 上限收敛到设置页 Slider 的右端：旧版本允许 240–720 分钟，
        // 对这些历史配置按 120 分钟执行（否则界面显示与真实周期不一致）。
        return Math.min(MAX_INTERVAL_MINUTES, Math.max(MIN_INTERVAL_MINUTES, v));
    }

    public static void recordAuditCheck(Context context, String source, boolean ok) {
        if (context == null) return;
        get(context).edit()
                .putLong(KEY_LAST_AUDIT_AT, System.currentTimeMillis())
                .putString(KEY_LAST_AUDIT_SOURCE, source == null ? "" : source)
                .putBoolean(KEY_LAST_AUDIT_OK, ok)
                .apply();
    }

    public static long lastAuditCheckAt(Context context) {
        return get(context).getLong(KEY_LAST_AUDIT_AT, 0L);
    }

    public static String lastAuditCheckSource(Context context) {
        String s = get(context).getString(KEY_LAST_AUDIT_SOURCE, "");
        return s == null ? "" : s;
    }

    public static boolean lastAuditCheckOk(Context context) {
        return get(context).getBoolean(KEY_LAST_AUDIT_OK, false);
    }

    public static void setLastAlarmExact(Context context, boolean exact) {
        if (context == null) return;
        get(context).edit().putBoolean(KEY_LAST_ALARM_EXACT, exact).apply();
    }

    public static boolean lastAlarmExact(Context context) {
        return get(context).getBoolean(KEY_LAST_ALARM_EXACT, false);
    }

    /** 读取上次停留的共享逻辑 Tab；首次安装、空值、损坏或未知版本统一回退到「歌曲百科」。 */
    public static String lastLogicalTab(Context context) {
        if (context == null) {
            return UiSwitchCoordinator.TAB_WIKI;
        }
        return UiSwitchCoordinator.decodeLogicalTab(
                get(context).getString(KEY_LAST_LOGICAL_TAB, null));
    }

    /** 持久化当前逻辑 Tab（带版本号，双 UI 共享同一键，不依赖各自底栏下标）。 */
    public static void setLastLogicalTab(Context context, String tabId) {
        if (context == null) {
            return;
        }
        get(context).edit()
                .putString(KEY_LAST_LOGICAL_TAB, UiSwitchCoordinator.encodeLogicalTab(tabId))
                .apply();
    }

    /** 当前接口通道；未设置时与原 APK 一样回落到「自动」。 */
    public static TransportMode transportMode(Context context) {
        return TransportMode.fromName(get(context).getString(KEY_TRANSPORT, null));
    }

    /**
     * 「自动」模式下最近一次成功的通道。
     *
     * <p>此前 AUTO 每次请求都先打 app 通道，eapi 对网页百科端点稳定返回空响应，
     * 于是每个请求都要多付一次失败往返（实测约 60–110ms）。记住上次成功的通道，
     * 可以把这一跳直接省掉；失败时再回退并更新记忆。
     *
     * @return {@link TransportMode#EAPI} / {@link TransportMode#WEAPI}；未知返回 {@code null}
     */
    public static TransportMode transportHint(Context context) {
        String name = get(context).getString(KEY_TRANSPORT_HINT, null);
        if (TransportMode.WEAPI.name().equals(name)) {
            return TransportMode.WEAPI;
        }
        if (TransportMode.EAPI.name().equals(name)) {
            return TransportMode.EAPI;
        }
        return null;
    }

    public static void setTransportHint(Context context, TransportMode hint) {
        if (hint != TransportMode.EAPI && hint != TransportMode.WEAPI) {
            hint = null;
        }
        TransportMode current = transportHint(context);
        if (current == hint) {
            return;
        }
        get(context).edit()
                .putString(KEY_TRANSPORT_HINT, hint == null ? null : hint.name())
                .apply();
    }

    /** 贡献卡片是否展示封面，默认开启 */
    public static boolean showContributionCovers(Context context) {
        return get(context).getBoolean(KEY_SHOW_COVERS, true);
    }

    public static void setShowContributionCovers(Context context, boolean show) {
        get(context).edit().putBoolean(KEY_SHOW_COVERS, show).apply();
    }

    /**
     * 首次启动时执行一次性默认设置迁移（幂等，在 {@link WikiApp#onCreate} 最早阶段调用）。
     *
     * <p>v1.3.0 起「我的贡献」页顶部接口通道卡片对<b>全新安装</b>默认隐藏以保持首屏清爽；
     * 对于从旧版本升级、本地已存在历史偏好的用户，则显式保留为展示（{@code true}），
     * 避免升级后既有习惯被静默改变。
     */
    public static void migrateDefaultsIfNeeded(Context context) {
        if (context == null) {
            return;
        }
        migrateDefaultsIfNeeded(get(context));
    }

    /** 供单元测试直接验证迁移逻辑的包级重载。 */
    static void migrateDefaultsIfNeeded(SharedPreferences prefs) {
        if (prefs == null) {
            return;
        }
        if (!prefs.contains(KEY_SHOW_TRANSPORT_CARD)) {
            boolean legacyUser = hasLegacyUserState(prefs);
            prefs.edit().putBoolean(KEY_SHOW_TRANSPORT_CARD, legacyUser).apply();
        }
    }

    /** 是否已存在旧版本留下的任意用户偏好键（用于区分老用户升级与全新安装）。 */
    static boolean hasLegacyUserState(SharedPreferences prefs) {
        if (prefs == null) {
            return false;
        }
        return prefs.contains(KEY_COOKIE)
                || prefs.contains(KEY_BG_AUDIT)
                || prefs.contains(KEY_INTERVAL)
                || prefs.contains(KEY_TRANSPORT)
                || prefs.contains(KEY_SHOW_COVERS)
                || prefs.contains(KEY_SHOW_ACCOUNT_CARD)
                || prefs.contains(KEY_SHOW_SEARCH)
                || prefs.contains(KEY_CARD_ACTIONS)
                || prefs.contains(KEY_NAV_STYLE)
                || prefs.contains(KEY_NAV_GLASS)
                || prefs.contains(KEY_BLUR)
                || prefs.contains(KEY_UI_STYLE)
                || prefs.contains(AppearanceManager.KEY_THEME_MODE)
                || prefs.contains(AppearanceManager.KEY_PALETTE)
                || prefs.contains(AppearanceManager.KEY_REVISION)
                || prefs.contains(KEY_UPDATE_CHECK_AT)
                || prefs.contains(KEY_DONE_IDS);
    }

    /** 已阅的「版本更新亮点」发布号；0 表示尚未看过任何版本亮点。 */
    public static int whatsNewSeenRelease(Context context) {
        return get(context).getInt(KEY_WHATS_NEW_SEEN, 0);
    }

    public static void setWhatsNewSeenRelease(Context context, int releaseId) {
        get(context).edit().putInt(KEY_WHATS_NEW_SEEN, releaseId).apply();
    }

    /** 「我的贡献」页是否展示接口通道卡片：全新安装默认隐藏，老用户升级经迁移保留为展示 */
    public static boolean showTransportCard(Context context) {
        return get(context).getBoolean(KEY_SHOW_TRANSPORT_CARD, false);
    }

    public static void setShowTransportCard(Context context, boolean show) {
        get(context).edit().putBoolean(KEY_SHOW_TRANSPORT_CARD, show).apply();
    }

    /** 「我的贡献」页是否展示账号卡片，默认展示 */
    public static boolean showAccountCard(Context context) {
        return get(context).getBoolean(KEY_SHOW_ACCOUNT_CARD, true);
    }

    public static void setShowAccountCard(Context context, boolean show) {
        get(context).edit().putBoolean(KEY_SHOW_ACCOUNT_CARD, show).apply();
    }

    /** 「我的贡献」页是否展示贡献搜索模块，默认展示 */
    public static boolean showContributionSearch(Context context) {
        return get(context).getBoolean(KEY_SHOW_SEARCH, true);
    }

    public static void setShowContributionSearch(Context context, boolean show) {
        get(context).edit().putBoolean(KEY_SHOW_SEARCH, show).apply();
    }

    /** 贡献搜索卡片布局：normal 为竖向卡片，compact 为单行长条 */
    public static boolean compactSearchLayout(Context context) {
        return SEARCH_LAYOUT_COMPACT.equals(
                get(context).getString(KEY_SEARCH_LAYOUT, SEARCH_LAYOUT_NORMAL));
    }

    public static void setCompactSearchLayout(Context context, boolean compact) {
        get(context).edit()
                .putString(KEY_SEARCH_LAYOUT,
                        compact ? SEARCH_LAYOUT_COMPACT : SEARCH_LAYOUT_NORMAL)
                .apply();
    }

    public static void setTransportMode(Context context, TransportMode mode) {
        get(context).edit()
                .putString(KEY_TRANSPORT, (mode == null ? TransportMode.AUTO : mode).name())
                .apply();
    }

    /**
     * eapi 通道所需的设备标识：与原 APK 一致（大写 UUID 去掉连字符），
     * 首次访问时生成并持久化，避免每次请求都被服务端当作新设备。
     */
    public static synchronized String deviceId(Context context) {
        SharedPreferences prefs = get(context);
        String value = prefs.getString(KEY_DEVICE_ID, null);
        if (value == null || value.isEmpty()) {
            value = UUID.randomUUID().toString().replace("-", "").toUpperCase(Locale.ROOT);
            prefs.edit().putString(KEY_DEVICE_ID, value).apply();
        }
        return value;
    }

    /** 最近一次成功上报的 FCM 令牌（空串表示尚未上报） */
    public static String fcmUploadedToken(Context context) {
        String v = get(context).getString(KEY_FCM_UPLOADED_TOKEN, "");
        return v == null ? "" : v;
    }

    public static void setFcmUploadedToken(Context context, String token) {
        get(context).edit().putString(KEY_FCM_UPLOADED_TOKEN,
                token == null ? "" : token).apply();
    }

    // ------------------------------------------------------------------
    // 发行公司历史（仿浏览器输入联想）
    // ------------------------------------------------------------------

    /** 发行公司历史输入记录，最近使用排在前面 */
    public static List<String> companyHistory(Context context) {
        List<String> out = new ArrayList<>();
        String raw = get(context).getString(KEY_COMPANY_HISTORY, "");
        if (raw == null || raw.isEmpty()) {
            return out;
        }
        try {
            JSONArray arr = new JSONArray(raw);
            for (int i = 0; i < arr.length(); i++) {
                String value = arr.optString(i, "").trim();
                if (!value.isEmpty()) {
                    out.add(value);
                }
            }
        } catch (Exception ignored) {
            // 数据损坏时按空历史处理
        }
        return out;
    }

    /** 记住一次发行公司输入：去重（忽略大小写）、置顶、最多保留 12 条。 */
    public static void rememberCompany(Context context, String value) {
        String v = value == null ? "" : value.trim();
        if (v.isEmpty()) {
            return;
        }
        List<String> history = companyHistory(context);
        for (int i = history.size() - 1; i >= 0; i--) {
            if (history.get(i).equalsIgnoreCase(v)) {
                history.remove(i);
            }
        }
        history.add(0, v);
        while (history.size() > 12) {
            history.remove(history.size() - 1);
        }
        JSONArray arr = new JSONArray();
        for (String item : history) {
            arr.put(item);
        }
        get(context).edit().putString(KEY_COMPANY_HISTORY, arr.toString()).apply();
    }

    // ------------------------------------------------------------------
    // 贡献卡片快捷操作
    // ------------------------------------------------------------------

    /**
     * 某个手势当前绑定的动作。
     *
     * <p>读取顺序：已保存映射 → 默认映射。配置损坏、键缺失、或保存了不适用于该手势的
     * 动作（例如旧版本把固定评论绑到了滑动）时，一律回退默认值，保证界面与行为一致。
     */
    public static ContributionAction cardAction(Context context, ContributionGesture gesture) {
        if (gesture == null) {
            return ContributionAction.NONE;
        }
        String raw = get(context).getString(KEY_CARD_ACTIONS, "");
        if (raw != null && !raw.isEmpty()) {
            try {
                org.json.JSONObject object = new org.json.JSONObject(raw);
                ContributionAction action = ContributionAction.fromId(
                        object.optString(gesture.id(), ""));
                if (action != ContributionAction.NONE && action.supports(gesture)) {
                    return action;
                }
                // 明确保存了 none（或未知值）时尊重配置，不再回落到默认动作
                if ("none".equals(object.optString(gesture.id(), ""))) {
                    return ContributionAction.NONE;
                }
            } catch (Exception ignored) {
                // 配置损坏：按默认映射处理
            }
        }
        return ContributionAction.defaultFor(gesture);
    }

    /** 保存单个手势的动作；不适用于该手势的动作会被忽略。 */
    public static void setCardAction(Context context, ContributionGesture gesture,
                                     ContributionAction action) {
        if (gesture == null || action == null || !action.supports(gesture)) {
            return;
        }
        org.json.JSONObject object = cardActions(context);
        try {
            object.put(gesture.id(), action.id());
        } catch (Exception ignored) {
            return;
        }
        get(context).edit().putString(KEY_CARD_ACTIONS, object.toString()).apply();
    }

    /** 恢复全部默认映射（删除映射本身，读取时自然回到默认值）。 */
    public static void resetCardActions(Context context) {
        get(context).edit().remove(KEY_CARD_ACTIONS).apply();
    }

    private static org.json.JSONObject cardActions(Context context) {
        String raw = get(context).getString(KEY_CARD_ACTIONS, "");
        if (raw != null && !raw.isEmpty()) {
            try {
                return new org.json.JSONObject(raw);
            } catch (Exception ignored) {
                // 损坏时按空配置重建
            }
        }
        return new org.json.JSONObject();
    }

    // ------------------------------------------------------------------
    // 歌单操作方式
    // ------------------------------------------------------------------

    /** 是否为「固定歌单」模式（默认每次选择，避免静默写入用户未确认的歌单）。 */
    public static boolean playlistFixedMode(Context context) {
        return PLAYLIST_MODE_FIXED.equals(
                get(context).getString(KEY_PLAYLIST_MODE, PLAYLIST_MODE_CHOOSE));
    }

    public static void setPlaylistFixedMode(Context context, boolean fixed) {
        get(context).edit()
                .putString(KEY_PLAYLIST_MODE,
                        fixed ? PLAYLIST_MODE_FIXED : PLAYLIST_MODE_CHOOSE)
                .apply();
    }

    /** 歌单抽屉是否按「最近收藏时间」排序（默认优先显示最近收藏，含共享歌单被协作者更新后的置顶）。 */
    public static boolean playlistSortByRecent(Context context) {
        return !PLAYLIST_SORT_DEFAULT.equals(
                get(context).getString(KEY_PLAYLIST_SORT, PLAYLIST_SORT_RECENT));
    }

    public static void setPlaylistSortByRecent(Context context, boolean byRecent) {
        get(context).edit()
                .putString(KEY_PLAYLIST_SORT,
                        byRecent ? PLAYLIST_SORT_RECENT : PLAYLIST_SORT_DEFAULT)
                .apply();
    }

    /** 记录本地刚刚向某歌单成功加入曲目的时间戳（与服务端 trackUpdateTime 取最大值）。 */
    public static void recordPlaylistUsed(Context context, long playlistId, long timeMs) {
        if (context == null || playlistId <= 0L || timeMs <= 0L) {
            return;
        }
        String raw = get(context).getString(KEY_PLAYLIST_RECENT_USAGE, "");
        org.json.JSONObject obj;
        try {
            obj = (raw != null && !raw.isEmpty()) ? new org.json.JSONObject(raw) : new org.json.JSONObject();
        } catch (Exception ignored) {
            obj = new org.json.JSONObject();
        }
        try {
            obj.put(String.valueOf(playlistId), timeMs);
        } catch (Exception ignored) {
            return;
        }
        get(context).edit().putString(KEY_PLAYLIST_RECENT_USAGE, obj.toString()).apply();
    }

    /** 读取本地近期加入歌单时间戳映射。 */
    public static java.util.Map<Long, Long> playlistRecentUsageMap(Context context) {
        java.util.Map<Long, Long> map = new java.util.HashMap<>();
        if (context == null) {
            return map;
        }
        String raw = get(context).getString(KEY_PLAYLIST_RECENT_USAGE, "");
        if (raw == null || raw.isEmpty()) {
            return map;
        }
        try {
            org.json.JSONObject obj = new org.json.JSONObject(raw);
            java.util.Iterator<String> keys = obj.keys();
            while (keys.hasNext()) {
                String k = keys.next();
                long id = WikiIdParser.parse(k);
                long ts = obj.optLong(k, 0L);
                if (id > 0L && ts > 0L) {
                    map.put(id, ts);
                }
            }
        } catch (Exception ignored) {
            // 损坏时忽略
        }
        return map;
    }

    /** 固定歌单 ID；0 表示尚未选择。 */
    public static long fixedPlaylistId(Context context) {
        return get(context).getLong(KEY_PLAYLIST_ID, 0L);
    }

    public static String fixedPlaylistName(Context context) {
        String v = get(context).getString(KEY_PLAYLIST_NAME, "");
        return v == null ? "" : v;
    }

    public static String fixedPlaylistCover(Context context) {
        String v = get(context).getString(KEY_PLAYLIST_COVER, "");
        return v == null ? "" : v;
    }

    // ------------------------------------------------------------------
    // 固定歌单（多选）
    // ------------------------------------------------------------------

    /** 一个已选的固定歌单。加入时只认 id，name / cover 仅用于设置页展示。 */
    public static final class FixedPlaylist {
        public final long id;
        public final String name;
        public final String coverUrl;

        public FixedPlaylist(long id, String name, String coverUrl) {
            this.id = id;
            this.name = name == null ? "" : name;
            this.coverUrl = coverUrl == null ? "" : coverUrl;
        }
    }

    /**
     * 已选的固定歌单列表。
     *
     * <p>旧版本只保存一个歌单（{@link #KEY_PLAYLIST_ID} 等三个键），首次读取时
     * 迁移成集合后写回，之后统一读写 {@link #KEY_PLAYLISTS}，旧键保留不删，
     * 避免降级安装时丢失用户设置。
     */
    public static List<FixedPlaylist> fixedPlaylists(Context context) {
        List<FixedPlaylist> out = new ArrayList<>();
        String raw = get(context).getString(KEY_PLAYLISTS, null);
        if (raw == null) {
            long legacyId = fixedPlaylistId(context);
            if (legacyId > 0L) {
                out.add(new FixedPlaylist(legacyId, fixedPlaylistName(context),
                        fixedPlaylistCover(context)));
                saveFixedPlaylists(context, out);
            }
            return out;
        }
        try {
            JSONArray array = new JSONArray(raw);
            for (int i = 0; i < array.length(); i++) {
                org.json.JSONObject item = array.optJSONObject(i);
                if (item == null) {
                    continue;
                }
                long id = item.optLong("id", 0L);
                if (id > 0L) {
                    out.add(new FixedPlaylist(id, item.optString("name", ""),
                            item.optString("cover", "")));
                }
            }
        } catch (Exception ignored) {
            // 损坏时按空集合处理，用户重新选择即可
        }
        return out;
    }

    /** 加入一个固定歌单；已存在同 ID 时不重复添加。 */
    public static void addFixedPlaylist(Context context, long id, String name, String coverUrl) {
        if (id <= 0L) {
            return;
        }
        List<FixedPlaylist> list = fixedPlaylists(context);
        for (FixedPlaylist existing : list) {
            if (existing.id == id) {
                return;
            }
        }
        list.add(new FixedPlaylist(id, name, coverUrl));
        saveFixedPlaylists(context, list);
    }

    public static void clearFixedPlaylists(Context context) {
        saveFixedPlaylists(context, new ArrayList<>());
    }

    private static void saveFixedPlaylists(Context context, List<FixedPlaylist> list) {
        JSONArray array = new JSONArray();
        if (list != null) {
            for (FixedPlaylist item : list) {
                try {
                    org.json.JSONObject node = new org.json.JSONObject();
                    node.put("id", item.id);
                    node.put("name", item.name);
                    node.put("cover", item.coverUrl);
                    array.put(node);
                } catch (Exception ignored) {
                    // 单条序列化失败不影响其余条目
                }
            }
        }
        get(context).edit().putString(KEY_PLAYLISTS, array.toString()).apply();
    }

    // ------------------------------------------------------------------
    // 固定评论
    // ------------------------------------------------------------------

    /** 固定评论内容（默认空，需用户主动填写后才会发布）。 */
    public static String fixedComment(Context context, boolean album) {
        String v = get(context).getString(album ? KEY_COMMENT_ALBUM : KEY_COMMENT_SONG, "");
        return v == null ? "" : v;
    }

    public static void setFixedComment(Context context, boolean album, String text) {
        get(context).edit()
                .putString(album ? KEY_COMMENT_ALBUM : KEY_COMMENT_SONG, text == null ? "" : text)
                .apply();
    }

    /** 手势触发发布固定评论前是否弹出核对确认（默认 true）。 */
    public static boolean confirmFixedComment(Context context) {
        return get(context).getBoolean(KEY_CONFIRM_FIXED_COMMENT, true);
    }

    public static void setConfirmFixedComment(Context context, boolean confirm) {
        get(context).edit().putBoolean(KEY_CONFIRM_FIXED_COMMENT, confirm).apply();
    }

    // ------------------------------------------------------------------
    // 白名单关注计划（本机目标，不代表官方申请状态）
    // ------------------------------------------------------------------

    public static boolean whitelistPlanLyric(Context context) {
        return get(context).getBoolean(KEY_WHITELIST_PLAN_LYRIC, false);
    }

    public static void setWhitelistPlanLyric(Context context, boolean enabled) {
        get(context).edit().putBoolean(KEY_WHITELIST_PLAN_LYRIC, enabled).apply();
    }

    public static boolean whitelistPlanTranslation(Context context) {
        return get(context).getBoolean(KEY_WHITELIST_PLAN_TRANSLATION, false);
    }

    public static void setWhitelistPlanTranslation(Context context, boolean enabled) {
        get(context).edit().putBoolean(KEY_WHITELIST_PLAN_TRANSLATION, enabled).apply();
    }

    // ------------------------------------------------------------------
    // 迷你音频悬浮封面停靠位置记忆
    // ------------------------------------------------------------------

    public static boolean miniPlayerOnRight(Context context) {
        return get(context).getBoolean(KEY_MINI_PLAYER_RIGHT, true);
    }

    public static float miniPlayerYFraction(Context context) {
        float v = get(context).getFloat(KEY_MINI_PLAYER_Y, 0.68f);
        if (Float.isNaN(v) || v < 0.06f || v > 0.90f) {
            return 0.68f;
        }
        return v;
    }

    public static void setMiniPlayerDock(Context context, boolean onRight, float yFraction) {
        float clamped = Math.max(0.06f, Math.min(0.90f, yFraction));
        get(context).edit()
                .putBoolean(KEY_MINI_PLAYER_RIGHT, onRight)
                .putFloat(KEY_MINI_PLAYER_Y, clamped)
                .apply();
    }
}
