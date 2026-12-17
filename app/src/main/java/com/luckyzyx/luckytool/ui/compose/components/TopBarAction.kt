package com.luckyzyx.luckytool.ui.compose.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.DropdownMenuGroup
import androidx.compose.material3.DropdownMenuPopup
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.unit.dp
import com.itos.coui.icon.Icon as CouiIcon
import com.itos.coui.icons.CouiIcons
import com.itos.coui.menu.CouiMenuItem
import com.itos.coui.menu.couiMenuAnchor
import com.itos.coui.menu.rememberCouiMenuAnchor
import com.itos.coui.theme.CouiTheme
import com.luckyzyx.luckytool.ui.compose.components.coui.CouiTopBarIconButton
import com.luckyzyx.luckytool.ui.theme.LocalUiMode
import com.luckyzyx.luckytool.ui.theme.UiMode
import com.itos.coui.menu.Menu as CouiMenu

/**
 * 顶栏动作键与「更多」溢出菜单的唯一下发点。
 *
 * 调用点不再自己写 material3 的 IconButton/DropdownMenu，两条外观线都经本文件下发：
 * material3 [IconButton]（48dp 触摸区）+ Expressive [DropdownMenuPopup]。
 * COUI 线用无填充色的圆形点击面 + COUI 的按压高光，溢出菜单直接用 COUI 的菜单组件
 * （见 [CouiTopBarOverflowMenu]）。
 */

/**
 * 溢出菜单的一项。
 *
 * @param label 已解析好的条目文案（调用点用 stringResource 解析后传入）。
 * @param onClick 条目点击。
 * @param dividerBefore 在本项上方画一条分组线，用来把条目分成几组。
 */
@Immutable
class TopBarOverflowItem(
    val label: String,
    val onClick: () -> Unit,
    val dividerBefore: Boolean = false,
)

/**
 * 顶栏动作键。
 *
 * @param onClick 点击回调。
 * @param contentDescription 无障碍描述。
 * @param painter 图标：资源图用 painterResource，矢量图用 rememberVectorPainter。
 */
@Composable
fun TopBarActionButton(
    onClick: () -> Unit,
    contentDescription: String?,
    painter: Painter,
    modifier: Modifier = Modifier,
) {
    currentUiStyle().TopBarIconAction(
        onClick = onClick,
        contentDescription = contentDescription,
        painter = painter,
        modifier = modifier,
    )
}

/** 矢量图标版：按钮触摸区域与按压效果沿用组件默认值。 */
@Composable
fun TopBarActionButton(
    onClick: () -> Unit,
    contentDescription: String?,
    materialIcon: ImageVector,
    modifier: Modifier = Modifier,
) {
    TopBarActionButton(
        onClick = onClick,
        contentDescription = contentDescription,
        painter = rememberVectorPainter(materialIcon),
        modifier = modifier,
    )
}

/**
 * 顶栏弹出菜单：动作键 + 分组条目列表。
 *
 * 条目顺序即展示顺序，[TopBarOverflowItem.dividerBefore] 决定分组线位置。
 * @param items 条目列表；为空时调用点不应渲染本组件。
 * @param contentDescription 动作键的无障碍描述。
 * @param painter 动作键图标，由调用点按外观线选好。
 */
@Composable
fun TopBarMenu(
    items: List<TopBarOverflowItem>,
    contentDescription: String?,
    painter: Painter,
    modifier: Modifier = Modifier,
) {
    currentUiStyle().TopBarOverflow(
        items = items,
        contentDescription = contentDescription,
        painter = painter,
        modifier = modifier,
    )
}

/**
 * 顶栏「更多」溢出菜单：图标固定为「更多」的 [TopBarMenu]。
 *
 * @param items 条目列表，顺序即展示顺序；为空时调用点不应渲染本组件。
 * @param contentDescription 动作键的无障碍描述（通常是「更多」）。
 */
@Composable
fun TopBarOverflowMenu(
    items: List<TopBarOverflowItem>,
    contentDescription: String?,
    modifier: Modifier = Modifier,
) {
    // 两条外观线各用自家的「更多」矢量图
    val painter = if (LocalUiMode.current == UiMode.Coui) {
        rememberVectorPainter(CouiIcons.Outlined.More)
    } else {
        rememberVectorPainter(Icons.Filled.MoreVert)
    }
    TopBarMenu(items = items, contentDescription = contentDescription, painter = painter, modifier = modifier)
}

