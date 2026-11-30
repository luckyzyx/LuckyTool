package com.luckyzyx.luckytool.hook.scopes.systemui

import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.kavaref.extension.VariousClass
import com.highcapable.yukihookapi.extension.kavaref.hook
import com.highcapable.yukihookapi.extension.kavaref.toClass
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.luckyzyx.luckytool.utils.ModulePrefs
import com.luckyzyx.luckytool.utils.getOSVersionCode
import org.lsposed.lsparanoid.Obfuscate

@Obfuscate
object RemoveStatusBarBottomNetworkWarn : YukiBaseHooker() {
    override fun onHook() {
        val osCode = getOSVersionCode
        when {
            osCode >= 37 -> loadHooker(StatusBarBottomNetworkWarnC17)
            osCode >= 34 -> loadHooker(StatusBarBottomNetworkWarn)
            else -> loadHooker(StatusBarBottomNetworkWarnOld)
        }
    }

    @Obfuscate
    object StatusBarBottomNetworkWarn : YukiBaseHooker() {
        override fun onHook() {
            var removeMode = preferences(ModulePrefs).getString("remove_control_center_networkwarn", "0")
            dataChannel.wait<String>("remove_control_center_networkwarn") { removeMode = it }

            //Source OplusQSSecurityController
            "com.oplus.systemui.qs.policy.OplusQSSecurityController".toClass().resolve().apply {
                firstMethod { name = "showDeviceMonitoringDialog" }.hook {
                    if (removeMode == "1" || removeMode == "2") intercept()
                }
                firstMethod { name = "handleRefreshState" }.hook {
                    if (removeMode == "2") intercept()
                }
            }
        }
    }

    @Obfuscate
    object StatusBarBottomNetworkWarnC17 : YukiBaseHooker() {
        override fun onHook() {
            var removeMode = preferences(ModulePrefs).getString("remove_control_center_networkwarn", "0")
            dataChannel.wait<String>("remove_control_center_networkwarn") { removeMode = it }

            //弹窗唯一入口：底部文案点击与开机广播都会走它，拦下后不再构建设备监控对话框
            "com.oplus.systemui.qs.policy.OplusQSSecurityViewInteractor".toClass().resolve().apply {
                firstMethod { name = "showSecurityDialog" }.hook {
                    if (removeMode == "1" || removeMode == "2") intercept()
                }
            }
            //底部文案的可见性只由这个收集器写入，拦下后 qs_footer_security 一直是布局里的 GONE
            "com.oplus.systemui.qs.OplusQSBottomViewController".toClass().resolve().apply {
                firstMethod { name = "collectSecurityVisible" }.hook {
                    if (removeMode == "2") intercept()
                }
            }
        }
    }

    @Obfuscate
    object StatusBarBottomNetworkWarnOld : YukiBaseHooker() {
        override fun onHook() {
            var removeMode = preferences(ModulePrefs).getString("remove_control_center_networkwarn", "0")
            dataChannel.wait<String>("remove_control_center_networkwarn") { removeMode = it }

            //Source OplusQSSecurityText
            VariousClass(
                "com.oplusos.systemui.qs.widget.OplusQSSecurityText", //C13
                "com.oplus.systemui.qs.widget.OplusQSSecurityText" //C14
            ).toClass().resolve().apply {
                firstMethod { name = "handleClick" }.hook {
                    if (removeMode == "1" || removeMode == "2") intercept()
                }
                firstMethod { name = "handleRefreshState" }.hook {
                    if (removeMode == "2") intercept()
                }
            }
        }
    }
}