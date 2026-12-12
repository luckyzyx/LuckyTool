package com.luckyzyx.luckytool.ui.compose.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DropdownMenuGroup
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.DropdownMenuPopup
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.itos.coui.menu.CouiMenuItem
import com.luckyzyx.luckytool.ui.theme.LocalUiMode
import com.luckyzyx.luckytool.ui.theme.UiMode
import com.itos.coui.menu.Menu as CouiMenu

/**
 * 只出弹层的选择菜单：不画触发器，位置跟着「放置它的父布局」走。
 *
 * 调用方自己摆一个 [Box] 当锚点，把本组件放进这个 Box 即可；弹层的横向对齐、下方放不下时翻到上方、
 * 贴边内收都由两条外观线各自的实现负责，调用点不用算坐标。菜单项点击后先收起弹层再回调 [onSelect]。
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
        )

        UiMode.Material -> Box(modifier) {
            DropdownMenuPopup(expanded = expanded, onDismissRequest = onDismissRequest) {
                DropdownMenuGroup(
                    shapes = MenuDefaults.groupShape(index = 0, count = 1),
                    modifier = Modifier.verticalScroll(rememberScrollState()),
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