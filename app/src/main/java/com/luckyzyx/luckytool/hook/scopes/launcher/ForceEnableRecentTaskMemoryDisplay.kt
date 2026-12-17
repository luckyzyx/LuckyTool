package com.luckyzyx.luckytool.hook.scopes.launcher

import android.widget.TextView
import androidx.core.view.isVisible
import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.kavaref.extension.classOf
import com.highcapable.yukihookapi.extension.kavaref.hook
import com.highcapable.yukihookapi.extension.kavaref.intercept
import com.highcapable.yukihookapi.extension.kavaref.toClass
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.highcapable.yukihookapi.hook.log.YLog
import com.luckyzyx.luckytool.utils.DexkitUtils.checkDataList
import org.luckypray.dexkit.DexKitBridge

/**
 * 强制在最近任务清理面板显示内存信息：定位 `MemoryInfoManager` 的展示开关并改写为 true，
 * 同时按宿主版本拦截 `getIsMem`/面板显示动画，在文本未生成时手动把内存文本填进清理面板。
 * 运行在桌面（quickstep）宿主进程；DexKit 桥仅在 onHook 回调内有效，运行期只用已解析句柄。
 */
class ForceEnableRecentTaskMemoryDisplay(val dexKitBridge: DexKitBridge) : YukiBaseHooker() {

    private companion object {
        /** 最近任务清理面板类全名，同时作为内存字段与面板文本字段的声明类约束 */
        const val PANEL = "com.oplus.quickstep.views.OplusClearAllPanelView"
    }

