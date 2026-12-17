package com.luckyzyx.luckytool.hook.scopes.screenshot

import android.graphics.Bitmap
import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.kavaref.extension.classOf
import com.highcapable.yukihookapi.extension.kavaref.hook
import com.highcapable.yukihookapi.extension.kavaref.hookAll
import com.highcapable.yukihookapi.extension.kavaref.toClass
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.luckyzyx.luckytool.utils.DexkitUtils.checkDataList
import org.luckypray.dexkit.DexKitBridge

/**
 * 让截图改以 PNG 格式保存。
 * @property dexKitBridge DexKit 检索桥，仅在 onHook 执行期间可用（由宿主在桥的 use 块内驱动本 hooker）。
 */
class EnablePNGSaveFormat(val dexKitBridge: DexKitBridge) : YukiBaseHooker() {

    /**
     * 定位图像格式枚举相关类，拦截返回 MIME 字符串或压缩格式枚举的方法，把 JPEG 结果改写为 PNG。
     */
    override fun onHook() {
        //Source ImageFileFormat -> JPEG / PNG
        dexKitBridge.findClass {
            matcher {
                fields {
                    addForType(classOf<String>())
                    addForType(classOf<Bitmap.CompressFormat>())
                }
                methods {
                    add { name("values") }
                    add { returnType(classOf<String>()) }
                    add { returnType(classOf<Bitmap.CompressFormat>()) }
                }
                usingStrings("image/jpeg", "image/png")
            }
        }.apply {
            checkDataList("EnablePNGSaveFormat")
            // 类搜索结果为空时放弃 hook
            val className = singleOrNull()?.name ?: return@apply
            className.toClass().resolve().apply {
                method { returnType = String::class }.hookAll {
                    after {
                        // 把 JPEG 的 MIME 与扩展名分别替换为 PNG 对应值，其他结果保持原样
                        result = when (result<String>()) {
                            "image/jpeg" -> "image/png"
                            ".jpg" -> ".png"
                            else -> return@after
                        }
                    }
                }
                firstMethod { returnType = classOf<Bitmap.CompressFormat>() }.hook {
                    after {
                        // 压缩格式枚举只把 JPEG 换成 PNG，其余格式不动
                        result = when (result<Bitmap.CompressFormat>()) {
                            Bitmap.CompressFormat.JPEG -> Bitmap.CompressFormat.PNG
                            else -> return@after
                        }
                    }
                }
            }
        }
    }
}