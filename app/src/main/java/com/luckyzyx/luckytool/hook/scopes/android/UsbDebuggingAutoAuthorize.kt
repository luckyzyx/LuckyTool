package com.luckyzyx.luckytool.hook.scopes.android

import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.yukihookapi.extension.kavaref.hook
import com.highcapable.yukihookapi.extension.kavaref.toClass
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.highcapable.yukihookapi.hook.log.YLog
import com.luckyzyx.luckytool.utils.ModulePrefs
import java.util.concurrent.atomic.AtomicBoolean

/**
 * USB调试自动授权：adbd 收到未知公钥后等待系统确认时，直接走官方 allowDebugging 流程，
 * 不启动确认界面。仅处理 USB 公钥入口，Wi-Fi 调试网络确认保持原样。
 */
object UsbDebuggingAutoAuthorize : YukiBaseHooker() {
    /** 日志前缀，区分本 hooker 的失败日志 */
    private const val TAG = "UsbDebuggingAutoAuthorize"
    /** 自动授权开关的偏好键，onHook 时读取并随 dataChannel 更新 */
    private const val PREF_KEY = "usb_debugging_auto_authorize"

    /** 读取开关并安装 AdbDebuggingManager.startConfirmationForKey 的前置拦截 */
    override fun onHook() {
        val enabled = AtomicBoolean(
            preferences(ModulePrefs).getBoolean(PREF_KEY, false)
        )
        dataChannel.wait<Boolean>(PREF_KEY) { enabled.set(it) }

        //Source AdbDebuggingManager -> startConfirmationForKey
        "com.android.server.adb.AdbDebuggingManager".toClass().resolve().apply {
            // 提前解析审批方法，运行期每次 copy() 重新绑定实例，避免同一 resolver 二次绑定或查找失败
            val allowDebugging = firstMethodOrNull {
                name = "allowDebugging"
                parameters(Boolean::class, String::class)
            }
            if (allowDebugging == null) {
                YLog.error("$TAG allowDebugging missing")
                return@apply
            }
            firstMethod {
                name = "startConfirmationForKey"
                parameters(String::class, String::class)
            }.hook {
                before {
                    if (!enabled.get()) return@before
                    val key = firstArg().get<String>() ?: return@before
                    runCatching {
                        allowDebugging.copy().of(instance).invoke(true, key)
                    }.onSuccess {
                        // 已直接授权，跳过后续的确认弹窗流程
                        result = null
                    }.onFailure {
                        YLog.error("$TAG allowDebugging invoke failed", it)
                    }
                }
            }
        }
    }
}