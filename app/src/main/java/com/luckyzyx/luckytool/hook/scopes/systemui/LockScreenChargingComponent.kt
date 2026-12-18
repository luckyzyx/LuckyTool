package com.luckyzyx.luckytool.hook.scopes.systemui

import android.content.Context
import android.content.Intent
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.view.allViews
import androidx.core.view.isVisible
import com.highcapable.betterandroid.ui.extension.view.textToString
import com.highcapable.kavaref.KavaRef.Companion.asResolver
import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.kavaref.extension.isSubclassOf
import com.highcapable.yukihookapi.extension.kavaref.hook
import com.highcapable.yukihookapi.extension.kavaref.intercept
import com.highcapable.yukihookapi.extension.kavaref.toClass
import com.highcapable.yukihookapi.extension.kavaref.toClassOrNull
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.highcapable.yukihookapi.hook.log.YLog
import com.luckyzyx.luckytool.hook.utils.IChargerUtils
import com.luckyzyx.luckytool.hook.utils.sysui.BatteryControllerUtils
import com.luckyzyx.luckytool.utils.ModulePrefs
import com.luckyzyx.luckytool.utils.createTextDrawable
import com.luckyzyx.luckytool.utils.getIntProperty
import com.luckyzyx.luckytool.utils.getOSVersionCode
import java.io.StringReader
import java.lang.ref.WeakReference
import java.util.Properties
import java.util.WeakHashMap
import java.util.concurrent.ConcurrentHashMap

/** 已经记录过缺失告警的宿主成员名，避免充电动画每帧回调重复刷日志，进程内持续有效 */
private val chargingMissingLogged = ConcurrentHashMap.newKeySet<String>()

/** 运行期回调缺少可选宿主成员时只记一次日志，调用方随后跳过对应修改或回退原值 */
private fun logChargingMissing(name: String) {
    if (chargingMissingLogged.add(name)) {
        YLog.debug("LockScreenChargingComponent -> 未找到 $name，跳过")
    }
}

/**
 * 锁屏充电动画与瓦数/充电技术文字定制，运行在 SystemUI 进程。
 * 按系统版本选择实现：OS34+ 支持瓦数胶囊、真实充电技术与文本 Logo；
 * OS30-33 适配 C14 的 ChargingLevelAndLogoView 与 OplusChargeAnimImpl；
 * OS26-29 适配 C13 的 ChargingLevelAndLogoView；其余走 C12 的瓦数支持开关。
 */
@Suppress("MayBeConstant")
object LockScreenChargingComponent : YukiBaseHooker() {

    /** 按系统版本加载对应的充电组件 hooker。 */
    override fun onHook() {
        when (getOSVersionCode) {
            in 34..Int.MAX_VALUE -> loadHooker(ChargingComponent)
            in 30..33 -> loadHooker(ChargingComponentC14)
            in 26..29 -> loadHooker(ChargingComponentC13)
            else -> loadHooker(ChargingComponentC12)
        }
    }

    /** OS34+ 与 C14 使用的充电等级与 Logo 视图类名 */
    val ChargeLevelAndLogoView = "com.oplus.charge.view.ChargeLevelAndLogoView"
    /** OS34+ 使用的带边框充电等级与 Logo 视图类名 */
    val FrameChargeLevelAndLogoView = "com.oplus.charge.view.FrameChargeLevelAndLogoView"
    /** 充电工具类名，提供瓦数与充电技术字符串 */
    val ChargeUtil = "com.oplus.charge.util.ChargeUtil"

    /** 充电动画实现类名，C14 及以上使用 */
    val OplusChargeAnimImpl = "com.oplus.charge.viewmodel.OplusChargeAnimImpl"
    /** Realme/FlavorOne 充电动画实现类名，C14 可选 */
    val OplusChargeAnimFlavorOneImpl =
        "com.oplus.systemui.keyguard.charginganim.siphonanim.viewmodel.OplusChargeAnimFlavorOneImpl"
    /** Realme/FlavorOne 充电等级与 Logo 视图类名，C14 可选 */
    val ChargeLevelAndLogoFlavorOneView =
        "com.oplus.systemui.keyguard.charginganim.siphonanim.view.ChargeLevelAndLogoFlavorOneView"

    /** OS34+ 的充电组件实现：完整支持瓦数胶囊、真实充电技术文本、字体加粗与字体文件 Logo。 */
    @Suppress("LocalVariableName")
    private object ChargingComponent : YukiBaseHooker() {

        /** 缓存的宿主充电信息单例（oplusCharger），首次查询充电信息时创建，后续读取协议属性复用 */
        private var oplusCharger: Any? = null

        //最近一次有效瓦数: updateChargeAnim 与 ADDITIONAL_BATTERY_CHANGED 都会更新
        //宿主与广播都可能给出 0 / -1 (这一刻没有数据), 只有有效值才允许覆盖, 否则已知瓦数会被冲成空
        /** 最近一次有效的 cpa 瓦数；只有大于 0 的值才会覆盖 */
        private var lastCpaWattage = 0
        /** 最近一次有效的普通瓦数；优先显示，null 表示尚未拿到有效值 */
        private var lastWattage: Int? = null

        //当前动画的瓦数视图: 广播更新时直接推送到它上面
        /** 当前动画的瓦数 TextView 弱引用；动画更新时写入，广播到达时直接刷新它 */
        private var currentWattageView = WeakReference<TextView?>(null)

        //同一技术视图只挂一次布局监听, 避免每轮刷新重复注册
        /** 技术视图 -> 瓦数视图映射；每个技术视图只注册一次布局监听，WeakHashMap 允许视图回收 */
        private val techWidthSyncTargets = WeakHashMap<View, WeakReference<TextView>>()

