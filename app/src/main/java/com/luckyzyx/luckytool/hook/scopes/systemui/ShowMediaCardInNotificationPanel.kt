package com.luckyzyx.luckytool.hook.scopes.systemui

import android.content.Context
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.view.View
import com.highcapable.kavaref.KavaRef.Companion.asResolver
import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.kavaref.extension.classOf
import com.highcapable.kavaref.extension.makeAccessible
import com.highcapable.yukihookapi.extension.kavaref.hook
import com.highcapable.yukihookapi.extension.kavaref.toClassOrNull
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.highcapable.yukihookapi.hook.log.YLog
import com.luckyzyx.luckytool.utils.DexkitUtils.checkDataList
import com.luckyzyx.luckytool.utils.ModulePrefs
import org.luckypray.dexkit.DexKitBridge
import org.luckypray.dexkit.result.FieldUsingType
import java.lang.reflect.Field
import java.lang.reflect.Method

/**
 * 通知面板显示音乐卡片
 *
 * ColorOS 的流体云音乐卡片（锁屏上显示的那张）其实一直作为 OplusCustomRow 放在通知列表里，
 * 只是在非锁屏状态下被隐藏：
 * - KeyguardMediaController.refreshMediaPosition 和 setCustomContainerControllerList
 *   调用 setMediaControllerVisibility(false)；
 * - 点击卡片打开应用后，OplusCustomRow.setExpandAnimationRunning(false) 在非锁屏状态下把音乐卡片设为 GONE。
 * 这里让它始终保持显示，通知面板（下拉）里就会出现同一张音乐卡片。
 * 卡片内容由流体云插件（SystemUIPlugin.apk）更新，插件里的相关逻辑只为锁屏准备，见 [hookPlugin]。
 * 播放中不能划掉卡片，暂停后可以（与 AOSP 的「隐藏」按钮、三星、小米一致）；可选设置让暂停时也不能划掉。
 *
 * The Fluid Cloud media card shown on the lock screen is always a row in the notification list
 * (OplusCustomRow). Outside the lock screen SystemUI hides it with setMediaControllerVisibility(false),
 * and after a tap opens the app, setExpandAnimationRunning(false) sets the media row to GONE.
 * Keeping it visible shows the same card in the pulled-down notification panel. The card's content
 * comes from the Fluid Cloud plugin (SystemUIPlugin.apk), whose update logic assumes the lock screen,
 * see [hookPlugin]. While music plays the card can't be swiped away; once paused it can, unless the
 * optional setting blocks that too.
 */
object ShowMediaCardInNotificationPanel : YukiBaseHooker() {

    private const val CUSTOM_CARD = "com.oplus.systemui.statusbar.notification.customcard"
    private const val QS_EXPANDED = "qs_expanded"
    private const val KEY_BLOCK_DISMISS_WHEN_PAUSED = "block_dismissing_media_card_when_paused"

    override fun onHook() {
        //Source OplusCustomRowControllerManager
        "$CUSTOM_CARD.OplusCustomRowControllerManager".toClassOrNull()?.resolve()
            ?.firstMethodOrNull {
                name = "setMediaControllerVisibility"
                parameters(Boolean::class)
            }?.hook {
                before { firstArg().set(true) }
            }

        //Source OplusCustomRow
        //启动动画结束时，只有「音乐卡片 + 非锁屏」会被设为 GONE，其它卡片都设为 VISIBLE
        //When the launch animation ends, only the media row outside the lock screen is set to GONE
        "$CUSTOM_CARD.OplusCustomRow".toClassOrNull()?.resolve()
            ?.firstMethodOrNull {
                name = "setExpandAnimationRunning"
                parameters(Boolean::class)
            }?.hook {
                after {
                    if (firstArg().get<Boolean>() == true) return@after
                    val row = instance<View>()
                    if (row.visibility == View.GONE) row.visibility = View.VISIBLE
                }
            }

        hookSwipeToDismiss()

        //Source OplusCustomRowControllerManager -> initPlugin(SeedlingPlugin)
        //流体云插件（SystemUIPlugin.apk）用自己的 ClassLoader 加载，从宿主拿到插件实例后再 hook 插件里的类
        //The Fluid Cloud plugin (SystemUIPlugin.apk) has its own class loader: hook its classes once the host gets the plugin
        "$CUSTOM_CARD.OplusCustomRowControllerManager".toClassOrNull()?.resolve()
            ?.firstMethodOrNull { name = "initPlugin" }?.hook {
                after { firstArg().get<Any>()?.javaClass?.classLoader?.let { hookPlugin(it) } }
            }
        //Source MediaSeedlingControlExImpl -> onPluginAdded(SeedlingPlugin, Context)
        "com.oplus.media.MediaSeedlingControlExImpl".toClassOrNull()?.resolve()
            ?.firstMethodOrNull { name = "onPluginAdded" }?.hook {
                after { firstArg().get<Any>()?.javaClass?.classLoader?.let { hookPlugin(it) } }
            }
    }

