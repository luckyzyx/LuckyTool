package com.luckyzyx.luckytool.hook.scopes.android

import android.app.ActivityManager.RunningTaskInfo
import android.app.ActivityOptions
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.Parcelable
import android.os.UserHandle
import com.highcapable.kavaref.KavaRef.Companion.asResolver
import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.kavaref.extension.classOf
import com.highcapable.yukihookapi.extension.kavaref.hook
import com.highcapable.yukihookapi.extension.kavaref.toClass
import com.highcapable.yukihookapi.extension.kavaref.toClassOrNull
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.highcapable.yukihookapi.extension.kavaref.intercept
import com.luckyzyx.luckytool.hook.utils.MirageHangUpState
import com.luckyzyx.luckytool.hook.utils.MirageHangUpUtils
import com.luckyzyx.luckytool.hook.utils.OplusMirageDisplayManagerUtils
import com.luckyzyx.luckytool.utils.LogUtils
import com.luckyzyx.luckytool.utils.ModulePrefs
import com.luckyzyx.luckytool.utils.getOSVersionCode
import com.luckyzyx.luckytool.utils.startMirageWindow

/** 顶层入口与 FloatHandleForeground 的日志前缀 */
private const val FLOAT_TAG = "HookFloatMirageWindow"

/**
 * 悬浮小窗的后台运行控制（Android 16 / ColorOS 16 之前）。
 * 运行在 system_server：开关开启时按系统版本加载后台串流、悬浮小窗后台运行与贴边保活子 hooker，
 * 让悬浮小窗对应的任务在后台继续运行而不是被暂停或回收。
 */
@Suppress("LocalVariableName")
object HookFloatMirageWindow : YukiBaseHooker() {

    /** 读取开关并按系统版本加载对应的后台运行实现；Android 17 起改用统一的 FloatHandleForeground。 */
    override fun onHook() {
        if (preferences(ModulePrefs).getBoolean("run_floating_window_tasks_in_foreground", false)) {
            if (getOSVersionCode >= 37) {
                loadHooker(FloatHandleForeground)
            } else {
                loadHooker(MultiAppFloatWindowBackRun)
                //后台保活（Game HangUp）从 ColorOS 15 起才有贴边最小化入口，C14 无此类
                if (getOSVersionCode >= 35) loadHooker(HangUpKeepAlive)
            }
        }
    }

    /**
     * 悬浮小窗任务保活（旧版）。
     * 记录进入小窗/分屏的任务，在任务最小化时改投到后台串流（mirage），并阻止该任务被退到后台。
     */
    object FloatWindowBackRun : YukiBaseHooker() {

        /** 宿主 Task 类名 */
        private val Task = "com.android.server.wm.Task"
        /** 宿主 ActivityTaskManagerService 类名 */
        private val ActivityTaskManagerService = "com.android.server.wm.ActivityTaskManagerService"
        /** 宿主 RootWindowContainer 类名 */
        private val RootWindowContainer = "com.android.server.wm.RootWindowContainer"

