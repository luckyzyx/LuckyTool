package com.luckyzyx.luckytool.ui.compose.special

import android.content.Context
import androidx.annotation.StringRes
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import com.drake.net.Get
import com.luckyzyx.luckytool.R
import com.luckyzyx.luckytool.ui.compose.PageSpec
import com.luckyzyx.luckytool.utils.AESCrypt
import com.luckyzyx.luckytool.utils.LogUtils
import com.luckyzyx.luckytool.utils.PrefState
import com.luckyzyx.luckytool.utils.SettingsPrefs
import com.luckyzyx.luckytool.utils.formatDate
import com.luckyzyx.luckytool.utils.safeOfNull
import com.luckyzyx.luckytool.utils.showToast
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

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
        selfRendered = true,
        contentMaterial = { DonateBody(context, state, listState) },
    ) {}
}

@Composable
private fun DonateBody(c: Context, state: PrefState, listState: LazyListState) {
    val appContext = c.applicationContext
    val decodeErrorText = stringResource(R.string.donate_data_decode_error)
    val scope = rememberCoroutineScope()
    var ready by remember { mutableStateOf(false) }
    var data by remember { mutableStateOf<DonateRows?>(null) }

    suspend fun loadData() {
        val dd = File(appContext.filesDir, "dd")
        val decoded = withContext(Dispatchers.IO) {
            safeOfNull {
                JSONObject(AESCrypt.decrypt(dd.readText())).optJSONArray("datas") ?: JSONArray()
            }
        }
        if (decoded == null) {
            withContext(Dispatchers.IO) { dd.delete() }
            c.showToast(decodeErrorText)
            return
        }
        data = withContext(Dispatchers.Default) { DonateRows(decoded) }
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
                loadData()
            } else {
                c.showToast("Exception while download data!")
            }
        } catch (e: Exception) {
            c.showToast("Exception while download data!")
            LogUtils.e("downloadJson", "download", e.toString(), true)
        }
    }

    /** 本地缓存可用时先显示名单，远端版本有变化时再更新。 */
    suspend fun checkDonateData() {
        try {
            val getJson = scope.Get<String>(DONATE_DATA_URL).await()
            val date = JSONObject(getJson).optString("name", "")
            if (date.isBlank()) return
            val lastUpdateDate = state.getString(lastUpdateKey, "null")
            if (date != lastUpdateDate || data == null) downloadJson(date)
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
        if (dd.exists()) {
            if (data == null) loadData()
            checkDonateData()
        } else {
            downloadJson(formatDate("YYYYMMddHHmm"))
        }
    }

    /** 下拉刷新入口：先关闭头部可用性，跑完数据管线后恢复；管线异常只记日志，不逃逸到页面线程 */
    suspend fun reload() {
        ready = false
        runCatching { initData() }
            .onFailure { LogUtils.e("DonatePage", "reload", "init donate data failed: $it", true) }
        ready = true
    }
    DisposableEffect(state) {
        donateReloader = ::reload
        onDispose { donateReloader = null }
    }
    LaunchedEffect(state) { reload() }

    DonateList(data, ready, state, listState)
}
