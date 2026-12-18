package com.auramusic.wiki.classic;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.view.View;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * 贡献卡片动作分发。
 *
 * <p>卡片只负责把手势翻译成 {@link ContributionAction}，具体做什么集中在这里：
 * 复制链接 / 打开页面 / 表单预览 / 加入歌单 / 音频预览 / 评论入口 / 固定评论。
 *
 * <p>目标校验在动作执行前完成：
 * <ul>
 *   <li>歌曲类（歌曲 / 歌词 / 翻译）→ 单曲评论、单曲固定评论、单曲加入歌单、音频；</li>
 *   <li>专辑（type=2）→ 专辑评论、专辑固定评论、按专辑全部曲目加入歌单与播放；</li>
 *   <li>补充专辑（101）：审核通过后 bizId 是专辑 ID，按专辑处理；待审核时 bizId 是艺人 ID，
 *       没有可播放目标；</li>
 *   <li>艺人（1）不提供歌单、音频、评论操作。</li>
 * </ul>
 */
final class ContributionActions {

    /** 网易云音乐 Android 包名：深链显式指定包名，避免被浏览器或其它应用接走。 */
    private static final String NETEASE_APP = "com.netease.cloudmusic";

    private static final ExecutorService IO = Executors.newSingleThreadExecutor(runnable -> {
        Thread thread = new Thread(runnable, "contrib-action");
        thread.setDaemon(true);
        return thread;
    });
    private static final java.util.Set<Long> BUSY_ALBUM_COLLECT =
            java.util.Collections.synchronizedSet(new java.util.HashSet<Long>());

    /** 专辑收藏状态变更回调（主线程执行，供双 UI 按钮实时同步）。 */
    interface AlbumCollectCallback {
        void onResult(boolean subscribed);
    }

    private ContributionActions() {
    }

    /** 当前条目是否真的能执行该动作（设置页与滑动显露区据此判断可用性）。 */
    static boolean isApplicable(@androidx.annotation.Nullable Context context,
                                Contribution item, ContributionAction action) {
        if (item == null || action == null || action == ContributionAction.NONE) {
            return false;
        }
        int routeType = item.routeType();
        if (action.requiresPlayable() && !isPlayable(item)) {
            return false;
        }
        if (action.requiresCommentable() && !canReachSongComment(item, routeType)) {
            return false;
        }
        if (action.requiresSong() && !canReachSongComment(item, routeType)) {
            return false;
        }
        if (action.requiresAlbum() && !isAlbumTarget(item)) {
            return false;
        }
        switch (action) {
            case COPY_LINK:
            case OPEN_EXTERNAL:
            case OPEN_IN_APP:
            case FORM_PREVIEW:
                return true;
            default:
                return WikiIdParser.parse(item.targetId) > 0L
                        || AlbumTargetResolver.cachedAlbumId(item) > 0L;
        }
    }

    /**
     * 单曲评论是否可达。
     *
     * <p>单曲类条目本身就是目标；专辑类条目要先取曲目——单曲专辑取唯一曲目，
     * 多曲目专辑由用户选，因此也算可达。艺人没有曲目，不提供。
     */
    private static boolean canReachSongComment(Contribution item, int routeType) {
        return ContributionFormSheet.isSongType(routeType) || isAlbumTarget(item);
    }

    /**
     * 条目是否有可播放 / 可收藏的目标。
     *
     * <p>补充专辑（101）要看审核状态：待审核 / 审核中条目的 {@code bizId} 是<b>艺人 ID</b>
     * （专辑还没被创建，真机实测 {@code bizId} 与 {@code artistSimpleVos[0].artistId} 相同），
     * 审核通过后服务端把 {@code bizId} 换成新建的专辑 ID（实测专辑详情接口可用）。
     * 因此只有审核通过的补充专辑才当成专辑处理。
     */
    static boolean isPlayable(Contribution item) {
        if (item == null) {
            return false;
        }
        return ContributionFormSheet.isPlayableType(item.routeType())
                || isApprovedSupplementAlbum(item);
    }

