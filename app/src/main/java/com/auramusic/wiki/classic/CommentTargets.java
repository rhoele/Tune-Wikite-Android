package com.auramusic.wiki.classic;

import android.app.Activity;
import android.content.Context;

import androidx.annotation.Nullable;

import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * 评论目标解析：把「贡献条目 / 播放曲目 / 专辑」统一折算成明确的专辑评论或单曲评论。
 *
 * <p>评论对象不能只看卡片上的文字标签，必须按真实数据判断：
 * <ul>
 *   <li>单曲、歌词、翻译 → 单曲评论，目标就是该曲目 ID；</li>
 *   <li>专辑、审核通过的补充专辑 → 专辑评论目标是专辑；要开单曲评论时，
 *       只有一首曲目才自动选中，多曲目必须让用户挑，不能默认第一首；</li>
 *   <li>艺人、待审核补充专辑 → 没有可评论对象，返回 {@code null} 并给出提示。</li>
 * </ul>
 *
 * <p>取曲目列表是网络请求，因此部分入口是异步的；回调统一切回主线程。
 */
final class CommentTargets {

    private static final ExecutorService IO = Executors.newSingleThreadExecutor(runnable -> {
        Thread thread = new Thread(runnable, "comment-target");
        thread.setDaemon(true);
        return thread;
    });

    private CommentTargets() {
    }

    /** 一个确定的评论目标。 */
    static final class Target {
        /** true = 专辑评论，false = 单曲评论 */
        final boolean album;
        final long id;
        final String name;

        Target(boolean album, long id, String name) {
            this.album = album;
            this.id = id;
            this.name = name == null ? "" : name;
        }

        String threadId() {
            return album ? MusicApiClient.albumThreadId(id) : MusicApiClient.songThreadId(id);
        }
    }

    interface Callback {
        /** @param target 为 null 表示当前对象没有这类评论目标 */
        void onTarget(@Nullable Target target);

        /** 取专辑曲目失败等需要直接提示的情况 */
        default void onUnavailable(String message) {
            onTarget(null);
        }
    }

    /** 完整解析后的评论上下文：含主目标、可选切换目标（单曲↔专辑）以及专辑完整曲目列表。 */
    static final class ResolvedTarget {
        final Target primary;
        @Nullable
        final Target alt;
        final List<MusicApiClient.TrackInfo> albumTracks;

        ResolvedTarget(Target primary, @Nullable Target alt,
                       @Nullable List<MusicApiClient.TrackInfo> albumTracks) {
            this.primary = primary;
            this.alt = alt;
            this.albumTracks = albumTracks == null
                    ? java.util.Collections.<MusicApiClient.TrackInfo>emptyList()
                    : albumTracks;
        }
    }

    interface ResolvedCallback {
        void onResolved(@Nullable ResolvedTarget resolved);

        default void onUnavailable(String message) {
            onResolved(null);
        }
    }

    /**
     * 贡献条目 → 专辑评论目标（同步快速路径，供单元测试与已有缓存场景复用）。
     *
     * @return 非专辑类目标（单曲 / 艺人）返回 null
     */
    @Nullable
    static Target albumOf(Contribution item) {
        if (item == null || !ContributionActions.isAlbumTarget(item)) {
            return null;
        }
        long id = AlbumTargetResolver.cachedAlbumId(item);
        if (id <= 0L) {
            id = WikiIdParser.parse(item.targetId);
        }
        if (id <= 0L) {
            return null;
        }
        return new Target(true, id, item.displayName());
    }

    /**
     * 贡献条目 → 专辑评论目标（异步全链路，走 AlbumTargetResolver 自动补齐刚审核通过的补充专辑真实专辑 ID）。
     */
    static void albumOfAsync(final Activity activity, final Contribution item,
                             final ResolvedCallback callback) {
        if (activity == null || item == null || callback == null) {
            return;
        }
        if (!ContributionActions.isAlbumTarget(item)) {
            callback.onResolved(null);
            return;
        }
        IO.execute(() -> {
            MusicApiClient.AlbumDetail detail = null;
            String error = null;
            try {
                detail = AlbumTargetResolver.resolveAlbumDetail(activity, item, new Http.CancelToken());
            } catch (WikiException e) {
                error = e.getMessage();
            } catch (Exception e) {
                error = e.getMessage();
            }
            final MusicApiClient.AlbumDetail album = detail;
            final String failure = error;
            activity.runOnUiThread(() -> {
                if (activity.isFinishing() || activity.isDestroyed()) {
                    return;
                }
                if (album == null || album.id <= 0L) {
                    Target fallback = albumOf(item);
                    if (fallback != null && item.routeType() == NetEaseWikiClient.TYPE_ALBUM) {
                        callback.onResolved(new ResolvedTarget(fallback, null, null));
                        return;
                    }
                    String msg = failure == null || failure.trim().isEmpty()
                            ? activity.getString(R.string.action_needs_album)
                            : activity.getString(R.string.album_tracks_failed, failure);
                    callback.onUnavailable(msg);
                    return;
                }
                String name = item.displayName().trim().isEmpty() ? album.name : item.displayName();
                Target primary = new Target(true, album.id, name);
                Target alt = null;
                if (album.tracks.size() == 1) {
                    MusicApiClient.TrackInfo only = album.tracks.get(0);
                    alt = new Target(false, only.id, only.name.isEmpty() ? name : only.name);
                }
                callback.onResolved(new ResolvedTarget(primary, alt, album.tracks));
            });
        });
    }

