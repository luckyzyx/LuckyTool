package com.luckyzyx.luckytool.ui.compose

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberOverscrollEffect
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.itos.coui.icon.Icon as CouiIcon
import com.luckyzyx.luckytool.ui.compose.components.coui.CouiIconsExt
import com.itos.coui.layout.CouiPageDefaults
import com.itos.coui.scroll.rememberCouiOverscrollEffect
import com.itos.coui.text.CouiTextKind
import com.itos.coui.text.Text as CouiText
import com.itos.coui.theme.CouiTheme
import com.luckyzyx.luckytool.R
import com.luckyzyx.luckytool.ui.compose.components.material.LocalShellBottomInset
import com.luckyzyx.luckytool.ui.compose.components.AppItem
import com.luckyzyx.luckytool.ui.compose.components.AppListItem
import com.luckyzyx.luckytool.ui.compose.components.AppRowIconSize
import com.luckyzyx.luckytool.ui.compose.components.PrefRowChevron
import com.luckyzyx.luckytool.ui.compose.components.PrefRowSummary
import com.luckyzyx.luckytool.ui.compose.components.PrefRowTitle
import com.luckyzyx.luckytool.ui.compose.components.couiLeadingIcon
import com.luckyzyx.luckytool.ui.compose.components.currentPrefStyle
import com.luckyzyx.luckytool.ui.compose.components.currentUiStyle
import com.luckyzyx.luckytool.ui.shell.LocalCategoryBadgeColors
import com.luckyzyx.luckytool.ui.theme.LocalUiMode
import com.luckyzyx.luckytool.ui.theme.UiMode
import com.luckyzyx.luckytool.utils.AppIconCache

/**
 * 功能行摘要最多两行：摘要是「该页前三个功能标题」，一行装不下三个就已截断成省略号，
 * 两行能完整露出前三个标题；再长也没有信息增量，仍按省略号收尾。
 */
private const val FUNCTION_SUMMARY_MAX_LINES = 2

@Immutable
internal data class FunctionRow(
    /** 功能页在 PageRegistry 中的注册键，同时作为列表项的稳定 key */
    val pageKey: String,
    /** 行标题（页面标题） */
    val title: String,
    /** 该页前三个功能标题拼成的摘要；页面无条目时为 null，不显示副标题 */
    val summary: String?,
    /** null = 分类页（应用相关/状态栏相关/…），渲染 [categoryBadges] 徽标而不是 App 图标 */
    val packName: String?,
)

