package com.auramusic.wiki.classic;

import org.junit.Test;

import java.util.LinkedHashMap;
import java.util.Map;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

/**
 * 原版 {@link PlaylistSheet} 多选状态源与单曲已收录门控测试。
 */
public class PlaylistSheetSelectionTest {

    @Test
    public void toggleSelection_usesSelectedMapAsSingleSourceOfTruth() {
        Map<Long, MusicApiClient.Playlist> selected = new LinkedHashMap<>();
        MusicApiClient.Playlist p1 = new MusicApiClient.Playlist(101L, "歌单 A", 12, "");
        MusicApiClient.Playlist p2 = new MusicApiClient.Playlist(202L, "歌单 B", 34, "");

        assertTrue(PlaylistSheet.toggleSelection(selected, p1, false));
        assertEquals(1, selected.size());
        assertTrue(selected.containsKey(101L));

        assertTrue(PlaylistSheet.toggleSelection(selected, p2, false));
        assertEquals(2, selected.size());

        assertFalse(PlaylistSheet.toggleSelection(selected, p1, false));
        assertEquals(1, selected.size());
        assertFalse(selected.containsKey(101L));
        assertTrue(selected.containsKey(202L));

        assertFalse(PlaylistSheet.toggleSelection(selected, p2, false));
        assertTrue(selected.isEmpty());
    }

    @Test
    public void toggleSelection_blocksSingleAlreadyContainedPlaylist() {
        Map<Long, MusicApiClient.Playlist> selected = new LinkedHashMap<>();
        MusicApiClient.Playlist p1 = new MusicApiClient.Playlist(101L, "已包含歌单", 12, "");
        selected.put(p1.id, p1);

        assertFalse(PlaylistSheet.toggleSelection(selected, p1, true));
        assertTrue(selected.isEmpty());
    }

    @Test
    public void isSingleAlreadyIn_onlyBlocksSingleTrackWhenFullyContained() {
        assertTrue(PlaylistSheet.isSingleAlreadyIn(
                true, new MusicApiClient.PlaylistContainState(1, 1)));
        assertFalse(PlaylistSheet.isSingleAlreadyIn(
                true, new MusicApiClient.PlaylistContainState(0, 1)));
        assertFalse(PlaylistSheet.isSingleAlreadyIn(
                true, null));
        // 多曲专辑场景即使已全包含也不应直接封死，保持与官方及 COUI 一致
        assertFalse(PlaylistSheet.isSingleAlreadyIn(
                false, new MusicApiClient.PlaylistContainState(5, 5)));
    }
}
