package com.luckyzyx.luckytool.ui.compose.components.liquid

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.layer.CompositingStrategy
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.invalidateDraw
import androidx.compose.ui.node.requireGraphicsContext
import androidx.compose.ui.platform.InspectorInfo
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp

/**
 * 内阴影参数：沿形状内侧绘制一圈柔化阴影，做出玻璃被压入表面的凹陷感。
 *
 * [radius] 为软边半径，`0` 表示硬边；[alpha] 通常跟按压进度联动，未按下时传 `0` 即可整体隐藏。
 */
@Immutable
internal data class InnerShadow(
    /** 软边半径，0 表示硬边。 */
    val radius: Dp = 24.dp,
    /** 阴影相对形状的偏移，默认向下偏移一个半径。 */
    val offset: DpOffset = DpOffset(0.dp, radius),
    /** 阴影颜色。 */
    val color: Color = Color.Black.copy(alpha = 0.15f),
    /** 整体不透明度，通常跟按压进度联动，0 时完全隐藏。 */
    val alpha: Float = 1f,
    /** 阴影图层与内容合成时使用的混合模式。 */
    val blendMode: BlendMode = DrawScope.DefaultBlendMode,
) {
    /** 内阴影的默认参数与预设实例。 */
    companion object {
        /** 标准内阴影：24dp 软边、黑色 15% 透明度、向下偏移一个半径。 */
        @Stable
        val Default: InnerShadow = InnerShadow()
    }
}

/** 在内容之上叠加由 [shadow] 描述的内阴影；[shadow] 返回 `null` 时不绘制。 */
internal fun Modifier.innerShadow(
    shape: Shape,
    shadow: () -> InnerShadow?,
): Modifier = this then InnerShadowElement(shape, shadow)

/** 内阴影修饰节点的配置载体：持有形状与取阴影参数的 lambda，参数变化时更新节点并重绘。 */
private class InnerShadowElement(
    /** 阴影裁剪与绘制所依据的轮廓。 */
    val shape: Shape,
    /** 取当前阴影参数；返回 null 表示跳过绘制。 */
    val shadow: () -> InnerShadow?,
) : ModifierNodeElement<InnerShadowNode>() {

    /** 创建绘制节点。 */
    override fun create(): InnerShadowNode = InnerShadowNode(shape, shadow)

    /** 配置变化时同步到已有节点并触发重绘。 */
    override fun update(node: InnerShadowNode) {
        node.shape = shape
        node.shadow = shadow
        node.invalidateDraw()
    }

    /** 把形状与阴影参数提供器暴露给布局检查器。 */
    override fun InspectorInfo.inspectableProperties() {
        name = "innerShadow"
        properties["shape"] = shape
        properties["shadow"] = shadow
    }

    /** 形状与阴影 lambda 均相等时视为同一配置，避免无意义重建节点。 */
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is InnerShadowElement) return false
        if (shape != other.shape) return false
        if (shadow != other.shadow) return false
        return true
    }

    /** 与 equals 一致的哈希值。 */
    override fun hashCode(): Int {
        var result = shape.hashCode()
        result = 31 * result + shadow.hashCode()
        return result
    }
}

/** 内阴影绘制节点：把形状轮廓描边画进离屏图层，模糊后以 Clear 混合模式挖出内阴影，再裁剪回形状内叠加到内容之上。 */
private class InnerShadowNode(
    /** 阴影响应的形状轮廓。 */
    var shape: Shape,
    /** 取当前阴影参数；返回 null 时只画内容。 */
    var shadow: () -> InnerShadow?,
) : Modifier.Node(),
    DrawModifierNode {

    /** 绘制完全由手动失效控制，关闭节点自动失效以免每次内容变化都重绘阴影图层。 */
    override val shouldAutoInvalidate: Boolean = false

    /** 离屏阴影图层，onAttach 时创建、onDetach 时归还图形上下文。 */
    private var shadowLayer: GraphicsLayer? = null
    /** 用于给离屏图层绘制清除用描边的画笔。 */
    private val paint = Paint()
    /** 复用的形状裁剪路径，避免每帧分配。 */
    private val clipPath = Path()
    /** 上次设置的模糊半径（像素），仅半径变化时重建 renderEffect。 */
    private var prevRadius = Float.NaN

    /** 先画内容本体，再在形状裁剪范围内叠加模糊后的内阴影；阴影为空或图层未就绪时直接跳过。 */
    override fun ContentDrawScope.draw() {
        drawContent()

        val shadow = shadow() ?: return
        val layer = shadowLayer ?: return

        val radius = shadow.radius.toPx()
        val offsetX = shadow.offset.x.toPx()
        val offsetY = shadow.offset.y.toPx()

        val outline = shape.createOutline(size, layoutDirection, this)
        clipPath.reset()
        when (outline) {
            is Outline.Rectangle -> clipPath.addRect(outline.rect)
            is Outline.Rounded -> clipPath.addRoundRect(outline.roundRect)
            is Outline.Generic -> clipPath.addPath(outline.path)
        }

        paint.color = shadow.color
        layer.alpha = shadow.alpha
        layer.blendMode = shadow.blendMode
        if (prevRadius != radius) {
            layer.renderEffect = if (radius > 0f) BlurEffect(radius, radius, TileMode.Decal) else null
            prevRadius = radius
        }

        layer.record {
            drawContext.canvas.let { canvas ->
                canvas.save()
                canvas.clipPath(clipPath)
                canvas.drawOutline(outline, paint)
                canvas.translate(offsetX, offsetY)
                canvas.drawOutline(outline, ShadowMaskPaint)
                canvas.translate(-offsetX, -offsetY)
                canvas.restore()
            }
        }

        drawContext.canvas.let { canvas ->
            canvas.save()
            canvas.clipPath(clipPath)
            drawLayer(layer)
            canvas.restore()
        }
    }

    /** 节点入树时申请离屏图层，保证阴影能独立模糊且不污染外部内容。 */
    override fun onAttach() {
        shadowLayer = requireGraphicsContext().createGraphicsLayer().apply {
            compositingStrategy = CompositingStrategy.Offscreen
        }
    }

    /** 节点离树时归还离屏图层，避免图形资源泄漏。 */
    override fun onDetach() {
        shadowLayer?.let { layer ->
            requireGraphicsContext().releaseGraphicsLayer(layer)
            shadowLayer = null
        }
    }
}

/** 绘制内阴影遮罩的画笔：以 Clear 混合模式从已着色的模糊图层中挖掉偏移前后的轮廓差，只留下边缘阴影。 */
private val ShadowMaskPaint: Paint = Paint().apply {
    blendMode = BlendMode.Clear
}