package com.luckyzyx.luckytool.ui.compose.special

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.itos.coui.backdrop.ProvideCouiBackdrop
import com.itos.coui.backdrop.couiBackdrop
import com.itos.coui.backdrop.rememberCouiBackdrop
import com.itos.coui.chip.Chip
import com.itos.coui.chip.CouiChipDefaults
import com.itos.coui.icon.Icon as CouiIcon
import com.itos.coui.icons.CouiIcons
import com.itos.coui.layout.CouiPageDefaults
import com.itos.coui.search.CouiSearchBarDefaults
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
import com.luckyzyx.luckytool.ui.compose.components.LocalPageTopInset
import com.luckyzyx.luckytool.ui.compose.components.PrefRowSummary
import com.luckyzyx.luckytool.ui.compose.components.PrefRowTitle
import com.luckyzyx.luckytool.ui.compose.components.ScrollAppListToTopOnChange
import com.luckyzyx.luckytool.ui.compose.components.SortFilterHead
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
internal fun DonateList(data: DonateRows?, ready: Boolean, state: PrefState, listState: LazyListState) {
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
    ScrollAppListToTopOnChange(listState, query, panelOpen, activeMode, reverse, showDetail, otherCurrency)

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
    val top = LocalPageTopInset.current
    val backdrop = if (coui) rememberCouiBackdrop() else null
    val locale = LocalConfiguration.current.locales[0]
    val format = remember(locale) {
        NumberFormat.getNumberInstance(locale).apply {
            minimumFractionDigits = 2
            maximumFractionDigits = 6
        }
    }
    Box(Modifier.fillMaxSize()) {
        // 只有滚动中的名单是采样源。搜索栏与筛选键在同级浮层中，共用这份背景。
        val source = if (backdrop != null) {
            Modifier.couiBackdrop(backdrop).background(CouiPageDefaults.themeColors().background)
        } else Modifier
        LazyColumn(
            modifier = Modifier.fillMaxSize().then(source),
            state = listState,
            contentPadding = PaddingValues(
                top = top + if (coui) CouiSearchBarDefaults.height + 8.dp else 8.dp,
                bottom = LocalShellBottomInset.current + 8.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(style.listRowSpacing),
            overscrollEffect = style.overscrollEffect(),
        ) {
            item(key = "controls") {
                if (coui) {
                    AnimatedVisibility(visible = panelOpen) {
                        Column(
                            Modifier.pageInset().padding(bottom = AppListHeadSpec.HeadToListGap),
                            verticalArrangement = Arrangement.spacedBy(AppListHeadSpec.PanelSectionGap),
                        ) {
                            val sort = modes.map { mode ->
                                AppFilterChip(stringResource(mode.labelRes), mode == activeMode, { sortMode = mode }, ready)
                            }
                            val direction = AppFilterChip(
                                stringResource(R.string.appinfo_reverse), reverse, { reverse = !reverse }, ready,
                            )
                            DonateChips(stringResource(R.string.appinfo_sort_by), sort + direction)
                            DonateChips(stringResource(R.string.appinfo_filter), filters)
                        }
                    }
                } else {
                    SortFilterHead(
                        modifier = Modifier.pageInset().padding(bottom = AppListHeadSpec.HeadToListGap),
                        query = query,
                        onQueryChange = { query = it },
                        sortLabels = modes.map { stringResource(it.labelRes) },
                        sortIndex = modes.indexOf(activeMode),
                        onSortIndexChange = { sortMode = modes[it] },
                        reverse = reverse,
                        onReverseChange = { reverse = !reverse },
                        panelOpen = panelOpen,
                        onPanelToggle = { panelOpen = !panelOpen },
                        enabled = ready,
                        placeholder = stringResource(R.string.donate_search_hint),
                        filterContent = { AppFilterChips(filters) },
                    )
                }
            }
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
        if (backdrop != null) {
            ProvideCouiBackdrop(backdrop) {
                Row(
                    Modifier.fillMaxWidth().padding(top = top, end = CouiSearchBarDefaults.horizontalMargin),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    var expanded by rememberSaveable { mutableStateOf(false) }
                    val expand: (Boolean) -> Unit = {
                        expanded = it
                        if (!it) query = ""
                    }
                    BackHandler(enabled = expanded) { expand(false) }
                    SearchBar(
                        modifier = Modifier.weight(1f),
                        state = rememberCouiSearchBarState(expanded),
                        query = query,
                        onQueryChange = { query = it },
                        onExpandedChange = expand,
                        placeholder = stringResource(R.string.donate_search_hint),
                        cancelText = stringResource(R.string.cancel),
                        clearDescription = stringResource(R.string.clear),
                        backdrop = backdrop,
                        enabled = ready,
                    )
                    CouiTopBarIconButton(
                        modifier = Modifier.size(CouiSearchBarDefaults.surfaceHeight).semantics { selected = panelOpen },
                        onClick = { panelOpen = !panelOpen },
                        enabled = ready,
                    ) {
                        CouiIcon(
                            modifier = Modifier.size(CouiSearchBarDefaults.iconSize),
                            imageVector = CouiIcons.Filled.ListFilter,
                            contentDescription = stringResource(R.string.appinfo_sort_and_filter),
                            tint = if (panelOpen) CouiTheme.colorScheme.accentOnSurface else CouiTheme.colorScheme.onSurface,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun DonateChips(title: String, chips: List<AppFilterChip>) {
    val colors = CouiChipDefaults.colors()
    val selectedColors = colors.copy(
        container = CouiTheme.colorScheme.accent.copy(alpha = .15f),
        content = CouiTheme.colorScheme.accentOnSurface,
    )
    Column(verticalArrangement = Arrangement.spacedBy(AppListHeadSpec.PanelTitleGap)) {
        PrefRowSummary(title)
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(AppListHeadSpec.PanelChipGap),
            verticalArrangement = Arrangement.spacedBy(AppListHeadSpec.PanelChipGap),
        ) {
            chips.forEach { chip ->
                Chip(
                    modifier = Modifier.semantics { selected = chip.selected },
                    onClick = chip.onClick,
                    enabled = chip.enabled,
                    colors = if (chip.selected) selectedColors else colors,
                ) {
                    CouiText(text = chip.label, kind = CouiTextKind.Chip)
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
    SelectionContainer {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 40.dp).semantics(mergeDescendants = true) {}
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
