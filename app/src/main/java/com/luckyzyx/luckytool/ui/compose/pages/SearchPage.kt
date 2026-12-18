package com.luckyzyx.luckytool.ui.compose.pages

import android.content.Context
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.itos.coui.search.SearchBar
import com.itos.coui.search.rememberCouiSearchBarState
import com.itos.coui.theme.CouiTheme
import com.luckyzyx.luckytool.R
import com.luckyzyx.luckytool.ui.compose.FunctionPageData
import com.luckyzyx.luckytool.ui.compose.pageTitle
import com.luckyzyx.luckytool.ui.compose.PageRoute
import com.luckyzyx.luckytool.ui.compose.components.LocalPageListState
import com.luckyzyx.luckytool.ui.compose.components.LocalPageTopInset
import com.luckyzyx.luckytool.ui.compose.components.LocalTopBarCollapsedFraction
import com.luckyzyx.luckytool.ui.compose.components.PageScaffold
import com.luckyzyx.luckytool.ui.compose.components.PrefRowChevron
import com.luckyzyx.luckytool.ui.compose.components.currentPrefStyle
import com.luckyzyx.luckytool.ui.compose.components.PageScreen
import com.luckyzyx.luckytool.ui.compose.components.material.MaterialTextField
import com.luckyzyx.luckytool.ui.compose.PageRegistry
import com.luckyzyx.luckytool.ui.theme.LocalUiMode
import com.luckyzyx.luckytool.ui.theme.UiMode
import com.luckyzyx.luckytool.utils.OtherPrefs
import com.luckyzyx.luckytool.utils.PrefState
import com.luckyzyx.luckytool.utils.SettingsPrefs
import com.luckyzyx.luckytool.utils.getString
import com.luckyzyx.luckytool.utils.putString

/** 最近搜索历史的存放位置：只在本机 prefs 里，不参与 hook 侧读取。 */
private const val SearchHistoryPrefs = OtherPrefs
/** 搜索历史在偏好中的键名，值为换行分隔的整串。 */
private const val SearchHistoryKey = "search_history"
/** 历史最多保留的条数，超出时截断最旧的记录。 */
private const val SearchHistoryLimit = 8

/** 读取最近搜索历史：按换行拆分、去空去重并截断到 [SearchHistoryLimit]，越靠前越新。 */
private fun readSearchHistory(context: Context): List<String> =
    context.getString(SearchHistoryPrefs, SearchHistoryKey)
        .split('\n')
        .filter { it.isNotBlank() }
        .distinct()
        .take(SearchHistoryLimit)

/** 写回最近搜索历史：过滤空项、去重、截断后以换行拼接整串覆盖写入。 */
private fun writeSearchHistory(context: Context, terms: List<String>) {
    context.putString(
        SearchHistoryPrefs,
        SearchHistoryKey,
        terms.filter { it.isNotBlank() }.distinct().take(SearchHistoryLimit).joinToString("\n"),
    )
}

/**
 * 搜索页：独立的一级标签页。
 *
 * 索引与功能树同一份预取快照（FunctionPageData），进页面即有结果可搜；
 * 输入为空时展示最近搜索历史（点击即填入），命中结果点击后跳转目标页或在本页定位。
 *
 * @param isCurrentPage 当前是否处于前台选中页；非选中页不请求输入焦点。
 * @param onOpen 点击命中项或历史项后的导航回调。
 */
