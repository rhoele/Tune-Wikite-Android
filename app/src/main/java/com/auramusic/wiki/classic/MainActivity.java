package com.auramusic.wiki.classic;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ArgbEvaluator;
import android.animation.ValueAnimator;
import android.annotation.SuppressLint;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Outline;
import android.os.Build;
import android.os.Bundle;
import android.text.Editable;
import android.util.Log;
import android.view.Gravity;
import android.view.Menu;
import android.view.MenuItem;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.view.ViewTreeObserver;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.RadioGroup;
import android.widget.TextView;

import androidx.activity.BackEventCompat;
import androidx.activity.OnBackPressedCallback;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;
import androidx.appcompat.widget.Toolbar;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsAnimationCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.core.widget.NestedScrollView;
import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout;

import com.google.android.material.badge.BadgeDrawable;
import com.google.android.material.badge.BadgeUtils;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.card.MaterialCardView;
import com.google.android.material.chip.Chip;
import com.google.android.material.chip.ChipGroup;
import com.google.android.material.color.MaterialColors;
import com.google.android.material.datepicker.MaterialDatePicker;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.progressindicator.LinearProgressIndicator;
import com.google.android.material.radiobutton.MaterialRadioButton;
import com.google.android.material.shape.MaterialShapeDrawable;
import com.google.android.material.shape.ShapeAppearanceModel;
import com.google.android.material.snackbar.Snackbar;
import com.google.android.material.tabs.TabLayout;
import com.google.android.material.textfield.TextInputLayout;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TimeZone;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

/**
 * 主界面（单 Activity 宿主，对应基准的单页内联架构）。
 *
 * 并存融合后的两个顶层目的地：
 *   1. 歌曲百科查询（基准 F1–F18 全量能力）
 *   2. 我的曲库贡献（对齐原 APK：接口通道 + 账号卡片 + 分类 Tab + 审核状态筛选 + 页码分页）
 *
 * 后台审核轮询通知（C4/C5）由 {@link AuditPollingService} 承担，与界面解耦。
 */
public class MainActivity extends BaseActivity {

    public static final String EXTRA_DESTINATION = "extra_destination";
    /** 推送点击携带的歌曲查询词（route=wiki 时使用） */
    public static final String EXTRA_SONG_QUERY = "extra_song_query";
    /** 从「未通过原因」长按跳转：目标贡献的名称（专辑名） */
    public static final String EXTRA_FOCUS_ALBUM = "extra_focus_album";
    /** 从「未通过原因」长按跳转：通知时间，用于在同名条目里挑最接近的一条 */
    public static final String EXTRA_FOCUS_TIME = "extra_focus_time";
    /** 从「未通过原因」长按跳转：项目类型（{@code RejectArchive.CAT_*}），决定扫描哪个贡献分类 */
    public static final String EXTRA_FOCUS_CATEGORY = "extra_focus_category";
    /**
     * 审核结果跳转：贡献条目的稳定键 + 所属分类 + 提交时间。
     *
     * <p>审核结果（系统通知 / 应用内消息）天然可能是很久以前提交的条目，
     * 只切到列表页会停在最新一页、看不到目标卡片；带上稳定键即可精确定位并滚过去。
     */
    public static final String EXTRA_FOCUS_KEY = "extra_focus_key";
    public static final String EXTRA_FOCUS_TYPE = "extra_focus_type";
    public static final String EXTRA_FOCUS_SUBMIT = "extra_focus_submit";
    public static final int DEST_WIKI = 0;
    public static final int DEST_CONTRIBUTIONS = 1;
    /** 声云资源下载（新） */
    public static final int DEST_DOWNLOAD = 2;
    /** 专辑上传（新，对应原 APK「补充缺失专辑」） */
    public static final int DEST_ALBUM_UPLOAD = 3;

    private static final int REQUEST_NOTIFICATION = 1001;

    /** 「我的贡献」日志 TAG，便于线上排查闪退与空列表问题 */
    private static final String TAG = "WikiContrib";

    private static final int STATE_IDLE = 0;
    private static final int STATE_CONTENT = 1;
    private static final int STATE_LOADING = 2;
    private static final int STATE_EMPTY = 3;
    private static final int STATE_ERROR = 4;

    /**
     * 检索时单页扫描条数（比展示分页大，减少往返次数）。
     * 服务端接口没有关键词参数，只能在客户端全量扫描后本地过滤。
     *
     * <p>实测：400 条/页服务端会完整返回；800 条/页会被截断（扫描总数变少），
     * 因此这里取 400 —— 3000+ 条的账号从 37 次往返降到 10 次。
     */
    private static final int SEARCH_SCAN_PAGE_SIZE = 400;
    /**
     * 检索扫描的页数上限（400 × 60 = 24000 条）。
     *
     * <p>此前是 30 页 × 100 条（3000 条），对 3000+ 条的账号会漏掉早期条目；
     * 并行扫描后多翻一倍页数的耗时仍在秒级。
     */
    private static final int SEARCH_SCAN_MAX_PAGES = 60;

    /**
     * 底栏尺寸令牌（dp）。与 {@code dimens.xml} 中的 nav_float_* 保持一致：
     * 高度 60dp / 左右 20dp / 底部 8dp / 圆角 28dp，仍远大于 48dp 最小触控热区。
     */
    private static final int NAV_MARGIN_H_DP = 20;
    private static final int NAV_MARGIN_BOTTOM_DP = 8;
    private static final int NAV_RADIUS_DP = 28;

    private Toolbar toolbar;
    private ExpressiveNavBar bottomNav;
    /** 横屏与平板侧边导航轨（与底栏共用同一套 ExpressiveNavBar + BackdropBlurView 引擎） */
    private ExpressiveNavBar navRail;
    private View railHost;
    private MaterialCardView railShell;
    private BackdropBlurView railBlur;
    private View navRailDivider;
    private View mainContentCol;
    private boolean useNavRail;
    private boolean syncingNavSelection;
    private int statusBarInset;
    private int leftSafeInset;
    private int rightSafeInset;
    /** 顶栏「提交审核」动作（仅专辑上传页可见） */
    private MenuItem submitAlbumItem;
    /** 顶栏「审核消息」聚合入口（未读角标） */
    private MenuItem messagesItem;
    private BadgeDrawable messageBadge;
    /**
     * 角标当前挂载的 ActionView。
     *
     * <p>不能用布尔标记「挂过一次」：{@code switchDestination()} 会
     * {@code invalidateOptionsMenu()}，菜单清空重建后 ActionView 是新对象，
     * 旧角标留在已脱离窗口的视图上，表现为「有未读却没有角标」。
     */
    private View badgeAnchor;
    /** 锚点未就绪时的延后重试标记，避免重复 post */
    private boolean badgeAttachPending;
    /** 挂载重试次数上限：菜单项始终不可用时放弃，避免无限 post */
    private static final int MAX_BADGE_ATTACH_RETRIES = 3;
    private int badgeAttachRetries;
    /** 顶栏上传进度（封面 / 歌曲上传时显示） */
    private LinearProgressIndicator toolbarUploadProgress;
    /** 底部导航栏的胶囊外壳，承载「悬浮 / 贴底」两种样式的边距、圆角与海拔 */
    private MaterialCardView navShell;
    private View pageWiki;
    /** true 表示本实例只负责跳转到 COUI 主界面，未加载任何原版视图 */
    private boolean redirectingToCoui;
    private WikiQueryView wikiView;
    private View pageContributions;
    private View pageDownload;
    private SoundCloudDownloadView downloadView;
    private View pageAlbumUpload;
    private AlbumUploadView albumUploadView;

    /** 内容宿主：两个目的地页面都在其中，底栏以覆盖方式叠在它之上 */
    private FrameLayout contentHost;
    /** 底部悬浮覆盖层（玻璃背景 + 页面选择器 + 底栏），不占据内容高度 */
    private FrameLayout bottomOverlay;
    /** 覆盖层内真正承载控件的列（上下内边距在此处吸收系统栏 / 输入法内边距） */
    private View overlayContent;
    /** 底栏与页面选择器共用的玻璃模糊层 */
    private BackdropBlurView overlayBlur;
    /** 覆盖层实测高度（px），用于给滚动内容补等量的底部留白 */
    private int overlayHeight;
    /** 输入法抬升量（px） */
    private int overlayBottomInset;
    /** 系统导航栏底部高度（px）：悬浮态作为下外边距 */
    private int navBarInset;
    /** 底部手势安全高度（px）：贴底态作为外壳下内边距，避免文字压到手势条 */
    private int navBottomSafeInset;
    /** 页面选择器当前是否已展开，用于滑入 / 滑出动画去重 */
    private boolean pagerShown;
    /** 用户主动翻页（上一页 / 下一页 / 首末页 / 页码面板）时置位，用于触发列表淡入淡出 */
    private boolean pageNavPending;
    /** 列表当前是否处于「翻页压暗」状态，避免重复触发 */
    private boolean listDimmed;
    /** 超限手势起点与「按下时是否位于列表顶部」 */
    private float touchDownY;
    private boolean scrollAtTopOnDown;
    private ValueAnimator overscrollAnimator;
    /** 页面选择器与底栏合并 / 分离时的上圆角动画 */
    private ValueAnimator navCornerAnimator;
    private int navTopCornerPx = -1;
    /** 跨 Tab 迷你音频播放器（Phase 8 · F-05 / D3 · MD3 Expressive） */
    private MaterialCardView miniAudioBar;
    private com.google.android.material.imageview.ShapeableImageView miniAudioCover;
    private TextView miniAudioTitle;
    private TextView miniAudioSubtitle;
    private MaterialCardView miniAudioPlayContainer;
    private ImageView miniAudioPlay;
    private ImageButton miniAudioNext;
    private ImageButton miniAudioClose;
    private com.google.android.material.progressindicator.LinearProgressIndicator miniAudioProgress;
    private String lastMiniCoverUrl = "";
    private String lastMiniTitle = "";
    private String lastMiniSubtitle = "";
    private boolean lastMiniError = false;
    private Boolean lastMiniPlaying = null;
    private Boolean lastMiniMultiTrack = null;
    private boolean miniBarShown = false;
    private float miniLiftPx = 0f;
    private float miniLiftTargetPx = -1f;
    private float miniImeOffsetPx = 0f;
    private float miniEnterOffsetPx = 0f;
    private int cachedPagerBaseHeightPx = 0;
    private ValueAnimator miniLiftAnimator;
    private ValueAnimator miniVisAnimator;
    private ValueAnimator miniPlayShapeAnimator;
    private ClassicMiniPlayerCoordinator.Listener miniSessionListener;
    private AudioPreviewController.Listener miniAudioListener;

    private RadioGroup groupTransport;
    private TabLayout tabLayout;
    private ChipGroup chipStatus;
    private RecyclerView recyclerView;
    private ContributionAdapter adapter;
    /** 承载「顶部信息 + 贡献列表」的可滚动容器（需求 2） */
    private NestedScrollView contribScroll;
    /** 原生下拉刷新外壳（需求 2）：圆形旋转指示器 + 触发时同步振动反馈 */
    private SwipeRefreshLayout contribSwipe;

    /** 可整体隐藏的全宽卡片（需求 3 / 5 / 6）：隐藏后下方内容由 LinearLayout 自动上移填充 */
    private View transportCard;
    private View accountTitle;
    private View accountCard;
    private View searchCard;

    private View pagerBar;
    private MaterialButton btnPagePrev;
    private MaterialButton btnPageNext;
    private ImageButton btnPageFirst;
    private ImageButton btnPageLast;
    private TextView tvPageInfo;

    // 贡献信息搜索（需求 5）：关键词模糊匹配 + 提交日期范围筛选
    private TextInputLayout tilSearchKeyword;
    private EditText etSearchKeyword;
    private View rowSearchDate;
    private TextView tvSearchDate;
    private MaterialButton btnSearchApply;
    private MaterialButton btnSearchReset;
    private TextView tvSearchResult;

    // 搜索卡片双布局：普通竖向 / 精简单行（两套控件同时存在，按设置切换显隐）
    private View searchNormal;
    private View searchCompact;
    private TextInputLayout tilSearchKeywordCompact;
    private EditText etSearchKeywordCompact;
    private View btnSearchDateCompact;
    private View btnSearchApplyCompact;
    private boolean searchCompactMode;

    /** 当前生效的关键词（小写前的原文） */
    private String searchKeyword = "";
    /** 当前生效的提交日期范围（本地日零点 / 当日 23:59:59.999，0 表示不限） */
    private long searchDateFrom;
    private long searchDateTo;
    /** 本页原始条目（未过滤），非检索模式下由服务端分页提供 */
    private List<Contribution> lastPageItems = Collections.emptyList();

    /**
     * 检索扫描缓存：一次全量扫描后复用，避免每次改条件都重新翻页。
     * 分类 / 状态 / 通道 / 凭据变化时置空（见 {@link #reload()}）。
     */
    private List<Contribution> scanCache;

    /**
     * 已取过的服务端页：上一页 / 下一页来回切换时直接复用，不再走网络。
     *
     * <p>按访问顺序淘汰，只保留最近 8 页（约 160 条），内存占用可忽略。
     */
    private final LinkedHashMap<String, NetEaseWikiClient.Page> pageCache =
            new LinkedHashMap<String, NetEaseWikiClient.Page>(8, 0.75f, true) {
                @Override
                protected boolean removeEldestEntry(
                        Map.Entry<String, NetEaseWikiClient.Page> eldest) {
                    return size() > 8;
                }
            };
    /** 当前是否处于检索结果模式：此时翻页走本地命中集，不再请求服务端 */
    private boolean searching;
    /** 检索命中的全部条目（已按关键词与日期范围过滤），分页由其规模决定 */
    private List<Contribution> searchMatches = Collections.emptyList();

    private ImageView ivAvatar;
    private TextView tvAccountName;
    private TextView tvAccountUid;
    private TextView tvAccountStats;
    private MaterialButton btnAccountAction;

    private View stateLoading;
    private View stateEmpty;
    private View stateError;
    private TextView emptyTitle;
    private TextView emptyDesc;
    private TextView errorMessage;
    private MaterialButton errorAction;

    /** 分类默认「全部」，取值见 {@link NetEaseWikiClient#TYPE_VALUES} */
    private int currentType = NetEaseWikiClient.TYPE_VALUES[0];
    /** 审核状态筛选，null 表示全部 */
    private Integer currentStatus = NetEaseWikiClient.STATUS_VALUES[0];

    private int destination = DEST_WIKI;
    private int currentStateTag = STATE_IDLE;

    private Http.CancelToken inflight;
    private int generation;
    private int statsGeneration;
    /** 最近一次贡献列表加载完成时间，用于回到前台时判断数据是否已陈旧 */
    private long lastContribLoadAt;
    /** 封面补齐批次号：新一页开始后，上一页迟到的补齐结果直接丢弃 */
    private int coverResolveSeq;

    /** 回到前台后，超过这个时长才自动刷新贡献列表（避免频繁切换应用时重复请求） */
    private static final long CONTRIB_RESUME_REFRESH_MS = 30_000L;

    /** 统计数字的计数动画，以及上一次展示值（-1 表示尚未展示过） */
    private ValueAnimator statsCounter;
    private int statsUgcShown = -1;
    private int statsShellShown = -1;

    /** 当前页码，从 1 开始（与原 APK 一致，offset = (page - 1) × 20） */
    private int currentPage = 1;
    private int totalPages = 1;

    /** 错误态动作：true 表示「去登录」，false 表示「重试」 */
    private boolean errorActionGoLogin;
    /** 上次加载所用的凭据快照，用于识别登录/退出后需要重新拉取 */
    private String cookieSnapshot = "";
    /** 上次加载时的封面开关快照，设置里改过则需要重新应用 */
    private boolean coversSettingSnapshot = true;
    /** 顶部卡片显隐快照（需求 3 / 6）：设置里改过时在 onResume 重新排布 */
    private boolean transportCardSnapshot = true;
    private boolean accountCardSnapshot = true;
    private boolean searchCardSnapshot = true;

    /**
     * 显示设置里的卡片开关：改完立刻应用。
     *
     * <p>只依赖 onResume 会有明显延迟（设置页退出动画、返回栈恢复都可能晚于用户的
     * 预期），这里直接监听偏好变化，在开关落库的同一帧把显隐刷新掉。
     */
    private final SharedPreferences.OnSharedPreferenceChangeListener displayPrefListener =
            (prefs, key) -> {
                if (WikiPrefs.KEY_SHOW_TRANSPORT_CARD.equals(key)
                        || WikiPrefs.KEY_SHOW_ACCOUNT_CARD.equals(key)
                        || WikiPrefs.KEY_SHOW_SEARCH.equals(key)) {
                    applyCardVisibility();
                }
            };

    /**
     * 滚动状态持久化（需求 2）：本次加载开始前的滚动位置。
     * 加载过程中不再清空列表/隐藏列表区，渲染完成后再按此值校正，
     * 使点击任意交互按钮（分类、状态、通道、分页…）后仍停留在原位置。
     */
    private int pendingScrollY = -1;
    /**
     * 离开「我的贡献」前记住的滚动位置。
     *
     * <p>切换底部导航不该丢掉阅读位置：回来时恢复到离开处（页码本身不重置），
     * 只有切分类 / 切状态 / 翻页 / 下拉刷新这些「换数据源」的操作才回顶。
     */
    private int contribScrollMemory = -1;

    // ------------------------------------------------------------------
    // 「我的贡献」滚动显隐（分类吸顶 / 状态标签与底栏隐藏）
    // ------------------------------------------------------------------

    /** 向下累计多少 dp 触发隐藏；向上累计多少 dp 触发恢复 */
    private static final int CHROME_HIDE_DP = 96;
    /**
     * 恢复阈值不能太小：惯性回弹、手指抖动都会产生十几 dp 的反向位移，
     * 阈值过小会让底栏在浏览过程中被反复顶回来。
     */
    private static final int CHROME_SHOW_DP = 48;

    /**
     * 审核状态标签的显隐阈值（吸顶后才生效）：下滑 {@code CHIPS_HIDE} dp 收起，
     * 上滑 {@code CHIPS_SHOW} dp 恢复。恢复距离比隐藏短，避免要滚回很远才看得见筛选。
     */
    private static final int CHIPS_HIDE_DP = 72;
    private static final int CHIPS_SHOW_DP = 32;

    /** 方向判定状态机；每次滚动采样都会更新 */
    private ScrollChromeState scrollChrome;
    /** 审核状态标签所在的横向滚动容器（吸顶时需要它自身的高度与背景） */
    private HorizontalScrollView chipStatusScroll;
    /** 审核状态标签当前的滑动位移（完全收起时等于自身高度的负值） */
    private float chipsHideOffset;
    /** 状态标签收起进度：0 = 完全展开，1 = 完全收起（由动画驱动） */
    private float chipsProgress;
    /** 状态标签收起动画的目标值，用于避免重复启动同一目标的动画 */
    private float chipsTarget;
    private ValueAnimator chipsAnimator;
    /** 状态标签行是否已铺上吸顶底色（避免滚动时每帧重复设置背景） */
    private boolean chipsSurfacePainted;
    /** 最近一次滚动容器的 scrollY，布局变化后重新套用吸顶位置时使用 */
    private int lastContribScrollY;
    /** 分类标签当前是否处于吸顶状态（布局变化后与之比对，避免抖动误判） */
    private boolean contribPinned;
    /** 布局变化后重新套用吸顶位置的监听器（销毁时移除） */
    private ViewTreeObserver.OnGlobalLayoutListener contribLayoutListener;
    /** 底栏是否被滚动隐藏（true 表示已隐藏） */
    private boolean navChromeHidden;
    /** 隐藏底栏时需要平移的高度（底栏高度 + 下外边距），首次隐藏时实测 */
    private int navChromeShift;
    /**
     * 页面选择器下圆角的当前半径（px）。
     *
     * <p>与底栏合并时下圆角为 0（两块表面拼成一整条），底栏随滚动隐藏后
     * 补间到胶囊半径，页面选择器变成单行圆角胶囊，投影也随之收到它自己身上。
     */
    private float pagerBottomCornerPx;
    private ValueAnimator pagerCornerAnimator;
    /** 分页器原始底部内边距（非悬浮贴底独立态叠加系统小横条安全区时以它为基线） */
    private int pagerBasePaddingBottom = -1;
    /** 覆盖层的布局参数刚被改过，读高度前需要同步量一次 */
    private boolean overlayGeometryDirty;
    /** 玻璃层高度的补间（底栏滑出 / 滑回时与位移同步） */
    private ValueAnimator blurAnimator;
    /** 玻璃层顶部裁掉的像素：底栏收起后藏起多出来的那一条（不改高度，避免重采样） */
    private int blurTopInset;

    /** 登录页返回即重新拉取贡献记录，避免用户手动切页 */
    private final ActivityResultLauncher<Intent> loginLauncher = registerForActivityResult(
            new ActivityResultContracts.StartActivityForResult(),
            result -> {
                if (result.getResultCode() == RESULT_OK) {
                    cookieSnapshot = SessionManager.cookie(this);
                    // 登录后重新登记推送令牌（携带新的 userId）
                    FcmManager.ensureToken(this);
                    reload();
                    // 登录页 finish 时不能再弹 Snackbar，成功提示统一回到主界面展示
                    Feedback.show(this, R.string.login_success);
                }
            });