        //技术视图上已绘制的 (drawable, 名称): 宿主重设官方图标后两者对不上才重画,
        //动画每帧都走一遍时不至于每帧重建 bitmap 并触发一次布局
        /** 技术视图已绘制的 (drawable, 名称) 记录；两者都未变化时跳过重画，避免每帧重建 bitmap */
        private val drawnTech = WeakHashMap<ImageView, Pair<Drawable, String>>()

        /**
         * 让瓦数视图与充电技术视图等宽并水平居中.
         *
         * 宽度跟技术视图走: 技术视图是按官方图标尺寸绘制的, 瓦数胶囊跟着它才不会跟官方布局错位;
         * 技术视图尺寸在布局阶段才确定, 所以首次对齐后继续监听它的布局变化.
         * 技术视图还没排布出来 (宽度为 0) 时不设宽度, 保持宿主原本的尺寸, 避免白底被压成瓦数文案宽度.
         */
        private fun TextView.matchTechWidth(techView: View?) {
            if (techView == null || techView === this) return
            gravity = Gravity.CENTER
            syncToTechWidth(techView)
            if (techWidthSyncTargets[techView]?.get() === this) return
            techWidthSyncTargets[techView] = WeakReference(this)
            techView.addOnLayoutChangeListener { view, _, _, _, _, _, _, _, _ ->
                techWidthSyncTargets[view]?.get()?.syncToTechWidth(view)
            }
        }

        /** 让瓦数视图宽度不小于技术视图宽度与自身文字宽度中的较大值，避免文字顶到白色背景边缘。 */
        private fun TextView.syncToTechWidth(techView: View) {
            val techWidth = techView.width
            if (techWidth <= 0) return
            val textWidth = paint.measureText(textToString()).toInt() +
                    paddingLeft + paddingRight
            syncWidth(maxOf(techWidth, textWidth))
        }

        /** 把技术视图的图标换成同尺寸的文字 drawable；同一 drawable 与文字已绘制过时直接复用，避免每帧重建。 */
        private fun ImageView.setTechnologyText(context: Context, text: String) {
            val drawn = drawnTech[this]
            if (drawn != null && drawn.first === drawable && drawn.second == text) return
            //当前 drawable 就是官方图标 (或其尺寸), 按它换算名称的绘制尺寸
            val official = drawable
            val textDrawable = createTextDrawable(
                context, text,
                official?.intrinsicWidth ?: 0,
                official?.intrinsicHeight ?: 0
            )
            setImageDrawable(textDrawable)
            drawnTech[this] = textDrawable to text
        }

        /**
         * 结合无线充电状态、充电协议（usb_fast_chg_type / pps）与模块识别到的充电技术，
         * 生成要显示的真实充电技术名称；hostClassLoader 为空时返回 null 跳过替换。
         */
        private fun technologyTextOf(view: Any): String? {
            val resolver = view.asResolver()
            val isWirelessCharge = resolver.firstFieldOrNull { name = "isWirelessCharge" }
                ?.get<Boolean>() ?: false
            val chargerTechnology = resolver.firstFieldOrNull { name = "chargerTechnology" }
                ?.get<Int>() ?: -1
            val chargeInfo = getChargeInfo()
            val loader = hostClassLoader ?: run {
                logChargingMissing("hostClassLoader")
                return null
            }
            return BatteryControllerUtils(loader).getTechnologyName(
                chargerTechnology,
                chargeInfo.getIntProperty("usb_fast_chg_type", 0),
                chargeInfo.getIntProperty("battery_ppschg_ing", 0),
                isWirelessCharge
            )
        }

        /** 宽度未测出来（GONE 或首帧）或与当前一致时直接返回，避免重复设置宽度触发无效布局。 */
        private fun TextView.syncWidth(width: Int) {
            if (width <= 0) return
            val params = layoutParams ?: return
            if (params.width == width) return
            params.width = width
            layoutParams = params
        }

