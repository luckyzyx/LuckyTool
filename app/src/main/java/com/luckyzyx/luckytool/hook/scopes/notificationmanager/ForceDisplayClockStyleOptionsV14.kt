package com.luckyzyx.luckytool.hook.scopes.notificationmanager

import android.annotation.SuppressLint
import android.content.Context
import com.highcapable.kavaref.KavaRef.Companion.asResolver
import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.yukihookapi.extension.kavaref.hook
import com.highcapable.yukihookapi.extension.kavaref.toClass
import com.highcapable.yukihookapi.extension.kavaref.toClassOrNull
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.highcapable.yukihookapi.hook.log.YLog

/**
 * 强制显示「锁屏时钟样式」设置项入口的 hooker（OS 14 样式设置页）。
 *
 * 锁屏设置页由 KeyguardLauncherPageProvider 构建：它先调用 initKeyguardLandClockPf 往偏好列表里
 * 追加时钟样式入口，再由宿主按机型条件（isFlavorTwoDevice）决定是否展示。这里在构建前拦截，
 * 只在双屏机型标记为真时，向传入的列表补入时钟样式入口并写入 preferenceHashMap，
 * 最后跳过原实现（result = null），使入口不受宿主其余条件限制。
 */
@Suppress("unused", "ConstPropertyName")
object ForceDisplayClockStyleOptionsV14 : YukiBaseHooker() {

    /** 设置搜索项构建器的类名（旧实现遗留，保留备查） */
    private const val searchItemBuilder =
        "com.oplus.keyguard.settingsearch.KeyguardSettingsSearchProvider\$SearchItem\$Builder"

    /** 锁屏设置提供者客户端类名，宿主在其中保存双屏机型标记字段 isFlavorTwoDevice */
    private const val providerClient = "com.oplus.keyguard.common.KeyguardSettingProviderClient"

    /** 设置项类型：可跳转偏好项 */
    private const val type = "TYPE_PREFRENCE_JUMP"

    /** 锁屏时钟样式入口的 key，与宿主设置页使用的键一致 */
    private const val key = "key_keyguard_land_clock_screen"

    /** 入口所属分类的 key */
    private const val category = "key_keyguard_category"

    /** 跳转目标为桌面设置页的默认 Activity 名，保留给搜索项构建使用 */
    private var launcherActivity = "com.android.launcher.settings.LauncherSettingsActivity"

    /** 跳转目标桌面设置页的 action */
    private var launcherAction = "com.android.launcher.action.settings.LAUNCHER_SETTINGS"

    /** 跳转目标桌面设置页的包名 */
    private var launcherPackName = "com.android.launcher"

