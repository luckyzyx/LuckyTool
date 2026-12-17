package com.luckyzyx.luckytool.hook.scopes.systemui.iconpack

import android.content.Context
import android.content.res.Resources
import android.graphics.BitmapFactory
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.util.Xml
import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.yukihookapi.hook.log.YLog
import org.xmlpull.v1.XmlPullParser
import java.io.File
import java.io.InputStream

/**
 * 按桌面图标包的同一套规则，为某个应用取出图标包画的那张前层图。
 *
 * ## 为什么不能在 SystemUI 里直接用桌面加载好的图标
 * 桌面的成品图标是 `new AdaptiveIconDrawable(前层图, 主题底版)`，且缓存在 launcher 进程私有的
 * `IconCache` / icon DB 里，跨进程取不到；所以这里按桌面同样的规则重新取一次前层图。
 *
 * ## 取图顺序（与桌面一致，命中即返回）
 * 1. **Edited**：`/data/oplus/uxicons/choose/<包名>.png` —— 用户在桌面长按「编辑图标」换过图标时存在；
 *    桌面此时会跳过内置 morph（`lqb.java` 里 `choose/<pkg>.cfg` 存在即跳过），故这一层优先级最高。
 * 2. **IconPack**：`Configuration` 里的 `mIconPackName`（第三方 ADW 式图标包）→ 解包内的 `appfilter.xml`；
 *    匹配键与桌面一致：先 `ComponentInfo{包名/类名}`，再退包名；drawable 名先试 `<名字>`，取不到再试 `<名字>_1x1`。
 * 3. **BuildIn**：主题自带图标，`/data/oplus/uxicons/<包名>/<前缀><样式名>_1x1.png`（下载主题）
 *    与 `<主题根>/<密度档>/<包名>/...`（内置主题）。样式名由 `oplus` 资源包的 `oplus_uxicon_common_style_path`
 *    数组决定，数组顺序即优先级：目录里有多张 `_1x1.png` 时按该顺序取第一张命中的。
 *
 * 每一层失败都返回 null（调用方回退宿主原图标），不抛异常、不猜。
 *
 * ## 线程
 * [warmUp] 在后台线程解析图标包 `appfilter.xml` 与样式名数组（解包 + 解 XML 可达几十毫秒）；
 * 解析完成前 [iconFor] 一律返回 null，避免在布局阶段做重活。逐个应用的目录扫描走 [cache]，每个包只扫一次。
 */
object IconPackResolver {

    /** 承载主题样式名数组的资源包名 */
    private const val OPLUS_RES_PACKAGE = "oplus"

    /** 主题自带图标的下载根：`/data/oplus/uxicons/<包名>/<...>_1x1.png`（不带密度档） */
    private const val DOWNLOAD_ROOT = "/data/oplus/uxicons"

    /** 用户逐应用改过图标的目录：`<包名>.cfg` 存属性、`<包名>.png` 是选中图标的预览 */
    private const val CHOOSE_DIR = "/data/oplus/uxicons/choose"

    /** 内置主题根，按桌面 `qqb` 的探测顺序；每根下还有一层密度目录 */
    private val COMMON_ROOTS = arrayOf(
        "/my_product/media/theme/uxicons",
        "/my_stock/media/theme/uxicons",
        "/my_region/media/theme/uxicons",
        "/my_carrier/media/theme/uxicons",
    )

    /** 密度目录：存在 `hdpi/` 的主题用 hdpi，否则按屏幕密度取（`qqb.a(int)`）；这里按优先级逐个探测 */
    private val DENSITY_DIRS = arrayOf("hdpi", "xxxhdpi", "xxhdpi", "xhdpi")

    /** 主题样式路径数组：元素就是图标文件名里的样式名 */
    private const val STYLE_PATH_ARRAY = "oplus_uxicon_common_style_path"

    /** 主题图标文件的统一后缀，前置内容为样式名 */
    private const val ICON_SUFFIX = "_1x1.png"

    /** 单次图标缓存允许保留的最大条目数，超出后按访问顺序淘汰最久未用的项 */
    private const val MAX_CACHE = 64