        /** 拦截小窗事件、最小化事件与退后台入口，维护当前任务并在最小化时接入后台串流。 */
        override fun onHook() {
            //当前被选中的小窗任务 ID 与其 Task 实例，由下方拦截回调更新
            var taskId: Int = -1
            var task: Any? = null

            //宿主在任务进入可调整大小的分屏 / 小窗状态时回调，借此记下 taskId 与对应 Task
            //Source FlexibleTaskController
            "com.android.server.wm.FlexibleTaskController".toClass().resolve().apply {
                firstMethod { name = "notifyFlexibleTaskEvent" }.hook {
                    before {
                        taskId = firstArg().get<Int>() ?: 0
                        //运行期回调内依赖查找改用 *OrNull，缺失时放行宿主并保留旧缓存
                        val mAtms = firstFieldOrNull { type = ActivityTaskManagerService }?.of(instance)?.get()
                            ?: run {
                                LogUtils.e(FLOAT_TAG, "notifyFlexibleTaskEvent", "mAtms field not found, skip")
                                return@before
                            }
                        val mRootWindowContainer = mAtms.asResolver().firstFieldOrNull {
                            type = RootWindowContainer;superclass()
                        }?.get() ?: run {
                            LogUtils.e(FLOAT_TAG, "notifyFlexibleTaskEvent", "mRootWindowContainer field not found, skip")
                            return@before
                        }
                        val anyTaskForId = mRootWindowContainer.asResolver().firstMethodOrNull {
                            name = "anyTaskForId"
                            parameterCount = 1
                        } ?: run {
                            LogUtils.e(FLOAT_TAG, "notifyFlexibleTaskEvent", "anyTaskForId not found, skip")
                            return@before
                        }
                        task = anyTaskForId.invoke(taskId) ?: return@before
                    }
                }
            }

            //宿主在悬浮球进入 / 任务最小化时回调，借此把挂起任务接到后台串流（mirage）上
            //Source OplusFlexibleDCSManager
            "com.android.server.wm.OplusFlexibleDCSManager".toClass().resolve().apply {
                //新版入口为 onFloatHandleEnter，旧版为 startMinimize，二者都缺失时跳过该 hook
                val minimizeMethod = firstMethodOrNull { name = "onFloatHandleEnter" }
                    ?: firstMethodOrNull { name = "startMinimize" }
                if (minimizeMethod == null) {
                    LogUtils.e(FLOAT_TAG, "onHook", "minimize entry not found, skip")
                    return@apply
                }
                minimizeMethod.hook {
                    after {
                        val info = firstArg().get() ?: return@after
                        val curTaskId = info.asResolver().firstFieldOrNull { name = "taskId" }
                            ?.get<Int>() ?: -1
                        val curUserId = info.asResolver().firstFieldOrNull { name = "userId" }
                            ?.get<Int>() ?: 0

                        //只处理当前记录的同一个任务
                        if (taskId != curTaskId) return@after
                        val currentTask = task ?: return@after

                        val getTaskInfo = currentTask.asResolver().firstMethodOrNull {
                            name = "getTaskInfo"
                            returnType = classOf<RunningTaskInfo>()
                        } ?: run {
                            LogUtils.e(FLOAT_TAG, "onMinimize", "getTaskInfo not found, skip")
                            return@after
                        }
                        val taskInfo = getTaskInfo.invoke<RunningTaskInfo>() ?: return@after

                        val baseIntent = taskInfo.asResolver().firstFieldOrNull {
                            type = Intent::class;superclass()
                        }?.get<Intent>() ?: run {
                            LogUtils.e(FLOAT_TAG, "onMinimize", "baseIntent field not found, skip")
                            return@after
                        }

                        baseIntent.putExtra("TASKINFO_UID", curUserId)

                        //把启动请求改投到 mirage 虚拟屏
                        startMirageWindow(baseIntent)
                    }
                }
            }

            //挂起期间拦下退后台，别让任务真的被移走
            //Source OplusMirageWindowManagerService
            "com.android.server.wm.OplusMirageWindowManagerService".toClass().resolve().apply {
                firstMethod { name = "moveTaskToBack" }.hook {
                    before {
                        val curTask = firstArg().get() ?: return@before
                        val mTaskId = curTask.asResolver().firstFieldOrNull { name = "mTaskId" }
                            ?.get<Int>() ?: run {
                            LogUtils.e(FLOAT_TAG, "moveTaskToBack", "mTaskId field not found, skip")
                            return@before
                        }
                        //任务未处于记录中的小窗状态时放行宿主
                        if (taskId == mTaskId) result = null
                    }
                }
            }
        }
    }

    /**
     * 多应用悬浮小窗后台运行（基于 mirage 虚拟屏）。
     * 拦截宿主把 Activity 启动到 mirage 虚拟屏的请求，在进入虚拟屏前补上启动选项，
     * 并在主线程用捕获到的 Intent 或 PendingIntent 重新发起启动。
     */
    object MultiAppFloatWindowBackRun : YukiBaseHooker() {

