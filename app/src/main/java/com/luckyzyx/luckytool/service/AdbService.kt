package com.luckyzyx.luckytool.service

import android.content.Intent
import android.os.IBinder
import android.os.SystemProperties
import com.highcapable.kavaref.extension.classOf
import com.luckyzyx.luckytool.IAdbDebugController
import com.luckyzyx.luckytool.service.base.BaseControllerService
import com.luckyzyx.luckytool.utils.LogUtils
import com.topjohnwu.superuser.ShellUtils
import com.topjohnwu.superuser.ipc.RootService
import java.net.Inet4Address
import java.net.NetworkInterface

/**
 * ADB 调试控制器服务：在 root 进程中读写 `service.adb.tcp.port` 属性、重启 adbd 并查询 wlan0 的 IPv4 地址，
 * 供远程 ADB 磁贴使用。
 */
object AdbService : BaseControllerService<IAdbDebugController>() {
    /** 日志 TAG */
    override val TAG = "AdbService"
    /** RootService 实现类 */
    override var controllerService: Class<*> = classOf<AdbControllerService>()

    /** 将 RootService 返回的 binder 转为 IAdbDebugController */
    override fun getController(iBinder: IBinder?): IAdbDebugController? {
        return IAdbDebugController.Stub.asInterface(iBinder)
    }

    /** RootService 侧实现：通过系统属性与 shell 命令控制网络 ADB 调试 */
    @Suppress("PrivatePropertyName")
    class AdbControllerService : RootService() {
        /** 本服务实例的日志 TAG */
        private val TAG = "AdbControllerService"

        /** 绑定 AIDL 接口，暴露端口读写、IP 查询与 adbd 重启能力 */
        override fun onBind(intent: Intent) = object : IAdbDebugController.Stub() {
            /** 读取 `service.adb.tcp.port`，未配置或格式异常时返回 0 表示未开启 */
            override fun getAdbPort(): Int {
                val port = SystemProperties.get("service.adb.tcp.port")
                return if (port.isNullOrBlank()) 0 else port.toIntOrNull() ?: 0
            }

            /** 写入 `service.adb.tcp.port`，传 0 时写入空串以清除网络 ADB 端口 */
            override fun setAdbPort(port: Int) {
                SystemProperties.set(
                    "service.adb.tcp.port", (if (port == 0) "" else port).toString()
                )
            }

            /** 查询 wlan0 的 IPv4 地址；查不到时返回占位串 "IP" */
            override fun getWifiIP(): String {
                return getIpAddress("wlan0") ?: "IP"
            }

            /** 依次停止、强杀并重新启动 adbd，使新端口生效；命令失败只记日志不向外抛异常 */
            override fun restartAdb() {
                runCatching {
                    val commands = arrayOf("stop adbd", "killall -9 adbd 2>/dev/null", "start adbd")
                    ShellUtils.fastCmd(*commands)
                }.onFailure { LogUtils.e(TAG, "restartAdb", "$it", true) }
            }

            /** 遍历网卡查找指定名称（忽略大小写）下的首个非回环 IPv4 地址；网卡枚举失败返回 null */
            fun getIpAddress(networkName: String): String? {
                try {
                    val networkInterfaces = NetworkInterface.getNetworkInterfaces()
                    while (networkInterfaces.hasMoreElements()) {
                        val element = networkInterfaces.nextElement()
                        if (!networkName.equals(element.name, true)) continue
                        val addresses = element.inetAddresses
                        while (addresses.hasMoreElements()) {
                            val address = addresses.nextElement()
                            if (address is Inet4Address && !address.isLoopbackAddress()) {
                                return address.hostAddress
                            }
                        }
                    }
                } catch (e: Exception) {
                    LogUtils.e(TAG, "getIpAddress", "$e", true)
                    return null
                }
                return null
            }
        }
    }
}