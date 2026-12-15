package com.auramusic.wiki.classic.coui

import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.auramusic.wiki.classic.R
import io.github.suqi8.coui.kmp.basic.Icon
import io.github.suqi8.coui.kmp.icon.COUIIcons
import io.github.suqi8.coui.kmp.icon.extended.Album
import io.github.suqi8.coui.kmp.icon.extended.ConvertFile
import io.github.suqi8.coui.kmp.icon.extended.Copy
import io.github.suqi8.coui.kmp.icon.extended.Delete
import io.github.suqi8.coui.kmp.icon.extended.Download
import io.github.suqi8.coui.kmp.icon.extended.Edit
import io.github.suqi8.coui.kmp.icon.extended.File
import io.github.suqi8.coui.kmp.icon.extended.Folder
import io.github.suqi8.coui.kmp.icon.extended.Info
import io.github.suqi8.coui.kmp.icon.extended.Layers
import io.github.suqi8.coui.kmp.icon.extended.Link
import io.github.suqi8.coui.kmp.icon.extended.ListView
import io.github.suqi8.coui.kmp.icon.extended.Messages
import io.github.suqi8.coui.kmp.icon.extended.MoveFile
import io.github.suqi8.coui.kmp.icon.extended.Music
import io.github.suqi8.coui.kmp.icon.extended.Paste
import io.github.suqi8.coui.kmp.icon.extended.Pause
import io.github.suqi8.coui.kmp.icon.extended.Photos
import io.github.suqi8.coui.kmp.icon.extended.Pin
import io.github.suqi8.coui.kmp.icon.extended.Play
import io.github.suqi8.coui.kmp.icon.extended.Playlist
import io.github.suqi8.coui.kmp.icon.extended.Refresh
import io.github.suqi8.coui.kmp.icon.extended.Report
import io.github.suqi8.coui.kmp.icon.extended.Search
import io.github.suqi8.coui.kmp.icon.extended.SelectAll
import io.github.suqi8.coui.kmp.icon.extended.Send
import io.github.suqi8.coui.kmp.icon.extended.Settings
import io.github.suqi8.coui.kmp.icon.extended.Share
import io.github.suqi8.coui.kmp.icon.extended.Sort
import io.github.suqi8.coui.kmp.icon.extended.Tasks
import io.github.suqi8.coui.kmp.icon.extended.Theme
import io.github.suqi8.coui.kmp.icon.extended.Timer
import io.github.suqi8.coui.kmp.icon.extended.Translate
import io.github.suqi8.coui.kmp.icon.extended.Tune
import io.github.suqi8.coui.kmp.icon.extended.Update
import io.github.suqi8.coui.kmp.icon.extended.UploadCloud

/**
 * COUI 2.1.0 全局语义图标规范（r27 治理）。
 *
 * 原则：
 * - 同一语义在不同页面保持统一视觉识别（例如复制统一 Copy、歌单统一 Playlist、固定统一 Pin）；
 * - 不同语义绝不混用同一通用图标（消除此前 `ic_tune` 6 处混用、`ic_sync` 6 处混用、
 *   `ic_library_music` 6 处混用及震动误用铃铛 `ic_notifications_active` 等问题）；
 * - 优先使用 COUI 2.1.0 原生 [COUIIcons] 矢量图标与项目专用语义 VectorDrawable，
 *   并通过统一尺寸层级（导航 24dp / 设置行 24dp / 主操作 18dp / 次操作与状态 16dp）控制视觉权重。
 */
internal object CouiSemanticIcons {
    // 尺寸层级规范
    val NavSize: Dp = 24.dp
    val RowSize: Dp = 24.dp
    val ActionSize: Dp = 18.dp
    val CompactSize: Dp = 16.dp

    // 媒体对象
    val Song: ImageVector get() = COUIIcons.Music
    val Album: ImageVector get() = COUIIcons.Album
    val Playlist: ImageVector get() = COUIIcons.Playlist
    val Pin: ImageVector get() = COUIIcons.Pin

    // 互动与操作
    val Comment: ImageVector get() = COUIIcons.Messages
    val Send: ImageVector get() = COUIIcons.Send
    val Copy: ImageVector get() = COUIIcons.Copy
    val Paste: ImageVector get() = COUIIcons.Paste
    val Link: ImageVector get() = COUIIcons.Link
    val Edit: ImageVector get() = COUIIcons.Edit
    val Share: ImageVector get() = COUIIcons.Share
    val Delete: ImageVector get() = COUIIcons.Delete
    val Refresh: ImageVector get() = COUIIcons.Refresh
    val Search: ImageVector get() = COUIIcons.Search
    val SelectAll: ImageVector get() = COUIIcons.SelectAll
    val Sort: ImageVector get() = COUIIcons.Sort

    // 文件与媒体处理
    val Download: ImageVector get() = COUIIcons.Download
    val Upload: ImageVector get() = COUIIcons.UploadCloud
    val ConvertAudio: ImageVector get() = COUIIcons.ConvertFile
    val MoveFile: ImageVector get() = COUIIcons.MoveFile
    val Folder: ImageVector get() = COUIIcons.Folder
    val File: ImageVector get() = COUIIcons.File
    val CoverPhotos: ImageVector get() = COUIIcons.Photos

    // 播放控制
    val Play: ImageVector get() = COUIIcons.Play
    val Pause: ImageVector get() = COUIIcons.Pause

    // 设置与系统语义
    val Settings: ImageVector get() = COUIIcons.Settings
    val Theme: ImageVector get() = COUIIcons.Theme
    val Tune: ImageVector get() = COUIIcons.Tune
    val Layers: ImageVector get() = COUIIcons.Layers
    val Layout: ImageVector get() = COUIIcons.ListView
    val AuditSchedule: ImageVector get() = COUIIcons.Timer
    val Tasks: ImageVector get() = COUIIcons.Tasks
    val Report: ImageVector get() = COUIIcons.Report
    val Update: ImageVector get() = COUIIcons.Update
    val Info: ImageVector get() = COUIIcons.Info
    val Translate: ImageVector get() = COUIIcons.Translate

    // 项目专用高辨识度 VectorDrawable
    val GestureTapRes: Int = R.drawable.ic_gesture_tap
    val MotionRes: Int = R.drawable.ic_motion
    val VibrationRes: Int = R.drawable.ic_vibration
    val ContrastRes: Int = R.drawable.ic_contrast
    val NavStyleRes: Int = R.drawable.ic_nav_style
    val AudioFileRes: Int = R.drawable.ic_audio_file
    val SyncRes: Int = R.drawable.ic_sync
}

@Composable
internal fun CouiRowVectorIcon(
    imageVector: ImageVector,
    tint: Color,
    size: Dp = CouiSemanticIcons.RowSize,
) {
    Icon(
        imageVector = imageVector,
        contentDescription = null,
        tint = tint,
        modifier = Modifier.size(size),
    )
}

@Composable
internal fun CouiRowDrawableIcon(
    resId: Int,
    tint: Color,
    size: Dp = CouiSemanticIcons.RowSize,
) {
    Icon(
        painter = painterResource(resId),
        contentDescription = null,
        tint = tint,
        modifier = Modifier.size(size),
    )
}
