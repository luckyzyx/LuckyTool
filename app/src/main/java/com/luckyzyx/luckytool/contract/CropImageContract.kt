package com.luckyzyx.luckytool.contract

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.result.contract.ActivityResultContract
import com.canhub.cropper.CropImage
import com.canhub.cropper.CropImageView
import com.canhub.cropper.parcelable
import com.highcapable.betterandroid.system.extension.component.Intent
import com.luckyzyx.luckytool.data.CropImageContractOptions
import com.luckyzyx.luckytool.ui.activity.CropImageActivity

/**
 * 图片裁剪的 ActivityResultContract：把调用方 key、源图 URI 与裁剪选项打包成
 * 指向 CropImageActivity 的启动 Intent，并把回传结果解析为同一个 key 与裁剪结果，
 * 供 Compose 的 rememberLauncherForActivityResult 使用。
 */
class CropImageContract :
    ActivityResultContract<Pair<String, CropImageContractOptions>, Pair<String, CropImageView.CropResult>>() {

    /**
     * 构造裁剪页的启动 Intent：把 key、源图 URI 与裁剪选项放入 CropImage 约定的 Bundle extra。
     * key 用于在结果回传时对应发起方，必须原样保留。
     */
    override fun createIntent(
        context: Context, input: Pair<String, CropImageContractOptions>
    ): Intent {
        return Intent<CropImageActivity>(context).apply {
            putExtra(
                CropImage.CROP_IMAGE_EXTRA_BUNDLE,
                Bundle(3).apply {
                    // 三个 extra 与裁剪页读取的键一一对应：发起方标识、源图和裁剪配置
                    putString("key", input.first)
                    putParcelable(CropImage.CROP_IMAGE_EXTRA_SOURCE, input.second.uri)
                    putParcelable(CropImage.CROP_IMAGE_EXTRA_OPTIONS, input.second.cropImageOptions)
                },
            )
        }
    }

    /**
     * 解析裁剪页的返回结果：读取回传的 key 与裁剪结果。
     * 结果缺失或页面被取消时返回空 key 与 CropImage.CancelledResult，方便调用方跳过结果写回。
     */
    override fun parseResult(resultCode: Int, intent: Intent?)
            : Pair<String, CropImageView.CropResult> {
        val key = intent?.getStringExtra("key") ?: ""
        val result = intent?.parcelable<CropImage.ActivityResult>(CropImage.CROP_IMAGE_EXTRA_RESULT)
        // 取消或结果不可解析时统一落到取消结果，避免调用方把取消当成成功结果处理
        return if (result == null || resultCode == Activity.RESULT_CANCELED) {
            Pair("", CropImage.CancelledResult)
        } else {
            Pair(key, result)
        }
    }

}