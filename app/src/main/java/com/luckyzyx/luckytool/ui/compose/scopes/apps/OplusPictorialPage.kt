package com.luckyzyx.luckytool.ui.compose.scopes.apps

import com.luckyzyx.luckytool.R
import com.luckyzyx.luckytool.ui.compose.PageSpec
import com.luckyzyx.luckytool.utils.ModulePrefs

/**
 * 画报页：去掉图片与视频保存水印的开关。
 */
object OplusPictorialPage {

    /** 页面声明：注册键 oplus_pictorial，宿主与作用域为 com.heytap.pictorial，开启重启作用域菜单；内容为图片与视频保存水印开关。 */
    val spec = PageSpec(
        pageKey = "oplus_pictorial",
        prefsName = ModulePrefs,
        packName = "com.heytap.pictorial",
        scopes = arrayOf("com.heytap.pictorial"),
        restartEnabled = true,
    ) {
        val c = requireNotNull(context) { "PageScreen 未注入 Context" }
        switch(
            key = "remove_image_save_watermark",
            title = c.getString(R.string.remove_image_save_watermark),
        )
        switch(
            key = "remove_video_save_watermark",
            title = c.getString(R.string.remove_video_save_watermark),
        )
    }
}