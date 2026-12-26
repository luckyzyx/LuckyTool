package com.luckyzyx.luckytool.ui.compose.pages

import android.app.Activity
import android.app.KeyguardManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import android.util.ArraySet
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContract
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AdminPanelSettings
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.DisplaySettings
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.Feedback
import androidx.compose.material.icons.rounded.Fingerprint
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material.icons.rounded.Route
import androidx.compose.material.icons.rounded.SaveAlt
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material.icons.rounded.SystemUpdateAlt
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material.icons.rounded.Update
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material.icons.rounded.Widgets
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.itos.coui.dialog.CouiDialogAction
import com.itos.coui.dialog.CouiDialogActionStyle
import com.itos.coui.dialog.CouiDialogDefaults
import com.itos.coui.layout.CouiPageDefaults
import com.itos.coui.theme.CouiTheme
import com.luckyzyx.luckytool.R
import com.luckyzyx.luckytool.ui.activity.MainActivity
import com.luckyzyx.luckytool.ui.compose.components.ActionListDialog
import com.luckyzyx.luckytool.ui.compose.components.ChoiceItem
import com.luckyzyx.luckytool.ui.compose.components.ConfirmDialog
import com.luckyzyx.luckytool.ui.compose.components.DataResultDialog
import com.luckyzyx.luckytool.ui.compose.components.LocalCouiPrefDividerStart
import com.luckyzyx.luckytool.ui.compose.components.LocalPageTopInset
import com.luckyzyx.luckytool.ui.compose.components.PageScaffold
import com.luckyzyx.luckytool.ui.compose.components.PageScreen
import com.luckyzyx.luckytool.ui.compose.components.PrefIcon
import com.luckyzyx.luckytool.ui.compose.components.PrefRowChevron
import com.luckyzyx.luckytool.ui.compose.components.UpdateDialogHost
import com.luckyzyx.luckytool.ui.compose.components.UpdateStage
import com.luckyzyx.luckytool.ui.compose.components.coui.CouiAlertDialog
import com.luckyzyx.luckytool.ui.compose.components.currentDialogStyle
import com.luckyzyx.luckytool.ui.theme.ThemeController
import com.luckyzyx.luckytool.ui.theme.ThemePrefs
import com.luckyzyx.luckytool.ui.theme.UiMode
import com.luckyzyx.luckytool.utils.AppUtils
import com.luckyzyx.luckytool.utils.BiometricUtils
import com.luckyzyx.luckytool.utils.DonateUtils
import com.luckyzyx.luckytool.utils.FileUtils
import com.luckyzyx.luckytool.utils.IntentPrefs
import com.luckyzyx.luckytool.utils.LogUtils
import com.luckyzyx.luckytool.utils.ModulePrefs
import com.luckyzyx.luckytool.utils.NetProxy
import com.luckyzyx.luckytool.utils.OtherPrefs
import com.luckyzyx.luckytool.utils.PrefState
import com.luckyzyx.luckytool.utils.PrefsTarget
import com.luckyzyx.luckytool.utils.SettingsPrefs
import com.luckyzyx.luckytool.utils.UpdateSources
import com.luckyzyx.luckytool.utils.UpdateUtils
import com.luckyzyx.luckytool.utils.backupAllPrefs
import com.luckyzyx.luckytool.utils.base64Decode
import com.luckyzyx.luckytool.utils.base64Encode
import com.luckyzyx.luckytool.utils.clearAllPrefs
import com.luckyzyx.luckytool.utils.formatDate
import com.luckyzyx.luckytool.utils.formatDateTimeMillis
import com.luckyzyx.luckytool.utils.getOSVersionCode
import com.luckyzyx.luckytool.utils.getOSVersionName
import com.luckyzyx.luckytool.utils.getVersionCode
import com.luckyzyx.luckytool.utils.isZh
import com.luckyzyx.luckytool.utils.openUrl
import com.luckyzyx.luckytool.utils.prefsData
import com.luckyzyx.luckytool.utils.prefsForTarget
import com.luckyzyx.luckytool.utils.prefsTarget
import com.luckyzyx.luckytool.utils.recordedTarget
import com.luckyzyx.luckytool.utils.showToast
import org.json.JSONArray
import org.json.JSONObject
import kotlin.system.exitProcess

