package com.luckyzyx.luckytool.hook.scopes.systemui

import com.highcapable.kavaref.extension.classOf
import com.highcapable.yukihookapi.extension.kavaref.hook
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.highcapable.yukihookapi.hook.log.YLog
import com.luckyzyx.luckytool.utils.DexkitUtils.checkDataList
import com.luckyzyx.luckytool.utils.ModulePrefs
import org.luckypray.dexkit.DexKitBridge

/**
 * 关闭低电量时自动进入超级省电模式的倒计时。
 * 运行在 systemui 进程：通过 DexKit 定位 OplusSuperSaveControllerImpl 的自动进入/退出方法，
 * 在其执行前把参数中的充电状态改为 true，跳过低电量自动进入；定位或宿主加载器缺失时只记日志并跳过。
 */
class RemoveAutoEnterSuperPowerSave(
    /** DexKit 桥，仅在 onHook 执行期间有效，用于定位自动进入超级省电的方法 */
    val dexKitBridge: DexKitBridge
) : YukiBaseHooker() {
    /** 读取开关并监听运行期配置更新，再定位并拦截自动进入超级省电的方法。 */
    override fun onHook() {
        var isEnable = preferences(ModulePrefs)
            .getBoolean("remove_auto_enter_super_power_save", false)
        // 设置变化时实时更新开关，回调里只做赋值
        dataChannel.wait<Boolean>("remove_auto_enter_super_power_save") {
            isEnable = it
        }

        // 宿主类加载器取不到时无法实例化定位到的方法，记日志并放弃安装
        val classLoader = hostClassLoader ?: run {
            YLog.error("RemoveAutoEnterSuperPowerSave: 取不到宿主 ClassLoader，跳过")
            return
        }

        //Source OplusSuperSaveControllerImpl
        // 按特征字符串与 getSuperSaveState 调用定位实现类，再在类内按参数与返回类型取方法
        dexKitBridge.findClass {
            matcher {
                addMethod {
                    paramTypes(
                        classOf<Int>(), classOf<Boolean>(), classOf<Boolean>()
                    )
                    returnType(Void.TYPE)
                    usingStrings("batteryValueMin")
                    addInvoke { name("getSuperSaveState") }
                }
                usingStrings("persist.vendor.battery_value_min", "SuperSaveControllerImpl")
            }
        }.apply {
            checkDataList("RemoveAutoEnterSuperPowerSave")
            findMethod {
                matcher {
                    paramTypes(classOf<Int>(), classOf<Boolean>(), classOf<Boolean>())
                    returnType(Void.TYPE)
                    usingStrings("batteryValueMin")
                    addInvoke { name("getSuperSaveState") }
                }
            }.apply {
                checkDataList("autoEnterOrExitSuperSave")
                singleOrNull()?.getMethodInstance(classLoader)?.hook {
                    before {
                        //低电量分支的充电状态用于跳过自动进入倒计时。
                        if (isEnable) arg(2).set(true)
                    }
                }
            }
        }
    }
}