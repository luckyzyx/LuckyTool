package com.luckyzyx.luckytool.ui.compose.pages

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.itos.coui.text.CouiTextKind
import com.itos.coui.text.Text as CouiText
import com.itos.coui.theme.CouiTheme
import com.luckyzyx.luckytool.R
import com.luckyzyx.luckytool.service.GlobalFuncService
import com.luckyzyx.luckytool.ui.activity.MainActivity
import com.luckyzyx.luckytool.ui.compose.components.ActionListDialog
import com.luckyzyx.luckytool.ui.compose.components.ChoiceItem
import com.luckyzyx.luckytool.ui.compose.components.MainPageActivationEffect
import com.luckyzyx.luckytool.ui.compose.components.UpdateDialogHost
import com.luckyzyx.luckytool.ui.compose.components.UpdateStage
import com.luckyzyx.luckytool.ui.compose.components.currentDialogStyle
import com.luckyzyx.luckytool.ui.service.XposedServiceBridge
import com.luckyzyx.luckytool.ui.shell.ShellBadgeState
import com.luckyzyx.luckytool.ui.theme.LocalUiMode
import com.luckyzyx.luckytool.ui.theme.UiMode
import com.luckyzyx.luckytool.utils.DeviceInfoEntry
import com.luckyzyx.luckytool.utils.DeviceUtils
import com.luckyzyx.luckytool.utils.DonateUtils
import com.luckyzyx.luckytool.utils.PrefState
import com.luckyzyx.luckytool.utils.RestartMenuUtils
import com.luckyzyx.luckytool.utils.SettingsPrefs
import com.luckyzyx.luckytool.utils.UpdateUtils
import com.luckyzyx.luckytool.utils.copyStr
import com.luckyzyx.luckytool.utils.getBuildType
import com.luckyzyx.luckytool.utils.getDeviceInfoEntries
import com.luckyzyx.luckytool.utils.getOSVersionCode
import com.luckyzyx.luckytool.utils.getVersionCode
import com.luckyzyx.luckytool.utils.getVersionName
import com.luckyzyx.luckytool.utils.isZh
import com.luckyzyx.luckytool.utils.openUrl
import com.luckyzyx.luckytool.utils.showToast
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 主页数据与操作入口，展示层按当前主题使用对应的原生组件。
 *
 * @param isCurrentPage 当前是否处于前台选中页；非选中页不发起数据读取，也不渲染弹层。
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun HomePage(activity: MainActivity, isCurrentPage: Boolean = true) {
    val context = LocalContext.current
    val settings = remember { PrefState.of(context, SettingsPrefs) }
    val zh = remember(context) { isZh(context) }
    // 隐藏功能可在运行期被「关于作者」长按反复切换：必须走可观察 Flow，
    // 不能用 remember 快照（否则开关关掉后 isDev 仍停留在组合时的旧值）
    val isDev by settings.booleanFlow("hidden_function", false).collectAsStateWithLifecycle()

    // 激活状态直接跟随框架服务绑定/断开（观察式），不再靠进入页面时问一次
    val moduleActive by XposedServiceBridge.isModuleActive.collectAsStateWithLifecycle()
    // 用缓存做种子：切回主页时避免 systemInfo 从 null 起步（闪现「加载中」再淡入）
    var systemInfo by remember { mutableStateOf(DeviceInfoCache.info) }
    var rootVersion by remember { mutableStateOf<String?>(null) }
    var frameworkVersion by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    // 两组读取各自保留在途任务，重新进入主页时先取消旧任务，避免旧结果覆盖新状态
    var runtimeInfoJob by remember { mutableStateOf<Job?>(null) }
    var deviceInfoJob by remember { mutableStateOf<Job?>(null) }
    var updateInfo by remember { mutableStateOf<String?>(null) }
    var updateClick by remember { mutableStateOf<(() -> Unit)?>(null) }
    var latestUpdate by remember { mutableStateOf<UpdateUtils.UpdateInfo?>(null) }
    var showAbout by remember { mutableStateOf(false) }
    var aboutText by remember { mutableStateOf("") }
    var dexDialogVisible by remember { mutableStateOf(false) }
    var pendingOsVersion by remember { mutableStateOf("") }
    // 重启菜单是顶栏的弹出菜单，这里只留它选中的动作，动作层换层成对话框
    var pendingRestartAction by remember { mutableStateOf<String?>(null) }
    var showOptimizeDex by remember { mutableStateOf(false) }
    var showDonateList by remember { mutableStateOf(false) }
    var showQrType by remember { mutableIntStateOf(-1) }
    var updateStage by remember { mutableStateOf<UpdateStage?>(null) }

    // 长按作者名切换隐藏功能：两条线共用同一份写入与文案，避免两处分叉各自维护
    /** 切换隐藏功能开关并同步关于弹窗里的署名字样；写入 PrefState 后由 Flow 驱动界面更新。 */
    fun toggleHiddenFunction() {
        val newValue = !settings.getBoolean("hidden_function", false)
        settings.set("hidden_function", newValue)
        aboutText = if (newValue) "忆清鸣、luckyzyx T" else "忆清鸣、luckyzyx"
    }

    /**
     * 检查系统更新后是否需要提示重新优化 Dex：仅 Android 14 及以上生效，
     * 当前 OTA 与上次已记录/已忽略的版本不同且弹窗未打开时弹出一次。
     */
    fun checkDexOptimize(controller: com.luckyzyx.luckytool.IGlobalFuncController?) {
        if (getOSVersionCode < 34) return
        val getOs = settings.getString("current_os_version", "")
        val curOs = controller?.otaVersion
            ?: DeviceUtils.getOtaVersion().takeIf { it != "null" }
            ?: ""
        if (getOs != curOs && !dexDialogVisible) {
            pendingOsVersion = curOs
            dexDialogVisible = true
        }
    }

    /** 自动检查更新：受 auto_check_update 开关控制；发布信息不完整时视为无更新，仅版本号更高时展示更新入口并置导航角标。 */
    fun checkForUpdates() {
        if (!settings.getBoolean("auto_check_update", true)) return
        UpdateUtils(activity, isDev).checkUpdate { info ->
            // 没有安装包的发布给不出可点的下载入口，当作没有更新处理
            if (info.fileName.isEmpty() || info.downloadUrl.isEmpty()) return@checkUpdate
            // 只留存发布信息，长按状态卡是否可用在展示侧按当前 isDev 现场判定
            latestUpdate = info
            // 导航角标：有新版本时在「主页」tab 上提示（受主题页的导航角标开关控制）
            ShellBadgeState.updateAvailable = getVersionCode < info.code
            if (getVersionCode < info.code) {
                updateInfo = "${info.name} (${info.code})"
                updateClick = { updateStage = UpdateStage.Changelog(info) }
            }
        }
    }

    /**
     * 读取主页数据：仅当前页首次激活或恢复前台时读取，预组合其他标签不会发起服务请求。
     *
     * 重新进入时先取消上一轮任务，再并行读取 Root/Xposed 版本与设备信息；设备信息命中缓存时跳过 AIDL，
     * 读取结果回写页面状态并检查是否需要提示重新优化 Dex。
     */
    fun loadHomeData() {
        runtimeInfoJob?.cancel()
        runtimeInfoJob = scope.launch {
            val versions = withContext(Dispatchers.IO) {
                DeviceUtils.getRootVersion(context) to DeviceUtils.getFrameWorkVersion(context)
            }
            rootVersion = versions.first
            frameworkVersion = versions.second.takeUnless { "null" in it }
                ?: "${context.getString(R.string.framework_version)} —"
        }
        GlobalFuncService.get(activity) { controller ->
            deviceInfoJob?.cancel()
            deviceInfoJob = scope.launch {
                val (ota, entries) = withContext(Dispatchers.IO) {
                    val ota = controller?.otaVersion
                    ota to (DeviceInfoCache.get(ota) ?: getDeviceInfoEntries(controller))
                }
                DeviceInfoCache.put(ota, entries)
                systemInfo = entries
                checkDexOptimize(controller)
            }
        }
    }
    MainPageActivationEffect(
        isCurrentPage = isCurrentPage,
        onFirstActive = {
            checkForUpdates()
            loadHomeData()
        },
        onResume = ::loadHomeData,
    )

    // 长按状态卡查看更新日志属于隐藏功能：关闭后立刻失效，不残留上一次绑定的回调
    val statusCardLongClick: (() -> Unit)? = if (!isDev) null else latestUpdate?.let { info ->
        { updateStage = UpdateStage.Changelog(info) }
    }

    HomeDashboard(
        state = HomeDashboardState(
            moduleActive = moduleActive,
            moduleVersion = "$getVersionName ($getVersionCode)",
            buildType = getBuildType,
            rootVersion = rootVersion,
            frameworkVersion = frameworkVersion,
            deviceInfo = systemInfo,
            updateVersion = updateInfo,
            showNotice = zh,
        ),
        onRestart = { pendingRestartAction = it },
        onAbout = {
            aboutText = if (settings.getBoolean("hidden_function", false)) "忆清鸣、luckyzyx T"
                else "忆清鸣、luckyzyx"
            showAbout = true
        },
        onUpdate = { updateClick?.invoke() },
        onStatusLongClick = statusCardLongClick,
        onCopyDeviceInfo = {
            context.copyStr(DeviceUtils.getOTACOnfigs())
            context.showToast(context.getString(R.string.home_device_info_copied))
        },
        onDonate = {
            context.openUrl(
                if (zh) "https://docs.qq.com/doc/DS2ZDZlNIeUlpdlV1"
                else "https://luckyzyx.github.io/LuckyTool_Doc/en/donate"
            )
        },
        onDonateMethods = { showDonateList = true },
        onOpenNotice = { context.openUrl("https://luckyzyx.github.io/LuckyTool_Doc/use/download_link") },
    )

    // 异步结果可以保留，但只在主页真正可交互时展示弹层。
    if (!isCurrentPage) return

    if (showAbout) {
        currentDialogStyle().Alert(
            onDismissRequest = { showAbout = false },
            confirmLabel = stringResource(android.R.string.ok),
            onConfirm = { showAbout = false },
            title = stringResource(R.string.about_author),
            content = { AboutDialogText(aboutText, onLongClick = { toggleHiddenFunction() }) },
        )
    }

    RestartMenuUtils.RestartMenuDialogs(context, pendingRestartAction) { pendingRestartAction = null }

    if (dexDialogVisible) {
        currentDialogStyle().Alert(
            onDismissRequest = { dexDialogVisible = false },
            confirmLabel = stringResource(android.R.string.ok),
            onConfirm = {
                dexDialogVisible = false
                settings.set("current_os_version", pendingOsVersion)
                showOptimizeDex = true
            },
            title = stringResource(R.string.re_optimize_dex),
            message = stringResource(R.string.optimize_dex_after_system_update),
            // 「先不优化」不是危险操作，落在次级位而不是中性位
            secondaryLabel = stringResource(R.string.ignore),
            onSecondary = {
                dexDialogVisible = false
                // 忽略同样记录当前系统版本：本次更新不再提示，下次系统更新再提醒
                settings.set("current_os_version", pendingOsVersion)
            },
        )
    }

    if (showOptimizeDex) {
        RestartMenuUtils.OptimizeDexDialog(
            context,
            RestartMenuUtils.buildScopeMaps(
                context, context.resources.getStringArray(R.array.xposed_scope)
            ),
            confirmFirst = true,
        ) { showOptimizeDex = false }
    }

    if (showDonateList) {
        // 动作列表只维护一份数据，且用 key 而不是下标路由：
        // patreon 在非中文环境追加到末尾，用下标判断就得依赖列表长度，key 不随插入位置漂移。
        val donateItems = arrayListOf(
            ChoiceItem(key = "qq", title = stringResource(R.string.qq)),
            ChoiceItem(key = "wechat", title = stringResource(R.string.wechat)),
            ChoiceItem(key = "alipay", title = stringResource(R.string.alipay)),
        )
        // 非中文环境追加 patreon（恒为列表末位）
        if (!zh) {
            donateItems.add(ChoiceItem(key = "patreon", title = stringResource(R.string.patreon)))
        }
        ActionListDialog(
            // ActionListDialog 的 title 必填，用捐赠入口自己的文案补上
            title = stringResource(R.string.donate),
            items = donateItems,
            onDismiss = { showDonateList = false },
            onSelect = { item ->
                // 先关弹层再执行动作：路由可能紧接着打开另一个弹层，关闭必须排在它前面
                showDonateList = false
                when (item.key) {
                    "qq" -> showQrType = 0
                    "wechat" -> showQrType = 1
                    "alipay" -> showQrType = 2
                    "patreon" -> context.openUrl("https://www.patreon.com/LuckyTool")
                }
            },
            // 这里不造「取消」：showCancel = false 让整行动作区都不画
            showCancel = false,
        )
    }

    if (showQrType >= 0) {
        DonateUtils.DonateQRDialog(showQrType) { showQrType = -1 }
    }

    // 更新对话框由共用宿主渲染，主页只持有状态
    UpdateDialogHost(context, updateStage) { updateStage = it }
}

