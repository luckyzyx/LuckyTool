package com.luckyzyx.luckytool.utils

import android.annotation.SuppressLint

/**
 * 项目内共用的 shell 命令、系统属性名与固定密钥常量。
 *
 * 这些字符串会被拼进 root shell 命令或用于系统属性读取，修改时要注意与命令调用方的拼接方式保持一致
 * （例如部分常量以空格结尾或自带结尾数字）。
 */
@Suppress("MayBeConstant")
object CommandUtils {

    /** 普通 AES 加密使用的默认 16 字节密钥，[AESCrypt] 未显式传 key 时取它。 */
    val aesCryptKey = "luckyzyxluckyzyx"
    /** OTA 数据解密使用的 16 字节密钥，配合压缩开关解密 OTA 包数据。 */
    val otaCryptKey = "otatoolsotatools"
    /** Sunshine ToolBox 应用的包名，用于检测或跳转该工具。 */
    val sunshineTool = "com.Sunshine.ToolBox"

    /** `id` 命令，用于读取当前 shell 的身份信息。 */
    val id = "id"
    /** `id` 输出中的用户标识前缀，同时是解析输出时匹配的字段名。 */
    val uid = "uid"
    /** `id` 输出中的用户组标识前缀，同时是解析输出时匹配的字段名。 */
    val gid = "gid"
    /** `id` 输出中的附加组字段前缀，同时是解析输出时匹配的字段名。 */
    val groups = "groups"
    /** 判定当前 shell 为 root 时匹配的 uid 片段。 */
    val rootUid = "uid=0(root)"
    /** 判定当前 shell 为 root 时匹配的 gid 片段。 */
    val rootGid = "gid=0(root)"
    /** 判定当前 shell 为 root 时匹配的附加组片段。 */
    val rootGroup = "groups=0(root)"

    /** LSPosed 模块描述文件路径，用于读取框架名称与版本。 */
    val lspProp = "/data/adb/modules/zygisk_lsposed/module.prop"

    /** Oplus OTA 应用的数据库路径，提取 OTA 信息前会先复制出来。 */
    @SuppressLint("SdCardPath")
    val otaDatabasePath = "/data/user/0/com.oplus.ota/databases/ota.db"

    /** 查询 SurfaceFlinger 当前是否显示刷新率指示的 service call 命令。 */
    val getRefreshRateStatus = "service call SurfaceFlinger 1034 i32 2"
    /** 设置刷新率指示开关的 service call 命令前缀，后面需拼接 0/1。 */
    val showRefreshRate = "service call SurfaceFlinger 1034 i32 "
    /** 设置屏幕刷新率的 service call 命令前缀，后面需拼接目标模式/速率。 */
    val setRefreshRate = "service call SurfaceFlinger 1035 i32 "

    /** 查询 MEMC 支持情况的 irisConfig 帮助命令（参数 2 对应 MEMC）。 */
    val memcConfigHelp = "/odm/bin/irisConfig -help 2 (MEMC)"
    /** 查询 SDR2HDR 支持情况的 irisConfig 帮助命令（参数 3 对应 SDR2HDR）。 */
    val memcHdrConfigHelp = "/odm/bin/irisConfig -help 3 (SDR2HDR)"

    /** 写入触摸面板游戏开关节点的命令前缀，后面需拼接 0/1。 */
    val touchPanel = "echo > /proc/touchpanel/game_switch_enable "
    /** 调用 touchHidlTest 切换触摸上报模式的命令前缀，后面需拼接开关值。 */
    val touchHidl = "touchHidlTest -c wo 0 26 "
    /** 打开高亮度模式（HBM）节点的写入命令。 */
    val highBrightness = "echo > /sys/kernel/oplus_display/hbm 1"
    /** 打开旧 OPPO 平台全局 DC 调光节点的写入命令。 */
    val globalDCModeOppo = "echo > /sys/kernel/oppo_display/dimlayer_hbm 1"
    /** 打开 Oplus 平台全局 DC 调光节点的写入命令。 */
    val globalDCModeOplus = "echo > /sys/kernel/oplus_display/dimlayer_hbm 1"

    /** 列出 /data/user 下所有用户目录名的命令。 */
    val getUsers = "ls /data/user/ -m"
    /** 从 dumpsys display 中筛出显示模式（DisplayMode）条目的命令，用于解析刷新率列表。 */
    val getFpsMode2 = "dumpsys display | grep -A 24 'mSfDisplayModes=' | grep 'DisplayMode{id='"

    /** OTA 校验模式属性名（ro.boot.veritymode）。 */
    val otaVerityMode = "ro.boot.veritymode"
    /** OTA vbmeta 设备状态属性名（ro.boot.vbmeta.device_state）。 */
    val otaVbmetaState = "ro.boot.vbmeta.device_state"
    /** OTA 设备锁定状态属性名（ro.boot.flash.locked）。 */
    val otaLockedState = "ro.boot.flash.locked"
    /** Oplus OTA 校验结果属性名（persist.vendor.oplus.verify_result）。 */
    val otaVerifyResult = "persist.vendor.oplus.verify_result"

    /** 强制结束 systemui 进程的命令。 */
    val killSysui = "kill -9 `pgrep systemui`"
    /** 按进程名强制结束的命令前缀，后面需拼接目标进程名。 */
    val pkill9 = "pkill -9"
    /** 结束 zygote 进程以触发框架重启的命令。 */
    val killzygote = "killall zygote"
    /** 重启设备的命令。 */
    val reboot = "reboot"
    /** logcat 命令。 */
    val logcat = "logcat"
    /** 强制停止应用（am force-stop）的命令前缀，后面需拼接包名。 */
    val afs = "am force-stop"
    /** 按名称结束进程的命令前缀，后面需拼接进程名。 */
    val killall = "killall"
    /** 文本过滤（grep）命令前缀。 */
    val grep = "grep"
    /** 读取系统属性的 getprop 命令。 */
    val getprop = "getprop"
    /** 通过 Magisk resetprop 改写系统属性的命令前缀。 */
    val resetprop = "resetprop"
    /** 修改文件属性的 chattr 命令前缀。 */
    val chattr = "chattr"
    /** 递归强制删除的命令前缀，拼接路径使用。 */
    val rmrf = "rm -rf"
    /** 包管理命令 pm。 */
    val pm = "pm"
    /** 复制文件命令 cp。 */
    val cp = "cp"
    /** 卸载应用的命令前缀，后面需拼接包名。 */
    val pmuninstall = "pm uninstall"
    /** 列出已安装包的命令前缀，后面可追加 -f 等选项。 */
    val pmlist = "pm list packages"
    /** 在 /data/app 下按名称查找安装目录的命令前缀。 */
    val findapp = "find /data/app/"
}