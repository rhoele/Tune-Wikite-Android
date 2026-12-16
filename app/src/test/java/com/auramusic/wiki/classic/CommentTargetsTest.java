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
        assertEquals(1L, MusicApiClient.threadResourceId("R_AL_3_1"));
        assertEquals(2L, MusicApiClient.threadResourceId("R_SO_4_2"));
        assertEquals(3, MusicApiClient.threadResourceTypeInt("R_AL_3_1"));
        assertEquals(0, MusicApiClient.threadResourceTypeInt("R_SO_4_2"));
    }

    @Test
    public void smartAlbumResolutionHandlesSingleAndMultiTrackAlbums() {
        java.util.List<MusicApiClient.TrackInfo> single = java.util.Collections.singletonList(
                new MusicApiClient.TrackInfo(99001L, "Solo Track", "Artist A"));
        MusicApiClient.AlbumDetail singleAlbum = new MusicApiClient.AlbumDetail(
                88001L, "Solo Single", "", single);
        CommentTargets.ResolvedTarget singleRes = CommentTargets.resolveSmartAlbum(singleAlbum, "Solo Single");
        assertNotNull(singleRes);
        assertFalse(singleRes.primary.album);
        assertEquals(99001L, singleRes.primary.id);
        assertNotNull(singleRes.alt);
        assertTrue(singleRes.alt.album);
        assertEquals(88001L, singleRes.alt.id);

        java.util.List<MusicApiClient.TrackInfo> multi = java.util.Arrays.asList(
                new MusicApiClient.TrackInfo(99011L, "Track 1", "A"),
                new MusicApiClient.TrackInfo(99012L, "Track 2", "B"));
        MusicApiClient.AlbumDetail multiAlbum = new MusicApiClient.AlbumDetail(
                88002L, "Compilation", "", multi);
        CommentTargets.ResolvedTarget multiRes = CommentTargets.resolveSmartAlbum(multiAlbum, "Compilation");
        assertNotNull(multiRes);
        assertTrue(multiRes.primary.album);
        assertEquals(88002L, multiRes.primary.id);
        assertNull(multiRes.alt);
        assertEquals(2, multiRes.albumTracks.size());
    }

    @Test
    public void playlistContainStateTracksSingleAllAndPartialMatches() {
        java.util.Set<Long> existing = new java.util.HashSet<>(java.util.Arrays.asList(10L, 20L, 30L));
        MusicApiClient.PlaylistContainState singleHit = MusicApiClient.computePlaylistContainState(
                existing, java.util.Collections.singletonList(20L));
        assertTrue(singleHit.isAllContained());
        assertFalse(singleHit.isPartiallyContained());

        MusicApiClient.PlaylistContainState partial = MusicApiClient.computePlaylistContainState(
                existing, java.util.Arrays.asList(20L, 40L, 50L));
        assertFalse(partial.isAllContained());
        assertTrue(partial.isPartiallyContained());
        assertEquals(1, partial.matched);
        assertEquals(3, partial.total);

        MusicApiClient.PlaylistContainState none = MusicApiClient.computePlaylistContainState(
                existing, java.util.Collections.singletonList(99L));
        assertFalse(none.isAnyContained());
    }

    private static Contribution contribution(int type, int status) {
        Contribution item = new Contribution();
        item.type = type;
        item.status = status;
        item.targetId = "407387322";
        return item;
    }
}
