package com.luckyzyx.luckytool.hook.scopes.android

import android.util.SparseArray
import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.yukihookapi.extension.kavaref.hook
import com.highcapable.yukihookapi.extension.kavaref.hookAll
import com.highcapable.yukihookapi.extension.kavaref.intercept
import com.highcapable.yukihookapi.extension.kavaref.toClass
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.highcapable.yukihookapi.hook.log.YLog
import com.luckyzyx.luckytool.utils.ModulePrefs
import com.luckyzyx.luckytool.utils.getOSVersionCode

/**
 * 移除系统对 GMS 的使用限制。
 * 运行在 system_server：开关开启时按系统版本加载公共拦截器与对应版本的限制器，
 * 让 GMS 限制开关恒为关闭、GMS 场景不被限制、GMS 黑名单被清空，并跳过限制观察者注册。
 */
object HookGMSRestrict : YukiBaseHooker() {

    /** 读取开关与系统版本，开启时加载公共拦截器及当前版本对应的 GMS 限制器。 */
    override fun onHook() {
        val osCode = getOSVersionCode
        val isEnable = preferences(ModulePrefs).getBoolean("remove_gms_usage_restrictions", false)
        //关闭时不加载任何子 hooker
        if (!isEnable) return

        loadHooker(GMSRestrictCommon)

        //Android 11 与更早版本使用 OplusHansManager 内部类结构，之后使用独立场景管理器
        if (osCode > 30) loadHooker(GMSRestrict)
        else loadHooker(GMSRestrictV13)
    }

    /** 全版本公共部分：关闭启动策略中的 GMS 限制判定并清空黑名单。 */
    object GMSRestrictCommon : YukiBaseHooker() {

        /** 拦截 GMS 限制信息开关并清空宿主维护的 GMS 列表。 */
        override fun onHook() {
            //Source OplusAppStartupManager -> OplusStartupStrategy -> google_restric_info
            "com.android.server.am.OplusAppStartupManager\$OplusStartupStrategy".toClass().resolve()
                .apply {
                    firstMethod { name = "isGoogleRestricInfoOn" }.intercept { false }
                }

            //Source OplusHansDBConfig -> sys_elsa_config_list -> Athena
            "com.android.server.hans.OplusHansDBConfig".toClass().resolve().apply {
                //两个更新入口执行后都清空 GMS 黑名单，字段缺失时只记日志跳过
                method { name = "updateManagedMap" }.hookAll {
                    after {
                        firstFieldOrNull { name = "mGMSList" }?.of(instance)
                            ?.get<SparseArray<Any>>()?.clear()
                            ?: YLog.error("HookGMSRestrict: mGMSList not found, skip clear")
                    }
                }
                firstMethod { name = "updateTargetList" }.hook {
                    after {
                        firstFieldOrNull { name = "mGMSList" }?.of(instance)
                            ?.get<SparseArray<Any>>()?.clear()
                            ?: YLog.error("HookGMSRestrict: mGMSList not found, skip clear")
                    }
                }
            }
        }
    }

    /** Android 11 之后的 GMS 限制器：关闭场景管理器的限制判定与观察者注册。 */
    object GMSRestrict : YukiBaseHooker() {

        /** 拦截 GMS 限制设置、查询与观察者注册。 */
        override fun onHook() {
            //Source OplusBgSceneManager -> google_restric_info
            "com.android.server.hans.scene.OplusBgSceneManager".toClass().resolve().apply {
                //设置限制时把入参改为 false，查询恒返回未限制，并跳过观察者注册
                firstMethod { name = "setGmsRestricted" }.hook {
                    before {
                        firstArg().set(false)
                    }
                }
                firstMethod { name = "isGmsRestricted" }.intercept { false }
                firstMethod { name = "registerGmsRestrictObserver" }.intercept { null }
            }
        }
    }

    /** Android 11 及更早版本的 GMS 限制器：拦截 OplusHansManager 的配置与触发器。 */
    object GMSRestrictV13 : YukiBaseHooker() {

        /** 拦截旧版 HansConfig 的限制设置/查询以及 HansTrigger 的观察者注册。 */
        override fun onHook() {
            //Source OplusHansManager -> HansConfig -> google_restric_info
            "com.android.server.am.OplusHansManager\$HansConfig".toClass().resolve().apply {
                firstMethod { name = "setGmsRestricted" }.hook {
                    before {
                        firstArg().set(false)
                    }
                }
                firstMethod { name = "isGmsRestricted" }.intercept { false }
            }
            //Source OplusHansManager -> HansTrigger -> google_restric_info
            "com.android.server.am.OplusHansManager\$HansTrigger".toClass().resolve().apply {
                firstMethod { name = "registerGmsRestrictObserver" }.intercept { null }
            }
        }
    }
}