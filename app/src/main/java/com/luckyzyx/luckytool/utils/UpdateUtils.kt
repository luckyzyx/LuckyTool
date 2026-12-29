package com.luckyzyx.luckytool.utils

import android.content.Context
import android.content.Intent
import android.provider.Settings
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.FileProvider
import androidx.core.net.toUri
import com.drake.net.Get
import com.drake.net.component.Progress
import com.drake.net.interfaces.ProgressListener
import com.drake.net.scope.NetCoroutineScope
import com.drake.net.utils.scopeNet
import com.highcapable.betterandroid.ui.extension.view.textColor
import com.luckyzyx.luckytool.BuildConfig
import com.luckyzyx.luckytool.R
import com.luckyzyx.luckytool.ui.compose.components.AppPopupMenu
import com.luckyzyx.luckytool.ui.compose.components.currentDialogStyle
import com.luckyzyx.luckytool.ui.compose.components.rememberMenuAnchor
import io.noties.markwon.AbstractMarkwonPlugin
import io.noties.markwon.Markwon
import io.noties.markwon.core.MarkwonTheme
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.io.File
import java.security.MessageDigest

/**
 * 应用更新工具：检测 GitHub 最新发布、解析并缓存版本信息、校验下载的安装包并拉起安装。
 * 网络或解析失败时回放本地缓存，只在没有缓存时通过回调交给调用方决定是否提示。
 * 发布信息缓存在本机 SettingsPrefs 中，用带 update_cache 前缀的键与设置项区分，只保存在本机。
 * @property context 用于读取缓存、包信息与拉起安装的上下文
 */
class UpdateUtils(val context: Context) {

    /** 更新检测使用的接口地址、缓存键与有效期。 */
    companion object {
        /** 日志标签 */
        private const val TAG = "UpdateUtils"

        /** 最新发布接口：只要 latest，草稿与预发布不会出现在这里 */
        private const val API_LATEST =
            "https://api.github.com/repos/Xposed-Modules-Repo/com.luckyzyx.luckytool/releases/latest"

        /** 发布信息缓存在本机 SettingsPrefs 中的键前缀：把缓存键与设置项的键区分开 */
        private const val KEY_CACHE_PREFIX = "update_cache_"

        /** 缓存里保存最新发布原始 JSON 的键 */
        private const val KEY_RELEASE = KEY_CACHE_PREFIX + "release"

        /** 缓存里记录最新发布写入时间（毫秒时间戳）的键 */
        private const val KEY_RELEASE_TIME = KEY_CACHE_PREFIX + "release_time"

        /** 缓存有效期：未授权接口每小时只允许 60 次，六小时内反复进主页没有重新拉取的意义 */
        private const val CACHE_TTL = 6 * 60 * 60 * 1000L
    }

    @Suppress("unused")
    /** 酷安市场的 LuckyTool 下载页地址，作为备用分发入口保留 */
    val coolmarketUrl =
        "https://dl.coolapk.com/down?pn=com.coolapk.market&id=NDU5OQ&h=46bb9d98&from=from-web"

    /** 最新发布解析后的界面展示数据。 */
    data class UpdateInfo(
        /** 发布版本名，缺失时回落为安装包文件名 */
        val name: String,
        /** 版本号（取 tag 数字前缀，读不到再从安装包名里的数字兜底） */
        val code: Int,
        /** 发布说明正文（Markdown） */
        val changeLog: String,
        /** 安装包文件名 */
        val fileName: String,
        /** 安装包直链下载地址 */
        val downloadUrl: String,
        /** 发布详情页地址 */
        val downloadPage: String,
        /** 安装包下载次数（接口原样字符串） */
        val downloadCount: String,
        /** 安装包体积（字节，浮点保存） */
        val fileSize: Float,
        /** 发布时间，已去掉 ISO8601 的 T 与 Z */
        val updateTime: String,
        /** 发布资产的 SHA-256：GitHub 在 assets[].digest 里给，用来校验下载结果 */
        val sha256: String? = null
    )

