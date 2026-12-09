package com.luckyzyx.luckytool.utils

import android.content.Context
import android.os.Process
import android.os.RemoteException
import androidx.annotation.StringRes
import androidx.collection.ArrayMap
import androidx.collection.arrayMapOf
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.highcapable.betterandroid.ui.extension.view.toast
import com.highcapable.yukihookapi.YukiHook
import com.highcapable.yukihookapi.hook.xposed.reload.entity.ModuleReloadStatus
import com.luckyzyx.luckytool.IPackageServiceController
import com.luckyzyx.luckytool.R
import com.luckyzyx.luckytool.service.ActivityManagerService
import com.luckyzyx.luckytool.service.PackagesService
import com.luckyzyx.luckytool.service.PowerService
import com.luckyzyx.luckytool.ui.compose.components.ConfirmDialog
import com.luckyzyx.luckytool.ui.compose.components.TopBarMenu
import com.luckyzyx.luckytool.ui.compose.components.TopBarOverflowItem
import com.luckyzyx.luckytool.ui.compose.components.coui.CouiProgressDialog
import com.luckyzyx.luckytool.ui.compose.components.currentDialogStyle
import com.luckyzyx.luckytool.ui.theme.LocalUiMode
import com.luckyzyx.luckytool.ui.theme.UiMode
import com.topjohnwu.superuser.Shell
import com.topjohnwu.superuser.ShellUtils
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 可 force-stop 重启的作用域：system/android 属框架作用域，重启/优化动作不覆盖它们，只留给热重载 Hooker。
 */
internal fun scopesToRestart(scopes: Array<String>): Array<String> =
    scopes.filterNot { it == "system" || it == "android" }.toTypedArray()

/**
 * 热重载 Hooker 的作用域匹配名：框架作用域在不同框架里可能叫 system 或 android，
 * 两个名字都保留，保证重载全部作用域（xposed_scope 里的 android）与页面作用域（system）都能匹配到框架进程。
 */
internal fun scopesForReload(scopes: Array<String>): Set<String> =
    scopes.flatMap { scope ->
        when (scope) {
            "system", "android" -> listOf("system", "android")
            else -> listOf(scope)
        }
    }.toSet()

/**
 * 框架是否支持热重载 Hooker：只有 libxposed 运行时、且模块已连上框架服务时才为真。
 * 取不到就按不支持处理，菜单里也就不会出现热重载条目。
 */
internal fun isHookerReloadAvailable(): Boolean =
    runCatching { YukiHook.Module.reload.isAvailable }.getOrDefault(false)

object RestartMenuUtils {

    private val TAG = "RestartMenuUtils"

    private val coroutineScope = CoroutineScope(Dispatchers.Main + SupervisorJob())

    /** 重启系统 */
    private const val ACTION_REBOOT = "reboot"

    /** 快速重启：结束 zygote 进程，框架与全部应用随之重启，内核不重启 */
    private const val ACTION_FAST_REBOOT = "fast_reboot"

    /** 重启作用域进程 */
    private const val ACTION_RESTART_SCOPE = "restart_scope"

    /** 仅重启此页作用域 */
    private const val ACTION_RESTART_PAGE_SCOPE = "restart_page_scope"

    /** 重新优化 Dex：清除 profile 并强制重新编译，用于系统或模块更新后应用仍加载旧编译产物 */
    private const val ACTION_OPTIMIZE_DEX = "re_optimize_dex"

    /** 仅优化此页作用域 */
    private const val ACTION_OPTIMIZE_PAGE_SCOPE = "optimize_page_scope"

    /** 热重载 Hooker：让作用域进程重新加载模块代码，宿主不必重启；需框架支持 */
    private const val ACTION_RELOAD_HOOKER = "reload_hooker"

    /** 仅重载此页 Hooker */
    private const val ACTION_RELOAD_PAGE_HOOKER = "reload_page_hooker"

    /**
     * 弹出菜单条目：文案取字符串资源，dividerBefore 只在每组首项置位。
     * @param key 选中后回传给 onSelect 的动作 key，与 ACTION_* 一致
     */
    @Composable
    private fun restartMenuItem(
        key: String,
        @StringRes titleRes: Int,
        onSelect: (String) -> Unit,
        dividerBefore: Boolean = false,
    ) = TopBarOverflowItem(
        label = stringResource(titleRes),
        onClick = { onSelect(key) },
        dividerBefore = dividerBefore,
    )

