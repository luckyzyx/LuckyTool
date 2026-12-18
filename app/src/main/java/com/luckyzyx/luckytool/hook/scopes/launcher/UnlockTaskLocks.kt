package com.luckyzyx.luckytool.hook.scopes.launcher

import android.content.Context
import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.kavaref.extension.VariousClass
import com.highcapable.kavaref.extension.classOf
import com.highcapable.yukihookapi.extension.kavaref.hook
import com.highcapable.yukihookapi.extension.kavaref.toClass
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.highcapable.yukihookapi.hook.log.YLog
import com.luckyzyx.luckytool.utils.A14
import com.luckyzyx.luckytool.utils.DexkitUtils.checkDataList
import com.luckyzyx.luckytool.utils.SDK
import org.luckypray.dexkit.DexKitBridge

/**
 * 解除最近任务中单个应用允许加锁数量上限。
 * 在桌面进程加载：Android 14 之前直接拦截锁管理类构造后把 mLockAppLimit 设为 999；
 * Android 14 起用 DexKit 定位实现接口的类及其限制字段，在初始化与更新限制后把字段设为 999。
 *
 * @param dexKitBridge 仅在 onHook 内使用的 DexKit 桥，由调用方在桥的生命周期内创建
 */
class UnlockTaskLocks(val dexKitBridge: DexKitBridge) : YukiBaseHooker() {
    /** 按系统版本选择反射字段或 DexKit 结构定位两条实现，并把加锁上限改为 999。 */
    override fun onHook() {
        if (SDK < A14) {
            //Source ColorLockManager OplusLockManager (C13及以下)
            VariousClass(
                "com.coloros.quickstep.applock.ColorLockManager",
                "com.oplus.quickstep.applock.OplusLockManager"
            ).toClass().resolve().apply {
                firstConstructor { parameters(Context::class) }.hook {
                    after {
                        firstFieldOrNull { name = "mLockAppLimit" }?.of(instance)?.set(999)
                            ?: YLog.debug("UnlockTaskLocks -> 缺少 mLockAppLimit 字段，跳过上限修改")
                    }
                }
            }
            return
        }

        //Source IAppLockDataHandler实现 (C14+, C14-C16为AppLockModel, C17为混淆后的同名类)
        //C14+统一通过接口方法名定位: 类名与字段名可能被混淆, 但接口方法名可读,
        //字段名由DexKit返回真实dex名, 同一套逻辑覆盖C14至C17
        dexKitBridge.findClass {
            matcher {
                addMethod { name("updateNoDefaultLockAppLimit") }
                addMethod { name("initData") }
                addFieldForType(classOf<Int>())
            }
        }.apply {
            checkDataList("UnlockTaskLocks AppLockDataHandler")

            findField {
                matcher {
                    type(classOf<Int>())
                    addWriteMethod { name("updateNoDefaultLockAppLimit") }
                }
            }.apply {
                checkDataList("UnlockTaskLocks noDefaultLockAppLimit")

                singleOrNull()?.apply {
                    // 字段名可能被混淆，先取 DexKit 返回的真实名字，运行期回调只按该名字查字段
                    val targetFieldName = fieldName
                    className.toClass().resolve().apply {
                        firstMethod { name = "initData"; emptyParameters() }.hook {
                            after {
                                firstFieldOrNull { name = targetFieldName }?.of(instance)?.set(999)
                                    ?: YLog.debug("UnlockTaskLocks -> 缺少 $targetFieldName，跳过 initData 上限修改")
                            }
                        }
                        firstMethod {
                            name = "updateNoDefaultLockAppLimit"; parameters(Int::class)
                        }.hook {
                            after {
                                firstFieldOrNull { name = targetFieldName }?.of(instance)?.set(999)
                                    ?: YLog.debug("UnlockTaskLocks -> 缺少 $targetFieldName，跳过更新限制上限修改")
                            }
                        }
                    }
                } ?: YLog.debug("UnlockTaskLocks -> 未找到 noDefaultLockAppLimit 字段，跳过")
            }
        }
    }
}