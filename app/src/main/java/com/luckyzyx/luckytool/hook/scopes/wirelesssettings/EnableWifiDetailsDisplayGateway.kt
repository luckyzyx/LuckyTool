package com.luckyzyx.luckytool.hook.scopes.wirelesssettings

import android.annotation.SuppressLint
import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.wifi.WifiManager
import com.highcapable.kavaref.KavaRef.Companion.asResolver
import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.kavaref.extension.classOf
import com.highcapable.yukihookapi.extension.kavaref.hook
import com.highcapable.yukihookapi.extension.kavaref.toClass
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.highcapable.yukihookapi.hook.log.YLog
import com.luckyzyx.luckytool.hook.utils.preferences.PreferenceReflections
import com.luckyzyx.luckytool.utils.DexkitUtils.checkDataList
import com.luckyzyx.luckytool.utils.formatStringAuto
import org.luckypray.dexkit.DexKitBridge
import java.net.Inet4Address
import java.net.Inet6Address

/**
 * 在 WiFi 详情页的 IP 地址摘要下追加默认网关（设置进程）。
 *
 * 通过 DexKit 定位 WifiAddressController 的 updateIpInfo 方法，在其执行后读取当前
 * 网络的路由表，把 IPv4/IPv6 默认网关追加到对应偏好项 summary；定位失败或运行期
 * 宿主方法缺失时保留原摘要，不影响设置页显示。
 */
class EnableWifiDetailsDisplayGateway(val dexKitBridge: DexKitBridge) : YukiBaseHooker() {

    /** 日志与常量定义。 */
    companion object {
        /** 日志前缀。 */
        private const val TAG = "EnableWifiDetailsDisplayGateway"
    }

    /** 通过 DexKit 定位宿主类与方法，并安装 updateIpInfo 执行后的网关补充逻辑。 */
    override fun onHook() {
        //Source WifiAddressController
        dexKitBridge.findClass {
            matcher {
                methods {
                    add { name("displayPreference") }
                    add { name("onPause") }
                    add { name("onResume") }
                }
                usingStrings("WifiAddressController")
            }
        }.apply {
            checkDataList("WifiAddressController")
            findMethod {
                matcher {
                    paramCount(0)
                    usingStrings("updateIpInfo")
                }
            }.apply {
                checkDataList("updateIpInfo")
                // 多结果无法确定目标方法，记录日志后跳过，保留宿主原摘要
                val methodData = singleOrNull()
                if (methodData == null) {
                    YLog.warn("$TAG updateIpInfo not found")
                    return@apply
                }
                methodData.className.toClass().resolve().apply {
                    firstMethod {
                        name = methodData.methodName
                        emptyParameters()
                    }.hook {
                        after {
                            // 运行期宿主对象或系统服务异常不能抛回设置进程
                            runCatching {
                                val context = firstFieldOrNull { type = Context::class }
                                    ?.of(instance)?.get<Context>() ?: return@after
                                val preferenceScreen = firstFieldOrNull {
                                    type = "androidx.preference.PreferenceScreen"
                                    superclass()
                                }?.of(instance)?.get() ?: return@after

                                val connectivityManager =
                                    context.getSystemService(classOf<ConnectivityManager>())
                                        ?: return@after
                                val wifiManager =
                                    context.applicationContext?.getSystemService(classOf<WifiManager>())
                                        ?: return@after

                                val currentNetwork = wifiManager.asResolver().firstMethodOrNull {
                                    name = "getCurrentNetwork"
                                    emptyParameters()
                                    returnType = classOf<Network>()
                                }?.invoke<Network>() ?: run {
                                    YLog.debug("$TAG WifiManager.getCurrentNetwork not available")
                                    return@after
                                }

                                @SuppressLint("MissingPermission")
                                val linkProperties =
                                    connectivityManager.getLinkProperties(currentNetwork)
                                        ?: return@after

                                var ipv4Gateway = ""
                                var ipv6Gateway = ""

                                // 只取默认路由的网关，按地址族分别记录 IPv4 与 IPv6 网关
                                linkProperties.routes.forEachIndexed { _, routeInfo ->
                                    if (routeInfo.isDefaultRoute) {
                                        val gateway = routeInfo.gateway ?: return@forEachIndexed
                                        val hostAddress =
                                            gateway.hostAddress ?: return@forEachIndexed
                                        if (routeInfo.destination.address is Inet4Address) {
                                            ipv4Gateway = hostAddress
                                        }
                                        if (routeInfo.destination.address is Inet6Address) {
                                            ipv6Gateway = hostAddress
                                        }
                                    }
                                }

                                val ipv4 = PreferenceReflections.findPreference(
                                    preferenceScreen, "current_ipv4_address"
                                ) ?: return@after
                                if (PreferenceReflections.isVisible(ipv4)) {
                                    val summary = PreferenceReflections.getSummary(ipv4)
                                    PreferenceReflections.setSummary(
                                        ipv4, formatStringAuto(
                                            arrayListOf(summary, "", ipv4Gateway), "\n"
                                        )
                                    )
                                }

                                val ipv6 = PreferenceReflections.findPreference(
                                    preferenceScreen, "current_ipv6_address"
                                ) ?: return@after
                                if (PreferenceReflections.isVisible(ipv6)) {
                                    val summary = PreferenceReflections.getSummary(ipv6)
                                    PreferenceReflections.setSummary(
                                        ipv6, formatStringAuto(
                                            arrayListOf(summary, "", ipv6Gateway), "\n"
                                        )
                                    )
                                }
                            }.onFailure {
                                YLog.error("$TAG add gateway summary failed", it)
                            }
                        }
                    }
                }
            }
        }
    }
}