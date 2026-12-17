@file:Suppress("unused")

package com.luckyzyx.luckytool.utils

import android.content.ComponentName
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.content.res.Configuration
import android.content.res.Resources
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.drawable.Drawable
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.os.SystemClock
import android.os.SystemProperties
import android.provider.Settings
import android.service.quicksettings.TileService
import android.text.SpannableString
import android.text.TextPaint
import android.text.style.ForegroundColorSpan
import android.util.ArrayMap
import android.util.Base64
import android.util.TypedValue
import android.view.View
import android.widget.Toast
import androidx.core.graphics.createBitmap
import androidx.core.graphics.drawable.toDrawable
import androidx.core.net.toUri
import com.drake.net.utils.withDefault
import com.highcapable.betterandroid.system.extension.component.clipboardManager
import com.highcapable.betterandroid.system.extension.component.copy
import com.highcapable.betterandroid.system.extension.component.sendBroadcast
import com.highcapable.betterandroid.ui.extension.graphics.decodeToBitmapOrNull
import com.highcapable.betterandroid.ui.extension.view.toast
import com.highcapable.kavaref.KavaRef.Companion.asResolver
import com.highcapable.kavaref.extension.classOf
import com.highcapable.yukihookapi.hook.factory.dataChannel
import com.luckyzyx.luckytool.BuildConfig
import com.luckyzyx.luckytool.IGlobalFuncController
import com.luckyzyx.luckytool.R
import com.luckyzyx.luckytool.data.DisplayMode
import com.luckyzyx.luckytool.hook.utils.MirageHangUpUtils
import com.luckyzyx.luckytool.ui.activity.MainActivity
import com.topjohnwu.superuser.Shell
import com.topjohnwu.superuser.ShellUtils
import com.topjohnwu.superuser.ipc.RootService
import org.json.JSONArray
import java.io.File
import java.util.regex.Pattern
import kotlin.math.roundToLong
import kotlin.random.Random
import kotlin.system.exitProcess

/**
 * 设备信息按字段保存，显示时再根据当前语言解析标题。
 * @property labelRes 标题的字符串资源 ID。
 * @property value 已拼好的字段值文本，空值已过滤。
 */
data class DeviceInfoEntry(val labelRes: Int, val value: String)

/**
 * 汇总设备型号、系统、版本、硬件等信息，返回供界面按行展示的条目列表。
 * [controller] 可为空（跨进程服务未连接时），缺失字段会以 "—" 占位。
 */
fun getDeviceInfoEntries(controller: IGlobalFuncController? = null): List<DeviceInfoEntry> {
    //过滤空值与字面量 "null"，全部为空时统一显示占位符
    fun value(vararg parts: String?): String = parts
        .filterNot { it.isNullOrBlank() || it.equals("null", ignoreCase = true) }
        .joinToString(" ").ifBlank { "—" }

    val serial = controller?.snInfo
    val chip = controller?.chipInfo
    val osCode = getOSVersionCode
    val osName = if (osCode > 0) runCatching { getOSVersionName(osCode) }.getOrNull()
        ?.takeUnless { it == "null" } else null
    val systemVersion = "Android ${Build.VERSION.RELEASE} (${Build.VERSION.SDK_INT})" +
            (osName?.let { " · OS $it ($osCode)" } ?: "")
    return buildList {
        add(
            DeviceInfoEntry(
                R.string.model,
                value(getFingerPrintBrand, getFingerPrintModel, getModelMarketName())
            )
        )
        add(DeviceInfoEntry(R.string.system, systemVersion))
        add(DeviceInfoEntry(R.string.version, value(controller?.otaVersion)))
        add(
            DeviceInfoEntry(
                R.string.product,
                value(
                    Build.PRODUCT,
                    Build.DEVICE,
                    controller?.cpuInfo,
                    controller?.prjNameInfo,
                    controller?.slotInfo
                )
            )
        )
        add(
            DeviceInfoEntry(
                R.string.build_version,
                value(Build.DISPLAY, getManifestEndVersion(controller?.manifestVersion))
            )
        )
        add(DeviceInfoEntry(R.string.flash, value(controller?.flashInfo)))
        //SN 与芯片信息相同时合并成一行，否则拆开分别展示，避免同一值重复出现
        if (serial == chip) {
            add(DeviceInfoEntry(R.string.home_device_pas, value(controller?.pcbInfo, serial)))
        } else {
            add(DeviceInfoEntry(R.string.home_device_pos, value(controller?.pcbInfo)))
            add(DeviceInfoEntry(R.string.home_device_sas, value(serial, chip)))
        }
    }
}

