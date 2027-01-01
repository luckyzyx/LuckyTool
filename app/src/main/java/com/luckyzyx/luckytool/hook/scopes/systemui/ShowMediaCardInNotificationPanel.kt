package com.luckyzyx.luckytool.hook.scopes.systemui

import android.content.Context
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.Bundle
import android.os.SystemClock
import android.view.View
import androidx.core.view.isGone
import com.highcapable.kavaref.KavaRef.Companion.asResolver
import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.kavaref.condition.type.Modifiers
import com.highcapable.kavaref.extension.classOf
import com.highcapable.kavaref.extension.isSubclassOf
import com.highcapable.kavaref.resolver.FieldResolver
import com.highcapable.kavaref.resolver.MethodResolver
import com.highcapable.yukihookapi.extension.kavaref.intercept
import com.highcapable.yukihookapi.extension.kavaref.toClass
import com.highcapable.yukihookapi.extension.kavaref.toClassOrNull
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.highcapable.yukihookapi.hook.log.YLog
import com.luckyzyx.luckytool.hook.scopes.systemui.ShowMediaCardInNotificationPanel.DISMISS_STATE_MS
import com.luckyzyx.luckytool.hook.scopes.systemui.ShowMediaCardInNotificationPanel.hookPlugin
import com.luckyzyx.luckytool.utils.DexkitUtils.checkDataList
import com.luckyzyx.luckytool.utils.ModulePrefs
import org.luckypray.dexkit.DexKitBridge
import org.luckypray.dexkit.result.FieldData
import org.luckypray.dexkit.result.MethodData
import java.util.Collections
import java.util.WeakHashMap

/**
 * 通知面板显示音乐卡片
 *
 * ColorOS 的流体云音乐卡片（锁屏上显示的那张）一直作为 OplusCustomRow 放在通知列表里，只是在非锁屏状态下被隐藏：
 * - KeyguardMediaController.refreshMediaPosition 和 setCustomContainerControllerList 调用 setMediaControllerVisibility(false)；
 * - 点击卡片打开应用后，OplusCustomRow.setExpandAnimationRunning(false) 在非锁屏状态下把音乐卡片设为 GONE。
 * 这里让它始终保持显示，通知面板（下拉）里就会出现同一张音乐卡片。
 * 卡片内容由流体云插件（SystemUIPlugin.apk）更新，插件里的相关逻辑只为锁屏准备，见 [hookPlugin]。
 * 播放中不能划掉卡片，暂停后可以（与 AOSP 的「隐藏」按钮、三星、小米一致）；可选设置让暂停时也不能划掉。
 */
object ShowMediaCardInNotificationPanel : YukiBaseHooker() {

    /** 日志统一前缀 */
    private const val TAG = "ShowMediaCardInNotificationPanel"
    /** 宿主通知卡片相关类的包名 */
    private const val CUSTOM_CARD = "com.oplus.systemui.statusbar.notification.customcard"
    /** 音乐卡片控制器管理器类名（控制可见性与插件加载的入口） */
    private const val CONTROLLER_MANAGER = "$CUSTOM_CARD.OplusCustomRowControllerManager"
    /** 音乐卡片行视图类名（拖动、划掉与插件接口的入口） */
    private const val CUSTOM_ROW = "$CUSTOM_CARD.OplusCustomRow"
    /** 插件提供的自定义行接口类名，卡片通过它取 serviceId */
    private const val CUSTOM_ROW_ENTRY = "com.android.systemui.plugins.custom.CustomRowEntry"
    /** 面板展开时宿主给卡片加上的阻止原因字符串 */
    private const val QS_EXPANDED = "qs_expanded"
    /** 插件多播放器区域使用的 ViewPager2 类名 */
    private const val VIEW_PAGER2 = "androidx.viewpager2.widget.ViewPager2"
    /** 插件列表适配器的基类名，用来定位 getItemId */
    private const val RECYCLER_ADAPTER = "androidx.recyclerview.widget.RecyclerView\$Adapter"

    /** 划动时每次触摸移动都会问一次，播放状态和「暂停时也不让划」一起缓存这么久 */
    private const val DISMISS_STATE_MS = 500L

