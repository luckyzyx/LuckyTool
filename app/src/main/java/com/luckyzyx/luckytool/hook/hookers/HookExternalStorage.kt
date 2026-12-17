package com.luckyzyx.luckytool.hook.hookers

import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.luckyzyx.luckytool.hook.scopes.externalstorage.RemoveStorageLimit
import com.luckyzyx.luckytool.utils.ModulePrefs

/**
 * 外部存储相关进程的装载入口。
 * 开启移除存储限制开关时加载 RemoveStorageLimit。
 */
object HookExternalStorage : YukiBaseHooker() {
    /** 读取开关并按需加载存储限制移除 hooker */
    override fun onHook() {
        //移除存储限制
        if (preferences(ModulePrefs).getBoolean("remove_storage_limit", false)) {
            loadHooker(RemoveStorageLimit)
        }
    }
}