/**
 * 设置页：主题入口、更新、其他、备份/恢复/清除与关于五组设置。
 * 持有更新检测、代理配置、下载源测速与各确认弹窗的页内状态；备份恢复的 JSON 编解码逻辑在文件内的私有函数中，
 * 涉及生物识别验证的开关通过 beforeApply 门控写入。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingPage(activity: MainActivity, onOpenTheme: () -> Unit = {}) {
    val context = LocalContext.current
    val settings = remember { PrefState.of(context, SettingsPrefs) }
    // 以 Configuration 作 key：语言切换后 isZh 需要重新求值
    val zh = remember(LocalConfiguration.current) { isZh(context) }
    var pendingRestoreJson by remember { mutableStateOf<JSONObject?>(null) }
    var dataResult by remember { mutableStateOf<DataResult?>(null) }

    // 备份仍走系统文件选择器（落点由用户确认），只是把选择器的起始目录预设成 Download/LuckyTool；
    // 备份前先展示四个 prefs 各自的落点，回调链里没有 Composer，这段收进 lambda
    val backupLauncher = rememberLauncherForActivityResult(
        SaveBackupDocument
    ) { uri ->
        if (uri != null) writeBackupData(activity, uri) { dataResult = it }
    }
    val startBackup: () -> Unit = {
        backupLauncher.launch("LuckyTool_" + formatDate("yyyyMMdd_HHmmss") + "_backup.json")
    }
    val restoreLauncher = rememberLauncherForActivityResult(
        OpenBackupDocument
    ) { uri ->
        if (uri != null) {
            val entryData = FileUtils.readFromUri(activity, uri)
            val json = JSONObject(base64Decode(entryData))
            // 总是先弹对话框展示落点与当前状态，跨版本提示改在对话框里按数据版本比较决定
            pendingRestoreJson = json
        }
    }

    val deviceSecure = remember(context) {
        context.getSystemService(KeyguardManager::class.java).isDeviceSecure
    }

    var showDonateList by remember { mutableStateOf(false) }
    var showQrType by remember { mutableStateOf(-1) }
    var showBackupDialog by remember { mutableStateOf(false) }
    var showClearDialog by remember { mutableStateOf(false) }
    var showFeedbackDialog by remember { mutableStateOf(false) }
    // 更新分区：检测与下载源刷新各有一份忙碌态，互不阻塞
    var checkingUpdate by remember { mutableStateOf(false) }
    var updateStage by remember { mutableStateOf<UpdateStage?>(null) }
    var showSourcesDialog by remember { mutableStateOf(false) }
    var sourcesBusy by remember { mutableStateOf(false) }
    // 下载源刷新成功后自增，让「下载源」行的摘要重新取一次清单
    var sourcesVersion by remember { mutableStateOf(0) }
    // 下载源测速：结果按源名记毫秒，键进了表就是测完了，值为 null 表示这条连不上
    var speedResult by remember { mutableStateOf<Map<String, Long?>>(emptyMap()) }
    // 代理分项编辑：null 表示没在编辑；代理模式走 prefs 流，切换后立刻决定要不要显示分项
    var proxyField by remember { mutableStateOf<String?>(null) }
    var proxyDraft by remember { mutableStateOf("") }
    val proxyMode by settings.stringFlow(NetProxy.KEY_MODE, NetProxy.DEFAULT_MODE)
        .collectAsStateWithLifecycle()
    var lastCheckAt by remember { mutableStateOf(settings.getLong(KEY_LAST_UPDATE_CHECK, 0L)) }
    // 检测结果的 toast 在非 Composable 的函数里用，先在这里取一次
    val checkUpdateLatestText = stringResource(R.string.check_update_latest)
    val checkUpdateFailedText = stringResource(R.string.check_update_failed)

    // 手动检测：忽略缓存与「自动检测」开关——开关只管进主页时要不要查，点这一下是明确意图。
    // 有更新就直接弹更新日志，没有更新只提示一句，免得弹空窗。
    fun checkUpdateNow() {
        if (checkingUpdate) return
        checkingUpdate = true
        UpdateUtils(context).checkUpdate(
            force = true,
            onFailed = {
                checkingUpdate = false
                context.showToast(checkUpdateFailedText)
            },
        ) { info ->
            checkingUpdate = false
            val now = System.currentTimeMillis()
            settings.set(KEY_LAST_UPDATE_CHECK, now)
            lastCheckAt = now
            if (info.fileName.isEmpty() || info.downloadUrl.isEmpty() || getVersionCode >= info.code) {
                context.showToast(checkUpdateLatestText)
            } else {
                updateStage = UpdateStage.Changelog(info)
            }
        }
    }

    PageScaffold(
        title = stringResource(R.string.nav_setting),
    ) { padding ->
        // 顶栏高度经 LocalPageTopInset 放进列表 contentPadding：视口铺满整屏，
        // 滚动中的行才能进入顶栏下方；水平/底部内边距仍留在视口外。
        val layoutDirection = LocalLayoutDirection.current
        val scopeModifier = Modifier
            .fillMaxSize()
            .consumeWindowInsets(padding)
            .padding(
                start = padding.calculateStartPadding(layoutDirection),
                end = padding.calculateEndPadding(layoutDirection),
                bottom = padding.calculateBottomPadding(),
            )
        val topInset = padding.calculateTopPadding()
        val scopeContent: @Composable () -> Unit = {
            // 行参数在非 Composable 的构建 lambda 内求值（那里没有 Composer），字符串先在这里取一次
            val settingsUiModeTitle = stringResource(R.string.settings_ui_mode)
            val settingsUiModeSummary = stringResource(R.string.settings_ui_mode_summary)
            val settingsUiModeCouiUnavailable = stringResource(R.string.settings_ui_mode_coui_unavailable)
            val themeSettingsTitle = stringResource(R.string.settings_theme)
            val themePaletteSummary = stringResource(R.string.theme_palette_summary)
            val autoCheckUpdateTitle = stringResource(R.string.auto_check_update)
            val autoCheckUpdateSummary = stringResource(R.string.auto_check_update_summary)
            val updateSettingsTitle = stringResource(R.string.update_settings_title)
            val checkUpdateNowTitle = stringResource(R.string.check_update_now)
            val checkUpdateNeverText = stringResource(R.string.check_update_never)
            val proxyModeTitle = stringResource(R.string.proxy_mode_title)
            val proxyModeSummary = stringResource(R.string.proxy_mode_summary)
            val proxyModeSystem = stringResource(R.string.proxy_mode_system)
            val proxyModeOff = stringResource(R.string.proxy_mode_off)
            val proxyModeManual = stringResource(R.string.proxy_mode_manual)
            val proxyTypeTitle = stringResource(R.string.proxy_type_title)
            val proxyHostTitle = stringResource(R.string.proxy_host_title)
            val proxyPortTitle = stringResource(R.string.proxy_port_title)
            val proxyUserTitle = stringResource(R.string.proxy_user_title)
            val proxyPasswordTitle = stringResource(R.string.proxy_password_title)
            val downloadSourcesTitle = stringResource(R.string.download_sources_title)
            val downloadSourcesBuiltin = stringResource(R.string.download_sources_builtin)
            val downloadSourcesRemote = stringResource(R.string.download_sources_remote)
            val notSetText = stringResource(R.string.not_set)
            val lastCheckSummary = stringResource(
                R.string.check_update_last,
                if (lastCheckAt <= 0L) {
                    checkUpdateNeverText
                } else {
                    formatDateTimeMillis("yyyy-MM-dd HH:mm", lastCheckAt) ?: checkUpdateNeverText
                },
            )
            // 刷新下载源后 sourcesVersion 变了就重新取一次清单
            val activeSources = remember(sourcesVersion) { UpdateSources.active(context) }
            val downloadSourcesSummary = stringResource(
                R.string.download_sources_summary,
                if (UpdateSources.isRemote(context)) downloadSourcesRemote else downloadSourcesBuiltin,
                activeSources.size,
            )
            val biometricUnlockTitle = stringResource(R.string.enable_biometric_unlock_verification)
            val tileAutoStartTitle = stringResource(R.string.tile_auto_start)
            val tileAutoStartSummary = stringResource(R.string.tile_auto_start_summary)
            val hideModuleIconTitle = stringResource(R.string.hide_desktop_module_icon)
            val hideModuleIconSummary = stringResource(R.string.hide_desktop_module_icon_summary)
            val backupDataTitle = stringResource(R.string.backup_data)
            val restoreDataTitle = stringResource(R.string.restore_data)
            val clearAllDataTitle = stringResource(R.string.clear_all_data)
            val clearAllDataSummary = stringResource(R.string.clear_all_data_summary)
            val donateTitle = stringResource(R.string.donate)
            val donateSummary = stringResource(R.string.donate_summary)
            val feedbackDownloadTitle = stringResource(R.string.feedback_download)
            val feedbackDownloadSummary = stringResource(R.string.feedback_download_summary)
            val participateTranslationTitle = stringResource(R.string.participate_translation)
            val participateTranslationSummary =
                stringResource(R.string.participate_translation_summary)
            val appPermissionTitle = stringResource(R.string.app_permission)
            val appPermissionSummary = stringResource(R.string.app_permission_summary)
            CompositionLocalProvider(
                LocalPageTopInset provides topInset,
                // 设置行都使用 Item 默认图标槽，分隔线从标题处开始。
                LocalCouiPrefDividerStart provides
                    (CouiPageDefaults.rowPadding + CouiPageDefaults.iconSize + CouiPageDefaults.iconSpacing),
            ) {
                PageScreen(
                    state = settings,
                    modifier = scopeModifier,
                ) {
                // ---------------- 主题 ----------------
                // 主题模式 / 主题色 / 调色风格 / 色彩规格 / 动态取色统一在独立主题页配置，由 onOpenTheme 打开
                group {
                    // 界面风格切换（Material / COUI）：放在设置页而不是主题页，界面风格在上，主题入口在下。
                    // COUI 的顶栏 / 底栏 / 悬浮按钮依赖 API 34 的材质采样，低版本不给切换，
                    // 但仍保留一行禁用的说明，避免用户以为这条外观线不存在。
                    val couiAvailable = UiMode.Coui.isAvailable
                    val selectableUiModes = if (couiAvailable) {
                        UiMode.entries
                    } else {
                        UiMode.entries.filter { it != UiMode.Coui }
                    }
                    list(
                        key = ThemeController.KEY_UI_MODE,
                        title = settingsUiModeTitle,
                        entries = selectableUiModes.map { it.name }.toTypedArray(),
                        entryValues = selectableUiModes.map { it.value }.toTypedArray(),
                        default = UiMode.DEFAULT_VALUE,
                        summary = settingsUiModeSummary,
                        leading = { PrefIcon(Icons.Rounded.DisplaySettings, couiIcon = R.drawable.item_monitor_cog_filled) },
                        onChange = { ThemePrefs.notifyChanged() },
                    )
                    if (!couiAvailable) {
                        click(
                            title = "COUI",
                            summary = settingsUiModeCouiUnavailable,
                            enabled = false,
                            leading = { PrefIcon(Icons.Rounded.DisplaySettings, couiIcon = R.drawable.item_monitor_cog_filled) },
                        )
                    }
                    // 导航入口用箭头，不暴露内部色板名称。
                    click(
                        title = themeSettingsTitle,
                        summary = themePaletteSummary,
                        leading = { PrefIcon(Icons.Rounded.Palette, couiIcon = R.drawable.item_palette_filled) },
                        value = "",
                        trailing = { PrefRowChevron() },
                        onClick = onOpenTheme,
                    )

                }
                // ---------------- 更新 ----------------
                // 自动检测 / 立即检测 / 网络代理 / 下载源集中成一组：它们只服务「检测与下载更新」这一条链，
                // 散进「其他」里会让用户找下载源时先翻遍整页设置
                group(title = updateSettingsTitle) {
                    switch(
                        key = "auto_check_update",
                        title = autoCheckUpdateTitle,
                        summary = autoCheckUpdateSummary,
                        default = true,
                        leading = { PrefIcon(Icons.Rounded.SystemUpdate, couiIcon = R.drawable.item_cloud_sync_filled) },
                    )
                    click(
                        title = checkUpdateNowTitle,
                        summary = lastCheckSummary,
                        enabled = !checkingUpdate,
                        leading = { PrefIcon(Icons.Rounded.Update, couiIcon = R.drawable.item_cloud_check_filled) },
                        value = "",
                        trailing = {
                            if (checkingUpdate) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(18.dp),
                                    strokeWidth = 2.dp,
                                )
                            } else {
                                PrefRowChevron()
                            }
                        },
                        onClick = { checkUpdateNow() },
                    )
                    // 代理只用于本模块发出的请求（检测更新与下载安装包），不改系统代理
                    list(
                        key = NetProxy.KEY_MODE,
                        title = proxyModeTitle,
                        entries = arrayOf(proxyModeSystem, proxyModeOff, proxyModeManual),
                        entryValues = arrayOf(
                            NetProxy.MODE_SYSTEM,
                            NetProxy.MODE_OFF,
                            NetProxy.MODE_MANUAL,
                        ),
                        default = NetProxy.DEFAULT_MODE,
                        summary = proxyModeSummary,
                        leading = { PrefIcon(Icons.Rounded.Route, couiIcon = R.drawable.item_route_filled) },
                        // 改完就地重建 OkHttpClient，之后发起的检测与下载直接用新代理
                        onChange = { NetProxy.apply(context) },
                    )
                    if (proxyMode == NetProxy.MODE_MANUAL) {
                        list(
                            key = NetProxy.KEY_TYPE,
                            title = proxyTypeTitle,
                            entries = arrayOf("HTTP", "SOCKS"),
                            entryValues = arrayOf(NetProxy.TYPE_HTTP, NetProxy.TYPE_SOCKS),
                            default = NetProxy.DEFAULT_TYPE,
                            leading = { PrefIcon(Icons.Rounded.Settings, couiIcon = R.drawable.item_network_filled) },
                            onChange = { NetProxy.apply(context) },
                        )
                        // 主机 / 端口 / 账号密码统一走输入弹窗：值写回 prefs 后立刻重建 OkHttpClient
                        listOf(
                            Triple(proxyHostTitle, NetProxy.KEY_HOST, R.drawable.item_server_filled),
                            Triple(proxyPortTitle, NetProxy.KEY_PORT, R.drawable.item_ethernet_port_filled),
                            Triple(proxyUserTitle, NetProxy.KEY_USER, R.drawable.item_user_round_filled),
                            Triple(proxyPasswordTitle, NetProxy.KEY_PASSWORD, R.drawable.item_key_round_filled),
                        ).forEach { (title, key, iconRes) ->
                            val stored = settings.getString(key).orEmpty()
                            click(
                                title = title,
                                summary = when {
                                    stored.isEmpty() -> notSetText
                                    // 密码不明文回显：改密码就是重新输入一遍
                                    key == NetProxy.KEY_PASSWORD -> "••••••"
                                    else -> stored
                                },
                                leading = { PrefIcon(Icons.Rounded.Settings, couiIcon = iconRes) },
                                value = "",
                                trailing = { PrefRowChevron() },
                                onClick = {
                                    proxyDraft = stored
                                    proxyField = key
                                },
                            )
                        }
                    }
                    click(
                        title = downloadSourcesTitle,
                        summary = downloadSourcesSummary,
                        leading = { PrefIcon(Icons.Rounded.SystemUpdateAlt, couiIcon = R.drawable.item_hard_drive_download_filled) },
                        value = "",
                        trailing = { PrefRowChevron() },
                        onClick = { showSourcesDialog = true },
                    )
                }
                // ---------------- 其他 ----------------
                group {
                    if (deviceSecure) {
                        switch(
                            key = "enable_biometric_unlock_verification",
                            title = biometricUnlockTitle,
                            leading = { PrefIcon(Icons.Rounded.Fingerprint, couiIcon = R.drawable.item_shield_keyhole_filled) },
                            beforeApply = { enable, apply ->
                                if (enable) {
                                    // 验证通过才真正写入（取消或失败则不写）
                                    BiometricUtils.showBiometricPrompt(
                                        activity,
                                        onSucceed = { apply(true) })
                                } else {
                                    apply(false)
                                }
                            },
                        )
                    }
                    switch(
                        key = "tile_auto_start",
                        title = tileAutoStartTitle,
                        summary = tileAutoStartSummary,
                        default = true,
                        leading = { PrefIcon(Icons.Rounded.Widgets, couiIcon = R.drawable.item_shapes_filled) },
                    )
                    switch(
                        key = "hide_desktop_module_icon",
                        title = hideModuleIconTitle,
                        summary = hideModuleIconSummary,
                        leading = { PrefIcon(Icons.Rounded.VisibilityOff, couiIcon = R.drawable.item_eye_off_filled) },
                        onChange = { value ->
                            AppUtils(context).setComponentDisabled(
                                ComponentName(
                                    context.packageName,
                                    "${context.packageName}.Hide",
                                ),
                                value,
                            )
                        },
                    )

                    // 应用权限：与冷启动权限阻塞门是同一个页面内容（pageKey = app_permission）
                    click(
                        title = appPermissionTitle,
                        summary = appPermissionSummary,
                        leading = { PrefIcon(Icons.Rounded.AdminPanelSettings, couiIcon = R.drawable.item_user_cog_filled) },
                        value = "",
                        trailing = { PrefRowChevron() },
                        onClick = {
                            activity.requestFunctionNavigation("app_permission", appPermissionTitle)
                        },
                    )

                }
                // ---------------- 备份/恢复/清除 ----------------
                group {
                    click(
                        title = backupDataTitle,
                        leading = { PrefIcon(Icons.Rounded.SaveAlt, couiIcon = R.drawable.item_archive_arrow_down_filled) },
                        onClick = { showBackupDialog = true },
                    )
                    click(
                        title = restoreDataTitle,
                        leading = { PrefIcon(Icons.Rounded.Restore, couiIcon = R.drawable.item_archive_arrow_up_filled) },
                        onClick = {
                            FileUtils.checkDownloadDir(context, "LuckyTool").apply {
                                if (isFile) delete()
                                if (!exists()) mkdirs()
                            }
                            restoreLauncher.launch("application/json")
                        },
                    )
                    click(
                        title = clearAllDataTitle,
                        summary = clearAllDataSummary,
                        leading = { PrefIcon(Icons.Rounded.Delete, couiIcon = R.drawable.item_trash_filled) },
                        onClick = { showClearDialog = true },
                    )

                }
                // ---------------- 关于 ----------------
                group {
                    click(
                        title = donateTitle,
                        summary = donateSummary,
                        leading = { PrefIcon(Icons.Rounded.FavoriteBorder, couiIcon = R.drawable.item_heart_filled) },
                        onClick = { showDonateList = true },
                    )
                    click(
                        title = feedbackDownloadTitle,
                        summary = feedbackDownloadSummary,
                        leading = { PrefIcon(Icons.Rounded.Feedback, couiIcon = R.drawable.item_message_square_exclamation_point_filled) },
                        onClick = { showFeedbackDialog = true },
                    )
                    click(
                        title = participateTranslationTitle,
                        summary = participateTranslationSummary,
                        leading = { PrefIcon(Icons.Rounded.Translate, couiIcon = R.drawable.item_globe_filled) },
                        onClick = {
                            context.openUrl("https://github.com/luckyzyx/LuckyTool-Localization")
                        },
                    )
                    }
                }
            }
        }
        scopeContent()
    }

    // 更新对话框与主页共用同一套流转（更新日志 → 已下载），设置页不额外区分开发版
    UpdateDialogHost(context, stage = updateStage) { updateStage = it }

    if (showSourcesDialog) {
        val sourceList = UpdateSources.active(context)
        // 摘要只讲清这一份清单从哪来、有几条；模板太长，逐条摊进正文会把弹窗撑成一屏网址
        val sourcesSummary = stringResource(
            R.string.download_sources_summary,
            stringResource(
                if (UpdateSources.isRemote(context)) R.string.download_sources_remote
                else R.string.download_sources_builtin
            ),
            sourceList.size,
        )
        // 打开弹窗或刷新完清单后自动测一遍：用户要的比较依据就在这一屏上，按钮位留给「刷新」和「关闭」
        LaunchedEffect(showSourcesDialog, sourcesVersion) {
            // 先清掉上一次的数字，免得重测期间旧值还挂在屏幕上冒充新结果
            speedResult = emptyMap()
            // 刷新会重跑这一块，上一次还没回来的慢源不能再往新结果里写
            val runId = sourcesVersion
            // 回来一条补一条：进了表就是测完了，值为 null 表示这条连不上
            UpdateSources.speedTest(
                sourceList,
                onSource = { name, cost ->
                    if (runId == sourcesVersion) speedResult = speedResult + (name to cost)
                },
            )
        }
        val speedFailedText = stringResource(R.string.download_sources_speed_failed)
        currentDialogStyle().Alert(
            onDismissRequest = { showSourcesDialog = false },
            title = stringResource(R.string.download_sources_title),
            message = sourcesSummary,
            confirmLabel = stringResource(R.string.refresh),
            confirmEnabled = !sourcesBusy,
            onConfirm = {
                sourcesBusy = true
                // force：手动刷新就是要真的联网，不吃 24 小时的缓存
                UpdateSources.refresh(context, force = true) { _, fetched ->
                    sourcesBusy = false
                    if (fetched) sourcesVersion++
                    context.showToast(
                        context.getString(
                            if (fetched) R.string.download_sources_refresh_done
                            else R.string.download_sources_refresh_failed
                        ),
                    )
                }
            },
            secondaryLabel = stringResource(R.string.close),
            onSecondary = { showSourcesDialog = false },
        ) {
            if (sourcesBusy) {
                CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
            }
            // 只列名字和耗时：名字和下载源菜单一一对应，模板留给远端清单本身；耗时只在本机此刻有意义，刷新即重测
            // 每条源回来就当场换成数字，不必等最慢的那条；耗时固定落在行的右端，数字不会跑到名字后面
            sourceList.forEach { source ->
                // null 表示这条还没测回来（右端转圈），测完了给耗时或失败文案
                val value = if (!speedResult.containsKey(source.name)) null
                else speedResult[source.name]?.let { "$it ms" } ?: speedFailedText
                SourceSpeedRow(name = source.name, value = value)
            }
            // 最快的那条单独提一句：放在列表下面，免得它每变一次就把上面的行整体推一下
            speedResult.entries.mapNotNull { entry -> entry.value?.let { entry.key to it } }
                .minByOrNull { it.second }
                ?.let { (name, cost) ->
                    currentDialogStyle().BodyText(
                        stringResource(R.string.download_sources_fastest, name, cost),
                        Modifier,
                    )
                }
        }
    }

    proxyField?.let { key ->
        currentDialogStyle().Input(
            title = when (key) {
                NetProxy.KEY_HOST -> stringResource(R.string.proxy_host_title)
                NetProxy.KEY_PORT -> stringResource(R.string.proxy_port_title)
                NetProxy.KEY_USER -> stringResource(R.string.proxy_user_title)
                else -> stringResource(R.string.proxy_password_title)
            },
            value = proxyDraft,
            onValueChange = { proxyDraft = it },
            onDismissRequest = { proxyField = null },
            confirmLabel = stringResource(R.string.save),
            onConfirm = {
                settings.set(key, proxyDraft.trim())
                // 主机 / 端口 / 账号密码都参与 OkHttpClient 构建，写完立刻生效
                NetProxy.apply(context)
                proxyField = null
            },
            keyboardType = if (key == NetProxy.KEY_PORT) KeyboardType.Number else KeyboardType.Text,
        )
    }

    if (showDonateList) {
        // 回调 lambda 内没有 Composer，取一次给 lambda 捕获
        val donationListTitle = stringResource(R.string.donation_list)
        // key 用渠道标识而不是下标：中文环境没有 patreon / paypal，「捐赠列表」的下标会跟着变
        val donateItems = arrayListOf(
            ChoiceItem(key = "qq", title = stringResource(R.string.qq)),
            ChoiceItem(key = "wechat", title = stringResource(R.string.wechat)),
            ChoiceItem(key = "alipay", title = stringResource(R.string.alipay)),
        )
        if (!zh) {
            donateItems.add(ChoiceItem(key = "patreon", title = stringResource(R.string.patreon)))
            donateItems.add(ChoiceItem(key = "paypal", title = stringResource(R.string.paypal)))
        }
        donateItems.add(ChoiceItem(key = "donation_list", title = donationListTitle))
        ActionListDialog(
            // ActionListDialog 的 title 必填，这里复用入口文案「捐赠」
            title = stringResource(R.string.donate),
            items = donateItems,
            onDismiss = { showDonateList = false },
            onSelect = { item ->
                // 先关闭弹窗再执行路由，避免跳转后弹窗状态残留
                showDonateList = false
                when (item.key) {
                    "qq" -> showQrType = 0
                    "wechat" -> showQrType = 1
                    "alipay" -> showQrType = 2
                    "patreon" -> context.openUrl("https://www.patreon.com/LuckyTool")
                    "paypal" -> context.openUrl("https://paypal.me/luckyzyx")
                    else -> activity.requestFunctionNavigation("donate", donationListTitle)
                }
            },
        )
    }

    if (showQrType >= 0) {
        DonateUtils.DonateQRDialog(showQrType) { showQrType = -1 }
    }

    if (showClearDialog) {
        ConfirmDialog(
            title = stringResource(R.string.clear_all_data),
            message = stringResource(R.string.clear_all_data_message),
            onConfirm = {
                showClearDialog = false
                context.clearAllPrefs(ModulePrefs, IntentPrefs, SettingsPrefs, OtherPrefs)
                exitProcess(0)
            },
            onDismiss = { showClearDialog = false },
        )
    }

    if (showFeedbackDialog) {
        val feedbackItems = listOf(
            ChoiceItem(key = "coolmarket", title = stringResource(R.string.coolmarket)),
            ChoiceItem(key = "module_doc", title = stringResource(R.string.module_doc)),
            ChoiceItem(key = "qq_chat_group", title = stringResource(R.string.qq_chat_group)),
            ChoiceItem(key = "qq_channel", title = stringResource(R.string.qq_channel)),
            ChoiceItem(key = "telegram_channel", title = stringResource(R.string.telegram_channel)),
            ChoiceItem(key = "lsposed_repo", title = stringResource(R.string.lsposed_repo)),
        )
        ActionListDialog(
            // ActionListDialog 的 title 必填，这里复用入口文案「反馈与下载」
            title = stringResource(R.string.feedback_download),
            items = feedbackItems,
            onDismiss = { showFeedbackDialog = false },
            onSelect = { item ->
                // 先关闭弹窗再打开链接，避免跳转后弹窗仍显示
                showFeedbackDialog = false
                when (item.key) {
                    "coolmarket" -> context.openUrl("coolmarket://u/1930284")
                    "module_doc" -> context.openUrl("https://luckyzyx.gitlab.io/LuckyTool_Doc")
                    "qq_chat_group" -> context.openUrl(
                        "http://qm.qq.com/cgi-bin/qm/qr?_wv=1027&k=3fYu6lT8IHrBPKAfFTNSHbd8wcWX0oGs&authKey=dyIpjTWH8KWHMU3v6gI05T0bAzr6XigJKasMiCwmco1%2F8BRtPCN%2B1zOGgXyK7IUB&noverify=0&group_code=663884734"
                    )

                    "qq_channel" -> context.openUrl("https://pd.qq.com/s/ahjm4zyxb")
                    "telegram_channel" -> context.openUrl("https://t.me/LuckyTool")
                    "lsposed_repo" -> context.openUrl(
                        "https://modules.lsposed.org/module/com.luckyzyx.luckytool"
                    )
                }
            },
        )
    }

    // 备份前确认：展示当前四个 prefs 各自的落点（remote 依赖框架 service 可用）
    if (showBackupDialog) {
        val localLabel = stringResource(R.string.data_prefs_target_local)
        val remoteLabel = stringResource(R.string.data_prefs_target_remote)
        // 每次打开现算：service 可用性会变，remember 会把上一次的状态带过来
        val statusLines = BackupPrefs.map { name ->
            val label =
                if (context.prefsTarget(name) == PrefsTarget.REMOTE) remoteLabel else localLabel
            "$name: $label"
        }
        // 三段式（信息 / 落点 / 说明）与恢复对话框保持同一排版：段间空行，段内逐行
        val message = listOf(
            stringResource(R.string.data_backup_path, DOWNLOAD_TOOL_DIR),
            stringResource(R.string.data_prefs_targets_title) + "\n" + statusLines.joinToString("\n"),
            stringResource(R.string.data_backup_status_tips),
        ).joinToString("\n\n")
        ConfirmDialog(
            title = stringResource(R.string.backup_data),
            message = message,
            onConfirm = {
                showBackupDialog = false
                startBackup()
            },
            onDismiss = { showBackupDialog = false },
            confirmLabel = stringResource(R.string.backup_data),
        )
    }

    pendingRestoreJson?.let { json ->
        val osCode = json.optInt("osCode")
        // 只用来决定要不要显示跨版本提示行：备份数据版本与当前系统版本不一致才提示
        val crossVersion = osCode > 0 && osCode != getOSVersionCode
        val versionLines = buildList {
            if (osCode > 0) {
                add("${stringResource(R.string.data_backup_data_version)}: ${getOSVersionName(osCode)}")
            } else {
                add("${stringResource(R.string.data_backup_data_version)}: -")
            }
            add("${stringResource(R.string.data_current_system_version)}: $getOSVersionName")
            if (crossVersion) add(stringResource(R.string.data_restore_version_tips))
        }
        val localLabel = stringResource(R.string.data_prefs_target_local)
        val remoteLabel = stringResource(R.string.data_prefs_target_remote)
        // 落点按备份记录的 target 展示；旧备份没有 target 时说明按当前落点恢复
        val legacyTargets = BackupPrefs.all { json.recordedTarget(it) == null }
        // 与备份对话框同形：标题行 + 逐行落点，旧备份没有 target 时换成一句说明
        val targetsSummary = if (legacyTargets) {
            stringResource(R.string.data_restore_targets_legacy)
        } else {
            stringResource(R.string.data_prefs_targets_title) + "\n" + BackupPrefs.joinToString("\n") { name ->
                val label = when (json.recordedTarget(name)) {
                    PrefsTarget.REMOTE -> remoteLabel
                    else -> localLabel
                }
                "$name: $label"
            }
        }
        // 备份记录的是远程落点、此刻 service 不可用：这些键计入失败，不静默写本地
        val remoteUnwritable = BackupPrefs.any { name ->
            json.recordedTarget(name) == PrefsTarget.REMOTE &&
                    context.prefsTarget(name) != PrefsTarget.REMOTE
        }
        // 同三段式：版本信息 / 落点 / 提示
        val restoreMessage = buildList {
            add(versionLines.joinToString("\n"))
            add(targetsSummary)
            if (remoteUnwritable) add(stringResource(R.string.data_remote_unavailable_tips))
        }.joinToString("\n\n")
        ConfirmDialog(
            title = stringResource(R.string.restore_data),
            message = restoreMessage,
            onConfirm = {
                pendingRestoreJson = null
                writeRestoreData(activity, json) { dataResult = it }
            },
            onDismiss = { pendingRestoreJson = null },
            confirmLabel = stringResource(R.string.restore_data),
        )
    }

    // 备份/恢复结束后的结果汇总：关闭后恢复流程重启 Activity，让恢复的值生效
    dataResult?.let { result ->
        DataResultDialog(
            title = result.title,
            message = result.message,
            failedKeys = result.failedKeys,
            onDismiss = {
                dataResult = null
                if (result.restartOnDismiss) activity.restart()
            },
        )
    }
}


/**
 * Download/LuckyTool 在「外部存储」文档 provider 里的 document uri。
 *
 * EXTRA_INITIAL_URI 只吃 document uri（buildDocumentUri 的 documentId 形如 primary:Download/LuckyTool），
 * 拿不到时选择器会退回默认目录，所以这只是「打开在哪」的预设，不影响实际读取的 uri。
 */
