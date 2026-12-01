@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package com.luckyzyx.luckytool.ui.compose.special

import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ResolveInfo
import android.util.ArraySet
import androidx.collection.ArrayMap
import androidx.collection.arrayMapOf
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyItemScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.graphics.drawable.toBitmap
import androidx.core.net.toUri
import com.luckyzyx.luckytool.R
import com.luckyzyx.luckytool.data.AppInfo
import com.luckyzyx.luckytool.data.AppIntentInfo
import com.luckyzyx.luckytool.enums.IntentType
import com.luckyzyx.luckytool.ui.compose.components.AppListHeadSpec
import com.luckyzyx.luckytool.ui.compose.components.AppSearchBar
import com.luckyzyx.luckytool.ui.compose.components.AppSortFilterPanel
import com.luckyzyx.luckytool.ui.compose.components.pageInset
import com.luckyzyx.luckytool.ui.compose.components.AppSearchPlaceholder
import com.luckyzyx.luckytool.ui.compose.components.ChoiceItem
import com.luckyzyx.luckytool.ui.compose.components.MultiChoiceDialog
import com.luckyzyx.luckytool.ui.compose.components.PrefGroup
import com.luckyzyx.luckytool.ui.compose.components.PrefRowSummary
import com.luckyzyx.luckytool.ui.compose.components.PrefRowTitle
import com.luckyzyx.luckytool.ui.compose.components.PrefSwitchRow
import com.luckyzyx.luckytool.ui.compose.components.AppItem
import com.luckyzyx.luckytool.ui.compose.components.AppListItem
import com.luckyzyx.luckytool.ui.compose.components.currentDialogStyle
import com.luckyzyx.luckytool.ui.compose.components.currentPrefStyle
import com.luckyzyx.luckytool.ui.compose.PageAction
import com.luckyzyx.luckytool.ui.compose.PageSpec
import com.luckyzyx.luckytool.ui.compose.components.currentUiStyle
import com.luckyzyx.luckytool.utils.IntentPrefs
import com.luckyzyx.luckytool.utils.IntentUtils
import com.luckyzyx.luckytool.utils.PackageUtils
import com.luckyzyx.luckytool.utils.PrefState
import com.luckyzyx.luckytool.utils.clearPrefs
import com.luckyzyx.luckytool.utils.getBoolean
import com.luckyzyx.luckytool.utils.getStringSet
import com.luckyzyx.luckytool.utils.putBoolean
import com.luckyzyx.luckytool.utils.putStringSet
import com.luckyzyx.luckytool.utils.removeKey
import com.luckyzyx.luckytool.utils.safeOfNull
import com.luckyzyx.luckytool.utils.sendPrefsValue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json

/**
 * P4 特殊页：隐藏应用 Intent。
 * 使用 PageScreen 的 fullContent 全屏自定义渲染 + onRefresh 下拉刷新。
 *
 * 单文件承载：状态/加载/写值逻辑只有一份，渲染集中在 [HideAppIntentContent]——开关独占一张卡
 * （[PrefGroup] 内 [PrefSwitchRow]）、搜索框复用 [AppSearchField]、
 * 应用行 [IntentAppRow] 与多选对话框 [IntentInfoSelectDialog]。
 * 批量操作（按 Intent 类型分别全选、清空全部）声明为 [PageAction] 进顶栏溢出菜单：
 * 它们作用于整份数据而非某一项，放进正文选项行会与单个开关混排。
 */
object HideAppIntentPage {

    /** 顶栏溢出菜单动作 key，页面在 `actionHandler` 里据此分派整页批量操作。 */
    const val ACTION_SELECT_SHARE = "select_all_share_intent"
    const val ACTION_SELECT_TEXT = "select_all_text_intent"
    const val ACTION_SELECT_OPEN = "select_all_open_intent"
    const val ACTION_SELECT_BROWSER = "select_all_browser_intent"
    const val ACTION_CLEAR_ALL = "clear_all_data"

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
    val packName: String,
    val appInfos: List<AppIntentInfo>,
    val enabled: List<AppIntentInfo>,
    val types: Array<IntentType>,
)

internal const val HIDE_APP_INTENT_ENABLE_KEY = "custom_config_app_intent_list"
internal const val HIDE_APP_INTENT_ENABLED_LIST_KEY = "enable_app_hide_list"

internal var hideAppIntentRefresh: (suspend () -> Unit)? = null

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
 * 搜索框 [AppSearchField]，列表容器与行、清空对话框、多选对话框、排序过滤弹层。
 */
