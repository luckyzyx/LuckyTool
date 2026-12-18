package com.luckyzyx.luckytool.ui.compose.special

import android.content.Context
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.drake.net.Get
import com.luckyzyx.luckytool.R
import com.luckyzyx.luckytool.data.DonateDetailInfo
import com.luckyzyx.luckytool.data.DonateInfo
import com.luckyzyx.luckytool.ui.compose.components.AppFilterChip
import com.luckyzyx.luckytool.ui.compose.components.AppFilterChips
import com.luckyzyx.luckytool.ui.compose.components.AppListHeadSpec
import com.luckyzyx.luckytool.ui.compose.components.SortFilterHead
import com.luckyzyx.luckytool.ui.compose.components.matchesSearch
import com.luckyzyx.luckytool.ui.compose.components.normalizeSearchQuery
import com.luckyzyx.luckytool.ui.compose.components.pageInset
import com.luckyzyx.luckytool.ui.compose.components.PrefPageBuilder
import com.luckyzyx.luckytool.ui.compose.PageSpec
import com.luckyzyx.luckytool.utils.AESCrypt
import com.luckyzyx.luckytool.utils.LogUtils
import com.luckyzyx.luckytool.utils.SettingsPrefs
import com.luckyzyx.luckytool.utils.formatDate
import com.luckyzyx.luckytool.utils.formatStringAuto
import com.luckyzyx.luckytool.utils.safeOfNull
import com.luckyzyx.luckytool.utils.showToast
import io.noties.markwon.Markwon
import io.noties.markwon.ext.tables.TablePlugin
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.text.DecimalFormat

/**
 * Donate 页：捐赠名单展示页（搜索、排序过滤、下拉刷新）。
 * 捐赠数据经 GitHub API 检查更新、jsDelivr 镜像下载、AESCrypt 加密缓存后由
 * Markwon(+TablePlugin) 渲染为 Markdown 表格；筛选/排序选项在排序过滤弹层中。
 * 下拉刷新（onRefresh）重跑 initData 管线。
 *
 * 数据管线与渲染都集中在 [DonateBody]：头部（搜索条 + 漏斗开合的排序筛选面板）与四个应用列表
 * 共用 [SortFilterHead]，本页只提供自己的排序维度 [DonateSortMode] 与两个筛选片；
 * 表格由数据与头部状态派生，见 [buildDonateMarkdown]。
 */

/**
 * 捐赠表的排序维度：片上标签的唯一来源。
 *
 * [Time] 不是一次真正的排序——donate.json 的明细本身按时间先后给出，选它即回到数据原序；
 * [Order]（笔数）只在简表里有意义，详表没有这一列。
 */
internal enum class DonateSortMode(@StringRes val labelRes: Int) {
    /** 保持数据原序（不重排） */
    Time(R.string.donate_info_time),

    /** 按金额排序 */
    Money(R.string.donate_info_money),

    /** 按捐赠笔数排序，仅简表可用 */
    Order(R.string.donate_info_order),
}

/** 当前视图可选的排序维度：详表去掉「笔数」这一片。 */
internal fun visibleDonateSortModes(showDetail: Boolean): List<DonateSortMode> =
    if (showDetail) DonateSortMode.entries.filter { it != DonateSortMode.Order }
    else DonateSortMode.entries.toList()

/** 是否展示逐条明细表的 prefs 键 */
internal val showDetailedKey = "show_detailed_donate_data"
/** 是否展示其他币种（美元）数据的 prefs 键 */
internal val showOtherCurrencyKey = "show_other_currency_donate_data"
/** 最近一次捐赠数据更新日期的 prefs 键 */
internal val lastUpdateKey = "last_update_dd_date"
/** 隐藏功能开关的 prefs 键：开启后在名单顶部追加 develop 汇总行 */
internal val developKey = "hidden_function"
/** 查询捐赠数据最新版本的 GitHub Release API 地址 */
internal const val DONATE_DATA_URL =
    "https://api.github.com/repos/LuckyOSTeam/LuckyOSTeam.github.io/releases/tags/luckytool_donates"
