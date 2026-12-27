package com.luckyzyx.luckytool.ui.compose.scopes.related

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import com.canhub.cropper.CropImageOptions
import com.canhub.cropper.CropImageView
import com.luckyzyx.luckytool.BuildConfig
import com.luckyzyx.luckytool.R
import com.luckyzyx.luckytool.contract.CropImageContract
import com.luckyzyx.luckytool.data.CropImageContractOptions
import com.luckyzyx.luckytool.ui.compose.components.PrefRow
import com.luckyzyx.luckytool.ui.compose.components.PrefRowInset
import com.luckyzyx.luckytool.ui.compose.PageSpec
import com.luckyzyx.luckytool.utils.FileUtils
import com.luckyzyx.luckytool.utils.LogUtils
import com.luckyzyx.luckytool.utils.ModulePrefs
import com.luckyzyx.luckytool.utils.putString
import com.luckyzyx.luckytool.utils.showToast

/**
 * 指纹相关页：指纹图标模式、替换图标开关与自定义图标路径（写入 com.android.systemui）。
 * 点击"替换指纹图标路径"项 → CropImageContract 裁剪选图，成功后提示路径并 putString 写入；
 * 该页提供「重启作用域」菜单（restartEnabled = true）让新图标生效。
 */
object FingerPrintRelatedPage {

    /** 页面配置：页面键、偏好文件、SystemUI 作用域及重启入口。 */
    val spec = PageSpec(
        pageKey = "finger_print_related",
        prefsName = ModulePrefs,
        packName = "com.android.systemui",
        scopes = arrayOf("com.android.systemui"),
        restartEnabled = true,
    ) {
        val c = requireNotNull(context) { "PageScreen 未注入 Context" }
        group {
            list(
                key = "remove_fingerprint_icon_mode",
                title = c.getString(R.string.remove_fingerprint_icon_mode),
                entries = c.resources.getStringArray(R.array.remove_fingerprint_icon_mode_entries),
                entryValues = arrayOf("0", "1", "2", "3"),
                default = "0",
                summary = c.getString(R.string.current_mode) + ": %s",
            )
            switch(
                key = "replace_fingerprint_icon_switch",
                title = c.getString(R.string.replace_fingerprint_icon_switch),
                summary = c.getString(R.string.replace_fingerprint_icon_switch_summary),
            )
            // 仅开启替换图标后展示并接受自定义图标路径
            if (state.getBoolean("replace_fingerprint_icon_switch")) {
                val pathTitle = c.getString(R.string.replace_fingerprint_icon_path)
                val path = state.getString("replace_fingerprint_icon_path", "") ?: ""
                val pathSummary = if (path.isBlank()) "Null" else path
                custom(
                    key = "replace_fingerprint_icon_path",
                    title = pathTitle,
                    summary = pathSummary,
                    hasLeading = true,
                ) {
                    // 裁剪结果通过缓存文件 uri 回传，成功后把真实路径写回偏好供 SystemUI 读取
                    val launcher = rememberLauncherForActivityResult(CropImageContract()) {
                        if (it.second.isSuccessful) {
                            val uri = it.second.uriContent
                            val resultPath = uri?.path ?: ""
                            // 用户取消或裁剪器未返回有效 uri 时保持原路径，避免写入空值覆盖当前图标
                            if (uri == null || uri == Uri.EMPTY) {
                                return@rememberLauncherForActivityResult
                            }
                            if (resultPath.isNotBlank()) {
                                c.showToast(resultPath)
                                c.putString(ModulePrefs, it.first, resultPath)
                            }
                        } else {
                            // 裁剪失败只记录日志，不修改已有图标配置
                            LogUtils.e("CropImage", it.first, it.second.error.toString(), true)
                        }
                    }
                    // 路径变化时才重新解码预览，空白路径不读盘
                    val bitmap = remember(path) {
                        if (path.isBlank()) null else BitmapFactory.decodeFile(path)
                    }
                    PrefRowInset {
                        PrefRow(
                            title = pathTitle,
                            summary = pathSummary,
                            leading = {
                                bitmap?.let {
                                    Image(
                                        it.asImageBitmap(),
                                        contentDescription = null,
                                        modifier = Modifier.size(36.dp),
                                    )
                                }
                            },
                            onClick = {
                                // 用 FileProvider 暴露缓存文件，让裁剪器把结果写回应用可读路径
                                val cacheImageFile = FileUtils.createCacheFile(c, "png")
                                val cacheImageUri = FileProvider.getUriForFile(
                                    c, "${BuildConfig.APPLICATION_ID}.FileProvider", cacheImageFile
                                )
                                launcher.launch(
                                    "replace_fingerprint_icon_path" to CropImageContractOptions(
                                        null, CropImageOptions().apply {
                                            activityTitle = pathTitle
                                            cropShape = CropImageView.CropShape.RECTANGLE
                                            guidelines = CropImageView.Guidelines.ON_TOUCH
                                            aspectRatioX = 216
                                            aspectRatioY = 216
                                            maxCropResultWidth = 216
                                            maxCropResultHeight = 216
                                            fixAspectRatio = true
                                            customOutputUri = cacheImageUri
                                            outputCompressFormat = Bitmap.CompressFormat.PNG
                                            outputCompressQuality = 100
                                        }
                                    )
                                )
                            },
                        )
                    }
                }
            }
        }
    }
}