    /** 插件可能被反复加载，同一个 ClassLoader 只处理一次；弱引用集合，避免一直持有已被替换的插件 ClassLoader */
    private val hookedLoaders =
        Collections.newSetFromMap(WeakHashMap<ClassLoader, Boolean>())

    /** 上次刷新播放状态与设置缓存的时间（uptimeMillis），配合 [DISMISS_STATE_MS] 形成缓存窗口 */
    private var dismissStateCheckedAt = 0L
    /** 缓存的「有播放器正在播放」结果，随 [dismissStateCheckedAt] 一起刷新 */
    private var playingCached = false
    /** 缓存的设置项「暂停时也不能划掉」，随 [dismissStateCheckedAt] 一起刷新 */
    private var blockWhenPausedCached = false

    /** 每次播放器列表刷新都要读 pager 状态，反射入口按类缓存 */
    private val pagerAccess = HashMap<Class<*>, PagerAccess?>()

    /** 上一次跳转的目标（页, 播放器），用来区分「目标变了」和「重复刷新」 */
    private val lastPagerTarget = WeakHashMap<Any, Pair<Int, Long>>()

    /** 安装音乐卡片相关的全部 hook：可见性守卫、划掉拦截、插件 ClassLoader 与系统插件双路径拦截、面板展开阻止原因与多播放器翻页修正。 */
    override fun onHook() {
        hookMediaCardVisibility()
        hookSwipeToDismiss()
        hookPluginLoading()
    }

    /**
     * 非锁屏时宿主把音乐卡片隐藏起来：setMediaControllerVisibility(false) 直接不要，
     * setExpandAnimationRunning(false) 之后再把被设为 GONE 的音乐卡片改回 VISIBLE。
     */
    private fun hookMediaCardVisibility() {
        //Source OplusCustomRowControllerManager -> setMediaControllerVisibility(visible)
        CONTROLLER_MANAGER.toClass().resolve().apply {
            firstMethod {
                name = "setMediaControllerVisibility"
                parameters(Boolean::class)
            }.intercept {
                proceed(arrayOf<Any?>(true))
            }
        }

        //Source OplusCustomRow -> setExpandAnimationRunning(running)
        //启动动画结束时，只有「音乐卡片 + 非锁屏」被设为 GONE，其它卡片都是 VISIBLE
        CUSTOM_ROW.toClass().resolve().apply {
            firstMethod {
                name = "setExpandAnimationRunning"
                parameters(Boolean::class)
            }.intercept {
                val result = proceed()
                val row = instanceOrNull<View>()
                if (firstArg<Boolean>() != true && row != null && row.isGone) {
                    row.visibility = View.VISIBLE
                }
                result
            }
        }
    }

