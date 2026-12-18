package com.luckyzyx.luckytool.hook.scopes.launcher

import android.annotation.SuppressLint
import android.app.Application
import android.content.BroadcastReceiver
import android.content.ContentResolver
import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.Process
import android.os.UserHandle
import android.provider.MediaStore
import android.util.Base64
import androidx.core.net.toUri
import com.highcapable.betterandroid.ui.extension.view.toast
import com.highcapable.kavaref.KavaRef.Companion.asResolver
import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.kavaref.condition.type.Modifiers
import com.highcapable.kavaref.extension.isSubclassOf
import com.highcapable.kavaref.resolver.MethodResolver
import com.highcapable.yukihookapi.extension.kavaref.hook
import com.highcapable.yukihookapi.extension.kavaref.toClass
import com.highcapable.yukihookapi.extension.kavaref.toClassOrNull
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.highcapable.yukihookapi.hook.log.YLog
import com.luckyzyx.luckytool.hook.scopes.launcher.LauncherBackupHooker.installProcessStartMountPoint
import com.luckyzyx.luckytool.utils.HiddenApp
import com.luckyzyx.luckytool.utils.LauncherBackupGate
import com.luckyzyx.luckytool.utils.LauncherBackupPrefs
import com.luckyzyx.luckytool.utils.LauncherBackupSink
import com.luckyzyx.luckytool.utils.LauncherBackupUtils
import com.luckyzyx.luckytool.utils.LauncherCommand
import com.luckyzyx.luckytool.utils.LauncherSnapshotTag
import com.luckyzyx.luckytool.utils.LogUtils
import com.luckyzyx.luckytool.utils.ModulePrefs
import com.luckyzyx.luckytool.utils.SnapshotCandidate
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.concurrent.Executors

/**
 * 桌面布局备份/恢复（执行层在 launcher 进程里，用 launcher 自己的 uid，不走 root）
 *
 * 为什么放在 hook 侧：
 *  - launcher 数据在 device-encrypted 目录 /data/user_de/0/<pkg>/，模块 app 没有权限读写，
 *    而 hook 跑在 launcher 进程内，直接以 launcher uid 访问，无需 root。
 *  - 备份不直接拷 launcher.db 文件（同 uid 拷贝可能拿到写入中途的撕裂数据），
 *    改用 SQLiteDatabase 只读打开，把布局白名单表导出成 JSON（含 icon blob，全量约 1.2MB），写进 zip 容器。
 *  - 恢复写盘后必须自己调 LauncherModel.forceReload()：LauncherProvider.reloadLauncherIfExternal
 *    只在「调用方 pid != launcher pid」时生效，我们就在 launcher 进程里写，不会自动重载。
 *  - 隐藏应用状态不在数据库里，权威在进程内缓存/系统服务的 type_hide；恢复必须走
 *    DeepProtectedAppsManager.I(pkg, hidden, user) 这个官方入口，直接改 prefs xml 无效（进程内是缓存）。
 *
 * 通道（只有一条指令，数据走文件）：
 *  prefs launcher_backup_command = backup|<uri>|<tag>|<token> 或 restore|<uri>|<token>
 *  uri 是 app 侧 FileProvider 的 content uri，app 已 grantUriPermission 把读/写权限授予桌面包名。
 * 没有回传：结果只落桌面 toast + 日志，app 侧靠备份文件长度判断 hook 是否真的执行。
 */
object LauncherBackupHooker : YukiBaseHooker() {

    /** 日志前缀，所有 LogUtils/YLog 输出都用它标识桌面备份模块 */
    private const val TAG = "LauncherBackup"

    /** 拿不到 Application 时的最大重试次数：Application#onCreate 通常就在几十毫秒内完成 */
    private const val INIT_RETRY_TIMES = 50
    /** 拿不到 Application 时每次重试的延迟（毫秒） */
    private const val INIT_RETRY_DELAY_MS = 200L

