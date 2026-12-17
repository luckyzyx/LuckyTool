package com.luckyzyx.luckytool.hook.scopes.settings

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.ComponentInfo
import android.content.pm.PackageItemInfo
import android.content.pm.PackageManager
import android.content.pm.ResolveInfo
import android.graphics.drawable.Drawable
import android.os.UserHandle
import com.highcapable.kavaref.KavaRef.Companion.asResolver
import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.kavaref.extension.classOf
import com.highcapable.kavaref.extension.createInstance
import com.highcapable.yukihookapi.extension.kavaref.hook
import com.highcapable.yukihookapi.extension.kavaref.toClass
import com.highcapable.yukihookapi.extension.kavaref.toClassOrNull
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.highcapable.yukihookapi.hook.log.YLog
import com.luckyzyx.luckytool.utils.DexkitUtils.checkDataList
import com.luckyzyx.luckytool.utils.getOSVersionCode
import org.luckypray.dexkit.DexKitBridge

/**
 * 让自动填充设置页列出所有用户可用的 Google 自动填充服务（settings 进程）。
 * 原生候选列表只按当前用户过滤服务，本 hook 拦截 OplusDefaultAutofillPicker 的候选生成方法，
 * 按指定用户查询声明了自动填充权限的服务，并包装成 DefaultAppInfo 列表返回。
 * 按系统版本选择定位 DefaultAppInfo 的方式：Android 11 及以上用固定类名，更早版本用 DexKit 结构定位。
 *
 * @property dexKitBridge onCreate 阶段传入的 DexKit 桥，仅在 [onHook] 内使用，调用返回后即失效
 */
class EnableGoogleAutoFill(val dexKitBridge: DexKitBridge) : YukiBaseHooker() {

    /**
     * 按系统版本装载对应实现：Android 11 及以上直接用固定类名，更早版本用 DexKit 定位。
     */
    override fun onHook() {
        if (getOSVersionCode >= 30) loadHooker(GoogleAutoFill)
        else loadHooker(GoogleAutoFillV13(dexKitBridge))
    }

    /**
     * Android 11 及以上实现：DefaultAppInfo 类名未混淆，直接用固定类名构造候选项。
     */
    object GoogleAutoFill : YukiBaseHooker() {

