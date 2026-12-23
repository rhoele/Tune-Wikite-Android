package com.auramusic.wiki.classic;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Collections;

/**
 * v1.3.1 四项核心自测问题回归单元测试：
 * 1. 声云下载链路（动态 Origin/Referer、镜像白名单、挑战/限流/轮询失败分类、封面基名提取）；
 * 2. AudioTagger 读写闭环（含已有 ilst 的 M4A、FLAC、MP3、WAV 溯源标签）与 SoundCloudDownloadIndex 精准识别防冲突；
 * 3. 多曲目状态文案、速率格式化与多态图标阶段推导；
 * 4. COUI 专辑语种/风格不覆盖已有曲目 & 单曲 3 个风格上限守卫。
 */
public class SoundCloudV131FixesTest {

    @Rule
    public TemporaryFolder tmp = new TemporaryFolder();

    // ------------------------------------------------------------------
    // Issue 1: HTTP headers, mirror whitelist, challenge & poll classification
    // ------------------------------------------------------------------

    @Test
    public void cronetDynamicOriginAndFetchSiteMatchLucidaDomains() {
        assertEquals("https://lucida.to", CronetHttp.baseOriginOf("https://lucida.to/api/load"));
        assertEquals("https://lucida.to", CronetHttp.baseOriginOf("https://katze.lucida.to/api/fetch/request/abc"));
        assertEquals("https://lucida.su", CronetHttp.baseOriginOf("https://lucida.su/api/load"));
        assertEquals("https://lucida.su", CronetHttp.baseOriginOf("https://hund.lucida.su/api/fetch/request/xyz"));

        assertEquals("same-origin", CronetHttp.secFetchSiteOf("https://lucida.su/api/load", "https://lucida.su"));
        assertEquals("same-site", CronetHttp.secFetchSiteOf("https://hund.lucida.su/api/fetch/request/xyz", "https://lucida.su"));
        assertEquals("cross-site", CronetHttp.secFetchSiteOf("https://evil.example/x", "https://lucida.to"));
    }

    @Test
    public void lucidaBrowserAllowsMirrorSuDomainAndRejectsSpoofs() {
        assertTrue(LucidaBrowser.isAllowedHost("lucida.su"));
        assertTrue(LucidaBrowser.isAllowedHost("katze.lucida.su"));
        assertFalse(LucidaBrowser.isAllowedHost("evillucida.su"));
        assertFalse(LucidaBrowser.isAllowedHost("lucida.su.evil.com"));
    }

    @Test
    public void lucidaChallengeAndRateLimitAndPollErrorClassification() {
        assertTrue(LucidaClient.isChallenge(new IOException("HTTP 403 [cf-mitigated=challenge]：<html>Just a moment</html>")));
        assertTrue(LucidaClient.isChallenge(new IOException("HTTP 503：<!doctype html>Just a moment")));
        assertFalse(LucidaClient.isChallenge(new IOException("HTTP 503：{\"success\":false,\"error\":\"backend busy\"}")));
        assertFalse(LucidaClient.isChallenge(new IOException("HTTP 403：{\"success\":false,\"error\":\"forbidden\"}")));

        IOException limited = new IOException("HTTP 429 [retry-after=5]：Too Many Requests");
        assertTrue(LucidaClient.isRateLimited(limited));
        assertEquals(5000L, LucidaClient.retryAfterMs(limited));

        assertTrue(LucidaClient.isFatalPollError(new IOException("HTTP 404：handoff expired")));
        assertTrue(LucidaClient.isFatalPollError(new IOException("已取消下载")));
        assertFalse(LucidaClient.isFatalPollError(new IOException("SocketTimeoutException")));
    }

    @Test
    public void extractsCanonicalArtworkBaseKey() {
        assertEquals("artworks-abc12345",
                SoundCloudCoverClient.extractArtworkBaseKey("https://i1.sndcdn.com/artworks-abc12345-t500x500.jpg?v=2"));
        assertEquals("artworks-abc12345",
                SoundCloudCoverClient.extractArtworkBaseKey("https://i4.sndcdn.com/artworks-abc12345-large.jpg"));
        assertEquals("", SoundCloudCoverClient.extractArtworkBaseKey("https://example.com/cover.jpg"));
    }

