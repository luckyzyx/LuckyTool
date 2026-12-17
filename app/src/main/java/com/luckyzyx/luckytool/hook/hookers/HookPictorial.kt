package com.luckyzyx.luckytool.hook.hookers

import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.luckyzyx.luckytool.hook.scopes.pictorial.RemoveImageSaveWaterMark
import com.luckyzyx.luckytool.hook.scopes.pictorial.RemoveVideoSaveWaterMark
import com.luckyzyx.luckytool.utils.DexkitUtils
import com.luckyzyx.luckytool.utils.ModulePrefs

/**
 * 图集（com.heytap.pictorial）进程的 Hook 装载入口。
 *
 * 按开关移除图片、视频保存水印；图片水印子 hooker 依赖 DexKit 定位宿主类，放在桥回调内加载，
 * 视频水印子 hooker 不需要 DexKit，直接在回调外装载。
 */
object HookPictorial : YukiBaseHooker() {

    /** 在 DexKit 桥回调内按开关装载图片水印移除 hooker，随后按开关装载视频水印移除 hooker。 */
    override fun onHook() {
        DexkitUtils.create(appInfo.sourceDir) { dexKitBridge ->
            //移除图片保存水印
            if (preferences(ModulePrefs).getBoolean("remove_image_save_watermark", false)) {
                loadHooker(RemoveImageSaveWaterMark(dexKitBridge))
            }
        }
        //移除视频保存水印
        // 不依赖 DexKit，放在桥回调外加载
        if (preferences(ModulePrefs).getBoolean("remove_video_save_watermark", false)) {
            loadHooker(RemoveVideoSaveWaterMark)
        }
    }
}