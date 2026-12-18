package com.luckyzyx.luckytool.ui.compose.special

import android.util.ArraySet
import androidx.collection.ArrayMap
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyItemScope
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.rememberSliderState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.luckyzyx.luckytool.R
import com.luckyzyx.luckytool.data.AppInfo
import com.luckyzyx.luckytool.data.DarkModeInfo
import com.luckyzyx.luckytool.ui.compose.PageAction
import com.luckyzyx.luckytool.ui.compose.PageSpec
import com.luckyzyx.luckytool.ui.compose.components.AppListHead
import com.luckyzyx.luckytool.ui.compose.components.AppListHeadSpec
import com.luckyzyx.luckytool.ui.compose.components.AppListLoadingContainer
import com.luckyzyx.luckytool.ui.compose.components.AppListRows
import com.luckyzyx.luckytool.ui.compose.components.AppSlider
import com.luckyzyx.luckytool.ui.compose.components.AppToggleRow
import com.luckyzyx.luckytool.ui.compose.components.PrefGroup
import com.luckyzyx.luckytool.ui.compose.components.PrefPageBuilder
import com.luckyzyx.luckytool.ui.compose.components.PrefRowValue
import com.luckyzyx.luckytool.ui.compose.components.PrefSwitchRow
import com.luckyzyx.luckytool.ui.compose.components.ScrollAppListToTopOnChange
import com.luckyzyx.luckytool.ui.compose.components.currentPrefStyle
import com.luckyzyx.luckytool.ui.compose.components.pageInset
import com.luckyzyx.luckytool.ui.compose.components.rememberAppListState
import com.luckyzyx.luckytool.ui.compose.components.searchAppInfos
import com.luckyzyx.luckytool.ui.compose.components.sortedAppInfos
import com.luckyzyx.luckytool.utils.IntentUtils
import com.luckyzyx.luckytool.utils.ModulePrefs
import com.luckyzyx.luckytool.utils.PackageUtils
import com.luckyzyx.luckytool.utils.getBoolean
import com.luckyzyx.luckytool.utils.getStringSet
import com.luckyzyx.luckytool.utils.putBoolean
import com.luckyzyx.luckytool.utils.putStringSet
import com.luckyzyx.luckytool.utils.safeOfNull
import com.luckyzyx.luckytool.utils.sendPrefsKey
import com.luckyzyx.luckytool.utils.sendPrefsValue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json

/**
 * P4 特殊页：暗色模式应用列表。
 * 使用 PageScreen 的 fullContent 全屏自定义渲染 + onRefresh 下拉刷新。
 *
 * 单文件承载：状态/加载/写值逻辑只有一份，列表容器由 [DarkModeContent] 渲染、单行由
 * [DarkModeAppRow] 渲染，两处统一使用 Material 组件。
 *
 * 「打开暗色模式设置」是对整页数据的一次性动作，声明为 [PageAction] 由页面宿主渲染进顶栏
 * （不占页面正文的卡片）；「重启作用域」由 `restartEnabled` 提供。
 */
object DarkModePage {

    /** 总开关的 prefs 键（ModulePrefs）：关闭时 hook 侧跳过整份暗色模式应用列表 */
    internal const val ENABLE_KEY = "dark_mode_list_enable"
    /** 应用级配置的 prefs 键（ModulePrefs）：存 JSON 编码的 DarkModeInfo 集合，hook 侧读取 */
    internal const val SUPPORT_KEY = "dark_mode_support_list"

    /** 顶栏动作 key：打开暗色模式设置（旧菜单 id 2） */
    internal const val ACTION_OPEN = "open"

    /** onRefresh 的加载器，由内容组合时注册；离开组合后置空 */
    internal var refresh: (suspend () -> Unit)? = null

    /** 页面规格：整页由 [DarkModeContent] 自渲染，作用域为设置页，支持重启作用域 */
    val spec = PageSpec(
        pageKey = "dark_mode",
        prefsName = ModulePrefs,
        packName = "",
        scopes = arrayOf("com.android.settings"),
        restartEnabled = true,
        // 特殊页：整页由 fullContent 自渲染，入口可见性只看 isVisible + 作用域
        selfRendered = true,
        onRefresh = { refresh?.invoke() },
        fullContent = { builder -> DarkModeContent(builder) },
        topActions = listOf(
            PageAction(
                key = ACTION_OPEN,
                labelRes = R.string.open,
                icon = R.drawable.baseline_open_in_new_24,
                showAsAction = true,
            ),
        ),
    ) { }
}

