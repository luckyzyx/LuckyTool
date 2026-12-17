package com.luckyzyx.luckytool.hook.hookers

import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.luckyzyx.luckytool.hook.scopes.mediacontroller.ForceEnableMediaMusicFluidCloudRipple
import com.luckyzyx.luckytool.utils.getOSVersionCode

/**
 * 媒体控制器（com.oplus.mediacontroller）进程的 Hook 装载入口。
 *
 * 只在系统版本号达到 33 时装载强制启用媒体音乐流体云波纹的 hooker，低版本宿主没有对应实现。
 */
object HookMediaController : YukiBaseHooker() {

    /** 读取系统版本号，满足版本门槛后装载流体云波纹强制启用 hooker。 */
    override fun onHook() {
        val osCode = getOSVersionCode

        //强制启用媒体音乐流体云波纹
        // 宿主从版本 33 起才有对应实现，低版本跳过避免加载无效 hook
        if (osCode >= 33) loadHooker(ForceEnableMediaMusicFluidCloudRipple)
    }
}