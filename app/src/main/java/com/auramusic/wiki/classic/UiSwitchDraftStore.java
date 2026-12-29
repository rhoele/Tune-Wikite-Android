package com.auramusic.wiki.classic;

import android.content.Context;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * 跨 UI 切换与进程重建的工作区草稿原子持久化存储（F-06）。
 *
 * <p>设计约束：
 * <ul>
 *   <li>明确版本号（{@link #SCHEMA_VERSION}），未知未来版本安全降级并保留原快照；</li>
 *   <li>原子落盘（先写 {@code .tmp} 并 {@code fsync}，再原子替换目标文件），杜绝写半截损坏；</li>
 *   <li>严格与认证凭据隔离：白名单字段序列化，绝不写入 Cookie、Token、Session ID 或密码；</li>
 *   <li>仅保存本机已有缓存/本地文件路径与已上传 NOS 对象元数据，绝不复制大体积媒体文件；</li>
 *   <li>反序列化或读取失败时保留原文件不删除，并向上层返回明确失败标记。</li>
 * </ul>
 */
public final class UiSwitchDraftStore {

    private static final String TAG = "UiSwitchDraft";
    public static final int SCHEMA_VERSION = 1;
    private static final String DRAFT_FILE_NAME = "ui_switch_workspace_draft_v1.json";

    private UiSwitchDraftStore() {
    }

    public static final class WorkspaceDraft {
        public int schemaVersion = SCHEMA_VERSION;
        public long savedAt;
        public String logicalTab = "";
        @Nullable
        public AlbumFormDraft album;
        @Nullable
        public SoundCloudFormDraft soundCloud;

        public boolean hasContent() {
            return (album != null && album.hasContent())
                    || (soundCloud != null && soundCloud.hasContent());
        }
    }

    public static final class AlbumFormDraft {
        @Nullable
        public AlbumDraft.Artist targetArtist;
        public final List<AlbumDraft.Artist> albumArtists = new ArrayList<>();
        public final List<AlbumDraft.Artist> removedAlbumArtists = new ArrayList<>();
        public final List<AlbumDraft.Artist> targetSuggestions = new ArrayList<>();
        public String albumName = "";
        public String subtitle = "";
        public String transName = "";
        public String albumType = AlbumDraft.ALBUM_TYPES[0];
        public String company = "";
        @Nullable
        public Long publishTime;
        public final List<String> languages = new ArrayList<>();
        public final List<AlbumDraft.Tag> tags = new ArrayList<>();
        public String source = "";
        public String intro = "";
        public boolean agreement;
        public String coverRawPath = "";
        public String coverSquarePath = "";
        @Nullable
        public NosUploader.NosFile coverRawNos;
        @Nullable
        public NosUploader.NosFile coverSquareNos;
        public final List<SongDraft> songs = new ArrayList<>();

        public boolean hasContent() {
            return targetArtist != null
                    || !albumArtists.isEmpty()
                    || !trimEmpty(albumName)
                    || !trimEmpty(subtitle)
                    || !trimEmpty(transName)
                    || !trimEmpty(company)
                    || publishTime != null
                    || !languages.isEmpty()
                    || !tags.isEmpty()
                    || !trimEmpty(source)
                    || !trimEmpty(intro)
                    || !trimEmpty(coverRawPath)
                    || !trimEmpty(coverSquarePath)
                    || coverRawNos != null
                    || coverSquareNos != null
                    || !songs.isEmpty();
        }
    }

    public static final class SongDraft {
        public String name = "";
        public String subtitle = "";
        public String transName = "";
        public boolean nameEdited;
        public int disc = 1;
        public int track;
        public String filePath = "";
        public String mime = "audio/mp4";
        public final List<AlbumDraft.Artist> artists = new ArrayList<>();
        public final List<AlbumDraft.Artist> removedArtists = new ArrayList<>();
        public String language = "";
        public final List<AlbumDraft.Tag> tags = new ArrayList<>();
        @Nullable
        public NosUploader.NosFile nosFile;
        public String uploadError = "";
    }

    public static final class SoundCloudFormDraft {
        public String query = "";
        public String resolvedUrl = "";
        public String format = LucidaClient.FORMATS[0];
        public boolean convertToWav;
        public boolean trackListExpanded;
        public boolean userUncheckedAudio;
        public boolean wantAudio;
        public boolean wantCover;
        public boolean wantSource;
        public boolean wantAlbumTitle;
        public boolean wantReleaseDate;
        public boolean wantDescription;
        public final List<String> selectedTrackUrls = new ArrayList<>();
        @Nullable
        public SoundCloudApiClient.Track track;
        @Nullable
        public SoundCloudSetClient.Set playlist;
        public String coverFilePath = "";
        public int coverWidth;
        public int coverHeight;
        public String coverVariant = "";
        public String coverFileName = "";
        public final List<DownloadedDraft> downloaded = new ArrayList<>();

        public boolean hasContent() {
            return !trimEmpty(query)
                    || !trimEmpty(resolvedUrl)
                    || track != null
                    || playlist != null
                    || !selectedTrackUrls.isEmpty()
                    || !trimEmpty(coverFilePath)
                    || !downloaded.isEmpty();
        }
    }

    public static final class DownloadedDraft {
        public String filePath = "";
        public String title = "";
        public String artist = "";
        public int trackNo;
        public String trackUrl = "";
        public long trackId;
        public String genre = "";
        public String releaseDate = "";
        public String album = "";
        public boolean directFallback;
    }

    public static final class LoadResult {
        @Nullable
        public final WorkspaceDraft draft;
        public final boolean parseFailed;
        public final String error;

        private LoadResult(@Nullable WorkspaceDraft draft, boolean parseFailed, String error) {
            this.draft = draft;
            this.parseFailed = parseFailed;
            this.error = error == null ? "" : error;
        }

        static LoadResult empty() {
            return new LoadResult(null, false, "");
        }

        static LoadResult ok(@NonNull WorkspaceDraft draft) {
            return new LoadResult(draft, false, "");
        }

        static LoadResult failed(@NonNull String error) {
            return new LoadResult(null, true, error);
        }
    }

    public static final class RestoreStats {
        public boolean albumRestored;
        public boolean soundCloudRestored;
        public int missingAlbumCovers;
        public int missingAlbumAudios;
        public int missingSoundCloudFiles;

        public boolean hasMissingMedia() {
            return missingAlbumCovers > 0 || missingAlbumAudios > 0 || missingSoundCloudFiles > 0;
        }
    }

    public static File draftFile(@NonNull Context context) {
        return new File(context.getApplicationContext().getFilesDir(), DRAFT_FILE_NAME);
    }

    public static boolean hasDraft(@NonNull Context context) {
        File f = draftFile(context);
        return f.isFile() && f.length() > 0L;
    }

    public static boolean save(@NonNull Context context, @NonNull WorkspaceDraft draft) {
        return saveToFile(draftFile(context), draft);
    }

    public static LoadResult load(@NonNull Context context) {
        return loadFromFile(draftFile(context));
    }

    public static void clear(@NonNull Context context) {
        clearFile(draftFile(context));
    }

    static void clearFile(@NonNull File file) {
        try {
            if (file.exists()) {
                //noinspection ResultOfMethodCallIgnored
                file.delete();
            }
            File tmp = new File(file.getParentFile(), file.getName() + ".tmp");
            if (tmp.exists()) {
                //noinspection ResultOfMethodCallIgnored
                tmp.delete();
            }
        } catch (Exception ignored) {
        }
    }

    /** 原子落盘：写入 .tmp + fsync 后替换原文件；失败时不动旧文件。 */
    static boolean saveToFile(@NonNull File target, @NonNull WorkspaceDraft draft) {
        File parent = target.getParentFile();
        if (parent != null && !parent.exists() && !parent.mkdirs()) {
            return false;
        }
        File tmp = new File(parent, target.getName() + ".tmp");
        try {
            draft.schemaVersion = SCHEMA_VERSION;
            if (draft.savedAt <= 0L) {
                draft.savedAt = System.currentTimeMillis();
            }
            byte[] bytes = toJson(draft).toString().getBytes(StandardCharsets.UTF_8);
            try (FileOutputStream fos = new FileOutputStream(tmp)) {
                fos.write(bytes);
                fos.flush();
                try {
                    fos.getFD().sync();
                } catch (IOException ignored) {
                }
            }
            if (tmp.renameTo(target)) {
                return true;
            }
            // Windows / 部分文件系统 renameTo 目标已存在时会返回 false，安全先删再改名
            if (target.exists() && target.delete() && tmp.renameTo(target)) {
                return true;
            }
            return false;
        } catch (Exception e) {
            Log.w(TAG, "保存切换草稿失败: " + e.getClass().getSimpleName());
            //noinspection ResultOfMethodCallIgnored
            tmp.delete();
            return false;
        }
    }

    /** 读取草稿；解析失败时保留磁盘文件以便诊断与防丢。 */
    static LoadResult loadFromFile(@NonNull File target) {
        if (!target.isFile() || target.length() == 0L) {
            return LoadResult.empty();
        }
        try {
            byte[] raw;
            try (FileInputStream fis = new FileInputStream(target)) {
                int len = (int) Math.min(target.length(), 8L * 1024L * 1024L);
                raw = new byte[len];
                int off = 0;
                while (off < len) {
                    int n = fis.read(raw, off, len - off);
                    if (n <= 0) {
                        break;
                    }
                    off += n;
                }
                if (off != len) {
                    byte[] exact = new byte[off];
                    System.arraycopy(raw, 0, exact, 0, off);
                    raw = exact;
                }
            }
            JSONObject obj = new JSONObject(new String(raw, StandardCharsets.UTF_8));
            int version = obj.optInt("schemaVersion", 0);
            if (version <= 0 || version > SCHEMA_VERSION) {
                return LoadResult.failed("unsupported schemaVersion=" + version);
            }
            WorkspaceDraft draft = fromJson(obj);
            return LoadResult.ok(draft);
        } catch (Exception e) {
            Log.w(TAG, "读取切换草稿失败: " + e.getClass().getSimpleName());
            return LoadResult.failed(e.getClass().getSimpleName());
        }
    }

    static JSONObject toJson(@NonNull WorkspaceDraft draft) throws Exception {
        JSONObject root = new JSONObject();
        root.put("schemaVersion", SCHEMA_VERSION);
        root.put("savedAt", draft.savedAt);
        root.put("logicalTab", safe(draft.logicalTab));
        if (draft.album != null && draft.album.hasContent()) {
            root.put("album", albumToJson(draft.album));
        }
        if (draft.soundCloud != null && draft.soundCloud.hasContent()) {
            root.put("soundCloud", soundCloudToJson(draft.soundCloud));
        }
        return root;
    }

    static WorkspaceDraft fromJson(@NonNull JSONObject root) throws Exception {
        WorkspaceDraft draft = new WorkspaceDraft();
        draft.schemaVersion = root.optInt("schemaVersion", SCHEMA_VERSION);
        draft.savedAt = root.optLong("savedAt", 0L);
        draft.logicalTab = root.optString("logicalTab", "");
        JSONObject albumObj = root.optJSONObject("album");
        if (albumObj != null) {
            draft.album = albumFromJson(albumObj);
        }
        JSONObject scObj = root.optJSONObject("soundCloud");
        if (scObj != null) {
            draft.soundCloud = soundCloudFromJson(scObj);
        }
        return draft;
    }

    private static JSONObject albumToJson(@NonNull AlbumFormDraft a) throws Exception {
        JSONObject o = new JSONObject();
        if (a.targetArtist != null) {
            o.put("targetArtist", artistToJson(a.targetArtist));
        }
        o.put("albumArtists", artistsToJson(a.albumArtists));
        o.put("removedAlbumArtists", artistsToJson(a.removedAlbumArtists));
        o.put("targetSuggestions", artistsToJson(a.targetSuggestions));
        o.put("albumName", safe(a.albumName));
        o.put("subtitle", safe(a.subtitle));
        o.put("transName", safe(a.transName));
        o.put("albumType", safe(a.albumType));
        o.put("company", safe(a.company));
        if (a.publishTime != null) {
            o.put("publishTime", a.publishTime.longValue());
        }
        o.put("languages", stringsToJson(a.languages));
        o.put("tags", tagsToJson(a.tags));
        o.put("source", safe(a.source));
        o.put("intro", safe(a.intro));
        o.put("agreement", a.agreement);
        o.put("coverRawPath", safe(a.coverRawPath));
        o.put("coverSquarePath", safe(a.coverSquarePath));
        if (a.coverRawNos != null) {
            o.put("coverRawNos", nosToJson(a.coverRawNos));
        }
        if (a.coverSquareNos != null) {
            o.put("coverSquareNos", nosToJson(a.coverSquareNos));
        }
        JSONArray songArr = new JSONArray();
        for (SongDraft s : a.songs) {
            JSONObject so = new JSONObject();
            so.put("name", safe(s.name));
            so.put("subtitle", safe(s.subtitle));
            so.put("transName", safe(s.transName));
            so.put("nameEdited", s.nameEdited);
            so.put("disc", s.disc);
            so.put("track", s.track);
            so.put("filePath", safe(s.filePath));
            so.put("mime", safe(s.mime));
            so.put("artists", artistsToJson(s.artists));
            so.put("removedArtists", artistsToJson(s.removedArtists));
            so.put("language", safe(s.language));
            so.put("tags", tagsToJson(s.tags));
            so.put("uploadError", safe(s.uploadError));
            if (s.nosFile != null) {
                so.put("nosFile", nosToJson(s.nosFile));
            }
            songArr.put(so);
        }
        o.put("songs", songArr);
        return o;
    }

    private static AlbumFormDraft albumFromJson(@NonNull JSONObject o) {
        AlbumFormDraft a = new AlbumFormDraft();
        JSONObject ta = o.optJSONObject("targetArtist");
        if (ta != null) {
            a.targetArtist = artistFromJson(ta);
        }
        a.albumArtists.addAll(artistsFromJson(o.optJSONArray("albumArtists")));
        a.removedAlbumArtists.addAll(artistsFromJson(o.optJSONArray("removedAlbumArtists")));
        a.targetSuggestions.addAll(artistsFromJson(o.optJSONArray("targetSuggestions")));
        a.albumName = o.optString("albumName", "");
        a.subtitle = o.optString("subtitle", "");
        a.transName = o.optString("transName", "");
        String type = o.optString("albumType", AlbumDraft.ALBUM_TYPES[0]);
        a.albumType = type.isEmpty() ? AlbumDraft.ALBUM_TYPES[0] : type;
        a.company = o.optString("company", "");
        if (o.has("publishTime") && !o.isNull("publishTime")) {
            a.publishTime = o.optLong("publishTime", 0L);
        }
        a.languages.addAll(stringsFromJson(o.optJSONArray("languages")));
        a.tags.addAll(tagsFromJson(o.optJSONArray("tags")));
        a.source = o.optString("source", "");
        a.intro = o.optString("intro", "");
        a.agreement = o.optBoolean("agreement", false);
        a.coverRawPath = o.optString("coverRawPath", "");
        a.coverSquarePath = o.optString("coverSquarePath", "");
        a.coverRawNos = nosFromJson(o.optJSONObject("coverRawNos"));
        a.coverSquareNos = nosFromJson(o.optJSONObject("coverSquareNos"));
        JSONArray songArr = o.optJSONArray("songs");
        if (songArr != null) {
            for (int i = 0; i < songArr.length(); i++) {
                JSONObject so = songArr.optJSONObject(i);
                if (so == null) {
                    continue;
                }
                SongDraft s = new SongDraft();
                s.name = so.optString("name", "");
                s.subtitle = so.optString("subtitle", "");
                s.transName = so.optString("transName", "");
                s.nameEdited = so.optBoolean("nameEdited", false);
                s.disc = Math.max(1, so.optInt("disc", 1));
                s.track = so.optInt("track", 0);
                s.filePath = so.optString("filePath", "");
                String mime = so.optString("mime", "audio/mp4");
                s.mime = mime.isEmpty() ? "audio/mp4" : mime;
                s.artists.addAll(artistsFromJson(so.optJSONArray("artists")));
                s.removedArtists.addAll(artistsFromJson(so.optJSONArray("removedArtists")));
                s.language = so.optString("language", "");
                s.tags.addAll(tagsFromJson(so.optJSONArray("tags")));
                s.uploadError = so.optString("uploadError", "");
                s.nosFile = nosFromJson(so.optJSONObject("nosFile"));
                a.songs.add(s);
            }
        }
        return a;
    }

    private static JSONObject soundCloudToJson(@NonNull SoundCloudFormDraft sc) throws Exception {
        JSONObject o = new JSONObject();
        o.put("query", safe(sc.query));
        o.put("resolvedUrl", safe(sc.resolvedUrl));
        o.put("format", safe(sc.format));
        o.put("convertToWav", sc.convertToWav);
        o.put("trackListExpanded", sc.trackListExpanded);
        o.put("userUncheckedAudio", sc.userUncheckedAudio);
        o.put("wantAudio", sc.wantAudio);
        o.put("wantCover", sc.wantCover);
        o.put("wantSource", sc.wantSource);
        o.put("wantAlbumTitle", sc.wantAlbumTitle);
        o.put("wantReleaseDate", sc.wantReleaseDate);
        o.put("wantDescription", sc.wantDescription);
        o.put("selectedTrackUrls", stringsToJson(sc.selectedTrackUrls));
        if (sc.track != null) {
            JSONObject t = new JSONObject();
            t.put("title", safe(sc.track.title));
            t.put("artist", safe(sc.track.artist));
            t.put("mainArtist", safe(sc.track.mainArtist));
            t.put("durationMs", sc.track.durationMs);
            t.put("url", safe(sc.track.url));
            t.put("coverUrl", safe(sc.track.coverUrl));
            t.put("genre", safe(sc.track.genre));
            t.put("releaseDate", safe(sc.track.releaseDate));
            t.put("description", safe(sc.track.description));
            t.put("id", sc.track.id);
            t.put("downloadable", sc.track.downloadable);
            t.put("previewOnly", sc.track.previewOnly);
            o.put("track", t);
        }
        if (sc.playlist != null) {
            JSONObject p = new JSONObject();
            p.put("title", safe(sc.playlist.title));
            p.put("artist", safe(sc.playlist.artist));
            p.put("artworkUrl", safe(sc.playlist.artworkUrl));
            p.put("url", safe(sc.playlist.url));
            p.put("totalCount", sc.playlist.totalCount);
            p.put("unavailableCount", sc.playlist.unavailableCount);
            p.put("releaseDate", safe(sc.playlist.releaseDate));
            p.put("genre", safe(sc.playlist.genre));
            p.put("description", safe(sc.playlist.description));
            JSONArray tracks = new JSONArray();
            for (SoundCloudSetClient.Track tr : sc.playlist.tracks) {
                JSONObject to = new JSONObject();
                to.put("title", safe(tr.title));
                to.put("artist", safe(tr.artist));
                to.put("mainArtist", safe(tr.mainArtist));
                to.put("url", safe(tr.url));
                to.put("durationMs", tr.durationMs);
                to.put("id", tr.id);
                to.put("artworkUrl", safe(tr.artworkUrl));
                to.put("genre", safe(tr.genre));
                to.put("releaseDate", safe(tr.releaseDate));
                to.put("description", safe(tr.description));
                to.put("previewOnly", tr.previewOnly);
                tracks.put(to);
            }
            p.put("tracks", tracks);
            o.put("playlist", p);
        }
        o.put("coverFilePath", safe(sc.coverFilePath));
        o.put("coverWidth", sc.coverWidth);
        o.put("coverHeight", sc.coverHeight);
        o.put("coverVariant", safe(sc.coverVariant));
        o.put("coverFileName", safe(sc.coverFileName));
        JSONArray dl = new JSONArray();
        for (DownloadedDraft d : sc.downloaded) {
            JSONObject item = new JSONObject();
            item.put("filePath", safe(d.filePath));
            item.put("title", safe(d.title));
            item.put("artist", safe(d.artist));
            item.put("trackNo", d.trackNo);
            item.put("trackUrl", safe(d.trackUrl));
            item.put("trackId", d.trackId);
            item.put("genre", safe(d.genre));
            item.put("releaseDate", safe(d.releaseDate));
            item.put("album", safe(d.album));
            item.put("directFallback", d.directFallback);
            dl.put(item);
        }
        o.put("downloaded", dl);
        return o;
    }

    private static SoundCloudFormDraft soundCloudFromJson(@NonNull JSONObject o) {
        SoundCloudFormDraft sc = new SoundCloudFormDraft();
        sc.query = o.optString("query", "");
        sc.resolvedUrl = o.optString("resolvedUrl", "");
        String fmt = o.optString("format", LucidaClient.FORMATS[0]);
        sc.format = fmt.isEmpty() ? LucidaClient.FORMATS[0] : fmt;
        sc.convertToWav = o.optBoolean("convertToWav", false);
        sc.trackListExpanded = o.optBoolean("trackListExpanded", false);
        sc.userUncheckedAudio = o.optBoolean("userUncheckedAudio", false);
        sc.wantAudio = o.optBoolean("wantAudio", false);
        sc.wantCover = o.optBoolean("wantCover", false);
        sc.wantSource = o.optBoolean("wantSource", false);
        sc.wantAlbumTitle = o.optBoolean("wantAlbumTitle", false);
        sc.wantReleaseDate = o.optBoolean("wantReleaseDate", false);
        sc.wantDescription = o.optBoolean("wantDescription", false);
        Set<String> dedup = new LinkedHashSet<>(stringsFromJson(o.optJSONArray("selectedTrackUrls")));
        sc.selectedTrackUrls.addAll(dedup);
        JSONObject t = o.optJSONObject("track");
        if (t != null) {
            SoundCloudApiClient.Track tr = new SoundCloudApiClient.Track();
            tr.title = t.optString("title", "");
            tr.artist = t.optString("artist", "");
            tr.mainArtist = t.optString("mainArtist", "");
            tr.durationMs = t.optLong("durationMs", 0L);
            tr.url = t.optString("url", "");
            tr.coverUrl = t.optString("coverUrl", "");
            tr.genre = t.optString("genre", "");
            tr.releaseDate = t.optString("releaseDate", "");
            tr.description = t.optString("description", "");
            tr.id = t.optLong("id", 0L);
            tr.downloadable = t.optBoolean("downloadable", false);
            tr.previewOnly = t.optBoolean("previewOnly", false);
            sc.track = tr;
        }
        JSONObject p = o.optJSONObject("playlist");
        if (p != null) {
            List<SoundCloudSetClient.Track> tracks = new ArrayList<>();
            JSONArray ta = p.optJSONArray("tracks");
            if (ta != null) {
                for (int i = 0; i < ta.length(); i++) {
                    JSONObject to = ta.optJSONObject(i);
                    if (to == null) {
                        continue;
                    }
                    SoundCloudSetClient.Track tr = new SoundCloudSetClient.Track(
                            to.optString("title", ""),
                            to.optString("artist", ""),
                            to.optString("url", ""),
                            to.optLong("durationMs", 0L),
                            to.optLong("id", 0L),
                            to.optString("artworkUrl", ""),
                            to.optString("genre", ""),
                            to.optString("releaseDate", ""),
                            to.optString("mainArtist", ""),
                            to.optString("description", ""));
                    tr.previewOnly = to.optBoolean("previewOnly", false);
                    tracks.add(tr);
                }
            }
            sc.playlist = new SoundCloudSetClient.Set(
                    p.optString("title", ""),
                    p.optString("artist", ""),
                    p.optString("artworkUrl", ""),
                    p.optString("url", ""),
                    tracks,
                    p.optInt("totalCount", tracks.size()),
                    p.optInt("unavailableCount", 0),
                    p.optString("releaseDate", ""),
                    p.optString("genre", ""),
                    p.optString("description", ""));
        }
        sc.coverFilePath = o.optString("coverFilePath", "");
        sc.coverWidth = o.optInt("coverWidth", 0);
        sc.coverHeight = o.optInt("coverHeight", 0);
        sc.coverVariant = o.optString("coverVariant", "");
        sc.coverFileName = o.optString("coverFileName", "");
        JSONArray dl = o.optJSONArray("downloaded");
        if (dl != null) {
            for (int i = 0; i < dl.length(); i++) {
                JSONObject item = dl.optJSONObject(i);
                if (item == null) {
                    continue;
                }
                DownloadedDraft d = new DownloadedDraft();
                d.filePath = item.optString("filePath", "");
                d.title = item.optString("title", "");
                d.artist = item.optString("artist", "");
                d.trackNo = item.optInt("trackNo", 0);
                d.trackUrl = item.optString("trackUrl", "");
                d.trackId = item.optLong("trackId", 0L);
                d.genre = item.optString("genre", "");
                d.releaseDate = item.optString("releaseDate", "");
                d.album = item.optString("album", "");
                d.directFallback = item.optBoolean("directFallback", false);
                sc.downloaded.add(d);
            }
        }
        return sc;
    }

    private static JSONObject artistToJson(@NonNull AlbumDraft.Artist a) throws Exception {
        return new JSONObject()
                .put("id", a.id)
                .put("name", safe(a.name))
                .put("avatar", safe(a.avatar));
    }

    private static AlbumDraft.Artist artistFromJson(@NonNull JSONObject o) {
        return new AlbumDraft.Artist(
                o.optLong("id", 0L),
                o.optString("name", ""),
                o.optString("avatar", ""));
    }

    private static JSONArray artistsToJson(@NonNull List<AlbumDraft.Artist> list) throws Exception {
        JSONArray arr = new JSONArray();
        for (AlbumDraft.Artist a : list) {
            if (a != null) {
                arr.put(artistToJson(a));
            }
        }
        return arr;
    }

    private static List<AlbumDraft.Artist> artistsFromJson(@Nullable JSONArray arr) {
        List<AlbumDraft.Artist> out = new ArrayList<>();
        if (arr == null) {
            return out;
        }
        for (int i = 0; i < arr.length(); i++) {
            JSONObject o = arr.optJSONObject(i);
            if (o != null) {
                out.add(artistFromJson(o));
            }
        }
        return out;
    }

    private static JSONArray tagsToJson(@NonNull List<AlbumDraft.Tag> list) throws Exception {
        JSONArray arr = new JSONArray();
        for (AlbumDraft.Tag t : list) {
            if (t != null) {
                arr.put(new JSONObject().put("id", safe(t.id)).put("name", safe(t.name)));
            }
        }
        return arr;
    }

    private static List<AlbumDraft.Tag> tagsFromJson(@Nullable JSONArray arr) {
        List<AlbumDraft.Tag> out = new ArrayList<>();
        if (arr == null) {
            return out;
        }
        for (int i = 0; i < arr.length(); i++) {
            JSONObject o = arr.optJSONObject(i);
            if (o != null) {
                out.add(new AlbumDraft.Tag(o.optString("id", ""), o.optString("name", "")));
            }
        }
        return out;
    }

    private static JSONArray stringsToJson(@NonNull List<String> list) {
        JSONArray arr = new JSONArray();
        for (String s : list) {
            if (s != null) {
                arr.put(s);
            }
        }
        return arr;
    }

    private static List<String> stringsFromJson(@Nullable JSONArray arr) {
        List<String> out = new ArrayList<>();
        if (arr == null) {
            return out;
        }
        for (int i = 0; i < arr.length(); i++) {
            String s = arr.optString(i, "");
            if (!s.isEmpty()) {
                out.add(s);
            }
        }
        return out;
    }

    private static JSONObject nosToJson(@NonNull NosUploader.NosFile n) throws Exception {
        return new JSONObject()
                .put("fileName", safe(n.fileName))
                .put("fileSize", n.fileSize)
                .put("mime", safe(n.mime))
                .put("bucket", safe(n.bucket))
                .put("objectKey", safe(n.objectKey))
                .put("docId", safe(n.docId))
                .put("resourceId", safe(n.resourceId))
                .put("md5", safe(n.md5));
    }

    @Nullable
    private static NosUploader.NosFile nosFromJson(@Nullable JSONObject o) {
        if (o == null) {
            return null;
        }
        String bucket = o.optString("bucket", "");
        String objectKey = o.optString("objectKey", "");
        if (bucket.isEmpty() || objectKey.isEmpty()) {
            return null;
        }
        return new NosUploader.NosFile(
                o.optString("fileName", ""),
                o.optLong("fileSize", 0L),
                o.optString("mime", ""),
                bucket,
                objectKey,
                o.optString("docId", ""),
                o.optString("resourceId", ""),
                o.optString("md5", ""));
    }

    private static String safe(@Nullable String s) {
        return s == null ? "" : s;
    }

    private static boolean trimEmpty(@Nullable String s) {
        return s == null || s.trim().isEmpty();
    }
}