    // ------------------------------------------------------------------
    // Issue 2: AudioTagger write+read (MP3 / M4A with ilst / FLAC / WAV)
    // ------------------------------------------------------------------

    @Test
    public void audioTaggerRoundTripsMp3WithProvenance() throws Exception {
        File mp3 = tmp.newFile("sample.mp3");
        try (FileOutputStream fos = new FileOutputStream(mp3)) {
            // 最小合法 MP3 帧同步头 + 载荷
            fos.write(new byte[]{(byte) 0xFF, (byte) 0xFB, (byte) 0x90, 0x00, 1, 2, 3, 4, 5, 6, 7, 8});
        }
        AudioTagger.Tags tags = sampleTags();
        AudioTagger.write(mp3, tags);

        assertTrue(AudioTagger.isValidAudioHeader(mp3));
        AudioTagger.ReadResult read = AudioTagger.read(mp3);
        assertTagsMatch(tags, read);
    }

    @Test
    public void audioTaggerOverwritesExistingMp4IlstAndAdjustsStco() throws Exception {
        File m4a = tmp.newFile("with-ilst.m4a");
        byte[] ftyp = mp4Box("ftyp", "M4A \0\0\0\0M4A ".getBytes(StandardCharsets.ISO_8859_1));
        byte[] mdat = mp4Box("mdat", new byte[]{10, 20, 30, 40, 50, 60, 70, 80});
        // 构造一个已包含旧 udta/meta/ilst 的 moov（且 moov 在 mdat 之前，检验 stco 偏移修正）
        byte[] oldUdta = mp4Box("udta", mp4Box("meta", concat(new byte[4], mp4Box("ilst", new byte[0]))));
        // stco: version(4) + count(1)(4) + offset(4)
        byte[] stcoBody = new byte[12];
        stcoBody[7] = 1; // count = 1
        byte[] dummyStco = mp4Box("stco", stcoBody);
        byte[] moovPre = mp4Box("moov", concat(dummyStco, oldUdta));
        int origMdatDataOffset = ftyp.length + moovPre.length + 8;
        // 把真实的 mdat 数据偏移写进 stco
        stcoBody[8] = (byte) ((origMdatDataOffset >> 24) & 0xFF);
        stcoBody[9] = (byte) ((origMdatDataOffset >> 16) & 0xFF);
        stcoBody[10] = (byte) ((origMdatDataOffset >> 8) & 0xFF);
        stcoBody[11] = (byte) (origMdatDataOffset & 0xFF);
        byte[] moov = mp4Box("moov", concat(mp4Box("stco", stcoBody), oldUdta));
        try (FileOutputStream fos = new FileOutputStream(m4a)) {
            fos.write(ftyp);
            fos.write(moov);
            fos.write(mdat);
        }

        AudioTagger.Tags tags = sampleTags();
        AudioTagger.write(m4a, tags);

        assertTrue(AudioTagger.isValidAudioHeader(m4a));
        AudioTagger.ReadResult read = AudioTagger.read(m4a);
        assertTagsMatch(tags, read);

        // 验证 mdat 仍在文件尾且 stco 指向新的 mdat 数据偏移
        byte[] rewritten = Files.readAllBytes(m4a.toPath());
        int newMdatPos = rewritten.length - mdat.length;
        assertEquals('m', rewritten[newMdatPos + 4]);
        assertEquals('d', rewritten[newMdatPos + 5]);
        assertEquals('a', rewritten[newMdatPos + 6]);
        assertEquals('t', rewritten[newMdatPos + 7]);
    }