/** 暗色模式页渲染体：持有加载/过滤/写值状态，组合开关卡、列表头与逐应用行。 */
@Composable
internal fun LazyItemScope.DarkModeContent(builder: PrefPageBuilder) {
    val context = LocalContext.current
    val packageUtils = remember { PackageUtils(context.packageManager) }
    val listState = rememberAppListState()
    val appListScrollState = rememberLazyListState()

    var loading by remember { mutableStateOf(false) }

    var allAppInfos by remember { mutableStateOf(ArrayList<AppInfo>()) }
    var allEnabledInfos by remember { mutableStateOf(ArrayMap<String, DarkModeInfo>()) }

    // 可见列表由头部状态与启用集合派生：换排序、换方向、改搜索词都只重算这一份，
    // 不重新枚举应用，也就不会闪一次加载罩、不会丢滚动进度
    val visibleApps = remember(
        allAppInfos,
        allEnabledInfos,
        listState.query,
        listState.sortMode,
        listState.reverse,
    ) {
        searchAppInfos(
            sortedAppInfos(
                allAppInfos,
                allEnabledInfos.keys,
                listState.sortMode,
                listState.reverse,
            ),
            listState.query,
        )
    }

    /** 把已启用应用编码为 JSON 集合落盘，并通知 system/settings 两侧刷新配置 */
    fun saveEnableList() {
        val data = allEnabledInfos.mapNotNull { (_, v) ->
            safeOfNull { Json.encodeToString(v) }
        }
        context.putStringSet(ModulePrefs, DarkModePage.SUPPORT_KEY, data.toSet())
        context.sendPrefsKey("android", DarkModePage.SUPPORT_KEY)
        context.sendPrefsKey("com.android.settings", DarkModePage.SUPPORT_KEY)
    }

    // 写值一律「先拷贝、再改、最后整体赋值」：就地改 state 当前持有的 map 后再赋一个
    // 内容相等的副本，MutableState 的结构相等策略会认定"值没变"而丢弃写入，
    // 界面不重组（表现为点了没反应、重开页面才刷新）。
    /** 切换应用启用态：拷贝后整体替换 map 并落盘 */
    fun setEnabled(packName: String, enable: Boolean) {
        val next: ArrayMap<String, DarkModeInfo> = ArrayMap(allEnabledInfos)
        if (enable) next[packName] = DarkModeInfo(packName) else next.remove(packName)
        allEnabledInfos = next
        saveEnableList()
    }

    /** 修改应用暗色模式类型：换新 data class 实例并落盘 */
    fun setType(packName: String, type: Int) {
        // DarkModeInfo 的 curType 是 var：就地改字段会连旧值一起变，
        // 必须换成一个新的 data class 实例，新 map 才与旧值不相等。
        val next: ArrayMap<String, DarkModeInfo> = ArrayMap(allEnabledInfos)
        next[packName]?.let { next[packName] = DarkModeInfo(it.packName, type) }
        allEnabledInfos = next
        saveEnableList()
    }

    /** 从 prefs 读取已启用配置、枚举已安装应用并重建列表基线 */
    suspend fun reload() {
        loading = true
        listState.query = ""
        withContext(Dispatchers.IO) {
            val enableData =
                context.getStringSet(ModulePrefs, DarkModePage.SUPPORT_KEY, ArraySet())
            val appInfos = packageUtils.getInstalledAppInfos(0)
            appInfos.removeIf { it.isOverlay }
            val enabledInfos = ArrayMap<String, DarkModeInfo>()
            enableData.forEach { js ->
                val info = safeOfNull { Json.decodeFromString<DarkModeInfo>(js) }
                if (info != null &&
                    appInfos.find { it.packageName == info.packName } != null
                ) {
                    enabledInfos[info.packName] = info
                }
            }
            allEnabledInfos = enabledInfos
            allAppInfos = appInfos
        }
        loading = false
    }

    DarkModePage.refresh = { reload() }
    DarkModePage.spec.actionHandler = { key ->
        if (key == DarkModePage.ACTION_OPEN) IntentUtils(context).jumpDarkMode()
    }

    LaunchedEffect(Unit) {
        if (allAppInfos.isEmpty()) reload()
    }

    AppListLoadingContainer(
        visible = loading,
        modifier = Modifier.fillParentMaxHeight(),
    ) {
        Column(modifier = Modifier.fillParentMaxHeight()) {
            // 开关卡的水平内缩由 PrefGroup 按外观线统一给，与下方搜索框、列表保持同一左右边界
            PrefGroup(state = builder.state) {
                custom {
                    PrefSwitchRow(
                        title = stringResource(R.string.enable_dark_mode_list),
                        checked = context.getBoolean(ModulePrefs, DarkModePage.ENABLE_KEY, false),
                        onCheckedChange = { v ->
                            context.putBoolean(ModulePrefs, DarkModePage.ENABLE_KEY, v)
                            context.sendPrefsValue("system", DarkModePage.ENABLE_KEY, v)
                        },
                    )
                }
            }
            AppListHead(
                state = listState,
                // 开关是这一组的标题行：与搜索条只隔一档，分组间距留给下面列表
                modifier = Modifier.pageInset().padding(top = AppListHeadSpec.CardToFieldGap),
                enabled = !loading,
            )
            Spacer(Modifier.height(AppListHeadSpec.HeadToListGap))
            ScrollAppListToTopOnChange(
                appListScrollState,
                listState.sortMode,
                listState.reverse,
                listState.query,
            )
            AppListRows(visibleApps, appListScrollState, Modifier.weight(1f)) { _, info ->
                DarkModeAppRow(
                    info = info,
                    enabled = allEnabledInfos.containsKey(info.packageName),
                    curType = allEnabledInfos[info.packageName]?.curType ?: 0,
                    onToggle = { v -> setEnabled(info.packageName, v) },
                    onTypeChange = { t -> setType(info.packageName, t) },
                )
            }
        }
    }
}

