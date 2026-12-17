package com.luckyzyx.luckytool.hook.scopes.ridermode

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.kavaref.extension.ArrayClass
import com.highcapable.kavaref.extension.classOf
import com.highcapable.yukihookapi.extension.kavaref.intercept
import com.highcapable.yukihookapi.extension.kavaref.toClass
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.luckyzyx.luckytool.utils.DexkitUtils.checkDataList
import org.luckypray.dexkit.DexKitBridge

/**
 * 高能户外模式 App 侧白名单，让选应用页能显示任意可启动应用：
 * - 旧版 UI 的名单来自 SupportAppHelper.a(Context)，直接替换为全部可启动应用；
 * - 新版 17.x workbench 选应用页的名单来自 AppOpenModeUtils 的配置 Map 解析，
 *   这里保留官方名单条目（含原分区），把不在名单内的可启动应用追加到「其他」分区。
 * 混淆目标全部用 DexKit 按类内唯一字符串运行时定位，不写死混淆后的类名/方法名。
 * @property dexKitBridge DexKit 检索桥，仅在 onHook 执行期间可用（由宿主在桥的 use 块内驱动本 hooker）。
 */
class RiderModeAppListWhitelist(val dexKitBridge: DexKitBridge) : YukiBaseHooker() {

    /**
     * 依次 hook 旧版名单读取与新版配置解析两条路径，覆盖不同版本的高能户外模式选应用页。
     */
    override fun onHook() {
        hookSupportAppHelper()
        hookWorkbenchConfigParser()
    }

    /** 旧版支持应用名单：SupportAppHelper.a(Context) 返回「名称,包名,图标名」数组。 */
    private fun hookSupportAppHelper() {
        dexKitBridge.findClass {
            matcher {
                usingStrings("SupportAppHelper", "country")
            }
        }.apply {
            checkDataList("RiderModeAppListWhitelist SupportAppHelper class")
            findMethod {
                matcher {
                    paramTypes(classOf<Context>())
                    usingStrings("country")
                }
            }.apply {
                checkDataList("RiderModeAppListWhitelist SupportAppHelper")
                // 方法搜索结果为空时跳过该路径
                val method = singleOrNull() ?: return@apply
                method.className.toClass().resolve().apply {
                    firstMethod {
                        name = method.methodName
                        parameters(Context::class)
                        returnType = ArrayClass(classOf<String>())
                    }.intercept {
                        // 参数异常时走原实现兜底
                        val context = firstArg<Context>() ?: return@intercept proceed()
                        buildSupportApps(context)
                    }
                }
            }
        }
    }

    /**
     * 新版 workbench 选应用页：保留官方名单条目，把不在名单内的可启动应用
     * 追加进配置 Map（value 0 = openMode 0 / classification 0，即「其他」分区），
     * 再交给原解析逻辑生成最终列表。
     */
    private fun hookWorkbenchConfigParser() {
        dexKitBridge.findClass {
            matcher {
                usingStrings("AppOpenModeUtils", "parseAppConfigList")
            }
        }.apply {
            checkDataList("RiderModeAppListWhitelist AppOpenModeUtils.parseAppConfigList class")
            findMethod {
                matcher {
                    paramTypes(classOf<Map<*, *>>())
                    usingStrings("parseAppConfigList")
                }
            }.apply {
                checkDataList("RiderModeAppListWhitelist AppOpenModeUtils.parseAppConfigList")
                // 方法搜索结果为空时跳过该路径
                val method = singleOrNull() ?: return@apply
                method.className.toClass().resolve().apply {
                    firstMethod {
                        name = method.methodName
                        parameters(Map::class)
                        returnType = List::class
                    }.intercept {
                        // 入参缺失或宿主上下文不可用时走原实现兜底
                        val configMap = firstArg<Map<*, *>>() ?: return@intercept proceed()
                        val merged = LinkedHashMap<String, Any?>()
                        // 键不是字符串的条目无法对应包名，直接忽略，避免运行期强转异常
                        configMap.forEach { (key, value) ->
                            (key as? String)?.let { merged[it] = value }
                        }
                        // 配置键可能带 # 后缀分区标记，按 '#' 前的主体包名判重
                        val existing = merged.keys.map { it.substringBefore('#') }.toHashSet()
                        val context = hostApplication ?: return@intercept proceed()
                        queryLaunchablePackages(context).forEach { pkg ->
                            if (pkg !in existing) merged[pkg] = 0
                        }
                        proceed(arrayOf(merged))
                    }
                }
            }
        }
    }

    /** 查询全部可启动应用的包名，查询失败时返回空列表。 */
    private fun queryLaunchablePackages(context: Context): List<String> {
        val launcher = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        return runCatching {
            context.packageManager.queryIntentActivities(launcher, PackageManager.MATCH_ALL)
                .mapNotNull { it.activityInfo?.applicationInfo?.packageName }
                .distinct()
        }.getOrDefault(emptyList())
    }

    /** 返回所有可启动应用，条目格式与名单数组一致：「名称,包名,图标名」，图标名统一复用美团骑手图标名。 */
    private fun buildSupportApps(context: Context): Array<String> {
        val pm = context.packageManager
        val launcher = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val apps = runCatching {
            pm.queryIntentActivities(launcher, PackageManager.MATCH_ALL)
                .mapNotNull { resolve ->
                    val activity = resolve.activityInfo ?: return@mapNotNull null
                    val appInfo = activity.applicationInfo ?: return@mapNotNull null
                    val pkg = appInfo.packageName ?: return@mapNotNull null
                    // 逗号会破坏条目分隔格式，替换为空格
                    val label = activity.loadLabel(pm)
                        .toString().replace(",", " ")
                    pkg to label
                }
                .distinctBy { it.first }
        }.getOrDefault(emptyList())
        return apps.sortedBy { it.second.lowercase() }
            .map { (pkg, label) -> "$label,$pkg,icon_meituan_rider" }
            .toTypedArray()
    }
}