// raw.gitmirror.com 域名已下线，改用 jsDelivr 镜像（国内可访问）
/** donate.json 的主下载地址（jsDelivr） */
internal const val DONATE_JSON_URL =
    "https://cdn.jsdelivr.net/gh/LuckyOSTeam/LuckyOSTeam.github.io@main/LuckyTool/donate.json"

/** 备用下载镜像：主地址不可用时依次回退（同一文件的不同 CDN 节点） */
internal val DONATE_JSON_URLS = listOf(
    DONATE_JSON_URL,
    "https://fastly.jsdelivr.net/gh/LuckyOSTeam/LuckyOSTeam.github.io@main/LuckyTool/donate.json",
)

/**
 * 依次尝试各镜像下载 donate.json，返回第一个成功落盘的临时文件；
 * 全部失败返回 null（每个地址的失败原因记录日志，由调用方提示用户）。
 */
internal suspend fun CoroutineScope.downloadDonateJson(tempDir: File): File? {
    for (url in DONATE_JSON_URLS) {
        try {
            val file = Get<File>(url) {
                setDownloadDir(tempDir)
                setDownloadMd5Verify()
                setDownloadTempFile()
            }.await()
            if (file.exists()) return file
        } catch (e: Exception) {
            LogUtils.e("downloadDonateJson", url, e.toString(), true)
        }
    }
    return null
}

/** 由内容组合时注册的加载器驱动 onRefresh */
internal var donateReloader: (suspend () -> Unit)? = null

/** 捐赠页入口：注册 pageKey 与内容，下拉刷新调用页面注册的加载器 */
object DonatePage {

    /** 页面规格：无作用域、无重启，内容全部由 [DonateBody] 渲染 */
    val spec = PageSpec(
        pageKey = "donate",
        prefsName = SettingsPrefs,
        packName = "",
        scopes = arrayOf(),
        restartEnabled = false,
        onRefresh = { donateReloader?.invoke() },
    ) {
        val c = requireNotNull(context) { "PageScreen 未注入 Context" }
        custom(key = "donate_body") { DonateBody(c) }
    }
}

/** 简表：按用户聚合（Name/Money）；排序维度与搜索匹配与详表同源 */
internal fun formatUserInfo(
    jsonArray: JSONArray,
    markdownList: ArrayList<String>,
    otherCurrency: Boolean,
    sortMode: DonateSortMode,
    isReverse: Boolean,
    query: String,
    develop: Boolean,
) {
    markdownList.add("| Name | Money |")
    markdownList.add("| :------: | :------: |")
    val userInfoList = ArrayList<DonateInfo>()
    var totalRmbCount = 0.0
    var totalOtherCount = 0.0
    var totalDetailCount = 0
    var totalOtherDetailCount = 0
    for (i in 0 until jsonArray.length()) {
        val jsonObject = jsonArray.optJSONObject(i) ?: continue
        val name = jsonObject.optString("name")
        val details = jsonObject.optJSONArray("details")
        var userRmbCount = 0.0
        var userOtherCount = 0.0
        var userDetailCount = 0
        var userOtherDetailCount = 0
        if (details != null) {
            for (j in 0 until details.length()) {
                val detailObject = details.optJSONObject(j) ?: continue
                val money = detailObject.optDouble("money")
                val unit = detailObject.optString("unit")
                if (unit == "RMB") {
                    userDetailCount++
                    userRmbCount += money
                    totalDetailCount++
                    totalRmbCount += money
                } else if (unit == "$") {
                    userOtherDetailCount++
                    userOtherCount += money
                    totalOtherDetailCount++
                    totalOtherCount += money
                }
            }
        }
        if (!otherCurrency && userRmbCount > 0) {
            userInfoList.add(DonateInfo(name, userRmbCount, userDetailCount))
        }
        if (otherCurrency && userOtherCount > 0) {
            userInfoList.add(DonateInfo(name, userOtherCount, userOtherDetailCount, "$"))
        }
    }
    when (sortMode) {
        DonateSortMode.Money -> userInfoList.sortBy { it.money }
        DonateSortMode.Order -> userInfoList.sortBy { it.details }
        DonateSortMode.Time -> Unit
    }
    if (isReverse) userInfoList.reverse()
    if (develop && userInfoList.isNotEmpty()) {
        val formatRmb = DecimalFormat("0.00").format(totalRmbCount).toDouble()
        val formatOth = DecimalFormat("0.00").format(totalOtherCount).toDouble()
        if (formatRmb > 0) userInfoList.add(0, DonateInfo("develop", formatRmb, totalDetailCount))
        if (formatOth > 0) {
            userInfoList.add(1, DonateInfo("develop", formatOth, totalOtherDetailCount, "$"))
        }
    }
    val normalizedQuery = normalizeSearchQuery(query)
    for (info in userInfoList) {
        if (info.name.matchesSearch(normalizedQuery)) {
            markdownList.add("| ${info.name} | ${info.money} ${info.unit} |")
        }
    }
}

