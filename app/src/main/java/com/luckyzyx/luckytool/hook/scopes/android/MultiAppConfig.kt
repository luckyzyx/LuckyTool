package com.luckyzyx.luckytool.hook.scopes.android

import android.util.ArraySet
import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.yukihookapi.extension.kavaref.hook
import com.highcapable.yukihookapi.extension.kavaref.intercept
import com.highcapable.yukihookapi.extension.kavaref.toClass
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.highcapable.yukihookapi.hook.log.YLog
import com.luckyzyx.luckytool.utils.ModulePrefs
import com.luckyzyx.luckytool.utils.getOSVersionCode

/**
 * 应用分身（多应用）配置修改入口：按系统版本装载白名单修改 hooker，
 * 开启去黑名单选项且版本足够时再装载黑名单清理 hooker。运行在 system_server。
 */
object MultiAppConfig : YukiBaseHooker() {
    /** 读取系统版本码，按开关装载白名单与黑名单修改 hooker */
    override fun onHook() {
        val osCode = getOSVersionCode

        loadHooker(MultiAppAllowList(osCode))

        if (preferences(ModulePrefs).getBoolean("remove_multi_app_blacklist", false)) {
            // initBlackAppList 仅在 C13 及以上宿主存在
            if (osCode >= 31) loadHooker(MultiAppBlackList)
        }
    }

    /**
     * 多应用白名单与数量上限修改：自定义允许创建分身的应用列表，
     * 并可放宽用户/应用维度的分身数量上限。配置变更通过 dataChannel 实时同步。
     * @property osCode 系统版本码，onHook 时读取，用于判断高版本方法是否可用
     */
    class MultiAppAllowList(val osCode: Int) : YukiBaseHooker() {

        /** 多应用支持模式："0" 不干预，"1" 把允许列表替换为自定义列表；由 loadData 初始化并随 dataChannel 更新 */
        var mode = "0"
        /** 自定义允许列表的缓存，onHook 时读取 prefs，dataChannel 通知后整体替换 */
        val list = ArrayList<String>()
        /** 是否放宽每个用户的分身数量上限；仅影响 C15 及以上的 getMaxCloneUserNum */
        var limitUser = false
        /** 是否放宽每个应用的分身数量上限；仅影响 C13 及以上的 getMaxCreatedNum */
        var limitApp = false

        /** 读取当前模式、自定义列表与数量上限开关，并监听 dataChannel 增量更新 */
        private fun loadData() {
            mode = preferences(ModulePrefs).getString("set_multi_app_support_mode", "0")
            dataChannel.wait<String>("set_multi_app_support_mode") {
                mode = it
                YLog.debug("update multi app configs status -> $it")
            }

            // 先拷贝为可变列表再缓存，避免直接持有 prefs 返回的不可变集合
            list.clear()
            list.addAll(preferences(ModulePrefs).getStringSet("multi_app_custom_list", ArraySet()))
            dataChannel.wait("multi_app_custom_list") {
                val new = preferences(ModulePrefs).getStringSet("multi_app_custom_list", ArraySet())
                YLog.debug("update multi app whitelist configs -> ${list.size} | ${new.size}")
                list.clear()
                list.addAll(new)
            }
            limitUser =
                preferences(ModulePrefs).getBoolean("remove_multi_app_created_num_limit_for_users", false)
            limitApp =
                preferences(ModulePrefs).getBoolean("remove_multi_app_created_num_limit_for_apps", false)
            YLog.debug("init multi app configs success -> ${list.size}")
        }

        /** 加载配置并安装 OplusMultiAppConfig 的白名单替换与数量上限拦截 */
        override fun onHook() {
            loadData()

            //Source OplusMultiAppConfig
            "com.oplus.multiapp.OplusMultiAppConfig".toClass().resolve().apply {
                firstMethod { name = "getAllowedPkgList" }.hook {
                    before {
                        // 模式不为 1 或列表为空时保留宿主原列表
                        if (mode != "1" || list.isEmpty()) return@before
                        result = java.util.ArrayList(list)
                    }
                }
                // getMaxCloneUserNum 仅 C15（osCode 38）及以上存在
                if (osCode >= 38) {
                    firstMethod { name = "getMaxCloneUserNum" }.intercept { if (limitUser) 10 else proceed() }
                }
                // getMaxCreatedNum 仅 C13（osCode 31）及以上存在
                if (osCode >= 31) {
                    firstMethod { name = "getMaxCreatedNum" }.intercept { if (limitApp) 1000 else proceed() }
                }
            }

//            if (osCode < 38) return

            //Source OplusMultiAppManagerService
//            "com.android.server.am.OplusMultiAppManagerService".toClass().resolve().apply {
//                firstMethod {
//                    name = "isValidMultiAppUserId"
//                    parameters(Int::class)
//                    returnType = Boolean::class
//                }.hook {
//                    before {
//                        val userId = firstArg().get<Int>() ?: 0
//                        val maxNum = firstMethod { name = "getMaxCloneUserNum" }.of(instance)
//                            .invoke<Int>() ?: return@before
//                        result = if (userId !in 970..999) false
//                        else maxNum == 0 || 999 - userId < maxNum
//                    }
//                }
//            }

            //Source UserManagerService
//            "com.android.server.pm.UserManagerService".toClass().resolve().apply {
//                firstMethod { name = "isUserLimitReached" }.hook {
//                    replaceToFalse()
//                }
//                firstMethod { name = "canAddMoreManagedProfiles" }.hook {
//                    replaceToTrue()
//                }
//                firstMethod { name = "canAddMoreProfilesToUser" }.hook {
//                    replaceToTrue()
//                }
//                if (osCode >= 30) {
//                    firstMethod { name = "isCreationOverrideEnabled" }.hook {
//                        replaceToTrue()
//                    }
//                }
//            }
        }
    }

    /** 清空多应用黑名单：拦截 OplusMultiAppDataManager 的黑名单初始化，使其不写入任何禁用项。 */
    object MultiAppBlackList : YukiBaseHooker() {
        /** 安装 OplusMultiAppDataManager.initBlackAppList 的链式拦截，直接跳过原初始化 */
        override fun onHook() {
            //Source OplusMultiAppDataManager
            "com.android.server.pm.OplusMultiAppDataManager".toClass().resolve().apply {
                firstMethod { name = "initBlackAppList" }.intercept { null }
            }
        }
    }
}