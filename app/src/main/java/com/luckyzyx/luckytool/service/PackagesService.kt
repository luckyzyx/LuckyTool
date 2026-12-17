package com.luckyzyx.luckytool.service

import android.content.Context
import android.content.Intent
import android.content.pm.IPackageManager
import android.os.Build
import android.os.IBinder
import android.os.RemoteException
import android.os.ServiceManager
import android.os.SystemProperties
import com.highcapable.kavaref.extension.classOf
import com.luckyzyx.luckytool.IPackageServiceController
import com.luckyzyx.luckytool.service.base.BaseControllerService
import com.luckyzyx.luckytool.utils.LogUtils
import com.topjohnwu.superuser.ipc.RootService
import java.io.IOException

/**
 * 包管理控制器服务：在 root 进程中清理应用 profile 数据、执行 dexopt 编译。
 * Android 17 起 IPackageManager.performDexOptMode 被移除，改为调用 `cmd package compile` 完成编译。
 */
object PackagesService : BaseControllerService<IPackageServiceController>() {
    /** 日志 TAG */
    override val TAG = "PackageService"
    /** RootService 实现类 */
    override var controllerService: Class<*> = classOf<PackageControllerService>()

    /** 缓存的 IPackageManager 句柄，binder 死亡后清空 */
    private var pm: IPackageManager? = null
    /** 缓存的 package 服务 binder，用于注册死亡监听与转换为 IPackageManager */
    private var binder: IBinder? = null

    /** binder 死亡回调：解除死亡监听并清空缓存，下次调用时重新获取 */
    private val recipient = object : IBinder.DeathRecipient {
        /** package 服务 binder 死亡：解除监听并清空缓存句柄 */
        override fun binderDied() {
            LogUtils.w(TAG, "DeathRecipient", "is dead", true)
            binder?.unlinkToDeath(this, 0)
            binder = null
            pm = null
        }
    }

    /** 将 RootService 返回的 binder 转为 IPackageServiceController */
    override fun getController(iBinder: IBinder?): IPackageServiceController? {
        return IPackageServiceController.Stub.asInterface(iBinder)
    }

    /** 获取控制器前检查缓存 binder 是否存活，已死则清空缓存交给基类重新绑定 */
    override fun get(context: Context?, result: (IPackageServiceController?) -> Unit) {
        if (controller?.asBinder()?.isBinderAlive == false) controller = null
        super.get(context, result)
    }

    /** RootService 侧实现：把 AIDL 请求转发到常驻服务对象上的包管理方法 */
    class PackageControllerService : RootService() {
        /** 绑定 AIDL 接口，暴露清理 profile 数据与 dexopt 编译能力 */
        override fun onBind(intent: Intent) = object : IPackageServiceController.Stub() {
            /** 清理指定包的 profile 数据，用于让应用重新生成 JIT profile */
            override fun clearApplicationProfileData(packageName: String) {
                PackagesService.clearApplicationProfileData(packageName)
            }

            /** 对指定包执行一次 dexopt，返回是否编译成功 */
            override fun performDexOptMode(packageName: String): Boolean {
                return PackagesService.performDexOptMode(packageName)
            }
        }
    }

    /** 懒获取 IPackageManager：缓存失效时从 ServiceManager 取 package binder 并注册死亡监听；失败返回 null */
    private fun getPackageManager(): IPackageManager? {
        if (binder == null || pm == null) {
            val serviceBinder = ServiceManager.getService("package") ?: return null
            binder = serviceBinder
            try {
                serviceBinder.linkToDeath(recipient, 0)
            } catch (e: RemoteException) {
                LogUtils.e(TAG, "getPackageManager", e.toString(), true)
            }
            pm = IPackageManager.Stub.asInterface(serviceBinder)
        }
        return pm
    }

    /** 清理指定包的 profile 数据；包管理服务不可用或调用失败时只记日志 */
    fun clearApplicationProfileData(packageName: String) {
        val pm = getPackageManager() ?: return
        runCatching { pm.clearApplicationProfileData(packageName) }
            .onFailure { LogUtils.e(TAG, "clearApplicationProfileData", "$it", true) }
    }

    /**
     * 对指定包执行 dexopt：Android 17 以下走 IPackageManager.performDexOptMode，
     * 之后改走 ART 的 `cmd package compile`；失败返回 false 并记日志。
     */
    fun performDexOptMode(packageName: String): Boolean {
        // ColorOS 17 removes IPackageManager.performDexOptMode. Run the ART shell
        // entry point from this root process instead of calling the missing API.
        if (Build.VERSION.SDK_INT >= 37) return compileWithArtService(packageName)
        val pm = getPackageManager() ?: return false
        return runCatching {
            pm.performDexOptMode(
                packageName, SystemProperties.getBoolean("dalvik.vm.usejitprofiles", false),
                SystemProperties.get("pm.dexopt.install", "speed-profile"), true, true, null
            )
        }.onFailure { LogUtils.e(TAG, "performDexOptMode", "$packageName: $it", true) }
            .getOrDefault(false)
    }

    /** 通过 `cmd package compile` 编译指定包；仅当退出码为 0 且最后一行输出为 Success 时视为成功 */
    private fun compileWithArtService(packageName: String): Boolean {
        return try {
            val process = ProcessBuilder(
                "/system/bin/cmd", "package", "compile", "-f", "-m",
                SystemProperties.get("pm.dexopt.install", "speed-profile"), packageName
            ).redirectErrorStream(true).start()
            try {
                val output = process.inputStream.bufferedReader().use { it.readText() }
                val exitCode = process.waitFor()
                // ART may exit with 0 even when dexopt prints "Failure".
                val success = exitCode == 0 &&
                    output.lineSequence().lastOrNull { it.isNotBlank() }?.trim() == "Success"
                if (!success) {
                    LogUtils.e(TAG, "compileWithArtService", "$packageName: exit=$exitCode $output", true)
                }
                success
            } finally {
                process.destroy()
            }
        } catch (e: IOException) {
            LogUtils.e(TAG, "compileWithArtService", "$packageName: $e", true)
            false
        } catch (e: InterruptedException) {
            Thread.currentThread().interrupt()
            LogUtils.e(TAG, "compileWithArtService", "$packageName: $e", true)
            false
        }
    }
}