package com.luckyzyx.luckytool.hook.scopes.uiengine

import com.drake.net.Get
import com.drake.net.okhttp.trustSSLCertificate
import com.drake.net.utils.scopeNet
import com.highcapable.kavaref.KavaRef.Companion.asResolver
import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.yukihookapi.extension.kavaref.hook
import com.highcapable.yukihookapi.extension.kavaref.toClass
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.highcapable.yukihookapi.hook.log.YLog
import com.luckyzyx.luckytool.utils.ModulePrefs
import java.io.File

/**
 * 让 AOD 文本组件显示随机句子（SystemUI 进程）。
 *
 * 支持两种来源：本地文件的逐行文本（mode=1）与远程接口返回的整段文本（mode=2）。
 * 在 AodRootLayout 构造前预加载文本缓存，再在 getCustomView 回调中把 AodTextView
 * 的 setText 方法替换成缓存里的内容。定位依赖缺失时只记日志并保留宿主原文案。
 */
object EnableRandomTextOnAod : YukiBaseHooker() {

    /** 日志前缀。 */
    private const val TAG = "EnableRandomTextOnAod"

    /** 读取随机文本来源配置并在宿主构造视图与生成视图描述时注入替换文本。 */
    override fun onHook() {
        val mode = preferences(ModulePrefs).getString("set_random_text_display_mode", "0")

        val customFile = preferences(ModulePrefs).getString("custom_random_text_file", "")
        val customApi = preferences(ModulePrefs).getString("custom_random_text_api", "")

        // 本地文件逐行文本缓存与远程整段文本缓存：onHook 期间只加载一次，后续回调共享
        val yiyanTextArrayCache = ArrayList<String>()
        var yiyanTextCache = ""

        //Source AodRootLayout
        "com.oplus.aodimpl.AodRootLayout".toClass().resolve().apply {
            firstConstructor { parameterCount = 2 }.hook {
                before {
                    when (mode) {
                        // 本地文件模式：首次构造时读取全部行，文件缺失或读取失败则走宿主原文案
                        "1" -> {
                            if (yiyanTextArrayCache.isEmpty()) {
                                if (customFile.isBlank()) return@before
                                val file = File(customFile)
                                if (file.exists().not()) return@before
                                val lines = runCatching { file.readLines() }
                                    .onFailure { YLog.warn("$TAG 读取随机文本文件失败: $customFile, ${it.message}") }
                                    .getOrNull() ?: return@before
                                yiyanTextArrayCache.addAll(lines)
                            }
                        }

                        // 远程接口模式：仅接受 http/https 地址，请求异常由 catch 吞掉并保留旧缓存
                        "2" -> {
                            if (customApi.isBlank()) return@before
                            if ((customApi.startsWith("http://") || customApi.startsWith("https://")).not()) return@before
                            scopeNet {
                                val text = Get<String>(customApi) {
                                    setClient {
                                        trustSSLCertificate()
                                    }
                                }.await()
                                if (text.isNotBlank()) yiyanTextCache = text
                            }.catch {
                                YLog.warn("$TAG 拉取随机文本接口失败: $customApi, ${it.message}")
                            }
                        }
                    }
                }
            }
            firstMethod { name = "getCustomView" }.hook {
                before {
                    val viewBean = firstArg().get() ?: return@before
                    val mViewType =
                        viewBean.asResolver().firstMethodOrNull { name = "getViewType" }?.invoke<String>()
                    if (mViewType != "AodTextView") return@before

                    val mMethodBeanList =
                        viewBean.asResolver().firstFieldOrNull { name = "mMethodBeanList" }
                            ?.get<List<Any>>() ?: listOf()
                    // 在方法描述列表里找出「文本属性 → setText」这一项，其他属性不处理
                    val textMethod = mMethodBeanList.find {
                        val getXmlAttribute =
                            it.asResolver().firstMethodOrNull { name = "getXmlAttribute" }
                        val getMethodName =
                            it.asResolver().firstMethodOrNull { name = "getMethodName" }
                        getXmlAttribute != null && getMethodName != null &&
                            getXmlAttribute.invoke<String>() == "text" &&
                            getMethodName.invoke<String>() == "setText"
                    }
                    if (textMethod != null) {

                        when (mode) {
                            // 本地模式：每次渲染从缓存随机取一句写回 XML 默认值与运行时文本
                            "1" -> {
                                if (yiyanTextArrayCache.isNotEmpty()) {
                                    val setXmlValue =
                                        textMethod.asResolver().firstMethodOrNull { name = "setXmlValue" }
                                    if (setXmlValue == null) {
                                        YLog.debug("$TAG AodTextView setXmlValue not found")
                                    } else setXmlValue.invoke(yiyanTextArrayCache.random())
                                    val setValue =
                                        textMethod.asResolver().firstMethodOrNull { name = "setValue" }
                                    if (setValue == null) {
                                        YLog.debug("$TAG AodTextView setValue not found")
                                    } else setValue.invoke(yiyanTextArrayCache.random())
                                }
                            }

                            // 远程模式：缓存非空时把整段文本同时写回 XML 默认值与运行时文本
                            "2" -> if (yiyanTextCache.isNotBlank()) {
                                val setXmlValue =
                                    textMethod.asResolver().firstMethodOrNull { name = "setXmlValue" }
                                if (setXmlValue == null) {
                                    YLog.debug("$TAG AodTextView setXmlValue not found")
                                } else setXmlValue.invoke(yiyanTextCache)
                                val setValue =
                                    textMethod.asResolver().firstMethodOrNull { name = "setValue" }
                                if (setValue == null) {
                                    YLog.debug("$TAG AodTextView setValue not found")
                                } else setValue.invoke(yiyanTextCache)
                            }
                        }
                    }
                }
            }
        }
    }
}