    /** `(图标包包名|应用包名) → 前层图`；null 结果同样缓存，避免反复扫目录 */
    private val cache = object : LinkedHashMap<String, Drawable?>(MAX_CACHE, 0.75f, true) {
        /** 超过容量上限时淘汰最久未访问的缓存项。 */
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Drawable?>?) = size > MAX_CACHE
    }

    /** 当前生效的第三方图标包包名（空 = 未使用第三方图标包） */
    @Volatile
    private var currentPack: String = ""

    /** 图标包资源与解析结果；图标包切换时整体丢弃重建 */
    private var packResources: Resources? = null

    /** 图标包的 `appfilter.xml` 映射：小写组件键与退化包名键都指向 drawable 名 */
    private var packIcons: Map<String, String>? = null

    /** 主题样式名（`oplus_uxicon_common_style_path` 数组，顺序即优先级） */
    @Volatile
    private var styleNames: List<String> = emptyList()

    /** 当前包名的图标包资源是否已就绪（就绪前查表必然 miss，不缓存结果） */
    @Volatile
    private var packReady = false

    /** 后台解析任务是否正在运行，避免重复启动 warmUp 线程 */
    private var preparing = false

    /**
     * 后台准备图标包：解析 `appfilter.xml` 与主题样式名数组。
     *
     * 图标包切换后再次调用即可重建（[currentPack] 变化时会先清缓存）。
     */
    fun warmUp(context: Context) {
        synchronized(this) {
            if (preparing) return
            preparing = true
        }
        Thread({
            try {
                val pack = readIconPackName(context)
                synchronized(this) {
                    currentPack = pack
                    styleNames = readStyleNames(context)
                    if (pack.isNotEmpty()) {
                        packResources = runCatching {
                            context.packageManager.getResourcesForApplication(pack)
                        }.onFailure { YLog.warn("$TAG 图标包资源不可用: $pack, ${it.message}") }.getOrNull()
                        packIcons = packResources?.let { parseAppFilter(it, pack) }
                    }
                    cache.clear()
                    packReady = true
                }
                logSelfCheck(context, pack)
            } catch (e: Throwable) {
                YLog.warn("$TAG warmUp 失败: ${e.message}")
            } finally {
                synchronized(this) { preparing = false }
            }
        }, "$TAG-warmUp").apply { isDaemon = true }.start()
    }

    /**
     * 取 `pkg` 在图标包里对应的前层图；取不到返回 null（调用方回退宿主原图标）。
     *
     * 每次调用都会比对当前图标包名：用户换图标包或主题后缓存整体作废并重建，
     * 宿主下一次重新绑定通知行时生效。
     */
    fun iconFor(context: Context, pkg: String): Drawable? {
        if (pkg.isEmpty()) return null
        //用户换图标包或主题后旧解析结果全部作废：清空重建，本次先返回 null 让宿主画原图标
        if (packReady && readIconPackName(context) != currentPack) {
            synchronized(this) {
                cache.clear()
                packResources = null
                packIcons = null
                styleNames = emptyList()
                packReady = false
            }
        }
        if (!packReady) {
            warmUp(context)
            return null
        }
        val key = "$currentPack|$pkg"
        synchronized(cache) { cache[key] }?.let { return it }
        val resolved = runCatching { load(context, pkg) }
            .onFailure { YLog.warn("$TAG 取图失败: $pkg, ${it.message}") }
            .getOrNull()
        synchronized(cache) { cache[key] = resolved?.second }
        //每个应用每轮只打一次，用来判断某个包到底命中哪一层
        YLog.info("$TAG 自检 $pkg → ${resolved?.first ?: "三层均未命中，回退原图标"}")
        return resolved?.second
    }

    /** 三层顺序取图，命中即返回「层名 to 图」 */
    private fun load(context: Context, pkg: String): Pair<String, Drawable>? {
        loadEditedIcon(context, pkg)?.let { return "Edited" to it }
        loadIconPackIcon(context, pkg)?.let { return "IconPack" to it }
        loadBuildInIcon(pkg)?.let { return "BuildIn" to it }
        return null
    }

    /**
     * 自检：把每一层的前提条件打进日志，换图标包或主题后一眼能看出是哪层没生效。
     *
     * 只报「层是否可用」，具体某个应用命中哪层由 [iconFor] 每次解析时报告。
     */
    private fun logSelfCheck(context: Context, pack: String) {
        val roots = COMMON_ROOTS.joinToString { "${it.substringAfterLast("/")}=${File(it).isDirectory}" }
        YLog.info(
            "$TAG 自检 图标包=${pack.ifEmpty { "未使用第三方图标包" }}" +
                " 资源=${if (packResources != null) "OK" else "不可用"}" +
                " appfilter=${packIcons?.size ?: 0}条" +
                " 样式名=${styleNames.size}个" +
                " 内置主题根[$roots] 下载根=${File(DOWNLOAD_ROOT).isDirectory}" +
                " choose目录=${File(CHOOSE_DIR).isDirectory}" +
                " density=${context.resources.configuration.densityDpi}"
        )
        if (styleNames.isEmpty()) YLog.warn("$TAG 自检 读不到 $STYLE_PATH_ARRAY，多样式图标的包会跳过")
    }

    /** 第一层：用户在桌面「编辑图标」里选中的图标，`choose/<包名>.png` 就是它的预览 */
    private fun loadEditedIcon(context: Context, pkg: String): Drawable? {
        val png = File(CHOOSE_DIR, "$pkg.png")
        if (!png.isFile) return null
        val bitmap = BitmapFactory.decodeFile(png.absolutePath) ?: return null
        return BitmapDrawable(context.resources, bitmap)
    }

    /** 第二层：第三方图标包的 `appfilter.xml`；先按 `包名/类名` 命中，再退包名 */
    private fun loadIconPackIcon(context: Context, pkg: String): Drawable? {
        val icons = packIcons ?: return null
        val res = packResources ?: return null
        val launchClass = runCatching {
            context.packageManager.getLaunchIntentForPackage(pkg)?.component?.className
        }.getOrNull()
        val name = (launchClass?.let { icons["$pkg/${it.lowercase()}"] } ?: icons[pkg]) ?: return null
        val id = res.getIdentifier(name, "drawable", currentPack)
            .takeIf { it != 0 }
            ?: res.getIdentifier("${name}_1x1", "drawable", currentPack)
        if (id == 0) return null
        return res.getDrawable(id, null)
    }

    /** 第三层：主题自带图标，按桌面 `qm6.d` 的路径规则直接读 PNG */
    private fun loadBuildInIcon(pkg: String): Drawable? {
        downloadIcon(pkg)?.let { return it }
        for (root in COMMON_ROOTS) {
            for (density in DENSITY_DIRS) {
                val dir = File(root, "$density/$pkg")
                if (!dir.isDirectory) continue
                pickIconFile(dir, pkg)?.let { return it }
            }
        }
        return null
    }

    /** 下载主题图标：`/data/oplus/uxicons/<包名>/`，不带密度档 */
    private fun downloadIcon(pkg: String): Drawable? {
        val dir = File(DOWNLOAD_ROOT, pkg)
        if (!dir.isDirectory) return null
        return pickIconFile(dir, pkg)
    }

    /**
     * 从图标目录里挑出 `_1x1.png`。
     *
     * 只有一张时直接用它；多张时按主题样式名数组的顺序取第一张命中的——
     * 数组顺序就是桌面的样式优先级，因此不需要再猜当前是哪一套样式。
     */
    private fun pickIconFile(dir: File, pkg: String): Drawable? {
        val files = dir.listFiles { file -> file.isFile && file.name.endsWith(ICON_SUFFIX) }
            ?.sortedBy { it.name }
            ?: return null
        if (files.isEmpty()) return null
        val picked = if (files.size == 1) files[0]
        else styleNames.firstNotNullOfOrNull { style ->
            files.firstOrNull { it.name.endsWith("${style}$ICON_SUFFIX") }
        }
        if (picked == null) {
            YLog.warn("$TAG $pkg 有 ${files.size} 张图标但样式都不在主题数组内: ${files.map { it.name }}")
            return null
        }
        val bitmap = BitmapFactory.decodeFile(picked.absolutePath) ?: return null
        return BitmapDrawable(Resources.getSystem(), bitmap)
    }

    /**
     * 当前图标包包名：`Configuration.mOplusExtraConfiguration.mIconPackName`。
     *
     * 桌面读的是同一个字段，因此只要用户在桌面换图标包，这里读到的就是同一个包名。
     * 读不到（字段被改名 / 未使用第三方图标包）时返回空串，此时只走另外两层。
     */
    private fun readIconPackName(context: Context): String {
        val config = runCatching { context.resources.configuration }.getOrNull() ?: return ""
        val extra = config.javaClass.resolve()
            .firstFieldOrNull { name = "mOplusExtraConfiguration" }
            ?.of(config)?.get<Any>() ?: return ""
        return extra.javaClass.resolve()
            .firstFieldOrNull { name = "mIconPackName" }
            ?.of(extra)?.get<String>()?.trim().orEmpty()
    }

    /** 主题样式名数组：元素即 `_1x1.png` 前的样式名，顺序即优先级 */
    private fun readStyleNames(context: Context): List<String> {
        for (resources in arrayOf(context.resources, Resources.getSystem())) {
            val id = runCatching {
                resources.getIdentifier(STYLE_PATH_ARRAY, "array", OPLUS_RES_PACKAGE)
            }.getOrNull() ?: 0
            if (id == 0) continue
            val names = runCatching { resources.getStringArray(id).toList() }.getOrNull()
            if (!names.isNullOrEmpty()) return names.filter { it.isNotEmpty() }
        }
        return emptyList()
    }

    /**
     * 解析图标包内的 `appfilter.xml`：`<item component="ComponentInfo{包名/类名}" drawable="名字">`。
     *
     * 组件键统一转小写，与桌面一致（桌面解析时同样 toLowerCase）；同时写入包名键作为退化匹配。
     */
    private fun parseAppFilter(res: Resources, pack: String): Map<String, String> {
        val icons = HashMap<String, String>(512)
        var stream: InputStream? = null
        val parser = runCatching {
            val id = res.getIdentifier("appfilter", "xml", pack)
            if (id != 0) res.getXml(id)
            else {
                stream = res.assets.open("appfilter.xml")
                Xml.newPullParser().also { it.setInput(stream, null) }
            }
        }.onFailure { YLog.warn("$TAG 图标包没有 appfilter.xml: $pack") }.getOrNull() ?: return icons
        try {
            var event = parser.eventType
            while (event != XmlPullParser.END_DOCUMENT) {
                if (event == XmlPullParser.START_TAG && parser.name == "item") {
                    val component = parser.getAttributeValue(null, "component")
                    val drawable = parser.getAttributeValue(null, "drawable")
                    if (component != null && drawable != null)
                        parseComponent(component, drawable)?.let { (key, value) ->
                            icons[key] = value
                            //同一应用有多个入口时取第一条，保证「只有包名」时也能命中
                            icons.putIfAbsent(key.substringBefore('/'), value)
                        }
                }
                event = parser.next()
            }
        } finally {
            runCatching { stream?.close() }
        }
        YLog.debug("$TAG 图标包 $pack 解析到 ${icons.size} 条映射")
        return icons
    }

    /** `ComponentInfo{包名/类名}` → `包名/类名`（小写），包名键由调用方补 */
    private fun parseComponent(component: String, drawable: String): Pair<String, String>? {
        if (!component.startsWith("ComponentInfo{") || !component.endsWith("}")) return null
        val body = component.substring(14, component.length - 1)
        val slash = body.indexOf('/')
        if (slash <= 0) return null
        return body.lowercase() to drawable
    }

    /** 日志前缀，用于定位各层取图与解析失败 */
    private const val TAG = "IconPackResolver"
}