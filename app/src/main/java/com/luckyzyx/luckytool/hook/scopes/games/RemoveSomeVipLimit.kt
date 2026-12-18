package com.luckyzyx.luckytool.hook.scopes.games

import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.yukihookapi.extension.kavaref.intercept
import com.highcapable.yukihookapi.extension.kavaref.toClass
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker

/**
 * 解除游戏助手部分会员功能的限制，运行在 com.coloros.gamespaceui 进程。
 * 分别拦截 VipInfoBean、VipAccelearateResponse、VIPStateBean 与 UserInfo 的会员状态读取方法，
 * 恒返回已开通/未过期/有资格的值，使网络加速、游戏变声等会员能力可用。
 */
object RemoveSomeVipLimit : YukiBaseHooker() {

    /** 逐组拦截四个宿主类的会员状态 getter，用固定返回值覆盖宿主的会员校验结果。 */
    override fun onHook() {
        //network_speed_vip -> oppo_acc

        //Source VipInfoBean -> VipInfosDTO
        //<string name="magic_voice_buy_vip_tip">开启游戏变声，尽享全部变声效果</string>
        "com.oplus.games.account.bean.VipInfoBean\$VipInfosDTO".toClass().resolve().apply {
            firstMethod { name = "getVip" }.intercept { true }
            firstMethod { name = "getExpiredVip" }.intercept { false }
            firstMethod { name = "getExpireTime" }.intercept { "2999-12-31" }
            firstMethod { name = "getSign" }.intercept { true }
        }
        //Source VipAccelearateResponse
        "com.oplus.games.account.bean.VipAccelearateResponse".toClass().resolve().apply {
            firstMethod { name = "getSuperBooster" }.intercept { true }
            firstMethod { name = "isSuperBooster" }.intercept { true }
        }
        //Source VIPStateBean
        "com.oplus.games.account.bean.VIPStateBean".toClass().resolve().apply {
            firstMethod { name = "getVipState" }.intercept { 5 }
            firstMethod { name = "getExpireTime" }.intercept { "2999-12-31" }
        }
        //Source UserInfo
        "com.coloros.gamespaceui.module.magicvoice.oplus.data.UserInfo".toClass().resolve().apply {
            firstMethod { name = "getExpireTime" }.intercept { "2999-12-31" }
            firstMethod { name = "getHasTrialQualifications" }.intercept { true }
            firstMethod { name = "getUserIdentity" }.intercept { 3 }
        }
    }
}