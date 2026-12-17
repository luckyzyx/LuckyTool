package com.luckyzyx.luckytool.hook.scopes.android

import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.yukihookapi.extension.kavaref.hook
import com.highcapable.yukihookapi.extension.kavaref.toClass
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.highcapable.yukihookapi.hook.log.YLog
import com.luckyzyx.luckytool.utils.ModulePrefs

/** 取消“访问设备日志”确认弹窗：新日志访问请求直接按允许处理，不等待用户点击。 */
object RemoveAccessDeviceLogDialog : YukiBaseHooker() {

    /** 读取开关并安装 LogcatManagerService.processNewLogAccessRequest 的前置拦截 */
    override fun onHook() {
        val isEnable = preferences(ModulePrefs).getBoolean("remove_access_device_log_dialog", false)

        //Source LogcatManagerService
        "com.android.server.logcat.LogcatManagerService".toClass().resolve().apply {
            firstMethod { name = "processNewLogAccessRequest" }.hook {
                before {
                    if (!isEnable) return@before
                    val client = firstArg().get() ?: return@before
                    // 审批方法缺失时放行宿主原流程，避免替宿主跳过它依赖的初始化
                    val approve = firstMethodOrNull { name = "onAccessApprovedForClient" }
                    if (approve == null) {
                        YLog.error("RemoveAccessDeviceLogDialog onAccessApprovedForClient missing")
                        return@before
                    }
                    runCatching { approve.of(instance).invoke(client) }
                        .onSuccess {
                            // 已直接批准，跳过原始等待用户确认的流程
                            result = null
                        }
                        .onFailure { YLog.error("RemoveAccessDeviceLogDialog approve failed", it) }
                }
            }
        }
    }
}