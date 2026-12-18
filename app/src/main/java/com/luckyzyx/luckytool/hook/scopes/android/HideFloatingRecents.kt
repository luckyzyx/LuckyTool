package com.luckyzyx.luckytool.hook.scopes.android

import android.content.ComponentName
import android.content.Context
import android.os.Handler
import android.os.Looper
import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.kavaref.extension.classOf
import com.highcapable.kavaref.resolver.FieldResolver
import com.highcapable.kavaref.resolver.MethodResolver
import com.highcapable.yukihookapi.extension.kavaref.intercept
import com.highcapable.yukihookapi.extension.kavaref.toClass
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.luckyzyx.luckytool.utils.LogUtils
import com.luckyzyx.luckytool.utils.ModulePrefs
import java.util.concurrent.atomic.AtomicBoolean

/** 日志前缀，用于最近任务过滤相关日志 */
private const val TAG = "HideFloatingRecents"
/** SystemUI 包名，用于查找其 UID 以判定可信调用方 */
private const val SYSTEM_UI_PACKAGE = "com.android.systemui"
/** SystemUI UID 的合法范围下界 */
private const val SYSTEM_UI_UID_MIN = 1000
/** SystemUI UID 的合法范围上界（不含） */
private const val SYSTEM_UI_UID_MAX = 100000
/** 解析 SystemUI UID 的最大尝试次数 */
private const val SYSTEM_UI_UID_MAX_ATTEMPTS = 8
/** SystemUI UID 解析失败后的重试间隔（毫秒） */
private const val SYSTEM_UI_UID_RETRY_DELAY_MS = 1000L

/**
 * 小窗处于悬浮态时把任务从最近任务列表隐藏，恢复全屏后不再命中策略即自动重新出现。
 * 只拦截最近任务查询路径上的过滤方法，不修改任务状态、不落盘。
 */
object HideFloatingRecents : YukiBaseHooker() {

    /** 解析到的 SystemUI UID，首次命中过滤路径后在主线程异步写入；-1 表示尚未解析 */
    @Volatile
    private var systemUiUid = -1

    /** 预先解析好的宿主访问句柄集合；onHook 创建一次，运行期回调只读 */
    @Volatile
    private var reader: RecentsReader? = null

    /** 是否已开始解析 SystemUI UID，避免过滤路径上重复调度 */
    private val systemUiUidResolutionStarted = AtomicBoolean(false)
    /** 读任务状态失败是否已上报过日志，避免每次过滤回调刷屏 */
    private val readFailureReported = AtomicBoolean(false)

    /** 读取开关并准备宿主访问句柄，拦截最近任务的显示过滤入口。 */
    override fun onHook() {
        val enabled = AtomicBoolean(
            preferences(ModulePrefs).getBoolean(FloatingRecentsPolicy.PREFERENCE_KEY, false)
        )
        dataChannel.wait<Boolean>(FloatingRecentsPolicy.PREFERENCE_KEY) { enabled.set(it) }

        //宿主版本不匹配或字段缺失时整体放弃接管，保持系统最近任务原行为
        val access = runCatching { createRecentsReader() }.getOrElse {
            LogUtils.e(TAG, "onHook", "resolve recents access failed: ${it.javaClass.simpleName}")
            return
        }
        reader = access
        deoptimizeRecentTasksQuery()

        //Source RecentTasksExtImpl
        "com.android.server.wm.RecentTasksExtImpl".toClass().resolve().apply {
            firstMethod {
                name = "skipShowRecentTask"
                parameters(access.taskType, Int::class)
                returnType = Boolean::class
            }.intercept {
                //先执行宿主原判定；未开启、宿主已决定隐藏或返回值非 Boolean 时都直接沿用
                val original = proceed()
                if (!enabled.get() || original !is Boolean || original) return@intercept original
                val task = firstArgOrNull() ?: return@intercept original
                val callingUid = argOrNull<Int>(1) ?: return@intercept original
                if (callingUid < 0) return@intercept original
                try {
                    ensureSystemUiUidResolution()
                    val currentSystemUiUid = systemUiUid
                    //先按已解析的 SystemUI UID 快速判定，UID 未知时才查宿主识别最近任务调用方
                    val recentsCaller = if (currentSystemUiUid >= 0 && callingUid == currentSystemUiUid) {
                        false
                    } else {
                        access.isCallerRecents(task, callingUid)
                    }
                    if (!FloatingRecentsPolicy.isTrustedCaller(callingUid, currentSystemUiUid, recentsCaller)) {
                        return@intercept original
                    }
                    //读取任务快照并按纯数据规则判断是否属于需要隐藏的悬浮小窗
                    val state = access.readTask(task)
                    if (FloatingRecentsPolicy.shouldHide(state)) true else original
                } catch (throwable: Throwable) {
                    //任何读取异常都不能抛给宿主，只记录一次并回退宿主原结果
                    reportReadFailure(throwable)
                    original
                }
            }
        }
    }

