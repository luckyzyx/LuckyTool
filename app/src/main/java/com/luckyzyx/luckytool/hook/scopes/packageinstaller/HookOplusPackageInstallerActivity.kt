package com.luckyzyx.luckytool.hook.scopes.packageinstaller

import android.annotation.SuppressLint
import android.app.Activity
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.view.View
import android.widget.Button
import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.kavaref.extension.classOf
import com.highcapable.yukihookapi.extension.kavaref.hook
import com.highcapable.yukihookapi.extension.kavaref.intercept
import com.highcapable.yukihookapi.extension.kavaref.toClass
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.highcapable.yukihookapi.hook.log.YLog
import com.luckyzyx.luckytool.utils.DexkitUtils.checkDataList
import com.luckyzyx.luckytool.utils.ModulePrefs
import org.luckypray.dexkit.DexKitBridge
import org.luckypray.dexkit.result.MethodData
import java.util.ArrayList

class HookOplusPackageInstallerActivity(val dexKitBridge: DexKitBridge) : YukiBaseHooker() {

    companion object {
        /** 版本相同的提示框 id，开启降级安装后不再弹出 */
        private const val DIALOG_VERSION_SAME = 7

        /** 版本更低的提示框 id，开启降级安装后不再弹出 */
        private const val DIALOG_VERSION_LOWER = 8
    }

    val disableScan = preferences(ModulePrefs).getBoolean("skip_apk_scan", false)
    val allowReplace = preferences(ModulePrefs).getBoolean("allow_downgrade_install", false)
    val autoInstall = preferences(ModulePrefs).getBoolean("auto_click_install_button", false)

    override fun onHook() {
        //Source OPlusPackageInstallerActivity
        dexKitBridge.findClass {
            matcher {
                className("com.android.packageinstaller.oplus.OPlusPackageInstallerActivity")
            }
        }.apply {
            checkDataList("OPlusPackageInstallerActivity")

            //确认页与安装流程都由这个方法驱动，跳过扫描与自动点击都以它为落点
            val initiateInstall = findMethod {
                matcher {
                    paramCount(0)
                    usingFields {
                        add { type(classOf<PackageManager>()) }
                        add { type(classOf<PackageInfo>()) }
                        add { type(classOf<ApplicationInfo>()) }
                        add { type(classOf<Boolean>()) }
                    }
                    addCaller { name("onClick") }
                    addInvoke { paramCount(0);returnType(Void.TYPE) }
                    usingNumbers(3, 8388608, 8192)
                }
            }.checkDataList("initiateInstall").singleOrNull()

            //三个开关各自定位，某个定位失效时只跳过对应的 hook，不能让整个 hooker 退出
            if (disableScan) {
                val checkToScanRisk = findMethod {
                    matcher {
                        paramCount(0)
                        usingFields {
                            add { type(classOf<Long>()) }
                            add { type(classOf<Boolean>()) }
                            add { type(classOf<View>()) }
                        }
                        addCaller { name("onClick") }
                        addInvoke { paramCount(0);returnType(Void.TYPE) }
                        usingNumbers(8)
                    }
                }.checkDataList("checkToScanRisk").singleOrNull()

                if (checkToScanRisk != null && initiateInstall != null) {
                    hookSkipScanRisk(checkToScanRisk, initiateInstall)
                } else YLog.error("HookOplusPackageInstallerActivity: skip_apk_scan hook not applied")
            }

            if (allowReplace) {
                //版本比对已经并进解析方法 K(uri)，改拦它没有任何好处，只拦最终负责弹框的 S(int)
                val showVersionDialog = findMethod {
                    matcher {
                        paramTypes(classOf<Int>())
                        usingStrings("showDialogInner")
                    }
                }.checkDataList("showVersionDialog").singleOrNull()
                val startInstallFlow = findMethod {
                    matcher {
                        paramCount(0)
                        usingStrings("startAppdetail", "reason")
                    }
                }.checkDataList("startInstallFlow").singleOrNull()

                if (showVersionDialog != null && startInstallFlow != null) {
                    hookAllowReplace(showVersionDialog, startInstallFlow)
                } else YLog.error("HookOplusPackageInstallerActivity: allow_downgrade_install hook not applied")
            }

            if (autoInstall) {
                //老构建把“确认页建好、按钮可点”单列成一个方法，新构建把它并进了 initiateInstall；
                //先找独立方法，找不到再退回 initiateInstall，并按安装流程是否已经启动过决定要不要补点
                val startInstallConfirm = if (initiateInstall == null) null else findMethod {
                    matcher {
                        paramCount(0)
                        usingNumbers(0)
                        addCaller { name(initiateInstall.name); paramCount(0) }
                        addInvoke { paramCount(0);returnType(Void.TYPE) }
                        addUsingField { type(classOf<View>()) }
                        addUsingField { type(classOf<Boolean>()) }
                        addUsingField { type(classOf<ArrayList<*>>()) }
                    }
                }.checkDataList("startInstallConfirm").singleOrNull()

                //安装流程的实际入口，点按钮与自动继续分支都走它，用来判断本次是否已经启动过安装
                val startInstall = findMethod {
                    matcher {
                        paramCount(0)
                        usingStrings("start install process")
                    }
                }.checkDataList("startInstall").singleOrNull()

                when {
                    startInstallConfirm != null -> hookAutoClickOk(startInstallConfirm)
                    initiateInstall != null && startInstall != null ->
                        hookAutoClickOnInitiate(initiateInstall, startInstall)
                    else -> YLog.error(
                        "HookOplusPackageInstallerActivity: auto_click_install_button hook not applied " +
                            "(initiateInstall=${initiateInstall != null}, startInstall=${startInstall != null})"
                    )
                }
            }
        }
    }

