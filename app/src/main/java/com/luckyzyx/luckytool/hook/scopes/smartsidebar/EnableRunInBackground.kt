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
import com.highcapable.yukihookapi.hook.log.YLog
import com.luckyzyx.luckytool.R
import com.luckyzyx.luckytool.hook.scopes.smartsidebar.EnableRunInBackground.FALLBACK_TOOLS
import com.luckyzyx.luckytool.hook.scopes.smartsidebar.EnableRunInBackground.TOOL_PACKAGE
import com.luckyzyx.luckytool.hook.scopes.smartsidebar.EnableRunInBackground.isTarget
import com.luckyzyx.luckytool.utils.DexkitUtils
import com.luckyzyx.luckytool.utils.DexkitUtils.checkDataList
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

    /** 侧边栏工具类的包名前缀，用于拼出被借工具的完整类名与过滤 dex 覆写统计结果 */
    private const val TOOL_PACKAGE =
        "com.oplus.smartsidebar.panelview.edgepanel.data.entrybeans.models.tools."

    /** 用户选择被借工具的 prefs 键；值为工具简单类名，空串表示未指定 */
    private const val TOOL_PREF_KEY = "run_in_background_tool"

    /** 自带后台运行实现的两个类，图标与名称不用换，也不在 init 的工具表里 */
    private val LEGACY_TOOLS = arrayOf("BackgroundRunTool", "GTModelTool")

    /** 用户未指定可用工具时的回退候选顺序，取第一个能加载的类作为被借工具 */
    private val FALLBACK_TOOLS = LEGACY_TOOLS + "CleanStorageTool"

    /** DexKit 统计不出唯一结果时的兜底：未混淆的老版本用这两个名字 */
    private val LEGACY_HANDLE_NAMES = arrayOf("handle")

    /** 老版本未混淆的可用性判断方法名，仅在覆写统计失败时兜底 */
    private val LEGACY_AVAILABLE_NAMES = arrayOf("isToolAvailable")

    /** 安装 hook：选出被借工具，拦截图标/名称、点击/可用性回调，并按版本处理工具表与模块资源注入 */
    override fun onHook() {
        val osCode = getOSVersionCode
        val tool = resolveTool() ?: return
        val legacy = tool.simpleName in LEGACY_TOOLS
        // 工具的 Context 字段声明在父类上，onHook 时解析一次，运行期回调里复制后按实例绑定
        val toolContextField = tool.resolve().firstFieldOrNull {
            type = Context::class
            superclass()
        }

        if (!legacy) hookIconAndName(tool, toolContextField)

        val (handle, available) = pickCallbacks(tool)

        handle?.intercept {
            if (!isTarget(instance, handle, tool)) return@intercept proceed()
            // 点击后拉起后台运行；失败只记日志，不把异常抛给宿主，也不 proceed 打开被借走的工具页
            runCatching {
                if (osCode >= 34) {
                    startMirageWindow(null)
                } else {
                    contextOf(instance, toolContextField)?.let {
                        IntentUtils(it).startBackgroundRunServiceV14()
                    }
                }
            }.onFailure { YLog.error("EnableRunInBackground 启动后台运行失败", it) }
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
            helper?.let { helperScope ->
                helperScope.firstMethodOrNull { name = "loadTools" }?.intercept {
                    proceed()
                    // 运行期按实例取工具表 Context 与 put 方法，缺失时只记录日志，不再向宿主抛异常
                    val context = runCatching {
                        helperScope.firstFieldOrNull { type = Context::class; superclass() }
                            ?.of(instance)?.get<Context>()
                    }.onFailure { YLog.error("EnableRunInBackground 取工具表 Context 失败", it) }
                        .getOrNull() ?: return@intercept null
                    val targetTool = runCatching { tool.createInstance(context, isPublic = false) }
                        .onFailure { YLog.error("EnableRunInBackground 创建工具实例失败", it) }
                        .getOrNull() ?: return@intercept null
                    //put 只在有 loadTools 的版本里才有，取不到就说明这个版本的工具表不靠它
                    helperScope.firstMethodOrNull { name = "put" }?.let { put ->
                        runCatching { put.of(instance).invoke(targetTool) }
                            .onFailure { YLog.error("EnableRunInBackground 写入工具表失败", it) }
                    }
                    null
                }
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
                runCatching {
                    (firstArg() as? Context)?.injectModuleResources()
                }.onFailure { YLog.error("EnableRunInBackground 注入模块资源失败", it) }
                proceed()
            }
            dialog?.intercept {
                val context = proceed() as? Context
                runCatching { context?.injectModuleResources() }
                    .onFailure { YLog.error("EnableRunInBackground 注入模块资源失败", it) }
                context
            }
        } else {
            //Source ImageDataHandleImpl
            "com.oplus.smartsidebar.panelview.edgepanel.data.viewdatahandlers.ImageDataHandleImpl"
                .toClassOrNull()?.resolve()?.firstMethodOrNull { name = "getToolAppIcon" }
                ?.intercept {
                    // 运行期按类取 App 的静态 Context；取不到或注入失败都只记日志
                    runCatching {
                        app?.firstFieldOrNull {
                            type = Context::class
                            modifiers(Modifiers.STATIC)
                        }?.get<Context>()?.injectModuleResources()
                    }.onFailure { YLog.error("EnableRunInBackground 注入模块资源失败", it) }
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

    /**
     * 拦截返回 int 资源 id 的无参方法（图标与名称）。
     * 命中目标工具时先取原返回值判断资源类型：drawable/mipmap 换成模块的后台运行图标，
     * string 换成模块的后台运行文案；其他类型或取不到 Context 时保留原返回值。
     */
    private fun hookIconAndName(tool: Class<*>, contextField: FieldResolver<*>?) {
        levelMethods(tool, classOf<Int>()).forEach { method ->
            method.intercept {
                if (!isTarget(instance, method, tool)) return@intercept proceed()
                // 原方法返回 int 资源 id；proceed 异常返回 null 时退回 0，避免 int 解包崩溃
                val origin = proceed<Int>() ?: return@intercept 0
                val context = contextOf(instance, contextField) ?: return@intercept origin
                //原返回值的资源类型决定换成什么，不需要知道具体是哪个方法
                when (runCatching { context.resources.getResourceTypeName(origin) }.getOrNull()) {
                    "drawable", "mipmap" -> {
                        runCatching { context.injectModuleResources() }
                            .onFailure { YLog.error("EnableRunInBackground 注入模块资源失败", it) }
                        R.drawable.background_run
                    }

                    "string" -> {
                        runCatching { context.injectModuleResources() }
                            .onFailure { YLog.error("EnableRunInBackground 注入模块资源失败", it) }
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
            // 只取当前层自己声明的方法，命中即停，避免把父类同名助手也算进候选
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
            // DexKit 不可用或结构对不上时保持 null，由下面的历史名兜底
            runCatching {
                DexkitUtils.create(appInfo.sourceDir) { dexKitBridge ->
                    if (handleCandidates.size > 1) {
                        handleCandidates.firstOrNull()?.let { candidate ->
                            handleName = countOverrides(
                                dexKitBridge, candidate.self.declaringClass.name, Void.TYPE
                            )
                        }
                    }
                    if (availableCandidates.size > 1) {
                        availableCandidates.firstOrNull()?.let { candidate ->
                            availableName = countOverrides(
                                dexKitBridge,
                                candidate.self.declaringClass.name,
                                classOf<Boolean>()
                            )
                        }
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
        }.apply {
            // 需要遍历全部同签名方法按覆写次数排序，多结果属于正常预期
            checkDataList("EnableRunInBackground countOverrides", onlyOne = false)
        }
            .filter { it.className.startsWith(TOOL_PACKAGE) }
            .filter { it.className != baseName && '$' !in it.className }
            .groupingBy { it.methodName }
            .eachCount()
            .entries
            .sortedByDescending { it.value }
        val top = ranked.firstOrNull()
        // 只有第一名严格多于第二名时才采用，并列时返回 null 交给兜底，不猜
        return top?.key?.takeIf { top.value > 0 && top.value > (ranked.getOrNull(1)?.value ?: 0) }
    }

    /** 从同层候选中选出目标回调：唯一候选直接返回；多个候选优先按统计名匹配，其次按老版本历史名兜底 */
    private fun List<MethodResolver<*>>.pick(
        name: String?,
        legacyNames: Array<String>
    ): MethodResolver<*>? {
        if (size == 1) return firstOrNull()
        return firstOrNull { it.self.name == name } ?: firstOrNull { it.self.name in legacyNames }
    }

    /** 命中在父类上的实现会对所有工具实例生效，只放行用户选中的那个 */
    private fun isTarget(instance: Any?, resolver: MethodResolver<*>, tool: Class<*>): Boolean {
        return instance != null && (resolver.self.declaringClass == tool || instance.javaClass == tool)
    }

    /** 按实例取工具持有的 Context；字段来自 onHook 时的解析结果，每次回调都复制 resolver 再绑定新实例 */
    private fun contextOf(instance: Any?, field: FieldResolver<*>?): Context? {
        if (instance == null || field == null) return null

        @Suppress("UNCHECKED_CAST")
        val resolver = field.copy() as FieldResolver<Any>
        //每次回调都是不同的工具实例，同一个 resolver 只能绑定一次，所以先复制再绑定
        return runCatching { resolver.of(instance).get() as? Context }.getOrNull()
    }
}