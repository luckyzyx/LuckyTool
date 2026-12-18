package com.luckyzyx.luckytool.hook.scopes.launcher

import android.view.View
import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.yukihookapi.extension.kavaref.hook
import com.highcapable.yukihookapi.extension.kavaref.toClass
import com.highcapable.yukihookapi.extension.kavaref.toClassOrNull
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.highcapable.yukihookapi.hook.log.YLog
import com.luckyzyx.luckytool.utils.ModulePrefs

/**
 * 自定义桌面默认首页：读取模块设置的首页页码，在桌面初始化、首次 resume 与回到默认页时
 * 把当前页切到目标页，并回写 `Workspace.DEFAULT_PAGE` 供宿主其它判定读取。
 * 运行在桌面宿主进程；目标页未设置或为负数时不安装 hook。
 */
object CustomDesktopDefaultHomePage : YukiBaseHooker() {

    /**
     * 解析宿主 Workspace/PagedView/Launcher 的字段与方法并挂三处 hook：
     * `initWorkspace`（旧版启动初始化）用经典 before/after 同时改静态字段与当前页；
     * `onResume`（新版启动落地）在首次 resume 后 post 一次校正；
     * `moveToDefaultScreen`（回默认页）结束后再校正一次。
     */
    override fun onHook() {
        val page = preferences(ModulePrefs).getString("custom_desktop_default_home_page", "0")
        val targetPage = page.toIntOrNull() ?: return
        if (targetPage < 0) return

        val workspaceClass = "com.android.launcher3.Workspace".toClass().resolve()
        // 首页字段与切页方法在各版本桌面里都在，取不到说明 hook 点已变化，
        // 交给 KavaRef 抛出，避免静默不生效
        val defaultPage = workspaceClass.firstField { name = "DEFAULT_PAGE" }
        val currentPage = workspaceClass.firstFieldOrNull { name = "mCurrentPage"; superclass() }

        val pagedViewClass = "com.android.launcher3.PagedView".toClass().resolve()
        val getNextPage = pagedViewClass.firstMethod { name = "getNextPage"; emptyParameters() }
        val snapToPage = pagedViewClass.firstMethod { name = "snapToPage"; parameterCount = 1 }

        // 把当前页切到用户设定值，并回写 DEFAULT_PAGE 供宿主的其它判定读取
        // 解析器只能绑定一次实例，这里的调用点在多个回调里复用同一份解析器，
        // 所以每次都用 copy() 取新解析器，否则第二次会抛 Instance already set；
        // 回调内异常只记日志，避免影响宿主翻页流程
        fun applyTarget(instance: Any?) {
            runCatching {
                val next = getNextPage.copy().of(instance).invoke<Int>() ?: return@runCatching
                if (next == targetPage) return@runCatching
                snapToPage.copy().of(instance).invoke(targetPage)
            }.onFailure { YLog.debug("CustomDesktopDefaultHomePage -> 切换默认页失败", it) }
        }

        // 启动初始化：宿主 17 之前的实现在 initWorkspace() 里定首页，新版没有这个方法
        workspaceClass.firstMethodOrNull { name = "initWorkspace"; emptyParameters() }?.hook {
            before {
                runCatching { defaultPage.set(targetPage) }
                    .onFailure { YLog.debug("CustomDesktopDefaultHomePage -> 写入 DEFAULT_PAGE 失败", it) }
            }
            after {
                runCatching { currentPage?.copy()?.of(instance)?.set(targetPage) }
                    .onFailure { YLog.debug("CustomDesktopDefaultHomePage -> 写入 mCurrentPage 失败", it) }
            }
        }

        // 启动落地：宿主 17 起首页在 Workspace 构造里定，构造时页面还没有测量，
        // 改在进程内首次 resume 结束后校正一次；之后再翻页不会被拽回
        var applied = false
        val launcherClass = "com.android.launcher3.Launcher".toClass().resolve()
        val getWorkspace = launcherClass.firstMethod { name = "getWorkspace"; emptyParameters() }
        launcherClass.firstMethod { name = "onResume"; emptyParameters() }.hook {
            after {
                if (applied) return@after
                applied = true
                runCatching {
                    defaultPage.set(targetPage)
                    val workspace = getWorkspace.copy().of(instance).invoke<Any>()
                    (workspace as? View)?.post {
                        // post 到主线程队列的任务异常不能逃逸到宿主
                        runCatching { applyTarget(workspace) }
                            .onFailure { YLog.debug("CustomDesktopDefaultHomePage -> post 切页失败", it) }
                    }
                }.onFailure { YLog.debug("CustomDesktopDefaultHomePage -> onResume 校正首页失败", it) }
            }
        }

        // 回到默认页：宿主在 moveToDefaultScreen() 内用自己的规则覆盖 DEFAULT_PAGE 并切页，
        // 所以在该方法结束后再切一次，并回写 DEFAULT_PAGE
        val moveToDefaultScreen =
            "com.android.launcher3.OplusWorkspace".toClassOrNull()?.resolve()
                ?.firstMethodOrNull { name = "moveToDefaultScreen"; emptyParameters() }
                ?: "com.android.launcher3.Workspace".toClass().resolve()
                    .firstMethod { name = "moveToDefaultScreen"; emptyParameters() }
        moveToDefaultScreen.hook {
            before {
                runCatching { defaultPage.set(targetPage) }
                    .onFailure { YLog.debug("CustomDesktopDefaultHomePage -> 写入 DEFAULT_PAGE 失败", it) }
            }
            after {
                runCatching { defaultPage.set(targetPage) }
                    .onFailure { YLog.debug("CustomDesktopDefaultHomePage -> 回写 DEFAULT_PAGE 失败", it) }
                applyTarget(instance)
            }
        }
    }
}