/** 获取设备信息的文本表示，供日志等纯文本场景使用。 */
fun Context.getDeviceInfo(
    controller: IGlobalFuncController? = null, isLog: Boolean = false
): String = buildList {
    //日志场景额外附带模块/框架/设备标识行，界面展示时不需要这些调试信息
    if (isLog) {
        add("${getString(R.string.module_version)} $getVersionName($getVersionCode)")
        add(DeviceUtils.getRootVersion(this@getDeviceInfo))
        add(DeviceUtils.getFrameWorkVersion(this@getDeviceInfo))
    }
    getDeviceInfoEntries(controller).forEach { add("${getString(it.labelRes)}: ${it.value}") }
    if (isLog) {
        add(getMyManifesstVersion())
        add(DeviceUtils.getGuid())
        add(DeviceUtils.getRecruitId())
        add(DeviceUtils.getRegisterId())
    }
}.joinToString("\n")

/**
 * 检测包名是否存在
 * @receiver Context
 * @param packName String
 * @return Boolean
 */
fun Context.checkPackName(packName: String): Boolean {
    return PackageUtils(packageManager).getPackageInfo(packName, 0) != null
}

/**
 * 判断Activity是否存在
 * @receiver Context
 * @param intent Intent
 * @return Boolean
 */
fun Context.checkResolveActivity(intent: Intent): Boolean = safeOfFalse {
    return PackageUtils(packageManager).resolveActivity(intent, 0) != null
}

/**
 * 判断Activity是否存在
 * @receiver Context
 * @param packName String
 * @param className String
 * @return Boolean
 */
fun Context.checkResolveActivity(packName: String, className: String): Boolean = safeOfFalse {
    return checkResolveActivity(Intent().setClassName(packName, className))
}

/**
 * 跳转到APP
 * @receiver Context
 * @param packNames Array<String>
 */
fun Context.openApp(packNames: Array<String>) {
    openApp(packNames.firstOrNull())
}

/**
 * 跳转到APP
 * @receiver Context
 * @param packName String
 */
