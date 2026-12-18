package com.luckyzyx.luckytool.hook.hookers

import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.luckyzyx.luckytool.hook.globals.HookGlobalFeatureConfig
import com.luckyzyx.luckytool.hook.scopes.gesture.CustomAonGestureScrollPageWhitelist
import com.luckyzyx.luckytool.utils.DexkitUtils
import com.luckyzyx.luckytool.utils.ModulePrefs

/**
 * 手势服务进程的装载入口。
 * 先加载全局特性表覆盖，再在 DexKit 桥内按开关加载强制启用 AoN 手势滚动的页面白名单 hooker。
 */
object HookGesture : YukiBaseHooker() {
    /** 加载全局特性配置，并在 DexKit 桥内按开关加载 AoN 手势滚动页面白名单 hooker */
    override fun onHook() {
        loadHooker(HookGlobalFeatureConfig)

        //桥只在本次 create 回调内有效，白名单 hooker 需在回调里完成定位
        DexkitUtils.create(appInfo.sourceDir) { dexKitBridge ->
            //自定义强制启用 AoN 手势滚动的页面白名单
            if (preferences(ModulePrefs).getBoolean("force_enable_aon_gestures", false)) {
                loadHooker(CustomAonGestureScrollPageWhitelist(dexKitBridge))
            }
        }
    }
}