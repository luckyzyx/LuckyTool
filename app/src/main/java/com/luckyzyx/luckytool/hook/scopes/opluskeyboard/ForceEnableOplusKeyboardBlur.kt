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

    /** 宿主设置键、默认模糊半径与框架类名等常量 */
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

    /**
     * 挂点入口：依次处理三处目标。
     *
     * 1. 用 DexKit 反查读取主题键的零参 boolean 总闸，把其全部零参 boolean 方法拦成 true；
     * 2. 定位读取系统质感模糊开关的方法，拦成 true，使系统开关关闭时也能进入总闸；
     * 3. 定位同时调用 setBlurRadius 与 setBlurParams 的模糊渲染方法，先放行原实现，
     *    再按模块设置里的半径对视图的 ViewRootManager 重设一次模糊半径。
     * 每处 DexKit 查询结果都经 checkDataList 记录日志，缺失只打日志并跳过对应能力，
     * 运行期回调只使用本阶段解析好的句柄。
     */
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
        // 含 SettingsPrefs 与系统键的类/读取方法可能不止一个，先记录候选再要求唯一命中
        val materialBlurSetting = dexKitBridge.findClass {
            matcher {
                usingStrings("SettingsPrefs", SYSTEM_MATERIAL_BLUR)
            }
        }.apply {
            checkDataList("ForceEnableOplusKeyboardBlur MaterialBlurClass", onlyOne = false)
        }.findMethod {
            matcher {
                paramCount(0)
                returnType(classOf<Boolean>())
                usingStrings(SYSTEM_MATERIAL_BLUR, "SettingsPrefs")
            }
        }.apply {
            checkDataList("ForceEnableOplusKeyboardBlur MaterialBlurSetting")
        }.singleOrNull() ?: return
        materialBlurSetting.className.toClass().resolve().apply {
            val materialBlurMethod = firstMethodOrNull { name = materialBlurSetting.methodName }
            if (materialBlurMethod != null) {
                materialBlurMethod.intercept { true }
            } else {
                YLog.error("ForceEnableOplusKeyboardBlur -> material blur setting method not found")
            }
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
        }.apply {
            checkDataList("ForceEnableOplusKeyboardBlur BlurClass")
        }.singleOrNull() ?: return

        val renderMethod = blurClass.findMethod {
            matcher {
                addInvoke { name("setBlurRadius"); declaredClass(VIEW_ROOT_MANAGER) }
                addInvoke { name("setBlurParams"); declaredClass(VIEW_ROOT_MANAGER) }
            }
        }.apply {
            checkDataList("ForceEnableOplusKeyboardBlur RenderMethod", onlyOne = false)
        }.singleOrNull()
        val viewRootManagerField = blurClass.findField {
            matcher {
                type(VIEW_ROOT_MANAGER.toClass())
            }
        }.apply {
            checkDataList("ForceEnableOplusKeyboardBlur ViewRootManagerField", onlyOne = false)
        }.singleOrNull()
        if (renderMethod == null || viewRootManagerField == null) {
            YLog.error("ForceEnableOplusKeyboardBlur -> blur render method or ViewRootManager field not found")
            return
        }

        blurClass.name.toClass().resolve().apply {
            //渲染回调内只复用挂点阶段解析好的句柄，并用 copy() 绑定当前页面实例
            val fieldResolver = firstFieldOrNull { name = viewRootManagerField.fieldName }
            val setBlurRadius = VIEW_ROOT_MANAGER.toClass().resolve().firstMethodOrNull { name = "setBlurRadius" }
            val renderResolver = firstMethodOrNull { name = renderMethod.methodName }
            if (fieldResolver == null || setBlurRadius == null || renderResolver == null) {
                YLog.error(
                    "ForceEnableOplusKeyboardBlur -> blur handles not found after resolve " +
                        "(field=${fieldResolver != null}, setBlurRadius=${setBlurRadius != null}, render=${renderResolver != null})"
                )
                return@apply
            }
            renderResolver.intercept {
                //先让宿主完成原本的模糊设置，再用模块设置里的半径覆盖一遍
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
     * 每步查询都经 checkDataList 记录日志；类或方法为空时返回 null，由调用方记录并跳过。
     */
    private fun findGateClass(): String? {
        val readers = dexKitBridge.findClass {
            matcher {
                usingStrings(KEY_DAY_NIGHT_MODE)
            }
        }.apply {
            checkDataList("ForceEnableOplusKeyboardBlur DayNightReaderClass", onlyOne = false)
        }.findMethod {
            matcher {
                paramCount(0)
                usingStrings(KEY_DAY_NIGHT_MODE)
            }
        }.apply {
            checkDataList("ForceEnableOplusKeyboardBlur DayNightReaderMethod", onlyOne = false)
        }
        readers.forEach { reader ->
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
            }.apply {
                checkDataList("ForceEnableOplusKeyboardBlur GateClass", onlyOne = false)
            }.findMethod {
                matcher {
                    paramCount(0)
                    returnType(classOf<Boolean>())
                    addInvoke {
                        name(reader.methodName)
                        declaredClass(reader.className)
                    }
                }
            }.apply {
                checkDataList("ForceEnableOplusKeyboardBlur GateMethod", onlyOne = false)
            }.singleOrNull()
            if (gate != null) return gate.className
        }
        return null
    }
}