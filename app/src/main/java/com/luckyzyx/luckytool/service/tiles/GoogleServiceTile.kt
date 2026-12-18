package com.luckyzyx.luckytool.service.tiles

import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import com.highcapable.yukihookapi.hook.log.YLog
import com.luckyzyx.luckytool.ITileServiceController
import com.luckyzyx.luckytool.service.TilesService

/** Google 服务开关磁贴：通过 TilesService 的 root 控制器读写宿主 "customize_control_cn_gms" 设置项。 */
class GoogleServiceTile : TileService() {
    /** root 控制器缓存，onStartListening 时绑定；为 null 时磁贴显示不可用 */
    private var controller: ITileServiceController? = null

    /** 开始监听磁贴时绑定 TilesService 并刷新显示 */
    override fun onStartListening() {
        TilesService.get(this) {
            controller = it
            refreshData()
        }
    }

    /** 点击磁贴：未激活时开启 Google 服务、激活时关闭，随后刷新显示 */
    override fun onClick() {
        runCatching {
            when (qsTile.state) {
                Tile.STATE_INACTIVE -> controller?.googleStatus = true
                Tile.STATE_ACTIVE -> controller?.googleStatus = false
                Tile.STATE_UNAVAILABLE -> {}
            }
        }.onFailure { YLog.error("GoogleServiceTile onClick", it) }
        refreshData()
    }

    /** 控制器缺失或读取失败时显示不可用，否则按 Google 服务开关状态显示 */
    private fun refreshData() {
        runCatching {
            val ctrl = controller
            qsTile.state = when {
                ctrl == null -> Tile.STATE_UNAVAILABLE
                ctrl.googleStatus -> Tile.STATE_ACTIVE
                else -> Tile.STATE_INACTIVE
            }
            qsTile.updateTile()
        }.onFailure { YLog.error("GoogleServiceTile refreshData", it) }
    }
}