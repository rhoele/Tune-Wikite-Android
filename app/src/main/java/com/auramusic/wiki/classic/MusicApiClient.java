package com.auramusic.wiki.classic;

import android.content.Context;
import android.util.Log;

import androidx.annotation.Nullable;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * 网易云通用业务接口（歌词、音频地址、歌单、评论）。
 *
 * <p>统一走 {@link NetEaseWeApi}（网页加密通道）：这些端点在网页版上同样使用，
 * 参数结构以网页请求为准。所有方法都在调用线程同步执行，调用方自行放到后台线程。
 *
 * <p><b>证据说明</b>：端点与参数来自网易云网页版的既有请求格式；其中歌词、音频地址、
 * 歌单列表、评论列表为只读请求，可在真机上用后端日志核对；评论发布与歌单写入
 * 会产生真实副作用，本轮只通过代码路径与失败反馈验证，未做真实提交。
 */
public final class MusicApiClient {

    private static final String TAG = "MusicApi";

    /** 单曲评论线程前缀 */
    private static final String THREAD_SONG_PREFIX = "R_SO_4_";
    /** 专辑评论线程前缀 */
    private static final String THREAD_ALBUM_PREFIX = "R_AL_3_";
    /** 会话内专辑收藏状态缓存（albumId -> isSub），双 UI 共用，退出登录时清空。 */
    private static final java.util.Map<Long, Boolean> ALBUM_SUB_CACHE =
            java.util.Collections.synchronizedMap(new java.util.HashMap<Long, Boolean>());

    private MusicApiClient() {
    }

    /** 歌词 + 翻译 */
    public static final class Lyric {
        public final String original;
        public final String translation;

        Lyric(String original, String translation) {
            this.original = original == null ? "" : original;
            this.translation = translation == null ? "" : translation;
        }

        public boolean isEmpty() {
            return original.trim().isEmpty() && translation.trim().isEmpty();
        }
    }

    /** 用户歌单（加入歌单需要的字段 + 封面 + 最近收藏/更新时间戳 + 所有者与共享协作边界） */
    public static final class Playlist {
        public final long id;
        public final String name;
        public final int trackCount;
        public final String coverUrl;
        /** 歌单内曲目最后变更时间（毫秒）；共享歌单被协作者加歌时服务端会同步刷新此时间 */
        public final long trackUpdateTime;
        /** 歌单整体最后更新时间（毫秒，作 trackUpdateTime 缺失时的兜底） */
        public final long updateTime;
        /** 是否为收藏的他人歌单（网易云官方：收藏的他人歌单为 true，自建及协作共享歌单为 false） */
        public final boolean subscribed;
        /** 网易云歌单 specialType（5=我喜欢的音乐，200=共享歌单） */
        public final int specialType;
        /** 歌单创建者 UID（来自 creator.userId 或 userId） */
        public final long creatorUserId;
        /** 歌单创建者昵称（他人创建的共享歌单用于标明所有者边界） */
        public final String creatorName;
        /** 是否为共享歌单（官方 specialType=200、存在 sharedUsers，或非收藏态的他人创建协作歌单） */
        public final boolean shared;
        /** 当前登录用户是否为该歌单的协作者（非创建者但具备写入权限的共享歌单） */
        public final boolean collaborator;

        Playlist(long id, String name, int trackCount, String coverUrl) {
            this(id, name, trackCount, coverUrl, 0L, 0L, false, 0, 0L, "", false, false);
        }

        Playlist(long id, String name, int trackCount, String coverUrl,
                 long trackUpdateTime, long updateTime, boolean subscribed, int specialType) {
            this(id, name, trackCount, coverUrl, trackUpdateTime, updateTime, subscribed,
                    specialType, 0L, "", specialType == 200, false);
        }

        Playlist(long id, String name, int trackCount, String coverUrl,
                 long trackUpdateTime, long updateTime, boolean subscribed, int specialType,
                 long creatorUserId, String creatorName, boolean shared, boolean collaborator) {
            this.id = id;
            this.name = name == null ? "" : name;
            this.trackCount = trackCount;
            this.coverUrl = coverUrl == null ? "" : coverUrl;
            this.trackUpdateTime = Math.max(0L, trackUpdateTime);
            this.updateTime = Math.max(0L, updateTime);
            this.subscribed = subscribed;
            this.specialType = specialType;
            this.creatorUserId = Math.max(0L, creatorUserId);
            this.creatorName = creatorName == null ? "" : creatorName.trim();
            this.shared = shared;
            this.collaborator = collaborator;
        }

        /** 最近收藏/加歌活跃时间：优先服务端 trackUpdateTime，缺失时回落 updateTime。 */
        public long recentActivityTime() {
            return trackUpdateTime > 0L ? trackUpdateTime : updateTime;
        }

        /** 是否由他人创建、当前用户作为协作者参与的共享歌单。 */
        public boolean isCollaboratorShared(long currentUid) {
            return collaborator && (currentUid <= 0L || creatorUserId <= 0L || creatorUserId != currentUid);
        }
    }

    /** 音频流解析详情（区分完整可播与试听片段）。 */
    public static final class StreamInfo {
        public final String url;
        public final boolean isTrial;
        public final int trialStartSec;
        public final int trialEndSec;
        public final int fee;

        StreamInfo(String url, boolean isTrial, int trialStartSec, int trialEndSec, int fee) {
            this.url = url == null ? "" : url;
            this.isTrial = isTrial;
            this.trialStartSec = Math.max(0, trialStartSec);
            this.trialEndSec = Math.max(0, trialEndSec);
            this.fee = fee;
        }
    }

    /** 歌单写入单批结果（直接识别服务端 502 重复响应，无需先拉大包详情）。 */
    public static final class AddTracksResult {
        public final int added;
        public final int duplicate;

        AddTracksResult(int added, int duplicate) {
            this.added = Math.max(0, added);
            this.duplicate = Math.max(0, duplicate);
        }
    }

    /** 专辑摘要（用于艺人专辑列表与搜索匹配，为刚通过的补充专辑定位真实专辑 ID）。 */
    public static final class AlbumBrief {
        public final long id;
        public final String name;
        public final String artistName;
        public final int size;
        public final long publishTime;

        AlbumBrief(long id, String name, String artistName, int size, long publishTime) {
            this.id = id;
            this.name = name == null ? "" : name;
            this.artistName = artistName == null ? "" : artistName;
            this.size = Math.max(0, size);
            this.publishTime = Math.max(0L, publishTime);
        }
    }

    /** 专辑详情（用于展示全部曲目、按专辑收藏） */
    public static final class AlbumDetail {
        public final long id;
        public final String name;
        public final String coverUrl;
        public final List<TrackInfo> tracks;

        AlbumDetail(long id, String name, String coverUrl, List<TrackInfo> tracks) {
            this.id = id;
            this.name = name == null ? "" : name;
            this.coverUrl = coverUrl == null ? "" : coverUrl;
            this.tracks = tracks == null ? Collections.<TrackInfo>emptyList() : tracks;
        }
    }

    /** 专辑中的一首曲目 */
    public static final class TrackInfo {
        public final long id;
        public final String name;
        public final String artist;

        TrackInfo(long id, String name, String artist) {
            this.id = id;
            this.name = name == null ? "" : name;
            this.artist = artist == null ? "" : artist;
        }
    }

    /** 一条评论（只读展示 + 点赞状态 + 时间与回复引用 + 作者/头像/楼层数，双 UI 共用） */
    public static final class Comment {
        public final long commentId;
        public final String nickname;
        public final String content;
        public final long likedCount;
        /** 当前登录用户是否已赞（接口在登录态下返回 liked 字段） */
        public final boolean liked;
        /** 评论发布时间戳（毫秒，缺失为 0） */
        public final long time;
        /** 接口下发的可读时间文案（如「2026-12-13」或「3小时前」） */
        public final String timeStr;
        /** 被回复人昵称（无回复为空串） */
        public final String replyToNickname;
        /** 被回复正文摘要（无回复为空串） */
        public final String replyToContent;
        /** 属地文案（如「IP属地：浙江」，无则为空串） */
        public final String ipLocation;
        /** 是否来自热门评论区 */
        public final boolean hot;
        /** 评论作者 UID（用于识别本人评论以开放删除操作） */
        public final long userId;
        /** 评论作者头像地址（已升级 HTTPS） */
        public final String avatarUrl;
        /** 楼层回复数量（来自 showFloorComment.replyCount） */
        public final int replyCount;
        /** 父评论 ID（楼层回复归属用，0 表示顶层评论） */
        public final long parentCommentId;
        /** 富文本正文（含 {@code <c0m_cvt j="..."/>} 云端动态表情标签，无则为空串） */
        public final String richContent;
        /** 被回复评论的富文本正文（无则为空串） */
        public final String replyToRichContent;

        Comment(long commentId, String nickname, String content, long likedCount, boolean liked) {
            this(commentId, nickname, content, likedCount, liked, 0L, "", "", "", "", false,
                    0L, "", 0, 0L, "", "");
        }

        Comment(long commentId, String nickname, String content, long likedCount, boolean liked,
                long time, String timeStr, String replyToNickname, String replyToContent) {
            this(commentId, nickname, content, likedCount, liked, time, timeStr,
                    replyToNickname, replyToContent, "", false, 0L, "", 0, 0L, "", "");
        }

        Comment(long commentId, String nickname, String content, long likedCount, boolean liked,
                long time, String timeStr, String replyToNickname, String replyToContent,
                String ipLocation, boolean hot) {
            this(commentId, nickname, content, likedCount, liked, time, timeStr,
                    replyToNickname, replyToContent, ipLocation, hot, 0L, "", 0, 0L, "", "");
        }

        Comment(long commentId, String nickname, String content, long likedCount, boolean liked,
                long time, String timeStr, String replyToNickname, String replyToContent,
                String ipLocation, boolean hot, long userId, String avatarUrl,
                int replyCount, long parentCommentId) {
            this(commentId, nickname, content, likedCount, liked, time, timeStr,
                    replyToNickname, replyToContent, ipLocation, hot, userId, avatarUrl,
                    replyCount, parentCommentId, "", "");
        }

