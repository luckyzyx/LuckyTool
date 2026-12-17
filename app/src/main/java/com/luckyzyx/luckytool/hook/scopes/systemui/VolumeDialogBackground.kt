package com.luckyzyx.luckytool.hook.scopes.systemui

import android.app.Dialog
import android.content.DialogInterface
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.drawable.Drawable
import android.graphics.drawable.LayerDrawable
import android.os.Message
import android.view.View
import com.android.internal.graphics.drawable.BackgroundBlurDrawable
import com.highcapable.kavaref.KavaRef.Companion.asResolver
import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.kavaref.extension.VariousClass
import com.highcapable.yukihookapi.extension.kavaref.hook
import com.highcapable.yukihookapi.extension.kavaref.hookAll
import com.highcapable.yukihookapi.extension.kavaref.intercept
import com.highcapable.yukihookapi.extension.kavaref.toClass
import com.highcapable.yukihookapi.extension.kavaref.toClassOrNull
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.highcapable.yukihookapi.hook.log.YLog
import com.luckyzyx.luckytool.utils.ModulePrefs
import com.luckyzyx.luckytool.utils.dp
import com.luckyzyx.luckytool.utils.formatColorAlpha
import com.luckyzyx.luckytool.utils.getOSVersionCode

/**
 * 自定义音量面板背景的模糊半径与透明度（SystemUI 进程）。
 *
 * 按系统版本选择对应实现：C17 走 VolumeDialog、C15 走 VolumeDialogV15、C14 及以下走 VolumeDialogV14。
 * 用户设置自定义透明度后，在面板初始化、刷新与展开时调整背景 Drawable 的 alpha，
 * 对模糊背景则改为设置模糊半径；未设置（值为 -1）时各回调直接放行宿主原样式。
 */
object VolumeDialogBackground : YukiBaseHooker() {

    /** 日志前缀，用于记录运行期回调中缺失的宿主方法。 */
    private const val TAG = "VolumeDialogBackground"

    /** 按系统版本安装对应的音量面板背景 hook。 */
    override fun onHook() {
        val osCode = getOSVersionCode
        // 宿主音量面板实现随版本换代，类名与字段名都不同，必须按版本挑选对应实现
        if (osCode >= 37) loadHooker(VolumeDialog)
        else if (osCode >= 35) loadHooker(VolumeDialogV15)
        else loadHooker(VolumeDialogV14)
    }

    /**
     * C17 音量面板背景调整实现。
     *
     * 拦截 OplusVolumeDialogView 的 initDialog、OplusVolumeSeekBar 的构造以及
     * VolumeBlurManager 的背景获取方法，按偏好修改各层背景 Drawable 的 alpha 或模糊半径。
     */
    object VolumeDialog : YukiBaseHooker() {

        /** 读取透明度偏好并安装 C17 面板背景 hook。 */
        override fun onHook() {
            var customAlpha =
                preferences(ModulePrefs).getInt("custom_volume_dialog_background_transparency", -1)
            // 透明度偏好通过 dataChannel 实时推送，-1 表示未启用自定义背景
            dataChannel.wait<Int>("custom_volume_dialog_background_transparency") {
                customAlpha = it
            }
            if (customAlpha < 0) return

            //Source OplusVolumeDialogView
            "com.oplus.systemui.volume.view.OplusVolumeDialogView".toClass().resolve().apply {
                firstMethod { name = "initDialog" }.hook {
                    after {
                        if (customAlpha < 0) return@after
                        val value = customAlpha * 25

                        firstFieldOrNull { name = "mMoreRowStreamLl" }?.of(instance)?.get<View>()
                            ?.background?.alpha = 255 - value
                        firstFieldOrNull { name = "mAppVolumeAdjustFl" }?.of(instance)?.get<View>()
                            ?.background?.alpha = 255 - value
                    }
                }
            }

            //Source OplusVolumeSeekBar
            "com.oplus.systemui.volume.OplusVolumeSeekBar".toClassOrNull()?.resolve()?.apply {
                constructor {}.hookAll {
                    after {
                        if (customAlpha < 0) return@after
                        val seekBar = instance<Any>()
                        val setProgressColor = seekBar.asResolver().firstMethodOrNull {
                            name = "setProgressColor"
                            parameters(ColorStateList::class)
                            superclass()
                        }
                        // 宿主版本改名时跳过改色，不阻断回调
                        if (setProgressColor == null) {
                            YLog.warn("$TAG setProgressColor not found")
                            return@after
                        }
                        setProgressColor.invoke(
                            ColorStateList.valueOf(
                                formatColorAlpha(Color.WHITE, 0.5F)
                            )
                        )
                    }
                }
            }

            //Source VolumeBlurManager
            "com.oplus.systemui.volume.utils.VolumeBlurManager".toClassOrNull()?.resolve()?.apply {
                firstMethodOrNull { name = "getBackgroundBlurDrawable" }?.hook {
                    after {
                        if (customAlpha < 0) return@after
                        val value = customAlpha * 25
                        val drawable = result<Drawable>()
                        if (drawable is BackgroundBlurDrawable) {
                            drawable.setBlurRadius(value.dp)
                        }
                    }
                } ?: run {
                    firstMethod { name = "getVolumeBarBackground" }.hook {
                        after {
                            if (customAlpha < 0) return@after
                            val value = customAlpha * 25
                            val drawable = result<Drawable>()
                            if (drawable is LayerDrawable) {
                                val blurDrawable = drawable.getDrawable(0)
                                if (blurDrawable is BackgroundBlurDrawable) {
                                    blurDrawable.setBlurRadius(value.dp)
                                }
                                drawable.getDrawable(1)?.alpha = value
                            } else drawable?.alpha = value
                        }
                    }
                    firstMethod { name = "getVolumePanelBackground" }.hook {
                        after {
                            if (customAlpha < 0) return@after
                            val value = customAlpha * 25
                            val drawable = result<Drawable>()
                            if (drawable is BackgroundBlurDrawable) {
                                drawable.setBlurRadius(value.dp)
                            } else {
                                drawable?.alpha = value
                            }
                        }
                    }
                }
            }
        }
    }

