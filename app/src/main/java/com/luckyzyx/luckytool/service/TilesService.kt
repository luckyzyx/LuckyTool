package com.luckyzyx.luckytool.service

import android.annotation.SuppressLint
import android.content.Intent
import android.os.IBinder
import android.os.ServiceManager
import android.telephony.TelephonyManager
import com.android.internal.telephony.ITelephony
import com.android.internal.telephony.RILConstants
import com.highcapable.kavaref.KavaRef.Companion.asResolver
import com.highcapable.kavaref.extension.classOf
import com.highcapable.yukihookapi.hook.log.YLog
import com.luckyzyx.luckytool.ITileServiceController
import com.luckyzyx.luckytool.hook.utils.IColorDisplayUtils
import com.luckyzyx.luckytool.service.base.BaseControllerService
import com.luckyzyx.luckytool.utils.A12
import com.luckyzyx.luckytool.utils.A17
import com.luckyzyx.luckytool.utils.LogUtils
import com.luckyzyx.luckytool.utils.SDK
import com.luckyzyx.luckytool.utils.replaceSpace
import com.oplus.miragewindow.OplusMirageOptions
import com.oplus.miragewindow.OplusMirageWindowManager
import com.topjohnwu.superuser.ShellUtils
import com.topjohnwu.superuser.ipc.RootService
import okhttp3.internal.toHexString
import java.io.BufferedReader
import java.io.File
import java.io.FileReader

/**
 * 磁贴控制器服务：在 root 进程中为各类快捷设置磁贴提供系统能力，包括暗色/极暗模式、5G 开关、
 * 全局 DC、Google 服务开关、高亮度模式、触控采样率、旁路供电以及幻影窗口模式。
 * 所有能力都按设备实际支持的节点/服务做兼容性探测，缺失时安全返回默认值。
 */
object TilesService : BaseControllerService<ITileServiceController>() {
    /** 日志 TAG */
    override val TAG = "TileService"

    /** RootService 实现类 */
    override var controllerService: Class<*> = classOf<TileControllerService>()

    /** 将 RootService 返回的 binder 转为 ITileServiceController */
    override fun getController(iBinder: IBinder?): ITileServiceController? {
        return ITileServiceController.Stub.asInterface(iBinder)
    }

    /**
     * RootService 侧实现：封装各磁贴所需的系统服务句柄、sysfs 节点与协议常量，
     * 并在 AIDL 接口中暴露检查、读取、写入三类操作。
     */
    @Suppress("ConstPropertyName", "PrivatePropertyName")
    class TileControllerService : RootService() {

        /** 本服务实例的日志 TAG */
        private val TAG = "TileControllerService"

