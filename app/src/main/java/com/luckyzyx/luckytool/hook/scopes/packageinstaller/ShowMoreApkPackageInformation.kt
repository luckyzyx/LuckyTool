package com.luckyzyx.luckytool.hook.scopes.packageinstaller

import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.graphics.Rect
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.ViewTreeObserver
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import androidx.collection.ArrayMap
import androidx.collection.arrayMapOf
import com.highcapable.betterandroid.ui.extension.view.child
import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.yukihookapi.extension.kavaref.hook
import com.highcapable.yukihookapi.extension.kavaref.toClass
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.highcapable.yukihookapi.hook.log.YLog
import com.luckyzyx.luckytool.hook.scopes.appdetail.ApkDetailsView
import com.luckyzyx.luckytool.utils.DexkitUtils.checkDataList
import com.luckyzyx.luckytool.utils.PackageUtils
import com.luckyzyx.luckytool.utils.safeOf
import com.oplus.util.OplusUnitConversionUtils
import org.luckypray.dexkit.DexKitBridge
import org.luckypray.dexkit.result.MethodData
import java.io.File

/**
 * 安装器 APK 信息页的 hooker：把宿主原本精简的 APK 信息区替换成模块的详情面板（[ApkDetailsView]）。
 *
 * 宿主流程是先在 ApkInfo / SourceInfo 的构造器里准备数据，再由 ApkInfoView.loadApkInfo 填充界面。
 * 这里在构造器返回时按实例对象缓存字段值，等 loadApkInfo 返回后用缓存内容重建信息区，
 * 并接管该页的高度布局，使信息区在横屏等矮窗口下可以滚动而不挤掉底部按钮。
 */
class ShowMoreApkPackageInformation(val dexKitBridge: DexKitBridge) : YukiBaseHooker() {

    /** 详情面板的视图 tag 与预留高度常量 */
    companion object {
        /** 模块插入的信息区滚动容器的视图 tag，用来在页面重建时复用它 */
        private const val TAG_CONTENT = "LuckyTool.ApkDetailsContent"

        /** 宿主自己在信息区下面排了「应用权限」行与按钮行，找不到兄弟视图时按这个高度（dp）给它们留位置 */
        private const val RESERVED_HEIGHT_DP = 120
    }

    /** DexKit 定位到的宿主 loadApkInfo 方法信息，在 [onHook] 中赋值后再用于挂接 hook */
    lateinit var loadApkInfo: MethodData

    /** 按 ApkInfo 实例缓存解析出的字段值（图标、路径、名称、版本、包名、大小），页面重建后清空 */
    private val cacheApkInfoMap = java.util.WeakHashMap<Any, ArrayMap<String, Any>>()

    /** 按 SourceInfo 实例缓存安装来源相关字段值，页面重建后清空 */
    private val cacheSourceInfoMap = java.util.WeakHashMap<Any, ArrayMap<String, Any>>()