    /**
     * 播放中的音乐卡片不能被拖动或划掉，暂停后可以（开启「暂停时也不能划掉」后始终不能）。卡片能否划掉由插件的
     * CustomRowEntry.isShowDeleteMenu 决定，SystemUI 在几处分别检查拖动和删除，这里在每一处对「音乐卡片 + 正在播放」返回 false。
     */
    private fun hookSwipeToDismiss() {
        val rowClass = CUSTOM_ROW.toClassOrNull() ?: return
        //卡片和它带的插件接口都在宿主里，参数类型按宿主的 ClassLoader 找
        val loader = rowClass.classLoader
        val row = rowClass.resolve()
        //下面几个成员在触摸路径上每次移动都会被调用，只解析一次，之后按实例 copy() 出 resolver 调用
        //卡片带的 CustomRowEntry 按返回类型定位，宿主改了方法名也还能找到
        val getEntry = row.firstMethodOrNull {
            emptyParameters()
            returnType { it.name == CUSTOM_ROW_ENTRY }
        } ?: return
        //OplusCustomRow.Companion.isOplusMediaCustomRow(serviceId)：单例接收者固定，asResolver 已绑好实例
        val companion = row.firstFieldOrNull { name = "Companion" }?.get<Any>() ?: return
        val isMediaServiceId = companion.asResolver().firstMethodOrNull {
            name = "isOplusMediaCustomRow"
            parameters(String::class)
        } ?: return
        val getServiceId = CUSTOM_ROW_ENTRY.toClassOrNull(loader)?.resolve()
            ?.firstMethodOrNull { name = "getServiceId" } ?: return

        // 判断 view 是否是正在播放的音乐卡片（或已开启「暂停也不能划掉」），是则阻止划掉
        fun blocksDismiss(view: Any?): Boolean {
            if (view !is View || !rowClass.isInstance(view)) return false
            val mediaRow = runCatching {
                val entry = getEntry.copy().of(view).invoke()
                val serviceId = getServiceId.copy().of(entry).invoke() as String
                isMediaServiceId.invoke(serviceId) == true
            }.getOrDefault(false)
            return mediaRow && isDismissBlocked(view.context)
        }

        //Source NotificationStackScrollLayoutControllerExtImpl
        "com.oplus.systemui.statusbar.notification.stack.NotificationStackScrollLayoutControllerExtImpl"
            .toClass().resolve().apply {
                firstMethodOrNull {
                    name = "canChildBeDismissedInDirectionOverride"
                    parameters(View::class, Boolean::class)
                }?.intercept {
                    val result = proceed()
                    if (result == true && blocksDismiss(firstArg())) false else result
                }
                firstMethodOrNull {
                    name = "canOplusCustomRowBeDismiss"
                    parameters(View::class)
                }?.intercept {
                    val result = proceed()
                    if (result == true && blocksDismiss(firstArg())) false else result
                }
            }

        //Source OplusCustomRow -> requestDisallowInterceptTouchEvent(disallow)
        //音乐卡片把子 View 的请求直接写进 SwipeHelper.requestDisallowInterceptTouchEvent：多播放器卡片划到第一页/最后一页时
        //传入 false，SwipeHelper 就跳过 canChildBeDragged 直接拖动整行（ColorOS 本意是划出边界即删除卡片）。
        //播放中保持 true，左右划动只交给卡片自己的翻页；只改 SwipeHelper 的标志，不影响通知列表的上下滚动。
        //字段名会随版本变，先按类型找管理器，名字只作兜底
        val customManager = row.firstFieldOrNull { type { it.name == CONTROLLER_MANAGER } }
            ?: row.firstFieldOrNull { name = "customManager" }
        val swipeHelperClass = "com.android.systemui.SwipeHelper".toClassOrNull()
        val swipeDisallow = swipeHelperClass?.resolve()
            ?.firstFieldOrNull { name = "requestDisallowInterceptTouchEvent" }
        //管理器上有多个无参 getter，按「返回 SwipeHelper 子类」挑，不依赖宿主里拼错的方法名
        val getSwipeHelper =
            CONTROLLER_MANAGER.toClassOrNull(loader)?.resolve()?.firstMethodOrNull {
                emptyParameters()
                returnType { swipeHelperClass != null && it isSubclassOf swipeHelperClass }
            }
        if (customManager != null && getSwipeHelper != null && swipeDisallow != null) {
            row.firstMethodOrNull {
                name = "requestDisallowInterceptTouchEvent"
                parameters(Boolean::class)
            }?.intercept {
                val result = proceed()
                if (firstArg() != false || !blocksDismiss(instance)) return@intercept result
                runCatching {
                    val manager = customManager.copy().of(instance).get() ?: return@runCatching
                    val swipeHelper =
                        getSwipeHelper.copy().of(manager).invoke() ?: return@runCatching
                    swipeDisallow.copy().of(swipeHelper).set(true)
                }
                result
            }
        }

        //Source OplusSwipeHelperExImpl -> canChildBeDragged(callback, child)
        //播放中完全不拖动音乐卡片：否则在多个播放器的第一页/最后一页划动会拖动整行再弹回，
        //弹回动画进行中再次触摸也会被当成拖动，左右切换播放器像是卡住
        "com.oplus.systemui.notification.row.swipe.OplusSwipeHelperExImpl".toClassOrNull()
            ?.resolve()
            ?.firstMethodOrNull {
                name = "canChildBeDragged"
                parameterCount = 2
            }?.intercept {
                val result = proceed()
                if (result == true && blocksDismiss(arg(1))) false else result
            }

        //Source OplusCustomRow -> getCanViewBeDismissed（OplusCustomMenuRow.canBeDismissed 读取）
        row.firstMethodOrNull {
            name = "getCanViewBeDismissed"
            emptyParameters()
        }?.intercept {
            val result = proceed()
            if (result == true && blocksDismiss(instance)) false else result
        }
    }

