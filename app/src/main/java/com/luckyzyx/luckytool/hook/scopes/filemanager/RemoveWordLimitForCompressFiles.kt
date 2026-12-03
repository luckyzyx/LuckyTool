package com.luckyzyx.luckytool.hook.scopes.filemanager

import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.kavaref.extension.classOf
import com.highcapable.yukihookapi.extension.kavaref.hook
import com.highcapable.yukihookapi.extension.kavaref.toClass
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.luckyzyx.luckytool.utils.DexkitUtils.checkDataList
import org.luckypray.dexkit.DexKitBridge

class RemoveWordLimitForCompressFiles(val dexKitBridge: DexKitBridge) : YukiBaseHooker() {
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

                forEach { data ->
                    data.className.toClass().resolve().apply {
                        firstMethod {
                            name = data.methodName
                            emptyParameters()
                            returnType = Int::class
                        }.hook {
                            intercept(9999)
                        }
                    }
                }
            }
        }
    }
}