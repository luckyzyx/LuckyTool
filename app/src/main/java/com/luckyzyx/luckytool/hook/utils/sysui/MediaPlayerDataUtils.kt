package com.luckyzyx.luckytool.hook.utils.sysui

import com.highcapable.kavaref.KavaRef.Companion.asResolver
import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.kavaref.extension.VariousClass

/**
 * 媒体播放状态数据 `MediaPlayerData` 的反射读取工具。
 *
 * 按版本解析不同宿主中的内部类，读取单例后沿“当前活跃媒体键 → 媒体数据键 → 数据对象”链路取值；
 * 任一步缺失都返回 null，避免调用方拿到半成品数据。
 * @property classLoader SystemUI 进程的类加载器，用于按版本解析 MediaPlayerData
 */
class MediaPlayerDataUtils(val classLoader: ClassLoader?) {
    /** 各版本宿主中 MediaPlayerData 的完整类名（含内部类 `$` 分隔）。 */
    val clazz = VariousClass(
        "com.oplus.systemui.qs.media.OplusQsMediaCarouselController\$MediaPlayerData",  //C13.0 C13.1
        "com.oplusos.systemui.media.OplusMediaControllerImpl\$MediaPlayerData",  //C13.2
        "com.oplus.systemui.media.OplusMediaControllerImpl\$MediaPlayerData",  //C14
        "com.oplus.systemui.media.OplusMediaDataFilterExImpl\$MediaPlayerData"  //C17
    ).load(classLoader)

    /** 获取当前活跃媒体的数据对象；单例或任一中间键缺失时返回 null。 */
    fun getMediaDataStatus(): Any? {
        val mediaPlayerData = clazz.resolve().firstField { name = "INSTANCE" }.get() ?: return null
        // 优先取新版本的排序键方法，缺失时回退到旧版 firstActiveMedia
        val firstActiveMediaKey = mediaPlayerData.asResolver().let {
            (it.firstMethodOrNull { name = "getFirstActiveMediaSortKey" }
                ?: it.firstMethod { name = "firstActiveMedia" }).invoke()
        } ?: return null
        // 先按活跃媒体键查出媒体数据键，再在键对象上取实际数据
        val mediaDataKey = mediaPlayerData.asResolver().firstMethod { name = "getMediaDataKey" }
            .invoke(firstActiveMediaKey) ?: return null
        return firstActiveMediaKey.asResolver().firstMethod { name = "getData" }.invoke()
    }
}