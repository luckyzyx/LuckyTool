package com.luckyzyx.luckytool.ui.compose.special

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.plus
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.itos.coui.icon.Icon as CouiIcon
import com.itos.coui.icons.CouiIcons
import com.itos.coui.layout.CouiPageDefaults
import com.itos.coui.search.SearchBar
import com.itos.coui.search.rememberCouiSearchBarState
import com.itos.coui.text.CouiTextKind
import com.itos.coui.text.Text as CouiText
import com.itos.coui.theme.CouiTheme
import com.luckyzyx.luckytool.R
import com.luckyzyx.luckytool.data.DonateDetailInfo
import com.luckyzyx.luckytool.data.Donation
import com.luckyzyx.luckytool.ui.compose.components.AppFilterChip
import com.luckyzyx.luckytool.ui.compose.components.AppFilterChips
import com.luckyzyx.luckytool.ui.compose.components.AppItem
import com.luckyzyx.luckytool.ui.compose.components.AppListHeadSpec
import com.luckyzyx.luckytool.ui.compose.components.AppSearchBar
import com.luckyzyx.luckytool.ui.compose.components.AppSortFilterPanel
import com.luckyzyx.luckytool.ui.compose.components.CouiRowEdge
import com.luckyzyx.luckytool.ui.compose.components.LocalCouiRowEdge
import com.luckyzyx.luckytool.ui.compose.components.LocalPageTopInset
import com.luckyzyx.luckytool.ui.compose.components.PageScaffold
import com.luckyzyx.luckytool.ui.compose.components.PrefRowSummary
import com.luckyzyx.luckytool.ui.compose.components.PrefRowTitle
import com.luckyzyx.luckytool.ui.compose.components.ScrollAppListToTopOnChange
import com.luckyzyx.luckytool.ui.compose.components.coui.CouiTopBarIconButton
import com.luckyzyx.luckytool.ui.compose.components.currentPrefStyle
import com.luckyzyx.luckytool.ui.compose.components.currentUiStyle
import com.luckyzyx.luckytool.ui.compose.components.material.LocalShellBottomInset
import com.luckyzyx.luckytool.ui.compose.components.material.MaterialItemContainer
import com.luckyzyx.luckytool.ui.compose.components.pageInset
import com.luckyzyx.luckytool.ui.theme.LocalUiMode
import com.luckyzyx.luckytool.ui.theme.UiMode
import com.luckyzyx.luckytool.utils.PrefState
import java.text.NumberFormat

