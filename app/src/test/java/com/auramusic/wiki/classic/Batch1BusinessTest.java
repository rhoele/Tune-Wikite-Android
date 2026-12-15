package com.auramusic.wiki.classic;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.media.MediaPlayer;

import org.json.JSONObject;
import org.junit.Before;
import org.junit.Test;

import java.net.SocketTimeoutException;
import java.net.UnknownHostException;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * r40 批次 1 单元测试：
 * 1) 已通过/部分通过补充专辑的目标解析（bizId 仍为艺人 ID 时的识别、缓存回填、外链与深链切换、候选专辑匹配）；
 * 2) 歌单按最近收藏时间排序（含共享歌单被协作者更新 trackUpdateTime 置顶与本机写入时间融合）；
 * 3) 全场景音频不可播放原因翻译（VIP / 数字专辑 / 无版权 / 未同步 / 底层解码与网络超时）。
 */
public class Batch1BusinessTest {

    @Before
    public void setUp() {
        AlbumTargetResolver.clearCacheForTest();
    }

    @Test
    public void supplementAlbumWithArtistBizIdResolvesSafelyAndSwitchesLinksOnceMatched() throws Exception {
        JSONObject raw = new JSONObject("{"
                + "\"id\":900123,"
                + "\"bizId\":99627332,"
                + "\"type\":101,"
                + "\"status\":5,"
                + "\"name\":\"Frisky / Doggy Door (E-meow Remix)\","
                + "\"artistSimpleVos\":[{\"artistId\":99627332,\"name\":\"廣嵜工業\"}]"
                + "}");
        Contribution item = Contribution.fromJson(raw);

        assertEquals(99627332L, item.artistId);
        assertTrue(ContributionActions.isPlayable(item));
        assertTrue(ContributionActions.isAlbumTarget(item));
        // 未解析出新专辑 ID 前：缓存为 0，需要异步查找，且链接暂回退到艺人页避免拼出无效 /album?id=99627332
        assertEquals(0L, AlbumTargetResolver.cachedAlbumId(item));
        assertTrue(AlbumTargetResolver.needsAsyncAlbumLookup(item));
        assertEquals("https://music.163.com/artist?id=99627332", WikiLinks.urlFor(item));
        assertEquals("orpheus://artist/99627332", WikiLinks.appSchemeUrl(item));

        // 匹配并回填真实新专辑 ID 后：缓存生效，网页与 App 深链立即直达真实专辑
        AlbumTargetResolver.remember(item, 407387322L);
        assertEquals(407387322L, AlbumTargetResolver.cachedAlbumId(item));
        assertFalse(AlbumTargetResolver.needsAsyncAlbumLookup(item));
        assertEquals("https://music.163.com/album?id=407387322", WikiLinks.urlFor(item));
        assertEquals("orpheus://album/407387322", WikiLinks.appSchemeUrl(item));
    }

    @Test
    public void partialSupplementAlbumIsAlsoPlayableAndAlbumTarget() {
        Contribution partial = new Contribution();
        partial.type = NetEaseWikiClient.TYPE_ALBUM_SUPPLEMENT;
        partial.status = Contribution.STATUS_PARTIAL;
        partial.targetId = "407387322";
        assertTrue(ContributionActions.isPlayable(partial));
        assertTrue(ContributionActions.isAlbumTarget(partial));
    }

    @Test
    public void albumTargetResolverMatchesBestCandidateByTitleAndArtist() {
        List<MusicApiClient.AlbumBrief> artistAlbums = Arrays.asList(
                new MusicApiClient.AlbumBrief(101L, "Other EP", "廣嵜工業", 3, 1700000000000L),
                new MusicApiClient.AlbumBrief(407387322L, "Frisky/Doggy Door (E-meow Remix)", "廣嵜工業", 2, 1710000000000L)
        );
        assertEquals(407387322L, AlbumTargetResolver.matchBestAlbum(
                artistAlbums,
                "Frisky / Doggy Door (E-meow Remix)",
                "廣嵜工業",
                true));

        List<MusicApiClient.AlbumBrief> globalResults = Arrays.asList(
                new MusicApiClient.AlbumBrief(201L, "Afterglow", "Wrong Artist", 10, 1700000000000L),
                new MusicApiClient.AlbumBrief(202L, "Afterglow", "Au5 / Crystal Skies", 1, 1710000000000L)
        );
        assertEquals(202L, AlbumTargetResolver.matchBestAlbum(
                globalResults,
                "Afterglow",
                "Au5",
                false));
    }

