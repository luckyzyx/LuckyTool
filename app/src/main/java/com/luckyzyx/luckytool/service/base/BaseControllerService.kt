package com.luckyzyx.luckytool.service.base

import android.content.ComponentName
import android.content.Context
import android.os.Binder
import android.os.IBinder
import android.os.IInterface
import android.os.UserHandle
import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.yukihookapi.hook.log.YLog
import com.luckyzyx.luckytool.utils.LogUtils
import com.luckyzyx.luckytool.utils.bindRootService

/**
 * Root 控制器服务基类：统一封装 RootService 的绑定、缓存与断线重绑。
 * 子类通过 [controllerService] 指定 RootService 实现类，并实现 [getController] 将 binder 转为 AIDL 接口；
 * [controller] 保存当前可用的控制器，按 `isBinderAlive` 判断是否仍有效，root 进程重启后下次请求会自动重绑。
 */
@Suppress("PropertyName")
abstract class BaseControllerService<T : IInterface> {
    /** 日志 TAG，用于在日志中区分不同控制器服务 */
    abstract val TAG: String

    /** RootService 的具体实现类，绑定 RootService 时使用 */
    abstract var controllerService: Class<*>

    /** 当前缓存的控制器实例；绑定成功时赋值，服务断开或 binder 死亡时清空 */
    open var controller: T? = null

    /** 绑定控制器并忽略回调结果，适用于只需确保 root 服务已启动的场景 */
    open fun init(context: Context) {
        get(context) {}
    }

    /** 将 RootService 返回的 binder 转为控制器接口，由子类按对应的 AIDL Stub 实现 */
    abstract fun getController(iBinder: IBinder?): T?

    /**
     * 获取控制器：优先复用存活缓存，否则绑定 RootService 并在连接成功后回调结果。
     * [context] 为 null 且没有可用缓存时直接回调 null；回调运行在绑定回调线程，异常已在内部兜底。
     */
    open fun get(context: Context?, result: (T?) -> Unit) {
        // 已绑定且 binder 存活：直接复用缓存，避免每次进入页面重复绑定 RootService
        val cached = controller
        if (cached != null && cached.asBinder().isBinderAlive) {
            result(cached)
            return
        }
        // 缓存已死（root 守护进程重启）或尚未绑定：清空缓存后重新绑定
        if (cached != null) controller = null
        if (context == null) {
            result(null)
            return
        }
        context.bindRootService(
            controllerService,
            onConnected = { _: ComponentName?, iBinder: IBinder? ->
                controller = getController(iBinder)

                val uid = Binder.getCallingUid()
                // getUserId 是隐藏静态 API，仅用于日志标识调用方用户；缺失时降级为 unknown，不影响绑定
                val userid = UserHandle::class.resolve().firstMethodOrNull {
                    name = "getUserId"
                    parameters(Int::class)
                }?.invoke<Int>(uid)
                if (userid == null) YLog.debug("$TAG getUserId unavailable, uid=$uid")
                LogUtils.d(
                    TAG, "get ($uid : ${userid ?: "unknown"})", "${controller != null}", true
                )
                result(controller)
            },
            onDisconnected = { _ ->
                // 服务断开：清空缓存，下次请求时自动重绑
                controller = null
                LogUtils.w(TAG, "onServiceDisconnected", "root service died", true)
            },
        )
    }

    /** 同步返回「已绑定且存活」的缓存控制器；未绑定或 binder 已死时返回 null（不触发重绑）。 */
    fun getCachedController(): T? = controller?.takeIf { it.asBinder().isBinderAlive }
}