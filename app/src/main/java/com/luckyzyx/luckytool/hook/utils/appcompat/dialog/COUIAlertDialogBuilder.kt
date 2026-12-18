package com.luckyzyx.luckytool.hook.utils.appcompat.dialog

import android.annotation.SuppressLint
import android.content.Context
import android.content.DialogInterface
import android.view.View
import android.widget.EditText
import com.highcapable.kavaref.KavaRef.Companion.asResolver
import com.highcapable.kavaref.extension.classOf
import com.highcapable.kavaref.extension.createInstance
import com.highcapable.kavaref.extension.toClass

/**
 * COUI 弹窗构造器的反射封装：通过宿主 com.coui.appcompat.dialog.COUIAlertDialogBuilder
 * 创建 Builder 并链式设置标题、消息、按钮与自定义视图，最后 create/show 出宿主弹窗。
 * 运行在宿主 UI 进程中，供设置页/弹窗相关的 hook 在回调里构造原生风格对话框。
 */
@Suppress("unused")
class COUIAlertDialogBuilder {

    /** 宿主 COUIAlertDialogBuilder 类全名 */
    private val clazzString = "com.coui.appcompat.dialog.COUIAlertDialogBuilder"

    /** 宿主上下文，用于创建 Builder 与按资源名查找控件/样式 id */
    var context: Context

    /** 解析后的宿主 Builder 类，供构造时创建实例 */
    var clazz: Class<*>

    /** 已创建的宿主 Builder 实例；所有设置方法都在它上面反射调用，为空时直接跳过 */
    var builder: Any?

    /** 使用宿主上下文创建默认主题的 Builder；类或构造缺失时抛出异常暴露问题。 */
    constructor(context: Context, classloader: ClassLoader?) {
        this.context = context
        this.clazz = clazzString.toClass(classloader)
        builder = clazz.createInstance(context, isPublic = false)
    }

    /** 使用指定主题资源 id 创建 Builder。 */
    constructor(context: Context, themeResId: Int, classloader: ClassLoader?) {
        this.context = context
        this.clazz = clazzString.toClass(classloader)
        builder = clazz.createInstance(context, themeResId, isPublic = false)
    }

    /** 按样式资源名解析主题 id 后创建 Builder；资源名在下划线/点号两种形式间兼容。 */
    constructor(context: Context, themeResName: String, classloader: ClassLoader?) {
        this.context = context
        this.clazz = clazzString.toClass(classloader)
        val themeResId = getStyle(themeResName)
        builder = clazz.createInstance(context, themeResId, isPublic = false)
    }

    /** 使用两个主题资源 id 创建 Builder（宿主双主题重载）。 */
    constructor(context: Context, themeResId: Int, themeResId2: Int, classloader: ClassLoader?) {
        this.context = context
        this.clazz = clazzString.toClass(classloader)
        builder = clazz.createInstance(context, themeResId, themeResId2, isPublic = false)
    }

    /** 设置文本标题；builder 为空时跳过，避免在未成功创建时解包空引用。 */
    fun setTitle(charSequence: CharSequence) {
        builder?.let { it.asResolver().firstMethod {
            name = "setTitle"
            parameters(CharSequence::class)
        }.invoke(charSequence) }
    }

    /** 设置字符串资源 id 形式的标题。 */
    fun setTitle(int: Int) {
        builder?.let { it.asResolver().firstMethod {
            name = "setTitle"
            parameters(Int::class)
        }.invoke(int) }
    }

    /** 设置文本消息内容。 */
    fun setMessage(charSequence: CharSequence) {
        builder?.let { it.asResolver().firstMethod {
            name = "setMessage"
            parameters(CharSequence::class)
        }.invoke(charSequence) }
    }

    /** 设置字符串资源 id 形式的消息内容。 */
    fun setMessage(int: Int) {
        builder?.let { it.asResolver().firstMethod {
            name = "setMessage"
            parameters(Int::class)
        }.invoke(int) }
    }

    /** 设置文本正向按钮及其点击监听器。 */
    fun setPositiveButton(
        charSequence: CharSequence, onClickListener: DialogInterface.OnClickListener?
    ) {
        builder?.let { it.asResolver().firstMethod {
            name = "setPositiveButton"
            parameters(CharSequence::class, classOf<DialogInterface.OnClickListener>())
        }.invoke(charSequence, onClickListener) }
    }

    /** 设置字符串资源 id 形式的正向按钮及其点击监听器。 */
    fun setPositiveButton(int: Int, onClickListener: DialogInterface.OnClickListener?) {
        builder?.let { it.asResolver().firstMethod {
            name = "setPositiveButton"
            parameters(Int::class, classOf<DialogInterface.OnClickListener>())
        }.invoke(int, onClickListener) }
    }

