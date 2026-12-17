package org.lsposed.corepatch.hook

import android.annotation.SuppressLint
import android.os.Build
import com.highcapable.yukihookapi.extension.kavaref.toClass
import com.highcapable.yukihookapi.hook.log.YLog
import org.lsposed.corepatch.Config

/**
 * PackageManagerService 侧的安装校验 hook（Android 12L 及以下）。
 *
 * Android 13 起这些流程改由 InstallPackageHelper 等类处理，本 hooker 在更高版本直接返回。
 * 安装的 hook：
 * 1. checkDowngrade(void)：开启“跳过降级”时跳过原检查；Android 10 及以下需先把旧包的
 *    mVersionCode / mVersionCodeMajor 清零，字段缺失或写入失败时回退原实现。
 * 2. isVerificationEnabled：开启“关闭验证代理”时返回 false。
 * 3. doesSignatureMatchForPermissions（Android 12+）：摘要绕过且使用已有签名时，对同名包放行。
 * 4. checkDowngrade(boolean)（仅 Flyme Android 11）：开启“跳过降级”时返回 true。
 */
object PackageManagerServiceHook : BaseHook() {
    /** 当前 hooker 的显示名称。 */
    override val name = "PackageManagerServiceHook"

    /** 仅在 Android 12L 及以下定位 PackageManagerService，并按版本决定安装哪些 hook。 */
    @SuppressLint("PrivateApi", "DiscouragedPrivateApi", "SoonBlockedPrivateApi")
    override fun hook() {
        // Android 13 起 PackageManagerService 中不再有这些安装校验方法，避免误定位。
        if (Build.VERSION.SDK_INT > Build.VERSION_CODES.S_V2) {
            return
        }

        val packageManagerServiceClazz =
            "com.android.server.pm.PackageManagerService".toClass()

        // https://cs.android.com/android/platform/superproject/+/android-5.1.0_r5:frameworks/base/services/core/java/com/android/server/pm/PackageManagerService.java;l=13604
        // private static void checkDowngrade(PackageParser.Package before, PackageInfoLite after)
        // https://cs.android.com/android/platform/superproject/+/android-11.0.0_r48:frameworks/base/services/core/java/com/android/server/pm/PackageManagerService.java;l=23832
        // private static void checkDowngrade(AndroidPackage before, PackageInfoLite after)
        //Source PackageManagerService
        val checkDowngradeVoidMethod =
            packageManagerServiceClazz.declaredMethods.first { m -> m.name == "checkDowngrade" && m.returnType == Void.TYPE }
        //经典 before 钩子无法可靠跳过 void 方法的原始调用，改用 intercept
        checkDowngradeVoidMethod.hook {
            intercept {
                if (!Config.isBypassDowngradeEnabled()) {
                    callOriginal()
                } else if (Build.VERSION.SDK_INT > Build.VERSION_CODES.Q) {
                    // Android 11/12 的旧包对象已没有版本号字段，直接跳过原检查即可。
                    null
                } else {
                    // Android 10 及以下：原检查读取 PackageParser.Package 的两个版本号字段，先清零再跳过原实现。
                    val before = args.getOrNull(0)
                    val versionCodeField = before?.javaClass?.declaredFields?.firstOrNull { f -> f.name == "mVersionCode" }
                    val versionCodeMajorField = before?.javaClass?.declaredFields?.firstOrNull { f -> f.name == "mVersionCodeMajor" }
                    if (before == null || versionCodeField == null || versionCodeMajorField == null) {
                        YLog.error("PackageManagerServiceHook: checkDowngrade 缺少 mVersionCode/mVersionCodeMajor，回退原实现")
                        callOriginal()
                    } else {
                        val patched = runCatching {
                            versionCodeField.isAccessible = true
                            versionCodeMajorField.isAccessible = true
                            versionCodeField.set(before, 0)
                            versionCodeMajorField.set(before, 0)
                        }.onFailure {
                            YLog.error("PackageManagerServiceHook: checkDowngrade 版本号清零失败，回退原实现", it)
                        }.isSuccess
                        // 成功清零时返回 null 跳过原检查；失败时调用原实现保留系统自身的降级保护。
                        if (patched) null else callOriginal()
                    }
                }
            }
        }

        //Source PackageManagerService
        val isVerificationEnabledMethod =
            packageManagerServiceClazz.declaredMethods.first { m -> m.name == "isVerificationEnabled" }
        isVerificationEnabledMethod.hook {
            before {
                // 开启“关闭验证代理”时让安装流程认为校验未启用。
                if (Config.isDisableVerificationAgentEnabled()) {
                    result = false
                }
            }
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            //Source PackageManagerService
            val doesSignatureMatchForPermissionsMethod =
                packageManagerServiceClazz.declaredMethods.first { m -> m.name == "doesSignatureMatchForPermissions" }
            doesSignatureMatchForPermissionsMethod.hook {
                after {
                    // 仅在摘要绕过与使用已有签名同时开启、且宿主判定为不匹配时尝试放行。
                    if (Config.isBypassDigestEnabled() && Config.isUsePreviousSignaturesEnabled() && result == false) {
                        val expectedPackageName = args.getOrNull(0) as? String
                        val packageObj = args.getOrNull(1)
                        if (expectedPackageName == null || packageObj == null) {
                            YLog.error("PackageManagerServiceHook: doesSignatureMatchForPermissions 参数缺失，保留原结果")
                            return@after
                        }
                        // 运行期按参数实际类型查找 getPackageName；缺失时不改结果，避免误放行。
                        val getPackageNameMethod = packageObj.javaClass.declaredMethods
                            .firstOrNull { m -> m.name == "getPackageName" }
                        if (getPackageNameMethod == null) {
                            YLog.error("PackageManagerServiceHook: 未找到 getPackageName 方法，保留原结果")
                            return@after
                        }
                        val packageName = runCatching {
                            getPackageNameMethod.isAccessible = true
                            getPackageNameMethod.invoke(packageObj) as? String
                        }.onFailure {
                            YLog.error("PackageManagerServiceHook: getPackageName 调用失败，保留原结果", it)
                        }.getOrNull()
                        // 只对同名包放行，防止其他包冒充已安装应用获取签名权限。
                        if (packageName != null && packageName == expectedPackageName) {
                            result = true
                        }
                    }
                }
            }
        }

        // exists on flyme 9(Android 11) only
        if (Build.VERSION.SDK_INT == Build.VERSION_CODES.R && isFlyme()) {
            //Source PackageManagerService
            val checkDowngradeBooleanMethod =
                packageManagerServiceClazz.declaredMethods.first { m -> m.name == "checkDowngrade" && m.returnType == Boolean::class.java }
            checkDowngradeBooleanMethod.hook {
                before {
                    // Flyme 的布尔重载返回 true 表示允许降级。
                    if (Config.isBypassDowngradeEnabled()) {
                        result = true
                    }
                }
            }
        }
    }

    /** 通过 Build 是否带 hasSmartBar 判断是否为 Flyme 设备，仅用于决定是否安装其专有重载的 hook。 */
    private fun isFlyme(): Boolean {
        return try {
            Build::class.java.getMethod("hasSmartBar")
            true
        } catch (e: NoSuchMethodException) {
            false
        }
    }
}