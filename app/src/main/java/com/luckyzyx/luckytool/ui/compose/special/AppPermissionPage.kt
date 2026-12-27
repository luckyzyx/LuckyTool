package com.luckyzyx.luckytool.ui.compose.special

import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.composables.icons.lucide.R as LucideR
import com.itos.coui.button.Button as CouiButton
import com.itos.coui.button.CouiButtonDefaults
import com.itos.coui.button.CouiButtonStyle
import com.itos.coui.floatingactionbutton.CouiFabColor
import com.itos.coui.floatingactionbutton.CouiFabDefaults
import com.itos.coui.icon.Icon as CouiIcon
import com.itos.coui.layout.CouiPageDefaults
import com.itos.coui.text.CouiTextKind
import com.itos.coui.text.Text as CouiText
import com.itos.coui.text.rememberCouiTextStyle
import com.itos.coui.theme.CouiTheme
import com.luckyzyx.luckytool.R
import com.luckyzyx.luckytool.ui.compose.PageSpec
import com.luckyzyx.luckytool.ui.compose.components.CouiRowEdge
import com.luckyzyx.luckytool.ui.compose.components.LocalCouiRowEdge
import com.luckyzyx.luckytool.ui.compose.components.PrefGroup
import com.luckyzyx.luckytool.ui.compose.components.PrefRow
import com.luckyzyx.luckytool.ui.service.XposedServiceBridge
import com.luckyzyx.luckytool.ui.theme.LocalColorMode
import com.luckyzyx.luckytool.ui.theme.LocalUiMode
import com.luckyzyx.luckytool.ui.theme.UiMode
import com.luckyzyx.luckytool.ui.theme.resolveDarkTheme
import com.luckyzyx.luckytool.utils.AppPermission
import com.luckyzyx.luckytool.utils.DeviceUtils
import com.luckyzyx.luckytool.utils.PermissionUtils
import com.luckyzyx.luckytool.utils.PrefState
import com.luckyzyx.luckytool.utils.SettingsPrefs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * 应用权限页（pageKey = `app_permission`）。
 *
 * 同一份内容 [AppPermissionContent] 有两个消费方，各自的宿主 Activity 不同：
 * - 设置页入口（本 [spec]）：二级页由 PageActivity 承载，正常态、可返回；
 * - 冷启动阻塞门（MainShell 内提前渲染，宿主为 MainActivity）：阻塞态，无底栏/抽屉、返回键无效、无跳过出口。
 *
 * 因此内容侧只要求「任意 Activity」，不能把人限定成 MainActivity。
 */
object AppPermissionPage {

    /** 设置页入口的页面规格：注册 pageKey 与设置页内容，作用域为空、不提供重启；阻塞态不走这里。 */
    val spec = PageSpec(
        pageKey = "app_permission",
        prefsName = SettingsPrefs,
        packName = "",
        scopes = arrayOf(),
        restartEnabled = false,
    ) {
        custom(key = "app_permission_content") {
            // 水平内缩由内容里的 PrefGroup 按外观线给，宿主不再套 PrefRowInset
            AppPermissionContent(
                activity = LocalContext.current.findActivity(),
                blocking = false,
            )
        }
    }
}

internal enum class PermissionRowState(@StringRes val label: Int, @DrawableRes val icon: Int) {
    Granted(R.string.app_permission_granted, LucideR.drawable.lucide_ic_check),
    Request(R.string.app_permission_action_grant, LucideR.drawable.lucide_ic_key_round),
    OpenSettings(R.string.app_permission_open_settings, LucideR.drawable.lucide_ic_settings),
}

/** Root / LSPosed 只读信息（查询要起 shell，放 IO 线程） */
private data class RootInfo(
    /** 是否已取得 Root 权限 */
    val rooted: Boolean,
    /** Root 实现来源描述（未就绪时由界面显示占位符） */
    val rootVersion: String,
    /** Xposed 框架版本描述（未就绪时由界面显示占位符） */
    val frameworkVersion: String,
)

/**
 * 应用权限页内容（阻塞态与设置页入口共用）。
 *
 * [blocking] = true 时是冷启动阻塞态：4 项齐全后回调 [onAllGranted] 放行，并显示「退出应用」。
 * 本页只做纯查询展示，申请与跳转都只能由用户手势发起（行右侧按钮或整行点击）。
 *
 * 行级水平内缩由分组容器 [PrefGroup] 按外观线给，宿主（设置页列表 / 阻塞态整屏）都不再补，
 * 因此本页在两种宿主下排版一致。
 *
 * [activity] 是宿主 Activity（阻塞态为 MainActivity，设置页入口为 PageActivity），
 * 取不到时只展示权限名称、不给任何授权入口 —— 因此解析要认「任意 Activity」而不是某一种宿主。
 */