        /** 拦截虚拟屏启动入口，在主线程转发启动请求并通知 mirage 投屏成功。 */
        override fun onHook() {
            //宿主 ATMS 类名，用于按类型定位服务中的 ATMS 字段
            val activityTaskManagerService = "com.android.server.wm.ActivityTaskManagerService"
            //宿主“真实车机显示”场景的特殊 action，命中时不转发启动而只记录显示 ID
            val OPLUS_MIRAGE_CAR_DUMMY_ACTION = "android.intent.action.OPLUS_MIRAGE_CAR_DUMMY"

            //把启动请求改投到 mirage 虚拟屏上，实现多个应用同时后台运行
            //Source OplusMirageWindowManagerService
            "com.android.server.wm.OplusMirageWindowManagerService".toClass().resolve().apply {
                firstMethod { name = "startActivityToMirageDisplay" }.hook {
                    before {
                        val parcelable = firstArg().get<Parcelable>()
                        val displayId = arg(1).get<Int>() ?: 0
                        val startOptions = lastArg().get<Bundle>()

                        //取不到 ATMS 或 Context 时放行宿主原启动流程
                        val mAtms = firstFieldOrNull { type = activityTaskManagerService }?.of(instance)?.get()
                            ?: run {
                                LogUtils.e(FLOAT_TAG, "startActivityToMirageDisplay", "mAtms field not found, skip")
                                return@before
                            }
                        val context = mAtms.asResolver().firstFieldOrNull { type = Context::class }
                            ?.get<Context>() ?: run {
                            LogUtils.e(FLOAT_TAG, "startActivityToMirageDisplay", "Context field not found, skip")
                            return@before
                        }

                        //优先还原宿主传入的启动选项，fromBundle 缺失时退回空白选项
                        val options = startOptions?.let { bundle ->
                            ActivityOptions::class.resolve().firstMethodOrNull {
                                name = "fromBundle";parameters(Bundle::class)
                            }?.invoke<ActivityOptions>(bundle)
                        } ?: ActivityOptions.makeBasic()
                        options.setLaunchDisplayId(displayId)

                        Handler(Looper.getMainLooper()).post {
                            //主线程回调内任何异常都不能逃逸到宿主
                            runCatching {
                                //从参数解析出的启动 Intent 与 PendingIntent
                                var intent: Intent? = null
                                var pendingIntent: PendingIntent? = null

                                when (parcelable) {
                                    is Intent -> intent = parcelable
                                    is PendingIntent -> {
                                        pendingIntent = parcelable
                                        //运行期回调内改用 *OrNull 取 Intent，缺失时记录日志并跳过
                                        intent = pendingIntent.asResolver().firstMethodOrNull {
                                            name = "getIntent";emptyParameters()
                                        }?.invoke<Intent?>()
                                        if (intent == null) {
                                            LogUtils.e(
                                                FLOAT_TAG, "startActivityToMirageDisplay",
                                                "PendingIntent.getIntent not found, skip"
                                            )
                                        }
                                    }
                                }

                                if (intent != null) {
                                    if (intent.action != OPLUS_MIRAGE_CAR_DUMMY_ACTION) {
                                        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                        try {
                                            if (pendingIntent == null) {

                                                val uid = intent.getIntExtra("TASKINFO_UID", -1)
                                                //999 开头的 UID 属于隔离用户，需以对应用户身份启动
                                                if (uid > 0 && uid.toString().startsWith("999")) {
                                                    val userHandle =
                                                        UserHandle.getUserHandleForUid(uid)
                                                    val startAsUser = context.asResolver().firstMethodOrNull {
                                                        name = "startActivityAsUser"
                                                        parameters(
                                                            Intent::class, Bundle::class,
                                                            UserHandle::class
                                                        )
                                                    }
                                                    if (startAsUser == null) {
                                                        LogUtils.e(
                                                            FLOAT_TAG, "startActivityToMirageDisplay",
                                                            "startActivityAsUser not found, skip"
                                                        )
                                                        return@runCatching
                                                    }
                                                    startAsUser.invoke(intent, options.toBundle(), userHandle)
                                                } else {
                                                    context.startActivity(
                                                        intent, options.toBundle()
                                                    )
                                                }
                                            } else {
                                                pendingIntent.send(
                                                    null, 0, null, null,
                                                    null, null, options.toBundle()
                                                )
                                            }
                                        } catch (e: Exception) {
                                            //启动失败仅记录日志，继续执行后续通知
                                            LogUtils.e(
                                                FLOAT_TAG, "startActivityToMirageDisplay",
                                                "launch activity failed: " + e
                                            )
                                        }
                                    } else {
                                        //CAR DUMMY action：记录真实车机显示 ID
                                        firstFieldOrNull { name = "mRealCarDisplayId" }?.let {
                                            it.of(instance).set(displayId)
                                        } ?: LogUtils.e(
                                            FLOAT_TAG, "startActivityToMirageDisplay",
                                            "mRealCarDisplayId field not found, skip"
                                        )
                                    }
                                }
                                //通知 mirage 投屏成功；hostClassLoader 缺失时跳过通知
                                val loader = hostClassLoader
                                if (loader == null) {
                                    LogUtils.e(
                                        FLOAT_TAG, "startActivityToMirageDisplay",
                                        "hostClassLoader is null, skip cast notify"
                                    )
                                } else {
                                    OplusMirageDisplayManagerUtils(loader).apply {
                                        val ins = getInstance() ?: return@apply
                                        notifyCastSuccess(ins, displayId)
                                    }
                                }
                            }.onFailure { e ->
                                LogUtils.e(
                                    FLOAT_TAG, "startActivityToMirageDisplay",
                                    "main thread launch failed: " + e
                                )
                            }
                        }
                        result = null
                    }
                }
            }
        }
    }
}

/**
 * 后台保活（Game HangUp）
 *
 * 任务被最小化 / 从悬浮球挂起时，把它以「后台串流」模式
 * 拉起到 mirage 虚拟屏上，同时给任务打保活标记、临时压住悬浮球的删除，应用继续在后台运行；
 * 从悬浮球恢复任务时清掉挂起标记并释放虚拟屏。
 */
object HangUpKeepAlive : YukiBaseHooker() {

    /** 日志前缀，沿用挂起状态模块的 TAG */
    private const val TAG = MirageHangUpState.TAG
    /** Intent 中携带用户 ID 的 extra 键 */
    private const val TASKINFO_UID = "TASKINFO_UID"
    /** OplusFlexibleDCSManager 类名（贴边挂起入口） */
    private const val FLEXIBLE_DCS_MANAGER = "com.android.server.wm.OplusFlexibleDCSManager"
    /** OplusMirageWindowManagerService 类名（后台搬运与退后台拦截） */
    private const val MIRAGE_WINDOW_MANAGER_SERVICE =
        "com.android.server.wm.OplusMirageWindowManagerService"
    /** FloatHandleController 类名（悬浮球删除与恢复入口） */
    private const val FLOAT_HANDLE_CONTROLLER = "com.android.server.wm.FloatHandleController"
    /** OplusZoomStateManager 类名（C14 的贴边状态机） */
    private const val ZOOM_STATE_MANAGER = "com.android.server.wm.OplusZoomStateManager"
    /** OplusMirageDisplayManagerService 类名（虚拟屏释放自愈） */
    private const val MIRAGE_DISPLAY_MANAGER = "com.android.server.display.OplusMirageDisplayManagerService"
    /** OplusMirageKeepAlivePolicy 类名（从主屏最近任务恢复） */
    private const val MIRAGE_KEEP_ALIVE_POLICY = "com.android.server.wm.OplusMirageKeepAlivePolicy"
    /** AppGlobals 类名（system_server 中获取系统 Application） */
    private const val APP_GLOBALS = "android.app.AppGlobals"

