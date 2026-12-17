package com.luckyzyx.luckytool.hook.scopes.systemui

import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.kavaref.extension.VariousClass
import com.highcapable.kavaref.extension.classOf
import com.highcapable.yukihookapi.extension.kavaref.intercept
import com.highcapable.yukihookapi.extension.kavaref.toClass
import com.highcapable.yukihookapi.extension.kavaref.toClassOrNull
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.highcapable.yukihookapi.hook.log.YLog
import com.luckyzyx.luckytool.utils.DexkitUtils.checkDataList
import com.luckyzyx.luckytool.utils.getOSVersionCode
import org.luckypray.dexkit.DexKitBridge
import org.luckypray.dexkit.query.enums.StringMatchType

/**
 * 移除控制中心磁贴数量限制与数量提示。
 * 运行在 systemui 进程，按系统版本选择对应实现：
 * - OS26 以下：拦截 OplusQSCustomizer 的 canReceiveItem / onMinCountDrag；
 * - OS26 及以上：通过 DexKit 定位 canReceiveItem 所在实现类并放开数量判断，同时按版本拦截数量提示；
 * - 定位或类缺失时只记日志并跳过，不影响其余 hooker 安装。
 */
class RemoveControlCenterTileCountLimit(
    /** DexKit 桥，仅在 onHook 执行期间有效，用于定位磁贴数量判断所在的实现类 */
    val dexKitBridge: DexKitBridge
) : YukiBaseHooker() {
    /** 按系统版本加载对应的磁贴数量限制拦截器。 */
    override fun onHook() {
        val osCode = getOSVersionCode
        if (osCode < 26) {
            // 旧版本只有 canReceiveItem / onMinCountDrag 这一组入口
            loadHooker(RemoveReceiveItemLimitV12(dexKitBridge))
        } else {
            // 新版本的数量提示与接收判断分离，分别安装对应 hooker
            if (osCode >= 34) loadHooker(RemoveLimitNumberHint)
            else loadHooker(RemoveLimitNumberHintV14)
            loadHooker(RemoveReceiveItemLimit(dexKitBridge))
        }
    }

    /**
     * OS34 及以上：关闭控制中心磁贴数量上限的校验与提示。
     * 拦截 OplusSeparateQSCustomizer 的校验方法返回 false，并把提示方法置空；
     * 两个方法各有缺失可能，单个缺失只记日志，不中断另一处安装。
     */
    object RemoveLimitNumberHint : YukiBaseHooker() {
        /** 定位并拦截宿主数量校验与提示方法：校验恒为不超限，提示直接跳过。 */
        override fun onHook() {
            //Source OplusSeparateQSCustomizer
            "com.oplus.systemui.plugins.qs.customize.OplusSeparateQSCustomizer".toClass().resolve()
                .apply {
                    // 先按准确方法名查找；混淆导致名字变化时退化为包含匹配
                    val checkLimit = firstMethodOrNull { name = "handleCheckLimitCount" }
                        ?: firstMethodOrNull { name { it.contains("handleCheckLimitCount") } }
                    if (checkLimit == null) {
                        YLog.error("RemoveLimitNumberHint: handleCheckLimitCount not found, skip")
                    } else checkLimit.intercept { false }
                    // 数量提示返回 null 直接跳过显示；缺失时同样不阻止前面已安装的钩子
                    firstMethodOrNull { name = "updateLimitCountTip" }?.intercept { null }
                        ?: YLog.error("RemoveLimitNumberHint: updateLimitCountTip not found, skip")
                }
        }
    }

    /**
     * OS26 及以上：放开控制中心磁贴的接收数量限制。
     * 先按版本类名确认宿主存在，再用 DexKit 以类名包含关系与两个特征方法定位真正的实现类，
     * 拦截其 canReceiveItem 恒返回 true；预期命中多个候选类。
     */
    class RemoveReceiveItemLimit(
        /** DexKit 桥，仅在 onHook 执行期间有效，用于定位磁贴接收判断的实现类 */
        val dexKitBridge: DexKitBridge
    ) : YukiBaseHooker() {
        /** 通过版本类名确认宿主存在，再以 DexKit 特征搜索定位实现类并放开接收判断。 */
        override fun onHook() {
            //Source OplusQSCustomizer
            // 宿主版本类不存在属于版本差异，记日志后跳过搜索
            val clazz = VariousClass(
                "com.oplusos.systemui.qs.customize.OplusQSCustomizer", //C12 C13
                "com.oplus.systemui.qs.customize.OplusQSCustomizer" //C14
            ).toClassOrNull() ?: run {
                YLog.error("RemoveReceiveItemLimit: OplusQSCustomizer not found, skip")
                return
            }

            dexKitBridge.findClass {
                matcher {
                    className(clazz.name, StringMatchType.Contains)
                    addMethod { name("canReceiveItem");returnType(classOf<Boolean>()) }
                    addMethod { name("checkHighLightTileSize");returnType(classOf<Boolean>()) }
                }
            }.apply {
                checkDataList("RemoveReceiveItemLimit clazz", onlyOne = false)
                // 多结果预期：所有命中的实现类都放开接收判断
                forEachIndexed { _, classData ->
                    classData.name.toClass().resolve().apply {
                        // 候选类可能只是特征匹配，方法缺失时记日志跳过该候选，避免中断其余候选
                        firstMethodOrNull { name = "canReceiveItem" }?.intercept { true }
                            ?: YLog.error("RemoveReceiveItemLimit: canReceiveItem not found in ${classData.name}")
                    }
                }
            }
        }
    }

    /**
     * OS26 至 OS33：关闭控制中心磁贴最小数量限制与提示。
     * 拦截 OplusQSCustomizer 的最小数量校验（恒不触发）与提示方法（置空跳过）。
     */
    object RemoveLimitNumberHintV14 : YukiBaseHooker() {
        /** 定位宿主 OplusQSCustomizer 并安装最小数量校验与提示拦截；类或方法缺失时只记日志跳过。 */
        override fun onHook() {
            //Source OplusQSCustomizer
            val clazz = VariousClass(
                "com.oplusos.systemui.qs.customize.OplusQSCustomizer", //C12 C13
                "com.oplus.systemui.qs.customize.OplusQSCustomizer" //C14
            ).toClassOrNull()?.resolve() ?: run {
                YLog.error("RemoveLimitNumberHintV14: OplusQSCustomizer not found, skip")
                return
            }
            // 最小数量校验恒返回 false，允许继续移除磁贴
            clazz.firstMethodOrNull { name = "handleCheckMinCount" }?.intercept { false }
                ?: YLog.error("RemoveLimitNumberHintV14: handleCheckMinCount not found, skip")
            // 最小数量提示置空，跳过提示显示
            clazz.firstMethodOrNull { name = "showMinCountHint" }?.intercept { null }
                ?: YLog.error("RemoveLimitNumberHintV14: showMinCountHint not found, skip")
        }
    }

    /**
     * OS26 以下：放开控制中心磁贴接收数量限制并禁用最小数量拖拽提示。
     * 通过 DexKit 定位同时含 canReceiveItem 与 onMinCountDrag 特征的实现类，
     * 拦截 canReceiveItem 恒返回 true、onMinCountDrag 置空直接跳过；预期命中多个候选类。
     */
    class RemoveReceiveItemLimitV12(
        /** DexKit 桥，仅在 onHook 执行期间有效，用于定位磁贴接收判断的实现类 */
        val dexKitBridge: DexKitBridge
    ) : YukiBaseHooker() {
        /** 通过版本类名确认宿主存在，再以 DexKit 特征搜索定位实现类并安装两处拦截。 */
        override fun onHook() {
            //Source OplusQSCustomizer
            // 宿主版本类不存在属于版本差异，记日志后跳过搜索
            val clazz = VariousClass(
                "com.oplusos.systemui.qs.customize.OplusQSCustomizer", //C12 C13
                "com.oplus.systemui.qs.customize.OplusQSCustomizer" //C14
            ).toClassOrNull() ?: run {
                YLog.error("RemoveReceiveItemLimitV12: OplusQSCustomizer not found, skip")
                return
            }

            dexKitBridge.findClass {
                matcher {
                    className(clazz.name, StringMatchType.Contains)
                    addMethod { name("canReceiveItem");returnType(classOf<Boolean>()) }
                    addMethod { name("onMinCountDrag");paramTypes(classOf<Boolean>()) }
                }
            }.apply {
                checkDataList("RemoveReceiveItemLimitV12 clazz", onlyOne = false)
                // 多结果预期：对所有命中的实现类放开接收判断并跳过最小数量拖拽提示
                forEachIndexed { _, classData ->
                    classData.name.toClass().resolve().apply {
                        // 候选类可能只是特征匹配，方法缺失时记日志跳过该候选，避免中断其余候选
                        firstMethodOrNull { name = "canReceiveItem" }?.intercept { true }
                            ?: YLog.error("RemoveReceiveItemLimitV12: canReceiveItem not found in ${classData.name}")
                        firstMethodOrNull { name = "onMinCountDrag" }?.intercept { null }
                            ?: YLog.error("RemoveReceiveItemLimitV12: onMinCountDrag not found in ${classData.name}")
                    }
                }
            }
        }
    }
}