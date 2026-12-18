package com.luckyzyx.luckytool.ui.compose.scopes.apps

import com.luckyzyx.luckytool.R
import com.luckyzyx.luckytool.ui.compose.PageSpec
import com.luckyzyx.luckytool.utils.ModulePrefs

/**
 * 搜索框页：去掉推荐卡片与未安装应用建议、默认选中本地搜索页签的开关。
 */
object OplusSearchBoxPage {

    /** 页面声明：注册键 oplus_search_box，宿主与作用域为 com.heytap.quicksearchbox，内容为推荐卡片、未安装应用建议与本地搜索页签开关。 */
    val spec = PageSpec(
        pageKey = "oplus_search_box",
        prefsName = ModulePrefs,
        packName = "com.heytap.quicksearchbox",
        scopes = arrayOf("com.heytap.quicksearchbox"),
    ) {
        val c = requireNotNull(context) { "PageScreen 未注入 Context" }
        switch(
            key = "remove_searchbox_app_recommend_card",
            title = c.getString(R.string.remove_app_recommend_card),
        )
        switch(
            key = "remove_searchbox_uninstalled_app_suggestions",
            title = c.getString(R.string.remove_searchbox_uninstalled_app_suggestions),
        )
        switch(
            key = "searchbox_default_search_local_tab",
            title = c.getString(R.string.searchbox_default_search_local_tab),
        )
    }
}