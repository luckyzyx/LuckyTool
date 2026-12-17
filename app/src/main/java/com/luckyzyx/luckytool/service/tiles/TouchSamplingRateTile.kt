package com.luckyzyx.luckytool.service.tiles

import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import com.highcapable.yukihookapi.hook.log.YLog
import com.luckyzyx.luckytool.ITileServiceController
import com.luckyzyx.luckytool.service.TilesService
import com.luckyzyx.luckytool.utils.GlobalKeyValue.keyTouchSamplingRate
import com.luckyzyx.luckytool.utils.GlobalKeyValue.keyTouchSamplingRateLevel
import com.luckyzyx.luckytool.utils.SettingsPrefs
import com.luckyzyx.luckytool.utils.getString
import com.luckyzyx.luckytool.utils.putBoolean

/** 触控采样率磁贴：通过 TilesService 的 root 控制器写入触控面板 / touchHidl 节点，并同步自启偏好。 */
class TouchSamplingRateTile : TileService() {
    /** root 控制器缓存，onStartListening 时绑定；为 null 时磁贴显示不可用 */
    private var controller: ITileServiceController? = null

    /** 开始监听磁贴时绑定 TilesService 并刷新显示 */
    override fun onStartListening() {
        TilesService.get(this) {
            controller = it
            refreshData()
        }
    }

    /** 点击磁贴：未激活时写入偏好的采样率档位、激活时恢复为 0，并同步自启偏好 */
    override fun onClick() {
        runCatching {
            val level = getString(SettingsPrefs, keyTouchSamplingRateLevel, "240")
            when (qsTile.state) {
                Tile.STATE_INACTIVE -> {
                    // 偏好值异常时不做写入，避免 parseInt 抛异常中断点击流程
                    level.toIntOrNull()?.let { controller?.touchMode = it }
                    putBoolean(SettingsPrefs, keyTouchSamplingRate, true)
                }

                Tile.STATE_ACTIVE -> {
                    controller?.touchMode = 0
                    putBoolean(SettingsPrefs, keyTouchSamplingRate, false)
                }

                Tile.STATE_UNAVAILABLE -> {}
            }
        }.onFailure { YLog.error("TouchSamplingRateTile onClick", it) }
        refreshData()
    }

    /** 控制器缺失、设备不支持或读取失败时显示不可用并关闭自启偏好，否则按采样率是否大于 0 显示 */
    private fun refreshData() {
        runCatching {
            val ctrl = controller
            qsTile.state = when {
                ctrl == null -> Tile.STATE_UNAVAILABLE
                !ctrl.checkTouchMode() -> Tile.STATE_UNAVAILABLE
                ctrl.touchMode > 0 -> Tile.STATE_ACTIVE
                else -> Tile.STATE_INACTIVE
            }
            qsTile.updateTile()
            if (qsTile.state == Tile.STATE_UNAVAILABLE) putBoolean(
                SettingsPrefs, keyTouchSamplingRate, false
            )
        }.onFailure { YLog.error("TouchSamplingRateTile refreshData", it) }
    }
}