package com.auramusic.wiki.classic

import android.graphics.Bitmap
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.graphics.Typeface
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.Image
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Debug-only Compose 视觉与动效实验室（纯模拟数据，零真实账号写入与网络依赖）。
 * 位于 app/src/debug/，Release 构建完全不包含本文件与清单声明。
 */
class AnnualVisualLabActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val initialDemo = when (intent?.getStringExtra("lab_demo")?.uppercase()) {
            "B" -> LabDemo.ARTWORK_GALLERY
            "C" -> LabDemo.DYNAMIC_ARTWORK
            "D" -> LabDemo.EDITORIAL_BENTO
            "E" -> LabDemo.CHART_GALLERY
            else -> LabDemo.POSTER_EDITOR
        }
        val autoExportPng = intent?.getBooleanExtra("auto_export_png", false) == true
        setContent {
            MaterialTheme {
                VisualLabRoot(
                    initialDemo = initialDemo,
                    autoExportPng = autoExportPng,
                    onBack = { finish() },
                )
            }
        }
    }
}

private enum class LabDemo(val code: String, val label: String) {
    POSTER_EDITOR("A", "A 海报编辑"),
    ARTWORK_GALLERY("B", "B 作品画廊"),
    DYNAMIC_ARTWORK("C", "C 动态底纹"),
    EDITORIAL_BENTO("D", "D 杂志版式"),
    CHART_GALLERY("E", "E 图表陈列"),
}

private enum class PosterAspect(val label: String, val ratio: Float) {
    STORY_9_16("9:16", 9f / 16f),
    SQUARE_1_1("1:1", 1f),
    PHOTO_3_2("3:2", 3f / 2f),
    WIDE_16_9("16:9", 16f / 9f),
}

private const val LAB_AGSL_SRC = """
uniform float2 uRes;
uniform float uTime;
uniform float4 uColorA;
uniform float4 uColorB;
uniform float4 uAccent;

half4 main(float2 fragCoord) {
    float2 uv = fragCoord / max(uRes, float2(1.0));
    float w1 = sin(uv.x * 4.2 + uTime * 0.50) * 0.11;
    float w2 = cos(uv.y * 3.6 - uTime * 0.38) * 0.11;
    float band = smoothstep(0.10, 0.90, uv.y + w1 + w2);
    half4 base = mix(half4(uColorA), half4(uColorB), half(band));
    float glowDist = length(uv - float2(0.74 + sin(uTime * 0.3) * 0.08, 0.28 + cos(uTime * 0.25) * 0.06));
    float glow = smoothstep(0.62, 0.04, glowDist) * 0.34;
    float contour = abs(fract((uv.y + w1 * 0.85) * 6.5) - 0.5);
    float line = smoothstep(0.472, 0.50, contour) * 0.16;
    return base + half4(uAccent) * half(glow) + half4(line, line, line, 0.0);
}
"""

private val LabBg = Color(0xFF0D1117)
private val LabCard = Color(0xFF161C26)
private val LabCardAlt = Color(0xFF1E2633)
private val LabPrimary = Color(0xFF3CE0C8)
private val LabGold = Color(0xFFF2B65A)
private val LabViolet = Color(0xFFA78BFA)
private val LabRose = Color(0xFFF472B6)
private val LabMuted = Color(0xFF93A1B5)

@Composable
private fun VisualLabRoot(initialDemo: LabDemo, autoExportPng: Boolean, onBack: () -> Unit) {
    var activeDemo by remember { mutableStateOf(initialDemo) }
    var reduceMotion by remember { mutableStateOf(false) }
    var isLifecycleActive by remember { mutableStateOf(true) }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> isLifecycleActive = true
                Lifecycle.Event.ON_PAUSE, Lifecycle.Event.ON_STOP -> isLifecycleActive = false
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val motionEnabled = !reduceMotion && isLifecycleActive

    Surface(modifier = Modifier.fillMaxSize(), color = LabBg) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .padding(horizontal = 16.dp, vertical = 12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "DEBUG VISUAL LAB · 社区技术原型验证",
                        color = LabPrimary,
                        fontSize = 10.sp,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        text = "年报视觉与动效实验室",
                        color = Color.White,
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Black,
                    )
                }
                Text(
                    text = "关闭",
                    color = LabMuted,
                    fontSize = 12.sp,
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .background(LabCard)
                        .border(1.dp, Color.White.copy(alpha = 0.08f), RoundedCornerShape(10.dp))
                        .clickable { onBack() }
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                )
            }

            Spacer(modifier = Modifier.height(8.dp))

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(LabCard)
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "减少动态效果（Reduce Motion）",
                        color = Color.White,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        text = if (motionEnabled) "动画运行中 · 后台自动停帧已就绪" else "已冻结动画 · 零连续帧消耗",
                        color = LabMuted,
                        fontSize = 10.sp,
                    )
                }
                Switch(checked = reduceMotion, onCheckedChange = { reduceMotion = it })
            }

            Spacer(modifier = Modifier.height(8.dp))

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                LabDemo.entries.forEach { d ->
                    val sel = activeDemo == d
                    Text(
                        text = d.label,
                        color = if (sel) Color(0xFF0A1216) else Color.White,
                        fontWeight = if (sel) FontWeight.Bold else FontWeight.Medium,
                        fontSize = 12.sp,
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .background(if (sel) LabPrimary else LabCard)
                            .border(
                                1.dp,
                                if (sel) LabPrimary else Color.White.copy(alpha = 0.10f),
                                RoundedCornerShape(999.dp),
                            )
                            .clickable { activeDemo = d }
                            .padding(horizontal = 12.dp, vertical = 7.dp),
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                AnimatedContent(
                    targetState = activeDemo,
                    transitionSpec = {
                        fadeIn(tween(if (motionEnabled) 220 else 0)) togetherWith
                            fadeOut(tween(if (motionEnabled) 160 else 0))
                    },
                    label = "labDemoSwitch",
                ) { demo ->
                    when (demo) {
                        LabDemo.POSTER_EDITOR -> DemoPosterEditor(motionEnabled)
                        LabDemo.ARTWORK_GALLERY -> DemoArtworkGallery(motionEnabled)
                        LabDemo.DYNAMIC_ARTWORK -> DemoDynamicArtwork(motionEnabled, isLifecycleActive)
                        LabDemo.EDITORIAL_BENTO -> DemoEditorialBento(motionEnabled, autoExportPng)
                        LabDemo.CHART_GALLERY -> DemoChartGallery(motionEnabled)
                    }
                }
            }
        }
    }
}

