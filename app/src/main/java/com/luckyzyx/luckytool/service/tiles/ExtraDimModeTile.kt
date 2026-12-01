package com.luckyzyx.luckytool.service.tiles

import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import org.lsposed.lsparanoid.Obfuscate
import com.luckyzyx.luckytool.ITileServiceController
import com.luckyzyx.luckytool.service.TilesService

@Obfuscate
class ExtraDimModeTile : TileService() {
    private var controller: ITileServiceController? = null

    override fun onStartListening() {
        TilesService.get(this) {
            controller = it
            refreshData()
        }
    }

    override fun onClick() {
        val controller = controller ?: return refreshData()
        val target = when (qsTile.state) {
            Tile.STATE_INACTIVE -> true
            Tile.STATE_ACTIVE -> false
            else -> return refreshData()
        }
        controller.darkMode = target
        //setReduceBrightColorsActivated 只写入 Settings.Secure, 服务内的激活状态(darkMode 读取的值)稍后才更新,
        //立即回读可能得到旧状态, 故按目标状态显示; 下次 onStartListening 再同步实际状态
        qsTile.state = if (target) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
        qsTile.updateTile()
    }

    private fun refreshData() {
        qsTile.state = if (controller == null) Tile.STATE_UNAVAILABLE
        else if (!controller!!.checkDarkMode()) Tile.STATE_UNAVAILABLE
        else if (controller!!.darkMode) Tile.STATE_ACTIVE
        else Tile.STATE_INACTIVE
        qsTile.updateTile()
    }
}
