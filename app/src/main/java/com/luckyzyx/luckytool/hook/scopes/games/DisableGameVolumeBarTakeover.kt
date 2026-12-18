package com.luckyzyx.luckytool.hook.scopes.games

import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.yukihookapi.extension.kavaref.intercept
import com.highcapable.yukihookapi.extension.kavaref.toClass
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker

/** 禁用游戏助手的多应用音量接管，运行在 com.coloros.gamespaceui 进程，让音量条与音量键留在 SystemUI。 */
object DisableGameVolumeBarTakeover : YukiBaseHooker() {

    /** 拦截多应用音量开关读取并恒返回 false，使宿主不挂音量条能力、不向 SystemUI 声明让位。 */
    override fun onHook() {
        //Source LegacyMultiVolumeFeature
        //宿主用 K() 把「多应用音量」开关与机型、权限、云控一起判定，为真才挂上新音量条能力、
        //向 SystemUI 声明 com.oplus.games 1 让系统音量条让位，并开始拦截音量键；
        //这里让开关读取恒为假，能力不挂也不声明让位，音量键与音量条都留在 SystemUI
        "com.oplus.games.legacy.multivolume.LegacyMultiVolumeFeature".toClass().resolve().apply {
            firstMethod { name = "getMultiVolumeSwitch" }.intercept { false }
        }
    }
}