package org.lsposed.corepatch.hook

import android.annotation.SuppressLint
import android.os.Build
import com.highcapable.yukihookapi.extension.kavaref.toClass
import com.highcapable.yukihookapi.hook.log.YLog
import org.lsposed.corepatch.Config

/**
 * PackageManagerServiceUtils 的校验绕过 hook。
 *
 * 负责跳过包签名验证（verifySignatures）、降级检查（checkDowngrade），并在高版本上
 * 去掉 canJoinSharedUserId 的优化内联，保证共享用户签名合并逻辑可按预期被 hook。
 */
object PackageManagerServiceUtilsHook : BaseHook() {

    /** hook 名称，用于日志输出与框架识别。 */
    override val name = "PackageManagerServiceUtilsHook"

    /**
     * 按系统版本解析并 hook 校验相关方法。
     * verifySignatures 与 checkDowngrade 分别受“绕过签名验证”和“绕过降级校验”开关控制。
     */
    @SuppressLint("PrivateApi")
    override fun hook() {
        val packageManagerServiceUtilsClazz =
            "com.android.server.pm.PackageManagerServiceUtils".toClass()

        // https://cs.android.com/android/platform/superproject/+/android-9.0.0_r61:frameworks/base/services/core/java/com/android/server/pm/PackageManagerServiceUtils.java;l=552
        // public static boolean verifySignatures(
        //     PackageSetting pkgSetting,
        //     PackageSetting disabledPkgSetting,
        //     PackageParser.SigningDetails parsedSignatures,
        //     boolean compareCompat,
        //     boolean compareRecover)
        // https://cs.android.com/android/platform/superproject/+/android-12.0.0_r34:frameworks/base/services/core/java/com/android/server/pm/PackageManagerServiceUtils.java;l=625
        // public static boolean verifySignatures(
        //     PackageSetting pkgSetting,
        //     PackageSetting disabledPkgSetting,
        //     PackageParser.SigningDetails parsedSignatures,
        //     boolean compareCompat,
        //     boolean compareRecover,
        //     boolean isRollback)
        //Source PackageManagerServiceUtils
        val verifySignaturesMethod =
            packageManagerServiceUtilsClazz.declaredMethods.first { m -> m.name == "verifySignatures" && m.returnType == Boolean::class.java }
        // 去掉 JIT 内联，否则运行期可能绕过 hook
        if (!verifySignaturesMethod.deoptimize()) YLog.debug("failed to deoptimize verifySignatures")
        verifySignaturesMethod.hook {
            before {
                // 返回 false 表示签名验证通过
                if (Config.isBypassVerificationEnabled()) {
                    result = false
                }
            }
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            // https://cs.android.com/android/platform/superproject/+/android-13.0.0_r1:frameworks/base/services/core/java/com/android/server/pm/PackageManagerServiceUtils.java;l=1375
            // public static void checkDowngrade(com.android.server.pm.parsing.pkg.AndroidPackage before, PackageInfoLite after)
            // https://cs.android.com/android/platform/superproject/+/android-14.0.0_r1:frameworks/base/services/core/java/com/android/server/pm/PackageManagerServiceUtils.java;l=1499
            // public static void checkDowngrade(com.android.server.pm.pkg.AndroidPackage before, PackageInfoLite after)
            // OneUI 会把多个 checkDowngrade 内联成一个方法，因此需要对所有同名且末参为 PackageInfoLite 的 void 方法 hook
            packageManagerServiceUtilsClazz.declaredMethods
                .filter { it.name == "checkDowngrade" && it.returnType == Void.TYPE }
                .filter {
                    it.parameterTypes.lastOrNull()?.name ==
                        "android.content.pm.PackageInfoLite"
                }
                .forEach { checkDowngradeMethod ->
                    // 经典 before 钩子无法可靠跳过 void 方法的原始调用，改用 intercept
                    checkDowngradeMethod.hook {
                        intercept {
                            // 开启绕过降级校验时返回 null 跳过原实现，否则调用原实现
                            if (Config.isBypassDowngradeEnabled()) null else callOriginal()
                        }
                    }
                }
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            // ensure verifySignatures success
            // https://cs.android.com/android/platform/superproject/main/+/main:frameworks/base/services/core/java/com/android/server/pm/PackageManagerServiceUtils.java;l=621
            //Source PackageManagerServiceUtils
            val canJoinSharedUserIdMethod =
                packageManagerServiceUtilsClazz.declaredMethods.first { m -> m.name == "canJoinSharedUserId" }
            // 去除内联，确保 verifySignatures 的 hook 结果能被 canJoinSharedUserId 感知
            if (!canJoinSharedUserIdMethod.deoptimize()) YLog.debug("failed to deoptimize canJoinSharedUserId")
        }
    }
}