package com.luckyzyx.luckytool.hook.hookers

import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.luckyzyx.luckytool.hook.scopes.systemui.CustomRotateScreenButtonSize
import com.luckyzyx.luckytool.hook.scopes.systemui.FixPredictiveBack
import com.luckyzyx.luckytool.hook.scopes.systemui.FullScreenGestureSideSlideBar
import com.luckyzyx.luckytool.hook.scopes.systemui.RemoveBackGestureConfirmationLimit
import com.luckyzyx.luckytool.hook.scopes.systemui.RemoveRotateScreenButton
import com.luckyzyx.luckytool.utils.A17
import com.luckyzyx.luckytool.utils.ModulePrefs
import com.luckyzyx.luckytool.utils.SDK
import com.luckyzyx.luckytool.utils.getOSVersionCode
import org.luckypray.dexkit.DexKitBridge

/**
 * SystemUI 手势功能入口：在 SystemUI 进程内按系统版本与模块开关加载侧滑条、旋转按钮等 hooker。
 * @property dexKitBridge 由 HookSystemUI 创建并传入的 DexKit 桥，只在 onHook 内转交给子 hooker
 */
class HookSystemUIGesture(val dexKitBridge: DexKitBridge) : YukiBaseHooker() {
    /** 加载全面屏手势侧滑条、旋转屏幕按钮与返回手势相关 hooker。 */
    override fun onHook() {
        val osCode = getOSVersionCode

        //全面屏手势侧滑条
        loadHooker(FullScreenGestureSideSlideBar)

        //移除旋转屏幕按钮
        if (preferences(ModulePrefs).getBoolean("remove_rotate_screen_button", false)) {
            loadHooker(RemoveRotateScreenButton)
        }

        //自定义旋转屏幕按钮大小
        loadHooker(CustomRotateScreenButtonSize(dexKitBridge))

        //移除返回手势确认限制
        if (preferences(ModulePrefs).getBoolean("remove_back_gesture_confirmation_limit", false)) {
            if (osCode in 35..36) loadHooker(RemoveBackGestureConfirmationLimit)
        }

        // 预测性返回的 Shell 控制器只在系统界面主进程运行。
        if (SDK >= A17 && processName == "com.android.systemui" &&
            preferences(ModulePrefs).getBoolean("fix_predictive_back", false)
        ) {
            loadHooker(FixPredictiveBack)
        }
    }
}