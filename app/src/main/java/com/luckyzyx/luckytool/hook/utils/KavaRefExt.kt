package com.luckyzyx.luckytool.hook.utils

import com.highcapable.kavaref.KavaRef
import com.highcapable.kavaref.condition.FieldCondition
import com.highcapable.kavaref.condition.MethodCondition
import com.highcapable.kavaref.resolver.FieldResolver
import com.highcapable.kavaref.resolver.MethodResolver

/*
 * KavaRef 1.1 的 firstMethodOrNull / firstFieldOrNull 只在过滤结果为空时返回 null：
 * 作用域没有设置 optional() 时，找不到匹配成员会直接抛出 NoSuchMethodException / NoSuchFieldException，
 * 异常会中断整个 onHook，后面的 `?: firstMethod { ... }` 新版本回退和其它 hook 都不会执行。
 *
 * 跨版本探测可能不存在的成员时使用下面的函数：找不到时返回 null，不抛异常。
 * 只捕获找不到成员的异常，其它错误照常抛出。
 */

/** 与 firstMethodOrNull 相同，但找不到方法时返回 null 而不是抛出 NoSuchMethodException */
inline fun <T : Any> KavaRef.MemberScope<T>.firstMethodOrNullSafe(
    condition: MethodCondition<T>.() -> Unit
): MethodResolver<T>? = try {
    firstMethodOrNull(condition)
} catch (_: NoSuchMethodException) {
    null
}

/** 与 firstFieldOrNull 相同，但找不到字段时返回 null 而不是抛出 NoSuchFieldException */
inline fun <T : Any> KavaRef.MemberScope<T>.firstFieldOrNullSafe(
    condition: FieldCondition<T>.() -> Unit
): FieldResolver<T>? = try {
    firstFieldOrNull(condition)
} catch (_: NoSuchFieldException) {
    null
}