    /**
     * 全局重启菜单：电源图标 + 分组弹出菜单。
     *
     * 条目按系统（重启系统、快速重启、重启作用域）、dex（重新优化 Dex）、热重载（热重载 Hooker）
     * 分三段，段首各画一条分割线；快速重启只结束 zygote 进程、内核不重启，仍与重启系统同段。框架不支持热重载时
     * 整段不出现，dex 段成为末段。选中项只回传 key 并关掉菜单，确认与进度对话框由调用点在页面根部
     * 交给 [RestartMenuDialogs]。
     * @param painter 按外观线选好的电源图标
     * @param onSelect 菜单项动作 key
     */
    @Composable
    fun RestartMenuButton(painter: Painter, onSelect: (String) -> Unit) {
        val reloadAvailable = remember { isHookerReloadAvailable() }
        TopBarMenu(
            items = listOf(
                restartMenuItem(ACTION_REBOOT, R.string.reboot, onSelect),
                restartMenuItem(ACTION_FAST_REBOOT, R.string.fast_reboot, onSelect),
                restartMenuItem(ACTION_RESTART_SCOPE, R.string.restart_scope, onSelect),
                restartMenuItem(ACTION_OPTIMIZE_DEX, R.string.re_optimize_dex, onSelect, dividerBefore = true),
            ) + if (reloadAvailable) listOf(
                restartMenuItem(ACTION_RELOAD_HOOKER, R.string.reload_hooker, onSelect, dividerBefore = true),
            ) else emptyList(),
            contentDescription = stringResource(R.string.menu_reboot),
            painter = painter,
        )
    }

    /**
     * 页面作用域菜单：同一个电源图标，条目换成本页作用域的动作。
     *
     * 分组同全局菜单：系统、dex、热重载三段。system / android 属框架作用域不能重启，只声明它们的页面
     * 只剩重载两项，此时不画分割线；框架不支持热重载时整段不出现，这类页面没有任何可用动作，连菜单
     * 按钮一起不显示。
     * @param scopes 页面声明的全部作用域
     * @param painter 按外观线选好的电源图标
     * @param onSelect 菜单项动作 key
     */
    @Composable
    fun RestartScopeMenuButton(scopes: Array<String>, painter: Painter, onSelect: (String) -> Unit) {
        if (scopes.isEmpty()) return
        val reloadAvailable = remember { isHookerReloadAvailable() }
        val restartable = scopesToRestart(scopes).isNotEmpty()
        if (!restartable && !reloadAvailable) return
        val items = when {
            !restartable -> listOf(
                restartMenuItem(ACTION_RELOAD_HOOKER, R.string.reload_hooker, onSelect),
                restartMenuItem(ACTION_RELOAD_PAGE_HOOKER, R.string.reload_only_this_page_hooker, onSelect),
            )

            reloadAvailable -> listOf(
                restartMenuItem(ACTION_RESTART_SCOPE, R.string.restart_scope, onSelect),
                restartMenuItem(ACTION_RESTART_PAGE_SCOPE, R.string.restart_only_this_page_scope, onSelect),
                restartMenuItem(ACTION_OPTIMIZE_DEX, R.string.re_optimize_dex, onSelect, dividerBefore = true),
                restartMenuItem(ACTION_OPTIMIZE_PAGE_SCOPE, R.string.optimize_only_this_page_scope, onSelect),
                restartMenuItem(ACTION_RELOAD_HOOKER, R.string.reload_hooker, onSelect, dividerBefore = true),
                restartMenuItem(ACTION_RELOAD_PAGE_HOOKER, R.string.reload_only_this_page_hooker, onSelect),
            )

            else -> listOf(
                restartMenuItem(ACTION_RESTART_SCOPE, R.string.restart_scope, onSelect),
                restartMenuItem(ACTION_RESTART_PAGE_SCOPE, R.string.restart_only_this_page_scope, onSelect),
                restartMenuItem(ACTION_OPTIMIZE_DEX, R.string.re_optimize_dex, onSelect, dividerBefore = true),
                restartMenuItem(ACTION_OPTIMIZE_PAGE_SCOPE, R.string.optimize_only_this_page_scope, onSelect),
            )
        }
        TopBarMenu(items = items, contentDescription = stringResource(R.string.menu_reboot), painter = painter)
    }

