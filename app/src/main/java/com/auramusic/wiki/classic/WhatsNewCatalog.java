package com.auramusic.wiki.classic;

import android.content.Context;

import androidx.annotation.DrawableRes;
import androidx.annotation.StringRes;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/**
 * 「v1.3.0 更新亮点」双 UI 共用数据与一次性展示状态机。
 *
 * <p>设计边界：
 * <ul>
 *   <li>同一发布号（{@link #RELEASE_ID_V1_3_0}）仅在首次进入主界面时展示一次；</li>
 *   <li>标记已读时同步收编旧版 {@link AppearanceManager#markAppearanceNoticeShown(Context)}，
 *       避免老用户连续被两条外观提示打扰；</li>
 *   <li>亮点清单严格限定为已实现并实测的功能，绝不写入未上线能力。</li>
 * </ul>
 */
public final class WhatsNewCatalog {

    /** 本轮亮点对应的发布号（与目标 v1.3.0 的 versionCode 10300 对齐） */
    public static final int RELEASE_ID_V1_3_0 = 10300;

    public static final String ID_COUI = "coui";
    public static final String ID_GESTURES = "gestures";
    public static final String ID_COMMENT_COLLECT = "comment_collect";
    public static final String ID_BACKUP = "backup";

    public static final class Highlight {
        public final String id;
        @StringRes
        public final int titleRes;
        @StringRes
        public final int descRes;
        @DrawableRes
        public final int iconRes;

        public Highlight(String id, @StringRes int titleRes,
                         @StringRes int descRes, @DrawableRes int iconRes) {
            this.id = id;
            this.titleRes = titleRes;
            this.descRes = descRes;
            this.iconRes = iconRes;
        }
    }

    private static final List<Highlight> V1_3_0_HIGHLIGHTS = Collections.unmodifiableList(Arrays.asList(
            new Highlight(
                    ID_COUI,
                    R.string.whats_new_v130_coui_title,
                    R.string.whats_new_v130_coui_desc,
                    R.drawable.ic_style_coui
            ),
            new Highlight(
                    ID_GESTURES,
                    R.string.whats_new_v130_gestures_title,
                    R.string.whats_new_v130_gestures_desc,
                    R.drawable.ic_gesture_swipe_left
            ),
            new Highlight(
                    ID_COMMENT_COLLECT,
                    R.string.whats_new_v130_comment_title,
                    R.string.whats_new_v130_comment_desc,
                    R.drawable.ic_comment_emoji
            ),
            new Highlight(
                    ID_BACKUP,
                    R.string.whats_new_v130_backup_title,
                    R.string.whats_new_v130_backup_desc,
                    R.drawable.ic_storage
            )
    ));

    private WhatsNewCatalog() {
    }

    /** 当前版本的亮点条目（双 UI 共用同一份不可变列表）。 */
    public static List<Highlight> highlights() {
        return V1_3_0_HIGHLIGHTS;
    }

    /** 纯函数判定：给定已阅发布号，是否仍需展示当前版本亮点。 */
    public static boolean shouldShowForSeen(int seenReleaseId) {
        return seenReleaseId < RELEASE_ID_V1_3_0;
    }

    /** 当前设备是否需要首次弹出 v1.3.0 更新亮点抽屉。 */
    public static boolean shouldShow(Context context) {
        if (context == null) {
            return false;
        }
        return shouldShowForSeen(WikiPrefs.whatsNewSeenRelease(context));
    }

    /** 标记已阅当前版本亮点，并顺带收编旧版默认外观提示避免重复打扰。 */
    public static void markSeen(Context context) {
        if (context == null) {
            return;
        }
        WikiPrefs.setWhatsNewSeenRelease(context, RELEASE_ID_V1_3_0);
        AppearanceManager.markAppearanceNoticeShown(context);
    }
}
