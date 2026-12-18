package com.luckyzyx.luckytool.hook.hookers

import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.luckyzyx.luckytool.hook.globals.HookGlobalSystemProperties
import com.luckyzyx.luckytool.hook.scopes.camera.HookCameraConfig
import com.luckyzyx.luckytool.hook.scopes.gallery.GalleryWaterMarkWordDialog
import com.luckyzyx.luckytool.hook.scopes.gallery.HookFunctionManager
import com.luckyzyx.luckytool.hook.scopes.gallery.HookSystemStorage
import com.luckyzyx.luckytool.hook.scopes.gallery.RemoveAIGCEliminationLimit
import com.luckyzyx.luckytool.hook.scopes.gallery.ReplaceOnePlusModelWatermark
import com.luckyzyx.luckytool.utils.A13
import com.luckyzyx.luckytool.utils.A15
import com.luckyzyx.luckytool.utils.DexkitUtils
import com.luckyzyx.luckytool.utils.ModulePrefs
import com.luckyzyx.luckytool.utils.SDK
import com.luckyzyx.luckytool.utils.getOSVersionCode

/**
 * 相册进程的装载入口。
 * 先按 oplus OS 版本做整体门槛，再加载系统属性与相机配置覆盖；存储、功能管理、水印与 AIGC 消除限制等
 * 需要按混淆结果定位的子 hooker 统一在 DexKit 桥内按偏好开关与版本条件加载。
 */
object HookGallery : YukiBaseHooker() {
    /** 读取版本并按开关装配相册相关 hooker；osCode 低于 27 时整体跳过 */
    override fun onHook() {
        val osCode = getOSVersionCode

        //版本门槛：osCode 低于 27 时这些功能均不加载
        if (osCode < 27) return

        //飞牛云 NAS 选项：本进程要读的 ro.oplus.feiniunas.support 由这里覆盖
        loadHooker(HookGlobalSystemProperties)

        //HookCameraConfig
        if (SDK >= A13) loadHooker(HookCameraConfig)

        DexkitUtils.create(appInfo.sourceDir) { dexKitBridge ->
            //HookOtherSystemStorage
            loadHooker(HookSystemStorage(dexKitBridge))
            //HookFunctionManager
            if (osCode < 34) loadHooker(HookFunctionManager(dexKitBridge))

            //替换OnePlus机型水印
            if (preferences(ModulePrefs).getBoolean("replace_oneplus_model_watermark", false)) {
                if (osCode >= 34) loadHooker(ReplaceOnePlusModelWatermark(dexKitBridge))
            }
            //移除自定义水印字数限制
            if (preferences(ModulePrefs).getBoolean("remove_gallery_watermark_word_limit", false)) {
                if (osCode < 30) loadHooker(GalleryWaterMarkWordDialog(dexKitBridge))
            }
            //移除AIGC消除限制
            if (preferences(ModulePrefs).getBoolean("remove_aigc_elimination_limit", false)) {
                if (SDK < A15) loadHooker(RemoveAIGCEliminationLimit(dexKitBridge))
            }
        }
    }
}