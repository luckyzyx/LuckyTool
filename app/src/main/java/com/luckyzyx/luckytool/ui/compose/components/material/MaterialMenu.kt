package com.luckyzyx.luckytool.ui.compose.components.material

import android.graphics.Rect
import android.view.View
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DropdownMenuGroup
import androidx.compose.material3.DropdownMenuPopup
import androidx.compose.material3.DropdownMenuPopupPositionProvider
import androidx.compose.material3.MenuAnchorPosition
import androidx.compose.material3.MenuDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection

/**
 * 以按压点为锚点的下拉菜单。
 *
 * [anchorOffset] 相对本组件在父布局中的原点，用来把弹层对到按压点；[popupPositionProvider]
 * 为空时用 material 默认的下方定位，弹窗这类不铺满屏幕的父窗口由调用方传入按可见区域修正过的定位器。
 */
@Composable
fun MaterialAnchoredMenu(
    expanded: Boolean,
    onDismissRequest: () -> Unit,
    anchorOffset: IntOffset = IntOffset.Zero,
    popupPositionProvider: DropdownMenuPopupPositionProvider? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val positionProvider = popupPositionProvider
        ?: MenuDefaults.rememberDropdownMenuPopupPositionProvider(MenuAnchorPosition.Below)
    Box(
        modifier = Modifier.layout { measurable, constraints ->
            val placeable = measurable.measure(Constraints())
            val width = if (constraints.hasBoundedWidth) constraints.maxWidth else 0
            layout(width, 0) {
                placeable.place(anchorOffset.x, anchorOffset.y)
            }
        },
    ) {
        DropdownMenuPopup(
            expanded = expanded,
            onDismissRequest = onDismissRequest,
            popupPositionProvider = positionProvider,
        ) {
            DropdownMenuGroup(
                shapes = MenuDefaults.groupShape(index = 0, count = 1),
                modifier = Modifier.verticalScroll(rememberScrollState()),
                content = content,
            )
        }
    }
}

/**
 * 按当前窗口可见区域定位的下拉菜单定位器。
 *
 * 默认定位把锚点（相对弹出层父窗口）直接和整块屏幕的可见尺寸比较，父窗口不是从屏幕左上角铺满时
 * （居中的对话框窗口）上下翻转与贴边内收都会判错。这里先把锚点平移进以可见区域左上角为原点的
 * 坐标，把屏幕可见尺寸当作窗口尺寸交给 [delegate]，算完再平移回父窗口坐标。
 */
internal class VisibleBoundsMenuPositionProvider(
    private val delegate: DropdownMenuPopupPositionProvider,
    private val visibleBounds: IntRect,
) : DropdownMenuPopupPositionProvider {

    /** 弹出缩放原点沿用 [delegate] 的结果：[delegate] 在平移后的坐标里算，相对锚点不变 */
    override val transformOrigin: TransformOrigin
        get() = delegate.transformOrigin

    /** 锚点平移进可见区域坐标系后交给 [delegate]，结果再加回可见区域的偏移 */
    override fun calculatePosition(
        anchorBounds: IntRect,
        windowSize: IntSize,
        layoutDirection: LayoutDirection,
        popupContentSize: IntSize,
    ): IntOffset {
        val position = delegate.calculatePosition(
            anchorBounds = anchorBounds.translate(-visibleBounds.left, -visibleBounds.top),
            windowSize = IntSize(visibleBounds.width, visibleBounds.height),
            layoutDirection = layoutDirection,
            popupContentSize = popupContentSize,
        )
        return IntOffset(position.x + visibleBounds.left, position.y + visibleBounds.top)
    }
}

/**
 * 读出当前组合所在窗口的可见区域（窗口坐标）。
 *
 * [key] 变化时重新读取，菜单每次展开都取一次最新值：窗口位置、键盘与分屏都会改变可见区域。
 */
@Composable
internal fun rememberWindowVisibleBounds(key: Any? = Unit): IntRect {
    val view = LocalView.current
    return remember(view, key) { view.visibleWindowBounds() }
}

/** 系统给的可见区域是屏幕坐标，减掉窗口在屏幕上的原点换成窗口坐标；起点与 COUI 菜单锚点一致 */
private fun View.visibleWindowBounds(): IntRect {
    val frame = Rect()
    getWindowVisibleDisplayFrame(frame)
    val screenLocation = IntArray(2)
    val windowLocation = IntArray(2)
    getLocationOnScreen(screenLocation)
    getLocationInWindow(windowLocation)
    val offsetX = windowLocation[0] - screenLocation[0]
    val offsetY = windowLocation[1] - screenLocation[1]
    return IntRect(
        left = frame.left + offsetX,
        top = frame.top + offsetY,
        right = frame.right + offsetX,
        bottom = frame.bottom + offsetY,
    )
}

/** 记录按压点位置，供下拉菜单定位使用 */
fun Modifier.trackPressPosition(onPress: (Offset) -> Unit): Modifier = pointerInput(Unit) {
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false)
        onPress(down.position)
    }
}