        Comment(long commentId, String nickname, String content, long likedCount, boolean liked,
                long time, String timeStr, String replyToNickname, String replyToContent,
                String ipLocation, boolean hot, long userId, String avatarUrl,
                int replyCount, long parentCommentId,
                String richContent, String replyToRichContent) {
            this.commentId = commentId;
            this.nickname = nickname == null ? "" : nickname;
            this.content = content == null ? "" : content;
            this.likedCount = likedCount;
            this.liked = liked;
            this.time = time;
            this.timeStr = timeStr == null ? "" : timeStr;
            this.replyToNickname = replyToNickname == null ? "" : replyToNickname;
            this.replyToContent = replyToContent == null ? "" : replyToContent;
            this.ipLocation = ipLocation == null ? "" : ipLocation;
            this.hot = hot;
            this.userId = Math.max(0L, userId);
            this.avatarUrl = avatarUrl == null ? "" : avatarUrl;
            this.replyCount = Math.max(0, replyCount);
            this.parentCommentId = Math.max(0L, parentCommentId);
            this.richContent = richContent == null ? "" : richContent;
            this.replyToRichContent = replyToRichContent == null ? "" : replyToRichContent;
        }

        public boolean isMine(long currentUid) {
            return currentUid > 0L && userId > 0L && userId == currentUid;
        }
    }

    /** 评论排序方式（对应网易云 /api/comment/new 的 sortType 参数）。 */
    public enum CommentSort {
        RECOMMEND(1),
        HOT(2),
        LATEST(3);

        public final int sortType;

        CommentSort(int sortType) {
            this.sortType = sortType;
        }
    }

    /** 歌单相对待添加曲目的已包含状态（对齐网易云官方“已添加”逻辑，双 UI 共用）。 */
    public static final class PlaylistContainState {
        public final int matched;
        public final int total;

        public PlaylistContainState(int matched, int total) {
            this.matched = Math.max(0, matched);
            this.total = Math.max(0, total);
        }

        public boolean isAllContained() {
            return total > 0 && matched >= total;
        }

        public boolean isPartiallyContained() {
            return total > 1 && matched > 0 && matched < total;
        }

        public boolean isAnyContained() {
            return matched > 0;
        }
    }

    /** 楼层回复一页数据（来自 /api/comment/floor/get）。 */
    public static final class FloorCommentPage {
        @Nullable
        public final Comment ownerComment;
        public final List<Comment> items;
        public final int total;
        public final boolean hasMore;
        public final long nextTime;

        FloorCommentPage(@Nullable Comment ownerComment, List<Comment> items, int total,
                         boolean hasMore, long nextTime) {
            this.ownerComment = ownerComment;
            this.items = items == null ? Collections.<Comment>emptyList() : items;
            this.total = Math.max(0, total);
            this.hasMore = hasMore;
            this.nextTime = Math.max(0L, nextTime);
        }
    }

    /** 单曲基础详情（含所属真实专辑 ID 与名称，供百科/评论目标切换使用）。 */
    public static final class SongDetail {
        public final long songId;
        public final String songName;
        public final String artists;
        public final long albumId;
        public final String albumName;
        public final String albumCover;

        SongDetail(long songId, String songName, String artists,
                   long albumId, String albumName, String albumCover) {
            this.songId = songId;
            this.songName = songName == null ? "" : songName;
            this.artists = artists == null ? "" : artists;
            this.albumId = albumId;
            this.albumName = albumName == null ? "" : albumName;
            this.albumCover = albumCover == null ? "" : albumCover;
        }
    }

    /** 一页评论 */
    public static final class CommentPage {
        public final List<Comment> items;
        public final int total;
        public final boolean hasMore;
        /** 排序接口分页游标（sortType=LATEST 时翻页传入） */
        public final String cursor;

        CommentPage(List<Comment> items, int total, boolean hasMore) {
            this(items, total, hasMore, "");
        }

        CommentPage(List<Comment> items, int total, boolean hasMore, String cursor) {
            this.items = items == null ? Collections.<Comment>emptyList() : items;
            this.total = total;
            this.hasMore = hasMore;
            this.cursor = cursor == null ? "" : cursor;
        }
    }

    // ------------------------------------------------------------------
    // 歌词
    // ------------------------------------------------------------------

    /** 拉取歌曲歌词与翻译；两者都可能为空（纯音乐 / 无翻译）。 */
    public static Lyric fetchLyric(Context context, long songId, Http.CancelToken token)
            throws WikiException {
        requireCredential(context);
        JSONObject payload = new JSONObject();
        try {
            payload.put("id", songId);
            payload.put("lv", -1);
            payload.put("kv", -1);
            payload.put("tv", -1);
        } catch (Exception ignored) {
            // JSONObject.put 不会失败
        }
        JSONObject root = NetEaseWeApi.post("/api/song/lyric", payload,
                WikiPrefs.cookie(context), token);
        ensureOk(root, "歌词");
        String original = lyricText(root.optJSONObject("lrc"));
        String translation = lyricText(root.optJSONObject("tlyric"));
        return new Lyric(original, translation);
    }

    private static String lyricText(JSONObject node) {
        return node == null ? "" : node.optString("lyric", "");
    }

    // ------------------------------------------------------------------
    // 音频
    // ------------------------------------------------------------------

    /**
     * 取歌曲的可播放地址（预览用）。
     *
     * @throws WikiException 无版权 / 需要会员 / 接口返回空地址时抛出带可读文案的异常
     */
    public static String fetchStreamUrl(Context context, long songId, Http.CancelToken token)
            throws WikiException {
        return fetchStreamUrl(context, songId, 320000, token);
    }

    /**
     * 取指定码率上限的可播放地址。
     *
     * <p>波形分析会用它拿一份低码率整轨：轮廓与 320kbps 几乎一致，
     * 但要下载的字节数只有三分之一，出图明显更快。
     */
    public static String fetchStreamUrl(Context context, long songId, int bitrate,
                                        Http.CancelToken token) throws WikiException {
        return fetchStreamInfo(context, songId, bitrate, token).url;
    }

    /**
     * 取指定码率上限的可播放音频详情，并对各种不可播放原因给出精准中文说明。
     */
    public static StreamInfo fetchStreamInfo(Context context, long songId, int bitrate,
                                             Http.CancelToken token) throws WikiException {
        requireCredential(context);
        if (songId <= 0L) {
            throw new WikiException(WikiException.Kind.EMPTY, "缺少有效的歌曲编号，无法获取音频");
        }
        JSONObject payload = new JSONObject();
        try {
            payload.put("ids", "[" + songId + "]");
            payload.put("br", Math.max(64000, bitrate));
        } catch (Exception ignored) {
            // 同上
        }
        JSONObject root = NetEaseWeApi.post("/api/song/enhance/player/url", payload,
                WikiPrefs.cookie(context), token);
        ensureOk(root, "音频地址");
        JSONArray data = root.optJSONArray("data");
        if (data == null || data.length() == 0) {
            throw new WikiException(WikiException.Kind.EMPTY,
                    "未从网易云取到该曲目的音频信息（可能尚未同步入库或已被下架）");
        }
        JSONObject first = data.optJSONObject(0);
        String url = first == null ? "" : first.optString("url", "");
        if (url == null || url.trim().isEmpty() || "null".equals(url.trim())) {
            throw new WikiException(WikiException.Kind.EMPTY,
                    describeUnplayableStreamItem(first));
        }
        int fee = first == null ? -1 : first.optInt("fee", -1);
        JSONObject trial = first == null ? null : first.optJSONObject("freeTrialInfo");
        boolean isTrial = trial != null && trial.optInt("end", 0) > trial.optInt("start", 0);
        int trialStart = isTrial ? trial.optInt("start", 0) : 0;
        int trialEnd = isTrial ? trial.optInt("end", 0) : 0;
        return new StreamInfo(secureCdnUrl(url.trim()), isTrial, trialStart, trialEnd, fee);
    }

    /**
     * 纯函数：把 `/api/song/enhance/player/url` 单条空地址响应翻译为精确可读的不可播放原因。
     */
    static String describeUnplayableStreamItem(@Nullable JSONObject item) {
        if (item == null) {
            return "未获取到该曲目的音频流（可能尚未同步或已下架）";
        }
        int itemCode = item.optInt("code", 200);
        int fee = item.optInt("fee", -1);
        int payed = item.optInt("payed", 0);
        String msg = item.optString("message", "").trim();
        if ("null".equalsIgnoreCase(msg)) {
            msg = "";
        }
        if (itemCode == 301) {
            return "登录凭据已过期，请重新登录后再试听";
        }
        if (itemCode == 404 || itemCode == -105) {
            return "该曲目音频尚未同步入库或资源不存在，请稍后重试";
        }
        if (itemCode == -110) {
            return "该曲目暂无播放版权或已被下架";
        }
        if (fee == 1 && payed == 0) {
            return "该曲目为黑胶 VIP 专享，当前账号暂无播放权限";
        }
        if (fee == 4 && payed == 0) {
            return "该曲目属于数字专辑，需单独购买后才能播放";
        }
        if (fee == 8 && payed == 0) {
            return "该曲目高音质需会员，且当前未能获取到免费试听音源";
        }
        if (!msg.isEmpty()) {
            return msg;
        }
        return "该曲目暂无可播放音源（可能无版权、已下架或新曲仍在转码中）";
    }

    /**
     * 拉取单曲详情（解析其所属真实专辑 ID 与名称，供双 UI 歌曲↔专辑评论切换使用）。
     * 接口 {@code /api/v3/song/detail} 支持当前会话 Cookie 或免登录请求。
     */
    public static SongDetail fetchSongDetail(Context context, long songId, Http.CancelToken token)
            throws WikiException {
        if (songId <= 0L) {
            throw new WikiException(WikiException.Kind.EMPTY, "缺少歌曲 ID");
        }
        JSONObject payload = new JSONObject();
        try {
            payload.put("c", "[{\"id\":" + songId + "}]");
            payload.put("ids", "[" + songId + "]");
        } catch (Exception ignored) {
            // 同上
        }
        JSONObject root = NetEaseWeApi.post("/api/v3/song/detail", payload,
                WikiPrefs.cookie(context), token);
        ensureOk(root, "歌曲详情");
        JSONArray songs = root.optJSONArray("songs");
        if (songs == null || songs.length() == 0) {
            throw new WikiException(WikiException.Kind.EMPTY, "未找到歌曲信息");
        }
        JSONObject song = songs.optJSONObject(0);
        if (song == null) {
            throw new WikiException(WikiException.Kind.EMPTY, "未找到歌曲信息");
        }
        String name = song.optString("name", "");
        String artists = artistNames(song.optJSONArray("ar"), song.optJSONArray("artists"));
        JSONObject al = song.optJSONObject("al");
        if (al == null) {
            al = song.optJSONObject("album");
        }
        long albumId = al == null ? 0L : al.optLong("id", 0L);
        String albumName = al == null ? "" : al.optString("name", "");
        String albumCover = al == null ? "" : secureCdnUrl(al.optString("picUrl", ""));
        return new SongDetail(song.optLong("id", songId), name, artists, albumId, albumName, albumCover);
    }

