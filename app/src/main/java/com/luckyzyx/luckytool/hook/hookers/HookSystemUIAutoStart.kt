package com.luckyzyx.luckytool.hook.hookers

import android.app.StatusBarManager
import android.content.Intent
import android.nfc.NfcAdapter
import com.drake.net.utils.scope
import com.highcapable.betterandroid.ui.extension.component.lifecycleOwner
import com.highcapable.betterandroid.ui.extension.component.runDelayed
import com.highcapable.kavaref.KavaRef.Companion.asResolver
import com.highcapable.kavaref.extension.classOf
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.highcapable.yukihookapi.hook.log.YLog
import com.luckyzyx.luckytool.BuildConfig
import com.luckyzyx.luckytool.utils.GlobalKeyValue.keyGlobalDCMode
import com.luckyzyx.luckytool.utils.GlobalKeyValue.keyHighBrightness
import com.luckyzyx.luckytool.utils.ModulePrefs
import com.luckyzyx.luckytool.utils.convertToMillis
import kotlinx.coroutines.delay
import kotlin.time.Duration.Companion.milliseconds

/**
 * 自启与快捷控制功能入口：在 SystemUI 进程内监听解锁、磁贴开关与 NFC 状态变化，
 * 触发模块自启控制器，或替模块执行关闭控制中心、延时关闭 NFC 等宿主操作。
 */
object HookSystemUIAutoStart : YukiBaseHooker() {

    /** 日志前缀，用于在运行期降级时定位到本 hooker。 */
    private const val TAG = "HookSystemUIAutoStart"

    /**
     * 读取 NFC 延时关闭配置并订阅其变更，同时在应用生命周期内注册解锁、关闭控制中心与 NFC 状态广播。
     * 回调异常全部就地捕获记录，避免宿主进程因模块回调出错而崩溃。
     */
    override fun onHook() {
        var nfcEnable = preferences(ModulePrefs).getBoolean("enable_nfc_delay_shutdown", false)
        dataChannel.wait<Boolean>("enable_nfc_delay_shutdown") { nfcEnable = it }
        // NFC 延时关闭配置：开关与时长均支持 dataChannel 实时更新
        var nfcDelay = preferences(ModulePrefs).getString("custom_nfc_delay_shutdown_time", "10M")
        dataChannel.wait<String>("custom_nfc_delay_shutdown_time") { nfcDelay = it }

        //磁贴全局DC/高亮度模式：模块磁贴写入开关后，宿主侧即时唤起自启控制器执行
        dataChannel.wait<Boolean>(keyGlobalDCMode) {
            runCatching { startAutoStartController() }
                .onFailure { YLog.error("$TAG 磁贴 DC 模式回调失败", it) }
        }
        dataChannel.wait<Boolean>(keyHighBrightness) {
            runCatching { startAutoStartController() }
                .onFailure { YLog.error("$TAG 磁贴高亮度回调失败", it) }
        }

        // throwToHostOnFailure = false：注册阶段失败只记日志，不应抛回宿主
        registerAppLifecycle(throwToHostOnFailure = false) {
            //监听锁屏解锁
            registerReceiver(Intent.ACTION_USER_PRESENT) { _, _ ->
                runCatching { startAutoStartController() }
                    .onFailure { YLog.error("$TAG 解锁广播回调失败", it) }
            }
            //监听模块磁贴关闭控制中心
            registerReceiver("LuckyTool_CloseCollapse") { context, _ ->
                runCatching {
                    val service = context.getSystemService(classOf<StatusBarManager>())
                    if (service == null) {
                        YLog.error("$TAG StatusBarManager 不可用，跳过关闭控制中心")
                    } else {
                        // 运行期按实例查找，缺失时保持面板原状而不是抛异常
                        val collapsePanels =
                            service.asResolver().firstMethodOrNull { name = "collapsePanels" }
                        if (collapsePanels == null) {
                            YLog.error("$TAG collapsePanels 方法缺失，跳过关闭控制中心")
                        } else {
                            collapsePanels.invoke()
                        }
                    }
                }.onFailure { YLog.error("$TAG 关闭控制中心失败", it) }
            }
            //监听NFC启用状态
            registerReceiver(NfcAdapter.ACTION_ADAPTER_STATE_CHANGED) { context, intent ->
                runCatching {
                    if (!nfcEnable) return@runCatching
                    val delay = convertToMillis(nfcDelay)
                    if (delay < 0) {
                        nfcEnable = false
                        YLog.debug("NFC Delay Error -> $nfcDelay | $delay")
                        return@runCatching
                    }
                    val nfcAdapter = NfcAdapter.getDefaultAdapter(context)
                    if (nfcAdapter == null) {
                        YLog.error("$TAG NfcAdapter 不可用，跳过延时关闭")
                        return@runCatching
                    }
                    val intExtra = intent.getIntExtra("android.nfc.extra.ADAPTER_STATE", 1)
                    if (nfcAdapter.isEnabled) {
                        try {
                            context.lifecycleOwner?.runDelayed(delay) {
                                // 延时任务同样在宿主主线程执行，查找与调用都要兜住异常
                                runCatching {
                                    val disable = nfcAdapter.asResolver()
                                        .firstMethodOrNull { name = "disable" }
                                    if (disable == null) {
                                        YLog.error("$TAG NfcAdapter.disable 方法缺失，跳过延时关闭")
                                    } else {
                                        disable.invoke()
                                    }
                                }.onFailure { YLog.error("$TAG 延时关闭 NFC 失败", it) }
                            }
                        } catch (t: Throwable) {
                            YLog.debug("NFC [$intExtra] Handler Add Error", t)
                        }
                    }
                }.onFailure { YLog.error("$TAG 处理 NFC 状态广播失败", it) }
            }
        }
    }

    /** 唤起模块自启控制器（读当前磁贴开关执行系统命令），解锁与磁贴开关变化共用 */
    private fun startAutoStartController() {
        val context = hostApplication ?: return
        scope {
            delay(200.milliseconds)
            try {
                context.startForegroundService(Intent().apply {
                    action = "${BuildConfig.APPLICATION_ID}.AutoStartControllerService"
                    setPackage(BuildConfig.APPLICATION_ID)
                })
            } catch (t: Throwable) {
                YLog.debug("AutoStartService try sthrow", t)
            }
        }.catch {
            YLog.debug("AutoStartService scope throw", it)
        }
    }
}