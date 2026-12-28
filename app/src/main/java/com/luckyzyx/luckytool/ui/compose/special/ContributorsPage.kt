package com.luckyzyx.luckytool.ui.compose.special

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.luckyzyx.luckytool.R
import com.luckyzyx.luckytool.data.ContributorInfo
import com.luckyzyx.luckytool.ui.compose.PageSpec
import com.luckyzyx.luckytool.ui.compose.components.NoteTone
import com.luckyzyx.luckytool.ui.compose.components.PrefButton
import com.luckyzyx.luckytool.ui.compose.components.PrefGroup
import com.luckyzyx.luckytool.ui.compose.components.PrefNote
import com.luckyzyx.luckytool.ui.compose.components.PrefRow
import com.luckyzyx.luckytool.ui.compose.components.PrefRowChevron
import com.luckyzyx.luckytool.ui.compose.components.currentPrefStyle
import com.luckyzyx.luckytool.ui.compose.components.pageInset
import com.luckyzyx.luckytool.utils.GitHubContributors
import com.luckyzyx.luckytool.utils.PrefState
import com.luckyzyx.luckytool.utils.SettingsPrefs
import com.luckyzyx.luckytool.utils.openUrl
import com.luckyzyx.luckytool.utils.showToast
import kotlinx.coroutines.launch

/** 贡献者头像的展示尺寸；与行首图标槽同宽，加载失败时同尺寸的首字母圆形占位兜底。 */
private val ContributorAvatarSize = 40.dp

/**
 * 贡献者页：从 GitHub 仓库贡献者接口读取名单并按贡献次数展示。
 *
 * 数据来自 [GitHubContributors]：进入页面先展示本地缓存，缓存过期再联网刷新；下拉刷新强制联网。
 * 列表用 [PrefGroup] 一次组合全部行，打开页面时每个头像的 Coil 请求都会自动发起；
 * 任意一行可点进对应 GitHub 主页，头像加载失败时保留首字母占位。
 */
object ContributorsPage {

    /** 下拉刷新加载器，由内容组合时登记，离开组合后置空 */
    internal var refresh: (suspend () -> Unit)? = null

    /** 页面规格：无作用域、无重启，整页由 [ContributorsContent] 渲染 */
    val spec = PageSpec(
        pageKey = "contributors",
        prefsName = SettingsPrefs,
        packName = "",
        scopes = arrayOf(),
        restartEnabled = false,
        onRefresh = { refresh?.invoke() },
    ) {
        val title = context?.getString(R.string.contributors)
        custom(key = "contributors_content", title = title) {
            ContributorsContent()
        }
    }
}

/** 贡献者页渲染体：加载、刷新与错误态状态机都在这里，列表与头像全部随成功数据自动组合。 */
@Composable
private fun ContributorsContent() {
    val context = LocalContext.current
    val appContext = context.applicationContext
    val prefsState = remember { PrefState.of(appContext, SettingsPrefs) }
    val scope = rememberCoroutineScope()
    val loadFailedText = stringResource(R.string.contributors_load_failed)
    val retryText = stringResource(R.string.contributors_retry)

    // null 表示还没有任何可展示数据；首次加载、重试与错误态都由它和 loading/failed 共同决定
    var contributors by remember { mutableStateOf<List<ContributorInfo>?>(null) }
    var loading by remember { mutableStateOf(true) }
    var failed by remember { mutableStateOf(false) }

    /**
     * 读取并刷新贡献者：先展示缓存，缓存过期或 force 时联网；联网失败时保留已有缓存，
     * 只有一份数据都没有时才进入错误态。force 刷新失败用 toast 提示，后台过期刷新失败保持安静。
     */
    suspend fun load(force: Boolean) {
        val cached = GitHubContributors.cached(appContext)
        if (cached != null) {
            contributors = cached
            failed = false
            loading = false
            if (!force && GitHubContributors.isCacheFresh(appContext)) return
        } else if (contributors == null) {
            loading = true
            failed = false
        }
        val fresh = GitHubContributors.refresh(appContext)
        loading = false
        if (fresh != null) {
            contributors = fresh
            failed = false
            return
        }
        if (contributors == null) {
            failed = true
        } else if (force) {
            context.showToast(loadFailedText)
        }
    }

    LaunchedEffect(Unit) { load(force = false) }
    ContributorsPage.refresh = { load(force = true) }
    DisposableEffect(Unit) {
        onDispose { ContributorsPage.refresh = null }
    }

    Column(
        modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        PrefNote(
            text = stringResource(R.string.contributors_summary),
            modifier = Modifier.pageInset().padding(top = 8.dp),
        )

        val list = contributors
        if (list == null) {
            if (failed) {
                PrefNote(
                    text = loadFailedText,
                    modifier = Modifier.fillMaxWidth().pageInset().padding(vertical = 24.dp),
                    textAlign = TextAlign.Center,
                    tone = NoteTone.Error,
                )
                PrefButton(
                    text = retryText,
                    onClick = { scope.launch { load(force = true) } },
                    modifier = Modifier.pageInset().fillMaxWidth(),
                )
            } else if (loading) {
                Box(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 32.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    currentPrefStyle().Progress(Modifier)
                }
            }
        } else if (list.isEmpty()) {
            PrefNote(
                text = stringResource(R.string.contributors_empty),
                modifier = Modifier.fillMaxWidth().pageInset().padding(vertical = 24.dp),
                textAlign = TextAlign.Center,
            )
        } else {
            PrefGroup(
                state = prefsState,
                footer = stringResource(R.string.contributors_source_footer),
            ) {
                list.forEach { contributor ->
                    // 行首带头像：声明 hasLeading 让 COUI 布局按图标槽调整行高与分隔线
                    custom(key = "contributor_${contributor.login}", hasLeading = true) {
                        PrefRow(
                            title = contributor.login,
                            summary = stringResource(
                                R.string.contributors_contributions,
                                contributor.contributions,
                            ),
                            leading = { ContributorAvatar(contributor) },
                            trailing = { PrefRowChevron() },
                            onClick = { context.openUrl(contributor.htmlUrl) },
                            iconSize = ContributorAvatarSize,
                        )
                    }
                }
            }
        }
    }
}

/**
 * 贡献者头像：首字母圆形占位居底，Coil 的 [AsyncImage] 自动加载网络头像并覆盖在占位之上。
 *
 * 图片加载中或失败时占位一直可见，避免头像区域出现空白或整行跳动；头像为装饰性内容，
 * 登录名已经由行标题提供，因此不重复设置无障碍描述。
 */
@Composable
private fun ContributorAvatar(contributor: ContributorInfo) {
    Box(
        modifier = Modifier
            .size(ContributorAvatarSize)
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.secondaryContainer),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = contributor.login.take(1).uppercase(),
            color = MaterialTheme.colorScheme.onSecondaryContainer,
            style = MaterialTheme.typography.titleSmall,
        )
        AsyncImage(
            model = contributor.avatarUrl,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.size(ContributorAvatarSize),
        )
    }
}