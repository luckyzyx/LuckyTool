package com.luckyzyx.luckytool.ui.compose.scopes.apps

import com.luckyzyx.luckytool.R
import com.luckyzyx.luckytool.ui.compose.PageSpec
import com.luckyzyx.luckytool.utils.ModulePrefs

/**
 * 软件商店页：去掉开屏页、更新下载页、我的页面应用推荐，以及默认展开更新列表。
 */
object OplusMarketPage {

    /** 软件商店页配置：宿主包 com.heytap.market 及单包作用域，声明开屏、更新下载、我的页面推荐与更新列表展开开关。 */
    val spec = PageSpec(
        pageKey = "oplus_market",
        prefsName = ModulePrefs,
        packName = "com.heytap.market",
        scopes = arrayOf("com.heytap.market"),
        restartEnabled = true,
    ) {
        val c = requireNotNull(context) { "PageScreen 未注入 Context" }
        switch(
            key = "remove_market_splash_page_app_recommend",
            title = c.getString(R.string.remove_market_splash_page_app_recommend),
        )
        switch(
            key = "remove_market_update_download_page_app_recommend",
            title = c.getString(R.string.remove_market_update_download_page_app_recommend),
        )
        switch(
            key = "remove_market_mine_page_app_recommend",
            title = c.getString(R.string.remove_market_mine_page_app_recommend),
        )
        switch(
            key = "default_expand_update_list",
            title = c.getString(R.string.default_expand_update_list),
        )
    }
}