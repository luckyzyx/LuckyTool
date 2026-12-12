package com.luckyzyx.luckytool.ui.compose.components

import android.content.Context
import androidx.compose.runtime.Composable
import com.luckyzyx.luckytool.utils.UpdateChangelogDialog
import com.luckyzyx.luckytool.utils.UpdateDownloadedDialog
import com.luckyzyx.luckytool.utils.UpdateUtils
import java.io.File

/**
 * 更新对话框状态机：更新日志 → 已下载。
 *
 * 下载源不占状态：选源菜单由更新日志弹窗自己弹；「下载中」也不占状态，进度画在同一个弹窗的
 * 按钮上，所以整个下载过程都停在 [Changelog]。
 */
sealed class UpdateStage {
    data class Changelog(val info: UpdateUtils.UpdateInfo) : UpdateStage()
    data class Downloaded(val info: UpdateUtils.UpdateInfo, val apkFile: File) : UpdateStage()
}

/**
 * 更新对话框宿主：主页的自动检测与设置页的「立即检测」共用同一套流转。
 *
 * 状态由调用方持有，宿主只按当前状态画对应的弹窗：关掉弹窗就是把状态置空。
 */
@Composable
fun UpdateDialogHost(
    context: Context,
    stage: UpdateStage?,
    onStageChange: (UpdateStage?) -> Unit
) {
    when (stage) {
        null -> Unit
        is UpdateStage.Changelog -> UpdateChangelogDialog(
            context, stage.info,
            // 本地已有装好的包：交给「已下载」弹窗直接安装，选源菜单由更新日志弹窗自己弹
            onInstallExisting = { apkFile -> onStageChange(UpdateStage.Downloaded(stage.info, apkFile)) },
            onDismiss = { onStageChange(null) },
        )
        is UpdateStage.Downloaded -> UpdateDownloadedDialog(
            context, stage.apkFile,
            onDismiss = { onStageChange(null) },
            onDownloadAgain = {
                stage.apkFile.delete()
                onStageChange(UpdateStage.Changelog(stage.info))
            },
            onInstall = { UpdateUtils(context).installApk(stage.apkFile) },
        )
    }
}