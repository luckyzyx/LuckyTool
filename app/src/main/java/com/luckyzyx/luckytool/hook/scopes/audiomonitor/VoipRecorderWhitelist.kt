package com.luckyzyx.luckytool.hook.scopes.audiomonitor

import android.annotation.SuppressLint
import android.content.Context
import androidx.collection.arrayMapOf
import androidx.core.content.edit
import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.kavaref.extension.ArrayClass
import com.highcapable.kavaref.extension.classOf
import com.highcapable.yukihookapi.extension.kavaref.hook
import com.highcapable.yukihookapi.extension.kavaref.hookAll
import com.highcapable.yukihookapi.extension.kavaref.toClassOrNull
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.highcapable.yukihookapi.hook.log.YLog
import com.luckyzyx.luckytool.data.VoipRecorder
import com.luckyzyx.luckytool.utils.DexkitUtils.checkDataList
import com.luckyzyx.luckytool.utils.GlobalKeyValue.dyPackName
import com.luckyzyx.luckytool.utils.GlobalKeyValue.fsPackName
import com.luckyzyx.luckytool.utils.GlobalKeyValue.qqPackName
import com.luckyzyx.luckytool.utils.GlobalKeyValue.qywxPackName
import com.luckyzyx.luckytool.utils.GlobalKeyValue.timPackName
import com.luckyzyx.luckytool.utils.GlobalKeyValue.wxPackName
import com.luckyzyx.luckytool.utils.safeOfNull
import org.luckypray.dexkit.DexKitBridge

/**
 * VoIP 录音白名单扩展（音频监听进程）。
 *
 * 宿主把可录音应用写死在白名单里，这里通过 DexKit 定位录制文件名包装类、应用开关模型类与工具类：
 * 1. 拦截 OplusVoipRecorderService.onCreate，替换内存中的 ArrayList 白名单并补齐通话 Activity；
 * 2. 让服务的无参 Boolean 判断方法对白名单内包名固定返回 true；
 * 3. 拦截 OplusRecordWrapper 的零参 String 方法，把「未知应用录音」替换成实际应用名；
 * 4. 拦截工具类构建应用列表的方法，按预置应用与偏好开关动态生成开关项并写回偏好。
 *
 * 所有宿主成员在 onHook 内定位并解析，运行期回调只复用已解析句柄；任一成员缺失只记录日志并跳过对应逻辑，
 * 不影响录音服务正常启动。
 *
 * @property dexKitBridge onHook 执行期间有效的 DexKit 桥，全部 DexKit 查询在 onHook 内完成，回调不再访问。
 */
class VoipRecorderWhitelist(val dexKitBridge: DexKitBridge) : YukiBaseHooker() {

    /**
     * 音频监听进程的宿主 Application 类名，用于取出应用 Context 读取录音开关偏好。
     */
    private val audioApplication = "com.oplus.audiomonitor.AudioApplication"

    /**
     * VoIP 录音服务类名，其 onCreate 与无参 Boolean 方法负责下发白名单。
     */
    private val oplusVoipRecorderService =
        "com.oplus.audiomonitor.voiprecord.OplusVoipRecorderService"

    /**
     * 应用开关模型类名，由 DexKit 在 onHook 中定位；为空表示未定位到，Util hook 会整体跳过。
     */
    private var switchAppClazz = ""

    /**
     * 应用开关模型中保存应用名称的 String 字段名，由 DexKit 定位。
     */
    private var appNameField = ""

    /**
     * 应用开关模型中保存启用状态的 Boolean 字段名，由 DexKit 定位。
     */
    private var appStatusField = ""

    /**
     * 文件名前缀占位文案，命中时替换为实际应用名。
     */
    private val filePrefix = "未知应用录音"

    /**
     * 允许出现在录音列表中的应用定义，第三项为可选的专属通话 Activity 类名。
     */
    private val apps = arrayOf(
        VoipRecorder(qqPackName, "QQ"),
        VoipRecorder(wxPackName, "微信"),
        VoipRecorder(qywxPackName, "企业微信"),
        VoipRecorder(timPackName, "Tim"),
        VoipRecorder(fsPackName, "飞书"),
        VoipRecorder(dyPackName, "抖音", "com.bytedance.android.xr.fusion.XrAvCallActivity"),
//        VoipRecorder(tgPackName, "Telegram", "org.telegram.ui.CallsActivity"),
    )

