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
    /**
     * 更新日志与下载源选择阶段：下载进度也复用此弹窗的按钮，因此整个下载过程都停留在这里。
     *
     * @param info 本次检测到的更新信息，供重新下载或后续安装使用。
     */
    data class Changelog(val info: UpdateUtils.UpdateInfo) : UpdateStage()

    /**
     * 安装包已下载阶段：提示用户直接安装或重新下载。
     *
     * @param info 更新信息，重新下载时切回 [Changelog] 继续展示。
     * @param apkFile 已下载到本地的安装包文件。
     */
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
    DialogHost(request = stage as? UpdateStage.Changelog) { changelog ->
        UpdateChangelogDialog(
            context, changelog.info,
            // 本地已有装好的包：交给「已下载」弹窗直接安装，选源菜单由更新日志弹窗自己弹
            onInstallExisting = { apkFile -> onStageChange(UpdateStage.Downloaded(changelog.info, apkFile)) },
            onDismiss = { onStageChange(null) },
        )
    }
    DialogHost(request = stage as? UpdateStage.Downloaded) { downloaded ->
        UpdateDownloadedDialog(
            context, downloaded.apkFile,
            onDismiss = { onStageChange(null) },
            onDownloadAgain = {
                downloaded.apkFile.delete()
                onStageChange(UpdateStage.Changelog(downloaded.info))
            },
            onInstall = { UpdateUtils(context).installApk(downloaded.apkFile) },
        )
    }
}