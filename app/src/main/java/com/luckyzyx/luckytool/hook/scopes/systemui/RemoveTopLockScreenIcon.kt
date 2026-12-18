package com.luckyzyx.luckytool.hook.scopes.systemui

import android.view.View
import androidx.core.view.isVisible
import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.kavaref.extension.VariousClass
import com.highcapable.yukihookapi.extension.kavaref.hook
import com.highcapable.yukihookapi.extension.kavaref.toClassOrNull
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker

/**
 * 隐藏锁屏顶部的锁图标。
 *
 * 覆盖两条宿主实现路径：C12/C13 的 LockIcon 直接阻止图标可见；C14 起的 LockIconView/OplusLockIconView
 * 在构造完成和 setVisibility 时强制隐藏，避免控制器再次把它显示出来。
 */
object RemoveTopLockScreenIcon : YukiBaseHooker() {
    /** 按版本分别 hook 旧版 LockIcon 与新版 LockIconView 的显隐逻辑。 */
    override fun onHook() {
        //Source LockIcon (C12 C13唯一实现)
        "com.android.systemui.statusbar.phone.LockIcon".toClassOrNull()?.resolve()?.apply {
            firstMethod { name = "updateIconVisibility" }.hook {
                before {
                    firstArg().set(false)
                }
            }
        }

        //Source LockIconView (C14 C15) OplusLockIconView (C16 C17)
        //注意: VariousClass 默认加载器在本环境不指向宿主, 必须显式传入 hostClassLoader
        val lockIconView = VariousClass(
            "com.android.keyguard.LockIconView",
            "com.android.keyguard.OplusLockIconView"
        ).toClassOrNull() ?: return

        lockIconView.resolve().apply {
            //构造完成即隐藏图标本体与背景圆, 覆盖初始可见的场景
            firstConstructor {}.hook {
                after {
                    instance<View>().isVisible = false
                }
            }
            //C14-C17所有控制器显隐均通过 mView.setVisibility, 统一强制 INVISIBLE
            //(仅限本类实例, 父类方法全局生效故需过滤)
            firstMethod {
                name = "setVisibility"
                parameters(Int::class)
                superclass()
            }.hook {
                before {
                    if (instance<View>().javaClass == lockIconView) firstArg().set(4)
                }
            }
        }
    }
}