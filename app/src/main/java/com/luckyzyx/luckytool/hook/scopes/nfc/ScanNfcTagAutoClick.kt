package com.luckyzyx.luckytool.hook.scopes.nfc

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.yukihookapi.extension.kavaref.hook
import com.highcapable.yukihookapi.extension.kavaref.toClass
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.highcapable.yukihookapi.hook.log.YLog
import com.luckyzyx.luckytool.utils.ModulePrefs
import com.luckyzyx.luckytool.utils.getOSVersionCode

/**
 * NFC 标签扫描后自动点击通知的 hooker。
 *
 * 宿主检测到 NFC 标签后通过通知提示用户，这里在通知数据结构就绪时取到其中的 Intent 与 Context，
 * 主动向系统 NFC 进程发送处理广播，等价于用户点击通知，从而省去手动操作。
 * 入口按系统版本分流：OS 40 及以上使用 OplusNotificationManager，旧版本使用 TagDetectedNotificationV16。
 */
object ScanNfcTagAutoClick : YukiBaseHooker() {

    /** 日志标签，用于本 hooker 的失败与回退日志 */
    private const val TAG = "ScanNfcTagAutoClick"

    /**
     * 按系统版本选择实际挂接的 hooker：OS 40 及以上走新通知管理器，旧版本走 TagDetectedNotification。
     */
    override fun onHook() {
        //当前系统版本号，用来决定加载新通知管理器还是旧版通知 hooker
        val osCode = getOSVersionCode
        //40 起通知入口迁移到 OplusNotificationManager，旧版本仍走 TagDetectedNotification
        if (osCode >= 40) loadHooker(NfcTagAutoClick)
        else loadHooker(NfcTagAutoClickV16)
    }

    /**
     * OS 40 及以上的自动点击实现：拦截 OplusNotificationManager.showNotificationIfNeeded，
     * 在方法返回 true（通知已展示）后取出 Context 与 Intent，发送标签处理广播。
     * 模块开关通过 dataChannel 实时更新，无需重启宿主即可生效。
     */
    object NfcTagAutoClick : YukiBaseHooker() {
        override fun onHook() {
            var isEnable = preferences(ModulePrefs).getBoolean("scan_nfc_tag_auto_click", false)
            dataChannel.wait<Boolean>("scan_nfc_tag_auto_click") { isEnable = it }

            //Source OplusNotificationManager
            "com.oplus.nfc.dispatch.OplusNotificationManager".toClass().resolve().apply {
                //参数表会随版本增删（17 起在头部多了一个候选列表，Intent 不再是固定的第 4 个），
                //所以只按名字 + 参数里出现 Intent 定位，取参也按类型取
                val showMethod = firstMethodOrNull {
                    name = "showNotificationIfNeeded"
                    parameters { it.contains(Intent::class.java) }
                } ?: run {
                    YLog.error("$TAG: showNotificationIfNeeded not found")
                    return
                }
                //Context 字段在挂点阶段就取好句柄，运行期回调只按实例取值
                val contextField = firstFieldOrNull { name = "mContext" } ?: run {
                    YLog.error("$TAG: mContext field not found")
                    return
                }
                showMethod.hook {
                    after {
                        //只处理模块开关开启且宿主确认通知已展示（返回 true）的情况
                        if (!isEnable || result != true) return@after
                        runCatching {
                            val context = contextField.copy().of(instance).get<Context>()
                            val intent = args.firstOrNull { it is Intent } as? Intent
                            if (context != null && intent != null) {
                                sendProcessTagBroadcast(context, intent)
                            }
                        }.onFailure { YLog.error("$TAG: handle notification failed", it) }
                    }
                }
            }
        }
    }

    /**
     * 旧版本的自动点击实现：拦截 TagDetectedNotification.show，在方法执行前从参数取出
     * Context、Intent 与 componentType，直接发送标签处理广播模拟用户点击通知。
     */
    object NfcTagAutoClickV16 : YukiBaseHooker() {
        override fun onHook() {
            var isEnable = preferences(ModulePrefs).getBoolean("scan_nfc_tag_auto_click", false)
            dataChannel.wait<Boolean>("scan_nfc_tag_auto_click") { isEnable = it }

            //Source TagDetectedNotification
            "com.oplus.nfc.dispatch.TagDetectedNotification".toClass().resolve().apply {
                firstMethod { name = "show" }.hook {
                    before {
                        //开关关闭时不动宿主流程
                        if (!isEnable) return@before
                        //参数缺失（宿主签名变化）时放弃本次广播，不影响宿主自身展示通知
                        runCatching {
                            val context = firstArg().get<Context>() ?: return@runCatching
                            val intent = arg(1).get<Intent>() ?: return@runCatching
                            val type = arg(2).get<Int>() ?: 0
//                    val bundle = lastArg().get<Bundle>()

                            sendProcessTagBroadcast(context, intent, type)
                        }.onFailure { YLog.error("$TAG: read show arguments failed", it) }
                    }
                }
            }
        }
    }

    /**
     * 向系统 NFC 进程（com.android.nfc）发送处理当前标签的广播，附带原始 dispatcherIntent 与可选的
     * componentType。PendingIntent 使用当前时间戳做 requestCode，允许更新已有待处理广播。
     * 构造或发送失败只记录日志，不向宿主回调外抛错。
     */
    private fun sendProcessTagBroadcast(context: Context, intent: Intent, type: Int? = null) {
        runCatching {
            val pendingIntent = Intent().apply {
                action = "com.oplus.nfc.dispatch.TagDetectedNotification.ACTION_PROCESS_TAG"
                putExtra("dispatcherIntent", intent)
                if (type != null) putExtra("componentType", type)
                setPackage("com.android.nfc")
            }
            PendingIntent.getBroadcast(
                context, System.currentTimeMillis().toInt(), pendingIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            ).send()
        }.onFailure { YLog.error("$TAG: send process tag broadcast failed", it) }
    }
}