package com.luckyzyx.luckytool.hook.scopes.phonemanager

import android.content.Context
import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.kavaref.extension.classOf
import com.highcapable.yukihookapi.extension.kavaref.interceptAll
import com.highcapable.yukihookapi.extension.kavaref.toClass
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.luckyzyx.luckytool.utils.DexkitUtils.checkDataList
import org.luckypray.dexkit.DexKitBridge

/**
 * 手机管家「病毒扫描风险通知」的 hooker：拦截通知发送逻辑，不再弹出扫描结果通知。
 *
 * 按宿主版本分两条路径：
 * - 旧结构：扫描监听器自己发通知，入口是接收病毒列表（ArrayList 参数）的 notifyTheScanResult；
 * - c17.0.2 起：通知逻辑并进扫描服务类，病毒列表变成字段，改为拦截其零参的发送方法。
 */
class RemoveVirusRiskNotificationInPhoneManager(val dexKitBridge: DexKitBridge) : YukiBaseHooker() {

    /**
     * 先用旧结构特征定位 VirusScanNotifyListener 类，命中则拦截其接收 ArrayList 参数的方法；
     * 找不到时再按新结构定位带病毒列表字段的服务类，拦截其零参 void 发送方法。
     * 两条路径都只在 onHook 阶段解析，定位失败时静默跳过。
     */
    override fun onHook() {
        //旧结构：扫描监听器自己发通知，入口是带病毒列表参数的 notifyTheScanResult
        val listener = dexKitBridge.findClass {
            matcher {
                fields {
                    addForType(classOf<Context>())
                    addForType(classOf<String>())
                }
                methods {
                    add { paramTypes(classOf<ArrayList<*>>()) }
                    add { returnType(classOf<Int>()) }
                    add { returnType(classOf<String>()) }
                }
                usingStrings("VirusScanNotifyListener")
            }
        }

        if (listener.isNotEmpty()) {
            listener.checkDataList("VirusScanNotifyListener", onlyOne = false)

            listener.forEach { data ->
                data.name.toClass().resolve().apply {
                    method { parameters(ArrayList::class) }.interceptAll {
                        //返回 null 取代原实现，风险通知不会发出
                        null
                    }
                }
            }
            return
        }

        //c17.0.2 起通知逻辑并进扫描服务类，病毒列表变成字段，改拦它的无参发送方法
        dexKitBridge.findClass {
            matcher {
                fields {
                    addForType(classOf<Context>())
                    addForType(classOf<String>())
                    addForType(classOf<ArrayList<*>>())
                }
                methods {
                    add {
                        paramCount(0)
                        returnType(Void.TYPE)
                    }
                }
                usingStrings("VirusScanNotifyListener")
            }
        }.apply {
            checkDataList("VirusScanNotifyListener")

            singleOrNull()?.name?.let { className ->
                className.toClass().resolve().apply {
                    method {
                        emptyParameters()
                        returnType = Void.TYPE
                    }.interceptAll {
                        //返回 null 取代原实现，风险通知不会发出
                        null
                    }
                }
            }
        }
    }
}