    /**
     * 检测最新发布。
     *
     * 回调都在主线程。失败不弹提示：自动检测发生在进主页时，弹「请检查网络」既给不出下一步，
     * 又会盖住页面，所以只记日志，把失败交给需要提示的调用方（[onFailed]）自己处理。
     * 手上有缓存（哪怕已过期）就继续用缓存，更新入口照常可用。
     *
     * @param force 跳过缓存直接联网：手动点「立即检测」时用，缓存里的结论对用户没有意义
     * @param onFailed 既拉不到新数据、手上也没有缓存时调用，让调用方决定要不要提示
     */
    fun checkUpdate(
        force: Boolean = false,
        onFailed: (() -> Unit)? = null,
        result: (UpdateInfo) -> Unit
    ) {
        val cached = readCachedRelease()
        // 未强制刷新且缓存仍在有效期内时直接回放，不发起网络请求
        if (!force && cached != null && System.currentTimeMillis() - cached.second < CACHE_TTL) {
            result(cached.first)
            return
        }
        scopeNet {
            val json = Get<String>(API_LATEST) {
                // 不带 UA 的请求会被接口直接拒绝；Accept 与版本头用官方推荐的固定组合
                addHeader("Accept", "application/vnd.github+json")
                addHeader("X-GitHub-Api-Version", "2022-11-28")
                addHeader("User-Agent", "LuckyTool/${BuildConfig.VERSION_NAME}")
            }.await()
            val info = parseRelease(json)
            if (info == null) {
                if (cached != null) result(cached.first) else onFailed?.invoke()
                return@scopeNet
            }
            saveRelease(json)
            result(info)
        }.catch {
            LogUtils.w(TAG, "checkUpdate", it.message ?: it.javaClass.simpleName)
            if (cached != null) result(cached.first) else onFailed?.invoke()
        }
    }

    /**
     * 解析最新的发布信息；任何一项不符合预期都返回 null，由调用方决定回放缓存还是保持安静。
     *
     * 版本号先取 tag 的数字前缀（20950-1.3.4），tag 换了格式再从资产名里的数字兜底，
     * 两处都对不上才算解析失败。
     */
    private fun parseRelease(json: String): UpdateInfo? {
        val release = try {
            JSONObject(json)
        } catch (e: JSONException) {
            LogUtils.w(TAG, "parseRelease", e.message ?: "invalid json")
            return null
        }
        // latest 接口不会给草稿与预发布，但别把测试发布当成正式版推给用户
        if (release.optBoolean("draft") || release.optBoolean("prerelease")) return null
        val assets = release.optJSONArray("assets") ?: JSONArray()
        // 第一个资产不一定是安装包：只认已上传且后缀是 apk 的那一个
        val apk = (0 until assets.length())
            .mapNotNull { assets.optJSONObject(it) }
            .firstOrNull {
                it.optString("state", "uploaded") == "uploaded" &&
                        it.optString("name").endsWith(".apk", ignoreCase = true)
            } ?: return null
        val fileName = apk.optString("name")
        val code = release.optString("tag_name").substringBefore("-").toIntOrNull()
            ?: Regex("""(\d{3,})""").find(fileName)?.groupValues?.get(1)?.toIntOrNull()
            ?: return null
        return UpdateInfo(
            name = release.optString("name").ifEmpty { fileName },
            code = code,
            changeLog = release.optString("body"),
            fileName = fileName,
            downloadUrl = apk.optString("browser_download_url"),
            downloadPage = release.optString("html_url"),
            downloadCount = apk.optString("download_count"),
            fileSize = apk.optLong("size").toFloat(),
            // ISO8601 的 T 与 Z 对用户没有意义，去掉换成普通时间
            updateTime = release.optString("published_at").replace("T", " ").replace("Z", ""),
            sha256 = apk.optString("digest").removePrefix("sha256:").ifEmpty { null }
        )
    }

    /**
     * 读上次成功拿到的发布信息，连同写入时间。
     */
    private fun readCachedRelease(): Pair<UpdateInfo, Long>? {
        val raw = context.getString(SettingsPrefs, KEY_RELEASE)
        if (raw.isEmpty()) return null
        val info = parseRelease(raw) ?: return null
        return info to context.getLong(SettingsPrefs, KEY_RELEASE_TIME, 0L)
    }

    /** 把最新发布的原始 JSON 与写入时间存进本机 SettingsPrefs 缓存 */
    private fun saveRelease(json: String) {
        context.putString(SettingsPrefs, KEY_RELEASE, json)
        context.putLong(SettingsPrefs, KEY_RELEASE_TIME, System.currentTimeMillis())
    }

