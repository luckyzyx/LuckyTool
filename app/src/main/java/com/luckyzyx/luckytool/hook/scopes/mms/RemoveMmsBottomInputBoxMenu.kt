package com.luckyzyx.luckytool.hook.scopes.mms

import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.yukihookapi.extension.kavaref.intercept
import com.highcapable.yukihookapi.extension.kavaref.toClass
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker

/**
 * 移除短信底部输入框上方的菜单项。
 * 在短信进程加载：拦截 MenuInfoBaseBean.getMenus，使其返回空列表，宿主按空菜单隐藏对应入口。
 */
object RemoveMmsBottomInputBoxMenu : YukiBaseHooker() {
    /** 拦截 getMenus 并固定返回空的 ArrayList。 */
    override fun onHook() {
        //Source MenuInfoBaseBean
        "com.opos.smart.mms.interfaces.netmsg.menu.MenuInfoBaseBean".toClass().resolve().apply {
            firstMethod {
                name = "getMenus"
                returnType = List::class
            }.intercept { ArrayList<Any>() } // 返回空列表，宿主不渲染任何附加菜单
        }
    }
}