    /**
     * C15 音量面板背景调整实现。
     *
     * 面板类随版本可能是 VolumeDialogImplEx 或 OplusVolumeDialogImpl：拦截 initDialog 后
     * 在 dialog 的 onShow 回调里调整各层背景；同时处理 updateRowsH、expandPanel 与模糊背景获取。
     */
    object VolumeDialogV15 : YukiBaseHooker() {

        /** 读取透明度偏好并安装 C15 面板背景 hook。 */
        override fun onHook() {
            var customAlpha =
                preferences(ModulePrefs).getInt("custom_volume_dialog_background_transparency", -1)
            // 透明度偏好通过 dataChannel 实时推送，-1 表示未启用自定义背景
            dataChannel.wait<Int>("custom_volume_dialog_background_transparency") {
                customAlpha = it
            }
            if (customAlpha < 0) return

            //Source VolumeDialogImplEx / OplusVolumeDialogImpl
            val volumnDialogClazz = VariousClass(
                "com.oplusos.systemui.volume.VolumeDialogImplEx", //C13
                "com.oplus.systemui.volume.OplusVolumeDialogImpl" //C14 C15
            ).toClass()

            volumnDialogClazz.resolve().apply {
                firstMethodOrNull { name = "isSurrealQualityOn" }?.intercept { false }

                firstMethod { name { it.startsWith("initDialog") } }.hook {
                    after {
                        val dialog = firstFieldOrNull { name = "mDialog" }?.of(instance)?.get<Dialog>()
                            ?: return@after
                        // mShowMessage 决定稍后 onShow 回调是否触发，这里提前取出其 Message.obj 监听对象
                        val message = dialog.asResolver().firstFieldOrNull {
                            name = "mShowMessage";superclass()
                        }?.get<Message>() ?: return@after
                        hookShowListener(volumnDialogClazz, message.obj, customAlpha)
                    }
                }

                firstFieldOrNull { name = "mVerticalRowsLayerDrawableMap" }?.let {
                    firstMethodOrNull { name = "updateRowsH" }?.hook {
                        before {
                            if (customAlpha < 0) return@before
                            val value = customAlpha * 25
                            it.copy().of(instance).get<HashMap<Int, LayerDrawable>>()?.apply {
                                forEach { (key, layer) ->
                                    val blurDrawable = layer.getDrawable(0)
                                    if (blurDrawable is BackgroundBlurDrawable) {
                                        blurDrawable.setBlurRadius(value.dp)
                                    }
                                    layer.getDrawable(1)?.alpha = value
                                    put(key, layer)
                                }
                            }
                        }
                    }
                }
                firstMethodOrNull { name = "expandPanel" }?.hook {
                    before {
                        if (customAlpha < 0) return@before
                        val value = customAlpha * 25
                        firstFieldOrNull {
                            name = "mVolumeBackgroundLayerDrawable"
                        }?.of(instance)?.get<LayerDrawable>()?.apply {
                            val blurDrawable = getDrawable(0)
                            if (blurDrawable is BackgroundBlurDrawable) {
                                blurDrawable.setBlurRadius(value.dp)
                            }
                            getDrawable(1)?.alpha = value
                        } ?: run {
                            // 旧布局没有 LayerDrawable，退而直接调整整块模糊背景的透明度
                            firstFieldOrNull {
                                name = "mVolumeBackgroundBlurDrawable"
                            }?.of(instance)?.get<Drawable>()?.alpha = value
                        }
                    }
                }
            }

            //Source OplusVolumeSeekBar
            "com.oplus.systemui.volume.OplusVolumeSeekBar".toClassOrNull()?.resolve()?.apply {
                constructor {}.hookAll {
                    after {
                        if (customAlpha < 0) return@after
                        val seekBar = instance<Any>()
                        val setProgressColor = seekBar.asResolver().firstMethodOrNull {
                            name = "setProgressColor"
                            parameters(ColorStateList::class)
                            superclass()
                        }
                        // 宿主版本改名时跳过改色，不阻断回调
                        if (setProgressColor == null) {
                            YLog.warn("$TAG setProgressColor not found")
                            return@after
                        }
                        setProgressColor.invoke(
                            ColorStateList.valueOf(
                                formatColorAlpha(Color.WHITE, 0.5F)
                            )
                        )
                    }
                }
            }

            //Source VolumeBlurManager
            "com.oplus.systemui.volume.utils.VolumeBlurManager".toClassOrNull()?.resolve()?.apply {
                firstMethodOrNull { name = "getBackgroundBlurDrawable" }?.hook {
                    after {
                        if (customAlpha < 0) return@after
                        val value = customAlpha * 25
                        val drawable = result<Drawable>()
                        if (drawable is BackgroundBlurDrawable) {
                            drawable.setBlurRadius(value.dp)
                        }
                    }
                } ?: run {
                    firstMethod { name = "getVolumeBarBackground" }.hook {
                        after {
                            if (customAlpha < 0) return@after
                            val value = customAlpha * 25
                            result<LayerDrawable>()?.apply {
                                val blurDrawable = getDrawable(0)
                                if (blurDrawable is BackgroundBlurDrawable) {
                                    blurDrawable.setBlurRadius(value.dp)
                                }
                                getDrawable(1)?.alpha = value
                            }
                        }
                    }
                    firstMethod { name = "getVolumePanelBackground" }.hook {
                        after {
                            if (customAlpha < 0) return@after
                            val value = customAlpha * 25
                            val drawable = result<Drawable>()
                            if (drawable is BackgroundBlurDrawable) {
                                drawable.setBlurRadius(value.dp)
                            } else {
                                drawable?.alpha = value
                            }
                        }
                    }
                }
            }
        }

