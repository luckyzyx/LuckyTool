package com.luckyzyx.luckytool.ui.compose.special

import com.luckyzyx.luckytool.data.AppInfo
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * 锁定列表页排序的语义：已启用的应用整体在前，两段各自按当前排序方式排序，方向反转时两段一起掉头。
 *
 * 排序只改顺序、不改数据来源，四个列表页共用 [sortedAppInfos]；这里锁定它，避免哪一页的
 * 「启用优先」分组在重排时被丢掉。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class AppListSortTest {

    private fun app(
        name: String,
        packageName: String = name,
        size: Long = 0L,
        installTime: Long = 0L,
        target: Int = 0,
    ) = AppInfo(
        name = name,
        packageName = packageName,
        icon = null,
        size = size,
        versionName = "1.0",
        versionCode = 1L,
        installTime = installTime,
        lastInstallTime = installTime,
        target = target,
        isSystem = false,
        isOverlay = false,
        isEnable = false,
    )

    private val apps = listOf(
        app("Bravo"),
        app("alpha"),
        app("Charlie"),
    )

    @Test
    fun `enabled apps stay in front and both segments are sorted`() {
        val sorted = sortedAppInfos(apps, listOf("Charlie"), 0, false)
        assertEquals(listOf("Charlie", "Bravo", "alpha"), sorted.map { it.name })
    }

    @Test
    fun `reverse flips both segments`() {
        val sorted = sortedAppInfos(apps, listOf("Charlie"), 0, true)
        assertEquals(listOf("Charlie", "alpha", "Bravo"), sorted.map { it.name })
    }

    @Test
    fun `sort mode picks the compared field`() {
        val bySize = listOf(app("one", size = 3L), app("two", size = 1L), app("three", size = 2L))
        assertEquals(
            listOf("two", "three", "one"),
            sortedAppInfos(bySize, emptyList(), 2, false).map { it.name },
        )
        val byTarget = listOf(app("one", target = 33), app("two", target = 31))
        assertEquals(listOf("two", "one"), sortedAppInfos(byTarget, emptyList(), 5, false).map { it.name })
    }

    @Test
    fun `equal keys fall back to package name so order ignores input order`() {
        // 大小相同的两个应用在主键上等值，顺序只能由包名兜底决定，与传进来的先后无关
        val tied = listOf(app("Zeta", packageName = "b.zeta", size = 7L), app("Alpha", packageName = "a.alpha", size = 7L))
        assertEquals(listOf("a.alpha", "b.zeta"), sortedAppInfos(tied, emptyList(), 2, false).map { it.packageName })
        assertEquals(listOf("a.alpha", "b.zeta"), sortedAppInfos(tied.reversed(), emptyList(), 2, false).map { it.packageName })
    }

    @Test
    fun `reverse is the exact mirror of ascending`() {
        val tied = listOf(
            app("one", packageName = "p1", size = 7L),
            app("two", packageName = "p2", size = 7L),
            app("three", packageName = "p3", size = 9L),
        )
        val ascending = sortedAppInfos(tied, emptyList(), 2, false).map { it.packageName }
        assertEquals(ascending.reversed(), sortedAppInfos(tied, emptyList(), 2, true).map { it.packageName })
    }

    @Test
    fun `toggling reverse back restores the ascending order`() {
        // 页面切换方向时是在已排序的这份列表上重排，来回切换不能把等值行的顺序留在反转态
        val tied = listOf(app("one", packageName = "p1", size = 7L), app("two", packageName = "p2", size = 7L))
        val reversed = sortedAppInfos(tied, emptyList(), 2, true)
        val restored = sortedAppInfos(reversed, emptyList(), 2, false)
        assertEquals(sortedAppInfos(tied, emptyList(), 2, false).map { it.packageName }, restored.map { it.packageName })
    }

    @Test
    fun `unknown sort mode falls back to name`() {
        // 名称排序与旧实现一样是大小写敏感的自然序：大写字母排在小写之前
        assertEquals(
            listOf("Bravo", "Charlie", "alpha"),
            sortedAppInfos(apps, emptyList(), 9, false).map { it.name },
        )
    }
}