@Composable
internal fun DonateList(
    data: DonateRows?,
    ready: Boolean,
    state: PrefState,
    listState: LazyListState,
    title: String,
    onBack: () -> Unit,
    refreshing: Boolean,
    onRefresh: () -> Unit,
) {
    var query by rememberSaveable { mutableStateOf("") }
    var panelOpen by rememberSaveable { mutableStateOf(false) }
    var reverse by rememberSaveable { mutableStateOf(false) }
    var sortMode by rememberSaveable { mutableStateOf(DonateSortMode.Time) }
    var showDetail by remember(state) { mutableStateOf(state.getBoolean(showDetailedKey, false)) }
    var otherCurrency by remember(state) { mutableStateOf(state.getBoolean(showOtherCurrencyKey, false)) }
    val develop = state.getBoolean(developKey, false)
    val modes = visibleDonateSortModes(showDetail)
    val activeMode = if (sortMode in modes) sortMode else DonateSortMode.Time
    val ordered = remember(data, showDetail, otherCurrency, activeMode, reverse, develop) {
        data?.ordered(showDetail, otherCurrency, activeMode, reverse, develop).orEmpty()
    }
    val rows = remember(ordered, query) { ordered.searchDonations(query) }
    // 展开面板只改变可见高度，搜索、排序或筛选条件改变才回到首项。
    ScrollAppListToTopOnChange(listState, query, activeMode, reverse, showDetail, otherCurrency)

    val filters = listOf(
        AppFilterChip(stringResource(R.string.donate_detailed_data), showDetail, {
            showDetail = !showDetail
            state.set(showDetailedKey, showDetail)
        }, ready),
        AppFilterChip(stringResource(R.string.donate_other_currency), otherCurrency, {
            otherCurrency = !otherCurrency
            state.set(showOtherCurrencyKey, otherCurrency)
        }, ready),
    )
    val coui = LocalUiMode.current == UiMode.Coui
    val style = currentUiStyle()
    val locale = LocalConfiguration.current.locales[0]
    val format = remember(locale) {
        NumberFormat.getNumberInstance(locale).apply {
            minimumFractionDigits = 2
            maximumFractionDigits = 6
        }
    }
    val controls: @Composable () -> Unit = {
        Column(Modifier.fillMaxWidth()) {
            if (coui) {
                var expanded by rememberSaveable { mutableStateOf(false) }
                val expand: (Boolean) -> Unit = {
                    expanded = it
                    if (!it) query = ""
                }
                BackHandler(enabled = expanded) { expand(false) }
                val shadow by animateFloatAsState(
                    if (listState.canScrollBackward) 1f else 0f, label = "donateSearchShadow",
                )
                // 直接取顶栏的背景源，标题和搜索框都在模糊层上方。
                SearchBar(
                    modifier = Modifier.padding(bottom = 4.dp),
                    state = rememberCouiSearchBarState(expanded),
                    query = query,
                    onQueryChange = { query = it },
                    onExpandedChange = expand,
                    placeholder = stringResource(R.string.donate_search_hint),
                    cancelText = stringResource(R.string.cancel),
                    clearDescription = stringResource(R.string.clear),
                    shadowProgress = shadow,
                    enabled = ready,
                )
            } else {
                AppSearchBar(
                    modifier = Modifier.pageInset().padding(top = 8.dp),
                    query = query,
                    onQueryChange = { query = it },
                    placeholder = stringResource(R.string.donate_search_hint),
                    enabled = ready,
                )
            }
            AppSortFilterPanel(
                visible = panelOpen,
                modifier = Modifier.pageInset().padding(top = AppListHeadSpec.FieldToPanelGap, bottom = 4.dp),
                sortLabels = modes.map { stringResource(it.labelRes) },
                sortMode = modes.indexOf(activeMode),
                onSortChange = { sortMode = modes[it] },
                reverse = reverse,
                onReverseChange = { reverse = !reverse },
                enabled = ready,
                filterContent = { AppFilterChips(filters) },
            )
        }
    }
    PageScaffold(
        title = title,
        onBack = onBack,
        collapseEnabled = false,
        topBarSearch = if (coui) controls else null,
        actions = {
            val description = stringResource(R.string.appinfo_sort_and_filter)
            val modifier = Modifier.semantics { selected = panelOpen }
            val toggle = { panelOpen = !panelOpen }
            if (coui) {
                CouiTopBarIconButton(onClick = toggle, enabled = ready, modifier = modifier) {
                    CouiIcon(
                        modifier = Modifier.size(24.dp),
                        imageVector = CouiIcons.Filled.ListFilter,
                        contentDescription = description,
                        tint = if (panelOpen) CouiTheme.colorScheme.accentOnSurface else CouiTheme.colorScheme.onSurface,
                    )
                }
            } else {
                IconButton(onClick = toggle, enabled = ready, modifier = modifier) {
                    Icon(
                        painter = painterResource(R.drawable.baseline_filter_list_24),
                        contentDescription = description,
                        tint = if (panelOpen) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                    )
                }
            }
        },
    ) { padding ->
        val gap = CouiPageDefaults.groupSpacing / 2
        val spacing = PaddingValues(top = gap, bottom = LocalShellBottomInset.current + gap)
        // 保留 Scaffold 的动态 PaddingValues，让列表测量时读到本帧的面板高度。
        val listPadding = if (coui) padding + spacing else spacing
        Column(
            Modifier.fillMaxSize().consumeWindowInsets(padding)
                .then(if (coui) Modifier else Modifier.padding(padding)),
        ) {
            if (!coui) controls()
            val inset = if (coui) padding.calculateTopPadding() else 0.dp
            CompositionLocalProvider(LocalPageTopInset provides inset) {
                style.RefreshBox(
                    isRefreshing = refreshing,
                    onRefresh = onRefresh,
                    enabled = ready,
                    modifier = Modifier.fillMaxSize(),
                ) {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        state = listState,
                        contentPadding = listPadding,
                        verticalArrangement = Arrangement.spacedBy(style.listRowSpacing),
                        overscrollEffect = style.overscrollEffect(),
                    ) {
                        if (rows.isEmpty()) {
                            item(key = "status") {
                                Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
                                    when {
                                        !ready -> currentPrefStyle().Progress(Modifier.size(28.dp))
                                        data == null -> PrefRowSummary(stringResource(R.string.net_download_error))
                                        else -> PrefRowSummary(stringResource(R.string.search_no_results))
                                    }
                                }
                            }
                        }
                        itemsIndexed(rows, contentType = { _, _ -> "donation" }) { index, entry ->
                            Box(Modifier.pageInset()) {
                                AppItem(index, rows.size) {
                                    if (coui) DonateRow(entry, format)
                                    else MaterialItemContainer { DonateRow(entry, format) }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DonateRow(entry: Donation, format: NumberFormat) {
    val money = format.format(entry.money)
    val amount = when (entry.unit) {
        "RMB" -> "¥$money"
        "$" -> "\$$money"
        else -> "$money ${entry.unit}"
    }
    val edge = LocalCouiRowEdge.current ?: CouiRowEdge.None
    SelectionContainer {
        Row(
            Modifier.fillMaxWidth().padding(top = edge.top, bottom = edge.bottom)
                .heightIn(min = 40.dp).semantics(mergeDescendants = true) {}
                .padding(horizontal = CouiPageDefaults.rowPadding, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Column(Modifier.weight(1f)) {
                PrefRowTitle(text = entry.name, maxLines = 1, overflow = TextOverflow.MiddleEllipsis)
                if (entry is DonateDetailInfo) {
                    val detail = listOf(entry.time, entry.channel).filter { it.isNotBlank() }.joinToString(" · ")
                    if (detail.isNotEmpty()) PrefRowSummary(detail, maxLines = 2)
                }
            }
            if (LocalUiMode.current == UiMode.Coui) {
                CouiText(
                    text = amount, kind = CouiTextKind.ItemValue, textAlign = TextAlign.End,
                    color = CouiTheme.colorScheme.accentOnSurface,
                )
            } else {
                Text(text = amount, color = MaterialTheme.colorScheme.primary, textAlign = TextAlign.End)
            }
        }
    }
}
