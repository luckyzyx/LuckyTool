package com.luckyzyx.luckytool.hook.hookers

import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.luckyzyx.luckytool.hook.globals.HookGlobalFeatureConfig
import com.luckyzyx.luckytool.hook.scopes.mms.RemoveMmsBottomInputBoxMenu
import com.luckyzyx.luckytool.hook.scopes.mms.RemoveMmsCardMarketingButton
import com.luckyzyx.luckytool.utils.ModulePrefs

/**
 * 短信（com.android.mms）进程的 Hook 装载入口。
 *
 * 装载全局特性配置覆盖，并按开关移除短信底部输入框菜单与卡片营销按钮。
 */
object HookOplusMMS : YukiBaseHooker() {

    /** 装载全局特性配置，并按模块开关装载底部输入框菜单、卡片营销按钮的移除 hooker。 */
    override fun onHook() {
        loadHooker(HookGlobalFeatureConfig)

        //移除短信底部输入框菜单
        if (preferences(ModulePrefs).getBoolean("remove_mms_bottom_input_box_menu", false)) {
            loadHooker(RemoveMmsBottomInputBoxMenu)
        }

        //移除短信卡片营销按钮
        if (preferences(ModulePrefs).getBoolean("remove_mms_card_marketing_button", false)) {
            loadHooker(RemoveMmsCardMarketingButton)
        }

    }
}