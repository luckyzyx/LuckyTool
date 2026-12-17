package com.luckyzyx.luckytool.ui.compose.components

import androidx.compose.foundation.layout.Box
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MenuAnchorPosition
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.round
import com.itos.coui.menu.CouiMenuItem
import com.luckyzyx.luckytool.ui.compose.components.material.MaterialAnchoredMenu
import com.luckyzyx.luckytool.ui.compose.components.material.VisibleBoundsMenuPositionProvider
import com.luckyzyx.luckytool.ui.compose.components.material.rememberWindowVisibleBounds
import com.luckyzyx.luckytool.ui.theme.LocalUiMode
import com.luckyzyx.luckytool.ui.theme.UiMode
import com.itos.coui.menu.Menu as CouiMenu

/**
 * 只出弹层的选择菜单：不画触发器，弹层按触发它的那次点击位置展开。
 *
 * 调用方不在这里摆锚点：把 [anchor] 交给触发按钮（经 [Modifier.trackMenuPress] 记录按压点和
 * COUI 锚点绑定），同一实例也交给本组件即可。两条线各自按触点定位，上下翻转、贴边内收由各自的
 * 实现负责；没有触点记录（键盘、无障碍点击）时退回按放置本组件的父布局定位。
 * 菜单项点击后先收起弹层再回调 [onSelect]。
 *
 * [headerText] 只有 COUI 线能画（Material 的菜单没有标题位），传了也只在 COUI 线出现。
 */
@Composable
internal fun AppPopupMenu(
    expanded: Boolean,
    onDismissRequest: () -> Unit,
    items: List<String>,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    headerText: String? = null,
    anchor: MenuAnchor? = null,
) {
    when (LocalUiMode.current) {
        UiMode.Coui -> CouiMenu(
            modifier = modifier,
            expanded = expanded,
            onDismissRequest = onDismissRequest,
            items = items.mapIndexed { index, text -> CouiMenuItem(value = index, text = text) },
            // 库点完不收：收起由这里统一触发，调用点不用关心
            onItemClick = { item ->
                onDismissRequest()
                onSelect(item.value)
            },
            headerText = headerText,
            // 空锚点交给库的原布局定位：键盘与无障碍点击没有触点，仍贴在父布局处
            anchor = anchor?.coui,
        )

        UiMode.Material -> {
            // 弹层锚点相对本组件布局原点：按压点在本窗口的坐标减掉本组件原点
            var origin by remember { mutableStateOf(Offset.Zero) }
            val visibleBounds = rememberWindowVisibleBounds(expanded)
            val defaultPositionProvider =
                MenuDefaults.rememberDropdownMenuPopupPositionProvider(MenuAnchorPosition.Below)
            val positionProvider = remember(defaultPositionProvider, visibleBounds) {
                VisibleBoundsMenuPositionProvider(defaultPositionProvider, visibleBounds)
            }
            Box(modifier = modifier) {
                // 单独套一层量原点：外层 modifier 带内边距时内容原点会偏移，不能量外层自身
                Box(modifier = Modifier.onGloballyPositioned { origin = it.positionInWindow() }) {
                    MaterialAnchoredMenu(
                        expanded = expanded,
                        onDismissRequest = onDismissRequest,
                        anchorOffset = anchor?.pressWindow?.let { (it - origin).round() } ?: IntOffset.Zero,
                        popupPositionProvider = positionProvider,
                    ) {
                        items.forEachIndexed { index, text ->
                            DropdownMenuItem(
                                text = { Text(text) },
                                shape = MenuDefaults.itemShape(index = index, count = items.size).shape,
                                onClick = {
                                    onDismissRequest()
                                    onSelect(index)
                                },
                            )
                        }
                    }
                }
            }
        }
    }
}