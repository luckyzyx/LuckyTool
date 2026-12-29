package com.luckyzyx.luckytool.ui.compose

import android.content.Context
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Android
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.BrightnessMedium
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material.icons.filled.PictureInPictureAlt
import androidx.compose.material.icons.filled.SignalCellularAlt
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import com.luckyzyx.luckytool.R
import com.luckyzyx.luckytool.ui.compose.components.PrefIndexItem
import com.luckyzyx.luckytool.ui.compose.PageRegistry
import com.luckyzyx.luckytool.ui.compose.PageSpec
import com.luckyzyx.luckytool.utils.AppIconCache
import com.luckyzyx.luckytool.utils.AppUtils
import com.luckyzyx.luckytool.utils.LogUtils
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.atomic.AtomicBoolean

/** 功能树条目（分类页的 packName 为 null，走彩色徽标而不是 App 图标） */
internal data class TreeRow(
    /** 功能页注册键 */
    val pageKey: String,
    /** 功能树行标题 */
    val title: String,
    /** 该页前三个功能标题拼成的摘要，无条目为 null */
    val summary: String?,
    /** 应用图标来源包名；分类页为 null */
    val packName: String? = null,
)

/** 全屏搜索条目：一条偏好索引 + 它所属页的 pageKey / 页标题 */
internal data class SearchEntry(
    /** 条目所属页面的注册键 */
    val pageKey: String,
    /** 条目所属页面的标题 */
    val pageTitle: String,
    /** 条目自身的偏好索引（key、标题、位置等） */
    val item: PrefIndexItem,
)

/**
 * 搜索命中项要打开的页面路由：始终打开条目所属页，并携带索引键与槽位用于进入后定位、高亮该行。
 * page() 入口行也停留在入口行本身，不跟随它的跳转目标直接打开子页。
 *
 * @receiver 全局搜索索引中的一条命中项
 */
internal fun SearchEntry.toRoute(): PageRoute =
    PageRoute(pageKey, pageTitle, item.key, item.slot)

/** 分类页彩色徽标配色：固定色（不随深浅色模式变化，与应用图标一致）+ 白色矢量图标 */
internal data class CategoryBadge(
    /** Material 外观下使用的矢量图标 */
    val icon: ImageVector,
    /** 分类徽标的固定底色（不随深浅色模式变化） */
    val color: Color,
    /** COUI 外观下使用的 lucide 图标资源；null 时回落默认网格图标 */
    val lucideRes: Int? = null,
)

/**
 * 功能树行图标来源：分类页走 [categoryBadges] 彩色徽标（无包名），应用页用
 * `displayPackName ?: packName` 的应用原图。功能树列表与启动预取共用这一个判据，
 * 避免两边各写一份（拆开写过一次，结果「应用相关」拿到了电池 App 的图标）。
 */
internal fun rowIconPackName(pageKey: String, spec: PageSpec): String? =
    if (pageKey in categoryBadges) null else (spec.displayPackName ?: spec.packName)

/**
 * 功能树行摘要：该页前三个功能标题，空则无摘要。功能树列表与预取快照共用这一个口径，
 * 避免两处各写一份（曾让应用页摘要改显示包名，整屏摘要就只剩包名）。
 */
internal fun rowSummary(index: List<PrefIndexItem>): String? =
    index.mapNotNull { it.title }.take(3).joinToString(" · ").ifEmpty { null }

internal val categoryBadges: Map<String, CategoryBadge> = mapOf(
    "android_related" to CategoryBadge(Icons.Filled.Android, Color(0xFF3DDC84)),
    "statusbar" to CategoryBadge(Icons.Filled.SignalCellularAlt, Color(0xFF4285F4), lucideRes = R.drawable.item_panel_top_filled),
    "launcher" to CategoryBadge(Icons.Filled.Home, Color(0xFFFF9800), lucideRes = R.drawable.nav_house_filled),
    "aod" to CategoryBadge(Icons.Filled.BrightnessMedium, Color(0xFF9C27B0), lucideRes = R.drawable.item_sun_medium_filled),
    "lock_screen" to CategoryBadge(Icons.Filled.Lock, Color(0xFF00BCD4), lucideRes = R.drawable.item_lock_filled),
    "application" to CategoryBadge(Icons.Filled.Apps, Color(0xFF3F51B5), lucideRes = R.drawable.nav_layout_grid_filled),
    "miscellaneous" to CategoryBadge(Icons.Filled.MoreHoriz, Color(0xFF607D8B), lucideRes = R.drawable.item_ellipsis_filled),
    "floating_window" to CategoryBadge(Icons.Filled.PictureInPictureAlt, Color(0xFF00897B), lucideRes = R.drawable.item_picture_in_picture_2_filled),
)

/** 页标题：登记在覆盖表的页取固定字符串资源，其余取宿主 App 标签（android_related 取 "android" 的标签） */
internal fun pageTitle(context: Context, spec: PageSpec): String {
    PageRegistry.treeTitleRes[spec.pageKey]?.let { return context.getString(it) }
    val pack = spec.displayPackName ?: if (spec.pageKey == "android_related") "android" else spec.packName
    return AppUtils(context).getAppLabel(pack).toString()
}

/**
 * 功能页两类数据的快照：功能树行 + 全屏搜索索引。
 *
 * 两者共用同一轮 [PageRegistry.buildIndex] 结果（每页只跑一次偏好 DSL），
 * 因此「启动期把搜索索引也一起预取」不会让构建成本再翻一倍。
 * data class 是为了让结构相同的重算结果不触发重新组合（[FunctionPageData] 用它去重）。
 */
