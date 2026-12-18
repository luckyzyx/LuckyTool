package com.luckyzyx.luckytool.ui.compose.components.liquid

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.GraphicsLayerScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.unit.Density
import top.yukonga.miuix.kmp.blur.Backdrop

/**
 * 把两个 [Backdrop] 依次绘制成单一采样源：先画 [first] 再叠加 [second]。
 *
 * 用于把一层带色/高亮的层压到应用背景之上，让指示器采样到合成后的结果。
 */
@Stable
internal class CombinedBackdrop(
    /** 底层采样源，最先绘制。 */
    val first: Backdrop,
    /** 叠加在 first 之上的高亮/着色层。 */
    val second: Backdrop,
) : Backdrop {

    /** 任一子层依赖坐标时整体就依赖坐标，采样前需要先定位节点。 */
    override val isCoordinatesDependent: Boolean = first.isCoordinatesDependent || second.isCoordinatesDependent

    /** 水平偏移余量沿用底层采样源。 */
    override val offsetResidualX: Float get() = first.offsetResidualX
    /** 垂直偏移余量沿用底层采样源。 */
    override val offsetResidualY: Float get() = first.offsetResidualY

    /** 先绘制 first 再绘制 second，两者共用同一坐标与图层参数，合成结果作为一次采样源。 */
    override fun DrawScope.drawBackdrop(
        density: Density,
        coordinates: LayoutCoordinates?,
        layerBlock: (GraphicsLayerScope.() -> Unit)?,
        downscaleFactor: Int,
    ) {
        with(first) { drawBackdrop(density, coordinates, layerBlock, downscaleFactor) }
        with(second) { drawBackdrop(density, coordinates, layerBlock, downscaleFactor) }
    }
}

/** 按 [first]、[second] 缓存组合 backdrop，入参不变时复用同一实例。 */
@Composable
internal fun rememberCombinedBackdrop(first: Backdrop, second: Backdrop): Backdrop =
    remember(first, second) { CombinedBackdrop(first, second) }