        /** 读取并监听充电相关配置，解析可选宿主方法后在各充电视图与 ChargeUtil 上安装 hook。 */
        override fun onHook() {
            // 是否把充电数字字体加粗
            var userTypeface =
                preferences(ModulePrefs).getBoolean("lock_screen_charging_use_user_typeface", false)
            dataChannel.wait<Boolean>("lock_screen_charging_use_user_typeface") {
                userTypeface = it
            }
            // 充电文本 Logo 样式："0" 跟随系统，"1" 强制显示文本，"2" 强制隐藏
            var textLogo =
                preferences(ModulePrefs).getString("set_lock_screen_charging_text_logo_style", "0")
            dataChannel.wait<String>("set_lock_screen_charging_text_logo_style") { textLogo = it }
            // 是否显示真实充电技术名称
            var showRealTech = preferences(ModulePrefs).getBoolean(
                "lock_screen_show_real_charging_technology", false
            )
            dataChannel.wait<Boolean>("lock_screen_show_real_charging_technology") {
                showRealTech = it
            }
            // 是否强制显示充电瓦数
            var showWattage = preferences(ModulePrefs).getBoolean(
                "force_lock_screen_charging_show_wattage", false
            )
            dataChannel.wait<Boolean>("force_lock_screen_charging_show_wattage") {
                showWattage = it
            }
            // 是否用文字重绘充电技术图标
            var drawTechnology = preferences(ModulePrefs).getBoolean(
                "replace_charging_technology_drawing_style", false
            )
            dataChannel.wait<Boolean>("replace_charging_technology_drawing_style") {
                drawTechnology = it
            }

            // 先探测宿主版本具备哪些方法，决定安装哪些兼容分支
            val ChargeUtilCLazz = ChargeUtil.toClass()
            val hasShowWattage = ChargeUtilCLazz.resolve().firstMethodOrNull {
                name = "getShowWattage"
            } != null
            val hasTechnologyStrForFrameCharge = ChargeUtilCLazz.resolve().firstMethodOrNull {
                name = "getTechnologyStrForFrameCharge"
            } != null
            val hasShowWattageForFrameCharge = ChargeUtilCLazz.resolve().firstMethodOrNull {
                name = "getShowWattageForFrameCharge"
            } != null

            val ChargeLevelAndLogoView = ChargeLevelAndLogoView.toClass()
            val hasUpdateChargeTechImage = ChargeLevelAndLogoView.resolve().firstMethodOrNull {
                name = "updateChargeTechImage"
            } != null

            //OplusBatteryService: 注册监听器缓存瓦数, 与 StatusBarBatteryInfoNotify 一致
            //该广播在 C15 C16 C17 框架中均携带 chargewattage/cpa_charge_wattage
            // 生命周期回调不向宿主抛异常：关闭失败上抛，并在广播接收内自行兜底
            registerAppLifecycle(throwToHostOnFailure = false) {
                registerReceiver("android.intent.action.ADDITIONAL_BATTERY_CHANGED") { _: Context, intent: Intent ->
                    runCatching { onWattageBroadcast(intent) }
                        .onFailure { YLog.error("LockScreenChargingComponent -> onWattageBroadcast", it) }
                }
            }

            //Source ChargingLevelAndLogoView
            ChargeLevelAndLogoView.resolve().apply {
                firstMethod { name = "showCNChargeTechLogo" }.hook {
                    before {
                        // 按配置强制显示/隐藏中文充电技术 Logo，跟随系统时放行原实现
                        result = when (textLogo) {
                            "1" -> true
                            "2" -> false
                            else -> return@before
                        }
                    }
                }
                if (hasUpdateChargeTechImage) {
                    //排在原实现之后: 取官方技术图标的尺寸, 名称按同样大小绘制, 这一行才不会因为名称长短变形
                    firstMethod { name = "updateChargeTechImage" }.hook {
                        after {
                            if (!drawTechnology) return@after
                            val chargeTechLogo = firstFieldOrNull { name = "chargeTechLogo" }
                                ?.of(instance)?.get<ImageView>() ?: run {
                                logChargingMissing("chargeTechLogo")
                                return@after
                            }
                            // 取不到充电技术名时保留官方图标
                            technologyTextOf(instance)?.let {
                                chargeTechLogo.setTechnologyText(instance<ViewGroup>().context, it)
                            }
                        }
                    }
                }
                firstMethod { name = "updateChargeAnim" }.hook {
                    after {
                        val oplusChargeInfo = args.firstOrNull {
                            it?.javaClass?.simpleName == "OplusChargeInfo"
                        } ?: return@after
                        if (showWattage || drawTechnology) {
                            val layout = firstFieldOrNull { name = "techWattageLayout" }
                                ?.of(instance)?.get<View>()
                            if (layout == null) logChargingMissing("techWattageLayout")
                            else layout.isVisible = true
                        }

                        if (showWattage && !hasShowWattage) {
                            val chargeWattageView = firstFieldOrNull { name = "chargeWattage" }
                                ?.of(instance)?.get<TextView>()?.apply {
                                isVisible = true
                                gravity = Gravity.CENTER
                                setPadding(paddingLeft, paddingTop, paddingRight, 3)
                            }
                            if (chargeWattageView == null) logChargingMissing("chargeWattage")
                            val origin = oplusChargeInfo.asResolver()
                                .firstMethodOrNull { name = "getChargeWattageOrigin" }
                            val cpaWattage = origin?.invoke<Int>() ?: run {
                                if (origin == null) logChargingMissing("getChargeWattageOrigin")
                                0
                            }
                            val wattageMethod = oplusChargeInfo.asResolver()
                                .firstMethodOrNull { name = "getChargeWattage" }
                            val wattage = wattageMethod?.invoke<String>()?.toIntOrNull()
                            if (wattageMethod == null) logChargingMissing("getChargeWattage")

                            //记录当前视图, 供广播直接刷新
                            currentWattageView = WeakReference(chargeWattageView)
                            chargeWattageView?.text = resolveWattageText(cpaWattage, wattage)
                        }

                        //宿主没有 updateChargeTechImage 时 (旧版 C15/C16) 只能在这里兜底, 每帧都会走到
                        if (drawTechnology && !hasUpdateChargeTechImage) {
                            val chargeTechLogo = firstFieldOrNull { name = "chargeTechLogo" }
                                ?.of(instance)?.get<ImageView>()
                            if (chargeTechLogo == null) {
                                logChargingMissing("chargeTechLogo")
                            } else {
                                chargeTechLogo.isVisible = true
                                technologyTextOf(instance)?.let {
                                    chargeTechLogo.setTechnologyText(instance<ViewGroup>().context, it)
                                }
                            }
                        }

                        //只在技术文案被替换成文字时对齐: 官方技术图标 (如 78x12dp 的超快充矢量图) 比瓦数白底宽得多,
                        //强行等宽会把白色背景撑开, 所以保留宿主自己的宽度
                        if (drawTechnology) {
                            val chargeWattage = firstFieldOrNull { name = "chargeWattage" }
                                ?.of(instance)?.get<TextView>()
                            val chargeTechLogo = firstFieldOrNull { name = "chargeTechLogo" }
                                ?.of(instance)?.get<ImageView>()
                            if (chargeWattage == null) logChargingMissing("chargeWattage")
                            if (chargeTechLogo == null) logChargingMissing("chargeTechLogo")
                            if (chargeWattage != null && chargeTechLogo != null) {
                                chargeWattage.matchTechWidth(chargeTechLogo)
                            }
                        }
                    }
                }
                firstMethod { name = "updateAllIconAndBg" }.hook {
                    before {
                        if (showWattage) {
                            val isShowWattage = firstFieldOrNull { name = "isShowWattage" }
                                ?.of(instance)
                            if (isShowWattage == null) logChargingMissing("isShowWattage")
                            else isShowWattage.set(true)
                        }
                    }
                    //官方技术图标在这里重设 (os15_charge_tech_* 矢量图), 排在后面按它的尺寸重画名称:
                    //updateChargeTechImage 没被调用或排在它之前时, 名称也不会被官方图标盖掉
                    after {
                        if (!drawTechnology) return@after
                        val chargeTechLogo = firstFieldOrNull { name = "chargeTechLogo" }
                            ?.of(instance)?.get<ImageView>() ?: run {
                            logChargingMissing("chargeTechLogo")
                            return@after
                        }
                        technologyTextOf(instance)?.let {
                            chargeTechLogo.setTechnologyText(instance<ViewGroup>().context, it)
                        }
                    }
                }
            }

            //Source FrameChargeLevelAndLogoView
            FrameChargeLevelAndLogoView.toClass().resolve().apply {
                firstMethodOrNull { name = "shouldShowTextLogo" }?.hook {
                    before {
                        result = when (textLogo) {
                            "1" -> true
                            "2" -> false
                            else -> return@before
                        }
                    }
                } ?: run {
                    firstMethod { name = "updateTextLogo" }.hook {
                        before {
                            // 旧版本没有 shouldShowTextLogo，改在刷新文本 Logo 前切换语言标识
                            when (textLogo) {
                                "1" -> {
                                    val locale = firstFieldOrNull { name = "currentLocale" }
                                        ?.of(instance)
                                    if (locale == null) logChargingMissing("currentLocale")
                                    else locale.set("zh-CN")
                                }

                                "2" -> {
                                    val locale = firstFieldOrNull { name = "currentLocale" }
                                        ?.of(instance)
                                    if (locale == null) logChargingMissing("currentLocale")
                                    else locale.set("")
                                }
                                else -> return@before
                            }
                        }
                    }
                }
                firstMethod { name = "updateChargeAnim" }.hook {
                    after {
                        val oplusChargeInfo = lastArg().get() ?: return@after

                        if (showRealTech || showWattage) {
                            val layout = firstFieldOrNull { name = "chargeWattageLayout" }
                                ?.of(instance)?.get<View>()
                            if (layout == null) logChargingMissing("chargeWattageLayout")
                            else layout.isVisible = true
                        }

                        if (showRealTech && !hasTechnologyStrForFrameCharge) {
                            val textLogoView = firstFieldOrNull { name = "textLogo" }
                                ?.of(instance)?.get<TextView>()
                            if (textLogoView == null) logChargingMissing("textLogo")
                            val wireless = oplusChargeInfo.asResolver()
                                .firstMethodOrNull { name = "isWirelessCharge" }
                            val isWirelessCharge = wireless?.invoke<Boolean>() ?: run {
                                if (wireless == null) logChargingMissing("isWirelessCharge")
                                false
                            }
                            val technology = oplusChargeInfo.asResolver()
                                .firstMethodOrNull { name = "getChargerTechnology" }
                            val chargerTechnology = technology?.invoke<Int>() ?: run {
                                if (technology == null) logChargingMissing("getChargerTechnology")
                                0
                            }
                            val chargeInfo = getChargeInfo()
                            val usbFastChgType = chargeInfo.getIntProperty("usb_fast_chg_type", 0)
                            val ppsMode = chargeInfo.getIntProperty("battery_ppschg_ing", 0)
                            textLogoView?.isVisible = true
                            val loader = hostClassLoader
                            if (loader == null) {
                                logChargingMissing("hostClassLoader")
                            } else if (textLogoView != null) {
                                textLogoView.text =
                                    BatteryControllerUtils(loader).getTechnologyName(
                                        chargerTechnology, usbFastChgType, ppsMode, isWirelessCharge
                                    )
                            }
                        }

                        if (showWattage && !hasShowWattageForFrameCharge) {
                            val chargeWattageView = firstFieldOrNull { name = "chargeWattage" }
                                ?.of(instance)?.get<TextView>()
                            if (chargeWattageView == null) logChargingMissing("chargeWattage")
                            val origin = oplusChargeInfo.asResolver()
                                .firstMethodOrNull { name = "getChargeWattageOrigin" }
                            val cpaWattage = origin?.invoke<Int>() ?: run {
                                if (origin == null) logChargingMissing("getChargeWattageOrigin")
                                0
                            }
                            val wattageMethod = oplusChargeInfo.asResolver()
                                .firstMethodOrNull { name = "getChargeWattage" }
                            val wattage = wattageMethod?.invoke<String>()?.toIntOrNull()
                            if (wattageMethod == null) logChargingMissing("getChargeWattage")
                            //记录当前视图, 供广播直接刷新
                            currentWattageView = WeakReference(chargeWattageView)
                            chargeWattageView?.isVisible = true
                            chargeWattageView?.text = resolveWattageText(cpaWattage, wattage)
                        }

                        //同 ChargeLevelAndLogoView: 只有技术文案换成文字时才对齐宽度
                        if (showRealTech) {
                            val chargeWattage = firstFieldOrNull { name = "chargeWattage" }
                                ?.of(instance)?.get<TextView>()
                            val textLogo = firstFieldOrNull { name = "textLogo" }
                                ?.of(instance)?.get<TextView>()
                            if (chargeWattage == null) logChargingMissing("chargeWattage")
                            if (textLogo == null) logChargingMissing("textLogo")
                            if (chargeWattage != null && textLogo != null) {
                                chargeWattage.matchTechWidth(textLogo)
                            }
                        }
                    }
                }
            }

            //Source OplusChargeAnimImpl -> ChargeUtil
            ChargeUtilCLazz.resolve().apply {
                firstMethod {
//                    name = "getChargeLevelTypeFace"
//                    name = "getSansTypeFace"
                    parameters(Context::class)
                    returnType = Typeface::class
                }.hook {
                    after {
                        // 要求自定义字体时把取到的字体统一换成粗体
                        if (!userTypeface) return@after
                        result = Typeface.DEFAULT_BOLD
                    }
                }
                if (hasShowWattage) {
                    firstMethod { name = "getShowWattage"; parameterCount = 3 }.hook {
                        before {
                            if (!showWattage) return@before
                            val cpaWattage = firstArg().get<Int>() ?: 0
                            val wattage = arg(1).get<String>()?.toIntOrNull()
                            result = resolveWattageText(cpaWattage, wattage)
                        }
                    }
                }
                if (hasShowWattageForFrameCharge) {
                    firstMethodOrNull {
                        name = "getShowWattageForFrameCharge"
                        parameterCount = 3
                    }?.hook {
                        before {
                            if (!showWattage) return@before
                            val cpaWattage = firstArg().get<Int>() ?: 0
                            val wattage = arg(1).get<String>()?.toIntOrNull()
                            result = resolveWattageText(cpaWattage, wattage)
                        }
                    }
                }
                if (hasTechnologyStrForFrameCharge) {
                    firstMethod { name = "getTechnologyStrForFrameCharge" }.hook {
                        before {
                            if (!showRealTech) return@before
                            val oplusChargeInfo = lastArg().get() ?: return@before
                            val wireless = oplusChargeInfo.asResolver()
                                .firstMethodOrNull { name = "isWirelessCharge" }
                            val isWirelessCharge = wireless?.invoke<Boolean>() ?: run {
                                if (wireless == null) logChargingMissing("isWirelessCharge")
                                false
                            }
                            val technology = oplusChargeInfo.asResolver()
                                .firstMethodOrNull { name = "getChargerTechnology" }
                            val chargerTechnology = technology?.invoke<Int>() ?: run {
                                if (technology == null) logChargingMissing("getChargerTechnology")
                                0
                            }

                            val chargeInfo = getChargeInfo()
                            val usbFastChgType = chargeInfo.getIntProperty("usb_fast_chg_type", 0)
                            val ppsMode = chargeInfo.getIntProperty("battery_ppschg_ing", 0)
                            // 取不到宿主类加载器时放行原实现，避免依赖为空时崩溃
                            val loader = hostClassLoader ?: run {
                                logChargingMissing("hostClassLoader")
                                return@before
                            }
                            result = BatteryControllerUtils(loader).getTechnologyName(
                                chargerTechnology, usbFastChgType, ppsMode, isWirelessCharge
                            )
                        }
                    }
                }
            }
        }

