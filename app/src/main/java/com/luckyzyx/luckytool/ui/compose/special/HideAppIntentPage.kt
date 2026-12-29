@file:OptIn(ExperimentalMaterial3Api::class)

package com.luckyzyx.luckytool.ui.compose.special

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ResolveInfo
import android.util.ArraySet
import androidx.collection.ArrayMap
import androidx.collection.arrayMapOf
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyItemScope
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.graphics.drawable.toBitmap
import androidx.core.net.toUri
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.luckyzyx.luckytool.R
import com.luckyzyx.luckytool.data.AppInfo
import com.luckyzyx.luckytool.data.AppIntentInfo
import com.luckyzyx.luckytool.enums.IntentType
import com.luckyzyx.luckytool.ui.compose.components.AppFilterChip
import com.luckyzyx.luckytool.ui.compose.components.AppFilterChips
import com.luckyzyx.luckytool.ui.compose.components.AppFlatRows
import com.luckyzyx.luckytool.ui.compose.components.AppSearchBar
import com.luckyzyx.luckytool.ui.compose.components.AppListHead
import com.luckyzyx.luckytool.ui.compose.components.AppListHeadSpec
import com.luckyzyx.luckytool.ui.compose.components.DialogHost
import com.luckyzyx.luckytool.ui.compose.components.pageInset
import com.luckyzyx.luckytool.ui.compose.components.ScrollAppListToTopOnChange
import com.luckyzyx.luckytool.ui.compose.components.rememberAppListState
import com.luckyzyx.luckytool.ui.compose.components.rememberVisibleAppInfos
import com.luckyzyx.luckytool.ui.compose.components.ChoiceItem
import com.luckyzyx.luckytool.ui.compose.components.ConfirmDialog
import com.luckyzyx.luckytool.ui.compose.components.MultiChoiceDialog
import com.luckyzyx.luckytool.ui.compose.components.PrefGroup
import com.luckyzyx.luckytool.ui.compose.components.PrefRowSummary
import com.luckyzyx.luckytool.ui.compose.components.PrefRowTitle
import com.luckyzyx.luckytool.ui.compose.components.PrefSwitchRow
import com.luckyzyx.luckytool.ui.compose.components.AppListItem
import com.luckyzyx.luckytool.ui.compose.components.AppListLoadingContainer
import com.luckyzyx.luckytool.ui.compose.components.AppListRows
import com.luckyzyx.luckytool.ui.compose.components.AppRowIconSize
import com.luckyzyx.luckytool.ui.compose.components.currentPrefStyle
import com.luckyzyx.luckytool.ui.compose.PageAction
import com.luckyzyx.luckytool.ui.compose.PageSpec
import com.luckyzyx.luckytool.utils.appPrefs
import com.luckyzyx.luckytool.utils.IntentPrefs
import com.luckyzyx.luckytool.utils.IntentUtils
import com.luckyzyx.luckytool.utils.LogUtils
import com.luckyzyx.luckytool.utils.PackageUtils
import com.luckyzyx.luckytool.utils.PrefState
import com.luckyzyx.luckytool.utils.clearPrefs
import com.luckyzyx.luckytool.utils.getStringSet
import com.luckyzyx.luckytool.utils.safeOfNull
import com.luckyzyx.luckytool.utils.sendPrefsValue
import com.luckyzyx.luckytool.utils.toPrefsSafeSet
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json

/**
 * P4 特殊页：隐藏应用 Intent。
 * 使用 PageScreen 的 fullContent 全屏自定义渲染 + onRefresh 下拉刷新。
 *
 * 单文件承载：状态/加载/写值逻辑只有一份，渲染集中在 [HideAppIntentContent]——开关独占一张卡
 * （[PrefGroup] 内 [PrefSwitchRow]）、搜索 / 排序 / 筛选由 [AppListHead] 一次给出、
 * 应用行 [IntentAppRow] 与多选对话框 [IntentInfoSelectDialog]。
 * 批量操作（按 Intent 类型分别全选、清空全部）声明为 [PageAction] 进顶栏溢出菜单：
 * 它们作用于整份数据而非某一项，放进正文选项行会与单个开关混排。
 */
object HideAppIntentPage {

    /** 顶栏溢出菜单动作 key，页面在 `actionHandler` 里据此分派整页批量操作。 */
    const val ACTION_SELECT_SHARE = "select_all_share_intent"
    /** 顶栏溢出菜单动作 key：全选文本处理 Intent */
    const val ACTION_SELECT_TEXT = "select_all_text_intent"
    /** 顶栏溢出菜单动作 key：全选打开内容/文件 Intent */
    const val ACTION_SELECT_OPEN = "select_all_open_intent"
    /** 顶栏溢出菜单动作 key：全选浏览器链接 Intent */
    const val ACTION_SELECT_BROWSER = "select_all_browser_intent"
    /** 顶栏溢出菜单动作 key：清空全部隐藏配置 */
    const val ACTION_CLEAR_ALL = "clear_all_data"