@Composable
internal fun LazyItemScope.HideAppIntentContent() {
    val context = LocalContext.current
    val pm = context.packageManager
    val packageUtils = remember { PackageUtils(pm) }
    val scope = rememberCoroutineScope()
    val appListState = rememberLazyListState()

    var isReverse by remember { mutableStateOf(false) }
    var sortMode by remember { mutableIntStateOf(0) }
    var showSystemApps by remember { mutableStateOf(true) }
    var intentFilter by remember { mutableStateOf(ArraySet<IntentType>()) }
    var query by remember { mutableStateOf("") }
    var loading by remember { mutableStateOf(false) }

    var allAppInfos by remember { mutableStateOf(ArrayList<AppInfo>()) }
    var filterAppInfos by remember { mutableStateOf(ArrayList<AppInfo>()) }
    var allResolveInfoMap by remember { mutableStateOf(ArrayMap<AppIntentInfo, ResolveInfo>()) }
    var allIntentInfos by remember { mutableStateOf(ArrayList<AppIntentInfo>()) }
    var allEnabledInfos by remember { mutableStateOf(ArrayList<AppIntentInfo>()) }
    // 基线：查询结果与已启用集合的全量（所有类型、含系统应用）。筛选与排序只在内存里从基线派生，
    // 这样切筛选项时不必重新查询 Intent，页面不会被加载罩顶替一次。
    var baseAppInfos by remember { mutableStateOf(ArrayList<AppInfo>()) }
    var baseIntentInfos by remember { mutableStateOf(ArrayList<AppIntentInfo>()) }
    var baseEnabledInfos by remember { mutableStateOf(ArrayList<AppIntentInfo>()) }
    var baseEnabledPacks by remember { mutableStateOf(ArraySet<String>()) }
    // 按包名分组后的行内数据：行里 O(1) 取自己那份，重排时不逐行扫全量 Intent
    var intentByPack by remember { mutableStateOf(mapOf<String, List<AppIntentInfo>>()) }
    var enabledByPack by remember { mutableStateOf(mapOf<String, List<AppIntentInfo>>()) }

    val showSortSheet = remember { mutableStateOf(false) }
    var showClearDialog by remember { mutableStateOf(false) }
    var selectDialog by remember { mutableStateOf<IntentDialogData?>(null) }

    fun applyQuery(q: String): ArrayList<AppInfo> =
        if (q.isBlank()) allAppInfos
        else ArrayList(
            allAppInfos.filter {
                it.name.contains(q) || it.packageName.lowercase().contains(q)
            }
        )

    /**
     * 从基线派生可见集合：类型筛选、系统应用开关、排序与搜索词全部在内存里算。
     *
     * 写入点（切筛选项、换排序、保存某个应用的条目）都只改基线或开关，然后调它重算一次，
     * 因此不会重新查询应用与 Intent，页面不会闪一次加载罩。
     */
    fun applyFilters() {
        val types = intentFilter
        // 一个类型都没选时按「不过滤」处理，与加载时的默认行为一致
        val visibleIntents = if (types.isEmpty()) ArrayList(baseIntentInfos)
        else ArrayList(baseIntentInfos.filter { types.contains(it.type) })
        val visibleEnabled = if (types.isEmpty()) ArrayList(baseEnabledInfos)
        else ArrayList(baseEnabledInfos.filter { types.contains(it.type) })
        val matched = visibleIntents.mapTo(ArraySet<String>()) { it.packName }
        // 已启用的应用在当前类型下没有条目也照旧列出，只有未启用的应用按筛选隐藏
        val keep = baseAppInfos.filter { info ->
            (showSystemApps || !info.isSystem) &&
                (types.isEmpty() || info.packageName in matched || info.packageName in baseEnabledPacks)
        }
        // 先整体赋值可见集合，行内的分组表与列表都从同一份派生，避免两次重组看到的集合不一致
        intentByPack = visibleIntents.groupBy { it.packName }
        enabledByPack = visibleEnabled.groupBy { it.packName }
        allIntentInfos = visibleIntents
        allEnabledInfos = visibleEnabled
        allAppInfos = sortedAppInfos(keep, baseEnabledPacks, sortMode, isReverse)
        filterAppInfos = applyQuery(query)
    }

    fun bump() = applyFilters()

    // 排序方式/方向只改顺序：重排内存里的列表，不重新查询应用与 Intent，搜索词与筛选都留在原处
    fun resort() = applyFilters()

    fun saveAppIntentList(
        packName: String, list: ArrayList<AppIntentInfo>, vararg types: IntentType
    ) {
        val filte = IntentUtils.getIntentFilter(*types)
        val appIntents = ArrayList<AppIntentInfo>().apply {
            context.getStringSet(IntentPrefs, packName, ArraySet()).forEach { js ->
                val info = safeOfNull { Json.decodeFromString<AppIntentInfo>(js) }
                    ?: return@forEach
                add(info)
            }
        }
        appIntents.removeIf(filte)
        if (list.isNotEmpty()) appIntents.addAll(list)

        // 先拷贝再改、最后整体赋值：就地改状态当前持有的集合后赋一个内容相等的副本，
        // MutableState 会判定「值没变」而丢弃写入，表现为点了没反应、重开页面才刷新。
        // 这里只改基线，可见集合由调用点在批量写完之后的 [bump] 统一派生一次，
        // 批量操作（[selectAllInfos]）逐包写入时就不会反复重算整张列表。
        val nextEnabled = ArrayList(baseEnabledInfos)
        nextEnabled.removeIf { it.packName == packName }
        nextEnabled.addAll(appIntents)
        baseEnabledInfos = nextEnabled

        if (appIntents.isEmpty()) {
            context.removeKey(IntentPrefs, packName)
        } else {
            val list = appIntents.mapNotNull { safeOfNull { Json.encodeToString(it) } }
            context.putStringSet(IntentPrefs, packName, list.toSet())
        }

        context.sendPrefsValue(
            "android", "custom_config_app_intent_list_update_app_config", packName
        )
    }

    fun saveEnabledAppList(packName: String, list: ArrayList<AppIntentInfo>) {
        val enabledApps = context.getStringSet(IntentPrefs, HIDE_APP_INTENT_ENABLED_LIST_KEY, ArraySet())
        val intents = context.getStringSet(IntentPrefs, packName, ArraySet())
        val isAdd = list.isNotEmpty() || intents.isNotEmpty()
        val newList = ArraySet(enabledApps).apply {
            remove(packName)
            if (isAdd) add(packName)
        }
        context.putStringSet(IntentPrefs, HIDE_APP_INTENT_ENABLED_LIST_KEY, newList.toSet())
        baseEnabledPacks = ArraySet(newList)
        context.sendPrefsValue(
            "android", "custom_config_app_intent_list_update_apps",
            Pair(packName, isAdd)
        )
    }

    fun selectAllInfos(vararg type: IntentType) {
        val filte = IntentUtils.getIntentFilter(*type)
        val allIntents = allIntentInfos.filter(filte)
        val enabledIntents = allEnabledInfos.filter(filte)
        val isAll = allIntents.size == enabledIntents.size
        allIntents.map { it.packName }.forEach { packName ->
            if (isAll) {
                saveAppIntentList(packName, arrayListOf(), *type)
                saveEnabledAppList(packName, arrayListOf())
            } else {
                val intents = allIntents.filter { it.packName == packName }
                saveAppIntentList(packName, ArrayList(intents), *type)
                saveEnabledAppList(packName, ArrayList(intents))
            }
        }
        bump()
    }

    fun openSelectDialog(
        packName: String,
        allIntent: List<AppIntentInfo>,
        enabled: List<AppIntentInfo>,
        types: Array<IntentType>,
    ) {
        selectDialog = IntentDialogData(packName, allIntent, enabled, types)
    }

    suspend fun reload() {
        loading = true
        query = ""
        withContext(Dispatchers.IO) {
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

            if (intentFilter.isEmpty()) intentFilter = ArraySet(allIntentFilter.map { it.key })

            val existIntentApps = ArraySet<String>()
            val intentInfos = ArrayList<AppIntentInfo>()
            val resolveMap = ArrayMap<AppIntentInfo, ResolveInfo>()
            allIntentFilter.forEach { (type, intent) ->
                packageUtils.queryIntentActivities(intent, PackageManager.MATCH_ALL)
                    .onEach {
                        existIntentApps.add(it.activityInfo.packageName)
                        val info = AppIntentInfo(
                            it.loadLabel(pm).toString(), it.activityInfo.packageName,
                            intent.action!!, it.activityInfo.name, type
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
            // 基线只放全量：所有类型、含系统应用。系统应用开关与类型筛选都留给 applyFilters 派生，
            // 这样切筛选项不必再走一次查询
            allResolveInfoMap = resolveMap
            baseIntentInfos = intentInfos
            baseEnabledInfos = enabledInfos
            baseAppInfos = appInfos
            baseEnabledPacks = ArraySet(enabledApps)
        }
        applyFilters()
        loading = false
    }

    /**
     * 切换类型筛选。与页面其余状态写入一致：先拷贝再整体赋值，
     * 就地改 `intentFilter` 会被 MutableState 的结构相等策略判为「值没变」，筛选片点了不刷新。
     */
    fun setFilterTypes(types: Array<IntentType>, enabled: Boolean) {
        val next = ArraySet(intentFilter)
        if (enabled) next.addAll(types.toList()) else next.removeAll(types.toList())
        intentFilter = next
        applyFilters()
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
        if (allAppInfos.isEmpty() || allIntentInfos.isEmpty()) reload()
    }

    // 两条线共用的搜索回调：搜索词与列表同源，渲染分支里各写一份会分叉
    val onQueryChange: (String) -> Unit = { q ->
        query = q
        filterAppInfos = applyQuery(q)
    }

    AppListLoadingContainer(
        visible = loading,
        modifier = Modifier.fillParentMaxHeight(),
    ) {
        Column(
            modifier = Modifier.fillParentMaxHeight(),
            verticalArrangement = Arrangement.spacedBy(AppListHeadSpec.HeadToListGap),
        ) {
            // 开关卡的水平内缩由 PrefGroup 按外观线统一给，与下方搜索框、列表保持同一左右边界
            // 本页的偏好文件（IntentPrefs）：分组体只用展示行，也要一个 state 承接行 API
            val prefsState = remember { PrefState.of(context.applicationContext, IntentPrefs) }
            PrefGroup(state = prefsState) {
                custom {
                    PrefSwitchRow(
                        title = stringResource(R.string.custom_config_app_intent_list),
                        checked = context.getBoolean(IntentPrefs, HIDE_APP_INTENT_ENABLE_KEY, false),
                        onCheckedChange = { v ->
                            context.putBoolean(IntentPrefs, HIDE_APP_INTENT_ENABLE_KEY, v)
                            context.sendPrefsValue("system", HIDE_APP_INTENT_ENABLE_KEY, v)
                        },
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
            Column(
                modifier = Modifier.pageInset(),
                verticalArrangement = Arrangement.spacedBy(AppListHeadSpec.FieldToPanelGap),
            ) {
                AppSearchBar(
                    query = query,
                    onQueryChange = onQueryChange,
                    placeholder = AppSearchPlaceholder,
                    enabled = !loading,
                    filterActive = showSortSheet.value,
                    onFilterClick = { showSortSheet.value = !showSortSheet.value },
                )
                AnimatedVisibility(visible = showSortSheet.value) {
                    AppSortFilterPanel(
                        reverse = isReverse,
                        sortMode = sortMode,
                        sortLabels = context.resources
                            .getStringArray(R.array.sort_selector_chips)
                            .toList(),
                        onReverseChange = {
                            isReverse = !isReverse
                            resort()
                        },
                        onSortChange = { mode ->
                            sortMode = mode
                            resort()
                        },
                        filterContent = {
                            // 筛选项标签由调用方提供：状态与回调只建一次，承载控件交给样式位
                            val chips = listOf(
                                FilterChipSpec(
                                    label = stringResource(R.string.appinfo_system_app),
                                    selected = showSystemApps,
                                    onClick = {
                                        showSystemApps = !showSystemApps
                                        applyFilters()
                        },
                                ),
                                FilterChipSpec(
                                    label = stringResource(R.string.intent_share),
                                    selected = intentFilter.contains(IntentType.SINGLE_SHARE),
                                    onClick = {
                                        setFilterTypes(
                                            arrayOf(IntentType.SINGLE_SHARE, IntentType.MULTI_SHARE),
                                            !intentFilter.contains(IntentType.SINGLE_SHARE),
                                        )
                        },
                                ),
                                FilterChipSpec(
                                    label = stringResource(R.string.intent_text),
                                    selected = intentFilter.contains(IntentType.PROCESS_TEXT),
                                    onClick = {
                                        setFilterTypes(
                                            arrayOf(IntentType.PROCESS_TEXT),
                                            !intentFilter.contains(IntentType.PROCESS_TEXT),
                                        )
                        },
                                ),
                                FilterChipSpec(
                                    label = stringResource(R.string.intent_open),
                                    selected = intentFilter.contains(IntentType.CONTENT),
                                    onClick = {
                                        setFilterTypes(
                                            arrayOf(IntentType.CONTENT, IntentType.FILE),
                                            !intentFilter.contains(IntentType.CONTENT),
                                        )
                        },
                                ),
                                FilterChipSpec(
                                    label = stringResource(R.string.intent_browser),
                                    selected = intentFilter.contains(IntentType.HTTP_LINK),
                                    onClick = {
                                        setFilterTypes(
                                            arrayOf(IntentType.HTTP_LINK, IntentType.HTTPS_LINK),
                                            !intentFilter.contains(IntentType.HTTP_LINK),
                                        )
                        },
                                ),
                            )
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(AppListHeadSpec.PanelChipGap),
                                verticalArrangement = Arrangement.spacedBy(AppListHeadSpec.PanelChipGap),
                            ) {
                                chips.forEach { chip ->
                                    currentPrefStyle().FilterChip(
                                        label = chip.label,
                                        selected = chip.selected,
                                        onClick = chip.onClick,
                                        modifier = Modifier,
                                        enabled = true,
                                    )
                                }
                            }
                        },
                    )
                }
            }
            ScrollAppListToTopOnChange(appListState, sortMode, isReverse, query, showSystemApps, intentFilter)
            LazyColumn(
                state = appListState,
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 16.dp),
                verticalArrangement = Arrangement.spacedBy(currentUiStyle().listRowSpacing),
            ) {
                itemsIndexed(
                    filterAppInfos,
                    key = { _, info -> info.packageName },
                ) { index, info ->
                    AppItem(index = index, count = filterAppInfos.size) {
                        IntentAppRow(
                            info = info,
                            intentByPack = intentByPack,
                            enabledByPack = enabledByPack,
                            onOpenDialog = ::openSelectDialog,
                        )
                    }
                }
            }
        }
    }

    if (showClearDialog) {
        // 清空是整页批量操作，两条线的确认弹窗都只放按钮、不带标题正文
        val onConfirm: () -> Unit = {
            showClearDialog = false
            context.clearPrefs(IntentPrefs)
            scope.launch { reload() }
        }
        currentDialogStyle().Alert(
            onDismissRequest = { showClearDialog = false },
            confirmLabel = stringResource(android.R.string.ok),
            onConfirm = onConfirm,
            secondaryLabel = stringResource(android.R.string.cancel),
            onSecondary = { showClearDialog = false },
        )
    }

    selectDialog?.let { data ->
        IntentInfoSelectDialog(
            data = data,
            resolveMap = allResolveInfoMap.filterKeys { it.packName == data.packName },
            onDismiss = { selectDialog = null },
            onConfirm = { list ->
                selectDialog = null
                saveAppIntentList(data.packName, list, *data.types)
                saveEnabledAppList(data.packName, list)
                bump()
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
 * 由调用点的 [AppItem] 分段卡片给出，样式位只排纵向内容；material 线的 [AppItem] 只提供形状，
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
private val ShareTypes = arrayOf(IntentType.SINGLE_SHARE, IntentType.MULTI_SHARE)
private val TextTypes = arrayOf(IntentType.PROCESS_TEXT)
private val OpenTypes = arrayOf(IntentType.CONTENT, IntentType.FILE)
private val BrowserTypes = arrayOf(IntentType.HTTP_LINK, IntentType.HTTPS_LINK)
private val ShareTypesFilter = IntentUtils.getIntentFilter(*ShareTypes)
private val TextTypesFilter = IntentUtils.getIntentFilter(*TextTypes)
private val OpenTypesFilter = IntentUtils.getIntentFilter(*OpenTypes)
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
 * 多选 Intent 对话框：已启用项置顶预选、按 label/activity 过滤、全选/清空，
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

/** 对话框内搜索框：调用点的 header 里只保留这一次调用。 */
@Composable
private fun IntentQueryField(query: String, onQueryChange: (String) -> Unit) {
    currentPrefStyle().TextField(
        value = query,
        onValueChange = onQueryChange,
        placeholder = stringResource(R.string.activity_search_hint),
        modifier = Modifier.fillMaxWidth(),
        enabled = true,
        singleLine = true,
        leadingIcon = null,
    )
}

/**
 * 排序过滤弹层里的一个筛选项：文案在这里算好，选中态与回调由调用方持有，
 * 承载控件按渲染线交给样式位的 FilterChip。
 */
private class FilterChipSpec(
    val label: String,
    val selected: Boolean,
    val onClick: () -> Unit,
)

