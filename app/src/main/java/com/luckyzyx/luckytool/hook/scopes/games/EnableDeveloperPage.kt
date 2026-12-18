package com.luckyzyx.luckytool.hook.scopes.games

import android.app.Activity
import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.yukihookapi.extension.kavaref.hook
import com.highcapable.yukihookapi.extension.kavaref.toClassOrNull
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker

/** 解锁游戏助手的开发者选项页面，运行在游戏助手（com.coloros.gamespaceui 等）进程。 */
object EnableDeveloperPage : YukiBaseHooker() {

    /** 拦截 GameDevelopOptionsActivity.onCreate，注入开发者页面参数并清空启动 Intent 防止页面被门控拦截。 */
    override fun onHook() {
        //Source GameDevelopOptionsActivity
        "business.compact.activity.GameDevelopOptionsActivity".toClassOrNull()?.resolve()?.apply {
            firstMethod {
                name = "onCreate"
                parameterCount = 1
            }.hook {
                before {
                    //给当前 Activity 的 Intent 打上开发者页标记与自动化开关，再清空参数让原 onCreate 拿到空 Intent
                    instance<Activity>().intent.apply {
                        putExtra("gameDevelopOptions", "GameDevelopOptionsActivity")
                        putExtra("openAutomation", -1)
                    }
                    firstArg().set(null)
                }
            }
        }
    }
}