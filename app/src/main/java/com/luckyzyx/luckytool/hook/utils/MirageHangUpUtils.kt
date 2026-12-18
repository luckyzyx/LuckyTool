package com.luckyzyx.luckytool.hook.utils

import android.content.Intent
import android.os.SystemClock
import com.highcapable.kavaref.KavaRef.Companion.asResolver
import com.luckyzyx.luckytool.utils.LogUtils
import com.oplus.miragewindow.OplusMirageOptions
import com.oplus.miragewindow.OplusMirageWindowManager
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger

/**
 * 后台挂起（Game HangUp）状态机
 *
 * 任务被最小化时记录 taskId 与后台串流（mirage）displayId，
 * 之后靠 taskId 判定"这个任务正处于挂起中"，用于阻止 moveTaskToBack、临时压住悬浮球删除、
 * 以及恢复时释放虚拟屏。这里只维护状态与判定，不装任何 hook。
 */
object MirageHangUpState {

    /** 挂起流程日志的 TAG 前缀 */
    const val TAG = "MirageHangUp"

    /** 悬浮球删除拦截窗口（毫秒）：任务最小化后系统会立刻删掉悬浮球，这段时间压住删除等 mirage 起来 */
    const val KEEP_FLOAT_MS = 2800L

    /** 同一任务在该窗口内的重复最小化回调直接忽略的去重时长（毫秒） */
    const val MINIMIZE_DEDUPE_MS = 3000L

    /** 窗口管理器中的 Task 类名，用于从 hook 参数里识别任务对象 */
    private const val TASK_CLASS = "com.android.server.wm.Task"

    /** 悬浮球界面持有的信息类名片段，C16 的删除回调通过它携带 taskId */
    private const val FLOAT_HANDLE_INFO = "FloatHandleInfo"

    /** C15 的贴边最小化只给这个信息对象（两参 startMinimize），参数里没有 Task，这里存其类名片段 */
    private const val ZOOM_TASK_INFO = "ZoomTaskInfo"

    /** 任务 id 的候选字段名，按顺序尝试读取以兼容不同版本的 Task/信息对象 */
    private val TASK_ID_FIELDS = arrayOf("mTaskId", "taskId")

    /** 用户 id 的候选字段名，按顺序尝试读取 */
    private val USER_ID_FIELDS = arrayOf("userId", "mUserId", "uid")

    /** 包名的候选字段名，贴边信息对象里用它构造启动 Intent */
    private val PKG_NAME_FIELDS = arrayOf("pkgName", "mPkgName", "packageName")

    /** 当前处于后台挂起状态的任务 id，-1 表示没有挂起任务；只保留最近一次挂起的任务 */
    private val hangUpTaskId = AtomicInteger(-1)

    /** 挂起任务 id 到后台串流虚拟屏 displayId 的映射，恢复或释放时取走并移除 */
    private val mirageDisplays = ConcurrentHashMap<Int, Int>()

    /** 各任务最近一次被处理的最小化时间（uptimeMillis），用于 shouldHandleMinimize 去重 */
    private val minimizeAt = ConcurrentHashMap<Int, Long>()

    /** 宿主已释放过的虚拟屏 id 集合，恢复路径据此跳过重复释放 */
    private val releasedDisplays = ConcurrentHashMap.newKeySet<Int>()

    /** 悬浮球删除拦截窗口的截止时间（uptimeMillis），0 表示窗口未开启 */
    @Volatile
    private var keepFloatUntil = 0L

    /** 返回当前挂起任务的 taskId，-1 表示当前没有任务处于挂起态。 */
    fun currentTaskId(): Int = hangUpTaskId.get()

    /** 判断 [taskId] 是否为当前挂起任务；非法 id 一律返回 false。 */
    fun isHangUp(taskId: Int): Boolean = taskId >= 0 && hangUpTaskId.get() == taskId

    /** 最小化去重，true 表示这次回调需要处理 */
    fun shouldHandleMinimize(taskId: Int): Boolean {
        if (taskId < 0) return false
        val now = SystemClock.uptimeMillis()
        val last = minimizeAt[taskId]
        //窗口内重复回调直接丢弃，避免同一次最小化被多次搬运
        if (last != null && now - last < MINIMIZE_DEDUPE_MS) return false
        minimizeAt[taskId] = now
        return true
    }

