package com.luckyzyx.luckytool.hook.utils

import android.os.IBinder
import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.kavaref.extension.toClass

/**
 * SurfaceControl 静态方法反射工具：按宿主版本选择 displayId 或 displayToken 重载读取
 * DynamicDisplayInfo，并获取物理屏/内置屏的 displayToken。
 * @param classLoader 宿主类加载器，用于解析 android.view.SurfaceControl
 */
class SurfaceControlUtils(val classLoader: ClassLoader?) {

    /** 宿主 SurfaceControl 类句柄 */
    val clazz = "android.view.SurfaceControl".toClass(classLoader)

    /**
     * 判断当前宿主是否支持 token 版 getDynamicDisplayInfo(IBinder)。
     * 支持时说明宿主已切换到 token 查询路径，旧的 displayId 重载可能不存在。
     */
    fun isDisplayToken(): Boolean {
        return clazz.resolve().firstMethodOrNull {
            name = "getDynamicDisplayInfo"
            parameters(IBinder::class)
        } != null
    }

    /** 旧版 API：按 displayId 获取 DynamicDisplayInfo；方法缺失时抛出异常暴露问题。 */
    fun getDynamicDisplayInfo(displayId: Long?): Any? {
        return clazz.resolve().firstMethod {
            name = "getDynamicDisplayInfo"
            parameters(Long::class)
        }.invoke(displayId)
    }

    /** 新版 API：按 displayToken 获取 DynamicDisplayInfo；方法缺失时抛出异常暴露问题。 */
    fun getDynamicDisplayInfo(displayToken: IBinder?): Any? {
        return clazz.resolve().firstMethod {
            name = "getDynamicDisplayInfo"
            parameters(IBinder::class)
        }.invoke(displayToken)
    }

    /** 按物理屏 id 获取 displayToken，宿主无对应屏幕时返回 null。 */
    fun getPhysicalDisplayToken(physicalDisplayId: Long?): IBinder? {
        return clazz.resolve().firstMethod {
            name = "getPhysicalDisplayToken"
            parameters(Long::class)
        }.invoke<IBinder>(physicalDisplayId)
    }

    /** 获取内置默认屏幕的 displayToken。 */
    fun getInternalDisplayToken(): IBinder? {
        return clazz.resolve().firstMethod {
            name = "getInternalDisplayToken"
            emptyParameters()
        }.invoke<IBinder>()
    }
}