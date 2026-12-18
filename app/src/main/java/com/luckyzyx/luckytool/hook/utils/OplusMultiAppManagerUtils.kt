package com.luckyzyx.luckytool.hook.utils

import com.highcapable.kavaref.KavaRef.Companion.asResolver
import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.kavaref.extension.toClass

/**
 * OplusMultiAppManager 反射工具：获取多应用管理器单例，并判断指定 userId 是否为分身用户。
 * @param classLoader 宿主类加载器，用于解析 com.oplus.multiapp.OplusMultiAppManager
 */
@Suppress("unused")
class OplusMultiAppManagerUtils(val classLoader: ClassLoader?) {

    /** 宿主 OplusMultiAppManager 类句柄 */
    val clazz = "com.oplus.multiapp.OplusMultiAppManager".toClass(classLoader)

    /** 调用静态 getInstance() 获取多应用管理器实例；方法缺失时抛出异常暴露问题。 */
    fun getInstance(): Any? {
        return clazz.resolve().firstMethod {
            name = "getInstance";emptyParameters()
        }.invoke()
    }

    /** 调用 isMultiAppUserId(userId) 判断该用户是否属于应用分身；返回 null 表示宿主未返回结果。 */
    fun isMultiAppUserId(instance: Any, userId: Int): Boolean? {
        return instance.asResolver().firstMethod {
            name = "isMultiAppUserId";parameterCount = 1
        }.invoke<Boolean>(userId)
    }
}