package com.luckyzyx.luckytool.hook.scopes.pictorial

import android.widget.LinearLayout
import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.yukihookapi.extension.kavaref.hookAll
import com.highcapable.yukihookapi.extension.kavaref.toClass
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker

/**
 * 移除相册视频保存时的水印。
 * 在宿主相册进程内拦截视频水印视图的构造，清空其子视图，使保存的视频不带水印。
 */
object RemoveVideoSaveWaterMark : YukiBaseHooker() {

    /**
     * 定位水印视图类并拦截全部构造方法；构造完成后清空容器内容。
     */
    override fun onHook() {
        //Source VideoWaterMarkView -> view_video_water_mark
        "com.heytap.pictorial.data.VideoWaterMarkView".toClass().resolve().apply {
            constructor {}.hookAll {
                after {
                    // 仅当实例确为线性布局时才清空子视图，类型不符时跳过，避免强制转换崩溃
                    (instance as? LinearLayout)?.removeAllViews()
                }
            }
        }
    }
}