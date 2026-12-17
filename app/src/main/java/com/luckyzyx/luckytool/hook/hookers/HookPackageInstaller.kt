package com.luckyzyx.luckytool.hook.hookers

import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.highcapable.yukihookapi.hook.log.YLog
import com.luckyzyx.luckytool.hook.scopes.packageinstaller.DisableStartAppDetail
import com.luckyzyx.luckytool.hook.scopes.packageinstaller.FixInstallButtonDisplayException
import com.luckyzyx.luckytool.hook.scopes.packageinstaller.HookInstallAppProgress
import com.luckyzyx.luckytool.hook.scopes.packageinstaller.HookOPlusUninstallAppProgress
import com.luckyzyx.luckytool.hook.scopes.packageinstaller.HookOplusPackageInstallerActivity
import com.luckyzyx.luckytool.hook.scopes.packageinstaller.HookUninstallerActivity
import com.luckyzyx.luckytool.hook.scopes.packageinstaller.ShowMoreApkPackageInformation
import com.luckyzyx.luckytool.utils.DexkitUtils
import com.luckyzyx.luckytool.utils.DexkitUtils.checkDataList
import com.luckyzyx.luckytool.utils.ModulePrefs

/**
 * 系统安装器（com.android.packageinstaller）进程的 Hook 装载入口。
 *
 * 以宿主中的 FeatureOption 类作为所有子 hooker 的门禁：先定位到它再装载安装/卸载页面相关 hooker，
 * 安装器被 zygisk 模块替换或类结构不符时只记录日志并整体跳过，避免后续子 hooker 解析失败的误报。
 */
object HookPackageInstaller : YukiBaseHooker() {

    /** 日志前缀，用于 DexKit 自检与门禁失败日志的归属标识。 */
    private const val TAG = "HookPackageInstaller"

    /** 定位 FeatureOption 门禁类，随后装载各安装器页面 hooker 并按开关追加可选功能。 */
    override fun onHook() {

        DexkitUtils.create(appInfo.sourceDir) { dexKitBridge ->
            //Source FeatureOption
            //定位串只取 FeatureOption 类自己持有的两个特性名：三串的写法在把 skip_appdetail 拆到别的类的构建里会整体落空
            //用户用 zygisk 模块替换安装器时这个类同样不存在，失败只记日志不抛错，避免误报
            val featureOptions = dexKitBridge.findClass {
                matcher {
                    usingStrings(
                        "oppo.business.custom",
                        "com.oplus.unknown_source_app_install"
                    )
                }
            }.checkDataList("$TAG FeatureOption", onlyOne = false)
            // 门禁类缺失时所有依赖它的子 hooker 都无法工作，直接结束本次回调
            if (featureOptions.isEmpty()) {
                YLog.error(
                    "HookPackageInstaller: FeatureOption not found, matched ${featureOptions.size} class(es), " +
                            "skip all sub hookers | ${appInfo.packageName}"
                )
                return@create
            }

            //Source OPlusPackageInstallerActivity
            loadHooker(HookOplusPackageInstallerActivity(dexKitBridge))

            //Source InstallAppProgress
            loadHooker(HookInstallAppProgress(dexKitBridge))

            //Source UninstallerActivity
            loadHooker(HookUninstallerActivity(dexKitBridge))

            //Source OPlusUninstallAppProgress
            loadHooker(HookOPlusUninstallAppProgress(dexKitBridge))

            //禁止启动AppDetail
            if (preferences(ModulePrefs).getBoolean("disable_start_app_detail", false)) {
                loadHooker(DisableStartAppDetail(dexKitBridge))
            }
            //修复App安装页面底部按钮异常
            //这一项不用 DexKit，仍放在 create 块内：它沿用上面的 FeatureOption 门禁，
            //安装器被 zygisk 模块替换时一起跳过，避免 ConfusedButton 解析失败的误报
            if (preferences(ModulePrefs).getBoolean(
                    "fix_install_button_display_exception",
                    false
                )
            ) {
                loadHooker(FixInstallButtonDisplayException)
            }
            //显示更多Apk包信息
            if (preferences(ModulePrefs).getBoolean("show_more_apk_package_information", false)) {
                loadHooker(ShowMoreApkPackageInformation(dexKitBridge))
            }
        }
    }
}