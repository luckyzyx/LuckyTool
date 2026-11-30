package com.luckyzyx.luckytool.hook.scopes.wirelesssettings

import android.content.Context
import android.content.Intent
import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.yukihookapi.extension.kavaref.hook
import com.highcapable.yukihookapi.extension.kavaref.toClassOrNull
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.highcapable.yukihookapi.hook.log.YLog
import org.lsposed.lsparanoid.Obfuscate

/**
 * 隐藏无法打开的「耳机功能」入口
 *
 * 启用 AirPods 识别后，蓝牙设备详情页会显示「耳机功能」，点击后打开我的设备的
 * com.oplus.mydevices.AIRPODS_SETTING。国内版我的设备才包含该页面，其他地区的我的设备
 * 只声明支持（isMyDeviceSupportAirPods=true）却没有对应 Activity，点击没有反应。
 * 找不到该 Activity 时让 isTotallySupportAirPods 返回 false，入口不再显示。
 */
@Obfuscate
object HideUnsupportedAirPodsFunctions : YukiBaseHooker() {

    private const val ACTION_AIRPODS_SETTING = "com.oplus.mydevices.AIRPODS_SETTING"
    private const val MY_DEVICES = "com.heytap.mydevices"

    @Volatile
    private var hasAirPodsPage: Boolean? = null

    override fun onHook() {
        //Source CachedBluetoothDevice isTotallySupportAirPods
        "com.android.settingslib.bluetooth.CachedBluetoothDevice".toClassOrNull()
            ?.resolve()?.optional(silent = true)
            ?.firstMethodOrNull {
                name = "isTotallySupportAirPods"
                parameters(Context::class)
            }?.hook {
                after {
                    if (result != true) return@after
                    val context = firstArg().get<Context>() ?: return@after
                    if (!hasAirPodsPage(context)) result = false
                }
            } ?: YLog.warn("LuckyTool: CachedBluetoothDevice.isTotallySupportAirPods not found")
    }

    private fun hasAirPodsPage(context: Context): Boolean {
        hasAirPodsPage?.let { return it }
        val intent = Intent(ACTION_AIRPODS_SETTING).setPackage(MY_DEVICES)
        val found = context.packageManager.queryIntentActivities(intent, 0).isNotEmpty()
        hasAirPodsPage = found
        return found
    }
}
