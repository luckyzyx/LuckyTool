package com.luckyzyx.luckytool.hook.scopes.market

import android.animation.ValueAnimator
import android.content.Context
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.kavaref.condition.type.VagueType
import com.highcapable.kavaref.extension.classOf
import com.highcapable.yukihookapi.extension.kavaref.hook
import com.highcapable.yukihookapi.extension.kavaref.intercept
import com.highcapable.yukihookapi.extension.kavaref.toClass
import com.highcapable.yukihookapi.extension.kavaref.toClassOrNull
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.highcapable.yukihookapi.hook.log.YLog
import com.luckyzyx.luckytool.utils.DexkitUtils.checkDataList
import org.luckypray.dexkit.DexKitBridge

/**
 * 移除应用市场「更新下载」页面中的推荐内容与自动滚动推荐区域的行为。
 * 在应用市场进程加载：清空卡片数据处理器返回的推荐列表、拦截更新项绑定推荐卡片的方法，
 * 并清空更新列表数据入口传入的列表、拦截页面自动滚动方法。
 *
 * @param dexKitBridge 仅在 onHook 内使用的 DexKit 桥，由调用方在桥的生命周期内创建
 */
class RemoveMarketUpdateDownloadPageAppRecommend(val dexKitBridge: DexKitBridge)  : YukiBaseHooker() {
    /** 分别定位卡片处理器、更新项 ViewHolder 与 AppUpdateFragmentV2 并注册清理 hook。 */
    override fun onHook() {
        val cardDto = "com.heytap.cdo.card.domain.dto.CardDto"
        val imageLoader = "com.nearme.imageloader.ImageLoader"

        //Source CardDataProcessor
        dexKitBridge.findClass {
            matcher {
                addFieldForName("mDataUtil")
                addMethod {
                    name("processData")
//                    paramTypes(ListClass, IntType, null)
                    returnType(classOf<List<*>>())
                }
            }
        }.apply {
            checkDataList("RemoveMarketUpdateDownloadPageAppRecommend")
            singleOrNull()?.name?.toClass()?.resolve()?.apply {
                firstMethod { name = "processData" }.hook {
                    after {
                        result<ArrayList<Any>>()?.clear()
                    }
                }
            } ?: YLog.debug("RemoveMarketUpdateDownloadPageAppRecommend -> 未找到 CardDataProcessor，跳过")
        }

        //Source APPUpdateItemHolder list_item_product_upgrade
        dexKitBridge.findClass {
            matcher {
                fields {
                addForType(classOf<ViewGroup>())
                    addForType(classOf<TextView>())
                    addForType(imageLoader)
                }
                methods {
                    add {
                    paramTypes(classOf<Context>(), classOf<Int>())
                        returnType(Void.TYPE)
                    }
                    add {
                        paramTypes(
                            classOf<Context>(),
                            classOf<String>(),
                            classOf<Int>(),
                            classOf<Int>()
                        )
                        returnType(Void.TYPE)
                    }
                    add {
                    paramTypes(classOf<View>(), classOf<Boolean>())
                        returnType(Void.TYPE)
                    }
                    add {
                        paramCount(0)
                        returnType(classOf<View>())
                    }
                    add {
                    paramTypes(classOf<LayoutInflater>());returnType(classOf<View>())
                    }
                }
            }
        }.apply {
            checkDataList("RemoveMarketUpdatePageAppRecommend APPUpdateItemHolder")
            singleOrNull()?.name?.toClass()?.resolve()?.apply {
                firstMethodOrNull {
                    parameters(
                        cardDto, String::class, VagueType,
                        Map::class, Boolean::class, Long::class
                    )
                    returnType(Void.TYPE)
                }?.intercept { null }
            } ?: YLog.debug("RemoveMarketUpdateDownloadPageAppRecommend -> 未找到 APPUpdateItemHolder，跳过")
        }

        //Source AppUpdateFragmentV2
        "com.heytap.cdo.client.ui.upgrademgrv2.AppUpdateFragmentV2".toClassOrNull()?.let {
            dexKitBridge.findClass {
                matcher {
                    className(it.name)
                }
            }.apply {
                checkDataList("RemoveMarketUpdatePageAppRecommend AppUpdateFragmentV2")
                findMethod {
                    matcher {
                    paramTypes(classOf<List<*>>())
                        addInvoke {
                        paramTypes(classOf<Context>(), classOf<Float>())
                            returnType(classOf<Int>())
                        }
                        usingNumbers(114.0F)
                    }
                }.apply {
                    checkDataList("RemoveMarketUpdatePageAppRecommend addDataAndNotifyChanged")
                    val methodName = singleOrNull()?.name ?: run {
                        YLog.debug("RemoveMarketUpdateDownloadPageAppRecommend -> 未找到 addDataAndNotifyChanged，跳过")
                        return@apply
                    }
                    it.resolve().firstMethod {
                        name = methodName
                        parameters(List::class)
                    }.hook {
                        before {
                            firstArg().get<java.util.ArrayList<Any>>()?.clear()
                        }
                    }
                }

                findMethod {
                    matcher {
                    paramTypes(classOf<Boolean>())
                        usingNumbers(0, 300L)
                        addUsingField { type(classOf<ValueAnimator>()) }
                        addInvoke { paramCount(0) }
                        usingStrings("mRecommendUpdateContainer", "mNormalUpdateContainer")
                    }
                }.apply {
                    checkDataList("RemoveMarketUpdatePageAppRecommend AutoScrollWhenUpdateAll")
                    val methodName = singleOrNull()?.name ?: run {
                        YLog.debug("RemoveMarketUpdateDownloadPageAppRecommend -> 未找到 AutoScrollWhenUpdateAll，跳过")
                        return@apply
                    }
                    it.resolve().firstMethod {
                        name = methodName
                        parameters(Boolean::class)
                    }.intercept { null }
                }
            }
        }
    }
}