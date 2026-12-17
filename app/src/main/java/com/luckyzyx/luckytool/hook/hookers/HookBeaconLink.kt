package com.luckyzyx.luckytool.hook.hookers

import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.luckyzyx.luckytool.hook.scopes.beaconlink.RemoveBeaconLinkTimeLimit
import com.luckyzyx.luckytool.utils.DexkitUtils
import com.luckyzyx.luckytool.utils.ModulePrefs
import com.luckyzyx.luckytool.utils.getOSVersionCode

/**
 * 无网畅聊（beaconlink）相关进程的装载入口。
 * 开启移除时间限制开关且 oplus OS 版本不低于 33 时，在 DexKit 桥内加载
 * RemoveBeaconLinkTimeLimit 改写宿主的时间限制逻辑。
 */
object HookBeaconLink : YukiBaseHooker() {
    /** 读取版本与开关，在 DexKit 桥内按需加载移除无网畅聊时间限制的 hooker */
    override fun onHook() {
        val osCode = getOSVersionCode

        DexkitUtils.create(appInfo.sourceDir) { dexKitBridge ->

            //移除无网畅聊时间限制
            if (preferences(ModulePrefs).getBoolean("remove_beacon_link_time_limit", false)) {
                //版本门槛：仅 osCode 33 及以上加载，其他版本不安装 hook
                if (osCode >= 33) loadHooker(RemoveBeaconLinkTimeLimit(dexKitBridge))
            }

        }

    }
}