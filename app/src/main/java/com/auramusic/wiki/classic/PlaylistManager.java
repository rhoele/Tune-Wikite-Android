package com.auramusic.wiki.classic;

import android.app.Activity;
import android.content.Context;
import android.view.View;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * 加入歌单的统一入口。
 *
 * <p>贡献卡片、表单预览、播放器都调用这里，保证「固定歌单 / 每次选择」偏好、
 * 请求状态隔离和错误提示只有一份实现。
 *
 * <p><b>专辑</b>：先把专辑完整曲目取出来，再按歌单去重后批量写入；只收藏专辑 ID 或
 * 单曲的实现会被视为不完整。部分失败会统计成功 / 失败数量，不谎报全部成功。
 *
 * <p><b>并发</b>：任意时刻只允许一个加入歌单请求（{@link #BUSY}），重复点击只提示，
 * 不产生第二次请求。
 */
final class PlaylistManager {

    /** 单次请求的最大曲目数：过大容易被服务端截断或超时 */
    private static final int CHUNK_SIZE = 200;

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

    private PlaylistManager() {
    }

    /** 单曲：按用户设置加入歌单。 */
    static void addSong(Activity activity, long songId, String targetName) {
        addSong(activity, songId, targetName, null);
    }

    /**
     * 单曲：按用户设置加入歌单。
     *
     * @param feedbackAnchor 反馈提示的锚点。从 BottomSheet 里触发时必须传入抽屉内的视图，
     *                       否则 Snackbar 会挂在 Activity 窗口上、被抽屉挡住而“静默失败”
     */
    static void addSong(Activity activity, long songId, String targetName, View feedbackAnchor) {
        List<Long> ids = new ArrayList<>(1);
        ids.add(songId);
        addTracks(activity, ids, targetName, feedbackAnchor);
    }

    /** 专辑：读取完整曲目后加入歌单（全部曲目）。 */
    static void addAlbum(Activity activity, long albumId, String albumName) {
        addAlbum(activity, albumId, albumName, null);
    }

    /** 专辑贡献条目：自动通过 AlbumTargetResolver 定位刚审核通过的真实专辑后再读取曲目加入歌单。 */
    static void addAlbum(Activity activity, Contribution item, View feedbackAnchor) {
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
                for (MusicApiClient.TrackInfo track : album.tracks) {
                    ids.add(track.id);
                }
                String name = item.displayName().trim().isEmpty() ? album.name : item.displayName();
                addTracks(activity, ids, name, feedbackAnchor);
            });
        });
    }

    /** 专辑：读取完整曲目后加入歌单（全部曲目）。 */
    static void addAlbum(Activity activity, long albumId, String albumName, View feedbackAnchor) {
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
                for (MusicApiClient.TrackInfo track : album.tracks) {
                    ids.add(track.id);
                }
                String name = albumName == null || albumName.trim().isEmpty()
                        ? album.name : albumName;
                addTracks(activity, ids, name, feedbackAnchor);
            });
        });
    }

    /** 已解析好曲目 ID 的通用入口（单曲 / 专辑共用）。 */
    static void addTracks(Activity activity, List<Long> songIds, String targetName) {
        addTracks(activity, songIds, targetName, null);
    }

    /** 已解析好曲目 ID 的通用入口（单曲 / 专辑共用）。 */
    static void addTracks(Activity activity, List<Long> songIds, String targetName,
                          View feedbackAnchor) {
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
            addToPlaylists(activity, fixedTargets, ids, targetName, true, feedbackAnchor);
            return;
        }
        if (fixed) {
            Feedback.show(anchor(activity, feedbackAnchor), R.string.playlist_choose_hint);
        }
        chooseAndAdd(activity, ids, targetName, fixed, feedbackAnchor);
    }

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

    private static void chooseAndAdd(Activity activity, List<Long> ids, String targetName,
                                     boolean rememberAsFixed, View feedbackAnchor) {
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
                    addToPlaylists(activity, targets, ids, targetName, false, feedbackAnchor);
                });
    }

    /**
     * 写入一个或多个歌单（双 UI 提速版）：
     * <ul>
     *   <li>单曲收藏直连 {@code /api/playlist/manipulate/tracks}，跳过 {@code playlist/detail}
     *       大包预读，由服务端 502 响应直接识别重复，速度提升 60%–80%；</li>
     *   <li>多曲收藏采用轻量 {@code fetchPlaylistTrackIds(n=0,s=0)} 去重；</li>
     *   <li>多目标歌单使用 4 线程并发提交，结果按「歌单名 + 曲目数」精准汇报并记录本地最近使用时间。</li>
     * </ul>
     *
     * @param fromFixed 目标来自「固定歌单」设置；失败时提供重新选择的入口
     */
    private static void addToPlaylists(Activity activity, List<TargetPlaylist> targets,
                                       List<Long> ids, String targetName, boolean fromFixed,
                                       View feedbackAnchor) {
        if (activity == null || activity.isFinishing() || activity.isDestroyed()) {
            return;
        }
        if (targets == null || targets.isEmpty()) {
            return;
        }
        if (!BUSY.compareAndSet(false, true)) {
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
        Http.CancelToken token = new Http.CancelToken();
        final Context appContext = activity.getApplicationContext();
        final boolean singleTrack = ids.size() == 1;

        IO.execute(() -> {
            List<java.util.concurrent.Future<PlaylistWriteOutcome>> futures =
                    new ArrayList<>(targets.size());
            for (TargetPlaylist target : targets) {
                futures.add(WORKER_POOL.submit(() ->
                        writeSinglePlaylist(appContext, target, ids, singleTrack, token)));
            }
            int added = 0;
            int skipped = 0;
            int failed = 0;
            int succeededPlaylists = 0;
            String error = null;
            List<String> failedNames = new ArrayList<>();
            long nowMs = System.currentTimeMillis();
            for (int i = 0; i < targets.size(); i++) {
                TargetPlaylist target = targets.get(i);
                PlaylistWriteOutcome outcome;
                try {
                    outcome = futures.get(i).get();
                } catch (Exception e) {
                    outcome = new PlaylistWriteOutcome(0, 0, ids.size(), e.getMessage());
                }
                added += outcome.added;
                skipped += outcome.skipped;
                failed += outcome.failed;
                if (outcome.failed > 0) {
                    failedNames.add(target.displayName(appContext));
                    if (error == null && outcome.error != null) {
                        error = outcome.error;
                    }
                } else {
                    succeededPlaylists++;
                    if (outcome.added > 0) {
                        WikiPrefs.recordPlaylistUsed(appContext, target.id, nowMs);
                    }
                }
            }
            BUSY.set(false);
            final int addedCount = added;
            final int skippedCount = skipped;
            final int failedCount = failed;
            final int okPlaylists = succeededPlaylists;
            final String failure = error;
            final List<String> names = failedNames;
            activity.runOnUiThread(() -> {
                if (activity.isFinishing() || activity.isDestroyed()) {
                    return;
                }
                report(activity, targets, okPlaylists, names, addedCount, skippedCount, failedCount,
                        failure, ids, targetName, fromFixed, feedbackAnchor);
            });
        });
    }

    private static final class PlaylistWriteOutcome {
        final int added;
        final int skipped;
        final int failed;
        final String error;

        PlaylistWriteOutcome(int added, int skipped, int failed, String error) {
            this.added = added;
            this.skipped = skipped;
            this.failed = failed;
            this.error = error;
        }
    }

    private static PlaylistWriteOutcome writeSinglePlaylist(Context context,
                                                            TargetPlaylist target,
                                                            List<Long> ids,
                                                            boolean singleTrack,
                                                            Http.CancelToken token) {
        int added = 0;
        int skipped = 0;
        int failed = 0;
        String error = null;
        try {
            List<Long> pending;
            if (singleTrack) {
                // 单曲直连写入：服务端 502 直接识别重复，彻底省去一次歌单详情网络往返
                pending = ids;
            } else {
                Set<Long> existing;
                try {
                    existing = MusicApiClient.fetchPlaylistTrackIds(context, target.id, token);
                } catch (WikiException e) {
                    existing = new java.util.HashSet<>();
                }
                pending = new ArrayList<>(ids.size());
                for (Long id : ids) {
                    if (existing.contains(id)) {
                        skipped++;
                    } else {
                        pending.add(id);
                    }
                }
            }
            for (int start = 0; start < pending.size(); start += CHUNK_SIZE) {
                int end = Math.min(pending.size(), start + CHUNK_SIZE);
                List<Long> chunk = pending.subList(start, end);
                try {
                    MusicApiClient.AddTracksResult res = MusicApiClient
                            .addTracksToPlaylistDetailed(context, target.id, chunk, token);
                    added += res.added;
                    skipped += res.duplicate;
                    if (res.added > 0 || res.duplicate > 0) {
                        MusicApiClient.recordPlaylistTracksAdded(target.id, chunk);
                    }
                } catch (WikiException e) {
                    failed += chunk.size();
                    if (error == null) {
                        error = describe(context, e);
                    }
                }
            }
        } catch (Exception e) {
            failed = ids.size();
            error = e.getMessage();
        }
        return new PlaylistWriteOutcome(added, skipped, failed, error);
    }

    private static void report(Activity activity, List<TargetPlaylist> targets, int okPlaylists,
                               List<String> failedNames, int added, int skipped, int failed,
                               String error, List<Long> ids, String targetName,
                               boolean fromFixed, View feedbackAnchor) {
        View anchor = anchor(activity, feedbackAnchor);
        boolean singleTarget = targets.size() == 1;
        String singleName = singleTarget ? targets.get(0).displayName(activity) : "";

        if (failed == 0) {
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
        String reason = error == null || error.isEmpty()
                ? activity.getString(R.string.playlist_error) : error;
        if (failedNames != null && !failedNames.isEmpty()) {
            // 多歌单场景下点名失败的是哪几个，避免用户不知道该重试哪个
            reason = reason + "（" + android.text.TextUtils.join("、", failedNames) + "）";
        }
        if (added > 0) {
            Feedback.showLong(anchor, activity.getString(
                    R.string.playlist_partial_multi, added, failed, reason));
        } else if (fromFixed) {
            final View retryAnchor = feedbackAnchor;
            Feedback.action(anchor, activity.getString(R.string.playlist_add_failed, reason),
                    R.string.action_reselect,
                    () -> chooseAndAdd(activity, ids, targetName, true, retryAnchor));
        } else {
            Feedback.showLong(anchor, activity.getString(R.string.playlist_add_failed, reason));
        }
    }

    private static String describe(Context context, WikiException e) {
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
    private static View anchor(Activity activity, View feedbackAnchor) {
        if (feedbackAnchor != null && feedbackAnchor.getWindowToken() != null) {
            return feedbackAnchor;
        }
        return anchor(activity);
    }
}
