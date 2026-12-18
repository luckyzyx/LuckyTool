package com.luckyzyx.luckytool.ui.compose.scopes.others

import com.luckyzyx.luckytool.R
import com.luckyzyx.luckytool.ui.compose.PageSpec
import com.luckyzyx.luckytool.utils.ModulePrefs

/**
 * GPS 摇杆页：Pro 解锁开关（写入 com.theappninjas.fakegpsjoystick）。
 */
object GpsJoyStickPage {

    /** 页面声明：注册键 gps_joy_stick，宿主与作用域为 com.theappninjas.fakegpsjoystick，开启重启作用域菜单；内容为 Pro 解锁开关。 */
    val spec = PageSpec(
        pageKey = "gps_joy_stick",
        prefsName = ModulePrefs,
        packName = "com.theappninjas.fakegpsjoystick",
        scopes = arrayOf("com.theappninjas.fakegpsjoystick"),
        restartEnabled = true,
    ) {
        val c = requireNotNull(context) { "PageScreen 未注入 Context" }
        switch(
            key = "gps_joystick_unlock_pro",
            title = c.getString(R.string.adm_unlock_pro),
        )
    }
}