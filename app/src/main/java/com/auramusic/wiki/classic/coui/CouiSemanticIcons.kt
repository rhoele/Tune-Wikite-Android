package com.auramusic.wiki.classic.coui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.auramusic.wiki.classic.AppearanceManager
import com.auramusic.wiki.classic.R
import io.github.suqi8.coui.kmp.basic.Icon
import io.github.suqi8.coui.kmp.icon.COUIIcons
import io.github.suqi8.coui.kmp.icon.extended.Add
import io.github.suqi8.coui.kmp.icon.extended.AddCircle
import io.github.suqi8.coui.kmp.icon.extended.AddFolder
import io.github.suqi8.coui.kmp.icon.extended.Alarm
import io.github.suqi8.coui.kmp.icon.extended.Album
import io.github.suqi8.coui.kmp.icon.extended.Back
import io.github.suqi8.coui.kmp.icon.extended.Background
import io.github.suqi8.coui.kmp.icon.extended.Backup
import io.github.suqi8.coui.kmp.icon.extended.Blocklist
import io.github.suqi8.coui.kmp.icon.extended.ChevronBackward
import io.github.suqi8.coui.kmp.icon.extended.ChevronForward
import io.github.suqi8.coui.kmp.icon.extended.Clear
import io.github.suqi8.coui.kmp.icon.extended.Close
import io.github.suqi8.coui.kmp.icon.extended.Community
import io.github.suqi8.coui.kmp.icon.extended.Contacts
import io.github.suqi8.coui.kmp.icon.extended.ContactsCircle
import io.github.suqi8.coui.kmp.icon.extended.ConvertFile
import io.github.suqi8.coui.kmp.icon.extended.Copy
import io.github.suqi8.coui.kmp.icon.extended.Create
import io.github.suqi8.coui.kmp.icon.extended.Delete
import io.github.suqi8.coui.kmp.icon.extended.Download
import io.github.suqi8.coui.kmp.icon.extended.Edit
import io.github.suqi8.coui.kmp.icon.extended.Email
import io.github.suqi8.coui.kmp.icon.extended.ExpandLess
import io.github.suqi8.coui.kmp.icon.extended.ExpandMore
import io.github.suqi8.coui.kmp.icon.extended.Favorites
import io.github.suqi8.coui.kmp.icon.extended.FavoritesFill
import io.github.suqi8.coui.kmp.icon.extended.File
import io.github.suqi8.coui.kmp.icon.extended.FileDownloads
import io.github.suqi8.coui.kmp.icon.extended.Filter
import io.github.suqi8.coui.kmp.icon.extended.Folder
import io.github.suqi8.coui.kmp.icon.extended.Forward
import io.github.suqi8.coui.kmp.icon.extended.GridView
import io.github.suqi8.coui.kmp.icon.extended.Help
import io.github.suqi8.coui.kmp.icon.extended.Hide
import io.github.suqi8.coui.kmp.icon.extended.HorizontalSplit
import io.github.suqi8.coui.kmp.icon.extended.Image
import io.github.suqi8.coui.kmp.icon.extended.Import
import io.github.suqi8.coui.kmp.icon.extended.Info
import io.github.suqi8.coui.kmp.icon.extended.Layers
import io.github.suqi8.coui.kmp.icon.extended.Link
import io.github.suqi8.coui.kmp.icon.extended.ListView
import io.github.suqi8.coui.kmp.icon.extended.Lock
import io.github.suqi8.coui.kmp.icon.extended.Messages
import io.github.suqi8.coui.kmp.icon.extended.Months
import io.github.suqi8.coui.kmp.icon.extended.More
import io.github.suqi8.coui.kmp.icon.extended.MoveFile
import io.github.suqi8.coui.kmp.icon.extended.Music
import io.github.suqi8.coui.kmp.icon.extended.Notes
import io.github.suqi8.coui.kmp.icon.extended.Ok
import io.github.suqi8.coui.kmp.icon.extended.Paste
import io.github.suqi8.coui.kmp.icon.extended.Pause
import io.github.suqi8.coui.kmp.icon.extended.Photos
import io.github.suqi8.coui.kmp.icon.extended.Pin
import io.github.suqi8.coui.kmp.icon.extended.Play
import io.github.suqi8.coui.kmp.icon.extended.Playlist
import io.github.suqi8.coui.kmp.icon.extended.Recent
import io.github.suqi8.coui.kmp.icon.extended.RecordingTape
import io.github.suqi8.coui.kmp.icon.extended.Refresh
import io.github.suqi8.coui.kmp.icon.extended.Remove
import io.github.suqi8.coui.kmp.icon.extended.RemoveContact
import io.github.suqi8.coui.kmp.icon.extended.Replace
import io.github.suqi8.coui.kmp.icon.extended.Reply
import io.github.suqi8.coui.kmp.icon.extended.Report
import io.github.suqi8.coui.kmp.icon.extended.Reset
import io.github.suqi8.coui.kmp.icon.extended.Search
import io.github.suqi8.coui.kmp.icon.extended.SelectAll
import io.github.suqi8.coui.kmp.icon.extended.Send
import io.github.suqi8.coui.kmp.icon.extended.Settings
import io.github.suqi8.coui.kmp.icon.extended.Share
import io.github.suqi8.coui.kmp.icon.extended.Show
import io.github.suqi8.coui.kmp.icon.extended.Sort
import io.github.suqi8.coui.kmp.icon.extended.Stopwatch
import io.github.suqi8.coui.kmp.icon.extended.Tasks
import io.github.suqi8.coui.kmp.icon.extended.Theme
import io.github.suqi8.coui.kmp.icon.extended.Timer
import io.github.suqi8.coui.kmp.icon.extended.Translate
import io.github.suqi8.coui.kmp.icon.extended.Tune
import io.github.suqi8.coui.kmp.icon.extended.Unlock
import io.github.suqi8.coui.kmp.icon.extended.Unpin
import io.github.suqi8.coui.kmp.icon.extended.Update
import io.github.suqi8.coui.kmp.icon.extended.UploadCloud
import io.github.suqi8.coui.kmp.icon.extended.VolumeOff
import io.github.suqi8.coui.kmp.icon.extended.VolumeUp
import kotlinx.coroutines.delay

