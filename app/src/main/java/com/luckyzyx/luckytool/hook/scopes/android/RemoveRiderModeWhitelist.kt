package com.luckyzyx.luckytool.hook.scopes.android

import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.yukihookapi.extension.kavaref.hook
import com.highcapable.yukihookapi.extension.kavaref.intercept
import com.highcapable.yukihookapi.extension.kavaref.toClass
import com.highcapable.yukihookapi.extension.kavaref.toClassOrNull
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.highcapable.yukihookapi.hook.log.YLog
import com.luckyzyx.luckytool.utils.ModulePrefs

/**
 * 移除骑行模式白名单：把服务持有的白名单集合替换为 contains 恒真的实现，
 * 让任意应用进入前台都视为骑行应用并触发高能户外模式；同时绕过亮度增强管线的白名单判断。
 */
object RemoveRiderModeWhitelist : YukiBaseHooker() {

    /** 读取开关并按需安装骑行模式服务与亮度增强管线的拦截 */
    override fun onHook() {
        val isEnable = preferences(ModulePrefs).getBoolean("remove_rider_mode_whitelist", false)
        if (!isEnable) return

        //Source OplusRiderModeService
        //把 mRiderPackages 换成 contains 恒为 true 的集合：任何 App 进入前台都会命中白名单并激活高能户外模式；
        //clear/add 沿用 HashSet 原实现，RomUpdateHelper 更新 riderPackage.xml 的解析流程不受影响。
        "com.android.server.OplusRiderModeService".toClass().resolve().apply {
            /** 把指定服务实例的 mRiderPackages 替换为恒真集合；由运行期回调调用，字段缺失只记日志跳过 */
            fun patchService(service: Any?) {
                if (service == null) return
                val field = firstFieldOrNull { name = "mRiderPackages" }
                if (field == null) {
                    YLog.error("RemoveRiderModeWhitelist mRiderPackages missing")
                    return
                }
                field.of(service).set(
                    object : HashSet<String>() {
                        override fun contains(element: String): Boolean = true
                    },
                )
            }

            firstMethod { name = "getInstance" }.hook {
                after {
                    patchService(result<Any>())
                }
            }

            //getInstance 在 hook 生效前已执行时单例已存在，直接从静态字段取到再补丁
            patchService(firstField { name = "sOplusRiderModeService" }.get())
        }

        //Source OplusFeatureRiderMode
        //亮度增强只对 provider 下发的支持列表生效，绕过 mApps.contains 白名单让任意 App 都能走增强分支。
        //显示后处理管线在部分机型可能被裁剪，这里不存在就静默跳过，不影响上面的激活路径。
        "com.android.server.display.feature.postprocess.OplusFeatureRiderMode".toClassOrNull()
            ?.resolve()?.apply {
                firstMethod {
                    name = "onAppEnter"
                    parameters(String::class)
                }.intercept {
                    val enterApp = firstArg<String>()
                    if (enterApp.isNullOrEmpty()) {
                        return@intercept proceed()
                    }
                    // 运行期全部使用 *OrNull 查找，任一依赖缺失都回退宿主原实现
                    val enabledField = firstFieldOrNull { name = "mIsRiderModeEnabled" }
                    val rateTypeField = firstFieldOrNull { name = "mRateType" }
                    val inAppField = firstFieldOrNull { name = "mIsInRiderModeApp" }
                    val updateBrightness = firstMethodOrNull { name = "updateBrightness" }
                    if (enabledField == null || rateTypeField == null || inAppField == null || updateBrightness == null) {
                        YLog.error("RemoveRiderModeWhitelist rider mode members missing")
                        return@intercept proceed()
                    }
                    val riderEnabled = enabledField.of(instance).get<Boolean>() ?: false
                    if (!riderEnabled) {
                        return@intercept proceed()
                    }
                    rateTypeField.of(instance).set(34)
                    inAppField.of(instance).set(true)
                    updateBrightness.of(instance).invoke()
                }
            }
    }
}