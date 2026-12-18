package com.auramusic.wiki.classic

import android.content.res.Configuration
import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.InlineTextContent
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.appendInlineContent
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.InterceptPlatformTextInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.PlatformTextInputInterceptor
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.Placeholder
import androidx.compose.ui.text.PlaceholderVerticalAlign
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.auramusic.wiki.classic.coui.couiFieldBorderColor
import com.auramusic.wiki.classic.coui.couiFieldBorderWidth
import io.github.suqi8.coui.kmp.basic.Icon
import io.github.suqi8.coui.kmp.basic.Text
import io.github.suqi8.coui.kmp.theme.COUITheme
import io.github.suqi8.coui.kmp.utils.CouiHapticEffect
import io.github.suqi8.coui.kmp.utils.rememberCouiHaptic
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

internal data class CouiCommentEmojiCatalogState(
    val cloudCatalog: Map<String, CommentEmojiRegistry.EmojiEntry>,
    val groups: List<CommentEmojiRegistry.EmojiGroup>,
    val loadingCloud: Boolean,
)

/**
 * 记住并后台刷新网易云官方评论表情目录（COUI 评论抽屉与固定评论编辑抽屉共用）。
 * 首帧同步读取内存/磁盘缓存，不阻塞主线程；随后在 IO 线程静默补齐/刷新完整元数据。
 */
@Composable
internal fun rememberCommentEmojiCatalog(active: Boolean): CouiCommentEmojiCatalogState {
    val context = LocalContext.current
    var cloudCatalog by remember {
        mutableStateOf<Map<String, CommentEmojiRegistry.EmojiEntry>>(
            CommentEmojiRegistry.peekCloudCatalog(context),
        )
    }
    var loadingCloud by remember { mutableStateOf(false) }

    LaunchedEffect(active) {
        if (!active) return@LaunchedEffect
        loadingCloud = cloudCatalog.isEmpty()
        val refreshed = withContext(Dispatchers.IO) {
            CommentEmojiRegistry.loadCloudCatalog(context, null)
        }
        if (refreshed.isNotEmpty()) {
            cloudCatalog = refreshed
        }
        loadingCloud = false
    }

    val groups = remember(cloudCatalog) {
        CommentEmojiRegistry.buildPickerGroups(cloudCatalog)
    }
    return CouiCommentEmojiCatalogState(
        cloudCatalog = cloudCatalog,
        groups = groups,
        loadingCloud = loadingCloud,
    )
}

/**
 * 支持网易云官方云端动态表情（严格仅来自 {@code <c0m_cvt>}）与经典内置小黄脸的 COUI 内联表情文本组件。
 *
 * <p>纯文本走零开销快路径直接渲染 COUI {@link Text}；仅当命中可解析表情时构建
 * {@code InlineTextContent} 并复用 {@link CoverLoader} 三级缓存按需解码，未命中缓存时降级为短码文本。
 * 经典 21×21 原图按清晰紧凑比例渲染，绝不使用外观不一致的系统 Emoji 替代。
 */
