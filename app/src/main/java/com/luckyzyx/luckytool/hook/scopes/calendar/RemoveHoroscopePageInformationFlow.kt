package com.luckyzyx.luckytool.hook.scopes.calendar

import android.annotation.SuppressLint
import android.os.Bundle
import android.view.View
import android.view.ViewGroup
import android.webkit.WebView
import androidx.core.view.isVisible
import com.highcapable.betterandroid.ui.extension.view.removeSelf
import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.kavaref.extension.classOf
import com.highcapable.yukihookapi.extension.kavaref.hook
import com.highcapable.yukihookapi.extension.kavaref.toClass
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.luckyzyx.luckytool.utils.DexkitUtils.checkDataList
import org.luckypray.dexkit.DexKitBridge

class RemoveHoroscopePageInformationFlow(val dexKitBridge: DexKitBridge) : YukiBaseHooker() {
    @SuppressLint("DiscouragedApi")
    override fun onHook() {
        //Source HoroscopeFragment -> H5InterfaceHelper getHoroscopeUrl
        //类名随版本变（17.0.2 起被 R8 改成同包的 b），按「重写 onViewCreated(View, Bundle)」
        //加「日志标签仍是 HoroscopeFragment」定位
        dexKitBridge.findClass {
            matcher {
                methods {
                    add {
                        name("onViewCreated")
                        paramTypes(classOf<View>(), classOf<Bundle>())
                    }
                }
                usingStrings("HoroscopeFragment")
            }
        }.apply {
            checkDataList("HoroscopeFragment")
            singleOrNull()?.name?.toClass()?.resolve()?.firstMethod {
                name = "onViewCreated"
                parameterCount = 2
            }?.hook {
                after {
                    val viewGroup = firstArg().get<ViewGroup>() ?: return@after
                    val res = viewGroup.resources
                    viewGroup.findViewById<View>(
                        res.getIdentifier(
                            "web_title_layout", "id",
                            this@RemoveHoroscopePageInformationFlow.packageName
                        )
                    )?.removeSelf()
                    viewGroup.findViewById<WebView>(
                        res.getIdentifier(
                            "webView", "id",
                            this@RemoveHoroscopePageInformationFlow.packageName
                        )
                    )?.removeSelf()
                    viewGroup.findViewById<View>(
                        res.getIdentifier(
                            "fb_to_top", "id",
                            this@RemoveHoroscopePageInformationFlow.packageName
                        )
                    )?.removeSelf()
                    viewGroup.findViewById<View>(
                        res.getIdentifier(
                            "tv_source", "id",
                            this@RemoveHoroscopePageInformationFlow.packageName
                        )
                    )?.isVisible = true
                }
            }
        }
    }
}