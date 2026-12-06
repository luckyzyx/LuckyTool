package com.luckyzyx.luckytool.hook.hookers

import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.luckyzyx.luckytool.hook.scopes.exsystemservice.RemoveAntiRootDialog
import com.luckyzyx.luckytool.utils.DexkitUtils
import com.luckyzyx.luckytool.utils.ModulePrefs

object HookExSystemService : YukiBaseHooker() {
    override fun onHook() {

        DexkitUtils.create(appInfo.sourceDir) { dexKitBridge ->

            //移除安全警告弹窗
            if (preferences(ModulePrefs).getBoolean("remove_anti_root_dialog", false)) {
                loadHooker(RemoveAntiRootDialog(dexKitBridge))
            }

        }

    }
}