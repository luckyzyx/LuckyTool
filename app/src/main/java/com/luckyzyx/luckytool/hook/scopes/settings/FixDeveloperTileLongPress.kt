package com.luckyzyx.luckytool.hook.scopes.settings

import android.annotation.SuppressLint
import android.app.Activity
import android.content.ComponentName
import android.content.Intent
import android.provider.Settings
import com.highcapable.betterandroid.system.extension.component.getParcelableExtraCompat
import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.yukihookapi.extension.kavaref.intercept
import com.highcapable.yukihookapi.extension.kavaref.toClass
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker

/**
 * 修复开发者快捷开关长按跳转
 *
 * ColorOS 把设置里所有快捷开关的长按都交给 TileLongClickActivity 分发：「无线调试」不在它的列表里，
 * 长按只把设置带到前台；其余开发者开关只统一打开开发者磁贴管理页，不跳到具体开关，也没有高亮。
 * 这里在原 onCreate 之后接管开发者开关的长按：无线调试 -> 无线调试页面；
 * 开发者选项里有对应条目的一律 -> 开发者选项并定位高亮到该开关；
 * 开发者选项里没有对应条目的（例如「传感器已关闭」）继续留给原实现打开磁贴管理页。
 */
object FixDeveloperTileLongPress : YukiBaseHooker() {

    /** 负责分发快捷开关长按的宿主 Activity 类名 */
    private const val TILE_LONG_CLICK_ACTIVITY =
        "com.oplus.settings.feature.display.video.TileLongClickActivity"

    /** 无线调试快捷开关的类名，长按需跳转到独立的无线调试页面 */
    private const val WIRELESS_DEBUGGING_TILE =
        "com.android.settings.development.qstile.AdbWirelessDebuggingDevelopmentTile"

    /** 开发者开关的类名 -> 开发者选项里对应条目的 preference key，长按时用它定位并高亮。 */
    private val developerOptionsKeys = mapOf(
        "com.android.settings.development.qstile.DevelopmentTiles\$ShowTaps" to "show_touches",
        "com.android.settings.development.qstile.DevelopmentTiles\$ShowLayout" to "debug_layout",
        "com.android.settings.development.qstile.DevelopmentTiles\$GPUProfiling" to "track_frame_time",
        "com.android.settings.development.qstile.DevelopmentTiles\$AnimationSpeed" to "window_animation_scale",
        "com.android.settings.development.qstile.DevelopmentTiles\$ForceRTL" to "force_rtl_layout_all_locales",
    )

    /** 安装 hook：在 TileLongClickActivity.onCreate 原实现之后接管开发者开关的长按 */
    override fun onHook() {
        TILE_LONG_CLICK_ACTIVITY.toClass().resolve().apply {
            //Source TileLongClickActivity
            firstMethod { name = "onCreate" }.intercept {
                // 原实现按自己的列表启动目标页并 finish()，接管只能排在其后
                val result = proceed()
                openTileTarget(instance<Activity>())
                result
            }
        }
    }

    /**
     * 按长按磁贴的组件名选择目标页面并启动。
     * 非本应用磁贴或不在开发者开关映射内的磁贴直接返回，保持宿主的原跳转结果；
     * 无线调试优先跳独立页面，其余开发者开关跳到开发者选项并带上高亮 key。
     */
    private fun openTileTarget(activity: Activity) {
        @Suppress("DEPRECATION") val tile =
            activity.intent.getParcelableExtraCompat<ComponentName>(Intent.EXTRA_COMPONENT_NAME)
                ?: return
        // 只处理设置自己发出的磁贴长按，其他来源不接管
        if (tile.packageName != activity.packageName) return
        val target = when (tile.className) {
            WIRELESS_DEBUGGING_TILE -> wirelessDebuggingIntent(activity)
            else -> developerOptionsKeys[tile.className]?.let {
                developerOptionsIntent(
                    activity, it
                )
            } ?: return
        }
        runCatching { activity.startActivity(target) }.onFailure {
            // 目标页无法启动时退回开发者选项首页，至少不留在空白的磁贴管理页
            runCatching { activity.startActivity(developerOptionsIntent(activity, null)) }
        }
    }

    /**
     * 构造无线调试设置页的启动 Intent。
     * 页面标题资源在当前 ROM 中存在时一并带上，避免标题为空；取不到资源时只启动页面。
     */
    @SuppressLint("DiscouragedApi")
    private fun wirelessDebuggingIntent(activity: Activity) = Intent(Intent.ACTION_MAIN).apply {
        component = ComponentName(activity.packageName, "com.android.settings.SubSettings")
        putExtra(
            ":settings:show_fragment",
            "com.android.settings.development.AdbWirelessDebuggingFragment"
        )
        activity.resources.getIdentifier("enable_adb_wireless", "string", activity.packageName)
            .takeIf { it != 0 }?.let { putExtra(":settings:show_fragment_title_resid", it) }
    }

    /**
     * 构造开发者选项页面的启动 Intent；传入 highlightKey 时让宿主定位并高亮对应条目，
     * 传 null 表示只打开开发者选项首页。
     */
    private fun developerOptionsIntent(activity: Activity, highlightKey: String?) =
        Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS).apply {
            setPackage(activity.packageName)
            if (highlightKey != null) putExtra(":settings:fragment_args_key", highlightKey)
        }
}