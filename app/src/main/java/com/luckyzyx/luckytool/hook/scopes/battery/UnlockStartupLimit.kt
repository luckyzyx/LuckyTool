package com.luckyzyx.luckytool.hook.scopes.battery

import android.content.Context
import android.content.Intent
import android.os.Bundle
import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.kavaref.extension.classOf
import com.highcapable.yukihookapi.extension.kavaref.intercept
import com.highcapable.yukihookapi.extension.kavaref.toClass
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.luckyzyx.luckytool.utils.DexkitUtils.checkDataList
import org.luckypray.dexkit.DexKitBridge

/**
 * 解除启动管理器的自启动数量上限。
 *
 * 通过 DexKit 匹配持有 RecordDatabase 字段的 StartupManager 类，并定位其中使用 5、20 阈值且
 * 无参返回 Int 的方法，拦截后固定返回 999，让宿主不再按默认上限裁剪自启动应用。
 *
 * @property dexKitBridge 仅在 [onHook] 执行期间有效的 DexKit 桥，用于定位目标类与方法
 */
class UnlockStartupLimit(val dexKitBridge: DexKitBridge) : YukiBaseHooker() {

    /** 定位 StartupManager 的阈值读取方法并返回一个足够大的固定值 */
    override fun onHook() {
        //记录数据库类名，作为 StartupManager 的字段类型锚点参与匹配
        val recordDatabase = "com.oplus.startupapp.data.database.RecordDatabase"

        //Source StartupManager.java
        //Search -> ? 5 : 20; -> Method
        dexKitBridge.findClass {
            matcher {
                addFieldForType(classOf<Context>())
                addFieldForType(recordDatabase)
                usingStrings("StartupManager")
                addMethod { paramCount(0);returnType(classOf<Int>()) }
                addMethod { paramTypes(classOf<Intent>());returnType(Void.TYPE) }
                addMethod { paramTypes(classOf<Bundle>());returnType(Void.TYPE) }
            }
        }.apply {
            checkDataList("UnlockStartupLimit class")
            findMethod {
                matcher {
                    paramCount(0)
                    returnType(classOf<Int>())
                    usingNumbers(5, 20)
                }
            }.apply {
                checkDataList("UnlockStartupLimit")
                //方法名随版本混淆，用定位到的真实类名、方法名重新解析后拦截
                singleOrNull()?.let { data ->
                    data.className.toClass().resolve().apply {
                        firstMethod {
                            name = data.methodName
                            emptyParameters()
                            returnType = Int::class
                        }.intercept { 999 }
                    }
                }
            }
        }
    }
}