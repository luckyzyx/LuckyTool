@file:Suppress("unused")

package com.luckyzyx.luckytool.utils

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList

/**
 * SharedPreferences 的响应式读取层：把 SP 存储桥接成 StateFlow，供 Compose 侧读取与回流。
 *
 * 存储层保持 SP 不变：hook 在宿主进程（SystemUI 等）通过 XSharedPreferences / remote prefs
 * 跨进程读取同一份数据，不能迁 DataStore（protobuf 宿主进程读不了）。
 * 本类只补充 StateFlow 读取通道与监听回流；写路径语义与 SPUtils 的 commit() 保持一致。
 *
 * 数据源经 [com.luckyzyx.luckytool.utils.appPrefs] 解析：libxposed service 绑定时为 remote
 * prefs（与宿主进程 YukiHookPreferences 同一数据源），未绑定时回落本地 MODE_PRIVATE prefs。
 * 数据源切换（service 绑定/解绑）时自动重新注册监听并全量刷新已缓存 Flow。
 */
class PrefState private constructor(
    /** 数据源归属的 Application；[ofProvider] 注入的来源没有归属，为 null */
    private val owner: Context?,
    /** 取当前生效的 prefs；每次访问都重新解析，以跟随 service 绑定状态切换数据源 */
    private val provider: () -> SharedPreferences,
) {

    /** 实例缓存与按 Application 失效的创建入口。 */
    companion object {
        /** 按 prefs 文件名缓存的实例表，随进程存活；归属 Application 变化或显式 [invalidate] 时替换 */
        private val cache = ConcurrentHashMap<String, PrefState>()

        /**
         * 按 prefs 文件名缓存实例（进程生命周期）；测试或需强制重建时可显式 [invalidate]。
         *
         * 归属变了就换一个实例：缓存里的实例把 Context 绑在 provider 上，Application 重建
         *（测试换宿主即如此）后继续用旧实例会把值写进已经失效的那份 prefs，读侧却看不到。
         */
        fun of(context: Context, prefsName: String): PrefState {
            val app = context.applicationContext
            cache[prefsName]?.let { if (it.owner === app) return it }
            return PrefState(app) { app.appPrefs(prefsName) }.also { cache[prefsName] = it }
        }

        /** 测试/过渡用：直接注入 prefs 来源 */
        internal fun ofProvider(provider: () -> SharedPreferences): PrefState = PrefState(null, provider)

        /** 移除指定文件的缓存实例，下次 [of] 会按当前 Application 重新创建 */
        fun invalidate(prefsName: String) {
            cache.remove(prefsName)
        }
    }

    /**
     * 只读槽按「类型标签|键」分别缓存：脏数据下同一个键可能被不同类型读取，
     * 共用一个 flow 会把错误类型的值交给消费者。
     */
    private val flows = ConcurrentHashMap<String, MutableStateFlow<Any?>>()

    /** 键 -> 该键所有类型化刷新器；值变化后各自按自己的读法重读（读失败即回落默认值） */
    private val refreshers = ConcurrentHashMap<String, MutableList<() -> Unit>>()
    /** 当前已注册监听的 prefs 实例；数据源切换时据此解绑旧监听并注册新监听 */
    private var registered: SharedPreferences? = null

    /** 每次落盘/外部写入递增；PageScreen 订阅它以在“条件可见性”依赖的键变化时重建条目 */
    val revision = MutableStateFlow(0L)

    /** 递增 [revision]，通知订阅者重新评估依赖可见性的页面条目 */
    private fun bump() {
        revision.value++
    }

    /**
     * 数据源变更监听：按键刷新对应的类型化槽，key 为 null（整表清空）时刷新所有槽，随后递增 [revision]。
     * 回调由 SharedPreferences 在任意线程触发，异常不能外抛，统一捕获记日志。
     */
    private val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        runCatching {
            if (key == null) {
                // clear() 会以 key == null 回调（SPUtils.clearPrefs / clearAllPrefs 即此路径）：
                // 整份数据已清空，所有键都要按自己的读法重读一遍，不能拿 null 去查 refreshers
                refreshers.values.forEach { list -> list.toList().forEach { it() } }
            } else {
                // 不把原始值直接塞进槽：值可能是错误类型，交给各类型自己的读法（带回落）处理
                refreshers[key]?.toList()?.forEach { it() }
            }
            bump()
        }.onFailure {
            LogUtils.e("PrefState", "onSharedPreferenceChanged", "$it", true)
        }
    }

    /** 取当前数据源；数据源实例变化时重绑监听并全量刷新所有类型化槽 */
    @Synchronized
    private fun current(): SharedPreferences {
        val prefs = provider()
        if (prefs !== registered) {
            registered?.unregisterOnSharedPreferenceChangeListener(listener)
            prefs.registerOnSharedPreferenceChangeListener(listener)
            registered = prefs
            // 数据源切换后全量刷新（各类型按自己的读法重读）
            refreshers.values.forEach { list -> list.toList().forEach { it() } }
            bump()
        }
        return prefs
    }

    // ---------------- 响应式读（Compose collectAsStateWithLifecycle 用） ----------------

    /** 读取字符串的可观察状态；按 string 类型分槽，读失败或值为 null 时回落 [default] */
    fun stringFlow(key: String, default: String = ""): StateFlow<String> =
        typedFlow(key, default, "string") { it.getString(key, default) ?: default }

    /** 读取布尔值的可观察状态；按 boolean 类型分槽，读失败时回落 [default] */
    fun booleanFlow(key: String, default: Boolean = false): StateFlow<Boolean> =
        typedFlow(key, default, "boolean") { it.getBoolean(key, default) }

    /** 读取整数的可观察状态；按 int 类型分槽，读失败时回落 [default] */
    fun intFlow(key: String, default: Int): StateFlow<Int> =
        typedFlow(key, default, "int") { it.getInt(key, default) }

    /** 读取长整数的可观察状态；按 long 类型分槽，读失败时回落 [default] */
    fun longFlow(key: String, default: Long): StateFlow<Long> =
        typedFlow(key, default, "long") { it.getLong(key, default) }

    /** 读取浮点数的可观察状态；按 float 类型分槽，读失败时回落 [default] */
    fun floatFlow(key: String, default: Float): StateFlow<Float> =
        typedFlow(key, default, "float") { it.getFloat(key, default) }

    /** 读取字符串集合的可观察状态；按 set 类型分槽，返回副本，读失败时回落 [default] */
    fun stringSetFlow(key: String, default: Set<String> = emptySet()): StateFlow<Set<String>> =
        typedFlow(key, default, "set") { it.getStringSet(key, default)?.toSet() ?: default }

    // ---------------- 同步读（DSL 条件判断 / 非 Compose 代码兼容） ----------------

    /** 同步读取字符串；类型不匹配或读取失败时回落 [default]，不抛异常 */
    fun getString(key: String, default: String? = null): String? =
        try { current().getString(key, default) } catch (t: Throwable) { default }

    /** 同步读取布尔值；类型不匹配或读取失败时回落 [default]，不抛异常 */
    fun getBoolean(key: String, default: Boolean = false): Boolean =
        try { current().getBoolean(key, default) } catch (t: Throwable) { default }

    /** 同步读取整数；类型不匹配或读取失败时回落 [default]，不抛异常 */
    fun getInt(key: String, default: Int): Int =
        try { current().getInt(key, default) } catch (t: Throwable) { default }

    /** 同步读取长整数；类型不匹配或读取失败时回落 [default]，不抛异常 */
    fun getLong(key: String, default: Long): Long =
        try { current().getLong(key, default) } catch (t: Throwable) { default }

    /** 同步读取浮点数；类型不匹配或读取失败时回落 [default]，不抛异常 */
    fun getFloat(key: String, default: Float): Float =
        try { current().getFloat(key, default) } catch (t: Throwable) { default }

    /** 同步读取字符串集合；返回副本，类型不匹配或读取失败时回落 [default] */
    fun getStringSet(key: String, default: Set<String> = emptySet()): Set<String> =
        try { current().getStringSet(key, default)?.toSet() ?: default } catch (t: Throwable) { default }

    // ---------------- 写（commit 语义，与 SPUtils 一致；写入后监听器同步回流对应 Flow） ----------------

    /**
     * 写入键值（commit 语义）。
     *
     * [value] 传 null 等价于移除该键：SharedPreferences 没有 null 类型，`all` 里不存在 null 值，
     * `getXxx(key, default)` 也只能用默认值表达「键不存在」。
     *
     * 当前存储值的类型与 [value] 不同时（历史脏数据把集合键写成了字符串，或反之）先 remove 再写：
     * SP 本身允许同键改类型，但 remote prefs（libxposed RemotePreferences）是把 put 打包给框架执行的，
     * 先清后写能保证任何实现都不残留旧类型的值。
     */
    fun set(key: String, value: Any?): Boolean = try {
        val prefs = current()
        val editor = prefs.edit()
        if (value != null && !sameType(rawValue(prefs, key), value)) editor.remove(key)
        when (value) {
            null -> editor.remove(key)
            is String -> editor.putString(key, value)
            is Boolean -> editor.putBoolean(key, value)
            is Int -> editor.putInt(key, value)
            is Long -> editor.putLong(key, value)
            is Float -> editor.putFloat(key, value)
            // 集合必须复制成 java.util.HashSet 再写：remote prefs 经 Binder 传输后由框架侧反序列化，
            // Kotlin 单例集合（emptySet()）会因 bootstrap 类加载器解析不到而抛 BadParcelableException
            is Set<*> -> {
                @Suppress("UNCHECKED_CAST")
                editor.putStringSet(key, (value as Set<String>).toPrefsSafeSet())
            }
            else -> return false
        }
        val committed = editor.commit()
        if (committed) bump()
        committed
    } catch (t: Throwable) {
        false
    }

    /** 当前存储值与即将写入的值是否同类（集合只比较「是集合」，数值按具体类型比较） */
    private fun sameType(existing: Any?, value: Any): Boolean = when (value) {
        is String -> existing is String
        is Boolean -> existing is Boolean
        is Int -> existing is Int
        is Long -> existing is Long
        is Float -> existing is Float
        is Set<*> -> existing is Set<*>
        else -> false
    }

    /** 读取键的原始存储值（不抛异常） */
    private fun rawValue(prefs: SharedPreferences, key: String): Any? =
        runCatching { prefs.all?.get(key) }.getOrNull()

    /**
     * 一条「类型标签|键」专用的只读槽。
     *
     * 读取一律包在 try/catch 里并按默认值回落：历史脏数据可能是错误类型（例如集合键被写成了
     * 字符串），此时页面仍能正常打开、用户也能把正确的类型写回去；这里不做任何类型转换。
     */
    @Suppress("UNCHECKED_CAST")
    private fun <T> typedFlow(
        key: String,
        default: T,
        tag: String,
        read: (SharedPreferences) -> T,
    ): StateFlow<T> {
        val slotKey = "$tag|$key"
        flows[slotKey]?.let { return it as StateFlow<T> }
        val slot = MutableStateFlow<Any?>(default)
        flows[slotKey] = slot
        val refresh = { slot.value = runCatching { read(current()) }.getOrDefault(default) }
        refreshers.getOrPut(key) { CopyOnWriteArrayList() }.add(refresh)
        refresh()
        return slot as StateFlow<T>
    }
}