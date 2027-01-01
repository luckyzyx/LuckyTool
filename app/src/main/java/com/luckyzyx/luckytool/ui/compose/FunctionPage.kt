package com.luckyzyx.luckytool.ui.compose

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.itos.coui.scroll.couiVerticalScroll
import com.itos.coui.text.CouiTextKind
import com.itos.coui.text.Text as CouiText
import com.itos.coui.theme.CouiTheme
import com.luckyzyx.luckytool.R
import com.luckyzyx.luckytool.data.AppVerInfo
import com.luckyzyx.luckytool.ui.activity.MainActivity
import com.luckyzyx.luckytool.ui.compose.components.FunctionTopBarActions
import com.luckyzyx.luckytool.ui.compose.components.LocalPageTopInset
import com.luckyzyx.luckytool.ui.compose.components.PageScreen
import com.luckyzyx.luckytool.ui.compose.components.RestartMenuTopBarAction
import com.luckyzyx.luckytool.ui.compose.components.ScrollTarget
import com.luckyzyx.luckytool.ui.compose.components.TopBarActionButton
import com.luckyzyx.luckytool.ui.compose.components.TopBarOverflowItem
import com.luckyzyx.luckytool.ui.compose.components.TopBarOverflowMenu
import com.luckyzyx.luckytool.ui.compose.components.PageScaffold
import com.luckyzyx.luckytool.ui.compose.components.NoteTone
import com.luckyzyx.luckytool.ui.compose.components.PrefNote
import com.luckyzyx.luckytool.ui.compose.components.PrefRowTitle
import com.luckyzyx.luckytool.ui.compose.components.currentPrefStyle
import com.luckyzyx.luckytool.ui.theme.LocalUiMode
import com.luckyzyx.luckytool.ui.theme.UiMode
import com.luckyzyx.luckytool.utils.AppUtils
import com.luckyzyx.luckytool.utils.PrefState
import com.luckyzyx.luckytool.utils.RestartMenuUtils
import com.luckyzyx.luckytool.utils.sendPrefsValue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** 功能标签页只展示功能树；搜索是独立的一级标签页，功能页由二级页宿主 PageActivity 承载。 */
@Composable
fun FunctionPage(
    activity: MainActivity,
    onOpenPage: (pageKey: String, title: String) -> Unit,
) {
    // 面板外壳自己要按 visible 常驻组合才能跑退场动画，所以状态留在这里、外壳不包 if
    val showVersionInfo = remember { mutableStateOf(false) }
    // 重启菜单是顶栏的弹出菜单，这里只留它选中的动作，动作层在页面根部换层成对话框
    var pendingRestartAction by remember { mutableStateOf<String?>(null) }

    VersionInfoSheet(visible = showVersionInfo)

    RestartMenuUtils.RestartMenuDialogs(activity, pendingRestartAction) { pendingRestartAction = null }

    FunctionTreeScreen(
        onOpenPage = onOpenPage,
        onShowVersionInfo = { showVersionInfo.value = true },
        onRestart = { pendingRestartAction = it },
    )
}

/** 功能树：50 页固定顺序（PageRegistry.treeOrder），spec 手动不可见、单 App 作用域未安装或空索引页隐藏（selfRendered 特殊页除外） */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun FunctionTreeScreen(
    onOpenPage: (pageKey: String, title: String) -> Unit,
    onShowVersionInfo: () -> Unit,
    onRestart: (String) -> Unit,
) {
    val context = LocalContext.current
    // 以 Configuration 作 key：语言/字号等变化后需要重建行数据里的页面标题
    val configuration = LocalConfiguration.current
    val iconSize = with(LocalDensity.current) { 48.dp.roundToPx() }
    // 先渲染 App 启动时预取的旧快照，后台重算后替换：不再现场跑 50 页偏好 DSL + PackageManager IPC
    val snapshot by FunctionPageData.snapshot.collectAsStateWithLifecycle()
    LaunchedEffect(configuration, iconSize) {
        FunctionPageData.revalidate(context, iconSize)
    }
    val rows = snapshot?.rows?.map { FunctionRow(it.pageKey, it.title, it.summary, it.packName) }.orEmpty()

    PageScaffold(
        title = stringResource(R.string.nav_function),
        actions = {
            FunctionTopBarActions(
                onRestart = onRestart,
                onVersionInfo = onShowVersionInfo,
            )
        },
    ) { padding ->
        FunctionList(
            rows = rows,
            padding = padding,
            onOpenPage = onOpenPage,
        )
    }
}

