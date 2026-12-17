package com.luckyzyx.luckytool.hook.scopes.ota

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.os.SystemProperties
import android.view.Menu
import androidx.core.content.edit
import com.highcapable.betterandroid.ui.extension.view.toast
import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.kavaref.extension.classOf
import com.highcapable.yukihookapi.extension.kavaref.hook
import com.highcapable.yukihookapi.extension.kavaref.toClass
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.highcapable.yukihookapi.hook.log.YLog
import com.luckyzyx.luckytool.utils.DexkitUtils.checkDataList
import com.luckyzyx.luckytool.utils.FileUtils
import com.luckyzyx.luckytool.utils.showToast
import org.luckypray.dexkit.DexKitBridge
import java.io.File

/**
 * 允许 OTA 从本地安装 Opex 包的 hooker。
 *
 * 在 OTA 入口活动 EntryActivity 的选项菜单里追加一个 Opex 菜单项，点击后打开系统文件选择器；
 * 用户选中 ovl_update 开头的文件后，依次记录当前 OTA 版本、取得持久化读权限、把文件复制到缓存目录、
 * 调用宿主 OpexPackageHelper 解析包信息并逐个复制安装，最后提示每个文件的安装结果并清理缓存。
 * 宿主解析与复制方法在挂点阶段解析成句柄，运行期回调里只调用句柄。
 */
class EnableOpexLocalInstall(val dexKitBridge: DexKitBridge) : YukiBaseHooker() {

    /** 宿主 Opex 相关类名与菜单项 id 常量 */
    companion object {
        /** 宿主 Opex 包信息类名，用于匹配包信息解析方法的返回类型 */
        val packageListInfo = "com.oplus.ota.db.PackageListInfo"

        /** 宿主 Opex 复制结果枚举类名，用于匹配复制方法的返回类型 */
        val opexCopyResultCode = "com.oplus.ota.opex.OpexPackageHelper\$OpexCopyResultCode"

        /** 追加到 OTA 选项菜单的菜单项 id，同时作为选择文件的 requestCode */
        val OpexMenuItemCode = 10000
    }

