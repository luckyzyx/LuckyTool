package com.luckyzyx.luckytool.data

import android.net.Uri
import com.canhub.cropper.CropImageOptions

/**
 * 图片裁剪契约的输入参数：携带待裁剪源图 URI 与裁剪库选项，
 * 由 CropImageContract 打包后交给 CropImageActivity 处理。
 */
data class CropImageContractOptions(
    /** 待裁剪源图 URI；为 null 时裁剪页先拉起系统图库选图 */
    val uri: Uri?,
    /** 裁剪库配置（标题、旋转/翻转开关、输出格式等） */
    val cropImageOptions: CropImageOptions,
)