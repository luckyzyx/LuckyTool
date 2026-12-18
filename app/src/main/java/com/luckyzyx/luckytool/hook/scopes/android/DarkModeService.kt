package com.luckyzyx.luckytool.hook.scopes.android

import android.util.ArrayMap
import android.util.ArraySet
import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.yukihookapi.extension.kavaref.hook
import com.highcapable.yukihookapi.extension.kavaref.toClass
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.highcapable.yukihookapi.hook.log.YLog
import com.luckyzyx.luckytool.data.DarkModeInfo
import com.luckyzyx.luckytool.utils.ModulePrefs
import com.luckyzyx.luckytool.utils.safeOfNull
import com.oplus.darkmode.OplusDarkModeData
import kotlinx.serialization.json.Json

/**
 * 自定义应用的深色模式支持列表。
 * 运行在 system_server 的深色模式服务中：按模块配置重新写入宿主支持的深色应用映射，
 * 列表更新方法执行后替换宿主内部的 mRusAppMap，使配置中的应用按指定色值进入深色模式。
 */
object DarkModeService : YukiBaseHooker() {

    /** 深色模式列表开关，onHook 时读取，由 dataChannel 回调实时更新 */
    var isEnable = false
    /** 当前生效的深色模式应用配置，loadData 时初始化，列表配置变化时整体重建 */
    val list = ArraySet<DarkModeInfo>()

    /** 读取开关与深色模式支持列表，并监听配置变化实时刷新内存中的数据。 */
    fun loadData() {
        isEnable = preferences(ModulePrefs).getBoolean("dark_mode_list_enable", false)
        dataChannel.wait<Boolean>("dark_mode_list_enable") {
            isEnable = it
            YLog.debug("update dark mode service configs status -> $it")
        }

        list.clear()
        val enabled = preferences(ModulePrefs).getStringSet("dark_mode_support_list", ArraySet())
        //配置以 JSON 字符串存储，解析失败的条目直接跳过
        list.addAll(enabled.mapNotNull {
            safeOfNull { Json.decodeFromString<DarkModeInfo>(it) }
        })
        dataChannel.wait("dark_mode_support_list") {
            val new = preferences(ModulePrefs).getStringSet("dark_mode_support_list", ArraySet())
            YLog.debug("update dark mode service whitelist configs -> ${list.size} | ${new.size}")
            list.clear()
            list.addAll(new.mapNotNull {
                safeOfNull { Json.decodeFromString<DarkModeInfo>(it) }
            })
        }
        YLog.debug("init dark mode service configs success -> ${list.size}")
    }

    /** 加载配置并拦截深色模式服务更新列表后的流程，用模块配置重建宿主的深色应用映射。 */
    override fun onHook() {
        loadData()

        //Source OplusDarkModeServiceManager
        "com.android.server.OplusDarkModeServiceManager".toClass().resolve().apply {
            firstMethod {
                name { it.startsWith("updateList") }
                parameterCount = 1
            }.hook {
                after {
                    if (!isEnable) return@after
                    val dataMap = ArrayMap<String, OplusDarkModeData>()
                    list.forEach {
                        //curType 为 0 表示使用默认深色样式，否则写入指定的色值类型
                        if (it.curType == 0) dataMap[it.packName] = OplusDarkModeData()
                        else dataMap[it.packName] = OplusDarkModeData().apply {
                            mCurType = it.curType
                        }
                    }
                    //字段缺失时跳过覆盖，保留宿主原列表，避免影响深色模式服务
                    firstFieldOrNull { name = "mRusAppMap" }?.of(instance)?.set(dataMap.toMap())
                        ?: YLog.error("DarkModeService: mRusAppMap not found, skip update")
//                    field { name = "mOpenApp" }.get(instance).set(supportlist)
//                    field { name = "mClickApp" }.get(instance).set(supportlist)
                }
            }
        }
    }
}