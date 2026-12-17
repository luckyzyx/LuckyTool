package com.luckyzyx.luckytool.service

import android.content.Context
import android.content.Intent
import android.content.pm.UserInfo
import android.os.IBinder
import android.os.IUserManager
import android.os.RemoteException
import android.os.ServiceManager
import android.os.SystemProperties
import com.highcapable.kavaref.extension.classOf
import com.luckyzyx.luckytool.IUserServiceController
import com.luckyzyx.luckytool.service.base.BaseControllerService
import com.luckyzyx.luckytool.utils.LogUtils
import com.topjohnwu.superuser.ipc.RootService
import java.util.LinkedList

/**
 * 用户管理控制器服务：在 root 进程中经 IUserManager 查询用户列表、用户信息与解锁状态，
 * 兼容 Lenovo 机型隐藏克隆用户（900~909）的情况。
 */
object UserService : BaseControllerService<IUserServiceController>() {
    /** 日志 TAG */
    override val TAG: String = "UserService"
    /** RootService 实现类 */
    override var controllerService: Class<*> = classOf<UserControllerService>()

    /** 缓存的 IUserManager 句柄，binder 死亡后清空 */
    private var um: IUserManager? = null
    /** 缓存的 user 服务 binder，用于注册死亡监听与转换为 IUserManager */
    private var binder: IBinder? = null

    /** binder 死亡回调：解除死亡监听并清空缓存，下次调用时重新获取 */
    private val recipient = object : IBinder.DeathRecipient {
        /** user 服务 binder 死亡：解除监听并清空缓存句柄 */
        override fun binderDied() {
            LogUtils.w(TAG, "DeathRecipient", "is dead", true)
            binder?.unlinkToDeath(this, 0)
            binder = null
            um = null
        }
    }

    /** 将 RootService 返回的 binder 转为 IUserServiceController */
    override fun getController(iBinder: IBinder?): IUserServiceController? {
        return IUserServiceController.Stub.asInterface(iBinder)
    }

    /** RootService 侧实现：把 AIDL 请求转发到常驻服务对象上的用户查询方法 */
    class UserControllerService : RootService() {
        /** 绑定 AIDL 接口，暴露用户列表、用户信息与解锁状态查询 */
        override fun onBind(intent: Intent) = object : IUserServiceController.Stub() {
            /** 查询全部用户，兼容 Lenovo 隐藏的克隆用户 */
            override fun getUsers(): MutableList<UserInfo> {
                return UserService.getUsers()
            }

            /** 按 userId 查询指定用户信息，不存在时返回 null */
            override fun getUserInfo(userId: Int): UserInfo? {
                return UserService.getUserInfo(userId)
            }

            /** 查询指定用户是否已解锁 */
            override fun isUserUnlocked(userId: Int): Boolean {
                return UserService.isUserUnlocked(userId)
            }

        }
    }

    /** 懒获取 IUserManager：缓存失效时从 ServiceManager 取 user binder 并注册死亡监听；失败返回 null */
    private fun getUserManager(): IUserManager? {
        if (binder == null || um == null) {
            val serviceBinder = ServiceManager.getService(Context.USER_SERVICE) ?: return null
            binder = serviceBinder
            try {
                serviceBinder.linkToDeath(recipient, 0)
            } catch (e: RemoteException) {
                LogUtils.e(TAG, "getUserManager", e.toString(), true)

            }
            um = IUserManager.Stub.asInterface(serviceBinder)
        }
        return um
    }

    /**
     * 查询全部用户；Lenovo 机型会把 900~909 的克隆用户从 getUsers 结果里隐藏，
     * 因此逐个 getUserInfo 补齐。系统服务不可用或调用失败时返回空列表。
     */
    fun getUsers(): MutableList<UserInfo> {
        val um = getUserManager() ?: return LinkedList()
        return runCatching {
            // IUserManager.getUsers 只有单参数重载，宿主内部即 getUsersInternal(true, excludeDying, true)，
            // 调用多参数重载会在设备上抛 NoSuchMethodError 并导致 root 进程崩溃
            val users = um.getUsers(true)
            val isLENOVO = SystemProperties.get("ro.lenovo.region").isNotBlank()
            if (isLENOVO) { // lenovo hides user [900, 910) for app cloning
                val gotUsers = BooleanArray(10)
                for (user in users) {
                    val residual = user.id - 900
                    if (residual in 0..9) gotUsers[residual] = true
                }
                for (i in 900..909) {
                    val user = um.getUserInfo(i)
                    if (user != null && !gotUsers[i - 900]) {
                        users.add(user)
                    }
                }
            }
            users
        }.onFailure { LogUtils.e(TAG, "getUsers", "$it", true) }.getOrElse { LinkedList() }
    }

    /** 按 userId 查询用户信息；系统服务不可用或调用失败时返回 null */
    fun getUserInfo(userId: Int): UserInfo? {
        val um = getUserManager() ?: return null
        return runCatching { um.getUserInfo(userId) }
            .onFailure { LogUtils.e(TAG, "getUserInfo", "$it", true) }.getOrNull()
    }

    /** 查询指定用户是否已解锁；系统服务不可用或调用失败时按未解锁处理 */
    fun isUserUnlocked(userId: Int): Boolean {
        val um = getUserManager() ?: return false
        return runCatching { um.isUserUnlocked(userId) }
            .onFailure { LogUtils.e(TAG, "isUserUnlocked", "$it", true) }.getOrDefault(false)
    }
}