/** 功能页宿主：类型安全 PageRoute → 任意已注册 PageSpec（MainShell 跨 tab 全屏直达也复用） */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun PageHost(
    route: PageRoute,
    onBack: () -> Unit,
    onNavigate: (pageKey: String, title: String?) -> Unit,
) {
    val context = LocalContext.current
    val spec = PageRegistry[route.pageKey]
    val title = route.title.ifBlank { spec?.let { pageTitle(context, it) } ?: route.pageKey }
    val screen = spec?.screen
    if (screen != null) {
        screen(title, onBack)
        return
    }
    // 本页作用域菜单选中的动作，动作层同样在骨架之后换层成对话框
    var pendingScopeAction by remember { mutableStateOf<String?>(null) }

    // 有图标且声明 showAsAction 的直接显示为图标按钮，其余收进溢出菜单
    val topActions = spec?.topActions.orEmpty()
    val overflowActions = topActions.filter { !(it.showAsAction && it.icon != 0) }

    PageScaffold(
        title = title,
        onBack = onBack,
        collapseEnabled = false,
        actions = {
            if (spec?.restartEnabled == true) {
                RestartMenuTopBarAction(scopes = spec.scopes) { pendingScopeAction = it }
            }
            topActions.forEach { action ->
                if (action.showAsAction && action.icon != 0) {
                    TopBarActionButton(
                        onClick = { spec?.actionHandler?.invoke(action.key) },
                        contentDescription = stringResource(action.labelRes),
                        painter = painterResource(action.icon),
                    )
                }
            }
            if (overflowActions.isNotEmpty()) {
                TopBarOverflowMenu(
                    items = overflowActions.map { action ->
                        TopBarOverflowItem(
                            label = stringResource(action.labelRes),
                            onClick = { spec?.actionHandler?.invoke(action.key) },
                        )
                    },
                    contentDescription = stringResource(R.string.menu_more),
                )
            }
        },
    ) { padding ->
        if (spec == null) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding),
                contentAlignment = Alignment.Center,
            ) {
                // 错误态文字：Material 用 error 色，COUI 的色板没有 error 角色，
                // 由样式位退回 onSurface 满强度（整屏只有这一行字，不会被误读成普通提示）
                PrefNote(text = "Unknown page: ${route.pageKey}", tone = NoteTone.Error)
            }
        } else {
            val state = remember(spec) { PrefState.of(context.applicationContext, spec.prefsName) }
            val sendPrefsValue: (key: String, value: Any) -> Unit = { key, value ->
                context.sendPrefsValue(spec.packName, key, value)
            }
            val jumpTarget = if (route.scrollKey.isNotBlank() && route.scrollPosition >= 0) {
                ScrollTarget(route.scrollKey, route.scrollPosition)
            } else {
                null
            }
            val navigatePage: (target: String, title: String?) -> Unit = { target, title ->
                PageRegistry.pageTargetMap[target]?.let { onNavigate(it, title) }
            }
            // 功能页的刷新由 PrefState.revision + per-key flow 覆盖（写入 → bump → 构建 lambda 重跑），
            // 不再向页面注入 onRestart，也不再重建 Activity；需要重启作用域时用顶栏菜单。
            //
            // 页面内容分派（唯一分派点见 PageContent）：
            // 页面为当前主题线提供了内容槽位时由页面自有布局渲染整页，
            // 否则逐字回落到共享渲染层 PageScreen —— PageScreen 自带 LazyColumn 并渲染全部条目，
            // 直接作为页面内容：不能再包一层 ExpressiveList（同向嵌套 LazyColumn 会以无限高度约束测量而崩溃）。
            // 水平内边距此处不叠加（由作用域内容自带）。
            //
            // 骨架内边距传递：顶栏高度（padding 的 top）经 LocalPageTopInset 交给作用域列表的
            // contentPadding，列表视口铺满整屏、滚动中的行才能进入顶栏下方；水平与底部内边距
            // 仍留在视口外。默认折叠行为由页面骨架统一连接，内容不重复接入同一条滚动连接。
            val layoutDirection = LocalLayoutDirection.current
            val pageContentModifier = Modifier
                .fillMaxSize()
                .consumeWindowInsets(padding)
                .padding(
                    start = padding.calculateStartPadding(layoutDirection),
                    end = padding.calculateEndPadding(layoutDirection),
                    bottom = padding.calculateBottomPadding(),
                )
            val topInset = padding.calculateTopPadding()
            val pageContent: @Composable () -> Unit = {
                CompositionLocalProvider(LocalPageTopInset provides topInset) {
                    PageContent(
                        spec = spec,
                        state = state,
                        modifier = pageContentModifier,
                        sendValue = sendPrefsValue,
                        scrollTarget = jumpTarget,
                        onNavigate = navigatePage,
                    )
                }
            }
            pageContent()
        }
    }

    // 页面级浮层放在骨架之外常驻组合：LazyColumn 只组合视口附近的行，挂在行里的
    // 对话框与协程作用域会随回收消失（快照行一多，点行就弹不出确认框）
    spec?.overlay?.invoke(context)

    RestartMenuUtils.RestartScopeDialogs(
        context = context,
        scopes = spec?.scopes ?: emptyArray(),
        action = pendingScopeAction,
    ) { pendingScopeAction = null }
}