        /** 各磁贴依赖的系统服务句柄、兼容参数与 sysfs 节点路径 */
        companion object {
            //DarkMode
            /** 暗色（极暗）模式控制器，来自 IColorDisplayUtils；懒加载，失败时由调用方 catch 兜底 */
            private val iColorDisplayManagerInternal by lazy {
                IColorDisplayUtils(null).getInstance()
            }

            //FiveG
            /** telephony 系统服务 binder；懒加载，可能为 null */
            private val telephonyService by lazy {
                ServiceManager.getService(TELEPHONY_SERVICE)
            }

            /** ITelephony 接口代理，基于 telephonyService 懒加载；服务缺失时为 null */
            private val iTelephony by lazy {
                ITelephony.Stub.asInterface(telephonyService)
            }

            /**
             * 指示用户请求允许的网络类型更改
             */
            @SuppressLint("InlinedApi")
            val reasonUser = TelephonyManager.ALLOWED_NETWORK_TYPES_REASON_USER

            /**
             * 网络类型位掩码，指示无线电技术 NR（新无线电）5G 的支持
             */
            @SuppressLint("InlinedApi")
            val bitMaskNR = TelephonyManager.NETWORK_TYPE_BITMASK_NR

            /**
             * 首选网络模式为 TD-SCDMA/LTE/GSM/WCDMA、CDMA 和 EvDo
             */
            val modeLTE = RILConstants.NETWORK_MODE_LTE_TDSCDMA_CDMA_EVDO_GSM_WCDMA

            /**
             * 首选网络模式是 NR 5G、LTE、TD-SCDMA、CDMA、EVDO、GSM 和 WCDMA
             */
            val modeNR = RILConstants.NETWORK_MODE_NR_LTE_TDSCDMA_CDMA_EVDO_GSM_WCDMA

            //GlobalDC
            /** OPPO 方案全局 DC 节点路径 */
            private const val oppoFileDir = "/sys/kernel/oppo_display/dimlayer_hbm"
            /** Oplus 方案全局 DC 节点路径 */
            private const val oplusFileDir = "/sys/kernel/oplus_display/dimlayer_hbm"
            /** OPPO 方案全局 DC 节点句柄，用于判断该方案是否存在并读写 */
            private val oppoFile = File(oppoFileDir)
            /** Oplus 方案全局 DC 节点句柄，用于判断该方案是否存在并读写 */
            private val oplusFile = File(oplusFileDir)

            //GoogleService
            //Source Settings OplusGoogleSettingsFragment
            /** 系统设置里控制 Google 基础服务开关的键名 */
            private const val key = "customize_control_cn_gms"

            //HighBrightness
            /** 高亮度模式（HBM）sysfs 节点路径 */
            private const val highBrightnessPath = "/sys/kernel/oplus_display/hbm"
            /** 高亮度模式节点句柄，用于判断存在性与读写开关值 */
            val highBrightnessFile = File(highBrightnessPath)

            //TouchPanel
            /** 触控采样率节点方案一：内核 game_switch_enable 节点 */
            private const val touchPanelDir = "/proc/touchpanel/game_switch_enable"
            /** 触控采样率方案二：touchHidlTest 可执行文件 */
            private const val touchHidlDir = "/odm/bin/touchHidlTest"
            /** 方案一节点句柄，用于存在性判断与直接读写 */
            private val touchPanel = File(touchPanelDir)
            /** 方案二可执行文件句柄，仅用于存在性判断 */
            private val touchHidl = File(touchHidlDir)
            /** 触控采样率实现方案：1=节点直写，2=通过 touchHidlTest 命令，0=都不支持 */
            private val touchProc = if (touchPanel.exists()) 1 else if (touchHidl.exists()) 2 else 0

            //            private const val askTouch = "/odm/bin/touchHidlTest -c ao 0 26"
            /** 读取触控采样率档位的命令前缀，结果第一列为十进制值 */
            private const val readTouch = "/odm/bin/touchHidlTest -c ro 0 26"
            /** 写入触控采样率档位的命令前缀，后接十六进制值 */
            private const val writeTouch = "/odm/bin/touchHidlTest -c wo 0 26"

            //BypassPower
            /** 旁路供电（MMI 充电使能）节点路径 */
            private const val bypassPowerPath =
                "/sys/devices/virtual/oplus_chg/battery/mmi_charging_enable"
            /** 旁路供电节点句柄，用于判断存在性与读写开关值 */
            val bypassPowerFile = File(bypassPowerPath)

        }

