package com.luckyzyx.luckytool.hook.scopes.wirelesssettings

import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.yukihookapi.extension.kavaref.hook
import com.highcapable.yukihookapi.extension.kavaref.toClass
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.luckyzyx.luckytool.utils.DexkitUtils.checkDataList
import org.lsposed.lsparanoid.Obfuscate
import org.luckypray.dexkit.DexKitBridge

/**
 * 无线设置识别 AirPods
 *
 * 蓝牙设置只有在 FeatureOption.isSupportAirPods（读取 persist.bluetooth.airpods_support，国内版为 true）
 * 且蓝牙服务确认是 AirPods 时，才把设备当作 AirPods，摘要显示「左 xx% 右 xx%」。
 * 这里只让无线设置认为支持 AirPods，不改蓝牙进程，因此不会启动系统自带的 AirPods 连接；
 * 左右耳电量来自 LibrePods 等应用写入的电量。
 * 直接 hook 该方法而不是伪造系统属性：无线设置经 AOT 编译后属性读取可能被内联，属性 hook 不生效。
 */
@Obfuscate
class ForceAirPodsSupport(val dexKitBridge: DexKitBridge) : YukiBaseHooker() {
    override fun onHook() {
        //Source FeatureOption isSupportAirPods
        dexKitBridge.findMethod {
            matcher {
                usingStrings("persist.bluetooth.airpods_support")
                returnType("boolean")
                paramCount(0)
            }
        }.apply {
            checkDataList("isSupportAirPods")
            val data = single()
            data.className.toClass().resolve().firstMethod {
                name = data.methodName
                emptyParameters()
            }.hook {
                before { result = true }
            }
        }
    }
}
