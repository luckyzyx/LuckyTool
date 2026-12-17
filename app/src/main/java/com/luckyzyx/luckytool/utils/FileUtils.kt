package com.luckyzyx.luckytool.utils

import android.content.ContentResolver
import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.database.Cursor
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Environment
import android.os.SystemClock
import android.provider.DocumentsContract
import android.provider.MediaStore
import android.provider.Settings
import android.text.TextUtils
import android.util.ArrayMap
import androidx.core.content.FileProvider
import androidx.core.net.toUri
import com.luckyzyx.luckytool.BuildConfig
import com.luckyzyx.luckytool.data.MemcConfigActivity
import com.luckyzyx.luckytool.data.MemcConfigPackage
import com.topjohnwu.superuser.ShellUtils
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserException
import java.io.BufferedReader
import java.io.File
import java.io.FileInputStream
import java.io.FileNotFoundException
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.InputStreamReader
import java.io.OutputStream

/**
 * 文件操作工具集合。
 *
 * 覆盖应用私有缓存/下载目录的获取、content URI 路径解析、流复制、文本与 XML 读取、
 * 文件分享、root 强制删除，以及 Uri 授权等场景。涉及外部存储或 Shell 的接口需留意调用线程与权限。
 */
@Suppress("MemberVisibilityCanBePrivate")
object FileUtils {

    /**
     * 拼接应用私有 cache 目录下的子项。
     *
     * 只拼接路径、不创建文件或目录。
     * @param child 相对于 cacheDir 的子路径名
     * @return 指向 `cacheDir/child` 的 File 对象
     */
    fun Context.cacheChild(child: String): File {
        return File(cacheDir.path, child)
    }

    /**
     * 把 DocumentsProvider 返回的 content URI 解析为文件系统路径。
     *
     * 支持外部存储、下载、媒体三类文档提供者；仅处理 `content` scheme 且被标记为文档 URI 的情况。
     * Downloads 中 `msf:` 文档会先复制到应用缓存再返回缓存路径；外部存储中非 primary 卷返回字面量 "null"。
     * @param context 用于访问 ContentResolver 与判断文档 URI
     * @param uri 待解析的 content URI
     * @return 文件路径字符串；无法解析时返回 null 或 "null"（取决于分支）
     */
    fun getDocumentPath(context: Context, uri: Uri): String? {
        if (ContentResolver.SCHEME_CONTENT != uri.scheme) return null
        if (!DocumentsContract.isDocumentUri(context, uri)) return null
        val authority = when (uri.authority) {
            "com.android.externalstorage.documents" -> "ExternalStorageDocument"
            "com.android.providers.downloads.documents" -> "DownloadsDocument"
            "com.android.providers.media.documents" -> "MediaDocument"
            else -> null
        }
        when (authority) {
            "ExternalStorageDocument" -> {
                // ExternalStorageProvider：docId 形如 primary:相对路径
                val docId = DocumentsContract.getDocumentId(uri)
                val docArray = docId.split(":")
                val type = docArray[0]
                val dir = docArray[1]
                if ("primary" != type) return "null"
                return Environment.getExternalStorageDirectory().path + "/" + dir
            }

            "DownloadsDocument" -> {
                // DownloadsProvider：raw: 直接是路径，msf: 需经缓存中转，其余用 public_downloads 查询
                val docId = DocumentsContract.getDocumentId(uri)
                if (TextUtils.isEmpty(docId)) return "null"
                return if (docId.startsWith("raw:")) {
                    docId.replaceFirst("raw:", "")
                } else if (docId.contains("msf:")) {
                    getMSMCacheFile(context, uri)?.path ?: "null"
                } else {
                    val contentUri = ContentUris.withAppendedId(
                        "content://downloads/public_downloads".toUri(), ContentUris.parseId(uri)
                    )
                    getDataColumn(context, contentUri, null, null)
                }
            }

            "MediaDocument" -> {
                // MediaProvider：docId 形如 image:123，按类型映射到 MediaStore 对应表
                val docId = DocumentsContract.getDocumentId(uri)
                val docArray = docId.split(":")
                val contentUri: Uri? = when (docArray[0]) {
                    "image" -> MediaStore.Images.Media.EXTERNAL_CONTENT_URI
                    "video" -> MediaStore.Video.Media.EXTERNAL_CONTENT_URI
                    "audio" -> MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
                    else -> null
                }
                val selection = "_id=?"
                val selectionArgs = arrayOf(docArray[1])
                return getDataColumn(context, contentUri, selection, selectionArgs)
            }
        }
        return null
    }

