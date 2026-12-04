package com.luckyzyx.luckytool.hook.scopes.smartsidebar

import android.content.Context
import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.kavaref.condition.type.Modifiers
import com.highcapable.kavaref.extension.classOf
import com.highcapable.kavaref.extension.createInstance
import com.highcapable.kavaref.resolver.FieldResolver
import com.highcapable.kavaref.resolver.MethodResolver
import com.highcapable.yukihookapi.extension.kavaref.intercept
import com.highcapable.yukihookapi.extension.kavaref.toClassOrNull
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.highcapable.yukihookapi.hook.factory.injectModuleResources
import com.luckyzyx.luckytool.R
import com.luckyzyx.luckytool.hook.scopes.smartsidebar.EnableRunInBackground.FALLBACK_TOOLS
import com.luckyzyx.luckytool.hook.scopes.smartsidebar.EnableRunInBackground.TOOL_PACKAGE
import com.luckyzyx.luckytool.hook.scopes.smartsidebar.EnableRunInBackground.isTarget
import com.luckyzyx.luckytool.utils.DexkitUtils
import com.luckyzyx.luckytool.utils.IntentUtils
import com.luckyzyx.luckytool.utils.ModulePrefs
import com.luckyzyx.luckytool.utils.getOSVersionCode
import com.luckyzyx.luckytool.utils.startMirageWindow
import org.luckypray.dexkit.DexKitBridge

/**
 * 借侧边栏里已有的一个工具实现「后台运行」。
 *
 * 借用的载体要把图标、名称换成模块自己的资源，点击动作换成拉起后台运行，并让它对任何应用都显示为可用；
 * BackgroundRunTool 本身就是后台运行，图标与名称原样沿用。借哪个工具由用户决定，取不到设置时按
 * BackgroundRunTool → GTModelTool → CleanStorageTool 依次回退。
 *
 * 方法名在各版本里不一致（C15~C16.1 是 getIconRes / getNameRes / handle / isToolAvailable，
 * SmartSideBar 17.13.0 起被混淆成单字母），所以不按名字定位，而是按返回类型分类：
 * ()I 里既有图标也有名称、且区分不了哪个是哪个，就全部接管，再用原返回值的资源类型决定换成图标还是文字；
 * ()V 是点击动作，()Z 是可用性判断。每一类优先取本类声明的实现，本类没有就沿父类向上找第一层有实现的。
 * 父类那一层同签名的方法不止一个（AbsTool 上 ()V 有三个、()Z 有两个），这时用 DexKit 在 dex 里数
 * 「这个名字被多少个工具覆写」来消歧：点击与可用性是侧边栏真正回调的入口，几乎每个工具都会覆写，
 * 同一层剩下的同签名方法只是基类自用的助手，只有极个别工具碰。数不出唯一最多的就不动，不猜。
 *
 * 命中在父类上的实现会对所有工具生效，所以调用前用 [isTarget] 只放行用户选中的那个工具。
 *
 * 版本差异一律按「取不到就跳过」处理，不让某一版缺少的成员把整个 hooker 带下去：
 * 工具表 C17 起由 init(Context) 按 key 自登记，老版本由 loadTools 建表，自带后台运行的类要自己 put 进去；
 * 模块资源 C17 挂在 App.attachBaseContext / getDialogContext 上，更早的版本退回 ImageDataHandleImpl.getToolAppIcon。
 */
object EnableRunInBackground : YukiBaseHooker() {

    private const val TOOL_PACKAGE =
        "com.oplus.smartsidebar.panelview.edgepanel.data.entrybeans.models.tools."

    private const val TOOL_PREF_KEY = "run_in_background_tool"

    /** 自带后台运行实现的两个类，图标与名称不用换，也不在 init 的工具表里 */
    private val LEGACY_TOOLS = arrayOf("BackgroundRunTool", "GTModelTool")

    private val FALLBACK_TOOLS = LEGACY_TOOLS + "CleanStorageTool"

    /** DexKit 统计不出唯一结果时的兜底：未混淆的老版本用这两个名字 */
    private val LEGACY_HANDLE_NAMES = arrayOf("handle")
    private val LEGACY_AVAILABLE_NAMES = arrayOf("isToolAvailable")

