package com.luckyzyx.luckytool.hook.scopes.games

import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.yukihookapi.extension.kavaref.intercept
import com.highcapable.yukihookapi.extension.kavaref.toClass
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker

/** 解锁游戏的旁路充电能力，运行在 com.coloros.gamespaceui 进程。 */
object EnableGameBypassChargingSupport : YukiBaseHooker() {

    /** 拦截 COSAExportedImpl 的旁路充电设备支持查询，恒返回 2 表示支持该能力。 */
    override fun onHook() {
        //Source COSAExportedImpl
        "com.oplus.cosa.exported.COSAExportedImpl".toClass().resolve().apply {
            firstMethod { name = "getBypassChargingDeviceSupport" }.intercept { 2 }
        }
    }
}