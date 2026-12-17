package com.luckyzyx.luckytool.hook.scopes.keyguardclock

import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.kavaref.extension.classOf
import com.highcapable.yukihookapi.extension.kavaref.toClass
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.highcapable.yukihookapi.hook.log.YLog
import com.luckyzyx.luckytool.utils.DexkitUtils.checkDataList
import com.luckyzyx.luckytool.utils.ModulePrefs
import org.luckypray.dexkit.DexKitBridge

/**
 * 锁屏时钟红色模式：通过 DexKit 定位宿主品牌/地区工具类里的布尔字段，在装载时按模块设置
 * 写入该字段，控制锁屏时钟是否走红色样式。运行在锁屏时钟宿主进程；类或字段定位失败只记日志，
 * 不改动宿主原值。
 */
class KeyGuardcLockRedMode(val dexKitBridge: DexKitBridge) : YukiBaseHooker() {

    /**
     * 读取 `lock_screen_clock_redone_mode` 并监听 dataChannel 更新，随后定位并写入宿主布尔字段。
     * 字段只在 onHook 装载时按当时取值写入一次，之后 dataChannel 的更新不会重新下发；
     * 模式不是 "1"/"2" 时不写字段。`dexKitBridge` 仅在本次回调内有效。
     */
    override fun onHook() {
        var redMode = preferences(ModulePrefs).getString("lock_screen_clock_redone_mode", "0")
        dataChannel.wait<String>("lock_screen_clock_redone_mode") { redMode = it }

        //Source CustomizedTextView -> BrandUtils
        // 先按品牌/地区系统属性字符串定位工具类，再找「无参读取方法读取、且读取方法里出现常量 1」的布尔字段
        val brandClass = dexKitBridge.findClass {
            matcher {
                addFieldForType(classOf<Boolean>())
                usingStrings("ro.oplus.image.system_ext.brand", "ro.oplus.image.system_ext.area")
            }
        }.apply {
            checkDataList("KeyGuardcLockRedMode Clazz")
        }.singleOrNull()
        if (brandClass == null) {
            YLog.error("KeyGuardcLockRedMode -> 未找到品牌工具类")
            return
        }
        val redField = brandClass.findField {
            matcher {
                type(classOf<Boolean>())
                addReadMethod {
                    paramCount(1)
                    returnType(Void.TYPE)
                    usingStrings("1")
                    usingNumbers(1)
                }
            }
        }.apply {
            checkDataList("KeyGuardcLockRedMode Field")
        }.singleOrNull()
        if (redField == null) {
            YLog.error("KeyGuardcLockRedMode -> 未找到红色模式字段")
            return
        }
        redField.className.toClass(initialize = true).resolve().apply {
            firstField {
                name = redField.fieldName
                type = Boolean::class
            }.set(
                when (redMode) {
                    "1" -> true
                    "2" -> false
                    else -> return
                }
            )
        }
    }
}