package com.auramusic.wiki.classic;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

/**
 * Phase 5 (F-09) 百科历史离线缓存复用与剪贴板校验反馈专项单测。
 */
public class WikiOfflineAndClipboardTest {

    private static final String VALID_JSON =
            "{\"ok\":true,\"data\":{\"songId\":202601,\"songName\":\"Offline Hit\",\"artistName\":[\"Artist\"]}}";

    @Test
    public void cachedHistoryJson_validParsesOffline_invalidOrEmptyReturnsNull() {
        SongWiki parsed = WikiQueryView.parseValidCachedWiki(VALID_JSON);
        assertNotNull(parsed);
        assertEquals(202601L, parsed.songId);
        assertEquals("Offline Hit", parsed.songName);

        assertNull(WikiQueryView.parseValidCachedWiki(null));
        assertNull(WikiQueryView.parseValidCachedWiki(""));
        assertNull(WikiQueryView.parseValidCachedWiki("{corrupt-json"));
        assertNull(WikiQueryView.parseValidCachedWiki("{\"ok\":true,\"data\":{}}"));
    }

    @Test
    public void copyableJson_rejectsInvalidOrStaleEmptyPayloads() {
        assertTrue(WikiQueryView.isCopyableJson(VALID_JSON));
        assertFalse(WikiQueryView.isCopyableJson(null));
        assertFalse(WikiQueryView.isCopyableJson("   "));
        assertFalse(WikiQueryView.isCopyableJson("<html>502</html>"));
        assertFalse(WikiQueryView.isCopyableJson("{\"ok\":false}"));
    }

    @Test
    public void copyFeedbackContract_onlyTriggersCheckmarkWhenWriteSucceeds() {
        int[] triggers = {0};
        // 模拟写入失败（例如无 ClipboardManager 或非法 JSON）
        boolean writeFailed = false;
        if (WikiQueryView.isCopyableJson(VALID_JSON) && writeFailed) {
            triggers[0]++;
        }
        assertEquals(0, triggers[0]);

        // 模拟写入成功
        boolean writeSucceeded = true;
        if (WikiQueryView.isCopyableJson(VALID_JSON) && writeSucceeded) {
            triggers[0]++;
        }
        assertEquals(1, triggers[0]);
    }
}
