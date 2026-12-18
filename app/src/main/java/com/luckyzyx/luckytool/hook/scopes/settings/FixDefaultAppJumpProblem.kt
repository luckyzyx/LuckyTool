package com.luckyzyx.luckytool.hook.scopes.settings

import android.content.Context
import android.content.Intent
import com.highcapable.kavaref.KavaRef.Companion.asResolver
import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.yukihookapi.extension.kavaref.hook
import com.highcapable.yukihookapi.extension.kavaref.toClass
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.highcapable.yukihookapi.hook.log.YLog
import com.luckyzyx.luckytool.utils.safeOfNull

/**
 * 修复设置里「默认应用」入口点击无反应的问题，运行在设置进程。
 * 拦截默认应用管理控制器对 preference 点击的处理：点击 default_apps_manager 时改为直接
 * 启动默认应用列表页；取不到所需方法或字段时记录日志并退回宿主原处理。
 */
object FixDefaultAppJumpProblem : YukiBaseHooker() {
    /** 安装 hook：拦截默认应用管理器的 preference 点击回调 */
    override fun onHook() {
        //Source DefaultAppManagerPreferenceController
        "com.oplus.settings.feature.appmanager.controller.DefaultAppManagerPreferenceController".toClass()
            .resolve().apply {
                firstMethod { name = "handlePreferenceTreeClick" }.hook {
                    before {
                        val preference = firstArg().get() ?: return@before
                        // 运行期按实例取 key，缺失时退回宿主原处理
                        val key = preference.asResolver().firstMethodOrNull {
                            name = "getKey"
                            superclass()
                        }?.invoke<String>() ?: run {
                            YLog.error("FixDefaultAppJumpProblem 未找到 preference.getKey")
                            return@before
                        }
                        val context = preference.asResolver().firstFieldOrNull {
                            type = Context::class
                            superclass()
                        }?.get<Context>() ?: run {
                            YLog.error("FixDefaultAppJumpProblem 未找到 preference 的 Context 字段")
                            return@before
                        }
                        // 只接管默认应用管理入口，其余点击保持宿主原处理
                        if (key == "default_apps_manager") {
                            val intent = Intent("action.oplusos.safecenter.DefaultAppListActivity")
                            safeOfNull { context.startActivity(intent) }
                        }
                    }
                }
            }
    }
}