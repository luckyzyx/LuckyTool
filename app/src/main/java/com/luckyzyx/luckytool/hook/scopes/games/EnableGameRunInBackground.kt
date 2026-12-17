package com.luckyzyx.luckytool.hook.scopes.games

import android.content.Context
import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.kavaref.extension.classOf
import com.highcapable.yukihookapi.extension.kavaref.hook
import com.highcapable.yukihookapi.extension.kavaref.toClass
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.highcapable.yukihookapi.hook.log.YLog
import com.luckyzyx.luckytool.data.AppVerInfo
import com.luckyzyx.luckytool.utils.DexkitUtils.checkDataList
import com.luckyzyx.luckytool.utils.IntentUtils
import com.luckyzyx.luckytool.utils.getOSVersionCode
import com.luckyzyx.luckytool.utils.startMirageWindow
import org.luckypray.dexkit.DexKitBridge

/**
 * 启用游戏后台挂机能力，运行在游戏助手（com.coloros.gamespaceui 等）进程。
 * 1) 把后台挂机面板项的支持标记字段置 true，避免面板项被隐藏；
 * 2) 拦截多用途挂机 Runnable 的开始挂机分支，改为拉起后台运行服务或小窗。
 * 类结构或字段缺失时只记日志并跳过，保留宿主原行为。
 * @param appVer 宿主版本信息，用于判断开始挂机动作值是否为新版分支
 * @param dexKitBridge 宿主 APK 的 DexKit 桥，仅在 [onHook] 内有效
 */
class EnableGameRunInBackground(
    private val appVer: AppVerInfo?, val dexKitBridge: DexKitBridge
) : YukiBaseHooker() {

    /** 按宿主版本确定动作值，依次安装面板项支持标记 hook 与开始挂机 Runnable hook。 */
    override fun onHook() {
        val osCode = getOSVersionCode
        //开始挂机在 Runnable 里的动作值：V10.44.6 起 switch 前面多了一支，从 6 挪到 5
        //只按已验证的版本切换，未知版本沿用旧值，避免误接管其它分支
        val startAction = if ((appVer?.versionCode ?: 0) >= 500440006) 5.toByte() else 6.toByte()

        //Source HangUpUtil.isSupportBackgroundHangUp
        //新版把支持判定内联进后台挂机面板项(GameHungUpItemState)的构造函数，结果写进该类唯一的 boolean 字段
        //该类的 d() 用 !isSupport 算出 mHide，把字段置 true 面板项就不会被隐藏
        //两个锚点串各自至少要命中一个类，空了说明宿主改结构，各自报错后再由下面的交集判定兜底
        val supportNameList = dexKitBridge.findClass {
            matcher { usingStrings("isSupportBackgroundHangUp") }
        }.checkDataList("EnableGameRunInBackground isSupportBackgroundHangUp", onlyOne = false)
            .map { it.name }
        val itemNameList = dexKitBridge.findClass {
            matcher { usingStrings("GameHungUpItemState") }
        }.checkDataList("EnableGameRunInBackground GameHungUpItemState", onlyOne = false)
            .map { it.name }
        val supportClassList = supportNameList.filter { itemNameList.contains(it) }
        val supportClassName = supportClassList.singleOrNull()
        if (supportClassName == null) {
            YLog.error("EnableGameRunInBackground Support Class -> $supportClassList")
        } else {
            val clazz = supportClassName.toClass()
            val supportField = clazz.resolve().firstFieldOrNull {
                type = classOf<Boolean>()
            }
            clazz.resolve().firstConstructor { parameters(Context::class) }.hook {
                after {
                    runCatching {
                        //字段解析结果可复用，但一个 resolver 只能绑定一次实例，每次按当前实例 copy 后再写
                        supportField?.let { it.copy().of(instance).set(true) }
                    }.onFailure { YLog.error("EnableGameRunInBackground Support -> $it") }
                }
            }
        }

        //Source HangUpUtil.startBackgroundHangUp
        //开始挂机被内联进一个多用途 Runnable，靠 byte 动作值选分支，这里只接管开始挂机那一支
        val hangUpClass = dexKitBridge.findClass {
            matcher { usingStrings("startBackgroundHangUp") }
        }.checkDataList("EnableGameRunInBackground HangUp Runnable")
            .singleOrNull()?.name?.toClass() ?: return
        val actionField = hangUpClass.resolve().firstFieldOrNull {
            type = classOf<Byte>()
        }
        val contextField = hangUpClass.resolve().firstFieldOrNull {
            type { Context::class.java.isAssignableFrom(it) }
        }
        hangUpClass.resolve().firstMethod { name = "run";emptyParameters() }.hook {
            before {
                val self = instance
                //动作值与 Context 都按当前实例从预解析字段读取，读取失败时走宿主原实现
                val action = runCatching {
                    actionField?.let { it.copy().of(self).get() } as? Byte
                }.getOrNull()
                if (action != startAction) return@before
                if (osCode >= 34) {
                    runCatching { startMirageWindow(null) }
                        .onFailure { YLog.error("EnableGameRunInBackground -> startMirageWindow failed", it) }
                } else {
                    val context = runCatching {
                        contextField?.let { it.copy().of(self).get() } as? Context
                    }.getOrNull() ?: return@before
                    runCatching { IntentUtils(context).startBackgroundRunServiceV14() }
                        .onFailure { YLog.error("EnableGameRunInBackground -> start service failed", it) }
                }
                result = null
            }
        }
    }
}