    /** 页面规格：整页由 [HideAppIntentContent] 自渲染，批量操作进顶栏溢出菜单 */
    val spec = PageSpec(
        pageKey = "hide_app_intent",
        prefsName = IntentPrefs,
        packName = "",
        scopes = arrayOf(),
        restartEnabled = false,
        // 特殊页：整页由 fullContent 自渲染，入口可见性只看 isVisible + 作用域
        selfRendered = true,
        onRefresh = { hideAppIntentRefresh?.invoke() },
        fullContent = { _ -> HideAppIntentContent() },
        // 这 5 项都不设图标、不显示为顶栏按钮，只出现在溢出菜单里
        topActions = listOf(
            PageAction(ACTION_SELECT_SHARE, R.string.select_all_share_intent),
            PageAction(ACTION_SELECT_TEXT, R.string.select_all_text_intent),
            PageAction(ACTION_SELECT_OPEN, R.string.select_all_open_intent),
            PageAction(ACTION_SELECT_BROWSER, R.string.select_all_browser_intent),
            PageAction(ACTION_CLEAR_ALL, R.string.clear_all_data),
        ),
    ) { }
}

/** 多选对话框数据：packName + 类型组内全部条目 + 已启用预选 + 目标类型组 */
internal data class IntentDialogData(
    /** 目标应用包名 */
    val packName: String,
    /** 该类型组下全部可选 Intent 条目 */
    val appInfos: List<AppIntentInfo>,
    /** 当前已启用的条目，作为对话框初始选中项 */
    val enabled: List<AppIntentInfo>,
    /** 本次编辑覆盖的 Intent 类型组 */
    val types: Array<IntentType>,
)

/** 隐藏 Intent 功能总开关的 prefs 键（IntentPrefs） */
internal const val HIDE_APP_INTENT_ENABLE_KEY = "custom_config_app_intent_list"
/** 已启用隐藏的应用包名集合的 prefs 键（IntentPrefs） */
internal const val HIDE_APP_INTENT_ENABLED_LIST_KEY = "enable_app_hide_list"

/** dataChannel 键：整份 Intent 隐藏配置已批量写完，宿主进程收到后重读全部配置 */
private const val HIDE_APP_INTENT_RELOAD_KEY = "custom_config_app_intent_list_reload"

/** 批量写入时每个跨进程提交事务最多携带的包数：单个 Binder 事务有 1MB 上限，分批提交避免超限 */
private const val INTENT_WRITE_BATCH_PACKS = 32

/** 页面组合时注册的刷新加载器，供下拉刷新调用；离开组合后置空 */
internal var hideAppIntentRefresh: (suspend () -> Unit)? = null

/** 隐藏应用 Intent 页一次加载的结果：在 IO 线程构建，回到主线程后统一写入页面状态。 */
private class HideIntentLoadResult(
    /** 全量 Intent 类型，首次加载时用来初始化类型筛选 */
    val allTypes: ArraySet<IntentType>,
    /** Intent 条目到查询结果的映射，行内打开弹窗时取标签 */
    val resolveMap: ArrayMap<AppIntentInfo, ResolveInfo>,
    /** 全量可选 Intent 条目 */
    val intentInfos: ArrayList<AppIntentInfo>,
    /** 已启用的 Intent 条目 */
    val enabledInfos: ArrayList<AppIntentInfo>,
    /** 有可隐藏 Intent 的应用 */
    val appInfos: ArrayList<AppInfo>,
    /** 已启用的应用包名 */
    val enabledPacks: ArraySet<String>,
)

/** 一次批量写入的结果：受影响包写入后的全部条目，以及写入后的已启用应用包名集合 */
private class IntentWriteResult(
    /** 受影响包名到写入后该包全部 Intent 条目的映射（含保留的其它类型组条目） */
    val intentsByPack: Map<String, List<AppIntentInfo>>,
    /** 写入后的已启用应用包名集合 */
    val enabledPacks: ArraySet<String>,
)

/**
 * 批量写入 Intent 隐藏配置：读取一次 prefs 全量快照，对每个受影响包保留 [filte] 之外的
 * 已有条目并并入目标列表，再按 [INTENT_WRITE_BATCH_PACKS] 分批提交所有包键与启用包名集合
 * （单个 Binder 事务容量有限，整批塞进一次提交在应用或条目很多时可能超限），
 * 最后只发一条宿主通知让它重读配置。
 *
 * 内部包含跨进程 prefs 提交与广播，调用方须放在 IO 线程。快照读取失败时记日志并按空快照继续，
 * 与读取接口回落默认值的语义一致。
 */
