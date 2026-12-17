package com.luckyzyx.luckytool.utils

import android.content.Context
import com.drake.net.NetConfig
import okhttp3.Authenticator
import okhttp3.Credentials
import java.net.InetSocketAddress
import java.net.Proxy

/**
 * App 内统一出网代理。
 *
 * 只作用于本应用自己的网络栈（drake-net 的 [NetConfig.okHttpClient]）：更新检测、安装包下载、
 * 捐赠名单拉取走同一条出口，改一处就全生效；宿主进程里的 hook 不受影响。
 *
 * 三种模式：跟随系统（OkHttp 默认的 ProxySelector，系统代理与 VPN 照旧）、直连（显式不用代理）、
 * 手动（拼一条 http/https 或 socks 代理）。手动模式的用户名密码用 Proxy-Authorization 应答 407 挑战，
 * 只对 http/https 代理有效——OkHttp 不支持 socks 代理的认证，socks 下填了账号也不会用上。
 */
object NetProxy {

    /** 日志 tag */
    private const val TAG = "NetProxy"

    /** 代理模式键：system / off / manual */
    const val KEY_MODE = "net_proxy_mode"
    /** 手动代理类型键：http / socks */
    const val KEY_TYPE = "net_proxy_type"
    /** 手动代理主机键 */
    const val KEY_HOST = "net_proxy_host"
    /** 手动代理端口键 */
    const val KEY_PORT = "net_proxy_port"
    /** 代理认证用户名键 */
    const val KEY_USER = "net_proxy_user"

    /** 代理密码：随 prefs 明文保存，不做额外加密 */
    const val KEY_PASSWORD = "net_proxy_password"

    /** 跟随系统：不覆盖 ProxySelector，系统代理与 VPN 都照旧生效 */
    const val MODE_SYSTEM = "system"

    /** 直连：显式关掉代理，系统里配了代理也不走 */
    const val MODE_OFF = "off"

    /** 手动：用类型 / 主机 / 端口拼一条代理 */
    const val MODE_MANUAL = "manual"

    /** 默认代理模式：跟随系统 */
    const val DEFAULT_MODE = MODE_SYSTEM

    /** http 与 https 目标共用同一个 HTTP 代理，https 走 CONNECT 隧道 */
    const val TYPE_HTTP = "http"

    /** socks 代理由 socket 层直连，只支持 socks5 */
    const val TYPE_SOCKS = "socks"

    /** 默认手动代理类型：HTTP 代理 */
    const val DEFAULT_TYPE = TYPE_HTTP

    /** 代理认证请求头名，用于判断 407 重试是否已带过凭据 */
    private const val HEADER_PROXY_AUTHORIZATION = "Proxy-Authorization"

    /**
     * 把当前设置应用到 App 的网络栈。
     *
     * 客户端从现有实例派生（newBuilder 复用连接池、分发器与拦截器），不会丢掉 Net 自己的配置。
     * Net 由 androidx-startup 在 ContentProvider 阶段初始化，早于 Application.onCreate，
     * 所以在启动流程里覆盖不会被重新初始化顶掉；改完代理设置再调一次即可生效。
     */
    fun apply(context: Context) {
        val base = runCatching { NetConfig.okHttpClient }.getOrNull()
        if (base == null) {
            LogUtils.w(TAG, "apply", "net client not initialized")
            return
        }
        val prefs = PrefState.of(context, SettingsPrefs)
        val mode = prefs.getString(KEY_MODE, DEFAULT_MODE)
        val manual = if (mode == MODE_MANUAL) manualProxy(prefs) else null
        if (mode == MODE_MANUAL && manual == null) {
            LogUtils.w(TAG, "apply", "manual proxy incomplete, fall back to system")
        }
        val proxy = when {
            mode == MODE_OFF -> Proxy.NO_PROXY
            manual != null -> manual
            // null 表示交回 OkHttp 默认的 ProxySelector
            else -> null
        }
        val authenticator = if (mode == MODE_MANUAL) credentials(prefs)?.let { (user, password) ->
            authenticator(user, password)
        } ?: Authenticator.NONE else Authenticator.NONE
        NetConfig.okHttpClient = base.newBuilder()
            .proxy(proxy)
            .proxyAuthenticator(authenticator)
            .build()
    }

    /**
     * 拼手动代理；主机或端口没填好就返回 null，由 [apply] 回落到跟随系统。
     *
     * 用 createUnresolved 建地址：主机名交给代理或 OkHttp 自己去解析，不在主线程查 DNS。
     */
    private fun manualProxy(prefs: PrefState): Proxy? {
        val host = prefs.getString(KEY_HOST, "")?.trim().orEmpty()
        val port = prefs.getString(KEY_PORT, "")?.trim()?.toIntOrNull() ?: return null
        if (host.isEmpty() || port !in 1..65535) return null
        val type = if (prefs.getString(KEY_TYPE, DEFAULT_TYPE) == TYPE_SOCKS) {
            Proxy.Type.SOCKS
        } else {
            Proxy.Type.HTTP
        }
        return runCatching { Proxy(type, InetSocketAddress.createUnresolved(host, port)) }.getOrNull()
    }

    /** 用户名与密码都填了才算要认证 */
    private fun credentials(prefs: PrefState): Pair<String, String>? {
        val user = prefs.getString(KEY_USER, "")?.trim().orEmpty()
        val password = prefs.getString(KEY_PASSWORD, "").orEmpty()
        return if (user.isEmpty() || password.isEmpty()) null else user to password
    }

    /**
     * 代理认证：407 挑战时补一次 Proxy-Authorization。
     *
     * 头已经带上还收到 407 说明账号不对，这时返回 null 结束重试，否则 OkHttp 会一直重放同一个请求。
     */
    private fun authenticator(user: String, password: String) = Authenticator { _, response ->
        if (response.request.header(HEADER_PROXY_AUTHORIZATION) != null) {
            null
        } else {
            response.request.newBuilder()
                .header(HEADER_PROXY_AUTHORIZATION, Credentials.basic(user, password))
                .build()
        }
    }
}