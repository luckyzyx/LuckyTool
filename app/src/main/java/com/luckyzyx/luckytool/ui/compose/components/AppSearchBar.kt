package com.luckyzyx.luckytool.ui.compose.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import com.itos.coui.button.CouiButtonDefaults
import com.itos.coui.icon.Icon as CouiIcon
import com.itos.coui.icons.CouiIcons
import com.itos.coui.search.CouiSearchBarDefaults
import com.itos.coui.shape.CouiCapsuleShape
import com.itos.coui.text.CouiTextKind
import com.itos.coui.text.rememberCouiTextStyle
import com.itos.coui.theme.CouiTheme
import com.luckyzyx.luckytool.R
import com.luckyzyx.luckytool.ui.theme.LocalUiMode
import com.luckyzyx.luckytool.ui.theme.UiMode

/**
 * 应用列表页与选择器共用的内联搜索条：前置放大镜 + 受控输入 + 可选清除 + 可选排序筛选入口。
 *
 * 库里的 [com.itos.coui.search.SearchBar] 是「常驻搜索 + 分裂取消胶囊」的顶栏浮层形态，要自己的采样背景源，
 * 放进页面正文或弹层会取不到背景而抛错；所以这里自己画一条，但尺寸与着色照抄库的搜索条：
 * 图标尺寸与图标槽、胶囊形状、底色与清除键的圆形底取自 [CouiSearchBarDefaults]，
 * 搜索条高度与间距见 [AppListHeadSpec]，material 线只换配色，版式一致。
 *
 * - [onFilterClick] 为 null 时不出筛选入口（只搜索、不排序时用）。
 * - 输入非空才出清除键，点击即回调空串，清空动作由页面自己落库。
 * - [filterActive] 只影响着色：面板展开时强调色，收起时次级色。
 * - [placeholder] 为 null 时用统一的本地化提示语（应用名或包名），页面不必各写一句。
 */
