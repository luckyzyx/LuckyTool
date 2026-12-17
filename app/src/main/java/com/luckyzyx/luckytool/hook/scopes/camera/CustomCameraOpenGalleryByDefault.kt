package com.luckyzyx.luckytool.hook.scopes.camera

import android.net.Uri
import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.kavaref.extension.classOf
import com.highcapable.yukihookapi.extension.kavaref.hook
import com.highcapable.yukihookapi.extension.kavaref.toClass
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.luckyzyx.luckytool.utils.DexkitUtils.checkDataList
import com.luckyzyx.luckytool.utils.ModulePrefs
import org.luckypray.dexkit.DexKitBridge

/**
 * 让相机默认打开用户指定的相册。
 *
 * 读取模块设置中的相册包名，通过 DexKit 定位 GalleryUtil 中解析默认相册包名的方法，
 * 在执行前直接返回设置值，使相机快捷入口跳转到所选相册。
 *
 * @property dexKitBridge 仅在 [onHook] 执行期间有效的 DexKit 桥，用于定位 GalleryUtil
 */
class CustomCameraOpenGalleryByDefault(val dexKitBridge: DexKitBridge) : YukiBaseHooker() {

    /** 读取相册设置并拦截 GalleryUtil 的默认相册包名返回方法 */
    override fun onHook() {
        //模块设置中选定的相册包名；未设置时保持宿主默认行为，不安装 hook
        val gallery = preferences(ModulePrefs).getString("custom_camera_open_gallery_by_default", "")
        if (gallery.isBlank()) return

        //Source GalleryUtil
        dexKitBridge.findClass {
            matcher {
                addFieldForType(classOf<Uri>())
                addFieldForType(classOf<Boolean>())
                addMethod { paramCount(0);returnType(classOf<String>()) }
                usingStrings("content://com.color.provider.removableapp", "removableapp")
            }
        }.apply {
            checkDataList("CustomCameraOpenGalleryByDefault Clazz")
            findMethod {
                matcher {
                    paramCount(0)
                    returnType(classOf<String>())
                    usingStrings("com.oplus.gallery.base")
                }
            }.apply {
                checkDataList("CustomCameraOpenGalleryByDefault Method")
                //方法名会被混淆，用定位到的真实类名与方法名重新解析
                singleOrNull()?.let { data ->
                    data.className.toClass().resolve().apply {
                        firstMethod {
                            name = data.methodName
                            emptyParameters()
                            returnType = String::class
                        }.hook {
                            before {
                                //返回值即宿主最终使用的相册包名，非空设置已在外层保证
                                if (gallery.isNotBlank()) result = gallery
                            }
                        }
                    }
                }
            }
        }
    }
}