@Composable
fun SearchPage(isCurrentPage: Boolean, onOpen: (PageRoute) -> Unit) {
    val context = LocalContext.current
    var query by rememberSaveable { mutableStateOf("") }
    var history by remember { mutableStateOf(readSearchHistory(context)) }
    val coui = LocalUiMode.current == UiMode.Coui

    // 切到搜索页即聚焦输入框并拉起输入法：打开就能直接打字，不必先点一下搜索框。
    // 分页器会预先组合相邻页面，因此焦点只在「本页是当前标签」时请求，否则启动即弹输入法。
    // COUI 线的搜索条在顶栏里，焦点与输入法由它按展开状态自己管：这里只把展开状态对齐到当前标签，
    // 不请求焦点 —— 那条外观下没有节点挂 searchFocusRequester，requestFocus 会抛「未初始化」。
    var searchExpanded by rememberSaveable { mutableStateOf(true) }
    val searchFocusRequester = remember { FocusRequester() }
    val keyboardController = LocalSoftwareKeyboardController.current
    LaunchedEffect(isCurrentPage, coui) {
        searchExpanded = isCurrentPage
        if (!isCurrentPage) {
            // 离开搜索页时收起输入法，免得键盘跟着滑到别的标签上
            keyboardController?.hide()
            return@LaunchedEffect
        }
        if (coui) return@LaunchedEffect
        // 等首帧布局完成（focus 节点挂载）后再请求焦点：节点未挂载时 requestFocus 会抛未初始化
        withFrameNanos { }
        searchFocusRequester.requestFocus()
        // 个别 ROM 上 requestFocus 不会自动弹出输入法，这里显式再请求一次
        keyboardController?.show()
    }
    val couiSearchState = rememberCouiSearchBarState(coui && searchExpanded && isCurrentPage)

    val snapshot by FunctionPageData.snapshot.collectAsStateWithLifecycle()
    val entries = snapshot?.searchEntries.orEmpty()
    // 图标预热尺寸必须与功能树读取时一致（AppIconCache 的键含 size，不一致会白热一份）
    val iconSize = with(LocalDensity.current) { 48.dp.roundToPx() }
    LaunchedEffect(context, iconSize) { FunctionPageData.revalidate(context, iconSize) }

    // 过滤规则：key/title/summary 做 contains(ignoreCase)，并补充页标题匹配
    val filtered = remember(entries, query) {
        val q = query.trim()
        if (q.isEmpty()) emptyList() else entries.filter { entry ->
            entry.item.key.contains(q, ignoreCase = true) ||
                entry.item.title?.contains(q, ignoreCase = true) == true ||
                entry.item.summary?.contains(q, ignoreCase = true) == true ||
                entry.pageTitle.contains(q, ignoreCase = true)
        }
    }

    // 记录一次搜索词：过滤空白，放到历史首位并按去重截断后的结果写回偏好
    val recordHistory: (String) -> Unit = { term ->
        if (term.isNotBlank()) {
            val next = listOf(term) + history.filterNot { it == term }
            history = next.take(SearchHistoryLimit)
            writeSearchHistory(context, history)
        }
    }

    // COUI 外观的搜索条钉在折叠标题栏下方：只有顶栏槽位里才有 SearchBar 需要的采样背景源，
    // 放进正文会在取背景源时抛错。material 线继续用列表首行的输入框，这里传 null。
    val topBarSearch: (@Composable () -> Unit)? = if (coui) {
        {
            SearchBar(
                modifier = Modifier.padding(vertical = 6.dp),
                state = couiSearchState,
                query = query,
                onQueryChange = { query = it },
                // 点取消胶囊只收起搜索条，输入内容保持原样，再展开还能接着改
                onExpandedChange = { searchExpanded = it },
                placeholder = stringResource(R.string.menu_search),
                cancelText = stringResource(R.string.cancel),
                clearDescription = stringResource(R.string.clear),
                dark = CouiTheme.isDark,
                onSearch = { recordHistory(query) },
                shadowProgress = LocalTopBarCollapsedFraction.current,
            )
        }
    } else {
        null
    }

    PageScaffold(
        title = stringResource(R.string.menu_search),
        topBarSearch = topBarSearch,
    ) { padding ->
        val settings = remember { PrefState.of(context, SettingsPrefs) }
        val layoutDirection = LocalLayoutDirection.current
        // 顶栏高度经 LocalPageTopInset 放进列表 contentPadding：视口铺满整屏，
        // 滚动中的行才能进入顶栏下方；水平/底部内边距仍留在视口外。
        val scopeModifier = Modifier
            .fillMaxSize()
            .consumeWindowInsets(padding)
            .padding(
                start = padding.calculateStartPadding(layoutDirection),
                end = padding.calculateEndPadding(layoutDirection),
                bottom = padding.calculateBottomPadding(),
            )
        val topInset = padding.calculateTopPadding()
        val scopeContent: @Composable () -> Unit = {
            // 页面级状态在 @Composable 作用域内先读取：只在 PageScreen 的 content lambda 内
            // 读取不会被列表追踪，后果是搜索结果不随输入刷新
            val queryNow = query
            val entriesNow = entries
            val filteredNow = filtered
            val historyNow = history
            // 行参数在非 Composable 的构建 lambda 内求值（那里没有 Composer），字符串先在这里取一次
            val searchIndexLoadingText = stringResource(R.string.search_index_loading)
            val searchNoResultsText = stringResource(R.string.search_no_results)
            val historyTitleText = stringResource(R.string.search_history)
            val historyClearText = stringResource(R.string.search_history_clear)
            CompositionLocalProvider(LocalPageTopInset provides topInset) {
                PageScreen(state = settings, modifier = scopeModifier) {
                // 搜索框不套分组卡片：搜索条直接铺在页面上（coui demo 的 SearchBar 也是裸放），
                // 再套一层卡片只是在输入框外多画一圈底色与圆角。
                custom(key = "search_field", raw = true) {
                    // 顶栏折叠/展开由列表滚动驱动：滚动一开始就清掉搜索框焦点并收键盘，
                    // 否则仍聚焦的字段会在布局变化时被平台恢复输入法。
                    val scopeListState = LocalPageListState.current
                    val focusManager = LocalFocusManager.current
                    LaunchedEffect(scopeListState, focusManager, keyboardController) {
                        if (scopeListState == null) return@LaunchedEffect
                        snapshotFlow { scopeListState.isScrollInProgress }
                            .collect { scrolling ->
                                if (scrolling) {
                                    // freeFocus 只释放 Captured 焦点，对普通聚焦的输入框无效，
                                    // 必须用 FocusManager.clearFocus 才能真正清焦并收键盘。
                                    focusManager.clearFocus(force = true)
                                    keyboardController?.hide()
                                }
                            }
                    }

                    if (coui) {
                        // COUI 线的搜索条在顶栏，这一行只剩上面那段「滚动即清焦点收键盘」，
                        // 空内容不占高度；material 线照旧在这里放行内输入框
                        return@custom
                    }
                    // 搜索框的水平内缩由外观线给：COUI 的输入行自带 16dp，material 的分段卡片
                    // 自己不带内缩，需要补到与页面上的分组卡片左右对齐
                    MaterialTextField(
                        modifier = currentPrefStyle().containerInset(),
                        value = queryNow,
                        onValueChange = { query = it },
                        placeholder = { Text(stringResource(R.string.menu_search)) },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        keyboardActions = androidx.compose.foundation.text.KeyboardActions(
                            onSearch = { recordHistory(queryNow) },
                        ),
                        focusRequester = searchFocusRequester,
                        leadingContent = {
                            Icon(
                                painterResource(R.drawable.ic_baseline_search_24),
                                contentDescription = null,
                            )
                        },
                        trailingContent = if (queryNow.isNotEmpty()) {
                            {
                                // 清空按钮的形态与配色由外观线给；图标语义由按钮统一声明，图标自身不再重复
                                currentPrefStyle().IconButton(
                                    onClick = { query = "" },
                                    contentDescription = stringResource(R.string.clear),
                                    modifier = Modifier,
                                    enabled = true,
                                    icon = null,
                                    painter = painterResource(R.drawable.ic_baseline_close_24),
                                    danger = false,
                                )
                            }
                        } else {
                            null
                        },
                    )
                }
                if (queryNow.isBlank()) {
                    // 空查询时给最近搜索历史留出入口：点一条即填入，右侧按钮只删这一条
                    if (historyNow.isNotEmpty()) {
                        // 分类标题裸渲染在分组之上，不套卡片
                        group(title = historyTitleText) {
                            historyNow.forEach { term ->
                                click(
                                    title = term,
                                    trailing = {
                                        // 删除键的形态与配色由外观线给，图标语义由按钮统一声明
                                        currentPrefStyle().IconButton(
                                            onClick = {
                                                history = history.filterNot { it == term }
                                                writeSearchHistory(context, history)
                                            },
                                            contentDescription = stringResource(R.string.clear),
                                            modifier = Modifier,
                                            enabled = true,
                                            icon = null,
                                            painter = painterResource(R.drawable.ic_baseline_close_24),
                                            danger = false,
                                        )
                                    },
                                    onClick = { query = term },
                                )
                            }
                            click(
                                title = historyClearText,
                                onClick = {
                                    history = emptyList()
                                    writeSearchHistory(context, history)
                                },
                            )
                        }
                    }
                } else {
                    // 索引快照尚未就绪时提示加载中
                    if (entriesNow.isEmpty()) {
                        click(title = searchIndexLoadingText)
                    }
                    // 索引已加载但没有任何命中时提示无结果
                    if (entriesNow.isNotEmpty() && filteredNow.isEmpty()) {
                        click(title = searchNoResultsText)
                    }
                    filteredNow.forEach { entry ->
                        click(
                            title = entry.item.title ?: entry.item.key,
                            summary = buildString {
                                if (!entry.item.summary.isNullOrBlank()) {
                                    append(entry.item.summary)
                                    append('\n')
                                }
                                append(entry.pageTitle)
                            },
                            trailing = { PrefRowChevron() },
                            onClick = {
                                recordHistory(entry.item.title ?: entry.item.key)
                                // page DSL 命中 → 跳目标页；普通偏好命中 → 本页滚动定位
                                val targetSpec = entry.item.pageTarget
                                    ?.let { PageRegistry.pageTargetMap[it] }
                                    ?.let { PageRegistry[it] }
                                if (targetSpec != null) {
                                    onOpen(
                                        PageRoute(
                                            targetSpec.pageKey,
                                            pageTitle(context, targetSpec)
                                        )
                                    )
                                } else {
                                    onOpen(
                                        PageRoute(
                                            entry.pageKey,
                                            entry.pageTitle,
                                            entry.item.key,
                                            entry.item.slot,
                                        )
                                    )
                                }
                            },
                        )
                    }
                }
                }
            }
        }
        scopeContent()
    }
}