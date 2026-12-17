package org.lsposed.corepatch.hook

import android.annotation.SuppressLint
import android.os.Build
import com.highcapable.yukihookapi.extension.kavaref.toClass
import com.highcapable.yukihookapi.hook.log.YLog
import org.lsposed.corepatch.Config

/**
 * ReconcilePackageUtils 的共享用户放宽 hook。
 *
 * 仅在 Android 13 及以上、且“绕过摘要校验”和“绕过共享用户校验”同时开启时，
 * 把 ALLOW_NON_PRELOADS_SYSTEM_SHAREDUIDS 置为 true，允许系统应用加入非预装的共享用户。
 */
object ReconcilePackageUtilsHook : BaseHook() {

    /** hook 名称，用于日志输出与框架识别。 */
    override val name = "ReconcilePackageUtilsHook"

    /**
     * 在 Android 13+ 上优化 reconcilePackages 并修改共享用户限制常量。
     * 字段缺失或写入失败仅记录日志，不向宿主抛出异常。
     */
    @SuppressLint("PrivateApi")
    override fun hook() {
        // 该常量与对应逻辑仅存在于 Android 13 及以上
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return

        // https://cs.android.com/android/platform/superproject/+/android-14.0.0_r75:frameworks/base/services/core/java/com/android/server/pm/ReconcilePackageUtils.java
        val reconcilePackageUtilsClazz =
            "com.android.server.pm.ReconcilePackageUtils".toClass()
        //Source ReconcilePackageUtils
        val reconcilePackagesMethod =
            reconcilePackageUtilsClazz.declaredMethods.first { m -> m.name == "reconcilePackages" }
        if (!reconcilePackagesMethod.deoptimize()) YLog.debug("failed to deoptimize reconcilePackages")

        if (Config.isBypassDigestEnabled() && Config.isBypassSharedUserEnabled()) {
            val allowNonPreloasSystemSharedUidsField =
                reconcilePackageUtilsClazz.declaredFields.firstOrNull { field -> field.name == "ALLOW_NON_PRELOADS_SYSTEM_SHAREDUIDS" }
            if (allowNonPreloasSystemSharedUidsField == null) {
                YLog.debug("ReconcilePackageUtilsHook: ALLOW_NON_PRELOADS_SYSTEM_SHAREDUIDS not found")
            } else {
                // 放宽系统应用加入非预装共享用户的限制；写入失败只记日志，保持宿主默认行为
                runCatching { UnsafeField.setStaticBoolean(allowNonPreloasSystemSharedUidsField, true) }
                    .onFailure {
                        YLog.error("ReconcilePackageUtilsHook: failed to set ALLOW_NON_PRELOADS_SYSTEM_SHAREDUIDS", it)
                    }
            }
        }
    }
}