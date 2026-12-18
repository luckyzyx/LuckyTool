package com.luckyzyx.luckytool.hook.scopes.systemui

import android.content.Context
import android.os.SystemClock
import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.kavaref.extension.VariousClass
import com.highcapable.kavaref.extension.classOf
import com.highcapable.yukihookapi.extension.kavaref.hook
import com.highcapable.yukihookapi.extension.kavaref.intercept
import com.highcapable.yukihookapi.extension.kavaref.toClass
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.highcapable.yukihookapi.hook.log.YLog

/**
 * 隐藏 USB 连接后的用途选择弹窗。
 *
 * 新版本统一在 UsbService.showUsbDialog 弹出弹窗，直接拦截并返回 null 压掉；
 * 同时在静默期内自动切换一次 USB 模式。没有 showUsbDialog 的旧版本改拦 onUsbConnected，
 * 由它调用 onUsbSelect / changeUsbConfig 等完成同样的模式切换，并跳过宿主原本的收尾逻辑。
 */
object RemoveUSBConnectDialog : YukiBaseHooker() {

    /** 日志统一前缀 */
    private const val TAG = "RemoveUSBConnectDialog"

    /** 同一轮插线里宿主会反复请求弹窗（服务重建、通知点击），静默期内只压弹窗、不重复切换 USB 模式 */
    private const val FORCE_INTERVAL = 3000L

    /** 上一次自动切换 USB 模式的时间（elapsedRealtime）；与 [FORCE_INTERVAL] 一起构成静默期，onHook 时归零 */
    private var lastForceTime = 0L

    /** 拦截 UsbService 的弹窗入口或旧版连接回调，压掉弹窗并切换到宿主默认的 USB 模式。 */
    override fun onHook() {
        //Source UsbService
        val usbService = VariousClass(
            "com.coloros.systemui.notification.usb.UsbService", //A11
            "com.oplusos.systemui.notification.usb.UsbService",
            "com.oplus.systemui.usb.UsbService" //C14 C15
        ).toClass().resolve()

        val showDialog = usbService.firstMethodOrNull {
            name = "showUsbDialog"
            parameters(Boolean::class)
        }

        if (showDialog != null) {
            //选择 USB 用途的弹窗统一由 showUsbDialog 弹出（插线走 updateUsbNotification 时传 false），
            //新版本的 onUsbConnected 已不在插线路径上，所以改拦这个收口点
            showDialog.intercept {
                val service = instanceOrNull ?: return@intercept proceed()
                //置回标志位，避免后续通知回调再走一次弹窗
                usbService.firstFieldOrNull { name { it.contains("NeedShowUsbDialog", true) } }
                    ?.of(service)?.set(false) ?: YLog.debug("$TAG NeedShowUsbDialog field not found")
                val now = SystemClock.elapsedRealtime()
                //静默期内只压弹窗，不重复触发模式切换
                if (now - lastForceTime < FORCE_INTERVAL) return@intercept null
                lastForceTime = now
                //onUsbSelect(1) 会广播 com.oplus.test.file.transmit，由宿主自己落盘选择并切换模式
                usbService.firstMethodOrNull { name = "onUsbSelect" }?.of(service)
                    ?.invoke(1) ?: YLog.debug("$TAG onUsbSelect not found")
                val context = usbService.firstFieldOrNull { name = "mContext" }
                    ?.of(service)?.get<Context>()
                if (context != null) {
                    usbService.firstMethodOrNull {
                        name = "changeUsbConfig"
                        parameters(Int::class, Context::class)
                    }?.of(service)?.invoke(1, context)
                        ?: YLog.debug("$TAG changeUsbConfig not found")
                }
                null
            }
            return
        }

        //旧版本仍以 onUsbConnected 作为 USB 连接后的入口
        usbService.apply {
            (firstMethodOrNull { name = "onUsbConnected" }
                ?: firstMethod { name { it.contains("onUsbConnected") } }).hook {
                before {
                    val instance = instanceOrNull ?: firstArg().get()
                    val context = lastArg().get<Context>() ?: return@before
                    // 运行期回调里全部按 *OrNull 查找：缺任一方法就放行宿主原实现，避免抛错打断连接流程
                    val onUsbSelect = firstMethodOrNull { name = "onUsbSelect" }
                    val updateAdbNotification = firstMethodOrNull { name = "updateAdbNotification" }
                    val updateUsbNotification = firstMethodOrNull { name = "updateUsbNotification" }
                    val changeUsbConfig = firstMethodOrNull { name = "changeUsbConfig" }
                    if (onUsbSelect == null || updateAdbNotification == null ||
                        updateUsbNotification == null || changeUsbConfig == null
                    ) {
                        YLog.debug("$TAG onUsbConnected host methods missing, skip")
                        return@before
                    }
                    onUsbSelect.of(instance).invoke(1)
                    updateAdbNotification.of(instance).invoke(context)
                    //版本间 Context 参数位置不同，按宿主声明顺序决定实参顺序
                    val contextIndex = updateUsbNotification.self.parameterTypes.indexOf(classOf<Context>())
                    if (contextIndex == 0) updateUsbNotification.of(instance).invoke(context, 1)
                    else updateUsbNotification.of(instance).invoke(1, context)
                    val configContextIndex = changeUsbConfig.self.parameterTypes.indexOf(classOf<Context>())
                    if (configContextIndex == 0) changeUsbConfig.of(instance).invoke(context, 1)
                    else changeUsbConfig.of(instance).invoke(1, context)
                    //跳过宿主 onUsbConnected 后续的弹窗/通知逻辑
                    result = null
                }
            }
            firstMethod { name = "updateUsbNotification" }.hook {
                before {
                    //通知刷新时清掉待弹窗标志位，避免后续再弹一次
                    firstFieldOrNull {
                        name { it.contains("NeedShowUsbDialog", true) }
                    }?.of(instance)?.set(false) ?: YLog.debug("$TAG NeedShowUsbDialog field not found")
                }
            }
        }
    }
}