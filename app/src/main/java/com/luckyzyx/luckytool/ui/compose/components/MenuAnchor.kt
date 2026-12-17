package com.luckyzyx.luckytool.ui.compose.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import com.itos.coui.menu.CouiMenuAnchor
import com.luckyzyx.luckytool.ui.compose.components.material.trackPressPosition

/**
 * 一条弹层锚点：记录触发菜单的那次点击落在哪，供不画触发器的弹层按点击位置展开。
 *
 * 两条外观线的定位机制不同，都由这一个对象转交：
 * - COUI 线用库的 [CouiMenuAnchor]：它按创建时所在的窗口读可见区域，必须在弹窗自己的窗口子组合里
 *   创建，所以由弹窗内容首次组合时调 [bindCoui] 绑定，按钮点击时经 [open] 把触点复制成菜单锚点。
 * - Material 线记按压点的窗口坐标 [pressWindow]，弹层再换算成相对自身布局原点的偏移。
 *
 * 没有触点记录（键盘、无障碍点击）时 [open] 只执行原动作，弹层退回默认位置。
 */
@Stable
internal class MenuAnchor {

    /** COUI 线的菜单锚点：弹窗窗口内组合后才非空，为空表示尚未绑定 */
    internal var coui: CouiMenuAnchor? by mutableStateOf(null)
        private set

    /** Material 线最近一次按压点的窗口坐标；按下时更新，供弹层换算锚点偏移 */
    internal var pressWindow: Offset? by mutableStateOf(null)
        private set

    /** 接收按压的节点布局坐标，用来把本地按压点换算到窗口坐标；布局变化时由 [attachCoordinates] 更新 */
    private var pressCoordinates: LayoutCoordinates? = null

    /** 绑定 COUI 菜单锚点；传 null 解除绑定，弹窗离开组合时由内容侧清理 */
    internal fun bindCoui(anchor: CouiMenuAnchor?) {
        coui = anchor
    }

    /** 只解除 [anchor] 自己的绑定：横竖屏切换时新旧弹窗交替销毁，不会误清刚绑上的新锚点 */
    internal fun unbindCoui(anchor: CouiMenuAnchor) {
        if (coui === anchor) coui = null
    }

    /** 换算出按压点的窗口坐标并写进 [pressWindow]；节点已离开窗口时不记，避免留下失效坐标 */
    private fun recordPress(localPosition: Offset) {
        val coordinates = pressCoordinates?.takeIf { it.isAttached } ?: return
        pressWindow = coordinates.localToWindow(localPosition)
    }

    /** 更新按压点的布局基准；[Modifier.trackMenuPress] 随布局变化回调 */
    internal fun attachCoordinates(coordinates: LayoutCoordinates?) {
        pressCoordinates = coordinates
    }

    /** 收到按下事件时用最新布局坐标换算窗口坐标；[Modifier.trackMenuPress] 回调，只记录不消费事件 */
    internal fun onPress(localPosition: Offset) {
        recordPress(localPosition)
    }

    /**
     * 触发菜单展开：COUI 线把最近一次触点交给库锚点复制成菜单锚点，再执行 [onOpen]；
     * 没有绑定 COUI 锚点时直接执行 [onOpen]。
     */
    internal fun open(onOpen: () -> Unit) {
        val anchor = coui
        if (anchor != null) anchor.open(onOpen) else onOpen()
    }
}

/** 记住一条弹层锚点，生命周期跟随调用它的组合 */
@Composable
internal fun rememberMenuAnchor(): MenuAnchor = remember { MenuAnchor() }

/**
 * 观察节点上的按压位置：布局变化时更新坐标基准，每次按下把按压点换算成窗口坐标写进 [anchor]。
 * 只观察不消费事件，不影响节点自己的点击与长按。
 */
internal fun Modifier.trackMenuPress(anchor: MenuAnchor): Modifier =
    onGloballyPositioned { anchor.attachCoordinates(it) }.trackPressPosition { anchor.onPress(it) }