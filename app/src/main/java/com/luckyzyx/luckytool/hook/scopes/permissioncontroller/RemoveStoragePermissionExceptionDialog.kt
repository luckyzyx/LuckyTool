package com.luckyzyx.luckytool.hook.scopes.permissioncontroller

import android.app.Activity
import android.app.Application
import android.app.admin.DevicePolicyManager
import android.os.UserHandle
import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.kavaref.extension.classOf
import com.highcapable.yukihookapi.extension.kavaref.intercept
import com.highcapable.yukihookapi.extension.kavaref.toClass
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.highcapable.yukihookapi.hook.log.YLog
import com.luckyzyx.luckytool.utils.DexkitUtils.checkDataList
import org.luckypray.dexkit.DexKitBridge

/**
 * 权限控制器中「存储权限异常」提示弹窗的 hooker。
 *
 * GrantPermissionsViewModel 在申请存储权限遇到异常时会调用一个带 Activity 参数的方法来弹框，
 * 拦截该方法并直接返回（不执行原实现），即可跳过异常对话框；本 hooker 只改变弹框行为，不改授权流程本身。
 */
class RemoveStoragePermissionExceptionDialog(val dexKitBridge: DexKitBridge) : YukiBaseHooker() {

    /**
     * 用 DexKit 定位 GrantPermissionsViewModel 中负责弹异常框的方法，再通过 KavaRef 解析为同名宿主方法
     * 并挂上链式拦截；任一环节定位缺失时记录日志并跳过，不影响宿主其余逻辑。
     */
    override fun onHook() {
        //Source GrantPermissionsViewModel
        val dialogMethod = dexKitBridge.findClass {
            matcher {
                addFieldForType(classOf<Application>())
                addFieldForType(classOf<UserHandle>())
                addFieldForType(classOf<DevicePolicyManager>())
                usingStrings("GrantPermissionsViewModel")
            }
        }.apply {
            checkDataList("RemoveStoragePermissionExceptionDialog findClass")
        }.findMethod {
            matcher {
                paramTypes(classOf<Activity>())
                returnType(Void.TYPE)
                usingStrings(
                    "oplus.intent.extra.PACKAGE_LABEL",
                    "oplus.intent.extra.GROUP_NAME",
                    "android.permission-group.STORAGE"
                )
            }
        }.apply {
            checkDataList("RemoveStoragePermissionExceptionDialog findMethod")
        }.singleOrNull() ?: return

        dialogMethod.className.toClass().resolve().apply {
            firstMethodOrNull {
                name = dialogMethod.name
                parameters(Activity::class)
                returnType = Void.TYPE
            }?.intercept {
                //直接返回 null 取代原实现，异常提示框不会弹出
                null
            } ?: YLog.error("RemoveStoragePermissionExceptionDialog: dialog method not found")
        }
    }
}