package com.luckyzyx.luckytool.hook.utils

import com.highcapable.kavaref.KavaRef.Companion.asResolver
import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.kavaref.extension.toClass

/**
 * Kotlin 协程 Flow 的反射构造工具：用于在宿主里创建 MutableStateFlow 或把 MutableStateFlow
 * 转成 StateFlow，并读取其当前值。
 * @param classLoader 宿主类加载器，用于解析 kotlinx.coroutines 的顶层扩展类
 */
class FlowUtils(val classLoader: ClassLoader?) {

    /** StateFlowKt 类句柄，提供 MutableStateFlow 工厂方法 */
    val stateFlowKt = "kotlinx.coroutines.flow.StateFlowKt".toClass(classLoader)

    /** FlowKt__ShareKt 类句柄，提供 asStateFlow 扩展方法 */
    val flowKtShareKt = "kotlinx.coroutines.flow.FlowKt__ShareKt".toClass(classLoader)

    /** 创建 MutableStateFlow 实例，[any] 为初始值；方法缺失时抛出异常暴露定位问题。 */
    fun MutableStateFlow(any: Any?): Any? {
        return stateFlowKt.resolve().firstMethod { name = "MutableStateFlow" }.invoke(any)
    }

    /** 把 MutableStateFlow 包装成只读 StateFlow，返回值为宿主 StateFlow 实例。 */
    fun asStateFlow(mutableStateFlow: Any?): Any? {
        return flowKtShareKt.resolve().firstMethod { name = "asStateFlow" }.invoke(mutableStateFlow)
    }

    /**
     * 读取 StateFlow 的当前值并转换为 [T]；先尝试可空查找，
     * getValue 在部分版本位于不同的声明类时再回退到抛错式查找以暴露缺失问题。
     */
    inline fun <reified T> getValue(flow: Any): T? {
        return flow.asResolver().let {
            (it.firstMethodOrNull { name = "getValue" }
                ?: it.firstMethod { name = "getValue" }).invoke<T>()
        }
    }

}