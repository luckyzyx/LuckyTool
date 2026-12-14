package com.luckyzyx.luckytool.hook.scopes.exsystemservice

import android.app.Service
import android.content.Intent
import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.yukihookapi.extension.kavaref.intercept
import com.highcapable.yukihookapi.extension.kavaref.toClass
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.luckyzyx.luckytool.utils.DexkitUtils.checkDataList
import org.luckypray.dexkit.DexKitBridge

/**
 * 兜底拦截验证码悬浮窗服务。
 *
 * 宿主应用启动时若未按 feature 门控，验证码服务仍会在 onStartCommand 注册监听；
 * 跳过 onStartCommand 即不注册监听，与上层 feature 覆写互为兜底。
 */
class RemoveVerificationCodeFloatingWindow(val dexKitBridge: DexKitBridge) : YukiBaseHooker() {

    companion object {
        private const val VERIFY_CODE_SERVICE =
            "com.oplus.exsystemservice.verifycode.OplusVerificationCodeService"
        private const val LOG_NAME = "RemoveVerificationCodeFloatingWindow"
    }

    override fun onHook() {
        dexKitBridge.findClass {
            matcher {
                className(VERIFY_CODE_SERVICE)
            }
        }.apply {
            checkDataList("$LOG_NAME find service class")
            if (isNullOrEmpty()) return
            single().name.toClass().resolve().apply {
                firstMethodOrNull {
                    name = "onStartCommand"
                    parameters(Intent::class, Int::class, Int::class)
                    returnType = Int::class
                }?.intercept { Service.START_NOT_STICKY }
            }
        }
    }
}