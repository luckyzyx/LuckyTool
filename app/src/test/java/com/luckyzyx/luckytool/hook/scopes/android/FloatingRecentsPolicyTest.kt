package com.luckyzyx.luckytool.hook.scopes.android

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FloatingRecentsPolicyTest {

    @Test
    fun hidesTaskInStableZoomStates() {
        assertFalse(FloatingRecentsPolicy.shouldHide(null))
        assertTrue(FloatingRecentsPolicy.shouldHide(task(zoomState = 1)))
        assertTrue(FloatingRecentsPolicy.shouldHide(task(zoomState = 2)))
        assertFalse(FloatingRecentsPolicy.shouldHide(task(zoomState = 0)))
        assertFalse(FloatingRecentsPolicy.shouldHide(task(zoomState = 3)))
        assertFalse(FloatingRecentsPolicy.shouldHide(task(zoomState = 5)))
    }

    @Test
    fun stateFourRequiresExactFloatHandleIdentity() {
        val identity = RecentsIdentity(42, 0, "com.example.app", "com.example.app.MainActivity")
        val handle = RecentsFloatIdentity(
            42, 0, "com.example.app", "com.example.app", "com.example.app.MainActivity"
        )
        assertTrue(FloatingRecentsPolicy.shouldHide(task(zoomState = 4, identity = identity, floatHandle = handle)))
        assertFalse(FloatingRecentsPolicy.shouldHide(task(zoomState = 4, identity = identity)))
        assertFalse(FloatingRecentsPolicy.shouldHide(task(zoomState = 4, identity = identity, floatHandle = handle.copy(taskId = 43))))
        assertFalse(FloatingRecentsPolicy.shouldHide(task(zoomState = 4, identity = identity, floatHandle = handle.copy(userId = 1))))
        assertFalse(FloatingRecentsPolicy.shouldHide(task(zoomState = 4, identity = identity, floatHandle = handle.copy(packageName = "com.other"))))
        assertFalse(FloatingRecentsPolicy.shouldHide(task(zoomState = 4, identity = identity, floatHandle = handle.copy(componentPackage = "com.other"))))
        assertFalse(FloatingRecentsPolicy.shouldHide(task(zoomState = 4, identity = identity, floatHandle = handle.copy(componentClass = "com.other.Other"))))
        assertFalse(FloatingRecentsPolicy.shouldHide(task(zoomState = 4, identity = identity.copy(packageName = ""), floatHandle = handle)))
        assertFalse(FloatingRecentsPolicy.shouldHide(task(zoomState = 4, identity = identity.copy(className = null), floatHandle = handle)))
    }

    @Test
    fun acceptsOnlySupportedWindowingModesForTaskAndRoot() {
        for (mode in listOf(1, 100, 120)) {
            assertTrue(FloatingRecentsPolicy.isSupportedMode(mode))
            assertTrue(
                FloatingRecentsPolicy.shouldHide(
                    task(windowingMode = mode, rootState = root(windowingMode = mode))
                )
            )
        }
        for (mode in listOf(0, 2, 5, 6, 121)) {
            assertFalse(FloatingRecentsPolicy.isSupportedMode(mode))
            assertFalse(FloatingRecentsPolicy.shouldHide(task(windowingMode = mode)))
            assertFalse(FloatingRecentsPolicy.shouldHide(task(rootState = root(windowingMode = mode))))
        }
    }

    @Test
    fun rejectsIneligibleTaskFlags() {
        assertFalse(FloatingRecentsPolicy.shouldHide(task(attached = false)))
        assertFalse(FloatingRecentsPolicy.shouldHide(task(hasDisplay = false)))
        assertFalse(FloatingRecentsPolicy.shouldHide(task(displayId = 1)))
        assertFalse(FloatingRecentsPolicy.shouldHide(task(activityType = 2)))
        assertFalse(FloatingRecentsPolicy.shouldHide(task(rootState = null)))
        assertFalse(FloatingRecentsPolicy.shouldHide(task(scenario = 0)))
        assertFalse(FloatingRecentsPolicy.shouldHide(task(scenario = 2)))
        assertFalse(FloatingRecentsPolicy.shouldHide(task(embedded = true)))
        assertFalse(FloatingRecentsPolicy.shouldHide(task(hasCaption = false)))
        assertFalse(FloatingRecentsPolicy.shouldHide(task(canvas = true)))
        assertFalse(FloatingRecentsPolicy.shouldHide(task(container = true)))
        assertFalse(FloatingRecentsPolicy.shouldHide(task(maximized = true)))
        assertFalse(FloatingRecentsPolicy.shouldHide(task(maximizing = true)))
        assertFalse(FloatingRecentsPolicy.shouldHide(task(splitOverlap = true)))
        assertFalse(FloatingRecentsPolicy.shouldHide(task(identity = null)))
        assertFalse(
            FloatingRecentsPolicy.shouldHide(
                task(identity = RecentsIdentity(-1, 0, "com.example.app", "com.example.app.MainActivity"))
            )
        )
        assertFalse(
            FloatingRecentsPolicy.shouldHide(
                task(identity = RecentsIdentity(42, -1, "com.example.app", "com.example.app.MainActivity"))
            )
        )
    }

    @Test
    fun rejectsUnsafeRootState() {
        assertFalse(FloatingRecentsPolicy.shouldHide(task(rootState = root(attached = false))))
        assertFalse(FloatingRecentsPolicy.shouldHide(task(rootState = root(hasDisplay = false))))
        assertFalse(FloatingRecentsPolicy.shouldHide(task(rootState = root(displayId = 1))))
        assertFalse(FloatingRecentsPolicy.shouldHide(task(rootState = root(activityType = 2))))
        assertFalse(FloatingRecentsPolicy.shouldHide(task(rootState = root(oemSafe = false))))
    }

    @Test
    fun callerGateRequiresSystemUiOrRecentsCaller() {
        assertFalse(FloatingRecentsPolicy.isTrustedCaller(-1, 1000, true))
        assertTrue(FloatingRecentsPolicy.isTrustedCaller(10100, 10100, false))
        assertFalse(FloatingRecentsPolicy.isTrustedCaller(10101, 10100, false))
        assertTrue(FloatingRecentsPolicy.isTrustedCaller(10101, -1, true))
        assertFalse(FloatingRecentsPolicy.isTrustedCaller(10101, -1, false))
        assertFalse(FloatingRecentsPolicy.isTrustedCaller(1000, -1, false))
        assertTrue(FloatingRecentsPolicy.isTrustedCaller(1000, 1000, false))
    }

    private fun root(
        attached: Boolean = true,
        hasDisplay: Boolean = true,
        displayId: Int = 0,
        activityType: Int = 1,
        windowingMode: Int = 1,
        oemSafe: Boolean = true,
    ) = RecentsRootState(
        attached = attached,
        hasDisplay = hasDisplay,
        displayId = displayId,
        activityType = activityType,
        windowingMode = windowingMode,
        oemSafe = oemSafe,
    )

    private fun task(
        attached: Boolean = true,
        hasDisplay: Boolean = true,
        displayId: Int = 0,
        activityType: Int = 1,
        windowingMode: Int = 1,
        rootState: RecentsRootState? = root(),
        scenario: Int = 1,
        embedded: Boolean = false,
        hasCaption: Boolean = true,
        canvas: Boolean = false,
        container: Boolean = false,
        maximized: Boolean = false,
        maximizing: Boolean = false,
        splitOverlap: Boolean = false,
        zoomState: Int = 1,
        identity: RecentsIdentity? = RecentsIdentity(
            42, 0, "com.example.app", "com.example.app.MainActivity"
        ),
        floatHandle: RecentsFloatIdentity? = null,
    ) = RecentsTaskState(
        attached = attached,
        hasDisplay = hasDisplay,
        displayId = displayId,
        activityType = activityType,
        windowingMode = windowingMode,
        root = rootState,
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