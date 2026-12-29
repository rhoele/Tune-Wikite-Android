package com.auramusic.wiki.classic;

import org.junit.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

/**
 * Phase 2 (F-02) COUI 歌曲百科冷启动恢复、Activity 重建保活与离线缓存优先级专项单测。
 */
public class WikiQueryRestorationTest {

    private static final String SAMPLE_WIKI_JSON =
            "{\"ok\":true,\"data\":{\"songId\":123456,\"songName\":\"Test Track\","
                    + "\"artistName\":[\"Test Artist\"],\"wiki\":{\"language\":\"英语\",\"bpm\":\"128\"}}}";

    private static final String SECOND_WIKI_JSON =
            "{\"ok\":true,\"data\":{\"songId\":654321,\"songName\":\"Second Song\","
                    + "\"artistName\":[\"Artist B\"],\"wiki\":{\"language\":\"国语\"}}}";

    private static final class InMemoryHistoryBackend implements WikiQueryStateHolder.HistoryBackend {
        List<QueryHistory.Entry> entries = new ArrayList<>();
        boolean activeCleared = false;

        @Override
        public List<QueryHistory.Entry> load() {
            return new ArrayList<>(entries);
        }

        @Override
        public QueryHistory.Entry last() {
            return entries.isEmpty() ? null : entries.get(0);
        }

        @Override
        public void push(QueryHistory.Entry entry) {
            entries = QueryHistory.push(entries, entry);
            activeCleared = false;
        }

        @Override
        public boolean isActiveCleared() {
            return activeCleared;
        }

        @Override
        public void setActiveCleared(boolean cleared) {
            activeCleared = cleared;
        }
    }

    @Test
    public void coldStart_restoresLastCachedOfflineWithoutNetworkCall() {
        InMemoryHistoryBackend backend = new InMemoryHistoryBackend();
        backend.push(new QueryHistory.Entry("123456", 123456L, SAMPLE_WIKI_JSON, 0));

        int[] networkCalls = {0};
        WikiQueryStateHolder holder = new WikiQueryStateHolder(backend);
        boolean restored = holder.restoreLastQueryWithFallback(input -> networkCalls[0]++);

        assertTrue(restored);
        assertEquals(0, networkCalls[0]);
        assertNotNull(holder.getWiki());
        assertEquals(123456L, holder.getSongId());
        assertEquals("123456", holder.getQuery());
        assertNull(holder.getErrorText());

        // 模拟 Compose 重组或切 Tab 返回：绝不重复触发恢复或网络请求
        assertFalse(holder.restoreLastQueryWithFallback(input -> networkCalls[0]++));
        assertEquals(0, networkCalls[0]);
    }

    @Test
    public void userReset_marksCleared_preventsAutoRestoreOnNextColdStart_butKeepsHistory() {
        InMemoryHistoryBackend backend = new InMemoryHistoryBackend();
        backend.push(new QueryHistory.Entry("123456", 123456L, SAMPLE_WIKI_JSON, 0));

        WikiQueryStateHolder first = new WikiQueryStateHolder(backend);
        assertTrue(first.restoreLastQueryWithFallback(input -> {}));
        assertNotNull(first.getWiki());

        // 用户主动点击「查询其他歌曲」清空
        first.setQuery("");
        first.reset();
        assertNull(first.getWiki());
        assertTrue(backend.isActiveCleared());
        assertEquals(1, backend.load().size());

        // 下次冷启动或切换 UI 后不再强行恢复已清空的旧歌曲
        int[] networkCalls = {0};
        WikiQueryStateHolder second = new WikiQueryStateHolder(backend);
        assertFalse(second.restoreLastQueryWithFallback(input -> networkCalls[0]++));
        assertEquals(0, networkCalls[0]);
        assertNull(second.getWiki());
        assertEquals(1, second.getHistory().size());
    }

    @Test
    public void savedStateSnapshot_roundTrip_preservesQueryWikiAndErrorWithoutNetwork() {
        InMemoryHistoryBackend backend = new InMemoryHistoryBackend();
        backend.push(new QueryHistory.Entry("123456", 123456L, SAMPLE_WIKI_JSON, 0));

        WikiQueryStateHolder original = new WikiQueryStateHolder(backend);
        assertTrue(original.restoreLastQueryWithFallback(input -> {}));
        // 模拟刷新时网络失败：保留关键词与已有有效结果
        original.applyFetchFailureForTest("网络超时");
        assertNotNull("网络失败时不得清空已有有效结果", original.getWiki());
        assertEquals("123456", original.getQuery());
        assertEquals("网络超时", original.getErrorText());

        WikiQueryStateHolder.SavedSnapshot snap = original.captureSnapshot();

        // 模拟 Activity 配置变更重建
        WikiQueryStateHolder recreated = new WikiQueryStateHolder(backend);
        assertTrue(recreated.restoreSnapshot(snap));
        assertEquals("123456", recreated.getQuery());
        assertEquals(123456L, recreated.getSongId());
        assertNotNull(recreated.getWiki());
        assertEquals("网络超时", recreated.getErrorText());

        // 重建后 coldStart 已标记完成，不会重复发请求
        int[] networkCalls = {0};
        assertFalse(recreated.restoreLastQueryWithFallback(input -> networkCalls[0]++));
        assertEquals(0, networkCalls[0]);
    }

    @Test
    public void selectHistoryOffline_promotesEntryToTop_forCrossUiParity() {
        InMemoryHistoryBackend backend = new InMemoryHistoryBackend();
        backend.push(new QueryHistory.Entry("123456", 123456L, SAMPLE_WIKI_JSON, 0));
        backend.push(new QueryHistory.Entry("654321", 654321L, SECOND_WIKI_JSON, 0));

        WikiQueryStateHolder coui = new WikiQueryStateHolder(backend);
        QueryHistory.Entry older = backend.load().get(1);
        assertEquals(123456L, older.id);

        int[] networkCalls = {0};
        coui.selectHistoryWithFallback(older, input -> networkCalls[0]++);
        assertEquals(0, networkCalls[0]);
        assertEquals(123456L, coui.getSongId());
        assertEquals("点选历史后应置顶，供切换 UI 或下次冷启动恢复同一歌曲", 123456L, backend.last().id);
        assertFalse(backend.isActiveCleared());
    }

    @Test
    public void coldStart_missingOfflineJson_fallsBackToNetworkOnce() {
        InMemoryHistoryBackend backend = new InMemoryHistoryBackend();
        backend.push(new QueryHistory.Entry("998877", 998877L, "", 0));

        List<String> requested = new ArrayList<>();
        WikiQueryStateHolder holder = new WikiQueryStateHolder(backend);
        assertTrue(holder.restoreLastQueryWithFallback(requested::add));
        assertEquals(1, requested.size());
        assertEquals("998877", requested.get(0));

        // 幂等：再次触发不重复请求
        assertFalse(holder.restoreLastQueryWithFallback(requested::add));
        assertEquals(1, requested.size());
    }
}
