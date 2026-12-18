package org.lsposed.corepatch.hook

import android.annotation.SuppressLint
import android.os.Build
import com.highcapable.yukihookapi.extension.kavaref.toClass
import com.highcapable.yukihookapi.hook.log.YLog
import org.lsposed.corepatch.Config

/**
 * 安装权限签名匹配 hook（Android 13+）。
 *
 * 拦截 InstallPackageHelper.doesSignatureMatchForPermissions，在“绕过摘要”与“使用已有签名”同时开启、
 * 且宿主判定签名不匹配时：若待安装对象与权限归属的包名一致，就把结果改为 true，
 * 让升级包沿用设备上已安装版本的签名获得签名权限。运行在 system_server 的安装流程中。
 */
object InstallPackageHelperHook : BaseHook() {
    /** 当前 hooker 的显示名称。 */
    override val name = "InstallPackageHelperHook"

    /** Android 13 以下无此实现直接跳过；13+ 定位方法并安装 after hook。 */
    @SuppressLint("PrivateApi")
    override fun hook() {
        // InstallPackageHelper 仅存在于 Android 13 及以上的安装流程。
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return

        val installPackageHelperClazz =
            "com.android.server.pm.InstallPackageHelper".toClass()
        //Source InstallPackageHelper
        val doesSignatureMatchForPermissionsMethod =
            installPackageHelperClazz.declaredMethods.first { m -> m.name == "doesSignatureMatchForPermissions" }
        doesSignatureMatchForPermissionsMethod.hook {
            after {
                // 只有同时开启摘要绕过与使用已有签名时才放宽，且只处理宿主判定为 false 的情况。
                if (Config.isBypassDigestEnabled() && Config.isUsePreviousSignaturesEnabled() && result == false) {
                    // 放宽前必须确认为同一个包，避免其他应用冒充已安装应用获取签名权限。
                    val expectedPackageName = args.getOrNull(0) as? String
                    val packageObj = args.getOrNull(1)
                    if (expectedPackageName == null || packageObj == null) {
                        YLog.error("InstallPackageHelperHook: doesSignatureMatchForPermissions 参数缺失，保留原结果")
                        return@after
                    }
                    // 参数的实际实现类由宿主决定，运行期按名称取 getPackageName；查找失败时不修改结果。
                    val getPackageNameMethod = packageObj.javaClass.declaredMethods
                        .firstOrNull { m -> m.name == "getPackageName" }
                    if (getPackageNameMethod == null) {
                        YLog.error("InstallPackageHelperHook: 未找到 getPackageName 方法，保留原结果")
                        return@after
                    }
                    val packageName = runCatching {
                        getPackageNameMethod.isAccessible = true
                        getPackageNameMethod.invoke(packageObj) as? String
                    }.onFailure {
                        YLog.error("InstallPackageHelperHook: getPackageName 调用失败，保留原结果", it)
                    }.getOrNull()
                    if (packageName != null && packageName == expectedPackageName) {
                        result = true
                    }
                }
            }
        }
    }
}