private fun Context.writeIntentChanges(
    targets: Map<String, List<AppIntentInfo>>,
    filte: (AppIntentInfo) -> Boolean,
): IntentWriteResult {
    val prefs = appPrefs(IntentPrefs)
    val all: Map<String, *> = runCatching { prefs.all }.getOrElse {
        LogUtils.e("HideAppIntentPage", "writeIntentChanges", "read intent prefs failed: $it", true)
        emptyMap<String, Any?>()
    }
    // 快照里的集合值统一转成 Set<String>：类型不符或混入非字符串项时按字符串项保留
    fun snapshotSet(key: String): Set<String> =
        (all[key] as? Set<*>)?.filterIsInstance<String>()?.toSet().orEmpty()

    val enabledPacks = ArraySet(snapshotSet(HIDE_APP_INTENT_ENABLED_LIST_KEY))
    val resultByPack = LinkedHashMap<String, List<AppIntentInfo>>()
    // 每个包要写回的集合：null 表示该包已无条目、需要删除对应键
    val changes = targets.map { (packName, replace) ->
        // 先保留该包其它类型组的已存条目，再并入本次类型组的目标列表
        val merged = ArrayList<AppIntentInfo>()
        snapshotSet(packName).forEach { js ->
            val info = safeOfNull { Json.decodeFromString<AppIntentInfo>(js) } ?: return@forEach
            if (!filte(info)) merged.add(info)
        }
        merged.addAll(replace)
        resultByPack[packName] = merged

        if (merged.isEmpty()) {
            enabledPacks.remove(packName)
            packName to null
        } else {
            val encoded = merged.mapNotNull { safeOfNull { Json.encodeToString(it) } }
            enabledPacks.add(packName)
            packName to encoded.toSet().toPrefsSafeSet()
        }
    }
    val chunks = changes.chunked(INTENT_WRITE_BATCH_PACKS)
    chunks.forEachIndexed { index, chunk ->
        val editor = prefs.edit()
        chunk.forEach { (packName, values) ->
            if (values == null) editor.remove(packName)
            else editor.putStringSet(packName, values)
        }
        // 启用包名集合依赖整批计算出的最终结果，只在最后一批随事务一起提交
        if (index == chunks.lastIndex) {
            editor.putStringSet(HIDE_APP_INTENT_ENABLED_LIST_KEY, enabledPacks.toPrefsSafeSet())
        }
        if (!editor.commit()) {
            LogUtils.e("HideAppIntentPage", "writeIntentChanges", "commit intent prefs failed", true)
        }
    }
    // 配置全部落盘后再通知宿主重读整份配置：一条广播替代逐包双通知
    sendPrefsValue("android", HIDE_APP_INTENT_RELOAD_KEY, true)
    return IntentWriteResult(resultByPack, enabledPacks)
}

/** 把 Intent 类型映射为界面展示用的中文标签资源 */
@Composable
internal fun intentTypeLabel(type: IntentType): String = stringResource(
    when (type) {
        IntentType.SINGLE_SHARE -> R.string.intent_single_share
        IntentType.MULTI_SHARE -> R.string.intent_multi_share
        IntentType.PROCESS_TEXT -> R.string.intent_long_press_text
        IntentType.CONTENT -> R.string.intent_open_content
        IntentType.FILE -> R.string.intent_open_file
        IntentType.HTTP_LINK -> R.string.intent_http_link
        IntentType.HTTPS_LINK -> R.string.intent_https_link
        IntentType.UNKNOWN -> R.string.default_
    }
)

/**
 * 页面渲染体：状态/加载逻辑唯一一份，渲染集中在此：
 * 顶部开关独占一张卡（[PrefGroup] 内 [PrefSwitchRow]，批量操作已移回顶栏溢出菜单）、
 * 列表头 [AppListHead]（搜索 / 排序 / 类型筛选）、列表容器 [AppListRows] 与行、
 * 清空对话框、多选对话框。
 */
