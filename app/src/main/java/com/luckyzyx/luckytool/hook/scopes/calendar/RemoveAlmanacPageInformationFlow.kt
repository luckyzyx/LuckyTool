package com.luckyzyx.luckytool.hook.scopes.calendar

import android.view.ViewGroup
import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.kavaref.extension.classOf
import com.highcapable.yukihookapi.extension.kavaref.hook
import com.highcapable.yukihookapi.extension.kavaref.toClass
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.luckyzyx.luckytool.utils.DexkitUtils.checkDataList
import org.luckypray.dexkit.DexKitBridge

/**
 * 移除日历黄历页的信息流广告。
 *
 * 定位黄历页适配器 AlmanacPagesAdapter，把 onCreateViewHolder 的 viewType 参数改为 0，
 * 让宿主加载原生黄历布局，而不是承载信息流广告的 H5 页面。
 *
 * @property dexKitBridge 仅在 [onHook] 执行期间有效的 DexKit 桥，用于定位黄历页适配器
 */
class RemoveAlmanacPageInformationFlow(val dexKitBridge: DexKitBridge) : YukiBaseHooker() {

    /** 定位黄历页适配器并改写 onCreateViewHolder 的 viewType 参数 */
    override fun onHook() {
        //Source AlmanacPagesAdapter -> H5InterfaceHelper getAlmanacUrl
        //类名随版本变（17.0.2 起被 R8 改成同包的 b），按「重写 onCreateViewHolder(ViewGroup, Int)」
        //加「日志标签仍是 AlmanacPagesAdapter」定位，兼容改了名的版本
        dexKitBridge.findClass {
            matcher {
                methods {
                    add {
                        name("onCreateViewHolder")
                        paramTypes(classOf<ViewGroup>(), classOf<Int>())
                    }
                }
                usingStrings("AlmanacPagesAdapter")
            }
        }.apply {
            checkDataList("AlmanacPagesAdapter")

            singleOrNull()?.name?.toClass()?.resolve()?.apply {
                firstMethod {
                    name = "onCreateViewHolder"
                    parameterCount = 2
                }.hook {
                    before {
                        //viewType 为 8 时走 H5 的 page_almanac_normal_web，置 0 改走原生 page_almanac 布局
                        lastArg().set(0)
                    }
                }
            }
        }
    }
}