    //zoom 状态机里「进入贴边态」的两个迁移值：ZOOM_TO_MINI / SUPER_MINI_TO_MINI
    /** zoom 状态机迁移值：进入 MINI（贴边）态 */
    private const val ZOOM_TO_MINI = 12
    /** zoom 状态机迁移值：从 SUPER_MINI 进入 MINI 态 */
    private const val SUPER_MINI_TO_MINI = 52
    /** 宿主实例上指向当前根任务的字段名 */
    private const val ROOT_TASK_FIELD = "mRootTask"

    //宿主先做完贴边/最小化转场才轮到我们搬运任务，搬早了转场结束会把刚搬走的任务重新收回主屏
    /** 最小化/贴边后延迟搬运到虚拟屏的时间（毫秒），等待宿主转场结束 */
    private const val MIRAGE_START_DELAY_MS = 400L
    //搬到虚拟屏的任务仍保持暂停态，稍后再补一次顶层活动恢复
    /** 搬到虚拟屏后延迟恢复顶层活动的时间（毫秒） */
    private const val MIRAGE_RESUME_DELAY_MS = 300L
    /** 恢复任务后延迟释放虚拟屏的时间（毫秒），等待宿主自行收尾 */
    private const val RESTORE_RELEASE_DELAY_MS = 1200L

    /** 主线程 Handler，用于延迟搬运任务、恢复任务与释放虚拟屏 */
    private val mainHandler by lazy { Handler(Looper.getMainLooper()) }

    /** 逐个安装各独立 hook 点；单个 hook 失败只记录日志，不影响其余 hook 点。 */
    override fun onHook() {
        runCatching { hookMinimize() }
            .onFailure { LogUtils.e(TAG, "onHook", "hook minimize failed: " + it) }
        runCatching { hookMoveTaskToBack() }
            .onFailure { LogUtils.e(TAG, "onHook", "hook moveTaskToBack failed: " + it) }
        runCatching { hookKeepFloatHandle() }
            .onFailure { LogUtils.e(TAG, "onHook", "hook keep float handle failed: " + it) }
        runCatching { hookReleaseOnRestore() }
            .onFailure { LogUtils.e(TAG, "onHook", "hook release on restore failed: " + it) }
        runCatching { hookZoomState() }
            .onFailure { LogUtils.e(TAG, "onHook", "hook zoom state failed: " + it) }
        runCatching { hookSelfHeal() }
            .onFailure { LogUtils.e(TAG, "onHook", "hook self heal failed: " + it) }
    }

    /** 自愈：宿主释放虚拟屏或把任务搬回主屏后清理残留挂起态，避免同一任务再次贴边时被误判为仍在挂起。 */
    private fun hookSelfHeal() {
        //Source MIRAGE_DISPLAY_MANAGER
        MIRAGE_DISPLAY_MANAGER.toClass().resolve().apply {
            firstMethodOrNull { name = "releaseVirtualDisplayDevice";parameterCount = 1 }?.intercept {
                val result = proceed()
                //虚拟屏释放后的清理属于增强逻辑，失败只记录日志
                runCatching {
                    val displayId = firstArg() as? Int ?: return@runCatching
                    MirageHangUpState.markDisplayReleased(displayId)
                    val cleared = MirageHangUpState.onDisplayReleased(displayId)
                    if (cleared > 0) LogUtils.d(TAG, "hookSelfHeal", "display $displayId released, cleared $cleared task(s)")
                }.onFailure { LogUtils.e(TAG, "hookSelfHeal", "clear released display failed: " + it) }
                result
            }
            LogUtils.d(TAG, "hookSelfHeal", "hooked display release")
        }
        //Source MIRAGE_WINDOW_MANAGER_SERVICE
        MIRAGE_WINDOW_MANAGER_SERVICE.toClass().resolve().apply {
            firstMethodOrNull { name = "moveStacksToDefaultDisplay" }?.intercept {
                val result = proceed()
                //任务被搬回主屏后清理挂起态
                runCatching {
                    val cleared = MirageHangUpState.onStacksMovedBack()
                    if (cleared > 0) LogUtils.d(TAG, "hookSelfHeal", "stacks moved back, cleared $cleared task(s)")
                }.onFailure { LogUtils.e(TAG, "hookSelfHeal", "clear moved back stacks failed: " + it) }
                result
            }
        }
        //Source MIRAGE_KEEP_ALIVE_POLICY
        MIRAGE_KEEP_ALIVE_POLICY.toClass().resolve().apply {
            firstMethodOrNull { name = "onStartFromPrimaryScreenRecents" }?.intercept {
                val result = proceed()
                //从主屏入口恢复任务时结束挂起态
                runCatching { onRestoreFromPrimary(args) }
                    .onFailure { LogUtils.e(TAG, "hookSelfHeal", "handle restore from primary failed: " + it) }
                result
            }
        }
    }

