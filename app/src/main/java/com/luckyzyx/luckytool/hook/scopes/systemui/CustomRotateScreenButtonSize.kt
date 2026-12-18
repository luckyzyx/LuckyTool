package com.luckyzyx.luckytool.hook.scopes.systemui

import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import com.highcapable.kavaref.extension.classOf
import com.highcapable.kavaref.extension.isSubclassOf
import com.highcapable.kavaref.extension.loadClassOrNull
import com.highcapable.kavaref.extension.makeAccessible
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.highcapable.yukihookapi.hook.log.YLog
import com.luckyzyx.luckytool.utils.DexkitUtils.checkDataList
import com.luckyzyx.luckytool.utils.ModulePrefs
import org.luckypray.dexkit.DexKitBridge
import java.util.WeakHashMap
import kotlin.math.roundToInt

/**
 * 旋转屏幕悬浮按钮尺寸：按设置百分比（50%~100%）缩小 FloatingRotationButton 的按钮直径。
 * 通过 DexKit 按窗口标题与调用结构定位控制器、尺寸初始化方法、按钮字段与直径字段，
 * 在初始化时记录每个按钮的原始直径，在窗口布局回调里改写按钮尺寸与对应 LayoutParams。
 * @param dexKitBridge DexKit 桥，仅在 onHook 定位期间使用，桥随 onHook 结束关闭
 */
class CustomRotateScreenButtonSize(val dexKitBridge: DexKitBridge) : YukiBaseHooker() {

    /** 尺寸换算与 hook 辅助工具，供本 hooker 内部及同类流程复用 */
    internal companion object {
        /**
         * 将按钮原始直径按百分比缩放（百分比限制在 50~100），结果四舍五入并至少保留 1px
         */
        fun scaledDiameter(originalDiameter: Int, percent: Int): Int =
            (originalDiameter * percent.coerceIn(50, 100) / 100f).roundToInt().coerceAtLeast(1)
    }

    /** 按钮 View 到原始直径的映射；弱引用键随按钮回收自动清理，首次读取时写入 */
    private val originalDiameters = WeakHashMap<View, Int>()
    /** 是否已打印过一次缩放结果日志，避免每次布局回调都刷日志 */
    private var hasLoggedScaledSize = false

    /** 读取缩放百分比并让 DexKit 完成全部定位，随后安装尺寸缓存与窗口布局两个 hook */
    override fun onHook() {
        val percent = preferences(ModulePrefs).getInt("custom_rotate_screen_button_size", 100)
            .coerceIn(50, 100)
        if (percent == 100) return
        val loader = hostClassLoader ?: return

        //Source FloatingRotationButton C13+
        //通过窗口标题和公开 API 定位, 不依赖混淆后的类名、方法名和字段名。
        val layoutData = dexKitBridge.findClass {
            matcher {
                usingStrings("FloatingRotationButton")
            }
        }.apply {
            checkDataList("CustomRotateScreenButtonSize layoutMethod class")
        }.findMethod {
            matcher {
                paramCount(0)
                returnType(classOf<WindowManager.LayoutParams>())
                usingStrings("FloatingRotationButton")
                addInvoke {
                    name("setTitle")
                    paramTypes(classOf<CharSequence>())
                }
                addInvoke {
                    name("getRotation")
                    paramCount(0)
                    returnType(classOf<Int>())
                }
            }
        }.checkDataList("CustomRotateScreenButtonSize layoutMethod").singleOrNull() ?: return

        val controllerClass = dexKitBridge.getClassData(layoutData.className) ?: return
        val dimensionData = controllerClass.findMethod {
            matcher {
                paramCount(0)
                returnType(Void.TYPE)
                addInvoke {
                    name("getDimensionPixelSize")
                    paramTypes(classOf<Int>())
                    returnType(classOf<Int>())
                }
                addInvoke {
                    name("setLayoutParams")
                    paramTypes(classOf<ViewGroup.LayoutParams>())
                }
            }
        }.checkDataList("CustomRotateScreenButtonSize dimensionMethod").singleOrNull() ?: return

        //同时被尺寸初始化与窗口布局流程读取的 View 字段才是按钮, 外层 ViewGroup 不在此列。
        val buttonData = controllerClass.findField {
            matcher {
                addReadMethod { descriptor(layoutData.descriptor) }
                addReadMethod { descriptor(dimensionData.descriptor) }
            }
        }.checkDataList("CustomRotateScreenButtonSize buttonFields", onlyOne = false)
            .singleOrNull { field ->
                loader.loadClassOrNull(field.typeName)?.isSubclassOf(classOf<View>()) == true
            } ?: return
        val buttonClass = dexKitBridge.getClassData(buttonData.typeName) ?: return

        //直径设置方法由尺寸初始化方法调用, 并由它唯一定位测量直径字段。
        val setterData = buttonClass.findMethod {
            matcher {
                paramTypes(classOf<Int>())
                returnType(Void.TYPE)
                addCaller { descriptor(dimensionData.descriptor) }
            }
        }.checkDataList("CustomRotateScreenButtonSize diameterSetter").singleOrNull() ?: return
        val diameterData = buttonClass.findField {
            matcher {
                type(classOf<Int>())
                addWriteMethod { descriptor(setterData.descriptor) }
            }
        }.checkDataList("CustomRotateScreenButtonSize diameterField").singleOrNull() ?: return

        val layoutMethod = layoutData.getMethodInstance(loader)
        val dimensionMethod = dimensionData.getMethodInstance(loader)
        val diameterSetter = setterData.getMethodInstance(loader)
        val buttonField = buttonData.getFieldInstance(loader).apply { makeAccessible() }
        val diameterField = diameterData.getFieldInstance(loader).apply { makeAccessible() }

        dimensionMethod.hook {
            after {
                //缓存原始直径供布局回调换算；反射访问异常留在回调内记日志，不向宿主抛出
                runCatching {
                    val button = buttonField.get(instance) as? View ?: return@runCatching
                    val diameter = diameterField.getInt(button)
                    if (diameter > 0) originalDiameters[button] = diameter
                }.onFailure { YLog.error("CustomRotateScreenButtonSize cache diameter failed", it) }
            }
        }
        layoutMethod.hook {
            after {
                runCatching {
                    val layoutParams = result<WindowManager.LayoutParams>() ?: return@runCatching
                    val button = buttonField.get(instance) as? View ?: return@runCatching
                    val originalDiameter = originalDiameters[button]
                        ?: button.layoutParams?.width?.takeIf { it > 0 }
                        ?: return@runCatching
                    val buttonLayoutParams = button.layoutParams ?: return@runCatching
                    val scaledDiameter = scaledDiameter(originalDiameter, percent)
                    if (scaledDiameter == originalDiameter) return@runCatching

                    diameterSetter.invoke(button, scaledDiameter)
                    button.layoutParams = buttonLayoutParams.apply {
                        width = scaledDiameter
                        height = scaledDiameter
                    }
                    //保留原窗口边距, 让系统继续用最终 LayoutParams 更新触摸区域和位置。
                    layoutParams.width += scaledDiameter - originalDiameter
                    layoutParams.height += scaledDiameter - originalDiameter
                    if (!hasLoggedScaledSize) {
                        hasLoggedScaledSize = true
                        YLog.debug(
                            "CustomRotateScreenButtonSize scaled: $originalDiameter -> " +
                                "$scaledDiameter ($percent%)"
                        )
                    }
                }.onFailure { YLog.error("CustomRotateScreenButtonSize scale button failed", it) }
            }
        }
        YLog.debug("CustomRotateScreenButtonSize hook success: $percent%")
    }
}