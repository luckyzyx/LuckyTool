package com.luckyzyx.luckytool.hook.scopes.settings

import android.app.AppOpsManager
import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.yukihookapi.extension.kavaref.intercept
import com.highcapable.yukihookapi.extension.kavaref.toClass
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.highcapable.yukihookapi.hook.log.YLog
import com.luckyzyx.luckytool.utils.ModulePrefs

/**
 * 《自动释放应用空间》默认关闭 - 设置页开关 UI 显示（settings 进程）
 *
 * 配合 framework 侧 DisableAppArchiving（实际归档判定）使用：
 * 原生 UI 显示逻辑 isPackageHibernationExemptByUser：默认态(op=3)且 targetSdk>29 的新应用
 * 显示开关为"开"，与 framework 判定不一致；本 hook 将 UI 显示改为与判定一致——
 * 仅 MODE_ALLOWED(0)（用户明确打开）显示开，默认态与显式关闭均显示关
 */
object DisableAppArchivingUI : YukiBaseHooker() {

    /**
     * 监听功能开关，拦截休眠豁免状态判断：按 AppOps 实际模式给出与 framework 一致的开关显示。
     */
    override fun onHook() {
        var isEnable = preferences(ModulePrefs).getBoolean("disable_app_archiving", true)
        dataChannel.wait<Boolean>("disable_app_archiving") {
            // 数据通道回调运行在通信线程，异常不能逃逸；失败时保留旧开关状态
            runCatching { isEnable = it }.onFailure {
                YLog.error("DisableAppArchivingUI -> 更新功能开关失败", it)
            }
        }

        //Source HibernationSwitchPreferenceController（设置应用详情页开关 UI）
        "com.android.settings.applications.appinfo.HibernationSwitchPreferenceController".toClass()
            .resolve().apply {
                firstMethod { name = "isPackageHibernationExemptByUser" }.intercept {
                    if (!isEnable) return@intercept proceed()
                    // 以下字段任一缺失都回退原生显示，不在回调内抛错
                    val uid = firstFieldOrNull { name = "mPackageUid" }?.of(instance)?.get<Int>()
                    if (uid == null) {
                        YLog.debug("DisableAppArchivingUI -> 未找到 mPackageUid，回退原生显示")
                        return@intercept proceed()
                    }
                    val packageName =
                        firstFieldOrNull { name = "mPackageName" }?.of(instance)?.get<String>()
                    if (packageName == null) {
                        YLog.debug("DisableAppArchivingUI -> 未找到 mPackageName，回退原生显示")
                        return@intercept proceed()
                    }
                    //控制器自身就有 mAppOpsManager 字段，不必再从 Context 取
                    val appOps = firstFieldOrNull { name = "mAppOpsManager" }?.of(instance)
                        ?.get<AppOpsManager>()
                    if (appOps == null) {
                        YLog.debug("DisableAppArchivingUI -> 未找到 mAppOpsManager，回退原生显示")
                        return@intercept proceed()
                    }
                    //默认态(3)与显式关闭(1)均显示关，仅用户明确打开(0)才显示开
                    val hibernationDisabled = runCatching {
                        appOps.checkOpNoThrow(
                            "android:auto_revoke_permissions_if_unused", uid, packageName
                        ) != AppOpsManager.MODE_ALLOWED
                    }.getOrElse {
                        //异常兜底：走原生显示
                        YLog.error("DisableAppArchivingUI -> 查询 AppOps 模式失败，回退原生显示", it)
                        return@intercept proceed()
                    }
                    hibernationDisabled
                }
            }
    }
}