    /**
     * 先定位 `MemoryInfoManager`：旧版有两个布尔方法需一起拦截；新版改为读写布尔字段，
     * 解析字段与单例供后续读取，并定位内存信息工厂方法、文本字段与面板刷新方法，
     * 最后在 `getIsMem` 之前、`setVisibilityAlpha` 之后补填内存文本。
     * 任一定位失败只记录日志并跳过对应能力，不向宿主抛异常。
     */
    override fun onHook() {
        //Source MemoryInfoManager
        // 这一行显示与否只看这个类里的展示开关：旧版是两个方法，17.x 起合并成一个布尔字段；
        // DexKit 桥在本回调返回后就关闭，所有查询都必须在这里做完，hook 里只能用手上的解析结果
        val classList = dexKitBridge.findClass {
            matcher {
                usingStrings("MemoryInfoManager")
            }
        }.apply {
            checkDataList("MemoryInfoManager")
        }
        val memoryManager = classList.singleOrNull()?.name ?: run {
            YLog.error("ForceEnableRecentTaskMemoryDisplay -> 未找到 MemoryInfoManager 类")
            return
        }
        // 宿主类加载器拿不到时无法实例化反射方法，后续 hook 全部跳过
        val loader = hostClassLoader ?: run {
            YLog.error("ForceEnableRecentTaskMemoryDisplay -> 取不到宿主类加载器")
            return
        }

        // 旧版：两个展示开关都是无参 boolean 方法，命中 needMemoryDetail 说明走旧版路径
        val legacy = classList.findMethod {
            matcher {
                name("needMemoryDetail")
            }
        }.apply {
            checkDataList("ForceEnableRecentTaskMemoryDisplay needMemoryDetail")
        }
        if (legacy.isNotEmpty()) {
            legacy.singleOrNull()?.getMethodInstance(loader)?.intercept { true }
            classList.findMethod {
                matcher {
                    name("isAllowMemoryInfoDisplay")
                }
            }.apply {
                checkDataList("ForceEnableRecentTaskMemoryDisplay isAllowMemoryInfoDisplay")
            }.singleOrNull()?.getMethodInstance(loader)?.intercept { true }
            return
        }

        // 17.0.1 的 getIsMem 直接读这个布尔字段；17.0.0 的 getIsMem 调一个 0 参 boolean 方法，由后者读字段
        val displaySwitch = dexKitBridge.findField {
            matcher {
                declaredClass(memoryManager)
                addReadMethod {
                    declaredClass(PANEL)
                    name("getIsMem")
                }
            }
        }.apply {
            checkDataList("ForceEnableRecentTaskMemoryDisplay displaySwitch")
        }.singleOrNull()?.name ?: dexKitBridge.findField {
            matcher {
                declaredClass(memoryManager)
                type(classOf<Boolean>())
                addReadMethod {
                    paramCount(0)
                    returnType(classOf<Boolean>())
                    addCaller {
                        declaredClass(PANEL)
                        name("getIsMem")
                    }
                }
            }
        }.apply {
            checkDataList("ForceEnableRecentTaskMemoryDisplay displaySwitch fallback")
        }.singleOrNull()?.name ?: run {
            YLog.error("ForceEnableRecentTaskMemoryDisplay -> 未找到内存展示开关字段")
            return
        }
        val switchField = memoryManager.toClass().resolve().firstField { name = displaySwitch }

        // 单例可能在本 hook 安装前就创建好，先定位它（类里唯一的自引用静态字段）
        val singletonSwitch = dexKitBridge.findField {
            matcher {
                declaredClass(memoryManager)
                type(memoryManager.toClass())
            }
        }.apply {
            checkDataList("ForceEnableRecentTaskMemoryDisplay memoryManagerSingleton")
        }.singleOrNull()?.name?.let { name ->
            memoryManager.toClass().resolve().firstField { this.name = name }
        }

        // 把单例上的展示开关写成 true；单例尚未创建或字段缺失时静默跳过，回调内不抛异常
        fun forceSwitch() {
            runCatching {
                singletonSwitch?.get<Any?>()?.let { switchField.copy().of(it).set(true) }
            }.onFailure { YLog.debug("ForceEnableRecentTaskMemoryDisplay -> 写入展示开关失败", it) }
        }

        // 内存信息对象与其中那串文本：方法按 boolean 入参定位，返回类里取唯一的 String 字段
        val memInfo = dexKitBridge.findClass {
            matcher {
                className(memoryManager)
            }
        }.apply {
            checkDataList("ForceEnableRecentTaskMemoryDisplay memInfo class")
        }.findMethod {
            matcher {
                paramTypes(classOf<Boolean>())
            }
        }.apply {
            checkDataList("ForceEnableRecentTaskMemoryDisplay memInfo")
        }.singleOrNull()?.let { method ->
            val owner = memoryManager.toClass().resolve()
            owner.firstMethod { name = method.methodName; parameters(Boolean::class) } to
                    method.returnTypeName.removePrefix("L").removeSuffix(";").replace('/', '.')
        }
        // 文本字段在内存信息对象所属类上，取不到时 showMemoryInfo 退回宿主面板刷新方法
        val memInfoText = memInfo?.second?.let { infoClass ->
            dexKitBridge.findField {
                matcher {
                    declaredClass(infoClass)
                    type(classOf<String>())
                }
            }.apply {
                checkDataList("ForceEnableRecentTaskMemoryDisplay memInfoText")
            }.singleOrNull()?.name?.let { name ->
                infoClass.toClass().resolve().firstField { this.name = name }
            }
        }

        // 面板上的刷新方法与文本控件字段；刷新方法用于在拿不到文本时让宿主自行重算
        val panelUpdate = dexKitBridge.findClass {
            matcher {
                className(PANEL)
            }
        }.apply {
            checkDataList("ForceEnableRecentTaskMemoryDisplay panelUpdate class")
        }.findMethod {
            matcher {
                paramTypes(classOf<Boolean>())
                returnType(Void.TYPE)
                addUsingField {
                    declaredClass(PANEL)
                    type(classOf<TextView>())
                }
            }
        }.apply {
            checkDataList("ForceEnableRecentTaskMemoryDisplay panelUpdate")
        }.singleOrNull()?.getMethodInstance(loader)
        val memText = dexKitBridge.findField {
            matcher {
                declaredClass(PANEL)
                type(classOf<TextView>())
            }
        }.apply {
            checkDataList("ForceEnableRecentTaskMemoryDisplay memText")
        }.singleOrNull()?.name?.let { name ->
            PANEL.toClass().resolve().firstField { this.name = name }
        }

        // 补填内存文本：打开展示开关；文本控件已可见则不再重复写；
        // 拿得到单例与工厂方法就自己取文本，否则让宿主面板刷新方法重算。异常只记日志，不影响宿主绘制
        fun showMemoryInfo(panel: Any) {
            runCatching {
                forceSwitch()
                val tv = memText?.copy()?.of(panel)?.get<TextView>() ?: return@runCatching
                if (tv.visibility == 0) return@runCatching
                val instance = singletonSwitch?.get<Any?>()
                val text = if (instance != null && memInfo != null) {
                    val info = memInfo.first.copy().of(instance).invoke(false)
                    info?.let { memInfoText?.copy()?.of(it)?.get<String>() }
                } else null
                if (!text.isNullOrEmpty()) {
                    tv.text = text
                    tv.isVisible = true
                } else panelUpdate?.invoke(false)
            }.onFailure { YLog.debug("ForceEnableRecentTaskMemoryDisplay -> 填充内存信息失败", it) }
        }

        // 宿主只在面板重建时填文本，已存在的面板会一直隐藏，所以读开关与显示动画时各补一次
        dexKitBridge.findClass {
            matcher {
                className(PANEL)
            }
        }.apply {
            checkDataList("ForceEnableRecentTaskMemoryDisplay getIsMem class")
        }.findMethod {
            matcher {
                name("getIsMem")
            }
        }.apply {
            checkDataList("ForceEnableRecentTaskMemoryDisplay getIsMem")
        }.singleOrNull()?.getMethodInstance(loader)?.hook {
            before {
                runCatching { showMemoryInfo(instance<Any>()) }
                    .onFailure { YLog.debug("ForceEnableRecentTaskMemoryDisplay -> getIsMem 补填失败", it) }
            }
        }
        dexKitBridge.findClass {
            matcher {
                className(PANEL)
            }
        }.apply {
            checkDataList("ForceEnableRecentTaskMemoryDisplay setVisibilityAlpha class")
        }.findMethod {
            matcher {
                name("setVisibilityAlpha")
            }
        }.apply {
            checkDataList("ForceEnableRecentTaskMemoryDisplay setVisibilityAlpha")
        }.singleOrNull()?.getMethodInstance(loader)?.hook {
            after {
                runCatching { showMemoryInfo(instance<Any>()) }
                    .onFailure { YLog.debug("ForceEnableRecentTaskMemoryDisplay -> setVisibilityAlpha 补填失败", it) }
            }
        }
    }
}