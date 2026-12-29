package com.luckyzyx.luckytool.hook.scopes.games

import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.kavaref.extension.VariousClass
import com.highcapable.kavaref.extension.classOf
import com.highcapable.yukihookapi.extension.kavaref.intercept
import com.highcapable.yukihookapi.extension.kavaref.toClassOrNull
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.highcapable.yukihookapi.hook.log.YLog
import com.luckyzyx.luckytool.utils.DexkitUtils.checkDataList
import org.luckypray.dexkit.DexKitBridge
import org.luckypray.dexkit.query.matchers.MethodMatcher
import java.lang.reflect.Modifier

/**
 * 在游戏助手（com.oplus.games）中启用 X 模式。新版只改内层背夹连接结果，
 * 由外层继续检查支持条件、更新缓存和使用统计。
 * @param dexKitBridge 仅在 [onHook] 定位宿主方法和协程类时使用
 */
class EnableXModeFeature(private val dexKitBridge: DexKitBridge) : YukiBaseHooker() {

    private companion object {
        /** 旧版未混淆的背夹功能类，按 V8、V9 的顺序匹配。 */
        const val HELPER = "business.module.perfmode.CoolingBackClipHelper"
        const val FEATURE = "business.module.perfmode.CoolingBackClipFeature"

        /** 内层连接检测使用的日志标签。 */
        const val OPLUS_TAG = "CoolingBackClipOplusFeature"
    }

    /** 保留旧版方法的执行和返回值覆盖，找不到旧入口时再定位混淆后的内层检测。 */
    override fun onHook() {
        //Source CoolingBackClipHelper / CoolingBackClipFeature
        val legacy = VariousClass(HELPER, FEATURE).toClassOrNull()?.resolve()?.firstMethodOrNull {
            parameterCount = 1
            returnType = Any::class
        }
        if (legacy != null) {
            legacy.intercept {
                proceed()
                true
            }
            return
        }

        val loader = hostClassLoader ?: run {
            YLog.error("EnableXModeFeature -> 取不到宿主类加载器")
            return
        }
        hookOplusConnection(loader)
    }

    /** 只让 X 模式的 isConnectCool 协程读到已连接，realme 背夹共用的检测仍走原逻辑。 */
    private fun hookOplusConnection(loader: ClassLoader) {
        //Source CoolingBackClipOplusFeature.isConnectCool (11.2.2)
        // 日志字符串按 DEX 原文精确匹配，保留连续空格和末尾空格。
        val callerMatcher = MethodMatcher().apply {
            paramCount(1)
            returnType(classOf<Any>())
            usingEqStrings("CoolingBackClipFeature", "isConnectCool  result:")
        }
        val target = dexKitBridge.findClass {
            matcher { usingEqStrings(OPLUS_TAG) }
        }.checkDataList("EnableXModeFeature Oplus", onlyOne = false).findMethod {
            matcher {
                modifiers(Modifier.PUBLIC or Modifier.FINAL)
                paramCount(1)
                returnType(classOf<Any>())
                usingEqStrings(
                    OPLUS_TAG,
                    "isConnectCool ,type :",
                    "isConnectCool ,size: ",
                    "isConnectCool ,Exception :"
                )
                addInvoke("Landroid/bluetooth/BluetoothManager;->getConnectedDevices(I)Ljava/util/List;")
                addCaller(callerMatcher)
            }
        }.checkDataList("EnableXModeFeature Oplus isConnectCool").singleOrNull() ?: return

        // addCaller 只约束搜索。外层用自身和续体构造协程，两处内层调用都传入该协程实例。
        val caller = target.callers.findMethod {
            matcher(callerMatcher)
        }.checkDataList("EnableXModeFeature isConnectCool caller").singleOrNull() ?: return
        val constructorParams = listOf(caller.className, caller.paramTypeNames.single())
        val continuationClass = caller.invokes.singleOrNull {
            it.isConstructor && it.paramTypeNames == constructorParams
        }?.getClassInstance(loader) ?: run {
            YLog.error("EnableXModeFeature -> 无法唯一定位 isConnectCool 协程类")
            return
        }

        target.getMethodInstance(loader).intercept {
            if (firstArg()?.javaClass == continuationClass) true else proceed()
        }
    }
}