    /**
     * 装载全部白名单相关 hook。
     * 先完成 DexKit 查询与 KavaRef 句柄解析，再安装 hook；运行期回调只使用已解析句柄，
     * 任一环节缺失都按原值或跳过处理并记录日志。
     */
    @SuppressLint("DiscouragedApi")
    override fun onHook() {
        val appList = arrayListOf<String>()
        val appMap = arrayMapOf<String, String>()
        apps.onEachIndexed { _, it ->
            appList.add(it.packName)
            if (it.activity.isNotBlank()) appMap[it.packName] = it.activity
        }

        // 服务类及其字段在 onHook 阶段解析，供运行期回调复用，避免回调内再做抛错式查找
        val recorderServiceClass = oplusVoipRecorderService.toClassOrNull(initialize = true)?.resolve()
        val serviceStringField = recorderServiceClass?.firstFieldOrNull { type = String::class }
        // 需要替换的静态 ArrayList 白名单字段提前枚举，回调内只读取它们的值
        val whitelistFields = recorderServiceClass?.field { type = ArrayList::class } ?: emptyList()

        //Source OplusVoipRecorderService
        recorderServiceClass?.apply {
            firstMethod { name = "onCreate" }.hook {
                before {
                    runCatching {
                        whitelistFields.forEachIndexed { _, field ->
                            val list =
                                field.get<java.util.ArrayList<String>>() ?: return@forEachIndexed
                            // 命中宿主内置的 QQ/微信白名单时整表替换为预置应用列表
                            if (list.contains(qqPackName) && list.contains(wxPackName)) {
                                list.clear()
                                list.addAll(appList)
                            }
                            // 命中通话 Activity 白名单时补齐各应用的通话 Activity
                            if (list.contains("com.tencent.av.ui.AVActivity")) {
                                list.addAll(appMap.values)
                            }
                        }
                    }.onFailure { YLog.error("HookVoipRecorder replace whitelist failed", it) }
                }
            }
            firstMethod { emptyParameters();returnType = Boolean::class }.hook {
                after {
                    runCatching {
                        val packName = serviceStringField?.get<String>() ?: ""
                        if (appList.contains(packName)) result = true
                    }.onFailure { YLog.error("HookVoipRecorder whitelist check failed", it) }
                }
            }
        }

        //Source OplusRecordWrapper
        dexKitBridge.findClass {
            matcher {
                fields {
                    addForType(classOf<Context>())
                    addForType(classOf<String>())
                    addForType(classOf<Boolean>())
                }
                methods {
                    add { paramCount(0);returnType(Void.TYPE) }
                    add { paramCount(0);returnType(classOf<String>()) }
                    add { paramTypes(classOf<String>());returnType(classOf<Boolean>()) }
                }
                usingStrings("OplusRecordWrapper")
            }
        }.apply {
            checkDataList("HookVoipRecorder RecordingFilePrefix")
            val wrapperClass = singleOrNull()
            if (wrapperClass == null) {
                YLog.error("HookVoipRecorder RecordingFilePrefix not found")
            } else {
                wrapperClass.name.toClassOrNull()?.resolve()?.apply {
                    method { emptyParameters();returnType = String::class }.hookAll {
                        after {
                            val fileName = result<String>() ?: return@after
                            val packName = runCatching { serviceStringField?.get<String>() }
                                .onFailure {
                                    YLog.error("HookVoipRecorder read package name failed", it)
                                }.getOrNull() ?: return@after
                            val appName = apps.find { it.packName == packName }?.appName ?: return@after
                            result = fileName.replace(filePrefix, appName)
                        }
                    }
                }
            }
        }

        //Source SwitchApp
        dexKitBridge.findClass {
            matcher {
                addFieldForType(classOf<String>())
                addFieldForType(classOf<Boolean>())
                addMethod { name("equals") }
                addMethod { name("hashCode") }
                addMethod {
                    name("toString")
                    usingStrings("appName", "packageName", "check")
                }
                usingStrings("appName", "packageName", "check")
            }
        }.apply {
            checkDataList("HookVoipRecorder SwitchApp Instance")
            val switchAppClass = singleOrNull()
            if (switchAppClass == null) {
                YLog.error("HookVoipRecorder SwitchApp Instance not found")
            } else {
                switchAppClazz = switchAppClass.name
                appNameField = findField {
                    matcher {
                        type(classOf<String>())
                        addReadMethod { name("toString") }
                        addWriteMethod { paramTypes(classOf<List<*>>());returnType(classOf<List<*>>()) }
                    }
                }.checkDataList("HookVoipRecorder Util AppName").singleOrNull()?.fieldName ?: ""
                appStatusField = findField {
                    matcher {
                        type(classOf<Boolean>())
                        addReadMethod { name("onPostExecute") }
                        addWriteMethod { paramTypes(classOf<List<*>>());returnType(classOf<List<*>>()) }
                    }
                }.checkDataList("HookVoipRecorder Util AppStatus").singleOrNull()?.fieldName ?: ""
                // 字段缺失时清空类名标记，让 Util 回调整体跳过；这里不 return，保证后续 Util hook 仍会安装
                if (appNameField.isBlank() || appStatusField.isBlank()) {
                    YLog.error("HookVoipRecorder SwitchApp fields missing")
                    switchAppClazz = ""
                    appNameField = ""
                    appStatusField = ""
                }
            }
        }

        // 上下文读取字段、开关模型构造器与字段在 onHook 阶段解析，供 Util 回调复用
        val audioContextField = audioApplication.toClassOrNull()?.resolve()?.firstFieldOrNull {
            type = Context::class
        }
        val switchAppClassResolver = switchAppClazz.takeIf { it.isNotBlank() }?.toClassOrNull()?.resolve()
        val switchAppConstructor = switchAppClassResolver?.firstConstructorOrNull {
            parameters(String::class, Boolean::class)
        }
        val appNameResolver = switchAppClassResolver?.firstFieldOrNull {
            name = appNameField;type = String::class
        }
        val appStatusResolver = switchAppClassResolver?.firstFieldOrNull {
            name = appStatusField;type = Boolean::class
        }
        val iconResolver = switchAppClassResolver?.firstFieldOrNull { type = Int::class }

        //Source Util
        dexKitBridge.findClass {
            matcher {
                addFieldForType(ArrayClass(String::class))
                addMethod {
                    paramTypes(classOf<List<*>>())
                    returnType(classOf<List<*>>())
                    usingStrings(qqPackName, wxPackName, "enable_record_app")
                }
                addMethod {
                    paramTypes(classOf<String>())
                    returnType(classOf<Boolean>(primitiveType = false))
                }
                usingStrings(qqPackName, wxPackName)
            }
        }.apply {
            checkDataList("HookVoipRecorder Util")

            val utilClass = singleOrNull()
            if (utilClass == null) {
                YLog.error("HookVoipRecorder Util not found")
            } else {
                utilClass.name.toClassOrNull()?.resolve()?.apply {
                    firstMethod {
                        parameters(List::class)
                        returnType = List::class
                    }.hook {
                        before {
                            val context = runCatching { audioContextField?.get<Context>() }
                                .onFailure {
                                    YLog.error("HookVoipRecorder read AudioApplication context failed", it)
                                }.getOrNull()
                            if (context == null) {
                                YLog.error("HookVoipRecorder AudioApplication context missing")
                                return@before
                            }
                            val prefs = safeOfNull {
                                context.getSharedPreferences(
                                    context.packageName + "_preferences", Context.MODE_PRIVATE
                                )
                            }
                            if (prefs == null) {
                                YLog.error("HookVoipRecorder preferences unavailable")
                                return@before
                            }

                            if (switchAppConstructor == null || appNameResolver == null ||
                                appStatusResolver == null || iconResolver == null
                            ) {
                                YLog.error("HookVoipRecorder SwitchApp members missing")
                                return@before
                            }

                            val list = ArrayList<Any>()
                            var prefsValue = ""

                            val enabledApp =
                                prefs.getString("enable_record_app", "")?.split("#") ?: arrayListOf()

                            apps.forEachIndexed { index, it ->
                                val existApp = enabledApp.contains(it.packName)

                                val switchApp = runCatching {
                                    switchAppConstructor.copy().create(it.packName, existApp)
                                }.onFailure {
                                    YLog.error("HookVoipRecorder create SwitchApp failed", it)
                                }.getOrNull()
                                if (switchApp == null) return@forEachIndexed

                                val wxIcon = safeOfNull {
                                    context.resources.getIdentifier(
                                        "icon_wechat",
                                        "mipmap",
                                        this@VoipRecorderWhitelist.packageName
                                    )
                                } ?: return@forEachIndexed
//                                    val isInstalled = PackageUtils(context.packageManager)
//                                        .getPackageInfo(it.packName, 0) != null
                                // 同一 resolver 只能绑定一次实例，每次新建的开关对象都用 copy() 重新绑定
                                val applied = runCatching {
                                    appNameResolver.copy().of(switchApp).set(it.appName)
                                    iconResolver.copy().of(switchApp).set(wxIcon)
                                    appStatusResolver.copy().of(switchApp).set(true)
                                }.onFailure {
                                    YLog.error("HookVoipRecorder set SwitchApp fields failed", it)
                                }
                                if (applied.isFailure) return@forEachIndexed

                                list.add(switchApp)

                                if (existApp) {
                                    if (index > 0) prefsValue += "#"
                                    prefsValue += it.packName
                                }
                            }

                            if (prefsValue.isBlank()) return@before
                            runCatching {
                                prefs.edit { putString("enable_record_app", prefsValue) }
                            }.onFailure {
                                YLog.error("HookVoipRecorder save enable_record_app failed", it)
                            }
                            result = list
                        }
                    }
                }
            }
        }
    }
}