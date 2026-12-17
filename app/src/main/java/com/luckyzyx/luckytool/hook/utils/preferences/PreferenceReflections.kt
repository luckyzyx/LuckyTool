package com.luckyzyx.luckytool.hook.utils.preferences

import android.content.Context
import android.content.Intent
import android.graphics.drawable.Drawable
import com.highcapable.kavaref.KavaRef.Companion.asResolver
import com.highcapable.kavaref.condition.MethodCondition

/**
 * AndroidX Preference 体系的反射调用集合。
 *
 * 设置页 hook 拿到的往往只是 `Any` 类型的 Preference 或 PreferenceScreen，
 * 这里按方法名与参数类型解析宿主方法并调用；查询失败时按方法返回类型回落空值或 false。
 */
@Suppress("unused")
object PreferenceReflections {

    /**
     * 反射调用的公共入口。
     * 提供根据方法条件查找并调用目标方法的底层逻辑。
     */
    object Companion {

        /**
         * 在 preference 实例上按条件查找方法并调用，返回宿主原返回值。
         * 当前类找不到时自动向父类查找（用于宿主把 setter/getter 放在父类的情况）。
         */
        fun callFinder(
            preference: Any, vararg args: Any, condition: MethodCondition<Any>.() -> Unit = {}
        ): Any? {
            // 当前类没有匹配方法时改查父类，避免子类只重写部分方法导致找不到
            val isSuper = preference.asResolver().firstMethodOrNull(condition) == null
            return preference.asResolver().firstMethod {
                apply(condition)
                if (isSuper) superclass()
            }.invoke(*args)
        }

        /**
         * 与 [callFinder] 相同地查找并调用方法，但按调用方声明的类型 T 返回结果。
         * 当前类找不到时同样向父类查找；宿主方法缺失时按 KavaRef 行为抛出解析异常。
         */
        fun <T> invokeFinder(
            preference: Any, vararg args: Any, condition: MethodCondition<Any>.() -> Unit = {}
        ): T? {
            val isSuper = preference.asResolver().firstMethodOrNull(condition) == null
            return preference.asResolver().firstMethod {
                apply(condition)
                if (isSuper) superclass()
            }.invoke<T>(*args)
        }

    }

    /** 向 PreferenceScreen 添加一个子项，调用失败时返回 false。 */
    fun addPreference(preferenceScreen: Any, preference: Any): Boolean {
        return Companion.invokeFinder<Boolean>(preferenceScreen, preference) {
            name = "addPreference"
            parameters("androidx.preference.Preference")
            returnType = Boolean::class
        } ?: false
    }

    /** 按标题查找 PreferenceScreen 中的子项，找不到或方法缺失时返回 null。 */
    fun findPreference(preferenceScreen: Any, charSequence: CharSequence): Any? {
        return Companion.callFinder(preferenceScreen, charSequence) {
            name = "findPreference"
            parameters(CharSequence::class)
        }
    }

    /** 读取 PreferenceScreen 的子项数量；宿主方法缺失时返回 null。 */
    fun getPreferenceCount(preferenceScreen: Any): Any? {
        return Companion.callFinder(preferenceScreen) {
            name = "getPreferenceCount"
            emptyParameters()
            returnType = Int::class
        }
    }

    /** 移除 PreferenceScreen 的全部子项（无参无返回值的宿主方法）。 */
    fun removeAll(preferenceScreen: Any) {
        Companion.callFinder(preferenceScreen) {
            name = "removeAll"
            emptyParameters()
            returnType = Void.TYPE
        }
    }

    /** 从 PreferenceScreen 移除指定子项；调用结果为空时回落 false。 */
    fun removePreference(preferenceScreen: Any, preference: Any): Boolean {
        return Companion.invokeFinder<Boolean>(preferenceScreen, preference) {
            name = "removePreference"
            parameters("androidx.preference.Preference")
            returnType = Void.TYPE
        } ?: false
    }

    /** 获取 Preference 关联的上下文；宿主方法缺失时返回 null。 */
    fun getContext(preference: Any): Context? {
        return Companion.invokeFinder<Context>(preference) {
            name = "getContext"
            emptyParameters()
            returnType = Context::class
        }
    }

    /** 获取 Preference 当前图标；未设置图标或方法缺失时返回 null。 */
    fun getIcon(preference: Any): Drawable? {
        return Companion.invokeFinder<Drawable>(preference) {
            name = "getIcon"
            emptyParameters()
            returnType = Drawable::class
        }
    }

    /** 通过资源 ID 设置 Preference 图标。 */
    fun setIcon(preference: Any, resId: Int) {
        Companion.callFinder(preference, resId) {
            name = "setIcon"
            parameters(Int::class)
            returnType = Void.TYPE
        }
    }

    /** 通过 Drawable 对象设置 Preference 图标。 */
    fun setIcon(preference: Any, drawable: Drawable) {
        Companion.callFinder(preference, drawable) {
            name = "setIcon"
            parameters(Drawable::class)
            returnType = Void.TYPE
        }
    }

    /** 获取 Preference 点击后要跳转的 Intent；未设置或方法缺失时返回 null。 */
    fun getIntent(preference: Any): Intent? {
        return Companion.invokeFinder<Intent>(preference) {
            name = "getIntent"
            emptyParameters()
            returnType = Intent::class
        }
    }

