package com.luckyzyx.luckytool.hook.scopes.systemui

import android.annotation.SuppressLint
import android.graphics.drawable.Drawable
import android.view.View
import androidx.appcompat.content.res.AppCompatResources
import com.android.internal.graphics.drawable.BackgroundBlurDrawable
import com.highcapable.kavaref.KavaRef.Companion.asResolver
import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.yukihookapi.extension.kavaref.hook
import com.highcapable.yukihookapi.extension.kavaref.toClass
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.highcapable.yukihookapi.hook.log.YLog
import com.luckyzyx.luckytool.utils.ModulePrefs
import com.luckyzyx.luckytool.utils.dp
import com.luckyzyx.luckytool.utils.getOSVersionCode

/**
 * 通知背景的透明度与模糊效果开关。
 *
 * SystemUI 进程内按系统版本装载：ColorOS 15（API 34+）走 V15，旧版本走 V14。
 * 读取模块偏好并通过 dataChannel 实时更新；透明度模式下改通知背景 drawable 的 alpha，
 * 模糊模式下接管背景样式与模糊 drawable 的半径。
 */
object NotificationBackgroundBlurAlpha : YukiBaseHooker() {
    /** 模块入口：按系统版本选择对应的通知背景 hooker。 */
    override fun onHook() {
        val osCode = getOSVersionCode
        if (osCode >= 34) loadHooker(NotificationBackgroundBlurAlphaV15)
        else loadHooker(NotificationBackgroundBlurAlphaV14)
    }

    /** ColorOS 15 及以上的通知背景透明度 / 模糊实现。 */
    object NotificationBackgroundBlurAlphaV15 : YukiBaseHooker() {
        /** 读取偏好并挂通知背景绘制、样式判定与分组背景展开三处 hook。 */
        override fun onHook() {
            var customAlpha =
                preferences(ModulePrefs).getInt("custom_notification_background_transparency", -1)
            dataChannel.wait<Int>("custom_notification_background_transparency") {
                customAlpha = it
            }
            var enableBlur =
                preferences(ModulePrefs).getBoolean("enable_notification_background_blur_effect", false)
            dataChannel.wait<Boolean>("enable_notification_background_blur_effect") {
                enableBlur = it
            }

            //Source NotificationBackgroundView
            "com.android.systemui.statusbar.notification.row.NotificationBackgroundView".toClass()
                .resolve().apply {
                    firstMethod { name = "draw";parameterCount = 2 }.hook {
                        before {
                            // 未开启自定义透明度或启用模糊时保持宿主原绘制
                            if (customAlpha < 0 || enableBlur) return@before
                            val alphaValue = customAlpha * 25
                            val mBackground = lastArg().get<Drawable>() ?: return@before
                            mBackground.alpha = alphaValue
                        }
                    }
                }

            //Source NotificationBackgroundViewExtImp
            "com.oplus.systemui.statusbar.notification.row.NotificationBackgroundViewExtImp".toClass()
                .resolve().apply {
                    firstMethod { name = "getOplusStyle";superclass() }.hook {
                        before {
                            // 未设置自定义透明度时不干预宿主样式选择
                            if (customAlpha < 0) return@before
                            result = if (enableBlur) true else false
                        }
                    }
                }

            //Source ExpandableNotificationRow
            "com.android.systemui.statusbar.notification.row.ExpandableNotificationRow".toClass()
                .resolve().apply {
                    firstMethod { name = "updateBackgroundForGroupState" }.hook {
                        before {
                            // 仅在自定义透明度 + 模糊同时开启时强制分组背景跟随展开态
                            if (customAlpha < 0 || !enableBlur) return@before
                            val field = firstFieldOrNull { name = "mShowGroupBackgroundWhenExpanded" }
                            if (field == null) {
                                YLog.error("NotificationBackgroundBlurAlpha: mShowGroupBackgroundWhenExpanded not found, skip")
                                return@before
                            }
                            runCatching { field.of(instance).set(true) }
                                .onFailure { YLog.error("NotificationBackgroundBlurAlpha: set group background failed", it) }
                        }
                    }
                }
        }
    }

