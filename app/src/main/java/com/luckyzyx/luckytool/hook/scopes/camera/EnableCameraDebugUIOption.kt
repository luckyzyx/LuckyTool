package com.luckyzyx.luckytool.hook.scopes.camera

import android.app.Activity
import android.content.Context
import androidx.core.content.edit
import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.kavaref.extension.classOf
import com.highcapable.yukihookapi.extension.kavaref.hook
import com.highcapable.yukihookapi.extension.kavaref.intercept
import com.highcapable.yukihookapi.extension.kavaref.toClass
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.highcapable.yukihookapi.hook.log.YLog
import com.luckyzyx.luckytool.utils.DexkitUtils.checkDataList
import org.luckypray.dexkit.DexKitBridge
import java.util.concurrent.ExecutorService

/**
 * 开启相机调试界面相关选项。
 *
 * 让 ConfigSet 的布尔配置项返回 true、跳过网络认证校验返回 false，
 * 并在 CameraDebugActivity 创建前写入「已完成认证检查」标记，使调试界面可直接进入。
 *
 * @property dexKitBridge 仅在 [onHook] 执行期间有效的 DexKit 桥，用于定位配置与认证相关方法
 */
class EnableCameraDebugUIOption(val dexKitBridge: DexKitBridge) : YukiBaseHooker() {

    /** 分别拦截配置开关、网络认证校验，并写入调试界面的认证标记 */
    override fun onHook() {
        //Source ConfigSetUtils
        hookConfigSet()

        //Source NetworkAuthenticationUtils
        dexKitBridge.findClass {
            matcher {
                addFieldForType(classOf<Context>())
                addFieldForType(classOf<LongArray>())
                addMethod {
                    paramTypes(classOf<Long>())
                    returnType(classOf<Boolean>())
                }
                addMethod {
                    paramTypes(classOf<String>())
                    returnType(classOf<Boolean>())
                }
                usingStrings("NetworkAuthenticationUtils")
            }
        }.apply {
            checkDataList("EnableCameraDebugUIOption NetworkAuthentication class")
            findMethod {
                matcher {
                    paramTypes(classOf<Long>())
                    returnType(classOf<Boolean>())
                    usingNumbers(3600000)
                    usingStrings("NetworkAuthenticationUtils")
                }
            }.apply {
                checkDataList("EnableCameraDebugUIOption NetworkAuthentication")
                //认证结果恒为 false，跳过调试界面的联网认证流程
                singleOrNull()?.let { data ->
                    data.className.toClass().resolve().apply {
                        firstMethod {
                            name = data.methodName
                            parameters(Long::class)
                            returnType = Boolean::class
                        }.intercept { false }
                    }
                }
            }
        }

        //Source CameraDebugActivity
        "com.oplus.camera.setting.CameraDebugActivity".toClass().resolve().apply {
            firstMethod { name = "onCreate" }.hook {
                before {
                    //只处理 Activity 实例，类型不符时直接跳过，避免 instance 强转抛错
                    val activity = instanceOrNull<Activity>() ?: return@before
                    //写入已认证标记；共享偏好写入失败只记日志，不能中断宿主界面启动
                    runCatching {
                        val sp = activity.getSharedPreferences(
                            "${activity.packageName}_preferences", Context.MODE_PRIVATE
                        )
                        sp.edit(commit = true) { putBoolean("key_has_checked_auth_connection", true) }
                    }.onFailure {
                        YLog.error("EnableCameraDebugUIOption -> 写入认证标记失败", it)
                    }
                }
            }
        }
    }

    /**
     * 定位 ConfigSet 的布尔配置开关并拦截为 true。
     *
     * 配置标记文件路径在不同版本中可能是带目录的完整路径或短文件名，按顺序尝试；
     * 命中后立即挂载并返回，全部未命中时记录错误。
     */
    private fun hookConfigSet() {
        //新版使用带目录的完整路径，旧版只使用短文件名；两套字符串分别用于类与方法匹配
        val configSetStrings = listOf(
            "/data/vendor/camera_debug_ui/iq_config_set" to
                "/data/vendor/camera_debug_ui/hal_config_set",
            "iq_config_set" to "hal_config_set",
        )
        for ((iqConfigSet, halConfigSet) in configSetStrings) {
            val classes = dexKitBridge.findClass {
                matcher {
                    addFieldForType(classOf<ExecutorService>())
                    addMethod {
                        paramCount(0)
                        returnType(classOf<Boolean>())
                    }
                    usingStrings(iqConfigSet, halConfigSet)
                }
            }
            if (classes.isEmpty()) continue
            classes.checkDataList("EnableCameraDebugUIOption ConfigSet class")
            val methods = classes.findMethod {
                matcher {
                    paramCount(0)
                    returnType(classOf<Boolean>())
                    usingStrings(iqConfigSet, halConfigSet)
                }
            }
            if (methods.isEmpty()) continue
            methods.checkDataList("EnableCameraDebugUIOption ConfigSet")
            methods.singleOrNull()?.let { data ->
                data.className.toClass().resolve().apply {
                    firstMethod {
                        name = data.methodName
                        emptyParameters()
                        returnType = Boolean::class
                    }.intercept { true }
                }
                return
            }
        }
        YLog.error("EnableCameraDebugUIOption -> 未找到 ConfigSet 配置开关")
    }
}