@Composable
internal fun AppSearchBar(
    query: String,
    onQueryChange: (String) -> Unit,
    placeholder: String? = null,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    filterActive: Boolean = false,
    onFilterClick: (() -> Unit)? = null,
) {
    val colors = appSearchFieldColors(enabled)
    val source = remember { MutableInteractionSource() }
    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(AppListHeadSpec.FieldHeight)
            .clip(colors.shape)
            .background(colors.fill)
            .padding(start = AppListHeadSpec.FieldIconStart, end = AppListHeadSpec.FieldEndInset),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // 图标槽与库内搜索条同宽：放大镜的落点因此和顶栏搜索条一致，不随右侧按钮宽度漂移
        Box(Modifier.size(AppListHeadSpec.FieldIconSlot), contentAlignment = Alignment.Center) {
            SearchLeadingIcon(tint = colors.hint)
        }
        Box(Modifier.weight(1f)) {
            if (query.isEmpty()) {
                Text(
                    text = placeholder ?: stringResource(R.string.appinfo_search_hint),
                    style = colors.text.copy(color = colors.hint),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            BasicTextField(
                state = rememberSyncedTextFieldState(query, onQueryChange),
                modifier = Modifier.fillMaxWidth(),
                enabled = enabled,
                textStyle = colors.text,
                lineLimits = TextFieldLineLimits.SingleLine,
                interactionSource = source,
                cursorBrush = SolidColor(colors.accent),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            )
        }
        if (query.isNotEmpty()) {
            ClearSearchButton(onClick = { onQueryChange("") }, enabled = enabled, colors = colors)
        }
        if (onFilterClick != null) {
            SearchSlotIcon(
                onClick = onFilterClick,
                contentDescription = stringResource(R.string.appinfo_sort_and_filter),
                enabled = enabled,
                couiIcon = CouiIcons.Filled.ListFilter,
                materialIcon = R.drawable.baseline_filter_list_24,
                tint = if (filterActive) colors.accent else colors.hint,
            )
        }
    }
}

/** 搜索条一行内的配色与字体：版式两条线共用，这里只按线取语义色、字体与胶囊形状。 */
private class AppSearchFieldColors(
    /** 胶囊底色。 */
    val fill: Color,
    /** 强调色：输入光标与筛选入口激活态。 */
    val accent: Color,
    /** 提示文字、前置图标与未激活筛选图标的次级色。 */
    val hint: Color,
    /** 输入文字样式，已包含可用态对应的前景色。 */
    val text: TextStyle,
    /** 清除键的圆形底色，压着白色叉号。 */
    val clear: Color,
    /** 胶囊裁剪形状：COUI 线为胶囊，Material 线为圆形。 */
    val shape: Shape,
)

/** 按当前外观线与可用态取搜索条的配色、字体与形状；两条线只差语义色与形状，版式尺寸一致。 */
@Composable
private fun appSearchFieldColors(enabled: Boolean): AppSearchFieldColors = when (LocalUiMode.current) {
    UiMode.Coui -> {
        val scheme = CouiTheme.colorScheme
        val defaults = CouiSearchBarDefaults.colors(CouiTheme.isDark)
        AppSearchFieldColors(
            // 弹层内只叠加中性半透明色，保留面板的背景模糊。
            fill = if (LocalFlatRows.current) CouiButtonDefaults.secondaryColors().surface
                else defaults.fallbackBackground,
            accent = scheme.accent,
            hint = defaults.secondary,
            text = rememberCouiTextStyle(CouiTextKind.Search).copy(
                color = if (enabled) defaults.foreground else defaults.secondary,
            ),
            clear = defaults.clear,
            shape = CouiCapsuleShape,
        )
    }

    UiMode.Material -> {
        val scheme = MaterialTheme.colorScheme
        AppSearchFieldColors(
            fill = scheme.surfaceContainerHigh,
            accent = scheme.primary,
            hint = scheme.onSurfaceVariant,
            text = MaterialTheme.typography.bodyLarge.copy(
                color = if (enabled) scheme.onSurface else scheme.onSurfaceVariant,
            ),
            clear = scheme.onSurface.copy(alpha = 0.26f),
            shape = CircleShape,
        )
    }
}

/** 清除键：库内搜索条是「圆形底 + 白色叉号」，不是裸图标。 */
@Composable
private fun ClearSearchButton(onClick: () -> Unit, enabled: Boolean, colors: AppSearchFieldColors) {
    Box(
        modifier = Modifier
            .size(AppListHeadSpec.FieldIconSlot)
            .clip(CircleShape)
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .size(AppListHeadSpec.FieldClearCircleSize)
                .clip(CircleShape)
                .background(colors.clear),
            contentAlignment = Alignment.Center,
        ) {
            when (LocalUiMode.current) {
                UiMode.Coui -> CouiIcon(
                    imageVector = CouiIcons.Filled.Close,
                    contentDescription = stringResource(R.string.appinfo_clear_search),
                    modifier = Modifier.size(AppListHeadSpec.FieldClearGlyphSize),
                    tint = Color.White,
                )

                UiMode.Material -> Icon(
                    painter = painterResource(R.drawable.ic_baseline_close_24),
                    contentDescription = stringResource(R.string.appinfo_clear_search),
                    modifier = Modifier.size(AppListHeadSpec.FieldClearGlyphSize),
                    tint = Color.White,
                )
            }
        }
    }
}

/** 前置放大镜：图标资源集按外观线选，尺寸与底色由调用方给。 */
@Composable
private fun SearchLeadingIcon(tint: Color) {
    when (LocalUiMode.current) {
        UiMode.Coui -> CouiIcon(
            imageVector = CouiIcons.Outlined.Search,
            contentDescription = null,
            modifier = Modifier.size(AppListHeadSpec.FieldIconSize),
            tint = tint,
        )

        UiMode.Material -> Icon(
            painter = painterResource(R.drawable.ic_baseline_search_24),
            contentDescription = null,
            modifier = Modifier.size(AppListHeadSpec.FieldIconSize),
            tint = tint,
        )
    }
}

/**
 * 行尾动作槽（排序筛选入口）：与图标槽同宽同高，两个按钮在行里的落点一致。
 *
 * 用 36dp 的槽而不是 48dp 的 M3 图标按钮：库内搜索条的动作区就是这么大，
 * 而 M3 图标按钮的最小触控区会把整条撑到 48dp，和库里的观感对不上。
 */
@Composable
private fun SearchSlotIcon(
    onClick: () -> Unit,
    contentDescription: String,
    enabled: Boolean,
    couiIcon: ImageVector,
    materialIcon: Int,
    tint: Color,
) {
    Box(
        modifier = Modifier
            .size(AppListHeadSpec.FieldIconSlot)
            .clip(CircleShape)
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        when (LocalUiMode.current) {
            UiMode.Coui -> CouiIcon(
                imageVector = couiIcon,
                contentDescription = contentDescription,
                modifier = Modifier.size(AppListHeadSpec.FieldIconSize),
                tint = tint,
            )

            UiMode.Material -> Icon(
                painter = painterResource(materialIcon),
                contentDescription = contentDescription,
                modifier = Modifier.size(AppListHeadSpec.FieldIconSize),
                tint = tint,
            )
        }
    }
}