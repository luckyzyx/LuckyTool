package com.luckyzyx.luckytool.listener

import com.luckyzyx.luckytool.data.AppInfo

/**
 * 应用选择回调接口：选择页在用户确认后通过它把勾选的 AppInfo 列表交回调用方。
 */
interface OnSelectAppInfoListener {
    /** 回传本次勾选的应用信息列表，在 UI 回调线程调用 */
    fun resultSelectAppInfos(list: ArrayList<AppInfo>)
}