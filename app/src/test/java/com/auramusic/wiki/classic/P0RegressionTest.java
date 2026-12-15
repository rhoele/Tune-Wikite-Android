package com.auramusic.wiki.classic;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.json.JSONObject;
import org.junit.Test;

import java.util.ArrayList;
import java.util.List;

/**
 * r29 P0 根因修复回归单测：
 * - 「全部」分类归并末页切片与去重总数边界（杜绝末页空白）；
 * - 艺人分享链接详情 JSON 多字段头像提取（过滤 null / 空串 / 字面 "null" 与嵌套节点）。
 */
public class P0RegressionTest {

    @Test
    public void sliceAllTypesLastPageNeverBlankWhenExhausted() {
        List<Contribution> merged = new ArrayList<>();
        for (int i = 0; i < 45; i++) {
            Contribution c = new Contribution();
            c.targetId = String.valueOf(1000 + i);
            c.type = NetEaseWikiClient.TYPE_SONG;
            c.createTime = 1_700_000_000_000L - i * 1000L;
            merged.add(c);
        }

        // 正常末页（第 3 页，offset=40，45 条应返回 5 条）
        NetEaseWikiClient.Page last = NetEaseWikiClient.sliceAllTypesMerged(
                merged, 40, 20, 52, true);
        assertEquals(5, last.items.size());
        assertEquals(45, last.total);
        assertEquals(3, last.pageCount);
        assertEquals("1040", last.items.get(0).targetId);

        // 模拟三路 rawTotal 因重复条目偏大导致 UI 请求了第 4 页（offset=60），
        // 全源耗尽后自动回落真实末页（第 3 页），绝不返回空白页
        NetEaseWikiClient.Page overshot = NetEaseWikiClient.sliceAllTypesMerged(
                merged, 60, 20, 65, true);
        assertEquals(5, overshot.items.size());
        assertEquals(45, overshot.total);
        assertEquals(3, overshot.pageCount);
        assertEquals("1040", overshot.items.get(0).targetId);
    }

    @Test
    public void sliceAllTypesKeepsRawTotalWhileNotExhausted() {
        List<Contribution> merged = new ArrayList<>();
        for (int i = 0; i < 20; i++) {
            Contribution c = new Contribution();
            c.targetId = String.valueOf(2000 + i);
            merged.add(c);
        }
        NetEaseWikiClient.Page first = NetEaseWikiClient.sliceAllTypesMerged(
                merged, 0, 20, 85, false);
        assertEquals(20, first.items.size());
        assertEquals(85, first.total);
        assertEquals(5, first.pageCount);
    }

    @Test
    public void sliceAllTypesHandlesEmptyGracefully() {
        NetEaseWikiClient.Page empty = NetEaseWikiClient.sliceAllTypesMerged(
                new ArrayList<>(), 0, 20, 0, true);
        assertTrue(empty.items.isEmpty());
        assertEquals(0, empty.total);
        assertEquals(1, empty.pageCount);
    }

    @Test
    public void extractsArtistAvatarAcrossNullAndFallbackFields() throws Exception {
        JSONObject nullFirst = new JSONObject()
                .put("avatarPicUrl", JSONObject.NULL)
                .put("artistAvatarPicUrl", "https://p1.music.126.net/ok1.jpg");
        assertEquals("https://p1.music.126.net/ok1.jpg",
                NetEaseWikiClient.extractArtistAvatar(nullFirst));

        JSONObject literalNullAndEmpty = new JSONObject()
                .put("avatarPicUrl", "null")
                .put("artistAvatarPicUrl", "   ")
                .put("img1v1Url", "http://p2.music.126.net/ok2.jpg");
        assertEquals("http://p2.music.126.net/ok2.jpg",
                NetEaseWikiClient.extractArtistAvatar(literalNullAndEmpty));

        JSONObject nested = new JSONObject()
                .put("artist", new JSONObject().put("picUrl", "https://p3.music.126.net/ok3.jpg"));
        assertEquals("https://p3.music.126.net/ok3.jpg",
                NetEaseWikiClient.extractArtistAvatar(nested));

        assertEquals("", NetEaseWikiClient.extractArtistAvatar(new JSONObject()));
        assertEquals("", NetEaseWikiClient.extractArtistAvatar(null));
    }

    @Test
    public void commentResourceTypeMatchesSongAndAlbumThreadIds() {
        assertEquals("0", MusicApiClient.resourceTypeOf(MusicApiClient.songThreadId(12345L)));
        assertEquals("3", MusicApiClient.resourceTypeOf(MusicApiClient.albumThreadId(67890L)));
        assertEquals("0", MusicApiClient.resourceTypeOf(null));
    }

    @Test
    public void extractsNetEaseShortUrlFromShareCopy() {
        assertEquals("https://163cn.tv/bnbuncmN",
                WikiIdParser.extractShortUrl("分享BLVD./Rue Melo的单曲《Yallah》https://163cn.tv/bnbuncmN (@网易云音乐)"));
        assertEquals("https://163cn.tv/bnbuncmN",
                WikiIdParser.extractShortUrl("https://163cn.tv/bnbuncmN"));
        assertEquals(null, WikiIdParser.extractShortUrl("2122116227"));
    }
}
