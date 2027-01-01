package com.luckyzyx.luckytool.hook.scopes.games

import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.kavaref.extension.classOf
import com.highcapable.yukihookapi.extension.kavaref.intercept
import com.highcapable.yukihookapi.extension.kavaref.toClass
import com.highcapable.yukihookapi.extension.kavaref.toClassOrNull
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.luckyzyx.luckytool.utils.DexkitUtils.checkDataList
import org.luckypray.dexkit.DexKitBridge

/**
 * 移除游戏助手温度过高检测，运行在 com.oplus.games 进程。
 *
 * 宿主把过温判断收敛在 CoolingBubbleTipsHelper 里：
 * - 旧版宿主：类名未被混淆，过温阈值是类的 int 字段，初始化为正值时改为 100 即不再触发；
 * - ColorOS 17 起：该类被 R8 合并混淆，阈值变成方法里的硬编码常量，改写字段不再生效；
 *   这里改为拦截两个判断入口——`isOpenXMode` 恒返回可开启状态（不再因温度拦下 X 模式），
 *   `onHightTemperature` 直接跳过（不再弹出过温气泡）。
 * @property dexKitBridge DexKit 检索桥，仅在 onHook 执行期间可用（由宿主在桥的 use 块内驱动本 hooker）。
 */
class RemoveGameAssistantTemperatureDetection(private val dexKitBridge: DexKitBridge) : YukiBaseHooker() {

    companion object {
        /** 旧版宿主的 CoolingBubbleTipsHelper 类名（未被混淆） */
        private const val LEGACY_CLASS = "business.module.perfmode.CoolingBubbleTipsHelper"
    }

    /** 优先按旧版类名改写实例阈值字段；类不存在时按方法体内的日志标签定位 ColorOS 17 的判断方法。 */
    override fun onHook() {
        //旧版：类名固定且阈值在字段里，只把已初始化的正数阈值改写为 100
        val legacy = LEGACY_CLASS.toClassOrNull()
        if (legacy != null) {
            legacy.resolve().apply {
                field { type = Int::class }.forEach {
                    val value = it.get<Int>() ?: return@forEach
                    //仅改写已初始化的正数阈值，跳过 0 或负数等非阈值字段
                    if (value > 0) it.set(100)
                }
            }
            return
        }

        //ColorOS 17：类名混淆，按方法体内的日志标签定位判断入口
        val classes = dexKitBridge.findClass {
            matcher {
                usingStrings("CoolingBubbleTipsHelper")
            }
        }.apply {
            //同一个工具类文件里可能有多个类引用这个日志标签，不要求唯一命中
            checkDataList("RemoveGameAssistantTemperatureDetection", onlyOne = false)
        }

        //isOpenXMode(Z): Z —— 温度在阈值内返回 true，否则返回 false 并提示；恒返回 true 让温度不再拦下 X 模式
        classes.findMethod {
            matcher {
                paramTypes(classOf<Boolean>())
                returnType(classOf<Boolean>())
                usingStrings("isOpenXMode:")
            }
        }.apply {
            checkDataList("RemoveGameAssistantTemperatureDetection isOpenXMode", onlyOne = false)
        }.forEach { data ->
            data.className.toClass().resolve().apply {
                firstMethodOrNull {
                    name = data.methodName
                    parameterCount = data.paramCount
                    returnType = Boolean::class
                }?.intercept { true }
            }
        }

        //onHightTemperature(I): V —— 温度达到阈值时弹过温气泡，直接跳过整个方法
        classes.findMethod {
            matcher {
                paramTypes(classOf<Int>())
                returnType(Void.TYPE)
                usingStrings("onHightTemperature:")
            }
        }.apply {
            checkDataList("RemoveGameAssistantTemperatureDetection onHightTemperature", onlyOne = false)
        }.forEach { data ->
            data.className.toClass().resolve().apply {
                firstMethodOrNull {
                    name = data.methodName
                    parameterCount = data.paramCount
                    returnType = Void.TYPE
                }?.intercept { null }
            }
        }
    }
}