/**
 * 暗色模式应用行：本页的应用行叠加一层类型滑条。
 *
 * 图标 + 应用名 + 包名 + 只读开关这一行直接复用列表页的 [AppToggleRow]（整行点击、触感、两行截断都在那里），
 * 只在启用后于同一张卡片内追加滑条（0..4 五档）与数值。
 *
 * 滑条走 [AppSlider] 分派，两条线共用一份排版；卡片载体交给样式位的 Container：
 * COUI 线的卡片底色由 [AppListRows] 分出的分段卡片提供，Container 只做纵向排布；material 线的
 * 分段卡片只提供形状，追加的滑条行要靠 Container 补一块卡片底色。
 */
@Composable
internal fun DarkModeAppRow(
    info: AppInfo,
    enabled: Boolean,
    curType: Int,
    onToggle: (Boolean) -> Unit,
    onTypeChange: (Int) -> Unit,
) {
    // 滑条是受控语义：手势期间的值只留在行内，松手才把类型写回
    var sliderValue by remember(info) { mutableFloatStateOf(curType.toFloat()) }
    // material 线的滑条状态由行持有；COUI 线的分派在 AppSlider 里读取同一个状态
    val sliderState = rememberSliderState(
        value = curType.toFloat(),
        steps = 3,
        trackRange = 0f..4f,
    )
    // 列表复用行时把滑条与页内值同步到当前应用的类型
    LaunchedEffect(info.packageName, curType) {
        sliderValue = curType.toFloat()
        sliderState.value = curType.toFloat()
    }
    val body: @Composable () -> Unit = {
        Column {
            AppToggleRow(info = info, enabled = enabled, onToggle = onToggle)
            if (enabled) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .pageInset().padding(vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    AppSlider(
                        state = sliderState,
                        valueRange = 0f..4f,
                        steps = 3,
                        onValueChange = { value ->
                            sliderValue = value
                            sliderState.value = value
                        },
                        modifier = Modifier.weight(1f),
                        onValueChangeFinished = { onTypeChange(sliderValue.toInt()) },
                    )
                    PrefRowValue(curType.toString())
                }
            }
        }
    }
    currentPrefStyle().Container(modifier = Modifier) { body() }
}