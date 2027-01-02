package com.luckyzyx.luckytool.hook.scopes.settings

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.database.MatrixCursor
import android.net.Uri
import android.os.Bundle
import androidx.test.core.app.ApplicationProvider
import com.luckyzyx.luckytool.hook.scopes.safecenter.AppHideSearchIndex
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * 验证 [AppHideSearchIndex] 在安全中心全量重建与系统设置增量同步之间的状态一致性：
 * 1. 全量重建写入的共享待恢复标记在设置私有数据丢失后仍能触发恢复；
 * 2. 原生已排除、缺失或 schema 异常的条目不会被误强制启用；
 * 3. 瞬时失败的增量隐藏不伪造恢复标记，瞬时失败的恢复会自动重试直至成功并清理共享与旧版标记。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class AppHideSearchIndexTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val legacy = context.createDeviceProtectedStorageContext()
        .getSharedPreferences("luckytool_hide_app_hide_sync", Context.MODE_PRIVATE)
    private val native = Robolectric.setupContentProvider(SearchProvider::class.java, AUTHORITY)
    private val search = Robolectric.setupContentProvider(
        SearchProvider::class.java, "com.android.settings.intelligence.OplusSearchProvider",
    )

    @Test
    fun `full rebuild alone can be restored after settings private data is lost`() {
        MatrixCursor(arrayOf("key", "extra")).use { cursor ->
            cursor.addRow(arrayOf("lock", "untouched"))
            cursor.moveToFirst()
            AppHideSearchIndex.hideOnRebuild(context, cursor)
            assertEquals(0, cursor.position)
            assertEquals("lock", cursor.getString(0))
            assertEquals("untouched", cursor.getString(1))
            assertTrue(cursor.moveToNext())
            assertEquals(KEY, cursor.getString(0))
            assertTrue(cursor.isNull(1))
        }
        legacy.edit().clear().commit()
        AppHideSearchIndex.sync(context, hide = false)
        AppHideSearchIndex.sync(context, hide = false)
        assertEquals(listOf("$KEY;enable"), search.updates)
        assertEquals(2, native.cursors.size)
        assertTrue(native.cursors.all { it.isClosed })
    }

    @Test
    fun `native exclusions are preserved without claiming a full rebuild change`() {
        MatrixCursor(arrayOf("key")).use { cursor ->
            cursor.addRow(arrayOf(KEY))
            AppHideSearchIndex.hideOnRebuild(context, cursor)
            assertEquals(1, cursor.count)
            assertEquals(-1, cursor.position)
        }
        AppHideSearchIndex.sync(context, hide = false)
        assertTrue(native.cursors.isEmpty())
        assertTrue(search.updates.isEmpty())
    }

    @Test
    fun `failed incremental hide does not create a restore request or erase a full rebuild`() {
        search.succeed = false
        AppHideSearchIndex.sync(context, hide = true)
        AppHideSearchIndex.sync(context, hide = false)
        assertTrue(native.cursors.isEmpty())
        assertEquals(listOf(KEY), search.updates)
        MatrixCursor(arrayOf("key")).use { AppHideSearchIndex.hideOnRebuild(context, it) }
        AppHideSearchIndex.sync(context, hide = true)
        search.succeed = true
        AppHideSearchIndex.sync(context, hide = false)
        assertEquals(listOf(KEY, KEY, "$KEY;enable"), search.updates)
    }

    @Test
    fun `incremental hide survives settings data loss and retries failed restore only until success`() {
        AppHideSearchIndex.sync(context, hide = true)
        legacy.edit().clear().commit()
        search.succeed = false
        AppHideSearchIndex.sync(context, hide = false)
        search.succeed = true
        repeat(2) { AppHideSearchIndex.sync(context, hide = false) }
        assertEquals(listOf(KEY, "$KEY;enable", "$KEY;enable"), search.updates)
    }

    @Test
    fun `do not enable an excluded missing or unverifiable native entry`() {
        native.excluded = true
        AppHideSearchIndex.sync(context, hide = true)
        AppHideSearchIndex.sync(context, hide = false)
        native.excluded = false
        native.rawPresent = false
        AppHideSearchIndex.sync(context, hide = false)
        native.rawPresent = true
        native.invalidSchema = true
        AppHideSearchIndex.sync(context, hide = false)
        assertEquals(listOf(KEY), search.updates)
        native.invalidSchema = false
        AppHideSearchIndex.sync(context, hide = false)
        assertEquals(listOf(KEY, "$KEY;enable"), search.updates)
        assertTrue(native.cursors.all { it.isClosed })
    }

    @Test
    fun `legacy pending flag also requires native confirmation and is cleared on success`() {
        legacy.edit().putBoolean("safecenter_hidden", true).commit()
        native.excluded = true
        AppHideSearchIndex.sync(context, hide = false)
        assertTrue(search.updates.isEmpty())
        native.excluded = false
        repeat(2) { AppHideSearchIndex.sync(context, hide = false) }
        assertEquals(listOf("$KEY;enable"), search.updates)
        assertTrue(!legacy.contains("safecenter_hidden"))
    }

    /** 模拟安全中心原生查询与 OplusSearchProvider 增量更新接口的测试桩。 */
    class SearchProvider : ContentProvider() {
        var rawPresent = true
        var excluded = false
        var invalidSchema = false
        var succeed = true
        val updates = mutableListOf<String>()
        val cursors = mutableListOf<MatrixCursor>()

        override fun onCreate() = true

        override fun query(
            uri: Uri, projection: Array<out String>?, selection: String?,
            selectionArgs: Array<out String>?, sortOrder: String?,
        ): MatrixCursor {
            val cursor = when (uri.path) {
                "/settings/indexables_raw" -> MatrixCursor(arrayOf("title", "key")).apply {
                    addRow(arrayOf("应用锁", "lock"))
                    if (rawPresent) addRow(arrayOf("应用隐藏", KEY))
                }
                "/settings/non_indexables_key" -> MatrixCursor(arrayOf(if (invalidSchema) "other" else "key")).apply {
                    if (excluded) addRow(arrayOf(KEY))
                }
                else -> error("Unexpected query $uri")
            }
            cursors.add(cursor)
            return cursor
        }

        override fun call(method: String, arg: String?, extras: Bundle?): Bundle {
            assertEquals("update_nonindex", method)
            assertEquals(AUTHORITY, extras?.getString("update_authority"))
            updates.add(requireNotNull(extras?.getString("nonindex_keys")))
            return Bundle().apply { putBoolean("update_nonindex_result", succeed) }
        }

        override fun getType(uri: Uri): String? = null
        override fun insert(uri: Uri, values: ContentValues?): Uri? = error("Unexpected insert")
        override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?) = error("Unexpected delete")
        override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?) =
            error("Unexpected update")
    }

    private companion object {
        const val AUTHORITY = "com.coloros.safecenter.appencrypt.search.indexing"
        const val KEY = "safecenter_app_protect_hide_list_page"
    }
}