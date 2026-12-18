package org.lsposed.corepatch.hook

import android.annotation.SuppressLint
import android.os.Build
import com.highcapable.yukihookapi.extension.kavaref.toClass
import org.lsposed.corepatch.Config

/**
 * ScanPackageUtils 的最低签名方案校验 hook。
 *
 * 仅在 Android 13 及以上、且“绕过签名验证”开启时，跳过 assertMinSignatureSchemeIsValid，
 * 避免目标应用因最低签名方案不满足而被拒绝安装或扫描。
 */
object ScanPackageUtilsHook : BaseHook() {

    /** hook 名称，用于日志输出与框架识别。 */
    override val name = "ScanPackageUtilsHook"

    /** 在 Android 13+ 上定位并拦截 assertMinSignatureSchemeIsValid。 */
    @SuppressLint("PrivateApi")
    override fun hook() {
        // 该方法仅存在于 Android 13 及以上
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return

        val scanPackageUtilsClazz =
            "com.android.server.pm.ScanPackageUtils".toClass()
        //Source ScanPackageUtils
        val assertMinSignatureSchemeIsValidMethod =
            scanPackageUtilsClazz.declaredMethods.first { m -> m.name == "assertMinSignatureSchemeIsValid" }
        // 经典 before 钩子无法可靠跳过 void 方法的原始调用，改用 intercept
        assertMinSignatureSchemeIsValidMethod.hook {
            intercept {
                // 开启绕过时返回 null 跳过原实现，否则照常调用原实现
                if (Config.isBypassVerificationEnabled()) {
                    null
                } else callOriginal()
            }
        }
    }
}