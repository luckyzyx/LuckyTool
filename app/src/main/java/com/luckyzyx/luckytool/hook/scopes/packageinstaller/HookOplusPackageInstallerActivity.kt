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

/**
 * 安装器活动（OPlusPackageInstallerActivity）的 hooker，负责三个互相独立的安装增强：
 * - 跳过 APK 安全扫描：拦截进入扫描风险确认的方法，直接改走安装入口；
 * - 允许降级安装：在宿主弹出「版本相同 / 版本更低」提示框时跳过弹框，直接启动安装流程；
 * - 自动点击安装：确认页构建完成后点击安装按钮，并避免在宿主已自行启动流程时重复点击。
 *
 * 三个开关各自通过 DexKit 独立定位，某个定位缺失只跳过对应的 hook，不影响其余开关。
 */
class HookOplusPackageInstallerActivity(val dexKitBridge: DexKitBridge) : YukiBaseHooker() {

    /** 降级安装需要跳过的提示框 id 常量 */
    companion object {
        /** 版本相同的提示框 id，开启降级安装后不再弹出 */
        private const val DIALOG_VERSION_SAME = 7

        /** 版本更低的提示框 id，开启降级安装后不再弹出 */
        private const val DIALOG_VERSION_LOWER = 8
    }

    /** 是否跳过 APK 安全扫描确认页，对应设置项 skip_apk_scan */
    val disableScan = preferences(ModulePrefs).getBoolean("skip_apk_scan", false)

    /** 是否允许安装低于已安装版本的应用，对应设置项 allow_downgrade_install */
    val allowReplace = preferences(ModulePrefs).getBoolean("allow_downgrade_install", false)

    /** 是否在确认页自动点击安装按钮，对应设置项 auto_click_install_button */
    val autoInstall = preferences(ModulePrefs).getBoolean("auto_click_install_button", false)

    /**
     * 在 onHook 阶段用 DexKit 一次性定位宿主类与相关方法，并按开关挂接对应的 hook。
     * 定位结果都转换为同名 MethodData 保存，方法体解析统一放到挂点处完成，运行期回调只调用已解析的句柄。
     */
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

    /**
     * 跳过扫描风险确认：拦截 [checkToScanRisk] 的调用，转而在同一实例上主动调用 [initiateInstall]，
     * 并把原方法返回值置空，使宿主沿原路径返回后不会再弹出扫描确认。
     *
     * 两个方法的反射句柄在挂点阶段就解析完成；运行期回调里找不到或调用失败只记日志，不让异常逃逸。
     */
    fun hookSkipScanRisk(checkToScanRisk: MethodData, initiateInstall: MethodData) {
        checkToScanRisk.className.toClass().resolve().apply {
            val riskMethod = firstMethodOrNull { name = checkToScanRisk.methodName } ?: run {
                YLog.error("HookOplusPackageInstallerActivity: checkToScanRisk method not found")
                return
            }
            val initiateMethod = firstMethodOrNull { name = initiateInstall.methodName } ?: run {
                YLog.error("HookOplusPackageInstallerActivity: initiateInstall method not found")
                return
            }
            riskMethod.hook {
                before {
                    //主动走安装入口，再把原扫描方法返回值置空，等于跳过风险确认页
                    runCatching { initiateMethod.copy().of(instance).invoke<Any?>() }
                        .onFailure { YLog.error("HookOplusPackageInstallerActivity: invoke initiateInstall failed", it) }
                    result = null
                }
            }
        }
    }

