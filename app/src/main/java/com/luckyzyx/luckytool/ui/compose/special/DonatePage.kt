package com.luckyzyx.luckytool.ui.compose.special

import android.content.Context
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import com.luckyzyx.luckytool.ui.compose.components.AppListHeadSpec
import com.luckyzyx.luckytool.ui.compose.components.AppSearchBar
import com.luckyzyx.luckytool.ui.compose.components.AppSortFilterPanel
import com.luckyzyx.luckytool.ui.compose.components.currentPrefStyle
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
import kotlinx.coroutines.launch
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
 * 数据管线与渲染都集中在 [DonateBody]：搜索框复用 [AppSearchBar]，
 * 排序过滤弹层的形态由样式位决定。
 */

internal val showDetailedKey = "show_detailed_donate_data"
internal val showOtherCurrencyKey = "show_other_currency_donate_data"
internal val lastUpdateKey = "last_update_dd_date"
internal val developKey = "hidden_function"
internal const val DONATE_DATA_URL =
    "https://api.github.com/repos/LuckyOSTeam/LuckyOSTeam.github.io/releases/tags/luckytool_donates"
// raw.gitmirror.com 域名已下线，改用 jsDelivr 镜像（国内可访问）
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

object DonatePage {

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

/** 简表：按用户聚合（Name/Money） */
internal fun formatUserInfo(
    jsonArray: JSONArray,
    markdownList: ArrayList<String>,
    otherCurrency: Boolean,
    sortMode: Int,
    isReverse: Boolean,
    filterString: String,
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
        1 -> userInfoList.sortBy { it.money }
        2 -> userInfoList.sortBy { it.details }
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
    for (info in userInfoList) {
        if (filterString.isBlank() || info.name.contains(filterString, true)) {
            markdownList.add("| ${info.name} | ${info.money} ${info.unit} |")
        }
    }
}

/** 详表：逐条明细（Name/Time/Money/Channel） */
internal fun formatUserDetailInfo(
    jsonArray: JSONArray,
    markdownList: ArrayList<String>,
    otherCurrency: Boolean,
    sortMode: Int,
    isReverse: Boolean,
    filterString: String,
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
    if (sortMode == 1) userInfoList.sortBy { it.money }
    if (isReverse) userInfoList.reverse()
    if (develop) {
        val formatRmb = DecimalFormat("0.00").format(totalRmbCount).toDouble()
        val formatOth = DecimalFormat("0.00").format(totalOtherCount).toDouble()
        if (formatRmb > 0) userInfoList.add(0, DonateDetailInfo("develop", "all", "all", formatRmb, "null"))
        if (formatOth > 0) {
            userInfoList.add(1, DonateDetailInfo("develop", "all", "all", formatOth, "null", "$"))
        }
    }
    for (info in userInfoList) {
        if (filterString.isBlank() || info.name.contains(filterString)) {
            markdownList.add("| ${info.name} | ${info.time} | ${info.money} ${info.unit} | ${info.channel} |")
        }
    }
}

/**
 * Donate 页渲染体：数据管线与渲染都在此。
 * 搜索框复用 [AppSearchBar]（label 传入 "Name"）；排序过滤面板复用 [AppSortFilterPanel]，
 * 由搜索框的漏斗按钮内联展开，不进弹层。
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun PrefPageBuilder.DonateBody(c: Context) {
    val appContext = LocalContext.current.applicationContext
    // 资源文本提到 composable 顶层，避免在普通函数里经 LocalContext 取串
    val decodeErrorText = stringResource(R.string.donate_data_decode_error)
    val scope = rememberCoroutineScope()

    var filterString by remember { mutableStateOf("") }
    var isReverse by remember { mutableStateOf(false) }
    var sortMode by remember { mutableStateOf(0) }
    var showDetail by remember { mutableStateOf(state.getBoolean(showDetailedKey, false)) }
    var otherCurrency by remember { mutableStateOf(state.getBoolean(showOtherCurrencyKey, false)) }
    var markdown by remember { mutableStateOf("") }
    var ready by remember { mutableStateOf(false) }
    val showSheet = remember { mutableStateOf(false) }

    val develop = state.getBoolean(developKey, false)
    // 解密后的捐赠数据只读一次盘：排序 / 方向 / 搜索词变化按这份缓存重排表格，不再读盘解密
    var datas by remember { mutableStateOf<JSONArray?>(null) }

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

    /** 按当前排序方式、方向与搜索词把数据重建成 markdown 表格。 */
    fun buildMarkdown(array: JSONArray): String {
        val markdownList = ArrayList<String>()
        if (!showDetail) {
            formatUserInfo(array, markdownList, otherCurrency, sortMode, isReverse, filterString, develop)
        } else {
            formatUserDetailInfo(array, markdownList, otherCurrency, sortMode, isReverse, filterString, develop)
        }
        return formatStringAuto(markdownList, "\n")
    }

