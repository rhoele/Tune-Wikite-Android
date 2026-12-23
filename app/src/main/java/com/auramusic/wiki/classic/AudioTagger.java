package com.auramusic.wiki.classic;

import android.media.MediaMetadataRetriever;

import java.io.BufferedOutputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.RandomAccessFile;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * 下载完成后的元数据写入器。
 *
 * <p>三条音源链路（lucida / 声云直连 / 上传者原文件）产出的容器不同，
 * 这里按扩展名分别写标签：MP3（ID3v2.3）、M4A/MP4（udta/meta/ilst）、
 * FLAC（Vorbis Comment + PICTURE）、WAV（LIST INFO + id3 块）。
 * OGG/Opus 与 TS 分片不做处理（重分页成本高，写坏风险大）。
 *
 * <p>标签写入是「尽力而为」：任何异常都只影响元数据，不影响已下载的音频。
 */
final class AudioTagger {

    static final String TAG_SC_TRACK_ID = "SC_TRACK_ID";
    static final String TAG_SC_URL = "SC_URL";
    static final String TAG_SC_SET_URL = "SC_SET_URL";
    static final String TAG_SC_RELEASE_DATE = "SC_RELEASE_DATE";
    private static final String MP4_FREEFORM_MEAN = "com.auramusic.wiki";

    static final class Tags {
        String title = "";
        String artist = "";
        String album = "";
        String albumArtist = "";
        String genre = "";
        String year = "";
        int trackNo;
        String coverUrl = "";
        String trackId = "";
        String sourceUrl = "";
        String setUrl = "";
        String releaseDate = "";
        long durationMs;

        boolean empty() {
            return isBlank(title) && isBlank(artist) && isBlank(album) && isBlank(coverUrl)
                    && isBlank(trackId) && isBlank(sourceUrl) && isBlank(setUrl)
                    && isBlank(releaseDate);
        }
    }

    static final class ReadResult {
        String title = "";
        String artist = "";
        String album = "";
        String albumArtist = "";
        String genre = "";
        String year = "";
        int trackNo;
        String trackId = "";
        String sourceUrl = "";
        String setUrl = "";
        String releaseDate = "";
        long durationMs;

        boolean hasAnyMetadata() {
            return !isBlank(title) || !isBlank(artist) || !isBlank(album) || !isBlank(genre)
                    || !isBlank(year) || trackNo > 0 || !isBlank(trackId) || !isBlank(sourceUrl)
                    || !isBlank(setUrl) || !isBlank(releaseDate);
        }
    }

    private static boolean isBlank(String s) {
        return s == null || s.trim().isEmpty();
    }

