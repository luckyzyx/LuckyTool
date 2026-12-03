package com.luckyzyx.luckytool.hook.scopes.calendar

import android.view.ViewGroup
import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.kavaref.extension.classOf
import com.highcapable.yukihookapi.extension.kavaref.hook
import com.highcapable.yukihookapi.extension.kavaref.toClass
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.luckyzyx.luckytool.utils.DexkitUtils.checkDataList
import org.luckypray.dexkit.DexKitBridge

class RemoveAlmanacPageInformationFlow(val dexKitBridge: DexKitBridge) : YukiBaseHooker() {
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

            single().name.toClass().resolve().apply {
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