    /**
     * 查询指定 content URI 的 `_data` 列（文件落盘路径）。
     *
     * @param context 用于访问 ContentResolver
     * @param uri 要查询的 content URI；为 null 时直接返回 null
     * @param selection 查询条件，可为 null
     * @param selectionArgs 查询参数，可为 null
     * @return 第一行的 `_data` 值；无结果或异常时返回 null
     */
    fun getDataColumn(
        context: Context, uri: Uri?, selection: String?, selectionArgs: Array<String>?
    ): String? {
        if (uri == null) return null

        var cursor: Cursor? = null
        val column = "_data"
        val projection = arrayOf(column)
        try {
            cursor = context.contentResolver.query(uri, projection, selection, selectionArgs, null)
            if (cursor != null && cursor.moveToFirst()) {
                val columnIndex: Int = cursor.getColumnIndexOrThrow(column)
                return cursor.getString(columnIndex)
            }
        } finally {
            cursor?.close()
        }
        return null
    }

    /**
     * 把 `msf:` 类型的下载文档复制到应用私有缓存，返回缓存文件。
     *
     * 缓存目录为外部存储 `Download/LuckyTool/cache`，写入 `.nomedia` 避免被图库扫描；
     * 文件名取 uptimeMillis 加由 MIME 类型推断的后缀（默认 png）。
     * 该过程有 IO 与权限要求，应在后台线程调用。
     * @param context 用于访问 ContentResolver 与解析 MIME 类型
     * @param uri 需要复制的 content URI
     * @return 复制后的缓存文件；复制失败时为 null
     */
    fun getMSMCacheFile(context: Context, uri: Uri): File? {
        val toolDir = checkDownloadDir(context, "LuckyTool")
        val dir = File(toolDir, "cache").apply {
            if (isFile) delete()
            if (!exists()) mkdirs()
        }
        File(dir, ".nomedia").apply {
            if (!exists()) createNewFile()
        }
//        LogUtils.d("getMSMCacheFile", "uri", uri.toString(), true)
        val fileType = context.contentResolver.getType(uri)?.split("/")?.get(1) ?: "png"
//        LogUtils.d("getMSMCacheFile", "fileType", fileType, true)
        val fileName = SystemClock.uptimeMillis().toString() + "." + fileType
        val file = File(dir, fileName)
//        LogUtils.d("getMSMCacheFile", "file", file.path, true)
        return copyUriToFile(context, uri, file)
    }

    /**
     * 在应用缓存目录（`Download/LuckyTool/cache`）创建一个带时间戳的缓存文件对象，并放入 `.nomedia`。
     *
     * 只返回 File 对象，不写入内容；同一毫秒内多次调用可能得到同名文件。
     * @param context 用于定位外部存储与检查权限
     * @param suffix 文件名后缀（不含点），如 "log"、"xml"
     * @return 目标缓存文件（尚未创建）
     */
    fun createCacheFile(context: Context, suffix: String): File {
        val toolDir = checkDownloadDir(context, "LuckyTool")
        val dir = File(toolDir, "cache").apply {
            if (isFile) delete()
            if (!exists()) mkdirs()
        }
        File(dir, ".nomedia").apply {
            if (!exists()) createNewFile()
        }
        val fileName = SystemClock.uptimeMillis().toString() + "." + suffix
        return File(dir, fileName)
    }

    /**
     * 把 content URI 的内容复制到 [outputFile]。
     *
     * 先尝试按真实路径直接 copyTo（快路径），失败再通过 ContentResolver 打开输入流复制；
     * 两步都可能失败，此时返回 null，不向调用方抛异常。
     * @param context 用于访问 ContentResolver
     * @param uri 源 URI
     * @param outputFile 目标文件，存在时会被覆盖
     * @return 复制成功的输出文件；两条路径都失败时为 null
     */
    fun copyUriToFile(context: Context, uri: Uri, outputFile: File): File? {
        try {
            getUriPath(context, uri)?.let {
//                LogUtils.d("getMSMCacheFile", "getUriPath", it, true)
                val target = File(it).copyTo(outputFile, true)
                if (target.exists()) return target
            }
        } catch (e: Exception) {
//            LogUtils.d("getMSMCacheFile", "uri to file copyTo", e.toString(), true)
        }
        try {
            context.contentResolver.openInputStream(uri)?.let {
                return copyStreamToFile(it, outputFile)
            }
        } catch (e: FileNotFoundException) {
//            LogUtils.d("getMSMCacheFile", "copyUriToFile", e.toString(), true)
        }
        return null
    }