    /** 预见性返回回调（D2）：在全部非「歌曲百科」顶层 Tab 启用，首页放行系统退场 */
    private OnBackPressedCallback backCallback;
    @Nullable
    private View predictiveBackPage;
    /** 双 UI 切换事务活体壳注册（F-06） */
    private UiSwitchCoordinator.LiveShell uiSwitchShell;

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        // 若上次跨 UI 切换途中进程异常中断，自动回滚到原风格并保留草稿
        UiSwitchCoordinator.recoverIncompleteSwitchIfNeeded(this, getIntent());
        // 双 UI：界面风格为 COUI 时，主界面交给 COUI 外壳（原版页面代码保持不变），
        // 并透传通知点击 / 推送查询 / 未通过原因跳转所需的全部 Intent Extras。
        if (AppearanceManager.isCoui(this)
                && !UiSwitchCoordinator.isActiveSwitchTarget(
                        this, getIntent(), AppearanceManager.UI_STYLE_CLASSIC)) {
            // 本实例没有加载任何视图，后续生命周期回调必须跳过原版逻辑
            redirectingToCoui = true;
            Intent forward = new Intent(this, com.auramusic.wiki.classic.coui.CouiMainActivity.class);
            if (getIntent() != null && getIntent().getExtras() != null) {
                forward.putExtras(getIntent().getExtras());
            }
            forward.addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_CLEAR_TOP);
            startActivity(forward);
            finish();
            return;
        }
        setContentView(R.layout.activity_main);

        toolbar = findViewById(R.id.toolbar);
        setSupportActionBar(toolbar);

        bottomNav = findViewById(R.id.bottom_nav);
        navShell = findViewById(R.id.nav_shell);
        pageWiki = findViewById(R.id.wiki_view);
        wikiView = (WikiQueryView) pageWiki;
        pageContributions = findViewById(R.id.page_contributions);
        pageDownload = findViewById(R.id.page_download);
        downloadView = (SoundCloudDownloadView) pageDownload;
        pageAlbumUpload = findViewById(R.id.page_album_upload);
        albumUploadView = (AlbumUploadView) pageAlbumUpload;
        downloadView.setHandoffListener(() -> {
            selectBottomNavItem(DEST_ALBUM_UPLOAD);
            switchDestination(DEST_ALBUM_UPLOAD);
        });

        // 顶栏上传进度：封面 / 歌曲在途时显示实时百分比，全部结束后自动收起
        toolbarUploadProgress = findViewById(R.id.pb_toolbar_upload);
        AnnualHomeCampaignPolicy.bindClassicActivity(this);
        albumUploadView.setUploadListener((percent, active) -> {
            if (toolbarUploadProgress == null) {
                return;
            }
            toolbarUploadProgress.setIndeterminate(false);
            toolbarUploadProgress.setProgressCompat(percent, true);
            MotionManager.animateVisibility(this, toolbarUploadProgress, active);
        });

        contentHost = findViewById(R.id.content_host);
        bottomOverlay = findViewById(R.id.bottom_overlay);
        overlayContent = findViewById(R.id.overlay_content);
        overlayBlur = findViewById(R.id.overlay_blur);
        wikiView.setOnContentScrollListener(this::requestOverlayBlurUpdate);
        downloadView.setOnContentScrollListener(this::requestOverlayBlurUpdate);
        albumUploadView.setOnContentScrollListener(this::requestOverlayBlurUpdate);

        setupContributions();
        setupBottomOverlay();
        setupMiniAudioPlayer();
        applyNavStyle();
        setupPredictiveBack();

        List<ExpressiveNavBar.Item> navItems = Arrays.asList(
                new ExpressiveNavBar.Item(R.id.nav_download,
                        R.drawable.ic_cloud_download, R.drawable.ic_cloud_download_fill,
                        R.string.nav_download),
                new ExpressiveNavBar.Item(R.id.nav_album_upload,
                        R.drawable.ic_album_upload, R.drawable.ic_album_upload_fill,
                        R.string.nav_album_upload),
                new ExpressiveNavBar.Item(R.id.nav_wiki,
                        R.drawable.ic_wiki_search, R.drawable.ic_wiki_search_fill,
                        R.string.nav_wiki),
                new ExpressiveNavBar.Item(R.id.nav_contributions,
                        R.drawable.ic_wiki_book, R.drawable.ic_wiki_book_fill,
                        R.string.nav_contributions));
        bottomNav.setItems(navItems);
        useNavRail = WindowLayoutMetrics.useNavigationRail(
                WindowLayoutMetrics.screenWidthDp(this),
                WindowLayoutMetrics.screenHeightDp(this));
        railHost = findViewById(R.id.rail_host);
        railShell = findViewById(R.id.rail_shell);
        railBlur = findViewById(R.id.rail_blur);
        navRail = findViewById(R.id.nav_rail);
        navRailDivider = findViewById(R.id.nav_rail_divider);
        mainContentCol = findViewById(R.id.main_content_col);
        if (useNavRail) {
            // 侧栏模式下把状态栏与左右挖孔内边距交由主壳精细分配：贴边侧栏铺满状态栏+摄像头侧，内容列精准避让
            statusBarInset = handOverTopInsetToContent();
            if (railHost != null) {
                railHost.setVisibility(View.VISIBLE);
            }
            if (navRail != null) {
                navRail.setVertical(true);
                navRail.setItems(navItems);
                navRail.setOnItemSelectedListener(itemId -> {
                    if (syncingNavSelection) {
                        return true;
                    }
                    HapticsManager.toggle(navRail);
                    switchDestination(destinationForMenu(itemId));
                    return true;
                });
                navRail.setOnItemReselectedListener(itemId -> {
                    if (!syncingNavSelection) {
                        HapticsManager.tap(navRail);
                        scrollCurrentDestinationToTop(destinationForMenu(itemId));
                    }
                });
            }
            if (railBlur != null && contentHost != null) {
                railBlur.setSourceView(contentHost);
            }
            if (railShell != null) {
                railShell.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> syncRailBlurBounds());
            }
            navChromeHidden = true;
            if (navShell != null) {
                navShell.setVisibility(View.GONE);
            }
            applyNavStyle();
        }
        bottomNav.setOnItemSelectedListener(itemId -> {
            if (syncingNavSelection) {
                return true;
            }
            HapticsManager.toggle(bottomNav);
            switchDestination(destinationForMenu(itemId));
            return true;
        });
        bottomNav.setOnItemReselectedListener(itemId -> {
            if (!syncingNavSelection) {
                HapticsManager.tap(bottomNav);
                scrollCurrentDestinationToTop(destinationForMenu(itemId));
            }
        });

        // 首次进入 v1.3.0 时展示一次性更新亮点抽屉（含一键体验 COUI 17，并收编旧版默认外观提示）
        bottomOverlay.post(this::maybeShowWhatsNew);

        requestNotificationPermission();
        AuditPollingService.startIfEnabled(this);
        // 低频检查下载目录的自动清理条件（阈值 / 周期）
        DownloadStore.maybeAutoClean(this);
        // 启动静默检查更新：每天最多一次，只有发现新版本才弹出提示
        UpdateSheet.checkSilently(this);

        Intent launchIntent = getIntent();
        String launchLogicalTab = UiSwitchCoordinator.resolveLaunchLogicalTab(
                launchIntent == null ? null : launchIntent.getStringExtra(UiSwitchCoordinator.EXTRA_SWITCH_TAB),
                launchIntent == null ? null : launchIntent.getStringExtra(EXTRA_SONG_QUERY),
                launchIntent == null ? null : launchIntent.getStringExtra(EXTRA_FOCUS_KEY),
                launchIntent == null ? null : launchIntent.getStringExtra(EXTRA_FOCUS_ALBUM),
                launchIntent != null && launchIntent.hasExtra(EXTRA_DESTINATION),
                launchIntent == null ? DEST_WIKI : launchIntent.getIntExtra(EXTRA_DESTINATION, DEST_WIKI),
                WikiPrefs.lastLogicalTab(this));
        int startDestination = UiSwitchCoordinator.classicDestinationFromTab(launchLogicalTab);

        if (savedInstanceState != null) {
            wikiView.restoreState(savedInstanceState);
            destination = savedInstanceState.getInt("destination", startDestination);
            currentType = savedInstanceState.getInt("current_type", NetEaseWikiClient.TYPE_VALUES[0]);
            currentPage = Math.max(1, savedInstanceState.getInt("current_page", 1));
            int savedStatus = savedInstanceState.getInt("current_status", Integer.MIN_VALUE);
            currentStatus = savedStatus == Integer.MIN_VALUE ? null : savedStatus;
        } else {
            destination = startDestination;
            // 无历史时展示初始引导；有历史则恢复上次查询
            wikiView.restoreLastQuery();
        }

        // 先注册活体壳，并在目标 UI 恢复草稿成功后再正式提交切换事务（F-06）
        registerUiSwitchLiveShell();
        if (!restoreWorkspaceDraftAndCommitSwitch(getIntent())) {
            return;
        }

        selectBottomNavItem(destination);
        switchDestination(destination);
        // 从推送点击进入时，按载荷决定是否直接切到百科并带词查询
        handlePushIntent(getIntent());

        if (destination == DEST_CONTRIBUTIONS) {
            selectTabForType(currentType);
        }
        // 从「未通过原因」长按进入：切到贡献页并定位到对应卡片
        handleFocusIntent(getIntent());
    }

    /**
     * 处理推送 / 外部 Intent 的落点。
     *
     * <p>规则：带查询词 → 切到「歌曲百科」并直接发起查询；
     * 否则按 {@link #EXTRA_DESTINATION} 切换目的地。重复调用是幂等的。
     */
    private void handlePushIntent(@Nullable Intent intent) {
        if (intent == null) {
            return;
        }
        String query = intent.getStringExtra(EXTRA_SONG_QUERY);
        if (query != null && !query.trim().isEmpty()) {
            // 消费掉查询词，避免旋转重建时重复触发
            intent.removeExtra(EXTRA_SONG_QUERY);
            selectBottomNavItem(DEST_WIKI);
            switchDestination(DEST_WIKI);
            wikiView.queryFromInput(query.trim());
            return;
        }
        int dest = intent.getIntExtra(EXTRA_DESTINATION, destination);
        if (dest != destination) {
            selectBottomNavItem(dest);
            switchDestination(dest);
        }
    }

    // ------------------------------------------------------------------
    // 从「未通过原因」长按跳转到贡献卡片
    // ------------------------------------------------------------------

    /**
     * 消费定位 Intent（幂等：读取后立即移除，旋转重建不会重复跳转）。
     *
     * <p>定位只做「找到它在第几页」这一件事：先按条目自身的分类逐页扫描拿到全局下标，
     * 再切到该分类并直接加载对应页码，最后由 {@link #renderFetchedPage} 负责滚动与强调。
     * 这样不会把用户的搜索框改写成专辑名，也不会把列表切成检索结果。
     */
    private void handleFocusIntent(@Nullable Intent intent) {
        if (intent == null) {
            return;
        }
        String album = intent.getStringExtra(EXTRA_FOCUS_ALBUM);
        String focusKey = intent.getStringExtra(EXTRA_FOCUS_KEY);
        if (focusKey != null && !focusKey.trim().isEmpty()) {
            String cleanKey = focusKey.trim();
            int type = intent.getIntExtra(EXTRA_FOCUS_TYPE, 0);
            long submit = intent.getLongExtra(EXTRA_FOCUS_SUBMIT, 0L);
            String name = album == null ? "" : album.trim();
            intent.removeExtra(EXTRA_FOCUS_KEY);
            intent.removeExtra(EXTRA_FOCUS_TYPE);
            intent.removeExtra(EXTRA_FOCUS_SUBMIT);
            AuditInbox.markRead(this, cleanKey);
            refreshUnreadState();
            focusEntry(cleanKey, name, type, submit);
            return;
        }
        if (album == null || album.trim().isEmpty()) {
            return;
        }
        long time = intent.getLongExtra(EXTRA_FOCUS_TIME, 0L);
        int category = intent.getIntExtra(EXTRA_FOCUS_CATEGORY, RejectArchive.CAT_OTHER);
        intent.removeExtra(EXTRA_FOCUS_ALBUM);
        intent.removeExtra(EXTRA_FOCUS_TIME);
        intent.removeExtra(EXTRA_FOCUS_CATEGORY);
        focusContribution(album.trim(), time, category);
    }

    /** 定位扫描的页大小、单类型页数上限与每波并发页数 */
    private static final int FOCUS_SCAN_PAGE_SIZE = 100;
    private static final int FOCUS_SCAN_MAX_PAGES = 40;
    private static final int FOCUS_SCAN_WAVE = 8;
    /** 扫描结果缓存时长：短时间内连续长按不同条目时不再重复翻页 */
    private static final long FOCUS_SCAN_TTL_MS = 90 * 1000L;
    /** 审核通知必然晚于提交：留 5 分钟服务端时间误差 */
    private static final long FOCUS_NOTICE_SKEW_MS = 5 * 60 * 1000L;

    /**
     * 定位扫描池。
     *
     * <p>单个分类最多近 3000 条（约 28 页），串行翻页要好几秒；这里按波并发拉取，
     * 命中「未采纳 + 早于通知」的确定目标后立即停手，最近的条目通常一波就够。
     */
    private static final ExecutorService FOCUS_SCAN_POOL =
            Executors.newFixedThreadPool(FOCUS_SCAN_WAVE, runnable -> {
                Thread thread = new Thread(runnable, "contrib-focus-scan");
                thread.setDaemon(true);
                return thread;
            });

    /** 定位请求代际：用户连续长按不同条目时只认最后一次 */
    private int focusGeneration;

    /** 待强调的条目稳定键；定位扫描在后台线程写、渲染在主线程读 */
    private volatile String pendingFocusKey;
    private String pendingFocusName;
    private long pendingFocusTime;
    /** 跳转过程中抑制分类 / 状态的自动重载，避免多打一次请求 */
    private boolean suppressReload;

    /** 按类型缓存的扫描结果（名称 + 下标 + 状态 + 提交时间） */
    private final Map<Integer, FocusScan> focusScans = new ConcurrentHashMap<>();

    /** 一条扫描到的贡献记录：只保留定位需要的字段，避免缓存整页对象 */
    private static final class FocusCandidate {
        final String name;
        final int type;
        final int index;
        final int status;
        final long createTime;
        final String key;

        FocusCandidate(String name, int type, int index, int status, long createTime, String key) {
            this.name = name;
            this.type = type;
            this.index = index;
            this.status = status;
            this.createTime = createTime;
            this.key = key;
        }
    }

    private static final class FocusScan {
        final long at;
        final List<FocusCandidate> items;
        /** 已扫描到的页数（被早停时小于 {@link #pages}） */
        final int scanned;
        final int pages;
        final int total;

        FocusScan(long at, List<FocusCandidate> items, int scanned, int pages, int total) {
            this.at = at;
            this.items = items;
            this.scanned = scanned;
            this.pages = pages;
            this.total = total;
        }
    }

    /** 定位结果：分类 + 全局下标 + 稳定键 */
    private static final class FocusTarget {
        final int type;
        final int index;
        final String key;

        FocusTarget(int type, int index, String key) {
            this.type = type;
            this.index = index;
            this.key = key;
        }
    }

    private void focusContribution(String album, long time, int category) {
        if (!SessionManager.isLoggedIn(this)) {
            Feedback.show(findViewById(R.id.bottom_overlay), R.string.contrib_error_not_logged_in);
            return;
        }
        pendingFocusName = album;
        pendingFocusTime = time;
        if (destination != DEST_CONTRIBUTIONS) {
            selectBottomNavItem(DEST_CONTRIBUTIONS);
            // 自定义底栏在「重复选中同一项」时不会回调，这里补一次兜底
            if (destination != DEST_CONTRIBUTIONS) {
                switchDestination(DEST_CONTRIBUTIONS);
            }
        }
        final int focusGen = ++focusGeneration;
        Feedback.show(findViewById(R.id.bottom_overlay), R.string.contrib_focus_locating);
        new Thread(() -> {
            FocusTarget found = null;
            try {
                found = locateContribution(album, time, category, focusGen);
            } catch (WikiException e) {
                Log.w(TAG, "定位贡献失败：" + e.getMessage(), e);
            }
            final FocusTarget result = found;
            runOnUiThread(() -> {
                if (focusGen != focusGeneration || isFinishing() || isDestroyed()) {
                    return;
                }
                if (result == null) {
                    pendingFocusName = null;
                    pendingFocusTime = 0L;
                    Feedback.show(findViewById(R.id.bottom_overlay),
                            getString(R.string.contrib_focus_not_found, album));
                    return;
                }
                pendingFocusKey = result.key;
                applyFocus(result.type, result.index);
            });
        }, "contrib-focus").start();
    }

    /**
     * 按稳定键定位并跳转到某条贡献卡片。
     *
     * <p>审核结果可能来自很久以前提交的条目，而列表按提交时间倒序：只切到贡献页会停在
     * 最新一页，目标卡片根本不在可视范围。这里先按稳定键找到「分类 + 全局下标」，
     * 再走既有的加载该页 / 滚动 / 强调链路，历史条目也能直接跳到眼前。
     *
     * @param type  条目所属查询类型，0 表示未知（逐类扫描）
     */
    private void focusEntry(String key, String name, int type, long submitTime) {
        if (!SessionManager.isLoggedIn(this)) {
            Feedback.show(findViewById(R.id.bottom_overlay), R.string.contrib_error_not_logged_in);
            return;
        }
        pendingFocusName = name;
        pendingFocusTime = submitTime;
        if (destination != DEST_CONTRIBUTIONS) {
            selectBottomNavItem(DEST_CONTRIBUTIONS);
            if (destination != DEST_CONTRIBUTIONS) {
                switchDestination(DEST_CONTRIBUTIONS);
            }
        }
        final int focusGen = ++focusGeneration;
        Feedback.show(findViewById(R.id.bottom_overlay), R.string.contrib_focus_locating);
        final int[] types = type > 0 ? new int[]{type} : focusTypesFor(RejectArchive.CAT_OTHER);
        new Thread(() -> {
            final FocusTarget result = locateByKey(key, submitTime, types, focusGen);
            runOnUiThread(() -> {
                if (focusGen != focusGeneration || isFinishing() || isDestroyed()) {
                    return;
                }
                if (result == null) {
                    pendingFocusName = null;
                    pendingFocusTime = 0L;
                    Feedback.show(findViewById(R.id.bottom_overlay),
                            getString(R.string.contrib_focus_not_found, name));
                    return;
                }
                pendingFocusKey = result.key;
                applyFocus(result.type, result.index);
            });
        }, "contrib-focus-entry").start();
    }

    /**
     * 按稳定键逐页查找目标条目。
     *
     * <p>列表按提交时间倒序，所以「整页都比目标提交时间更早」时该分类里不可能再有它，
     * 可以提前结束；已知具体分类时只翻一个分类，历史条目通常一两页就能命中。
     */
    @Nullable
    private FocusTarget locateByKey(String key, long submitTime, int[] types, int gen) {
        for (int type : types) {
            int offset = 0;
            for (int page = 0; page < FOCUS_SCAN_MAX_PAGES; page++) {
                if (gen != focusGeneration) {
                    return null;
                }
                NetEaseWikiClient.Page result;
                try {
                    result = NetEaseWikiClient.fetchPage(this, type, null, offset,
                            FOCUS_SCAN_PAGE_SIZE, null);
                } catch (WikiException e) {
                    Log.w(TAG, "按键定位扫描失败 type=" + type + "：" + e.getMessage());
                    break;
                }
                List<Contribution> items = result.items;
                for (int i = 0; i < items.size(); i++) {
                    Contribution item = items.get(i);
                    if (item != null && key.equals(item.stableKey())) {
                        return new FocusTarget(type, offset + i, key);
                    }
                }
                if (items.size() < FOCUS_SCAN_PAGE_SIZE) {
                    break;
                }
                Contribution last = items.get(items.size() - 1);
                if (submitTime > 0L && last != null && last.createTime > 0L
                        && last.createTime < submitTime) {
                    break;
                }
                offset += FOCUS_SCAN_PAGE_SIZE;
            }
        }
        return null;
    }

    /** 项目类型 → 需要扫描的贡献分类；不确定时退回全部类型。 */
    private static int[] focusTypesFor(int category) {
        switch (category) {
            case RejectArchive.CAT_ALBUM:
                return new int[]{NetEaseWikiClient.TYPE_ALBUM_SUPPLEMENT};
            case RejectArchive.CAT_FIX_ALBUM:
                return new int[]{NetEaseWikiClient.TYPE_ALBUM};
            case RejectArchive.CAT_FIX_SONG:
                return new int[]{NetEaseWikiClient.TYPE_SONG};
            case RejectArchive.CAT_FIX_ARTIST:
                return new int[]{NetEaseWikiClient.TYPE_ARTIST};
            case RejectArchive.CAT_LYRIC:
                return new int[]{NetEaseWikiClient.TYPE_LYRIC};
            case RejectArchive.CAT_TRANSLATION:
                return new int[]{NetEaseWikiClient.TYPE_LYRIC_TRANSLATION};
            case RejectArchive.CAT_FIX:
                return new int[]{NetEaseWikiClient.TYPE_ALBUM, NetEaseWikiClient.TYPE_SONG,
                        NetEaseWikiClient.TYPE_ARTIST};
            default:
                return new int[]{NetEaseWikiClient.TYPE_ALBUM_SUPPLEMENT,
                        NetEaseWikiClient.TYPE_ALBUM, NetEaseWikiClient.TYPE_SONG,
                        NetEaseWikiClient.TYPE_ARTIST, NetEaseWikiClient.TYPE_LYRIC,
                        NetEaseWikiClient.TYPE_LYRIC_TRANSLATION};
        }
    }

    /**
     * 分页扫描目标所在的分类与全局下标。
     *
     * <p>必须扫完整个分类再决定：同名条目可能有多次提交（先未采纳、后审核通过），
     * 列表按提交时间倒序，「先遇到哪条就返回」会选中较新的审核通过记录。
     *
     * @return 定位结果；找不到返回 {@code null}
     */
    @Nullable
    private FocusTarget locateContribution(String album, long time, int category, int gen)
            throws WikiException {
        FocusCandidate best = null;
        for (int type : focusTypesFor(category)) {
            if (gen != focusGeneration) {
                return null;
            }
            FocusCandidate candidate;
            try {
                candidate = scanType(type, album, time, gen);
            } catch (WikiException e) {
                Log.w(TAG, "定位扫描失败 type=" + type + "：" + e.getMessage());
                continue;
            }
            if (gen != focusGeneration) {
                return null;
            }
            if (candidate != null && (best == null || better(candidate, best, time))) {
                best = candidate;
            }
        }
        return best == null ? null : new FocusTarget(best.type, best.index, best.key);
    }

    /**
     * 按波扫描一个分类，返回最佳匹配。
     *
     * <p>第一页先拿到总页数，之后每波并发 {@link #FOCUS_SCAN_WAVE} 页。
     * 一旦出现「未采纳且提交早于通知」的确定目标就停止翻更早的页 —— 最近的条目
     * 通常在第一波内命中，不必等整个分类翻完；找不到时才逐波向更早的记录推进。
     */
    @Nullable
    private FocusCandidate scanType(int type, String target, long time, int gen)
            throws WikiException {
        long started = android.os.SystemClock.uptimeMillis();
        List<FocusCandidate> collected;
        int scanned;
        int pages;
        int total;
        FocusScan cached = focusScans.get(type);
        if (cached != null && System.currentTimeMillis() - cached.at < FOCUS_SCAN_TTL_MS) {
            FocusCandidate hit = bestMatch(cached.items, target, time);
            if (decisive(hit, time) || cached.scanned >= cached.pages) {
                return hit;
            }
            // 上一次扫描被早停打断：从断点继续向更早的记录翻
            collected = new ArrayList<>(cached.items);
            scanned = cached.scanned;
            pages = cached.pages;
            total = cached.total;
        } else {
            NetEaseWikiClient.Page first = NetEaseWikiClient.fetchPage(this, type, null, 0,
                    FOCUS_SCAN_PAGE_SIZE, null);
            if (gen != focusGeneration) {
                return null;
            }
            if (first.items.isEmpty()) {
                focusScans.put(type, new FocusScan(System.currentTimeMillis(),
                        Collections.emptyList(), 0, 0, 0));
                return null;
            }
            total = first.total;
            pages = first.pageCount > 0
                    ? first.pageCount
                    : Math.max(1, (total + FOCUS_SCAN_PAGE_SIZE - 1) / FOCUS_SCAN_PAGE_SIZE);
            pages = Math.min(pages, FOCUS_SCAN_MAX_PAGES);
            collected = new ArrayList<>();
            addCandidates(collected, first.items, 0, type);
            scanned = 1;
            FocusCandidate hit = bestMatch(collected, target, time);
            if (decisive(hit, time)) {
                // 首页就命中（最近的条目大多如此）：直接结束，扫描结果留给下次复用
                focusScans.put(type, new FocusScan(System.currentTimeMillis(),
                        collected, scanned, pages, total));
                Log.d(TAG, "定位扫描 type=" + type + " 首页命中 耗时="
                        + (android.os.SystemClock.uptimeMillis() - started) + "ms");
                return hit;
            }
        }

        FocusCandidate best = bestMatch(collected, target, time);
        boolean stopped = decisive(best, time);
        while (scanned < pages && !stopped) {
            int from = scanned;
            int to = Math.min(pages, from + FOCUS_SCAN_WAVE);
            List<Future<NetEaseWikiClient.Page>> futures = new ArrayList<>();
            for (int p = from; p < to; p++) {
                final int offset = p * FOCUS_SCAN_PAGE_SIZE;
                futures.add(FOCUS_SCAN_POOL.submit(() ->
                        NetEaseWikiClient.fetchPage(MainActivity.this, type, null, offset,
                                FOCUS_SCAN_PAGE_SIZE, null)));
            }
            for (int i = 0; i < futures.size(); i++) {
                int pageIndex = from + i;
                scanned++;
                try {
                    List<Contribution> items = futures.get(i).get(15, TimeUnit.SECONDS).items;
                    addCandidates(collected, items, pageIndex * FOCUS_SCAN_PAGE_SIZE, type);
                } catch (Exception e) {
                    Log.w(TAG, "定位扫描第 " + (pageIndex + 1) + " 页失败：" + e.getMessage());
                }
            }
            if (gen != focusGeneration) {
                return null;
            }
            best = bestMatch(collected, target, time);
            if (decisive(best, time)) {
                // 已锁定未采纳且早于通知的记录，更早的页不可能更贴切
                stopped = true;
            }
        }
        focusScans.put(type, new FocusScan(System.currentTimeMillis(),
                collected, scanned, pages, total));
        Log.d(TAG, "定位扫描 type=" + type + " 共" + pages + "页 实扫" + scanned + "页 总数="
                + total + " 早停=" + stopped + " 耗时="
                + (android.os.SystemClock.uptimeMillis() - started) + "ms");
        return best;
    }

    private void addCandidates(List<FocusCandidate> out, List<Contribution> items, int base, int type) {
        for (int i = 0; i < items.size(); i++) {
            Contribution item = items.get(i);
            if (item == null) {
                continue;
            }
            out.add(new FocusCandidate(item.displayName(), type, base + i,
                    item.status, item.createTime, item.stableKey()));
        }
    }

    /** 在已扫描到的记录里挑出与名称匹配、且最合理的一条。 */
    @Nullable
    private static FocusCandidate bestMatch(List<FocusCandidate> candidates, String target, long time) {
        FocusCandidate best = null;
        for (FocusCandidate candidate : candidates) {
            if (!focusNameEquals(candidate.name, target)) {
                continue;
            }
            if (best == null || better(candidate, best, time)) {
                best = candidate;
            }
        }
        return best;
    }

    /** 未采纳且提交不晚于通知：可以确定就是这条，无需继续翻更早的记录。 */
    private static boolean decisive(FocusCandidate candidate, long time) {
        return candidate != null
                && focusStatusRank(candidate.status) == 0
                && (time <= 0 || candidate.createTime <= time + FOCUS_NOTICE_SKEW_MS);
    }

    /**
     * 同名条目里挑最合理的一条。
     *
     * <p>归档里的通知全部是「未通过」，因此未采纳记录优先；其次提交时间必须早于通知
     * （通知不可能早于提交），在满足条件的记录里取离通知最近的一条。
     */
    private static boolean better(FocusCandidate candidate, FocusCandidate best, long time) {
        int rank = focusStatusRank(candidate.status);
        int bestRank = focusStatusRank(best.status);
        if (rank != bestRank) {
            return rank < bestRank;
        }
        boolean before = time <= 0 || candidate.createTime <= time + FOCUS_NOTICE_SKEW_MS;
        boolean bestBefore = time <= 0 || best.createTime <= time + FOCUS_NOTICE_SKEW_MS;
        if (before != bestBefore) {
            return before;
        }
        if (before) {
            return candidate.createTime > best.createTime;
        }
        return Math.abs(candidate.createTime - time) < Math.abs(best.createTime - time);
    }

    private static int focusStatusRank(int status) {
        switch (status) {
            case Contribution.STATUS_REJECTED:
                return 0;
            case Contribution.STATUS_PARTIAL:
                return 1;
            case Contribution.STATUS_AUDITING:
                return 2;
            case Contribution.STATUS_PENDING:
                return 3;
            case Contribution.STATUS_APPROVED:
                return 4;
            default:
                return 5;
        }
    }

    private static boolean focusNameEquals(String candidate, String target) {
        return focusNameKey(candidate).equals(focusNameKey(target));
    }

    /** 名称归一化：忽略空白、零宽字符与全角 / 半角差异 */
    private static String focusNameKey(String value) {
        if (value == null) {
            return "";
        }
        String v = value.replace('\u00a0', ' ').replace('　', ' ')
                .replaceAll("[\\u200B-\\u200F\\uFEFF]", "")
                .replace('（', '(').replace('）', ')')
                .replace('：', ':').replace('／', '/');
        return v.replaceAll("\\s+", "").toLowerCase(Locale.ROOT);
    }

    /** 切到目标分类并直接加载它所在的那一页。 */
    private void applyFocus(int type, int index) {
        final int page = Math.max(1, index / NetEaseWikiClient.PAGE_SIZE + 1);
        // 搜索条件会把目标过滤掉，这里先清空（同步清空输入框，避免界面与实际条件不一致）
        searchKeyword = "";
        searchDateFrom = 0;
        searchDateTo = 0;
        if (etSearchKeyword != null) {
            etSearchKeyword.setText("");
        }
        if (etSearchKeywordCompact != null) {
            etSearchKeywordCompact.setText("");
        }
        updateSearchDateLabel();
        searching = false;
        scanCache = null;
        pageCache.clear();
        suppressReload = true;
        try {
            if (currentStatus != null && chipStatus != null && chipStatus.getChildCount() > 0) {
                chipStatus.check(chipStatus.getChildAt(0).getId());
            }
            currentStatus = null;
            if (currentType != type) {
                selectTabForType(type);
                currentType = type;
            }
        } finally {
            suppressReload = false;
        }
        Log.d(TAG, "定位跳转 type=" + type + " 全局下标=" + index + " 页码=" + page);
        loadPage(page);
    }

    /**
     * 目标页渲染完成后：滚动到卡片并短暂强调。
     *
     * <p>新一页是先提交给 DiffUtil、再由后台线程把结果交回主线程的，
     * 渲染回调发生时 {@code getCurrentList()} 可能还停留在上一页（实测 60 条 vs 20 条），
     * 因此这里按帧重试几次，直到目标条目真正进入列表。
     */
    private void resolvePendingFocusCard() {
        resolvePendingFocusCard(0);
    }

    private void resolvePendingFocusCard(final int attempt) {
        final String key = pendingFocusKey;
        if (key == null || adapter == null) {
            return;
        }
        int position = -1;
        List<Contribution> current = adapter.getCurrentList();
        for (int i = 0; i < current.size(); i++) {
            Contribution item = current.get(i);
            if (item != null && key.equals(item.stableKey())) {
                position = i;
                break;
            }
        }
        if (position < 0 && attempt < 4) {
            recyclerView.postDelayed(() -> resolvePendingFocusCard(attempt + 1), 50L);
            return;
        }
        pendingFocusKey = null;
        final String name = pendingFocusName;
        pendingFocusName = null;
        pendingFocusTime = 0L;
        Log.d(TAG, "定位命中 position=" + position + " 当前页条数=" + current.size());
        if (position < 0) {
            Feedback.show(findViewById(R.id.bottom_overlay),
                    getString(R.string.contrib_focus_not_found, name == null ? "" : name));
            return;
        }
        // 定位已完成，收起「正在定位…」，把视线让给被强调的卡片
        Feedback.dismiss();
        focusCardAt(position);
    }

    /**
     * 定位并短暂强调目标卡片。
     *
     * <p>不在视口内时先把目标滚到屏幕三分之一处（原生列表的「跳到条目」语义），
     * 再用主色描边 + 轻微放大做一次 Expressive 强调，1.2 秒后恢复原状。
     */
    private void focusCardAt(int position) {
        focusCardAt(position, 0);
    }

    private void focusCardAt(final int position, final int attempt) {
        if (recyclerView == null || adapter == null || position < 0) {
            return;
        }
        recyclerView.post(() -> {
            View item = itemViewAt(position);
            if (item == null) {
                Log.d(TAG, "定位卡片未布局 position=" + position + " 第" + attempt + "次");
                if (attempt < 3) {
                    recyclerView.postDelayed(() -> focusCardAt(position, attempt + 1), 60L);
                }
                return;
            }
            scrollOuterTo(item);
            recyclerView.postDelayed(() -> pulseCard(position, 0), 60L);
        });
    }

    @Nullable
    private View itemViewAt(int position) {
        if (recyclerView == null) {
            return null;
        }
        RecyclerView.ViewHolder holder = recyclerView.findViewHolderForAdapterPosition(position);
        return holder == null ? null : holder.itemView;
    }

    /**
     * 把目标卡片滚到可视区上三分之一处。
     *
     * <p>贡献列表本身高度为 {@code wrap_content} 且禁用了嵌套滚动（由外层
     * {@code contrib_scroll} 统一滚动），因此 {@code scrollToPositionWithOffset}
     * 只会改变列表内部的布局偏移，界面纹丝不动 —— 必须直接滚动外层容器。
     */
    private void scrollOuterTo(View item) {
        if (contribScroll == null || item == null) {
            return;
        }
        int offset = 0;
        View v = item;
        while (v != null && v != contribScroll) {
            offset += v.getTop() - v.getScrollY();
            android.view.ViewParent parent = v.getParent();
            v = parent instanceof View ? (View) parent : null;
        }
        final int target = Math.max(0, offset - Math.max(0, contribScroll.getHeight() / 3));
        Log.d(TAG, "滚动到卡片 offset=" + offset + " target=" + target
                + " 容器高=" + contribScroll.getHeight() + " 高=" + item.getHeight());
        contribScroll.smoothScrollTo(0, target);
    }

    private void pulseCard(int position, int attempt) {
        if (recyclerView == null || adapter == null) {
            return;
        }
        RecyclerView.ViewHolder holder = recyclerView.findViewHolderForAdapterPosition(position);
        if (holder == null) {
            // 布局还没产出这一项：再等一帧，最多重试两次
            if (attempt < 2) {
                recyclerView.postDelayed(() -> pulseCard(position, attempt + 1), 90L);
            }
            return;
        }
        View root = holder.itemView.findViewById(R.id.card_root);
        if (!(root instanceof MaterialCardView)) {
            return;
        }
        MaterialCardView card = (MaterialCardView) root;
        // 记录稳定键：1.2 秒内列表若换了页，不能把新条目当成目标去重绑
        final String key;
        try {
            key = adapter.getCurrentList().get(position).stableKey();
        } catch (Exception e) {
            return;
        }
        final int strokeColor = MaterialColors.getColor(card,
                androidx.appcompat.R.attr.colorPrimary);
        int stroke = getResources().getDimensionPixelSize(R.dimen.stroke_emphasis);
        card.setStrokeWidth(stroke);
        card.setStrokeColor(strokeColor);
        HapticsManager.confirm(card);
        card.animate().scaleX(1.03f).scaleY(1.03f).setDuration(140L)
                .withEndAction(() -> card.animate().scaleX(1f).scaleY(1f)
                        .setDuration(220L).start())
                .start();
        card.postDelayed(() -> {
            // 强调消失走颜色缓动：主色 → 全透明，描边宽度保持到动画结束再归零，
            // 避免「啪」地一下切回默认样式
            ValueAnimator fade = ValueAnimator.ofObject(new ArgbEvaluator(), strokeColor,
                    android.graphics.Color.argb(0,
                            android.graphics.Color.red(strokeColor),
                            android.graphics.Color.green(strokeColor),
                            android.graphics.Color.blue(strokeColor)));
            fade.setDuration(460L);
            fade.setInterpolator(MotionManager.standard(this));
            fade.addUpdateListener(a -> card.setStrokeColor((int) a.getAnimatedValue()));
            fade.addListener(new AnimatorListenerAdapter() {
                @Override
                public void onAnimationEnd(Animator animation) {
                    try {
                        if (position < adapter.getItemCount()
                                && key.equals(adapter.getCurrentList().get(position).stableKey())) {
                            // 重新绑定一次，恢复未读描边等原始样式
                            adapter.notifyItemChanged(position);
                        } else {
                            card.setStrokeWidth(0);
                        }
                    } catch (Exception e) {
                        // 正在计算布局时跳过，卡片下轮滚动会自然重绑
                        card.setStrokeWidth(0);
                    }
                }
            });
            fade.start();
        }, 1200L);
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        if (intent == null) {
            return;
        }
        setIntent(intent);
        handlePushIntent(intent);
        // 应用已在前台时点击通知 / 长按跳转不会走 onResume，这里统一消费
        handleFocusIntent(intent);
        refreshUnreadState();
    }

    @Override
    protected void onSaveInstanceState(@NonNull Bundle outState) {
        super.onSaveInstanceState(outState);
        if (redirectingToCoui) {
            return;
        }
        wikiView.saveState(outState);
        outState.putInt("destination", destination);
        outState.putInt("current_type", currentType);
        outState.putInt("current_page", currentPage);
        outState.putInt("current_status", currentStatus == null ? Integer.MIN_VALUE : currentStatus);
        if (uiSwitchShell != null) {
            UiSwitchCoordinator.DirtySummary dirty = uiSwitchShell.inspectDirty();
            if (dirty.hasAlbumDraft || dirty.hasSoundCloudDraft) {
                UiSwitchDraftStore.save(this, uiSwitchShell.captureDraft());
            }
        }
    }

    private void registerUiSwitchLiveShell() {
        uiSwitchShell = new UiSwitchCoordinator.LiveShell() {
            @NonNull
            @Override
            public UiSwitchCoordinator.DirtySummary inspectDirty() {
                boolean albumDirty = albumUploadView != null && albumUploadView.hasUnsavedDraft();
                boolean scDirty = downloadView != null && downloadView.hasUnsavedDraft();
                boolean activeUp = albumUploadView != null && albumUploadView.hasActiveUpload();
                boolean activeDown = downloadView != null && downloadView.hasActiveDownload();
                return new UiSwitchCoordinator.DirtySummary(
                        albumDirty, scDirty, activeUp, activeDown,
                        UiSwitchCoordinator.tabFromClassicDestination(destination));
            }

            @NonNull
            @Override
            public UiSwitchDraftStore.WorkspaceDraft captureDraft() {
                UiSwitchDraftStore.WorkspaceDraft draft = new UiSwitchDraftStore.WorkspaceDraft();
                draft.logicalTab = UiSwitchCoordinator.tabFromClassicDestination(destination);
                if (albumUploadView != null) {
                    draft.album = albumUploadView.captureDraft();
                }
                if (downloadView != null) {
                    draft.soundCloud = downloadView.captureDraft();
                }
                return draft;
            }

            @Override
            public void discardUnsavedDrafts() {
                if (albumUploadView != null) {
                    albumUploadView.discardLocalDraft();
                }
                if (downloadView != null) {
                    downloadView.discardLocalDraft();
                }
                UiSwitchDraftStore.clear(MainActivity.this);
            }

            @Override
            public void finishAfterSwitchCommitted() {
                if (!isFinishing() && !isDestroyed()) {
                    finish();
                }
            }
        };
        UiSwitchCoordinator.registerLiveShell(uiSwitchShell);
    }

    private boolean restoreWorkspaceDraftAndCommitSwitch(@Nullable Intent incoming) {
        String txId = incoming == null ? null : incoming.getStringExtra(UiSwitchCoordinator.EXTRA_SWITCH_TX_ID);
        if (incoming != null && txId != null) {
            incoming.removeExtra(UiSwitchCoordinator.EXTRA_SWITCH_TX_ID);
            incoming.removeExtra(UiSwitchCoordinator.EXTRA_SWITCH_TAB);
        }
        try {
            UiSwitchDraftStore.LoadResult loaded = UiSwitchDraftStore.load(this);
            if (loaded.parseFailed) {
                Feedback.showLong(this, getString(R.string.ui_switch_restore_failed));
            } else if (loaded.draft != null && loaded.draft.hasContent()) {
                UiSwitchDraftStore.RestoreStats stats = new UiSwitchDraftStore.RestoreStats();
                if (albumUploadView != null) {
                    albumUploadView.restoreDraft(loaded.draft.album, stats);
                }
                if (downloadView != null) {
                    downloadView.restoreDraft(loaded.draft.soundCloud, stats);
                }
                UiSwitchDraftStore.clear(this);
                int missing = stats.missingAlbumCovers + stats.missingAlbumAudios + stats.missingSoundCloudFiles;
                if (missing > 0) {
                    Feedback.showLong(this, getString(R.string.ui_switch_restored_missing_media, missing));
                } else if (txId != null && (stats.albumRestored || stats.soundCloudRestored)) {
                    Feedback.show(this, R.string.ui_switch_restored);
                }
            }
            if (txId != null) {
                UiSwitchCoordinator.commitSwitch(this, txId);
            }
            return true;
        } catch (Throwable t) {
            if (txId != null && UiSwitchCoordinator.rollbackFailedTargetInit(this, txId)) {
                redirectingToCoui = true;
                return false;
            }
            Feedback.showLong(this, getString(R.string.ui_switch_restore_failed));
            return true;
        }
    }

    @Override
    protected void onDestroy() {
        if (uiSwitchShell != null) {
            UiSwitchCoordinator.unregisterLiveShell(uiSwitchShell);
            uiSwitchShell = null;
        }
        generation++;
        statsGeneration++;
        cancelInflight();
        WikiPrefs.get(this).unregisterOnSharedPreferenceChangeListener(displayPrefListener);
        if (contribLayoutListener != null && contribScroll != null) {
            contribScroll.getViewTreeObserver().removeOnGlobalLayoutListener(contribLayoutListener);
            contribLayoutListener = null;
        }
        if (navShell != null) {
            navShell.animate().cancel();
        }
        if (pagerCornerAnimator != null) {
            pagerCornerAnimator.cancel();
            pagerCornerAnimator = null;
        }
        if (chipsAnimator != null) {
            chipsAnimator.cancel();
            chipsAnimator = null;
        }
        if (blurAnimator != null) {
            blurAnimator.cancel();
            blurAnimator = null;
        }
        if (pagerBar != null) {
            pagerBar.animate().cancel();
        }
        // COUI 界面风格下 onCreate 会在初始化视图前直接跳到 COUI 主界面并 finish()，
        // 此时 wikiView 尚未创建，必须判空，否则 onDestroy 会 NPE 导致闪退。
        teardownMiniAudioPlayer();
        if (wikiView != null) {
            wikiView.dispose();
        }
        super.onDestroy();
    }

    // ------------------------------------------------------------------
    // 顶栏菜单：设置入口
    // ------------------------------------------------------------------

    @Override
    public boolean onCreateOptionsMenu(Menu menu) {
        getMenuInflater().inflate(R.menu.menu_main, menu);
        // 顶栏图标统一按主题着色：矢量图标自身是白色，浅色主题下不染色会「白底白图标」
        ColorStateList iconTint = ColorStateList.valueOf(MaterialColors.getColor(toolbar,
                com.google.android.material.R.attr.colorOnSurfaceVariant));
        MenuItem settings = menu.findItem(R.id.action_settings);
        if (settings != null) {
            settings.setIconTintList(iconTint);
        }
        // 应用内消息聚合入口：轻量图标 + 未读角标，统一展示未读审核更新
        MenuItem messages = menu.add(Menu.NONE, R.id.action_messages, 4,
                R.string.msg_title);
        messages.setIcon(R.drawable.ic_notifications);
        messages.setIconTintList(iconTint);
        messages.setShowAsActionFlags(MenuItem.SHOW_AS_ACTION_ALWAYS);
        messagesItem = messages;
        // 专辑上传页在顶栏提供「提交审核」入口：长表单无需滚到底部，
        // 也不与悬浮底栏争夺底部空间。
        MenuItem submit = menu.add(Menu.NONE, R.id.action_submit_album, 50,
                R.string.au_action_submit);
        submit.setIcon(R.drawable.ic_check_circle);
        submit.setIconTintList(iconTint);
        submit.setShowAsActionFlags(MenuItem.SHOW_AS_ACTION_IF_ROOM);
        submit.setVisible(destination == DEST_ALBUM_UPLOAD);
        submitAlbumItem = submit;
        return true;
    }

    @Override
    public boolean onPrepareOptionsMenu(Menu menu) {
        if (submitAlbumItem != null) {
            submitAlbumItem.setVisible(destination == DEST_ALBUM_UPLOAD);
        }
        updateMessageBadge();
        return super.onPrepareOptionsMenu(menu);
    }

    @Override
    public boolean onOptionsItemSelected(@NonNull MenuItem item) {
        if (item.getItemId() == R.id.action_settings) {
            startActivity(new Intent(this, SettingsActivity.class));
            return true;
        }
        if (item.getItemId() == R.id.action_messages) {
            showAuditMessages();
            return true;
        }
        if (item.getItemId() == R.id.action_submit_album) {
            if (albumUploadView != null) {
                albumUploadView.submitFromToolbar();
            }
            return true;
        }
        return super.onOptionsItemSelected(item);
    }

    // ------------------------------------------------------------------
    // 应用内消息：未读审核聚合
    // ------------------------------------------------------------------

    /** 刷新贡献列表「新」标记与顶栏角标。 */
    private void refreshUnreadState() {
        Set<String> keys = AuditInbox.unreadKeys(this);
        if (adapter != null) {
            adapter.setUnreadKeys(keys);
        }
        updateMessageBadge(keys.size());
    }

    private void updateMessageBadge() {
        updateMessageBadge(AuditInbox.unreadCount(this));
    }

    @SuppressLint("UnsafeOptInUsageError")
    private void updateMessageBadge(int count) {
        if (messagesItem == null || toolbar == null) {
            return;
        }
        View anchor = toolbar.findViewById(R.id.action_messages);
        if (anchor == null) {
            // 菜单项的 ActionView 由 Toolbar 在 prepare 之后才创建，
            // 首次刷新时可能还拿不到锚点，延后一帧重试，避免角标一直挂不上
            if (!badgeAttachPending && badgeAttachRetries < MAX_BADGE_ATTACH_RETRIES) {
                badgeAttachPending = true;
                badgeAttachRetries++;
                toolbar.post(() -> {
                    badgeAttachPending = false;
                    updateMessageBadge();
                });
            }
            return;
        }
        if (messageBadge == null) {
            messageBadge = BadgeDrawable.create(this);
        }
        if (anchor != badgeAnchor) {
            // 菜单重建后必须换锚点：同一个 BadgeDrawable 只能挂在一个 ActionView 上
            if (badgeAnchor != null) {
                BadgeUtils.detachBadgeDrawable(messageBadge, badgeAnchor);
            }
            BadgeUtils.attachBadgeDrawable(messageBadge, toolbar, R.id.action_messages);
            badgeAnchor = anchor;
            badgeAttachRetries = 0;
        }
        messageBadge.setNumber(count);
        messageBadge.setVisible(count > 0);
    }

    /** 顶栏消息入口：聚合展示全部未读审核更新。 */
    private void showAuditMessages() {
        AuditPollingService.checkNow(this);
        final List<AuditInbox.Entry> entries = AuditInbox.entries(this);
        if (entries.isEmpty()) {
            // 空态也走同一个底部抽屉：此前用 AlertDialog，与有未读时的抽屉形态完全两种观感
            SheetList.message(this, getString(R.string.msg_title), getString(R.string.msg_empty));
            return;
        }
        String[] labels = new String[entries.size()];
        for (int i = 0; i < entries.size(); i++) {
            AuditInbox.Entry entry = entries.get(i);
            labels[i] = entry.name + " · " + Contribution.statusName(entry.status);
        }
        // 消息列表是浏览型列表，用底部抽屉展示；「全部已读」作为抽屉底部动作
        SheetList.actions(this, getString(R.string.msg_title), labels,
                getString(R.string.msg_mark_all_read),
                () -> {
                    AuditInbox.markAllRead(this);
                    refreshUnreadState();
                },
                which -> {
                    AuditInbox.Entry entry = entries.get(which);
                    AuditInbox.markRead(this, entry.key);
                    refreshUnreadState();
                    if (entry.key.startsWith("push:")) {
                        // 推送写入的占位没有稳定键，只能回到列表页
                        selectBottomNavItem(DEST_CONTRIBUTIONS);
                        switchDestination(DEST_CONTRIBUTIONS);
                        return;
                    }
                    // 按稳定键定位：条目可能是很久以前提交的，列表顶部根本看不到
                    focusEntry(entry.key, entry.name, entry.type, entry.time);
                });
    }

    // ------------------------------------------------------------------
    // 悬浮覆盖式底栏（底栏不占内容高度，且不遮挡内容）
    // ------------------------------------------------------------------

    /**
     * 底栏为悬浮覆盖层，底部留白由覆盖层实测高度承担。
     *
     * <p>若仍由 {@link BaseActivity} 叠加 {@code systemBars / ime} 底部内边距，覆盖层会被
     * 再次顶起并撑高（点击搜索框唤起输入法时表现为「底栏突发放大并全屏遮挡」），
     * 因此这里关闭基类的底部补偿，改由覆盖层自身承接。
     */
    @Override
    protected boolean handlesBottomInsets() {
        return true;
    }

    @Override
    protected boolean handlesHorizontalInsets() {
        return WindowLayoutMetrics.useNavigationRail(
                WindowLayoutMetrics.screenWidthDp(this),
                WindowLayoutMetrics.screenHeightDp(this));
    }

    private void setupBottomOverlay() {
        if (overlayBlur != null && contentHost != null) {
            // 采样整个内容宿主，而不是某一个目的地页面：
            //  1. 切换标签时两页在交叉淡入淡出，采样宿主才能得到「真正压在底栏下方」的合成结果；
            //     若采样正在淡入的新页（alpha 从 0 开始），过渡期间会采到近乎透明的内容，
            //     表现为「模糊短暂消失再恢复」。
            //  2. 目的地切换不再需要更换模糊源，避免一次性的重采样空窗。
            overlayBlur.setSourceView(contentHost);
        }
        if (bottomOverlay != null) {
            ViewCompat.setOnApplyWindowInsetsListener(bottomOverlay, (view, windowInsets) -> {
                // 系统栏底部高度交给底栏外壳自己吸收：
                //   悬浮态 → 变成外壳的下外边距，胶囊浮在手势条之上；
                //   贴底态 → 变成外壳的下内边距，背景一直铺到屏幕底边（不再漏出一条内容）。
                Insets bars = windowInsets.getInsets(
                        WindowInsetsCompat.Type.systemBars() | WindowInsetsCompat.Type.displayCutout());
                Insets gestures = windowInsets.getInsets(
                        WindowInsetsCompat.Type.mandatorySystemGestures());
                boolean rtl = ViewCompat.getLayoutDirection(view) == ViewCompat.LAYOUT_DIRECTION_RTL;
                int safeStart = rtl ? bars.right : bars.left;
                int safeEnd = rtl ? bars.left : bars.right;
                int safeBottom = Math.max(bars.bottom, gestures.bottom);
                boolean edgeChanged = bars.bottom != navBarInset
                        || safeBottom != navBottomSafeInset
                        || (useNavRail && (bars.top != statusBarInset
                                || safeStart != leftSafeInset
                                || safeEnd != rightSafeInset));
                if (edgeChanged) {
                    navBarInset = bars.bottom;
                    navBottomSafeInset = safeBottom;
                    if (useNavRail) {
                        statusBarInset = bars.top;
                        leftSafeInset = safeStart;
                        rightSafeInset = safeEnd;
                        if (mainContentCol != null) {
                            mainContentCol.setPaddingRelative(0, statusBarInset, rightSafeInset, 0);
                        }
                    }
                    applyNavStyle();
                }
                // 输入法用位移避让：padding 会被重新测量成「更高」，正是底栏放大的根因。
                int ime = imeBottomInset(windowInsets);
                if (overlayBottomInset != ime) {
                    overlayBottomInset = ime;
                    applyContentBottomInset();
                }
                view.setTranslationY(-imeOffset(ime));
                requestOverlayBlurUpdate();
                return windowInsets;
            });
            // 输入法动画期间 insets 默认在动画结束后才下发一次，底栏会「瞬移」。
            // 注册动画回调后按帧拿到插值中的 inset，位移与键盘同步，观感才是连续的。
            ViewCompat.setWindowInsetsAnimationCallback(bottomOverlay,
                    new WindowInsetsAnimationCompat.Callback(
                            WindowInsetsAnimationCompat.Callback.DISPATCH_MODE_CONTINUE_ON_SUBTREE) {
                        @NonNull
                        @Override
                        public WindowInsetsCompat onProgress(@NonNull WindowInsetsCompat insets,
                                                             @NonNull List<WindowInsetsAnimationCompat> running) {
                            float imeTransY = -imeOffset(imeBottomInset(insets));
                            bottomOverlay.setTranslationY(imeTransY);
                            miniImeOffsetPx = imeTransY;
                            applyMiniAudioTransform();
                            requestOverlayBlurUpdate();
                            return insets;
                        }

                        @Override
                        public void onEnd(@NonNull WindowInsetsAnimationCompat animation) {
                            // 动画可能被打断在半途，结束（含取消）后按真实 insets 再对齐一次
                            bottomOverlay.post(MainActivity.this::syncOverlayImeOffset);
                        }
                    });
            ViewCompat.requestApplyInsets(bottomOverlay);
            if (bottomOverlay.getParent() instanceof View) {
                View overlayParent = (View) bottomOverlay.getParent();
                overlayParent.addOnLayoutChangeListener((v, left, top, right, bottom,
                                                         oldLeft, oldTop, oldRight, oldBottom) -> {
                    if ((right - left) != (oldRight - oldLeft)) {
                        overlayParent.post(() -> {
                            applyResponsiveBottomBarLayout();
                            syncMiniAudioLiftFromBounds(false);
                        });
                    }
                });
            }
        }
        if (overlayContent != null) {
            overlayContent.addOnLayoutChangeListener((v, left, top, right, bottom,
                                                      oldLeft, oldTop, oldRight, oldBottom) ->
                    syncOverlayBounds());
            overlayContent.post(this::syncOverlayBounds);
        }
    }

    /** 同步玻璃层与覆盖层的实际边界，避免 wrap_content + match_parent 组合把整块量成全屏。 */
    private void syncOverlayBounds() {
        if (overlayContent == null) {
            return;
        }
        int contentHeight = overlayContentHeight();
        if (pagerBar != null && pagerBar.getVisibility() == View.VISIBLE && pagerBar.getHeight() > 0 && (!navChromeHidden || useNavRail)) {
            cachedPagerBaseHeightPx = pagerBar.getHeight();
        }
        if (contentHeight > 0 && contentHeight != overlayHeight) {
            overlayHeight = contentHeight;
            syncMiniAudioLiftFromBounds(false);
            applyContentBottomInset();
        }
        if (overlayBlur == null) {
            return;
        }
        // 玻璃层与底栏外壳共用同一个下外边距，因此高度要扣掉这段间距，
        // 否则模糊层会从胶囊上方多出一条半透明带（悬浮态的底部间距越大越明显）。
        int bottomGap = 0;
        if (navShell != null && navShell.getLayoutParams() instanceof ViewGroup.MarginLayoutParams) {
            bottomGap = ((ViewGroup.MarginLayoutParams) navShell.getLayoutParams()).bottomMargin;
        }
        int blurHeight = Math.max(0, contentHeight - bottomGap + blurHiddenNavHeight());
        FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) overlayBlur.getLayoutParams();
        boolean changed = false;
        if (lp.gravity != Gravity.BOTTOM) {
            lp.gravity = Gravity.BOTTOM;
            changed = true;
        }
        if (lp.height != blurHeight) {
            lp.height = blurHeight;
            changed = true;
        }
        if (changed) {
            overlayBlur.setLayoutParams(lp);
        }
        // 没有补间在跑时，裁剪量必须与「底栏是否已完全收起」严格一致，
        // 否则玻璃层会多出或少掉一条底栏高度的带
        if (blurAnimator == null || !blurAnimator.isRunning()) {
            blurTopInset = blurHiddenNavHeight();
        }
        overlayBlur.setTopInsetPx(blurTopInset);
    }

    /**
     * 底栏已完全收起时玻璃层要多出来的高度（px）。
     *
     * <p>保持「玻璃层高度恒定」：底栏收起后覆盖层布局矮了底栏那么多，这里补回去，
     * 玻璃层就不需要改尺寸 —— 改尺寸会重新分配采样位图，动画期间每帧重建会闪。
     * 视觉上多出来的那一条由 {@link #blurTopInset} 裁掉。
     */
    private int blurHiddenNavHeight() {
        if (navShell == null || navShell.getVisibility() != View.GONE) {
            return 0;
        }
        return Math.max(0, navShell.getHeight());
    }

    /**
     * 玻璃层顶部裁掉的像素：与底栏的滑出 / 滑回同步。
     *
     * <p>只做裁剪不改高度，因此整段动画里采样位图都不重建，不会出现「一层纯蒙版色」的闪现。
     */
    private void animateBlurInsetTo(int targetPx, long durationMs) {
        if (overlayBlur == null) {
            return;
        }
        if (blurAnimator != null) {
            blurAnimator.cancel();
            blurAnimator = null;
        }
        int from = blurTopInset;
        if (durationMs <= 0L || from == targetPx) {
            applyBlurInset(targetPx);
            return;
        }
        ValueAnimator animator = ValueAnimator.ofInt(from, Math.max(0, targetPx));
        blurAnimator = animator;
        animator.setDuration(durationMs);
        animator.setInterpolator(MotionManager.standard(this));
        animator.addUpdateListener(a -> applyBlurInset((int) a.getAnimatedValue()));
        animator.addListener(new AnimatorListenerAdapter() {
            @Override
            public void onAnimationEnd(Animator animation) {
                if (blurAnimator == animation) {
                    blurAnimator = null;
                }
            }
        });
        animator.start();
    }

    private void applyBlurInset(int insetPx) {
        blurTopInset = Math.max(0, insetPx);
        if (overlayBlur != null) {
            overlayBlur.setTopInsetPx(blurTopInset);
        }
        // 投影轮廓与 COUI 合并外框描边的顶边与玻璃层同步，逐帧零分配更新
        if (overlayContent != null) {
            overlayContent.invalidateOutline();
            int insetH = AppearanceManager.isFloatingNav(this) ? px(NAV_MARGIN_H_DP) : 0;
            int navHeight = navShell == null ? 0 : Math.max(0, navShell.getHeight());
            CouiStyleHelper.updateOverlayBorderInsets(
                    overlayContent, insetH, shadowTopInset(navHeight), insetH, navBottomMargin());
        }
    }

    /**
     * 覆盖层当前应有的高度。
     *
     * <p>刚改过底栏的边距 / 高度时 {@code getHeight()} 还是上一帧的值：若直接拿去算
     * 玻璃层高度，切换「悬浮 / 贴底」的那一帧就会多出一条（或少掉一条）半透明带，
     * 下一帧才被纠正 —— 这就是看起来的闪现。此时同步量一次，让玻璃层与底部留白
     * 在同一帧内就落到新尺寸。
     */
    private int overlayContentHeight() {
        if (overlayContent == null) {
            return 0;
        }
        int width = overlayContent.getWidth();
        if (!overlayGeometryDirty || width <= 0) {
            return overlayContent.getHeight();
        }
        overlayGeometryDirty = false;
        overlayContent.measure(
                View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
        int measured = overlayContent.getMeasuredHeight();
        return measured > 0 ? measured : overlayContent.getHeight();
    }

    /**
     * 覆盖层需要为输入法让出的高度。
     *
     * <p>输入法只在 Android 11（API 30）及以上用位移避让：更低版本的窗口本身仍会随输入法
     * 自动缩小，若再位移一次，底栏会被推高「两个键盘」的高度，表现为突然放大或跳到屏幕中部。
     *
     * <p>系统栏底部不再参与位移：悬浮态由底栏外壳的下外边距让开手势条，
     * 贴底态由外壳的下内边距把背景铺到屏幕底边。
     */
    private int imeBottomInset(WindowInsetsCompat windowInsets) {
        return Build.VERSION.SDK_INT >= Build.VERSION_CODES.R
                ? windowInsets.getInsets(WindowInsetsCompat.Type.ime()).bottom : 0;
    }

    /**
     * 输入法弹出时覆盖层的实际位移。
     *
     * <p>IME 的底部 inset 是从屏幕底边算的，已经把导航栏 / 手势区包含在内；
     * 而底栏本身也已经为这段系统区域留过位（悬浮态是下外边距，贴底态是下内边距）。
     * 直接用 -ime 会让底栏和键盘之间多出一整段系统区域高度的空隙，
     * 所以这里把这部分扣掉，让底栏正好落在键盘上方。
     */
    private int imeOffset(int imeBottomInset) {
        int chrome = AppearanceManager.isFloatingNav(this) ? navBarInset : attachedBottomInset();
        return Math.max(0, imeBottomInset - chrome);
    }

    /**
     * 贴底态需要为系统区域让出的高度。
     *
     * <p>只用可见导航栏的高度：{@code mandatorySystemGestures} 是给手势预留的保护区，
     * 往往比导航栏本身高出一截，按它让位会在图标下方留出一大段空白。
     */
    private int attachedBottomInset() {
        return navBarInset > 0 ? navBarInset : navBottomSafeInset;
    }

    /**
     * 按当前真实 insets 重新对齐覆盖层的输入法位移。
     *
     * <p>输入法的进出是逐帧动画：期间若窗口被切换（打开其它 Activity、切后台、
     * 弹窗夺取焦点），动画会停在中间某一帧，之后又可能等不到最终那次 insets 下发，
     * 覆盖层就永久停在「被键盘顶起」的位置——表现为底栏固定卡在页面中部。
     * 窗口重新获得焦点与动画结束时各对齐一次，可自行纠正这种半途状态。
     */
    private void syncOverlayImeOffset() {
        if (bottomOverlay == null) {
            return;
        }
        WindowInsetsCompat root = ViewCompat.getRootWindowInsets(bottomOverlay);
        int ime = root == null ? 0 : imeBottomInset(root);
        float imeTransY = -imeOffset(ime);
        bottomOverlay.setTranslationY(imeTransY);
        miniImeOffsetPx = imeTransY;
        applyMiniAudioTransform();
        if (overlayBottomInset != ime) {
            overlayBottomInset = ime;
            applyContentBottomInset();
        }
        requestOverlayBlurUpdate();
    }

    /** 把覆盖层的输入法位移与底部留白一起归零（离开页面时的兜底归位）。 */
    private void resetOverlayImeOffset() {
        if (miniImeOffsetPx != 0f) {
            miniImeOffsetPx = 0f;
            applyMiniAudioTransform();
        }
        if (bottomOverlay != null && bottomOverlay.getTranslationY() != 0f) {
            bottomOverlay.setTranslationY(0f);
            requestOverlayBlurUpdate();
        }
        if (overlayBottomInset != 0) {
            overlayBottomInset = 0;
            applyContentBottomInset();
        }
    }

    /** 首次进入 v1.3.0 时弹出一次性更新亮点抽屉，关闭或切换后不再打扰。 */
    private void maybeShowWhatsNew() {
        if (isFinishing() || isDestroyed()) {
            return;
        }
        WhatsNewSheet.showIfNeeded(this);
    }

    /**
     * 把覆盖层高度补成滚动内容的底部留白。
     *
     * <p>两个目的地页面的滚动容器都关闭了 {@code clipToPadding}，因此留白只影响「能滚多远」，
     * 内容本身依然从半透明底栏下穿过并被模糊，视觉上不会出现被硬切的黑边。
     */
    private void applyContentBottomInset() {
        int imeInset = overlayBottomInset;
        int miniInset = miniPlayerInset();
        if (contribScroll != null) {
            // 贡献页：整块覆盖层（页面选择器 + 底栏）+ 迷你播放器留白；
            // 侧栏并排态两者处于同一水平基准行，取较大占位即可避免底部过度留白。
            int contribBottom = (useNavRail && isRailBottomSideBySide())
                    ? Math.max(overlayHeight, railBottomMarginPx() + miniInset)
                    : (overlayHeight + miniInset);
            contribScroll.setPadding(contribScroll.getPaddingLeft(), contribScroll.getPaddingTop(),
                    contribScroll.getPaddingRight(), contribBottom + imeInset);
        }
        if (wikiView != null) {
            wikiView.setBottomInset(navOnlyInset() + miniInset + imeInset);
        }
        if (downloadView != null) {
            downloadView.setBottomInset(navOnlyInset() + miniInset + imeInset);
        }
        if (albumUploadView != null) {
            albumUploadView.setBottomInset(navOnlyInset() + miniInset + imeInset);
        }
    }

    private int miniPlayerInset() {
        if (miniAudioBar == null || !miniBarShown) {
            return 0;
        }
        int h = miniAudioBar.getHeight();
        return (h > 0 ? h : px(64)) + px(8);
    }

    private void setupMiniAudioPlayer() {
        miniAudioBar = findViewById(R.id.mini_audio_bar);
        miniAudioCover = findViewById(R.id.mini_audio_cover);
        miniAudioTitle = findViewById(R.id.mini_audio_title);
        miniAudioSubtitle = findViewById(R.id.mini_audio_subtitle);
        miniAudioPlayContainer = findViewById(R.id.mini_audio_play_container);
        miniAudioPlay = findViewById(R.id.mini_audio_play);
        miniAudioNext = findViewById(R.id.mini_audio_next);
        miniAudioClose = findViewById(R.id.mini_audio_close);
        miniAudioProgress = findViewById(R.id.mini_audio_progress);
        if (miniAudioBar == null) {
            return;
        }
        if (bottomOverlay != null) {
            ViewCompat.setTranslationZ(bottomOverlay, px(8));
        }
        ViewCompat.setTranslationZ(miniAudioBar, px(10));
        applyResponsiveMiniBarWidth();
        if (miniAudioCover != null) {
            miniAudioCover.setShapeAppearanceModel(
                    com.google.android.material.shape.ShapeAppearanceModel.builder()
                            .setAllCornerSizes(px(12))
                            .build());
        }
        miniAudioBar.setOnTouchListener((v, ev) -> {
            int action = ev.getActionMasked();
            if (action == android.view.MotionEvent.ACTION_DOWN) {
                if (MotionManager.animationsEnabled(this)) {
                    v.animate().scaleX(0.985f).scaleY(0.985f).setDuration(90L)
                            .setInterpolator(MotionManager.standard(this)).start();
                }
            } else if (action == android.view.MotionEvent.ACTION_UP
                    || action == android.view.MotionEvent.ACTION_CANCEL) {
                if (MotionManager.animationsEnabled(this)) {
                    v.animate().scaleX(1f).scaleY(1f).setDuration(180L)
                            .setInterpolator(MotionManager.emphasized(this)).start();
                } else {
                    v.setScaleX(1f);
                    v.setScaleY(1f);
                }
            }
            return false;
        });
        final AudioPreviewController controller = AudioPreviewController.get(this);
        miniAudioBar.setOnClickListener(v -> {
            HapticsManager.tap(v);
            AudioPreviewSheet.reopenCurrent(this);
        });
        View playClickTarget = miniAudioPlayContainer != null ? miniAudioPlayContainer : miniAudioPlay;
        if (playClickTarget != null) {
            playClickTarget.setOnClickListener(v -> {
                HapticsManager.tap(v);
                controller.toggle();
            });
        }
        if (miniAudioNext != null) {
            miniAudioNext.setOnClickListener(v -> {
                HapticsManager.tap(v);
                controller.next();
            });
        }
        if (miniAudioClose != null) {
            miniAudioClose.setOnClickListener(v -> {
                HapticsManager.tap(v);
                ClassicMiniPlayerCoordinator.stopAndClear(controller);
            });
        }
        miniAudioBar.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or2, ob) -> {
            if ((b - t) != (ob - ot)) {
                applyContentBottomInset();
            }
        });
        miniSessionListener = () -> runOnUiThread(this::renderMiniAudioPlayer);
        miniAudioListener = new AudioPreviewController.Listener() {
            @Override
            public void onAudioStateChanged() {
                runOnUiThread(MainActivity.this::renderMiniAudioPlayer);
            }

            @Override
            public void onAudioProgress(int positionMs, int durationMs) {
                runOnUiThread(() -> {
                    if (miniAudioProgress == null || !miniBarShown) {
                        return;
                    }
                    int permille = durationMs > 0
                            ? (int) Math.max(0L, Math.min(1000L, (positionMs * 1000L) / durationMs))
                            : 0;
                    miniAudioProgress.setProgressCompat(permille, true);
                });
            }
        };
        ClassicMiniPlayerCoordinator.addListener(miniSessionListener);
        controller.addListener(miniAudioListener);
        syncMiniAudioLiftFromBounds(true);
        renderMiniAudioPlayer();
    }

    private int railBottomMarginPx() {
        boolean floating = AppearanceManager.isFloatingNav(this);
        int safeBottomAll = Math.max(navBarInset, navBottomSafeInset);
        return safeBottomAll + px(floating ? NAV_MARGIN_BOTTOM_DP : 10);
    }

    private int currentOverlayContainerWidthPx() {
        if (bottomOverlay != null && bottomOverlay.getParent() instanceof View) {
            int parentW = ((View) bottomOverlay.getParent()).getWidth();
            if (parentW > 0) {
                return parentW;
            }
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && getWindowManager() != null) {
            int boundsW = getWindowManager().getCurrentWindowMetrics().getBounds().width();
            if (boundsW > 0) {
                return boundsW;
            }
        }
        return getResources().getDisplayMetrics().widthPixels;
    }

    private int railAvailableContentSpanPx(boolean floating) {
        int screenW = currentOverlayContainerWidthPx();
        int railStart = railOccupiedStartPx(floating);
        int outerMargin = px(16);
        int horizontal = floating ? px(NAV_MARGIN_H_DP) : 0;
        int leftOuter = Math.max(outerMargin, horizontal);
        return Math.max(0, screenW - railStart - rightSafeInset - leftOuter - outerMargin);
    }

    private ClassicMiniPlayerCoordinator.RailBottomLayout computeCurrentRailBottomLayout() {
        boolean floating = AppearanceManager.isFloatingNav(this);
        int maxPagerDp = (pagerShown && miniBarShown)
                ? WindowLayoutMetrics.RAIL_PAGER_SIDE_BY_SIDE_MAX_WIDTH_DP
                : WindowLayoutMetrics.RAIL_PAGER_MAX_WIDTH_DP;
        return ClassicMiniPlayerCoordinator.computeRailBottomLayout(
                railAvailableContentSpanPx(floating),
                pagerShown,
                miniBarShown,
                px(WindowLayoutMetrics.RAIL_PAGER_SIDE_BY_SIDE_MIN_WIDTH_DP),
                px(maxPagerDp),
                px(WindowLayoutMetrics.RAIL_MINI_PLAYER_SIDE_BY_SIDE_MIN_WIDTH_DP),
                px(WindowLayoutMetrics.RAIL_MINI_PLAYER_MAX_WIDTH_DP),
                px(WindowLayoutMetrics.RAIL_BOTTOM_SIDE_BY_SIDE_GAP_DP));
    }

    private boolean isRailBottomSideBySide() {
        return useNavRail && computeCurrentRailBottomLayout().sideBySide;
    }

    private int pagerBaseHeightPx() {
        if (pagerBar != null && pagerBar.getVisibility() == View.VISIBLE && pagerBar.getHeight() > 0) {
            int h = pagerBar.getHeight();
            if (!navChromeHidden || useNavRail) {
                cachedPagerBaseHeightPx = h;
                return h;
            }
            if (cachedPagerBaseHeightPx > 0) {
                return cachedPagerBaseHeightPx;
            }
            boolean floating = AppearanceManager.isFloatingNav(this);
            return floating ? h : Math.max(0, h - attachedBottomInset());
        }
        return cachedPagerBaseHeightPx > 0 ? cachedPagerBaseHeightPx : px(56);
    }

    private float computeMiniTargetLiftPx() {
        return ClassicMiniPlayerCoordinator.computeTargetLiftPx(
                useNavRail,
                isRailBottomSideBySide(),
                navChromeHidden,
                pagerShown,
                AppearanceManager.isFloatingNav(this),
                navOnlyInset(),
                pagerBaseHeightPx(),
                navBottomMargin(),
                railBottomMarginPx(),
                attachedBottomInset(),
                navBarInset,
                px(8));
    }

    private void applyMiniAudioTransform() {
        if (miniAudioBar == null) return;
        miniAudioBar.setTranslationY(-miniLiftPx + miniImeOffsetPx + miniEnterOffsetPx);
    }

    private void syncMiniAudioLiftFromBounds(boolean immediate) {
        if (miniAudioBar == null) return;
        float target = computeMiniTargetLiftPx();
        if (immediate || !miniBarShown) {
            if (miniLiftAnimator != null) { miniLiftAnimator.cancel(); miniLiftAnimator = null; }
            miniLiftPx = target;
            miniLiftTargetPx = target;
            applyMiniAudioTransform();
            return;
        }
        if (miniLiftAnimator != null && miniLiftAnimator.isRunning()
                && Math.abs(target - miniLiftTargetPx) <= 2f) {
            return;
        }
        if (Math.abs(target - miniLiftPx) > 1f) {
            animateMiniAudioLiftTo(target, MotionManager.controlDuration(this));
        }
    }

    private void animateMiniAudioLiftTo(float targetPx, long durationMs) {
        if (miniAudioBar == null) return;
        miniLiftTargetPx = targetPx;
        if (!miniBarShown || durationMs <= 0L || Math.abs(miniLiftPx - targetPx) < 0.5f) {
            if (miniLiftAnimator != null) { miniLiftAnimator.cancel(); miniLiftAnimator = null; }
            miniLiftPx = targetPx;
            applyMiniAudioTransform();
            return;
        }
        if (miniLiftAnimator != null) miniLiftAnimator.cancel();
        ValueAnimator anim = ValueAnimator.ofFloat(miniLiftPx, targetPx);
        miniLiftAnimator = anim;
        anim.setDuration(durationMs);
        anim.setInterpolator(MotionManager.standard(this));
        anim.addUpdateListener(a -> {
            miniLiftPx = (float) a.getAnimatedValue();
            applyMiniAudioTransform();
        });
        anim.addListener(new AnimatorListenerAdapter() {
            @Override public void onAnimationEnd(Animator animation) {
                if (miniLiftAnimator == animation) miniLiftAnimator = null;
            }
        });
        anim.start();
    }

    private void animateMiniAudioVisibility(boolean show) {
        if (miniAudioBar == null || show == miniBarShown) return;
        miniBarShown = show;
        if (miniVisAnimator != null) { miniVisAnimator.cancel(); miniVisAnimator = null; }
        long dur = show ? MotionManager.controlDuration(this) : MotionManager.duration(this, 180);
        if (show) {
            if (useNavRail) {
                applyResponsiveBottomBarLayout();
            }
            syncMiniAudioLiftFromBounds(true);
            if (bottomOverlay != null) miniImeOffsetPx = bottomOverlay.getTranslationY();
            miniAudioBar.setVisibility(View.VISIBLE);
            miniAudioBar.post(this::applyContentBottomInset);
        } else {
            applyContentBottomInset();
        }
        if (dur <= 0L) {
            miniEnterOffsetPx = 0f;
            miniAudioBar.setAlpha(show ? 1f : 0f);
            miniAudioBar.setScaleX(1f);
            miniAudioBar.setScaleY(1f);
            applyMiniAudioTransform();
            if (!show) {
                miniAudioBar.setVisibility(View.GONE);
                if (useNavRail) {
                    applyResponsiveBottomBarLayout();
                }
            }
            return;
        }
        final float travel = MotionManager.travel(this, show ? 20f : 16f);
        final float startAlpha = show
                ? (miniAudioBar.getAlpha() > 0.01f && miniAudioBar.getAlpha() < 0.99f ? miniAudioBar.getAlpha() : 0f)
                : miniAudioBar.getAlpha();
        final float endAlpha = show ? 1f : 0f;
        final float startScale = show
                ? (miniAudioBar.getScaleX() >= 0.92f && miniAudioBar.getScaleX() < 0.999f ? miniAudioBar.getScaleX() : 0.94f)
                : miniAudioBar.getScaleX();
        final float endScale = show ? 1f : 0.94f;
        final float startOffset = show ? (miniEnterOffsetPx > 0.5f ? miniEnterOffsetPx : travel) : miniEnterOffsetPx;
        final float endOffset = show ? 0f : travel;
        if (show) {
            miniEnterOffsetPx = startOffset;
            miniAudioBar.setAlpha(startAlpha);
            miniAudioBar.setScaleX(startScale);
            miniAudioBar.setScaleY(startScale);
            applyMiniAudioTransform();
        }
        ValueAnimator anim = ValueAnimator.ofFloat(0f, 1f);
        miniVisAnimator = anim;
        anim.setDuration(dur);
        anim.setInterpolator(show ? MotionManager.emphasized(this) : MotionManager.standard(this));
        anim.addUpdateListener(a -> {
            float f = (float) a.getAnimatedValue();
            miniAudioBar.setAlpha(startAlpha + (endAlpha - startAlpha) * f);
            float sc = startScale + (endScale - startScale) * f;
            miniAudioBar.setScaleX(sc);
            miniAudioBar.setScaleY(sc);
            miniEnterOffsetPx = startOffset + (endOffset - startOffset) * f;
            applyMiniAudioTransform();
        });
        anim.addListener(new AnimatorListenerAdapter() {
            @Override public void onAnimationEnd(Animator animation) {
                if (miniVisAnimator == animation) miniVisAnimator = null;
                if (!miniBarShown && miniAudioBar != null) {
                    miniAudioBar.setVisibility(View.GONE);
                    miniEnterOffsetPx = 0f;
                    miniAudioBar.setAlpha(1f);
                    miniAudioBar.setScaleX(1f);
                    miniAudioBar.setScaleY(1f);
                    if (useNavRail) {
                        applyResponsiveBottomBarLayout();
                    }
                }
            }
        });
        anim.start();
    }

    private void applyMiniPlayButtonState(boolean playing, boolean animate) {
        if (miniAudioPlay == null) return;
        miniAudioPlay.setImageResource(playing ? R.drawable.ic_pause : R.drawable.ic_play_arrow);
        String desc = getString(playing ? R.string.audio_pause : R.string.audio_play);
        if (miniAudioPlayContainer != null) miniAudioPlayContainer.setContentDescription(desc);
        else miniAudioPlay.setContentDescription(desc);
        if (miniAudioPlayContainer == null) return;
        int bgColor = MaterialColors.getColor(miniAudioPlayContainer,
                playing ? com.google.android.material.R.attr.colorPrimaryContainer
                        : androidx.appcompat.R.attr.colorPrimary);
        int fgColor = MaterialColors.getColor(miniAudioPlay,
                playing ? com.google.android.material.R.attr.colorOnPrimaryContainer
                        : com.google.android.material.R.attr.colorOnPrimary);
        float targetRadius = px(playing ? 12 : 20);
        miniAudioPlayContainer.setCardBackgroundColor(bgColor);
        androidx.core.widget.ImageViewCompat.setImageTintList(miniAudioPlay, ColorStateList.valueOf(fgColor));
        if (miniPlayShapeAnimator != null) { miniPlayShapeAnimator.cancel(); miniPlayShapeAnimator = null; }
        long dur = animate ? MotionManager.duration(this, 220) : 0L;
        if (dur <= 0L) {
            miniAudioPlayContainer.setRadius(targetRadius);
            return;
        }
        ValueAnimator morph = ValueAnimator.ofFloat(miniAudioPlayContainer.getRadius(), targetRadius);
        miniPlayShapeAnimator = morph;
        morph.setDuration(dur);
        morph.setInterpolator(MotionManager.emphasized(this));
        morph.addUpdateListener(a -> miniAudioPlayContainer.setRadius((float) a.getAnimatedValue()));
        morph.start();
        miniAudioPlay.animate().cancel();
        miniAudioPlay.setScaleX(0.76f);
        miniAudioPlay.setScaleY(0.76f);
        miniAudioPlay.animate().scaleX(1f).scaleY(1f).setDuration(dur)
                .setInterpolator(MotionManager.emphasized(this)).start();
    }

    private void renderMiniAudioPlayer() {
        if (miniAudioBar == null || isFinishing() || isDestroyed()) {
            return;
        }
        AudioPreviewController controller = AudioPreviewController.get(this);
        ClassicMiniPlayerCoordinator.UiModel model = ClassicMiniPlayerCoordinator.currentUiModel(
                controller,
                getString(R.string.audio_loading),
                getString(R.string.audio_error_playback));
        if (!model.visible) {
            if (miniBarShown) {
                animateMiniAudioVisibility(false);
            }
            return;
        }
        boolean wasShown = miniBarShown;
        if (!wasShown) {
            animateMiniAudioVisibility(true);
        } else {
            syncMiniAudioLiftFromBounds(false);
        }
        if (miniAudioTitle != null && !model.title.equals(lastMiniTitle)) {
            boolean trackSwitched = wasShown && !lastMiniTitle.isEmpty();
            lastMiniTitle = model.title;
            miniAudioTitle.setText(model.title);
            if (trackSwitched && MotionManager.animationsEnabled(this)) {
                miniAudioTitle.setAlpha(0.35f);
                miniAudioTitle.animate().alpha(1f).setDuration(MotionManager.duration(this, 180))
                        .setInterpolator(MotionManager.standard(this)).start();
            }
        }
        if (miniAudioSubtitle != null
                && (!model.subtitle.equals(lastMiniSubtitle) || model.error != lastMiniError)) {
            lastMiniSubtitle = model.subtitle;
            lastMiniError = model.error;
            miniAudioSubtitle.setText(model.subtitle);
            miniAudioSubtitle.setVisibility(model.subtitle.isEmpty() ? View.GONE : View.VISIBLE);
            miniAudioSubtitle.setTextColor(MaterialColors.getColor(
                    miniAudioSubtitle,
                    model.error ? androidx.appcompat.R.attr.colorError
                            : com.google.android.material.R.attr.colorOnSurfaceVariant));
        }
        if (miniAudioCover != null && !model.coverUrl.equals(lastMiniCoverUrl)) {
            lastMiniCoverUrl = model.coverUrl;
            if (CoverLoader.canLoad(model.coverUrl)) {
                android.graphics.Bitmap cached = CoverLoader.get().cachedBitmapOrFallback(model.coverUrl, px(42));
                if (cached != null && !cached.isRecycled()) {
                    miniAudioCover.setTag(model.coverUrl);
                    miniAudioCover.setImageBitmap(cached);
                } else {
                    miniAudioCover.setImageResource(R.drawable.ic_album_muted);
                    CoverLoader.get().load(miniAudioCover, model.coverUrl, px(42));
                }
            } else {
                miniAudioCover.setTag(null);
                miniAudioCover.setImageResource(R.drawable.ic_album_muted);
            }
        }
        if (lastMiniPlaying == null || lastMiniPlaying != model.playing) {
            boolean animateMorph = wasShown && lastMiniPlaying != null;
            lastMiniPlaying = model.playing;
            applyMiniPlayButtonState(model.playing, animateMorph);
        }
        if (miniAudioNext != null && (lastMiniMultiTrack == null || lastMiniMultiTrack != model.multiTrack)) {
            lastMiniMultiTrack = model.multiTrack;
            miniAudioNext.setVisibility(model.multiTrack ? View.VISIBLE : View.GONE);
        }
        if (miniAudioProgress != null) {
            if (model.loading) {
                if (!miniAudioProgress.isIndeterminate()) {
                    miniAudioProgress.setIndeterminate(true);
                }
            } else {
                miniAudioProgress.setProgressCompat(model.progressPermille, wasShown);
            }
        }
    }

    private void teardownMiniAudioPlayer() {
        if (miniLiftAnimator != null) { miniLiftAnimator.cancel(); miniLiftAnimator = null; }
        if (miniVisAnimator != null) { miniVisAnimator.cancel(); miniVisAnimator = null; }
        if (miniPlayShapeAnimator != null) { miniPlayShapeAnimator.cancel(); miniPlayShapeAnimator = null; }
        if (miniSessionListener != null) {
            ClassicMiniPlayerCoordinator.removeListener(miniSessionListener);
            miniSessionListener = null;
        }
        if (miniAudioListener != null) {
            AudioPreviewController.get(this).removeListener(miniAudioListener);
            miniAudioListener = null;
        }
        boolean switchingUi = redirectingToCoui || AppearanceManager.isCoui(this);
        if (ClassicMiniPlayerCoordinator.shouldReleaseOnHostDestroy(
                isFinishing(), isChangingConfigurations(), switchingUi)) {
            ClassicMiniPlayerCoordinator.stopAndClear(AudioPreviewController.get(this));
        }
    }

    /** 底栏（不含页面选择器）占据的高度：底栏高度 + 其下外边距 + 覆盖层内边距 */
    private int navOnlyInset() {
        if (useNavRail) {
            return railBottomMarginPx();
        }
        if (navShell == null || navShell.getHeight() <= 0) {
            return overlayHeight;
        }
        int bottomMargin = 0;
        ViewGroup.LayoutParams params = navShell.getLayoutParams();
        if (params instanceof ViewGroup.MarginLayoutParams) {
            bottomMargin = ((ViewGroup.MarginLayoutParams) params).bottomMargin;
        }
        int extra = overlayContent == null ? 0 : overlayContent.getPaddingBottom();
        return navShell.getHeight() + bottomMargin + extra;
    }

    /**
     * 页面选择器显隐：仅在「我的贡献」且列表有内容时展开，切换时播放上滑 / 下滑动画。
     *
     * <p>退场时形状（页面选择器与底栏合并为一块）要等动画结束后再恢复为独立胶囊，
     * 否则动画途中底栏上圆角先出现，会看到一条「断层」并伴随玻璃层高度变化。
     */
    private void setPagerVisible(boolean visible) {
        if (pagerBar == null || visible == pagerShown) {
            return;
        }
        pagerShown = visible;
        if (useNavRail && visible) {
            applyResponsiveBottomBarLayout();
        }
        long duration = MotionManager.controlDuration(this);
        animateMiniAudioLiftTo(computeMiniTargetLiftPx(), duration);
        if (visible) {
            // 动画期间先撤投影与底栏独立描边：避免滑入中途在接缝处露出一道横线
            applyOverlayElevation(0);
            if (navShell != null) {
                navShell.setStrokeWidth(0);
            }
            CouiStyleHelper.detachOverlayBorder(overlayContent);
            // 展开前先按底栏当前显隐确定形状：底栏已隐藏时选择器单独成胶囊
            applyPagerCorners(navChromeHidden
                    ? (AppearanceManager.isFloatingNav(this) ? px(NAV_RADIUS_DP) : 0f) : 0f);
            // 展开：上圆角从胶囊半径补间到 0，与滑入同时开始，避免直角突然出现
            animateNavCornerTo(0, duration);
            MotionManager.slideInFromBottom(this, pagerBar, () -> {
                requestOverlayBlurUpdate();
                applyNavShadow();
            });
        } else {
            // 投影与高光立即交回底栏自身：覆盖层的高度仍包含正在滑出的选择器
            applyNavShadow();
            // 收起：上圆角与滑出同时补间回胶囊半径，选择器滑走时圆角已经长好，
            // 不会在动画结束的那一帧出现「直角突变为圆角」
            animateNavCornerTo(navRadiusPx(), duration);
            MotionManager.slideOutToBottom(this, pagerBar, () -> {
                if (!pagerShown) {
                    if (useNavRail) {
                        applyResponsiveBottomBarLayout();
                        syncMiniAudioLiftFromBounds(false);
                    }
                    requestOverlayBlurUpdate();
                    applyNavShadow();
                }
            });
        }
    }

    // ------------------------------------------------------------------
    // 目的地切换
    // ------------------------------------------------------------------

    /** 目的地 → 底栏菜单 id（与 {@link #destinationForMenu(int)} 互逆） */
    private int menuIdForDestination(int dest) {
        switch (dest) {
            case DEST_DOWNLOAD:
                return R.id.nav_download;
            case DEST_ALBUM_UPLOAD:
                return R.id.nav_album_upload;
            case DEST_CONTRIBUTIONS:
                return R.id.nav_contributions;
            default:
                return R.id.nav_wiki;
        }
    }

    /** F-10：复点当前已选中导航项平滑回顶，并恢复贡献页折叠态底栏/状态行。 */
    private void scrollCurrentDestinationToTop(int dest) {
        if (dest == DEST_CONTRIBUTIONS) {
            resetScrollChrome();
            if (contribScroll != null) contribScroll.smoothScrollTo(0, 0);
        } else if (dest == DEST_WIKI && wikiView != null) {
            wikiView.scrollToTop();
        } else if (dest == DEST_DOWNLOAD && downloadView != null) {
            downloadView.scrollToTop();
        } else if (dest == DEST_ALBUM_UPLOAD && albumUploadView != null) {
            albumUploadView.scrollToTop();
        }
    }

    private int destinationForMenu(int itemId) {
        if (itemId == R.id.nav_download) {
            return DEST_DOWNLOAD;
        }
        if (itemId == R.id.nav_album_upload) {
            return DEST_ALBUM_UPLOAD;
        }
        if (itemId == R.id.nav_contributions) {
            return DEST_CONTRIBUTIONS;
        }
        return DEST_WIKI;
    }

    private View pageFor(int dest) {
        switch (dest) {
            case DEST_DOWNLOAD:
                return pageDownload;
            case DEST_ALBUM_UPLOAD:
                return pageAlbumUpload;
            case DEST_CONTRIBUTIONS:
                return pageContributions;
            default:
                return pageWiki;
        }
    }

    /** 隐藏除指定页面外的所有目的地页（保留指定页当前的可见性 / 透明度） */
    private void hidePagesExcept(View... keep) {
        View[] pages = {pageWiki, pageContributions, pageDownload, pageAlbumUpload};
        for (View page : pages) {
            if (page == null) {
                continue;
            }
            boolean kept = false;
            for (View k : keep) {
                if (k == page) {
                    kept = true;
                    break;
                }
            }
            if (!kept) {
                page.setVisibility(View.INVISIBLE);
            }
        }
    }

    private int titleFor(int dest) {
        switch (dest) {
            case DEST_DOWNLOAD:
                return R.string.nav_download;
            case DEST_ALBUM_UPLOAD:
                return R.string.nav_album_upload;
            case DEST_CONTRIBUTIONS:
                return R.string.nav_contributions;
            default:
                return R.string.nav_wiki;
        }
    }

    private void selectBottomNavItem(int dest) {
        int menuId = menuIdForDestination(dest);
        syncingNavSelection = true;
        try {
            if (bottomNav != null) {
                bottomNav.setSelectedItemId(menuId);
            }
            if (navRail != null && useNavRail) {
                navRail.setSelectedItemId(menuId);
            }
        } finally {
            syncingNavSelection = false;
        }
    }

    private void switchDestination(int dest) {
        boolean wiki = dest == DEST_WIKI;
        boolean contributions = dest == DEST_CONTRIBUTIONS;
        View incoming = pageFor(dest);
        View outgoing = pageFor(destination);
        if (incoming == null || outgoing == null) {
            destination = dest;
            return;
        }
        // 只比较目的地本身：首次进入 / 主题重建后 restored destination 与目标页相同，
        // 此时 outgoing == incoming，再走交叉淡入淡出会把这一页自己淡到 INVISIBLE，
        // 露出 XML 里默认可见的歌曲百科页（表现为「标题是上传页、内容是百科页」）。
        boolean switched = destination != dest;
        // 离开贡献页时记住滚动位置，切回来时按原位置恢复（页码不变）
        if (destination == DEST_CONTRIBUTIONS && dest != DEST_CONTRIBUTIONS
                && contribScroll != null) {
            contribScrollMemory = Math.max(0, contribScroll.getScrollY());
        }
        destination = dest;
        WikiPrefs.setLastLogicalTab(this, UiSwitchCoordinator.tabFromClassicDestination(dest));
        invalidateOptionsMenu();
        // 切页时先收起输入法：否则新页面首帧仍在 IME inset 状态，底栏会先抬升再回落
        hideKeyboard();
        // 离开贡献页时收尾未完成的翻页过渡，避免回来时列表仍停在压暗态
        if (!contributions && listDimmed) {
            listDimmed = false;
            MotionManager.undimList(this, recyclerView);
        }
        if (!wiki && overlayBlur != null) {
            overlayBlur.setDrawOffsetY(0f);
        }

        int titleRes = titleFor(dest);
        if (getSupportActionBar() != null) {
            getSupportActionBar().setTitle(getString(titleRes));
        }
        toolbar.setTitle(getString(titleRes));

        // 除入场页外一律隐藏：目的地页的初始可见性来自 XML，重建后不会自动复位，
        // 不显式收口会让两页同时可见（内容互相透出）。
        if (switched) {
            hidePagesExcept(outgoing, incoming);
            MotionManager.clearBlur(outgoing);
            MotionManager.clearBlur(incoming);
            incoming.setTranslationX(0f);
            outgoing.setTranslationX(0f);
            if (outgoing.getVisibility() == View.VISIBLE) {
                // 层级切换过渡：离场内容淡出（可选离场模糊），入场内容淡入上浮
                MotionManager.crossFade(this, outgoing, incoming, true);
            } else {
                outgoing.setVisibility(View.INVISIBLE);
                incoming.setVisibility(View.VISIBLE);
                incoming.setAlpha(1f);
                incoming.setTranslationY(0f);
            }
            if (overlayBlur != null) {
                // 模糊源固定为 contentHost（见 setupBottomOverlay），这里只触发重采样。
                // 过渡期间两页交叉淡入淡出，必须按帧跟随采样，否则新页面显现前
                // 模糊会一直停留在旧内容上（表现为「模糊滞后出现」）。
                overlayBlur.markDirty();
                overlayBlur.followFor(MotionManager.destinationDuration(this) + 120L);
            }
        } else {
            // 首次进入 / 重建恢复：不播放过渡，直接把目标页摆到前台并复位残留的透明度
            hidePagesExcept(incoming);
            incoming.setVisibility(View.VISIBLE);
            incoming.setAlpha(1f);
            incoming.setTranslationY(0f);
        }

        // 进出该页都把滚动显隐复位：离开时恢复底栏，回来时按当前滚动位置重新吸顶。
        // 必须在页面选择器动画之前复位，否则复位会取消选择器正在播放的滑入动画
        resetScrollChrome();
        // 切回贡献页：恢复到离开前的滚动位置（页码未变，无需重新请求）
        if (contributions && currentStateTag == STATE_CONTENT && contribScrollMemory > 0
                && contribScroll != null) {
            pendingScrollY = contribScrollMemory;
            contribScroll.post(this::restoreContribScroll);
        } else if (contributions) {
            contribScrollMemory = -1;
        }
        // 页面选择器只在「我的贡献」且有内容时展开，进出该标签页时播放上滑 / 下滑动画
        setPagerVisible(contributions && currentStateTag == STATE_CONTENT);

        if (contributions && currentStateTag == STATE_IDLE) {
            reload();
        }
        // 从声云下载页点「传入专辑上传」后，切换过来时立即消费交接资源
        if (dest == DEST_ALBUM_UPLOAD && albumUploadView != null) {
            albumUploadView.consumeTransferStash();
        }
        if (backCallback != null) {
            backCallback.setEnabled(MainShellBackPolicy.shouldInterceptTabBack(
                    UiSwitchCoordinator.tabFromClassicDestination(dest), false));
        }
    }

    // ------------------------------------------------------------------
    // 底部导航栏样式（第二阶段：悬浮胶囊 / 贴底通栏）
    // ------------------------------------------------------------------

    /**
     * 按用户选择重排导航栏外壳。幂等，可在 onResume 里重复调用：
     * 用户从「设置-外观」返回时即可看到新样式，且无需整栈 recreate。
     *
     * <p>同时把同样的边距 / 圆角下发给玻璃模糊层，使「页面选择器 + 底栏」被同一块玻璃
     * 材质完整包住 —— 页面选择器因此恒紧贴底栏上边缘，且两者材质视觉完全统一。
     */
    private void applyResponsiveMiniBarWidth() {
        applyResponsiveBottomBarLayout();
    }

    /**
     * 统一编排底部覆盖层（底栏 / 分页胶囊）与跨 Tab 迷你播放器的响应式水平布局：
     * <ul>
     *   <li>侧栏宽屏下，当分页胶囊与迷你播放器同时可见且可用宽度充裕时，采用底部同排左右错开，
     *       彻底避免迷你条压住翻页按钮；</li>
     *   <li>侧栏窄屏无法并排时自动回退为居中分页条 + 垂直抬升迷你条。</li>
     * </ul>
     */
    private void applyResponsiveBottomBarLayout() {
        boolean floating = AppearanceManager.isFloatingNav(this);
        int horizontal = floating ? px(NAV_MARGIN_H_DP) : 0;
        int widthDp = WindowLayoutMetrics.screenWidthDp(this);
        int screenW = currentOverlayContainerWidthPx();
        int outerMargin = px(16);
        int leftOuter = Math.max(outerMargin, horizontal);
        ClassicMiniPlayerCoordinator.RailBottomLayout railLayout = useNavRail
                ? computeCurrentRailBottomLayout()
                : null;

        if (bottomOverlay != null && bottomOverlay.getLayoutParams() instanceof FrameLayout.LayoutParams) {
            int maxChromeDp = useNavRail
                    ? WindowLayoutMetrics.RAIL_PAGER_MAX_WIDTH_DP
                    : (floating ? WindowLayoutMetrics.floatingChromeMaxWidthDp(widthDp) : 0);
            FrameLayout.LayoutParams overlayLp = (FrameLayout.LayoutParams) bottomOverlay.getLayoutParams();
            int targetW;
            int targetGravity;
            int targetStart;
            int targetEnd;
            if (useNavRail) {
                int railStart = railOccupiedStartPx(floating);
                if (railLayout.sideBySide) {
                    targetW = railLayout.pagerWidthPx + 2 * horizontal;
                    targetGravity = Gravity.BOTTOM | Gravity.START;
                    targetStart = railStart + leftOuter - horizontal;
                    targetEnd = 0;
                } else {
                    int contentAvail = Math.max(px(240), screenW - railStart - rightSafeInset - px(16));
                    targetW = Math.min(contentAvail, px(maxChromeDp) + 2 * horizontal);
                    targetGravity = Gravity.BOTTOM | Gravity.START;
                    targetStart = ClassicMiniPlayerCoordinator.computeRailCenteredStartPx(
                            screenW, railStart, rightSafeInset, targetW);
                    targetEnd = 0;
                }
            } else if (maxChromeDp > 0) {
                targetW = Math.min(screenW, px(maxChromeDp) + 2 * horizontal);
                targetGravity = Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL;
                targetStart = 0;
                targetEnd = 0;
            } else {
                targetW = ViewGroup.LayoutParams.MATCH_PARENT;
                targetGravity = Gravity.BOTTOM;
                targetStart = 0;
                targetEnd = 0;
            }
            if (overlayLp.width != targetW
                    || overlayLp.gravity != targetGravity
                    || overlayLp.getMarginStart() != targetStart
                    || overlayLp.getMarginEnd() != targetEnd) {
                overlayLp.width = targetW;
                overlayLp.gravity = targetGravity;
                overlayLp.setMarginStart(targetStart);
                overlayLp.setMarginEnd(targetEnd);
                bottomOverlay.setLayoutParams(overlayLp);
                requestOverlayBlurUpdate();
            }
        }

        if (miniAudioBar != null && miniAudioBar.getLayoutParams() instanceof FrameLayout.LayoutParams) {
            int maxChromeDp = WindowLayoutMetrics.floatingChromeMaxWidthDp(widthDp);
            FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) miniAudioBar.getLayoutParams();
            int marginH = px(NAV_MARGIN_H_DP);
            int targetW;
            int targetGravity;
            int targetStart;
            int targetEnd;
            if (useNavRail) {
                targetW = Math.max(px(240), railLayout.miniWidthPx);
                targetGravity = Gravity.BOTTOM | Gravity.END;
                targetStart = 0;
                targetEnd = rightSafeInset + outerMargin;
            } else if (maxChromeDp > 0) {
                targetW = Math.min(Math.max(1, screenW - 2 * marginH), px(WindowLayoutMetrics.MINI_PLAYER_MAX_WIDTH_DP));
                targetGravity = Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL;
                targetStart = 0;
                targetEnd = 0;
            } else {
                targetW = ViewGroup.LayoutParams.MATCH_PARENT;
                targetGravity = Gravity.BOTTOM;
                targetStart = marginH;
                targetEnd = marginH;
            }
            if (lp.width != targetW
                    || lp.gravity != targetGravity
                    || lp.getMarginStart() != targetStart
                    || lp.getMarginEnd() != targetEnd) {
                lp.width = targetW;
                lp.gravity = targetGravity;
                lp.setMarginStart(targetStart);
                lp.setMarginEnd(targetEnd);
                miniAudioBar.setLayoutParams(lp);
            }
        }
    }

    private void applyNavStyle() {
        if (navShell == null) {
            return;
        }
        boolean floating = AppearanceManager.isFloatingNav(this);
        int horizontal = floating ? px(NAV_MARGIN_H_DP) : 0;
        int glassPre = AppearanceManager.navGlassStyle(this);
        boolean glassOnPre = glassPre != AppearanceManager.GLASS_NONE;
        if (useNavRail) {
            navChromeHidden = true;
            navShell.setVisibility(View.GONE);
            applyRailStyle(floating, glassPre, glassOnPre);
        }
        applyResponsiveBottomBarLayout();
        int bottomMargin = useNavRail
                ? railBottomMarginPx()
                : (floating ? navBarInset + px(NAV_MARGIN_BOTTOM_DP) : 0);
        // 贴底态：底栏自身在底部多留一段安全区，让背景一直铺到屏幕最底边。
        // 这段高度必须加在底栏（而不是外层 CardView 的 padding）上：
        // MaterialCardView 的 padding 不参与自身 wrap_content 的高度计算，
        // 直接给卡片设 padding 会出现「内容不下移、卡片也不变高」。
        int safeBottom = floating ? 0 : attachedBottomInset();
        ViewGroup.MarginLayoutParams lp = (ViewGroup.MarginLayoutParams) navShell.getLayoutParams();
        lp.setMarginStart(horizontal);
        lp.setMarginEnd(horizontal);
        lp.bottomMargin = bottomMargin;
        navShell.setLayoutParams(lp);
        if (bottomNav != null) {
            ViewGroup.LayoutParams navLp = bottomNav.getLayoutParams();
            int height = getResources().getDimensionPixelSize(R.dimen.nav_item_height) + safeBottom;
            if (navLp.height != height) {
                navLp.height = height;
                bottomNav.setLayoutParams(navLp);
            }
            bottomNav.setPadding(0, 0, 0, safeBottom);
        }

        int radius = floating ? px(NAV_RADIUS_DP) : (useNavRail ? px(20) : 0);
        navShell.setRadius(radius);
        // 底栏此刻若处于滚动隐藏状态，页面选择器应保持单行胶囊的形状
        pagerBottomCornerPx = navChromeHidden ? radius : 0f;
        applyPagerBottomMargin(navChromeHidden);
        navChromeShift = 0;
        // 边距 / 高度都在变，玻璃层的补间作废，下面按新几何直接对齐
        if (blurAnimator != null) {
            blurAnimator.cancel();
            blurAnimator = null;
        }
        // 标记本次几何变更，让 syncOverlayBounds 同步量出新高度再交给玻璃层
        overlayGeometryDirty = true;

        int glass = AppearanceManager.navGlassStyle(this);
        boolean glassOn = glass != AppearanceManager.GLASS_NONE;
        applyPagerSurface(glassOn, radius, floating);
        // 页面选择器与底栏合并为同一块表面（合并态由 pagerShown 决定），
        // 必须在 setRadius 之后调用：setRadius 会把形状重置为四角同半径。
        applyPagerMergedShape();
        // 开启玻璃时底栏自身留空：材质与配色统一由 BackdropBlurView 承载，
        // 底栏只保留图标与文字，从而让底层内容真正「透」出来。
        navShell.setCardBackgroundColor(glassOn
                ? Color.TRANSPARENT
                : MaterialColors.getColor(navShell, floating
                        ? com.google.android.material.R.attr.colorSurfaceContainerHigh
                        : com.google.android.material.R.attr.colorSurfaceContainer));
        // 投影、合并高光与形变联动目标在「底栏自身」与「覆盖层整体」之间统一切换
        applyNavShadow();

        if (overlayBlur != null) {
            FrameLayout.LayoutParams blurLp =
                    (FrameLayout.LayoutParams) overlayBlur.getLayoutParams();
            blurLp.setMarginStart(horizontal);
            blurLp.setMarginEnd(horizontal);
            blurLp.bottomMargin = bottomMargin;
            blurLp.gravity = Gravity.BOTTOM;
            overlayBlur.setLayoutParams(blurLp);
            overlayBlur.setCornerRadiusPx(radius);
            overlayBlur.setGlassStyle(glass, glassTint(glass), glassRim(glass));
            // 采样位图先铺一层页面表面色：内容宿主若有区域未绘制背景，
            // 位图会出现透明空洞（Backdrop 底栏教程里的同类问题），模糊后就成了一条透明缝。
            overlayBlur.setBackdropBaseColor(MaterialColors.getColor(navShell,
                    com.google.android.material.R.attr.colorSurface));
            syncOverlayBounds();
            overlayBlur.markDirty();
        }
        if (bottomNav != null) {
            bottomNav.setExternalDeformTarget(glassOn ? overlayBlur : null);
        }

        // 外壳高度会随「贴底补底」变化，下一帧把新的高度同步给各页的滚动留白与迷你播放器抬升
        syncMiniAudioLiftFromBounds(false);
        navShell.post(() -> {
            applyContentBottomInset();
            syncOverlayBounds();
            syncMiniAudioLiftFromBounds(false);
        });
    }

    private int railOccupiedStartPx(boolean floating) {
        if (!useNavRail) {
            return 0;
        }
        return floating
                ? (leftSafeInset + px(12 + 72 + 6))
                : (leftSafeInset + px(WindowLayoutMetrics.NAV_RAIL_WIDTH_DP + 1));
    }

    /**
     * 侧栏外观与底栏 100% 同源：严格按用户设置的「悬浮胶囊 / 贴边通栏」与「无 / 亚克力 / 液态玻璃」
     * 渲染，并无缝吸收左侧摄像头挖孔、顶部状态栏与底部小白条/三键导航栏安全区。
     */
    private void applyRailStyle(boolean floating, int glass, boolean glassOn) {
        if (railShell == null || navRail == null) {
            return;
        }
        int safeBottom = Math.max(navBarInset, navBottomSafeInset);
        int radius = floating ? px(NAV_RADIUS_DP) : 0;

        FrameLayout.LayoutParams shellLp = (FrameLayout.LayoutParams) railShell.getLayoutParams();
        ViewGroup.LayoutParams barLp = navRail.getLayoutParams();
        if (floating) {
            shellLp.width = ViewGroup.LayoutParams.WRAP_CONTENT;
            shellLp.height = ViewGroup.LayoutParams.WRAP_CONTENT;
            shellLp.gravity = Gravity.CENTER_VERTICAL | Gravity.START;
            shellLp.setMarginStart(leftSafeInset + px(12));
            shellLp.setMarginEnd(px(6));
            shellLp.topMargin = statusBarInset + px(8);
            shellLp.bottomMargin = safeBottom + px(8);
            barLp.width = px(72);
            barLp.height = ViewGroup.LayoutParams.WRAP_CONTENT;
            navRail.setPadding(0, px(8), 0, px(8));
        } else {
            shellLp.width = ViewGroup.LayoutParams.WRAP_CONTENT;
            shellLp.height = ViewGroup.LayoutParams.MATCH_PARENT;
            shellLp.gravity = Gravity.START;
            shellLp.setMarginStart(0);
            shellLp.setMarginEnd(0);
            shellLp.topMargin = 0;
            shellLp.bottomMargin = 0;
            barLp.width = px(WindowLayoutMetrics.NAV_RAIL_WIDTH_DP) + leftSafeInset;
            barLp.height = ViewGroup.LayoutParams.MATCH_PARENT;
            navRail.setPaddingRelative(leftSafeInset, statusBarInset, 0, safeBottom);
        }
        railShell.setLayoutParams(shellLp);
        navRail.setLayoutParams(barLp);
        railShell.setRadius(radius);
        railShell.setCardElevation(floating && !glassOn ? px(3) : 0);
        railShell.setCardBackgroundColor(glassOn
                ? Color.TRANSPARENT
                : MaterialColors.getColor(railShell, floating
                        ? com.google.android.material.R.attr.colorSurfaceContainerHigh
                        : com.google.android.material.R.attr.colorSurfaceContainer));
        CouiStyleHelper.applyNavCapsuleChrome(railShell, null, this,
                floating, glassOn, false, 0, 0, 0, radius);
        if (navRailDivider != null) {
            navRailDivider.setVisibility(!floating ? View.VISIBLE : View.GONE);
        }
        if (railBlur != null) {
            railBlur.setVisibility(glassOn ? View.VISIBLE : View.GONE);
            railBlur.setCornerRadiusPx(radius);
            railBlur.setGlassStyle(glass, glassTint(glass), glassRim(glass));
            railBlur.setBackdropBaseColor(MaterialColors.getColor(railShell,
                    com.google.android.material.R.attr.colorSurface));
            syncRailBlurBounds();
            railBlur.markDirty();
        }
        navRail.setExternalDeformTarget(glassOn ? railBlur : null);
    }

    private void syncRailBlurBounds() {
        if (railBlur == null || railShell == null || !useNavRail) {
            return;
        }
        int w = railShell.getWidth();
        int h = railShell.getHeight();
        if (w <= 0 || h <= 0) {
            return;
        }
        FrameLayout.LayoutParams shellLp = (FrameLayout.LayoutParams) railShell.getLayoutParams();
        FrameLayout.LayoutParams blurLp = (FrameLayout.LayoutParams) railBlur.getLayoutParams();
        if (blurLp.width != w || blurLp.height != h
                || blurLp.gravity != shellLp.gravity
                || blurLp.getMarginStart() != shellLp.getMarginStart()
                || blurLp.topMargin != shellLp.topMargin
                || blurLp.bottomMargin != shellLp.bottomMargin) {
            blurLp.width = w;
            blurLp.height = h;
            blurLp.gravity = shellLp.gravity;
            blurLp.setMarginStart(shellLp.getMarginStart());
            blurLp.setMarginEnd(shellLp.getMarginEnd());
            blurLp.topMargin = shellLp.topMargin;
            blurLp.bottomMargin = shellLp.bottomMargin;
            railBlur.setLayoutParams(blurLp);
        }
    }

    /**
     * 无模糊态下，页面选择器也需要一层明确的 MD3 表面背景，避免文字直接压在内容上。
     *
     * <p>关键约束（无缝衔接）：
     * <ul>
     *   <li>页面选择器与底栏使用<b>同一外边距</b>，左右边缘严格对齐；</li>
     *   <li>页面选择器只保留上圆角、底边直角，底栏在合并态只保留底圆角 ——
     *       两块表面拼成一条连续的面，不会出现「两个圆角胶囊叠在一起」的断层；</li>
     *   <li>填充色与底栏完全一致且不透明，避免接缝处出现一条色差。</li>
     * </ul>
     */
    private void applyPagerSurface(boolean glassOn, int radius, boolean floating) {
        if (pagerBar == null) {
            return;
        }
        ViewGroup.MarginLayoutParams lp = (ViewGroup.MarginLayoutParams) pagerBar.getLayoutParams();
        int horizontal = floating ? px(NAV_MARGIN_H_DP) : 0;
        if (lp.getMarginStart() != horizontal || lp.getMarginEnd() != horizontal) {
            lp.setMarginStart(horizontal);
            lp.setMarginEnd(horizontal);
            pagerBar.setLayoutParams(lp);
        }
        if (glassOn) {
            // 玻璃模式：材质由共用的 BackdropBlurView 承载，叠加第二层半透明会发灰
            pagerBar.setBackground(null);
            return;
        }
        int fill = MaterialColors.getColor(pagerBar, floating
                ? com.google.android.material.R.attr.colorSurfaceContainerHigh
                : com.google.android.material.R.attr.colorSurfaceContainer);
        MaterialShapeDrawable bg = new MaterialShapeDrawable(
                ShapeAppearanceModel.builder()
                        .setTopLeftCornerSize(radius)
                        .setTopRightCornerSize(radius)
                        .setBottomLeftCornerSize(pagerBottomCornerPx)
                        .setBottomRightCornerSize(pagerBottomCornerPx)
                        .build());
        bg.setFillColor(ColorStateList.valueOf(fill));
        pagerBar.setBackground(bg);
    }

    /**
     * 页面选择器下圆角：与底栏合并时为 0，底栏隐藏后补间到胶囊半径。
     *
     * <p>只改形状不重新布局，因此过渡过程中覆盖层高度不变，投影与玻璃层都不会抖。
     */
    private void animatePagerCornersTo(float targetPx, long durationMs) {
        if (pagerCornerAnimator != null) {
            pagerCornerAnimator.cancel();
            pagerCornerAnimator = null;
        }
        float from = pagerBottomCornerPx;
        if (durationMs <= 0L || Math.abs(from - targetPx) < 0.5f) {
            applyPagerCorners(targetPx);
            return;
        }
        pagerCornerAnimator = ValueAnimator.ofFloat(from, targetPx);
        pagerCornerAnimator.setDuration(durationMs);
        pagerCornerAnimator.setInterpolator(MotionManager.standard(this));
        pagerCornerAnimator.addUpdateListener(
                a -> applyPagerCorners((float) a.getAnimatedValue()));
        pagerCornerAnimator.start();
    }

    private void applyPagerCorners(float bottomRadiusPx) {
        pagerBottomCornerPx = bottomRadiusPx;
        if (pagerBar == null) {
            return;
        }
        applyPagerSurface(AppearanceManager.navGlassStyle(this) != AppearanceManager.GLASS_NONE,
                navRadiusPx(), AppearanceManager.isFloatingNav(this));
    }

    /**
     * 底栏形状：页面选择器展开时与之合并（上直角 + 下圆角），收起时恢复完整胶囊。
     *
     * <p>合并态同时把海拔归零：底栏自身的投影会正好落在与选择器的接缝上，
     * 看起来像一条分割线，破坏「同一块表面」的连续感。
     *
     * <p>这里直接落到终态，用于初始化 / onResume 等无需过渡的场景；
     * 展开与收起的动画见 {@link #animateNavCornerTo(int, long)}。
     */
    private void applyPagerMergedShape() {
        if (navShell == null) {
            return;
        }
        if (navCornerAnimator != null) {
            navCornerAnimator.cancel();
        }
        applyNavCorner(pagerShown ? 0 : navRadiusPx());
    }

    /** 底栏圆角半径（px）：悬浮胶囊 20dp，贴底通栏 0 */
    private int navRadiusPx() {
        return AppearanceManager.isFloatingNav(this) ? px(NAV_RADIUS_DP) : 0;
    }

    /** 按「上圆角半径」设置底栏形状；下圆角恒为胶囊半径 */
    private void applyNavCorner(int topCornerPx) {
        if (navShell == null) {
            return;
        }
        navTopCornerPx = topCornerPx;
        int radius = navRadiusPx();
        ShapeAppearanceModel shape = ShapeAppearanceModel.builder()
                .setTopLeftCornerSize(topCornerPx)
                .setTopRightCornerSize(topCornerPx)
                .setBottomLeftCornerSize(radius)
                .setBottomRightCornerSize(radius)
                .build();
        navShell.setShapeAppearanceModel(shape);
    }

    /**
     * 投影归属：未合并时由底栏外壳投影；页面选择器展开后由覆盖层整体投影。
     *
     * <p>合并态不能让底栏自己投影：阴影会正好画在与选择器的接缝上，看起来像一条分割线。
     * 反过来也不能在选择器滑出 / 滑入的动画途中保留覆盖层投影 —— 覆盖层高度还包含
     * 正在移动的选择器，阴影会先原地滞留一块再突然消失。
     */
    private void applyNavShadow() {
        boolean glassOn = AppearanceManager.navGlassStyle(this) != AppearanceManager.GLASS_NONE;
        boolean floating = AppearanceManager.isFloatingNav(this);
        boolean merged = pagerShown;
        if (navShell != null) {
            navShell.setCardElevation(!merged && floating && !glassOn ? px(3) : 0);
        }
        applyOverlayElevation(merged && floating && !glassOn ? px(3) : 0);
        syncNavHighlightAndFluid(floating, glassOn, merged);
    }

    /**
     * 同步底栏与贡献页页面选择器的纯净外框描边和 2D 流体形变目标：
     * <ul>
     *   <li>合并态（贡献页页面选择器展开）：清除底栏独立描边以彻底消灭接缝分割线，
     *       改为在 {@code overlayContent} 上绘制一道纯净外框描边，并让底栏与选择器作为整体同步形变；</li>
     *   <li>未合并态：描边与形变回归 {@code navShell} 自身。</li>
     * </ul>
     */
    private void syncNavHighlightAndFluid(boolean floating, boolean glassOn, boolean merged) {
        int insetH = floating ? px(NAV_MARGIN_H_DP) : 0;
        int bottomGap = navBottomMargin();
        int navHeight = navShell == null ? 0 : Math.max(0, navShell.getHeight());
        int topInset = merged ? shadowTopInset(navHeight) : 0;
        CouiStyleHelper.applyNavCapsuleChrome(
                navShell, overlayContent, this,
                floating, glassOn, merged,
                insetH, topInset, bottomGap, navRadiusPx());
        if (bottomNav != null) {
            bottomNav.setDeformSurfaceOverride(merged && !navChromeHidden ? overlayContent : null);
        }
    }

    /**
     * 为贡献页页面选择器挂载 COUI 全向 2D 流体手势与跟手位置高光：
     * 手指在选择器（含页码等子控件）上按压并向任意方向滑动时，在指尖位置实时亮起跟随高光
     * （常态零静态高光），并联动合并后的整块胶囊（选择器 + 底栏 + 玻璃层）产生同步的
     * 2D 橡胶微位移、流体形变与果冻弹簧回弹。
     */
    private void attachPagerFluidTouch() {
        if (!(pagerBar instanceof CouiFluidPagerBar) || !AppearanceManager.isCoui(this)) {
            return;
        }
        final float maxOffsetPx = px(10);
        final float[] fluidOut = new float[4];
        final CouiTouchGlowDrawable pagerGlow = new CouiTouchGlowDrawable(this, pagerBar);
        pagerGlow.setCornerRadius(navRadiusPx());
        pagerBar.getOverlay().add(pagerGlow);
        pagerBar.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) ->
                pagerGlow.setBounds(0, 0, Math.max(0, r - l), Math.max(0, b - t)));
        pagerBar.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
            @Override
            public void onViewAttachedToWindow(View v) {
            }

            @Override
            public void onViewDetachedFromWindow(View v) {
                pagerGlow.resetImmediate();
            }
        });
        ((CouiFluidPagerBar) pagerBar).setOnFluidGesture(new CouiFluidPagerBar.OnFluidGesture() {
            @Override
            public void onFluidPress(float localX, float localY) {
                if (!CouiMotionHelper.enabled(MainActivity.this)
                        || !AppearanceManager.isFloatingNav(MainActivity.this)) {
                    return;
                }
                pagerGlow.setCornerRadius(navRadiusPx());
                if (pagerBar.getWidth() > 0 && pagerBar.getHeight() > 0) {
                    pagerGlow.setBounds(0, 0, pagerBar.getWidth(), pagerBar.getHeight());
                }
                pagerGlow.onTouchDown(MainActivity.this, localX, localY);
            }

            @Override
            public void onFluidMove(float localX, float localY, float dx, float dy,
                                    boolean dragging) {
                if (!CouiMotionHelper.enabled(MainActivity.this)
                        || !AppearanceManager.isFloatingNav(MainActivity.this)) {
                    return;
                }
                pagerGlow.onTouchMove(MainActivity.this, localX, localY);
                if (!dragging) {
                    return;
                }
                if (bottomNav != null && !navChromeHidden) {
                    bottomNav.applyExternalFluid(dx, dy);
                } else if (overlayContent != null) {
                    CouiMotionHelper.computeFluidTransform(
                            dx, dy, maxOffsetPx, 0.048f, 0.992f, fluidOut);
                    overlayContent.setPivotX(overlayContent.getWidth() / 2f);
                    overlayContent.setPivotY(overlayContent.getHeight() / 2f);
                    CouiMotionHelper.springToFluid(overlayContent,
                            fluidOut[0], fluidOut[1], fluidOut[2], fluidOut[3],
                            CouiMotionHelper.STIFFNESS_FLUID_TRACK,
                            CouiMotionHelper.DAMPING_FLUID_TRACK);
                    if (overlayBlur != null && overlayBlur.getVisibility() == View.VISIBLE) {
                        overlayBlur.setPivotX(overlayBlur.getWidth() / 2f);
                        overlayBlur.setPivotY(overlayBlur.getHeight() / 2f);
                        CouiMotionHelper.springToFluid(overlayBlur,
                                fluidOut[0], fluidOut[1], fluidOut[2], fluidOut[3],
                                CouiMotionHelper.STIFFNESS_FLUID_TRACK,
                                CouiMotionHelper.DAMPING_FLUID_TRACK);
                    }
                }
            }

            @Override
            public void onFluidRelease() {
                pagerGlow.onTouchUp(MainActivity.this);
                if (bottomNav != null && !navChromeHidden) {
                    bottomNav.resetExternalFluid();
                } else if (overlayContent != null) {
                    CouiMotionHelper.resetFluid(overlayContent);
                    if (overlayBlur != null) {
                        CouiMotionHelper.resetFluid(overlayBlur);
                    }
                }
            }
        });
    }

    /**
     * 合并态下把投影交给覆盖层整体。
     *
     * <p>轮廓要按底栏的外边距内缩，并扣掉底栏下外边距，否则阴影会比胶囊多出一段。
     * 覆盖层的 {@code clipChildren} 已关闭，阴影才能画到自身边界之外。
     */
    private void applyOverlayElevation(int elevationPx) {
        if (overlayContent == null) {
            return;
        }
        if (elevationPx <= 0) {
            overlayContent.setElevation(0f);
            return;
        }
        final int inset = AppearanceManager.isFloatingNav(this) ? px(NAV_MARGIN_H_DP) : 0;
        // 底栏下外边距始终扣掉：底栏隐藏后这段间距由页面选择器自己承担，
        // 因此两种状态下的「内容底边」都在同一位置
        final int bottomGap = navBottomMargin();
        final int radius = navRadiusPx();
        final int navHeight = navShell == null ? 0 : Math.max(0, navShell.getHeight());
        overlayContent.setOutlineProvider(new ViewOutlineProvider() {
            @Override
            public void getOutline(View view, Outline outline) {
                // 底栏滑出时选择器整体下移，轮廓顶边要跟着收进来，
                // 否则选择器上方会一直留着一块没有材质、只有投影的空带
                int top = shadowTopInset(navHeight);
                outline.setRoundRect(inset, top,
                        Math.max(inset + 1, view.getWidth() - inset),
                        Math.max(top + 1, Math.round(view.getHeight() - bottomGap)),
                        radius);
            }
        });
        overlayContent.setClipToOutline(false);
        overlayContent.setElevation(elevationPx);
    }

    /** 投影轮廓的顶边：底栏在场时跟随选择器的下移量，底栏已收起时贴回覆盖层顶部。 */
    private int shadowTopInset(int navHeightPx) {
        if (navShell != null && navShell.getVisibility() == View.GONE) {
            return 0;
        }
        return Math.min(blurTopInset, Math.max(0, navHeightPx));
    }

    /**
     * 上圆角在两种形态之间平滑过渡。
     *
     * <p>页面选择器退场时若直接把上圆角从 0 改成胶囊半径，会在那一帧出现
     * 「直角突然变圆角」的跳变；用与滑出动画同时长、同曲线的补间即可消除。
     * 连续切换时从当前值续接，不跳回起点。
     */
    private void animateNavCornerTo(int targetPx, long durationMs) {
        if (navShell == null) {
            return;
        }
        int radius = navRadiusPx();
        int from = navTopCornerPx >= 0 ? navTopCornerPx : radius;
        if (navCornerAnimator != null) {
            navCornerAnimator.cancel();
            navCornerAnimator = null;
        }
        if (durationMs <= 0L || from == targetPx) {
            applyNavCorner(targetPx);
            return;
        }
        navCornerAnimator = ValueAnimator.ofInt(from, targetPx);
        navCornerAnimator.setDuration(durationMs);
        navCornerAnimator.setInterpolator(MotionManager.standard(this));
        navCornerAnimator.addUpdateListener(a -> applyNavCorner((int) a.getAnimatedValue()));
        navCornerAnimator.start();
    }

    /** 玻璃蒙版色：亚克力更厚实（高不透明度），液态玻璃更通透 */
    private int glassTint(int glass) {
        boolean liquid = glass == AppearanceManager.GLASS_LIQUID;
        int base = MaterialColors.getColor(navShell, liquid
                ? com.google.android.material.R.attr.colorSurfaceContainer
                : com.google.android.material.R.attr.colorSurfaceContainerHigh);
        return withAlpha(base, liquid ? 0.42f : 0.80f);
    }

    /** 玻璃高光描边：仅液态玻璃使用，模拟玻璃棱边 */
    private int glassRim(int glass) {
        if (glass != AppearanceManager.GLASS_LIQUID) {
            return Color.TRANSPARENT;
        }
        return withAlpha(MaterialColors.getColor(navShell,
                com.google.android.material.R.attr.colorOutline), 0.55f);
    }

    private static int withAlpha(int color, float alpha) {
        float clamped = Math.max(0f, Math.min(1f, alpha));
        return (color & 0x00FFFFFF) | (Math.round(255f * clamped) << 24);
    }

    private int px(int dp) {
        return Math.round(dp * getResources().getDisplayMetrics().density);
    }

    private void requestOverlayBlurUpdate() {
        // 覆盖层高度可能刚变过（底栏显隐、选择器展开）：玻璃层要一起跟上，
        // 否则会剩下一整条高度不对的玻璃带。补间进行中则交给补间自己收尾。
        if (blurAnimator == null || !blurAnimator.isRunning()) {
            syncOverlayBounds();
        }
        if (overlayBlur != null) {
            overlayBlur.markDirty();
        }
        if (railBlur != null && railBlur.getVisibility() == View.VISIBLE) {
            railBlur.markDirty();
        }
    }

    // ------------------------------------------------------------------
    // 预见性返回（Android 13+ Predictive Back）
    // ------------------------------------------------------------------

    /**
     * 注册返回回调，让「我的贡献 → 歌曲百科」的返回也走手势进度驱动动画：
     * 手势进行中页面随手势位移，取消时回弹，确认时才真正切换目的地。
     * 非「我的贡献」目的地时该回调保持禁用，交还给系统完成 Activity 退场动画。
     */
    private void setupPredictiveBack() {
        backCallback = new OnBackPressedCallback(false) {
            @Override
            public void handleOnBackProgressed(@NonNull BackEventCompat backEvent) {
                if (destination == DEST_WIKI) return;
                View target = pageFor(destination);
                if (target == null) return;
                int width = target.getWidth();
                if (width <= 0) return;
                predictiveBackPage = target;
                boolean fromLeft = backEvent.getSwipeEdge() == BackEventCompat.EDGE_LEFT;
                float progress = Math.max(0f, Math.min(1f, backEvent.getProgress()));
                float shift = progress * width * 0.25f;
                target.setTranslationX(fromLeft ? shift : -shift);
                target.setAlpha(1f - progress * 0.25f);
            }

            @Override
            public void handleOnBackCancelled() {
                resetPredictiveBackOffset(true);
            }

            @Override
            public void handleOnBackPressed() {
                resetPredictiveBackOffset(false);
                if (destination == DEST_WIKI) {
                    setEnabled(false);
                    getOnBackPressedDispatcher().onBackPressed();
                    return;
                }
                selectBottomNavItem(DEST_WIKI);
                switchDestination(DEST_WIKI);
            }
        };
        getOnBackPressedDispatcher().addCallback(this, backCallback);
    }

    private void resetPredictiveBackOffset(boolean animated) {
        View target = predictiveBackPage != null ? predictiveBackPage : pageFor(destination);
        predictiveBackPage = null;
        if (target == null) return;
        target.animate().cancel();
        if (animated) {
            target.animate()
                    .translationX(0f)
                    .alpha(1f)
                    .setDuration(MotionManager.controlDuration(this))
                    .setInterpolator(MotionManager.standard(this))
                    .start();
        } else {
            target.setTranslationX(0f);
            target.setAlpha(1f);
        }
    }

    // ------------------------------------------------------------------
    // 「我的贡献」页面搭建
    // ------------------------------------------------------------------

    private void setupContributions() {
        groupTransport = findViewById(R.id.group_transport);
        tabLayout = findViewById(R.id.tab_layout);
        chipStatus = findViewById(R.id.chip_status);
        recyclerView = findViewById(R.id.recycler_view);
        contribScroll = findViewById(R.id.contrib_scroll);
        contribSwipe = findViewById(R.id.contrib_swipe);

        transportCard = findViewById(R.id.contrib_transport_card);
        accountTitle = findViewById(R.id.tv_account_title);
        accountCard = findViewById(R.id.contrib_account_card);
        searchCard = findViewById(R.id.contrib_search_card);

        pagerBar = findViewById(R.id.contrib_pager);
        btnPagePrev = findViewById(R.id.btn_page_prev);
        btnPageNext = findViewById(R.id.btn_page_next);
        btnPageFirst = findViewById(R.id.btn_page_first);
        btnPageLast = findViewById(R.id.btn_page_last);
        tvPageInfo = findViewById(R.id.tv_page_info);

        tilSearchKeyword = findViewById(R.id.til_search_keyword);
        etSearchKeyword = findViewById(R.id.et_search_keyword);
        rowSearchDate = findViewById(R.id.row_search_date);
        tvSearchDate = findViewById(R.id.tv_search_date);
        btnSearchApply = findViewById(R.id.btn_search_apply);
        btnSearchReset = findViewById(R.id.btn_search_reset);
        if (WindowLayoutMetrics.useNavigationRail(
                WindowLayoutMetrics.screenWidthDp(this),
                WindowLayoutMetrics.screenHeightDp(this))) {
            LinearLayout searchRow = findViewById(R.id.search_actions_row);
            if (searchRow != null) {
                searchRow.setGravity(Gravity.END);
            }
            if (btnSearchReset != null) {
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                btnSearchReset.setMinWidth(px(108));
                btnSearchReset.setLayoutParams(lp);
            }
            if (btnSearchApply != null) {
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                lp.setMarginStart(px(10));
                btnSearchApply.setMinWidth(px(124));
                btnSearchApply.setLayoutParams(lp);
            }
        }
        tvSearchResult = findViewById(R.id.tv_search_result);

        searchNormal = findViewById(R.id.search_normal);
        searchCompact = findViewById(R.id.search_compact);
        tilSearchKeywordCompact = findViewById(R.id.til_search_keyword_compact);
        etSearchKeywordCompact = findViewById(R.id.et_search_keyword_compact);
        btnSearchDateCompact = findViewById(R.id.btn_search_date_compact);
        btnSearchApplyCompact = findViewById(R.id.btn_search_apply_compact);

        ivAvatar = findViewById(R.id.iv_avatar);
        tvAccountName = findViewById(R.id.tv_account_name);
        tvAccountUid = findViewById(R.id.tv_account_uid);
        tvAccountStats = findViewById(R.id.tv_account_stats);
        btnAccountAction = findViewById(R.id.btn_account_action);

        stateLoading = findViewById(R.id.contrib_loading);
        stateEmpty = findViewById(R.id.contrib_empty);
        stateError = findViewById(R.id.contrib_error);
        emptyTitle = findViewById(R.id.contrib_empty_title);
        emptyDesc = findViewById(R.id.contrib_empty_desc);
        errorMessage = findViewById(R.id.contrib_error_message);
        errorAction = findViewById(R.id.contrib_error_action);

        errorAction.setOnClickListener(v -> {
            HapticsManager.tap(v);
            if (errorActionGoLogin) {
                loginLauncher.launch(new Intent(this, LoginActivity.class));
            } else {
                reload();
            }
        });
        btnAccountAction.setOnClickListener(v -> {
            HapticsManager.tap(v);
            onAccountAction();
        });

        buildTransportOptions();
        buildTypeTabs();
        buildStatusChips();

        adapter = new ContributionAdapter(this::onContributionClick);
        adapter.setGestureListener(this::onContributionGesture);
        adapter.setActionResolver(gesture -> WikiPrefs.cardAction(this, gesture));
        coversSettingSnapshot = WikiPrefs.showContributionCovers(this);
        adapter.setShowCovers(coversSettingSnapshot);
        MaxWidthLinearLayout contribMax = findViewById(R.id.contrib_max_width);
        if (contribMax != null) {
            contribMax.setGridMode(true);
        }
        final int spanCount = WindowLayoutMetrics.contributionColumns(WindowLayoutMetrics.screenWidthDp(this));
        adapter.setMultiColumn(spanCount > 1);
        recyclerView.setLayoutManager(new GridLayoutManager(this, spanCount));
        recyclerView.setHasFixedSize(false);
        // 翻页 / 切分类时列表是整页替换，ItemAnimator 的「移除 + 新增」动画会与 DiffUtil
        // 的差异更新叠加成一次可见的闪烁；这里关闭条目动画，更新即时、稳定。
        recyclerView.setItemAnimator(null);
        recyclerView.setAdapter(adapter);
        // 内容不足一屏时也允许触发超限回弹，保证「所有状态下」交互一致
        if (contribScroll != null) {
            contribScroll.setOverScrollMode(View.OVER_SCROLL_ALWAYS);
        }

        btnPagePrev.setOnClickListener(v -> {
            HapticsManager.swipe(v);
            if (currentPage > 1) {
                navigateToPage(currentPage - 1);
            }
        });
        btnPageNext.setOnClickListener(v -> {
            HapticsManager.swipe(v);
            if (currentPage < totalPages) {
                navigateToPage(currentPage + 1);
            }
        });
        // 首 / 末页快捷跳转（需求 4）
        btnPageFirst.setOnClickListener(v -> {
            HapticsManager.swipe(v);
            if (currentPage > 1) {
                navigateToPage(1);
            }
        });
        btnPageLast.setOnClickListener(v -> {
            HapticsManager.swipe(v);
            if (currentPage < totalPages) {
                navigateToPage(totalPages);
            }
        });
        // 点击当前页码展开页码选择面板（需求 4）
        tvPageInfo.setOnClickListener(v -> {
            HapticsManager.tap(v);
            showPagePicker();
        });
        // Expressive / COUI 按压反馈：COUI 使用物理弹簧，原版保持 120ms/180ms 缩放
        CouiMotionHelper.attachButtonPressDeform(btnPageFirst);
        CouiMotionHelper.attachButtonPressDeform(btnPageLast);
        tvPageInfo.setOnTouchListener((v, event) -> {
            if (CouiMotionHelper.enabled(this)) {
                switch (event.getActionMasked()) {
                    case android.view.MotionEvent.ACTION_DOWN:
                        CouiMotionHelper.springToScale(v, 0.95f, 0.95f,
                                CouiMotionHelper.STIFFNESS_PRESS, CouiMotionHelper.DAMPING_PRESS);
                        break;
                    case android.view.MotionEvent.ACTION_UP:
                    case android.view.MotionEvent.ACTION_CANCEL:
                        CouiMotionHelper.springToScale(v, 1f, 1f,
                                CouiMotionHelper.STIFFNESS_RELEASE,
                                CouiMotionHelper.DAMPING_RELEASE);
                        break;
                    default:
                        break;
                }
                return false;
            }
            switch (event.getActionMasked()) {
                case android.view.MotionEvent.ACTION_DOWN:
                    v.animate().scaleX(0.96f).scaleY(0.96f)
                            .setDuration(120L)
                            .setInterpolator(MotionManager.standard(this)).start();
                    break;
                case android.view.MotionEvent.ACTION_UP:
                case android.view.MotionEvent.ACTION_CANCEL:
                    v.animate().scaleX(1f).scaleY(1f)
                            .setDuration(180L)
                            .setInterpolator(MotionManager.standard(this)).start();
                    break;
                default:
                    break;
            }
            // 不消费事件，点击回调仍然照常触发
            return false;
        });
        attachPagerFluidTouch();

        setupSwipeRefresh();
        setupSearch();
        applyCardVisibility();
        // 显示设置改动后立即刷新卡片显隐，避免「改完要等一会儿才生效」
        WikiPrefs.get(this).registerOnSharedPreferenceChangeListener(displayPrefListener);

        // 滚动时按下一帧重建一次采样，实现动态模糊跟随而非静态贴图；
        // 同时驱动「分类标签吸顶 / 状态标签与底栏显隐」的同一套方向判定。
        if (contribScroll != null) {
            scrollChrome = new ScrollChromeState(px(CHROME_HIDE_DP), px(CHROME_SHOW_DP),
                    px(CHIPS_HIDE_DP), px(CHIPS_SHOW_DP));
            chipStatusScroll = findViewById(R.id.chip_status_scroll);
            // 吸顶时分类标签必须盖住被收起的状态标签，因此需要 Z 排序；
            // 但 TabLayout 自带宽幅背景，一旦有 elevation 就会在标签栏上下各投出一条
            // 明显的分隔线（吸顶前后外观不一致）。去掉轮廓后 Z 只参与绘制排序，
            // 不再产生任何阴影。
            if (tabLayout != null) {
                tabLayout.setOutlineProvider(null);
                ViewCompat.setTranslationZ(tabLayout, px(6));
            }
            if (chipStatusScroll != null) {
                chipStatusScroll.setOutlineProvider(null);
                ViewCompat.setTranslationZ(chipStatusScroll, px(5));
            }
            contribScroll.setOnScrollChangeListener(
                    (NestedScrollView.OnScrollChangeListener) (v, scrollX, scrollY, oldX, oldY) -> {
                        if (scrollY != oldY) {
                            requestOverlayBlurUpdate();
                            onContribScrolled(scrollY);
                        }
                    });
            // 卡片显隐、旋转、字体缩放都会改变标签在内容中的位置，布局完成后重新套用吸顶
            contribLayoutListener = this::syncScrollChromeAfterLayout;
            contribScroll.getViewTreeObserver().addOnGlobalLayoutListener(contribLayoutListener);
        }
    }

    // ------------------------------------------------------------------
    // 「我的贡献」滚动显隐
    // ------------------------------------------------------------------

    /** 分类标签在滚动内容中的纵坐标（未完成布局时返回 -1）。 */
    private int contribTabsTop() {
        if (tabLayout == null) {
            return -1;
        }
        int top = tabLayout.getTop();
        return top >= 0 ? top : -1;
    }

    private boolean contribTabsPinned(int scrollY) {
        int tabTop = contribTabsTop();
        return tabTop >= 0 && scrollY > 0 && scrollY >= tabTop;
    }

    /** 滚动采样：方向判定 → 标签吸顶 → 状态标签与底栏显隐。 */
    private void onContribScrolled(int scrollY) {
        if (scrollChrome == null || tabLayout == null) {
            return;
        }
        lastContribScrollY = Math.max(0, scrollY);
        boolean pinned = contribTabsPinned(lastContribScrollY);
        ScrollChromeState.State state = scrollChrome.update(lastContribScrollY, pinned);
        applyStickyTabs(lastContribScrollY, pinned);
        applyChipsHidden(state.chipsHidden, pinned);
        setNavChromeVisible(!state.navHidden);
    }

    /**
     * 布局变化后重新套用吸顶位置。
     *
     * <p>只按当前坐标重排，不产生新的滚动增量，避免「卡片显隐」被误判成一次滑动。
     */
    private void syncScrollChromeAfterLayout() {
        if (scrollChrome == null || tabLayout == null || contribScroll == null) {
            return;
        }
        if (destination != DEST_CONTRIBUTIONS) {
            return;
        }
        int y = Math.max(0, contribScroll.getScrollY());
        lastContribScrollY = y;
        boolean pinned = contribTabsPinned(y);
        // 吸顶状态变化意味着标签在内容中的位置变了：重置累计位移，避免被当成一次滑动
        if (pinned != contribPinned) {
            scrollChrome.skipTo(y);
        }
        applyStickyTabs(y, pinned);
        applyChipsHidden(scrollChrome.state().chipsHidden, pinned);
    }

    /** 分类标签吸顶：标签跟着内容滚到顶部后，用反向位移固定在那里。 */
    private void applyStickyTabs(int scrollY, boolean pinned) {
        if (tabLayout == null) {
            return;
        }
        contribPinned = pinned;
        int tabTop = contribTabsTop();
        float dy = pinned && tabTop >= 0 ? scrollY - tabTop : 0f;
        tabLayout.setTranslationY(dy);
    }

    /**
     * 状态标签显隐：只有分类标签吸顶后、下拉累计超过阈值才收起；上滑达到恢复阈值即滑回。
     *
     * <p>位移不改变布局，标签让出的空间由列表容器随同一段动画上移填补：不会有空白带，
     * 也不会出现「标签已收起、列表还在原位」的错位。
     */
    private void applyChipsHidden(boolean hidden, boolean pinned) {
        animateChipsTo(hidden && pinned ? 1f : 0f);
        // 即使进度没变，吸顶基准也会随滚动改变：每帧都必须重算位移，
        // 否则标签行会跟着内容飘走（表现为夹在两张卡片之间）
        applyChipsOffset(lastContribScrollY, pinned, chipsProgress);
    }

    /** 把状态标签的收起进度动画到目标值；目标未变时不动，避免滚动中反复重启动画。 */
    private void animateChipsTo(float target) {
        boolean running = chipsAnimator != null && chipsAnimator.isRunning();
        if (Math.abs(chipsTarget - target) < 0.001f
                && (running || Math.abs(chipsProgress - target) < 0.001f)) {
            return;
        }
        chipsTarget = target;
        if (chipsAnimator != null) {
            chipsAnimator.cancel();
            chipsAnimator = null;
        }
        long duration = MotionManager.controlDuration(this);
        if (duration <= 0L || Math.abs(chipsProgress - target) < 0.001f) {
            chipsProgress = target;
            applyChipsOffset(lastContribScrollY, contribPinned, chipsProgress);
            return;
        }
        ValueAnimator animator = ValueAnimator.ofFloat(chipsProgress, target);
        chipsAnimator = animator;
        animator.setDuration(duration);
        animator.setInterpolator(MotionManager.emphasized(this));
        animator.addUpdateListener(a -> {
            chipsProgress = (float) a.getAnimatedValue();
            applyChipsOffset(lastContribScrollY, contribPinned, chipsProgress);
        });
        animator.addListener(new AnimatorListenerAdapter() {
            @Override
            public void onAnimationEnd(Animator animation) {
                if (chipsAnimator == animation) {
                    chipsAnimator = null;
                }
            }
        });
        animator.start();
    }

    /** 按给定收起进度（0..1）套用状态标签与列表的位移。 */
    private void applyChipsOffset(int scrollY, boolean pinned, float progress) {
        if (chipStatusScroll == null) {
            return;
        }
        int height = chipStatusScroll.getHeight();
        if (height <= 0) {
            return;
        }
        int tabTop = contribTabsTop();
        // 与分类标签栏用同一基准位移：吸顶后状态标签行固定在标签栏正下方，
        // 列表按自身滚动从它下面穿过。此前只按标签行自己的位置补偿，少算了
        // 标签栏那一段高度，标签行会被压进标签栏里，还会从卡片之间透出来。
        float pinDy = pinned && tabTop >= 0 ? Math.max(0, scrollY - tabTop) : 0f;
        chipsHideOffset = -progress * height;
        chipStatusScroll.setTranslationY(pinDy + chipsHideOffset);
        // 吸顶后给状态标签行铺一层不透明底色，否则列表会从 chip 之间的空隙里透出来
        if (pinned != chipsSurfacePainted) {
            chipsSurfacePainted = pinned;
            chipStatusScroll.setBackgroundColor(pinned
                    ? MaterialColors.getColor(tabLayout,
                            com.google.android.material.R.attr.colorSurface)
                    : Color.TRANSPARENT);
        }
    }

    /**
     * 底栏滚动显隐。
     *
     * <p>隐藏时底栏本身平移出屏幕，页面选择器反向补偿同样的位移，因此分页控件
     * 始终停在原位；随后把底栏设为 {@code GONE}，覆盖层高度随之收缩，
     * 玻璃层与列表底部留白一起收回，不会留下一条与底栏等高的空条。
     */
    private void setNavChromeVisible(boolean visible) {
        if (navShell == null || useNavRail) {
            return;
        }
        boolean hidden = !visible;
        if (navChromeHidden == hidden) {
            return;
        }
        navChromeHidden = hidden;
        if (navChromeShift <= 0) {
            navChromeShift = measureNavChromeShift();
        }
        final int shift = navChromeShift;
        final int navHeight = Math.max(0, shift - navBottomMargin());
        final long duration = MotionManager.controlDuration(this);
        final float pagerRadius = AppearanceManager.isFloatingNav(this) ? px(NAV_RADIUS_DP) : 0f;
        navShell.animate().cancel();
        if (pagerBar != null) {
            pagerBar.animate().cancel();
        }
        // 底栏让位后，页面选择器补成完整的单行圆角胶囊；底栏回来时下圆角收回，
        // 两块表面重新拼成一条连续的面
        animatePagerCornersTo(hidden ? pagerRadius : 0f, duration);
        animateMiniAudioLiftTo(computeMiniTargetLiftPx(), duration);
        if (duration <= 0L) {
            navShell.setVisibility(visible ? View.VISIBLE : View.GONE);
            navShell.setTranslationY(0f);
            navShell.setAlpha(1f);
            applyPagerBottomMargin(hidden);
            if (pagerBar != null) {
                pagerBar.setTranslationY(0f);
            }
            applyNavShadow();
            // 布局高度已经变化，玻璃层按新高度直接对齐
            applyBlurInset(blurHiddenNavHeight());
            syncOverlayBounds();
            requestOverlayBlurUpdate();
            return;
        }
        boolean floating = AppearanceManager.isFloatingNav(this);
        final int pagerShift = Math.max(0, navHeight - (floating ? 0 : attachedBottomInset()));
        boolean pagerShown = pagerBar != null && pagerBar.getVisibility() == View.VISIBLE;
        if (!visible) {
            if (pagerShown) {
                // 悬浮态走底栏净高；贴底态扣除小横条安全区，使终态与独立分页器垫高后无缝衔接
                pagerBar.animate().translationY(pagerShift)
                        .setDuration(duration)
                        .setInterpolator(MotionManager.standard(this))
                        .start();
            }
            // 覆盖层高度要等底栏真正 GONE 才收缩，玻璃层先跟着同一段动画把底栏那一段裁掉，
            // 否则选择器上方会残留一条底栏高度的玻璃带
            animateBlurInsetTo(navHeight, duration);
            navShell.animate().translationY(shift).alpha(0f)
                    .setDuration(duration)
                    .setInterpolator(MotionManager.standard(this))
                    .withEndAction(() -> {
                        // 取消动画也会走到这里：只有仍处于「应隐藏」状态时才收尾
                        if (!navChromeHidden) {
                            return;
                        }
                        navShell.setVisibility(View.GONE);
                        navShell.setTranslationY(0f);
                        navShell.setAlpha(1f);
                        // 底栏消失后由选择器自己让出底边距，视觉位置与动画终点一致
                        applyPagerBottomMargin(true);
                        if (pagerBar != null) {
                            pagerBar.setTranslationY(0f);
                        }
                        // 底栏已 GONE，覆盖层高度不再包含它：重装轮廓，
                        // 倒 U 形投影跟着收到只剩选择器的这一块上
                        applyNavShadow();
                        // 补间可能被取消在半路：按终态收口，玻璃层裁掉整条底栏高度
                        if (blurAnimator != null) {
                            blurAnimator.cancel();
                            blurAnimator = null;
                        }
                        applyBlurInset(blurHiddenNavHeight());
                        syncOverlayBounds();
                        requestOverlayBlurUpdate();
                    })
                    .start();
        } else {
            // 选择器先按「与底栏合并」的布局归位，再用等量位移补上差值，
            // 随底栏一起滑回，不会在结尾那一帧跳一下
            applyPagerBottomMargin(false);
            // 底栏还没重新参与布局：玻璃层先按「已收起」的裁剪量起步
            if (blurAnimator != null) {
                blurAnimator.cancel();
                blurAnimator = null;
            }
            applyBlurInset(navHeight);
            navShell.setVisibility(View.VISIBLE);
            navShell.setTranslationY(shift);
            navShell.setAlpha(0f);
            // 底栏重新参与布局：投影轮廓按新的覆盖层高度重算，倒 U 形阴影随底栏一起滑回
            applyNavShadow();
            // 玻璃层再随底栏一起长回来
            animateBlurInsetTo(0, duration);
            if (pagerShown) {
                pagerBar.setTranslationY(pagerShift);
                pagerBar.animate().translationY(0f)
                        .setDuration(duration)
                        .setInterpolator(MotionManager.standard(this))
                        .start();
            }
            navShell.animate().translationY(0f).alpha(1f)
                    .setDuration(duration)
                    .setInterpolator(MotionManager.standard(this))
                    .start();
        }
    }

    /** 底栏外壳的下外边距（悬浮态为手势安全区 + 视觉间距，贴底态为 0）。 */
    private int navBottomMargin() {
        if (navShell == null
                || !(navShell.getLayoutParams() instanceof ViewGroup.MarginLayoutParams)) {
            return 0;
        }
        return Math.max(0,
                ((ViewGroup.MarginLayoutParams) navShell.getLayoutParams()).bottomMargin);
    }

    /**
     * 页面选择器的底边距与系统小横条安全区适配（r41 #5a）：
     * <ul>
     *   <li>悬浮态（{@code floating == true}）：独立成单行胶囊时让出与底栏相同的外边距（含手势安全区），
     *       合并态外边距归零；</li>
     *   <li>非悬浮/贴底态（{@code floating == false}）：独立吸底时把 {@link #attachedBottomInset()}
     *       叠加到底部内边距，让背景自然延伸至屏幕最底边且按钮完整避让系统小横条，合并回底栏时还原。</li>
     * </ul>
     */
    private void applyPagerBottomMargin(boolean standalone) {
        if (pagerBar == null
                || !(pagerBar.getLayoutParams() instanceof ViewGroup.MarginLayoutParams)) {
            return;
        }
        if (pagerBasePaddingBottom < 0) {
            pagerBasePaddingBottom = pagerBar.getPaddingBottom();
        }
        boolean floating = AppearanceManager.isFloatingNav(this);
        ViewGroup.MarginLayoutParams lp =
                (ViewGroup.MarginLayoutParams) pagerBar.getLayoutParams();
        int targetMargin = (standalone && (floating || useNavRail))
                ? (useNavRail ? railBottomMarginPx() : navBottomMargin())
                : 0;
        if (lp.bottomMargin != targetMargin) {
            lp.bottomMargin = targetMargin;
            pagerBar.setLayoutParams(lp);
            overlayGeometryDirty = true;
        }
        int targetPadBottom = pagerBasePaddingBottom
                + (standalone && !floating && !useNavRail ? attachedBottomInset() : 0);
        if (pagerBar.getPaddingBottom() != targetPadBottom) {
            pagerBar.setPadding(
                    pagerBar.getPaddingLeft(),
                    pagerBar.getPaddingTop(),
                    pagerBar.getPaddingRight(),
                    targetPadBottom);
            overlayGeometryDirty = true;
        }
    }

    /** 隐藏底栏需要让出的高度：底栏自身 + 其下外边距。 */
    private int measureNavChromeShift() {
        if (navShell == null || navShell.getHeight() <= 0) {
            return px(CHROME_HIDE_DP);
        }
        int bottomMargin = 0;
        ViewGroup.LayoutParams params = navShell.getLayoutParams();
        if (params instanceof ViewGroup.MarginLayoutParams) {
            bottomMargin = ((ViewGroup.MarginLayoutParams) params).bottomMargin;
        }
        return navShell.getHeight() + Math.max(0, bottomMargin);
    }

    /**
     * 复位滚动显隐：切换目的地、切分类 / 状态、翻页、下拉刷新后调用。
     *
     * <p>复位的是「累计位移」，当前滚动位置仍会重新参与一次吸顶计算，
     * 因此不会把用户已经滚到的位置硬拽回顶部。
     */
    private void resetScrollChrome() {
        if (scrollChrome == null) {
            return;
        }
        int y = contribScroll == null ? 0 : Math.max(0, contribScroll.getScrollY());
        scrollChrome.skipTo(y);
        lastContribScrollY = y;
        if (chipsAnimator != null) {
            chipsAnimator.cancel();
            chipsAnimator = null;
        }
        chipsProgress = 0f;
        chipsTarget = 0f;
        boolean pinned = contribTabsPinned(y);
        applyStickyTabs(y, pinned);
        applyChipsOffset(y, pinned, 0f);
        setNavChromeVisible(true);
    }

    // ------------------------------------------------------------------
    // 原生下拉刷新（需求 2）
    // ------------------------------------------------------------------

    /**
     * 下拉刷新：使用 MD3 设计语言原生的圆形旋转指示器（{@link SwipeRefreshLayout}），
     * 触发瞬间同步播放「滑动」场景的系统振动反馈，与平台交互规范保持一致。
     */
    private void setupSwipeRefresh() {
        if (contribSwipe == null) {
            return;
        }
        int primary = MaterialColors.getColor(contribSwipe,
                androidx.appcompat.R.attr.colorPrimary);
        int container = MaterialColors.getColor(contribSwipe,
                com.google.android.material.R.attr.colorSurfaceContainerHigh);
        contribSwipe.setColorSchemeColors(primary);
        contribSwipe.setProgressBackgroundColorSchemeColor(container);
        contribSwipe.setOnRefreshListener(() -> {
            HapticsManager.swipe(contribSwipe);
            reload();
        });
    }

    /** 任何一次加载有了结果（内容 / 空 / 错误）都要收起下拉指示器 */
    private void stopRefresh() {
        if (contribSwipe != null && contribSwipe.isRefreshing()) {
            contribSwipe.setRefreshing(false);
        }
    }

    // ------------------------------------------------------------------
    // 顶部卡片显隐（需求 3 / 6）
    // ------------------------------------------------------------------

    /**
     * 按显示设置应用各全宽卡片的显隐。
     *
     * <p>需求 6 的「下方内容自动上移」由布局本身保证：这些卡片同处一个纵向
     * {@link android.widget.LinearLayout}，{@link View#GONE} 的视图不参与测量与布局，
     * 其后的 Tab / 筛选 / 列表会自然上移填充空出的空间；下拉刷新外壳以
     * {@code layout_weight=1} 撑满剩余高度，因此无论隐藏到何种程度都始终可下拉。
     */
    private void applyCardVisibility() {
        transportCardSnapshot = WikiPrefs.showTransportCard(this);
        accountCardSnapshot = WikiPrefs.showAccountCard(this);
        searchCardSnapshot = WikiPrefs.showContributionSearch(this);
        if (transportCard != null) {
            transportCard.setVisibility(transportCardSnapshot ? View.VISIBLE : View.GONE);
        }
        if (accountTitle != null) {
            accountTitle.setVisibility(accountCardSnapshot ? View.VISIBLE : View.GONE);
        }
        if (accountCard != null) {
            accountCard.setVisibility(accountCardSnapshot ? View.VISIBLE : View.GONE);
        }
        if (searchCard != null) {
            searchCard.setVisibility(searchCardSnapshot ? View.VISIBLE : View.GONE);
        }
    }

    // ------------------------------------------------------------------
    // 分页交互组件（需求 4）
    // ------------------------------------------------------------------

    /**
     * 页码选择面板：以 MD3 单选子菜单列出全部页码。
     *
     * <p>面板内只保留页码本身 —— 「跳转第一页 / 最后一页」已由外部功能图标承担，
     * 重复列出既冗余又会让图标行显得拥挤重叠，因此这里彻底移除。
     */
    private void showPagePicker() {
        if (totalPages <= 1) {
            HapticsManager.reject(tvPageInfo);
            return;
        }
        final int pages = totalPages;
        final String[] items = new String[pages];
        for (int i = 0; i < pages; i++) {
            items[i] = getString(R.string.contrib_page_current, i + 1);
        }
        int checked = Math.max(0, Math.min(pages - 1, currentPage - 1));

        SheetList.singleChoice(this, getString(R.string.contrib_page_picker_title, pages),
                items, checked, which -> {
                    int target = which + 1;
                    if (target != currentPage) {
                        HapticsManager.swipe(tvPageInfo);
                        navigateToPage(target);
                    }
                });
    }

    // ------------------------------------------------------------------
    // 贡献信息搜索（需求 5）
    // ------------------------------------------------------------------

    private void setupSearch() {
        if (etSearchKeyword != null) {
            etSearchKeyword.setOnEditorActionListener((v, actionId, event) -> {
                hideKeyboard();
                applySearch();
                return true;
            });
        }
        if (tilSearchKeyword != null) {
            // 清空按钮：除了清空输入，同时立即恢复未过滤的列表
            tilSearchKeyword.setEndIconOnClickListener(v -> {
                if (etSearchKeyword != null) {
                    etSearchKeyword.setText("");
                }
                HapticsManager.toggle(v);
                applySearch();
            });
        }
        if (rowSearchDate != null) {
            rowSearchDate.setOnClickListener(v -> {
                HapticsManager.tap(v);
                showDateRangePicker();
            });
        }
        if (btnSearchApply != null) {
            btnSearchApply.setOnClickListener(v -> {
                HapticsManager.tap(v);
                applySearch();
            });
        }
        if (btnSearchReset != null) {
            btnSearchReset.setOnClickListener(v -> {
                HapticsManager.tap(v);
                resetSearch();
            });
        }
        // 精简单行布局：业务逻辑与普通布局完全一致，只是控件换了一套
        if (etSearchKeywordCompact != null) {
            etSearchKeywordCompact.setOnEditorActionListener((v, actionId, event) -> {
                hideKeyboard();
                applySearch();
                return true;
            });
        }
        if (tilSearchKeywordCompact != null) {
            // 单行布局把「重置」合并为输入框右侧常驻图标，清空关键词与日期并重新加载
            tilSearchKeywordCompact.setEndIconOnClickListener(v -> {
                HapticsManager.toggle(v);
                resetSearch();
            });
        }
        if (btnSearchDateCompact != null) {
            btnSearchDateCompact.setOnClickListener(v -> {
                HapticsManager.tap(v);
                showDateRangePicker();
            });
        }
        if (btnSearchApplyCompact != null) {
            btnSearchApplyCompact.setOnClickListener(v -> {
                HapticsManager.tap(v);
                applySearch();
            });
        }
        applySearchLayout();
        updateSearchDateLabel();
    }

    /**
     * 按设置切换「普通竖向」与「精简单行」两种搜索卡片布局。
     *
     * <p>切换时把已输入的关键词在两套输入框之间带过去，避免用户切完布局还要重新输入；
     * 仅在模式真的变化时搬运，避免覆盖用户正在编辑的内容。
     */
    private void applySearchLayout() {
        boolean compact = WikiPrefs.compactSearchLayout(this);
        if (compact != searchCompactMode) {
            EditText from = compact ? etSearchKeyword : etSearchKeywordCompact;
            EditText to = compact ? etSearchKeywordCompact : etSearchKeyword;
            if (from != null && to != null) {
                Editable text = from.getText();
                String value = text == null ? "" : text.toString();
                to.setText(value);
                to.setSelection(value.length());
            }
        }
        searchCompactMode = compact;
        if (searchNormal != null) {
            searchNormal.setVisibility(compact ? View.GONE : View.VISIBLE);
        }
        if (searchCompact != null) {
            searchCompact.setVisibility(compact ? View.VISIBLE : View.GONE);
        }
    }

    /**
     * 提交日期筛选：与专辑上传页使用<b>同一个单日选择器</b>（{@code datePicker}）。
     *
     * <p>此前这里用 {@code dateRangePicker}，虽然同属 MD3，但双栏头部 / 区间高亮的形态
     * 与专辑上传页的单日选择器完全不同。现在改为「先选开始、再选结束」的两步单日选择，
     * 控件样式与专辑上传页完全一致。
     */
    private void showDateRangePicker() {
        Long start = searchDateFrom > 0 ? localDayStartUtc(searchDateFrom) : null;
        pickSingleDate(R.string.contrib_search_date_from, start, first -> {
            Long end = searchDateTo > 0 ? localDayStartUtc(searchDateTo) : first;
            // 等第一个选择器完全关闭后再弹第二个，避免两个 DialogFragment 抢占事务
            getWindow().getDecorView().post(() ->
                    pickSingleDate(R.string.contrib_search_date_to, end, second -> {
                        long from = first;
                        long to = second;
                        if (to < from) {
                            long swap = from;
                            from = to;
                            to = swap;
                        }
                        final long finalFrom = from;
                        final long finalTo = to;
                        searchDateFrom = localDayStart(finalFrom);
                        searchDateTo = localDayEnd(finalTo);
                        updateSearchDateLabel();
                        HapticsManager.confirm(rowSearchDate);
                        applySearch();
                    }));
        });
    }

    /** 单日选择器：参数与回填时区与专辑上传页的发行日期选择保持一致。 */
    private void pickSingleDate(@StringRes int titleRes, @Nullable Long selection,
                                java.util.function.Consumer<Long> onPick) {
        MaterialDatePicker.Builder<Long> builder = MaterialDatePicker.Builder.datePicker();
        builder.setTitleText(titleRes);
        if (selection != null) {
            builder.setSelection(selection);
        }
        MaterialDatePicker<Long> picker = builder.build();
        picker.addOnPositiveButtonClickListener(onPick::accept);
        picker.show(getSupportFragmentManager(), "contrib-date-" + titleRes);
    }

    /**
     * 提交检索。
     *
     * <p>服务端接口<b>没有关键词参数</b>，因此只能（也只能）在客户端完成匹配：
     * 先把该分类 / 状态下的贡献逐页全量扫一遍，再在扫描结果上做本地过滤。
     * 这正是「关键词搜索看起来完全无效」的根因所在 —— 旧实现只过滤当前页的 20 条，
     * 绝大多数关键词自然一条也匹配不到。
     *
     * <p>条件被清空（或解析为空）时退出检索模式，回到服务端分页。
     */
    private void applySearch() {
        // 只读取当前可见布局的输入，避免隐藏控件里的旧值覆盖用户刚输入的内容
        EditText active = searchCompactMode ? etSearchKeywordCompact : etSearchKeyword;
        if (active != null) {
            Editable text = active.getText();
            searchKeyword = text == null ? "" : text.toString().trim();
        }
        hideKeyboard();
        // 数据源（分类 / 状态 / 凭据）没变时复用上次的全量扫描，改关键词只做本地过滤，
        // 否则每敲一次搜索都要把几千条重新翻一遍，体感就是「搜索很慢」
        if (scanCache != null && !scanCache.isEmpty()) {
            cancelInflight();
            final int gen = ++generation;
            final List<Contribution> matches = filterContributions(scanCache);
            Log.d(TAG, "检索复用扫描缓存 共=" + scanCache.size() + " 命中=" + matches.size());
            renderSearchResult(gen, matches);
            return;
        }
        reload();
    }

    private void resetSearch() {
        searchKeyword = "";
        searchDateFrom = 0;
        searchDateTo = 0;
        if (etSearchKeyword != null) {
            etSearchKeyword.setText("");
        }
        if (etSearchKeywordCompact != null) {
            etSearchKeywordCompact.setText("");
        }
        updateSearchDateLabel();
        hideKeyboard();
        reload();
    }

    /** 当前是否存在生效的搜索条件 */
    private boolean isSearchActive() {
        return !searchKeyword.isEmpty() || (searchDateFrom > 0 && searchDateTo > 0);
    }

    /** 按关键词（名称 / 歌手，忽略大小写的模糊匹配）与提交日期范围过滤条目 */
    private List<Contribution> filterContributions(List<Contribution> source) {
        List<Contribution> out = new ArrayList<>();
        if (source == null || source.isEmpty()) {
            return out;
        }
        String keyword = searchKeyword.toLowerCase(Locale.ROOT);
        boolean byKeyword = !keyword.isEmpty();
        boolean byDate = searchDateFrom > 0 && searchDateTo > 0;
        if (!byKeyword && !byDate) {
            out.addAll(source);
            return out;
        }
        for (Contribution item : source) {
            if (item == null) {
                continue;
            }
            if (byKeyword) {
                String name = item.displayName().toLowerCase(Locale.ROOT);
                String artist = item.displayArtist().toLowerCase(Locale.ROOT);
                if (!name.contains(keyword) && !artist.contains(keyword)) {
                    continue;
                }
            }
            if (byDate && (item.createTime <= 0
                    || item.createTime < searchDateFrom || item.createTime > searchDateTo)) {
                continue;
            }
            out.add(item);
        }
        return out;
    }

    /**
     * 把当前应当展示的条目提交给列表。
     *
     * <p>两种模式：
     * <ul>
     *   <li><b>检索模式</b>（{@link #searching}）：数据源是命中集
     *       {@link #searchMatches}，按展示分页就地切片 —— 总页数由命中集规模决定，
     *       与服务端全量页数彻底解耦；</li>
     *   <li><b>普通模式</b>：数据源是服务端当前页的原始条目，仅做条件兜底过滤。</li>
     * </ul>
     */
    private void submitFiltered() {
        if (adapter == null) {
            return;
        }
        List<Contribution> filtered;
        if (searching) {
            filtered = pageSlice(searchMatches, currentPage);
            updateSearchResultLabel(searchMatches.size());
        } else {
            filtered = filterContributions(lastPageItems);
            if (isSearchActive()) {
                updateSearchResultLabel(filtered.size());
            } else if (tvSearchResult != null) {
                tvSearchResult.setVisibility(View.GONE);
            }
        }
        // 未读审核结果置顶；同组内按发布时间倒序（与服务端默认顺序一致）
        final Set<String> unreadKeys = AuditInbox.unreadKeys(this);
        filtered.sort((a, b) -> {
            boolean unreadA = a != null && unreadKeys.contains(a.stableKey());
            boolean unreadB = b != null && unreadKeys.contains(b.stableKey());
            if (unreadA != unreadB) {
                return unreadA ? -1 : 1;
            }
            long timeA = a == null ? 0L : a.createTime;
            long timeB = b == null ? 0L : b.createTime;
            return Long.compare(timeB, timeA);
        });
        // 封面可用性按数据直接判定：歌词 / 翻译等类型本身没有封面 URL，
        // 不能再依赖异步加载回调计数——上一页迟到的回调会把本页误判成「全部失败」，
        // 表现为切换标签后封面整体消失、只有手动刷新才恢复。
        boolean hasCover = false;
        for (Contribution item : filtered) {
            if (item != null && CoverLoader.canLoad(item.coverUrl)) {
                hasCover = true;
                break;
            }
        }
        adapter.setCoversUnavailable(!hasCover);
        coversSettingSnapshot = WikiPrefs.showContributionCovers(this);
        adapter.setShowCovers(coversSettingSnapshot);
        // 预热必须先于提交：submitList 的 diff 在后台线程算完后立刻回主线程重绑，
        // 预热晚一步就会让首帧只能先画占位图，形成「封面慢半拍 / 闪一下」。
        preloadCovers(filtered);
        adapter.submitList(new ArrayList<>(filtered));
        resolveMissingCovers(filtered);
    }

    /**
     * 补齐本页缺失的封面。
     *
     * <p>歌词 / 翻译条目通常没有封面字段，分类查询也可能与「全部」返回不同结构，
     * 导致同一张卡片出现「全部有封面、分类页没有」。统一按 bizId 补成所属歌曲的专辑封面
     * （专辑取专辑封面、艺人取头像），补齐后重新绑定当前列表。
     */
    private void resolveMissingCovers(final List<Contribution> items) {
        // 用户关闭「显示贡献卡片封面」时不做任何补齐请求
        if (!coversSettingSnapshot || items == null || items.isEmpty()) {
            return;
        }
        final int seq = ++coverResolveSeq;
        CoverResolver.get().resolve(items, filled -> {
            if (seq != coverResolveSeq || isFinishing() || isDestroyed()) {
                return;
            }
            if (filled <= 0) {
                return;
            }
            boolean hasCover = false;
            for (Contribution item : items) {
                if (item != null && CoverLoader.canLoad(item.coverUrl)) {
                    hasCover = true;
                    break;
                }
            }
            adapter.setCoversUnavailable(!hasCover);
            preloadCovers(items);
            adapter.notifyDataSetChanged();
        });
    }

    /** 从命中集中裁出指定页（页码从 1 开始），越界返回空列表 */
    private static List<Contribution> pageSlice(List<Contribution> source, int page) {
        if (source == null || source.isEmpty()) {
            return Collections.emptyList();
        }
        int from = (Math.max(1, page) - 1) * NetEaseWikiClient.PAGE_SIZE;
        if (from >= source.size()) {
            return Collections.emptyList();
        }
        int to = Math.min(source.size(), from + NetEaseWikiClient.PAGE_SIZE);
        return new ArrayList<>(source.subList(from, to));
    }

    private void updateSearchResultLabel(int count) {
        if (tvSearchResult == null) {
            return;
        }
        tvSearchResult.setVisibility(View.VISIBLE);
        tvSearchResult.setText(getString(R.string.contrib_search_result, count));
    }

    /** 全量扫描期间的进度提示（复用在搜索结果行上） */
    private void showSearchProgress(int scanned) {
        if (tvSearchResult == null) {
            return;
        }
        tvSearchResult.setVisibility(View.VISIBLE);
        tvSearchResult.setText(scanned <= 0
                ? getString(R.string.contrib_search_scanning)
                : getString(R.string.contrib_search_progress, scanned));
    }

    // ------------------------------------------------------------------
    // 检索：客户端全量扫描 + 命中集本地分页
    // ------------------------------------------------------------------

    /** 扫描进度回调（后台线程），参数为累计扫描到的条目数 */
    private interface ScanProgress {
        void onScanned(int count);
    }

    /**
     * 执行一次检索：全量扫描 → 本地过滤 → 命中集分页渲染。
     *
     * <p>扫描结果缓存在 {@link #scanCache}，同一套分类 / 状态 / 凭据下改关键词
     * 或改日期范围无需重新翻页。
     */
    private void startSearch() {
        if (!SessionManager.isLoggedIn(this)) {
            cancelInflight();
            generation++;
            currentPage = 1;
            totalPages = 1;
            cookieSnapshot = "";
            clearListState();
            refreshAccountCard();
            showError(getString(R.string.contrib_error_not_logged_in), true);
            return;
        }

        cancelInflight();
        final int gen = ++generation;
        final Http.CancelToken token = new Http.CancelToken();
        inflight = token;
        cookieSnapshot = SessionManager.cookie(this);
        if (pendingScrollY < 0 && contribScroll != null) {
            pendingScrollY = contribScroll.getScrollY();
        }
        refreshAccountCard();
        showSearchProgress(0);
        showLoading();

        new Thread(() -> {
            try {
                List<Contribution> all = scanCache;
                if (all == null) {
                    all = scanAllPages(token, scanned -> runOnUiThread(() -> {
                        if (gen == generation && !isFinishing() && !isDestroyed()) {
                            showSearchProgress(scanned);
                        }
                    }));
                    if (gen != generation) {
                        Log.d(TAG, "检索扫描结果已被丢弃 gen=" + gen);
                        return;
                    }
                    scanCache = all;
                }
                final List<Contribution> matches = filterContributions(all);
                runOnUiThread(() -> renderSearchResult(gen, matches));
            } catch (final WikiException e) {
                if (e.getKind() == WikiException.Kind.CANCELLED) {
                    Log.d(TAG, "检索已取消 gen=" + gen);
                    return;
                }
                runOnUiThread(() -> handleFailure(gen, e));
            } catch (final Throwable e) {
                Log.e(TAG, "检索出现未预期异常 gen=" + gen, e);
                runOnUiThread(() -> handleFailure(gen, null));
            }
        }, "wiki-contrib-search").start();
    }

    /**
     * 逐页扫描当前分类 / 状态下的全部贡献。
     *
     * <p>扫描页大小（{@link #SEARCH_SCAN_PAGE_SIZE}）大于展示分页，以减少往返次数；
     * 按 {@link Contribution#stableKey()} 去重，避免「全部」聚合页的重复条目；
     * 页数受 {@link #SEARCH_SCAN_MAX_PAGES} 约束，超大账号也不会无限翻页。
     */
    private List<Contribution> scanAllPages(Http.CancelToken token, @Nullable ScanProgress progress)
            throws WikiException {
        List<Contribution> all = NetEaseWikiClient.scanAll(this, currentType, currentStatus,
                SEARCH_SCAN_PAGE_SIZE, SEARCH_SCAN_MAX_PAGES, token,
                count -> {
                    if (progress != null) {
                        progress.onScanned(count);
                    }
                });
        Log.d(TAG, "检索扫描完成 type=" + currentType + " status=" + currentStatus
                + " 共扫描=" + all.size());
        return all;
    }

    /** 命中集就绪：写入分页状态并渲染第 1 页 */
    private void renderSearchResult(int gen, List<Contribution> matches) {
        if (gen != generation || isFinishing() || isDestroyed()) {
            return;
        }
        inflight = null;
        searching = true;
        searchMatches = matches;
        currentPage = 1;
        // 总页数只由命中集规模决定，不再沿用服务端全量页数
        totalPages = Math.max(1,
                (matches.size() + NetEaseWikiClient.PAGE_SIZE - 1) / NetEaseWikiClient.PAGE_SIZE);
        updatePager(matches.size());
        submitFiltered();
        if (matches.isEmpty()) {
            showEmpty();
        } else {
            showContent();
            restoreContribScroll();
        }
    }

    /** 检索模式下的翻页：命中集已在内存，纯本地切片，不再请求服务端 */
    private void showSearchPage(int page) {
        int target = Math.max(1, Math.min(totalPages, page));
        if (target == currentPage) {
            return;
        }
        pageNavPending = false;
        currentPage = target;
        updatePager(searchMatches.size());
        // 本地换页是同步的：先淡出旧页，再提交新页数据并淡入，避免标题与列表瞬间跳变
        MotionManager.pageSwap(this, recyclerView, this::submitFiltered);
        showContent();
    }

    /**
     * 预热本页封面：列表渲染完立即把封面拉进磁盘 + 内存缓存，
     * 滚动到该条目时直接命中缓存，从而消除滚动过程中的空白与补图延迟。
     */
    private void preloadCovers(List<Contribution> items) {
        if (items == null || items.isEmpty() || adapter == null || !adapter.isShowCovers()) {
            return;
        }
        int size = getResources().getDimensionPixelSize(R.dimen.list_cover_size);
        List<String> urls = new ArrayList<>(items.size());
        for (Contribution item : items) {
            if (item != null && CoverLoader.canLoad(item.coverUrl)) {
                urls.add(item.coverUrl);
            }
        }
        CoverLoader.get().preload(urls, size);
    }

    private void updateSearchDateLabel() {
        boolean hasRange = searchDateFrom > 0 && searchDateTo > 0;
        if (tvSearchDate != null) {
            if (hasRange) {
                tvSearchDate.setText(getString(R.string.contrib_search_date_range,
                        formatDay(searchDateFrom), formatDay(searchDateTo)));
            } else {
                tvSearchDate.setText(R.string.contrib_search_date_none);
            }
        }
        // 单行布局没有日期文案位，用图标着色 + 无障碍描述表达「是否已设置范围」
        if (btnSearchDateCompact instanceof ImageView) {
            int color = MaterialColors.getColor(btnSearchDateCompact, hasRange
                    ? androidx.appcompat.R.attr.colorPrimary
                    : com.google.android.material.R.attr.colorOnSurfaceVariant);
            ((ImageView) btnSearchDateCompact).setImageTintList(
                    ColorStateList.valueOf(color));
            btnSearchDateCompact.setContentDescription(hasRange
                    ? getString(R.string.contrib_search_date_range,
                            formatDay(searchDateFrom), formatDay(searchDateTo))
                    : getString(R.string.contrib_search_date_title));
        }
    }

    private String formatDay(long millis) {
        return new SimpleDateFormat("yyyy-MM-dd", Locale.getDefault()).format(new Date(millis));
    }

    /**
     * 选择器返回值的时区换算：其入参 / 返回值都是「所选日期在 UTC 的零点」。
     * 换算到本地再参与比较，才能正确匹配服务端返回的本地时间戳。
     */
    private static long localDayStart(long utcMillis) {
        return utcMillis - TimeZone.getDefault().getOffset(utcMillis);
    }

    private static long localDayEnd(long utcMillis) {
        return localDayStart(utcMillis) + 24L * 60L * 60L * 1000L - 1L;
    }

    private static long localDayStartUtc(long localMillis) {
        return localMillis + TimeZone.getDefault().getOffset(localMillis);
    }

    private void hideKeyboard() {
        View focus = getCurrentFocus();
        if (focus == null) {
            focus = etSearchKeyword;
        }
        if (focus == null) {
            return;
        }
        InputMethodManager imm =
                (InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE);
        if (imm != null) {
            imm.hideSoftInputFromWindow(focus.getWindowToken(), 0);
        }
        focus.clearFocus();
    }

    /** 接口通道单选项：与原 APK {@code Lt1/d} 一致，切换后立即按新通道重新拉取 */
    private void buildTransportOptions() {
        groupTransport.removeAllViews();
        TransportMode selected = WikiPrefs.transportMode(this);
        for (TransportMode mode : TransportMode.values()) {
            MaterialRadioButton button = new MaterialRadioButton(this);
            button.setId(View.generateViewId());
            button.setText(mode.labelRes());
            button.setTag(mode);
            button.setChecked(mode == selected);
            groupTransport.addView(button);
        }
        // 先完成勾选再挂监听，避免初始化阶段触发一次多余请求
        groupTransport.setOnCheckedChangeListener((group, checkedId) -> {
            View checked = group.findViewById(checkedId);
            Object tag = checked == null ? null : checked.getTag();
            if (!(tag instanceof TransportMode)) {
                return;
            }
            TransportMode mode = (TransportMode) tag;
            if (mode == WikiPrefs.transportMode(this)) {
                return;
            }
            HapticsManager.toggle(groupTransport);
            WikiPrefs.setTransportMode(this, mode);
            reload();
        });
    }

    /** 分类 Tab：与 {@link NetEaseWikiClient#TYPE_LABELS} 一一对应 */
    private void buildTypeTabs() {
        tabLayout.removeAllTabs();
        for (String label : NetEaseWikiClient.TYPE_LABELS) {
            tabLayout.addTab(tabLayout.newTab().setText(label));
        }
        tabLayout.addOnTabSelectedListener(new TabLayout.OnTabSelectedListener() {
            @Override
            public void onTabSelected(TabLayout.Tab tab) {
                int position = tab.getPosition();
                if (position < 0 || position >= NetEaseWikiClient.TYPE_VALUES.length) {
                    return;
                }
                HapticsManager.toggle(tabLayout);
                currentType = NetEaseWikiClient.TYPE_VALUES[position];
                // 长按跳转时由 applyFocus 自己加载目标页，这里不要再多打一次第 1 页
                if (suppressReload) {
                    return;
                }
                // 不再对整页做 alpha 淡入：整块内容半透明再恢复会被感知为「整页闪一下」。
                // 数据到达后由 DiffUtil 做差异更新，并保留当前滚动位置不强制跳回顶部（与 COUI 一致）。
                reloadPreservingScroll();
            }

            @Override
            public void onTabUnselected(TabLayout.Tab tab) {
            }

            @Override
            public void onTabReselected(TabLayout.Tab tab) {
                // 重复点击当前分类视为手动刷新
                HapticsManager.toggle(tabLayout);
                reloadPreservingScroll();
            }
        });
    }

    /** 审核状态筛选：与 {@link NetEaseWikiClient#STATUS_LABELS} 一一对应 */
    private void buildStatusChips() {
        chipStatus.removeAllViews();
        for (int i = 0; i < NetEaseWikiClient.STATUS_LABELS.length; i++) {
            // 使用主题默认 chipStyle，可勾选状态由 ChipGroup 的 singleSelection 保证
            Chip chip = new Chip(this);
            chip.setId(View.generateViewId());
            chip.setText(NetEaseWikiClient.STATUS_LABELS[i]);
            chip.setCheckable(true);
            chip.setClickable(true);
            chip.setTag(NetEaseWikiClient.STATUS_VALUES[i]);
            chipStatus.addView(chip);
        }
        // 先选中默认项再挂监听，避免初始化阶段触发一次多余请求
        if (chipStatus.getChildCount() > 0) {
            ((Chip) chipStatus.getChildAt(0)).setChecked(true);
        }
        chipStatus.setOnCheckedStateChangeListener((group, checkedIds) -> {
            if (checkedIds.isEmpty()) {
                return;
            }
            View checked = group.findViewById(checkedIds.get(0));
            Object tag = checked == null ? null : checked.getTag();
            currentStatus = tag instanceof Integer ? (Integer) tag : null;
            HapticsManager.toggle(chipStatus);
            if (suppressReload) {
                return;
            }
            reloadPreservingScroll();
        });
    }

    /** 选中对应 tab（若未选中，其选中回调会自动触发加载） */
    private void selectTabForType(int type) {
        for (int i = 0; i < NetEaseWikiClient.TYPE_VALUES.length; i++) {
            if (NetEaseWikiClient.TYPE_VALUES[i] == type) {
                TabLayout.Tab tab = tabLayout.getTabAt(i);
                if (tab != null && !tab.isSelected()) {
                    tab.select();
                }
                return;
            }
        }
    }

    /**
     * 贡献卡片跳转（需求 2：URL 标准化）。
     *
     * 跳转目标必须由<b>条目自身</b>的真实类型决定，而不是当前「分类」标签：
     * 「全部」标签页混排了歌曲 / 专辑 / 艺人 / 歌词 / 翻译，若沿用 {@code currentType}
     * （「全部」= 0，走 default 分支）就会把所有链接都拼成 {@code /song?id=}，
     * 这正是「全部页所有链接都是 song」的根因。
     *
     * <p>{@link Contribution#routeType()} 优先取条目 {@code type}，歌词 / 翻译（{@code type=0}）
     * 回落到来源查询类型，从而与其它标签页生成完全一致的链接。
     */
    private void onContributionClick(Contribution item) {
        if (item == null) {
            return;
        }
        // 用户已查看该条审核结果：清除「新」标记与对应未读消息
        AuditInbox.markRead(this, item.stableKey());
        refreshUnreadState();
        // 立即按发布时间归位，避免已读卡片仍停在顶部
        if (destination == DEST_CONTRIBUTIONS && currentStateTag == STATE_CONTENT
                && lastPageItems != null) {
            submitFiltered();
        }
        long id = WikiIdParser.parse(item.targetId);
        String url = WikiLinks.urlFor(item);
        if (url != null) {
            WikiLinks.open(this, url);
        } else {
            Feedback.show(findViewById(R.id.bottom_overlay), item.displayName());
        }
    }

    /**
     * 卡片手势命中：先按「已查看」处理审核结果，再执行用户为该手势配置的动作。
     *
     * <p>动作解析在适配器里按 {@link WikiPrefs#cardAction} 实时完成，因此设置页改完
     * 立即生效，无需重建列表。
     */
    private void onContributionGesture(Contribution item, ContributionGesture gesture,
                                       ContributionAction action) {
        if (item == null || action == null || action == ContributionAction.NONE) {
            return;
        }
        AuditInbox.markRead(this, item.stableKey());
        refreshUnreadState();
        if (destination == DEST_CONTRIBUTIONS && currentStateTag == STATE_CONTENT
                && lastPageItems != null) {
            submitFiltered();
        }
        ContributionActions.perform(this, findViewById(R.id.bottom_overlay), item, action);
    }

    // ------------------------------------------------------------------
    // 封面显示控制（需求 4）
    // ------------------------------------------------------------------

    // ------------------------------------------------------------------
    // 账号卡片
    // ------------------------------------------------------------------

    private void onAccountAction() {
        if (SessionManager.isLoggedIn(this)) {
            new MaterialAlertDialogBuilder(this)
                    .setTitle(R.string.login_logout_title)
                    .setMessage(R.string.login_logout_msg)
                    .setNegativeButton(R.string.back, null)
                    .setPositiveButton(R.string.login_logout, (dialog, which) -> {
                        // 主动退出：清掉账号维度的审核数据，避免跨账号残留
                        SessionManager.clearAccountData(this);
                        SessionManager.clear(this);
                        statsGeneration++;
                        AuditPollingService.stop(this);
                        cookieSnapshot = "";
                        Feedback.show(findViewById(R.id.bottom_overlay),
                                R.string.login_logout_done);
                        reload();
                    })
                    .show();
        } else {
            loginLauncher.launch(new Intent(this, LoginActivity.class));
        }
    }

    private void refreshAccountCard() {
        boolean loggedIn = SessionManager.isLoggedIn(this);

        String name = SessionManager.displayName(this);
        if (name.isEmpty()) {
            name = getString(loggedIn
                    ? R.string.login_account_unknown : R.string.login_not_logged_in);
        }
        tvAccountName.setText(name);

        long userId = SessionManager.userId(this);
        tvAccountUid.setText(userId > 0
                ? getString(R.string.contrib_uid, String.valueOf(userId))
                : getString(R.string.contrib_uid_none));

        btnAccountAction.setText(loggedIn ? R.string.login_logout : R.string.login_cookie_submit);

        String avatar = SessionManager.avatarUrl(this);
        int size = getResources().getDimensionPixelSize(R.dimen.avatar_size);
        ivAvatar.setImageResource(R.drawable.ic_account_muted);
        if (loggedIn && CoverLoader.canLoad(avatar)) {
            CoverLoader.get().load(ivAvatar, avatar, size);
        } else {
            ivAvatar.setTag(null);
        }

        if (!loggedIn) {
            statsGeneration++;
            cancelStatsCounter();
            statsUgcShown = -1;
            statsShellShown = -1;
            tvAccountStats.setVisibility(View.GONE);
            return;
        }
        tvAccountStats.setVisibility(View.VISIBLE);
        tvAccountStats.setText(R.string.contrib_stats_loading);
        loadStatsAsync();
    }

    /** 统计数字的计数器动效：从当前展示值滚到新值，读数过程符合 Expressive 的节奏。 */
    private void animateStats(int ugc, int shell) {
        int fromUgc = statsUgcShown < 0 ? 0 : statsUgcShown;
        int fromShell = statsShellShown < 0 ? 0 : statsShellShown;
        statsUgcShown = ugc;
        statsShellShown = shell;
        cancelStatsCounter();
        if (fromUgc == ugc && fromShell == shell) {
            tvAccountStats.setText(getString(R.string.contrib_stats, ugc, shell));
            return;
        }
        statsCounter = MotionManager.counter(this, fraction -> {
            int currentUgc = Math.round(fromUgc + (ugc - fromUgc) * fraction);
            int currentShell = Math.round(fromShell + (shell - fromShell) * fraction);
            tvAccountStats.setText(getString(R.string.contrib_stats, currentUgc, currentShell));
        });
    }

    private void cancelStatsCounter() {
        if (statsCounter != null) {
            statsCounter.cancel();
            statsCounter = null;
        }
    }

    /** 统计接口失败不影响列表展示，届时直接隐藏该行。 */
    private void loadStatsAsync() {
        final int gen = ++statsGeneration;
        new Thread(() -> {
            try {
                final NetEaseWikiClient.Stats stats =
                        NetEaseWikiClient.fetchStats(MainActivity.this, null);
                runOnUiThread(() -> {
                    if (gen != statsGeneration || isFinishing() || isDestroyed()) {
                        return;
                    }
                    tvAccountStats.setVisibility(View.VISIBLE);
                    animateStats(stats.ugcCount, stats.cloudShell);
                });
            } catch (final Exception e) {
                Log.w(TAG, "统计接口失败，隐藏统计行 gen=" + gen
                        + (e instanceof WikiException
                        ? " kind=" + ((WikiException) e).getKind() : ""), e);
                runOnUiThread(() -> {
                    if (gen != statsGeneration || isFinishing() || isDestroyed()) {
                        return;
                    }
                    tvAccountStats.setVisibility(View.GONE);
                });
            }
        }, "wiki-contrib-stats").start();
    }

    // ------------------------------------------------------------------
    // 列表加载（页码分页 + 代际校验 + 在途取消）
    // ------------------------------------------------------------------

    /**
     * 数据源变化后重新加载（分类 / 状态 / 通道 / 凭据变化，以及检索条件提交）。
     *
     * <p>数据源一变，之前的检索扫描缓存即失效；若当前检索条件仍然生效，
     * 直接按新数据源重跑一次检索，避免「条件还在、结果却退回未过滤的全量页」。
     */
    private void reload() {
        reload(true);
    }

    /** 切换分类 / 审核状态时保持当前滚动位置，不强制拉回顶部（与 COUI 同步）。 */
    private void reloadPreservingScroll() {
        reload(false);
    }

    private void reload(boolean resetScroll) {
        scanCache = null;
        pageCache.clear();
        searchMatches = Collections.emptyList();
        if (resetScroll) {
            contribScrollMemory = -1;
            if (contribScroll != null) {
                contribScroll.scrollTo(0, 0);
            }
            resetScrollChrome();
        }
        if (isSearchActive()) {
            startSearch();
        } else {
            searching = false;
            loadPage(1);
        }
    }

    /**
     * 用户主动翻页的唯一入口（上一页 / 下一页 / 首末页 / 页码面板）。
     *
     * <p>只有这条路径会触发「列表淡出 → 换页 → 淡入」的过渡；
     * 切分类 / 切状态属于数据源变化，不播放翻页过渡，避免整页闪动。
     */
    private void navigateToPage(int page) {
        int target = Math.max(1, Math.min(totalPages, page));
        if (target == currentPage) {
            return;
        }
        pageNavPending = true;
        // 换页即换掉整页内容：主动取消并清空任何残留定位/旧高度恢复，防止定位后翻页被拉回固定高度
        focusGeneration++;
        pendingFocusKey = null;
        pendingScrollY = -1;
        contribScrollMemory = -1;
        if (contribScroll != null) {
            contribScroll.scrollTo(0, 0);
        }
        resetScrollChrome();
        loadPage(target);
    }

    /** 加载指定页（页码从 1 开始），整页替换列表内容 */
    private void loadPage(int page) {
        // 检索模式：命中集已完整在内存，翻页只做本地切片，不需要也不应该再请求服务端
        if (searching) {
            showSearchPage(page);
            return;
        }
        if (!SessionManager.isLoggedIn(this)) {
            cancelInflight();
            generation++;
            statsGeneration++;
            pageNavPending = false;
            cookieSnapshot = "";
            currentPage = 1;
            totalPages = 1;
            clearListState();
            refreshAccountCard();
            showError(getString(R.string.contrib_error_not_logged_in), true);
            return;
        }

        cancelInflight();
        final int gen = ++generation;
        final Http.CancelToken token = new Http.CancelToken();
        inflight = token;
        cookieSnapshot = SessionManager.cookie(this);
        final int targetPage = Math.max(1, page);
        // 滚动状态持久化：加载前记录当前位置；加载期间保留旧列表，不做清空/隐藏，
        // 避免滚动容器内容高度骤降导致系统把 scrollY 强制钳回 0（需求 2 的根因）。
        if (pendingScrollY < 0 && contribScroll != null) {
            pendingScrollY = contribScroll.getScrollY();
        }
        refreshAccountCard();
        // 仅「用户主动翻页」播放压暗过渡：切分类 / 切状态 / 下拉刷新保持稳定，避免整页闪动
        boolean paginating = pageNavPending && currentStateTag == STATE_CONTENT;
        pageNavPending = false;
        if (paginating) {
            listDimmed = true;
            MotionManager.dimList(this, recyclerView);
        }
        showLoading();
        fetch(gen, token, (targetPage - 1) * NetEaseWikiClient.PAGE_SIZE, targetPage);
    }

    private void fetch(final int gen, final Http.CancelToken token, final int offset,
                       final int page) {
        // 同一分类 / 状态下的页命中缓存时直接呈现：来回翻页不再等一次网络往返
        final String cacheKey = currentType + "/" + currentStatus + "/" + page;
        final NetEaseWikiClient.Page cached = pageCache.get(cacheKey);
        if (cached != null) {
            Log.d(TAG, "fetch 命中页缓存 page=" + page);
            renderFetchedPage(gen, page, cached);
            return;
        }
        Log.d(TAG, "fetch 开始 gen=" + gen + " page=" + page + " offset=" + offset
                + " type=" + currentType + " status=" + currentStatus);
        new Thread(() -> {
            try {
                // 「全部」标签页需要客户端聚合：服务端「全部」结果不含歌词 / 翻译，
                // 否则这两类内容永远不会出现在「全部」页（需求 1 的根因）。
                final NetEaseWikiClient.Page result =
                        currentType == NetEaseWikiClient.TYPE_ALL
                                ? NetEaseWikiClient.fetchAllTypesPage(MainActivity.this, currentStatus,
                                offset, NetEaseWikiClient.PAGE_SIZE, token)
                                : NetEaseWikiClient.fetchPage(MainActivity.this, currentType,
                                currentStatus, offset, NetEaseWikiClient.PAGE_SIZE, token);
                runOnUiThread(() -> {
                    pageCache.put(cacheKey, result);
                    renderFetchedPage(gen, page, result);
                });
            } catch (final WikiException e) {
                if (e.getKind() == WikiException.Kind.CANCELLED) {
                    Log.d(TAG, "fetch 已取消 gen=" + gen);
                    return;
                }
                Log.e(TAG, "fetch 失败 gen=" + gen + " kind=" + e.getKind()
                        + " httpCode=" + e.getHttpCode() + " msg=" + e.getMessage(), e);
                runOnUiThread(() -> handleFailure(gen, e));
            } catch (final Throwable e) {
                // 兜底捕获 Throwable（含 Error），保证查询过程绝不崩溃
                Log.e(TAG, "fetch 出现未预期异常 gen=" + gen, e);
                runOnUiThread(() -> handleFailure(gen, null));
            }
        }, "wiki-contributions").start();
    }

    /** 渲染一页服务端数据（网络返回与页缓存共用同一条路径）。 */
    private void renderFetchedPage(int gen, int page, NetEaseWikiClient.Page result) {
        try {
            if (gen != generation || isFinishing() || isDestroyed()) {
                Log.d(TAG, "fetch 结果已被丢弃（过期代际或页面销毁）gen=" + gen);
                return;
            }
            inflight = null;
            currentPage = page;
            lastContribLoadAt = System.currentTimeMillis();
            // 聚合页的总页数不能由求和后的 total 推算，优先采用数据层给出的值
            totalPages = result.pageCount > 0
                    ? result.pageCount
                    : Math.max(1, (result.total + NetEaseWikiClient.PAGE_SIZE - 1)
                    / NetEaseWikiClient.PAGE_SIZE);
            final ArrayList<Contribution> items = new ArrayList<>(result.items);
            Log.d(TAG, "fetch 渲染 page=" + page + " 本页=" + items.size()
                    + " 总数=" + result.total + " 总页数=" + totalPages);
            // 记录本页原始条目：搜索条件变化时在此基础上重新过滤，无需重新请求（需求 5）
            lastPageItems = items;
            // 审核结果聚合：状态变化的已出结果条目写入未读收件箱
            AuditInbox.observe(MainActivity.this, items);
            // 顺带补充审核私信归档（限频）：歌词 / 翻译纠错只出现在私信里
            RejectArchive.syncIfNeeded(MainActivity.this);
            refreshUnreadState();
            updatePager(result.total);

            if (items.isEmpty()) {
                showEmpty();
            } else {
                // 先按当前搜索条件过滤并提交，再切到内容态
                submitFiltered();
                showContent();
                restoreContribScroll();
                resolvePendingFocusCard();
            }
        } catch (Exception e) {
            // 渲染阶段的任何异常都不得导致闪退
            Log.e(TAG, "fetch 渲染阶段异常，已降级为错误态", e);
            showError(messageFor(null), false);
        }
    }

    private void updatePager(int total) {
        // 单行完整展示：页码与总数合并为「1/100 · 3000条」，配合 autoSize 在窄屏自动降字号，
        // 避免旧版两行文案在 320dp 屏上被挤压或截断。
        String info = getString(R.string.contrib_page_info_full, currentPage, totalPages, total);
        boolean pageChanged = !info.contentEquals(tvPageInfo.getText());
        tvPageInfo.setText(info);
        tvPageInfo.setContentDescription(
                getString(R.string.contrib_page_info, currentPage, totalPages, total));
        if (pageChanged) {
            animatePagerUpdate();
        }
        // 首页 / 末页按钮与上一页 / 下一页共用同一套可用性判断（需求 4）
        setFiltersEnabled(currentStateTag != STATE_LOADING);
    }

    /** 页码变化的就位动效：COUI 使用物理弹簧果冻微弹 + 淡入，原版保持上浮淡入。 */
    private void animatePagerUpdate() {
        if (!MotionManager.animationsEnabled(this)) {
            return;
        }
        tvPageInfo.animate().cancel();
        if (CouiMotionHelper.enabled(this)) {
            tvPageInfo.setAlpha(0.45f);
            tvPageInfo.setTranslationY(px(4));
            tvPageInfo.setScaleX(0.92f);
            tvPageInfo.setScaleY(0.92f);
            android.animation.ObjectAnimator alphaAnim =
                    android.animation.ObjectAnimator.ofFloat(tvPageInfo, View.ALPHA, 0.45f, 1f);
            alphaAnim.setDuration(MotionManager.duration(this, 160));
            alphaAnim.setInterpolator(MotionManager.standard(this));
            alphaAnim.start();
            CouiMotionHelper.springToFluid(tvPageInfo, 1f, 1f, 0f, 0f,
                    CouiMotionHelper.STIFFNESS_FLUID_RELEASE,
                    CouiMotionHelper.DAMPING_FLUID_RELEASE);
            return;
        }
        tvPageInfo.setAlpha(0.35f);
        tvPageInfo.setTranslationY(px(4));
        tvPageInfo.animate()
                .alpha(1f)
                .translationY(0f)
                .setDuration(MotionManager.controlDuration(this))
                .setInterpolator(MotionManager.emphasized(this))
                .start();
    }

    /**
     * 滚动状态恢复（需求 2）：把滚动位置还原到本次加载开始前的值。
     *
     * <p>先立即校正一次，再用 {@code postOnAnimation} 在本次布局完成后的下一帧再校正一次，
     * 以抵消列表内容高度变化（RecyclerView 换页后重新测量）带来的位置偏移。
     * 越界时 {@code scrollTo} 会自行钳制到合法范围，无需额外判断。
     */
    private void restoreContribScroll() {
        final int y = pendingScrollY;
        pendingScrollY = -1;
        if (contribScroll == null || y <= 0) {
            return;
        }
        contribScroll.scrollTo(0, y);
        syncScrollChromeAfterRestore(y);
        contribScroll.postOnAnimation(() -> {
            if (contribScroll != null && !isFinishing() && !isDestroyed()) {
                contribScroll.scrollTo(0, y);
                syncScrollChromeAfterRestore(y);
            }
        });
    }

    /** 恢复滚动位置后重新套用吸顶与显隐，避免列表回到原位置却停在「未吸顶」状态。 */
    private void syncScrollChromeAfterRestore(int scrollY) {
        if (scrollChrome == null) {
            return;
        }
        scrollChrome.skipTo(scrollY);
        lastContribScrollY = Math.max(0, scrollY);
        boolean pinned = contribTabsPinned(lastContribScrollY);
        applyStickyTabs(lastContribScrollY, pinned);
        // 恢复位置属于复位场景：筛选界面直接回到展开态，不做动画
        if (chipsAnimator != null) {
            chipsAnimator.cancel();
            chipsAnimator = null;
        }
        chipsProgress = 0f;
        chipsTarget = 0f;
        applyChipsOffset(lastContribScrollY, pinned, 0f);
    }

    private void handleFailure(int gen, @Nullable WikiException error) {
        if (gen != generation || isFinishing() || isDestroyed()) {
            Log.d(TAG, "失败结果已被丢弃（过期代际或页面销毁）gen=" + gen);
            return;
        }
        inflight = null;

        if (error == null) {
            Log.e(TAG, "handleFailure：收到空的异常对象（存在未归类异常），展示网络错误提示");
        } else {
            Log.e(TAG, "handleFailure kind=" + error.getKind() + " httpCode=" + error.getHttpCode()
                    + " msg=" + error.getMessage(), error);
        }

        boolean credentialIssue = error != null
                && error.getKind() == WikiException.Kind.NO_CREDENTIAL;

        if (credentialIssue) {
            // 服务端判定登录态失效：清空本地凭据，引导重新登录，避免反复失败
            SessionManager.clear(this);
            statsGeneration++;
            cookieSnapshot = "";
            currentPage = 1;
            totalPages = 1;
            AuditPollingService.stop(this);
            clearListState();
            refreshAccountCard();
            showError(getString(R.string.contrib_error_not_logged_in), true);
            return;
        }

        clearListState();
        showError(messageFor(error), false);
    }

    /**
     * 列表被整体清空（未登录 / 请求失败）时同步清理派生状态：
     * 本页原始条目、检索命中集与扫描缓存都必须一并失效，否则重新登录后
     * 会先闪出上一账号的搜索结果行。
     */
    private void clearListState() {
        lastPageItems = Collections.emptyList();
        searching = false;
        searchMatches = Collections.emptyList();
        scanCache = null;
        if (adapter != null) {
            adapter.submitList(Collections.<Contribution>emptyList());
        }
        if (tvSearchResult != null) {
            tvSearchResult.setVisibility(View.GONE);
        }
    }

    /** 按异常类别给出差异化提示，避免所有失败都渲染成同一句话 */
    private String messageFor(@Nullable WikiException error) {
        if (error == null) {
            return getString(R.string.contrib_error_network);
        }
        switch (error.getKind()) {
            case TIMEOUT:
                return getString(R.string.wiki_timeout);
            case NO_NETWORK:
                return getString(R.string.wiki_no_network);
            case HTTP:
                return error.getHttpCode() > 0
                        ? getString(R.string.wiki_http_error, error.getHttpCode())
                        : getString(R.string.contrib_error_business);
            case TOO_LARGE:
                return getString(R.string.wiki_too_large);
            case BAD_JSON:
                return getString(R.string.wiki_bad_json);
            case EMPTY:
                return getString(R.string.contrib_error_business);
            case NO_CREDENTIAL:
                return getString(R.string.contrib_error_not_logged_in);
            default:
                return getString(R.string.contrib_error_network);
        }
    }

    private void cancelInflight() {
        if (inflight != null) {
            inflight.cancel();
            inflight = null;
        }
    }

    // ------------------------------------------------------------------
    // 四态切换
    // ------------------------------------------------------------------

    private void applyState(int state) {
        boolean hadContent = currentStateTag == STATE_CONTENT;
        currentStateTag = state;
        // 需求 2：已有内容时的「加载中」不清空、不隐藏列表区。
        // 否则滚动容器内容高度骤降到只剩顶部信息，系统会把 scrollY 钳回 0，
        // 表现为「点任意按钮页面都跳回顶部」。
        boolean keepContentVisible = hadContent && state == STATE_LOADING;
        boolean contentVisible = state == STATE_CONTENT || keepContentVisible;
        recyclerView.setVisibility(contentVisible ? View.VISIBLE : View.GONE);
        // 页面选择器统一走 setPagerVisible：由它维护 pagerShown 记账并播放上滑 / 下滑动画，
        // 直接 setVisibility 会打断正在播放的动画并让记账状态失步。
        setPagerVisible(contentVisible && destination == DEST_CONTRIBUTIONS);
        // 已有内容时不再叠加居中 loading 覆盖层：它会在旧列表上突然出现再消失，
        // 与 DiffUtil 更新叠加后被感知为「整页闪动」。此时保留下拉刷新指示器作为进度反馈。
        stateLoading.setVisibility(
                state == STATE_LOADING && !keepContentVisible ? View.VISIBLE : View.GONE);
        stateEmpty.setVisibility(state == STATE_EMPTY ? View.VISIBLE : View.GONE);
        stateError.setVisibility(state == STATE_ERROR ? View.VISIBLE : View.GONE);
        setFiltersEnabled(state != STATE_LOADING);
        // 只要本次请求有了确定结果（内容 / 空 / 错误）就收起下拉刷新的旋转指示器；
        // 处于加载中时保持旋转，让用户持续看到进度反馈（需求 2）。
        if (state != STATE_LOADING) {
            stopRefresh();
            // 换页结束（成功 / 空 / 失败）：恢复列表不透明度，收尾翻页过渡
            if (listDimmed) {
                listDimmed = false;
                MotionManager.undimList(this, recyclerView);
            }
        }
    }

    /** 加载中禁用筛选与分页，避免连点造成乱序请求 */
    private void setFiltersEnabled(boolean enabled) {
        tabLayout.setEnabled(enabled);
        chipStatus.setEnabled(enabled);
        groupTransport.setEnabled(enabled);
        boolean hasPrev = enabled && currentPage > 1;
        boolean hasNext = enabled && currentPage < totalPages;
        btnPagePrev.setEnabled(hasPrev);
        btnPageFirst.setEnabled(hasPrev);
        btnPageNext.setEnabled(hasNext);
        btnPageLast.setEnabled(hasNext);
        tvPageInfo.setClickable(enabled);
        // 页码文案不做加载态变暗：加载往返只有几百毫秒，变暗再恢复本身就是一次可见闪动。
        tvPageInfo.setAlpha(1f);
    }

    private void showLoading() {
        applyState(STATE_LOADING);
    }

    private void showContent() {
        applyState(STATE_CONTENT);
    }

    private void showEmpty() {
        // 搜索条件生效时，空态文案换成「没有匹配的贡献」，避免误以为账号本身没有贡献（需求 5）
        boolean searching = isSearchActive();
        emptyTitle.setText(searching
                ? R.string.contrib_search_empty_title : R.string.contrib_empty_title);
        emptyDesc.setText(searching
                ? R.string.contrib_search_empty_desc : R.string.contrib_empty_desc);
        applyState(STATE_EMPTY);
    }

    private void showError(String message, boolean goLogin) {
        errorMessage.setText(message);
        errorActionGoLogin = goLogin;
        errorAction.setText(goLogin ? R.string.contrib_go_login : R.string.wiki_error_retry);
        applyState(STATE_ERROR);
    }

    // ------------------------------------------------------------------
    // 超限动画 → 模糊跟随
    // ------------------------------------------------------------------

    /**
     * 下拉 / 回弹时让模糊跟随内容的视觉位移。
     *
     * <p>这里<b>只平移已采样的模糊位图</b>（{@link BackdropBlurView#setDrawOffsetY}），
     * 不触发重采样，因此不会与原生超限动画抢主线程帧预算；页面主体的滚动、回弹仍完全
     * 交给系统与 SwipeRefreshLayout，行为与「关闭模糊」时保持一致。
     */
    @Override
    public boolean dispatchTouchEvent(MotionEvent ev) {
        handleOverscrollGesture(ev);
        return super.dispatchTouchEvent(ev);
    }

    /** 当前页面用于检测超限回弹的滚动容器（贡献 / 百科 / 下载 / 上传）。 */
    @Nullable
    private NestedScrollView activeScroll() {
        switch (destination) {
            case DEST_CONTRIBUTIONS:
                return contribScroll;
            case DEST_WIKI:
                return wikiView == null ? null : wikiView.mainScroll();
            case DEST_DOWNLOAD:
                return downloadView == null ? null : downloadView.mainScroll();
            case DEST_ALBUM_UPLOAD:
                return albumUploadView == null ? null : albumUploadView.mainScroll();
            default:
                return null;
        }
    }

    private void handleOverscrollGesture(MotionEvent ev) {
        if (overlayBlur == null || overlayBlur.getGlassStyle() == BackdropBlurView.STYLE_NONE) {
            return;
        }
        final NestedScrollView scroll = activeScroll();
        if (scroll == null) {
            return;
        }
        switch (ev.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                touchDownY = ev.getRawY();
                scrollAtTopOnDown = scroll.getScrollY() <= 0;
                if (scrollAtTopOnDown && overscrollAnimator != null) {
                    overscrollAnimator.cancel();
                }
                break;
            case MotionEvent.ACTION_MOVE:
                if (scrollAtTopOnDown && scroll.getScrollY() <= 0) {
                    float drag = ev.getRawY() - touchDownY;
                    // 阻尼 0.5，并限制在采样外扩量以内（绘制时还会再做一次边界钳制）
                    float limit = px(28);
                    overlayBlur.setDrawOffsetY(Math.min(limit, Math.max(0f, drag)) * 0.5f);
                }
                break;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                if (scrollAtTopOnDown) {
                    settleOverscroll();
                }
                scrollAtTopOnDown = false;
                break;
            default:
                break;
        }
    }

    /** 松手后把模糊位移平滑回位（与原生回弹同节奏） */
    private void settleOverscroll() {
        if (overlayBlur == null) {
            return;
        }
        float from = overlayBlur.getDrawOffsetY();
        if (Math.abs(from) < 0.5f) {
            overlayBlur.setDrawOffsetY(0f);
            return;
        }
        if (overscrollAnimator != null) {
            overscrollAnimator.cancel();
        }
        overscrollAnimator = ValueAnimator.ofFloat(from, 0f);
        overscrollAnimator.setDuration(260L);
        overscrollAnimator.setInterpolator(MotionManager.standard(this));
        overscrollAnimator.addUpdateListener(a -> {
            if (overlayBlur != null) {
                overlayBlur.setDrawOffsetY((float) a.getAnimatedValue());
            }
        });
        overscrollAnimator.start();
    }

    private long handledExternalAuditSeq = AuditInbox.externalNewResultSeq();

    /** 审核消息变化：角标与未读置顶实时刷新；若由后台轮询/推送带来新结果，第 1 页自动拉取最新状态 */
    private final AuditInbox.Listener auditInboxListener = () -> {
        refreshUnreadState();
        long seq = AuditInbox.externalNewResultSeq();
        boolean externalNew = seq > handledExternalAuditSeq;
        if (externalNew) {
            handledExternalAuditSeq = seq;
        }
        if (destination == DEST_CONTRIBUTIONS && currentStateTag == STATE_CONTENT) {
            if (externalNew && currentPage == 1 && !isSearchActive() && inflight == null) {
                reload();
            } else if (lastPageItems != null) {
                submitFiltered();
            }
        }
    };

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus && bottomOverlay != null) {
            // 键盘动画被窗口切换打断后位移可能停在半途，回到本页时兜底纠正一次
            bottomOverlay.post(this::syncOverlayImeOffset);
        }
    }

    @Override
    protected void onPause() {
        super.onPause();
        if (redirectingToCoui) {
            return;
        }
        AuditInbox.removeListener(auditInboxListener);
        // 键盘位移可能因窗口切换停在半途：离开时先归位，
        // 回来由下一次 insets 下发按真实状态重新应用，避免底栏卡在页面中部
        resetOverlayImeOffset();
        // 收尾未完成的翻页过渡，避免返回时列表仍停在压暗态
        listDimmed = false;
        pageNavPending = false;
        scrollAtTopOnDown = false;
        if (recyclerView != null) {
            recyclerView.animate().cancel();
            recyclerView.setAlpha(1f);
        }
        if (overscrollAnimator != null) {
            overscrollAnimator.cancel();
            overscrollAnimator = null;
        }
        if (overlayBlur != null) {
            overlayBlur.setDrawOffsetY(0f);
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (redirectingToCoui) {
            return;
        }
        renderMiniAudioPlayer();
        // 界面风格可能在子设置页或备份导入中切为 COUI：立即转入真正的 COUI 主界面，不残留原版壳
        if (AppearanceManager.isCoui(this)
                && !UiSwitchCoordinator.isActiveSwitchTarget(
                        this, getIntent(), AppearanceManager.UI_STYLE_CLASSIC)) {
            redirectingToCoui = true;
            Intent forward = new Intent(this,
                    com.auramusic.wiki.classic.coui.CouiMainActivity.class);
            forward.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
            startActivity(forward);
            finish();
            return;
        }
        // 卡片显隐先于其它刷新应用：从「设置-显示」返回时立刻看到结果
        applyCardVisibility();
        // 导航栏样式在「设置-外观」中可能被改动，回到主界面时幂等重排即可生效
        applyNavStyle();
        // 搜索卡片布局可在「设置-显示」中切换，返回主界面时重排
        applySearchLayout();
        // 未读变化实时刷新角标与列表
        AuditInbox.addListener(auditInboxListener);
        AnnualHomeCampaignPolicy.bindClassicActivity(this);
        // 登录 / 授权返回后也要确保后台轮询在跑：只依赖 onCreate 会漏掉「先启动后登录」的场景
        AuditPollingService.startIfEnabled(this);
        AuditPollingService.checkNow(this);
        // 登录 / 退出登录会改变凭据；设置里改过封面开关也需要重新应用，
        // 两者任一变化都重新拉取，避免列表停留在旧状态。
        if (destination == DEST_CONTRIBUTIONS) {
            String current = SessionManager.cookie(this);
            boolean coversOn = WikiPrefs.showContributionCovers(this);
            if (currentStateTag == STATE_IDLE || !current.equals(cookieSnapshot)
                    || coversOn != coversSettingSnapshot) {
                reload();
            } else if (currentPage == 1 && currentStateTag == STATE_CONTENT
                    && System.currentTimeMillis() - lastContribLoadAt > CONTRIB_RESUME_REFRESH_MS) {
                // 用户到网易云提交歌词 / 翻译后返回：列表必须重新拉取，
                // 否则「全部」页会一直停在旧数据，只有切换分类才会刷新。
                // 只在第 1 页且数据已陈旧时刷新，避免打断正在翻页的浏览。
                reload();
            } else {
                refreshAccountCard();
            }
        }
        // 后台轮询可能新增了未读审核结果：回到前台立即刷新角标与「新」标记
        refreshUnreadState();
    }

    // ------------------------------------------------------------------
    // 权限
    // ------------------------------------------------------------------

    private void requestNotificationPermission() {
        if (Build.VERSION.SDK_INT >= 33
                && checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS)
                != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{android.Manifest.permission.POST_NOTIFICATIONS},
                    REQUEST_NOTIFICATION);
        }
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, @NonNull String[] permissions,
                                           @NonNull int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == REQUEST_NOTIFICATION && grantResults.length > 0
                && grantResults[0] == android.content.pm.PackageManager.PERMISSION_GRANTED) {
            AuditPollingService.startIfEnabled(this);
        }
    }
}
