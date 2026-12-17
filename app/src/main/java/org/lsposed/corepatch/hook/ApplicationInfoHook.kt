package org.lsposed.corepatch.hook

import android.annotation.SuppressLint
import android.content.pm.ApplicationInfo
import com.highcapable.yukihookapi.extension.kavaref.toClass
import org.lsposed.corepatch.Config

/**
 * 系统应用隐藏 API 白名单 hook。
 *
 * 拦截 ApplicationInfo.isPackageWhitelistedForHiddenApis()，对系统应用（FLAG_SYSTEM）或系统应用更新
 * （FLAG_UPDATED_SYSTEM_APP）返回 true，使未使用系统签名的系统应用也能访问隐藏 API。
 */
object ApplicationInfoHook : BaseHook() {
    /** 当前 hooker 的显示名称。 */
    override val name = "ApplicationInfoHook"

    /** 定位 isPackageWhitelistedForHiddenApis，并在应用为系统应用时强制返回 true。 */
    @SuppressLint("SoonBlockedPrivateApi")
    override fun hook() {
        val applicationInfoClazz = "android.content.pm.ApplicationInfo".toClass()

        //Source ApplicationInfo
        // 系统应用即使没有系统签名，也允许使用隐藏 API
        // https://cs.android.com/android/platform/superproject/+/android-9.0.0_r61:frameworks/base/core/java/android/content/pm/ApplicationInfo.java;l=1678
        // private boolean isPackageWhitelistedForHiddenApis()
        val isPackageWhitelistedForHiddenApisMethod =
            applicationInfoClazz.getDeclaredMethod("isPackageWhitelistedForHiddenApis")
        isPackageWhitelistedForHiddenApisMethod.hook {
            before {
                if (Config.isAllowHiddenApisForSystemAppsEnabled()) {
                    // 宿主的实例类型不符或为 null 时保持原判定，避免强制白名单导致异常。
                    val applicationInfo = instanceOrNull as? ApplicationInfo ?: return@before
                    // FLAG_SYSTEM 表示系统应用，FLAG_UPDATED_SYSTEM_APP 表示系统应用的更新版本。
                    if (applicationInfo.flags and ApplicationInfo.FLAG_SYSTEM != 0 || applicationInfo.flags and ApplicationInfo.FLAG_UPDATED_SYSTEM_APP != 0) {
                        result = true
                    }
                }
            }
        }
    }
}