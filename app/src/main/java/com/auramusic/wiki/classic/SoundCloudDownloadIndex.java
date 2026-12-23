package com.auramusic.wiki.classic;

import android.content.Context;

import androidx.annotation.Nullable;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;

/**
 * SoundCloud 本地已下载曲目与封面的精准溯源索引。
 *
 * <p>核心原则：<b>绝不靠纯文件名匹配</b>。匹配仅依据 SoundCloud 曲目 ID / 规范 URL、
 * 封面 artwork 基名与文件魔数校验；即使索引丢失，也仅在本地音频内嵌的
 * {@code SC_TRACK_ID} / {@code SC_URL} 溯源标签完全一致时才自动回补，
 * 避免不同曲目同名或不同版本误命中。
 */
final class SoundCloudDownloadIndex {

    private static final String INDEX_FILE_NAME = "sc-download-index.json";
    private static final Object LOCK = new Object();

    static final class TrackEntry {
        long trackId;
        String trackUrl = "";
        String setUrl = "";
        String filePath = "";
        long fileSize;
        long lastModified;
        String format = "";
        boolean wav32;
        boolean directFallback;
        String title = "";
        String artist = "";
        String album = "";
        String genre = "";
        String releaseDate = "";
        int trackNo;
        long durationMs;

        File file() {
            return new File(filePath);
        }

        JSONObject toJson() {
            JSONObject obj = new JSONObject();
            try {
                obj.put("trackId", trackId);
                obj.put("trackUrl", trackUrl);
                obj.put("setUrl", setUrl);
                obj.put("filePath", filePath);
                obj.put("fileSize", fileSize);
                obj.put("lastModified", lastModified);
                obj.put("format", format);
                obj.put("wav32", wav32);
                obj.put("directFallback", directFallback);
                obj.put("title", title);
                obj.put("artist", artist);
                obj.put("album", album);
                obj.put("genre", genre);
                obj.put("releaseDate", releaseDate);
                obj.put("trackNo", trackNo);
                obj.put("durationMs", durationMs);
            } catch (Exception ignored) {
                // 忽略
            }
            return obj;
        }

        static TrackEntry fromJson(JSONObject obj) {
            TrackEntry e = new TrackEntry();
            e.trackId = obj.optLong("trackId", 0L);
            e.trackUrl = normalizeUrl(obj.optString("trackUrl", ""));
            e.setUrl = normalizeUrl(obj.optString("setUrl", ""));
            e.filePath = obj.optString("filePath", "");
            e.fileSize = obj.optLong("fileSize", 0L);
            e.lastModified = obj.optLong("lastModified", 0L);
            e.format = obj.optString("format", "");
            e.wav32 = obj.optBoolean("wav32", false);
            e.directFallback = obj.optBoolean("directFallback", false);
            e.title = obj.optString("title", "");
            e.artist = obj.optString("artist", "");
            e.album = obj.optString("album", "");
            e.genre = obj.optString("genre", "");
            e.releaseDate = obj.optString("releaseDate", "");
            e.trackNo = obj.optInt("trackNo", 0);
            e.durationMs = obj.optLong("durationMs", 0L);
            return e;
        }
    }

    static final class CoverEntry {
        String artworkBaseKey = "";
        String pageUrl = "";
        String filePath = "";
        long fileSize;
        long lastModified;
        String variant = "";
        int width;
        int height;
        String title = "";

        File file() {
            return new File(filePath);
        }

        JSONObject toJson() {
            JSONObject obj = new JSONObject();
            try {
                obj.put("artworkBaseKey", artworkBaseKey);
                obj.put("pageUrl", pageUrl);
                obj.put("filePath", filePath);
                obj.put("fileSize", fileSize);
                obj.put("lastModified", lastModified);
                obj.put("variant", variant);
                obj.put("width", width);
                obj.put("height", height);
                obj.put("title", title);
            } catch (Exception ignored) {
                // 忽略
            }
            return obj;
        }

        static CoverEntry fromJson(JSONObject obj) {
            CoverEntry e = new CoverEntry();
            e.artworkBaseKey = obj.optString("artworkBaseKey", "");
            e.pageUrl = normalizeUrl(obj.optString("pageUrl", ""));
            e.filePath = obj.optString("filePath", "");
            e.fileSize = obj.optLong("fileSize", 0L);
            e.lastModified = obj.optLong("lastModified", 0L);
            e.variant = obj.optString("variant", "");
            e.width = obj.optInt("width", 0);
            e.height = obj.optInt("height", 0);
            e.title = obj.optString("title", "");
            return e;
        }
    }

