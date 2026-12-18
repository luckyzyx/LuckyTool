package com.luckyzyx.luckytool.hook.scopes.settings

import android.content.Context
import android.util.ArrayMap
import android.util.ArraySet
import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.kavaref.extension.classOf
import com.highcapable.kavaref.extension.createInstance
import com.highcapable.yukihookapi.extension.kavaref.hook
import com.highcapable.yukihookapi.extension.kavaref.toClass
import com.highcapable.yukihookapi.extension.kavaref.toClassOrNull
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.highcapable.yukihookapi.hook.log.YLog
import com.luckyzyx.luckytool.data.DarkModeInfo
import com.luckyzyx.luckytool.utils.DexkitUtils.checkDataList
import com.luckyzyx.luckytool.utils.ModulePrefs
import com.luckyzyx.luckytool.utils.safeOfNull
import kotlinx.serialization.json.Json
import org.luckypray.dexkit.DexKitBridge
import java.io.InputStream
import java.io.Reader
import java.util.concurrent.atomic.AtomicBoolean

/**
 * 设置页深色模式应用名单的动态注入。
 * 维护本地名单状态并监听配置变更，再对宿主 DarkModeFileUtils 的读取方法挂钩，
 * 在方法返回后把名单内的应用以宿主实体对象写入实例的配置 Map，从而让任意应用出现在深色模式列表中。
 * @property dexKitBridge DexKit 检索桥，仅在 onHook 执行期间可用（由宿主在桥的 use 块内驱动本 hooker）。
 */
class DarkModeList(val dexKitBridge: DexKitBridge) : YukiBaseHooker() {

    /** 深色模式名单功能总开关，由偏好与数据通道实时更新。 */
    var isEnable = false

    /** 当前生效的深色模式应用配置集合，配置变更时整体重建。 */
    val list = ArraySet<DarkModeInfo>()

    /**
     * 从偏好初始化功能开关与应用名单，并监听数据通道；配置项变化时同步刷新内存状态。
     */
    fun loadData() {
        isEnable = preferences(ModulePrefs).getBoolean("dark_mode_list_enable", false)
        dataChannel.wait<Boolean>("dark_mode_list_enable") {
            // 数据通道回调运行在通信线程，异常不能逃逸，兜底记录后保留旧状态
            runCatching {
                isEnable = it
                YLog.debug("update dark mode configs status -> $it")
            }.onFailure {
                YLog.error("DarkModeList -> 更新深色模式开关失败", it)
            }
        }

        list.clear()
        val enabled = preferences(ModulePrefs).getStringSet("dark_mode_support_list", ArraySet())
        // 偏好中存的是 JSON 字符串集合，逐条反序列化，坏数据直接跳过
        list.addAll(enabled.mapNotNull {
            safeOfNull { Json.decodeFromString<DarkModeInfo>(it) }
        })
        dataChannel.wait("dark_mode_support_list") {
            runCatching {
                val new = preferences(ModulePrefs).getStringSet("dark_mode_support_list", ArraySet())
                YLog.debug("update dark mode whitelist configs -> ${list.size} | ${new.size}")
                list.clear()
                list.addAll(new.mapNotNull {
                    safeOfNull { Json.decodeFromString<DarkModeInfo>(it) }
                })
            }.onFailure {
                YLog.error("DarkModeList -> 更新深色模式名单失败", it)
            }
        }
        YLog.debug("init dark mode configs success")
    }

    /**
     * 加载本地名单并定位宿主 DarkModeFileUtils，拦截其接收 Context 与 Map 的方法，
     * 方法执行后写入由名单生成的实体 Map。
     */
    override fun onHook() {
        loadData()

        //Source DarkModeFileUtils
        dexKitBridge.findClass {
            matcher {
                fields {
                    addForType(classOf<Any>())
                    addForType(classOf<AtomicBoolean>())
                    addForType(classOf<Map<*,*>>())
                }
                methods {
                add { paramTypes(classOf<Reader>()) }
                    add { paramTypes(classOf<InputStream>()) }
                }
                usingStrings("DarkModeFileUtils")
            }
        }.apply {
            checkDataList("DarkModeList")

            // 类搜索结果为空时放弃 hook；取内部类作为宿主应用配置实体类型
            val clazz = singleOrNull()?.name?.toClass() ?: return@apply
            val appEntity = clazz.classes.firstOrNull()?.name?.toClassOrNull() ?: return@apply
            clazz.resolve().apply {
                firstMethod { parameters(Context::class, Map::class) }.hook {
                    after {
                        if (!isEnable) return@after
                        // 实体构造参数随宿主版本不同，失败时整体回退并记录日志，不抛给宿主
                        runCatching {
                            val dataMap = ArrayMap<String, Any>()
                            list.forEach {
                                // curType 为 0 时使用无参实体；否则按 (long, int, int, int) 构造带样式的配置实体
                                if (it.curType == 0) dataMap[it.packName] =
                                    appEntity.createInstance(isPublic = false)
                                else dataMap[it.packName] =
                                    appEntity.createInstance(0L, 0, it.curType, 0, isPublic = false)
                            }
                            // 字段缺失时跳过注入并记录日志，保持宿主原配置
                            firstFieldOrNull { type = Map::class }?.set(dataMap.toMap())
                                ?: YLog.debug("DarkModeList -> 未找到配置 Map 字段，跳过注入")
                        }.onFailure {
                            YLog.error("DarkModeList -> 写入深色模式名单失败", it)
                        }
                    }
                }
            }
        }
    }
}