    /**
     * 定位 OpexPackageHelper 并预先解析「解析包信息」与「复制 Opex」两个方法句柄，
     * 然后在 EntryActivity 上挂选项菜单与 onActivityResult 的 hook。
     * 宿主类或任一方法缺失时记录日志并放弃本次 hook，避免在运行期回调里抛错。
     */
    override fun onHook() {
        //OpexPackageHelper
        val opexPackageHelper = dexKitBridge.findClass {
            matcher {
                methods {
                    add {
                        paramTypes(classOf<String>())
                        returnType(packageListInfo)
                    }
                    add {
                        paramCount(3..4)
                        returnType(opexCopyResultCode)
                    }
                }
                usingStrings("OpexPackageHelper")
            }
        }.apply {
            checkDataList("OpexPackageHelper")
        }.singleOrNull()?.name?.toClass() ?: return

        // 解析 ovl 包信息的方法：(String) -> PackageListInfo
        val parsePackageInfo = opexPackageHelper.resolve().firstMethodOrNull {
            parameters(String::class)
            returnType = packageListInfo
        } ?: run {
            YLog.error("EnableOpexLocalInstall: parsePackageInfo method not found")
            return
        }
        // 复制并解析单个 Opex 的方法：(Context, PackageListInfo, Int[, Boolean]) -> OpexCopyResultCode
        val copyOpexFile = opexPackageHelper.resolve().firstMethodOrNull {
            parameterCount { it in 3..4 }
            parameters {
                it[0] == classOf<Context>() && it[1].name == packageListInfo && it[2] == classOf<Int>()
            }
            returnType = opexCopyResultCode
        } ?: run {
            YLog.error("EnableOpexLocalInstall: copyOpexFile method not found")
            return
        }

        //Source EntryActivity
        "com.oplus.otaui.activity.EntryActivity".toClass().resolve().apply {
            firstMethodOrNull {
                name = "onCreateOptionsMenu"
                parameters(Menu::class)
                returnType = Boolean::class
            }?.hook {
                after {
                    // 菜单构建失败不能影响宿主 OTA 页面，异常只记日志
                    runCatching {
                        val activity = instance<Activity>()
                        val menu = firstArg().get<Menu>() ?: return@after
                        menu.add(0, OpexMenuItemCode, 0, "Opex")
                        menu.findItem(OpexMenuItemCode)?.setOnMenuItemClickListener {
                            runCatching {
                                val intent = Intent("android.intent.action.OPEN_DOCUMENT")
                                intent.addCategory("android.intent.category.OPENABLE")
                                intent.setType("*/*")
                                activity.startActivityForResult(intent, OpexMenuItemCode)
                            }.onFailure {
                                YLog.error("EnableOpexLocalInstall: open document failed", it)
                            }
                            true
                        }
                    }.onFailure {
                        YLog.error("EnableOpexLocalInstall: onCreateOptionsMenu failed", it)
                    }
                }
            } ?: YLog.error("EnableOpexLocalInstall: onCreateOptionsMenu not found")

            firstMethodOrNull {
                name = "onActivityResult"
                parameters(Int::class, Int::class, Intent::class)
                returnType = Void.TYPE
            }?.hook {
                before {
                    // 安装流程较长，任何一步异常都只记日志并放行原实现，避免宿主崩溃
                    runCatching {
                        val activity = instance<Activity>()
                        val requestCode = firstArg().get<Int>() ?: 0
                        val resultCode = arg(1).get<Int>() ?: 0
                        val intent = lastArg().get<Intent>() ?: return@before
                        if (requestCode == OpexMenuItemCode && resultCode == Activity.RESULT_OK) {
                            try {
                                val sp =
                                    activity.getSharedPreferences("state_info", Context.MODE_PRIVATE)
                                sp.edit(commit = true) {
                                    putString(
                                        "realOtaVersion",
                                        SystemProperties.get("ro.build.version.ota", "")
                                    )
                                }
                            } catch (t: Throwable) {
                                YLog.debug("prefs state_info error: ${t.message}")
                            }

                            val uri = intent.data ?: return@before
                            try {
                                activity.contentResolver.takePersistableUriPermission(
                                    uri, Intent.FLAG_GRANT_READ_URI_PERMISSION
                                )
                            } catch (t: Throwable) {
                                YLog.debug("takePersistableUriPermission error: ${t.message}")
                            }

                            // 只接受 ovl_update 前缀的文件，其他文件忽略并提示
                            val name = uri.path?.substringAfterLast("/") ?: return@before
                            if (!name.startsWith("ovl_update")) {
                                activity.toast("not ovl_update")
                                return@before
                            }

                            val opexDir = File(activity.cacheDir, "opexs_cache")
                            if (opexDir.exists()) FileUtils.deleteFile(opexDir)
                            if (!opexDir.exists()) opexDir.mkdirs()

                            val opexFile = File(opexDir, name)
                            if (FileUtils.copyUriToFile(activity, uri, opexFile) == null) {
                                activity.showToast("$name copy failed")
                                return@before
                            }

                            val fileList = opexDir.listFiles {
                                it.name.startsWith("ovl_update")
                            } ?: arrayOf()

                            // 调用宿主方法解析缓存目录中的 Opex 包信息；失败时提示并中止
                            val info = parsePackageInfo.copy().invoke(opexDir.path)
                            if (info == null) {
                                activity.showToast("resolve OpexPackageHelper failed")
                                return@before
                            }

                            fileList.forEachIndexed { index, file ->
                                val fileName = file.nameWithoutExtension.substringAfterLast("/")
                                // 宿主同时存在 3 参与 4 参两个重载，按实际参数个数调用
                                val code = if (copyOpexFile.self.parameterCount == 3) {
                                    copyOpexFile.copy().invoke(activity, info, index)
                                } else {
                                    copyOpexFile.copy().invoke(activity, info, index, false)
                                }
                                YLog.debug("$fileName -> $code")
                                val codeText = code?.toString() ?: "null"
                                val success = codeText.equals("SUCCESS", true) ||
                                    codeText.contains("SUCCESS", true)
                                activity.showToast(
                                    if (success) "$fileName install success"
                                    else "$fileName install failed: $codeText"
                                )
                            }

                            // 安装结束清理缓存目录
                            FileUtils.deleteFile(opexDir)
                            result = null
                        }
                    }.onFailure {
                        YLog.error("EnableOpexLocalInstall: onActivityResult failed", it)
                    }
                }
            } ?: YLog.error("EnableOpexLocalInstall: onActivityResult not found")
        }
    }
}