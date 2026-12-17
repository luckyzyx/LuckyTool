package com.luckyzyx.luckytool.utils

import android.content.Context
import android.util.LruCache
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import com.highcapable.yukihookapi.hook.log.YLog
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext

/**
 * 功能列表的进程级图标缓存。IPC、尺寸归一化与阴影都在后台完成；
 * 行滑出后继续加载，回到页面直接复用位图，不在滚动时重新绘制。
 *
 * 对外接口只在主线程调用，位图尺寸来自 Compose 密度，避免自定义界面缩放导致模糊。
 */
object AppIconCache {
    /** 单个缓存项的加载状态；初始为 null，后台渲染完成后在主线程写入位图。 */
    private class Entry {
        /** 供 Compose 观察的位图状态，加载完成前为 null。 */
        val state: MutableState<ImageBitmap?> = mutableStateOf(null)
    }

    /** 以「密度:尺寸@来源」为键的 96 项 LRU 缓存；条目在加载期间就放入，避免并发重复请求。 */
    private val cache = LruCache<String, Entry>(96)
    /** 后台加载作用域：IO 执行 IPC 与绘制，状态回写切回主线程。 */
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    /** 限制同时进行的图标渲染数量，避免列表快速滚动时打满线程与锁。 */
    private val loadGate = Semaphore(3)

    /**
     * 获取指定应用的图标状态，并缓存到进程内。
     *
     * 首次请求会异步读取应用图标并渲染成 [size] 尺寸的位图；读取失败时回退到默认 Activity 图标。
     * @param context 用于取 ApplicationContext 与屏幕密度
     * @param packName 目标应用包名
     * @param size 期望的位图边长（像素）
     * @return 初始值为 null 的 Compose 状态，加载完成后在主线程更新
     */
    fun state(context: Context, packName: String, size: Int): State<ImageBitmap?> =
        load(context, "app:$packName", size) { appContext ->
            val drawable = try {
                appContext.packageManager.getApplicationInfo(packName, 0)
                    .loadUnbadgedIcon(appContext.packageManager)
            } catch (e: Exception) {
                // 应用被卸载或图标读取失败时退出，不让异常逃出后台任务
                LogUtils.e("AppIconCache", packName, e.toString())
                appContext.packageManager.defaultActivityIcon
            }
            FunctionIcons.render(appContext, drawable, size).asImageBitmap()
        }

    /**
     * 通用缓存加载入口：命中缓存直接复用状态，否则占位后异步渲染。
     *
     * 缓存键包含密度与尺寸，保证缩放变化后拿到对应分辨率的位图；渲染异常只记日志并留下 null 状态。
     */
    private fun load(
        context: Context,
        source: String,
        size: Int,
        render: (Context) -> ImageBitmap,
    ): State<ImageBitmap?> {
        val key = "${context.resources.configuration.densityDpi}:$size@$source"
        cache.get(key)?.let { return it.state }
        val entry = Entry()
        cache.put(key, entry)
        val appContext = context.applicationContext
        scope.launch {
            // 整个后台任务兜底：渲染之外的调度/写入异常也不能留给协程默认处理器导致进程崩溃
            runCatching {
                val bitmap = loadGate.withPermit {
                    try {
                        render(appContext)
                    } catch (e: Exception) {
                        LogUtils.e("AppIconCache", source, e.toString())
                        null
                    }
                }
                withContext(Dispatchers.Main.immediate) { entry.state.value = bitmap }
            }.onFailure { YLog.error(msg = "AppIconCache 加载图标失败: $source", e = it) }
        }
        return entry.state
    }
}