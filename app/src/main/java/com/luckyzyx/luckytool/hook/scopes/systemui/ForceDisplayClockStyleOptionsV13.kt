package com.luckyzyx.luckytool.hook.scopes.systemui

import android.annotation.SuppressLint
import android.content.Context
import com.highcapable.kavaref.KavaRef.Companion.asResolver
import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.kavaref.extension.VariousClass
import com.highcapable.yukihookapi.extension.kavaref.hook
import com.highcapable.yukihookapi.extension.kavaref.toClass
import com.highcapable.yukihookapi.extension.kavaref.toClassOrNull
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.highcapable.yukihookapi.hook.log.YLog

/**
 * C13 强制显示时钟样式选项：拦截 KeyguardLauncherPageProvider.initKeyguardLandClockPf，
 * 在 FlavorTwo 设备上注入横屏时钟偏好项并跳过原实现，使设置页出现「锁屏横屏时钟样式」入口。
 */
object ForceDisplayClockStyleOptionsV13 : YukiBaseHooker() {
    /** FlavorTwo 特性判断类全名，用于决定是否注入该选项 */
    private const val flavorTwoFeatureOption =
        "com.oplusos.systemui.common.feature.FlavorTwoFeatureOption"
    /** 偏好项类型常量：跳转型入口 */
    private const val type = "TYPE_PREFRENCE_JUMP"
    /** 偏好项键名：锁屏横屏时钟 */
    private const val key = "key_keyguard_land_clock_screen"
    /** 偏好项分类：锁屏设置 */
    private const val category = "key_keyguard_category"

    /** 定位 C13 的 KeyguardLauncherPageProvider 并 hook 其横屏时钟偏好初始化方法 */
    @SuppressLint("DiscouragedApi")
    override fun onHook() {
        //Source KeyguardLauncherPageProvider
        VariousClass(
            "com.oplusos.systemui.keyguard.keyguardsetting.KeyguardLauncherPageProvider", //C13.0
            "com.oplus.systemui.keyguard.keyguardsetting.KeyguardLauncherPageProvider" //C13.1
        ).toClass().resolve().apply {
            firstMethod { name = "initKeyguardLandClockPf" }.hook {
                before {
                    //运行期所有查找都走 OrNull；任一决策依赖缺失时不设置 result，让宿主按原实现继续
                    val isFlavorTwoDevice = flavorTwoFeatureOption.toClassOrNull()
                        ?.resolve()?.firstMethodOrNull { name = "isFlavorTwoDevice" }
                        ?.invoke<Boolean>() ?: false
                    if (!isFlavorTwoDevice) return@before

                    val list = firstArg().get<ArrayList<Any>>()
                    val getContext = firstMethodOrNull { name = "getContext"; superclass() }
                    val context = getContext?.of(instance)?.invoke<Context>()
                    if (context == null) {
                        YLog.error("ForceDisplayClockStyleOptionsV13 getContext failed")
                        return@before
                    }
                    val clockTitle = context.getString(
                        context.resources.getIdentifier(
                            "oplus_keyguard_land_clock_type_title", "string",
                            this@ForceDisplayClockStyleOptionsV13.packageName
                        )
                    )
                    val createBean = firstMethodOrNull { name = "createPerfrenceBean"; superclass() }
                    val keyguardLandClockPf = createBean?.of(instance)
                        ?.invoke(type, key, 70, clockTitle, category)
                    if (keyguardLandClockPf == null) {
                        YLog.error("ForceDisplayClockStyleOptionsV13 createPerfrenceBean failed")
                        return@before
                    }
                    val setIntentPackage = keyguardLandClockPf.asResolver()
                        .firstMethodOrNull { name = "setIntentPackage" }
                    if (setIntentPackage == null) {
                        YLog.error("ForceDisplayClockStyleOptionsV13 setIntentPackage not found")
                    } else setIntentPackage.invoke("com.android.systemui")
                    val setIntentClass = keyguardLandClockPf.asResolver()
                        .firstMethodOrNull { name = "setIntentClass" }
                    if (setIntentClass == null) {
                        YLog.error("ForceDisplayClockStyleOptionsV13 setIntentClass not found")
                    } else setIntentClass.invoke("com.oplus.systemui.keyguard.keyguardsetting.KeyguardLandClockActivity")

                    val hashMap = firstFieldOrNull { name = "preferenceHashMap" }?.of(instance)
                        ?.get<HashMap<String, Any>>()
                    if (hashMap == null) {
                        YLog.error("ForceDisplayClockStyleOptionsV13 preferenceHashMap field not found")
                        return@before
                    }
                    val addPreferenceMap = firstMethodOrNull { name = "addPreferenceMap" }
                        ?.of(instance)
                    if (addPreferenceMap == null) {
                        YLog.error("ForceDisplayClockStyleOptionsV13 addPreferenceMap not found")
                        return@before
                    }
                    addPreferenceMap.invoke(hashMap, key, keyguardLandClockPf)
                    list?.add(keyguardLandClockPf)
                    //全部注入步骤成功后才跳过原实现，避免宿主进入缺失依赖的分支
                    result = null
                }
            }
        }
    }
}