@Composable
private fun DemoPosterEditor(motionEnabled: Boolean) {
    var editing by remember { mutableStateOf(false) }
    var fullscreen by remember { mutableStateOf(false) }
    var aspectEnum by remember { mutableStateOf(PosterAspect.STORY_9_16) }
    var themeIdx by remember { mutableIntStateOf(0) }
    var inspectorTab by remember { mutableIntStateOf(0) }
    var showAudit by remember { mutableStateOf(true) }
    var showYunbei by remember { mutableStateOf(true) }

    val themes = listOf(
        Triple("青碧档案", Color(0xFF132A38), LabPrimary),
        Triple("琥珀黑胶", Color(0xFF2D2014), LabGold),
        Triple("星夜声纹", Color(0xFF1E1833), LabViolet),
    )
    val (themeName, bgCol, accentCol) = themes[themeIdx]

    val animBg by animateColorAsState(bgCol, tween(if (motionEnabled) 320 else 0), label = "aBg")
    val animAccent by animateColorAsState(accentCol, tween(if (motionEnabled) 320 else 0), label = "aAcc")
    val animRatio by animateFloatAsState(
        targetValue = aspectEnum.ratio,
        animationSpec = if (motionEnabled) {
            spring(dampingRatio = 0.82f, stiffness = Spring.StiffnessMediumLow)
        } else {
            tween(0)
        },
        label = "aRatio",
    )
    val posterMaxHeight by animateDpAsState(
        targetValue = when {
            fullscreen -> 460.dp
            editing && aspectEnum == PosterAspect.STORY_9_16 -> 218.dp
            editing -> 168.dp
            aspectEnum == PosterAspect.STORY_9_16 -> 346.dp
            aspectEnum == PosterAspect.SQUARE_1_1 -> 286.dp
            else -> 214.dp
        },
        animationSpec = if (motionEnabled) {
            spring(dampingRatio = 0.84f, stiffness = Spring.StiffnessMediumLow)
        } else {
            tween(0)
        },
        label = "aHeight",
    )

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = "来源参考：ComposePlayground (settleSpring/Morph) + 原生 SharedTransition",
            color = LabMuted,
            fontSize = 11.sp,
            modifier = Modifier.fillMaxWidth(),
        )

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(20.dp))
                .background(Color(0xFF0A0E14))
                .border(1.dp, Color.White.copy(alpha = 0.08f), RoundedCornerShape(20.dp))
                .padding(vertical = 14.dp, horizontal = 12.dp),
            contentAlignment = Alignment.Center,
        ) {
            Box(
                modifier = Modifier
                    .height(posterMaxHeight)
                    .aspectRatio(animRatio, matchHeightConstraintsFirst = animRatio <= 1f)
                    .clip(RoundedCornerShape(20.dp))
                    .background(Brush.verticalGradient(listOf(animBg, Color(0xFF0E131B))))
                    .border(1.2.dp, animAccent.copy(alpha = 0.6f), RoundedCornerShape(20.dp))
                    .clickable { fullscreen = !fullscreen }
                    .padding(14.dp),
            ) {
                if (aspectEnum == PosterAspect.PHOTO_3_2 || aspectEnum == PosterAspect.WIDE_16_9) {
                    Row(
                        modifier = Modifier.fillMaxSize(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1.2f), verticalArrangement = Arrangement.SpaceBetween) {
                            Text(
                                "2026 ANNUAL ARCHIVE · ${aspectEnum.label}",
                                color = animAccent,
                                fontSize = 9.sp,
                                fontFamily = FontFamily.Monospace,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Spacer(Modifier.height(6.dp))
                            Text("3,970", color = Color.White, fontSize = 28.sp, fontWeight = FontWeight.Black)
                            Text("年度曲库共建总记录", color = Color.White.copy(alpha = 0.72f), fontSize = 11.sp)
                        }
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            if (showAudit) MiniMetricPill("综合采纳率", "90.9%", animAccent)
                            if (showYunbei) MiniMetricPill("年度云贝奖励", "+61,100", LabGold)
                        }
                    }
                } else {
                    Column(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.SpaceBetween) {
                        Column {
                            Text(
                                "2026 ANNUAL ARCHIVE · ${aspectEnum.label}",
                                color = animAccent,
                                fontSize = 9.sp,
                                fontFamily = FontFamily.Monospace,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = "云小编年度共建档案",
                                color = Color.White,
                                fontSize = if (editing) 13.sp else 16.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                            )
                        }
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(
                                "3,970",
                                color = Color.White,
                                fontSize = if (editing) 26.sp else 34.sp,
                                fontWeight = FontWeight.Black,
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                if (showAudit) MiniMetricPill("采纳率", "90.9%", animAccent, Modifier.weight(1f))
                                if (showYunbei) MiniMetricPill("云贝", "+61,100", LabGold, Modifier.weight(1f))
                            }
                        }
                    }
                }
            }
        }

        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            PosterAspect.entries.forEach { a ->
                LabPill(
                    text = a.label,
                    selected = aspectEnum == a,
                    modifier = Modifier.weight(1f),
                ) { aspectEnum = a }
            }
        }

        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            LabPill(
                text = if (editing) "收起停靠栏" else "展开编辑停靠",
                selected = editing,
                modifier = Modifier.weight(1.2f),
            ) {
                editing = !editing
                if (editing) fullscreen = false
            }
            LabPill(
                text = if (fullscreen) "退出全屏预览" else "全屏预览",
                selected = fullscreen,
                modifier = Modifier.weight(1f),
            ) {
                fullscreen = !fullscreen
                if (fullscreen) editing = false
            }
        }

        AnimatedVisibility(
            visible = editing,
            enter = fadeIn(tween(if (motionEnabled) 220 else 0)) + expandVertically(),
            exit = fadeOut(tween(if (motionEnabled) 160 else 0)) + shrinkVertically(),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp))
                    .background(LabCard)
                    .border(1.dp, Color.White.copy(alpha = 0.08f), RoundedCornerShape(18.dp))
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("主题配色", "模块开关").forEachIndexed { idx, title ->
                        LabPill(title, inspectorTab == idx, Modifier.weight(1f)) { inspectorTab = idx }
                    }
                }
                if (inspectorTab == 0) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        themes.forEachIndexed { idx, (name, _, color) ->
                            LabPill(name, themeIdx == idx, Modifier.weight(1f), activeColor = color) {
                                themeIdx = idx
                            }
                        }
                    }
                    Text(
                        text = "当前：$themeName · 停靠状态下海报保持 100% 实时可见，切换比例与配色零闪烁。",
                        color = LabMuted,
                        fontSize = 11.sp,
                    )
                } else {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        LabPill("审核采纳率", showAudit, Modifier.weight(1f)) { showAudit = !showAudit }
                        LabPill("年度云贝奖励", showYunbei, Modifier.weight(1f), activeColor = LabGold) {
                            showYunbei = !showYunbei
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(16.dp))
    }
}