        /**
         * 拦截 OplusDefaultAutofillPicker 的 getCandidates 前置回调：
         * 读取上下文、包管理器与用户 ID，遍历自动填充服务并构建默认应用候选列表；
         * 任一依赖缺失或构建失败都保留原生候选列表。
         */
        override fun onHook() {
            //Source DefaultAppInfo
            val defaultAppInfoClazz = "com.android.settingslib.applications.DefaultAppInfo"
            // 运行期回调不再抛错式加载类，类缺失时保留原生候选
            val defaultAppInfoClass = defaultAppInfoClazz.toClassOrNull()
            if (defaultAppInfoClass == null) {
                YLog.debug("EnableGoogleAutoFill -> 无法加载 DefaultAppInfo 类，跳过")
                return
            }

            //Source OplusDefaultAutofillPicker
            "com.oplus.settings.feature.othersettings.input.OplusDefaultAutofillPicker".toClass()
                .resolve().apply {
                    // getCandidates 是候选列表入口；缺失时整个 hook 不生效
                    firstMethod { name = "getCandidates" }.hook {
                        before {
                            val list = ArrayList<Any>()
                            // 以下均为运行期 OrNull 查找：依赖缺失就放弃本次替换，保留原生候选
                            val context = firstMethodOrNull { name = "getContext"; superclass() }
                                ?.of(instance)?.invoke<Context>()
                            if (context == null) {
                                YLog.debug("EnableGoogleAutoFill -> 未找到 getContext，保留原生候选")
                                return@before
                            }
                            val pm = firstFieldOrNull {
                                type = PackageManager::class; superclass()
                            }?.of(instance)?.get<PackageManager>()
                            if (pm == null) {
                                YLog.debug("EnableGoogleAutoFill -> 未找到 PackageManager 字段，保留原生候选")
                                return@before
                            }
                            val allProviders = firstMethodOrNull {
                                name = "getAllProviders"; superclass()
                            }?.of(instance)?.invoke<List<Any>>() ?: emptyList()
                            val users = firstMethodOrNull {
                                name = "getUser"; superclass()
                            }?.of(instance)?.invoke<Int>() ?: 0
                            allProviders.forEach { info ->
                                // 单个服务构建失败只影响自身，其余候选照常生成
                                runCatching {
                                    val settingsSubtitle = info.asResolver()
                                        .firstMethodOrNull { name = "getSettingsSubtitle" }?.invoke()
                                    val brandingService = info.asResolver()
                                        .firstMethodOrNull { name = "getBrandingService" }?.invoke()
                                    val constructor = defaultAppInfoClass.resolve()
                                        .firstConstructorOrNull {
                                            parameters(
                                                Context::class, PackageManager::class, Int::class,
                                                PackageItemInfo::class, String::class, Boolean::class
                                            )
                                        }
                                    if (constructor == null) {
                                        YLog.debug("EnableGoogleAutoFill -> 未找到 DefaultAppInfo 构造器")
                                        return@runCatching
                                    }
                                    val defaultAppInfo = constructor.create(
                                        context, pm, users, brandingService, settingsSubtitle, true
                                    )
                                    list.add(defaultAppInfo)
                                }.onFailure {
                                    YLog.error("EnableGoogleAutoFill -> 构建自动填充候选项失败", it)
                                }
                            }
                            if (list.isNotEmpty()) result = list
                        }
                    }
//                method { name = "newAddServicePreferenceOrNull" }.hook {
//                    before {
//                        val context = method { name = "getPrefContext";superClass() }.get(instance)
//                            .invoke<Context>() ?: return@before
//                        val preference = method {
//                            name = "newAddServicePreferenceOrNull";superClass()
//                        }.get(instance).original().call()
//                        YLog.debug("newAddServicePreferenceOrNull -> ${preference.toString()}")
//
//                        if (preference != null) {
//                            val title = context.resources.getIdentifier(
//                                "add_autofill_services", "string", this@HookSettings.packageName
//                            )
//                            if (title == 0) return@before
//                            preference.current().method { name = "setTitle";param(IntType) }.call(title)
//                            preference.current().method { name = "setOrder";param(IntType) }
//                                .call(2147483645)
//                            preference.current().method { name = "setPersistent";param(BooleanType) }
//                                .call(false)
//                            preference.current().method { name = "setKey";param(StringClass) }
//                                .call("add_autofill_services")
//
//                            YLog.debug("preference -> ${preference.toString()}")
//
//                            result = preference
//                        }
//                    }
//                }
                }
        }
    }

    /**
     * Android 10 及以下实现：DefaultAppInfo 类名不可靠，先用 DexKit 按字段与方法结构定位。
     *
     * @property dexKitBridge onCreate 阶段传入的 DexKit 桥，仅在 [onHook] 内使用
     */
    class GoogleAutoFillV13(val dexKitBridge: DexKitBridge) : YukiBaseHooker() {

