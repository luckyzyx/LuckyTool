package com.luckyzyx.luckytool.hook.scopes.android

import com.highcapable.kavaref.KavaRef.Companion.asResolver
import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.yukihookapi.extension.kavaref.hook
import com.highcapable.yukihookapi.extension.kavaref.toClass
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.highcapable.yukihookapi.hook.log.YLog
import com.luckyzyx.luckytool.utils.ModulePrefs

/**
 * 清理“始终允许应用自启动”授权列表：缓存系统控制器的实例，
 * 收到清理指令时逐个调用 onUserRemoved 把白名单项移除。运行在 system_server。
 */
object RemoveAlwaysAllowAppStartList : YukiBaseHooker() {
    /** 读取开关并监听清理指令，同时安装 OplusSecurityPermissionManager.init 的后置拦截以缓存控制器 */
    override fun onHook() {
        val isEnable = preferences(ModulePrefs).getBoolean("enable_always_allow_app_start_dialog", false)
        if (!isEnable) return

        // 延迟到 init 执行后再赋值，供 dataChannel 回调跨线程读取
        var controller: Any? = null

        dataChannel.wait<ArrayList<Int>>("remove_always_allow_app_start_list") {
            // dataChannel 回调可能来自 binder 线程，异常只记日志，不抛回宿主
            runCatching {
                it.forEachIndexed { _, i ->
                    val remove = controller?.asResolver()?.firstMethodOrNull {
                        name = "onUserRemoved"
                        parameters(Int::class)
                    }
                    if (remove == null) {
                        YLog.error("RemoveAlwaysAllowAppStartList onUserRemoved missing")
                    } else {
                        remove.invoke(i)
                    }
                }
            }.onFailure { e -> YLog.error("RemoveAlwaysAllowAppStartList clean failed", e) }
            YLog.debug("cleaning $it always start app list")
        }

        //Source OplusSecurityPermissionManager
        "com.android.server.am.OplusSecurityPermissionManager".toClass().resolve().apply {
            firstMethod { name = "init" }.hook {
                after {
                    val resolved = firstFieldOrNull {
                        type = "com.android.server.am.OplusActivityStartController"
                    }?.of(instance)?.get()
                    if (resolved == null) {
                        YLog.error("RemoveAlwaysAllowAppStartList controller field missing")
                    } else {
                        controller = resolved
                    }
                }
            }
        }
    }
}