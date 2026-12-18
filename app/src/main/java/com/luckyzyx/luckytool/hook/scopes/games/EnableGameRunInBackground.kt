package com.luckyzyx.luckytool.hook.scopes.games

import android.annotation.SuppressLint
import android.content.Context
import android.view.View
import com.highcapable.kavaref.KavaRef.Companion.asResolver
import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.kavaref.extension.classOf
import com.highcapable.yukihookapi.extension.kavaref.hook
import com.highcapable.yukihookapi.extension.kavaref.toClass
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.highcapable.yukihookapi.hook.log.YLog
import com.luckyzyx.luckytool.utils.DexkitUtils.checkDataList
import com.luckyzyx.luckytool.utils.IntentUtils
import com.luckyzyx.luckytool.utils.getOSVersionCode
import com.luckyzyx.luckytool.utils.startMirageWindow
import org.luckypray.dexkit.DexKitBridge

/**
 * 启用游戏后台挂机能力，运行在游戏助手（com.oplus.games 等）进程。
 * 优先适配新版结构：后台挂机面板项支持标记（构造函数写 boolean 字段）与挂机页后台按钮点击接管；
 * 新版结构缺失时分别降级到旧版 HangUpUtil 的支持判定与开始挂机入口。
 * 前台游戏挂机按钮保持宿主原实现，不受影响。
 * @param dexKitBridge 宿主 APK 的 DexKit 桥，仅在 [onHook] 内有效
 */
class EnableGameRunInBackground(val dexKitBridge: DexKitBridge) : YukiBaseHooker() {

    companion object {
        /** 挂机页类名；非混淆类，initView(Context) 里设置前台、后台挂机按钮监听器 */
        const val HANG_UP_FRAGMENT_CLASS = "business.module.hangup.HungUpFragment"

        /** 后台挂机按钮的资源名；按名取 id，避免写死随版本变化的资源 id */
        const val BACKGROUND_BUTTON_ID = "btn_background_hung_up"
    }

    /** 优先安装新版的两个 hook，缺失项交给旧版 HangUpUtil 降级。 */
    override fun onHook() {
        val osCode = getOSVersionCode
        val newSupport = hookNewSupportFlag()
        val newButton = hookNewHangUpButton()
        if (!newSupport || !newButton) {
            hookLegacyHangUpUtil(osCode, support = !newSupport, start = !newButton)
        }
    }

    /**
     * 新版支持标记：把后台挂机面板项(GameHungUpItemState)构造函数写出的 boolean 字段置 true。
     * 该类已被混淆，按字符串锚点交集动态定位；结构不符或加载失败返回 false。
     */
    private fun hookNewSupportFlag(): Boolean {
        val supportNameList = dexKitBridge.findClass {
            matcher { usingStrings("isSupportBackgroundHangUp") }
        }.map { it.name }
        val itemNameList = dexKitBridge.findClass {
            matcher { usingStrings("GameHungUpItemState") }
        }.map { it.name }
        val className = supportNameList.singleOrNull { itemNameList.contains(it) }
            ?: return false
        return runCatching {
            val clazz = className.toClass()
            val supportField = clazz.resolve().firstFieldOrNull {
                type = classOf<Boolean>()
            } ?: return@runCatching false
            val constructor = clazz.resolve().firstConstructorOrNull {
                parameters(Context::class)
            } ?: return@runCatching false
            constructor.hook {
                after {
                    runCatching {
                        //字段解析结果可复用，但一个 resolver 只能绑定一次实例，每次按当前实例 copy 后再写
                        supportField.copy().of(instance).set(true)
                    }.onFailure { YLog.error("EnableGameRunInBackground Support -> $it") }
                }
            }
            true
        }.getOrElse {
            YLog.error("EnableGameRunInBackground Support -> $it")
            false
        }
    }