    /** 主屏入口（最近任务）把挂起中的任务拉回来时清除挂起态并释放其虚拟屏。 */
    private fun onRestoreFromPrimary(args: List<Any?>) {
        val taskId = MirageHangUpState.taskIdFromArgs(args)
        if (taskId < 0 || !MirageHangUpState.isHangUp(taskId)) return
        LogUtils.d(TAG, "onRestoreFromPrimary", "restore task $taskId from primary screen")
        releaseAfterRestore(MirageHangUpState.clearHangUp(taskId))
    }

    /** 挂起入口：拦截 startMinimize（旧版兜底 onFloatHandleEnter），放行原生流程后把任务搬到虚拟屏。 */
    private fun hookMinimize() {
        //Source FLEXIBLE_DCS_MANAGER
        FLEXIBLE_DCS_MANAGER.toClass().resolve().apply {
            //startMinimize 是实测入口，onFloatHandleEnter 只是同族兜底
            val method = firstMethodOrNull { name = "startMinimize" }
                ?: firstMethodOrNull { name = "onFloatHandleEnter" }
            if (method == null) {
                LogUtils.w(TAG, "hookMinimize", "startMinimize not found")
                return
            }
            method.intercept {
                //先放行原生挂起流程，成功后再把它接到后台串流上
                val result = proceed()
                runCatching { onTaskMinimized(args) }
                    .onFailure { LogUtils.e(TAG, "hookMinimize", "handle minimize failed: " + it) }
                result
            }
            LogUtils.d(TAG, "hookMinimize", "hooked startMinimize")
        }
    }

    /** C14 专用兜底：拦截 zoom 状态机进入贴边态的迁移，从实例的 mRootTask 取任务并挂起。 */
    private fun hookZoomState() {
        //C15+ 有 startMinimize，C13- 走 SystemUI 的 zoom 状态机（那边已验证可用），这条只给 C14 兜底；
        //C13 上同一个类也存在，但那条链路已验证能用，不在这里重复挂
        if (getOSVersionCode != 34) return
        //Source ZOOM_STATE_MANAGER
        ZOOM_STATE_MANAGER.toClass().resolve().apply {
            val methods = listOfNotNull(
                firstMethodOrNull { name = "onZoomEnter";parameterCount = 4 },
                firstMethodOrNull { name = "enterZoom";parameterCount = 5 },
            )
            if (methods.isEmpty()) {
                LogUtils.w(TAG, "hookZoomState", "zoom enter not found")
                return
            }
            methods.forEach { method ->
                method.intercept {
                    //先放行原生缩放流程，状态落定后任务才挂在实例上
                    val result = proceed()
                    runCatching { onZoomStateEntered(instance, args) }
                        .onFailure { LogUtils.e(TAG, "hookZoomState", "handle zoom enter failed: " + it) }
                    result
                }
            }
            LogUtils.d(TAG, "hookZoomState", "hooked zoom state " + methods.size)
        }
    }

    /** 处理 zoom 状态迁移：仅 MINI 相关迁移才从实例取 mRootTask 并挂起任务。 */
    private fun onZoomStateEntered(instance: Any?, args: List<Any?>) {
        val state = args.getOrNull(0) as? Int ?: return
        if (state != ZOOM_TO_MINI && state != SUPER_MINI_TO_MINI) return
        //字段缺失时放弃挂起，避免把非任务对象当成 Task 处理
        val task = (instance ?: return).asResolver()
            .firstFieldOrNull { name = ROOT_TASK_FIELD;superclass() }
            ?.get<Any?>()
        if (!MirageHangUpState.isTask(task)) {
            LogUtils.d(TAG, "onZoomStateEntered", "zoom state=$state without task, skip")
            return
        }
        LogUtils.d(TAG, "onZoomStateEntered", "zoom state=$state taskId=" + MirageHangUpState.taskIdOf(task))
        hangUpTask(task, null, args, "zoom state=$state")
    }

    /** 拦截挂起任务的退后台请求；命中挂起任务时置空结果跳过原方法。 */
    private fun hookMoveTaskToBack() {
        //Source MIRAGE_WINDOW_MANAGER_SERVICE
        MIRAGE_WINDOW_MANAGER_SERVICE.toClass().resolve().apply {
            firstMethodOrNull { name = "moveTaskToBack" }?.intercept {
                //挂起状态查询失败时按未挂起处理，放行宿主
                val hangUp = runCatching {
                    MirageHangUpState.isHangUp(MirageHangUpState.taskIdOf(firstArg()))
                }.onFailure { LogUtils.e(TAG, "hookMoveTaskToBack", "check hang up failed: " + it) }
                    .getOrDefault(false)
                if (!hangUp) return@intercept proceed()
                runCatching {
                    LogUtils.d(
                        TAG, "hookMoveTaskToBack",
                        "block moveTaskToBack taskId=" + MirageHangUpState.currentTaskId()
                    )
                }.onFailure { LogUtils.e(TAG, "hookMoveTaskToBack", "log failed: " + it) }
                //置空结果让这次退后台不生效（原方法无返回值）
                null
            }
        }
    }

