package com.luckyzyx.luckytool.service

import android.app.IActivityManager
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.UserInfo
import android.os.IBinder
import android.os.Process
import android.os.RemoteException
import android.os.ServiceManager
import com.highcapable.kavaref.extension.classOf
import com.luckyzyx.luckytool.IActivityServiceController
import com.luckyzyx.luckytool.service.base.BaseControllerService
import com.luckyzyx.luckytool.utils.LogUtils
import com.topjohnwu.superuser.ipc.RootService
import java.io.File

/**
 * ActivityManager 控制器服务：在 root 进程中通过 AIDL 暴露强制停止包、结束常驻包进程与查询当前用户的能力。
 * 服务端实际调用系统 IActivityManager；客户端绑定 RootService 后经 IActivityServiceController 调用。
 */
object ActivityManagerService : BaseControllerService<IActivityServiceController>() {
    /** 日志 TAG */
    override val TAG: String = "ActivityManagerService"
    /** RootService 实现类 */
    override var controllerService: Class<*> = classOf<ActivityControllerService>()

    /** 缓存的 IActivityManager 句柄，binder 死亡后清空，下次调用重新获取 */
    private var am: IActivityManager? = null
    /** 缓存的 activity 服务 binder，用于注册死亡监听并转换为 IActivityManager */
    private var binder: IBinder? = null

    /** binder 死亡回调：解除死亡监听并清空缓存，避免继续持有失效句柄 */
    private val recipient = object : IBinder.DeathRecipient {
        /** activity 服务 binder 死亡：解除监听并清空缓存句柄 */
        override fun binderDied() {
            LogUtils.w(TAG, "DeathRecipient", "is dead", true)
            binder?.unlinkToDeath(this, 0)
            binder = null
            am = null
        }
    }

    /** 将 RootService 返回的 binder 转为 IActivityServiceController */
    override fun getController(iBinder: IBinder?): IActivityServiceController? {
        return IActivityServiceController.Stub.asInterface(iBinder)
    }

    /** RootService 侧实现：把 AIDL 请求转发到常驻服务对象上的系统服务调用 */
    class ActivityControllerService : RootService() {
        /** 绑定 AIDL 接口，返回匿名 Stub 处理客户端的强制停止与用户查询请求 */
        override fun onBind(intent: Intent) = object : IActivityServiceController.Stub() {
            /** 强制停止包：常驻包改为直接结束进程以触发系统重新拉起；其余包走系统 force-stop */
            override fun forceStopPackage(packageName: String?, userId: Int) {
                if (packageName != null && isPersistentPackage(packageName)) {
                    // 常驻应用 force-stop 后可能不会退出，或停止后系统不再拉起；直接结束进程，
                    // 由系统的常驻进程机制重新启动，让模块在新进程里重新注入。
                    killPackageProcesses(packageName)
                } else {
                    ActivityManagerService.forceStopPackage(packageName, userId)
                }
            }

            /** 查询当前用户信息，供客户端读取用户列表 / 用户态 */
            override fun getCurrentUser(): UserInfo? {
                return ActivityManagerService.getCurrentUser()
            }
        }

        /** 判断包是否声明 FLAG_PERSISTENT；查询失败视为非常驻，走系统 force-stop 兜底 */
        private fun isPersistentPackage(packageName: String): Boolean = runCatching {
            (packageManager.getApplicationInfo(packageName, 0).flags and
                    ApplicationInfo.FLAG_PERSISTENT) != 0
        }.getOrDefault(false)
    }

    /**
     * 懒获取 IActivityManager：首次调用或缓存失效时从 ServiceManager 取 activity binder 并注册死亡监听。
     * 服务不存在或链路失败时返回 null，由调用方安全跳过。
     */
    private fun getActivityManager(): IActivityManager? {
        if (binder == null || am == null) {
            val serviceBinder = ServiceManager.getService(Context.ACTIVITY_SERVICE) ?: return null
            binder = serviceBinder
            try {
                serviceBinder.linkToDeath(recipient, 0)
                am = IActivityManager.Stub.asInterface(serviceBinder)
                // For oddo Android 9 we cannot set activity controller here...
                // am.setActivityController(null, false);
            } catch (e: RemoteException) {
                LogUtils.e(TAG, "getActivityManager", e.toString(), true)
            }
        }
        return am
    }

    /** 强制停止指定用户下的包；系统服务不可用时跳过，调用失败只记日志 */
    fun forceStopPackage(packageName: String?, userId: Int) {
        val am = getActivityManager() ?: return
        runCatching { am.forceStopPackage(packageName, userId) }
            .onFailure { LogUtils.e(TAG, "forceStopPackage", "$it", true) }
    }

    /** 结束指定包及其子进程，供常驻应用重启使用；按 /proc 下各进程的 cmdline 匹配包名或 `包名:` 子进程，跳过自身 */
    fun killPackageProcesses(packageName: String) {
        File("/proc").listFiles()?.forEach { dir ->
            val pid = dir.name.toIntOrNull() ?: return@forEach
            if (pid == Process.myPid()) return@forEach
            val processName = runCatching {
                File(dir, "cmdline").readBytes().toString(Charsets.UTF_8)
                    .substringBefore('\u0000')
            }.getOrNull() ?: return@forEach
            if (processName == packageName || processName.startsWith("$packageName:")) {
                runCatching { Process.killProcess(pid) }
                    .onFailure { LogUtils.e(TAG, "killPackageProcesses", "$packageName:$pid $it", true) }
                LogUtils.d(TAG, "killPackageProcesses", "$packageName:$pid", true)
            }
        }
    }

    /** 查询当前前台用户信息；系统服务不可用或调用失败时返回 null */
    fun getCurrentUser(): UserInfo? {
        val am: IActivityManager = getActivityManager() ?: return null
        return runCatching { am.currentUser }
            .onFailure { LogUtils.e(TAG, "getCurrentUser", "$it", true) }
            .getOrNull()
    }
}