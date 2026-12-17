package com.luckyzyx.luckytool.service.tiles

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import com.highcapable.yukihookapi.hook.log.YLog
import com.luckyzyx.luckytool.ITileServiceController
import com.luckyzyx.luckytool.service.TilesService

/**
 * 充电旁路供电磁贴：只有在充电中才允许开启旁路供电，电源断开后自动关闭。
 * 磁贴只展示状态并转发操作，sysfs 的实际读写由 TilesService 的 root 控制器完成。
 */
class BypassPowerModeTile : TileService() {
    /** root 控制器缓存，onStartListening 时绑定；为 null 时磁贴显示不可用 */
    private var controller: ITileServiceController? = null

    /** 充放电广播接收器：电源接入 / 断开后刷新旁路状态，断开时顺带关闭旁路供电 */
    val receiver = object : BroadcastReceiver() {
        /** 收到电源接入/断开广播时刷新旁路状态，只处理这两类动作 */
        override fun onReceive(context: Context, intent: Intent) {
            runCatching {
                if (intent.action == Intent.ACTION_POWER_CONNECTED
                    || intent.action == Intent.ACTION_POWER_DISCONNECTED
                ) {
                    refreshBypass()
                }
            }.onFailure { YLog.error("BypassPowerModeTile onReceive", it) }
        }
    }

    /** 创建磁贴时注册电源广播监听 */
    override fun onCreate() {
        super.onCreate()
        runCatching {
            val filter = IntentFilter().apply {
                addAction(Intent.ACTION_POWER_CONNECTED)
                addAction(Intent.ACTION_POWER_DISCONNECTED)
            }
            registerReceiver(receiver, filter)
        }.onFailure { YLog.error("BypassPowerModeTile onCreate", it) }
    }

    /** 销毁磁贴时反注册电源广播，避免接收器泄漏 */
    override fun onDestroy() {
        runCatching { unregisterReceiver(receiver) }
            .onFailure { YLog.error("BypassPowerModeTile onDestroy", it) }
        super.onDestroy()
    }

    /** 开始监听磁贴时绑定 TilesService 并刷新显示 */
    override fun onStartListening() {
        super.onStartListening()
        TilesService.get(this) {
            controller = it
            refreshData()
        }
    }

    /** 点击磁贴：仅在充电中允许从未激活切到激活，激活状态随时可关闭 */
    override fun onClick() {
        runCatching {
            when (qsTile.state) {
                Tile.STATE_INACTIVE -> {
                    if (isCharging()) controller?.bypassMode = true
                }

                Tile.STATE_ACTIVE -> {
                    controller?.bypassMode = false
                }

                Tile.STATE_UNAVAILABLE -> {}
            }
        }.onFailure { YLog.error("BypassPowerModeTile onClick", it) }
        refreshData()
    }

    /** 通过粘性电池广播读取当前是否处于充电中或已充满，读取失败按未充电处理 */
    private fun isCharging(): Boolean {
        return runCatching {
            val intent = registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
            val status = intent?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
            status == BatteryManager.BATTERY_STATUS_CHARGING || status == BatteryManager.BATTERY_STATUS_FULL
        }.onFailure { YLog.error("BypassPowerModeTile isCharging", it) }.getOrDefault(false)
    }

    /** 电源状态变化后调用：非充电中强制关闭旁路供电，再刷新磁贴 */
    private fun refreshBypass() {
        runCatching { if (!isCharging()) controller?.bypassMode = false }
            .onFailure { YLog.error("BypassPowerModeTile refreshBypass", it) }
        refreshData()
    }

    /** 控制器缺失、设备不支持或读取失败时显示不可用，否则按旁路开关状态显示 */
    private fun refreshData() {
        runCatching {
            val ctrl = controller
            qsTile.state = when {
                ctrl == null -> Tile.STATE_UNAVAILABLE
                !ctrl.checkBypassMode() -> Tile.STATE_UNAVAILABLE
                ctrl.bypassMode -> Tile.STATE_ACTIVE
                else -> Tile.STATE_INACTIVE
            }
            qsTile.updateTile()
        }.onFailure { YLog.error("BypassPowerModeTile refreshData", it) }
    }
}