        /**
         * 广播瓦数更新: 刷新最近有效瓦数并推送到当前动画视图
         * 系统不保证每次广播都会再次回调 updateChargeAnim, 只能自行刷新;
         * 广播不保证带瓦数字段 (缺省 -1), 也不能借它把已知瓦数冲掉
         */
        private fun onWattageBroadcast(intent: Intent) {
            //拔电时清空, 否则上一次充电的瓦数会被带到下一次
            if (intent.hasExtra("chargeplugged") && intent.getIntExtra("chargeplugged", -1) == 0) {
                lastCpaWattage = 0
                lastWattage = null
            }
            val text = resolveWattageText(
                intent.getIntExtra("cpa_charge_wattage", -1),
                intent.getIntExtra("chargewattage", -1)
            )
            currentWattageView.get()?.takeIf { it.isAttachedToWindow }?.apply {
                if (text.isNotEmpty()) isVisible = true
                setText(text)
            }
        }

        /**
         * 瓦数文案: 优先取 updateChargeAnim 传入的实时值, 没有时沿用最近一次有效值.
         * 只有拿到有效值才更新记录: 宿主与广播在没数据时会给出 0 / -1, 拿来覆盖已知瓦数会让锁屏直接丢掉瓦数.
         * @param cpaWattage Int getChargeWattageOrigin
         * @param wattage Int? getChargeWattage
         * @return String 空串表示当前没有可用瓦数
         */
        private fun resolveWattageText(cpaWattage: Int, wattage: Int?): String {
            if (cpaWattage > 0) lastCpaWattage = cpaWattage
            if (wattage != null && wattage > 0) lastWattage = wattage
            lastWattage?.takeIf { it > 0 }?.let { return "${it}W" }
            return if (lastCpaWattage > 0) "${lastCpaWattage}W" else ""
        }