    /** 拦截悬浮球删除入口：挂起保留窗口内压住 removeFloatHandle / isNeedRemoveFloat。 */
    private fun hookKeepFloatHandle() {
        //Source FLOAT_HANDLE_CONTROLLER
        FLOAT_HANDLE_CONTROLLER.toClass().resolve().apply {
            firstMethodOrNull { name = "removeFloatHandle" }?.intercept {
                //判定失败时按不保留处理，放行宿主
                val keep = runCatching { MirageHangUpState.shouldKeepFloat(args) }
                    .onFailure { LogUtils.e(TAG, "hookKeepFloatHandle", "shouldKeepFloat failed: " + it) }
                    .getOrDefault(false)
                if (!keep) return@intercept proceed()
                runCatching { LogUtils.d(TAG, "hookKeepFloatHandle", "keep float handle") }
                    .onFailure { LogUtils.e(TAG, "hookKeepFloatHandle", "log failed: " + it) }
                null
            }
            firstMethodOrNull { name = "isNeedRemoveFloat" }?.intercept {
                val keep = runCatching { MirageHangUpState.shouldKeepFloat(args) }
                    .onFailure { LogUtils.e(TAG, "hookKeepFloatHandle", "shouldKeepFloat failed: " + it) }
                    .getOrDefault(false)
                if (!keep) return@intercept proceed()
                //C15+ 该方法返回 void，置空结果即跳过原方法
                null
            }
        }
    }

    /** 拦截悬浮小窗恢复入口：清除挂起标记，先放行宿主恢复流程，再延迟释放虚拟屏。 */
    private fun hookReleaseOnRestore() {
        //Source FLOAT_HANDLE_CONTROLLER
        FLOAT_HANDLE_CONTROLLER.toClass().resolve().apply {
            firstMethodOrNull { name = "startActivityByFloatInfo" }?.intercept {
                //读取/清理状态失败只记录日志并继续放行宿主
                val taskId = runCatching { MirageHangUpState.taskIdFromArgs(args) }
                    .onFailure { LogUtils.e(TAG, "hookReleaseOnRestore", "read taskId failed: " + it) }
                    .getOrDefault(-1)
                val displayId = runCatching { MirageHangUpState.clearHangUp(taskId) }
                    .onFailure { LogUtils.e(TAG, "hookReleaseOnRestore", "clear hang up failed: " + it) }
                    .getOrDefault(-1)
                if (taskId >= 0) LogUtils.d(TAG, "hookReleaseOnRestore", "restore from float info taskId=$taskId displayId=$displayId")
                //先放行宿主的恢复流程：任务还挂在虚拟屏上时释放它，会把任务连同小窗一起带走
                val result = proceed()
                runCatching { releaseAfterRestore(displayId) }
                    .onFailure { LogUtils.e(TAG, "hookReleaseOnRestore", "release after restore failed: " + it) }
                result
            }
            firstMethodOrNull { name = "removeFloatHandleInner" }?.intercept {
                //保留窗口内先压住删除，窗口过了同一入口负责释放虚拟屏
                val keep = runCatching { MirageHangUpState.shouldKeepFloat(args) }
                    .onFailure { LogUtils.e(TAG, "hookReleaseOnRestore", "shouldKeepFloat failed: " + it) }
                    .getOrDefault(false)
                if (keep) {
                    LogUtils.d(TAG, "hookReleaseOnRestore", "keep float handle inner")
                    return@intercept null
                }
                val result = proceed()
                runCatching {
                    val displayId = MirageHangUpState.takeDisplay(MirageHangUpState.taskIdFromArgs(args))
                    if (displayId > 0) LogUtils.d(TAG, "hookReleaseOnRestore", "float handle inner removed, take displayId=$displayId")
                    releaseAfterRestore(displayId)
                }.onFailure { LogUtils.e(TAG, "hookReleaseOnRestore", "removeFloatHandleInner post failed: " + it) }
                result
            }
        }
    }

    /** 延迟确认宿主是否已自行释放虚拟屏；仍未释放时由模块兜底释放，避免重复释放。 */
    private fun releaseAfterRestore(displayId: Int) {
        if (displayId <= 0) return
        mainHandler.postDelayed({
            //Handler 回调内的异常不能逃逸到主线程
            runCatching {
                if (MirageHangUpState.wasDisplayReleased(displayId)) {
                    LogUtils.d(TAG, "releaseAfterRestore", "display $displayId released by host, skip")
                    return@runCatching
                }
                LogUtils.d(TAG, "releaseAfterRestore", "release leftover mirage displayId=$displayId")
                MirageHangUpUtils.releaseMirage(hostClassLoader, displayId)
            }.onFailure { LogUtils.e(TAG, "releaseAfterRestore", "release display $displayId failed: " + it) }
        }, RESTORE_RELEASE_DELAY_MS)
    }

