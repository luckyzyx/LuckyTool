package com.luckyzyx.luckytool.hook.scopes.systemui

import android.graphics.drawable.ShapeDrawable
import android.view.View
import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.kavaref.extension.VariousClass
import com.highcapable.yukihookapi.extension.kavaref.hook
import com.highcapable.yukihookapi.extension.kavaref.toClass
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.luckyzyx.luckytool.utils.ModulePrefs
import com.luckyzyx.luckytool.utils.ThemeUtils.isNightMode
import com.luckyzyx.luckytool.utils.formatColorAlpha

/**
 * 磁贴背景透明度：分别 hook 媒体面板背景 Drawable、普通磁贴与高亮磁贴的 generateDrawable，
 * 只在非夜间模式、且设置值有效时改写背景颜色 alpha；高亮磁贴仅处理未激活态（type == 1）。
 */
object CustomTileBackgroundTransparency : YukiBaseHooker() {
    /** 读取透明度设置并安装三组磁贴背景 hook */
    override fun onHook() {
        //当前透明度设置值（0~10 对应 0~1，-1 表示不改）
        val customAlpha = preferences(ModulePrefs).getInt("custom_tile_background_transparency", -1)

        //Source OplusQsMediaPanelBgDrawable status_bar_qs_tile_bg_color_inactive
        "com.oplus.systemui.qs.media.OplusQsMediaPanelBgDrawable".toClass().resolve().apply {
            firstConstructor { parameterCount = 5 }.hook {
                before {
                    if (customAlpha < 0) return@before
                    val value = customAlpha / 10.0F
                    val view = firstArg().get<View>() ?: return@before
                    //夜间模式保留宿主深色背景，不套用透明化
                    if (view.context.isNightMode) return@before
                    val color = arg(1).get<Int>() ?: 0
                    val newColor = formatColorAlpha(color, value)
                    arg(1).set(newColor)
                }
            }
        }

        //Source OplusQSTileBaseView status_bar_qs_tile_bg_color_inactive
        VariousClass(
            "com.oplusos.systemui.qs.qstileimpl.OplusQSTileBaseView",  //C13
            "com.oplus.systemui.qs.qstileimpl.OplusQSTileBaseView",  //C14
            "com.oplus.systemui.qs.base.tile.OplusQSTileBaseView"  //C15
        ).toClass().resolve().apply {
            firstMethod { name = "generateDrawable" }.hook {
                after {
                    if (customAlpha < 0) return@after
                    val value = customAlpha / 10.0F
                    val view = instance<View>()
                    if (view.context.isNightMode) return@after
                    val type = firstArg().get<Int>() ?: 0
                    val shapeDrawable = result<ShapeDrawable>() ?: return@after
                    //type == 1 为未激活磁贴背景，其余状态保持原色
                    if (type == 1) {
                        val color = shapeDrawable.paint.color
                        val newColor = formatColorAlpha(color, value)
                        shapeDrawable.paint.color = newColor
                    }
                }
            }
        }

        //Source OplusQSHighlightTileView status_bar_qs_tile_bg_color_inactive
        VariousClass(
            "com.oplusos.systemui.qs.qstileimpl.OplusQSHighlightTileView",  //C13
            "com.oplus.systemui.qs.qstileimpl.OplusQSHighlightTileView",  //C14
            "com.oplus.systemui.qs.base.tile.OplusQSHighlightTileView"  //C15
        ).toClass().resolve().apply {
            firstMethod { name = "generateDrawable" }.hook {
                after {
                    if (customAlpha < 0) return@after
                    val value = customAlpha / 10.0F
                    val view = instance<View>()
                    if (view.context.isNightMode) return@after
                    val type = firstArg().get<Int>() ?: 0
                    val shapeDrawable = result<ShapeDrawable>() ?: return@after
                    //与普通磁贴一致，只处理未激活态背景
                    if (type == 1) {
                        val color = shapeDrawable.paint.color
                        val newColor = formatColorAlpha(color, value)
                        shapeDrawable.paint.color = newColor
                    }
                }
            }
        }

    }
}