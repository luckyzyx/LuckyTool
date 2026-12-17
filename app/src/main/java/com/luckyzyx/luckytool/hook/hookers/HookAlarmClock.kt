package com.luckyzyx.luckytool.hook.hookers

import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.luckyzyx.luckytool.hook.scopes.alarmclock.AlarmClockWidget
import com.luckyzyx.luckytool.utils.DexkitUtils

/**
 * 闹钟进程（com.coloros.alarmclock）的装载入口。
 * 桌面时钟组件的红色时间样式需要按混淆结果定位宿主类，这里创建 DexKit 桥并交给
 * AlarmClockWidget 完成定位与拦截。
 */
object HookAlarmClock : YukiBaseHooker() {
    /** 创建 DexKit 桥并在桥有效期内加载桌面时钟组件 hooker；回调返回后桥即关闭 */
    override fun onHook() {

        DexkitUtils.create(appInfo.sourceDir) { dexKitBridge ->
            //桌面时钟组件红一
            loadHooker(AlarmClockWidget(dexKitBridge))
        }

    }
}