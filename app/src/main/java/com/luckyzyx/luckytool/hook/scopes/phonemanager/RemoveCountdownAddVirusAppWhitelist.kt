package com.luckyzyx.luckytool.hook.scopes.phonemanager

import android.content.DialogInterface
import android.os.CountDownTimer
import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.kavaref.extension.classOf
import com.highcapable.kavaref.extension.isSubclassOf
import com.highcapable.yukihookapi.extension.kavaref.hook
import com.highcapable.yukihookapi.extension.kavaref.toClass
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.luckyzyx.luckytool.utils.DexkitUtils.checkDataList
import org.luckypray.dexkit.DexKitBridge

class RemoveCountdownAddVirusAppWhitelist(val dexKitBridge: DexKitBridge) : YukiBaseHooker() {
    override fun onHook() {
        //c17.0.2 起倒计时监听挪进独立类，按钮置灰与 start() 都在对话框的 onShow 里
        val onShowListener = dexKitBridge.findClass {
            matcher {
                methods {
                    add {
                        name("onShow")
                        paramTypes(classOf<DialogInterface>())
                        addInvoke {
                            declaredClass(classOf<CountDownTimer>())
                            name("start")
                        }
                    }
                }
            }
        }

        if (onShowListener.isNotEmpty()) {
            onShowListener.checkDataList("CountDownTimer onShow", onlyOne = false)

            onShowListener.forEach { data ->
                data.name.toClass().resolve().apply {
                    firstMethod {
                        name = "onShow"
                        parameterCount = 1
                    }.hook {
                        //拦掉监听器：按钮不会置灰，倒计时也不会开始，随时可以再点
                        intercept()
                    }
                }
            }
            return
        }

        //Source DialogCrossActivity
        dexKitBridge.findClass {
            matcher {
                className("com.oplus.phonemanager.common.DialogCrossActivity")
            }
        }.apply {
            checkDataList("DialogCrossActivity")

            val resolver = single().name.toClass().resolve()
            //窗口类里的倒计时字段可能是 CountDownTimer 本体，也可能是它的子类
            resolver.firstFieldOrNull {
                type { it isSubclassOf classOf<CountDownTimer>() }
            } ?: return

            findMethod {
                matcher {
                    paramCount(1..3)
                    //负按钮走的是 cancel()，只有开始倒计时的那个回调才有 start()
                    addInvoke {
                        declaredClass(classOf<CountDownTimer>())
                        name("start")
                    }
                }
            }.apply {
                checkDataList("CountDownTimer start", onlyOne = false)

                forEachIndexed { _: Int, methodData: org.luckypray.dexkit.result.MethodData ->
                    resolver.firstMethod {
                        name = methodData.methodName
                        parameterCount { it in 1..3 }
                    }.hook {
                        intercept()
                    }
                }
            }
        }
    }
}