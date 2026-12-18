package com.luckyzyx.luckytool.hook.scopes.systemui

import android.view.View
import android.widget.LinearLayout
import androidx.core.view.isVisible
import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.kavaref.extension.VariousClass
import com.highcapable.yukihookapi.extension.kavaref.hook
import com.highcapable.yukihookapi.extension.kavaref.toClass
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.highcapable.yukihookapi.hook.log.YLog
import com.luckyzyx.luckytool.utils.getOSVersionCode

/**
 * 恢复编辑磁贴页的布局行数。
 *
 * 旧版本隐藏「更多」标签，并把顶部区域高度放大到 4/3，让每行能排下更多磁贴。
 */
object RestorePageLayoutRowCountForEditTiles : YukiBaseHooker() {

    /** 日志统一前缀 */
    private const val TAG = "RestorePageLayoutRowCountForEditTiles"

    /** 拦截 OplusQSCustomizer 的构造与资源更新，调整编辑磁贴页的标签可见性与顶部区域高度。 */
    override fun onHook() {
        val osCode = getOSVersionCode

        //Source OplusQSCustomizer
        VariousClass(
            "com.oplusos.systemui.qs.customize.OplusQSCustomizer",  //C13
            "com.oplus.systemui.qs.customize.OplusQSCustomizer"  //C14
        ).toClass().resolve().apply {
            if (osCode < 34) {
                firstConstructor { parameterCount = 2 }.hook {
                    after {
                        // 隐藏「更多」标签给磁贴行腾空间；字段缺失时跳过，保持宿主原样
                        val label = firstFieldOrNull { name = "mMoreFunctionLabel" }
                            ?: run {
                                YLog.debug("$TAG mMoreFunctionLabel not found")
                                return@after
                            }
                        label.of(instance).get<View>()?.isVisible = false
                    }
                }
            }
            firstMethod { name = "updateResources" }.hook {
                after {
                    // 顶部区域高度放大到 4/3，每行可容纳更多磁贴；字段或布局参数类型不符时跳过
                    val top = firstFieldOrNull { name = "mRecyclerViewTop" }
                        ?: run {
                            YLog.debug("$TAG mRecyclerViewTop not found")
                            return@after
                        }
                    val view = top.of(instance).get<View>() ?: return@after
                    val params = view.layoutParams as? LinearLayout.LayoutParams ?: return@after
                    params.height = (params.height / 3) * 4
                    view.layoutParams = params
                }
            }
        }
    }
}