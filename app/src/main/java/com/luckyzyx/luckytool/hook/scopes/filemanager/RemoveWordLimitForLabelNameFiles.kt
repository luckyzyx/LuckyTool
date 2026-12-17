package com.luckyzyx.luckytool.hook.scopes.filemanager

import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.kavaref.extension.classOf
import com.highcapable.yukihookapi.extension.kavaref.intercept
import com.highcapable.yukihookapi.extension.kavaref.toClass
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.highcapable.yukihookapi.hook.log.YLog
import com.luckyzyx.luckytool.utils.DexkitUtils.checkDataList
import org.luckypray.dexkit.DexKitBridge

/**
 * 移除文件管理器文件命名对话框（BaseFileNameDialog）的字数上限，运行在 com.oplus.filemanager 进程。
 * 上限由对话框类里的无参方法返回，超限时宿主拿返回值截断输入；这里把该方法改写为 9999。
 * @param dexKitBridge 宿主 APK 的 DexKit 桥，仅在 [onHook] 内有效
 */
class RemoveWordLimitForLabelNameFiles(val dexKitBridge: DexKitBridge) : YukiBaseHooker() {

    /** 定位 BaseFileNameDialog 及返回 50 的限额方法，按类名重新解析 KavaRef 句柄后拦截为 9999。 */
    override fun onHook() {
        //Source BaseFileNameDialog
        dexKitBridge.findClass {
            matcher {
                methods {
                    add { name("onActivityResume") }
                    add { name("onTextChanged") }
                }
                usingStrings("BaseFileNameDialog")
            }
        }.apply {
            checkDataList("BaseFileNameDialog")

            findMethod {
                matcher {
                    paramCount(0)
                    returnType(classOf<Int>())
                    usingNumbers(50)
                }
            }.apply {
                checkDataList("MaxCount")

                //DexKit 只给出类名与方法名，结果唯一时按名字取回 KavaRef 方法并改写返回值
                singleOrNull()?.let { methodData ->
                    val targetClass = methodData.className
                    val targetMethod = methodData.methodName
                    targetClass.toClass().resolve().apply {
                        firstMethodOrNull {
                            name = targetMethod
                            emptyParameters()
                            returnType = Int::class
                        }?.intercept { 9999 } ?: YLog.debug(
                            "RemoveWordLimitForLabelNameFiles -> $targetClass.$targetMethod not found"
                        )
                    }
                }
            }
        }
    }
}