    private final File indexFile;
    private final List<TrackEntry> tracks = new ArrayList<>();
    private final List<CoverEntry> covers = new ArrayList<>();
    private boolean loaded;

    private static volatile SoundCloudDownloadIndex shared;

    static SoundCloudDownloadIndex get(Context context) {
        SoundCloudDownloadIndex current = shared;
        if (current != null) {
            return current;
        }
        synchronized (LOCK) {
            if (shared == null) {
                File dir = context.getApplicationContext().getFilesDir();
                shared = new SoundCloudDownloadIndex(new File(dir, INDEX_FILE_NAME));
            }
            return shared;
        }
    }

    SoundCloudDownloadIndex(File indexFile) {
        this.indexFile = indexFile;
    }

    private void ensureLoadedLocked() {
        if (loaded) {
            return;
        }
        loaded = true;
        tracks.clear();
        covers.clear();
        if (indexFile == null || !indexFile.isFile() || indexFile.length() <= 0L) {
            return;
        }
        try (InputStream in = new FileInputStream(indexFile)) {
            ByteArrayOutputStream bos = new ByteArrayOutputStream();
            byte[] buf = new byte[16384];
            int len;
            while ((len = in.read(buf)) != -1) {
                bos.write(buf, 0, len);
            }
            JSONObject root = new JSONObject(bos.toString("UTF-8"));
            JSONArray tArr = root.optJSONArray("tracks");
            if (tArr != null) {
                for (int i = 0; i < tArr.length(); i++) {
                    JSONObject o = tArr.optJSONObject(i);
                    if (o != null) {
                        TrackEntry e = TrackEntry.fromJson(o);
                        if (!e.filePath.isEmpty()) {
                            tracks.add(e);
                        }
                    }
                }
            }
            JSONArray cArr = root.optJSONArray("covers");
            if (cArr != null) {
                for (int i = 0; i < cArr.length(); i++) {
                    JSONObject o = cArr.optJSONObject(i);
                    if (o != null) {
                        CoverEntry e = CoverEntry.fromJson(o);
                        if (!e.filePath.isEmpty()) {
                            covers.add(e);
                        }
                    }
                }
            }
        } catch (Exception ignored) {
            tracks.clear();
            covers.clear();
        }
    }

    private void persistLocked() {
        if (indexFile == null) {
            return;
        }
        File parent = indexFile.getParentFile();
        if (parent != null && !parent.isDirectory()) {
            parent.mkdirs();
        }
        JSONObject root = new JSONObject();
        try {
            root.put("version", 1);
            JSONArray tArr = new JSONArray();
            for (TrackEntry e : tracks) {
                tArr.put(e.toJson());
            }
            JSONArray cArr = new JSONArray();
            for (CoverEntry e : covers) {
                cArr.put(e.toJson());
            }
            root.put("tracks", tArr);
            root.put("covers", cArr);
            File tmp = new File(parent, indexFile.getName() + ".tmp");
            try (FileOutputStream fos = new FileOutputStream(tmp)) {
                fos.write(root.toString().getBytes(StandardCharsets.UTF_8));
                fos.flush();
            }
            if (!tmp.renameTo(indexFile)) {
                if (indexFile.exists()) {
                    indexFile.delete();
                }
                if (!tmp.renameTo(indexFile)) {
                    tmp.delete();
                }
            }
        } catch (Exception ignored) {
            // 索引落盘失败不影响主流程
        }
    }

    /** 规范化 SoundCloud URL：去移动端域、参数、锚点与尾斜杠，统一小写主机与路径。 */
    static String normalizeUrl(@Nullable String raw) {
        if (raw == null) {
            return "";
        }
        String url = raw.trim();
        if (url.isEmpty()) {
            return "";
        }
        url = url.replaceFirst("(?i)^https?://(www\\.|m\\.)?soundcloud\\.com/", "https://soundcloud.com/");
        int q = url.indexOf('?');
        if (q > 0) {
            url = url.substring(0, q);
        }
        int hash = url.indexOf('#');
        if (hash > 0) {
            url = url.substring(0, hash);
        }
        while (url.endsWith("/")) {
            url = url.substring(0, url.length() - 1);
        }
        return url.toLowerCase(Locale.ROOT);
    }

