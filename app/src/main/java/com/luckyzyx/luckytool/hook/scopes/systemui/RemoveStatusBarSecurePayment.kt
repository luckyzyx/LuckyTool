package com.luckyzyx.luckytool.hook.scopes.systemui

import android.os.Message
import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.kavaref.extension.VariousClass
import com.highcapable.yukihookapi.extension.kavaref.intercept
import com.highcapable.yukihookapi.extension.kavaref.toClass
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.luckyzyx.luckytool.utils.getOSVersionCode

/**
 * 移除状态栏的安全支付（支付环境检测）提示。
 * 运行在 systemui 进程：
 * OS40 及以上拦截 SecurePaymentRepository.updateDetectionState(Int) 并返回 null，跳过检测状态更新；
 * 更低版本拦截 SecurePaymentController 的 handlePaymentDetectionMessage(Message) 并返回 null，跳过支付提示处理。
 */
object RemoveStatusBarSecurePayment : YukiBaseHooker() {
    /** 按系统版本加载对应的安全支付提示处理 hooker。 */
    override fun onHook() {
        val osCode = getOSVersionCode
        if (osCode >= 40) loadHooker(StatusBarSecurePayment)
        else loadHooker(StatusBarSecurePaymentV16)
    }

    /**
     * OS40 及以上：跳过安全支付检测状态更新。
     * 拦截 SecurePaymentRepository.updateDetectionState(Int) 并置空结果，避免进入提示流程。
     */
    object StatusBarSecurePayment : YukiBaseHooker() {
        /** 拦截检测状态更新方法，返回 null 跳过原逻辑。 */
        override fun onHook() {
            //Source SecurePaymentRepository
            "com.oplus.systemui.statusbar.phone.dynamic.pipeline.data.securepayment.SecurePaymentRepository".toClass()
                .resolve().apply {
                    firstMethod {
                        name = "updateDetectionState"
                        parameters(Int::class)
                    }.intercept { null }
                }
        }
    }

    /**
     * 更低版本：跳过支付检测消息处理。
     * 拦截 SecurePaymentController 的 handlePaymentDetectionMessage(Message) 并置空结果。
     */
    object StatusBarSecurePaymentV16 : YukiBaseHooker() {
        /** 拦截支付检测消息处理方法，返回 null 跳过支付提示。 */
        override fun onHook() {
            //Source SecurePaymentController
            VariousClass(
                "com.oplus.systemui.statusbar.phone.securepay.SecurePaymentControllerExImpl", //C12 C13
                "com.oplus.systemui.statusbar.phone.dynamic.SecurePaymentController" //C14
            ).toClass().resolve().apply {
                firstMethod {
                    name = "handlePaymentDetectionMessage"
                    parameters(Message::class)
                }.intercept { null }
            }
        }
    }
}