    /**
     * 把输入流完整复制到 [outputFile]，并关闭输入、输出流。
     *
     * 使用 4KB 缓冲区循环读写直到 EOF，完成后 flush。
     * @param inputStream 源输入流（会被关闭）
     * @param outputFile 目标文件（存在则覆盖）
     * @return 复制完成的目标文件
     */
    fun copyStreamToFile(inputStream: InputStream, outputFile: File): File {
        inputStream.use { input ->
            val outputStream = FileOutputStream(outputFile)
            outputStream.use { output ->
                val buffer = ByteArray(4 * 1024) // buffer size
                while (true) {
                    val byteCount = input.read(buffer)
                    if (byteCount < 0) break
                    output.write(buffer, 0, byteCount)
                }
                output.flush()
            }
        }
        return outputFile
    }

    /**
     * 把输入流原样复制到输出流，并关闭两个流。
     *
     * 使用 4KB 缓冲区循环读写直到 EOF，完成后 flush。
     * @param inputStream 源输入流（会被关闭）
     * @param outputStream 目标输出流（会被关闭）
     */
    fun copyStream(inputStream: InputStream, outputStream: OutputStream) {
        inputStream.use { input ->
            outputStream.use { output ->
                val buffer = ByteArray(4 * 1024) // buffer size
                while (true) {
                    val byteCount = input.read(buffer)
                    if (byteCount < 0) break
                    output.write(buffer, 0, byteCount)
                }
                output.flush()
            }
        }
    }

    /**
     * 读取整个文件的文本内容。
     *
     * 以 4KB 分块按系统默认字符集解码拼接；读取失败时打印堆栈并返回 null。
     * @param file 待读取的文件
     * @return 文件文本；读取失败时为 null
     */
    fun readFromFile(file: File): String? {
        var fis: FileInputStream? = null
        var output: String? = null
        try {
            fis = FileInputStream(file)
            val buffer = ByteArray(4096)
            var len: Int
            val sb = StringBuilder()
            while (fis.read(buffer).also { len = it } != -1) {
                sb.append(String(buffer, 0, len))
            }
            output = sb.toString()
        } catch (e: Exception) {
            e.printStackTrace()
        } finally {
            fis?.close()
        }
        return output
    }

    /**
     * 读取 content URI 指向的文本内容，逐行拼接（不保留换行符）。
     *
     * 流无法打开时返回空字符串；IOException 会向上抛出，调用方需自行保护。
     * @param context 用于访问 ContentResolver
     * @param uri 文本内容的 URI
     * @return 拼接后的文本；打开失败时为 ""
     */
    fun readFromUri(context: Context, uri: Uri): String {
        val stringBuilder = StringBuilder()
        context.contentResolver.openInputStream(uri)?.use { inputStream ->
            BufferedReader(InputStreamReader(inputStream)).use { reader ->
                var line: String? = reader.readLine()
                while (line != null) {
                    stringBuilder.append(line)
                    line = reader.readLine()
                }
            }
        }
        return stringBuilder.toString()
    }

    /**
     * 以 APK 类型分享一个文件（经应用内 FileProvider 授予读权限）。
     *
     * 文件不存在时静默跳过；会启动系统分享选择器。
     * @param context 启动 Activity 与创建 chooser 的上下文
     * @param title 分享选择器标题
     * @param file 要分享的文件，authority 使用 [BuildConfig.APPLICATION_ID]".FileProvider"
     */
    fun shareFile(context: Context, title: CharSequence, file: File) {
        if (file.exists()) {
            val share = Intent(Intent.ACTION_SEND)
            val contentUri = FileProvider.getUriForFile(
                context, BuildConfig.APPLICATION_ID + ".FileProvider", file
            )
            share.putExtra(Intent.EXTRA_STREAM, contentUri)
            share.type = "application/vnd.android.package-archive"
            share.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            share.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            context.startActivity(Intent.createChooser(share, title))
        }
    }

    /**
     * 以纯文本类型分享一段文本内容。
     *
     * @param context 启动分享选择器的上下文
     * @param title 选择器标题
     * @param content 要分享的文本，可为 null
     */
    fun shareString(context: Context, title: CharSequence, content: CharSequence?) {
        val sendIntent = Intent()
        sendIntent.action = Intent.ACTION_SEND
        sendIntent.putExtra(Intent.EXTRA_TEXT, content)
        sendIntent.type = "text/plain"
        context.startActivity(Intent.createChooser(sendIntent, title))
    }

