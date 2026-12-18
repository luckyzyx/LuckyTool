package com.luckyzyx.luckytool.hook.hookers

import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.luckyzyx.luckytool.hook.globals.HookGlobalSystemProperties
import com.luckyzyx.luckytool.hook.scopes.claw.RemoveRootDetection
import com.luckyzyx.luckytool.utils.DexkitUtils
import com.luckyzyx.luckytool.utils.ModulePrefs

/**
 * 原子隐私系统（Claw）进程的装载入口。
 * 全局系统属性覆盖始终加载；开启移除 Root 检测开关时，在 DexKit 桥内加载 RemoveRootDetection
 * 按混淆结果定位宿主检测逻辑。
 */
object HookClaw : YukiBaseHooker() {
    /** 先加载全局系统属性覆盖，再在 DexKit 桥内按开关加载 Root 检测移除 hooker */
    override fun onHook() {
        loadHooker(HookGlobalSystemProperties)

        DexkitUtils.create(appInfo.sourceDir) { dexKitBridge ->

            //移除Root检测
            if (preferences(ModulePrefs).getBoolean("remove_root_detection", false)) {
                loadHooker(RemoveRootDetection(dexKitBridge))
            }

        }

    }
}