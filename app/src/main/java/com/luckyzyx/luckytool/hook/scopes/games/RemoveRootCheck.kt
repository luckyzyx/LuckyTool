package com.luckyzyx.luckytool.hook.scopes.games

import android.os.Bundle
import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.kavaref.extension.classOf
import com.highcapable.yukihookapi.extension.kavaref.hook
import com.highcapable.yukihookapi.extension.kavaref.toClass
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.luckyzyx.luckytool.utils.DexkitUtils.checkDataList
import org.luckypray.dexkit.DexKitBridge

/**
 * 移除游戏助手的 Root 环境检测结果，运行在 com.coloros.gamespaceui 进程。
 * 定位 COSASDKManager 返回 Bundle 的无参方法，在返回前把 Bundle 里的 isSafe 标记改为 0。
 * @param dexKitBridge 宿主 APK 的 DexKit 桥，仅在 [onHook] 内有效
 */
class RemoveRootCheck(val dexKitBridge: DexKitBridge) : YukiBaseHooker() {

    /** 按 COSASDKManager 字符串与字段结构定位目标类，拦截返回 Bundle 的无参方法并标记为安全。 */
    override fun onHook() {
        //Source COSASDKManager
        //Search getSupportCoolEx new Bundle -> Class
        //Search getFeature -> dynamic_feature_cool_ex
        //isSafe:null; -> isSafe:0
        val sdkManagerClass = dexKitBridge.findClass {
            matcher {
                fields {
//                    addForType(String::class.java)
                    addForType(classOf<Boolean>())
                    addForType(classOf<Int>())
                }
                methods {
//                    add { name = "clear"; paramCount(0) }
                    add { paramCount(0); returnType(classOf<Bundle>()) }
                }
                usingStrings("COSASDKManager")
            }
        }.checkDataList("RemoveRootCheck").singleOrNull() ?: return
        sdkManagerClass.name.toClass().resolve().apply {
            firstMethod {
                emptyParameters()
                returnType = Bundle::class
            }.hook {
                after {
                    //宿主在 Bundle 里写入 isSafe 判定结果，这里统一改为 0 表示安全
                    result<Bundle>()?.putInt("isSafe", 0)
                }
            }
        }
    }
}