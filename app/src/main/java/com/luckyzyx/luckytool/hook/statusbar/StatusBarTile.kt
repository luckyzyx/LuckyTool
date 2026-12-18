package com.luckyzyx.luckytool.hook.statusbar

import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.luckyzyx.luckytool.hook.scopes.systemui.ControlCenterTiles
import com.luckyzyx.luckytool.hook.scopes.systemui.CustomTileBackgroundTransparency
import com.luckyzyx.luckytool.hook.scopes.systemui.FixTileAlignBothSides
import com.luckyzyx.luckytool.hook.scopes.systemui.ForceDisplayOfDeviceControlsTiles
import com.luckyzyx.luckytool.hook.scopes.systemui.ForceDisplayOfRingingStatusToggleTiles
import com.luckyzyx.luckytool.hook.scopes.systemui.LongPressTileOpenThePage
import com.luckyzyx.luckytool.hook.scopes.systemui.MediaPlayerPanel
import com.luckyzyx.luckytool.hook.scopes.systemui.RemoveControlCenterTileCountLimit
import com.luckyzyx.luckytool.hook.scopes.systemui.RestorePageLayoutRowCountForEditTiles
import com.luckyzyx.luckytool.hook.scopes.systemui.SpecialTileTopGap
import com.luckyzyx.luckytool.utils.A13
import com.luckyzyx.luckytool.utils.ModulePrefs
import com.luckyzyx.luckytool.utils.SDK
import com.luckyzyx.luckytool.utils.getOSVersionCode
import org.luckypray.dexkit.DexKitBridge

/**
 * SystemUI 控制中心磁贴相关功能的 hook 入口，运行在 SystemUI 进程。
 * 按模块设置项与宿主版本选择要加载的磁贴子 hooker，自身不做具体拦截。
 * @property dexKitBridge 仅在 onHook 内有效的 DexKit 桥，透传给需要结构定位的子 hooker
 */
class StatusBarTile(val dexKitBridge: DexKitBridge) : YukiBaseHooker() {

    /**
     * 读取宿主版本与磁贴设置，逐项加载已启用的子 hooker。
     * 设置未开启或版本不满足的项直接跳过，宿主保持原有磁贴行为。
     */
    override fun onHook() {
        val osCode = getOSVersionCode

        //强制显示响铃状态切换磁贴
        if (preferences(ModulePrefs).getBoolean("force_display_of_ringing_status_toggle_tiles", false)) {
            loadHooker(ForceDisplayOfRingingStatusToggleTiles)
        }

        //强制启用设备控制器磁贴
        if (preferences(ModulePrefs).getBoolean("force_display_of_device_controls_tiles", false)) {
            loadHooker(ForceDisplayOfDeviceControlsTiles)
        }

        //磁贴长按跳转事件：Android 13 起宿主才有对应长按入口
        if (preferences(ModulePrefs).getBoolean("restore_some_tile_long_press_event", false)) {
            if (SDK >= A13) loadHooker(LongPressTileOpenThePage)
        }

        //特殊磁贴间隙
        if (preferences(ModulePrefs).getBoolean("control_center_custom_gaps_for_special_tile", false)) {
            if (osCode >= 27) loadHooker(SpecialTileTopGap)
        }

        //媒体播放器面板：宿主 osCode 26 起提供对应实现，低版本不加载
        if (osCode >= 26) loadHooker(MediaPlayerPanel)

        //磁贴布局
        loadHooker(ControlCenterTiles)

        //经典控制中心 横屏磁贴两侧对齐
        if (preferences(ModulePrefs).getBoolean("fix_tile_align_both_sides", false)) {
            if (osCode >= 26) loadHooker(FixTileAlignBothSides)
        }

        //恢复磁贴编辑页面布局行数
        if (preferences(ModulePrefs).getBoolean("restore_page_layout_row_count_for_edit_tiles", false)) {
            if (SDK >= A13) loadHooker(RestorePageLayoutRowCountForEditTiles)
        }

        //自定义磁贴背景透明度：仅 osCode 27..33 的宿主存在可改的磁贴背景实现
        if (osCode in 27..33) loadHooker(CustomTileBackgroundTransparency)

        //移除控制中心磁贴数量限制：仅在 osCode < 37 的宿主上加载
        if (preferences(ModulePrefs).getBoolean("remove_control_center_tile_count_limit", false)) {
            if (osCode < 37) loadHooker(RemoveControlCenterTileCountLimit(dexKitBridge))
        }
    }
}