    /** ColorOS 14 的通知背景透明度 / 模糊实现，额外接管 blur 绘制与预览弹窗背景。 */
    object NotificationBackgroundBlurAlphaV14 : YukiBaseHooker() {
        /** 宿主 `blurMediaPanel` 传入的禁用模糊标记，最近一次回调写入，供 `decideBlurDrawable` 判定。 */
        private var disableBlur = false

        /** 读取偏好并挂背景绘制、样式、模糊 drawable、媒体面板模糊与种子卡片背景等 hook。 */
        @SuppressLint("DiscouragedApi")
        override fun onHook() {
            var customAlpha =
                preferences(ModulePrefs).getInt("custom_notification_background_transparency", -1)
            dataChannel.wait<Int>("custom_notification_background_transparency") {
                customAlpha = it
            }
            var enableBlur =
                preferences(ModulePrefs).getBoolean("enable_notification_background_blur_effect", false)
            dataChannel.wait<Boolean>("enable_notification_background_blur_effect") {
                enableBlur = it
            }

            //Source NotificationBackgroundView
            "com.android.systemui.statusbar.notification.row.NotificationBackgroundView".toClass()
                .resolve().apply {
                    firstMethod { name = "draw";parameterCount = 2 }.hook {
                        before {
                            // 未开启自定义透明度或启用模糊时保持宿主原绘制
                            if (customAlpha < 0 || enableBlur) return@before
                            val alphaValue = customAlpha * 25
                            val mBackground = lastArg().get<Drawable>() ?: return@before
                            mBackground.alpha = alphaValue
                        }
                    }
                }

            //Source NotificationBackgroundViewExtImp
            "com.oplus.systemui.statusbar.notification.row.NotificationBackgroundViewExtImp".toClass()
                .resolve().apply {
                    firstMethod { name = "getOplusStyle";superclass() }.hook {
                        before {
                            // 未设置自定义透明度时不干预宿主样式选择
                            if (customAlpha < 0) return@before
                            result = if (enableBlur) true else false
                        }
                    }
                    firstMethod { name = "drawBlur";superclass() }.hook {
                        before {
                            // 用模糊开关决定宿主是否走模糊绘制分支
                            if (customAlpha < 0) return@before
                            result = if (enableBlur) true else false
                        }
                    }
                    firstMethod { name = "decideBlurDrawable" }.hook {
                        before {
                            // 未设置自定义透明度时完全沿用宿主逻辑
                            if (customAlpha < 0) return@before
                            if (!disableBlur) {
                                // 依赖的 delegate / setBlurType 缺失时打日志跳过，不打断宿主
                                val delegate = runCatching {
                                    firstMethodOrNull { name = "getRowBlurDelegate";superclass() }
                                        ?.of(instance)?.invoke()
                                }.getOrNull()
                                if (delegate == null) {
                                    YLog.error("NotificationBackgroundBlurAlpha: getRowBlurDelegate not found, skip setBlurType")
                                    return@before
                                }
                                val setBlurType = delegate.asResolver().firstMethodOrNull {
                                    name = "setBlurType";superclass()
                                }
                                if (setBlurType == null) {
                                    YLog.error("NotificationBackgroundBlurAlpha: setBlurType not found, skip")
                                    return@before
                                }
                                runCatching { setBlurType.invoke(1) }
                                    .onFailure { YLog.error("NotificationBackgroundBlurAlpha: setBlurType failed", it) }
                            }
                        }
                        after {
                            // 仅在自定义透明度开启时同步模糊半径；值已一致则不重复设置
                            if (customAlpha < 0) return@after
                            val value = customAlpha * 25
                            val res = result<Drawable>() ?: return@after
                            if (res is BackgroundBlurDrawable) {
                                val field = res.asResolver().firstFieldOrNull { name = "mBlurRadius" }
                                if (field == null) {
                                    YLog.error("NotificationBackgroundBlurAlpha: mBlurRadius not found, skip")
                                    return@after
                                }
                                val mBlurRadius = runCatching { field.get<Int>() }.getOrNull()
                                    ?: return@after
                                if (mBlurRadius != value.dp) res.setBlurRadius(value.dp)
                            }
                        }
                    }
                }

            //Source OplusRowsBlurManager
            "com.oplus.systemui.blur.OplusRowsBlurManager".toClass().resolve().apply {
                firstMethod { name = "blurMediaPanel" }.hook {
                    before {
                        // 未开启自定义透明度时不记录，避免干扰宿主自身状态
                        if (customAlpha < 0) return@before
                        disableBlur = runCatching { firstArg().get<Boolean>() }.getOrNull() ?: false
                    }
                }
            }

            //Source ExpandableNotificationRow
            "com.android.systemui.statusbar.notification.row.ExpandableNotificationRow".toClass()
                .resolve().apply {
                    firstMethod { name = "updateBackgroundForGroupState" }.hook {
                        before {
                            // 仅在自定义透明度 + 模糊同时开启时强制分组背景跟随展开态
                            if (customAlpha < 0 || !enableBlur) return@before
                            val field = firstFieldOrNull { name = "mShowGroupBackgroundWhenExpanded" }
                            if (field == null) {
                                YLog.error("NotificationBackgroundBlurAlpha: mShowGroupBackgroundWhenExpanded not found, skip")
                                return@before
                            }
                            runCatching { field.of(instance).set(true) }
                                .onFailure { YLog.error("NotificationBackgroundBlurAlpha: set group background failed", it) }
                        }
                    }
                }

            //Source SeedlingItemRow
            "com.oplus.systemui.plugins.seedling.notification.widget.SeedlingItemRow".toClass()
                .resolve().apply {
                    firstMethod { name = "initBackground" }.hook {
                        after {
                            // 任何依赖缺失都只记录日志并跳过，不能让异常逃逸到宿主回调
                            runCatching {
                                val view = instance<View>()
                                val drawableId = view.resources.getIdentifier(
                                    "notification_seed_action_rounded_bg", "drawable",
                                    this@NotificationBackgroundBlurAlphaV14.packageName
                                )
                                val drawable = AppCompatResources.getDrawable(view.context, drawableId)
                                    ?: return@runCatching
                                // 背景图透明度跟随自定义透明度（255 / 10 * alpha）
                                val newDrawable = drawable.mutate().apply {
                                    alpha = 255 / 10 * customAlpha
                                }
                                val backgroundNormal = firstFieldOrNull { name = "mBackgroundNormal" }
                                    ?.of(instance)?.get()
                                if (backgroundNormal == null) {
                                    YLog.error("NotificationBackgroundBlurAlpha: mBackgroundNormal not found, skip")
                                    return@runCatching
                                }
                                val setCustomBackground = backgroundNormal.asResolver()
                                    .firstMethodOrNull {
                                        name = "setCustomBackground";parameters(Drawable::class)
                                    }
                                if (setCustomBackground == null) {
                                    YLog.error("NotificationBackgroundBlurAlpha: setCustomBackground not found, skip")
                                    return@runCatching
                                }
                                runCatching { setCustomBackground.copy().of(backgroundNormal).invoke(newDrawable) }
                                    .onFailure { YLog.error("NotificationBackgroundBlurAlpha: setCustomBackground failed", it) }
                                // 清掉宿主原本的着色，避免自定义背景被染色
                                val setTint = backgroundNormal.asResolver().firstMethodOrNull {
                                    name = "setTint";parameters(Int::class)
                                }
                                if (setTint == null) {
                                    YLog.error("NotificationBackgroundBlurAlpha: setTint not found, skip")
                                    return@runCatching
                                }
                                runCatching { setTint.copy().of(backgroundNormal).invoke(0) }
                                    .onFailure { YLog.error("NotificationBackgroundBlurAlpha: setTint failed", it) }
                            }.onFailure {
                                YLog.error("NotificationBackgroundBlurAlpha: SeedlingItemRow initBackground failed", it)
                            }
                        }
                    }
                }
        }
    }
}