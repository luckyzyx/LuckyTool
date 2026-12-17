package org.lsposed.corepatch.hook

import android.annotation.SuppressLint
import android.os.Build
import com.highcapable.yukihookapi.extension.kavaref.toClass
import com.highcapable.yukihookapi.hook.log.YLog
import org.lsposed.corepatch.Config

/**
 * VerifyingSession 的安装期验证代理绕过 hook。
 *
 * 仅在 Android 14 及以上、且“禁用验证代理”开启时生效：在 handleStartVerify 前给会话的
 * mInstallFlags 置位 INSTALL_DISABLE_VERIFICATION，并让 isAdbVerificationEnabled 返回 false。
 */
object VerifyingSessionHook : BaseHook() {

    /** hook 名称，用于日志输出与框架识别。 */
    override val name = "VerifyingSessionHook"

    /** Android 安装标志位：禁用安装期验证代理。 */
    private const val INSTALL_DISABLE_VERIFICATION = 0x00080000

    /** 在 Android 14+ 上解析 VerifyingSession 的字段与方法并安装 hook。 */
    @SuppressLint("PrivateApi")
    override fun hook() {
        // mInstallFlags 与相关方法仅存在于 Android 14 及以上
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            return
        }

        val verifyingSessionClazz =
            "com.android.server.pm.VerifyingSession".toClass()

        val installFlagsField =
            verifyingSessionClazz.getDeclaredField("mInstallFlags").apply { isAccessible = true }
        //Source VerifyingSession
        val handleStartVerifyMethod =
            verifyingSessionClazz.declaredMethods.first { m -> m.name == "handleStartVerify" }
        handleStartVerifyMethod.hook {
            before {
                if (Config.isDisableVerificationAgentEnabled()) {
                    val session = instanceOrNull ?: return@before
                    // 反射读写标志位失败时记录日志并保持原 flags，让宿主按原流程继续验证
                    runCatching {
                        installFlagsField.setInt(
                            session,
                            installFlagsField.getInt(session) or INSTALL_DISABLE_VERIFICATION
                        )
                    }.onFailure {
                        YLog.error("VerifyingSessionHook: failed to set INSTALL_DISABLE_VERIFICATION", it)
                    }
                }
            }
        }

        //Source VerifyingSession
        val isAdbVerificationEnabledMethod =
            verifyingSessionClazz.declaredMethods.first { m ->
                m.name == "isAdbVerificationEnabled" &&
                    m.returnType == Boolean::class.java
            }

        isAdbVerificationEnabledMethod.hook {
            before {
                if (Config.isDisableVerificationAgentEnabled()) {
                    result = false
                }
            }
        }
    }
}