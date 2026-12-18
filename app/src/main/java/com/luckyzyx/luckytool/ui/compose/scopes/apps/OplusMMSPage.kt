package com.luckyzyx.luckytool.ui.compose.scopes.apps

import com.luckyzyx.luckytool.R
import com.luckyzyx.luckytool.ui.compose.PageSpec
import com.luckyzyx.luckytool.utils.A13
import com.luckyzyx.luckytool.utils.ModulePrefs
import com.luckyzyx.luckytool.utils.SDK
import com.luckyzyx.luckytool.utils.checkPackName

/**
 * 短信页：去掉验证码悬浮窗、输入框菜单与卡片营销按钮的开关。
 * 整页要求 SDK >= Android 13 且装有 com.android.mms（见 spec.isVisible），验证码悬浮窗项也在同一 SDK 条件下渲染。
 * 验证码悬浮窗由 com.oplus.exsystemservice 的验证码服务绘制，作用域同时包含该进程以便重启生效。
 */
object OplusMMSPage {

    /** 短信页配置：宿主包 com.android.mms，作用域含验证码服务所在进程 com.oplus.exsystemservice，SDK >= Android 13 且已安装短信时可见。 */
    val spec = PageSpec(
        pageKey = "oplus_mms",
        prefsName = ModulePrefs,
        packName = "com.android.mms",
        scopes = arrayOf("com.android.mms", "com.oplus.exsystemservice"),
        restartEnabled = true,
        isVisible = { SDK >= A13 && checkPackName("com.android.mms") },
    ) {
        val c = requireNotNull(context) { "PageScreen 未注入 Context" }
        if (SDK >= A13) {
            switch(
                key = "remove_verification_code_floating_window",
                title = c.getString(R.string.remove_verification_code_floating_window),
            )
        }
        switch(
            key = "remove_mms_bottom_input_box_menu",
            title = c.getString(R.string.remove_mms_bottom_input_box_menu),
        )
        switch(
            key = "remove_mms_card_marketing_button",
            title = c.getString(R.string.remove_mms_card_marketing_button),
        )
    }
}