    /** 新版开始挂机：hook 挂机页 initView(Context)，替换后台挂机按钮的点击监听器；类或方法缺失返回 false。 */
    private fun hookNewHangUpButton(): Boolean {
        val className = dexKitBridge.findClass {
            matcher { className(HANG_UP_FRAGMENT_CLASS) }
        }.singleOrNull()?.name ?: return false
        return runCatching {
            val initView = className.toClass().resolve().firstMethodOrNull {
                name = "initView"
                parameters(Context::class)
            } ?: return@runCatching false
            initView.hook {
                after {
                    runCatching { bindBackgroundButton(instance) }
                        .onFailure { YLog.error("EnableGameRunInBackground -> bind background button failed", it) }
                }
            }
            true
        }.getOrElse {
            YLog.error("EnableGameRunInBackground HangUp Fragment -> $it")
            false
        }
    }

    /** 旧版降级：定位 HangUpUtil 类，按缺失项安装支持判定与开始挂机 hook。 */
    private fun hookLegacyHangUpUtil(osCode: Int, support: Boolean, start: Boolean) {
        runCatching {
            val hangUpClass = dexKitBridge.findClass {
                matcher {
                    addFieldForType(classOf<List<*>>())
                    addMethod { paramCount(0);returnType(classOf<Boolean>()) }
                    addMethod { paramCount(0);returnType(Void.TYPE) }
                    addMethod { paramTypes(classOf<Context>());returnType(Void.TYPE) }
                    usingStrings("HangUpUtil", "isSupportBackgroundHangUp")
                }
            }.checkDataList("EnableGameRunInBackground HangUpUtil").singleOrNull() ?: return@runCatching
            val supportMethod = hangUpClass.findMethod {
                matcher {
                    paramCount(0)
                    returnType(classOf<Boolean>())
                    usingStrings("isSupportBackgroundHangUp")
                }
            }.checkDataList("EnableGameRunInBackground Support").singleOrNull() ?: return@runCatching
            val clazz = supportMethod.className.toClass().resolve()
            if (support) {
                clazz.firstMethod {
                    name = supportMethod.methodName
                    emptyParameters()
                    returnType = Boolean::class
                }.hook {
                    intercept(true)
                }
            }
            if (start) {
                clazz.firstMethod {
                    parameters(Context::class)
                    returnType = Void.TYPE
                }.hook {
                    before {
                        if (osCode >= 34) {
                            startMirageWindow(null)
                        } else {
                            val context = firstArg().get<Context>() ?: return@before
                            IntentUtils(context).startBackgroundRunServiceV14()
                        }
                        result = null
                    }
                }
            }
        }.onFailure { YLog.error("EnableGameRunInBackground HangUpUtil -> $it") }
    }

    /** 经 KavaRef 调用宿主 getView() 取根视图，找到后台挂机按钮并替换点击监听器，点击后直接启动后台挂机。 */
    @SuppressLint("DiscouragedApi")
    private fun bindBackgroundButton(fragment: Any) {
        val root = fragment.asResolver().firstMethodOrNull {
            name = "getView"
            emptyParameters()
            superclass()
        }?.invoke<View>() ?: run {
            YLog.error("EnableGameRunInBackground -> fragment root view not found")
            return
        }
        val context = root.context
        val buttonId = context.resources.getIdentifier(BACKGROUND_BUTTON_ID, "id", context.packageName)
        if (buttonId == 0) {
            YLog.error("EnableGameRunInBackground -> background button id not found: $BACKGROUND_BUTTON_ID")
            return
        }
        val button = root.findViewById<View>(buttonId) ?: run {
            YLog.error("EnableGameRunInBackground -> background button view not found: $buttonId")
            return
        }
        //替换宿主监听器，不再走宿主的多用途挂机 Runnable；前台挂机按钮的监听器不受影响
        button.setOnClickListener(object : View.OnClickListener {
            /** 点击后台挂机按钮时拉起小窗或后台运行服务。 */
            override fun onClick(v: View) {
                runCatching {
                    if (getOSVersionCode >= 34) {
                        startMirageWindow(null)
                    } else {
                        IntentUtils(v.context).startBackgroundRunServiceV14()
                    }
                }.onFailure { YLog.error("EnableGameRunInBackground -> start background hang-up failed", it) }
            }
        })
    }
}