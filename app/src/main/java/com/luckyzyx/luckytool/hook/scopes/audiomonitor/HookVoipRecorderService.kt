package com.luckyzyx.luckytool.hook.scopes.audiomonitor

import android.app.Service
import android.os.SystemProperties
import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.yukihookapi.extension.kavaref.hook
import com.highcapable.yukihookapi.extension.kavaref.toClass
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.highcapable.yukihookapi.hook.log.YLog
import com.luckyzyx.luckytool.utils.showToast
import com.topjohnwu.superuser.Shell
import com.topjohnwu.superuser.ShellUtils

/**
 * 开启 OplusVoipRecorderService 的白名单支持：服务启动时若系统属性未开启，
 * 则在有 root 权限时写入该属性，否则弹出无 root 提示。运行在音频监听服务进程。
 */
object HookVoipRecorderService : YukiBaseHooker() {
    /** 控制 VoIP 录音白名单功能是否可用的系统属性键 */
    private const val PROP = "ro.oplus.audio.voip_record_white_app_support"

    /** 安装 OplusVoipRecorderService.onStartCommand 的前置拦截，在服务启动时补开系统属性 */
    override fun onHook() {
        //Source OplusVoipRecorderService
        "com.oplus.audiomonitor.voiprecord.OplusVoipRecorderService".toClass().resolve().apply {
            firstMethod { name = "onStartCommand" }.hook {
                before {
                    val service = instance<Service>()
                    val isSupport = SystemProperties.getBoolean(PROP, false)
                    if (!isSupport) {
                        // root 写入或 toast 失败都属于附加能力失败，只记日志，不让异常逃回宿主
                        runCatching {
                            if (Shell.getShell().isRoot) ShellUtils.fastCmd("setprop $PROP true")
                            else service.showToast("No Root!")
                        }.onFailure { YLog.error("HookVoipRecorderService set prop failed", it) }
                    }
                }
            }
        }
    }
}