    /** 最小化回调处理：优先从参数里找 Task，找不到时再从贴边信息对象里取信息后挂起。 */
    private fun onTaskMinimized(args: List<Any?>) {
        //C16+ 的参数里直接带 Task；C15 的两参 startMinimize 只有贴边信息对象
        val task = MirageHangUpState.findTask(args)
        val info = if (task == null) MirageHangUpState.findMinimizeInfo(args) else null
        hangUpTask(task, info, args, "minimize")
    }

    /**
     * 记录挂起状态并延迟把任务搬到 mirage 虚拟屏。
     * taskId 无效、任务已在挂起中或取不到启动 Intent 时直接跳过。
     */
    private fun hangUpTask(task: Any?, info: Any?, args: List<Any?>, source: String) {
        val taskId = if (task != null) {
            MirageHangUpState.taskIdOf(task)
        } else {
            MirageHangUpState.taskIdOf(info)
        }
        if (taskId < 0) {
            LogUtils.e(TAG, "hangUpTask", "task id not found, skip hang up ($source)")
            return
        }
        //已记录过虚拟屏说明该任务已在挂起中，避免重复搬运
        if (MirageHangUpState.displayOf(taskId) > 0) {
            LogUtils.d(TAG, "hangUpTask", "task $taskId already hanging up")
            return
        }
        if (!MirageHangUpState.shouldHandleMinimize(taskId)) return
        val baseIntent = if (task != null) {
            baseIntentOf(task)
        } else {
            launchIntentOf(MirageHangUpState.pkgNameOf(info))
        }
        if (baseIntent == null) {
            LogUtils.e(TAG, "hangUpTask", "base intent null, skip hang up taskId=$taskId")
            return
        }
        val userId = MirageHangUpState.userIdOf(task ?: info, args)
        if (userId >= 0) baseIntent.putExtra(TASKINFO_UID, userId)
        MirageHangUpState.markHangUp(taskId)
        MirageHangUpState.armKeepFloat()
        val lively = MirageHangUpUtils.keepTaskLively(task)
        //延迟搬运：等宿主完成贴边转场后再启动虚拟屏
        mainHandler.postDelayed({
            runCatching { startMirage(taskId, task, baseIntent, userId, lively, source) }
                .onFailure { LogUtils.e(TAG, "hangUpTask", "start mirage for task $taskId failed: " + it) }
        }, MIRAGE_START_DELAY_MS)
    }

    /** 启动 mirage 虚拟屏并记录任务与虚拟屏的对应关系，随后延迟恢复任务顶层活动。 */
    private fun startMirage(
        taskId: Int,
        task: Any?,
        baseIntent: Intent,
        userId: Int,
        lively: Boolean,
        source: String,
    ) {
        runCatching {
            val displayId = MirageHangUpUtils.startMirageWindow(baseIntent)
            MirageHangUpState.attachDisplay(taskId, displayId)
            LogUtils.d(
                TAG, "startMirage",
                "hang up taskId=$taskId userId=$userId displayId=$displayId lively=$lively ($source)"
            )
            if (displayId <= 0 || task == null) return@runCatching
            //虚拟屏创建成功后再延迟恢复任务
            mainHandler.postDelayed({
                runCatching { resumeTask(taskId, task) }
                    .onFailure { LogUtils.e(TAG, "startMirage", "resume task $taskId failed: " + it) }
            }, MIRAGE_RESUME_DELAY_MS)
        }.onFailure { LogUtils.e(TAG, "startMirage", "start mirage for task $taskId failed: " + it) }
    }

    /** 补一次任务恢复：调用任务实例的 resumeTopActivityUncheckedLocked，失败只记录日志。 */
    private fun resumeTask(taskId: Int, task: Any) {
        runCatching {
            val resumed = task.asResolver()
                .firstMethodOrNull { name = "resumeTopActivityUncheckedLocked";emptyParameters() }
                ?.invoke<Boolean>() ?: false
            LogUtils.d(TAG, "resumeTask", "resume taskId=$taskId result=$resumed")
        }.onFailure { LogUtils.e(TAG, "resumeTask", "resume task $taskId failed: " + it) }
    }

    /** 经 AppGlobals 获取系统 Application 并查询启动 Intent；包名为空或查询失败时返回 null。 */
    private fun launchIntentOf(pkgName: String?): Intent? {
        if (pkgName.isNullOrEmpty()) return null
        return runCatching {
            //Source APP_GLOBALS
            val application = APP_GLOBALS.toClass().resolve()
                .firstMethodOrNull { name = "getInitialApplication";emptyParameters() }
                ?.invoke<Context>() ?: return@runCatching null
            application.packageManager.getLaunchIntentForPackage(pkgName)
        }.getOrElse {
            LogUtils.e(TAG, "launchIntentOf", "resolve launch intent failed for $pkgName: " + it)
            null
        }
    }

