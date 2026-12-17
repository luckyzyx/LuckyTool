package com.luckyzyx.luckytool.hook.scopes.systemui

import android.util.ArraySet
import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.yukihookapi.extension.kavaref.hook
import com.highcapable.yukihookapi.extension.kavaref.toClass
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.highcapable.yukihookapi.hook.log.YLog
import com.luckyzyx.luckytool.utils.ModulePrefs

/**
 * 音乐流体云白名单：拦截宿主获取白名单的方法，按设置清空列表或把自定义白名单追加到原列表。
 * 若列表被关闭显示则清空所有包名，宿主不会再为这些应用显示流体云。
 */
object CustomMusicFluidCloudWhitelist : YukiBaseHooker() {
    /** 读取总开关与自定义白名单集合，按版本选择宿主白名单方法并 hook 其结果 */
    override fun onHook() {
        //是否禁用所有音乐流体云显示
        val disabled = preferences(ModulePrefs).getBoolean("disable_music_fluid_cloud_display", false)
        //自定义白名单包名集合，在结果列表上追加
        val set =
            preferences(ModulePrefs).getStringSet("set_custom_music_fluid_cloud_whitelist", ArraySet())

        //Source OplusMediaRusUpdateManager
        "com.oplus.systemui.media.seedling.rus.OplusMediaRusUpdateManager".toClass().resolve()
            .apply {
                //新版本方法名不同，两个入口都缺失时记录日志并跳过，不中断其他 hooker
                val whitelistMethod = firstMethodOrNull {
                    name = "getRusWhiteList"
                    returnType = List::class
                } ?: firstMethodOrNull {
                    name = "parsePackageListFromStringSet"
                    parameters(Set::class)
                    returnType = List::class
                }
                if (whitelistMethod == null) {
                    YLog.error("CustomMusicFluidCloudWhitelist whitelist method not found")
                    return@apply
                }
                whitelistMethod.hook {
                    after {
                        val originalList = result<java.util.ArrayList<String>>() ?: return@after
                        if (disabled) {
                            originalList.clear()
                        } else if (set.isNotEmpty()) {
                            //先去重再整体写回，保留宿主原有顺序并追加自定义包名
                            val finalList = LinkedHashSet<String>().apply {
                                addAll(originalList)
                                addAll(set)
                            }
                            originalList.clear()
                            originalList.addAll(finalList)
                        }
                    }
                }
            }
    }
}