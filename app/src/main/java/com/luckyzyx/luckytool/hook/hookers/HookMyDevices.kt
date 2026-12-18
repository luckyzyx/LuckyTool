package com.luckyzyx.luckytool.hook.hookers

import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.luckyzyx.luckytool.hook.globals.HookGlobalSystemProperties

/**
 * 我的设备 / 互联配件：飞牛云 NAS 选项经 `HookGlobalSystemProperties` 把
 * `ro.oplus.feiniunas.support` 覆盖成 true，属性覆盖只对本进程生效，
 * 所以这两个包各自都要加载一次。
 */
object HookMyDevices : YukiBaseHooker() {

    /** 在我的设备与互联配件进程装载系统属性覆盖 hooker，使飞牛云 NAS 支持标记在本进程生效。 */
    override fun onHook() {
        loadHooker(HookGlobalSystemProperties)
    }
}