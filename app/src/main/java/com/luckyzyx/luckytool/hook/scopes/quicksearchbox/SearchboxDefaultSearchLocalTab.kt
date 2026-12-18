package com.luckyzyx.luckytool.hook.scopes.quicksearchbox

import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.kavaref.extension.classOf
import com.highcapable.yukihookapi.extension.kavaref.intercept
import com.highcapable.yukihookapi.extension.kavaref.toClass
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.luckyzyx.luckytool.utils.DexkitUtils.checkDataList
import org.luckypray.dexkit.DexKitBridge

/**
 * 让全局搜索默认停在本地搜索 Tab。
 * @property dexKitBridge DexKit 检索桥，仅在 onHook 执行期间可用（由宿主在桥的 use 块内驱动本 hooker）。
 */
class SearchboxDefaultSearchLocalTab(val dexKitBridge: DexKitBridge) : YukiBaseHooker() {

    /**
     * 先定位搜索结果界面类，再按方法体特征找到默认 Tab 决策方法，拦截并固定返回 "local"。
     */
    override fun onHook() {
        //Source SearchResultFragment -> getDefaultTabId
        //Search From com.heytap.common.constants.Tab -> GENERAL -> LOCAL
        dexKitBridge.findClass {
            matcher {
                className("com.heytap.quicksearchbox.ui.fragment.SearchResultFragment")
            }
        }.apply {
            checkDataList("SearchResultFragment")

            findMethod {
                matcher {
                    paramCount(0)
                    returnType(classOf<String>())
                    addUsingField {
                        type("com.heytap.quicksearchbox.core.localsearch.SearchParams")
                    }
                    addUsingField {
                        type("com.heytap.common.bean.TabItems")
                    }
                    addCaller {
                        paramCount(0)
                        returnType(Void.TYPE)
                    }
                }
            }.apply {
                checkDataList("getDefaultTabId")

                // 方法搜索结果为空时放弃 hook，保持宿主默认 Tab 逻辑
                val method = singleOrNull() ?: return@apply
                method.className.toClass().resolve().apply {
                    firstMethod {
                        name = method.methodName
                        emptyParameters()
                        returnType = String::class
                    }.intercept { "local" }
                }
            }
        }
    }
}