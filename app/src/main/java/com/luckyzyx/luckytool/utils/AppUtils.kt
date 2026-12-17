package com.luckyzyx.luckytool.utils

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.content.pm.PackageManager.COMPONENT_ENABLED_STATE_DEFAULT
import android.content.pm.PackageManager.COMPONENT_ENABLED_STATE_DISABLED
import android.content.pm.PackageManager.COMPONENT_ENABLED_STATE_DISABLED_UNTIL_USED
import android.content.pm.PackageManager.COMPONENT_ENABLED_STATE_DISABLED_USER
import android.content.pm.PackageManager.COMPONENT_ENABLED_STATE_ENABLED
import android.content.pm.PackageManager.DONT_KILL_APP
import android.graphics.drawable.Drawable
import android.net.Uri
import android.provider.Settings
import android.util.ArraySet
import androidx.core.net.toUri
import com.luckyzyx.luckytool.BuildConfig
import com.luckyzyx.luckytool.data.AppVerInfo
import kotlinx.serialization.json.Json

/**
 * 应用信息查询与系统页面跳转工具。
 *
 * 以 PackageUtils 为底层读取指定包的名称、版本、图标与组件状态；需要缓存版本信息时会序列化到模块
 * 的 SharedPreferences（ModulePrefs），供 hook 侧读取。也负责拉起应用详情、应用商店、分身与耗电控制页面。
 */
@Suppress("MemberVisibilityCanBePrivate")
class AppUtils(val context: Context) {

    /** 当前上下文对应的包管理器封装，所有安装信息/组件状态查询都走它。 */
    val packageUtils = PackageUtils(context.packageManager)

    /**
     * 读取应用 AndroidManifest 中的 versionCommit 元数据。
     *
     * @param packName 目标应用包名
     * @return 提交号字符串；应用不存在或未声明该元数据时返回空串（不抛异常）
     */
    fun getAppCommit(packName: String): String {
        val appInfo = packageUtils.getApplicationInfo(packName, PackageManager.GET_META_DATA)
            ?: return ""
        @Suppress("DEPRECATION")
        return appInfo.metaData?.get("versionCommit")?.toString() ?: ""
    }

    /**
     * 从已取出的 ApplicationInfo 中读取指定 meta-data 键。
     *
     * 调用方需要先用 GET_META_DATA 标志解析 ApplicationInfo，否则 metaData 可能为空。
     * @return 元数据的字符串值；缺失时返回空串
     */
    fun getAppMeta(appInfo: ApplicationInfo, key: String): String {
        @Suppress("DEPRECATION")
        return appInfo.metaData?.get(key)?.toString() ?: ""
    }

    /**
     * 按包名读取指定 meta-data 键。
     *
     * @param packName 目标应用包名
     * @param key meta-data 键名
     * @param default 应用不存在或键缺失时的返回值
     */
    fun getAppMeta(packName: String, key: String, default: String = ""): String {
        val appInfo = packageUtils.getApplicationInfo(packName, PackageManager.GET_META_DATA)
        @Suppress("DEPRECATION")
        return appInfo?.metaData?.get(key)?.toString() ?: default
    }