@Composable
internal fun LazyItemScope.HideAppIntentContent() {
    val context = LocalContext.current
    val pm = context.packageManager
    val packageUtils = remember { PackageUtils(pm) }
    val scope = rememberCoroutineScope()
    /** 批量写入互斥锁：多次批量/单应用写入排队执行，避免并发读到旧快照互相覆盖 */
    val writeMutex = remember { Mutex() }
    val listState = rememberAppListState()
    val appListScrollState = rememberLazyListState()

    var showSystemApps by remember { mutableStateOf(true) }
    var intentFilter by remember { mutableStateOf(ArraySet<IntentType>()) }
    var loading by remember { mutableStateOf(false) }

    var allResolveInfoMap by remember { mutableStateOf(ArrayMap<AppIntentInfo, ResolveInfo>()) }
    // 基线：查询结果与已启用集合的全量（所有类型、含系统应用）。筛选与排序只在内存里从基线派生，
    // 这样切筛选项时不必重新查询 Intent，页面不会被加载罩顶替一次。
    var baseAppInfos by remember { mutableStateOf(ArrayList<AppInfo>()) }
    var baseIntentInfos by remember { mutableStateOf(ArrayList<AppIntentInfo>()) }
    var baseEnabledInfos by remember { mutableStateOf(ArrayList<AppIntentInfo>()) }
    var baseEnabledPacks by remember { mutableStateOf(ArraySet<String>()) }
    var showClearDialog by remember { mutableStateOf(false) }
    var selectDialog by remember { mutableStateOf<IntentDialogData?>(null) }
    // 数据刷新版本：加载 / 下拉刷新完成后递增，驱动「已启用在前」的排序快照重建；
    // 在弹窗里选择 Intent 只改实时启用集合、不动它，行因此不会跳到顶部
    var refreshVersion by remember { mutableIntStateOf(0) }
    // 类型筛选：一个类型都没选时按「不过滤」处理，与加载时的默认行为一致
    val noTypeFilter = intentFilter.isEmpty()
    val visibleIntents = remember(baseIntentInfos, intentFilter) {
        if (noTypeFilter) ArrayList(baseIntentInfos)
        else ArrayList(baseIntentInfos.filter { intentFilter.contains(it.type) })
    }
    val visibleEnabled = remember(baseEnabledInfos, intentFilter) {
        if (noTypeFilter) ArrayList(baseEnabledInfos)
        else ArrayList(baseEnabledInfos.filter { intentFilter.contains(it.type) })
    }
    // 按包名分组后的行内数据：行里 O(1) 取自己那份，重排时不逐行扫全量 Intent
    val intentByPack = remember(visibleIntents) { visibleIntents.groupBy { it.packName } }
    val enabledByPack = remember(visibleEnabled) { visibleEnabled.groupBy { it.packName } }

    // 可见列表从基线派生：系统应用开关与类型筛选决定留下哪些应用，
    // 排序与搜索词只改顺序和可见性——都不重新查询应用与 Intent，也就不会闪一次加载罩
    val keptAppInfos = remember(
        baseAppInfos,
        baseEnabledPacks,
        visibleIntents,
        showSystemApps,
        noTypeFilter,
    ) {
        val matched = visibleIntents.mapTo(ArraySet<String>()) { it.packName }
        // 已启用的应用在当前类型下没有条目也照旧列出，只有未启用的应用按筛选隐藏
        baseAppInfos.filter { info ->
            (showSystemApps || !info.isSystem) &&
                (noTypeFilter || info.packageName in matched || info.packageName in baseEnabledPacks)
        }
    }
    // 排序快照只在数据刷新或改排序条件时重建，弹窗里改启用集合不会让列表重排
    val visibleApps = rememberVisibleAppInfos(
        keptAppInfos,
        baseEnabledPacks,
        listState,
        refreshVersion,
    )

    /**
     * 启动一次后台批量写入：把 [targets] 里每个包在 [types] 类型组下的条目整体替换为目标列表，
     * 其余类型组的已存条目保持不变；并整体更新已启用应用包名集合。
     * 写盘与宿主通知都在 IO 线程完成，回到主线程后一次性更新两份基线状态，界面不阻塞。
     */
    fun applyIntentChanges(targets: Map<String, List<AppIntentInfo>>, vararg types: IntentType) {
        if (targets.isEmpty()) return
        val filte = IntentUtils.getIntentFilter(*types)
        scope.launch {
            writeMutex.withLock {
                try {
                    val result = withContext(Dispatchers.IO) {
                        context.applicationContext.writeIntentChanges(targets, filte)
                    }
                    // 整批写完只替换一次状态：按受影响包剔除旧条目再并回最终条目，结果与逐包写回一致
                    val nextEnabled = ArrayList(baseEnabledInfos)
                    nextEnabled.removeIf { it.packName in result.intentsByPack }
                    result.intentsByPack.values.forEach { nextEnabled.addAll(it) }
                    baseEnabledInfos = nextEnabled
                    baseEnabledPacks = ArraySet(result.enabledPacks)
                } catch (e: Exception) {
                    LogUtils.e(
                        "HideAppIntentPage", "applyIntentChanges",
                        "write intent changes failed: $e", true
                    )
                }
            }
        }
    }

    /** 对当前可见列表中匹配给定类型的应用执行全选/全不选：已全部启用则清空，否则按可见条目写入 */
    fun selectAllInfos(vararg type: IntentType) {
        val filte = IntentUtils.getIntentFilter(*type)
        val allIntents = visibleIntents.filter(filte)
        val enabledIntents = visibleEnabled.filter(filte)
        val isAll = allIntents.size == enabledIntents.size
        // 一次按包名分组，避免逐包重复过滤全量条目；已全部启用时每个受影响包的目标都是空列表
        val grouped = allIntents.groupBy { it.packName }
        val targets: Map<String, List<AppIntentInfo>> =
            if (isAll) grouped.keys.associateWith { emptyList() } else grouped
        applyIntentChanges(targets, *type)
    }

    /** 打开某应用、某类型组的多选对话框，预选数据来自当前已启用条目 */
    fun openSelectDialog(
        packName: String,
        allIntent: List<AppIntentInfo>,
        enabled: List<AppIntentInfo>,
        types: Array<IntentType>,
    ) {
        selectDialog = IntentDialogData(packName, allIntent, enabled, types)
    }

    /** 在 IO 线程枚举各类型 Intent 的解析结果、读取已启用配置，重建页面全部基线状态；失败只记日志并结束加载态 */
    suspend fun reload() {
        loading = true
        listState.query = ""
        try {
            // IO 线程只收集数据，状态统一回到主线程写入：排序快照与数据基线总是同一次刷新的结果
            val loaded = withContext(Dispatchers.IO) {
                val allIntentFilter = arrayMapOf(
                    IntentType.SINGLE_SHARE to Intent(Intent.ACTION_SEND),
                    IntentType.MULTI_SHARE to Intent(Intent.ACTION_SEND_MULTIPLE),
                    IntentType.PROCESS_TEXT to Intent(Intent.ACTION_PROCESS_TEXT),
                    IntentType.CONTENT to Intent().setDataAndType("content://".toUri(), "*/*"),
                    IntentType.FILE to Intent().setDataAndType("file://".toUri(), "*/*"),
                    IntentType.HTTP_LINK to Intent().setDataAndType("http://".toUri(), "*/*"),
                    IntentType.HTTPS_LINK to Intent().setDataAndType("https://".toUri(), "*/*"),
                ).onEach {
                    if (it.value.action == null) it.value.setAction(Intent.ACTION_VIEW)
                    if (it.value.data == null) it.value.setType("*/*")
                    it.value.putExtra("result_origin_data", true)
                }

                val existIntentApps = ArraySet<String>()
                val intentInfos = ArrayList<AppIntentInfo>()
                val resolveMap = ArrayMap<AppIntentInfo, ResolveInfo>()
                allIntentFilter.forEach { (type, intent) ->
                    packageUtils.queryIntentActivities(intent, PackageManager.MATCH_ALL)
                        .onEach {
                            existIntentApps.add(it.activityInfo.packageName)
                            // 上方 onEach 已保证 action 非空，这里用 orEmpty 兜底避免运行期 NPE
                            val info = AppIntentInfo(
                                it.loadLabel(pm).toString(), it.activityInfo.packageName,
                                intent.action.orEmpty(), it.activityInfo.name, type
                            )
                            intentInfos.add(info)
                            resolveMap[info] = it
                        }
                }

                val enabledApps =
                    context.getStringSet(IntentPrefs, HIDE_APP_INTENT_ENABLED_LIST_KEY, ArraySet())

                val appInfos = ArrayList<AppInfo>()
                val enabledInfos = ArrayList<AppIntentInfo>()
                existIntentApps.forEach { packName ->
                    val info = packageUtils.getInstalledAppInfo(packName, 0)
                        ?: return@forEach
                    appInfos.add(info)

                    context.getStringSet(IntentPrefs, packName, ArraySet()).forEach { js ->
                        val i = safeOfNull { Json.decodeFromString<AppIntentInfo>(js) }
                            ?: return@forEach
                        val find = intentInfos.find {
                            it.action == i.action && it.type == i.type &&
                                it.packName == packName && it.activity == i.activity
                        }
                        if (find != null) enabledInfos.add(find)
                    }
                }
                // 基线只放全量：所有类型、含系统应用。系统应用开关与类型筛选都由下方派生值处理，
                // 这样切筛选项不必再走一次查询
                HideIntentLoadResult(
                    allTypes = ArraySet(allIntentFilter.map { it.key }),
                    resolveMap = resolveMap,
                    intentInfos = intentInfos,
                    enabledInfos = enabledInfos,
                    appInfos = appInfos,
                    enabledPacks = ArraySet(enabledApps),
                )
            }
            if (intentFilter.isEmpty()) intentFilter = loaded.allTypes
            allResolveInfoMap = loaded.resolveMap
            baseIntentInfos = loaded.intentInfos
            baseEnabledInfos = loaded.enabledInfos
            baseAppInfos = loaded.appInfos
            baseEnabledPacks = loaded.enabledPacks
            refreshVersion++
        } catch (e: Exception) {
            LogUtils.e("HideAppIntentPage", "reload", "reload intent list failed: $e", true)
        } finally {
            loading = false
        }
    }

    /**
     * 切换类型筛选。与页面其余状态写入一致：先拷贝再整体赋值，
     * 就地改 `intentFilter` 会被 MutableState 的结构相等策略判为「值没变」，筛选片点了不刷新。
     */
    fun setFilterTypes(types: Array<IntentType>, enabled: Boolean) {
        val next = ArraySet(intentFilter)
        if (enabled) next.addAll(types.toList()) else next.removeAll(types.toList())
        intentFilter = next
    }

    hideAppIntentRefresh = { reload() }

    // 批量操作在顶栏溢出菜单里触发（见 [HideAppIntentPage.topActions]），事件期回调到页面状态
    HideAppIntentPage.spec.actionHandler = { key ->
        when (key) {
            HideAppIntentPage.ACTION_SELECT_SHARE -> {
                selectAllInfos(IntentType.SINGLE_SHARE, IntentType.MULTI_SHARE)
            }

            HideAppIntentPage.ACTION_SELECT_TEXT -> selectAllInfos(IntentType.PROCESS_TEXT)
            HideAppIntentPage.ACTION_SELECT_OPEN -> {
                selectAllInfos(IntentType.CONTENT, IntentType.FILE)
            }

            HideAppIntentPage.ACTION_SELECT_BROWSER -> {
                selectAllInfos(IntentType.HTTP_LINK, IntentType.HTTPS_LINK)
            }

            HideAppIntentPage.ACTION_CLEAR_ALL -> showClearDialog = true
        }
    }

    LaunchedEffect(Unit) {
        if (baseAppInfos.isEmpty() || visibleIntents.isEmpty()) reload()
    }


    AppListLoadingContainer(
        // 已有数据时刷新不再顶替列表：下拉刷新只出刷新指示器，列表与滚动位置都留在原处
        visible = loading && baseAppInfos.isEmpty(),
        modifier = Modifier.fillParentMaxHeight(),
    ) {
        Column(modifier = Modifier.fillParentMaxHeight()) {
            // 开关卡的水平内缩由 PrefGroup 按外观线统一给，与下方搜索框、列表保持同一左右边界
            // 本页的偏好文件（IntentPrefs）：分组体只用展示行，也要一个 state 承接行 API
            val prefsState = remember { PrefState.of(context.applicationContext, IntentPrefs) }
            PrefGroup(state = prefsState) {
                custom {
                    // 开关值走 PrefState 的可观察流：写入后监听器回流刷新状态，开关当场跟随重画；
                    // 直接读 prefs 不是 Compose 状态，点了不会触发重组，只能重进页面才看到新值
                    val intentEnabled by prefsState.booleanFlow(
                        HIDE_APP_INTENT_ENABLE_KEY,
                        false,
                    ).collectAsStateWithLifecycle()
                    PrefSwitchRow(
                        title = stringResource(R.string.custom_config_app_intent_list),
                        checked = intentEnabled,
                        onCheckedChange = { v ->
                            // 先落盘（提交后由 PrefState 回流刷新开关），再通知 system 进程同步该开关
                            prefsState.set(HIDE_APP_INTENT_ENABLE_KEY, v)
                            context.sendPrefsValue("system", HIDE_APP_INTENT_ENABLE_KEY, v)
                        },
                    )
                }
            }
            AppListHead(
                state = listState,
                // 开关是这一组的标题行：与搜索条只隔一档，分组间距留给下面列表
                modifier = Modifier.pageInset().padding(top = AppListHeadSpec.CardToFieldGap),
                enabled = !loading,
                filterContent = {
                    // 筛选项标签由调用方提供，承载控件与排布交给引擎
                    AppFilterChips(
                        chips = listOf(
                            AppFilterChip(
                                label = stringResource(R.string.appinfo_system_app),
                                selected = showSystemApps,
                                onClick = { showSystemApps = !showSystemApps },
                            ),
                            AppFilterChip(
                                label = stringResource(R.string.intent_share),
                                selected = intentFilter.contains(IntentType.SINGLE_SHARE),
                                onClick = {
                                    setFilterTypes(
                                        arrayOf(IntentType.SINGLE_SHARE, IntentType.MULTI_SHARE),
                                        !intentFilter.contains(IntentType.SINGLE_SHARE),
                                    )
                                },
                            ),
                            AppFilterChip(
                                label = stringResource(R.string.intent_text),
                                selected = intentFilter.contains(IntentType.PROCESS_TEXT),
                                onClick = {
                                    setFilterTypes(
                                        arrayOf(IntentType.PROCESS_TEXT),
                                        !intentFilter.contains(IntentType.PROCESS_TEXT),
                                    )
                                },
                            ),
                            AppFilterChip(
                                label = stringResource(R.string.intent_open),
                                selected = intentFilter.contains(IntentType.CONTENT),
                                onClick = {
                                    setFilterTypes(
                                        arrayOf(IntentType.CONTENT, IntentType.FILE),
                                        !intentFilter.contains(IntentType.CONTENT),
                                    )
                                },
                            ),
                            AppFilterChip(
                                label = stringResource(R.string.intent_browser),
                                selected = intentFilter.contains(IntentType.HTTP_LINK),
                                onClick = {
                                    setFilterTypes(
                                        arrayOf(IntentType.HTTP_LINK, IntentType.HTTPS_LINK),
                                        !intentFilter.contains(IntentType.HTTP_LINK),
                                    )
                                },
                            ),
                        ),
                    )
                },
            )
            Spacer(Modifier.height(AppListHeadSpec.HeadToListGap))
            ScrollAppListToTopOnChange(
                appListScrollState,
                listState.sortMode,
                listState.reverse,
                listState.query,
                showSystemApps,
                intentFilter,
                refreshVersion,
            )
            AppListRows(visibleApps, appListScrollState, Modifier.weight(1f)) { _, info ->
                IntentAppRow(
                    info = info,
                    intentByPack = intentByPack,
                    enabledByPack = enabledByPack,
                    onOpenDialog = ::openSelectDialog,
                )
            }
        }
    }

    DialogHost(visible = showClearDialog) {
        // 清空会移除本页全部隐藏配置且不可恢复，弹窗需写明操作范围与后果
        ConfirmDialog(
            title = stringResource(R.string.clear_all_data),
            message = stringResource(R.string.clear_intent_app_data_message),
            onConfirm = {
                showClearDialog = false
                context.clearPrefs(IntentPrefs)
                scope.launch {
                    runCatching { reload() }.onFailure {
                        LogUtils.e("HideAppIntentPage", "clearAll", "reload after clear failed: $it", true)
                    }
                }
            },
            onDismiss = { showClearDialog = false },
        )
    }

    DialogHost(request = selectDialog) { data ->
        IntentInfoSelectDialog(
            data = data,
            resolveMap = allResolveInfoMap.filterKeys { it.packName == data.packName },
            onDismiss = { selectDialog = null },
            onConfirm = { list ->
                selectDialog = null
                applyIntentChanges(mapOf(data.packName to list), *data.types)
            },
        )
    }

}

