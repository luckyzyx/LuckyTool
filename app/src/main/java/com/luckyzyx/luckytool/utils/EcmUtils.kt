package com.luckyzyx.luckytool.utils

import android.app.AppOpsManager
import android.content.Context
import android.content.Intent
import com.android.internal.hidden_from_bootclasspath.android.permission.flags.Flags
import com.highcapable.kavaref.KavaRef.Companion.asResolver
import com.highcapable.kavaref.extension.classOf
import com.highcapable.yukihookapi.hook.log.YLog

/**
 * 受限设置（增强确认模式 / ECM）的查询与解除工具。
 *
 * 新系统走 `ecm_enhanced_confirmation` 系统服务的反射接口，旧系统回退到 [AppOpsManager] 的
 * `OPSTR_ACCESS_RESTRICTED_SETTINGS`。系统服务/隐藏 API 可能不存在或在版本间改签名，
 * 因此所有反射调用都用 `*OrNull` 查找并包在 runCatching 中，失败只记日志并返回安全回退值。
 * @param context 应用上下文，用于获取系统服务与包管理器
 */
class EcmUtils(val context: Context) {

    /** ECM 限制类型标识：绑定无障碍服务（`android:bind_accessibility_service`）。 */
    val bindAccessibilityService = "android:bind_accessibility_service"

    /**
     * 解除指定应用因受限设置被拦截的开关。
     *
     * ECM 模式下：若应用当前受限，先允许用户清除限制再清除限制；
     * 非 ECM 模式下：若该应用处于受限设置 AppOps 下，则把 AppOps 模式改为允许。
     * 依赖系统隐藏接口，失败时只记日志、不抛出，调用方无需额外 try/catch。
     */
    fun autoUnlockRestrictedSettings(packName: String) {
        if (isEcmMode()) {
            if (isEcmRestricted(packName)) {
                if (!isClearRestrictionAllowed(packName)) {
                    setClearRestrictionAllowed(packName)
                }
                clearRestriction(packName)
            }
        } else {
            if (isAppopsRestricted(packName)) {
                setAppopsRestrict(packName, false)
            }
        }
    }

    /**
     * 当前系统是否启用增强确认模式（ECM）API。
     *
     * 读取 `Flags.enhancedConfirmationModeApisEnabled()`；另一个「扩展到所有设置」的开关
     * 会随系统版本变化，这里只看主开关。
     */
    fun isEcmMode(): Boolean {
//        return Flags.enhancedConfirmationModeApisEnabled() && com.android.internal.hidden_from_bootclasspath.android.security.Flags.extendEcmToAllSettings()
        return Flags.enhancedConfirmationModeApisEnabled()
    }

    /**
     * 查询指定应用在 ECM 下是否被限制（`isRestricted(packName, type)`）。
     *
     * 系统服务或方法缺失、调用异常时记日志并返回 false（视为未受限，避免误改状态）。
     * @param packName 目标应用包名
     * @param type 限制类型，默认绑定无障碍服务
     */
    fun isEcmRestricted(packName: String, type: String = bindAccessibilityService): Boolean {
        return runCatching {
            val ecm = context.getSystemService("ecm_enhanced_confirmation")
                    ?: return@runCatching false
            val method = ecm.asResolver().firstMethodOrNull {
                name = "isRestricted"
                parameters(String::class, String::class)
                returnType = Boolean::class
            }
            if (method == null) {
                YLog.error("EcmUtils isRestricted method not found")
                return@runCatching false
            }
            method.invoke<Boolean>(packName, type) ?: false
        }.onFailure {
            YLog.error("EcmUtils isRestricted failed: $packName", e = it)
        }.getOrDefault(false)
    }

    /**
     * 创建用于解除受限设置的确认对话框 Intent。
     *
     * @param packName 目标应用包名
     * @param type 限制类型，默认绑定无障碍服务
     * @return 系统创建的 Intent；服务/方法缺失或调用失败时返回 null
     */
    fun createRestrictedSettingDialogIntent(
        packName: String, type: String = bindAccessibilityService
    ): Intent? {
        return runCatching {
            val ecm = context.getSystemService("ecm_enhanced_confirmation")
                    ?: return@runCatching null
            val method = ecm.asResolver().firstMethodOrNull {
                name = "createRestrictedSettingDialogIntent"
                parameters(String::class, String::class)
                returnType = Intent::class
            }
            if (method == null) {
                YLog.error("EcmUtils createRestrictedSettingDialogIntent method not found")
                return@runCatching null
            }
            method.invoke<Intent>(packName, type)
        }.onFailure {
            YLog.error("EcmUtils createRestrictedSettingDialogIntent failed: $packName", e = it)
        }.getOrNull()
    }

