package com.luckyzyx.luckytool.hook.scopes.soundrecorder

import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.yukihookapi.extension.kavaref.intercept
import com.highcapable.yukihookapi.extension.kavaref.toClass
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker

/**
 * 让录音机应用以 realme 设备身份运行，运行在录音机进程。
 * 拦截 BaseUtil.isRealme 并恒返回 true，使宿主启用 realme 专属的录音功能。
 */
object HookBaseUtil : YukiBaseHooker() {
    /** 安装 hook：让 BaseUtil.isRealme 恒返回 true */
    override fun onHook() {
        //Source BaseUtil
        "com.soundrecorder.base.utils.BaseUtil".toClass().resolve().apply {
            firstMethod { name = "isRealme" }.intercept { true }
        }
    }
}