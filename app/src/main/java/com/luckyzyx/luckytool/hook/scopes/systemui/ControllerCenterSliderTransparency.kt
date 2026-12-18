package com.luckyzyx.luckytool.hook.scopes.systemui

import android.content.res.ColorStateList
import android.graphics.Color
import android.view.View
import android.widget.CheckBox
import com.highcapable.kavaref.KavaRef.Companion.asResolver
import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.kavaref.extension.VariousClass
import com.highcapable.yukihookapi.extension.kavaref.hook
import com.highcapable.yukihookapi.extension.kavaref.toClassOrNull
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.highcapable.yukihookapi.hook.log.YLog
import com.luckyzyx.luckytool.utils.A15
import com.luckyzyx.luckytool.utils.ModulePrefs
import com.luckyzyx.luckytool.utils.SDK
import com.luckyzyx.luckytool.utils.formatColorAlpha

/**
 * 控制中心滑动条与开关透明度：按设置值重着色 OplusToggleSliderView 的进度条、隐藏滑块颜色，
 * 并设置开关背景 alpha；另处理 C14.0.1/C15 的 OplusQsToggleSliderLayout 生成的滑块视图。
 */
object ControllerCenterSliderTransparency : YukiBaseHooker() {
    /** 读取透明度设置，安装滑块进度条与开关背景两组 hook 点 */
    override fun onHook() {
        val customAlpha = preferences(ModulePrefs).getInt("custom_control_center_silder_transparency", -1)

        //Source OplusToggleSliderView C14.0
        VariousClass(
            "com.oplusos.systemui.qs.widget.OplusToggleSliderView", //C13
            "com.oplus.systemui.qs.widget.OplusToggleSliderView", //C14.0
        ).toClassOrNull()?.resolve()?.apply {
            firstMethod { name = "setupSliderProgressDrawable" }.hook {
                after {
                    if (customAlpha < 0) return@after
                    val value = customAlpha / 10F
                    //运行期按实例取字段与方法，任一缺失都记日志并跳过本次着色，不影响宿主原绘制
                    val mSlider = firstFieldOrNull { name = "mSlider" }?.of(instance)
                        ?.get<Any>() ?: run {
                        YLog.error("ControllerCenterSliderTransparency mSlider field not found")
                        return@after
                    }
                    val baseProgressColor = mSlider.asResolver().firstFieldOrNull {
                        name = "mProgressColor"; superclass()
                    }?.get<Int>() ?: run {
                        YLog.error("ControllerCenterSliderTransparency mProgressColor field not found")
                        return@after
                    }
                    val setProgressColor = mSlider.asResolver().firstMethodOrNull {
                        name = "setProgressColor"
                        parameters(ColorStateList::class)
                        superclass()
                    }
                    if (setProgressColor == null) {
                        YLog.error("ControllerCenterSliderTransparency setProgressColor method not found")
                        return@after
                    }
                    setProgressColor.invoke(
                        ColorStateList.valueOf(
                            formatColorAlpha(baseProgressColor, value)
                        )
                    )
                    val setThumbColor = mSlider.asResolver().firstMethodOrNull {
                        name = "setThumbColor"
                        parameters(ColorStateList::class)
                        superclass()
                    }
                    if (setThumbColor == null) {
                        YLog.error("ControllerCenterSliderTransparency setThumbColor method not found")
                        return@after
                    }
                    setThumbColor.invoke(ColorStateList.valueOf(Color.TRANSPARENT))
                }
            }
            firstMethod { name = "updateToggleBackground" }.hook {
                after {
                    if (customAlpha < 0) return@after
                    val value = 255 / 10 * customAlpha
                    val mToggle = firstFieldOrNull { name = "mToggle" }?.of(instance)
                        ?.get<CheckBox>() ?: run {
                        YLog.error("ControllerCenterSliderTransparency mToggle field not found")
                        return@after
                    }
                    //背景可能尚未创建，取不到时保持原状
                    val background = mToggle.background ?: return@after
                    background.alpha = value
                }
            }
        }

        //Source OplusQsToggleSliderLayout C14.0.1 C15.0
        "com.oplus.systemui.qs.widget.OplusQsToggleSliderLayout".toClassOrNull()?.resolve()?.apply {
            firstMethod {
                name = "generateSliderView"
                if (SDK >= A15) superclass()
            }.hook {
                after {
                    if (customAlpha < 0) return@after
                    val value = customAlpha / 10.0F
                    val seekBar = result<View>() ?: return@after
                    val baseColor = seekBar.asResolver().firstFieldOrNull { name = "mProgressColor" }
                        ?.get<Int>() ?: run {
                        YLog.error("ControllerCenterSliderTransparency mProgressColor field not found")
                        return@after
                    }
                    val setProgressColor = seekBar.asResolver().firstMethodOrNull {
                        name = "setProgressColor"
                        parameters(ColorStateList::class)
                    }
                    if (setProgressColor == null) {
                        YLog.error("ControllerCenterSliderTransparency setProgressColor method not found")
                        return@after
                    }
                    setProgressColor.invoke(
                        ColorStateList.valueOf(
                            formatColorAlpha(baseColor, value)
                        )
                    )
                }
            }
        }
    }
}