package com.luckyzyx.luckytool.hook.scopes.systemui

import android.annotation.SuppressLint
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import com.highcapable.kavaref.KavaRef.Companion.asResolver
import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.kavaref.extension.VariousClass
import com.highcapable.yukihookapi.extension.kavaref.hook
import com.highcapable.yukihookapi.extension.kavaref.toClass
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.highcapable.yukihookapi.hook.log.YLog
import com.luckyzyx.luckytool.utils.ModulePrefs
import com.luckyzyx.luckytool.utils.getOSVersionCode
import com.luckyzyx.luckytool.utils.getScreenOrientation
import com.luckyzyx.luckytool.utils.safeOfNull

/**
 * 修复磁贴两侧未对齐：按宿主版本分别安装竖屏（osCode ≤ 26）与横屏的留白修正 hook，
 * 通过改写头部面板或 QS 滚动容器的左右 padding，使磁贴左右对称贴齐屏幕边缘。
 */
object FixTileAlignBothSides : YukiBaseHooker() {
    /** 读取宿主版本，osCode ≤ 26 时额外启用竖屏溢出修正，并总是安装横屏修正 */
    override fun onHook() {
        val osCode = getOSVersionCode
        if (osCode <= 26) loadHooker(HookTileAlignVertical)
        loadHooker(HookTileAlignHorizontal)
    }

    /** 竖屏磁贴两侧对齐修正：hook QuickStatusBarHeader.updateHeadersPadding，结束后按资源值重设头部面板左右 padding */
    private object HookTileAlignVertical : YukiBaseHooker() {
        /** 拦截头部 padding 更新完成后，按 qs_header_panel_side_padding 资源重设 mHeaderQsPanel 左右留白 */
        @SuppressLint("DiscouragedApi")
        override fun onHook() {
            //Source QuickStatusBarHeader 竖屏溢出
            //Search quick_qs_panel -> qs_header_panel_side_padding 24dp
            "com.android.systemui.qs.QuickStatusBarHeader".toClass().resolve().apply {
                firstMethod { name = "updateHeadersPadding" }.hook {
                    after {
                        //运行期按实例取头部面板，字段缺失时记录并跳过
                        val headerPanel = firstFieldOrNull { name = "mHeaderQsPanel" }
                            ?.of(instance)?.get<LinearLayout>()
                        if (headerPanel == null) {
                            YLog.error("FixTileAlignBothSides mHeaderQsPanel field not found")
                            return@after
                        }
                        headerPanel.apply {
                            val qsHeaderPanelSidePadding = safeOfNull {
                                resources.getDimensionPixelSize(
                                    resources.getIdentifier(
                                        "qs_header_panel_side_padding", "dimen",
                                        packageName
                                    )
                                )
                            } ?: return@after
                            setViewPadding(qsHeaderPanelSidePadding)
                        }
                    }
                }
            }
        }
    }

    /** 横屏磁贴两侧对齐修正：hook QS 界面状态更新，按方向设置 QSPanelScrollView 的左右留白 */
    private object HookTileAlignHorizontal : YukiBaseHooker() {
        /** 读取自定义磁贴开关与横屏列数，hook updateQsState 在状态更新后调整滚动容器左右 padding */
        @SuppressLint("DiscouragedApi")
        override fun onHook() {
            val isCustomTile = preferences(ModulePrefs).getBoolean("control_center_tile_enable", false)
            val columnHorizontal = preferences(ModulePrefs).getInt("tile_columns_horizontal_c13", 4)

            //宿主 QS 辅助类，onHook 内解析一次，运行期回调只做 OrNull 查询
            val qsFragmentHelperClass = VariousClass(
                "com.oplusos.systemui.qs.helper.QSFragmentHelper", //C13
                "com.oplus.systemui.qs.helper.QSFragmentHelper" //C14
            ).toClass().resolve()

            //Source QSFragmentHelper 横屏溢出
            //Search expanded_qs_scroll_view -> qs_brightness_mirror_side_padding / qs_bottom_side_padding 24dp
            VariousClass(
                "com.android.systemui.qs.QSFragment", //C13
                "com.oplus.systemui.qs.OplusQSFragment", //C13
                "com.oplus.systemui.qs.OplusQSImpl" //C14 C15
            ).toClass().resolve().apply {
                firstMethod { name = "updateQsState" }.hook {
                    after {
                        //运行期取 helper 单例与滚动容器，任一步缺失都记录日志并跳过
                        val getInstance = qsFragmentHelperClass
                            .firstMethodOrNull { name = "getInstance" }
                        if (getInstance == null) {
                            YLog.error("FixTileAlignBothSides QSFragmentHelper.getInstance not found")
                            return@after
                        }
                        val qSFragmentHelper = getInstance.invoke() ?: return@after
                        val scrollView = qSFragmentHelper.asResolver()
                            .firstFieldOrNull { name = "mQSPanelScrollView" }
                            ?.get<ViewGroup>()
                        if (scrollView == null) {
                            YLog.error("FixTileAlignBothSides mQSPanelScrollView field not found")
                            return@after
                        }
                        scrollView.apply {
                            getScreenOrientation(this) {
                                if (it) setViewPadding(0)
                                else {
                                    val qsBrightnessMirrorSidePadding = safeOfNull {
                                        resources.getDimensionPixelSize(
                                            resources.getIdentifier(
                                                "qs_brightness_mirror_side_padding",
                                                "dimen",
                                                packageName
                                            )
                                        )
                                    } ?: return@getScreenOrientation
                                    //只有自定义磁贴且横屏列数超过 4 时才应用修正留白
                                    if (isCustomTile && columnHorizontal > 4) setViewPadding(
                                        qsBrightnessMirrorSidePadding
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    /** 同时设置 View 左右 padding，上下保持原值 */
    private fun View.setViewPadding(leftAndRight: Int) {
        setPadding(
            leftAndRight, paddingTop,
            leftAndRight, paddingBottom
        )
    }
}