    /**
     * 定位宿主类与 loadApkInfo 方法，并在 ApkInfo、SourceInfo 的构造器和 ApkInfoView 的加载方法上挂 hook。
     *
     * 缓存写入与页面重建都发生在宿主运行期回调里，因此回调体整体包在 runCatching 中，
     * 依赖缺失（参数类型不匹配、缓存对象不存在）时直接跳过本次重建，不让异常逃逸到宿主。
     */
    override fun onHook() {
        val apkInfoViewClazz = "com.android.packageinstaller.oplus.view.ApkInfoView"
        val apkInfoClazz = "com.android.packageinstaller.oplus.common.ApkInfo"
        val sourceInfoClazz = "com.android.packageinstaller.oplus.common.SourceInfo"

        //Source ApkInfoView
        val viewClass = dexKitBridge.findClass {
            matcher {
                className(apkInfoViewClazz)
            }
        }.apply {
            checkDataList("ApkInfoView")
        }.singleOrNull() ?: return
        loadApkInfo = viewClass.findMethod {
            matcher {
                usingStrings("loadApkInfo")
            }
        }.apply {
            checkDataList("loadApkInfo")
        }.singleOrNull() ?: return

        //Source ApkInfo
        apkInfoClazz.toClass().resolve().apply {
            firstConstructor { parameterCount = 7 }.hook {
                after {
                    //宿主数据对象构造完毕时先把参数原样存进弱引用缓存，等信息区加载时再取用
                    runCatching {
                        cacheApkInfoMap[instance] = arrayMapOf(
                            "icon" to (arg(0).get<Int>() ?: 0),
                            "apkPath" to (arg(1).get<String>() ?: ""),
                            "label" to (arg(2).get<String>() ?: ""),
                            "versionName" to (arg(3).get<String>() ?: ""),
                            "versionCode" to (arg(4).get<Int>() ?: 0),
                            "packageName" to (arg(5).get<String>() ?: ""),
                            "size" to (arg(6).get<Long>() ?: 0L),
                        )
                    }.onFailure { YLog.error("ShowMoreApkPackageInformation: cache ApkInfo failed", it) }
                }
            }
        }

        //Source SourceInfo
        sourceInfoClazz.toClass().resolve().apply {
            firstConstructor { parameterCount = 4 }.hook {
                after {
                    //安装来源信息同理，构造时缓存，后续按对象实例匹配
                    runCatching {
                        cacheSourceInfoMap[instance] = arrayMapOf(
                            "sourcePackage" to (arg(0).get<String>() ?: ""),
                            "sourceName" to (arg(1).get<String>() ?: ""),
                            "bUnknownSource" to (arg(2).get<Boolean>() ?: false),
                            "actionType" to (arg(3).get<Int>() ?: 0),
                        )
                    }.onFailure { YLog.error("ShowMoreApkPackageInformation: cache SourceInfo failed", it) }
                }
            }
        }

        //Source ApkInfoView
        apkInfoViewClazz.toClass().resolve().apply {
            firstMethodOrNull {
                name = loadApkInfo.name
                parameterCount = loadApkInfo.paramCount
            }?.hook {
                after {
                    //宿主界面重建会抛多种运行时异常（控件缺失、参数类型变化等），统一兜底只记日志
                    runCatching {
                        val apkInfoView = instance<LinearLayout>()
                        val context = apkInfoView.context
                        val pm = context.packageManager

                        //按参数的实际类型定位 ApkInfo / SourceInfo 两个对象，找不到就放弃本次替换
                        val apkInfoIndex = args.indexOfFirst { it?.javaClass?.name == apkInfoClazz }
                        val sourceInfoIndex = args.indexOfFirst { it?.javaClass?.name == sourceInfoClazz }
                        if (apkInfoIndex < 0 || sourceInfoIndex < 0) return@runCatching
                        val apkInfo = arg(apkInfoIndex).get<Any?>()
                        val sourceInfo = arg(sourceInfoIndex).get<Any?>()

                        val cacheApkInfo = cacheApkInfoMap[apkInfo] ?: return@runCatching
                        val cacheSourceInfo = cacheSourceInfoMap[sourceInfo] ?: return@runCatching

                        val actionType = cacheSourceInfo["actionType"] as? Int ?: -1
                        val installSource = cacheSourceInfo["sourceName"] as? String
                            ?: cacheSourceInfo["sourcePackage"] as? String ?: ""

                        val appName = cacheApkInfo["label"] as? String ?: ""
                        val packName = cacheApkInfo["packageName"] as? String ?: ""
                        val versionName = cacheApkInfo["versionName"] as? String ?: ""
                        val versionCode = cacheApkInfo["versionCode"] as? Int ?: -1
                        val apkFilePath = cacheApkInfo["apkPath"] as? String ?: ""
                        val apkSize = cacheApkInfo["size"] as? Long ?: -1

                        // 只有带上 GET_META_DATA，解析出来的清单才会带 meta-data（OS 版本区间靠它显示）
                        val packInfo = PackageUtils(pm).getPackageArchiveInfo(
                            apkFilePath, PackageManager.GET_ACTIVITIES or PackageManager.GET_META_DATA
                        )
                        val newIcon = packInfo?.applicationInfo?.apply {
                            sourceDir = apkFilePath
                            publicSourceDir = apkFilePath
                        }?.loadIcon(pm)

                        val curPackInfo = PackageUtils(pm).getPackageInfo(packName, 0)
                        val curIcon = curPackInfo?.applicationInfo?.loadIcon(pm)
                        val curVersionName = curPackInfo?.versionName

                        val isInstall = actionType == 0
                        val isUninstall = actionType == 1

                        // 安装、卸载及其他操作共用 AppDetail 的信息卡片，但这里用 LinearLayout 自身的测量，
                        // 不接 ConstraintLayout；新旧版本对比只在安装时才有意义，所以其他操作传 null
                        val scroller = apkInfoView.findViewWithTag<ContentScroller>(TAG_CONTENT)
                            ?: ContentScroller(context).apply {
                                tag = TAG_CONTENT
                                apkInfoView.addView(
                                    this, LinearLayout.LayoutParams(
                                        LinearLayout.LayoutParams.MATCH_PARENT,
                                        LinearLayout.LayoutParams.WRAP_CONTENT
                                    )
                                )
                            }
                        val panel = (scroller.getChildAt(0) as? ApkDetailsView)
                            ?: ApkDetailsView(context, module.resources).also {
                                scroller.addView(
                                    it, FrameLayout.LayoutParams(
                                        FrameLayout.LayoutParams.MATCH_PARENT,
                                        FrameLayout.LayoutParams.WRAP_CONTENT
                                    )
                                )
                            }
                        //只保留模块的滚动容器可见，隐藏宿主原有的信息行
                        for (i in 0 until apkInfoView.childCount) {
                            val child = apkInfoView.child(i)
                            child.visibility = if (child === scroller) View.VISIBLE else View.GONE
                        }
                        apkInfoView.orientation = LinearLayout.VERTICAL
                        apkInfoView.gravity = Gravity.TOP or Gravity.START
                        val padding = (16 * context.resources.displayMetrics.density).toInt()
                        apkInfoView.setPadding(padding, padding, padding, padding)
                        apkInfoView.layoutParams = apkInfoView.layoutParams.apply {
                            height = LinearLayout.LayoutParams.WRAP_CONTENT
                        }
                        panel.bind(
                            packName,
                            versionName,
                            versionCode.toString(),
                            apkFilePath,
                            if (isInstall) packInfo else null,
                            curPackInfo
                        )
                        panel.addAppHeader(
                            appName,
                            if (isInstall) newIcon ?: curIcon ?: pm.defaultActivityIcon
                            else curIcon ?: pm.defaultActivityIcon,
                            if (isInstall) getInstallSourceText(context, installSource) else "",
                            if (isInstall) versionName else curVersionName ?: versionName,
                            getApkSizeFormat(context, curPackInfo, apkSize, isUninstall)
                        )
                        limitContentHeight(apkInfoView, scroller, panel)

                        //页面已经用掉缓存，立即清空避免继续持有宿主对象
                        cacheApkInfoMap.clear()
                        cacheSourceInfoMap.clear()
                    }.onFailure { YLog.error("ShowMoreApkPackageInformation: loadApkInfo replace failed", it) }
                }
            } ?: YLog.error("ShowMoreApkPackageInformation: loadApkInfo method not found")
        }
    }

