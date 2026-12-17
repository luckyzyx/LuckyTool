package com.luckyzyx.luckytool.ui.compose.special

import android.content.Context
import androidx.compose.runtime.mutableStateOf
import com.luckyzyx.luckytool.R
import com.luckyzyx.luckytool.ui.compose.PageSpec
import com.luckyzyx.luckytool.ui.compose.components.PrefRowChevron
import com.luckyzyx.luckytool.utils.ExtraDimUtils
import com.luckyzyx.luckytool.utils.IntentUtils
import com.luckyzyx.luckytool.utils.LogUtils
import com.luckyzyx.luckytool.utils.SettingsPrefs
import com.luckyzyx.luckytool.utils.checkResolveActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 极暗模式页：直接读写框架监听的那三个 Settings.Secure 键，绕开系统设置页。
 *
 * ## 为什么不用系统设置页
 * 部分 ROM 的极暗设置页里，每个控制器都以「颜色变换未加速」判为不支持而被过滤，进页是空白；
 * 但框架侧的显示服务仍无条件监听这三个键，键一变就激活滤镜，所以 root 写键即可控制该功能。
 *
 * ## 状态模型
 * 真相在 [android.provider.Settings.Secure]（[ExtraDimUtils] 的三个键），页面状态只做镜像：
 * 每次读/写后都回读真实键值，不做 prefs 落盘，也不长期依赖乐观值。
 * 键未设置时调暗等级读作 null，滑块按系统最弱档显示为 100% 亮度并在说明里写明尚未设置，用户拖动前不写键。
 * 滑条对外显示亮度（100 - 调暗等级，右端更亮），写入前再换回调暗等级，方向与系统设置页一致。
 *
 * ## 门禁（关键，别删）
 * 颜色变换未加速（[ExtraDimUtils.isSupported] 为 false）时框架套用的是全零颜色矩阵，
 * 把激活键写成 1 会直接黑屏（只能再写 0 恢复）。因此该情况下两个开关与滑条一律禁用：
 * 页面禁用 + [ExtraDimUtils.writeActivated] 内部再挡一次，UI 无法绕过。
 *
 * ## 加载时机
 * 1. 进入页面与回到前台：[PageSpec.onLoad]（系统设置或磁贴可能改过同样的键）；
 * 2. 下拉刷新：[PageSpec.onRefresh]，复用 [onLoad] 存下的 application context。
 *
 * ## 写法
 * 整页都是 DSL 行（分组卡片、开关、滑条、说明、跳转），不再手写 Composable 或卡片：
 * 卡片与行间分隔线由分组给，行的值与可用性用状态驱动的重载从页面状态取。
 */
object ExtraDimPage {

    /** 日志标签，记录写键失败 */
    private const val TAG = "ExtraDimPage"

    /**
     * 页面状态的唯一持有处：值来自 [ExtraDimUtils] 读的 Settings.Secure 键，不是 prefs，
     * 所以放对象里而不是 DSL 的键值槽。行的 lambda 值参数在渲染时求值，改这些状态即重画该行。
     */
    /** 颜色变换是否加速（决定极暗滤镜能否安全开启）；为 false 时所有开关与滑条禁用 */
    private val supported = mutableStateOf(false)
    /** 极暗开关镜像（对应 Settings.Secure 激活键），null 表示尚未读取 */
    private val activated = mutableStateOf<Boolean?>(null)
    /** 当前调暗等级镜像，null 表示键未写过 */
    private val level = mutableStateOf<Int?>(null)
    /** 重启后是否保持极暗设置镜像 */
    private val persist = mutableStateOf<Boolean?>(null)
    /** 首次加载是否完成，用于控制「不支持」提示的显示时机 */
    private val loaded = mutableStateOf(false)

    /** 系统页可解析才给入口：极暗页在部分 ROM 上是空白页，这里只作为兜底 */
    private var systemPageAvailable = false

    /** 写键要跑 root shell，事件回调里不能 suspend：写与回读都在这个作用域里串行完成 */
    private val writer = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    /** onRefresh 的 lambda 拿不到 Context：首次加载时存下 application context 供下拉刷新复用 */
    private var appContext: Context? = null

