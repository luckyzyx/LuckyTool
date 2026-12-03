package com.luckyzyx.luckytool.hook.scopes.filemanager

import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.kavaref.extension.classOf
import com.highcapable.yukihookapi.extension.kavaref.hook
import com.highcapable.yukihookapi.extension.kavaref.intercept
import com.highcapable.yukihookapi.extension.kavaref.toClass
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.luckyzyx.luckytool.utils.DexkitUtils.checkDataList
import com.luckyzyx.luckytool.utils.getOSVersionCode
import org.luckypray.dexkit.DexKitBridge

class RemoveWordLimitForSavingFiles(val dexKitBridge: DexKitBridge) : YukiBaseHooker() {
    override fun onHook() {
        val osCode = getOSVersionCode
        when {
            osCode >= 40 -> loadHooker(WordLimitForSavingFiles(dexKitBridge))

            else -> {
                //「保存到指定目录」的改名面板先挂，下面控制器找不到落点时不会连带它
                if (osCode >= 33) loadHooker(WordLimitForSavingToDir(dexKitBridge))
                if (osCode >= 37) loadHooker(WordLimitForSavingFilesV16(dexKitBridge))
            }
        }
    }

    class WordLimitForSavingFiles(val dexKitBridge: DexKitBridge) : YukiBaseHooker() {
        override fun onHook() {
            //Source PickerInputView
            dexKitBridge.findClass {
                matcher {
                    className("com.filemanager.common.view.picker.PickerInputView")
                }
            }.apply {
                checkDataList("PickerInputView")

                //c17.0.2 起上限字段收成 byte，最多只能放到 127
                val byteLimit = findField {
                    matcher {
                        type(classOf<Byte>())
                        addReadMethod {
                            paramCount(4)
                            returnType(Void.TYPE)
                        }
                    }
                }

                if (byteLimit.isNotEmpty()) {
                    byteLimit.checkDataList("MaxCount")

                    val fieldName = byteLimit.single().fieldName
                    single().name.toClass().resolve().apply {
                        firstConstructor { parameterCount = 3 }.hook {
                            after {
                                firstField { name = fieldName; type = Byte::class }.of(instance)
                                    .set(Byte.MAX_VALUE)
                            }
                        }
                    }
                    return
                }

                //c17.0 / c17.0.1 仍是 int 上限（无参方法报字数、4 参方法校验时读它）
                findField {
                    matcher {
                        type(classOf<Int>())
                        addReadMethod {
                            paramCount(0)
                            returnType(Void.TYPE)
                        }
                        addReadMethod {
                            paramCount(4)
                            returnType(Void.TYPE)
                        }
                    }
                }.apply {
                    checkDataList("MaxCount17")

                    val fieldName = single().fieldName
                    single().name.toClass().resolve().apply {
                        firstConstructor { parameterCount = 3 }.hook {
                            after {
                                firstField { name = fieldName; type = Int::class }.of(instance)
                                    .set(9999)
                            }
                        }
                    }
                }
            }
        }
    }

    class WordLimitForSavingToDir(val dexKitBridge: DexKitBridge) : YukiBaseHooker() {
        override fun onHook() {
            //「保存到指定目录」的改名面板：同一个方法既卡字符数也卡 UTF-8 字节数，超限由原方法弹提示
            dexKitBridge.findClass {
                matcher {
                    methods {
                        add {
                            paramCount(4)
                            returnType(Void.TYPE)
                            usingStrings("charLenExceedLimit")
                        }
                    }
                }
            }.apply {
                checkDataList("SelectDirPathRenamePanel")

                findMethod {
                    matcher {
                        paramCount(4)
                        returnType(Void.TYPE)
                        usingStrings("charLenExceedLimit")
                    }
                }.apply {
                    checkDataList("HandleInputLimit")

                    val methodName = single().methodName
                    single().name.toClass().resolve().apply {
                        firstMethod {
                            name = methodName
                            parameterCount = 4
                            returnType = Void.TYPE
                        }.intercept {
                            //参数 0 是字符数、1 是 UTF-8 字节数；字节数超 255 是文件系统上限，交给原方法报错
                            if ((arg(1) as? Int ?: 0) <= 255) null else proceed()
                        }
                    }
                }
            }
        }
    }

    class WordLimitForSavingFilesV16(val dexKitBridge: DexKitBridge) : YukiBaseHooker() {
        override fun onHook() {
            //Source ActionModeController（c16 及以下：限制字段在控制器，构造器 1 参）
            dexKitBridge.findClass {
                matcher {
                    className("com.oplus.filemanager.picker.controller.ActionModeController")
                }
            }.apply {
                checkDataList("ActionModeController")

                findField {
                    matcher {
                        type(classOf<Int>())
                        addReadMethod {
                            paramCount(0)
                            returnType(Void.TYPE)
                        }
                        addReadMethod {
                            paramCount(4)
                            returnType(Void.TYPE)
                        }
                    }
                }.apply {
                    checkDataList("MaxCount")

                    val fieldName = single().fieldName
                    single().name.toClass().resolve().apply {
                        firstConstructor { parameterCount = 1 }.hook {
                            after {
                                firstField { name = fieldName; type = Int::class }.of(instance)
                                    .set(9999)
                            }
                        }
                    }
                }
            }
        }
    }
}