    /** 从任务实例的 TaskInfo 中读取 baseIntent 并复制一份，字段缺失时返回 null。 */
    private fun baseIntentOf(task: Any): Intent? = runCatching {
        val taskInfo = task.asResolver()
            .firstMethodOrNull { name = "getTaskInfo";emptyParameters() }
            ?.invoke<Any?>() ?: return@runCatching null
        taskInfo.asResolver().firstFieldOrNull { type = Intent::class;superclass() }
            ?.get<Intent>()?.let { Intent(it) }
    }.getOrNull()
}

/**
 * 悬浮小窗任务前台化（Android 17 / ColorOS 17 起）。
 * 运行在 system_server：当任务仍在宿主的悬浮小窗列表中时，拦截其 startPausing 与
 * PAUSED/STOPPING/STOPPED 状态设置，使悬浮小窗对应的任务继续在前台运行。
 */
object FloatHandleForeground : YukiBaseHooker() {

    /** 逐个安装 TaskFragment 与 ActivityRecord 两处独立拦截点，单点缺失只记日志。 */
    override fun onHook() {
        val taskFragment = "com.android.server.wm.TaskFragment".toClassOrNull()?.resolve()
        val startPausing = taskFragment?.firstMethodOrNull { name = "startPausing";parameterCount = 5 }
        if (startPausing != null) {
            //Source TaskFragment.startPausing
            startPausing.hook {
                before {
                    //arg(2) 为待暂停的 ActivityRecord，取不到其 task 时放行宿主
                    val task = arg(2).get<Any?>()?.asResolver()
                        ?.firstFieldOrNull { name = "task" }?.get<Any?>() ?: return@before
                    val taskId = runCatching { MirageHangUpState.taskIdOf(task) }.getOrDefault(-1)
                    if (taskId < 0) return@before
                    //查询是否仍在小窗列表，查询失败按 false 处理并放行
                    val floating = runCatching { isInFloatingList(taskId) }.getOrDefault(false)
                    if (floating) result = false
                }
            }
        } else {
            LogUtils.e(FLOAT_TAG, "onHook", "TaskFragment.startPausing not found, skip")
        }

        val activityRecord = "com.android.server.wm.ActivityRecord".toClassOrNull()?.resolve()
        val setState = activityRecord?.firstMethodOrNull { name = "setState";parameterCount = 2 }
        if (setState != null) {
            //Source ActivityRecord.setState
            setState.hook {
                before {
                    val task = instance.asResolver()
                        .firstFieldOrNull { name = "task" }?.get<Any?>() ?: return@before
                    val taskId = runCatching { MirageHangUpState.taskIdOf(task) }.getOrDefault(-1)
                    if (taskId < 0) return@before
                    //仅暂停/停止相关状态需要拦截，其它状态交给宿主
                    when ((firstArg().get<Any?>() as? Enum<*>)?.name) {
                        "PAUSED", "STOPPING", "STOPPED" -> {
                            val floating = runCatching { isInFloatingList(taskId) }.getOrDefault(false)
                            //跳过原方法，避免悬浮小窗任务进入暂停/停止状态
                            if (floating) result = null
                        }
                    }
                }
            }
        } else {
            LogUtils.e(FLOAT_TAG, "onHook", "ActivityRecord.setState not found, skip")
        }

        val addToStopping = activityRecord?.firstMethodOrNull { name = "addToStopping";parameterCount = 2 }
        if (addToStopping != null) {
            //Source ActivityRecord.addToStopping
            addToStopping.hook {
                before {
                    val task = instance.asResolver()
                        .firstFieldOrNull { name = "task" }?.get<Any?>() ?: return@before
                    val taskId = runCatching { MirageHangUpState.taskIdOf(task) }.getOrDefault(-1)
                    if (taskId < 0) return@before
                    val floating = runCatching { isInFloatingList(taskId) }.getOrDefault(false)
                    //跳过原方法，不让悬浮小窗任务被加入 stopping 列表
                    if (floating) result = null
                }
            }
        } else {
            LogUtils.e(FLOAT_TAG, "onHook", "ActivityRecord.addToStopping not found, skip")
        }
    }

    /**
     * 查询指定任务是否仍在宿主的悬浮小窗列表中。
     * 宿主类或方法缺失、调用失败时返回 false，由调用方按普通任务处理。
     */
    private fun isInFloatingList(taskId: Int): Boolean {
        val controllerClass = "com.android.server.wm.FloatHandleController".toClassOrNull()
            ?: run {
                LogUtils.e(FLOAT_TAG, "isInFloatingList", "FloatHandleController not found")
                return false
            }
        val controller = controllerClass.resolve().firstMethodOrNull {
            name = "getInstance";emptyParameters()
        }?.invoke<Any?>() ?: return false
        val isInFloatingList = controller.asResolver().firstMethodOrNull {
            name = "isInFloatingList";parameterCount = 1
        } ?: run {
            LogUtils.e(FLOAT_TAG, "isInFloatingList", "isInFloatingList not found")
            return false
        }
        return isInFloatingList.invoke<Boolean>(taskId) == true
    }
}