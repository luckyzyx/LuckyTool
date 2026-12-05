package com.luckyzyx.luckytool.hook.scopes.settings

import android.app.Activity
import android.content.ComponentName
import android.content.Intent
import android.provider.Settings
import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.yukihookapi.extension.kavaref.hook
import com.highcapable.yukihookapi.extension.kavaref.toClass
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker

/**
 * 修复开发者快捷开关长按跳转
 *
 * ColorOS 把设置里所有快捷开关的长按都交给 TileLongClickActivity 分发，
 * 但它的列表里没有「无线调试」和「显示点按操作」，这两个开关长按后什么都不打开，
 * 只是把设置的现有页面带到前台。这里在 onCreate 之后补上它们的跳转：
 * 无线调试 -> 无线调试页面；显示点按操作 -> 开发者选项。
 *
 * ColorOS sends every Settings tile long-press to TileLongClickActivity, whose list
 * misses Wireless debugging and Show taps, so long-pressing them only brings Settings
 * to the front. After onCreate, open the matching page for these two tiles.
 */
object FixDeveloperTileLongPress : YukiBaseHooker() {

    private const val WIRELESS_DEBUGGING_TILE =
        "com.android.settings.development.qstile.AdbWirelessDebuggingDevelopmentTile"
    private const val SHOW_TAPS_TILE =
        "com.android.settings.development.qstile.DevelopmentTiles\$ShowTaps"

    override fun onHook() {
        //Source TileLongClickActivity
        "com.oplus.settings.feature.display.video.TileLongClickActivity".toClass().resolve()
            .firstMethodOrNull { name = "onCreate" }?.hook {
                after {
                    val activity = instance<Activity>()
                    @Suppress("DEPRECATION")
                    val tile = activity.intent
                        ?.getParcelableExtra<ComponentName>(Intent.EXTRA_COMPONENT_NAME)
                        ?: return@after
                    if (tile.packageName != activity.packageName) return@after
                    val target = when (tile.className) {
                        WIRELESS_DEBUGGING_TILE -> wirelessDebuggingIntent(activity)
                        SHOW_TAPS_TILE -> developerOptionsIntent(activity, "show_touches")
                        else -> return@after
                    }
                    runCatching { activity.startActivity(target) }.onFailure {
                        runCatching { activity.startActivity(developerOptionsIntent(activity, null)) }
                    }
                }
            }
    }

    private fun wirelessDebuggingIntent(activity: Activity) = Intent(Intent.ACTION_MAIN).apply {
        component = ComponentName(activity.packageName, "com.android.settings.SubSettings")
        putExtra(
            ":settings:show_fragment",
            "com.android.settings.development.AdbWirelessDebuggingFragment"
        )
        activity.resources.getIdentifier("enable_adb_wireless", "string", activity.packageName)
            .takeIf { it != 0 }?.let { putExtra(":settings:show_fragment_title_resid", it) }
    }

    private fun developerOptionsIntent(activity: Activity, highlightKey: String?) =
        Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS).apply {
            setPackage(activity.packageName)
            if (highlightKey != null) putExtra(":settings:fragment_args_key", highlightKey)
        }
}
