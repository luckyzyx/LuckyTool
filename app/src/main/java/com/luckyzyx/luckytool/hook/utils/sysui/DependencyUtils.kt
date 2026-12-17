package com.luckyzyx.luckytool.hook.utils.sysui

import com.highcapable.kavaref.KavaRef.Companion.asResolver
import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.kavaref.extension.toClass

/**
 * SystemUI 依赖容器的反射访问工具。
 *
 * 从 `Dependency`（或 `DependencyEx`）中读取单例字段，再调用其 `getDependency(Class)` 获取目标依赖；
 * 字段为空时直接返回 null，供调用方做降级处理。
 * @property classLoader SystemUI 进程的类加载器，用于解析依赖容器类
 * @param isEx 为 true 时访问 `DependencyEx`，否则访问 `Dependency`
 */
class DependencyUtils(val classLoader: ClassLoader?, isEx: Boolean = false) {

    /** 解析得到的依赖容器类：通常为 `Dependency`，高版本或特定场景使用 `DependencyEx`。 */
    val clazz = if (isEx) "com.android.systemui.DependencyEx".toClass(classLoader)
    else "com.android.systemui.Dependency".toClass(classLoader)

    /** 获取指定类型的 SystemUI 依赖实例；静态单例字段为空时返回 null。 */
    fun getDependency(cls: Class<*>): Any? {
        val sDependency = clazz.resolve().firstField { type = clazz }.get() ?: return null
        return sDependency.asResolver().firstMethod {
            name = "getDependency"
            parameters(Class::class)
        }.invoke<Any>(cls)
    }

}