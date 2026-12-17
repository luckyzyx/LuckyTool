package com.luckyzyx.luckytool.ui.compose.components

import androidx.compose.runtime.Composable

/**
 * 分组渲染的中性条目：key / visible / content 三元组，两条外观线的 Section 实现共用的入参单元。
 *
 * @param key 条目稳定键，供渲染层区分条目与驱动动画
 * @param visible 当前是否显示，false 的条目由渲染层跳过
 * @param content 条目内容
 */
internal data class PrefCardEntry(
    val key: Any?,
    val visible: Boolean,
    val content: @Composable () -> Unit,
)