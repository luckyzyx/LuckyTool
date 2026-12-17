package com.luckyzyx.luckytool.hook.scopes.calendar

import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.yukihookapi.extension.kavaref.hook
import com.highcapable.yukihookapi.extension.kavaref.toClassOrNull
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.highcapable.yukihookapi.hook.log.YLog

/**
 * 移除日历节假日详情页的广告信息流。
 *
 * 拦截节假日 WebView 页面地址的构建方法，在返回前删除地址中的 &showAd=1 广告参数，
 * 使详情页按无广告模式加载。
 */
object RemoveHolidayPageInformationFlow : YukiBaseHooker() {

    /** 定位节假日地址构建方法，并在其返回后清理广告参数 */
    override fun onHook() {
        //Source SpecialHolidayWebViewDetailViewModel > V13.9.16
        //类在新版日历中可能不存在，用 toClassOrNull 跳过而不是中断安装
        "com.coloros.calendar.app.specialholiday.SpecialHolidayWebViewDetailViewModel".toClassOrNull()
            ?.resolve()?.apply {
                //方法缺失只影响当前 hook，记录日志后继续其他挂载
                firstMethodOrNull { name = "buildHolidayH5UrlInner" }?.hook {
                    after {
                        val res = result<String>() ?: return@after
                        //返回的 H5 地址去掉广告开关参数，页面不再加载信息流广告
                        result = formatCalendarUrl(res)
                    }
                } ?: YLog.debug("RemoveHolidayPageInformationFlow -> buildHolidayH5UrlInner 未找到")
            }
    }

    /**
     * 清理日历 H5 地址中的广告开关参数。
     *
     * @param url 宿主构建出的原始地址
     * @return 去除 &showAd=1 后的地址；地址为空或不含该参数时原样返回
     */
    private fun formatCalendarUrl(url: String): String {
        //空地址没有必要处理，直接返回避免产生无意义改动
        if (url.isBlank()) return url
        var cacheUrl = url
        //只移除广告开关参数，保留其余查询参数与路径不变
        if (cacheUrl.contains("&showAd=1")) cacheUrl = cacheUrl.replace(
            "&showAd=1", ""
        )
        return cacheUrl
    }
}