    /**
     * 定位锁屏设置提供者类并拦截 initKeyguardLandClockPf。
     *
     * 用到的字段与方法句柄都在执行拦截前一次解析好；回调里只按实例绑定调用。
     * 任一依赖缺失都会记录日志并放弃本次 hook，不改动宿主原流程。
     */
    @SuppressLint("DiscouragedApi")
    override fun onHook() {
        //Source KeyguardLauncherPageProvider
        "com.oplus.keyguard.keyguardsettings.KeyguardLauncherPageProvider".toClass().resolve()
            .apply {
                val isFlavorTwoDeviceField = providerClient.toClassOrNull()?.resolve()
                    ?.firstFieldOrNull { name = "isFlavorTwoDevice" } ?: run {
                    YLog.error("ForceDisplayClockStyleOptionsV14: isFlavorTwoDevice field not found")
                    return
                }
                val getContextMethod = firstMethodOrNull { name = "getContext"; superclass() }
                    ?: run {
                        YLog.error("ForceDisplayClockStyleOptionsV14: getContext method not found")
                        return
                    }
                val createPreferenceBeanMethod =
                    firstMethodOrNull { name = "createPerfrenceBean"; superclass() } ?: run {
                        YLog.error("ForceDisplayClockStyleOptionsV14: createPerfrenceBean method not found")
                        return
                    }
                val preferenceHashMapField = firstFieldOrNull { name = "preferenceHashMap" }
                    ?: run {
                        YLog.error("ForceDisplayClockStyleOptionsV14: preferenceHashMap field not found")
                        return
                    }
                val addPreferenceMapMethod = firstMethodOrNull { name = "addPreferenceMap" }
                    ?: run {
                        YLog.error("ForceDisplayClockStyleOptionsV14: addPreferenceMap method not found")
                        return
                    }
                firstMethodOrNull { name = "initKeyguardLandClockPf" }?.hook {
                    before {
                        //回调里的反射调用与资源读取都可能抛错，统一兜底；失败时不设 result，放行原实现
                        runCatching {
                            val isFlavorTwoDevice = isFlavorTwoDeviceField.get<Boolean>() ?: false
                            //非双屏机型保持宿主默认判断，不额外插入入口
                            if (!isFlavorTwoDevice) return@runCatching

                            val list = firstArg().get<ArrayList<Any>>()
                            val context = getContextMethod.copy().of(instance).invoke<Context>()
                            val clockTitle = context?.getString(
                                context.resources.getIdentifier(
                                    "oplus_keyguard_land_clock_type_title", "string",
                                    this@ForceDisplayClockStyleOptionsV14.packageName
                                )
                            )
                            val keyguardLandClockPf = createPreferenceBeanMethod.copy().of(instance)
                                .invoke(type, key, 70, clockTitle, category)
                            //入口对象是运行期新建的，它的设置方法只能按对象现取；缺失就放弃补入口
                            val setIntentPackage = keyguardLandClockPf?.asResolver()
                                ?.firstMethodOrNull { name = "setIntentPackage" } ?: run {
                                YLog.error("ForceDisplayClockStyleOptionsV14: setIntentPackage method not found")
                                return@runCatching
                            }
                            val setIntentClass = keyguardLandClockPf?.asResolver()
                                ?.firstMethodOrNull { name = "setIntentClass" } ?: run {
                                YLog.error("ForceDisplayClockStyleOptionsV14: setIntentClass method not found")
                                return@runCatching
                            }
                            setIntentPackage.invoke("com.oplus.notificationmanager")
                            setIntentClass.invoke(
                                "com.oplus.keyguard.keyguardsettings.KeyguardLandClockActivity"
                            )

                            val hashMap = preferenceHashMapField.copy().of(instance)
                                .get<HashMap<String, Any>>()
                            addPreferenceMapMethod.copy().of(instance).invoke(
                                hashMap, key, keyguardLandClockPf
                            )
                            keyguardLandClockPf?.let { list?.add(it) }
                            //跳过原实现：入口已由这里补入，不再让宿主按自身条件决定
                            result = null
                        }.onFailure {
                            YLog.error("ForceDisplayClockStyleOptionsV14: initKeyguardLandClockPf failed", it)
                        }
                    }
                } ?: YLog.error("ForceDisplayClockStyleOptionsV14: initKeyguardLandClockPf method not found")
            }

        //Source KeyguardSettingsSearchProvider
//        "com.oplus.keyguard.settingsearch.KeyguardSettingsSearchProvider".toClass().apply {
//            method { name = "initSearchData";paramCount = 1 }.hook {
//                after {
//                    val isFlavorTwoDevice = providerClient.toClass().field {
//                        name = "isFlavorTwoDevice"
//                    }.get().boolean()
//                    if (!isFlavorTwoDevice) return@after
//
//                    val context = firstArg().get<Context>() ?: return@after
//                    val subTitle = context.resources.getIdentifier(
//                        "settings_search_sub_title",
//                        "string",
//                        this@ForceDisplayClockStyleOptionsV14.packageName
//                    )
//                    val clockTitle = context.resources.getIdentifier(
//                        "oplus_keyguard_land_clock_type_title",
//                        "string",
//                        this@ForceDisplayClockStyleOptionsV14.packageName
//                    )
//                    val settingsWallpaper = context.resources.getIdentifier(
//                        "settings_wallpaper_ic",
//                        "drawable",
//                        this@ForceDisplayClockStyleOptionsV14.packageName
//                    )
//
//                    val builder = searchItemBuilder.toClass().field { name = "INSTANCE" }.get()
//                        .any() ?: return@after
//                    val build = builder.current().method {
//                        name = "build";param { it[4] == IntType && it[7] == IntArrayType }
//                    }.call(
//                        context, 2, settingsWallpaper, key, clockTitle, -1, -1,
//                        intArrayOf(subTitle, clockTitle), launcherActivity, launcherAction,
//                        launcherPackName, launcherActivity, -1
//                    )
//                    method { name = "autoAddItems" }.get(instance).call(build)
//                }
//            }
//        }
    }
}