/**
 * 应用行：图标 + 应用名 + 包名 + 四组类型计数按钮。
 * 每组类型 (share/text/open/browser) 各自回调
 * `(packName, 全部条目, 已启用条目, 类型组)`。
 *
 * 行内文字走行层原语，两条线共用一份排版；卡片载体交给样式位的 Container：COUI 线的卡片底色
 * 由 [AppListRows] 分出的分段卡片给出，样式位只排纵向内容；material 线的分段卡片只提供形状，
 * 由样式位补一块卡片表面，否则计数行会露在页面背景上。
 */
@Composable
internal fun IntentAppRow(
    info: AppInfo,
    intentByPack: Map<String, List<AppIntentInfo>>,
    enabledByPack: Map<String, List<AppIntentInfo>>,
    onOpenDialog: (String, List<AppIntentInfo>, List<AppIntentInfo>, Array<IntentType>) -> Unit,
) {
    // 分组表由页面在派生可见集合时一次建好，行里只取自己那一份，重排时不再逐行扫全量 Intent
    val intentInfo = intentByPack[info.packageName] ?: emptyList()
    val enabledInfo = enabledByPack[info.packageName] ?: emptyList()

    val body: @Composable () -> Unit = {
        Column {
            AppListItem(
                iconSize = AppRowIconSize,
                headlineContent = { PrefRowTitle(info.name) },
                supportingContent = { PrefRowSummary(info.packageName) },
                leadingContent = {
                    info.icon?.let { d ->
                        Image(
                            remember(info) { d.toBitmap().asImageBitmap() },
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.size(AppRowIconSize),
                        )
                    }
                },
            )
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 4.dp),
            ) {
                IntentTypeChips(intentInfo, enabledInfo, onOpenDialog, info.packageName)
            }
        }
    }
    currentPrefStyle().Container(Modifier.fillMaxWidth()) { body() }
}

