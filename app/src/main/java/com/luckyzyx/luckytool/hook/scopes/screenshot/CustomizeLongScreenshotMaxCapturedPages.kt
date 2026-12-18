package com.luckyzyx.luckytool.hook.scopes.screenshot

import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.kavaref.condition.type.VagueType
import com.highcapable.kavaref.extension.classOf
import com.highcapable.yukihookapi.extension.kavaref.intercept
import com.highcapable.yukihookapi.extension.kavaref.toClass
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.luckyzyx.luckytool.utils.DexkitUtils.checkDataList
import org.luckypray.dexkit.DexKitBridge

/**
 * 放开长截图的最大捕获页数 / 像素限制。
 * @property dexKitBridge DexKit 检索桥，仅在 onHook 执行期间可用（由宿主在桥的 use 块内驱动本 hooker）。
 */
class CustomizeLongScreenshotMaxCapturedPages(val dexKitBridge: DexKitBridge) : YukiBaseHooker() {

    /**
     * 定位 StitchLimitUtils 后拦截两个限额判断方法：页数判限恒为 false，裁剪方法恒返回 -1（表示不裁剪）。
     */
    override fun onHook() {
        //Source ScrollCaptureConfigs -> scroll_configs_max_captured_pages / scroll_configs_max_captured_pixels
        //Source StitchLimitUtils -> isCapturedPagesReachLimit / trimToStitchLimit
        dexKitBridge.findClass {
            matcher {
                fieldCount(0)
                methods {
                    add { returnType(classOf<Int>()) }
                    add { returnType(classOf<Boolean>()) }
                    add {
                        paramTypes(classOf<Int>(), classOf<Int>())
                        returnType(classOf<Int>())
                    }
                }
                usingStrings("StitchLimitUtils")
            }
        }.apply {
            checkDataList("CustomizeLongScreenshotMaxCapturedPages")
            // 类搜索结果为空时放弃 hook
            val className = singleOrNull()?.name ?: return@apply
            className.toClass().resolve().apply {
                //isCapturedPagesReachLimit：始终视为未达到页数上限
                firstMethod {
                    parameters(VagueType, Int::class)
                    parameterCount = 2
                    returnType = Boolean::class
                }.intercept { false }
                //trimToStitchLimit：返回 -1 表示不做长度裁剪
                firstMethod {
                    parameters(VagueType, Int::class, Int::class)
                    parameterCount = 3
                    returnType = Int::class
                }.intercept { -1 }
            }
        }
    }
}