package com.luckyzyx.luckytool.hook.hookers

import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.luckyzyx.luckytool.hook.scopes.nfc.ScanNfcTagAutoClick

/**
 * NFC（com.android.nfc）进程的 Hook 装载入口。
 *
 * 装载扫描 NFC 标签后自动跳转对应 App 的 hooker。
 */
object HookNfc : YukiBaseHooker() {

    /** 装载 NFC 标签扫描自动跳转 hooker。 */
    override fun onHook() {
        //扫描NFC标签自动跳转App
        loadHooker(ScanNfcTagAutoClick)
    }
}