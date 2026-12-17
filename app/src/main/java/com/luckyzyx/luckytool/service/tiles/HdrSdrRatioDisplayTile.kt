package com.luckyzyx.luckytool.service.tiles

import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import com.highcapable.yukihookapi.hook.log.YLog
import com.luckyzyx.luckytool.IRefreshRateController
import com.luckyzyx.luckytool.service.RefreshRateService
import com.luckyzyx.luckytool.utils.A15
import com.luckyzyx.luckytool.utils.SDK

/**
 * HDR/SDR 比率悬浮层磁贴：通过 RefreshRateService 的 root 控制器向 SurfaceFlinger 发送私有 transaction，
 * 切换开发者选项中的同名覆盖层。
 */
class HdrSdrRatioDisplayTile : TileService() {
    /** root 控制器缓存，onStartListening 时绑定；为 null 时磁贴显示不可用 */
    private var controller: IRefreshRateController? = null

    /** 开始监听磁贴时绑定 RefreshRateService 并刷新显示 */
    override fun onStartListening() {
        RefreshRateService.get(this) {
            controller = it
            refreshData()
        }
    }

    /** 点击磁贴：非激活时开启覆盖层、激活时关闭，随后刷新显示 */
    override fun onClick() {
        runCatching {
            val ctrl = controller
            when (qsTile.state) {
                Tile.STATE_INACTIVE -> ctrl?.hdrSdrRatioOverlay = true
                Tile.STATE_ACTIVE -> ctrl?.hdrSdrRatioOverlay = false
                else -> {}
            }
        }.onFailure { YLog.error("HdrSdrRatioDisplayTile onClick", it) }
        refreshData()
    }

    /** 按系统版本与控制器状态更新磁贴；低版本或查询失败时显示不可用 */
    private fun refreshData() {
        runCatching {
            val ctrl = controller
            // 覆盖层由 SurfaceFlinger 提供，Android 15 才有 code 1043，更早的系统无法查询
            qsTile.state = when {
                SDK < A15 || ctrl == null -> Tile.STATE_UNAVAILABLE
                ctrl.hdrSdrRatioOverlay -> Tile.STATE_ACTIVE
                else -> Tile.STATE_INACTIVE
            }
            qsTile.updateTile()
        }.onFailure { YLog.error("HdrSdrRatioDisplayTile refreshData", it) }
    }
}