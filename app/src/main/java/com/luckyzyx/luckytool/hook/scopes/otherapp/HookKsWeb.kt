package com.luckyzyx.luckytool.hook.scopes.otherapp

import android.content.Context
import android.content.SharedPreferences
import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.kavaref.extension.classOf
import com.highcapable.yukihookapi.extension.kavaref.hookAll
import com.highcapable.yukihookapi.extension.kavaref.toClass
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.highcapable.yukihookapi.hook.log.YLog
import com.luckyzyx.luckytool.utils.DexkitUtils
import com.luckyzyx.luckytool.utils.DexkitUtils.checkDataList
import com.luckyzyx.luckytool.utils.ModulePrefs

/**
 * 解锁 KsWeb（KSWEB）专业版的 hooker 对象。
 *
 * 开关开启时用 DexKit 定位许可证/版本判断类（方法体中含 EXTEND TO PRO VERSION、
 * CHECK SERIAL KEY、KSWEB PRO、KSWEB STANDARD 等提示，并有布尔、整型状态字段），
 * 挂钩该类所有无参返回 Boolean 的方法：执行前把布尔状态字段置 true、整型等级字段置 2。
 */
object HookKsWeb : YukiBaseHooker() {

    /**
     * 读取许可证开关；开启时创建 DexKit 桥，先在挂点阶段解析布尔/整型字段句柄，
     * 再挂钩目标方法，before 回调里用 copy() 绑定当前实例写值；
     * 类、字段任一缺失只记录日志并跳过，避免运行期抛错式查找。
     */
    override fun onHook() {
        //是否去除许可证校验，默认关闭
        val isPro = preferences(ModulePrefs).getBoolean("ksweb_remove_check_license", false)
        if (!isPro) return
        //Source EXTEND TO PRO VERSION / CHECK SERIAL KEY / KSWEB PRO / KSWEB STANDARD
        DexkitUtils.create(appInfo.sourceDir) { dexKitBridge ->
            val licenseClass = dexKitBridge.findClass {
                matcher {
                    fields {
                        addForType(classOf<Int>())
                        addForType(classOf<Boolean>())
                        addForType(classOf<SharedPreferences>())
                    }
                    methods {
                        add { paramCount(0);returnType(classOf<Int>()) }
                        add { paramCount(0);returnType(classOf<Boolean>()) }
                        add { paramTypes(classOf<Int>());returnType(Void.TYPE) }
                        add { paramTypes(classOf<Context>());returnType(Void.TYPE) }
                    }
                    usingStrings(
                        "EXTEND TO PRO VERSION",
                        "CHECK SERIAL KEY",
                        "KSWEB PRO",
                        "KSWEB STANDARD"
                    )
                }
            }.apply {
                checkDataList("HookKsWeb")
            }.singleOrNull() ?: return@create

            licenseClass.name.toClass().resolve().apply {
                // 布尔字段表示已授权标记，整型字段表示许可等级，二者都在回调里写值
                val enabledField = firstFieldOrNull { type = Boolean::class }
                    ?: run {
                        YLog.error("HookKsWeb: Boolean license field not found")
                        return@create
                    }
                val levelField = firstFieldOrNull { type = Int::class }
                    ?: run {
                        YLog.error("HookKsWeb: Int license field not found")
                        return@create
                    }

                method {
                    emptyParameters()
                    returnType = Boolean::class
                }.hookAll {
                    before {
                        // 字段句柄是单实例绑定，这里每次 copy() 后绑定当前回调实例
                        runCatching {
                            enabledField.copy().of(instance).set(true)
                            levelField.copy().of(instance).set(2)
                        }.onFailure {
                            YLog.error("HookKsWeb: set license fields failed", it)
                        }
                    }
                }
            }
        }
    }
}