/** 行内四组类型计数按钮（share/text/open/browser） */
@Composable
private fun RowScope.IntentTypeChips(
    intentInfo: List<AppIntentInfo>,
    enabledInfo: List<AppIntentInfo>,
    onOpenDialog: (String, List<AppIntentInfo>, List<AppIntentInfo>, Array<IntentType>) -> Unit,
    packName: String,
) {
    val shareAll = intentInfo.filter(ShareTypesFilter)
    val shareEnabled = enabledInfo.filter(ShareTypesFilter)
    IntentCountChip(shareAll, shareEnabled) {
        onOpenDialog(packName, shareAll, shareEnabled, ShareTypes)
    }
    val textAll = intentInfo.filter(TextTypesFilter)
    val textEnabled = enabledInfo.filter(TextTypesFilter)
    IntentCountChip(textAll, textEnabled) {
        onOpenDialog(packName, textAll, textEnabled, TextTypes)
    }
    val openAll = intentInfo.filter(OpenTypesFilter)
    val openEnabled = enabledInfo.filter(OpenTypesFilter)
    IntentCountChip(openAll, openEnabled) {
        onOpenDialog(packName, openAll, openEnabled, OpenTypes)
    }
    val browserAll = intentInfo.filter(BrowserTypesFilter)
    val browserEnabled = enabledInfo.filter(BrowserTypesFilter)
    IntentCountChip(browserAll, browserEnabled) {
        onOpenDialog(packName, browserAll, browserEnabled, BrowserTypes)
    }
}