private fun backupDirDocumentUri(): Uri = DocumentsContract.buildDocumentUri(
    "com.android.externalstorage.documents",
    "primary:$DOWNLOAD_TOOL_DIR",
)

/**
 * 恢复用的文件选择器：ACTION_OPEN_DOCUMENT + EXTRA_INITIAL_URI 预设到备份目录，
 * 用户不必每次从 Download 根目录一层层点进 LuckyTool（部分文件管理器会忽略该预设，回退到默认目录）。
 */
private object OpenBackupDocument : ActivityResultContract<String, Uri?>() {
    /** 创建打开文档的系统选择器 Intent，input 为 MIME 类型（恢复时传 application/json）。 */
    override fun createIntent(context: Context, input: String): Intent =
        Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = input
            putExtra(DocumentsContract.EXTRA_INITIAL_URI, backupDirDocumentUri())
        }

    /** 解析选择结果：用户取消或未返回数据时得到 null。 */
    override fun parseResult(resultCode: Int, intent: Intent?): Uri? =
        if (resultCode == Activity.RESULT_OK) intent?.data else null
}

/**
 * 备份用的文件选择器：ACTION_CREATE_DOCUMENT + EXTRA_INITIAL_URI 把起始目录预设到 Download/LuckyTool，
 * EXTRA_TITLE 给一个带时间戳的建议文件名。落点仍由用户在系统选择器里确认（可以改到别处），
 * 预设只是省掉「从 Download 根目录一层层点进去」。
 */
