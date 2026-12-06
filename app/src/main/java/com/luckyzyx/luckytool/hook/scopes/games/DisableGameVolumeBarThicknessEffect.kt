package com.luckyzyx.luckytool.hook.scopes.games

import android.graphics.Canvas
import android.view.View
import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.kavaref.resolver.FieldResolver
import com.highcapable.yukihookapi.extension.kavaref.hook
import com.highcapable.yukihookapi.extension.kavaref.toClass
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker

object DisableGameVolumeBarThicknessEffect : YukiBaseHooker() {

    override fun onHook() {
        //Source GameVolumeSeekBar
        //游戏内音量条的细条是它的静置形态，按键动作才把条放大，所以只堵动画入口没用（复位会重新变细）：
        //每次绘制前把几何量压到较宽的一侧，动画与复位怎么变，画出来的都是粗形态
        "business.module.volume.appearance.widget.GameVolumeSeekBar".toClass().resolve().apply {
            firstMethod {
                name = "draw"
                parameters(Canvas::class)
            }.hook {
                before { runCatching { instance<View>().keepVolumeBarEnlarged() } }
            }
        }
    }
}

/** 宿主字段都声明在 COUIVerticalSeekBar 上，按实例的类层级解析一次后缓存，高频绘制里不再重复查找 */
private val seekBarFields = HashMap<String, FieldResolver<Any>>()

private fun View.seekBarField(fieldName: String): FieldResolver<Any>? {
    seekBarFields[fieldName]?.let { return it }
    @Suppress("UNCHECKED_CAST")
    val resolver = runCatching {
        javaClass.resolve().firstFieldOrNull {
            name = fieldName
            superclass()
        } as FieldResolver<Any>
    }.getOrNull() ?: return null
    seekBarFields[fieldName] = resolver
    return resolver
}

private fun View.seekBarFloat(fieldName: String): Float? {
    val resolver = seekBarField(fieldName) ?: return null
    @Suppress("UNCHECKED_CAST")
    val copy = resolver.copy() as FieldResolver<Any>
    return copy.of(this).get() as? Float
}

private fun View.setSeekBarFloat(fieldName: String, value: Float) {
    val resolver = seekBarField(fieldName) ?: return
    @Suppress("UNCHECKED_CAST")
    val copy = resolver.copy() as FieldResolver<Any>
    copy.of(this).set(value)
}

/** 基值与放大值谁是粗形态由宿主的 layout 决定，取两者的较大值就不用猜方向 */
private fun View.keepLargerSize(baseField: String, scaleField: String, currentField: String) {
    val base = seekBarFloat(baseField) ?: return
    val scale = seekBarFloat(scaleField) ?: 1F
    setSeekBarFloat(currentField, maxOf(base, base * scale))
}

private fun View.keepVolumeBarEnlarged() {
    keepLargerSize("mBackgroundWidth", "mBackgroundEnlargeScale", "mCurBackgroundWidth")
    keepLargerSize("mBackgroundRadius", "mBackgroundRadiusEnlargeScale", "mCurBackgroundRadius")
    keepLargerSize("mProgressWidth", "mProgressEnlargeScale", "mCurProgressWidth")
    keepLargerSize("mProgressRadius", "mProgressRadiusEnlargeScale", "mCurProgressRadius")
    //形变量是直接削窄条体的，复位没做到位就会留下细条
    setSeekBarFloat("mWidthDeformedValue", 0F)
}