    /** 在 onHook 中一次性解析最近任务过滤所需的任务类型、方法与字段句柄；缺必需成员时抛错由调用方放弃接管。 */
    private fun createRecentsReader(): RecentsReader {
        val taskType = "com.android.server.wm.Task".toClass()
        val taskExtType = "com.android.server.wm.TaskExtImpl".toClass()
        val getWrapper = findMethod(taskType, "getWrapper")
        @Suppress("UNCHECKED_CAST")
        val wrapperType = getWrapper.self.returnType as Class<Any>
        val atmServiceField = findField(taskType, "mAtmService")
        @Suppress("UNCHECKED_CAST")
        val atmServiceType = atmServiceField.self.type as Class<Any>
        //AppGlobals 解析属于可选步骤：缺失时仅放弃 SystemUI UID 预先解析，不影响过滤逻辑
        val appGlobalsGetApplication = runCatching {
            "android.app.AppGlobals".toClass().resolve()
                .firstMethodOrNull { name = "getInitialApplication"; emptyParameters() }
        }.getOrNull()
        return RecentsReader(
            taskType = taskType,
            taskExtType = taskExtType,
            isAttached = findMethod(taskType, "isAttached"),
            getDisplayContent = findMethod(taskType, "getDisplayContent"),
            getDisplayId = findMethod(taskType, "getDisplayId"),
            getActivityType = findMethod(taskType, "getActivityType"),
            getWindowingMode = findMethod(taskType, "getWindowingMode"),
            getRootTask = findMethod(taskType, "getRootTask"),
            getWrapper = getWrapper,
            getExtImpl = findMethod(wrapperType, "getExtImpl"),
            getLaunchScenario = findMethod(taskExtType, "getLaunchScenario"),
            isTaskEmbedded = findMethod(taskExtType, "isTaskEmbedded"),
            isHasCaption = findMethod(taskExtType, "isHasCaption"),
            isTaskCanvas = findMethod(taskExtType, "isTaskCanvas"),
            isContainerTask = findMethod(taskExtType, "isContainerTask"),
            isFlexibleTaskMaximized = findMethod(taskExtType, "isFlexibleTaskMaximized"),
            isFlexibleTaskMaximizing = findMethod(taskExtType, "isFlexibleTaskMaximizing"),
            //分屏重叠判定在旧版本可能不存在，缺失时按不重叠处理
            isSplitOverlapping = findOptionalMethod(
                taskExtType, "isSplitOverLappingWithFlexibleTask"
            ),
            getFlexibleZoomState = findMethod(taskExtType, "getFlexibleZoomState"),
            taskIdField = findField(taskType, "mTaskId"),
            userIdField = findField(taskType, "mUserId"),
            realActivityField = findField(taskType, "realActivity"),
            atmServiceField = atmServiceField,
            isCallerRecentsMethod = findMethod(atmServiceType, "isCallerRecents", Int::class),
            floatHandleAccess = resolveFloatHandleAccess(),
            appGlobalsGetApplication = appGlobalsGetApplication,
        )
    }

