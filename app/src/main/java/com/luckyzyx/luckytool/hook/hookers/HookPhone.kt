package com.luckyzyx.luckytool.hook.hookers

import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.luckyzyx.luckytool.hook.globals.HookGlobalFeatureConfig
import com.luckyzyx.luckytool.hook.globals.HookGlobalSystemProperties
import com.luckyzyx.luckytool.hook.scopes.phone.ForceDisplaySIMSomeSwitch
import com.luckyzyx.luckytool.utils.DexkitUtils

/**
 * 电话（com.android.phone）进程的 Hook 装载入口。
 *
 * 加载全局特性配置与系统属性覆盖，并在 DexKit 回调内安装强制显示部分 SIM 开关的 hooker。
 */
object HookPhone : YukiBaseHooker() {

    /** 装载全局特性与系统属性覆盖，再通过 DexKit 定位宿主并安装 SIM 开关强制显示 hook。 */
    override fun onHook() {
        loadHooker(HookGlobalFeatureConfig)
        loadHooker(HookGlobalSystemProperties)

        DexkitUtils.create(appInfo.sourceDir) { dexKitBridge ->
            //强制显示部分开关
            loadHooker(ForceDisplaySIMSomeSwitch(dexKitBridge))
        }
    }
}