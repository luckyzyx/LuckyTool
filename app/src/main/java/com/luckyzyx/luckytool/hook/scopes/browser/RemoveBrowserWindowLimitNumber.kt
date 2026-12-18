package com.luckyzyx.luckytool.hook.scopes.browser

import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.kavaref.extension.classOf
import com.highcapable.yukihookapi.extension.kavaref.intercept
import com.highcapable.yukihookapi.extension.kavaref.toClass
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.luckyzyx.luckytool.utils.DexkitUtils.checkDataList
import org.luckypray.dexkit.DexKitBridge

/**
 * 解除浏览器多窗口数量的上限限制。
 *
 * 定位 TabManager 中读取多窗口上限的无参方法，拦截后固定返回 999，
 * 让宿主不再按版本内置的数量裁剪已打开的窗口。
 *
 * @property dexKitBridge 仅在 [onHook] 执行期间有效的 DexKit 桥，用于定位 TabManager 的窗口上限方法
 */
class RemoveBrowserWindowLimitNumber(val dexKitBridge: DexKitBridge) : YukiBaseHooker() {

    /** 定位 TabManager 的窗口数量上限读取方法并固定返回 999 */
    override fun onHook() {
        //Source TabManager
        dexKitBridge.findClass {
            matcher {
                className("com.android.browser.TabManager")
            }
        }.apply {
            checkDataList("RemoveBrowserWindowLimitNumber class")
            findMethod {
                matcher {
                    paramCount(0)
                    returnType(classOf<Int>())
                    usingStrings("TabManager", "multiWindowPerf")
                }
            }.apply {
                checkDataList("RemoveBrowserWindowLimitNumber")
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