    /**
     * 校验下载结果是不是发布里声明的那个安装包：先比大小，发布带了 SHA-256 再算一次摘要。
     *
     * 走镜像时最容易拿到错误页或别的版本，装上去会被系统当成损坏包；
     * 校验不过就当下载失败处理，由调用方删文件重来。摘要要读整个文件，别在主线程调。
     */
    fun verifyApk(file: File, info: UpdateInfo): Boolean {
        if (!file.isFile) return false
        if (info.fileSize > 0 && file.length() != info.fileSize.toLong()) {
            LogUtils.w(TAG, "verifyApk", "size ${file.length()} != ${info.fileSize}")
            return false
        }
        val expected = info.sha256 ?: return true
        val actual = runCatching { sha256(file) }.getOrNull()
        if (actual == null || !actual.equals(expected, ignoreCase = true)) {
            LogUtils.w(TAG, "verifyApk", "sha256 $actual != $expected")
            return false
        }
        return true
    }

    /** 计算文件的 SHA-256 小写十六进制摘要；IO 异常由调用方处理 */
    private fun sha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                digest.update(buffer, 0, read)
            }
        }
        return digest.digest().joinToString("") {
            it.toInt().and(0xff).toString(16).padStart(2, '0')
        }
    }

    /**
     * 准备下载文件路径
     */
    fun prepareApkFile(fileName: String): File =
        File(FileUtils.checkDownloadDir(context, "LuckyTool"), fileName).apply {
            // 目标路径被同名目录占用时先删除，否则下载无法写入文件
            if (isDirectory) delete()
        }

    /**
     * 下载源列表：按当前生效清单（远端清单或内置表）把发布里的下载地址填进去。
     *
     * 清单本身由 [UpdateSources] 维护，这里只负责把候选地址报给下载菜单。
     */
    fun downloadSources(downloadUrl: String): List<Pair<String, String>> =
        UpdateSources.resolve(context, downloadUrl)

    /**
     * 拉起系统安装界面：已获得「安装未知来源应用」权限时经 FileProvider 打开 APK；
     * 未获得时提示并跳转本应用的未知来源安装设置页。
     */
    fun installApk(apkFile: File) {
        if (context.packageManager.canRequestPackageInstalls()) {
            // 经 FileProvider 暴露文件并授予读权限，避免 Android 7+ 的 FileUriExposedException
            val intent = Intent(Intent.ACTION_VIEW)
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            val uri =
                FileProvider.getUriForFile(context, "${context.packageName}.FileProvider", apkFile)
            intent.setDataAndType(uri, "application/vnd.android.package-archive")
            context.startActivity(intent)
        } else {
            // 没有安装权限时先引导用户到系统设置页开启
            context.showToast(context.getString(R.string.install_apk_toast))
            val intent = Intent(
                Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                "package:${context.packageName}".toUri()
            )
            context.startActivity(intent)
        }
    }
}

/**
 * 更新日志 Compose 对话框
 *
 * 主操作「直接更新」按本地有没有装好的包分两条路：已有就交给「已下载」弹窗直接安装，
 * 没有就在本弹窗里弹出下载源菜单，不再另开选源对话框。下载进度显示在这个按钮上：下载期间
 * 弹窗不换面，日志照样能滚动阅读，退出下载的唯一入口是次级位的「取消」（取消即删除半成品文件）。
 * 空闲时只有开发模式允许直接关闭弹窗，普通模式只能通过弹窗动作离开；下载中返回键等同于取消下载。
 *
 * @param isDev 开发模式：允许直接关闭空闲弹窗（返回键与点击外部）
 * @param onInstallExisting 本地已有安装包：交给调用方切到「已下载」弹窗
 */