    /**
     * 查询是否允许清除该应用的受限设置（`isClearRestrictionAllowed(packName)`）。
     *
     * 方法缺失或失败时记日志并返回 false，调用方会据此先请求允许清除。
     */
    fun isClearRestrictionAllowed(packName: String): Boolean {
        return runCatching {
            val ecm = context.getSystemService("ecm_enhanced_confirmation")
                    ?: return@runCatching false
            val method = ecm.asResolver().firstMethodOrNull {
                name = "isClearRestrictionAllowed"
                parameters(String::class)
                returnType = Boolean::class
            }
            if (method == null) {
                YLog.error("EcmUtils isClearRestrictionAllowed method not found")
                return@runCatching false
            }
            method.invoke<Boolean>(packName) ?: false
        }.onFailure {
            YLog.error("EcmUtils isClearRestrictionAllowed failed: $packName", e = it)
        }.getOrDefault(false)
    }

    /**
     * 设置允许清除该应用的受限设置（`setClearRestrictionAllowed(packName)`）。
     *
     * 方法缺失或调用失败时只记日志并跳过，避免打断后续解除流程。
     */
    fun setClearRestrictionAllowed(packName: String) {
        runCatching {
            val ecm = context.getSystemService("ecm_enhanced_confirmation")
                    ?: return@runCatching
            val method = ecm.asResolver().firstMethodOrNull {
                name = "setClearRestrictionAllowed"
                parameters(String::class)
                returnType = Void.TYPE
            }
            if (method == null) {
                YLog.error("EcmUtils setClearRestrictionAllowed method not found")
                return@runCatching
            }
            method.invoke(packName)
        }.onFailure {
            YLog.error("EcmUtils setClearRestrictionAllowed failed: $packName", e = it)
        }
    }

    /**
     * 解除该应用的 ECM 受限状态（`clearRestriction(packName)`）。
     *
     * 方法缺失或调用失败时只记日志，不向调用方抛异常。
     */
    fun clearRestriction(packName: String) {
        runCatching {
            val ecm = context.getSystemService("ecm_enhanced_confirmation")
                    ?: return@runCatching
            val method = ecm.asResolver().firstMethodOrNull {
                name = "clearRestriction"
                parameters(String::class)
                returnType = Void.TYPE
            }
            if (method == null) {
                YLog.error("EcmUtils clearRestriction method not found")
                return@runCatching
            }
            method.invoke(packName)
        }.onFailure {
            YLog.error("EcmUtils clearRestriction failed: $packName", e = it)
        }
    }

    /**
     * 通过 AppOps 判断应用是否被「受限设置」限制（旧系统路径）。
     *
     * 取 `OPSTR_ACCESS_RESTRICTED_SETTINGS` 操作字符串与目标应用 uid，再用 `noteOpNoThrow` 查询；
     * 返回结果 0（允许）或 3（忽略）视为未受限，其余视为受限。
     * 字段/应用信息/aops 调用任一失败时记日志并返回 false。
     */
    fun isAppopsRestricted(packName: String): Boolean {
        return runCatching {
            val appOps = context.getSystemService(classOf<AppOpsManager>())
            val field = appOps.asResolver().firstFieldOrNull {
                name = "OPSTR_ACCESS_RESTRICTED_SETTINGS"
            }
            val op = field?.get<String>()
            if (op == null) {
                YLog.error("EcmUtils OPSTR_ACCESS_RESTRICTED_SETTINGS field not found")
                return@runCatching false
            }
            val uid = PackageUtils(context.packageManager).getPackageUid(packName, 0)
                    ?: return@runCatching false
            val note = appOps.noteOpNoThrow(op, uid, packName, null, null)
            !(note == 0 || note == 3)
        }.onFailure {
            YLog.error("EcmUtils isAppopsRestricted failed: $packName", e = it)
        }.getOrDefault(false)
    }

    /**
     * 通过 AppOps 设置应用是否受限（`setMode(119, uid, packName, mode)`）。
     *
     * mode 为 1 表示受限（ignored/denied 需按系统约定），为 0 表示允许。
     * 方法缺失或调用失败时只记日志，不向调用方抛异常。
     */
    fun setAppopsRestrict(packName: String, restrict: Boolean) {
        runCatching {
            val appOps = context.getSystemService(classOf<AppOpsManager>())
            val method = appOps.asResolver().firstMethodOrNull {
                name = "setMode"
                parameters(Int::class, Int::class, String::class, Int::class)
            }
            if (method == null) {
                YLog.error("EcmUtils setMode method not found")
                return@runCatching
            }
            // setMode 的第二个参数是目标应用自身的 uid，不是 shell 命令文本里的 "uid" 字段
            val uid = PackageUtils(context.packageManager).getPackageUid(packName, 0)
            method.invoke(119, uid, packName, if (restrict) 1 else 0)
        }.onFailure {
            YLog.error("EcmUtils setAppopsRestrict failed: $packName", e = it)
        }
    }

}