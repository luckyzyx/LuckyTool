package com.luckyzyx.luckytool.utils

import android.content.Context
import com.drake.net.Get
import com.drake.net.NetConfig
import com.drake.net.utils.scopeNet
import java.net.URI
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject

/**
 * 安装包下载源清单。
 *
 * 内置一份默认表，保证拉不到远端时也能下载；远端 update.json 拉到新清单就整表覆盖，
 * 换源加源只改远端文件，不用跟着发版。模板里的 {url} 由发布里的下载地址替换：
 * 前缀式镜像写 "https://ghfast.top/{url}"，直链写 "{url}"。
 *
 * 远端清单格式（sources 为空或全部无效时保留下一次再拉，不影响本次下载）：
 * {"sources":[{"name":"Ghfast","template":"https://ghfast.top/{url}"}]}
 */
object UpdateSources {

    /** 日志标签 */
    private const val TAG = "UpdateSources"

    /** 模板里的下载地址占位符 */
    private const val PLACEHOLDER = "{url}"

    /** 远端清单：jsDelivr 走 CDN，raw 是直连兜底，两个都失败就继续用本地缓存 */
    private val REMOTE_URLS = listOf(
        "https://cdn.jsdelivr.net/gh/LuckyOSTeam/LuckyOSTeam.github.io@main/LuckyTool/update.json",
        "https://raw.githubusercontent.com/LuckyOSTeam/LuckyOSTeam.github.io/main/LuckyTool/update.json",
    )

    /** 清单缓存不放进设置项：它是可再生的派生数据，不需要跟着备份与远端同步 */
    private const val CACHE_PREFS = "update_sources"
    /** 缓存里保存的远端清单原始 JSON 的键 */
    private const val KEY_JSON = "json"
    /** 缓存里记录最后一次同步成功时间（毫秒时间戳）的键 */
    private const val KEY_SYNC_TIME = "sync_time"

    /** 缓存有效期：源清单很少变动，一天一次足够，过期也只是多拉一次 */
    private const val CACHE_TTL = 24 * 60 * 60 * 1000L

    /** 单条源的等待上限：连不上或回不来就按不可用处理，别让一条坏源拖住整个弹窗 */
    private const val SPEED_TIMEOUT_MS = 5_000L

    /** 直链源的模板就是占位符本身，没有自己的前缀，用它自己的发布站点当测速目标 */
    private const val DIRECT_PROBE_URL = "https://github.com/"

    /**
     * 一条下载源：[name] 是菜单上显示的名字，[template] 带 {url} 占位符。
     */
    data class Source(
        /** 菜单上显示的名字 */
        val name: String,
        /** 带 {url} 占位符的下载地址模板；直链源就是占位符本身 */
        val template: String
    )

    /**
     * 内置默认表：Github 直链加五个前缀式加速镜像。
     *
     * jsDelivr 不在表里：它的路径格式不是前缀拼接，也代理不了 Release 资产。
     */
    fun builtIn(): List<Source> = listOf(
        Source("Github", PLACEHOLDER),
        Source("Ucdn", "https://wget.la/$PLACEHOLDER"),
        Source("Catmak", "https://gh.catmak.name/$PLACEHOLDER"),
        Source("Fastly", "https://cdn.gh-proxy.org/$PLACEHOLDER"),
        Source("Ghfast", "https://ghfast.top/$PLACEHOLDER"),
        Source("FastGit", "https://fastgit.cc/$PLACEHOLDER")
    )

    /** 当前生效的清单：有远端缓存用远端，没有就用内置表 */
    fun active(context: Context): List<Source> = cached(context) ?: builtIn()

    /** 当前清单是不是远端来的（设置页用它区分「内置 / 远端」） */
    fun isRemote(context: Context): Boolean = cached(context) != null

    /** 远端清单最后一次同步成功的时间；0 表示还没同步过 */
    fun syncedAt(context: Context): Long = prefs(context).getLong(KEY_SYNC_TIME, 0L)

    /** 把 [sources] 的模板填上下载地址，得到真正请求用的候选列表 */
    fun resolve(sources: List<Source>, downloadUrl: String): List<Pair<String, String>> =
        sources.map { it.name to it.template.replace(PLACEHOLDER, downloadUrl) }

    /** 按当前生效清单填地址 */
    fun resolve(context: Context, downloadUrl: String): List<Pair<String, String>> =
        resolve(active(context), downloadUrl)

