package com.luckyzyx.luckytool.hook.scopes.packageinstaller

import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.kavaref.extension.classOf
import com.highcapable.yukihookapi.extension.kavaref.intercept
import com.highcapable.yukihookapi.extension.kavaref.toClass
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.highcapable.yukihookapi.hook.log.YLog
import com.luckyzyx.luckytool.utils.DexkitUtils.checkDataList
import org.luckypray.dexkit.DexKitBridge

/**
 * 禁止安装完成后自动跳转「应用详情」的 hooker。
 *
 * 不同 ColorOS 版本判断逻辑不同：
 * - 新版：AppDetailRedirectionUtils 中返回 Int 原因码的判断方法，0 才允许跳转，这里改为返回 9；
 * - 旧版（ColorOS 12.1）：界面类中返回 Boolean 的判断方法，改为返回 false。
 * 优先处理新版，命中后不再处理旧版路径。
 */
class DisableStartAppDetail(val dexKitBridge: DexKitBridge) : YukiBaseHooker() {

    /**
     * 先按 SharedPreferences 键名定位新版判断类，并按返回 Int 与字符串特征查找判断方法，
     * 命中后链式拦截返回 9；找不到时回退到旧版 Boolean 判断方法，拦截返回 false；
     * 两套结构都不存在时记录日志并放弃。
     */
    override fun onHook() {
        //新版判断方法是返回 Int 的原因码（0 才允许跳 AppDetail），放在 AppDetailRedirectionUtils 里。
        //类定位用判断类自己读写的 SharedPreferences 键名：日志 TAG 同时也出现在 OPlusPackageInstallerActivity 里，
        //按 TAG 定位会把类指到界面类，随后就找不到判断方法
        val reasonJudge = dexKitBridge.findClass {
            matcher {
                usingStrings("last_time_redirecting_app_detail")
            }
        }.apply {
            checkDataList("AppDetailRedirectionUtils")
        }.findMethod {
            matcher {
                returnType(classOf<Int>())
                usingStrings("count_canceled_by_app_detail", "com.oplus.appdetail")
            }
        }.apply {
            checkDataList("AppDetailRedirectionUtils reasonJudge")
        }.singleOrNull()

        if (reasonJudge != null) {
            reasonJudge.className.toClass().resolve().apply {
                firstMethodOrNull {
                    name = reasonJudge.methodName
                    returnType = Int::class
                }?.intercept { 9 }
                    ?: YLog.error("DisableStartAppDetail: reason judge method not found")
            }
            return
        }

        //旧版（ColorOS 12.1）判断逻辑就在界面类里，返回 Boolean，由安装流程直接调用
        val booleanJudge = dexKitBridge.findClass {
            matcher {
                usingStrings("count_canceled_by_app_detail", "customize api skip verfication is true")
            }
        }.apply {
            checkDataList("AppDetailJudgeHost")
        }.findMethod {
            matcher {
                returnType(classOf<Boolean>())
                usingStrings("count_canceled_by_app_detail", "com.oplus.appdetail")
            }
        }.apply {
            checkDataList("AppDetailJudgeHost booleanJudge")
        }.singleOrNull() ?: run {
            YLog.error("DisableStartAppDetail: judge method not found, hook not applied")
            return
        }

        booleanJudge.className.toClass().resolve().apply {
            firstMethodOrNull {
                name = booleanJudge.methodName
                returnType = Boolean::class
            }?.intercept { false }
                ?: YLog.error("DisableStartAppDetail: boolean judge method not found")
        }
    }
}