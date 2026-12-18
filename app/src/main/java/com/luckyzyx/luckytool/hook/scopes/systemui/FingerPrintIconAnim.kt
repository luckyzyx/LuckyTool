package com.luckyzyx.luckytool.hook.scopes.systemui

import android.content.Context
import android.graphics.BitmapFactory
import android.graphics.drawable.Drawable
import android.os.Handler
import android.widget.ImageView
import androidx.core.graphics.drawable.toDrawable
import com.highcapable.kavaref.KavaRef.Companion.asResolver
import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.kavaref.extension.VariousClass
import com.highcapable.yukihookapi.extension.kavaref.hook
import com.highcapable.yukihookapi.extension.kavaref.intercept
import com.highcapable.yukihookapi.extension.kavaref.toClass
import com.highcapable.yukihookapi.extension.kavaref.toClassOrNull
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.highcapable.yukihookapi.hook.log.YLog
import com.luckyzyx.luckytool.utils.ModulePrefs

/**
 * 屏下指纹图标动画与图标替换：拦截 OnScreenFingerprintUiMech 系列的动画加载/淡入淡出/图标恢复回调，
 * 按占用模式（0 保留/1 移除/2 去按压/3 整体跳过）与替换开关，清理动画 drawable、注入自定义图标并清除颜色滤镜。
 */
object FingerPrintIconAnim : YukiBaseHooker() {

    /** 日志 TAG，用于筛选指纹图标相关日志 */
    private const val TAG = "FpIcon"

    /** 各版本屏下指纹图标 View 的候选类名，用于按类型查找图标字段 */
    private val fpIconType = VariousClass(
        "com.oplusos.systemui.keyguard.onscreenfingerprint.OnScreenFingerprintIcon", //C12
        "com.oplus.systemui.keyguard.finger.onscreenfingerprint.OnScreenFingerprintIcon",  //C13
        "com.oplus.systemui.biometrics.finger.udfps.OnScreenFingerprintIcon" //C14 C15
    )

    /** 动画 Drawable 基类候选，用于批量归零宿主持有的动画字段 */
    private val animationDrawable = VariousClass(
        "com.oplus.systemui.keyguard.view.OplusAnimationDrawable" //C16
    )

    //C17：宿主滤镜经 KeyguardFingerprintUtils.updateOpticalUI 投递到专用 HandlerThread 异步应用，
    //懒加载到首次 updateFpColor 回调时再读，此时该类必已初始化、字段非空
    /** 宿主滤镜专用 Handler，用于把清除滤镜任务排到宿主 setColorFilter 之后；懒加载失败时为 null */
    private val opticalUiUpdateHandler: Handler? by lazy {
        runCatching {
            VariousClass("com.oplus.systemui.biometrics.finger.KeyguardFingerprintUtils")
                .toClassOrNull()?.resolve()?.firstFieldOrNull { name = "opticalUiUpdateHandler" }
                ?.get<Handler>()
        }.getOrNull()
    }