    fun hookSkipScanRisk(checkToScanRisk: MethodData, initiateInstall: MethodData) {
        checkToScanRisk.className.toClass().resolve().apply {
            firstMethod { name = checkToScanRisk.methodName }.hook {
                before {
                    firstMethod { name = initiateInstall.methodName }.of(instance).invoke()
                    result = null
                }
            }
        }
    }

    fun hookAllowReplace(showVersionDialog: MethodData, startInstallFlow: MethodData) {
        showVersionDialog.className.toClass().resolve().apply {
            firstMethod {
                name = showVersionDialog.methodName
                parameters(Int::class)
            }.intercept {
                val dialogId = firstArg<Int>()
                //两个版本提示框分别表示“同版本已安装”和“版本更低”，跳过它们等于放弃版本校验
                if (dialogId != DIALOG_VERSION_SAME && dialogId != DIALOG_VERSION_LOWER) return@intercept proceed()

                firstMethod { name = startInstallFlow.methodName }.of(instance).invoke()
                null
            }
        }
    }

    @SuppressLint("DiscouragedApi")
    fun hookAutoClickOk(startInstallConfirm: MethodData) {
        startInstallConfirm.className.toClass().resolve().apply {
            firstMethod { name = startInstallConfirm.methodName }.intercept {
                proceed()
                //确认页由这个方法建完，返回时安装按钮才可点，这里不用防重复：自动继续分支根本不经过它
                instance<Activity>().clickInstallButton()
                null
            }
        }
    }

    @SuppressLint("DiscouragedApi")
    fun hookAutoClickOnInitiate(initiateInstall: MethodData, startInstall: MethodData) {
        //确认页的 c0 分支会自己启动安装然后直接返回，那种情况下再点一次按钮会重复启动安装流程，
        //所以先监听安装入口，进入过就不再补点
        var installStarted = false

        initiateInstall.className.toClass().resolve().apply {
            firstMethod { name = startInstall.methodName }.intercept {
                installStarted = true
                proceed()
            }
            firstMethod { name = initiateInstall.methodName }.intercept {
                installStarted = false
                proceed()
                //确认页由这个方法建完，返回时安装按钮才可点
                if (!installStarted) instance<Activity>().clickInstallButton()
                null
            }
        }
    }

    @SuppressLint("DiscouragedApi")
    private fun Activity.clickInstallButton() {
        findViewById<Button>(resources.getIdentifier("ok_button", "id", packageName))?.performClick()
    }
}