    /**
     * 把信息区的高度限制在窗口剩余空间之内，超出部分改为在 [scroller] 里滚动。
     *
     * 宿主底部确认面板按内容高度排布，横屏时窗口更矮，信息区一旦超过一屏，
     * 排在下方的「应用权限」行和安装按钮就会被推到屏幕外，按钮只剩一条边。
     * 这里不改宿主容器，只把自己测量出来的高度压回可用高度；监听会一直保留，
     * 旋转后内容与可用高度都变了，下一次布局就能重新算。
     */
    private fun limitContentHeight(container: View, scroller: ContentScroller, content: View) {
        if (scroller.heightLimiterAttached) return
        scroller.heightLimiterAttached = true
        // 监听跟着视图树一起结束，不需要移除；每次布局都会重算，旋转后同样能修正
        container.viewTreeObserver.addOnGlobalLayoutListener(object :
            ViewTreeObserver.OnGlobalLayoutListener {
            /** 每次全局布局后按窗口可见区域与下方兄弟视图高度重算滚动区高度 */
            override fun onGlobalLayout() {
                // 窗口可见区域与自身位置都按屏幕坐标算，避开状态栏与导航栏
                val frame = Rect()
                container.rootView.getWindowVisibleDisplayFrame(frame)
                val location = IntArray(2)
                container.getLocationOnScreen(location)
                val padding = container.paddingTop + container.paddingBottom
                val reserved =
                    maxOf(siblingHeightBelow(container), container.context.dp(RESERVED_HEIGHT_DP))
                val limit = frame.bottom - location[1] - reserved - padding
                //测量结果无效（隐藏或尚未布局）时不改高度，避免把滚动区压成 0
                if (limit <= 0 || content.measuredHeight <= 0) return
                // 内容高度在内容区宽度不变时是稳定值，改完高度下一次布局就不会再变
                val params = scroller.layoutParams ?: return
                val target = minOf(content.measuredHeight, limit)
                if (params.height == target) return
                params.height = target
                scroller.requestLayout()
            }
        })
    }

