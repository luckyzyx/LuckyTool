package com.luckyzyx.luckytool.hook.scopes.settings

import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageInfo
import android.view.Menu
import android.view.MenuItem
import android.view.View
import android.widget.TextView
import com.highcapable.kavaref.KavaRef.Companion.asResolver
import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.yukihookapi.extension.kavaref.hook
import com.highcapable.yukihookapi.extension.kavaref.intercept
import com.highcapable.yukihookapi.extension.kavaref.toClass
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.highcapable.yukihookapi.hook.log.YLog
import com.luckyzyx.luckytool.R
import com.luckyzyx.luckytool.utils.AppUtils
import com.luckyzyx.luckytool.utils.ModulePrefs
import com.luckyzyx.luckytool.utils.PackageUtils
import com.luckyzyx.luckytool.utils.formatDate
import com.luckyzyx.luckytool.utils.formatStringAuto
import com.luckyzyx.luckytool.utils.getOSVersionCode
import com.luckyzyx.luckytool.utils.isSystem
import com.luckyzyx.luckytool.utils.safeOf

/**
 * 应用详情页的增强信息与快捷菜单，运行在设置进程。
 * 由两个独立 hooker 组成：AppInfos 在应用信息文本中追加包名、SDK、版本与安装/更新时间等；
 * AppInfoDashboard 在详情页选项菜单中加入打开应用市场和快速进入应用分身的入口。
 */
object HookAppDetails : YukiBaseHooker() {

    /** 安装 hook：分别加载应用信息文本增强与详情页菜单增强 */
    override fun onHook() {
        loadHooker(HookAppInfos)

        loadHooker(HookAppInfoDashboard)
    }

    /** 应用信息页文本增强：在宿主设置完标签与图标后，按模块开关拼装并替换版本信息文本 */
    object HookAppInfos : YukiBaseHooker() {

        /** 读取各展示开关，拦截 AppInfoFeature.setAppLabelAndIcon 并在原实现后改写文本 */
        @SuppressLint("DiscouragedApi")
        override fun onHook() {
            // 以下开关在 onHook 时读取，构建展示文本时决定追加哪些信息
            val isPackName =
                preferences(ModulePrefs).getBoolean("show_package_name_in_app_details", false)
            val isSdk = preferences(ModulePrefs).getBoolean("show_sdk_in_app_details", false)
            val isFirstInstallTime =
                preferences(ModulePrefs).getBoolean("show_first_install_time_in_app_details", false)
            val isLastUpdateTime =
                preferences(ModulePrefs).getBoolean("show_last_update_time_in_app_details", false)
            val isInstallSource =
                preferences(ModulePrefs).getBoolean("show_install_source_in_app_details", false)
            val isEnableCopy =
                preferences(ModulePrefs).getBoolean("enable_long_press_to_copy_in_app_details", false)

            //Source AppInfoFeature
            "com.oplus.settings.feature.appmanager.AppInfoFeature".toClass().resolve().apply {
                firstMethod {
                    name = "setAppLabelAndIcon"
                    parameterCount = 1
                }.hook {
                    after {
                        // 运行期按实例查找视图、Fragment 与 PackageInfo，缺失时记录日志并保留宿主文本
                        val mRootView = firstFieldOrNull { name = "mRootView" }?.of(instance)
                            ?.get<View>() ?: run {
                            YLog.error("HookAppDetails 未找到 mRootView 字段")
                            return@after
                        }
                        val appButtonsPreferenceController = firstArg().get() ?: return@after
                        val instrumentedPreferenceFragment = appButtonsPreferenceController
                            .asResolver().firstFieldOrNull { name = "mFragment" }?.get()
                            ?: run {
                                YLog.error("HookAppDetails 未找到 mFragment 字段")
                                return@after
                            }
                        val packageInfo = instrumentedPreferenceFragment.asResolver()
                            .firstFieldOrNull { type = PackageInfo::class }
                            ?.get<PackageInfo>() ?: run {
                            YLog.error("HookAppDetails 未找到 PackageInfo 字段")
                            return@after
                        }
                        val appInfo = packageInfo.applicationInfo

                        val context = mRootView.context

                        val appSize = mRootView.findViewById<TextView>(
                            context.resources.getIdentifier(
                                "app_size", "id", this@HookAppInfos.packageName
                            )
                        )
                        val packName = packageInfo.packageName
                        // 取不到版本信息时不改写宿主文本，避免显示残缺内容
                        val appVerInfo = AppUtils(context).getAppVerInfo(packName, false)
                            ?: return@after
                        var version = "${appVerInfo.versionName}(${appVerInfo.versionCode})"
                        if (appVerInfo.versionCommit.isNotBlank()) version += "_${appVerInfo.versionCommit}"
                        val versionText = context.getString(
                            context.resources.getIdentifier(
                                "version_text", "string", this@HookAppInfos.packageName
                            ), version
                        )

                        val list = ArrayList<String>()

                        // 按用户开关依次拼接展示行，顺序固定为包名、SDK、版本、安装时间、更新时间、安装来源
                        if (isPackName) list.add(packName)

                        if (isSdk && appInfo != null) {
                            val min = appInfo.minSdkVersion
                            val target = appInfo.targetSdkVersion
                            list.add("Min $min Target $target")
                        }

                        list.add(versionText)

                        if (isFirstInstallTime) {
                            val firstInstallTimeStr = safeOf("First Install Time") {
                                module.resources.getString(R.string.first_install_time)
                            }
                            val firstInstallTime =
                                formatDate("yyyy/MM/dd HH:mm:ss", packageInfo.firstInstallTime)
                            list.add("$firstInstallTimeStr $firstInstallTime")
                        }
                        if (isLastUpdateTime) {
                            val lastUpdateTimeStr = safeOf("Last Update Time") {
                                module.resources.getString(R.string.last_update_time)
                            }
                            val lastUpdateTime =
                                formatDate("yyyy/MM/dd HH:mm:ss", packageInfo.lastUpdateTime)
                            list.add("$lastUpdateTimeStr $lastUpdateTime")
                        }

                        if (isInstallSource) {
                            val installSourceStr = safeOf("Install Source") {
                                module.resources.getString(R.string.install_source)
                            }
                            val sourceInfo =
                                PackageUtils(context.packageManager).getInstallSourceInfo(packName)
                            val sourcePackName = sourceInfo?.installingPackageName ?: ""
                            val sourceAppName = AppUtils(context).getAppLabel(sourcePackName)
                            // 安装来源应用名能取到才追加，取不到时跳过该行
                            if (sourceAppName.isNotBlank()) list.add("$installSourceStr $sourceAppName")
                        }

                        appSize?.apply {
                            // 开启长按复制后允许选中文本；内容按系统语言自动换行格式拼接
                            if (isEnableCopy) setTextIsSelectable(true)
                            text = formatStringAuto(list, "\n")
                        }
                    }
                }
            }
        }
    }

