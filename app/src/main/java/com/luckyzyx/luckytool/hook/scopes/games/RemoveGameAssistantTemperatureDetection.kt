package com.luckyzyx.luckytool.hook.scopes.games

import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.yukihookapi.extension.kavaref.toClass
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker

/**
 * 移除游戏助手温度过高提示的触发条件，运行在 com.coloros.gamespaceui 进程。
 * CoolingBubbleTipsHelper 中保存温度阈值的 int 字段初始化为正值时改为 100，
 * 让宿主的温度检测达不到提示阈值。
 */
object RemoveGameAssistantTemperatureDetection : YukiBaseHooker() {

    /** 遍历 CoolingBubbleTipsHelper 的 int 字段，把大于 0 的阈值改为 100。 */
    override fun onHook() {
        //Source CoolingBubbleTipsHelper
        "business.module.perfmode.CoolingBubbleTipsHelper".toClass().resolve().apply {
            field { type = Int::class }.forEach {
                val value = it.get<Int>() ?: return@forEach
                //仅改写已初始化的正数阈值，跳过 0 或负数等非阈值字段
                if (value > 0) it.set(100)
            }
        }
    }
}