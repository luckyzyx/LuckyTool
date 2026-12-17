package com.luckyzyx.luckytool.hook.scopes.systemui

import android.app.ActivityManager.RunningTaskInfo
import android.content.Intent
import com.highcapable.kavaref.KavaRef.Companion.asResolver
import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.yukihookapi.extension.kavaref.hook
import com.highcapable.yukihookapi.extension.kavaref.toClass
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.highcapable.yukihookapi.hook.log.YLog
import com.luckyzyx.luckytool.utils.LogUtils
import com.luckyzyx.luckytool.utils.startMirageWindow

/**
 * 让浮窗贴边（挂起）的任务在前台继续运行。
 *
 * ColorOS 在浮窗贴边时把任务挂起：这里拦下 ZoomStateManager 的贴边请求，把任务信息交给
 * mirage 窗口启动，并随后拦住 FloatHandleController 的 onTaskMovedToFront，避免宿主再把它拉回。
 */
object RunFloatingWindowTasksInForeground : YukiBaseHooker() {

    /** 日志前缀：Mirage 挂起任务相关 */
    private const val TAG = "MirageHangUp"

    /** 拦截浮窗状态切换与前台任务移动通知，贴边时转交给 mirage 窗口接管。 */
    override fun onHook() {
        // flag 记录最近一次浮窗状态切换的类型，供后面的 onTaskMovedToFront 判断是否处于「贴边」
        var flag = -1
        // status 记录最近一次请求是否开启（贴边/取消贴边）
        var status: Boolean

        //Source ZoomStateManager
        "com.oplus.zoom.zoomstate.ZoomStateManager".toClass().resolve().apply {
            firstMethod {
                name = "requestChangeZoomTask"
                parameters(Int::class, Boolean::class)
            }.hook {
                before {
                    flag = firstArg().get<Int>() ?: 0
                    status = lastArg().get<Boolean>() ?: false

                    //浮窗全屏 flag 4
                    //浮窗贴边 flag 5
                    //浮窗退出 flag 6

                    if (flag == 5 && status) {
                        // 运行期回调里的字段查找全部走 *OrNull：缺少任一字段就放行宿主原实现
                        val taskInfoField = firstFieldOrNull { name = "mTaskInfo" } ?: run {
                            YLog.debug("$TAG mTaskInfo not found")
                            return@before
                        }
                        val mTaskInfo = taskInfoField.of(instance)
                            .get<RunningTaskInfo>() ?: return@before

                        val baseIntent = mTaskInfo.asResolver().firstFieldOrNull {
                            type = Intent::class; superclass()
                        }?.get<Intent>() ?: run {
                            YLog.debug("$TAG baseIntent not found")
                            return@before
                        }

                        val uid = mTaskInfo.asResolver().firstFieldOrNull {
                            name = "uid"; superclass()
                        }?.get<Int>() ?: run {
                            YLog.debug("$TAG uid not found")
                            return@before
                        }
                        // uid 有效时传给 mirage 窗口，供其按任务归属做权限判断
                        if (uid > 0) baseIntent.putExtra("TASKINFO_UID", uid)

                        val displayId = startMirageWindow(baseIntent)
                        LogUtils.d(TAG, "requestChangeZoomTask", "systemui hang up uid=$uid displayId=$displayId")
                        result = null
                    }
                }
            }
        }

        //Source FloatHandleController
        "com.oplus.zoom.ui.floathandle.FloatHandleController".toClass().resolve().apply {
            firstMethod { name = "onTaskMovedToFront" }.hook {
                before {
                    if (flag != 5) return@before
                    LogUtils.d(TAG, "onTaskMovedToFront", "systemui block onTaskMovedToFront")
                    result = null
                }
            }
        }
    }
}