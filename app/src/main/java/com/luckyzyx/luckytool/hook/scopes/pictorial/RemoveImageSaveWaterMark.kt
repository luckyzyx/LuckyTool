package com.luckyzyx.luckytool.hook.scopes.pictorial

import android.graphics.Bitmap
import android.os.Handler
import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.kavaref.condition.type.VagueType
import com.highcapable.kavaref.extension.classOf
import com.highcapable.yukihookapi.extension.kavaref.hook
import com.highcapable.yukihookapi.extension.kavaref.toClass
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.highcapable.yukihookapi.hook.log.YLog
import com.luckyzyx.luckytool.utils.DexkitUtils.checkDataList
import org.luckypray.dexkit.DexKitBridge
import java.io.File

/**
 * 相册图片保存时去除水印的 hooker。
 *
 * 宿主在保存图片时由 ImageSaveManager.getWaterMaskBitmap 合成水印位图，再把结果叠加到原图上。
 * 这里拦截该方法的返回：直接返回传入的原图 Bitmap（第 3 个参数），跳过水印叠加。
 * 方法签名有 4 参（旧）与 6 参（新，增加宽高两个参数）两种，优先匹配 6 参，找不到再退回 4 参。
 */
class RemoveImageSaveWaterMark(val dexKitBridge: DexKitBridge) : YukiBaseHooker() {

    /**
     * 定位 ImageSaveManager 类与 getWaterMaskBitmap 方法并挂接 after hook。
     * 两种签名都找不到时记录错误并跳过，不在 onHook 之外留下未捕获异常。
     */
    override fun onHook() {
        //Search ImageSaveManager
        //Search getWaterMaskBitmap -> standard_water_mask_template / high_quality_water_mask_template
        val managerClassName = dexKitBridge.findClass {
            matcher {
                fields {
                    addForType(classOf<File>())
                    addForType(classOf<Handler>())
                    addForType(classOf<Long>())
                    addForType(classOf<Boolean>())
                    addForType(classOf<String>())
                }
                methods {
                    add { returnType(classOf<Bitmap>()) }
                    add { paramCount(5); returnType(classOf<Bitmap>()) }
                    add { paramTypes("com.heytap.pictorial.core.bean.BasePictorialData") }
                }
                usingStrings("ImageSaveManager")
            }
        }.apply {
            checkDataList("ImageSaveManager")
        }.singleOrNull()?.name ?: return

        managerClassName.toClass().resolve().apply {
            // getWaterMaskBitmap: 40.10.19.1 起在 isInfoCard 之后补了宽高两个参数，签名从 4 参变 6 参；
            // 先用 6 参匹配新版本，没找到再退回 4 参兼容旧版本
            val getWaterMaskBitmap = firstMethodOrNull {
                parameters(
                    Boolean::class, VagueType, Bitmap::class, Boolean::class,
                    VagueType, VagueType
                )
                returnType = Bitmap::class
            } ?: firstMethodOrNull {
                parameters(Boolean::class, VagueType, Bitmap::class, Boolean::class)
                returnType = Bitmap::class
            } ?: run {
                YLog.error("RemoveImageSaveWaterMark: getWaterMaskBitmap method not found")
                return
            }
            getWaterMaskBitmap.hook {
                after {
                    //用原图替换返回值，跳过水印合成；取不到原图（参数缺失或类型不符）时保留原返回值
                    val original = runCatching { arg(2).get<Bitmap>() }
                        .onFailure { YLog.error("RemoveImageSaveWaterMark: read original bitmap failed", it) }
                        .getOrNull()
                    if (original != null) result = original
                }
            }
        }
    }
}