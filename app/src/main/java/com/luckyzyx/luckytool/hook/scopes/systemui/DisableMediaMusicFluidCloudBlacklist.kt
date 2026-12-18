package com.luckyzyx.luckytool.hook.scopes.systemui

import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.yukihookapi.extension.kavaref.hook
import com.highcapable.yukihookapi.extension.kavaref.toClass
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.highcapable.yukihookapi.hook.log.YLog
import com.oplus.media.OplusMediaControlManager

/**
 * 禁用音乐流体云黑名单：拦截 OplusMediaDataModelImpl.setMediaControlBlackList，
 * 把宿主媒体控制黑名单替换成空包名列表，使所有音乐应用都允许使用流体云控制。
 */
object DisableMediaMusicFluidCloudBlacklist : YukiBaseHooker() {
    /** hook 宿主设置媒体控制黑名单的方法，在调用前把黑名单设为仅含空包名并跳过原实现 */
    override fun onHook() {
        //Source OplusMediaDataModelImpl
        "com.oplus.systemui.media.model.OplusMediaDataModelImpl".toClass().resolve().apply {
            firstMethod {
                name = "setMediaControlBlackList"
                parameters(List::class)
            }.hook {
                before {
                    //运行期按实例取 manager 字段，取不到则放行原实现，避免强制走空黑名单分支
                    val manager = firstFieldOrNull {
                        type = OplusMediaControlManager::class
                    }?.of(instance)?.get<OplusMediaControlManager>() ?: run {
                        YLog.error("DisableMediaMusicFluidCloudBlacklist manager field not found")
                        return@before
                    }
                    manager.setMediaControlDenyList(listOf(""))
                    result = null
                }
            }
        }
    }
}