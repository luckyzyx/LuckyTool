package com.luckyzyx.luckytool.hook.hookers

import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.luckyzyx.luckytool.hook.scopes.wirelesssettings.ForceAirPodsSupport
import com.luckyzyx.luckytool.hook.scopes.wirelesssettings.HideUnsupportedAirPodsFunctions
import com.luckyzyx.luckytool.hook.scopes.wirelesssettings.EnableWifiDetailsDisplayGateway
import com.luckyzyx.luckytool.utils.DexkitUtils
import com.luckyzyx.luckytool.utils.ModulePrefs

/**
 * 无线设置功能入口：在无线设置宿主进程内按开关加载 WiFi 详情页网关显示 hooker。
 */
object HookWirelessSettings : YukiBaseHooker() {
    /** 在一个 DexKit 桥生命周期内按模块开关安装 WiFi 详情页网关显示 hooker。 */
    override fun onHook() {
        val prefs = preferences(ModulePrefs)
        //AirPods 识别：显示左右耳电量 / 原生 AirPods 支持
        val airPods = prefs.getBoolean("enable_native_airpods_support", false) ||
                prefs.getBoolean("show_airpods_left_right_battery", false)
        //我的设备不含 AirPods 设置页时隐藏「耳机功能」入口
        if (airPods) loadHooker(HideUnsupportedAirPodsFunctions)

        DexkitUtils.create(appInfo.sourceDir) { dexKitBridge ->

            if (airPods) loadHooker(ForceAirPodsSupport(dexKitBridge))

            //启用WiFi详情显示网关
            if (preferences(ModulePrefs).getBoolean("enable_wifi_details_display_gateway", false)) {
                loadHooker(EnableWifiDetailsDisplayGateway(dexKitBridge))
            }

        }
    }
}