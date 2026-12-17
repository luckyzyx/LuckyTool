package com.luckyzyx.luckytool.service.tiles

import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import com.highcapable.yukihookapi.hook.log.YLog
import com.luckyzyx.luckytool.ITileServiceController
import com.luckyzyx.luckytool.service.TilesService

/** 极暗模式（额外调暗）磁贴：通过 TilesService 的 root 控制器切换系统的 ReduceBrightColors 开关。 */
class ExtraDimModeTile : TileService() {
    /** root 控制器缓存，onStartListening 时绑定；为 null 时磁贴显示不可用 */
    private var controller: ITileServiceController? = null

    /** 开始监听磁贴时绑定 TilesService 并刷新显示 */
    override fun onStartListening() {
        TilesService.get(this) {
            controller = it
            refreshData()
        }
    }

    /** 点击磁贴：按当前状态翻转极暗模式，并按目标状态立即更新磁贴显示 */
    override fun onClick() {
        runCatching {
            val ctrl = controller ?: return refreshData()
            val target = when (qsTile.state) {
                Tile.STATE_INACTIVE -> true
                Tile.STATE_ACTIVE -> false
                else -> return refreshData()
            }
            ctrl.darkMode = target
            //setReduceBrightColorsActivated 只写入 Settings.Secure, 服务内的激活状态(darkMode 读取的值)稍后才更新,
            //立即回读可能得到旧状态, 故按目标状态显示; 下次 onStartListening 再同步实际状态
            qsTile.state = if (target) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
            qsTile.updateTile()
        }.onFailure { YLog.error("ExtraDimModeTile onClick", it) }
    }

    /** 控制器缺失或功能不可用时显示不可用，否则按极暗模式开关状态显示 */
    private fun refreshData() {
        runCatching {
            val ctrl = controller
            qsTile.state = when {
                ctrl == null -> Tile.STATE_UNAVAILABLE
                !ctrl.checkDarkMode() -> Tile.STATE_UNAVAILABLE
                ctrl.darkMode -> Tile.STATE_ACTIVE
                else -> Tile.STATE_INACTIVE
            }
            qsTile.updateTile()
        }.onFailure { YLog.error("ExtraDimModeTile refreshData", it) }
    }
}