@Composable
internal fun CouiEmojiText(
    plainText: String,
    richContent: String,
    cloudCatalog: Map<String, CommentEmojiRegistry.EmojiEntry>,
    style: TextStyle,
    color: Color,
    modifier: Modifier = Modifier,
    prefix: String = "",
    maxLines: Int = Int.MAX_VALUE,
    overflow: TextOverflow = TextOverflow.Clip,
) {
    val hasCandidate = CommentEmojiRegistry.hasRenderableCandidate(richContent, plainText)
    if (!hasCandidate) {
        Text(
            text = prefix + plainText,
            style = style,
            color = color,
            maxLines = maxLines,
            overflow = overflow,
            modifier = modifier,
        )
        return
    }

    val segments = remember(richContent, plainText, cloudCatalog) {
        CommentEmojiRegistry.parseInlineSegments(richContent, plainText, cloudCatalog)
    }
    val hasEmoji = remember(segments) { segments.any { it.isEmoji } }
    if (!hasEmoji) {
        Text(
            text = prefix + plainText,
            style = style,
            color = color,
            maxLines = maxLines,
            overflow = overflow,
            modifier = modifier,
        )
        return
    }

    val fontSizeSp = if (style.fontSize.isSp) style.fontSize.value else 14f
    val cloudHeightSp = (fontSizeSp * 1.50f).coerceIn(20f, 30f)
    val classicHeightSp = (fontSizeSp * 1.34f).coerceIn(18f, 26f)
    val density = LocalDensity.current
    val verticalNudgePx = remember(fontSizeSp, density) {
        with(density) { (fontSizeSp * 0.08f).dp.toPx() }
    }
    val decodeTargetPx = remember(cloudHeightSp, density) {
        with(density) { cloudHeightSp.sp.toPx().toInt() }.coerceIn(64, 128)
    }

    val (annotated, inlineContent) = remember(
        segments,
        prefix,
        cloudHeightSp,
        classicHeightSp,
        verticalNudgePx,
        decodeTargetPx,
        color,
    ) {
        val inlineMap = LinkedHashMap<String, InlineTextContent>()
        val text = buildAnnotatedString {
            if (prefix.isNotEmpty()) {
                append(prefix)
            }
            segments.forEachIndexed { idx, seg ->
                if (!seg.isEmoji) {
                    append(seg.text)
                } else {
                    val key = "e_$idx"
                    appendInlineContent(key, seg.text)
                    val hSp = if (seg.isClassic) classicHeightSp else cloudHeightSp
                    val widthSp = hSp * seg.aspectRatio
                    inlineMap[key] = InlineTextContent(
                        placeholder = Placeholder(
                            width = (widthSp + 2f).sp,
                            height = hSp.sp,
                            placeholderVerticalAlign = PlaceholderVerticalAlign.TextCenter,
                        ),
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(horizontal = 1.dp)
                                .graphicsLayer { translationY = verticalNudgePx },
                            contentAlignment = Alignment.Center,
                        ) {
                            CouiEmojiBitmapImage(
                                url = seg.imageUrl,
                                fallbackText = seg.text,
                                targetPx = decodeTargetPx,
                                fallbackColor = color,
                                modifier = Modifier.fillMaxSize(),
                            )
                        }
                    }
                }
            }
        }
        text to inlineMap
    }

    BasicText(
        text = annotated,
        style = style.copy(color = color),
        inlineContent = inlineContent,
        maxLines = maxLines,
        overflow = overflow,
        modifier = modifier,
    )
}

private data class InlineInputEmojiSlot(
    val tStart: Int,
    val tEnd: Int,
    val bitmap: Bitmap?,
    val aspectRatio: Float,
    val isClassic: Boolean,
)

private data class TransformedEmojiDraft(
    val transformed: TransformedText,
    val slots: List<InlineInputEmojiSlot>,
)

/**
 * 在 COUI 矩形浮动标签输入框内直接原地渲染官方表情图片（对齐官方网易云评论输入框，零重复预览条）：
 * - 所有已缓存的云端（700×700）与经典官方表情图片均直接在输入框内联绘制，底层文本保持精确 {@code [名称]} 短码；
 * - 表情面板展开期间通过 {@link InterceptPlatformTextInput} 抑制软键盘弹出而不清除焦点，闪烁光标持续可见，
 *   点击表情直接在当前光标处插入；再次点击输入框自动收起表情面板并唤起软键盘；
 * - 系统输入法退格键删除表情短码末尾 {@code ]} 时，经 {@link CommentEmojiRegistry#resolveAtomicTextEdit}
 *   整枚原子删除，绝不残留残缺短码。
 */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
