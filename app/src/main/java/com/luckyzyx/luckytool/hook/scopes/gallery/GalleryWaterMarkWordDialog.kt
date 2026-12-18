package com.luckyzyx.luckytool.hook.scopes.gallery

import android.text.Spanned
import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.kavaref.extension.classOf
import com.highcapable.yukihookapi.extension.kavaref.hook
import com.highcapable.yukihookapi.extension.kavaref.toClass
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.luckyzyx.luckytool.utils.DexkitUtils.checkDataList
import com.luckyzyx.luckytool.utils.getOSVersionCode
import org.luckypray.dexkit.DexKitBridge

/**
 * 移除图库自定义信息编辑对话框的水印字数限制，运行在 com.coloros.gallery 进程。
 * 系统版本码 30 及以上走空实现分支；低于 30 时拦截水印文本 filter 方法，
 * 直接把传入的原始文本原样返回，绕过宿主的长度截断。
 * @param dexKitBridge 宿主 APK 的 DexKit 桥，仅在 [onHook] 内有效
 */
class GalleryWaterMarkWordDialog(val dexKitBridge: DexKitBridge) : YukiBaseHooker() {

    /** 按系统版本码选择实现：30 及以上加载空 hooker，低于 30 加载水印字数限制 hooker。 */
    override fun onHook() {
        val osCode = getOSVersionCode
        if (osCode >= 30) loadHooker(WaterMarkWordDialog)
        else loadHooker(WaterMarkWordLimit(dexKitBridge))
    }

    /** 系统版本码 30 及以上的占位 hooker；该分支当前没有需要拦截的宿主行为，onHook 留空。 */
    object WaterMarkWordDialog : YukiBaseHooker() {
        /** 当前版本无需额外 hook，保持空实现。 */
        override fun onHook() {
            //Source CustomInfoEditDialogHelper
        }
    }

    /**
     * 低版本水印字数限制 hooker：定位 filter 方法并在执行前用第一个参数原样覆盖返回值。
     * @param dexKitBridge 宿主 APK 的 DexKit 桥，仅在 [onHook] 内有效
     */
    class WaterMarkWordLimit(val dexKitBridge: DexKitBridge) : YukiBaseHooker() {

        /** 按 filter 签名与空串/数字特征定位水印编辑类，拦截 filter 使输入内容不被截断。 */
        override fun onHook() {
            //Source CustomInfoEditDialogHelper -> picture_editor_text_watermark_character_limit_toast
            val filterData = dexKitBridge.findClass {
                matcher {
                    usingStrings("")
                }
            }.apply {
                checkDataList("RemoveGalleryWaterMarkWordLimit class")
            }.findMethod {
                matcher {
                    name("filter")
                    paramTypes(
                        classOf<CharSequence>(), classOf<Int>(), classOf<Int>(),
                        classOf<Spanned>(), classOf<Int>(), classOf<Int>()
                    )
                    returnType(classOf<CharSequence>())
                    usingNumbers(0, 1, 2)
                    usingStrings("")
                }
            }.checkDataList("RemoveGalleryWaterMarkWordLimit").singleOrNull() ?: return

            val targetClass = filterData.className
            targetClass.toClass().resolve().apply {
                firstMethod {
                    name = "filter"
                    parameters(
                        CharSequence::class, Int::class, Int::class,
                        Spanned::class, Int::class, Int::class
                    )
                    returnType = CharSequence::class
                }.hook {
                    before {
                        //原样返回输入文本，跳过宿主按字数上限做的截断；取不到参数时保留原实现
                        result = firstArg().get<CharSequence>() ?: return@before
                    }
                }
            }
        }
    }
}