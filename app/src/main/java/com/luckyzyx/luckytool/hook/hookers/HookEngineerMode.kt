package com.luckyzyx.luckytool.hook.hookers

import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.luckyzyx.luckytool.hook.scopes.engineermode.UnlockSomeHiddenOptions
import com.luckyzyx.luckytool.utils.ModulePrefs

/**
 * 工程模式进程的装载入口。
 * 开启解锁隐藏选项开关时加载 UnlockSomeHiddenOptions。
 */
object HookEngineerMode : YukiBaseHooker() {
    /** 读取开关并按需加载工程模式隐藏选项解锁 hooker */
    override fun onHook() {
        //解锁部分隐藏选项
        if (preferences(ModulePrefs).getBoolean("unlock_some_hidden_options",false)) {
            loadHooker(UnlockSomeHiddenOptions)
        }
    }
}