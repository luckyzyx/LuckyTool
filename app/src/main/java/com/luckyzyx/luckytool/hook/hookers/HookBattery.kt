package com.luckyzyx.luckytool.hook.hookers

import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.luckyzyx.luckytool.hook.globals.HookGlobalFeatureConfig
import com.luckyzyx.luckytool.hook.globals.HookGlobalFeatureProvider
import com.luckyzyx.luckytool.hook.scopes.battery.DisplayModuleCalculatesBatteryHealthData
import com.luckyzyx.luckytool.hook.scopes.battery.HookBatteryNotify
import com.luckyzyx.luckytool.hook.scopes.battery.KeepGoogleServicesNetwork
import com.luckyzyx.luckytool.hook.scopes.battery.LauncherHighTempreatureProtection
import com.luckyzyx.luckytool.hook.scopes.battery.RemoveBatteryRestrictPlugin
import com.luckyzyx.luckytool.hook.scopes.battery.RemoveBatteryTemperatureControl
import com.luckyzyx.luckytool.hook.scopes.battery.UnlockStartupLimit
import com.luckyzyx.luckytool.utils.A13
import com.luckyzyx.luckytool.utils.DexkitUtils
import com.luckyzyx.luckytool.utils.ModulePrefs
import com.luckyzyx.luckytool.utils.SDK

/**
 * 电池相关进程的装载入口。
 * 先加载全局特性配置；Android 13 以下先用一次空的 DexKit 初始化探测桥能否加载，
 * 再在 DexKit 桥内装配特性提供者、电池通知、自启动数量限制、温控与限制插件 hooker，
 * 最后按开关加载不依赖 DexKit 的 Google 服务保网与电池健康数据 hooker。
 */
object HookBattery : YukiBaseHooker() {
    /** 读取 Android SDK 与偏好开关，按顺序加载电池相关子 hooker；桥不可用时放弃后续加载 */
    override fun onHook() {
        loadHooker(HookGlobalFeatureConfig)

        //Android 13 以下先探测 DexKit 本地库能否加载（旧宿主可能缺少该库），失败则整体放弃
        if (SDK < A13) try {
            DexkitUtils.create(appInfo.sourceDir).close()
        } catch (_: UnsatisfiedLinkError) {
            return
        }

        //桥只在本次 create 回调内有效，子 hooker 需在回调里完成 DexKit 定位
        DexkitUtils.create(appInfo.sourceDir) { dexKitBridge ->
            //向本进程提供模块覆盖后的全局特性表
            loadHooker(HookGlobalFeatureProvider(dexKitBridge))
            //电池通知
            loadHooker(HookBatteryNotify(dexKitBridge))
            //解锁自启动数量限制（放宽宿主默认上限）；按版本门槛仅 Android 13 及以上加载
            if (preferences(ModulePrefs).getBoolean("unlock_startup_limit", false)) {
                if (SDK >= A13) loadHooker(UnlockStartupLimit(dexKitBridge))
            }
            //移除电池温度控制
            if (preferences(ModulePrefs).getBoolean("remove_battery_temperature_control", false)) {
                loadHooker(RemoveBatteryTemperatureControl(dexKitBridge))
                loadHooker(LauncherHighTempreatureProtection(dexKitBridge))
            }
            //移除电池限制插件
            if (preferences(ModulePrefs).getBoolean("remove_battery_restrict_plugin", false)) {
                loadHooker(RemoveBatteryRestrictPlugin(dexKitBridge))
            }
        }

        //阻止电池组件在 Google 连通性探测失败后给 Google 服务禁网
        if (preferences(ModulePrefs).getBoolean("keep_google_services_network", false)) {
            loadHooker(KeepGoogleServicesNetwork)
        }

        //显示模块计算电池健康数据
        //显示模块计算电池健康数据；按版本门槛仅 Android 13 及以上加载
        if (preferences(ModulePrefs).getBoolean("open_battery_health", false)) {
            if (SDK >= A13) loadHooker(DisplayModuleCalculatesBatteryHealthData)
        }
    }
}