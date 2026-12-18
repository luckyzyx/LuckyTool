package com.luckyzyx.luckytool.hook.scopes.systemui

import android.view.View
import android.view.ViewGroup
import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.kavaref.extension.VariousClass
import com.highcapable.yukihookapi.extension.kavaref.intercept
import com.highcapable.yukihookapi.extension.kavaref.toClass
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.highcapable.yukihookapi.hook.log.YLog
import com.luckyzyx.luckytool.hook.utils.sysui.MediaPlayerDataUtils
import com.luckyzyx.luckytool.hook.utils.sysui.QSFeatureOptionUtils
import com.luckyzyx.luckytool.utils.A13
import com.luckyzyx.luckytool.utils.ModulePrefs
import com.luckyzyx.luckytool.utils.SDK
import com.luckyzyx.luckytool.utils.getOSVersionCode
import com.luckyzyx.luckytool.utils.getScreenOrientation

/**
 * 控制中心磁贴行列数：按设置改写快速设置面板未展开列数、展开行列数与横屏列数，
 * 并按 Android 版本分发到 C13+（TileLayout 新结构）或 C12 旧结构 hooker；支持横屏自动扩展行数。
 */
object ControlCenterTiles : YukiBaseHooker() {
    /** 设置页与 hooker 之间的回调，用于把显示模式变更实时同步给已加载的布局 hooker；未挂载时可空 */
    var callback: ((key: String, value: String) -> Unit)? = null

    /** 读取自定义磁贴开关，开启后按 Android 版本加载对应布局 hooker */
    override fun onHook() {
        val isEnable = preferences(ModulePrefs).getBoolean("control_center_tile_enable", false)
        if (!isEnable) return
        if (SDK >= A13) loadHooker(ControlCenterTilesLayout)
        else loadHooker(ControlCenterTilesLayoutC12)
    }

    /** Android 13+ 磁贴布局：拦截 QuickQSPanel/TileLayout 的列数与行数方法，并按是否存在 updateMaxRows 区分新旧行数实现 */
    object ControlCenterTilesLayout : YukiBaseHooker() {
        /** 读取行列数与媒体模式设置，安装快速面板、行数与列数三组 hook */
        override fun onHook() {
            val osCode = getOSVersionCode

            val columnUnexpandedVerticalC13 =
                preferences(ModulePrefs).getInt("tile_unexpanded_columns_vertical_c13", 5)
            val rowExpandedVerticalC13 =
                preferences(ModulePrefs).getInt("tile_expanded_rows_vertical_c13", 3)
            val columnExpandedVerticalC13 =
                preferences(ModulePrefs).getInt("tile_expanded_columns_vertical_c13", 4)
            val columnHorizontal = preferences(ModulePrefs).getInt("tile_columns_horizontal_c13", 4)
            //媒体播放器模式（0 关闭/2 固定 2 行/3 无媒体时 2 行）
            var mediaMode = preferences(ModulePrefs).getString("set_media_player_display_mode", "0")
            //横屏自动扩展行数开关，仅 C13+ 生效，dataChannel 回调实时更新
            var autoExpandTile = osCode >= 30 && preferences(ModulePrefs).getBoolean(
                "auto_expand_tile_rows_horizontal", false
            )
            dataChannel.wait<Boolean>("auto_expand_tile_rows_horizontal") { autoExpandTile = it }

            callback = { key: String, value: String ->
                when (key) {
                    "set_media_player_display_mode" -> mediaMode = value
                }
            }

            //期望行数：竖屏取设置值，横屏按自动扩展规则，返回 null 表示不改
            val resolveRows: (View) -> Int? = { view ->
                var vertical = true
                getScreenOrientation(view) { vertical = it }
                if (vertical) rowExpandedVerticalC13 else when {
                    !autoExpandTile -> null
                    else -> {
                        //运行期安全获取 ClassLoader，缺失或查询异常时回落 null（不改行数）
                        val loader = hostClassLoader
                        if (loader == null) {
                            YLog.error("ControlCenterTiles hostClassLoader unavailable")
                            null
                        } else runCatching {
                            when {
                                QSFeatureOptionUtils(loader).isSupportVolumeSeekBar() -> null
                                mediaMode == "2" -> 2
                                mediaMode == "3" -> {
                                    if (MediaPlayerDataUtils(loader).getMediaDataStatus() == null) 2
                                    else null
                                }
                                else -> null
                            }
                        }.onFailure {
                            YLog.error("ControlCenterTiles resolveRows failed", it)
                        }.getOrNull()
                    }
                }
            }

            //Source QuickQSPanel
            VariousClass(
                "com.android.systemui.qs.QuickQSPanel",
                "com.android.systemui.qs.deprecated.QuickQSPanel"
            ).toClass().resolve().apply {
                firstMethod { name = "getNumQuickTiles" }.intercept {
                    columnUnexpandedVerticalC13
                }
            }

            //Source TileLayout
            VariousClass(
                "com.android.systemui.qs.TileLayout",
                "com.android.systemui.qs.deprecated.TileLayout"
            ).toClass().resolve().apply {
                val updateMaxRowsMethod = firstMethodOrNull { name = "updateMaxRows" }
                if (updateMaxRowsMethod != null) {
                    val mRows = firstFieldOrNull { name = "mRows" }
                    if (mRows == null) {
                        YLog.error("ControlCenterTiles mRows field not found")
                    } else updateMaxRowsMethod.intercept {
                        val newRows = resolveRows(instance<ViewGroup>())
                            ?: return@intercept proceed()
                        val field = mRows.copy().of(instance)
                        val oldRows = field.get<Int>() ?: return@intercept proceed()
                        field.set(newRows)
                        //返回是否发生变化，让宿主在行数变化时继续走原流程刷新布局
                        oldRows != newRows
                    }
                } else {
                    //ColorOS17 移除了 updateMaxRows：行数改由 PagedTileLayout.onMeasure 按可用高度计算，
                    //再夹取到 [mMinRows, mMaxAllowedRows]，故测量前临时改写首页这两个字段，测量后还原
                    //mMinRows/mMaxAllowedRows 声明在 TileLayout，页面实例本身是 TileLayout 子类，
                    //故这两个字段从 TileLayout 取，只有 mPages 声明在 PagedTileLayout
                    val mMinRows = firstFieldOrNull { name = "mMinRows" } ?: return@apply
                    val mMaxAllowedRows =
                        firstFieldOrNull { name = "mMaxAllowedRows" } ?: return@apply
                    val pagedScope = VariousClass(
                        "com.android.systemui.qs.PagedTileLayout",
                        "com.android.systemui.qs.deprecated.PagedTileLayout"
                    ).toClass().resolve()
                    val mPages = pagedScope.firstFieldOrNull { name = "mPages" } ?: return@apply
                    pagedScope.firstMethod { name = "onMeasure" }.intercept {
                        //onMeasure 无返回值，恒走原实现，仅在测量期间临时改字段
                        val view = instanceOrNull<ViewGroup>() ?: return@intercept proceed()
                        val newRows = resolveRows(view) ?: return@intercept proceed()
                        val page = mPages.copy().of(instance).get<ArrayList<*>>()
                            ?.firstOrNull() ?: return@intercept proceed()
                        val minRows = mMinRows.copy().of(page)
                        val maxAllowedRows = mMaxAllowedRows.copy().of(page)
                        val oldMinRows = minRows.get<Int>() ?: return@intercept proceed()
                        val oldMaxAllowedRows =
                            maxAllowedRows.get<Int>() ?: return@intercept proceed()
                        //已是目标行数时不必重写字段，直接走原实现
                        if (oldMinRows == newRows && oldMaxAllowedRows == newRows) {
                            return@intercept proceed()
                        }
                        minRows.set(newRows)
                        maxAllowedRows.set(newRows)
                        try {
                            proceed()
                        } finally {
                            //测量结束后还原宿主行数范围，避免影响后续测量
                            minRows.set(oldMinRows)
                            maxAllowedRows.set(oldMaxAllowedRows)
                        }
                    }
                }

                val mColumns = firstField { name = "mColumns" }
                //新版本用 updateColumns，旧版本用 setMaxColumns；都缺失时记录并跳过列数 hook
                val columnsMethod = firstMethodOrNull { name = "updateColumns" }
                    ?: firstMethodOrNull { name = "setMaxColumns" }
                if (columnsMethod == null) {
                    YLog.error("ControlCenterTiles updateColumns/setMaxColumns not found")
                    return@apply
                }
                columnsMethod.intercept {
                    val view = instance<ViewGroup>()
                    var vertical = true
                    getScreenOrientation(view) { vertical = it }
                    val newColumns =
                        if (vertical) columnExpandedVerticalC13 else columnHorizontal
                    val field = mColumns.copy().of(view)
                    val oldColumns = field.get<Int>() ?: return@intercept proceed()
                    field.set(newColumns)
                    oldColumns != newColumns
                }
            }
        }
    }

