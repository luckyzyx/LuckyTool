package com.luckyzyx.luckytool.hook.scopes.systemui

import android.content.Context
import android.media.AudioManager
import com.highcapable.kavaref.KavaRef.Companion.asResolver
import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.kavaref.extension.VariousClass
import com.highcapable.kavaref.extension.classOf
import com.highcapable.yukihookapi.extension.kavaref.hook
import com.highcapable.yukihookapi.extension.kavaref.toClass
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.highcapable.yukihookapi.hook.log.YLog

/**
 * 禁用耳机高音量警告：在音量弹窗初始化完成后调用 AudioManager.disableSafeMediaVolume()，
 * 取消耳机音量超过安全阈值时的提示与音量限制。
 */
object DisableHeadphoneHighVolumeWarning : YukiBaseHooker() {
    /** hook 音量弹窗的 init，初始化完成后取 Context 并解除安全媒体音量限制 */
    override fun onHook() {
        //Source VolumeDialogImplEx
        VariousClass(
            "com.oplusos.systemui.volume.VolumeDialogImplEx", //C13
            "com.oplus.systemui.volume.OplusVolumeDialogImpl" //C14
        ).toClass().resolve().apply {
            firstMethod { name = "init" }.hook {
                after {
                    //运行期按实例取 Context 与 AudioManager 方法，缺失时记录并跳过
                    val mContext = firstFieldOrNull { name = "mContext" }?.of(instance)
                        ?.get<Context>() ?: run {
                        YLog.error("DisableHeadphoneHighVolumeWarning mContext field not found")
                        return@after
                    }
                    val audioManager = mContext.getSystemService(classOf<AudioManager>())
                        ?: return@after
                    val disableMethod = audioManager.asResolver()
                        .firstMethodOrNull { name = "disableSafeMediaVolume" }
                    if (disableMethod == null) {
                        YLog.error("DisableHeadphoneHighVolumeWarning disableSafeMediaVolume not found")
                        return@after
                    }
                    disableMethod.invoke()
                }
            }
        }
    }
}