/**
 * COUI 2.1.0 全局语义图标与多态动态图标规范。
 *
 * 原则：
 * - 同一语义在不同页面保持统一视觉识别（复制统一 Copy、歌单统一 Playlist、固定统一 Pin）；
 * - 不同语义绝不混用同一通用图标，优先使用 COUI 2.1.0 原生 [COUIIcons] 统一描边粗细体系；
 * - 统一尺寸层级（导航 24dp / 设置行 24dp / 区块徽标 20dp / 主操作 18dp / 次操作与胶囊 14–16dp）；
 * - 多态动态语义图标（展开旋转、复制反馈、播放切换、忙闲衔接）均在固定尺寸盒内过渡，杜绝布局跳变。
 */
internal object CouiSemanticIcons {
    // 尺寸层级规范
    val NavSize: Dp = 24.dp
    val RowSize: Dp = 24.dp
    val SectionSize: Dp = 20.dp
    val ActionSize: Dp = 18.dp
    val CompactSize: Dp = 16.dp

    // 导航与方向
    val Back: ImageVector get() = COUIIcons.Back
    val ChevronForward: ImageVector get() = COUIIcons.ChevronForward
    val ChevronBackward: ImageVector get() = COUIIcons.ChevronBackward
    val ExpandMore: ImageVector get() = COUIIcons.ExpandMore
    val ExpandLess: ImageVector get() = COUIIcons.ExpandLess
    val OpenExternal: ImageVector get() = COUIIcons.Forward