    /** 解析 ColorOS 15+ 悬浮球句柄访问句柄；任一字段或类型不匹配时整体返回 null，停用第四态校验。 */
    private fun resolveFloatHandleAccess(): FloatHandleAccess? = runCatching {
        val controllerType = "com.android.server.wm.FloatHandleController".toClass()
        val instanceField = controllerType.resolve().firstFieldOrNull {
            name = "sInstance"
        } ?: return@runCatching null
        val infoType = "com.android.server.wm.floathandle.FloatHandleInfo".toClass()
        val getFloatHandleInfo = controllerType.resolve().firstMethodOrNull {
            name = "getFloatHandleInfo"
            parameters(Int::class)
            superclass()
        } ?: return@runCatching null
        val infoScope = infoType.resolve()
        val taskIdField = infoScope.firstFieldOrNull { name = "taskId" } ?: return@runCatching null
        val userIdField = infoScope.firstFieldOrNull { name = "userId" } ?: return@runCatching null
        val packageNameField = infoScope.firstFieldOrNull { name = "packageName" }
            ?: return@runCatching null
        val componentNameField = infoScope.firstFieldOrNull { name = "componentName" }
            ?: return@runCatching null
        //字段类型必须与判定逻辑预期一致，否则无法安全读取
        if (taskIdField.self.type != classOf<Int>() || userIdField.self.type != classOf<Int>()) {
            return@runCatching null
        }
        if (packageNameField.self.type != classOf<String>()) return@runCatching null
        if (componentNameField.self.type != classOf<ComponentName>()) return@runCatching null
        FloatHandleAccess(
            controllerType = controllerType,
            instanceField = instanceField,
            getFloatHandleInfo = getFloatHandleInfo,
            infoType = infoType,
            taskIdField = taskIdField,
            userIdField = userIdField,
            packageNameField = packageNameField,
            componentNameField = componentNameField,
        )
    }.getOrNull()

    /** 防止调用方把过滤调用内联掉，目标方法缺失或不支持时只记日志。 */
    private fun deoptimizeRecentTasksQuery() {
        runCatching {
            val queryMethod = "com.android.server.wm.RecentTasks".toClass().resolve().firstMethod {
                name = "getRecentTasksImpl"
                parameters(Int::class, Int::class, Boolean::class, Int::class, Int::class)
                returnType = ArrayList::class
            }
            queryMethod.self.deoptimize()
        }.onFailure {
            LogUtils.w(TAG, "deoptimizeRecentTasksQuery", "skipped: ${it.javaClass.simpleName}")
        }
    }

    /** 首次命中过滤路径后在主线程异步解析 SystemUI UID，不在最近任务查询或窗口锁内做包管理查询。 */
    private fun ensureSystemUiUidResolution() {
        if (systemUiUid >= 0) return
        if (!systemUiUidResolutionStarted.compareAndSet(false, true)) return
        val scheduled = runCatching {
            val mainLooper = Looper.getMainLooper() ?: return@runCatching false
            Handler(mainLooper).post {
                //后台解析异常只记日志，不能逃逸到主线程
                runCatching { resolveSystemUiUid(0) }
                    .onFailure { LogUtils.e(TAG, "resolveSystemUiUid", "initial resolve failed: " + it) }
            }
        }.getOrDefault(false)
        //调度失败时释放标志，下次过滤回调可重新尝试
        if (!scheduled) systemUiUidResolutionStarted.set(false)
    }

    /** 在主线程解析 SystemUI UID，未命中合法范围时按间隔重试，达到上限后放弃并记录日志。 */
    private fun resolveSystemUiUid(attempt: Int) {
        if (systemUiUid >= 0 || attempt >= SYSTEM_UI_UID_MAX_ATTEMPTS) return
        val candidate = reader?.resolveSystemUiUid() ?: -1
        if (candidate in SYSTEM_UI_UID_MIN until SYSTEM_UI_UID_MAX) {
            systemUiUid = candidate
            LogUtils.d(TAG, "resolveSystemUiUid", "resolved")
            return
        }
        if (attempt + 1 >= SYSTEM_UI_UID_MAX_ATTEMPTS) {
            LogUtils.w(TAG, "resolveSystemUiUid", "unavailable; recents caller check only")
            return
        }
        val scheduled = runCatching {
            val mainLooper = Looper.getMainLooper() ?: return@runCatching false
            Handler(mainLooper).postDelayed({
                runCatching { resolveSystemUiUid(attempt + 1) }
                    .onFailure { LogUtils.e(TAG, "resolveSystemUiUid", "retry resolve failed: " + it) }
            }, SYSTEM_UI_UID_RETRY_DELAY_MS)
            true
        }.getOrDefault(false)
        if (!scheduled) systemUiUidResolutionStarted.set(false)
    }

    /** 读取任务状态失败时只上报一次日志，避免高频过滤回调刷屏。 */
    private fun reportReadFailure(throwable: Throwable) {
        if (readFailureReported.compareAndSet(false, true)) {
            LogUtils.e(TAG, "skipShowRecentTask", "read failed: ${throwable.javaClass.simpleName}")
        }
    }
}

/**
 * 解析并调用宿主 Task/ATM 成员的辅助函数。
 * 找不到指定方法时抛错，由 onHook 的 runCatching 统一处理为放弃接管。
 */
