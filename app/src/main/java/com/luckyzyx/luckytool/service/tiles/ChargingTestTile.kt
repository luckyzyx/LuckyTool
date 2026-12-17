package com.luckyzyx.luckytool.service.tiles

import android.service.quicksettings.TileService
import com.highcapable.yukihookapi.hook.log.YLog
import com.luckyzyx.luckytool.utils.IntentUtils
import com.luckyzyx.luckytool.utils.closeCollapse

/** 充电测试磁贴：点击后收起通知栏并跳转到电池信息页面。 */
class ChargingTestTile : TileService() {
    /** 点击磁贴：收起面板并打开宿主电池信息界面，跳转失败只记日志不向宿主抛异常 */
    override fun onClick() {
        runCatching {
            closeCollapse()
            IntentUtils(this).jumpBatteryInfo()
        }.onFailure { YLog.error("ChargingTestTile onClick", it) }
    }
}