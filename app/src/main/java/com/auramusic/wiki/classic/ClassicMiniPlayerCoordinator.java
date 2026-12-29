package com.auramusic.wiki.classic;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Classic 主壳跨 Tab 悬浮迷你音频播放器状态机与会话协调器（Phase 8 · F-05 / D3）。
 *
 * <p>严格复用既有单例 {@link AudioPreviewController}，不创建第二套播放器引擎：
 * <ul>
 *   <li>完整抽屉（{@link AudioPreviewSheet}）展开时，迷你条自动隐藏；</li>
 *   <li>点击最小化、下滑或按返回收起抽屉且播放器仍处于有效态时，保持音频继续播放并展示迷你条；</li>
 *   <li>点击迷你条可无缝重新展开完整抽屉，不重置当前队列或播放进度；</li>
 *   <li>点击抽屉或迷你条的关闭按钮，立即停止播放、取消波形解析并清理会话。</li>
 * </ul>
 */
public final class ClassicMiniPlayerCoordinator {

    public interface Listener {
        void onMiniSessionChanged();
    }

    public static final class Session {
        public long albumId;
        @NonNull
        public String albumName = "";
        public boolean sheetOpen;
        public boolean minimized;

        public void reset() {
            albumId = 0L;
            albumName = "";
            sheetOpen = false;
            minimized = false;
        }
    }

    public static final class UiModel {
        public final boolean visible;
        @NonNull
        public final String title;
        @NonNull
        public final String subtitle;
        @NonNull
        public final String coverUrl;
        public final boolean playing;
        public final boolean loading;
        public final boolean error;
        public final boolean multiTrack;
        public final int positionMs;
        public final int durationMs;
        public final int progressPermille;

        public UiModel(boolean visible,
                       @NonNull String title,
                       @NonNull String subtitle,
                       @NonNull String coverUrl,
                       boolean playing,
                       boolean loading,
                       boolean error,
                       boolean multiTrack,
                       int positionMs,
                       int durationMs,
                       int progressPermille) {
            this.visible = visible;
            this.title = title;
            this.subtitle = subtitle;
            this.coverUrl = coverUrl;
            this.playing = playing;
            this.loading = loading;
            this.error = error;
            this.multiTrack = multiTrack;
            this.positionMs = positionMs;
            this.durationMs = durationMs;
            this.progressPermille = progressPermille;
        }

        public static UiModel hidden() {
            return new UiModel(false, "", "", "", false, false, false, false, 0, 0, 0);
        }
    }

    private static final Session SESSION = new Session();
    private static final List<Listener> LISTENERS = new CopyOnWriteArrayList<>();

    private ClassicMiniPlayerCoordinator() {
    }

    public static void addListener(@Nullable Listener listener) {
        if (listener != null && !LISTENERS.contains(listener)) {
            LISTENERS.add(listener);
        }
    }

    public static void removeListener(@Nullable Listener listener) {
        if (listener != null) {
            LISTENERS.remove(listener);
        }
    }

    private static void notifyListeners() {
        for (Listener l : LISTENERS) {
            try {
                l.onMiniSessionChanged();
            } catch (Throwable ignored) {
            }
        }
    }

    public static synchronized long currentAlbumId() {
        return SESSION.albumId;
    }

    @NonNull
    public static synchronized String currentAlbumName() {
        return SESSION.albumName;
    }

    public static synchronized boolean isMinimized() {
        return SESSION.minimized && !SESSION.sheetOpen;
    }

    /** 完整抽屉打开（新队列或从迷你条重新展开）：隐藏迷你条但保留专辑上下文。 */
    public static void onSheetOpened(long albumId, @Nullable String albumName) {
        synchronized (SESSION) {
            SESSION.albumId = albumId;
            SESSION.albumName = albumName == null ? "" : albumName;
            SESSION.sheetOpen = true;
            SESSION.minimized = false;
        }
        notifyListeners();
    }