// 四组类型的定义与过滤器只在类加载时建一次：它们是纯判定，没必要每行每次重组都重建
/** 分享类 Intent 类型组：单条分享与多条分享 */
private val ShareTypes = arrayOf(IntentType.SINGLE_SHARE, IntentType.MULTI_SHARE)
/** 文本类 Intent 类型组：长按文本处理 */
private val TextTypes = arrayOf(IntentType.PROCESS_TEXT)
/** 打开类 Intent 类型组：内容 URI 与文件 URI */
private val OpenTypes = arrayOf(IntentType.CONTENT, IntentType.FILE)
/** 浏览器类 Intent 类型组：HTTP 与 HTTPS 链接 */
private val BrowserTypes = arrayOf(IntentType.HTTP_LINK, IntentType.HTTPS_LINK)
/** 分享类条目过滤器，供行内计数与批量操作复用 */
private val ShareTypesFilter = IntentUtils.getIntentFilter(*ShareTypes)
/** 文本类条目过滤器 */
private val TextTypesFilter = IntentUtils.getIntentFilter(*TextTypes)
/** 打开类条目过滤器 */
private val OpenTypesFilter = IntentUtils.getIntentFilter(*OpenTypes)
/** 浏览器类条目过滤器 */
private val BrowserTypesFilter = IntentUtils.getIntentFilter(*BrowserTypes)

