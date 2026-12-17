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

/**
 * 移除日历星座页的信息流内容。
 *
 * 定位星座页 HoroscopeFragment 的 onViewCreated，在页面视图创建完成后移除 WebView、
 * 顶部标题栏与回到顶部按钮，并显示来源栏，只保留原生内容区域。
 *
 * @property dexKitBridge 仅在 [onHook] 执行期间有效的 DexKit 桥，用于定位星座页 Fragment
 */
class RemoveHoroscopePageInformationFlow(val dexKitBridge: DexKitBridge) : YukiBaseHooker() {

    /** 定位星座页 Fragment 并在 onViewCreated 之后清理信息流相关视图 */
    //通过资源名动态获取宿主布局中的视图 id，Lint 会提示不推荐，这里按需抑制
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
                    //第一个参数不是 ViewGroup 时无法查找子视图，安全跳过
                    val viewGroup = firstArg().get<ViewGroup>() ?: return@after
                    val res = viewGroup.resources
                    //移除顶部标题栏、广告 WebView 与回到顶部按钮，只留下原生内容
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
                    //来源栏原本被信息流遮挡，清理后显示出来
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