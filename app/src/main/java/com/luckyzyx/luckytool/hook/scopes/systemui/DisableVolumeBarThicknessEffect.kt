package com.luckyzyx.luckytool.hook.scopes.systemui

import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.yukihookapi.extension.kavaref.intercept
import com.highcapable.yukihookapi.extension.kavaref.toClass
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker

object DisableVolumeBarThicknessEffect : YukiBaseHooker() {
    override fun onHook() {
        //Source OplusVolumeDialogImpl C14+
        //音量键触发的加粗/复原入口，横屏多行时内部因拿不到单一行而整条跳过，所以下面还要堵音量条自己的粗细来源
        "com.oplus.systemui.volume.OplusVolumeDialogImpl".toClass().resolve().apply {
            firstMethod { name = "startThickAnim" }.intercept { null }
        }

        //Source COUIVerticalSeekBar
        //startEnlargeAnim 起 width/radius/padding 的属性动画，横竖屏的粗细变化最终都由它驱动，直接不执行
        "com.coui.appcompat.seekbar.COUIVerticalSeekBar".toClass().resolve().apply {
            firstMethod { name = "startEnlargeAnim" }.intercept { null }
        }
    }
}