        /**
         * 用 DexKit 定位 DefaultAppInfo 后，拦截 OplusDefaultAutofillPicker 的无参返回 List 方法，
         * 前置替换其返回值为按目标用户查询到的自动填充服务候选列表；定位失败则跳过该 hook。
         */
        override fun onHook() {
            //Source DefaultAppInfo
            val defaultAppInfoClazz = dexKitBridge.findClass {
                matcher {
                    fields {
                    addForType(classOf<Int>())
                        addForType(classOf<String>())
                        addForType(classOf<Context>())
                        addForType(classOf<ComponentName>())
                        addForType(classOf<PackageManager>())
                        addForType(classOf<PackageItemInfo>())
                    }
                    methods {
                    add { paramCount(0);returnType(classOf<String>()) }
                        add { paramCount(0);returnType(classOf<Drawable>()) }
                        add { paramCount(0);returnType(classOf<CharSequence>()) }
                        add { paramCount(0);returnType(classOf<ComponentInfo>()) }
                    }
                }
            }.let {
                it.checkDataList("GoogleAutoFillV13")
                it.singleOrNull()?.name
            }
            if (defaultAppInfoClazz == null) {
                YLog.debug("EnableGoogleAutoFill -> 未定位到 DefaultAppInfo 类，跳过")
                return
            }
            val defaultAppInfoClass = defaultAppInfoClazz.toClassOrNull()
            if (defaultAppInfoClass == null) {
                YLog.debug("EnableGoogleAutoFill -> DefaultAppInfo 类无法加载，跳过")
                return
            }

            //Source OplusDefaultAutofillPicker
            "com.oplus.settings.feature.othersettings.input.OplusDefaultAutofillPicker".toClass()
                .resolve().apply {
                    // 无参且返回 List 的方法即候选列表生成入口；缺失时跳过该 hook
                    val getCandidatesMethod = firstMethodOrNull {
                        emptyParameters()
                        returnType = List::class
                    }
                    if (getCandidatesMethod == null) {
                        YLog.debug("EnableGoogleAutoFill -> 未找到候选列表方法，跳过")
                        return@apply
                    }
                    // myUserId 是静态方法，在 onHook 内解析一次；调用失败时回退 0（默认用户）
                    val myUserIdMethod = runCatching {
                        UserHandle::class.resolve().firstMethodOrNull { name = "myUserId" }
                    }.onFailure {
                        YLog.error("EnableGoogleAutoFill -> 解析 UserHandle.myUserId 失败", it)
                    }.getOrNull()
                    getCandidatesMethod.hook {
                        before {
                            val list = ArrayList<Any>()
                            // 以下均为运行期 OrNull 查找：依赖缺失就放弃本次替换，保留原生候选
                            val context = firstMethodOrNull { name = "getContext"; superclass() }
                                ?.of(instance)?.invoke<Context>()
                            if (context == null) {
                                YLog.debug("EnableGoogleAutoFill -> 未找到 getContext，保留原生候选")
                                return@before
                            }
                            val packageManager = firstFieldOrNull {
                                type = classOf<PackageManager>(); superclass()
                            }?.of(instance)?.get<PackageManager>()
                            if (packageManager == null) {
                                YLog.debug("EnableGoogleAutoFill -> 未找到 PackageManager 字段，保留原生候选")
                                return@before
                            }
                            val intent = firstFieldOrNull {
                                type = Intent::class; superclass()
                            }?.of(instance)?.get<Intent>()
                            if (intent == null) {
                                YLog.debug("EnableGoogleAutoFill -> 未找到 Intent 字段，保留原生候选")
                                return@before
                            }
                            val users = runCatching {
                                myUserIdMethod?.invoke<Int>()
                            }.getOrNull() ?: 0
                            // 查询目标用户下所有声明自动填充绑定权限的服务
                            val queryIntentServicesAsUser = runCatching {
                                packageManager.asResolver().firstMethodOrNull {
                                    name = "queryIntentServicesAsUser"
                                    parameters(Intent::class, Int::class, Int::class)
                                }?.invoke<List<ResolveInfo>>(intent, 128, users)
                            }.onFailure {
                                YLog.error("EnableGoogleAutoFill -> 查询自动填充服务失败", it)
                            }.getOrNull()
                            if (queryIntentServicesAsUser == null) {
                                YLog.debug("EnableGoogleAutoFill -> 未找到 queryIntentServicesAsUser，保留原生候选")
                                return@before
                            }
                            queryIntentServicesAsUser.forEach { resolveInfo ->
                                val serviceInfo = resolveInfo.serviceInfo
                                if (serviceInfo == null) {
                                    YLog.debug("EnableGoogleAutoFill -> ResolveInfo 缺少 serviceInfo，跳过")
                                    return@forEach
                                }
                                val permission = serviceInfo.permission
                                if (permission == "android.permission.BIND_AUTOFILL_SERVICE") {
                                    // 单个候选构建失败只跳过该项，不影响其余服务
                                    runCatching {
                                        val defaultAppInfo = defaultAppInfoClass.createInstance(
                                            context, packageManager, users, ComponentName(
                                                serviceInfo.packageName, serviceInfo.name
                                            ), isPublic = false
                                        )
                                        list.add(defaultAppInfo)
                                    }.onFailure {
                                        YLog.error("EnableGoogleAutoFill -> 构建自动填充候选项失败", it)
                                    }
                                }
                                if (permission == "android.permission.BIND_AUTOFILL") {
                                    // 旧版系统使用不带 _SERVICE 后缀的绑定权限，同样纳入候选
                                    runCatching {
                                        val defaultAppInfo = defaultAppInfoClass.createInstance(
                                            context, packageManager, users, ComponentName(
                                                serviceInfo.packageName, serviceInfo.name
                                            ), isPublic = false
                                        )
                                        list.add(defaultAppInfo)
                                    }.onFailure {
                                        YLog.error("EnableGoogleAutoFill -> 构建自动填充候选项失败", it)
                                    }
                                }
                            }
                            if (list.isNotEmpty()) result = list
                        }
                    }
                }
        }
    }
}