    /** 目标是否应按专辑处理（专辑本身，或审核通过后可落到真实专辑的补充专辑）。 */
    static boolean isAlbumTarget(Contribution item) {
        if (item == null) {
            return false;
        }
        return ContributionFormSheet.isAlbumType(item.routeType())
                || isApprovedSupplementAlbum(item);
    }

    private static boolean isApprovedSupplementAlbum(Contribution item) {
        return item.routeType() == NetEaseWikiClient.TYPE_ALBUM_SUPPLEMENT
                && AlbumTargetResolver.isResolvableSupplementStatus(item.status);
    }

    /**
     * 精准说明该贡献条目为何暂不可预览音频（双 UI 共用，不再笼统提示「仅歌曲与专辑支持此操作」）。
     */
    static String unplayableReason(Context context, Contribution item) {
        if (item == null) {
            return context.getString(R.string.audio_unplayable_unsupported);
        }
        int routeType = item.routeType();
        if (routeType == NetEaseWikiClient.TYPE_ARTIST) {
            return context.getString(R.string.audio_unplayable_artist);
        }
        if (routeType == NetEaseWikiClient.TYPE_ALBUM_SUPPLEMENT) {
            switch (item.status) {
                case Contribution.STATUS_PENDING:
                    return context.getString(R.string.audio_unplayable_pending);
                case Contribution.STATUS_AUDITING:
                    return context.getString(R.string.audio_unplayable_auditing);
                case Contribution.STATUS_REJECTED:
                    return context.getString(R.string.audio_unplayable_rejected);
                default:
                    break;
            }
        }
        long id = WikiIdParser.parse(item.targetId);
        if (id <= 0L && AlbumTargetResolver.cachedAlbumId(item) <= 0L) {
            return context.getString(R.string.audio_unplayable_no_id);
        }
        return context.getString(R.string.audio_unplayable_unsupported);
    }

    /** 执行一个动作。 */
    static void perform(Activity activity, View anchor, Contribution item,
                        ContributionAction action) {
        if (activity == null || item == null || action == null
                || action == ContributionAction.NONE) {
            return;
        }
        if (action == ContributionAction.FORM_PREVIEW) {
            ContributionFormSheet.show(activity, item);
            return;
        }
        long id = WikiIdParser.parse(item.targetId);
        int routeType = item.routeType();

        if (action.requiresPlayable() && !isPlayable(item)) {
            Feedback.show(anchor, unplayableReason(activity, item));
            return;
        }
        if (action.requiresCommentable() && !canReachSongComment(item, routeType)) {
            Feedback.show(anchor, R.string.comment_action_needs_commentable);
            return;
        }
        if (action.requiresSong() && !canReachSongComment(item, routeType)) {
            Feedback.show(anchor, R.string.action_needs_song);
            return;
        }
        if (action.requiresAlbum() && !isAlbumTarget(item)) {
            Feedback.show(anchor, R.string.action_needs_album);
            return;
        }

        switch (action) {
            case COPY_LINK:
                copyLink(activity, anchor, item, id);
                break;
            case OPEN_EXTERNAL:
                openExternal(activity, anchor, item, id);
                break;
            case OPEN_IN_APP:
                openInApp(activity, anchor, item);
                break;
            case ADD_TO_PLAYLIST:
                if (id <= 0L && AlbumTargetResolver.cachedAlbumId(item) <= 0L) {
                    Feedback.show(anchor, R.string.contrib_no_target);
                    return;
                }
                if (isAlbumTarget(item)) {
                    PlaylistManager.addAlbum(activity, item, anchor);
                } else {
                    PlaylistManager.addSong(activity, id, item.displayName(), anchor);
                }
                break;
            case COLLECT_ALBUM:
                collectAlbum(activity, item, anchor, null);
                break;
            case AUDIO_PREVIEW:
                if (id <= 0L && AlbumTargetResolver.cachedAlbumId(item) <= 0L) {
                    Feedback.show(anchor, unplayableReason(activity, item));
                    return;
                }
                if (isAlbumTarget(item)) {
                    playAlbum(activity, item);
                } else {
                    previewAudio(activity, id, item);
                }
                break;
            case SMART_COMMENTS:
                openSmartComments(activity, anchor, item);
                break;
            case SMART_FIXED_COMMENT:
                sendSmartFixedComment(activity, anchor, item);
                break;
            case ALBUM_COMMENTS:
                openAlbumComments(activity, anchor, item);
                break;
            case SONG_COMMENTS:
                openSongComments(activity, anchor, item);
                break;
            case ALBUM_FIXED_COMMENT:
                sendAlbumFixedComment(activity, anchor, item);
                break;
            case SONG_FIXED_COMMENT:
                sendSongFixedComment(activity, anchor, item);
                break;
            default:
                break;
        }
    }