    /** 把 [taskId] 标记为当前挂起任务，后续销毁/移动任务的判定都以它为准。 */
    fun markHangUp(taskId: Int) {
        hangUpTaskId.set(taskId)
    }

    /** 记录挂起任务对应的后台串流虚拟屏 displayId；非法 taskId 或 displayId 直接忽略。 */
    fun attachDisplay(taskId: Int, displayId: Int) {
        if (taskId >= 0 && displayId > 0) mirageDisplays[taskId] = displayId
    }

    /** 返回挂起任务对应的虚拟屏 displayId，未记录时返回 0。 */
    fun displayOf(taskId: Int): Int = mirageDisplays[taskId] ?: 0

    /** 开启悬浮球删除拦截窗口，从现在起在 KEEP_FLOAT_MS 内压住挂起任务的悬浮球删除。 */
    fun armKeepFloat() {
        keepFloatUntil = SystemClock.uptimeMillis() + KEEP_FLOAT_MS
    }

    /** 清掉挂起标记并返回需要释放的 displayId，0 表示无需释放 */
    fun clearHangUp(taskId: Int): Int {
        if (taskId < 0 || hangUpTaskId.get() != taskId) return 0
        hangUpTaskId.set(-1)
        keepFloatUntil = 0L
        return mirageDisplays.remove(taskId) ?: 0
    }

    /** 只取走 displayId 映射，0 表示无需释放 */
    fun takeDisplay(taskId: Int): Int =
        if (taskId < 0) 0 else mirageDisplays.remove(taskId) ?: 0

    /** 记下宿主已经释放过的虚拟屏，恢复路径据此跳过重复释放 */
    fun markDisplayReleased(displayId: Int) {
        if (displayId > 0) releasedDisplays.add(displayId)
    }

    /** 宿主是否已经释放过这个虚拟屏 */
    fun wasDisplayReleased(displayId: Int): Boolean = displayId > 0 && releasedDisplays.contains(displayId)

    /** 宿主释放虚拟屏后清掉挂在它上面的任务状态，返回清掉的任务数 */
    fun onDisplayReleased(displayId: Int): Int {
        if (displayId <= 0) return 0
        val tasks = mirageDisplays.filterValues { it == displayId }.keys.toList()
        tasks.forEach { mirageDisplays.remove(it) }
        //被释放的虚拟屏上正好挂着当前挂起任务时，同时结束挂起态与拦截窗口
        if (hangUpTaskId.get() in tasks) {
            hangUpTaskId.set(-1)
            keepFloatUntil = 0L
        }
        return tasks.size
    }

    /** 宿主把虚拟屏上的任务全部搬回主屏后挂起态已结束，返回清掉的任务数 */
    fun onStacksMovedBack(): Int {
        val count = mirageDisplays.size
        mirageDisplays.clear()
        hangUpTaskId.set(-1)
        keepFloatUntil = 0L
        return count
    }

    /** 悬浮球保留窗口内命中挂起任务，true 表示需要压住这次删除 */
    fun shouldKeepFloat(args: List<Any?>?): Boolean {
        if (SystemClock.uptimeMillis() > keepFloatUntil) return false
        val taskId = currentTaskId()
        if (taskId < 0 || args == null) return false
        return args.any { matchesTask(it, taskId) }
    }

    /** 是否是窗口管理器里的 Task 实例 */
    fun isTask(obj: Any?): Boolean = obj != null && obj.javaClass.name == TASK_CLASS

    /** 从参数里找 com.android.server.wm.Task 实例 */
    fun findTask(args: Iterable<Any?>?): Any? {
        args?.forEach { arg ->
            if (arg?.javaClass?.name == TASK_CLASS) return arg
        }
        return null
    }

    /** 从参数里找贴边信息对象（只有它时才没有 Task 可用） */
    fun findMinimizeInfo(args: Iterable<Any?>?): Any? {
        args?.forEach { arg ->
            if (arg != null && arg.javaClass.name.contains(ZOOM_TASK_INFO)) return arg
        }
        return null
    }

