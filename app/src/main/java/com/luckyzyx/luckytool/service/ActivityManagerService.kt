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

object ActivityManagerService : BaseControllerService<IActivityServiceController>() {
    override val TAG: String = "ActivityManagerService"
    override var controllerService: Class<*> = classOf<ActivityControllerService>()

    private var am: IActivityManager? = null
    private var binder: IBinder? = null

    private val recipient = object : IBinder.DeathRecipient {
        override fun binderDied() {
            LogUtils.w(TAG, "DeathRecipient", "is dead", true)
            binder?.unlinkToDeath(this, 0)
            binder = null
            am = null
        }
    }

    override fun getController(iBinder: IBinder?): IActivityServiceController? {
        return IActivityServiceController.Stub.asInterface(iBinder)
    }

    class ActivityControllerService : RootService() {
        override fun onBind(intent: Intent) = object : IActivityServiceController.Stub() {
            override fun forceStopPackage(packageName: String?, userId: Int) {
                if (packageName != null && isPersistentPackage(packageName)) {
                    // 常驻应用 force-stop 后可能不会退出，或停止后系统不再拉起；直接结束进程，
                    // 由系统的常驻进程机制重新启动，让模块在新进程里重新注入。
                    killPackageProcesses(packageName)
                } else {
                    ActivityManagerService.forceStopPackage(packageName, userId)
                }
            }

            override fun getCurrentUser(): UserInfo? {
                return ActivityManagerService.getCurrentUser()
            }
        }

        private fun isPersistentPackage(packageName: String): Boolean = runCatching {
            (packageManager.getApplicationInfo(packageName, 0).flags and
                    ApplicationInfo.FLAG_PERSISTENT) != 0
        }.getOrDefault(false)
    }

    private fun getActivityManager(): IActivityManager? {
        if (binder == null || am == null) {
            binder = ServiceManager.getService(Context.ACTIVITY_SERVICE)
            if (binder == null) return null
            try {
                binder!!.linkToDeath(recipient, 0)
                am = IActivityManager.Stub.asInterface(binder)
                // For oddo Android 9 we cannot set activity controller here...
                // am.setActivityController(null, false);
            } catch (e: RemoteException) {
                LogUtils.e(TAG, "getActivityManager", e.toString(), true)
            }
        }
        return am
    }

    fun forceStopPackage(packageName: String?, userId: Int) {
        val am = getActivityManager() ?: return
        am.forceStopPackage(packageName, userId)
    }

    /** 结束指定包及其子进程，供常驻应用重启使用 */
    fun killPackageProcesses(packageName: String) {
        File("/proc").listFiles()?.forEach { dir ->
            val pid = dir.name.toIntOrNull() ?: return@forEach
            if (pid == Process.myPid()) return@forEach
            val processName = runCatching {
                File(dir, "cmdline").readBytes().toString(Charsets.UTF_8)
                    .substringBefore('\u0000')
            }.getOrNull() ?: return@forEach
            if (processName == packageName || processName.startsWith("$packageName:")) {
                Process.killProcess(pid)
                LogUtils.d(TAG, "killPackageProcesses", "$packageName:$pid", true)
            }
        }
    }

    fun getCurrentUser(): UserInfo? {
        val am: IActivityManager = getActivityManager() ?: return null
        return am.currentUser
    }

}