internal fun CouiEmojiRectTextField(
    value: TextFieldValue,
    onValueChange: (TextFieldValue) -> Unit,
    cloudCatalog: Map<String, CommentEmojiRegistry.EmojiEntry>,
    modifier: Modifier = Modifier,
    label: String = "",
    cornerRadius: Dp = 16.dp,
    enabled: Boolean = true,
    isError: Boolean = false,
    minLines: Int = 1,
    maxLines: Int = 4,
    suppressSoftKeyboard: Boolean = false,
    onRequestKeyboard: (() -> Unit)? = null,
    focusRequester: FocusRequester = remember { FocusRequester() },
    interactionSource: MutableInteractionSource = remember { MutableInteractionSource() },
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    keyboardActions: KeyboardActions = KeyboardActions.Default,
) {
    val colors = COUITheme.colorScheme
    val density = LocalDensity.current
    val isFocused by interactionSource.collectIsFocusedAsState()
    val hasFloatingLabel = label.isNotEmpty()
    val isLabelFloating = hasFloatingLabel && (isFocused || value.text.isNotEmpty())

    val borderWidth by animateDpAsState(
        targetValue = couiFieldBorderWidth(focused = isFocused, isError = isError, enabled = enabled),
        animationSpec = tween(durationMillis = 150),
        label = "emojiTfBorderW",
    )
    val borderColor by animateColorAsState(
        targetValue = couiFieldBorderColor(focused = isFocused, isError = isError, enabled = enabled),
        animationSpec = tween(durationMillis = 150),
        label = "emojiTfBorderC",
    )
    val cutoutFraction by animateFloatAsState(
        targetValue = if (isLabelFloating) 1f else 0f,
        animationSpec = tween(durationMillis = 150),
        label = "emojiTfCutout",
    )
    val labelTint by animateColorAsState(
        targetValue = when {
            !enabled -> colors.disable
            isError -> colors.error
            isFocused -> colors.primary
            else -> colors.labelSecondary
        },
        animationSpec = tween(durationMillis = 150),
        label = "emojiTfLabelC",
    )
    val errorFillAlpha by animateFloatAsState(
        targetValue = if (isError && enabled) (if (colors.isDark) 0.08f else 0.045f) else 0f,
        animationSpec = tween(durationMillis = 180),
        label = "emojiTfErrorFill",
    )

    val shakeOffsetPx = remember { Animatable(0f) }
    var prevError by remember { mutableStateOf(isError) }
    val shakeAmpPx = with(density) { 4.dp.toPx() }
    LaunchedEffect(isError) {
        if (isError && !prevError) {
            for (target in floatArrayOf(-shakeAmpPx, shakeAmpPx, -shakeAmpPx * 0.55f, shakeAmpPx * 0.55f, 0f)) {
                shakeOffsetPx.animateTo(target, tween(durationMillis = 48))
            }
        } else if (!isError) {
            shakeOffsetPx.snapTo(0f)
        }
        prevError = isError
    }

    val textStyle = COUITheme.textStyles.bodyL.copy(
        color = if (enabled) colors.labelPrimary else colors.disable,
        lineHeight = 24.sp,
    )
    val baseFontSizeSp = if (textStyle.fontSize.isSp) textStyle.fontSize.value else 16f
    val baseFontSizePx = with(density) { baseFontSizeSp.sp.toPx() }
    val floatingStyle = COUITheme.textStyles.bodyXS.copy(fontSize = 10.sp)
    val textMeasurer = rememberTextMeasurer()
    val floatingLabelWidthPx = remember(label, floatingStyle) {
        if (label.isEmpty()) 0f
        else textMeasurer.measure(text = label, style = floatingStyle, maxLines = 1).size.width.toFloat()
    }

    val decodeTargetPx = remember(density, baseFontSizeSp) {
        with(density) { (baseFontSizeSp * 1.6f).sp.toPx().toInt() }.coerceIn(64, 128)
    }
    val matches = remember(value.text, cloudCatalog) {
        CommentEmojiRegistry.findTokenMatches(value.text, cloudCatalog)
    }

    var bitmapRev by remember { mutableIntStateOf(0) }
    val failedUrls = remember { androidx.compose.runtime.mutableStateMapOf<String, Boolean>() }
    DisposableEffect(matches, decodeTargetPx) {
        var disposed = false
        val mainHandler = Handler(Looper.getMainLooper())
        val pendingRetries = ArrayList<Runnable>()
        val retryDelaysMs = longArrayOf(1200L, 2600L)
        val urls = LinkedHashSet<String>()
        for (m in matches) {
            val url = m.entry.imageUrl
            if (url.isNotEmpty()
                && CoverLoader.get().cachedBitmapOrFallback(url, decodeTargetPx) == null
                && CoverLoader.canLoad(url)
            ) {
                urls.add(url)
            }
        }
        fun loadEmojiUrl(url: String, attempt: Int) {
            if (disposed) return
            CoverLoader.get().loadBitmapAsync(url, decodeTargetPx) { loaded ->
                if (disposed) return@loadBitmapAsync
                if (loaded != null && !loaded.isRecycled) {
                    failedUrls.remove(url)
                    bitmapRev++
                } else if (attempt < retryDelaysMs.size) {
                    val next = Runnable { loadEmojiUrl(url, attempt + 1) }
                    pendingRetries.add(next)
                    mainHandler.postDelayed(next, retryDelaysMs[attempt])
                } else {
                    failedUrls[url] = true
                    bitmapRev++
                }
            }
        }
        for (url in urls) {
            loadEmojiUrl(url, 0)
        }
        onDispose {
            disposed = true
            for (r in pendingRetries) {
                mainHandler.removeCallbacks(r)
            }
            pendingRetries.clear()
        }
    }

    val accentColor = colors.primary
    val placeholderTint = colors.labelTertiary.copy(alpha = 0.22f)
    val draftTransform = remember(value.text, matches, decodeTargetPx, bitmapRev, accentColor, baseFontSizeSp) {
        buildInlineEmojiDraft(
            raw = value.text,
            matches = matches,
            decodeTargetPx = decodeTargetPx,
            baseFontSizeSp = baseFontSizeSp,
            accentColor = accentColor,
            failedUrls = failedUrls,
        )
    }
    val visualTransformation = remember(draftTransform, baseFontSizeSp) {
        VisualTransformation { original ->
            if (original.text == value.text) {
                draftTransform.transformed
            } else {
                buildInlineEmojiDraft(
                    raw = original.text,
                    matches = CommentEmojiRegistry.findTokenMatches(original.text, cloudCatalog),
                    decodeTargetPx = decodeTargetPx,
                    baseFontSizeSp = baseFontSizeSp,
                    accentColor = accentColor,
                    failedUrls = failedUrls,
                ).transformed
            }
        }
    }

    var textLayoutResult by remember { mutableStateOf<TextLayoutResult?>(null) }
    val scrollState = rememberScrollState()
    val cursorBrush = remember(isError, colors.error, colors.primary) {
        SolidColor(if (isError) colors.error else colors.primary)
    }

    val borderTopPx = with(density) { if (hasFloatingLabel) 6.dp.toPx() else 0f }
    val defaultStartPx = with(density) { 16.dp.toPx() }
    val cutoutPadPx = with(density) { 4.dp.toPx() }
    val cornerPx = with(density) { cornerRadius.toPx() }
    val errorTintColor = colors.error
    val minFieldHeight = (minLines * 24 + 24).dp
    val maxFieldHeight = (maxLines * 24 + 24).dp

    val keyboardController = LocalSoftwareKeyboardController.current
    val suppressState = rememberUpdatedState(suppressSoftKeyboard)
    val interceptor = remember {
        PlatformTextInputInterceptor { request, nextHandler ->
            if (suppressState.value) {
                snapshotFlow { suppressState.value }.first { !it }
            }
            nextHandler.startInputMethod(request)
        }
    }
    var wasSuppressed by remember { mutableStateOf(false) }
    LaunchedEffect(suppressSoftKeyboard) {
        if (suppressSoftKeyboard) {
            wasSuppressed = true
            keyboardController?.hide()
            focusRequester.requestFocus()
        } else if (wasSuppressed) {
            wasSuppressed = false
            focusRequester.requestFocus()
            keyboardController?.show()
        }
    }

    val tapToResumeImeModifier = if (suppressSoftKeyboard && onRequestKeyboard != null) {
        Modifier.pointerInput(suppressSoftKeyboard, onRequestKeyboard) {
            awaitEachGesture {
                awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                onRequestKeyboard()
            }
        }
    } else {
        Modifier
    }

    Box(
        modifier = modifier
            .graphicsLayer {
                if (shakeOffsetPx.value != 0f) {
                    translationX = shakeOffsetPx.value
                }
            }
            .drawBehind {
                val strokePx = borderWidth.toPx()
                val halfStroke = strokePx / 2f
                val top = borderTopPx + halfStroke
                val rectHeight = (size.height - borderTopPx - strokePx).coerceAtLeast(0f)
                val rectWidth = (size.width - strokePx).coerceAtLeast(0f)
                val cr = CornerRadius(cornerPx, cornerPx)
                if (errorFillAlpha > 0.002f) {
                    drawRoundRect(
                        color = errorTintColor.copy(alpha = errorFillAlpha),
                        topLeft = Offset(halfStroke, top),
                        size = Size(rectWidth, rectHeight),
                        cornerRadius = cr,
                    )
                }
                val drawBorder = {
                    drawRoundRect(
                        color = borderColor,
                        topLeft = Offset(halfStroke, top),
                        size = Size(rectWidth, rectHeight),
                        cornerRadius = cr,
                        style = Stroke(width = strokePx),
                    )
                }
                if (cutoutFraction > 0.01f && floatingLabelWidthPx > 0f) {
                    val halfSpan = (floatingLabelWidthPx / 2f + cutoutPadPx) * cutoutFraction
                    val mid = defaultStartPx + floatingLabelWidthPx / 2f
                    val cutLeft = (mid - halfSpan).coerceAtLeast(cornerPx * 0.45f)
                    val cutRight = (mid + halfSpan).coerceAtMost(size.width - cornerPx * 0.45f)
                    if (cutRight > cutLeft) {
                        clipRect(
                            left = cutLeft,
                            top = 0f,
                            right = cutRight,
                            bottom = borderTopPx + strokePx * 2.5f,
                            clipOp = ClipOp.Difference,
                        ) {
                            drawBorder()
                        }
                    } else {
                        drawBorder()
                    }
                } else {
                    drawBorder()
                }
            }
            .then(tapToResumeImeModifier),
    ) {
        if (hasFloatingLabel && isLabelFloating) {
            Text(
                text = label,
                style = floatingStyle,
                color = labelTint,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .padding(start = 16.dp, end = 16.dp)
                    .align(Alignment.TopStart),
            )
        }

        InterceptPlatformTextInput(interceptor = interceptor) {
            BasicTextField(
                value = value,
                onValueChange = { incoming ->
                    val resolved = if (incoming.composition == null) {
                        CommentEmojiRegistry.resolveAtomicTextEdit(
                            value.text,
                            value.selection.start,
                            value.selection.end,
                            incoming.text,
                            incoming.selection.start,
                            incoming.selection.end,
                            cloudCatalog,
                        )
                    } else {
                        null
                    }
                    if (resolved != null) {
                        onValueChange(
                            incoming.copy(
                                text = resolved.text,
                                selection = TextRange(resolved.cursor),
                                composition = null,
                            ),
                        )
                    } else {
                        onValueChange(incoming)
                    }
                },
                enabled = enabled,
                textStyle = textStyle,
                cursorBrush = cursorBrush,
                visualTransformation = visualTransformation,
                keyboardOptions = keyboardOptions,
                keyboardActions = keyboardActions,
                interactionSource = interactionSource,
                onTextLayout = { textLayoutResult = it },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = if (hasFloatingLabel) 6.dp else 0.dp)
                    .focusRequester(focusRequester),
                decorationBox = { innerTextField ->
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = minFieldHeight, max = maxFieldHeight)
                            .verticalScroll(scrollState)
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        contentAlignment = Alignment.TopStart,
                    ) {
                        if (value.text.isEmpty() && hasFloatingLabel && !isLabelFloating) {
                            Text(
                                text = label,
                                style = textStyle,
                                color = colors.labelTertiary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .drawWithContent {
                                    drawContent()
                                    val layout = textLayoutResult ?: return@drawWithContent
                                    val layoutTextLen = layout.layoutInput.text.length
                                    for (slot in draftTransform.slots) {
                                        val bmp = slot.bitmap
                                        if (bmp != null && bmp.isRecycled) continue
                                        if (slot.tStart < 0 || slot.tEnd > layoutTextLen || slot.tStart >= slot.tEnd) {
                                            continue
                                        }
                                        val firstBox = layout.getBoundingBox(slot.tStart)
                                        val lastBox = if (slot.tEnd - 1 > slot.tStart) {
                                            layout.getBoundingBox(slot.tEnd - 1)
                                        } else {
                                            firstBox
                                        }
                                        val sameLine = kotlin.math.abs(firstBox.top - lastBox.top) < 2f
                                        val boxLeft = firstBox.left
                                        val boxRight = if (sameLine) lastBox.right else firstBox.right
                                        val availW = (boxRight - boxLeft).coerceAtLeast(1f)
                                        val padPx = with(density) { 1.dp.toPx() }
                                        val maxDrawW = (availW - padPx * 2f).coerceAtLeast(1f)
                                        val desiredH = baseFontSizePx * if (slot.isClassic) 1.32f else 1.48f
                                        var drawH = desiredH
                                        var drawW = drawH * slot.aspectRatio
                                        if (drawW > maxDrawW) {
                                            drawW = maxDrawW
                                            drawH = (drawW / slot.aspectRatio).coerceAtLeast(1f)
                                        }
                                        val lineIdx = layout.getLineForOffset(slot.tStart)
                                        val baseline = layout.getLineBaseline(lineIdx)
                                        val opticalCenterY = baseline - baseFontSizePx * 0.31f
                                        val dx = (boxLeft + (availW - drawW) / 2f).roundToInt()
                                        val dy = (opticalCenterY - drawH / 2f).roundToInt()
                                        val dw = drawW.roundToInt().coerceAtLeast(1)
                                        val dh = drawH.roundToInt().coerceAtLeast(1)
                                        if (bmp != null) {
                                            drawImage(
                                                image = bmp.asImageBitmap(),
                                                dstOffset = IntOffset(dx, dy),
                                                dstSize = IntSize(dw, dh),
                                                filterQuality = FilterQuality.High,
                                            )
                                        } else {
                                            drawRoundRect(
                                                color = placeholderTint,
                                                topLeft = Offset(dx.toFloat(), dy.toFloat()),
                                                size = Size(dw.toFloat(), dh.toFloat()),
                                                cornerRadius = CornerRadius(dh * 0.35f, dh * 0.35f),
                                            )
                                        }
                                    }
                                },
                        ) {
                            innerTextField()
                        }
                    }
                },
            )
        }
    }
}