    /** 读信息对象里的包名，没有 Task 时用它构造启动 Intent */
    fun pkgNameOf(obj: Any?): String? {
        if (obj == null) return null
        PKG_NAME_FIELDS.forEach { fieldName ->
            //字段名随版本不同，读取失败时换下一个候选，不让异常冒到宿主回调
            val value = runCatching {
                obj.asResolver().firstFieldOrNull { name = fieldName;superclass() }?.get<String>()
            }.getOrNull()
            if (!value.isNullOrEmpty()) return value
        }
        return null
    }

    /** 判断类名是否属于可能携带任务 id 的对象，避免误读其它类的同名字段 */
    private fun isTaskCarrier(className: String): Boolean =
        className == TASK_CLASS || className.contains(FLOAT_HANDLE_INFO) ||
                className.contains(ZOOM_TASK_INFO)

    /** 从参数里取任务 id（Task#mTaskId 或 FloatHandleInfo#taskId） */
    fun taskIdFromArgs(args: Iterable<Any?>?): Int {
        args?.forEach { arg ->
            val taskId = taskIdOf(arg)
            if (taskId >= 0) return taskId
        }
        return -1
    }

    /** 读任务 id，只认 Task、FloatHandleInfo 与贴边信息对象，避免误读其它对象的同名字段 */
    fun taskIdOf(obj: Any?): Int {
        if (obj == null) return -1
        if (!isTaskCarrier(obj.javaClass.name)) return -1
        TASK_ID_FIELDS.forEach { fieldName ->
            //候选字段名逐个尝试，字段缺失或类型不符时继续尝试下一个
            val value = runCatching {
                obj.asResolver().firstFieldOrNull {
                    name = fieldName;superclass()
                }?.get<Int>()
            }.getOrNull()
            if (value != null) return value
        }
        return -1
    }

    /** 取任务所属用户 id（后台串流的 TASKINFO_UID 用它拼 userId） */
    fun userIdOf(task: Any?, args: Iterable<Any?>?): Int {
        //优先从 hook 参数里的对象读取，参数里没有时再读取 Task 本身
        args?.forEach { arg ->
            readUserId(arg)?.let { return it }
        }
        return readUserId(task) ?: 0
    }

    /** 读取对象的用户 id，只接受非负值；读取失败返回 null 供调用方尝试下一个候选 */
    private fun readUserId(obj: Any?): Int? {
        if (obj == null) return null
        USER_ID_FIELDS.forEach { fieldName ->
            val value = runCatching {
                obj.asResolver().firstFieldOrNull {
                    name = fieldName;superclass()
                }?.get<Int>()
            }.getOrNull()
            if (value != null && value >= 0) return value
        }
        return null
    }

    /** 判断单个参数是否对应挂起任务：整数直接比较 taskId，任务载体对象比较其 taskId 字段。 */
    private fun matchesTask(obj: Any?, taskId: Int): Boolean {
        if (obj == null) return false
        if (obj is Int) return obj == taskId
        if (isTaskCarrier(obj.javaClass.name)) return taskIdOf(obj) == taskId
        return false
    }
}

/**
 * 后台挂起（mirage 后台串流）原语
 *
 * 与状态机分离：这里只管调得通还是调不通，状态由 [MirageHangUpState] 维护，
 * 在哪个 hook 点调用由 HookFloatMirageWindow 决定。
 */
object MirageHangUpUtils {

    /** 任务保活标记的候选方法名列表：各 ROM 只实现其中几个，逐个尝试可按参数形态匹配的标记 */
    private val LIVELY_FLAGS = arrayOf(
        "setLively",
        "setMaintainTaskState",
        "setSceenOffPlay",
        "setSkipMoveTaskToBack",
        "setIgnoreHiddenFlag",
        "setInsensibleFlag",
        "dontPauseAfterQActivityIfNeed"
    )

    /** 以后台串流模式拉起，返回 displayId，0 表示失败 */
    fun startMirageWindow(intent: Intent?): Int = runCatching {
        val options = OplusMirageOptions.makeBackgroundStreamModeOptions().toBundle()
        OplusMirageWindowManager.getInstance().startMirageWindowMode(intent, options)
    }.getOrElse {
        //启动失败时回收异常并返回 0，调用方据此跳过后续搬运
        LogUtils.e(MirageHangUpState.TAG, "startMirageWindow", "start mirage window failed: " + it)
        0
    }

