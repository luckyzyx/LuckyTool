package com.luckyzyx.luckytool.hook.scopes.market

import android.content.Context
import android.os.Bundle
import com.highcapable.kavaref.KavaRef.Companion.asResolver
import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.kavaref.extension.classOf
import com.highcapable.yukihookapi.extension.kavaref.hook
import com.highcapable.yukihookapi.extension.kavaref.toClass
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.highcapable.yukihookapi.hook.log.YLog
import com.luckyzyx.luckytool.utils.DexkitUtils.checkDataList
import org.luckypray.dexkit.DexKitBridge

/**
 * 移除应用市场「我的」页面里的应用推荐卡片。
 * 在应用市场进程加载：DexKit 定位 MineFragment，在传入页面卡片数据前只保留第一张卡片，
 * 其余推荐卡片从列表中剔除。
 *
 * @param dexKitBridge 仅在 onHook 内使用的 DexKit 桥，由调用方在桥的生命周期内创建
 */
class RemoveMarketMinePageAppRecommend(val dexKitBridge: DexKitBridge) : YukiBaseHooker() {
    /** 定位 MineFragment 并拦截其接收卡片 DTO 的方法，裁剪卡片列表。 */
    override fun onHook() {
        val viewLayerWrapDto = "com.heytap.cdo.card.domain.dto.ViewLayerWrapDto"
        val mineActionBarView = "com.heytap.market.mine.view.MineActionBarView"

        //Source MineFragment
        dexKitBridge.findClass {
            matcher {
                fields {
                    addForType(classOf<Map<*,*>>())
                    addForType(classOf<String>())
                    addForType(classOf<Boolean>())
                    addForType(classOf<Bundle>())
                    addForType(classOf<Context>())
                    addForType(mineActionBarView)
                }
                methods {
                    add { name("onCreate") }
                    add { name("onCreateView") }
                    add { name("onDestroy") }
                    add { name("onDestroyView") }
                    add { name("onConfigurationChanged") }
//                    add { returnType(mineActionBarView) }
//                    add { returnType(cdoNestedScrollListView) }
                    add {
                        paramTypes(viewLayerWrapDto)
                        returnType(classOf<Map<*,*>>())
                    }
                    add {
                        paramTypes(viewLayerWrapDto, classOf<Boolean>().name)
                        returnType(Void.TYPE)
                    }
                }
                usingStrings("MineFragment")
            }
        }.apply {
            checkDataList("MineFragment")
            singleOrNull()?.name?.toClass()?.resolve()?.apply {
                firstMethod {
                    parameters(viewLayerWrapDto, Boolean::class)
                    returnType(Void.TYPE)
                }.hook {
                    before {
                        val dto = firstArg().get() ?: return@before
                        val getCards = dto.asResolver().firstMethodOrNull {
                            name = "getCards"
                        } ?: run {
                            YLog.debug("RemoveMarketMinePageAppRecommend -> 缺少 getCards 方法，跳过卡片裁剪")
                            return@before
                        }
                        // 仅保留第一张卡片（页面头部），移除其余推荐卡片
                        val cards = getCards.invoke<List<Any>>()?.toMutableList()?.apply {
                            removeIf { indexOf(it) != 0 }
                        } ?: return@before
                        dto.asResolver().firstMethodOrNull { name = "setCards" }?.invoke(ArrayList(cards))
                            ?: YLog.debug("RemoveMarketMinePageAppRecommend -> 缺少 setCards 方法，跳过回写")
                    }
                }
            }
        }.also {
            if (it.isEmpty()) YLog.debug("RemoveMarketMinePageAppRecommend -> 未找到 MineFragment，跳过")
        }
    }
}