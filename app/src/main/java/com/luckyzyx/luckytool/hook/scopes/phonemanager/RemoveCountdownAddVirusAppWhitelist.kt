package com.luckyzyx.luckytool.hook.scopes.phonemanager

import android.content.DialogInterface
import android.os.CountDownTimer
import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.kavaref.extension.classOf
import com.highcapable.kavaref.extension.isSubclassOf
import com.highcapable.yukihookapi.extension.kavaref.intercept
import com.highcapable.yukihookapi.extension.kavaref.toClass
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.highcapable.yukihookapi.hook.log.YLog
import com.luckyzyx.luckytool.utils.DexkitUtils.checkDataList
import org.luckypray.dexkit.DexKitBridge

/**
 * 手机管家「将应用加入病毒查杀白名单」确认框的 hooker：去掉按钮置灰与倒计时。
 *
 * 确认框原本在 onShow 时启动倒计时，期间确认按钮不可点。这里按宿主版本分两条路径处理：
 * - c17.0.2 起倒计时监听挪进独立类，拦截其 onShow 即可同时阻止按钮置灰和倒计时启动；
 * - 旧版本倒计时直接在对话框类里启动，拦截所有会调用 CountDownTimer.start() 的方法即可。
 */
class RemoveCountdownAddVirusAppWhitelist(val dexKitBridge: DexKitBridge) : YukiBaseHooker() {

    /**
     * 先按新结构定位「onShow 中启动倒计时」的监听器类并全部拦截；找不到时再按旧结构定位
     * DialogCrossActivity，确认存在倒计时字段后拦截其启动倒计时的方法。
     * 定位失败只记日志并跳过，避免影响手机管家其余弹窗。
     */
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
                    firstMethodOrNull {
                        name = "onShow"
                        parameterCount = 1
                    }?.intercept {
                        //拦掉监听器：按钮不会置灰，倒计时也不会开始，随时可以再点
                        null
                    } ?: YLog.error("RemoveCountdownAddVirusAppWhitelist: onShow method not found: ${data.name}")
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

            val dialogClassName = singleOrNull()?.name ?: return
            val resolver = dialogClassName.toClass().resolve()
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
                    resolver.firstMethodOrNull {
                        name = methodData.methodName
                        parameterCount { it in 1..3 }
                    }?.intercept { null } ?: YLog.error(
                        "RemoveCountdownAddVirusAppWhitelist: countdown method not found: ${methodData.methodName}"
                    )
                }
            }
        }
    }
}