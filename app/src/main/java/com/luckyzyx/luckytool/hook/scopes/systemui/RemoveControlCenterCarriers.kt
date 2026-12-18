package com.luckyzyx.luckytool.hook.scopes.systemui

import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.yukihookapi.extension.kavaref.hook
import com.highcapable.yukihookapi.extension.kavaref.toClass
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.highcapable.yukihookapi.hook.log.YLog

/**
 * 移除控制中心底部的副卡运营商文字。
 * 运行在 systemui 进程：拦截 OplusSecondCarrierText 的三参构造器，构造完成后清空 mCarrierTextCallback 字段，
 * 使宿主不再回调更新运营商文案；字段缺失时只记日志并跳过。
 */
object RemoveControlCenterCarriers : YukiBaseHooker() {
    /** 拦截副卡文字控件的构造器，构造后断开其文本回调。 */
    override fun onHook() {
        //Source OplusSecondCarrierText
        "com.oplus.systemui.qs.widget.OplusSecondCarrierText".toClass().resolve().apply {
            firstConstructor {
                parameterCount = 3
            }.hook {
                after {
                    // 运行期按实例查字段并置空；字段缺失只记日志，不影响控件本身
                    firstFieldOrNull { name = "mCarrierTextCallback" }?.of(instance)?.set(null)
                        ?: YLog.error("RemoveControlCenterCarriers: mCarrierTextCallback not found, skip")
                }
            }
        }
    }
}