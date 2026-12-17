@file:Suppress("unused", "NewApi")

package com.luckyzyx.luckytool.utils

import android.content.ComponentName
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.InstallSourceInfo
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.content.pm.PackageManager.ResolveInfoFlags
import android.content.pm.ResolveInfo
import android.graphics.drawable.Drawable
import com.luckyzyx.luckytool.data.AppInfo
import java.io.File

/**
 * PackageManager 的薄封装：抹平 Android 13 前后的参数类型差异，并吞掉包不存在类异常。
 * 主要用于应用列表、应用详情与备份恢复等 UI 侧查询。
 * @property packageManager 被包装的系统包管理服务，所有查询都经它转发
 */
class PackageUtils(private val packageManager: PackageManager) {

    /** 提供 PackageInfo 到 AppInfo 的转换扩展，转换失败时返回 null 而不抛出。 */
    companion object {
        /**
         * 把 PackageInfo 转成界面使用的 AppInfo 快照。
         * 读取 label、图标、体积等任一步失败时记录日志并返回 null，避免单个坏包拖垮整份列表。
         */
        fun PackageInfo.toAppInfo(pm: PackageManager): AppInfo? {
            return try {
                val appInfo = applicationInfo ?: return null
                val name = appInfo.loadLabel(pm)
                val icon = appInfo.loadIcon(pm)
                val size = FileUtils.getFileSize(File(appInfo.sourceDir))
                val versionName = versionName ?: ""
                val versionCode = longVersionCode
                val installTime = firstInstallTime
                val lastInstallTime = lastUpdateTime
                val target = appInfo.targetSdkVersion
                // FLAG_SYSTEM 置位即为系统应用
                val isSystem = appInfo.flags and ApplicationInfo.FLAG_SYSTEM == 1
                val isOverlay = appInfo.isResourceOverlay
                // 包未处于 DISABLED 状态即视为可用
                val isEnable = PackageUtils(pm).getApplicationEnabledSetting(packageName)
                AppInfo(
                    name.toString(), packageName, icon, size, versionName, versionCode,
                    installTime, lastInstallTime, target, isSystem, isOverlay, isEnable
                )
            } catch (e: Exception) {
                LogUtils.e("toAppInfo", packageName, toString())
                null
            }
        }
    }

    /**
     * 解析 APK 归档文件的包信息，适用于安装包详情；解析失败返回 null。
     * @see [PackageManager.getPackageArchiveInfo]
     */
    fun getPackageArchiveInfo(archiveFilePath: String, flag: Int): PackageInfo? {
        return try {
            if (SDK < A13) packageManager.getPackageArchiveInfo(archiveFilePath, flag)
            else packageManager.getPackageArchiveInfo(
                archiveFilePath, PackageManager.PackageInfoFlags.of(flag.toLong())
            )
        } catch (e: PackageManager.NameNotFoundException) {
            null
        }
    }

    /**
     * 查询已安装应用的包信息；包不存在时返回 null。
     * @see [PackageManager.getPackageInfo]
     */
    fun getPackageInfo(packName: String, flag: Int): PackageInfo? {
        return try {
            if (SDK < A13) packageManager.getPackageInfo(packName, flag)
            else packageManager.getPackageInfo(
                packName, PackageManager.PackageInfoFlags.of(flag.toLong())
            )
        } catch (e: PackageManager.NameNotFoundException) {
            null
        }
    }

    /**
     * 按 uid 取共享该 uid 的包名；查不到时返回 null。
     * @see [PackageManager.getNameForUid]
     */
    fun getNameForUid(uid: Int): String? {
        return packageManager.getNameForUid(uid)
    }

    /**
     * 查询应用的安装来源信息；包不存在时返回 null。
     * @see [PackageManager.getInstallSourceInfo]
     */
    fun getInstallSourceInfo(packName: String): InstallSourceInfo? {
        return try {
            packageManager.getInstallSourceInfo(packName)
        } catch (e: PackageManager.NameNotFoundException) {
            null
        }
    }

    /**
     * 查询应用 uid；包不存在时返回 null。
     * @see [PackageManager.getPackageUid]
     */
    fun getPackageUid(packName: String, flag: Int): Int? {
        return try {
            if (SDK < A13) packageManager.getPackageUid(packName, flag)
            else packageManager.getPackageUid(
                packName, PackageManager.PackageInfoFlags.of(flag.toLong())
            )
        } catch (e: PackageManager.NameNotFoundException) {
            null
        }
    }

    /**
     * 查询应用 ApplicationInfo；包不存在时返回 null。
     * @see [PackageManager.getApplicationInfo]
     */
    fun getApplicationInfo(packName: String, flag: Int): ApplicationInfo? {
        return try {
            if (SDK < A13) packageManager.getApplicationInfo(packName, flag)
            else packageManager.getApplicationInfo(
                packName, PackageManager.ApplicationInfoFlags.of(flag.toLong())
            )
        } catch (e: PackageManager.NameNotFoundException) {
            null
        }
    }

    /**
     * 读取应用显示名；读取失败时返回空字符串。
     * @see [PackageManager.getApplicationLabel]
     */
    fun getApplicationLabel(applicationInfo: ApplicationInfo): CharSequence {
        return try {
            if (SDK < A13) packageManager.getApplicationLabel(applicationInfo)
            else packageManager.getApplicationLabel(applicationInfo)
        } catch (e: PackageManager.NameNotFoundException) {
            ""
        }
    }