    /** 读数据并渲染成当前视图的 markdown；排序 / 搜索变化走的也是这条路径，命中缓存时不碰磁盘。 */
    suspend fun loadJson(): String? = loadDatas()?.let { buildMarkdown(it) }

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
                // 文件刚被覆盖，缓存作废后重新解密
                datas = null
                loadJson()?.let { markdown = it }
            } else {
                c.showToast("Exception while download data!")
            }
        } catch (e: Exception) {
            c.showToast("Exception while download data!")
            LogUtils.e("downloadJson", "download", e.toString(), true)
        }
    }

    suspend fun checkDonateData() {
        try {
            val getJson = scope.Get<String>(DONATE_DATA_URL).await()
            val date = JSONObject(getJson).optString("name", "")
            if (date.isBlank()) return
            val lastUpdateDate = state.getString(lastUpdateKey, "null")
            if (date != lastUpdateDate) downloadJson(date)
            else loadJson()?.let { markdown = it }
        } catch (e: Exception) {
            c.showToast("Exception while checking data!")
            LogUtils.e("checkDonateData", "checking", e.toString(), true)
        }
    }

    suspend fun initData() {
        withContext(Dispatchers.IO) {
            val tempDir = File(appContext.cacheDir, "dTemp")
            if (tempDir.exists()) tempDir.delete()
        }
        val dd = File(appContext.filesDir, "dd")
        if (dd.exists()) checkDonateData()
        else downloadJson(formatDate("YYYYMMddHHmm"))
    }

    suspend fun reload() {
        ready = false
        initData()
        ready = true
    }
    donateReloader = ::reload
    DisposableEffect(Unit) {
        onDispose { donateReloader = null }
    }
    LaunchedEffect(Unit) { reload() }

    // ---- UI（搜索框在上，Markdown 内容在下） ----

    val rerunFilter: () -> Unit = {
        scope.launch { loadJson()?.let { markdown = it } }
    }

    // 两条线共用同一次搜索回调：改词后立即按新词重算 markdown
    val onQueryChange: (String) -> Unit = {
        filterString = it
        rerunFilter()
    }

    // 排序项在 remember 计算块里组装（那里没有 Composer），字符串先在这里取一次
    val sortTimeText = stringResource(R.string.donate_info_time)
    val sortMoneyText = stringResource(R.string.donate_info_money)
    val sortOrderText = stringResource(R.string.donate_info_order)
    val sorts = remember(showDetail, sortTimeText, sortMoneyText, sortOrderText) {
        val list = arrayListOf(
            sortTimeText,
            sortMoneyText,
            sortOrderText,
        )
        if (showDetail) list.removeLastOrNull()
        list
    }

    Column(
        modifier = Modifier.fillMaxWidth().pageInset().padding(vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(AppListHeadSpec.FieldToPanelGap),
    ) {
        AppSearchBar(
            query = filterString,
            onQueryChange = onQueryChange,
            placeholder = "Name",
            enabled = ready,
            filterActive = showSheet.value,
            onFilterClick = { showSheet.value = !showSheet.value },
        )
        AnimatedVisibility(visible = showSheet.value) {
            AppSortFilterPanel(
                reverse = isReverse,
                sortMode = sortMode,
                sortLabels = sorts,
                onReverseChange = {
                    isReverse = !isReverse
                    rerunFilter()
                },
                onSortChange = { mode ->
                    sortMode = mode
                    rerunFilter()
                },
                filterContent = {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(AppListHeadSpec.PanelChipGap),
                        verticalArrangement = Arrangement.spacedBy(AppListHeadSpec.PanelChipGap),
                    ) {
                        currentPrefStyle().FilterChip(
                            label = stringResource(R.string.donate_detailed_data),
                            selected = showDetail,
                            onClick = {
                                showDetail = !showDetail
                                state.set(showDetailedKey, showDetail)
                                rerunFilter()
                            },
                            modifier = Modifier,
                            enabled = true,
                        )
                        currentPrefStyle().FilterChip(
                            label = stringResource(R.string.donate_other_currency),
                            selected = otherCurrency,
                            onClick = {
                                otherCurrency = !otherCurrency
                                state.set(showOtherCurrencyKey, otherCurrency)
                                rerunFilter()
                            },
                            modifier = Modifier,
                            enabled = true,
                        )
                    }
                },
            )
        }

        val markwon = remember {
            Markwon.builder(appContext).usePlugin(TablePlugin.create(appContext)).build()
        }
        AndroidView(
            factory = { ctx -> android.widget.TextView(ctx) },
            modifier = Modifier.fillMaxWidth(),
            update = { tv ->
                tv.setTextIsSelectable(true)
                if (markdown.isNotBlank()) markwon.setMarkdown(tv, markdown)
            },
        )
    }
}