    /** 在 IO 线程读取支持状态与三个 Settings.Secure 键，回填镜像并置 loaded；系统页可解析性只影响入口可见性。 */
    private suspend fun load(c: Context) {
        val supportedNow = withContext(Dispatchers.IO) { ExtraDimUtils.isSupported(c) }
        val activatedNow = withContext(Dispatchers.IO) { ExtraDimUtils.readActivated() }
        val levelNow = withContext(Dispatchers.IO) { ExtraDimUtils.readLevel() }
        val persistNow = withContext(Dispatchers.IO) { ExtraDimUtils.readPersist() }
        supported.value = supportedNow
        activated.value = activatedNow
        level.value = levelNow
        persist.value = persistNow
        systemPageAvailable = c.checkResolveActivity(
            "com.android.settings",
            "com.android.settings.Settings\$ReduceBrightColorsSettingsActivity",
        )
        // 放在最后：它置位时上面的镜像已就绪，避免「可用」先于「已加载」被看到
        loaded.value = true
    }

    /** 在 IO 线程写入后统一回读：键可能被系统策略拦下，界面只反映读回来的真实值 */
    private suspend fun writeAndReload(c: Context, write: () -> Boolean) {
        withContext(Dispatchers.IO) { write() }
        load(c)
    }

    /** 页面规格：进入/回前台触发 onLoad 重读键值，下拉刷新复用已保存的 application context */
    val spec = PageSpec(
        pageKey = "extra_dim",
        prefsName = SettingsPrefs,
        packName = "",
        scopes = arrayOf(),
        restartEnabled = false,
        onLoad = { c ->
            appContext = c.applicationContext
            load(c)
        },
        onRefresh = { appContext?.let { load(it) } },
    ) {
        val c = requireNotNull(context) { "PageScreen 未注入 Context" }

        group {
            switch(
                title = c.getString(R.string.extra_dim_enable),
                checked = { activated.value == true },
                summary = c.getString(R.string.extra_dim_enable_summary),
                enabled = { supported.value },
            ) { value ->
                // 先回显，回读到的真值随后覆盖；写入被挡时界面自动退回真实值
                activated.value = value
                writer.launch {
                    runCatching { writeAndReload(c) { ExtraDimUtils.writeActivated(c, value) } }
                        .onFailure { LogUtils.e(TAG, "writeActivated", "write extra dim switch failed: $it", true) }
                }
            }
            switch(
                title = c.getString(R.string.extra_dim_persist),
                checked = { persist.value == true },
                summary = c.getString(R.string.extra_dim_persist_summary),
                enabled = { supported.value },
            ) { value ->
                persist.value = value
                writer.launch {
                    runCatching { writeAndReload(c) { ExtraDimUtils.writePersist(value) } }
                        .onFailure { LogUtils.e(TAG, "writePersist", "write extra dim persist failed: $it", true) }
                }
            }
        }

        group {
            // 亮度：键里存调暗等级，滑块显示 100 - 等级（右端更亮）；拖动结束才写键（每帧写 shell 会卡手势）
            slider(
                title = c.getString(R.string.extra_dim_level),
                value = { ExtraDimUtils.levelToBrightness(level.value) },
                valueRange = ExtraDimUtils.MIN_LEVEL..ExtraDimUtils.MAX_LEVEL,
                valueLabel = { "$it%" },
                // 键还没写过时滑块按最弱档停在 100%，说明为什么拖动才会写
                summary = if (level.value == null) {
                    c.getString(R.string.extra_dim_level_follow_min)
                } else {
                    null
                },
                enabled = { supported.value },
            ) { stepped ->
                // 滑块给的是亮度，镜像状态与写键都用反向换算后的调暗等级
                val nextLevel = ExtraDimUtils.brightnessToLevel(stepped)
                level.value = nextLevel
                writer.launch {
                    runCatching { writeAndReload(c) { ExtraDimUtils.writeLevel(nextLevel) } }
                        .onFailure { LogUtils.e(TAG, "writeLevel", "write extra dim level failed: $it", true) }
                }
            }
        }

        // 提示挂在卡片之外：字号与配色由 PrefNote 统一（两条线都是说明字重 + 中性前景色）
        note(
            text = c.getString(R.string.extra_dim_unsupported),
            visible = loaded.value && !supported.value,
        )

        click(
            title = c.getString(R.string.extra_dim_open_system_page),
            trailing = { PrefRowChevron() },
            visible = systemPageAvailable,
        ) { IntentUtils(c).jumpVeryDarkMode() }
    }
}