private fun buildInlineEmojiDraft(
    raw: String,
    matches: List<CommentEmojiRegistry.TokenMatch>,
    decodeTargetPx: Int,
    baseFontSizeSp: Float,
    accentColor: Color,
    failedUrls: Map<String, Boolean>,
): TransformedEmojiDraft {
    if (matches.isEmpty()) {
        return TransformedEmojiDraft(
            transformed = TransformedText(AnnotatedString(raw), OffsetMapping.Identity),
            slots = emptyList(),
        )
    }
    val origLen = raw.length
    val outBuilder = AnnotatedString.Builder(origLen)
    val o2t = IntArray(origLen + 1)
    val t2oList = ArrayList<Int>(origLen + 1)
    val slots = ArrayList<InlineInputEmojiSlot>(matches.size)
    var cursor = 0

    for (m in matches) {
        if (m.start > cursor) {
            for (i in cursor until m.start) {
                o2t[i] = outBuilder.length
                t2oList.add(i)
                outBuilder.append(raw[i])
            }
        }
        val url = m.entry.imageUrl
        val bmp = if (url.isNotEmpty()) {
            CoverLoader.get().cachedBitmapOrFallback(url, decodeTargetPx)
        } else {
            null
        }
        val canHoldImageSlot = (bmp != null && !bmp.isRecycled) ||
            (url.isNotEmpty() && CoverLoader.canLoad(url) && failedUrls[url] != true)
        if (canHoldImageSlot) {
            val aspect = m.entry.aspectRatio()
            val slotCount = aspect.roundToInt().coerceIn(1, 3)
            val targetHSp = baseFontSizeSp * if (m.entry.isClassic()) 1.32f else 1.48f
            val slotFontSp = ((targetHSp * aspect + 2f) / slotCount).coerceAtLeast(baseFontSizeSp).sp
            val tStart = outBuilder.length
            repeat(slotCount) {
                outBuilder.append('\u3000')
            }
            val tEnd = outBuilder.length
            outBuilder.addStyle(
                SpanStyle(color = Color.Transparent, fontSize = slotFontSp),
                tStart,
                tEnd,
            )
            o2t[m.start] = tStart
            for (i in (m.start + 1) until m.end) {
                o2t[i] = tEnd
            }
            t2oList.add(m.start)
            for (t in (tStart + 1) until tEnd) {
                t2oList.add(m.end)
            }
            slots.add(
                InlineInputEmojiSlot(
                    tStart = tStart,
                    tEnd = tEnd,
                    bitmap = if (bmp != null && !bmp.isRecycled) bmp else null,
                    aspectRatio = m.entry.aspectRatio(),
                    isClassic = m.entry.isClassic(),
                ),
            )
        } else {
            val tStart = outBuilder.length
            for (i in m.start until m.end) {
                o2t[i] = outBuilder.length
                t2oList.add(i)
                outBuilder.append(raw[i])
            }
            outBuilder.addStyle(
                SpanStyle(color = accentColor, fontWeight = FontWeight.Medium),
                tStart,
                outBuilder.length,
            )
        }
        cursor = m.end
    }
    if (cursor < origLen) {
        for (i in cursor until origLen) {
            o2t[i] = outBuilder.length
            t2oList.add(i)
            outBuilder.append(raw[i])
        }
    }
    val transLen = outBuilder.length
    o2t[origLen] = transLen
    t2oList.add(origLen)
    val t2o = IntArray(t2oList.size) { t2oList[it] }
    val mapping = object : OffsetMapping {
        override fun originalToTransformed(offset: Int): Int =
            o2t[offset.coerceIn(0, origLen)]

        override fun transformedToOriginal(offset: Int): Int =
            t2o[offset.coerceIn(0, transLen)]
    }
    return TransformedEmojiDraft(
        transformed = TransformedText(outBuilder.toAnnotatedString(), mapping),
        slots = slots,
    )
}

