package com.luckyzyx.luckytool.hook.scopes.gesture

import android.content.Context
import android.util.ArrayMap
import android.util.ArraySet
import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.kavaref.extension.classOf
import com.highcapable.yukihookapi.extension.kavaref.hook
import com.highcapable.yukihookapi.extension.kavaref.hookAll
import com.highcapable.yukihookapi.extension.kavaref.toClass
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.highcapable.yukihookapi.hook.log.YLog
import com.luckyzyx.luckytool.utils.DexkitUtils.checkDataList
import com.luckyzyx.luckytool.utils.ModulePrefs
import org.luckypray.dexkit.DexKitBridge

/**
 * 自定义 Aon 手势滑动翻页白名单：读取模块设置里的包名集合，注入宿主判断“支持滑动翻页”的列表返回结果。
 * 运行在 Aon 手势相关宿主进程；白名单为空时不安装任何 hook。DexKit 桥仅在 onHook 内有效。
 */
class CustomAonGestureScrollPageWhitelist(val dexKitBridge: DexKitBridge) : YukiBaseHooker() {

    /**
     * 读取白名单并安装两处 hook：先按结构定位新版 `ConfigDataUtils`，在其无参返回 List 的方法里追加白名单；
     * 再拦截 `GestureUtil.getLocalAonAppListTurnPage` 的返回值。前者定位失败记日志后继续安装后者。
     */
    override fun onHook() {
        val pageSet = preferences(ModulePrefs).getStringSet(
            "custom_aon_gesture_scroll_page_whitelist_list", ArraySet()
        )
//        val videoSet = preferences(ModulePrefs).getStringSet(
//            "custom_aon_gesture_video_whitelist_list", ArraySet()
//        )
        if (pageSet.isEmpty()) return

        //Source ConfigDataUtils
        //Search com.ss.android.ugc.aweme / com.smile.gifmaker
        // 按字段类型与方法签名加抖音/快手包名字符串定位配置类
        val configClass = dexKitBridge.findClass {
            matcher {
                fields {
                addForType(classOf<Context>())
                    addForType(classOf<ArrayList<*>>())
                    addForType(classOf<ArrayMap<*,*>>())
                    addForType(classOf<Int>())
                    addForType(classOf<Float>())
                    addForType(classOf<List<*>>())
                }
                methods {
                add { paramTypes(classOf<String>());returnType(classOf<Int>()) }
                    add { paramTypes(classOf<List<*>>());returnType(Void.TYPE) }
                }
                usingStrings("com.ss.android.ugc.aweme", "com.smile.gifmaker")
            }
        }.apply {
            checkDataList("CustomAonGestureScrollPageWhitelist")
        }.singleOrNull()
        if (configClass == null) {
            YLog.error("CustomAonGestureScrollPageWhitelist -> 未找到 ConfigDataUtils 类")
        } else {
            configClass.name.toClass().resolve().apply {
                method {
                    emptyParameters()
                    returnType = List::class
                }.hookAll {
                    after {
                        // 宿主返回的列表含目标视频 App 时把用户白名单并入；空列表或其它 App 列表保持原样
                        runCatching {
                            val res = result<List<String>>() ?: return@runCatching
                            if (res.isEmpty()) return@runCatching
                            result = res.toMutableList().apply {
                                if (contains("com.ss.android.ugc.aweme") || contains("com.smile.gifmaker")) {
                                    addAll(pageSet)
                                }
                            }
                        }.onFailure { YLog.debug("CustomAonGestureScrollPageWhitelist -> 追加配置列表失败", it) }
                    }
                }
            }
        }

        //Source GestureUtil
        "com.oplus.gesture.util.GestureUtil".toClass().resolve().apply {
            firstMethod { name = "getLocalAonAppListTurnPage" }.hook {
                after {
                    // 手势工具的滑动翻页列表直接追加白名单；结果为空时保持原值
                    runCatching {
                        val list = result<List<String>>() ?: return@runCatching
                        result = list.toMutableList().apply {
                            addAll(pageSet)
                        }
                    }.onFailure { YLog.debug("CustomAonGestureScrollPageWhitelist -> 追加手势白名单失败", it) }
                }
            }
//            injectMember {
//                method { name = "getLocalAonAppListPauseOrPlay" }
//                after {
//                    if (videoList.isBlank() || videoList == "None") return@after
//                    val list = result<List<String>>() ?: return@after
//                    result = list.toMutableList().apply {
//                        if (videoList.contains("\n")) {
//                            videoList.replace(" ", "").split("\n")
//                                .forEach { if (it.isNotBlank()) add(it) }
//                        } else add(videoList)
//                    }
//                }
//            }
        }
    }
}