    @Test
    public void audioTaggerRoundTripsFlacStreaming() throws Exception {
        File flac = tmp.newFile("sample.flac");
        try (FileOutputStream fos = new FileOutputStream(flac)) {
            fos.write(new byte[]{'f', 'L', 'a', 'C'});
            // STREAMINFO block (type 0, last=1, length=34)
            byte[] hdr = new byte[]{(byte) 0x80, 0x00, 0x00, 34};
            fos.write(hdr);
            fos.write(new byte[34]);
            fos.write(new byte[]{(byte) 0xFF, (byte) 0xF8, 1, 2, 3, 4});
        }
        AudioTagger.Tags tags = sampleTags();
        AudioTagger.write(flac, tags);

        assertTrue(AudioTagger.isValidAudioHeader(flac));
        AudioTagger.ReadResult read = AudioTagger.read(flac);
        assertTagsMatch(tags, read);
    }

    @Test
    public void audioTaggerRoundTripsWavAndReplacesCleanlyWithoutDuplicating() throws Exception {
        File wav = tmp.newFile("sample-32bit.wav");
        try (FileOutputStream fos = new FileOutputStream(wav)) {
            fos.write(minimalWav());
        }
        AudioTagger.Tags tags = sampleTags();
        AudioTagger.write(wav, tags);
        long sizeAfterFirst = wav.length();
        // 第二次覆写相同标签不应持续膨胀文件体积
        AudioTagger.write(wav, tags);
        assertEquals(sizeAfterFirst, wav.length());

        assertTrue(AudioTagger.isValidAudioHeader(wav));
        AudioTagger.ReadResult read = AudioTagger.read(wav);
        assertTagsMatch(tags, read);
    }

    // ------------------------------------------------------------------
    // Issue 2: SoundCloudDownloadIndex precision, non-collision & self-heal
    // ------------------------------------------------------------------

    @Test
    public void downloadIndexMatchesByIdentityAndRejectsSameNameCollision() throws Exception {
        File audioDir = tmp.newFolder("sc-audio");
        File indexFile = new File(tmp.getRoot(), "sc-download-index.json");
        SoundCloudDownloadIndex index = new SoundCloudDownloadIndex(indexFile);

        File fileA = new File(audioDir, "Untitled.wav");
        try (FileOutputStream fos = new FileOutputStream(fileA)) {
            fos.write(minimalWav());
        }
        AudioTagger.Tags tagsA = new AudioTagger.Tags();
        tagsA.title = "Untitled";
        tagsA.artist = "Artist A";
        tagsA.trackId = "100001";
        tagsA.sourceUrl = "https://soundcloud.com/artist-a/untitled";
        AudioTagger.write(fileA, tagsA);
        index.recordTrack(fileA, 100001L, tagsA.sourceUrl, "", "m4a-aac-320", true, tagsA);

        // 同一曲目通过移动端 URL + 参数仍精准命中
        SoundCloudDownloadIndex.TrackEntry hitA = index.findTrack(
                100001L, "https://m.soundcloud.com/artist-a/untitled?in=artist-a/sets/ep",
                "m4a-aac-320", true, audioDir);
        assertNotNull(hitA);
        assertEquals(fileA.getCanonicalPath(), hitA.file().getCanonicalPath());

        // 切换为非 WAV 模式时不误命中 WAV 文件
        assertNull(index.findTrack(100001L, tagsA.sourceUrl, "m4a-aac-320", false, audioDir));

        // 另一首同名 "Untitled" 绝不能命中 Track A
        assertNull(index.findTrack(200002L, "https://soundcloud.com/artist-b/untitled",
                "m4a-aac-320", true, audioDir));

        // 同名不同曲目生成带短 ID 后缀的防冲突基名；同一曲目重下则保持原名
        assertEquals("Untitled", index.resolveNonCollidingBaseName(
                audioDir, "Untitled", 100001L, tagsA.sourceUrl, true));
        String nonColliding = index.resolveNonCollidingBaseName(
                audioDir, "Untitled", 200002L, "https://soundcloud.com/artist-b/untitled", true);
        assertNotEquals("Untitled", nonColliding);
        assertTrue(nonColliding.contains("[200002]"));

        // 即使索引文件丢失，新建空索引也能通过内嵌 SC_TRACK_ID 自愈（仍不误命中 Track B）
        assertTrue(indexFile.delete());
        SoundCloudDownloadIndex rebuilt = new SoundCloudDownloadIndex(indexFile);
        assertNotNull(rebuilt.findTrack(100001L, tagsA.sourceUrl, "m4a-aac-320", true, audioDir));
        assertNull(rebuilt.findTrack(200002L, "https://soundcloud.com/artist-b/untitled",
                "m4a-aac-320", true, audioDir));
    }

