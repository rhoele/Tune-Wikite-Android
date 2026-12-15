package com.auramusic.wiki.classic.coui

import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.suqi8.coui.kmp.basic.IconButton
import io.github.suqi8.coui.kmp.effect.LocalMaterialBackdrop
import io.github.suqi8.coui.kmp.theme.COUITheme

/**
 * COUI 2.1.0 官方圆形图标按钮封装（100% 全方向 2D 果冻形变与位移，零 `rotationZ`）：
 *
 * - 当位于 `LocalMaterialBackdrop` 作用域内且 [material] 为 true 时（如顶栏圆钮），直接委托给 COUI 官方
 *   `IconButton(material = true, redDot = redDot)`，原生内置 `COUIMaterialEffect.materialPanel`
 *   （`couiTouchMotion` + `COUIPressScale` + `SpotLight` + 液态玻璃），配合 `CouiPageTopBar` 的独立
 *   overlay 层避开顶栏垂直 `draggable` 抢占，获得完整全方向形变与位移；
 * - 非 `material` 且 [enableTouchDeform] 为 true 时（如位于 `LazyColumn` / 抽屉内的搜索、日期、音频预览
 *   圆形按钮），委托给无内部 `couiTouchMotion` 的官方 `IconButton(material = false)` 并单层挂载
 *   [couiOfficialTouchMotion]（`claimDrag = true`），防止外层列表抢走纵向拖动，呈现与 `OverlayDialog`
 *   内官方按钮完全一致的 360° 全方向果冻形变、橡皮筋位移、按压缩放与 `HandUpSpring` 回弹；
 * - 位于整体跟手悬浮胶囊内部（[enableTouchDeform] 为 false，如分页器内部 4 个翻页图标钮）时，纯委托给
 *   官方 `IconButton(material = false)`，避免与外层胶囊双层叠动。
 */
@Composable
fun CouiCircleIconButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    size: Dp = 40.dp,
    tonal: Boolean = false,
    material: Boolean = false,
    enableTouchDeform: Boolean = true,
    redDot: Int? = null,
    containerColor: Color = Color.Unspecified,
    contentDescription: String? = null,
    content: @Composable () -> Unit,
) {
    val hasBackdrop = LocalMaterialBackdrop.current != null
    val useMaterial = material && hasBackdrop
    val colors = COUITheme.colorScheme
    val resolvedBg = when {
        containerColor != Color.Unspecified -> containerColor
        useMaterial -> Color.Unspecified
        tonal -> colors.secondaryButton
        else -> Color.Transparent
    }
    val semanticsMod = if (contentDescription != null) {
        modifier.semantics { this.contentDescription = contentDescription }
    } else {
        modifier
    }
    val motionMod = if (!useMaterial && enableTouchDeform) {
        semanticsMod
            .size(size)
            .couiOfficialTouchMotion(
                enabled = enabled,
                pressScaleEnabled = true,
                claimDrag = true,
            )
    } else {
        semanticsMod.size(size)
    }
    IconButton(
        onClick = onClick,
        modifier = motionMod,
        enabled = enabled,
        material = useMaterial,
        backgroundColor = resolvedBg,
        cornerRadius = size / 2f,
        minWidth = size,
        minHeight = size,
        redDot = redDot,
        content = content,
    )
}
