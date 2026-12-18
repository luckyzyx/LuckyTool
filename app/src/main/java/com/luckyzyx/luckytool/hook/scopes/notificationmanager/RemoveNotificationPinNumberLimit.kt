package com.luckyzyx.luckytool.hook.scopes.notificationmanager

import android.app.NotificationChannel
import com.highcapable.kavaref.KavaRef.Companion.asResolver
import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.kavaref.extension.classOf
import com.highcapable.kavaref.extension.isSubclassOf
import com.highcapable.yukihookapi.extension.kavaref.intercept
import com.highcapable.yukihookapi.extension.kavaref.toClass
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.highcapable.yukihookapi.hook.log.YLog
import com.luckyzyx.luckytool.utils.DexkitUtils.checkDataList
import org.luckypray.dexkit.DexKitBridge

/**
 * 移除通知置顶数量上限
 *
 * 上限判断没有单独的方法：设置页为开关生成的 Preference 变更监听器里就地读出
 * notification_top_max_num，开启时已置顶数量达到它就弹提示并返回 false，开关随后回弹。
 * 这个监听器类按选择器复用于多个开关，同一个方法也服务别的控制器，
 * 所以这里只在绑定的控制器是置顶控制器时接管，其余仍然走原实现。
 *
 * 接管后调用控制器自己的提交方法，和未超限时原实现是同一条路径，只是跳过了数量比较。
 */
class RemoveNotificationPinNumberLimit(val dexKitBridge: DexKitBridge) : YukiBaseHooker() {

    /** 本 hooker 使用的定位与日志常量 */
    companion object {

        /** 置顶控制器输出的日志 TAG，用来认出监听器绑的是哪一个开关 */
        private const val TOP_CONTROLLER_LOG_TAG = "AppNotificationTopController"

        /** 本 hooker 的日志标签，用于定位与回退日志 */
        private const val LOG_NAME = "RemoveNotificationPinNumberLimit"
    }

    /**
     * 用 DexKit 定位开关变更监听器方法、置顶控制器类以及控制器提交状态的方法，再通过 KavaRef
     * 解析并拦截监听器：只有绑定的控制器属于置顶控制器时，才跳过数量比较直接提交开关状态。
     *
     * 运行期回调只使用挂点阶段解析好的字段/方法句柄，解析或调用失败一律记日志并退回原实现。
     */
    override fun onHook() {
        //上限只在监听器里被读取：context.getResources().getInteger(notification_top_max_num)
        val listeners = dexKitBridge.findMethod {
            matcher {
                paramCount(2)
                returnType(classOf<Boolean>())
                addInvoke {
                    name = "getInteger"
                    paramCount(1)
                }
            }
        }.checkDataList("$LOG_NAME listener", onlyOne = false)
        if (listeners.isEmpty()) return

        //监听器只服务绑定的控制器，置顶控制器会输出这个 TAG
        val controllers = dexKitBridge.findClass {
            matcher { usingStrings(TOP_CONTROLLER_LOG_TAG) }
        }.checkDataList("$LOG_NAME controller", onlyOne = false)
        if (controllers.isEmpty()) return
        val controllerNames = controllers.map { it.name }.toSet()

        //控制器的提交方法：唯一调用 (boolean, String, int, String, NotificationChannel) 的那个
        val writers = dexKitBridge.findMethod {
            matcher {
                paramTypes(classOf<Boolean>())
                returnType(Void.TYPE)
                invokeMethods {
                    add {
                        paramTypes(
                            classOf<Boolean>(),
                            classOf<String>(),
                            classOf<Int>(),
                            classOf<String>(),
                            classOf<NotificationChannel>()
                        )
                        returnType(Void.TYPE)
                    }
                }
            }
        }.checkDataList("$LOG_NAME writer", onlyOne = false)
        if (writers.isEmpty()) return
        val writerName = writers.singleOrNull {
            //类解析失败（宿主结构变化）时按不匹配处理，避免中断整个 hook
            runCatching {
                val declaring = it.className.toClass()
                controllerNames.any { name -> name.toClass() isSubclassOf declaring }
            }.getOrDefault(false)
        }?.methodName ?: run {
            YLog.error("$LOG_NAME: controller writer method not found")
            return
        }

        listeners.forEach { listener ->
            runCatching {
                listener.className.toClass().resolve().apply {
                    //监听器持有的控制器字段与方法句柄都在挂点阶段解析好
                    val controllerField = firstFieldOrNull { type = Any::class }
                    val listenerMethod = firstMethodOrNull { name = listener.methodName }
                    if (controllerField == null || listenerMethod == null) {
                        YLog.error("$LOG_NAME: listener method or controller field not found: ${listener.className}")
                        return@runCatching
                    }
                    listenerMethod.intercept {
                        val committed = runCatching {
                            val enabled = arg(1) as? Boolean ?: return@runCatching false
                            val changeListener = instanceOrNull ?: return@runCatching false
                            //监听器只持有选择器和一个控制器，绑的不是置顶控制器就保持原实现
                            val controller = controllerField.copy().of(changeListener).get<Any>()
                                ?: return@runCatching false
                            if (controller.javaClass.name !in controllerNames) return@runCatching false
                            //提交方法声明在控制器的基类上，控制器是运行期实例，只能按对象解析
                            val writer = controller.asResolver().firstMethodOrNull {
                                name = writerName
                                parameters(Boolean::class)
                                superclass()
                            } ?: run {
                                YLog.error("$LOG_NAME: controller writer method not found")
                                return@runCatching false
                            }
                            writer.of(controller).invoke(enabled)
                            true
                        }.onFailure {
                            YLog.error("$LOG_NAME: commit top preference failed", it)
                        }.getOrDefault(false)
                        //状态已提交则直接返回 true 跳过数量比较，否则走原实现
                        if (committed) true else proceed()
                    }
                }
            }.onFailure { YLog.error("$LOG_NAME: hook listener failed", it) }
        }
    }
}