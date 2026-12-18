package com.luckyzyx.luckytool.hook.scopes.settings

import android.view.View
import android.widget.TextView
import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.yukihookapi.extension.kavaref.intercept
import com.highcapable.yukihookapi.extension.kavaref.toClass
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.highcapable.yukihookapi.hook.log.YLog
import com.luckyzyx.luckytool.utils.ModulePrefs

/**
 * 隐藏应用详情页的"归档"按钮（settings 进程）
 *
 * 注意与《自动释放应用空间》（disable_app_archiving）不是同一功能：
 * 那个开关是闲置应用的一整套自动管理策略（撤销权限/删除临时文件/停止通知/归档），
 * 这个按钮只是手动归档单个应用。
 *
 * 原生实现（Source com.oplus.settings.feature.appmanager.AppInfoFeature）：
 * - isArchiveActionEnabled 判定当前应用能否归档，结果决定按钮可用性；
 * - updateAppArchiveAndRestoreButtonStatus 刷新 mRecoverButton（同一个 TextView 在
 *   "归档"与"恢复"之间切换）：未归档时按可用性 setEnabled，已归档时 setEnabled(true)。
 *
 * 本 hook 让归档判定恒为不可用，并在刷新后把按钮置为 GONE；已归档应用需要"恢复"入口，
 * 那一支原生会 setEnabled(true)，因此保留显示。
 *
 * 归档按钮占用的正是原来"打开"按钮的位置，而 performOpenButton 在开启 exp 归档界面时是"无条件"隐藏"打开"：
 * if (isExpArchiveUiEnabled() && mOpenButton != null) { setVisibility(GONE); return true; }
 * 所以只隐藏归档按钮并不会让"打开"自己回来，必须一并把这次隐藏改回按可否启动决定。
 *
 * performOpenButton 有多个重载：单参 (Intent) 只是转调，真正干活的是带 (Intent, AppButtonsPreferenceController)
 * 的双参重载，adaptor 直接调双参那个；只按方法名取第一个会命中没人调用的单参薄壳，hook 就形同失效。
 * 所以按参数个数把已知重载都挂上，哪个被调用都拦得住。
 */
object DisableAppArchiveButton : YukiBaseHooker() {

    /**
     * 监听功能开关后定位 AppInfoFeature，分别拦截归档可用性判定、按钮刷新与各个 performOpenButton 重载。
     */
    override fun onHook() {
        var isEnable = preferences(ModulePrefs).getBoolean("disable_app_archive_button", false)
        dataChannel.wait<Boolean>("disable_app_archive_button") {
            // 数据通道回调运行在通信线程，异常不能逃逸；失败时保留旧开关状态
            runCatching { isEnable = it }.onFailure {
                YLog.error("DisableAppArchiveButton -> 更新功能开关失败", it)
            }
        }

        //Source AppInfoFeature
        "com.oplus.settings.feature.appmanager.AppInfoFeature".toClass().resolve().apply {
            // 归档可用性判定：开关打开时始终判定为不可归档
            firstMethodOrNull { name = "isArchiveActionEnabled" }?.intercept {
                if (!isEnable) return@intercept proceed()
                //判定为不可归档：原生随后会把按钮 setEnabled(false)
                false
            }
            // 按钮状态刷新：开关打开时在原生刷新后隐藏未归档应用的归档按钮
            firstMethodOrNull { name = "updateAppArchiveAndRestoreButtonStatus" }?.intercept {
                if (!isEnable) return@intercept proceed()
                //先让原生刷新按钮文案与可用性
                val ret = proceed()
                // 取不到按钮字段时直接返回原生结果，不修改界面
                val button = firstFieldOrNull { name = "mRecoverButton" }?.of(instance)
                    ?.get<Any>() as? TextView ?: return@intercept ret
                //仅归档态（不可用）隐藏，保留已归档应用的"恢复"按钮
                if (!button.isEnabled) button.visibility = View.GONE
                ret
            }
            // 同时挂上双参与单参两个重载，避免只命中无人调用的单参薄壳
            val openButtonMethods = listOfNotNull(
                firstMethodOrNull { name = "performOpenButton"; parameters(condition = { it.size == 2 }) },
                firstMethodOrNull { name = "performOpenButton"; parameters(condition = { it.size == 1 }) },
            )
            openButtonMethods.forEach { method ->
                method.intercept {
                    if (!isEnable) return@intercept proceed()
                    //先让原生跑完，保留它对"打开"按钮可用性的判定
                    val ret = proceed()
                    if (ret == false) return@intercept ret
                    // 字段缺失时保留原生显隐结果
                    val openButton = firstFieldOrNull { name = "mOpenButton" }?.of(instance)
                        ?.get<Any>() as? TextView ?: return@intercept ret
                    //原生"开启归档界面就隐藏"改回"有启动意图才显示"
                    openButton.visibility = if (args.getOrNull(0) == null) View.GONE else View.VISIBLE
                    ret
                }
            }
        }
    }
}