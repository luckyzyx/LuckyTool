package com.luckyzyx.luckytool.utils

import android.content.Context
import com.drake.net.NetConfig
import com.luckyzyx.luckytool.BuildConfig
import com.luckyzyx.luckytool.data.ContributorInfo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONException
import java.util.concurrent.TimeUnit

/**
 * GitHub 仓库贡献者数据源。
 *
 * 通过 GitHub REST contributors 接口拉取仓库贡献者，过滤机器人账号后按贡献次数降序写入应用私有缓存；
 * 页面打开先读缓存、缓存过期再刷新，下拉刷新强制联网。网络请求复用 NetConfig.okHttpClient，
 * 因此设置页配置的代理同样作用于贡献者请求。缓存放在独立的私有 SharedPreferences 中，不参与备份同步。
 */
object GitHubContributors {

    /** 日志标签 */
    private const val TAG = "GitHubContributors"

    /** 仓库贡献者接口：单页最多 100 个，不含匿名贡献者 */
    internal const val API_URL =
        "https://api.github.com/repos/luckyzyx/LuckyTool/contributors?per_page=100&anon=false"

    /** 贡献者缓存使用的私有偏好文件名：派生数据，不跟设置项一起备份 */
    private const val CACHE_PREFS = "github_contributors_cache"
    /** 缓存里保存原始响应 JSON 的键 */
    private const val KEY_JSON = "json"
    /** 缓存里记录最近一次成功拉取时间的键（毫秒时间戳） */
    private const val KEY_FETCHED_AT = "fetched_at"
    /** 缓存有效期：贡献者变化不快，未授权接口每小时只允许 60 次请求 */
    private const val CACHE_TTL_MS = 6 * 60 * 60 * 1000L
    /** 单次贡献者请求的等待上限（秒） */
    private const val REQUEST_TIMEOUT_SECONDS = 15L

    /** 读取上次成功拉取的缓存；未缓存或缓存内容已无法解析时返回 null。 */
    fun cached(context: Context): List<ContributorInfo>? {
        val raw = prefs(context).getString(KEY_JSON, null) ?: return null
        return parse(raw)
    }

    /** 缓存是否仍在有效期内；无缓存、写入时间无效或已过期时返回 false。 */
    fun isCacheFresh(context: Context): Boolean {
        val fetchedAt = prefs(context).getLong(KEY_FETCHED_AT, 0L)
        return fetchedAt > 0L && System.currentTimeMillis() - fetchedAt < CACHE_TTL_MS
    }

    /**
     * 拉取最新贡献者并覆盖本地缓存。
     *
     * 成功返回解析后的列表（可能为空）；网络异常、非 2xx 或响应不是合法数组时返回 null，
     * 且不覆盖旧缓存，让页面可以继续展示上一次成功的结果。
     */
    suspend fun refresh(context: Context): List<ContributorInfo>? = withContext(Dispatchers.IO) {
        val body = runCatching {
            val client = NetConfig.okHttpClient.newBuilder()
                .callTimeout(REQUEST_TIMEOUT_SECONDS, TimeUnit.SECONDS)
                .build()
            val request = Request.Builder()
                .url(API_URL)
                // GitHub API 要求 UA，并建议带固定版本头；缺失 UA 会直接拒绝请求
                .header("Accept", "application/vnd.github+json")
                .header("X-GitHub-Api-Version", "2022-11-28")
                .header("User-Agent", "LuckyTool/${BuildConfig.VERSION_NAME}")
                .build()
            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    LogUtils.w(TAG, "refresh", "http ${response.code}")
                    return@runCatching null
                }
                response.body?.string()
            }
        }.getOrElse {
            LogUtils.w(TAG, "refresh", it.message ?: it.javaClass.simpleName)
            null
        }
        val parsed = body?.let(::parse) ?: return@withContext null
        prefs(context).edit()
            .putString(KEY_JSON, body)
            .putLong(KEY_FETCHED_AT, System.currentTimeMillis())
            .apply()
        parsed
    }

    /**
     * 解析 GitHub contributors 接口返回的 JSON 数组。
     *
     * 只保留人类贡献者（跳过 type=Bot 或登录名以 [bot] 结尾的账号），按贡献次数降序、登录名升序排序；
     * 缺登录名或头像/主页不是 http(s) 地址的坏条目会被跳过，整个响应无法解析时返回 null。
     */
    internal fun parse(json: String): List<ContributorInfo>? {
        val array = try {
            JSONArray(json)
        } catch (e: JSONException) {
            LogUtils.w(TAG, "parse", e.message ?: "invalid json")
            return null
        }
        val result = ArrayList<ContributorInfo>(array.length())
        for (i in 0 until array.length()) {
            val item = array.optJSONObject(i) ?: continue
            val login = item.optString("login").trim()
            if (login.isEmpty()) continue
            if (item.optString("type").equals("Bot", ignoreCase = true)) continue
            if (login.lowercase().endsWith("[bot]")) continue
            val avatarUrl = item.optString("avatar_url").trim()
            val htmlUrl = item.optString("html_url").trim()
            if (!isHttpUrl(avatarUrl) || !isHttpUrl(htmlUrl)) continue
            result += ContributorInfo(
                login = login,
                avatarUrl = avatarUrl,
                htmlUrl = htmlUrl,
                contributions = item.optInt("contributions", 0).coerceAtLeast(0),
            )
        }
        return result
            .distinctBy { it.login.lowercase() }
            .sortedWith(
                compareByDescending<ContributorInfo> { it.contributions }
                    .thenBy { it.login.lowercase() },
            )
    }

    /** 只接受 http/https 绝对地址，避免把空串或非网络地址交给图片加载器。 */
    private fun isHttpUrl(value: String): Boolean =
        value.startsWith("https://", ignoreCase = true) ||
            value.startsWith("http://", ignoreCase = true)

    /** 贡献者缓存专用的私有偏好：派生数据，不放进设置项也不参与备份恢复。 */
    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(CACHE_PREFS, Context.MODE_PRIVATE)
}