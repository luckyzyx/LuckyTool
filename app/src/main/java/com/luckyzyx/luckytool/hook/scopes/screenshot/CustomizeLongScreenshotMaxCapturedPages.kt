package com.luckyzyx.luckytool.hook.scopes.screenshot

import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.kavaref.condition.type.VagueType
import com.highcapable.kavaref.extension.classOf
import com.highcapable.yukihookapi.extension.kavaref.intercept
import com.highcapable.yukihookapi.extension.kavaref.toClass
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.highcapable.yukihookapi.hook.log.YLog
import com.luckyzyx.luckytool.utils.DexkitUtils.checkDataList
import org.luckypray.dexkit.DexKitBridge

/**
 * 放开长截图的最大捕获页数 / 像素限制。
 *
 * 宿主把两项限制收敛在 StitchLimitUtils 里：`isCapturedPagesReachLimit` 判断是否达到页数上限，
 * `trimToStitchLimit` 返回裁剪后的长度（-1 表示不裁剪）。这里拦截这两个方法：前者恒返回 false，
 * 后者恒返回 -1。
 *
 * 定位方式分两套：ColorOS 17 起 StitchLimitUtils 被 R8 合并进带字段的大工具类、参数也变成
 * `(状态对象, …)`，原结构条件不再命中，因此优先按方法体内的日志标签定位；旧版宿主的方法体里
 * 没有这些标签，仍按参数数量与返回类型定位。
 * @property dexKitBridge DexKit 检索桥，仅在 onHook 执行期间可用（由宿主在桥的 use 块内驱动本 hooker）。
 */
class CustomizeLongScreenshotMaxCapturedPages(val dexKitBridge: DexKitBridge) : YukiBaseHooker() {

    /** 定位 StitchLimitUtils 后为两个限额判断方法挂拦截：页数判断恒为 false，裁剪方法恒返回 -1（表示不裁剪）。 */
    override fun onHook() {
        //Source ScrollCaptureConfigs -> scroll_configs_max_captured_pages / scroll_configs_max_captured_pixels
        //Source StitchLimitUtils -> isCapturedPagesReachLimit / trimToStitchLimit
        val classes = dexKitBridge.findClass {
            matcher {
                usingStrings("StitchLimitUtils")
            }
        }.apply {
            //ColorOS 17 起多个工具函数被并进同一个类，命中类可能不止一个；空结果由 checkDataList 记 error
            checkDataList("CustomizeLongScreenshotMaxCapturedPages", onlyOne = false)
        }
        if (classes.isNullOrEmpty()) return

        //isCapturedPagesReachLimit：始终视为未达到页数上限
        var reachHooked = false
        //ColorOS 17：方法签名变了，但方法体内的日志标签仍在，优先按标签定位
        classes.findMethod {
            matcher {
                usingStrings("isCapturedPagesReachLimit")
            }
        }.forEach { data ->
            data.className.toClass().resolve().apply {
                //按名字 + 参数个数 + 返回类型取回方法，回调直接返回 false 跳过原实现
                val method = firstMethodOrNull {
                    name = data.methodName
                    parameterCount = data.paramCount
                    returnType = Boolean::class
                }
                if (method != null) {
                    method.intercept { false }
                    reachHooked = true
                }
            }
        }
        if (!reachHooked) {
            //旧版宿主：按参数表定位 (状态对象, int) -> boolean
            classes.forEach { data ->
                runCatching {
                    data.name.toClass().resolve().apply {
                        firstMethod {
                            parameters(VagueType, Int::class)
                            parameterCount = 2
                            returnType = Boolean::class
                        }.intercept { false }
                    }
                }.onSuccess { reachHooked = true }
            }
        }
        if (!reachHooked) YLog.error("CustomizeLongScreenshotMaxCapturedPages -> isCapturedPagesReachLimit not found")

        //trimToStitchLimit：返回 -1 表示不做长度裁剪
        var trimHooked = false
        //ColorOS 17：方法签名变了，但方法体内的日志标签仍在，优先按标签定位
        classes.findMethod {
            matcher {
                usingStrings("trimToStitchLimit")
            }
        }.forEach { data ->
            data.className.toClass().resolve().apply {
                val method = firstMethodOrNull {
                    name = data.methodName
                    parameterCount = data.paramCount
                    returnType = Int::class
                }
                if (method != null) {
                    method.intercept { -1 }
                    trimHooked = true
                }
            }
        }
        if (!trimHooked) {
            //旧版宿主：按参数表定位 (状态对象, int, int) -> int
            classes.forEach { data ->
                runCatching {
                    data.name.toClass().resolve().apply {
                        firstMethod {
                            parameters(VagueType, Int::class, Int::class)
                            parameterCount = 3
                            returnType = Int::class
                        }.intercept { -1 }
                    }
                }.onSuccess { trimHooked = true }
            }
        }
        if (!trimHooked) YLog.error("CustomizeLongScreenshotMaxCapturedPages -> trimToStitchLimit not found")
    }
}