    /**
     * 取专辑详情与完整曲目列表（用于「专辑收藏全部曲目」与播放器队列）。
     *
     * <p>端点 {@code /api/v1/album/{id}} 是网页版专辑页使用的接口，返回
     * {@code album}（名称 / 封面 / 艺人）与 {@code songs}（完整曲目）。
     */
    public static AlbumDetail fetchAlbum(Context context, long albumId, Http.CancelToken token)
            throws WikiException {
        requireCredential(context);
        if (albumId <= 0L) {
            throw new WikiException(WikiException.Kind.EMPTY, "缺少专辑 ID");
        }
        JSONObject root = NetEaseWeApi.post("/api/v1/album/" + albumId, new JSONObject(),
                WikiPrefs.cookie(context), token);
        int code = root.optInt("code", 200);
        if (code == 404) {
            throw new WikiException(WikiException.Kind.EMPTY,
                    "网易云曲库中未找到该专辑（可能刚审核通过尚未同步，或已被下架）");
        }
        ensureOk(root, "专辑详情");
        JSONObject album = root.optJSONObject("album");
        JSONArray songs = root.optJSONArray("songs");
        if (songs == null && album != null) {
            songs = album.optJSONArray("songs");
        }
        List<TrackInfo> tracks = new ArrayList<>();
        if (songs != null) {
            for (int i = 0; i < songs.length(); i++) {
                JSONObject song = songs.optJSONObject(i);
                if (song == null) {
                    continue;
                }
                long id = song.optLong("id", 0L);
                if (id <= 0L) {
                    continue;
                }
                tracks.add(new TrackInfo(id, song.optString("name", ""),
                        artistNames(song.optJSONArray("ar"), song.optJSONArray("artists"))));
            }
        }
        if (tracks.isEmpty()) {
            throw new WikiException(WikiException.Kind.EMPTY,
                    "该专辑暂未包含可播放曲目（刚入库专辑可能正在同步音轨，或整专已下架）");
        }
        String name = album == null ? "" : album.optString("name", "");
        String cover = album == null ? "" : secureCdnUrl(album.optString("picUrl", ""));
        long id = album == null ? albumId : album.optLong("id", albumId);
        return new AlbumDetail(id > 0 ? id : albumId, name, cover, tracks);
    }

    /** 读取指定艺人的近期专辑列表（用于为刚通过的补充专辑定位真实专辑 ID）。 */
    public static List<AlbumBrief> fetchArtistAlbums(Context context, long artistId, int limit,
                                                     Http.CancelToken token) throws WikiException {
        if (artistId <= 0L) {
            return Collections.emptyList();
        }
        JSONObject payload = new JSONObject();
        try {
            payload.put("limit", Math.max(1, Math.min(100, limit)));
            payload.put("offset", 0);
            payload.put("total", true);
        } catch (Exception ignored) {
            // 同上
        }
        JSONObject root = NetEaseWeApi.post("/api/artist/albums/" + artistId, payload,
                WikiPrefs.cookie(context), token);
        ensureOk(root, "艺人专辑");
        return parseAlbumBriefs(root.optJSONArray("hotAlbums"));
    }

    /** 按关键词搜索专辑（补充专辑定位真实专辑 ID 的兜底通道）。 */
    public static List<AlbumBrief> searchAlbums(Context context, String keyword, int limit,
                                                Http.CancelToken token) throws WikiException {
        if (keyword == null || keyword.trim().isEmpty()) {
            return Collections.emptyList();
        }
        JSONObject payload = new JSONObject();
        try {
            payload.put("s", keyword.trim());
            payload.put("type", 10);
            payload.put("limit", Math.max(1, Math.min(30, limit)));
            payload.put("offset", 0);
            payload.put("total", true);
        } catch (Exception ignored) {
            // 同上
        }
        JSONObject root = NetEaseWeApi.post("/api/cloudsearch/pc", payload,
                WikiPrefs.cookie(context), token);
        ensureOk(root, "专辑搜索");
        JSONObject result = root.optJSONObject("result");
        return parseAlbumBriefs(result == null ? null : result.optJSONArray("albums"));
    }

    private static List<AlbumBrief> parseAlbumBriefs(@Nullable JSONArray arr) {
        List<AlbumBrief> out = new ArrayList<>();
        if (arr == null) {
            return out;
        }
        for (int i = 0; i < arr.length(); i++) {
            JSONObject obj = arr.optJSONObject(i);
            if (obj == null) {
                continue;
            }
            long id = obj.optLong("id", 0L);
            String name = obj.optString("name", "").trim();
            if (id <= 0L || name.isEmpty()) {
                continue;
            }
            String artists = artistNames(obj.optJSONArray("artists"), null);
            if (artists.isEmpty()) {
                JSONObject ar = obj.optJSONObject("artist");
                if (ar != null) {
                    artists = ar.optString("name", "").trim();
                }
            }
            out.add(new AlbumBrief(id, name, artists, obj.optInt("size", 0),
                    obj.optLong("publishTime", 0L)));
        }
        return out;
    }

