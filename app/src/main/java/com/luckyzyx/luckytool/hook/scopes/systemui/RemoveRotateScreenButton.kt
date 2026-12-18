package com.luckyzyx.luckytool.hook.scopes.systemui

import android.content.Context
import android.view.View
import androidx.core.view.isVisible
import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.kavaref.extension.VariousClass
import com.highcapable.kavaref.extension.classOf
import com.highcapable.yukihookapi.extension.kavaref.hook
import com.highcapable.yukihookapi.extension.kavaref.toClass
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.highcapable.yukihookapi.hook.log.YLog

/**
 * 移除悬浮旋转屏幕按钮。
 * 运行在 systemui 进程：定位 FloatingRotationButton，在视图控件挂载完成后隐藏 mKeyButtonView：
 * C13~C17 在 updateDimensionResources 之后隐藏；A11/A12 没有该方法，改为在接收 Context 的构造器之后隐藏。
 * C17 的 FloatingRotationButton 不含构造器（逻辑内联在 NavigationBarView），
 * 因此构造器与字段查找全部使用 OrNull 容错，缺失时只记日志跳过。
 */
object RemoveRotateScreenButton : YukiBaseHooker() {
    /** 根据宿主版本选择方法入口或构造器入口，挂载完成后隐藏 mKeyButtonView。 */
    override fun onHook() {
        //Source FloatingRotationButton
        VariousClass(
            "com.android.systemui.statusbar.phone.FloatingRotationButton", //A11
            "com.android.systemui.navigationbar.gestural.FloatingRotationButton", //A12
            "com.android.systemui.shared.rotation.FloatingRotationButton" //C13 C14 C15 C16 C17
        ).toClass().resolve().apply {
            // C13~C17 都有 updateDimensionResources，且调用点在 mKeyButtonView 赋值之后，在这里隐藏即可；
            // A11/A12 没有该方法，只能退回构造器（这两个版本的 mKeyButtonView 在构造器内部就已赋值）。
            // 先查一次并复用查询结果，避免重复抛错式查找。
            val updateDimensionResources = firstMethodOrNull {
                name = "updateDimensionResources"
                emptyParameters()
            }
            if (updateDimensionResources != null) {
                updateDimensionResources.hook {
                    after {
                        // 视图字段缺失时只记日志，避免回调里抛异常影响宿主
                        val button = firstFieldOrNull { name = "mKeyButtonView" }?.of(instance)?.get<View>()
                        if (button == null) {
                            YLog.error("RemoveRotateScreenButton: mKeyButtonView not found")
                        } else button.isVisible = false
                    }
                }
            } else {
                // C17 的 FloatingRotationButton 连构造器都没有，匹配不到时只记日志跳过
                firstConstructorOrNull {
                    parameters { it.isNotEmpty() && it[0] == classOf<Context>() }
                }?.hook {
                    after {
                        val button = firstFieldOrNull { name = "mKeyButtonView" }?.of(instance)?.get<View>()
                        if (button == null) {
                            YLog.error("RemoveRotateScreenButton: mKeyButtonView not found")
                        } else button.isVisible = false
                    }
                } ?: YLog.error("RemoveRotateScreenButton: constructor not found, skip")
            }
        }
    }
}