package com.luckyzyx.luckytool.hook.hookers

import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.luckyzyx.luckytool.hook.globals.HookGlobalFeatureConfig

/**
 * 跨端互联：iPhone 互通支持由 `HookGlobalFeatureConfig` 里的特性位打开，
 * 互联服务、联系人、蓝牙三个进程各自读取，三处都要各加载一次。
 */
object HookLinker : YukiBaseHooker() {
    /** 加载全局特性表覆盖，让 iPhone 互通等跨端互联特性位在本进程生效 */
    override fun onHook() {
        loadHooker(HookGlobalFeatureConfig)
    }
}