package com.luckyzyx.luckytool.hook.scopes.android

import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.yukihookapi.extension.kavaref.intercept
import com.highcapable.yukihookapi.extension.kavaref.toClass
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.luckyzyx.luckytool.utils.ModulePrefs

/** 取消息屏 72 小时密码验证：开关开启后跳过强认证超时闹钟的重新调度，不再定时要求输入密码。 */
object RemovePasswordTimeoutVerification : YukiBaseHooker() {
    /** 读取开关并安装 LockSettingsStrongAuth.rescheduleStrongAuthTimeoutAlarm 的链式拦截 */
    override fun onHook() {
        val isEnable = preferences(ModulePrefs).getBoolean("remove_72hour_password_verification", false)

        //Source LockSettingsStrongAuth -> StrongAuthTimeoutAlarmListener
        "com.android.server.locksettings.LockSettingsStrongAuth".toClass().resolve().apply {
            firstMethod {
                name = "rescheduleStrongAuthTimeoutAlarm"
                parameterCount = 2
            }.intercept { if (isEnable) null else proceed() }
        }
    }
}