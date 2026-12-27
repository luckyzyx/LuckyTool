package com.luckyzyx.luckytool.ui.compose.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.MutableIntState
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.semantics.clearAndSetSemantics

/** 每个弹窗独立控制显隐，只有支持退场动画的窗口才把 [panel] 挂在卡片上。 */
internal data class DialogPresentation(val visible: Boolean, val panel: Modifier)

internal val LocalDialogPresentation = compositionLocalOf { DialogPresentation(true, Modifier) }

@Composable
internal fun DialogHost(visible: Boolean, content: @Composable () -> Unit) {
    DialogHost(request = if (visible) Unit else null) { content() }
}

/**
 * 业务关闭时立即向 COUI 传 visible = false，卡片真正移除后再释放这次请求和编辑状态。
 * 以卡片的挂载周期为准，兼容动画反向和关闭动画。Material 和自绘窗口仍随请求关闭。
 */
@Composable
internal fun <T : Any> DialogHost(request: T?, content: @Composable (T) -> Unit) {
    val attached = remember { mutableIntStateOf(0) }
    if (request == null && attached.intValue == 0) return

    var lastRequest by remember { mutableStateOf(request) }
    if (request != null) SideEffect { lastRequest = request }
    val current = request ?: lastRequest ?: return
    // 阶段切换时旧卡片退场、新卡片入场可以重叠。最外层请求等最后一张卡片退出。
    val parent = LocalDialogPresentation.current
    val visible = request != null && parent.visible
    val presentation = remember(parent, visible) {
        val panel = parent.panel.then(DialogAttachment(attached))
        // 退场画面仍在窗口内，不能再触发列表选择、提交或无障碍点击。
        val modifier = if (visible) panel else panel
            .clearAndSetSemantics { }
            .onPreviewKeyEvent { true }
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) awaitPointerEvent(PointerEventPass.Initial).changes.forEach { it.consume() }
                }
            }
        DialogPresentation(visible, modifier)
    }
    CompositionLocalProvider(LocalDialogPresentation provides presentation) {
        content(current)
    }
}

/** InputDialog 没有正文插槽，普通弹窗和输入弹窗都用库实际挂载的卡片观察窗口生命周期。 */
private data class DialogAttachment(val attached: MutableIntState) : ModifierNodeElement<DialogAttachmentNode>() {
    override fun create() = DialogAttachmentNode(attached)

    override fun update(node: DialogAttachmentNode) {
        if (node.isAttached) {
            node.attached.intValue--
            attached.intValue++
        }
        node.attached = attached
    }
}

private class DialogAttachmentNode(var attached: MutableIntState) : Modifier.Node() {
    override fun onAttach() {
        attached.intValue++
    }

    override fun onDetach() {
        attached.intValue--
    }
}
