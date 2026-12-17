package com.luckyzyx.luckytool.service.tiles

import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import com.highcapable.yukihookapi.hook.log.YLog
import com.luckyzyx.luckytool.IAdbDebugController
import com.luckyzyx.luckytool.service.AdbService
import com.luckyzyx.luckytool.utils.OtherPrefs
import com.luckyzyx.luckytool.utils.getString

/** 远程 ADB 磁贴：通过 AdbService 的 root 控制器设置 service.adb.tcp.port 并重启 adbd。 */
class RemoteAdbTile : TileService() {
    /** root 控制器缓存，onStartListening 时绑定；为 null 时磁贴显示不可用 */
    private var controller: IAdbDebugController? = null

    /** 开始监听磁贴时绑定 AdbService 并刷新显示 */
    override fun onStartListening() {
        AdbService.get(this) {
            controller = it
            refreshData()
        }
    }

    /**
     * 点击磁贴：未激活时读取偏好端口并开启网络 ADB；激活时先写入 -1 让 adbd 退出网络模式，
     * 重启后再把端口清为 0，避免下次开机自动开启。
     */
    override fun onClick() {
        runCatching {
            when (qsTile.state) {
                Tile.STATE_INACTIVE -> {
                    val port = getString(OtherPrefs, "adb_port", "6666")
                    val portValue = port.toIntOrNull() ?: 0
                    if (port.isNotBlank() && portValue > 0) {
                        controller?.adbPort = portValue
                        controller?.restartAdb()
                    }
                }

                Tile.STATE_ACTIVE -> {
                    controller?.adbPort = -1
                    controller?.restartAdb()
                    controller?.adbPort = 0
                }

                Tile.STATE_UNAVAILABLE -> {}
            }
        }.onFailure { YLog.error("RemoteAdbTile onClick", it) }
        refreshData()
    }

    /** 控制器缺失或读取失败时显示不可用，否则按当前 ADB 端口是否大于 0 显示激活状态 */
    private fun refreshData() {
        runCatching {
            val ctrl = controller
            qsTile.state = when {
                ctrl == null -> Tile.STATE_UNAVAILABLE
                (ctrl.adbPort) > 0 -> Tile.STATE_ACTIVE
                else -> Tile.STATE_INACTIVE
            }
            qsTile.updateTile()
        }.onFailure { YLog.error("RemoteAdbTile refreshData", it) }
    }
}