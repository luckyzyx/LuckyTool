package com.luckyzyx.luckytool.listener

import com.luckyzyx.luckytool.data.AppIntentInfo

/**
 * Intent 条目选择回调接口：选择页在用户确认后通过它把勾选的 AppIntentInfo 列表交回调用方。
 */
interface OnSelectIntentInfoListener {
    /** 回传本次勾选的 intent 条目列表，在 UI 回调线程调用 */
    fun resultSelectIntentInfos(list: ArrayList<AppIntentInfo>)
}