/** 面板保持常驻，包查询只随可见的正文启动，避免进入功能页就访问 PackageManager。 */
@Composable
private fun VersionInfoSheet(visible: MutableState<Boolean>) {
    currentPrefStyle().Sheet(
        visible = visible,
        title = stringResource(R.string.menu_versioninfo),
        modifier = Modifier,
        closeLabel = stringResource(R.string.close),
        doneLabel = null,
        fullScreen = true,
        showDragHandle = false,
    ) {
        val context = LocalContext.current
        val packages = stringArrayResource(R.array.xposed_scope)
        val versions by produceState<List<AppVerInfo>?>(null, context, LocalConfiguration.current) {
            value = withContext(Dispatchers.IO) {
                val apps = AppUtils(context)
                packages.sorted().mapNotNull { apps.getAppVerInfo(it) }
            }
        }
        VersionInfoTable(versions, Modifier.weight(1f))
    }
}

/** 正文保留跨行选择。窄屏或大字号下改为上下排列，给包名和版本号留出整行。 */
@Composable
internal fun VersionInfoTable(versions: List<AppVerInfo>?, modifier: Modifier = Modifier) {
    val style = currentPrefStyle()
    if (versions.isNullOrEmpty()) {
        Box(modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            if (versions == null) style.Progress(Modifier)
            else PrefNote(stringResource(R.string.appinfo_no_match))
        }
        return
    }
    val versionLabel = stringResource(R.string.version)
    BoxWithConstraints(modifier.fillMaxWidth()) {
        val stacked = maxWidth < 320.dp * LocalDensity.current.fontScale
        Column(Modifier.fillMaxSize()) {
            if (!stacked) {
                Row(
                    Modifier.fillMaxWidth().padding(vertical = 8.dp).semantics { heading() },
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    PrefNote(stringResource(R.string.app_label), Modifier.weight(1.2f))
                    PrefNote(versionLabel, Modifier.weight(1f), textAlign = TextAlign.End)
                }
                style.Divider(Modifier)
            }
            // 整张表共用选区，滚出视口的行仍可参与跨行复制。
            val scroll = rememberScrollState()
            val scrollModifier = if (LocalUiMode.current == UiMode.Coui) {
                Modifier.couiVerticalScroll(scroll)
            } else {
                Modifier.verticalScroll(scroll)
            }
            SelectionContainer(scrollModifier) {
                Column(Modifier.fillMaxWidth()) {
                    versions.forEachIndexed { index, app ->
                        if (index > 0) style.Divider(Modifier)
                        VersionInfoRow(app, stacked, versionLabel)
                    }
                }
            }
        }
    }
}

@Composable
private fun VersionInfoRow(app: AppVerInfo, stacked: Boolean, versionLabel: String) {
    val version = app.versionName.ifBlank { "—" }
    val build = buildString {
        append(app.versionCode)
        if (app.versionCommit.isNotBlank()) append(" · ${app.versionCommit}")
    }
    val row = Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}.padding(vertical = 12.dp)
    val lineSpacing = Arrangement.spacedBy(2.dp)
    if (stacked) {
        Column(row, verticalArrangement = lineSpacing) {
            PrefRowTitle(app.name)
            PrefNote(app.packName)
            PrefNote("$versionLabel $version · $build")
        }
        return
    }
    Row(row, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        Column(Modifier.weight(1.2f), verticalArrangement = lineSpacing) {
            PrefRowTitle(app.name)
            PrefNote(app.packName)
        }
        Column(Modifier.weight(1f), verticalArrangement = lineSpacing) {
            // 常规行尾值限制为单行，版本名需要完整换行以便复制。
            if (LocalUiMode.current == UiMode.Coui) {
                CouiText(
                    modifier = Modifier.fillMaxWidth(),
                    text = version,
                    kind = CouiTextKind.ItemValue,
                    color = CouiTheme.colorScheme.onSurface,
                    textAlign = TextAlign.End,
                )
            } else {
                Text(
                    text = version,
                    modifier = Modifier.fillMaxWidth(),
                    style = MaterialTheme.typography.bodyMedium,
                    textAlign = TextAlign.End,
                )
            }
            PrefNote(build, Modifier.fillMaxWidth(), textAlign = TextAlign.End)
        }
    }
}