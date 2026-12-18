package com.luckyzyx.luckytool.hook.statusbar

import android.content.Context
import android.view.Gravity
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import com.highcapable.betterandroid.ui.extension.view.parent
import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.kavaref.extension.VariousClass
import com.highcapable.yukihookapi.extension.kavaref.hook
import com.highcapable.yukihookapi.extension.kavaref.intercept
import com.highcapable.yukihookapi.extension.kavaref.toClass
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.highcapable.yukihookapi.hook.log.YLog
import com.luckyzyx.luckytool.utils.A13
import com.luckyzyx.luckytool.utils.ModulePrefs
import com.luckyzyx.luckytool.utils.SDK
import com.luckyzyx.luckytool.utils.getOSVersionCode
import com.luckyzyx.luckytool.utils.getScreenOrientation

/**
 * 状态栏布局 hooker：在 SystemUI 进程内重排状态栏左右与中间区域，并支持自定义边距和兼容模式。
 * 仅 Android 13（SDK 33）生效。
 */
@Suppress("UNUSED_VARIABLE", "DiscouragedApi")
object StatusBarLayout : YukiBaseHooker() {

    /** 日志前缀，用于记录运行期可选字段缺失与写入失败。 */
    private const val TAG = "StatusBarLayout"

    /** 左侧区域当前生效的水平内边距（px），随状态栏视图重建与自定义边距配置更新。 */
    private var statusBarLeftMargin: Int = 0
    /** 右侧区域当前生效的水平内边距（px）。 */
    private var statusBarRightMargin: Int = 0
    /** 状态栏顶部内边距（px）。 */
    private var statusBarTopMargin: Int = 0
    /** 状态栏底部内边距（px）。 */
    private var statusBarBottomMargin: Int = 0

