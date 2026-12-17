package com.luckyzyx.luckytool.hook.hookers

import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.luckyzyx.luckytool.hook.globals.HookFeatureConfigManager
import com.luckyzyx.luckytool.hook.scopes.exsystemservice.RemoveAntiRootDialog
import com.luckyzyx.luckytool.hook.scopes.exsystemservice.RemoveVerificationCodeFloatingWindow
import com.luckyzyx.luckytool.utils.DexkitUtils
import com.luckyzyx.luckytool.utils.ModulePrefs

/**
 * 系统扩展服务进程的装载入口。
 * 验证码悬浮窗需要两处处理：先在本进程屏蔽其特性位（保留验证码识别、通知操作与自动填充），
 * 再在 DexKit 桥内加载服务启动兜底与安全警告弹窗移除 hooker。
 */
object HookExSystemService : YukiBaseHooker() {
    /** 按开关加载特性屏蔽与 DexKit 定位的弹窗、悬浮窗移除 hooker */
    override fun onHook() {

        //验证码悬浮窗由本进程的验证码服务绘制：只在本进程屏蔽其 feature，
        //保留信息里的验证码识别、通知操作与自动填充；服务启动另有兜底拦截
        if (preferences(ModulePrefs).getBoolean("remove_verification_code_floating_window", false)) {
            loadHooker(
                HookFeatureConfigManager(
                    mapOf("oplus.software.inputmethod.verify_code_enable" to false)
                )
            )
        }

        //以下 hooker 需要 DexKit 定位宿主类，桥只在本次 create 回调内有效
        DexkitUtils.create(appInfo.sourceDir) { dexKitBridge ->

            //移除安全警告弹窗
            if (preferences(ModulePrefs).getBoolean("remove_anti_root_dialog", false)) {
                loadHooker(RemoveAntiRootDialog(dexKitBridge))
            }

            //移除验证码悬浮窗（旧版不按 feature 门控时的服务启动兜底）
            if (preferences(ModulePrefs).getBoolean("remove_verification_code_floating_window", false)) {
                loadHooker(RemoveVerificationCodeFloatingWindow(dexKitBridge))
            }

        }

    }
}