    override fun onHook() {
        val osCode = getOSVersionCode
        val tool = resolveTool() ?: return
        val legacy = tool.simpleName in LEGACY_TOOLS

        if (!legacy) hookIconAndName(tool)

        val (handle, available) = pickCallbacks(tool)

        handle?.intercept {
            if (!isTarget(instance, handle, tool)) return@intercept proceed()
            if (osCode >= 34) {
                startMirageWindow(null)
            } else {
                contextOf(tool, instance)?.let { IntentUtils(it).startBackgroundRunServiceV14() }
            }
            //不 proceed：宿主原来的点击动作会打开被借走位置的那个工具
            null
        }

        available?.intercept {
            if (!isTarget(instance, available, tool)) return@intercept proceed()
            //固定显示在侧边栏里，不看目标应用是否安装
            true
        }

        //Source ToolEntryHelper
        //C17 起工具表在 init(Context) 里按 key 自登记，被借的工具本来就在表里；
        //老版本的表由 loadTools 建，自带后台运行的类不在表里，得自己塞进去
        if (legacy) {
            val helper =
                "com.oplus.smartsidebar.panelview.edgepanel.data.entrybeans.ToolEntryHelper"
                    .toClassOrNull()?.resolve()
            helper?.firstMethodOrNull { name = "loadTools" }?.intercept {
                proceed()
                val context = helper.firstField { type = Context::class; superclass() }
                    .of(instance).get<Context>() ?: return@intercept null
                val targetTool = tool.createInstance(context, isPublic = false)
                //put 只在有 loadTools 的版本里才有，取不到就说明这个版本的工具表不靠它
                helper.firstMethodOrNull { name = "put" }?.of(instance)?.invoke(targetTool)
                null
            }
        }

        //Source App
        //资源只在挂到 App 的上下文上时才找得到，工具自带的 Context 不一定覆盖到。
        //C17 用 attachBaseContext / getDialogContext；再往前的版本没有这两个方法，退回画图标那一刻注入
        val app = "com.coloros.common.App".toClassOrNull()?.resolve()
        val attach = app?.firstMethodOrNull {
            name = "attachBaseContext"
            parameters(Context::class)
        }
        val dialog = app?.firstMethodOrNull {
            name = "getDialogContext"
            emptyParameters()
            returnType = Context::class
        }
        if (attach != null || dialog != null) {
            attach?.intercept {
                val context = firstArg() as? Context
                context?.injectModuleResources()
                proceed()
            }
            dialog?.intercept {
                val context = proceed() as? Context
                context?.injectModuleResources()
                context
            }
        } else {
            //Source ImageDataHandleImpl
            "com.oplus.smartsidebar.panelview.edgepanel.data.viewdatahandlers.ImageDataHandleImpl"
                .toClassOrNull()?.resolve()?.firstMethodOrNull { name = "getToolAppIcon" }
                ?.intercept {
                    app?.firstFieldOrNull {
                        type = Context::class
                        modifiers(Modifiers.STATIC)
                    }?.get<Context>()?.injectModuleResources()
                    proceed()
                }
        }
    }

    /**
     * 按用户设置取被借的工具类，取不到就按 [FALLBACK_TOOLS] 依次回退。
     * 类名在不同版本里未必存在，所以逐个探测而不是直接抛异常。
     */
    private fun resolveTool(): Class<*>? {
        val picked =
            preferences(ModulePrefs).getString(TOOL_PREF_KEY, "").takeIf { it.isNotEmpty() }
        return (listOfNotNull(picked) + FALLBACK_TOOLS).firstNotNullOfOrNull {
            (TOOL_PACKAGE + it).toClassOrNull(
                hostClassLoader
            )
        }
    }

    /** ()I 的任务是给出图标 / 名称的资源 id，换成模块自己的资源 */
    private fun hookIconAndName(tool: Class<*>) {
        levelMethods(tool, classOf<Int>()).forEach { method ->
            method.intercept {
                if (!isTarget(instance, method, tool)) return@intercept proceed()
                val origin = proceed<Int>()!!
                val context = contextOf(tool, instance) ?: return@intercept origin
                //原返回值的资源类型决定换成什么，不需要知道具体是哪个方法
                when (runCatching { context.resources.getResourceTypeName(origin) }.getOrNull()) {
                    "drawable", "mipmap" -> {
                        context.injectModuleResources()
                        R.drawable.background_run
                    }

                    "string" -> {
                        context.injectModuleResources()
                        R.string.run_in_background
                    }

                    else -> origin
                }
            }
        }
    }

