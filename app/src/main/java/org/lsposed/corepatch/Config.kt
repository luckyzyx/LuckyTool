package org.lsposed.corepatch

import com.highcapable.yukihookapi.hook.log.YLog
import com.highcapable.yukihookapi.hook.xposed.preference.YukiHookPreferences

/**
 * 核心破解的开关配置表。
 *
 * 配置保存在模块偏好的 ModulePrefs 分组中，键名就是下方各常量的值；
 * 各 hooker 在 [org.lsposed.corepatch.hook.BaseHook.onHook] 执行前通过 [bind] 绑定当前进程的偏好对象，
 * 之后在运行期回调里用 `isXxxEnabled()` 读取。未绑定或读取失败时一律按关闭（false）处理。
 */
object Config {
    /** 跳过安装时的版本降级检查（允许安装版本号低于已安装版本的包）。 */
    const val BYPASS_DOWNGRADE = "downgrade"

    /** 跳过安装包 minSdkVersion 高于当前系统版本的检查。 */
    const val BYPASS_MIN_SDK = "bypass_min_sdk"

    /** 跳过 APK 签名与完整性校验。 */
    const val BYPASS_VERIFICATION = "bypass_verification"

    /** 跳过 Android 11+ 对 resources.arsc 未压缩/对齐的限制。 */
    const val BYPASS_RESOURCE_ARSC_RESTRICTIONS = "bypass_resource_arsc_restrictions"

    /** 跳过签名摘要比较，并在校验失败时回退到内置签名或已有签名。 */
    const val BYPASS_DIGEST = "bypass_digest"

    /** 跳过签名精确匹配检查。 */
    const val BYPASS_EXACT_SIGNATURE_MATCH = "bypass_exact_sig_match"

    /** 校验失败时优先使用设备上已安装包的签名。 */
    const val USE_PREVIOUS_SIGNATURES = "use_previous_signatures"

    /** 允许系统应用（含系统应用更新）使用隐藏 API。 */
    const val ALLOW_HIDDEN_APIS_FOR_SYSTEM_APPS = "allow_hidden_apis_for_system_apps"

    /** 跳过共享用户（sharedUserId）之间的签名一致性检查。 */
    const val BYPASS_SHARED_USER = "bypass_shared_user"

    /** 关闭安装/播放广告等场景下的验证代理。 */
    const val DISABLE_VERIFICATION_AGENT = "disable_verification_agent"

    /** 跳过安装时的 Android 开发者身份验证。 */
    const val DISABLE_DEVELOPER_VERIFICATION = "disable_developer_verification"

    /** 跳过 HyperOS 对通过 ADB 安装应用的检查。 */
    const val DISABLE_HYPEROS_ADB_INSTALL_RESTRICTIONS = "disable_hyperos_adb_install_restrictions"

    /** 跳过 Nothing 系统组件对安装和启动应用的拦截。 */
    const val BYPASS_BLOCK = "bypass_block"

    /** 启动时由 [printAllConfig] 打印的配置键列表；只覆盖常用开关，精确签名匹配与验证代理两项开关不在其中。 */
    private val allConfig = arrayOf(
        BYPASS_DOWNGRADE,
        BYPASS_MIN_SDK,
        BYPASS_VERIFICATION,
        BYPASS_RESOURCE_ARSC_RESTRICTIONS,
        BYPASS_DIGEST,
        USE_PREVIOUS_SIGNATURES,
        ALLOW_HIDDEN_APIS_FOR_SYSTEM_APPS,
        BYPASS_SHARED_USER,
        DISABLE_DEVELOPER_VERIFICATION,
        DISABLE_HYPEROS_ADB_INSTALL_RESTRICTIONS,
        BYPASS_BLOCK
    )

    //LuckyTool：配置统一存 ModulePrefs 组，键名即上方各常量的值，由 BaseHook 在 hook 前绑定
    /** 当前进程绑定的模块偏好对象；由 [bind] 在 hook 前写入，为 null 时所有开关按关闭处理。 */
    @Volatile
    private var preferences: YukiHookPreferences? = null

    /** 绑定当前进程的配置来源，供后续所有开关读取使用。 */
    fun bind(preferences: YukiHookPreferences) {
        this.preferences = preferences
    }

    /** 将 [allConfig] 中各开关的当前值逐条写入日志，便于排查某次 hook 是否生效。 */
    fun printAllConfig() {
        allConfig.forEach {
            YLog.debug("$it: ${getBoolean(it)}")
        }
    }

    /** 读取指定键的布尔值；偏好未绑定或键不存在时返回 false。 */
    private fun getBoolean(key: String): Boolean {
        return preferences?.getBoolean(key, false) ?: false
    }

    /** 是否开启跳过版本降级检查。 */
    fun isBypassDowngradeEnabled(): Boolean {
        return getBoolean(BYPASS_DOWNGRADE)
    }

    /** 是否开启跳过最低 SDK 版本检查。 */
    fun isBypassMinSdkEnabled(): Boolean {
        return getBoolean(BYPASS_MIN_SDK)
    }

    /** 是否开启跳过签名与完整性校验。 */
    fun isBypassVerificationEnabled(): Boolean {
        return getBoolean(BYPASS_VERIFICATION)
    }

    /** 是否开启跳过 resources.arsc 的存储限制。 */
    fun isBypassResourceArscRestrictionsEnabled(): Boolean {
        return getBoolean(BYPASS_RESOURCE_ARSC_RESTRICTIONS)
    }

    /** 是否开启跳过签名摘要校验并在失败时使用兜底签名。 */
    fun isBypassDigestEnabled(): Boolean {
        return getBoolean(BYPASS_DIGEST)
    }

    /** 是否开启跳过签名精确匹配。 */
    fun isBypassExactSignatureMatch(): Boolean {
        return getBoolean(BYPASS_EXACT_SIGNATURE_MATCH)
    }

    /** 校验失败时是否优先使用已安装包的签名。 */
    fun isUsePreviousSignaturesEnabled(): Boolean {
        return getBoolean(USE_PREVIOUS_SIGNATURES)
    }

    /** 是否允许系统应用使用隐藏 API。 */
    fun isAllowHiddenApisForSystemAppsEnabled(): Boolean {
        return getBoolean(ALLOW_HIDDEN_APIS_FOR_SYSTEM_APPS)
    }

    /** 是否开启跳过共享用户的签名一致性检查。 */
    fun isBypassSharedUserEnabled(): Boolean {
        return getBoolean(BYPASS_SHARED_USER)
    }

    /** 是否开启关闭验证代理。 */
    fun isDisableVerificationAgentEnabled(): Boolean {
        return getBoolean(DISABLE_VERIFICATION_AGENT)
    }

    /** 是否开启跳过 Android 开发者身份验证。 */
    fun isDisableDeveloperVerificationEnabled(): Boolean {
        return getBoolean(DISABLE_DEVELOPER_VERIFICATION)
    }

    /** 是否开启跳过 HyperOS 的 ADB 安装限制。 */
    fun isDisableHyperOsAdbInstallRestrictionsEnabled(): Boolean {
        return getBoolean(DISABLE_HYPEROS_ADB_INSTALL_RESTRICTIONS)
    }

    /** 是否开启跳过 Nothing 系统组件的安装/启动拦截。 */
    fun isBypassBlockEnabled(): Boolean {
        return getBoolean(BYPASS_BLOCK)
    }
}