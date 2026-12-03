package com.luckyzyx.luckytool.hook.scopes.packageinstaller

import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.kavaref.extension.classOf
import com.highcapable.yukihookapi.extension.kavaref.hook
import com.highcapable.yukihookapi.extension.kavaref.toClass
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.highcapable.yukihookapi.hook.log.YLog
import com.luckyzyx.luckytool.utils.DexkitUtils.checkDataList
import org.luckypray.dexkit.DexKitBridge

class DisableStartAppDetail(val dexKitBridge: DexKitBridge) : YukiBaseHooker() {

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
        }.singleOrNull()

        if (reasonJudge != null) {
            reasonJudge.className.toClass().resolve().apply {
                firstMethod {
                    name = reasonJudge.methodName
                    returnType = Int::class
                }.hook {
                    intercept(9)
                }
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
        }.singleOrNull() ?: run {
            YLog.error("DisableStartAppDetail: judge method not found, hook not applied")
            return
        }

        booleanJudge.className.toClass().resolve().apply {
            firstMethod {
                name = booleanJudge.methodName
                returnType = Boolean::class
            }.hook {
                intercept(false)
            }
        }
    }
}
