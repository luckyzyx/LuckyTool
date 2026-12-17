package com.luckyzyx.luckytool.hook.scopes.engineermode

import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.yukihookapi.extension.kavaref.intercept
import com.highcapable.yukihookapi.extension.kavaref.toClass
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker

/**
 * 解锁工程模式中的部分隐藏选项。
 *
 * 通过改写保密服务支持判断与状态读取，让依赖这两项结果的隐藏条目在工程模式中显示。
 */
object UnlockSomeHiddenOptions : YukiBaseHooker() {

    /** 拦截 SecrecyServiceHelper 的支持判断与状态读取，让隐藏选项可见 */
    override fun onHook() {
        //Source SecrecyServiceHelper
        "com.oplus.engineermode.impl.SecrecyServiceHelper".toClass().resolve().apply {
            //恒表示支持，解除相关选项的隐藏
            firstMethod { name = "isSecrecySupported" }.intercept { true }
            //恒返回未开启保密状态，使依赖该状态的选项保持可用
            firstMethod { name = "getSecrecyState" }.intercept { false }
        }
    }
}