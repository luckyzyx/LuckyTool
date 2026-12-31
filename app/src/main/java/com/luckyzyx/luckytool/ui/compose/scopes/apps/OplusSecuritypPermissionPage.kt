package com.luckyzyx.luckytool.ui.compose.scopes.apps

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.luckyzyx.luckytool.R
import com.luckyzyx.luckytool.service.UserService
import com.luckyzyx.luckytool.ui.compose.components.AppPickerDialog
import com.luckyzyx.luckytool.ui.compose.components.ChoiceItem
import com.luckyzyx.luckytool.ui.compose.components.DialogHost
import com.luckyzyx.luckytool.ui.compose.components.PrefRow
import com.luckyzyx.luckytool.ui.compose.components.PrefRowInset
import com.luckyzyx.luckytool.ui.compose.components.SingleChoiceDialog
import com.luckyzyx.luckytool.ui.compose.PageSpec
import com.luckyzyx.luckytool.utils.ModulePrefs
import com.luckyzyx.luckytool.utils.getOSVersionCode
import com.luckyzyx.luckytool.utils.sendPrefsValue
import com.luckyzyx.luckytool.utils.showToast

/**
 * 安全权限页：恶意应用拦截、应用启动弹窗与权限限制开关，以及按用户编辑的跳转应用拦截扩展名单。
 * enable_always_allow_app_start_dialog 受 app_start_dialog_use_old_version 依赖；
 * remove_always_allow_app_start_list 为用户多选对话框 custom 条目。
 */
object OplusSecuritypPermissionPage {
    /** 「All」行的 ChoiceItem key：其余行的 key 是十进制 userId，不会与之相撞 */
    private const val AllUsersKey = "all"

    /**
     * 启动白名单多选对话框的数据快照：点开条目时从 UserService 拉取用户列表生成，确认或关闭后置空。
     */
    private data class UserDialogData(
        /** 对话框标题，沿用对应行的标题。 */
        val title: String,
        /** 用户展示名与 userId 的配对列表，首项固定为 All。 */
        val items: List<Pair<String, Int>>,
        /** 全部用户的 userId，选中 All 时整表写回。 */
        val allUserIds: List<Int>,
    )

    /** 页面声明：注册键 oplus_securityp_permission，宿主与作用域为 com.oplus.securitypermission，开启重启作用域菜单；DSL 按 OS 版本与启动弹窗开关依赖筛选条目。 */
    val spec = PageSpec(
        pageKey = "oplus_securityp_permission",
        prefsName = ModulePrefs,
        packName = "com.oplus.securitypermission",
        scopes = arrayOf("com.oplus.securitypermission"),
        restartEnabled = true,
    ) {
        val c = requireNotNull(context) { "PageScreen 未注入 Context" }

        group {
            // 恶意应用拦截开关只在 OS 38 及以上提供
            if (getOSVersionCode >= 38) {
                switch(
                    key = "disable_malicious_app_intercept",
                    title = c.getString(R.string.disable_malicious_app_intercept),
                    summary = c.getString(R.string.need_restart_system),
                )
            }
            val additionalInterceptTitle = c.getString(R.string.app_start_intercept_additional_list)
            custom(key = "app_start_intercept_additional_list", title = additionalInterceptTitle) {
                val selected by state.stringSetFlow("app_start_intercept_additional_list")
                    .collectAsStateWithLifecycle()
                var showPicker by remember { mutableStateOf(false) }
                PrefRowInset {
                    PrefRow(
                        title = additionalInterceptTitle,
                        summary = c.getString(R.string.app_start_intercept_additional_list_summary),
                        onClick = { showPicker = true },
                    )
                }
                if (showPicker) {
                    AppPickerDialog(
                        title = additionalInterceptTitle,
                        multiMode = true,
                        showSystemApps = true,
                        enabledList = selected,
                        onDismiss = { showPicker = false },
                        onConfirm = { apps ->
                            val selectedPackages = apps.map { it.packageName }.toSet()
                            state.set("app_start_intercept_additional_list", selectedPackages)
                            c.sendPrefsValue(
                                "android",
                                "app_start_intercept_additional_list",
                                selectedPackages,
                            )
                        },
                    )
                }
            }
            switch(
                key = "app_start_dialog_use_old_version",
                title = c.getString(R.string.app_start_dialog_use_old_version),
            )
            switch(
                key = "enable_always_allow_app_start_dialog",
                title = c.getString(R.string.enable_always_allow_app_start_dialog),
                summary = c.getString(R.string.need_restart_system),
                // 旧版启动弹窗开启时该开关置灰，两项互斥
                enabled = !state.getBoolean("app_start_dialog_use_old_version"),
            )
            // 只有开启「始终允许应用启动弹窗」后才需要配置可放行的用户白名单
            if (state.getBoolean("enable_always_allow_app_start_dialog")) {
                val removeListTitle = c.getString(R.string.remove_always_allow_app_start_list)
                custom(key = "remove_always_allow_app_start_list", title = removeListTitle) {
                    var userDialogData by remember { mutableStateOf<UserDialogData?>(null) }
                    PrefRowInset {
                        PrefRow(
                            title = removeListTitle,
                            onClick = {
                                // 点击时再向 UserService 拉取当前用户列表，避免在重组期做跨进程读取
                                UserService.get(c) {
                                    val users = it?.users
                                    // 未取到用户时提示并保持对话框关闭，避免写出空白名单
                                    if (users.isNullOrEmpty()) {
                                        c.showToast("userId is null")
                                        return@get
                                    }
                                    val items = arrayListOf(Pair("All", -1))
                                    users.forEach { info ->
                                        items.add(Pair("${info.name} [${info.id}]", info.id))
                                    }
                                    userDialogData = UserDialogData(
                                        title = removeListTitle,
                                        items = items,
                                        allUserIds = users.map { info -> info.id },
                                    )
                                }
                            },
                        )
                    }

                    DialogHost(request = userDialogData) { data ->
                        // items 用 remember(data) 固定身份：SingleChoiceDialog 的临时选中按 items 记忆，
                        // 每次重组重建列表会把用户刚点的行重置回初始值
                        val items = remember(data) {
                            data.items.mapIndexed { index, item ->
                                ChoiceItem(
                                    // 第 0 项是「All」，其余行的数值 key 是 userId，不会撞
                                    key = if (index == 0) AllUsersKey else item.second.toString(),
                                    title = item.first,
                                )
                            }
                        }
                        SingleChoiceDialog(
                            title = data.title,
                            items = items,
                            // 初始选中恒为「All」：打开前 curUserId 刚被置为全部 userId
                            selectedKey = AllUsersKey,
                            onDismiss = { userDialogData = null },
                            onConfirm = { key ->
                                // All 写回全部 userId，单行写回只含该 userId 的列表
                                val userIds = if (key == AllUsersKey) ArrayList(data.allUserIds)
                                else arrayListOf(key.toInt())
                                c.sendPrefsValue("android", "remove_always_allow_app_start_list", userIds)
                                userDialogData = null
                            },
                        )
                    }
                }
            }
            switch(
                key = "auto_unlock_app_ecm_permission_restrict",
                title = c.getString(R.string.auto_unlock_app_ecm_permission_restrict),
            )
        }
    }
}