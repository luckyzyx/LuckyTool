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
 * 移除文件管理器压缩、解压与改名对话框的字数上限，运行在 com.oplus.filemanager 进程。
 * 字数上限由输入监听类里的无参方法返回，超限时宿主拿返回值截断输入；这里把该方法改写为 9999。
 * @param dexKitBridge 宿主 APK 的 DexKit 桥，仅在 [onHook] 内有效
 */
class RemoveWordLimitForCompressFiles(val dexKitBridge: DexKitBridge) : YukiBaseHooker() {

    /** 按 onTextChanged 结构定位输入监听类，再在类里找返回 50 的无参限额方法并拦截为 9999。 */
    override fun onHook() {
        //压缩、解压与改名对话框的字符上限都由类里一个无参方法返回，超限时拿返回值截断输入
        dexKitBridge.findClass {
            matcher {
                methods {
                    add { name("onTextChanged") }
                }
            }
        }.apply {
            checkDataList("TextWatcher", onlyOne = false)

            //只在输入监听类里找返回 50 的无参方法
            findMethod {
                matcher {
                    paramCount(0)
                    returnType(classOf<Int>())
                    usingNumbers(50)
                }
            }.apply {
                checkDataList("MaxCount", onlyOne = false)

                //命中多个候选时逐个安装；单个类缺方法只记日志，不中断其余候选
                forEach { data ->
                    data.className.toClass().resolve().apply {
                        firstMethodOrNull {
                            name = data.methodName
                            emptyParameters()
                            returnType = Int::class
                        }?.intercept { 9999 } ?: YLog.debug(
                            "RemoveWordLimitForCompressFiles -> ${data.className}.${data.methodName} not found"
                        )
                    }
                }
            }
        }
    }
}