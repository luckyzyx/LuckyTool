package com.luckyzyx.luckytool.data

import android.content.Context
import android.content.Intent
import android.content.pm.ShortcutInfo
import android.graphics.drawable.Icon
import java.io.Serializable

/**
 * 动态快捷方式定义：保存快捷方式的稳定 ID、标题、图标与点击意图，
 * 供模块快捷方式列表生成 ShortcutInfo 并启用/停用；实现 Serializable。
 */
data class ShortcutBean(
    /** 快捷方式唯一 ID，同时作为模块偏好状态键与 ShortcutInfo 的 id */
    val key: String,
    /** 快捷方式显示标题，写入 ShortcutInfo 的 shortLabel */
    val label: String,
    /** 快捷方式图标，可为 null */
    val icon: Icon? = null,
    /** 点击快捷方式时拉起的 Intent；构造时通常为空，之后由快捷方式工具按 key 填充 */
    var intent: Intent? = null,
) : Serializable {

    /**
     * 构建系统动态快捷方式的 ShortcutInfo：设置短标题、图标，并在存在 intent 时设置点击目标。
     * 调用方需保证 [key] 与 [label] 非空（默认列表构建时会剔除空白项）。
     */
    fun toShortcutInfo(context: Context): ShortcutInfo {
        return ShortcutInfo.Builder(context, key).apply {
            setShortLabel(label)
            setIcon(icon)
            // 未设置点击意图时仍创建快捷方式，由宿主决定点击行为
            intent?.let { setIntent(it) }
        }.build()
    }
}