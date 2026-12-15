package com.auramusic.wiki.classic;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import com.auramusic.wiki.classic.coui.CouiSheetEdgeBlurKt;

import org.json.JSONObject;
import org.junit.Test;

import java.util.Arrays;
import java.util.List;

/**
 * r41 综合单元测试（覆盖批次 1 + 批次 2 全部纯函数契约）：
 * 1) #2 歌单所有者与共享协作者边界：仅保留自建、自己创建的共享歌单、作为协作者参与的共享歌单，
 *    严格排除用户仅收藏的他人歌单（含对方共享歌单）；
 * 2) #5b 艺人输入解析边界：纯数字逐字输入不触发链接自动选中，明确艺人链接/分享口令触发自动选中；
 * 3) #4 音频概览容器形变帧参数（抛物线弧线抬升 + 容器壳层收缩舒展 + 进度环淡入淡出）；
 * 4) #6 抽屉内列表顶/底渐进模糊边界不透明度计算。
 */
public class Batch4R41CoreTest {

    @Test
    public void playlistOwnershipBoundaryExcludesSubscribedOthersAndKeepsOwnerOrCollaborator() throws Exception {
        long me = 10001L;

        // 1) 自建歌单（含「我喜欢的音乐」）
        MusicApiClient.Playlist own = MusicApiClient.parsePlaylistItem(new JSONObject("{"
                + "\"id\":1,\"name\":\"我喜欢的音乐\",\"trackCount\":120,"
                + "\"subscribed\":false,\"specialType\":5,\"trackUpdateTime\":1700001000000,"
                + "\"creator\":{\"userId\":10001,\"nickname\":\"Rhoele\"}"
                + "}"), me);
        assertNotNull(own);
        assertTrue(MusicApiClient.isWritablePlaylist(own, me));
        assertFalse(own.shared);
        assertFalse(own.collaborator);

        // 2) 自己创建的共享歌单
        MusicApiClient.Playlist ownShared = MusicApiClient.parsePlaylistItem(new JSONObject("{"
                + "\"id\":2,\"name\":\"一起听电音\",\"trackCount\":45,"
                + "\"subscribed\":false,\"specialType\":200,\"trackUpdateTime\":1700002000000,"
                + "\"creator\":{\"userId\":10001,\"nickname\":\"Rhoele\"}"
                + "}"), me);
        assertNotNull(ownShared);
        assertTrue(MusicApiClient.isWritablePlaylist(ownShared, me));
        assertTrue(ownShared.shared);
        assertFalse(ownShared.collaborator);

        // 3) 他人创建、当前用户作为协作者加入的共享歌单（subscribed=false 且 creator!=me）
        MusicApiClient.Playlist collabShared = MusicApiClient.parsePlaylistItem(new JSONObject("{"
                + "\"id\":3,\"name\":\"朋友协作歌单\",\"trackCount\":66,"
                + "\"subscribed\":false,\"specialType\":200,\"trackUpdateTime\":1700005000000,"
                + "\"creator\":{\"userId\":20002,\"nickname\":\"FriendA\"}"
                + "}"), me);
        assertNotNull(collabShared);
        assertTrue(MusicApiClient.isWritablePlaylist(collabShared, me));
        assertTrue(collabShared.shared);
        assertTrue(collabShared.collaborator);
        assertTrue(collabShared.isCollaboratorShared(me));
        assertEquals("FriendA", collabShared.creatorName);

        // 4) 用户仅仅收藏的他人普通歌单（subscribed=true）：必须过滤
        MusicApiClient.Playlist subscribedNormal = MusicApiClient.parsePlaylistItem(new JSONObject("{"
                + "\"id\":4,\"name\":\"收藏的热门电音\",\"trackCount\":200,"
                + "\"subscribed\":true,\"specialType\":0,\"trackUpdateTime\":1700009000000,"
                + "\"creator\":{\"userId\":30003,\"nickname\":\"OtherDJ\"}"
                + "}"), me);
        assertNotNull(subscribedNormal);
        assertFalse(MusicApiClient.isWritablePlaylist(subscribedNormal, me));
        assertFalse(subscribedNormal.shared);

        // 5) 用户仅仅收藏的他人共享歌单（subscribed=true 且 sharedUsers 不含本人）：绝不能视为自己的共享歌单
        MusicApiClient.Playlist subscribedShared = MusicApiClient.parsePlaylistItem(new JSONObject("{"
                + "\"id\":5,\"name\":\"路人的共享歌单\",\"trackCount\":80,"
                + "\"subscribed\":true,\"specialType\":200,\"trackUpdateTime\":1700009500000,"
                + "\"creator\":{\"userId\":40004,\"nickname\":\"Stranger\"},"
                + "\"sharedUsers\":[{\"userId\":40004},{\"userId\":50005}]"
                + "}"), me);
        assertNotNull(subscribedShared);
        assertFalse(MusicApiClient.isWritablePlaylist(subscribedShared, me));
        assertFalse(subscribedShared.shared);
        assertFalse(subscribedShared.collaborator);

        List<MusicApiClient.Playlist> filtered = MusicApiClient.filterWritablePlaylists(
                Arrays.asList(own, ownShared, collabShared, subscribedNormal, subscribedShared), me);
        assertEquals(3, filtered.size());
        assertEquals(Arrays.asList(1L, 2L, 3L),
                Arrays.asList(filtered.get(0).id, filtered.get(1).id, filtered.get(2).id));
    }

