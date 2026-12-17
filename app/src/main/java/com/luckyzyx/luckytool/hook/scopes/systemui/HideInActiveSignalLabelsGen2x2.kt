package com.luckyzyx.luckytool.hook.scopes.systemui

import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.kavaref.extension.VariousClass
import com.highcapable.yukihookapi.extension.kavaref.toClass
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker

/**
 * 隐藏 2x2 信号格里的未激活 SIM 标签，运行在 SystemUI 进程。
 * 在初始化 MobileIconSets 时用 VOLTE_ICON_EX 覆盖 VOLTE_ICON 图标数组；
 * 任一字段缺失时直接跳过，保持宿主默认图标。
 */
object HideInActiveSignalLabelsGen2x2 : YukiBaseHooker() {

    /** 定位 MobileIconSets 并在类初始化时改写 VOLTE 图标字段。 */
    override fun onHook() {
        //Source MobileIconSets -> Companion -> config_isSystemUiExpSignalUi
        VariousClass(
            "com.oplus.systemui.statusbar.policy.MobileIconSets", //C13 C15
            "com.oplusos.systemui.statusbar.policy.MobileIconSets" //C14
        ).toClass(initialize = true).resolve().apply {
            // 版本差异下字段可能不存在，逐个安全取值，缺失即放弃改写
            val volteIcon = firstFieldOrNull { name = "VOLTE_ICON" } ?: return
            val volteIconEx = firstFieldOrNull { name = "VOLTE_ICON_EX" } ?: return
            volteIcon.set(volteIconEx.get<IntArray>() ?: return)
        }
    }
}