private object SaveBackupDocument : ActivityResultContract<String, Uri?>() {
    /** 创建新建文档的系统选择器 Intent，input 作为带时间戳的建议文件名。 */
    override fun createIntent(context: Context, input: String): Intent =
        Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "application/json"
            putExtra(Intent.EXTRA_TITLE, input)
            putExtra(DocumentsContract.EXTRA_INITIAL_URI, backupDirDocumentUri())
        }

    /** 解析保存结果：用户取消或未返回数据时得到 null。 */
    override fun parseResult(resultCode: Int, intent: Intent?): Uri? =
        if (resultCode == Activity.RESULT_OK) intent?.data else null
}

/**
 * 备份：JSON(osCode + 四个 prefs 文件，各带 target 记录落点) → base64 → 写进用户在文件选择器里确认的 uri。
 *
 * 落点仍由用户在系统选择器里确认（起始目录已预设到 Download/LuckyTool），写入失败只提示错误。
 */
private fun writeBackupData(context: Context, uri: Uri, onResult: (DataResult) -> Unit) {
    val json = JSONObject().apply { put("osCode", getOSVersionCode) }
    val dataMapList = context.backupAllPrefs(*BackupPrefs.toTypedArray())
    var success = 0
    var failed = 0
    val failedKeys = ArrayList<String>()
    dataMapList.keys.forEach { prefs ->
        val jsons = JSONObject()
        dataMapList[prefs]?.keys?.forEach { key ->
            val value = dataMapList[prefs]?.get(key)
            // 集合值一律写 JSONArray（不能只认 HashSet）：JSONObject.put 会把其它集合实现
            // （SharedPreferences 复制出的 android.util.ArraySet 等）兜底成 toString() 字符串。
            // 不认识的类型同样不能落到那个兜底分支：记录日志后跳过该键，绝不写成字符串。
            try {
                when (value) {
                    // 空值没有可备份的内容，静默跳过（prefs.all 正常不会产生 null 值）
                    null -> return@forEach
                    is Set<*> -> {
                        val arr = JSONArray()
                        value.forEach { arr.put(it) }
                        jsons.put(key, arr)
                    }

                    is String, is Boolean, is Int, is Long, is Float, is Double -> jsons.put(
                        key,
                        value
                    )

                    else -> error("${value.javaClass.name} is not JSON-safe")
                }
                success++
            } catch (t: Throwable) {
                failed++
                failedKeys.add("$prefs/$key")
                LogUtils.d("SettingPage", "backup skip $prefs/$key", "$t", true)
            }
        }
        json.put(prefs, JSONObject().apply {
            put("target", context.prefsTarget(prefs).key)
            put("data", jsons)
        })
    }
    val str = base64Encode(json.toString())
    val saved = runCatching {
        context.contentResolver.openOutputStream(uri)?.use { it.write(str.toByteArray()) }
            ?: error("openOutputStream null")
    }.onFailure {
        LogUtils.e("SettingPage", "backup write", "$it", false)
    }.isSuccess
    if (saved) {
        if (failed > 0) {
            LogUtils.d(
                "SettingPage",
                "backup result",
                "success=$success failed=$failed " + failedKeys.joinToString(),
                true,
            )
        }
        context.showToast(context.getString(R.string.data_backup_saved, backupSavedPath(context, uri)))
        onResult(
            DataResult(
                title = context.getString(R.string.data_backup_complete),
                message = context.getString(R.string.data_backup_result, success, failed),
                failedKeys = failedKeys,
                restartOnDismiss = false,
            )
        )
    } else {
        context.showToast(context.getString(R.string.data_backup_error))
    }
}

