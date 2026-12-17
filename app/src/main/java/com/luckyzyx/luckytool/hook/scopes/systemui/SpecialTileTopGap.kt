package com.luckyzyx.luckytool.hook.scopes.systemui

import android.annotation.SuppressLint
import android.content.Context
import android.view.View
import android.widget.LinearLayout
import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.kavaref.extension.VariousClass
import com.highcapable.yukihookapi.extension.kavaref.hook
import com.highcapable.yukihookapi.extension.kavaref.toClass
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.highcapable.yukihookapi.hook.log.YLog
import com.luckyzyx.luckytool.hook.utils.sysui.QSFeatureOptionUtils
import com.luckyzyx.luckytool.utils.ModulePrefs
import com.luckyzyx.luckytool.utils.dp
import com.luckyzyx.luckytool.utils.getOSVersionCode
import com.luckyzyx.luckytool.utils.getScreenOrientation

/**
 * 调整控制中心特殊磁贴（媒体/亮度区域）的上下间距。
 *
 * 只在宿主没有音量条（音量条会占用这一块布局）时生效，且间距只在横屏下应用：
 * 1. 每次资源更新后把 OplusQSTileMediaContainerController 的 mTopGap / mBottomGap 改成偏好值；
 * 2. Android 11 起在开启「减小亮度条顶部间距」时把 OplusQSBottomImpl 的页指示器下边距设为 6dp。
 */
object SpecialTileTopGap : YukiBaseHooker() {

    /** 日志统一前缀 */
    private const val TAG = "SpecialTileTopGap"

    /** 读取偏好并监听 dataChannel 推送，然后在两个宿主控制器上应用间距。 */
    @SuppressLint("DiscouragedApi")
    override fun onHook() {
        val osCode = getOSVersionCode
        // 顶部间距（dp），dataChannel 运行期推送时更新
        var top = preferences(ModulePrefs).getInt("control_center_special_tile_top_gap", 10)
        dataChannel.wait<Int>("control_center_special_tile_top_gap") { top = it }
        // 底部间距（dp）
        var bottom = preferences(ModulePrefs).getInt("control_center_special_tile_bottom_gap", 0)
        dataChannel.wait<Int>("control_center_special_tile_bottom_gap") { bottom = it }
        // 是否减小亮度条顶部间距
        var smallBrightness =
            preferences(ModulePrefs).getBoolean("decrease_horizontal_brightness_bar_top_gap", false)
        dataChannel.wait<Boolean>("decrease_horizontal_brightness_bar_top_gap") {
            smallBrightness = it
        }

        // 宿主自带音量条时布局不同，不做间距调整
        val loader = hostClassLoader ?: return
        val isSupportVolumeSeekBar = QSFeatureOptionUtils(loader).isSupportVolumeSeekBar()
        if (isSupportVolumeSeekBar) return

        //Source OplusQSTileMediaContainerController
        VariousClass(
            "com.oplusos.systemui.qs.OplusQSTileMediaContainerController", //C13
            "com.oplus.systemui.qs.OplusQSTileMediaContainerController" //C14 C15
        ).toClass().resolve().apply {
            firstMethod { name = "updateResources" }.hook {
                after {
                    // 运行期回调里按 *OrNull 取上下文：缺失就放行，不再调整间距
                    val context = firstMethodOrNull {
                        name = "getContext"; superclass()
                    }?.of(instance)?.invoke<Context>() ?: run {
                        YLog.debug("$TAG getContext not found")
                        return@after
                    }
                    getScreenOrientation(context) {
                        // true 为竖屏，竖屏不需要额外间距
                        if (it) return@getScreenOrientation
                        firstFieldOrNull { name = "mTopGap" }?.of(instance)?.set(top.dp)
                            ?: YLog.debug("$TAG mTopGap not found")
                        firstFieldOrNull { name = "mBottomGap" }?.of(instance)?.set(bottom.dp)
                            ?: YLog.debug("$TAG mBottomGap not found")
                    }
                }
            }
        }

        if (osCode < 30) return

        //Source OplusQSBottomImpl C14 C15
        "com.oplus.systemui.qs.OplusQSBottomImpl".toClass().resolve().apply {
            firstMethod { name = "updateResources" }.hook {
                after {
                    if (!smallBrightness) return@after
                    val mPageIndicator = firstFieldOrNull { name = "mPageIndicator" }
                        ?.of(instance)?.get<View>() ?: return@after
                    getScreenOrientation(mPageIndicator) {
                        // true 为竖屏，竖屏不压缩指示器下边距
                        if (it) return@getScreenOrientation
                        val params = mPageIndicator.layoutParams as? LinearLayout.LayoutParams
                            ?: return@getScreenOrientation
                        params.bottomMargin = 6.dp
                    }
                }
            }
        }
    }
}