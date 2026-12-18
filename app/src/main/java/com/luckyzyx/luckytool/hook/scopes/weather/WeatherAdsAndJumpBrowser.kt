package com.luckyzyx.luckytool.hook.scopes.weather

import android.app.PendingIntent
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import androidx.core.net.toUri
import com.highcapable.kavaref.KavaRef.Companion.asResolver
import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.kavaref.extension.classOf
import com.highcapable.kavaref.resolver.MethodResolver
import com.highcapable.yukihookapi.extension.kavaref.hook
import com.highcapable.yukihookapi.extension.kavaref.hookAll
import com.highcapable.yukihookapi.extension.kavaref.intercept
import com.highcapable.yukihookapi.extension.kavaref.toClass
import com.highcapable.yukihookapi.extension.kavaref.toClassOrNull
import com.highcapable.yukihookapi.hook.core.YukiHookCreator
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.highcapable.yukihookapi.hook.log.YLog
import com.luckyzyx.luckytool.data.AppVerInfo
import com.luckyzyx.luckytool.utils.DexkitUtils.checkDataList
import com.luckyzyx.luckytool.utils.ModulePrefs
import org.luckypray.dexkit.DexKitBridge
import org.luckypray.dexkit.query.enums.StringMatchType

/**
 * 天气 App 的去广告与禁用跳转浏览器 hook（天气进程）。
 *
 * 按天气版本拆成两套实现：C13 及以上走 HookWeatherAdsAndJump，按类名/方法名拦截；
 * 更早版本走 HookWeatherAdsAndJumpC12，通过 DexKit 定位混淆后的类与方法。
 * 去广告会改写天气链接参数并把广告开关方法强制返回 false；禁用跳转则把 URL
 * 交给外部浏览器打开并吞掉宿主的跳转结果，避免进入内置 WebView。
 */
