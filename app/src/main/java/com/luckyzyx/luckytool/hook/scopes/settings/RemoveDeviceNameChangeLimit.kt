package com.luckyzyx.luckytool.hook.scopes.settings

import com.highcapable.kavaref.KavaRef.Companion.asResolver
import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.yukihookapi.extension.kavaref.hook
import com.highcapable.yukihookapi.extension.kavaref.intercept
import com.highcapable.yukihookapi.extension.kavaref.toClass
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.highcapable.yukihookapi.hook.log.YLog

/**
 * 解除设备名称修改的校验限制，运行在设置进程。
 * 拦截手机名/无线设备名校验入口：直接调用成功回调并跳过原校验；同时关闭设备信息工具的校验条件判断。
 * 运行期找不到成功回调时记录日志并退回宿主原校验，避免跳过校验后调用方等不到结果。
 */
object RemoveDeviceNameChangeLimit : YukiBaseHooker() {
    /** 安装 hook：接管设备名校验入口并关闭校验条件查询 */
    override fun onHook() {
        //Source PhoneNameSettingsActivity -> AlertDialog

        //Source PhoneNameVerifyUtil
        "com.oplus.settings.feature.deviceinfo.aboutphone.PhoneNameVerifyUtil".toClass().resolve()
            .apply {
                firstMethod { name = "activeVerifyPhoneName" }.hook {
                    before {
                        val callback = lastArg().get() ?: return@before
                        // 运行期按实例取回调方法，缺失时放行原校验
                        val onSuccess = callback.asResolver().firstMethodOrNull { name = "onSuccess" }
                            ?: run {
                                YLog.error("RemoveDeviceNameChangeLimit 未找到 onSuccess 回调")
                                return@before
                            }
                        onSuccess.invoke(null)
                        result = null // 跳过原校验流程
                    }
                }
                firstMethod { name = "timeScheduleVerifyPhoneName" }.intercept { null } // 直接跳过定时校验
            }

        //Source WirelessDeviceVerifyUtils
        "com.oplus.settings.utils.WirelessDeviceVerifyUtils".toClass().resolve().apply {
            firstMethod { name = "activeVerifyPhoneName" }.hook {
                before {
                    val callback = lastArg().get() ?: return@before
                    val onSuccess = callback.asResolver().firstMethodOrNull { name = "onSuccess" }
                        ?: run {
                            YLog.error("RemoveDeviceNameChangeLimit 未找到 onSuccess 回调")
                            return@before
                        }
                    onSuccess.invoke(null)
                    result = null // 跳过原校验流程
                }
            }
        }

        //Source OplusDeviceInfoUtils
        "com.oplus.settings.utils.OplusDeviceInfoUtils".toClass().resolve().apply {
            firstMethod { name = "getVerifyNameCondition" }.intercept { false } // 校验条件恒为 false
        }
    }
}