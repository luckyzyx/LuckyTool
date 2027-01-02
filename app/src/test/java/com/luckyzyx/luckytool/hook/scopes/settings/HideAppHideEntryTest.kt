package com.luckyzyx.luckytool.hook.scopes.settings

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.database.MatrixCursor
import androidx.test.core.app.ApplicationProvider
import com.luckyzyx.luckytool.R
import com.luckyzyx.luckytool.ui.compose.PageRegistry
import com.luckyzyx.luckytool.ui.compose.components.PrefPageBuilder
import com.luckyzyx.luckytool.ui.compose.scopes.apps.OplusSettingsPage
import com.luckyzyx.luckytool.ui.compose.special.QuickEntryPage
import com.luckyzyx.luckytool.utils.PrefState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config

/** 验证设置搜索非索引键追加/去重、重启提示、作用域与快捷入口显隐。 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class HideAppHideEntryTest {

    private val context: Context = ApplicationProvider.getApplicationContext()

    @Test
    fun `appendNonIndexableKeys deduplicates existing keys and preserves cursor position`() {
        MatrixCursor(arrayOf("key")).use { cursor ->
            cursor.addRow(arrayOf("existing_key"))
            cursor.addRow(arrayOf("multiple_face_app_hidden"))
            cursor.moveToFirst()

            HideAppHideSearchInSettings.appendNonIndexableKeys(
                cursor,
                HideAppHideSearchInSettings.SETTINGS_APP_HIDE_SEARCH_KEYS,
            )

            assertEquals("追加后不得破坏原游标位置", 0, cursor.position)
            cursor.moveToPosition(-1)
            val keys = mutableListOf<String>()
            while (cursor.moveToNext()) {
                keys.add(cursor.getString(0))
            }
            assertEquals(
                listOf(
                    "existing_key",
                    "multiple_face_app_hidden",
                    "face_app_hidden",
                    "fingerprint_app_hidden",
                ),
                keys,
            )
        }
    }

    @Test
    fun `appendNonIndexableKeys resolves key column by name and skips missing key schema`() {
        MatrixCursor(arrayOf("extra", "key")).use { cursor ->
            HideAppHideSearchInSettings.appendNonIndexableKeys(cursor, listOf("face_app_hidden"))
            assertEquals(1, cursor.count)
            assertTrue(cursor.moveToFirst())
            assertTrue(cursor.isNull(0))
            assertEquals("face_app_hidden", cursor.getString(1))
        }

        MatrixCursor(arrayOf("other")).use { cursor ->
            HideAppHideSearchInSettings.appendNonIndexableKeys(
                cursor,
                HideAppHideSearchInSettings.SETTINGS_APP_HIDE_SEARCH_KEYS,
            )
            assertEquals(0, cursor.count)
        }

        MatrixCursor(emptyArray()).use { cursor ->
            HideAppHideSearchInSettings.appendNonIndexableKeys(
                cursor,
                HideAppHideSearchInSettings.SETTINGS_APP_HIDE_SEARCH_KEYS,
            )
            assertEquals(0, cursor.count)
        }
    }

    @Test
    fun `OplusSettingsPage exposes hide_app_hide_entry with restart hint and all four scopes`() {
        val scopes = OplusSettingsPage.spec.scopes.toSet()
        assertTrue("缺少设置作用域", "com.android.settings" in scopes)
        assertTrue("缺少安全中心作用域", "com.oplus.safecenter" in scopes)
        assertTrue("缺少权限管理作用域", "com.oplus.securitypermission" in scopes)
        assertTrue("缺少手机管家作用域", "com.coloros.phonemanager" in scopes)

        val entry = PageRegistry.buildIndex(context, OplusSettingsPage.spec)
            .firstOrNull { it.key == "hide_app_hide_entry" }
        assertNotNull("设置页索引应包含 hide_app_hide_entry", entry)
        assertTrue(
            "开关摘要应提示需要重启作用域：${entry!!.summary}",
            entry.summary.orEmpty().contains(context.getString(R.string.need_restart_scope)),
        )
    }

    @Test
    fun `QuickEntryPage gates Hide Apps shortcut on safecenter intent resolution`() {
        val hiddenEntry = buildQuickEntryRow("quick_entry_app_hide")
        assertNotNull("快捷入口页应声明 quick_entry_app_hide 行", hiddenEntry)
        assertFalse("未解析到目标 Activity 时不应展示应用隐藏快捷入口", hiddenEntry!!.visible)

        val component = ComponentName(
            "com.oplus.safecenter",
            "com.oplus.safecenter.privacy.view.ExchangePasswordActivity",
        )
        val filter = IntentFilter("com.oplus.safe.action.APP_HIDE_LIST_ACTIVITY").apply {
            addCategory(Intent.CATEGORY_DEFAULT)
        }
        Shadows.shadowOf(context.packageManager).apply {
            addActivityIfNotPresent(component)
            addIntentFilterForActivity(component, filter)
        }

        val visibleEntry = buildQuickEntryRow("quick_entry_app_hide")
        assertNotNull("解析后快捷入口页仍应包含 quick_entry_app_hide 行", visibleEntry)
        assertTrue("解析到目标 Activity 后应展示应用隐藏快捷入口", visibleEntry!!.visible)
    }

    /** 按 QuickEntryPage 的 DSL 构建条目表，并返回指定 itemKey 对应的行定义。 */
    private fun buildQuickEntryRow(itemKey: String) =
        PrefPageBuilder(PrefState.of(context, QuickEntryPage.spec.prefsName)).apply {
            context = this@HideAppHideEntryTest.context
            beginBuild()
            QuickEntryPage.spec.content(this)
            computeSegments()
        }.entries.firstOrNull { it.itemKey == itemKey }
}