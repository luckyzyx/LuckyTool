package com.luckyzyx.luckytool.hook.scopes.games

import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.kavaref.extension.VariousClass
import com.highcapable.yukihookapi.extension.kavaref.hook
import com.highcapable.yukihookapi.extension.kavaref.toClass
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker

/**
 * 解锁游戏助手的 X 模式（散热背夹全开）特性，运行在 com.coloros.gamespaceui 进程。
 * 按历史类名兼容 CoolingBackClipHelper / CoolingBackClipFeature，拦截其单参方法并在返回后置 true。
 */
object EnableXModeFeature : YukiBaseHooker() {

    /** 兼容两个版本的散热背夹功能类，拦截单参且返回类型为 Any 的方法，返回后强制置 true。 */
    override fun onHook() {
        //Source CoolingBackClipHelper / CoolingBackClipFeature
        VariousClass(
            "business.module.perfmode.CoolingBackClipHelper", //V8
            "business.module.perfmode.CoolingBackClipFeature" //V9.0.0
        ).toClass().resolve().apply {
            firstMethod { parameterCount = 1;returnType = Any::class }.hook {
                after {
                    //方法返回能力对象/开关值，统一置 true 使 X 模式可用
                    result = true
                }
            }
        }
    }
}