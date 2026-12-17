package com.luckyzyx.luckytool.utils

import android.app.Activity
import androidx.annotation.StringRes
import com.hjq.permissions.XXPermissions
import com.hjq.permissions.permission.base.IPermission
import com.hjq.permissions.permission.PermissionLists
import com.luckyzyx.luckytool.R
import java.lang.ref.WeakReference

/**
 * 模块自身权限（权限阻塞门的判定集合）：4 项全部授予才算通过。
 *
 * `POST_NOTIFICATIONS` 刻意不在此列：模块不再自动申请任何权限（冷启动只做纯查询），
 * 因此门禁判定与页面「通知」行都只看 `NOTIFICATION_SERVICE`。
 */
enum class AppPermission(@StringRes val labelRes: Int) {
    /** 所有文件访问权限：备份、恢复等需要访问共享存储的场景使用 */
    MANAGE_EXTERNAL_STORAGE(R.string.all_files_access_permission),
    /** 安装未知来源应用权限：用于安装更新包 */
    REQUEST_INSTALL_PACKAGES(R.string.install_app_permission),
    /** 查询已安装应用列表权限：用于应用列表与作用域选择 */
    GET_INSTALLED_APPS(R.string.installed_apps_permission),
    /** 通知服务权限：持有它才认为应用具备发送通知的能力 */
    NOTIFICATION_SERVICE(R.string.send_notification_permission);

    /** 权限库对象（不缓存实例，避免把库内部状态挂在枚举常量上） */
    fun toPermission(): IPermission = when (this) {
        MANAGE_EXTERNAL_STORAGE -> PermissionLists.getManageExternalStoragePermission()
        REQUEST_INSTALL_PACKAGES -> PermissionLists.getRequestInstallPackagesPermission()
        GET_INSTALLED_APPS -> PermissionLists.getGetInstalledAppsPermission()
        NOTIFICATION_SERVICE -> PermissionLists.getNotificationServicePermission()
    }
}

/**
 * 模块权限的申请与状态查询入口，绑定到发起操作的 Activity。
 * 在途申请用进程内单值标记 + WeakReference 绑定发起实例，同一时刻只允许一个请求；
 * 纯查询方法不申请、不跳转，可放心在 onResume 中调用。
 * @property activity 发起申请与查询所依托的 Activity，申请结果回调按该实例注册
 */
class PermissionUtils(val activity: Activity) {

    /** 进程级在途申请状态与纯查询入口。 */
    companion object {
        /** 申请互斥标记：[request] 的在途状态（进程内单值，配合 [requester] 绑定发起实例） */
        private var requesting = false

        /** 在途请求的发起者：复位绑定到它的生命周期，宿主实例消亡即在途请求随之作废 */
        private var requester: WeakReference<Activity>? = null

        /**
         * 宿主实例销毁时撤销属于它的在途请求（MainActivity.onDestroy 调用）：
         * 该实例的 ActivityResultLauncher 已随之消亡、回调不会再来，标记留 true 会把阻塞页卡死。
         * 只清理属于该实例的请求，不碰更新实例的在途状态。
         */
        fun onHostDestroyed(activity: Activity) {
            val current = requester?.get()
            if (current == null || current === activity) {
                requesting = false
                requester = null
            }
        }

        /**
         * 纯查询：4 项权限是否全部授予。**无任何副作用** —— 不申请、不跳转，
         * 供 onResume 与权限页驱动阻塞门（见 MainActivity.refreshPermissionGate）。
         */
        fun areAllGranted(activity: Activity): Boolean = XXPermissions.isGrantedPermissions(
            activity,
            AppPermission.values().map { it.toPermission() },
        )

        /** 纯查询：单项是否已授予 */
        fun isGranted(activity: Activity, kind: AppPermission): Boolean =
            XXPermissions.isGrantedPermission(activity, kind.toPermission())

        /** 纯查询：单项是否被「不再询问」永久拒绝（页面据此决定是否给「去系统设置」入口） */
        fun isDoNotAskAgain(activity: Activity, kind: AppPermission): Boolean =
            XXPermissions.isDoNotAskAgainPermission(activity, kind.toPermission())
    }

    /**
     * 页面内逐项申请（唯一的申请入口）：**绝不自动跳转**，被永久拒绝的行由页面显式提供
     * 「去设置」按钮（见 [isDoNotAskAgain] / [openSystemPermissionSettings]）。
     *
     * 只有用户手势能走到这里 —— 冷启动与 onResume 的检测路径只调 [areAllGranted] 这类纯查询。
     */
    fun request(kind: AppPermission, onResult: (granted: Boolean) -> Unit = {}) {
        if (!beginRequest()) return
        XXPermissions.setCheckMode(false)
        XXPermissions.with(activity)
            .permission(kind.toPermission())
            .request { _, deniedList ->
                // 回调到达即释放标记，拒绝列表为空表示该项已授予
                finishRequest()
                onResult(deniedList.isEmpty())
            }
    }

    /** 用户手势触发的跳转：只允许权限页的按钮调用它，检测路径不得触碰 */
    fun openSystemPermissionSettings(kind: AppPermission) {
        XXPermissions.startPermissionActivity(activity, listOf(kind.toPermission()))
    }

    /**
     * 进入申请前的检查，两个拒入条件（都静默忽略，不加提示 UI）：
     * - Activity 已结束：权限库会直接 return，回调不会来，置标记只会把它永久卡住；
     * - 本实例已有在途请求：连点同一行属正常情况，忽略是正确行为。
     *
     * 反过来，在途请求的发起者若是**已被销毁的旧实例**（MainActivity.restart() 的 recreate()、
     * 配置变更、进程存活下的后台回收 —— 旧实例的 ActivityResultLauncher 随实例消亡、回调永不抵达），
     * 必须视为陈旧状态允许重新发起；否则 [requesting] 会在进程内永久为 true，让阻塞页的逐项申请
     * 静默失效，用户只能「退出应用」或杀进程（宿主消亡时的撤销见 [onHostDestroyed]）。
     */
    private fun beginRequest(): Boolean {
        // 已销毁或正在结束的 Activity 收不到权限回调，不能把在途标记置起
        if (activity.isDestroyed || activity.isFinishing) return false
        // 同一实例已有在途请求时忽略连点；旧实例残留的标记允许被新实例覆盖
        if (requesting && requester?.get() === activity) return false
        requesting = true
        requester = WeakReference(activity)
        return true
    }

    /**
     * 复位在途标记：**只在发起者仍是本实例时复位**。
     * 回调按实例注册，陈旧实例的回调不该清掉更新实例的在途状态。
     */
    private fun finishRequest() {
        // 只复位本实例发起的请求，陈旧实例的回调不能清掉新实例的在途状态
        if (requester?.get() === activity) {
            requesting = false
            requester = null
        }
    }
}