    /** 读取布局模式与边距配置，安装状态栏区域重组、刘海测量与锁屏状态栏边距相关 hook。 */
    override fun onHook() {
        if (SDK != A13) return
        // 重排后的左/中/右容器与状态栏根视图在 onViewCreated 回调中重建，方向变化时据此刷新边距
        var mLeftLayout: LinearLayout? = null
        var mRightLayout: LinearLayout? = null
        var mCenterLayout: LinearLayout?
        var mStatusBar: ViewGroup? = null

        // 布局模式："0" 不重排，其余值启用三区域重排
        val layoutMode = preferences(ModulePrefs).getString("statusbar_layout_mode", "0")

        // 兼容模式只调整宿主原有左右容器边距，不拆改视图层级
        val isCompatibleMode =
            preferences(ModulePrefs).getBoolean("statusbar_layout_compatible_mode", false)
        // 兼容模式下左侧/右侧容器的自定义内边距（dp）
        val leftMargin =
            preferences(ModulePrefs).getInt("statusbar_layout_left_margin", 0)
        val rightMargin =
            preferences(ModulePrefs).getInt("statusbar_layout_right_margin", 0)

        /** 按当前屏幕方向给重排后的左右区域与状态栏应用自定义内边距；横屏时清空左右边距。 */
        fun updateCustomLayout(context: Context) {
            getScreenOrientation(context) {
                if (it) {
                    mLeftLayout?.setPadding(statusBarLeftMargin, 0, 0, 0)
                    mRightLayout?.setPadding(0, 0, statusBarRightMargin, 0)
                    mStatusBar?.setPadding(0, statusBarTopMargin, 0, statusBarBottomMargin)
                } else {
                    mLeftLayout?.setPadding(0, 0, 0, 0)
                    mRightLayout?.setPadding(0, 0, 0, 0)
                }
            }
        }

        /** 兼容模式下按屏幕方向调整宿主原有左右容器的内边距，不改变宿主布局结构。 */
        fun updateDefaultLayout(context: Context, leftView: ViewGroup?, rightView: ViewGroup?) {
            if (!isCompatibleMode) return
            getScreenOrientation(context) {
                if (it) {
                    leftView?.setPadding(leftMargin, 0, 0, 0)
                    rightView?.setPadding(0, 0, rightMargin, 0)
                } else {
                    leftView?.setPadding(0, 0, 0, 0)
                    rightView?.setPadding(0, 0, 0, 0)
                }
            }
        }

        /** 兼容模式开启时用配置中的非零左右边距覆盖当前边距值。 */
        fun setCustomMargin() {
            if (!isCompatibleMode) return
            if (leftMargin != 0) statusBarLeftMargin = leftMargin
            if (rightMargin != 0) statusBarRightMargin = rightMargin
        }

        //Source ScreenDecorations
        "com.android.systemui.ScreenDecorations\$DisplayCutoutView".toClass().resolve().apply {
            firstMethod {
                name = "boundsFromDirection"
                parameterCount = 3
            }.hook {
                before {
                    if (isCompatibleMode) arg(1).set(0)
                }
            }
        }

        //Source CollapsedStatusBarFragment
        VariousClass(
            "com.android.systemui.statusbar.phone.CollapsedStatusBarFragment", //A12
            "com.android.systemui.statusbar.phone.fragment.CollapsedStatusBarFragment" //C13
        ).toClass().resolve().apply {
            firstMethod {
                name = "onViewCreated"
                parameterCount = 2
            }.hook {
                after {
                    // 缺少根视图时保持宿主原布局，不做后续重排
                    val phoneStatusBarView = arg(0).get<ViewGroup>() ?: return@after
                    val context = phoneStatusBarView.context
                    val res = phoneStatusBarView.resources
                    val statusBarId = res?.getIdentifier(
                        "status_bar", "id",
                        packageName
                    )
                    val statusBarContentsId =
                        res?.getIdentifier("status_bar_contents", "id", packageName)

                    val statusBarLeftSideId =
                        res?.getIdentifier(
                            "status_bar_left_side", "id",
                            packageName
                        )
                    val clockId = res?.getIdentifier("clock", "id", packageName)
                    val systemPromptViewId =
                        res?.getIdentifier("system_prompt_view", "id", packageName)
                    val notificationIconAreaInnerId =
                        res?.getIdentifier(
                            "notification_icon_area_inner", "id",
                            packageName
                        )

                    val systemIconAreaId = res?.getIdentifier(
                        "system_icon_area", "id",
                        packageName
                    )
                    val statusIconsId = res?.getIdentifier(
                        "statusIcons", "id",
                        packageName
                    )
                    val batteryId = res?.getIdentifier("battery", "id", packageName)

                    mStatusBar =
                        statusBarId?.let { phoneStatusBarView.findViewById(it) } ?: return@after
                    val statusBarContents: ViewGroup? =
                        statusBarContentsId?.let { phoneStatusBarView.findViewById(it) }
                    val statusBarLeftSide: ViewGroup? =
                        statusBarLeftSideId?.let { phoneStatusBarView.findViewById(it) }
                    val clock: TextView? = clockId?.let { phoneStatusBarView.findViewById(it) }
                    val systemPromptView: ImageView? =
                        systemPromptViewId?.let { phoneStatusBarView.findViewById(it) }
                    val notificationIconAreaInner: ViewGroup? =
                        notificationIconAreaInnerId?.let { phoneStatusBarView.findViewById(it) }
                    val systemIconArea: ViewGroup? =
                        systemIconAreaId?.let { phoneStatusBarView.findViewById(it) }
                    val statusIcons: ViewGroup? =
                        statusIconsId?.let { phoneStatusBarView.findViewById(it) }
                    val battery: ViewGroup? =
                        batteryId?.let { phoneStatusBarView.findViewById(it) }

                    mLeftLayout = LinearLayout(context).apply {
                        layoutParams = LinearLayout.LayoutParams(
                            0, LinearLayout.LayoutParams.MATCH_PARENT, 1.0f
                        )
                        gravity = Gravity.START or Gravity.CENTER_VERTICAL
                    }

                    mCenterLayout = LinearLayout(context).apply {
                        layoutParams = LinearLayout.LayoutParams(
                            LinearLayout.LayoutParams.WRAP_CONTENT,
                            LinearLayout.LayoutParams.MATCH_PARENT
                        )
                        gravity = Gravity.CENTER or Gravity.CENTER_VERTICAL
                    }

                    mRightLayout = LinearLayout(context).apply {
                        layoutParams = LinearLayout.LayoutParams(
                            0, LinearLayout.LayoutParams.MATCH_PARENT, 1.0f
                        )
                        gravity = Gravity.END or Gravity.CENTER_VERTICAL
                    }

                    if (layoutMode == "0" && isCompatibleMode) {
                        setCustomMargin()
                        updateDefaultLayout(context, statusBarLeftSide, systemIconArea)
                        return@after
                    }
                    if (layoutMode.isBlank() || layoutMode == "0") return@after

                    clock?.parent()?.removeView(clock)
                    statusBarLeftSide?.parent()?.removeView(statusBarLeftSide)
                    systemIconArea?.parent()?.removeAllViews()

                    statusBarLeftSide?.layoutParams = ViewGroup.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
                    )

                    mLeftLayout.addView(statusBarLeftSide)
                    mCenterLayout.addView(clock)
                    mRightLayout.addView(systemIconArea)

                    statusBarContents?.addView(mLeftLayout, 0)
                    statusBarContents?.addView(mCenterLayout)
                    statusBarContents?.addView(mRightLayout)

                    statusBarLeftMargin = mStatusBar.paddingLeft
                    statusBarRightMargin = mStatusBar.paddingRight
                    statusBarTopMargin = mStatusBar.paddingTop
                    statusBarBottomMargin = mStatusBar.paddingBottom

                    setCustomMargin()
                    updateCustomLayout(context)
                }
            }
            firstMethod { name = "onDestroyView" }.intercept { if (layoutMode != "0" && getOSVersionCode == 26) null else proceed() }
        }

        //Source PhoneStatusBarView
        "com.android.systemui.statusbar.phone.PhoneStatusBarView".toClass().resolve().apply {
            firstMethod { name = "updateLayoutForCutout" }.hook {
                after {
                    if (isCompatibleMode) updateCustomLayout(instance<ViewGroup>().context)
                }
            }
        }

        //Source KeyguardStatusBarViewExImpl
        "com.oplus.systemui.statusbar.phone.KeyguardStatusBarViewExImpl".toClass().resolve().apply {
            // 预解析锁屏状态栏左侧容器字段，运行期回调内不再做抛错式查找
            val leftContViewField = firstFieldOrNull {
//                keyguardStatusbarLeftContView / keyguardStatusBarLeftContView
                name {
                    it.startsWith("keyguardStatus")
                    it.endsWith("LeftContView")
                }
            }
            firstMethod { name = "onFinishInflate" }.hook {
                after {
                    //keyguard_status_bar_contents
                    if (!isCompatibleMode) return@after
                    val field = leftContViewField
                    if (field == null) {
                        YLog.error("$TAG keyguard 状态栏左侧容器字段缺失，跳过边距设置")
                        return@after
                    }
                    runCatching {
                        field.copy().of(instance).get<ViewGroup>()?.setPadding(leftMargin, 0, 0, 0)
                    }.onFailure {
                        YLog.error("$TAG keyguard 状态栏左侧容器边距设置失败", it)
                    }
                }
            }
        }
    }
}