    /** 读取占用模式与图标替换设置，安装动画加载、淡入淡出、图标恢复与颜色滤镜清理的 hook */
    override fun onHook() {
        val removeMode = preferences(ModulePrefs).getString("remove_fingerprint_icon_mode", "0")
        val isReplaceIcon =
            preferences(ModulePrefs).getBoolean("replace_fingerprint_icon_switch", false)
        val iconPath = preferences(ModulePrefs).getString("replace_fingerprint_icon_path", "")

        //Source OnScreenFingerprintUiMech
        VariousClass(
            "com.oplusos.systemui.keyguard.onscreenfingerprint.OnScreenFingerprintOpticalAnimCtrl", //C12
            "com.oplus.systemui.keyguard.finger.onscreenfingerprint.OnScreenFingerprintUiMech", //C13
            "com.oplus.systemui.biometrics.finger.udfps.OnScreenFingerprintUiMach", //C14
            "com.oplus.systemui.biometrics.finger.udfps.OnScreenFingerprintUiMech"  //C15
        ).toClass().resolve().apply {
            //动画 Drawable 字段名在 onHook 从当前 UiMech 类解析一次，运行期只按字段名做 OrNull 查询，
            //避免在回调里做抛错式查找；OplusAnimationDrawable 自身没有该类型字段，旧版本也可能没有这个类，
            //而 KavaRef 没有返回列表的 *OrNull 查询，所以用 runCatching 收住空结果，不让整个 hook 装载失败
            val animationFieldNames = animationDrawable.toClassOrNull()?.let { drawableClass ->
                runCatching { field { type = drawableClass }.map { it.self.name } }
                    .onFailure { YLog.debug("$TAG animation fields not found", it) }
                    .getOrDefault(emptyList())
            } ?: emptyList()
            firstMethod { name = "loadAnimDrawables" }.intercept {
                //removeMode 3 整段跳过，宿主不加载动画
                if (removeMode == "3") return@intercept null
                val result = proceed()
//                YLog.d(
//                    "loadAnimDrawables after: mode=$removeMode replace=$isReplaceIcon path=$iconPath",
//                    tag = TAG
//                )
                //C16：fade 动画已无独立方法（内联为 updateOpticalUI 的 case21/22），
                //替换图标或禁用淡入淡出时归零 fade 字段，使宿主无动画可播且不覆盖自定义图
                if (removeMode == "1" || isReplaceIcon) instance.removeFadeAnim(animationFieldNames)
                when (removeMode) {
                    "0" -> if (isReplaceIcon) instance.setCustomDrawable(iconPath, true)
                    "1" -> instance.setCustomDrawable(null, true)
                    "2" -> {
                        instance.removePressAnim()
                        if (isReplaceIcon) instance.setCustomDrawable(iconPath, true)
                    }
                }
                result
            }
            //C13-C15 旧版的独立 fade 方法（C16 起不存在，仅作旧版本回退兼容）
            firstMethodOrNull { name = "startFadeInAnimation" }?.intercept {
                if (isReplaceIcon) {
                    instance.setCustomDrawable(iconPath, false)
                    null
                } else if (removeMode == "1" || removeMode == "3") null
                else proceed()
            }
            firstMethodOrNull { name = "startFadeOutAnimation" }?.intercept {
                if (isReplaceIcon || removeMode == "1" || removeMode == "3") null else proceed()
            }
            //C16：宿主恢复图标（RunnableC32041 case0/1 setImageDrawable(ImMobileDrawable)）后，
            //替换模式重设自定义图，模式1保持移除，防止恢复链抹掉我们的设置
            firstMethodOrNull { name = "restoreIconDrawable" }?.hook {
                after {
                    when {
                        isReplaceIcon -> instance<Any>().setCustomDrawable(iconPath, false)
                        removeMode == "1" -> instance<Any>().setCustomDrawable(null, false)
                    }
                }
            }
            firstMethodOrNull { name = "restoreIconDrawableDark" }?.hook {
                after {
                    when {
                        isReplaceIcon -> instance<Any>().setCustomDrawable(iconPath, false)
                        removeMode == "1" -> instance<Any>().setCustomDrawable(null, false)
                    }
                }
            }
            firstMethod {
                name = "updateFpColor"
                parameters(Int::class)
            }.hook {
                after {
                    if (!isReplaceIcon) return@after
                    val mech = instance<Any>()
                    //C17：宿主滤镜经 updateOpticalUI 投递到专用 HandlerThread 异步应用，
                    //同步清除会被随后执行的 setColorFilter 覆盖，投递到同一队列保证在其之后执行
                    val handler = opticalUiUpdateHandler
                    if (handler != null) {
                        //HandlerThread 回调内异常不能逃逸，helper 内部已用 runCatching 收口并打日志
                        handler.post { mech.clearFpIconColorFilter() }
                    } else {
                        mech.clearFpIconColorFilter()
                    }
                }
            }
        }
    }

