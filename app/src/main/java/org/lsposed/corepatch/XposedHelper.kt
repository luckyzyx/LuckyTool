package org.lsposed.corepatch

import com.highcapable.yukihookapi.hook.log.YLog
import com.highcapable.yukihookapi.hook.param.PackageParam
import org.lsposed.corepatch.hook.UnsafeField
import java.lang.reflect.Executable
import java.lang.reflect.Field
import java.lang.reflect.Member
import java.lang.reflect.Method

/** before 回调的类型：拿到本次调用的实例与参数，可选地改写参数或用 [XposedHelper.BeforeHookCallback.returnAndSkip] 跳过原实现。 */
typealias BeforeCallback = (XposedHelper.BeforeHookCallback) -> Unit

/** after 回调的类型：可读写本次调用的返回值与异常，默认保持原样。 */
typealias AfterCallback = (XposedHelper.AfterHookCallback) -> Unit

/**
 * CorePatch 各 hooker 与 YukiHook 之间的适配层，运行在 system_server 进程。
 *
 * 各 hooker 只通过本对象完成 hook 注册与宿主访问，不直接依赖框架 API：
 * - [hookBefore] / [hookAfter]：把 before/after 回调适配到 YukiHook 的经典 hook，回调里的 returnAndSkip、result、throwable
 *   与原有写法保持同样的效果；
 * - [getOriginInvoker]：取原方法的调用入口，调用时跳过 hook 直接走宿主原实现；
 * - [deoptimize]、[findClassIfExists]、[setStaticBoolean]、[log]：分别对应解优化、宿主类查找、静态字段改写与日志。
 *
 * 所有入口都会吞掉注册与回调阶段的异常并记日志，单个 hook 失败不会中断所在 hooker 的其余 hook。
 * 使用前必须先由 HookCorePatch 调用 [bind] 绑定当前 hooker 上下文，否则注册入口直接抛错。
 */
object XposedHelper {

    /** 宿主类加载器，由 [bind] 从当前 hooker 的上下文取得；各 hooker 用它加载被 hook 的宿主类。 */
    lateinit var hostClassLoader: ClassLoader
        private set

    /** 当前绑定的 hooker 上下文，供 hook 注册、解优化与原方法调用使用；每次 [bind] 覆盖为新 hooker。 */
    @Volatile
    private var packageParam: PackageParam? = null

    /**
     * 绑定当前 hooker 上下文。
     *
     * 由 HookCorePatch 在初始化各 hooker 之前调用一次，使随后 [hookBefore] / [hookAfter] 等入口都工作在该上下文里；
     * 同时把宿主类加载器交给 [hostClassLoader]，供各 hooker 加载宿主类。
     */
    fun bind(param: PackageParam) {
        packageParam = param
        val loader = runCatching { param.hostClassLoader }.getOrNull()
        if (loader != null) hostClassLoader = loader
    }

    /** 取当前 hooker 上下文；未绑定时说明调用顺序有误，直接抛错。 */
    private fun requireParam(): PackageParam =
        packageParam ?: error("XposedHelper 未绑定 hooker 上下文，请先由 HookCorePatch 绑定")

    /**
     * before 回调的参数载体。
     *
     * [args] 就是本次调用的参数数组，改写元素会影响宿主方法实际收到的参数；
     * 调用 [returnAndSkip] 后原实现不再执行，宿主直接得到该返回值（void 方法传 null）。
     */
    class BeforeHookCallback internal constructor(
        /** 本次调用的实例，静态方法为 null。 */
        val thisObject: Any?,
        /** 本次调用的参数数组，可直接改写元素。 */
        val args: Array<Any?>
    ) {
        /** 是否已决定跳过原实现。 */
        private var skipped = false

        /** 跳过原实现时返回给宿主的返回值。 */
        private var skipResult: Any? = null

        /** 跳过原实现并让宿主方法返回 [result]；void 方法传 null。 */
        fun returnAndSkip(result: Any?) {
            skipped = true
            skipResult = result
        }

        /** 是否已调用过 [returnAndSkip]。 */
        fun isSkipped() = skipped

        /** 取 [returnAndSkip] 传入的返回值。 */
        fun getSkipResult() = skipResult
    }

    /**
     * after 回调的参数载体。
     *
     * 初值是本次调用的结果与异常；回调里改写 [result] 或 [throwable] 会覆盖最终结果。
     * 两者同时存在时以 [throwable] 为准（抛异常）；把 [throwable] 置空并给出 [result] 即吞掉原异常并返回新值。
     */
    class AfterHookCallback internal constructor(
        /** 本次调用的实例，静态方法为 null。 */
        val thisObject: Any?,
        /** 本次调用的参数数组。 */
        val args: Array<Any?>,
        /** 宿主方法的返回值；回调里可改写。 */
        var result: Any?,
        /** 宿主方法抛出的异常；回调里置空可吞掉该异常。 */
        var throwable: Throwable?
    )

