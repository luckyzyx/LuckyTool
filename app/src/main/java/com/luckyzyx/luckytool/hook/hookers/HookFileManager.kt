package com.luckyzyx.luckytool.hook.hookers

import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.luckyzyx.luckytool.hook.scopes.filemanager.RemoveWordLimitForCompressFiles
import com.luckyzyx.luckytool.hook.scopes.filemanager.RemoveWordLimitForLabelNameFiles
import com.luckyzyx.luckytool.hook.scopes.filemanager.RemoveWordLimitForSavingFiles
import com.luckyzyx.luckytool.utils.DexkitUtils
import com.luckyzyx.luckytool.utils.ModulePrefs
import com.luckyzyx.luckytool.utils.getOSVersionCode

/**
 * 文件管理进程的装载入口。
 * 文件保存、压缩与重命名的字数限制需要按宿主版本定位混淆逻辑，统一在一个 DexKit 桥回调内
 * 按开关与 oplus OS 版本加载对应 hooker。
 */
object HookFileManager : YukiBaseHooker() {
    /** 读取版本与各开关，在 DexKit 桥内按版本门槛加载字数限制移除 hooker */
    override fun onHook() {
        val osCode = getOSVersionCode

        //桥只在本次 create 回调内有效，三个字数限制 hooker 都在回调里完成定位
        DexkitUtils.create(appInfo.sourceDir) { dexKitBridge ->

            //移除文件保存字数限制
            if (preferences(ModulePrefs).getBoolean("remove_word_limit_for_saving_files", false)) {
                if (osCode >= 33) loadHooker(RemoveWordLimitForSavingFiles(dexKitBridge))
            }
            //移除压缩文件字数限制
            if (preferences(ModulePrefs).getBoolean("remove_word_limit_for_compress_files", false)) {
                if (osCode >= 37) loadHooker(RemoveWordLimitForCompressFiles(dexKitBridge))
            }
            //移除重命名文件字数限制
            if (preferences(ModulePrefs).getBoolean("remove_word_limit_for_label_name_files", false)) {
                if (osCode >= 37) loadHooker(RemoveWordLimitForLabelNameFiles(dexKitBridge))
            }
        }
    }
}