    /**
     * 全局重启菜单的动作层：按菜单回传的 key 展示确认或进度对话框。
     *
     * 与菜单分离成两层，是因为弹出菜单是顶栏按钮的一部分、而对话框要盖在整页之上。
     * @param action [RestartMenuButton] 回传的动作 key，null 表示没有待处理的动作
     * @param onDismiss 关闭对话框并清掉 action
     */
    @Composable
    fun RestartMenuDialogs(context: Context, action: String?, onDismiss: () -> Unit) = when (action) {
        null -> Unit
        ACTION_REBOOT -> ConfirmRebootDialog(context, onDismiss)
        ACTION_FAST_REBOOT -> ConfirmFastRebootDialog(onDismiss)
        ACTION_RESTART_SCOPE -> ConfirmRestartAllScopeDialog(context, onDismiss)
        ACTION_RELOAD_HOOKER -> ConfirmRestartAllHookerDialog(context, onDismiss)
        ACTION_OPTIMIZE_DEX -> {
            val xposedScope = remember { context.resources.getStringArray(R.array.xposed_scope) }
            val scopeMaps = remember(xposedScope) { buildScopeMaps(context, xposedScope) }
            OptimizeDexDialog(context, scopeMaps, confirmFirst = true, onDismiss)
        }
        // 菜单与对话框两层之间理论上不会出现未知 key，出现即收掉，避免详情页卡在半开的弹层上
        else -> LaunchedEffect(action) { onDismiss() }
    }

    /**
     * 页面作用域菜单的动作层：按菜单回传的 key 执行或换层对话框。
     *
     * 「仅重启此页作用域」「仅重载此页 Hooker」范围明确，选中即执行后关闭，不再多一次确认。
     * @param scopes 页面声明的全部作用域
     * @param action [RestartScopeMenuButton] 回传的动作 key，null 表示没有待处理的动作
     * @param onDismiss 关闭对话框并清掉 action
     */
    @Composable
    fun RestartScopeDialogs(context: Context, scopes: Array<String>, action: String?, onDismiss: () -> Unit) {
        // 框架作用域不能重启，动作层与菜单用同一份过滤结果
        val restartableScopes = remember(scopes) { scopesToRestart(scopes) }
        when (action) {
            null -> Unit
            ACTION_RESTART_SCOPE -> ConfirmRestartAllScopeDialog(context, onDismiss)
            ACTION_RELOAD_HOOKER -> ConfirmRestartAllHookerDialog(context, onDismiss)
            ACTION_RESTART_PAGE_SCOPE -> LaunchedEffect(action) {
                restartScope(context, restartableScopes)
                onDismiss()
            }
            ACTION_OPTIMIZE_DEX -> {
                val xposedScope = remember { context.resources.getStringArray(R.array.xposed_scope) }
                val scopeMaps = remember(xposedScope) { buildScopeMaps(context, xposedScope) }
                OptimizeDexDialog(context, scopeMaps, confirmFirst = true, onDismiss)
            }
            ACTION_OPTIMIZE_PAGE_SCOPE -> {
                val scopeMaps = remember(restartableScopes) { buildScopeMaps(context, restartableScopes) }
                OptimizeDexDialog(context, scopeMaps, confirmFirst = false, onDismiss)
            }
            ACTION_RELOAD_PAGE_HOOKER -> LaunchedEffect(action) {
                restartHooker(context, scopes)
                onDismiss()
            }
            else -> LaunchedEffect(action) { onDismiss() }
        }
    }

    /**
     * 重启全部作用域确认对话框
     */
    @Composable
    private fun ConfirmRestartAllScopeDialog(context: Context, onDismiss: () -> Unit) {
        val xposedScope = remember { context.resources.getStringArray(R.array.xposed_scope) }
        val message = stringResource(R.string.restart_scope_message)
        // 确认动作两条线共用：先触发重启，再关掉弹窗
        val onConfirm = {
            coroutineScope.launch(Dispatchers.Default) {
                restartScope(context, xposedScope)
            }
            onDismiss()
        }
        ConfirmDialog(
            title = stringResource(R.string.restart_scope),
            message = message,
            onConfirm = onConfirm,
            onDismiss = onDismiss,
        )
    }

    /**
     * 重启系统二次确认对话框
     *
     * 重启不可撤销，确认后才交给 PowerService，随后关掉整层菜单。
     */
    @Composable
    private fun ConfirmRebootDialog(context: Context, onDismiss: () -> Unit) {
        ConfirmDialog(
            title = stringResource(R.string.reboot),
            message = stringResource(R.string.reboot_message),
            onConfirm = {
                PowerService.get(context) { controller ->
                    controller?.reboot(false, null, false)
                }
                onDismiss()
            },
            onDismiss = onDismiss,
        )
    }

    /**
     * 快速重启二次确认对话框
     *
     * 快速重启结束 zygote 进程，框架与全部应用都会重启，内核保持运行，同样需要先确认。
     */
    @Composable
    private fun ConfirmFastRebootDialog(onDismiss: () -> Unit) {
        ConfirmDialog(
            title = stringResource(R.string.fast_reboot),
            message = stringResource(R.string.fast_reboot_message),
            onConfirm = {
                ShellUtils.fastCmd(CommandUtils.killzygote)
                onDismiss()
            },
            onDismiss = onDismiss,
        )
    }