    private static String artistNames(JSONArray first, JSONArray second) {
        JSONArray array = first != null ? first : second;
        if (array == null) {
            return "";
        }
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < array.length(); i++) {
            JSONObject artist = array.optJSONObject(i);
            String name = artist == null ? "" : artist.optString("name", "").trim();
            if (name.isEmpty()) {
                continue;
            }
            if (sb.length() > 0) {
                sb.append(" / ");
            }
            sb.append(name);
        }
        return sb.toString();
    }

    /**
     * 网易云 CDN 地址协议升级（音频 / 封面通用）。
     *
     * <p>接口返回的多为 {@code http://m*.music.126.net/...} 或
     * {@code http://p*.music.126.net/...}；应用 targetSdk 34 默认禁止明文流量，
     * MediaPlayer 与图片请求都会失败。网易云 CDN 全站支持 HTTPS，因此统一升级。
     */
    private static String secureCdnUrl(String url) {
        if (url == null) {
            return "";
        }
        String value = url.trim();
        if (value.isEmpty() || "null".equals(value)) {
            return "";
        }
        String lower = value.toLowerCase(java.util.Locale.ROOT);
        if (lower.startsWith("http://")) {
            String host = lower.substring("http://".length());
            int slash = host.indexOf('/');
            if (slash >= 0) {
                host = host.substring(0, slash);
            }
            if (host.endsWith(".music.126.net") || host.endsWith(".126.net")
                    || host.endsWith(".music.163.com")) {
                return "https://" + value.substring("http://".length());
            }
        }
        return value;
    }

    // ------------------------------------------------------------------
    // 歌单
    // ------------------------------------------------------------------

    /** 歌单名称最大长度（网易云新建歌单限制）。 */
    public static final int MAX_PLAYLIST_NAME_LENGTH = 40;

    /**
     * 规整并校验新建歌单名称（纯函数，双 UI 与单测共用）。
     *
     * @throws WikiException 名称为空或超过 {@value #MAX_PLAYLIST_NAME_LENGTH} 字时抛出
     */
    public static String normalizeCreatePlaylistName(@Nullable String raw) throws WikiException {
        String trimmed = raw == null ? "" : raw.trim();
        if (trimmed.isEmpty()) {
            throw new WikiException(WikiException.Kind.EMPTY, "请输入歌单名称");
        }
        if (trimmed.length() > MAX_PLAYLIST_NAME_LENGTH) {
            throw new WikiException(WikiException.Kind.EMPTY,
                    "歌单名称不能超过 " + MAX_PLAYLIST_NAME_LENGTH + " 字（当前 "
                            + trimmed.length() + " 字）");
        }
        return trimmed;
    }

    /**
     * 解析 {@code /api/playlist/create} 返回的新建歌单响应（纯函数，便于单测验证）。
     *
     * <p>兼容完整 {@code playlist} 对象以及仅返回顶层 {@code id} 的精简响应。
     */
    public static Playlist parseCreatedPlaylist(@Nullable JSONObject root,
                                                @Nullable String fallbackName,
                                                long currentUid) throws WikiException {
        ensureOk(root, "创建歌单");
        JSONObject playlistObj = root.optJSONObject("playlist");
        long id = playlistObj == null ? 0L : playlistObj.optLong("id", 0L);
        if (id <= 0L) {
            id = root.optLong("id", 0L);
        }
        if (id <= 0L) {
            throw new WikiException(WikiException.Kind.BAD_JSON, "创建歌单失败：服务端未返回歌单 ID");
        }
        String safeFallback = fallbackName == null ? "" : fallbackName.trim();
        if (playlistObj != null) {
            Playlist parsed = parsePlaylistItem(playlistObj, currentUid);
            long fallbackTime = playlistObj.optLong("createTime", 0L);
            if (parsed != null) {
                long creatorUid = parsed.creatorUserId > 0L
                        ? parsed.creatorUserId : Math.max(0L, currentUid);
                long updateTime = parsed.updateTime > 0L ? parsed.updateTime : fallbackTime;
                if (creatorUid == parsed.creatorUserId && updateTime == parsed.updateTime) {
                    return parsed;
                }
                return new Playlist(parsed.id, parsed.name, parsed.trackCount, parsed.coverUrl,
                        parsed.trackUpdateTime, updateTime, parsed.subscribed, parsed.specialType,
                        creatorUid, parsed.creatorName, parsed.shared, parsed.collaborator);
            }
            String objName = playlistObj.optString("name", "").trim();
            if ("null".equalsIgnoreCase(objName) || objName.isEmpty()) {
                objName = safeFallback;
            }
            long updateTime = playlistObj.optLong("updateTime", fallbackTime);
            long trackUpdateTime = playlistObj.optLong("trackUpdateTime", 0L);
            return new Playlist(
                    id,
                    objName,
                    Math.max(0, playlistObj.optInt("trackCount", 0)),
                    secureCdnUrl(playlistObj.optString("coverImgUrl", "")),
                    trackUpdateTime,
                    updateTime,
                    false,
                    playlistObj.optInt("specialType", 0),
                    Math.max(0L, currentUid),
                    "",
                    false,
                    false
            );
        }
        return new Playlist(id, safeFallback, 0, "", 0L, 0L, false, 0,
                Math.max(0L, currentUid), "", false, false);
    }

    /**
     * 新建用户歌单（{@code /api/playlist/create}，双 UI 共用）。
     *
     * @param name      歌单名称（自动去首尾空白并校验非空与长度）
     * @param isPrivate 是否为仅自己可见的私密歌单（{@code privacy="10"}；公开为 {@code "0"}）
     */
    public static Playlist createPlaylist(Context context, String name, boolean isPrivate,
                                          Http.CancelToken token) throws WikiException {
        requireCredential(context);
        String cleanName = normalizeCreatePlaylistName(name);
        JSONObject payload = new JSONObject();
        try {
            payload.put("name", cleanName);
            payload.put("privacy", isPrivate ? "10" : "0");
            payload.put("type", "NORMAL");
        } catch (Exception ignored) {
            // 字段名固定且都是字符串，不会失败
        }
        JSONObject root = NetEaseWeApi.post("/api/playlist/create", payload,
                WikiPrefs.cookie(context), token);
        ensureOk(root, "创建歌单");
        return parseCreatedPlaylist(root, cleanName, SessionManager.userId(context));
    }

    /** 用户自建 / 收藏的歌单列表。 */
    public static List<Playlist> fetchPlaylists(Context context, long uid, Http.CancelToken token)
            throws WikiException {
        requireCredential(context);
        if (uid <= 0L) {
            throw new WikiException(WikiException.Kind.NO_CREDENTIAL, "尚未登录账号，无法读取歌单");
        }
        JSONObject payload = new JSONObject();
        try {
            payload.put("uid", uid);
            payload.put("limit", 1000);
            payload.put("offset", 0);
        } catch (Exception ignored) {
            // 同上
        }
        JSONObject root = NetEaseWeApi.post("/api/user/playlist", payload,
                WikiPrefs.cookie(context), token);
        ensureOk(root, "歌单列表");
        JSONArray list = root.optJSONArray("playlist");
        List<Playlist> raw = new ArrayList<>();
        if (list != null) {
            for (int i = 0; i < list.length(); i++) {
                Playlist parsed = parsePlaylistItem(list.optJSONObject(i), uid);
                if (parsed != null) {
                    raw.add(parsed);
                }
            }
        }
        return filterWritablePlaylists(raw, uid);
    }

    /** 解析单条 `/api/user/playlist` 歌单记录（含所有者与共享协作者判定，便于单测验证）。 */
    @Nullable
    static Playlist parsePlaylistItem(@Nullable JSONObject item, long currentUid) {
        if (item == null) {
            return null;
        }
        long id = item.optLong("id", 0L);
        String name = item.optString("name", "").trim();
        if (id <= 0L || name.isEmpty()) {
            return null;
        }
        String cover = secureCdnUrl(item.optString("coverImgUrl", ""));
        long trackUpdateTime = item.optLong("trackUpdateTime", 0L);
        long updateTime = item.optLong("updateTime", 0L);
        boolean subscribed = item.optBoolean("subscribed", false);
        int specialType = item.optInt("specialType", 0);

        JSONObject creator = item.optJSONObject("creator");
        long creatorUserId = creator != null ? creator.optLong("userId", 0L) : 0L;
        if (creatorUserId <= 0L) {
            creatorUserId = item.optLong("userId", 0L);
        }
        String creatorName = creator == null ? "" : creator.optString("nickname", "").trim();
        if ("null".equalsIgnoreCase(creatorName)) {
            creatorName = "";
        }

        JSONArray sharedUsers = item.optJSONArray("sharedUsers");
        boolean hasSharedUsers = sharedUsers != null && sharedUsers.length() > 0;
        boolean inSharedUsers = containsUserId(sharedUsers, currentUid);
        boolean isOwner = currentUid > 0L && creatorUserId > 0L && creatorUserId == currentUid;
        // 网易云官方边界：用户仅仅收藏的他人歌单 subscribed=true 且既非创建者也非协作者，绝不能视为共享歌单；
        // 仅当用户是创建者（含发起共享）或以协作者身份加入（sharedUsers 包含本人，或非收藏态他人创建的歌单）才视为可写入歌单。
        boolean collaborator = !isOwner && (inSharedUsers || (!subscribed && creatorUserId > 0L && currentUid > 0L));
        boolean shared = (specialType == 200 || hasSharedUsers || collaborator) && (isOwner || collaborator);
        return new Playlist(id, name, item.optInt("trackCount", 0), cover,
                trackUpdateTime, updateTime, subscribed, specialType,
                creatorUserId, creatorName, shared, collaborator);
    }

    private static boolean containsUserId(@Nullable JSONArray users, long targetUid) {
        if (users == null || targetUid <= 0L) {
            return false;
        }
        for (int i = 0; i < users.length(); i++) {
            Object entry = users.opt(i);
            if (entry instanceof Number) {
                if (((Number) entry).longValue() == targetUid) {
                    return true;
                }
            } else if (entry instanceof JSONObject) {
                JSONObject obj = (JSONObject) entry;
                long uid = obj.optLong("userId", obj.optLong("id", 0L));
                if (uid == targetUid) {
                    return true;
                }
            }
        }
        return false;
    }

    /**
     * 判定一条歌单是否属于当前用户可写入的歌单边界（纯函数，双 UI 共用）：
     * <ul>
     *   <li>用户自建歌单 / 用户创建的共享歌单（{@code creatorUserId == currentUid}）→ 可写入；</li>
     *   <li>用户作为协作者参与的共享歌单（{@code collaborator == true}）→ 可写入；</li>
     *   <li>用户仅仅收藏的他人歌单（{@code subscribed == true} 且非创建者、非协作者）→ 严格排除。</li>
     * </ul>
     */
    public static boolean isWritablePlaylist(@Nullable Playlist playlist, long currentUid) {
        if (playlist == null || playlist.id <= 0L) {
            return false;
        }
        if (currentUid > 0L && playlist.creatorUserId > 0L && playlist.creatorUserId == currentUid) {
            return true;
        }
        if (playlist.collaborator) {
            return true;
        }
        return !playlist.subscribed;
    }

    /** 过滤掉用户仅收藏的他人歌单，仅保留自建与本人拥有创建/协作权限的共享歌单。 */
    public static List<Playlist> filterWritablePlaylists(@Nullable List<Playlist> source, long currentUid) {
        if (source == null || source.isEmpty()) {
            return Collections.emptyList();
        }
        List<Playlist> out = new ArrayList<>(source.size());
        for (Playlist playlist : source) {
            if (isWritablePlaylist(playlist, currentUid)) {
                out.add(playlist);
            }
        }
        return out;
    }

    /**
     * 按用户所选排序方式重排歌单列表（纯函数，双 UI 共用）。
     *
     * <p>「按最近收藏时间排序」遵循网易云官方逻辑：以服务端 {@code trackUpdateTime}
     * （共享歌单被其他协作者新增收藏时同样会刷新该字段）与本机近期写入时间戳的最大值降序排列，
     * 时间一致时保持服务端原始顺序。
     */
    public static List<Playlist> sortPlaylists(@Nullable List<Playlist> source,
                                               boolean byRecentFavorite,
                                               @Nullable java.util.Map<Long, Long> localRecentUsage) {
        if (source == null || source.isEmpty()) {
            return Collections.emptyList();
        }
        List<Playlist> copy = new ArrayList<>(source);
        if (!byRecentFavorite) {
            return copy;
        }
        java.util.Map<Long, Integer> originalIndex = new java.util.HashMap<>(copy.size());
        for (int i = 0; i < copy.size(); i++) {
            originalIndex.put(copy.get(i).id, i);
        }
        Collections.sort(copy, (a, b) -> {
            long ta = effectivePlaylistTime(a, localRecentUsage);
            long tb = effectivePlaylistTime(b, localRecentUsage);
            int cmp = Long.compare(tb, ta);
            if (cmp != 0) {
                return cmp;
            }
            Integer ia = originalIndex.get(a.id);
            Integer ib = originalIndex.get(b.id);
            return Integer.compare(ia == null ? 0 : ia, ib == null ? 0 : ib);
        });
        return copy;
    }

    private static long effectivePlaylistTime(Playlist playlist,
                                              @Nullable java.util.Map<Long, Long> localRecentUsage) {
        long serverTime = playlist.recentActivityTime();
        if (localRecentUsage == null) {
            return serverTime;
        }
        Long localTime = localRecentUsage.get(playlist.id);
        return localTime != null && localTime > serverTime ? localTime : serverTime;
    }

    /**
     * 把单曲加入歌单。
     *
     * <p>服务端对「已在歌单中」的重复提交不保证幂等：调用方应先用
     * {@link #fetchPlaylistTrackIds} 判断，或在请求期间禁用按钮，
     * 避免重复点击造成多次写入。
     */
    public static void addTrackToPlaylist(Context context, long playlistId, long songId,
                                          Http.CancelToken token) throws WikiException {
        List<Long> ids = new ArrayList<>(1);
        ids.add(songId);
        addTracksToPlaylist(context, playlistId, ids, token);
    }

    /** 批量加入歌单（专辑收藏使用）。 */
    public static void addTracksToPlaylist(Context context, long playlistId,
                                           List<Long> songIds, Http.CancelToken token)
            throws WikiException {
        addTracksToPlaylistDetailed(context, playlistId, songIds, token);
    }

    /**
     * 批量加入歌单并返回精准的新增 / 重复统计（直接识别网易云 502 重复状态，单曲场景免拉歌单详情大包）。
     */
    public static AddTracksResult addTracksToPlaylistDetailed(Context context, long playlistId,
                                                              List<Long> songIds,
                                                              Http.CancelToken token)
            throws WikiException {
        requireCredential(context);
        if (playlistId <= 0L) {
            throw new WikiException(WikiException.Kind.EMPTY, "歌单不存在或已失效");
        }
        if (songIds == null || songIds.isEmpty()) {
            throw new WikiException(WikiException.Kind.EMPTY, "没有可加入的曲目");
        }
        StringBuilder array = new StringBuilder("[");
        for (int i = 0; i < songIds.size(); i++) {
            if (i > 0) {
                array.append(',');
            }
            array.append(songIds.get(i));
        }
        array.append(']');
        JSONObject payload = new JSONObject();
        try {
            payload.put("op", "add");
            payload.put("pid", playlistId);
            payload.put("trackIds", array.toString());
            payload.put("imme", "true");
        } catch (Exception ignored) {
            // 同上
        }
        JSONObject root = NetEaseWeApi.post("/api/playlist/manipulate/tracks", payload,
                WikiPrefs.cookie(context), token);
        ensureOk(root, "加入歌单");
        int status = root.optInt("status", 0);
        JSONObject body = root.optJSONObject("body");
        int inner = body == null ? root.optInt("code", 0) : body.optInt("code", 0);
        String message = body == null ? root.optString("message", "") : body.optString("message", "");
        if (inner == 502 || (message != null && (message.contains("重复") || message.contains("已存在")))) {
            return new AddTracksResult(0, songIds.size());
        }
        if (status != 0 && status != 200 && inner != 200) {
            throw new WikiException(WikiException.Kind.EMPTY,
                    "歌单操作未生效（服务端返回 " + (inner != 0 ? inner : status)
                            + (message == null || message.isEmpty() ? "" : "：" + message) + "）");
        }
        if (inner != 0 && inner != 200) {
            throw new WikiException(WikiException.Kind.EMPTY,
                    "歌单操作未生效（服务端返回 " + inner
                            + (message == null || message.isEmpty() ? "" : "：" + message) + "）");
        }
        return new AddTracksResult(songIds.size(), 0);
    }

    // ------------------------------------------------------------------
    // 收藏 / 取消收藏专辑（官方「我的专辑」收藏接口，与加入歌单相互独立）
    // ------------------------------------------------------------------

    /** 读取本会话内缓存的专辑收藏状态（未知返回 null）。 */
    @Nullable
    public static Boolean peekAlbumSubscribed(long albumId) {
        return albumId > 0L ? ALBUM_SUB_CACHE.get(albumId) : null;
    }

    /** 清空专辑收藏状态缓存（切换账号 / 退出登录时调用）。 */
    public static void clearAlbumSubscribedCache() {
        ALBUM_SUB_CACHE.clear();
    }

    /**
     * 查询当前账号是否已收藏指定专辑（{@code /api/album/detail/dynamic}）。
     * 该状态对应网易云官方「收藏专辑 / 我的专辑」，与是否将曲目加入歌单无关。
     */
    public static boolean fetchAlbumSubscribed(Context context, long albumId,
                                               @Nullable Http.CancelToken token)
            throws WikiException {
        requireCredential(context);
        if (albumId <= 0L) {
            throw new WikiException(WikiException.Kind.EMPTY, "无效的专辑 ID");
        }
        JSONObject payload = new JSONObject();
        try {
            payload.put("id", albumId);
        } catch (Exception ignored) {
            // 同上
        }
        JSONObject root = NetEaseWeApi.post("/api/album/detail/dynamic", payload,
                WikiPrefs.cookie(context), token);
        ensureOk(root, "读取专辑收藏状态");
        boolean isSub = root.optBoolean("isSub", false);
        ALBUM_SUB_CACHE.put(albumId, isSub);
        return isSub;
    }

    /**
     * 收藏或取消收藏整张专辑到网易云「我的专辑」（{@code /api/album/sub} / {@code /api/album/unsub}）。
     * 该操作仅作用于专辑实体本身，不会将专辑曲目写入任何歌单。
     */
    public static void setAlbumSubscribed(Context context, long albumId, boolean subscribe,
                                          @Nullable Http.CancelToken token)
            throws WikiException {
        requireCredential(context);
        if (albumId <= 0L) {
            throw new WikiException(WikiException.Kind.EMPTY, "无效的专辑 ID");
        }
        JSONObject payload = new JSONObject();
        try {
            payload.put("id", albumId);
            payload.put("t", subscribe ? 1 : 0);
        } catch (Exception ignored) {
            // 同上
        }
        String path = subscribe ? "/api/album/sub" : "/api/album/unsub";
        JSONObject root = NetEaseWeApi.post(path, payload, WikiPrefs.cookie(context), token);
        int code = root == null ? -1 : root.optInt("code", 200);
        String msg = root == null ? "" : root.optString("message", root.optString("msg", ""));
        // 幂等兜底：已收藏再次收藏或未收藏再次取消时直接同步最终态
        if (subscribe && (code == 501 || (msg != null && msg.contains("已收藏")))) {
            ALBUM_SUB_CACHE.put(albumId, true);
            return;
        }
        if (!subscribe && (code == 501 || (msg != null && msg.contains("未收藏")))) {
            ALBUM_SUB_CACHE.put(albumId, false);
            return;
        }
        ensureOk(root, subscribe ? "收藏专辑" : "取消收藏专辑");
        ALBUM_SUB_CACHE.put(albumId, subscribe);
    }

    /** 进程级歌单曲目 ID 轻量缓存：以 (trackUpdateTime, trackCount) 判定是否新鲜，减少重复请求。 */
    private static final class CachedPlaylistTracks {
        final long trackUpdateTime;
        final int trackCount;
        final java.util.Set<Long> trackIds;

        CachedPlaylistTracks(long trackUpdateTime, int trackCount, java.util.Set<Long> trackIds) {
            this.trackUpdateTime = trackUpdateTime;
            this.trackCount = trackCount;
            this.trackIds = trackIds;
        }
    }

    private static final java.util.concurrent.ConcurrentHashMap<Long, CachedPlaylistTracks>
            PLAYLIST_TRACKS_CACHE = new java.util.concurrent.ConcurrentHashMap<>();

    /**
     * 读取歌单内已有的歌曲 ID 集合（带 (trackUpdateTime, trackCount) 一致性缓存），
     * 用于加入歌单抽屉按官方逻辑标注「已添加」状态。
     */
    public static java.util.Set<Long> fetchPlaylistTrackIdsCached(Context context,
                                                                  Playlist playlist,
                                                                  Http.CancelToken token)
            throws WikiException {
        if (playlist == null || playlist.id <= 0L) {
            return Collections.emptySet();
        }
        CachedPlaylistTracks cached = PLAYLIST_TRACKS_CACHE.get(playlist.id);
        long verTime = playlist.recentActivityTime();
        if (cached != null && cached.trackUpdateTime == verTime
                && cached.trackCount == playlist.trackCount) {
            return new java.util.HashSet<>(cached.trackIds);
        }
        java.util.Set<Long> fresh = fetchPlaylistTrackIds(context, playlist.id, token);
        PLAYLIST_TRACKS_CACHE.put(playlist.id, new CachedPlaylistTracks(verTime, playlist.trackCount,
                new java.util.HashSet<>(fresh)));
        return fresh;
    }

    /** 写入成功后即时把新增曲目回写至本地缓存，确保再次打开歌单抽屉立刻显示「已添加」。 */
    public static void recordPlaylistTracksAdded(long playlistId, @Nullable List<Long> songIds) {
        if (playlistId <= 0L || songIds == null || songIds.isEmpty()) {
            return;
        }
        CachedPlaylistTracks cached = PLAYLIST_TRACKS_CACHE.get(playlistId);
        if (cached == null) {
            return;
        }
        java.util.Set<Long> merged = new java.util.HashSet<>(cached.trackIds);
        int before = merged.size();
        for (Long id : songIds) {
            if (id != null && id > 0L) {
                merged.add(id);
            }
        }
        int delta = merged.size() - before;
        if (delta > 0) {
            PLAYLIST_TRACKS_CACHE.put(playlistId,
                    new CachedPlaylistTracks(cached.trackUpdateTime, cached.trackCount + delta, merged));
        }
    }

    /** 纯函数：计算歌单相对待添加曲目列表的包含状态（单曲/多曲双端共用）。 */
    public static PlaylistContainState computePlaylistContainState(@Nullable java.util.Set<Long> existing,
                                                                   @Nullable List<Long> targetSongIds) {
        if (targetSongIds == null || targetSongIds.isEmpty()) {
            return new PlaylistContainState(0, 0);
        }
        java.util.Set<Long> uniqueTargets = new java.util.LinkedHashSet<>();
        for (Long id : targetSongIds) {
            if (id != null && id > 0L) {
                uniqueTargets.add(id);
            }
        }
        if (uniqueTargets.isEmpty()) {
            return new PlaylistContainState(0, 0);
        }
        if (existing == null || existing.isEmpty()) {
            return new PlaylistContainState(0, uniqueTargets.size());
        }
        int matched = 0;
        for (Long id : uniqueTargets) {
            if (existing.contains(id)) {
                matched++;
            }
        }
        return new PlaylistContainState(matched, uniqueTargets.size());
    }

    /**
     * 读取歌单内已有的歌曲 ID 集合，用于多曲目加入歌单的轻量去重。
     *
     * <p>设置 {@code n=0, s=0} 仅拉取轻量 {@code trackIds} 全量 ID 数组（不下载冗余曲目详情与收藏者列表），
     * 响应体缩小约 10–20 倍且支持超过 500 首的大歌单。
     */
    public static java.util.Set<Long> fetchPlaylistTrackIds(Context context, long playlistId,
                                                            Http.CancelToken token)
            throws WikiException {
        requireCredential(context);
        JSONObject payload = new JSONObject();
        try {
            payload.put("id", playlistId);
            payload.put("n", 0);
            payload.put("s", 0);
        } catch (Exception ignored) {
            // 同上
        }
        JSONObject root = NetEaseWeApi.post("/api/v6/playlist/detail", payload,
                WikiPrefs.cookie(context), token);
        ensureOk(root, "歌单详情");
        JSONObject playlist = root.optJSONObject("playlist");
        JSONArray tracks = playlist == null ? null : playlist.optJSONArray("trackIds");
        java.util.Set<Long> ids = new java.util.HashSet<>();
        if (tracks != null) {
            for (int i = 0; i < tracks.length(); i++) {
                JSONObject item = tracks.optJSONObject(i);
                long id = item == null ? 0L : item.optLong("id", 0L);
                if (id > 0L) {
                    ids.add(id);
                }
            }
        }
        return ids;
    }

    // ------------------------------------------------------------------
    // 评论
    // ------------------------------------------------------------------

    public static String songThreadId(long songId) {
        return THREAD_SONG_PREFIX + songId;
    }

    public static String albumThreadId(long albumId) {
        return THREAD_ALBUM_PREFIX + albumId;
    }

    /** 读取评论（只读，用于评论入口的列表展示）。 */
    public static CommentPage fetchComments(Context context, String threadId, int offset,
                                            int limit, Http.CancelToken token)
            throws WikiException {
        requireCredential(context);
        JSONObject payload = new JSONObject();
        try {
            payload.put("rid", threadId);
            payload.put("offset", Math.max(0, offset));
            payload.put("limit", Math.max(1, Math.min(100, limit)));
            payload.put("total", "false");
        } catch (Exception ignored) {
            // 同上
        }
        JSONObject root = NetEaseWeApi.post("/api/v1/resource/comments/" + threadId, payload,
                WikiPrefs.cookie(context), token);
        ensureOk(root, "评论列表");
        List<Comment> items = new ArrayList<>();
        java.util.Set<Long> seenIds = new java.util.HashSet<>();
        if (offset <= 0) {
            JSONArray hotArray = root.optJSONArray("hotComments");
            if (hotArray != null) {
                for (int i = 0; i < hotArray.length(); i++) {
                    Comment parsed = parseCommentItem(hotArray.optJSONObject(i), true);
                    if (parsed != null && (parsed.commentId <= 0L || seenIds.add(parsed.commentId))) {
                        items.add(parsed);
                    }
                }
            }
        }
        JSONArray array = root.optJSONArray("comments");
        if (array != null) {
            for (int i = 0; i < array.length(); i++) {
                Comment parsed = parseCommentItem(array.optJSONObject(i), false);
                if (parsed != null && (parsed.commentId <= 0L || seenIds.add(parsed.commentId))) {
                    items.add(parsed);
                }
            }
        }
        return new CommentPage(items, root.optInt("total", items.size()),
                root.optBoolean("more", false));
    }

    /**
     * 按排序方式拉取评论（推荐 / 最热 / 最新）：
     * 优先调用网易云新版 `/api/comment/new`（支持 sortType 与 cursor 分页），
     * 若接口异常或不支持则自动无缝回退旧版 `/api/v1/resource/comments/{threadId}`。
     */
    public static CommentPage fetchCommentsSorted(Context context, String threadId,
                                                  CommentSort sort, int pageNo, int pageSize,
                                                  @Nullable String cursor, Http.CancelToken token)
            throws WikiException {
        requireCredential(context);
        CommentSort effectiveSort = sort == null ? CommentSort.RECOMMEND : sort;
        int safePageNo = Math.max(1, pageNo);
        int safePageSize = Math.max(1, Math.min(50, pageSize));
        long resId = threadResourceId(threadId);
        if (resId <= 0L) {
            return fetchComments(context, threadId, (safePageNo - 1) * safePageSize, safePageSize, token);
        }
        try {
            JSONObject payload = new JSONObject();
            payload.put("threadId", threadId);
            payload.put("type", threadResourceTypeInt(threadId));
            payload.put("id", String.valueOf(resId));
            payload.put("pageNo", safePageNo);
            payload.put("pageSize", safePageSize);
            payload.put("sortType", effectiveSort.sortType);
            payload.put("showInner", true);
            if (effectiveSort == CommentSort.LATEST && safePageNo > 1
                    && cursor != null && !cursor.trim().isEmpty()) {
                payload.put("cursor", cursor.trim());
            } else {
                payload.put("cursor", "0");
            }
            // 优先走 App 端 EAPI `/api/comment/resource/comments/get`：
            // 网易云 `/api/v2/resource/comments`（含 WEAPI）会把 <c0m_cvt> 云端动态表情剥离成纯文本 [xxx]，
            // 仅 App 端 `/api/comment/resource/comments/get` 返回官方原始 richContent（纯文本评论为 null，官方表情带 <c0m_cvt>）。
            JSONObject eapiPayload = new JSONObject();
            eapiPayload.put("threadId", threadId);
            eapiPayload.put("pageNo", safePageNo);
            eapiPayload.put("pageSize", safePageSize);
            eapiPayload.put("sortType", effectiveSort.sortType);
            eapiPayload.put("showInner", true);
            eapiPayload.put("cursor", payload.optString("cursor", "0"));
            JSONObject root = null;
            try {
                root = NetEaseEapi.post("/api/comment/resource/comments/get", eapiPayload,
                        WikiPrefs.deviceId(context), WikiPrefs.cookie(context), token);
            } catch (Exception eapiErr) {
                Log.d(TAG, "EAPI 评论列表降级 WEAPI：" + eapiErr.getMessage());
            }
            if (root == null || root.optInt("code", -1) != 200 || root.optJSONObject("data") == null) {
                root = NetEaseWeApi.post("/api/v2/resource/comments", payload,
                        WikiPrefs.cookie(context), token);
            }
            if (root != null && root.optInt("code", -1) == 200) {
                JSONObject data = root.optJSONObject("data");
                if (data != null) {
                    List<Comment> items = new ArrayList<>();
                    java.util.Set<Long> seenIds = new java.util.HashSet<>();
                    JSONArray array = data.optJSONArray("comments");
                    if (array != null) {
                        for (int i = 0; i < array.length(); i++) {
                            Comment parsed = parseCommentItem(array.optJSONObject(i),
                                    effectiveSort == CommentSort.HOT);
                            if (parsed != null && (parsed.commentId <= 0L || seenIds.add(parsed.commentId))) {
                                items.add(parsed);
                            }
                        }
                    }
                    int totalCount = data.optInt("totalCount", items.size());
                    boolean hasMore = data.optBoolean("hasMore", false);
                    String nextCursor = data.optString("cursor", "");
                    if ("null".equals(nextCursor)) {
                        nextCursor = "";
                    }
                    if (nextCursor.isEmpty() && !items.isEmpty()) {
                        long lastTime = items.get(items.size() - 1).time;
                        if (lastTime > 0L) {
                            nextCursor = String.valueOf(lastTime);
                        }
                    }
                    return new CommentPage(items, Math.max(totalCount, items.size()), hasMore, nextCursor);
                }
            }
        } catch (WikiException e) {
            if (e.getKind() == WikiException.Kind.NO_CREDENTIAL) {
                throw e;
            }
            Log.d(TAG, "新版排序评论接口降级旧接口：" + e.getMessage());
        } catch (Exception e) {
            Log.d(TAG, "新版排序评论接口降级旧接口：" + e.getMessage());
        }
        return fetchComments(context, threadId, (safePageNo - 1) * safePageSize, safePageSize, token);
    }

    /** 读取指定顶层评论下的楼层回复列表（`/api/comment/floor/get`）。 */
    public static FloorCommentPage fetchFloorComments(Context context, String threadId,
                                                      long parentCommentId, int limit,
                                                      long time, Http.CancelToken token)
            throws WikiException {
        requireCredential(context);
        long resId = threadResourceId(threadId);
        if (resId <= 0L || parentCommentId <= 0L) {
            throw new WikiException(WikiException.Kind.EMPTY, "缺少楼层评论目标");
        }
        JSONObject payload = new JSONObject();
        try {
            payload.put("parentCommentId", parentCommentId);
            payload.put("threadId", threadId);
            payload.put("id", String.valueOf(resId));
            payload.put("type", threadResourceTypeInt(threadId));
            payload.put("limit", Math.max(1, Math.min(50, limit)));
            payload.put("time", Math.max(0L, time));
        } catch (Exception ignored) {
            // 同上
        }
        JSONObject root = null;
        try {
            root = NetEaseEapi.post("/api/resource/comment/floor/get", payload,
                    WikiPrefs.deviceId(context), WikiPrefs.cookie(context), token);
        } catch (Exception eapiErr) {
            Log.d(TAG, "EAPI 楼层回复降级 WEAPI：" + eapiErr.getMessage());
        }
        if (root == null || root.optInt("code", -1) != 200 || root.optJSONObject("data") == null) {
            root = NetEaseWeApi.post("/api/resource/comment/floor/get", payload,
                    WikiPrefs.cookie(context), token);
        }
        ensureOk(root, "楼层回复");
        JSONObject data = root.optJSONObject("data");
        if (data == null) {
            return new FloorCommentPage(null, Collections.<Comment>emptyList(), 0, false, 0L);
        }
        Comment owner = parseCommentItem(data.optJSONObject("ownerComment"), false);
        List<Comment> items = new ArrayList<>();
        java.util.Set<Long> seenIds = new java.util.HashSet<>();
        JSONArray array = data.optJSONArray("comments");
        if (array != null) {
            for (int i = 0; i < array.length(); i++) {
                Comment parsed = parseCommentItem(array.optJSONObject(i), false);
                if (parsed != null && (parsed.commentId <= 0L || seenIds.add(parsed.commentId))) {
                    items.add(parsed);
                }
            }
        }
        int totalCount = data.optInt("totalCount", items.size());
        boolean hasMore = data.optBoolean("hasMore", false);
        long nextTime = data.optLong("time", 0L);
        if (nextTime <= 0L && !items.isEmpty()) {
            nextTime = items.get(items.size() - 1).time;
        }
        return new FloorCommentPage(owner, items, Math.max(totalCount, items.size()), hasMore, nextTime);
    }

    /** 删除本人发布的评论（复用 Watchman / EAPI 双通道写操作）。 */
    public static void deleteComment(Context context, String threadId, long commentId,
                                     Http.CancelToken token) throws WikiException {
        requireCredential(context);
        if (threadId == null || threadId.isEmpty() || commentId <= 0L) {
            throw new WikiException(WikiException.Kind.EMPTY, "缺少要删除的评论目标");
        }
        JSONObject web = new JSONObject();
        JSONObject app = new JSONObject();
        try {
            web.put("threadId", threadId);
            web.put("commentId", commentId);

            app.put("threadId", threadId);
            app.put("commentId", String.valueOf(commentId));
            app.put("resourceType", resourceTypeOf(threadId));
        } catch (Exception ignored) {
            // 同上
        }
        JSONObject root = postWrite(context, "/api/resource/comments/delete", web,
                "/api/resource/comments/delete", app, "删除评论", false, token);
        ensureOk(root, "删除评论");
    }

    @Nullable
    static Comment parseCommentItem(@Nullable JSONObject item, boolean hot) {
        if (item == null) {
            return null;
        }
        JSONObject user = item.optJSONObject("user");
        String nickname = user == null ? "" : user.optString("nickname", "");
        long userId = user == null ? 0L : user.optLong("userId", 0L);
        String avatarUrl = user == null ? "" : secureCdnUrl(user.optString("avatarUrl", ""));
        String content = item.optString("content", "");
        if (content.trim().isEmpty()) {
            return null;
        }
        String richContent = sanitizeOptionalJsonString(item.optString("richContent", ""));
        long time = item.optLong("time", 0L);
        String timeStr = item.optString("timeStr", "").trim();
        String replyNick = "";
        String replyContent = "";
        String replyRichContent = "";
        JSONArray replied = item.optJSONArray("beReplied");
        if (replied != null && replied.length() > 0) {
            JSONObject firstReply = replied.optJSONObject(0);
            if (firstReply != null) {
                JSONObject rUser = firstReply.optJSONObject("user");
                if (rUser != null) {
                    replyNick = rUser.optString("nickname", "").trim();
                }
                replyContent = firstReply.optString("content", "").trim();
                replyRichContent = sanitizeOptionalJsonString(firstReply.optString("richContent", ""));
            }
        }
        String ipLoc = "";
        JSONObject ipObj = item.optJSONObject("ipLocation");
        if (ipObj != null) {
            ipLoc = ipObj.optString("location", "").trim();
            if ("null".equals(ipLoc)) {
                ipLoc = "";
            }
        }
        int replyCount = 0;
        JSONObject floorObj = item.optJSONObject("showFloorComment");
        if (floorObj != null) {
            replyCount = Math.max(0, floorObj.optInt("replyCount", 0));
        }
        long parentCommentId = item.optLong("parentCommentId", 0L);
        return new Comment(item.optLong("commentId", 0L), nickname, content,
                item.optLong("likedCount", 0L), item.optBoolean("liked", false),
                time, timeStr, replyNick, replyContent, ipLoc, hot,
                userId, avatarUrl, replyCount, parentCommentId,
                richContent, replyRichContent);
    }

    private static String sanitizeOptionalJsonString(@Nullable String raw) {
        if (raw == null) {
            return "";
        }
        String trimmed = raw.trim();
        return "null".equalsIgnoreCase(trimmed) ? "" : trimmed;
    }

    /**
     * 点赞 / 取消点赞一条评论。
     *
     * <p>走网页版 {@code /api/v1/comment/like} 与 {@code /api/v1/comment/unlike}，
     * csrf_token 由 {@link NetEaseWeApi} 自动注入。返回值只表示请求被服务端接受，
     * 界面上的计数以服务端返回或重新拉取的结果为准。
     */
    public static void likeComment(Context context, String threadId, long commentId,
                                   boolean like, Http.CancelToken token) throws WikiException {
        requireCredential(context);
        if (threadId == null || threadId.isEmpty() || commentId <= 0L) {
            throw new WikiException(WikiException.Kind.EMPTY, "缺少评论目标");
        }
        JSONObject payload = new JSONObject();
        try {
            payload.put("threadId", threadId);
            payload.put("commentId", commentId);
        } catch (Exception ignored) {
            // 同上
        }
        JSONObject root = postWrite(context,
                like ? "/api/v1/comment/like" : "/api/v1/comment/unlike", payload,
                null, null, like ? "点赞" : "取消点赞", false, token);
        ensureOk(root, like ? "点赞" : "取消点赞");
    }

    /** 网易云单条评论最大字数上限。 */
    public static final int MAX_COMMENT_LENGTH = 140;

    /**
     * 提交一条评论（固定评论快捷按钮使用）。
     *
     * <p>这是会产生公开内容与账号行为的写操作：调用方必须先确认目标线程可用、
     * 内容非空，并在请求期间阻止重复提交。
     *
     * <p>两条通道的字段并不通用，必须分别构造：
     * <ul>
     *   <li>网页通道只需要 {@code threadId + content}；</li>
     *   <li>App 通道（官方 Android 客户端）还要 {@code resourceType / expressionPicId /
     *       bubbleId}，缺了会被判为非法请求。</li>
     * </ul>
     * 先走 App 通道：评论本质上是客户端行为，App 身份配合反作弊 Token 的通过率最高。
     */
    @Nullable
    public static Comment postComment(Context context, String threadId, String content,
                                      Http.CancelToken token) throws WikiException {
        requireCredential(context);
        String text = content == null ? "" : content.trim();
        if (text.isEmpty()) {
            throw new WikiException(WikiException.Kind.EMPTY, "评论内容为空");
        }
        if (text.length() > MAX_COMMENT_LENGTH) {
            throw new WikiException(WikiException.Kind.EMPTY,
                    "评论字数不能超过 " + MAX_COMMENT_LENGTH + " 字（当前 " + text.length() + " 字）");
        }
        if (threadId == null || threadId.isEmpty()) {
            throw new WikiException(WikiException.Kind.EMPTY, "缺少评论目标");
        }
        String richContent = CommentEmojiRegistry.resolveRichContent(context, text, token);
        long resourceId = threadResourceId(threadId);
        JSONObject web = new JSONObject();
        JSONObject app = new JSONObject();
        try {
            web.put("threadId", threadId);
            web.put("content", text);

            app.put("threadId", threadId);
            app.put("content", text);
            app.put("resourceType", resourceTypeOf(threadId));
            if (resourceId > 0L) {
                app.put("resourceId", String.valueOf(resourceId));
            }
            app.put("expressionPicId", "-1");
            app.put("bubbleId", "-1");

            if (richContent != null) {
                web.put("resourceType", resourceTypeOf(threadId));
                if (resourceId > 0L) {
                    web.put("resourceId", String.valueOf(resourceId));
                }
                web.put("expressionPicId", "-1");
                web.put("bubbleId", "-1");
                web.put("richContent", richContent);
                app.put("richContent", richContent);
            }
        } catch (Exception ignored) {
            // 字段名固定且都是字符串，理论上不会走到这里
        }
        // 命中云端动态表情时走官方 v1/resource/comments/add 路径以落库 richContent，普通纯文本保持原路径
        String webPath = richContent != null ? "/api/v1/resource/comments/add" : "/api/resource/comments/add";
        String appPath = richContent != null ? "/api/v1/resource/comments/add" : "/api/resource/comments/add";
        // 优先走网页写通道（os=pc + Watchman 170 字符真令牌实测首跳即 200），失败再降级 App 通道
        JSONObject root = postWrite(context, webPath, web,
                appPath, app, "发表评论", false, token);
        int code = root.optInt("code", 200);
        if (code != 200 && code != 0) {
            throw new WikiException(WikiException.Kind.EMPTY, "评论未发布（服务端返回 " + code + "）");
        }
        Comment parsed = parseCommentItem(root.optJSONObject("comment"), false);
        if (parsed != null) {
            return parsed;
        }
        Log.d(TAG, "评论接口返回成功但无 comment 实体，生成本地乐观回显条目");
        return new Comment(0L, SessionManager.displayName(context), text,
                0L, false, System.currentTimeMillis(), "刚刚", "", "", "", false,
                SessionManager.userId(context), SessionManager.avatarUrl(context), 0, 0L,
                richContent == null ? "" : richContent, "");
    }

    /**
     * 回复指定评论（双 UI 共享：复写与 postComment 同一套双通道与反作弊凭据）。
     */
    @Nullable
    public static Comment replyComment(Context context, String threadId, long commentId,
                                       String content, Http.CancelToken token) throws WikiException {
        requireCredential(context);
        String text = content == null ? "" : content.trim();
        if (text.isEmpty()) {
            throw new WikiException(WikiException.Kind.EMPTY, "评论内容为空");
        }
        if (text.length() > MAX_COMMENT_LENGTH) {
            throw new WikiException(WikiException.Kind.EMPTY,
                    "评论字数不能超过 " + MAX_COMMENT_LENGTH + " 字（当前 " + text.length() + " 字）");
        }
        if (threadId == null || threadId.isEmpty() || commentId <= 0L) {
            throw new WikiException(WikiException.Kind.EMPTY, "缺少回复目标");
        }
        String richContent = CommentEmojiRegistry.resolveRichContent(context, text, token);
        long resourceId = threadResourceId(threadId);
        JSONObject web = new JSONObject();
        JSONObject app = new JSONObject();
        try {
            web.put("threadId", threadId);
            web.put("commentId", commentId);
            web.put("content", text);

            app.put("threadId", threadId);
            app.put("commentId", String.valueOf(commentId));
            app.put("content", text);
            app.put("resourceType", resourceTypeOf(threadId));
            if (resourceId > 0L) {
                app.put("resourceId", String.valueOf(resourceId));
            }
            app.put("expressionPicId", "-1");
            app.put("bubbleId", "-1");

            if (richContent != null) {
                web.put("resourceType", resourceTypeOf(threadId));
                if (resourceId > 0L) {
                    web.put("resourceId", String.valueOf(resourceId));
                }
                web.put("expressionPicId", "-1");
                web.put("bubbleId", "-1");
                web.put("richContent", richContent);
                app.put("richContent", richContent);
            }
        } catch (Exception ignored) {
            // 同上
        }
        // 同 postComment：命中云端动态表情时走官方 v1/resource/comments/reply 路径以落库 richContent
        String webPath = richContent != null ? "/api/v1/resource/comments/reply" : "/api/v1/comment/reply";
        String appPath = richContent != null ? "/api/v1/resource/comments/reply" : "/api/resource/comments/reply";
        JSONObject root = postWrite(context, webPath, web,
                appPath, app, "回复评论", false, token);
        int code = root.optInt("code", 200);
        if (code != 200 && code != 0) {
            throw new WikiException(WikiException.Kind.EMPTY, "回复未发布（服务端返回 " + code + "）");
        }
        Comment parsed = parseCommentItem(root.optJSONObject("comment"), false);
        if (parsed != null) {
            return parsed;
        }
        return new Comment(0L, SessionManager.displayName(context), text,
                0L, false, System.currentTimeMillis(), "刚刚", "", "", "", false,
                SessionManager.userId(context), SessionManager.avatarUrl(context), 0, commentId,
                richContent == null ? "" : richContent, "");
    }

    /** 根据 threadId 推导网易云 App 通道 resourceType（歌曲=0，专辑=3）。 */
    static String resourceTypeOf(@Nullable String threadId) {
        if (threadId != null && threadId.startsWith(THREAD_ALBUM_PREFIX)) {
            return "3";
        }
        return "0";
    }

    /** 根据 threadId 推导新版评论/楼层接口的整型资源类型（歌曲=0，专辑=3）。 */
    static int threadResourceTypeInt(@Nullable String threadId) {
        if (threadId != null && threadId.startsWith(THREAD_ALBUM_PREFIX)) {
            return 3;
        }
        return 0;
    }

    /** 从 threadId（如 R_SO_4_186016 / R_AL_3_12345）解析出数字资源 ID。 */
    static long threadResourceId(@Nullable String threadId) {
        if (threadId == null || threadId.isEmpty()) {
            return 0L;
        }
        int lastUnderscore = threadId.lastIndexOf('_');
        if (lastUnderscore < 0 || lastUnderscore + 1 >= threadId.length()) {
            return 0L;
        }
        try {
            return Long.parseLong(threadId.substring(lastUnderscore + 1).trim());
        } catch (NumberFormatException ignored) {
            return 0L;
        }
    }

    // ------------------------------------------------------------------

    private static void requireCredential(Context context) throws WikiException {
        if (!WikiPrefs.hasCookie(context)) {
            throw new WikiException(WikiException.Kind.NO_CREDENTIAL, "未登录，无法使用该功能");
        }
    }

    /**
     * 执行一次写操作（发表评论 / 点赞），网页与 App 两条通道互相兜底。
     *
     * <p>服务端对写操作走「双提交 Cookie」的 CSRF 校验：请求体里的 csrf_token
     * 必须与 Cookie 的 {@code __csrf} 完全一致。扫码登录拿到的凭据通常只带
     * {@code MUSIC_U}，所以 {@link #writeCredential} 会补齐 {@code __csrf}
     * 与设备指纹 Cookie。
     *
     * <p>通道顺序由 {@code preferApp} 决定：评论先走 App 通道（最接近官方客户端），
     * 点赞只走网页通道。任意一条通道成功即返回；两条都失败时优先抛出「被限流」的响应，
     * 因为它比「登录态异常」更接近真实原因。
     *
     * @param webPayload 网页通道的业务参数
     * @param appPath    App 通道路径，null 表示该操作没有 App 通道
     * @param appPayload App 通道的业务参数，null 时复用 {@code webPayload}
     */
    private static JSONObject postWrite(Context context, String webPath, JSONObject webPayload,
                                        @Nullable String appPath, @Nullable JSONObject appPayload,
                                        String what, boolean preferApp, Http.CancelToken token)
            throws WikiException {
        boolean hasApp = appPath != null && !appPath.isEmpty();
        JSONObject web = null;
        JSONObject app = null;
        JSONObject throttledRoot = null;

        if (preferApp && hasApp) {
            app = postWriteViaApp(context, appPath, appPayload != null ? appPayload : webPayload,
                    token);
            if (isWriteSuccess(app)) {
                Log.i(TAG, what + "已通过 App 通道完成");
                return app;
            }
            // App 通道未成功时立刻清掉易盾缓存，防止兜底网页通道复用已消费/失效的旧 Token
            NetEaseGuard.invalidate();
            if (isThrottled(app)) {
                throttledRoot = app;
            }
        }

        web = postWriteViaWeb(context, webPath, webPayload, token);
        if (isWriteSuccess(web)) {
            Log.i(TAG, what + "已通过网页通道完成");
            return web;
        }
        NetEaseGuard.invalidate();
        if (isThrottled(web)) {
            throttledRoot = web;
        }

        if (!preferApp && hasApp) {
            app = postWriteViaApp(context, appPath, appPayload != null ? appPayload : webPayload,
                    token);
            if (isWriteSuccess(app)) {
                Log.i(TAG, what + "已通过 App 通道完成");
                return app;
            }
            NetEaseGuard.invalidate();
            if (isThrottled(app)) {
                throttledRoot = app;
            }
        }

        if (throttledRoot != null) {
            throw throttled(what, throttledRoot.optInt("code", 250), throttledRoot);
        }
        JSONObject last = app != null ? app : web;
        if (last == null) {
            throw new WikiException(WikiException.Kind.NO_NETWORK,
                    "网络异常，这次" + what + "没有发出去，请稍后重试");
        }
        int code = last.optInt("code", -1);
        Log.w(TAG, what + "被拒绝（" + code + "）：" + last);
        String serverMessage = serverMessage(last);
        if (!sessionAlive(context)) {
            throw new WikiException(WikiException.Kind.NO_CREDENTIAL,
                    "登录状态已失效（服务端返回 " + code + "），请重新登录");
        }
        throw new WikiException(WikiException.Kind.EMPTY,
                "服务端拒绝了这次" + what + "（" + code + "）"
                        + (serverMessage.isEmpty() ? "" : "：" + serverMessage));
    }

    /** 网页通道写操作；首跳直连 os=pc + 170 字符 Watchman 令牌 + WM_* 指纹（省去 301 往返），仅意外 301 时再试纯 Cookie。 */
    @Nullable
    private static JSONObject postWriteViaWeb(Context context, String webPath, JSONObject payload,
                                              Http.CancelToken token) {
        try {
            JSONObject body = payload == null ? new JSONObject() : new JSONObject(payload.toString());
            String guard = NetEaseGuard.checkToken(context, token);
            boolean fullWatchman = NetEaseWatchman.isFullWatchmanToken(guard);
            java.util.Map<String, String> headers = null;
            if (!guard.isEmpty()) {
                body.put("checkToken", guard);
                headers = new java.util.LinkedHashMap<>();
                headers.put("X-antiCheatToken", guard);
            }
            String credential = NetEaseWatchman.mergeCookieHeader(
                    writeCredential(context), NetEaseWatchman.watchmanCookies());
            // 实测网易云写网关固定校验 os=pc 桌面客户端 Cookie + Watchman 170 字符令牌，首跳直连免一次 301 往返
            JSONObject root = NetEaseWeApi.postWrite(webPath, body, credential,
                    NetEaseWeApi.BASE_URL + "/", headers, false, token);
            Log.d(TAG, "网页通道（" + webPath + "，watchman=" + fullWatchman + "，os=pc）响应：" + root);
            if (fullWatchman && root != null && root.optInt("code", -1) == 301) {
                JSONObject retryBody = payload == null ? new JSONObject() : new JSONObject(payload.toString());
                String freshGuard = NetEaseGuard.checkToken(context, token);
                java.util.Map<String, String> retryHeaders = null;
                if (!freshGuard.isEmpty()) {
                    retryBody.put("checkToken", freshGuard);
                    retryHeaders = new java.util.LinkedHashMap<>();
                    retryHeaders.put("X-antiCheatToken", freshGuard);
                }
                root = NetEaseWeApi.postWrite(webPath, retryBody, credential,
                        NetEaseWeApi.BASE_URL + "/", retryHeaders, true, token);
                Log.d(TAG, "网页通道纯浏览器重试（" + webPath + "）响应：" + root);
            }
            return root;
        } catch (Exception e) {
            Log.d(TAG, "网页通道写操作失败：" + e.getMessage());
            return null;
        }
    }

    /** 服务端明确成功：code 为 200 或 0。 */
    private static boolean isWriteSuccess(@Nullable JSONObject root) {
        if (root == null) {
            return false;
        }
        int code = root.optInt("code", -1);
        return code == 200 || code == 0;
    }

    /** 限流 / 重复内容：继续重试只会让封禁时间更长。 */
    private static boolean isThrottled(@Nullable JSONObject root) {
        String message = serverMessage(root);
        return message.contains("频繁") || message.contains("重复") || message.contains("稍后再试");
    }

    private static WikiException throttled(String what, int code, JSONObject root) {
        Log.w(TAG, what + "被限流（" + code + "）：" + root);
        String message = serverMessage(root);
        return new WikiException(WikiException.Kind.EMPTY,
                "服务端暂时限制了这次" + what + "（" + code + "）"
                        + (message.isEmpty() ? "" : "：" + message));
    }

    /** 用 App 通道（EAPI）兜底重试一次写操作（Android 端不使用 Web Watchman 令牌以免平台指纹冲突）；失败返回 null。 */
    @Nullable
    private static JSONObject postWriteViaApp(Context context, @Nullable String apiPath,
                                              JSONObject payload, Http.CancelToken token) {
        if (apiPath == null || apiPath.isEmpty()) {
            return null;
        }
        try {
            JSONObject root = NetEaseEapi.post(apiPath, payload, WikiPrefs.deviceId(context),
                    writeCredential(context), token);
            Log.d(TAG, "App 通道（" + apiPath + "）响应：" + root);
            return root;
        } catch (Exception e) {
            Log.d(TAG, "App 通道写操作失败：" + e.getMessage());
            return null;
        }
    }

    /** 取服务端返回的可读文案（message / msg），没有则返回空串。 */
    private static String serverMessage(JSONObject root) {
        if (root == null) {
            return "";
        }
        String message = root.optString("message", "");
        if (message.trim().isEmpty() || "null".equals(message)) {
            message = root.optString("msg", "");
        }
        return "null".equals(message) ? "" : message.trim();
    }

    /** 写操作（发表评论 / 点赞）用的 Cookie：补 {@code __csrf} 与设备指纹。 */
    private static String writeCredential(Context context) {
        String cookie = WikiPrefs.cookie(context);
        if (cookie.isEmpty()) {
            return cookie;
        }
        if (NetEaseWeApi.csrfToken(cookie).isEmpty()) {
            cookie = withCsrf(context, cookie, randomCsrf());
            Log.d(TAG, "写操作前已补充 __csrf");
        }
        // 官方网页会带一整套设备指纹；缺了会被当成「来源不明的新客户端」
        return NetEaseIdentity.decorate(context, cookie);
    }

    /** 强制把 {@code __csrf} 换成新值：用于 250 之后的重试。 */
    private static String refreshCredential(Context context) {
        String cookie = WikiPrefs.cookie(context);
        if (cookie.isEmpty()) {
            return cookie;
        }
        return withCsrf(context, cookie, randomCsrf());
    }

    private static String withCsrf(Context context, String cookie, String csrf) {
        String base = removeCookie(cookie, "__csrf");
        String merged = base.isEmpty() ? "__csrf=" + csrf : base + "; __csrf=" + csrf;
        SessionManager.updateCookie(context, merged);
        return merged;
    }

    private static String removeCookie(String cookie, String name) {
        if (cookie == null || cookie.isEmpty()) {
            return "";
        }
        StringBuilder sb = new StringBuilder();
        for (String part : cookie.split(";")) {
            String segment = part.trim();
            if (segment.isEmpty() || segment.startsWith(name + "=")) {
                continue;
            }
            if (sb.length() > 0) {
                sb.append("; ");
            }
            sb.append(segment);
        }
        return sb.toString();
    }

    /** 生成与网页端格式一致的 CSRF token（32 位十六进制）。 */
    private static String randomCsrf() {
        byte[] bytes = new byte[16];
        new java.security.SecureRandom().nextBytes(bytes);
        StringBuilder sb = new StringBuilder(32);
        for (byte b : bytes) {
            sb.append(Character.forDigit((b >> 4) & 0xF, 16));
            sb.append(Character.forDigit(b & 0xF, 16));
        }
        return sb.toString();
    }

    /**
     * 账号接口是否仍然认可当前会话。
     *
     * <p>只用于区分「真的掉登录」与「写接口被风控拒绝」，避免把两种失败说成同一句提示。
     */
    private static boolean sessionAlive(Context context) {
        try {
            JSONObject root = NetEaseWeApi.post("/api/w/nuser/account/get", new JSONObject(),
                    WikiPrefs.cookie(context), new Http.CancelToken());
            int code = root.optInt("code", -1);
            boolean alive = code == 200 && root.optJSONObject("account") != null;
            Log.d(TAG, "会话检查：code=" + code + "，有效=" + alive);
            return alive;
        } catch (Exception e) {
            Log.d(TAG, "会话检查失败：" + e.getMessage());
            return false;
        }
    }

    private static void ensureOk(JSONObject root, String what) throws WikiException {
        if (root == null) {
            throw new WikiException(WikiException.Kind.BAD_JSON, what + "：空响应");
        }
        int code = root.optInt("code", 200);
        if (code == 301 || code == 250) {
            throw new WikiException(WikiException.Kind.NO_CREDENTIAL,
                    "登录态已失效（服务端返回 " + code + "），请重新登录");
        }
        if (code != 200 && code != 0) {
            String message = root.optString("message", "");
            if (message.isEmpty() || "null".equals(message)) {
                message = root.optString("msg", "");
            }
            if (message.isEmpty() || "null".equals(message)) {
                message = "服务端返回 " + code;
            }
            throw new WikiException(WikiException.Kind.EMPTY, what + "失败：" + message);
        }
    }
}