    /** 单线程执行器：备份/恢复全部落盘动作都在这里，不占 launcher 主线程 */
    private val executor = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, TAG).apply { isDaemon = true }
    }

    /**
     * 主线程延迟任务：布局加载轮询、自查重排、5 分钟重试都排在这里。
     * 不能用 hostContext.lifecycleOwner：hostContext 是 Application，它的 Context 链上没有任何
     * LifecycleOwner，取到的永远是 null，于是排期一次也不会发生 —— 真机上只剩挂载点触发的那一次自查。
     */
    private val mainHandler by lazy { Handler(Looper.getMainLooper()) }

    /**
     * 亮屏/解锁补一次自查：桌面在熄屏时段可能被系统冻结（缓存进程冻结 / Doze），
     * 那时主线程排的延迟消息不会跑，到点也没有任何日志；亮屏和锁定解除的系统广播会把进程唤醒
     * 并投递到这里，所以补一次自查，用户一碰手机就能把漏掉的那次补上。
     */
    private val wakeReceiver = object : BroadcastReceiver() {
        /** 亮屏/解锁广播到达时触发一次自动备份到期自查 */
        override fun onReceive(context: Context?, intent: Intent?) {
            // 系统广播回调不能向宿主抛异常：记日志后入队，异常在回调内消化
            runCatching {
                LogUtils.d(TAG, "wakeReceiver", "唤醒自查: " + intent?.action)
                enqueueAutoBackupSelfCheck()
            }.onFailure { YLog.debug("$TAG wakeReceiver 处理失败", it) }
        }
    }

    /** 上次处理过的指令 token（进程重启时从 prefs 读回，避免重放旧指令） */
    @Volatile
    private var lastToken: String? = null

    /**
     * launcher 进程的 Application（进程级单例，不会持有 Activity）。
     * 声明成 Application 而不是 Context：lint 的 StaticFieldLeak 只放过 Application 类型的静态字段，
     * 写 Context 会被判成静态上下文泄漏（这里实际存的就是 hostApplication）。
     */
    @Volatile
    private var hostContext: Application? = null

    /** 桌面数据根目录（含 databases/launcher.db），initHost 解析后写入，用于定位布局库与隐藏应用 prefs */
    @Volatile
    private var dataRoot: File? = null

    /** onHook 可能被重复调用，自查只装一次 */
    @Volatile
    private var selfCheckInstalled = false

    /** 等布局加载完成的轮询计数 */
    private var modelLoadTries = 0

    /** onHook 的 dataRoot / dataChannel 是否已就绪：挂载点可能早于 onHook 命中 */
    @Volatile
    private var mountReady = false

    /** 挂载点只装一次：重复 onHook 不再重复 hook */
    @Volatile
    private var mountInstalled = false

    /** 宿主是否已初始化成功（Application 拿到、指令通道已注册）；重复触发不再重复注册 */
    @Volatile
    private var hostInitialized = false

    /** 拿不到 Application 时的重试计数 */
    private var initRetryCount = 0

    /** 未就绪时挂载点记下的自查原因：onHook 就绪后补跑，不丢事件 */
    @Volatile
    private var pendingSelfCheckReason: String? = null

    /**
     * 模块装载时先安装尽量早的 Application#onCreate 挂载点，再尝试初始化宿主；
     * 初始化所需的 Application 与数据目录都是异步就绪的，真正的指令通道在 initHost 里注册。
     */
    override fun onHook() {
        //挂载点尽量早装：桌面 Application#onCreate 可能就在这次模块装载之后紧接着跑
        installProcessStartMountPoint()
        tryInitHost()
    }

    /**
     * 尝试初始化宿主。
     *
     * 为什么不能像以前那样「hostApplication 为空就直接 return」：onHook 常常早于 Application#onCreate
     * 执行（模块在 app_process 阶段装载，Application 还没创建），此时 hostApplication 还是空，
     * 一旦直接返回，指令通道就再也不会注册 —— 重启后点备份必然等到超时的直接原因。
     * 所以这里先等 hostApplication，等不到就短间隔重试；真正的 App 实例由挂载点
     * [installProcessStartMountPoint]：桌面 Application#onCreate 里拿到的就是 Application 自己，
     * 不再自己反射 ActivityThread.currentApplication()。
     */
    private fun tryInitHost() {
        if (hostInitialized) return
        val context = hostApplication
        if (context == null) {
            scheduleInitRetry()
            return
        }
        initHost(context)
    }

    /** 拿不到 Application 时短间隔重试；超过上限就停手，交给挂载点或下次进程启动 */
    private fun scheduleInitRetry() {
        if (initRetryCount >= INIT_RETRY_TIMES) {
            LogUtils.d(
                TAG,
                "scheduleInitRetry",
                "等不到 Application，暂不初始化（等 LauncherApplication#onCreate）"
            )
            return
        }
        initRetryCount++
        runCatching {
            Handler(Looper.getMainLooper()).postDelayed({
                runCatching { tryInitHost() }.onFailure {
                    YLog.debug("$TAG 初始化重试异常", it)
                }
            }, INIT_RETRY_DELAY_MS)
        }.onFailure { YLog.debug("$TAG 提交初始化重试失败", it) }
    }

    /** 真正的初始化，只做一次；先注册通道再置 mountReady，避免指令落在空窗里 */
    @Synchronized
    private fun initHost(context: Application) {
        if (hostInitialized) return
        val root = resolveDataRoot(context, appInfo.packageName) ?: run {
            //数据目录不存在是确定性的（包名不对或 ROM 路径不同），别再用重试刷日志
            initRetryCount = INIT_RETRY_TIMES
            LogUtils.d(TAG, "initHost", "取不到 launcher 数据目录，功能不可用")
            return
        }
        hostContext = context
        dataRoot = root
        lastToken = LauncherBackupUtils.parseCommand(
            preferences(ModulePrefs).getString(LauncherBackupUtils.KEY_COMMAND, "")
        )?.token
        LogUtils.d(
            TAG,
            "initHost",
            "初始化: pkg=" + appInfo.packageName + " dataRoot=" + root.absolutePath
        )
        dataChannel.wait<String>(LauncherBackupUtils.KEY_COMMAND) { raw ->
            // 数据通道回调运行在宿主线程，解析/入队异常只记日志，不能抛回宿主
            runCatching { handleCommand(raw) }
                .onFailure { YLog.debug("$TAG handleCommand 回调异常", it) }
        }
        installAutoBackupSelfCheck()
        mountReady = true
        hostInitialized = true
        //挂载点可能先于 onHook 命中（模块被延迟装载时），这里补跑一次，不丢事件
        pendingSelfCheckReason?.let { reason ->
            pendingSelfCheckReason = null
            requestSelfCheck(reason)
        }
    }

    // ---------------- 指令分发 ----------------

    /**
     * 解析并执行 app 侧下发的备份/恢复指令：先校验总开关、指令格式与 token 去重，
     * 通过后把耗时操作提交到单线程执行器，结果用桌面 toast 反馈。
     */
    private fun handleCommand(raw: String?) {
        //总开关刚关掉、桌面进程还没重启时通道仍然在：指令在这里丢弃，不要半途执行
        if (!masterEnabled()) {
            LogUtils.d(TAG, "handleCommand", "总开关已关闭，忽略指令: $raw")
            return
        }
        val command = LauncherBackupUtils.parseCommand(raw)
        if (command == null) {
            LogUtils.d(TAG, "handleCommand", "忽略非法指令: $raw")
            return
        }
        if (LauncherBackupUtils.isDuplicateToken(lastToken, command.token)) {
            LogUtils.d(TAG, "handleCommand", "重复指令，跳过: " + command.action)
            return
        }
        lastToken = command.token
        runCatching {
            executor.execute {
                // 执行器线程上的异常不能逃逸：dispatch 与 toast 失败都只记日志
                runCatching {
                    val outcome = runCatching { dispatch(command) }.getOrElse { throwable ->
                        YLog.debug(TAG + " 指令执行异常: " + command.action, throwable)
                        Outcome(false, throwable.message ?: throwable.javaClass.simpleName)
                    }
                    toastOutcome(command, outcome)
                }.onFailure { YLog.debug("$TAG 指令结果处理异常: " + command.action, it) }
            }
        }.onFailure { YLog.debug("$TAG 提交指令执行失败: " + command.action, it) }
    }

    /** 按动作类型分发指令：备份带 tag 语义，恢复不带；未知动作返回失败结果 */
    private fun dispatch(command: LauncherCommand): Outcome {
        //tag 由指令里的第三段指定：手动备份传 manual，恢复前的补拍传 pre_restore
        //自动备份不走这条通道（桌面进程自己写文件），缺省按手动处理
        val tag = command.tag ?: LauncherSnapshotTag.MANUAL
        return when (command.action) {
            LauncherBackupUtils.ACTION_BACKUP -> backup(tag, command.uri)
            LauncherBackupUtils.ACTION_RESTORE -> restore(command.uri)
            else -> Outcome(false, "unknown action: " + command.action)
        }
    }

    /** 结果反馈只有桌面 toast（没有回传通道）；成功失败都要有一句中文提示 */
    private fun toastOutcome(command: LauncherCommand, outcome: Outcome) {
        val label = if (command.action == LauncherBackupUtils.ACTION_BACKUP) "备份" else "恢复"
        val text = when {
            outcome.ok -> "布局" + label + "完成" + (if (outcome.message.isBlank()) "" else "（" + outcome.message + "）")

            else -> "布局" + label + "失败：" + outcome.message
        }
        toast(text)
    }

    /** 在主线程弹出桌面 toast，仅在拿得到 Application 时执行；post 或 toast 失败只记日志不抛出 */
    private fun toast(text: String) {
        val context = hostContext ?: return
        LogUtils.d(TAG, "toast", text)
        runCatching {
            Handler(Looper.getMainLooper()).post {
                runCatching { context.toast(text) }.onFailure {
                    YLog.debug("$TAG toast 显示失败", it)
                }
            }
        }.onFailure { YLog.debug("$TAG toast 排入主线程失败", it) }
    }

    // ---------------- 进程启动挂载点 ----------------

    /**
     * 唯一的常驻挂载点：桌面自己的 Application#onCreate（com.android.common.LauncherApplication，
     * 见 OplusLauncher manifest 的 application android:name）。
     *
     * 为什么不用 android.app.Application#onCreate：那是框架类，任何 Application 装载都会命中，
     * 风险面覆盖整个框架启动链；这里只挂 ROM 的桌面 Application，这个类只存在于桌面包里，
     * 天然只在桌面进程命中，也不会牵扯模块自己。
     * 为什么 onHook 之外还要这个点：onHook 只在模块装载时跑一次，模块被延迟装载时自查可能一次都不跑，
     * 而桌面进程启动是必然经过的点。
     * 崩溃隔离分三层：解析/挂载/回调各自 runCatching，挂不上就退回 onHook 时机；回调体内不读库不写文件，
     * 只 post 一条消息；post 出去的任务自己再包一层。目标方法怎么抛、我们这层出什么问题，都只落一条日志，
     * 绝不向桌面进程抛出——Application#onCreate 抛异常会被系统判成崩溃并反复重启桌面。
     */
    private fun installProcessStartMountPoint() {
        if (mountInstalled) return
        mountInstalled = true
        runCatching {
            //Source LauncherApplication
            "com.android.common.LauncherApplication".toClass().resolve()
                .firstMethodOrNull { name = "onCreate"; emptyParameters() } ?: error("no onCreate")
        }.onSuccess { method ->
            runCatching {
                method.hook {
                    after {
                        //回调里只做两件事，且都不许抛：把 Application 交给初始化、补一条自查
                        runCatching {
                            //instance 就是 LauncherApplication 自己（onCreate 的 this），这里能直接拿到 Application
                            instanceOrNull<Application>()?.let { initHost(it) }
                            requestSelfCheck("LauncherApplication#onCreate")
                        }.onFailure {
                            YLog.debug("$TAG 挂载点回调异常", it)
                        }
                    }
                }
                LogUtils.d(
                    TAG,
                    "installProcessStartMountPoint",
                    "挂载点命中: LauncherApplication#onCreate"
                )
            }.onFailure { throwable ->
                YLog.debug("$TAG 挂载 LauncherApplication#onCreate 失败", throwable)
            }
        }.onFailure { throwable ->
            YLog.debug("$TAG 找不到 LauncherApplication#onCreate，只用 onHook 时机", throwable)
        }
    }

    /**
     * 自查统一入口：挂载点先到就记 pending，等 onHook 把 dataRoot / dataChannel 备齐再补跑。
     * 真正的自查挪到主线程下一轮消息，不占 Application#onCreate 的调用栈。
     */
    private fun requestSelfCheck(reason: String) {
        if (!mountReady) {
            pendingSelfCheckReason = reason
            return
        }
        // 主线程消息异常不能逃逸到桌面 Application#onCreate 调用链
        runCatching {
            Handler(Looper.getMainLooper()).post {
                runCatching {
                    LogUtils.d(TAG, "requestSelfCheck", "挂载点触发自查: $reason")
                    enqueueAutoBackupSelfCheck()
                }.onFailure {
                    YLog.debug("$TAG 挂载点自查入队失败", it)
                }
            }
        }.onFailure { YLog.debug("$TAG 挂载点自查排入主线程失败", it) }
    }

    // ---------------- 自动备份到期自查 ----------------

    /**
     * 在桌面进程里自查自动备份是否到期，onHook 里装一次。
     *
     * 为什么放在桌面侧：桌面进程几乎总在运行，而 app 进程平时不在，定时任务还会被 Doze / 电池优化压后；
     * 每轮自查的成本只是读一次宿主 prefs 加一次比较。
     * 为什么自己写文件：不必叫醒 app，落盘由 [LauncherBackupSink] 按顺序换写法
     * （MediaStore 投稿优先，宿主私有目录兜底）；真机实测 launcher 直接写 /storage/emulated/0/Download
     * 是 Permission denied（uid 10238 没有 MANAGE_EXTERNAL_STORAGE / WRITE_EXTERNAL_STORAGE），
     * 所以公共目录只能走投稿，不能走文件路径。
     */
    private fun installAutoBackupSelfCheck() {
        if (selfCheckInstalled) return
        selfCheckInstalled = true
        modelLoadTries = 0
        runCatching {
            mainHandler.removeCallbacks(modelLoadedPoll)
            mainHandler.postDelayed(modelLoadedPoll, MODEL_LOAD_POLL_MS)
        }.onFailure { YLog.debug("$TAG 排期布局加载轮询失败", it) }
        registerWakeReceiver()
    }

    /** 亮屏/解锁是系统广播，不受 Android 14 的导出 flag 约束，用两参重载登记即可 */
    private fun registerWakeReceiver() {
        val context = hostContext ?: return
        runCatching {
            val filter = IntentFilter().apply {
                addAction(Intent.ACTION_SCREEN_ON)
                addAction(Intent.ACTION_USER_PRESENT)
            }
            context.registerReceiver(wakeReceiver, filter)
        }.onFailure { YLog.debug("$TAG 注册唤醒自查失败", it) }
    }

    /** 先等布局加载完成再自查：加载期间桌面正在读库建模型，别跟它抢 IO */
    private val modelLoadedPoll = object : Runnable {
        /** 轮询布局是否加载完成，超时后照常入队一次自查并转入周期排期 */
        override fun run() {
            // 主线程 Handler 回调：任何异常只记日志，不能让桌面进程崩溃
            runCatching {
                val loaded = isModelLoaded()
                if (!loaded && modelLoadTries < MODEL_LOAD_MAX_TRIES) {
                    modelLoadTries++
                    mainHandler.postDelayed(this, MODEL_LOAD_POLL_MS)
                    return
                }
                if (!loaded) LogUtils.d(
                    TAG,
                    "installAutoBackupSelfCheck",
                    "等待布局加载超时，仍做一次到期自查"
                )
                enqueueAutoBackupSelfCheck()
                armSelfCheckTick()
            }.onFailure { YLog.debug("$TAG 布局加载轮询异常", it) }
        }
    }

    /** 固定间隔自我重排：每轮先判闸门再排下一轮（进程被杀排期自然消失，onHook 会重装） */
    private val selfCheckTick = object : Runnable {
        /** 每轮先入队一次到期自查，再排下一轮固定间隔自查 */
        override fun run() {
            // 周期自查跑在主线程，异常只记日志并继续下一轮排期
            runCatching {
                enqueueAutoBackupSelfCheck()
                armSelfCheckTick()
            }.onFailure { YLog.debug("$TAG 周期自查异常", it) }
        }
    }

    /** 排下一轮自查：先撤掉旧排期，onHook 重装或重试路径都不会叠出第二条自检链 */
    private fun armSelfCheckTick() {
        runCatching {
            mainHandler.removeCallbacks(selfCheckTick)
            mainHandler.postDelayed(selfCheckTick, selfCheckIntervalMs())
        }.onFailure { YLog.debug("$TAG 排期周期自查失败", it) }
    }

    /** 自查要读库 + 写 1MB 级文件，全部丢到执行器上，不占桌面主线程 */
    private fun enqueueAutoBackupSelfCheck() {
        runCatching { executor.execute { runAutoBackupSelfCheck() } }.onFailure {
            YLog.debug(
                "$TAG 提交自动备份自查失败",
                it
            )
        }
    }

    /** 到期判定：开关和周期从宿主 ModulePrefs 只读，时间戳只来自 [LauncherBackupGate] */
    private fun autoBackupDue(now: Long): Boolean {
        val context = hostContext ?: return false
        if (!autoBackupEnabled()) return false
        val prefs = preferences(ModulePrefs)
        val hours = LauncherBackupPrefs.intervalHours(
            prefs.getString(
                LauncherBackupPrefs.KEY_AUTO_INTERVAL,
                LauncherBackupPrefs.DEFAULT_INTERVAL_HOURS.toString(),
            )
        )
        return LauncherBackupGate.autoBackupDue(
            now = now,
            lastSuccess = LauncherBackupGate.readLastSuccess(context),
            lastAttempt = LauncherBackupGate.readLastAttempt(context),
            intervalHours = hours,
        )
    }

    /** 功能总开关；装载在桌面进程启动时判定，这里是用户在运行期关掉后的兜底闸门 */
    private fun masterEnabled(): Boolean = runCatching {
        preferences(ModulePrefs).getBoolean(LauncherBackupPrefs.KEY_ENABLED, false)
    }.getOrDefault(false)

    /** 自动备份开关：总开关与自动开关都开着才算；重试链路里每一跳都要重新确认，用户可能在等待期间把它关掉 */
    private fun autoBackupEnabled(): Boolean = masterEnabled() && runCatching {
        preferences(ModulePrefs).getBoolean(LauncherBackupPrefs.KEY_AUTO_ENABLED, false)
    }.getOrDefault(false)

    /**
     * 到期就在桌面进程里自己写一份自动备份。
     * 先记尝试时间戳再动手：写失败（例如真机确实没有写公共目录的权限）时靠 30 分钟节流防抖，
     * 不会每一轮自查都重试；只有真的落盘成功才刷新「上次成功」。
     * 尝试时间戳只在首轮记：重试属于同一次到期，再记一次会把节流窗口又往后推。
     */
    private fun runAutoBackupSelfCheck() {
        runCatching {
            val context = hostContext ?: return
            val now = System.currentTimeMillis()
            if (!autoBackupDue(now)) {
                LogUtils.d(TAG, "runAutoBackupSelfCheck", "自动备份未到期或仍在节流窗口内，跳过本次")
                return
            }
            LauncherBackupGate.markAttempt(context, now)
            runAutoBackupAttempt(LauncherBackupGate.PROVIDER_RETRY_TIMES)
        }.onFailure { YLog.debug("$TAG 自动备份自查异常", it) }
    }

    /**
     * 一轮自动备份尝试（首轮与重试共用这个入口）。
     *
     * 媒体 provider 不可用时隔 [LauncherBackupGate.PROVIDER_RETRY_DELAY_MS]（5 分钟）再试，
     * 最多 [LauncherBackupGate.PROVIDER_RETRY_TIMES] 次：桌面进程可能比媒体 provider 先起来，
     * 或者 provider 正在重启，缓一会儿再投稿往往就成功了。
     * 中间失败只记日志，最终结果才 toast —— 否则一轮重试会连刷 4 条提示。
     */
    private fun runAutoBackupAttempt(retriesLeft: Int) {
        // 该函数既由自查执行器调用，也由重试路径的 executor.execute 直接调用，入口整体兜底
        runCatching {
            if (!autoBackupEnabled()) {
                LogUtils.d(TAG, "runAutoBackupAttempt", "自动备份已关闭，放弃本次（含重试）")
                return
            }
            val startedAt = System.currentTimeMillis()
            val outcome = runCatching { autoBackup(startedAt) }.getOrElse { throwable ->
                YLog.debug("$TAG 自动备份异常", throwable)
                Outcome(false, throwable.message ?: throwable.javaClass.simpleName)
            }
            if (outcome.ok) {
                hostContext?.let { LauncherBackupGate.markSuccess(it, startedAt) }
                toast("自动备份完成" + (if (outcome.message.isBlank()) "" else "（" + outcome.message + "）"))
                return
            }
            val delayMs = LauncherBackupGate.providerRetryDelayMs(retriesLeft)
            if (outcome.retryable && delayMs != null) {
                LogUtils.d(
                    TAG,
                    "runAutoBackupAttempt",
                    "自动备份失败，" + delayMs / 60_000L + " 分钟后重试（还剩 " + retriesLeft + " 次）：" + outcome.message,
                )
                scheduleAutoBackupRetry(retriesLeft - 1, delayMs)
                return
            }
            //失败必须带上异常原文：真机上看 toast / 日志就能判断是不是没写权限
            toast("自动备份失败：" + outcome.message)
        }.onFailure { YLog.debug("$TAG 自动备份尝试异常", it) }
    }

    /**
     * 用主线程 Handler 排一次重试（Application 上没有 lifecycleOwner，那条路排不出来）。
     * 为什么不在执行器里 sleep：那是单线程执行器，睡 5 分钟会把手动备份/恢复指令一起堵住。
     */
    private fun scheduleAutoBackupRetry(retriesLeft: Int, delayMs: Long) {
        runCatching {
            mainHandler.postDelayed({
                runCatching { executor.execute { runAutoBackupAttempt(retriesLeft) } }.onFailure {
                    YLog.debug("$TAG 提交自动备份重试失败", it)
                }
            }, delayMs)
        }.onFailure { YLog.debug("$TAG 排期自动备份重试失败", it) }
    }

    /** 布局是否加载完成：ROM 里 LauncherModel.mModelLoaded 由 LoaderTransaction.commit() 置位 */
    private fun isModelLoaded(): Boolean = runCatching {
        val context = hostContext ?: return false
        val model = launcherAppState(context)?.asResolver()?.firstMethodOrNull {
            name = "getModel"; superclass()
        }?.invoke() ?: return false
        model.asResolver().firstMethodOrNull { name = "isModelLoaded"; superclass() }
            ?.invoke() as? Boolean ?: false
    }.getOrElse {
        LogUtils.d(TAG, "isModelLoaded", "读取布局加载状态失败: " + it.message)
        false
    }

    /**
     * 桌面进程的 LauncherAppState.getInstance(context)：布局状态与模型的唯一入口。
     * getInstance / getModel 在部分 ROM 上声明在父类里，所以带上 superclass()。
     */
    private fun launcherAppState(context: Context): Any? = runCatching {
        // 运行期调用：类缺失时返回 null，由调用方按未就绪处理
        LAUNCHER_APP_STATE.toClassOrNull(launcherClassLoader())?.resolve()
            ?.firstMethodOrNull { name = "getInstance"; parameters(Context::class); superclass() }
            ?.invoke(context)
    }.getOrNull()

    /** 自查重排间隔：周期最短 6 小时，按周期排太稀疏，取 15~30 分钟的窗口（不低于 15 分钟） */
    private fun selfCheckIntervalMs(): Long {
        //prefs 在 onHook 里已经读过一次，这里只是内存读
        val hours = LauncherBackupPrefs.intervalHours(
            preferences(ModulePrefs).getString(
                LauncherBackupPrefs.KEY_AUTO_INTERVAL,
                LauncherBackupPrefs.DEFAULT_INTERVAL_HOURS.toString(),
            )
        )
        return (hours * 60L).coerceIn(SELF_CHECK_MIN_MINUTES, SELF_CHECK_MAX_MINUTES) * 60_000L
    }

    /** 等布局加载的轮询间隔（毫秒） */
    private const val MODEL_LOAD_POLL_MS = 2_000L
    /** 布局加载最多轮询次数（约 1 分钟）：超时也照做一次自查，不能因为读不到状态就永不备份 */
    private const val MODEL_LOAD_MAX_TRIES = 30

    /** 自查重排间隔下限（分钟）：周期最短 6 小时，按周期排太稀疏，取 15~30 分钟窗口 */
    private const val SELF_CHECK_MIN_MINUTES = 15L
    /** 自查重排间隔上限（分钟） */
    private const val SELF_CHECK_MAX_MINUTES = 30L

    // ---------------- 备份 ----------------

    /** 手动/恢复前补拍：内容来自共用序列化，落盘目标是 app 已经授权的 content uri */
    private fun backup(tag: LauncherSnapshotTag, uriText: String): Outcome {
        val payload = captureSnapshot(tag)
        if (payload.isFailure) {
            return Outcome(false, payload.exceptionOrNull()?.message ?: "snapshot failed")
        }
        val snapshot = payload.getOrThrow()
        if (!writeContainerTo(uriText, snapshot.metaJson, snapshot.layoutJson)) {
            return Outcome(false, "write failed: $uriText")
        }
        //手动备份也算这一轮完成：否则刚手动拍完，周期若已到期，半小时内还会再自动写一份
        //恢复前补拍不算：它是恢复流程的附带产物，不能推迟用户设定的自动周期
        if (tag == LauncherSnapshotTag.MANUAL) {
            hostContext?.let { LauncherBackupGate.markSuccess(it) }
        }
        LogUtils.d(TAG, "backup", "备份完成 " + snapshot.summary)
        return Outcome(true, snapshot.summary)
    }

    /**
     * 自动备份：快照在桌面进程内抓，落盘交给 [LauncherBackupSink] 按顺序换写法。
     * 为什么不在这一层固定用 MediaStore：真机上它报 Unknown URL（宿主进程拿不到 media provider），
     * 而裸文件写公共 Download 又 Permission denied（launcher 没有存储权限），
     * 加重试解决不了写法不通的问题，只能换写法并把每种写法的失败原文带出去。
     * 写成功才由调用方记「上次成功」；失败把异常原文带回去，方便真机定位。
     */
    private fun autoBackup(now: Long): Outcome {
        val context = hostContext ?: return Outcome(false, "no context")
        val payload = captureSnapshot(LauncherSnapshotTag.AUTO, now)
        if (payload.isFailure) {
            return Outcome(false, payload.exceptionOrNull()?.message ?: "snapshot failed")
        }
        val snapshot = payload.getOrThrow()
        val displayName = LauncherBackupUtils.backupFileName(now, LauncherSnapshotTag.AUTO)
        val bytes = LauncherBackupUtils.containerBytes(snapshot.metaJson, snapshot.layoutJson)
        val placement = runCatching { LauncherBackupSink.write(context, displayName, bytes) }
            .getOrElse { throwable ->
                YLog.debug("$TAG 自动备份落盘失败", throwable)
                val reason = throwable.message ?: throwable.javaClass.simpleName
                return Outcome(
                    false,
                    "$displayName: $reason",
                    LauncherBackupGate.mentionsProviderUnavailable(reason),
                )
            }
        //两条落盘路线各有各的淘汰口径：MediaStore 删行，宿主私有目录删文件
        placement.collection?.let { collection ->
            evictSnapshots(context.contentResolver, collection, displayName)
        }
        placement.file?.let { file -> evictFiles(file.parentFile, displayName) }
        LogUtils.d(
            TAG, "autoBackup",
            "自动备份完成 " + displayName + " -> " + placement.where + " " + snapshot.summary,
        )
        return Outcome(true, snapshot.summary)
    }

    /** 快照容器内容：meta.json 放概要（行数/隐藏数），layout.json 放全量数据（含 icon blob） */
    private data class SnapshotPayload(
        /** 概要元数据 JSON：时间、表行数、隐藏应用数量等 */
        val metaJson: String,
        /** 全量布局 JSON：各布局表数据与隐藏应用列表（含 icon blob） */
        val layoutJson: String,
        /** 写日志用的摘要文本 */
        val summary: String,
    )

    /**
     * 抓一份布局快照（只读库 + 序列化，不落盘）：手动备份和自动备份共用，
     * 避免两条路径各自拼一遍容器格式。失败原因放在异常 message 里，由调用方拼提示。
     */
    private fun captureSnapshot(
        tag: LauncherSnapshotTag,
        time: Long = System.currentTimeMillis(),
    ): Result<SnapshotPayload> {
        val dbFile =
            launcherDb() ?: return Result.failure(IllegalStateException("launcher.db not found"))
        val rowCounts = LinkedHashMap<String, Int>()
        val tables = JSONObject()
        val database = openDatabase(dbFile, SQLiteDatabase.OPEN_READONLY) ?: return Result.failure(
            IllegalStateException("cannot open launcher.db")
        )
        try {
            val existing = withRetry { queryTableNames(database) }
            LauncherBackupUtils.LAYOUT_TABLES.forEach { table ->
                if (table !in existing) return@forEach
                val rows = withRetry { dumpTable(database, table) }
                tables.put(table, rows)
                rowCounts[table] = rows.length()
            }
        } catch (throwable: Throwable) {
            YLog.debug("$TAG 导出布局数据失败", throwable)
            return Result.failure(
                IllegalStateException(
                    "dump failed: " + (throwable.message ?: throwable.javaClass.simpleName)
                )
            )
        } finally {
            runCatching { database.close() }
        }

        // 隐藏应用状态：直接导出 prefs 里的 Int map（键 pkg#userId，值 rank 原样），不再拷 xml 文件
        val hidden = currentHiddenApps()
        val metaJson = LauncherBackupUtils.buildMetaJson(
            tag = tag,
            time = time,
            packageName = appInfo.packageName,
            model = Build.MODEL.orEmpty(),
            rom = Build.DISPLAY.orEmpty(),
            launcherMode = currentLauncherMode() ?: -1,
            tableRows = rowCounts,
            hiddenCount = hidden.size,
        )
        val layoutJson = LauncherBackupUtils.buildLayoutJson(tables, hidden)
        return Result.success(
            SnapshotPayload(
                metaJson, layoutJson, "hidden=" + hidden.size + " tables=" + tables.length()
            )
        )
    }

    /** Downloads 里的一行投稿：名字、时间戳、_id（删除按 id 走 MediaStore） */
    private data class MediaSnapshot(
        /** 去掉扩展名的快照名，用于与保留计划结果对齐 */
        override val name: String,
        /** 快照标签（manual / auto / pre_restore），决定淘汰优先级 */
        override val tag: LauncherSnapshotTag,
        /** 文件名里的时间戳（毫秒） */
        override val timeMillis: Long,
        /** MediaStore 行 id，删除时按 id 构造 content uri */
        val id: Long,
    ) : SnapshotCandidate

    /**
     * 保留策略：只碰本工具投稿到 launcher_backup 目录的行（selection 限定 RELATIVE_PATH），
     * 淘汰规则与 app 侧共用 planEvictions；本次刚写的那份排除在外，单条删除失败只记日志。
     *
     * 候选还要再按 OWNER_PACKAGE_NAME 过滤：app 侧用 File API 写的快照行 owner 是 app 包名，
     * 桌面进程（宿主 uid）删别人的行只会抛 SecurityException，把它们算进候选会让上限永远收敛不了。
     */
    private fun evictSnapshots(resolver: ContentResolver, collection: Uri, keepName: String) {
        val hostPackage = hostContext?.packageName ?: return
        val relativePath = LauncherBackupUtils.RELATIVE_DIR + "/"
        var skippedForeign = 0
        val rows = runCatching {
            val projection = arrayOf(
                MediaStore.MediaColumns._ID,
                MediaStore.MediaColumns.DISPLAY_NAME,
                MediaStore.MediaColumns.OWNER_PACKAGE_NAME,
            )
            val selection = MediaStore.MediaColumns.RELATIVE_PATH + "=?"
            val entries = ArrayList<MediaSnapshot>()
            resolver.query(collection, projection, selection, arrayOf(relativePath), null)
                ?.use { cursor ->
                    while (cursor.moveToNext()) {
                        val id = cursor.getLong(0)
                        val displayName = cursor.getString(1) ?: continue
                        //名字不符合约定的（用户自己放进来的文件）不参与淘汰
                        val parsed = LauncherBackupUtils.parseSnapshotName(displayName) ?: continue
                        //owner 不是宿主桌面进程的行删不掉（app 写的 manual / pre_restore），不参与淘汰
                        if (cursor.getString(2) != hostPackage) {
                            skippedForeign++
                            continue
                        }
                        //时间取文件名里的时间戳：与 app 侧淘汰口径一致，不依赖 DATE_ADDED 的秒级截断
                        entries += MediaSnapshot(parsed.name, parsed.tag, parsed.timeMillis, id)
                    }
                }
            entries
        }.getOrElse { throwable ->
            YLog.debug("$TAG 列出投稿文件失败", throwable)
            return
        }
        if (skippedForeign > 0) {
            LogUtils.d(
                TAG,
                "evictSnapshots",
                "跳过 $skippedForeign 份非本进程投稿的旧快照（owner 不是 $hostPackage，删不掉）"
            )
        }
        val idByName = rows.associate { it.name to it.id }
        val excluded =
            LauncherBackupUtils.parseSnapshotName(keepName)?.name?.let { setOf(it) } ?: emptySet()
        LauncherBackupUtils.planEvictions(rows, LauncherBackupUtils.MAX_SNAPSHOTS, excluded)
            .forEach { candidate ->
                val id = idByName[candidate.name] ?: return@forEach
                val removed = runCatching {
                    resolver.delete(ContentUris.withAppendedId(collection, id), null, null)
                }.getOrDefault(0) > 0
                if (!removed) LogUtils.d(
                    TAG,
                    "evictSnapshots",
                    "删除旧投稿失败: " + candidate.fileName
                )
            }
    }

    /** 宿主私有目录里的一份快照（保留策略按文件名判定，不看 DATE_ADDED） */
    private data class FileSnapshot(
        /** 去掉扩展名的快照名，用于与保留计划结果对齐 */
        override val name: String,
        /** 快照标签（manual / auto / pre_restore），决定淘汰优先级 */
        override val tag: LauncherSnapshotTag,
        /** 文件名里的时间戳（毫秒） */
        override val timeMillis: Long,
        /** 宿主私有目录里的快照文件，淘汰时直接删除 */
        val file: File,
    ) : SnapshotCandidate

    /**
     * 私有目录的保留策略：与 MediaStore 行共用 [LauncherBackupUtils.planEvictions]，
     * 候选来自文件名（命名规则由 [LauncherBackupUtils.backupFileName] 保证），非本工具的文件不动。
     */
    private fun evictFiles(dir: File?, keepName: String) {
        if (dir == null) return
        val candidates = runCatching {
            dir.listFiles().orEmpty().mapNotNull { file ->
                val parsed =
                    LauncherBackupUtils.parseSnapshotName(file.name) ?: return@mapNotNull null
                FileSnapshot(parsed.name, parsed.tag, parsed.timeMillis, file)
            }
        }.getOrElse { throwable ->
            YLog.debug("$TAG 列出私有目录快照失败", throwable)
            return
        }
        val excluded =
            LauncherBackupUtils.parseSnapshotName(keepName)?.name?.let { setOf(it) } ?: emptySet()
        val fileByName = candidates.associate { it.name to it.file }
        LauncherBackupUtils.planEvictions(candidates, LauncherBackupUtils.MAX_SNAPSHOTS, excluded)
            .forEach { candidate ->
                val file = fileByName[candidate.name] ?: return@forEach
                if (!file.delete()) {
                    LogUtils.d(TAG, "evictFiles", "删除旧快照失败: " + file.name)
                }
            }
    }

    /**
     * 把 zip 容器写到 app 给的 content uri（"wt" = 覆盖写，provider 由 app 侧 FileProvider 提供）。
     * 只有 app 已 grantUriPermission 才能打开；失败返回 false，由调用方拼提示。
     */
    private fun writeContainerTo(uriText: String, metaJson: String, layoutJson: String): Boolean =
        runCatching {
            val context = hostContext ?: error("no context")
            val uri = uriText.toUri()
            val stream = context.contentResolver.openOutputStream(uri, "wt")
                ?: error("openOutputStream returned null")
            stream.use { output ->
                LauncherBackupUtils.writeContainer(
                    output, metaJson, layoutJson
                )
            }
            true
        }.getOrElse { throwable ->
            YLog.debug("$TAG 写备份文件失败", throwable)
            false
        }

    // ---------------- 恢复 ----------------

    /**
     * 从 app 授权的 content uri 读取备份容器并写回桌面数据库：校验条目与格式后按表恢复，
     * 再同步隐藏应用状态并调用 forceReload 让桌面重新读库。库写回成功但重载失败时返回失败，
     * 避免提示成功而界面没变化；任何异常都转成带原因的 Outcome。
     */
    private fun restore(uriText: String): Outcome {
        val entries = readContainerFrom(uriText) ?: return Outcome(false, "备份文件无法打开")
        //两个条目缺一不可：缺了就明确说是缺哪个，不要含糊报「格式错误」
        val missing = LauncherBackupUtils.missingEntries(entries)
        if (missing.isNotEmpty()) {
            return Outcome(false, "备份文件不完整：缺少 " + missing.joinToString(", "))
        }
        val payload = LauncherBackupUtils.parseContainer(entries) ?: return Outcome(
            false,
            "备份文件格式不支持或已损坏（version=" + LauncherBackupUtils.PAYLOAD_VERSION + "）",
        )
        val dbFile = launcherDb() ?: return Outcome(false, "launcher.db not found")
        val database = openDatabase(dbFile, SQLiteDatabase.OPEN_READWRITE) ?: return Outcome(
            false,
            "cannot open launcher.db for write"
        )
        try {
            withRetry {
                database.beginTransaction()
                try {
                    val existing = queryTableNames(database)
                    LauncherBackupUtils.LAYOUT_TABLES.forEach { table ->
                        val rows = payload.tables.optJSONArray(table) ?: return@forEach
                        if (table !in existing) {
                            LogUtils.d(TAG, "restore", "当前库没有表，跳过: $table")
                            return@forEach
                        }
                        restoreTable(database, table, rows)
                    }
                    database.setTransactionSuccessful()
                } finally {
                    database.endTransaction()
                }
            }
        } catch (throwable: Throwable) {
            YLog.debug("$TAG 写回布局数据失败", throwable)
            return Outcome(
                false, "restore db failed: " + (throwable.message ?: throwable.javaClass.simpleName)
            )
        } finally {
            runCatching { database.close() }
        }

        // 隐藏应用状态：必须走 DeepProtectedAppsManager.I() 官方入口（直接改 xml 无效，进程内是缓存）
        val hiddenResult = syncHiddenApps(payload.hidden)

        // 让桌面重新读库（同进程写库不会触发 provider 的自动重载）
        val reloadResult = forceReloadLayout()

        // 库已经写回成功，但桌面没重载 → 不能报成功：否则 toast 说完成而图标根本没变
        return if (reloadResult == null) {
            Outcome(true, "$hiddenResult; reload=ok")
        } else {
            Outcome(
                false,
                "restore ok but reload failed: $reloadResult; launcher restart may be required"
            )
        }
    }

    /** 读 app 给的 content uri 并解出 zip 条目；任何异常都当「读不出来」，由调用方统一报错 */
    private fun readContainerFrom(uriText: String): Map<String, String>? = runCatching {
        val context = hostContext ?: error("no context")
        val uri = uriText.toUri()
        val stream =
            context.contentResolver.openInputStream(uri) ?: error("openInputStream returned null")
        stream.use { input -> LauncherBackupUtils.readContainer(input) }
    }.getOrElse { throwable ->
        YLog.debug("$TAG 读备份文件失败", throwable)
        null
    }

    // ---------------- 隐藏应用状态同步 ----------------

    /**
     * 备份里的隐藏列表与当前状态做双向差集，只对差异项调 I(pkg, hidden, user)。
     * I() 会静默早退，所以调完必须回读校验，仍不一致的再走存储层兜底；最后汇总 ok/fail/unchanged 条数。
     */
    private fun syncHiddenApps(snapshot: Map<String, Int>): String {
        val current = currentHiddenApps()
        val sync = LauncherBackupUtils.planHiddenSync(snapshot, current)
        if (sync.toHide.isEmpty() && sync.toUnhide.isEmpty()) return "hidden=unchanged"

        val context = hostContext ?: return "hidden=skip(no context)"
        val manager = protectedAppsManager(context)
        //I(String, boolean, UserHandle)：布尔参数按原始类型 boolean 找，跟 getMethod 时的语义一致
        val method = manager?.asResolver()?.firstMethodOrNull {
            parameters(String::class, java.lang.Boolean.TYPE, UserHandle::class)
            returnType = Void.TYPE
            superclass()
        }
        if (manager == null || method == null) {
            LogUtils.d(
                TAG,
                "syncHiddenApps",
                "取不到 DeepProtectedAppsManager.I，隐藏应用状态未同步"
            )
            return "hidden=skip(no entry)"
        }

        // I() 内部有两处早退（:1210 不在 launchAppList / :1224 不需要取消隐藏），invoke 不抛异常但什么都没做。
        // 所以必须回读 app_hidden_prefs 校验，仍不一致的再走存储层 HiddenDataCollection，否则会报假成功。
        val plan = sync.toHide.map { it to true } + sync.toUnhide.map { it to false }
        plan.forEach { (app, hidden) ->
            runCatching {
                method.invoke(
                    app.packageName,
                    hidden,
                    userHandle(app.userId)
                )
            }.onFailure {
                YLog.debug(
                    TAG + " I() 调用异常: " + app.packageName + "#" + app.userId, it
                )
            }
        }
        var remaining = LauncherBackupUtils.planHiddenSync(snapshot, currentHiddenApps())
        var failed = 0
        if (remaining.toHide.isNotEmpty() || remaining.toUnhide.isNotEmpty()) {
            val fallback =
                remaining.toHide.map { it to true } + remaining.toUnhide.map { it to false }
            LogUtils.d(
                TAG,
                "syncHiddenApps",
                "I() 未生效 " + fallback.size + " 条，回退存储层 HiddenDataCollection"
            )
            fallback.forEach { (app, hidden) ->
                if (!applyStorageFallback(manager, app, hidden)) failed++
            }
            remaining = LauncherBackupUtils.planHiddenSync(snapshot, currentHiddenApps())
        }
        val unchanged = remaining.toHide.size + remaining.toUnhide.size
        return "hidden ok=" + (plan.size - unchanged) + " fail=" + failed + " unchanged=" + unchanged
    }

    /**
     * 取 DPAM 单例。ROM 里这个入口的方法名是混淆的（真机上抓到过 "k"），按名字找一次 ROM 更新就废，
     * 所以只按签名定位：静态 + 唯一参数 Context + 返回类型就是 DPAM 自身；拿不到再退一步找同类型的静态字段。
     */
    private fun protectedAppsManager(context: Context): Any? = runCatching {
        // 运行期不抛错：类缺失时直接放弃本次隐藏状态同步
        val managerClass = DEEP_PROTECTED_MANAGER.toClassOrNull(launcherClassLoader())
            ?: return@runCatching null
        val accessor = managerClass.resolve().firstMethodOrNull {
            modifiers(Modifiers.STATIC)
            parameters(Context::class)
            returnType { it isSubclassOf managerClass }
        }
        if (accessor != null) return@runCatching accessor.invoke(context)
        managerClass.resolve().firstFieldOrNull {
            modifiers(Modifiers.STATIC)
            type { it isSubclassOf managerClass }
        }?.get()
    }.getOrNull()

    /**
     * 存储层兜底：DPAM 里的 HiddenDataCollection 声明了 (String, UserHandle) -> void 的 add/remove 两个方法，
     * I() 内部走的就是它们。按签名找、不按名字找（真机上字段/方法名都混淆过）。
     * 每次调用后回读实际状态，命中即停；两个方法都试过仍不对才算失败。
     */
    private fun applyStorageFallback(manager: Any, app: HiddenApp, hidden: Boolean): Boolean {
        val holders = hiddenDataHolders(manager)
        val user = userHandle(app.userId)
        holders.forEach { method ->
            runCatching { method.invoke(app.packageName, user) }
            if (isHiddenNow(app) == hidden) return true
        }
        return isHiddenNow(app) == hidden
    }

    /** 回读当前隐藏状态，判断指定应用是否已处于期望的隐藏/取消隐藏状态 */
    private fun isHiddenNow(app: HiddenApp): Boolean =
        currentHiddenApps().containsKey(LauncherBackupUtils.hiddenKey(app.packageName, app.userId))

    /** 从 DPAM 实例的字段里取出持有隐藏状态缓存 + prefs 的 HiddenDataCollection 及其变更方法 */
    private fun hiddenDataHolders(manager: Any): List<MethodResolver<*>> = runCatching {
        // 运行期兜底路径：optional(true) 让无匹配时返回空列表而不是抛异常
        manager.asResolver().optional(true).field { }.flatMap { field ->
            val holder = field.get() ?: return@flatMap emptyList()
            holder.asResolver().optional(true).method {
                parameterCount = 2
                parameters(String::class, UserHandle::class)
                returnType = Void.TYPE
            }
        }
    }.getOrDefault(emptyList())

    /** 用户句柄：UserHandle.of(int) 在部分 SDK 上不可直接引用，反射取；拿不到退回当前用户（真机 profile 基本都是 0） */
    private fun userHandle(userId: Int): UserHandle = runCatching {
        // 运行期按名取框架类，取不到不抛错，由外层回退当前用户
        "android.os.UserHandle".toClassOrNull(launcherClassLoader())
            ?.resolve()
            ?.firstMethodOrNull { name = "of"; parameters(Integer.TYPE) }
            ?.invoke(userId) as? UserHandle
    }.getOrNull() ?: Process.myUserHandle()

    /** 当前隐藏状态：优先读进程内 prefs 缓存（DPAM 用的就是同一份），失败再解析磁盘 xml */
    private fun currentHiddenApps(): Map<String, Int> {
        val context = hostContext
        if (context != null) {
            val live = runCatching {
                context.getSharedPreferences(
                    HIDDEN_PREFS_NAME,
                    Context.MODE_PRIVATE
                ).all.mapNotNull { entry -> (entry.value as? Int)?.let { entry.key to it } }.toMap()
            }.getOrNull()
            if (live != null) return live
        }
        val root = dataRoot ?: return emptyMap()
        val file = File(File(root, "shared_prefs"), HIDDEN_PREFS_FILE)
        return LauncherBackupUtils.parseHiddenPrefsXml(runCatching { file.readText() }.getOrNull())
    }

    // ---------------- 桌面重载 ----------------

    /**
     * 反射 LauncherAppState.getInstance(context).getModel().forceReload()。
     * 不抛异常：失败只返回原因，由调用方汇总到提示里。
     */
    private fun forceReloadLayout(): String? {
        val context = hostContext ?: return "no context"
        return runCatching {
            val appState = launcherAppState(context) ?: error("no LauncherAppState")
            val model = appState.asResolver().firstMethodOrNull { name = "getModel"; superclass() }
                ?.invoke() ?: error("no LauncherModel")
            model.asResolver().firstMethodOrNull { name = "forceReload"; superclass() }?.invoke()
            null
        }.getOrElse { throwable ->
            YLog.debug("$TAG forceReload 失败", throwable)
            throwable.message ?: throwable.javaClass.simpleName
        }
    }

    /**
     * 当前桌面模式（Standard 0 / Drawer 2 / Simple 3）；取不到返回 null。
     *
     * 模式由 launcher 自己持久化在 [LAUNCHER_PREFS_NAME] 的 [LAUNCHER_MODE_KEY] 键上，切模式时由桌面写回，
     * 所以直接读 prefs 即可，不必再反射读取类：负责读它的 LauncherModeManager 在新版 launcher 里已被移除，
     * 按类名解析会一直 ClassNotFoundException。
     */
    private fun currentLauncherMode(): Int? {
        val context = hostContext ?: return null
        return runCatching {
            context.getSharedPreferences(LAUNCHER_PREFS_NAME, Context.MODE_PRIVATE)
                .getInt(LAUNCHER_MODE_KEY, -1)
        }.getOrNull()?.takeIf { it >= 0 }
    }

    /** 宿主（launcher）的类加载器：YukiHookAPI 提供 hostClassLoader（appClassLoader 已废弃）；兜底用 hook 类自己的 */
    private fun launcherClassLoader(): ClassLoader =
        runCatching { hostClassLoader }.getOrNull() ?: javaClass.classLoader

    /** 隐藏应用状态 prefs 名（进程内缓存与磁盘 xml 同名），用于读取当前隐藏列表 */
    private const val HIDDEN_PREFS_NAME = "app_hidden_prefs"
    /** 隐藏应用状态磁盘 xml 文件名，进程内 prefs 读不到时按它解析 */
    private const val HIDDEN_PREFS_FILE = "app_hidden_prefs.xml"
    /** 宿主隐藏应用管理器的类全名，按签名取单例与存储层兜底方法 */
    private const val DEEP_PROTECTED_MANAGER =
        "com.android.launcher.filter.DeepProtectedAppsManager"
    /** 桌面状态入口类全名，用于反射 getInstance(context) 后取 LauncherModel */
    private const val LAUNCHER_APP_STATE = "com.android.launcher3.LauncherAppState"
    /** 桌面持久化 prefs 名，当前桌面模式记录在其中 */
    private const val LAUNCHER_PREFS_NAME = "com.android.launcher_unique_shared_prefs"
    /** 桌面模式在 [LAUNCHER_PREFS_NAME] 中的键：0=Standard，2=Drawer，3=Simple */
    private const val LAUNCHER_MODE_KEY = "launcher_mode"

    /**
     * 单表写回：DELETE 全表后按备份行逐条 INSERT。
     * 插入列取「备份列 交 当前 PRAGMA table_info 列」，避免 launcher 版本差异导致列不匹配。
     * _id 也照原样显式写入：布局表之间有 id 引用（文件夹 card_host_id 等），重排 id 会把引用指错。
     */
    private fun restoreTable(database: SQLiteDatabase, table: String, rows: JSONArray) {
        val currentColumns = queryColumns(database, table)
        database.execSQL("DELETE FROM " + quote(table))
        if (rows.length() == 0 || currentColumns.isEmpty()) return
        val snapshotColumns =
            runCatching { rows.getJSONObject(0).keys().asSequence().toList() }.getOrDefault(
                emptyList()
            )
        val columns = snapshotColumns.filter { it in currentColumns }
        if (columns.isEmpty()) {
            LogUtils.d(TAG, "restoreTable", "备份与当前库没有共同列，跳过: $table")
            return
        }
        val quotedColumns = columns.joinToString(", ") { quote(it) }
        val placeholders = columns.joinToString(", ") { "?" }
        val sql =
            "INSERT INTO " + quote(table) + " (" + quotedColumns + ") VALUES (" + placeholders + ")"
        for (index in 0 until rows.length()) {
            val row = rows.optJSONObject(index) ?: continue
            val args = columns.map { column -> toBindArg(row.opt(column)) }.toTypedArray()
            database.execSQL(sql, args)
        }
        LogUtils.d(TAG, "restoreTable", "写回表 " + table + " 行数 " + rows.length())
    }

    /** 用双引号包裹 SQLite 标识符（表名/列名），避免关键字或特殊字符导致语法错误 */
    private fun quote(name: String): String = "\"" + name + "\""

    /** JSON 值 → SQLite 绑定参数（byte[] 用 base64 包裹的对象保存） */
    private fun toBindArg(value: Any?): Any? = when (value) {
        null, JSONObject.NULL -> null
        is JSONObject -> runCatching {
            Base64.decode(value.optString("blob"), Base64.NO_WRAP)
        }.getOrNull()

        is JSONArray -> value.toString()
        else -> value
    }

    /**
     * 一次操作的结果。
     * [retryable] 只标记延迟可恢复的失败（媒体 provider 还没就绪），由自动备份决定要不要隔段时间重试；
     * 权限 / 磁盘 / 找不到 launcher.db 这类确定性失败一律 false，重试没有意义。
     */
    private data class Outcome(
        /** 本次备份/恢复是否成功 */
        val ok: Boolean,
        /** 失败原因或成功摘要，用于桌面 toast 与日志 */
        val message: String,
        /** 是否属于延迟可恢复的失败（媒体 provider 未就绪），供自动备份决定重试 */
        val retryable: Boolean = false,
    )

    // ---------------- 数据库工具 ----------------

    /** launcher 的布局库；取不到返回 null（调用方报错） */
    private fun launcherDb(): File? {
        val root = dataRoot ?: return null
        val file = File(File(root, "databases"), "launcher.db")
        return file.takeIf { it.isFile }
    }

    /** 打开库；被占用时短重试（SQLITE_BUSY / database is locked） */
    private fun openDatabase(file: File, mode: Int): SQLiteDatabase? = runCatching {
        withRetry { SQLiteDatabase.openDatabase(file.absolutePath, null, mode) }
    }.getOrNull()

    /**
     * 执行一段数据库操作，遇到 SQLITE_BUSY / database is locked 时按 300ms 递增间隔重试，
     * 最多 [attempts] 次；非忙碌异常立即抛出，重试耗尽抛出最后一次异常。
     */
    private fun <T> withRetry(attempts: Int = 3, block: () -> T): T {
        var last: Throwable? = null
        repeat(attempts) { index ->
            try {
                return block()
            } catch (throwable: Throwable) {
                val message = throwable.message.orEmpty()
                val retryable = message.contains("locked", true) || message.contains("busy", true)
                if (!retryable) throw throwable
                last = throwable
                LogUtils.d(TAG, "openDatabase", "数据库忙，重试 " + (index + 1) + ": " + message)
                runCatching { Thread.sleep(300L * (index + 1)) }
            }
        }
        throw last ?: IllegalStateException("retry exhausted")
    }

    /** 查询 SQLite 中现有的全部表名，用于按版本差异跳过不存在的布局表 */
    private fun queryTableNames(database: SQLiteDatabase): Set<String> {
        val names = mutableSetOf<String>()
        database.rawQuery("SELECT name FROM sqlite_master WHERE type='table'", null).use { cursor ->
            while (cursor.moveToNext()) cursor.getString(0)?.let { names.add(it) }
        }
        return names
    }

    /** 读取指定表的当前列名，恢复时用它和备份列取交集 */
    private fun queryColumns(database: SQLiteDatabase, table: String): List<String> {
        val columns = mutableListOf<String>()
        database.rawQuery("PRAGMA table_info(" + quote(table) + ")", null).use { cursor ->
            while (cursor.moveToNext()) {
                val nameIndex = cursor.getColumnIndex("name")
                if (nameIndex >= 0) cursor.getString(nameIndex)?.let { columns.add(it) }
            }
        }
        return columns
    }

    /** 把单表全部行导出为 JSONArray，BLOB 由 [readValue] 转成 base64 对象 */
    private fun dumpTable(database: SQLiteDatabase, table: String): JSONArray {
        val rows = JSONArray()
        database.rawQuery("SELECT * FROM " + quote(table), null).use { cursor ->
            val columns = cursor.columnNames
            while (cursor.moveToNext()) {
                val row = JSONObject()
                columns.forEachIndexed { index, column ->
                    row.put(column, readValue(cursor, index))
                }
                rows.put(row)
            }
        }
        return rows
    }

    /** 游标值 → JSON 值（BLOB 用 base64 包裹对象保存，恢复时还原成 byte[]） */
    private fun readValue(cursor: Cursor, index: Int): Any = when (cursor.getType(index)) {
        Cursor.FIELD_TYPE_NULL -> JSONObject.NULL
        Cursor.FIELD_TYPE_INTEGER -> cursor.getLong(index)
        Cursor.FIELD_TYPE_FLOAT -> cursor.getDouble(index)
        Cursor.FIELD_TYPE_BLOB -> JSONObject().put(
            "blob", Base64.encodeToString(cursor.getBlob(index), Base64.NO_WRAP)
        )

        else -> cursor.getString(index) ?: JSONObject.NULL
    }

    // ---------------- 数据目录 ----------------

    /**
     * launcher 数据根：判定标准只有一个 —— <dir>/databases/launcher.db 是文件。
     * 只判目录存在会命中 CE 目录（/data/user/0/<pkg> 也可能存在）或只建了一半的目录，
     * 随后 backup 才会报 "launcher.db not found"，属于静默选错。
     * 顺序：Context.getDataDir()（实测 device-encrypted /data/user_de/0/<pkg>）→ 同路径兜底 → 老 ColorOS 的 /data/data/<pkg>。
     */
    @SuppressLint("SdCardPath")
    private fun resolveDataRoot(context: Context, packageName: String): File? {
        val candidates = listOfNotNull(
            runCatching { context.dataDir }.getOrNull(),
            File("/data/user_de/0/$packageName"),
            File("/data/user/0/$packageName"),
            File("/data/data/$packageName"),
        )
        return candidates.firstOrNull { dir ->
            runCatching { File(dir, "databases/launcher.db").isFile }.getOrDefault(false)
        }
    }
}