package com.luckyzyx.luckytool.hook.scopes.market

import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.kavaref.extension.classOf
import com.highcapable.yukihookapi.extension.kavaref.intercept
import com.highcapable.yukihookapi.extension.kavaref.toClass
import com.highcapable.yukihookapi.extension.kavaref.toClassOrNull
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.highcapable.yukihookapi.hook.log.YLog
import com.luckyzyx.luckytool.utils.DexkitUtils.checkDataList
import org.luckypray.dexkit.DexKitBridge
import java.util.concurrent.atomic.AtomicBoolean

/**
 * 移除应用市场开屏页中的推荐内容。
 * 在应用市场进程加载：按宿主是否存在 SplashDtoV4 选择 v4 或 v2 开屏实现，
 * 两者都通过 DexKit 定位 SplashTransaction，并把返回开屏数据的方法拦截为返回 null。
 *
 * @param dexKitBridge 仅在 onHook 内使用的 DexKit 桥，由调用方在桥的生命周期内创建
 */
class RemoveMarketSplashPageAppRecommend(val dexKitBridge: DexKitBridge) : YukiBaseHooker() {
    /** 按开屏 DTO 版本加载对应的开屏数据拦截实现。 */
    override fun onHook() {
        val isV4 = "com.heytap.cdo.splash.domain.dto.v4.SplashDtoV4".toClassOrNull() != null
        if (isV4) loadHooker(MarketSplashPageV4(dexKitBridge))
        else loadHooker(MarketSplashPageV2(dexKitBridge))
    }

    /**
     * 新版开屏页实现（SplashDtoV4）。
     * 定位 SplashTransaction 后拦截返回 SplashDtoV4 的方法，使其返回 null 跳过开屏内容。
     *
     * @param dexKitBridge 仅在 onHook 内使用的 DexKit 桥
     */
    class MarketSplashPageV4(val dexKitBridge: DexKitBridge) : YukiBaseHooker() {
        /** 定位 SplashTransaction 并拦截返回开屏 DTO 的方法。 */
        override fun onHook() {
            val splashDto = "com.heytap.cdo.splash.domain.dto.v4.SplashDtoV4"
            val mediaDto = "com.heytap.cdo.splash.domain.dto.v4.MediaComponentDtoV4"
            val imageDto = "com.heytap.cdo.splash.domain.dto.v4.ImageComponentDtoV4"

            //Source SplashTransaction
            dexKitBridge.findClass {
                matcher {
                    fields {
                        addForType(classOf<Int>())
                        addForType(classOf<Long>())
                        addForType(classOf<Boolean>())
                        addForType(classOf<AtomicBoolean>())
                    }
                    methods {
                        add { paramTypes(classOf<String>()); returnType(classOf<Boolean>()) }
                        add { paramTypes(classOf<Boolean>()); returnType(splashDto) }
                        add {
                            paramTypes(classOf<Boolean>().name, classOf<Int>().name, splashDto)
                            returnType(Void.TYPE)
                        }
                        add { paramTypes(splashDto, classOf<Boolean>().name, mediaDto) }
                        add { paramTypes(splashDto, classOf<Boolean>().name, imageDto) }
                    }
                    usingStrings("getSplashData", "isRequestByNet")
                }
            }.apply {
                checkDataList("RemoveMarketSplashPageAppRecommend")
                singleOrNull()?.name?.toClass()?.resolve()?.apply {
                    firstMethod {
                        parameters(classOf<Boolean>())
                        returnType(splashDto)
                    }.intercept { null }
                } ?: YLog.debug("RemoveMarketSplashPageV4 -> 未找到 SplashTransaction，跳过")
            }
        }
    }

    /**
     * 旧版开屏页实现（SplashDto）。
     * 定位 SplashTransaction 后拦截返回 SplashDto 的方法，使其返回 null 跳过开屏内容。
     *
     * @param dexKitBridge 仅在 onHook 内使用的 DexKit 桥
     */
    class MarketSplashPageV2(val dexKitBridge: DexKitBridge) : YukiBaseHooker() {
        /** 定位 SplashTransaction 并拦截返回开屏 DTO 的方法。 */
        override fun onHook() {
            val splashDto = "com.heytap.cdo.splash.domain.dto.v2.SplashDto"
            val mediaDto = "com.heytap.cdo.splash.domain.dto.v2.MediaComponentDto"
            val imageDto = "com.heytap.cdo.splash.domain.dto.v2.ImageComponentDto"

            //Source SplashTransaction
            dexKitBridge.findClass {
                matcher {
                    fields {
                        addForType(classOf<Int>())
                        addForType(classOf<Long>())
                        addForType(classOf<Boolean>())
                        addForType(classOf<AtomicBoolean>())
                    }
                    methods {
                        add { paramTypes(classOf<String>()); returnType(classOf<Boolean>()) }
                        add { paramTypes(classOf<Boolean>()); returnType(splashDto) }
                        add {
                            paramTypes(classOf<Boolean>().name, classOf<Int>().name, splashDto)
                            returnType(Void.TYPE)
                        }
                        add { paramTypes(splashDto, classOf<Boolean>().name, mediaDto) }
                        add { paramTypes(splashDto, classOf<Boolean>().name, imageDto) }
                    }
                    usingStrings("getSplashData")
                }
            }.apply {
                checkDataList("RemoveMarketSplashPageAppRecommend")
                singleOrNull()?.name?.toClass()?.resolve()?.apply {
                    firstMethod {
                        parameters(classOf<Boolean>())
                        returnType(splashDto)
                    }.intercept { null }
                } ?: YLog.debug("RemoveMarketSplashPageV2 -> 未找到 SplashTransaction，跳过")
            }
        }
    }
}