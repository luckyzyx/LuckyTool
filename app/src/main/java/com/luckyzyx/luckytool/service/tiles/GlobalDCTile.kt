package com.luckyzyx.luckytool.service.tiles

import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import com.highcapable.yukihookapi.hook.log.YLog
import com.luckyzyx.luckytool.ITileServiceController
import com.luckyzyx.luckytool.service.TilesService
import com.luckyzyx.luckytool.utils.GlobalKeyValue.keyGlobalDCMode
import com.luckyzyx.luckytool.utils.SettingsPrefs
import com.luckyzyx.luckytool.utils.putBoolean

/** 全局 DC 调光磁贴：通过 TilesService 的 root 控制器读写 dimlayer_hbm 节点，并同步自启偏好。 */
class GlobalDCTile : TileService() {
    /** root 控制器缓存，onStartListening 时绑定；为 null 时磁贴显示不可用 */
    private var controller: ITileServiceController? = null

    /** 开始监听磁贴时绑定 TilesService 并刷新显示 */
    override fun onStartListening() {
        TilesService.get(this) {
            controller = it
            refreshData()
        }
    }

    /** 点击磁贴：翻转全局 DC 模式并写入自启偏好，保证开机 / 磁贴自启时沿用该状态 */
    override fun onClick() {
        runCatching {
            when (qsTile.state) {
                Tile.STATE_INACTIVE -> {
                    controller?.globalDCMode = true
                    putBoolean(SettingsPrefs, keyGlobalDCMode, true)
                }

                Tile.STATE_ACTIVE -> {
                    controller?.globalDCMode = false
                    putBoolean(SettingsPrefs, keyGlobalDCMode, false)
                }

                Tile.STATE_UNAVAILABLE -> {}
            }
        }.onFailure { YLog.error("GlobalDCTile onClick", it) }
        refreshData()
    }

    /** 控制器缺失、设备不支持或读取失败时显示不可用并关闭自启偏好，否则按实际开关状态显示 */
    private fun refreshData() {
        runCatching {
            val ctrl = controller
            qsTile.state = when {
                ctrl == null -> Tile.STATE_UNAVAILABLE
                !ctrl.checkGlobalDCMode() -> Tile.STATE_UNAVAILABLE
                ctrl.globalDCMode -> Tile.STATE_ACTIVE
                else -> Tile.STATE_INACTIVE
            }
            qsTile.updateTile()
            if (qsTile.state == Tile.STATE_UNAVAILABLE) putBoolean(
                SettingsPrefs, keyGlobalDCMode, false
            )
        }.onFailure { YLog.error("GlobalDCTile refreshData", it) }
    }
}