    /**
     * 注册 before hook：原实现执行前回调 [callback]。
     *
     * 回调异常只记日志并放行原实现；注册失败同样只记日志，不影响同一 hooker 后续的 hook。
     * [executable] 支持方法（[Method]）与构造器（[java.lang.reflect.Constructor]）。
     */
    fun hookBefore(executable: Executable, callback: BeforeCallback) {
        runCatching {
            val param = requireParam()
            with(param) {
                executable.hook {
                    before {
                        val cb = BeforeHookCallback(instanceOrNull, args)
                        runCatching { callback(cb) }.onFailure {
                            YLog.error("CorePatch: before callback failed on $executable", it)
                        }
                        // 与 returnAndSkip 等价：赋值 result 即跳过原实现并由框架返回该值
                        if (cb.isSkipped()) result = cb.getSkipResult()
                    }
                }
            }
        }.onFailure {
            YLog.error("CorePatch: failed to hook before $executable", it)
        }
    }

    /**
     * 注册 after hook：原实现返回或抛异常后回调 [callback]。
     *
     * after 回调在跳过原实现与宿主抛异常时同样会执行；回调里清空 throwable 后按 result 返回。
     * 回调异常只记日志并保留原结果；注册失败同样只记日志。
     */
    fun hookAfter(executable: Executable, callback: AfterCallback) {
        runCatching {
            val param = requireParam()
            with(param) {
                executable.hook {
                    after {
                        val originalThrowable = throwable
                        val cb = AfterHookCallback(instanceOrNull, args, result, originalThrowable)
                        runCatching { callback(cb) }.onFailure {
                            YLog.error("CorePatch: after callback failed on $executable", it)
                        }
                        when {
                            // 回调清空了异常（或本来就没有异常）：赋 result 会把框架里的异常一并清掉
                            cb.throwable == null -> result = cb.result
                            // 回调换成了一个新异常：抛给宿主
                            cb.throwable !== originalThrowable -> cb.throwable!!.throwToHost()
                            // 原异常未改动：保持框架状态，由框架照常抛出
                            else -> Unit
                        }
                    }
                }
            }
        }.onFailure {
            YLog.error("CorePatch: failed to hook after $executable", it)
        }
    }

    /** 写日志：带异常按 error 记录，否则按 debug 记录。 */
    fun log(message: String, throwable: Throwable? = null) {
        if (throwable != null) YLog.error("CorePatch: $message", throwable) else YLog.debug("CorePatch: $message")
    }

    /**
     * 对调用方 [member] 做解优化，避免其调用被内联后绕过 hook。
     *
     * @return 是否解优化成功；失败时记日志并返回 false，不抛异常。
     */
    fun deoptimize(member: Member): Boolean =
        runCatching { with(requireParam()) { member.deoptimize() } }.onFailure {
            YLog.error("CorePatch: failed to deoptimize $member", it)
        }.getOrDefault(false)

    /**
     * 原方法调用器：绕过 hook 直接调用宿主原实现，[invoke] 的 instance 为调用实例、args 为方法参数。
     */
    class OriginInvoker internal constructor(
        private val param: PackageParam,
        private val method: Method
    ) {
        /** 在 [instance] 上以 [args] 调用原方法，返回其原返回值（void 为 null）。 */
        fun invoke(instance: Any?, vararg args: Any?): Any? =
            runCatching { with(param) { method.invokeOriginal(instance, *args) } }.onFailure {
                YLog.error("CorePatch: failed to invoke original $method", it)
            }.getOrNull()
    }

    /** 取 [method] 的原方法调用器；调用不存在的场景由调用方判空处理。 */
    fun getOriginInvoker(method: Method): OriginInvoker = OriginInvoker(requireParam(), method)

    /** 按名字查找宿主类；找不到（含类加载器未就绪）返回 null。 */
    fun findClassIfExists(name: String): Class<*>? =
        runCatching { hostClassLoader.loadClass(name) }.getOrNull()

    /**
     * 把静态 final 布尔字段 [field] 直接改写为 [value]。
     *
     * 实际写入由 [UnsafeField] 完成；改写失败只记日志，不抛异常。
     */
    fun setStaticBoolean(field: Field, value: Boolean) {
        runCatching { UnsafeField.setStaticBoolean(field, value) }.onFailure {
            YLog.error("CorePatch: failed to set static boolean ${field.name}", it)
        }
    }
}