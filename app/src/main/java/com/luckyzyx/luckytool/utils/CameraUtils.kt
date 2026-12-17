package com.luckyzyx.luckytool.utils

import android.content.Context
import com.luckyzyx.luckytool.R
import com.luckyzyx.luckytool.data.CameraFilter

/**
 * 相机滤镜选项提供者。
 *
 * 把相机支持的滤镜 ID 与本地化名称组装成 [CameraFilter] 列表，供滤镜功能页展示与选择；
 * 列表顺序即页面展示顺序，ID 需要与宿主相机识别的滤镜键保持一致。
 */
object CameraUtils {

    /**
     * 获取拍照模式可用的滤镜列表（含大师、江文、大旅行家等 8 项）。
     *
     * @param context 用于读取本地化滤镜名称
     * @return 新的滤镜列表，调用方可直接修改
     */
    fun getCameraFilters(context: Context): ArrayList<CameraFilter> {
        context.apply {
            return ArrayList<CameraFilter>().apply {
                add(CameraFilter("master_filter", getString(R.string.camera_filter_master)))
                add(
                    CameraFilter(
                        "jiangwen_filter", getString(R.string.camera_filter_jiangwen)
                    )
                )
                add(
                    CameraFilter(
                        "grand_tour_filter", getString(R.string.camera_filter_grand_tour)
                    )
                )
                add(
                    CameraFilter(
                        "vignette_grain_filter",
                        getString(R.string.camera_filter_vignette_grain)
                    )
                )
                add(
                    CameraFilter(
                        "desert_filter", getString(R.string.camera_filter_desert)
                    )
                )
                add(
                    CameraFilter(
                        "tol_filter", getString(R.string.camera_filter_tol)
                    )
                )
                add(
                    CameraFilter(
                        "os15_zhi_gan_filter", getString(R.string.camera_filter_zhi_gan)
                    )
                )
                add(
                    CameraFilter(
                        "jzk_filter", getString(R.string.camera_filter_jzk)
                    )
                )
            }
        }
    }

    /**
     * 获取人像模式可用的滤镜列表（留色、人像光斑）。
     *
     * @param context 用于读取本地化滤镜名称
     */
    fun getPortraitCameraFilters(context: Context): ArrayList<CameraFilter> {
        context.apply {
            return ArrayList<CameraFilter>().apply {
                add(CameraFilter("retention", getString(R.string.camera_filter_retention)))
                add(
                    CameraFilter(
                        "bokeh_flare_portrait",
                        getString(R.string.camera_filter_bokeh_flare_portrait)
                    )
                )
            }
        }
    }

    /**
     * 获取视频模式可用的滤镜列表（色彩提取、留色、人像光斑）。
     *
     * @param context 用于读取本地化滤镜名称
     */
    fun getVideoCameraFilters(context: Context): ArrayList<CameraFilter> {
        context.apply {
            return ArrayList<CameraFilter>().apply {
                add(
                    CameraFilter(
                        "color_extraction",
                        getString(R.string.camera_filter_color_extraction)
                    )
                )
                add(CameraFilter("retention", getString(R.string.camera_filter_retention)))
                add(
                    CameraFilter(
                        "bokeh_flare_portrait",
                        getString(R.string.camera_filter_bokeh_flare_portrait)
                    )
                )
            }
        }
    }

}