        /** 绑定 AIDL 接口，暴露各磁贴所需的检查、读取与写入方法 */
        override fun onBind(intent: Intent) = object : ITileServiceController.Stub() {
            /** 检查设备是否提供暗色（极暗）模式控制器；获取过程异常按不支持处理 */
            override fun checkDarkMode(): Boolean {
                return try {
                    iColorDisplayManagerInternal != null
                } catch (t: Throwable) {
                    LogUtils.d(TAG, "checkDarkMode", "$t", true)
                    false
                }
            }

            /** 读取暗色（极暗）模式是否开启；定位不到方法或调用异常时返回 false */
            override fun getDarkMode(): Boolean {
                return try {
                    val method = iColorDisplayManagerInternal?.asResolver()?.firstMethodOrNull {
                        name = "isReduceBrightColorsActivated"
                        emptyParameters()
                    }
                    // 宿主版本可能没有该方法，缺失时按关闭处理
                    if (method == null) {
                        YLog.debug("TileControllerService: isReduceBrightColorsActivated not found, skip")
                        return false
                    }
                    method.invoke<Boolean>() ?: false
                } catch (t: Throwable) {
                    LogUtils.d(TAG, "getDarkMode", "$t", true)
                    false
                }
            }

            /** 设置暗色（极暗）模式开关；定位不到方法时跳过，调用异常只记日志 */
            override fun setDarkMode(status: Boolean) {
                try {
                    val method = iColorDisplayManagerInternal?.asResolver()?.firstMethodOrNull {
                        name = "setReduceBrightColorsActivated"
                        parameters(Boolean::class)
                    }
                    if (method == null) {
                        YLog.debug("TileControllerService: setReduceBrightColorsActivated not found, skip")
                        return
                    }
                    method.invoke(status)
                } catch (t: Throwable) {
                    YLog.error("TileControllerService: setDarkMode failed", e = t)
                    LogUtils.d(TAG, "setDarkMode", "$t", true)
                }
            }

            /**
             * 探测 5G 开关能力：Android 12+ 用允许网络类型读写做一次原值回写，
             * Android 17 起 setAllowedNetworkTypesForReason 需要额外传入调用包名；
             * Android 12 以下用首选网络模式读写回写。任何异常均视为不兼容。
             */
            @SuppressLint("DeprecatedSinceApi", "NewApi")
            override fun checkCompatibility(subId: Int): Boolean {
                return try {
                    if (SDK >= A12) {
                        val types = iTelephony.getAllowedNetworkTypesForReason(subId, reasonUser)
                        if (SDK >= A17) iTelephony.setAllowedNetworkTypesForReason(
                            subId, reasonUser, types, "com.android.phone"
                        )
                        else iTelephony.setAllowedNetworkTypesForReason(subId, reasonUser, types)
                    } else {
                        // For Q and R.
                        val types = iTelephony.getPreferredNetworkType(subId)
                        iTelephony.setPreferredNetworkType(subId, types)
                    }
                } catch (t: Throwable) {
                    LogUtils.d(TAG, "checkCompatibility", "$t", true)
                    false
                }
            }

            /** 读取指定卡槽的 5G 开关状态；服务不可用或调用异常时返回 false */
            @SuppressLint("DeprecatedSinceApi")
            override fun getFiveGStatus(subId: Int): Boolean {
                return try {
                    if (SDK >= A12) {
                        // 允许网络类型掩码里包含 NR 位即视为 5G 开启
                        iTelephony.getAllowedNetworkTypesForReason(
                            subId, reasonUser
                        ) and bitMaskNR != 0L
                    } else {
                        // For Q and R.
                        iTelephony.getPreferredNetworkType(subId) == modeNR
                    }
                } catch (t: Throwable) {
                    LogUtils.d(TAG, "getFiveGStatus", "$t", true)
                    false
                }
            }

            /**
             * 设置指定卡槽的 5G 开关：Android 12+ 在保留其它网络类型的前提下置位/清空 NR 位，
             * Android 17 起附带调用包名；Android 12 以下在 LTE 与 NR 首选模式间切换。
             * 失败只记日志，不影响磁贴状态后续刷新。
             */
            @SuppressLint("DeprecatedSinceApi", "NewApi")
            override fun setFiveGStatus(subId: Int, enabled: Boolean) {
                try {
                    if (SDK >= A12) {
                        var curTypes = iTelephony.getAllowedNetworkTypesForReason(subId, reasonUser)
                        // 只改 NR 位，保留用户选择的其它网络类型
                        curTypes = if (enabled) curTypes or bitMaskNR
                        else curTypes and bitMaskNR.inv()
                        if (SDK >= A17) iTelephony.setAllowedNetworkTypesForReason(
                            subId, reasonUser, curTypes, "com.android.phone"
                        )
                        else iTelephony.setAllowedNetworkTypesForReason(subId, reasonUser, curTypes)
                    } else {
                        // For Q and R.
                        iTelephony.setPreferredNetworkType(subId, if (enabled) modeNR else modeLTE)
                    }
                } catch (t: Throwable) {
                    LogUtils.d(TAG, "setFiveGStatus", "$t", true)
                }
            }

            /** 检查设备是否存在全局 DC 节点（OPPO 或 Oplus 任一即可） */
            override fun checkGlobalDCMode(): Boolean {
                return try {
                    oppoFile.exists() || oplusFile.exists()
                } catch (t: Throwable) {
                    LogUtils.d(TAG, "checkGlobalDCMode", "$t", true)
                    false
                }
            }

            /** 读取全局 DC 开关：优先 OPPO 节点，其次 Oplus 节点；首字符 1 为开启，其余/异常为关闭 */
            override fun getGlobalDCMode(): Boolean {
                return try {
                    val file = (if (oppoFile.exists()) oppoFile
                    else if (oplusFile.exists()) oplusFile
                    else null) ?: return false
                    // 取首行去掉空格后的第一个字符判断开关；任何一项不符合都按关闭处理
                    val value = BufferedReader(FileReader(file)).use { it.readLine() }
                        ?.replaceSpace?.take(1)?.toIntOrNull()
                    when (value) {
                        0 -> false
                        1 -> true
                        else -> false
                    }
                } catch (t: Throwable) {
                    LogUtils.d(TAG, "getGlobalDCMode", "$t", true)
                    false
                }
            }

            /** 写入全局 DC 开关：优先 OPPO 节点，其次 Oplus 节点；节点不存在时跳过，写失败只记日志 */
            override fun setGlobalDCMode(status: Boolean) {
                try {
                    val file = (if (oppoFile.exists()) oppoFile
                    else if (oplusFile.exists()) oplusFile
                    else null) ?: return
                    file.writeText(if (status) "1" else "0")
                } catch (t: Throwable) {
                    LogUtils.d(TAG, "setGlobalDCMode", "$t", true)
                }
            }

            /** 读取 `customize_control_cn_gms` 系统设置是否为 1；命令失败或非数字时返回 false */
            override fun getGoogleStatus(): Boolean {
                return try {
                    val result = ShellUtils.fastCmd("settings get system $key")
                    LogUtils.d(TAG, "getGoogleStatus", "result -> $result")
                    result.toIntOrNull() == 1
                } catch (t: Exception) {
                    LogUtils.d(TAG, "getGoogleStatus", "$t", true)
                    false
                }
            }

            /** 写入 `customize_control_cn_gms` 系统设置；命令失败只记日志 */
            override fun setGoogleStatus(status: Boolean) {
                try {
                    val result = ShellUtils.fastCmdResult(
                        "settings put system $key ${if (status) 1 else 0}"
                    )
                    LogUtils.d(TAG, "setGoogleStatus", "$status -> $result")
                } catch (t: Exception) {
                    LogUtils.d(TAG, "setGoogleStatus", "$t", true)
                }
            }

            /** 检查设备是否存在高亮度模式节点（hbm） */
            override fun checkHighBrightnessMode(): Boolean {
                return try {
                    highBrightnessFile.exists()
                } catch (t: Throwable) {
                    LogUtils.e(TAG, "checkHighBrightnessMode", "$t", true)
                    false
                }
            }

            /** 读取高亮度模式开关：节点首行首字符 1 为开启，其余/异常为关闭 */
            override fun getHighBrightnessMode(): Boolean {
                return try {
                    val value = BufferedReader(FileReader(highBrightnessFile)).use { it.readLine() }
                        ?.replaceSpace?.take(1)?.toIntOrNull()
                    when (value) {
                        0 -> false
                        1 -> true
                        else -> false
                    }
                } catch (t: Throwable) {
                    LogUtils.e(TAG, "getHighBrightnessMode", "$t", true)
                    false
                }
            }

            /** 写入高亮度模式开关；节点不存在时跳过，写失败只记日志 */
            override fun setHighBrightnessMode(status: Boolean) {
                try {
                    if (highBrightnessFile.exists()) highBrightnessFile.writeText(if (status) "1" else "0")
                } catch (t: Throwable) {
                    LogUtils.e(TAG, "setHighBrightnessMode", "$t", true)
                }
            }

            /**
             * 检查触控采样率调节能力：方案一读取节点首行逗号前数字，方案二执行 touchHidlTest 读取；
             * 两者都不可用或读取失败时返回 false。
             */
            override fun checkTouchMode(): Boolean {
                return try {
                    when (touchProc) {
                        1 -> touchPanel.readText().substringBefore(",").toIntOrNull() != null
                        2 -> ShellUtils.fastCmd(readTouch).substringBefore(",")
                            .toIntOrNull() is Number

                        else -> false
                    }
                } catch (t: Throwable) {
                    LogUtils.e(TAG, "checkTouchMode", "$t", true)
                    false
                }
            }

            /** 读取当前触控采样率档位（十进制）；不支持或读取失败时返回 0 */
            override fun getTouchMode(): Int {
                return try {
                    when (touchProc) {
                        1 -> touchPanel.readText().substringBefore(",").toIntOrNull() ?: 0
                        2 -> ShellUtils.fastCmd(readTouch).substringBefore(",").toIntOrNull() ?: 0
                        else -> 0
                    }
                } catch (t: Throwable) {
                    LogUtils.e(TAG, "getTouchMode", "$t", true)
                    0
                }
            }

            /** 写入触控采样率档位：把十进制档位转成十六进制后写节点或传给 touchHidlTest；失败只记日志 */
            override fun setTouchMode(value: Int) {
                try {
                    val int16 = value.toHexString()
                    when (touchProc) {
                        1 -> touchPanel.writeText(int16)
                        2 -> ShellUtils.fastCmd("$writeTouch $int16")
                    }
                } catch (t: Throwable) {
                    LogUtils.e(TAG, "setTouchMode", "$t", true)
                }
            }

            /** 检查设备是否存在旁路供电节点 */
            override fun checkBypassMode(): Boolean {
                return try {
                    bypassPowerFile.exists()
                } catch (t: Throwable) {
                    LogUtils.e(TAG, "checkBypassMode", "$t", true)
                    false
                }
            }

            /** 读取旁路供电开关：节点值为 0 表示开启旁路（停止充电），1 表示正常充电；异常返回 false */
            override fun getBypassMode(): Boolean {
                return try {
                    val value = BufferedReader(FileReader(bypassPowerFile)).use { it.readLine() }
                        ?.replaceSpace?.take(1)?.toIntOrNull()
                    when (value) {
                        1 -> false
                        0 -> true
                        else -> false
                    }
                } catch (t: Throwable) {
                    LogUtils.e(TAG, "getBypassMode", "$t", true)
                    false
                }
            }

            /** 写入旁路供电开关：开启时写 0（禁止充电），关闭时写 1；节点不存在时跳过，失败只记日志 */
            override fun setBypassMode(status: Boolean) {
                try {
                    if (bypassPowerFile.exists()) bypassPowerFile.writeText(if (status) "0" else "1")
                } catch (t: Throwable) {
                    LogUtils.e(TAG, "setBypassMode", "$t", true)
                }
            }

            /** 启动幻影窗口（后台串流）模式，返回结果码；宿主不支持或调用异常时返回 -1 */
            override fun startMirageWindowMode(): Int {
                return try {
                    val makeBasic = OplusMirageOptions.makeBackgroundStreamModeOptions()
                    OplusMirageWindowManager.getInstance().startMirageWindowMode(
                        null, makeBasic.toBundle()
                    )
                } catch (t: Throwable) {
                    LogUtils.e(TAG, "startMirageWindowMode", "$t", true)
                    -1
                }
            }
        }
    }
}