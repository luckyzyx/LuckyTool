package com.luckyzyx.luckytool.service.tiles

import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import android.telephony.SubscriptionManager
import com.highcapable.yukihookapi.hook.log.YLog
import com.luckyzyx.luckytool.ITileServiceController
import com.luckyzyx.luckytool.service.TilesService

/** 5G 开关磁贴：通过 TilesService 的 root 控制器读写默认数据卡的允许网络类型（Android 12+）或首选网络模式。 */
class FiveGTile : TileService() {
    /** root 控制器缓存，onStartListening 时绑定；为 null 时磁贴显示不可用 */
    private var controller: ITileServiceController? = null

    /** 开始监听磁贴时绑定 TilesService 并按当前默认数据卡刷新显示 */
    override fun onStartListening() {
        TilesService.get(this) {
            controller = it
            refreshData()
        }
    }

    /** 点击磁贴：按当前状态翻转默认数据卡的 5G 开关，随后刷新显示 */
    override fun onClick() {
        runCatching {
            val subId = SubscriptionManager.getDefaultDataSubscriptionId()
            if (qsTile.state == Tile.STATE_INACTIVE) controller?.setFiveGStatus(subId, true)
            else if (qsTile.state == Tile.STATE_ACTIVE) controller?.setFiveGStatus(subId, false)
        }.onFailure { YLog.error("FiveGTile onClick", it) }
        refreshData()
    }

    /** 控制器缺失、机型不兼容或查询失败时显示不可用，否则按 5G 开启状态显示 */
    private fun refreshData() {
        runCatching {
            val subId = SubscriptionManager.getDefaultDataSubscriptionId()
            val ctrl = controller
            qsTile.state = when {
                ctrl == null -> Tile.STATE_UNAVAILABLE
                !ctrl.checkCompatibility(subId) -> Tile.STATE_UNAVAILABLE
                ctrl.getFiveGStatus(subId) -> Tile.STATE_ACTIVE
                else -> Tile.STATE_INACTIVE
            }
            qsTile.updateTile()
        }.onFailure { YLog.error("FiveGTile refreshData", it) }
    }
}