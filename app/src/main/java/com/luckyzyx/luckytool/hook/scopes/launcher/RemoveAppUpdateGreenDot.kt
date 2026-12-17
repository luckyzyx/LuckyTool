package com.luckyzyx.luckytool.hook.scopes.launcher

import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.yukihookapi.extension.kavaref.intercept
import com.highcapable.yukihookapi.extension.kavaref.toClass
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.luckyzyx.luckytool.utils.ModulePrefs

/**
 * 移除桌面应用图标上的更新绿点。
 * 在桌面进程加载，仅当显示模式设置为隐藏绿点时拦截 BubbleTextView 的绿点判断并固定返回 false。
 */
object RemoveAppUpdateGreenDot : YukiBaseHooker() {
    /** 读取绿点显示模式，模式为 2 时拦截绿点判断方法，其它模式不注册任何 hook。 */
    override fun onHook() {
        val mode = preferences(ModulePrefs).getString("set_app_update_dot_display_mode", "0")
        if (mode != "2") return

        //Source BubbleTextView
        "com.android.launcher3.BubbleTextView".toClass().resolve().apply {
            firstMethod { name = "isShouldShowGreenDot" }.intercept { false }
        }
    }
}