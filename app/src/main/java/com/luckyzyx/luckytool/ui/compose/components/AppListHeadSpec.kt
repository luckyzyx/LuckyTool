package com.luckyzyx.luckytool.ui.compose.components

import androidx.compose.ui.unit.dp
import com.itos.coui.search.CouiSearchBarDefaults

/**
 * 应用列表头部（搜索条 + 排序筛选面板）的统一尺寸标准。
 *
 * 六个入口——应用选择器、多应用、缩放窗口、深色模式、隐藏应用意图、捐赠列表——共用这一份：
 * 要调高度、留白、图标，只改这里，六个入口一起变；页面里不要再写这几个字面量。
 *
 * 搜索条的尺寸不自己定，直接取库的 [CouiSearchBarDefaults]：库里的 [com.itos.coui.search.SearchBar] 是顶栏浮层形态、
 * 要采样背景源，进不了页面正文与弹层；内置一条同尺寸的内联条，才能和顶栏搜索条长成一个样。
 */
internal object AppListHeadSpec {

    /**
     * 搜索条高度。
     *
     * 刻意比库内胶囊的 40dp（[CouiSearchBarDefaults.surfaceHeight]）高：
     * 库里的搜索条在无障碍树里报出来的触控节点是 48dp（535dpi 机器上 160px），
     * 内联条按 48dp 做，和用户在 demo 里量到的高度一致。
     * 不用整条动画区域的高度（52dp），常驻搜索条没有展开/收起动画，会多出一圈空白。
     */
    val FieldHeight = 48.dp

    /** 搜索条内图标的绘制尺寸（放大镜、清除叉、筛选键同档）。 */
    val FieldIconSize = CouiSearchBarDefaults.iconSize

    /**
     * 图标槽宽度。
     *
     * 库内搜索条的前后图标都占一个 36dp 的槽、图标居中，所以放大镜的落点是「槽宽一半」而不是「左边距」。
     * 本组件的行尾按钮也占同一个槽，前后图标才对称。
     */
    val FieldIconSlot = CouiSearchBarDefaults.innerIconSlot

    /** 图标槽与胶囊边缘之间的留白。 */
    val FieldIconStart = CouiSearchBarDefaults.iconStart

    /**
     * 胶囊右内边距。
     *
     * 库内是 textEnd = 4dp，那是给顶栏搜索条的取消胶囊留的位置；这条内联条行尾只有一个动作图标，
     * 4dp 会让图标贴着圆角，所以收到 10dp（图标离边缘 18dp）。
     */
    val FieldEndInset = 10.dp

    /** 清除键的圆形底直径（库内是图标槽的一半）。 */
    val FieldClearCircleSize = 18.dp

    /** 清除键叉号尺寸：库内用矢量路径画的，比圆形底小一圈才不顶边。 */
    val FieldClearGlyphSize = 10.dp

    /**
     * 搜索条与它上方那张卡片（本列表的开关行）之间。
     *
     * 比分组间距小一档：开关是这一组内容的标题行，和搜索条读作一个整体。
     * 页面不要再各自补 Spacer —— 分类留白与手写留白叠起来，这段会变成 32dp。
     */
    val CardToFieldGap = 8.dp

    /**
     * 搜索条与排序筛选面板之间。
     *
     * 面板本身不带外边距，由父容器给这段间隔：列表页用它 Column 的 spacedBy，
     * 弹层里交给面板自己的 modifier。
     */
    val FieldToPanelGap = 8.dp

    /** 面板内：分节标题与它下面那一行之间。 */
    val PanelTitleGap = 4.dp

    /** 面板内：排序段与筛选段之间。 */
    val PanelSectionGap = 12.dp

    /**
     * 面板内：筛选片之间的间距，横竖同值。
     *
     * 竖排也走它：FlowRow 换行后的行距默认是 0，片多折成两行时会上下贴住。
     */
    val PanelChipGap = 10.dp

    /** 搜索头（含展开的面板）与下方列表之间。 */
    val HeadToListGap = 12.dp
}