    // 媒体与内容对象
    val Song: ImageVector get() = COUIIcons.Music
    val Album: ImageVector get() = COUIIcons.Album
    val Playlist: ImageVector get() = COUIIcons.Playlist
    val Lyrics: ImageVector get() = COUIIcons.Notes
    val LyricsTimeline: ImageVector get() = COUIIcons.Timer
    val Translate: ImageVector get() = COUIIcons.Translate
    val CoverPhotos: ImageVector get() = COUIIcons.Photos
    val Image: ImageVector get() = COUIIcons.Image
    val AudioTape: ImageVector get() = COUIIcons.RecordingTape
    val VolumeUp: ImageVector get() = COUIIcons.VolumeUp
    val VolumeOff: ImageVector get() = COUIIcons.VolumeOff

    // 互动与操作
    val Comment: ImageVector get() = COUIIcons.Messages
    val Reply: ImageVector get() = COUIIcons.Reply
    val Send: ImageVector get() = COUIIcons.Send
    val Copy: ImageVector get() = COUIIcons.Copy
    val Paste: ImageVector get() = COUIIcons.Paste
    val Link: ImageVector get() = COUIIcons.Link
    val Edit: ImageVector get() = COUIIcons.Edit
    val Share: ImageVector get() = COUIIcons.Share
    val Delete: ImageVector get() = COUIIcons.Delete
    val Clear: ImageVector get() = COUIIcons.Clear
    val Refresh: ImageVector get() = COUIIcons.Refresh
    val Reset: ImageVector get() = COUIIcons.Reset
    val Search: ImageVector get() = COUIIcons.Search
    val SelectAll: ImageVector get() = COUIIcons.SelectAll
    val Sort: ImageVector get() = COUIIcons.Sort
    val Filter: ImageVector get() = COUIIcons.Filter
    val Pin: ImageVector get() = COUIIcons.Pin
    val Unpin: ImageVector get() = COUIIcons.Unpin
    val Add: ImageVector get() = COUIIcons.Add
    val AddCircle: ImageVector get() = COUIIcons.AddCircle
    val Remove: ImageVector get() = COUIIcons.Remove
    val Ok: ImageVector get() = COUIIcons.Ok
    val Close: ImageVector get() = COUIIcons.Close
    val More: ImageVector get() = COUIIcons.More

    // 文件、云端与存储
    val Download: ImageVector get() = COUIIcons.Download
    val FileDownloads: ImageVector get() = COUIIcons.FileDownloads
    val Upload: ImageVector get() = COUIIcons.UploadCloud
    val ConvertAudio: ImageVector get() = COUIIcons.ConvertFile
    val MoveFile: ImageVector get() = COUIIcons.MoveFile
    val Replace: ImageVector get() = COUIIcons.Replace
    val Folder: ImageVector get() = COUIIcons.Folder
    val AddFolder: ImageVector get() = COUIIcons.AddFolder
    val File: ImageVector get() = COUIIcons.File
    val Backup: ImageVector get() = COUIIcons.Backup
    val Import: ImageVector get() = COUIIcons.Import

    // 播放控制
    val Play: ImageVector get() = COUIIcons.Play
    val Pause: ImageVector get() = COUIIcons.Pause