    /** 清除指纹图标 drawable 的颜色滤镜（C15 及之前为 Dark，C17 起改名 HY）；运行期反射失败只记日志 */
    private fun Any.clearFpIconColorFilter() {
        runCatching {
            asResolver().apply {
                firstFieldOrNull { name = "imMobileDrawable" }?.get<Drawable>()?.clearColorFilter()
                firstFieldOrNull { name = "imMobileDrawableDark" }?.get<Drawable>()?.clearColorFilter()
                firstFieldOrNull { name = "imMobileDrawableHY" }?.get<Drawable>()?.clearColorFilter()
            }
        }.onFailure { YLog.error("$TAG clearFpIconColorFilter failed", it) }
    }

    /** 归零淡入淡出动画字段（含暗色变体与 AlphaAnimation 冻路）；animationFieldNames 为 onHook 预解析的动画字段名 */
    private fun Any.removeFadeAnim(animationFieldNames: List<String>) {
        asResolver().apply {
            animationFieldNames.forEach { fieldName ->
                firstFieldOrNull { name = fieldName }?.set(null)
            }
            val fadeIn = firstFieldOrNull { name = "fadeInAlphaAnimation" }
            if (fadeIn == null) YLog.error("$TAG fadeInAlphaAnimation field not found")
            else fadeIn.set(null)
            val fadeOut = firstFieldOrNull { name = "fadeOutAlphaAnimation" }
            if (fadeOut == null) YLog.error("$TAG fadeOutAlphaAnimation field not found")
            else fadeOut.set(null)
        }
    }

    /** 按图标路径注入自定义图标或移除图标；update 为 true 时触发宿主重新着色，字段缺失时记录并跳过 */
    private fun Any.setCustomDrawable(iconPath: String?, update: Boolean) {
        asResolver().apply {
            val context = firstFieldOrNull { type = Context::class }?.get<Context>()
            if (context == null) {
                YLog.error("$TAG context field not found")
                return
            }
            val drawable = if (iconPath.isNullOrBlank()) null
            else runCatching {
                BitmapFactory.decodeFile(iconPath)?.toDrawable(context.resources)
            }.onFailure { YLog.error("$TAG decode custom icon failed: $iconPath", it) }.getOrNull()
            if (drawable == null) {
                firstFieldOrNull { name { it.contains("fadeInAnimDrawable", true) } }?.set(null)
                firstFieldOrNull { name { it.contains("adeOutAnimDrawable", true) } }?.set(null)
            } else {
                //C16：宿主所有的恢复/静态写点（RunnableC32041 case0/1、case21 fadeIn 链等）
                //最终都 setImageDrawable(imMobileDrawable/Dark)，把自定义图注入这些原生字段，
                //让一切恢复链写回的都是自定义图，无需逐点对抗
                val mobileDrawable = firstFieldOrNull { name = "imMobileDrawable" }
                if (mobileDrawable == null) YLog.error("$TAG imMobileDrawable field not found")
                else mobileDrawable.set(drawable)
                firstFieldOrNull { name = "imMobileDrawableDark" }?.set(drawable)
                firstFieldOrNull { name = "imMobileDrawableHY" }?.set(drawable)
            }
            val imageView = fpIconType.toClassOrNull()?.let { iconClass ->
                firstFieldOrNull { type = iconClass }?.get<ImageView>()
            }
            if (imageView == null) YLog.error("$TAG fingerprint icon ImageView field not found")
            else imageView.setImageDrawable(drawable)
            if (update) {
                val updateMethod = firstMethodOrNull { name = "updateFpIconColor"; emptyParameters() }
                if (updateMethod == null) YLog.error("$TAG updateFpIconColor method not found")
                else updateMethod.invoke()
            }
        }
    }

    /** 清除按压动画 drawable 字段，使按下时不再播放宿主动画 */
    private fun Any.removePressAnim() {
        val pressed = asResolver().firstFieldOrNull { name { it.contains("PressedAnimDrawable", true) } }
        if (pressed == null) YLog.error("$TAG PressedAnimDrawable field not found")
        else pressed.set(null)
        val pressedTmp = asResolver().firstFieldOrNull { name { it.contains("PressedAnimDrawableTmp", true) } }
        if (pressedTmp == null) YLog.error("$TAG PressedAnimDrawableTmp field not found")
        else pressedTmp.set(null)
    }
}