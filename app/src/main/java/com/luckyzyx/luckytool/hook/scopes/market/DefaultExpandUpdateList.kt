package com.luckyzyx.luckytool.hook.scopes.market

import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.kavaref.extension.classOf
import com.highcapable.yukihookapi.extension.kavaref.hook
import com.highcapable.yukihookapi.extension.kavaref.toClass
import com.highcapable.yukihookapi.extension.kavaref.toClassOrNull
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.highcapable.yukihookapi.hook.log.YLog
import com.luckyzyx.luckytool.utils.DexkitUtils.checkDataList
import org.luckypray.dexkit.DexKitBridge

/**
 * 让应用市场「待更新」列表默认处于展开状态。
 * 在应用市场进程加载：DexKit 定位待更新页的列表适配器及其数据入口与展开标志字段，
 * 在数据入口执行前把展开标志置为 true，不再依赖列表条数阈值。
 *
 * @param dexKitBridge 仅在 onHook 内使用的 DexKit 桥，由调用方在桥的生命周期内创建
 */
class DefaultExpandUpdateList(val dexKitBridge: DexKitBridge) : YukiBaseHooker() {
    /** 遍历新旧两个列表适配器类名，定位入口与标志字段并注册展开 hook。 */
    override fun onHook() {
        //Source UpdateListAdapter ExpUpdateListAdapter (待更新页, 由实验开关二选一)
        listOf(
            "com.heytap.market.appmanage.core.upgrade.upgrademgr.recyclerview.UpdateListAdapter",
            "com.heytap.market.appmanage.core.upgrade.upgrademgr.recyclerview.ExpUpdateListAdapter"
        ).forEach { clazzName ->
            clazzName.toClassOrNull() ?: return@forEach
            val clazzData = dexKitBridge.findClass {
                matcher { className(clazzName) }
            }.apply {
                checkDataList("DefaultExpandUpdateList $clazzName")
            }
            //数据入口 mo78870(List): if (isMinorsMode() || list.size() <= N) expandFlag = true
            //默认仅在 <=N 条时展开, hook 其 before 把展开标志置 true 实现默认展开
            val setData = clazzData.findMethod {
                matcher {
                    paramTypes(classOf<List<*>>())
                    addInvoke { name("isMinorsMode") }
                }
            }.apply {
                checkDataList("DefaultExpandUpdateList $clazzName setData")
            }.singleOrNull() ?: run {
                YLog.debug("DefaultExpandUpdateList -> 未找到 $clazzName 的数据入口方法，跳过")
                return@forEach
            }
            //展开标志 boolean 字段, 仅在该方法中写入 true
            val flag = clazzData.findField {
                matcher {
                    type(classOf<Boolean>())
                    addWriteMethod { name(setData.methodName) }
                }
            }.apply {
                checkDataList("DefaultExpandUpdateList $clazzName expandFlag")
            }.singleOrNull() ?: run {
                YLog.debug("DefaultExpandUpdateList -> 未找到 $clazzName 的展开标志字段，跳过")
                return@forEach
            }
            setData.className.toClass().resolve().apply {
                firstMethod {
                    name = setData.methodName
                    parameters(List::class)
                }.hook {
                    before {
                        firstFieldOrNull { name = flag.fieldName }?.of(instance)?.set(true)
                            ?: YLog.debug("DefaultExpandUpdateList -> 缺少展开标志字段，跳过默认展开")
                    }
                }
            }
        }
    }
}