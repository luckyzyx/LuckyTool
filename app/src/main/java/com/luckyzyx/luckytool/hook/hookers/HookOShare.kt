package com.luckyzyx.luckytool.hook.hookers

import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.luckyzyx.luckytool.hook.scopes.oshare.RemoveOShareCloseCountDown
import com.luckyzyx.luckytool.utils.DexkitUtils
import com.luckyzyx.luckytool.utils.ModulePrefs

/**
 * 互传（com.coloros.oshare）进程的 Hook 装载入口。
 *
 * 在 DexKit 回调内按开关装载移除互传关闭倒计时的 hooker。
 */
object HookOShare : YukiBaseHooker() {

    /** 创建 DexKit 桥，开关开启时装载关闭倒计时移除 hooker；桥只在回调内有效。 */
    override fun onHook() {

        DexkitUtils.create(appInfo.sourceDir) { dexKitBridge ->

            //移除互传关闭倒计时
            if (preferences(ModulePrefs).getBoolean("remove_oshare_close_countdown", false)) {
                loadHooker(RemoveOShareCloseCountDown(dexKitBridge))
            }

        }

    }
}