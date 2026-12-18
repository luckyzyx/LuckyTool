package com.luckyzyx.luckytool.hook.scopes.battery

import android.content.BroadcastReceiver
import android.content.Context
import android.content.SharedPreferences
import android.os.Handler
import android.os.PowerManager
import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.kavaref.extension.classOf
import com.highcapable.yukihookapi.extension.kavaref.intercept
import com.highcapable.yukihookapi.extension.kavaref.toClass
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.highcapable.yukihookapi.hook.log.YLog
import com.luckyzyx.luckytool.utils.DexkitUtils.checkDataList
import org.luckypray.dexkit.DexKitBridge

/**
 * 关闭启动器的高温保护提示。
 *
 * 通过 DexKit 匹配同时持有热保护上下文、处理器等字段并包含 handleMessage 的类，
 * 拦截其 3 参构造函数直接返回 null，使高温关机提示与对话框不再被创建。
 *
 * @property dexKitBridge 仅在 [onHook] 执行期间有效的 DexKit 桥，用于定位目标类
 */
class LauncherHighTempreatureProtection(val dexKitBridge: DexKitBridge) : YukiBaseHooker() {

    /** 模块设置项的键名，用于标识当前高温保护 hook 的开关状态 */
    val key = "LauncherHighTempreatureProtection"

    /**
     * 定位热保护处理器类并跳过它的 3 参构造函数。
     *
     * 类不存在或匹配不唯一时由 [checkDataList] 记录日志并放弃挂载，不会中断同进程其他 hook。
     */
    override fun onHook() {
        //Source ThermalHandler high_temperature_shutdown_message / high_temperature_dialog_auto
        //Key oplus_settings_hightemp_protect 1004
        dexKitBridge.findClass {
            matcher {
                fields {
                    addForType(classOf<Int>())
                    addForType(classOf<Context>())
                    addForType(classOf<Handler>())
                    addForType(classOf<PowerManager>())
                    addForType(classOf<SharedPreferences>())
                    addForType(classOf<BroadcastReceiver>())
                }
                methods {
                    add { name("handleMessage") }
                    add { paramTypes(classOf<Context>()) }
                    add { paramTypes(classOf<Int>(), classOf<Int>()) }
                }
            }
        }.apply {
            checkDataList("LauncherHighTempreatureProtection")
            //构造函数没有返回值，无法用返回值表达「不创建」；跳过原构造即可阻止实例化
            singleOrNull()?.name?.toClass()?.resolve()?.apply {
                firstConstructor { parameterCount = 3 }.intercept { null }
            } ?: YLog.error("LauncherHighTempreatureProtection -> 未唯一命中热保护处理器类")
        }
    }
}