    /**
     * 纯函数：根据专辑详情决定智能评论策略——
     * 单曲专辑（1 曲）主目标为唯一单曲、备选目标为所属专辑；
     * 多曲专辑（>1 曲）主目标为专辑、携带全部曲目供抽屉/确认浮层一键切单曲。
     */
    static ResolvedTarget resolveSmartAlbum(MusicApiClient.AlbumDetail album,
                                            @Nullable String fallbackName) {
        String albumName = fallbackName != null && !fallbackName.trim().isEmpty()
                ? fallbackName.trim() : album.name;
        Target albumTarget = new Target(true, album.id, albumName);
        if (album.tracks.size() == 1) {
            MusicApiClient.TrackInfo only = album.tracks.get(0);
            String songName = only.name.isEmpty() ? albumName : only.name;
            return new ResolvedTarget(new Target(false, only.id, songName), albumTarget, album.tracks);
        }
        return new ResolvedTarget(albumTarget, null, album.tracks);
    }

    /**
     * 智能解析贡献条目的评论目标：
     * <ul>
     *   <li>歌曲 / 歌词 / 翻译 → 单曲评论（抽屉内后台自动挂载所属专辑）；</li>
     *   <li>单曲专辑（1 曲）→ 唯一单曲评论 + 备选所属专辑；</li>
     *   <li>多曲专辑（>1 曲）→ 专辑评论 + 完整曲目列表（支持抽屉内切换任意单曲评论）；</li>
     *   <li>艺人 / 未通过补充专辑 → 返回 null。</li>
     * </ul>
     */
    static void smartOf(final Activity activity, final Contribution item,
                        final ResolvedCallback callback) {
        if (activity == null || item == null || callback == null) {
            return;
        }
        long id = WikiIdParser.parse(item.targetId);
        if (id <= 0L && AlbumTargetResolver.cachedAlbumId(item) <= 0L) {
            callback.onResolved(null);
            return;
        }
        if (ContributionFormSheet.isSongType(item.routeType())) {
            callback.onResolved(new ResolvedTarget(new Target(false, id, item.displayName()), null, null));
            return;
        }
        if (!ContributionActions.isAlbumTarget(item)) {
            callback.onResolved(null);
            return;
        }
        IO.execute(() -> {
            MusicApiClient.AlbumDetail detail = null;
            String error = null;
            try {
                detail = AlbumTargetResolver.resolveAlbumDetail(activity, item, new Http.CancelToken());
            } catch (WikiException e) {
                error = e.getMessage();
            } catch (Exception e) {
                error = e.getMessage();
            }
            final MusicApiClient.AlbumDetail album = detail;
            final String failure = error;
            activity.runOnUiThread(() -> {
                if (activity.isFinishing() || activity.isDestroyed()) {
                    return;
                }
                if (album == null || album.id <= 0L) {
                    String msg = failure == null || failure.trim().isEmpty()
                            ? activity.getString(R.string.comment_action_needs_commentable)
                            : activity.getString(R.string.album_tracks_failed, failure);
                    callback.onUnavailable(msg);
                    return;
                }
                callback.onResolved(resolveSmartAlbum(album, item.displayName()));
            });
        });
    }

    /** 贡献条目 → 单曲评论目标；专辑类条目需要先取曲目，可能弹出选曲对话框。 */
    static void songOf(final Activity activity, final Contribution item, final Callback callback) {
        if (activity == null || item == null || callback == null) {
            return;
        }
        long id = WikiIdParser.parse(item.targetId);
        if (id <= 0L && AlbumTargetResolver.cachedAlbumId(item) <= 0L) {
            callback.onTarget(null);
            return;
        }
        if (ContributionFormSheet.isSongType(item.routeType())) {
            callback.onTarget(new Target(false, id, item.displayName()));
            return;
        }
        if (!ContributionActions.isAlbumTarget(item)) {
            // 艺人 / 待审核补充专辑：没有可评论的单曲
            callback.onTarget(null);
            return;
        }
        songInAlbumContribution(activity, item, callback);
    }

