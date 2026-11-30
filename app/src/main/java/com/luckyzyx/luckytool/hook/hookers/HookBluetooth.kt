package com.luckyzyx.luckytool.hook.hookers

import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.yukihookapi.extension.kavaref.hook
import com.highcapable.yukihookapi.extension.kavaref.toClassOrNull
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.highcapable.yukihookapi.hook.log.YLog
import com.luckyzyx.luckytool.utils.ModulePrefs
import org.lsposed.lsparanoid.Obfuscate

@Obfuscate
object HookBluetooth : YukiBaseHooker() {
    override fun onHook() {
        //原生 AirPods 支持：系统自带的 AirPods 连接（国内版启用），与 LibrePods 等应用冲突
        if (!preferences(ModulePrefs).getBoolean("enable_native_airpods_support", false)) return
        //Source OplusBtFeatureConfigHelper hasAirpodsFeature (persist.bluetooth.airpods_support)
        "com.oplus.bluetooth.utils.OplusBtFeatureConfigHelper".toClassOrNull()
            ?.resolve()?.optional(silent = true)
            ?.firstMethodOrNull {
                name = "hasAirpodsFeature"
                emptyParameters()
            }?.hook {
                before { result = true }
            } ?: YLog.warn("LuckyTool: OplusBtFeatureConfigHelper.hasAirpodsFeature not found")
    }
}
