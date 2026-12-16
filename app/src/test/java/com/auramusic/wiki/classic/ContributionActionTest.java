package com.auramusic.wiki.classic;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/** 卡片动作映射契约：默认值、手势适用性、持久化 id 解析。 */
public class ContributionActionTest {

    @Test
    public void defaultsMatchProductSpec() {
        assertEquals(ContributionAction.COPY_LINK,
                ContributionAction.defaultFor(ContributionGesture.TAP));
        assertEquals(ContributionAction.OPEN_EXTERNAL,
                ContributionAction.defaultFor(ContributionGesture.DOUBLE_TAP));
        assertEquals(ContributionAction.FORM_PREVIEW,
                ContributionAction.defaultFor(ContributionGesture.LONG_PRESS));
        assertEquals(ContributionAction.AUDIO_PREVIEW,
                ContributionAction.defaultFor(ContributionGesture.SWIPE_LEFT));
        assertEquals(ContributionAction.ADD_TO_PLAYLIST,
                ContributionAction.defaultFor(ContributionGesture.SWIPE_RIGHT));
    }

    @Test
    public void publishingActionsOnlyOnTapOrLongPress() {
        assertTrue(ContributionAction.SMART_FIXED_COMMENT.supports(ContributionGesture.TAP));
        assertTrue(ContributionAction.SMART_FIXED_COMMENT.supports(ContributionGesture.LONG_PRESS));
        assertFalse(ContributionAction.SMART_FIXED_COMMENT.supports(ContributionGesture.DOUBLE_TAP));
        assertFalse(ContributionAction.SMART_FIXED_COMMENT.supports(ContributionGesture.SWIPE_LEFT));
        assertFalse(ContributionAction.SMART_FIXED_COMMENT.supports(ContributionGesture.SWIPE_RIGHT));

        assertTrue(ContributionAction.ALBUM_FIXED_COMMENT.supports(ContributionGesture.TAP));
        assertTrue(ContributionAction.ALBUM_FIXED_COMMENT.supports(ContributionGesture.LONG_PRESS));
        assertFalse(ContributionAction.ALBUM_FIXED_COMMENT.supports(ContributionGesture.DOUBLE_TAP));
        assertFalse(ContributionAction.SONG_FIXED_COMMENT.supports(ContributionGesture.SWIPE_LEFT));
        assertFalse(ContributionAction.SONG_FIXED_COMMENT.supports(ContributionGesture.SWIPE_RIGHT));
    }

    /**
     * 权限边界重构：
     * - 基础手势（单击 / 双击 / 长按）排除滑动专属项（加入歌单 / 音频预览）；
     * - 左右滑动开放全部非公开发布类动作（音频预览、加入歌单、智能评论、查看表单、复制链接、打开页面等），
     *   但严禁公开发布类固定评论防误发。
     */
    @Test
    public void basicAndSwipeActionsRespectPermissionBoundaries() {
        for (ContributionGesture gesture : ContributionGesture.basicGestures()) {
            assertFalse(ContributionAction.ADD_TO_PLAYLIST.supports(gesture));
            assertFalse(ContributionAction.AUDIO_PREVIEW.supports(gesture));
            assertTrue(ContributionAction.COPY_LINK.supports(gesture));
            assertTrue(ContributionAction.FORM_PREVIEW.supports(gesture));
            assertTrue(ContributionAction.SMART_COMMENTS.supports(gesture));
        }
        for (ContributionGesture gesture : ContributionGesture.swipeGestures()) {
            assertTrue(ContributionAction.ADD_TO_PLAYLIST.supports(gesture));
            assertTrue(ContributionAction.AUDIO_PREVIEW.supports(gesture));
            assertTrue(ContributionAction.SMART_COMMENTS.supports(gesture));
            assertTrue(ContributionAction.COPY_LINK.supports(gesture));
            assertTrue(ContributionAction.OPEN_EXTERNAL.supports(gesture));
            assertTrue(ContributionAction.FORM_PREVIEW.supports(gesture));
            assertTrue(ContributionAction.ALBUM_COMMENTS.supports(gesture));
            assertTrue(ContributionAction.SONG_COMMENTS.supports(gesture));
            assertFalse(ContributionAction.SMART_FIXED_COMMENT.supports(gesture));
            assertFalse(ContributionAction.ALBUM_FIXED_COMMENT.supports(gesture));
            assertFalse(ContributionAction.SONG_FIXED_COMMENT.supports(gesture));
        }
    }

    @Test
    public void optionsForBasicGesturesExcludeSwipeActions() {
        for (ContributionGesture gesture : ContributionGesture.basicGestures()) {
            for (ContributionAction action : ContributionAction.optionsFor(gesture)) {
                assertFalse(action.isSwipeAction());
            }
        }
    }

