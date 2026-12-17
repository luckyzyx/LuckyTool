package com.luckyzyx.luckytool.hook.hookers

import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.luckyzyx.luckytool.hook.scopes.systemui.HookSystemUIFeature
import com.luckyzyx.luckytool.hook.scopes.systemui.RemoveAutoEnterSuperPowerSave
import com.luckyzyx.luckytool.utils.DexkitUtils

/**
 * 系统界面（SystemUI）总入口：在 SystemUI 进程内统一分发特性开关、状态栏、手势、锁屏等 hooker。
 */
object HookSystemUI : YukiBaseHooker() {
    /**
     * 先在一个 DexKit 桥生命周期内安装依赖 DexKit 定位的 hooker，再安装其余不依赖 DexKit 的 hooker。
     */
    override fun onHook() {

        DexkitUtils.create(appInfo.sourceDir) { dexKitBridge ->
            //系统界面Feature
            loadHooker(HookSystemUIFeature(dexKitBridge))

            //状态栏功能
            loadHooker(HookSystemUIStatusBar(dexKitBridge))

            //移除强制进入超级省电模式
            loadHooker(RemoveAutoEnterSuperPowerSave(dexKitBridge))

            //全面屏手势相关
            loadHooker(HookSystemUIGesture(dexKitBridge))
        }

        //锁屏
        loadHooker(HookSystemUILockScreen)

        //对话框相关
        loadHooker(HookSystemUIDialog)

        //指纹相关
        loadHooker(HookSystemUIFingerPrint)

        //杂项
        loadHooker(HookSystemUiMiscellaneous)

        //自启
        loadHooker(HookSystemUIAutoStart)

    }
}