    /**
     * 热重载全部作用域 Hooker 确认对话框
     *
     * 热重载只重建 Hooker 实例，已经创建的对象与界面状态不会回到初始值。
     */
    @Composable
    private fun ConfirmRestartAllHookerDialog(context: Context, onDismiss: () -> Unit) {
        val xposedScope = remember { context.resources.getStringArray(R.array.xposed_scope) }
        val message = stringResource(R.string.reload_hooker_message)
        ConfirmDialog(
            title = stringResource(R.string.reload_hooker),
            message = message,
            onConfirm = {
                restartHooker(context, xposedScope)
                onDismiss()
            },
            onDismiss = onDismiss,
        )
    }


    /**
     * 重启部分作用域
     * @receiver Context
     * @param scopes Array<String>
     */
    private fun restartScope(context: Context, scopes: Array<String>) {
        // 统一过滤框架作用域：主菜单「重启作用域」传的是完整 xposed_scope（含 android），不能把框架进程 force-stop 掉
        val restartableScopes = scopesToRestart(scopes)
        if (restartableScopes.isEmpty()) return
        val killSystemUI = restartableScopes.contains("com.android.systemui")
        AppUtils(context).getAllAppVerInfo(restartableScopes)
        ActivityManagerService.get(context) { controller ->
            restartableScopes.forEach { packName ->
                if (packName == "com.android.systemui") return@forEach
                val uid = Process.myUid() / 100000
                controller?.forceStopPackage(packName, uid)
                LogUtils.d("restartScope", "forceStopPackage", packName, true)
            }
        }
        if (killSystemUI) ShellUtils.fastCmd(CommandUtils.killSysui)
    }

    /**
     * 热重载部分 Hooker：走 YukiHook 的模块重载接口（libxposed 能力），宿主进程不重启。
     * @receiver Context
     * @param scopes Array<String>
     */
    private fun restartHooker(context: Context, scopes: Array<String>) {
        val reload = YukiHook.Module.reload
        if (!reload.isAvailable) return
        val targets = runCatching { reload.targets }.onFailure {
            LogUtils.e("restartHooker", "query reload targets failed", "$it", true)
        }.getOrDefault(emptyList())
        runCatching {
            val scopeNames = scopesForReload(scopes)
            targets.filter {
                scopeNames.contains(it.processName.substringBefore(":"))
            }.forEach { target ->
                // skippedIfUpToDate = false：不做「代码已是最新」的跳过，无论目标进程的 jar 是否变化都重新加载
                reload.request(target, skippedIfUpToDate = false) { result ->
                    LogUtils.d(
                        "restartHooker",
                        result.target.processName,
                        "${result.status} | ${result.message}",
                        true
                    )
                    if (result.status != ModuleReloadStatus.SUCCEEDED) {
                        context.toast("${result.target.processName}: ${result.message}")
                    }
                }
            }
        }.onFailure {
            // request 内部还有一次 API 版本校验，失败会抛到这里（调用点是 Compose 回调，不能让它崩）
            LogUtils.e("restartHooker", "request module reload failed", "$it", true)
        }
    }

    /**
     * 重启选项
     * @param reason String
     */
    fun shellReboot(reason: String = "") {
        if (reason == "recovery") {
            // KEYCODE_POWER = 26, hide incorrect "Factory data reset" message
            Shell.getShell().newJob().add("/system/bin/input keyevent 26").exec()
        }
        Shell.getShell().newJob()
            .add("/system/bin/svc power reboot $reason || /system/bin/reboot $reason").exec()
    }

    /**
     * 构建作用域映射（包名 -> 应用名），过滤 android/system 与未安装应用
     */
    fun buildScopeMaps(context: Context, scopes: Array<String>): ArrayMap<String, CharSequence> {
        val scopeMaps = arrayMapOf<String, CharSequence>()
        scopes.toMutableList().apply {
            removeIf { it == "android" || it == "system" }
            removeIf { PackageUtils(context.packageManager).getPackageInfo(it, 0) == null }
            forEach {
                val name = PackageUtils(context.packageManager).getApplicationInfo(it, 0)
                    ?.loadLabel(context.packageManager)
                scopeMaps[it] = name
            }
        }
        return scopeMaps
    }

