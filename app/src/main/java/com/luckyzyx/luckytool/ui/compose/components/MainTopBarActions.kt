package com.luckyzyx.luckytool.ui.compose.components

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PowerSettingsNew
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import com.composables.icons.lucide.R as LucideR
import com.luckyzyx.luckytool.R
import com.luckyzyx.luckytool.ui.theme.LocalUiMode
import com.luckyzyx.luckytool.ui.theme.UiMode
import com.luckyzyx.luckytool.utils.RestartMenuUtils

/**
 * 顶栏重启键：电源图标 + 重启菜单。
 *
 * 两处菜单共用同一个图标与同一套弹出观感，只是条目范围不同：全局菜单给整机动作，
 * 页面菜单给本页作用域的动作。
 * @param scopes 页面声明的全部作用域；null 表示全局菜单
 * @param onSelect 菜单项动作 key，交给 [RestartMenuUtils.RestartMenuDialogs] 或 [RestartMenuUtils.RestartScopeDialogs]
 */
@Composable
internal fun RestartMenuTopBarAction(scopes: Array<String>?, onSelect: (String) -> Unit) {
    val painter = if (LocalUiMode.current == UiMode.Coui) {
        painterResource(LucideR.drawable.lucide_ic_power)
    } else {
        rememberVectorPainter(Icons.Filled.PowerSettingsNew)
    }
    if (scopes == null) {
        RestartMenuUtils.RestartMenuButton(painter = painter, onSelect = onSelect)
    } else {
        RestartMenuUtils.RestartScopeMenuButton(scopes = scopes, painter = painter, onSelect = onSelect)
    }
}

/** 一级功能页顶栏：重启与版本信息各自成键，搜索已独立成一整个标签页，不再放在顶栏。 */
@Composable
internal fun FunctionTopBarActions(
    onRestart: (String) -> Unit,
    onVersionInfo: () -> Unit,
) {
    RestartMenuTopBarAction(scopes = null, onSelect = onRestart)
    if (LocalUiMode.current == UiMode.Coui) {
        TopBarActionButton(
            onClick = onVersionInfo,
            contentDescription = stringResource(R.string.menu_versioninfo),
            painter = painterResource(LucideR.drawable.lucide_ic_info),
        )
    } else {
        TopBarActionButton(
            onClick = onVersionInfo,
            contentDescription = stringResource(R.string.menu_versioninfo),
            materialIcon = Icons.Outlined.Info,
        )
    }
}

/** 首页顶栏动作：全局重启菜单与关于入口，图标按当前外观线选用 Lucide 资源或 Material 图标。 */
@Composable
internal fun HomeTopBarActions(onRestart: (String) -> Unit, onAbout: () -> Unit) {
    RestartMenuTopBarAction(scopes = null, onSelect = onRestart)
    if (LocalUiMode.current == UiMode.Coui) {
        TopBarActionButton(
            onClick = onAbout,
            contentDescription = stringResource(R.string.about_title),
            painter = painterResource(LucideR.drawable.lucide_ic_info),
        )
    } else {
        TopBarActionButton(
            onClick = onAbout,
            contentDescription = stringResource(R.string.about_title),
            materialIcon = Icons.Outlined.Info,
        )
    }
}

/** 「其他」页顶栏动作：应用优化入口，只画一个图标按钮。 */
@Composable
internal fun OtherTopBarActions(onOptimize: () -> Unit) {
    if (LocalUiMode.current == UiMode.Coui) {
        TopBarActionButton(
            onClick = onOptimize,
            contentDescription = stringResource(R.string.action_optimize_apps),
            painter = painterResource(LucideR.drawable.lucide_ic_sliders_horizontal),
        )
    } else {
        TopBarActionButton(
            onClick = onOptimize,
            contentDescription = stringResource(R.string.action_optimize_apps),
            materialIcon = Icons.Outlined.Tune,
        )
    }
}