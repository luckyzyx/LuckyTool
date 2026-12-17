package com.luckyzyx.luckytool.listener

import android.content.pm.ActivityInfo

/**
 * Activity 选择回调接口：选择页在用户确认后通过它把勾选的 ActivityInfo 列表交回调用方。
 */
interface OnSelectActivityInfoListener {
    /** 回传本次勾选的 ActivityInfo 列表，在 UI 回调线程调用 */
    fun resultSelectActivityInfos(list: ArrayList<ActivityInfo>)
}