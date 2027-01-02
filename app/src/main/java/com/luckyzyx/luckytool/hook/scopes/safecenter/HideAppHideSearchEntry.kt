package com.luckyzyx.luckytool.hook.scopes.safecenter

import android.content.ContentProvider
import android.database.Cursor
import android.database.MatrixCursor
import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.kavaref.extension.ArrayClass
import com.highcapable.yukihookapi.extension.kavaref.intercept
import com.highcapable.yukihookapi.extension.kavaref.toClass
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker

/**
 * 隐藏设置搜索中的安全中心「应用隐藏」全量索引条目，运行在安全中心主进程（com.oplus.safecenter）。
 *
 * 拦截 AppEncryptSettingsSearchProvider.queryNonIndexableKeys，在全量索引重建阶段将
 * safecenter_app_protect_hide_list_page 标记为不可索引，并经由 [AppHideSearchIndex] 登记跨进程恢复标记；
 * 增量索引的同步与关闭恢复由设置进程的 HideAppHideSearchInSettings 承接。
 */
object HideAppHideSearchEntry : YukiBaseHooker() {

    /** 安全中心暴露给设置搜索的 SearchIndexablesProvider 类名 */
    private const val APP_ENCRYPT_SEARCH_PROVIDER =
        "com.oplus.safecenter.privacy.AppEncryptSettingsSearchProvider"

    /** 过滤非主进程后挂载安全中心搜索非索引键查询 hook。 */
    override fun onHook() {
        val process = runCatching { processName }.getOrNull().orEmpty()
        // AppEncryptSettingsSearchProvider 仅声明在安全中心主进程，跳过 :ui 子进程；取不到进程名时保守装载
        if (process.isNotEmpty() && process != packageName) return
        hookSearchNonIndexableKeys()
    }

    /**
     * 拦截 queryNonIndexableKeys，在原生返回的 MatrixCursor 中补入应用隐藏搜索键。
     * 仅在成功获取到宿主 Provider Context 且返回 MatrixCursor 时委托 [AppHideSearchIndex.hideOnRebuild] 处理。
     */
    private fun hookSearchNonIndexableKeys() {
        //Source AppEncryptSettingsSearchProvider (C16)
        APP_ENCRYPT_SEARCH_PROVIDER.toClass().resolve().apply {
            firstMethod {
                name = "queryNonIndexableKeys"
                parameters(ArrayClass(String::class))
                returnType = Cursor::class
            }.intercept {
                proceed().also { result ->
                    val cursor = result as? MatrixCursor ?: return@also
                    val context = (instance as? ContentProvider)?.context ?: return@also
                    AppHideSearchIndex.hideOnRebuild(context, cursor)
                }
            }
        }
    }
}