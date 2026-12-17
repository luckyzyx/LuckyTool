package com.luckyzyx.luckytool.hook.scopes.android

/** 最近任务中隐藏悬浮小窗的判定规则，只做纯数据判断，不访问宿主类。 */
internal object FloatingRecentsPolicy {

    /** 模块开关在 prefs 中的键，值为 true 时启用隐藏逻辑 */
    const val PREFERENCE_KEY = "hide_floating_window_in_recents"
    /** 窗口模式：全屏 */
    private const val WINDOWING_MODE_FULLSCREEN = 1
    /** 窗口模式：固定（画中画） */
    private const val WINDOWING_MODE_PINNED = 100
    /** 窗口模式：自由窗口（小窗） */
    private const val WINDOWING_MODE_FREEFORM = 120

    /** 判断窗口模式是否在可隐藏的范围内，仅全屏、固定与自由窗口参与判定。 */
    fun isSupportedMode(windowingMode: Int): Boolean =
        windowingMode == WINDOWING_MODE_FULLSCREEN ||
            windowingMode == WINDOWING_MODE_PINNED ||
            windowingMode == WINDOWING_MODE_FREEFORM

    /** 调用方必须是最近任务自身或 SystemUI，其他 UID 一律不隐藏。 */
    fun isTrustedCaller(callingUid: Int, systemUiUid: Int, isRecentsCaller: Boolean): Boolean {
        //非法 UID 直接视为不可信
        if (callingUid < 0) return false
        if (systemUiUid >= 0 && callingUid == systemUiUid) return true
        return isRecentsCaller
    }

    /**
     * 根据任务快照判断是否应从最近任务列表中隐藏该任务。
     * 要求任务与根任务都位于主屏、属于标准 Activity 类型且窗口模式受支持，再按悬浮态与悬浮球句柄身份
     * 做最终确认；信息不全时返回 false，宁可不隐藏也不误隐藏普通任务。
     */
    fun shouldHide(task: RecentsTaskState?): Boolean {
        val candidate = task ?: return false
        //只处理主屏（displayId 0）上已挂载且有显示区域的已显示任务
        if (!candidate.attached || !candidate.hasDisplay || candidate.displayId != 0) return false
        if (candidate.activityType != 1 || !isSupportedMode(candidate.windowingMode)) return false
        val root = candidate.root ?: return false
        //根任务同样必须在主屏、为标准 Activity 类型且模式受支持，并满足厂商安全判定
        if (!root.attached || !root.hasDisplay || root.displayId != 0) return false
        if (root.activityType != 1 || !isSupportedMode(root.windowingMode) || !root.oemSafe) return false
        //内嵌任务、无标题栏、非小窗启动场景，以及画布/容器任务都视为普通任务
        if (candidate.scenario != 1 || candidate.embedded || !candidate.hasCaption) return false
        if (candidate.canvas || candidate.container) return false
        //已最大化、正在最大化或与分屏重叠的任务保留在最近任务中
        if (candidate.maximized || candidate.maximizing || candidate.splitOverlap) return false
        val identity = candidate.identity ?: return false
        if (identity.taskId < 0 || identity.userId < 0) return false
        return when (candidate.zoomState) {
            //1、2 为悬浮/贴边态的迁移结果，直接隐藏
            1, 2 -> true
            //4 需要核验悬浮球句柄记录的身份与任务身份完全一致
            4 -> {
                val handle = candidate.floatHandle ?: return false
                val packageName = identity.packageName
                val className = identity.className
                handle.taskId == identity.taskId &&
                    handle.userId == identity.userId &&
                    !packageName.isNullOrEmpty() &&
                    !className.isNullOrEmpty() &&
                    packageName == handle.packageName &&
                    packageName == handle.componentPackage &&
                    className == handle.componentClass
            }
            else -> false
        }
    }
}

/**
 * 最近任务过滤前从宿主 Task 读取的任务状态快照。
 * 全部字段在读取时填充，供 [FloatingRecentsPolicy.shouldHide] 做纯数据判定。
 */
internal data class RecentsTaskState(
    /** 任务是否已挂载到窗口系统 */
    val attached: Boolean,
    /** 任务是否有对应的显示区域 */
    val hasDisplay: Boolean,
    /** 任务所在显示器的 ID，0 为主屏 */
    val displayId: Int,
    /** Activity 类型，1 为标准 Activity */
    val activityType: Int,
    /** 当前窗口模式（全屏/固定/自由窗口） */
    val windowingMode: Int,
    /** 根任务状态，用于确认任务所属的顶层容器同样位于主屏且安全 */
    val root: RecentsRootState?,
    /** 启动场景，1 表示小窗/多任务相关场景 */
    val scenario: Int,
    /** 任务是否内嵌在其他任务中 */
    val embedded: Boolean,
    /** 任务是否带标题栏 */
    val hasCaption: Boolean,
    /** 是否为画布任务 */
    val canvas: Boolean,
    /** 是否为容器任务 */
    val container: Boolean,
    /** 是否已最大化 */
    val maximized: Boolean,
    /** 是否正在最大化 */
    val maximizing: Boolean,
    /** 是否与分屏任务重叠 */
    val splitOverlap: Boolean,
    /** 小窗缩放状态机的当前状态，1/2/4 与悬浮态相关 */
    val zoomState: Int,
    /** 任务身份信息（taskId、userId 及可选的包名/类名） */
    val identity: RecentsIdentity?,
    /** 悬浮球句柄中记录的身份信息，仅 zoomState 为 4 时读取 */
    val floatHandle: RecentsFloatIdentity?,
)

/** 根任务（root task）的显示状态快照，用于确认任务容器位于主屏且未被特殊模式占用。 */
internal data class RecentsRootState(
    /** 根任务是否已挂载 */
    val attached: Boolean,
    /** 根任务是否有显示区域 */
    val hasDisplay: Boolean,
    /** 根任务所在显示器的 ID，0 为主屏 */
    val displayId: Int,
    /** 根任务的 Activity 类型，1 为标准 Activity */
    val activityType: Int,
    /** 根任务的窗口模式 */
    val windowingMode: Int,
    /** 根任务是否满足厂商自定义的安全条件 */
    val oemSafe: Boolean,
)

/** 任务身份信息，zoomState 为 4 时包名与类名取自任务的 realActivity。 */
internal data class RecentsIdentity(
    /** 任务 ID */
    val taskId: Int,
    /** 任务所属用户 ID */
    val userId: Int,
    /** 任务顶层 Activity 的包名，非 4 态或读取失败时为 null */
    val packageName: String?,
    /** 任务顶层 Activity 的类名，非 4 态或读取失败时为 null */
    val className: String?,
)

/** 悬浮球句柄（FloatHandleInfo）中记录的任务身份，用于校验 4 态任务与悬浮球是否指向同一应用。 */
internal data class RecentsFloatIdentity(
    /** 悬浮球绑定的任务 ID */
    val taskId: Int,
    /** 悬浮球绑定的用户 ID */
    val userId: Int,
    /** 悬浮球记录的应用包名 */
    val packageName: String?,
    /** 悬浮球记录的组件包名 */
    val componentPackage: String?,
    /** 悬浮球记录的组件类名 */
    val componentClass: String?,
)