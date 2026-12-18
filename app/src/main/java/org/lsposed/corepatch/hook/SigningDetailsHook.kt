package org.lsposed.corepatch.hook

import android.annotation.SuppressLint
import android.os.Build
import com.highcapable.yukihookapi.extension.kavaref.toClass
import org.lsposed.corepatch.Config
import java.util.Arrays

/**
 * SigningDetails 的签名能力与签名匹配 hook。
 *
 * 负责：
 * - 绕过摘要校验时让签名能力检查通过（但保留 PERMISSION/AUTH 能力位）；
 * - 开启共享用户绕过时，在校验安装包签名时放行存在公共祖先的签名谱系；
 * - 开启精确签名匹配绕过时直接返回匹配成功。
 */
object SigningDetailsHook : BaseHook() {

    /** hook 名称，用于日志输出与框架识别。 */
    override val name = "SigningDetailsHook"

    /** 按系统版本解析 SigningDetails 并安装上述四类 hook。 */
    @SuppressLint("PrivateApi")
    override fun hook() {
        val signingDetailsClazz =
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                "android.content.pm.SigningDetails".toClass()
            } else {
                "android.content.pm.PackageParser\$SigningDetails".toClass()
            }

        // https://cs.android.com/android/platform/superproject/+/android-9.0.0_r61:frameworks/base/core/java/android/content/pm/PackageParser.java;l=5851
        // public boolean checkCapability(SigningDetails oldDetails, @CertCapabilities int flags)

        //Source SigningDetails
        val checkCapabilityMethod = signingDetailsClazz.getDeclaredMethod(
            "checkCapability", signingDetailsClazz, Int::class.java
        )
        checkCapabilityMethod.hook {
            before {
                if (Config.isBypassDigestEnabled()) {
                    // 4 = PERMISSION、16 = AUTH；这两个能力位保留原判断，避免把 SHARED_USER_ID 误当作签名一致
                    if (args[1] != 4 && args[1] != 16) {
                        result = true
                    }
                }
            }
        }

        // https://cs.android.com/android/platform/superproject/+/android-9.0.0_r61:frameworks/base/core/java/android/content/pm/PackageParser.java;l=5962
        // public boolean checkCapabilityRecover(SigningDetails oldDetails, @CertCapabilities int flags)
        // New package has a different signature
        //Source SigningDetails
        val checkCapabilityRecoverMethod = signingDetailsClazz.getDeclaredMethod(
            "checkCapabilityRecover", signingDetailsClazz, Int::class.java
        )
        checkCapabilityRecoverMethod.hook {
            before {
                if (Config.isBypassDigestEnabled()) {
                    // Don't handle PERMISSION (grant SIGNATURE permissions to pkgs with this cert)
                    // Or applications will have all privileged permissions
                    // https://cs.android.com/android/platform/superproject/+/master:frameworks/base/core/java/android/content/pm/PackageParser.java;l=5947
                    if (args[1] != 4 && args[1] != 16) {
                        result = true
                    }
                }
            }
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            // for SharedUser
            // "Package " + packageName + " has a signing lineage " + "that diverges from the lineage of the sharedUserId"
            // https://cs.android.com/android/platform/superproject/+/android-11.0.0_r1:frameworks/base/services/core/java/com/android/server/pm/PackageManagerServiceUtils.java;l=725
            //Source SigningDetails
            val hasCommonAncestorMethod = signingDetailsClazz.getDeclaredMethod(
                "hasCommonAncestor", signingDetailsClazz
            )
            hasCommonAncestorMethod.hook {
                before {
                    // 只在绕过摘要与共享用户校验同时开启时放行；限定调用栈来自 verifySignatures，避免影响其他签名谱系判断
                    if (Config.isBypassDigestEnabled() && Config.isBypassSharedUserEnabled()
                        // because of LSPosed's bug, we can't hook verifySignatures while deoptimize it
                        && Arrays.stream(
                            Thread.currentThread().stackTrace
                        ).anyMatch { o: StackTraceElement -> "verifySignatures" == o.methodName }
                    ) {
                        result = true
                    }
                }
            }
        }

        // https://cs.android.com/android/platform/superproject/+/android-9.0.0_r61:frameworks/base/core/java/android/content/pm/PackageParser.java;l=6036
        //Source SigningDetails
        val signaturesMatchExactlyMethod = signingDetailsClazz.getDeclaredMethod("signaturesMatchExactly", signingDetailsClazz)
        signaturesMatchExactlyMethod.hook {
            before {
                if (Config.isBypassExactSignatureMatch()) {
                    result = true
                }
            }
        }
    }
}