/**
 * toast 里展示的落点：外部存储 provider 的 documentId 就是相对路径（primary:Download/LuckyTool/x.json），
 * 取冒号后半段即可；别的 provider（如 Downloads）退回文件名。
 */
private fun backupSavedPath(context: Context, uri: Uri): String {
    val docId = runCatching { DocumentsContract.getDocumentId(uri) }.getOrNull()
    docId?.substringAfter(':', docId)?.takeIf { it.contains('/') }?.let { return it }
    val name = runCatching {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
            ?.use { c -> if (c.moveToFirst()) c.getString(0) else null }
    }.getOrNull()
    return name ?: uri.lastPathSegment?.substringAfterLast('/') ?: uri.toString()
}

/**
 * 恢复：按备份记录的 target 逐 prefs 逐键写回，完成后重启 Activity。
 *
 * target 是落点而不是建议：备份记 remote 但此刻框架 service 不可用时，这些键按失败计数并提示，
 * 不静默回落到本地 —— 否则界面显示恢复成功，hook 侧却读不到。
 */
private fun writeRestoreData(context: Context, json: JSONObject, onResult: (DataResult) -> Unit) {
    if (json.length() <= 0) return
    json.remove("osCode")
    var success = 0
    var failed = 0
    var remoteUnwritable = 0
    val failedKeys = ArrayList<String>()
    json.keys().forEach { prefsName ->
        val prefsDatas = json.prefsData(prefsName) ?: return@forEach
        if (prefsDatas.length() <= 0) return@forEach
        // 旧备份没记 target：退回当前落点（[prefsTarget] 解析），保证这些键仍写到该去的那份 prefs
        val target = json.recordedTarget(prefsName) ?: context.prefsTarget(prefsName)
        val prefs = context.prefsForTarget(prefsName, target)
        if (prefs == null) {
            remoteUnwritable += prefsDatas.length()
            failed += prefsDatas.length()
            failedKeys.add("$prefsName/*(${target.key} unavailable)")
            LogUtils.d(
                "SettingPage",
                "restore skip $prefsName",
                "${target.key} unavailable, ${prefsDatas.length()} keys",
                true,
            )
            return@forEach
        }
        prefsDatas.keys().forEach { key ->
            val value = prefsDatas.get(key)
            try {
                val editor = prefs.edit()
                when (value.javaClass.simpleName) {
                    "Boolean" -> editor.putBoolean(key, value as Boolean)
                    "Integer" -> editor.putInt(key, value as Int)
                    "JSONArray" -> {
                        // 集合一律写成 java.util.HashSet：remote 侧按 Serializable 反序列化，
                        // Kotlin 单例集合与 androidx 集合解析不到会让整次更新失败
                        val set = HashSet<String>()
                        val list = value as JSONArray
                        for (i in 0 until list.length()) set.add(list[i] as String)
                        editor.putStringSet(key, set)
                    }

                    "String" -> editor.putString(key, value as String)
                    else -> error("${value.javaClass.simpleName} is not restorable")
                }
                if (!editor.commit()) error("write failed")
                success++
            } catch (t: Throwable) {
                // 恢复不了的值：记录日志、跳过，并把该键从目标 prefs 移除，不让坏数据留在设备上
                failed++
                failedKeys.add("$prefsName/$key")
                LogUtils.d("SettingPage", "restore skip $prefsName/$key", "$t", true)
                runCatching { prefs.edit().remove(key).commit() }
            }
        }
    }
    if (failed > 0) {
        LogUtils.d(
            "SettingPage",
            "restore result",
            "success=$success failed=$failed remoteUnwritable=$remoteUnwritable " +
                    failedKeys.joinToString(),
            true,
        )
    }
    onResult(
        DataResult(
            title = context.getString(R.string.data_restore_complete),
            message = context.getString(R.string.data_restore_result, success, failed),
            failedKeys = failedKeys,
            restartOnDismiss = true,
        )
    )
}

