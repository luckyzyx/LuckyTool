package com.luckyzyx.luckytool.hook.scopes.systemui

import android.content.Context
import android.widget.ImageView
import androidx.core.view.isVisible
import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.kavaref.extension.classOf
import com.highcapable.yukihookapi.extension.kavaref.hook
import com.highcapable.yukihookapi.extension.kavaref.toClass
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.highcapable.yukihookapi.hook.log.YLog
import com.luckyzyx.luckytool.utils.PackageUtils

/**
 * 让 SystemUI Toast 显示应用图标，运行在 SystemUI 进程。
 * 拦截 Toast 构造器，在构造完成后按包名（构造器里唯一的 String 参数）取应用图标，
 * 写入宿主图标 View 并设为可见；取不到 Context、图标 View 或包名图标时保持宿主原样。
 */
object ForceShowToastIcon : YukiBaseHooker() {

    /** 定位 OplusSystemUIToast 类，按构造器参数个数适配新旧版本并挂上图标填充逻辑。 */
    override fun onHook() {
        //Source OplusSystemUIToast
        "com.oplus.systemui.toast.OplusSystemUIToast".toClass().resolve().apply {
            //构造器 17.0.1 及以下是 7 参，17.0.2 起末尾追加 OplusToastBlurHelper 变成 8 参
            val constructor = firstConstructor { parameterCount { it in 7..8 } }
            //包名是构造器里唯一的 String 参数，按类型取下标，参数再变也不会错位
            val packNameIndex = constructor.self.parameterTypes.indexOf(classOf<String>())
            constructor.hook {
                after {
                    // 构造期字段可能仍为空，任一关键字段缺失都直接放行
                    val context = firstFieldOrNull { type = Context::class }?.of(instance)
                        ?.get<Context>() ?: run {
                        YLog.debug("ForceShowToastIcon -> 未找到 Context 字段，跳过")
                        return@after
                    }
                    val packName = arg(packNameIndex).get<String>() ?: ""
                    val mIconView = firstFieldOrNull { type = ImageView::class }?.of(instance)
                        ?.get<ImageView>() ?: run {
                        YLog.debug("ForceShowToastIcon -> 未找到图标 View，跳过")
                        return@after
                    }
                    val icon = PackageUtils(context.packageManager).getApplicationIcon(packName)
                        ?: return@after
                    // 替换成应用图标并取消隐藏，让 Toast 显示来源应用图标
                    mIconView.setImageDrawable(icon)
                    mIconView.isVisible = true
                }
            }
        }
    }
}