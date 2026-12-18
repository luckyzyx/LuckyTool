@file:Suppress("MemberVisibilityCanBePrivate", "PropertyName", "FunctionName")

package com.luckyzyx.luckytool.hook.utils

import com.highcapable.kavaref.KavaRef.Companion.asResolver
import com.highcapable.kavaref.extension.classOf
import com.highcapable.kavaref.extension.createInstance
import com.highcapable.kavaref.extension.toClass

/**
 * Kotlin 内部 Ref 包装类的反射工具：用于向宿主传入以 Ref 对象作为出参的 Kotlin 方法，
 * 并在调用后读回 element 字段。提供 Boolean/Float/Int/Long/Object 五种 Ref 的构造与取值。
 * @param classLoader 宿主类加载器，用于解析 kotlin.jvm.internal.Ref 内部类
 */
class RefUtils(val classLoader: ClassLoader?) {

    /** kotlin.jvm.internal.Ref$BooleanRef 的类名 */
    val BooleanRefCls = "kotlin.jvm.internal.Ref\$BooleanRef"

    /** kotlin.jvm.internal.Ref$FloatRef 的类名 */
    val FloatRefCls = "kotlin.jvm.internal.Ref\$FloatRef"

    /** kotlin.jvm.internal.Ref$IntRef 的类名 */
    val IntRefCls = "kotlin.jvm.internal.Ref\$IntRef"

    /** kotlin.jvm.internal.Ref$LongRef 的类名 */
    val LongRefCls = "kotlin.jvm.internal.Ref\$LongRef"

    /** kotlin.jvm.internal.Ref$ObjectRef 的类名 */
    val ObjectRefCls = "kotlin.jvm.internal.Ref\$ObjectRef"

    /** 创建一个未指定初始值的 BooleanRef（element 为 null）。 */
    fun BooleanRef(): Any {
        return BooleanRef(null)
    }

    /** 创建一个 element 初始值为 [element] 的 BooleanRef，供宿主方法写出参数。 */
    fun BooleanRef(element: Boolean? = null): Any {
        return BooleanRefCls.toClass(classLoader).createInstance(isPublic = false).apply {
            asResolver().firstField { name = "element";type = Boolean::class }.set(element)
        }
    }

    /** 创建一个未指定初始值的 FloatRef（element 为 null）。 */
    fun FloatRef(): Any {
        return FloatRef(null)
    }

    /** 创建一个 element 初始值为 [element] 的 FloatRef，供宿主方法写出参数。 */
    fun FloatRef(element: Float? = null): Any {
        return FloatRefCls.toClass(classLoader).createInstance(isPublic = false).apply {
            asResolver().firstField { name = "element";type = Float::class }.set(element)
        }
    }

    /** 创建一个未指定初始值的 IntRef（element 为 null）。 */
    fun IntRef(): Any {
        return IntRef(null)
    }

    /** 创建一个 element 初始值为 [element] 的 IntRef，供宿主方法写出参数。 */
    fun IntRef(element: Int? = null): Any {
        return IntRefCls.toClass(classLoader).createInstance(isPublic = false).apply {
            asResolver().firstField { name = "element";type = Int::class }.set(element)
        }
    }

    /** 创建一个未指定初始值的 LongRef（element 为 null）。 */
    fun LongRef(): Any {
        return LongRef(null)
    }

    /** 创建一个 element 初始值为 [element] 的 LongRef，供宿主方法写出参数。 */
    fun LongRef(element: Long? = null): Any {
        return LongRefCls.toClass(classLoader).createInstance(isPublic = false).apply {
            asResolver().firstField { name = "element";type = Long::class }.set(element)
        }
    }

    /** 创建一个未指定初始值的 ObjectRef<T>（element 为 null）。 */
    inline fun <reified T : Any> ObjectRef(): Any {
        return ObjectRef<T>(null)
    }

    /** 创建一个 element 初始值为 [element]、泛型类型为 [T] 的 ObjectRef，供宿主方法写出参数。 */
    inline fun <reified T : Any> ObjectRef(element: T? = null): Any {
        return ObjectRefCls.toClass(classLoader).createInstance(isPublic = false).apply {
            asResolver().firstField { name = "element";type = classOf<T>() }.set(element)
        }
    }

    /** 读取 Ref 对象的 element 字段并转换为 [T]；字段缺失或类型不符时返回 null。 */
    inline fun <reified T : Any> getRefElement(ref: Any): T? {
        return ref.asResolver().firstField { name = "element";type = classOf<T>() }.get<T>()
    }

}