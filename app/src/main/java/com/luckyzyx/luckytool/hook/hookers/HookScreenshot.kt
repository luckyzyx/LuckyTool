package com.luckyzyx.luckytool.hook.hookers

import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.luckyzyx.luckytool.hook.scopes.screenshot.CustomizeLongScreenshotMaxCapturedPages
import com.luckyzyx.luckytool.hook.scopes.screenshot.DisableScreenshotPackageNameMd5Encrypt
import com.luckyzyx.luckytool.hook.scopes.screenshot.EnablePNGSaveFormat
import com.luckyzyx.luckytool.hook.utils.getAppVerInfo
import com.luckyzyx.luckytool.utils.DexkitUtils
import com.luckyzyx.luckytool.utils.ModulePrefs

/**
 * 截屏（com.oplus.screenshot）进程的 Hook 装载入口。
 *
 * 按宿主版本与模块开关移除长截图页数限制、启用 PNG 保存格式、禁用截图包名 MD5 加密。
 */
object HookScreenshot : YukiBaseHooker() {

    /** 读取宿主版本信息，并在 DexKit 桥回调内按版本与开关装配各截屏增强 hooker。 */
    override fun onHook() {
        val appVer = preferences(ModulePrefs).getAppVerInfo(packageName)

        DexkitUtils.create(appInfo.sourceDir) { dexKitBridge ->
            //移除长截图页数限制
            if (preferences(ModulePrefs).getBoolean("remove_page_limit_for_long_screenshots", false)) {
                val exist = appVer?.versionCode?.let { it > 130005000 } ?: false
                if (exist) loadHooker(CustomizeLongScreenshotMaxCapturedPages(dexKitBridge))
            }
            //启用PNG保存格式
            if (preferences(ModulePrefs).getBoolean("enable_png_save_format", false)) {
                loadHooker(EnablePNGSaveFormat(dexKitBridge))
            }
            //禁用截图包名MD5加密
            val disableMd5 =
                preferences(ModulePrefs).getBoolean("disable_screenshot_packagename_md5_encrypt", false)
            if (disableMd5) {
                loadHooker(DisableScreenshotPackageNameMd5Encrypt(dexKitBridge))
            }
        }
    }
}