internal data class FunctionPageSnapshot(
    val rows: List<TreeRow>,
    val searchEntries: List<SearchEntry>,
)

/**
 * 功能页数据的前后台分离：App 打开时就在后台把功能树行与搜索索引构建好，切到「功能」标签页
 * 或全屏搜索时直接用现成数据，避免在标签切换的首帧现场跑 50 页偏好 DSL + PackageManager IPC
 * 造成的空白与 pop-in 割裂感。
 *
 * 线程：构建在内部 IO 作用域串行执行（同一时刻只允许一轮）；快照在主线程交给组合读取，
 * 图标预热通过 [AppIconCache.state] 只在主线程调用（该缓存自身不是线程安全的）。
 *
 * 新鲜度：进入功能页 / 搜索页时调用 [revalidate]，先用旧快照渲染、后台重算、算完替换 ——
 * 数据新鲜度与「每次进入都重算」一致，但不再阻塞首帧。
 */
internal object FunctionPageData {

    /** 后台构建发布的最新快照；只在 IO 构建线程写入、由主线程组合读取 */
    private val _snapshot = MutableStateFlow<FunctionPageSnapshot?>(null)

    /** null = 还没算过一次（此时界面按空数据处理，相当于加载中） */
    val snapshot: StateFlow<FunctionPageSnapshot?> = _snapshot.asStateFlow()

    /** 快照构建专用作用域：SupervisorJob 保证单轮构建失败不影响后续重算 */
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /** 构建闸门：已有构建在跑时不再排队，避免频繁切页堆叠多轮重算 */
    private val building = AtomicBoolean(false)

    /** App 启动时调用：提前把功能页数据准备好（重复调用等价于一次 [revalidate]） */
    fun preload(context: Context, iconSizePx: Int) {
        refresh(context.applicationContext, iconSizePx)
    }

    /** 进入功能页 / 全屏搜索时调用：旧快照先渲染，后台重算后替换 */
    fun revalidate(context: Context, iconSizePx: Int) {
        refresh(context.applicationContext, iconSizePx)
    }

    /** 触发一轮后台重算：原子闸门保证同一时刻只跑一轮，失败时保留上一份快照并记日志。 */
    private fun refresh(context: Context, iconSizePx: Int) {
        if (!building.compareAndSet(false, true)) return
        scope.launch {
            try {
                val built = buildSnapshot(context)
                // 内容没变就不发布：结构相等的新对象会让整棵树重新组合一次
                if (_snapshot.value != built) _snapshot.value = built
                // 图标预热必须在主线程调用（AppIconCache.state 的线程约定），这里只登记不加载
                withContext(Dispatchers.Main.immediate) { warmIcons(context, built.rows, iconSizePx) }
            } catch (t: Throwable) {
                // buildIndex 内部逐页兜底，这里兜住 isVisible / 标题 / 图标包名等外层逻辑，
                // 失败时保留上一份快照，不让整棵树变空
                LogUtils.e("FunctionPageData", "build", t.toString(), true)
            } finally {
                building.set(false)
            }
        }
    }

    /** 单轮构建：功能树行 + 全屏搜索索引（每页只跑一次 [PageRegistry.buildIndex]） */
    internal fun buildSnapshot(context: Context): FunctionPageSnapshot {
        val specs = PageRegistry.all()
        val indexed = LinkedHashMap<String, IndexedPage>(specs.size)
        specs.forEach { spec ->
            // 手动隐藏 / 单 App 作用域未安装的页不入索引：功能树与全屏搜索用的是同一个判据
            runCatching {
                if (!spec.isVisible(context)) return@runCatching
                if (!PageRegistry.isScopeAppPresent(context, spec)) return@runCatching
                indexed[spec.pageKey] =
                    IndexedPage(pageTitle(context, spec), PageRegistry.buildIndex(context, spec))
            }.onFailure { LogUtils.e("FunctionPageData", "index $" + "{spec.pageKey}", it.toString(), true) }
        }
        val rows = PageRegistry.treeOrder.mapNotNull { key ->
            val spec = PageRegistry[key] ?: return@mapNotNull null
            val page = indexed[key] ?: return@mapNotNull null
            // 自带整页渲染的特殊页（暗色模式列表/意图/自定义浮窗等）不声明共享行、索引恒空，
            // 空索引不代表不可见；判据与 PageRegistry.hasVisibleContent 一致
            if (page.index.isEmpty() && !spec.selfRendered) return@mapNotNull null
            val summary = rowSummary(page.index)
            val packName = rowIconPackName(key, spec)
            TreeRow(key, page.title, summary, packName)
        }
        val searchEntries = specs.flatMap { spec ->
            val page = indexed[spec.pageKey] ?: return@flatMap emptyList()
            page.index.map { item -> SearchEntry(spec.pageKey, page.title, item) }
        }
        return FunctionPageSnapshot(rows, searchEntries)
    }

    /** 在主线程为功能树里的应用行预热图标缓存（AppIconCache 要求主线程调用）。 */
    private fun warmIcons(context: Context, rows: List<TreeRow>, iconSizePx: Int) {
        rows.forEach { row ->
            row.packName?.takeIf { it.isNotEmpty() }?.let { AppIconCache.state(context, it, iconSizePx) }
        }
    }

    /** 单页构建结果：页面标题与已构建的搜索索引，只在单轮 buildSnapshot 内使用。 */
    private class IndexedPage(
        /** 页面标题（用于功能树行与搜索结果） */
        val title: String,
        /** 该页的偏好索引条目 */
        val index: List<PrefIndexItem>,
    )
}