@Composable
fun UpdateChangelogDialog(
    context: Context,
    info: UpdateUtils.UpdateInfo,
    isDev: Boolean,
    onInstallExisting: (File) -> Unit,
    onDismiss: () -> Unit
) {
    val version = "${stringResource(R.string.version_name)}: ${info.name}(${info.code})"
    val count = "${stringResource(R.string.download_count)}: ${info.downloadCount}"
    val size = "${stringResource(R.string.file_size)}: ${formatFileSize(info.fileSize)}"
    val time = "${stringResource(R.string.update_time)}: ${info.updateTime}"
    // 弹窗标题已经写了「检测到新版本」，正文不用再顶一行一级大标题，二级标题足够分段
    val finalText =
        "## LuckyTool v${info.name}\n- $version\n- $count\n- $size\n- $time\n${info.changeLog}"
    val textColor = MaterialTheme.colorScheme.onSurface.toArgb()
    val linkColor = MaterialTheme.colorScheme.primary.toArgb()
    val codeBgColor = MaterialTheme.colorScheme.surfaceVariant.toArgb()
    // 正文是原生 TextView，拿不到 Compose 的主题色，链接与代码配色只能交给 Markwon 显式指定
    val markwon = remember(context, textColor, linkColor, codeBgColor) {
        Markwon.builder(context)
            .usePlugin(object : AbstractMarkwonPlugin() {
                // 原生 TextView 拿不到 Compose 配色，把主题色显式写进 Markwon 主题
                override fun configureTheme(builder: MarkwonTheme.Builder) {
                    builder.linkColor(linkColor)
                        .codeTextColor(textColor)
                        .codeBlockTextColor(textColor)
                        .codeBackgroundColor(codeBgColor)
                }
            })
            .build()
    }
    var percent by remember { mutableIntStateOf(0) }
    var downloadScope by remember { mutableStateOf<NetCoroutineScope?>(null) }
    // 下载地址归弹窗自己管：选源菜单在这里弹，HomePage 只关心「要不要去装」
    var downloadUrl by remember { mutableStateOf<String?>(null) }
    var sourceMenuExpanded by remember { mutableStateOf(false) }
    // 下载源菜单不画触发器：由「直接更新」按钮把这次点击的触点交给菜单定位
    val sourceMenuAnchor = rememberMenuAnchor()
    // 先按当前生效清单铺好菜单，远端清单拉到之后整表替换（拉不到就保持这一份）
    var sources by remember(info.downloadUrl) {
        mutableStateOf(UpdateUtils(context).downloadSources(info.downloadUrl))
    }
    LaunchedEffect(info.downloadUrl) {
        UpdateSources.refresh(context) { list, _ ->
            sources = UpdateSources.resolve(list, info.downloadUrl)
        }
    }
    // 下载由弹窗自己跑：进度要落在本弹窗的按钮上，协程跟着弹窗一起存活
    LaunchedEffect(downloadUrl) {
        val url = downloadUrl ?: return@LaunchedEffect
        percent = 0
        val util = UpdateUtils(context)
        val apkFile = util.prepareApkFile(info.fileName)
        val scope = scopeNet {
            // 已存在的安装包先验一遍：镜像写坏的残留直接装会失败，删掉重下更省事
            if (apkFile.isFile) {
                val cachedOk = withContext(Dispatchers.IO) { util.verifyApk(apkFile, info) }
                if (cachedOk) {
                    util.installApk(apkFile)
                    onDismiss()
                    return@scopeNet
                }
                apkFile.delete()
            }
            val downFile = Get<File>(url) {
                setDownloadDir(apkFile)
                addDownloadListener(object : ProgressListener(100) {
                    // 下载进度回写到按钮文案，驱动 Compose 重组
                    override fun onProgress(p: Progress) {
                        percent = p.progress()
                    }
                })
            }.await()
            // 摘要要遍历整个安装包，别占着主线程算
            val valid = withContext(Dispatchers.IO) { util.verifyApk(downFile, info) }
            if (!valid) {
                downFile.delete()
                context.showToast(context.getString(R.string.download_verify_failed))
                downloadUrl = null
                return@scopeNet
            }
            util.installApk(downFile)
            onDismiss()
        }
        downloadScope = scope
        // 失败要有出口：否则按钮会停在某个百分比上不再动
        scope.catch { e ->
            if (e is CancellationException) return@catch
            LogUtils.w("UpdateUtils", "download", e.message ?: e.javaClass.simpleName)
            apkFile.delete()
            context.showToast(context.getString(R.string.net_download_error))
            downloadUrl = null
        }
    }
    // 直接更新是主操作，下载页放次级位；下载中这次级位让给「取消」
    val onOpenDownloadPage = {
        context.startActivity(Intent(Intent.ACTION_VIEW, info.downloadPage.toUri()))
    }
    val downloading = downloadUrl != null
    val cancelDownload = {
        downloadScope?.cancel()
        UpdateUtils(context).prepareApkFile(info.fileName).delete()
        downloadUrl = null
    }
    // 主操作分两条路：本地已有安装包就直接去装，没有才弹下载源菜单
    val onPrimaryClick = {
        val apkFile = UpdateUtils(context).prepareApkFile(info.fileName)
        if (apkFile.isFile) onInstallExisting(apkFile) else sourceMenuExpanded = true
    }
    val downloadingLabel = stringResource(R.string.downloading)
    val directUpdateLabel = stringResource(R.string.direct_update)
    val downloadPageLabel = stringResource(R.string.go_download_page)
    val cancelLabel = stringResource(R.string.cancel_button)
    // 下载中每跳一个百分比都会重组：正文没变就不该重新解析一遍 markdown
    val renderKey = remember(textColor, linkColor, finalText) {
        "$textColor|$linkColor|$finalText"
    }
    // 正文是 Markwon 渲染出的可选择 TextView，自己不套滚动：滚动与高度上限由弹层正文槽给
    currentDialogStyle().Alert(
        // 下载中按返回键等同于放弃这次下载：不给后台留一个「看不见还在装」的任务；
        // 空闲时只有开发模式才允许直接关闭
        onDismissRequest = { if (downloading) cancelDownload() else onDismiss() },
        confirmLabel = if (downloading) "$downloadingLabel $percent%" else directUpdateLabel,
        // 下载中按钮只当进度用：禁掉点击，退出下载走次级位的「取消」；空闲时点它选下载源
        onConfirm = onPrimaryClick,
        confirmEnabled = !downloading,
        confirmAnchor = sourceMenuAnchor,
        title = stringResource(R.string.check_update_hint),
        secondaryLabel = if (downloading) cancelLabel else downloadPageLabel,
        onSecondary = if (downloading) cancelDownload else onOpenDownloadPage,
        // 非开发模式空闲时禁用返回键与点击外部，用户必须从「直接更新 / 前往下载页」离开；
        // 下载中任何模式都可响应返回以取消下载
        dismissible = downloading || isDev,
    ) {
        AndroidView(
            factory = { ctx -> android.widget.TextView(ctx) },
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 12.dp),
            update = { tv ->
                if (tv.tag != renderKey) {
                    tv.tag = renderKey
                    tv.setTextIsSelectable(true)
                    // 宿主主题只跟随系统深浅色，不跟随应用内的外观设置：正文色必须显式给，
                    // 否则深色外观配浅色系统时是黑字落在深色弹窗卡片上
                    tv.textColor = textColor
                    markwon.setMarkdown(tv, finalText)
                }
            },
        )
        // 菜单不画触发器：按「直接更新」按钮的点击位置展开
        AppPopupMenu(
            expanded = sourceMenuExpanded,
            onDismissRequest = { sourceMenuExpanded = false },
            items = sources.map { it.first },
            headerText = stringResource(R.string.select_download_source),
            anchor = sourceMenuAnchor,
            onSelect = { index ->
                // 选中即开始下载：菜单收起、按钮换成进度，弹窗不换面
                sources.getOrNull(index)?.let { (_, url) -> downloadUrl = url }
            },
        )
    }
}

/**
 * 已下载安装 Compose 对话框：展示安装包文件名与体积，提供安装、重新下载两个动作；关闭弹窗不会删除安装包。
 * 只有开发模式允许直接关闭，普通模式必须选择安装或重新下载后才能离开。
 *
 * @param isDev 开发模式：允许直接关闭弹窗（返回键与点击外部）
 */
@Composable
fun UpdateDownloadedDialog(
    apkFile: File,
    isDev: Boolean,
    onDismiss: () -> Unit,
    onDownloadAgain: () -> Unit,
    onInstall: () -> Unit
) {
    val size = formatFileSize(FileUtils.getFileSize(apkFile).toFloat())
    val detail = "${apkFile.name}\n$size"
    // 安装是主操作，重新下载放次级位；关掉弹窗不删包，下次检测还在
    currentDialogStyle().Alert(
        onDismissRequest = onDismiss,
        confirmLabel = stringResource(R.string.install),
        onConfirm = onInstall,
        title = stringResource(R.string.downloaded),
        message = detail,
        secondaryLabel = stringResource(R.string.download_again),
        onSecondary = onDownloadAgain,
        // 普通模式禁用返回键与点击外部：必须从两个动作里选一个离开
        dismissible = isDev,
    )
}