@SuppressLint("ReplaceWithLifecycleExtension")
@Composable
fun AppPermissionContent(
    activity: Activity?,
    blocking: Boolean,
    modifier: Modifier = Modifier,
    onAllGranted: () -> Unit = {},
    onExit: () -> Unit = {},
) {
    val context = LocalContext.current
    // 本页的偏好文件（SettingsPrefs）：分组体只用展示行，也要一个 state 承接行 API
    val prefsState = remember { PrefState.of(context.applicationContext, SettingsPrefs) }

    // 授予状态快照：revision 自增即重算（从系统设置页返回、逐项申请回调后）
    var revision by remember { mutableIntStateOf(0) }
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            // 去系统设置页授权后返回：只重新查询状态，不申请、不跳转
            if (event == Lifecycle.Event.ON_RESUME) revision++
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val states = remember(activity, revision) {
        if (activity == null) {
            emptyMap()
        } else {
            AppPermission.entries.associateWith { kind ->
                when {
                    PermissionUtils.isGranted(activity, kind) -> PermissionRowState.Granted
                    PermissionUtils.isDoNotAskAgain(activity, kind) -> PermissionRowState.OpenSettings
                    else -> PermissionRowState.Request
                }
            }
        }
    }
    val allGranted = states.isNotEmpty() && states.values.all { it == PermissionRowState.Granted }
    // 4 项齐全即放行（不重启 Activity）：阻塞标志由 MainActivity 的纯查询驱动
    LaunchedEffect(blocking, allGranted) {
        if (blocking && allGranted) onAllGranted()
    }

    // Root / LSPosed 纯只读展示：查询要起 shell，放 IO 线程，进入页面查一次
    val rootInfo by produceState<RootInfo?>(initialValue = null, context) {
        value = withContext(Dispatchers.IO) {
            RootInfo(
                rooted = DeviceUtils.getRootStatus(),
                rootVersion = DeviceUtils.getRootVersion(context),
                frameworkVersion = DeviceUtils.getFrameWorkVersion(context),
            )
        }
    }
    val moduleActive by XposedServiceBridge.isModuleActive.collectAsStateWithLifecycle()

    // 行级水平内缩由分组容器（PrefGroup）按外观线给，宿主（设置页列表 / 阻塞态整屏）都不再补；
    // 页面底部留白也由页面自己收尾，宿主容器不提供列表底部内边距
    Column(modifier = modifier.padding(bottom = 24.dp)) {
        // ===== Root / LSPosed：纯只读，整块放最上面（不参与门禁判定，无任何跳转）=====
        // Root / Xposed 状态合并成单行 "title: value"，不再用 title + summary 两行展示
        val rootStatus = stringResource(
            if (rootInfo?.rooted == true) R.string.app_permission_root_yes else R.string.app_permission_root_no
        )
        val moduleStatus = stringResource(
            if (moduleActive) R.string.app_permission_module_active else R.string.app_permission_module_inactive
        )
        PrefGroup(state = prefsState, title = stringResource(R.string.app_permission_root_section)) {
            // 行都带显式 key：缺省 key 是条目序号，条件行一插一删会让后面各行换 key、连带换掉行状态
            // 顺序固定：Root 状态 → Root 来源 → Xposed 状态 → 框架版本
            custom(key = "root_status") {
                PrefRow(title = "${stringResource(R.string.app_permission_root_status)}: $rootStatus")
            }
            // 版本行始终在位：查询未就绪时只占位，避免整行忽隐忽现（起 shell 的查询可能要等一会儿）
            custom(key = "root_version") {
                PrefRow(title = rootInfo?.rootVersion ?: "${stringResource(R.string.root_source)} —")
            }
            custom(key = "xposed_status") {
                PrefRow(title = "${stringResource(R.string.app_permission_module_status)}: $moduleStatus")
            }
            custom(key = "framework_version") {
                PrefRow(title = rootInfo?.frameworkVersion ?: "${stringResource(R.string.framework_version)} —")
            }
        }

        PermissionGroup(
            state = prefsState,
            blocking = blocking,
            permissions = states,
            onRequest = { kind -> activity?.let { PermissionUtils(it).request(kind) { revision++ } } },
            onOpenSettings = { kind -> activity?.let { PermissionUtils(it).openSystemPermissionSettings(kind) } },
        )

        if (blocking) {
            // 无跳过出口：阻塞态只提供逐项授权与退出应用
            PrefGroup(state = prefsState) {
                custom(key = "exit") {
                    PrefRow(
                        title = stringResource(R.string.app_permission_exit),
                        onClick = onExit,
                    )
                }
            }
        }
    }
}