    @Test
    public void playlistSortingOrdersByRecentActivityIncludingSharedCollaboratorUpdates() {
        MusicApiClient.Playlist liked = new MusicApiClient.Playlist(
                1L, "我喜欢的音乐", 320, "", 1700000001000L, 1700000001000L, false, 5);
        MusicApiClient.Playlist personal = new MusicApiClient.Playlist(
                2L, "自建电音", 45, "", 1700000050000L, 1700000050000L, false, 0);
        // 共享歌单：被其他协作者新增收藏后 trackUpdateTime 刷新到最新
        MusicApiClient.Playlist shared = new MusicApiClient.Playlist(
                3L, "共享歌单", 88, "", 1700000900000L, 1700000100000L, false, 200);

        List<MusicApiClient.Playlist> raw = Arrays.asList(liked, personal, shared);

        // 默认排序保持服务端原始顺序
        List<MusicApiClient.Playlist> defaultSorted = MusicApiClient.sortPlaylists(raw, false, null);
        assertEquals(Arrays.asList(1L, 2L, 3L),
                Arrays.asList(defaultSorted.get(0).id, defaultSorted.get(1).id, defaultSorted.get(2).id));

        // 最近收藏排序：共享歌单因 trackUpdateTime 最新排第一
        List<MusicApiClient.Playlist> recentSorted = MusicApiClient.sortPlaylists(
                raw, true, Collections.emptyMap());
        assertEquals(Arrays.asList(3L, 2L, 1L),
                Arrays.asList(recentSorted.get(0).id, recentSorted.get(1).id, recentSorted.get(2).id));

        // 本机刚刚向「自建电音」加入新曲目后，局部时间戳高于共享歌单，立即置顶
        Map<Long, Long> localUsage = new HashMap<>();
        localUsage.put(2L, 1700001500000L);
        List<MusicApiClient.Playlist> localBoosted = MusicApiClient.sortPlaylists(raw, true, localUsage);
        assertEquals(2L, localBoosted.get(0).id);
        assertEquals(3L, localBoosted.get(1).id);
    }

    @Test
    public void unplayableStreamAndMediaErrorsProducePreciseDescriptions() throws Exception {
        assertTrue(MusicApiClient.describeUnplayableStreamItem(
                new JSONObject("{\"code\":200,\"fee\":1,\"payed\":0}")).contains("黑胶 VIP"));
        assertTrue(MusicApiClient.describeUnplayableStreamItem(
                new JSONObject("{\"code\":200,\"fee\":4,\"payed\":0}")).contains("数字专辑"));
        assertTrue(MusicApiClient.describeUnplayableStreamItem(
                new JSONObject("{\"code\":301}")).contains("过期"));
        assertTrue(MusicApiClient.describeUnplayableStreamItem(
                new JSONObject("{\"code\":404}")).contains("尚未同步"));
        assertTrue(MusicApiClient.describeUnplayableStreamItem(
                new JSONObject("{\"code\":-110}")).contains("版权"));

        assertTrue(AudioPreviewController.describeMediaError(
                MediaPlayer.MEDIA_ERROR_UNKNOWN, MediaPlayer.MEDIA_ERROR_TIMED_OUT).contains("超时"));
        assertTrue(AudioPreviewController.describeMediaError(
                MediaPlayer.MEDIA_ERROR_UNKNOWN, MediaPlayer.MEDIA_ERROR_IO).contains("中断"));
        assertTrue(AudioPreviewController.describeMediaError(
                MediaPlayer.MEDIA_ERROR_SERVER_DIED, 0).contains("服务意外中断"));
        assertTrue(AudioPreviewController.describeNetworkOrLoadError(
                new SocketTimeoutException("timeout")).contains("超时"));
        assertTrue(AudioPreviewController.describeNetworkOrLoadError(
                new UnknownHostException("offline")).contains("网络连接不可用"));
    }
}
