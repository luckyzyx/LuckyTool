package com.luckyzyx.luckytool.hook.hookers

import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.luckyzyx.luckytool.hook.scopes.keyguardpersonality.KeyGuardPersonalityRedMode
import com.luckyzyx.luckytool.utils.getOSVersionCode

/**
 * 锁屏个性化相关进程的装载入口。
 * oplus OS 版本 40 及以上的锁屏个性化使用独立的红一实现，此时加载 KeyGuardPersonalityRedMode。
 */
object HookKeyguardPersonality : YukiBaseHooker() {
    /** 读取 oplus OS 版本，40 及以上加载锁屏个性化红一 hooker */
    override fun onHook() {
        val osCode = getOSVersionCode

        //锁屏红一
        //版本门槛：仅 osCode 40 及以上加载
        if (osCode >= 40) loadHooker(KeyGuardPersonalityRedMode)

    }
}