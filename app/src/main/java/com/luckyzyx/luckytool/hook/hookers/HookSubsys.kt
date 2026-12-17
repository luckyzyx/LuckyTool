package com.luckyzyx.luckytool.hook.hookers

import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.luckyzyx.luckytool.hook.globals.HookGlobalFeatureConfig

/**
 * 子系统：NAS 网络增强模块（`com.oplus.nas`）由 SubsystemApp 在自身进程内加载，
 * 该应用的 `<application android:process="com.oplus.subsys">` 指向独立进程，
 * 而特性表覆盖只对本进程生效，所以必须在 com.oplus.subsys 进程里加载一次，
 * 否则 `OplusNetworkModule` 查询 `oplus.software.radio.vpn_monitor` 得到的仍是原值。
 */
object HookSubsys : YukiBaseHooker() {
    /** 在 com.oplus.subsys 进程内安装全局特性表覆盖，使子系统读到模块下发的配置值。 */
    override fun onHook() {
        loadHooker(HookGlobalFeatureConfig)
    }
}