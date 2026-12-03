package com.luckyzyx.luckytool.hook.scopes.phonemanager

import android.content.Context
import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.kavaref.extension.classOf
import com.highcapable.yukihookapi.extension.kavaref.hookAll
import com.highcapable.yukihookapi.extension.kavaref.toClass
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.luckyzyx.luckytool.utils.DexkitUtils.checkDataList
import org.luckypray.dexkit.DexKitBridge

class RemoveVirusRiskNotificationInPhoneManager(val dexKitBridge: DexKitBridge) : YukiBaseHooker() {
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
                    method { parameters(ArrayList::class) }.hookAll {
                        intercept()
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

            single().name.toClass().resolve().apply {
                method {
                    emptyParameters()
                    returnType = Void.TYPE
                }.hookAll {
                    intercept()
                }
            }
        }
    }
}