        /**
         * 查询宿主当前充电信息并解析为 Properties，读取失败时返回空 Properties。
         * 首次调用会惰性缓存 OplusChargeInfo 单例；结果供 technologyTextOf 与各版本 hook 读取充电协议属性。
         */
        private fun getChargeInfo(): Properties {
            return try {
                val loader = hostClassLoader ?: run {
                    logChargingMissing("hostClassLoader")
                    return Properties()
                }
                val queryChargeInfo = IChargerUtils(loader).let {
                    if (oplusCharger == null) oplusCharger = it.getInstance()
                    it.queryChargeInfo(oplusCharger)
                }
//        LogUtils.d("getChargeInfo", "queryChargeInfo", queryChargeInfo.toString(), true)
                Properties().apply {
                    if (queryChargeInfo.isNullOrBlank().not()) load(StringReader(queryChargeInfo))
                }
            } catch (e: Exception) {
                YLog.error("StatusBarBatteryInfoNotify -> getChargeInfo", e)
                Properties()
            }
        }

    }

    /** OS30-33 的充电组件实现：按 C14 的视图/动画类名适配字体、文本 Logo、瓦数与真实充电技术。 */
    private object ChargingComponentC14 : YukiBaseHooker() {
        /** 读取并监听充电配置，在 C14 的视图、ChargeUtil 与充电动画实现上安装 hook。 */
        override fun onHook() {
            // 是否把充电数字字体加粗
            var userTypeface =
                preferences(ModulePrefs).getBoolean("lock_screen_charging_use_user_typeface", false)
            dataChannel.wait<Boolean>("lock_screen_charging_use_user_typeface") {
                userTypeface = it
            }
//            var warpCharge =
//                preferences(ModulePrefs).getString("set_lock_screen_warp_charging_style", "0")
//            dataChannel.wait<String>("set_lock_screen_warp_charging_style") { warpCharge = it }
            // 充电文本 Logo 样式："0" 跟随系统，"1" 强制显示文本，"2" 强制隐藏
            var textLogo =
                preferences(ModulePrefs).getString("set_lock_screen_charging_text_logo_style", "0")
            dataChannel.wait<String>("set_lock_screen_charging_text_logo_style") { textLogo = it }
            // 是否显示真实充电技术名称
            var showRealTech = preferences(ModulePrefs).getBoolean(
                "lock_screen_show_real_charging_technology", false
            )
            dataChannel.wait<Boolean>("lock_screen_show_real_charging_technology") {
                showRealTech = it
            }
            // 是否强制显示充电瓦数
            var showWattage = preferences(ModulePrefs).getBoolean(
                "force_lock_screen_charging_show_wattage", false
            )
            dataChannel.wait<Boolean>("force_lock_screen_charging_show_wattage") {
                showWattage = it
            }

            //Source ChargingLevelAndLogoView
            ChargeLevelAndLogoView.toClass().resolve().apply {
                firstMethod { parameters(Typeface::class) }.hook {
                    after {
                        // 设置字体后把内部所有 TextView 统一改成默认字体或粗体由配置决定
                        if (!userTypeface) return@after
                        instance<LinearLayout>().allViews.forEach {
                            if (it::class isSubclassOf TextView::class) {
                                (it as TextView).typeface = Typeface.DEFAULT_BOLD
                            }
                        }
                    }
                }
                firstMethod { name = "showTextLogo" }.hook {
                    before {
                        result = when (textLogo) {
                            "1" -> true
                            "2" -> false
                            else -> return@before
                        }
                    }
                }
            }

            //Source OplusChargeAnimImpl -> ChargeUtil
            ChargeUtil.toClass().resolve().apply {
                firstMethod { name = "showWattage" }.hook {
                    before {
                        if (!showWattage) return@before
                        val chargeInfoObserver = firstArg().get() ?: return@before
                        val getChargeWattage = chargeInfoObserver.asResolver()
                            .firstMethodOrNull { name = "getChargeWattage"; emptyParameters() }
                        if (getChargeWattage == null) {
                            logChargingMissing("getChargeWattage")
                            return@before
                        }
                        val wattage = getChargeWattage.invoke<String>()?.toIntOrNull() ?: return@before
                        if (wattage != 0) result = true
                    }
                }
                firstMethod { name = "showTechnology" }.intercept { if (showRealTech) true else proceed() }
                firstMethodOrNull { name = "getTechnologyStr" }?.hook {
                    before {
                        if (!showRealTech) return@before
                        val chargeInfoObserver = lastArg().get() ?: return@before
                        val technologyMethod = chargeInfoObserver.asResolver()
                            .firstMethodOrNull { name = "getmChargerTechnology" }
                        if (technologyMethod == null) {
                            logChargingMissing("getmChargerTechnology")
                            return@before
                        }
                        val technology = technologyMethod.invoke<Int>() ?: return@before
                        val ppsMethod = chargeInfoObserver.asResolver()
                            .firstMethodOrNull { name = "getmPpsState" }
                        if (ppsMethod == null) {
                            logChargingMissing("getmPpsState")
                            return@before
                        }
                        val ppsMode = ppsMethod.invoke<Int>() ?: return@before
                        val wirelessMethod = chargeInfoObserver.asResolver()
                            .firstMethodOrNull { name = "ismIsWirelessCharge" }
                        if (wirelessMethod == null) {
                            logChargingMissing("ismIsWirelessCharge")
                            return@before
                        }
                        val ismIsWirelessCharge = wirelessMethod.invoke<Boolean>() ?: return@before
                        // 取不到宿主类加载器时放行原实现，避免依赖为空时崩溃
                        val loader = hostClassLoader ?: run {
                            logChargingMissing("hostClassLoader")
                            return@before
                        }
                        result = BatteryControllerUtils(loader).getTechnologyNameOld(
                            technology, ppsMode, ismIsWirelessCharge
                        )
                    }
                }
            }

            //Source OplusChargeAnimImpl
            OplusChargeAnimImpl.toClass().resolve().apply {
                firstMethodOrNull { name = "getTechnologyStr" }?.hook {
                    before {
                        if (!showRealTech) return@before
                        val chargeInfoObserver = lastArg().get() ?: return@before
                        val technologyMethod = chargeInfoObserver.asResolver()
                            .firstMethodOrNull { name = "getmChargerTechnology" }
                        if (technologyMethod == null) {
                            logChargingMissing("getmChargerTechnology")
                            return@before
                        }
                        val technology = technologyMethod.invoke<Int>() ?: return@before
                        val ppsMethod = chargeInfoObserver.asResolver()
                            .firstMethodOrNull { name = "getmPpsState" }
                        if (ppsMethod == null) {
                            logChargingMissing("getmPpsState")
                            return@before
                        }
                        val ppsMode = ppsMethod.invoke<Int>() ?: return@before
                        val wirelessMethod = chargeInfoObserver.asResolver()
                            .firstMethodOrNull { name = "ismIsWirelessCharge" }
                        if (wirelessMethod == null) {
                            logChargingMissing("ismIsWirelessCharge")
                            return@before
                        }
                        val ismIsWirelessCharge = wirelessMethod.invoke<Boolean>() ?: return@before
                        val loader = hostClassLoader ?: run {
                            logChargingMissing("hostClassLoader")
                            return@before
                        }
                        result = BatteryControllerUtils(loader).getTechnologyNameOld(
                            technology, ppsMode, ismIsWirelessCharge
                        )
                    }
                }
            }

            //Source OplusChargeAnimFlavorOneImpl
            OplusChargeAnimFlavorOneImpl.toClassOrNull()?.resolve()?.apply {
                firstMethod { name = "getTechnologyStr" }.hook {
                    before {
                        if (!showRealTech) return@before
                        val chargeInfoObserver = firstArg().get() ?: return@before
                        val technologyMethod = chargeInfoObserver.asResolver()
                            .firstMethodOrNull { name = "getmChargerTechnology" }
                        if (technologyMethod == null) {
                            logChargingMissing("getmChargerTechnology")
                            return@before
                        }
                        val technology = technologyMethod.invoke<Int>() ?: return@before
                        val ppsMethod = chargeInfoObserver.asResolver()
                            .firstMethodOrNull { name = "getmPpsState" }
                        if (ppsMethod == null) {
                            logChargingMissing("getmPpsState")
                            return@before
                        }
                        val ppsMode = ppsMethod.invoke<Int>() ?: return@before
                        val wirelessMethod = chargeInfoObserver.asResolver()
                            .firstMethodOrNull { name = "ismIsWirelessCharge" }
                        if (wirelessMethod == null) {
                            logChargingMissing("ismIsWirelessCharge")
                            return@before
                        }
                        val ismIsWirelessCharge = wirelessMethod.invoke<Boolean>() ?: return@before
                        val loader = hostClassLoader ?: run {
                            logChargingMissing("hostClassLoader")
                            return@before
                        }
                        result = BatteryControllerUtils(loader).getTechnologyNameOld(
                            technology, ppsMode, ismIsWirelessCharge
                        )
                    }
                }
            }

            //Source ChargeLevelAndLogoFlavorOneView
            ChargeLevelAndLogoFlavorOneView.toClassOrNull()?.resolve()?.apply {
                firstMethod { parameters(Typeface::class) }.hook {
                    after {
                        if (!userTypeface) return@after
                        instance<LinearLayout>().allViews.forEach {
                            if (it::class isSubclassOf TextView::class) {
                                (it as TextView).typeface = Typeface.DEFAULT_BOLD
                            }
                        }
                    }
                }
                firstMethod { name = "showTextLogo" }.hook {
                    before {
                        result = when (textLogo) {
                            "1" -> true
                            "2" -> false
                            else -> return@before
                        }
                    }
                }
            }
        }
    }

