package com.luckyzyx.luckytool.hook.scopes.launcher

import android.content.Intent
import android.view.View
import android.widget.TextView
import com.highcapable.kavaref.KavaRef.Companion.asResolver
import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.yukihookapi.extension.kavaref.hook
import com.highcapable.yukihookapi.extension.kavaref.toClass
import com.highcapable.yukihookapi.extension.kavaref.toClassOrNull
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.highcapable.yukihookapi.hook.log.YLog
import com.luckyzyx.luckytool.utils.A13
import com.luckyzyx.luckytool.utils.AppUtils
import com.luckyzyx.luckytool.utils.SDK

/**
 * 长按桌面、最近任务或 Dock 上的应用图标直接打开应用详情页。
 * 在桌面进程加载，按宿主版本选择任务头、任务视图或 Dock 图标上的图标赋值入口，
 * 在赋值完成后给图标与标题绑定长按监听；目标字段/方法缺失时仅记日志跳过，不影响原有长按行为。
 */
object LongPressAppIconOpenAppDetails : YukiBaseHooker() {

    /** 任务卡头部视图的宿主类名，存在且带 setTitle(Task) 时优先使用它作为绑定入口。 */
    private const val TASK_HEADER = "com.oplus.quickstep.views.OplusTaskHeaderView"

