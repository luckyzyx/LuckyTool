package com.luckyzyx.luckytool.hook.scopes.settings

import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.yukihookapi.extension.kavaref.intercept
import com.highcapable.yukihookapi.extension.kavaref.toClass
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker

/**
 * 隐藏「设置 → 密码与安全 → 隐私密码」底部推荐中的「应用隐藏」条目，运行在系统设置主进程。
 *
 * 仅在 PrivacySettingsFragment.updateRecommendedPreference 执行期间将 mIsAppHiddenSupport
 * 临时置为 false 并于 finally 恢复为 true，避免影响关闭隐私密码时的提示文案等其他读取路径；
 * 独立于搜索索引 hooker，避免单一界面类变动影响设置搜索同步与恢复。
 */
object HideAppHideRecommendedInSettings : YukiBaseHooker() {

    /** 隐私密码设置页 Fragment 类名 */
    private const val PRIVACY_SETTINGS_FRAGMENT = "com.oplus.settings.privacy.PrivacySettingsFragment"

    /** PrivacySettingsFragment 控制应用隐藏支持状态的布尔字段名 */
    private const val FIELD_IS_APP_HIDDEN_SUPPORT = "mIsAppHiddenSupport"

    /** 过滤非主进程后挂载隐私密码底部推荐列表 hook。 */
    override fun onHook() {
        val process = runCatching { processName }.getOrNull().orEmpty()
        // PrivacySettingsFragment 只运行在设置主进程，跳过 :background 等后台子进程；取不到进程名时保守装载
        if (process.isNotEmpty() && process != packageName) return
        hookPrivacyRecommendedPreference()
    }

    /**
     * 拦截 PrivacySettingsFragment.updateRecommendedPreference，仅当原生支持应用隐藏时临时关闭标记。
     * 字段原本为 false 或读取为空时直接放行，避免无意义写回。
     */
    private fun hookPrivacyRecommendedPreference() {
        //Source PrivacySettingsFragment (C16)
        PRIVACY_SETTINGS_FRAGMENT.toClass().resolve().apply {
            val appHiddenSupportField = firstField { name = FIELD_IS_APP_HIDDEN_SUPPORT }
            firstMethod {
                name = "updateRecommendedPreference"
                emptyParameters()
            }.intercept {
                val boundField = appHiddenSupportField.copy().of(instance)
                if (boundField.get<Boolean>() != true) return@intercept proceed()
                boundField.set(false)
                try {
                    proceed()
                } finally {
                    boundField.set(true)
                }
            }
        }
    }
}