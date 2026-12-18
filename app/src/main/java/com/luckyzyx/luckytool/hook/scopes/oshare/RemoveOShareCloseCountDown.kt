package com.luckyzyx.luckytool.hook.scopes.oshare

import android.content.Context
import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.kavaref.extension.classOf
import com.highcapable.yukihookapi.extension.kavaref.hook
import com.highcapable.yukihookapi.extension.kavaref.intercept
import com.highcapable.yukihookapi.extension.kavaref.toClass
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.highcapable.yukihookapi.hook.log.YLog
import com.luckyzyx.luckytool.utils.DexkitUtils.checkDataList
import com.luckyzyx.luckytool.utils.getOSVersionCode
import org.luckypray.dexkit.DexKitBridge

/**
 * 去除 OShare 关闭倒计时的 hooker 入口。
 *
 * OShare（互传）关闭时存在倒计时提示，这里按系统版本加载两个子 hooker：
 * - OS 27 及以上：让 OShareFeatureConfig 读取到的开关超时时间恒为 0；
 * - 所有版本：把 SpUtils 写入的上次开启时间改为 0。
 * 每个子 hooker 各自使用一份 DexKit 桥完成定位。
 */
class RemoveOShareCloseCountDown(val dexKitBridge: DexKitBridge) : YukiBaseHooker() {

    /**
     * 按系统版本决定加载哪些子 hooker：OS 27 及以上才存在开关超时配置接口，
     * 低版本只加载 SpUtils 的 hooker。
     */
    override fun onHook() {
        //当前系统版本号，决定是否存在开关超时配置接口
        val osCode = getOSVersionCode

        if (osCode >= 27) loadHooker(HookOShareFeatureConfig(dexKitBridge))
        loadHooker(HookOShareSpUtils(dexKitBridge))
    }

    /**
     * 去除 OShare 关闭倒计时超时时间的 hooker。
     *
     * 拦截 OShareFeatureConfig 中读取开关超时时间的方法，直接返回 0，使关闭流程不等待倒计时。
     */
    class HookOShareFeatureConfig(val dexKitBridge: DexKitBridge) : YukiBaseHooker() {

        /**
         * 用 DexKit 先定位 OShareFeatureConfig 类，再按参数 (Context) 与 Long 返回值定位
         * getSwitchTimeOut；解析到宿主类后按同名与签名匹配挂链式拦截，返回 0L。
         * 任一步定位失败都直接放弃，不影响宿主原有倒计时表现。
         */
        override fun onHook() {
            //Source OShareFeatureConfig
            val switchTimeOut = dexKitBridge.findClass {
                matcher {
                    usingStrings("OShareFeatureConfig")
                }
            }.apply {
                checkDataList("OShareFeatureConfig")
            }.findMethod {
                matcher {
                    paramTypes(classOf<Context>())
                    returnType(classOf<Long>())
                    usingStrings("getSwitchTimeOut")
                }
            }.apply {
                checkDataList("OShareFeatureConfig getSwitchTimeOut")
            }.singleOrNull() ?: return

            switchTimeOut.className.toClass().resolve().apply {
                firstMethodOrNull {
                    name = switchTimeOut.name
                    parameters(Context::class)
                    returnType = Long::class
                }?.intercept { 0L }
                    ?: YLog.error("OShareFeatureConfig getSwitchTimeOut not found")
            }
        }
    }

    /**
     * 去除 OShare 上次开启时间记录的 hooker。
     *
     * 拦截 SpUtils.updateLastTurnOnTime，在方法执行前把传入的时间戳参数改成 0。
     */
    class HookOShareSpUtils(val dexKitBridge: DexKitBridge) : YukiBaseHooker() {

        /**
         * 定位 SpUtils.updateLastTurnOnTime，解析后以经典 hook 的 before 改写末参；
         * 链式拦截只能替换返回值、无法改写参数后继续走原实现，所以这里使用 before。
         */
        override fun onHook() {
            //Source SpUtils
            val updateTime = dexKitBridge.findClass {
                matcher {
                    usingStrings("SpUtils", "share_config")
                }
            }.apply {
                checkDataList("SpUtils")
            }.findMethod {
                matcher {
                    paramTypes(classOf<Context>(), classOf<Long>())
                    usingStrings("updateLastTurnOnTime", "key_last_turn_on_time")
                }
            }.apply {
                checkDataList("SpUtils updateLastTurnOnTime")
            }.singleOrNull() ?: return

            updateTime.className.toClass().resolve().apply {
                firstMethodOrNull {
                    parameters(Context::class, Long::class)
                }?.hook {
                    before {
                        // 写入前把时间戳改为 0，等价于从未开启过倒计时
                        runCatching { lastArg().set(0L) }.onFailure {
                            YLog.error("SpUtils updateLastTurnOnTime arg set failed", it)
                        }
                    }
                } ?: YLog.error("SpUtils updateLastTurnOnTime not found")
            }
        }
    }
}