package com.luckyzyx.luckytool.hook.scopes.android

import android.os.Bundle
import android.util.ArraySet
import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.yukihookapi.extension.kavaref.hook
import com.highcapable.yukihookapi.extension.kavaref.toClass
import com.highcapable.yukihookapi.extension.kavaref.toClassOrNull
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.highcapable.yukihookapi.hook.log.YLog
import com.luckyzyx.luckytool.utils.ModulePrefs
import com.luckyzyx.luckytool.utils.getOSVersionCode

/**
 * 小窗/悬浮窗显示策略与多窗口数量上限配置：按模式拦截缩放窗口支持判定，
 * 自定义白名单列表，并可按配置改写灵活窗口的最大任务数。运行在 system_server。
 */
class ZoomWindowConfig : YukiBaseHooker() {

    /** 可选配置变更回调；当前文件内未触发，供外部注入监听逻辑 */
    var callback: ((key: String, value: Any) -> Unit)? = null

    /** 缩放窗口显示模式："0" 不干预，"1" 全部禁用，"2" 全部启用，"3" 仅白名单启用；loadData 初始化并由 dataChannel 更新 */
    var mode = "0"
    /** 缩放/灵活窗口白名单包名的可变缓存，loadData 时从 prefs 读取，dataChannel 通知后整体替换 */
    val list = ArraySet<String>()
    /** 多窗口显示数量上限，loadData 时读取，dataChannel 可更新 */
    var multiNum = 2
    /** 用户是否显式设置过数量上限；为 true 时 hook 才覆盖宿主默认值 */
    var multiNumSet = false

    /** 读取显示模式、白名单与多窗口数量上限，并监听 dataChannel 增量更新 */
    fun loadData() {
        mode = preferences(ModulePrefs).getString("custom_app_floating_window_display_mode", "0")
        list.addAll(preferences(ModulePrefs).getStringSet("zoom_window_support_list", ArraySet()))

        dataChannel.wait<String>("custom_app_floating_window_display_mode") {
            mode = it
            YLog.debug("update zoom window configs status -> $it")
        }

        dataChannel.wait("zoom_window_support_list") {
            val new = preferences(ModulePrefs).getStringSet("zoom_window_support_list", ArraySet())
            YLog.debug("update zoom window whitelist configs -> ${list.size} | ${new.size}")
            list.clear()
            list.addAll(new)
        }

        multiNum = preferences(ModulePrefs).getInt("custom_multi_window_display_upper_limit", 2)
        multiNumSet = preferences(ModulePrefs).contains("custom_multi_window_display_upper_limit")
        dataChannel.wait<Int>("custom_multi_window_display_upper_limit") {
            multiNum = it
            multiNumSet = true
        }

        YLog.debug("init zoom window configs success -> ${list.size}")
    }

    /** 加载配置并装载缩放窗口 hooker，Android 13 及以上再装载灵活窗口 hooker */
    override fun onHook() {
        loadData()

        val osCode = getOSVersionCode
        loadHooker(HookZoomWindow())
        if (osCode >= 33) loadHooker(HookFlexibleWindow())
    }

    /** 拦截 OplusZoomWindowConfig.isSupportZoomMode，按模式与白名单决定是否支持缩放窗口 */
    inner class HookZoomWindow : YukiBaseHooker() {
        /** 安装 isSupportZoomMode 的前置拦截 */
        override fun onHook() {
            //Source OplusZoomWindowConfig
            "com.android.server.wm.OplusZoomWindowConfig".toClass().resolve().apply {
                firstMethod {
                    name = "isSupportZoomMode"
                    parameters(String::class, Int::class, String::class, Bundle::class)
                }.hook {
                    before {
                        // mode 0 不改写 result，保留宿主原有判定
                        when (mode) {
                            "1" -> result = false
                            "2" -> result = true
                            "3" -> {
                                val target = firstArg().get<String>() ?: ""
                                // 目标可能是“包名/Activity”形式，白名单只按包名匹配
                                val packName = if (target.contains("/").not()) target
                                else target.split("/")[0]
                                if (list.contains(packName)) result = true
                            }
                        }
                    }
                }
            }
        }
    }

    /** 拦截 Android 13 及以上 FlexibleWindowUtils / FlexibleWindowManagerService，改写灵活窗口支持判定与窗口上限 */
    inner class HookFlexibleWindow : YukiBaseHooker() {
        /** 安装灵活窗口支持判定与最大任务数拦截 */
        override fun onHook() {
            //Source FlexibleWindowUtils
            "com.android.server.wm.FlexibleWindowUtils".toClassOrNull()?.resolve()?.apply {
                // 宿主存在三参和两参两个重载，优先匹配三参版本，缺失再回退两参
                (firstMethodOrNull {
                    name = "isSupportFlexibleWindow"
                    parameters(String::class, String::class, Int::class)
                } ?: firstMethodOrNull {
                    name = "isSupportFlexibleWindow"
                    parameters(String::class, String::class)
                })?.hook {
                    before {
                        // mode 0 不改写 result，保留宿主原有判定
                        when (mode) {
                            "1" -> result = false
                            "2" -> result = true
                            "3" -> {
                                val target = firstArg().get<String>() ?: ""
                                // 目标可能是“包名/Activity”形式，白名单只按包名匹配
                                val packName = if (target.contains("/").not()) target
                                else target.split("/")[0]
                                if (list.contains(packName)) result = true
                            }
                        }
                    }
                }
                firstMethodOrNull {
                    name = "getMaxFlexibleTaskNum"
                    emptyParameters()
                    returnType = Int::class
                }?.hook {
                    after {
                        // 折叠态等物理上限为 1 时不覆盖，保持原行为
                        val num = result<Int>() ?: -1
                        if (multiNumSet && multiNum > 0 && num != 1) result = multiNum
                    }
                }
            }

            //Source FlexibleWindowManagerService
            "com.android.server.wm.FlexibleWindowManagerService".toClassOrNull()?.resolve()?.apply {
                firstMethod {
                    name = "getMaxWinNum"
                    returnType = Int::class
                }.hook {
                    after {
                        // 用户显式配置了正整数上限时覆盖宿主返回的窗口数
                        if (multiNumSet && multiNum > 0) result = multiNum
                    }
                }
            }
        }
    }
}