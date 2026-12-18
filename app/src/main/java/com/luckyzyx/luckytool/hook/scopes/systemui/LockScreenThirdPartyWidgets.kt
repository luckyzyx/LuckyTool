package com.luckyzyx.luckytool.hook.scopes.systemui

import android.annotation.SuppressLint
import android.app.PendingIntent
import android.appwidget.AppWidgetHost
import android.appwidget.AppWidgetHostView
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProviderInfo
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.IntentSender
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.InsetDrawable
import android.graphics.drawable.LayerDrawable
import android.graphics.drawable.RippleDrawable
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.os.UserManager
import android.util.Pair
import android.util.SizeF
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.RemoteViews
import androidx.core.content.edit
import androidx.core.graphics.createBitmap
import androidx.core.graphics.drawable.toDrawable
import androidx.core.graphics.get
import androidx.core.view.isEmpty
import com.highcapable.betterandroid.system.extension.component.sendBroadcast
import com.highcapable.betterandroid.ui.extension.view.child
import com.highcapable.betterandroid.ui.extension.view.firstChild
import com.highcapable.kavaref.KavaRef.Companion.asResolver
import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.kavaref.extension.classOf
import com.highcapable.kavaref.extension.isSubclassOf
import com.highcapable.kavaref.resolver.ConstructorResolver
import com.highcapable.kavaref.resolver.FieldResolver
import com.highcapable.kavaref.resolver.MethodResolver
import com.highcapable.yukihookapi.extension.kavaref.intercept
import com.highcapable.yukihookapi.extension.kavaref.toClass
import com.highcapable.yukihookapi.extension.kavaref.toClassOrNull
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.highcapable.yukihookapi.hook.log.YLog
import com.luckyzyx.luckytool.hook.scopes.systemui.LockScreenThirdPartyWidgets.CARD_CENTER_CHILD_CARD_ID
import com.luckyzyx.luckytool.hook.scopes.systemui.LockScreenThirdPartyWidgets.CATALOG_TTL_MS
import com.luckyzyx.luckytool.hook.scopes.systemui.LockScreenThirdPartyWidgets.CONFIGURE_WINDOW_MS
import com.luckyzyx.luckytool.hook.scopes.systemui.LockScreenThirdPartyWidgets.PREFS_WIDGET_IDS
import com.luckyzyx.luckytool.hook.scopes.systemui.LockScreenThirdPartyWidgets.SYSTEMUI_PKG
import com.luckyzyx.luckytool.hook.scopes.systemui.LockScreenThirdPartyWidgets.WALLPAPERS_PKG
import com.luckyzyx.luckytool.hook.scopes.systemui.LockScreenThirdPartyWidgets.ensureHost
import com.luckyzyx.luckytool.hook.scopes.systemui.LockScreenThirdPartyWidgets.failedPreviewKeys
import com.luckyzyx.luckytool.hook.scopes.systemui.LockScreenThirdPartyWidgets.handleWidgetClick
import com.luckyzyx.luckytool.hook.scopes.systemui.LockScreenThirdPartyWidgets.hookRenamedPluginClasses
import com.luckyzyx.luckytool.hook.scopes.systemui.LockScreenThirdPartyWidgets.pendingConfigureUrl
import com.luckyzyx.luckytool.hook.scopes.systemui.LockScreenThirdPartyWidgets.previewCache
import com.luckyzyx.luckytool.utils.DexkitUtils.checkDataList
import org.luckypray.dexkit.DexKitBridge
import java.io.File
import java.io.FileOutputStream
import java.lang.reflect.InvocationHandler
import java.lang.reflect.InvocationTargetException
import java.lang.reflect.Method
import java.lang.reflect.Proxy
import java.util.Collections
import java.util.WeakHashMap
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger

/**
 * 把第三方 1x1 / 2x1 桌面小组件接进 ColorOS 16/17 的原生锁屏小组件宫格与原生「添加小组件」面板。
 *
 * 原生侧只认自家插件（KeyguardStyleWidget）里的卡片数据，所以这里做两件事：
 * 1. 把系统里装得下的第三方 AppWidget 包装成插件卡片数据，追加到目录回调里；
 * 2. 卡片被点开时拦下插件自己的加载，换成一个真实的 [AppWidgetHostView]，并接管点击与配置。
 *
 * 作用进程：[SYSTEMUI_PKG]（宫格渲染、点击、配置回传）与 [WALLPAPERS_PKG]（面板列表、卡片点击）。
 * 插件侧类都在它自己的 ClassLoader 里，所以等宿主把插件实例交给插件容器时取出这个 loader，
 * 之后再定位插件类；运行期回调里只使用 onHook 阶段解析好的句柄。
 */
@SuppressLint("BlockedPrivateApi", "DiscouragedPrivateApi", "PrivateApi", "NewApi")
object LockScreenThirdPartyWidgets : YukiBaseHooker() {

    /** 日志前缀，统一标记锁屏第三方小组件 hook 的定位与回退信息。 */
    private const val TAG = "LockScreenThirdPartyWidgets"

    /** 宫格渲染、点击与配置回传所在进程。 */
    private const val SYSTEMUI_PKG = "com.android.systemui"

    /** 「添加小组件」面板与卡片点击所在进程。 */
    private const val WALLPAPERS_PKG = "com.oplus.wallpapers"

    /** 合成卡片 url 的前缀，完整格式为 `appwidget://<组件短名>|<尺寸码>`。 */
    private const val APPWIDGET_SCHEME = "appwidget://"

    /** 宿主 AppWidgetHost 的 id，取一个不会和系统冲突的值。 */
    private const val HOST_ID = 0x4C545731 // "LTW1"

    /** 面板点击卡片后通知宫格开配置页的广播（跨进程，由 SystemUI 侧接收）。 */
    private const val ACTION_CONFIGURE_WIDGET = "com.luckyzyx.luckytool.ACTION_CONFIGURE_LS_WIDGET"
    /** 配置广播里携带槽位 url（卡片 url）的 extra 键。 */
    private const val EXTRA_SLOT_KEY = "slot_key"
    /** 配置广播里携带组件短名的 extra 键。 */
    private const val EXTRA_PROVIDER = "provider"

    /** 卡片槽位 → AppWidget id 的落盘表，进程重启后靠它对账、复用 id。 */
    private const val PREFS_WIDGET_IDS = "lt_lockscreen_widget_ids"

    /** 面板里卡片预览容器的 id，命中时说明是预览而不是真加载，不要开配置页。 */
    private const val CARD_CENTER_CHILD_CARD_ID = 100_000

    /** 1x1 卡片的尺寸码，原生按它挑单格布局。 */
    private const val SIZE_1X1 = 10

    /** 2x1 卡片的尺寸码，原生按它挑双格横向布局。 */
    private const val SIZE_2X1 = 5

    /** 目录缓存有效期：面板会被反复打开，太短会反复扫全量 provider。 */
    private const val CATALOG_TTL_MS = 30_000L

    /** 从面板点卡片到宫格真正加载视图的时间窗，超出就不认这次点击。 */
    private const val CONFIGURE_WINDOW_MS = 5_000L

    /** 原生卡片数据类默认参数构造器的末位标记类型：构造器按这个标记认，不写死参数个数。 */
    private const val KOTLIN_DEFAULT_CTOR_MARKER = "kotlin.jvm.internal.DefaultConstructorMarker"

    /** 合成卡片要填的字段（setter 名）；缺任何一个都说明插件改了数据结构，整表作废。 */
    private val CARD_SETTERS = listOf(
        "setType", "setGroupId", "setSize", "setGroupTitle", "setGroupIcon", "setName",
        "setPackageName", "setComponentName", "setInstantCardUrl", "setMaterialPreview",
        "setReservedFlag", "setShowWhenLocked",
    )

    /** 主线程 Handler：view 创建、卡片回调与配置广播都投到这里执行。 */
    private val mainHandler = Handler(Looper.getMainLooper())

    /** 已经挂过 hook 的插件 ClassLoader，避免同一个 loader 被重复处理。 */
    private val hookedClassLoaders =
        Collections.synchronizedSet(Collections.newSetFromMap(WeakHashMap<ClassLoader, Boolean>()))

    /** 已经提示过「插件里没有这个类」的 hook 名，同一个缺失只提示一次，不随每次加载重复刷。 */
    private val pluginClassesMissing = ConcurrentHashMap.newKeySet<String>()

    /** 当前由本模块托管的 host view：只有这些 view 才去掉原生圆角、吞掉双击息屏。 */
    private val managedHostViews =
        Collections.synchronizedSet(Collections.newSetFromMap(WeakHashMap<AppWidgetHostView, Boolean>()))

    /** 双击息屏的按下事件命中托管 widget 时为 true，抬指或取消后复位。 */
    private var suppressDoubleClickSleep = false

    /** 本模块自己的 AppWidgetHost，第一次要起真实 widget 时创建（见 [ensureHost]）。 */
    @Volatile
    private var appWidgetHost: AppWidgetHost? = null

    /** SystemUI 的 ClassLoader，取 ActivityStarter 时用；其它进程为空。 */
    @Volatile
    private var systemUiClassLoader: ClassLoader? = null

    /** 目录缓存对应的插件 ClassLoader：换了 loader 说明插件环境变了，缓存作废。 */
    @Volatile
    private var cachedCatalogCl: ClassLoader? = null

    /** 目录缓存的生成时刻（[SystemClock.elapsedRealtime]），用来判断 [CATALOG_TTL_MS] 是否过期。 */
    @Volatile
    private var cachedCatalogTimeMs: Long = 0L

    /** 上一次合成出来的第三方卡片列表（不含插件自带的卡片）。 */
    @Volatile
    private var cachedCatalog: List<Any>? = null

    /** 配置广播接收器是否已经注册过；同一进程只注册一次。 */
    @Volatile
    private var configureReceiverRegistered = false

    /** 面板刚点过的卡片 url 与时间，用来判断宫格这次的加载是不是它引起的。 */
    @Volatile
    private var pendingConfigureUrl: String? = null

    /** 记录 [pendingConfigureUrl] 的时刻，配合 [CONFIGURE_WINDOW_MS] 判断这次点击是否还在时间窗内。 */
    @Volatile
    private var pendingConfigureTimeMs: Long = 0L

    /** 槽位（卡片 url，不含查询参数）→ AppWidget id 的进程内映射，与落盘表 [PREFS_WIDGET_IDS] 一一对应。 */
    private val slotKeyToWidgetId = ConcurrentHashMap<String, Int>()

    /** ComponentName → provider 信息缓存，避免每次合成卡片都遍历全量已安装 provider。 */
    private val providerInfoCache = ConcurrentHashMap<ComponentName, AppWidgetProviderInfo>()

    /** 包名 → 应用图标（面板里卡片的分组图标）。 */
    private val iconCache = ConcurrentHashMap<String, Drawable>()

    /** 包名 → 应用图标落盘后的 file:// 地址（插件只认字符串形式的图标地址）。 */
    private val iconUriCache = ConcurrentHashMap<String, String>()

    /** 预览图缓存键（组件|宽x高|是否夜间）→ 离屏渲染出来的预览位图。 */
    private val previewCache = ConcurrentHashMap<String, Bitmap>()

    /** 预览生成失败过的缓存键：失败后不再重试，避免卡片反复上屏时反复做无用渲染。 */
    private val failedPreviewKeys = ConcurrentHashMap.newKeySet<String>()

    /** 预览任务的错峰序号：每张卡片依次延后一点再渲染，避免同时 apply 多个 RemoteViews 卡住主线程。 */
    private val previewStaggerCounter = AtomicInteger(0)

    /** 预览渲染线程池：解析目标包资源、加载预览图与绘制位图都放在后台做。 */
    private val previewExecutor = Executors.newFixedThreadPool(2)

    /**
     * 模块入口：只处理 SystemUI 与壁纸进程。
     *
     * SystemUI 侧额外挂 AppWidgetHostView 圆角处理、双击息屏拦截，并注册配置广播接收器；
     * 两个进程都要等 KeyguardStyleWidget 插件的 ClassLoader 出现后再装插件侧 hook。
     */
    override fun onHook() {
        val pkg = packageName
        if (pkg != SYSTEMUI_PKG && pkg != WALLPAPERS_PKG) return

        if (pkg == SYSTEMUI_PKG) {
            systemUiClassLoader = hostClassLoader
            hookAppWidgetHostView()
            hookDoubleClickSleep(hostClassLoader)
            // 配置广播接收器注册投到主线程，异常只记日志不影响该 hooker 其余 hook
            mainHandler.post {
                runCatching { hostApplication?.let { ensureConfigureReceiver(it) } }
                    .onFailure { YLog.error("$TAG: ensureConfigureReceiver failed", it) }
            }
        } else if (pkg == WALLPAPERS_PKG) {
            // 插件只由壁纸进程加载，SystemUI 进程没有 StylePluginContainer，不需要挂这个 hook
            hookPluginClassLoader(pkg)
        }
    }

