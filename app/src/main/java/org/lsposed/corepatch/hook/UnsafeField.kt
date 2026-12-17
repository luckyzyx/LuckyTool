package org.lsposed.corepatch.hook

import android.annotation.SuppressLint
import android.graphics.Point
import java.lang.reflect.Field

/**
 * 改写静态 final 字段的工具（[setStaticBoolean]）。
 *
 * 不经过钩子框架，只用反射与 sun.misc.Unsafe：先取字段在 ART 中的内部偏移
 * （先试 Field.offset，取不到就用 Point 字段探测后按 4 字节步长扫描定位），再按该偏移直接写入新值。
 * 仅在 onHook 阶段使用；定位失败会抛出异常，由 YukiBaseHooker 记录并中断当前 hooker，不影响宿主运行。
 */
internal object UnsafeField {

    /** Field 内部 `offset` 字段自身在 Field 对象中的偏移，首次使用时计算并缓存。 */
    private val fieldOffsetValue by lazy { getFieldOffsetOffset() }

    /**
     * 将静态布尔字段 [field] 直接改写为 [value]。
     *
     * 先触发一次字段解析让 ART 完成偏移初始化，再按 Field.offset 记录的偏移写入目标值。
     */
    fun setStaticBoolean(field: Field, value: Boolean) {
        try {
            // 触发宿主解析该字段，使 ART 初始化其内部偏移；失败不阻断后续按偏移写入。
            field.isAccessible = true
            field.get(null)
        } catch (_: IllegalAccessException) {
        }

        val offset = UnsafeAccess.getInt(field, fieldOffsetValue).toLong()
        UnsafeAccess.putBoolean(field.declaringClass, offset, value)
    }

    /** 对 sun.misc.Unsafe 的最小反射封装，只暴露定位字段偏移与写入布尔值所需的方法。 */
    @SuppressLint("DiscouragedPrivateApi")
    private object UnsafeAccess {
        /** sun.misc.Unsafe 类句柄，首次访问本对象时加载。 */
        private val unsafeClass = Class.forName("sun.misc.Unsafe")

        /** Unsafe 单例，取自其私有静态字段 theUnsafe。 */
        private val unsafeInstance = unsafeClass.getDeclaredField("theUnsafe").let { field ->
            field.isAccessible = true
            field.get(null)
        }

        /** Unsafe.getInt(Object, long)，用于按偏移读取对象内存中的 int。 */
        private val getIntMethod = unsafeClass.getMethod(
            "getInt", Any::class.java, Long::class.javaPrimitiveType
        )

        /** Unsafe.putInt(Object, long, int)，用于按偏移回写探测值。 */
        private val putIntMethod = unsafeClass.getMethod(
            "putInt", Any::class.java, Long::class.javaPrimitiveType, Int::class.javaPrimitiveType
        )

        /** Unsafe.putBoolean(Object, long, boolean)，用于直接写入目标静态字段。 */
        private val putBooleanMethod = unsafeClass.getMethod(
            "putBoolean",
            Any::class.java,
            Long::class.javaPrimitiveType,
            Boolean::class.javaPrimitiveType
        )

        /** Unsafe.objectFieldOffset(Field)，用于取得字段在对象内的偏移。 */
        private val objectFieldOffsetMethod = unsafeClass.getMethod(
            "objectFieldOffset", Field::class.java
        )

        /** 读取 [target] 在 [offset] 处的 int 值。 */
        fun getInt(target: Any, offset: Long) =
            getIntMethod.invoke(unsafeInstance, target, offset) as Int

        /** 将 [target] 在 [offset] 处的 int 写为 [value]。 */
        fun putInt(target: Any, offset: Long, value: Int) {
            putIntMethod.invoke(unsafeInstance, target, offset, value)
        }

        /** 将 [target] 在 [offset] 处的布尔值写为 [value]。 */
        fun putBoolean(target: Any, offset: Long, value: Boolean) {
            putBooleanMethod.invoke(unsafeInstance, target, offset, value)
        }

        /** 取得 [field] 在其声明类中的内存偏移。 */
        fun objectFieldOffset(field: Field) =
            objectFieldOffsetMethod.invoke(unsafeInstance, field) as Long
    }

    /**
     * 计算 Field 内部 `offset` 字段的偏移。
     *
     * 高版本中 Field.offset 已被隐藏或不可读，读取失败时改用 Point.x 探测：
     * 以 Point 字段的真实偏移作为比对基准，扫描 8..252 的 4 字节对齐位置，
     * 找到能通过写值让 objectFieldOffset 同步变化的位置即为 Field.offset 的存储偏移。
     */
    @Suppress("DEPRECATION")
    @SuppressLint("SoonBlockedPrivateApi")
    private fun getFieldOffsetOffset(): Long {
        var noSuchFieldException: NoSuchFieldException? = null
        try {
            // 优先走公开可读的 Field.offset 路径。
            val offsetField = Field::class.java.getDeclaredField("offset")
            offsetField.isAccessible = true
            offsetField.getInt(offsetField)
            return UnsafeAccess.objectFieldOffset(offsetField)
        } catch (e: NoSuchFieldException) {
            // 记录异常，供扫描失败时作为最终错误抛出。
            noSuchFieldException = e
        } catch (_: IllegalAccessException) {
        } catch (_: UnsupportedOperationException) {
        }

        // 兜底：用 Point.x 的真实偏移做探针，寻找 Field 对象内保存 offset 值的字段位置。
        val probeField = Point::class.java.getDeclaredField("x")
        probeField.getInt(Point())
        val fieldOffset = UnsafeAccess.objectFieldOffset(probeField).toInt()
        for (offset in 8 until 256 step 4) {
            val offsetLong = offset.toLong()
            // 该位置当前值必须等于 Point.x 的真实偏移，才可能是 Field.offset。
            if (UnsafeAccess.getInt(probeField, offsetLong) != fieldOffset) continue

            // 写入取反值后观察 objectFieldOffset 是否同步变化，再恢复原值。
            val modifiedOffset = fieldOffset.inv()
            UnsafeAccess.putInt(probeField, offsetLong, modifiedOffset)
            val currentOffset = UnsafeAccess.objectFieldOffset(probeField).toInt()
            UnsafeAccess.putInt(probeField, offsetLong, fieldOffset)
            if (currentOffset == modifiedOffset) return offsetLong
        }
        throw noSuchFieldException ?: NoSuchFieldException("Field.offset")
    }
}