    /**
     * 检查是否已有「所有文件访问」权限，没有则跳转到系统的授权页面。
     *
     * 仅发起跳转，不等待返回结果；会启动 Activity，注意调用上下文。
     * @param context 用于查询权限与启动系统设置页
     */
    fun checkRWPermission(context: Context) {
        if (!Environment.isExternalStorageManager()) {
            val intent = Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION)
            context.startActivity(intent.setData("package:${context.packageName}".toUri()))
        }
    }

    /**
     * 获取（必要时创建）应用私有目录下的 logcat 日志文件。
     *
     * 目录为 `cacheDir/logcat`；若同名路径是目录会先删除，文件不存在则创建空文件。
     * @param context 用于定位私有缓存目录
     * @param fileName 日志文件名
     * @return 创建好的日志文件
     */
    fun checkLogCatDir(context: Context, fileName: String): File {
        val dir = File(context.cacheDir.path, "logcat").apply {
            if (isFile) delete()
            if (!exists()) mkdirs()
        }
        return File(dir.path, fileName).apply {
            if (isDirectory) delete()
            if (!exists()) createNewFile()
        }
    }

    /**
     * 获取（必要时创建）外部公共下载目录下的子目录。
     *
     * 先检查所有文件访问权限；目录为 `Download/<fileName>`，若路径被文件占用则删除后重建。
     * @param context 用于检查权限
     * @param fileName Download 下的子目录名
     * @return 创建好的子目录
     */
    fun checkDownloadDir(context: Context, fileName: String): File {
        checkRWPermission(context)
        val file =
            Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS).apply {
                if (isFile) delete()
                if (!exists()) mkdirs()
            }
        return File(file, fileName).apply {
            if (isFile) delete()
            if (!exists()) mkdirs()
        }
    }

    /**
     * 使用 root shell 强制删除指定路径。
     *
     * 依次去除不可变/仅追加属性、放开读写权限、递归删除；需要 su 权限，路径直接拼进命令，
     * 调用方必须保证 [path] 可信（不要传用户输入）。
     * @param path 要删除的文件或目录的绝对路径
     */
    fun forceDeleteFile(path: String) {
        ShellUtils.fastCmd(
            "chattr -R -i -a $path >/dev/null 2>&1", "chmod -R 644 $path", "rm -rf $path"
        )
    }

    /**
     * 解析 `name/value` 形式的 XML 资源文件（string、int、long、boolean 标签）为键值 Map。
     *
     * 只支持这四类标签：`string` 取文本内容，`int/long/boolean` 取 value 属性。
     * 解析异常会被打印并返回已收集的部分结果，流在成功路径关闭。
     * @param file 要解析的 XML 文件
     * @return 按出现顺序保存的键值映射；解析失败时可能不完整
     */
    fun parseXmlToMap(file: File): Map<String, String> {
        val mapData = ArrayMap<String, String>()
        try {
            val fileInputStream = FileInputStream(file)
            val xmlParser = android.util.Xml.newPullParser()
            xmlParser.setInput(fileInputStream, null)

            var eventType = xmlParser.eventType
            var key: String? = null
            var value: String? = null

            while (eventType != XmlPullParser.END_DOCUMENT) {
                when (eventType) {
                    XmlPullParser.START_TAG -> {
                        if (xmlParser.name == "string") {
                            key = xmlParser.getAttributeValue(null, "name")
                        }
                        if (xmlParser.name == "int" || xmlParser.name == "long" || xmlParser.name == "boolean") {
                            key = xmlParser.getAttributeValue(null, "name")
                        }
                        xmlParser.next()
                        if (xmlParser.name == "string") {
                            value = xmlParser.text
                        }
                        if (xmlParser.name == "int" || xmlParser.name == "long" || xmlParser.name == "boolean") {
                            value = xmlParser.getAttributeValue(null, "value")
                        }
                        if (key != null && value != null) {
                            mapData[key] = value
                            key = null
                            value = null
                        }
                    }

                    XmlPullParser.TEXT -> {}
                    XmlPullParser.END_TAG -> {}
                }
                eventType = xmlParser.next()
            }
            fileInputStream.close()
        } catch (e: XmlPullParserException) {
            e.printStackTrace()
        } catch (e: IOException) {
            e.printStackTrace()
        }
        return mapData
    }

    /**
     * 解析 Memc 配置 XML，把包级与 Activity 级条目追加到两个结果列表。
     *
     * `mConfigPackage` 读取 rate/type 属性与标签文本；`mConfigActivity` 读取 type 属性与
     * `包名/Activity` 形式的文本，缺少 `/` 的条目会被跳过。解析异常只打印，不向上抛出。
     * @param inputStream XML 输入流（解析完成后关闭）
     * @param packages 输出：包级配置条目列表
     * @param activitys 输出：Activity 级配置条目列表
     */
    fun parseMemcXml(
        inputStream: InputStream,
        packages: ArrayList<MemcConfigPackage>,
        activitys: ArrayList<MemcConfigActivity>
    ) {
        try {
            val xmlParser = android.util.Xml.newPullParser()
            xmlParser.setInput(inputStream, null)

            var eventType = xmlParser.eventType
            while (eventType != XmlPullParser.END_DOCUMENT) {
                when (eventType) {
                    XmlPullParser.START_TAG -> {
                        when (xmlParser.name) {
                            "mConfigPackage" -> {
                                val screenFrameRate: String =
                                    xmlParser.getAttributeValue(null, "rate")
                                val type: String = xmlParser.getAttributeValue(null, "type")
                                xmlParser.next()
                                val text: String = xmlParser.text
                                if (text.isNotBlank()) {
                                    packages.add(MemcConfigPackage(text, screenFrameRate, type))
                                }
                            }

                            "mConfigActivity" -> {
                                val type: String = xmlParser.getAttributeValue(null, "type")
                                xmlParser.next()
                                val text: String = xmlParser.text
                                if (text.isNotBlank() && text.contains("/")) {
                                    val packName = text.substringBefore("/")
                                    val activity = text.substringAfter("/")
                                    activitys.add(MemcConfigActivity(packName, activity, type))
                                }
                            }
                        }
                    }

                    XmlPullParser.TEXT -> {}
                    XmlPullParser.END_TAG -> {}
                }
                eventType = xmlParser.next()
            }
            inputStream.close()
        } catch (e: XmlPullParserException) {
            e.printStackTrace()
        } catch (e: IOException) {
            e.printStackTrace()
        }
    }

    /**
     * 获取文件字节数。
     *
     * 通过 FileInputStream.channel.size() 读取；文件不存在、不是普通文件或读取异常时返回 0。
     * @param file 待统计的文件
     * @return 文件大小（字节）；失败时为 0
     */
    fun getFileSize(file: File): Long {
        return try {
            if (file.exists() && file.isFile) {
                FileInputStream(file).channel.size()
            } else 0L
        } catch (e: Exception) {
            LogUtils.e("getFileSize", file.path, "$e")
            0L
        }
    }

    /**
     * 把图片 Uri 解码为 Bitmap。
     *
     * 使用 ImageDecoder 完整解码；Uri 无效或解码失败时经 [safeOfNull] 返回 null。
     * @param context 用于访问 ContentResolver
     * @param uri 图片 URI
     * @return 解码得到的 Bitmap；失败时为 null
     */
    fun uriToBitmap(context: Context, uri: Uri) = safeOfNull {
        val contentResolver: ContentResolver = context.contentResolver
        val source = ImageDecoder.createSource(contentResolver, uri)
        ImageDecoder.decodeBitmap(source)
    }

    /**
     * 获取对 Uri 的持久读写权限（调用方需已持有系统授予的该 Uri 权限）。
     *
     * @param appInfoContext 用于调用 ContentResolver 的上下文
     * @param uri 要持久授权的 Uri（通常来自 SAF 选择结果）
     */
    fun takeUriPermission(appInfoContext: Context, uri: Uri) {
//        val packName = appInfoContext.packageName
//        appInfoContext.grantUriPermission(packName, uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
//
        val flag = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
        appInfoContext.contentResolver.takePersistableUriPermission(uri, flag)
    }

    /**
     * 尝试把 Uri 转换为文件系统路径。
     *
     * `content` scheme 查询 MediaStore 的 DATA 列，`file` scheme 直接取 path；
     * 其他 scheme 或查询失败时返回 null。
     * @param context 用于访问 ContentResolver
     * @param uri 待解析的 URI
     * @return 文件路径；无法解析时为 null
     */
    fun getUriPath(context: Context, uri: Uri): String? {
        var path: String? = null
        if (ContentResolver.SCHEME_CONTENT == uri.scheme) {
            val cursor = context.contentResolver.query(uri, null, null, null, null)
            cursor?.use {
                if (it.moveToFirst()) {
                    val columnIndex = it.getColumnIndexOrThrow(MediaStore.Images.Media.DATA)
                    path = it.getString(columnIndex)
                }
            }
        } else if (ContentResolver.SCHEME_FILE == uri.scheme) {
            path = uri.path
        }
        return path
    }

    /**
     * 递归删除文件或目录。
     *
     * 目录会先逐个删除其子项再删除自身；路径不存在时直接返回。
     * @param file 要删除的文件或目录
     */
    fun deleteFile(file: File) {
        if (file.exists().not()) return
        if (file.isDirectory) {
            file.listFiles()?.onEach(::deleteFile)
            file.delete()
        } else {
            file.delete()
        }
    }
}