package com.luckyzyx.luckytool.hook.scopes.securitypermission

import android.app.Activity
import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.yukihookapi.extension.kavaref.hook
import com.highcapable.yukihookapi.extension.kavaref.toClass
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.luckyzyx.luckytool.utils.EcmUtils

object AutoUnlockAppEcmPermissionRestrict : YukiBaseHooker() {
    override fun onHook() {
        //Source PermissionGroupsActivity
        "com.oplusos.securitypermission.permission.PermissionGroupsActivity".toClass().resolve()
            .apply {
                firstMethod { name = "onCreate" }.hook {
                    before {
                        val activity = instance<Activity>()
                        val packName = activity.intent.getStringExtra("packageName")
                            ?: activity.intent.getStringExtra("mPackageName")
                            ?: return@before
                        EcmUtils(activity).autoUnlockRestrictedSettings(packName)
                    }
                }
            }
    }
}