fun Context.openApp(packName: String?) {
    //包名为空说明调用方没有目标应用，直接跳过
    if (packName.isNullOrBlank()) return
    PackageUtils(packageManager).getLaunchIntentForPackage(packName)?.apply {
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        addFlags(Intent.FLAG_ACTIVITY_MULTIPLE_TASK)
        addFlags(Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
        startActivity(this)
    }
}

/**
 * Toast快捷方法
 * @receiver Context
 * @param id Int
 * @param long Boolean?
 */
fun Context.showToast(id: Int, long: Boolean? = false) {
    showToast(getString(id), long)
}

/** 弹出 Toast；[long] 为 true 时使用长时长。 */
fun Context.showToast(msg: String, long: Boolean? = false) = if (long == true) {
    toast(msg, Toast.LENGTH_LONG)
} else {
    toast(msg)
}

/** 获取内置的自定义刷新率档位列表（30/60/90/120/144 Hz）。 */
fun getFpsMode1(): ArrayList<Any?> {
    return ArrayList<Any?>().apply {
        add(0, DisplayMode(0, refreshRate = 30.0F))
        add(1, DisplayMode(1, refreshRate = 60.0F))
        add(2, DisplayMode(2, refreshRate = 90.0F))
        add(3, DisplayMode(3, refreshRate = 120.0F))
        add(4, DisplayMode(4, refreshRate = 144.0F))
    }
}

/**
 * 通过 shell 查询设备支持的 DisplayMode 并解析成对象列表。
 * 每行格式为 DisplayMode{id=..., width=..., ...}，解析不到的字段保留默认值。
 */
fun getFpsMode2(): ArrayList<DisplayMode> {
    val list = ArrayList<DisplayMode>()
    val shellResults = ArrayList<String>()
    val command = CommandUtils.getFpsMode2
    Shell.cmd(command).to(shellResults).exec()
    shellResults.forEachIndexed { index, mode ->
        shellResults[index] = mode.replaceSpace.removePrefix("DisplayMode{").removeSuffix("}")
    }
    shellResults.forEach {
        val displayMode = DisplayMode()
        it.split(",").forEachIndexed { _, mode ->
            if (!mode.contains("=")) return@forEachIndexed
            val key = mode.substringBefore("=")
            val value = mode.substringAfter("=")
            when (key) {
                "id" -> displayMode.id = value.toInt()
                "width" -> displayMode.width = value.toInt()
                "height" -> displayMode.height = value.toInt()
                "xDpi" -> displayMode.xDpi = value.toFloat()
                "yDpi" -> displayMode.yDpi = value.toFloat()
                "refreshRate" -> displayMode.refreshRate = value.toFloat()
            }
        }
        list.add(displayMode)
    }
    return list
}

/**
 * 设置刷新率
 * @param context Context
 * @param refresh String?
 * @param name String
 */
/** 把最小与峰值刷新率同时设为 [refresh]。 */
fun setRefresh(context: Context, name: String, refresh: String?) {
    setParameter(context, name, "min_refresh_rate", refresh)
    setParameter(context, name, "peak_refresh_rate", refresh)
}

/** 分别设置最小与峰值刷新率。 */
fun setRefresh(context: Context, name: String, minRefresh: String?, peakRefresh: String?) {
    setParameter(context, name, "min_refresh_rate", minRefresh)
    setParameter(context, name, "peak_refresh_rate", peakRefresh)
}

/**
 * 向系统设置写入一条刷新率参数；写入异常时弹 Toast 提示失败。
 * [name] 仅用于失败提示，[key] 与 [value] 才是写入 settings/system 的键值。
 */
fun setParameter(context: Context, name: String, key: String?, value: String?) {
    val contentResolver = context.contentResolver
    safeOf({
        context.showToast("apply $name Hz failed!")
    }) {
        val contentValues = ContentValues(2)
        contentValues.put("name", key)
        contentValues.put("value", value)
        contentResolver.insert("content://settings/system".toUri(), contentValues)
//        context.toast("apply $name Hz success!")
    }
}

/**
 * 获取机型市场名
 * @return String?
 */
fun getModelMarketName(): String? {
    return SystemProperties.get("ro.vendor.oplus.market.name")
}

/**
 * 获取MyManifest版本
 * @return String?
 */
fun getMyManifesstVersion(): String {
    val str = SystemProperties.get("ro.oplus.image.my_manifest.version", "")
    val str2 = SystemProperties.get("ro.oplus.version.my_manifest", "")
//            return SystemProperties.get("ro.build.version.ota", "null")
    return str.ifBlank { str2.ifBlank { "null" } }
}

/**
 * 获取prop数据
 * @param key String
 * @return String
 */
fun getProp(key: String): String = ShellUtils.fastCmd("${CommandUtils.getprop} $key").let {
    if (it.isBlank()) "null" else formatSpace(it)
}

/**
 * 获取prop数据
 * @param key String
 * @return String
 */
fun getProp(key: String, def: String): String =
    ShellUtils.fastCmd("${CommandUtils.getprop} $key").let {
        if (it.isBlank()) def else formatSpace(it)
    }

/**
 * 发送广播以关闭折叠面板
 *
 * 不退回 startActivityAndCollapse(Intent)：该重载自 targetSdk 34 起必定抛异常，
 * 而 sendBroadcast 在无接收者时并不会抛异常，退回路径本来不可达。
 * @receiver TileService
 */
fun TileService.closeCollapse() {
    try {
        sendBroadcast { action = "LuckyTool_CloseCollapse" }
    } catch (_: Exception) {

    }
}

/**
 * 正常编码中一般只会用到 [dp]/[sp] ;
 * 其中[dp]/[sp] 会根据系统分辨率将输入的dp/sp值转换为对应的px
 */
val Float.dp: Float // [xxhdpi](360 -> 1080)
    get() = TypedValue.applyDimension(
        TypedValue.COMPLEX_UNIT_DIP, this, Resources.getSystem().displayMetrics
    )

/** Int 型 dp 值换算为像素（取整）。 */
val Int.dp: Int
    get() = TypedValue.applyDimension(
        TypedValue.COMPLEX_UNIT_DIP,
        this.toFloat(),
        Resources.getSystem().displayMetrics
    ).toInt()

/** 浮点 sp 值按系统字体缩放换算为像素。 */
val Float.sp: Float // [xxhdpi](360 -> 1080)
    get() = TypedValue.applyDimension(
        TypedValue.COMPLEX_UNIT_SP, this, Resources.getSystem().displayMetrics
    )

/** Int 型 sp 值换算为像素（取整）。 */
val Int.sp: Int
    get() = TypedValue.applyDimension(
        TypedValue.COMPLEX_UNIT_SP,
        this.toFloat(),
        Resources.getSystem().displayMetrics
    ).toInt()

/**
 * 复制到剪贴板
 * @receiver Context
 * @param string CharSequence
 */
fun Context.copyStr(string: CharSequence) {
    clipboardManager.copy(string, null)
}

/**
 * Base64转Bitmap图片
 * @param code String
 * @return Bitmap?
 */
fun base64ToBitmap(code: String): Bitmap? {
    //输入为 data URL 时截取逗号后的 Base64 负载再解码
    val decode: ByteArray = Base64.decode(code.split(",")[1], Base64.DEFAULT)
    return decode.decodeToBitmapOrNull(0, decode.size)
}

/**
 * 格式化Summary添加逗号
 * @param string Array<out String?>
 * @return String
 */
fun arraySummaryDot(vararg string: String?): String {
    return formatStringAuto(string.toList(), ",", false)
}

/**
 * 格式化Summary添加换行
 * @param strings Array<out String?>
 * @return String
 */
fun arraySummaryLine(vararg strings: String?): String {
    return formatStringAuto(strings.toList(), "\n", false)
}

/**
 * 格式化Summary添加冒号
 * @param string Array<out String?>
 * @return String
 */
fun getColonSummary(vararg string: String?): String {
    return formatStringAuto(string.toList(), ": ", false)
}

/**
 * 获取指定长度随机字符串
 * @param length Int 长度
 * @return String
 */
fun getRandomString(length: Int): String {
    val random = Random
    val sb = StringBuffer()
    for (i in 0 until length) {
        //在数字下标 0/1/2 中随机选一类，分别生成大写字母、小写字母或数字
        val number: Int = random.nextInt(3)
        var result: Long
        when (number) {
            0 -> {
                result = (Math.random() * 25 + 65).roundToLong()
                sb.append(Char(result.toUShort()).toString())
            }

            1 -> {
                result = (Math.random() * 25 + 97).roundToLong()
                sb.append(Char(result.toUShort()).toString())
            }

            2 -> sb.append(java.lang.String.valueOf(Random.nextInt(10)))
        }
    }
    return sb.toString()
}

/**
 * Hex To Byte
 */
fun hexToByte(inHex: String): Byte {
    return inHex.toInt(16).toByte()
}

/**
 * Base64加密
 * @param string String
 * @return String
 */
fun base64Encode(string: String): String {
    return Base64.encodeToString(string.toByteArray(), Base64.DEFAULT)
}

/**
 * Base64解密
 * @param string String
 * @return String
 */
fun base64Decode(string: String): String {
    return String(Base64.decode(string, Base64.DEFAULT))
}

/**
 * 判断语言首选项是否为中文
 * @param context Context
 * @return Boolean
 */
fun isZh(context: Context): Boolean {
    val locale = context.resources.configuration.locales
    val language = locale[0].language
    return language.endsWith("zh")
}

/**
 * 获取Apk绝对路径
 * @param packName String 包名
 * @return ArrayMap<String, String>
 */
fun getPackageAbsolutePath(
    packName: String, ignoreCase: Boolean = false
): ArrayMap<String, String> {
    val map = ArrayMap<String, String>()
    val list = ArrayList<String>()
    Shell.cmd(
        "${CommandUtils.pmlist} -f | ${CommandUtils.grep} $packName" + if (ignoreCase) " -i" else ""
    ).to(list).exec()
    list.forEachIndexed { _, str ->
        //每行形如 package:/data/app/xxx=com.xxx，最后一个等号后是包名、前面是 apk 路径
        val pack = str.replace("package:", "")
        val key = pack.substringAfterLast("=")
        val value = pack.substringBeforeLast("=")
        map[key] = value
    }
    return map
}

/**
 * 获取Apk绝对目录
 * @param packName String
 * @param ignoreCase Boolean
 * @return ArrayMap<String, String>
 */
fun getPackageAbsoluteDir(
    packName: String, ignoreCase: Boolean = false
): ArrayList<String> {
    val list = ArrayList<String>()
    Shell.cmd(
        "${CommandUtils.findapp} -type d -${if (ignoreCase) "iname" else "name"} \"*${packName}*\" -print"
    ).to(list).exec()
    return list
}

/**
 * 根据包名卸载APP
 * @param packName String
 * @param userId String? 0/999
 */
fun uninstallApp(packName: String, userId: String? = "") {
    ShellUtils.fastCmd("${CommandUtils.pmuninstall} $packName ${if (userId.isNullOrEmpty()) "" else "--user $userId"}")
}

/**
 * 强制删除APP
 * @param packName String 包名
 */
fun forceUninstallApp(packName: String) {
    getPackageAbsolutePath(packName).forEach { (k, v) ->
        //只处理包名完全匹配的条目，避免误删同前缀应用
        if (k == packName) ShellUtils.fastCmd(
            "${CommandUtils.chattr} -i -a $v",
            "${CommandUtils.rmrf} $v"
        )
    }
}

/**
 * 卸载模块
 */
suspend fun Context.removeModule() {
    getUsers().forEach { uninstallApp(BuildConfig.APPLICATION_ID, it) }
    getUsers().forEach { uninstallApp(packageName, it) }
    forceUninstallApp(BuildConfig.APPLICATION_ID)
    forceUninstallApp(packageName)
}

/**
 * 退出模块
 * @receiver Context
 */
fun Context.exitModule() {
    (this as MainActivity).finishAndRemoveTask()
    exitProcess(0)
}

/**
 * 绑定RootService反射服务
 * @receiver Context
 * @param serviceClazz Class<*>
 * @param onConnected Function2<ComponentName?, IBinder?, Unit>
 * @param onDisconnected Function1<ComponentName?, Unit>
 */
fun Context.bindRootService(
    serviceClazz: Class<*>,
    onConnected: (ComponentName?, IBinder?) -> Unit,
    onDisconnected: (ComponentName?) -> Unit = {}
) {
    val intent = Intent(this, serviceClazz)
    val serviceConnection = object : ServiceConnection {
        override fun onServiceConnected(componentName: ComponentName?, iBinder: IBinder?) {
            //连接建立后把 Binder 与组件名转交调用方处理
            onConnected(componentName, iBinder)
        }

        override fun onServiceDisconnected(componentName: ComponentName?) {
            //连接断开时通知调用方，由调用方决定后续重连
            onDisconnected(componentName)
        }
    }
    RootService.bind(intent, serviceConnection)
}

/**
 * 获取刷新率显示状态
 * @return Boolean
 */
fun getRefreshRateStatus(): Boolean = safeOfFalse {
//    Result: Parcel(NULL)
//    Result: Parcel(00000000    '....')
    val command = CommandUtils.getRefreshRateStatus
    val result = ShellUtils.fastCmd(command)
    //无输出或内核拒绝执行时按关闭处理
    if (result.isBlank()) return@safeOfFalse false
    return !result.contains("Operation not permitted", true) &&
            when (result.filterNumber.toIntOrNull()) {
                0 -> false
                1 -> true
                else -> false
            }
}

/**
 * 设置刷新率显示状态
 * @param status Boolean
 */
fun showRefreshRate(status: Boolean) {
    var command = CommandUtils.showRefreshRate
    command += if (status) "1" else "0"
    ShellUtils.fastCmd(command)
}

/**
 * 获取屏幕状态
 * (true -> 竖屏 ORIENTATION_PORTRAIT)
 * (false -> 横屏 ORIENTATION_LANDSCAPE)
 * @param view View/Context/Resources
 * @param result Function1<Boolean, Unit>
 */
fun getScreenOrientation(view: View, result: (Boolean) -> Unit) {
    getScreenOrientation(view.resources) { result(it) }
}

/**
 * 获取屏幕状态
 * (true -> 竖屏 ORIENTATION_PORTRAIT)
 * (false -> 横屏 ORIENTATION_LANDSCAPE)
 * @param context View/Context/Resources
 * @param result Function1<Boolean, Unit>
 */
fun getScreenOrientation(context: Context, result: (Boolean) -> Unit) {
    getScreenOrientation(context.resources) { result(it) }
}

/**
 * 获取屏幕状态
 * (true -> 竖屏 ORIENTATION_PORTRAIT)
 * (false -> 横屏 ORIENTATION_LANDSCAPE)
 * @param resource View/Context/Resources
 * @param result Function1<Boolean, Unit>
 */
fun getScreenOrientation(resource: Resources, result: (Boolean) -> Unit) {
    val mConfiguration: Configuration = resource.configuration
    //只回调明确的横竖屏方向，未定义方向时保持静默
    if (mConfiguration.orientation == Configuration.ORIENTATION_PORTRAIT) {
        result(true)
    }
    if (mConfiguration.orientation == Configuration.ORIENTATION_LANDSCAPE) {
        result(false)
    }
}

/**
 * 获取设备用户
 * @return Array<String>
 */
suspend fun getUsers(): Array<String> {
    val command = CommandUtils.getUsers
    return withDefault {
        ShellUtils.fastCmd(command).let {
            if (it.isNotBlank()) {
                it.replaceSpace.split(",").toTypedArray()
            } else arrayOf()
        }
    }
}

/**
 * 获取文本颜色(ColorSpan)
 * @param char CharSequence
 * @return Int? 返回Span数组中下标为0的前景色
 */
fun getCharColor(char: CharSequence): Int? {
    val sp = SpannableString(char)
    val colorSpan = sp.getSpans(0, sp.length, classOf<ForegroundColorSpan>())
    //取首个 ForegroundColorSpan 的前景色，没有 Span 时返回 null 由调用方走默认色
    return if (colorSpan != null && colorSpan.isNotEmpty()) colorSpan[0].foregroundColor else null
}

/**
 * 获取文本Span数组
 * @param char CharSequence
 * @return Array<out ForegroundColorSpan>?
 */
fun getCharSpans(char: CharSequence): Array<out ForegroundColorSpan>? {
    val colorSpans = SpannableString(char).getSpans(0, char.length, classOf<ForegroundColorSpan>())
    return if (colorSpans == null || colorSpans.isEmpty()) null else colorSpans
}

/** 校验运行中模块的包名与版本是否与已安装包一致，不一致说明已被覆盖升级，需退出重新加载。 */
fun Context.verityPackage() = safeOf({ exitModule() }) {
    val packInfo =
        PackageUtils(packageManager).getPackageInfo(BuildConfig.APPLICATION_ID, 0) ?: return@safeOf
    if (packInfo.packageName != packageName || packInfo.versionName != getVersionName || packInfo.longVersionCode != getVersionCode.toLong()) {
        //任一标识不一致都说明当前进程仍是旧代码，退出模块避免界面与逻辑错位
        exitModule()
    }
}

/**
 * 判断是否MTK机型
 */
val isMTK get() = Pattern.compile("mt[0-9]*").matcher(Build.HARDWARE).find()

/**
 * 获取系统当前小时格式
 * @receiver Context
 * @return Boolean
 */
val Context.is24
    get() = Settings.System.getString(
        contentResolver, Settings.System.TIME_12_24
    ) == "24"

/**
 * 调用锁屏事件 (反射)
 * @param context Context
 */
fun closeScreen(context: Context) {
    val service = context.getSystemService(classOf<PowerManager>())
    service.asResolver().firstMethod {
        name = "goToSleep"
        parameters(Long::class)
    }.invoke(SystemClock.uptimeMillis())
}

/** 将当前 logcat 快照导出到 [file]；创建文件或执行命令失败时记日志并返回 false。 */
fun logcatToFile(file: File): Boolean {
    return try {
        if (!file.exists()) file.createNewFile()
        ShellUtils.fastCmdResult("${CommandUtils.logcat} -d -f ${file.absolutePath}")
    } catch (e: Exception) {
        //导出失败不向上抛，由调用方按返回值提示
        LogUtils.e("logcatToFile", "logcat", "$e", true)
        false
    }
}

/**
 * 把键值写入 ModulePrefs，与宿主侧 Channel.wait 读的是同一份数据。
 * @param packName 原 dataChannel 目标包，现仅作兼容保留（不再按包路由）
 */
fun Context.sendPrefsValue(packName: String, key: String, newValue: Any) {
    // dataChannel 同样跨进程：集合不能把 Kotlin 单例实现（emptySet()/emptyList()）送过去，
    // 统一复制成 java.util 实现后传输（值类型与语义不变）
    val safeValue = when (newValue) {
        is Set<*> -> HashSet(newValue)
        is List<*> -> ArrayList(newValue)
        else -> newValue
    }
    dataChannel(packName).put(key, safeValue)
}

/**
 * 只有 key、没有值的 dataChannel put(key) 在 remote prefs 侧没有对应操作；
 * 键值本身由调用方的 putXxx(ModulePrefs, ...) 已写入，本函数保留为兼容空操作。
 */
fun Context.sendPrefsKey(packName: String, key: String) {
    dataChannel(packName).put(key)
}

/**
 * 逆转字符串数组
 * @param str
 * @return
 */
fun stringReverse(str: String): String {
    return str.toList().reversed().toString().replaceSpace.replace(",", "").replace("[", "")
        .replace("]", "")
}

/**
 * 打开链接
 * @receiver Context
 * @param url String
 */
fun Context.openUrl(url: String) {
    startActivity(Intent(Intent.ACTION_VIEW, url.toUri()))
}

/**
 * JSON数组转字符串数组
 * @receiver JSONArray
 * @return ArrayList<String>
 */
fun JSONArray.toStringList(): ArrayList<String> {
    val list = ArrayList<String>()
    if (length() <= 0) return list
    for (i in 0 until length()) {
        val str = optString(i)
        //跳过空白项，避免生成空标题
        if (str.isNotBlank()) list.add(str)
    }
    return list
}

/**
 * 数组字符串转数组
 * @receiver String
 * @return ArrayList<String>
 */
fun String.convertList(): ArrayList<String> {
    val list = ArrayList<String>()
    if (startsWith("[") && endsWith("]")) {
        //仅接受 [a, b] 形式的字符串；其它文本返回空列表
        val tmp = replaceSpace.removePrefix("[").removeSuffix("]").split(",")
        list.addAll(tmp)
    }
    return list
}

/** 取 manifest 版本号末两段拼成展示文本；输入为空或不足两段时返回空串。 */
fun getManifestEndVersion(string: String?): String {
    if (string.isNullOrBlank()) return ""
    string.split(".").apply {
        return if (size < 2) ""
        else "${this[lastIndex - 1]} ${this[lastIndex]}"
    }
}

/**
 * 启动后台运行
 * @param intent Intent
 */
fun startMirageWindow(intent: Intent?): Int = MirageHangUpUtils.startMirageWindow(intent)

/**
 * 按官方技术图标的尺寸把充电技术名称绘制成 drawable
 *
 * 官方技术图标是固定尺寸的矢量图 (如 os15_charge_tech_super_vooc_en 为 78x12dp),
 * 它决定这一行的占位与瓦数胶囊的位置; 模块取到的名称长短不一, 所以 drawable 固定为
 * [width]x[height], 字号按两个方向中较小的一档缩放, 名称再长也只往里缩, 不撑开这一行.
 * [width] 或 [height] 传 0 表示没有官方图标可参考, 此时退化为按墨迹尺寸绘制.
 */
fun createTextDrawable(context: Context, text: String, width: Int, height: Int): Drawable {
    val paint = TextPaint().apply {
        color = Color.WHITE // 技术名称与官方图标同为白色
        textSize = 14F.dp
        isAntiAlias = true
        textAlign = Paint.Align.LEFT
    }

    //先按初始字号量墨迹, 再按目标尺寸反推字号
    val ink = Rect()
    paint.getTextBounds(text, 0, text.length, ink)
    val padding = 1F.dp //留出抗锯齿与官方图标四周的空白
    val boxWidth = width.takeIf { it > 0 } ?: (paint.measureText(text) + padding * 2).toInt()
    val boxHeight = height.takeIf { it > 0 } ?: (ink.height() + padding * 2).toInt()
    val contentWidth = boxWidth - padding * 2
    val contentHeight = boxHeight - padding * 2
    if (ink.width() > 0 && ink.height() > 0 && contentWidth > 0 && contentHeight > 0) {
        paint.textSize *= minOf(
            contentWidth / ink.width(),
            contentHeight / ink.height()
        )
    }

    paint.getTextBounds(text, 0, text.length, ink)
    val bitmap = createBitmap(boxWidth.coerceAtLeast(1), boxHeight.coerceAtLeast(1))
    val canvas = Canvas(bitmap)
    //整体居中: 墨迹宽高之外的空白两侧对称, 换文案也不会左右跳
    val x = (boxWidth - paint.measureText(text)) / 2F - ink.left
    val y = (boxHeight - ink.height()) / 2F - ink.top
    canvas.drawText(text, x, y, paint)

    return bitmap.toDrawable(context.resources)
}

/** 判断该包是否系统应用（FLAG_SYSTEM）；缺少 applicationInfo 时返回 false。 */
fun PackageInfo.isSystem(): Boolean {
    val appInfo = applicationInfo ?: return false
    return appInfo.flags and ApplicationInfo.FLAG_SYSTEM == 1
}