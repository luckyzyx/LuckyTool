package com.luckyzyx.luckytool.hook.scopes.cloudservice

import android.content.Context
import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.kavaref.extension.classOf
import com.highcapable.yukihookapi.extension.kavaref.hookAll
import com.highcapable.yukihookapi.extension.kavaref.toClass
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.highcapable.yukihookapi.hook.log.YLog
import com.luckyzyx.luckytool.utils.DexkitUtils.checkDataList
import org.luckypray.dexkit.DexKitBridge

/**
 * 解除云服务的网络类型限制。
 *
 * 云备份/恢复流程只允许在特定网络类型下执行；这里定位 NetworkUtil 中返回网络类型的类，
 * 把所有无参返回 Int 的方法结果从 1（移动网络）映射为 2，使移动网络也被视为可用。
 *
 * @property dexKitBridge 仅在 [onHook] 执行期间有效的 DexKit 桥，用于定位网络类型工具类
 */
class RemoveNetworkRestriction(val dexKitBridge: DexKitBridge) : YukiBaseHooker() {

    /** 定位 NetworkUtil 并把返回 1 的网络类型统一改写为 2 */
    override fun onHook() {
        //Source BackUpActivity / BackupRestoreHelper -> backup_currently_mobile
        //Source BackupRestoreCheckerUtils -> check -> ? 2 : 0
        //Source RestoreCheck / WifiCheck -> check -> BackupRestoreCode -> NO_WIFI / SUCCESS
        //Source NetworkUtil -> 2 == ?() -> getSystemService -> connectivity
        //Search Const.Callback.NetworkState.NetworkType.NETWORK_MOBILE -> ? 1 : 0 -> Method
        dexKitBridge.findClass {
            matcher {
                methods {
                    add {
                        paramCount(0)
                        returnType(classOf<Int>())
                        usingStrings("connectivity")
                        usingNumbers(0, 1, 2)
                    }
                    add {
                        paramTypes(classOf<Int>())
                        returnType(classOf<Boolean>())
                    }
                    add {
                        paramTypes(classOf<Context>())
                        returnType(classOf<Boolean>())
                        usingStrings("NetworkUtil", "connectivity", "isMobileDataNetwork")
                    }
                    add {
                        paramTypes(classOf<Context>())
                        returnType(classOf<Boolean>())
                        usingStrings("NetworkUtil", "connectivity", "isNetworkConnected")
                    }
                }
            }
        }.apply {
            checkDataList("RemoveNetworkRestriction")
            //未命中时只记日志，不抛异常中断宿主
            singleOrNull()?.let { data ->
                data.name.toClass().resolve().apply {
                    //该类的所有无参 Int 方法都返回网络类型；把 1 映射为 2 后不再被判定为受限网络
                    method { emptyParameters();returnType = Int::class }.hookAll {
                        after { if (result<Int>() == 1) result = 2 }
                    }
                }
            } ?: YLog.error("RemoveNetworkRestriction -> 未找到网络类型类")
        }
    }
}