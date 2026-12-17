package org.lsposed.corepatch.hook

import android.annotation.SuppressLint
import com.highcapable.yukihookapi.extension.kavaref.toClass
import org.lsposed.corepatch.Config
import java.util.Arrays

/**
 * KeySetManagerService 的升级密钥集校验 hook。
 *
 * 仅在“绕过摘要校验”开启时生效：安装或扫描流程中让 shouldCheckUpgradeKeySetLocked 与
 * checkUpgradeKeySetLocked 直接返回 true，避免旧签名应用升级时因升级密钥集校验被拦截。
 */
object KeySetManagerServiceHook : BaseHook() {

    /** hook 名称，用于日志输出与框架识别。 */
    override val name = "KeySetManagerServiceHook"

    /**
     * 解析并 hook 两个升级密钥集检查方法。
     * shouldCheckUpgradeKeySetLocked 依据调用栈判断是否处于安装链路，并把判断结果通过
     * ThreadLocal 传给同一次调用链中的 checkUpgradeKeySetLocked。
     */
    @SuppressLint("PrivateApi")
    override fun hook() {
        val keySetManagerServiceClazz =
            "com.android.server.pm.KeySetManagerService".toClass()

        // 记录当前线程是否处于安装流程且允许绕过密钥集校验；每线程独立，避免跨请求串状态
        val shouldBypass = ThreadLocal<Boolean>()

        // https://cs.android.com/android/platform/superproject/+/android-9.0.0_r61:frameworks/base/services/core/java/com/android/server/pm/KeySetManagerService.java;l=346
        // public boolean shouldCheckUpgradeKeySetLocked(PackageSettingBase oldPs, int scanFlags)
        //Source KeySetManagerService
        val shouldCheckUpgradeKeySetLockedMethod =
            keySetManagerServiceClazz.declaredMethods.first { m ->
                m.name == "shouldCheckUpgradeKeySetLocked" && m.returnType == Boolean::class.java
            }
        shouldCheckUpgradeKeySetLockedMethod.hook {
            before {
                if (Config.isBypassDigestEnabled() && Arrays.stream(
                        Thread.currentThread().stackTrace
                    )
                        // https://cs.android.com/android/platform/superproject/+/android-9.0.0_r61:frameworks/base/services/core/java/com/android/server/pm/PackageManagerService.java;l=17068
                        // private void installPackageLI(InstallArgs args, PackageInstalledInfo res)
                        // https://cs.android.com/android/platform/superproject/+/android-10.0.0_r47:frameworks/base/services/core/java/com/android/server/pm/PackageManagerService.java;l=17246
                        // https://cs.android.com/android/platform/superproject/+/android-13.0.0_r74:frameworks/base/services/core/java/com/android/server/pm/InstallPackageHelper.java;l=1074
                        // private PrepareResult preparePackageLI(InstallArgs args, PackageInstalledInfo res)
                        // https://cs.android.com/android/platform/superproject/+/android-15.0.0_r36:frameworks/base/services/core/java/com/android/server/pm/InstallPackageHelper.java;l=1381
                        // private void preparePackage(InstallRequest request)
                        // https://cs.android.com/android/platform/superproject/+/android15-qpr2-release:frameworks/base/services/core/java/com/android/server/pm/InstallPackageHelper.java;l=1275
                        // private List<ReconciledPackage> reconcileInstallPackages(List<InstallRequest> requests, Map<String, Settings.VersionInfo> versionInfos)
                        .anyMatch { o: StackTraceElement ->
                            /* API 35 */ "preparePackage" == o.methodName ||
                            /* API 35 */ "reconcileInstallPackages" == o.methodName ||
                            /* API 29 */ "preparePackageLI" == o.methodName ||
                            /* API 28 */ "installPackageLI" == o.methodName
                        }
                ) {
                    // 命中安装/扫描流程：记录放行状态并直接返回 true，后续 checkUpgradeKeySetLocked 再据此放行
                    shouldBypass.set(true)
                    result = true
                } else {
                    // 未开启绕过或不在安装链路：清除线程状态，避免 ThreadLocal 残留影响后续调用
                    shouldBypass.set(false)
                }
            }
        }

        // https://cs.android.com/android/platform/superproject/+/android-9.0.0_r61:frameworks/base/services/core/java/com/android/server/pm/KeySetManagerService.java;l=367
        // public boolean checkUpgradeKeySetLocked(PackageSettingBase oldPS, PackageParser.Package newPkg)
        //Source KeySetManagerService
        val checkUpgradeKeySetLockedMethod = keySetManagerServiceClazz.declaredMethods.first { m ->
            m.name == "checkUpgradeKeySetLocked" && m.returnType == Boolean::class.java
        }
        checkUpgradeKeySetLockedMethod.hook {
            before {
                // 仅当本次调用链已被标记放行时返回 true，否则放行原实现由宿主自行校验
                if (Config.isBypassDigestEnabled() && shouldBypass.get() == true) {
                    result = true
                }
            }
        }
    }
}