package com.luckyzyx.luckytool.hook.scopes.games

import android.util.ArraySet
import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.yukihookapi.extension.kavaref.hook
import com.highcapable.yukihookapi.extension.kavaref.toClass
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.highcapable.yukihookapi.hook.log.YLog
import com.luckyzyx.luckytool.utils.ModulePrefs

/**
 * 自定义弹幕通知白名单注入，运行在 com.coloros.gamespaceui 进程。
 * onHook 时读取白名单集合，拦截 GameBarrageUtil 的应用状态初始化与开关映射读取，
 * 把白名单应用补齐到宿主的状态表中，使这些应用可以发送弹幕通知。
 */
object CustomBarrageNotificationWhitelist : YukiBaseHooker() {

    /** 读取白名单集合并拦截 GameBarrageUtil 的状态初始化与开关映射方法；白名单为空时不改动宿主结果。 */
    override fun onHook() {
        val set = preferences(ModulePrefs).getStringSet(
            "custom_barrage_notification_whitelist_list", ArraySet()
        )

        //Source GameBarrageUtil
        "com.coloros.gamespaceui.module.barrage.GameBarrageUtil".toClass().resolve().apply {
            firstMethod { name = "initAppState" }.hook {
                before {
                    if (set.isEmpty()) return@before

                    //白名单非空才需要读取/写回宿主状态表；方法缺失时记日志并放行原实现
                    val gameBarrageApplicationState = firstMethodOrNull {
                        name = "getGameBarrageApplicationState"
                    }?.invoke<HashMap<String, String>>() ?: run {
                        YLog.error("CustomBarrageNotificationWhitelist -> getGameBarrageApplicationState not found")
                        return@before
                    }
                    if (gameBarrageApplicationState.isEmpty() || gameBarrageApplicationState.size != set.size) {
                        set.forEachIndexed { _, s ->
                            if (!gameBarrageApplicationState.containsKey(s)) {
                                gameBarrageApplicationState[s] = "1"
                            }
                        }
                        //写回失败只记日志，当前仍把补全后的状态表作为结果返回
                        firstMethodOrNull { name = "setGameBarrageApplicationState" }?.invoke(
                            gameBarrageApplicationState
                        ) ?: YLog.error("CustomBarrageNotificationWhitelist -> setGameBarrageApplicationState not found")
                    }
                    result = gameBarrageApplicationState
                }
            }
            firstMethod { name = "getGameBarrageAppSwitchMap" }.hook {
                before {
                    if (set.isEmpty()) return@before

                    val hashMap = java.util.HashMap<String, String>()
                    //状态表读取失败时保留宿主原映射
                    val gameBarrageApplicationState = firstMethodOrNull {
                        name = "getGameBarrageApplicationState"
                    }?.invoke<HashMap<String, String>>() ?: run {
                        YLog.error("CustomBarrageNotificationWhitelist -> getGameBarrageApplicationState not found")
                        return@before
                    }
                    set.forEachIndexed { _, s ->
                        hashMap[s] = gameBarrageApplicationState.getOrDefault(s, "1")
                    }
                    result = hashMap
                }
            }
        }
    }
}