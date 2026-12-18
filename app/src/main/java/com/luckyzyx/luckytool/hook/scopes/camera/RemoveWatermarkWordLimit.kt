package com.luckyzyx.luckytool.hook.scopes.camera

import android.text.Spanned
import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.kavaref.extension.classOf
import com.highcapable.yukihookapi.extension.kavaref.hook
import com.highcapable.yukihookapi.extension.kavaref.toClass
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.highcapable.yukihookapi.hook.log.YLog
import com.luckyzyx.luckytool.utils.DexkitUtils.checkDataList
import org.luckypray.dexkit.DexKitBridge

/**
 * 解除相机水印文字的字数上限。
 *
 * 定位水印设置页中用于长度校验的 filter 方法，执行前直接返回输入文本，
 * 跳过宿主的字数上限判断与超限提示。
 *
 * @property dexKitBridge 仅在 [onHook] 执行期间有效的 DexKit 桥，用于定位水印字数校验方法
 */
class RemoveWatermarkWordLimit(val dexKitBridge: DexKitBridge) : YukiBaseHooker() {

    /** 定位一至两个水印设置页的 filter 方法并全部拦截为返回原文本 */
    override fun onHook() {
        //Source CameraSubSettingFragment -> camera_namelength_outofrange -> filter
        //Source CameraSloganSettingFragment -> camera_namelength_outofrange -> filter
        dexKitBridge.findClass {
            matcher {
                usingStrings("")
            }
        }.apply {
            checkDataList("RemoveWatermarkWordLimit class", false)
            findMethod {
                matcher {
                    name("filter")
                    paramTypes(
                        classOf<CharSequence>(), classOf<Int>(), classOf<Int>(),
                        classOf<Spanned>(), classOf<Int>(), classOf<Int>()
                    )
                    returnType(classOf<CharSequence>())
                    usingStrings("")
                    addInvoke {
                        paramCount(2..3)
                        returnType(Void.TYPE)
                    }
                }
            }.apply {
                checkDataList("RemoveWatermarkWordLimit", false)
                //旧版本两个设置页各实现一次 filter（共 2 个），其他版本只有一个；两种形态都要兼容
                val targets = if (size == 2) toList() else listOfNotNull(singleOrNull())
                if (targets.isEmpty()) {
                    YLog.error("RemoveWatermarkWordLimit -> 未找到可挂载的 filter 方法")
                }
                targets.forEach { data ->
                    data.className.toClass().resolve().apply {
                        firstMethod {
                            name = "filter"
                            parameters(
                                CharSequence::class, Int::class, Int::class,
                                Spanned::class, Int::class, Int::class
                            )
                            returnType = CharSequence::class
                        }.hook {
                            before {
                                //直接返回输入文本，绕过字数上限判断与超限提示
                                result = firstArg().get<CharSequence>() ?: return@before
                            }
                        }
                    }
                }
            }
        }
    }
}