    /**
     * 获取应用名称、包名、版本名、版本号与提交号，并可按需写入模块 SP。
     *
     * 提交号优先取 versionCommit，部分应用（如相机）该值为空时回退到 versionDate。
     * 保存时以包名为键写入 [ModulePrefs] 的字符串集合，内容为 [AppVerInfo] 的 JSON。
     * @param packName 目标应用包名
     * @param save 为 true 时把结果同步到模块 SP（值未变化时跳过写入）
     * @return 解析结果；应用不存在或信息读取抛异常时返回 null
     */
    fun getAppVerInfo(packName: String, save: Boolean = true): AppVerInfo? {
        return safeOfNull {
            val packageInfo = packageUtils.getPackageInfo(packName, PackageManager.GET_META_DATA)
                ?: return null
            val appInfo = packageInfo.applicationInfo ?: return null
            val appName = packageUtils.getApplicationLabel(appInfo).toString()
            val versionName = packageInfo.versionName ?: ""
            val versionCode = packageInfo.longVersionCode
            //修复versionCommit获取null
            val versionCommit = getAppMeta(appInfo, "versionCommit")
            val versionDate = getAppMeta(appInfo, "versionDate")
            //Fix the camera's commit is empty
            val commit = versionCommit.ifBlank { versionDate }
            val appVerInfo = AppVerInfo(appName, packName, versionName, versionCode, commit)
            if (save) {
                val encoded = safeOfNull { Json.encodeToString(appVerInfo) } ?: ""
                // 值没变就不写：SharedPreferences 的变化回调不做值比较（remote prefs 更是每写必通知），
                // 而功能页的构建 lambda 每次重组都会重跑 —— 重复写入同一个值会让 PrefState.revision
                // 自增并触发下一次重组，形成「写 → 重组 → 再写」的死循环（页面点进去就卡死）。
                if (context.getStringSet(ModulePrefs, packName) != setOf(encoded)) {
                    context.putStringSet(ModulePrefs, packName, setOf(encoded))
                }
            }
            appVerInfo
        }
    }

    /**
     * 批量获取应用版本信息，并可按需逐个写入模块 SP。
     *
     * 无法解析的包直接跳过，不影响其余包的结果；与 [getAppVerInfo] 不同，这里保存时不比较旧值，
     * 调用方应避免在组合过程中反复以 save = true 调用。
     * @param packs 需要读取的包名列表
     * @param save 为 true 时把每个结果写入 [ModulePrefs]
     * @return 成功解析的 [AppVerInfo] 列表
     */
    fun getAllAppVerInfo(packs: Array<String>, save: Boolean = true): ArrayList<AppVerInfo> {
        return ArrayList<AppVerInfo>().apply {
            packs.forEachIndexed { _, packName ->
                safeOfNull {
                    val packageInfo =
                        packageUtils.getPackageInfo(packName, PackageManager.GET_META_DATA)
                            ?: return@forEachIndexed
                    val appInfo = packageInfo.applicationInfo ?: return@forEachIndexed
                    val appName = packageUtils.getApplicationLabel(appInfo).toString()
                    val versionName = packageInfo.versionName ?: ""
                    val versionCode = packageInfo.longVersionCode
                    //修复versionCommit获取null
                    val versionCommit = getAppMeta(appInfo, "versionCommit")
                    val versionDate = getAppMeta(appInfo, "versionDate")
                    //Fix the camera's commit is empty
                    val commit = versionCommit.ifBlank { versionDate }
                    val appVerInfo = AppVerInfo(appName, packName, versionName, versionCode, commit)
                    if (save) {
                        context.putStringSet(
                            ModulePrefs, packName, listOf(
                                safeOfNull { Json.encodeToString(appVerInfo) } ?: ""
                            ).toSet())
                    }
                    appVerInfo
                }?.let { add(it) }
            }
        }
    }

    /** 读取指定应用图标；应用不存在或读取失败时返回 null。 */
    fun getAppIcon(packName: String): Drawable? {
        return packageUtils.getApplicationIcon(packName)
    }

    /** 读取指定应用的 versionName；包信息不可用时返回 null。 */
    fun getAppVersionName(packName: String): String? {
        return packageUtils.getPackageInfo(packName, 0)?.versionName
    }

    /** 读取指定应用的 longVersionCode；包信息不可用时返回 null。 */
    fun getAppVersionCode(packName: String): Long? {
        return packageUtils.getPackageInfo(packName, 0)?.longVersionCode
    }

    /**
     * 读取应用显示名，取不到时退回包名，保证返回可展示的非空文本。
     *
     * @param packName 目标应用包名
     */
    fun getAppLabel(packName: String): CharSequence {
        return getAppLabelOrNull(packName).ifBlank { packName }
    }