/** 备份/恢复涉及的四个 prefs 文件，顺序即 JSON 里的顺序 */
private val BackupPrefs = listOf(ModulePrefs, IntentPrefs, SettingsPrefs, OtherPrefs)

/** 备份/恢复结束后的结果汇总：标题与计数正文已拼好，失败条目供「查看失败信息」明细展示 */
private data class DataResult(
    /** 结果对话框标题（备份完成 / 恢复完成） */
    val title: String,
    /** 结果正文，已拼好成功与失败计数 */
    val message: String,
    /** 失败条目（prefs/键），供对话框明细展开 */
    val failedKeys: List<String>,
    /** 关闭对话框后是否需要重启 Activity（恢复后让新值生效） */
    val restartOnDismiss: Boolean,
)

/** 备份目录（外部存储相对路径）：只用来预设文件选择器打开的位置，真实落点由用户在选择器里确认 */
private const val DOWNLOAD_TOOL_DIR = "Download/LuckyTool"

/** 上次手动检测更新的时间（毫秒），只用来给设置页的「立即检测」行显示时间 */
private const val KEY_LAST_UPDATE_CHECK = "last_update_check"

/**
 * 下载源的一行：源名贴左、耗时贴右，测速还没回来的那条在右端转圈。
 *
 * 右列从右边缘往左量，转圈和耗时占同一处：测完换成数字时行内容不会整体挪位，
 * 也不会像拼成一串那样把耗时挤到名字后面。
 */
@Composable
private fun SourceSpeedRow(name: String, value: String?, modifier: Modifier = Modifier) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // 左列留 weight 占满剩余宽度，右列的位置才由右边缘决定；源名本身不要撑满，撑满会被正文样式居中
        Box(modifier = Modifier.weight(1f)) {
            currentDialogStyle().BodyText(name, Modifier)
        }
        Box(
            modifier = Modifier.widthIn(min = 88.dp),
            contentAlignment = Alignment.CenterEnd,
        ) {
            if (value == null) {
                CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
            } else {
                currentDialogStyle().BodyText(value, Modifier)
            }
        }
    }
}