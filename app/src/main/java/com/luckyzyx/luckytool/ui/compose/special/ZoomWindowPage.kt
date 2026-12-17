package com.luckyzyx.luckytool.ui.compose.special

import android.util.ArraySet
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.lazy.LazyItemScope
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import com.luckyzyx.luckytool.data.AppInfo
import com.luckyzyx.luckytool.ui.compose.PageSpec
import com.luckyzyx.luckytool.ui.compose.components.AppListHead
import com.luckyzyx.luckytool.ui.compose.components.AppListHeadSpec
import com.luckyzyx.luckytool.ui.compose.components.AppListLoadingContainer
import com.luckyzyx.luckytool.ui.compose.components.AppListRows
import com.luckyzyx.luckytool.ui.compose.components.AppToggleRow
import com.luckyzyx.luckytool.ui.compose.components.PrefPageBuilder
import com.luckyzyx.luckytool.ui.compose.components.ScrollAppListToTopOnChange
import com.luckyzyx.luckytool.ui.compose.components.pageInset
import com.luckyzyx.luckytool.ui.compose.components.rememberAppListState
import com.luckyzyx.luckytool.ui.compose.components.searchAppInfos
import com.luckyzyx.luckytool.ui.compose.components.sortedAppInfos
import com.luckyzyx.luckytool.utils.ModulePrefs
import com.luckyzyx.luckytool.utils.PackageUtils
import com.luckyzyx.luckytool.utils.getStringSet
import com.luckyzyx.luckytool.utils.putStringSet
import com.luckyzyx.luckytool.utils.sendPrefsKey
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * P4 特殊页：自定义缩放窗口支持列表。
 *
 * 列表数据只在本页加载与落库，搜索 / 排序 / 筛选 / 列表排版走应用列表引擎
 * （[rememberAppListState]、[AppListHead]、[AppListRows]），与其余列表页保持同一套行为。
 */
object ZoomWindowPage {

    /** 缩放窗口支持列表的 prefs 键（ModulePrefs）：存用户勾选的包名集合，hook 侧读取 */
    internal const val SUPPORT_KEY = "zoom_window_support_list"

    /** onRefresh 的加载器，由内容组合时注册；离开组合后置空 */
    internal var refresh: (suspend () -> Unit)? = null

    /** 页面规格：整页由 [ZoomWindowContent] 自渲染，入口可见性只看 isVisible 与作用域 */
    val spec = PageSpec(
        pageKey = "zoom_window",
        prefsName = ModulePrefs,
        packName = "",
        scopes = arrayOf(),
        restartEnabled = false,
        // 特殊页：整页由 fullContent 自渲染，入口可见性只看 isVisible + 作用域
        selfRendered = true,
        onRefresh = { refresh?.invoke() },
        fullContent = { builder -> ZoomWindowContent(builder) },
    ) { }
}

/** 缩放窗口支持列表渲染体：持有加载/过滤/写值状态，组合搜索头与逐应用开关行。 */
@Composable
internal fun LazyItemScope.ZoomWindowContent(builder: PrefPageBuilder) {
    val context = LocalContext.current
    val packageUtils = remember { PackageUtils(context.packageManager) }
    val listState = rememberAppListState()
    val appListScrollState = rememberLazyListState()

    var loading by remember { mutableStateOf(false) }
    var allAppInfos by remember { mutableStateOf(ArrayList<AppInfo>()) }
    var allEnabledInfos by remember { mutableStateOf(ArraySet<String>()) }

    // 可见列表由头部状态与启用集合派生：换排序、换方向、改搜索词都只重算这份，不重新枚举应用
    val visibleApps = remember(
        allAppInfos,
        allEnabledInfos,
        listState.query,
        listState.sortMode,
        listState.reverse,
    ) {
        searchAppInfos(
            sortedAppInfos(allAppInfos, allEnabledInfos, listState.sortMode, listState.reverse),
            listState.query,
        )
    }

    /** 把启用集合写入 ModulePrefs 并通知 android 侧刷新 */
    fun saveEnableList() {
        context.putStringSet(ModulePrefs, ZoomWindowPage.SUPPORT_KEY, allEnabledInfos.toSet())
        context.sendPrefsKey("android", ZoomWindowPage.SUPPORT_KEY)
    }

    /** 拷贝集合后切换包名启用态、整体替换状态并落盘 */
    fun toggle(info: AppInfo, enable: Boolean) {
        // 先拷贝再改、再整体赋值：就地改 state 当前持有的集合后赋一个内容相等的副本，
        // MutableState 的结构相等策略会认定"值没变"而丢弃这次写入，界面不重组
        //（表现为点了没反应、重开页面才刷新）。
        val next = ArraySet(allEnabledInfos)
        if (enable) next.add(info.packageName) else next.remove(info.packageName)
        allEnabledInfos = next
        saveEnableList()
    }

    /** 从 prefs 读取启用集合、枚举已安装应用并重建列表基线 */
    suspend fun reload() {
        loading = true
        listState.query = ""
        withContext(Dispatchers.IO) {
            val enableData =
                context.getStringSet(ModulePrefs, ZoomWindowPage.SUPPORT_KEY, ArraySet())
            val appInfos = packageUtils.getInstalledAppInfos(0)
            appInfos.removeIf { it.isOverlay }
            allEnabledInfos = ArraySet<String>().apply { addAll(enableData) }
            allAppInfos = appInfos
        }
        loading = false
    }

    ZoomWindowPage.refresh = { reload() }

    LaunchedEffect(Unit) {
        if (allAppInfos.isEmpty()) reload()
    }

    AppListLoadingContainer(
        visible = loading,
        modifier = Modifier.fillParentMaxHeight(),
    ) {
        Column(
            modifier = Modifier.fillParentMaxHeight(),
            verticalArrangement = Arrangement.spacedBy(AppListHeadSpec.HeadToListGap),
        ) {
            AppListHead(
                state = listState,
                modifier = Modifier.pageInset(),
                enabled = !loading,
            )
            ScrollAppListToTopOnChange(
                appListScrollState,
                listState.sortMode,
                listState.reverse,
                listState.query,
            )
            AppListRows(visibleApps, appListScrollState, Modifier.weight(1f)) { _, info ->
                AppToggleRow(
                    info = info,
                    enabled = allEnabledInfos.contains(info.packageName),
                ) { v -> toggle(info, v) }
            }
        }
    }
}