    /** 读取应用显示名，取不到时返回空串；需要兜底展示时用 [getAppLabel]。 */
    fun getAppLabelOrNull(packName: String): CharSequence {
        return packageUtils.getApplicationInfo(packName, 0)?.let {
            packageUtils.getApplicationLabel(it)
        } ?: ""
    }

    /**
     * 启用或禁用指定组件（不影响已运行进程）。
     *
     * 使用 DONT_KILL_APP 标志，宿主进程不会被系统立即杀掉；状态变更需重新查询组件状态才能确认。
     * @param value true 表示禁用，false 表示启用
     */
    fun setComponentDisabled(component: ComponentName, value: Boolean) {
        packageUtils.setComponentEnabledSetting(
            component,
            if (value) COMPONENT_ENABLED_STATE_DISABLED else COMPONENT_ENABLED_STATE_ENABLED,
            DONT_KILL_APP
        )
    }

    /**
     * 读取组件当前启用状态。
     *
     * 仅映射 PackageManager 的五个已知状态常量，遇到未知值返回 null。
     */
    fun getComponentEnabled(component: ComponentName): Int? {
        return when (packageUtils.getComponentEnabledSetting(component)) {
            COMPONENT_ENABLED_STATE_DEFAULT -> COMPONENT_ENABLED_STATE_DEFAULT
            COMPONENT_ENABLED_STATE_ENABLED -> COMPONENT_ENABLED_STATE_ENABLED
            COMPONENT_ENABLED_STATE_DISABLED -> COMPONENT_ENABLED_STATE_DISABLED
            COMPONENT_ENABLED_STATE_DISABLED_USER -> COMPONENT_ENABLED_STATE_DISABLED_USER
            COMPONENT_ENABLED_STATE_DISABLED_UNTIL_USED -> COMPONENT_ENABLED_STATE_DISABLED_UNTIL_USED
            else -> null
        }
    }

    /**
     * 打开系统「应用详情」设置页。
     *
     * userId 不为空时带上 userId extra，供多用户场景定位到对应实例；启动会新开任务栈。
     */
    fun openAppDetailIntent(packName: String, userId: Int?) {
        val intent = Intent(
            Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packName, null)
        )
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        intent.addFlags(Intent.FLAG_ACTIVITY_MULTIPLE_TASK)
        userId?.let { intent.putExtra("userId", it) }
        context.startActivity(intent)
    }

    /** 用 market:// 协议打开应用商店中对应包的详情页。 */
    fun openMarketIntent(packName: String) {
        val intent = Intent(Intent.ACTION_VIEW, "market://details?id=$packName".toUri())
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        intent.addFlags(Intent.FLAG_ACTIVITY_MULTIPLE_TASK)
        context.startActivity(intent)
    }

    /**
     * 打开 Oplus 应用分身设置页，并带上显示名与包名作为页面参数。
     *
     * 依赖 com.oplus.multiapp 的 ActivitySettingsActivity；非 ColorOS 环境可能不存在该页面。
     */
    fun openMultiAppIntent(label: CharSequence, packName: String) {
        val intent = Intent().apply {
            setClassName(
                "com.oplus.multiapp",
                "com.oplus.multiapp.ui.settings.ActivitySettingsActivity"
            )
            setPackage("com.oplus.multiapp")
            putExtra("title", label)
            putExtra("pkgName", packName)
        }
        context.startActivity(intent)
    }

    /**
     * 打开 Oplus 耗电管理页面并定位到 LuckyTool 自身的耗电条目。
     *
     * 页面属于 com.oplus.battery 的 PowerControlActivity，依赖宿主系统的页面存在。
     */
    fun openPowerControlIntent(label: CharSequence, packName: String) {
        val intent = Intent().apply {
            setClassName(
                "com.oplus.battery",
                "com.oplus.powermanager.fuelgaue.PowerControlActivity"
            )
            putExtra("title", "Title")
            putExtra(
                "pkgName",
                BuildConfig.APPLICATION_ID
            )
            putExtra("callingSource", -1)
            putExtra("drainType", "APP")
            setFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        }
        context.startActivity(intent)
    }
}