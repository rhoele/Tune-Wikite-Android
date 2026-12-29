package com.auramusic.wiki.classic;

import android.app.Activity;
import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * 加入歌单的统一入口（双 UI 共享：Classic Java + COUI Compose）。
 *
 * <p>贡献卡片、表单预览、播放器、收藏队列抽屉都调用这里，保证「固定歌单 / 每次选择」偏好、
 * 持久化队列落盘、分片失败降级逐曲隔离、精准重试与并发保护只有一份实现。
 *
 * <p><b>并发</b>：任意时刻只允许一个加入歌单或重试任务（{@link #BUSY}），重复点击只提示，
 * 不产生第二次请求。
 */
public final class PlaylistManager {

    /** 单次请求的最大曲目数：过大容易被服务端截断或超时 */
    static final int CHUNK_SIZE = 200;

    private static final ExecutorService IO = Executors.newSingleThreadExecutor(runnable -> {
        Thread thread = new Thread(runnable, "playlist-add");
        thread.setDaemon(true);
        return thread;
    });

    /** 多歌单并发写入池（最多 4 并发，避免多目标歌单串行排队等待） */
    private static final ExecutorService WORKER_POOL = Executors.newFixedThreadPool(4, runnable -> {
        Thread thread = new Thread(runnable, "playlist-worker");
        thread.setDaemon(true);
        return thread;
    });

    private static final AtomicBoolean BUSY = new AtomicBoolean(false);
    private static final List<BusyListener> BUSY_LISTENERS = new CopyOnWriteArrayList<>();

    @Nullable
    private static volatile Handler mainHandler;

    /** 队列忙碌状态监听（主线程回调，供设置页摘要与收藏队列抽屉禁用并发冲突按钮）。 */
    public interface BusyListener {
        void onBusyChanged(boolean busy);
    }

    /** 可注入的底层写入网关（生产走 {@link MusicApiClient}，单测可替换为纯内存假实现）。 */
    interface WriteGateway {
        Set<Long> fetchExistingTrackIds(long playlistId, Http.CancelToken token) throws WikiException;

        MusicApiClient.AddTracksResult addTracks(long playlistId,
                                                 List<Long> trackIds,
                                                 Http.CancelToken token) throws WikiException;

        void onTracksAdded(long playlistId, List<Long> trackIds);

        String describeError(@Nullable WikiException error);
    }

    /** 执行过程中的实时进度回调（每完成一次去重/分片/逐曲即落盘持久化）。 */
    interface ProgressSink {
        void onBatchUpdated(@NonNull CollectionBatchStore.CollectionBatch batch);
    }

    /** 一次批量写入或重试执行的完整结果。 */
    static final class ExecutionResult {
        @NonNull
        final CollectionBatchStore.CollectionBatch batch;
        final int newlyAdded;
        final int newlyDuplicate;
        final int newlyFailed;
        final int newlyAbortedPending;
        final boolean aborted;
        @Nullable
        final String firstError;
        @NonNull
        final List<Long> playlistsWithAdditions;
        @NonNull
        final List<Long> succeededPlaylistIds;
        @NonNull
        final List<String> failedPlaylistNames;

        ExecutionResult(@NonNull CollectionBatchStore.CollectionBatch batch,
                        int newlyAdded,
                        int newlyDuplicate,
                        int newlyFailed,
                        int newlyAbortedPending,
                        boolean aborted,
                        @Nullable String firstError,
                        @NonNull List<Long> playlistsWithAdditions,
                        @NonNull List<Long> succeededPlaylistIds,
                        @NonNull List<String> failedPlaylistNames) {
            this.batch = batch;
            this.newlyAdded = newlyAdded;
            this.newlyDuplicate = newlyDuplicate;
            this.newlyFailed = newlyFailed;
            this.newlyAbortedPending = newlyAbortedPending;
            this.aborted = aborted;
            this.firstError = firstError;
            this.playlistsWithAdditions = playlistsWithAdditions;
            this.succeededPlaylistIds = succeededPlaylistIds;
            this.failedPlaylistNames = failedPlaylistNames;
        }
    }

    private PlaylistManager() {
    }

    // ------------------------------------------------------------------
    // 忙碌状态监听（供 Classic / COUI 队列抽屉与设置页使用）
    // ------------------------------------------------------------------

    public static boolean isBusy() {
        return BUSY.get();
    }

    public static void addBusyListener(@Nullable BusyListener listener) {
        if (listener != null && !BUSY_LISTENERS.contains(listener)) {
            BUSY_LISTENERS.add(listener);
        }
    }

    public static void removeBusyListener(@Nullable BusyListener listener) {
        BUSY_LISTENERS.remove(listener);
    }

    private static boolean tryAcquireBusy() {
        if (!BUSY.compareAndSet(false, true)) {
            return false;
        }
        notifyBusyChanged(true);
        return true;
    }

    private static void releaseBusy() {
        if (BUSY.compareAndSet(true, false)) {
            notifyBusyChanged(false);
        }
    }

    private static void notifyBusyChanged(boolean busy) {
        if (BUSY_LISTENERS.isEmpty()) {
            return;
        }
        Runnable task = () -> {
            for (BusyListener listener : BUSY_LISTENERS) {
                try {
                    listener.onBusyChanged(busy);
                } catch (Exception ignored) {
                    // 单个页面异常不影响其它监听者
                }
            }
        };
        Looper mainLooper = Looper.getMainLooper();
        if (mainLooper == null || Looper.myLooper() == mainLooper) {
            task.run();
            return;
        }
        Handler handler = mainHandler;
        if (handler == null) {
            handler = new Handler(mainLooper);
            mainHandler = handler;
        }
        handler.post(task);
    }

    // ------------------------------------------------------------------
    // 既有公开入口（100% 向后兼容）
    // ------------------------------------------------------------------

    /** 单曲：按用户设置加入歌单。 */
    public static void addSong(Activity activity, long songId, String targetName) {
        addSong(activity, songId, targetName, null);
    }

    /**
     * 单曲：按用户设置加入歌单。
     *
     * @param feedbackAnchor 反馈提示的锚点。从 BottomSheet 里触发时必须传入抽屉内的视图，
     *                       否则 Snackbar 会挂在 Activity 窗口上、被抽屉挡住而“静默失败”
     */
    public static void addSong(Activity activity, long songId, String targetName, View feedbackAnchor) {
        List<Long> ids = new ArrayList<>(1);
        ids.add(songId);
        Map<Long, String> trackNames = null;
        if (songId > 0L && targetName != null && !targetName.trim().isEmpty()) {
            trackNames = new HashMap<>(1);
            trackNames.put(songId, targetName.trim());
        }
        addTracks(activity, ids, trackNames, targetName, feedbackAnchor);
    }

    /** 专辑：读取完整曲目后加入歌单（全部曲目）。 */
    public static void addAlbum(Activity activity, long albumId, String albumName) {
        addAlbum(activity, albumId, albumName, null);
    }

    /** 专辑贡献条目：自动通过 AlbumTargetResolver 定位刚审核通过的真实专辑后再读取曲目加入歌单。 */
    public static void addAlbum(Activity activity, Contribution item, View feedbackAnchor) {
        if (activity == null || activity.isFinishing() || activity.isDestroyed() || item == null) {
            return;
        }
        if (!WikiPrefs.hasCookie(activity)) {
            Feedback.show(anchor(activity, feedbackAnchor), R.string.playlist_need_login);
            return;
        }
        Feedback.show(anchor(activity, feedbackAnchor), R.string.album_loading_tracks);
        IO.execute(() -> {
            MusicApiClient.AlbumDetail detail = null;
            String error = null;
            try {
                detail = AlbumTargetResolver.resolveAlbumDetail(activity, item, new Http.CancelToken());
            } catch (WikiException e) {
                error = describe(activity, e);
            } catch (Exception e) {
                error = e.getMessage();
            }
            final MusicApiClient.AlbumDetail album = detail;
            final String failure = error;
            activity.runOnUiThread(() -> {
                if (activity.isFinishing() || activity.isDestroyed()) {
                    return;
                }
                if (album == null) {
                    Feedback.showLong(anchor(activity, feedbackAnchor), activity.getString(
                            R.string.album_tracks_failed,
                            failure == null ? activity.getString(R.string.playlist_error) : failure));
                    return;
                }
                List<Long> ids = new ArrayList<>(album.tracks.size());
                Map<Long, String> trackNames = new HashMap<>(album.tracks.size());
                for (MusicApiClient.TrackInfo track : album.tracks) {
                    ids.add(track.id);
                    if (track.name != null && !track.name.trim().isEmpty()) {
                        trackNames.put(track.id, track.name.trim());
                    }
                }
                String name = item.displayName().trim().isEmpty() ? album.name : item.displayName();
                addTracks(activity, ids, trackNames, name, feedbackAnchor);
            });
        });
    }

    /** 专辑：读取完整曲目后加入歌单（全部曲目）。 */
    public static void addAlbum(Activity activity, long albumId, String albumName, View feedbackAnchor) {
        if (activity == null || activity.isFinishing() || activity.isDestroyed()) {
            return;
        }
        if (!WikiPrefs.hasCookie(activity)) {
            Feedback.show(anchor(activity, feedbackAnchor), R.string.playlist_need_login);
            return;
        }
        if (albumId <= 0L) {
            Feedback.show(anchor(activity, feedbackAnchor), R.string.contrib_no_target);
            return;
        }
        Feedback.show(anchor(activity, feedbackAnchor), R.string.album_loading_tracks);
        IO.execute(() -> {
            MusicApiClient.AlbumDetail detail = null;
            String error = null;
            try {
                detail = MusicApiClient.fetchAlbum(activity, albumId, new Http.CancelToken());
            } catch (WikiException e) {
                error = describe(activity, e);
            } catch (Exception e) {
                error = e.getMessage();
            }
            final MusicApiClient.AlbumDetail album = detail;
            final String failure = error;
            activity.runOnUiThread(() -> {
                if (activity.isFinishing() || activity.isDestroyed()) {
                    return;
                }
                if (album == null) {
                    Feedback.showLong(anchor(activity, feedbackAnchor), activity.getString(
                            R.string.album_tracks_failed,
                            failure == null ? activity.getString(R.string.playlist_error) : failure));
                    return;
                }
                List<Long> ids = new ArrayList<>(album.tracks.size());
                Map<Long, String> trackNames = new HashMap<>(album.tracks.size());
                for (MusicApiClient.TrackInfo track : album.tracks) {
                    ids.add(track.id);
                    if (track.name != null && !track.name.trim().isEmpty()) {
                        trackNames.put(track.id, track.name.trim());
                    }
                }
                String name = albumName == null || albumName.trim().isEmpty()
                        ? album.name : albumName;
                addTracks(activity, ids, trackNames, name, feedbackAnchor);
            });
        });
    }

    /** 已解析好曲目 ID 的通用入口（单曲 / 专辑共用）。 */
    public static void addTracks(Activity activity, List<Long> songIds, String targetName) {
        addTracks(activity, songIds, null, targetName, null);
    }

    /** 已解析好曲目 ID 的通用入口（单曲 / 专辑共用）。 */
    public static void addTracks(Activity activity, List<Long> songIds, String targetName,
                                 View feedbackAnchor) {
        addTracks(activity, songIds, null, targetName, feedbackAnchor);
    }

    /** 已解析好曲目 ID 与曲目名映射的通用入口（记录可读曲目名供收藏队列明细展示）。 */
    public static void addTracks(Activity activity,
                                 List<Long> songIds,
                                 @Nullable Map<Long, String> trackNames,
                                 String targetName,
                                 @Nullable View feedbackAnchor) {
        if (activity == null || activity.isFinishing() || activity.isDestroyed()) {
            return;
        }
        if (!WikiPrefs.hasCookie(activity)) {
            Feedback.show(anchor(activity, feedbackAnchor), R.string.playlist_need_login);
            return;
        }
        List<Long> ids = normalize(songIds);
        if (ids.isEmpty()) {
            Feedback.show(anchor(activity, feedbackAnchor), R.string.audio_track_missing);
            return;
        }
        boolean fixed = WikiPrefs.playlistFixedMode(activity);
        List<TargetPlaylist> fixedTargets = new ArrayList<>();
        for (WikiPrefs.FixedPlaylist playlist : WikiPrefs.fixedPlaylists(activity)) {
            fixedTargets.add(new TargetPlaylist(playlist.id, playlist.name));
        }
        if (fixed && !fixedTargets.isEmpty()) {
            addToPlaylists(activity, fixedTargets, ids, trackNames, targetName, true, feedbackAnchor);
            return;
        }
        if (fixed) {
            Feedback.show(anchor(activity, feedbackAnchor), R.string.playlist_choose_hint);
        }
        chooseAndAdd(activity, ids, trackNames, targetName, fixed, feedbackAnchor);
    }

    // ------------------------------------------------------------------
    // M2 精准重试入口（整批继续/重试全部失败 + 单条曲目重试）
    // ------------------------------------------------------------------

    /** 重试指定批次中所有 {@code PENDING / FAILED} 项（重试前自动校验登录态与歌单去重）。 */
    public static void retryBatch(Activity activity, String batchId, @Nullable View feedbackAnchor) {
        retryInternal(activity, batchId, null, null, feedbackAnchor);
    }

    /** 仅重试指定批次中某歌单下的单首曲目（重试前自动校验登录态与歌单去重）。 */
    public static void retryItem(Activity activity, String batchId, long playlistId, long trackId,
                                 @Nullable View feedbackAnchor) {
        if (playlistId <= 0L || trackId <= 0L) {
            return;
        }
        retryInternal(activity, batchId, playlistId, trackId, feedbackAnchor);
    }

    private static void retryInternal(Activity activity,
                                      @Nullable String batchId,
                                      @Nullable Long onlyPlaylistId,
                                      @Nullable Long onlyTrackId,
                                      @Nullable View feedbackAnchor) {
        if (activity == null || activity.isFinishing() || activity.isDestroyed()) {
            return;
        }
        if (batchId == null || batchId.trim().isEmpty()) {
            return;
        }
        if (!WikiPrefs.hasCookie(activity)) {
            Feedback.show(anchor(activity, feedbackAnchor), R.string.playlist_need_login);
            return;
        }
        final Context appContext = activity.getApplicationContext();
        final CollectionBatchStore.CollectionBatch batch =
                CollectionBatchStore.getBatch(appContext, batchId);
        if (batch == null) {
            return;
        }
        if (!hasRetryableTarget(batch, onlyPlaylistId, onlyTrackId)) {
            CollectionBatchStore.BatchStatus synced =
                    CollectionBatchStore.CollectionBatch.computeTerminalStatus(batch.items);
            if (synced != batch.status) {
                CollectionBatchStore.saveBatch(appContext,
                        batch.withStatus(synced, System.currentTimeMillis()));
            }
            Feedback.show(anchor(activity, feedbackAnchor), R.string.m2_retry_nothing_pending);
            return;
        }
        if (!tryAcquireBusy()) {
            Feedback.show(anchor(activity, feedbackAnchor), R.string.playlist_busy);
            return;
        }
        Feedback.show(anchor(activity, feedbackAnchor), R.string.m2_retrying);
        final Http.CancelToken token = new Http.CancelToken();
        IO.execute(() -> {
            ExecutionResult result;
            try {
                result = executeBatch(
                        batch,
                        onlyPlaylistId,
                        onlyTrackId,
                        true,
                        CHUNK_SIZE,
                        liveGateway(appContext),
                        token,
                        WORKER_POOL,
                        updated -> CollectionBatchStore.saveBatch(appContext, updated)
                );
                long nowMs = System.currentTimeMillis();
                for (Long pid : result.playlistsWithAdditions) {
                    WikiPrefs.recordPlaylistUsed(appContext, pid, nowMs);
                }
                CollectionBatchStore.saveBatch(appContext, result.batch);
            } catch (Exception e) {
                CollectionBatchStore.BatchStatus fallbackStatus =
                        CollectionBatchStore.CollectionBatch.computeTerminalStatus(batch.items);
                CollectionBatchStore.CollectionBatch recovered =
                        batch.withStatus(fallbackStatus, System.currentTimeMillis());
                CollectionBatchStore.saveBatch(appContext, recovered);
                result = new ExecutionResult(
                        recovered, 0, 0, 1, 0, true, e.getMessage(),
                        Collections.<Long>emptyList(),
                        Collections.<Long>emptyList(),
                        Collections.<String>emptyList()
                );
            } finally {
                releaseBusy();
            }
            final ExecutionResult finalResult = result;
            activity.runOnUiThread(() -> {
                if (activity.isFinishing() || activity.isDestroyed()) {
                    return;
                }
                reportRetry(activity, finalResult, feedbackAnchor);
            });
        });
    }

    private static boolean hasRetryableTarget(CollectionBatchStore.CollectionBatch batch,
                                              @Nullable Long onlyPlaylistId,
                                              @Nullable Long onlyTrackId) {
        for (CollectionBatchStore.CollectionItem item : batch.items) {
            if (onlyPlaylistId != null && onlyTrackId != null) {
                if (item.playlistId == onlyPlaylistId && item.trackId == onlyTrackId) {
                    return item.isRetryable();
                }
            } else if (item.isRetryable()) {
                return true;
            }
        }
        return false;
    }

    // ------------------------------------------------------------------
    // 批量写入主流程（创建并持久化 CollectionBatch + 分片降级逐曲隔离）
    // ------------------------------------------------------------------

    /** 一个待写入的目标歌单（固定歌单与临时选择共用）。 */
    private static final class TargetPlaylist {
        final long id;
        final String name;

        TargetPlaylist(long id, String name) {
            this.id = id;
            this.name = name == null ? "" : name;
        }

        String displayName(Context context) {
            return name.isEmpty() ? context.getString(R.string.playlist_unknown_name) : name;
        }
    }

    private static List<Long> normalize(List<Long> songIds) {
        Set<Long> unique = new LinkedHashSet<>();
        if (songIds != null) {
            for (Long id : songIds) {
                if (id != null && id > 0L) {
                    unique.add(id);
                }
            }
        }
        return new ArrayList<>(unique);
    }

    private static void chooseAndAdd(Activity activity,
                                     List<Long> ids,
                                     @Nullable Map<Long, String> trackNames,
                                     String targetName,
                                     boolean rememberAsFixed,
                                     @Nullable View feedbackAnchor) {
        List<Long> preselected = new ArrayList<>();
        for (WikiPrefs.FixedPlaylist playlist : WikiPrefs.fixedPlaylists(activity)) {
            preselected.add(playlist.id);
        }
        PlaylistSheet.showMulti(activity, activity.getString(R.string.playlist_pick_multi_title),
                preselected, false, ids, picked -> {
                    if (picked == null || picked.isEmpty()) {
                        return;
                    }
                    List<TargetPlaylist> targets = new ArrayList<>(picked.size());
                    for (MusicApiClient.Playlist playlist : picked) {
                        targets.add(new TargetPlaylist(playlist.id, playlist.name));
                        if (rememberAsFixed) {
                            WikiPrefs.addFixedPlaylist(activity, playlist.id,
                                    playlist.name, playlist.coverUrl);
                        }
                    }
                    addToPlaylists(activity, targets, ids, trackNames, targetName, false,
                            feedbackAnchor);
                });
    }

    private static void addToPlaylists(Activity activity,
                                       List<TargetPlaylist> targets,
                                       List<Long> ids,
                                       @Nullable Map<Long, String> trackNames,
                                       String targetName,
                                       boolean fromFixed,
                                       @Nullable View feedbackAnchor) {
        if (activity == null || activity.isFinishing() || activity.isDestroyed()) {
            return;
        }
        if (targets == null || targets.isEmpty()) {
            return;
        }
        if (!tryAcquireBusy()) {
            Feedback.show(anchor(activity, feedbackAnchor), R.string.playlist_busy);
            return;
        }
        if (targets.size() == 1) {
            Feedback.show(anchor(activity, feedbackAnchor), activity.getString(
                    R.string.playlist_adding_single, targets.get(0).displayName(activity)));
        } else {
            Feedback.show(anchor(activity, feedbackAnchor), activity.getString(
                    R.string.playlist_adding_multi, targets.size()));
        }
        final Http.CancelToken token = new Http.CancelToken();
        final Context appContext = activity.getApplicationContext();
        final long nowMs = System.currentTimeMillis();
        final long userId = SessionManager.userId(appContext);
        List<CollectionBatchStore.PlaylistRef> refs = new ArrayList<>(targets.size());
        for (TargetPlaylist target : targets) {
            refs.add(new CollectionBatchStore.PlaylistRef(target.id, target.displayName(appContext)));
        }
        final String batchTargetName = (targetName == null || targetName.trim().isEmpty())
                ? appContext.getString(R.string.m2_default_target_name)
                : targetName.trim();
        final CollectionBatchStore.CollectionBatch initialBatch =
                createInitialBatch(userId, batchTargetName, refs, ids, trackNames, nowMs);
        CollectionBatchStore.saveBatch(appContext, initialBatch);

        IO.execute(() -> {
            ExecutionResult result;
            try {
                result = executeBatch(
                        initialBatch,
                        null,
                        null,
                        false,
                        CHUNK_SIZE,
                        liveGateway(appContext),
                        token,
                        WORKER_POOL,
                        updated -> CollectionBatchStore.saveBatch(appContext, updated)
                );
                long doneMs = System.currentTimeMillis();
                for (Long pid : result.playlistsWithAdditions) {
                    WikiPrefs.recordPlaylistUsed(appContext, pid, doneMs);
                }
                CollectionBatchStore.saveBatch(appContext, result.batch);
            } catch (Exception e) {
                CollectionBatchStore.BatchStatus fallbackStatus =
                        CollectionBatchStore.CollectionBatch.computeTerminalStatus(initialBatch.items);
                CollectionBatchStore.CollectionBatch recovered =
                        initialBatch.withStatus(fallbackStatus, System.currentTimeMillis());
                CollectionBatchStore.saveBatch(appContext, recovered);
                result = new ExecutionResult(
                        recovered, 0, 0, ids.size() * targets.size(), 0, true, e.getMessage(),
                        Collections.<Long>emptyList(),
                        Collections.<Long>emptyList(),
                        Collections.<String>emptyList()
                );
            } finally {
                releaseBusy();
            }
            final ExecutionResult finalResult = result;
            activity.runOnUiThread(() -> {
                if (activity.isFinishing() || activity.isDestroyed()) {
                    return;
                }
                report(activity, targets, finalResult, ids, feedbackAnchor);
            });
        });
    }

    // ------------------------------------------------------------------
    // 纯逻辑批次构造与执行引擎（可注入 WriteGateway，供单测直接覆盖）
    // ------------------------------------------------------------------

    @NonNull
    static String resolveTrackName(long trackId,
                                   @Nullable Map<Long, String> trackNames,
                                   @Nullable String fallbackSingleName,
                                   int totalTracks) {
        if (trackNames != null) {
            String mapped = trackNames.get(trackId);
            if (mapped != null && !mapped.trim().isEmpty()) {
                return mapped.trim();
            }
        }
        if (totalTracks == 1 && fallbackSingleName != null && !fallbackSingleName.trim().isEmpty()) {
            return fallbackSingleName.trim();
        }
        return "曲目 #" + trackId;
    }

    @NonNull
    static CollectionBatchStore.CollectionBatch createInitialBatch(
            long userId,
            @Nullable String targetName,
            @NonNull List<CollectionBatchStore.PlaylistRef> targets,
            @NonNull List<Long> trackIds,
            @Nullable Map<Long, String> trackNames,
            long nowMs) {
        String safeTargetName = targetName == null ? "" : targetName.trim();
        List<CollectionBatchStore.CollectionItem> items =
                new ArrayList<>(targets.size() * trackIds.size());
        for (CollectionBatchStore.PlaylistRef ref : targets) {
            for (Long trackId : trackIds) {
                if (trackId == null || trackId <= 0L) {
                    continue;
                }
                String resolvedTrack = resolveTrackName(
                        trackId, trackNames, safeTargetName, trackIds.size());
                items.add(new CollectionBatchStore.CollectionItem(
                        ref.id,
                        ref.name,
                        trackId,
                        resolvedTrack,
                        CollectionBatchStore.ItemStatus.PENDING,
                        "",
                        0,
                        nowMs
                ));
            }
        }
        return new CollectionBatchStore.CollectionBatch(
                UUID.randomUUID().toString(),
                userId,
                safeTargetName,
                nowMs,
                nowMs,
                CollectionBatchStore.BatchStatus.RUNNING,
                targets,
                items
        );
    }

    @NonNull
    static ExecutionResult executeBatch(
            @NonNull CollectionBatchStore.CollectionBatch batch,
            @Nullable Long onlyPlaylistId,
            @Nullable Long onlyTrackId,
            boolean forceDedup,
            int chunkSize,
            @NonNull WriteGateway gateway,
            @Nullable Http.CancelToken token,
            @Nullable ExecutorService workerPool,
            @Nullable ProgressSink progressSink) {
        final List<CollectionBatchStore.CollectionItem> workingItems = new ArrayList<>(batch.items);
        final Map<Long, List<Integer>> groups = new LinkedHashMap<>();
        final Map<Long, String> playlistNames = new HashMap<>();
        for (CollectionBatchStore.PlaylistRef ref : batch.targets) {
            playlistNames.put(ref.id, ref.name);
        }
        for (int i = 0; i < workingItems.size(); i++) {
            CollectionBatchStore.CollectionItem item = workingItems.get(i);
            if (!playlistNames.containsKey(item.playlistId) && !item.playlistName.isEmpty()) {
                playlistNames.put(item.playlistId, item.playlistName);
            }
            boolean matchFilter = (onlyPlaylistId == null || onlyTrackId == null)
                    || (item.playlistId == onlyPlaylistId && item.trackId == onlyTrackId);
            if (matchFilter && item.isRetryable()) {
                List<Integer> list = groups.get(item.playlistId);
                if (list == null) {
                    list = new ArrayList<>();
                    groups.put(item.playlistId, list);
                }
                list.add(i);
            }
        }

        if (groups.isEmpty()) {
            CollectionBatchStore.BatchStatus terminal =
                    CollectionBatchStore.CollectionBatch.computeTerminalStatus(workingItems);
            CollectionBatchStore.CollectionBatch unchanged = terminal == batch.status
                    ? batch
                    : batch.withStatusAndItems(terminal, workingItems, System.currentTimeMillis());
            return new ExecutionResult(
                    unchanged, 0, 0, 0, 0, false, null,
                    Collections.<Long>emptyList(),
                    Collections.<Long>emptyList(),
                    Collections.<String>emptyList()
            );
        }

        final Object stateLock = new Object();
        final int effectiveChunkSize = Math.max(1, chunkSize);
        if (progressSink != null) {
            progressSink.onBatchUpdated(batch.withStatusAndItems(
                    CollectionBatchStore.BatchStatus.RUNNING,
                    new ArrayList<>(workingItems),
                    System.currentTimeMillis()
            ));
        }

        final List<Map.Entry<Long, List<Integer>>> entries = new ArrayList<>(groups.entrySet());
        final List<PlaylistGroupOutcome> outcomes = new ArrayList<>(entries.size());

        if (workerPool != null && entries.size() > 1) {
            List<Future<PlaylistGroupOutcome>> futures = new ArrayList<>(entries.size());
            for (Map.Entry<Long, List<Integer>> entry : entries) {
                final long pid = entry.getKey();
                final List<Integer> indices = entry.getValue();
                futures.add(workerPool.submit(() -> executePlaylistGroup(
                        batch, pid, indices, workingItems, stateLock, forceDedup,
                        effectiveChunkSize, gateway, token, progressSink)));
            }
            for (int i = 0; i < entries.size(); i++) {
                try {
                    outcomes.add(futures.get(i).get());
                } catch (Exception e) {
                    outcomes.add(new PlaylistGroupOutcome(
                            entries.get(i).getKey(), 0, 0, 0, entries.get(i).getValue().size(),
                            true, e.getMessage()));
                }
            }
        } else {
            for (Map.Entry<Long, List<Integer>> entry : entries) {
                outcomes.add(executePlaylistGroup(
                        batch, entry.getKey(), entry.getValue(), workingItems, stateLock,
                        forceDedup, effectiveChunkSize, gateway, token, progressSink));
            }
        }

        int newlyAdded = 0;
        int newlyDuplicate = 0;
        int newlyFailed = 0;
        int newlyAbortedPending = 0;
        boolean aborted = false;
        String firstError = null;
        List<Long> playlistsWithAdditions = new ArrayList<>();
        List<Long> succeededPlaylistIds = new ArrayList<>();
        List<String> failedPlaylistNames = new ArrayList<>();

        for (PlaylistGroupOutcome outcome : outcomes) {
            newlyAdded += outcome.added;
            newlyDuplicate += outcome.duplicate;
            newlyFailed += outcome.failed;
            newlyAbortedPending += outcome.abortedPending;
            if (outcome.aborted) {
                aborted = true;
            }
            if (firstError == null && outcome.firstError != null && !outcome.firstError.isEmpty()) {
                firstError = outcome.firstError;
            }
            if (outcome.added > 0) {
                playlistsWithAdditions.add(outcome.playlistId);
            }
            if (outcome.failed > 0 || outcome.aborted) {
                String name = playlistNames.get(outcome.playlistId);
                if (name != null && !name.isEmpty()) {
                    failedPlaylistNames.add(name);
                }
            } else {
                succeededPlaylistIds.add(outcome.playlistId);
            }
        }

        CollectionBatchStore.BatchStatus terminal =
                CollectionBatchStore.CollectionBatch.computeTerminalStatus(workingItems);
        CollectionBatchStore.CollectionBatch finalBatch = batch.withStatusAndItems(
                terminal, workingItems, System.currentTimeMillis());
        if (progressSink != null) {
            progressSink.onBatchUpdated(finalBatch);
        }
        return new ExecutionResult(
                finalBatch,
                newlyAdded,
                newlyDuplicate,
                newlyFailed,
                newlyAbortedPending,
                aborted,
                firstError,
                playlistsWithAdditions,
                succeededPlaylistIds,
                failedPlaylistNames
        );
    }

    private static final class PlaylistGroupOutcome {
        final long playlistId;
        final int added;
        final int duplicate;
        final int failed;
        final int abortedPending;
        final boolean aborted;
        @Nullable
        final String firstError;

        PlaylistGroupOutcome(long playlistId, int added, int duplicate, int failed,
                             int abortedPending, boolean aborted, @Nullable String firstError) {
            this.playlistId = playlistId;
            this.added = added;
            this.duplicate = duplicate;
            this.failed = failed;
            this.abortedPending = abortedPending;
            this.aborted = aborted;
            this.firstError = firstError;
        }
    }

    private static PlaylistGroupOutcome executePlaylistGroup(
            CollectionBatchStore.CollectionBatch batch,
            long playlistId,
            List<Integer> indices,
            List<CollectionBatchStore.CollectionItem> workingItems,
            Object stateLock,
            boolean forceDedup,
            int chunkSize,
            WriteGateway gateway,
            @Nullable Http.CancelToken token,
            @Nullable ProgressSink progressSink) {
        if (token != null && token.isCancelled()) {
            return new PlaylistGroupOutcome(playlistId, 0, 0, 0, indices.size(), true, null);
        }

        int added = 0;
        int duplicate = 0;
        int failed = 0;
        int abortedPending = 0;
        boolean aborted = false;
        String firstError = null;

        List<Integer> toSubmit = new ArrayList<>(indices.size());
        boolean shouldDedup = forceDedup || indices.size() > 1;
        if (shouldDedup) {
            Set<Long> existing;
            try {
                existing = gateway.fetchExistingTrackIds(playlistId, token);
            } catch (WikiException e) {
                if (isAbortError(e)) {
                    if (token != null) {
                        token.cancel();
                    }
                    return new PlaylistGroupOutcome(playlistId, 0, 0, 0, indices.size(),
                            true, gateway.describeError(e));
                }
                existing = Collections.emptySet();
            }
            long now = System.currentTimeMillis();
            boolean changed = false;
            for (Integer idx : indices) {
                CollectionBatchStore.CollectionItem item;
                synchronized (stateLock) {
                    item = workingItems.get(idx);
                }
                if (existing != null && existing.contains(item.trackId)) {
                    synchronized (stateLock) {
                        workingItems.set(idx, item.withOutcome(
                                CollectionBatchStore.ItemStatus.DUPLICATE,
                                "",
                                item.attemptCount + 1,
                                now
                        ));
                    }
                    duplicate++;
                    changed = true;
                } else {
                    toSubmit.add(idx);
                }
            }
            if (changed) {
                emitProgress(batch, workingItems, stateLock, progressSink);
            }
        } else {
            toSubmit.addAll(indices);
        }

        for (int start = 0; start < toSubmit.size(); start += chunkSize) {
            if (token != null && token.isCancelled()) {
                aborted = true;
                abortedPending += (toSubmit.size() - start);
                break;
            }
            int end = Math.min(toSubmit.size(), start + chunkSize);
            List<Integer> chunkIndices = toSubmit.subList(start, end);
            List<Long> chunkTrackIds = new ArrayList<>(chunkIndices.size());
            synchronized (stateLock) {
                for (Integer idx : chunkIndices) {
                    chunkTrackIds.add(workingItems.get(idx).trackId);
                }
            }
            try {
                MusicApiClient.AddTracksResult res =
                        gateway.addTracks(playlistId, chunkTrackIds, token);
                long now = System.currentTimeMillis();
                CollectionBatchStore.ItemStatus itemStatus = res.added > 0
                        ? CollectionBatchStore.ItemStatus.ADDED
                        : CollectionBatchStore.ItemStatus.DUPLICATE;
                synchronized (stateLock) {
                    for (Integer idx : chunkIndices) {
                        CollectionBatchStore.CollectionItem cur = workingItems.get(idx);
                        workingItems.set(idx, cur.withOutcome(
                                itemStatus, "", cur.attemptCount + 1, now));
                    }
                }
                if (itemStatus == CollectionBatchStore.ItemStatus.ADDED) {
                    added += chunkIndices.size();
                } else {
                    duplicate += chunkIndices.size();
                }
                if (res.added > 0 || res.duplicate > 0) {
                    gateway.onTracksAdded(playlistId, chunkTrackIds);
                }
                emitProgress(batch, workingItems, stateLock, progressSink);
            } catch (WikiException chunkError) {
                if (isAbortError(chunkError) || chunkIndices.size() == 1) {
                    String reason = gateway.describeError(chunkError);
                    if (firstError == null) {
                        firstError = reason;
                    }
                    long now = System.currentTimeMillis();
                    synchronized (stateLock) {
                        for (Integer idx : chunkIndices) {
                            CollectionBatchStore.CollectionItem cur = workingItems.get(idx);
                            workingItems.set(idx, cur.withOutcome(
                                    CollectionBatchStore.ItemStatus.FAILED,
                                    reason,
                                    cur.attemptCount + 1,
                                    now
                            ));
                        }
                    }
                    failed += chunkIndices.size();
                    emitProgress(batch, workingItems, stateLock, progressSink);
                    if (isAbortError(chunkError)) {
                        aborted = true;
                        abortedPending += (toSubmit.size() - end);
                        if (token != null) {
                            token.cancel();
                        }
                        break;
                    }
                } else {
                    // 分片多曲写入异常且非鉴权/取消错误：自动降级逐曲提交，精准隔离每首曲目的状态与原因
                    for (int k = 0; k < chunkIndices.size(); k++) {
                        if (token != null && token.isCancelled()) {
                            aborted = true;
                            abortedPending += (chunkIndices.size() - k) + (toSubmit.size() - end);
                            break;
                        }
                        int idx = chunkIndices.get(k);
                        CollectionBatchStore.CollectionItem cur;
                        synchronized (stateLock) {
                            cur = workingItems.get(idx);
                        }
                        List<Long> singleTrack = Collections.singletonList(cur.trackId);
                        try {
                            MusicApiClient.AddTracksResult singleRes =
                                    gateway.addTracks(playlistId, singleTrack, token);
                            long now = System.currentTimeMillis();
                            CollectionBatchStore.ItemStatus singleStatus = singleRes.added > 0
                                    ? CollectionBatchStore.ItemStatus.ADDED
                                    : CollectionBatchStore.ItemStatus.DUPLICATE;
                            synchronized (stateLock) {
                                workingItems.set(idx, cur.withOutcome(
                                        singleStatus, "", cur.attemptCount + 1, now));
                            }
                            if (singleStatus == CollectionBatchStore.ItemStatus.ADDED) {
                                added++;
                            } else {
                                duplicate++;
                            }
                            if (singleRes.added > 0 || singleRes.duplicate > 0) {
                                gateway.onTracksAdded(playlistId, singleTrack);
                            }
                        } catch (WikiException singleError) {
                            String singleReason = gateway.describeError(singleError);
                            if (firstError == null) {
                                firstError = singleReason;
                            }
                            long now = System.currentTimeMillis();
                            synchronized (stateLock) {
                                workingItems.set(idx, cur.withOutcome(
                                        CollectionBatchStore.ItemStatus.FAILED,
                                        singleReason,
                                        cur.attemptCount + 1,
                                        now
                                ));
                            }
                            failed++;
                            if (isAbortError(singleError)) {
                                aborted = true;
                                abortedPending += (chunkIndices.size() - k - 1)
                                        + (toSubmit.size() - end);
                                if (token != null) {
                                    token.cancel();
                                }
                                emitProgress(batch, workingItems, stateLock, progressSink);
                                break;
                            }
                        }
                        emitProgress(batch, workingItems, stateLock, progressSink);
                    }
                    if (aborted) {
                        break;
                    }
                }
            }
        }

        return new PlaylistGroupOutcome(playlistId, added, duplicate, failed,
                abortedPending, aborted, firstError);
    }

    private static void emitProgress(CollectionBatchStore.CollectionBatch batch,
                                     List<CollectionBatchStore.CollectionItem> workingItems,
                                     Object stateLock,
                                     @Nullable ProgressSink progressSink) {
        if (progressSink == null) {
            return;
        }
        List<CollectionBatchStore.CollectionItem> snapshot;
        synchronized (stateLock) {
            snapshot = new ArrayList<>(workingItems);
        }
        progressSink.onBatchUpdated(batch.withStatusAndItems(
                CollectionBatchStore.BatchStatus.RUNNING,
                snapshot,
                System.currentTimeMillis()
        ));
    }

    static boolean isAbortError(@Nullable WikiException error) {
        if (error == null) {
            return false;
        }
        WikiException.Kind kind = error.getKind();
        return kind == WikiException.Kind.NO_CREDENTIAL
                || kind == WikiException.Kind.CANCELLED;
    }

    private static WriteGateway liveGateway(Context appContext) {
        return new WriteGateway() {
            @Override
            public Set<Long> fetchExistingTrackIds(long playlistId, Http.CancelToken token)
                    throws WikiException {
                return MusicApiClient.fetchPlaylistTrackIds(appContext, playlistId, token);
            }

            @Override
            public MusicApiClient.AddTracksResult addTracks(long playlistId,
                                                            List<Long> trackIds,
                                                            Http.CancelToken token)
                    throws WikiException {
                return MusicApiClient.addTracksToPlaylistDetailed(
                        appContext, playlistId, trackIds, token);
            }

            @Override
            public void onTracksAdded(long playlistId, List<Long> trackIds) {
                MusicApiClient.recordPlaylistTracksAdded(playlistId, trackIds);
            }

            @Override
            public String describeError(@Nullable WikiException error) {
                return describe(appContext, error);
            }
        };
    }

    // ------------------------------------------------------------------
    // 用户反馈汇报（部分/全部失败附带「查看/重试」直达收藏队列抽屉）
    // ------------------------------------------------------------------

    private static void report(Activity activity,
                               List<TargetPlaylist> targets,
                               ExecutionResult result,
                               List<Long> ids,
                               @Nullable View feedbackAnchor) {
        View anchor = anchor(activity, feedbackAnchor);
        boolean singleTarget = targets.size() == 1;
        String singleName = singleTarget ? targets.get(0).displayName(activity) : "";
        int added = result.newlyAdded;
        int skipped = result.newlyDuplicate;
        int failed = result.newlyFailed;
        int unfinished = failed + result.newlyAbortedPending;

        if (unfinished == 0 && !result.aborted) {
            if (singleTarget) {
                if (added == 0) {
                    if (ids.size() == 1) {
                        Feedback.show(anchor, activity.getString(R.string.playlist_already, singleName));
                    } else {
                        Feedback.show(anchor, activity.getString(
                                R.string.playlist_all_exist_single, singleName, skipped));
                    }
                } else if (skipped == 0) {
                    if (ids.size() == 1) {
                        Feedback.show(anchor, activity.getString(R.string.playlist_added, singleName));
                    } else {
                        Feedback.show(anchor, activity.getString(
                                R.string.playlist_added_single_multi_tracks, singleName, added));
                    }
                } else {
                    Feedback.show(anchor, activity.getString(
                            R.string.playlist_added_single_with_skip, singleName, added, skipped));
                }
            } else {
                int okPlaylists = result.succeededPlaylistIds.size();
                if (added == 0) {
                    Feedback.show(anchor, activity.getString(
                            R.string.playlist_all_exist_playlists, targets.size()));
                } else if (skipped == 0) {
                    if (ids.size() == 1) {
                        Feedback.show(anchor, activity.getString(
                                R.string.playlist_added_playlists_only, okPlaylists));
                    } else {
                        Feedback.show(anchor, activity.getString(
                                R.string.playlist_added_playlists_tracks, okPlaylists, added));
                    }
                } else {
                    Feedback.show(anchor, activity.getString(
                            R.string.playlist_added_playlists_with_skip, okPlaylists, added, skipped));
                }
            }
            return;
        }
        String reason = result.firstError == null || result.firstError.isEmpty()
                ? activity.getString(R.string.playlist_error) : result.firstError;
        if (result.failedPlaylistNames != null && !result.failedPlaylistNames.isEmpty()
                && targets.size() > 1) {
            reason = reason + "（" + TextUtils.join("、", result.failedPlaylistNames) + "）";
        }
        String msg;
        if (added > 0) {
            msg = activity.getString(R.string.playlist_partial_multi,
                    added, Math.max(1, unfinished), reason);
        } else {
            msg = activity.getString(R.string.playlist_add_failed, reason);
        }
        Feedback.action(anchor, msg, R.string.m2_action_view_retry,
                () -> CollectionQueueSheet.show(activity));
    }

    private static void reportRetry(Activity activity,
                                    ExecutionResult result,
                                    @Nullable View feedbackAnchor) {
        View anchor = anchor(activity, feedbackAnchor);
        int added = result.newlyAdded;
        int duplicate = result.newlyDuplicate;
        int unfinished = result.newlyFailed + result.newlyAbortedPending;
        if (unfinished == 0 && !result.aborted) {
            if (added > 0 && duplicate > 0) {
                Feedback.show(anchor, activity.getString(
                        R.string.m2_retry_done_added_and_dup, added, duplicate));
            } else if (added > 0) {
                Feedback.show(anchor, activity.getString(R.string.m2_retry_done_added, added));
            } else {
                Feedback.show(anchor, activity.getString(
                        R.string.m2_retry_done_all_exist, Math.max(1, duplicate)));
            }
            return;
        }
        String reason = result.firstError == null || result.firstError.isEmpty()
                ? activity.getString(R.string.playlist_error) : result.firstError;
        int succeededNow = added + duplicate;
        String msg = succeededNow > 0
                ? activity.getString(R.string.m2_retry_partial, succeededNow, Math.max(1, unfinished))
                : activity.getString(R.string.m2_retry_failed, reason);
        // 重试仅在已打开的收藏队列抽屉内触发：改用 Feedback.showLong 以走通 COUI 弹窗顶层 Host
        // 且避免 Classic 再次调用 CollectionQueueSheet.show 堆叠重复抽屉
        Feedback.showLong(anchor, msg);
    }

    private static String describe(Context context, @Nullable WikiException e) {
        if (e == null) {
            return context.getString(R.string.playlist_error);
        }
        if (e.getKind() == WikiException.Kind.NO_CREDENTIAL) {
            return context.getString(R.string.playlist_need_login);
        }
        String message = e.getMessage();
        return message == null || message.trim().isEmpty()
                ? context.getString(R.string.playlist_error) : message;
    }

    private static View anchor(Activity activity) {
        View content = activity.findViewById(android.R.id.content);
        return content != null ? content : activity.getWindow().getDecorView();
    }

    /**
     * 反馈锚点：抽屉内的视图优先。
     *
     * <p>BottomSheet 是独立窗口，Snackbar 若挂在 Activity 的 content 上会被抽屉整块盖住，
     * 用户看到的就是“点了没反应”。传入抽屉内的视图后，提示会显示在抽屉自己的窗口里。
     */
    private static View anchor(Activity activity, @Nullable View feedbackAnchor) {
        if (feedbackAnchor != null && feedbackAnchor.getWindowToken() != null) {
            return feedbackAnchor;
        }
        return anchor(activity);
    }
}
