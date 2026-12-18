package com.luckyzyx.luckytool.hook.scopes.camera

import android.content.Context
import com.highcapable.kavaref.KavaRef.Companion.asResolver
import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.kavaref.condition.type.VagueType
import com.highcapable.kavaref.extension.classOf
import com.highcapable.yukihookapi.extension.kavaref.hook
import com.highcapable.yukihookapi.extension.kavaref.intercept
import com.highcapable.yukihookapi.extension.kavaref.interceptAll
import com.highcapable.yukihookapi.extension.kavaref.toClass
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.highcapable.yukihookapi.hook.log.YLog
import com.luckyzyx.luckytool.utils.DexkitUtils.checkDataList
import com.luckyzyx.luckytool.utils.ModulePrefs
import org.luckypray.dexkit.DexKitBridge

/**
 * 自定义相机机型水印。
 *
 * 读取模块设置中的水印文案，分别处理水印生成结果里的 OnePlus 识别串、
 * 机型名称读取方法的返回值，以及会清除中文的水印文案处理方法的返回值。
 *
 * @property dexKitBridge 仅在 [onHook] 执行期间有效的 DexKit 桥，用于定位水印相关类与方法
 */
class CustomModelWaterMark(val dexKitBridge: DexKitBridge) : YukiBaseHooker() {

    /** 读取水印文案并挂载机型水印相关的三组 hook */
    override fun onHook() {
        //模块设置中的自定义水印文案；留空或 None 表示不修改水印
        val waterMark = preferences(ModulePrefs).getString("custom_model_watermark", "None")
        if (waterMark.isBlank() || waterMark == "None") return

        //Source BaseWatermarkPresenter / BaseWatermarkCreator
        dexKitBridge.findClass {
            matcher {
                usingStrings("key_watermark_part_a_line", "key_watermark_part_b_line")
            }
        }.apply {
            checkDataList("CustomModelWaterMark Shot class", false)
            findMethod {
                matcher {
                    paramTypes(classOf<Context>(), classOf<Float>(), null, null)
                    usingStrings("key_watermark_part_a_line", "key_watermark_part_b_line")
                    usingNumbers(0.03F, 0.007F)
                }
            }.apply {
                checkDataList("CustomModelWaterMark Shot")
                singleOrNull()?.let { data ->
                    data.className.toClass().resolve().apply {
                        firstMethod {
                            name(data.methodName)
                            parameters(Context::class, Float::class, VagueType, VagueType)
                            returnType(data.returnTypeName)
                        }.hook {
                            after {
                                val hashMap = result<HashMap<String, Any>>() ?: return@after
                                //两行水印各自持有文案容器，只替换其中包含 OnePlus 默认识别串的条目
                                hashMap["key_watermark_part_a_line"]?.let {
                                    replaceWatermarkSlogan(it, waterMark)
                                }
                                hashMap["key_watermark_part_b_line"]?.let {
                                    replaceWatermarkSlogan(it, waterMark)
                                }
                            }
                        }
                    }
                }
            }
        }

        //Source MarketUtil / MarketNameInfo
        dexKitBridge.findClass {
            matcher {
                usingStrings(
                    "", "ro.vendor.oplus.market.enname", "ro.vendor.oplus.market.name"
                )
            }
        }.apply {
            checkDataList("CustomModelWaterMark MarketName class", false)
            findMethod {
                matcher {
                    paramCount(0)
                    returnType(classOf<String>())
                    usingStrings(
                        "", "ro.vendor.oplus.market.enname", "ro.vendor.oplus.market.name"
                    )
                }
            }.apply {
                checkDataList("CustomModelWaterMark MarketName", false)
                //同一实现可能出现在多个类里，逐个拦截所有读取机型名称的无参方法
                forEach { data ->
                    data.className.toClass().resolve().apply {
                        firstMethod {
                            name = data.methodName
                            emptyParameters()
                            returnType = String::class
                        }.intercept { waterMark }
                    }
                }
            }
        }

        //Source WatermarkHelper / WatermarkSingleton
        dexKitBridge.findClass {
            matcher {
                usingStrings("[\u4e00-\u9fa5]", "")
            }
        }.apply {
            checkDataList("CustomModelWaterMark RemoveChineseOfString class", false)
            findMethod {
                matcher {
                    returnType(classOf<String>())
                    usingStrings("[\u4e00-\u9fa5]", "")
                }
            }.apply {
                checkDataList("CustomModelWaterMark RemoveChineseOfString")
                //宿主会用正则剔除中文，这里直接返回自定义水印文案，保留用户输入的全部字符
                singleOrNull()?.let { data ->
                    data.className.toClass().resolve().apply {
                        method {
                            name = data.methodName
                            returnType = String::class
                        }.interceptAll { waterMark }
                    }
                }
            }
        }
    }

    /**
     * 替换水印文案容器内部 ArrayList 中的 OnePlus 默认识别串。
     *
     * 容器的实际类型随宿主版本变化，运行期按值对象查找 ArrayList 字段；
     * 字段缺失时记录错误并保留宿主原数据。
     *
     * @param holder 水印文案容器对象
     * @param waterMark 要替换成的自定义水印文案
     */
    private fun replaceWatermarkSlogan(holder: Any, waterMark: String) {
        val list = holder.asResolver().firstFieldOrNull { type = ArrayList::class }
            ?.get<ArrayList<String>>()
        if (list == null) {
            YLog.error("CustomModelWaterMark -> 未找到 ArrayList 水印字段")
            return
        }
        list.replaceAll { if (it.contains("Shot on OnePlus")) waterMark else it }
    }
}