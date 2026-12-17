package com.luckyzyx.luckytool.ui.compose.scopes.apps

import android.content.Intent
import com.luckyzyx.luckytool.R
import com.luckyzyx.luckytool.ui.compose.PageSpec
import com.luckyzyx.luckytool.ui.compose.components.PrefRowChevron
import com.luckyzyx.luckytool.utils.ModulePrefs
import com.luckyzyx.luckytool.utils.checkPackName
import com.luckyzyx.luckytool.utils.showToast

/**
 * 浏览器页：广告、窗口数量限制与搜索栏推广的开关，以及简洁模式入口。
 * 简洁模式入口只在装有 com.heytap.browser 时出现，点击跳浏览器自身的首页设置页。
 */
object OplusBrowserPage {

    /** 浏览器页配置：宿主包 com.heytap.browser 及单包作用域，声明简洁模式入口与广告、窗口限制、搜索栏推广开关。 */
    val spec = PageSpec(
        pageKey = "oplus_browser",
        prefsName = ModulePrefs,
        packName = "com.heytap.browser",
        scopes = arrayOf("com.heytap.browser"),
        restartEnabled = true,
    ) {
        val c = requireNotNull(context) { "PageScreen 未注入 Context" }
        // 简洁模式入口跳转宿主内部设置页，未安装宿主时不提供
        if (c.checkPackName("com.heytap.browser")) {
            group {
                click(
                    title = c.getString(R.string.browser_concise_mode),
                    trailing = { PrefRowChevron() },
                    onClick = {
                        try {
                            Intent().apply {
                                setClassName(
                                    "com.heytap.browser",
                                    "com.heytap.browser.settings.component.BrowserPreferenceActivity"
                                )
                                putExtra(
                                    "key.fragment.name",
                                    "com.heytap.browser.settings.homepage.HomepagePreferenceFragment"
                                )
                                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                addFlags(Intent.FLAG_ACTIVITY_MULTIPLE_TASK)
                                addFlags(Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
                                c.startActivity(this)
                            }
                        } catch (_: Exception) {
                            // 宿主版本缺少该 Activity 或未导出时会抛异常，这里提示版本不匹配
                            c.showToast("Error: Please check your browser version!")
                        }
                    },
                )
            }
        }
        group(title = c.getString(R.string.ads)) {
            switch(
                key = "remove_ads_from_download_dialog",
                title = c.getString(R.string.remove_ads_from_download_dialog),
            )
            switch(
                key = "remove_ads_at_download_page_bottom",
                title = c.getString(R.string.remove_ads_at_download_page_bottom),
            )
            switch(
                key = "remove_browser_window_limit_number",
                title = c.getString(R.string.remove_browser_window_limit_number),
            )
            switch(
                key = "remove_browser_search_bar_app_promotion",
                title = c.getString(R.string.remove_browser_search_bar_app_promotion),
            )
        }
    }
}