    /**
     * 播放中的音乐卡片不能被拖动或划掉，暂停后可以（开启「暂停时也不能划掉」后始终不能）。卡片能否划掉由插件的 CustomRowEntry.isShowDeleteMenu 决定，
     * SystemUI 在几处分别检查拖动和删除，这里在每一处对「音乐卡片 + 正在播放」返回 false。
     * A playing media card can't be dragged or swiped away; once paused it can (never, with the "when paused too" setting). Whether a card can be swiped comes
     * from the plugin's CustomRowEntry.isShowDeleteMenu, and SystemUI checks dragging and dismissing in several
     * places; each returns false for the media row while media is playing.
     */
    private fun hookSwipeToDismiss() {
        val rowClass = "$CUSTOM_CARD.OplusCustomRow".toClassOrNull() ?: return
        val getEntry = runCatching { rowClass.getMethod("getEntry") }.getOrNull() ?: return
        //OplusCustomRow.Companion.isOplusMediaCustomRow(serviceId)
        val companion = runCatching { rowClass.getField("Companion").get(null) }.getOrNull() ?: return
        val isMediaServiceId = runCatching {
            companion.javaClass.getMethod("isOplusMediaCustomRow", String::class.java)
        }.getOrNull() ?: return
        val getServiceId = runCatching { getEntry.returnType.getMethod("getServiceId") }.getOrNull() ?: return
        //暂停时也不能划掉 / block swiping away while paused too
        val blockWhenPaused = preferences(ModulePrefs).getBoolean(KEY_BLOCK_DISMISS_WHEN_PAUSED, false)
        fun blocksDismiss(view: Any?): Boolean = runCatching {
            if (view !is View || !rowClass.isInstance(view)) return false
            val entry = getEntry.invoke(view) ?: return false
            val serviceId = getServiceId.invoke(entry) as? String ?: return false
            if (isMediaServiceId.invoke(companion, serviceId) != true) return false
            blockWhenPaused || isMediaPlaying(view.context)
        }.getOrDefault(false)
        //Source NotificationStackScrollLayoutControllerExtImpl
        "com.oplus.systemui.statusbar.notification.stack.NotificationStackScrollLayoutControllerExtImpl"
            .toClassOrNull()?.resolve()?.apply {
                firstMethodOrNull {
                    name = "canChildBeDismissedInDirectionOverride"
                    parameters(View::class, Boolean::class)
                }?.hook {
                    after { if (result == true && blocksDismiss(args[0])) result = false }
                }
                firstMethodOrNull {
                    name = "canOplusCustomRowBeDismiss"
                    parameters(View::class)
                }?.hook {
                    after { if (result == true && blocksDismiss(args[0])) result = false }
                }
            }
        //Source OplusCustomRow -> requestDisallowInterceptTouchEvent(disallow)
        //音乐卡片把子 View 的请求直接写进 SwipeHelper.requestDisallowInterceptTouchEvent：多播放器卡片划到第一页/最后一页时
        //传入 false，SwipeHelper 就跳过 canChildBeDragged 直接拖动整行（ColorOS 本意是划出边界即删除卡片）。
        //播放中保持 true，左右划动只交给卡片自己的翻页；只改 SwipeHelper 的标志，不影响通知列表的上下滚动。
        //The media row copies its children's request straight into SwipeHelper.requestDisallowInterceptTouchEvent. At
        //the first/last page of a multi-player card the card passes false and SwipeHelper drags the whole row without
        //asking canChildBeDragged (ColorOS's swipe-past-the-edge to dismiss). While playing keep it true so sideways
        //swipes only page; only SwipeHelper's flag changes, so vertical scrolling of the list is untouched.
        //触摸路径上调用频繁，反射对象只查找一次 / called often on the touch path, so look up the reflection once
        val customManagerField = runCatching {
            rowClass.getDeclaredField("customManager").apply { isAccessible = true }
        }.getOrNull()
        val getSwipeHelper = customManagerField?.type?.let { type ->
            runCatching { type.getMethod("getSwipeHepler") }.getOrNull()
        }
        val swipeDisallowField = runCatching {
            "com.android.systemui.SwipeHelper".toClassOrNull()
                ?.getDeclaredField("requestDisallowInterceptTouchEvent")?.apply { isAccessible = true }
        }.getOrNull()
        if (customManagerField != null && getSwipeHelper != null && swipeDisallowField != null) {
            rowClass.resolve().firstMethodOrNull {
                name = "requestDisallowInterceptTouchEvent"; parameters(Boolean::class)
            }?.hook {
                after {
                    if (args[0] != false || !blocksDismiss(instance)) return@after
                    runCatching {
                        val manager = customManagerField.get(instance) ?: return@runCatching
                        val swipeHelper = getSwipeHelper.invoke(manager) ?: return@runCatching
                        swipeDisallowField.setBoolean(swipeHelper, true)
                    }
                }
            }
        }
        //Source OplusSwipeHelperExImpl -> canChildBeDragged
        //播放中完全不拖动音乐卡片：否则在多个播放器的第一页/最后一页划动会拖动整行再弹回，
        //弹回动画进行中再次触摸也会被当成拖动，左右切换播放器像是卡住
        //While playing, don't drag the media row at all: otherwise an edge swipe in a multi-player card drags the
        //row and springs it back, and touches during that spring-back are taken as drags too, so paging feels stuck
        "com.oplus.systemui.notification.row.swipe.OplusSwipeHelperExImpl".toClassOrNull()?.resolve()
            ?.firstMethodOrNull { name = "canChildBeDragged"; parameterCount = 2 }?.hook {
                after { if (result == true && blocksDismiss(args[1])) result = false }
            }
        //Source OplusCustomRow -> getCanViewBeDismissed（OplusCustomMenuRow.canBeDismissed 读取）
        rowClass.resolve().firstMethodOrNull { name = "getCanViewBeDismissed"; emptyParameters() }?.hook {
            after { if (result == true && blocksDismiss(instance)) result = false }
        }
    }