    /**
     * 测量信息区下方同级的可见兄弟视图占掉的总高度（含父容器底部 padding），
     * 用来给信息区留出底部按钮与权限行的位置；取不到父容器时按 0 处理。
     */
    // 信息区下面还排着宿主自己的行，量出它们占掉的可见高度，用来给信息区留出位置
    private fun siblingHeightBelow(view: View): Int {
        val parent = view.parent as? ViewGroup ?: return 0
        var height = parent.paddingBottom
        for (i in parent.indexOfChild(view) + 1 until parent.childCount) {
            val sibling = parent.getChildAt(i)
            if (sibling.visibility == View.VISIBLE) height += sibling.measuredHeight
        }
        return height
    }

    /** 把 dp 值按当前屏幕密度四舍五入换算成像素值 */
    private fun Context.dp(value: Int) =
        (value * resources.displayMetrics.density + 0.5f).toInt()

    /**
     * 模块信息区的滚动容器，额外记录高度限制监听是否已经登记，避免重复绑定同一页面时叠加监听。
     */
    // 记录高度限制是否已经在当前视图树上登记过，避免重复绑定同一页面时叠加监听
    private class ContentScroller(context: Context) : ScrollView(context) {
        /** 当前视图树是否已挂过高度限制的全局布局监听 */
        var heightLimiterAttached = false
    }

    /**
     * 计算界面展示用的 APK 大小文本：安装场景取传入的包大小，卸载场景优先取已安装包源文件的实际大小，
     * 取不到源目录时退回传入的大小；最后换算成宿主单位格式。
     */
    private fun getApkSizeFormat(
        context: Context, packInfo: PackageInfo?, size: Long, isUninstall: Boolean
    ): String {
        val apkSize = if (isUninstall) {
            val sourceDir = packInfo?.applicationInfo?.sourceDir
            if (sourceDir.isNullOrBlank()) size else File(sourceDir).length()
        } else size
        return OplusUnitConversionUtils(context).getUnitValue(apkSize)
    }

    /**
     * 取宿主「安装来源」字符串并填入来源值；取不到宿主资源时回退成英文的 From 前缀文本。
     */
    @SuppressLint("DiscouragedApi")
    private fun getInstallSourceText(context: Context, source: String): String {
        return safeOf("From: $source") {
            context.resources.getString(
                context.resources.getIdentifier(
                    "from_source", "string", context.packageName
                ), source
            )
        }
    }

}