/** material 线动作键：material3 [IconButton]，触摸区与图标配色沿用组件默认值 */
@Composable
internal fun MaterialTopBarActionButton(
    onClick: () -> Unit,
    contentDescription: String?,
    painter: Painter,
    modifier: Modifier = Modifier,
) {
    IconButton(onClick = onClick, modifier = modifier) {
        Icon(painter, contentDescription)
    }
}

/** material 线弹出菜单：动作键 + Expressive [DropdownMenuPopup] 的弹出列表 */
@Composable
internal fun MaterialTopBarOverflowMenu(
    items: List<TopBarOverflowItem>,
    contentDescription: String?,
    painter: Painter,
    modifier: Modifier = Modifier,
) {
    var expanded by remember { mutableStateOf(false) }
    Box(modifier = modifier) {
        IconButton(onClick = { expanded = true }) {
            Icon(painter, contentDescription)
        }
        DropdownMenuPopup(expanded = expanded, onDismissRequest = { expanded = false }) {
            DropdownMenuGroup(
                shapes = MenuDefaults.groupShape(index = 0, count = 1),
                // 条目较多时在菜单内部滚动，避免弹层高度超出可视区域
                modifier = Modifier.verticalScroll(rememberScrollState()),
            ) {
                items.forEachIndexed { index, item ->
                    // 分组线落在组首项上方：material3 的菜单没有分组参数，只能在条目之间插一条分割线
                    if (item.dividerBefore) HorizontalDivider(Modifier.padding(vertical = 4.dp))
                    DropdownMenuItem(
                        text = { Text(item.label) },
                        shape = MenuDefaults.itemShape(index = index, count = items.size).shape,
                        onClick = {
                            expanded = false
                            item.onClick()
                        },
                    )
                }
            }
        }
    }
}

/**
 * COUI 线动作键：有 Mesh 渲染器时按 demo 顶栏按钮样式画材质按钮，否则退回
 * 48dp 纯点击面；两种形态的图标、按压反馈与语义统一由 [CouiTopBarIconButton] 处理。
 */
@Composable
internal fun CouiTopBarActionButton(
    onClick: () -> Unit,
    contentDescription: String?,
    painter: Painter,
    modifier: Modifier = Modifier,
) {
    CouiTopBarIconButton(onClick = onClick, modifier = modifier) {
        CouiIcon(
            painter = painter,
            contentDescription = contentDescription,
            modifier = Modifier.size(24.dp),
            tint = CouiTheme.colorScheme.onSurface,
        )
    }
}

/**
 * COUI 线弹出菜单：动作键 + COUI 菜单弹层 [CouiMenu]。
 *
 * 弹层的材质、位置、分组线、条目按下效果都由 COUI 菜单自己负责，本组件只把锚点挂在动作键上，
 * 并在条目点击后收起弹层。[TopBarOverflowItem.dividerBefore] 直接映射到 COUI 菜单项的
 * dividerBefore，分组线由库绘制。
 */
@Composable
internal fun CouiTopBarOverflowMenu(
    items: List<TopBarOverflowItem>,
    contentDescription: String?,
    painter: Painter,
    modifier: Modifier = Modifier,
) {
    val anchor = rememberCouiMenuAnchor()
    var expanded by remember { mutableStateOf(false) }
    val menuItems = items.mapIndexed { index, item ->
        CouiMenuItem(value = index, text = item.label, dividerBefore = item.dividerBefore)
    }
    Box(modifier = modifier) {
        CouiTopBarActionButton(
            onClick = { anchor.open { expanded = true } },
            contentDescription = contentDescription,
            painter = painter,
            modifier = Modifier.couiMenuAnchor(anchor),
        )
        CouiMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
            items = menuItems,
            onItemClick = { item ->
                expanded = false
                // 菜单项 value 存的是索引：按索引查回当前条目，越界时静默忽略
                items.getOrNull(item.value)?.onClick?.invoke()
            },
            anchor = anchor,
        )
    }
}