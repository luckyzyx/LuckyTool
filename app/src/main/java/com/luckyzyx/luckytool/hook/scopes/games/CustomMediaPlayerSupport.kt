package com.luckyzyx.luckytool.hook.scopes.games

import android.util.ArraySet
import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.kavaref.extension.VariousClass
import com.highcapable.yukihookapi.extension.kavaref.hook
import com.highcapable.yukihookapi.extension.kavaref.toClass
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.highcapable.yukihookapi.hook.log.YLog
import com.luckyzyx.luckytool.utils.DexkitUtils.checkDataList
import com.luckyzyx.luckytool.utils.ModulePrefs
import org.luckypray.dexkit.DexKitBridge

/**
 * 自定义媒体播放器支持列表注入，运行在游戏助手（com.coloros.gamespaceui 等）进程。
 * 拦截 MediaSessionHelper 返回支持列表的无参方法，在宿主结果后追加用户配置的应用包名；
 * 宿主类名在高版本被混淆，优先用 DexKit 字符串特征定位，未命中时回落历史类名。
 * @param dexKitBridge 宿主 APK 的 DexKit 桥，仅在 [onHook] 内有效
 */
class CustomMediaPlayerSupport(val dexKitBridge: DexKitBridge) : YukiBaseHooker() {

    /** 读取自定义支持列表；非空时定位 MediaSessionHelper 并拦截其支持列表读取方法追加配置项。 */
    override fun onHook() {
        val set = preferences(ModulePrefs).getStringSet("custom_media_player_support_list", ArraySet())
        if (set.isEmpty()) return

        //Source MediaSessionHelper
        //V10.43+ 本体类名已被混淆（com.oplus.games.musicplayer.main.c），靠类名硬编码下次更新就会失效
        //这里改用类里必然存在的两个字符串定位：配置键 media_controller_config + 日志里的 isOpenedNotification
        //两个锚点串各自至少要命中一个类，空了说明宿主换了特征，先留错误再回落硬编码类名
        val configClassList = dexKitBridge.findClass {
            matcher { usingStrings("media_controller_config") }
        }.checkDataList("CustomMediaPlayerSupport media_controller_config", onlyOne = false)
            .map { it.name }
        val tagClassList = dexKitBridge.findClass {
            matcher { usingStrings("isOpenedNotification") }
        }.checkDataList("CustomMediaPlayerSupport isOpenedNotification", onlyOne = false)
            .map { it.name }
        val mediaSessionHelperList = configClassList.filter { tagClassList.contains(it) }
        val helperName = mediaSessionHelperList.singleOrNull()
        val clazz = if (helperName != null) {
            helperName.toClass()
        } else {
            YLog.error("CustomMediaPlayerSupport -> $mediaSessionHelperList")
            //DexKit 没命中时回落到历史类名
            VariousClass(
                "business.module.media.MediaSessionHelper", //V8 V9
                "com.oplus.games.musicplayer.main.MediaSessionHelper", //V10
                "com.oplus.games.musicplayer.main.c" //V10.43+
            ).toClass()
        }
        clazz.resolve().apply {
            firstMethod {
                emptyParameters()
                returnType = List::class
            }.hook {
                after {
                    val list = result<List<String>>() ?: return@after
                    result = list.toMutableList().apply {
                        addAll(set)
                    }
                }
            }
        }
    }
}