package org.lsposed.corepatch.hook

import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.luckyzyx.luckytool.utils.ModulePrefs
import org.lsposed.corepatch.Config

/**
 * 核心破解各子 hook 的基类。
 *
 * YukiHook 的钩子入口，由 HookCorePatch 逐个装载；出错时由 YukiBaseHooker 统一记录日志。
 * 子类只需在 [hook] 中完成定位与接线，配置绑定已由 [onHook] 统一处理。
 */
abstract class BaseHook : YukiBaseHooker() {
    /** 当前 hooker 的显示名称，子类用具体 hooker 名覆盖以便定位日志。 */
    open val name = "BaseHook"

    /** 统一的进入点：先绑定模块偏好，再执行子类的 [hook]；异常由框架捕获并记录。 */
    final override fun onHook() {
        //LuckyTool：子 hook 读取配置前先绑定 ModulePrefs
        Config.bind(preferences(ModulePrefs))
        hook()
    }

    /** 子类在此定位宿主类/成员并安装 hook，由 [onHook] 调用。 */
    open fun hook() {

    }
}