    /** 应用详情页快捷菜单：添加打开应用市场与应用分身入口，并在点击时执行对应跳转 */
    object HookAppInfoDashboard : YukiBaseHooker() {
        /** 读取版本与开关，拦截 onCreateOptionsMenu 与 onOptionsItemSelected */
        @SuppressLint("DiscouragedApi")
        override fun onHook() {
            val osCode = getOSVersionCode
            val quickMarket = preferences(ModulePrefs).getBoolean("enable_quick_open_market_page", false)
            val quickClone = preferences(ModulePrefs).getBoolean("enable_app_clone_quick_jump", false)

            //Source AppInfoDashboardFragment
            "com.android.settings.applications.appinfo.AppInfoDashboardFragment".toClass().resolve()
                .apply {
                    firstMethod { name = "onCreateOptionsMenu" }.hook {
                        after {
                            val menu = firstArg().get<Menu>() ?: return@after
//                        val menuInflater = lastArg().get<MenuInflater>() ?: return@after
                            // 运行期按实例取 Context 与 PackageInfo，缺失时记录日志并跳过菜单项添加
                            val context = firstMethodOrNull {
                                name = "getContext"
                                superclass()
                            }?.of(instance)?.invoke<Context>() ?: run {
                                YLog.error("HookAppDetails 未找到 getContext 方法")
                                return@after
                            }

                            val packageInfo = firstFieldOrNull { type = PackageInfo::class }
                                ?.of(instance)?.get<PackageInfo>() ?: run {
                                YLog.error("HookAppDetails 未找到 PackageInfo 字段")
                                return@after
                            }

                            if (quickMarket) {
                                val openMarketLabel = safeOf("Open Market") {
                                    module.resources.getString(R.string.open_market)
                                }
                                menu.add(0, 900, 0, openMarketLabel)
                                    .setShowAsAction(MenuItem.SHOW_AS_ACTION_NEVER)
                            }

                            // 分身入口仅对 Android 8.1 以上且非系统应用显示
                            if (osCode >= 27 && quickClone && !packageInfo.isSystem()) {
                                val multiAppLabel =
                                    AppUtils(context).getAppLabel("com.oplus.multiapp")
                                menu.add(0, 999, 0, multiAppLabel)
                                    .setShowAsAction(MenuItem.SHOW_AS_ACTION_NEVER)
                            }
                        }
                    }
                    firstMethod { name = "onOptionsItemSelected" }.intercept {
                        val menuItem = firstArg<MenuItem>() ?: return@intercept proceed()
                        // 运行期按实例取上下文与包信息，缺失时退回宿主原菜单处理
                        val context = firstMethodOrNull {
                            name = "getContext"
                            superclass()
                        }?.of(instance)?.invoke<Context>() ?: run {
                            YLog.error("HookAppDetails 未找到 getContext 方法")
                            return@intercept proceed()
                        }
                        val packageInfo = firstFieldOrNull { type = PackageInfo::class }
                            ?.of(instance)?.get<PackageInfo>() ?: run {
                            YLog.error("HookAppDetails 未找到 PackageInfo 字段")
                            return@intercept proceed()
                        }
                        val packName = packageInfo.packageName

                        when (menuItem.itemId) {
                            // 900 = 打开应用市场，999 = 快速跳转应用分身
                            900 -> if (quickMarket) AppUtils(context).openMarketIntent(packName)
                            999 -> if (osCode >= 27 && quickClone && !packageInfo.isSystem()) {
                                val appLabel = AppUtils(context).getAppLabel(packName)
                                try {
                                    AppUtils(context).openMultiAppIntent(appLabel, packName)
                                } catch (e: Throwable) {
                                    YLog.debug("EnableAppCloneQuickJump startActivity error", e = e)
                                }
                            }
                        }
                        proceed()
                    }
                }
        }
    }
}