private fun findMethod(
    type: Class<Any>,
    methodName: String,
    vararg parameterTypes: Any,
): MethodResolver<Any> = type.resolve().firstMethodOrNull {
    name = methodName
    if (parameterTypes.isEmpty()) emptyParameters() else parameters(*parameterTypes)
    superclass()
} ?: error("missing method $methodName")

/**
 * 解析可选方法，缺失或解析异常时返回 null。
 * 用于只在部分版本存在的能力，调用方需按 null 处理降级。
 */
private fun findOptionalMethod(type: Class<Any>, methodName: String): MethodResolver<Any>? =
    runCatching {
        type.resolve().firstMethodOrNull {
            name = methodName
            emptyParameters()
            superclass()
        }
    }.getOrNull()

/**
 * 解析宿主字段，找不到时抛错，由 onHook 的 runCatching 统一处理为放弃接管。
 */
private fun findField(type: Class<Any>, fieldName: String): FieldResolver<Any> =
    type.resolve().firstFieldOrNull {
        name = fieldName
        superclass()
    } ?: error("missing field $fieldName")

/** 以布尔方式调用无参方法，返回值不是 Boolean（含调用失败）时按 false 处理。 */
private fun readBoolean(resolver: MethodResolver<Any>, target: Any): Boolean =
    resolver.copy().of(target).invoke<Any?>() as? Boolean ?: false

/** 以整数方式调用无参方法，返回值不是数字（含调用失败）时按 0 处理。 */
private fun readInt(resolver: MethodResolver<Any>, target: Any): Int =
    (resolver.copy().of(target).invoke<Any?>() as? Number)?.toInt() ?: 0

/** 以整数方式读取字段，返回值不是数字（含读取失败）时按 -1 处理。 */
private fun readIntField(field: FieldResolver<Any>, target: Any): Int =
    (field.copy().of(target).get<Any?>() as? Number)?.toInt() ?: -1

/**
 * 最近任务过滤用到的宿主成员句柄集合与任务状态读取逻辑。
 * 所有句柄在 onHook 中解析完成，运行期只通过 copy().of(实例) 读取，不再做抛错式查找。
 */