    /** Android 12 及以下磁贴布局：拦截 QuickQSPanel.getNumQuickTiles 与 TileLayout.updateColumns，按屏幕方向返回设置列数 */
    object ControlCenterTilesLayoutC12 : YukiBaseHooker() {
        /** 读取未展开与展开状态的横竖屏列数设置，安装两个列数 hook */
        override fun onHook() {
            val columnUnexpandedVertical =
                preferences(ModulePrefs).getInt("tile_unexpanded_columns_vertical", 6)
            val columnUnexpandedHorizontal =
                preferences(ModulePrefs).getInt("tile_unexpanded_columns_horizontal", 6)
            val columnExpandedVertical =
                preferences(ModulePrefs).getInt("tile_expanded_columns_vertical", 4)
            val columnExpandedHorizontal =
                preferences(ModulePrefs).getInt("tile_expanded_columns_horizontal", 6)

            //Source QuickQSPanel
            "com.android.systemui.qs.QuickQSPanel".toClass().resolve().apply {
                firstMethod { name = "getNumQuickTiles" }.intercept {
                    var orientation: Boolean? = null
                    getScreenOrientation(instance<View>()) { orientation = it }
                    when (orientation) {
                        true -> columnUnexpandedVertical
                        false -> columnUnexpandedHorizontal
                        //方向未知时放行原实现
                        else -> proceed()
                    }
                }
            }

            //Source TileLayout
            "com.android.systemui.qs.TileLayout".toClass().resolve().apply {
                firstMethod { name = "updateColumns" }.intercept {
                    val view = instance<ViewGroup>()
                    var orientation: Boolean? = null
                    getScreenOrientation(view) { orientation = it }
                    when (orientation) {
                        null -> proceed()
                        else -> {
                            //运行期按实例取列数字段，缺失时记录日志并放行原实现
                            val field = firstFieldOrNull { name = "mColumns" }
                            if (field == null) {
                                YLog.error("ControlCenterTiles mColumns field not found")
                                return@intercept proceed()
                            }
                            val boundField = field.of(view)
                            val oldColumns = boundField.get<Int>()
                            val newColumns = if (orientation == true) columnExpandedVertical
                            else columnExpandedHorizontal
                            boundField.set(newColumns)
                            oldColumns != newColumns
                        }
                    }
                }
            }
        }
    }
}