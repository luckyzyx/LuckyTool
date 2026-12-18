package com.luckyzyx.luckytool.hook.hookers

import android.content.Context
import android.content.res.Resources
import android.graphics.Rect
import android.os.Bundle
import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.yukihookapi.extension.kavaref.hook
import com.highcapable.yukihookapi.extension.kavaref.toClassOrNull
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.luckyzyx.luckytool.hook.globals.HookGlobalFeatureConfig
import com.luckyzyx.luckytool.utils.ModulePrefs
import kotlin.math.max

/**
 * 全景工作台容器（com.oplus.pscanvas）：开关打开时伪装平板形态，
 * 并平移小窗的 VisualBounds/LaunchBounds 让三个小窗错位摆放。
 */
object HookPscanvas : YukiBaseHooker() {

    /** 装载全局特性配置覆盖，并在全景工作台总开关开启时装载五个子 hooker。 */
    override fun onHook() {
        loadHooker(HookGlobalFeatureConfig)
        // 总开关未开启时直接结束，避免无谓的宿主类查找
        if (!preferences(ModulePrefs).getBoolean("panorama_work_station", false)) return
        loadHooker(HookFeature())
        loadHooker(HookCanvasLayout())
        loadHooker(HookDeviceTypeHelper())
        loadHooker(HookFlexibleWindowUtil())
        loadHooker(HookSmallWindowGeometry())
    }

    /**
     * pscanvas 进程内的设备形态 feature：拦截 OplusFeatureConfigManager 及其 Internal 变体的 hasFeature，
     * 按特性名伪装成平板、开启全景工作台并关闭折叠屏形态。
     */
    class HookFeature : YukiBaseHooker() {
        /** 解析两个特性管理器并挂接 hasFeature 的 before 拦截；任一管理器缺失只跳过该处。 */
        override fun onHook() {
            // 覆写后的设备形态：平板形态为真、全景工作台开启、折叠屏形态为假
            val features = mapOf(
                "oplus.hardware.type.tablet" to true,
                "oplus.software.wms.panorama_work_station" to true,
                "oplus.hardware.type.fold" to false,
                "oplus.software.fold_remap_display_disabled" to false,
            )
            //Source OplusFeatureConfigManager
            "com.oplus.content.OplusFeatureConfigManager".toClassOrNull()?.resolve()?.apply {
                firstMethodOrNull {
                    name = "hasFeature"
                    parameters(String::class)
                    returnType = Boolean::class
                }?.hook {
                    before {
                        // 取不到特性名时保持宿主原结果
                        val key = firstArg().get<String>() ?: return@before
                        features[key]?.let { result = it }
                    }
                }
            }
            //Source OplusFeatureConfigManagerInternal
            "com.oplus.content.OplusFeatureConfigManagerInternal".toClassOrNull()?.resolve()?.apply {
                firstMethodOrNull {
                    name = "hasFeature"
                    parameters(String::class)
                    returnType = Boolean::class
                }?.hook {
                    before {
                        // 取不到特性名时保持宿主原结果
                        val key = firstArg().get<String>() ?: return@before
                        features[key]?.let { result = it }
                    }
                }
            }
        }
    }

    /** 布局策略判定：拦截 CanvasCalculateLayoutRect，把宿主判定改写成平板为真、手机为假。 */
    class HookCanvasLayout : YukiBaseHooker() {
        /** 解析 CanvasCalculateLayoutRect 并挂接平板、手机两个判定方法的 before 拦截。 */
        override fun onHook() {
            //Source CanvasCalculateLayoutRect
            "com.oplus.flexiblewindow.CanvasCalculateLayoutRect".toClassOrNull()?.resolve()?.apply {
                // 平板判定恒为真
                firstMethodOrNull {
                    name = "isTabletDevice"
                    emptyParameters()
                }?.hook { before { result = true } }
                // 手机判定恒为假
                firstMethodOrNull {
                    name = "isPhoneDisplay"
                    parameters(Context::class)
                }?.hook { before { result = false } }
            }
        }
    }

    /** 设备形态助手：把混淆类中的 isTablet/isFold 判定改为真、中屏判定改为假。 */
    class HookDeviceTypeHelper : YukiBaseHooker() {
        /** 找到设备形态助手类后，对其 x/I/q 三个形态判定方法挂接 before 拦截并覆写结果。 */
        override fun onHook() {
            // 助手类缺失时直接跳过，不阻断其他子 hooker
            val helper = findDeviceTypeHelper() ?: return
            helper.resolve().apply {
                // 中屏判定返回 false
                firstMethodOrNull {
                    name = "x"
                    parameters(Context::class)
                }?.hook { before { result = false } }
                // 平板判定返回 true
                firstMethodOrNull {
                    name = "I"
                    emptyParameters()
                }?.hook { before { result = true } }
                // 折叠屏判定返回 true
                firstMethodOrNull {
                    name = "q"
                    emptyParameters()
                }?.hook { before { result = true } }
            }
        }