/** 表情面板开关胶囊按钮（COUI 风格，用于评论抽屉与固定评论编辑抽屉）。 */
@Composable
internal fun CouiEmojiToggleChip(
    expanded: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = COUITheme.colorScheme
    val bg = if (expanded) {
        colors.primary.copy(alpha = if (colors.isDark) 0.24f else 0.14f)
    } else {
        colors.container4
    }
    val fg = if (expanded) colors.primary else colors.labelSecondary
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(8.dp))
            .background(bg)
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Icon(
            painter = painterResource(R.drawable.ic_comment_emoji),
            contentDescription = stringResource(R.string.comment_emoji_toggle),
            tint = fg,
            modifier = Modifier.size(15.dp),
        )
        Text(
            text = stringResource(R.string.comment_emoji_toggle),
            style = COUITheme.textStyles.bodyXS.copy(
                fontWeight = if (expanded) FontWeight.SemiBold else FontWeight.Normal,
            ),
            color = fg,
        )
    }
}

/**
 * COUI 17 原生风格折叠式网易云官方表情面板（支持横竖屏自适应高度与列数）。
 *
 * <p>默认按官方 9.6.x 结构分组展示「小黄脸（700×700）」「云朵（700×700）」「经典（官方原图）」
 * 与「黑胶/特色」标签页，以及右侧原子退格键。
 */
