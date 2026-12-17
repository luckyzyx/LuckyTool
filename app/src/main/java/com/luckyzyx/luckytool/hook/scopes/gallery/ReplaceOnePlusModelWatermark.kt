package com.luckyzyx.luckytool.hook.scopes.gallery

import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.kavaref.extension.classOf
import com.highcapable.yukihookapi.extension.kavaref.hookAll
import com.highcapable.yukihookapi.extension.kavaref.intercept
import com.highcapable.yukihookapi.extension.kavaref.toClass
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.luckyzyx.luckytool.utils.DexkitUtils.checkDataList
import com.luckyzyx.luckytool.utils.ModulePrefs
import org.luckypray.dexkit.DexKitBridge

/**
 * 替换图库/相机水印中的 OnePlus 机型名，运行在 com.coloros.gallery 进程。
 * 拦截 WatermarkContent 的 getMake 返回空串，并拦截 MarketNameInfo 的无参字符串读取方法，
 * 在用户配置了非空且非 None 的自定义机型水印时返回设置值。
 * @param dexKitBridge 宿主 APK 的 DexKit 桥，仅在 [onHook] 内有效
 */
class ReplaceOnePlusModelWatermark(val dexKitBridge: DexKitBridge) : YukiBaseHooker() {

    /** 读取自定义机型水印偏好并依次拦截 WatermarkContent 与 MarketNameInfo 的机型名读取。 */
    override fun onHook() {
        val waterMark = preferences(ModulePrefs).getString("custom_model_watermark", "None")

        //Source WatermarkContent
        "com.oplus.tbluniformeditor.plugins.watermark.data.WatermarkContent".toClass().resolve()
            .apply {
                firstMethod { name = "getMake" }.intercept { "" }
            }

        //Source MarketNameInfo -> com.oplus.camera -> ro.vendor.oplus.market.name / ro.vendor.oplus.market.enname
        dexKitBridge.findClass {
            matcher {
            addFieldForType(classOf<String>())
                addMethod { paramCount(0);returnType(classOf<String>()) }
                usingStrings(
                    "MarketNameInfo",
                    "ro.vendor.oplus.market.name",
                    "ro.vendor.oplus.market.enname"
                )
            }
        }.checkDataList("ReplaceOnePlusModelWatermark MarketNameInfo").singleOrNull()?.let { classData ->
            classData.name.toClass().resolve().apply {
                method {
                    emptyParameters()
                    returnType = String::class
                }.hookAll {
                    before {
                        //未配置或配置为 None 时保留宿主读取到的机型名
                        if (waterMark.isBlank() || waterMark == "None") return@before
                        result = waterMark
                    }
                }
            }
        }
    }
}