    //划动时每次触摸移动都会检查，短暂缓存播放状态 / checked on every touch move while swiping, so cache briefly
    private var playingCheckedAt = 0L
    private var playingCached = false

    private fun isMediaPlaying(context: Context): Boolean {
        val now = android.os.SystemClock.uptimeMillis()
        if (now - playingCheckedAt < 500) return playingCached
        playingCached = runCatching {
            context.getSystemService(MediaSessionManager::class.java)
                ?.getActiveSessions(null)
                ?.any { it.playbackState?.state == PlaybackState.STATE_PLAYING } == true
        }.getOrDefault(false)
        playingCheckedAt = now
        return playingCached
    }

    private val hookedLoaders = HashSet<ClassLoader>()

    /**
     * 流体云插件里的类名、字段名都被混淆，每个 ROM 版本都可能变，所以用 DexKit 按字符串和调用关系查找。
     * 插件只为锁屏更新音乐卡片，解锁后在面板里会出现五个问题，各由一个 hook 解决：
     * 1. 面板展开时 LiveAlertInteractorImpl 给卡片视图加上阻止原因 "qs_expanded"（blockViewUpdate）；
     * 2. NotificationController 解锁后不再给通知卡片推送数据（onKeyguardShowChanged）；
     * 3. 文字跑马灯需要 canStartAnimation；
     * 4. MPSectionViewModel 只在 keyguardShowing 时更新通知卡片的歌名、歌手和歌词；
     * 5. 多个播放器时，列表每次刷新都把 pager 跳回正在播放的那页。
     * 前几个查找（阻止原因、qs_expanded Runnable、onKeyguardShowChanged、view model 构造方法）找不到时整个插件部分跳过并记录日志；
     * 之后的查找（gate 字段、canUpdateLyric、翻页）找不到时只跳过各自的 hook。
     *
     * The plugin's class and field names are obfuscated and can change with every ROM build, so they are
     * found with DexKit from strings and call relations. The plugin only updates the media card for the
     * lock screen; unlocked, the panel card has five problems, each fixed by one hook:
     * 1. with the panel expanded, LiveAlertInteractorImpl blocks view updates with reason "qs_expanded";
     * 2. after unlock, NotificationController stops pushing data to notification cards (onKeyguardShowChanged);
     * 3. the text marquee needs canStartAnimation;
     * 4. MPSectionViewModel only updates a notification card's title, artist and lyrics while keyguardShowing;
     * 5. with several players, every list refresh jumps the pager back to the playing one.
     * If one of the first lookups (block reason, qs_expanded runnable, onKeyguardShowChanged, view model constructor)
     * fails, the whole plugin part is skipped and logged; the later ones (gate fields, canUpdateLyric, pager jump)
     * only skip their own hook.
     */
    private fun hookPlugin(loader: ClassLoader) {
        if (!hookedLoaders.add(loader)) return
        val targets = runCatching { findPluginTargets(loader) }.onFailure {
            YLog.error("ShowMediaCardInNotificationPanel: plugin lookup failed", it)
        }.getOrNull() ?: return

        //1 + 3. Source LiveAlertInteractorImpl 的 Runnable -> run（分支字段 != 0 且面板展开时加上 qs_expanded）
        //run 之后把通知入口（ENTRY_NOTIFICATION）视图的这个原因去掉并允许动画，状态栏胶囊保持原样
        //After it runs, drop the reason from the ENTRY_NOTIFICATION views and allow animations; the capsule keeps it
        targets.qsExpandedRun?.hook {
            after {
                val runnable = instance ?: return@after
                if (targets.qsBranch.getInt(runnable) == 0) return@after
                if (!targets.qsPanelExpanded.getBoolean(runnable)) return@after
                val interactor = targets.qsInteractor.get(runnable) ?: return@after
                val entries = targets.interactorEntries.get(interactor) as? Map<*, *> ?: return@after
                entries.forEach { (type, models) ->
                    if (type.toString() != "ENTRY_NOTIFICATION") return@forEach
                    (models as? List<*>)?.forEach { model ->
                        (runCatching { targets.modelWrappers.invoke(model) }.getOrNull() as? List<*>)
                            ?.forEach { wrapper ->
                                if (wrapper == null || !targets.setBlockReason.declaringClass.isInstance(wrapper)) {
                                    return@forEach
                                }
                                targets.setBlockReason.invoke(wrapper, QS_EXPANDED, false)
                                targets.canStartAnimationName?.let { name ->
                                    runCatching {
                                        wrapper.javaClass.getMethod(name, Boolean::class.javaPrimitiveType)
                                            .invoke(wrapper, true)
                                    }
                                }
                            }
                    }
                }
            }
        }

        //2. Source NotificationController 的 onKeyguardShowChanged(isShow)（分支字段 != 0）
        //插件只在锁屏时给通知入口的卡片推送数据，让它一直按锁屏处理，面板里的卡片就会和锁屏上一样更新
        //The plugin only pushes data to the notification-entry card while the keyguard shows; keep it in keyguard mode
        targets.keyguardShowChanged?.hook {
            before {
                val callback = instance ?: return@before
                if (targets.keyguardBranch.getInt(callback) == 0) return@before
                args[0] = true
            }
        }

        //4. Source MPSectionViewModel：O = keyguardShowing，U = isNotificationCard
        //MediaPlayerSection 的两个收集器的条件是 !U || O，而 O 只用在这两处。把 O 换成 U，
        //通知卡片在面板里也会更新文字；其它卡片本来就满足 !U，不受影响。
        //Two MediaPlayerSection collectors check !U || O, and O is used nowhere else. Pointing O at U makes the
        //check pass for the panel card; other cards already pass through !U.
        val keyguardShowingFlow = targets.keyguardShowingFlow
        val isNotificationCardFlow = targets.isNotificationCardFlow
        if (keyguardShowingFlow != null && isNotificationCardFlow != null) targets.viewModelInit.hook {
            after {
                val viewModel = instance ?: return@after
                keyguardShowingFlow.set(viewModel, isNotificationCardFlow.get(viewModel))
            }
        }
        //canUpdateLyric = canStart && !blocked && (isNotificationCard ? keyguardShowing : true)
        //为 false 时歌词、歌手的文字切换被阻止，通知卡片在面板里忽略锁屏条件
        //When false, the text switchers are blocked; for the notification card, drop the keyguard condition
        targets.canUpdateLyric?.hook {
            after {
                if (result == true) return@after
                val lambda = instance?.asResolver() ?: return@after
                val canStart = lambda.firstFieldOrNull { name = "Z\$0" }?.get<Boolean>() ?: return@after
                val blocked = lambda.firstFieldOrNull { name = "Z\$1" }?.get<Boolean>() ?: return@after
                result = canStart && !blocked
            }
        }
        //5. Source MediaPlayerMultiCardSection：每次播放器列表刷新（约每秒一次）都把 pager 跳到 mediaIndex，
        //面板里手动翻页不会更新 mediaIndex，翻到另一个播放器后马上被跳回。
        //只在目标页或目标页上的播放器变化时跳转（如按下另一个播放器的播放键），重复的同一目标不覆盖手动翻页。
        //Every player list refresh (about once a second) jumps the pager to mediaIndex, and paging by hand in the
        //panel doesn't update it, so paging to the other player snaps back. Only jump when the target page or the
        //player on it changes (e.g. pressing play on the other player); repeated jumps to the same target don't
        //override a page chosen by hand.
        targets.pagerJump?.hook {
            before {
                val section = args[0] ?: return@before
                val target = args[1] as? Int ?: return@before
                val access = pagerAccess.getOrPut(section.javaClass) { PagerAccess.of(section.javaClass) }
                    ?: return@before
                val (current, itemId) = runCatching {
                    val pager = access.pager.get(section)
                    val adapter = access.adapter.get(section)
                    (access.getCurrentItem.invoke(pager) as Int) to (access.getItemId.invoke(adapter, target) as Long)
                }.getOrNull() ?: return@before
                val key = target to itemId
                val last = lastPagerTarget.put(section, key)
                if (last == key && current != target) result = null
            }
        }
        YLog.debug("ShowMediaCardInNotificationPanel: plugin hooked")
    }