    /** 重新展开当前队列：仅将 sheetOpen 置真并隐藏迷你条，不修改既有队列和进度。 */
    public static void onSheetReopened() {
        synchronized (SESSION) {
            SESSION.sheetOpen = true;
            SESSION.minimized = false;
        }
        notifyListeners();
    }

    /**
     * 完整抽屉关闭时的统一状态转移（纯函数入口亦供单测直接调用）。
     *
     * @return true 表示应继续播放并转为跨 Tab 迷你条；false 表示应停止播放并清理会话。
     */
    public static boolean onSheetDismissed(@NonNull Session session,
                                           boolean explicitStop,
                                           @Nullable AudioPreviewController.State state,
                                           boolean hasTrack) {
        session.sheetOpen = false;
        if (explicitStop || !hasTrack || state == null || state == AudioPreviewController.State.IDLE) {
            session.reset();
            return false;
        }
        session.minimized = true;
        return true;
    }

    public static boolean handleSheetDismissed(boolean explicitStop,
                                               @Nullable AudioPreviewController.State state,
                                               boolean hasTrack) {
        boolean keepPlaying;
        synchronized (SESSION) {
            keepPlaying = onSheetDismissed(SESSION, explicitStop, state, hasTrack);
        }
        notifyListeners();
        return keepPlaying;
    }

    /** 用户点击迷你条关闭按钮或显式停止播放。 */
    public static void stopAndClear(@Nullable AudioPreviewController controller) {
        synchronized (SESSION) {
            SESSION.reset();
        }
        if (controller != null) {
            controller.stop();
        }
        WaveformAnalyzer.cancel();
        notifyListeners();
    }

    public static void clearSessionOnly() {
        synchronized (SESSION) {
            SESSION.reset();
        }
        notifyListeners();
    }

    /** 侧栏宽屏模式下，底部分页胶囊与迷你播放器的水平排布计算结果（px）。 */
    public static final class RailBottomLayout {
        public final boolean sideBySide;
        public final int pagerWidthPx;
        public final int miniWidthPx;

        public RailBottomLayout(boolean sideBySide, int pagerWidthPx, int miniWidthPx) {
            this.sideBySide = sideBySide;
            this.pagerWidthPx = pagerWidthPx;
            this.miniWidthPx = miniWidthPx;
        }
    }

    /**
     * 计算侧栏（NavigationRail）宽屏模式下，底部分页胶囊与悬浮迷你播放器的水平排布策略（纯函数供单测验证）：
     * <ul>
     *   <li>当两者同时可见且可用内容宽度足以容纳最小并排宽度 + 间距时，采用底部同排左右错开，
     *       避免遮挡翻页按钮且不压缩矮横屏列表可视高度；</li>
     *   <li>否则回退为非并排模式（分页条居中、迷你条居右并垂直抬升至分页条上方）。</li>
     * </ul>
     */
    @NonNull
    public static RailBottomLayout computeRailBottomLayout(int availableContentWidthPx,
                                                           boolean pagerShown,
                                                           boolean miniShown,
                                                           int minPagerWidthPx,
                                                           int maxPagerWidthPx,
                                                           int minMiniWidthPx,
                                                           int maxMiniWidthPx,
                                                           int gapPx) {
        int avail = Math.max(0, availableContentWidthPx);
        int safeGap = Math.max(0, gapPx);
        int minPager = Math.max(1, minPagerWidthPx);
        int maxPager = Math.max(minPager, maxPagerWidthPx);
        int minMini = Math.max(1, minMiniWidthPx);
        int maxMini = Math.max(minMini, maxMiniWidthPx);

        if (pagerShown && miniShown && avail >= minPager + safeGap + minMini) {
            int remaining = avail - safeGap;
            if (remaining >= maxPager + maxMini) {
                return new RailBottomLayout(true, maxPager, maxMini);
            }
            int extra = remaining - (minPager + minMini);
            int pagerNeed = maxPager - minPager;
            int miniNeed = maxMini - minMini;
            int totalNeed = pagerNeed + miniNeed;
            int pagerAdd = totalNeed > 0 ? Math.min(pagerNeed, (extra * pagerNeed) / totalNeed) : 0;
            int miniAdd = Math.min(miniNeed, extra - pagerAdd);
            int leftover = extra - pagerAdd - miniAdd;
            if (leftover > 0 && pagerAdd < pagerNeed) {
                pagerAdd += Math.min(pagerNeed - pagerAdd, leftover);
            }
            return new RailBottomLayout(true, minPager + pagerAdd, minMini + miniAdd);
        }

        int pagerWidth = Math.min(avail, maxPager);
        int miniWidth = Math.min(avail, maxMini);
        return new RailBottomLayout(false, pagerWidth, miniWidth);
    }

