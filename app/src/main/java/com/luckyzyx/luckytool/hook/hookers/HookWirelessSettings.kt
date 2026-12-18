package com.luckyzyx.luckytool.hook.hookers

import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.luckyzyx.luckytool.hook.scopes.wirelesssettings.EnableWifiDetailsDisplayGateway
import com.luckyzyx.luckytool.utils.DexkitUtils
import com.luckyzyx.luckytool.utils.ModulePrefs

/**
 * 无线设置功能入口：在无线设置宿主进程内按开关加载 WiFi 详情页网关显示 hooker。
 */
object HookWirelessSettings : YukiBaseHooker() {
    /** 在一个 DexKit 桥生命周期内按模块开关安装 WiFi 详情页网关显示 hooker。 */
    override fun onHook() {

        DexkitUtils.create(appInfo.sourceDir) { dexKitBridge ->

            //启用WiFi详情显示网关
            if (preferences(ModulePrefs).getBoolean("enable_wifi_details_display_gateway", false)) {
                loadHooker(EnableWifiDetailsDisplayGateway(dexKitBridge))
            }

        }
    }
}