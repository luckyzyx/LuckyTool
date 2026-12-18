package com.luckyzyx.luckytool.hook.scopes.settings

import android.annotation.SuppressLint
import android.content.Context
import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.kavaref.extension.classOf
import com.highcapable.yukihookapi.extension.kavaref.intercept
import com.highcapable.yukihookapi.extension.kavaref.toClass
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.highcapable.yukihookapi.hook.log.YLog
import com.luckyzyx.luckytool.BuildConfig
import com.luckyzyx.luckytool.utils.DexkitUtils.checkDataList
import com.luckyzyx.luckytool.utils.safeOfNull
import org.luckypray.dexkit.DexKitBridge
import org.luckypray.dexkit.query.enums.StringMatchType
import java.io.InputStream

/**
 * 修复「应用专属媒体音量」页面的动画资源加载，运行在设置进程。
 * 宿主按 .json 路径加载多应用音量动画而 assets 中缺少对应文件时，改用模块自带的 raw 资源解析；
 * 资源解析方法由 DexKit 按参数类型与 .zip/.lottie 字符串定位。
 * @property dexKitBridge 仅在 onHook 执行期间有效的 DexKit 桥
 */
class FixAppSpecificMediaVolumePage(val dexKitBridge: DexKitBridge) : YukiBaseHooker() {
    /** 定位动画资源解析方法并拦截它的加载入口 */
    @SuppressLint("DiscouragedApi")
    override fun onHook() {
        //Source EffectiveCompositionFactory
        dexKitBridge.findClass {
            matcher {
                className("com.oplus.anim", StringMatchType.StartsWith)
            }
        }.apply {
            // 前缀匹配会命中多个动画工厂类，多结果属于正常预期，仅记录数量
            checkDataList("FixAppSpecificMediaVolumePage class", onlyOne = false)
        }.findMethod {
            matcher {
                paramTypes(classOf<Context>(), classOf<String>(), classOf<String>())
                usingStrings(".zip", ".lottie")
            }
        }.apply {
            checkDataList("FixAppSpecificMediaVolumePage")
            singleOrNull()?.apply {
                // apply 的 receiver 是宿主方法数据，先取出方法名再切到类解析作用域
                val targetMethodName = methodName
                className.toClass().resolve().apply {
                    firstMethod {
                        //fromAssetSync
                        name = targetMethodName
                        parameters(Context::class, String::class, String::class)
                    }.intercept {
                        val context = firstArg<Context>() ?: return@intercept proceed()
                        val path = arg<String>(1) ?: ""
                        val key = lastArg<String>() ?: ""
                        // 只接管应用专属媒体音量动画，其余资源保持宿主原实现
                        if (path.contains("multi_app_volume").not()) return@intercept proceed()

                        // 宿主 assets 中存在该文件时无需接管
                        val assetsInputStream = safeOfNull { context.assets.open(path) }
                        if (assetsInputStream != null) return@intercept proceed()

                        if (!path.endsWith(".zip") && !path.endsWith(".lottie")) {
                            // 普通 .json：按文件名查模块 raw 资源，找不到就放行原实现
                            val resName = path.substringAfter("/").substringBefore(".json")
                            val resId = module.resources.getIdentifier(
                                resName, "raw", BuildConfig.APPLICATION_ID
                            )
                            if (resId == 0) return@intercept proceed()
                            val rawInputStream = safeOfNull {
                                module.resources.openRawResource(resId)
                            } ?: return@intercept proceed()
                            // 运行期回调里用 OrNull 查找解析方法，缺失时记录日志并退回宿主原实现
                            val jsonParser = firstMethodOrNull {
//                                name = "fromJsonInputStreamSync"
                                parameters(InputStream::class, String::class)
                                returnType = method.returnType
                            } ?: run {
                                YLog.error("FixAppSpecificMediaVolumePage 未找到 InputStream 解析方法")
                                return@intercept proceed()
                            }
                            jsonParser.invoke(rawInputStream, key)
                                ?: return@intercept proceed()
                        } else {
                            // zip/lottie 资源不由模块提供，直接走原实现
                            proceed()
                        }
                    }
                }
            }
        }
    }
}