/**
 * 关于弹窗的正文：整段可长按（连续点击若干次解锁隐藏功能）。
 *
 * 文字控件按外观线取各自的组件库与配色：直接混用会在深色外观下取到不合适的正文色。
 * 点击故意留空动作：只为了让长按手势成立。
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun AboutDialogText(text: String, onLongClick: () -> Unit) {
    val longPressable = Modifier
        .fillMaxWidth()
        .combinedClickable(onClick = {}, onLongClick = onLongClick)
    // 正文样式与留白由弹窗样式位给：调用方只负责长按手势
    currentDialogStyle().BodyText(text = text, modifier = longPressable)
}

/**
 * 主页系统信息缓存：以 OTA 版本为键，OTA 未变化时复用上一次读取的字段，
 * 避免每次进入主页都重新走一遍 AIDL 调用。
 */
private object DeviceInfoCache {
    /**
     * 一次设备信息读取的快照。
     *
     * @property ota 读取时的 OTA 版本，用作缓存是否仍有效的键
     * @property entries 该次读取得到的设备信息条目
     */
    private data class Snapshot(val ota: String?, val entries: List<DeviceInfoEntry>)

    /** 最近一次写入的快照；volatile 保证其他线程能读到最新引用。 */
    @Volatile
    private var snapshot: Snapshot? = null

    /** 缓存中的设备信息条目；尚无缓存时为 null，页面拿它做首帧种子。 */
    val info: List<DeviceInfoEntry>? get() = snapshot?.entries

    /** 仅当缓存记录的 OTA 与当前一致时返回条目，否则返回 null 让调用方重新读取。 */
    fun get(otaVersion: String?): List<DeviceInfoEntry>? =
        snapshot?.takeIf { it.ota == otaVersion }?.entries

    /** 用当前 OTA 版本与条目覆盖缓存。 */
    fun put(otaVersion: String?, value: List<DeviceInfoEntry>) {
        snapshot = Snapshot(otaVersion, value)
    }
}