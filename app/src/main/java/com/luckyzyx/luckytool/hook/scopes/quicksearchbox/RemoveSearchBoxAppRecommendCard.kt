package com.luckyzyx.luckytool.hook.scopes.quicksearchbox

import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.kavaref.extension.VariousClass
import com.highcapable.kavaref.extension.classOf
import com.highcapable.yukihookapi.extension.kavaref.hook
import com.highcapable.yukihookapi.extension.kavaref.toClass
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker

/**
 * 移除全局搜索中“应用推荐”卡片的展示内容。
 * 在宿主搜索框进程内拦截推荐视图接收应用列表的方法，进入原实现前清空列表。
 */
object RemoveSearchBoxAppRecommendCard : YukiBaseHooker() {

    /**
     * 定位应用推荐视图类，拦截参数首项为列表、参数数量 2~4 的方法并在调用前清空列表。
     */
    override fun onHook() {
        //Source AliveAppRecommendView -> view_alive_app
        VariousClass(
            "com.heytap.quicksearchbox.ui.widget.AliveAppRecommendView",
            "com.heytap.quicksearchbox.ui.widget.advicesub.AliveAppRecommendView" //C15
        ).toClass().resolve().apply {
            firstMethod {
                parameters { it[0] == classOf<List<*>>() && it[1] == classOf<Boolean>() }
                parameterCount { it in 2..4 }
            }.hook {
                before {
                    // 清空即将渲染的应用列表，推荐卡片因无数据而不显示
                    firstArg().get<ArrayList<Any>>()?.clear()
                }
            }
        }
    }
}