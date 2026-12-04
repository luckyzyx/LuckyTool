package com.luckyzyx.luckytool.hook.scopes.games

import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.yukihookapi.extension.kavaref.intercept
import com.highcapable.yukihookapi.extension.kavaref.toClass
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.luckyzyx.luckytool.utils.DexkitUtils.checkDataList
import org.luckypray.dexkit.DexKitBridge

class RemoveStartupAnimation(val dexKitBridge: DexKitBridge) : YukiBaseHooker() {

    private companion object {
        const val FEATURE_ID = "startup_animation"
        const val IS_SUPPORTED = "isSupported"
        const val INITIALIZE = "initialize"
    }

    override fun onHook() {
        //启动动画弹窗由 StartupAnimationFeature 这个特性在 initialize 里创建并上屏，只有特性被初始化才会出现
        //getFeatureId 返回常量 "startup_animation"，再叠加能力闸门 isSupported(游戏信息, 续体) 两个参数的条件定位到这个特性类
        dexKitBridge.findClass {
            matcher {
                usingStrings(FEATURE_ID)
                methods {
                    add {
                        name = IS_SUPPORTED
                        paramCount(2)
                    }
                }
            }
        }.apply {
            checkDataList("RemoveStartupAnimation find StartupAnimationFeature")

            //两道闸门都关掉：isSupported 返回 false 的特性进不了调度器候选集，弹窗、素材下载、埋点都不发生
            //initialize 返回 false 兜住绕过候选集直接初始化的路径，在弹窗代码执行之前就结束，特性报初始化失败（它没有子特性）
            //两处返回值都必须给 Boolean：调用方按 Boolean 拆箱，返回 null 会在解包处抛异常
            single().name.toClass().resolve().apply {
                firstMethod {
                    name = IS_SUPPORTED
                    parameterCount = 2
                }.intercept { false }
                firstMethod {
                    name = INITIALIZE
                    parameterCount = 2
                }.intercept { false }
            }
        }
    }
}