    /** OS26-29 的充电组件实现：按 C13 的 ChargingLevelAndLogoView 与 ChargingAnimationImpl 适配字体、文本 Logo 与瓦数。 */
    private object ChargingComponentC13 : YukiBaseHooker() {
        /** 读取并监听充电配置，在 C13 的充电视图、充电动画与动画工具类上安装 hook。 */
        override fun onHook() {
            // 是否把充电数字字体加粗
            var userTypeface =
                preferences(ModulePrefs).getBoolean("lock_screen_charging_use_user_typeface", false)
            dataChannel.wait<Boolean>("lock_screen_charging_use_user_typeface") {
                userTypeface = it
            }
            // WARP 充电器样式："2" 表示使用 WARP 样式
            var warpCharge =
                preferences(ModulePrefs).getString("set_lock_screen_warp_charging_style", "0")
            dataChannel.wait<String>("set_lock_screen_warp_charging_style") {
                warpCharge = it
            }
            // 充电文本 Logo 样式："0" 跟随系统，"1" 强制显示文本，"2" 强制隐藏
            var textLogo =
                preferences(ModulePrefs).getString("set_lock_screen_charging_text_logo_style", "0")
            dataChannel.wait<String>("set_lock_screen_charging_text_logo_style") {
                textLogo = it
            }
            // 是否显示真实充电技术名称
            var showRealTech = preferences(ModulePrefs).getBoolean(
                "lock_screen_show_real_charging_technology", false
            )
            dataChannel.wait<Boolean>("lock_screen_show_real_charging_technology") {
                showRealTech = it
            }
            // 是否强制显示充电瓦数
            var showWattage = preferences(ModulePrefs).getBoolean(
                "force_lock_screen_charging_show_wattage", false
            )
            dataChannel.wait<Boolean>("force_lock_screen_charging_show_wattage") {
                showWattage = it
            }

            //Source ChargingLevelAndLogoView
            "com.oplusos.systemui.keyguard.charginganim.siphonanim.ChargingLevelAndLogoView".toClass()
                .resolve().apply {
                    firstMethod { name = "updatePowerFormat" }.hook {
                        after {
                            if (!userTypeface) return@after
                            instance<LinearLayout>().allViews.forEach {
                                if (it::class isSubclassOf TextView::class) {
                                    (it as TextView).typeface = Typeface.DEFAULT_BOLD
                                }
                            }
                        }
                    }
                    firstMethod { name = "showTextLogo" }.hook {
                        before {
                            // WARP 样式之外保持宿主自己的文本 Logo 判断
                            if (warpCharge != "2") return@before
                            result = when (textLogo) {
                                "1" -> true
                                "2" -> false
                                else -> return@before
                            }
                        }
                    }
                    firstMethod { name = "updateLogoResource" }.hook {
                        after {
                            if (warpCharge != "2" || !showRealTech) return@after
                            val context = instance<View>().context
                            val showTextLogo = firstMethodOrNull { name = "showTextLogo" }
                            if (showTextLogo == null) {
                                logChargingMissing("showTextLogo")
                                return@after
                            }
                            val showText = showTextLogo.of(instance).invoke<Boolean>() ?: return@after
                            val mTextLogo = firstFieldOrNull { name = "mTextLogo" }?.of(instance)
                                ?.get<TextView>() ?: run {
                                logChargingMissing("mTextLogo")
                                return@after
                            }
                            if (showText) {
                                // 取不到宿主类加载器时保留宿主原技术名
                                val loader = hostClassLoader
                                if (loader == null) {
                                    logChargingMissing("hostClassLoader")
                                } else {
                                    mTextLogo.text = BatteryControllerUtils(loader).let {
                                        val ins = it.getInstance(context) ?: return@after
                                        val tech = it.getChargerTechnology(ins)
                                        val pps = it.getPPSMode(ins)
                                        val isWireless = it.isWirelessCharging(ins)
                                        it.getTechnologyNameOld(tech, pps, isWireless)
                                    }
                                }
                            }
                        }
                    }
                }

            //Source ChargingAnimationImpl
            "com.oplusos.systemui.keyguard.charginganim.ChargingAnimationImpl".toClass().resolve()
                .apply {
                    firstMethod { name = "isMaxWattageMatchs" }.hook {
                        before {
                            if (warpCharge != "2") return@before
                            val mChargerWattage = firstFieldOrNull { name = "mChargerWattage" }
                                ?.of(instance)?.get<Int>() ?: run {
                                logChargingMissing("mChargerWattage")
                                return@before
                            }
                            // 强制显示瓦数且宿主已识别到充电器功率时，直接视为最大瓦数匹配
                            if (showWattage && (mChargerWattage != 0)) result = true
                        }
                    }
                }

            //Source ChargingLevelAndLogoViewForFlavorOneVfx
            "com.oplusos.systemui.keyguard.charginganim.siphonanim.flavorone.ChargingLevelAndLogoViewForFlavorOneVfx".toClassOrNull()
                ?.resolve()?.apply {
                    firstMethod { name = "setTypeface" }.hook {
                        after {
                            if (!userTypeface) return@after
                            instance<LinearLayout>().allViews.forEach {
                                if (it::class isSubclassOf TextView::class) {
                                    (it as TextView).typeface = Typeface.DEFAULT_BOLD
                                }
                            }
                        }
                    }
                    firstMethod { name = "showTextLogo" }.hook {
                        before {
                            if (warpCharge != "2") return@before
                            result = when (textLogo) {
                                "1" -> true
                                "2" -> false
                                else -> return@before
                            }
                        }
                    }
                    firstMethod { name = "updateLogoResource" }.hook {
                        after {
                            if (warpCharge != "2" || !showRealTech) return@after
                            val context = instance<View>().context
                            val showTextLogo = firstMethodOrNull { name = "showTextLogo" }
                            if (showTextLogo == null) {
                                logChargingMissing("showTextLogo")
                                return@after
                            }
                            val showText = showTextLogo.of(instance).invoke<Boolean>() ?: return@after
                            val mTextLogo = firstFieldOrNull { name = "mTextLogo" }?.of(instance)
                                ?.get<TextView>() ?: run {
                                logChargingMissing("mTextLogo")
                                return@after
                            }
                            if (showText) {
                                val loader = hostClassLoader
                                if (loader == null) {
                                    logChargingMissing("hostClassLoader")
                                } else {
                                    mTextLogo.text = BatteryControllerUtils(loader).let {
                                        val ins = it.getInstance(context) ?: return@after
                                        val tech = it.getChargerTechnology(ins)
                                        val pps = it.getPPSMode(ins)
                                        val isWireless = it.isWirelessCharging(ins)
                                        it.getTechnologyNameOld(tech, pps, isWireless)
                                    }
                                }
                            }
                        }
                    }
                }
        }
    }

