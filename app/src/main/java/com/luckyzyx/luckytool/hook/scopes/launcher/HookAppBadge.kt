package com.luckyzyx.luckytool.hook.scopes.launcher

import android.graphics.drawable.Drawable
import android.os.UserHandle
import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.kavaref.extension.classOf
import com.highcapable.yukihookapi.extension.kavaref.hook
import com.highcapable.yukihookapi.extension.kavaref.toClass
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.highcapable.yukihookapi.hook.log.YLog
import com.luckyzyx.luckytool.utils.DexkitUtils.checkDataList
import com.luckyzyx.luckytool.utils.ModulePrefs
import com.luckyzyx.luckytool.utils.getOSVersionCode
import com.oplus.multiapp.OplusMultiAppManager
import org.luckypray.dexkit.DexKitBridge

/**
 * 桌面应用图标徽标移除入口：按宿主系统版本选择实现，SDK>=30 装载新版 AppBadge（含 DexKit 定位），
 * 更早版本装载按名字定位的 AppBadgeC13。每个子 hooker 各自读取快捷方式/工作资料/分身徽标开关。
 */
class HookAppBadge(val dexKitBridge: DexKitBridge) : YukiBaseHooker() {
    /** 按系统版本装载对应徽标 hooker；新版需要把 DexKit 桥传给子 hooker 定位混淆方法 */
    override fun onHook() {
        val osCode = getOSVersionCode
        if (osCode >= 30) loadHooker(AppBadge(dexKitBridge))
        else loadHooker(AppBadgeC13)
    }

    /**
     * 新版桌面徽标处理：拦截 `BitmapInfo.applyFlags` 按用户/工作资料/快捷方式开关修正图标 flags 并置隐藏位；
     * 17.0.1 起额外拦截 `getCloneAppDrawable(UserHandle)`，分身用户下把返回值置空去掉工作徽标。
     */
    class AppBadge(val dexKitBridge: DexKitBridge) : YukiBaseHooker() {
        /**
         * 读取三个徽标开关，安装 `applyFlags` 的 before 拦截（改参并回写 flags）；
         * SDK>=40 时用 DexKit 定位签名 `(UserHandle) -> Drawable` 的方法，否则按类名方法名定位。
         * 回调内异常只记日志，避免打断宿主图标绘制。
         */
        override fun onHook() {
            val osCode = getOSVersionCode
            val isShortcut = preferences(ModulePrefs).getBoolean("remove_app_shortcut_badge", false)
            val isWork = preferences(ModulePrefs).getBoolean("remove_app_work_badge", false)
            val isClone = preferences(ModulePrefs).getBoolean("remove_app_clone_badge", false)

            // 直接调用框架的 OplusMultiAppManager 分身判定接口

            // 宿主给桌面图标补徽标的统一入口是 BitmapInfo.applyFlags：
            // 它按 this.flags 的位决定画工作/分身徽标。分身用户在图标 flags
            // 重算时可能被误判成工作资料，从而带上工作位画出工作徽标。
            // 这里用经典 before 模式而不是拦截器，是因为要改写原方法的 int 参数：
            // 给创建 flags 置 bit2 是宿主自身的跳过徽标位(OplusBubbleTextView.mHideBadge 同款)，
            // 同时回写 this.flags，让宿主后续(如按压动画)按修正后的位处理，而不是跳过整个原方法。
            "com.android.launcher3.icons.BitmapInfo".toClass().resolve().apply {
                val flagsField = firstField { name = "flags" }
                val userField = firstField { name = "mUserHandle" }
                val badgeInfoField = firstField { name = "badgeInfo" }
                // applyFlags 有 3 参与 4 参（16.6.11 的签名多了一个未使用的 Path）两种签名，
                // 两种签名里第 3 个参数都是 creationFlags，故按参数个数兼容两者，回调内 arg(2) 不变
                firstMethod { name = "applyFlags"; parameterCount { it == 3 || it == 4 } }.hook {
                    before {
                        // 回调内任一判断/调用失败都按未命中处理，保持宿主原 flags 与参数
                        runCatching {
                            val creationFlags = arg(2).get<Int>() ?: return@before
                            // 宿主已要求隐藏徽标(bit2)，无需再处理
                            if ((creationFlags and 2) != 0) return@before
                            val userHandle = userField.copy().of(instance).get<UserHandle>()
                            val userId = userHandle?.hashCode() ?: -1
                            val isCloneUser = OplusMultiAppManager.getInstance().isMultiAppUserId(userId)
                            val needClearBadge = when {
                                isClone && isCloneUser -> true
                                isWork && userId != 0 && !isCloneUser -> true
                                isShortcut && badgeInfoField.copy().of(instance).get() != null -> true
                                else -> false
                            }
                            if (!needClearBadge) return@before
                            val rawFlag = flagsField.copy().of(instance).get<Int>() ?: 0
                            val correctedFlag = when {
                                isClone && isCloneUser -> (rawFlag and 1.inv()) or 4
                                isWork -> rawFlag and 1.inv()
                                else -> rawFlag
                            }
                            if (correctedFlag != rawFlag) {
                                flagsField.copy().of(instance).set(correctedFlag)
                            }
                            arg(2).set(creationFlags or 2)
                        }.onFailure { YLog.debug("HookAppBadge -> applyFlags 处理失败", it) }
                    }
                }
            }

            // 17.0.1 起桌面在 OplusBubbleTextView.applyIconAndLabel 里对分身/归档图标
            // 不经 flags 直接调 getCloneAppDrawable(UserHandle) 补徽标；SDK>=38 时它内部取
            // getUserBadgeForDensity，分身资料运行时会拿到工作徽标，所以这里把返回值置空。
            // C16 及以下类名与方法名均未混淆，按名字定位；C17 起方法被混淆为 b(UserHandle)，只能经 DexKit 定位。
            if (osCode >= 40) {
                val loader = hostClassLoader ?: run {
                    YLog.error("HookAppBadge -> 取不到宿主类加载器，跳过分身徽标处理")
                    return
                }
                // 先按方法签名定位类，再在该类上找同签名方法；多结果时只取第一个并记录错误日志
                dexKitBridge.findClass {
                    matcher {
                        methods {
                            add {
                                paramTypes(classOf<UserHandle>())
                                returnType(classOf<Drawable>())
                            }
                        }
                    }
                }.apply {
                    checkDataList("getCloneAppDrawable class")
                }.findMethod {
                    matcher {
                        paramTypes(classOf<UserHandle>())
                        returnType(classOf<Drawable>())
                    }
                }.apply {
                    checkDataList("getCloneAppDrawable")
                }.singleOrNull()?.getMethodInstance(loader)?.hook {
                    after {
                        // 只在开启分身徽标移除时清空返回值，其余情况保留宿主原结果
                        runCatching { if (isClone) result = null }
                            .onFailure { YLog.debug("HookAppBadge -> 清除分身徽标失败", it) }
                    }
                } ?: YLog.debug("HookAppBadge -> 未找到 getCloneAppDrawable，跳过分身徽标处理")
            } else {
                "com.android.common.util.CacheUtils".toClass().resolve()
                    .firstMethod {
                        name = "getCloneAppDrawable"
                        returnType = Drawable::class
                    }.hook {
                        after {
                            runCatching { if (isClone) result = null }
                                .onFailure { YLog.debug("HookAppBadge -> 清除分身徽标失败", it) }
                        }
                    }
            }
        }
    }

