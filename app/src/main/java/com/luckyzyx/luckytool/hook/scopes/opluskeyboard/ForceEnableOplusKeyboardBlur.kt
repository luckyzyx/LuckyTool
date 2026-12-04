package com.luckyzyx.luckytool.hook.scopes.opluskeyboard

import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.kavaref.extension.classOf
import com.highcapable.yukihookapi.extension.kavaref.intercept
import com.highcapable.yukihookapi.extension.kavaref.interceptAll
import com.highcapable.yukihookapi.extension.kavaref.toClass
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.highcapable.yukihookapi.hook.log.YLog
import com.luckyzyx.luckytool.utils.DexkitUtils.checkDataList
import com.luckyzyx.luckytool.utils.ModulePrefs
import org.luckypray.dexkit.DexKitBridge
import org.luckypray.dexkit.query.enums.StringMatchType

/**
 * 强制启用小布输入法的液态玻璃模糊，并让模块设置里的模糊半径滑条生效。
 *
 * 宿主把「质感模糊开关 / 输入应用白名单 / 折叠屏展开态 / OS 版本 / 主题跟随系统深浅色」收敛到一个总闸方法，
 * 拦成 true 即可，不必逐个改条件；模糊半径则写死在渲染方法里，另外按模块设置覆盖一次。
 */
class ForceEnableOplusKeyboardBlur(val dexKitBridge: DexKitBridge) : YukiBaseHooker() {

    companion object {
        /** 主题深浅色键，宿主用零参方法读它来决定是否跟随系统 */
        private const val KEY_DAY_NIGHT_MODE = "key_day_night_mode"

        /** 系统「质感模糊」总开关，总闸里的 LiveData 由它驱动 */
        private const val SYSTEM_MATERIAL_BLUR = "system_material_blur_enable"

        /** 模块设置里的自定义模糊半径键，与 UI 滑条保持一致 */
        private const val BLUR_RADIUS_KEY = "oplus_keyboard_blur_radius"

        /** 与宿主构造器写死的 0x96（150）一致 */
        private const val DEFAULT_BLUR_RADIUS = 150

        /** 框架模糊半径的落点，宿主渲染方法每次都直接调它 */
        private const val VIEW_ROOT_MANAGER = "com.oplus.view.ViewRootManager"
    }

    override fun onHook() {
        //Source f
        // 总闸类里只有两个零参 boolean：b() 汇总全部条件，c() 读主题键，一起拦成 true
        val gateClass = findGateClass()
        if (gateClass == null) {
            YLog.error("ForceEnableOplusKeyboardBlur -> gate class not found")
            return
        }
        gateClass.toClass().resolve().apply {
            method { emptyParameters(); returnType = Boolean::class }.interceptAll { true }
        }

        //Source o
        // 系统「质感模糊」开关：读它的地方拦住，系统开关关着也能进总闸
        val materialBlurSetting = dexKitBridge.findClass {
            matcher {
                usingStrings("SettingsPrefs", SYSTEM_MATERIAL_BLUR)
            }
        }.findMethod {
            matcher {
                paramCount(0)
                returnType(classOf<Boolean>())
                usingStrings(SYSTEM_MATERIAL_BLUR, "SettingsPrefs")
            }
        }.checkDataList("ForceEnableOplusKeyboardBlur MaterialBlurSetting").single()
        materialBlurSetting.className.toClass().resolve().apply {
            firstMethod { name = materialBlurSetting.methodName }.intercept { true }
        }

        //Source b
        // 渲染方法把构造器写死的 150 交给框架 setBlurRadius(I)V，这里换成设置里的半径；
        // 同类的 c() 是清除路径（先置 0 再清 ViewRootManager 字段，不调 setBlurParams），不会被这里命中
        val blurClass = dexKitBridge.findClass {
            matcher {
                className("com.oplus.keyboard.input.view.blur.", StringMatchType.StartsWith)
                methods {
                    add {
                        addInvoke { name("setBlurRadius"); declaredClass(VIEW_ROOT_MANAGER) }
                        addInvoke { name("setBlurParams"); declaredClass(VIEW_ROOT_MANAGER) }
                    }
                }
            }
        }.checkDataList("ForceEnableOplusKeyboardBlur BlurClass").single()

        val renderMethod = blurClass.findMethod {
            matcher {
                addInvoke { name("setBlurRadius"); declaredClass(VIEW_ROOT_MANAGER) }
                addInvoke { name("setBlurParams"); declaredClass(VIEW_ROOT_MANAGER) }
            }
        }.singleOrNull()
        val viewRootManagerField = blurClass.findField {
            matcher {
                type(VIEW_ROOT_MANAGER.toClass())
            }
        }.singleOrNull()
        if (renderMethod == null || viewRootManagerField == null) {
            YLog.error("ForceEnableOplusKeyboardBlur -> blur render method or ViewRootManager field not found")
            return
        }

        blurClass.name.toClass().resolve().apply {
            val fieldResolver = firstField { name = viewRootManagerField.fieldName }
            val setBlurRadius = VIEW_ROOT_MANAGER.toClass().resolve().firstMethod { name = "setBlurRadius" }
            firstMethod { name = renderMethod.methodName }.intercept {
                proceed().also {
                    runCatching {
                        val viewRootManager = fieldResolver.copy().of(instance).get<Any?>()
                        if (viewRootManager != null) {
                            setBlurRadius.copy().of(viewRootManager).invoke<Unit>(
                                preferences(ModulePrefs).getInt(BLUR_RADIUS_KEY, DEFAULT_BLUR_RADIUS)
                            )
                        }
                    }.onFailure {
                        YLog.error(msg = "ForceEnableOplusKeyboardBlur -> override blur radius failed", e = it)
                    }
                }
            }
        }
    }

    /**
     * 总闸类名：找「零参 boolean 方法里调用了主题读取方法」的类。
     *
     * 读 `key_day_night_mode` 的零参方法会随版本挪位置（1.9.x 由总闸自己的 `c(): Boolean` 读，
     * 1.8.35 下沉到主题工具内部类的 `a(): DayNightMode`），所以不按返回类型挑，用每个候选去试调用方，
     * 谁调出了零参 boolean 谁就是总闸；无关候选（设置页、埋点）找不到这样的调用方，自然被跳过。
     */
    private fun findGateClass(): String? {
        dexKitBridge.findClass {
            matcher {
                usingStrings(KEY_DAY_NIGHT_MODE)
            }
        }.findMethod {
            matcher {
                paramCount(0)
                usingStrings(KEY_DAY_NIGHT_MODE)
            }
        }.forEach { reader ->
            val gate = dexKitBridge.findClass {
                matcher {
                    methods {
                        add {
                            paramCount(0)
                            returnType(classOf<Boolean>())
                            addInvoke {
                                name(reader.methodName)
                                declaredClass(reader.className)
                            }
                        }
                    }
                }
            }.findMethod {
                matcher {
                    paramCount(0)
                    returnType(classOf<Boolean>())
                    addInvoke {
                        name(reader.methodName)
                        declaredClass(reader.className)
                    }
                }
            }.singleOrNull()
            if (gate != null) return gate.className
        }
        return null
    }
}