private class RecentsReader(
    /** 宿主 Task 类，用于类型校验 */
    val taskType: Class<Any>,
    /** 宿主 TaskExtImpl 类，用于校验取到的扩展对象类型 */
    private val taskExtType: Class<Any>,
    /** Task.isAttached() */
    private val isAttached: MethodResolver<Any>,
    /** Task.getDisplayContent()，用于判断是否有显示内容 */
    private val getDisplayContent: MethodResolver<Any>,
    /** Task.getDisplayId() */
    private val getDisplayId: MethodResolver<Any>,
    /** Task.getActivityType() */
    private val getActivityType: MethodResolver<Any>,
    /** Task.getWindowingMode() */
    private val getWindowingMode: MethodResolver<Any>,
    /** Task.getRootTask() */
    private val getRootTask: MethodResolver<Any>,
    /** Task.getWrapper()，用于取厂商扩展对象 */
    private val getWrapper: MethodResolver<Any>,
    /** TaskWrapper.getExtImpl() */
    private val getExtImpl: MethodResolver<Any>,
    /** TaskExtImpl.getLaunchScenario() */
    private val getLaunchScenario: MethodResolver<Any>,
    /** TaskExtImpl.isTaskEmbedded() */
    private val isTaskEmbedded: MethodResolver<Any>,
    /** TaskExtImpl.isHasCaption() */
    private val isHasCaption: MethodResolver<Any>,
    /** TaskExtImpl.isTaskCanvas() */
    private val isTaskCanvas: MethodResolver<Any>,
    /** TaskExtImpl.isContainerTask() */
    private val isContainerTask: MethodResolver<Any>,
    /** TaskExtImpl.isFlexibleTaskMaximized() */
    private val isFlexibleTaskMaximized: MethodResolver<Any>,
    /** TaskExtImpl.isFlexibleTaskMaximizing() */
    private val isFlexibleTaskMaximizing: MethodResolver<Any>,
    /** TaskExtImpl.isSplitOverLappingWithFlexibleTask()，旧版本可能为 null */
    private val isSplitOverlapping: MethodResolver<Any>?,
    /** TaskExtImpl.getFlexibleZoomState() */
    private val getFlexibleZoomState: MethodResolver<Any>,
    /** Task.mTaskId 字段 */
    private val taskIdField: FieldResolver<Any>,
    /** Task.mUserId 字段 */
    private val userIdField: FieldResolver<Any>,
    /** Task.realActivity 字段，用于取顶层 Activity 的 ComponentName */
    private val realActivityField: FieldResolver<Any>,
    /** Task.mAtmService 字段，用于查询调用方是否为最近任务 */
    private val atmServiceField: FieldResolver<Any>,
    /** ActivityTaskManagerService.isCallerRecents(int) */
    private val isCallerRecentsMethod: MethodResolver<Any>,
    /** 悬浮球句柄访问句柄，ColorOS 15 以下或字段不匹配时为 null */
    private val floatHandleAccess: FloatHandleAccess?,
    /** AppGlobals.getInitialApplication()，缺失时为 null（仅影响 SystemUI UID 解析） */
    private val appGlobalsGetApplication: MethodResolver<Any>?,
) {

    /** 读取宿主任务并转换为 [RecentsTaskState] 快照；不满足基本条件或读取失败时返回 null。 */
    fun readTask(task: Any): RecentsTaskState? {
        if (!taskType.isInstance(task)) return null
        if (!readBoolean(isAttached, task)) return null
        if (getDisplayContent.copy().of(task).invoke<Any?>() == null) return null
        val displayId = readInt(getDisplayId, task)
        val activityType = readInt(getActivityType, task)
        val windowingMode = readInt(getWindowingMode, task)
        //任务必须位于主屏且为标准 Activity，窗口模式必须在可隐藏范围内
        if (displayId != 0 || activityType != 1) return null
        if (!FloatingRecentsPolicy.isSupportedMode(windowingMode)) return null

        val taskExt = readExt(task)
        val scenario = readInt(getLaunchScenario, taskExt)
        //只处理小窗启动场景，其余场景不隐藏
        if (scenario != 1) return null
        val embedded = readBoolean(isTaskEmbedded, taskExt)
        val hasCaption = readBoolean(isHasCaption, taskExt)
        val canvas = readBoolean(isTaskCanvas, taskExt)
        val container = readBoolean(isContainerTask, taskExt)
        val maximized = readBoolean(isFlexibleTaskMaximized, taskExt)
        val maximizing = readBoolean(isFlexibleTaskMaximizing, taskExt)
        val splitOverlap = isSplitOverlapping?.let { readBoolean(it, taskExt) } ?: false
        //内嵌、无标题栏、画布/容器任务不隐藏
        if (embedded || !hasCaption || canvas || container) return null
        //已最大化/正在最大化/与分屏重叠的任务不隐藏
        if (maximized || maximizing || splitOverlap) return null
        val zoomState = readInt(getFlexibleZoomState, taskExt)
        //仅 1/2/4 三种悬浮相关状态参与隐藏
        if (zoomState != 1 && zoomState != 2 && zoomState != 4) return null

        val root = getRootTask.copy().of(task).invoke<Any?>() ?: return null
        if (!taskType.isInstance(root)) return null
        //根任务就是自身时复用已读出的扩展对象，避免重复反射调用
        val rootExt = if (root === task) taskExt else readExt(root)
        if (!readBoolean(isAttached, root)) return null
        if (getDisplayContent.copy().of(root).invoke<Any?>() == null) return null
        if (readInt(getDisplayId, root) != 0 || readInt(getActivityType, root) != 1) return null
        val rootMode = readInt(getWindowingMode, root)
        if (!FloatingRecentsPolicy.isSupportedMode(rootMode)) return null
        val rootScenario = readInt(getLaunchScenario, rootExt)
        //根任务需处于普通/小窗场景，且不是内嵌、画布、容器或最大化任务
        val rootOemSafe = (rootScenario == 0 || rootScenario == 1) &&
            !readBoolean(isTaskEmbedded, rootExt) &&
            !readBoolean(isTaskCanvas, rootExt) &&
            !readBoolean(isContainerTask, rootExt) &&
            !readBoolean(isFlexibleTaskMaximized, rootExt) &&
            !readBoolean(isFlexibleTaskMaximizing, rootExt) &&
            !(isSplitOverlapping?.let { readBoolean(it, rootExt) } ?: false)
        if (!rootOemSafe) return null

        val taskId = readIntField(taskIdField, task)
        val userId = readIntField(userIdField, task)
        if (taskId < 0 || userId < 0) return null
        //只有 4 态需要包名/类名与悬浮球句柄身份校验
        val identity = if (zoomState == 4) {
            val component = realActivityField.copy().of(task).get<Any?>() as? ComponentName
            RecentsIdentity(taskId, userId, component?.packageName, component?.className)
        } else {
            RecentsIdentity(taskId, userId, null, null)
        }
        val floatHandle = if (zoomState == 4) floatHandleAccess?.read(taskId) else null
        return RecentsTaskState(
            attached = true,
            hasDisplay = true,
            displayId = displayId,
            activityType = activityType,
            windowingMode = windowingMode,
            root = RecentsRootState(
                attached = true,
                hasDisplay = true,
                displayId = 0,
                activityType = 1,
                windowingMode = rootMode,
                oemSafe = rootOemSafe,
            ),
            scenario = scenario,
            embedded = embedded,
            hasCaption = hasCaption,
            canvas = canvas,
            container = container,
            maximized = maximized,
            maximizing = maximizing,
            splitOverlap = splitOverlap,
            zoomState = zoomState,
            identity = identity,
            floatHandle = floatHandle,
        )
    }

    /** 查询调用方 UID 是否为最近任务自身；任务或字段异常时返回 false。 */
    fun isCallerRecents(task: Any, callingUid: Int): Boolean {
        if (!taskType.isInstance(task)) return false
        val atmService = atmServiceField.copy().of(task).get<Any?>() ?: return false
        return isCallerRecentsMethod.copy().of(atmService).invoke<Any?>(callingUid) as? Boolean ?: false
    }

    /** 经 AppGlobals 取系统 Application 并查询 SystemUI 的 UID，任何失败返回 -1。 */
    fun resolveSystemUiUid(): Int {
        val method = appGlobalsGetApplication ?: return -1
        return runCatching {
            val application = method.copy().invoke<Context>() ?: return@runCatching -1
            application.packageManager.getApplicationInfo(SYSTEM_UI_PACKAGE, 0).uid
        }.getOrDefault(-1)
    }

    /** 取任务的厂商扩展对象；缺失或类型不符时抛错，由过滤入口的 try/catch 兜住并回退原结果。 */
    private fun readExt(task: Any): Any {
        val wrapper = getWrapper.copy().of(task).invoke<Any?>() ?: error("missing task wrapper")
        val ext = getExtImpl.copy().of(wrapper).invoke<Any?>() ?: error("missing task ext")
        if (!taskExtType.isInstance(ext)) error("unexpected task ext type")
        return ext
    }
}