    /**
     * 计算侧栏（NavigationRail）非并排模式下，底部覆盖层在右侧可用内容区水平居中时的左起点边距（px，纯函数供单测验证）。
     *
     * <p>由于 {@code FrameLayout} 的 {@code CENTER_HORIZONTAL} 仅以半差偏移，会造成视觉偏右，
     * 改由调用方配合 {@code Gravity.BOTTOM | Gravity.START} 与 {@code marginEnd = 0} 显式定位。
     */
    public static int computeRailCenteredStartPx(int screenWidthPx,
                                                 int railStartPx,
                                                 int rightSafeInsetPx,
                                                 int overlayWidthPx) {
        int safeRailStart = Math.max(0, railStartPx);
        int safeRightInset = Math.max(0, rightSafeInsetPx);
        int safeWidth = Math.max(0, overlayWidthPx);
        int available = Math.max(0, screenWidthPx - safeRailStart - safeRightInset);
        return safeRailStart + Math.max(0, (available - safeWidth) / 2);
    }

    /**
     * 计算 Classic 跨 Tab 迷你条相对屏幕底部的目标抬升距离（px，纯函数供单测验证）：
     * <ul>
     *   <li>侧栏模式 + 并排显示或无页码条：与侧栏底部安全边距齐平；</li>
     *   <li>侧栏模式 + 窄窗回退叠放：抬升至独立页码条顶边上方（含侧栏独立底边距，无论悬浮或贴边）；</li>
     *   <li>底栏隐藏 + 页码条独立显示：抬升至独立页码条上方；</li>
     *   <li>底栏与页码条均隐藏：避让底部手势导航安全区；</li>
     *   <li>底栏显示 + 页码条合并显示：抬升至合并覆盖层上方；</li>
     *   <li>仅底栏显示：抬升至底栏上方。</li>
     * </ul>
     */
    public static int computeTargetLiftPx(boolean useNavRail,
                                          boolean railSideBySide,
                                          boolean navChromeHidden,
                                          boolean pagerShown,
                                          boolean floatingNav,
                                          int navOnlyInsetPx,
                                          int pagerBaseHeightPx,
                                          int navBottomMarginPx,
                                          int railBottomMarginPx,
                                          int attachedBottomInsetPx,
                                          int navBarInsetPx,
                                          int gapPx) {
        int safeGap = Math.max(0, gapPx);
        if (useNavRail) {
            int railMargin = Math.max(0, railBottomMarginPx);
            if (pagerShown && !railSideBySide) {
                return Math.max(0, pagerBaseHeightPx) + railMargin + safeGap;
            }
            return railMargin;
        }
        return computeTargetLiftPx(
                navChromeHidden,
                pagerShown,
                floatingNav,
                navOnlyInsetPx,
                pagerBaseHeightPx,
                navBottomMarginPx,
                attachedBottomInsetPx,
                navBarInsetPx,
                safeGap);
    }