    /** 记录一条已落盘的曲目（同时去重同路径与同身份+模式旧记录）。 */
    void recordTrack(File file, long trackId, String trackUrl, String setUrl,
                     String format, boolean wav32, @Nullable AudioTagger.Tags tags) {
        recordTrack(file, trackId, trackUrl, setUrl, format, wav32, tags, false);
    }

    void recordTrack(File file, long trackId, String trackUrl, String setUrl,
                     String format, boolean wav32, @Nullable AudioTagger.Tags tags,
                     boolean directFallback) {
        if (file == null || !file.isFile() || file.length() <= 0L) {
            return;
        }
        String normUrl = normalizeUrl(trackUrl);
        String normSet = normalizeUrl(setUrl);
        String absPath = canonicalPath(file);
        synchronized (LOCK) {
            ensureLoadedLocked();
            Iterator<TrackEntry> it = tracks.iterator();
            while (it.hasNext()) {
                TrackEntry old = it.next();
                boolean samePath = absPath.equals(canonicalPath(old.file()));
                boolean sameIdentity = matchesTrackIdentity(old, trackId, normUrl);
                boolean sameMode = old.wav32 == wav32 && safeEq(old.format, format);
                if (samePath || (sameIdentity && sameMode)) {
                    it.remove();
                }
            }
            TrackEntry e = new TrackEntry();
            e.trackId = trackId;
            e.trackUrl = normUrl;
            e.setUrl = normSet;
            e.filePath = absPath;
            e.fileSize = file.length();
            e.lastModified = file.lastModified();
            e.format = format == null ? "" : format;
            e.wav32 = wav32;
            e.directFallback = directFallback;
            if (tags != null) {
                e.title = tags.title == null ? "" : tags.title;
                e.artist = tags.artist == null ? "" : tags.artist;
                e.album = tags.album == null ? "" : tags.album;
                e.genre = tags.genre == null ? "" : tags.genre;
                e.releaseDate = tags.releaseDate == null ? "" : tags.releaseDate;
                e.trackNo = tags.trackNo;
                e.durationMs = tags.durationMs;
            }
            tracks.add(e);
            persistLocked();
        }
    }

    /** 记录一张已落盘的封面。 */
    void recordCover(File file, String pageUrl, String artworkUrl,
                     String variant, int width, int height, String title) {
        if (file == null || !file.isFile() || file.length() <= 0L) {
            return;
        }
        String normPage = normalizeUrl(pageUrl);
        String baseKey = SoundCloudCoverClient.extractArtworkBaseKey(artworkUrl);
        String absPath = canonicalPath(file);
        synchronized (LOCK) {
            ensureLoadedLocked();
            Iterator<CoverEntry> it = covers.iterator();
            while (it.hasNext()) {
                CoverEntry old = it.next();
                boolean samePath = absPath.equals(canonicalPath(old.file()));
                boolean sameKey = (!baseKey.isEmpty() && baseKey.equals(old.artworkBaseKey))
                        || (!normPage.isEmpty() && normPage.equals(old.pageUrl));
                if (samePath || sameKey) {
                    it.remove();
                }
            }
            CoverEntry e = new CoverEntry();
            e.artworkBaseKey = baseKey;
            e.pageUrl = normPage;
            e.filePath = absPath;
            e.fileSize = file.length();
            e.lastModified = file.lastModified();
            e.variant = variant == null ? "" : variant;
            e.width = width;
            e.height = height;
            e.title = title == null ? "" : title;
            covers.add(e);
            persistLocked();
        }
    }

