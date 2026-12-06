package com.luckyzyx.luckytool.hook.hookers

import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.luckyzyx.luckytool.hook.globals.HookGlobalFeatureConfig

/**
 * 护眼：纸张纹理调节由 `HookGlobalFeatureConfig` 里的特性位打开，
 * 特性表覆盖只对本进程生效，所以必须在 com.oplus.eyeprotect 进程里加载一次，
 * 否则开关打开也不会出现对应设置项。
 */
object HookEyeProtect : YukiBaseHooker() {
    override fun onHook() {
        loadHooker(HookGlobalFeatureConfig)
    }
}