    /**
     * 去掉托管 host view 的原生圆角与背景裁切。
     *
     * 原生会给每个 widget 套圆角、算裁剪半径，第三方 widget 的内容被裁掉一角很明显，
     * 所以托管中的 view 一律按 0 / null 处理，圆角交给外层容器自己决定。
     */
    private fun hookAppWidgetHostView() {
        // updateAppWidget 绑定完 RemoteViews 后再抹一次圆角：内容一换，内层圆角和背景可能又回来了
        AppWidgetHostView::class.resolve().apply {
            firstMethodOrNull {
                name = "updateAppWidget"
                parameters(RemoteViews::class)
            }?.intercept {
                val result = proceed()
                instanceOrNull<AppWidgetHostView>()
                    ?.takeIf { managedHostViews.contains(it) }
                    ?.let { flattenWidgetCorners(it) }
                result
            }
            // 原生算圆角的方法：命中托管 view 时浮点返回 0f、对象返回 null，等于关掉裁切
            (firstMethodOrNull { name = "enforceRoundedCorner" }
                ?: firstMethodOrNull { name = "computeRoundedCornerRadius" })?.intercept {
                val hostView = instanceOrNull<AppWidgetHostView>()
                // 只处理本模块托管的 view，其它走原实现
                if (hostView == null || !managedHostViews.contains(hostView)) return@intercept proceed()
                if (method.returnType == classOf<Float>()) 0f else null
            }
        }
    }

    /**
     * 触摸点是否落在某个托管 widget 上。
     *
     * 用屏幕坐标判断：锁屏手势拿到的是原始触摸事件，宫格容器在窗口里的位置不固定。
     */
    private fun isTouchInsideManagedWidget(ev: MotionEvent): Boolean {
        val rawX = ev.rawX.toInt()
        val rawY = ev.rawY.toInt()
        val loc = IntArray(2)
        val snapshot = synchronized(managedHostViews) { managedHostViews.toList() }
        for (hostView in snapshot) {
            if (!hostView.isAttachedToWindow || !hostView.isShown) continue
            if (hostView.width <= 0 || hostView.height <= 0) continue
            hostView.getLocationOnScreen(loc)
            val x = loc[0]
            val y = loc[1]
            if (rawX in x until (x + hostView.width) && rawY in y until (y + hostView.height)) return true
        }
        return false
    }

    /**
     * 手指按在托管 widget 上时，让原生双击息屏收不到这次触摸。
     *
     * 按下事件决定这次手势是否接管，抬指 / 取消后复位；被接管期间所有事件都跳过原实现。
     */
    private fun hookDoubleClickSleep(cl: ClassLoader?) {
        cl ?: return
        runCatching {
            "com.oplus.systemui.keyguard.gesture.OplusDoubleClickSleep".toClass(cl).resolve()
                .firstMethodOrNull {
                    name = "onTouchEvent"
                    parameters(MotionEvent::class)
                }
                ?.intercept {
                    val ev = firstArgOrNull<MotionEvent>() ?: return@intercept proceed()
                    if (shouldSwallowDoubleClickSleep(ev)) null else proceed()
                }
        }.onFailure { YLog.warn("$TAG: hookDoubleClickSleep failed: ${it.message}") }
    }

