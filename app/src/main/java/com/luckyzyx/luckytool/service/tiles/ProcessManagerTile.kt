package com.luckyzyx.luckytool.service.tiles

import android.service.quicksettings.TileService
import com.highcapable.yukihookapi.hook.log.YLog
import com.luckyzyx.luckytool.utils.IntentUtils
import com.luckyzyx.luckytool.utils.closeCollapse

/** 进程管理磁贴：点击后收起通知栏并跳转到系统的运行中应用页面。 */
class ProcessManagerTile : TileService() {
    /** 点击磁贴：收起面板并打开运行中应用列表，跳转失败只记日志 */
    override fun onClick() {
        runCatching {
            closeCollapse()
            IntentUtils(this).jumpRunningApp()
        }.onFailure { YLog.error("ProcessManagerTile onClick", it) }
    }
}