    /** 设置文本中性按钮及其点击监听器。 */
    fun setNeutralButton(
        charSequence: CharSequence, onClickListener: DialogInterface.OnClickListener?
    ) {
        builder?.let { it.asResolver().firstMethod {
            name = "setNeutralButton"
            parameters(CharSequence::class, classOf<DialogInterface.OnClickListener>())
        }.invoke(charSequence, onClickListener) }
    }

    /** 设置字符串资源 id 形式的中性按钮及其点击监听器。 */
    fun setNeutralButton(int: Int, onClickListener: DialogInterface.OnClickListener?) {
        builder?.let { it.asResolver().firstMethod {
            name = "setNeutralButton"
            parameters(Int::class, classOf<DialogInterface.OnClickListener>())
        }.invoke(int, onClickListener) }
    }

    /** 设置文本负向按钮及其点击监听器。 */
    fun setNegativeButton(
        charSequence: CharSequence, onClickListener: DialogInterface.OnClickListener?
    ) {
        builder?.let { it.asResolver().firstMethod {
            name = "setNegativeButton"
            parameters(CharSequence::class, classOf<DialogInterface.OnClickListener>())
        }.invoke(charSequence, onClickListener) }
    }

    /** 设置字符串资源 id 形式的负向按钮及其点击监听器。 */
    fun setNegativeButton(int: Int, onClickListener: DialogInterface.OnClickListener?) {
        builder?.let { it.asResolver().firstMethod {
            name = "setNegativeButton"
            parameters(Int::class, classOf<DialogInterface.OnClickListener>())
        }.invoke(int, onClickListener) }
    }

    /** 设置布局资源 id 作为弹窗自定义视图。 */
    fun setView(int: Int) {
        builder?.let { it.asResolver().firstMethod {
            name = "setView"
            parameters(Int::class)
        }.invoke(int) }
    }

    /** 设置已创建的 View 作为弹窗自定义视图。 */
    fun setView(view: View) {
        builder?.let { it.asResolver().firstMethod {
            name = "setView"
            parameters(View::class)
        }.invoke(view) }
    }

    /** 在任意 Builder 实例上调用无参 create() 创建弹窗，返回宿主 Dialog 对象。 */
    fun Any.create(): Any? {
        return asResolver().firstMethod {
            name = "create"
            emptyParameters()
        }.invoke()
    }

    /** 关闭任意宿主弹窗；dismiss 可能声明在父类，故沿继承链查找。 */
    fun Any.dismiss() {
        asResolver().firstMethod {
            name = "dismiss"
            emptyParameters()
            superclass()
        }.invoke()
    }

    /** 显示任意宿主弹窗并返回宿主 show() 的结果。 */
    fun Any.show(): Any? {
        return asResolver().firstMethod {
            name = "show"
            emptyParameters()
        }.invoke()
    }

    /** 按资源 id 在当前弹窗视图树里查找控件；findViewById 位于父类，沿继承链查找。 */
    fun Any.findViewById(id: Int): View? {
        return asResolver().firstMethod {
            name = "findViewById"
            parameters(Int::class)
            superclass()
        }.invoke<View>(id)
    }

    /** 按资源名在当前弹窗视图树里查找控件；资源名先解析成宿主包下的 id 再调用 findViewById。 */
    @SuppressLint("DiscouragedApi")
    fun Any.findViewById(idName: String): View? {
        val id = context.resources.getIdentifier(idName, "id", context.packageName)
        return asResolver().firstMethod {
            name = "findViewById"
            parameters(Int::class)
            superclass()
        }.invoke<View>(id)
    }

    /** 先按资源名找到控件，再反射调用 getEditText() 取得其内部的 EditText；控件或方法缺失时返回 null。 */
    fun Any.getEditText(idName: String): EditText? {
        return findViewById(idName)?.asResolver()?.firstMethod {
            name = "getEditText"
            emptyParameters()
        }?.invoke<EditText>()
    }

    /**
     * 把样式名解析成宿主包下的 style 资源 id；资源名允许用下划线或点号分隔。
     * 空名称或找不到资源时返回 0，由宿主按默认主题处理。
     */
    @SuppressLint("DiscouragedApi")
    fun getStyle(name: String): Int {
        if (name.isBlank()) return 0
        return context.resources.getIdentifier(name.let {
            //资源名以点号形式定义时，传入名称里的下划线需要还原为点号才能查到
            it.takeIf { e -> e.contains("_") }?.replace("_", ".") ?: it
        }, "style", context.packageName)
    }

    /** 常用弹窗样式名列表：居中样式与单输入框样式 */
    val styleList = arrayOf(
        "COUIAlertDialog_Center", //居中
        "COUIAlertDialog_SingleInput" //单输入框
    )
}