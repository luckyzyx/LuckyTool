package com.luckyzyx.luckytool.hook.scopes.browser

import android.view.View
import android.widget.LinearLayout
import androidx.core.view.isVisible
import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.kavaref.extension.VariousClass
import com.highcapable.kavaref.extension.classOf
import com.highcapable.yukihookapi.extension.kavaref.hook
import com.highcapable.yukihookapi.extension.kavaref.toClass
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.highcapable.yukihookapi.hook.log.YLog
import com.luckyzyx.luckytool.utils.DexkitUtils.checkDataList
import org.luckypray.dexkit.DexKitBridge

/**
 * 隐藏浏览器下载页底部的应用推荐广告。
 *
 * 通过 DexKit 定位同时写入推荐配置与 LinearLayout 的展示方法，拦截后在方法执行前把类中的
 * LinearLayout 广告容器设为不可见，并跳过原展示逻辑。
 *
 * @property dexKitBridge 仅在 [onHook] 执行期间有效的 DexKit 桥，用于定位推荐广告展示方法
 */
class RemoveAdsAtDownloadPageBottom(val dexKitBridge: DexKitBridge) : YukiBaseHooker() {

    /** 定位下载页推荐广告的展示方法，并隐藏其广告容器 */
    override fun onHook() {
        //推荐配置类在不同浏览器版本位于不同包下，按候选类名依次尝试解析
        val recommendConfig = VariousClass(
            "com.heytap.browser.downloads.entity.RecommendConfig",  //v40.8.24.1
            "com.heytap.browser.download.ui.downloadlist.model.RecommendConfig"  //v40.8.25.1
        ).toClass()

        //Source AppRecommendManager -> LinearLayout setVisibility 0/8 500L
        dexKitBridge.findClass {
            matcher {
                methods {
                    add {
                        paramCount(0)
                        returnType(Void.TYPE)
                        usingNumbers(0, 8, 500L)
                        usingFields {
                            add {
                                type(recommendConfig)
                                addWriteMethod {
                                    paramTypes(recommendConfig)
                                    returnType(Void.TYPE)
                                }
                            }
                            add {
                                type(classOf<LinearLayout>())
                                addWriteMethod {
                                    paramCount(0)
                                    returnType(Void.TYPE)
                                }
                            }
                        }
                    }
                }
            }
        }.apply {
            checkDataList("RemoveAdsAtDownloadPageBottom class")
            findMethod {
                matcher {
                    paramCount(0)
                    returnType(Void.TYPE)
                    usingNumbers(0, 8, 500L)
                    usingFields {
                        add {
                            type(recommendConfig)
                            addWriteMethod {
                                paramTypes(recommendConfig)
                                returnType(Void.TYPE)
                            }
                        }
                        add {
                            type(classOf<LinearLayout>())
                            addWriteMethod {
                                paramCount(0)
                                returnType(Void.TYPE)
                            }
                        }
                    }
                }
            }.apply {
                checkDataList("RemoveAdsAtDownloadPageBottom")
                singleOrNull()?.let { data ->
                    data.className.toClass().resolve().apply {
                        //广告容器是类中的 LinearLayout 字段，安装期先解析成句柄，运行期只做实例绑定
                        val adContainerField = firstFieldOrNull { type(LinearLayout::class) }
                        if (adContainerField == null) {
                            YLog.error("RemoveAdsAtDownloadPageBottom -> 未找到 LinearLayout 广告容器字段")
                        }
                        firstMethod {
                            name = data.methodName
                            emptyParameters()
                            returnType = Void.TYPE
                        }.hook {
                            before {
                                //同一字段要作用于不同对象，copy() 后重新绑定当前实例，避免复用同一个 resolver
                                val container = adContainerField?.copy()?.of(instance)?.get<View>()
                                if (container == null) {
                                    //容器缺失时仍跳过原方法，只记录日志，不影响宿主其他逻辑
                                    YLog.error("RemoveAdsAtDownloadPageBottom -> 广告容器为空")
                                } else {
                                    container.isVisible = false
                                }
                                result = null
                            }
                        }
                    }
                }
            }
        }
    }
}