package com.luckyzyx.luckytool.hook.scopes.android

/** 最近任务中隐藏悬浮小窗的判定规则，只做纯数据判断，不访问宿主类。 */
internal object FloatingRecentsPolicy {

    const val PREFERENCE_KEY = "hide_floating_window_in_recents"
    private const val WINDOWING_MODE_FULLSCREEN = 1
    private const val WINDOWING_MODE_PINNED = 100
    private const val WINDOWING_MODE_FREEFORM = 120

    fun isSupportedMode(windowingMode: Int): Boolean =
        windowingMode == WINDOWING_MODE_FULLSCREEN ||
            windowingMode == WINDOWING_MODE_PINNED ||
            windowingMode == WINDOWING_MODE_FREEFORM

    /** 调用方必须是最近任务自身或 SystemUI，其他 UID 一律不隐藏。 */
    fun isTrustedCaller(callingUid: Int, systemUiUid: Int, isRecentsCaller: Boolean): Boolean {
        if (callingUid < 0) return false
        if (systemUiUid >= 0 && callingUid == systemUiUid) return true
        return isRecentsCaller
    }

    fun shouldHide(task: RecentsTaskState?): Boolean {
        val candidate = task ?: return false
        if (!candidate.attached || !candidate.hasDisplay || candidate.displayId != 0) return false
        if (candidate.activityType != 1 || !isSupportedMode(candidate.windowingMode)) return false
        val root = candidate.root ?: return false
        if (!root.attached || !root.hasDisplay || root.displayId != 0) return false
        if (root.activityType != 1 || !isSupportedMode(root.windowingMode) || !root.oemSafe) return false
        if (candidate.scenario != 1 || candidate.embedded || !candidate.hasCaption) return false
        if (candidate.canvas || candidate.container) return false
        if (candidate.maximized || candidate.maximizing || candidate.splitOverlap) return false
        val identity = candidate.identity ?: return false
        if (identity.taskId < 0 || identity.userId < 0) return false
        return when (candidate.zoomState) {
            1, 2 -> true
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

internal data class RecentsTaskState(
    val attached: Boolean,
    val hasDisplay: Boolean,
    val displayId: Int,
    val activityType: Int,
    val windowingMode: Int,
    val root: RecentsRootState?,
    val scenario: Int,
    val embedded: Boolean,
    val hasCaption: Boolean,
    val canvas: Boolean,
    val container: Boolean,
    val maximized: Boolean,
    val maximizing: Boolean,
    val splitOverlap: Boolean,
    val zoomState: Int,
    val identity: RecentsIdentity?,
    val floatHandle: RecentsFloatIdentity?,
)

internal data class RecentsRootState(
    val attached: Boolean,
    val hasDisplay: Boolean,
    val displayId: Int,
    val activityType: Int,
    val windowingMode: Int,
    val oemSafe: Boolean,
)

internal data class RecentsIdentity(
    val taskId: Int,
    val userId: Int,
    val packageName: String?,
    val className: String?,
)

internal data class RecentsFloatIdentity(
    val taskId: Int,
    val userId: Int,
    val packageName: String?,
    val componentPackage: String?,
    val componentClass: String?,
)