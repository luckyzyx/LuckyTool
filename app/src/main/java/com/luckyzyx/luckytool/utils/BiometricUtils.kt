package com.luckyzyx.luckytool.utils

import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.fragment.app.FragmentActivity
import com.luckyzyx.luckytool.BuildConfig

/**
 * 生物识别认证弹窗工具。
 *
 * 统一 PromptInfo 的标题、副标题与允许的认证方式（强/弱生物识别或设备凭据），并封装两种回调形式：
 * 分回调（成功/失败/错误）与直接传入 AuthenticationCallback。调用方需传入前台 [FragmentActivity]。
 */
object BiometricUtils {

    /** 日志标签，标识生物识别相关输出。 */
    val TAG = "BiometricUtils"

    /**
     * 构造认证弹窗配置。
     *
     * 标题固定为 Biometric、副标题为应用包名；允许强/弱生物识别与设备凭据，
     * 因此设备未录入生物特征时仍可用锁屏密码完成认证。
     */
    fun createPromptInfo(): BiometricPrompt.PromptInfo {
        return BiometricPrompt.PromptInfo.Builder().apply {
            setTitle("Biometric")
            setSubtitle(BuildConfig.APPLICATION_ID)
            setAllowedAuthenticators(
                BiometricManager.Authenticators.BIOMETRIC_STRONG or
                        BiometricManager.Authenticators.BIOMETRIC_WEAK or
                        BiometricManager.Authenticators.DEVICE_CREDENTIAL
            )
        }.build()
    }

    /**
     * 弹出生物识别认证，并用三个可选回调分别接收结果。
     *
     * @param activity 前台 Activity，用于承载系统认证弹窗与主线程回调
     * @param onSucceed 认证成功回调，拿到 AuthenticationResult
     * @param onError 认证出错（取消、锁定等）回调，带错误码与描述
     * @param onFailed 单次指纹/人脸识别未通过回调，系统会继续允许重试
     */
    fun showBiometricPrompt(
        activity: FragmentActivity, onSucceed: ((BiometricPrompt.AuthenticationResult) -> Unit)? = null,
        onError: ((Int, CharSequence) -> Unit)? = null, onFailed: (() -> Unit)? = null
    ) {
        return BiometricPrompt(
            activity, activity.mainExecutor,
            object : BiometricPrompt.AuthenticationCallback() {
                /** 认证成功：把认证结果转交给调用方。 */
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                    onSucceed?.let { it(result) }
                }

                /** 单次认证失败：通知调用方，系统弹窗仍保持可重试。 */
                override fun onAuthenticationFailed() {
                    onFailed?.let { it() }
                }

                /** 认证出错或取消：把错误码与错误文案交给调用方处理。 */
                override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                    onError?.let { it(errorCode, errString) }
                }
            }).authenticate(createPromptInfo())
    }

    /**
     * 弹出生物识别认证，结果全部交给调用方提供的 [callback]。
     *
     * 适合需要自行处理成功结果或错误文案的页面；认证请求与 [showBiometricPrompt] 共用同一份 PromptInfo。
     */
    fun showBiometricPrompt(
        activity: FragmentActivity, callback: BiometricPrompt.AuthenticationCallback
    ) {
        return BiometricPrompt(activity, activity.mainExecutor, callback).authenticate(
            createPromptInfo()
        )
    }

}