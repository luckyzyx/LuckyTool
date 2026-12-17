package com.luckyzyx.luckytool.hook.hookers

import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.luckyzyx.luckytool.hook.scopes.keyguardclock.KeyGuardcLockRedMode
import com.luckyzyx.luckytool.utils.DexkitUtils
import com.luckyzyx.luckytool.utils.getOSVersionCode

/**
 * 锁屏时钟相关进程的装载入口。
 * oplus OS 版本低于 40 的宿主锁屏时钟仍使用需要按混淆结果改写的红一实现，
 * 此时在 DexKit 桥内加载 KeyGuardcLockRedMode。
 */
object HookKeyguardClock : YukiBaseHooker() {
    /** 读取 oplus OS 版本，低于 40 时在 DexKit 桥内加载锁屏时钟红一 hooker */
    override fun onHook() {
        val osCode = getOSVersionCode

        DexkitUtils.create(appInfo.sourceDir) { dexKitBridge ->
            //锁屏时钟
            //版本门槛：仅 osCode 40 以下加载；更高的版本不安装该 hook
            if (osCode < 40) loadHooker(KeyGuardcLockRedMode(dexKitBridge))
        }

    }
}