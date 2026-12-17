package com.luckyzyx.luckytool.hook.scopes.otherapp

import android.app.Activity
import android.content.Context
import androidx.core.content.edit
import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.kavaref.extension.classOf
import com.highcapable.yukihookapi.extension.kavaref.hook
import com.highcapable.yukihookapi.extension.kavaref.toClass
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.highcapable.yukihookapi.hook.log.YLog
import com.luckyzyx.luckytool.utils.DexkitUtils
import com.luckyzyx.luckytool.utils.DexkitUtils.checkDataList
import com.luckyzyx.luckytool.utils.ModulePrefs
import org.luckypray.dexkit.query.enums.StringMatchType

/**
 * ADM（Advanced Download Manager）增强 hooker 的入口对象。
 *
 * 按模块偏好分别加载两个子 hooker：解锁 Pro 标记与放宽下载线程数上限；
 * 两者都在 ADM 进程内生效，互不依赖。
 */
object HookADM : YukiBaseHooker() {

    /**
     * 读取模块偏好：开启 adm_unlock_pro 时加载 UnlockAdmPro；
     * UnlockAdmThreads 总是加载，由它自己读取线程数配置决定是否继续。
     */
    override fun onHook() {
        //解锁Pro
        if (preferences(ModulePrefs).getBoolean("adm_unlock_pro", false)) {
            loadHooker(UnlockAdmPro)
        }
        //解锁线程数
        loadHooker(UnlockAdmThreads)
    }

    /**
     * 解锁 ADM Pro 标记的 hooker。
     *
     * 在 ADM 主活动 onCreate 之后，把应用私有偏好中的 EVENT_DISA 与 hua_voices
     * 两项置为 false，关闭试用/语音相关的限制标记。
     */
    object UnlockAdmPro : YukiBaseHooker() {

        /**
         * 挂钩 com.dv.get.Main.onCreate，在 after 回调里写入两项偏好；
         * 写偏好失败只记日志，不影响活动启动。
         */
        override fun onHook() {
            //Search Beta / Pro -> EVENT_DISA / hua_voices
            "com.dv.get.Main".toClass().resolve().apply {
                firstMethodOrNull { name = "onCreate" }?.hook {
                    after {
                        runCatching {
                            val activity = instance<Activity>()
                            val sp = activity.getSharedPreferences("${activity.packageName}_preferences", Context.MODE_PRIVATE)
                            sp.edit(commit = true) {
                                putBoolean("EVENT_DISA", false)
                                putBoolean("hua_voices", false)
                            }
                        }.onFailure {
                            YLog.error("HookADM: UnlockAdmPro write prefs failed", it)
                        }
                    }
                } ?: YLog.error("HookADM: Main.onCreate not found")
            }
        }
    }

    /**
     * 解锁 ADM 更多下载线程数的 hooker。
     *
     * 读取偏好 adm_unlock_more_threads（合法正整数才生效），用 DexKit 定位
     * Main$S215，拦截无参返回 Int 的 call 方法，把返回值 15 替换为配置的线程数减一。
     */
    object UnlockAdmThreads : YukiBaseHooker() {

        /**
         * 先用偏好值做门槛判断，再在 onHook 阶段完成 DexKit 查询与挂钩；
         * 定位失败直接放弃，不修改宿主原有线程上限。
         */
        override fun onHook() {
            //配置的目标线程数，非正数视为未开启，直接跳过
            val threads = preferences(ModulePrefs).getString("adm_unlock_more_threads", "0")
                .toIntOrNull() ?: 0
            if (threads <= 0) return

            //Source Main -> S215
            DexkitUtils.create(appInfo.sourceDir) { dexKitBridge ->
                val mainS215 = dexKitBridge.findClass {
                    matcher {
                        addFieldForType(classOf<Int>())
                        methods {
                            add {
                                name("call", StringMatchType.Contains)
                                paramCount(0);returnType(classOf<Int>())
                                usingNumbers(15)
                            }
                            add {
                                name("call", StringMatchType.Contains)
                                paramCount(0);returnType(classOf<Boolean>())
                            }
                        }
                    }
                }.apply {
                    checkDataList("UnlockAdmThreads")
                }.singleOrNull() ?: return@create

                mainS215.name.toClass().resolve().apply {
                    firstMethodOrNull {
                        name { it.contains("call") }
                        emptyParameters()
                        returnType = Int::class
                    }?.hook {
                        after {
                            runCatching {
//                                val type = field { type = IntType }.get(instance).int()
                                val res = result<Int>() ?: return@after
                                // 15 是宿主默认的线程上限标记，命中时才放宽为配置值
                                if (res == 15) result = threads - 1
                            }.onFailure {
                                YLog.error("HookADM: UnlockAdmThreads after failed", it)
                            }
                        }
                    } ?: YLog.error("HookADM: UnlockAdmThreads call method not found")
                }
            }
        }
    }
}