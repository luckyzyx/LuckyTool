package com.luckyzyx.luckytool.hook.scopes.alarmclock

import android.content.Context
import android.os.Handler
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.widget.RemoteViews
import androidx.core.graphics.toColorInt
import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.kavaref.condition.type.Modifiers
import com.highcapable.kavaref.extension.classOf
import com.highcapable.yukihookapi.extension.kavaref.intercept
import com.highcapable.yukihookapi.extension.kavaref.toClass
import com.highcapable.yukihookapi.extension.kavaref.toClassOrNull
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.highcapable.yukihookapi.hook.log.YLog
import com.luckyzyx.luckytool.utils.DexkitUtils.checkDataList
import com.luckyzyx.luckytool.utils.ModulePrefs
import org.luckypray.dexkit.DexKitBridge

/**
 * 闹钟时钟组件的红色时间样式控制，运行在 com.coloros.alarmclock 进程。
 * 新版本宿主有独立的红 layout，通过 DexKit 定位布局选择开关并拦截；没有红 layout 的老版本
 * 改为拦截 OnePlusWidget 生成时间文本的方法，把小时里的 "1" 染红。所有宿主类与方法都按版本
 * 差异做缺失降级：定位不到只记日志并放行宿主原实现，避免宿主因进入缺少依赖的分支出错。
 */
class AlarmClockWidget(val dexKitBridge: DexKitBridge) : YukiBaseHooker() {

    companion object {

        /** 当前红一模式："0" 跟随系统，"1" 强制红一，"2" 强制普通；onHook 时读取 prefs 并监听 dataChannel 更新 */
        private lateinit var redMode: String

        /** 红 layout 依赖的自定义 View，同时作为 DexKit 搜索各版本红一开关方法的锚点字符串 */
        private const val OplusTextClock = "com.oplus.widget.OplusTextClock"

        /** 没有红 layout 的老版本（如 COS12.1）里生成时钟文本的组件类，缺失时可以安全跳过文本上色 */
        private const val OnePlusWidget = "com.coloros.widget.smallweather.OnePlusWidget"

        /**
         * 把时间文本小时部分里的 "1" 染成红色。
         * 只处理第一个冒号（含兼容的 U+2236）之前的小时字符；文本会先复制成 SpannableStringBuilder，
         * 原 CharSequence 不被修改。返回带前景色 Span 的新文本供宿主直接显示。
         */
        fun setCharRedOne(format: CharSequence): CharSequence {
            val sp = SpannableStringBuilder(format)
            //只给小时部分上色：时分之间既可能是 ":"，部分版本用比例冒号 "\u2236"
            val length = if (format.contains(":")) format.toString().substringBefore(":").length
            else if (format.contains("\u2236")) format.toString().substringBefore("\u2236").length
            else format.length
            for (i in 0 until length) {
                if (format[i].toString() == "1") {
                    val colorRes = "#c41442".toColorInt()
                    //SPAN_EXCLUSIVE_INCLUSIVE 与原数字样 34 等价，保证文本刷新后颜色边界仍覆盖该字符
                    sp.setSpan(ForegroundColorSpan(colorRes), i, i + 1, Spanned.SPAN_EXCLUSIVE_INCLUSIVE)
                }
            }
            return sp
        }

        /** 红一开关方法，类名与方法名每版都不同，一律取自 DexKit 定位结果 */
        private data class RedOneGate(val className: String, val methodName: String)

        /**
         * 按红 layout 依赖的 OplusTextClock 字符串反查宿主选择 layout 的开关方法。
         * 先定位引用该字符串的类，再在类里找引用同一字符串的无参 boolean 方法；
         * 多版本可能同时命中多个候选，由调用方决定是否启用开关拦截。
         */
        private fun DexKitBridge.findRedOneGates(): List<RedOneGate> = runCatching {
            findClass {
                matcher { usingStrings(OplusTextClock) }
            }.apply {
                checkDataList("AlarmClockRedOne class", onlyOne = false)
            }.findMethod {
                matcher { usingStrings(OplusTextClock) }
            }.apply {
                checkDataList("AlarmClockRedOne", onlyOne = false)
            }.mapNotNull { data ->
                //开关必须是无参 boolean 方法，其余引用字符串的方法（如 View 创建）排除
                if (data.paramTypeNames.isNotEmpty() || data.returnTypeName != "boolean") null
                else RedOneGate(data.className, data.methodName)
            }.distinct()
        }.getOrNull().orEmpty()
    }

    /**
     * 读取红一模式并选择当前宿主版本对应的拦截方式。
     * 找到红一开关说明宿主有红 layout，拦开关即可；找不到说明没有红 layout，退回文本上色。
     */
    override fun onHook() {
        redMode = preferences(ModulePrefs).getString("alarmclock_widget_redone_mode", "0")
        dataChannel.wait<String>("alarmclock_widget_redone_mode") { redMode = it }

        //先找宿主的红一开关：找到说明该版本有红 layout，拦开关即可，不需要替换 layout
        val gates = dexKitBridge.findRedOneGates()
        if (gates.isNotEmpty()) {
            loadHooker(RedOneSwitch(gates))
            return
        }
        //找不到开关说明该版本没有红 layout，退回文本上色
        hookTextRedOne()
    }

