package com.luckyzyx.luckytool.hook.scopes.gallery

import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.kavaref.extension.classOf
import com.highcapable.yukihookapi.extension.kavaref.hook
import com.highcapable.yukihookapi.extension.kavaref.toClass
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.luckyzyx.luckytool.utils.DexkitUtils.checkDataList
import org.luckypray.dexkit.DexKitBridge

/**
 * 移除图库 AI 消除/全景分割保存时的内容敏感限制，运行在 com.coloros.gallery 进程。
 * 两组 hook 分别定位信息类与保存条目类的构造器：把 boolean 内容敏感参数置 false、
 * 枚举参数置 null，并在保存条目构造时把末尾 boolean 标记置 true。
 * @param dexKitBridge 宿主 APK 的 DexKit 桥，仅在 [onHook] 内有效
 */
class RemoveAIGCEliminationLimit(val dexKitBridge: DexKitBridge) : YukiBaseHooker() {

    /** 定位 EliminateDetectInfo/PanoramicSegmentationInfo 类，构造前清掉内容敏感标记。 */
    override fun onHook() {
        //Source EliminateDetectInfo / PanoramicSegmentationInfo
        dexKitBridge.findClass {
            matcher {
                addFieldForType(classOf<Boolean>())
                addMethod { name("equals") }
                addMethod { name("hashCode") }
                addMethod { name("toString") }
                usingStrings("Info", "isContentSensitive")
            }
        }.checkDataList("EliminateDetectInfo").singleOrNull()?.let { classData ->
            classData.name.toClass().resolve().apply {
                firstConstructor { parameters { it.contains(classOf<Boolean>()) } }.hook {
                    before {
                        //逐个参数清理：boolean 置 false，枚举置 null，避免宿主据此判定内容敏感
                        args.forEachIndexed { index, it ->
                            if (it is Boolean) arg(index).set(false)
                            if (it?.javaClass?.isEnum == true) arg(index).set(null)
                        }
                    }
                }
            }
        }

        //Source EliminateStack / PanoramicSegmentationStack
        dexKitBridge.findClass {
            matcher {
                addFieldForType(classOf<Int>())
                addFieldForType(classOf<String>())
                addFieldForType(classOf<Boolean>())
                addMethod { name("equals") }
                addMethod { name("hashCode") }
                addMethod { name("toString") }
                usingStrings("EliminateSaveEntry", "isContentSensitive")
            }
        }.checkDataList("EliminateSaveEntry").singleOrNull()?.let { classData ->
            classData.name.toClass().resolve().apply {
                firstConstructor { parameters { it.contains(classOf<Boolean>()) } }.hook {
                    before {
                        //先清内容敏感标记，再把末尾 boolean（保存标记）置 true
                        args.forEachIndexed { index, it ->
                            if (it is Boolean) arg(index).set(false)
                            if (it?.javaClass?.isEnum == true) arg(index).set(null)
                        }
                        if (lastArg().get() is Boolean) lastArg().set(true)
                    }
                }
            }
        }
    }
}