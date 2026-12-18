package com.luckyzyx.luckytool.hook.scopes.games

import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.kavaref.extension.classOf
import com.highcapable.yukihookapi.extension.kavaref.intercept
import com.highcapable.yukihookapi.extension.kavaref.toClass
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.luckyzyx.luckytool.utils.DexkitUtils.checkDataList
import org.luckypray.dexkit.DexKitBridge

/**
 * 解锁游戏助手竞技模式支持判定，运行在 com.coloros.gamespaceui 进程。
 * 先按字段与方法结构定位 CompetitionModeManager，再在其中找引用 isSupportCompetitionMode
 * 的无参 Boolean 方法，拦截并恒返回 true。
 * @param dexKitBridge 宿主 APK 的 DexKit 桥，仅在 [onHook] 内有效
 */
class EnableSupportCompetitionMode(val dexKitBridge: DexKitBridge) : YukiBaseHooker() {

    /** 定位 CompetitionModeManager 与 isSupportCompetitionMode 方法，按类名重新解析 KavaRef 句柄并拦截为 true。 */
    override fun onHook() {
        //Source CompetitionModeManager
        //Search isSupportCompetitionMode
        dexKitBridge.findClass {
            matcher {
                fields {
                    addForType(classOf<List<*>>())
                }
                methods {
                add { paramCount(0);returnType(classOf<List<*>>()) }
                    add { paramCount(0);returnType(classOf<Boolean>()) }
                    add { paramTypes(classOf<String>(), classOf<ArrayList<*>>()) }
                }
            }
        }.apply {
            checkDataList("EnableSupportCompetitionMode find CompetitionModeManager")

            findMethod {
                matcher {
                    paramCount(0)
                    returnType(classOf<Boolean>())
                    usingStrings("isSupportCompetitionMode")
                }
            }.apply {
                checkDataList("EnableSupportCompetitionMode find isSupportCompetitionMode")

                //唯一命中时取类名/方法名，再在类上解析无参 Boolean 方法并拦截为 true
                singleOrNull()?.let { methodData ->
                    val targetClass = methodData.className
                    val targetMethod = methodData.methodName
                    targetClass.toClass().resolve().apply {
                        firstMethod {
                            name = targetMethod
                            emptyParameters()
                            returnType = Boolean::class
                        }.intercept { true }
                    }
                }
            }
        }
    }
}