    private static final int MAX_COVER_BYTES = 4 * 1024 * 1024;
    /** 同一张专辑的封面只下载一次 */
    private static final Map<String, byte[]> COVER_CACHE = new LinkedHashMap<String, byte[]>(2, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<String, byte[]> eldest) {
            return size() > 2;
        }
    };

    private AudioTagger() {
    }

    static void write(File file, Tags tags) {
        if (file == null || tags == null || tags.empty() || !file.isFile()) {
            return;
        }
        String name = file.getName().toLowerCase(Locale.ROOT);
        try {
            byte[] cover = isBlank(tags.coverUrl) ? null : cover(tags.coverUrl);
            if (name.endsWith(".mp3")) {
                writeMp3(file, tags, cover);
            } else if (name.endsWith(".m4a") || name.endsWith(".mp4")) {
                writeMp4(file, tags, cover);
            } else if (name.endsWith(".flac")) {
                writeFlac(file, tags, cover);
            } else if (name.endsWith(".wav")) {
                writeWav(file, tags, cover);
            }
        } catch (Exception ignored) {
            // 标签失败不影响音频本身
        }
    }

    /** 读取音频文件中的标准元数据及 SoundCloud 溯源标签（支持 MP3/M4A/FLAC/WAV）。 */
    static ReadResult read(File file) {
        ReadResult out = new ReadResult();
        if (file == null || !file.isFile() || file.length() <= 0L) {
            return out;
        }
        String name = file.getName().toLowerCase(Locale.ROOT);
        try {
            if (name.endsWith(".mp3")) {
                readMp3(file, out);
            } else if (name.endsWith(".m4a") || name.endsWith(".mp4")) {
                readMp4(file, out);
            } else if (name.endsWith(".flac")) {
                readFlac(file, out);
            } else if (name.endsWith(".wav")) {
                readWav(file, out);
            }
        } catch (Exception ignored) {
            // 容器解析异常时回落到系统提取器
        }
        fillFromMediaRetriever(file, out);
        return out;
    }

    /** 校验文件头部魔数是否符合音频格式，避免将截断或 HTML 错误页误判为有效音频。 */
    static boolean isValidAudioHeader(File file) {
        if (file == null || !file.isFile() || file.length() < 12L) {
            return false;
        }
        byte[] head = new byte[12];
        try (InputStream in = new java.io.FileInputStream(file)) {
            if (in.read(head) < 12) {
                return false;
            }
        } catch (IOException e) {
            return false;
        }
        String name = file.getName().toLowerCase(Locale.ROOT);
        if (name.endsWith(".wav")) {
            return head[0] == 'R' && head[1] == 'I' && head[2] == 'F' && head[3] == 'F'
                    && head[8] == 'W' && head[9] == 'A' && head[10] == 'V' && head[11] == 'E';
        }
        if (name.endsWith(".flac")) {
            return head[0] == 'f' && head[1] == 'L' && head[2] == 'a' && head[3] == 'C';
        }
        if (name.endsWith(".m4a") || name.endsWith(".mp4")) {
            return head[4] == 'f' && head[5] == 't' && head[6] == 'y' && head[7] == 'p';
        }
        if (name.endsWith(".ogg") || name.endsWith(".opus")) {
            return head[0] == 'O' && head[1] == 'g' && head[2] == 'g' && head[3] == 'S';
        }
        if (name.endsWith(".mp3")) {
            boolean id3 = head[0] == 'I' && head[1] == 'D' && head[2] == '3';
            boolean sync = (head[0] & 0xFF) == 0xFF && (head[1] & 0xE0) == 0xE0;
            return id3 || sync;
        }
        if (name.endsWith(".ts")) {
            return head[0] == 0x47;
        }
        // 其他扩展名只要不是 HTML / JSON 错误页即可
        String prefix = new String(head, StandardCharsets.ISO_8859_1).trim().toLowerCase(Locale.ROOT);
        return !prefix.startsWith("<!doc") && !prefix.startsWith("<html") && !prefix.startsWith("{");
    }

    private static void fillFromMediaRetriever(File file, ReadResult out) {
        if (!isBlank(out.title) && !isBlank(out.artist) && !isBlank(out.album) && out.durationMs > 0L) {
            return;
        }
        MediaMetadataRetriever mmr = null;
        try {
            mmr = new MediaMetadataRetriever();
            mmr.setDataSource(file.getAbsolutePath());
            if (isBlank(out.title)) {
                out.title = safeStr(mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE));
            }
            if (isBlank(out.artist)) {
                out.artist = safeStr(mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST));
            }
            if (isBlank(out.album)) {
                out.album = safeStr(mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUM));
            }
            if (isBlank(out.albumArtist)) {
                out.albumArtist = safeStr(mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUMARTIST));
            }
            if (isBlank(out.genre)) {
                out.genre = safeStr(mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_GENRE));
            }
            if (isBlank(out.year)) {
                out.year = safeStr(mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_YEAR));
            }
            if (out.trackNo <= 0) {
                out.trackNo = parseTrackNo(mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_CD_TRACK_NUMBER));
            }
            if (out.durationMs <= 0L) {
                String dur = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION);
                if (dur != null) {
                    try {
                        out.durationMs = Long.parseLong(dur.trim());
                    } catch (Exception ignored) {
                        // 忽略
                    }
                }
            }
        } catch (Throwable ignored) {
            // 单元测试或系统不支持该格式时忽略
        } finally {
            if (mmr != null) {
                try {
                    mmr.release();
                } catch (Throwable ignored) {
                    // 忽略
                }
            }
        }
    }

    private static String safeStr(String s) {
        return s == null ? "" : s.trim();
    }

    private static int parseTrackNo(String raw) {
        if (isBlank(raw)) {
            return 0;
        }
        String trimmed = raw.trim();
        int slash = trimmed.indexOf('/');
        if (slash > 0) {
            trimmed = trimmed.substring(0, slash).trim();
        }
        try {
            int n = Integer.parseInt(trimmed);
            return Math.max(0, n);
        } catch (Exception e) {
            return 0;
        }
    }

    // ------------------------------------------------------------------
    // 封面
    // ------------------------------------------------------------------

    private static byte[] cover(String url) {
        synchronized (COVER_CACHE) {
            byte[] cached = COVER_CACHE.get(url);
            if (cached != null) {
                return cached;
            }
        }
        byte[] bytes = null;
        try {
            HttpURLConnection conn = (HttpURLConnection) new URL(url).openConnection();
            conn.setConnectTimeout(10000);
            conn.setReadTimeout(15000);
            conn.setInstanceFollowRedirects(true);
            conn.setRequestProperty("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64)");
            if (conn.getResponseCode() >= 200 && conn.getResponseCode() < 300) {
                try (InputStream in = conn.getInputStream()) {
                    ByteArrayOutputStream out = new ByteArrayOutputStream();
                    byte[] buf = new byte[16384];
                    int len;
                    int total = 0;
                    while ((len = in.read(buf)) != -1) {
                        total += len;
                        if (total > MAX_COVER_BYTES) {
                            break;
                        }
                        out.write(buf, 0, len);
                    }
                    bytes = out.toByteArray();
                }
            }
            conn.disconnect();
        } catch (Exception ignored) {
            bytes = null;
        }
        if (bytes != null && bytes.length > 0) {
            synchronized (COVER_CACHE) {
                COVER_CACHE.put(url, bytes);
            }
        }
        return bytes;
    }

    private static boolean isPng(byte[] data) {
        return data != null && data.length > 8
                && (data[0] & 0xFF) == 0x89 && data[1] == 'P' && data[2] == 'N' && data[3] == 'G';
    }

    // ------------------------------------------------------------------
    // MP3：ID3v2.3
    // ------------------------------------------------------------------

    private static void writeMp3(File file, Tags tags, byte[] cover) throws IOException {
        long audioStart = id3Length(file);
        byte[] tag = buildId3(tags, cover);
        File tmp = new File(file.getParentFile(), file.getName() + ".tagtmp");
        try (RandomAccessFile in = new RandomAccessFile(file, "r");
             OutputStream out = new BufferedOutputStream(new FileOutputStream(tmp))) {
            out.write(tag);
            in.seek(audioStart);
            byte[] buf = new byte[65536];
            int len;
            while ((len = in.read(buf)) != -1) {
                out.write(buf, 0, len);
            }
        }
        replace(tmp, file);
    }

    private static long id3Length(File file) throws IOException {
        try (InputStream in = new java.io.FileInputStream(file)) {
            byte[] head = new byte[10];
            if (in.read(head) != 10 || head[0] != 'I' || head[1] != 'D' || head[2] != '3') {
                return 0;
            }
            int size = ((head[6] & 0x7F) << 21) | ((head[7] & 0x7F) << 14)
                    | ((head[8] & 0x7F) << 7) | (head[9] & 0x7F);
            return 10L + size + ((head[5] & 0x10) != 0 ? 10L : 0L);
        }
    }

    private static byte[] buildId3(Tags tags, byte[] cover) throws IOException {
        ByteArrayOutputStream frames = new ByteArrayOutputStream();
        id3Text(frames, "TIT2", tags.title);
        id3Text(frames, "TPE1", tags.artist);
        id3Text(frames, "TALB", tags.album);
        id3Text(frames, "TPE2", tags.albumArtist);
        id3Text(frames, "TCON", tags.genre);
        id3Text(frames, "TYER", tags.year);
        if (tags.trackNo > 0) {
            id3Text(frames, "TRCK", String.valueOf(tags.trackNo));
        }
        id3Txxx(frames, TAG_SC_TRACK_ID, tags.trackId);
        id3Txxx(frames, TAG_SC_URL, tags.sourceUrl);
        id3Txxx(frames, TAG_SC_SET_URL, tags.setUrl);
        id3Txxx(frames, TAG_SC_RELEASE_DATE, tags.releaseDate);
        if (cover != null && cover.length > 0) {
            ByteArrayOutputStream body = new ByteArrayOutputStream();
            body.write(0x00);
            body.write((isPng(cover) ? "image/png" : "image/jpeg").getBytes(StandardCharsets.ISO_8859_1));
            body.write(0x00);
            body.write(0x03);
            body.write(0x00);
            body.write(cover);
            frame(frames, "APIC", body.toByteArray());
        }
        byte[] body = frames.toByteArray();
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        out.write(new byte[]{'I', 'D', '3', 0x03, 0x00, 0x00});
        int size = body.length;
        out.write((size >> 21) & 0x7F);
        out.write((size >> 14) & 0x7F);
        out.write((size >> 7) & 0x7F);
        out.write(size & 0x7F);
        out.write(body);
        return out.toByteArray();
    }

    private static void id3Text(ByteArrayOutputStream out, String id, String value) throws IOException {
        if (value == null || value.trim().isEmpty()) {
            return;
        }
        ByteArrayOutputStream body = new ByteArrayOutputStream();
        body.write(0x01);
        body.write(0xFF);
        body.write(0xFE);
        body.write(value.trim().getBytes(StandardCharsets.UTF_16LE));
        frame(out, id, body.toByteArray());
    }

    private static void id3Txxx(ByteArrayOutputStream out, String desc, String value) throws IOException {
        if (isBlank(desc) || isBlank(value)) {
            return;
        }
        ByteArrayOutputStream body = new ByteArrayOutputStream();
        body.write(0x01); // UTF-16 with BOM (ID3v2.3)
        body.write(0xFF);
        body.write(0xFE);
        body.write(desc.trim().getBytes(StandardCharsets.UTF_16LE));
        body.write(0x00);
        body.write(0x00);
        body.write(0xFF);
        body.write(0xFE);
        body.write(value.trim().getBytes(StandardCharsets.UTF_16LE));
        frame(out, "TXXX", body.toByteArray());
    }

    private static void readMp3(File file, ReadResult out) throws IOException {
        long len = id3Length(file);
        if (len <= 10 || len > 8 * 1024 * 1024L) {
            return;
        }
        byte[] id3 = readRange(file, 0, (int) len);
        parseId3(id3, out);
    }

    private static void parseId3(byte[] data, ReadResult out) {
        if (data == null || data.length < 10 || data[0] != 'I' || data[1] != 'D' || data[2] != '3') {
            return;
        }
        int major = data[3] & 0xFF;
        int tagSize = ((data[6] & 0x7F) << 21) | ((data[7] & 0x7F) << 14)
                | ((data[8] & 0x7F) << 7) | (data[9] & 0x7F);
        int end = Math.min(data.length, 10 + tagSize);
        int p = 10;
        if ((data[5] & 0x40) != 0 && p + 4 <= end) {
            int extSize = major >= 4
                    ? (((data[p] & 0x7F) << 21) | ((data[p + 1] & 0x7F) << 14)
                    | ((data[p + 2] & 0x7F) << 7) | (data[p + 3] & 0x7F))
                    : (int) readU32(data, p);
            p += Math.max(4, extSize);
        }
        while (p + 10 <= end) {
            if (data[p] == 0) {
                break;
            }
            String id = new String(data, p, 4, StandardCharsets.ISO_8859_1);
            int frameSize = major >= 4
                    ? (((data[p + 4] & 0x7F) << 21) | ((data[p + 5] & 0x7F) << 14)
                    | ((data[p + 6] & 0x7F) << 7) | (data[p + 7] & 0x7F))
                    : (int) readU32(data, p + 4);
            int bodyStart = p + 10;
            if (frameSize <= 0 || bodyStart + frameSize > end) {
                break;
            }
            if ("TXXX".equals(id)) {
                String[] kv = decodeId3Txxx(data, bodyStart, frameSize);
                if (kv != null) {
                    applyCustomTag(kv[0], kv[1], out);
                }
            } else if (id.startsWith("T")) {
                String text = decodeId3Text(data, bodyStart, frameSize);
                if (!isBlank(text)) {
                    switch (id) {
                        case "TIT2":
                            out.title = text;
                            break;
                        case "TPE1":
                            out.artist = text;
                            break;
                        case "TALB":
                            out.album = text;
                            break;
                        case "TPE2":
                            out.albumArtist = text;
                            break;
                        case "TCON":
                            out.genre = text;
                            break;
                        case "TYER":
                        case "TDRC":
                            if (isBlank(out.year)) {
                                out.year = text;
                            }
                            break;
                        case "TRCK":
                            out.trackNo = parseTrackNo(text);
                            break;
                        default:
                            break;
                    }
                }
            }
            p = bodyStart + frameSize;
        }
    }

    private static String decodeId3Text(byte[] data, int offset, int length) {
        if (length <= 1) {
            return "";
        }
        int enc = data[offset] & 0xFF;
        return decodeId3Segment(enc, data, offset + 1, length - 1).trim();
    }

    private static String[] decodeId3Txxx(byte[] data, int offset, int length) {
        if (length <= 2) {
            return null;
        }
        int enc = data[offset] & 0xFF;
        int start = offset + 1;
        int end = offset + length;
        int sepStart = -1;
        int sepLen = 1;
        if (enc == 1 || enc == 2) {
            sepLen = 2;
            for (int i = start; i + 1 < end; i += 2) {
                if (data[i] == 0 && data[i + 1] == 0) {
                    sepStart = i;
                    break;
                }
            }
        } else {
            for (int i = start; i < end; i++) {
                if (data[i] == 0) {
                    sepStart = i;
                    break;
                }
            }
        }
        if (sepStart < 0) {
            return null;
        }
        String key = decodeId3Segment(enc, data, start, sepStart - start).trim();
        int valStart = sepStart + sepLen;
        String value = valStart >= end ? "" : decodeId3Segment(enc, data, valStart, end - valStart).trim();
        return new String[]{key, value};
    }

    private static String decodeId3Segment(int enc, byte[] data, int offset, int length) {
        if (length <= 0) {
            return "";
        }
        String raw;
        if (enc == 1) {
            if (length >= 2 && (data[offset] & 0xFF) == 0xFF && (data[offset + 1] & 0xFF) == 0xFE) {
                raw = new String(data, offset + 2, length - 2, StandardCharsets.UTF_16LE);
            } else if (length >= 2 && (data[offset] & 0xFF) == 0xFE && (data[offset + 1] & 0xFF) == 0xFF) {
                raw = new String(data, offset + 2, length - 2, StandardCharsets.UTF_16BE);
            } else {
                raw = new String(data, offset, length, StandardCharsets.UTF_16);
            }
        } else if (enc == 2) {
            raw = new String(data, offset, length, StandardCharsets.UTF_16BE);
        } else if (enc == 3) {
            raw = new String(data, offset, length, StandardCharsets.UTF_8);
        } else {
            raw = new String(data, offset, length, StandardCharsets.ISO_8859_1);
        }
        int nul = raw.indexOf('\u0000');
        return nul >= 0 ? raw.substring(0, nul) : raw;
    }

    private static void applyCustomTag(String key, String value, ReadResult out) {
        if (isBlank(key) || isBlank(value)) {
            return;
        }
        String upper = key.trim().toUpperCase(Locale.ROOT);
        if (TAG_SC_TRACK_ID.equals(upper)) {
            out.trackId = value.trim();
        } else if (TAG_SC_URL.equals(upper)) {
            out.sourceUrl = value.trim();
        } else if (TAG_SC_SET_URL.equals(upper)) {
            out.setUrl = value.trim();
        } else if (TAG_SC_RELEASE_DATE.equals(upper)) {
            out.releaseDate = value.trim();
        }
    }

    private static void frame(ByteArrayOutputStream out, String id, byte[] body) throws IOException {
        byte[] name = id.getBytes(StandardCharsets.ISO_8859_1);
        out.write(name, 0, 4);
        int size = body.length;
        out.write((size >> 24) & 0xFF);
        out.write((size >> 16) & 0xFF);
        out.write((size >> 8) & 0xFF);
        out.write(size & 0xFF);
        out.write(0x00);
        out.write(0x00);
        out.write(body);
    }

    // ------------------------------------------------------------------
    // M4A / MP4：udta/meta/ilst
    // ------------------------------------------------------------------

    private static void writeMp4(File file, Tags tags, byte[] cover) throws IOException {
        long[] moov = findTopBox(file, "moov");
        if (moov == null || moov[1] > Integer.MAX_VALUE) {
            return;
        }
        byte[] moovData = readRange(file, moov[0], (int) moov[1]);
        int moovHeader = readU32(moovData, 0) == 1 ? 16 : 8;
        if (moovHeader > moovData.length) {
            return;
        }
        byte[] udta = buildUdta(tags, cover);
        // 移除旧 udta（即便原文件已带 ilst 也重新写入完整标签与溯源键），避免静默跳过
        ByteArrayOutputStream rebuilt = new ByteArrayOutputStream(moovData.length + udta.length);
        rebuilt.write(new byte[8]); // 占位 32-bit moov 头，最后回填
        int p = moovHeader;
        while (p + 8 <= moovData.length) {
            long sz = readU32(moovData, p);
            int hdr = 8;
            if (sz == 1 && p + 16 <= moovData.length) {
                sz = readU64(moovData, p + 8);
                hdr = 16;
            } else if (sz == 0) {
                sz = moovData.length - p;
            }
            if (sz < hdr || p + sz > moovData.length) {
                return;
            }
            String childType = new String(moovData, p + 4, 4, StandardCharsets.ISO_8859_1);
            if (!"udta".equals(childType)) {
                rebuilt.write(moovData, p, (int) sz);
            }
            p += (int) sz;
        }
        rebuilt.write(udta);
        byte[] newMoov = rebuilt.toByteArray();
        writeU32(newMoov, 0, newMoov.length);
        newMoov[4] = 'm';
        newMoov[5] = 'o';
        newMoov[6] = 'o';
        newMoov[7] = 'v';

        int delta = newMoov.length - moovData.length;
        boolean moovLast = moov[0] + moov[1] == file.length();
        if (!moovLast && delta != 0) {
            adjustChunkOffsets(newMoov, 0, newMoov.length, delta);
        }
        File tmp = new File(file.getParentFile(), file.getName() + ".tagtmp");
        try (RandomAccessFile in = new RandomAccessFile(file, "r");
             OutputStream out = new BufferedOutputStream(new FileOutputStream(tmp))) {
            copyRange(in, out, 0, moov[0]);
            out.write(newMoov);
            copyRange(in, out, moov[0] + moov[1], file.length());
        }
        replace(tmp, file);
    }

    private static byte[] buildUdta(Tags tags, byte[] cover) throws IOException {
        ByteArrayOutputStream ilst = new ByteArrayOutputStream();
        mp4Text(ilst, "©nam", tags.title);
        mp4Text(ilst, "©ART", tags.artist);
        mp4Text(ilst, "aART", tags.albumArtist);
        mp4Text(ilst, "©alb", tags.album);
        mp4Text(ilst, "©gen", tags.genre);
        mp4Text(ilst, "©day", tags.year);
        if (tags.trackNo > 0) {
            ByteArrayOutputStream trkn = new ByteArrayOutputStream();
            trkn.write(0);
            trkn.write(0);
            trkn.write((tags.trackNo >> 8) & 0xFF);
            trkn.write(tags.trackNo & 0xFF);
            trkn.write(0);
            trkn.write(0);
            trkn.write(0);
            trkn.write(0);
            ilst.write(box("trkn", dataBox(0, trkn.toByteArray())));
        }
        mp4Freeform(ilst, TAG_SC_TRACK_ID, tags.trackId);
        mp4Freeform(ilst, TAG_SC_URL, tags.sourceUrl);
        mp4Freeform(ilst, TAG_SC_SET_URL, tags.setUrl);
        mp4Freeform(ilst, TAG_SC_RELEASE_DATE, tags.releaseDate);
        if (cover != null && cover.length > 0) {
            ilst.write(box("covr", dataBox(isPng(cover) ? 14 : 13, cover)));
        }
        byte[] hdlr = box("hdlr", new byte[]{
                0, 0, 0, 0,
                0, 0, 0, 0,
                'm', 'd', 'i', 'r',
                0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0,
                0});
        ByteArrayOutputStream metaBody = new ByteArrayOutputStream();
        metaBody.write(new byte[4]);
        metaBody.write(hdlr);
        metaBody.write(box("ilst", ilst.toByteArray()));
        return box("udta", box("meta", metaBody.toByteArray()));
    }

    private static void mp4Freeform(ByteArrayOutputStream ilst, String name, String value)
            throws IOException {
        if (isBlank(name) || isBlank(value)) {
            return;
        }
        ByteArrayOutputStream meanBody = new ByteArrayOutputStream();
        meanBody.write(new byte[4]);
        meanBody.write(MP4_FREEFORM_MEAN.getBytes(StandardCharsets.UTF_8));
        ByteArrayOutputStream nameBody = new ByteArrayOutputStream();
        nameBody.write(new byte[4]);
        nameBody.write(name.trim().getBytes(StandardCharsets.UTF_8));
        ByteArrayOutputStream item = new ByteArrayOutputStream();
        item.write(box("mean", meanBody.toByteArray()));
        item.write(box("name", nameBody.toByteArray()));
        item.write(dataBox(1, value.trim().getBytes(StandardCharsets.UTF_8)));
        ilst.write(box("----", item.toByteArray()));
    }

    private static void readMp4(File file, ReadResult out) throws IOException {
        long[] moov = findTopBox(file, "moov");
        if (moov == null || moov[1] <= 8 || moov[1] > 16 * 1024 * 1024L) {
            return;
        }
        byte[] moovData = readRange(file, moov[0], (int) moov[1]);
        int[] udta = findChildBox(moovData, 8, moovData.length, "udta");
        if (udta == null) {
            return;
        }
        int[] meta = findChildBox(moovData, udta[0], udta[1], "meta");
        if (meta == null || meta[0] + 4 > meta[1]) {
            return;
        }
        int[] ilst = findChildBox(moovData, meta[0] + 4, meta[1], "ilst");
        if (ilst == null) {
            return;
        }
        int p = ilst[0];
        int end = ilst[1];
        while (p + 8 <= end) {
            int size = (int) readU32(moovData, p);
            if (size < 8 || p + size > end) {
                break;
            }
            String atom = new String(moovData, p + 4, 4, StandardCharsets.ISO_8859_1);
            int bodyStart = p + 8;
            int bodyEnd = p + size;
            if ("----".equals(atom)) {
                int[] nameBox = findChildBox(moovData, bodyStart, bodyEnd, "name");
                int[] dataBox = findChildBox(moovData, bodyStart, bodyEnd, "data");
                if (nameBox != null && dataBox != null
                        && nameBox[0] + 4 <= nameBox[1] && dataBox[0] + 8 <= dataBox[1]) {
                    String k = new String(moovData, nameBox[0] + 4, nameBox[1] - nameBox[0] - 4,
                            StandardCharsets.UTF_8).trim();
                    String v = new String(moovData, dataBox[0] + 8, dataBox[1] - dataBox[0] - 8,
                            StandardCharsets.UTF_8).trim();
                    applyCustomTag(k, v, out);
                }
            } else if ("trkn".equals(atom)) {
                int[] dataBox = findChildBox(moovData, bodyStart, bodyEnd, "data");
                if (dataBox != null && dataBox[0] + 12 <= dataBox[1]) {
                    int num = ((moovData[dataBox[0] + 10] & 0xFF) << 8)
                            | (moovData[dataBox[0] + 11] & 0xFF);
                    if (num > 0) {
                        out.trackNo = num;
                    }
                }
            } else {
                int[] dataBox = findChildBox(moovData, bodyStart, bodyEnd, "data");
                if (dataBox != null && dataBox[0] + 8 <= dataBox[1]) {
                    String val = new String(moovData, dataBox[0] + 8, dataBox[1] - dataBox[0] - 8,
                            StandardCharsets.UTF_8).trim();
                    if (!val.isEmpty()) {
                        switch (atom) {
                            case "©nam":
                                out.title = val;
                                break;
                            case "©ART":
                                out.artist = val;
                                break;
                            case "aART":
                                out.albumArtist = val;
                                break;
                            case "©alb":
                                out.album = val;
                                break;
                            case "©gen":
                                out.genre = val;
                                break;
                            case "©day":
                                out.year = val;
                                break;
                            default:
                                break;
                        }
                    }
                }
            }
            p = bodyEnd;
        }
    }

    private static int[] findChildBox(byte[] data, int start, int end, String wanted) {
        int p = start;
        while (p + 8 <= end) {
            int size = (int) readU32(data, p);
            int header = 8;
            if (size == 1 && p + 16 <= end) {
                size = (int) readU64(data, p + 8);
                header = 16;
            }
            if (size < header || p + size > end) {
                return null;
            }
            String type = new String(data, p + 4, 4, StandardCharsets.ISO_8859_1);
            if (wanted.equals(type)) {
                return new int[]{p + header, p + size};
            }
            p += size;
        }
        return null;
    }

    private static void mp4Text(ByteArrayOutputStream ilst, String key, String value) throws IOException {
        if (value == null || value.trim().isEmpty()) {
            return;
        }
        ilst.write(box(key, dataBox(1, value.getBytes(StandardCharsets.UTF_8))));
    }

    private static byte[] dataBox(int type, byte[] payload) throws IOException {
        ByteArrayOutputStream body = new ByteArrayOutputStream();
        body.write((type >> 24) & 0xFF);
        body.write((type >> 16) & 0xFF);
        body.write((type >> 8) & 0xFF);
        body.write(type & 0xFF);
        body.write(new byte[4]);
        body.write(payload);
        return box("data", body.toByteArray());
    }

    private static byte[] box(String type, byte[] body) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        int size = body.length + 8;
        out.write((size >> 24) & 0xFF);
        out.write((size >> 16) & 0xFF);
        out.write((size >> 8) & 0xFF);
        out.write(size & 0xFF);
        out.write(type.getBytes(StandardCharsets.ISO_8859_1), 0, 4);
        out.write(body);
        return out.toByteArray();
    }

    private static final String[] MP4_CONTAINERS = {
            "moov", "trak", "mdia", "minf", "stbl", "edts", "dinf", "mvex", "udta"
    };

    /** moov 不在文件末尾时，插入 udta 会让后续数据整体后移，需要修正 stco/co64。 */
    private static void adjustChunkOffsets(byte[] data, int start, int end, int delta) {
        int p = start;
        while (p + 8 <= end) {
            int size = (int) readU32(data, p);
            String type = new String(data, p + 4, 4, StandardCharsets.ISO_8859_1);
            int header = 8;
            if (size == 1) {
                if (p + 16 > end) {
                    return;
                }
                size = (int) readU64(data, p + 8);
                header = 16;
            }
            if (size < header || p + size > end) {
                return;
            }
            int body = p + header;
            int bodyEnd = p + size;
            if ("stco".equals(type)) {
                int count = (int) readU32(data, body + 4);
                for (int i = 0; i < count && body + 8 + i * 4 + 4 <= bodyEnd; i++) {
                    long value = readU32(data, body + 8 + i * 4);
                    writeU32(data, body + 8 + i * 4, (int) (value + delta));
                }
            } else if ("co64".equals(type)) {
                int count = (int) readU32(data, body + 4);
                for (int i = 0; i < count && body + 8 + i * 8 + 8 <= bodyEnd; i++) {
                    long value = readU64(data, body + 8 + i * 8);
                    writeU64(data, body + 8 + i * 8, value + delta);
                }
            } else {
                for (String container : MP4_CONTAINERS) {
                    if (container.equals(type)) {
                        adjustChunkOffsets(data, body, bodyEnd, delta);
                        break;
                    }
                }
            }
            p = bodyEnd;
        }
    }

    private static long[] findTopBox(File file, String wanted) throws IOException {
        try (RandomAccessFile in = new RandomAccessFile(file, "r")) {
            long p = 0;
            long length = in.length();
            byte[] head = new byte[16];
            while (p + 8 <= length) {
                in.seek(p);
                in.readFully(head, 0, 8);
                int size = (int) readU32(head, 0);
                String type = new String(head, 4, 4, StandardCharsets.ISO_8859_1);
                int header = 8;
                if (size == 1) {
                    in.readFully(head, 8, 8);
                    size = (int) readU64(head, 8);
                    header = 16;
                } else if (size == 0) {
                    size = (int) (length - p);
                }
                if (size < header) {
                    return null;
                }
                if (wanted.equals(type)) {
                    return new long[]{p, size};
                }
                p += size;
            }
        }
        return null;
    }

    private static byte[] readRange(File file, long offset, int length) throws IOException {
        byte[] data = new byte[length];
        try (RandomAccessFile in = new RandomAccessFile(file, "r")) {
            in.seek(offset);
            in.readFully(data);
        }
        return data;
    }

    private static void copyRange(RandomAccessFile in, OutputStream out, long from, long to)
            throws IOException {
        in.seek(from);
        byte[] buf = new byte[65536];
        long left = to - from;
        while (left > 0) {
            int read = in.read(buf, 0, (int) Math.min(buf.length, left));
            if (read < 0) {
                break;
            }
            out.write(buf, 0, read);
            left -= read;
        }
    }

    // ------------------------------------------------------------------
    // FLAC：Vorbis Comment + PICTURE
    // ------------------------------------------------------------------

    private static void writeFlac(File file, Tags tags, byte[] cover) throws IOException {
        List<byte[]> blocks = new ArrayList<>();
        long audioStart;
        long fileLen = file.length();
        try (RandomAccessFile raf = new RandomAccessFile(file, "r")) {
            if (fileLen < 8) {
                return;
            }
            byte[] magic = new byte[4];
            raf.readFully(magic);
            if (magic[0] != 'f' || magic[1] != 'L' || magic[2] != 'a' || magic[3] != 'C') {
                return;
            }
            audioStart = fileLen;
            byte[] hdr = new byte[4];
            while (raf.getFilePointer() + 4 <= fileLen) {
                raf.readFully(hdr);
                boolean isLast = (hdr[0] & 0x80) != 0;
                int type = hdr[0] & 0x7F;
                int length = ((hdr[1] & 0xFF) << 16) | ((hdr[2] & 0xFF) << 8)
                        | (hdr[3] & 0xFF);
                if (raf.getFilePointer() + length > fileLen) {
                    return;
                }
                if (type != 4 && type != 6) {
                    byte[] block = new byte[length + 4];
                    System.arraycopy(hdr, 0, block, 0, 4);
                    raf.readFully(block, 4, length);
                    blocks.add(block);
                } else {
                    raf.seek(raf.getFilePointer() + length);
                }
                if (isLast) {
                    audioStart = raf.getFilePointer();
                    break;
                }
            }
        }
        blocks.add(flacBlock(4, vorbisComment(tags)));
        if (cover != null && cover.length > 0) {
            blocks.add(flacBlock(6, flacPicture(cover)));
        }
        File tmp = new File(file.getParentFile(), file.getName() + ".tagtmp");
        try (RandomAccessFile in = new RandomAccessFile(file, "r");
             OutputStream out = new BufferedOutputStream(new FileOutputStream(tmp), 65536)) {
            out.write(new byte[]{'f', 'L', 'a', 'C'});
            for (int i = 0; i < blocks.size(); i++) {
                byte[] block = blocks.get(i);
                block[0] = (byte) ((i == blocks.size() - 1) ? (block[0] | 0x80) : (block[0] & 0x7F));
                out.write(block);
            }
            copyRange(in, out, audioStart, fileLen);
        }
        replace(tmp, file);
    }

    private static void readFlac(File file, ReadResult out) throws IOException {
        long fileLen = file.length();
        if (fileLen < 8) {
            return;
        }
        try (RandomAccessFile raf = new RandomAccessFile(file, "r")) {
            byte[] magic = new byte[4];
            raf.readFully(magic);
            if (magic[0] != 'f' || magic[1] != 'L' || magic[2] != 'a' || magic[3] != 'C') {
                return;
            }
            byte[] hdr = new byte[4];
            while (raf.getFilePointer() + 4 <= fileLen) {
                raf.readFully(hdr);
                boolean isLast = (hdr[0] & 0x80) != 0;
                int type = hdr[0] & 0x7F;
                int length = ((hdr[1] & 0xFF) << 16) | ((hdr[2] & 0xFF) << 8)
                        | (hdr[3] & 0xFF);
                if (raf.getFilePointer() + length > fileLen) {
                    break;
                }
                if (type == 4 && length <= 2 * 1024 * 1024) {
                    byte[] body = new byte[length];
                    raf.readFully(body);
                    parseVorbisComment(body, out);
                    break;
                } else {
                    raf.seek(raf.getFilePointer() + length);
                }
                if (isLast) {
                    break;
                }
            }
        }
    }

    private static void parseVorbisComment(byte[] data, ReadResult out) {
        if (data.length < 8) {
            return;
        }
        int vendorLen = (int) readLe32(data, 0);
        int p = 4 + vendorLen;
        if (vendorLen < 0 || p + 4 > data.length) {
            return;
        }
        int count = (int) readLe32(data, p);
        p += 4;
        for (int i = 0; i < count && p + 4 <= data.length; i++) {
            int len = (int) readLe32(data, p);
            p += 4;
            if (len < 0 || p + len > data.length) {
                break;
            }
            String entry = new String(data, p, len, StandardCharsets.UTF_8);
            p += len;
            int eq = entry.indexOf('=');
            if (eq <= 0) {
                continue;
            }
            String key = entry.substring(0, eq).trim().toUpperCase(Locale.ROOT);
            String val = entry.substring(eq + 1).trim();
            if (val.isEmpty()) {
                continue;
            }
            switch (key) {
                case "TITLE":
                    out.title = val;
                    break;
                case "ARTIST":
                    out.artist = val;
                    break;
                case "ALBUM":
                    out.album = val;
                    break;
                case "ALBUMARTIST":
                    out.albumArtist = val;
                    break;
                case "GENRE":
                    out.genre = val;
                    break;
                case "DATE":
                    out.year = val;
                    break;
                case "TRACKNUMBER":
                    out.trackNo = parseTrackNo(val);
                    break;
                default:
                    applyCustomTag(key, val, out);
                    break;
            }
        }
    }

    private static byte[] flacBlock(int type, byte[] body) {
        byte[] block = new byte[body.length + 4];
        block[0] = (byte) type;
        block[1] = (byte) ((body.length >> 16) & 0xFF);
        block[2] = (byte) ((body.length >> 8) & 0xFF);
        block[3] = (byte) (body.length & 0xFF);
        System.arraycopy(body, 0, block, 4, body.length);
        return block;
    }

    private static byte[] vorbisComment(Tags tags) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] vendor = "SoundCloud".getBytes(StandardCharsets.UTF_8);
        le32(out, vendor.length);
        out.write(vendor);
        List<String> fields = new ArrayList<>();
        addVorbis(fields, "TITLE", tags.title);
        addVorbis(fields, "ARTIST", tags.artist);
        addVorbis(fields, "ALBUM", tags.album);
        addVorbis(fields, "ALBUMARTIST", tags.albumArtist);
        addVorbis(fields, "GENRE", tags.genre);
        addVorbis(fields, "DATE", tags.year);
        if (tags.trackNo > 0) {
            addVorbis(fields, "TRACKNUMBER", String.valueOf(tags.trackNo));
        }
        addVorbis(fields, TAG_SC_TRACK_ID, tags.trackId);
        addVorbis(fields, TAG_SC_URL, tags.sourceUrl);
        addVorbis(fields, TAG_SC_SET_URL, tags.setUrl);
        addVorbis(fields, TAG_SC_RELEASE_DATE, tags.releaseDate);
        le32(out, fields.size());
        for (String field : fields) {
            byte[] bytes = field.getBytes(StandardCharsets.UTF_8);
            le32(out, bytes.length);
            out.write(bytes);
        }
        return out.toByteArray();
    }

    private static void addVorbis(List<String> fields, String key, String value) {
        if (value != null && !value.trim().isEmpty()) {
            fields.add(key + "=" + value.trim());
        }
    }

    private static byte[] flacPicture(byte[] cover) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        be32(out, 3);
        String mime = isPng(cover) ? "image/png" : "image/jpeg";
        be32(out, mime.length());
        out.write(mime.getBytes(StandardCharsets.US_ASCII));
        be32(out, 0);
        be32(out, 0);
        be32(out, 0);
        be32(out, 0);
        be32(out, 0);
        be32(out, cover.length);
        out.write(cover);
        return out.toByteArray();
    }

    // ------------------------------------------------------------------
    // WAV：LIST INFO + id3 块
    // ------------------------------------------------------------------

    private static void writeWav(File file, Tags tags, byte[] cover) throws IOException {
        byte[] id3 = buildId3(tags, cover);
        ByteArrayOutputStream info = new ByteArrayOutputStream();
        wavInfo(info, "INAM", tags.title);
        wavInfo(info, "IART", tags.artist);
        wavInfo(info, "IPRD", tags.album);
        wavInfo(info, "ICRD", tags.year);
        wavInfo(info, "IGNR", tags.genre);
        if (tags.trackNo > 0) {
            wavInfo(info, "ITRK", String.valueOf(tags.trackNo));
        }
        byte[] list = info.size() == 0 ? new byte[0]
                : chunk("LIST", concat("INFO".getBytes(StandardCharsets.US_ASCII), info.toByteArray()));
        byte[] id3Chunk = chunk("id3 ", id3);
        try (RandomAccessFile raf = new RandomAccessFile(file, "rw")) {
            long fileLen = raf.length();
            if (fileLen < 12) {
                return;
            }
            raf.seek(0);
            byte[] head = new byte[12];
            raf.readFully(head);
            if (head[0] != 'R' || head[1] != 'I' || head[2] != 'F' || head[3] != 'F'
                    || head[8] != 'W' || head[9] != 'A' || head[10] != 'V' || head[11] != 'E') {
                return;
            }
            // 找到末尾已存在的 LIST/INFO 与 id3 块的起始位置，干净覆盖避免重复追加
            long trimEnd = fileLen;
            long p = 12;
            byte[] ch = new byte[8];
            long lastCoreEnd = 12;
            while (p + 8 <= fileLen) {
                raf.seek(p);
                raf.readFully(ch);
                String cid = new String(ch, 0, 4, StandardCharsets.ISO_8859_1);
                long csize = readLe32(ch, 4);
                long padded = csize + (csize & 1L);
                long next = p + 8 + padded;
                if (next > fileLen) {
                    lastCoreEnd = fileLen;
                    break;
                }
                boolean isMeta = "id3 ".equals(cid) || "ID3 ".equals(cid);
                if (!isMeta && "LIST".equals(cid) && csize >= 4) {
                    byte[] sub = new byte[4];
                    raf.readFully(sub);
                    isMeta = "INFO".equals(new String(sub, StandardCharsets.ISO_8859_1));
                }
                if (!isMeta) {
                    lastCoreEnd = next;
                }
                p = next;
            }
            if (lastCoreEnd >= 12 && lastCoreEnd <= fileLen) {
                trimEnd = lastCoreEnd;
            }
            raf.setLength(trimEnd);
            raf.seek(trimEnd);
            raf.write(list);
            raf.write(id3Chunk);
            long newRiffSize = raf.length() - 8;
            raf.seek(4);
            raf.write(new byte[]{(byte) (newRiffSize & 0xFF), (byte) ((newRiffSize >> 8) & 0xFF),
                    (byte) ((newRiffSize >> 16) & 0xFF), (byte) ((newRiffSize >> 24) & 0xFF)});
        }
    }

    private static void readWav(File file, ReadResult out) throws IOException {
        try (RandomAccessFile raf = new RandomAccessFile(file, "r")) {
            long fileLen = raf.length();
            if (fileLen < 12) {
                return;
            }
            byte[] head = new byte[12];
            raf.readFully(head);
            if (head[0] != 'R' || head[1] != 'I' || head[2] != 'F' || head[3] != 'F') {
                return;
            }
            long p = 12;
            byte[] ch = new byte[8];
            while (p + 8 <= fileLen) {
                raf.seek(p);
                raf.readFully(ch);
                String cid = new String(ch, 0, 4, StandardCharsets.ISO_8859_1);
                long csize = readLe32(ch, 4);
                long padded = csize + (csize & 1L);
                if (p + 8 + csize > fileLen) {
                    break;
                }
                if (("id3 ".equals(cid) || "ID3 ".equals(cid)) && csize <= 8 * 1024 * 1024L) {
                    byte[] body = new byte[(int) csize];
                    raf.readFully(body);
                    parseId3(body, out);
                } else if ("LIST".equals(cid) && csize >= 4 && csize <= 2 * 1024 * 1024L) {
                    byte[] body = new byte[(int) csize];
                    raf.readFully(body);
                    if ("INFO".equals(new String(body, 0, 4, StandardCharsets.ISO_8859_1))) {
                        parseWavInfo(body, out);
                    }
                }
                p += 8 + padded;
            }
        }
    }

    private static void parseWavInfo(byte[] body, ReadResult out) {
        int p = 4;
        while (p + 8 <= body.length) {
            String id = new String(body, p, 4, StandardCharsets.ISO_8859_1);
            int size = (int) readLe32(body, p + 4);
            int start = p + 8;
            if (size < 0 || start + size > body.length) {
                break;
            }
            String val = new String(body, start, size, StandardCharsets.UTF_8);
            int nul = val.indexOf('\u0000');
            if (nul >= 0) {
                val = val.substring(0, nul);
            }
            val = val.trim();
            if (!val.isEmpty()) {
                switch (id) {
                    case "INAM":
                        if (isBlank(out.title)) out.title = val;
                        break;
                    case "IART":
                        if (isBlank(out.artist)) out.artist = val;
                        break;
                    case "IPRD":
                        if (isBlank(out.album)) out.album = val;
                        break;
                    case "ICRD":
                        if (isBlank(out.year)) out.year = val;
                        break;
                    case "IGNR":
                        if (isBlank(out.genre)) out.genre = val;
                        break;
                    case "ITRK":
                        if (out.trackNo <= 0) out.trackNo = parseTrackNo(val);
                        break;
                    default:
                        break;
                }
            }
            p = start + size + (size & 1);
        }
    }

    private static void wavInfo(ByteArrayOutputStream out, String id, String value) throws IOException {
        if (value == null || value.trim().isEmpty()) {
            return;
        }
        byte[] bytes = (value.trim() + "\u0000").getBytes(StandardCharsets.UTF_8);
        out.write(id.getBytes(StandardCharsets.ISO_8859_1), 0, 4);
        le32(out, bytes.length);
        out.write(bytes);
        if ((bytes.length & 1) == 1) {
            out.write(0);
        }
    }

    private static byte[] chunk(String id, byte[] body) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        out.write(id.getBytes(StandardCharsets.ISO_8859_1), 0, 4);
        le32(out, body.length);
        out.write(body);
        if ((body.length & 1) == 1) {
            out.write(0);
        }
        return out.toByteArray();
    }

    // ------------------------------------------------------------------
    // 通用工具
    // ------------------------------------------------------------------

    private static byte[] concat(byte[] a, byte[] b) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        out.write(a);
        out.write(b);
        return out.toByteArray();
    }

    private static void replace(File tmp, File target) throws IOException {
        if (!tmp.renameTo(target)) {
            try (InputStream in = new java.io.FileInputStream(tmp);
                 OutputStream out = new BufferedOutputStream(new FileOutputStream(target))) {
                byte[] buf = new byte[65536];
                int len;
                while ((len = in.read(buf)) != -1) {
                    out.write(buf, 0, len);
                }
            }
            if (!tmp.delete()) {
                tmp.deleteOnExit();
            }
        }
    }

    private static int indexOf(byte[] data, String ascii) {
        byte[] needle = ascii.getBytes(StandardCharsets.ISO_8859_1);
        outer:
        for (int i = 0; i + needle.length <= data.length; i++) {
            for (int j = 0; j < needle.length; j++) {
                if (data[i + j] != needle[j]) {
                    continue outer;
                }
            }
            return i;
        }
        return -1;
    }

    private static long readU32(byte[] data, int offset) {
        return ((long) (data[offset] & 0xFF) << 24) | ((data[offset + 1] & 0xFF) << 16)
                | ((data[offset + 2] & 0xFF) << 8) | (data[offset + 3] & 0xFF);
    }

    private static long readU64(byte[] data, int offset) {
        return (readU32(data, offset) << 32) | readU32(data, offset + 4);
    }

    private static void writeU32(byte[] data, int offset, int value) {
        data[offset] = (byte) ((value >> 24) & 0xFF);
        data[offset + 1] = (byte) ((value >> 16) & 0xFF);
        data[offset + 2] = (byte) ((value >> 8) & 0xFF);
        data[offset + 3] = (byte) (value & 0xFF);
    }

    private static void writeU64(byte[] data, int offset, long value) {
        for (int i = 0; i < 8; i++) {
            data[offset + i] = (byte) ((value >> (56 - i * 8)) & 0xFF);
        }
    }

    private static long readLe32(byte[] data, int offset) {
        return ((long) (data[offset] & 0xFF)) | ((data[offset + 1] & 0xFF) << 8)
                | ((data[offset + 2] & 0xFF) << 16) | ((data[offset + 3] & 0xFF) << 24);
    }

    private static void le32(ByteArrayOutputStream out, int value) {
        out.write(value & 0xFF);
        out.write((value >> 8) & 0xFF);
        out.write((value >> 16) & 0xFF);
        out.write((value >> 24) & 0xFF);
    }

    private static void be32(ByteArrayOutputStream out, int value) {
        out.write((value >> 24) & 0xFF);
        out.write((value >> 16) & 0xFF);
        out.write((value >> 8) & 0xFF);
        out.write(value & 0xFF);
    }
}
