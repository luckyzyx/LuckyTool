package com.luckyzyx.luckytool.service.tiles

import android.service.quicksettings.TileService
import com.highcapable.yukihookapi.hook.log.YLog
import com.luckyzyx.luckytool.utils.A15
import com.luckyzyx.luckytool.utils.IntentUtils
import com.luckyzyx.luckytool.utils.SDK
import com.luckyzyx.luckytool.utils.closeCollapse

/**
 * 高性能模式磁贴：点击后收起通知栏并跳转系统的性能设置页。
 * Android 15 起性能选项并入电池页面，因此按 SDK 版本选择跳转目标。
 */
class HighPerformanceModeTile : TileService() {
    /** 点击磁贴：收起面板并按系统版本跳转到电池或高性能模式页面 */
    override fun onClick() {
        runCatching {
            closeCollapse()
            if (SDK >= A15) IntentUtils(this).jumpBattery()
            else IntentUtils(this).jumpHighPerformance()
        }.onFailure { YLog.error("HighPerformanceModeTile onClick", it) }
    }
}