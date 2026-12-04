package com.luckyzyx.luckytool.hook.scopes.notificationmanager

import android.app.NotificationChannel
import com.highcapable.kavaref.KavaRef.Companion.asResolver
import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.kavaref.extension.classOf
import com.highcapable.kavaref.extension.isSubclassOf
import com.highcapable.yukihookapi.extension.kavaref.intercept
import com.highcapable.yukihookapi.extension.kavaref.toClass
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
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

    companion object {

        /** 置顶控制器输出的日志 TAG，用来认出监听器绑的是哪一个开关 */
        private const val TOP_CONTROLLER_LOG_TAG = "AppNotificationTopController"

        private const val LOG_NAME = "RemoveNotificationPinNumberLimit"
    }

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
            val declaring = it.className.toClass()
            controllerNames.any { name -> name.toClass() isSubclassOf declaring }
        }?.methodName ?: return

        listeners.forEach { listener ->
            runCatching {
                listener.className.toClass().resolve().apply {
                    firstMethod { name = listener.methodName }.intercept {
                        val committed = runCatching {
                            val enabled = arg(1) as? Boolean ?: return@runCatching false
                            val changeListener = instanceOrNull ?: return@runCatching false
                            //监听器只持有选择器和一个控制器，绑的不是置顶控制器就保持原实现
                            val controller = changeListener.asResolver().firstField { type = Any::class }
                                .of(changeListener).get<Any>() ?: return@runCatching false
                            if (controller.javaClass.name !in controllerNames) return@runCatching false
                            //提交方法声明在控制器的基类上
                            controller.asResolver().firstMethod {
                                name = writerName
                                parameters(Boolean::class)
                                superclass()
                            }.of(controller).invoke(enabled)
                            true
                        }.getOrDefault(false)
                        //状态已提交，跳过数量比较
                        if (committed) true else proceed()
                    }
                }
            }
        }
    }
}