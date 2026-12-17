package com.luckyzyx.luckytool.hook.scopes.android

import android.os.Message
import android.util.ArraySet
import com.android.internal.os.SystemServerClassLoaderFactory
import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.kavaref.extension.ArrayClass
import com.highcapable.kavaref.extension.VariousClass
import com.highcapable.kavaref.extension.classOf
import com.highcapable.yukihookapi.extension.kavaref.hook
import com.highcapable.yukihookapi.extension.kavaref.intercept
import com.highcapable.yukihookapi.extension.kavaref.toClass
import com.highcapable.yukihookapi.extension.kavaref.toClassOrNull
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.highcapable.yukihookapi.hook.log.YLog
import com.luckyzyx.luckytool.utils.ModulePrefs

/**
 * ColorOS 的 Wi-Fi 服务（oplus-wifi-service）相关控制。
 * 运行在 system_server：该服务自 C17 起被 APK 化，由独立 ClassLoader 加载，因此这里先拦截系统启动服务的入口
 * 取得其真实 ClassLoader，再在其上安装热点通知与 SLA 白名单相关子 hooker；若模块加载晚于服务启动，
 * 则从系统 ClassLoader 工厂缓存中复用已有 loader。
 */
object HookOplusWifiService : YukiBaseHooker() {

    //C17 起 oplus-wifi-service 被 APK 化，设备上的实际路径/后缀可能变化，
    //缓存查找按路径关键字匹配，避免与系统真实使用的 loader 分裂
    /** 缓存中的 Wi-Fi 服务路径关键字，用于匹配对应的 ClassLoader */
    private const val OPLUS_WIFI_SERVICE_PATH_FLAG = "oplus-wifi-service"
    /** Wi-Fi 服务启动类的包名前缀，用于识别 startServiceFromJar 启动的服务 */
    private const val OPLUS_WIFI_SERVICE_CLASS_FLAG = "com.oplus.server.wifi"

    /** 是否已经安装过 Wi-Fi 服务子 hooker；在第一次拿到真实 loader 后置位，防止重复加载 */
    @Volatile
    private var hooksApplied = false

    /** 先拦截系统启动 Wi-Fi 服务的入口获取真实 loader，再尝试从已创建的缓存中复用。 */
    override fun onHook() {
        //1. 等系统启动 wifi 服务时，从 startServiceFromJar 返回的实例上拿真实 loader
        hookStartServiceFromJar()
        //2. 若系统已创建过 loader（模块 hook 晚于系统启动），直接从工厂缓存复用
        findLoaderFromCache()?.let { applyHooks(it) }
    }

    /**
     * 拦截 SystemServiceManager.startServiceFromJar，在 Wi-Fi 服务启动返回实例后取出其 ClassLoader 并接入 hook。
     * 不 hook getOrCreateClassLoader：它是启动期热路径（每个 jar 各调一次），
     * 改为 hook 低频的 startServiceFromJar，返回实例的 classLoader 即系统真实使用的 loader。
     */
    private fun hookStartServiceFromJar() {
        try {
            //Source SystemServiceManager
            "com.android.server.SystemServiceManager".toClass().resolve()
                .firstMethod { name = "startServiceFromJar"; parameterCount(2) }.hook {
                    after {
                        //运行期回调内的异常不能逃逸到宿主线程
                        runCatching {
                            val className = firstArg().get<String>() ?: return@runCatching
                            if (!className.contains(OPLUS_WIFI_SERVICE_CLASS_FLAG)) return@runCatching
                            val service = result<Any>() ?: return@runCatching
                            val classLoader = service.javaClass.classLoader ?: return@runCatching
                            applyHooks(classLoader)
                        }.onFailure {
                            YLog.error("HookOplusWifiService: startServiceFromJar callback failed", it)
                        }
                    }
                }
        } catch (t: Throwable) {
            YLog.error("Hook SystemServiceManager.startServiceFromJar Error!", t)
        }
    }

