package org.lsposed.corepatch.hook

import android.annotation.SuppressLint
import com.highcapable.yukihookapi.extension.kavaref.toClass
import com.highcapable.yukihookapi.hook.log.YLog
import org.lsposed.corepatch.Config

/**
 * APK 签名块完整性校验 hook。
 *
 * 拦截 android.util.apk.ApkSigningBlockUtils 中的两个校验方法：
 * 1. parseVerityDigestAndVerifySourceLength：开启“跳过校验”时直接返回数据的前 32 字节摘要；
 * 2. verifyIntegrityForVerityBasedAlgorithm：开启“跳过校验”时跳过原实现（void 方法改用 intercept）。
 * 处理的是系统安装/校验进程（如 system_server）的调用。
 */
object ApkSigningBlockUtilsHook : BaseHook() {
    /** 当前 hooker 的显示名称。 */
    override val name = "ApkSigningBlockUtilsHook"

    /** 定位签名块校验方法并安装 hook；方法缺失会在 onHook 阶段记录错误。 */
    @SuppressLint("PrivateApi")
    override fun hook() {
        val apkSigningBlockUtilsClazz =
            "android.util.apk.ApkSigningBlockUtils".toClass()
        // https://cs.android.com/android/platform/superproject/+/android-9.0.0_r61:frameworks/base/core/java/android/util/apk/ApkSigningBlockUtils.java;l=303
        //Source ApkSigningBlockUtils
        val parseVerityDigestAndVerifySourceLengthMethod =
            apkSigningBlockUtilsClazz.declaredMethods.first { m -> m.name == "parseVerityDigestAndVerifySourceLength" }
        parseVerityDigestAndVerifySourceLengthMethod.hook {
            before {
                if (Config.isBypassVerificationEnabled()) {
                    // 期望结果就是数据前 32 字节摘要；参数缺失或长度不足时保留原实现，避免交出错误切片。
                    val digest = args.getOrNull(0) as? ByteArray
                    if (digest == null || digest.size < 32) {
                        YLog.error("ApkSigningBlockUtilsHook: parseVerityDigestAndVerifySourceLength 参数无效，保持原实现")
                        return@before
                    }
                    result = digest.copyOfRange(0, 32)
                }
            }
        }

        //Source ApkSigningBlockUtils
        val verifyIntegrityForVerityBasedAlgorithmMethod =
            apkSigningBlockUtilsClazz.declaredMethods.first { m -> m.name == "verifyIntegrityForVerityBasedAlgorithm" }
        verifyIntegrityForVerityBasedAlgorithmMethod.hook {
            //经典 before 钩子无法可靠跳过 void 方法的原始调用，改用 intercept
            intercept {
                if (Config.isBypassVerificationEnabled()) {
                    // 返回 null 表示不再执行原校验方法。
                    null
                } else callOriginal()
            }
        }
    }
}