/** 详表：逐条明细（Name/Time/Money/Channel）；详表没有「笔数」维度，[DonateSortMode.Order] 按原序处理 */
internal fun formatUserDetailInfo(
    jsonArray: JSONArray,
    markdownList: ArrayList<String>,
    otherCurrency: Boolean,
    sortMode: DonateSortMode,
    isReverse: Boolean,
    query: String,
    develop: Boolean,
) {
    markdownList.add("| Name | Time | Money | Channel |")
    markdownList.add("| :------: | :------: | :------: | :------: |")
    val userInfoList = ArrayList<DonateDetailInfo>()
    var totalRmbCount = 0.0
    var totalOtherCount = 0.0
    var totalDetailCount = 0
    var totalOtherDetailCount = 0
    for (i in 0 until jsonArray.length()) {
        val jsonObject = jsonArray.optJSONObject(i) ?: continue
        val name = jsonObject.optString("name")
        val details = jsonObject.optJSONArray("details")
        if (details != null) {
            for (j in 0 until details.length()) {
                val detailObject = details.optJSONObject(j) ?: continue
                val time = detailObject.optString("time")
                val channel = detailObject.optString("channel")
                val money = detailObject.optDouble("money")
                val order = detailObject.optString("order")
                val unit = detailObject.optString("unit")
                if (unit == "RMB") {
                    totalDetailCount++
                    totalRmbCount += money
                    if (otherCurrency) continue
                } else if (unit == "$") {
                    totalOtherDetailCount++
                    totalOtherCount += money
                    if (!otherCurrency) continue
                }
                if (money > 0) {
                    userInfoList.add(DonateDetailInfo(name, time, channel, money, order, unit))
                }
            }
        }
    }
    if (sortMode == DonateSortMode.Money) userInfoList.sortBy { it.money }
    if (isReverse) userInfoList.reverse()
    if (develop) {
        val formatRmb = DecimalFormat("0.00").format(totalRmbCount).toDouble()
        val formatOth = DecimalFormat("0.00").format(totalOtherCount).toDouble()
        if (formatRmb > 0) userInfoList.add(0, DonateDetailInfo("develop", "all", "all", formatRmb, "null"))
        if (formatOth > 0) {
            userInfoList.add(1, DonateDetailInfo("develop", "all", "all", formatOth, "null", "$"))
        }
    }
    val normalizedQuery = normalizeSearchQuery(query)
    for (info in userInfoList) {
        if (info.name.matchesSearch(normalizedQuery)) {
            markdownList.add("| ${info.name} | ${info.time} | ${info.money} ${info.unit} | ${info.channel} |")
        }
    }
}

/**
 * 表格渲染：按当前视图、排序维度、方向与搜索词把捐赠数据排成 Markdown 表格。
 *
 * 纯函数、不碰 IO：头部任一维度变化只是重算这段文本，表格与头部状态因此天然同步。
 */