class WeatherAdsAndJumpBrowser(
    private val appVer: AppVerInfo?, val dexKitBridge: DexKitBridge
) : YukiBaseHooker() {

    /** 与版本无关的天气链接、Intent 与浏览器跳转辅助方法。 */
    companion object {
        /** 日志前缀。 */
        private const val TAG = "WeatherAdsAndJumpBrowser"

        /** 构造指定浏览器包的天气详情页 Intent，携带统计参数与原始 URL。 */
        private fun getWeatherIntent(
            action: String, browser: Int, url: String, statisticsTag: String
        ): Intent {
            return Intent("com.heytap.browser.action.DETAIL_PAGE").apply {
                if (action.isNotBlank()) setAction(action)
                addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP)
//                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NEW_DOCUMENT)
                data = url.toUri()
                when (browser) {
                    1 -> setPackage("com.android.browser")
                    2 -> setPackage("com.heytap.browser")
                    3 -> setPackage("com.coloros.browser")
                }
                putExtra("clickTime", System.currentTimeMillis())
                putExtra("clickType", "weather")
                putExtra("intent_params_url", url)
                putExtra("intent_params_isFirst", true)
                putExtra("intent_params_statistics", statisticsTag)
            }
        }

        /**
         * 用系统 Intent 在指定浏览器中打开天气链接。
         *
         * 先试 DETAIL_PAGE 专用 action，失败后换成通用 ACTION_VIEW；仍找不到浏览器时
         * 按 browser 序号逐个降级，序号降到 0 后不再递归，避免无限重试。
         */
        fun startWebActivity(browser: Int, context: Context, url: String, statisticsTag: String) {
            //Source BrowserCommonUtils -> startWeatherWebActivity
//            clazz.method { paramCount = 5 }.get().call(context, url, true, statisticsTag, true)
            var intent = getWeatherIntent("", browser, url, statisticsTag)
            try {
                context.startActivity(intent)
                return
            } catch (_: Throwable) {
                intent = getWeatherIntent(Intent.ACTION_VIEW, browser, url, statisticsTag)
                try {
                    context.startActivity(intent)
                } catch (_: ActivityNotFoundException) {
                    // browser=0 时已是不指定包的通用 Intent，再降级只会无限递归
                    if (browser > 0) startWebActivity(browser - 1, context, url, statisticsTag)
                    else YLog.warn("$TAG 没有可用的浏览器打开链接")
                }
                return
            }
        }

        /** 调用宿主 BrowserCommonUtils 中 5 参数的 startWeatherWebActivity 打开链接。 */
        fun startWebActivity(
            clazz: Class<*>, context: Context, url: String, statisticsTag: String
        ) {
            //Source BrowserCommonUtils -> startWeatherWebActivity
            val method = clazz.resolve().firstMethodOrNull { parameterCount = 5 }
            if (method == null) {
                YLog.warn("$TAG startWeatherWebActivity not found in ${clazz.name}")
                return
            }
            method.invoke(context, url, true, statisticsTag, true)
        }

        /** 把天气链接中的 fromWeatherApp/infoEnable 统一改成 false，补齐缺失的 infoEnable 参数。 */
        fun formatWeatherUrl(url: String): String {
            if (url.isBlank()) return url
            var cacheUrl = url
            if (cacheUrl.contains("fromWeatherApp=true")) cacheUrl = cacheUrl.replace(
                "fromWeatherApp=true", "fromWeatherApp=false"
            )
            if (cacheUrl.contains("infoEnable=true")) cacheUrl = cacheUrl.replace(
                "infoEnable=true", "infoEnable=false"
            )
            if (cacheUrl.contains("infoEnable").not()) {
                if (cacheUrl.lastOrNull() != '&') cacheUrl += "&"
                cacheUrl += "infoEnable=false"
            }
//            YLog.debug("url -> $cacheUrl")
            return cacheUrl
        }
    }

    /** 按天气版本号选择按名拦截或 DexKit 结构拦截实现。 */
    override fun onHook() {
        val isNew = appVer?.versionCode?.let { it >= 13000000 } ?: return
        if (isNew) loadHooker(HookWeatherAdsAndJump)
        else loadHooker(HookWeatherAdsAndJumpC12(dexKitBridge))
    }

    /**
     * C13 及以上天气版本的按名拦截实现。
     *
     * 对广告开关、本地跳转工具、通知项、二级页工具与提醒服务逐类安装 hook，
     * 依赖类可选；缺失时由宿主保持原行为。
     */
    object HookWeatherAdsAndJump : YukiBaseHooker() {

        /** 天气数据包装类全名，NoticeItem 中按字段类型反查该对象 */
        private const val weatherWrapper = "com.oplus.weather.main.model.WeatherWrapper"
//        private const val BrowserCommonUtils = "com.oplus.weather.plugin.webview.BrowserCommonUtils"

        /** 读取去广告与禁用跳转开关并安装各宿主 hook。 */
        override fun onHook() {
            val removeAds =
                preferences(ModulePrefs).getBoolean("remove_weather_some_page_bottom_ads", false)
            val disableJump = preferences(ModulePrefs).getBoolean("disable_weather_jump_browser", false)
            if (!removeAds && !disableJump) return

            //Source OPPOFeedAdManager switchesPopularRecommended
            "com.oplus.weather.ad.OPPOFeedAdManager".toClassOrNull()?.resolve()?.apply {
                // 广告开关方法按版本可选，缺失只记日志并保留宿主判断
                firstMethodOrNull { name = "hasOpenPopularRecommended" }
                    ?.intercept { if (removeAds) false else proceed() }
                    ?: YLog.warn("$TAG OPPOFeedAdManager.hasOpenPopularRecommended not found")
                firstMethodOrNull { name = "hasOpenAdSdkShowBannerFromNetwork" }
                    ?.intercept { if (removeAds) false else proceed() }
                    ?: YLog.warn("$TAG OPPOFeedAdManager.hasOpenAdSdkShowBannerFromNetwork not found")
            }

            //Source AppFeatureUtils
            "com.oplus.weather.utils.AppFeatureUtils".toClassOrNull()?.resolve()?.apply {
                firstMethodOrNull { name = "isSupportOplusAd" }
                    ?.intercept { if (removeAds) false else proceed() }
                    ?: YLog.warn("$TAG AppFeatureUtils.isSupportOplusAd not found")
            }

            //Source LocalUtils
            "com.oplus.weather.utils.LocalUtils".toClass().resolve().apply {
                // 跳转入口的类名随版本变化，按方法名关键词批量拦截
                method { name { it.contains("jumpToBrowser") } }.hookAll {
                    hookBefore(removeAds, disableJump)
                }
                method { name = "startBrowserForUrl" }.hookAll {
                    hookBefore(removeAds, disableJump)
                }
                firstMethodOrNull { name = "isBrowserSupportJump" }?.intercept { false }
                firstMethodOrNull { name = "getH5StringBuffer" }?.hook {
                    after {
                        val stringBuffer = result<StringBuffer>() ?: return@after
                        val url = formatWeatherUrl(stringBuffer.toString())
                        result = StringBuffer(url)
                    }
                } ?: YLog.warn("$TAG LocalUtils.getH5StringBuffer not found")
            }

            //Source NoticeItem C14
            "com.oplus.weather.main.view.itemview.NoticeItem".toClassOrNull()?.resolve()?.apply {
                firstMethodOrNull { name = "showRainfallPanel" }?.hook {
                    before {
                        if (!disableJump) return@before
                        val wrapper =
                            firstFieldOrNull { type = weatherWrapper }?.of(instance)?.get()
                                ?: return@before
                        val setRainFallAdLink =
                            wrapper.asResolver().firstMethodOrNull { name = "setRainFallAdLink" }
                        if (setRainFallAdLink == null) {
                            YLog.debug("$TAG WeatherWrapper.setRainFallAdLink not found")
                        } else setRainFallAdLink.invoke("")
                    }
                } ?: YLog.warn("$TAG NoticeItem.showRainfallPanel not found")
                firstMethodOrNull { name = "showWarnWeatherPanel" }?.hook {
                    before {
                        if (!disableJump) return@before
                        val warnInfo = lastArg().get() ?: return@before
                        val addLink = warnInfo.asResolver().firstFieldOrNull { name = "addLink" }
                        if (addLink == null) {
                            YLog.debug("$TAG warnInfo.addLink not found")
                        } else addLink.set("")
                    }
                } ?: YLog.warn("$TAG NoticeItem.showWarnWeatherPanel not found")
            }

            //Source SecondaryPageUtil
            "com.oplus.weather.utils.SecondaryPageUtil".toClassOrNull()?.resolve()?.apply {
                firstMethod { name = "newLink" }.hook {
                    after {
                        if (removeAds) result = formatWeatherUrl(
                            result<String>() ?: return@after
                        )
                    }
                }
                method {
                    name { it.startsWith("jump") && it.contains("Browser") }
                    parameters { it.contains(classOf<String>()) && it.contains(classOf<Boolean>()) }
                    returnType { it == classOf<Intent>() || it == classOf<Any>() }
                }.hookAll {
                    after {
                        val intent = result<Intent>() ?: return@after
                        intent.data = formatWeatherUrl(intent.data.toString()).toUri()
                    }
                }
            }

            //Source RainReminder -> Channel com.oplus.weather.service.rain
            "com.oplus.weather.service.service.RainReminder".toClass().resolve().apply {
                firstMethod { name = "createIntentOpenWeatherMainActivity" }.hook {
                    before {
                        if (disableJump) lastArg().set("")
                    }
                }
            }
            //Source WarnReminder -> Channel oppo.oplus.weather.warnWeather
            "com.oplus.weather.service.service.WarnReminder".toClass().resolve().apply {
                firstMethod { name = "getWarnWeatherIntent" }.hook {
                    before {
                        if (disableJump) lastArg().set("")
                    }
                }
            }
            //Source MorningReminder -> Channel oppo.oplus.weather.morningWeather C13.1
            "com.oplus.weather.morning.MorningReminder".toClassOrNull()?.resolve()?.apply {
                firstMethod {
                    parameters(weatherWrapper, Context::class)
                    returnType(PendingIntent::class)
                }.hook {
                    before {
                        if (disableJump) result = null
                    }
                }
            }
        }

        /**
         * 拦截宿主跳转浏览器的方法：按开关改写链接参数，或用外部浏览器打开后吞掉宿主返回。
         *
         * 运行期从参数里按类型找 Context、Int（浏览器序号）与两个 String（URL、统计 tag），
         * 任一必需参数缺失时直接放行原实现，避免越界取值抛异常。
         */
        private fun YukiHookCreator.ClassicMemberHooker.hookBefore(
            removeAds: Boolean, disableJump: Boolean
        ) {
            before {
                val context = (args.find { it is Context } ?: return@before) as Context
                val typeIndex = args.indexOfFirst { it is Int }
                val type = if (typeIndex < 0) 0 else arg(typeIndex).get<Int>() ?: 0

//                var url = arg(2).get<String>() ?: ""
//                val statisticsTag = arg(3).get<String>() ?: ""
                val urlIndex = args.indexOfFirst {
                    it is String && (it.contains("http") || it.contains("://"))
                }
                if (urlIndex < 0) return@before
                val url = arg(urlIndex).get<String>() ?: ""
                val tagIndex = args.indexOfFirst {
                    it is String && (!it.contains("http") && !it.contains("://"))
                }
                val statisticsTag = if (tagIndex < 0) "" else arg(tagIndex).get<String>() ?: ""

                //CCTV 走专用 scheme，不能被改写或替换
                if (url.startsWith("heytapbrowser://")) return@before

                if (removeAds) arg(urlIndex).set(formatWeatherUrl(url))
                if (disableJump) {
                    val newUrl = arg(urlIndex).get<String>() ?: ""
                    // 外部浏览器拉起失败不影响宿主原跳转，异常只记日志
                    runCatching { startWebActivity(type, context, newUrl, statisticsTag) }
                        .onFailure { YLog.warn("$TAG startWebActivity failed: ${it.message}") }
                    result = null
                }
            }
        }
    }

    /**
     * C13 以下天气版本的 DexKit 定位实现。
     *
     * 宿主类名与方法已被混淆，先按字段类型、方法签名与字符串常量定位 OppoUtils 与
     * BrowserCommonUtils，再对定位到的类安装去广告与禁用跳转 hook。
     */
    class HookWeatherAdsAndJumpC12(val dexKitBridge: DexKitBridge) : YukiBaseHooker() {

        /** onHook 中提前解析好的 BrowserCommonUtils 5 参数跳转方法，运行期回调只复用该句柄 */
        private var startWebViewMethod: MethodResolver<*>? = null

        /** 通过 DexKit 查询混淆类并安装对应的重写与跳转拦截。 */
        override fun onHook() {
            val removeAds =
                preferences(ModulePrefs).getBoolean("remove_weather_some_page_bottom_ads", false)
            val disableJump =
                preferences(ModulePrefs).getBoolean("disable_weather_jump_browser", false)
            if (!removeAds && !disableJump) return

            //Source OppoUtils
            dexKitBridge.findClass {
                matcher {
                    fields {
                        addForType(classOf<Boolean>())
                        addForType("java.util.regex.Pattern")
                    }
                    methods {
                        add {
                            paramTypes(
                                classOf<Int>(), classOf<Context>(),
                                classOf<String>(), classOf<String>(), classOf<Boolean>(),
                                classOf<Boolean>()
                            )
                            returnType(Void.TYPE)
                            usingStrings(
                                "OppoUtils", "frontCode", "infoEnable", "fromWeatherApp"
                            )
                        }
                        add {
                            paramTypes(
                                classOf<Context>(), classOf<Int>(),
                                classOf<String>(), classOf<String>(), classOf<Boolean>()
                            )
                            returnType(Void.TYPE)
                            usingStrings(
                                "com.heytap.browser",
                                "com.android.browser",
                                "com.coloros.browser"
                            )
                        }

                    }
                }
            }.apply {
                checkDataList("HookWeatherAdsAndJumpC12 OppoUtils")
                // 多结果时无法确定目标类，跳过本次拦截
                singleOrNull()?.name?.toClass()?.resolve()?.apply {
                    method {
                        parameters(
                            Int::class,
                            Context::class,
                            String::class,
                            String::class,
                            Boolean::class,
                            Boolean::class
                        )
                        returnType(Void.TYPE)
                    }.hookAll {
                        hookBefore(removeAds, disableJump)
                    }
                    method {
                        parameters(
                            Context::class, Int::class, String::class, String::class, Boolean::class
                        )
                        returnType(Void.TYPE)
                    }.hookAll {
                        hookBefore(removeAds, disableJump)
                    }
                }
            }
            dexKitBridge.findClass {
                matcher {
                    className("com.coloros.weather.plugin.webview", StringMatchType.StartsWith)
                }
            }.apply {
                // 包名前缀匹配可能命中多个类，必须传 onlyOne = false 避免误报多结果
                checkDataList("HookWeatherAdsAndJumpC12 BrowserCommonUtils class", onlyOne = false)
            }.findMethod {
                matcher {
                    paramCount(5)
                    returnType(Void.TYPE)
                    usingNumbers(536870912)
                    usingStrings(
                        "context",
                        "url",
                        "statisticsTag",
                        "intent_params_url",
                        "intent_params_isFirst",
                        "intent_params_statistics"
                    )
                }
            }.apply {
                checkDataList("HookWeatherAdsAndJumpC12 BrowserCommonUtils")
                val classData = singleOrNull()
                if (classData == null) {
                    YLog.warn("$TAG BrowserCommonUtils method not found, disable browser jump replacement")
                    return@apply
                }
                startWebViewMethod = classData.className.toClassOrNull()?.resolve()
                    ?.firstMethodOrNull { parameterCount = 5 }
                if (startWebViewMethod == null) {
                    YLog.warn("$TAG BrowserCommonUtils 5-param method not found, disable browser jump replacement")
                }
            }
        }

        /**
         * 拦截混淆后的宿主跳转方法：改写链接参数，或用提前解析好的宿主方法打开外部浏览器。
         *
         * 宿主方法缺失或调用失败时不吞掉原实现，让宿主继续走自己的跳转逻辑。
         */
        private fun YukiHookCreator.ClassicMemberHooker.hookBefore(
            removeAds: Boolean, disableJump: Boolean
        ) {
            before {
                val context = (args.find { it is Context } ?: return@before) as Context
//                val url = arg(2).get<String>() ?: ""
//                val statisticsTag = arg(3).get<String>() ?: ""

                val urlIndex = args.indexOfFirst {
                    it is String && (it.contains("http") || it.contains("://"))
                }
                if (urlIndex < 0) return@before
                val url = arg(urlIndex).get<String>() ?: ""
                val tagIndex = args.indexOfFirst {
                    it is String && (!it.contains("http") && !it.contains("://"))
                }
                val statisticsTag = if (tagIndex < 0) "" else arg(tagIndex).get<String>() ?: ""

                //CCTV 走专用 scheme，不能被改写或替换
                if (url.startsWith("heytapbrowser://")) return@before

                if (removeAds) arg(urlIndex).set(formatWeatherUrl(url))
                if (disableJump) {
                    val newUrl = arg(urlIndex).get<String>() ?: ""
                    val startMethod = startWebViewMethod ?: return@before
                    val opened = runCatching {
                        startMethod.invoke(context, newUrl, true, statisticsTag, true)
                    }.onFailure {
                        YLog.warn("$TAG startWeatherWebActivity failed: ${it.message}")
                    }.isSuccess
                    // 只有成功拉起外部浏览器才吞掉宿主跳转，失败时保留宿主原行为
                    if (opened) result = null
                }
            }
        }
    }
}