    /** 设置 Preference 点击后要跳转的 Intent。 */
    fun setIntent(preference: Any, intent: Intent) {
        Companion.callFinder(preference, intent) {
            name = "setIntent"
            parameters(Intent::class)
            returnType = Void.TYPE
        }
    }

    /** 获取 Preference 的持久化键；方法缺失时回落空字符串。 */
    fun getKey(preference: Any): String {
        return Companion.invokeFinder<String>(preference) {
            name = "getKey"
            emptyParameters()
            returnType = String::class
        } ?: ""
    }

    /** 设置 Preference 的持久化键。 */
    fun setKey(preference: Any, key: String) {
        Companion.callFinder(preference, key) {
            name = "setKey"
            parameters(String::class)
            returnType = Void.TYPE
        }
    }

    /** 获取 Preference 的副标题（摘要）；未设置或方法缺失时返回 null。 */
    fun getSummary(preference: Any): CharSequence? {
        return Companion.invokeFinder<CharSequence>(preference) {
            name = "getSummary"
            emptyParameters()
            returnType = CharSequence::class
        }
    }

    /** 通过资源 ID 设置 Preference 的副标题（摘要）。 */
    fun setSummary(preference: Any, resId: Int) {
        Companion.callFinder(preference, resId) {
            name = "setSummary"
            parameters(Int::class)
            returnType = Void.TYPE
        }
    }

    /** 通过文本设置 Preference 的副标题（摘要）。 */
    fun setSummary(preference: Any, charSequence: CharSequence) {
        Companion.callFinder(preference, charSequence) {
            name = "setSummary"
            parameters(CharSequence::class)
            returnType = Void.TYPE
        }
    }

    /** 判断 Preference 是否可见；方法缺失时回落 false。 */
    fun isVisible(preference: Any): Boolean {
        return Companion.invokeFinder<Boolean>(preference) {
            name = "isVisible"
            emptyParameters()
            returnType = Boolean::class
        } ?: false
    }

    /** 设置 Preference 是否可见。 */
    fun setVisible(preference: Any, visible: Boolean) {
        Companion.callFinder(preference, visible) {
            name = "setVisible"
            parameters(Boolean::class)
            returnType = Void.TYPE
        }
    }

    /** 判断 Preference 是否可用（可交互）；方法缺失时回落 false。 */
    fun isEnabled(preference: Any): Boolean {
        return Companion.invokeFinder<Boolean>(preference) {
            name = "isEnabled"
            emptyParameters()
            returnType = Boolean::class
        } ?: false
    }

    /** 设置 Preference 是否可用（可交互）。 */
    fun setEnabled(preference: Any, enable: Boolean) {
        Companion.callFinder(preference, enable) {
            name = "setEnabled"
            parameters(Boolean::class)
            returnType = Void.TYPE
        }
    }

    /** 判断 Preference 是否持久化值；方法缺失时回落 false。 */
    fun isPersistent(preference: Any): Boolean {
        return Companion.invokeFinder<Boolean>(preference) {
            name = "isPersistent"
            emptyParameters()
            returnType = Boolean::class
        } ?: false
    }

    /** 设置 Preference 是否持久化值。 */
    fun setPersistent(preference: Any, enable: Boolean) {
        Companion.callFinder(preference, enable) {
            name = "setPersistent"
            parameters(Boolean::class)
            returnType = Void.TYPE
        }
    }

    /** 判断 Preference 是否可选中；方法缺失时回落 false。 */
    fun isSelectable(preference: Any): Boolean {
        return Companion.invokeFinder<Boolean>(preference) {
            name = "isSelectable"
            emptyParameters()
            returnType = Boolean::class
        } ?: false
    }

    /** 设置 Preference 是否可选中。 */
    fun setSelectable(preference: Any, enable: Boolean) {
        Companion.callFinder(preference, enable) {
            name = "setSelectable"
            parameters(Boolean::class)
            returnType = Void.TYPE
        }
    }

    /** 获取 Preference 的标题；未设置或方法缺失时返回 null。 */
    fun getTitle(preference: Any): CharSequence? {
        return Companion.invokeFinder<CharSequence>(preference) {
            name = "getTitle"
            emptyParameters()
            returnType = CharSequence::class
        }
    }

    /** 通过资源 ID 设置 Preference 的标题。 */
    fun setTitle(preference: Any, resId: Int) {
        Companion.callFinder(preference, resId) {
            name = "setTitle"
            parameters(Int::class)
            returnType = Void.TYPE
        }
    }

    /** 通过文本设置 Preference 的标题。 */
    fun setTitle(preference: Any, charSequence: CharSequence) {
        Companion.callFinder(preference, charSequence) {
            name = "setTitle"
            parameters(CharSequence::class)
            returnType = Void.TYPE
        }
    }

    /** 判断 Preference 是否允许复制文本（如长按复制标题/摘要）；方法缺失时回落 false。 */
    fun isCopyingEnabled(preference: Any): Boolean {
        return Companion.invokeFinder<Boolean>(preference) {
            name = "isCopyingEnabled"
            emptyParameters()
            returnType = Boolean::class
        } ?: false
    }

    /** 设置 Preference 是否允许复制文本。 */
    fun setCopyingEnabled(preference: Any, copy: Boolean) {
        Companion.callFinder(preference, copy) {
            name = "setCopyingEnabled"
            parameters(Boolean::class)
            returnType = Void.TYPE
        }
    }

}