    /** 智能评论：单曲/单曲专辑进单曲评论，多曲专辑进专辑评论（并把专辑曲目带入抽屉支持一键切换）。 */
    private static void openSmartComments(Activity activity, View anchor, Contribution item) {
        CommentTargets.smartOf(activity, item, new CommentTargets.ResolvedCallback() {
            @Override
            public void onResolved(CommentTargets.ResolvedTarget resolved) {
                if (resolved == null || resolved.primary == null) {
                    Feedback.show(anchor, R.string.comment_action_needs_commentable);
                    return;
                }
                CommentTargets.Target p = resolved.primary;
                CommentTargets.Target alt = resolved.alt;
                CommentSheet.show(activity, p.album, p.id, p.name,
                        alt != null && alt.id > 0L,
                        alt == null ? 0L : alt.id,
                        alt == null ? "" : alt.name,
                        resolved.albumTracks);
            }

            @Override
            public void onUnavailable(String message) {
                Feedback.showLong(anchor, message);
            }
        });
    }

    /** 智能固定评论：单曲/单曲专辑发单曲固定文案，多曲专辑发专辑固定文案（按设置决定是否发前确认）。 */
    private static void sendSmartFixedComment(Activity activity, View anchor, Contribution item) {
        CommentTargets.smartOf(activity, item, new CommentTargets.ResolvedCallback() {
            @Override
            public void onResolved(CommentTargets.ResolvedTarget resolved) {
                if (resolved == null || resolved.primary == null) {
                    Feedback.show(anchor, R.string.comment_action_needs_commentable);
                    return;
                }
                FixedCommentSender.sendWithOptionalConfirm(activity, resolved);
            }

            @Override
            public void onUnavailable(String message) {
                Feedback.showLong(anchor, message);
            }
        });
    }

    /** 打开专辑评论：走异步解析，补齐刚通过的补充专辑 101 真实专辑 ID。 */
    private static void openAlbumComments(Activity activity, View anchor, Contribution item) {
        CommentTargets.albumOfAsync(activity, item, new CommentTargets.ResolvedCallback() {
            @Override
            public void onResolved(CommentTargets.ResolvedTarget resolved) {
                if (resolved == null || resolved.primary == null) {
                    Feedback.show(anchor, R.string.action_needs_album);
                    return;
                }
                CommentTargets.Target p = resolved.primary;
                CommentTargets.Target alt = resolved.alt;
                CommentSheet.show(activity, true, p.id, p.name,
                        alt != null && alt.id > 0L,
                        alt == null ? 0L : alt.id,
                        alt == null ? "" : alt.name,
                        resolved.albumTracks);
            }

            @Override
            public void onUnavailable(String message) {
                Feedback.showLong(anchor, message);
            }
        });
    }

    /** 发送专辑固定评论：异步补齐真实专辑 ID，按用户偏好决定发前确认或直发。 */
    private static void sendAlbumFixedComment(Activity activity, View anchor, Contribution item) {
        CommentTargets.albumOfAsync(activity, item, new CommentTargets.ResolvedCallback() {
            @Override
            public void onResolved(CommentTargets.ResolvedTarget resolved) {
                if (resolved == null || resolved.primary == null) {
                    Feedback.show(anchor, R.string.action_needs_album);
                    return;
                }
                FixedCommentSender.sendWithOptionalConfirm(activity, resolved);
            }

            @Override
            public void onUnavailable(String message) {
                Feedback.showLong(anchor, message);
            }
        });
    }

