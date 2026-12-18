package com.luckyzyx.luckytool.hook.scopes.games

import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.yukihookapi.extension.kavaref.hook
import com.highcapable.yukihookapi.extension.kavaref.toClassOrNull
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.highcapable.yukihookapi.hook.log.YLog

/**
 * 移除游戏助手工具推荐卡片：拦截推荐布局 `ToolsRecommendCardLayout` 的列表设置方法，
 * 把传入的推荐列表替换成空列表，使推荐卡片没有可展示的数据。运行在游戏助手宿主进程。
 */
object RemoveToolRecommendationCard : YukiBaseHooker() {
    /**
     * 定位推荐卡片布局并拦截其列表参数方法；宿主类或方法缺失时只记日志跳过，
     * 不影响同一进程内其它 hooker 的装载。
     */
    override fun onHook() {
        //Source ToolsRecommendCardLayout
        "business.module.toolsrecommend.ToolsRecommendCardLayout".toClassOrNull()?.resolve()
            ?.apply {
                firstMethodOrNull {
                    parameters(List::class)
                    returnType = Void.TYPE
                }?.hook {
                    before {
                        //清空推荐数据，渲染时自然不会出现推荐卡片
                        runCatching { firstArg().set(ArrayList<Any>()) }
                            .onFailure { YLog.debug("RemoveToolRecommendationCard -> 清空推荐列表失败", it) }
                    }
                } ?: YLog.debug("RemoveToolRecommendationCard -> 未找到推荐列表设置方法，跳过")
            } ?: YLog.debug("RemoveToolRecommendationCard -> 未找到 ToolsRecommendCardLayout，跳过")

        //Source GameToolTileAdapter V9.0.0+
//        "business.toolpanel.adapter.GameToolTileAdapter".toClassOrNull()?.apply {
//            method { name = "onCreateViewHolder" }.hook {
//                after {
//                    val parent = firstArg().get<ViewGroup>() ?: return@after
//                    val id = lastArg().get<Int>() ?: 0
//                    if (id == 10005) result<ViewHolder>()?.itemView?.isVisible = false
//                }
//            }
//        }
    }
}