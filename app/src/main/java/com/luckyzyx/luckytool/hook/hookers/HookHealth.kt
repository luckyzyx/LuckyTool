package com.luckyzyx.luckytool.hook.hookers

import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.luckyzyx.luckytool.hook.scopes.health.RemoveHealthRootCheck
import com.luckyzyx.luckytool.utils.DexkitUtils
import com.luckyzyx.luckytool.utils.ModulePrefs

/**
 * 健康（com.heytap.health）进程的装载入口。
 * 开启移除 Root 检测对话框开关时，仅在主进程（进程名读取失败时按可继续处理）创建 DexKit 桥并加载 RemoveHealthRootCheck。
 */
object HookHealth : YukiBaseHooker() {

    /** 判断开关与进程名，条件满足或进程名不可读时在 DexKit 桥内加载 Root 检测对话框移除 hooker */
    override fun onHook() {

        //移除Root检测对话框
        if (!preferences(ModulePrefs).getBoolean("remove_health_root_check_dialog", false)) return

        //弹窗只在主进程带着 MainActivity 触发，子进程（:transport、:once…）装上去只会白付一次 DexKit 初始化
        val process = runCatching { processName }.getOrNull().orEmpty()
        if (process.isNotEmpty() && process != "com.heytap.health") return

        DexkitUtils.create(appInfo.sourceDir) { dexKitBridge ->
            loadHooker(RemoveHealthRootCheck(dexKitBridge))
        }
    }
}