    /**
     * 卡片正在播放，或者设置要求暂停时也不能划掉。全程在触摸路径上，所以和设置项一起缓存，
     * 开关改了最多 [DISMISS_STATE_MS] 后生效，不用重启 SystemUI。
     */
    private fun isDismissBlocked(context: Context): Boolean {
        val now = SystemClock.uptimeMillis()
        if (now - dismissStateCheckedAt >= DISMISS_STATE_MS) {
            playingCached = runCatching {
                context.getSystemService(classOf<MediaSessionManager>())
                    ?.getActiveSessions(null)
                    ?.any { it.playbackState?.state == PlaybackState.STATE_PLAYING } == true
            }.getOrDefault(false)
            blockWhenPausedCached =
                preferences(ModulePrefs).getBoolean(
                    "block_dismissing_media_card_when_paused",
                    false
                )
            dismissStateCheckedAt = now
        }
        return blockWhenPausedCached || playingCached
    }

    //Source OplusCustomRowControllerManager -> initPlugin(SeedlingPlugin)
    //Source MediaSeedlingControlExImpl -> onPluginAdded(SeedlingPlugin, Context)
    //流体云插件（SystemUIPlugin.apk）用自己的 ClassLoader 加载，从宿主拿到插件实例后再 hook 插件里的类
    private fun hookPluginLoading() {
        CONTROLLER_MANAGER.toClassOrNull()?.resolve()
            ?.firstMethodOrNull { name = "initPlugin" }?.intercept {
                val result = proceed()
                firstArg<Any>()?.javaClass?.classLoader?.let { hookPluginOnce(it) }
                result
            }
        "com.oplus.media.MediaSeedlingControlExImpl".toClassOrNull()?.resolve()
            ?.firstMethodOrNull { name = "onPluginAdded" }?.intercept {
                val result = proceed()
                firstArg<Any>()?.javaClass?.classLoader?.let { hookPluginOnce(it) }
                result
            }
    }

    //插件的 ClassLoader 要等拿到插件实例才存在，桥只能按它现建一次；同一个 ClassLoader 只处理一次
    private fun hookPluginOnce(loader: ClassLoader) {
        if (!synchronized(hookedLoaders) { hookedLoaders.add(loader) }) return
        runCatching {
            System.loadLibrary("dexkit")
            //插件由它自己的 ClassLoader 加载，只能走桥的 ClassLoader 入口（DexkitUtils.create 只接 apk 路径）
            DexKitBridge.create(loader, true)
                .use { dexKitBridge -> hookPlugin(dexKitBridge, loader) }
        }.onFailure {
            YLog.error("$TAG plugin lookup failed", it)
            //桥都建不起来（例如 dexkit 没加载上）就放开标记，下次插件加载时重新查
            synchronized(hookedLoaders) { hookedLoaders.remove(loader) }
        }
    }

    /**
     * 流体云插件里的类名、字段名都被混淆，每个 ROM 版本都可能变，所以用 DexKit 按字符串和调用关系查找。
     * 插件只为锁屏更新音乐卡片，解锁后在面板里会出现四个问题，各由一个 hook 解决：
     * 1. 面板展开时 LiveAlertInteractorImpl 给卡片视图加上阻止原因 "qs_expanded"（blockViewUpdate），
     *    同时去掉文字跑马灯（canStartAnimation）的锁屏限制；
     * 2. NotificationController 解锁后不再给通知卡片推送数据（onKeyguardShowChanged）；
     * 3. 卡片只在 keyguardShowing 时更新歌名、歌手和歌词；
     * 4. 多个播放器时，列表每次刷新都把 pager 跳回正在播放的那页。
     * 四项各自查找、各自 hook：某一项在新版本里定位不到时只丢它自己的修复，其余照常生效。
     */
    private fun hookPlugin(dexKitBridge: DexKitBridge, loader: ClassLoader) {
        runCatching { hookQsExpandedBlock(dexKitBridge, loader) }
            .onFailure { YLog.error("$TAG qs_expanded hook failed", it) }
        runCatching { hookKeyguardShowChanged(dexKitBridge, loader) }
            .onFailure { YLog.error("$TAG keyguard hook failed", it) }
        runCatching { hookNotificationCardKeyguard(dexKitBridge, loader) }
            .onFailure { YLog.error("$TAG notification card hook failed", it) }
        runCatching { hookPagerJump(dexKitBridge, loader) }
            .onFailure { YLog.error("$TAG pager hook failed", it) }
    }