    /** OS26 以下的充电组件实现：通过 ChargingLevelAndLogoView 与 ChargingAnimationImpl 控制字体、语言与瓦数开关。 */
    private object ChargingComponentC12 : YukiBaseHooker() {
        /** 读取并监听充电配置，在 C12 的充电视图与充电动画类上安装 hook。 */
        override fun onHook() {
            // 是否把充电数字字体加粗
            var userTypeface =
                preferences(ModulePrefs).getBoolean("lock_screen_charging_use_user_typeface", false)
            dataChannel.wait<Boolean>("lock_screen_charging_use_user_typeface") {
                userTypeface = it
            }
            // 充电文本 Logo 样式："0" 跟随系统，"1" 强制显示文本，"2" 强制隐藏
            var textLogo =
                preferences(ModulePrefs).getString("set_lock_screen_charging_text_logo_style", "0")
            dataChannel.wait<String>("set_lock_screen_charging_text_logo_style") {
                textLogo = it
            }
            // 是否强制显示充电瓦数
            var showWattage = preferences(ModulePrefs).getBoolean(
                "force_lock_screen_charging_show_wattage", false
            )
            dataChannel.wait<Boolean>("force_lock_screen_charging_show_wattage") {
                showWattage = it
            }

            //Source ChargingLevelAndLogoView
            "com.oplusos.systemui.keyguard.charginganim.siphonanim.ChargingLevelAndLogoView".toClass()
                .resolve().apply {
                    firstMethod { name = "updatePowerFormat" }.hook {
                        after {
                            if (!userTypeface) return@after
                            instance<LinearLayout>().allViews.forEach {
                                if (it::class isSubclassOf TextView::class) {
                                    (it as TextView).typeface = Typeface.DEFAULT_BOLD
                                }
                            }
                        }
                    }
                    firstMethodOrNull { name = "isLocaleZhCN" }?.hook {
                        before {
                            result = when (textLogo) {
                                "1" -> true
                                "2" -> false
                                else -> return@before
                            }
                        }
                    }
                }

            //Source ChargingAnimationImpl
            "com.oplusos.systemui.keyguard.charginganim.ChargingAnimationImpl".toClass().resolve()
                .apply {
                    firstMethod { name = "isSupportShowWattage" }.intercept { if (showWattage) true else proceed() }
                }
        }
    }
}