    /**
     * 计算 Classic 跨 Tab 迷你条相对屏幕底部的目标抬升距离（px，底栏模式纯函数）。
     */
    public static int computeTargetLiftPx(boolean navChromeHidden,
                                          boolean pagerShown,
                                          boolean floatingNav,
                                          int navOnlyInsetPx,
                                          int pagerBaseHeightPx,
                                          int navBottomMarginPx,
                                          int attachedBottomInsetPx,
                                          int navBarInsetPx,
                                          int gapPx) {
        int safeGap = Math.max(0, gapPx);
        if (navChromeHidden) {
            if (pagerShown) {
                int bottomPad = floatingNav
                        ? Math.max(0, navBottomMarginPx)
                        : Math.max(0, attachedBottomInsetPx);
                return Math.max(0, pagerBaseHeightPx) + bottomPad + safeGap;
            }
            return Math.max(Math.max(0, navBarInsetPx), Math.max(0, attachedBottomInsetPx)) + safeGap;
        }
        int base = Math.max(0, navOnlyInsetPx);
        return base + (pagerShown ? Math.max(0, pagerBaseHeightPx) : 0) + safeGap;
    }

    /** 宿主 Activity 销毁时是否应释放音频：旋转重建与跨 UI 切换保留，真正退出释放。 */
    public static boolean shouldReleaseOnHostDestroy(boolean isFinishing,
                                                     boolean isChangingConfigurations,
                                                     boolean isSwitchingUi) {
        if (isChangingConfigurations || isSwitchingUi) {
            return false;
        }
        return isFinishing;
    }

    /** 根据当前全局会话与单例控制器构建迷你条 UI 模型。 */
    @NonNull
    public static UiModel currentUiModel(@Nullable AudioPreviewController controller,
                                         @NonNull String loadingLabel,
                                         @NonNull String errorPrefix) {
        if (controller == null) {
            return UiModel.hidden();
        }
        Session snapshot = new Session();
        synchronized (SESSION) {
            snapshot.albumId = SESSION.albumId;
            snapshot.albumName = SESSION.albumName;
            snapshot.sheetOpen = SESSION.sheetOpen;
            snapshot.minimized = SESSION.minimized;
        }
        return buildUiModel(
                snapshot,
                controller.current(),
                controller.state(),
                controller.queue().size(),
                controller.positionMs(),
                controller.durationMs(),
                controller.error(),
                controller.notice(),
                loadingLabel,
                errorPrefix);
    }

    /** 纯函数 UI 投影：决定跨 Tab 迷你条的显隐、文本、错误态与进度千分比。 */
    @NonNull
    public static UiModel buildUiModel(@NonNull Session session,
                                       @Nullable AudioPreviewController.Track track,
                                       @Nullable AudioPreviewController.State state,
                                       int queueSize,
                                       int positionMs,
                                       int durationMs,
                                       @Nullable String errorText,
                                       @Nullable String noticeText,
                                       @NonNull String loadingLabel,
                                       @NonNull String errorPrefix) {
        if (!session.minimized || session.sheetOpen || track == null
                || state == null || state == AudioPreviewController.State.IDLE || queueSize <= 0) {
            return UiModel.hidden();
        }
        boolean playing = state == AudioPreviewController.State.PLAYING;
        boolean loading = state == AudioPreviewController.State.LOADING;
        boolean isError = state == AudioPreviewController.State.ERROR;

        String title = track.name == null || track.name.trim().isEmpty()
                ? String.valueOf(track.id)
                : track.name.trim();
        String subtitle;
        if (isError) {
            String err = errorText == null ? "" : errorText.trim();
            subtitle = err.isEmpty() ? errorPrefix : (errorPrefix + " · " + err);
        } else if (loading) {
            subtitle = loadingLabel;
        } else if (noticeText != null && !noticeText.trim().isEmpty()) {
            subtitle = noticeText.trim();
        } else {
            subtitle = track.artist == null ? "" : track.artist.trim();
        }
        int safePos = Math.max(0, positionMs);
        int safeDur = Math.max(0, durationMs);
        int permille = safeDur > 0
                ? (int) Math.max(0L, Math.min(1000L, (safePos * 1000L) / safeDur))
                : 0;
        return new UiModel(
                true,
                title,
                subtitle,
                track.coverUrl == null ? "" : track.coverUrl,
                playing,
                loading,
                isError,
                queueSize > 1,
                safePos,
                safeDur,
                permille);
    }
}
