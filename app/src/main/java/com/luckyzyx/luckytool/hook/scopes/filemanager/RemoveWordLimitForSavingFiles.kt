package com.luckyzyx.luckytool.hook.scopes.filemanager

import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.kavaref.extension.classOf
import com.highcapable.yukihookapi.extension.kavaref.hook
import com.highcapable.yukihookapi.extension.kavaref.hookAll
import com.highcapable.yukihookapi.extension.kavaref.intercept
import com.highcapable.yukihookapi.extension.kavaref.toClass
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.highcapable.yukihookapi.hook.log.YLog
import com.luckyzyx.luckytool.utils.DexkitUtils.checkDataList
import com.luckyzyx.luckytool.utils.getOSVersionCode
import org.luckypray.dexkit.DexKitBridge

/**
 * 移除文件管理器保存/重命名时的字数上限，运行在 com.oplus.filemanager 进程。
 * 按系统版本码分派：高版本走 PickerInputView 新输入控件，低版本并存
 * 「保存到指定目录」改名面板与 ActionModeController 旧控制器，各自按类结构定位上限字段。
 * @param dexKitBridge 宿主 APK 的 DexKit 桥，仅在 [onHook] 内有效
 */
class RemoveWordLimitForSavingFiles(val dexKitBridge: DexKitBridge) : YukiBaseHooker() {

    /** 按系统版本码加载对应的限额 hooker，兼容同一设备上并存的面板实现。 */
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

    /**
     * PickerInputView 输入控件的字数上限改写。
     * 高版本上限字段是 byte（上限 127），旧版本是 int；定位到哪一种就改写哪一种，
     * 在控件构造完成后写入更大的上限值，并同步内层 COUIInputView 的上限，
     * 否则内层仍按 50 字截断默认文件名。
     * @param dexKitBridge 宿主 APK 的 DexKit 桥，仅在 [onHook] 内有效
     */
    class WordLimitForSavingFiles(val dexKitBridge: DexKitBridge) : YukiBaseHooker() {

        /** 定位 PickerInputView 及上限字段；优先按 byte 字段（c17.0.2+）处理，否则按 int 字段（c17.0/c17.0.1）处理。 */
        override fun onHook() {
            //Source PickerInputView
            val pickerClasses = dexKitBridge.findClass {
                matcher {
                    className("com.filemanager.common.view.picker.PickerInputView")
                }
            }.checkDataList("PickerInputView")

            //c17.0.2 起上限字段收成 byte，最多只能放到 127
            val byteLimit = pickerClasses.findField {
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
                //结果唯一时取字段名与所属类，交给 KavaRef 重新解析后安装 hook
                val fieldData = byteLimit.singleOrNull() ?: return
                val targetClass = fieldData.className
                val fieldName = fieldData.fieldName
                targetClass.toClass().resolve().apply {
                    firstConstructor { parameterCount = 3 }.hook {
                        after {
                            //构造后字段已初始化，按字段名与类型重新解析；取不到时保留宿主原上限
                            val field = firstFieldOrNull { name = fieldName; type = Byte::class }
                            if (field == null) {
                                YLog.error("RemoveWordLimitForSavingFiles -> byte field $fieldName not found")
                                return@after
                            }
                            runCatching { field.of(instance).set(Byte.MAX_VALUE) }
                                .onFailure { YLog.error("RemoveWordLimitForSavingFiles -> set byte limit failed", it) }
                        }
                    }
                }
                //外层放到 byte 上限 127，内层同步到同一值
                hookInnerInputView(Byte.MAX_VALUE.toInt())
                return
            }

            //c17.0 / c17.0.1 仍是 int 上限（无参方法报字数、4 参方法校验时读它）
            val intLimit = pickerClasses.findField {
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
            }
            intLimit.checkDataList("MaxCount17")
            val fieldData = intLimit.singleOrNull() ?: return
            val targetClass = fieldData.className
            val fieldName = fieldData.fieldName
            targetClass.toClass().resolve().apply {
                firstConstructor { parameterCount = 3 }.hook {
                    after {
                        val field = firstFieldOrNull { name = fieldName; type = Int::class }
                        if (field == null) {
                            YLog.error("RemoveWordLimitForSavingFiles -> int field $fieldName not found")
                            return@after
                        }
                        runCatching { field.of(instance).set(9999) }
                            .onFailure { YLog.error("RemoveWordLimitForSavingFiles -> set int limit failed", it) }
                    }
                }
            }
            //外层放到 9999，内层同步到同一值
            hookInnerInputView(9999)
        }

