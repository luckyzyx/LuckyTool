package com.luckyzyx.luckytool.ui.compose.scopes.apps

import android.os.SystemProperties
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.drake.net.utils.scopeLife
import com.drake.net.utils.withDefault
import com.luckyzyx.luckytool.R
import com.luckyzyx.luckytool.ui.compose.components.PrefRow
import com.luckyzyx.luckytool.ui.compose.components.PrefRowInset
import com.luckyzyx.luckytool.ui.compose.PageSpec
import com.luckyzyx.luckytool.utils.CommandUtils
import com.luckyzyx.luckytool.utils.ModulePrefs
import com.luckyzyx.luckytool.utils.formatStringAuto
import com.luckyzyx.luckytool.utils.getOSVersionCode
import com.topjohnwu.superuser.ShellUtils

/**
 * OTA 页：系统更新提示、本地升级与校验相关的开关，以及当前 OTA 校验结果的展示。
 * restore_ota_update_verity 条目 isVisible=false 从不展示，本页不含该条目。
 */
object OplusOTAPage {

    /**
     * 页面声明：注册键 oplus_ota，宿主与作用域为 com.oplus.ota，开启重启作用域菜单。
     * DSL 按 OS 版本与 opex 合并属性筛选开关，并用 custom 条目展示校验结果与本地升级入口。
     */
    val spec = PageSpec(
        pageKey = "oplus_ota",
        prefsName = ModulePrefs,
        packName = "com.oplus.ota",
        scopes = arrayOf("com.oplus.ota"),
        restartEnabled = true,
    ) {
        val c = requireNotNull(context) { "PageScreen 未注入 Context" }
        val osCode = getOSVersionCode
        switch(
            key = "remove_ota_notify_install_success",
            title = c.getString(R.string.remove_ota_notify_install_success),
        )
        switch(
            key = "remove_ota_auto_download_dialog",
            title = c.getString(R.string.remove_ota_auto_download_dialog),
        )
        group(title = "OTA") {
            // 纯信息型（不可点击）：展示当前 OTA 校验结果
            // shell 调用只在渲染期执行：headless 索引构建不得执行任何 IO
            val verifyTitle = c.getString(R.string.get_ota_verify_result)
            custom(key = "get_ota_verify_result", title = verifyTitle) {
                // 读取 OTA 校验结果并格式化展示；shell 读取失败时用空列表兜底
                val verifySummary = stringResource(
                    R.string.get_ota_verify_result_summary,
                    formatStringAuto(
                        runCatching {
                            ShellUtils.fastCmd("${CommandUtils.getprop} ${CommandUtils.otaVerifyResult}")
                                .split(",")
                        }.getOrDefault(emptyList()),
                        ",", false,
                    ),
                )
                PrefRowInset {
                    PrefRow(
                        title = verifyTitle,
                        summary = verifySummary,
                    )
                }
            }
            // 解锁本地升级（原 Preference 点击执行 shell 命令序列）
            custom(
                key = "unlock_local_upgrade",
                title = c.getString(R.string.unlock_local_upgrade),
                summary = c.getString(R.string.unlock_local_upgrade_summary),
            ) {
                val lifecycleOwner = LocalLifecycleOwner.current
                PrefRowInset {
                    PrefRow(
                        title = stringResource(R.string.unlock_local_upgrade),
                        summary = stringResource(R.string.unlock_local_upgrade_summary),
                        onClick = {
                            lifecycleOwner.scopeLife {
                                // 依次开启开发选项、清空 OTA 数据、切一次飞行模式并拉起 OTA 入口，触发本地升级入口
                                val command = arrayOf(
                                    "settings put global development_settings_enabled 1",
                                    "pm clear com.oplus.ota",
                                    "settings put global airplane_mode_on 1",
                                    "am broadcast --user all -a android.intent.action.AIRPLANE_MODE --ez 'state' 'true'",
                                    "am start com.oplus.ota/com.oplus.otaui.activity.EntryActivity"
                                )
                                withDefault { ShellUtils.fastCmd(*command) }
                            }
                        },
                    )
                }
            }
            switch(
                key = "remove_ota_local_update_verity",
                title = c.getString(R.string.remove_ota_local_update_verity),
            )
            // 本地安装开关只对 OS 30 及以上且 opex.merge 为 true 的设备有意义
            if (osCode >= 30 && SystemProperties.getBoolean("oplus.opex.merge", false)) {
                switch(
                    key = "enable_opex_local_install",
                    title = c.getString(R.string.enable_opex_local_install),
                    summary = c.getString(R.string.enable_opex_local_install_summary),
                )
            }
            switch(
                key = "disable_dm_verity_verification",
                title = c.getString(R.string.disable_dm_verity_verification),
            )
            // 提取 OTA 信息页只在 OS 37 以下展示
            if (osCode < 37) {
                page(
                    title = c.getString(R.string.extract_ota_information),
                    target = "extractOTAFragment",
                    summary = c.getString(R.string.extract_ota_information_summary),
                )
            }
        }
    }
}