    /** 本类声明的无参方法优先，本类没有就沿父类向上找第一层有实现的 */
    private fun levelMethods(owner: Class<*>, returnType: Class<*>): List<MethodResolver<*>> {
        var level: Class<*>? = owner
        while (level != null && level != classOf<Any>()) {
            val current = level
            val matched = current.resolve().method { emptyParameters() }
                .filter { it.self.returnType == returnType && !it.self.isSynthetic }
            if (matched.isNotEmpty()) return matched
            level = current.superclass
        }
        return emptyList()
    }

    /**
     * 取出点击与可用性这两个回调方法：同层只有一个实现时不用查 dex，有多个才去数覆写次数。
     * 两次统计共用同一个 DexKit 实例，取不到（DexKit 用不了、结构对不上）就交给历史名兜底。
     */
    private fun pickCallbacks(tool: Class<*>): Pair<MethodResolver<*>?, MethodResolver<*>?> {
        val handleCandidates = levelMethods(tool, Void.TYPE)
        val availableCandidates = levelMethods(tool, classOf<Boolean>())
        var handleName: String? = null
        var availableName: String? = null
        if (handleCandidates.size > 1 || availableCandidates.size > 1) {
            runCatching {
                DexkitUtils.create(appInfo.sourceDir) { dexKitBridge ->
                    if (handleCandidates.size > 1) {
                        handleName = countOverrides(
                            dexKitBridge, handleCandidates.first().self.declaringClass.name, Void.TYPE
                        )
                    }
                    if (availableCandidates.size > 1) {
                        availableName = countOverrides(
                            dexKitBridge,
                            availableCandidates.first().self.declaringClass.name,
                            classOf<Boolean>()
                        )
                    }
                }
            }
        }
        return handleCandidates.pick(handleName, LEGACY_HANDLE_NAMES) to
                availableCandidates.pick(availableName, LEGACY_AVAILABLE_NAMES)
    }

    /**
     * 在 [TOOL_PACKAGE] 里数每个同签名方法各被多少个工具覆写，返回唯一最多的那个名字。
     *
     * 侧边栏真正回调的点击与可用性几乎每个工具都会覆写，基类自用的同签名助手只有极个别工具碰，
     * 所以覆写数本身就是区分依据，不必知道混淆后的名字。基类自己的声明和内部类不算。
     */
    private fun countOverrides(
        dexKitBridge: DexKitBridge,
        baseName: String,
        returnType: Class<*>
    ): String? {
        val ranked = dexKitBridge.findMethod {
            matcher {
                paramCount(0)
                returnType(returnType)
            }
        }
            .filter { it.className.startsWith(TOOL_PACKAGE) }
            .filter { it.className != baseName && '$' !in it.className }
            .groupingBy { it.methodName }
            .eachCount()
            .entries
            .sortedByDescending { it.value }
        val top = ranked.firstOrNull()
        return top?.key?.takeIf { top.value > 0 && top.value > (ranked.getOrNull(1)?.value ?: 0) }
    }

    private fun List<MethodResolver<*>>.pick(
        name: String?,
        legacyNames: Array<String>
    ): MethodResolver<*>? {
        if (size == 1) return first()
        return firstOrNull { it.self.name == name } ?: firstOrNull { it.self.name in legacyNames }
    }

    /** 命中在父类上的实现会对所有工具实例生效，只放行用户选中的那个 */
    private fun isTarget(instance: Any?, resolver: MethodResolver<*>, tool: Class<*>): Boolean {
        return instance != null && (resolver.self.declaringClass == tool || instance.javaClass == tool)
    }

    /** 工具持有的 Context 声明在 AbsTool 上，取不到就让原实现继续 */
    private fun contextOf(tool: Class<*>, instance: Any?): Context? {
        if (instance == null) return null
        val field = tool.resolve().firstFieldOrNull { type = Context::class; superclass() }
            ?: return null

        @Suppress("UNCHECKED_CAST")
        val resolver = field as FieldResolver<Any>
        //每次回调都是不同的工具实例，同一个 resolver 只能绑定一次，所以这里现取现用
        return resolver.of(instance).get() as? Context
    }
}