    /**
     * 优化 Dex 进度 Compose 对话框
     *
     * 优化会先清除应用的 profile 数据再强制重新编译，用于系统或模块更新后部分应用
     * （例如系统界面）仍加载旧编译产物、模块不生效的情况。
     * @param confirmFirst 是否先弹出确认对话框
     */
    @Composable
    fun OptimizeDexDialog(
        context: Context,
        scopes: ArrayMap<String, CharSequence>,
        confirmFirst: Boolean = false,
        onDismiss: () -> Unit
    ) {
        var stage by remember {
            mutableStateOf(if (confirmFirst) OptimizeStage.Confirm else OptimizeStage.Running)
        }
        var current by remember { mutableStateOf(scopes) }
        var progressText by remember { mutableStateOf("") }
        var failedApps by remember { mutableStateOf(arrayMapOf<String, CharSequence>()) }
        // 优化完成提示在 LaunchedEffect 回调里弹出（那里没有 Composer），字符串先在这里取一次
        val dexCompletedText = stringResource(R.string.re_optimize_dex_completed)
        fun launch(target: ArrayMap<String, CharSequence>) {
            current = target
            failedApps = arrayMapOf()
            stage = OptimizeStage.Running
        }
        when (stage) {
            OptimizeStage.Confirm -> {
                ConfirmDialog(
                    title = stringResource(R.string.re_optimize_dex),
                    message = stringResource(R.string.re_optimize_dex_message),
                    onConfirm = { launch(current) },
                    onDismiss = onDismiss,
                )
            }

            OptimizeStage.Running -> {
                LaunchedEffect(Unit) {
                    runOptimize(context, current, { progressText = it }) { failed ->
                        if (failed.isNotEmpty()) {
                            failedApps = failed
                            stage = OptimizeStage.Failed
                        } else {
                            context.showToast(dexCompletedText)
                            onDismiss()
                        }
                    }
                }
                // 没有可点动作，返回键与外点都不关闭：优化还在跑，弹层不该消失；
                // 进度文案把计数与应用名分成两行，长应用名不会挤掉「还剩多少」的计数
                currentDialogStyle().Busy(
                    title = stringResource(R.string.re_optimize_dex_optimizing),
                    message = progressText,
                )
            }

            OptimizeStage.Failed -> {
                val title = stringResource(R.string.re_optimize_dex_failed)
                val message = stringResource(
                    R.string.re_optimize_dex_faile_message,
                    failedApps.values.joinToString("\n")
                )
                // 失败清单可能几十行，正文槽自带高度上限与滚动；重试是主操作，取消放次级位
                currentDialogStyle().Alert(
                    onDismissRequest = onDismiss,
                    confirmLabel = stringResource(android.R.string.ok),
                    onConfirm = { launch(failedApps) },
                    title = title,
                    message = message,
                    secondaryLabel = stringResource(android.R.string.cancel),
                    onSecondary = onDismiss,
                )
            }
        }
    }


    private enum class OptimizeStage { Confirm, Running, Failed }

    /**
     * 执行 Dex 优化，进度与结果经回调返回
     */
    private fun runOptimize(
        context: Context,
        scopes: ArrayMap<String, CharSequence>,
        onProgress: (String) -> Unit,
        onDone: (ArrayMap<String, CharSequence>) -> Unit
    ) {
        PackagesService.get(context) { controller ->
            coroutineScope.launch {
                AppUtils(context).getAllAppVerInfo(scopes.keys.toTypedArray(), true)
                val failedApps = optimizeApps(controller, scopes, onProgress)
                onDone(failedApps)
            }
        }
    }

    /**
     * 优化多个应用，动态更新进度信息
     */
    private suspend fun optimizeApps(
        controller: IPackageServiceController?,
        scopes: ArrayMap<String, CharSequence>,
        onProgress: (String) -> Unit
    ): ArrayMap<String, CharSequence> {
        val failedApps = arrayMapOf<String, CharSequence>()
        withContext(Dispatchers.IO) {
            scopes.keys.forEachIndexed { index, pack ->
                val name = scopes[pack] ?: pack
                withContext(Dispatchers.Main) {
                    // 计数与应用名分两行显示：计数行始终完整可见，应用名行超长时省略
                    onProgress("${index + 1}/${scopes.size}\n$name")
                }
                val success = try {
                    controller?.clearApplicationProfileData(pack)
                    controller?.performDexOptMode(pack) == true
                } catch (e: RemoteException) {
                    LogUtils.e("performAllScopeDex", pack, e.toString(), true)
                    false
                }
                if (success) {
                    LogUtils.d("performAllScopeDex", pack, "success", true)
                } else {
                    LogUtils.e("performAllScopeDex", pack, "fail", true)
                    failedApps[pack] = scopes[pack]
                }
            }
        }
        return failedApps
    }
}