    /**
     * 精准查找已下载曲目（优先读索引，索引缺失时仅凭音频内嵌的 SC_TRACK_ID / SC_URL 溯源标签自愈，
     * 绝不凭文件名猜测）。
     */
    @Nullable
    TrackEntry findTrack(long trackId, @Nullable String trackUrl, @Nullable String requestedFormat,
                         boolean requireWav32, @Nullable File audioDir) {
        String normUrl = normalizeUrl(trackUrl);
        if (trackId <= 0L && normUrl.isEmpty()) {
            return null;
        }
        synchronized (LOCK) {
            ensureLoadedLocked();
            boolean dirty = false;
            Iterator<TrackEntry> it = tracks.iterator();
            while (it.hasNext()) {
                TrackEntry entry = it.next();
                File f = entry.file();
                if (!f.isFile() || f.length() <= 0L) {
                    it.remove();
                    dirty = true;
                    continue;
                }
                if (!matchesTrackIdentity(entry, trackId, normUrl)) {
                    continue;
                }
                if (entry.wav32 != requireWav32) {
                    continue;
                }
                if (!requireWav32 && !isFormatCompatible(entry.format, requestedFormat, f)) {
                    continue;
                }
                if (!AudioTagger.isValidAudioHeader(f)) {
                    it.remove();
                    dirty = true;
                    continue;
                }
                if (dirty) {
                    persistLocked();
                }
                return entry;
            }
            if (dirty) {
                persistLocked();
            }
        }
        // 索引未命中时，对音频目录执行基于内嵌溯源标签的精准自愈扫描
        if (audioDir != null && audioDir.isDirectory()) {
            File[] files = audioDir.listFiles();
            if (files != null) {
                for (File f : files) {
                    if (!f.isFile() || f.length() <= 0L || f.getName().endsWith(".part")) {
                        continue;
                    }
                    if (!isExtensionCompatible(f, requestedFormat, requireWav32)) {
                        continue;
                    }
                    if (!AudioTagger.isValidAudioHeader(f)) {
                        continue;
                    }
                    AudioTagger.ReadResult meta = AudioTagger.read(f);
                    boolean idMatch = trackId > 0L && String.valueOf(trackId).equals(meta.trackId);
                    boolean urlMatch = !normUrl.isEmpty()
                            && normUrl.equals(normalizeUrl(meta.sourceUrl));
                    if (idMatch || urlMatch) {
                        AudioTagger.Tags tags = new AudioTagger.Tags();
                        tags.title = meta.title;
                        tags.artist = meta.artist;
                        tags.album = meta.album;
                        tags.genre = meta.genre;
                        tags.releaseDate = meta.releaseDate;
                        tags.trackNo = meta.trackNo;
                        tags.durationMs = meta.durationMs;
                        long parsedId = trackId;
                        if (parsedId <= 0L && !meta.trackId.isEmpty()) {
                            try {
                                parsedId = Long.parseLong(meta.trackId);
                            } catch (Exception ignored) {
                                // 忽略
                            }
                        }
                        recordTrack(f, parsedId,
                                normUrl.isEmpty() ? meta.sourceUrl : normUrl,
                                meta.setUrl,
                                requestedFormat == null ? "" : requestedFormat,
                                requireWav32,
                                tags);
                        return findByFile(f);
                    }
                }
            }
        }
        return null;
    }

    /** 精准查找已下载封面（按 artwork 基名或规范页面链接，绝不按纯标题匹配）。 */
    @Nullable
    CoverEntry findCover(@Nullable String pageUrl, @Nullable String artworkUrl,
                         @Nullable File coverDir) {
        String normPage = normalizeUrl(pageUrl);
        String baseKey = SoundCloudCoverClient.extractArtworkBaseKey(artworkUrl);
        if (normPage.isEmpty() && baseKey.isEmpty()) {
            return null;
        }
        synchronized (LOCK) {
            ensureLoadedLocked();
            boolean dirty = false;
            Iterator<CoverEntry> it = covers.iterator();
            while (it.hasNext()) {
                CoverEntry entry = it.next();
                File f = entry.file();
                if (!f.isFile() || f.length() <= 0L) {
                    it.remove();
                    dirty = true;
                    continue;
                }
                boolean match = (!baseKey.isEmpty() && baseKey.equals(entry.artworkBaseKey))
                        || (!normPage.isEmpty() && normPage.equals(entry.pageUrl));
                if (!match) {
                    continue;
                }
                if (!isValidImageHeader(f)) {
                    it.remove();
                    dirty = true;
                    continue;
                }
                if (dirty) {
                    persistLocked();
                }
                return entry;
            }
            if (dirty) {
                persistLocked();
            }
        }
        // 封面目录自愈：仅认 SoundCloudCoverClient 写入的 " [<coverId>]." 唯一 ID 后缀
        if (!baseKey.isEmpty() && coverDir != null && coverDir.isDirectory()) {
            String coverId = coverIdOf(baseKey);
            String token = " [" + coverId + "].";
            File[] files = coverDir.listFiles();
            if (files != null) {
                for (File f : files) {
                    if (f.isFile() && f.length() > 0L && f.getName().contains(token)
                            && isValidImageHeader(f)) {
                        recordCover(f, normPage, artworkUrl, "", 0, 0, "");
                        synchronized (LOCK) {
                            ensureLoadedLocked();
                            String targetPath = canonicalPath(f);
                            for (CoverEntry e : covers) {
                                if (targetPath.equals(canonicalPath(e.file()))) {
                                    return e;
                                }
                            }
                        }
                    }
                }
            }
        }
        return null;
    }

