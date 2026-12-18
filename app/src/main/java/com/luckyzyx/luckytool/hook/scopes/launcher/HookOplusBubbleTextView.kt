package com.luckyzyx.luckytool.hook.scopes.launcher

import android.widget.TextView
import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.kavaref.extension.classOf
import com.highcapable.yukihookapi.extension.kavaref.hook
import com.highcapable.yukihookapi.extension.kavaref.toClass
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.highcapable.yukihookapi.hook.log.YLog
import com.luckyzyx.luckytool.utils.DexkitUtils.checkDataList
import com.luckyzyx.luckytool.utils.ModulePrefs
import com.luckyzyx.luckytool.utils.dp
import com.luckyzyx.luckytool.utils.getOSVersionCode
import org.luckypray.dexkit.DexKitBridge

/**
 * 桌面图标文字与尺寸定制：拦截 `OplusBubbleTextView` 的行数限制与构造行高，设置应用名单行与行高；
 * 设置图标尺寸时定位 `LauncherIconConfig` 的尺寸计算方法并直接返回模块设置的尺寸。
 * 运行在桌面宿主进程；DexKit 桥仅在 onHook 内有效，回调内只用已解析句柄或 *OrNull 查找。
 */
class HookOplusBubbleTextView(val dexKitBridge: DexKitBridge) : YukiBaseHooker() {

    /**
     * 读取多行名称、名称行高与图标尺寸设置：多行开启时拦截旧版 maxLines 与三参构造；
     * 图标尺寸 >0 时先用 DexKit 定位尺寸计算类，再优先取 int[] 入参重载、回退无参重载。
     * 定位或运行期调用失败只记日志，保持宿主原值。
     */
    override fun onHook() {
        val osCode = getOSVersionCode

        val multiLine =
            preferences(ModulePrefs).getBoolean("allow_app_names_display_multiple_lines", false)
        val textLineHeight = preferences(ModulePrefs).getInt("custom_app_icon_name_line_height", -1)
        val iconSize = preferences(ModulePrefs).getInt("custom_launcher_app_icon_size", 0)

        //Source OplusBubbleTextView
        "com.android.launcher3.OplusBubbleTextView".toClass().resolve().apply {
            if (osCode < 26 && multiLine) {
                firstMethod {
                    name = "setMaxLines"
                    parameters(Int::class)
                }.hook {
                    before {
                        // 旧版宿主要把行数压成 1 行：强制设为 2 行并跳过原方法，防止被再次改写
                        runCatching {
                            instance<TextView>().maxLines = 2
                            result = null
                        }.onFailure { YLog.debug("HookOplusBubbleTextView -> 设置最大行数失败", it) }
                    }
                }
            }
            if (multiLine && textLineHeight > -1) {
                firstConstructor { parameterCount = 3 }.hook {
                    after {
                        // 构造完成后应用自定义行高（dp 转 px）
                        runCatching { instance<TextView>().apply { lineHeight = textLineHeight.dp } }
                            .onFailure { YLog.debug("HookOplusBubbleTextView -> 设置行高失败", it) }
                    }
                }
            }
        }

        if (iconSize <= 0) return
        val loader = hostClassLoader ?: run {
            YLog.error("HookOplusBubbleTextView -> 取不到宿主类加载器，跳过图标尺寸处理")
            return
        }
        //Source LauncherIconConfig
        // 图标尺寸的构造源头是 calculateIconSizeByUxDesign，17.0.1 起类名与方法名一起被混淆，
        // 类靠自己的日志标签定位，方法优先取 int[] 入参那个重载（17.x 只剩它），
        // secondary 分支不经过该方法（C16 走 SecondaryLauncherUtils、C17 固定 72）
        dexKitBridge.findClass {
            matcher {
                usingStrings("LauncherIconConfig")
            }
        }.apply {
            checkDataList("LauncherIconConfig")
            // 两个重载都按类内结构定位；优先 int[] 入参重载，缺失时回退无参重载
            val sizeMethod = findMethod {
                matcher {
                    paramTypes(classOf<IntArray>())
                    returnType(classOf<Int>())
                }
            }.apply {
                checkDataList("calculateIconSizeByUxDesign intArray", onlyOne = false)
            }.firstOrNull() ?: findMethod {
                matcher {
                    paramCount(0)
                    returnType(classOf<Int>())
                }
            }.apply {
                checkDataList("calculateIconSizeByUxDesign")
            }.singleOrNull()
            // 都找不到时跳过，不影响宿主默认图标尺寸
            sizeMethod?.getMethodInstance(loader)?.hook {
                before {
                    // 运行期直接返回模块设置的图标尺寸（dp 转 px）
                    runCatching { result = iconSize.dp }
                        .onFailure { YLog.debug("HookOplusBubbleTextView -> 覆盖图标尺寸失败", it) }
                }
            } ?: YLog.debug("HookOplusBubbleTextView -> 未找到 calculateIconSizeByUxDesign，跳过")
        }
    }
}