    /**
     * 拉远端清单，回调里给出拉完之后生效的清单（任何失败都回落缓存或内置表，不抛异常）。
     *
     * 回调在主线程。缓存还在有效期内直接回缓存、不联网，[force] 用来跳过这一层（设置页的
     * 手动刷新）。回调第二个参数表示这一次是否真的联网拿到了新清单，调用方靠它区分刷新成功与
     * 回落，不用自己再比对两份清单。
     */
    fun refresh(context: Context, force: Boolean = false, onResult: (List<Source>, Boolean) -> Unit) {
        val cachedList = cached(context)
        if (!force && cachedList != null && System.currentTimeMillis() - syncedAt(context) < CACHE_TTL) {
            onResult(cachedList, false)
            return
        }
        scopeNet {
            var fetched: List<Source>? = null
            for (url in REMOTE_URLS) {
                val json = runCatching { Get<String>(url).await() }.getOrNull()
                if (json == null) {
                    LogUtils.w(TAG, "refresh", "request failed: $url")
                    continue
                }
                val parsed = parse(json)
                if (parsed == null) {
                    LogUtils.w(TAG, "refresh", "invalid list: $url")
                    continue
                }
                prefs(context).edit()
                    .putString(KEY_JSON, json)
                    .putLong(KEY_SYNC_TIME, System.currentTimeMillis())
                    .apply()
                fetched = parsed
                break
            }
            onResult(fetched ?: cachedList ?: builtIn(), fetched != null)
        }.catch {
            LogUtils.w(TAG, "refresh", it.message ?: it.javaClass.simpleName)
            onResult(cachedList ?: builtIn(), false)
        }
    }

    /**
     * 并发测速：每条源只向站点根发一次 HEAD，谁先回来就先回调 [onSource]（毫秒，连不上给 null）。
     *
     * 不下载任何文件：反复拉同一个文件容易被 CDN 当成爬虫封 IP，也会把文件写进缓存、影响下一次真实下载。
     * 走 App 的全局客户端，手动代理同样生效；量的是 DNS、连接和首字节，用来挑源而不是测带宽。
     * 回调在主线程，单条源失败只影响它自己。
     */
    fun speedTest(
        sources: List<Source>,
        downloadUrl: String? = null,
        onSource: (String, Long?) -> Unit,
    ) {
        // 测速与回调的异常只记录日志，不能从后台协程逃逸到宿主线程
        CoroutineScope(
            SupervisorJob() + Dispatchers.IO + CoroutineExceptionHandler { _, throwable ->
                LogUtils.e(TAG, "speedTest", "$throwable", true)
            }
        ).launch {
            val client = runCatching {
                NetConfig.okHttpClient.newBuilder()
                    .callTimeout(SPEED_TIMEOUT_MS, TimeUnit.MILLISECONDS)
                    // 不跟跳转：多跟一跳就多一个来回，测的是先回话的那台机器
                    .followRedirects(false)
                    .followSslRedirects(false)
                    .build()
            }.getOrNull()
            if (client == null) {
                LogUtils.w(TAG, "speedTest", "no http client")
                // 没有可用客户端时也要把每条源报成失败，否则界面上的转圈永远停不下来
                withContext(Dispatchers.Main.immediate) { sources.forEach { onSource(it.name, null) } }
            } else {
                // 每条源各跑各的，回来一条报一条，先回的源不必等最慢的那条
                sources.map { source ->
                    launch {
                        val cost = probe(client, rootOf(source.template, downloadUrl))
                        withContext(Dispatchers.Main.immediate) { onSource(source.name, cost) }
                    }
                }.joinAll()
            }
        }
    }

    /** 站点根：只留模板前缀里的协议和主机，路径一概不带 */
    private fun rootOf(template: String, downloadUrl: String?): String? {
        val resolved = template.replace(PLACEHOLDER, downloadUrl ?: DIRECT_PROBE_URL)
        val uri = runCatching { URI(resolved) }.getOrNull() ?: return null
        val authority = uri.authority ?: return null
        return "${uri.scheme ?: "https"}://$authority/"
    }

    /** 向站点根发一次 HEAD 请求并返回耗时（毫秒）；根地址为空或请求失败时返回 null */
    private fun probe(client: OkHttpClient, root: String?): Long? {
        if (root == null) return null
        return runCatching {
            val start = System.nanoTime()
            client.newCall(Request.Builder().url(root).head().build()).execute().close()
            (System.nanoTime() - start) / 1_000_000
        }.getOrNull()
    }

    /** 读取本地缓存的远端清单；没有缓存或缓存内容无效时返回 null */
    private fun cached(context: Context): List<Source>? {
        val json = prefs(context).getString(KEY_JSON, null) ?: return null
        return parse(json)
    }

    /**
     * 解析远端清单：没有名字或模板里没有 {url} 的条目直接丢掉，一条都不合法就当拉取失败。
     */
    private fun parse(json: String): List<Source>? = runCatching {
        val array = JSONObject(json).optJSONArray("sources") ?: return null
        (0 until array.length()).mapNotNull { index ->
            val item = array.optJSONObject(index) ?: return@mapNotNull null
            val name = item.optString("name").trim()
            val template = item.optString("template").trim()
            if (name.isEmpty() || !template.contains(PLACEHOLDER)) null else Source(name, template)
        }.takeIf { it.isNotEmpty() }
    }.getOrElse {
        LogUtils.w(TAG, "parse", it.message ?: it.javaClass.simpleName)
        null
    }

    /** 取清单缓存用的私有 SharedPreferences，固定走应用私有目录，不参与备份同步 */
    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(CACHE_PREFS, Context.MODE_PRIVATE)
}