    private const val VIEW_PAGER2 = "androidx.viewpager2.widget.ViewPager2"
    private const val RECYCLER_ADAPTER = "androidx.recyclerview.widget.RecyclerView\$Adapter"
    private val lastPagerTarget = java.util.WeakHashMap<Any, Pair<Int, Long>>()
    private val pagerAccess = HashMap<Class<*>, PagerAccess?>()

    /** 多播放器区块里 pager / 列表适配器的反射入口，每个类只查找一次 / pager and adapter access, looked up once per class */
    private class PagerAccess(val pager: Field, val adapter: Field, val getCurrentItem: Method, val getItemId: Method) {
        companion object {
            fun of(sectionClass: Class<*>): PagerAccess? = runCatching {
                val fields = sectionClass.declaredFields
                val pager = fields.first { it.type.name == VIEW_PAGER2 }.apply { isAccessible = true }
                val adapter = fields.first { field ->
                    generateSequence(field.type as Class<*>?) { it.superclass }.any { it.name == RECYCLER_ADAPTER }
                }.apply { isAccessible = true }
                PagerAccess(
                    pager, adapter, pager.type.getMethod("getCurrentItem"),
                    adapter.type.getMethod("getItemId", Int::class.javaPrimitiveType)
                )
            }.getOrNull()
        }
    }