@Composable
private fun MiniMetricPill(label: String, value: String, accent: Color, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(Color.White.copy(alpha = 0.08f))
            .padding(horizontal = 8.dp, vertical = 5.dp),
    ) {
        Text(label, color = Color.White.copy(alpha = 0.65f), fontSize = 9.sp, maxLines = 1)
        Text(value, color = accent, fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1)
    }
}

private data class MockWorkItem(
    val id: Int,
    val title: String,
    val artist: String,
    val category: String,
    val edits: Int,
    val colorA: Color,
    val colorB: Color,
)

private fun buildProceduralCoverBitmap(item: MockWorkItem): ImageBitmap {
    val size = 256
    val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
    val c = android.graphics.Canvas(bmp)
    val p = Paint(Paint.ANTI_ALIAS_FLAG)
    p.shader = LinearGradient(
        0f, 0f, size.toFloat(), size.toFloat(),
        item.colorA.toArgb(), item.colorB.toArgb(), Shader.TileMode.CLAMP,
    )
    c.drawRect(0f, 0f, size.toFloat(), size.toFloat(), p)
    p.shader = null
    // Subtle vinyl disc & label motif
    p.color = 0x38000000
    c.drawCircle(size * 0.56f, size * 0.52f, size * 0.36f, p)
    p.style = Paint.Style.STROKE
    p.strokeWidth = 2f
    p.color = 0x44FFFFFF
    c.drawCircle(size * 0.56f, size * 0.52f, size * 0.28f, p)
    c.drawCircle(size * 0.56f, size * 0.52f, size * 0.19f, p)
    p.style = Paint.Style.FILL
    p.color = 0xAAFFFFFF.toInt()
    c.drawCircle(size * 0.56f, size * 0.52f, size * 0.08f, p)
    p.color = 0xE6FFFFFF.toInt()
    p.textSize = 22f
    p.typeface = Typeface.MONOSPACE
    p.isFakeBoldText = true
    c.drawText(item.title.take(10), 16f, size - 20f, p)
    return bmp.asImageBitmap()
}