    /**
     * 旧版桌面徽标处理（SDK<30）：拦截 `BitmapInfo.applyFlags`，按图标 flags 与 badgeInfo 判断，
     * 对快捷方式/工作/分身徽标分别把返回值置空以跳过宿主绘制。
     */
    object AppBadgeC13 : YukiBaseHooker() {
        /** 读取三个徽标开关并拦截三参 applyFlags；回调内字段查询用 *OrNull，缺失时放行原实现 */
        override fun onHook() {
            val isShortcut = preferences(ModulePrefs).getBoolean("remove_app_shortcut_badge", false)
            val isWork = preferences(ModulePrefs).getBoolean("remove_app_work_badge", false)
            val isClone = preferences(ModulePrefs).getBoolean("remove_app_clone_badge", false)

            //Source BitmapInfo
            "com.android.launcher3.icons.BitmapInfo".toClass().resolve().apply {
                firstMethod { name = "applyFlags"; parameterCount = 3 }.hook {
                    before {
                        runCatching {
                            val drawableCreationFlags = lastArg().get<Int>() ?: 0
                            // 字段缺失时无法判断徽标类型，放行原实现，避免误清徽标
                            val badgeInfoField = firstFieldOrNull { name = "badgeInfo" } ?: run {
                                YLog.debug("AppBadgeC13 -> 未找到 badgeInfo 字段，跳过")
                                return@before
                            }
                            val badgeInfo = badgeInfoField.of(instance).get()
                            val flagsField = firstFieldOrNull { name = "flags" } ?: run {
                                YLog.debug("AppBadgeC13 -> 未找到 flags 字段，跳过")
                                return@before
                            }
                            val flag = flagsField.of(instance).get<Int>() ?: return@before
                            if ((drawableCreationFlags and 2) == 0) {
                                if (badgeInfo != null) {
                                    if (isShortcut) result = null
                                } else if ((flag and 2) != 0) {
                                    //ic_instant_app_badge
                                    //result = null
                                } else if ((flag and 1) != 0) {
                                    //ic_work_app_badge
                                    if (isWork) result = null
                                } else if ((flag and 4) != 0) {
                                    //ic_oplus_clone_app_badge
                                    if (isClone) result = null
                                }
                            }
                        }.onFailure { YLog.debug("AppBadgeC13 -> applyFlags 处理失败", it) }
                    }
                }
            }
        }
    }
}