package com.auramusic.wiki.classic;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/**
 * 评论目标解析契约。
 *
 * <p>重点覆盖两类此前容易搞错的情况：
 * 艺人条目不应该出现任何评论入口；专辑条目要开单曲评论时，目标必须先解析，
 * 不能被当成「卡片上写着什么就评论什么」。
 */
public class CommentTargetsTest {

    @Test
    public void songContributionHasSongButNoAlbumTarget() {
        Contribution song = contribution(NetEaseWikiClient.TYPE_SONG, Contribution.STATUS_APPROVED);
        assertNull(CommentTargets.albumOf(song));
        assertTrue(ContributionActions.isApplicable(null, song,
                ContributionAction.SONG_COMMENTS));
        assertFalse(ContributionActions.isApplicable(null, song,
                ContributionAction.ALBUM_COMMENTS));
    }

    @Test
    public void albumContributionResolvesAlbumAndCanReachSong() {
        Contribution album = contribution(NetEaseWikiClient.TYPE_ALBUM, Contribution.STATUS_APPROVED);
        CommentTargets.Target target = CommentTargets.albumOf(album);
        assertNotNull(target);
        assertTrue(target.album);
        assertEquals(407387322L, target.id);
        assertTrue(ContributionActions.isApplicable(null, album,
                ContributionAction.ALBUM_COMMENTS));
        // 单曲评论要先取曲目：一首自动、多首让用户选，因此同样算可达
        assertTrue(ContributionActions.isApplicable(null, album,
                ContributionAction.SONG_COMMENTS));
    }

    @Test
    public void artistHasNoCommentTarget() {
        Contribution artist = contribution(NetEaseWikiClient.TYPE_ARTIST,
                Contribution.STATUS_APPROVED);
        assertNull(CommentTargets.albumOf(artist));
        assertFalse(ContributionActions.isApplicable(null, artist,
                ContributionAction.SONG_COMMENTS));
        assertFalse(ContributionActions.isApplicable(null, artist,
                ContributionAction.ALBUM_COMMENTS));
        assertFalse(ContributionActions.isApplicable(null, artist,
                ContributionAction.SONG_FIXED_COMMENT));
    }

    @Test
    public void supplementAlbumOnlyCountsAsAlbumAfterApproval() {
        Contribution pending = contribution(NetEaseWikiClient.TYPE_ALBUM_SUPPLEMENT,
                Contribution.STATUS_PENDING);
        // 待审核时 bizId 是艺人 ID，不能当成专辑去开评论
        assertNull(CommentTargets.albumOf(pending));
        assertFalse(ContributionActions.isApplicable(null, pending,
                ContributionAction.SONG_COMMENTS));

        Contribution approved = contribution(NetEaseWikiClient.TYPE_ALBUM_SUPPLEMENT,
                Contribution.STATUS_APPROVED);
        CommentTargets.Target target = CommentTargets.albumOf(approved);
        assertNotNull(target);
        assertTrue(target.album);
    }

    @Test
    public void fixedCommentFollowsResolvedTargetType() {
        CommentTargets.Target album = new CommentTargets.Target(true, 1L, "专辑");
        CommentTargets.Target song = new CommentTargets.Target(false, 2L, "单曲");
        assertTrue(album.album);
        assertFalse(song.album);
        // 线程 ID 必须按目标类型拼接，不能一律按单曲
        assertEquals("R_AL_3_1", MusicApiClient.albumThreadId(1L));
        assertEquals("R_SO_4_2", MusicApiClient.songThreadId(2L));
    }

    private static Contribution contribution(int type, int status) {
        Contribution item = new Contribution();
        item.type = type;
        item.status = status;
        item.targetId = "407387322";
        return item;
    }
}
