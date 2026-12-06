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

/** 设备信息按字段保存，显示时再根据当前语言解析标题。 */
data class DeviceInfoEntry(val labelRes: Int, val value: String)

fun getDeviceInfoEntries(controller: IGlobalFuncController? = null): List<DeviceInfoEntry> {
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

fun Context.showToast(msg: String, long: Boolean? = false) = if (long == true) {
    toast(msg, Toast.LENGTH_LONG)
} else {
    toast(msg)
}

/**
 * 获取自定义刷新率
 * @return [List]
 */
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
 * 获取设备刷新率
 * @receiver Context
 * @return Array<String>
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
fun setRefresh(context: Context, name: String, refresh: String?) {
    setParameter(context, name, "min_refresh_rate", refresh)
    setParameter(context, name, "peak_refresh_rate", refresh)
}

fun setRefresh(context: Context, name: String, minRefresh: String?, peakRefresh: String?) {
    setParameter(context, name, "min_refresh_rate", minRefresh)
    setParameter(context, name, "peak_refresh_rate", peakRefresh)
}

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

val Int.dp: Int
    get() = TypedValue.applyDimension(
        TypedValue.COMPLEX_UNIT_DIP,
        this.toFloat(),
        Resources.getSystem().displayMetrics
    ).toInt()

val Float.sp: Float // [xxhdpi](360 -> 1080)
    get() = TypedValue.applyDimension(
        TypedValue.COMPLEX_UNIT_SP, this, Resources.getSystem().displayMetrics
    )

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
            onConnected(componentName, iBinder)
        }

        override fun onServiceDisconnected(componentName: ComponentName?) {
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

fun Context.verityPackage() = safeOf({ exitModule() }) {
    val packInfo =
        PackageUtils(packageManager).getPackageInfo(BuildConfig.APPLICATION_ID, 0) ?: return@safeOf
    if (packInfo.packageName != packageName || packInfo.versionName != getVersionName || packInfo.longVersionCode != getVersionCode.toLong()) {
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

fun logcatToFile(file: File): Boolean {
    return try {
        if (!file.exists()) file.createNewFile()
        ShellUtils.fastCmdResult("${CommandUtils.logcat} -d -f ${file.absolutePath}")
    } catch (e: Exception) {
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
        val tmp = replaceSpace.removePrefix("[").removeSuffix("]").split(",")
        list.addAll(tmp)
    }
    return list
}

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

fun PackageInfo.isSystem(): Boolean {
    val appInfo = applicationInfo ?: return false
    return appInfo.flags and ApplicationInfo.FLAG_SYSTEM == 1
}