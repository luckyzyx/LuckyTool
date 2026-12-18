package com.luckyzyx.luckytool.hook.scopes.ota

import android.content.Context
import android.content.DialogInterface
import android.view.Window
import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.kavaref.extension.classOf
import com.highcapable.yukihookapi.extension.kavaref.intercept
import com.highcapable.yukihookapi.extension.kavaref.toClass
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.highcapable.yukihookapi.hook.log.YLog
import com.luckyzyx.luckytool.utils.DexkitUtils.checkDataList
import com.luckyzyx.luckytool.utils.ModulePrefs
import org.luckypray.dexkit.DexKitBridge

/**
 * 去除 OTA 自动下载提示弹窗的 hooker。
 *
 * 开关开启时拦截 OTADialogHelper 中弹出「自动下载网络类型」选择框的方法，
 * 链式拦截返回 null 直接跳过弹窗创建。
 */
class HookOTADialogHelper(val dexKitBridge: DexKitBridge) : YukiBaseHooker() {

    /**
     * 读取「去除自动下载弹窗」开关，先用 DexKit 定位 OTADialogHelper 类；
     * 开关开启时再按 void 返回值与 auto_download_network_type 字符串定位弹窗方法并拦截。
     */
    override fun onHook() {
        //是否去除自动下载网络类型弹窗，默认关闭
        val autoDownload = preferences(ModulePrefs).getBoolean("remove_ota_auto_download_dialog", false)

        //Source OTADialogHelper
        val dialogHelper = dexKitBridge.findClass {
            matcher {
                addMethod { paramTypes(classOf<Window>()) }
                addMethod {
                    paramTypes(classOf<Context>(), classOf<DialogInterface.OnClickListener>())
                }
                usingStrings("OTADialogHelper", "auto_download_network_type")
            }
        }.apply {
            checkDataList("OTADialogHelper")
        }

        if (!autoDownload) return

        val dialogMethod = dialogHelper.findMethod {
            matcher {
                returnType(Void.TYPE)
                usingStrings("auto_download_network_type")
                //R.array.data_network_switch_array
            }
        }.apply {
            checkDataList("AutoDownloadDialog")
        }.singleOrNull() ?: return

        dialogMethod.className.toClass().resolve().apply {
            firstMethodOrNull {
                name = dialogMethod.methodName
                returnType = Void.TYPE
            }?.intercept { null }
                ?: YLog.error("HookOTADialogHelper: auto download dialog method not found")
        }
    }
}