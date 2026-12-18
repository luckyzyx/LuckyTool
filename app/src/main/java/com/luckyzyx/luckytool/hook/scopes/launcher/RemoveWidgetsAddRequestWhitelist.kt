package com.luckyzyx.luckytool.hook.scopes.launcher

import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.kavaref.resolver.FieldResolver
import com.highcapable.yukihookapi.extension.kavaref.hook
import com.highcapable.yukihookapi.extension.kavaref.intercept
import com.highcapable.yukihookapi.extension.kavaref.toClass
import com.highcapable.yukihookapi.extension.kavaref.toClassOrNull
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.highcapable.yukihookapi.hook.log.YLog

/**
 * 允许所有应用向桌面添加小部件，不再受白名单限制。
 * 在桌面进程加载：存在 WidgetControlHelper 时直接拦截白名单判定返回 true；
 * 该判据被移除的新版本改为拦截 getAddItemPermissionState，在宿主已拒绝（返回值 1）且
 * 实例的 mRequestType 为 2 时把结果改为 2（询问用户），其余返回值保持宿主原样。
 */
object RemoveWidgetsAddRequestWhitelist : YukiBaseHooker() {
    /** 按宿主是否存在 WidgetControlHelper 选择对应的放行实现。 */
    override fun onHook() {
        //Source AddItemActivity
        val addItemActivity = "com.android.launcher3.dragndrop.AddItemActivity".toClass().resolve()
        //Source WidgetControlHelper
        // 白名单判据类在 17.x 已被移除，存不存在就是两条实现的分界
        if ("com.android.launcher3.widget.WidgetControlHelper".toClassOrNull() != null) {
            addItemActivity.firstMethod {
                name = "isAllowedAddWidget"
                parameterCount { it in 1..2 }
            }.intercept { true }
            return
        }
        // 17.x 把白名单判定搬进了 SecurityPermission，桌面只负责向
        // content://com.oplusos.provider.PermissionProvider 查询状态。
        // 宿主对不在白名单里的应用直接给 1（拒绝并显示拦截页），对白名单应用给 0 或 2，
        // 所以这里只把「直接拒绝」降级成「询问用户」，让所有应用都能发起添加请求，
        // 0 / 2 / 3 保持宿主原有表现，用户仍然会对每次添加做确认
        val requestType =
            addItemActivity.firstFieldOrNull { name = "mRequestType" }
                ?: run {
                    YLog.debug("RemoveWidgetsAddRequestWhitelist -> 缺少 mRequestType 字段，跳过白名单放行")
                    return
                }
        // 拦截器模式拿不到宿主实例上的 mRequestType，这里用经典模式在原实现跑完后改写返回值
        addItemActivity.firstMethod {
            name = "getAddItemPermissionState"
            parameterCount = 1
        }.hook {
            after {
                // 每次回调都传入新的宿主实例，复制 resolver 后再绑定，避免单实例绑定冲突
                val type = runCatching {
                    (requestType.copy() as FieldResolver<Any>).of(instance<Any>()).get<Int>()
                }.onFailure {
                    YLog.debug("RemoveWidgetsAddRequestWhitelist -> 读取 mRequestType 失败: " + it.message)
                }.getOrNull() ?: return@after
                if (type == 2 && result == 1) result = 2
            }
        }
    }
}