package com.luckyzyx.luckytool.hook.hookers

import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.luckyzyx.luckytool.hook.globals.HookGlobalFeatureConfig

/**
 * 设置存储（com.android.providers.settings）进程的 Hook 装载入口。
 *
 * 该进程在启动时会读取 OplusFeatureConfigManager 的特性开关来决定 screen_off_timeout 的合法取值；
 * 这里装载全局特性覆写，让模块里开启的永不息屏特性在设置存储进程同样生效，避免重启后被回退为默认超时。
 */
object HookSettingsProviders : YukiBaseHooker() {

    /** 装载全局特性配置，覆盖设置存储进程查询到的特性开关。 */
    override fun onHook() {
        loadHooker(HookGlobalFeatureConfig)
    }
}