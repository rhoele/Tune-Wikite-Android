package com.auramusic.wiki.classic;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.File;

/**
 * v1.3.0 反作弊校验、评论限流与原子导入文件命名的纯逻辑单测。
 */
public class NetEaseAntiCheatTest {

    @Rule
    public TemporaryFolder tmp = new TemporaryFolder();

    @Test
    public void parsesValidYidunJsonpToken() {
        String raw = "null([200,1795595396576,\"u+gBOHMKOLVBFFRUVVbZHEZT8044cr0R\"])";
        assertEquals("u+gBOHMKOLVBFFRUVVbZHEZT8044cr0R", NetEaseGuard.parseToken(raw));

        String spaced = "cb( [ 200 , 1795595396576 , \"abc123XYZ\" ] )";
        assertEquals("abc123XYZ", NetEaseGuard.parseToken(spaced));
    }

    @Test
    public void rejectsNon200OrMalformedYidunToken() {
        assertEquals("", NetEaseGuard.parseToken(null));
        assertEquals("", NetEaseGuard.parseToken(""));
        assertEquals("", NetEaseGuard.parseToken("null([403,1795595396576,\"blocked\"])"));
        assertEquals("", NetEaseGuard.parseToken("<html>502 Bad Gateway</html>"));
    }

    @Test
    public void fillsMissingIdentityCookiesWithoutOverwritingExisting() {
        String raw = "MUSIC_U=abc123; _ntes_nuid=existing_nuid; WNMCID=existing_wnm";
        String out = NetEaseIdentity.fillMissing(
                raw, "gen_nuid", "gen_nnid", "gen_wnm", "gen_nmt", "dev_01");

        assertEquals("abc123", NetEaseIdentity.value(out, "MUSIC_U"));
        assertEquals("existing_nuid", NetEaseIdentity.value(out, "_ntes_nuid"));
        assertEquals("existing_wnm", NetEaseIdentity.value(out, "WNMCID"));
        assertEquals("gen_nnid", NetEaseIdentity.value(out, "_ntes_nnid"));
        assertEquals("gen_nmt", NetEaseIdentity.value(out, "NMTID"));
        assertEquals("1.0.0", NetEaseIdentity.value(out, "WEVNSM"));
        assertEquals("true", NetEaseIdentity.value(out, "__remember_me"));
        assertEquals("1", NetEaseIdentity.value(out, "ntes_kaola_ad"));
        assertEquals("dev_01", NetEaseIdentity.value(out, "deviceId"));
    }

    @Test
    public void leavesEmptyCookieUntouched() {
        assertEquals("", NetEaseIdentity.fillMissing("", "a", "b", "c", "d", "e"));
    }

    @Test
    public void evaluatesCommentRateLimiterBoundaries() {
        long now = 10_000_000L;

        // 空闲态：允许发送
        CommentRateLimiter.Status idle = CommentRateLimiter.evaluate(now, 0L, 0L, 0);
        assertFalse(idle.blocked());
        assertFalse(idle.hourly);

        // 最小间隔拦截
        CommentRateLimiter.Status gap = CommentRateLimiter.evaluate(now, now + 12_000L, now - 3_000L, 1);
        assertTrue(gap.blocked());
        assertFalse(gap.hourly);
        assertEquals(12_000L, gap.remainingMs);

        // 小时上限达到 12 条且剩余窗口更长：优先提示小时上限
        CommentRateLimiter.Status hourly = CommentRateLimiter.evaluate(
                now, now + 15_000L, now - 10 * 60_000L, 12);
        assertTrue(hourly.blocked());
        assertTrue(hourly.hourly);
        assertEquals(50 * 60_000L, hourly.remainingMs);

        // 窗口已超过 1 小时：不再触发小时上限
        CommentRateLimiter.Status expired = CommentRateLimiter.evaluate(
                now, now - 1_000L, now - 61 * 60_000L, 12);
        assertFalse(expired.blocked());
    }

    @Test
    public void createsAtomicUniqueFilesWithoutCollision() throws Exception {
        File dir = tmp.newFolder("import-cache");
        File f1 = AlbumUploadView.createUniqueFile(dir, "track.flac");
        File f2 = AlbumUploadView.createUniqueFile(dir, "track.flac");
        File f3 = AlbumUploadView.createUniqueFile(dir, "track.flac");

        assertNotNull(f1);
        assertNotNull(f2);
        assertNotNull(f3);
        assertEquals("track.flac", f1.getName());
        assertEquals("track (2).flac", f2.getName());
        assertEquals("track (3).flac", f3.getName());
        assertTrue(f1.exists() && f2.exists() && f3.exists());
    }

    @Test
    public void eapiCookieHeaderPreservesDeviceFingerprintsAndGuardToken() {
        String decorated = NetEaseIdentity.fillMissing(
                "MUSIC_U=u123; __csrf=c456",
                "nuid_1", "nnid_2", "wnm_3", "nmt_4", "dev_01");
        String header = NetEaseEapi.cookieHeader("dev_01", decorated, "guard_tok");
        assertTrue(header.contains("MUSIC_U=u123"));
        assertTrue(header.contains("__csrf=c456"));
        assertTrue(header.contains("_ntes_nuid=nuid_1"));
        assertTrue(header.contains("_ntes_nnid=nnid_2"));
        assertTrue(header.contains("WNMCID=wnm_3"));
        assertTrue(header.contains("NMTID=nmt_4"));
        assertTrue(header.contains("checkToken=guard_tok"));
        assertEquals(140, MusicApiClient.MAX_COMMENT_LENGTH);
        NetEaseGuard.invalidate();
    }

    @Test
    public void watchmanHelpersClassifyTokenAndMergeCookiesSafely() {
        assertFalse(NetEaseWatchman.isFullWatchmanToken(""));
        assertFalse(NetEaseWatchman.isFullWatchmanToken("leP+8LsNVYBEVRBEURfdGC4FN1IBlzZU"));
        StringBuilder full = new StringBuilder();
        for (int i = 0; i < 170; i++) {
            full.append('A');
        }
        assertTrue(NetEaseWatchman.isFullWatchmanToken(full.toString()));

        String wm = NetEaseWatchman.extractWatchmanCookies(
                "OTHER=1; WM_TID=tid_abc; WM_NI=ni_def; MUSIC_U=secret; WM_NIKE=nike_ghi");
        assertEquals("WM_TID=tid_abc; WM_NI=ni_def; WM_NIKE=nike_ghi", wm);

        String merged = NetEaseWatchman.mergeCookieHeader(
                "MUSIC_U=u1; WM_TID=existing_tid", wm);
        assertEquals("existing_tid", NetEaseIdentity.value(merged, "WM_TID"));
        assertEquals("ni_def", NetEaseIdentity.value(merged, "WM_NI"));
        assertEquals("nike_ghi", NetEaseIdentity.value(merged, "WM_NIKE"));

        assertEquals("MUSIC_U=u1", NetEaseWeApi.webCookieHeader("MUSIC_U=u1"));
        assertEquals("os=pc; MUSIC_U=u1", NetEaseWeApi.webCookieHeader("os=pc; MUSIC_U=u1"));
    }
}