    /**
     * 打开单曲评论：单曲条目直接打开；专辑条目先解析曲目（一首自动、多首让用户选）。
     */
    private static void openSongComments(Activity activity, View anchor, Contribution item) {
        CommentTargets.songOf(activity, item, new CommentTargets.Callback() {
            @Override
            public void onTarget(CommentTargets.Target target) {
                if (target == null) {
                    Feedback.show(anchor, R.string.action_needs_song);
                    return;
                }
                CommentSheet.show(activity, false, target.id, target.name);
            }

            @Override
            public void onUnavailable(String message) {
                Feedback.showLong(anchor, message);
            }
        });
    }

    /** 发送单曲固定评论：目标同样按解析结果决定，解析不出来就不发。 */
    private static void sendSongFixedComment(Activity activity, View anchor, Contribution item) {
        CommentTargets.songOf(activity, item, new CommentTargets.Callback() {
            @Override
            public void onTarget(CommentTargets.Target target) {
                if (target == null) {
                    Feedback.show(anchor, R.string.action_needs_song);
                    return;
                }
                FixedCommentSender.sendWithOptionalConfirm(activity,
                        new CommentTargets.ResolvedTarget(target, null, null));
            }

            @Override
            public void onUnavailable(String message) {
                Feedback.showLong(anchor, message);
            }
        });
    }

    /** 单曲音频预览：队列只包含当前这一条，不混入列表里的其它歌曲。 */
    static void previewAudio(Activity activity, long songId, Contribution item) {
        if (activity == null || item == null || songId <= 0L) {
            return;
        }
        List<AudioPreviewController.Track> tracks = new ArrayList<>();
        tracks.add(new AudioPreviewController.Track(songId, item.displayName(),
                item.displayArtist(), item.coverUrl));
        AudioPreviewSheet.show(activity, tracks, 0);
    }

