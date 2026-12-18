package com.luckyzyx.luckytool.hook.scopes.games

import android.graphics.Canvas
import android.view.View
import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.kavaref.extension.VariousClass
import com.highcapable.kavaref.resolver.FieldResolver
import com.highcapable.yukihookapi.extension.kavaref.hook
import com.highcapable.yukihookapi.extension.kavaref.toClassOrNull
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.highcapable.yukihookapi.hook.log.YLog

/**
 * 关闭游戏音量条变细动画，运行在 com.oplus.games 进程。
 * 宿主音量条静置时会缩成细条、按键时才放大；这里在每次绘制前把几何量压到较宽的一侧并清零形变量，
 * 无论宿主动画或复位怎么调整，最终画出的都是粗形态。
 */
object DisableGameVolumeBarThicknessEffect : YukiBaseHooker() {

    /** 拦截游戏音量条控件的 draw(Canvas)，绘制前修正实例上的背景/进度几何字段。 */
    override fun onHook() {
        //Source GameVolumeSeekBar
        //游戏内音量条的细条是它的静置形态，按键动作才把条放大，所以只堵动画入口没用（复位会重新变细）：
        //每次绘制前把几何量压到较宽的一侧，动画与复位怎么变，画出来的都是粗形态
        //com.oplus.games 11.2.2 起控件类改名为 OplusVolumeSeekBar，旧版本仍叫 GameVolumeSeekBar，按新到旧取第一个存在的类
        val seekBarClass = VariousClass(
            "business.module.volume.appearance.widget.OplusVolumeSeekBar",
            "business.module.volume.appearance.widget.GameVolumeSeekBar"
        ).toClassOrNull()
        //两个候选类名都不存在时只跳过本功能，避免抛出 ClassNotFoundException 中断整个 HookOplusGames 的装载
        if (seekBarClass == null) {
            YLog.error("DisableGameVolumeBarThicknessEffect -> GameVolumeSeekBar class not found, skip")
            return
        }
        seekBarClass.resolve().apply {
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

/**
 * 按字段名解析并缓存当前 View 类层级中的字段 resolver。
 * 只缓存解析结果、不绑定实例，调用方每次用 copy() 绑定当前 View；字段缺失时返回 null。
 * @param fieldName 宿主字段名
 */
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

/** 读取当前 View 的 float 字段值；字段不存在或值类型不符时返回 null。 */
private fun View.seekBarFloat(fieldName: String): Float? {
    val resolver = seekBarField(fieldName) ?: return null
    @Suppress("UNCHECKED_CAST")
    val copy = resolver.copy() as FieldResolver<Any>
    return copy.of(this).get() as? Float
}

/** 写入当前 View 的 float 字段；字段不存在时静默跳过，避免影响宿主绘制。 */
private fun View.setSeekBarFloat(fieldName: String, value: Float) {
    val resolver = seekBarField(fieldName) ?: return
    @Suppress("UNCHECKED_CAST")
    val copy = resolver.copy() as FieldResolver<Any>
    copy.of(this).set(value)
}

/**
 * 把当前的宽度/圆角推到「基值」与「基值×放大倍率」中的较大值。
 * 基值与放大值谁是粗形态由宿主的 layout 决定，取两者的较大值就不用猜方向。
 * @param baseField 基值字段名
 * @param scaleField 放大倍率字段名
 * @param currentField 宿主绘制时实际读取的当前值字段名
 */
private fun View.keepLargerSize(baseField: String, scaleField: String, currentField: String) {
    val base = seekBarFloat(baseField) ?: return
    val scale = seekBarFloat(scaleField) ?: 1F
    setSeekBarFloat(currentField, maxOf(base, base * scale))
}

/** 在绘制前把音量条背景与进度的宽高/圆角都置为较粗形态，并把形变量清零。 */
private fun View.keepVolumeBarEnlarged() {
    keepLargerSize("mBackgroundWidth", "mBackgroundEnlargeScale", "mCurBackgroundWidth")
    keepLargerSize("mBackgroundRadius", "mBackgroundRadiusEnlargeScale", "mCurBackgroundRadius")
    keepLargerSize("mProgressWidth", "mProgressEnlargeScale", "mCurProgressWidth")
    keepLargerSize("mProgressRadius", "mProgressRadiusEnlargeScale", "mCurProgressRadius")
    //形变量是直接削窄条体的，复位没做到位就会留下细条
    setSeekBarFloat("mWidthDeformedValue", 0F)
}