    //插件的类由 DexKit 定位，拿到的是 java.lang.reflect 的 Method / Constructor，KavaRef 给不了可 intercept 的 resolver，
    //所以插件部分只能用经典 hook：after 里改 result、before 里改 args，与链式拦截的效果一致。

    //1. Source LiveAlertInteractorImpl 里处理面板展开的 Runnable
    //面板展开时插件给卡片加上 qs_expanded 这个阻止原因，它有两个后果：冻结视图更新、停掉跑马灯。
    //面板里的卡片是可见的，内容要跟着播放状态变，所以只让这两个后果失效，其它原因（例如动画中的 fluid_scene）照旧
    private fun hookQsExpandedBlock(dexKitBridge: DexKitBridge, loader: ClassLoader) {
        //只有一个 Runnable 用到 "qs_expanded"，先按这个字符串定位它所在的类；它调用的 (String, boolean) -> void
        //就是插件的阻止原因方法，方法名和所在类都会随混淆变化，所以从调用里取而不按名字找
        val qsRunData = dexKitBridge.findClass {
            matcher {
                usingStrings(QS_EXPANDED)
            }
        }.apply {
            checkDataList("$TAG qsExpandedRun class")
        }.findMethod {
            matcher {
                name("run")
                paramCount(0)
            }
        }.checkDataList("$TAG qsExpandedRun").singleOrNull() ?: return
        val blockReasonData = qsRunData.invokes
            .filter { it.descriptor == "(Ljava/lang/String;Z)V" }
            .distinctBy { it.descriptor }
            .singleOrNull() ?: return
        //阻止原因存在基类的 LinkedHashSet 里：加完原因就用它重算 blockViewUpdate
        val reasonSetData = blockReasonData.usingFields
            .map { it.field }
            .filter { it.typeName == classOf<LinkedHashSet<*>>().name }
            .distinctBy { it.descriptor }
            .singleOrNull() ?: return

        //面板展开是唯一的原因时才不冻结更新，动画之类的其它原因仍然让插件停更
        hookCardStateSetter(dexKitBridge, loader, "blockViewUpdate", reasonSetData) { reasons, block ->
            if (block && reasons == setOf(QS_EXPANDED)) false else null
        }
        //面板展开期间插件会停掉跑马灯，面板里的卡片可见，照常滚动
        hookCardStateSetter(
            dexKitBridge,
            loader,
            "canStartAnimation",
            reasonSetData
        ) { reasons, canStart ->
            if (!canStart && QS_EXPANDED in reasons) true else null
        }
    }

    //卡片的 blockViewUpdate / canStartAnimation 都是先写进卡片自己的 Bundle 再通知视图，
    //按这两个键找到实现，按当前阻止原因集合把插件要写的值改掉
    private fun hookCardStateSetter(
        dexKitBridge: DexKitBridge,
        loader: ClassLoader,
        bundleKey: String,
        reasonSetData: FieldData,
        adjust: (reasons: Set<*>, value: Boolean) -> Boolean?,
    ) {
        val reasonSet = reasonSetData.className.toClassOrNull(loader)?.resolve()
            ?.firstFieldOrNull { name = reasonSetData.name } ?: return
        dexKitBridge.findClass {
            matcher {
                usingStrings(bundleKey)
            }
        }.apply {
            // 同一字符串可能命中多个类，后面逐个取 setter，按多结果预期记录日志
            checkDataList("$TAG $bundleKey class", onlyOne = false)
        }.findMethod {
            matcher {
                paramTypes(classOf<Boolean>())
                returnType(Void.TYPE)
            }
        }.checkDataList("$TAG $bundleKey", onlyOne = false)
            .distinctBy { it.className to it.descriptor }
            .forEach { setter ->
                setter.getMethodInstance(loader).hook {
                    before {
                        val value = firstArg().getOrNull<Boolean>() ?: return@before
                        //不是卡片包装对象就没有这个原因集合（例如别处往 Bundle 里写同一个键）
                        val reasons = runCatching {
                            reasonSet.copy().of(instance).get()
                        }.getOrNull() as? Set<*> ?: return@before
                        adjust(reasons, value)?.let { firstArg().set(it) }
                    }
                }
            }
    }

