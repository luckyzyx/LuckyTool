package com.luckyzyx.luckytool.hook.scopes.launcher

import com.highcapable.kavaref.KavaRef.Companion.asResolver
import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.yukihookapi.extension.kavaref.hook
import com.highcapable.yukihookapi.extension.kavaref.toClass
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.highcapable.yukihookapi.hook.log.YLog
import com.luckyzyx.luckytool.hook.utils.launcher.LauncherAppStateUtils

/**
 * 放开桌面 Dock 栏可容纳图标的数量上限。
 * 在桌面进程加载，拦截 ExpandConfig 的普通模式最大图标数计算，在原有结果小于当前网格列数时提升到列数。
 */
object RemoveDockerMaxNumberLimit : YukiBaseHooker() {
    /** 拦截 getHotseatNormalItemsMaxCountBy，并在回调中读取设备配置的实际列数与结果比较。 */
    override fun onHook() {
        //Source ExpandConfig
        "com.android.launcher3.hotseat.expand.ExpandConfig".toClass().resolve().apply {
            firstMethod {
                name = "getHotseatNormalItemsMaxCountBy"
                parameters(Boolean::class, Boolean::class)
                returnType = Int::class
            }.hook {
                after {
                    val classLoader = hostClassLoader ?: run {
                        YLog.debug("RemoveDockerMaxNumberLimit -> 缺少类加载器，跳过")
                        return@after
                    }
                    // LauncherAppStateUtils 内部使用抛错式查找，运行期需整体兜底避免异常逃逸
                    runCatching {
                        LauncherAppStateUtils(classLoader).apply {
                            val state = getInstanceNoCreate() ?: return@runCatching
                            val idp = getInvariantDeviceProfile(state) ?: return@runCatching
                            val col = idp.asResolver().firstMethodOrNull {
                                name = "getNumColumns"; superclass()
                            }?.invoke<Int>() ?: return@runCatching
                            val res = result<Int>() ?: return@runCatching
                            if (col > res) result = col
                        }
                    }.onFailure {
                        YLog.debug("RemoveDockerMaxNumberLimit -> 获取桌面列数失败，跳过 $it")
                    }
                }
            }
        }
    }
}