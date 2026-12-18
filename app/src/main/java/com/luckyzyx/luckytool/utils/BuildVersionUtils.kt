package com.luckyzyx.luckytool.utils

import android.os.Build
import com.luckyzyx.luckytool.BuildConfig
import com.luckyzyx.luckytool.hook.utils.OplusBuildUtlils
import com.oplus.os.OplusBuild

/**
 * SDK_INT
 * @see [Build.VERSION.SDK_INT]
 */
val SDK get() = Build.VERSION.SDK_INT

/**
 * Android 11 30 R
 * @see [Build.VERSION_CODES.R]
 * */
val A11 get() = Build.VERSION_CODES.R

/**
 * Android 12 31 S
 * @see [Build.VERSION_CODES.S]
 * */
val A12 get() = Build.VERSION_CODES.S

/**
 * Android 13 33 TIRAMISU
 * @see [Build.VERSION_CODES.TIRAMISU]
 * */
val A13 get() = Build.VERSION_CODES.TIRAMISU

/**
 * Android 14 34 UPSIDE_DOWN_CAKE
 * @see [Build.VERSION_CODES.UPSIDE_DOWN_CAKE]
 * */
val A14 get() = Build.VERSION_CODES.UPSIDE_DOWN_CAKE

/**
 * Android 15 35 VANILLA_ICE_CREAM
 * @see [Build.VERSION_CODES.VANILLA_ICE_CREAM]
 * */
val A15 get() = Build.VERSION_CODES.VANILLA_ICE_CREAM

/**
 * Android 16 36 BAKLAVA
 * @see [Build.VERSION_CODES.BAKLAVA]
 * */
val A16 get() = Build.VERSION_CODES.BAKLAVA

/**
 * Android 17 37 CINNAMON_BUN
 * @see [Build.VERSION_CODES.CINNAMON_BUN]
 * */
val A17 get() = Build.VERSION_CODES.CINNAMON_BUN

/**
 * 获取当前构建类型
 *
 * 取 Gradle 构建变体的 buildType 并统一转大写，供界面与日志直接展示 DEBUG / RELEASE
 * @return [String]
 */
val getBuildType get() = BuildConfig.BUILD_TYPE.uppercase()

/**
 * 获取构建版本名（versionName），用于界面展示与版本判断。
 * @return [String] 形如 1.3.5 的版本名
 */
val getVersionName get() = BuildConfig.VERSION_NAME

/** 获取构建版本号（versionCode），即每次编译自增的计数值，用于定位具体构建。 */
val getVersionCode get() = BuildConfig.VERSION_CODE

/**
 * 获取当前系统的 Oplus OS 版本名。
 *
 * 由 [OplusBuild.getOplusOSVERSION] 码值经 [getOSVersionName] 映射得到，常见对应关系：
 * V12、V12.1、V12.2、V13.0、V13.1、V13.1.1、V13.2、V14.0、V14.0.1、V14.0.2、V14.1.0、
 * V15.0.0、V15.0.1、V15.0.2、V16.0。
 */
val getOSVersionName get() = getOSVersionName(OplusBuild.getOplusOSVERSION())

/**
 * 把 Oplus OS 版本码转换成版本名。
 *
 * 依次尝试 [OplusBuildUtlils.getOSVersions] 与静态数组 [OplusBuildUtlils.OSVERSIONS]（下标均为 osCode - 1），
 * 两条路都取不到（ROM 数组长度变化或反射失败）时返回字符串 "null"，不抛异常。
 * @param osCode Oplus OS 版本码（23 起对应 Android 12）
 * @return 版本名字符串，失败时为 "null"
 */
fun getOSVersionName(osCode: Int): String {
    val buildUtils = OplusBuildUtlils(null)
    return try {
        buildUtils.getOSVersions?.get(osCode - 1) ?: throw Throwable()
    } catch (_: Throwable) {
        // 新版本数组不再提供时退回旧静态数组，仍按 1 开始的版本码偏移取下标
        try {
            buildUtils.OSVERSIONS[osCode - 1]
        } catch (_: Throwable) {
            "null"
        }
    }
}

/**
 * 获取当前系统的 Oplus OS 版本号（码值）。
 *
 * 23 -> (c12)、24 -> (c12.1)、25 -> (c12.2)、26 -> (c13.0)、27 -> (c13.1)、28 -> (c13.1.1)、
 * 29 -> (c13.2)、30 -> (c14.0)、31 -> (c14.0.1)、32 -> (c14.0.2)、33 -> (c14.1.0)、
 * 34 -> (c15.0.0)、35 -> (c15.0.1)、36 -> (c15.0.2)、37 -> (c16.0.0)、38 -> (c16.1.0)、
 * 39 -> (c16.2.0)、40 -> (c17.0.0)。读取失败时回退为 0。
 */
val getOSVersionCode get() = safeOf(0) { OplusBuild.getOplusOSVERSION() }

/**
 * 获取指纹中的厂商字段（FINGERPRINT 第一段）。
 *
 * 指纹格式异常或字段缺失时回退到 [Build.MODEL]。
 */
val getFingerPrintBrand: String get() = safeOf(Build.MODEL) { Build.FINGERPRINT.split("/")[0] }


/**
 * 获取指纹中的机型字段（FINGERPRINT 第二段）。
 *
 * 指纹格式异常或字段缺失时回退到 [Build.BRAND]。
 */
val getFingerPrintModel get(): String = safeOf(Build.BRAND) { Build.FINGERPRINT.split("/")[1] }