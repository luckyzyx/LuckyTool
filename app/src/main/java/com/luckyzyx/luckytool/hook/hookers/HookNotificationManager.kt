package com.luckyzyx.luckytool.hook.hookers

import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.luckyzyx.luckytool.hook.scopes.notificationmanager.ForceDisplayClockStyleOptionsV14
import com.luckyzyx.luckytool.hook.scopes.notificationmanager.RemoveNotificationPinNumberLimit
import com.luckyzyx.luckytool.utils.A14
import com.luckyzyx.luckytool.utils.DexkitUtils
import com.luckyzyx.luckytool.utils.ModulePrefs
import com.luckyzyx.luckytool.utils.SDK
import com.luckyzyx.luckytool.utils.getOSVersionCode

/**
 * 通知管理器（com.oplus.notificationmanager）进程的 Hook 装载入口。
 *
 * 系统版本号达到 33 时按开关移除通知置顶数量限制（子 hooker 依赖 DexKit 定位宿主类）；
 * Android 14（SDK == A14）上按开关强制显示时钟样式选项。
 */
object HookNotificationManager : YukiBaseHooker() {

    /** 按系统版本与模块开关分别装载置顶数量限制移除、时钟样式选项强制显示 hooker。 */
    override fun onHook() {
        val osCode = getOSVersionCode

        //移除通知置顶数量限制
        if (preferences(ModulePrefs).getBoolean("remove_notification_pin_number_limit", false)) {
            if (osCode >= 33) DexkitUtils.create(appInfo.sourceDir) { dexKitBridge ->
                loadHooker(RemoveNotificationPinNumberLimit(dexKitBridge))
            }
        }
        //强制显示时钟样式选项
        if (preferences(ModulePrefs).getBoolean("force_display_clock_style_options", false)) {
            if (SDK == A14) loadHooker(ForceDisplayClockStyleOptionsV14)
        }
    }
}