        /**
         * 在面板显示前按 dialog 内的容器字段调整各层背景。
         *
         * listener 是 initDialog 时从 dialog 的 mShowMessage 取出的消息对象，运行期按实例类型解析，
         * 找不到 onShow 或对应字段时保持宿主原背景，不向宿主抛异常。
         */
        fun hookShowListener(dialog: Class<Any>, listener: Any, customAlpha: Int) {
            //Source VolumeDialogImplEx / OplusVolumeDialogImpl -> mShowMessage.obj listener
            listener.javaClass.resolve().apply {
                val onShow = firstMethodOrNull { name = "onShow" }
                if (onShow == null) {
                    YLog.warn("$TAG listener.onShow not found")
                    return@apply
                }
                onShow.hook {
                    before {
                        if (customAlpha < 0) return@before
                        val value = customAlpha * 25

                        (firstFieldOrNull { type = dialog }?.let {
                            it.of(instance).get() ?: return@before
                        } ?: instance).asResolver().apply {

                            firstFieldOrNull {
                                name = "mVerticalRowsLayerDrawable"
                            }?.get<LayerDrawable>()?.apply {
                                val blurDrawable = getDrawable(0)
                                if (blurDrawable is BackgroundBlurDrawable) {
                                    blurDrawable.setBlurRadius(value.dp)
                                }
                                getDrawable(1)?.alpha = value
                            }
                            firstFieldOrNull {
                                name = "mVolumeMoreLayerDrawable"
                            }?.get<LayerDrawable>()?.apply {
                                val blurDrawable = getDrawable(0)
                                if (blurDrawable is BackgroundBlurDrawable) {
                                    blurDrawable.setBlurRadius(value.dp)
                                }
                                getDrawable(1)?.alpha = value
                            } ?: run {
                                firstFieldOrNull { name = "mMoreRowStreamLl" }?.get<View>()
                                    ?.background?.alpha = 255 - value
                            }
                            firstFieldOrNull {
                                name = "mVolumeAppAdjustLayerDrawable"
                            }?.get<LayerDrawable>()?.apply {
                                val blurDrawable = getDrawable(0)
                                if (blurDrawable is BackgroundBlurDrawable) {
                                    blurDrawable.setBlurRadius(value.dp)
                                }
                                getDrawable(1)?.alpha = value
                            }
                            firstFieldOrNull {
                                name = "mVolumeCaptionLayerDrawable"
                            }?.get<LayerDrawable>()?.apply {
                                val blurDrawable = getDrawable(0)
                                if (blurDrawable is BackgroundBlurDrawable) {
                                    blurDrawable.setBlurRadius(value.dp)
                                }
                                getDrawable(1)?.alpha = value
                            }
                            firstFieldOrNull {
                                name = "mVolumeBackgroundLayerDrawable"
                            }?.get<LayerDrawable>()?.apply {
                                val blurDrawable = getDrawable(0)
                                if (blurDrawable is BackgroundBlurDrawable) {
                                    blurDrawable.setBlurRadius(value.dp)
                                }
                                getDrawable(1)?.alpha = value
                            } ?: run {
                                firstFieldOrNull {
                                    name = "mVolumeBackgroundBlurDrawable"
                                }?.get<Drawable>()?.alpha = value
                            }
                            firstFieldOrNull {
                                name = "mVolumeBtnDrawable"
                            }?.get<Drawable>()?.apply {
                                alpha = 255 - value
                            } ?: run {
                                firstFieldOrNull { name = "mAppVolumeAdjustFl" }?.get<View>()
                                    ?.background?.alpha = 255 - value
                                firstFieldOrNull { name = "mDoubleEarView" }?.get<View>()
                                    ?.background?.alpha = 255 - value
                                firstFieldOrNull { name = "mODICaptionsView" }?.get<View>()
                                    ?.background?.alpha = 255 - value
                            }
                        }
                    }
                }
            }
        }
    }

