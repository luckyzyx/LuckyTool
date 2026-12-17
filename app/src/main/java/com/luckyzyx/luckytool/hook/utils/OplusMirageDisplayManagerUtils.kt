package com.luckyzyx.luckytool.hook.utils

import com.highcapable.kavaref.KavaRef.Companion.asResolver
import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.kavaref.extension.toClass

/**
 * OplusMirageDisplayManagerService 的反射工具：获取后台串流显示管理服务实例，
 * 通知投屏成功以及释放后台串流创建的虚拟屏。
 * @param classLoader 宿主类加载器，用于解析显示管理服务类
 */
class OplusMirageDisplayManagerUtils(val classLoader: ClassLoader?) {

    /** 宿主 OplusMirageDisplayManagerService 类句柄 */
    val service = "com.android.server.display.OplusMirageDisplayManagerService".toClass(classLoader)

    /** 调用静态 getInstance() 获取后台串流显示管理服务实例；缺失时抛出异常暴露问题。 */
    fun getInstance(): Any? {
        return service.resolve().firstMethod {
            name = "getInstance";emptyParameters()
        }.invoke()
    }

    /** 在服务实例上通知对应 displayId 的投屏已成功，触发宿主开始串流流程。 */
    fun notifyCastSuccess(instance: Any, displayId: Int) {
        instance.asResolver().firstMethod { name = "notifyCastSuccess";parameters(Int::class) }
            .invoke(displayId)
    }

    /** 释放后台串流创建的虚拟屏；宿主没有该方法时静默跳过，避免恢复流程崩溃。 */
    fun releaseVirtualDisplay(instance: Any, displayId: Int) {
        instance.asResolver().firstMethodOrNull {
            name = "releaseVirtualDisplayDevice";parameterCount = 1
        }?.invoke<Any?>(displayId)
    }
}