@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
private fun DemoArtworkGallery(motionEnabled: Boolean) {
    val works = remember {
        listOf(
            MockWorkItem(1, "Magic Mirror", "Desx / Zef Parisoto", "歌词", 7, Color(0xFF0F766E), Color(0xFF38BDF8)),
            MockWorkItem(2, "Wings of Fire", "A.R. Rahman", "封面", 5, Color(0xFF7C2D12), Color(0xFFF59E0B)),
            MockWorkItem(3, "Nocturne 09", "Nujabes", "歌词", 6, Color(0xFF312E81), Color(0xFFA78BFA)),
            MockWorkItem(4, "Neon Drift", "Mili", "专辑信息", 4, Color(0xFF831843), Color(0xFFF472B6)),
            MockWorkItem(5, "Glass Harbor", "Lamp", "封面", 8, Color(0xFF1E3A8A), Color(0xFF34D399)),
            MockWorkItem(6, "Velvet Echo", "Sakanaction", "歌词", 3, Color(0xFF4C1D95), Color(0xFF60A5FA)),
            MockWorkItem(7, "Solaris Tape", "Boards of Canada", "专辑信息", 5, Color(0xFF78350F), Color(0xFFFBBF24)),
            MockWorkItem(8, "Paper Satellite", "Yorushika", "歌词", 9, Color(0xFF065F46), Color(0xFF2DD4BF)),
            MockWorkItem(9, "Midnight Vinyl", "Tatsuro Yamashita", "封面", 6, Color(0xFF1E1B4B), Color(0xFFC084FC)),
            MockWorkItem(10, "Cobalt Rain", "toe", "专辑信息", 4, Color(0xFF0C4A6E), Color(0xFF38BDF8)),
            MockWorkItem(11, "Afterglow", "TK from 凛として時雨", "歌词", 7, Color(0xFF7F1D1D), Color(0xFFFB7185)),
            MockWorkItem(12, "Horizon Pulse", "Tycho", "封面", 5, Color(0xFF14532D), Color(0xFF4ADE80)),
        )
    }
    // Single-decode in-memory Bitmap cache: each cover decoded once, zero re-download / zero flicker
    val coverCache = remember(works) { works.associate { it.id to buildProceduralCoverBitmap(it) } }
    val categories = listOf("全部", "歌词", "封面", "专辑信息")
    var selectedCategory by remember { mutableStateOf("全部") }
    var multiSelectMode by remember { mutableStateOf(false) }
    val selectedIds = remember { mutableStateListOf(1, 5, 8) }
    var focusedWork by remember { mutableStateOf<MockWorkItem?>(null) }
    val gridState = rememberLazyGridState()

    val filteredWorks = remember(selectedCategory) {
        if (selectedCategory == "全部") works else works.filter { it.category == selectedCategory }
    }

    Column(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = "原生 SharedTransitionLayout · Bitmap 缓存 ${coverCache.size} 张 · 重复解码 0 · 已选 ${selectedIds.size}",
            color = LabMuted,
            fontSize = 11.sp,
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            categories.forEach { cat ->
                LabPill(cat, selectedCategory == cat) { selectedCategory = cat }
            }
            Spacer(Modifier.weight(1f))
            LabPill(
                text = if (multiSelectMode) "完成(${selectedIds.size})" else "多选",
                selected = multiSelectMode,
                activeColor = LabGold,
            ) { multiSelectMode = !multiSelectMode }
        }

        SharedTransitionLayout(modifier = Modifier.weight(1f).fillMaxWidth()) {
            AnimatedContent(
                targetState = focusedWork,
                transitionSpec = {
                    fadeIn(tween(if (motionEnabled) 240 else 0)) togetherWith
                        fadeOut(tween(if (motionEnabled) 180 else 0))
                },
                label = "galleryZoom",
            ) { detail ->
                if (detail == null) {
                    LazyVerticalGrid(
                        columns = GridCells.Fixed(3),
                        state = gridState,
                        contentPadding = PaddingValues(bottom = 20.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxSize(),
                    ) {
                        items(filteredWorks, key = { it.id }) { item ->
                            val isSelected = item.id in selectedIds
                            val borderColor by animateColorAsState(
                                targetValue = if (isSelected) LabPrimary else Color.White.copy(alpha = 0.08f),
                                animationSpec = tween(if (motionEnabled) 180 else 0),
                                label = "selBorder",
                            )
                            Column(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(LabCard)
                                    .border(if (isSelected) 1.5.dp else 1.dp, borderColor, RoundedCornerShape(14.dp))
                                    .clickable {
                                        if (multiSelectMode) {
                                            if (isSelected) selectedIds.remove(item.id) else selectedIds.add(item.id)
                                        } else {
                                            focusedWork = item
                                        }
                                    }
                                    .padding(6.dp),
                            ) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .aspectRatio(1f)
                                        .sharedElement(
                                            rememberSharedContentState(key = "work_${item.id}"),
                                            animatedVisibilityScope = this@AnimatedContent,
                                        )
                                        .clip(RoundedCornerShape(10.dp)),
                                ) {
                                    coverCache[item.id]?.let { bmp ->
                                        Image(
                                            bitmap = bmp,
                                            contentDescription = item.title,
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier.fillMaxSize(),
                                        )
                                    }
                                    Text(
                                        text = "#%02d".format(item.id),
                                        color = Color.White.copy(alpha = 0.9f),
                                        fontSize = 10.sp,
                                        fontFamily = FontFamily.Monospace,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier.align(Alignment.TopStart).padding(6.dp),
                                    )
                                    if (isSelected) {
                                        Box(
                                            modifier = Modifier
                                                .align(Alignment.TopEnd)
                                                .padding(5.dp)
                                                .size(18.dp)
                                                .clip(CircleShape)
                                                .background(LabPrimary),
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            Text("✓", color = Color(0xFF0A1216), fontSize = 10.sp, fontWeight = FontWeight.Black)
                                        }
                                    }
                                    Text(
                                        text = "${item.edits}次",
                                        color = Color.White,
                                        fontSize = 9.sp,
                                        modifier = Modifier
                                            .align(Alignment.BottomEnd)
                                            .padding(5.dp)
                                            .clip(RoundedCornerShape(6.dp))
                                            .background(Color.Black.copy(alpha = 0.45f))
                                            .padding(horizontal = 5.dp, vertical = 2.dp),
                                    )
                                }
                                Spacer(Modifier.height(5.dp))
                                Text(
                                    text = item.title,
                                    color = Color.White,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = item.category,
                                    color = LabMuted,
                                    fontSize = 9.sp,
                                    maxLines = 1,
                                )
                            }
                        }
                    }
                } else {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .clip(RoundedCornerShape(22.dp))
                            .background(LabCard)
                            .border(1.dp, LabPrimary.copy(alpha = 0.35f), RoundedCornerShape(22.dp))
                            .clickable { focusedWork = null }
                            .padding(18.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                    ) {
                        Box(
                            modifier = Modifier
                                .size(210.dp)
                                .sharedElement(
                                    rememberSharedContentState(key = "work_${detail.id}"),
                                    animatedVisibilityScope = this@AnimatedContent,
                                )
                                .clip(RoundedCornerShape(24.dp)),
                            contentAlignment = Alignment.BottomStart,
                        ) {
                            coverCache[detail.id]?.let { bmp ->
                                Image(
                                    bitmap = bmp,
                                    contentDescription = detail.title,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize(),
                                )
                            }
                            Text(
                                text = "ARCHIVE #%02d".format(detail.id),
                                color = Color.White.copy(alpha = 0.9f),
                                fontSize = 11.sp,
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(14.dp),
                            )
                        }
                        Spacer(Modifier.height(14.dp))
                        Text(detail.title, color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Black)
                        Text("${detail.artist} · ${detail.category} · 共建 ${detail.edits} 次", color = LabMuted, fontSize = 12.sp)
                        Spacer(Modifier.height(12.dp))
                        LabPill("返回 3 列网格（保留滚动位置）", selected = true) { focusedWork = null }
                    }
                }
            }
        }
    }
}

