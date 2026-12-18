package com.luckyzyx.luckytool.hook.scopes.launcher

import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.kavaref.extension.classOf
import com.highcapable.yukihookapi.extension.kavaref.hook
import com.highcapable.yukihookapi.extension.kavaref.interceptAll
import com.highcapable.yukihookapi.extension.kavaref.toClass
import com.highcapable.yukihookapi.extension.kavaref.toClassOrNull
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.highcapable.yukihookapi.hook.log.YLog
import com.luckyzyx.luckytool.utils.DexkitUtils.checkDataList
import com.luckyzyx.luckytool.utils.ModulePrefs
import org.luckypray.dexkit.DexKitBridge

/**
 * 强制启用 Docker 栏背景模糊：模块开关打开时，在宿主 `setDockerBackground` 调用栈内用 ThreadLocal 标记，
 * 把该调用栈里的模糊支持性判定（旧版 `OplusBlurProperties`/`ScreenUtils`，C17 改用 `Companion` +
 * 混淆后的 ScreenUtils）强制为 true，栈外调用照常走宿主原判定。运行在桌面宿主进程。
 */
class ForceEnableDockerBackgroundBlur(private val dexKitBridge: DexKitBridge) : YukiBaseHooker() {

    companion object {
        /** 旧版桌面里判定大屏特性的工具类，存在时走旧版模糊闸门 */
        private const val SCREEN_UTILS = "com.android.common.util.ScreenUtils"
        /** 承载 dock 背景的热座类，用它定位背景生成调用栈 */
        private const val HOTSEAT = "com.android.launcher3.OplusHotseat"
        /** 旧版负责模糊支持性判定的类，实现在实例方法 isSupportNewBlur */
        private const val BLUR_PROPERTIES =
            "com.android.launcher3.uioverrides.states.blurdrawable.OplusBlurProperties"
        /** C17 起模糊支持性判定移到同名伴生类，方法为静态 isSupportNewBlur */
        private const val BLUR_PROPERTIES_COMPANION =
            "com.android.launcher3.uioverrides.states.blurdrawable.OplusBlurProperties\$Companion"

        /** C17 混淆后的 ScreenUtils 的 LOG TAG，DexKit 用它定位类 */
        private const val SCREEN_UTILS_ROTATION_LOG = "ScreenUtils"
    }

    /**
     * 读取 `force_enable_docker_background_blur`，关闭时直接返回；打开后用 ThreadLocal 限定生效范围，
     * 拦截 `setDockerBackground` 进出并在栈内置位，再按宿主版本挂对应的模糊闸门。
     * `dexKitBridge` 仅在本次 onHook 回调内有效。
     */
    override fun onHook() {
        val blur = preferences(ModulePrefs)
            .getBoolean("force_enable_docker_background_blur", false)
        if (!blur) return

        // 在宿主生成背景的调用栈内把模糊分支条件强制为 true；进入前置位、退出时清理，避免影响栈外调用
        val forcing = ThreadLocal<Boolean>()
        HOTSEAT.toClass().resolve()
            .firstMethod { name = "setDockerBackground"; emptyParameters() }.hook {
                before { forcing.set(true) }
                after { forcing.remove() }
            }
        // 旧版本：闸门一是 OplusBlurProperties 的实例方法，闸门二是 ScreenUtils.hasLargeDisplayFeatures()
        val screenUtils = SCREEN_UTILS.toClassOrNull()?.resolve()
        if (screenUtils != null) {
            BLUR_PROPERTIES.toClass().resolve()
                .firstMethod { name = "isSupportNewBlur" }.hook {
                    before { if (forcing.get() == true) result = true }
                }
            screenUtils.firstMethod { name = "hasLargeDisplayFeatures"; emptyParameters() }.hook {
                before { if (forcing.get() == true) result = true }
            }
            return
        }

        // C17：闸门一是 OplusBlurProperties$Companion 的静态 isSupportNewBlur(Context)，
        // 闸门二是混淆后 ScreenUtils 的无参 boolean 方法（setDockerBackground 里的 ho9.d()）
        BLUR_PROPERTIES_COMPANION.toClass().resolve()
            .firstMethod { name = "isSupportNewBlur" }.hook {
                before { if (forcing.get() == true) result = true }
            }
        // C17 的 large display 判定在混淆后的 ScreenUtils 里；类名与方法名都被混淆，
        // 按 LOG TAG 用 DexKit 定位类，再按结构挂所有无参 boolean 方法
        runCatching {
            val screenUtilsClass = dexKitBridge.findClass {
                matcher { usingStrings(SCREEN_UTILS_ROTATION_LOG, "setCurrentDisplayRotation") }
            }.apply {
                checkDataList("ForceEnableDockerBackgroundBlur ScreenUtils class")
            }.findMethod {
                matcher {
                    usingStrings(SCREEN_UTILS_ROTATION_LOG)
                    paramTypes(classOf<Int>())
                }
            }.apply {
                checkDataList("ForceEnableDockerBackgroundBlur ScreenUtils")
            }.singleOrNull()?.className
            if (screenUtilsClass == null) {
                YLog.error("ForceEnableDockerBackgroundBlur -> 未找到混淆后的 ScreenUtils 类")
                return@runCatching
            }
            screenUtilsClass.toClass().resolve().apply {
                method { emptyParameters(); returnType = Boolean::class }.interceptAll {
                    if (forcing.get() == true) true else proceed()
                }
            }
        }.onFailure { YLog.warn("dock 背景：强制模糊分支闸门失败 $it") }
    }
}