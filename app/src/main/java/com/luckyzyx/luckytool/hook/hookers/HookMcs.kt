package com.luckyzyx.luckytool.hook.hookers

import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.luckyzyx.luckytool.hook.globals.HookGlobalSystemProperties

/**
 * 系统消息（MCS）：`HookGlobalSystemProperties` 里 `packageName == "com.heytap.mcs"` 推出的
 * `ro.vendor.oplus.regionmark` 只覆盖本进程读到的系统属性，所以 mcs 进程必须单独加载一次。
 */
object HookMcs : YukiBaseHooker() {
    override fun onHook() {
        loadHooker(HookGlobalSystemProperties)
    }
}