    /**
     * 读取应用图标；读取失败时返回 null。
     * @see [PackageManager.getApplicationIcon]
     */
    fun getApplicationIcon(applicationInfo: ApplicationInfo): Drawable? {
        return try {
            if (SDK < A13) packageManager.getApplicationIcon(applicationInfo)
            else packageManager.getApplicationIcon(applicationInfo)
        } catch (e: PackageManager.NameNotFoundException) {
            null
        }
    }

    /**
     * 按包名读取应用图标；包不存在或读取失败时返回 null。
     * @see [PackageManager.getApplicationIcon]
     */
    fun getApplicationIcon(packName: String): Drawable? {
        return try {
            if (SDK < A13) packageManager.getApplicationIcon(packName)
            else packageManager.getApplicationIcon(packName)
        } catch (e: PackageManager.NameNotFoundException) {
            null
        }
    }

    /**
     * 获取全部已安装应用的包信息；不吞异常，系统层失败时向上抛。
     * @see [PackageManager.getInstalledPackages]
     */
    fun getInstalledPackages(flag: Int): MutableList<PackageInfo> {
        if (SDK < A13) return packageManager.getInstalledPackages(flag)
        return packageManager.getInstalledPackages(PackageManager.PackageInfoFlags.of(flag.toLong()))
    }

    /**
     * 获取全部已安装应用的 ApplicationInfo；不吞异常。
     * @see [PackageManager.getInstalledApplications]
     */
    fun getInstalledApplications(flag: Int): MutableList<ApplicationInfo> {
        return if (SDK < A13) packageManager.getInstalledApplications(flag)
        else packageManager.getInstalledApplications(PackageManager.ApplicationInfoFlags.of(flag.toLong()))
    }

    /**
     * 解析 Intent 匹配的 Activity；没有匹配项时返回 null。
     * @see [PackageManager.resolveActivity]
     */
    fun resolveActivity(intent: Intent, flag: Int): ResolveInfo? {
        return if (SDK < A13) packageManager.resolveActivity(intent, flag)
        else packageManager.resolveActivity(intent, ResolveInfoFlags.of(flag.toLong()))
    }

    /**
     * 判断应用是否可用：只要系统状态不是 DISABLED 就返回 true。
     * @see [PackageManager.getApplicationEnabledSetting]
     */
    fun getApplicationEnabledSetting(packName: String): Boolean {
        return packageManager.getApplicationEnabledSetting(packName) != PackageManager.COMPONENT_ENABLED_STATE_DISABLED
    }

    /**
     * 读取组件的启用状态，返回 COMPONENT_ENABLED_STATE_* 之一。
     * @see [PackageManager.getComponentEnabledSetting]
     */
    fun getComponentEnabledSetting(componentName: ComponentName): Int {
        return packageManager.getComponentEnabledSetting(componentName)
    }

    /**
     * 设置组件启用状态；[flags] 传 0 或 DONT_KILL_APP 等系统标志。
     * @see [PackageManager.setComponentEnabledSetting]
     */
    fun setComponentEnabledSetting(componentName: ComponentName, newState: Int, flags: Int) {
        packageManager.setComponentEnabledSetting(componentName, newState, flags)
    }

    /**
     * 获取启动应用的 Intent；应用没有启动入口时返回 null。
     * @see [PackageManager.getLaunchIntentForPackage]
     */
    fun getLaunchIntentForPackage(packName: String): Intent? {
        return packageManager.getLaunchIntentForPackage(packName)
    }

    /**
     * 查询能处理该 Intent 的 Activity 列表。
     * @see [PackageManager.queryIntentActivities]
     */
    fun queryIntentActivities(intent: Intent, int: Int): MutableList<ResolveInfo> {
        return if (SDK < A13) packageManager.queryIntentActivities(intent, int)
        else packageManager.queryIntentActivities(intent, ResolveInfoFlags.of(int.toLong()))
    }

    /**
     * 从应用的 nativeLibraryDir 目录名推断支持的 ABI。
     * 命中 arm64/arm/x86_64/x86/mips64/mips 时产出对应 ABI，目录名都未命中返回空数组；
     * 包信息不存在或查询异常时返回 null。
     */
    fun getSupportedAbis(packageName: String): Array<String>? {
        return try {
            val packageInfo = getPackageInfo(packageName, 0)
                ?: return null
            packageInfo.applicationInfo?.nativeLibraryDir?.let { dir ->
                // 解析目录路径获取 ABI
                val abis = mutableListOf<String>()
                when {
                    dir.contains("arm64") -> abis.add("arm64-v8a")
                    dir.contains("arm") -> abis.add("armeabi-v7a")
                    dir.contains("x86_64") -> abis.add("x86_64")
                    dir.contains("x86") -> abis.add("x86")
                    dir.contains("mips64") -> abis.add("mips64")
                    dir.contains("mips") -> abis.add("mips")
                }
                abis.toTypedArray()
            }
        } catch (e: PackageManager.NameNotFoundException) {
            e.printStackTrace()
            null
        }
    }

    /** 查询单个已安装应用并转换为 AppInfo；包不存在或转换失败时返回 null。 */
    fun getInstalledAppInfo(packName: String, flag: Int): AppInfo? {
        return getPackageInfo(packName, flag)?.toAppInfo(packageManager)
    }

    /** 批量查询已安装应用并转换为 AppInfo，跳过转换失败的条目。 */
    fun getInstalledAppInfos(flag: Int): ArrayList<AppInfo> {
        val appInfoList = ArrayList<AppInfo>()
        getInstalledPackages(flag).forEachIndexed { _, info ->
            val appInfo = info.toAppInfo(packageManager)
            if (appInfo != null) appInfoList.add(appInfo)
        }
        return appInfoList
    }
}