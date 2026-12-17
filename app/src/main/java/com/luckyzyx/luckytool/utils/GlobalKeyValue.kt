package com.luckyzyx.luckytool.utils

/** 全局共享的常用应用包名与功能设置键，供快捷开关、自动启动与 MEMC 配置等模块统一引用。 */
object GlobalKeyValue {

    /** QQ 包名 */
    const val qqPackName = "com.tencent.mobileqq"
    /** 微信包名 */
    const val wxPackName = "com.tencent.mm"
    /** TIM 包名 */
    const val timPackName = "com.tencent.tim"
    /** 企业微信包名 */
    const val qywxPackName = "com.tencent.wework"
    /** 飞书（Lark）包名 */
    const val fsPackName = "com.ss.android.lark"
    /** 抖音包名 */
    const val dyPackName = "com.ss.android.ugc.aweme"
    /** Telegram 包名 */
    const val tgPackName = "org.telegram.messenger"

    /** 自动启动时是否一并恢复 FPS 设置的布尔键 */
    const val keyFpsAutoStart = "fps_autostart"
    /** 自动启动要恢复的 FPS 档位整数值键 */
    const val keyFpsCur = "fps_current"

    /** 快捷开关（如 FPS、触摸采样率等）是否随开机自动启动的布尔键 */
    const val keyTileAutoStart = "tile_auto_start"

    /** 全局 DC 调光开关状态的布尔键 */
    const val keyGlobalDCMode = "global_dc_mode"

    /** 触摸采样率开关状态的布尔键 */
    const val keyTouchSamplingRate = "touch_sampling_rate"
    /** 触摸采样率档位字符串键（例如 "240"） */
    const val keyTouchSamplingRateLevel = "touch_sampling_rate_level"

    /** 高亮模式开关状态的布尔键 */
    const val keyHighBrightness = "high_brightness_mode"

    /** MEMC 配置中启用范围的应用包名列表键 */
    const val memcConfigPackageList = "memc_config_package_list"
    /** MEMC 配置中启用范围的 Activity 列表键 */
    const val memcConfigActivityList = "memc_config_activity_list"
}