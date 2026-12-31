package com.luckyzyx.luckytool.hook.statusbar

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * [ClockTickerController] 的单元测试：验证热重载友好的登记去重、对齐下一秒调度、
 * detach 取消、dispose 停止及不再泄漏。
 */
class ClockTickerControllerTest {

    @Test
    fun `nextSecondDelayMs aligns to next wall clock second within 1 to 1000`() {
        assertEquals(1000L, ClockTickerController.nextSecondDelayMs(0L))
        assertEquals(999L, ClockTickerController.nextSecondDelayMs(1L))
        assertEquals(500L, ClockTickerController.nextSecondDelayMs(1500L))
        assertEquals(1L, ClockTickerController.nextSecondDelayMs(1999L))
        assertEquals(1000L, ClockTickerController.nextSecondDelayMs(2000L))
        assertEquals(300L, ClockTickerController.nextSecondDelayMs(-300L))
    }

    @Test
    fun `register deduplicates targets and schedules only once`() {
        val scheduled = mutableListOf<Long>()
        val target = Any()
        val controller = ClockTickerController<Any>(
            nowMs = { 1250L },
            isActive = { true },
            refresh = {},
            schedule = { scheduled += it },
            cancel = {},
        )

        assertTrue(controller.register(target))
        assertFalse(controller.register(target))
        assertEquals(listOf(750L), scheduled)
    }

    @Test
    fun `onTick refreshes only active targets and reschedules`() {
        var now = 1000L
        val scheduled = mutableListOf<Long>()
        val refreshed = mutableListOf<String>()
        val active = "active"
        val detached = "detached"
        val controller = ClockTickerController<String>(
            nowMs = { now },
            isActive = { it == active },
            refresh = { refreshed += it },
            schedule = { scheduled += it },
            cancel = {},
        )

        controller.register(active)
        controller.register(detached)
        assertEquals(listOf(1000L), scheduled)

        now = 2300L
        controller.onTick()
        assertEquals(listOf(active), refreshed)
        assertEquals(listOf(1000L, 700L), scheduled)
    }

    @Test
    fun `unregister cancels scheduled tick when last target is removed`() {
        val scheduled = mutableListOf<Long>()
        var cancelled = 0
        val target = Any()
        val controller = ClockTickerController<Any>(
            nowMs = { 1100L },
            isActive = { true },
            refresh = {},
            schedule = { scheduled += it },
            cancel = { cancelled++ },
        )

        controller.register(target)
        controller.unregister(target)
        assertEquals(1, cancelled)

        controller.onTick()
        assertEquals(listOf(900L), scheduled)
    }

    @Test
    fun `dispose cancels pending tick clears targets and blocks future activity`() {
        val scheduled = mutableListOf<Long>()
        val refreshed = mutableListOf<Any>()
        var cancelled = 0
        val target = Any()
        val controller = ClockTickerController<Any>(
            nowMs = { 1400L },
            isActive = { true },
            refresh = { refreshed += it },
            schedule = { scheduled += it },
            cancel = { cancelled++ },
        )

        controller.register(target)
        controller.dispose()
        controller.dispose()
        assertEquals(1, cancelled)

        assertFalse(controller.register(target))
        controller.onTick()
        assertTrue(refreshed.isEmpty())
        assertEquals(listOf(600L), scheduled)
    }

    @Test
    fun `re-registering after unregister restarts scheduling`() {
        val scheduled = mutableListOf<Long>()
        val refreshed = mutableListOf<String>()
        var cancelled = 0
        val target = "clock"
        val controller = ClockTickerController<String>(
            nowMs = { 1500L },
            isActive = { true },
            refresh = { refreshed += it },
            schedule = { scheduled += it },
            cancel = { cancelled++ },
        )

        assertTrue(controller.register(target))
        controller.unregister(target)
        assertEquals(1, cancelled)

        assertTrue(controller.register(target))
        controller.onTick()
        assertEquals(listOf("clock"), refreshed)
        assertEquals(listOf(500L, 500L, 500L), scheduled)
    }
}