        /**
         * 在混淆后的候选类名中查找同时具备形态判定方法的助手类。
         * 先试固定候选，再遍历 `$a0.s` ~ `$z3.s`；找不到返回 null，由调用方跳过装载。
         */
        private fun findDeviceTypeHelper(): Class<*>? {
            // 已知出现过的固定候选类名
            listOf("i2.s", "h2.s", "j2.s", "k2.s", "l2.s", "m2.s", "n2.s").forEach { candidate ->
                val clazz = candidate.toClassOrNull() ?: return@forEach
                if (hasDeviceTypeSignals(clazz)) return clazz
            }
            // 跨版本保底：按混淆类名命名规律枚举
            for (c in 'a'..'z') {
                for (i in 0..3) {
                    val clazz = ("$" + c + i + ".s").toClassOrNull() ?: continue
                    if (hasDeviceTypeSignals(clazz)) return clazz
                }
            }
            return null
        }

        /** 按方法签名判断候选类是否为设备形态助手：需要同时具备 I() 与 x(Context) 两个方法。 */
        private fun hasDeviceTypeSignals(clazz: Class<*>): Boolean = runCatching {
            clazz.resolve().let { resolver ->
                val hasTablet = resolver.firstMethodOrNull {
                    name = "I"
                    emptyParameters()
                } != null
                val hasMediumScreen = resolver.firstMethodOrNull {
                    name = "x"
                    parameters(Context::class)
                } != null
                hasTablet && hasMediumScreen
            }
        }.getOrDefault(false)
    }

    /** FlexibleWindowUtil：把 zoom 与平板能力判定改为真，并让支持列表相关判定全部返回真。 */
    class HookFlexibleWindowUtil : YukiBaseHooker() {
        /**
         * 解析 FlexibleWindowUtil，覆写 e1(Context) 与 M0/O0/N0/P0/L0/Q0(Context) 的返回值为 true，
         * 并让 R0(List, Int) 返回与入参列表等长的布尔数组。
         */
        override fun onHook() {
            //Source FlexibleWindowUtil
            "com.oplus.pscanvas.canvasmode.canvas.util.FlexibleWindowUtil".toClassOrNull()?.resolve()?.apply {
                // zoom 判定恒为真
                firstMethodOrNull {
                    name = "e1"
                    parameters(Context::class)
                }?.hook { before { result = true } }
                // 支持列表相关判定全部强制为真
                for (methodName in listOf("M0", "O0", "N0", "P0", "L0", "Q0")) {
                    firstMethodOrNull {
                        name = methodName
                        parameters(Context::class)
                    }?.hook { before { result = true } }
                }
                // 按入参列表长度返回布尔数组；入参不是 List 时保持原实现结果
                firstMethodOrNull {
                    name = "R0"
                    parameters(List::class, Int::class)
                }?.hook {
                    after {
                        val src = args.getOrNull(0)
                        if (src is List<*>) result = BooleanArray(src.size)
                    }
                }
            }
        }
    }

    /** 平移小窗 VisualBounds/LaunchBounds，三个窗错位摆放。 */
    class HookSmallWindowGeometry : YukiBaseHooker() {
        /** 拦截 f2.x 的 S(List) 方法，在原实现执行前改写各 Bundle 中两个 Rect 的摆放位置。 */
        override fun onHook() {
            //Source f2.x
            "f2.x".toClassOrNull()?.resolve()?.apply {
                firstMethodOrNull {
                    name = "S"
                    parameters(List::class)
                }?.hook {
                    before {
                        val list = args.getOrNull(0) as? List<*> ?: return@before
                        list.forEachIndexed { index, item ->
                            val bundle = item as? Bundle ?: return@forEachIndexed
                            // 同时平移可见区域与启动区域，保证窗口位置一致
                            shift(bundle, "androidx.flexible.VisualBounds", index)
                            shift(bundle, "androidx.flexible.LaunchBounds", index)
                        }
                    }
                }
            }
        }

        /**
         * 把 bundle 中指定 key 的 Rect 改写成第 index 个窗的摆放位置（0 左上、1 右上、其余左下）。
         * 新位置保持原 Rect 的纵横比；该 key 不存在或不是 Rect 时不做任何修改。
         */
        private fun shift(bundle: Bundle, key: String, index: Int) {
            @Suppress("DEPRECATION")
            val p = bundle.getParcelable(key) as? Rect ?: return
            val r = Rect(p)
            val dm = Resources.getSystem().displayMetrics
            // 窗口宽度取屏宽的 46%，高度按原 Rect 纵横比换算
            val sw = (dm.widthPixels * 0.46f).toInt()
            val sh = (sw * (r.height().toFloat() / max(1, r.width()))).toInt()
            val margin = (16 * dm.density).toInt()
            val top = (dm.heightPixels * 0.12f).toInt()
            val bottomTop = dm.heightPixels - sh - top
            // 按顺序错位：0 左上、1 右上、2 左下，超过三个后循环使用
            when (index % 3) {
                0 -> r.set(margin, top, margin + sw, top + sh)
                1 -> r.set(dm.widthPixels - sw - margin, top, dm.widthPixels - margin, top + sh)
                else -> r.set(margin, bottomTop, margin + sw, bottomTop + sh)
            }
            bundle.putParcelable(key, r)
        }
    }
}