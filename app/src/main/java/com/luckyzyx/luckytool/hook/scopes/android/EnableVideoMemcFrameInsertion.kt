package com.luckyzyx.luckytool.hook.scopes.android

import android.util.ArraySet
import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.kavaref.extension.VariousClass
import com.highcapable.yukihookapi.extension.kavaref.hook
import com.highcapable.yukihookapi.extension.kavaref.toClass
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.luckyzyx.luckytool.data.MemcConfigActivity
import com.luckyzyx.luckytool.data.MemcConfigPackage
import com.luckyzyx.luckytool.utils.ModulePrefs
import com.luckyzyx.luckytool.utils.getOSVersionCode
import com.luckyzyx.luckytool.utils.safeOfNull
import kotlinx.serialization.json.Json

/**
 * 为指定应用开启视频 MEMC 插帧与 SDR 转 HDR。
 * 运行在 system_server 的显示服务中：读取模块配置的应用包名与 Activity 列表，
 * 在 OplusMemcHelper 初始化后填入配置，并在宿主读取各配置表时用模块数据替换返回值。
 */
object EnableVideoMemcFrameInsertion : YukiBaseHooker() {

    /** 解析后的包级配置缓存，init 时从 prefs 重建 */
    private val allConfigPackages = ArrayList<MemcConfigPackage>()
    /** 解析后的 Activity 级配置缓存，init 时从 prefs 重建 */
    private val allConfigActivitys = ArrayList<MemcConfigActivity>()

    /** 传给宿主的应用包名列表，init 时由包级配置生成 */
    private val configAppList = java.util.ArrayList<String>()
    /** 包名到屏幕刷新率的映射，init 时由包级配置生成 */
    private val appScreenRate = HashMap<String, String>()
    /** 包名到 SDR 转 HDR 命令的映射，init 时由包级配置生成 */
    private val sdr2hdrCommand = HashMap<String, String>()
    /** 传给宿主的 Activity 列表，init 时由 Activity 级配置生成 */
    private val configActivityList = java.util.ArrayList<String>()
    /** “包名/Activity”到 MEMC 命令的映射，init 时由 Activity 级配置生成 */
    private val configMemcCommand = HashMap<String, String>()

    /** 读取模块配置并拦截 OplusMemcHelper 的初始化与各配置表读取方法。 */
    override fun onHook() {
        //ColorOS 12 之前没有这套 MEMC 配置接口，直接跳过
        if (getOSVersionCode < 26) return
        val isEnable = preferences(ModulePrefs).getBoolean("enable_video_memc_frame_insertion", false)
        val configPackages =
            preferences(ModulePrefs).getStringSet("memc_config_package_list", ArraySet())
        val configActivitys =
            preferences(ModulePrefs).getStringSet("memc_config_activity_list", ArraySet())

        //Source OplusMemcHelper
        VariousClass(
            "com.android.server.display.memc.OplusMemcHelper", //C14
            "com.android.server.display.feature.vrr.memc.OplusMemcHelper" //C16
        ).toClass().resolve().apply {
            //宿主初始化完成后用模块配置重建内部列表
            firstMethod { name = "init" }.hook {
                after {
                    if (!isEnable) return@after
                    init(configPackages, configActivitys)
                }
            }
            //以下读取接口：开关开启且模块配置非空时才替换宿主返回值，避免清空宿主自带配置
            firstMethod { name = "getConfigAppList" }.hook {
                after {
                    if (!isEnable || configAppList.isEmpty()) return@after
                    result = configAppList
                }
            }
            firstMethod { name = "getAppScreenRateMap" }.hook {
                after {
                    if (!isEnable || appScreenRate.isEmpty()) return@after
                    result = appScreenRate
                }
            }
            firstMethod { name = "getSdr2hdrCommandMap" }.hook {
                after {
                    if (!isEnable || sdr2hdrCommand.isEmpty()) return@after
                    result = sdr2hdrCommand
                }
            }
            firstMethod { name = "getConfigActivityList" }.hook {
                after {
                    if (!isEnable || configActivityList.isEmpty()) return@after
                    result = configActivityList
                }
            }
            firstMethod { name = "getMemcCommandMap" }.hook {
                after {
                    if (!isEnable || configMemcCommand.isEmpty()) return@after
                    result = configMemcCommand
                }
            }
        }
    }

    /**
     * 解析模块保存的 JSON 配置并重建各配置列表与映射。
     * 解析失败的条目跳过；重建前清空所有缓存，保证宿主每次拿到的是当前配置快照。
     */
    fun init(configPackages: Set<String>, configActivitys: Set<String>) {
        allConfigPackages.clear()
        allConfigActivitys.clear()
        configPackages.forEach {
            val configPackageInfo = safeOfNull {
                Json.decodeFromString<MemcConfigPackage>(it)
            }
            //损坏的 JSON 项直接丢弃
            if (configPackageInfo != null) allConfigPackages.add(configPackageInfo)
        }
        configActivitys.forEach {
            val configActivityInfo = safeOfNull {
                Json.decodeFromString<MemcConfigActivity>(it)
            }
            if (configActivityInfo != null) allConfigActivitys.add(configActivityInfo)
        }

        configAppList.clear()
        appScreenRate.clear()
        sdr2hdrCommand.clear()
        configActivityList.clear()
        configMemcCommand.clear()

        allConfigPackages.forEach {
            configAppList.add(it.packName)
            appScreenRate[it.packName] = it.rate
            sdr2hdrCommand[it.packName] = it.type
        }
        allConfigActivitys.forEach {
            configActivityList.add(it.activity)
            //Activity 命令以“包名/Activity”作为唯一键
            configMemcCommand["${it.packName}/${it.activity}"] = it.type
        }
    }
}