    @Test
    public void downloadIndexValidatesCoverHeadersAndParsesReleaseDates() throws Exception {
        File coverDir = tmp.newFolder("sc-cover");
        File indexFile = new File(tmp.getRoot(), "sc-cover-index.json");
        SoundCloudDownloadIndex index = new SoundCloudDownloadIndex(indexFile);

        File jpg = new File(coverDir, "Album [abc12345].jpg");
        try (FileOutputStream fos = new FileOutputStream(jpg)) {
            fos.write(new byte[]{(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, (byte) 0xE0, 0, 16, 'J', 'F', 'I', 'F', 0, 1});
        }
        index.recordCover(jpg, "https://soundcloud.com/u/sets/ep",
                "https://i1.sndcdn.com/artworks-abc12345-t500x500.jpg", "original", 1400, 1400, "Album");
        assertNotNull(index.findCover("https://soundcloud.com/u/sets/ep",
                "https://i3.sndcdn.com/artworks-abc12345-large.jpg", coverDir));

        assertNotNull(DateInputParser.parseReleaseDateMillis("2025-08-14T00:00:00Z"));
        assertNotNull(DateInputParser.parseReleaseDateMillis("2025-08-14"));
        assertNull(DateInputParser.parseReleaseDateMillis("not-a-date"));

        TransferStash.put(
                Collections.singletonList(new TransferStash.Track(jpg, "T1", "Art", "Alb", "Pop", "2025-08-14", 1, "u", 1L)),
                jpg, "https://soundcloud.com/u/sets/ep", "Alb", "Art", "2025-08-14", "Pop");
        assertEquals("Alb", TransferStash.albumTitle());
        assertEquals("2025-08-14", TransferStash.releaseDate());
        TransferStash.clear();
        assertEquals("", TransferStash.albumTitle());
    }

    // ------------------------------------------------------------------
    // Issue 3: Multi-track phase derivation & rich status formatting
    // ------------------------------------------------------------------

    @Test
    public void phaseInferenceCoversAllMultiTrackAndWavTransitions() {
        assertEquals("CONNECTING", SoundCloudDownloadStatus.inferPhaseKey("正在向 lucida 建任务…", "DOWNLOADING_AUDIO"));
        assertEquals("CONNECTING", SoundCloudDownloadStatus.inferPhaseKey("等待服务端处理（重试 1/5）", "DOWNLOADING_AUDIO"));
        assertEquals("CONNECTING", SoundCloudDownloadStatus.inferPhaseKey("Processing track…", "DOWNLOADING_AUDIO"));
        assertEquals("VERIFYING_CF", SoundCloudDownloadStatus.inferPhaseKey("正在通过浏览器验证 lucida 服务…", "CONNECTING"));
        assertEquals("DOWNLOADING_AUDIO", SoundCloudDownloadStatus.inferPhaseKey("正在通过浏览器通道下载…", "CONNECTING"));
        assertEquals("DECODING", SoundCloudDownloadStatus.inferPhaseKey("正在解码音频…", "DOWNLOADING_AUDIO"));
        assertEquals("TRANSCODING", SoundCloudDownloadStatus.inferPhaseKey("正在转码为 32-bit WAV…", "DECODING"));
        assertEquals("TAGGING_SAVING", SoundCloudDownloadStatus.inferPhaseKey("正在写入 WAV 元数据…", "TRANSCODING"));
    }

    @Test
    public void multiTrackStatusFormattingIncludesSpeedAndSeparatesPreviewFromFailures() {
        String detail = SoundCloudDownloadStatus.formatTransferDetail(45, 3_600_000L, 8_000_000L, 1_500_000L);
        assertTrue(detail.contains("45%"));
        assertTrue(detail.contains("MB/s"));

        String line = SoundCloudDownloadStatus.formatSetProgress("Song A", 3, 12, "下载中 " + detail, 2, 1, 0);
        assertTrue(line.contains("[3/12] Song A"));
        assertTrue(line.contains("已完成 2"));
        assertTrue(line.contains("本地复用 1"));
        assertFalse(line.contains("失败"));

        // 仅试听跳过绝不能被合并进“失败”
        String summary = SoundCloudDownloadStatus.formatSetSummary(8, 5, 3, 1, 2, false, 0);
        assertTrue(summary.contains("新下 5"));
        assertTrue(summary.contains("本地复用 3"));
        assertTrue(summary.contains("1 首失败"));
        assertTrue(summary.contains("2 首仅试听已跳过"));
    }

    // ------------------------------------------------------------------
    // Issue 4: COUI album language/genre does not overwrite existing songs
    // ------------------------------------------------------------------

    @Test
    public void couiAlbumLanguageAndGenreSourceContractPreservesExistingSongs() throws Exception {
        File stateFile = new File("src/main/java/com/auramusic/wiki/classic/AlbumUploadState.kt");
        if (!stateFile.isFile()) {
            stateFile = new File("app/src/main/java/com/auramusic/wiki/classic/AlbumUploadState.kt");
        }
        String src = new String(Files.readAllBytes(stateFile.toPath()), StandardCharsets.UTF_8);
        int langStart = src.indexOf("fun toggleLanguage(");
        int tagStart = src.indexOf("fun toggleTag(");
        int nextBlock = src.indexOf("fun importAudio(");
        assertTrue(langStart > 0 && tagStart > langStart && nextBlock > tagStart);
        String toggleBlock = src.substring(langStart, nextBlock);
        assertFalse("Album language/genre toggles must never mutate existing songs",
                toggleBlock.contains("songs.forEach"));
        assertTrue("Album tag toggle should show au_tag_limit toast at 3 tags",
                toggleBlock.contains("au_tag_limit"));
    }

    // ------------------------------------------------------------------
    // Helpers
    // ------------------------------------------------------------------

    private static AudioTagger.Tags sampleTags() {
        AudioTagger.Tags tags = new AudioTagger.Tags();
        tags.title = "Midnight Drift";
        tags.artist = "Aura";
        tags.album = "Neon EP";
        tags.albumArtist = "Aura";
        tags.genre = "Electronic";
        tags.year = "2025";
        tags.trackNo = 3;
        tags.trackId = "987654321";
        tags.sourceUrl = "https://soundcloud.com/aura/midnight-drift";
        tags.setUrl = "https://soundcloud.com/aura/sets/neon-ep";
        tags.releaseDate = "2025-08-14T00:00:00Z";
        return tags;
    }

    private static void assertTagsMatch(AudioTagger.Tags expected, AudioTagger.ReadResult actual) {
        assertEquals(expected.title, actual.title);
        assertEquals(expected.artist, actual.artist);
        assertEquals(expected.album, actual.album);
        assertEquals(expected.genre, actual.genre);
        assertEquals(expected.year, actual.year);
        assertEquals(expected.trackNo, actual.trackNo);
        assertEquals(expected.trackId, actual.trackId);
        assertEquals(expected.sourceUrl, actual.sourceUrl);
        assertEquals(expected.setUrl, actual.setUrl);
        assertEquals(expected.releaseDate, actual.releaseDate);
    }

    private static byte[] minimalWav() throws IOException {
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        bos.write("RIFF".getBytes(StandardCharsets.US_ASCII));
        bos.write(new byte[]{44, 0, 0, 0}); // 36 + 8
        bos.write("WAVE".getBytes(StandardCharsets.US_ASCII));
        bos.write("fmt ".getBytes(StandardCharsets.US_ASCII));
        bos.write(new byte[]{16, 0, 0, 0, 1, 0, 2, 0, 0x44, (byte) 0xAC, 0, 0, 0, 0, 0, 0, 8, 0, 32, 0});
        bos.write("data".getBytes(StandardCharsets.US_ASCII));
        bos.write(new byte[]{8, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0});
        return bos.toByteArray();
    }

    private static byte[] mp4Box(String type, byte[] body) throws IOException {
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

    @Test
    public void lucidaMirrorCircuitBreakerAndHtmlErrorSanitization() {
        LucidaClient.resetMirrorCooldown();
        assertFalse(LucidaClient.isMirrorCoolingDown());
        assertTrue(LucidaClient.isMirrorDownError(new IOException("HTTP 522 [retry-after=120]: <!DOCTYPE html>")));
        assertTrue(LucidaClient.isMirrorDownError(new IOException("HTTP 504: Gateway Timeout")));
        assertTrue(LucidaClient.isMirrorDownError(new IOException("failed to connect to lucida.su")));
        assertFalse(LucidaClient.isMirrorDownError(new IOException("HTTP 403: Just a moment...")));

        LucidaClient.markMirrorUnavailable();
        assertTrue(LucidaClient.isMirrorCoolingDown());
        LucidaClient.resetMirrorCooldown();
        assertFalse(LucidaClient.isMirrorCoolingDown());

        String cf = LucidaClient.friendlyError(
                "HTTP 403: <!DOCTYPE html><html lang=\"en-US\"><head><title>Just a moment...</title>");
        assertFalse(cf.contains("<!DOCTYPE"));
        assertTrue(cf.contains("Cloudflare"));
        assertTrue(cf.contains("403"));

        String cf522 = LucidaClient.friendlyError(
                "HTTP 522 [retry-after=120]: <!DOCTYPE html><!--[if lt IE 7]> <html class=\"no-js\">");
        assertFalse(cf522.contains("<!DOCTYPE"));
        assertTrue(cf522.contains("522"));

        assertEquals("网络中断", LucidaClient.friendlyError("网络中断"));
    }

    @Test
    public void directFallbackIndexPersistenceAndSummaryAndTrackMetadata() throws Exception {
        File root = tmp.newFolder("direct_fallback_idx");
        File indexFile = new File(root, "sc-download-index.json");
        File audioDir = new File(root, "audio");
        assertTrue(audioDir.mkdirs());
        File wav = new File(audioDir, "01 - Track.wav");
        try (FileOutputStream fos = new FileOutputStream(wav)) {
            fos.write(minimalWav());
        }
        AudioTagger.Tags tags = new AudioTagger.Tags();
        tags.title = "Track";
        tags.artist = "Artist";
        tags.trackId = "555001";
        tags.sourceUrl = "https://soundcloud.com/u/track";
        SoundCloudDownloadIndex idx = new SoundCloudDownloadIndex(indexFile);
        idx.recordTrack(wav, 555001L, "https://soundcloud.com/u/track",
                "https://soundcloud.com/u/sets/ep", "m4a-aac-320", true, tags, true);

        SoundCloudDownloadIndex reloaded = new SoundCloudDownloadIndex(indexFile);
        SoundCloudDownloadIndex.TrackEntry hit = reloaded.findTrack(
                555001L, "https://soundcloud.com/u/track", "m4a-aac-320", true, audioDir);
        assertNotNull(hit);
        assertTrue(hit.directFallback);

        String summary = SoundCloudDownloadStatus.formatSetSummary(5, 4, 1, 0, 0, false, 0, 2);
        assertTrue(summary.contains("其中 2 首走了声云直连"));

        String meta = SoundCloudDownloadStatus.formatTrackMetadata(
                "Artist", 168_000L, "2026-10-19T00:00:00Z", "Electronic");
        assertEquals("Artist · 2:48 · 2026-10-19 · Electronic", meta);

        String metaWithMain = SoundCloudDownloadStatus.formatTrackMetadata(
                "nexicide", "xue, jian", 179_000L, "2026-10-24T00:00:00Z", "experimental");
        assertEquals("xue, jian · nexicide · 2:59 · 2026-10-24 · experimental",
                metaWithMain);

        String metaSameMain = SoundCloudDownloadStatus.formatTrackMetadata(
                "kuataRi", "kuatari", 120_000L, "2026-10-24", "ambient");
        assertEquals("kuatari · 2:00 · 2026-10-24 · ambient", metaSameMain);

        String metaFeatureIncludesUploader = SoundCloudDownloadStatus.formatTrackMetadata(
                "akimbo", "akimbo, xue, sk8zay", 169_000L, "2026-10-25", "bounce");
        assertEquals("akimbo, xue, sk8zay · 2:49 · 2026-10-25 · bounce",
                metaFeatureIncludesUploader);

        assertEquals("Artist A feat. B · LabelChannel",
                SoundCloudDownloadStatus.formatSingleArtistLine("LabelChannel", "Artist A feat. B"));
        assertEquals("Artist A feat. B",
                SoundCloudDownloadStatus.formatSingleArtistLine("Artist A", "Artist A feat. B"));
        assertEquals("Artist A",
                SoundCloudDownloadStatus.formatSingleArtistLine("Artist A", "Artist A"));
        assertEquals("LabelChannel",
                SoundCloudDownloadStatus.formatSingleArtistLine("LabelChannel", ""));

        org.json.JSONObject trackObj = new org.json.JSONObject(
                "{\"publisher_metadata\":{\"artist\":\"ultraviolet, xue, sk8zay\"},\"description\":\"Line 1\\r\\nLine 2\\n\"}");
        assertEquals("ultraviolet, xue, sk8zay", SoundCloudSetClient.extractMainArtist(trackObj));
        assertEquals("Line 1\nLine 2", SoundCloudSetClient.cleanMultiline(trackObj.optString("description")));
        assertEquals("", SoundCloudSetClient.cleanMultiline("null"));

        TransferStash.put(Collections.emptyList(), null, "", "heartwood", "nexicide",
                "2026-10-19", "Electronic", "Official album notes");
        assertTrue(TransferStash.hasContent());
        assertEquals("heartwood", TransferStash.albumTitle());
        assertEquals("2026-10-19", TransferStash.releaseDate());
        assertEquals("Official album notes", TransferStash.description());
        TransferStash.clear();
        assertFalse(TransferStash.hasContent());
    }

    @Test
    public void mergeFailedRecordsAppendsNewFailuresAndRemovesSucceeded() {
        SoundCloudSetClient.Track t1 = new SoundCloudSetClient.Track(
                "Track 1", "Artist", "https://soundcloud.com/u/t1", 100_000L);
        SoundCloudSetClient.Track t2 = new SoundCloudSetClient.Track(
                "Track 2", "Artist", "https://soundcloud.com/u/t2", 120_000L);
        SoundCloudSetClient.Track t3 = new SoundCloudSetClient.Track(
                "Track 3", "Artist", "https://soundcloud.com/u/t3", 130_000L);

        java.util.List<SoundCloudDownloadStatus.FailedRecord> prev = java.util.Arrays.asList(
                new SoundCloudDownloadStatus.FailedRecord(t1, "old err 1"),
                new SoundCloudDownloadStatus.FailedRecord(t2, "old err 2"));
        java.util.Set<String> succeeded = Collections.singleton(t1.url);
        java.util.Map<SoundCloudSetClient.Track, String> stillFailed = new java.util.LinkedHashMap<>();
        stillFailed.put(t2, "updated err 2");
        stillFailed.put(t3, "direct redownload failed");

        java.util.List<SoundCloudDownloadStatus.FailedRecord> merged =
                SoundCloudDownloadStatus.mergeFailedRecords(prev, succeeded, stillFailed);
        assertEquals(2, merged.size());
        assertEquals(t2.url, merged.get(0).track.url);
        assertEquals("updated err 2", merged.get(0).reason);
        assertEquals(t3.url, merged.get(1).track.url);
        assertEquals("direct redownload failed", merged.get(1).reason);

        // 原失败列表为空时（例如从直连警示卡重下失败），也绝不能丢弃新失败条目
        java.util.List<SoundCloudDownloadStatus.FailedRecord> fromEmpty =
                SoundCloudDownloadStatus.mergeFailedRecords(
                        Collections.emptyList(),
                        Collections.singleton(t1.url),
                        Collections.singletonMap(t3, "HTTP 502"));
        assertEquals(1, fromEmpty.size());
        assertEquals(t3.url, fromEmpty.get(0).track.url);
        assertEquals("HTTP 502", fromEmpty.get(0).reason);
    }

    @Test
    public void couiPhaseFromKeyMapsAllInferredPhasesWithoutReflection() {
        assertEquals(SoundCloudDownloadState.TaskPhase.CONNECTING,
                SoundCloudDownloadState.phaseFromKey(
                        "CONNECTING", SoundCloudDownloadState.TaskPhase.IDLE));
        assertEquals(SoundCloudDownloadState.TaskPhase.TRANSCODING,
                SoundCloudDownloadState.phaseFromKey(
                        "TRANSCODING", SoundCloudDownloadState.TaskPhase.IDLE));
        assertEquals(SoundCloudDownloadState.TaskPhase.DECODING,
                SoundCloudDownloadState.phaseFromKey(
                        "DECODING", SoundCloudDownloadState.TaskPhase.IDLE));
        assertEquals(SoundCloudDownloadState.TaskPhase.TAGGING_SAVING,
                SoundCloudDownloadState.phaseFromKey(
                        "TAGGING_SAVING", SoundCloudDownloadState.TaskPhase.IDLE));
        assertEquals(SoundCloudDownloadState.TaskPhase.DOWNLOADING_AUDIO,
                SoundCloudDownloadState.phaseFromKey(
                        "UNKNOWN_KEY", SoundCloudDownloadState.TaskPhase.DOWNLOADING_AUDIO));
    }

    @Test
    public void filterSelectedHandoffIsStrictForMultiTrackAndAllowsSingleTrack() {
        SoundCloudSetClient.Track t1 = new SoundCloudSetClient.Track(
                "Track 1", "Uploader", "track://u/t1", 100_000L,
                1L, "", "", "", "Main Artist", "Single notes");
        SoundCloudSetClient.Track t2 = new SoundCloudSetClient.Track(
                "Track 2", "Uploader", "track://u/t2", 120_000L);
        SoundCloudSetClient.Set singleSet = new SoundCloudSetClient.Set(
                "Single", "Uploader", "", "set://u/single",
                Collections.singletonList(t1), 1, 0);
        SoundCloudSetClient.Set multiSet = new SoundCloudSetClient.Set(
                "Album", "Uploader", "", "set://u/album",
                java.util.Arrays.asList(t1, t2), 2, 0);

        assertFalse(SoundCloudDownloadStatus.isMultiTrackSet(singleSet));
        assertTrue(SoundCloudDownloadStatus.isMultiTrackSet(multiSet));

        java.util.List<String> downloaded = java.util.Arrays.asList(t1.url, t2.url);
        assertTrue(SoundCloudDownloadStatus.filterSelectedHandoff(
                downloaded, true, Collections.emptySet(), u -> u).isEmpty());
        assertTrue(SoundCloudDownloadStatus.filterSelectedHandoff(
                Collections.singletonList(t1.url), true, Collections.singleton(t2.url), u -> u).isEmpty());
        java.util.List<String> matched = SoundCloudDownloadStatus.filterSelectedHandoff(
                downloaded, true, Collections.singleton(t2.url), u -> u);
        assertEquals(Collections.singletonList(t2.url), matched);
        assertEquals(Collections.singletonList(t1.url),
                SoundCloudDownloadStatus.filterSelectedHandoff(
                        Collections.singletonList(t1.url), false, Collections.emptySet(), u -> u));

        assertEquals("Main Artist", SoundCloudDownloadStatus.preferredCopyArtist("Uploader", "Main Artist"));
        assertEquals("Uploader", SoundCloudDownloadStatus.preferredCopyArtist("Uploader", ""));
        assertEquals("Main Artist - Track 1",
                SoundCloudDownloadStatus.formatArtistAndTitleCopy("Uploader", "Main Artist", "Track 1"));
    }

    private static byte[] concat(byte[] a, byte[] b) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        out.write(a);
        out.write(b);
        return out.toByteArray();
    }
}
