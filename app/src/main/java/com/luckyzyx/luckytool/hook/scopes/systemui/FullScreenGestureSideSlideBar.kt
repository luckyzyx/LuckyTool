package com.luckyzyx.luckytool.hook.scopes.systemui

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.Paint
import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.kavaref.extension.VariousClass
import com.highcapable.yukihookapi.extension.kavaref.hook
import com.highcapable.yukihookapi.extension.kavaref.intercept
import com.highcapable.yukihookapi.extension.kavaref.toClass
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.highcapable.yukihookapi.hook.log.YLog
import com.luckyzyx.luckytool.utils.ModulePrefs

/**
 * 全面屏手势侧边返回条定制，运行在 SystemUI 进程。
 * 按模块开关隐藏侧滑条（拦截 onDraw 直接返回 null）、把背景笔刷设为透明、
 * 在设置返回图标后用自定义左右位图替换宿主传入的 Bitmap；
 * 相关字段缺失时保持宿主原绘制与图标。
 */
object FullScreenGestureSideSlideBar : YukiBaseHooker() {

    /** 读取侧滑条相关开关，并按版本定位 SideGestureNavView 安装绘制与图标 hook。 */
    override fun onHook() {
        //Source SideGestureViewManager
        //Source SideGestureNavView navbar_gesture_background
        // 各开关在 onHook 时读取一次，运行期回调只读这些值
        val removeView = preferences(ModulePrefs).getBoolean("remove_side_slider", false)
        val removeBackground =
            preferences(ModulePrefs).getBoolean("remove_side_slider_black_background", false)
        val isReplace = preferences(ModulePrefs).getBoolean("replace_side_slider_icon_switch", false)
        val leftPath = preferences(ModulePrefs).getString("replace_side_slider_icon_on_left", "")
        val rightPath = preferences(ModulePrefs).getString("replace_side_slider_icon_on_right", "")
        VariousClass(
            "com.oplusos.systemui.navbar.gesture.sidegesture.SideGestureNavView", //A11
            "com.oplusos.systemui.navigationbar.gesture.sidegesture.SideGestureNavView",
            "com.oplus.systemui.navigationbar.gesture.sidegesture.SideGestureNavView", //C14 C15
            "com.oplus.systemui.navigationbar.gesture.sidegesture.view.SideGestureNavView" //C16
        ).toClass().resolve().apply {
            // 拦截绘制入口：要求隐藏时不调用原实现，view 不再画出侧滑条
            firstMethod { name = "onDraw";parameterCount = 1 }.intercept { if (removeView) null else proceed() }
            (firstMethodOrNull { name = "initPaint" } ?: firstConstructor()).hook {
                after {
                    if (!removeBackground) return@after
                    // 背景笔刷名随版本带不同后缀，按名称包含 bezierPaint 定位并设为透明
                    val paint = firstFieldOrNull {
                        name { it.contains("bezierPaint", true) }
                        type = Paint::class
                    }?.of(instance)?.get<Paint>() ?: run {
                        YLog.debug("FullScreenGestureSideSlideBar -> 未找到 bezierPaint，跳过去背景")
                        return@after
                    }
                    paint.color = Color.TRANSPARENT
                }
            }
            firstMethod { name = "setBackIcon";parameters(Bitmap::class) }.hook {
                before {
                    if (!isReplace) return@before
                    // position 字段标识当前是左侧(0)还是右侧(1)侧滑条
                    val type = firstFieldOrNull {
                        name { it.contains("position", true) }
                    }?.of(instance)?.get<Int>() ?: run {
                        YLog.debug("FullScreenGestureSideSlideBar -> 未找到 position，保持原图标")
                        return@before
                    }
                    val bitmap = when (type) {
                        0 -> BitmapFactory.decodeFile(leftPath)
                        1 -> BitmapFactory.decodeFile(rightPath)
                        else -> return@before
                    }
                    // 只在自定义图标成功解码时替换参数，解码失败沿用宿主原图标
                    bitmap?.let { firstArg().set(it) }
                }
            }
        }
    }
}