package org.lsposed.corepatch.hook

import android.annotation.SuppressLint
import android.os.Build
import com.highcapable.yukihookapi.extension.kavaref.toClass
import org.lsposed.corepatch.Config

/**
 * Android 13 安装校验参数 hook。
 *
 * 拦截 com.android.server.pm.VerificationParams.isVerificationEnabled()，
 * 开启“关闭验证代理”时返回 false，阻止安装流程启动安装包验证器。仅 Android 13 存在该类与方法。
 */
object VerificationParamsHook: BaseHook() {
    /** 当前 hooker 的显示名称。 */
    override val name = "VerificationParamsHook"

    /** 仅 Android 13 生效：定位 VerificationParams 并改写 isVerificationEnabled 的返回值。 */
    @SuppressLint("PrivateApi")
    override fun hook() {
        // 该类在 Android 14 已移除，限定只在 Android 13 上安装，避免误伤其他版本的安装流程。
        if (Build.VERSION.SDK_INT != Build.VERSION_CODES.TIRAMISU) {
            return
        }

        val verificationParamsClazz = "com.android.server.pm.VerificationParams".toClass()

        //Source VerificationParams
        val isVerificationEnabledMethod = verificationParamsClazz.declaredMethods.first { m -> m.name == "isVerificationEnabled" }
        isVerificationEnabledMethod.hook {
            before {
                // 仅当用户开启“关闭验证代理”时短路为 false，保持宿主默认行为。
                if (Config.isDisableVerificationAgentEnabled()) {
                    result = false
                }
            }
        }
    }
}