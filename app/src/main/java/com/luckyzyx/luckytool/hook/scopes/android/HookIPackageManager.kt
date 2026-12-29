package com.luckyzyx.luckytool.hook.scopes.android

import android.content.Intent
import android.content.pm.ParceledListSlice
import android.content.pm.ResolveInfo
import android.util.ArraySet
import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.yukihookapi.extension.kavaref.hook
import com.highcapable.yukihookapi.extension.kavaref.toClass
import com.highcapable.yukihookapi.hook.core.YukiHookCreator
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.highcapable.yukihookapi.hook.log.YLog
import com.luckyzyx.luckytool.data.AppIntentInfo
import com.luckyzyx.luckytool.enums.IntentType
import com.luckyzyx.luckytool.utils.IntentPrefs
import com.luckyzyx.luckytool.utils.IntentUtils.Companion.getIntentFilter
import com.luckyzyx.luckytool.utils.getOSVersionCode
import com.luckyzyx.luckytool.utils.safeOfNull
import kotlinx.serialization.json.Json

/**
 * 自定义应用可处理的 Intent 列表。
 * 运行在 system_server 的包管理服务中：按模块配置的屏蔽列表，在 queryIntentActivities 返回后
 * 从结果里剔除被屏蔽的 Activity，使对应应用不再出现在分享、打开链接等系统选择器中。
 */
class HookIPackageManager : YukiBaseHooker() {

    /** 当前生效的屏蔽配置集合；每次重建完成后再整份替换，查询钩子不会读到清空中的中间态 */
    @Volatile
    private var allIntent = ArraySet<AppIntentInfo>()
    /** 启用了自定义 Intent 配置的应用包名集合，随 initData 整份替换 */
    @Volatile
    private var allEnabledApps = ArraySet<String>()

    /** 自定义 Intent 配置总开关，onHook 时读取预配置值，dataChannel 回调实时更新 */
    var isEnable = preferences(IntentPrefs).getBoolean("custom_config_app_intent_list", false)

    /** 参与过滤的 Intent 类型，覆盖分享、文本处理、内容、文件与链接打开 */
    val types = arrayOf(
        IntentType.SINGLE_SHARE, IntentType.MULTI_SHARE, IntentType.PROCESS_TEXT,
        IntentType.CONTENT, IntentType.FILE,
        IntentType.HTTP_LINK, IntentType.HTTPS_LINK
    )

    /** 初始化配置数据并按系统版本加载对应的 queryIntentActivities 拦截器。 */
    override fun onHook() {
        val osCode = getOSVersionCode

        initData()
        initDataChannel()

        //Android 8.0 起 queryIntentActivities 的参数带 userId 为 int，旧版为 long 且由 IPackageManagerBase 承载
        if (osCode >= 26) loadHooker(HookQueryIntentActivitie())
        else loadHooker(HookQueryIntentActivitieV12())
    }

    /**
     * 从 IntentPrefs 读取启用的应用及其 Intent 配置，解析失败的条目跳过。
     * 一次读出整份偏好快照再从内存取值，避免每个应用都走一遍偏好读取。
     */
    private fun initData() {
        val all = runCatching { preferences(IntentPrefs).all() }.getOrElse {
            YLog.warn("init app intent configs failed: $it")
            return
        }
        // 先在新集合上完整构建，全部解析完再整体替换，读取失败或重建期间沿用旧配置
        val enabledApps = ArraySet<String>().apply { addAll(all.stringSet("enable_app_hide_list")) }
        val intents = ArraySet<AppIntentInfo>()
        enabledApps.forEachIndexed { _, packName ->
            all.stringSet(packName).forEachIndexed { _, js ->
                val info = safeOfNull { Json.decodeFromString<AppIntentInfo>(js) }
                    ?: return@forEachIndexed
                intents.add(info)
            }
        }
        allEnabledApps = enabledApps
        allIntent = intents
        YLog.debug("init app intent configs success -> ${enabledApps.size}")
    }

    /** 把偏好快照里的集合值读成字符串集合；类型不符或不存在时返回空集合。 */
    private fun Map<String, *>.stringSet(key: String): Set<String> =
        (this[key] as? Set<*>)?.filterIsInstance<String>()?.toSet().orEmpty()

    /** 监听开关变化与批量配置落盘通知，实时维护内存中的过滤数据。 */
    private fun initDataChannel() {
        dataChannel.wait<Boolean>("custom_config_app_intent_list") {
            isEnable = it
            YLog.debug("update custom app intent configs status -> $it")
        }
        dataChannel.wait<Boolean>("custom_config_app_intent_list_reload") {
            initData()
            YLog.debug("reload app intent configs after batch update")
        }
    }

    /**
     * 在 queryIntentActivities 原实现执行后，按当前屏蔽配置从结果列表中移除对应 Activity。
     * 带 result_origin_data 标记的结果来自内部二次查询，跳过以避免重复过滤。
     */
    fun YukiHookCreator.ClassicMemberHooker.hookAfter() {
        after {
            if (!isEnable) return@after
            val intent = firstArg().get<Intent>() ?: return@after
            val action = intent.action ?: return@after
//            val data = if (action == Intent.ACTION_VIEW)

            //带该标记表示结果已经过滤过，避免递归或重复剔除
            val isOrigin = intent.getBooleanExtra("result_origin_data", false)
            if (isOrigin) return@after

            val res = result<ParceledListSlice<ResolveInfo>>() ?: return@after
            val list = res.list ?: return@after
            types.forEachIndexed { _, intentType ->
                val filte = getIntentFilter(intentType)
                val intents = allIntent.filter(filte)
                //只移除与配置的 action、包名、Activity 完全匹配的条目
                list.removeIf {
                    val packName = it.activityInfo.packageName
                    val activity = it.activityInfo.name
                    intents.find { info ->
                        info.action == action && info.packName == packName && info.activity == activity
                    } != null
                }
            }
        }
    }

    /** Android 8.0 及以上：拦截 PackageManagerService 中带 int userId 的 queryIntentActivities。 */
    inner class HookQueryIntentActivitieV12 : YukiBaseHooker() {

        /** 定位并拦截旧签名 queryIntentActivities，在原结果上过滤。 */
        override fun onHook() {
            //Source PackageManagerService
            "com.android.server.pm.PackageManagerService".toClass().resolve().apply {
                firstMethod {
                    name = "queryIntentActivities"
                    parameters(Intent::class, String::class, Int::class, Int::class)
                }.hook {
                    hookAfter()
                }
            }
        }
    }

    /** Android 8.0 之前：拦截 IPackageManagerBase 中带 long userId 的 queryIntentActivities。 */
    inner class HookQueryIntentActivitie : YukiBaseHooker() {

        /** 定位并拦截旧签名 queryIntentActivities，在原结果上过滤。 */
        override fun onHook() {
            //Source IPackageManagerBase
            "com.android.server.pm.IPackageManagerBase".toClass().resolve().apply {
                firstMethod {
                    name = "queryIntentActivities"
                    parameters(Intent::class, String::class, Long::class, Int::class)
                }.hook {
                    hookAfter()
                }
            }
        }
    }
}