    @Test
    public void optionsForSwipeGesturesExcludePublishingActions() {
        for (ContributionGesture gesture : ContributionGesture.swipeGestures()) {
            ContributionAction[] options = ContributionAction.optionsFor(gesture);
            assertTrue(options.length >= 8);
            for (ContributionAction action : options) {
                assertFalse(action.isPublishing());
            }
        }
    }

    /** 默认映射必须落在各自手势的候选集合里，否则设置页一打开就会显示不合法的组合。 */
    @Test
    public void defaultsAreCompatibleWithTheirGestures() {
        for (ContributionGesture gesture : ContributionGesture.values()) {
            assertTrue(ContributionAction.defaultFor(gesture).supports(gesture));
        }
    }

    @Test
    public void unknownIdFallsBackToNone() {
        assertEquals(ContributionAction.NONE, ContributionAction.fromId("garbage"));
        assertEquals(ContributionAction.NONE, ContributionAction.fromId(null));
        assertEquals(ContributionAction.FORM_PREVIEW, ContributionAction.fromId("form_preview"));
    }

    @Test
    public void targetRequirements() {
        assertFalse(ContributionAction.AUDIO_PREVIEW.requiresSong());
        assertTrue(ContributionAction.AUDIO_PREVIEW.requiresPlayable());
        assertTrue(ContributionAction.ADD_TO_PLAYLIST.requiresPlayable());
        assertTrue(ContributionAction.SONG_COMMENTS.requiresSong());
        assertFalse(ContributionAction.SONG_COMMENTS.requiresAlbum());
        assertTrue(ContributionAction.ALBUM_COMMENTS.requiresAlbum());
        assertFalse(ContributionAction.ALBUM_COMMENTS.requiresPlayable());
        assertFalse(ContributionAction.COPY_LINK.requiresAlbum());
        assertFalse(ContributionAction.COPY_LINK.requiresSong());
        assertFalse(ContributionAction.COPY_LINK.requiresPlayable());
    }

    /** 专辑必须能播放 / 收藏（此前被 requiresSong 拦住，只有歌词与翻译能触发）。 */
    @Test
    public void playableTypesCoverAlbumAndSong() {
        assertTrue(ContributionFormSheet.isPlayableType(NetEaseWikiClient.TYPE_SONG));
        assertTrue(ContributionFormSheet.isPlayableType(NetEaseWikiClient.TYPE_LYRIC));
        assertTrue(ContributionFormSheet.isPlayableType(NetEaseWikiClient.TYPE_LYRIC_TRANSLATION));
        assertTrue(ContributionFormSheet.isPlayableType(NetEaseWikiClient.TYPE_ALBUM));
        // 艺人与补充专辑（bizId 是艺人 ID）没有可播放目标
        assertFalse(ContributionFormSheet.isPlayableType(NetEaseWikiClient.TYPE_ARTIST));
        assertFalse(ContributionFormSheet.isPlayableType(NetEaseWikiClient.TYPE_ALBUM_SUPPLEMENT));
    }

    /**
     * 补充专辑的 bizId 语义随审核状态变化：
     * 待审核时是艺人 ID（不可播放），审核通过后是新建的专辑 ID（可按专辑播放 / 收藏）。
     */
    @Test
    public void supplementAlbumBecomesPlayableOnlyAfterApproval() {
        Contribution pending = contribution(NetEaseWikiClient.TYPE_ALBUM_SUPPLEMENT,
                Contribution.STATUS_PENDING);
        assertFalse(ContributionActions.isPlayable(pending));
        assertFalse(ContributionActions.isAlbumTarget(pending));

        Contribution auditing = contribution(NetEaseWikiClient.TYPE_ALBUM_SUPPLEMENT,
                Contribution.STATUS_AUDITING);
        assertFalse(ContributionActions.isPlayable(auditing));

        Contribution approved = contribution(NetEaseWikiClient.TYPE_ALBUM_SUPPLEMENT,
                Contribution.STATUS_APPROVED);
        assertTrue(ContributionActions.isPlayable(approved));
        assertTrue(ContributionActions.isAlbumTarget(approved));
    }

    /** 艺人任何时候都不提供歌单 / 音频；歌曲与专辑保持可用。 */
    @Test
    public void artistIsNeverPlayable() {
        assertFalse(ContributionActions.isPlayable(
                contribution(NetEaseWikiClient.TYPE_ARTIST, Contribution.STATUS_APPROVED)));
        assertTrue(ContributionActions.isPlayable(
                contribution(NetEaseWikiClient.TYPE_SONG, Contribution.STATUS_APPROVED)));
        assertTrue(ContributionActions.isAlbumTarget(
                contribution(NetEaseWikiClient.TYPE_ALBUM, Contribution.STATUS_APPROVED)));
        assertFalse(ContributionActions.isAlbumTarget(
                contribution(NetEaseWikiClient.TYPE_SONG, Contribution.STATUS_APPROVED)));
    }

    private static Contribution contribution(int type, int status) {
        Contribution item = new Contribution();
        item.type = type;
        item.status = status;
        item.targetId = "407387322";
        return item;
    }
}
