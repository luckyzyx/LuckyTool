package com.luckyzyx.luckytool.service.tiles

import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import com.highcapable.yukihookapi.hook.log.YLog
import com.luckyzyx.luckytool.IRefreshRateController
import com.luckyzyx.luckytool.service.RefreshRateService

/** 刷新率显示磁贴：通过 RefreshRateService 的 root 控制器切换宿主界面上的刷新率悬浮显示。 */
class RefreshRateDisplayTile : TileService() {
    /** root 控制器缓存，onStartListening 时绑定；为 null 时磁贴显示不可用 */
    private var controller: IRefreshRateController? = null

    /** 开始监听磁贴时绑定 root 服务，绑定完成后按控制器状态刷新显示 */
    override fun onStartListening() {
        RefreshRateService.get(this) {
            controller = it
            refreshData()
        }
    }

    /** 点击磁贴：非激活时开启显示、激活时关闭，随后按最新状态刷新 */
    override fun onClick() {
        runCatching {
            val ctrl = controller
            when (qsTile.state) {
                Tile.STATE_INACTIVE -> ctrl?.refreshRateDisplay = true
                Tile.STATE_ACTIVE -> ctrl?.refreshRateDisplay = false
                else -> {}
            }
        }.onFailure { YLog.error("RefreshRateDisplayTile onClick", it) }
        refreshData()
    }

    /** 控制器缺失或查询失败时显示不可用，否则按开关状态显示激活 / 未激活 */
    private fun refreshData() {
        runCatching {
            val ctrl = controller
            qsTile.state = when {
                ctrl == null -> Tile.STATE_UNAVAILABLE
                ctrl.refreshRateDisplay -> Tile.STATE_ACTIVE
                else -> Tile.STATE_INACTIVE
            }
            qsTile.updateTile()
        }.onFailure { YLog.error("RefreshRateDisplayTile refreshData", it) }
    }
}