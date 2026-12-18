package com.luckyzyx.luckytool.hook.scopes.browser

import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.kavaref.extension.classOf
import com.highcapable.yukihookapi.extension.kavaref.hook
import com.highcapable.yukihookapi.extension.kavaref.toClass
import com.highcapable.yukihookapi.extension.kavaref.toClassOrNull
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.luckyzyx.luckytool.utils.DexkitUtils.checkDataList
import org.luckypray.dexkit.DexKitBridge

/**
 * 移除浏览器搜索栏中的应用推广与广告建议项。
 *
 * 通过 DexKit 分别定位推广应用数据类、广告数据类，以及搜索建议适配器里处理列表数据的方法；
 * 在原方法执行前从传入列表中删除这两类数据项，其余建议项保持原样。
 *
 * @property dexKitBridge 仅在 [onHook] 执行期间有效的 DexKit 桥，用于定位数据类与适配器方法
 */
class RemoveBrowserSearchBarAppPromotion(val dexKitBridge: DexKitBridge) : YukiBaseHooker() {

    /** 定位两类推广数据与适配器列表处理方法，并过滤掉对应类型的建议项 */
    override fun onHook() {
        //浏览器宿主接口类名，既用于判断版本是否支持，也作为适配器字段类型的匹配锚点
        val appHostCls = "com.heytap.browser.platform.app.AppHost"
        //旧版浏览器没有 AppHost，相关推荐逻辑也不存在，直接跳过
        if (appHostCls.toClassOrNull() == null) return

        //Source MultiSugItemData
        //推广应用数据类，类名会随版本混淆，安装期取出其真实类名即可
        val app = dexKitBridge.findClass {
            matcher {
            addFieldForType(classOf<String>())
                addMethod { paramCount(0);returnType(classOf<String>()) }
                usingStrings("res", "initialState", "sugNaturalApp")
            }
        }.checkDataList("RemoveBrowserSearchBarAppPromotion App")

        //Source MultiSugItemData
        //广告数据类，同样保留真实类名供运行期比较
        val ads = dexKitBridge.findClass {
            matcher {
                addFieldForType(classOf<Int>())
                addFieldForType(classOf<String>())
                addMethod { name("getTitle") }
                addMethod { name("getCategoryType") }
                addMethod { paramCount(0);returnType(classOf<Int>()) }
                addMethod { paramCount(0);returnType(classOf<String>()) }
                usingStrings("res", "ad", "sugAd")
            }
        }.checkDataList("RemoveBrowserSearchBarAppPromotion Ads")

        //两类数据类在安装期就固定下来，运行期只做字符串比较，避免在回调里重新查询
        val appName = app.singleOrNull()?.name
        val adsName = ads.singleOrNull()?.name

        //Source SugMultiAdapter
        dexKitBridge.findClass {
            matcher {
                fields {
                    addForType(classOf<List<*>>())
                    addForType(classOf<ArrayList<*>>())
                    addForType(classOf<Map<*,*>>())
                    addForType(classOf<Int>())
                    addForType(appHostCls)
                }
                methods {
                add { paramCount(0);returnType(classOf<List<*>>()) }
                    add {
                        paramTypes(
                            classOf<Int>(),
                            classOf<Int>(),
                            classOf<Int>(),
                            classOf<Int>()
                        )
                    }
                    add { paramTypes(classOf<List<*>>());returnType(Void.TYPE) }
                    add { paramTypes(appHostCls);returnType(Void.TYPE) }
                    add { name("getItemCount") }
                    add { name("getItemViewType") }
                    add { name("onAttachedToRecyclerView") }
                    add { name("onBindViewHolder") }
                    add { name("onCreateViewHolder") }
                    add { name("onViewAttachedToWindow") }
                }
            }
        }.apply {
            checkDataList("RemoveBrowserSearchBarAppPromotion Adapter")
            findMethod {
                matcher {
                    paramTypes(classOf<List<*>>())
                    returnType(Void.TYPE)
                    usingStrings("linkEdit")
                    addCaller {
                        paramTypes(classOf<List<*>>())
                        returnType(Void.TYPE)
                        usingStrings("headerData", "linkEdit")
                    }
                }
            }.apply {
                checkDataList("RemoveBrowserSearchBarAppPromotion Method")
                singleOrNull()?.let { data ->
                    data.className.toClass().resolve().apply {
                        firstMethod {
                            name = data.methodName
                            parameters(List::class)
                        }.hook {
                            before {
                                //列表由宿主传入并直接消费，这里就地剔除推广应用与广告项后继续执行原方法
                                val list = firstArg().get<ArrayList<Any>>() ?: return@before
                                list.removeIf {
//                                YLog.debug("${list.indexOf(it)} -> $it")
                                    it.javaClass.name == appName || it.javaClass.name == adsName
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}