@Composable
private fun DemoDynamicArtwork(motionEnabled: Boolean, isLifecycleActive: Boolean) {
    var forceBrushFallback by remember { mutableStateOf(false) }
    var particlesEnabled by remember { mutableStateOf(true) }
    var paletteIdx by remember { mutableIntStateOf(0) }

    val palettes = listOf(
        Triple("青碧曲库", Color(0xFF0E2938), LabPrimary),
        Triple("琥珀黑胶", Color(0xFF311F12), LabGold),
        Triple("星夜声纹", Color(0xFF1D1736), LabViolet),
    )
    val (_, baseColor, accentColor) = palettes[paletteIdx]
    val animBase by animateColorAsState(baseColor, tween(if (motionEnabled) 360 else 0), label = "cBase")
    val animAccent by animateColorAsState(accentColor, tween(if (motionEnabled) 360 else 0), label = "cAcc")

    val phase = if (motionEnabled) {
        val inf = rememberInfiniteTransition(label = "cPhase")
        inf.animateFloat(
            initialValue = 0f,
            targetValue = (2.0 * PI).toFloat(),
            animationSpec = infiniteRepeatable(tween(9000, easing = LinearEasing), RepeatMode.Restart),
            label = "cPhaseVal",
        ).value
    } else {
        1.15f
    }

    val isApi33 = Build.VERSION.SDK_INT >= 33
    val shader = remember(isApi33) {
        if (isApi33) runCatching { RuntimeShader(LAB_AGSL_SRC) }.getOrNull() else null
    }
    val useAgsl = isApi33 && shader != null && !forceBrushFallback

    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(
            text = "来源参考：Shady (AGSL) + Pear-Wall (封面取色/后台停帧) + ParticleEmitter (低负载星尘)",
            color = LabMuted,
            fontSize = 11.sp,
        )

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(260.dp)
                .clip(RoundedCornerShape(22.dp))
                .border(1.dp, animAccent.copy(alpha = 0.4f), RoundedCornerShape(22.dp))
                .drawWithCache {
                    val particleCount = 18
                    val fallbackBrush = Brush.radialGradient(
                        colors = listOf(animAccent.copy(alpha = 0.34f), animBase, Color(0xFF0D1117)),
                        center = Offset(size.width * 0.72f, size.height * 0.30f),
                        radius = size.maxDimension * 0.85f,
                    )
                    val contourPath = Path()
                    onDrawBehind {
                        if (useAgsl && Build.VERSION.SDK_INT >= 33) {
                            shader.setFloatUniform("uRes", size.width, size.height)
                            shader.setFloatUniform("uTime", phase)
                            shader.setFloatUniform("uColorA", animBase.red, animBase.green, animBase.blue, 1f)
                            shader.setFloatUniform("uColorB", 0.05f, 0.07f, 0.11f, 1f)
                            shader.setFloatUniform("uAccent", animAccent.red, animAccent.green, animAccent.blue, 1f)
                            drawRect(brush = ShaderBrush(shader))
                        } else {
                            drawRect(brush = fallbackBrush)
                            for (band in 1..5) {
                                contourPath.reset()
                                val yBase = size.height * (band / 6f)
                                contourPath.moveTo(0f, yBase)
                                for (step in 1..16) {
                                    val x = size.width * (step / 16f)
                                    val wave = sin(step * 0.65f + phase * 0.6f + band) * 10.dp.toPx()
                                    contourPath.lineTo(x, yBase + wave)
                                }
                                drawPath(contourPath, animAccent.copy(alpha = 0.14f), style = Stroke(width = 1.dp.toPx()))
                            }
                        }

                        if (particlesEnabled) {
                            for (i in 0 until particleCount) {
                                val a = phase * 0.45f + i * (2f * PI.toFloat() / particleCount)
                                val px = size.width * (0.5f + 0.40f * cos(a + i * 0.3f))
                                val py = size.height * (0.5f + 0.36f * sin(a * 1.15f))
                                val r = (2.0f + (i % 4) * 1.2f).dp.toPx()
                                drawCircle(
                                    color = animAccent.copy(alpha = 0.18f + (i % 3) * 0.09f),
                                    radius = r,
                                    center = Offset(px, py),
                                )
                            }
                        }
                    }
                }
                .padding(16.dp),
            contentAlignment = Alignment.BottomStart,
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = if (useAgsl) "RENDERER: AGSL RuntimeShader (API ${Build.VERSION.SDK_INT})" else "RENDERER: Brush + Canvas Contour 降级路径",
                    color = animAccent,
                    fontSize = 10.sp,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    text = "封面主色驱动声纹等高线",
                    color = Color.White,
                    fontSize = 17.sp,
                    fontWeight = FontWeight.Black,
                )
                Text(
                    text = "Lifecycle=${if (isLifecycleActive) "ACTIVE" else "PAUSED"} · 粒子=${if (particlesEnabled) "18个" else "关"} · 动效=${if (motionEnabled) "开" else "静止"}",
                    color = Color.White.copy(alpha = 0.72f),
                    fontSize = 11.sp,
                )
            }
        }

        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            palettes.forEachIndexed { idx, (name, _, c) ->
                LabPill(name, paletteIdx == idx, Modifier.weight(1f), activeColor = c) { paletteIdx = idx }
            }
        }
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            LabPill(
                text = if (forceBrushFallback) "当前：Brush 降级" else "当前：AGSL (API 33+)",
                selected = !forceBrushFallback,
                modifier = Modifier.weight(1f),
            ) { forceBrushFallback = !forceBrushFallback }
            LabPill(
                text = if (particlesEnabled) "轻量粒子：开" else "轻量粒子：关",
                selected = particlesEnabled,
                modifier = Modifier.weight(1f),
                activeColor = LabGold,
            ) { particlesEnabled = !particlesEnabled }
        }
        Spacer(Modifier.height(16.dp))
    }
}

