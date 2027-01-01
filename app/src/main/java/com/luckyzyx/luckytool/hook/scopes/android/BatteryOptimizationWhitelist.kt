package com.luckyzyx.luckytool.hook.scopes.android

import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.yukihookapi.extension.kavaref.hook
import com.highcapable.yukihookapi.extension.kavaref.toClass
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.highcapable.yukihookapi.hook.log.YLog
import com.luckyzyx.luckytool.utils.ModulePrefs

/**
 * 恢复系统默认的电池优化白名单。
 * 运行在 system_server 的 jobscheduler / 设备空闲服务中：开关开启时拦截宿主获取白名单的方法，
 * 清空宿主白名单并只填入默认白名单（以及用户自定义白名单与 NFC 相关项），
 * 避免厂商额外加入的保活应用生效；开关关闭时不安装 hook。
 */
object BatteryOptimizationWhitelist : YukiBaseHooker() {

    /** 读取开关，开启时拦截白名单读取方法并按默认白名单重建结果。 */
    override fun onHook() {
        val isEnable =
            preferences(ModulePrefs).getBoolean("restore_default_battery_optimization_whitelist", false)
        //自定义白名单开关固定为不禁用（false 表示仍调用宿主自定义白名单接口），prefs 读取暂以注释保留
        val disableCustom = false
//            preferences(ModulePrefs).getBoolean("disable_customize_battery_optimization_whiteList", false)
        if (!isEnable) return

        //Source oplus-service-jobscheduler -> OplusDeviceIdleHelper
        //Search sys_deviceidle_whitelist
        "com.android.server.OplusDeviceIdleHelper".toClass().resolve().apply {
            //不同版本方法名不同：优先新名称，缺失时回退到 Locked 后缀版本
            (firstMethodOrNull { name = "getNewWhiteList" }
                ?: firstMethod { name = "getNewWhiteListLocked" }).hook {
                before {
                    //宿主未传出白名单列表时保持原结果，避免空引用
                    val whiteListAll = firstArg().get<ArrayList<String>>() ?: return@before
                    whiteListAll.clear()
                    //默认白名单字段缺失时视为无默认项，不阻断清空逻辑
                    val mDefaultWhitelist = firstFieldOrNull { name = "mDefaultWhitelist" }
                        ?.get<List<String>>() ?: listOf()
                    whiteListAll.addAll(mDefaultWhitelist)

                    if (!disableCustom) {
                        //可选自定义白名单接口缺失时只记日志，继续使用默认白名单
                        firstMethodOrNull { name = "getCustomizeWhiteList" }?.let {
                            it.of(instance).invoke(whiteListAll)
                        } ?: YLog.error("BatteryOptimizationWhitelist: getCustomizeWhiteList not found")
                    }
                    //NFC Japan Felica 项属于系统默认白名单的一部分，接口缺失时跳过
                    firstMethodOrNull { name = "addNfcJapanFelica" }?.let {
                        it.of(instance).invoke(whiteListAll)
                    } ?: YLog.error("BatteryOptimizationWhitelist: addNfcJapanFelica not found")
                    //清空返回值，宿主会重新读取已被替换内容的列表
                    result = null
                }
            }
        }
    }
}