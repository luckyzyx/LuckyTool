package com.luckyzyx.luckytool.hook.scopes.systemui

import android.view.MotionEvent
import android.view.ViewGroup
import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.yukihookapi.extension.kavaref.hook
import com.highcapable.yukihookapi.extension.kavaref.toClass
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.highcapable.yukihookapi.hook.log.YLog
import com.luckyzyx.luckytool.utils.closeScreen
import kotlin.math.abs

/**
 * 锁屏双击灭屏：在状态栏视图完成 inflate 时替换其触摸监听，
 * 250ms 内、相距 100px 以内的两次 ACTION_DOWN 视为双击并执行 closeScreen 熄屏。
 */
object DoubleClickLockScreen : YukiBaseHooker() {
    /** hook PhoneStatusBarView.onFinishInflate，安装双击检测的触摸监听 */
    override fun onHook() {
        //上一次 ACTION_DOWN 的时间与坐标，用于判定双击时间窗与位移阈值
        var curTouchTime = 0L
        var curTouchX = 0F
        var curTouchY = 0F

        //Source PhoneStatusBarView
        "com.android.systemui.statusbar.phone.PhoneStatusBarView".toClass().resolve().apply {
            firstMethod { name = "onFinishInflate" }.hook {
                before {
                    val statusbar = instance<ViewGroup>()
                    statusbar.setOnTouchListener { v, event ->
                        //只处理按下事件，移动/抬起交还宿主
                        if (event.action != MotionEvent.ACTION_DOWN) return@setOnTouchListener false
                        val lastTouchTime = curTouchTime
                        val lastTouchX = curTouchX
                        val lastTouchY = curTouchY
                        curTouchTime = System.currentTimeMillis()
                        curTouchX = event.x
                        curTouchY = event.y
                        if (curTouchTime - lastTouchTime < 250L && abs(curTouchX - lastTouchX) < 100f && abs(
                                curTouchY - lastTouchY
                            ) < 100f
                        ) {
                            //触摸监听运行在宿主输入分发路径，异常不能逃逸回宿主，失败只记日志
                            runCatching { closeScreen(v.context) }
                                .onFailure { YLog.error("DoubleClickLockScreen closeScreen failed", it) }
                            curTouchTime = 0L
                            curTouchX = 0F
                            curTouchY = 0F
                        }
                        v.performClick()
                        false
                    }
                }
            }
        }
    }
}