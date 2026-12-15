package com.auramusic.wiki.classic;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.json.JSONObject;
import org.junit.Before;
import org.junit.Test;

/**
 * r40 批次 3 单元测试：
 * 1) 贡献表单按贡献类型与解析状态返回精准目标编号标签与值（歌曲 ID / 专辑 ID / 入库专辑 ID / 艺人 ID / 关联艺人 ID）；
 * 2) 智能复制按钮策略（短情绪/曲风标签转为紧凑胶囊，长文本/链接/简介/译名保留显式复制按钮）；
 * 3) 补充专辑 albumVo 完整可读摘要格式化。
 */
public class Batch3FormAndUiTest {

    @Before
    public void setUp() {
        AlbumTargetResolver.clearCacheForTest();
    }

    @Test
    public void targetFieldLabelAndDisplayIdReflectContributionTypeAndResolvedAlbum() {
        Contribution song = new Contribution();
        song.type = NetEaseWikiClient.TYPE_SONG;
        song.targetId = "2122116227";
        assertEquals(R.string.form_field_song_id, ContributionFormSheet.targetFieldLabelRes(song));
        assertEquals("2122116227", ContributionFormSheet.displayTargetId(song));

        Contribution album = new Contribution();
        album.type = NetEaseWikiClient.TYPE_ALBUM;
        album.targetId = "184561694";
        assertEquals(R.string.form_field_album_id, ContributionFormSheet.targetFieldLabelRes(album));
        assertEquals("184561694", ContributionFormSheet.displayTargetId(album));

        Contribution artist = new Contribution();
        artist.type = NetEaseWikiClient.TYPE_ARTIST;
        artist.targetId = "53478021";
        assertEquals(R.string.form_field_artist_id, ContributionFormSheet.targetFieldLabelRes(artist));
        assertEquals("53478021", ContributionFormSheet.displayTargetId(artist));

        // 补充专辑：刚通过但 bizId 仍为艺人 ID 时显示「关联艺人 ID」；解析到新专辑 ID 后立即切换为「入库专辑 ID」
        Contribution supplement = new Contribution();
        supplement.serverId = "rec-888";
        supplement.type = NetEaseWikiClient.TYPE_ALBUM_SUPPLEMENT;
        supplement.status = Contribution.STATUS_APPROVED;
        supplement.targetId = "99627332";
        supplement.artistId = 99627332L;
        assertEquals(R.string.form_field_supplement_artist_id,
                ContributionFormSheet.targetFieldLabelRes(supplement));
        assertEquals("99627332", ContributionFormSheet.displayTargetId(supplement));

        AlbumTargetResolver.remember(supplement, 407387322L);
        assertEquals(R.string.form_field_resolved_album_id,
                ContributionFormSheet.targetFieldLabelRes(supplement));
        assertEquals("407387322", ContributionFormSheet.displayTargetId(supplement));
    }

    @Test
    public void explicitCopyButtonPolicyDistinguishesShortTagsFromLongOrStructuredFields() {
        // 短情绪 / 语种 / 单个曲风标签：转为紧凑可点胶囊，不堆砌大号复制按钮
        assertFalse(ContributionFormSheet.shouldShowExplicitCopyButton("情绪标签", "热血"));
        assertFalse(ContributionFormSheet.shouldShowExplicitCopyButton("情绪标签", "兴奋"));
        assertFalse(ContributionFormSheet.shouldShowExplicitCopyButton("语种", "英语"));
        assertFalse(ContributionFormSheet.shouldShowExplicitCopyButton("曲风", "Dubstep"));
        assertFalse(ContributionFormSheet.shouldShowExplicitCopyButton("曲风", "   "));

        // 长文本 / 多行 / 链接 / 简介 / 译名 / 来源：保留显式复制按钮
        assertTrue(ContributionFormSheet.shouldShowExplicitCopyButton(
                "曲风", "Brostep, Melodic Dubstep, 前卫迷幻舞曲"));
        String sampleLink = "https:" + "//test.invalid/music/track-1";
        assertTrue(ContributionFormSheet.shouldShowExplicitCopyButton("来源", sampleLink));
        assertTrue(ContributionFormSheet.shouldShowExplicitCopyButton("专辑简介", "短简介"));
        assertTrue(ContributionFormSheet.shouldShowExplicitCopyButton("译名", "星辰"));
        assertTrue(ContributionFormSheet.shouldShowExplicitCopyButton("歌词", "第一行\n第二行"));
    }

    @Test
    public void formatAlbumSummaryProducesReadableTextWithTracks() throws Exception {
        String sourceLink = "https:" + "//test.invalid/album/sample";
        JSONObject album = new JSONObject("{"
                + "\"albumName\":\"Sample EP\","
                + "\"transName\":\"示例专辑\","
                + "\"artistIds\":[{\"name\":\"Artist A\"}],"
                + "\"company\":\"Indie Label\","
                + "\"language\":\"纯音乐\","
                + "\"albumType\":\"EP\","
                + "\"songTags\":[{\"name\":\"Dubstep\"},{\"name\":\"Riddim\"}],"
                + "\"source\":\"" + sourceLink + "\","
                + "\"albumSongDiscVoList\":["
                + "  {\"disc\":\"1\",\"no\":\"1\",\"songName\":\"Track One\",\"artistChangeDTOS\":[{\"name\":\"Artist A\"}]},"
                + "  {\"disc\":\"2\",\"no\":\"1\",\"songName\":\"Bonus VIP\",\"artistChangeDTOS\":[{\"name\":\"Artist A\"}]}"
                + "]}");

        String summary = ContributionFormSheet.formatAlbumSummary(album);
        assertTrue(summary.contains("专辑名：Sample EP"));
        assertTrue(summary.contains("译名：示例专辑"));
        assertTrue(summary.contains("专辑艺人：Artist A"));
        assertTrue(summary.contains("曲风：Dubstep、Riddim"));
        assertTrue(summary.contains("来源：" + sourceLink));
        assertTrue(summary.contains("曲目列表（2 首）："));
        assertTrue(summary.contains("1. Track One — Artist A"));
        assertTrue(summary.contains("Disc 2 · 1. Bonus VIP — Artist A"));
    }
}
