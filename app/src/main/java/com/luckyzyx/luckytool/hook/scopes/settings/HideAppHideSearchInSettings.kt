package com.luckyzyx.luckytool.hook.scopes.settings

import android.content.ContentProvider
import android.database.Cursor
import android.database.MatrixCursor
import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.kavaref.extension.ArrayClass
import com.highcapable.yukihookapi.extension.kavaref.intercept
import com.highcapable.yukihookapi.extension.kavaref.toClass
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.luckyzyx.luckytool.hook.scopes.safecenter.AppHideSearchIndex
import com.luckyzyx.luckytool.utils.ModulePrefs

/**
 * 同步隐藏或恢复设置顶部搜索中的「应用隐藏」条目，运行在系统设置主进程（com.android.settings）。
 *
 * 设置主进程在重启作用域后读取一次开关：
 * 1. 开关开启时在 SettingsSearchIndexablesProvider.queryNonIndexableKeys 返回结果中补入
 *    人脸/指纹页的应用隐藏搜索键，并经由 [AppHideSearchIndex.sync] 同步禁用安全中心条目；
 * 2. 开关关闭时保持原生生物识别搜索键不变，并委托 [AppHideSearchIndex.sync] 恢复此前禁用的安全中心条目。
 */
object HideAppHideSearchInSettings : YukiBaseHooker() {

    /** 功能开关在 ModulePrefs 中的键名 */
    private const val PREF_KEY = "hide_app_hide_entry"

    /** 系统设置暴露给设置搜索的 SearchIndexablesProvider 类名 */
    private const val SETTINGS_SEARCH_PROVIDER =
        "com.android.settings.search.SettingsSearchIndexablesProvider"

    /** SearchIndexablesContract 非索引键游标中键名对应的列名 */
    private const val COLUMN_KEY = "key"

    /** 系统设置搜索中包含「应用隐藏」字样的生物识别子项索引键列表 */
    internal val SETTINGS_APP_HIDE_SEARCH_KEYS = listOf(
        "face_app_hidden",
        "multiple_face_app_hidden",
        "fingerprint_app_hidden",
    )

    /** 过滤非主进程后读取当前开关并挂载设置搜索非索引键查询 hook。 */
    override fun onHook() {
        val process = runCatching { processName }.getOrNull().orEmpty()
        // SettingsSearchIndexablesProvider 仅在设置主进程运行，跳过 :background 子进程；取不到进程名时保守装载
        if (process.isNotEmpty() && process != packageName) return
        val hide = preferences(ModulePrefs).getBoolean(PREF_KEY, false)
        hookSearchNonIndexableKeys(hide)
    }

    /**
     * 拦截 SettingsSearchIndexablesProvider.queryNonIndexableKeys，按开关追加生物识别键并同步安全中心索引。
     * 无论开关开或关都走 [AppHideSearchIndex.sync]，未曾隐藏且关闭时内部会直接短路返回。
     */
    private fun hookSearchNonIndexableKeys(hide: Boolean) {
        //Source SettingsSearchIndexablesProvider (C16)
        SETTINGS_SEARCH_PROVIDER.toClass().resolve().apply {
            firstMethod {
                name = "queryNonIndexableKeys"
                parameters(ArrayClass(String::class))
                returnType = Cursor::class
            }.intercept {
                proceed().also { result ->
                    if (hide && result is MatrixCursor) {
                        appendNonIndexableKeys(result, SETTINGS_APP_HIDE_SEARCH_KEYS)
                    }
                    val context = (instance as? ContentProvider)?.context ?: return@also
                    AppHideSearchIndex.sync(context, hide)
                }
            }
        }
    }

    /**
     * 向 queryNonIndexableKeys 返回的 MatrixCursor 末尾追加尚未存在的不可索引键。
     * 通过 key 列名定位写入列并在扫描去重后恢复原游标位置；缺少 key 列时安全跳过。
     */
    internal fun appendNonIndexableKeys(cursor: MatrixCursor, keys: List<String>) {
        val column = cursor.getColumnIndex(COLUMN_KEY)
        if (column < 0) return
        val existing = HashSet<String>()
        val original = cursor.position
        try {
            cursor.moveToPosition(-1)
            while (cursor.moveToNext()) {
                cursor.getString(column)?.let(existing::add)
            }
        } finally {
            cursor.moveToPosition(original)
        }
        val columnCount = cursor.columnCount
        keys.forEach { key ->
            if (!existing.add(key)) return@forEach
            val row = arrayOfNulls<Any?>(columnCount)
            row[column] = key
            cursor.addRow(row)
        }
    }
}