    /** 专辑贡献条目音频预览：自动解析刚通过的真实专辑 ID 并取完整曲目。 */
    static void playAlbum(Activity activity, Contribution item) {
        if (activity == null || item == null) {
            return;
        }
        Feedback.show(activity, R.string.album_loading_tracks);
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
                if (album == null) {
                    Feedback.showLong(activity, activity.getString(
                            R.string.album_tracks_failed,
                            failure == null || failure.trim().isEmpty()
                                    ? activity.getString(R.string.playlist_error) : failure));
                    return;
                }
                List<AudioPreviewController.Track> tracks = new ArrayList<>(album.tracks.size());
                for (MusicApiClient.TrackInfo track : album.tracks) {
                    tracks.add(new AudioPreviewController.Track(track.id, track.name,
                            track.artist, album.coverUrl));
                }
                String title = album.name.isEmpty() ? item.displayName() : album.name;
                AudioPreviewSheet.show(activity, tracks, 0, album.id, title);
            });
        });
    }

    /** 专辑音频预览：取完整曲目，播放器列表展示专辑全部曲目。 */
    static void playAlbum(Activity activity, long albumId, String albumName) {
        if (activity == null || albumId <= 0L) {
            return;
        }
        Feedback.show(activity, R.string.album_loading_tracks);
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
                if (album == null) {
                    Feedback.showLong(activity, activity.getString(
                            R.string.album_tracks_failed,
                            failure == null
                                    ? activity.getString(R.string.playlist_error) : failure));
                    return;
                }
                List<AudioPreviewController.Track> tracks = new ArrayList<>(album.tracks.size());
                for (MusicApiClient.TrackInfo track : album.tracks) {
                    tracks.add(new AudioPreviewController.Track(track.id, track.name,
                            track.artist, album.coverUrl));
                }
                AudioPreviewSheet.show(activity, tracks, 0, album.id,
                        album.name.isEmpty() ? albumName : album.name);
            });
        });
    }

    // ------------------------------------------------------------------

    private static void copyLink(Activity activity, View anchor, Contribution item, long id) {
        if (AlbumTargetResolver.needsAsyncAlbumLookup(item)) {
            Feedback.show(anchor, R.string.album_resolving_target);
            AlbumTargetResolver.prefetchAlbumIdAsync(activity, item, resolvedId -> {
                if (activity.isFinishing() || activity.isDestroyed()) {
                    return;
                }
                doCopyLink(activity, anchor, item);
            });
            return;
        }
        doCopyLink(activity, anchor, item);
    }

    private static void doCopyLink(Activity activity, View anchor, Contribution item) {
        String url = WikiLinks.urlFor(item);
        if (url == null) {
            Feedback.show(anchor, R.string.contrib_no_target);
            return;
        }
        try {
            ClipboardManager cm = (ClipboardManager) activity
                    .getSystemService(Context.CLIPBOARD_SERVICE);
            if (cm == null) {
                return;
            }
            cm.setPrimaryClip(ClipData.newPlainText(item.displayName(), url));
            Feedback.show(anchor, R.string.contrib_link_copied);
        } catch (Exception e) {
            Feedback.show(anchor, R.string.contrib_no_target);
        }
    }

    private static void openExternal(Activity activity, View anchor, Contribution item, long id) {
        if (AlbumTargetResolver.needsAsyncAlbumLookup(item)) {
            Feedback.show(anchor, R.string.album_resolving_target);
            AlbumTargetResolver.prefetchAlbumIdAsync(activity, item, resolvedId -> {
                if (activity.isFinishing() || activity.isDestroyed()) {
                    return;
                }
                doOpenExternal(anchor, item);
            });
            return;
        }
        doOpenExternal(anchor, item);
    }

    private static void doOpenExternal(View anchor, Contribution item) {
        String url = WikiLinks.urlFor(item);
        if (url == null) {
            Feedback.show(anchor, R.string.contrib_no_target);
            return;
        }
        WikiLinks.open(anchor.getContext(), url);
    }

    /**
     * 跳转到网易云 App 的对应页面。
     *
     * <p>用 {@code orpheus://} 深链并显式指定包名，确保不会被别的应用接走；
     * 刚审核通过的补充专辑会先异步解析真实新专辑 ID，再直达 {@code orpheus://album/<id>}。
     */
    private static void openInApp(Activity activity, View anchor, Contribution item) {
        if (AlbumTargetResolver.needsAsyncAlbumLookup(item)) {
            Feedback.show(anchor, R.string.album_resolving_target);
            AlbumTargetResolver.prefetchAlbumIdAsync(activity, item, resolvedId -> {
                if (activity.isFinishing() || activity.isDestroyed()) {
                    return;
                }
                doOpenInApp(activity, anchor, item);
            });
            return;
        }
        doOpenInApp(activity, anchor, item);
    }

    /**
     * 对贡献条目执行真正的「收藏 / 取消收藏专辑」（写入网易云「我的专辑」，不向歌单加曲）。
     * 已通过的补充专辑会自动先定位真实入库专辑 ID。
     */
    static void collectAlbum(Activity activity, Contribution item, View anchor,
                             @androidx.annotation.Nullable AlbumCollectCallback callback) {
        if (activity == null || item == null || activity.isFinishing() || activity.isDestroyed()) {
            return;
        }
        if (!WikiPrefs.hasCookie(activity)) {
            Feedback.show(anchor, R.string.album_collect_need_login);
            return;
        }
        if (!isAlbumTarget(item)) {
            Feedback.show(anchor, R.string.action_needs_album);
            return;
        }
        String albumName = item.displayName();
        long knownId = item.routeType() == NetEaseWikiClient.TYPE_ALBUM_SUPPLEMENT
                ? AlbumTargetResolver.cachedAlbumId(item)
                : WikiIdParser.parse(item.targetId);
        if (knownId > 0L) {
            toggleAlbumCollect(activity, knownId, albumName, anchor, null, callback);
            return;
        }
        if (AlbumTargetResolver.needsAsyncAlbumLookup(item)) {
            Feedback.show(anchor, R.string.album_resolving_target);
            AlbumTargetResolver.prefetchAlbumIdAsync(activity, item, resolvedId -> {
                if (activity.isFinishing() || activity.isDestroyed()) {
                    return;
                }
                if (resolvedId > 0L) {
                    toggleAlbumCollect(activity, resolvedId, albumName, anchor, null, callback);
                } else {
                    Feedback.show(anchor, R.string.action_needs_album);
                }
            });
            return;
        }
        Feedback.show(anchor, R.string.action_needs_album);
    }

    /**
     * 收藏或取消收藏指定专辑 ID（{@code desiredSubscribe == null} 时先查最新收藏态再翻转）。
     */
    static void toggleAlbumCollect(Activity activity, long albumId, String albumName,
                                   @androidx.annotation.Nullable View anchor,
                                   @androidx.annotation.Nullable Boolean desiredSubscribe,
                                   @androidx.annotation.Nullable AlbumCollectCallback callback) {
        if (activity == null || activity.isFinishing() || activity.isDestroyed()) {
            return;
        }
        final View targetAnchor = anchor != null ? anchor : activity.getWindow().getDecorView();
        if (!WikiPrefs.hasCookie(activity)) {
            Feedback.show(targetAnchor, R.string.album_collect_need_login);
            return;
        }
        if (albumId <= 0L) {
            Feedback.show(targetAnchor, R.string.action_needs_album);
            return;
        }
        if (!BUSY_ALBUM_COLLECT.add(albumId)) {
            Feedback.show(targetAnchor, R.string.album_collect_busy);
            return;
        }
        final Context app = activity.getApplicationContext();
        final String safeName = (albumName == null || albumName.trim().isEmpty())
                ? String.valueOf(albumId) : albumName.trim();
        IO.execute(() -> {
            boolean targetSub = desiredSubscribe != null && desiredSubscribe;
            try {
                if (desiredSubscribe == null) {
                    boolean currentSub = MusicApiClient.fetchAlbumSubscribed(
                            app, albumId, new Http.CancelToken());
                    targetSub = !currentSub;
                }
                MusicApiClient.setAlbumSubscribed(app, albumId, targetSub, new Http.CancelToken());
                final boolean finalSub = targetSub;
                activity.runOnUiThread(() -> {
                    BUSY_ALBUM_COLLECT.remove(albumId);
                    if (activity.isFinishing() || activity.isDestroyed()) {
                        return;
                    }
                    HapticsManager.confirm(targetAnchor);
                    Feedback.show(targetAnchor, activity.getString(
                            finalSub ? R.string.album_collect_sub_ok : R.string.album_collect_unsub_ok,
                            safeName));
                    if (callback != null) {
                        callback.onResult(finalSub);
                    }
                });
            } catch (Exception e) {
                final boolean triedSub = targetSub;
                final String detail = e.getMessage() == null ? "" : e.getMessage().trim();
                activity.runOnUiThread(() -> {
                    BUSY_ALBUM_COLLECT.remove(albumId);
                    if (activity.isFinishing() || activity.isDestroyed()) {
                        return;
                    }
                    Feedback.showLong(targetAnchor, activity.getString(
                            triedSub ? R.string.album_collect_failed : R.string.album_uncollect_failed,
                            detail.isEmpty() ? activity.getString(R.string.audio_error_unknown) : detail));
                });
            }
        });
    }

    private static void doOpenInApp(Activity activity, View anchor, Contribution item) {
        String scheme = WikiLinks.appSchemeUrl(item);
        if (scheme == null) {
            Feedback.show(anchor, R.string.contrib_no_target);
            return;
        }
        Intent intent = new Intent(Intent.ACTION_VIEW, Uri.parse(scheme));
        intent.setPackage(NETEASE_APP);
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        try {
            activity.startActivity(intent);
        } catch (ActivityNotFoundException | SecurityException e) {
            Feedback.show(anchor, R.string.action_app_not_installed);
            String url = WikiLinks.urlFor(item);
            if (url != null) {
                WikiLinks.open(activity, url);
            }
        }
    }
}
