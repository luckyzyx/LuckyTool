package com.luckyzyx.luckytool.hook.utils

import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.kavaref.extension.toClass

/**
 * OplusFeatureCache 反射工具：从宿主特性缓存读取指定特性对象，
 * 或从特性类上读取其默认单例字段。
 * @param classLoader 宿主类加载器，用于解析宿主特性类
 */
class OplusCommonFeatureUtils(val classLoader: ClassLoader?) {

    /** 宿主 android.common.OplusFeatureCache 类句柄 */
    val clazz = "android.common.OplusFeatureCache".toClass(classLoader)

    /** 调用 OplusFeatureCache.get(Class) 取指定特性类的缓存实例，方法缺失时抛出异常暴露问题。 */
    fun getFeatureCache(cls: Any): Any? {
        return clazz.resolve().firstMethod { name = "get" }.invoke(cls)
    }

    /** 加载 [cls] 指定的特性类，读取其类型为该类本身的默认单例字段并返回。 */
    fun getDefaultFeature(cls: String): Any? {
        val oplusCommonFeature = cls.toClass(classLoader)
        return oplusCommonFeature.resolve().firstField { type = cls }.get()
    }

}