    //2. Source NotificationController 的 onKeyguardShowChanged(isShow)（分支字段 != 0）
    //插件只在锁屏时给通知入口的卡片推送数据，让它一直按锁屏处理，面板里的卡片就会和锁屏上一样更新
    private fun hookKeyguardShowChanged(dexKitBridge: DexKitBridge, loader: ClassLoader) {
        //日志字符串整句变了就退到只取方法名，两次都是先定位类再找 (boolean) -> void 的方法
        val controllerClass = dexKitBridge.findClass {
            matcher {
                usingStrings("onKeyguardShowChanged: isShow")
            }
        }.apply {
            checkDataList("$TAG keyguardShowChanged class")
        }.singleOrNull() ?: dexKitBridge.findClass {
            matcher {
                usingStrings("onKeyguardShowChanged")
            }
        }.apply {
            checkDataList("$TAG keyguardShowChanged class fallback")
        }.singleOrNull() ?: return
        val keyguardData = controllerClass.findMethod {
            matcher {
                paramTypes(classOf<Boolean>())
                usingStrings("onKeyguardShowChanged")
            }
        }.checkDataList("$TAG keyguardShowChanged").singleOrNull() ?: return
        val keyguardBranchField = controllerClass.fields
            .singleOrNull {
                it.typeName in setOf("int", "byte") && !Modifiers.STATIC.matches(it.modifiers)
            }
            ?: return
        val keyguardBranch = keyguardBranchField.className.toClassOrNull(loader)?.resolve()
            ?.firstFieldOrNull { name = keyguardBranchField.name } ?: return
        keyguardData.getMethodInstance(loader).hook {
            before {
                if ((keyguardBranch.copy().of(instance).get() as? Number)?.toInt() == 0) return@before
                firstArg().set(true)
            }
        }
    }

    //3. Source UIConfig 的解析方法：插件把宿主给的 Bundle 读成 UIConfig，其中 keyguardShowing 决定
    //歌名、歌手和歌词能不能更新（插件的这套更新只为锁屏准备）。通知卡片由插件自己把 isNotificationCard
    //置为 true，这里同样按锁屏处理。两个键是宿主与插件之间的数据约定，不随混淆变化，
    //也比 hook 编译器生成的 lambda 稳定。
    private fun hookNotificationCardKeyguard(dexKitBridge: DexKitBridge, loader: ClassLoader) {
        //参数只有 Bundle、同时读这几个键的方法就是解析入口
        val parseConfig = dexKitBridge.findClass {
            matcher {
                usingStrings("isNotificationCard")
            }
        }.apply {
            //同一字符串会被多个类引用，后续 findMethod 会收窄到唯一解析方法，这里按多结果预期记录
            checkDataList("$TAG configParser class", onlyOne = false)
        }.findMethod {
            matcher {
                paramTypes(classOf<Bundle>())
                usingStrings(
                    "isNotificationCard",
                    "keyguardShowing",
                    "cardStyle",
                    "supportMultiCard"
                )
            }
        }.checkDataList("$TAG configParser").singleOrNull() ?: return
        parseConfig.getMethodInstance(loader).hook {
            before {
                val data = firstArg().getOrNull<Bundle>() ?: return@before
                if (data.getBoolean("isNotificationCard", false)) {
                    data.putBoolean("keyguardShowing", true)
                }
            }
        }
    }