    /**
     * 从 SystemServerClassLoaderFactory 的已加载路径缓存中查找 Wi-Fi 服务对应的 ClassLoader。
     * 模块 hook 晚于服务启动时系统已经创建过 loader，此时直接复用缓存，避免与系统实际使用的 loader 分裂。
     */
    private fun findLoaderFromCache(): ClassLoader? {
        return try {
            val cache = classOf<SystemServerClassLoaderFactory>().resolve()
                .firstFieldOrNull { name = "sLoadedPaths" }?.get<Map<*, *>>()
                ?: run {
                    YLog.debug("HookOplusWifiService: sLoadedPaths not found")
                    return null
                }
            cache.entries.firstOrNull { (k, _) ->
                k is String && k.contains(OPLUS_WIFI_SERVICE_PATH_FLAG)
            }?.value as? ClassLoader
        } catch (t: Throwable) {
            YLog.debug("find oplus wifi service classloader from cache error", t)
            null
        }
    }

    /**
     * 在拿到 Wi-Fi 服务真实 ClassLoader 后加载对应子 hooker。
     * 双重检查保证只执行一次，避免服务重启或重复回调时重复安装 hook。
     */
    private fun applyHooks(loader: ClassLoader) {
        if (hooksApplied) return
        synchronized(HookOplusWifiService) {
            if (hooksApplied) return
            hooksApplied = true
        }
        //Source_ext oplus-wifi-service OplusTetheringNotification showSoftapEnabledDurationNotification
        //Channel DurationNotification -> Notification id -> 4
        if (preferences(ModulePrefs).getBoolean(
                "remove_hotspot_power_consumption_notification",
                false
            )
        ) {
            loadHooker(HookOplusSoftAp(loader))
        }
        //Source_ext oplus-wifi-service OplusWifiRomUpdateHelper getSlaWhiteListApps
        loadHooker(HookSlaAppList(loader))
    }

    /**
     * 热点相关控制：移除热点功耗时长通知。
     * 按系统版本分别拦截旧版 SoftapStatistics 的计时入口与新版 SoftapHandler 的通知消息，
     * 版本不匹配导致类或方法缺失时只记日志并跳过。
     */
    class HookOplusSoftAp(
        /** 宿主 Wi-Fi 服务实际使用的 ClassLoader，由外层解析后传入 */
        val classLoader: ClassLoader?
    ) : YukiBaseHooker() {

        /** 依次尝试旧版计时入口与新版 SoftapHandler 拦截点，缺失的版本直接跳过。 */
        override fun onHook() {
            //C13-C15：startSoftapEnableTimer 触发热点启用时长统计
            val startTimer = "com.oplus.server.wifi.hotspot.OplusSoftapStatistics"
                .toClassOrNull(classLoader)?.resolve()
                ?.firstMethodOrNull { name = "startSoftapEnableTimer" }
            if (startTimer != null) {
                //跳过原方法，不再启动热点启用时长统计
                startTimer.intercept { null }
            } else {
                YLog.debug("HookOplusSoftAp: startSoftapEnableTimer not found on this version")
            }
            //C17：逻辑并入 SoftapHandler.handleMessage，what==1 时发送热点时长通知
            val handleMessage = "com.oplus.server.wifi.hotspot.OplusSoftapStatistics\$SoftapHandler"
                .toClassOrNull(classLoader)?.resolve()
                ?.firstMethodOrNull { name = "handleMessage" }
            if (handleMessage != null) {
                handleMessage.hook {
                    before {
                        val msg = firstArg().get<Message>()
                        //what==1 表示热点启用时长通知消息，跳过原处理即不发送该通知
                        if (msg?.what == 1) result = null
                    }
                }
            } else {
                YLog.debug("HookOplusSoftAp: SoftapHandler.handleMessage not found on this version")
            }
        }
    }

