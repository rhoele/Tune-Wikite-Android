package com.auramusic.wiki.classic;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.app.Activity;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.MotionEvent;
import android.view.View;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.Nullable;
import androidx.core.widget.NestedScrollView;

import com.google.android.material.button.MaterialButton;
import com.google.android.material.checkbox.MaterialCheckBox;
import com.google.android.material.materialswitch.MaterialSwitch;
import com.google.android.material.progressindicator.LinearProgressIndicator;
import com.google.android.material.textfield.MaterialAutoCompleteTextView;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * 声云资源下载页（控制器）。
 *
 * <p>把 scimg 的封面策略与 lucida 的音源链路收在一个页面里：
 * 解析元数据 → 抓母带封面 → 下载所选格式 → 可选 32 bit WAV → 传入专辑上传。
 */
public class SoundCloudDownloadView extends FrameLayout {

    public interface HandoffListener {
        void onTransferToAlbum();
    }

    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    /** 解析与封面抓取采用独立并发池，取消慢连接后新解析/封面抓取立刻执行不排队。 */
    private final ExecutorService resolveExecutor = Executors.newFixedThreadPool(3);
    private final ExecutorService coverExecutor = Executors.newFixedThreadPool(2);
    private final Handler main = new Handler(Looper.getMainLooper());

    private NestedScrollView scroll;
    private NestedScrollView rightScroll;
    private EditText urlInput;
    private ImageView coverPreview;
    private TextView titleView;
    private TextView artistView;
    private TextView durationView;
    private TextView coverSourceView;
    private TextView statusView;
    private MaterialAutoCompleteTextView formatInput;
    private MaterialSwitch convertSwitch;
    private MaterialButton coverButton;
    private MaterialButton audioButton;
    private MaterialButton handoffButton;
    private MaterialCheckBox handoffCover;
    private MaterialCheckBox handoffAudio;
    private MaterialCheckBox handoffSource;
    private MaterialCheckBox handoffAlbumTitle;
    private MaterialCheckBox handoffReleaseDate;
    private MaterialCheckBox handoffIntro;
    private MaterialButton retryButton;
    private MaterialButton stopButton;
    private LinearLayout failureList;
    private LinearLayout directWarningList;
    private View tracksCard;
    private TextView tracksTitleView;
    private TextView tracksSummaryView;
    private MaterialButton tracksToggleButton;
    private View tracksBody;
    private LinearLayout tracksQuickBar;
    private LinearLayout tracksListView;
    private LinearProgressIndicator progress;
    private Runnable retryAction;
    /** 用户请求停止当前下载：批量任务会在当前曲目结束后退出 */
    private volatile boolean stopRequested;
    /** 立即取消信号：交给下载通道，让正在读响应体的任务尽快退出 */
    private final java.util.concurrent.atomic.AtomicBoolean cancelRequested =
            new java.util.concurrent.atomic.AtomicBoolean();
    /** 下载任务代次：迟到的旧回调不得覆盖新任务的状态与按钮 */
    private int taskSeq;
    private int resolveSeq;
    private int coverSeq;
    private int cacheScanSeq;
    private boolean resolvingBusy;
    private boolean coverBusy;
    private boolean audioBusy;
    private java.util.concurrent.Future<?> resolveFuture;
    private java.util.concurrent.Future<?> coverFuture;
    /** 最近一次批量下载失败的曲目与原因（供逐首或批量重下） */
    private final List<FailedItem> failedTracks = new ArrayList<>();
    /** 本批或本地已存在但走了声云直连（低码率）的曲目 */
    private final List<DirectItem> directFallbackTracks = new ArrayList<>();
    /** 多曲目选曲状态 */
    private static final int TRACK_PAGE_CHUNK = 25;
    private boolean trackListExpanded;
    private boolean lastRenderedTracksExpanded;
    private int visibleTrackLimit = TRACK_PAGE_CHUNK;
    private boolean userUncheckedAudio;
    private boolean syncingHandoffCheck;
    private final java.util.Set<String> selectedTrackUrls = new java.util.LinkedHashSet<>();
    private final java.util.Set<String> cachedTrackUrls = new java.util.HashSet<>();
    private final java.util.Set<String> directTrackUrls = new java.util.HashSet<>();

    private SoundCloudApiClient.Track track;
    /** set（播放列表）解析结果；非空时下载与传入都按曲序处理多首。 */
    private SoundCloudSetClient.Set set;
    /** 当前链接已解析出的下载结果（单曲 1 条，set 多条，顺序即曲序）。 */
    private final List<DownloadedTrack> downloadedTracks = new ArrayList<>();
    private File coverFile;
    private int localAudioCount;
    private boolean localCoverCached;
    private String selectedFormat = LucidaClient.FORMATS[0];
    private HandoffListener handoffListener;
    @Nullable
    private Bitmap previewBitmap;
    private boolean busy;
    /** 上次成功解析的链接：换链接时清空上一批下载结果 */
    private String resolvedUrl = "";

    /** 已下载的一首音频，保留曲序与溯源元数据用于交接给上传页。 */
    private static final class DownloadedTrack {
        final File file;
        final String title;
        final String artist;
        final int trackNo;
        final String trackUrl;
        final long trackId;
        final String genre;
        final String releaseDate;
        final String album;
        final boolean directFallback;

        DownloadedTrack(File file, String title, String artist, int trackNo,
                        String trackUrl, long trackId, String genre,
                        String releaseDate, String album) {
            this(file, title, artist, trackNo, trackUrl, trackId, genre, releaseDate, album, false);
        }

        DownloadedTrack(File file, String title, String artist, int trackNo,
                        String trackUrl, long trackId, String genre,
                        String releaseDate, String album, boolean directFallback) {
            this.file = file;
            this.title = title == null ? "" : title;
            this.artist = artist == null ? "" : artist;
            this.trackNo = trackNo;
            this.trackUrl = trackUrl == null ? "" : trackUrl;
            this.trackId = trackId;
            this.genre = genre == null ? "" : genre;
            this.releaseDate = releaseDate == null ? "" : releaseDate;
            this.album = album == null ? "" : album;
            this.directFallback = directFallback;
        }
    }

    private static final class FailedItem {
        final SoundCloudSetClient.Track track;
        final String reason;

        FailedItem(SoundCloudSetClient.Track track, String reason) {
            this.track = track;
            this.reason = reason == null ? "" : reason;
        }
    }

    private static final class DirectItem {
        final SoundCloudSetClient.Track track;
        final int trackNo;

        DirectItem(SoundCloudSetClient.Track track, int trackNo) {
            this.track = track;
            this.trackNo = trackNo;
        }
    }

    public SoundCloudDownloadView(Context context) {
        super(context);
        init(context);
    }

    public SoundCloudDownloadView(Context context, @Nullable android.util.AttributeSet attrs) {
        super(context, attrs);
        init(context);
    }

    public SoundCloudDownloadView(Context context, @Nullable android.util.AttributeSet attrs,
                                  int defStyleAttr) {
        super(context, attrs, defStyleAttr);
        init(context);
    }

    private void init(Context context) {
        LayoutInflater.from(context).inflate(R.layout.view_soundcloud, this, true);
        scroll = findViewById(R.id.sc_scroll);
        urlInput = findViewById(R.id.et_sc_url);
        InputScroll.enable(urlInput);
        installFocusClearing();
        coverPreview = findViewById(R.id.iv_sc_cover);
        titleView = findViewById(R.id.tv_sc_title);
        artistView = findViewById(R.id.tv_sc_artist);
        durationView = findViewById(R.id.tv_sc_duration);
        coverSourceView = findViewById(R.id.tv_sc_cover_source);
        statusView = findViewById(R.id.tv_sc_status);
        formatInput = findViewById(R.id.act_sc_format);
        convertSwitch = findViewById(R.id.switch_sc_convert);
        coverButton = findViewById(R.id.btn_sc_cover);
        audioButton = findViewById(R.id.btn_sc_audio);
        handoffButton = findViewById(R.id.btn_sc_handoff);
        handoffCover = findViewById(R.id.cb_sc_handoff_cover);
        handoffAudio = findViewById(R.id.cb_sc_handoff_audio);
        handoffSource = findViewById(R.id.cb_sc_handoff_source);
        handoffAlbumTitle = findViewById(R.id.cb_sc_handoff_album_title);
        handoffReleaseDate = findViewById(R.id.cb_sc_handoff_release_date);
        handoffIntro = findViewById(R.id.cb_sc_handoff_intro);
        retryButton = findViewById(R.id.btn_sc_retry);
        stopButton = findViewById(R.id.btn_sc_stop);
        failureList = findViewById(R.id.ll_sc_failures);
        directWarningList = findViewById(R.id.ll_sc_direct_warning);
        tracksCard = findViewById(R.id.card_sc_tracks);
        tracksTitleView = findViewById(R.id.tv_sc_tracks_title);
        tracksSummaryView = findViewById(R.id.tv_sc_tracks_summary);
        tracksToggleButton = findViewById(R.id.btn_sc_tracks_toggle);
        tracksBody = findViewById(R.id.ll_sc_tracks_body);
        tracksQuickBar = findViewById(R.id.ll_sc_tracks_quick);
        tracksListView = findViewById(R.id.ll_sc_tracks_list);
        progress = findViewById(R.id.pb_sc);
        View tracksHeader = findViewById(R.id.row_sc_tracks_header);
        OnClickListener toggleTracks = v -> {
            HapticsManager.tap(v);
            trackListExpanded = !trackListExpanded;
            if (!trackListExpanded) {
                visibleTrackLimit = TRACK_PAGE_CHUNK;
            }
            renderTrackPicker();
        };
        if (tracksHeader != null) {
            tracksHeader.setOnClickListener(toggleTracks);
        }
        if (tracksToggleButton != null) {
            tracksToggleButton.setOnClickListener(toggleTracks);
        }

        String[] labels = new String[LucidaClient.FORMATS.length];
        for (int i = 0; i < labels.length; i++) {
            labels[i] = LucidaClient.formatLabel(LucidaClient.FORMATS[i]);
        }
        // 候选固定为全量：避免状态恢复时被 AutoCompleteTextView 按当前值过滤
        formatInput.setAdapter(new FixedItemsAdapter(context, labels));
        formatInput.setThreshold(0);
        formatInput.setText(labels[0], false);
        formatInput.setOnItemClickListener((parent, view, position, id) -> {
            selectedFormat = LucidaClient.FORMATS[position];
            if (!busy) {
                refreshLocalCacheAsync();
            }
        });
        convertSwitch.setOnCheckedChangeListener((buttonView, isChecked) -> {
            if (!busy) {
                refreshLocalCacheAsync();
            }
        });

        findViewById(R.id.btn_sc_paste).setOnClickListener(v -> {
            HapticsManager.tap(v);
            pasteFromClipboard();
        });
        findViewById(R.id.btn_sc_resolve).setOnClickListener(v -> {
            HapticsManager.tap(v);
            resolveMetadata();
        });
        coverButton.setOnClickListener(v -> {
            HapticsManager.tap(v);
            downloadCover();
        });
        audioButton.setOnClickListener(v -> {
            HapticsManager.tap(v);
            downloadAudio();
        });
        handoffButton.setOnClickListener(v -> {
            HapticsManager.tap(v);
            transferToAlbum();
        });
        handoffCover.setOnCheckedChangeListener((buttonView, isChecked) -> updateHandoff());
        handoffAudio.setOnCheckedChangeListener((buttonView, isChecked) -> {
            if (!syncingHandoffCheck && buttonView.isPressed()) {
                userUncheckedAudio = !isChecked;
            }
            updateHandoff();
        });
        handoffSource.setOnCheckedChangeListener((buttonView, isChecked) -> updateHandoff());
        handoffAlbumTitle.setOnCheckedChangeListener((buttonView, isChecked) -> updateHandoff());
        handoffReleaseDate.setOnCheckedChangeListener((buttonView, isChecked) -> updateHandoff());
        handoffIntro.setOnCheckedChangeListener((buttonView, isChecked) -> updateHandoff());
        urlInput.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {
            }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
            }