    /** 探测可用的任务视图入口并注册长按监听，兼容任务头、旧任务视图实现与 Dock 图标三条路径。 */
    override fun onHook() {
        // 任务卡头部换成 OplusTaskHeaderView 后，绑定 Task 的入口是它的 setTitle(Task)；
        // 没有这个入口的版本仍走 OplusTaskViewImpl.setIcon
        val taskHeader = TASK_HEADER.toClassOrNull()?.takeIf {
            it.resolve().firstMethodOrNull { name = "setTitle"; parameterCount = 1 } != null
        }
        if (taskHeader != null) {
            // 标题没变化时宿主内部会提前返回，但 after 仍然执行，
            // 长按监听可以在这里按当前 Task 重新绑定
            taskHeader.resolve().apply {
                firstMethod { name = "setTitle"; parameterCount = 1 }.hook {
                    after {
                        val task = firstArg().get() ?: return@after
                        val iconView = firstMethodOrNull { name = "getTaskIcon" }?.of(instance)
                            ?.invoke<View>() ?: run {
                            YLog.debug("LongPressAppIconOpenAppDetails -> 任务头缺少 getTaskIcon，跳过")
                            return@after
                        }
                        val titleView = firstMethodOrNull { name = "getTitleTv" }?.of(instance)
                            ?.invoke<TextView>() ?: run {
                            YLog.debug("LongPressAppIconOpenAppDetails -> 任务头缺少 getTitleTv，跳过")
                            return@after
                        }
                        val key = task.asResolver().firstFieldOrNull { name = "key" }?.get()
                            ?: run {
                                YLog.debug("LongPressAppIconOpenAppDetails -> 任务缺少 key 字段，跳过")
                                return@after
                            }
                        val intent = key.asResolver().firstFieldOrNull { type = Intent::class }
                            ?.get<Intent>() ?: run {
                            YLog.debug("LongPressAppIconOpenAppDetails -> 任务 key 缺少 Intent 字段，跳过")
                            return@after
                        }
                        val packName = intent.component?.packageName ?: intent.`package`
                        val userId = task.asResolver().firstMethodOrNull { name = "getUserId" }
                            ?.invoke<Int>()
                            ?: key.asResolver().firstFieldOrNull { name = "userId" }?.get<Int>()
                        iconView.setLongClick(packName, userId)
                        titleView.setLongClick(packName, userId)
                    }
                }
            }
        } else {
            //Source OplusTaskViewImpl
            "com.android.quickstep.views.OplusTaskViewImpl".toClass().resolve().apply {
                firstMethod {
                    name = "setIcon"
                    parameterCount { it in 1..2 }
                }.hook {
                    after {
                        val headerView = firstMethodOrNull { name = "getHeaderView" }?.of(instance)
                            ?.invoke() ?: run {
                            YLog.debug("LongPressAppIconOpenAppDetails -> 任务视图缺少 getHeaderView，跳过")
                            return@after
                        }
                        val iconView = headerView.asResolver()
                            .firstMethodOrNull { name = "getTaskIcon" }?.invoke<View>() ?: run {
                            YLog.debug("LongPressAppIconOpenAppDetails -> 任务头缺少 getTaskIcon，跳过")
                            return@after
                        }
                        val titleView = headerView.asResolver().firstFieldOrNull {
                            name = if (SDK >= A13) "titleTv" else "mTitleView"
                        }?.get<TextView>() ?: run {
                            YLog.debug("LongPressAppIconOpenAppDetails -> 任务头缺少标题字段，跳过")
                            return@after
                        }
                        val task = firstMethodOrNull { name = "getTask"; superclass() }
                            ?.of(instance)?.invoke() ?: run {
                            YLog.debug("LongPressAppIconOpenAppDetails -> 任务视图缺少 getTask，跳过")
                            return@after
                        }
                        val key = task.asResolver().firstFieldOrNull { name = "key" }?.get()
                            ?: run {
                                YLog.debug("LongPressAppIconOpenAppDetails -> 任务缺少 key 字段，跳过")
                                return@after
                            }
                        val intent = key.asResolver().firstFieldOrNull { type = Intent::class }
                            ?.get<Intent>() ?: run {
                            YLog.debug("LongPressAppIconOpenAppDetails -> 任务 key 缺少 Intent 字段，跳过")
                            return@after
                        }
                        val packName = intent.component?.packageName ?: intent.`package`
                        val userId = task.asResolver().firstMethodOrNull { name = "getUserId" }
                            ?.invoke<Int>()
                            ?: key.asResolver().firstFieldOrNull { name = "userId" }?.get<Int>()
                        iconView.setLongClick(packName, userId)
                        titleView.setLongClick(packName, userId)
                    }
                }
            }
        }

        //Source DockIconView
        "com.oplus.quickstep.dock.DockIconView".toClass().resolve().apply {
            firstMethod {
                name = "setIcon"
                parameterCount = 1
            }.hook {
                after {
                    val task = firstMethodOrNull { name = "getTask" }?.of(instance)?.invoke()
                        ?: run {
                            YLog.debug("LongPressAppIconOpenAppDetails -> Dock 图标缺少 getTask，跳过")
                            return@after
                        }
                    val key = task.asResolver().firstFieldOrNull { name = "key" }?.get()
                        ?: run {
                            YLog.debug("LongPressAppIconOpenAppDetails -> Dock 任务缺少 key 字段，跳过")
                            return@after
                        }
                    val intent = key.asResolver().firstFieldOrNull { type = Intent::class }
                        ?.get<Intent>() ?: run {
                        YLog.debug("LongPressAppIconOpenAppDetails -> Dock 任务缺少 Intent 字段，跳过")
                        return@after
                    }
                    val packName = intent.component?.packageName ?: intent.`package`
                    val userId =
                        task.asResolver().firstMethodOrNull { name = "getUserId" }?.invoke<Int>()
                            ?: key.asResolver().firstFieldOrNull { name = "userId" }?.get<Int>()
                    instance<View>().setLongClick(packName, userId)
                }
            }
        }
    }

    /**
     * 给视图绑定长按监听，长按后打开该应用（含工作资料 userId）的详情页。
     * 包名为空时只消费长按事件，避免宿主继续弹出默认菜单。
     */
    private fun View.setLongClick(packName: String?, userId: Int? = 0) {
        setOnLongClickListener {
            packName?.let { its -> AppUtils(it.context).openAppDetailIntent(its, userId) }
            true
        }
    }
}