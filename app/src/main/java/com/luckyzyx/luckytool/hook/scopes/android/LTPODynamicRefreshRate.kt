package com.luckyzyx.luckytool.hook.scopes.android

import com.highcapable.kavaref.KavaRef.Companion.asResolver
import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.yukihookapi.extension.kavaref.hook
import com.highcapable.yukihookapi.extension.kavaref.hookAll
import com.highcapable.yukihookapi.extension.kavaref.toClass
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.highcapable.yukihookapi.hook.log.YLog
import com.luckyzyx.luckytool.utils.ModulePrefs

/**
 * LTPO 动态刷新率限制：开启后把背光亮度到最低帧率的映射压到 1F，
 * 并在宿主创建游戏事件时关闭背光 Bean 的使能、清空亮度映射。运行在刷新率管理相关进程。
 */
object LTPODynamicRefreshRate : YukiBaseHooker() {

    /** 背光 Bean 类名，用于匹配 OPlusFeatureManager 中参数类型为该 Bean 的 on* 方法 */
    private const val BackLightBean = "com.oplus.vrr.bean.BackLightBean"

    /** 读取刷新率模式与亮度下限开关，按配置安装刷新率映射和游戏事件的干预点 */
    override fun onHook() {
        val ltpoMode = preferences(ModulePrefs).getString("set_ltpo_refresh_rate_mode", "0")
        val ltpoMinOne =
            preferences(ModulePrefs).getBoolean("enable_full_brightness_refresh_rate_minimum_one", false)

        // 仅模式 1 启用最小帧率限制，其他模式不改刷新率策略
        if (ltpoMode != "1") return

        //Source BackLightBean
        "com.oplus.vrr.OPlusFeatureManager".toClass().resolve().apply {
            method {
                name { it.startsWith("on") }
                parameters(BackLightBean)
            }.hookAll {
                before {
                    if (!ltpoMinOne) return@before
                    val bean = firstArg().get() ?: return@before
                    // 运行期用 *OrNull 查字段，缺失时只记日志并保留宿主原数据
                    val mNitsToMinFPS = bean.asResolver().firstFieldOrNull {
                        name = "mNitsToMinFPS"
                    }?.get<HashMap<Int, ArrayList<HashMap<Float, Float>>>>()
                    if (mNitsToMinFPS == null) {
                        YLog.error("LTPODynamicRefreshRate mNitsToMinFPS missing")
                        return@before
                    }
                    // 把所有亮度档位对应的最低帧率改为 1F，其余映射结构保持不变
                    mNitsToMinFPS.onEach { (fps, list) ->
                        list.forEach { map ->
                            map.keys.forEach {
                                map[it] = 1F
                            }
                        }
                        mNitsToMinFPS[fps] = list
                    }
                }
            }
        }

        //Source OPlusOnlineConfigManager
        "com.oplus.vrr.OPlusOnlineConfigManager".toClass().resolve().apply {
            firstMethod { name = "createGameEvent" }.hook {
                after {
                    val bean = result<Any>() ?: return@after

                    // 逐个关闭背光 Bean 的使能并清空映射；字段缺失时仅记录日志，不影响宿主后续流程
                    val mBackLightBean = bean.asResolver().firstFieldOrNull { name = "mBackLightBean" }?.get()
                    if (mBackLightBean == null) {
                        YLog.error("LTPODynamicRefreshRate mBackLightBean missing")
                    } else {
                        mBackLightBean.asResolver().firstFieldOrNull { name = "mEnable" }?.set(false)
                        mBackLightBean.asResolver().firstFieldOrNull { name = "mNitsToMinFPS" }?.get<HashMap<Int, ArrayList<HashMap<Float, Float>>>>()?.clear()
                    }

                    val mPwmBackLightBean =
                        bean.asResolver().firstFieldOrNull { name = "mPwmBackLightBean" }?.get()
                    if (mPwmBackLightBean == null) {
                        YLog.error("LTPODynamicRefreshRate mPwmBackLightBean missing")
                    } else {
                        mPwmBackLightBean.asResolver().firstFieldOrNull { name = "mEnable" }?.set(false)
                        mPwmBackLightBean.asResolver().firstFieldOrNull { name = "mNitsToMinFPS" }?.get<HashMap<Int, ArrayList<HashMap<Float, Float>>>>()?.clear()
                    }

                    // 单脉冲背光同样挂在 mBackLightBean 字段上（沿用原实现读取的字段名）
                    val mSinglePulseBackLightBean =
                        bean.asResolver().firstFieldOrNull { name = "mBackLightBean" }?.get()
                    if (mSinglePulseBackLightBean != null) {
                        mSinglePulseBackLightBean.asResolver().firstFieldOrNull { name = "mEnable" }
                            ?.set(false)
                        mSinglePulseBackLightBean.asResolver().firstFieldOrNull { name = "mNitsToMinFPS" }?.get<HashMap<Int, ArrayList<HashMap<Float, Float>>>>()?.clear()
                    }
                }
            }
        }

//        //Source AVTBean
//        "com.oplus.vrr.bean.AVTBean".toClass().apply {
//            method { name = "isEnable" }.hook {
//                replaceToFalse()
//            }
//            method { name = "getAvtMinFps" }.hook {
//                replaceTo(1)
//            }
//        }
//
//        //Source TouchIdleBean
//        "com.oplus.vrr.bean.TouchIdleBean".toClass().apply {
//            method { name = "isEnable" }.hook {
//                replaceToTrue()
//            }
//            method { name = "isHwEnable" }.hook {
//                replaceToTrue()
//            }
//            method { name = "isSwEnable" }.hook {
//                replaceToTrue()
//            }
//            method { name = "isAdfrEnable" }.hook {
//                replaceToTrue()
//            }
//        }
//
//        //Source OPlusExternalRefreshRateManager normalized_minfps
//        "com.oplus.vrr.OPlusExternalRefreshRateManager".toClass().apply {
//            method { name = "setAdfrMinFpsConfig" }.hook {
//                before {
//                    firstArg().set(true)
//                }
//            }
//        }

    }
}