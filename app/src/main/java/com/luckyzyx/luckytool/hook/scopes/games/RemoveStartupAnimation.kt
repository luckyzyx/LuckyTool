package com.luckyzyx.luckytool.hook.scopes.games

import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.yukihookapi.extension.kavaref.intercept
import com.highcapable.yukihookapi.extension.kavaref.toClass
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.luckyzyx.luckytool.utils.DexkitUtils.checkDataList
import org.luckypray.dexkit.DexKitBridge

/**
 * 移除游戏启动动画，运行在 com.coloros.gamespaceui 进程。
 * 启动动画弹窗由 StartupAnimationFeature 特性在 initialize 中创建并上屏；
 * 同时拦截 isSupported 与 initialize 两道闸门并恒返回 false，使特性无法进入调度和初始化。
 * @param dexKitBridge 宿主 APK 的 DexKit 桥，仅在 [onHook] 内有效
 */
class RemoveStartupAnimation(val dexKitBridge: DexKitBridge) : YukiBaseHooker() {

    /** 定位与拦截启动动画特性所需的宿主字符串常量 */
    private companion object {
        /** 启动动画特性的特性 id 字符串，用于定位特性类 */
        const val FEATURE_ID = "startup_animation"
        /** 特性能力闸门方法名，与 FEATURE_ID 一起圈定启动动画特性类 */
        const val IS_SUPPORTED = "isSupported"
        /** 特性初始化方法名，拦截后返回 false 使特性初始化失败并跳过弹窗创建 */
        const val INITIALIZE = "initialize"
    }

    /** 按 FEATURE_ID 与 isSupported 方法定位启动动画特性类，拦截 isSupported 与 initialize 并返回 false。 */
    override fun onHook() {
        //启动动画弹窗由 StartupAnimationFeature 这个特性在 initialize 里创建并上屏，只有特性被初始化才会出现
        //getFeatureId 返回常量 "startup_animation"，再叠加能力闸门 isSupported(游戏信息, 续体) 两个参数的条件定位到这个特性类
        //Source StartupAnimationFeature
        val featureClass = dexKitBridge.findClass {
            matcher {
                usingStrings(FEATURE_ID)
                methods {
                    add {
                        name = IS_SUPPORTED
                        paramCount(2)
                    }
                }
            }
        }.checkDataList("RemoveStartupAnimation find StartupAnimationFeature").singleOrNull() ?: return

        //两道闸门都关掉：isSupported 返回 false 的特性进不了调度器候选集，弹窗、素材下载、埋点都不发生
        //initialize 返回 false 兜住绕过候选集直接初始化的路径，在弹窗代码执行之前就结束，特性报初始化失败（它没有子特性）
        //两处返回值都必须给 Boolean：调用方按 Boolean 拆箱，返回 null 会在解包处抛异常
        featureClass.name.toClass().resolve().apply {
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