    @Nullable
    TrackEntry findByFile(@Nullable File file) {
        if (file == null) {
            return null;
        }
        String target = canonicalPath(file);
        synchronized (LOCK) {
            ensureLoadedLocked();
            for (TrackEntry e : tracks) {
                if (target.equals(canonicalPath(e.file()))) {
                    return e;
                }
            }
        }
        return null;
    }

    /**
     * 为即将落盘的曲目生成不会误覆盖其他曲目的文件基名：
     * 若目录下同名文件属于另一首曲目（ID/URL 不同），追加短唯一后缀 {@code [xxxxxx]}；
     * 若属于同一首曲目，则保留原基名允许原地覆盖。
     */
    String resolveNonCollidingBaseName(File dir, String desiredBase, long trackId,
                                       @Nullable String trackUrl, boolean wav32) {
        String cleanBase = sanitizeBase(desiredBase);
        if (dir == null || !dir.isDirectory()) {
            return cleanBase;
        }
        String normUrl = normalizeUrl(trackUrl);
        File[] files = dir.listFiles();
        if (files == null) {
            return cleanBase;
        }
        String suffix = shortIdentitySuffix(trackId, normUrl);
        if (suffix.isEmpty()) {
            return cleanBase;
        }
        String lowerBase = cleanBase.toLowerCase(Locale.ROOT);
        for (File existing : files) {
            if (!existing.isFile()) {
                continue;
            }
            String name = existing.getName().toLowerCase(Locale.ROOT);
            boolean collides = name.startsWith(lowerBase + ".")
                    || (wav32 && name.equals(lowerBase + "-32bit.wav"));
            if (!collides) {
                continue;
            }
            if (fileBelongsToTrack(existing, trackId, normUrl)) {
                return cleanBase;
            }
            // 同名文件属于别的曲目或无溯源归属：加短唯一标识防覆盖
            return cleanBase + " [" + suffix + "]";
        }
        return cleanBase;
    }

    private boolean fileBelongsToTrack(File file, long trackId, String normUrl) {
        TrackEntry indexed = findByFile(file);
        if (indexed != null) {
            return matchesTrackIdentity(indexed, trackId, normUrl);
        }
        AudioTagger.ReadResult meta = AudioTagger.read(file);
        if (trackId > 0L && String.valueOf(trackId).equals(meta.trackId)) {
            return true;
        }
        return !normUrl.isEmpty() && normUrl.equals(normalizeUrl(meta.sourceUrl));
    }

    void removeByFile(@Nullable File file) {
        if (file == null) {
            return;
        }
        String target = canonicalPath(file);
        synchronized (LOCK) {
            ensureLoadedLocked();
            boolean changed = false;
            Iterator<TrackEntry> tit = tracks.iterator();
            while (tit.hasNext()) {
                if (target.equals(canonicalPath(tit.next().file()))) {
                    tit.remove();
                    changed = true;
                }
            }
            Iterator<CoverEntry> cit = covers.iterator();
            while (cit.hasNext()) {
                if (target.equals(canonicalPath(cit.next().file()))) {
                    cit.remove();
                    changed = true;
                }
            }
            if (changed) {
                persistLocked();
            }
        }
    }

    void clearKind(int kind) {
        synchronized (LOCK) {
            ensureLoadedLocked();
            if (kind == DownloadStore.KIND_COVER) {
                if (!covers.isEmpty()) {
                    covers.clear();
                    persistLocked();
                }
            } else {
                if (!tracks.isEmpty()) {
                    tracks.clear();
                    persistLocked();
                }
            }
        }
    }

    void pruneMissing() {
        synchronized (LOCK) {
            ensureLoadedLocked();
            boolean changed = false;
            Iterator<TrackEntry> tit = tracks.iterator();
            while (tit.hasNext()) {
                File f = tit.next().file();
                if (!f.isFile() || f.length() <= 0L) {
                    tit.remove();
                    changed = true;
                }
            }
            Iterator<CoverEntry> cit = covers.iterator();
            while (cit.hasNext()) {
                File f = cit.next().file();
                if (!f.isFile() || f.length() <= 0L) {
                    cit.remove();
                    changed = true;
                }
            }
            if (changed) {
                persistLocked();
            }
        }
    }

