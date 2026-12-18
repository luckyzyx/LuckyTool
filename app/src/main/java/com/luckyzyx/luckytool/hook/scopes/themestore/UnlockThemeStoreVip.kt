package com.luckyzyx.luckytool.hook.scopes.themestore

import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.yukihookapi.extension.kavaref.intercept
import com.highcapable.yukihookapi.extension.kavaref.toClassOrNull
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.highcapable.yukihookapi.hook.log.YLog

/**
 * 解除主题商店的 VIP 权限限制（com.nearme.themespace 进程）。
 *
 * 逐个拦截主题会员信息、资源条目、商品、开屏广告与试用过期接收器的判定方法，
 * 让会员状态、可下载性与广告行为一律按「已开通会员」返回。各宿主类按版本可选，
 * 缺失或方法改名时只记日志并跳过当前项，不影响其余 DTO 的拦截。
 */
object UnlockThemeStoreVip : YukiBaseHooker() {

    /** 日志前缀，用于区分本 hooker 的定位失败记录。 */
    private const val TAG = "UnlockThemeStoreVip"

    /** 按宿主 DTO 逐个安装拦截；每个方法独立判空，缺失时记录日志后继续后面的宿主。 */
    override fun onHook() {
        //Source VipUserDto
        "com.oppo.cdo.card.theme.dto.vip.VipUserDto".toClassOrNull()?.resolve()?.apply {
            firstMethodOrNull { name = "getVipStatus" }?.intercept { 1 }
                ?: YLog.warn("$TAG VipUserDto.getVipStatus not found")
            firstMethodOrNull { name = "getVipDays" }?.intercept { 999 }
                ?: YLog.warn("$TAG VipUserDto.getVipDays not found")
        }

        //Source WeatherPageResponseDto
        "com.oppo.cdo.card.theme.dto.page.WeatherPageResponseDto".toClassOrNull()?.resolve()
            ?.apply {
                firstMethodOrNull { name = "getVipStatus" }?.intercept { 1 }
                    ?: YLog.warn("$TAG WeatherPageResponseDto.getVipStatus not found")
            }

        //Source ResourceItemDto
        "com.oppo.cdo.theme.domain.dto.response.ResourceItemDto".toClassOrNull()?.resolve()?.apply {
            firstMethodOrNull { name = "getIsVip" }?.intercept { 1 }
                ?: YLog.warn("$TAG ResourceItemDto.getIsVip not found")
            firstMethodOrNull { name = "getIsVipAvailable" }?.intercept { 1 }
                ?: YLog.warn("$TAG ResourceItemDto.getIsVipAvailable not found")
        }

        //Source PublishProductItemDto
        "com.oppo.cdo.theme.domain.dto.response.PublishProductItemDto".toClassOrNull()?.resolve()
            ?.apply {
                firstMethodOrNull { name = "getPrice" }?.intercept { 0.0 }
                    ?: YLog.warn("$TAG PublishProductItemDto.getPrice not found")
                firstMethodOrNull { name = "getIsVipAvailable" }?.intercept { 1 }
                    ?: YLog.warn("$TAG PublishProductItemDto.getIsVipAvailable not found")
            }

        //Source SplashDto
        "com.oppo.cdo.card.theme.dto.SplashDto".toClassOrNull()?.resolve()?.apply {
            firstMethodOrNull { name = "getAdData" }?.intercept { null }
                ?: YLog.warn("$TAG SplashDto.getAdData not found")
            firstMethodOrNull { name = "getShowTime" }?.intercept { 1 }
                ?: YLog.warn("$TAG SplashDto.getShowTime not found")
            firstMethodOrNull { name = "getIsSkip" }?.intercept { true }
                ?: YLog.warn("$TAG SplashDto.getIsSkip not found")
        }

        //Source ThemeTrialExpireReceiver
        "com.nearme.themespace.trial.ThemeTrialExpireReceiver".toClassOrNull()?.resolve()?.apply {
            firstMethodOrNull { name = "onReceive" }?.intercept { null }
                ?: YLog.warn("$TAG ThemeTrialExpireReceiver.onReceive not found")
        }
    }
}