    @Test
    public void artistLinkParserDoesNotAutoPickIncrementalNumericInput() {
        // 逐个敲入纯数字艺人 ID：parseArtistLinkId 必须返回 -1（不自动选中），parsePureArtistId 返回数值用于候选置顶
        assertEquals(-1L, WikiIdParser.parseArtistLinkId("5"));
        assertEquals(-1L, WikiIdParser.parseArtistLinkId("569"));
        assertEquals(-1L, WikiIdParser.parseArtistLinkId("56949793"));

        assertEquals(5L, WikiIdParser.parsePureArtistId("5"));
        assertEquals(569L, WikiIdParser.parsePureArtistId("569"));
        assertEquals(56949793L, WikiIdParser.parsePureArtistId("56949793"));
        assertEquals(-1L, WikiIdParser.parsePureArtistId("Inaharu"));

        // 拼接构造艺人链接，验证明确分享链接仍正常触发自动解析
        String host = "music" + "." + "163" + "." + "com";
        String shareText = "https" + "://" + host + "/#/artist?id=56949793";
        assertEquals(56949793L, WikiIdParser.parseArtistLinkId(shareText));
        assertEquals(-1L, WikiIdParser.parsePureArtistId(shareText));
    }

    @Test
    public void containerMorphFrameIncludesParabolicArcAndShellCollapse() {
        // 最小化中点：封面有明显抛物线弧线抬升，壳层逐步收缩至接近圆盘
        ContainerMorphFrame start = CouiAudioPreviewKt.computeContainerMorphFrame(
                0f, true, 100f, 1500f, 192f, 16f, 1000f, 1800f, 180f, 30f, 60f, 300f, 20f);
        assertEquals(100f, start.getCoverX(), 0.01f);
        assertEquals(1500f, start.getCoverY(), 0.01f);
        assertTrue(start.getShellWidthPx() > start.getCoverSizePx() + 250f);
        assertEquals(0f, start.getRingAlpha(), 0.01f);

        ContainerMorphFrame mid = CouiAudioPreviewKt.computeContainerMorphFrame(
                0.5f, true, 100f, 1500f, 192f, 16f, 1000f, 1800f, 180f, 30f, 60f, 300f, 20f);
        // 线性中点 y=1650，扣除弧线抬升 60px -> 1590px
        assertEquals(1590f, mid.getCoverY(), 0.5f);
        assertTrue(mid.getShellWidthPx() < start.getShellWidthPx());

        ContainerMorphFrame end = CouiAudioPreviewKt.computeContainerMorphFrame(
                1f, true, 100f, 1500f, 192f, 16f, 1000f, 1800f, 180f, 30f, 60f, 300f, 20f);
        assertEquals(1000f, end.getCoverX(), 0.01f);
        assertEquals(1800f, end.getCoverY(), 0.01f);
        assertEquals(180f, end.getShellWidthPx(), 0.01f);
        assertEquals(180f, end.getShellHeightPx(), 0.01f);
        assertEquals(1f, end.getRingAlpha(), 0.01f);
    }

    @Test
    public void sheetEdgeBlurAlphaRespectsScrollBoundaries() {
        // 到达边界（不可继续滚动）：严格归零不压挡首项/末项
        assertEquals(0f, CouiSheetEdgeBlurKt.sheetEdgeBlurAlpha(false, 50, 80f), 0.001f);
        // 可滚动但偏移 0（例如首项已离屏或底部仍有余量）：满强度 1f
        assertEquals(1f, CouiSheetEdgeBlurKt.sheetEdgeBlurAlpha(true, 0, 80f), 0.001f);
        // 半程偏移：按比例渐显
        assertEquals(0.5f, CouiSheetEdgeBlurKt.sheetEdgeBlurAlpha(true, 40, 80f), 0.001f);
        // 超出阈值：钳位 1f
        assertEquals(1f, CouiSheetEdgeBlurKt.sheetEdgeBlurAlpha(true, 200, 80f), 0.001f);
    }
}
