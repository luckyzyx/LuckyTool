package com.luckyzyx.luckytool.hook.scopes.launcher

import android.view.ViewGroup
import androidx.core.view.children
import com.highcapable.kavaref.KavaRef.Companion.asResolver
import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.kavaref.extension.isNotSubclassOf
import com.highcapable.yukihookapi.extension.kavaref.hook
import com.highcapable.yukihookapi.extension.kavaref.toClass
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.highcapable.yukihookapi.hook.log.YLog

/**
 * 启用自动关闭文件夹：拦截桌面 `AbstractFloatingView.closeOpenViews`，当调用方要求关闭文件夹类型时，
 * 遍历拖拽层里的所有悬浮视图，把类型为文件夹的视图按原动画参数关闭，避免文件夹保持展开。
 * 运行在桌面宿主进程。
 */
object EnableAutoCloseFolder : YukiBaseHooker() {
    /** 宿主没有声明文件夹类型位时的取值，与 Folder.isOfType 的判据（type and 1）一致 */
    private const val FOLDER_TYPE = 1

    /**
     * 定位 `AbstractFloatingView.closeOpenViews` 并挂 before 拦截；回调内实例查找一律用 `*OrNull`，
     * 缺失时跳过该视图或整体放行宿主原实现，异常只记日志。
     */
    override fun onHook() {
        //Source AbstractFloatingView
        val floatingViewClass = "com.android.launcher3.AbstractFloatingView".toClass()
        floatingViewClass.resolve().apply {
            firstMethod {
                name = "closeOpenViews"
                parameterCount = 4
            }.hook {
                before {
                    runCatching {
                        val activityContext = firstArg().get() ?: return@before
                        val animate = arg(1).get<Boolean>() ?: false
                        val type = arg(2).get<Int>() ?: 0

                        // 调用方没要求关文件夹时不做处理
                        if ((type and FOLDER_TYPE) == 0) return@before

                        val dragLayer = activityContext.asResolver().firstMethodOrNull {
                            name = "getDragLayer"; superclass()
                        }?.invoke<ViewGroup>() ?: run {
                            YLog.debug("EnableAutoCloseFolder -> 未找到 getDragLayer，跳过")
                            return@before
                        }
                        dragLayer.children.forEachIndexed { _, view ->
                            if (view::class isNotSubclassOf floatingViewClass) return@forEachIndexed
                            // 只关文件夹类型的悬浮视图；类型判定缺失时按非文件夹处理
                            val isOfType = view.asResolver().firstMethodOrNull {
                                name = "isOfType"; superclass()
                            }?.invoke<Boolean>(FOLDER_TYPE) ?: false
                            if (isOfType) {
                                val close = view.asResolver().firstMethodOrNull {
                                    name = "close"; parameterCount = 1; superclass()
                                }
                                if (close != null) {
                                    close.invoke(animate)
                                } else {
                                    YLog.debug("EnableAutoCloseFolder -> 未找到文件夹 close 方法，跳过")
                                }
                            }
                        }
                    }.onFailure { YLog.debug("EnableAutoCloseFolder -> 自动关闭文件夹失败", it) }
                }
            }
        }
    }
}