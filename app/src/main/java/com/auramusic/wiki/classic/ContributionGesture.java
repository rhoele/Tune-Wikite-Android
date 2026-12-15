package com.auramusic.wiki.classic;

/**
 * 贡献卡片上的可自定义手势。
 *
 * <p>分两类，动作集合互不相交：
 * <ul>
 *   <li>{@link #isSwipe(ContributionGesture)} 为假：基础操作（单击 / 双击 / 长按）；</li>
 *   <li>为真：滑动操作（左滑 / 右滑）。</li>
 * </ul>
 * 枚举顺序即设置页展示顺序，基础操作在前、滑动操作在后。
 */
public enum ContributionGesture {
    TAP("tap"),
    DOUBLE_TAP("double_tap"),
    LONG_PRESS("long_press"),
    SWIPE_LEFT("swipe_left"),
    SWIPE_RIGHT("swipe_right");

    private final String id;

    ContributionGesture(String id) {
        this.id = id;
    }

    public String id() {
        return id;
    }

    /** 是否属于左右滑动这一类。 */
    public boolean isSwipe() {
        return isSwipe(this);
    }

    public static boolean isSwipe(ContributionGesture gesture) {
        return gesture == SWIPE_LEFT || gesture == SWIPE_RIGHT;
    }

    /** 基础操作（单击 / 双击 / 长按）。 */
    public static ContributionGesture[] basicGestures() {
        return new ContributionGesture[]{TAP, DOUBLE_TAP, LONG_PRESS};
    }

    /** 滑动操作（左滑 / 右滑）。 */
    public static ContributionGesture[] swipeGestures() {
        return new ContributionGesture[]{SWIPE_LEFT, SWIPE_RIGHT};
    }

    public static ContributionGesture fromId(String value) {
        if (value != null) {
            for (ContributionGesture gesture : values()) {
                if (gesture.id.equals(value)) {
                    return gesture;
                }
            }
        }
        return TAP;
    }
}
