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
 * 兜底拦截验证码悬浮窗服务，运行在 com.oplus.exsystemservice 进程。
 *
 * 宿主应用启动时若未按 feature 门控，验证码服务仍会在 onStartCommand 注册监听；
 * 跳过 onStartCommand 即不注册监听，与上层 feature 覆写互为兜底。
 * @param dexKitBridge 宿主 APK 的 DexKit 桥，仅在 [onHook] 内有效
 */
class RemoveVerificationCodeFloatingWindow(val dexKitBridge: DexKitBridge) : YukiBaseHooker() {

    /** 验证码服务定位与日志所需的常量 */
    companion object {
        /** 验证码悬浮窗服务的宿主类全名，固定不混淆，可直接按类名定位 */
        private const val VERIFY_CODE_SERVICE =
            "com.oplus.exsystemservice.verifycode.OplusVerificationCodeService"
        /** DexKit 查询日志前缀，用于定位具体哪一步没有命中 */
        private const val LOG_NAME = "RemoveVerificationCodeFloatingWindow"
    }

    /** 定位验证码服务类并拦截其 onStartCommand，直接返回 START_NOT_STICKY 阻止注册监听；类缺失时跳过。 */
    override fun onHook() {
        //Source OplusVerificationCodeService
        val serviceClass = dexKitBridge.findClass {
            matcher {
                className(VERIFY_CODE_SERVICE)
            }
        }.checkDataList("$LOG_NAME find service class").singleOrNull() ?: return
        serviceClass.name.toClass().resolve().apply {
            firstMethodOrNull {
                name = "onStartCommand"
                parameters(Intent::class, Int::class, Int::class)
                returnType = Int::class
            }?.intercept { Service.START_NOT_STICKY }
        }
    }
}