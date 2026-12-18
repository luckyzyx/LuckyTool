package com.luckyzyx.luckytool.hook.scopes.launcher

import com.highcapable.kavaref.KavaRef.Companion.asResolver
import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.yukihookapi.extension.kavaref.hook
import com.highcapable.yukihookapi.extension.kavaref.toClass
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.highcapable.yukihookapi.hook.log.YLog

/**
 * 禁用长按应用图标弹出的二级菜单：拦截桌面 `PopupDataProvider.getNotificationKeysForItem`，
 * 在计算通知项前把图标项的快捷方式计数 `mAddShortcutCount` 清零，使宿主不追加长按菜单项。
 * 运行在桌面宿主进程。
 */
object DisableLongPressAppIconSecondaryMenu : YukiBaseHooker() {

    /**
     * 定位 `PopupDataProvider` 并挂 before 拦截；回调内字段查找用 `firstFieldOrNull`，
     * 字段缺失或写入失败只记日志并放行原实现。
     */
    override fun onHook() {
        //Source OplusPopupContainerWithArrow -> PopupDataProvider
        "com.android.launcher3.popup.PopupDataProvider".toClass().resolve().apply {
            firstMethod {
                name = "getNotificationKeysForItem"
                returnType = List::class
            }.hook {
                before {
                    val itemInfo = firstArg().get() ?: return@before
                    // 回调里按实例查找字段，缺失时不能抛错：保留原计数，让宿主按原逻辑生成菜单
                    val countField = runCatching {
                        itemInfo.asResolver().firstFieldOrNull {
                            name = "mAddShortcutCount"; superclass()
                        }
                    }.getOrNull()
                    if (countField == null) {
                        YLog.debug("DisableLongPressAppIconSecondaryMenu -> 未找到 mAddShortcutCount，跳过")
                        return@before
                    }
                    runCatching { countField.set(0) }
                        .onFailure { YLog.debug("DisableLongPressAppIconSecondaryMenu -> 清零 mAddShortcutCount 失败", it) }
                }
            }
        }
    }
}