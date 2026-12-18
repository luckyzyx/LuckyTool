package com.luckyzyx.luckytool.hook.scopes.otherapp

import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.kavaref.extension.classOf
import com.highcapable.yukihookapi.extension.kavaref.intercept
import com.highcapable.yukihookapi.extension.kavaref.toClass
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.highcapable.yukihookapi.hook.log.YLog
import com.luckyzyx.luckytool.utils.DexkitUtils
import com.luckyzyx.luckytool.utils.DexkitUtils.checkDataList
import com.luckyzyx.luckytool.utils.ModulePrefs

/**
 * 解锁 Fake GPS Joystick 专业版的 hooker 对象。
 *
 * 开关开启时用 DexKit 定位带 AD_FREE / PRO 标识、返回 Int 的专业版判定方法，
 * 并把链式拦截结果固定为 3（宿主表示专业版的状态码）。
 */
object HookFakeGpsJoyStick : YukiBaseHooker() {

    /**
     * 读取 Pro 开关，关闭时直接返回；开启时在 onHook 阶段创建 DexKit 桥，
     * 先按字符串与数字特征定位类和方法，再按空参 Int 返回值解析并拦截为 3。
     * 定位失败则放弃，保持宿主原有免费版判断。
     */
    override fun onHook() {
        if (!preferences(ModulePrefs).getBoolean("gps_joystick_unlock_pro", false)) return

        //Source
        DexkitUtils.create(appInfo.sourceDir) { dexKitBridge ->
            val proOwner = dexKitBridge.findClass {
                matcher {
                    addMethod { paramCount(0); returnType(classOf<Int>()) }
                    usingStrings("AD_FREE", "PRO")
                }
            }.apply {
                checkDataList("Clazz")
            }

            val proMethod = proOwner.findMethod {
                matcher {
                    paramCount(0)
                    returnType(classOf<Int>())
                    usingStrings("AD_FREE", "PRO")
                    usingNumbers(3600000, 25200000)
                }
            }.apply {
                checkDataList("Method Pro")
            }.singleOrNull() ?: return@create

            proMethod.className.toClass().resolve().apply {
                firstMethodOrNull {
                    name = proMethod.methodName
                    emptyParameters()
                    returnType = Int::class
                }?.intercept { 3 }
                    ?: YLog.error("HookFakeGpsJoyStick: Pro method not found")
            }
        }
    }
}