    /**
     * 没有红 layout 的版本：确定老版本的时间文本生成方式并加载对应拦截器。
     * OnePlusWidget 在新版本宿主可能不存在，缺失时只记日志并跳过，不能因为定位失败中断闹钟组件本身的加载。
     */
    private fun hookTextRedOne() {
        val onePlusWidget = OnePlusWidget.toClassOrNull()?.resolve()
        if (onePlusWidget == null) {
            YLog.debug("AlarmClockTextRedOne -> 未找到 OnePlusWidget，跳过")
            return
        }
        when {
            onePlusWidget.firstMethodOrNull {
                parameters(String::class, String::class)
                returnType = CharSequence::class
            } != null -> loadHooker(AlarmClock12)

            onePlusWidget.firstMethodOrNull {
                returnType = RemoteViews::class
            } != null -> loadHooker(AlarmClock130(dexKitBridge))
        }
    }

    /**
     * 有红 layout 的版本：拦截宿主布局选择用的无色 boolean 开关。
     * 按模块设置返回 true（红 layout）或 false（普通 layout），模式为跟随系统时放行原实现。
     * 类缺失时跳过对应开关，让宿主保持原本的布局选择，避免异常影响闹钟其他逻辑。
     */
    private class RedOneSwitch(private val gates: List<RedOneGate>) : YukiBaseHooker() {
        /** 逐个拦截 DexKit 定位到的开关方法，同一开关方法的多个重载一并处理 */
        override fun onHook() {
            gates.forEach { gate ->
                //宿主布局选择点走的是 O() { if (k()) return false; return i() } 这类包装方法，k() 恒为 false，
                //最终都会落到这里拦的开关方法上，所以只拦一个方法就能覆盖全部布局选择点
                gate.className.toClassOrNull()?.resolve()?.apply {
                    method {
                        name = gate.methodName
                        parameterCount = 0
                        returnType = classOf<Boolean>()
                        modifiers(Modifiers.STATIC, Modifiers.PUBLIC)
                    }.forEach { method ->
                        method.intercept {
                            when (redMode) {
                                //跟随系统
                                "0" -> proceed()
                                //强制红一；宿主缺 OplusTextClock 时选中红 layout 会 inflate 崩溃，退回原逻辑
                                "1" -> if (OplusTextClock.toClassOrNull() != null) true else {
                                    YLog.debug("AlarmClockRedOne -> 未找到 OplusTextClock，回退原布局选择")
                                    proceed()
                                }
                                //强制普通
                                "2" -> false
                                else -> proceed()
                            }
                        }
                    }
                } ?: YLog.debug("AlarmClockRedOne -> 未找到 ${gate.className}，跳过")
            }
        }
    }

    /**
     * COS13 及之后的红一布局版本：宿主用带 Context 的文本设置方法生成时钟文本。
     * 拦截这些重载，按模式把时间的 "1" 染红或去掉颜色；模式为跟随系统时不干预返回值。
     */
    private class AlarmClock130(val dexKitBridge: DexKitBridge) : YukiBaseHooker() {
        /** 按类结构定位时钟文本所在类，再拦截其设置时间的 2~3 参重载 */
        override fun onHook() {
            //OnePlusWidget setTextViewText -> local_hour_txt -> SpannableStringBuilder -> CharSequence
            dexKitBridge.findClass {
                matcher {
                    fields {
                        addForType(classOf<Boolean>())
                        addForType(classOf<Handler>())
                    }
                    methods {
                        add { returnType(classOf<Boolean>()) }
                        add { returnType(classOf<Handler>()) }
                        add { paramTypes(classOf<Context>()) }
                        add { paramTypes(classOf<Context>(), classOf<String>()) }
                        add {
                            paramTypes(
                                classOf<Context>(),
                                classOf<String>(),
                                classOf<String>()
                            )
                        }
                    }
                }
            }.apply {
                checkDataList("AlarmClock13")
            }.singleOrNull()?.apply {
                name.toClass().apply {
                    resolve().method {
                        parameters { it[0] == classOf<Context>() && it[1] == classOf<String>() }
                        parameterCount { it in 2..3 }
                    }.forEach { method ->
                        method.intercept {
                            if (redMode == "0") return@intercept proceed()
                            val raw = proceed()
                            //原实现可能返回 null 或非文本，非 CharSequence 时原样放行
                            val text = raw as? CharSequence ?: return@intercept raw
                            when (redMode) {
                                "1" -> setCharRedOne(text)
                                "2" -> text.toString()
                                else -> raw
                            }
                        }
                    }
                }
            } ?: YLog.debug("AlarmClock13 -> 未找到目标类，跳过文本上色")
        }
    }

    /**
     * 没有红 layout 的老版本文本上色：直接拦截 OnePlusWidget 生成时间的双 String 参数方法，
     * 在返回值里把小时的 "1" 染红。类或方法缺失只记日志跳过，不影响闹钟其他 hooker。
     */
    private object AlarmClock12 : YukiBaseHooker() {
        /** 拦截 OnePlusWidget 的时间格式化方法并改写返回的 CharSequence */
        override fun onHook() {
            //Source OnePlusWidget
            OnePlusWidget.toClassOrNull()?.resolve()?.apply {
                firstMethodOrNull {
                    parameters(String::class, String::class)
                    returnType = CharSequence::class
                }?.intercept {
                    if (redMode == "0") return@intercept proceed()
                    val raw = proceed()
                    val text = raw as? CharSequence ?: return@intercept raw
                    when (redMode) {
                        "1" -> setCharRedOne(text)
                        "2" -> text.toString()
                        else -> raw
                    }
                } ?: YLog.debug("AlarmClock12 -> 未找到时间文本方法，跳过")
            } ?: YLog.debug("AlarmClock12 -> 未找到 OnePlusWidget，跳过")
        }
    }
}