package com.luckyzyx.luckytool.ui.compose.components

import androidx.compose.ui.unit.dp
import com.itos.coui.layout.CouiPageDefaults
import com.itos.coui.search.CouiSearchBarDefaults
import com.itos.coui.topappbar.CouiTopAppBarDefaults

/**
 * 应用列表头部（搜索条 + 排序筛选面板）的统一尺寸标准。
 *
 * 应用选择器、多应用、缩放窗口、深色模式、隐藏应用意图和 Material 捐赠列表共用内联搜索条。
 * COUI 捐赠列表使用顶栏搜索条，排序和过滤面板与应用选择器共用。
 *
 * 搜索条的尺寸不自己定，直接取库的 [CouiSearchBarDefaults]：库里的 [com.itos.coui.search.SearchBar] 是顶栏浮层形态、
 * 需要独立的采样背景源。没有独立背景源的正文与弹层使用同尺寸的内联条。
 */
internal object AppListHeadSpec {

    /**
     * 搜索条高度。
     *
     * 取 56dp（Material 搜索栏的标准高度）：库内胶囊只有 40dp（[CouiSearchBarDefaults.surfaceHeight]），
     * 内联条横跨整页放置，沿用 48dp 或更低会显得扁，和下方分段卡片行的体量不匹配。
     * 应用选择器与四个应用列表页共用同一个高度，弹层与整页里的搜索框观感保持一致。
     */
    val FieldHeight = 56.dp

    /**
     * 整页正文以搜索条为首项时，搜索条上方预留的避让间距。
     *
     * COUI 固定顶栏的背景（模糊与渐变）比它的布局高度多向下画一段
     * （[CouiTopAppBarDefaults.bottomExtension]，当前 12dp），而页面正文从顶栏布局底边开始排，
     * 首项不带页面级上沿留白时会被这段模糊带盖住。这里取一档分组间距（16dp）：模糊带在搜索条上方结束，
     * 搜索条上沿的留白也与其他页面首张分组卡片（[CouiPageDefaults.groupSpacing] / [CouiPageDefaults.categoryTopSpacing]）一致；
     * 库把延伸段调大时跟随取更大值，保证搜索条始终落在模糊带之外。Material 线没有顶栏模糊，不使用这段留白。
     */
    val PageTopGap = maxOf(CouiTopAppBarDefaults.bottomExtension, CouiPageDefaults.groupSpacing)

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