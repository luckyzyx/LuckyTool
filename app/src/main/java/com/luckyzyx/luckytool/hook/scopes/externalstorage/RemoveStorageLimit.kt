package com.luckyzyx.luckytool.hook.scopes.externalstorage

import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.yukihookapi.extension.kavaref.intercept
import com.highcapable.yukihookapi.extension.kavaref.toClass
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker

/** 移除外部存储提供器对应用目录选择的阻止限制，运行在 com.android.externalstorage 进程。 */
object RemoveStorageLimit : YukiBaseHooker() {

    /** 拦截目录选择校验，恒返回 false 让应用目录可被选入；方法缺失时跳过。 */
    override fun onHook() {
        //Source ExternalStorageProvider
        "com.android.externalstorage.ExternalStorageProvider".toClass().resolve().apply {
            firstMethodOrNull { name = "shouldBlockDirectoryFromTree" }?.intercept { false }
        }
    }
}