    private static boolean matchesTrackIdentity(TrackEntry entry, long trackId, String normUrl) {
        if (trackId > 0L && entry.trackId > 0L && entry.trackId == trackId) {
            return true;
        }
        return !normUrl.isEmpty() && !entry.trackUrl.isEmpty() && normUrl.equals(entry.trackUrl);
    }

    private static boolean isFormatCompatible(String storedFormat, @Nullable String requestedFormat,
                                              File file) {
        if (requestedFormat == null || requestedFormat.trim().isEmpty()) {
            return true;
        }
        if (storedFormat != null && !storedFormat.isEmpty()) {
            return storedFormat.equalsIgnoreCase(requestedFormat.trim());
        }
        return isExtensionCompatible(file, requestedFormat, false);
    }

    private static boolean isExtensionCompatible(File file, @Nullable String requestedFormat,
                                                 boolean requireWav32) {
        String name = file.getName().toLowerCase(Locale.ROOT);
        if (requireWav32) {
            return name.endsWith(".wav");
        }
        if (requestedFormat == null || requestedFormat.isEmpty()) {
            return true;
        }
        String fmt = requestedFormat.toLowerCase(Locale.ROOT);
        if (fmt.startsWith("mp3")) {
            return name.endsWith(".mp3");
        }
        if (fmt.startsWith("flac")) {
            return name.endsWith(".flac");
        }
        if (fmt.equals("wav")) {
            return name.endsWith(".wav");
        }
        if (fmt.startsWith("opus")) {
            return name.endsWith(".ogg") || name.endsWith(".opus");
        }
        if (fmt.startsWith("m4a") || fmt.equals("original")) {
            return name.endsWith(".m4a") || name.endsWith(".mp4");
        }
        return true;
    }

    static boolean isValidImageHeader(File file) {
        if (file == null || !file.isFile() || file.length() < 12L) {
            return false;
        }
        byte[] h = new byte[12];
        try (InputStream in = new FileInputStream(file)) {
            if (in.read(h) < 12) {
                return false;
            }
        } catch (IOException e) {
            return false;
        }
        boolean jpg = (h[0] & 0xFF) == 0xFF && (h[1] & 0xFF) == 0xD8 && (h[2] & 0xFF) == 0xFF;
        boolean png = (h[0] & 0xFF) == 0x89 && h[1] == 'P' && h[2] == 'N' && h[3] == 'G';
        boolean webp = h[0] == 'R' && h[1] == 'I' && h[2] == 'F' && h[3] == 'F'
                && h[8] == 'W' && h[9] == 'E' && h[10] == 'B' && h[11] == 'P';
        return jpg || png || webp;
    }

    private static String coverIdOf(String base) {
        int dash = base.lastIndexOf('-');
        if (dash >= 0 && dash + 1 < base.length()) {
            String id = base.substring(dash + 1);
            if (id.length() >= 4 && id.length() <= 12) {
                return id;
            }
        }
        return String.valueOf(Math.abs(base.hashCode()) % 1000000);
    }

    private static String shortIdentitySuffix(long trackId, String normUrl) {
        if (trackId > 0L) {
            String s = String.valueOf(trackId);
            return s.length() > 6 ? s.substring(s.length() - 6) : s;
        }
        if (normUrl == null || normUrl.isEmpty()) {
            return "";
        }
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256")
                    .digest(normUrl.getBytes(StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder(6);
            for (int i = 0; i < 3; i++) {
                sb.append(String.format(Locale.ROOT, "%02x", digest[i] & 0xFF));
            }
            return sb.toString();
        } catch (Exception e) {
            return Integer.toHexString(normUrl.hashCode() & 0xFFFFFF);
        }
    }

    private static String sanitizeBase(String raw) {
        String cleaned = raw == null ? "" : raw.replaceAll("[\\\\/:*?\"<>|\\r\\n\\t]", "_").trim();
        if (cleaned.length() > 88) {
            cleaned = cleaned.substring(0, 88).trim();
        }
        return cleaned.isEmpty() ? "audio" : cleaned;
    }

    private static String canonicalPath(File file) {
        try {
            return file.getCanonicalPath();
        } catch (Exception e) {
            return file.getAbsolutePath();
        }
    }

    private static boolean safeEq(String a, String b) {
        String aa = a == null ? "" : a;
        String bb = b == null ? "" : b;
        return aa.equalsIgnoreCase(bb);
    }
}
