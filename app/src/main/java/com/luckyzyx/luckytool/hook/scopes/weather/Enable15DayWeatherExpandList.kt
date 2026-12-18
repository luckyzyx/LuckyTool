package com.luckyzyx.luckytool.hook.scopes.weather

import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.kavaref.extension.classOf
import com.highcapable.yukihookapi.extension.kavaref.hookAll
import com.highcapable.yukihookapi.extension.kavaref.interceptAll
import com.highcapable.yukihookapi.extension.kavaref.toClass
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker

/**
 * 放开天气十五天预报列表的展开入口（天气进程）。
 *
 * 宿主默认按配置关闭 15 天列表：这里一方面在 FutureDayWeatherItem 构造时把
 * 是否允许展开的 Boolean 参数强制改为 true，另一方面让 UIConfigManager 中
 * 读取 15 天展开配置的方法恒返回 true，使列表入口与展开能力同时打开。
 */
object Enable15DayWeatherExpandList : YukiBaseHooker() {

    /** 安装列表项构造拦截与配置开关拦截。 */
    override fun onHook() {
        //Source FutureDayWeatherItem
        "com.oplus.weather.main.view.itemview.FutureDayWeatherItem".toClass().resolve().apply {
            // 只有带 isAllow15DayExpand 字段的版本才有 15 天展开逻辑，缺失时跳过构造 hook
            firstFieldOrNull { name = "isAllow15DayExpand";type = Boolean::class } ?: return@apply
            constructor {
                parameters { it.contains(classOf<Boolean>()) }
            }.hookAll {
                before {
                    // 构造参数里有多个 Boolean 时只改「允许展开」那个，其余（如是否显示）保持原值
                    arg(args.indexOfFirst { it is Boolean }).set(true)
                }
            }
        }

        //Source UIConfigManager
        "com.oplus.weather.uiconfig.UIConfigManager".toClass().resolve().apply {
            // 配置读取方法名带版本后缀，按 Day15ExpandConfig 关键词全部拦截为 true
            method {
                name { it.startsWith("get") && it.contains("Day15ExpandConfig") }
            }.interceptAll { true }
        }
    }
}