    // 账号、通知、设置与系统语义
    val Settings: ImageVector get() = COUIIcons.Settings
    val Appearance: ImageVector get() = COUIIcons.Background
    val Creative: ImageVector get() = COUIIcons.Create
    val Theme: ImageVector get() = COUIIcons.Theme
    val Tune: ImageVector get() = COUIIcons.Tune
    val Layers: ImageVector get() = COUIIcons.Layers
    val Layout: ImageVector get() = COUIIcons.ListView
    val Grid: ImageVector get() = COUIIcons.GridView
    val SplitLayout: ImageVector get() = COUIIcons.HorizontalSplit
    val Notification: ImageVector get() = COUIIcons.Alarm
    val AuditInbox: ImageVector get() = COUIIcons.Email
    val AuditSchedule: ImageVector get() = COUIIcons.Stopwatch
    val Duration: ImageVector get() = COUIIcons.Timer
    val Recent: ImageVector get() = COUIIcons.Recent
    val Calendar: ImageVector get() = COUIIcons.Months
    val Tasks: ImageVector get() = COUIIcons.Tasks
    val Report: ImageVector get() = COUIIcons.Report
    val Blocklist: ImageVector get() = COUIIcons.Blocklist
    val Update: ImageVector get() = COUIIcons.Update
    val Info: ImageVector get() = COUIIcons.Info
    val Help: ImageVector get() = COUIIcons.Help
    val Account: ImageVector get() = COUIIcons.ContactsCircle
    val Contacts: ImageVector get() = COUIIcons.Contacts
    val Logout: ImageVector get() = COUIIcons.RemoveContact
    val Community: ImageVector get() = COUIIcons.Community
    val Favorites: ImageVector get() = COUIIcons.Favorites
    val FavoritesFill: ImageVector get() = COUIIcons.FavoritesFill
    val Lock: ImageVector get() = COUIIcons.Lock
    val Unlock: ImageVector get() = COUIIcons.Unlock
    val Show: ImageVector get() = COUIIcons.Show
    val Hide: ImageVector get() = COUIIcons.Hide

    // 项目专用高辨识度 VectorDrawable（避免 COUI 图标库语义偏离或重复）
    val NotificationRes: Int = R.drawable.ic_notifications
    val PaletteRes: Int = R.drawable.ic_palette
    val ScenesRes: Int = R.drawable.ic_category
    val FactCheckRes: Int = R.drawable.ic_fact_check
    val RejectRuleRes: Int = R.drawable.ic_rule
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

/**
 * 统一的展开/收起（或升序/降序）多态动态语义箭头：
 * 使用 COUI 原生 [COUIIcons.ExpandMore] + 物理弹簧 0°↔180° 平滑旋转与色调同步过渡。
 */
@Composable
internal fun CouiMorphExpandIcon(
    expanded: Boolean,
    tint: Color,
    modifier: Modifier = Modifier,
    size: Dp = 18.dp,
    contentDescription: String? = null,
) {
    val context = LocalContext.current
    val motionOn = AppearanceManager.motionScale(context) > AppearanceManager.MOTION_OFF + 0.01f
    val rotation by animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        animationSpec = if (motionOn) {
            spring(dampingRatio = 0.78f, stiffness = Spring.StiffnessMedium)
        } else {
            tween(durationMillis = 0)
        },
        label = "couiMorphExpandRot",
    )
    val animatedTint by animateColorAsState(
        targetValue = tint,
        animationSpec = tween(durationMillis = 160),
        label = "couiMorphExpandTint",
    )
    Icon(
        imageVector = CouiSemanticIcons.ExpandMore,
        contentDescription = contentDescription,
        tint = animatedTint,
        modifier = modifier
            .size(size)
            .graphicsLayer { rotationZ = rotation },
    )
}

/**
 * 通用多态矢量图标过渡器：在固定尺寸盒内以弹簧缩放 + 淡入淡出平滑衔接不同语义图标，
 * 杜绝状态转换时的尺寸或布局跳变。
 */
@Composable
internal fun <T> CouiMorphStateIcon(
    targetState: T,
    icon: (T) -> ImageVector,
    tint: (T) -> Color,
    modifier: Modifier = Modifier,
    size: Dp = CouiSemanticIcons.ActionSize,
    contentDescription: String? = null,
) {
    val context = LocalContext.current
    val motionOn = AppearanceManager.motionScale(context) > AppearanceManager.MOTION_OFF + 0.01f
    val animatedTint by animateColorAsState(
        targetValue = tint(targetState),
        animationSpec = tween(durationMillis = 160),
        label = "couiMorphStateTint",
    )
    Box(
        modifier = modifier.size(size),
        contentAlignment = Alignment.Center,
    ) {
        AnimatedContent(
            targetState = targetState,
            transitionSpec = {
                if (motionOn) {
                    (fadeIn(tween(150)) + scaleIn(
                        initialScale = 0.72f,
                        animationSpec = spring(dampingRatio = 0.72f, stiffness = Spring.StiffnessMedium),
                    )) togetherWith (fadeOut(tween(110)) + scaleOut(targetScale = 0.72f)) using
                        SizeTransform(clip = false)
                } else {
                    fadeIn(tween(0)) togetherWith fadeOut(tween(0)) using SizeTransform(clip = false)
                }
            },
            label = "couiMorphStateIcon",
        ) { state ->
            Icon(
                imageVector = icon(state),
                contentDescription = contentDescription,
                tint = animatedTint,
                modifier = Modifier.size(size),
            )
        }
    }
}

