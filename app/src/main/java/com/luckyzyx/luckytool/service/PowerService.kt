package com.luckyzyx.luckytool.service

import android.content.Context
import android.content.Intent
import android.os.IBinder
import android.os.IPowerManager
import android.os.RemoteException
import android.os.ServiceManager
import com.highcapable.kavaref.extension.classOf
import com.luckyzyx.luckytool.IPowerServiceController
import com.luckyzyx.luckytool.service.base.BaseControllerService
import com.luckyzyx.luckytool.utils.LogUtils
import com.topjohnwu.superuser.ipc.RootService

/**
 * 电源管理控制器服务：在 root 进程中转发重启与重启到安全模式请求到系统 IPowerManager。
 * 客户端经 IPowerServiceController 调用，实际关机 / 重启动作由宿主电源服务执行。
 */
object PowerService : BaseControllerService<IPowerServiceController>() {
    /** 日志 TAG */
    override val TAG: String = "PowerService"
    /** RootService 实现类 */
    override var controllerService: Class<*> = classOf<PowerControllerService>()

    /** 缓存的 IPowerManager 句柄，binder 死亡后清空 */
    private var pm: IPowerManager? = null
    /** 缓存的 power 服务 binder，用于注册死亡监听与转换为 IPowerManager */
    private var binder: IBinder? = null

    /** binder 死亡回调：解除死亡监听并清空缓存，下次调用时重新获取 */
    private val recipient = object : IBinder.DeathRecipient {
        /** power 服务 binder 死亡：解除监听并清空缓存句柄 */
        override fun binderDied() {
            LogUtils.w(TAG, "DeathRecipient", "is dead", true)
            binder?.unlinkToDeath(this, 0)
            binder = null
            pm = null
        }
    }

    /** 将 RootService 返回的 binder 转为 IPowerServiceController */
    override fun getController(iBinder: IBinder?): IPowerServiceController? {
        return IPowerServiceController.Stub.asInterface(iBinder)
    }

    /** RootService 侧实现：把 AIDL 请求转发到常驻服务对象上的电源管理方法 */
    class PowerControllerService : RootService() {
        /** 绑定 AIDL 接口，暴露重启与重启到安全模式能力 */
        override fun onBind(intent: Intent) = object : IPowerServiceController.Stub() {
            /** 转发普通重启请求到宿主电源服务 */
            override fun reboot(confirm: Boolean, reason: String?, wait: Boolean) {
                PowerService.reboot(confirm, reason, wait)
            }

            /** 转发重启到安全模式请求到宿主电源服务 */
            override fun rebootSafeMode(confirm: Boolean, wait: Boolean) {
                PowerService.rebootSafeMode(confirm, wait)
            }
        }
    }

    /** 懒获取 IPowerManager：缓存失效时从 ServiceManager 取 power binder 并注册死亡监听；失败返回 null */
    private fun getPowerManager(): IPowerManager? {
        if (binder == null || pm == null) {
            val serviceBinder = ServiceManager.getService(Context.POWER_SERVICE) ?: return null
            binder = serviceBinder
            try {
                serviceBinder.linkToDeath(recipient, 0)
            } catch (e: RemoteException) {
                LogUtils.e(TAG, "getPowerManager", e.toString(), true)

            }
            pm = IPowerManager.Stub.asInterface(serviceBinder)
        }
        return pm
    }

    /** 请求宿主重启；电源服务不可用时跳过，调用失败只记日志 */
    fun reboot(confirm: Boolean, reason: String?, wait: Boolean) {
        val pm = getPowerManager() ?: return
        runCatching { pm.reboot(confirm, reason, wait) }
            .onFailure { LogUtils.e(TAG, "reboot", "$it", true) }
    }

    /** 请求宿主重启到安全模式；电源服务不可用时跳过，调用失败只记日志 */
    fun rebootSafeMode(confirm: Boolean, wait: Boolean) {
        val pm = getPowerManager() ?: return
        runCatching { pm.rebootSafeMode(confirm, wait) }
            .onFailure { LogUtils.e(TAG, "rebootSafeMode", "$it", true) }
    }
}