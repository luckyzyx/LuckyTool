package com.luckyzyx.luckytool.hook.scopes.android

import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ResolveInfo
import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.kavaref.extension.classOf
import com.highcapable.yukihookapi.extension.kavaref.intercept
import com.highcapable.yukihookapi.extension.kavaref.toClass
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.luckyzyx.luckytool.utils.ModulePrefs
import java.util.concurrent.atomic.AtomicBoolean

/** 恢复 APK 的原生默认应用选择，不改写 Intent、调用方身份或 URI 授权。 */
object AllowThirdPartyInstaller : YukiBaseHooker() {

    /** 读取开关并监听配置变化，拦截默认应用策略中针对安装器 Intent 的强制选择与偏好写入。 */
    override fun onHook() {
        //跨线程读写，开关变化由 dataChannel 实时更新
        val enabled = AtomicBoolean(
            preferences(ModulePrefs).getBoolean(
                InstallerRoutingPolicy.PREFERENCE_KEY, false
            )
        )
        dataChannel.wait<Boolean>(InstallerRoutingPolicy.PREFERENCE_KEY) { enabled.set(it) }

        //Source OplusDefaultAppPolicyManager
        "com.android.server.pm.OplusDefaultAppPolicyManager".toClass().resolve().apply {
            //强制选择前：命中安装器 Intent 时返回 null，不走宿主的强制指定；其余放行
            firstMethod {
                name = "getForceAppBeforeChooseBestActivity"
                parameterCount = 2
            }.intercept {
                if (enabled.get() && InstallerRoutingPolicy.matches(arg(0) as? Intent)) null
                else proceed()
            }
            //选择后：命中安装器 Intent 时直接采用系统按用户偏好得到的结果，null 则继续进入原生选择界面
            firstMethod {
                name = "getDefaultAppAfterChooseBestActivity"
                parameterCount { it in 3..4 }
            }.intercept {
                if (!enabled.get()) return@intercept proceed()
                val intentIndex = method.parameterTypes.indexOf(classOf<Intent>())
                val resultIndex = method.parameterTypes.indexOf(classOf<ResolveInfo>())
                // 保留系统按用户偏好得到的结果；null 继续进入原生选择界面。
                if (intentIndex >= 0 && resultIndex >= 0 &&
                    InstallerRoutingPolicy.matches(arg(intentIndex) as? Intent)
                ) arg(resultIndex) as? ResolveInfo
                else proceed()
            }
            //添加首选 Activity 前：命中安装器 IntentFilter 时返回 false，避免写入宿主的强制偏好
            firstMethod {
                name = "isGotDefaultAppBeforeAddPreferredActivity"
                parameterCount = 5
            }.intercept {
                if (enabled.get() && InstallerRoutingPolicy.matches(arg(0) as? IntentFilter))
                    false
                else proceed()
            }
        }
    }
}