/** 行内计数按钮：text = 已启用/全部，无条目时不可点 */
@Composable
private fun RowScope.IntentCountChip(
    allIntent: List<AppIntentInfo>,
    enabled: List<AppIntentInfo>,
    onClick: () -> Unit,
) {
    // 两条线的计数文案一致，承载控件与字级排版由样式位给，调用点只管内容与回调
    val countText = "${enabled.size}/${allIntent.size}"
    currentPrefStyle().SuggestionChip(
        label = countText,
        onClick = onClick,
        modifier = Modifier.weight(1f),
        enabled = allIntent.isNotEmpty(),
    )
}

/**
 * 多选 Intent 对话框：已启用项置顶预选、按 label/activity 过滤、单个按钮切换全选/取消全选，
 * confirm 回传 ArrayList(selected)（对话框内临时态，取消不落盘）。
 *
 * 行渲染、全选/计数行与按钮行统一交给 MultiChoiceDialog，
 * 行首不单独渲染应用图标，信息由 title/summary 承担。
 */
@Composable
internal fun IntentInfoSelectDialog(
    data: IntentDialogData,
    resolveMap: Map<AppIntentInfo, ResolveInfo>,
    onDismiss: () -> Unit,
    onConfirm: (ArrayList<AppIntentInfo>) -> Unit,
) {
    val context = LocalContext.current
    val pm = context.packageManager
    var query by remember(data) { mutableStateOf("") }
    // 已启用项置顶；过滤只在它上面收缩，所以已启用项之间的相对顺序保持不变
    val ordered = remember(data) {
        ArrayList<AppIntentInfo>().apply {
            addAll(data.appInfos.filter { it !in data.enabled })
            addAll(0, data.appInfos.filter { it in data.enabled })
        }
    }
    val filtered = if (query.isBlank()) {
        ordered
    } else {
        ordered.filter { info ->
            val ri = resolveMap[info]
            ri != null && (
                ri.loadLabel(pm).contains(query) ||
                    ri.activityInfo.name.lowercase().contains(query)
                )
        }
    }
    val items = filtered.map { info ->
        ChoiceItem(
            key = info.choiceKey(),
            title = "${resolveMap[info]?.loadLabel(pm) ?: info.name} " + intentTypeLabel(info.type),
            summary = info.activity,
        )
    }
    MultiChoiceDialog(
        title = stringResource(R.string.custom_config_app_intent_list),
        items = items,
        selectedKeys = remember(data) { data.enabled.map { it.choiceKey() }.toSet() },
        onDismiss = onDismiss,
        onConfirm = { keys ->
            // 回传顺序沿用已启用项置顶的稳定顺序，不让 set 的迭代顺序决定落盘内容
            onConfirm(ArrayList(ordered.filter { it.choiceKey() in keys }))
        },
        header = { IntentQueryField(query = query, onQueryChange = { query = it }) },
        showSelectAll = true,
    )
}

/** 行 key（也是 confirm 回传时还原对象的索引）：沿用旧的 action|type|activity 组合 */
private fun AppIntentInfo.choiceKey(): String = "$action|$type|$activity"

/** 对话框内搜索框：沿用应用列表页与应用选择器的内联搜索条，调用点的 header 只保留这一次调用。 */
@Composable
private fun IntentQueryField(query: String, onQueryChange: (String) -> Unit) {
    // 对话框正文没有卡片底：切到无卡片行组，让搜索条取弹层内的中性半透明底色
    AppFlatRows {
        AppSearchBar(
            query = query,
            onQueryChange = onQueryChange,
            placeholder = stringResource(R.string.activity_search_hint),
        )
    }
}