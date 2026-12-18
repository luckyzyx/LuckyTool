package com.luckyzyx.luckytool.hook.scopes.android

import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.kavaref.extension.VariousClass
import com.highcapable.yukihookapi.extension.kavaref.intercept
import com.highcapable.yukihookapi.extension.kavaref.toClass
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.luckyzyx.luckytool.utils.ModulePrefs

/** 移除 VPN 已激活的常驻通知：拦截系统 VPN 辅助类的发通知方法，开关开启时直接跳过。 */
object RemoveVPNActiveNotification : YukiBaseHooker() {
    /** 读取开关并安装 showNotification 的链式拦截，兼容不同版本的宿主实现类 */
    override fun onHook() {
        val isEnable = preferences(ModulePrefs).getBoolean("remove_vpn_active_notification", false)

        //Source OplusVpnHelper
        VariousClass(
            "com.android.server.connectivity.VpnExtImpl", //C12 C13 C14
            "com.android.server.connectivity.OplusVpnHelper"
        ).toClass().resolve().apply {
            firstMethod { name = "showNotification" }.intercept { if (isEnable) null else proceed() }
        }
    }
}