    private static void songInAlbumContribution(final Activity activity, final Contribution item,
                                                final Callback callback) {
        IO.execute(() -> {
            MusicApiClient.AlbumDetail detail = null;
            String error = null;
            try {
                detail = AlbumTargetResolver.resolveAlbumDetail(activity, item, new Http.CancelToken());
            } catch (WikiException e) {
                error = e.getMessage();
            } catch (Exception e) {
                error = e.getMessage();
            }
            final MusicApiClient.AlbumDetail album = detail;
            final String failure = error;
            activity.runOnUiThread(() -> {
                if (activity.isFinishing() || activity.isDestroyed()) {
                    return;
                }
                if (album == null || album.tracks.isEmpty()) {
                    String message = failure == null || failure.trim().isEmpty()
                            ? activity.getString(R.string.comment_no_song_target)
                            : activity.getString(R.string.album_tracks_failed, failure);
                    callback.onUnavailable(message);
                    return;
                }
                if (album.tracks.size() == 1) {
                    MusicApiClient.TrackInfo only = album.tracks.get(0);
                    callback.onTarget(new Target(false, only.id,
                            only.name.isEmpty() ? item.displayName() : only.name));
                    return;
                }
                chooseTrack(activity, album, item.displayName(), callback);
            });
        });
    }

    /**
     * 专辑 → 单曲评论目标。
     *
     * <p>只有一首曲目时直接选中；多曲目时弹选择框，绝不默认第一首。
     */
    static void songInAlbum(final Activity activity, final long albumId, final String albumName,
                            final Callback callback) {
        if (activity == null || callback == null) {
            return;
        }
        if (albumId <= 0L) {
            callback.onTarget(null);
            return;
        }
        IO.execute(() -> {
            MusicApiClient.AlbumDetail detail = null;
            String error = null;
            try {
                detail = MusicApiClient.fetchAlbum(activity, albumId, new Http.CancelToken());
            } catch (WikiException e) {
                error = e.getMessage();
            } catch (Exception e) {
                error = e.getMessage();
            }
            final MusicApiClient.AlbumDetail album = detail;
            final String failure = error;
            activity.runOnUiThread(() -> {
                if (activity.isFinishing() || activity.isDestroyed()) {
                    return;
                }
                if (album == null || album.tracks.isEmpty()) {
                    String message = failure == null || failure.trim().isEmpty()
                            ? activity.getString(R.string.comment_no_song_target)
                            : activity.getString(R.string.album_tracks_failed, failure);
                    callback.onUnavailable(message);
                    return;
                }
                if (album.tracks.size() == 1) {
                    MusicApiClient.TrackInfo only = album.tracks.get(0);
                    callback.onTarget(new Target(false, only.id,
                            only.name.isEmpty() ? albumName : only.name));
                    return;
                }
                chooseTrack(activity, album, albumName, callback);
            });
        });
    }

    /**
     * 多曲目专辑：让用户明确选一首，不做默认选择。
     *
     * <p>用统一的二级列表抽屉呈现「曲名 + 艺人」，COUI 态走原生 COUI 17 选项抽屉。
     */
    static void chooseTrackFromList(Activity activity, List<MusicApiClient.TrackInfo> tracks,
                                    String albumName, Callback callback) {
        if (activity == null || tracks == null || tracks.isEmpty() || callback == null) {
            return;
        }
        CharSequence[] names = new CharSequence[tracks.size()];
        CharSequence[] artists = new CharSequence[tracks.size()];
        for (int i = 0; i < tracks.size(); i++) {
            MusicApiClient.TrackInfo track = tracks.get(i);
            names[i] = (i + 1) + ". " + (track.name.isEmpty()
                    ? activity.getString(R.string.unknown_song) : track.name);
            artists[i] = track.artist;
        }
        String title = activity.getString(R.string.comment_pick_song_title,
                albumName == null || albumName.trim().isEmpty()
                        ? activity.getString(R.string.unknown_song) : albumName);
        OptionSheet.show(activity, title, names, artists, which -> {
            MusicApiClient.TrackInfo track = tracks.get(which);
            callback.onTarget(new Target(false, track.id,
                    track.name.isEmpty() ? albumName : track.name));
        });
    }

    private static void chooseTrack(Activity activity, MusicApiClient.AlbumDetail album,
                                    String albumName, Callback callback) {
        String resolvedName = albumName == null || albumName.trim().isEmpty() ? album.name : albumName;
        chooseTrackFromList(activity, album.tracks, resolvedName, callback);
    }

    /** 按目标类型取对应的固定评论模板（专辑目标用专辑模板，单曲目标用单曲模板）。 */
    static String fixedComment(Context context, Target target) {
        return target == null ? "" : WikiPrefs.fixedComment(context, target.album);
    }
}