    /**
     * Wi-Fi SLA 应用名单控制。
     * 按模块配置的模式把白名单/游戏白名单追加到或替换为宿主返回的列表，并可清空宿主返回的 SLA 黑名单；
     * 配置在 onHook 时读取，随后由 dataChannel 实时更新。
     */
    class HookSlaAppList(
        /** 宿主 Wi-Fi 服务实际使用的 ClassLoader，由外层解析后传入 */
        val classLoader: ClassLoader?
    ) : YukiBaseHooker() {

        /** 普通应用 SLA 白名单在 prefs 中的键 */
        private val whitelistKey = "custom_wlan_sla_whitelist"
        /** 游戏 SLA 白名单在 prefs 中的键 */
        private val gameWhitelistKey = "custom_wlan_sla_game_whitelist"

        /** 白名单模式："0" 关闭，"1" 追加，"2" 替换；onHook 时读取并由 dataChannel 更新 */
        var mode = "0"
        /** 是否清空宿主的 SLA 黑名单，onHook 时读取并由 dataChannel 更新 */
        var rmBlack = false
        /** 当前生效的普通应用 SLA 白名单，initData 时重建并由 dataChannel 更新 */
        val whitelist = ArraySet<String>()
        /** 当前生效的游戏 SLA 白名单，initData 时重建并由 dataChannel 更新 */
        val gameWhitelist = ArraySet<String>()

        /** 读取模式、黑名单开关与两份白名单，并监听各自的配置变化实时刷新内存副本。 */
        private fun initData() {
            mode = preferences(ModulePrefs).getString("set_wlan_sla_whitelist_mode", "0")
            dataChannel.wait<String>("set_wlan_sla_whitelist_mode") {
                mode = it
                YLog.debug("update oplus wifi configs status -> $it")
            }
            rmBlack = preferences(ModulePrefs).getBoolean("remove_wlan_sla_blacklist", false)
            dataChannel.wait<Boolean>("remove_wlan_sla_blacklist") { rmBlack = it }

            whitelist.clear()
            whitelist.addAll(preferences(ModulePrefs).getStringSet(whitelistKey, ArraySet()))
            dataChannel.wait(whitelistKey) {
                val new = preferences(ModulePrefs).getStringSet(whitelistKey, ArraySet())
                YLog.debug("update oplus wifi whitelist configs -> ${whitelist.size} | ${new.size}")
                whitelist.clear()
                whitelist.addAll(new)
            }

            gameWhitelist.clear()
            gameWhitelist.addAll(
                preferences(ModulePrefs).getStringSet(
                    gameWhitelistKey,
                    ArraySet()
                )
            )
            dataChannel.wait(gameWhitelistKey) {
                val new = preferences(ModulePrefs).getStringSet(gameWhitelistKey, ArraySet())
                YLog.debug("update oplus wifi game whitelist configs -> ${gameWhitelist.size} | ${new.size}")
                gameWhitelist.clear()
                gameWhitelist.addAll(new)
            }
            YLog.debug("init oplus wifi configs success -> ${whitelist.size} | ${gameWhitelist.size}")
        }

        /** 初始化配置，模式为关闭时直接返回；否则拦截 OplusSlaApps 的白名单与黑名单接口。 */
        override fun onHook() {
            initData()

            //模式 0 表示不做任何名单干预
            if (mode == "0") return

            //Source OplusSlaApps
            VariousClass(
                "com.oplus.server.wifi.OplusSlaApps", //C13
                "com.oplus.server.wifi.sla.OplusSlaApps" //C14 C15 C17
            ).toClass(classLoader).resolve().apply {
                firstMethod {
                    name = "getSlaWhiteListAppsFromRus"
                    returnType = ArrayClass(classOf<String>())
                }.hook {
                    after {
                        if (mode == "0") return@after
                        val res = result<Array<String>>() ?: return@after
                        result = when (mode) {
                            //追加模式：保留宿主名单，并补入模块配置里尚未存在的包名
                            "1" -> res.toMutableList().apply {
                                whitelist.forEachIndexed { _, new ->
                                    if (!contains(new)) add(new)
                                }
                            }.toTypedArray()
                            //替换模式：完全使用模块配置的名单
                            "2" -> whitelist.toTypedArray()
                            else -> return@after
                        }
                    }
                }
                firstMethod {
                    name = "getSlaGameAppsFromRus"
                    returnType = ArrayClass(classOf<String>())
                }.hook {
                    after {
                        if (mode == "0") return@after
                        val res = result<Array<String>>() ?: return@after
                        result = when (mode) {
                            "1" -> res.toMutableList().apply {
                                gameWhitelist.forEachIndexed { _, new ->
                                    if (!contains(new)) add(new)
                                }
                            }.toTypedArray()

                            "2" -> gameWhitelist.toTypedArray()
                            else -> return@after
                        }
                    }
                }
                firstMethod { name = "getSlaBlackListAppsFromRus" }.hook {
                    before {
                        if (mode == "0") return@before
                        //开启移除黑名单时置空结果跳过原方法，宿主将拿到空黑名单
                        if (rmBlack) result = null
                    }
                }
            }
        }
    }
}