@Composable
private fun DemoEditorialBento(motionEnabled: Boolean, autoExportPng: Boolean) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var aspect by remember { mutableStateOf(VisualLabBentoPngRenderer.Aspect.WIDE_16_9) }
    var preset by remember { mutableStateOf(VisualLabBentoPngRenderer.Preset.EDITORIAL) }
    var moduleCount by remember { mutableIntStateOf(10) }
    var useLongTitle by remember { mutableStateOf(false) }
    var exportStatus by remember { mutableStateOf("点击下方按钮可真实渲染并落盘 PNG") }
    var isExporting by remember { mutableStateOf(false) }

    LaunchedEffect(autoExportPng) {
        if (autoExportPng) {
            isExporting = true
            val list = withContext(Dispatchers.Default) {
                VisualLabBentoPngRenderer.exportMatrix(context)
            }
            val totalKb = list.sumOf { it.bytes } / 1024
            val totalMs = list.sumOf { it.durationMs }
            exportStatus = "已自动导出 ${list.size} 张真实 PNG（共 ${totalKb} KB · 耗时 ${totalMs} ms）"
            isExporting = false
        }
    }

    val mods = remember(moduleCount) { VisualLabBentoPngRenderer.allModules.take(moduleCount) }

    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = "10 模块模拟年报 · 4 画幅 × 3 预设 · 真实 Canvas PNG 导出",
            color = LabMuted,
            fontSize = 11.sp,
        )
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            VisualLabBentoPngRenderer.Aspect.entries.forEach { a ->
                LabPill(a.label, aspect == a, Modifier.weight(1f)) { aspect = a }
            }
        }
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            VisualLabBentoPngRenderer.Preset.entries.forEach { p ->
                LabPill(p.label, preset == p, Modifier.weight(1f), activeColor = LabGold) { preset = p }
            }
        }
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf(6, 8, 10).forEach { cnt ->
                LabPill("${cnt}模块", moduleCount == cnt, Modifier.weight(1f), activeColor = LabViolet) {
                    moduleCount = cnt
                }
            }
            LabPill(
                text = if (useLongTitle) "长标题：开" else "长标题：关",
                selected = useLongTitle,
                modifier = Modifier.weight(1.2f),
                activeColor = LabRose,
            ) { useLongTitle = !useLongTitle }
        }

        AnimatedContent(
            targetState = Triple(aspect, preset, moduleCount to useLongTitle),
            transitionSpec = {
                fadeIn(tween(if (motionEnabled) 220 else 0)) togetherWith
                    fadeOut(tween(if (motionEnabled) 160 else 0))
            },
            label = "bentoMorph",
        ) { (curAspect, curPreset, flags) ->
            val (cnt, longT) = flags
            val curMods = VisualLabBentoPngRenderer.allModules.take(cnt)
            val isLandscape = curAspect == VisualLabBentoPngRenderer.Aspect.WIDE_16_9 ||
                curAspect == VisualLabBentoPngRenderer.Aspect.PHOTO_3_2
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp))
                    .background(Color(0xFF0A0E14))
                    .border(1.dp, LabPrimary.copy(alpha = 0.35f), RoundedCornerShape(18.dp))
                    .padding(10.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("2026 BENTO · ${curAspect.label} (${curAspect.widthPx}×${curAspect.heightPx})", color = LabPrimary, fontSize = 9.sp, fontFamily = FontFamily.Monospace)
                    Text("${curPreset.label} · ${cnt}M", color = LabGold, fontSize = 9.sp, fontFamily = FontFamily.Monospace)
                }

                when (curPreset) {
                    VisualLabBentoPngRenderer.Preset.EDITORIAL -> {
                        if (isLandscape) {
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                BentoModTile(curMods[0], "HERO 2×2", longT, Modifier.weight(1.35f), 110)
                                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    if (curMods.size > 1) BentoModTile(curMods[1], "HALF", longT, Modifier.fillMaxWidth(), 52)
                                    if (curMods.size > 2) BentoModTile(curMods[2], "HALF", longT, Modifier.fillMaxWidth(), 52)
                                }
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                curMods.drop(3).take(3).forEach { m ->
                                    BentoModTile(m, "THIRD", longT, Modifier.weight(1f), 68)
                                }
                            }
                            val bot = curMods.drop(6)
                            if (bot.isNotEmpty()) {
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    bot.forEach { m ->
                                        BentoModTile(m, if (bot.size >= 4) "QUARTER" else "HALF", longT, Modifier.weight(1f), 64)
                                    }
                                }
                            }
                        } else {
                            BentoModTile(curMods[0], "HERO FULL", longT, Modifier.fillMaxWidth(), 72)
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                curMods.drop(1).take(2).forEach { m -> BentoModTile(m, "HALF", longT, Modifier.weight(1f), 68) }
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                curMods.drop(3).take(3).forEach { m -> BentoModTile(m, "THIRD", longT, Modifier.weight(1f), 66) }
                            }
                            curMods.drop(6).chunked(2).forEach { pair ->
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    pair.forEach { m -> BentoModTile(m, if (pair.size == 1) "FULL" else "HALF", longT, Modifier.weight(1f), 62) }
                                }
                            }
                        }
                    }
                    VisualLabBentoPngRenderer.Preset.MOSAIC -> {
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                if (curMods.isNotEmpty()) BentoModTile(curMods[0], "HALF", longT, Modifier.fillMaxWidth(), 54)
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    if (curMods.size > 2) BentoModTile(curMods[2], "QTR", longT, Modifier.weight(1f), 54)
                                    if (curMods.size > 3) BentoModTile(curMods[3], "QTR", longT, Modifier.weight(1f), 54)
                                }
                            }
                            if (curMods.size > 1) BentoModTile(curMods[1], "HERO 2×2", longT, Modifier.weight(1f), 114)
                        }
                        curMods.drop(4).chunked(3).forEach { row ->
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                row.forEach { m -> BentoModTile(m, "THIRD", longT, Modifier.weight(1f), 64) }
                            }
                        }
                    }
                    VisualLabBentoPngRenderer.Preset.ARCHIVE -> {
                        curMods.chunked(2).forEachIndexed { rIdx, pair ->
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                pair.forEachIndexed { cIdx, m ->
                                    BentoModTile(m, "ARCH %02d".format(rIdx * 2 + cIdx + 1), longT, Modifier.weight(1f), 58)
                                }
                            }
                        }
                    }
                }
            }
        }

        // Real PNG Export Actions
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            LabPill(
                text = if (isExporting) "导出中..." else "导出当前 PNG",
                selected = !isExporting,
                modifier = Modifier.weight(1f),
            ) {
                if (!isExporting) {
                    isExporting = true
                    scope.launch {
                        val res = withContext(Dispatchers.Default) {
                            VisualLabBentoPngRenderer.exportSingle(context, aspect, preset, moduleCount, useLongTitle)
                        }
                        exportStatus = "已导出 ${res.file.name} (${res.width}×${res.height}, ${res.bytes / 1024}KB, ${res.durationMs}ms, 最小字${res.minFontPx.toInt()}px)"
                        isExporting = false
                    }
                }
            }
            LabPill(
                text = "批量导出 14 张 PNG",
                selected = false,
                modifier = Modifier.weight(1f),
                activeColor = LabGold,
            ) {
                if (!isExporting) {
                    isExporting = true
                    scope.launch {
                        val list = withContext(Dispatchers.Default) {
                            VisualLabBentoPngRenderer.exportMatrix(context)
                        }
                        exportStatus = "批量导出完成：${list.size} 张 PNG（共 ${list.sumOf { it.bytes } / 1024}KB，${list.sumOf { it.durationMs }}ms）"
                        isExporting = false
                    }
                }
            }
        }
        Text(
            text = exportStatus,
            color = LabPrimary,
            fontSize = 11.sp,
            fontFamily = FontFamily.Monospace,
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .background(LabCard)
                .padding(horizontal = 10.dp, vertical = 7.dp),
        )
        Spacer(Modifier.height(16.dp))
    }
}

