package com.luckyzyx.luckytool.hook.utils

import android.content.Context
import android.hardware.display.DisplayManager
import android.view.Display
import android.view.DisplayInfo
import com.highcapable.kavaref.KavaRef.Companion.asResolver
import com.highcapable.kavaref.extension.classOf
import com.highcapable.kavaref.extension.toClass

/**
 * DisplayManager 相关的反射辅助工具：读取 Display 的 DisplayInfo，并按宿主版本选择
 * SurfaceControl 的 displayId 或 displayToken 重载获取 DynamicDisplayInfo。
 * @param classLoader 宿主类加载器，用于解析框架类；为空时使用当前类加载器
 */
@Suppress("MemberVisibilityCanBePrivate")
class DisplayManagerUtils(val classLoader: ClassLoader?) {

    /** 宿主 DisplayManager 类，用于解析系统服务类型 */
    val clazz = "android.hardware.display.DisplayManager".toClass(classLoader)

    /** 宿主 DisplayInfo 类，作为 getDisplayInfo 出参参数的类型条件 */
    val displayInfoClazz = "android.view.DisplayInfo".toClass(classLoader)

    /** 获取系统的 DisplayManager 服务实例，失败时由系统抛出异常。 */
    fun getDisplayManagerService(context: Context): DisplayManager {
        return context.getSystemService(classOf<DisplayManager>())
    }

    /**
     * 把当前 Display 的显示信息写入 [outDisplayInfo]。
     * 通过 Display#getDisplayInfo(DisplayInfo) 填充出参，方法返回值缺失时按 false 处理。
     */
    fun Display.getDisplayInfo(outDisplayInfo: DisplayInfo?): Boolean {
        return asResolver().firstMethod {
            name = "getDisplayInfo"
            parameters(displayInfoClazz)
        }.invoke<Boolean>(outDisplayInfo) ?: false
    }

    /**
     * 按宿主 SurfaceControl 的版本差异获取 DynamicDisplayInfo：
     * 新版 API 接收 displayToken，旧版接收 displayId；先用 getDynamicDisplayInfo(IBinder)
     * 是否存在判断走哪条路径。ColorOS 17 主屏的 address 可能是 StablePhysical（Physical 的兄弟类），
     * 因此不按 instanceof Physical 判断，而是直接反射读取 physicalDisplayId，取不到时退回 -1。
     */
    fun getDynamicDisplayInfo(displayInfo: DisplayInfo): Any? {
        // ColorOS 17 主屏的 address 可能是 StablePhysical,它是 Physical 的兄弟类而非子类,
        // 因此不能再用 instanceof Physical 判断,直接反射获取 physicalDisplayId。
        val physicalDisplayId = displayInfo.address?.let { getPhysicalDisplayId(it) } ?: -1L
        return SurfaceControlUtils(classLoader).let {
            if (it.isDisplayToken()) {
                //新版按 token 查询：物理屏用 physicalDisplayId 找 token，内置屏取内部 token
                val token = if (physicalDisplayId > 0L) it.getPhysicalDisplayToken(physicalDisplayId)
                else it.getInternalDisplayToken()
                it.getDynamicDisplayInfo(token)
            } else {
                //旧版 API 直接接收 displayId
                it.getDynamicDisplayInfo(physicalDisplayId)
            }
        }
    }

    /** 反射读取 DisplayAddress 的 physicalDisplayId；该方法在新版宿主才有，缺失时返回 null。 */
    fun getPhysicalDisplayId(address: Any): Long? {
        return address.asResolver().firstMethodOrNull {
            name = "getPhysicalDisplayId"
            emptyParameters()
        }?.invoke<Long>()
    }
}