/** 应用式功能列表：稳定行标识、48dp 图标，单行标题与最多两行摘要。 */
@Composable
internal fun FunctionList(
    rows: List<FunctionRow>,
    padding: PaddingValues,
    onOpenPage: (pageKey: String, title: String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val listState = rememberLazyListState()
    // 顶栏高度（padding 的 top）放进列表 contentPadding：视口铺满整屏，
    // 滚动中的行能进入顶栏下方；水平与底部内边距仍留在视口外。
    val layoutDirection = LocalLayoutDirection.current
    val listModifier = modifier
        .fillMaxSize()
        .consumeWindowInsets(padding)
        .padding(
            start = padding.calculateStartPadding(layoutDirection),
            end = padding.calculateEndPadding(layoutDirection),
            bottom = padding.calculateBottomPadding(),
        )
    val contentPadding = PaddingValues(
        start = 16.dp,
        end = 16.dp,
        // 首张分段卡片与折叠顶栏之间的距离由外观样式给（Material 为 0，仍贴着顶栏起排）
        top = padding.calculateTopPadding() + currentUiStyle().groupSpacing,
        bottom = 16.dp + LocalShellBottomInset.current,
    )
    // 跟手回弹：一个 OverscrollEffect 只能挂在一个 LazyColumn 上，因此在这里取好后传下去。
    val listOverscroll = currentUiStyle().overscrollEffect()
    LazyColumn(
        state = listState,
        modifier = listModifier,
        contentPadding = contentPadding,
        // 段间距由外观样式给：COUI 行自带分段卡片，段间不能留缝，否则一张卡片被切断
        verticalArrangement = Arrangement.spacedBy(currentUiStyle().listRowSpacing),
        overscrollEffect = listOverscroll,
    ) {
        itemsIndexed(
            items = rows,
            key = { _, row -> row.pageKey },
            contentType = { _, _ -> "function" },
        ) { index, row ->
            val onClick = { onOpenPage(row.pageKey, row.title) }
            AppItem(index, rows.size, leadingIconSize = AppRowIconSize) {
                AppListItem(
                    onClick = onClick,
                    iconSize = AppRowIconSize,
                    // 行内标题/说明/箭头按外观线取各自的字体与配色，行容器仍由 AppListItem 决定
                    headlineContent = { PrefRowTitle(row.title, maxLines = 1) },
                    supportingContent = row.summary?.let { summary ->
                        { PrefRowSummary(summary, maxLines = FUNCTION_SUMMARY_MAX_LINES) }
                    },
                    leadingContent = { FunctionRowIcon(row) },
                    trailingContent = { PrefRowChevron() },
                )
            }
        }
    }
}

/** 行首图标：分类页画分类徽标，应用页画该 App 图标。 */
@Composable
private fun FunctionRowIcon(row: FunctionRow) {
    Box(Modifier.size(AppRowIconSize), contentAlignment = Alignment.Center) {
        val packName = row.packName
        if (packName == null) {
            CategoryBadgeIcon(categoryBadges[row.pageKey])
        } else {
            AppIcon(packName)
        }
    }
}

/** 应用图标：按 48dp 尺寸读 AppIconCache 位图，加载完成后淡入，未就绪时不占位。 */
@Composable
private fun AppIcon(packName: String) {
    val context = LocalContext.current
    val size = with(LocalDensity.current) { 48.dp.roundToPx() }
    val iconState = remember(context, packName, size) {
        AppIconCache.state(context, packName, size)
    }
    val icon = iconState.value
    val alpha = remember(iconState) { Animatable(if (icon != null) 1f else 0f) }
    LaunchedEffect(icon) {
        if (icon != null && alpha.value < 1f) alpha.animateTo(1f, tween(150))
    }
    if (icon != null) {
        Image(
            bitmap = icon,
            contentDescription = null,
            modifier = Modifier.fillMaxSize().graphicsLayer { this.alpha = alpha.value },
        )
    }
}

/**
 * 分类徽标外框：槽位是 48dp，但应用图标的位图自带透明留白（自适应图标可见内容约 72/108），
 * 实心方块铺满 48dp 会显得比 App 图标大一圈，故缩到 42dp。
 */
private val CategoryBadgeSize = 42.dp

/** 徽标内的图标槽占外框的 2/3，COUI 图形在槽内按行首比例缩放。 */
private val CategoryBadgeGlyphSize = 28.dp

/** 徽标圆角：随外框等比缩放 */
private val CategoryBadgeCornerSize = 10.dp

/**
 * 分类徽标：圆角对齐应用图标的可见裁切，整体尺寸与应用图标一致。
 *
 * 默认用 [CategoryBadge] 的固定色（多彩）；关闭「多彩分类图标」后退化成主题色单色徽标。
 */
@Composable
private fun CategoryBadgeIcon(badge: CategoryBadge?) {
    val colorful = LocalCategoryBadgeColors.current
    // 徽标底色与前景由外观样式给：多彩时用分类自带的颜色，单色时用主题色的容器/前景色对
    val badgeColors = currentPrefStyle().iconBadgeColors(colorful, badge?.color)
    val background = badgeColors.container
    val foreground = badgeColors.content
    Box(
        modifier = Modifier
            .size(CategoryBadgeSize)
            .clip(RoundedCornerShape(CategoryBadgeCornerSize))
            .background(background),
        contentAlignment = Alignment.Center,
    ) {
        if (LocalUiMode.current == UiMode.Coui) {
            CouiIcon(
                painter = painterResource(badge?.lucideRes ?: R.drawable.nav_layout_grid_filled),
                contentDescription = null,
                tint = foreground,
                modifier = Modifier.size(CategoryBadgeGlyphSize).couiLeadingIcon(),
            )
        } else {
            Icon(
                imageVector = badge?.icon ?: Icons.Filled.Apps,
                contentDescription = null,
                tint = foreground,
                modifier = Modifier.size(CategoryBadgeGlyphSize),
            )
        }
    }
}