        /**
         * 同步内层 COUIInputView 的字数上限。
         * 只改 PickerInputView 外层字段时，内层控件仍保留 50 的上限，
         * 其文本监听会把默认文件名截断回 50 字；这里把内层 50 的上限同步为外层已放宽的值，
         * 其余显式上限不动。定位不到内层控件时不安装，保留原有行为。
         * @param raisedLimit 外层已放宽到的上限（byte 路径 127，int 路径 9999）
         */
        private fun hookInnerInputView(raisedLimit: Int) {
            //Source COUIInputView（类名可能被混淆，按类内字符串与 setMaxCount 方法定位）
            val innerClasses = dexKitBridge.findClass {
                matcher {
                    usingStrings("COUIInputView")
                    methods {
                        add {
                            name("setMaxCount")
                            paramCount(1)
                            paramTypes(classOf<Int>())
                        }
                    }
                }
            }.checkDataList("COUIInputView", onlyOne = false)

            if (innerClasses.isEmpty()) {
                YLog.error("RemoveWordLimitForSavingFiles -> COUIInputView not found, keep original limit")
                return
            }

            innerClasses.forEach { classData ->
                classData.name.toClass().resolve().apply {
                    //宿主在构造后调用 setMaxCount(50) 时同步放宽
                    firstMethodOrNull {
                        name = "setMaxCount"
                        parameters(Int::class)
                    }?.hook {
                        before {
                            if (firstArg().get<Int>() == 50) firstArg().set(raisedLimit)
                        }
                    } ?: YLog.debug(
                        "RemoveWordLimitForSavingFiles -> ${classData.name}.setMaxCount not found"
                    )

                    //上限也可能由布局属性在构造时写入（不走 setMaxCount），构造后按当前值同步一次
                    constructor { }.hookAll {
                        after {
                            runCatching {
                                val clazz = instance.javaClass
                                val current =
                                    clazz.getMethod("getMaxCount").invoke(instance) as? Int
                                if (current == 50) {
                                    clazz.getMethod(
                                        "setMaxCount", Int::class.javaPrimitiveType
                                    ).invoke(instance, raisedLimit)
                                }
                            }.onFailure {
                                YLog.debug(
                                    "RemoveWordLimitForSavingFiles -> sync inner maxCount failed: $it"
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    /**
     * 「保存到指定目录」改名面板的字符上限改写。
     * 同一个方法既卡字符数也卡 UTF-8 字节数，这里只解掉字符数限制，
     * 字节数仍按文件系统上限交给原方法报错。
     * @param dexKitBridge 宿主 APK 的 DexKit 桥，仅在 [onHook] 内有效
     */
    class WordLimitForSavingToDir(val dexKitBridge: DexKitBridge) : YukiBaseHooker() {

        /** 按 charLenExceedLimit 字符串定位改名面板及其 4 参校验方法，字符数不超限时跳过原校验。 */
        override fun onHook() {
            //「保存到指定目录」的改名面板：同一个方法既卡字符数也卡 UTF-8 字节数，超限由原方法弹提示
            val renamePanelClasses = dexKitBridge.findClass {
                matcher {
                    methods {
                        add {
                            paramCount(4)
                            returnType(Void.TYPE)
                            usingStrings("charLenExceedLimit")
                        }
                    }
                }
            }.checkDataList("SelectDirPathRenamePanel")

            val limitData = renamePanelClasses.findMethod {
                matcher {
                    paramCount(4)
                    returnType(Void.TYPE)
                    usingStrings("charLenExceedLimit")
                }
            }.checkDataList("HandleInputLimit").singleOrNull() ?: return

            val targetClass = limitData.className
            val methodName = limitData.methodName
            targetClass.toClass().resolve().apply {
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

    /**
     * 旧版 ActionModeController 的字数上限改写（c16 及以下）。
     * 上限是控制器里的 int 字段，构造器只有 1 个参数；构造返回后把字段改写为 9999。
     * @param dexKitBridge 宿主 APK 的 DexKit 桥，仅在 [onHook] 内有效
     */
    class WordLimitForSavingFilesV16(val dexKitBridge: DexKitBridge) : YukiBaseHooker() {

        /** 定位 ActionModeController 及其 int 上限字段，在单参构造返回后改写字段值。 */
        override fun onHook() {
            //Source ActionModeController（c16 及以下：限制字段在控制器，构造器 1 参）
            val controllerClasses = dexKitBridge.findClass {
                matcher {
                    className("com.oplus.filemanager.picker.controller.ActionModeController")
                }
            }.checkDataList("ActionModeController")

            val fieldData = controllerClasses.findField {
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
            }.checkDataList("MaxCount").singleOrNull() ?: return

            val targetClass = fieldData.className
            val fieldName = fieldData.fieldName
            targetClass.toClass().resolve().apply {
                firstConstructor { parameterCount = 1 }.hook {
                    after {
                        //字段 resolver 每次按当前实例重新解析，取不到时保留宿主原上限
                        val field = firstFieldOrNull { name = fieldName; type = Int::class }
                        if (field == null) {
                            YLog.error("RemoveWordLimitForSavingFiles -> controller field $fieldName not found")
                            return@after
                        }
                        runCatching { field.of(instance).set(9999) }
                            .onFailure { YLog.error("RemoveWordLimitForSavingFiles -> set controller limit failed", it) }
                    }
                }
            }
        }
    }
}