    /** 给任务打保活标记：getWrapper -> getExtImpl -> 逐个试标记（按参数形态适配），返回是否有任一标记成功 */
    fun keepTaskLively(task: Any?, enabled: Boolean = true): Boolean {
        if (task == null) return false
        val ext = runCatching {
            //Task 可能被包装成 wrapper，再经 getExtImpl 取扩展实现；任一层取不到时退回上一层
            val wrapper = task.asResolver()
                .firstMethodOrNull { name = "getWrapper";emptyParameters() }
                ?.invoke<Any?>() ?: task
            wrapper.asResolver()
                .firstMethodOrNull { name = "getExtImpl";emptyParameters() }
                ?.invoke<Any?>() ?: wrapper
        }.getOrElse {
            LogUtils.e(MirageHangUpState.TAG, "keepTaskLively", "get task ext failed: " + it)
            return false
        }
        val applied = ArrayList<String>(LIVELY_FLAGS.size)
        LIVELY_FLAGS.forEach { methodName ->
            if (invokeLivelyFlag(ext, methodName, task, enabled)) applied += methodName
        }
        if (applied.isNotEmpty()) {
            LogUtils.d(MirageHangUpState.TAG, "keepTaskLively", "lively " + applied.joinToString("/"))
        }
        return applied.isNotEmpty()
    }

    /**
     * 在扩展对象 [ext] 上按 boolean、int、Task 三种参数形态依次查找并调用同名标记方法：
     * 同名标记在各 ROM 上的参数形态不同（boolean 开关、int 标记位或直接传 Task），
     * 逐个形态试一次，命中的形态才真正调用；调用过程全部捕获异常，返回是否成功调用过。
     */
    private fun invokeLivelyFlag(ext: Any, methodName: String, task: Any, enabled: Boolean): Boolean {
        val booleanMethod = runCatching {
            ext.asResolver().firstMethodOrNull {
                name = methodName;parameterCount = 1
                parameters { types ->
                    types[0] == Boolean::class.javaPrimitiveType || types[0] == Boolean::class.javaObjectType
                }
            }
        }.getOrNull()
        if (booleanMethod != null) {
            return runCatching { booleanMethod.invoke<Any?>(enabled) }
                .onFailure {
                    LogUtils.e(MirageHangUpState.TAG, "invokeLivelyFlag", "$methodName(boolean) failed: " + it)
                }.isSuccess
        }
        val intMethod = runCatching {
            ext.asResolver().firstMethodOrNull {
                name = methodName;parameterCount = 1
                parameters { types -> types[0] == Int::class.javaPrimitiveType || types[0] == Int::class.javaObjectType }
            }
        }.getOrNull()
        if (intMethod != null) {
            val flag = if (enabled) 1 else 0
            return runCatching { intMethod.invoke<Any?>(flag) }
                .onFailure {
                    LogUtils.e(MirageHangUpState.TAG, "invokeLivelyFlag", "$methodName(int) failed: " + it)
                }.isSuccess
        }
        val taskMethod = runCatching {
            ext.asResolver().firstMethodOrNull {
                name = methodName;parameterCount = 1
                parameters { types -> types[0].isInstance(task) }
            }
        }.getOrNull()
        if (taskMethod != null) {
            return runCatching { taskMethod.invoke<Any?>(task) }
                .onFailure {
                    LogUtils.e(MirageHangUpState.TAG, "invokeLivelyFlag", "$methodName(task) failed: " + it)
                }.isSuccess
        }
        return false
    }

    /** 释放后台串流的虚拟屏 */
    fun releaseMirage(classLoader: ClassLoader?, displayId: Int): Boolean {
        if (displayId <= 0) return false
        return runCatching {
            val manager = OplusMirageDisplayManagerUtils(classLoader)
            val instance = manager.getInstance() ?: return@runCatching false
            manager.releaseVirtualDisplay(instance, displayId)
            LogUtils.d(MirageHangUpState.TAG, "releaseMirage", "released mirage displayId=$displayId")
            true
        }.getOrElse {
            LogUtils.e(
                MirageHangUpState.TAG, "releaseMirage",
                "release mirage failed displayId=$displayId: " + it
            )
            false
        }
    }
}