internal fun buildDonateMarkdown(
    jsonArray: JSONArray,
    showDetail: Boolean,
    otherCurrency: Boolean,
    sortMode: DonateSortMode,
    isReverse: Boolean,
    query: String,
    develop: Boolean,
): String {
    val markdownList = ArrayList<String>()
    if (showDetail) {
        formatUserDetailInfo(jsonArray, markdownList, otherCurrency, sortMode, isReverse, query, develop)
    } else {
        formatUserInfo(jsonArray, markdownList, otherCurrency, sortMode, isReverse, query, develop)
    }
    return formatStringAuto(markdownList, "\n")
}

/**
 * Donate 页渲染体：数据管线与渲染都在此。
 *
 * 头部与四个应用列表共用 [SortFilterHead]（搜索条 + 漏斗开合的排序筛选面板），本页只给出自己的
 * 排序维度与两个筛选片；表格由数据与头部状态派生，没有「改词后再异步重排」这一步。
 */
@Composable
internal fun PrefPageBuilder.DonateBody(c: Context) {
    val appContext = LocalContext.current.applicationContext
    // 资源文本提到 composable 顶层，避免在普通函数里经 LocalContext 取串
    val decodeErrorText = stringResource(R.string.donate_data_decode_error)
    val searchHint = stringResource(R.string.donate_search_hint)
    val scope = rememberCoroutineScope()

    var query by remember { mutableStateOf("") }
    var isReverse by remember { mutableStateOf(false) }
    var sortMode by remember { mutableStateOf(DonateSortMode.Time) }
    var showDetail by remember { mutableStateOf(state.getBoolean(showDetailedKey, false)) }
    var otherCurrency by remember { mutableStateOf(state.getBoolean(showOtherCurrencyKey, false)) }
    var panelOpen by remember { mutableStateOf(false) }
    var ready by remember { mutableStateOf(false) }

    val develop = state.getBoolean(developKey, false)
    // 解密后的捐赠数据只读一次盘：排序 / 方向 / 搜索词变化按这份缓存重排表格，不再读盘解密
    var datas by remember { mutableStateOf<JSONArray?>(null) }

    // 详表没有「笔数」这一片：切过去时该维度折回原序，选中的片不会消失，表格也总有确定的顺序
    val sortModes = visibleDonateSortModes(showDetail)
    val activeSortMode = if (sortMode in sortModes) sortMode else DonateSortMode.Time
    val sortLabels = sortModes.map { stringResource(it.labelRes) }

    // 表格由数据与头部状态派生：任一维度变化只重算这段文本，既不碰磁盘，也没有异步重排的先后问题
    val markdown = remember(datas, showDetail, otherCurrency, activeSortMode, isReverse, query, develop) {
        datas?.let {
            buildDonateMarkdown(it, showDetail, otherCurrency, activeSortMode, isReverse, query, develop)
        } ?: ""
    }

    // ---- 数据管线（网络/文件 IO 放 IO 调度器） ----

    /** 取捐赠数据：首次从 dd 读盘解密，之后直接用缓存。返回 null 表示数据读不出来（已提示并清掉坏文件）。 */
    suspend fun loadDatas(): JSONArray? {
        datas?.let { return it }
        val dd = File(appContext.filesDir, "dd")
        val jsonObject = withContext(Dispatchers.IO) {
            safeOfNull {
                val jsonDecrypt = AESCrypt.decrypt(dd.readText())
                JSONObject(jsonDecrypt)
            }
        }
        if (jsonObject == null) {
            withContext(Dispatchers.IO) { dd.delete() }
            datas = null
            c.showToast(decodeErrorText)
            return null
        }
        return (jsonObject.optJSONArray("datas") ?: JSONArray()).also { datas = it }
    }

    /** 下载并重新加密缓存 donate.json，成功后记录更新日期并重载表格数据；失败提示并记日志 */
    suspend fun downloadJson(date: String) {
        try {
            val tempDir = File(appContext.cacheDir, "dTemp")
            val file = scope.downloadDonateJson(tempDir)
            if (file != null && file.exists()) {
                val jsonEncrypt = withContext(Dispatchers.IO) { AESCrypt.encrypt(file.readText()) }
                val dd = File(appContext.filesDir, "dd")
                withContext(Dispatchers.IO) {
                    dd.writeText(jsonEncrypt)
                    file.delete()
                }
                state.set(lastUpdateKey, date)
                // 文件刚被覆盖，缓存作废后重新解密，表格跟着 datas 重算
                datas = null
                loadDatas()
            } else {
                c.showToast("Exception while download data!")
            }
        } catch (e: Exception) {
            c.showToast("Exception while download data!")
            LogUtils.e("downloadJson", "download", e.toString(), true)
        }
    }

    /** 查询远端 Release 日期并与本地记录比较：有变化就下载，否则重读本地缓存 */
    suspend fun checkDonateData() {
        try {
            val getJson = scope.Get<String>(DONATE_DATA_URL).await()
            val date = JSONObject(getJson).optString("name", "")
            if (date.isBlank()) return
            val lastUpdateDate = state.getString(lastUpdateKey, "null")
            if (date != lastUpdateDate) {
                downloadJson(date)
            } else {
                datas = null
                loadDatas()
            }
        } catch (e: Exception) {
            c.showToast("Exception while checking data!")
            LogUtils.e("checkDonateData", "checking", e.toString(), true)
        }
    }

    /** 清理临时下载目录，本地缓存存在则检查更新，否则直接下载写入 */
    suspend fun initData() {
        withContext(Dispatchers.IO) {
            val tempDir = File(appContext.cacheDir, "dTemp")
            if (tempDir.exists()) tempDir.delete()
        }
        val dd = File(appContext.filesDir, "dd")
        if (dd.exists()) checkDonateData()
        else downloadJson(formatDate("YYYYMMddHHmm"))
    }

    /** 下拉刷新入口：先关闭头部可用性，跑完数据管线后恢复；管线异常只记日志，不逃逸到页面线程 */
    suspend fun reload() {
        ready = false
        runCatching { initData() }
            .onFailure { LogUtils.e("DonatePage", "reload", "init donate data failed: $it", true) }
        ready = true
    }
    donateReloader = ::reload
    DisposableEffect(Unit) {
        onDispose { donateReloader = null }
    }
    LaunchedEffect(Unit) { reload() }

    // ---- UI（头部在上，Markdown 内容在下） ----

    Column(
        modifier = Modifier.fillMaxWidth().pageInset().padding(vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(AppListHeadSpec.FieldToPanelGap),
    ) {
        SortFilterHead(
            query = query,
            onQueryChange = { query = it },
            sortLabels = sortLabels,
            sortIndex = sortModes.indexOf(activeSortMode),
            onSortIndexChange = { index -> sortMode = sortModes[index] },
            reverse = isReverse,
            onReverseChange = { isReverse = !isReverse },
            panelOpen = panelOpen,
            onPanelToggle = { panelOpen = !panelOpen },
            enabled = ready,
            placeholder = searchHint,
            filterContent = {
                AppFilterChips(
                    chips = listOf(
                        AppFilterChip(
                            label = stringResource(R.string.donate_detailed_data),
                            selected = showDetail,
                            onClick = {
                                showDetail = !showDetail
                                state.set(showDetailedKey, showDetail)
                            },
                        ),
                        AppFilterChip(
                            label = stringResource(R.string.donate_other_currency),
                            selected = otherCurrency,
                            onClick = {
                                otherCurrency = !otherCurrency
                                state.set(showOtherCurrencyKey, otherCurrency)
                            },
                        ),
                    ),
                )
            },
        )

        val markwon = remember {
            Markwon.builder(appContext).usePlugin(TablePlugin.create(appContext)).build()
        }
        AndroidView(
            factory = { ctx -> android.widget.TextView(ctx) },
            modifier = Modifier.fillMaxWidth(),
            update = { tv ->
                tv.setTextIsSelectable(true)
                markwon.setMarkdown(tv, markdown)
            },
        )
    }
}