    //4. Source MediaPlayerMultiCardSection：每次播放器列表刷新（约每秒一次）都把 pager 跳到 mediaIndex，
    //面板里手动翻页不会更新 mediaIndex，翻到另一个播放器后马上被跳回。
    //只在目标页或目标页上的播放器变化时跳转（如按下另一个播放器的播放键），重复的同一目标不覆盖手动翻页。
    private fun hookPagerJump(dexKitBridge: DexKitBridge, loader: ClassLoader) {
        //参数个数随混淆和版本变化：17.0.1 是静态的 (section, index)，17.0.2 起是实例方法 (index)
        val pagerJumpData = findPagerJump(dexKitBridge) ?: return
        val sectionInArgs = Modifiers.STATIC.matches(pagerJumpData.modifiers)

        pagerJumpData.getMethodInstance(loader).hook {
            before {
                val section = if (sectionInArgs) args[0] ?: return@before else instance
                val target = arg(if (sectionInArgs) 1 else 0).getOrNull<Int>() ?: return@before
                val access =
                    pagerAccess.getOrPut(section.javaClass) {
                        PagerAccess.of(
                            section.javaClass,
                            loader
                        )
                    }
                        ?: return@before
                val (current, itemId) = runCatching {
                    val pager = access.pager.copy().of(section).get()
                    val adapter = access.adapter.copy().of(section).get()
                    val current = access.getCurrentItem.copy().of(pager).invoke() as Int
                    val itemId = access.getItemId.copy().of(adapter).invoke(target) as Long
                    current to itemId
                }.getOrNull() ?: return@before
                val key = target to itemId
                val last = lastPagerTarget.put(section, key)
                if (last == key && current != target) result = null
            }
        }
    }

    //列表区块里有 ViewPager2 字段；其中唯一同时调用 ViewPager2.getCurrentItem、ListAdapter.getItemCount
    //和 ViewPager2 的 (int, boolean) 翻页方法就是它
    private fun findPagerJump(dexKitBridge: DexKitBridge): MethodData? = dexKitBridge.findClass {
        matcher {
            addFieldForType(VIEW_PAGER2)
        }
    }.apply {
        checkDataList("$TAG pagerJump class", onlyOne = false)
    }.findMethod {
        matcher {
            returnType(Void.TYPE)
            addInvoke {
                declaredClass(VIEW_PAGER2)
                name("getCurrentItem")
            }
            addInvoke {
                declaredClass("androidx.recyclerview.widget.ListAdapter")
                name("getItemCount")
            }
            addInvoke {
                declaredClass(VIEW_PAGER2)
                paramTypes(classOf<Int>(), classOf<Boolean>())
            }
        }
    }.checkDataList("$TAG pagerJump").singleOrNull()

    /**
     * 多播放器区块里 pager / 列表适配器的入口，每个类只解析一次。
     *
     * @property pager 区块里的 ViewPager2 字段
     * @property adapter 区块里的 RecyclerView.Adapter 字段
     * @property getCurrentItem ViewPager2.getCurrentItem 方法
     * @property getItemId 适配器 getItemId(int) 方法
     */
    private class PagerAccess(
        val pager: FieldResolver<Any>,
        val adapter: FieldResolver<Any>,
        val getCurrentItem: MethodResolver<Any>,
        val getItemId: MethodResolver<Any>,
    ) {

        companion object {

            /** 解析区块类里的 pager 字段、适配器字段以及它们的读取方法；任一步缺失返回 null。 */
            fun of(sectionClass: Class<Any>, loader: ClassLoader): PagerAccess? = runCatching {
                val section = sectionClass.resolve()
                val pager = section.firstFieldOrNull { type { it.name == VIEW_PAGER2 } }
                val adapter = section.firstFieldOrNull {
                    type { declared ->
                        generateSequence(declared) { it.superclass }.any { it.name == RECYCLER_ADAPTER }
                    }
                }
                if (pager == null || adapter == null) return@runCatching null
                val getCurrentItem = VIEW_PAGER2.toClassOrNull(loader)?.resolve()
                    ?.firstMethodOrNull { name = "getCurrentItem" }
                val getItemId = RECYCLER_ADAPTER.toClassOrNull(loader)?.resolve()
                    ?.firstMethodOrNull {
                        name = "getItemId"
                        parameters(Int::class)
                    }
                if (getCurrentItem == null || getItemId == null) return@runCatching null
                PagerAccess(pager, adapter, getCurrentItem, getItemId)
            }.getOrNull()
        }
    }
}