    private class PluginTargets(
        val setBlockReason: Method,
        val qsExpandedRun: Method?,
        val qsBranch: Field,
        val qsPanelExpanded: Field,
        val qsInteractor: Field,
        val interactorEntries: Field,
        val modelWrappers: Method,
        val canStartAnimationName: String?,
        val keyguardShowChanged: Method?,
        val keyguardBranch: Field,
        val viewModelInit: java.lang.reflect.Constructor<*>,
        val keyguardShowingFlow: Field?,
        val isNotificationCardFlow: Field?,
        val canUpdateLyric: Method?,
        val pagerJump: Method?,
    )

    private fun findPluginTargets(loader: ClassLoader): PluginTargets? {
        val tag = "ShowMediaCardInNotificationPanel"
        System.loadLibrary("dexkit")
        return DexKitBridge.create(loader, true).use { bridge ->
            //实况视图包装的基类：q(reason, block) 增删阻止原因 / live alert view wrapper base: add or remove a block reason
            val setBlockReason = bridge.findMethod {
                matcher {
                    paramTypes(classOf<String>(), classOf<Boolean>())
                    returnType(Void.TYPE)
                    usingStrings("reason")
                }
            }.checkDataList("$tag setBlockReason").singleOrNull() ?: return null

            //LiveAlertInteractorImpl 的 Runnable：只有它用到 "qs_expanded"
            val qsRunData = bridge.findMethod {
                matcher { name("run"); paramCount(0); usingStrings(QS_EXPANDED) }
            }.checkDataList("$tag qsExpandedRun").singleOrNull() ?: return null
            val qsRunClass = qsRunData.getClassInstance(loader)
            val qsFields = qsRunClass.declaredFields.filterNot { java.lang.reflect.Modifier.isStatic(it.modifiers) }
            val qsBranch = qsFields.singleOrNull { it.type == Int::class.javaPrimitiveType } ?: return null
            val qsPanelExpanded = qsFields.singleOrNull { it.type == Boolean::class.javaPrimitiveType } ?: return null
            val qsInteractor = qsFields.singleOrNull { !it.type.isPrimitive } ?: return null
            //Runnable 读取的 interactor 里的 LinkedHashMap 字段：EntryType -> 实况 model 列表
            val entriesData = qsRunData.usingFields.filter {
                it.usingType == FieldUsingType.Read &&
                    it.field.declaredClassName == qsInteractor.type.name &&
                    it.field.typeName == LinkedHashMap::class.java.name
            }.map { it.field }.distinctBy { it.descriptor }.singleOrNull() ?: return null
            //model.j()：返回包装列表的无参方法 / the model's wrapper list getter
            val wrappersData = qsRunData.invokes.filter {
                it.paramCount == 0 && it.returnTypeName == List::class.java.name
            }.distinctBy { it.descriptor }.singleOrNull() ?: return null

            //包装类设置 canStartAnimation 的方法（boolean 参数，用到 "canStartAnimation"）
            val canStartAnimationName = bridge.findMethod {
                matcher {
                    paramTypes(classOf<Boolean>())
                    returnType(Void.TYPE)
                    usingStrings("canStartAnimation")
                }
            }.map { it.methodName }.distinct().singleOrNull()

            //NotificationController 的 onKeyguardShowChanged
            val keyguardData = bridge.findMethod {
                matcher { paramTypes(classOf<Boolean>()); usingStrings("onKeyguardShowChanged: isShow=") }
            }.checkDataList("$tag keyguardShowChanged").singleOrNull() ?: return null
            val keyguardBranch = keyguardData.getClassInstance(loader).declaredFields.singleOrNull {
                it.type == Int::class.javaPrimitiveType && !java.lang.reflect.Modifier.isStatic(it.modifiers)
            } ?: return null

            //MPSectionViewModel 的构造方法（参数名检查字符串 "userRequestLyricMode"）
            val viewModelData = bridge.findMethod {
                matcher { name("<init>"); usingStrings("userRequestLyricMode") }
            }.checkDataList("$tag viewModelInit").singleOrNull() ?: return null
            val viewModelClass = viewModelData.className
            //MediaPlayerSection：initView 日志里有 "initView isNotificationCard="
            val sectionClass = bridge.findMethod {
                matcher { usingStrings("initView isNotificationCard=") }
            }.checkDataList("$tag mediaPlayerSection").singleOrNull()?.className ?: return null
            //MediaPlayerSection 里检查 !isNotificationCard || keyguardShowing 的收集器：
            //读取 view model 的两个 flow 字段后调用 section 的 (boolean) 方法；两个收集器共有的相邻字段对就是 (U, O)
            //The section collectors that check !isNotificationCard || keyguardShowing read two view model flows and
            //call a (boolean) section method; the adjacent field pair both collectors share is (U, O)
            val gates = bridge.findMethod {
                matcher {
                    name("invokeSuspend")
                    addUsingField { declaredClass(viewModelClass) }
                    addInvoke { declaredClass(sectionClass); paramTypes(classOf<Boolean>()); returnType(Void.TYPE) }
                }
            }
            val pairs = gates.map { gate ->
                val reads = gate.usingFields.filter {
                    it.usingType == FieldUsingType.Read && it.field.declaredClassName == viewModelClass
                }.map { it.field }
                reads.zipWithNext().filter { (a, b) -> a.typeName == b.typeName && a.descriptor != b.descriptor }
                    .map { (a, b) -> a.descriptor to b.descriptor }.toSet()
            }
            //出现在最多收集器里的字段对（至少两个） / the pair shared by the most collectors (at least two)
            val pairCounts = pairs.flatten().groupingBy { it }.eachCount()
            val maxCount = pairCounts.values.maxOrNull() ?: 0
            val gatePair = pairCounts.filterValues { it == maxCount && it >= 2 }.keys.singleOrNull()
            if (gatePair == null) YLog.error("$tag gate fields not found (${gates.size} collectors)")
            val viewModelFields = bridge.getClassData(viewModelClass)?.fields
            val isNotificationCardFlow = viewModelFields?.singleOrNull { it.descriptor == gatePair?.first }
                ?.getFieldInstance(loader)?.apply { makeAccessible() }
            val keyguardShowingFlow = viewModelFields?.singleOrNull { it.descriptor == gatePair?.second }
                ?.getFieldInstance(loader)?.apply { makeAccessible() }

            //canUpdateLyric 的 lambda（Kotlin 生成的类名未混淆）
            val canUpdateLyric = "${viewModelClass.substringBeforeLast('.')}.MPSectionViewModel\$canUpdateLyric\$1"
                .toClassOrNull(loader)?.declaredMethods?.singleOrNull { it.name == "invokeSuspend" }

            //MediaPlayerMultiCardSection 的跳页方法：唯一同时调用 ViewPager2.getCurrentItem、
            //ListAdapter.getItemCount 和 ViewPager2 的 (int, boolean) 翻页方法的方法
            //The multi-player section's page jump: the only method calling ViewPager2.getCurrentItem,
            //ListAdapter.getItemCount and ViewPager2's (int, boolean) page setter
            val pagerJumpData = bridge.findMethod {
                matcher {
                    paramCount(2)
                    returnType(Void.TYPE)
                    addInvoke { declaredClass(VIEW_PAGER2); name("getCurrentItem") }
                    addInvoke { declaredClass("androidx.recyclerview.widget.ListAdapter"); name("getItemCount") }
                    addInvoke { declaredClass(VIEW_PAGER2); paramTypes(classOf<Int>(), classOf<Boolean>()) }
                }
            }.checkDataList("$tag pagerJump").singleOrNull()

            YLog.debug(
                "$tag targets: pager=${pagerJumpData?.descriptor} block=${setBlockReason.descriptor} qs=${qsRunData.className} " +
                    "entries=${entriesData.fieldName} wrappers=${wrappersData.methodName} " +
                    "anim=$canStartAnimationName keyguard=${keyguardData.className} " +
                    "viewModel=$viewModelClass gate=$gatePair lyric=${canUpdateLyric != null}"
            )
            PluginTargets(
                setBlockReason = setBlockReason.getMethodInstance(loader).apply { makeAccessible() },
                qsExpandedRun = qsRunData.getMethodInstance(loader),
                qsBranch = qsBranch.apply { makeAccessible() },
                qsPanelExpanded = qsPanelExpanded.apply { makeAccessible() },
                qsInteractor = qsInteractor.apply { makeAccessible() },
                interactorEntries = entriesData.getFieldInstance(loader).apply { makeAccessible() },
                modelWrappers = wrappersData.getMethodInstance(loader).apply { makeAccessible() },
                canStartAnimationName = canStartAnimationName,
                keyguardShowChanged = keyguardData.getMethodInstance(loader),
                keyguardBranch = keyguardBranch.apply { makeAccessible() },
                viewModelInit = viewModelData.getConstructorInstance(loader),
                keyguardShowingFlow = keyguardShowingFlow,
                isNotificationCardFlow = isNotificationCardFlow,
                canUpdateLyric = canUpdateLyric,
                pagerJump = pagerJumpData?.getMethodInstance(loader),
            )
        }
    }
}