            @Override
            public void afterTextChanged(Editable s) {
                updateHandoff();
            }
        });
        retryButton.setOnClickListener(v -> {
            HapticsManager.tap(v);
            Runnable action = retryAction;
            hideRetry();
            if (action != null) {
                action.run();
            }
        });
        stopButton.setOnClickListener(v -> {
            HapticsManager.tap(v);
            requestStop();
        });
        updateHandoff();
        applyTwoPaneWorkbenchIfNeeded(context);
    }

    private void applyTwoPaneWorkbenchIfNeeded(Context context) {
        int wDp = WindowLayoutMetrics.screenWidthDp(context);
        int hDp = WindowLayoutMetrics.screenHeightDp(context);
        if (!WindowLayoutMetrics.useTwoPane(wDp, hDp) || scroll == null) return;
        MaxWidthLinearLayout rootCol = findViewById(R.id.sc_root_col);
        View cardTracks = findViewById(R.id.card_sc_tracks);
        View cardHandoff = findViewById(R.id.card_sc_handoff);
        if (rootCol == null || cardHandoff == null) return;
        float d = context.getResources().getDisplayMetrics().density;
        int hm = getResources().getDimensionPixelSize(R.dimen.screen_horizontal_margin);
        int topPad = getResources().getDimensionPixelSize(R.dimen.spacing_md);
        int bottomPad = getResources().getDimensionPixelSize(R.dimen.spacing_xl);
        rootCol.setCustomMaxWidthDp(9999);
        rootCol.setPadding(hm, topPad, Math.round(12f * d), bottomPad);
        if (cardTracks != null && cardTracks.getParent() instanceof android.view.ViewGroup) {
            ((android.view.ViewGroup) cardTracks.getParent()).removeView(cardTracks);
        }
        if (cardHandoff.getParent() instanceof android.view.ViewGroup) {
            ((android.view.ViewGroup) cardHandoff.getParent()).removeView(cardHandoff);
        }
        pairHandoffCheckboxes(context, handoffCover, handoffAudio);
        pairHandoffCheckboxes(context, handoffSource, handoffAlbumTitle);
        pairHandoffCheckboxes(context, handoffReleaseDate, handoffIntro);
        removeView(scroll);
        MaxWidthLinearLayout wb = new MaxWidthLinearLayout(context);
        wb.setCustomMaxWidthDp(1180);
        wb.setOrientation(LinearLayout.HORIZONTAL);
        FrameLayout.LayoutParams wbLp = new FrameLayout.LayoutParams(
                LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT);
        wbLp.gravity = Gravity.CENTER_HORIZONTAL;
        wb.addView(scroll, new LinearLayout.LayoutParams(0, LayoutParams.MATCH_PARENT, 0.48f));
        View div = new View(context);
        div.setBackgroundColor(com.google.android.material.color.MaterialColors.getColor(
                div, com.google.android.material.R.attr.colorOutlineVariant));
        wb.addView(div, new LinearLayout.LayoutParams(Math.max(1, Math.round(d)), LayoutParams.MATCH_PARENT));
        NestedScrollView rScroll = new NestedScrollView(context);
        rScroll.setClipToPadding(false);
        rScroll.setFillViewport(true);
        rScroll.setOverScrollMode(OVER_SCROLL_ALWAYS);
        LinearLayout rightCol = new LinearLayout(context);
        rightCol.setOrientation(LinearLayout.VERTICAL);
        rightCol.setPadding(Math.round(12f * d), topPad, hm, bottomPad);
        if (cardTracks != null) {
            LinearLayout.LayoutParams tLp = new LinearLayout.LayoutParams(
                    LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
            tLp.bottomMargin = getResources().getDimensionPixelSize(R.dimen.list_item_spacing);
            rightCol.addView(cardTracks, tLp);
        }
        LinearLayout.LayoutParams hLp = new LinearLayout.LayoutParams(
                LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        hLp.topMargin = 0;
        rightCol.addView(cardHandoff, hLp);
        rScroll.addView(rightCol, new FrameLayout.LayoutParams(
                LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));
        wb.addView(rScroll, new LinearLayout.LayoutParams(0, LayoutParams.MATCH_PARENT, 0.52f));
        addView(wb, wbLp);
        rightScroll = rScroll;
        rightScroll.setOnTouchListener((v, event) -> {
            if (event.getActionMasked() == MotionEvent.ACTION_DOWN) {
                View focused = findFocus();
                if (focused instanceof EditText && !hitInside(focused, event)) {
                    focused.clearFocus();
                    hideKeyboard();
                }
            }
            return false;
        });
    }

    private void pairHandoffCheckboxes(Context context, MaterialCheckBox first, MaterialCheckBox second) {
        if (first == null || second == null) return;
        if (!(first.getParent() instanceof LinearLayout)) return;
        LinearLayout parent = (LinearLayout) first.getParent();
        if (second.getParent() != parent) return;
        int idx = parent.indexOfChild(first);
        if (idx < 0) return;
        parent.removeView(first);
        parent.removeView(second);
        LinearLayout row = new LinearLayout(context);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.addView(first, new LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f));
        LinearLayout.LayoutParams sLp = new LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f);
        sLp.setMarginStart(Math.round(8f * context.getResources().getDisplayMetrics().density));
        row.addView(second, sLp);
        parent.addView(row, idx, new LinearLayout.LayoutParams(
                LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));
    }

    public void setHandoffListener(HandoffListener listener) {
        this.handoffListener = listener;
    }

    /** 页面主滚动容器（供底栏模糊跟随超限位移）。 */
    /** 复点当前导航项回顶（左右双栏同步回顶，对齐 COUI F-10）。 */
    public void scrollToTop() {
        if (scroll != null) scroll.smoothScrollTo(0, 0);
        if (rightScroll != null) rightScroll.smoothScrollTo(0, 0);
    }

    androidx.core.widget.NestedScrollView mainScroll() {
        return scroll;
    }

    /** 内容滚动时通知宿主重新采样底栏玻璃，保证透明底栏在每个页面都跟随内容。 */
    public void setOnContentScrollListener(@Nullable Runnable listener) {
        NestedScrollView.OnScrollChangeListener cb = (v, x, y, oldX, oldY) -> {
            if (y != oldY && listener != null) listener.run();
        };
        if (scroll != null) scroll.setOnScrollChangeListener(cb);
        if (rightScroll != null) rightScroll.setOnScrollChangeListener(cb);
    }

    public void setBottomInset(int px) {
        int safe = Math.max(0, px);
        if (scroll != null && scroll.getPaddingBottom() != safe) {
            scroll.setPadding(scroll.getPaddingLeft(), scroll.getPaddingTop(), scroll.getPaddingRight(), safe);
        }
        if (rightScroll != null && rightScroll.getPaddingBottom() != safe) {
            rightScroll.setPadding(rightScroll.getPaddingLeft(), rightScroll.getPaddingTop(), rightScroll.getPaddingRight(), safe);
        }
    }

    /**
     * 点击页面空白处时收起输入法并取消焦点。
     *
     * <p>只处理落在当前焦点输入框之外的按下事件：点输入框继续编辑、点按钮或下拉框
     * 则交给控件自己处理，不拦截点击与波纹。
     */
    private void installFocusClearing() {
        if (scroll == null) {
            return;
        }
        scroll.setOnTouchListener((v, event) -> {
            if (event.getActionMasked() == MotionEvent.ACTION_DOWN) {
                View focused = findFocus();
                if (focused instanceof EditText && !hitInside(focused, event)) {
                    focused.clearFocus();
                    hideKeyboard();
                }
            }
            return false;
        });
    }

    private boolean hitInside(View view, MotionEvent event) {
        if (view == null || view.getVisibility() != View.VISIBLE) {
            return false;
        }
        int[] location = new int[2];
        view.getLocationOnScreen(location);
        float x = event.getRawX();
        float y = event.getRawY();
        return x >= location[0] && x <= location[0] + view.getWidth()
                && y >= location[1] && y <= location[1] + view.getHeight();
    }

    private void hideKeyboard() {
        try {
            android.view.inputmethod.InputMethodManager imm =
                    (android.view.inputmethod.InputMethodManager) getContext()
                            .getSystemService(Context.INPUT_METHOD_SERVICE);
            if (imm != null) {
                imm.hideSoftInputFromWindow(getWindowToken(), 0);
            }
        } catch (Exception ignored) {
            // 输入法不可用时无需处理
        }
    }

    private void pasteFromClipboard() {
        ClipboardManager cm = (ClipboardManager) getContext()
                .getSystemService(Context.CLIPBOARD_SERVICE);
        if (cm == null || !cm.hasPrimaryClip()) {
            return;
        }
        ClipData clip = cm.getPrimaryClip();
        if (clip == null || clip.getItemCount() == 0) {
            return;
        }
        CharSequence text = clip.getItemAt(0).coerceToText(getContext());
        if (text != null && text.length() > 0) {
            urlInput.setText(SoundCloudCoverClient.extractUrl(text.toString()));
            urlInput.setSelection(urlInput.getText().length());
        }
    }

    private String currentUrl() {
        CharSequence text = urlInput.getText();
        return SoundCloudCoverClient.extractUrl(text == null ? "" : text.toString());
    }

    private void resolveMetadata() {
        final String url = currentUrl();
        if (TextUtils.isEmpty(url)) {
            toast(getContext().getString(R.string.sc_error_no_url));
            return;
        }
        final int seq = ++resolveSeq;
        if (resolveFuture != null) {
            resolveFuture.cancel(true);
        }
        resolvingBusy = true;
        syncBusyUi(getContext().getString(R.string.sc_status_resolving));
        resolveFuture = resolveExecutor.submit(() -> {
            try {
                // set 链接先按播放列表解析；拿不到曲目清单时回退单曲解析
                if (SoundCloudSetClient.looksLikeSet(url)) {
                    SoundCloudSetClient.Set parsed = null;
                    try {
                        parsed = SoundCloudSetClient.fetch(url);
                    } catch (Exception ignored) {
                        // 短链失效或页面被风控，交给单曲通道或报错
                    }
                    if (parsed != null) {
                        final SoundCloudSetClient.Set result = parsed;
                        main.post(() -> {
                            if (seq != resolveSeq) {
                                return;
                            }
                            boolean urlChanged = !url.equals(resolvedUrl);
                            resolvingBusy = false;
                            resetDownloadsIfUrlChanged(url);
                            set = result;
                            track = null;
                            initDefaultSelectionForSet(result, urlChanged);
                            showSet(result);
                            renderTrackPicker();
                            hideRetry();
                            syncBusyUi("已解析：" + result.title
                                    + " · " + result.totalCount + " 首"
                                    + (result.unavailableCount > 0
                                    ? "（" + result.unavailableCount + " 首不可用）" : ""));
                            refreshLocalCacheAsync();
                        });
                        return;
                    }
                    // 仅明确包含 /sets/ 或 /playlists/ 的歌单链接失败时才禁止回退单曲；短链允许回退单曲解析
                    if (SoundCloudSetClient.isExplicitSet(url)) {
                        throw new Exception(getContext().getString(R.string.sc_set_parse_failed));
                    }
                }
                SoundCloudApiClient.Track resolved = SoundCloudApiClient.resolve(url);
                main.post(() -> {
                    if (seq != resolveSeq) {
                        return;
                    }
                    resolvingBusy = false;
                    resetDownloadsIfUrlChanged(url);
                    set = null;
                    track = resolved;
                    showTrack(resolved);
                    renderTrackPicker();
                    hideRetry();
                    syncBusyUi("已解析：" + resolved.title);
                    refreshLocalCacheAsync();
                });
            } catch (Exception e) {
                main.post(() -> {
                    if (seq != resolveSeq) {
                        return;
                    }
                    resolvingBusy = false;
                    syncBusyUi(getContext().getString(R.string.sc_resolve_failed,
                            messageOf(e)));
                    showRetry(this::resolveMetadata);
                });
            }
        });
    }

    /** 换链接后清掉上一批下载结果，避免把旧文件传给新专辑。 */
    private void resetDownloadsIfUrlChanged(String url) {
        if (url.equals(resolvedUrl)) {
            return;
        }
        resolvedUrl = url;
        downloadedTracks.clear();
        localAudioCount = 0;
        localCoverCached = false;
        coverFile = null;
        failedTracks.clear();
        directFallbackTracks.clear();
        selectedTrackUrls.clear();
        cachedTrackUrls.clear();
        directTrackUrls.clear();
        trackListExpanded = false;
        lastRenderedTracksExpanded = false;
        visibleTrackLimit = TRACK_PAGE_CHUNK;
        userUncheckedAudio = false;
        handoffAlbumTitle.setChecked(false);
        handoffReleaseDate.setChecked(false);
        handoffIntro.setChecked(false);
        renderDirectWarning();
        renderTrackPicker();
        renderFailures();
        updateActionLabels();
        updateHandoff();
    }

    private void showTrack(SoundCloudApiClient.Track t) {
        audioButton.setText(R.string.sc_action_download_audio);
        titleView.setText(TextUtils.isEmpty(t.title) ? t.url : t.title);
        String artistLine = SoundCloudDownloadStatus.formatSingleArtistLine(t.artist, t.mainArtist);
        artistView.setVisibility(TextUtils.isEmpty(artistLine) ? View.GONE : View.VISIBLE);
        artistView.setText(artistLine);
        durationView.setVisibility(t.durationMs > 0 ? View.VISIBLE : View.GONE);
        durationView.setText(formatDuration(t.durationMs));
        MotionManager.fadeSlideIn(getContext(), titleView);
        if (!TextUtils.isEmpty(artistLine)) {
            MotionManager.fadeSlideIn(getContext(), artistView);
        }
        if (t.durationMs > 0) {
            MotionManager.fadeSlideIn(getContext(), durationView);
        }
        if (!TextUtils.isEmpty(t.coverUrl)) {
            String original = t.coverUrl.replace("-large.", "-original.")
                    .replace("-t500x500.", "-original.")
                    .replace("-t1080x1080.", "-original.");
            loadPreview(original);
        }
    }

    /** 展示 set（播放列表）信息：曲目数、总时长，并把音频按钮改为批量下载。 */
    private void showSet(SoundCloudSetClient.Set s) {
        int downloadable = Math.max(0, s.tracks.size() - s.previewCount);
        audioButton.setText(downloadable == 0
                ? getContext().getString(R.string.sc_action_preview_only)
                : getContext().getString(R.string.sc_action_download_all, downloadable));
        titleView.setText(TextUtils.isEmpty(s.title) ? s.url : s.title);
        String count = getContext().getString(R.string.sc_set_count, s.totalCount);
        String meta = TextUtils.isEmpty(s.artist) ? count : s.artist + " · " + count;
        if (s.unavailableCount > 0) {
            meta += " · " + getContext().getString(
                    R.string.sc_set_unavailable, s.unavailableCount);
        }
        if (s.previewCount > 0) {
            meta += " · " + getContext().getString(
                    R.string.sc_set_preview_only, s.previewCount);
        }
        artistView.setVisibility(View.VISIBLE);
        artistView.setText(meta);
        long total = s.totalDurationMs();
        durationView.setVisibility(total > 0 ? View.VISIBLE : View.GONE);
        durationView.setText(formatDuration(total));
        MotionManager.fadeSlideIn(getContext(), titleView);
        MotionManager.fadeSlideIn(getContext(), artistView);
        if (total > 0) {
            MotionManager.fadeSlideIn(getContext(), durationView);
        }
        if (!TextUtils.isEmpty(s.artworkUrl)) {
            String original = s.artworkUrl.replace("-large.", "-original.")
                    .replace("-t500x500.", "-original.")
                    .replace("-t1080x1080.", "-original.");
            loadPreview(original);
        }
    }

    private void loadPreview(String url) {
        coverExecutor.execute(() -> {
            try {
                java.net.HttpURLConnection conn = (java.net.HttpURLConnection)
                        new java.net.URL(url).openConnection();
                conn.setConnectTimeout(10000);
                conn.setReadTimeout(20000);
                conn.setRequestProperty("User-Agent", "Mozilla/5.0");
                try (InputStream in = conn.getInputStream()) {
                    Bitmap bmp = BitmapFactory.decodeStream(in);
                    if (bmp != null) {
                        main.post(() -> {
                            if (previewBitmap != null) {
                                previewBitmap.recycle();
                            }
                            previewBitmap = bmp;
                            coverPreview.setPadding(0, 0, 0, 0);
                            coverPreview.setImageBitmap(bmp);
                            MotionManager.fadeInImage(getContext(), coverPreview);
                            if (coverFile == null && !coverBusy) {
                                coverSourceView.setText("封面 " + bmp.getWidth() + "×" + bmp.getHeight());
                            }
                        });
                    }
                } finally {
                    conn.disconnect();
                }
            } catch (Exception ignored) {
                // 预览失败不影响后续下载
            }
        });
    }

    private void downloadCover() {
        final String url = currentUrl();
        if (TextUtils.isEmpty(url)) {
            toast(getContext().getString(R.string.sc_error_no_url));
            return;
        }
        final String fallback = track != null ? track.coverUrl
                : (set == null ? "" : set.artworkUrl);
        final String fallbackTitle = track != null ? track.title
                : (set == null ? "" : set.title);
        final int seq = ++coverSeq;
        if (coverFuture != null) {
            coverFuture.cancel(true);
        }
        coverBusy = true;
        syncBusyUi(getContext().getString(R.string.sc_progress_cover));
        coverSourceView.setText(R.string.sc_progress_cover);
        coverFuture = coverExecutor.submit(() -> {
            try {
                File dir = DownloadStore.dir(getContext(), DownloadStore.KIND_COVER);
                SoundCloudCoverClient.Result result =
                        SoundCloudCoverClient.fetch(url, fallback, dir, fallbackTitle);
                SoundCloudDownloadIndex.get(getContext()).recordCover(
                        result.file, url, fallback, result.variant,
                        result.width, result.height, result.title);
                DownloadStore.exportAsync(getContext(), DownloadStore.KIND_COVER, result.file);
                main.post(() -> {
                    if (seq != coverSeq) {
                        return;
                    }
                    coverBusy = false;
                    localCoverCached = true;
                    coverFile = result.file;
                    coverSourceView.setText(result.width + "×" + result.height
                            + (result.isOriginal() ? " · original" : " · " + result.variant)
                            + "\n" + getContext().getString(R.string.sc_status_cover_ok,
                            result.file.getName()));
                    loadPreviewFromFile(result.file);
                    hideRetry();
                    updateActionLabels();
                    syncBusyUi(getContext().getString(R.string.sc_status_cover_ok,
                            result.file.getName()));
                    markHandoffAvailable(false, true);
                });
            } catch (Exception e) {
                main.post(() -> {
                    if (seq != coverSeq) {
                        return;
                    }
                    coverBusy = false;
                    coverSourceView.setText(R.string.sc_no_cover);
                    syncBusyUi(getContext().getString(R.string.sc_cover_failed,
                            messageOf(e)));
                    showRetry(this::downloadCover);
                });
            }
        });
    }

    private void loadPreviewFromFile(File file) {
        coverExecutor.execute(() -> {
            Bitmap bmp = BitmapFactory.decodeFile(file.getAbsolutePath());
            if (bmp != null) {
                main.post(() -> {
                    if (previewBitmap != null) {
                        previewBitmap.recycle();
                    }
                    previewBitmap = bmp;
                    coverPreview.setPadding(0, 0, 0, 0);
                    coverPreview.setImageBitmap(bmp);
                    MotionManager.fadeInImage(getContext(), coverPreview);
                });
            }
        });
    }

    private void downloadAudio() {
        final String url = currentUrl();
        if (TextUtils.isEmpty(url)) {
            toast(getContext().getString(R.string.sc_error_no_url));
            return;
        }
        if (audioBusy || coverBusy) {
            return;
        }
        if (set != null) {
            downloadSetAudio();
            return;
        }
        final boolean convert = convertSwitch.isChecked();
        final String lucidaFormat = convert ? "m4a-aac-320" : selectedFormat;
        final SoundCloudApiClient.Track resolvedTrack = track;
        final String targetUrl = (resolvedTrack != null && !TextUtils.isEmpty(resolvedTrack.url))
                ? resolvedTrack.url : url;
        final String title = titleOf(resolvedTrack == null ? null : resolvedTrack.title, targetUrl);
        final String artist = resolvedTrack == null ? "" : resolvedTrack.artist;
        final long trackId = resolvedTrack == null ? 0L : resolvedTrack.id;
        final AudioTagger.Tags tags = tagsFor(title, artist, resolvedTrack, null, null, 0, targetUrl);
        setProgressValue(null);
        setBusy(true, "正在连接音源服务…");
        prepareNewTask();
        final int task = ++taskSeq;
        SoundCloudDownloader.resetPrompt();
        executor.execute(() -> {
            try {
                File dir = DownloadStore.dir(getContext(), DownloadStore.KIND_AUDIO);
                SoundCloudDownloadIndex index = SoundCloudDownloadIndex.get(getContext());
                String safeBase = index.resolveNonCollidingBaseName(dir, title, trackId, targetUrl, convert);
                final java.util.concurrent.atomic.AtomicInteger lastPct =
                        new java.util.concurrent.atomic.AtomicInteger(-1);
                final java.util.concurrent.atomic.AtomicLong lastDone =
                        new java.util.concurrent.atomic.AtomicLong(0L);
                final java.util.concurrent.atomic.AtomicLong lastTotal =
                        new java.util.concurrent.atomic.AtomicLong(-1L);
                final java.util.concurrent.atomic.AtomicLong lastSpeed =
                        new java.util.concurrent.atomic.AtomicLong(0L);
                SoundCloudDownloader.DownloadResult dlRes = SoundCloudDownloader.downloadWithResult(
                        activity(), targetUrl, lucidaFormat, dir, safeBase, tags,
                        new SoundCloudDownloader.Progress() {
                            @Override
                            public void onStatus(String text) {
                                main.post(() -> {
                                    if (task != taskSeq || cancelRequested.get()) {
                                        return;
                                    }
                                    statusView.setText(text);
                                });
                            }

                            @Override
                            public void onPercent(int percent) {
                                int p = Math.max(0, Math.min(100, percent));
                                lastPct.set(p);
                                main.post(() -> {
                                    if (task != taskSeq || cancelRequested.get()) {
                                        return;
                                    }
                                    setProgressValue(p);
                                    statusView.setText(SoundCloudDownloadStatus.formatSingleTransfer(
                                            p, lastDone.get(), lastTotal.get(), lastSpeed.get()));
                                });
                            }

                            @Override
                            public void onTransfer(long done, long totalBytes, long bytesPerSec) {
                                lastDone.set(done);
                                lastTotal.set(totalBytes);
                                lastSpeed.set(bytesPerSec);
                                int p = totalBytes > 0L
                                        ? (int) Math.min(100L, done * 100L / totalBytes)
                                        : lastPct.get();
                                main.post(() -> {
                                    if (task != taskSeq || cancelRequested.get()) {
                                        return;
                                    }
                                    if (p >= 0) {
                                        setProgressValue(p);
                                    }
                                    statusView.setText(SoundCloudDownloadStatus.formatSingleTransfer(
                                            p, done, totalBytes, bytesPerSec));
                                });
                            }
                        }, cancelRequested, null);
                final boolean usedDirect = dlRes.directFallback;
                File downloaded = dlRes.file;
                File result = downloaded;
                if (convert) {
                    main.post(() -> {
                        if (task == taskSeq && !cancelRequested.get()) {
                            setProgressValue(null);
                            statusView.setText(R.string.sc_progress_convert);
                        }
                    });
                    File wav = new File(downloaded.getParentFile(),
                            stripExt(downloaded.getName()) + "-32bit.wav");
                    result = PcmWavConverter.toWav32(downloaded, wav,
                            text -> main.post(() -> {
                                if (task == taskSeq && !cancelRequested.get()) {
                                    statusView.setText(text);
                                }
                            }), cancelRequested);
                    if (!cancelRequested.get()) {
                        main.post(() -> {
                            if (task == taskSeq && !cancelRequested.get()) {
                                statusView.setText("正在写入 WAV 元数据…");
                            }
                        });
                        AudioTagger.write(result, tags);
                    }
                }
                final File finalFile = result;
                index.recordTrack(finalFile, trackId, targetUrl, "", lucidaFormat, convert, tags, usedDirect);
                DownloadStore.exportAsync(getContext(), DownloadStore.KIND_AUDIO, finalFile);
                main.post(() -> {
                    if (task != taskSeq) {
                        return;
                    }
                    downloadedTracks.clear();
                    downloadedTracks.add(new DownloadedTrack(
                            finalFile, title, artist, 1, targetUrl, trackId,
                            resolvedTrack == null ? "" : resolvedTrack.genre,
                            resolvedTrack == null ? "" : resolvedTrack.releaseDate, "", usedDirect));
                    localAudioCount = 1;
                    cachedTrackUrls.clear();
                    cachedTrackUrls.add(targetUrl);
                    directTrackUrls.clear();
                    if (usedDirect) {
                        directTrackUrls.add(targetUrl);
                    }
                    hideRetry();
                    updateActionLabels();
                    updateSingleTrackDurationLine(resolvedTrack);
                    String baseStatus = getContext().getString(convert
                            ? R.string.sc_status_convert_ok : R.string.sc_status_audio_ok,
                            finalFile.getName());
                    setBusy(false, usedDirect
                            ? baseStatus + "（本次走了声云直连低码率，可点「重下音频」再试 lucida）" : baseStatus);
                    markHandoffAvailable(true, false);
                });
            } catch (Exception e) {
                final boolean cancelled = cancelRequested.get();
                main.post(() -> {
                    if (task != taskSeq) {
                        return;
                    }
                    if (cancelled) {
                        setBusy(false, getContext().getString(R.string.sc_status_stopped));
                        hideRetry();
                        return;
                    }
                    setBusy(false, getContext().getString(R.string.sc_audio_failed,
                            messageOf(e)));
                    showRetry(this::downloadAudio);
                });
            }
        });
    }

    /** 批量下载 set 里已勾选的曲目：自动精准复用本地已下载曲目（所选全部已下载时执行重下），跨曲目复用 BatchSession 并标记直连降级。 */
    private void downloadSetAudio() {
        final SoundCloudSetClient.Set current = set;
        if (current == null || current.tracks.isEmpty()) {
            toast(getContext().getString(R.string.sc_set_empty));
            return;
        }
        final boolean convert = convertSwitch.isChecked();
        final String lucidaFormat = convert ? "m4a-aac-320" : selectedFormat;
        final int total = current.tracks.size();
        final int downloadable = Math.max(0, total - current.previewCount);
        if (downloadable == 0) {
            toast(getContext().getString(R.string.sc_status_set_all_preview, current.previewCount));
            return;
        }
        final List<SoundCloudSetClient.Track> targetTracks = new ArrayList<>();
        final List<Integer> targetTrackNos = new ArrayList<>();
        final boolean multiTrack = SoundCloudDownloadStatus.isMultiTrackSet(current);
        int orderCursor = 0;
        for (SoundCloudSetClient.Track item : current.tracks) {
            if (item.previewOnly) {
                continue;
            }
            orderCursor++;
            if (!multiTrack || selectedTrackUrls.contains(item.url)) {
                targetTracks.add(item);
                targetTrackNos.add(orderCursor);
            }
        }
        if (targetTracks.isEmpty()) {
            toast("请先展开曲目列表勾选至少一首曲目");
            return;
        }
        final int targetCount = targetTracks.size();
        final boolean isFullSet = targetCount == downloadable;
        if (isFullSet && (current.unavailableCount > 0 || current.previewCount > 0)) {
            toast(getContext().getString(R.string.sc_status_set_filtered,
                    total, current.unavailableCount, current.previewCount, downloadable));
        }
        prepareNewTask();
        SoundCloudDownloader.resetPrompt();
        setProgressValue(0);
        setBusy(true, getContext().getString(R.string.sc_progress_set, 0, targetCount, 0));
        final int task = ++taskSeq;
        executor.execute(() -> {
            File dir = DownloadStore.dir(getContext(), DownloadStore.KIND_AUDIO);
            SoundCloudDownloadIndex index = SoundCloudDownloadIndex.get(getContext());
            java.util.Map<String, SoundCloudDownloadIndex.TrackEntry> cachedByUrl = new java.util.HashMap<>();
            for (SoundCloudSetClient.Track item : current.tracks) {
                if (item.previewOnly) {
                    continue;
                }
                SoundCloudDownloadIndex.TrackEntry hit =
                        index.findTrack(item.id, item.url, lucidaFormat, convert, dir);
                if (hit != null && hit.file().isFile()) {
                    cachedByUrl.put(item.url, hit);
                }
            }
            int cachedInTargets = 0;
            for (SoundCloudSetClient.Track item : targetTracks) {
                if (cachedByUrl.containsKey(item.url)) {
                    cachedInTargets++;
                }
            }
            boolean reuseCached = cachedInTargets > 0 && cachedInTargets < targetCount;

            List<DownloadedTrack> out = new ArrayList<>();
            List<FailedItem> failed = new ArrayList<>();
            int newlyDownloaded = 0;
            int reusedLocal = 0;
            boolean stopped = false;

            try (SoundCloudDownloader.BatchSession batchSession = new SoundCloudDownloader.BatchSession()) {
                for (int i = 0; i < targetCount; i++) {
                    if (stopRequested || cancelRequested.get()) {
                        stopped = true;
                        break;
                    }
                    final SoundCloudSetClient.Track item = targetTracks.get(i);
                    final int albumTrackNo = targetTrackNos.get(i);
                    final int stepIdx = i + 1;
                    final String trackTitle = titleOf(item.title, item.url);
                    final SoundCloudDownloadIndex.TrackEntry cachedHit =
                            reuseCached ? cachedByUrl.get(item.url) : null;
                    if (cachedHit != null && cachedHit.file().isFile()) {
                        reusedLocal++;
                        out.add(new DownloadedTrack(
                                cachedHit.file(),
                                TextUtils.isEmpty(item.title) ? trackTitle : item.title,
                                item.artist, albumTrackNo, item.url, item.id,
                                TextUtils.isEmpty(item.genre) ? current.genre : item.genre,
                                TextUtils.isEmpty(item.releaseDate) ? current.releaseDate : item.releaseDate,
                                current.title, cachedHit.directFallback));
                        final int doneNow = newlyDownloaded + reusedLocal;
                        final int reusedNow = reusedLocal;
                        final int failedNow = failed.size();
                        main.post(() -> {
                            if (task != taskSeq || cancelRequested.get()) {
                                return;
                            }
                            setProgressValue(Math.min(100, stepIdx * 100 / targetCount));
                            statusView.setText(SoundCloudDownloadStatus.formatSetProgress(
                                    trackTitle, stepIdx, targetCount, "已存在本地，自动跳过",
                                    doneNow, reusedNow, failedNow));
                        });
                        continue;
                    }

                    final int doneBefore = newlyDownloaded + reusedLocal;
                    final int reusedBefore = reusedLocal;
                    final int failedBefore = failed.size();
                    main.post(() -> {
                        if (task != taskSeq || cancelRequested.get()) {
                            return;
                        }
                        setProgressValue(Math.min(99, (stepIdx - 1) * 100 / targetCount));
                        statusView.setText(SoundCloudDownloadStatus.formatSetProgress(
                                trackTitle, stepIdx, targetCount, "准备下载…",
                                doneBefore, reusedBefore, failedBefore));
                    });
                    try {
                        String desiredBase = String.format(Locale.CHINA, "%02d - %s", albumTrackNo, trackTitle);
                        String safeBase = index.resolveNonCollidingBaseName(
                                dir, desiredBase, item.id, item.url, convert);
                        AudioTagger.Tags tags = tagsFor(trackTitle, item.artist, null, current, item,
                                albumTrackNo, item.url);
                        final java.util.concurrent.atomic.AtomicInteger lastPct =
                                new java.util.concurrent.atomic.AtomicInteger(-1);
                        final java.util.concurrent.atomic.AtomicLong lastDone =
                                new java.util.concurrent.atomic.AtomicLong(0L);
                        final java.util.concurrent.atomic.AtomicLong lastTotal =
                                new java.util.concurrent.atomic.AtomicLong(-1L);
                        final java.util.concurrent.atomic.AtomicLong lastSpeed =
                                new java.util.concurrent.atomic.AtomicLong(0L);
                        SoundCloudDownloader.DownloadResult dlRes = SoundCloudDownloader.downloadWithResult(
                                activity(), item.url, lucidaFormat, dir, safeBase, tags,
                                new SoundCloudDownloader.Progress() {
                                    @Override
                                    public void onStatus(String text) {
                                        main.post(() -> {
                                            if (task != taskSeq || cancelRequested.get()) {
                                                return;
                                            }
                                            statusView.setText(SoundCloudDownloadStatus.formatSetProgress(
                                                    trackTitle, stepIdx, targetCount, text,
                                                    doneBefore, reusedBefore, failedBefore));
                                        });
                                    }

                                    @Override
                                    public void onPercent(int percent) {
                                        int p = Math.max(0, Math.min(100, percent));
                                        lastPct.set(p);
                                        main.post(() -> {
                                            if (task != taskSeq || cancelRequested.get()) {
                                                return;
                                            }
                                            int combined = Math.min(100,
                                                    ((stepIdx - 1) * 100 + p) / targetCount);
                                            setProgressValue(combined);
                                            String detail = SoundCloudDownloadStatus.formatTransferDetail(
                                                    p, lastDone.get(), lastTotal.get(), lastSpeed.get());
                                            statusView.setText(SoundCloudDownloadStatus.formatSetProgress(
                                                    trackTitle, stepIdx, targetCount, "下载中 " + detail,
                                                    doneBefore, reusedBefore, failedBefore));
                                        });
                                    }

                                    @Override
                                    public void onTransfer(long done, long totalBytes, long bytesPerSec) {
                                        lastDone.set(done);
                                        lastTotal.set(totalBytes);
                                        lastSpeed.set(bytesPerSec);
                                        int p = totalBytes > 0L
                                                ? (int) Math.min(100L, done * 100L / totalBytes)
                                                : lastPct.get();
                                        main.post(() -> {
                                            if (task != taskSeq || cancelRequested.get()) {
                                                return;
                                            }
                                            if (p >= 0) {
                                                int combined = Math.min(100,
                                                        ((stepIdx - 1) * 100 + p) / targetCount);
                                                setProgressValue(combined);
                                            }
                                            String detail = SoundCloudDownloadStatus.formatTransferDetail(
                                                    p, done, totalBytes, bytesPerSec);
                                            statusView.setText(SoundCloudDownloadStatus.formatSetProgress(
                                                    trackTitle, stepIdx, targetCount, "下载中 " + detail,
                                                    doneBefore, reusedBefore, failedBefore));
                                        });
                                    }
                                }, cancelRequested, batchSession);
                        final boolean usedDirect = dlRes.directFallback;
                        File downloaded = dlRes.file;
                        File result = downloaded;
                        if (convert) {
                            main.post(() -> {
                                if (task == taskSeq && !cancelRequested.get()) {
                                    statusView.setText(SoundCloudDownloadStatus.formatSetProgress(
                                            trackTitle, stepIdx, targetCount, "正在解码音频…",
                                            doneBefore, reusedBefore, failedBefore));
                                }
                            });
                            File wav = new File(downloaded.getParentFile(),
                                    stripExt(downloaded.getName()) + "-32bit.wav");
                            result = PcmWavConverter.toWav32(downloaded, wav,
                                    text -> main.post(() -> {
                                        if (task == taskSeq && !cancelRequested.get()) {
                                            statusView.setText(SoundCloudDownloadStatus.formatSetProgress(
                                                    trackTitle, stepIdx, targetCount, text,
                                                    doneBefore, reusedBefore, failedBefore));
                                        }
                                    }), cancelRequested);
                            if (!cancelRequested.get()) {
                                main.post(() -> {
                                    if (task == taskSeq && !cancelRequested.get()) {
                                        statusView.setText(SoundCloudDownloadStatus.formatSetProgress(
                                                trackTitle, stepIdx, targetCount, "正在写入 WAV 元数据…",
                                                doneBefore, reusedBefore, failedBefore));
                                    }
                                });
                                AudioTagger.write(result, tags);
                            }
                        }
                        if (cancelRequested.get() || stopRequested) {
                            stopped = true;
                            break;
                        }
                        index.recordTrack(result, item.id, item.url, current.url,
                                lucidaFormat, convert, tags, usedDirect);
                        newlyDownloaded++;
                        out.add(new DownloadedTrack(
                                result,
                                TextUtils.isEmpty(item.title) ? trackTitle : item.title,
                                item.artist, albumTrackNo, item.url, item.id,
                                TextUtils.isEmpty(item.genre) ? current.genre : item.genre,
                                TextUtils.isEmpty(item.releaseDate) ? current.releaseDate : item.releaseDate,
                                current.title, usedDirect));
                        DownloadStore.exportAsync(getContext(), DownloadStore.KIND_AUDIO, result);
                    } catch (Exception e) {
                        if (stopRequested || cancelRequested.get()) {
                            stopped = true;
                            break;
                        }
                        failed.add(new FailedItem(item, compactError(e)));
                    }
                }
            }
            final int failedCount = failed.size();
            final int previewSkipped = isFullSet ? current.previewCount : 0;
            final int newlyCount = newlyDownloaded;
            final int reusedCount = reusedLocal;
            final int remaining = Math.max(0, targetCount - (newlyCount + reusedCount + failedCount));
            final boolean wasStopped = stopped;
            java.util.Map<String, DownloadedTrack> mergedByUrl = new java.util.LinkedHashMap<>();
            int posAll = 0;
            for (SoundCloudSetClient.Track item : current.tracks) {
                if (item.previewOnly) {
                    continue;
                }
                posAll++;
                SoundCloudDownloadIndex.TrackEntry hit = cachedByUrl.get(item.url);
                if (hit != null && hit.file().isFile()) {
                    mergedByUrl.put(item.url, new DownloadedTrack(
                            hit.file(),
                            TextUtils.isEmpty(item.title) ? titleOf(item.title, item.url) : item.title,
                            item.artist, posAll, item.url, item.id,
                            TextUtils.isEmpty(item.genre) ? current.genre : item.genre,
                            TextUtils.isEmpty(item.releaseDate) ? current.releaseDate : item.releaseDate,
                            current.title, hit.directFallback));
                }
            }
            for (DownloadedTrack d : out) {
                mergedByUrl.put(d.trackUrl, d);
            }
            final List<DownloadedTrack> allReady = new ArrayList<>(mergedByUrl.values());
            java.util.Collections.sort(allReady, (a, b) -> Integer.compare(a.trackNo, b.trackNo));
            int batchDirect = 0;
            for (DownloadedTrack d : out) {
                if (d.directFallback) {
                    batchDirect++;
                }
            }
            final int batchDirectCount = batchDirect;
            main.post(() -> {
                if (task != taskSeq) {
                    return;
                }
                downloadedTracks.clear();
                downloadedTracks.addAll(allReady);
                syncTrackCacheAndDirectLists(current);
                failedTracks.clear();
                failedTracks.addAll(failed);
                renderFailures();
                renderDirectWarning();
                renderTrackPicker();
                hideRetry();
                updateActionLabels();
                String summary = SoundCloudDownloadStatus.formatSetSummary(
                        out.size(), newlyCount, reusedCount, failedCount,
                        previewSkipped, wasStopped, remaining, batchDirectCount);
                setBusy(false, summary);
                if (!wasStopped && out.isEmpty() && failedCount > 0) {
                    showRetry(this::downloadSetAudio);
                }
                if (!handoffTracksSnapshot().isEmpty()) {
                    markHandoffAvailable(true, false);
                }
            });
        });
    }

    private List<DownloadedTrack> handoffTracksSnapshot() {
        return SoundCloudDownloadStatus.filterSelectedHandoff(
                downloadedTracks,
                SoundCloudDownloadStatus.isMultiTrackSet(set),
                selectedTrackUrls,
                item -> item.trackUrl);
    }

    private String resolvedAlbumTitle() {
        if (set != null && !TextUtils.isEmpty(set.title)) {
            return set.title.trim();
        }
        if (track != null && !TextUtils.isEmpty(track.title)) {
            return track.title.trim();
        }
        return "";
    }

    private String resolvedReleaseDate() {
        String raw = "";
        if (set != null) {
            raw = set.releaseDate;
            if (TextUtils.isEmpty(raw)) {
                for (SoundCloudSetClient.Track t : set.tracks) {
                    if (!TextUtils.isEmpty(t.releaseDate)) {
                        raw = t.releaseDate;
                        break;
                    }
                }
            }
        } else if (track != null) {
            raw = track.releaseDate;
        }
        return SoundCloudDownloadStatus.normalizeDateOnly(raw);
    }

    private boolean isMultiTrackIntro() {
        return set != null && set.tracks.size() > 1;
    }

    private String resolvedDescription() {
        if (set != null) {
            if (set.tracks.size() <= 1) {
                if (!TextUtils.isEmpty(set.description)) {
                    return set.description;
                }
                if (!set.tracks.isEmpty() && !TextUtils.isEmpty(set.tracks.get(0).description)) {
                    return set.tracks.get(0).description;
                }
                return "";
            }
            return set.description == null ? "" : set.description;
        }
        return track != null && track.description != null ? track.description : "";
    }

    private void transferToAlbum() {
        List<DownloadedTrack> readyTracks = handoffTracksSnapshot();
        boolean hasAudio = !readyTracks.isEmpty();
        boolean hasCover = coverFile != null && coverFile.isFile();
        boolean hasSource = !TextUtils.isEmpty(currentUrl());
        String resolvedTitle = resolvedAlbumTitle();
        String resolvedDate = resolvedReleaseDate();
        String resolvedDesc = resolvedDescription();
        boolean hasTitle = !TextUtils.isEmpty(resolvedTitle);
        boolean hasDate = !TextUtils.isEmpty(resolvedDate);
        boolean hasDesc = !TextUtils.isEmpty(resolvedDesc);
        boolean wantAudio = handoffAudio.isChecked() && hasAudio;
        boolean wantCover = handoffCover.isChecked() && hasCover;
        boolean wantSource = handoffSource.isChecked() && hasSource;
        boolean wantTitle = handoffAlbumTitle.isChecked() && hasTitle;
        boolean wantDate = handoffReleaseDate.isChecked() && hasDate;
        boolean wantDesc = handoffIntro.isChecked() && hasDesc;
        if (!wantAudio && !wantCover && !wantSource && !wantTitle && !wantDate && !wantDesc) {
            toast(getContext().getString(R.string.sc_handoff_none));
            return;
        }
        List<TransferStash.Track> tracks = new ArrayList<>();
        if (wantAudio) {
            for (DownloadedTrack item : readyTracks) {
                tracks.add(new TransferStash.Track(item.file, item.title, item.artist,
                        item.album, item.genre, item.releaseDate, item.trackNo,
                        item.trackUrl, item.trackId));
            }
        }
        String albumArtist = set != null ? set.artist : (track != null ? track.artist : "");
        String genre = set != null ? set.genre : (track != null ? track.genre : "");
        TransferStash.put(tracks, wantCover ? coverFile : null,
                wantSource ? currentUrl() : "",
                wantTitle ? resolvedTitle : "",
                albumArtist,
                wantDate ? resolvedDate : "",
                genre,
                wantDesc ? resolvedDesc : "");
        if (handoffListener != null) {
            handoffListener.onTransferToAlbum();
        }
    }

    /** 勾选项与已下载文件/已解析元数据联动：内容不存在时禁用并取消勾选。 */
    private void updateHandoff() {
        List<DownloadedTrack> readyTracks = handoffTracksSnapshot();
        boolean hasAudio = !readyTracks.isEmpty();
        boolean hasCover = coverFile != null && coverFile.isFile();
        boolean hasSource = !TextUtils.isEmpty(currentUrl());
        String resolvedTitle = resolvedAlbumTitle();
        String resolvedDate = resolvedReleaseDate();
        String resolvedDesc = resolvedDescription();
        boolean hasTitle = !TextUtils.isEmpty(resolvedTitle);
        boolean hasDate = !TextUtils.isEmpty(resolvedDate);
        boolean hasDesc = !TextUtils.isEmpty(resolvedDesc);

        String audioHandoffLabel;
        if (hasAudio) {
            audioHandoffLabel = getContext().getString(R.string.sc_handoff_audio)
                    + "（已就绪 " + readyTracks.size() + " 首）";
        } else if (SoundCloudDownloadStatus.isMultiTrackSet(set) && localAudioCount > 0) {
            audioHandoffLabel = getContext().getString(R.string.sc_handoff_audio)
                    + "（" + getContext().getString(R.string.sc_handoff_audio_selected_not_ready) + "）";
        } else {
            audioHandoffLabel = getContext().getString(R.string.sc_handoff_audio);
        }
        handoffAudio.setText(audioHandoffLabel);
        String titleBase = getContext().getString(R.string.sc_handoff_album_title);
        handoffAlbumTitle.setText(hasTitle
                ? titleBase + "（" + SoundCloudDownloadStatus.compactTitle(resolvedTitle, 20) + "）"
                : titleBase);
        String dateBase = getContext().getString(R.string.sc_handoff_release_date);
        handoffReleaseDate.setText(hasDate ? dateBase + "（" + resolvedDate + "）" : dateBase);
        String introBase = getContext().getString(isMultiTrackIntro()
                ? R.string.sc_handoff_intro_album : R.string.sc_handoff_intro_single);
        handoffIntro.setText(hasDesc
                ? introBase + "（" + SoundCloudDownloadStatus.compactTitle(resolvedDesc, 18) + "）"
                : introBase);

        handoffAudio.setEnabled(hasAudio && !busy);
        handoffCover.setEnabled(hasCover && !busy);
        handoffSource.setEnabled(hasSource && !busy);
        handoffAlbumTitle.setEnabled(hasTitle && !busy);
        handoffReleaseDate.setEnabled(hasDate && !busy);
        handoffIntro.setEnabled(hasDesc && !busy);
        if (!hasAudio) {
            handoffAudio.setChecked(false);
        }
        if (!hasCover) {
            handoffCover.setChecked(false);
        }
        if (!hasSource) {
            handoffSource.setChecked(false);
        }
        if (!hasTitle) {
            handoffAlbumTitle.setChecked(false);
        }
        if (!hasDate) {
            handoffReleaseDate.setChecked(false);
        }
        if (!hasDesc) {
            handoffIntro.setChecked(false);
        }
        boolean canTransfer = (hasAudio && handoffAudio.isChecked())
                || (hasCover && handoffCover.isChecked())
                || (hasSource && handoffSource.isChecked())
                || (hasTitle && handoffAlbumTitle.isChecked())
                || (hasDate && handoffReleaseDate.isChecked())
                || (hasDesc && handoffIntro.isChecked());
        handoffButton.setEnabled(!busy && canTransfer);
    }

    /** 新文件下载完成后恢复默认勾选，保证「下载完即可传入」。 */
    private void markHandoffAvailable(boolean audio, boolean cover) {
        if (audio) {
            userUncheckedAudio = false;
            syncingHandoffCheck = true;
            handoffAudio.setChecked(true);
            syncingHandoffCheck = false;
        }
        if (cover) {
            handoffCover.setChecked(true);
        }
        updateHandoff();
    }

    private void setBusy(boolean value, String status) {
        audioBusy = value;
        syncBusyUi(status);
    }

    private void setProgressValue(@Nullable Integer percent) {
        if (progress == null) {
            return;
        }
        if (percent == null) {
            if (!progress.isIndeterminate()) {
                boolean wasVisible = progress.getVisibility() == View.VISIBLE;
                progress.setVisibility(View.INVISIBLE);
                progress.setIndeterminate(true);
                if (wasVisible) {
                    progress.show();
                }
            }
        } else {
            int clamped = Math.max(0, Math.min(100, percent));
            progress.setProgressCompat(clamped, true);
        }
    }

    private void syncBusyUi(String status) {
        boolean anyBusy = resolvingBusy || coverBusy || audioBusy;
        busy = anyBusy;
        if (anyBusy) {
            progress.show();
        } else {
            progress.hide();
        }
        coverButton.setEnabled(!coverBusy && !audioBusy);
        audioButton.setEnabled(!audioBusy && !coverBusy);
        formatInput.setEnabled(!audioBusy && !coverBusy);
        convertSwitch.setEnabled(!audioBusy && !coverBusy);
        if (anyBusy) {
            retryAction = null;
            MotionManager.animateVisibility(getContext(), retryButton, false);
            MotionManager.animateVisibility(getContext(), stopButton, true);
        } else {
            MotionManager.animateVisibility(getContext(), stopButton, false);
        }
        if (!TextUtils.isEmpty(status)) {
            statusView.setText(status);
        }
        renderFailures();
        renderDirectWarning();
        renderTrackPicker();
        updateActionLabels();
        updateHandoff();
    }

    /** 出错时同时给出「停止」「重试」两个选择（任务已中断，停止仅收起提示并复位状态）。 */
    private void showRetry(Runnable action) {
        retryAction = action;
        MotionManager.animateVisibility(getContext(), retryButton, true);
        MotionManager.animateVisibility(getContext(), stopButton, true);
    }

    private void hideRetry() {
        retryAction = null;
        MotionManager.animateVisibility(getContext(), retryButton, false);
        MotionManager.animateVisibility(getContext(), stopButton, false);
    }

    /** 用户点按「停止」：立刻取消当前解析/封面/音频通道，批量任务在当前曲目结束处退出。 */
    private void requestStop() {
        stopRequested = true;
        cancelRequested.set(true);
        if (resolvingBusy) {
            resolveSeq++;
            if (resolveFuture != null) {
                resolveFuture.cancel(true);
                resolveFuture = null;
            }
            resolvingBusy = false;
        }
        if (coverBusy) {
            coverSeq++;
            if (coverFuture != null) {
                coverFuture.cancel(true);
                coverFuture = null;
            }
            coverBusy = false;
        }
        hideRetry();
        syncBusyUi(getContext().getString(audioBusy
                ? R.string.sc_status_stopping : R.string.sc_status_stopped));
    }

    /** 点击「重试」/开始新一轮任务时复位停止标记与失败清单。 */
    private void prepareNewTask() {
        stopRequested = false;
        cancelRequested.set(false);
        failedTracks.clear();
        renderFailures();
    }

    /**
     * 页面被移出窗口（切换底部导航 / Activity 销毁）：取消下载并关掉浏览器兜底通道，
     * 避免 WebView + Dialog 一直挂在窗口上直到超时。
     */
    @Override
    protected void onDetachedFromWindow() {
        resolveSeq++;
        coverSeq++;
        if (resolveFuture != null) {
            resolveFuture.cancel(true);
        }
        if (coverFuture != null) {
            coverFuture.cancel(true);
        }
        cancelRequested.set(true);
        stopRequested = true;
        LucidaBrowser.closeAll();
        super.onDetachedFromWindow();
    }

    /** 渲染批量下载的失败清单：支持一键重试全部失败，每行展示曲名、失败原因与单独重下按钮。 */
    private android.graphics.Typeface displayTypeface;
    private android.graphics.Typeface displayMediumTypeface;
    private boolean displayFontLoaded;

    @Nullable
    private android.graphics.Typeface displayFont() {
        if (!displayFontLoaded) {
            displayFontLoaded = true;
            try {
                displayTypeface = androidx.core.content.res.ResourcesCompat.getFont(
                        getContext(), R.font.app_display);
                if (displayTypeface != null) {
                    if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.P) {
                        displayMediumTypeface = android.graphics.Typeface.create(
                                displayTypeface, 500, false);
                    } else {
                        displayMediumTypeface = android.graphics.Typeface.create(
                                displayTypeface, android.graphics.Typeface.BOLD);
                    }
                }
            } catch (Exception ignored) {
                displayTypeface = null;
                displayMediumTypeface = null;
            }
        }
        return displayTypeface;
    }

    @Nullable
    private android.graphics.Typeface displayMediumFont() {
        displayFont();
        return displayMediumTypeface != null ? displayMediumTypeface : displayTypeface;
    }

    private android.graphics.drawable.GradientDrawable createPillDrawable(int fillColor, int radiusDp) {
        android.graphics.drawable.GradientDrawable gd = new android.graphics.drawable.GradientDrawable();
        gd.setShape(android.graphics.drawable.GradientDrawable.RECTANGLE);
        gd.setCornerRadius(dp(radiusDp));
        gd.setColor(fillColor);
        return gd;
    }

    private android.graphics.drawable.Drawable createRipplePillDrawable(int fillColor, int rippleColor, int radiusDp) {
        android.graphics.drawable.GradientDrawable content = createPillDrawable(fillColor, radiusDp);
        android.graphics.drawable.GradientDrawable mask = createPillDrawable(android.graphics.Color.WHITE, radiusDp);
        return new android.graphics.drawable.RippleDrawable(
                android.content.res.ColorStateList.valueOf(rippleColor), content, mask);
    }

    private static void applySystemMediumTypeface(TextView view) {
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.P) {
            view.setTypeface(android.graphics.Typeface.create(
                    android.graphics.Typeface.DEFAULT, 500, false));
        } else {
            view.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        }
    }

    private TextView createCompactPillButton(CharSequence text, int fillColor, int textColor,
                                             int rippleColor, boolean enabled, Runnable onClick) {
        TextView btn = new TextView(getContext());
        btn.setText(text);
        btn.setTextSize(12f);
        btn.setTextColor(textColor);
        applySystemMediumTypeface(btn);
        btn.setGravity(Gravity.CENTER);
        btn.setMaxLines(1);
        btn.setSingleLine(true);
        btn.setPadding(dp(12), dp(6), dp(12), dp(6));
        btn.setMinHeight(dp(34));
        btn.setBackground(createRipplePillDrawable(fillColor, rippleColor, 999));
        btn.setEnabled(enabled);
        btn.setAlpha(enabled ? 1f : 0.45f);
        btn.setClickable(enabled);
        btn.setFocusable(enabled);
        btn.setOnClickListener(v -> {
            if (!btn.isEnabled()) {
                return;
            }
            HapticsManager.tap(v);
            onClick.run();
        });
        return btn;
    }

    private void renderFailures() {
        if (failureList == null) {
            return;
        }
        failureList.removeAllViews();
        if (failedTracks.isEmpty()) {
            failureList.setVisibility(View.GONE);
            return;
        }
        failureList.setVisibility(View.VISIBLE);
        LinearLayout header = new LinearLayout(getContext());
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        TextView title = new TextView(getContext());
        title.setText(R.string.sc_failures_title);
        title.setTextAppearance(com.google.android.material.R.style.TextAppearance_Material3_TitleSmall);
        header.addView(title, new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        if (failedTracks.size() > 1) {
            MaterialButton retryAll = new MaterialButton(getContext());
            retryAll.setText(getContext().getString(R.string.sc_failure_retry_all, failedTracks.size()));
            retryAll.setTextColor(com.google.android.material.color.MaterialColors.getColor(
                    retryAll, androidx.appcompat.R.attr.colorError));
            retryAll.setBackgroundColor(android.graphics.Color.TRANSPARENT);
            retryAll.setMinHeight(dp(44));
            retryAll.setEnabled(!busy);
            retryAll.setOnClickListener(v -> {
                HapticsManager.tap(v);
                retryAllFailedTracks();
            });
            header.addView(retryAll);
        }
        failureList.addView(header);
        int errorColor = com.google.android.material.color.MaterialColors.getColor(
                failureList, androidx.appcompat.R.attr.colorError);
        android.graphics.Typeface df = displayFont();
        for (final FailedItem failure : new ArrayList<>(failedTracks)) {
            LinearLayout row = new LinearLayout(getContext());
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(0, dp(4), 0, dp(4));

            LinearLayout col = new LinearLayout(getContext());
            col.setOrientation(LinearLayout.VERTICAL);

            TextView name = new TextView(getContext());
            name.setText(TextUtils.isEmpty(failure.track.title)
                    ? failure.track.url : failure.track.title);
            name.setTextAppearance(R.style.TextAppearance_ClassicWiki_Supporting);
            if (df != null) {
                name.setTypeface(df);
            }
            name.setMaxLines(2);
            name.setEllipsize(TextUtils.TruncateAt.END);
            col.addView(name);

            if (!TextUtils.isEmpty(failure.reason)) {
                TextView reason = new TextView(getContext());
                reason.setText(failure.reason);
                reason.setTextSize(12f);
                reason.setTextColor(errorColor);
                reason.setMaxLines(2);
                reason.setEllipsize(TextUtils.TruncateAt.END);
                col.addView(reason);
            }
            row.addView(col, new LinearLayout.LayoutParams(0,
                    LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

            MaterialButton retry = new MaterialButton(getContext());
            retry.setText(R.string.sc_failure_retry);
            retry.setTextColor(com.google.android.material.color.MaterialColors.getColor(
                    retry, androidx.appcompat.R.attr.colorPrimary));
            retry.setBackgroundColor(android.graphics.Color.TRANSPARENT);
            retry.setMinHeight(dp(48));
            retry.setEnabled(!busy);
            retry.setOnClickListener(v -> {
                HapticsManager.tap(v);
                retryFailedTrack(failure.track);
            });
            row.addView(retry);
            failureList.addView(row);
        }
    }

    private void retryFailedTrack(final SoundCloudSetClient.Track item) {
        if (item == null) {
            return;
        }
        retryFailedTracks(java.util.Collections.singletonList(item));
    }

    private void retryAllFailedTracks() {
        List<SoundCloudSetClient.Track> targets = new ArrayList<>();
        for (FailedItem f : failedTracks) {
            targets.add(f.track);
        }
        retryFailedTracks(targets);
    }

    /** 单首或批量重下失败曲目：复用 BatchSession、保留原曲序命名并按原曲序写回已下载列表。 */
    private void retryFailedTracks(final List<SoundCloudSetClient.Track> targets) {
        if (busy || targets == null || targets.isEmpty()) {
            return;
        }
        final boolean convert = convertSwitch.isChecked();
        final String lucidaFormat = convert ? "m4a-aac-320" : selectedFormat;
        final SoundCloudSetClient.Set current = set;
        final int total = targets.size();
        stopRequested = false;
        cancelRequested.set(false);
        final int task = ++taskSeq;
        SoundCloudDownloader.resetPrompt();
        setProgressValue(0);
        setBusy(true, SoundCloudDownloadStatus.formatSetProgress(
                titleOf(targets.get(0).title, targets.get(0).url), 1, total, "准备重试…", 0, 0, 0));
        executor.execute(() -> {
            File dir = DownloadStore.dir(getContext(), DownloadStore.KIND_AUDIO);
            SoundCloudDownloadIndex index = SoundCloudDownloadIndex.get(getContext());
            List<DownloadedTrack> succeeded = new ArrayList<>();
            java.util.Map<SoundCloudSetClient.Track, String> stillFailed = new java.util.LinkedHashMap<>();
            boolean stopped = false;

            try (SoundCloudDownloader.BatchSession batchSession = new SoundCloudDownloader.BatchSession()) {
                for (int i = 0; i < total; i++) {
                    if (stopRequested || cancelRequested.get()) {
                        stopped = true;
                        break;
                    }
                    final SoundCloudSetClient.Track item = targets.get(i);
                    final int idx = i + 1;
                    final String trackTitle = titleOf(item.title, item.url);
                    final int trackNo = trackOrderInSet(current, item);
                    final int doneBefore = succeeded.size();
                    final int failedBefore = stillFailed.size();
                    main.post(() -> {
                        if (task != taskSeq || cancelRequested.get()) {
                            return;
                        }
                        setProgressValue(Math.min(99, (idx - 1) * 100 / total));
                        statusView.setText(SoundCloudDownloadStatus.formatSetProgress(
                                trackTitle, idx, total, "准备重试…", doneBefore, 0, failedBefore));
                    });
                    try {
                        String desiredBase = trackNo > 0
                                ? String.format(Locale.CHINA, "%02d - %s", trackNo, trackTitle)
                                : trackTitle;
                        String safeBase = index.resolveNonCollidingBaseName(
                                dir, desiredBase, item.id, item.url, convert);
                        AudioTagger.Tags tags = tagsFor(trackTitle, item.artist, null, current, item,
                                trackNo, item.url);
                        final java.util.concurrent.atomic.AtomicInteger lastPct =
                                new java.util.concurrent.atomic.AtomicInteger(-1);
                        final java.util.concurrent.atomic.AtomicLong lastDone =
                                new java.util.concurrent.atomic.AtomicLong(0L);
                        final java.util.concurrent.atomic.AtomicLong lastTotal =
                                new java.util.concurrent.atomic.AtomicLong(-1L);
                        final java.util.concurrent.atomic.AtomicLong lastSpeed =
                                new java.util.concurrent.atomic.AtomicLong(0L);
                        SoundCloudDownloader.DownloadResult dlRes = SoundCloudDownloader.downloadWithResult(
                                activity(), item.url, lucidaFormat, dir, safeBase, tags,
                                new SoundCloudDownloader.Progress() {
                                    @Override
                                    public void onStatus(String text) {
                                        main.post(() -> {
                                            if (task != taskSeq || cancelRequested.get()) {
                                                return;
                                            }
                                            statusView.setText(SoundCloudDownloadStatus.formatSetProgress(
                                                    trackTitle, idx, total, text,
                                                    doneBefore, 0, failedBefore));
                                        });
                                    }

                                    @Override
                                    public void onPercent(int percent) {
                                        int p = Math.max(0, Math.min(100, percent));
                                        lastPct.set(p);
                                        main.post(() -> {
                                            if (task != taskSeq || cancelRequested.get()) {
                                                return;
                                            }
                                            setProgressValue(Math.min(100, ((idx - 1) * 100 + p) / total));
                                            String detail = SoundCloudDownloadStatus.formatTransferDetail(
                                                    p, lastDone.get(), lastTotal.get(), lastSpeed.get());
                                            statusView.setText(SoundCloudDownloadStatus.formatSetProgress(
                                                    trackTitle, idx, total, "下载中 " + detail,
                                                    doneBefore, 0, failedBefore));
                                        });
                                    }

                                    @Override
                                    public void onTransfer(long done, long totalBytes, long bytesPerSec) {
                                        lastDone.set(done);
                                        lastTotal.set(totalBytes);
                                        lastSpeed.set(bytesPerSec);
                                        int p = totalBytes > 0L
                                                ? (int) Math.min(100L, done * 100L / totalBytes)
                                                : lastPct.get();
                                        main.post(() -> {
                                            if (task != taskSeq || cancelRequested.get()) {
                                                return;
                                            }
                                            if (p >= 0) {
                                                setProgressValue(Math.min(100, ((idx - 1) * 100 + p) / total));
                                            }
                                            String detail = SoundCloudDownloadStatus.formatTransferDetail(
                                                    p, done, totalBytes, bytesPerSec);
                                            statusView.setText(SoundCloudDownloadStatus.formatSetProgress(
                                                    trackTitle, idx, total, "下载中 " + detail,
                                                    doneBefore, 0, failedBefore));
                                        });
                                    }
                                }, cancelRequested, batchSession);
                        final boolean usedDirect = dlRes.directFallback;
                        File downloaded = dlRes.file;
                        File result = downloaded;
                        if (convert) {
                            main.post(() -> {
                                if (task == taskSeq && !cancelRequested.get()) {
                                    statusView.setText(SoundCloudDownloadStatus.formatSetProgress(
                                            trackTitle, idx, total, "正在解码音频…",
                                            doneBefore, 0, failedBefore));
                                }
                            });
                            File wav = new File(downloaded.getParentFile(),
                                    stripExt(downloaded.getName()) + "-32bit.wav");
                            result = PcmWavConverter.toWav32(downloaded, wav,
                                    text -> main.post(() -> {
                                        if (task == taskSeq && !cancelRequested.get()) {
                                            statusView.setText(SoundCloudDownloadStatus.formatSetProgress(
                                                    trackTitle, idx, total, text,
                                                    doneBefore, 0, failedBefore));
                                        }
                                    }), cancelRequested);
                            if (!cancelRequested.get()) {
                                main.post(() -> {
                                    if (task == taskSeq && !cancelRequested.get()) {
                                        statusView.setText(SoundCloudDownloadStatus.formatSetProgress(
                                                trackTitle, idx, total, "正在写入 WAV 元数据…",
                                                doneBefore, 0, failedBefore));
                                    }
                                });
                                AudioTagger.write(result, tags);
                            }
                        }
                        if (cancelRequested.get() || stopRequested) {
                            stopped = true;
                            break;
                        }
                        index.recordTrack(result, item.id, item.url,
                                current == null ? "" : current.url, lucidaFormat, convert, tags, usedDirect);
                        succeeded.add(new DownloadedTrack(
                                result,
                                TextUtils.isEmpty(item.title) ? trackTitle : item.title,
                                item.artist, trackNo, item.url, item.id,
                                TextUtils.isEmpty(item.genre) && current != null ? current.genre : item.genre,
                                TextUtils.isEmpty(item.releaseDate) && current != null
                                        ? current.releaseDate : item.releaseDate,
                                current == null ? "" : current.title, usedDirect));
                        DownloadStore.exportAsync(getContext(), DownloadStore.KIND_AUDIO, result);
                    } catch (Exception e) {
                        if (stopRequested || cancelRequested.get()) {
                            stopped = true;
                            break;
                        }
                        stillFailed.put(item, compactError(e));
                    }
                }
            }
            final boolean wasStopped = stopped;
            main.post(() -> {
                if (task != taskSeq) {
                    return;
                }
                if (!succeeded.isEmpty()) {
                    java.util.Map<String, DownloadedTrack> merged = new java.util.LinkedHashMap<>();
                    for (DownloadedTrack existing : downloadedTracks) {
                        String key = TextUtils.isEmpty(existing.trackUrl)
                                ? existing.file.getAbsolutePath() : existing.trackUrl;
                        merged.put(key, existing);
                    }
                    for (DownloadedTrack added : succeeded) {
                        String key = TextUtils.isEmpty(added.trackUrl)
                                ? added.file.getAbsolutePath() : added.trackUrl;
                        merged.put(key, added);
                    }
                    List<DownloadedTrack> sorted = new ArrayList<>(merged.values());
                    java.util.Collections.sort(sorted, (a, b) -> {
                        int na = a.trackNo > 0 ? a.trackNo : Integer.MAX_VALUE;
                        int nb = b.trackNo > 0 ? b.trackNo : Integer.MAX_VALUE;
                        return Integer.compare(na, nb);
                    });
                    downloadedTracks.clear();
                    downloadedTracks.addAll(sorted);
                    syncTrackCacheAndDirectLists(current);
                }
                java.util.Set<String> succeededUrls = new java.util.HashSet<>();
                int directNow = 0;
                for (DownloadedTrack d : succeeded) {
                    succeededUrls.add(d.trackUrl);
                    if (d.directFallback) {
                        directNow++;
                    }
                }
                List<SoundCloudDownloadStatus.FailedRecord> prevRecords = new ArrayList<>();
                for (FailedItem old : failedTracks) {
                    prevRecords.add(new SoundCloudDownloadStatus.FailedRecord(old.track, old.reason));
                }
                List<SoundCloudDownloadStatus.FailedRecord> mergedFailed =
                        SoundCloudDownloadStatus.mergeFailedRecords(
                                prevRecords, succeededUrls, stillFailed);
                failedTracks.clear();
                for (SoundCloudDownloadStatus.FailedRecord rec : mergedFailed) {
                    failedTracks.add(new FailedItem(rec.track, rec.reason));
                }
                hideRetry();
                updateActionLabels();
                String summary;
                if (wasStopped) {
                    summary = getContext().getString(R.string.sc_status_stopped);
                } else if (total == 1 && succeeded.size() == 1) {
                    String base = getContext().getString(convert
                            ? R.string.sc_status_convert_ok : R.string.sc_status_audio_ok,
                            succeeded.get(0).file.getName());
                    summary = succeeded.get(0).directFallback ? base + "（仍为声云直连低码率）" : base;
                } else if (total == 1 && !stillFailed.isEmpty()) {
                    summary = getContext().getString(R.string.sc_audio_failed,
                            stillFailed.values().iterator().next());
                } else if (failedTracks.isEmpty() && directNow > 0) {
                    summary = "重下完成 " + succeeded.size() + " 首，其中 " + directNow + " 首仍为声云直连（非所选音质）";
                } else if (failedTracks.isEmpty()) {
                    summary = "重试全部成功（共 " + succeeded.size() + " 首）";
                } else {
                    summary = "重试完成：成功 " + succeeded.size() + " 首，仍有 " + failedTracks.size() + " 首失败";
                }
                setBusy(false, summary);
                if (!wasStopped && succeeded.isEmpty() && targets.size() == 1) {
                    showRetry(() -> retryFailedTrack(targets.get(0)));
                } else if (!wasStopped && !failedTracks.isEmpty()) {
                    showRetry(this::retryAllFailedTracks);
                }
                if (!handoffTracksSnapshot().isEmpty()) {
                    markHandoffAvailable(true, false);
                }
            });
        });
    }

    private int trackOrderInSet(@Nullable SoundCloudSetClient.Set current,
                                SoundCloudSetClient.Track target) {
        if (current == null) {
            return 0;
        }
        int order = 0;
        for (SoundCloudSetClient.Track item : current.tracks) {
            if (item.previewOnly) {
                continue;
            }
            order++;
            if (item == target || (item.url != null && item.url.equals(target.url))) {
                return order;
            }
        }
        int idx = current.tracks.indexOf(target);
        return idx >= 0 ? idx + 1 : 0;
    }

    private void initDefaultSelectionForSet(SoundCloudSetClient.Set current, boolean reset) {
        java.util.Set<String> valid = new java.util.LinkedHashSet<>();
        for (SoundCloudSetClient.Track t : current.tracks) {
            if (!t.previewOnly) {
                valid.add(t.url);
            }
        }
        if (reset || selectedTrackUrls.isEmpty()) {
            selectedTrackUrls.clear();
            selectedTrackUrls.addAll(valid);
        } else {
            selectedTrackUrls.retainAll(valid);
            if (selectedTrackUrls.isEmpty()) {
                selectedTrackUrls.addAll(valid);
            }
        }
    }

    private void syncTrackCacheAndDirectLists(@Nullable SoundCloudSetClient.Set current) {
        localAudioCount = downloadedTracks.size();
        cachedTrackUrls.clear();
        directTrackUrls.clear();
        for (DownloadedTrack d : downloadedTracks) {
            if (!TextUtils.isEmpty(d.trackUrl)) {
                cachedTrackUrls.add(d.trackUrl);
                if (d.directFallback) {
                    directTrackUrls.add(d.trackUrl);
                }
            }
        }
        directFallbackTracks.clear();
        if (current != null) {
            int order = 0;
            for (SoundCloudSetClient.Track t : current.tracks) {
                if (t.previewOnly) {
                    continue;
                }
                order++;
                if (directTrackUrls.contains(t.url)) {
                    directFallbackTracks.add(new DirectItem(t, order));
                }
            }
        }
    }

    private void redownloadDirectFallbackTracks() {
        List<SoundCloudSetClient.Track> targets = new ArrayList<>();
        for (DirectItem item : directFallbackTracks) {
            targets.add(item.track);
        }
        retryFailedTracks(targets);
    }

    private void renderDirectWarning() {
        if (directWarningList == null) {
            return;
        }
        directWarningList.removeAllViews();
        if (busy || directFallbackTracks.isEmpty()) {
            directWarningList.setVisibility(View.GONE);
            return;
        }
        directWarningList.setVisibility(View.VISIBLE);
        int warnColor = com.google.android.material.color.MaterialColors.getColor(
                directWarningList, com.google.android.material.R.attr.colorTertiary);
        int warnContainer = androidx.core.graphics.ColorUtils.setAlphaComponent(warnColor, 28);
        int warnBtnFill = androidx.core.graphics.ColorUtils.setAlphaComponent(warnColor, 40);
        int warnRipple = androidx.core.graphics.ColorUtils.setAlphaComponent(warnColor, 64);
        int surfaceColor = com.google.android.material.color.MaterialColors.getColor(
                directWarningList, com.google.android.material.R.attr.colorOnSurface);
        int secondaryColor = com.google.android.material.color.MaterialColors.getColor(
                directWarningList, com.google.android.material.R.attr.colorOnSurfaceVariant);
        android.graphics.Typeface df = displayFont();

        LinearLayout box = new LinearLayout(getContext());
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(14), dp(12), dp(14), dp(12));
        box.setBackground(createPillDrawable(warnContainer, 16));

        TextView header = new TextView(getContext());
        header.setText(getContext().getString(R.string.sc_direct_warning_title));
        header.setTextColor(warnColor);
        header.setTextSize(13.5f);
        header.setTypeface(header.getTypeface(), android.graphics.Typeface.BOLD);
        box.addView(header);

        TextView desc = new TextView(getContext());
        desc.setText(getContext().getString(R.string.sc_direct_warning_desc, directFallbackTracks.size()));
        desc.setTextSize(12f);
        desc.setTextColor(secondaryColor);
        desc.setPadding(0, dp(3), 0, dp(8));
        box.addView(desc);

        TextView retryAll = createCompactPillButton(
                getContext().getString(R.string.sc_direct_retry_all, directFallbackTracks.size()),
                warnBtnFill, warnColor, warnRipple, !busy, this::redownloadDirectFallbackTracks);
        LinearLayout.LayoutParams retryAllLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        retryAllLp.bottomMargin = dp(6);
        box.addView(retryAll, retryAllLp);

        for (final DirectItem item : directFallbackTracks) {
            LinearLayout row = new LinearLayout(getContext());
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(0, dp(4), 0, dp(4));

            TextView name = new TextView(getContext());
            name.setText(item.trackNo + ". " + titleOf(item.track.title, item.track.url));
            name.setTextSize(13f);
            name.setTextColor(surfaceColor);
            if (df != null) {
                name.setTypeface(df);
            }
            name.setMaxLines(2);
            name.setEllipsize(TextUtils.TruncateAt.END);
            LinearLayout.LayoutParams nameLp = new LinearLayout.LayoutParams(
                    0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
            nameLp.setMarginEnd(dp(8));
            row.addView(name, nameLp);

            TextView retry = createCompactPillButton(
                    getContext().getString(R.string.sc_failure_retry),
                    warnBtnFill, warnColor, warnRipple, !busy, () -> retryFailedTrack(item.track));
            row.addView(retry);
            box.addView(row);
        }
        directWarningList.addView(box);
    }

    private void renderTrackPicker() {
        if (tracksCard == null) {
            return;
        }
        final SoundCloudSetClient.Set current = set;
        if (current == null || current.tracks.isEmpty()) {
            tracksCard.setVisibility(View.GONE);
            lastRenderedTracksExpanded = false;
            return;
        }
        tracksCard.setVisibility(View.VISIBLE);
        final boolean multiTrack = SoundCloudDownloadStatus.isMultiTrackSet(current);
        if (tracksTitleView != null) {
            tracksTitleView.setText(multiTrack ? R.string.sc_track_picker_title : R.string.sc_track_meta_title);
        }
        int downloadable = Math.max(0, current.tracks.size() - current.previewCount);
        int selected = 0;
        for (SoundCloudSetClient.Track t : current.tracks) {
            if (!t.previewOnly && selectedTrackUrls.contains(t.url)) {
                selected++;
            }
        }
        StringBuilder sum = new StringBuilder();
        if (multiTrack) {
            sum.append("已选 ").append(selected).append('/').append(downloadable).append(" 首");
        } else {
            sum.append(current.tracks.size()).append(" 首");
        }
        if (localAudioCount > 0) {
            sum.append(" · 本地已有 ").append(localAudioCount).append(" 首");
        }
        if (!directFallbackTracks.isEmpty()) {
            sum.append(" · 直连 ").append(directFallbackTracks.size()).append(" 首");
        }
        if (current.previewCount > 0) {
            sum.append(" · 仅试听 ").append(current.previewCount).append(" 首");
        }
        tracksSummaryView.setText(sum.toString());
        tracksToggleButton.setText(multiTrack
                ? (trackListExpanded ? R.string.sc_track_picker_collapse : R.string.sc_track_picker_expand)
                : (trackListExpanded ? R.string.sc_track_meta_collapse : R.string.sc_track_meta_expand));
        if (lastRenderedTracksExpanded != trackListExpanded) {
            lastRenderedTracksExpanded = trackListExpanded;
            MotionManager.animateVisibility(getContext(), tracksBody, trackListExpanded);
        } else {
            tracksBody.setVisibility(trackListExpanded ? View.VISIBLE : View.GONE);
        }
        if (!trackListExpanded) {
            return;
        }

        int primaryColor = com.google.android.material.color.MaterialColors.getColor(
                tracksListView, androidx.appcompat.R.attr.colorPrimary);
        int warnColor = com.google.android.material.color.MaterialColors.getColor(
                tracksListView, com.google.android.material.R.attr.colorTertiary);
        int secondaryColor = com.google.android.material.color.MaterialColors.getColor(
                tracksListView, com.google.android.material.R.attr.colorOnSurfaceVariant);
        int surfaceColor = com.google.android.material.color.MaterialColors.getColor(
                tracksListView, com.google.android.material.R.attr.colorOnSurface);
        int outlineVariant = com.google.android.material.color.MaterialColors.getColor(
                tracksListView, com.google.android.material.R.attr.colorOutlineVariant);
        int neutralChipFill = com.google.android.material.color.MaterialColors.getColor(
                tracksListView, com.google.android.material.R.attr.colorSurfaceContainerHighest);
        int tonalBtnFill = com.google.android.material.color.MaterialColors.getColor(
                tracksListView, com.google.android.material.R.attr.colorSecondaryContainer);
        int tonalBtnText = com.google.android.material.color.MaterialColors.getColor(
                tracksListView, com.google.android.material.R.attr.colorOnSecondaryContainer);
        boolean isNight = (getResources().getConfiguration().uiMode
                & android.content.res.Configuration.UI_MODE_NIGHT_MASK)
                == android.content.res.Configuration.UI_MODE_NIGHT_YES;
        int cachedAccent = isNight ? 0xFF6DD58C : 0xFF1B7F3A;
        int cachedFill = androidx.core.graphics.ColorUtils.setAlphaComponent(cachedAccent, isNight ? 52 : 34);
        int warnFill = androidx.core.graphics.ColorUtils.setAlphaComponent(warnColor, isNight ? 56 : 36);
        int primaryChipFill = androidx.core.graphics.ColorUtils.setAlphaComponent(primaryColor, isNight ? 56 : 34);
        int rippleNeutral = androidx.core.graphics.ColorUtils.setAlphaComponent(surfaceColor, 36);
        int ripplePrimary = androidx.core.graphics.ColorUtils.setAlphaComponent(primaryColor, 56);
        int rippleWarn = androidx.core.graphics.ColorUtils.setAlphaComponent(warnColor, 56);
        int dividerColor = androidx.core.graphics.ColorUtils.setAlphaComponent(outlineVariant, 128);

        tracksQuickBar.removeAllViews();
        View quickParent = tracksQuickBar.getParent() instanceof View
                ? (View) tracksQuickBar.getParent() : tracksQuickBar;
        quickParent.setVisibility(multiTrack ? View.VISIBLE : View.GONE);
        if (multiTrack) {
            addQuickSelectButton(R.string.sc_track_select_all, neutralChipFill, surfaceColor, rippleNeutral, () -> {
                selectedTrackUrls.clear();
                for (SoundCloudSetClient.Track t : current.tracks) {
                    if (!t.previewOnly) {
                        selectedTrackUrls.add(t.url);
                    }
                }
                onTrackSelectionChanged();
            });
            if (!directTrackUrls.isEmpty()) {
                addQuickSelectButton(R.string.sc_track_select_direct, warnFill, warnColor, rippleWarn, () -> {
                    selectedTrackUrls.clear();
                    for (SoundCloudSetClient.Track t : current.tracks) {
                        if (!t.previewOnly && directTrackUrls.contains(t.url)) {
                            selectedTrackUrls.add(t.url);
                        }
                    }
                    onTrackSelectionChanged();
                });
            }
            addQuickSelectButton(R.string.sc_track_select_invert, neutralChipFill, surfaceColor, rippleNeutral, () -> {
                java.util.Set<String> next = new java.util.LinkedHashSet<>();
                for (SoundCloudSetClient.Track t : current.tracks) {
                    if (!t.previewOnly && !selectedTrackUrls.contains(t.url)) {
                        next.add(t.url);
                    }
                }
                selectedTrackUrls.clear();
                selectedTrackUrls.addAll(next);
                onTrackSelectionChanged();
            });
            addQuickSelectButton(R.string.sc_track_select_clear, neutralChipFill, secondaryColor, rippleNeutral, () -> {
                selectedTrackUrls.clear();
                onTrackSelectionChanged();
            });
        }

        tracksListView.removeAllViews();
        TextView tvHint = new TextView(getContext());
        tvHint.setText(multiTrack ? R.string.sc_track_picker_hint : R.string.sc_track_single_hint);
        tvHint.setTextSize(11.5f);
        tvHint.setTextColor(secondaryColor);
        tvHint.setPadding(dp(2), 0, dp(2), dp(6));
        tracksListView.addView(tvHint);

        android.graphics.Typeface df = displayFont();
        android.graphics.Typeface dmf = displayMediumFont();
        android.util.TypedValue rippleVal = new android.util.TypedValue();
        boolean hasSelectableBg = getContext().getTheme().resolveAttribute(
                android.R.attr.selectableItemBackground, rippleVal, true);

        final int renderCount = Math.min(current.tracks.size(), Math.max(TRACK_PAGE_CHUNK, visibleTrackLimit));
        for (int i = 0; i < renderCount; i++) {
            if (i > 0) {
                View divider = new View(getContext());
                divider.setBackgroundColor(dividerColor);
                LinearLayout.LayoutParams divLp = new LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT, Math.max(1, dp(1)));
                divLp.setMarginStart(dp(4));
                divLp.setMarginEnd(dp(4));
                tracksListView.addView(divider, divLp);
            }
            final SoundCloudSetClient.Track item = current.tracks.get(i);
            final boolean isCached = cachedTrackUrls.contains(item.url);
            final boolean isDirect = directTrackUrls.contains(item.url);
            final boolean isSelected = !item.previewOnly && selectedTrackUrls.contains(item.url);

            LinearLayout row = new LinearLayout(getContext());
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(dp(2), dp(10), dp(2), dp(10));
            if (!item.previewOnly && hasSelectableBg) {
                row.setBackgroundResource(rippleVal.resourceId);
            }

            if (multiTrack) {
                MaterialCheckBox cb = new MaterialCheckBox(getContext());
                cb.setChecked(isSelected);
                cb.setEnabled(!item.previewOnly && !busy);
                cb.setClickable(false);
                cb.setFocusable(false);
                cb.setMinWidth(0);
                cb.setMinimumWidth(0);
                cb.setMinHeight(0);
                cb.setMinimumHeight(0);
                cb.setPadding(0, 0, 0, 0);
                LinearLayout.LayoutParams cbLp = new LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
                cbLp.setMarginEnd(dp(6));
                row.addView(cb, cbLp);
            }

            LinearLayout col = new LinearLayout(getContext());
            col.setOrientation(LinearLayout.VERTICAL);

            TextView tvTitle = new TextView(getContext());
            tvTitle.setText((i + 1) + ". " + titleOf(item.title, item.url));
            tvTitle.setTextSize(14f);
            tvTitle.setTextColor(item.previewOnly ? secondaryColor : surfaceColor);
            if (dmf != null) {
                tvTitle.setTypeface(dmf);
            } else {
                tvTitle.setTypeface(tvTitle.getTypeface(), android.graphics.Typeface.BOLD);
            }
            tvTitle.setLineSpacing(0f, 1.15f);
            tvTitle.setMaxLines(2);
            tvTitle.setEllipsize(TextUtils.TruncateAt.END);
            col.addView(tvTitle);

            String meta = SoundCloudDownloadStatus.formatTrackMetadata(
                    item.artist,
                    item.mainArtist,
                    item.durationMs,
                    TextUtils.isEmpty(item.releaseDate) ? current.releaseDate : item.releaseDate,
                    TextUtils.isEmpty(item.genre) ? current.genre : item.genre);
            if (!TextUtils.isEmpty(meta)) {
                TextView tvMeta = new TextView(getContext());
                tvMeta.setText(meta);
                tvMeta.setTextSize(12f);
                tvMeta.setTextColor(secondaryColor);
                if (df != null) {
                    tvMeta.setTypeface(df);
                }
                tvMeta.setLineSpacing(0f, 1.15f);
                tvMeta.setMaxLines(3);
                tvMeta.setEllipsize(TextUtils.TruncateAt.END);
                LinearLayout.LayoutParams metaLp = new LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
                metaLp.topMargin = dp(2);
                col.addView(tvMeta, metaLp);
            }
            String badge = null;
            int badgeTextColor = cachedAccent;
            int badgeBgColor = cachedFill;
            if (item.previewOnly) {
                badge = getContext().getString(R.string.sc_badge_preview_only);
                badgeTextColor = warnColor;
                badgeBgColor = warnFill;
            } else if (isDirect) {
                badge = getContext().getString(R.string.sc_badge_direct_fallback);
                badgeTextColor = warnColor;
                badgeBgColor = warnFill;
            } else if (isCached) {
                badge = getContext().getString(R.string.sc_badge_local_cached);
                badgeTextColor = cachedAccent;
                badgeBgColor = cachedFill;
            }
            boolean hasDesc = !TextUtils.isEmpty(item.description);
            if (badge != null || hasDesc) {
                LinearLayout badgeRow = new LinearLayout(getContext());
                badgeRow.setOrientation(LinearLayout.HORIZONTAL);
                LinearLayout.LayoutParams badgeRowLp = new LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
                badgeRowLp.topMargin = dp(5);
                if (badge != null) {
                    TextView tvBadge = new TextView(getContext());
                    tvBadge.setText(badge);
                    tvBadge.setTextSize(11f);
                    tvBadge.setTextColor(badgeTextColor);
                    applySystemMediumTypeface(tvBadge);
                    tvBadge.setPadding(dp(8), dp(2), dp(8), dp(2));
                    tvBadge.setBackground(createPillDrawable(badgeBgColor, 999));
                    LinearLayout.LayoutParams bLp = new LinearLayout.LayoutParams(
                            LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
                    if (hasDesc) bLp.setMarginEnd(dp(6));
                    badgeRow.addView(tvBadge, bLp);
                }
                if (hasDesc) {
                    TextView tvDescBadge = new TextView(getContext());
                    tvDescBadge.setText(R.string.sc_badge_has_desc);
                    tvDescBadge.setTextSize(11f);
                    tvDescBadge.setTextColor(primaryColor);
                    applySystemMediumTypeface(tvDescBadge);
                    tvDescBadge.setPadding(dp(8), dp(2), dp(8), dp(2));
                    tvDescBadge.setBackground(createPillDrawable(primaryChipFill, 999));
                    badgeRow.addView(tvDescBadge);
                }
                col.addView(badgeRow, badgeRowLp);
            }
            LinearLayout.LayoutParams colLp = new LinearLayout.LayoutParams(
                    0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
            colLp.setMarginEnd(dp(8));
            row.addView(col, colLp);

            final int displayNo = i + 1;
            if (!item.previewOnly) {
                CharSequence btnLabel = isCached
                        ? getContext().getString(R.string.sc_failure_retry) : "下载";
                int btnFill = isDirect ? warnFill : (isCached ? neutralChipFill : tonalBtnFill);
                int btnText = isDirect ? warnColor : (isCached ? surfaceColor : tonalBtnText);
                int btnRipple = isDirect ? rippleWarn : rippleNeutral;
                TextView singleBtn = createCompactPillButton(
                        btnLabel, btnFill, btnText, btnRipple, !busy, () -> retryFailedTrack(item));
                row.addView(singleBtn);
            }
            row.setOnClickListener(v -> {
                if (multiTrack) {
                    if (item.previewOnly || busy) return;
                    HapticsManager.tap(v);
                    if (!selectedTrackUrls.add(item.url)) selectedTrackUrls.remove(item.url);
                    onTrackSelectionChanged();
                } else {
                    HapticsManager.tap(v);
                    SoundCloudTrackDetailSheet.show(getContext(), displayNo, item, current, this::toast);
                }
            });
            row.setOnLongClickListener(v -> {
                HapticsManager.tap(v);
                SoundCloudTrackDetailSheet.show(getContext(), displayNo, item, current, this::toast);
                return true;
            });
            tracksListView.addView(row);
        }
        appendTrackPickerFooter(current, multiTrack, downloadable, selected, renderCount,
                dividerColor, primaryColor, primaryChipFill, ripplePrimary,
                cachedAccent, cachedFill, surfaceColor, neutralChipFill,
                tonalBtnFill, tonalBtnText, rippleNeutral);
    }

    private void appendTrackPickerFooter(SoundCloudSetClient.Set current, boolean multiTrack,
                                         int downloadable, int selected, int renderCount,
                                         int dividerColor, int primaryColor, int primaryChipFill, int ripplePrimary,
                                         int cachedAccent, int cachedFill, int surfaceColor, int neutralChipFill,
                                         int tonalBtnFill, int tonalBtnText, int rippleNeutral) {
        int hiddenCount = current.tracks.size() - renderCount;
        if (hiddenCount > 0) {
            LinearLayout moreRow = new LinearLayout(getContext());
            moreRow.setOrientation(LinearLayout.HORIZONTAL);
            moreRow.setGravity(Gravity.CENTER_VERTICAL);
            LinearLayout.LayoutParams moreRowLp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            moreRowLp.topMargin = dp(8);
            TextView moreBtn = createCompactPillButton(
                    getContext().getString(R.string.sc_track_load_more, hiddenCount),
                    tonalBtnFill, tonalBtnText, rippleNeutral, true, () -> {
                        visibleTrackLimit += TRACK_PAGE_CHUNK;
                        renderTrackPicker();
                    });
            LinearLayout.LayoutParams mLp = new LinearLayout.LayoutParams(
                    0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
            mLp.setMarginEnd(dp(8));
            moreRow.addView(moreBtn, mLp);
            TextView allBtn = createCompactPillButton(
                    getContext().getString(R.string.sc_track_load_all),
                    neutralChipFill, surfaceColor, rippleNeutral, true, () -> {
                        visibleTrackLimit = current.tracks.size();
                        renderTrackPicker();
                    });
            moreRow.addView(allBtn);
            tracksListView.addView(moreRow, moreRowLp);
        }
        if (!multiTrack) return;

        View footerDiv = new View(getContext());
        footerDiv.setBackgroundColor(dividerColor);
        LinearLayout.LayoutParams fDivLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, Math.max(1, dp(1)));
        fDivLp.topMargin = dp(10);
        fDivLp.bottomMargin = dp(10);
        tracksListView.addView(footerDiv, fDivLp);

        int selectedCached = 0;
        for (SoundCloudSetClient.Track t : current.tracks) {
            if (!t.previewOnly && selectedTrackUrls.contains(t.url) && cachedTrackUrls.contains(t.url)) {
                selectedCached++;
            }
        }
        boolean isFull = selected == downloadable;
        String inlineDlLabel;
        if (downloadable == 0) {
            inlineDlLabel = getContext().getString(R.string.sc_action_preview_only);
        } else if (selected == 0) {
            inlineDlLabel = getContext().getString(R.string.sc_action_select_none);
        } else if (isFull && selectedCached == 0) {
            inlineDlLabel = getContext().getString(R.string.sc_action_download_all, downloadable);
        } else if (isFull && selectedCached < downloadable) {
            inlineDlLabel = getContext().getString(R.string.sc_action_resume_set, downloadable - selectedCached);
        } else if (isFull) {
            inlineDlLabel = getContext().getString(R.string.sc_action_redownload_all, downloadable);
        } else if (selectedCached == 0) {
            inlineDlLabel = getContext().getString(R.string.sc_action_download_selected, selected);
        } else if (selectedCached < selected) {
            inlineDlLabel = getContext().getString(R.string.sc_action_resume_selected, selected - selectedCached);
        } else {
            inlineDlLabel = getContext().getString(R.string.sc_action_redownload_selected, selected);
        }
        boolean inlineDlEnabled = !audioBusy && !coverBusy && downloadable > 0 && selected > 0;
        List<DownloadedTrack> readySelected = handoffTracksSnapshot();
        boolean inlineHandoffEnabled = !busy && !readySelected.isEmpty();
        String inlineHandoffLabel = !readySelected.isEmpty()
                ? getContext().getString(R.string.sc_track_action_handoff_selected, readySelected.size())
                : getContext().getString(R.string.sc_handoff_audio_selected_not_ready);

        LinearLayout inlineBar = new LinearLayout(getContext());
        inlineBar.setOrientation(LinearLayout.HORIZONTAL);
        inlineBar.setGravity(Gravity.CENTER_VERTICAL);
        TextView inlineDlBtn = createCompactPillButton(
                inlineDlLabel, primaryChipFill, primaryColor, ripplePrimary,
                inlineDlEnabled, this::downloadAudio);
        LinearLayout.LayoutParams dlLp = new LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        dlLp.setMarginEnd(dp(8));
        inlineBar.addView(inlineDlBtn, dlLp);
        TextView inlineHandoffBtn = createCompactPillButton(
                inlineHandoffLabel, cachedFill, cachedAccent, rippleNeutral,
                inlineHandoffEnabled, () -> {
                    if (busy || handoffTracksSnapshot().isEmpty()) return;
                    userUncheckedAudio = false;
                    syncingHandoffCheck = true;
                    handoffAudio.setChecked(true);
                    syncingHandoffCheck = false;
                    updateHandoff();
                    transferToAlbum();
                });
        inlineBar.addView(inlineHandoffBtn, new LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        tracksListView.addView(inlineBar);
    }

    private void addQuickSelectButton(int textRes, int fillColor, int textColor,
                                      int rippleColor, Runnable action) {
        TextView chip = createCompactPillButton(
                getContext().getString(textRes), fillColor, textColor, rippleColor, !busy, action);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.setMarginEnd(dp(6));
        lp.topMargin = dp(2);
        lp.bottomMargin = dp(6);
        tracksQuickBar.addView(chip, lp);
    }

    private void onTrackSelectionChanged() {
        if (!handoffTracksSnapshot().isEmpty() && !userUncheckedAudio) {
            syncingHandoffCheck = true;
            handoffAudio.setChecked(true);
            syncingHandoffCheck = false;
        }
        renderTrackPicker();
        updateActionLabels();
        updateHandoff();
    }

    private void updateActionLabels() {
        if (set != null) {
            int downloadable = Math.max(0, set.tracks.size() - set.previewCount);
            int selectedCount = 0;
            int selectedCached = 0;
            for (SoundCloudSetClient.Track t : set.tracks) {
                if (!t.previewOnly && selectedTrackUrls.contains(t.url)) {
                    selectedCount++;
                    if (cachedTrackUrls.contains(t.url)) {
                        selectedCached++;
                    }
                }
            }
            boolean isFull = selectedCount == downloadable;
            if (downloadable == 0) {
                audioButton.setText(R.string.sc_action_preview_only);
                audioButton.setEnabled(false);
            } else if (selectedCount == 0) {
                audioButton.setText(R.string.sc_action_select_none);
                audioButton.setEnabled(false);
            } else {
                audioButton.setEnabled(!audioBusy && !coverBusy);
                if (isFull && selectedCached == 0) {
                    audioButton.setText(getContext().getString(R.string.sc_action_download_all, downloadable));
                } else if (isFull && selectedCached < downloadable) {
                    audioButton.setText(getContext().getString(R.string.sc_action_resume_set,
                            downloadable - selectedCached));
                } else if (isFull) {
                    audioButton.setText(getContext().getString(R.string.sc_action_redownload_all, downloadable));
                } else if (selectedCached == 0) {
                    audioButton.setText(getContext().getString(R.string.sc_action_download_selected, selectedCount));
                } else if (selectedCached < selectedCount) {
                    audioButton.setText(getContext().getString(R.string.sc_action_resume_selected,
                            selectedCount - selectedCached));
                } else {
                    audioButton.setText(getContext().getString(R.string.sc_action_redownload_selected, selectedCount));
                }
            }
        } else if (localAudioCount > 0) {
            audioButton.setText(R.string.sc_action_redownload_audio);
            audioButton.setEnabled(!audioBusy && !coverBusy);
        } else {
            audioButton.setText(R.string.sc_action_download_audio);
            audioButton.setEnabled(!audioBusy && !coverBusy);
        }
        coverButton.setText(localCoverCached
                ? R.string.sc_action_redownload_cover : R.string.sc_action_download_cover);
    }

    /** 后台精准扫描本地已下载音频与封面，更新续传按钮与可传入状态。 */
    private void refreshLocalCacheAsync() {
        final SoundCloudApiClient.Track currentTrack = track;
        final SoundCloudSetClient.Set currentSet = set;
        final String pageUrl = currentUrl();
        if (currentTrack == null && currentSet == null) {
            return;
        }
        final boolean convert = convertSwitch.isChecked();
        final String lucidaFormat = convert ? "m4a-aac-320" : selectedFormat;
        final int scanSeq = ++cacheScanSeq;
        resolveExecutor.submit(() -> {
            SoundCloudDownloadIndex index = SoundCloudDownloadIndex.get(getContext());
            File audioDir = DownloadStore.dir(getContext(), DownloadStore.KIND_AUDIO);
            File coverDir = DownloadStore.dir(getContext(), DownloadStore.KIND_COVER);
            String artworkUrl = currentTrack != null ? currentTrack.coverUrl
                    : (currentSet != null ? currentSet.artworkUrl : "");
            SoundCloudDownloadIndex.CoverEntry coverHit =
                    index.findCover(pageUrl, artworkUrl, coverDir);
            int cW = coverHit == null ? 0 : coverHit.width;
            int cH = coverHit == null ? 0 : coverHit.height;
            if (coverHit != null && (cW <= 0 || cH <= 0)) {
                BitmapFactory.Options opts = new BitmapFactory.Options();
                opts.inJustDecodeBounds = true;
                BitmapFactory.decodeFile(coverHit.file().getAbsolutePath(), opts);
                cW = Math.max(0, opts.outWidth);
                cH = Math.max(0, opts.outHeight);
            }
            List<DownloadedTrack> matched = new ArrayList<>();
            if (currentSet != null) {
                int pos = 0;
                for (SoundCloudSetClient.Track item : currentSet.tracks) {
                    if (item.previewOnly) {
                        continue;
                    }
                    pos++;
                    SoundCloudDownloadIndex.TrackEntry hit =
                            index.findTrack(item.id, item.url, lucidaFormat, convert, audioDir);
                    if (hit != null && hit.file().isFile()) {
                        matched.add(new DownloadedTrack(
                                hit.file(),
                                TextUtils.isEmpty(item.title) ? titleOf(item.title, item.url) : item.title,
                                item.artist, pos, item.url, item.id,
                                TextUtils.isEmpty(item.genre) ? currentSet.genre : item.genre,
                                TextUtils.isEmpty(item.releaseDate) ? currentSet.releaseDate : item.releaseDate,
                                currentSet.title, hit.directFallback));
                    }
                }
            } else if (currentTrack != null) {
                String resolvedUrl = TextUtils.isEmpty(currentTrack.url) ? pageUrl : currentTrack.url;
                SoundCloudDownloadIndex.TrackEntry hit =
                        index.findTrack(currentTrack.id, resolvedUrl, lucidaFormat, convert, audioDir);
                if (hit != null && hit.file().isFile()) {
                    matched.add(new DownloadedTrack(
                            hit.file(), titleOf(currentTrack.title, resolvedUrl),
                            currentTrack.artist, 1, resolvedUrl, currentTrack.id,
                            currentTrack.genre, currentTrack.releaseDate, "", hit.directFallback));
                }
            }
            final int finalW = cW;
            final int finalH = cH;
            main.post(() -> {
                if (scanSeq != cacheScanSeq || busy) {
                    return;
                }
                if (currentTrack != track || currentSet != set) {
                    return;
                }
                downloadedTracks.clear();
                downloadedTracks.addAll(matched);
                syncTrackCacheAndDirectLists(currentSet);
                if (coverHit != null && coverHit.file().isFile()) {
                    coverFile = coverHit.file();
                    localCoverCached = true;
                    String sizePart = (finalW > 0 && finalH > 0) ? (finalW + "×" + finalH + " · ") : "";
                    coverSourceView.setText(sizePart + getContext().getString(R.string.sc_local_cover_ready)
                            + "\n" + coverHit.file().getName());
                    loadPreviewFromFile(coverHit.file());
                } else {
                    localCoverCached = false;
                }
                renderDirectWarning();
                renderTrackPicker();
                updateActionLabels();
                if (currentSet != null) {
                    long dur = currentSet.totalDurationMs();
                    int downloadable = Math.max(0, currentSet.tracks.size() - currentSet.previewCount);
                    StringBuilder info = new StringBuilder();
                    if (dur > 0) {
                        info.append(formatDuration(dur));
                    }
                    if (localAudioCount > 0 && downloadable > 0) {
                        if (info.length() > 0) info.append(" · ");
                        info.append(localAudioCount >= downloadable
                                ? getContext().getString(R.string.sc_local_set_full, downloadable)
                                : getContext().getString(R.string.sc_local_set_partial,
                                localAudioCount, downloadable));
                    }
                    durationView.setVisibility(info.length() > 0 ? View.VISIBLE : View.GONE);
                    durationView.setText(info.toString());
                } else if (currentTrack != null) {
                    updateSingleTrackDurationLine(currentTrack);
                }
                markHandoffAvailable(!matched.isEmpty(), localCoverCached);
            });
        });
    }

    private void updateSingleTrackDurationLine(@Nullable SoundCloudApiClient.Track currentTrack) {
        if (durationView == null) {
            return;
        }
        StringBuilder info = new StringBuilder();
        if (currentTrack != null && currentTrack.durationMs > 0) {
            info.append(formatDuration(currentTrack.durationMs));
        }
        if (localAudioCount > 0) {
            if (info.length() > 0) {
                info.append(" · ");
            }
            info.append(getContext().getString(R.string.sc_local_audio_ready));
            if (!directTrackUrls.isEmpty()) {
                info.append("（").append(getContext().getString(R.string.sc_badge_direct_fallback)).append("）");
            }
        }
        durationView.setVisibility(info.length() > 0 ? View.VISIBLE : View.GONE);
        durationView.setText(info.toString());
    }

    private static String compactError(Exception e) {
        String msg = e == null || TextUtils.isEmpty(e.getMessage())
                ? (e == null ? "" : e.getClass().getSimpleName()) : e.getMessage();
        msg = msg.replace('\n', ' ').trim();
        return msg.length() > 72 ? msg.substring(0, 71) + "…" : msg;
    }

    /** 组装落盘后要写入的标签：含 SoundCloud 曲目 ID / 规范 URL / 专辑 URL / 发行日期溯源字段。 */
    private static AudioTagger.Tags tagsFor(String title, String artist,
                                            @Nullable SoundCloudApiClient.Track track,
                                            @Nullable SoundCloudSetClient.Set set,
                                            @Nullable SoundCloudSetClient.Track setTrack,
                                            int trackNo, String sourceUrl) {
        AudioTagger.Tags tags = new AudioTagger.Tags();
        tags.title = title;
        String preferredArtist = "";
        if (setTrack != null && !TextUtils.isEmpty(setTrack.mainArtist)) {
            preferredArtist = setTrack.mainArtist;
        } else if (track != null && !TextUtils.isEmpty(track.mainArtist)) {
            preferredArtist = track.mainArtist;
        }
        tags.artist = TextUtils.isEmpty(preferredArtist) ? artist : preferredArtist;
        tags.sourceUrl = sourceUrl == null ? "" : sourceUrl;
        if (set != null) {
            tags.album = set.title;
            tags.albumArtist = set.artist;
            tags.coverUrl = (setTrack != null && !TextUtils.isEmpty(setTrack.artworkUrl))
                    ? setTrack.artworkUrl : set.artworkUrl;
            tags.trackNo = trackNo;
            tags.setUrl = set.url;
            String genre = (setTrack != null && !TextUtils.isEmpty(setTrack.genre))
                    ? setTrack.genre : set.genre;
            String release = (setTrack != null && !TextUtils.isEmpty(setTrack.releaseDate))
                    ? setTrack.releaseDate : set.releaseDate;
            tags.genre = genre;
            tags.releaseDate = release;
            tags.year = yearOf(release);
            if (setTrack != null && setTrack.id > 0L) {
                tags.trackId = String.valueOf(setTrack.id);
            }
            tags.durationMs = setTrack == null ? 0L : setTrack.durationMs;
        } else if (track != null) {
            tags.genre = track.genre;
            tags.releaseDate = track.releaseDate;
            tags.year = yearOf(track.releaseDate);
            tags.coverUrl = track.coverUrl;
            if (track.id > 0L) {
                tags.trackId = String.valueOf(track.id);
            }
            tags.durationMs = track.durationMs;
        }
        return tags;
    }

    private static String yearOf(String date) {
        return date != null && date.length() >= 4 && Character.isDigit(date.charAt(0))
                ? date.substring(0, 4) : "";
    }

    /**
     * 下载文件名用的标题。
     *
     * <p>元数据没解析成功时（常见于没先点「解析」、或解析被风控拦下），
     * 过去统一落到 {@code soundcloud-audio}，多个文件会互相覆盖也看不出是哪首；
     * 这里退到链接末尾的 slug（{@code …/purple-of-midnight} → {@code purple of midnight}）。
     */
    private static String titleOf(String title, String url) {
        if (!TextUtils.isEmpty(title)) {
            return title.trim();
        }
        String path = url == null ? "" : url.trim();
        int cut = path.indexOf('?');
        if (cut >= 0) {
            path = path.substring(0, cut);
        }
        cut = path.indexOf('#');
        if (cut >= 0) {
            path = path.substring(0, cut);
        }
        while (path.endsWith("/")) {
            path = path.substring(0, path.length() - 1);
        }
        int slash = path.lastIndexOf('/');
        String slug = slash >= 0 ? path.substring(slash + 1) : path;
        try {
            slug = java.net.URLDecoder.decode(slug, "UTF-8");
        } catch (Exception ignored) {
            // 非法转义时按原文使用
        }
        slug = slug.replace('-', ' ').replace('_', ' ').trim();
        return slug.isEmpty() ? "soundcloud-audio" : slug;
    }

    /** 取宿主 Activity：过 Cloudflare 与兜底询问都需要界面上下文 */
    @Nullable
    private Activity activity() {
        Context context = getContext();
        while (context instanceof android.content.ContextWrapper) {
            if (context instanceof Activity) {
                return (Activity) context;
            }
            context = ((android.content.ContextWrapper) context).getBaseContext();
        }
        return null;
    }

    private int dp(int value) {
        return Math.round(getResources().getDisplayMetrics().density * value);
    }

    private String formatDuration(long ms) {
        long totalSeconds = ms / 1000;
        return String.format(Locale.CHINA, "%d:%02d", totalSeconds / 60, totalSeconds % 60);
    }

    private static String stripExt(String name) {
        int dot = name.lastIndexOf('.');
        return dot > 0 ? name.substring(0, dot) : name;
    }

    private String messageOf(Exception e) {
        String message = e.getMessage();
        return TextUtils.isEmpty(message) ? e.getClass().getSimpleName() : message;
    }

    private void toast(String text) {
        Feedback.show(this, text);
    }

    // ------------------------------------------------------------------
    // 跨 UI 切换草稿快照与安全恢复（F-06）
    // ------------------------------------------------------------------

    public boolean hasActiveDownload() {
        return busy || resolvingBusy || coverBusy || audioBusy;
    }

    public boolean hasUnsavedDraft() {
        return captureDraft().hasContent();
    }

    public UiSwitchDraftStore.SoundCloudFormDraft captureDraft() {
        UiSwitchDraftStore.SoundCloudFormDraft d = new UiSwitchDraftStore.SoundCloudFormDraft();
        d.query = urlInput == null || urlInput.getText() == null ? "" : urlInput.getText().toString().trim();
        d.resolvedUrl = resolvedUrl == null ? "" : resolvedUrl;
        d.format = TextUtils.isEmpty(selectedFormat) ? LucidaClient.FORMATS[0] : selectedFormat;
        d.convertToWav = convertSwitch != null && convertSwitch.isChecked();
        d.trackListExpanded = trackListExpanded;
        d.userUncheckedAudio = userUncheckedAudio;
        d.wantAudio = handoffAudio != null && handoffAudio.isChecked();
        d.wantCover = handoffCover != null && handoffCover.isChecked();
        d.wantSource = handoffSource != null && handoffSource.isChecked();
        d.wantAlbumTitle = handoffAlbumTitle != null && handoffAlbumTitle.isChecked();
        d.wantReleaseDate = handoffReleaseDate != null && handoffReleaseDate.isChecked();
        d.wantDescription = handoffIntro != null && handoffIntro.isChecked();
        d.selectedTrackUrls.addAll(selectedTrackUrls);
        d.track = track;
        d.playlist = set;
        d.coverFilePath = coverFile != null ? coverFile.getAbsolutePath() : "";
        d.coverFileName = coverFile != null ? coverFile.getName() : "";
        for (DownloadedTrack dt : downloadedTracks) {
            UiSwitchDraftStore.DownloadedDraft dd = new UiSwitchDraftStore.DownloadedDraft();
            dd.filePath = dt.file != null ? dt.file.getAbsolutePath() : "";
            dd.title = dt.title == null ? "" : dt.title;
            dd.artist = dt.artist == null ? "" : dt.artist;
            dd.trackNo = dt.trackNo;
            dd.trackUrl = dt.trackUrl == null ? "" : dt.trackUrl;
            dd.trackId = dt.trackId;
            dd.genre = dt.genre == null ? "" : dt.genre;
            dd.releaseDate = dt.releaseDate == null ? "" : dt.releaseDate;
            dd.album = dt.album == null ? "" : dt.album;
            dd.directFallback = dt.directFallback;
            d.downloaded.add(dd);
        }
        return d;
    }

    public boolean restoreDraft(@Nullable UiSwitchDraftStore.SoundCloudFormDraft d,
                                @androidx.annotation.NonNull UiSwitchDraftStore.RestoreStats stats) {
        if (d == null || !d.hasContent()) {
            return false;
        }
        if (urlInput != null) {
            urlInput.setText(d.query);
        }
        resolvedUrl = d.resolvedUrl == null ? "" : d.resolvedUrl;
        selectedFormat = TextUtils.isEmpty(d.format) ? LucidaClient.FORMATS[0] : d.format;
        if (formatInput != null) {
            formatInput.setText(LucidaClient.formatLabel(selectedFormat), false);
        }
        if (convertSwitch != null) {
            convertSwitch.setChecked(d.convertToWav);
        }
        track = d.track;
        set = d.playlist;
        selectedTrackUrls.clear();
        selectedTrackUrls.addAll(d.selectedTrackUrls);
        trackListExpanded = d.trackListExpanded;
        lastRenderedTracksExpanded = false;
        visibleTrackLimit = TRACK_PAGE_CHUNK;
        userUncheckedAudio = d.userUncheckedAudio;

        downloadedTracks.clear();
        cachedTrackUrls.clear();
        directTrackUrls.clear();
        directFallbackTracks.clear();
        for (UiSwitchDraftStore.DownloadedDraft dd : d.downloaded) {
            File f = TextUtils.isEmpty(dd.filePath) ? null : new File(dd.filePath);
            if (f != null && f.isFile()) {
                DownloadedTrack dt = new DownloadedTrack(
                        f, dd.title, dd.artist, dd.trackNo, dd.trackUrl,
                        dd.trackId, dd.genre, dd.releaseDate, dd.album, dd.directFallback);
                downloadedTracks.add(dt);
                if (!TextUtils.isEmpty(dd.trackUrl)) {
                    cachedTrackUrls.add(dd.trackUrl);
                    if (dd.directFallback) {
                        directTrackUrls.add(dd.trackUrl);
                    }
                }
            } else if (!TextUtils.isEmpty(dd.filePath)) {
                stats.missingSoundCloudFiles++;
            }
        }
        localAudioCount = downloadedTracks.size();

        if (!TextUtils.isEmpty(d.coverFilePath)) {
            File cf = new File(d.coverFilePath);
            if (cf.isFile()) {
                coverFile = cf;
                localCoverCached = true;
                loadPreviewFromFile(cf);
            } else {
                coverFile = null;
                localCoverCached = false;
                stats.missingSoundCloudFiles++;
            }
        } else {
            coverFile = null;
            localCoverCached = false;
        }

        if (set != null) {
            showSet(set);
        } else if (track != null) {
            showTrack(track);
        }

        syncingHandoffCheck = true;
        if (handoffAudio != null) handoffAudio.setChecked(d.wantAudio);
        if (handoffCover != null) handoffCover.setChecked(d.wantCover);
        if (handoffSource != null) handoffSource.setChecked(d.wantSource);
        if (handoffAlbumTitle != null) handoffAlbumTitle.setChecked(d.wantAlbumTitle);
        if (handoffReleaseDate != null) handoffReleaseDate.setChecked(d.wantReleaseDate);
        if (handoffIntro != null) handoffIntro.setChecked(d.wantDescription);
        syncingHandoffCheck = false;

        renderDirectWarning();
        renderTrackPicker();
        renderFailures();
        updateActionLabels();
        updateHandoff();
        if ((set != null || track != null) && !busy) {
            refreshLocalCacheAsync();
        }
        stats.soundCloudRestored = true;
        return true;
    }

    public void discardLocalDraft() {
        requestStop();
        if (urlInput != null) {
            urlInput.setText("");
        }
        resolvedUrl = "";
        track = null;
        set = null;
        downloadedTracks.clear();
        selectedTrackUrls.clear();
        cachedTrackUrls.clear();
        directTrackUrls.clear();
        directFallbackTracks.clear();
        failedTracks.clear();
        coverFile = null;
        localAudioCount = 0;
        localCoverCached = false;
        trackListExpanded = false;
        lastRenderedTracksExpanded = false;
        userUncheckedAudio = false;
        renderDirectWarning();
        renderTrackPicker();
        renderFailures();
        updateActionLabels();
        updateHandoff();
    }
}