    /**
     * C14 及以下音量面板背景调整实现。
     *
     * 面板类可能是 VolumeDialogImplEx 或 OplusVolumeDialogImpl：在构造/侧边展开回调前
     * 调整各行背景图层，并在 expandPanel 前调整面板背景；同时处理进度条颜色与模糊背景半径。
     */
    object VolumeDialogV14 : YukiBaseHooker() {

        /** 读取透明度偏好并安装 C14 面板背景 hook。 */
        override fun onHook() {
            var customAlpha =
                preferences(ModulePrefs).getInt("custom_volume_dialog_background_transparency", -1)
            // 透明度偏好通过 dataChannel 实时推送，-1 表示未启用自定义背景
            dataChannel.wait<Int>("custom_volume_dialog_background_transparency") {
                customAlpha = it
            }
            if (customAlpha < 0) return

            //Source VolumeDialogImplEx
            val volumnDialogClazz = VariousClass(
                "com.oplusos.systemui.volume.VolumeDialogImplEx", //C13
                "com.oplus.systemui.volume.OplusVolumeDialogImpl" //C14 C15
            ).toClass()

            volumnDialogClazz.resolve().apply {
                firstMethodOrNull { name = "isSurrealQualityOn" }?.intercept { false }

                firstMethod { parameters(DialogInterface::class) }.hook {
                    before {
                        if (customAlpha < 0) return@before
                        val value = customAlpha * 25
                        firstFieldOrNull {
                            name = "mVerticalRowsLayerDrawable"
                        }?.of(instance)?.get<LayerDrawable>()?.apply {
                            val blurDrawable = getDrawable(0)
                            if (blurDrawable is BackgroundBlurDrawable) {
                                blurDrawable.setBlurRadius(value.dp)
                            }
                            getDrawable(1)?.alpha = value
                        }
                        firstFieldOrNull {
                            name = "mVolumeMoreLayerDrawable"
                        }?.of(instance)?.get<LayerDrawable>()?.apply {
                            val blurDrawable = getDrawable(0)
                            if (blurDrawable is BackgroundBlurDrawable) {
                                blurDrawable.setBlurRadius(value.dp)
                            }
                            getDrawable(1)?.alpha = value
                        }
                        firstFieldOrNull {
                            name = "mVolumeAppAdjustLayerDrawable"
                        }?.of(instance)?.get<LayerDrawable>()?.apply {
                            val blurDrawable = getDrawable(0)
                            if (blurDrawable is BackgroundBlurDrawable) {
                                blurDrawable.setBlurRadius(value.dp)
                            }
                            getDrawable(1)?.alpha = value
                        }
                        firstFieldOrNull {
                            name = "mVolumeCaptionLayerDrawable"
                        }?.of(instance)?.get<LayerDrawable>()?.apply {
                            val blurDrawable = getDrawable(0)
                            if (blurDrawable is BackgroundBlurDrawable) {
                                blurDrawable.setBlurRadius(value.dp)
                            }
                            getDrawable(1)?.alpha = value
                        }
                        firstFieldOrNull {
                            name = "mVolumeBackgroundLayerDrawable"
                        }?.of(instance)?.get<LayerDrawable>()?.apply {
                            val blurDrawable = getDrawable(0)
                            if (blurDrawable is BackgroundBlurDrawable) {
                                blurDrawable.setBlurRadius(value.dp)
                            }
                            getDrawable(1)?.alpha = value
                        }
                        firstFieldOrNull {
                            name = "mVolumeBtnDrawable"
                        }?.of(instance)?.get<Drawable>()?.apply {
                            alpha = 255 - value
                        }
                    }
                }
                firstFieldOrNull { name = "mVerticalRowsLayerDrawableMap" }?.let {
                    // 旧版本用 addVerticalContainerBg，新版本改名为 updateVolumeRowBgForSide，两者都可缺省
                    (firstMethodOrNull { name = "addVerticalContainerBg" } ?: firstMethodOrNull {
                        name = "updateVolumeRowBgForSide"
                    } ?: run {
                        YLog.warn("$TAG addVerticalContainerBg/updateVolumeRowBgForSide not found")
                        null
                    })?.hook {
                        before {
                            if (customAlpha < 0) return@before
                            val value = customAlpha * 25
                            it.copy().of(instance).get<HashMap<Int, LayerDrawable>>()?.apply {
                                forEach { (key, layer) ->
                                    val blurDrawable = layer.getDrawable(0)
                                    if (blurDrawable is BackgroundBlurDrawable) {
                                        blurDrawable.setBlurRadius(value.dp)
                                    }
                                    layer.getDrawable(1)?.alpha = value
                                    put(key, layer)
                                }
                            }
                        }
                    }
                }
                firstFieldOrNull { name = "mVerticalRowsLayerDrawableMap" }?.let {
                    firstMethodOrNull { name = "updateRowsH" }?.hook {
                        before {
                            if (customAlpha < 0) return@before
                            val value = customAlpha * 25
                            it.copy().of(instance).get<HashMap<Int, LayerDrawable>>()?.apply {
                                forEach { (key, layer) ->
                                    val blurDrawable = layer.getDrawable(0)
                                    if (blurDrawable is BackgroundBlurDrawable) {
                                        blurDrawable.setBlurRadius(value.dp)
                                    }
                                    layer.getDrawable(1)?.alpha = value
                                    put(key, layer)
                                }
                            }
                        }
                    }
                }
                firstMethodOrNull { name = "expandPanel" }?.hook {
                    before {
                        if (customAlpha < 0) return@before
                        val value = customAlpha * 25
                        firstFieldOrNull {
                            name = "mVolumeBackgroundLayerDrawable"
                        }?.of(instance)?.get<LayerDrawable>()?.apply {
                            val blurDrawable = getDrawable(0)
                            if (blurDrawable is BackgroundBlurDrawable) {
                                blurDrawable.setBlurRadius(value.dp)
                            }
                            getDrawable(1)?.alpha = value
                        }
                    }
                }
            }

            //Source OplusVolumeSeekBar
            "com.oplus.systemui.volume.OplusVolumeSeekBar".toClassOrNull()?.resolve()?.apply {
                firstMethod { name = "init" }.hook {
                    after {
                        if (customAlpha < 0) return@after
                        val seekBar = instance<Any>()
                        val setProgressColor = seekBar.asResolver().firstMethodOrNull {
                            name = "setProgressColor"
                            parameters(ColorStateList::class)
                            superclass()
                        }
                        // 宿主版本改名时跳过改色，不阻断回调
                        if (setProgressColor == null) {
                            YLog.warn("$TAG setProgressColor not found")
                            return@after
                        }
                        setProgressColor.invoke(
                            ColorStateList.valueOf(
                                formatColorAlpha(Color.WHITE, 0.5F)
                            )
                        )
                    }
                }
            }

            //Source VolumeBlurManager
            "com.oplus.systemui.volume.utils.VolumeBlurManager".toClassOrNull()?.resolve()?.apply {
                firstMethod { name = "getBackgroundBlurDrawable" }.hook {
                    after {
                        if (customAlpha < 0) return@after
                        val value = customAlpha * 25
                        val drawable = result<Drawable>()
                        if (drawable is BackgroundBlurDrawable) {
                            drawable.setBlurRadius(value.dp)
                        }
                    }
                }
            }
        }
    }
}