@Composable
private fun BentoModTile(
    mod: VisualLabBentoPngRenderer.BentoModule,
    spanTag: String,
    useLongTitle: Boolean,
    modifier: Modifier = Modifier,
    heightDp: Int = 68,
) {
    val accent = Color(mod.accentHex)
    Column(
        modifier = modifier
            .height(heightDp.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(LabCard)
            .border(1.dp, accent.copy(alpha = 0.28f), RoundedCornerShape(12.dp))
            .padding(horizontal = 8.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            text = "$spanTag · ${if (useLongTitle) mod.longTitle else mod.title}",
            color = accent,
            fontSize = 9.sp,
            fontFamily = FontFamily.Monospace,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Column {
            Text(mod.metric, color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Black, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(mod.subtitle, color = LabMuted, fontSize = 9.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun DemoChartGallery(motionEnabled: Boolean) {
    var selectedHeatCell by remember { mutableIntStateOf(41) }
    var selectedMonth by remember { mutableIntStateOf(9) }
    var selectedDonutIdx by remember { mutableIntStateOf(0) }
    var selectedDomainIdx by remember { mutableIntStateOf(0) }

    val heatValues = remember { List(52 * 7) { idx -> ((idx * 17 + 9) % 19) } }
    val monthlyCounts = remember { listOf(210, 185, 310, 275, 390, 340, 420, 365, 468, 512, 295, 200) }
    val auditBuckets = remember {
        listOf(
            Triple("审核通过", 3554, LabPrimary),
            Triple("部分通过", 11, LabGold),
            Triple("未采纳", 358, LabRose),
            Triple("待审/未映射", 47, LabMuted),
        )
    }
    val domains = remember {
        listOf(
            Triple("歌词", 1842, LabPrimary),
            Triple("翻译歌词", 814, LabViolet),
            Triple("专辑封面", 596, LabGold),
            Triple("专辑信息", 438, Color(0xFF60A5FA)),
            Triple("其他词条", 280, LabRose),
        )
    }

    var playAnim by remember { mutableStateOf(!motionEnabled) }
    LaunchedEffect(motionEnabled) { playAnim = true }
    val sweepProgress by animateFloatAsState(
        targetValue = if (playAnim) 1f else 0f,
        animationSpec = tween(if (motionEnabled) 750 else 0, easing = FastOutSlowInEasing),
        label = "donutSweep",
    )

    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            text = "来源参考：Charty (Tooltip/Stacked) + Vico (分层架构) + JetLagged (平滑 Path)",
            color = LabMuted,
            fontSize = 11.sp,
        )

        ChartCard("1. 365 天年度热力图（52 周 × 7 天，点击查看 Tooltip）", "第 ${selectedHeatCell / 7 + 1} 周 · 周${selectedHeatCell % 7 + 1}：${heatValues[selectedHeatCell]} 条贡献") {
            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(92.dp)
                    .pointerInput(Unit) {
                        detectTapGestures { pos ->
                            val cols = 52
                            val rows = 7
                            val col = ((pos.x / size.width) * cols).toInt().coerceIn(0, cols - 1)
                            val row = ((pos.y / size.height) * rows).toInt().coerceIn(0, rows - 1)
                            selectedHeatCell = col * rows + row
                        }
                    },
            ) {
                val cols = 52
                val rows = 7
                val gap = 1.6.dp.toPx()
                val cw = (size.width - gap * (cols - 1)) / cols
                val ch = (size.height - gap * (rows - 1)) / rows
                for (c in 0 until cols) {
                    for (r in 0 until rows) {
                        val idx = c * rows + r
                        val v = heatValues[idx] / 18f
                        val isSel = idx == selectedHeatCell
                        val color = LabPrimary.copy(alpha = 0.12f + v * 0.82f)
                        val x = c * (cw + gap)
                        val y = r * (ch + gap)
                        drawRoundRect(
                            color = color,
                            topLeft = Offset(x, y),
                            size = Size(cw, ch),
                            cornerRadius = CornerRadius(1.5.dp.toPx(), 1.5.dp.toPx()),
                        )
                        if (isSel) {
                            drawRoundRect(
                                color = Color.White,
                                topLeft = Offset(x, y),
                                size = Size(cw, ch),
                                cornerRadius = CornerRadius(1.5.dp.toPx(), 1.5.dp.toPx()),
                                style = Stroke(width = 1.4.dp.toPx()),
                            )
                        }
                    }
                }
            }
        }

        ChartCard("2. 月度贡献波形（点击横轴切换月份 Tooltip）", "${selectedMonth + 1} 月共建：${monthlyCounts[selectedMonth]} 条") {
            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(120.dp)
                    .pointerInput(Unit) {
                        detectTapGestures { pos ->
                            val idx = ((pos.x / size.width) * monthlyCounts.size).toInt().coerceIn(0, monthlyCounts.lastIndex)
                            selectedMonth = idx
                        }
                    },
            ) {
                val maxV = (monthlyCounts.maxOrNull() ?: 1).toFloat()
                val pts = monthlyCounts.mapIndexed { i, v ->
                    val x = size.width * (i.toFloat() / monthlyCounts.lastIndex)
                    val y = size.height * (0.88f - 0.72f * (v / maxV) * sweepProgress)
                    Offset(x, y)
                }
                val linePath = Path().apply {
                    moveTo(pts.first().x, pts.first().y)
                    for (i in 0 until pts.lastIndex) {
                        val p0 = pts[i]
                        val p1 = pts[i + 1]
                        val cx = (p0.x + p1.x) / 2f
                        cubicTo(cx, p0.y, cx, p1.y, p1.x, p1.y)
                    }
                }
                val fillPath = Path().apply {
                    addPath(linePath)
                    lineTo(pts.last().x, size.height)
                    lineTo(pts.first().x, size.height)
                    close()
                }
                drawPath(fillPath, Brush.verticalGradient(listOf(LabPrimary.copy(alpha = 0.30f), Color.Transparent)))
                drawPath(linePath, LabPrimary, style = Stroke(width = 2.6.dp.toPx(), cap = StrokeCap.Round))
                val selPt = pts[selectedMonth]
                drawLine(Color.White.copy(alpha = 0.28f), Offset(selPt.x, 0f), Offset(selPt.x, size.height), strokeWidth = 1.dp.toPx())
                drawCircle(Color.White, radius = 5.5.dp.toPx(), center = selPt)
                drawCircle(LabPrimary, radius = 3.2.dp.toPx(), center = selPt)
            }
        }

        val activeBucket = auditBuckets[selectedDonutIdx]
        val totalAudit = auditBuckets.sumOf { it.second }.toFloat()
        ChartCard(
            "3 & 4. 审核成果环形图 + 100% 堆叠条（点击分片/图例联动高亮）",
            "${activeBucket.first}：${activeBucket.second} 条（占全量 ${(activeBucket.second / totalAudit * 100f * 10f).roundToInt() / 10f}%）",
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(modifier = Modifier.size(116.dp), contentAlignment = Alignment.Center) {
                    Canvas(
                        modifier = Modifier
                            .fillMaxSize()
                            .pointerInput(Unit) {
                                detectTapGestures { pos ->
                                    val cx = size.width / 2f
                                    val cy = size.height / 2f
                                    val deg = ((atan2(pos.y - cy, pos.x - cx) * 180.0 / PI) + 450.0) % 360.0
                                    var acc = 0.0
                                    auditBuckets.forEachIndexed { idx, b ->
                                        val span = b.second / totalAudit * 360.0
                                        if (deg >= acc && deg < acc + span) selectedDonutIdx = idx
                                        acc += span
                                    }
                                }
                            },
                    ) {
                        var start = -90f
                        auditBuckets.forEachIndexed { idx, (_, count, col) ->
                            val sweep = (count / totalAudit) * 360f * sweepProgress
                            val isSel = idx == selectedDonutIdx
                            drawArc(
                                color = col.copy(alpha = if (isSel) 1f else 0.45f),
                                startAngle = start,
                                sweepAngle = (sweep - 2f).coerceAtLeast(1.5f),
                                useCenter = false,
                                style = Stroke(width = (if (isSel) 16.dp else 11.dp).toPx(), cap = StrokeCap.Butt),
                            )
                            start += sweep
                        }
                    }
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("90.9%", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Black)
                        Text("综合采纳率", color = LabMuted, fontSize = 9.sp)
                    }
                }

                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    auditBuckets.forEachIndexed { idx, (label, count, col) ->
                        val isSel = idx == selectedDonutIdx
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(8.dp))
                                .background(if (isSel) col.copy(alpha = 0.18f) else Color.Transparent)
                                .clickable { selectedDonutIdx = idx }
                                .padding(horizontal = 8.dp, vertical = 4.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                Box(Modifier.size(8.dp).clip(CircleShape).background(col))
                                Text(label, color = Color.White, fontSize = 11.sp)
                            }
                            Text("$count", color = col, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(14.dp)
                    .clip(RoundedCornerShape(999.dp)),
                horizontalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                auditBuckets.forEachIndexed { idx, (_, count, col) ->
                    val weight = (count / totalAudit).coerceAtLeast(0.02f)
                    Box(
                        modifier = Modifier
                            .weight(weight)
                            .fillMaxHeight()
                            .background(col.copy(alpha = if (idx == selectedDonutIdx) 1f else 0.55f))
                            .clickable { selectedDonutIdx = idx },
                    )
                }
            }
        }

        val activeDomain = domains[selectedDomainIdx]
        val maxDomain = domains.maxOf { it.second }.toFloat()
        ChartCard("5. 贡献领域分布（点击条目高亮）", "${activeDomain.first}：${activeDomain.second} 条") {
            Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
                domains.forEachIndexed { idx, (name, count, col) ->
                    val isSel = idx == selectedDomainIdx
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (isSel) col.copy(alpha = 0.14f) else Color.Transparent)
                            .clickable { selectedDomainIdx = idx }
                            .padding(horizontal = 8.dp, vertical = 5.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(name, color = Color.White, fontSize = 12.sp, fontWeight = if (isSel) FontWeight.Bold else FontWeight.Medium)
                            Text("$count 条", color = col, fontSize = 11.sp, fontFamily = FontFamily.Monospace)
                        }
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(7.dp)
                                .clip(RoundedCornerShape(999.dp))
                                .background(Color.White.copy(alpha = 0.08f)),
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth((count / maxDomain) * sweepProgress)
                                    .fillMaxHeight()
                                    .clip(RoundedCornerShape(999.dp))
                                    .background(col),
                            )
                        }
                    }
                }
            }
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(LabCardAlt)
                .border(1.dp, Color.White.copy(alpha = 0.08f), RoundedCornerShape(16.dp))
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text("图表方案对比结论（Canvas vs Charty vs Vico）", color = LabGold, fontSize = 12.sp, fontWeight = FontWeight.Bold)
            Text("• 自研 Canvas：与离线 android.graphics.Canvas PNG 导出 100% 像素同源，零依赖膨胀（采用）。", color = Color.White, fontSize = 11.sp)
            Text("• Charty v3.2：minSdk 24 兼容，但无离线 PNG 同源导出，适合借鉴 Tooltip 与堆叠交互。", color = LabMuted, fontSize = 11.sp)
            Text("• Vico v3.4：构建要求 Gradle 9.6.0（高于本项目 8.14.3），不引入依赖，仅借鉴分组分层思想。", color = LabMuted, fontSize = 11.sp)
        }
        Spacer(Modifier.height(20.dp))
    }
}

@Composable
private fun ChartCard(title: String, tooltip: String, content: @Composable () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(LabCard)
            .border(1.dp, Color.White.copy(alpha = 0.08f), RoundedCornerShape(18.dp))
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(title, color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold)
        Text(
            text = tooltip,
            color = LabPrimary,
            fontSize = 11.sp,
            fontFamily = FontFamily.Monospace,
            modifier = Modifier
                .clip(RoundedCornerShape(8.dp))
                .background(LabPrimary.copy(alpha = 0.12f))
                .padding(horizontal = 8.dp, vertical = 4.dp),
        )
        content()
    }
}

@Composable
private fun LabPill(
    text: String,
    selected: Boolean,
    modifier: Modifier = Modifier,
    activeColor: Color = LabPrimary,
    onClick: () -> Unit,
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(if (selected) activeColor else LabCardAlt)
            .border(1.dp, if (selected) activeColor else Color.White.copy(alpha = 0.10f), RoundedCornerShape(12.dp))
            .clickable { onClick() }
            .padding(horizontal = 10.dp, vertical = 7.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            color = if (selected) Color(0xFF0A1216) else Color.White,
            fontSize = 11.sp,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