/** 复制即时反馈状态（自动 1.5s 后平滑复原，重复点击自动续期）。 */
internal class CopyFeedbackState {
    var copied by mutableStateOf(false)
        private set
    internal var token by mutableIntStateOf(0)
        private set

    fun trigger() {
        copied = true
        token++
    }

    internal fun reset() {
        copied = false
    }
}

@Composable
internal fun rememberCopyFeedbackState(holdMillis: Long = 1500L): CopyFeedbackState {
    val state = remember { CopyFeedbackState() }
    LaunchedEffect(state.token) {
        if (state.token > 0) {
            delay(holdMillis)
            state.reset()
        }
    }
    return state
}

/** 复制动作多态语义图标：常态图标 ↔ 绿色完成对勾平滑弹簧切换。 */
@Composable
internal fun CouiMorphCopyIcon(
    copied: Boolean,
    tint: Color,
    copiedTint: Color,
    modifier: Modifier = Modifier,
    baseIcon: ImageVector = CouiSemanticIcons.Copy,
    size: Dp = CouiSemanticIcons.CompactSize,
    contentDescription: String? = null,
) {
    CouiMorphStateIcon(
        targetState = copied,
        icon = { isCopied -> if (isCopied) CouiSemanticIcons.Ok else baseIcon },
        tint = { isCopied -> if (isCopied) copiedTint else tint },
        modifier = modifier,
        size = size,
        contentDescription = contentDescription,
    )
}

/**
 * 动作前置「静止矢量图标 ↔ 9 粒子多态指示器」无缝衔接槽：
 * 固定 [size] 容器，忙闲切换时弹簧缩放淡入淡出，按钮/行文字零左右抖动。
 */
@Composable
internal fun CouiActionLeadingSlot(
    busy: Boolean,
    busyState: CouiDotsState,
    idleIcon: ImageVector,
    tint: Color,
    modifier: Modifier = Modifier,
    size: Dp = CouiSemanticIcons.ActionSize,
    contentDescription: String? = null,
) {
    val context = LocalContext.current
    val motionOn = AppearanceManager.motionScale(context) > AppearanceManager.MOTION_OFF + 0.01f
    Box(
        modifier = modifier.size(size),
        contentAlignment = Alignment.Center,
    ) {
        AnimatedContent(
            targetState = busy,
            transitionSpec = {
                if (motionOn) {
                    (fadeIn(tween(150)) + scaleIn(
                        initialScale = 0.72f,
                        animationSpec = spring(dampingRatio = 0.76f, stiffness = Spring.StiffnessMedium),
                    )) togetherWith (fadeOut(tween(110)) + scaleOut(targetScale = 0.72f)) using
                        SizeTransform(clip = false)
                } else {
                    fadeIn(tween(0)) togetherWith fadeOut(tween(0)) using SizeTransform(clip = false)
                }
            },
            label = "couiActionLeadingSlot",
        ) { isBusy ->
            if (isBusy) {
                CouiCornerDotsIndicator(
                    active = true,
                    state = busyState,
                    color = tint,
                    size = size,
                )
            } else {
                Icon(
                    imageVector = idleIcon,
                    contentDescription = contentDescription,
                    tint = tint,
                    modifier = Modifier.size(size),
                )
            }
        }
    }
}