/** 启动时保留放行条件的说明。设置页只显示组标题，权限状态由行尾按钮表达。 */
@Composable
internal fun PermissionGroup(
    state: PrefState,
    blocking: Boolean,
    permissions: Map<AppPermission, PermissionRowState>,
    onRequest: (AppPermission) -> Unit,
    onOpenSettings: (AppPermission) -> Unit,
) {
    // 沿用双行项的高度，字体缩放时按当前主题的字形度量计算，不渲染空白说明。
    val minHeight = if (LocalUiMode.current == UiMode.Coui) {
        val measurer = rememberTextMeasurer()
        val title = measurer.measure(
            stringResource(R.string.app_permission), rememberCouiTextStyle(CouiTextKind.ItemTitle), maxLines = 1,
        )
        val summary = measurer.measure(
            stringResource(R.string.app_permission_granted), rememberCouiTextStyle(CouiTextKind.ItemSummary), maxLines = 1,
        )
        val textHeight = with(LocalDensity.current) { (title.size.height + summary.size.height).toDp() }
        textHeight + CouiPageDefaults.summarySpacing + CouiPageDefaults.contentPadding * 2
    } else 72.dp
    PrefGroup(
        state = state,
        title = stringResource(if (blocking) R.string.app_permission_blocked_title else R.string.app_permission),
        summary = if (blocking) stringResource(R.string.app_permission_blocked_summary) else null,
    ) {
        AppPermission.entries.forEach { kind ->
            val status = permissions[kind]
            val action: (() -> Unit)? = when (status) {
                PermissionRowState.Request -> ({ onRequest(kind) })
                PermissionRowState.OpenSettings -> ({ onOpenSettings(kind) })
                PermissionRowState.Granted, null -> null
            }
            custom(key = kind.name) {
                val edge = LocalCouiRowEdge.current ?: CouiRowEdge.None
                PrefRow(
                    title = stringResource(kind.labelRes),
                    modifier = Modifier.heightIn(min = minHeight + edge.top + edge.bottom),
                    onClick = action,
                    trailing = if (status == null) null else {
                        { PermissionButton(status, action) }
                    },
                )
            }
        }
    }
}

@Composable
private fun PermissionButton(status: PermissionRowState, action: (() -> Unit)?) {
    val granted = status == PermissionRowState.Granted
    val coui = LocalUiMode.current == UiMode.Coui
    val color = CouiFabDefaults.containerColor(
        if (granted) CouiFabColor.Phone else CouiFabColor.Recorder,
        dark = if (coui) CouiTheme.isDark else LocalColorMode.current.resolveDarkTheme(),
    )
    val label = stringResource(status.label)
    val icon = painterResource(status.icon)
    val denied = stringResource(R.string.app_permission_denied)
    val modifier = Modifier.padding(start = 8.dp).widthIn(min = 96.dp, max = 144.dp)
        .semantics { if (!granted) stateDescription = denied }
    if (coui) {
        // 直接使用填色按钮，避免透明按钮的玻璃底在权限卡片上形成第二层轮廓。
        val colors = CouiButtonDefaults.primaryColors(color)
        CouiButton(
            modifier = modifier,
            onClick = { action?.invoke() },
            enabled = action != null,
            style = CouiButtonStyle.Primary,
            colors = colors.copy(disabledSurface = color, disabledContent = colors.content),
        ) {
            CouiIcon(Modifier.size(16.dp), painter = icon, contentDescription = null)
            Spacer(Modifier.width(4.dp))
            CouiText(text = label, kind = CouiTextKind.Button)
        }
    } else {
        Button(
            modifier = modifier,
            onClick = { action?.invoke() },
            enabled = action != null,
            colors = ButtonDefaults.buttonColors(
                containerColor = color, contentColor = CouiFabDefaults.contentColor,
                disabledContainerColor = color, disabledContentColor = CouiFabDefaults.contentColor,
            ),
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
        ) {
            Icon(icon, null, Modifier.size(16.dp))
            Spacer(Modifier.width(4.dp))
            Text(label)
        }
    }
}

/** LocalContext 可能是包装 Context：逐层解包取宿主 Activity，取不到就是 null */
private fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
