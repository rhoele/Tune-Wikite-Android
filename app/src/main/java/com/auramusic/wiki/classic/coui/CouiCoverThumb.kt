package com.auramusic.wiki.classic.coui

import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import android.util.LruCache
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.auramusic.wiki.classic.CoverLoader
import com.auramusic.wiki.classic.R
import io.github.suqi8.coui.kmp.basic.Icon
import io.github.suqi8.coui.kmp.theme.COUITheme

/**
 * COUI 页面共用的封面缩略图。
 *
 * 复用原版 [CoverLoader]：同样的域名白名单、CDN 尺寸参数、内存/磁盘三级缓存与在途合并，
 * 但直接渲染为纯 Compose [Image]，避免在 `LazyColumn` 中为每个条目创建/挂载 `AndroidView`。
 * 加载中、加载失败或 URL 不可用时与原版 `ContributionAdapter.bindCover` 一致，展示
 * `container4` 底色 + [R.drawable.ic_album_muted] 兜底图标。
 */
private val ImageBitmapCache = LruCache<Int, ImageBitmap>(96)
private val CoverCorner12Shape = RoundedCornerShape(12.dp)
private val CoverCorner16Shape = RoundedCornerShape(16.dp)

private fun cachedImageBitmap(bitmap: Bitmap): ImageBitmap {
    val key = System.identityHashCode(bitmap)
    ImageBitmapCache.get(key)?.let { return it }
    val created = bitmap.asImageBitmap()
    ImageBitmapCache.put(key, created)
    return created
}

@Composable
fun CouiCoverThumb(
    url: String?,
    modifier: Modifier = Modifier,
    size: Dp = 56.dp,
    corner: Dp = 16.dp,
    placeholderRes: Int = R.drawable.ic_album_muted,
    preloadedBitmap: ImageBitmap? = null,
    contentDescription: String? = null,
) {
    val shape = when (corner) {
        12.dp -> CoverCorner12Shape
        16.dp -> CoverCorner16Shape
        else -> remember(corner) { RoundedCornerShape(corner) }
    }
    if (preloadedBitmap != null) {
        Image(
            bitmap = preloadedBitmap,
            contentDescription = contentDescription,
            contentScale = ContentScale.Crop,
            modifier = modifier.size(size).clip(shape),
        )
        return
    }
    val targetPx = with(LocalDensity.current) { size.roundToPx() }
    var bitmap by remember(url, targetPx) {
        mutableStateOf<Bitmap?>(CoverLoader.get().cachedBitmap(url, targetPx))
    }

    // 内存缓存已命中（预热后占绝大多数滚入场景）时直接跳过 DisposableEffect 注册，省去列表滚入时的 RememberObserver 开销
    if (bitmap == null && !url.isNullOrEmpty() && CoverLoader.canLoad(url)) {
        DisposableEffect(url, targetPx) {
            var active = true
            var retryRunnable: Runnable? = null
            val retryDelaysMs = longArrayOf(1200L, 2600L)
            val mainHandler = Handler(Looper.getMainLooper())

            fun requestLoad(attempt: Int) {
                if (!active) return
                CoverLoader.get().loadBitmapAsync(url, targetPx) { loaded ->
                    if (!active) return@loadBitmapAsync
                    if (loaded != null && !loaded.isRecycled) {
                        bitmap = loaded
                    } else if (attempt < retryDelaysMs.size) {
                        val next = Runnable { requestLoad(attempt + 1) }
                        retryRunnable = next
                        mainHandler.postDelayed(next, retryDelaysMs[attempt])
                    }
                }
            }
            requestLoad(0)

            onDispose {
                active = false
                retryRunnable?.let { mainHandler.removeCallbacks(it) }
                retryRunnable = null
            }
        }
    }

    val current = bitmap
    if (current != null && !current.isRecycled) {
        val imageBitmap = remember(current) { cachedImageBitmap(current) }
        Image(
            bitmap = imageBitmap,
            contentDescription = contentDescription,
            contentScale = ContentScale.Crop,
            modifier = modifier.size(size).clip(shape),
        )
    } else {
        Box(
            modifier = modifier
                .size(size)
                .clip(shape)
                .background(COUITheme.colorScheme.container4),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                painter = painterResource(placeholderRes),
                contentDescription = null,
                tint = COUITheme.colorScheme.labelSecondary,
                modifier = Modifier.size((size * 0.45f).coerceIn(14.dp, 24.dp)),
            )
        }
    }
}
