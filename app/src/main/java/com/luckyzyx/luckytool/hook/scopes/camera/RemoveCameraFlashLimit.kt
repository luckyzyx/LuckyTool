package com.luckyzyx.luckytool.hook.scopes.camera

import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.kavaref.extension.classOf
import com.highcapable.yukihookapi.extension.kavaref.hook
import com.highcapable.yukihookapi.extension.kavaref.toClass
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.luckyzyx.luckytool.utils.DexkitUtils.checkDataList
import org.luckypray.dexkit.DexKitBridge

/**
 * 解除相机在低电量等场景下的闪光灯使用限制。
 *
 * 装载 [HookLowPowerFlashLimit]，通过 DexKit 定位 CameraManager 中的闪光灯限制方法并改写其阈值参数。
 */
class RemoveCameraFlashLimit(val dexKitBridge: DexKitBridge) : YukiBaseHooker() {

    /** 把实际的 DexKit 定位与拦截工作交给独立的子 Hooker 执行 */
    override fun onHook() {
        loadHooker(HookLowPowerFlashLimit(dexKitBridge))
    }

    /**
     * 闪光灯限制的实际挂载者。
     *
     * 在 CameraManager 中定位单 Int 参数、无返回值的闪光灯限制方法，执行前把参数改为 100，
     * 使其不再命中宿主的低电量限制阈值。
     *
     * @property dexKitBridge 仅在 [onHook] 执行期间有效的 DexKit 桥
     */
    class HookLowPowerFlashLimit(val dexKitBridge: DexKitBridge) : YukiBaseHooker() {

        /** 定位 CameraManager 的闪光灯限制方法并改写传入阈值 */
        override fun onHook() {
            //Source CameraManager
            dexKitBridge.findClass {
                matcher {
                    className("com.oplus.camera.CameraManager")
                }
            }.apply {
                checkDataList("RemoveCameraFlashLimit Clazz")
                findMethod {
                    matcher {
                        paramTypes(classOf<Int>())
                        returnType(Void.TYPE)
                        usingNumbers(15, 5, 2)
                    }
                }.apply {
                    checkDataList("RemoveCameraFlashLimit Method")
                    singleOrNull()?.let { data ->
                        data.className.toClass().resolve().apply {
                            firstMethod {
                                name = data.methodName
                                parameters(Int::class)
                                returnType = Void.TYPE
                            }.hook {
                                before {
                                    //阈值改为 100 后不会触发宿主的低电量限制判断；原方法无返回值，改参后继续执行
                                    firstArg().set(100)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}