    /**
     * 允许降级安装：拦截 [showVersionDialog] 的调用，仅在对话框 id 为「版本相同」或「版本更低」时跳过原弹框，
     * 改为在同一实例上直接调用 [startInstallFlow] 启动安装；其他对话框走原实现。
     *
     * 调起安装流程失败时回退到 proceed() 放行原实现，优先保证宿主仍能弹出正常的版本提示。
     */
    fun hookAllowReplace(showVersionDialog: MethodData, startInstallFlow: MethodData) {
        showVersionDialog.className.toClass().resolve().apply {
            val showDialogMethod = firstMethodOrNull {
                name = showVersionDialog.methodName
                parameters(Int::class)
            } ?: run {
                YLog.error("HookOplusPackageInstallerActivity: showVersionDialog method not found")
                return
            }
            val startFlowMethod = firstMethodOrNull { name = startInstallFlow.methodName } ?: run {
                YLog.error("HookOplusPackageInstallerActivity: startInstallFlow method not found")
                return
            }
            showDialogMethod.intercept {
                val dialogId = runCatching { firstArg<Int>() }.getOrNull() ?: return@intercept proceed()
                //两个版本提示框分别表示“同版本已安装”和“版本更低”，跳过它们等于放弃版本校验
                if (dialogId != DIALOG_VERSION_SAME && dialogId != DIALOG_VERSION_LOWER) return@intercept proceed()

                val started = runCatching { startFlowMethod.copy().of(instance).invoke<Any?>() }
                    .onFailure { YLog.error("HookOplusPackageInstallerActivity: invoke startInstallFlow failed", it) }
                    .isSuccess
                //调不起安装流程时退回原弹框，避免把用户留在没有任何提示的界面
                if (!started) return@intercept proceed()
                null
            }
        }
    }

    /**
     * 自动点击安装：老构建中 [startInstallConfirm] 负责把确认页建好并让安装按钮可点，
     * 在其返回后点击安装按钮；该分支不会经历自动继续分支，因此不需要防重复点击。
     */
    @SuppressLint("DiscouragedApi")
    fun hookAutoClickOk(startInstallConfirm: MethodData) {
        startInstallConfirm.className.toClass().resolve().apply {
            firstMethodOrNull { name = startInstallConfirm.methodName }?.intercept {
                //确认页由这个方法建完，返回时安装按钮才可点
                val proceeded = runCatching { proceed() }
                    .onFailure { YLog.error("HookOplusPackageInstallerActivity: proceed startInstallConfirm failed", it) }
                    .isSuccess
                if (proceeded) {
                    runCatching { instance<Activity>().clickInstallButton() }
                        .onFailure { YLog.error("HookOplusPackageInstallerActivity: clickInstallButton failed", it) }
                }
                null
            } ?: YLog.error("HookOplusPackageInstallerActivity: startInstallConfirm method not found")
        }
    }

    /**
     * 自动点击安装（新构建）：[initiateInstall] 同时负责建确认页与驱动安装流程，宿主自己的自动继续分支会直接
     * 启动安装后返回。这里监听安装入口 [startInstall]，一旦本次调用链里进入过安装流程就不再补点按钮，
     * 否则在 [initiateInstall] 返回时点击一次安装按钮。
     */
    @SuppressLint("DiscouragedApi")
    fun hookAutoClickOnInitiate(initiateInstall: MethodData, startInstall: MethodData) {
        //记录当前确认页调用链里宿主是否已自行启动安装流程
        var installStarted = false

        initiateInstall.className.toClass().resolve().apply {
            val startInstallMethod = firstMethodOrNull { name = startInstall.methodName } ?: run {
                YLog.error("HookOplusPackageInstallerActivity: startInstall method not found")
                return
            }
            val initiateMethod = firstMethodOrNull { name = initiateInstall.methodName } ?: run {
                YLog.error("HookOplusPackageInstallerActivity: initiateInstall method not found")
                return
            }
            startInstallMethod.intercept {
                installStarted = true
                proceed()
            }
            initiateMethod.intercept {
                installStarted = false
                val proceeded = runCatching { proceed() }
                    .onFailure { YLog.error("HookOplusPackageInstallerActivity: proceed initiateInstall failed", it) }
                    .isSuccess
                //确认页由这个方法建完；只有宿主没有自行启动安装且原实现正常返回时才补点按钮
                if (proceeded && !installStarted) {
                    runCatching { instance<Activity>().clickInstallButton() }
                        .onFailure { YLog.error("HookOplusPackageInstallerActivity: clickInstallButton failed", it) }
                }
                null
            }
        }
    }

    /**
     * 在当前安装器活动里找到宿主自己的安装确认按钮并模拟点击。
     * 按钮 id 按当前包名查找；找不到或点击失败由调用方包在 runCatching 中统一记录。
     */
    @SuppressLint("DiscouragedApi")
    private fun Activity.clickInstallButton() {
        findViewById<Button>(resources.getIdentifier("ok_button", "id", packageName))?.performClick()
    }
}