@Composable
internal fun CouiCommentEmojiPicker(
    visible: Boolean,
    groups: List<CommentEmojiRegistry.EmojiGroup>,
    loadingCloud: Boolean,
    canBackspace: Boolean,
    onPick: (CommentEmojiRegistry.EmojiEntry) -> Unit,
    onBackspace: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = COUITheme.colorScheme
    val context = LocalContext.current
    val haptic = rememberCouiHaptic()
    val density = LocalDensity.current
    val config = LocalConfiguration.current
    val isLandscape = config.orientation == Configuration.ORIENTATION_LANDSCAPE ||
        config.screenHeightDp < 480

    fun fireTapHaptic() {
        if (AppearanceManager.hapticsEnabled(context) &&
            WikiPrefs.get(context).getBoolean(WikiPrefs.KEY_HAPTIC_SCENE_NAV, true)
        ) {
            haptic(CouiHapticEffect.Switch)
        }
    }

    var selectedGroupId by remember { mutableStateOf("") }
    LaunchedEffect(groups) {
        if (groups.isNotEmpty() && groups.none { it.id == selectedGroupId }) {
            selectedGroupId = groups.first().id
        }
    }
    val activeGroup = groups.firstOrNull { it.id == selectedGroupId } ?: groups.firstOrNull()
    val cellTargetPx = remember(density) {
        with(density) { 42.dp.toPx().toInt() }.coerceIn(64, 160)
    }
    val gridState = rememberLazyGridState()
    LaunchedEffect(activeGroup?.id) {
        gridState.scrollToItem(0)
    }

    // 展开面板时后台预热当前分组前两屏缩略图（含官方 700×700 与经典原图）
    LaunchedEffect(visible, activeGroup?.id, activeGroup?.items?.size) {
        if (!visible || activeGroup == null) return@LaunchedEffect
        val preloadCount = minOf(activeGroup.items.size, activeGroup.spanCount * 4)
        for (i in 0 until preloadCount) {
            val url = activeGroup.items[i].imageUrl
            if (url.isNotEmpty() && CoverLoader.get().cachedBitmap(url, cellTargetPx) == null) {
                CoverLoader.get().loadBitmapAsync(url, cellTargetPx) {}
            }
        }
    }

    AnimatedVisibility(
        visible = visible && activeGroup != null,
        enter = expandVertically(spring(dampingRatio = 0.86f, stiffness = 360f)) + fadeIn(tween(160)),
        exit = shrinkVertically(tween(150)) + fadeOut(tween(120)),
        modifier = modifier,
    ) {
        val group = activeGroup ?: return@AnimatedVisibility
        val effectiveColumns = if (isLandscape) (group.spanCount + 3).coerceAtMost(10) else group.spanCount
        val gridHeight = if (isLandscape) 124.dp else 196.dp
        val isClassicGroup = group.id == "classic"

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 8.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(colors.backgroundElevatedWithCard)
                .padding(horizontal = 10.dp, vertical = 8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    groups.forEach { tab ->
                        val selected = tab.id == group.id
                        Text(
                            text = tab.title,
                            style = COUITheme.textStyles.bodyXS.copy(
                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                            ),
                            color = if (selected) colors.primary else colors.labelSecondary,
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .background(
                                    if (selected) {
                                        colors.primary.copy(alpha = if (colors.isDark) 0.22f else 0.12f)
                                    } else {
                                        colors.container4
                                    },
                                )
                                .clickable {
                                    fireTapHaptic()
                                    selectedGroupId = tab.id
                                }
                                .padding(horizontal = 10.dp, vertical = 5.dp),
                        )
                    }
                }
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .background(colors.container4)
                        .clickable(enabled = canBackspace) {
                            fireTapHaptic()
                            onBackspace()
                        }
                        .padding(horizontal = 9.dp, vertical = 5.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_comment_backspace),
                        contentDescription = stringResource(R.string.comment_emoji_backspace),
                        tint = if (canBackspace) colors.labelPrimary else colors.disable,
                        modifier = Modifier.size(16.dp),
                    )
                }
            }

            if (loadingCloud && groups.size <= 1) {
                Spacer(Modifier.height(6.dp))
                Text(
                    text = stringResource(R.string.comment_emoji_loading_cloud),
                    style = COUITheme.textStyles.bodyXS,
                    color = colors.labelTertiary,
                )
            } else if (group.vipHint) {
                Spacer(Modifier.height(6.dp))
                Text(
                    text = stringResource(R.string.comment_emoji_vip_hint),
                    style = COUITheme.textStyles.bodyXS,
                    color = colors.labelTertiary,
                )
            }

            Spacer(Modifier.height(6.dp))

            LazyVerticalGrid(
                state = gridState,
                columns = GridCells.Fixed(effectiveColumns),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(gridHeight),
                contentPadding = PaddingValues(vertical = 2.dp),
                horizontalArrangement = Arrangement.spacedBy(2.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                items(
                    items = group.items,
                    key = { "${group.id}_${it.name}_${it.picId}" },
                ) { entry ->
                    val cellHeight = if (group.spanCount >= 7) 40.dp else 44.dp
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(cellHeight)
                            .clip(RoundedCornerShape(10.dp))
                            .clickable {
                                fireTapHaptic()
                                onPick(entry)
                            }
                            .padding(if (isClassicGroup) 8.dp else if (group.spanCount >= 7) 4.dp else 3.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        CouiEmojiBitmapImage(
                            url = entry.imageUrl,
                            fallbackText = entry.name,
                            targetPx = cellTargetPx,
                            fallbackColor = colors.labelSecondary,
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun CouiEmojiBitmapImage(
    url: String,
    fallbackText: String,
    targetPx: Int,
    fallbackColor: Color,
    modifier: Modifier = Modifier,
) {
    var bitmap by remember(url, targetPx) {
        mutableStateOf<Bitmap?>(CoverLoader.get().cachedBitmapOrFallback(url, targetPx))
    }
    if (bitmap == null && url.isNotEmpty() && CoverLoader.canLoad(url)) {
        DisposableEffect(url, targetPx) {
            var disposed = false
            var retryRunnable: Runnable? = null
            val retryDelaysMs = longArrayOf(1200L, 2600L)
            val mainHandler = Handler(Looper.getMainLooper())

            fun requestEmoji(attempt: Int) {
                if (disposed) return
                CoverLoader.get().loadBitmapAsync(url, targetPx) { loaded ->
                    if (disposed) return@loadBitmapAsync
                    if (loaded != null && !loaded.isRecycled) {
                        bitmap = loaded
                    } else if (attempt < retryDelaysMs.size) {
                        val next = Runnable { requestEmoji(attempt + 1) }
                        retryRunnable = next
                        mainHandler.postDelayed(next, retryDelaysMs[attempt])
                    }
                }
            }
            requestEmoji(0)

            onDispose {
                disposed = true
                retryRunnable?.let { mainHandler.removeCallbacks(it) }
                retryRunnable = null
            }
        }
    }
    val bmp = bitmap
    if (bmp != null && !bmp.isRecycled) {
        Image(
            bitmap = bmp.asImageBitmap(),
            contentDescription = fallbackText,
            contentScale = ContentScale.Fit,
            filterQuality = FilterQuality.High,
            modifier = modifier,
        )
    } else {
        Text(
            text = fallbackText,
            style = COUITheme.textStyles.bodyXS.copy(fontSize = 10.sp),
            color = fallbackColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
