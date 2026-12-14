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

private const val TAG = "HideFloatingRecents"
private const val SYSTEM_UI_PACKAGE = "com.android.systemui"
private const val SYSTEM_UI_UID_MIN = 1000
private const val SYSTEM_UI_UID_MAX = 100000
private const val SYSTEM_UI_UID_MAX_ATTEMPTS = 8
private const val SYSTEM_UI_UID_RETRY_DELAY_MS = 1000L

/**
 * 小窗处于悬浮态时把任务从最近任务列表隐藏，恢复全屏后不再命中策略即自动重新出现。
 * 只拦截最近任务查询路径上的过滤方法，不修改任务状态、不落盘。
 */
object HideFloatingRecents : YukiBaseHooker() {

    @Volatile
    private var systemUiUid = -1

    @Volatile
    private var reader: RecentsReader? = null

    private val systemUiUidResolutionStarted = AtomicBoolean(false)
    private val readFailureReported = AtomicBoolean(false)

    override fun onHook() {
        val enabled = AtomicBoolean(
            preferences(ModulePrefs).getBoolean(FloatingRecentsPolicy.PREFERENCE_KEY, false)
        )
        dataChannel.wait<Boolean>(FloatingRecentsPolicy.PREFERENCE_KEY) { enabled.set(it) }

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
                val original = proceed()
                if (!enabled.get() || original !is Boolean || original) return@intercept original
                val task = firstArgOrNull() ?: return@intercept original
                val callingUid = argOrNull<Int>(1) ?: return@intercept original
                if (callingUid < 0) return@intercept original
                try {
                    ensureSystemUiUidResolution()
                    val currentSystemUiUid = systemUiUid
                    val recentsCaller = if (currentSystemUiUid >= 0 && callingUid == currentSystemUiUid) {
                        false
                    } else {
                        access.isCallerRecents(task, callingUid)
                    }
                    if (!FloatingRecentsPolicy.isTrustedCaller(callingUid, currentSystemUiUid, recentsCaller)) {
                        return@intercept original
                    }
                    val state = access.readTask(task)
                    if (FloatingRecentsPolicy.shouldHide(state)) true else original
                } catch (throwable: Throwable) {
                    reportReadFailure(throwable)
                    original
                }
            }
        }
    }

    private fun createRecentsReader(): RecentsReader {
        val taskType = "com.android.server.wm.Task".toClass()
        val taskExtType = "com.android.server.wm.TaskExtImpl".toClass()
        val getWrapper = findMethod(taskType, "getWrapper")
        @Suppress("UNCHECKED_CAST")
        val wrapperType = getWrapper.self.returnType as Class<Any>
        val atmServiceField = findField(taskType, "mAtmService")
        @Suppress("UNCHECKED_CAST")
        val atmServiceType = atmServiceField.self.type as Class<Any>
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
            Handler(mainLooper).post { resolveSystemUiUid(0) }
        }.getOrDefault(false)
        if (!scheduled) systemUiUidResolutionStarted.set(false)
    }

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
            Handler(mainLooper).postDelayed({ resolveSystemUiUid(attempt + 1) }, SYSTEM_UI_UID_RETRY_DELAY_MS)
            true
        }.getOrDefault(false)
        if (!scheduled) systemUiUidResolutionStarted.set(false)
    }

    private fun reportReadFailure(throwable: Throwable) {
        if (readFailureReported.compareAndSet(false, true)) {
            LogUtils.e(TAG, "skipShowRecentTask", "read failed: ${throwable.javaClass.simpleName}")
        }
    }
}

private fun findMethod(
    type: Class<Any>,
    methodName: String,
    vararg parameterTypes: Any,
): MethodResolver<Any> = type.resolve().firstMethodOrNull {
    name = methodName
    if (parameterTypes.isEmpty()) emptyParameters() else parameters(*parameterTypes)
    superclass()
} ?: error("missing method $methodName")

private fun findOptionalMethod(type: Class<Any>, methodName: String): MethodResolver<Any>? =
    runCatching {
        type.resolve().firstMethodOrNull {
            name = methodName
            emptyParameters()
            superclass()
        }
    }.getOrNull()

private fun findField(type: Class<Any>, fieldName: String): FieldResolver<Any> =
    type.resolve().firstFieldOrNull {
        name = fieldName
        superclass()
    } ?: error("missing field $fieldName")

private fun readBoolean(resolver: MethodResolver<Any>, target: Any): Boolean =
    resolver.copy().of(target).invoke<Any?>() as? Boolean ?: false

private fun readInt(resolver: MethodResolver<Any>, target: Any): Int =
    (resolver.copy().of(target).invoke<Any?>() as? Number)?.toInt() ?: 0

private fun readIntField(field: FieldResolver<Any>, target: Any): Int =
    (field.copy().of(target).get<Any?>() as? Number)?.toInt() ?: -1

