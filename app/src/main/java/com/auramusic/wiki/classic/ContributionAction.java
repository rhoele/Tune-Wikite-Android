package com.auramusic.wiki.classic;

/**
 * 贡献卡片可绑定的快捷操作。
 *
 * <p>所有动作都通过「手势 → 动作」映射查表执行，卡片本身不写死任何行为：
 * 默认映射见 {@link #defaultFor(ContributionGesture)}，用户可在设置页逐手势改写。
 *
 * <p>{@link #supports(ContributionGesture)} 用于限制不合适的组合：
 * 固定评论会以用户名义公开发布内容且无法撤回，因此只允许放在单击 / 长按这类
 * 明确的操作上；双击与左右滑动更容易误触，不提供该选项。
 */
public enum ContributionAction {

    /** 不执行任何操作 */
    NONE("none"),
    /** 复制该贡献对应页面的外链 */
    COPY_LINK("copy_link"),
    /** 打开贡献对应的网易云页面 */
    OPEN_EXTERNAL("open_external"),
    /** 直接跳转到网易云 App 的对应页面（未安装时回退到网页） */
    OPEN_IN_APP("open_in_app"),
    /** 打开贡献表单预览抽屉 */
    FORM_PREVIEW("form_preview"),
    /** 加入歌单（按设置页的「固定歌单 / 每次选择」执行） */
    ADD_TO_PLAYLIST("add_playlist"),
    /** 打开音频预览播放器（以当前页可播放条目为队列） */
    AUDIO_PREVIEW("audio_preview"),
    /** 打开该贡献关联专辑的评论 */
    ALBUM_COMMENTS("album_comments"),
    /** 打开该贡献关联单曲的评论 */
    SONG_COMMENTS("song_comments"),
    /** 直接提交「专辑固定评论」 */
    ALBUM_FIXED_COMMENT("album_fixed_comment"),
    /** 直接提交「单曲固定评论」 */
    SONG_FIXED_COMMENT("song_fixed_comment");

    private final String id;

    ContributionAction(String id) {
        this.id = id;
    }

    public String id() {
        return id;
    }

    /** 是否为「会以用户名义发布公开内容」的动作（限制可绑定的手势）。 */
    public boolean isPublishing() {
        return this == ALBUM_FIXED_COMMENT || this == SONG_FIXED_COMMENT;
    }

    /**
     * 是否为滑动专属动作。
     *
     * <p>滑动操作只负责「加入歌单 / 音频预览」这类横向手势的快捷入口；
     * 复制链接、打开页面、查看表单、评论入口都属于基础操作（单击 / 双击 / 长按），
     * 不允许出现在左右滑动的选项里。
     */
    public boolean isSwipeAction() {
        return this == ADD_TO_PLAYLIST || this == AUDIO_PREVIEW;
    }

    /** 该动作是否只能作用于单曲评论目标（歌曲 / 歌词 / 翻译）。 */
    public boolean requiresSong() {
        return this == SONG_COMMENTS || this == SONG_FIXED_COMMENT;
    }

    /**
     * 该动作是否需要「可播放目标」：歌曲类或专辑类。
     *
     * <p>加入歌单与音频预览都要按目标取曲目——单曲取一首，专辑取完整曲目列表，
     * 因此两者都必须接受专辑类型；艺人 / 补充专辑（bizId 为艺人 ID）不满足。
     */
    public boolean requiresPlayable() {
        return this == AUDIO_PREVIEW || this == ADD_TO_PLAYLIST;
    }

    /** 该动作是否只能作用于专辑类目标（专辑）。 */
    public boolean requiresAlbum() {
        return this == ALBUM_COMMENTS || this == ALBUM_FIXED_COMMENT;
    }

    /**
     * 该动作是否允许绑定到指定手势。
     *
     * <p>两类手势的动作集合互不相交：
     * <ul>
     *   <li>基础操作（单击 / 双击 / 长按）：复制链接、打开页面、查看表单、评论入口、
     *       发布固定评论；其中公开发布类只允许单击与长按，双击容易误触；</li>
     *   <li>滑动操作（左滑 / 右滑）：只有加入歌单与音频预览，其余动作一律不出现。</li>
     * </ul>
     */
    public boolean supports(ContributionGesture gesture) {
        if (this == NONE) {
            return true;
        }
        if (gesture == null) {
            return false;
        }
        if (ContributionGesture.isSwipe(gesture)) {
            return isSwipeAction();
        }
        if (isSwipeAction()) {
            return false;
        }
        if (isPublishing()) {
            return gesture == ContributionGesture.TAP || gesture == ContributionGesture.LONG_PRESS;
        }
        return true;
    }

    /** 新用户 / 恢复默认时的映射。 */
    public static ContributionAction defaultFor(ContributionGesture gesture) {
        switch (gesture) {
            case DOUBLE_TAP:
                return OPEN_EXTERNAL;
            case LONG_PRESS:
                return FORM_PREVIEW;
            // 产品定义：左滑 = 音频预览，右滑 = 加入歌单
            case SWIPE_LEFT:
                return AUDIO_PREVIEW;
            case SWIPE_RIGHT:
                return ADD_TO_PLAYLIST;
            case TAP:
            default:
                return COPY_LINK;
        }
    }

    /** 解析持久化的 id；未知值回退为 {@link #NONE}。 */
    public static ContributionAction fromId(String value) {
        if (value != null) {
            for (ContributionAction action : values()) {
                if (action.id.equals(value)) {
                    return action;
                }
            }
        }
        return NONE;
    }

    /** 某个手势当前可选的完整动作列表（含不适用的动作，由 UI 过滤）。 */
    public static ContributionAction[] optionsFor(ContributionGesture gesture) {
        ContributionAction[] all = values();
        int count = 0;
        for (ContributionAction action : all) {
            if (action.supports(gesture)) {
                count++;
            }
        }
        ContributionAction[] out = new ContributionAction[count];
        int index = 0;
        for (ContributionAction action : all) {
            if (action.supports(gesture)) {
                out[index++] = action;
            }
        }
        return out;
    }
}
