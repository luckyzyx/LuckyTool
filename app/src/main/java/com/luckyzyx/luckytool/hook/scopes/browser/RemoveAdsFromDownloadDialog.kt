package com.luckyzyx.luckytool.hook.scopes.browser

import android.content.Context
import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.kavaref.extension.classOf
import com.highcapable.yukihookapi.extension.kavaref.intercept
import com.highcapable.yukihookapi.extension.kavaref.toClass
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.luckyzyx.luckytool.utils.DexkitUtils.checkDataList
import org.luckypray.dexkit.DexKitBridge

/**
 * 移除浏览器下载对话框中的卡片广告。
 *
 * 通过 DexKit 定位持有下载广告提供者相关字段并包含 DownloadCardAdProvider、createAdRequest
 * 等标识的方法，拦截后返回 null，使宿主不再发起广告请求。
 *
 * @property dexKitBridge 仅在 [onHook] 执行期间有效的 DexKit 桥，用于定位广告请求方法
 */
class RemoveAdsFromDownloadDialog(val dexKitBridge: DexKitBridge) : YukiBaseHooker() {

    /** 定位下载对话框的广告请求方法并拦截为返回 null */
    override fun onHook() {
        //Source DownloadCardAdProvider
        dexKitBridge.findClass {
            matcher {
                addFieldForType(classOf<Context>())
                addFieldForType(classOf<String>())
                addMethod {
                    paramTypes(classOf<Context>(), classOf<Int>())
                    returnType(Void.TYPE)
                }
                usingStrings("DownloadCardAdProvider", "createAdRequest", "appName", "posIds")
            }
        }.apply {
            checkDataList("RemoveAdsFromDownloadDialog class")
            findMethod {
                matcher {
                    usingStrings("DownloadCardAdProvider", "createAdRequest", "appName", "posIds")
                }
            }.apply {
                checkDataList("RemoveAdsFromDownloadDialog")
                //广告请求方法返回对象，返回 null 即视为无广告可展示
                singleOrNull()?.let { data ->
                    data.className.toClass().resolve().apply {
                        firstMethod {
                            name = data.methodName
                        }.intercept { null }
                    }
                }
            }
        }
    }
}