    /** 维护双击息屏的接管状态，返回这次事件是否要被吞掉。 */
    private fun shouldSwallowDoubleClickSleep(ev: MotionEvent): Boolean {
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> suppressDoubleClickSleep = isTouchInsideManagedWidget(ev)
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                val swallow = suppressDoubleClickSleep
                suppressDoubleClickSleep = false
                return swallow
            }
        }
        return suppressDoubleClickSleep
    }

    /**
     * 等锁屏小组件插件的 ClassLoader 出现。
     *
     * 宿主把插件实例包进代理对象后通过 `StylePluginContainer.setPluginInstance` 交给容器，
     * 代理对象会把插件实例直接存进自己的字段（按 IntFunction / BiFunction / BiPredicate 分类）。
     * 这里扫一遍入参对象的字段，找出能加载小组件插件入口类的 loader，不依赖容器持有的 Context。
     *
     * 取到后不直接干活，转投主线程队列：让宿主先把这次插件加载走完，下一轮 Looper 再装插件侧 hook。
     */
    private fun hookPluginClassLoader(pkg: String) {
        runCatching {
            "com.oplus.keyguard.ui.StylePluginContainer".toClass().resolve().apply {
                firstMethodOrNull {
                    name = "setPluginInstance"
                    parameterCount = 1
                }?.intercept {
                    val result = proceed()
                    // 运行期回调：扫描与投递都包 runCatching，异常只记日志，不让宿主加载插件的流程中断
                    runCatching {
                        // 入参是宿主包装插件实例的代理对象，插件实例就在它的字段里
                        val proxy = args[0]
                        var loader: ClassLoader? = null
                        if (proxy != null) {
                            for (field in proxy.asResolver().field { superclass() }) {
                                // 该作用域已把实例绑到 proxy，copy 后重新绑定，避免重复 of() 抛异常
                                val value = field.copy().of(proxy).getQuietly() ?: continue
                                val candidate = value.javaClass.classLoader ?: continue
                                // 同一个容器基类也装其它插件（例如时钟），只认能加载小组件插件入口类的 loader
                                if (runCatching {
                                        "com.oplus.keyguard.style.widgets.container.KeyguardStyleWidgetsPlugin".toClass(candidate)
                                    }.isSuccess
                                ) {
                                    loader = candidate
                                    break
                                }
                            }
                        }
                        // 转投主线程，让宿主先完成本次插件加载，下一轮 Looper 再装插件侧 hook
                        loader?.let {
                            mainHandler.post {
                                runCatching { hookKeyguardStyleWidgetPlugin(it, pkg) }.onFailure { e ->
                                    YLog.error("$TAG: hookKeyguardStyleWidgetPlugin failed", e)
                                }
                            }
                        }
                    }.onFailure { YLog.error("$TAG: setPluginInstance hook failed", it) }
                    result
                }
            }
        }.onFailure { YLog.warn("$TAG: hookPluginClassLoader failed: ${it.message}") }
    }

    /**
     * 插件 ClassLoader 到位后装两半 hook：网格条目注入与卡片加载接管。
     *
     * 插件可能把内部实现交给 R8 改名（ColorOS 17 就是这样），按名字定位会失败；
     * 任一半按名字没装上时，改用 [hookRenamedPluginClasses] 按签名结构再定位一次。
     */
    private fun hookKeyguardStyleWidgetPlugin(cl: ClassLoader, pkg: String) {
        if (!hookedClassLoaders.add(cl)) return
        // 先按旧类名装两半 hook，各自返回是否装上
        val catalogHooked = hookCatalogCallback(cl)
        val loadHooked = hookLoadSingleView(cl, pkg)
        // 任一半没装上，说明插件类被改名，走结构定位再补
        if (!catalogHooked || !loadHooked) {
            hookRenamedPluginClasses(cl, pkg, !catalogHooked, !loadHooked)
        }
        // 面板进程还要记下用户点了哪张卡
        if (pkg == WALLPAPERS_PKG) hookPickerCardClick(cl)
    }

    /**
     * 插件类定位失败时的日志。
     *
     * 部分 ROM 把插件内部类交给 R8 改名（类名、方法名一起换），按名字定位必然抛
     * [ClassNotFoundException]；这属于当前插件版本没有这套类，不是模块写错，所以只提示一次并跳过，
     * 其它异常照旧记 error。
     */
    private fun logPluginHookFailure(where: String, e: Throwable) {
        val missing = generateSequence<Throwable>(e) { it.cause }
            .filterIsInstance<ClassNotFoundException>()
            .firstOrNull()
        if (missing == null) {
            YLog.error("$TAG: $where failed", e)
            return
        }
        if (pluginClassesMissing.add(where)) {
            YLog.warn("$TAG: $where skipped, " + missing.message + " is missing in this plugin version")
        }
    }

    /**
     * 目录回调：把合成的第三方卡片并进原生列表。
     *
     * 插件把这个两参回调交给 `InstantCardController.initData` 存着，数据到达时才回调；
     * 所以挂的是插件自己的公开方法，回调参数包一层代理后补齐卡片，不去挂编译器生成的 lambda 类。
     * 回调位置按声明类型定位：接口声明带两个参数的 `invoke` 就是它，参数顺序变了也不影响。
     */
    private fun hookCatalogCallback(cl: ClassLoader): Boolean {
        return runCatching {
            // 找接受两参回调的 initData：回调接口按结构识别，不写死类名
            val initData =
                "com.oplus.keyguard.style.widgets.container.controller.InstantCardController"
                    .toClassOrNull(cl)?.resolve()?.firstMethodOrNull {
                        name = "initData"
                        parameters { params -> params.any { isCallbackType(it, 2) } }
                    } ?: return false
            val types = initData.self.parameterTypes
            val callbackIndex = types.indexOfParam { isCallbackType(it, 2) }
            val callbackType = types[callbackIndex]
            // 把回调参数包一层代理：数据到达时先补齐第三方卡片，再原样转给插件
            initData.intercept {
                val origin = args[callbackIndex] ?: return@intercept proceed()
                val handler = InvocationHandler { _, method, params ->
                    if (params != null && params.size == 2) {
                        // 两参回调的第二个参数是卡片列表，合并进合成卡片后再转发
                        (params[1] as? List<*>)?.let { params[1] = mergeSyntheticCards(it, cl) }
                    }
                    invokeDelegate(origin, method, params)
                }
                proceed(
                    args.toTypedArray().also {
                        it[callbackIndex] = Proxy.newProxyInstance(
                            callbackType.classLoader,
                            arrayOf(callbackType),
                            handler
                        )
                    }
                )
            }
            true
        }.onFailure { logPluginHookFailure("hookCatalogCallback", it) }.getOrDefault(false)
    }

    /**
     * 卡片加载：url 是 appwidget 的，就换成真实的 [AppWidgetHostView]。
     *
     * 原实现会去拉远端的 instant card；这里在主线程搭好 view 后直接跳过原实现，
     * 再按插件约定的两个状态码（200 首帧 / 201 完成）回调结果。
     *
     * Context、卡片数据、回调都按声明类型定位，不写死下标；宽高按卡片数据后面的 int 位置取，
     * 取不到按 0（铺满）。任一处定位失败就整个不接管，交给原实现。
     */
    private fun hookLoadSingleView(cl: ClassLoader, pkg: String): Boolean {
        return runCatching {
            val cardConfigClass = "pantanal.app.bean.CardConfigInfo".toClassOrNull(cl)
                ?: return false
            val intType = java.lang.Integer.TYPE
            // 卡片视图类：构造器首参是 View、第三参是 url，其余都是 int
            val widgetCtor =
                "com.oplus.keyguard.style.widgets.container.data.InstantCardWidget"
                    .toClassOrNull(cl)?.resolve()?.constructor {
                        parameters { types ->
                            types.size > 3 &&
                                    types[0] == classOf<View>() &&
                                    types[2] == classOf<String>() &&
                                    types.drop(3).all { it == intType }
                        }
                    }?.firstOrNull() ?: return false

            // 加载入口：参数里同时带卡片数据和两参回调的那个方法
            val load = "com.oplus.keyguard.style.widgets.container.controller.InstantCardController"
                .toClassOrNull(cl)?.resolve()?.firstMethodOrNull {
                    name = "loadSingleView"
                    parameters { params ->
                        params.any { it isSubclassOf cardConfigClass } &&
                                params.any { isCallbackType(it, 2) }
                    }
                } ?: return false
            val types = load.self.parameterTypes
            val contextIndex = types.indexOfParam { it isSubclassOf classOf<Context>() }
            val configIndex = types.indexOfParam { it isSubclassOf cardConfigClass }
            val callbackIndex = types.indexOfParam { isCallbackType(it, 2) }
            if (contextIndex < 0) return false
            // 卡片 id 紧挨在卡片数据前面（壁纸进程靠它区分中心卡片，取不到就不接管）
            if (configIndex == 0 || types[configIndex - 1] != intType) return false
            val cardIdIndex = configIndex - 1
            // 宽高紧随卡片数据之后，位置对不上就按 0（铺满）
            val widthIndex =
                if (configIndex + 1 < types.size && types[configIndex + 1] == intType)
                    configIndex + 1 else -1
            val heightIndex =
                if (configIndex + 2 < types.size && types[configIndex + 2] == intType)
                    configIndex + 2 else -1
            val cardInvoke = callbackInvokeOf(types[callbackIndex]) ?: return false

            // 只接管第三方 widget 卡片，其余照旧走原实现
            load.intercept {
                val cardConfig = args[configIndex] ?: return@intercept proceed()
                val url = pluginPropOrNull(cardConfig, "getInstantCardUrl") as? String
                if (url == null || !url.startsWith(APPWIDGET_SCHEME)) return@intercept proceed()

                val userAgentContext = args[contextIndex] as? Context ?: return@intercept proceed()
                val onCardLoaded = args[callbackIndex] ?: return@intercept proceed()
                val cardId = args[cardIdIndex] as? Int ?: return@intercept proceed()
                val cardWidth = if (widthIndex >= 0) (args[widthIndex] as? Int) ?: 0 else 0
                val cardHeight = if (heightIndex >= 0) (args[heightIndex] as? Int) ?: 0 else 0
                val cardType = pluginPropOrNull(cardConfig, "getType") as? Int ?: 0

                // 主线程造 view；200 是首帧、201 是加载完成，两个状态码各回调一次
                mainHandler.post {
                    runCatching {
                        val view = createNativeCellView(
                            userAgentContext,
                            pkg,
                            cardId,
                            url,
                            cardWidth,
                            cardHeight
                        )
                        val instantWidget =
                            newInstantCardWidget(widgetCtor, view, url, cardType, cardId)
                        cardInvoke.copy().of(onCardLoaded).invoke(200, instantWidget)
                        cardInvoke.copy().of(onCardLoaded).invoke(201, instantWidget)
                    }.onFailure { YLog.error("$TAG: failed to render AppWidget cell for $url", it) }
                }
                // 返回 null 跳过原实现，不再去拉远端卡片
                null
            }
            true
        }.onFailure { logPluginHookFailure("hookLoadSingleView", it) }.getOrDefault(false)
    }

    /**
     * 按声明的参数类型拼出卡片对象：View 位放 view、String 位放 url、int 位依次是
     * 卡片类型 / 卡片 id / 1，其余（如远端卡片数据）给 null。
     *
     * 插件各版本构造参数个数不同，靠类型对位而不是靠下标；int 位多出来的也填 1，保持原语义。
     */
    private fun newInstantCardWidget(
        ctor: ConstructorResolver<Any>,
        view: View,
        url: String,
        cardType: Int,
        cardId: Int,
    ): Any {
        // int 参数按声明顺序依次填卡片类型、卡片 id，多出来的 int 位填 1
        val intValues = arrayOf(cardType, cardId, 1)
        var intIndex = 0
        val args = ctor.self.parameterTypes.map { type ->
            when {
                type isSubclassOf classOf<View>() -> view
                type isSubclassOf classOf<String>() -> url
                type == Integer.TYPE -> intValues.getOrElse(intIndex++) { intValues.last() }
                else -> null
            }
        }.toTypedArray()
        return ctor.create(*args)
    }

    /**
     * 面板里点第三方卡片时记下 url。
     *
     * 卡片视图绑定时会把「点击后加卡片」的回调交给 `CardCenterCardContainer.initInstantCardView`，
     * 这里把这个回调包一层代理，点到的是第三方卡片就记下它的 url；不挂编译器生成的 lambda 方法。
     * 面板和宫格不是一个界面，点了卡片之后宫格才会走加载，所以带 [CONFIGURE_WINDOW_MS] 的时间窗。
     */
    private fun hookPickerCardClick(cl: ClassLoader) {
        runCatching {
            val cardClass =
                "com.oplus.keyguard.style.widgets.cardcenter.data.CardItemData".toClassOrNull(cl)
                    ?: run {
                        YLog.warn("$TAG: CardItemData not found, picker click uncaptured")
                        return
                    }
            val bind =
                "com.oplus.keyguard.style.widgets.cardcenter.view.CardCenterCardContainer"
                    .toClassOrNull(cl)?.resolve()?.firstMethodOrNull {
                        name = "initInstantCardView"
                        parameters { params ->
                            params.any { it isSubclassOf cardClass } &&
                                    params.any { isCallbackType(it, 3) }
                        }
                    } ?: return
            val types = bind.self.parameterTypes
            val cardIndex = types.indexOfParam { it isSubclassOf cardClass }
            val callbackIndex = types.indexOfParam { isCallbackType(it, 3) }
            val callbackType = types[callbackIndex]
            bind.intercept {
                val card = args[cardIndex] ?: return@intercept proceed()
                val origin = args[callbackIndex] ?: return@intercept proceed()
                // 只关心 invoke：真被点击时记下卡片，其它方法原样转发
                val handler = InvocationHandler { _, method, params ->
                    if (method.name == "invoke") rememberClickedCard(card)
                    invokeDelegate(origin, method, params)
                }
                proceed(
                    args.toTypedArray().also {
                        it[callbackIndex] = Proxy.newProxyInstance(
                            callbackType.classLoader,
                            arrayOf(callbackType),
                            handler
                        )
                    }
                )
            }
        }.onFailure { YLog.warn("$TAG: hookPickerCardClick failed: ${it.message}") }
    }

    /**
     * 插件内部实现被 R8 改名时的接管路径。
     *
     * ColorOS 17 的 KeyguardStyleWidget 把 InstantCardController 这类内部实现连名字一起换掉，
     * 按名字定位必然落空，这里改用签名结构定位：DexKit 在插件 ClassLoader 上扫出候选，
     * 再按参数类型精确过滤，命中后挂同一套行为（宫格条目注入 + 真实 widget 视图接管）。
     *
     * DexKit 的桥只在 create 的回调内有效，所以定位与挂 hook 都在回调里一次做完。
     */
    private fun hookRenamedPluginClasses(
        cl: ClassLoader,
        pkg: String,
        needCatalog: Boolean,
        needLoad: Boolean,
    ) {
        // DexKit 桥只在 create 的回调内有效，定位与挂 hook 都在回调里一次做完
        runCatching {
            // DexkitUtils.create 只接 APK 路径，这里直接按插件 ClassLoader 建桥
            System.loadLibrary("dexkit")
            DexKitBridge.create(cl, true).use { bridge ->
                // 两半各自兜底：一半定位失败不影响另一半
                if (needLoad) {
                    runCatching { hookRenamedCardLoad(bridge, cl, pkg) }
                        .onFailure { YLog.error("$TAG: renamed load locate failed", it) }
                }
                if (needCatalog) {
                    runCatching { hookRenamedGridList(bridge, cl) }
                        .onFailure { YLog.error("$TAG: renamed grid locate failed", it) }
                }
            }
        }.onFailure { YLog.error("$TAG: structural locate failed", it) }
    }

    /**
     * 接管单张卡片的视图加载。
     *
     * 插件把「造 InstantCardWidget 并回调」的静态入口改名了，但签名稳定：
     * 上下文、卡片 id、卡片配置、宽、高、两个 boolean、一个 int、双参回调。
     * 回调结果对象的构造器签名也稳定（卡片、url、两个 int），它的 View 字段就是宿主最后 addView 的东西，
     * 所以把自己的视图写进那个字段即可，不需要插件的卡片引擎。
     */
    private fun hookRenamedCardLoad(bridge: DexKitBridge, cl: ClassLoader, pkg: String) {
        val intType = Integer.TYPE
        val cardConfigClass = "pantanal.app.bean.CardConfigInfo".toClassOrNull(cl)
            ?: run {
                YLog.error("$TAG: CardConfigInfo not found, renamed load locate skipped")
                return
            }
        val cardConfigName = cardConfigClass.name

        // 按签名找单卡加载入口：9 个参数，具体类型见 isRenamedLoadParams
        val loadHit = runCatching {
            bridge.findMethod {
                matcher {
                    paramTypes(
                        classOf<Context>(), null, cardConfigClass, null, null, null, null, null, null
                    )
                }
            }.checkDataList("$TAG renamed card loader", onlyOne = false)
                .singleOrNull { isRenamedLoadParams(it.paramTypeNames, cardConfigName) }
        }.getOrNull() ?: run {
            YLog.warn("$TAG: renamed card loader not found, load path stays unhooked")
            return
        }
        // 用 DexKit 给的方法名在运行期类里取回方法句柄
        val load = loadHit.className.toClassOrNull(cl)?.resolve()?.firstMethodOrNull {
            name = loadHit.methodName
            parameterCount = 9
        } ?: return

        var widgetCtor: ConstructorResolver<Any>? = null
        var viewSlot: FieldResolver<Any>? = null
        // 找结果卡片类：4 参构造器 (卡片, String, int, int)，且带一个 View 字段
        val ctorCandidates = runCatching {
            bridge.findMethod {
                matcher {
                    name("<init>")
                    paramTypes(null, classOf<String>(), null, null)
                }
            }.checkDataList("$TAG renamed card widget ctor", onlyOne = false)
        }.getOrElse {
            YLog.warn("$TAG: card widget class not found")
            return
        }
        for (hit in ctorCandidates) {
            // DexKit 只按类型位匹配，这里按解析后的类型名再筛一遍
            if (hit.paramTypeNames.size != 4) continue
            if (canonicalTypeName(hit.paramTypeNames[1]) != "java.lang.String") continue
            if (canonicalTypeName(hit.paramTypeNames[2]) != "int") continue
            if (canonicalTypeName(hit.paramTypeNames[3]) != "int") continue
            val clazz = hit.className.toClassOrNull(cl) ?: continue
            val ctor = clazz.resolve().constructor {
                parameters { types ->
                    types.size == 4 && types[1] == classOf<String>() &&
                            types[2] == classOf<Int>() && types[3] == classOf<Int>()
                }
            }.firstOrNull() ?: continue
            val slot = clazz.resolve().firstFieldOrNull { type = View::class } ?: continue
            widgetCtor = ctor
            viewSlot = slot
            break
        }
        val ctor = widgetCtor
        val slot = viewSlot
        if (ctor == null || slot == null) {
            YLog.warn("$TAG: card widget class not found")
            return
        }

        // 下标全部从声明类型推，不写死参数顺序
        val types = load.self.parameterTypes
        val contextIndex = types.indexOfParam { it isSubclassOf classOf<Context>() }
        val configIndex = types.indexOfParam { it isSubclassOf cardConfigClass }
        val callbackIndex = types.indexOfParam { isCallbackType(it, 2) }
        if (contextIndex < 0 || configIndex <= 0 || callbackIndex < 0) return
        // 卡片 id 紧挨在卡片数据前面，宽高紧随其后，位置对不上就按 0（铺满）
        val cardIdIndex = configIndex - 1
        val widthIndex =
            if (configIndex + 1 < types.size && types[configIndex + 1] == intType) configIndex + 1 else -1
        val heightIndex =
            if (configIndex + 2 < types.size && types[configIndex + 2] == intType) configIndex + 2 else -1
        val cardInvoke = callbackInvokeOf(types[callbackIndex]) ?: return

        // 只接管第三方 widget 卡片，其它卡片走原实现
        load.intercept {
            val cardConfig = args[configIndex] ?: return@intercept proceed()
            val url = pluginPropOrNull(cardConfig, "getInstantCardUrl") as? String
            if (url == null || !url.startsWith(APPWIDGET_SCHEME)) return@intercept proceed()

            val userAgentContext = args[contextIndex] as? Context ?: return@intercept proceed()
            val onCardLoaded = args[callbackIndex] ?: return@intercept proceed()
            val cardId = args[cardIdIndex] as? Int ?: 0
            val cardWidth = if (widthIndex >= 0) (args[widthIndex] as? Int) ?: 0 else 0
            val cardHeight = if (heightIndex >= 0) (args[heightIndex] as? Int) ?: 0 else 0
            val cardType = pluginPropOrNull(cardConfig, "getType") as? Int ?: 0

            // 主线程造视图、拼结果对象，按 200 / 201 两个状态码回调
            mainHandler.post {
                runCatching {
                    val view = createNativeCellView(
                        userAgentContext, pkg, cardId, url, cardWidth, cardHeight
                    )
                    val widget = newRenamedCardWidget(ctor, slot, view, url, cardType, cardId)
                    cardInvoke.copy().of(onCardLoaded).invoke(200, widget)
                    cardInvoke.copy().of(onCardLoaded).invoke(201, widget)
                }.onFailure { YLog.error("$TAG: failed to render AppWidget cell for $url", it) }
            }
            null
        }
        YLog.info("$TAG: renamed card loader hooked: " + loadHit.className + "#" + loadHit.methodName)
    }

    /**
     * 接管锁屏宫格列表，把第三方 widget 作为条目追加进去。
     *
     * 条目数据类、坐标类、尺寸类、描述类都被改名，只能按构造器签名定位。
     * 列表入口选适配器里接 ArrayList 的 setter：宫格的两次刷新（手动 refresh 与 Flow 收集）
     * 都先走它，在这里按条目 id 去重追加，两条路径同时覆盖。
     */
    private fun hookRenamedGridList(bridge: DexKitBridge, cl: ClassLoader) {
        // 条目类：6 参构造器 (int, String, 坐标, 尺寸, 描述, int)，不含数组参数
        val itemHit = runCatching {
            bridge.findMethod {
                matcher {
                    name("<init>")
                    paramTypes(classOf<Int>(), classOf<String>(), null, null, null, classOf<Int>())
                }
            }.checkDataList("$TAG renamed grid item ctor", onlyOne = false)
                .singleOrNull { hit ->
                hit.paramTypeNames.size == 6 &&
                        hit.paramTypeNames.none { canonicalTypeName(it).startsWith("[") }
            }
        }.getOrNull() ?: run {
            YLog.warn("$TAG: renamed grid item class not found")
            return
        }
        val itemClass = itemHit.className.toClassOrNull(cl) ?: run {
            YLog.warn("$TAG: renamed grid item class not found")
            return
        }
        val itemCtor = itemClass.resolve().constructor {
            parameters { types ->
                types.size == 6 && types[0] == classOf<Int>() && types[1] == classOf<String>()
            }
        }.firstOrNull() ?: return
        // 从构造器的第 3 / 4 / 5 个参数类型推出坐标、尺寸、描述三个类各自的构造器
        val itemTypes = itemCtor.self.parameterTypes
        if (itemTypes.size != 6) return
        val locationCtor = itemTypes[2].resolve().constructor {
            parameters { types ->
                types.size == 2 && types[0] == classOf<Int>() && types[1] == classOf<Int>()
            }
        }.firstOrNull() ?: return
        val sizeCtor = itemTypes[3].resolve().constructor {
            parameters { types ->
                types.size == 2 && types[0] == classOf<Int>() && types[1] == classOf<Int>()
            }
        }.firstOrNull() ?: return
        val descCtor = itemTypes[4].resolve().constructor {
            parameters { types -> types.size == 3 && types[0] == classOf<String>() }
        }.firstOrNull() ?: return

        // 字段按类型取：String 是唯一 id；坐标类 / 尺寸类各取一个 int 字段当行号与行跨度
        val uniqueIdField = itemClass.resolve().firstFieldOrNull { type = String::class } ?: return
        val locationField = itemClass.resolve().firstFieldOrNull { type = itemTypes[2].kotlin } ?: return
        val sizeField = itemClass.resolve().firstFieldOrNull { type = itemTypes[3].kotlin } ?: return
        val rowField = itemTypes[2].resolve().firstFieldOrNull { type = Int::class } ?: return
        val rowSpanField = itemTypes[3].resolve().firstFieldOrNull { type = Int::class } ?: return

        // 适配器：有 getItemViewType(int)，且有一个接 ArrayList、返回 void 的批量设置方法
        val adapterHit = runCatching {
            bridge.findClass {
                matcher { addMethod { name("getItemViewType"); paramTypes(classOf<Int>()) } }
            }.checkDataList("$TAG renamed grid adapter", onlyOne = false)
        }.getOrNull()?.firstOrNull { data ->
            data.findMethod { matcher { paramTypes(classOf<ArrayList<*>>()) } }
                .checkDataList("$TAG renamed grid adapter setItems", onlyOne = false)
                .any { canonicalTypeName(it.returnTypeName) == "void" }
        } ?: run {
            YLog.warn("$TAG: renamed grid adapter not found")
            return
        }
        val setItemsHit = adapterHit.findMethod { matcher { paramTypes(classOf<ArrayList<*>>()) } }
            .checkDataList("$TAG renamed grid adapter setItems", onlyOne = false)
            .singleOrNull { canonicalTypeName(it.returnTypeName) == "void" } ?: return
        val adapterClass = adapterHit.name.toClassOrNull(cl) ?: return
        val setItems = adapterClass.resolve().firstMethodOrNull {
            name = setItemsHit.methodName
            parameters { params -> params.size == 1 && params[0] == classOf<ArrayList<*>>() }
        } ?: return

        /** 按插件条目类的构造器拼一条合成条目：固定 viewType=1、id 前缀 lt-widget、行号与跨度由参数给出。 */
        fun createItem(url: String, row: Int, col: Int, rowSpan: Int, colSpan: Int): Any {
            // viewType=1 表示即时卡片；id 带固定前缀；位置 / 跨度 / 描述按参数填
            val typeId = syntheticTypeId(url)
            return itemCtor.create(
                1,
                "lt-widget|$url",
                locationCtor.create(row, col),
                sizeCtor.create(rowSpan, colSpan),
                descCtor.create(url, typeId, typeId),
                0,
            )
        }

        // 每次设置列表前先把第三方条目补齐，再交回原实现做 diff
        setItems.intercept {
            val incoming = (firstArgOrNull<Any>() as? ArrayList<*>) ?: return@intercept proceed()
            val merged = ArrayList<Any?>(incoming)
            runCatching {
                val ctx = hostApplication ?: return@runCatching
                val specs = eligibleLockProviders(ctx).map { lockWidgetSpec(it) }
                if (specs.isEmpty()) return@runCatching
                // 遍历现有条目：记下已占用的 id，并算出目前排到第几行
                val existing = HashSet<String>()
                var nextRow = 0
                for (item in merged) {
                    if (item == null) continue
                    (fieldValue(uniqueIdField, item) as? String)?.let { existing.add(it) }
                    val location = fieldValue(locationField, item) ?: continue
                    val row = fieldValue(rowField, location) as? Int ?: continue
                    val span =
                        (fieldValue(sizeField, item)?.let { fieldValue(rowSpanField, it) } as? Int) ?: 1
                    if (row + span > nextRow) nextRow = row + span
                }
                // 逐个追加还没出现过的第三方条目，行号依次往下排
                var added = 0
                for ((url, sizeCode) in specs) {
                    if (!existing.add("lt-widget|$url")) continue
                    val colSpan = if (sizeCode == SIZE_2X1) 2 else 1
                    merged.add(createItem(url, nextRow, 0, 1, colSpan))
                    nextRow += 1
                    added += 1
                }
                YLog.info("$TAG: grid injected $added third-party item(s), rows = $nextRow")
            }.onFailure { YLog.error("$TAG: grid injection failed", it) }
            proceed(arrayOf<Any?>(merged))
        }
        YLog.info("$TAG: renamed grid hook installed: " + adapterHit.name + "#" + setItemsHit.methodName)
    }

    /** 结构定位用的类型名归一，dex 描述符与已解析类名都归到点号形式。 */
    private fun canonicalTypeName(raw: String?): String {
        if (raw.isNullOrEmpty()) return ""
        var name = raw
        if (name.startsWith("L") && name.endsWith(";")) name = name.substring(1, name.length - 1)
        return when (name) {
            "I" -> "int"
            "Z" -> "boolean"
            "V" -> "void"
            "J" -> "long"
            "F" -> "float"
            "D" -> "double"
            "B" -> "byte"
            "S" -> "short"
            "C" -> "char"
            else -> name.replace('/', '.').substringBefore('<')
        }
    }

    /** 单卡加载入口的参数表：Context, int, CardConfigInfo, int, int, boolean, boolean, int, 双参回调。 */
    private fun isRenamedLoadParams(names: List<String>, configName: String): Boolean {
        if (names.size != 9) return false
        if (canonicalTypeName(names[0]) != "android.content.Context") return false
        if (canonicalTypeName(names[1]) != "int") return false
        if (canonicalTypeName(names[2]) != configName) return false
        if (canonicalTypeName(names[3]) != "int" || canonicalTypeName(names[4]) != "int") return false
        if (canonicalTypeName(names[5]) != "boolean" || canonicalTypeName(names[6]) != "boolean") return false
        if (canonicalTypeName(names[7]) != "int") return false
        return canonicalTypeName(names[8]) == "kotlin.jvm.functions.Function2"
    }

    /** 读一个字段值；resolver 只能绑一次实例，所以每次读都复制一份再绑，读不到返回 null。 */
    private fun fieldValue(field: FieldResolver<*>, instance: Any): Any? =
        runCatching { (field.copy() as FieldResolver<Any>).of(instance).get() }.getOrNull()

    /** 按签名拼出插件的结果卡片对象，再把我们的视图写进它的 View 字段。 */
    private fun newRenamedCardWidget(
        ctor: ConstructorResolver<Any>,
        viewSlot: FieldResolver<Any>,
        view: View,
        url: String,
        cardType: Int,
        cardId: Int,
    ): Any {
        val widget = ctor.create(null, url, cardType, cardId)
        viewSlot.copy().of(widget).set(view)
        return widget
    }

    /**
     * 读插件数据对象上的一个无参 getter，取不到（字段缺失、类型不符）都返回 null。
     *
     * 卡片数据类由插件自己提供，各版本字段不保证一致，所以统一按缺省值处理。
     */
    private fun pluginPropOrNull(item: Any, getter: String): Any? {
        val method = item.asResolver().firstMethodOrNull { name = getter }
        if (method == null) {
            YLog.debug("$TAG: plugin property $getter not found")
            return null
        }
        return runCatching { method.invoke() }
            .onFailure { YLog.debug("$TAG: plugin property $getter read failed", it) }
            .getOrNull()
    }

    /**
     * 声明参数里第一个满足条件的下标，找不到返回 -1。
     *
     * 插件各版本的参数个数、顺序都不保证一致，所以定位只用声明类型，不写死下标。
     */
    private fun Array<out Class<*>>.indexOfParam(predicate: (Class<*>) -> Boolean): Int =
        indexOfFirst(predicate)

    /**
     * 声明类型是不是「一个 invoke 带 N 个参数」的回调接口（Kotlin 的 `FunctionN` 就是这样）。
     *
     * 只看接口：普通类不去枚举声明方法。插件类里有方法的签名指向 dex 里并不存在的类型
     * （例如 proto 生成类），枚举 `declaredMethods` 会抛 NoClassDefFoundError 而不是返回 false。
     */
    private fun isCallbackType(type: Class<*>, parameterCount: Int): Boolean {
        if (!type.isInterface) return false
        return runCatching {
            type.declaredMethods.any { it.name == "invoke" && it.parameterTypes.size == parameterCount }
        }.getOrDefault(false)
    }

    /** 回调接口上声明的 `invoke`：接口自己声明的方法比实现类更稳，拿到后可以复制给多个回调用。 */
    @Suppress("UNCHECKED_CAST")
    private fun callbackInvokeOf(type: Class<*>): MethodResolver<Any>? =
        (type as Class<Any>).resolve().firstMethodOrNull { name = "invoke" }

    /** 按声明类型给参数填零值，未知类型给 null。 */
    private fun zeroOf(type: Class<*>): Any? = when (type) {
        classOf<Int>() -> 0
        classOf<Boolean>() -> false
        classOf<Long>() -> 0L
        classOf<Float>() -> 0f
        else -> null
    }

    /**
     * 把代理收到的调用原样转给被代理的回调对象。
     *
     * 转发只有 `Method.invoke` 一条路：代理拿到的是运行期的 `java.lang.reflect.Method`，KavaRef 解析不到这种句柄。
     */
    private fun invokeDelegate(origin: Any, method: Method, params: Array<Any?>?): Any? =
        try {
            method.invoke(origin, *(params ?: emptyArray()))
        } catch (e: InvocationTargetException) {
            throw e.targetException
        }

    /**
     * 把合成的第三方卡片并进插件给的卡片列表，同 url 的以插件给的为准。
     *
     * 列表可能不可变，所以返回新列表；没有新增时返回原列表，避免每次数据回调都多造一份。
     */
    private fun mergeSyntheticCards(cards: List<*>, cl: ClassLoader): List<*> {
        val ctx = hostApplication ?: return cards
        val synthetic = runCatching { buildSyntheticCardConfigs(cl, ctx) }
            .onFailure { YLog.error("$TAG: buildSyntheticCardConfigs failed", it) }
            .getOrDefault(emptyList())
        if (synthetic.isEmpty()) return cards
        // 插件自带的卡片 url 先占位，同 url 的合成卡片不再重复添加
        val exist = HashSet<String>()
        for (card in cards) {
            val url = card?.let { pluginPropOrNull(it, "getInstantCardUrl") as? String } ?: continue
            exist.add(url)
        }
        // 拼新列表而不是改原列表（原列表可能不可变）；没有新增就返回原列表
        val merged = ArrayList<Any?>(cards.size + synthetic.size).apply { addAll(cards) }
        for (card in synthetic) {
            val url = pluginPropOrNull(card, "getInstantCardUrl") as? String ?: continue
            if (exist.add(url)) merged.add(card)
        }
        return if (merged.size == cards.size) cards else merged
    }

    /**
     * 记下用户在面板里点的那张第三方卡片：宫格随后加载到这个 url 时就知道要开配置页。
     */
    private fun rememberClickedCard(card: Any) {
        val url = pluginPropOrNull(card, "getInstantCardUrl") as? String ?: return
        if (!url.startsWith(APPWIDGET_SCHEME)) return
        // 去掉查询参数再记：宫格加载时 url 可能带了额外参数
        pendingConfigureUrl = url.substringBefore("?")
        pendingConfigureTimeMs = SystemClock.elapsedRealtime()
    }

    /**
     * 造一张卡片实际显示的 view：能起真实 widget 就起真实 widget，否则退回静态预览。
     *
     * 壁纸进程里点卡片进来的那次加载（[CARD_CENTER_CHILD_CARD_ID] 之外的 id、非预览 url、
     * 带配置页）还要顺带通知 SystemUI 侧开配置页，因为面板进程不能自己开。
     */
    private fun createNativeCellView(
        ctx: Context,
        hostPkg: String,
        cardId: Int,
        url: String,
        cardWidth: Int,
        cardHeight: Int,
    ): View {
        // url 去掉协议后是「组件短名|尺寸码」，把组件短名解析成 ComponentName
        val payload = url.removePrefix(APPWIDGET_SCHEME)
        val comp = ComponentName.unflattenFromString(payload.substringBefore("|"))
        val appCtx = hostApplication ?: ctx.applicationContext

        // 外层容器：未知尺寸先铺满，给个半透明底，widget 起不来时也不至于空白
        val wrapper = FrameLayout(ctx).apply {
            layoutParams = ViewGroup.LayoutParams(
                if (cardWidth > 0) cardWidth else ViewGroup.LayoutParams.MATCH_PARENT,
                if (cardHeight > 0) cardHeight else ViewGroup.LayoutParams.MATCH_PARENT,
            )
            background = GradientDrawable().apply { setColor(Color.argb(68, 22, 22, 26)) }
        }
        if (comp == null) return wrapper

        // 组件认不出或 provider 不在系统列表里，只返回占位容器
        val info = providerInfoOf(appCtx, comp) ?: return wrapper
        val canonicalUrl = url.substringBefore("?")

        // SystemUI 侧：已解锁才起真实 widget（锁屏未解锁时拿不到 provider 数据），起不来再退回静态预览
        if (hostPkg == SYSTEMUI_PKG) {
            ensureConfigureReceiver(appCtx)
            val um = appCtx.getSystemService(classOf<UserManager>())
            if (um == null || um.isUserUnlocked) {
                val live = runCatching {
                    createLiveWidgetView(appCtx, ctx, info, canonicalUrl, cardWidth, cardHeight)
                }.onFailure {
                    YLog.error("$TAG: createLiveWidgetView failed for $comp", it)
                }.getOrNull()
                if (live != null) {
                    wrapper.background = null
                    wrapper.clipChildren = true
                    wrapper.addView(live)
                    return wrapper
                }
            }
        }

        // 壁纸进程里点进来的加载：刚在面板点过的卡片，转告 SystemUI 去开配置页
        if (hostPkg == WALLPAPERS_PKG &&
            cardId != CARD_CENTER_CHILD_CARD_ID &&
            !url.contains("__PREVIEW__") &&
            info.configure != null
        ) {
            // 只有点击时间窗内、非预览、且 provider 带配置页的卡片才算
            val now = SystemClock.elapsedRealtime()
            if (pendingConfigureUrl == canonicalUrl && (now - pendingConfigureTimeMs) < CONFIGURE_WINDOW_MS) {
                pendingConfigureUrl = null
                runCatching {
                    appCtx.sendBroadcast(SYSTEMUI_PKG) {
                        action = ACTION_CONFIGURE_WIDGET
                        putExtra(EXTRA_SLOT_KEY, canonicalUrl)
                        putExtra(EXTRA_PROVIDER, comp.flattenToShortString())
                    }
                }
            }
        }

        // 兜底：用静态预览铺满容器
        val preview = buildStaticPreview(ctx, info, cardWidth, cardHeight)
        wrapper.background = null
        wrapper.addView(
            preview,
            FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT,
            ),
        )
        return wrapper
    }

    /**
     * 用 [AppWidgetHost] 起一个真实的 widget view，并按卡片尺寸缩放。
     *
     * 原生给的 widget 是按自己声明的尺寸渲染的，直接塞进锁屏小卡片会溢出，
     * 所以按「虚拟 96dp 高」反算一个更大的布局尺寸再整体缩放回去，正好铺满卡片。
     */
    private fun createLiveWidgetView(
        appCtx: Context,
        viewCtx: Context,
        info: AppWidgetProviderInfo,
        slotKey: String,
        cardWidthPx: Int,
        cardHeightPx: Int,
    ): AppWidgetHostView? {
        val host = ensureHost(appCtx)
        val widgetId = getOrAllocateWidgetId(appCtx, host, info, slotKey) ?: return null

        // 造 host view 并纳入托管：清内边距、挂点击代理、抹平圆角
        val hostView = host.createView(viewCtx, widgetId, info)
        managedHostViews.add(hostView)
        hostView.setAppWidget(widgetId, info)
        hostView.setPadding(0, 0, 0, 0)
        attachInteractionHandler(hostView)
        hostView.post { flattenWidgetCorners(hostView) }

        // 卡片像素尺寸换算成 dp；尺寸未知按 60dp
        val density = viewCtx.resources.displayMetrics.density.coerceAtLeast(1f)
        val cellWDp = if (cardWidthPx > 0) (cardWidthPx / density).toInt() else 60
        val cellHDp = if (cardHeightPx > 0) (cardHeightPx / density).toInt() else 60

        // 以 96dp 为虚拟高度反推缩放比：先按放大后的虚拟尺寸布局，再整体 scale 回卡片大小
        val targetVirtualHDp = 96f
        val scale = (cellHDp / targetVirtualHDp).coerceIn(0.55f, 1.0f)
        val virtualWDp = (cellWDp / scale).toInt()
        val virtualHDp = (cellHDp / scale).toInt()
        val virtualWPx = (virtualWDp * density).toInt()
        val virtualHPx = (virtualHDp * density).toInt()

        hostView.layoutParams = FrameLayout.LayoutParams(virtualWPx, virtualHPx, Gravity.CENTER)
        hostView.scaleX = scale
        hostView.scaleY = scale
        // 把虚拟尺寸告诉 widget，让它按这个尺寸渲染内容
        hostView.updateAppWidgetSize(
            Bundle(),
            listOf(SizeF(virtualWDp.toFloat(), virtualHDp.toFloat()))
        )
        return hostView
    }

    /**
     * 把 widget 自带的圆角与内边距抹平，让它铺满卡片。
     *
     * 各家 widget 的层级差别很大：有的外面套一层满屏容器，有的直接把 Glance 画在 ImageView 上，
     * 所以这里逐层判断「满屏 / 唯一子 view / 图片层」，只为这些层去掉背景与圆角；
     * 遇到纯色 Glance 背景时把颜色提到外层容器上，避免内层圆角把颜色切掉一角。
     */
    private fun flattenWidgetCorners(hostView: AppWidgetHostView) {
        runCatching {
            hostView.setPadding(0, 0, 0, 0)
            if (hostView.isEmpty()) return
            val root = hostView.firstChild
            stretchToFill(root)
            flattenViewBackground(root)

            // 根布局是容器时逐个子 view 处理：满屏 / 唯一子 view / 图片层都撑满并抹掉背景
            if (root is ViewGroup) {
                val singleChildWrapper = root.childCount == 1
                var hasPhotoContentChild = false
                for (i in 0 until root.childCount) {
                    val child = root.child(i)
                    val childLp = child.layoutParams
                    val childIsFullBleed = childLp != null &&
                            childLp.width == ViewGroup.LayoutParams.MATCH_PARENT &&
                            childLp.height == ViewGroup.LayoutParams.MATCH_PARENT
                    val resName = if (child.id != View.NO_ID) {
                        runCatching { child.resources.getResourceEntryName(child.id) }.getOrNull()
                            .orEmpty()
                    } else ""
                    val isWidgetPhotoLayer = child is ImageView &&
                            (resName == "widget_image" || resName == "widget_gradient")
                    if (isWidgetPhotoLayer) hasPhotoContentChild = true

                    if (singleChildWrapper || childIsFullBleed || isWidgetPhotoLayer) stretchToFill(
                        child
                    )
                    flattenViewBackground(child)
                    if (isWidgetPhotoLayer) {
                        (child.drawable as? GradientDrawable)?.let { flattenDrawable(it) }
                    }
                    // 两层结构里常见第一层是满屏 Glance 背景：能采样出纯色就提到外层容器
                    if (child is ViewGroup && child.childCount >= 2) {
                        val first = child.firstChild
                        val firstLp = first.layoutParams
                        val firstIsFullBleed = firstLp != null &&
                                firstLp.width == ViewGroup.LayoutParams.MATCH_PARENT &&
                                firstLp.height == ViewGroup.LayoutParams.MATCH_PARENT
                        if (first is ImageView && firstIsFullBleed && first.drawable != null &&
                            first.drawable !is BitmapDrawable
                        ) {
                            val sampled = sampleGlanceBackground(first.drawable)
                            if (sampled != null) {
                                val (bgColor, isCompletelyUniform) = sampled
                                root.background = bgColor.toDrawable()
                                if (isCompletelyUniform) {
                                    first.setImageDrawable(bgColor.toDrawable())
                                    stretchToFill(first)
                                }
                            }
                        } else if (first != null && firstIsFullBleed) {
                            flattenViewBackground(first)
                        }
                    }
                }
                // 有图片内容层时根布局不留内边距，再递归抹掉满屏子树的背景
                if (hasPhotoContentChild) root.setPadding(0, 0, 0, 0)
                flattenFullBleedSubtree(root)
            }
        }
    }

    /** 递归处理满屏子 view 的背景（含 android.R.id.background 这种约定俗成的层）。 */
    private fun flattenFullBleedSubtree(group: ViewGroup) {
        for (i in 0 until group.childCount) {
            val child = group.child(i)
            val lp = child.layoutParams
            val isFullBleed = (lp != null &&
                    lp.width == ViewGroup.LayoutParams.MATCH_PARENT &&
                    lp.height == ViewGroup.LayoutParams.MATCH_PARENT) ||
                    child.id == android.R.id.background
            // 只有满屏层和约定俗成的 background 层要抹背景
            if (isFullBleed) flattenViewBackground(child)
            if (child is ViewGroup) flattenFullBleedSubtree(child)
        }
    }

    /** 把 view 撑成满屏并清掉外边距；已经有满屏布局的就不写回，省一次 requestLayout。 */
    private fun stretchToFill(v: View) {
        // 关掉 outline 裁切，圆角轮廓不影响子内容
        v.clipToOutline = false
        val lp = v.layoutParams ?: return
        var changed = false
        if (lp.width != ViewGroup.LayoutParams.MATCH_PARENT) {
            lp.width = ViewGroup.LayoutParams.MATCH_PARENT
            changed = true
        }
        if (lp.height != ViewGroup.LayoutParams.MATCH_PARENT) {
            lp.height = ViewGroup.LayoutParams.MATCH_PARENT
            changed = true
        }
        if (lp is ViewGroup.MarginLayoutParams &&
            (lp.leftMargin != 0 || lp.topMargin != 0 || lp.rightMargin != 0 || lp.bottomMargin != 0)
        ) {
            lp.setMargins(0, 0, 0, 0)
            changed = true
        }
        if (changed) v.layoutParams = lp
    }

    /** 去掉 view 自身背景里的圆角并关掉 outline 裁切。 */
    private fun flattenViewBackground(v: View) {
        v.clipToOutline = false
        val bg = v.background ?: return
        flattenDrawable(bg)
    }

    /** 把一层 drawable 里的圆角与 inset 全部清零，容器类 drawable 递归处理。 */
    private fun flattenDrawable(d: Drawable) {
        when (d) {
            is GradientDrawable -> {
                d.mutate()
                d.cornerRadius = 0f
                d.cornerRadii = null
            }

            is RippleDrawable -> {
                d.mutate()
                for (i in 0 until d.numberOfLayers) flattenDrawable(d.getDrawable(i))
            }

            is LayerDrawable -> {
                d.mutate()
                for (i in 0 until d.numberOfLayers) flattenDrawable(d.getDrawable(i))
            }

            is InsetDrawable -> d.drawable?.let { flattenDrawable(it) }
        }
    }

    /**
     * 采样 Glance 画的纯色背景：32x32 画一遍，四角颜色一致就当作纯色背景。
     *
     * 返回「颜色 + 是否整块都是这个色」：整块纯色时连中心都一样，可以直接换掉内层图片。
     */
    private fun sampleGlanceBackground(d: Drawable): kotlin.Pair<Int, Boolean>? =
        runCatching {
            val size = 32
            val bmp = createBitmap(size, size)
            val canvas = Canvas(bmp)
            val oldBounds = d.copyBounds()
            d.setBounds(0, 0, size, size)
            d.draw(canvas)
            d.bounds = oldBounds
            val center = bmp[16, 16]
            val q1 = bmp[10, 10]
            val q2 = bmp[22, 10]
            val q3 = bmp[10, 22]
            val q4 = bmp[22, 22]
            bmp.recycle()
            // 四角颜色一致且不透明才算背景色；中心同色说明整块都是这个色
            if (Color.alpha(q1) > 200 && q1 == q2 && q1 == q3 && q1 == q4) q1 to (center == q1) else null
        }.getOrNull()

    /**
     * 造一个 RemoteViews$InteractionHandler 代理，把 widget 内的点击转给 [handleWidgetClick]。
     *
     * KavaRef 没有动态代理能力，接口对象只能交给 [Proxy] 生成；接口类本身仍由 KavaRef 定位。
     */
    private fun createInteractionHandlerProxy(): Any? {
        return runCatching {
            val handlerInterface = "android.widget.RemoteViews\$InteractionHandler".toClassOrNull()
            if (handlerInterface == null) {
                YLog.error("$TAG: RemoteViews.InteractionHandler not found, skip click proxy")
                return@runCatching null
            }
            Proxy.newProxyInstance(
                handlerInterface.classLoader,
                arrayOf(handlerInterface)
            ) { _, method, args ->
                // 代理方法由宿主调用：异常只记日志并返回 false，让点击回退宿主默认处理
                runCatching {
                    // 只接管 onInteraction：带 PendingIntent 时交给自己的点击处理，其它返回 false 走默认
                    if (method.name == "onInteraction" && args != null && args.size >= 3) {
                        val view = args[0] as? View
                        val pendingIntent = args[1] as? PendingIntent
                        if (pendingIntent != null) {
                            handleWidgetClick(view, pendingIntent, args[2])
                            return@runCatching true
                        }
                    }
                    false
                }.onFailure { YLog.error("$TAG: InteractionHandler proxy failed", it) }
                    .getOrDefault(false)
            }
        }.onFailure { YLog.error("$TAG: createInteractionHandlerProxy failed", it) }.getOrNull()
    }

    /** 给单个 host view 挂上点击代理（AppWidgetHostView#setInteractionHandler 是隐藏 API）。 */
    private fun attachInteractionHandler(hostView: AppWidgetHostView) {
        runCatching {
            val proxy = createInteractionHandlerProxy() ?: return
            // 运行期找不到隐藏 API 时只记日志跳过，点击交给宿主默认处理
            val setter = AppWidgetHostView::class.resolve()
                .firstMethodOrNull { name = "setInteractionHandler" }
            if (setter == null) {
                YLog.error("$TAG: AppWidgetHostView.setInteractionHandler not found, skip")
                return
            }
            setter.of(hostView).invoke(proxy)
        }.onFailure { YLog.error("$TAG: attachInteractionHandler failed", it) }
    }

    /**
     * 执行 widget 里的点击。
     *
     * 锁屏上点击需要先把 keyguard 收掉，所以优先交给 SystemUI 的 ActivityStarter；
     * 拿不到 ActivityStarter 或者它拒绝了，就直接发 PendingIntent，至少让点击有反应。
     */
    private fun handleWidgetClick(view: View?, pendingIntent: PendingIntent, response: Any?) {
        // 先从响应对象要 launchOptions（RemoteViews 起 PendingIntent 时需要）
        val launchOptions = if (view != null && response != null) {
            runCatching {
                // 响应对象由 RemoteViews 生成，方法缺失时按没有 launchOptions 处理
                response.asResolver().firstMethodOrNull {
                    name = "getLaunchOptions"
                    parameters(View::class)
                }?.invoke(view) as? Pair<*, *>
            }.onFailure { YLog.error("$TAG: getLaunchOptions failed", it) }.getOrNull()
        } else null

        // 真正执行点击：优先带 launchOptions 走 RemoteViews.startPendingIntent，起不来就直接 send()
        val fireAction = Runnable {
            val started = view != null && launchOptions != null && runCatching {
                val startPendingIntent = RemoteViews::class.resolve().firstMethodOrNull {
                    name = "startPendingIntent"
                    parameters(View::class, PendingIntent::class, Pair::class)
                }
                if (startPendingIntent == null) {
                    YLog.error("$TAG: RemoteViews.startPendingIntent not found, send directly")
                    false
                } else startPendingIntent.invoke(view, pendingIntent, launchOptions) as? Boolean == true
            }.getOrNull() == true
            if (!started) runCatching { pendingIntent.send() }
                .onFailure { YLog.error("$TAG: pendingIntent.send failed", it) }
        }

        // 不需要收 keyguard 的直接执行
        if (!shouldDismissKeyguardForPendingIntent(pendingIntent)) {
            fireAction.run()
            return
        }

        // 需要收 keyguard：优先让 SystemUI 的 ActivityStarter 执行
        val starter = getActivityStarter()
        if (starter != null) {
            val fillIn = launchOptions?.first as? Intent
            // 带实际 fillIn 的 Intent 不能走 startPendingIntentDismissingKeyguard，否则 fillIn 会丢
            val hasRealFillIn = fillIn != null && (
                    fillIn.action != null ||
                            fillIn.data != null ||
                            fillIn.component != null ||
                            fillIn.extras?.isEmpty == false
                    )
            if (pendingIntent.isActivity && !hasRealFillIn) {
                val sent = runCatching {
                    val startDismissing = starter.asResolver().firstMethodOrNull {
                        name = "startPendingIntentDismissingKeyguard"
                        parameters(PendingIntent::class)
                    }
                    if (startDismissing == null) {
                        YLog.error("$TAG: startPendingIntentDismissingKeyguard not found")
                        false
                    } else {
                        startDismissing.invoke(pendingIntent)
                        true
                    }
                }.getOrDefault(false)
                if (sent) return
            }
            // 改用 executeRunnableDismissingKeyguard 在收 keyguard 的同时执行动作
            val dispatched = runCatching {
                val executeDismissing = starter.asResolver().firstMethodOrNull {
                    name = "executeRunnableDismissingKeyguard"
                    parameters(
                        Runnable::class,
                        Runnable::class,
                        java.lang.Boolean.TYPE,
                        java.lang.Boolean.TYPE,
                        java.lang.Boolean.TYPE,
                    )
                }
                if (executeDismissing == null) {
                    YLog.error("$TAG: executeRunnableDismissingKeyguard not found")
                    false
                } else {
                    executeDismissing.invoke(fireAction, null, true, true, false)
                    true
                }
            }.getOrDefault(false)
            if (dispatched) return
        }

        // ActivityStarter 拿不到或拒绝执行，退回直接发 PendingIntent
        fireAction.run()
    }

    /**
     * 这次点击是否需要先收 keyguard。
     *
     * activity 一定要收；service 不能收（收了也没界面）；broadcast 只有明显是
     * Glance / trampoline 这类「转去开界面」的才收，否则会把通知类点击也拖到前台。
     */
    private fun shouldDismissKeyguardForPendingIntent(pendingIntent: PendingIntent): Boolean {
        if (pendingIntent.isActivity) return true
        if (pendingIntent.isService || pendingIntent.isForegroundService) return false
        if (pendingIntent.isBroadcast) {
            val getIntent = PendingIntent::class.resolve().firstMethodOrNull { name = "getIntent" }
            if (getIntent == null) {
                YLog.error("$TAG: PendingIntent.getIntent not found, dismiss keyguard")
                return true
            }
            val intent = runCatching { getIntent.of(pendingIntent).invoke() as? Intent }
                .getOrNull() ?: return true
            val action = intent.action.orEmpty().lowercase()
            val cmp = intent.component?.className.orEmpty().lowercase()
            return cmp.contains("glance") || cmp.contains("trampoline") ||
                    action.contains("glance") || action.contains("trampoline") ||
                    action.contains("start_activity") || action.contains("open_") ||
                    action.contains("launch_")
        }
        return true
    }

    /** 取 SystemUI 的 ActivityStarter，新老版本分别走 Dependency.get 与 sDependency 两条路。 */
    private fun getActivityStarter(): Any? {
        val cl = systemUiClassLoader ?: return null
        return runCatching {
            val dependencyClass = "com.android.systemui.Dependency".toClassOrNull(cl)
            val starterClass = "com.android.systemui.plugins.ActivityStarter".toClassOrNull(cl)
            if (dependencyClass == null || starterClass == null) {
                YLog.error("$TAG: Dependency or ActivityStarter not found, fallback to PendingIntent")
                return@runCatching null
            }
            // 新版本有静态 get(Class)，老版本只能从 sDependency 拿依赖
            runCatching {
                dependencyClass.resolve().firstMethodOrNull {
                    name = "get"; parameters(Class::class)
                }?.invoke(starterClass)
            }.getOrNull() ?: run {
                val sDependency = dependencyClass.resolve()
                    .firstFieldOrNull { name = "sDependency" }?.get<Any>()
                if (sDependency == null) {
                    YLog.error("$TAG: Dependency.sDependency not found, fallback to PendingIntent")
                    null
                } else sDependency.asResolver().firstMethodOrNull {
                    name = "getDependencyInner"
                    parameters(classOf<Any>())
                }?.invoke(starterClass)
            }
        }.onFailure { YLog.error("$TAG: getActivityStarter failed", it) }.getOrNull()
    }

    /**
     * 取槽位对应的 AppWidget id，没有就新分配一个。
     *
     * 槽位是卡片 url（不含参数），同一个槽位复用同一个 id；系统那边已经绑定别的 provider 时
     * 也要删掉重绑，否则 widget 会一直显示旧内容。
     */
    private fun getOrAllocateWidgetId(
        appCtx: Context,
        host: AppWidgetHost,
        info: AppWidgetProviderInfo,
        slotKey: String,
    ): Int? {
        val awm = AppWidgetManager.getInstance(appCtx)
        // 槽位有 id 且 provider 没变，直接复用
        val existing = slotKeyToWidgetId[slotKey]
        if (existing != null && awm.getAppWidgetInfo(existing)?.provider == info.provider) return existing
        // provider 变了或首次分配：删掉旧 id，重新分配并绑定
        slotKeyToWidgetId.remove(slotKey)
            ?.let { old -> runCatching { host.deleteAppWidgetId(old) } }
        val allocated = host.allocateAppWidgetId()
        if (!awm.bindAppWidgetIdIfAllowed(allocated, info.provider)) {
            host.deleteAppWidgetId(allocated)
            return null
        }
        slotKeyToWidgetId[slotKey] = allocated
        // 记到落盘表，进程重启后靠它和系统现存 id 对账
        runCatching {
            appCtx.getSharedPreferences(PREFS_WIDGET_IDS, Context.MODE_PRIVATE)
                .edit {
                    putInt(slotKey, allocated)
                }
        }
        return allocated
    }

    /** 取组件对应的 provider 信息；缓存没命中时刷新一次系统列表。 */
    private fun providerInfoOf(ctx: Context, comp: ComponentName): AppWidgetProviderInfo? {
        providerInfoCache[comp]?.let { return it }
        // 缓存没命中就刷新一次已安装 provider 列表
        AppWidgetManager.getInstance(ctx).installedProviders.forEach {
            providerInfoCache[it.provider] = it
        }
        return providerInfoCache[comp]
    }

    /** 注册配置广播接收器（进程内一次即可，SystemUI 侧收到后去开 provider 的配置页）。 */
    private fun ensureConfigureReceiver(appCtx: Context) {
        if (configureReceiverRegistered) return
        // 加锁后再查一次，确保只注册一次
        synchronized(this) {
            if (configureReceiverRegistered) return
            runCatching {
                val receiver = object : BroadcastReceiver() {
                    /** 处理 SystemUI 侧的配置广播：取出槽位与 provider 后打开配置页，异常只记日志。 */
                    override fun onReceive(context: Context, intent: Intent) {
                        // 接收器回调由宿主进程调度，异常只记日志，不能让它逃逸导致宿主崩溃
                        runCatching {
                            val slotKey = intent.getStringExtra(EXTRA_SLOT_KEY) ?: return@runCatching
                            val providerStr = intent.getStringExtra(EXTRA_PROVIDER) ?: return@runCatching
                            val comp = ComponentName.unflattenFromString(providerStr)
                                ?: return@runCatching
                            handleConfigureRequest(appCtx, slotKey, comp)
                        }.onFailure { YLog.error("$TAG: configure broadcast failed", it) }
                    }
                }
                appCtx.registerReceiver(
                    receiver,
                    IntentFilter(ACTION_CONFIGURE_WIDGET),
                    Context.RECEIVER_EXPORTED
                )
                configureReceiverRegistered = true
            }.onFailure { YLog.error("$TAG: register configure receiver failed", it) }
        }
    }

    /** 打开 provider 的配置页；startActivity 被拦时退回 IntentSender。 */
    private fun handleConfigureRequest(appCtx: Context, slotKey: String, comp: ComponentName) {
        runCatching {
            val info = providerInfoOf(appCtx, comp) ?: return
            val configureComp = info.configure ?: return

            val host = ensureHost(appCtx)
            val widgetId = getOrAllocateWidgetId(appCtx, host, info, slotKey) ?: return

            val configIntent = Intent(AppWidgetManager.ACTION_APPWIDGET_CONFIGURE).apply {
                component = configureComp
                putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            // 先试直接 startActivity，被安全拦截就退回 IntentSender 授权
            try {
                appCtx.startActivity(configIntent)
            } catch (_: SecurityException) {
                launchConfigureViaIntentSender(appCtx, widgetId)
            }
        }
    }

    /**
     * 借 AppWidgetHost 的服务端身份造一个配置用的 IntentSender。
     *
     * 三方 App 的配置页只认 createAppWidgetConfigIntentSender 给的授权，直接 startActivity 会被拦；
     * 这个隐藏方法各版本参数不一样，所以按参数类型造参，不要写死顺序之外的东西。
     */
    private fun launchConfigureViaIntentSender(appCtx: Context, widgetId: Int) {
        runCatching {
            // 拿 AppWidgetHost 的服务端 Binder，再用它造配置授权用的 IntentSender
            val service = AppWidgetHost::class.resolve()
                .firstFieldOrNull { name = "sService" }?.get<Any>()
            if (service == null) {
                YLog.error("$TAG: AppWidgetHost.sService not found, skip configure IntentSender")
                return
            }
            val createSender = service.asResolver().firstMethodOrNull {
                name = "createAppWidgetConfigIntentSender"
            } ?: return
            val args = arrayOfNulls<Any>(createSender.self.parameterCount)
            // 参数按类型造：String 给调用包名，下标 1 的 int 给 widget id，其余 int 给 NEW_TASK 标志
            createSender.self.parameterTypes.forEachIndexed { i, type ->
                args[i] = when (type) {
                    classOf<String>() -> appCtx.opPackageName
                    classOf<Int>() -> if (i == 1) widgetId else Intent.FLAG_ACTIVITY_NEW_TASK
                    else -> null
                }
            }
            val sender = createSender.invoke(*args) as? IntentSender ?: return
            sender.sendIntent(appCtx, 0, null, null, null)
        }
    }

    /**
     * 挑出锁屏上放得下的第三方 provider，按「应用名 + 组件短名」排序。
     *
     * 面板与宫格两条路径共用同一份挑选结果，避免可见范围互相漂移。
     */
    private fun eligibleLockProviders(ctx: Context): List<AppWidgetProviderInfo> {
        val pm = ctx.packageManager
        val allProviders = AppWidgetManager.getInstance(ctx).installedProviders
        // 同步刷新 provider 缓存
        providerInfoCache.clear()
        for (provider in allProviders) providerInfoCache[provider.provider] = provider

        // 只留能塞进 1x1 / 2x1 格子的：优先看 targetCell，其次看最小尺寸与可缩放范围
        val filtered = allProviders.filter { info ->
            val pkg = info.provider.packageName
            if (pkg.startsWith("com.oplus.keyguard")) return@filter false
            val fitsHeight = info.targetCellHeight == 1 ||
                    info.minHeight <= 120 ||
                    ((info.resizeMode and AppWidgetProviderInfo.RESIZE_VERTICAL) != 0 && info.minResizeHeight in 1..120)
            val fitsWidth = info.targetCellWidth in 1..2 ||
                    info.minWidth <= 220 ||
                    ((info.resizeMode and AppWidgetProviderInfo.RESIZE_HORIZONTAL) != 0 && info.minResizeWidth in 1..220)
            fitsHeight && fitsWidth
        }

        val labelMap = HashMap<String, String>(filtered.size)
        for (info in filtered) {
            val pkg = info.provider.packageName
            if (labelMap.containsKey(pkg)) continue
            val appInfo = runCatching { pm.getApplicationInfo(pkg, 0) }.getOrNull() ?: continue
            labelMap[pkg] = runCatching { pm.getApplicationLabel(appInfo).toString() }.getOrDefault(pkg)
        }
        return filtered.sortedBy { info ->
            val pkg = info.provider.packageName
            "${labelMap[pkg] ?: pkg}|${info.provider.shortClassName}".lowercase()
        }
    }

    /** provider 对应的锁屏 url 与格子尺寸：宽 1 格优先，否则按 2x1。 */
    private fun lockWidgetSpec(info: AppWidgetProviderInfo): kotlin.Pair<String, Int> {
        val sizeCode = if (info.targetCellWidth == 1 || info.minWidth <= 110) SIZE_1X1 else SIZE_2X1
        return "$APPWIDGET_SCHEME${info.provider.flattenToShortString()}|$sizeCode" to sizeCode
    }

    /**
     * 合成第三方卡片列表：把系统里装得下的 1x1 / 2x1 provider 逐个包装成原生卡片数据。
     *
     * 原生卡片数据类只留了带默认参数的构造器可用，所以先造一张空卡，再用 setter 填字段；
     * 结果按 loader 缓存 [CATALOG_TTL_MS]，面板反复打开时不用重复扫全量 provider。
     */
    private fun buildSyntheticCardConfigs(cl: ClassLoader, ctx: Context): List<Any> {
        // 用户还没解锁时锁屏数据不可读，不生成
        val um = ctx.getSystemService(classOf<UserManager>())
        if (um != null && !um.isUserUnlocked) return emptyList()

        val now = SystemClock.elapsedRealtime()
        // 缓存未过期且 loader 没换就复用
        cachedCatalog?.let {
            if (cachedCatalogCl === cl && (now - cachedCatalogTimeMs) < CATALOG_TTL_MS) return it
        }

        // 卡片数据类 + 带默认参数的构造器（倒数三个参数依次是 -1、mask、DefaultConstructorMarker）
        val cardClass = "pantanal.app.bean.CardConfigInfo".toClassOrNull(cl)
        if (cardClass == null) {
            YLog.error("$TAG: CardConfigInfo not found, skip synthetic cards")
            return emptyList()
        }
        val defaultCtor = cardClass.resolve().constructor {
            parameters { types ->
                types.size > 3 &&
                        types[types.size - 1].name == KOTLIN_DEFAULT_CTOR_MARKER &&
                        types[types.size - 2] == classOf<Int>() &&
                        types[types.size - 3] == classOf<Int>()
            }
        }.firstOrNull() ?: return emptyList()

        // setter 先整体校验：少一个就说明插件改了卡片数据结构，整表作废而不是写一半
        val setters = HashMap<String, MethodResolver<Any>>(CARD_SETTERS.size)
        for (name in CARD_SETTERS) {
            val resolver = cardClass.resolve().firstMethodOrNull {
                this.name = name
                parameterCount = 1
            } ?: continue
            setters[name] = resolver
        }
        if (setters.size != CARD_SETTERS.size) {
            YLog.warn("$TAG: CardConfigInfo miss setter ${CARD_SETTERS - setters.keys}")
            return emptyList()
        }

        val pm = ctx.packageManager
        val providers = eligibleLockProviders(ctx)

        // 分组标题按包名取应用名，同一应用的小组件排在一起
        val appLabelMap = HashMap<String, String>(providers.size)
        for (info in providers) {
            val pkg = info.provider.packageName
            if (!appLabelMap.containsKey(pkg)) {
                val appInfo = runCatching { pm.getApplicationInfo(pkg, 0) }.getOrNull()
                if (appInfo != null) {
                    appLabelMap[pkg] =
                        runCatching { pm.getApplicationLabel(appInfo).toString() }.getOrDefault(pkg)
                }
            }
        }

        val out = ArrayList<Any>(providers.size)
        val seenTypes = HashSet<Int>()

        // 一张卡片由一串单参 setter 拼出来，字段名固定，取值见下
        fun Any.setProp(setter: String, value: Any?) {
            val resolver = setters[setter] ?: return
            resolver.copy().of(this).invoke(value)
        }

        for (info in providers) {
            val pkg = info.provider.packageName
            val appLabel = appLabelMap[pkg] ?: continue
            val widgetLabel =
                runCatching { info.loadLabel(pm) }.getOrDefault(info.provider.shortClassName)
            // 分组图标用应用图标，插件只认字符串形式的图标地址
            val groupIconUri = iconUriCache.getOrPut(pkg) { ensureAppIconFileUri(ctx, pm, pkg) }
            val groupId = 700_000 + (pkg.hashCode() and 0x000FFFFF)

            val (url, sizeCode) = lockWidgetSpec(info)
            val typeId = syntheticTypeId(url)
            if (!seenTypes.add(typeId)) continue

            // 先造空卡，再逐字段填：类型 / 分组 / 尺寸 / 标题 / 图标 / 名称 / 组件 / url / 预览 / 锁屏显示
            val cfg = newDefaultCardConfig(defaultCtor)
            cfg.setProp("setType", typeId)
            cfg.setProp("setGroupId", groupId)
            cfg.setProp("setSize", sizeCode)
            cfg.setProp("setGroupTitle", appLabel)
            cfg.setProp("setGroupIcon", groupIconUri)
            cfg.setProp("setName", widgetLabel)
            cfg.setProp("setPackageName", pkg)
            cfg.setProp("setComponentName", info.provider.className)
            cfg.setProp("setInstantCardUrl", url)
            cfg.setProp("setMaterialPreview", groupIconUri)
            cfg.setProp("setReservedFlag", 0)
            cfg.setProp("setShowWhenLocked", true)
            out.add(cfg)
        }
        cachedCatalog = out
        cachedCatalogCl = cl
        cachedCatalogTimeMs = now
        return out
    }

    /**
     * 造一张空卡片。
     *
     * Kotlin 默认参数构造器把没传的参数换成占位值：除最后三个参数外全给「类型的零值」，
     * 后三个依次是 -1（全部走默认值）、127（默认参数标记位）、null（DefaultConstructorMarker）。
     */
    private fun newDefaultCardConfig(ctor: ConstructorResolver<*>): Any {
        val types = ctor.self.parameterTypes
        val args = arrayOfNulls<Any>(types.size)
        for (i in 0 until types.size - 3) args[i] = zeroOf(types[i])
        args[types.size - 3] = -1
        args[types.size - 2] = 127
        args[types.size - 1] = null
        return ctor.create(*args)
    }

    /** 把应用图标画成 PNG 存到缓存目录，返回 file:// uri（插件只认字符串形式的图标地址）。 */
    private fun ensureAppIconFileUri(ctx: Context, pm: PackageManager, pkg: String): String {
        val dir = File(ctx.cacheDir, "lt_lsw_icons").apply { mkdirs() }
        val file = File(dir, "$pkg.png")
        // 已经有非空文件就复用，否则画一张 96px 的 PNG 写进去
        if (!file.exists() || file.length() == 0L) {
            runCatching {
                val drawable = pm.getApplicationIcon(pkg)
                val size = 96
                val bmp = createBitmap(size, size)
                val canvas = Canvas(bmp)
                drawable.setBounds(0, 0, size, size)
                drawable.draw(canvas)
                FileOutputStream(file).use { out ->
                    bmp.compress(
                        Bitmap.CompressFormat.PNG,
                        90,
                        out
                    )
                }
                bmp.recycle()
            }
        }
        return if (file.exists() && file.length() > 0L) "file://${file.absolutePath}" else ""
    }

    /**
     * 静态预览：先垫应用图标，等容器真正上屏后再离屏渲染一次 widget 自带预览图。
     *
     * 预览图贵（要 apply RemoteViews + 画位图），所以：只在挂到窗口后做、按序号错峰、
     * 成功进 [previewCache]、失败进 [failedPreviewKeys] 不再重试。
     */
    private fun buildStaticPreview(
        ctx: Context,
        info: AppWidgetProviderInfo,
        cardWidthPx: Int,
        cardHeightPx: Int,
    ): View {
        // 夜间 / 白天用不同的占位底色；缓存键把尺寸与夜间模式都算进去
        val isNight = (ctx.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
                Configuration.UI_MODE_NIGHT_YES
        val container = FrameLayout(ctx).apply {
            background = GradientDrawable().apply {
                setColor(if (isNight) Color.argb(30, 255, 255, 255) else Color.argb(26, 0, 0, 0))
            }
            clipChildren = true
        }

        val pm = ctx.packageManager
        val pkg = info.provider.packageName
        val cacheKey =
            "${info.provider.flattenToShortString()}|${cardWidthPx}x${cardHeightPx}|$isNight"

        val imageView = ImageView(ctx).apply { scaleType = ImageView.ScaleType.FIT_CENTER }

        // 同键预览已经渲染过，直接铺满显示
        val cached = previewCache[cacheKey]
        if (cached != null && !cached.isRecycled) {
            if (info.previewLayout != 0) container.background = null
            imageView.setImageBitmap(cached)
            container.addView(
                imageView,
                FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT,
                ),
            )
            return container
        }

        // 还没预览时先用应用图标占位，等上屏后再异步渲染真预览
        val icon = iconCache.getOrPut(pkg) {
            runCatching { pm.getApplicationIcon(pkg) }.getOrNull() ?: Color.TRANSPARENT.toDrawable()
        }
        imageView.setImageDrawable(icon.constantState?.newDrawable(ctx.resources) ?: icon)
        val iconSize = dp(ctx, 32)
        container.addView(imageView, FrameLayout.LayoutParams(iconSize, iconSize, Gravity.CENTER))

        // 预览加载只触发一次；还没上屏就挂监听，等真正挂到窗口再触发
        var loadStarted = false
        val startPreviewLoad = {
            // 失败过的不再重试
            if (!loadStarted && !failedPreviewKeys.contains(cacheKey)) {
                loadStarted = true
                // 优先用 previewLayout 离屏渲染：后台线程预热目标包资源，主线程错峰 apply
                if (info.previewLayout != 0) {
                    val delayMs = 220L + (previewStaggerCounter.getAndIncrement() % 8) * 35L
                    previewExecutor.execute {
                        // 后台任务：任何异常都只记日志，不能让线程池任务把异常吞掉或影响后续任务
                        runCatching {
                        // 先在后台线程把目标包资源解析好，主线程第一次 apply RemoteViews 时不用现等
                        runCatching { ctx.createPackageContext(pkg, 0).resources }
                        mainHandler.postDelayed({
                            // 主线程延时任务同样包 runCatching，异常不能逃逸到宿主 Looper
                            runCatching {
                            if (!container.isAttachedToWindow) return@postDelayed
                            // 延时期间别的卡片可能已经渲染好同键预览，直接复用
                            val existing = previewCache[cacheKey]
                            if (existing != null && !existing.isRecycled) {
                                container.background = null
                                imageView.layoutParams = FrameLayout.LayoutParams(
                                    ViewGroup.LayoutParams.MATCH_PARENT,
                                    ViewGroup.LayoutParams.MATCH_PARENT,
                                )
                                imageView.scaleType = ImageView.ScaleType.FIT_CENTER
                                imageView.setImageBitmap(existing)
                                return@postDelayed
                            }
                            // 以卡片尺寸为输出大小，按与真实 widget 相同的方式放大布局再缩放绘制
                            val bmp = runCatching {
                                val density = ctx.resources.displayMetrics.density.coerceAtLeast(1f)
                                val outW = (if (cardWidthPx > 0) cardWidthPx else dp(
                                    ctx,
                                    60
                                )).coerceAtMost(600)
                                val outH = (if (cardHeightPx > 0) cardHeightPx else dp(
                                    ctx,
                                    60
                                )).coerceAtMost(400)
                                val cellWDp = outW / density
                                val cellHDp = outH / density
                                val scale = (cellHDp / 96f).coerceIn(0.55f, 1.0f)
                                val virtualWPx =
                                    ((cellWDp / scale) * density).toInt().coerceAtLeast(1)
                                val virtualHPx =
                                    ((cellHDp / scale) * density).toInt().coerceAtLeast(1)

                                val host = FrameLayout(ctx)
                                val rv = RemoteViews(pkg, info.previewLayout)
                                val v = rv.apply(ctx, host)
                                stretchToFill(v)
                                flattenViewBackground(v)
                                host.addView(v, FrameLayout.LayoutParams(virtualWPx, virtualHPx))
                                host.measure(
                                    View.MeasureSpec.makeMeasureSpec(
                                        virtualWPx,
                                        View.MeasureSpec.EXACTLY
                                    ),
                                    View.MeasureSpec.makeMeasureSpec(
                                        virtualHPx,
                                        View.MeasureSpec.EXACTLY
                                    ),
                                )
                                host.layout(0, 0, virtualWPx, virtualHPx)

                                val out = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888)
                                val canvas = Canvas(out)
                                canvas.scale(
                                    outW.toFloat() / virtualWPx,
                                    outH.toFloat() / virtualHPx
                                )
                                host.draw(canvas)
                                out
                            }.getOrNull()
                            // 成功写缓存并替换占位图标；失败记下来不再重试
                            if (bmp != null) {
                                previewCache[cacheKey] = bmp
                                container.background = null
                                imageView.layoutParams = FrameLayout.LayoutParams(
                                    ViewGroup.LayoutParams.MATCH_PARENT,
                                    ViewGroup.LayoutParams.MATCH_PARENT,
                                )
                                imageView.scaleType = ImageView.ScaleType.FIT_CENTER
                                imageView.setImageBitmap(bmp)
                            } else {
                                failedPreviewKeys.add(cacheKey)
                            }
                            }.onFailure { YLog.error("$TAG: deferred preview apply failed", it) }
                        }, delayMs)
                        }.onFailure { YLog.error("$TAG: preview prewarm failed", it) }
                    }
                // 没有 previewLayout 但有 previewImage：后台加载并缩放成位图
                } else if (info.previewImage != 0) {
                    previewExecutor.execute {
                        runCatching {
                        val bmp = runCatching {
                            val d = info.loadPreviewImage(ctx, 0) ?: return@runCatching null
                            val iw = d.intrinsicWidth
                            val ih = d.intrinsicHeight
                            val maxW = 320f
                            val maxH = 200f
                            val (tw, th) = if (iw > 0 && ih > 0) {
                                val scale = minOf(maxW / iw, maxH / ih, 1f)
                                (iw * scale).toInt().coerceAtLeast(1) to (ih * scale).toInt()
                                    .coerceAtLeast(1)
                            } else {
                                (if (cardWidthPx > 0) cardWidthPx else 180).coerceAtMost(320) to
                                        (if (cardHeightPx > 0) cardHeightPx else 180).coerceAtMost(
                                            200
                                        )
                            }
                            val out = createBitmap(tw, th)
                            val c = Canvas(out)
                            d.setBounds(0, 0, tw, th)
                            d.draw(c)
                            out
                        }.getOrNull()
                        if (bmp != null) {
                            previewCache[cacheKey] = bmp
                            mainHandler.post {
                                runCatching {
                                    imageView.layoutParams = FrameLayout.LayoutParams(
                                        ViewGroup.LayoutParams.MATCH_PARENT,
                                        ViewGroup.LayoutParams.MATCH_PARENT,
                                    )
                                    imageView.scaleType = ImageView.ScaleType.FIT_CENTER
                                    imageView.setImageBitmap(bmp)
                                }.onFailure { YLog.error("$TAG: apply preview image failed", it) }
                            }
                        } else {
                            failedPreviewKeys.add(cacheKey)
                        }
                        }.onFailure { YLog.error("$TAG: preview image task failed", it) }
                    }
                }
            }
        }

        // 已经上屏就立刻开始，否则等 attach 后再开始
        if (container.isAttachedToWindow) {
            startPreviewLoad()
        } else {
            container.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
                /** 容器挂到窗口后开始加载预览，并移除当前监听避免重复触发。 */
                override fun onViewAttachedToWindow(v: View) {
                    // 宿主视图生命周期回调：异常只记日志，不能抛回宿主
                    runCatching {
                        v.removeOnAttachStateChangeListener(this)
                        startPreviewLoad()
                    }.onFailure { YLog.error("$TAG: start preview load failed", it) }
                }

                /** 容器从窗口移除时无需处理，预览任务自身会检查附着状态。 */
                override fun onViewDetachedFromWindow(v: View) {}
            })
        }
        return container
    }

    /**
     * 取（必要时创建）本模块的 AppWidgetHost。
     *
     * 建好后做三件事：挂点击代理（原生默认会把点击吃掉）、startListening、
     * 用落盘的槽位表与系统现存 id 对账，清掉已经失效的条目。
     */
    private fun ensureHost(appCtx: Context): AppWidgetHost {
        appWidgetHost?.let { return it }
        synchronized(this) {
            appWidgetHost?.let { return it }
            // 自定义 onCreateView：新造的 host view 都纳入托管，后面才认得出它
            val host = object : AppWidgetHost(appCtx, HOST_ID) {
                /** 宿主创建 widget 视图时把新 view 纳入托管，后续才能识别并抹平圆角。 */
                override fun onCreateView(
                    context: Context,
                    appWidgetId: Int,
                    appWidget: AppWidgetProviderInfo?,
                ): AppWidgetHostView {
                    val hostView = super.onCreateView(context, appWidgetId, appWidget)
                    managedHostViews.add(hostView)
                    return hostView
                }
            }
            // 给 host 挂全局点击代理（原生默认会把 widget 点击吃掉）
            runCatching {
                val proxy = createInteractionHandlerProxy() ?: return@runCatching
                val field = AppWidgetHost::class.resolve()
                    .firstFieldOrNull { name = "mInteractionHandler" }
                if (field == null) {
                    YLog.error("$TAG: AppWidgetHost.mInteractionHandler not found")
                    return@runCatching
                }
                field.of(host).set(proxy)
            }.onFailure { YLog.error("$TAG: attach host interaction handler failed", it) }
            // 与系统现存 widget id 对账：落盘表里已失效的槽位删掉
            runCatching {
                val activeIds = host.appWidgetIds.toHashSet()
                val prefs = appCtx.getSharedPreferences(PREFS_WIDGET_IDS, Context.MODE_PRIVATE)
                val staleKeys = ArrayList<String>()
                for ((key, value) in prefs.all) {
                    val id = value as? Int ?: continue
                    if (id in activeIds) slotKeyToWidgetId[key] = id else staleKeys.add(key)
                }
                if (staleKeys.isNotEmpty()) {
                    prefs.edit().apply { staleKeys.forEach { remove(it) } }.apply()
                }
            }
            // 开始接收 widget 更新
            host.startListening()
            appWidgetHost = host
            return host
        }
    }

    /** 合成卡片的类型 id：由 url 推出来，保证同一张卡在不同进程里一致。 */
    private fun syntheticTypeId(url: String): Int = 700_000_000 + (url.hashCode() and 0x05FFFFFF)

    /** dp 换算成像素。 */
    private fun dp(ctx: Context, v: Int): Int =
        TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_DIP,
            v.toFloat(),
            ctx.resources.displayMetrics
        ).toInt()
}