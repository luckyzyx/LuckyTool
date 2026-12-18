package com.luckyzyx.luckytool.hook.utils.appcompat.dialog

import android.content.Context
import android.util.AttributeSet
import android.widget.CompoundButton
import com.highcapable.kavaref.KavaRef.Companion.asResolver
import com.highcapable.kavaref.extension.classOf
import com.highcapable.kavaref.extension.createInstance
import com.highcapable.kavaref.extension.toClass

/**
 * 对宿主 COUI 开关控件的反射包装。
 *
 * 用给定类加载器创建宿主 `COUISwitch` 实例，并把属性设置、选中状态与监听器注册转发给该实例。
 * 宿主类解析或构造失败时会直接抛错，适合在已确认宿主含 COUI 开关的页面中使用。
 */
@Suppress("unused")
class COUISwitch {

    /** 宿主开关控件的完整类名，构造时据此解析目标类。 */
    private val clazzString = "com.coui.appcompat.couiswitch.COUISwitch"

    /** 创建控件时传入的上下文，供宿主控件读取主题、资源与布局参数。 */
    var context: Context

    /** 解析得到的宿主 COUI 开关类；实际类型取决于传入的类加载器。 */
    var clazz: Class<*>

    /** 宿主开关实例；构造成功后非空，之后所有属性与监听器调用都作用在它身上。 */
    var builder: Any?

    /** 仅凭上下文创建宿主开关实例，用于代码中动态添加开关的场景。 */
    constructor(context: Context, classloader: ClassLoader?) {
        this.context = context
        this.clazz = clazzString.toClass(classloader)
        builder = clazz.createInstance(context, isPublic = false)
    }

    /** 按 XML 属性集创建宿主开关实例，用于从布局加载开关的场景。 */
    constructor(context: Context, attributeSet: AttributeSet, classloader: ClassLoader?) {
        this.context = context
        this.clazz = clazzString.toClass(classloader)
        builder = clazz.createInstance(context, attributeSet, isPublic = false)
    }

    /** 按 XML 属性集与默认样式资源创建宿主开关实例，用于指定自定义样式的场景。 */
    constructor(context: Context, attributeSet: AttributeSet, int: Int, classloader: ClassLoader?) {
        this.context = context
        this.clazz = clazzString.toClass(classloader)
        builder = clazz.createInstance(context, attributeSet, int, isPublic = false)
    }

    /** 设置宿主控件的 tag，返回宿主 setTag 的返回值；方法缺失时向上到父类查找。 */
    fun setTag(tag: Any): Any? {
        return builder?.asResolver()?.firstMethod {
            name = "setTag"
            parameters(Any::class)
            superclass()
        }?.invoke(tag)
    }

    /** 设置宿主控件是否可点击；方法缺失时向上到父类查找。 */
    fun setClickable(clickable: Boolean): Any? {
        return builder?.asResolver()?.firstMethod {
            name = "setClickable"
            parameters(Boolean::class)
            superclass()
        }?.invoke(clickable)
    }

    /** 设置宿主控件的选中状态，不触发额外回调参数；返回宿主方法返回值。 */
    fun setChecked(bool: Boolean): Any? {
        return builder?.asResolver()?.firstMethod {
            name = "setChecked"
            parameters(Boolean::class)
        }?.invoke(bool)
    }

    /** 设置宿主控件是否可用；方法缺失时向上到父类查找。 */
    fun setEnabled(bool: Boolean): Any? {
        return builder?.asResolver()?.firstMethod {
            name = "setEnabled"
            parameters(Boolean::class)
            superclass()
        }?.invoke(bool)
    }

    /** 调用宿主的两参数 `setChecked` 重载，第二个参数的含义由宿主实现决定（通常控制是否通知监听器）。 */
    fun setChecked(bool: Boolean, bool2: Boolean): Any? {
        return builder?.asResolver()?.firstMethod {
            name = "setChecked"
            parameters(Boolean::class, Boolean::class)
        }?.invoke(bool, bool2)
    }

    /** 为宿主控件注册选中状态监听器；方法缺失时向上到父类查找。 */
    fun setOnCheckedChangeListener(listener: CompoundButton.OnCheckedChangeListener): Any? {
        return builder?.asResolver()?.firstMethod {
            name = "setOnCheckedChangeListener"
            parameters(classOf<CompoundButton.OnCheckedChangeListener>())
            superclass()
        }?.invoke(listener)
    }
}