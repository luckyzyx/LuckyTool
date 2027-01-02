package com.luckyzyx.luckytool.hook.scopes.safecenter

import android.content.ContentResolver
import android.content.Context
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import com.highcapable.yukihookapi.hook.log.YLog
import java.util.concurrent.atomic.AtomicBoolean

/**
 * 协调安全中心与系统设置两端的「应用隐藏」设置搜索索引状态。
 *
 * 安全中心（全量索引重建）与系统设置（增量索引同步）私有存储互不可见，因此按用户共享
 * 一项 Settings.Secure 待恢复标记，并兼容旧版仅写在设置 DE 存储中的标记；
 * 关闭开关时先向安全中心原生 Provider 核验条目确应可见，再发 `;enable` 恢复，避免误启原生已排除条目。
 */
internal object AppHideSearchIndex {

    /** 跨进程共享的待恢复标记键名（写入 Settings.Secure，按当前用户隔离） */
    private const val PENDING = "luckytool_app_hide_search_pending"

    /** 设置搜索数据库中安全中心「应用隐藏」条目的唯一索引键 */
    private const val KEY = "safecenter_app_protect_hide_list_page"

    /** 安全中心应用加密/隐藏搜索提供者的 authority */
    private const val AUTHORITY = "com.coloros.safecenter.appencrypt.search.indexing"

    /** SearchIndexablesContract 游标中索引键对应的列名 */
    private const val COLUMN_KEY = "key"

    /** 旧版仅在系统设置 DE 存储记录隐藏状态的私有偏好文件名 */
    private const val LEGACY_PREFS_NAME = "luckytool_hide_app_hide_sync"

    /** 旧版私有偏好中表示已隐藏安全中心条目的布尔键名 */
    private const val LEGACY_KEY_HIDDEN = "safecenter_hidden"

    /** OplusSearchProvider 增量更新非索引键的 call 方法名 */
    private const val METHOD_UPDATE_NONINDEX = "update_nonindex"

    /** update_nonindex 参数键：目标搜索提供者 authority */
    private const val EXTRA_UPDATE_AUTHORITY = "update_authority"

    /** update_nonindex 参数键：逗号分隔的键表达式列表 */
    private const val EXTRA_NONINDEX_KEYS = "nonindex_keys"

    /** update_nonindex 返回结果中表示数据库更新是否成功的布尔键 */
    private const val EXTRA_UPDATE_NONINDEX_RESULT = "update_nonindex_result"

    /** 安全中心原始搜索条目查询 URI，用于恢复前核验条目仍存在于原生结果 */
    private val rawUri = Uri.parse("content://$AUTHORITY/settings/indexables_raw")

    /** 安全中心非索引键查询 URI，用于恢复前核验条目未被原生排除 */
    private val excludedUri = Uri.parse("content://$AUTHORITY/settings/non_indexables_key")

    /** SettingsIntelligence 增量更新非索引键的 ContentProvider URI */
    private val updateUri = Uri.parse("content://com.android.settings.intelligence.OplusSearchProvider")

    /** 防止同一设置进程内并发 Binder 线程重复发起增量同步 IPC */
    private val syncing = AtomicBoolean()

    /**
     * 在安全中心全量索引重建的 queryNonIndexableKeys 游标中追加「应用隐藏」搜索键。
     * 仅当原生结果尚未排除该键且成功登记待恢复标记时才写入，避免产生无法恢复的隐藏状态。
     */
    fun hideOnRebuild(context: Context, cursor: MatrixCursor) {
        runCatching {
            val column = cursor.getColumnIndex(COLUMN_KEY)
            if (column < 0 || cursor.containsKey(column)) return
            // 全量索引可能先于设置进程运行，无法登记恢复责任时保留原生结果。
            val resolver = context.contentResolver
            if (Settings.Secure.getInt(resolver, PENDING, 0) != 1 &&
                !Settings.Secure.putInt(resolver, PENDING, 1)
            ) return
            val row = arrayOfNulls<Any?>(cursor.columnCount)
            row[column] = KEY
            cursor.addRow(row)
        }.onFailure { YLog.error("AppHideSearchIndex -> 全量索引处理失败", it) }
    }

    /**
     * 在系统设置增量索引阶段同步安全中心「应用隐藏」条目的启用状态。
     * 同一设置进程的开关值固定，并发查询直接跳过重复 IPC；开启时通知禁用并登记待恢复标记，
     * 关闭时仅在存在待恢复标记且原生安全中心确认可见的前提下发送 `;enable` 并清理标记。
     */
    fun sync(context: Context, hide: Boolean) {
        if (!syncing.compareAndSet(false, true)) return
        try {
            val resolver = context.contentResolver
            val pending = runCatching {
                Settings.Secure.getInt(resolver, PENDING, 0) == 1
            }.getOrDefault(false)
            // 兼容旧版仅在设置进程登记的未完成恢复，以及共享标记写入失败的情况。
            val legacy = context.createDeviceProtectedStorageContext()
                .getSharedPreferences(LEGACY_PREFS_NAME, Context.MODE_PRIVATE)
            if (!hide) {
                if (!pending && !legacy.getBoolean(LEGACY_KEY_HIDDEN, false)) return
                // 必须由当前原生结果确认可见。查询失败、条目消失或仍被排除时均不强制启用。
                if (resolver.hasKey(rawUri) != true || resolver.hasKey(excludedUri) != false) return
            }
            val args = Bundle().apply {
                putString(EXTRA_UPDATE_AUTHORITY, AUTHORITY)
                putString(EXTRA_NONINDEX_KEYS, if (hide) KEY else "$KEY;enable")
            }
            val result = resolver.call(updateUri, METHOD_UPDATE_NONINDEX, null, args)
            if (result?.getBoolean(EXTRA_UPDATE_NONINDEX_RESULT) != true) return
            if (hide) {
                if (!pending && !runCatching { Settings.Secure.putInt(resolver, PENDING, 1) }.getOrDefault(false)) {
                    legacy.edit().putBoolean(LEGACY_KEY_HIDDEN, true).apply()
                }
            } else {
                // 共享标记清理失败不影响旧版 DE 标记清理，避免本地残留状态反复触发查询
                if (pending) {
                    runCatching { Settings.Secure.putString(resolver, PENDING, null) }
                        .onFailure { YLog.error("AppHideSearchIndex -> 清理共享恢复标记失败", it) }
                }
                if (legacy.contains(LEGACY_KEY_HIDDEN)) {
                    legacy.edit().remove(LEGACY_KEY_HIDDEN).apply()
                }
            }
        } catch (e: Exception) {
            YLog.error("AppHideSearchIndex -> 增量索引同步失败", e)
        } finally {
            syncing.set(false)
        }
    }

    /**
     * 查询指定 URI 返回的游标中是否包含安全中心「应用隐藏」键。
     * 查询返回空游标或缺少 key 列时返回 null，供调用方按未知状态保守处理。
     */
    private fun ContentResolver.hasKey(uri: Uri): Boolean? =
        query(uri, null, null, null, null)?.use { cursor ->
            val column = cursor.getColumnIndex(COLUMN_KEY)
            if (column < 0) null else cursor.containsKey(column)
        }

    /**
     * 检查游标指定列是否已包含安全中心「应用隐藏」键，并在结束后恢复原游标位置。
     */
    private fun Cursor.containsKey(column: Int): Boolean {
        val original = position
        try {
            moveToPosition(-1)
            while (moveToNext()) if (getString(column) == KEY) return true
            return false
        } finally {
            moveToPosition(original)
        }
    }
}