/** 仅 ColorOS 15 及以上按 taskId 查询小窗句柄；旧版字段/方法不完整时整体停用第四态的身份校验。 */
private class FloatHandleAccess(
    /** FloatHandleController 类，用于校验读取到的控制器实例类型 */
    private val controllerType: Class<Any>,
    /** FloatHandleController.sInstance 字段 */
    private val instanceField: FieldResolver<Any>,
    /** FloatHandleController.getFloatHandleInfo(int) */
    private val getFloatHandleInfo: MethodResolver<Any>,
    /** FloatHandleInfo 类，用于校验读取到的句柄对象类型 */
    private val infoType: Class<Any>,
    /** FloatHandleInfo.taskId 字段 */
    private val taskIdField: FieldResolver<Any>,
    /** FloatHandleInfo.userId 字段 */
    private val userIdField: FieldResolver<Any>,
    /** FloatHandleInfo.packageName 字段 */
    private val packageNameField: FieldResolver<Any>,
    /** FloatHandleInfo.componentName 字段 */
    private val componentNameField: FieldResolver<Any>,
) {

    /** 按 taskId 读取悬浮球句柄记录的任务身份；控制器或句柄不存在时返回 null。 */
    fun read(taskId: Int): RecentsFloatIdentity? {
        val controller = instanceField.copy().get<Any?>() ?: return null
        if (!controllerType.isInstance(controller)) return null
        val info = getFloatHandleInfo.copy().of(controller).invoke<Any?>(taskId) ?: return null
        if (!infoType.isInstance(info)) return null
        val component = componentNameField.copy().of(info).get<Any?>() as? ComponentName
        return RecentsFloatIdentity(
            taskId = readIntField(taskIdField, info),
            userId = readIntField(userIdField, info),
            packageName = packageNameField.copy().of(info).get<Any?>() as? String,
            componentPackage = component?.packageName,
            componentClass = component?.className,
        )
    }
}