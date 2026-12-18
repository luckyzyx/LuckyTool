package com.luckyzyx.luckytool.hook.scopes.claw

import android.content.Context
import android.os.SystemProperties
import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.kavaref.extension.classOf
import com.highcapable.yukihookapi.extension.kavaref.hook
import com.highcapable.yukihookapi.extension.kavaref.intercept
import com.highcapable.yukihookapi.extension.kavaref.toClass
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.highcapable.yukihookapi.hook.log.YLog
import com.luckyzyx.luckytool.utils.DexkitUtils.checkDataList
import com.luckyzyx.luckytool.utils.ModulePrefs
import org.luckypray.dexkit.DexKitBridge

/**
 * 按模块开关绕过宿主的 Root 检测。
 *
 * 同时兼容两代检测结构：新版直接拦截返回 Boolean 的检测方法并返回 false；旧版在检测方法
 * 返回 DeviceScenario 枚举时，把 Root 场景替换为正常设备场景，并保留低系统版本的版本门禁。
 * 开关可经 dataChannel 在宿主运行期间动态更新。
 *
 * @property dexKitBridge 仅在 [onHook] 执行期间有效的 DexKit 桥，用于定位 Root 检测方法
 */
class RemoveRootDetection(val dexKitBridge: DexKitBridge) : YukiBaseHooker() {

    /** 读取开关与共用的 boot 属性，依次尝试定位新版与旧版检测方法并挂载拦截 */
    override fun onHook() {
        //模块开关，dataChannel 收到变更时同步更新
        var isEnable = preferences(ModulePrefs).getBoolean("remove_root_detection", false)
        //监听宿主配置页推送的开关变化
        dataChannel.wait<Boolean>("remove_root_detection") { isEnable = it }

        //各版本 Root 检测共用的三条 boot 属性
        val bootProps = arrayOf(
            "ro.boot.flash.locked",
            "ro.boot.vbmeta.device_state",
            "ro.boot.verifiedbootstate"
        )

        //Source Recruitment Welcome z3.i(Context)Z
        //Root 检测: anim.v.c() || flash.locked==0 || vbmeta==unlocked || verifiedbootstate==orange
        //返回值语义是「设备已失陷(compromised)」: true 会被 BetaDeviceAccessPolicy 记成 Compromised，
        //再由 AccessViewModel 映射成 AccessFailReason.Rooted 拦截功能，故放行时必须返回 false
        val modern = dexKitBridge.findClass {
            matcher {
                usingStrings(*bootProps)
            }
        }.apply {
            //同一组 boot 属性可能命中多个候选类，只记录日志，不要求唯一
            checkDataList("RemoveRootDetection modern class", false)
        }.findMethod {
            matcher {
                paramTypes(classOf<Context>())
                returnType(classOf<Boolean>())
                usingStrings(*bootProps)
            }
        }.apply {
            checkDataList("RemoveRootDetection modern method", false)
        }.singleOrNull()

        //Source RecruitmentUtilsKt DeviceScenario 检测（旧版结构，17.0.75 起已不存在）
        //Root 检测: e7.b().d() || ro.boot.flash.locked==0 || vbmeta==unlocked || verifiedbootstate==orange
        val legacy = dexKitBridge.findClass {
            matcher {
                usingStrings(*bootProps, "root_inspect", "device_eligibility")
            }
        }.apply {
            checkDataList("RemoveRootDetection legacy class", false)
        }.findMethod {
            matcher {
                paramTypes(classOf<Context>())
                usingStrings(*bootProps)
                usingStrings("root_inspect", "device_eligibility")
            }
        }.apply {
            checkDataList("RemoveRootDetection legacy method", false)
        }.singleOrNull()

        //两代检测结构互斥，正常只会命中其中一条；全部落空说明宿主又改了检测结构，
        //用 error 日志留痕，避免 hook 静默失效
        if (modern == null && legacy == null) YLog.error("RemoveRootDetection -> modern/legacy 均未命中")

        when {
            modern != null -> modern.className.toClass().resolve().firstMethodOrNull {
                name = modern.methodName
                parameters(Context::class)
                returnType = Boolean::class
            }?.intercept {
                //开关关闭时走原实现；开启时返回 false，表示设备未失陷
                if (!isEnable) return@intercept proceed()
                false
            }

            legacy != null -> legacy.className.toClass().resolve().firstMethodOrNull {
                name = legacy.methodName
                parameters(Context::class)
            }?.hook {
                after {
                    if (!isEnable) return@after
                    //返回值不是枚举（为 null 或类型不符）时保持原结果
                    val scenario = result ?: return@after
                    val enumConstants = scenario.javaClass.enumConstants ?: return@after
                    //Root 设备 ordinal = 4
                    if (enumConstants.getOrNull(4) !== scenario) return@after
                    //解析系统版本号：ColorOS/V 前缀或纯数字均可识别
                    val oplusRom = SystemProperties.get("ro.build.version.oplusrom", "")
                    val major = Regex(
                        "^(?:ColorOS\\s*|V)?(\\d{1,2})(?:[._]|$)",
                        RegexOption.IGNORE_CASE
                    ).find(oplusRom)?.groupValues?.get(1)?.toIntOrNull()
                    //正常设备 ordinal = 2，系统版本低 ordinal = 3（保留版本门禁，仅绕过 Root 判定）
                    result = enumConstants.getOrNull(if (major != null && major < 16) 3 else 2)
                }
            }

            else -> YLog.error("RemoveRootDetection -> findMethod isNullOrEmpty")
        }
    }
}