private class RecentsReader(
    val taskType: Class<Any>,
    private val taskExtType: Class<Any>,
    private val isAttached: MethodResolver<Any>,
    private val getDisplayContent: MethodResolver<Any>,
    private val getDisplayId: MethodResolver<Any>,
    private val getActivityType: MethodResolver<Any>,
    private val getWindowingMode: MethodResolver<Any>,
    private val getRootTask: MethodResolver<Any>,
    private val getWrapper: MethodResolver<Any>,
    private val getExtImpl: MethodResolver<Any>,
    private val getLaunchScenario: MethodResolver<Any>,
    private val isTaskEmbedded: MethodResolver<Any>,
    private val isHasCaption: MethodResolver<Any>,
    private val isTaskCanvas: MethodResolver<Any>,
    private val isContainerTask: MethodResolver<Any>,
    private val isFlexibleTaskMaximized: MethodResolver<Any>,
    private val isFlexibleTaskMaximizing: MethodResolver<Any>,
    private val isSplitOverlapping: MethodResolver<Any>?,
    private val getFlexibleZoomState: MethodResolver<Any>,
    private val taskIdField: FieldResolver<Any>,
    private val userIdField: FieldResolver<Any>,
    private val realActivityField: FieldResolver<Any>,
    private val atmServiceField: FieldResolver<Any>,
    private val isCallerRecentsMethod: MethodResolver<Any>,
    private val floatHandleAccess: FloatHandleAccess?,
    private val appGlobalsGetApplication: MethodResolver<Any>?,
) {

    fun readTask(task: Any): RecentsTaskState? {
        if (!taskType.isInstance(task)) return null
        if (!readBoolean(isAttached, task)) return null
        if (getDisplayContent.copy().of(task).invoke<Any?>() == null) return null
        val displayId = readInt(getDisplayId, task)
        val activityType = readInt(getActivityType, task)
        val windowingMode = readInt(getWindowingMode, task)
        if (displayId != 0 || activityType != 1) return null
        if (!FloatingRecentsPolicy.isSupportedMode(windowingMode)) return null

        val taskExt = readExt(task)
        val scenario = readInt(getLaunchScenario, taskExt)
        if (scenario != 1) return null
        val embedded = readBoolean(isTaskEmbedded, taskExt)
        val hasCaption = readBoolean(isHasCaption, taskExt)
        val canvas = readBoolean(isTaskCanvas, taskExt)
        val container = readBoolean(isContainerTask, taskExt)
        val maximized = readBoolean(isFlexibleTaskMaximized, taskExt)
        val maximizing = readBoolean(isFlexibleTaskMaximizing, taskExt)
        val splitOverlap = isSplitOverlapping?.let { readBoolean(it, taskExt) } ?: false
        if (embedded || !hasCaption || canvas || container) return null
        if (maximized || maximizing || splitOverlap) return null
        val zoomState = readInt(getFlexibleZoomState, taskExt)
        if (zoomState != 1 && zoomState != 2 && zoomState != 4) return null

        val root = getRootTask.copy().of(task).invoke<Any?>() ?: return null
        if (!taskType.isInstance(root)) return null
        val rootExt = if (root === task) taskExt else readExt(root)
        if (!readBoolean(isAttached, root)) return null
        if (getDisplayContent.copy().of(root).invoke<Any?>() == null) return null
        if (readInt(getDisplayId, root) != 0 || readInt(getActivityType, root) != 1) return null
        val rootMode = readInt(getWindowingMode, root)
        if (!FloatingRecentsPolicy.isSupportedMode(rootMode)) return null
        val rootScenario = readInt(getLaunchScenario, rootExt)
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

    fun isCallerRecents(task: Any, callingUid: Int): Boolean {
        if (!taskType.isInstance(task)) return false
        val atmService = atmServiceField.copy().of(task).get<Any?>() ?: return false
        return isCallerRecentsMethod.copy().of(atmService).invoke<Any?>(callingUid) as? Boolean ?: false
    }

    fun resolveSystemUiUid(): Int {
        val method = appGlobalsGetApplication ?: return -1
        return runCatching {
            val application = method.copy().invoke<Context>() ?: return@runCatching -1
            application.packageManager.getApplicationInfo(SYSTEM_UI_PACKAGE, 0).uid
        }.getOrDefault(-1)
    }

    private fun readExt(task: Any): Any {
        val wrapper = getWrapper.copy().of(task).invoke<Any?>() ?: error("missing task wrapper")
        val ext = getExtImpl.copy().of(wrapper).invoke<Any?>() ?: error("missing task ext")
        if (!taskExtType.isInstance(ext)) error("unexpected task ext type")
        return ext
    }
}

/** 仅 ColorOS 15 及以上按 taskId 查询小窗句柄；旧版字段/方法不完整时整体停用第四态的身份校验。 */
private class FloatHandleAccess(
    private val controllerType: Class<Any>,
    private val instanceField: FieldResolver<Any>,
    private val getFloatHandleInfo: MethodResolver<Any>,
    private val infoType: Class<Any>,
    private val taskIdField: FieldResolver<Any>,
    private val userIdField: FieldResolver<Any>,
    private val packageNameField: FieldResolver<Any>,
    private val componentNameField: FieldResolver<Any>,
) {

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