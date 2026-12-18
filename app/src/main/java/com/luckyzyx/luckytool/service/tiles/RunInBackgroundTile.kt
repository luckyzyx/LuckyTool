package com.luckyzyx.luckytool.service.tiles

import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import com.highcapable.yukihookapi.hook.log.YLog
import com.luckyzyx.luckytool.ITileServiceController
import com.luckyzyx.luckytool.service.TilesService
import com.luckyzyx.luckytool.utils.closeCollapse

/** 后台运行磁贴：点击后请求系统以小窗 / 后台流模式继续运行当前应用，本身不维持开关状态。 */
class RunInBackgroundTile : TileService() {
    /** root 控制器缓存，onStartListening 时绑定；为 null 时磁贴显示不可用 */
    private var controller: ITileServiceController? = null

    /** 开始监听磁贴时绑定 TilesService 并刷新显示 */
    override fun onStartListening() {
        TilesService.get(this) {
            controller = it
            refreshData()
        }
    }

    /** 点击磁贴：仅在未激活时收起面板并启动后台运行模式，已激活或不可用时不重复触发 */
    override fun onClick() {
        runCatching {
            when (qsTile.state) {
                Tile.STATE_INACTIVE -> {
                    closeCollapse()
                    controller?.startMirageWindowMode()
                }

                Tile.STATE_ACTIVE -> {}

                Tile.STATE_UNAVAILABLE -> {}
            }
        }.onFailure { YLog.error("RunInBackgroundTile onClick", it) }
        refreshData()
    }

    /** 该磁贴是一次性动作入口，控制器可用时固定显示为未激活 */
    private fun refreshData() {
        runCatching {
            qsTile.state = if (controller == null) Tile.STATE_UNAVAILABLE
            else Tile.STATE_INACTIVE
            qsTile.updateTile()
        }.onFailure { YLog.error("RunInBackgroundTile refreshData", it) }
    }
}